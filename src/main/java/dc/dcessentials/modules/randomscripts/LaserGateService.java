package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.core.util.PluginPaths;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.randomscripts.gui.LaserGateGUI;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Dragoncote Holographic Laser Defense Grid & EMP Enforcer Engine ({@code RandomScripts/lasers.yml}).
 * <p>
 * Replaces legacy {@code laser.sk} with chunk-resilient {@link BlockDisplay} barrier rendering,
 * animated 10Hz scanner waves, proximity security crackles, zero-tunneling CCD collision across
 * {@link PlayerMoveEvent} / {@link VehicleMoveEvent} / {@link PlayerTeleportEvent}, native {@code emp_charge}
 * integration (both DCEItem & legacy EI), and persistent MythicMobs Imperial Enforcer pursuit.
 */
public class LaserGateService implements Listener, CommandExecutor, TabCompleter {

    public enum LaserStyle {
        MESH("mesh", "Mesh"),
        MATRIX("matrix", "Matrix"),
        SHEET("sheet", "Sheet"),
        BARS("bars", "Bars"),
        BEAMS("beams", "Beams"),
        DOUBLE("double", "Double"),
        HELIX("helix", "Helix"),
        SCANNER("scanner", "Scanner");

        public final String id;
        public final String label;
        LaserStyle(String id, String label) { this.id = id; this.label = label; }
        public LaserStyle next() { return values()[(ordinal() + 1) % values().length]; }
        public static LaserStyle fromString(@Nullable String raw) {
            if (raw == null) return MESH;
            for (LaserStyle s : values()) if (s.id.equalsIgnoreCase(raw) || s.name().equalsIgnoreCase(raw)) return s;
            return MESH;
        }
    }

    public enum StackMode {
        ALT_MESH_MATRIX("alt_mesh_matrix", "Mesh ⮂ Matrix"),
        UNIFORM("uniform", "Uniform"),
        ALT_MESH_SHEET("alt_mesh_sheet", "Mesh ⮂ Sheet"),
        ALT_MESH_BARS("alt_mesh_bars", "Mesh ⮂ Bars"),
        ALT_MATRIX_BARS("alt_matrix_bars", "Matrix ⮂ Bars"),
        ALT_SHEET_DOUBLE("alt_sheet_double", "Sheet ⮂ Double"),
        ALT_HELIX_SCANNER("alt_helix_scanner", "Helix ⮂ Scanner");

        public final String id;
        public final String label;
        StackMode(String id, String label) { this.id = id; this.label = label; }
        public StackMode next() { return values()[(ordinal() + 1) % values().length]; }
        public static StackMode fromString(@Nullable String raw) {
            if (raw == null) return ALT_MESH_MATRIX;
            for (StackMode m : values()) if (m.id.equalsIgnoreCase(raw) || m.name().equalsIgnoreCase(raw)) return m;
            return ALT_MESH_MATRIX;
        }
    }

    public enum AnimMode {
        PULSE("pulse", "Pulse & Sparks"),
        SCANNER_SWEEP("scanner_sweep", "Scanner Sweep"),
        OVERCHARGE_WAVE("overcharge_wave", "Overcharge Wave"),
        STATIC("static", "Static");

        public final String id;
        public final String label;
        AnimMode(String id, String label) { this.id = id; this.label = label; }
        public AnimMode next() { return values()[(ordinal() + 1) % values().length]; }
        public static AnimMode fromString(@Nullable String raw) {
            if (raw == null) return SCANNER_SWEEP;
            for (AnimMode a : values()) if (a.id.equalsIgnoreCase(raw) || a.name().equalsIgnoreCase(raw)) return a;
            return PULSE;
        }
    }

    public enum ColorPreset {
        CRIMSON("crimson", "Imperial Crimson", "&#FF1744", 0xFF1744, Material.RED_STAINED_GLASS),
        CYAN("cyan", "Corvus Cyan", "&#00E5FF", 0x00E5FF, Material.LIGHT_BLUE_STAINED_GLASS),
        PURPLE("purple", "Void Purple", "&#A855F7", 0xA855F7, Material.PURPLE_STAINED_GLASS),
        TOXIC("toxic", "Toxic Lime", "&#00E676", 0x00E676, Material.LIME_STAINED_GLASS),
        AMBER("amber", "Solar Amber", "&#FF9100", 0xFF9100, Material.ORANGE_STAINED_GLASS),
        PINK("pink", "Neon Pink", "&#FF007F", 0xFF007F, Material.MAGENTA_STAINED_GLASS),
        CRYO("cryo", "Cryo White", "&#E0F2FE", 0xE0F2FE, Material.WHITE_STAINED_GLASS);

        public final String id;
        public final String label;
        public final String hex;
        public final int rgb;
        public final Material glass;
        ColorPreset(String id, String label, String hex, int rgb, Material glass) {
            this.id = id; this.label = label; this.hex = hex; this.rgb = rgb; this.glass = glass;
        }
        public ColorPreset next() { return values()[(ordinal() + 1) % values().length]; }
        public static ColorPreset fromString(@Nullable String raw) {
            if (raw == null) return CRIMSON;
            String n = raw.trim().toLowerCase(Locale.ROOT);
            return switch (n) {
                case "blue", "cyan" -> CYAN;
                case "void", "purple" -> PURPLE;
                case "green", "toxic" -> TOXIC;
                case "orange", "amber" -> AMBER;
                case "pink", "magenta" -> PINK;
                case "white", "cryo" -> CRYO;
                default -> {
                    for (ColorPreset p : values()) if (p.id.equals(n)) yield p;
                    yield CRIMSON;
                }
            };
        }
    }

    public enum RailMaterial {
        NETHERITE("netherite_block", Material.NETHERITE_BLOCK, "Netherite"),
        MATCH_LASER("match_laser", Material.GLASS, "Match Laser Glass"),
        CRYING_OBSIDIAN("crying_obsidian", Material.CRYING_OBSIDIAN, "Crying Obsidian"),
        BLACKSTONE("polished_blackstone_bricks", Material.POLISHED_BLACKSTONE_BRICKS, "Blackstone Bricks"),
        SMOOTH_STONE("smooth_stone_slab", Material.SMOOTH_STONE_SLAB, "Smooth Stone"),
        IRON("iron_block", Material.IRON_BLOCK, "Iron Block"),
        NONE("none", Material.BARRIER, "None");

        public final String id;
        public final Material mat;
        public final String label;
        RailMaterial(String id, Material mat, String label) { this.id = id; this.mat = mat; this.label = label; }
        public RailMaterial next() { return values()[(ordinal() + 1) % values().length]; }
        public static RailMaterial fromString(@Nullable String raw) {
            if (raw == null) return NETHERITE;
            for (RailMaterial r : values()) if (r.id.equalsIgnoreCase(raw) || r.name().equalsIgnoreCase(raw)) return r;
            return NETHERITE;
        }
    }

    public static final class LaserGate {
        public final String id;
        public String worldName;
        public double p1x, p1y, p1z;
        public double p2x, p2y, p2z;
        public LaserStyle style = LaserStyle.MESH;
        public ColorPreset color = ColorPreset.CRIMSON;
        public boolean active = true;
        public boolean empLocked = false;
        public long empRestoreAtMs = 0L;
        public double damage = 4.0;
        public boolean push = true;
        public double pushForce = 1.25;
        public double density = 1.1;
        public RailMaterial railMat = RailMaterial.NETHERITE;
        public int stackCount = 1;
        public double rowHeight = 1.8;
        public StackMode stackMode = StackMode.ALT_MESH_MATRIX;
        public AnimMode animMode = AnimMode.SCANNER_SWEEP;
        public boolean glow = false;
        public boolean spawnEnforcers = true;
        public int enforcerCount = 2;
        public int empDurationSeconds = 30;

        // Cached geometry
        public double x1, z1, x2, z2, dx, dz, dist, distSq, ux, uz, nx, nz, minY, totalH;
        public float yaw;

        // Live runtime display tracking
        final List<UUID> displayIds = new ArrayList<>();
        @Nullable UUID scannerBarId;
        long nextProximitySoundMs = 0L;

        public LaserGate(String id, String worldName, double p1x, double p1y, double p1z, double p2x, double p2y, double p2z) {
            this.id = id;
            this.worldName = worldName;
            this.p1x = p1x; this.p1y = p1y; this.p1z = p1z;
            this.p2x = p2x; this.p2y = p2y; this.p2z = p2z;
            recomputeGeometry();
        }

        public void recomputeGeometry() {
            x1 = p1x + 0.5;
            z1 = p1z + 0.5;
            x2 = p2x + 0.5;
            z2 = p2z + 0.5;
            dx = x2 - x1;
            dz = z2 - z1;
            distSq = (dx * dx) + (dz * dz);
            dist = Math.sqrt(distSq);
            if (dist <= 0.05) {
                dist = 1.0;
                distSq = 1.0;
                ux = 0.0;
                uz = 1.0;
            } else {
                ux = dx / dist;
                uz = dz / dist;
            }
            nx = -uz;
            nz = ux;
            minY = Math.min(p1y, p2y);
            totalH = Math.max(0.8, stackCount * rowHeight);
            yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        }

