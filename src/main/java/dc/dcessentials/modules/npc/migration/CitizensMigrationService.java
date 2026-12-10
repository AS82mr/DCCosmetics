package dc.dcessentials.modules.npc.migration;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.NpcCanonManager;
import dc.dcessentials.modules.npc.NpcZoneManager;
import dc.dcessentials.modules.npc.StoryArcRegistry;
import dc.dcessentials.modules.npc.backend.NpcVisualBackend.SignedSkinVariant;
import dc.dcessentials.modules.npc.backend.PhoenixNpcBackend;
import dc.dcessentials.modules.npc.listener.CitizensNpcListener;
import dc.dcessentials.modules.npc.model.DecorationNpc;
import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcEngineMode;
import dc.dcessentials.modules.npc.model.NpcFactionTheme;
import dc.dcessentials.modules.npc.model.StoryDistrict;
import dc.dcessentials.modules.npc.scene.DecorationManager;
import dc.dcessentials.modules.npc.skin.SkinProcessor;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.trait.LookClose;
import net.citizensnpcs.trait.SkinTrait;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Migrates storyline DCNPCs and ambient decorations from Citizens into packet-based
 * PhoenixNPCs anchors while preserving every Crowd/Guard/Dancer/Butler AI Citizens NPC intact.
 */
public class CitizensMigrationService {

    public record MigrationReport(
            boolean dryRun,
            int storyNpcsFound,
            int storyAnchorsUpserted,
            int decoNpcsMigrated,
            int skinsImported,
            int citizensRemoved,
            int crowdCitizensPreserved,
            List<String> notes
    ) {}

    private final DCCosmetics plugin;
    private final StoryArcRegistry arcRegistry;
    private final PhoenixNpcBackend backend;
    private final SkinProcessor skinProcessor;
    private final DecorationManager decorationManager;
    private final NpcCanonManager canonManager;

    public CitizensMigrationService(
            DCCosmetics plugin,
            StoryArcRegistry arcRegistry,
            PhoenixNpcBackend backend,
            SkinProcessor skinProcessor,
            DecorationManager decorationManager,
            NpcCanonManager canonManager
    ) {
        this.plugin = plugin;
        this.arcRegistry = arcRegistry;
        this.backend = backend;
        this.skinProcessor = skinProcessor;
        this.decorationManager = decorationManager;
        this.canonManager = canonManager;
    }

