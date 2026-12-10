package dc.dcessentials.modules.abyssal;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.*;

/**
 * Interactive Memory Mirrors across Corvus's Sunken Town ({@code islands / abyssal}).
 * Reveals lore fragments of Corvus's past and provides designated Exit Mirror extraction
 * back to LowerCity.
 */
public class AbyssalMirrorService {

    public static final class MirrorAnchor {
        public final String id;
        public String title;
        public String worldName;
        public double x;
        public double y;
        public double z;
        public float yaw;
        public float pitch;
        public boolean exitMirror;
        public @Nullable String targetMirrorId;
        public final List<String> memoryLines = new ArrayList<>();

        public MirrorAnchor(String id, String title, String worldName, double x, double y, double z, boolean exitMirror) {
            this(id, title, worldName, x, y, z, 0.0f, 0.0f, exitMirror, null);
        }

        public MirrorAnchor(String id, String title, String worldName, double x, double y, double z,
                            float yaw, float pitch, boolean exitMirror, @Nullable String targetMirrorId) {
            this.id = id;
            this.title = title;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.exitMirror = exitMirror;
            this.targetMirrorId = targetMirrorId;
        }

        public @Nullable Location toLocation() {
            World w = AbyssalConfig.findWorld(worldName);
            return w != null ? new Location(w, x, y, z, yaw, pitch) : null;
        }

        public double distanceSquared(Location other) {
            if (other == null || other.getWorld() == null || !other.getWorld().getName().equalsIgnoreCase(worldName)) {
                return Double.MAX_VALUE;
            }
            double dx = other.getX() - x;
            double dy = other.getY() - y;
            double dz = other.getZ() - z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    private static final Particle.DustOptions MIRROR_SHIMMER = new Particle.DustOptions(Color.fromRGB(165, 243, 252), 1.0f);
    private static final Particle.DustOptions EXIT_SHIMMER = new Particle.DustOptions(Color.fromRGB(192, 132, 252), 1.15f);

    private static final List<List<String>> DEFAULT_MEMORY_POOL = List.of(
            List.of(
                    "Ripples fracture across the glass — two silhouettes hold a lantern above a flooded cobble lane.",
                    "A child's voice echoes faintly: \"Don't look at the roof fractures, Corvus. Keep walking toward the square.\""
            ),
            List.of(
                    "Frost creeps inward from the silvered frame. You glimpse an unbroken sky before the Sinkhole claimed the ward.",
                    "Behind the reflections, someone whispered a promise to return with a Sovereign suit."
            ),
            List.of(
                    "Stained cyan crystal light hums inside the glass — the old Monument once heated the whole sunken district.",
                    "Two small handprints linger in condensation on the mirror's corner, fading as you lean closer."
            ),
            List.of(
                    "You see the Plaza not as ruins, but bright with market lanterns and chalk drawings on slate.",
                    "A lullaby hums out of phase with the cavern air, then dissolves into quiet crystal chimes."
            )
    );

    private final DCCosmetics plugin;
    private final AbyssalConfig config;
    private final AbyssalInventoryStore inventoryStore;
    private final AbyssalAudioEngine audioEngine;
    private final File mirrorsFile;

    private final Map<String, MirrorAnchor> mirrors = new LinkedHashMap<>();
    private final Map<UUID, Long> interactCooldownMs = new HashMap<>();
    private BukkitTask shimmerTask;

    public AbyssalMirrorService(DCCosmetics plugin, AbyssalConfig config,
                                AbyssalInventoryStore inventoryStore, AbyssalAudioEngine audioEngine) {
        this.plugin = plugin;
        this.config = config;
        this.inventoryStore = inventoryStore;
        this.audioEngine = audioEngine;
        this.mirrorsFile = new File(config.getBaseDir(), "mirrors.yml");
    }

    public void load() {
        mirrors.clear();
        if (!mirrorsFile.exists()) {
            save();
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(mirrorsFile);
        ConfigurationSection sec = cfg.getConfigurationSection("mirrors");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection node = sec.getConfigurationSection(key);
            if (node == null) continue;
            MirrorAnchor anchor = new MirrorAnchor(
                    key.toLowerCase(Locale.ROOT),
                    node.getString("title", "Abyssal Wormhole"),
                    node.getString("world", config.getAbyssalWorldName()),
                    node.getDouble("x"),
                    node.getDouble("y"),
                    node.getDouble("z"),
                    (float) node.getDouble("yaw", 0.0),
                    (float) node.getDouble("pitch", 0.0),
                    node.getBoolean("exit-mirror", false),
                    node.getString("target-id", null)
            );
            anchor.memoryLines.addAll(node.getStringList("memory-lines"));
            mirrors.put(anchor.id, anchor);
        }
    }

    public void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (MirrorAnchor anchor : mirrors.values()) {
            String path = "mirrors." + anchor.id;
            cfg.set(path + ".title", anchor.title);
            cfg.set(path + ".world", anchor.worldName);
            cfg.set(path + ".x", anchor.x);
            cfg.set(path + ".y", anchor.y);
            cfg.set(path + ".z", anchor.z);
            cfg.set(path + ".yaw", anchor.yaw);
            cfg.set(path + ".pitch", anchor.pitch);
            cfg.set(path + ".exit-mirror", anchor.exitMirror);
            if (anchor.targetMirrorId != null && !anchor.targetMirrorId.isBlank()) {
                cfg.set(path + ".target-id", anchor.targetMirrorId);
            }
            cfg.set(path + ".memory-lines", new ArrayList<>(anchor.memoryLines));
        }
        try {
            cfg.save(mirrorsFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[Abyssal] Failed saving mirrors.yml: " + e.getMessage());
        }
    }

    public void start() {
        stop();
        load();
        shimmerTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickMirrorShimmers, 20L, 12L);
    }