        public @Nullable Location midpoint() {
            World w = Bukkit.getWorld(worldName);
            if (w == null) return null;
            return new Location(w, x1 + dx * 0.5, minY + totalH * 0.5, z1 + dz * 0.5);
        }
    }

    public static final class GateStylePreset {
        public final LaserStyle style;
        public final ColorPreset color;
        public final RailMaterial railMat;
        public final double density;
        public final int stackCount;
        public final double rowHeight;
        public final StackMode stackMode;
        public final double damage;
        public final boolean push;
        public final double pushForce;
        public final AnimMode animMode;
        public final boolean glow;
        public final boolean spawnEnforcers;
        public final int enforcerCount;

        public GateStylePreset(LaserGate g) {
            this.style = g.style; this.color = g.color; this.railMat = g.railMat;
            this.density = g.density; this.stackCount = g.stackCount; this.rowHeight = g.rowHeight;
            this.stackMode = g.stackMode; this.damage = g.damage; this.push = g.push;
            this.pushForce = g.pushForce; this.animMode = g.animMode; this.glow = g.glow;
            this.spawnEnforcers = g.spawnEnforcers; this.enforcerCount = g.enforcerCount;
        }

        public void applyTo(LaserGate g) {
            g.style = style; g.color = color; g.railMat = railMat;
            g.density = density; g.stackCount = stackCount; g.rowHeight = rowHeight;
            g.stackMode = stackMode; g.damage = damage; g.push = push;
            g.pushForce = pushForce; g.animMode = animMode; g.glow = glow;
            g.spawnEnforcers = spawnEnforcers; g.enforcerCount = enforcerCount;
            g.recomputeGeometry();
        }
    }

    private static final class EnforcerHunt {
        final UUID mobUuid;
        final UUID breacherUuid;
        final long expiresAtMs;
        EnforcerHunt(UUID mobUuid, UUID breacherUuid, long expiresAtMs) {
            this.mobUuid = mobUuid; this.breacherUuid = breacherUuid; this.expiresAtMs = expiresAtMs;
        }
    }

    public static final String TAG_LASER_ENTITY = "dce_laser_entity";

    private final DCCosmetics plugin;
    private final File configFile;
    private FileConfiguration config;
    private final NamespacedKey keyWand;
    private final NamespacedKey keyGateId;

    private final Map<String, LaserGate> gates = new LinkedHashMap<>();
    private final Map<UUID, Location> wandPos1 = new ConcurrentHashMap<>();
    private final Map<UUID, Location> wandPos2 = new ConcurrentHashMap<>();
    private final Map<UUID, GateStylePreset> clipboard = new ConcurrentHashMap<>();
    private final Set<UUID> testModePlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Location> lastSafeLoc = new ConcurrentHashMap<>();
    private final Map<String, Long> zapCooldownMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> empCooldownMs = new ConcurrentHashMap<>();
    private final List<EnforcerHunt> activeHunts = Collections.synchronizedList(new ArrayList<>());

    private LaserGateGUI guiListener;
    private BukkitTask fastTask;
    private BukkitTask watchdogTask;
    private long tickStep = 0L;

    public LaserGateService(DCCosmetics plugin) {
        this.plugin = plugin;
        this.configFile = PluginPaths.resolveConfigFile(plugin.getDataFolder(), PluginPaths.DIR_RANDOM_SCRIPTS, "lasers.yml");
        this.keyWand = new NamespacedKey(plugin, "laser_architect_wand");
        this.keyGateId = new NamespacedKey(plugin, "laser_gate_id");
    }