    public MigrationReport runMigration(CommandSender initiator, boolean dryRun) {
        List<String> notes = new ArrayList<>();
        if (!backend.isAvailable()) {
            notes.add("PhoenixNPCs plugin is not enabled on this server.");
            if (initiator != null) DCMessage.sendError(initiator, "PhoenixNPCs plugin is not enabled.");
            return new MigrationReport(dryRun, 0, 0, 0, 0, 0, 0, notes);
        }

        if (!dryRun) {
            backupLegacyYaml(notes);
        }

        Map<String, NpcAnchorSpec> discoveredPrimaryAnchors = new LinkedHashMap<>();
        List<NPC> citizensToRemove = new ArrayList<>();
        int storyFound = 0;
        int decoMigrated = 0;
        int skinsImported = 0;
        int preservedCrowd = 0;

        boolean hasCitizens = Bukkit.getPluginManager().isPluginEnabled("Citizens") && CitizensAPI.hasImplementation();
        if (hasCitizens) {
            for (NPC npc : CitizensAPI.getNPCRegistry()) {
                // Keep #858 VIP Lounge, #934 VIP Club, #15257 DJ, and all Slums/Port/Casino/Butler/Dancer/Staff AI untouched
                int cid = npc.getId();
                boolean isTempWalker = npc.data().has("temp_walker");
                boolean isDeco = npc.data().has("dcnpc_deco_id");
                boolean isTaggedStory = npc.data().has("dcnpc_id") || npc.data().has("dcnpc_mode");

                if (cid == 858 || cid == 934 || cid == 15257 || (!isDeco && !isTempWalker && isAiOrCrowdCitizens(npc))) {
                    preservedCrowd++;
                    continue;
                }

                String matchedByNameId = null;
                if (!isDeco && !isTempWalker && !isTaggedStory) {
                    String stripped = org.bukkit.ChatColor.stripColor(npc.getName());
                    if (stripped != null && !stripped.isBlank()) {
                        String key = stripped.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
                        for (NpcCharacter ch : arcRegistry.getAllCharacters()) {
                            if (ch.getId().equalsIgnoreCase(key) || ch.getShortName().equalsIgnoreCase(stripped.trim())) {
                                matchedByNameId = ch.getId();
                                break;
                            }
                        }
                    }
                    if (matchedByNameId == null) {
                        preservedCrowd++;
                        continue;
                    }
                }

                Location loc = (npc.isSpawned() && npc.getEntity() != null) ? npc.getEntity().getLocation() : npc.getStoredLocation();
                if (isDeco) {
                    decoMigrated++;
                    citizensToRemove.add(npc);
                    continue;
                }
                if (isTempWalker) {
                    citizensToRemove.add(npc);
                    continue;
                }

                Object rawTagObj = npc.data().has("dcnpc_id") ? npc.data().get("dcnpc_id") : null;
                String rawTag = rawTagObj != null ? rawTagObj.toString() : "";
                String charId = rawTag.contains(":") ? rawTag.split(":")[0].toLowerCase(Locale.ROOT) : rawTag.toLowerCase(Locale.ROOT);
                if (charId.isBlank() && matchedByNameId != null) {
                    charId = matchedByNameId;
                }
                if (charId.isBlank()) {
                    charId = org.bukkit.ChatColor.stripColor(npc.getName()).trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
                }
                if (charId.isBlank() || charId.startsWith("temp_walker")) {
                    citizensToRemove.add(npc);
                    continue;
                }

                storyFound++;
                citizensToRemove.add(npc);

                if (loc != null && loc.getWorld() != null) {
                    if (isCliffOrBogusCoord(charId, loc)) {
                        notes.add("Skipped legacy cliff/duplicate Citizens #" + cid + " (" + charId + ")");
                        continue;
                    }

                    // Extract SkinTrait into skin_data.yml if missing
                    if (npc.hasTrait(SkinTrait.class) && skinProcessor != null) {
                        SkinTrait st = npc.getTrait(SkinTrait.class);
                        if (skinProcessor.importSignedSkinIfMissing(charId, st.getTexture(), st.getSignature())) {
                            skinsImported++;
                        }
                    }

                    // Prefer primary non-mirror world (spawn_main / lowercity / islands) as canonical anchor
                    String wName = loc.getWorld().getName();
                    boolean isMirrorWorld = wName.toLowerCase(Locale.ROOT).contains("snow") || wName.toLowerCase(Locale.ROOT).contains("bw");
                    if (!discoveredPrimaryAnchors.containsKey(charId) || !isMirrorWorld) {
                        NpcCharacter ch = arcRegistry.getCharacter(charId);
                        StoryDistrict dist = ch != null ? ch.getDistrict() : StoryDistrict.fromZoneOrId(wName);
                        NpcAnchorSpec spec = new NpcAnchorSpec(
                                charId + "_default",
                                charId,
                                "default",
                                dist.getId(),
                                wName,
                                loc.getX(),
                                loc.getY(),
                                loc.getZ(),
                                loc.getYaw(),
                                loc.getPitch()
                        );
                        boolean isSpawn = isSpawnWorld(wName);
                        spec.setReplicateSpawnDimensions(isSpawn);
                        if (ch != null) {
                            spec.setEngineMode(NpcEngineMode.parse(ch.getEngineType()));
                            spec.setModelId(ch.getModelId());
                            spec.setSituationGuide(ch.getSituationNote());
                        }
                        if (npc.hasTrait(LookClose.class)) {
                            spec.setLookAtPlayer(true);
                        }
                        discoveredPrimaryAnchors.put(charId, spec);
                    }
                }
            }
        }

        // Also inspect legacy npc/locations_live.yml for characters without live Citizens entities
        File liveLocFile = new File(new File(plugin.getDataFolder(), "npc"), "locations_live.yml");
        if (liveLocFile.exists()) {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(liveLocFile);
            ConfigurationSection sec = cfg.getConfigurationSection("locations");
            if (sec != null) {
                for (String key : sec.getKeys(false)) {
                    String charId = key.contains(":") ? key.split(":")[0].toLowerCase(Locale.ROOT) : key.toLowerCase(Locale.ROOT);
                    if (discoveredPrimaryAnchors.containsKey(charId)) continue;
                    String wName = sec.getString(key + ".world", "");
                    World w = Bukkit.getWorld(wName);
                    if (w == null) continue;
                    Location loc = new Location(
                            w,
                            sec.getDouble(key + ".x"),
                            sec.getDouble(key + ".y"),
                            sec.getDouble(key + ".z"),
                            (float) sec.getDouble(key + ".yaw", 0.0),
                            (float) sec.getDouble(key + ".pitch", 0.0)
                    );
                    if (isCliffOrBogusCoord(charId, loc)) continue;
                    NpcCharacter ch = arcRegistry.getCharacter(charId);
                    StoryDistrict dist = ch != null ? ch.getDistrict() : StoryDistrict.fromZoneOrId(wName);
                    NpcAnchorSpec spec = new NpcAnchorSpec(
                            charId + "_default", charId, "default", dist.getId(),
                            wName, loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch()
                    );
                    spec.setReplicateSpawnDimensions(isSpawnWorld(wName));
                    discoveredPrimaryAnchors.put(charId, spec);
                }
            }
        }

        int upserted = 0;
        if (!dryRun) {
            for (NpcAnchorSpec spec : discoveredPrimaryAnchors.values()) {
                arcRegistry.saveAnchorLocation(spec);
                if (spawnAnchorAllDimensions(spec)) {
                    upserted++;
                }
            }

            // Migrate Decorations onto PhoenixNpcBackend
            if (decorationManager != null) {
                decorationManager.syncAllDecorations();
                decoMigrated = Math.max(decoMigrated, decorationManager.getAllDecorations().size());
            }

            // Destroy ONLY storyline/deco Citizens NPCs; never AI/Crowd/Butler/VIP Citizens
            if (!citizensToRemove.isEmpty() && hasCitizens) {
                for (NPC npc : citizensToRemove) {
                    try {
                        npc.destroy();
                    } catch (Throwable ignored) {}
                }
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "citizens save");
            }
            notes.add("Migration saved to plugins/DCEssentials/npc/anchors.yml and pushed live to PhoenixNPCs.");
        } else {
            upserted = discoveredPrimaryAnchors.size();
            notes.add("Dry-run only: run '/dcnpc migrate execute' to apply.");
        }