    public void stop() {
        if (shimmerTask != null) {
            shimmerTask.cancel();
            shimmerTask = null;
        }
        save();
    }

    public MirrorAnchor addMirror(String id, Location loc, boolean exitMirror, @Nullable String title) {
        String key = id.trim().toLowerCase(Locale.ROOT);
        MirrorAnchor anchor = new MirrorAnchor(
                key,
                title != null && !title.isBlank() ? title : (exitMirror ? "Rift Exit Wormhole" : "Abyssal Wormhole"),
                loc.getWorld().getName(),
                loc.getX(), loc.getY(), loc.getZ(),
                loc.getYaw(), loc.getPitch(),
                exitMirror,
                null
        );
        if (!exitMirror) {
            int idx = Math.floorMod(mirrors.size(), DEFAULT_MEMORY_POOL.size());
            anchor.memoryLines.addAll(DEFAULT_MEMORY_POOL.get(idx));
        }
        mirrors.put(key, anchor);
        save();
        return anchor;
    }

    public boolean removeMirror(String id) {
        if (id == null) return false;
        boolean removed = mirrors.remove(id.trim().toLowerCase(Locale.ROOT)) != null;
        if (removed) save();
        return removed;
    }

    public Map<String, MirrorAnchor> getMirrors() {
        return Collections.unmodifiableMap(mirrors);
    }

    public int getMirrorCount() {
        return mirrors.size();
    }

    public @Nullable MirrorAnchor findNearestMirror(@Nullable Location targetLoc, double maxRadius) {
        if (targetLoc == null || targetLoc.getWorld() == null || mirrors.isEmpty()) return null;
        double maxDistSq = maxRadius * maxRadius;
        MirrorAnchor best = null;
        double bestDistSq = maxDistSq;
        for (MirrorAnchor anchor : mirrors.values()) {
            double d2 = anchor.distanceSquared(targetLoc);
            if (d2 <= bestDistSq) {
                bestDistSq = d2;
                best = anchor;
            }
        }
        return best;
    }

    public boolean linkMirror(String fromId, String toId) {
        if (fromId == null || toId == null) return false;
        MirrorAnchor from = mirrors.get(fromId.trim().toLowerCase(Locale.ROOT));
        MirrorAnchor to = mirrors.get(toId.trim().toLowerCase(Locale.ROOT));
        if (from == null || to == null || from == to) return false;
        from.targetMirrorId = to.id;
        save();
        return true;
    }

    public boolean handleMirrorStep(Player player, Location to, AbyssalManager manager) {
        if (mirrors.isEmpty() || player == null) return false;
        MirrorAnchor near = findNearestMirror(to, 1.45);
        if (near == null) return false;
        return triggerWormholeWarp(player, near, manager);
    }

    /**
     * Handles player interaction with a registered Abyssal Wormhole / Exit Rift.
     * Returns true if a wormhole handled the interaction.
     */
    public boolean handleMirrorInteract(Player player, Location targetLoc, AbyssalManager manager) {
        MirrorAnchor anchor = findNearestMirror(targetLoc, 2.75);
        if (anchor == null) return false;
        return triggerWormholeWarp(player, anchor, manager);
    }

