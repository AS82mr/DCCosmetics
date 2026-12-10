package dc.dcessentials.modules.npc.scene;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.npc.NpcCanonManager;
import dc.dcessentials.modules.npc.backend.NpcVisualBackend.SignedSkinVariant;
import dc.dcessentials.modules.npc.backend.PhoenixNpcBackend;
import dc.dcessentials.modules.npc.behavior.NpcBehaviorController;
import dc.dcessentials.modules.npc.model.DecorationNpc;
import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import dc.dcessentials.modules.npc.model.NpcEngineMode;
import dc.dcessentials.modules.npc.skin.SkinProcessor;
import dc.dcessentials.modules.npc.util.DragoncoteColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages out-of-storyline Decoration / Ambient DCNPCs backed cleanly by PhoenixNPCs
 * ({@link PhoenixNpcBackend#GROUP_DECO}) with Skin, ModelEngine, Multi-World Spawn Sync,
 * and click ambient speech bubbles without any Citizens server-entity overhead.
 */
public class DecorationManager {

    private final File file;
    private final Map<String, DecorationNpc> decorations = new LinkedHashMap<>();
    private final Map<UUID, Long> talkCooldown = new ConcurrentHashMap<>();

    private NpcCanonManager canonManager;
    private SkinProcessor skinProcessor;
    private NpcBehaviorController behaviorController;

    public DecorationManager() {
        File npcDir = new File(DCCosmetics.getInstance().getDataFolder(), "npc");
        if (!npcDir.exists()) npcDir.mkdirs();
        this.file = new File(npcDir, "decorations.yml");
    }

    public void setManagers(NpcCanonManager canonManager, SkinProcessor skinProcessor, NpcBehaviorController behaviorController) {
        this.canonManager = canonManager;
        this.skinProcessor = skinProcessor;
        this.behaviorController = behaviorController;
    }

    public void load() {
        decorations.clear();
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = cfg.getConfigurationSection("decorations");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            DecorationNpc deco = DecorationNpc.loadFrom(id, sec.getConfigurationSection(id));
            if (deco != null) {
                decorations.put(deco.getId(), deco);
                if (skinProcessor != null) {
                    skinProcessor.ensureDirectory(deco.getSkinId());
                }
            }
        }
        DCCosmetics.getInstance().getLogger().info("[DecorationManager] Loaded " + decorations.size() + " Decoration NPCs (PhoenixNPCs).");
    }

    public void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (DecorationNpc deco : decorations.values()) {
            ConfigurationSection sec = cfg.createSection("decorations." + deco.getId());
            deco.saveTo(sec);
        }
        try {
            cfg.save(file);
        } catch (IOException e) {
            DCCosmetics.getInstance().getLogger().warning("[DecorationManager] Failed saving decorations.yml: " + e.getMessage());
        }
    }

    public DecorationNpc getDecoration(String id) {
        if (id == null) return null;
        String clean = stripMirrorSuffix(id).replaceFirst("^deco_", "");
        DecorationNpc exact = decorations.get(id.toLowerCase());
        return exact != null ? exact : decorations.get(clean.toLowerCase());
    }

    public Collection<DecorationNpc> getAllDecorations() {
        return Collections.unmodifiableCollection(decorations.values());
    }

    public DecorationNpc createDecoration(String rawId, String displayName, Location loc) {
        String cleanId = rawId.toLowerCase().replaceAll("[^a-z0-9_\\-]", "_");
        if (cleanId.isEmpty()) cleanId = "deco_" + (decorations.size() + 1);
        if (decorations.containsKey(cleanId)) {
            int n = 2;
            while (decorations.containsKey(cleanId + "_" + n)) n++;
            cleanId = cleanId + "_" + n;
        }
        DecorationNpc deco = new DecorationNpc(cleanId, displayName, loc);
        decorations.put(cleanId, deco);
        if (skinProcessor != null) skinProcessor.ensureDirectory(deco.getSkinId());
        save();
        syncDecorationInstances(deco);
        return deco;
    }

    public boolean deleteDecoration(String id) {
        DecorationNpc deco = decorations.remove(id.toLowerCase());
        if (deco == null) return false;
        removePhoenixInstances(deco.getId());
        save();
        return true;
    }

    public void removePhoenixInstances(String decoId) {
        var backend = DCCosmetics.getInstance().getPhoenixNpcBackend();
        if (backend == null || !backend.isAvailable()) return;
        String base = "deco_" + decoId.toLowerCase(Locale.ROOT);
        backend.removeAnchor(base);
        backend.removeAnchor(base + "__snow");
        backend.removeAnchor(base + "__bw");
    }

    public void syncAllDecorations() {
        for (DecorationNpc deco : decorations.values()) {
            syncDecorationInstances(deco);
        }
    }

    public void syncDecorationInstances(DecorationNpc deco) {
        if (deco == null) return;
        var backend = DCCosmetics.getInstance().getPhoenixNpcBackend();
        if (backend == null || !backend.isAvailable()) return;

        Location anchor = deco.getAnchorLocation();
        if (anchor == null || anchor.getWorld() == null) return;

        List<String> targetWorlds = new ArrayList<>();
        String anchorWorld = anchor.getWorld().getName();
        if (deco.isSyncSpawnWorlds() && isSpawnDimension(anchorWorld) && canonManager != null) {
            targetWorlds.addAll(canonManager.getActiveSpawnWorlds());
        } else {
            targetWorlds.add(anchorWorld);
        }

        SignedSkinVariant skin = SignedSkinVariant.EMPTY;
        if (skinProcessor != null) {
            String[] p = skinProcessor.getSignedSkin(deco.getSkinId(), "spawn_main");
            String[] s = skinProcessor.getSignedSkin(deco.getSkinId(), "spawn_snow");
            String[] b = skinProcessor.getSignedSkin(deco.getSkinId(), "spawn_bw");
            skin = new SignedSkinVariant(
                    p != null ? p[0] : "", p != null ? p[1] : "",
                    s != null ? s[0] : "", s != null ? s[1] : "",
                    b != null ? b[0] : "", b != null ? b[1] : ""
            );
        }

        String baseAnchorId = "deco_" + deco.getId().toLowerCase(Locale.ROOT);
        for (String wName : targetWorlds) {
            World w = Bukkit.getWorld(wName);
            if (w == null) continue;
            String suffix = "";
            if (!wName.equalsIgnoreCase(anchorWorld)) {
                suffix = wName.toLowerCase(Locale.ROOT).contains("snow") ? "__snow" : "__bw";
            }
            NpcAnchorSpec spec = new NpcAnchorSpec(
                    baseAnchorId + suffix,
                    deco.getId(),
                    "deco",
                    wName,
                    wName,
                    anchor.getX(),
                    anchor.getY(),
                    anchor.getZ(),
                    anchor.getYaw(),
                    anchor.getPitch()
            );
            spec.setEngineMode(deco.getProfile().isModelEngine()
                    ? (deco.getProfile().getBakedModelId() != null ? NpcEngineMode.MODEL_ENGINE_BAKED : NpcEngineMode.MODEL_ENGINE_DYNAMIC)
                    : NpcEngineMode.PLAYER);
            spec.setModelId(deco.getProfile().resolveEffectiveModelId(wName.toLowerCase(Locale.ROOT).contains("bw")));
            spec.setIdleAnimation(deco.getProfile().getFixedAnimation());
            spec.setLookAtPlayer(true);

            String label = deco.isShowNameplate() ? deco.getDisplayName() : "&f";
            backend.upsertAnchor(spec, label, PhoenixNpcBackend.GROUP_DECO, skin, null, null);
        }
    }

    public void triggerAmbientDialogue(Player player, String decoId) {
        DecorationNpc deco = getDecoration(decoId);
        if (deco == null) return;
        long now = System.currentTimeMillis();
        long elapsed = now - talkCooldown.getOrDefault(player.getUniqueId(), 0L);
        if (elapsed < 2000L) {
            if (elapsed >= 400L) {
                double waitSec = Math.max(0.1, (2000L - elapsed) / 1000.0);
                player.sendActionBar(dc.dcessentials.core.util.ColorUtil.toComponent(
                        "&#FDE047Wait " + String.format(Locale.US, "%.1fs", waitSec) + " before interacting again."));
            }
            return;
        }
        talkCooldown.put(player.getUniqueId(), now);

        List<String> lines = deco.getAmbientLines();
        if (lines.isEmpty()) {
            player.spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().clone().add(0, 1.5, 0), 4, 0.25, 0.25, 0.25, 0);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.5f);
            return;
        }
        String quote = lines.get(ThreadLocalRandom.current().nextInt(lines.size()));
        String wName = player.getWorld().getName().toLowerCase();
        boolean isBw = wName.contains("bw") || wName.contains("void") || wName.contains("drain");
        String prefix = deco.getDisplayName();
        String msg = isBw
                ? DragoncoteColor.stripToGrayscale(prefix + " &7\" " + quote + "\"")
                : DragoncoteColor.colorize(prefix + " &f➜ <#E2F6A8>\"" + quote + "\"");
        player.sendMessage(msg);

        // Show message-only custom speech bubble slides on PhoenixNPCs interaction
        var backend = DCCosmetics.getInstance().getPhoenixNpcBackend();
        if (backend != null && backend.isAvailable()) {
            String base = "deco_" + deco.getId().toLowerCase(Locale.ROOT);
            String targetId = wName.contains("snow") && backend.hasAnchor(base + "__snow") ? base + "__snow"
                    : (isBw && backend.hasAnchor(base + "__bw") ? base + "__bw" : base);
            var slides = dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.buildOverheadBubbleSlides(
                    dc.dcessentials.modules.npc.model.NpcFactionTheme.resolveBubbleTheme(null, player.getWorld().getName(), null), quote, isBw);
            if (!backend.speakSlides(targetId, player, slides)) {
                backend.speak(targetId, player, DragoncoteColor.colorize(quote), 4);
            }
        }
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.6f, 1.5f);
    }

    private static String stripMirrorSuffix(String raw) {
        if (raw == null) return "";
        return raw.replaceFirst("__(snow|bw)$", "");
    }

    private boolean isSpawnDimension(String worldName) {
        if (worldName == null) return false;
        String l = worldName.toLowerCase();
        return l.equals("main") || l.equals("snow") || l.equals("bw")
                || l.contains("spawn_main") || l.contains("spawn_snow") || l.contains("spawn_bw");
    }
}
