package dc.dcessentials.modules.guilds.service;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.guilds.model.BastionNode;
import dc.dcessentials.modules.guilds.model.GuildBastion;
import dc.dcessentials.modules.guilds.model.RaidDeployable;
import dc.dcessentials.modules.items.util.FontImageUtil;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;

import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Maintains lightweight TextDisplay status holograms above Guild Cores, Mini Extractors,
 * and Turrets using Dragoncote chromatic progress bars.
 */
public class BastionHologramService {

    public static final String BASTION_HOLO_TAG = "dce_bastion_holo";

    private final DCCosmetics plugin;
    private final Map<String, UUID> displayByKey = new ConcurrentHashMap<>();

    public BastionHologramService(DCCosmetics plugin) {
        this.plugin = plugin;
    }

    public int purgeOrphanedHolograms() {
        int removed = 0;
        for (World w : Bukkit.getWorlds()) {
            for (Entity ent : w.getEntitiesByClass(TextDisplay.class)) {
                if (!(ent instanceof TextDisplay td)) continue;
                if (displayByKey.containsValue(td.getUniqueId())) continue;
                if (td.getScoreboardTags().contains(BASTION_HOLO_TAG) || looksLikeBastionStatusDisplay(td)) {
                    td.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    private boolean looksLikeBastionStatusDisplay(TextDisplay td) {
        if (td == null || td.text() == null) return false;
        String plain = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(td.text());
        if (plain == null || plain.isBlank()) return false;
        return plain.contains("Mini Extractor")
                || plain.contains("Laser Turret")
                || plain.contains("Cryo Turret")
                || plain.contains("Mortar Turret")
                || plain.contains("Siege Turret")
                || plain.contains("Aegis Shield")
                || plain.contains("EMP Beacon")
                || plain.contains("✖ NO POWER")
                || plain.contains("⚡ ONLINE")
                || plain.contains("FORTIFIED")
                || plain.contains("SIEGE OPEN");
    }

    public void cleanupAll() {
        for (UUID id : displayByKey.values()) {
            Entity ent = Bukkit.getEntity(id);
            if (ent != null) ent.remove();
        }
        displayByKey.clear();
        for (World w : Bukkit.getWorlds()) {
            for (Entity ent : w.getEntitiesByClass(TextDisplay.class)) {
                if (ent.getScoreboardTags().contains(BASTION_HOLO_TAG)) {
                    ent.remove();
                }
            }
        }
    }

    public void refreshAll(Collection<GuildBastion> bastions, Collection<RaidDeployable> deployables, boolean siegeOpen) {
        if (!Bukkit.isPrimaryThread()) return;
        Set<String> validKeys = new HashSet<>();
        for (GuildBastion b : bastions) {
            validKeys.add("core:" + b.getId());
            for (BastionNode node : b.getNodes()) {
                if (node.getType().isExtractor() || node.getType().isTurret()) {
                    validKeys.add("node:" + node.getNodeId());
                }
            }
        }
        if (deployables != null) {
            for (RaidDeployable d : deployables) {
                validKeys.add("raid:" + d.getId());
            }
        }
        Iterator<Map.Entry<String, UUID>> it = displayByKey.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, UUID> entry = it.next();
            if (!validKeys.contains(entry.getKey())) {
                Entity ent = Bukkit.getEntity(entry.getValue());
                if (ent != null) ent.remove();
                it.remove();
            }
        }
        for (GuildBastion b : bastions) {
            refreshBastion(b, siegeOpen);
        }
        if (deployables != null) {
            for (RaidDeployable d : deployables) {
                refreshDeployable(d);
            }
        }
        purgeOrphanedHolograms();
    }

    public void refreshAll(Collection<GuildBastion> bastions, boolean siegeOpen) {
        refreshAll(bastions, null, siegeOpen);
    }

    public void removeDeployableHologram(RaidDeployable dep) {
        if (dep == null) return;
        removeKey("raid:" + dep.getId());
        Location dLoc = dep.toLocation();
        if (dLoc != null && dLoc.getWorld() != null && dLoc.getChunk().isLoaded()) {
            Location holoLoc = dLoc.clone().add(0, 1.75, 0);
            for (Entity ent : dLoc.getWorld().getNearbyEntities(holoLoc, 1.35, 2.2, 1.35)) {
                if (ent instanceof TextDisplay && ent.getScoreboardTags().contains(BASTION_HOLO_TAG)
                        && !displayByKey.containsValue(ent.getUniqueId())) {
                    ent.remove();
                }
            }
        }
    }

    public void refreshDeployable(RaidDeployable dep) {
        if (dep == null) return;
        Location loc = dep.toLocation();
        if (loc == null || !loc.getChunk().isLoaded()) return;

        long now = System.currentTimeMillis();
        long remSec = dep.getExpiresAt() > 0L ? Math.max(0L, (dep.getExpiresAt() - now) / 1000L) : 0L;
        String label = switch (dep.getType()) {
            case AEGIS_SHIELD -> {
                double ratio = dep.getMaxHp() > 0 ? dep.getHp() / dep.getMaxHp() : 0.0;
                String bar = FontImageUtil.buildSegmentedBar("prog_bar", ratio, 8);
                yield "&#38BDF8&lAegis Shield &8(" + dep.getOwnerName() + ")\n"
                        + bar + " &#38BDF8" + Math.round(dep.getHp()) + "&7/&f" + Math.round(dep.getMaxHp()) + " ✦";
            }
            case EMP_BEACON -> "&#A855F7&lEMP Beacon\n&#FDE047⚡ JAMMING &8| &f" + remSec + "s";
            default -> "&#F97316&lSiege Turret\n&#EF4444⚔ ACTIVE &8| &f"
                    + Math.round(dep.getHp()) + "/" + Math.round(dep.getMaxHp()) + " HP &8| &7" + remSec + "s";
        };
        upsert("raid:" + dep.getId(), loc.clone().add(0, 1.75, 0), label);
    }

    public void removeBastionHolograms(GuildBastion bastion) {
        if (bastion == null) return;
        removeKey("core:" + bastion.getId());
        for (BastionNode node : bastion.getNodes()) {
            removeNodeHologram(node);
        }
    }

    public void removeNodeHologram(UUID nodeId) {
        if (nodeId != null) {
            removeKey("node:" + nodeId);
        }
    }

    public void removeNodeHologram(BastionNode node) {
        if (node == null) return;
        removeKey("node:" + node.getNodeId());
        Location nLoc = node.toLocation();
        if (nLoc != null && nLoc.getWorld() != null && nLoc.getChunk().isLoaded()) {
            Location holoLoc = nLoc.clone().add(0, 1.65, 0);
            for (Entity ent : nLoc.getWorld().getNearbyEntities(holoLoc, 1.35, 2.2, 1.35)) {
                if (ent instanceof TextDisplay && ent.getScoreboardTags().contains(BASTION_HOLO_TAG)
                        && !displayByKey.containsValue(ent.getUniqueId())) {
                    ent.remove();
                }
            }
        }
    }

    public void refreshBastion(GuildBastion bastion, boolean siegeOpen) {
        if (bastion == null) return;
        Location coreLoc = bastion.getCoreLocation();
        if (coreLoc != null && coreLoc.getChunk().isLoaded()) {
            double ratio = bastion.getMaxCoreHp() > 0 ? bastion.getCoreHp() / bastion.getMaxCoreHp() : 0.0;
            String bar = FontImageUtil.buildSegmentedBar("prog_bar", ratio, 10);
            String state;
            if (bastion.isRebuilding()) {
                long remMin = Math.max(1L, (bastion.getRebuildUntil() - System.currentTimeMillis()) / 60000L);
                state = "&#38BDF8🛡 REBUILD (" + remMin + "m)";
            } else if (siegeOpen) {
                state = "&#EF4444⚔ SIEGE OPEN";
            } else {
                state = "&#34D399◆ FORTIFIED";
            }
            String text = "&#FBBF24&l" + bastion.getGuildName() + " &8| &#38BDF8Lv." + bastion.getCoreLevel()
                    + "\n" + bar + " &f" + Math.round(bastion.getCoreHp()) + "&7/&f" + Math.round(bastion.getMaxCoreHp())
                    + "\n" + state;
            upsert("core:" + bastion.getId(), coreLoc.clone().add(0, 2.35, 0), text);
        }

        for (BastionNode candidate : bastion.getNodes()) {
            if (!candidate.getType().isExtractor() && !candidate.getType().isTurret()) continue;
            Location nLoc = candidate.toLocation();
            if (nLoc == null || !nLoc.getChunk().isLoaded()) continue;

            String pwr;
            if (candidate.getType().isTurret() && bastionJammedCheck(candidate)) {
                pwr = "&#A855F7✖ EMP JAMMED";
            } else {
                pwr = candidate.isPowered() ? "&#34D399⚡ ONLINE" : "&#EF4444✖ NO POWER";
            }
            String line2;
            if (candidate.getType().isExtractor()) {
                line2 = pwr + " &8| &#FACC15$" + Math.round(candidate.getStoredCoins())
                        + " &8| &#38BDF8" + candidate.getStoredMicro() + " 🗲";
            } else {
                line2 = pwr + " &8| &f" + Math.round(candidate.getHp()) + "/" + Math.round(candidate.getMaxHp()) + " HP";
            }
            String label = candidate.getType().getHexColor() + "&l" + candidate.getType().getShortName() + "\n" + line2;
            upsert("node:" + candidate.getNodeId(), nLoc.clone().add(0, 1.65, 0), label);
        }
    }

    private boolean bastionJammedCheck(BastionNode node) {
        var bm = plugin != null ? plugin.getBastionManager() : null;
        return bm != null && bm.isTurretJammed(node);
    }

    private void upsert(String key, Location loc, String rawText) {
        if (loc == null || loc.getWorld() == null || !loc.getChunk().isLoaded()) return;
        UUID existingId = displayByKey.get(key);
        TextDisplay td = null;
        if (existingId != null) {
            Entity e = Bukkit.getEntity(existingId);
            if (e instanceof TextDisplay found && found.isValid()) {
                td = found;
            }
        }

        // Adopt any untracked duplicate hologram already sitting on this exact anchor, or purge extras
        for (Entity nearby : loc.getWorld().getNearbyEntities(loc, 0.9, 1.5, 0.9)) {
            if (!(nearby instanceof TextDisplay found) || !found.getScoreboardTags().contains(BASTION_HOLO_TAG)) {
                continue;
            }
            UUID foundId = found.getUniqueId();
            boolean ownedElsewhere = false;
            for (Map.Entry<String, UUID> entry : displayByKey.entrySet()) {
                if (!entry.getKey().equals(key) && entry.getValue().equals(foundId)) {
                    ownedElsewhere = true;
                    break;
                }
            }
            if (ownedElsewhere) continue;

            if (td == null && found.isValid()) {
                td = found;
                displayByKey.put(key, foundId);
            } else if (!foundId.equals(td != null ? td.getUniqueId() : null)) {
                found.remove();
            }
        }

        if (td == null) {
            td = loc.getWorld().spawn(loc, TextDisplay.class, d -> {
                d.setBillboard(Display.Billboard.CENTER);
                d.setShadowed(true);
                d.setSeeThrough(false);
                d.setPersistent(false);
                d.setViewRange(0.55f);
                d.setBackgroundColor(Color.fromARGB(130, 15, 23, 42));
                d.addScoreboardTag(BASTION_HOLO_TAG);
            });
            displayByKey.put(key, td.getUniqueId());
        } else {
            if (td.isPersistent()) {
                td.setPersistent(false);
            }
            if (td.getLocation().distanceSquared(loc) > 0.04) {
                td.teleport(loc);
            }
        }
        td.text(ColorUtil.toComponent(rawText));
    }

    private void removeKey(String key) {
        UUID id = displayByKey.remove(key);
        if (id != null) {
            Entity ent = Bukkit.getEntity(id);
            if (ent != null) ent.remove();
        }
    }
}