    private boolean triggerWormholeWarp(Player player, MirrorAnchor anchor, AbyssalManager manager) {
        long now = System.currentTimeMillis();
        Long last = interactCooldownMs.get(player.getUniqueId());
        if (last != null && (now - last) < 3500L) {
            return true;
        }
        interactCooldownMs.put(player.getUniqueId(), now);

        Location fxLoc = anchor.toLocation();
        if (fxLoc != null && fxLoc.getWorld() != null) {
            spawnWormholeVortex(fxLoc, anchor.exitMirror);
            audioEngine.playMirrorVision(player, fxLoc);
        }

        if (anchor.exitMirror) {
            DCMessage.sendQuest(player, "Space folds inside the rift, pulling you back out toward LowerCity...");
            manager.extractPlayerToLowerCity(player);
            return true;
        }

        // Resolve linked destination or cycle/randomly pick another Rift Wormhole in the Abyssal map
        MirrorAnchor destAnchor = null;
        if (anchor.targetMirrorId != null) {
            destAnchor = mirrors.get(anchor.targetMirrorId.toLowerCase(Locale.ROOT));
        }
        if (destAnchor == null) {
            List<MirrorAnchor> others = mirrors.values().stream()
                    .filter(m -> !m.id.equals(anchor.id) && !m.exitMirror && m.toLocation() != null)
                    .toList();
            if (!others.isEmpty()) {
                destAnchor = others.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(others.size()));
            }
        }

        inventoryStore.recordDiscoveredMirror(player.getUniqueId(), anchor.id);
        if (plugin != null && plugin.getNpcDialogueEngine() != null
                && plugin.getNpcDialogueEngine().getMemoryShardService() != null) {
            plugin.getNpcDialogueEngine().getMemoryShardService().unlockNextMirrorMemory(player, anchor.id);
        }
        player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.NAUSEA, 48, 0, true, false, false));
        player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.BLINDNESS, 14, 0, true, false, false));
        player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOW_FALLING, 28, 0, true, false, false));

        if (destAnchor != null && destAnchor.toLocation() != null) {
            Location warpLoc = destAnchor.toLocation();
            spawnWormholeVortex(warpLoc, false);
            manager.performSafeInternalTeleport(player, warpLoc, true);
            player.playSound(warpLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.85f, 0.65f);
            player.playSound(warpLoc, Sound.BLOCK_BEACON_AMBIENT, 0.7f, 1.65f);
            player.showTitle(Title.title(
                    ColorUtil.toComponent("&#C084FC" + destAnchor.title),
                    ColorUtil.toComponent("&#BAE6FDReality ripples as you phase across the rift"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1400), Duration.ofMillis(450))
            ));
        } else {
            player.showTitle(Title.title(
                    ColorUtil.toComponent("&#C084FC" + anchor.title),
                    ColorUtil.toComponent("&#E2E8FDPlace another wormhole (/abyssal mirror add) to open a warp link"),
                    Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(2000), Duration.ofMillis(500))
            ));
        }

        if (!anchor.memoryLines.isEmpty()) {
            DCMessage.sendQuest(player, anchor.memoryLines.get(0));
        }
        return true;
    }

    private static void spawnWormholeVortex(Location center, boolean exit) {
        World w = center.getWorld();
        if (w == null) return;
        Particle.DustOptions opt = exit ? EXIT_SHIMMER : MIRROR_SHIMMER;
        for (int i = 0; i < 16; i++) {
            double ang = (Math.PI * 2.0 * i) / 16.0;
            double rad = 0.65 + (i % 3) * 0.25;
            w.spawnParticle(Particle.DUST, center.getX() + Math.cos(ang) * rad,
                    center.getY() + 0.35 + (i * 0.08), center.getZ() + Math.sin(ang) * rad,
                    1, 0.04, 0.04, 0.04, 0.0, opt);
        }
        w.spawnParticle(Particle.PORTAL, center.clone().add(0, 1.0, 0), 28, 0.45, 0.75, 0.45, 0.35);
        w.spawnParticle(Particle.END_ROD, center.clone().add(0, 0.9, 0), 10, 0.35, 0.55, 0.35, 0.03);
    }

    private void tickMirrorShimmers() {
        if (mirrors.isEmpty()) return;
        for (MirrorAnchor anchor : mirrors.values()) {
            Location loc = anchor.toLocation();
            if (loc == null || loc.getWorld() == null || !loc.getChunk().isLoaded()) continue;
            boolean nearPlayer = false;
            for (Player p : loc.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(loc) <= 48.0 * 48.0) {
                    nearPlayer = true;
                    break;
                }
            }
            if (!nearPlayer) continue;

            Particle.DustOptions opt = anchor.exitMirror ? EXIT_SHIMMER : MIRROR_SHIMMER;
            double angle = (System.currentTimeMillis() / 160.0) % (Math.PI * 2.0);
            loc.getWorld().spawnParticle(Particle.DUST, loc.getX() + Math.cos(angle) * 0.55,
                    loc.getY() + 0.95, loc.getZ() + Math.sin(angle) * 0.55, 2, 0.08, 0.15, 0.08, 0.0, opt);
            loc.getWorld().spawnParticle(Particle.PORTAL, loc.clone().add(0, 1.0, 0), 3, 0.25, 0.45, 0.25, 0.08);
            if (anchor.exitMirror) {
                loc.getWorld().spawnParticle(Particle.END_ROD, loc.clone().add(0, 1.0, 0), 2, 0.2, 0.4, 0.2, 0.01);
            }
        }
    }
}