        MigrationReport report = new MigrationReport(
                dryRun, storyFound, upserted, decoMigrated, skinsImported,
                dryRun ? 0 : citizensToRemove.size(), preservedCrowd, notes
        );

        if (initiator != null) {
            DCMessage.sendGeneral(initiator, (dryRun ? "[Dry-Run] " : "") + "Citizens -> PhoenixNPCs Migration Summary:");
            initiator.sendMessage("  • Storyline Citizens scanned: " + report.storyNpcsFound());
            initiator.sendMessage("  • PhoenixNPC anchors synced: " + report.storyAnchorsUpserted());
            initiator.sendMessage("  • Decorations migrated: " + report.decoNpcsMigrated());
            initiator.sendMessage("  • Skins preserved into skin_data.yml: " + report.skinsImported());
            initiator.sendMessage("  • Citizens storyline entities removed: " + report.citizensRemoved());
            initiator.sendMessage("  • AI / Crowd / VIP Citizens untouched: " + report.crowdCitizensPreserved());
        }
        return report;
    }

    public boolean spawnAnchorAllDimensions(NpcAnchorSpec spec) {
        if (spec == null || !backend.isAvailable()) return false;
        NpcCharacter ch = arcRegistry.getCharacter(spec.getCharacterId());
        NpcFactionTheme theme = ch != null ? ch.getFactionTheme() : NpcFactionTheme.REBELLION;
        String display = ch != null
                ? "&" + theme.getPrimaryHex() + "&l" + ch.getShortName()
                : "&b&l" + spec.getCharacterId();
        SignedSkinVariant skin = resolveSkinVariant(ch != null ? ch.getId() : spec.getCharacterId());

        boolean ok = backend.upsertAnchor(spec, display, PhoenixNpcBackend.GROUP_STORY, skin, null, null);
        if (spec.isReplicateSpawnDimensions()) {
            List<String> spawnWorlds = canonManager != null ? canonManager.getActiveSpawnWorlds() : List.of("spawn_main", "spawn_snow", "spawn_bw");
            for (String wName : spawnWorlds) {
                if (wName.equalsIgnoreCase(spec.getWorldName())) continue;
                World w = Bukkit.getWorld(wName);
                if (w == null) continue;
                String suffix = wName.toLowerCase(Locale.ROOT).contains("snow") ? "__snow" : "__bw";
                NpcAnchorSpec mirror = new NpcAnchorSpec(
                        spec.getAnchorId() + suffix,
                        spec.getCharacterId(),
                        spec.getAnchorKey(),
                        spec.getDistrictId(),
                        wName,
                        spec.getX(), spec.getY(), spec.getZ(), spec.getYaw(), spec.getPitch()
                );
                mirror.setEngineMode(spec.getEngineMode());
                mirror.setModelId(spec.getModelId());
                mirror.setIdleAnimation(spec.getIdleAnimation());
                mirror.setPose(spec.getPose());
                mirror.setScale(spec.getScale());
                mirror.setLookAtPlayer(spec.isLookAtPlayer());
                mirror.setVisibilityRule(spec.getVisibilityRule());
                backend.upsertAnchor(mirror, display, PhoenixNpcBackend.GROUP_STORY, skin, null, null);
            }
        }
        return ok;
    }

    public SignedSkinVariant resolveSkinVariant(String skinId) {
        if (skinProcessor == null || skinId == null) return SignedSkinVariant.EMPTY;
        String[] p = skinProcessor.getSignedSkin(skinId, "spawn_main");
        String[] s = skinProcessor.getSignedSkin(skinId, "spawn_snow");
        String[] b = skinProcessor.getSignedSkin(skinId, "spawn_bw");
        return new SignedSkinVariant(
                p != null ? p[0] : "", p != null ? p[1] : "",
                s != null ? s[0] : "", s != null ? s[1] : "",
                b != null ? b[0] : "", b != null ? b[1] : ""
        );
    }

    private void backupLegacyYaml(List<String> notes) {
        try {
            File npcDir = new File(plugin.getDataFolder(), "npc");
            String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
            File backupDir = new File(new File(npcDir, "_legacy_backup"), stamp);
            if (!backupDir.exists()) backupDir.mkdirs();

            for (String name : List.of("locations_live.yml", "custom_stages.yml", "zones.yml", "decorations.yml")) {
                File src = new File(npcDir, name);
                if (src.exists()) {
                    Files.copy(src.toPath(), new File(backupDir, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            notes.add("Legacy backup saved under plugins/DCEssentials/npc/_legacy_backup/" + stamp);
        } catch (Exception e) {
            notes.add("Warning: backup partial (" + e.getMessage() + ")");
        }
    }

    private static boolean isSpawnWorld(String wName) {
        if (wName == null) return false;
        String l = wName.toLowerCase(Locale.ROOT);
        return l.equals("main") || l.equals("snow") || l.equals("bw")
                || l.contains("spawn_main") || l.contains("spawn_snow") || l.contains("spawn_bw");
    }

    private static boolean isCliffOrBogusCoord(String charId, Location loc) {
        String w = loc.getWorld() != null ? loc.getWorld().getName().toLowerCase(Locale.ROOT) : "";
        // Reject old mis-calibrated -3.5, 131, 181.5 blackmarket point or extreme void coords
        if (w.contains("lowercity") && Math.abs(loc.getX() - (-3.5)) < 4.0 && Math.abs(loc.getZ() - 181.5) < 4.0) {
            return true;
        }
        return loc.getY() < -64.0 || loc.getY() > 380.0;
    }

    public record CleanupReport(
            int citizensRemoved,
            int orphanStandsRemoved,
            int tempWalkersRemoved,
            int crowdCitizensPreserved
    ) {}

    public CleanupReport runLegacyCleanup(CommandSender initiator) {
        int citizensRemoved = 0;
        int crowdPreserved = 0;
        boolean hasCitizens = Bukkit.getPluginManager().isPluginEnabled("Citizens") && CitizensAPI.hasImplementation();
        if (hasCitizens) {
            List<NPC> toDestroy = new ArrayList<>();
            for (NPC npc : new ArrayList<NPC>() {{ for (NPC n : CitizensAPI.getNPCRegistry()) add(n); }}) {
                int cid = npc.getId();
                boolean isTempWalker = npc.data().has("temp_walker");
                boolean isDeco = npc.data().has("dcnpc_deco_id");
                boolean isTaggedStory = npc.data().has("dcnpc_id") || npc.data().has("dcnpc_mode");
                if (cid == 858 || cid == 934 || cid == 15257 || (!isDeco && !isTempWalker && isAiOrCrowdCitizens(npc))) {
                    crowdPreserved++;
                    continue;
                }
                if (isTempWalker || isDeco || isTaggedStory) {
                    toDestroy.add(npc);
                    continue;
                }
                String stripped = org.bukkit.ChatColor.stripColor(npc.getName());
                if (stripped != null && !stripped.isBlank()) {
                    String key = stripped.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
                    if (arcRegistry.getCharacter(key) != null) {
                        toDestroy.add(npc);
                        continue;
                    }
                }
                crowdPreserved++;
            }
            for (NPC npc : toDestroy) {
                try {
                    npc.destroy();
                    citizensRemoved++;
                } catch (Throwable ignored) {}
            }
            if (citizensRemoved > 0) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "citizens save");
            }
        }

        // Remove orphaned Citizens/HologramTrait armor stands leftover around story/deco anchors
        int standsRemoved = 0;
        Set<String> charNames = new HashSet<>();
        for (NpcCharacter ch : arcRegistry.getAllCharacters()) {
            charNames.add(ch.getShortName().toLowerCase(Locale.ROOT));
            charNames.add(ch.getId().toLowerCase(Locale.ROOT));
        }
        for (World w : Bukkit.getWorlds()) {
            for (org.bukkit.entity.ArmorStand stand : w.getEntitiesByClass(org.bukkit.entity.ArmorStand.class)) {
                if (!stand.isMarker() || !stand.isInvisible()) continue;
                String rawName = stand.getCustomName();
                if (rawName == null || rawName.isBlank()) continue;
                String plain = org.bukkit.ChatColor.stripColor(rawName).toLowerCase(Locale.ROOT);
                boolean looksLegacy = plain.contains("temp_walker")
                        || plain.contains("ʀᴇꜱɪꜱᴛᴀɴᴄᴇ")
                        || plain.contains("ᴜɴᴅᴇʀᴡᴏʀʟᴅ")
                        || plain.contains("ᴄᴀꜱɪɴᴏ")
                        || plain.contains("ᴇᴍᴘɪʀᴇ")
                        || plain.contains("ᴀʙʏꜱꜱᴀʟ");
                if (!looksLegacy) {
                    for (String name : charNames) {
                        if (plain.equals(name) || plain.startsWith(name + " ")) {
                            // Check if near any registered anchor
                            Location sl = stand.getLocation();
                            for (NpcAnchorSpec a : arcRegistry.getAllAnchors()) {
                                Location al = a.toLocation();
                                if (al != null && al.getWorld().equals(w) && al.distanceSquared(sl) <= 16.0) {
                                    looksLegacy = true;
                                    break;
                                }
                            }
                            if (looksLegacy) break;
                        }
                    }
                }
                if (looksLegacy) {
                    stand.remove();
                    standsRemoved++;
                }
            }
        }

        // Remove any dangling temporary walk_ NPCs in PhoenixNPCs
        int tempWalkersRemoved = 0;
        if (backend.isAvailable()) {
            try {
                com.phoenixplugins.phoenixnpcs.PhoenixNPCs core = (com.phoenixplugins.phoenixnpcs.PhoenixNPCs) Bukkit.getPluginManager().getPlugin("PhoenixNPCs");
                if (core != null && core.getNpcsManager() != null) {
                    for (com.phoenixplugins.phoenixnpcs.managers.npc.Npc pNpc : new ArrayList<>(core.getNpcsManager().getNpcs())) {
                        String id = pNpc.getIdentifier();
                        if (id != null && id.startsWith("walk_")) {
                            core.getNpcsManager().remove(pNpc);
                            tempWalkersRemoved++;
                        }
                    }
                }
            } catch (Throwable ignored) {}
            for (org.bukkit.entity.Player online : Bukkit.getOnlinePlayers()) {
                backend.clearWalkOverrides(online.getUniqueId());
                backend.syncPlayerView(online);
            }
        }

        CleanupReport rep = new CleanupReport(citizensRemoved, standsRemoved, tempWalkersRemoved, crowdPreserved);
        if (initiator != null) {
            DCMessage.sendGeneral(initiator, "Legacy NPC Cleanup Complete:");
            initiator.sendMessage("  • Legacy Story/Deco/Walker Citizens removed: " + rep.citizensRemoved());
            initiator.sendMessage("  • Orphaned Hologram ArmorStands removed: " + rep.orphanStandsRemoved());
            initiator.sendMessage("  • Dangling Temp Walkers cleared: " + rep.tempWalkersRemoved());
            initiator.sendMessage("  • Crowd / AI / VIP Citizens untouched: " + rep.crowdCitizensPreserved());
        }
        return rep;
    }

    private static boolean isAiOrCrowdCitizens(NPC npc) {
        if (npc == null) return true;
        return npc.data().has("dce_slums_ai_actor")
                || npc.data().has("dce_slums_patrol_guard")
                || npc.data().has("dce_slums_port_ai_actor")
                || npc.data().has("dce_slums_port_sentinel")
                || npc.data().has("dce_club_ai_patron")
                || npc.data().has("dce_club_ai_bouncer")
                || npc.data().has("dce_club_ai_dj")
                || npc.data().has("dce_smuggler_npc")
                || npc.data().has("dce_bounty_npc")
                || npc.data().has("dce_casino_butler")
                || npc.data().has("dce_casino_dancer")
                || npc.data().has("dce_casino_staff")
                || npc.data().has("dce_casino_catwalk");
    }
}