    public void init() {
        purgeAllLoadedLaserEntities();
        loadConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        this.guiListener = new LaserGateGUI();
        Bukkit.getPluginManager().registerEvents(this.guiListener, plugin);

        Bukkit.getScheduler().runTaskLater(plugin, this::syncAllLoadedGates, 20L);
        if (fastTask != null) fastTask.cancel();
        fastTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickFast, 2L, 2L); // 10Hz CCD + smooth sweep animation
        if (watchdogTask != null) watchdogTask.cancel();
        watchdogTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickWatchdog, 20L, 20L); // 1Hz chunk sync & EMP timers

        plugin.getLogger().info("[LaserGate] Initialized Holographic Defense Grid (" + gates.size() + " gate(s)).");
    }

    public void shutdown() {
        if (fastTask != null) { fastTask.cancel(); fastTask = null; }
        if (watchdogTask != null) { watchdogTask.cancel(); watchdogTask = null; }
        for (LaserGate g : gates.values()) {
            despawnGateVisuals(g);
        }
        purgeAllLoadedLaserEntities();
        HandlerList.unregisterAll(this);
        if (guiListener != null) {
            HandlerList.unregisterAll(guiListener);
            guiListener = null;
        }
        lastSafeLoc.clear();
        zapCooldownMs.clear();
        empCooldownMs.clear();
        activeHunts.clear();
    }

    public void loadConfig() {
        if (!configFile.exists()) {
            saveConfig();
        }
        config = YamlConfiguration.loadConfiguration(configFile);
        for (LaserGate g : gates.values()) {
            despawnGateVisuals(g);
        }
        gates.clear();

        ConfigurationSection gs = config.getConfigurationSection("gates");
        if (gs != null) {
            for (String rawId : gs.getKeys(false)) {
                ConfigurationSection s = gs.getConfigurationSection(rawId);
                if (s == null) continue;
                String id = rawId.toLowerCase(Locale.ROOT);
                String w = s.getString("world", "lowercity");
                LaserGate g = new LaserGate(
                        id, w,
                        s.getDouble("p1.x"), s.getDouble("p1.y"), s.getDouble("p1.z"),
                        s.getDouble("p2.x"), s.getDouble("p2.y"), s.getDouble("p2.z")
                );
                g.style = LaserStyle.fromString(s.getString("style", "mesh"));
                g.color = ColorPreset.fromString(s.getString("color", "crimson"));
                g.active = s.getBoolean("active", true);
                // Crash-safe reboot: clear stale EMP lock on config load
                if (s.getBoolean("emp-locked", false)) {
                    g.empLocked = false;
                    g.active = true;
                }
                g.damage = Math.max(0.0, s.getDouble("damage", 4.0));
                g.push = s.getBoolean("push", true);
                g.pushForce = Math.max(0.3, s.getDouble("push-force", 1.25));
                g.density = Math.max(0.5, s.getDouble("density", 1.1));
                g.railMat = RailMaterial.fromString(s.getString("rail-mat", "netherite_block"));
                g.stackCount = Math.max(1, Math.min(10, s.getInt("stack-count", 1)));
                g.rowHeight = Math.max(0.6, Math.min(4.0, s.getDouble("row-height", 1.8)));
                g.stackMode = StackMode.fromString(s.getString("stack-mode", "alt_mesh_matrix"));
                g.animMode = AnimMode.fromString(s.getString("anim-mode", "scanner_sweep"));
                g.glow = s.getBoolean("glow", false);
                g.spawnEnforcers = s.getBoolean("spawn-enforcers", true);
                g.enforcerCount = Math.max(0, Math.min(6, s.getInt("enforcer-count", 2)));
                g.empDurationSeconds = Math.max(5, Math.min(300, s.getInt("emp-duration-seconds", 30)));
                g.recomputeGeometry();
                gates.put(id, g);
            }
        }
        if (Bukkit.isPrimaryThread()) {
            syncAllLoadedGates();
        }
    }

    public void saveConfig() {
        configFile.getParentFile().mkdirs();
        YamlConfiguration yml = new YamlConfiguration();
        for (LaserGate g : gates.values()) {
            String base = "gates." + g.id;
            yml.set(base + ".world", g.worldName);
            yml.set(base + ".p1.x", g.p1x);
            yml.set(base + ".p1.y", g.p1y);
            yml.set(base + ".p1.z", g.p1z);
            yml.set(base + ".p2.x", g.p2x);
            yml.set(base + ".p2.y", g.p2y);
            yml.set(base + ".p2.z", g.p2z);
            yml.set(base + ".style", g.style.id);
            yml.set(base + ".color", g.color.id);
            yml.set(base + ".active", g.active || g.empLocked);
            yml.set(base + ".emp-locked", false);
            yml.set(base + ".damage", g.damage);
            yml.set(base + ".push", g.push);
            yml.set(base + ".push-force", g.pushForce);
            yml.set(base + ".density", g.density);
            yml.set(base + ".rail-mat", g.railMat.id);
            yml.set(base + ".stack-count", g.stackCount);
            yml.set(base + ".row-height", g.rowHeight);
            yml.set(base + ".stack-mode", g.stackMode.id);
            yml.set(base + ".anim-mode", g.animMode.id);
            yml.set(base + ".glow", g.glow);
            yml.set(base + ".spawn-enforcers", g.spawnEnforcers);
            yml.set(base + ".enforcer-count", g.enforcerCount);
            yml.set(base + ".emp-duration-seconds", g.empDurationSeconds);
        }
        try {
            yml.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[LaserGate] Failed saving RandomScripts/lasers.yml: " + e.getMessage());
        }
    }

    // =========================================================================
    // Rendering Engine (Chunk-Resilient BlockDisplays + Smooth Scanner Wave)
    // =========================================================================

    public void syncAllLoadedGates() {
        for (LaserGate g : gates.values()) {
            ensureGateVisualsSynced(g);
        }
    }

    public void respawnGate(LaserGate g) {
        despawnGateVisuals(g);
        ensureGateVisualsSynced(g);
    }

    private boolean isGateChunksLoaded(LaserGate g) {
        World w = Bukkit.getWorld(g.worldName);
        if (w == null) return false;
        return w.isChunkLoaded(((int) Math.floor(g.p1x)) >> 4, ((int) Math.floor(g.p1z)) >> 4)
                && w.isChunkLoaded(((int) Math.floor(g.p2x)) >> 4, ((int) Math.floor(g.p2z)) >> 4);
    }

    private void ensureGateVisualsSynced(LaserGate g) {
        if (!g.active || g.empLocked) {
            if (!g.displayIds.isEmpty() || g.scannerBarId != null) {
                despawnGateVisuals(g);
            }
            return;
        }
        if (!isGateChunksLoaded(g)) return;

        boolean valid = !g.displayIds.isEmpty();
        if (valid) {
            for (UUID id : g.displayIds) {
                Entity e = Bukkit.getEntity(id);
                if (e == null || !e.isValid()) {
                    valid = false;
                    break;
                }
            }
        }
        if (!valid) {
            spawnGateVisuals(g);
        }
    }

    private void despawnGateVisuals(LaserGate g) {
        for (UUID id : g.displayIds) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) {
                try { e.remove(); } catch (Throwable ignored) {}
            }
        }
        g.displayIds.clear();
        if (g.scannerBarId != null) {
            Entity e = Bukkit.getEntity(g.scannerBarId);
            if (e != null) {
                try { e.remove(); } catch (Throwable ignored) {}
            }
            g.scannerBarId = null;
        }
        World w = Bukkit.getWorld(g.worldName);
        if (w != null && isGateChunksLoaded(g)) {
            Location mid = g.midpoint();
            if (mid != null) {
                double scanRad = Math.max(16.0, g.dist * 0.75 + 8.0);
                for (Entity e : w.getNearbyEntities(mid, scanRad, g.totalH + 12.0, scanRad)) {
                    if (e.getScoreboardTags().contains(TAG_LASER_ENTITY)) {
                        String tagGate = e.getPersistentDataContainer().get(keyGateId, PersistentDataType.STRING);
                        if (g.id.equals(tagGate)) {
                            try { e.remove(); } catch (Throwable ignored) {}
                        }
                    }
                }
            }
        }
    }

    private void spawnGateVisuals(LaserGate g) {
        despawnGateVisuals(g);
        World w = Bukkit.getWorld(g.worldName);
        if (w == null || !g.active || g.empLocked || !isGateChunksLoaded(g)) return;

        g.recomputeGeometry();
        BlockData glassData = g.color.glass.createBlockData();
        BlockData railData = (g.railMat == RailMaterial.MATCH_LASER ? g.color.glass : g.railMat.mat).createBlockData();
        Color glowCol = Color.fromRGB(g.color.rgb);

        for (int rowIdx = 1; rowIdx <= g.stackCount; rowIdx++) {
            double rowMinY = g.minY + ((rowIdx - 1) * g.rowHeight);
            double h = g.rowHeight;
            LaserStyle rowStyle = resolveRowStyle(g, rowIdx);

            // Framing rails
            if (g.railMat != RailMaterial.NONE) {
                Location bOrigin = new Location(w, g.x1, rowMinY, g.z1, g.yaw, 0.0f);
                spawnBarDisplay(w, g, bOrigin, railData, glowCol, 0.18f, 0.10f, (float) g.dist, -0.09f, 0.0f, 0.0f);

                Location tOrigin = new Location(w, g.x1, rowMinY + h - 0.1, g.z1, g.yaw, 0.0f);
                spawnBarDisplay(w, g, tOrigin, railData, glowCol, 0.18f, 0.10f, (float) g.dist, -0.09f, 0.0f, 0.0f);
            }

            switch (rowStyle) {
                case MESH -> {
                    double t = 0.0;
                    boolean alt = true;
                    while (t < g.dist) {
                        double nextT = Math.min(g.dist, t + g.density);
                        double segLen = Math.max(0.05, nextT - t);
                        double diagLen = Math.sqrt((segLen * segLen) + (h * h));
                        float pitchDeg = (float) Math.toDegrees(Math.atan2(h, segLen));
                        double sx = g.x1 + t * g.ux;
                        double sz = g.z1 + t * g.uz;
                        Location loc = alt
                                ? new Location(w, sx, rowMinY, sz, g.yaw, -pitchDeg)
                                : new Location(w, sx, rowMinY + h, sz, g.yaw, pitchDeg);
                        alt = !alt;
                        spawnBarDisplay(w, g, loc, glassData, glowCol, 0.08f, 0.08f, (float) diagLen, -0.04f, -0.04f, 0.0f);
                        t = nextT;
                    }
                }
                case MATRIX -> {
                    Location core = new Location(w, g.x1, rowMinY, g.z1, g.yaw, 0.0f);
                    spawnBarDisplay(w, g, core, glassData, glowCol, 0.04f, (float) h, (float) g.dist, -0.02f, 0.0f, 0.0f);
                    for (double t = 0.0; t <= g.dist + 0.01; t += g.density) {
                        Location col = new Location(w, g.x1 + t * g.ux, rowMinY, g.z1 + t * g.uz, 0.0f, 0.0f);
                        spawnBarDisplay(w, g, col, glassData, glowCol, 0.28f, (float) h, 0.28f, -0.14f, 0.0f, -0.14f);
                    }
                    Location rung = new Location(w, g.x1, rowMinY + h * 0.5, g.z1, g.yaw, 0.0f);
                    spawnBarDisplay(w, g, rung, glassData, glowCol, 0.10f, 0.06f, (float) g.dist, -0.05f, -0.03f, 0.0f);
                }
                case SHEET -> {
                    Location origin = new Location(w, g.x1, rowMinY, g.z1, g.yaw, 0.0f);
                    spawnBarDisplay(w, g, origin, glassData, glowCol, 0.08f, (float) h, (float) g.dist, -0.04f, 0.0f, 0.0f);
                }
                case BARS -> {
                    for (double t = 0.0; t <= g.dist + 0.01; t += g.density) {
                        Location col = new Location(w, g.x1 + t * g.ux, rowMinY, g.z1 + t * g.uz, 0.0f, 0.0f);
                        spawnBarDisplay(w, g, col, glassData, glowCol, 0.16f, (float) h, 0.16f, -0.08f, 0.0f, -0.08f);
                    }
                }
                case BEAMS -> {
                    double bStep = Math.max(1.3, g.density);
                    for (double t = 0.0; t <= g.dist + 0.01; t += bStep) {
                        Location col = new Location(w, g.x1 + t * g.ux, rowMinY, g.z1 + t * g.uz, 0.0f, 0.0f);
                        spawnBarDisplay(w, g, col, glassData, glowCol, 0.44f, (float) h, 0.44f, -0.22f, 0.0f, -0.22f);
                    }
                }
                case DOUBLE -> {
                    Location l1 = new Location(w, g.x1 - 0.25 * g.nx, rowMinY, g.z1 - 0.25 * g.nz, g.yaw, 0.0f);
                    Location l2 = new Location(w, g.x1 + 0.25 * g.nx, rowMinY, g.z1 + 0.25 * g.nz, g.yaw, 0.0f);
                    spawnBarDisplay(w, g, l1, glassData, glowCol, 0.06f, (float) h, (float) g.dist, -0.03f, 0.0f, 0.0f);
                    spawnBarDisplay(w, g, l2, glassData, glowCol, 0.06f, (float) h, (float) g.dist, -0.03f, 0.0f, 0.0f);
                }
                case HELIX -> {
                    double t = 0.0;
                    while (t < g.dist) {
                        double nextT = Math.min(g.dist, t + g.density);
                        double segLen = Math.max(0.05, nextT - t);
                        double diagLen = Math.sqrt((segLen * segLen) + (h * h));
                        float pitchDeg = (float) Math.toDegrees(Math.atan2(h, segLen));
                        double sx = g.x1 + t * g.ux;
                        double sz = g.z1 + t * g.uz;
                        Location up = new Location(w, sx - 0.08 * g.nx, rowMinY, sz - 0.08 * g.nz, g.yaw, -pitchDeg);
                        Location dn = new Location(w, sx + 0.08 * g.nx, rowMinY + h, sz + 0.08 * g.nz, g.yaw, pitchDeg);
                        spawnBarDisplay(w, g, up, glassData, glowCol, 0.07f, 0.07f, (float) diagLen, -0.035f, -0.035f, 0.0f);
                        spawnBarDisplay(w, g, dn, glassData, glowCol, 0.07f, 0.07f, (float) diagLen, -0.035f, -0.035f, 0.0f);
                        t = nextT;
                    }
                }
                case SCANNER -> {
                    for (double ratio : new double[]{0.2, 0.5, 0.8}) {
                        Location bar = new Location(w, g.x1, rowMinY + h * ratio, g.z1, g.yaw, 0.0f);
                        spawnBarDisplay(w, g, bar, glassData, glowCol, 0.09f, 0.05f, (float) g.dist, -0.045f, -0.025f, 0.0f);
                    }
                }
            }
        }

        // Dynamic sweeping energy bar for SCANNER_SWEEP / OVERCHARGE_WAVE animations
        if (g.animMode == AnimMode.SCANNER_SWEEP || g.animMode == AnimMode.OVERCHARGE_WAVE) {
            Location barOrigin = new Location(w, g.x1, g.minY, g.z1, g.yaw, 0.0f);
            BlockData beamMat = (g.animMode == AnimMode.OVERCHARGE_WAVE ? Material.SEA_LANTERN : g.color.glass).createBlockData();
            BlockDisplay bar = spawnBarDisplay(w, g, barOrigin, beamMat, glowCol,
                    0.13f, 0.09f, (float) g.dist, -0.065f, 0.0f, 0.0f);
            if (bar != null) {
                bar.setInterpolationDuration(3);
                bar.setInterpolationDelay(0);
                g.scannerBarId = bar.getUniqueId();
            }
        }
    }

    private @Nullable BlockDisplay spawnBarDisplay(World w, LaserGate g, Location loc, BlockData data, Color glowCol,
                                                   float sx, float sy, float sz, float tx, float ty, float tz) {
        BlockDisplay bd = w.spawn(loc, BlockDisplay.class, ent -> {
            ent.setBlock(data);
            ent.setGlowing(g.glow);
            if (g.glow) {
                ent.setGlowColorOverride(glowCol);
            }
            ent.setBrightness(new Display.Brightness(15, 15));
            ent.setTransformation(new Transformation(
                    new Vector3f(tx, ty, tz),
                    new Quaternionf(),
                    new Vector3f(sx, sy, sz),
                    new Quaternionf()
            ));
            ent.setViewRange(1.0f);
            ent.setPersistent(false);
            ent.addScoreboardTag(TAG_LASER_ENTITY);
            ent.getPersistentDataContainer().set(keyGateId, PersistentDataType.STRING, g.id);
        });
        g.displayIds.add(bd.getUniqueId());
        return bd;
    }

    private LaserStyle resolveRowStyle(LaserGate g, int rowIdx) {
        boolean odd = (rowIdx % 2 == 1);
        return switch (g.stackMode) {
            case UNIFORM -> g.style;
            case ALT_MESH_MATRIX -> odd ? LaserStyle.MESH : LaserStyle.MATRIX;
            case ALT_MESH_SHEET -> odd ? LaserStyle.MESH : LaserStyle.SHEET;
            case ALT_MESH_BARS -> odd ? LaserStyle.MESH : LaserStyle.BARS;
            case ALT_MATRIX_BARS -> odd ? LaserStyle.MATRIX : LaserStyle.BARS;
            case ALT_SHEET_DOUBLE -> odd ? LaserStyle.SHEET : LaserStyle.DOUBLE;
            case ALT_HELIX_SCANNER -> odd ? LaserStyle.HELIX : LaserStyle.SCANNER;
        };
    }

    private void purgeAllLoadedLaserEntities() {
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getScoreboardTags().contains(TAG_LASER_ENTITY)) {
                    try { e.remove(); } catch (Throwable ignored) {}
                }
            }
        }
    }

    // =========================================================================
    // 10Hz CCD Defense Ticker, Scanner Interpolation & Proximity Reactions
    // =========================================================================

    private void tickFast() {
        tickStep++;
        long now = System.currentTimeMillis();

        // 1. Update animated sweeping beams & ambient proximity feedback
        if (tickStep % 2L == 0L) {
            double sweepWave = (Math.sin(tickStep * 0.14) + 1.0) * 0.5;
            for (LaserGate g : gates.values()) {
                if (!g.active || g.empLocked || !isGateChunksLoaded(g)) continue;
                World w = Bukkit.getWorld(g.worldName);
                Location mid = g.midpoint();
                if (w == null || mid == null) continue;

                Player nearestHostile = null;
                double minDistSq = 36.0 * 36.0;
                for (Player p : w.getPlayers()) {
                    double d2 = p.getLocation().distanceSquared(mid);
                    if (d2 < minDistSq) {
                        minDistSq = d2;
                        nearestHostile = p;
                    }
                }
                if (nearestHostile == null) continue;

                // Interpolated sweeping BlockDisplay bar
                if (g.scannerBarId != null && (g.animMode == AnimMode.SCANNER_SWEEP || g.animMode == AnimMode.OVERCHARGE_WAVE)) {
                    Entity barEnt = Bukkit.getEntity(g.scannerBarId);
                    if (barEnt instanceof BlockDisplay bd && bd.isValid()) {
                        float barY = (float) Math.max(0.05, (g.totalH - 0.14) * sweepWave);
                        float pulseWidth = g.animMode == AnimMode.OVERCHARGE_WAVE
                                ? (float) (0.12 + 0.07 * Math.sin(tickStep * 0.45)) : 0.13f;
                        bd.setInterpolationDelay(0);
                        bd.setInterpolationDuration(3);
                        bd.setTransformation(new Transformation(
                                new Vector3f(-pulseWidth * 0.5f, barY, 0.0f),
                                new Quaternionf(),
                                new Vector3f(pulseWidth, 0.09f, (float) g.dist),
                                new Quaternionf()
                        ));
                    }
                }

                // Ambient sparks & security hum when a player approaches closely
                if (g.animMode != AnimMode.STATIC && tickStep % 6L == 0L) {
                    double rt = ThreadLocalRandom.current().nextDouble(0.08, 0.92);
                    double ry = ThreadLocalRandom.current().nextDouble(0.15, Math.max(0.3, g.totalH - 0.15));
                    Location spark = new Location(w, g.x1 + rt * g.dx, g.minY + ry, g.z1 + rt * g.dz);
                    w.spawnParticle(Particle.ELECTRIC_SPARK, spark, 2, 0.05, 0.05, 0.05, 0.02);
                    if (g.animMode == AnimMode.OVERCHARGE_WAVE) {
                        w.spawnParticle(Particle.END_ROD, spark, 1, 0.08, 0.08, 0.08, 0.01);
                    }
                }
                if (minDistSq <= 4.5 * 4.5 && now >= g.nextProximitySoundMs) {
                    g.nextProximitySoundMs = now + 1800L;
                    w.playSound(mid, Sound.BLOCK_BEACON_AMBIENT, 0.5f, 1.65f);
                }
            }
        }

        // 2. Fallback 2-tick CCD player collision across all online players
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.isOnline()) continue;
            UUID uid = p.getUniqueId();
            Location cur = p.getLocation();
            Location prev = lastSafeLoc.get(uid);
            if (prev == null || prev.getWorld() == null || !prev.getWorld().equals(cur.getWorld())
                    || prev.distanceSquared(cur) > 144.0) {
                prev = cur;
            }

            if (shouldCheckPlayerCollision(p)) {
                boolean blocked = checkAndEnforceCollision(p, prev, cur);
                if (!blocked) {
                    lastSafeLoc.put(uid, cur.clone());
                }
            } else {
                lastSafeLoc.put(uid, cur.clone());
            }
        }
    }

    private void tickWatchdog() {
        long now = System.currentTimeMillis();
        for (LaserGate g : gates.values()) {
            // EMP Timer Countdown & Reboot
            if (g.empLocked) {
                long remMs = g.empRestoreAtMs - now;
                World w = Bukkit.getWorld(g.worldName);
                Location mid = g.midpoint();
                if (remMs <= 5000L && remMs > 3900L && w != null && mid != null) {
                    w.playSound(mid, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.4f, 1.2f);
                    for (Player pl : w.getPlayers()) {
                        if (pl.getLocation().distanceSquared(mid) <= 40.0 * 40.0) {
                            DCMessage.sendWarning(pl, "Laser Gate &#FFFFFF" + g.id + " &#FDE047grid power is restoring in &#FFFFFF5 seconds&#FDE047...");
                        }
                    }
                } else if (remMs > 0L && w != null && mid != null && isGateChunksLoaded(g)) {
                    // Flickering shorted-out sparks on offline rails
                    double rt = ThreadLocalRandom.current().nextDouble(0.1, 0.9);
                    w.spawnParticle(Particle.ELECTRIC_SPARK,
                            new Location(w, g.x1 + rt * g.dx, g.minY + 0.35, g.z1 + rt * g.dz),
                            4, 0.15, 0.15, 0.15, 0.04);
                }
                if (now >= g.empRestoreAtMs) {
                    g.empLocked = false;
                    g.active = true;
                    spawnGateVisuals(g);
                    if (w != null && mid != null) {
                        w.playSound(mid, Sound.BLOCK_BEACON_ACTIVATE, 1.8f, 1.8f);
                        w.spawnParticle(Particle.ELECTRIC_SPARK, mid, 35, 0.6, 0.6, 0.6, 0.15);
                        for (Player pl : w.getPlayers()) {
                            if (pl.getLocation().distanceSquared(mid) <= 40.0 * 40.0) {
                                DCMessage.sendGeneral(pl, "Laser Gate &#FFFFFF" + g.id + " &#0CBF93DEFENSE GRID RESTORED (Hazard barrier active).");
                            }
                        }
                    }
                }
                continue;
            }

            // Keep active gates cleanly spawned whenever chunks are loaded (Zero missing gates!)
            ensureGateVisualsSynced(g);
        }

        // Update active Imperial Enforcer pursuits so they keep hunting the breacher past the gates!
        synchronized (activeHunts) {
            Iterator<EnforcerHunt> it = activeHunts.iterator();
            while (it.hasNext()) {
                EnforcerHunt hunt = it.next();
                if (now >= hunt.expiresAtMs) {
                    it.remove();
                    continue;
                }
                Entity mobEnt = Bukkit.getEntity(hunt.mobUuid);
                Player breacher = Bukkit.getPlayer(hunt.breacherUuid);
                if (mobEnt == null || !mobEnt.isValid() || mobEnt.isDead()
                        || breacher == null || !breacher.isOnline()
                        || (breacher.getGameMode() != GameMode.SURVIVAL && breacher.getGameMode() != GameMode.ADVENTURE)) {
                    it.remove();
                    continue;
                }
                if (!mobEnt.getWorld().equals(breacher.getWorld())) continue;
                double d2 = mobEnt.getLocation().distanceSquared(breacher.getLocation());
                if (d2 <= 44.0 * 44.0 && mobEnt instanceof Mob mob) {
                    if (mob.getTarget() == null || !mob.getTarget().getUniqueId().equals(breacher.getUniqueId())) {
                        mob.setTarget(breacher);
                    }
                    try {
                        mob.getPathfinder().moveTo(breacher, 1.18);
                    } catch (Throwable ignored) {}
                }
            }
        }
    }

    // =========================================================================
    // Instant Move, Teleport & Vehicle Interception
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || from.getWorld() == null || !from.getWorld().equals(to.getWorld())) return;
        if (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ()) return;

        Player p = event.getPlayer();
        if (!shouldCheckPlayerCollision(p)) {
            lastSafeLoc.put(p.getUniqueId(), to.clone());
            return;
        }
        if (checkAndEnforceCollision(p, from, to)) {
            lastSafeLoc.put(p.getUniqueId(), p.getLocation().clone());
        } else {
            lastSafeLoc.put(p.getUniqueId(), to.clone());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleMove(VehicleMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getWorld() == null || !from.getWorld().equals(to.getWorld())) return;
        for (Entity passenger : event.getVehicle().getPassengers()) {
            if (passenger instanceof Player p && shouldCheckPlayerCollision(p)) {
                if (checkAndEnforceCollision(p, from, to)) {
                    event.getVehicle().eject();
                    break;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        PlayerTeleportEvent.TeleportCause cause = event.getCause();
        if (cause != PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                && cause != PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT) {
            return;
        }
        Player p = event.getPlayer();
        if (!shouldCheckPlayerCollision(p)) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || from.getWorld() == null || !from.getWorld().equals(to.getWorld())) return;
        String wName = from.getWorld().getName();

        for (LaserGate g : gates.values()) {
            if (!g.active || g.empLocked || !g.worldName.equalsIgnoreCase(wName)) continue;
            if (Math.max(from.getY(), to.getY()) >= (g.minY - 0.25)
                    && Math.min(from.getY(), to.getY()) <= (g.minY + g.totalH + 0.25)
                    && segmentsCross2D(from.getX(), from.getZ(), to.getX(), to.getZ(), g.x1, g.z1, g.x2, g.z2)) {
                event.setCancelled(true);
                p.playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 1.0f, 0.6f);
                p.sendActionBar(ColorUtil.toComponent("&#FF1744&l⚡ TELEPORT INTERCEPTED BY LASER DEFENSE GRID"));
                return;
            }
        }
    }

    private boolean shouldCheckPlayerCollision(Player p) {
        GameMode gm = p.getGameMode();
        if (gm != GameMode.SURVIVAL && gm != GameMode.ADVENTURE) return false;
        return testModePlayers.contains(p.getUniqueId()) || !p.hasPermission("laser.bypass");
    }

    private boolean checkAndEnforceCollision(Player p, Location prevLoc, Location currLoc) {
        World w = currLoc.getWorld();
        if (w == null) return false;
        String wName = w.getName();

        double pHeight = p.isGliding() || p.isSwimming() ? 0.65 : (p.isSneaking() ? 1.5 : 1.8);
        double minPathY = Math.min(currLoc.getY(), prevLoc.getY());
        double maxPathY = Math.max(currLoc.getY() + pHeight, prevLoc.getY() + pHeight);
        long now = System.currentTimeMillis();

        for (LaserGate g : gates.values()) {
            if (!g.active || g.empLocked || !g.worldName.equalsIgnoreCase(wName)) continue;
            if (testModePlayers.contains(p.getUniqueId()) ? false : p.hasPermission("laser.bypass." + g.id)) {
                continue;
            }
            if (maxPathY < (g.minY - 0.25) || minPathY > (g.minY + g.totalH + 0.25)) continue;

            boolean crossed = segmentsCross2D(prevLoc.getX(), prevLoc.getZ(), currLoc.getX(), currLoc.getZ(), g.x1, g.z1, g.x2, g.z2);
            double dist = pointToSegmentDist2D(currLoc.getX(), currLoc.getZ(), g);
            if (!crossed && dist > 0.78) continue;

            // Push strictly toward the safe side prevLoc approached from
            double sideDot = ((prevLoc.getX() - g.x1) * g.nx) + ((prevLoc.getZ() - g.z1) * g.nz);
            double pushNx = sideDot >= 0.0 ? g.nx : -g.nx;
            double pushNz = sideDot >= 0.0 ? g.nz : -g.nz;

            if (p.isGliding()) {
                p.setGliding(false);
            }

            Location safePushLoc = new Location(
                    w,
                    prevLoc.getX() + pushNx * 0.55,
                    prevLoc.getY(),
                    prevLoc.getZ() + pushNz * 0.55,
                    currLoc.getYaw(),
                    currLoc.getPitch()
            );
            p.teleport(safePushLoc);

            if (g.push) {
                double f = Math.max(0.5, g.pushForce);
                p.setVelocity(new Vector(pushNx * f, 0.42, pushNz * f));
            }

            String zapKey = p.getUniqueId() + ":" + g.id;
            if (now >= zapCooldownMs.getOrDefault(zapKey, 0L)) {
                zapCooldownMs.put(zapKey, now + 450L);
                if (g.damage > 0.0) {
                    p.damage(g.damage);
                }
                p.playSound(p.getLocation(), Sound.ENTITY_GUARDIAN_ATTACK, 1.0f, 1.8f);
                p.playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.65f, 2.0f);
                p.sendActionBar(ColorUtil.toComponent("&#FF1744&l⚡ SECURITY HAZARD: LASER BARRIER CONTACT"));
                w.spawnParticle(Particle.ELECTRIC_SPARK, safePushLoc.clone().add(0, 1.0, 0), 12, 0.2, 0.25, 0.2, 0.15);
            }
            return true;
        }
        return false;
    }

    private static boolean segmentsCross2D(double ax, double az, double bx, double bz,
                                           double x1, double z1, double x2, double z2) {
        double d1x = bx - ax;
        double d1z = bz - az;
        double d2x = x2 - x1;
        double d2z = z2 - z1;
        double denom = (d1x * d2z) - (d1z * d2x);
        if (Math.abs(denom) < 0.0001) return false;
        double ox = x1 - ax;
        double oz = z1 - az;
        double t = ((ox * d2z) - (oz * d2x)) / denom;
        double u = ((ox * d1z) - (oz * d1x)) / denom;
        return t >= -0.05 && t <= 1.05 && u >= -0.1 && u <= 1.1;
    }

    private static double pointToSegmentDist2D(double px, double pz, LaserGate g) {
        double t = ((px - g.x1) * g.dx + (pz - g.z1) * g.dz) / g.distSq;
        t = Math.max(0.0, Math.min(1.0, t));
        double cx = g.x1 + t * g.dx;
        double cz = g.z1 + t * g.dz;
        double ex = px - cx;
        double ez = pz - cz;
        return Math.sqrt(ex * ex + ez * ez);
    }

    private static double pointToGateDist3D(Location loc, LaserGate g) {
        double t = ((loc.getX() - g.x1) * g.dx + (loc.getZ() - g.z1) * g.dz) / g.distSq;
        t = Math.max(0.0, Math.min(1.0, t));
        double cx = g.x1 + t * g.dx;
        double cz = g.z1 + t * g.dz;
        double cy = Math.max(g.minY, Math.min(g.minY + g.totalH, loc.getY()));
        double dx = loc.getX() - cx;
        double dy = loc.getY() - cy;
        double dz = loc.getZ() - cz;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // =========================================================================
    // Wand Selection, EMP Charge & Imperial Enforcer Breach Hunt
    // =========================================================================

    public void giveLaserWand(Player player) {
        ItemStack wand = new ItemStack(Material.NETHERITE_HOE);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toComponent("&#FF1744&lLaser Architect Wand"));
            meta.lore(ColorUtil.toItemLore(List.of(
                    " ",
                    "&7┃ Left-Click Block: &#FFFFFFSet Corner 1",
                    "&f┃ &7Right-Click Block: &#FFFFFFSet Corner 2",
                    "&f┃ &7Shift+Right-Click: &#FACC15Open Laser Architect GUI"
            )));
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            meta.getPersistentDataContainer().set(keyWand, PersistentDataType.BYTE, (byte) 1);
            wand.setItemMeta(meta);
        }
        player.getInventory().addItem(wand);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1.0f, 1.2f);
        DCMessage.sendGeneral(player, "Granted &#FFFFFFLaser Architect Wand&#0CBF93! Left/Right-click blocks to define gate corners.");
    }

    public boolean isLaserWand(@Nullable ItemStack item) {
        if (item == null || item.getType() != Material.NETHERITE_HOE || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(keyWand, PersistentDataType.BYTE);
    }

    private boolean isEmpCharge(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        ItemRegistry reg = plugin.getItemModule() != null ? plugin.getItemModule().getItemRegistry() : null;
        if (reg != null && reg.isDCEItem(item)) {
            String dceId = reg.getItemId(item);
            if ("emp_charge".equalsIgnoreCase(dceId)) return true;
        }
        if (item.hasItemMeta() && item.getItemMeta() != null && item.getItemMeta().hasDisplayName()) {
            String plain = ColorUtil.stripPlain(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
                    .legacySection().serialize(item.getItemMeta().displayName()));
            return plain.toLowerCase(Locale.ROOT).contains("emp");
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        Action act = event.getAction();

        // 1. Admin Laser Architect Wand
        if (isLaserWand(hand)) {
            if (!p.hasPermission("laser.admin") && !p.isOp()) return;
            event.setCancelled(true);
            if (act == Action.LEFT_CLICK_BLOCK && event.getClickedBlock() != null) {
                Location loc = event.getClickedBlock().getLocation();
                wandPos1.put(p.getUniqueId(), loc);
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.8f, 1.6f);
                p.sendActionBar(ColorUtil.toComponent("&#FF1744&lPoint 1 Set &8[&#FFFFFF"
                        + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + "&8]"));
                notifySelectionReady(p);
            } else if (act == Action.RIGHT_CLICK_AIR || act == Action.RIGHT_CLICK_BLOCK) {
                if (p.isSneaking()) {
                    LaserGateGUI.openMain(this, p);
                    return;
                }
                if (act == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
                    Location loc = event.getClickedBlock().getLocation();
                    wandPos2.put(p.getUniqueId(), loc);
                    p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_PLACE, 0.8f, 1.8f);
                    p.sendActionBar(ColorUtil.toComponent("&#38BDF8&lPoint 2 Set &8[&#FFFFFF"
                            + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + "&8]"));
                    notifySelectionReady(p);
                }
            }
            return;
        }

        // 2. EMP Charge Activation (DCEItem OR legacy ExecutableItems emp_charge)
        if ((act == Action.RIGHT_CLICK_AIR || act == Action.RIGHT_CLICK_BLOCK) && isEmpCharge(hand)) {
            event.setCancelled(true);
            triggerEmpWithItem(p, hand);
        }
    }

    private void notifySelectionReady(Player p) {
        Location p1 = wandPos1.get(p.getUniqueId());
        Location p2 = wandPos2.get(p.getUniqueId());
        if (p1 == null || p2 == null || p1.getWorld() == null || !p1.getWorld().equals(p2.getWorld())) return;
        double span = Math.hypot(p1.getX() - p2.getX(), p1.getZ() - p2.getZ());
        int h = (int) Math.abs(p1.getY() - p2.getY()) + 1;
        DCMessage.sendGeneral(p, String.format(Locale.US,
                "Selection ready! Span: &#FACC15%.1fm &#0CBF93(Height: &#FACC15%dm&#0CBF93) — run &#FFFFFF/laser create <id> &#0CBF93or Shift+Right-Click.",
                span, h));
    }

    private void triggerEmpWithItem(Player p, ItemStack hand) {
        long now = System.currentTimeMillis();
        if (now < empCooldownMs.getOrDefault(p.getUniqueId(), 0L)) return;
        empCooldownMs.put(p.getUniqueId(), now + 800L);

        Location pLoc = p.getLocation();
        LaserGate closest = null;
        double closestDist = 999.0;
        for (LaserGate g : gates.values()) {
            if (!g.active || g.empLocked || !g.worldName.equalsIgnoreCase(pLoc.getWorld().getName())) continue;
            double d = pointToGateDist3D(pLoc, g);
            if (d < closestDist) {
                closestDist = d;
                closest = g;
            }
        }

        if (closest == null || closestDist > 16.0) {
            p.playSound(pLoc, Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.8f);
            if (closestDist < 900.0) {
                DCMessage.sendError(p, "No active Laser Defense Grid within 16m range! &7(Nearest is " + Math.round(closestDist) + "m away)");
            } else {
                DCMessage.sendError(p, "No active Laser Defense Grids found in this world!");
            }
            return;
        }

        if (p.getGameMode() != GameMode.CREATIVE) {
            if (hand.getAmount() > 1) hand.setAmount(hand.getAmount() - 1);
            else p.getInventory().setItemInMainHand(null);
        }
        disruptGateWithEmp(p, closest);
    }

    public void disruptGateWithEmp(@Nullable Player breacher, LaserGate gate) {
        if (gate.empLocked) {
            if (breacher != null) {
                DCMessage.sendWarning(breacher, "Laser gate &#FFFFFF" + gate.id + " &#FDE047is already short-circuited!");
            }
            return;
        }
        long now = System.currentTimeMillis();
        gate.empLocked = true;
        gate.active = false;
        gate.empRestoreAtMs = now + (gate.empDurationSeconds * 1000L);
        despawnGateVisuals(gate);

        if (breacher != null && DCCosmetics.getInstance() != null && DCCosmetics.getInstance().getStoryDialogueRouter() != null) {
            DCCosmetics.getInstance().getStoryDialogueRouter().recordObjectiveProgress(
                    breacher, dc.dcessentials.modules.npc.model.StageActionType.FIRE_EMP, gate.id, 1);
        }

        World w = Bukkit.getWorld(gate.worldName);
        Location mid = gate.midpoint();
        if (w != null && mid != null) {
            // Shockwave across entire beam span
            for (double t = 0.0; t <= 1.0; t += 0.12) {
                Location spark = new Location(w, gate.x1 + t * gate.dx, gate.minY + gate.totalH * 0.5, gate.z1 + t * gate.dz);
                w.spawnParticle(Particle.ELECTRIC_SPARK, spark, 12, 0.25, 0.35, 0.25, 0.15);
                w.spawnParticle(Particle.LARGE_SMOKE, spark, 4, 0.2, 0.2, 0.2, 0.05);
            }
            w.playSound(mid, Sound.BLOCK_BELL_RESONATE, 2.0f, 0.6f);
            w.playSound(mid, Sound.BLOCK_CONDUIT_DEACTIVATE, 1.5f, 0.5f);

            var title = net.kyori.adventure.title.Title.title(
                    ColorUtil.toComponent("&#38BDF8&l⚡ EMP PULSE DETONATED"),
                    ColorUtil.toComponent("&#FCA5A5Security Grid Offline &8| &#FDE047Reboot in " + gate.empDurationSeconds + "s"),
                    net.kyori.adventure.title.Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(3), Duration.ofMillis(400))
            );
            for (Player pl : w.getPlayers()) {
                double d2 = pl.getLocation().distanceSquared(mid);
                if (d2 <= 60.0 * 60.0) {
                    DCMessage.sendError(pl, "&lSECURITY BREACH! &7Laser Gate &#FDE047" + gate.id
                            + " &7disabled by an &#38BDF8EMP Charge&7! Auto-reboot in &#FDE047" + gate.empDurationSeconds + "s&7!");
                }
                if (d2 <= 30.0 * 30.0) {
                    pl.showTitle(title);
                }
            }

            if (gate.spawnEnforcers && gate.enforcerCount > 0) {
                Location spawnAt = findSafeSpawnNear(breacher != null ? breacher.getLocation() : mid, w);
                spawnImperialEnforcers(w, spawnAt, breacher, gate.enforcerCount);
            }
        }
    }

    private void spawnImperialEnforcers(World w, Location safeSpawn, @Nullable Player breacher, int count) {
        for (int i = 0; i < count; i++) {
            Location at = safeSpawn.clone().add((i - 0.5) * 0.85, 0.0, (i % 2 == 0 ? 0.5 : -0.5));
            Entity spawned = trySpawnMythicEnforcer(at);
            if (spawned == null) {
                spawned = spawnFallbackWitherEnforcer(w, at);
            }
            if (spawned != null && breacher != null) {
                if (spawned instanceof Mob mob) {
                    mob.setTarget(breacher);
                }
                activeHunts.add(new EnforcerHunt(spawned.getUniqueId(), breacher.getUniqueId(),
                        System.currentTimeMillis() + 45_000L));
            }
        }
    }

    private @Nullable Entity trySpawnMythicEnforcer(Location at) {
        if (!Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) return null;
        try {
            Class<?> mythicCls = Class.forName("io.lumine.mythic.bukkit.MythicBukkit");
            Object inst = mythicCls.getMethod("inst").invoke(null);
            Object mobManager = mythicCls.getMethod("getMobManager").invoke(inst);
            Method spawnMob = mobManager.getClass().getMethod("spawnMob", String.class, Location.class);
            for (String mobName : new String[]{"Enforcer", "imperial_enforcer", "ImperialSentinel"}) {
                try {
                    Object activeMob = spawnMob.invoke(mobManager, mobName, at);
                    if (activeMob != null) {
                        Object abstractEnt = activeMob.getClass().getMethod("getEntity").invoke(activeMob);
                        if (abstractEnt != null) {
                            Object bukkitEnt = abstractEnt.getClass().getMethod("getBukkitEntity").invoke(abstractEnt);
                            if (bukkitEnt instanceof Entity e) return e;
                        }
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private Entity spawnFallbackWitherEnforcer(World w, Location at) {
        return w.spawn(at, WitherSkeleton.class, sk -> {
            sk.customName(ColorUtil.toComponent("&#EF4444&lImperial Enforcer"));
            sk.setCustomNameVisible(true);
            if (sk.getEquipment() != null) {
                sk.getEquipment().setHelmet(new ItemStack(Material.NETHERITE_HELMET));
                sk.getEquipment().setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
                sk.getEquipment().setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS));
                sk.getEquipment().setBoots(new ItemStack(Material.NETHERITE_BOOTS));
                sk.getEquipment().setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
            }
            sk.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60 * 20, 1));
            sk.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 60 * 20, 0));
        });
    }

    private Location findSafeSpawnNear(Location base, World w) {
        int px = base.getBlockX();
        int py = base.getBlockY();
        int pz = base.getBlockZ();
        int[][] offsets = {
                {0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1},
                {2, 0}, {-2, 0}, {0, 2}, {0, -2}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
        };
        for (int[] off : offsets) {
            for (int dy = -1; dy <= 1; dy++) {
                int cx = px + off[0];
                int cy = py + dy;
                int cz = pz + off[1];
                Block floor = w.getBlockAt(cx, cy - 1, cz);
                Block feet = w.getBlockAt(cx, cy, cz);
                Block head = w.getBlockAt(cx, cy + 1, cz);
                if (floor.getType().isSolid() && feet.isPassable() && head.isPassable()) {
                    return new Location(w, cx + 0.5, cy, cz + 0.5);
                }
            }
        }
        return new Location(w, px + 0.5, py, pz + 0.5);
    }

    // =========================================================================
    // Gate Management Operations (Shared by Commands & LaserGateGUI)
    // =========================================================================

    public @Nullable LaserGate createGateFromWand(Player p, String idRaw, @Nullable String presetRaw) {
        Location p1 = wandPos1.get(p.getUniqueId());
        Location p2 = wandPos2.get(p.getUniqueId());
        if (p1 == null || p2 == null) {
            DCMessage.sendError(p, "Select Point 1 (Left-Click) and Point 2 (Right-Click) with &#FFFFFF/laser wand &#FCA5A5first.");
            return null;
        }
        if (p1.getWorld() == null || !p1.getWorld().equals(p2.getWorld())) {
            DCMessage.sendError(p, "Both wand points must be in the same world.");
            return null;
        }
        String id = idRaw.toLowerCase(Locale.ROOT);
        double selH = Math.max(1.2, Math.abs(p1.getY() - p2.getY()) + 1.0);
        LaserGate g = new LaserGate(id, p1.getWorld().getName(),
                p1.getBlockX(), p1.getBlockY(), p1.getBlockZ(),
                p2.getBlockX(), p2.getBlockY(), p2.getBlockZ());
        g.rowHeight = selH;
        if (presetRaw != null) g.color = ColorPreset.fromString(presetRaw);
        g.recomputeGeometry();

        gates.put(id, g);
        saveConfig();
        respawnGate(g);
        return g;
    }

    public @Nullable LaserGate pasteCreateFromWand(Player p, String idRaw) {
        GateStylePreset clip = clipboard.get(p.getUniqueId());
        if (clip == null) {
            DCMessage.sendError(p, "Your clipboard is empty! Copy a gate preset first.");
            return null;
        }
        LaserGate g = createGateFromWand(p, idRaw, null);
        if (g == null) return null;
        clip.applyTo(g);
        saveConfig();
        respawnGate(g);
        return g;
    }

    public boolean redefineBoundsFromWand(Player p, LaserGate g) {
        Location p1 = wandPos1.get(p.getUniqueId());
        Location p2 = wandPos2.get(p.getUniqueId());
        if (p1 == null || p2 == null || p1.getWorld() == null || !p1.getWorld().equals(p2.getWorld())) {
            DCMessage.sendError(p, "Select valid Point 1 & Point 2 in the same world with /laser wand first.");
            return false;
        }
        g.worldName = p1.getWorld().getName();
        g.p1x = p1.getBlockX(); g.p1y = p1.getBlockY(); g.p1z = p1.getBlockZ();
        g.p2x = p2.getBlockX(); g.p2y = p2.getBlockY(); g.p2z = p2.getBlockZ();
        g.recomputeGeometry();
        saveConfig();
        respawnGate(g);
        return true;
    }

    public void deleteGate(String id) {
        LaserGate g = gates.remove(id.toLowerCase(Locale.ROOT));
        if (g != null) {
            despawnGateVisuals(g);
            saveConfig();
        }
    }

    public Map<String, LaserGate> getGates() { return gates; }
    public @Nullable LaserGate getGate(String id) { return gates.get(id.toLowerCase(Locale.ROOT)); }
    public Map<UUID, GateStylePreset> getClipboardMap() { return clipboard; }
    public Set<UUID> getTestModePlayers() { return testModePlayers; }
    public DCCosmetics getPlugin() { return plugin; }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        World ew = event.getWorld();
        int cx = event.getChunk().getX();
        int cz = event.getChunk().getZ();
        for (Entity e : event.getChunk().getEntities()) {
            if (e.getScoreboardTags().contains(TAG_LASER_ENTITY)) {
                e.remove();
            }
        }
        for (LaserGate g : gates.values()) {
            if (!g.active || g.empLocked || !g.worldName.equalsIgnoreCase(ew.getName())) continue;
            int c1x = ((int) Math.floor(g.p1x)) >> 4;
            int c1z = ((int) Math.floor(g.p1z)) >> 4;
            int c2x = ((int) Math.floor(g.p2x)) >> 4;
            int c2z = ((int) Math.floor(g.p2z)) >> 4;
            if ((cx == c1x && cz == c1z) || (cx == c2x && cz == c2z)) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> ensureGateVisualsSynced(g), 2L);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        lastSafeLoc.remove(uid);
        empCooldownMs.remove(uid);
        String prefix = uid + ":";
        zapCooldownMs.keySet().removeIf(k -> k.startsWith(prefix));
    }

    // =========================================================================
    // Command Interface (/laser, /lasers, /lgate)
    // =========================================================================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("laser.admin") && !sender.isOp()) {
            DCMessage.sendError(sender, "You lack authorization for laser defense protocols.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("menu") || args[0].equalsIgnoreCase("gui")) {
            if (sender instanceof Player p) {
                LaserGateGUI.openMain(this, p);
            } else {
                DCMessage.sendError(sender, "Run /laser menu in-game.");
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "wand", "tool" -> {
                if (sender instanceof Player p) giveLaserWand(p);
            }
            case "emp" -> {
                if (args.length >= 2) {
                    LaserGate g = getGate(args[1]);
                    if (g != null) {
                        disruptGateWithEmp(sender instanceof Player p ? p : null, g);
                        DCMessage.sendGeneral(sender, "Direct EMP pulse triggered on gate &#FFFFFF" + g.id + "&#0CBF93!");
                        return true;
                    }
                    Player tgt = Bukkit.getPlayer(args[1]);
                    if (tgt != null) {
                        giveEmpItem(tgt);
                        DCMessage.sendGeneral(sender, "Granted EMP Charge to &#FFFFFF" + tgt.getName() + "&#0CBF93.");
                        return true;
                    }
                    DCMessage.sendError(sender, "Unknown player or laser gate '" + args[1] + "'.");
                    return true;
                }
                if (sender instanceof Player p) giveEmpItem(p);
            }
            case "test", "testmode" -> {
                if (!(sender instanceof Player p)) return true;
                if (testModePlayers.remove(p.getUniqueId())) {
                    DCMessage.sendWarning(p, "Admin Laser Test Mode &#FCA5A5DISABLED&#FDE047. You now bypass laser hazards.");
                } else {
                    testModePlayers.add(p.getUniqueId());
                    DCMessage.sendGeneral(p, "Admin Laser Test Mode &#FFFFFFENABLED&#0CBF93! You will now trigger damage and pushback.");
                }
            }
            case "create" -> {
                if (!(sender instanceof Player p)) return true;
                if (args.length < 2) {
                    DCMessage.sendError(p, "Usage: &#FFFFFF/laser create <id> [crimson|cyan|purple|toxic|amber|pink|cryo]");
                    return true;
                }
                LaserGate g = createGateFromWand(p, args[1], args.length >= 3 ? args[2] : null);
                if (g != null) {
                    DCMessage.sendGeneral(p, "Constructed laser gate &#FFFFFF" + g.id + "&#0CBF93! Opening control interface...");
                    p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.5f);
                    LaserGateGUI.openEdit(this, p, g.id);
                }
            }
            case "toggle" -> {
                if (args.length < 2) { DCMessage.sendError(sender, "Usage: /laser toggle <id>"); return true; }
                LaserGate g = getGate(args[1]);
                if (g == null) { DCMessage.sendError(sender, "Gate not found."); return true; }
                g.empLocked = false;
                g.active = !g.active;
                saveConfig();
                respawnGate(g);
                if (g.active) DCMessage.sendGeneral(sender, "Laser gate &#FFFFFF" + g.id + "&#0CBF93 is now ACTIVE.");
                else DCMessage.sendWarning(sender, "Laser gate &#FFFFFF" + g.id + " &#FDE047is now DISABLED.");
            }
            case "glow" -> {
                if (args.length < 2) {
                    DCMessage.sendError(sender, "Usage: &#FFFFFF/laser glow <id|all> [on|off]");
                    return true;
                }
                Boolean explicit = args.length >= 3
                        ? (args[2].equalsIgnoreCase("on") || args[2].equalsIgnoreCase("true") ? Boolean.TRUE
                        : (args[2].equalsIgnoreCase("off") || args[2].equalsIgnoreCase("false") ? Boolean.FALSE : null))
                        : null;
                if (args[1].equalsIgnoreCase("all")) {
                    int count = 0;
                    for (LaserGate gate : gates.values()) {
                        gate.glow = explicit != null ? explicit : !gate.glow;
                        respawnGate(gate);
                        count++;
                    }
                    saveConfig();
                    String stateTxt = explicit == null ? "Toggled" : (explicit ? "ENABLED" : "DISABLED");
                    DCMessage.sendGeneral(sender, stateTxt + " through-wall glow outline across &#FFFFFF" + count + " &#0CBF93laser gate(s).");
                    return true;
                }
                LaserGate g = getGate(args[1]);
                if (g == null) { DCMessage.sendError(sender, "Gate not found."); return true; }
                g.glow = explicit != null ? explicit : !g.glow;
                saveConfig();
                respawnGate(g);
                DCMessage.sendGeneral(sender, "Laser gate &#FFFFFF" + g.id + " &#0CBF93glow outline is now "
                        + (g.glow ? "&#FDE047ON (Through-Wall)" : "&#34D399OFF (Full-Bright Solid)") + "&#0CBF93.");
            }
            case "delete", "remove" -> {
                if (args.length < 2) { DCMessage.sendError(sender, "Usage: /laser delete <id>"); return true; }
                if (getGate(args[1]) == null) { DCMessage.sendError(sender, "Gate not found."); return true; }
                deleteGate(args[1]);
                DCMessage.sendGeneral(sender, "Laser gate &#FFFFFF" + args[1].toLowerCase(Locale.ROOT) + "&#0CBF93 deleted.");
            }
            case "copy" -> {
                if (!(sender instanceof Player p) || args.length < 2) return true;
                LaserGate g = getGate(args[1]);
                if (g == null) { DCMessage.sendError(p, "Gate not found."); return true; }
                clipboard.put(p.getUniqueId(), new GateStylePreset(g));
                DCMessage.sendGeneral(p, "Copied style preset from &#FFFFFF" + g.id + "&#0CBF93 to clipboard!");
            }
            case "paste" -> {
                if (!(sender instanceof Player p) || args.length < 2) return true;
                LaserGate g = pasteCreateFromWand(p, args[1]);
                if (g != null) {
                    DCMessage.sendGeneral(p, "Constructed gate &#FFFFFF" + g.id + "&#0CBF93 from clipboard preset!");
                    LaserGateGUI.openEdit(this, p, g.id);
                }
            }
            case "applystyle", "apply" -> {
                if (!(sender instanceof Player p) || args.length < 2) return true;
                LaserGate g = getGate(args[1]);
                GateStylePreset clip = clipboard.get(p.getUniqueId());
                if (g == null || clip == null) { DCMessage.sendError(p, "Gate or clipboard preset missing."); return true; }
                clip.applyTo(g);
                saveConfig();
                respawnGate(g);
                DCMessage.sendGeneral(p, "Applied clipboard style to &#FFFFFF" + g.id + "&#0CBF93!");
            }
            case "clean", "forcecleanup" -> {
                purgeAllLoadedLaserEntities();
                syncAllLoadedGates();
                DCMessage.sendGeneral(sender, "Refreshed & cleaned all loaded laser display entities.");
            }
            case "tp" -> {
                if (!(sender instanceof Player p) || args.length < 2) return true;
                LaserGate g = getGate(args[1]);
                Location mid = g != null ? g.midpoint() : null;
                if (mid == null) { DCMessage.sendError(p, "Gate not found."); return true; }
                p.teleport(mid);
                DCMessage.sendGeneral(p, "Teleported to laser gate &#FFFFFF" + g.id + "&#0CBF93.");
            }
            case "list" -> {
                DCMessage.sendInfo(sender, "Laser Defense Gates (&f" + gates.size() + "&#BAE6FD):");
                for (LaserGate g : gates.values()) {
                    String st = g.empLocked ? "&#38BDF8EMP_LOCKED" : (g.active ? "&#34D399ACTIVE" : "&#FCA5A5DISABLED");
                    DCMessage.sendHelp(sender, "&8• &#FFFFFF" + g.id + " &8| " + g.color.hex + g.style.label
                            + " &8| Rows: &#FFFFFF" + g.stackCount + " &8| " + st);
                }
            }
            case "reload" -> {
                loadConfig();
                DCMessage.sendGeneral(sender, "Reloaded &#FFFFFFRandomScripts/lasers.yml&#0CBF93 (" + gates.size() + " gate(s))!");
            }
            default -> {
                if (sender instanceof Player p) LaserGateGUI.openMain(this, p);
            }
        }
        return true;
    }

    private void giveEmpItem(Player target) {
        ItemRegistry reg = plugin.getItemModule() != null ? plugin.getItemModule().getItemRegistry() : null;
        if (reg != null) {
            ItemStack dce = reg.createItemStack("emp_charge", 1);
            if (dce != null && !dce.getType().isAir()) {
                target.getInventory().addItem(dce);
                DCMessage.sendGeneral(target, "Granted &#38BDF8EMP Charge&#0CBF93!");
                return;
            }
        }
        ItemStack fallback = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = fallback.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toComponent("&#38BDF8&lEMP Charge"));
            meta.lore(ColorUtil.toItemLore(List.of(" ", "&7Disables nearby laser gates for 30s.")));
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            fallback.setItemMeta(meta);
        }
        target.getInventory().addItem(fallback);
        DCMessage.sendGeneral(target, "Granted &#38BDF8EMP Charge&#0CBF93!");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("laser.admin") && !sender.isOp()) return Collections.emptyList();
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            return List.of("menu", "wand", "create", "emp", "toggle", "glow", "delete", "copy", "paste", "applystyle", "test", "clean", "tp", "list", "reload")
                    .stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2) {
            String p = args[1].toLowerCase(Locale.ROOT);
            if (args[0].equalsIgnoreCase("glow")) {
                List<String> out = new ArrayList<>();
                if ("all".startsWith(p)) out.add("all");
                for (String id : gates.keySet()) if (id.startsWith(p)) out.add(id);
                return out;
            }
            if (List.of("toggle", "delete", "remove", "copy", "applystyle", "apply", "emp", "tp").contains(args[0].toLowerCase(Locale.ROOT))) {
                return gates.keySet().stream().filter(s -> s.startsWith(p)).toList();
            }
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("glow")) {
            String p = args[2].toLowerCase(Locale.ROOT);
            return List.of("on", "off").stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("create")) {
            String p = args[2].toLowerCase(Locale.ROOT);
            return Arrays.stream(ColorPreset.values()).map(c -> c.id).filter(s -> s.startsWith(p)).toList();
        }
        return Collections.emptyList();
    }
}
