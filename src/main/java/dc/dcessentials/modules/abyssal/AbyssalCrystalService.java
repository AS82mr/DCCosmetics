package dc.dcessentials.modules.abyssal;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.events.PacketListener;
import com.comphenix.protocol.wrappers.BlockPosition;
import com.comphenix.protocol.wrappers.EnumWrappers;
import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.model.PlayerProfile;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.DropOwnershipService;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.IngredientPurity;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.model.ItemStat;
import dc.dcessentials.modules.items.util.FontImageUtil;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.EulerAngle;
import org.bukkit.util.Transformation;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 3-Stage Continuous Toughness Crystal Mining, Wall/Ceiling Orientation,
 * Crystal Vacuum Magnet, Persistent Backup Registry, and Purple Mnemic Anomaly Manager
 * inside {@code islands / abyssal}.
 */
public class AbyssalCrystalService {

    public static final NamespacedKey SHARD_TYPE_KEY = new NamespacedKey("dcessentials", "abyssal_shard_type");
    public static final NamespacedKey ORIENTED_KEY = new NamespacedKey("dcessentials", "crystal_oriented");
    public static final NamespacedKey CRYSTAL_TYPE_KEY = new NamespacedKey("dcessentials", "abyssal_crystal_type");
    public static final NamespacedKey CRYSTAL_MOUNT_KEY = new NamespacedKey("dcessentials", "abyssal_crystal_mount");
    public static final NamespacedKey CRYSTAL_MODEL_KEY = new NamespacedKey("dcessentials", "abyssal_crystal_model");
    public static final NamespacedKey CRYSTAL_BLOCK_KEY = new NamespacedKey("dcessentials", "abyssal_crystal_block");
    public static final NamespacedKey CRYSTAL_WAND_GEM_KEY = new NamespacedKey("dcessentials", "crystal_wand_gem");
    public static final NamespacedKey CRYSTAL_WAND_MODE_KEY = new NamespacedKey("dcessentials", "crystal_wand_mode");
    public static final String MAGNET_ITEM_ID = "abyssal_magnet";
    private static final int MAX_ROLLING_BACKUPS = 25;
    private static final long AUTO_SNAPSHOT_INTERVAL_MS = 120_000L;

    public enum CrystalType {
        CARMINE("Carmine", "abyssal_carmine_shard", "Wall", 1.00, Color.fromRGB(248, 113, 113), "&#F87171", "carmine_ore", false),
        VIRIDIAN("Viridian", "abyssal_viridian_shard", "Wall", 1.15, Color.fromRGB(74, 222, 128), "&#4ADE80", "viridian_ore", false),
        MUSHROOM("Mushroom", "abyssal_mushroom_shard", "Mid-Air", 1.45, Color.fromRGB(56, 189, 248), "&#38BDF8", "elitecreatures:crystal_cave_decoration_v1_crystal_mushroom", true),
        ZIRCON("Zircon", "abyssal_zircon_shard", "Roof", 2.35, Color.fromRGB(226, 232, 240), "&#E2E8F0", "zircon_ore", false),
        CERULITE("Cerulite", "abyssal_cerulite_shard", "Roof", 2.50, Color.fromRGB(59, 130, 246), "&#3B82F6", "cerulite_ore", false),
        UMBRITE("Umbrite", "abyssal_umbrite_shard", "Town Anomaly", 3.10, Color.fromRGB(192, 132, 252), "&#C084FC", "umbrite_ore", false);

        public final String label;
        public final String shardItemId;
        public final String zoneLabel;
        public final double toughness;
        public final Color particleColor;
        public final String hex;
        public final String defaultModelBase;
        public final boolean legacyFurniture;

        CrystalType(String label, String shardItemId, String zoneLabel, double toughness,
                    Color particleColor, String hex, String defaultModelBase, boolean legacyFurniture) {
            this.label = label;
            this.shardItemId = shardItemId;
            this.zoneLabel = zoneLabel;
            this.toughness = toughness;
            this.particleColor = particleColor;
            this.hex = hex;
            this.defaultModelBase = defaultModelBase;
            this.legacyFurniture = legacyFurniture;
        }

        public String modelForMount(String mountTag) {
            if (legacyFurniture) return defaultModelBase;
            String m = mountTag != null ? mountTag.trim().toLowerCase(Locale.ROOT) : "floor";
            if (!m.equals("wall") && !m.equals("roof")) m = "floor";
            return defaultModelBase + "_" + m;
        }

        public static @Nullable CrystalType fromFurnitureId(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            String s = raw.toLowerCase(Locale.ROOT);
            if (s.contains("crystal_mushroom")) return MUSHROOM;
            if (s.contains("carmine_ore") || s.contains("redstone_ore") || s.contains("crystal_carmine")) return CARMINE;
            if (s.contains("viridian_ore") || s.contains("emerald_ore") || s.contains("crystal_viridian")) return VIRIDIAN;
            if (s.contains("zircon_ore") || s.contains("diamond_ore") || s.contains("crystal_zircon")) return ZIRCON;
            if (s.contains("cerulite_ore") || s.contains("lapis_ore") || s.contains("crystal_cerulite")) return CERULITE;
            if (s.contains("umbrite_ore") || s.contains("amethyst_ore") || s.contains("crystal_umbrite")) return UMBRITE;
            return null;
        }

        public static @Nullable CrystalType parse(@Nullable String input) {
            if (input == null || input.isBlank()) return null;
            String low = input.trim().toLowerCase(Locale.ROOT);
            for (CrystalType t : values()) {
                if (t.name().equalsIgnoreCase(low) || t.label.equalsIgnoreCase(low)) {
                    return t;
                }
            }
            return switch (low) {
                case "red", "redstone" -> CARMINE;
                case "green", "emerald" -> VIRIDIAN;
                case "shroom" -> MUSHROOM;
                case "white", "diamond" -> ZIRCON;
                case "blue", "lapis", "yellow" -> CERULITE;
                case "purple", "amethyst" -> UMBRITE;
                default -> null;
            };
        }
    }

    public static final class AnomalySpot {
        public final String id;
        public final String worldName;
        public final double x, y, z;
        public final String mountTag;
        public final float yaw;

        public AnomalySpot(String id, String worldName, double x, double y, double z) {
            this(id, worldName, x, y, z, "FLOOR", 0.0f);
        }

        public AnomalySpot(String id, String worldName, double x, double y, double z, String mountTag, float yaw) {
            this.id = id;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.mountTag = (mountTag != null && !mountTag.isBlank()) ? mountTag.toUpperCase(Locale.ROOT) : "FLOOR";
            this.yaw = yaw;
        }

        public @Nullable Location toLocation() {
            World w = Bukkit.getWorld(worldName);
            return w != null ? new Location(w, x, y, z, yaw, 0.0f) : null;
        }
    }

    public static final class SavedCrystalNode {
        public final String blockKey;
        public final String worldName;
        public final int x, y, z;
        public final CrystalType type;
        public final String mountTag;
        public final float yaw;
        public final String modelId;

        public SavedCrystalNode(String blockKey, String worldName, int x, int y, int z,
                                CrystalType type, String mountTag, float yaw, String modelId) {
            this.blockKey = blockKey;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.type = type;
            this.mountTag = mountTag;
            this.yaw = yaw;
            this.modelId = modelId;
        }

        public String configKey() {
            return blockKey.replace(':', '_').replace('.', '_');
        }

        public @Nullable Block toBlock() {
            World w = Bukkit.getWorld(worldName);
            return w != null ? w.getBlockAt(x, y, z) : null;
        }

        public @Nullable Location toCenterLocation() {
            World w = Bukkit.getWorld(worldName);
            return w != null ? new Location(w, x + 0.5, y + 0.5, z + 0.5) : null;
        }
    }

    private static final class ActiveCrystalState {
        final UUID entityUuid;
        final CrystalType type;
        final boolean temporaryAnomaly;
        double progress = 0.0; // 0.0 -> 1.0 across stages 1 (0.33), 2 (0.66), 3 (1.00 shatter)
        int stage = 0;         // 0 = intact, 1 = crack 1, 2 = crack 2, 3 = shattered/regen
        long lastProgressAtMs = 0L;
        long lastHitAnimMs = 0L;
        long respawnAtMs = 0L;
        @Nullable ItemStack savedHelmet;
        @Nullable EulerAngle savedHeadPose;
        final List<Location> clearedBarrierBlocks = new ArrayList<>();

        ActiveCrystalState(UUID entityUuid, CrystalType type, boolean temporaryAnomaly) {
            this.entityUuid = entityUuid;
            this.type = type;
            this.temporaryAnomaly = temporaryAnomaly;
        }
    }

    private static final class ActiveAnomalyInstance {
        final String spotId;
        final UUID entityUuid;
        final Object customFurniture;
        final long expiresAtMs;

        ActiveAnomalyInstance(String spotId, UUID entityUuid, Object customFurniture, long expiresAtMs) {
            this.spotId = spotId;
            this.entityUuid = entityUuid;
            this.customFurniture = customFurniture;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final class MiningSession {
        UUID standUuid;
        String blockKey;
        boolean holdingDig;
        long lastSwingMs;
        long lastWarnMs;
        long lastFullBagWarnMs;
    }

    private static final class CrystalHudBar {
        final BossBar bar;
        long hideAtMs;

        CrystalHudBar(BossBar bar, long hideAtMs) {
            this.bar = bar;
            this.hideAtMs = hideAtMs;
        }
    }

    private final DCCosmetics plugin;
    private final AbyssalConfig config;
    private final AbyssalArmorService armorService;
    private final AbyssalAudioEngine audioEngine;
    private final File crystalsFile;
    private final File crystalsBackupFile;
    private final File crystalsBackupDir;
    private final Object saveLock = new Object();
    private @Nullable AbyssalMirrorService mirrorService;

    private final Map<String, SavedCrystalNode> savedNodes = new ConcurrentHashMap<>();
    private final Map<String, UUID> activeBlockOwners = new ConcurrentHashMap<>();
    private final Map<String, UUID> lodDisplays = new ConcurrentHashMap<>();
    private final Map<String, AnomalySpot> anomalySpots = new LinkedHashMap<>();
    private final Map<UUID, ActiveCrystalState> crystalStates = new ConcurrentHashMap<>();
    private final Map<String, ActiveAnomalyInstance> activeAnomalies = new ConcurrentHashMap<>();
    private final Map<UUID, MiningSession> miningSessions = new ConcurrentHashMap<>();
    private final Map<UUID, CrystalHudBar> crystalBossBars = new ConcurrentHashMap<>();

    private BukkitTask regenAndAnomalyTask;
    private BukkitTask fastMiningTask;
    private @Nullable PacketListener digPacketListener;
    private long nextAnomalySpawnAtMs = 0L;
    private long lastTimedBackupMs = 0L;
    private int periodicSaveTick = 0;
    private int fastTickStep = 0;
    private volatile boolean dirty = false;

    // Safe ItemsAdder reflection
    private boolean iaInit = false;
    private boolean iaAvailable = false;
    private Method iaByAlreadySpawned;
    private Method iaFurnitureGetNamespacedId;
    private Method iaFurnitureSpawnPrecise;
    private Method iaFurnitureGetEntity;
    private Method iaFurnitureRemove;
    private Method iaCustomStackByItem;
    private Method iaCustomStackGetNamespacedId;

    public AbyssalCrystalService(DCCosmetics plugin, AbyssalConfig config,
                                 AbyssalArmorService armorService, AbyssalAudioEngine audioEngine) {
        this.plugin = plugin;
        this.config = config;
        this.armorService = armorService;
        this.audioEngine = audioEngine;
        this.crystalsFile = new File(config.getBaseDir(), "crystals.yml");
        this.crystalsBackupFile = new File(config.getBaseDir(), "crystals.yml.bak");
        this.crystalsBackupDir = new File(new File(config.getBaseDir(), "backups"), "crystals");
    }

    public static String toBlockKey(String worldName, int x, int y, int z) {
        String w = worldName != null ? worldName.toLowerCase(Locale.ROOT) : "islands";
        return w + ":" + x + ":" + y + ":" + z;
    }

    public static @Nullable String toBlockKey(@Nullable Block block) {
        if (block == null || block.getWorld() == null) return null;
        return toBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    public void setMirrorService(@Nullable AbyssalMirrorService mirrorService) {
        this.mirrorService = mirrorService;
    }

    public void clearMiningSession(UUID uuid) {
        if (uuid != null) {
            miningSessions.remove(uuid);
            hideCrystalBossBar(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                syncDrillVisualState(p, false);
            }
        }
    }

    public void load() {
        savedNodes.clear();
        activeBlockOwners.clear();
        despawnAllLodDisplays();
        anomalySpots.clear();
        dirty = false;

        boolean loadedPrimary = parseCrystalsYaml(crystalsFile);
        if (!loadedPrimary || (savedNodes.isEmpty() && anomalySpots.isEmpty())) {
            File recovery = findLatestValidBackup();
            if (recovery != null && parseCrystalsYaml(recovery)) {
                plugin.getLogger().warning("[Abyssal] Recovered crystals.yml (" + savedNodes.size()
                        + " crystal nodes, " + anomalySpots.size() + " anomaly spots) from backup: " + recovery.getName());
                if (dirty) {
                    save();
                } else {
                    try {
                        Files.copy(recovery.toPath(), crystalsFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    } catch (IOException ignored) {}
                }
                return;
            }
            if (!crystalsFile.exists()) {
                save();
            }
            return;
        }
        if (dirty) {
            save();
        }
    }

    private boolean parseCrystalsYaml(File file) {
        if (file == null || !file.exists() || file.length() < 10L) return false;
        try {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);

            ConfigurationSection spotSec = cfg.getConfigurationSection("anomaly-spots");
            if (spotSec != null) {
                for (String key : spotSec.getKeys(false)) {
                    ConfigurationSection s = spotSec.getConfigurationSection(key);
                    if (s == null) continue;
                    anomalySpots.put(key.toLowerCase(Locale.ROOT), new AnomalySpot(
                            key.toLowerCase(Locale.ROOT),
                            s.getString("world", config.getAbyssalWorldName()),
                            s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                            s.getString("mount", "FLOOR"),
                            (float) s.getDouble("yaw", 0.0)
                    ));
                }
            }

            ConfigurationSection nodeSec = cfg.getConfigurationSection("nodes");
            if (nodeSec != null) {
                for (String key : nodeSec.getKeys(false)) {
                    ConfigurationSection s = nodeSec.getConfigurationSection(key);
                    if (s == null) continue;
                    String world = s.getString("world", config.getAbyssalWorldName());
                    int x = s.getInt("x");
                    int y = s.getInt("y");
                    int z = s.getInt("z");
                    CrystalType type = CrystalType.parse(s.getString("type"));
                    if (type == null) continue;
                    String mount = s.getString("mount", "FLOOR").toUpperCase(Locale.ROOT);
                    float yaw = (float) s.getDouble("yaw", 0.0);
                    if (type == CrystalType.UMBRITE) {
                        registerMigratedAnomalySpot(world, x, y, z, mount, yaw);
                        dirty = true;
                        continue;
                    }
                    String modelId = s.getString("model", type.modelForMount(mount));
                    String blockKey = toBlockKey(world, x, y, z);
                    savedNodes.put(blockKey, new SavedCrystalNode(blockKey, world, x, y, z, type, mount, yaw, modelId));
                }
            }
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("[Abyssal] Error parsing crystal file " + file.getName() + ": " + t.getMessage());
            return false;
        }
    }

    private boolean registerMigratedAnomalySpot(String worldName, int x, int y, int z, String mountTag, float yaw) {
        String w = worldName != null && !worldName.isBlank() ? worldName : config.getAbyssalWorldName();
        double sx = x + 0.5;
        double sy = y + 0.5;
        double sz = z + 0.5;
        for (AnomalySpot existing : anomalySpots.values()) {
            if (!existing.worldName.equalsIgnoreCase(w)) continue;
            if (Math.abs(existing.x - sx) < 0.9 && Math.abs(existing.y - sy) < 0.9 && Math.abs(existing.z - sz) < 0.9) {
                return false;
            }
        }
        String key = ("umbrite_" + w + "_" + x + "_" + y + "_" + z).toLowerCase(Locale.ROOT);
        anomalySpots.put(key, new AnomalySpot(key, w, sx, sy, sz, mountTag != null ? mountTag : "FLOOR", yaw));
        dirty = true;
        return true;
    }

    private @Nullable File findLatestValidBackup() {
        List<File> candidates = new ArrayList<>();
        if (crystalsBackupDir.isDirectory()) {
            File[] snaps = crystalsBackupDir.listFiles((dir, name) -> name.endsWith(".yml"));
            if (snaps != null) {
                Arrays.sort(snaps, Comparator.comparingLong(File::lastModified).reversed());
                candidates.addAll(Arrays.asList(snaps));
            }
        }
        if (crystalsBackupFile.exists()) {
            candidates.add(crystalsBackupFile);
        }
        for (File cand : candidates) {
            if (cand.length() < 16L) continue;
            try {
                YamlConfiguration probe = YamlConfiguration.loadConfiguration(cand);
                ConfigurationSection n = probe.getConfigurationSection("nodes");
                ConfigurationSection a = probe.getConfigurationSection("anomaly-spots");
                if ((n != null && !n.getKeys(false).isEmpty()) || (a != null && !a.getKeys(false).isEmpty())) {
                    return cand;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    public void save() {
        saveInternal(false, null);
    }

    public @Nullable File createManualBackup(String label) {
        saveInternal(true, label);
        File[] snaps = crystalsBackupDir.listFiles((dir, name) -> name.endsWith(".yml"));
        if (snaps == null || snaps.length == 0) return crystalsBackupFile.exists() ? crystalsBackupFile : null;
        Arrays.sort(snaps, Comparator.comparingLong(File::lastModified).reversed());
        return snaps[0];
    }

    public int getBackupCount() {
        if (!crystalsBackupDir.isDirectory()) return 0;
        File[] snaps = crystalsBackupDir.listFiles((dir, name) -> name.endsWith(".yml"));
        return snaps != null ? snaps.length : 0;
    }

    public int getSavedNodeCount() {
        return savedNodes.size();
    }

    public @Nullable File restoreLatestBackup() {
        File recovery = findLatestValidBackup();
        if (recovery == null) return null;
        synchronized (saveLock) {
            try {
                Files.copy(recovery.toPath(), crystalsFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                plugin.getLogger().warning("[Abyssal] Failed copying backup to crystals.yml: " + e.getMessage());
                return null;
            }
        }
        load();
        Bukkit.getScheduler().runTask(plugin, this::attachLoadedCrystalModels);
        return recovery;
    }

    private void saveInternal(boolean forceSnapshot, @Nullable String snapshotLabel) {
        synchronized (saveLock) {
            try {
                File parent = crystalsFile.getParentFile();
                if (parent != null) parent.mkdirs();

                YamlConfiguration cfg = new YamlConfiguration();
                cfg.set("schema-version", 2);
                for (SavedCrystalNode node : savedNodes.values()) {
                    String path = "nodes." + node.configKey();
                    cfg.set(path + ".world", node.worldName);
                    cfg.set(path + ".x", node.x);
                    cfg.set(path + ".y", node.y);
                    cfg.set(path + ".z", node.z);
                    cfg.set(path + ".type", node.type.name());
                    cfg.set(path + ".mount", node.mountTag);
                    cfg.set(path + ".yaw", node.yaw);
                    cfg.set(path + ".model", node.modelId);
                }
                for (AnomalySpot spot : anomalySpots.values()) {
                    String path = "anomaly-spots." + spot.id;
                    cfg.set(path + ".world", spot.worldName);
                    cfg.set(path + ".x", spot.x);
                    cfg.set(path + ".y", spot.y);
                    cfg.set(path + ".z", spot.z);
                    cfg.set(path + ".mount", spot.mountTag);
                    cfg.set(path + ".yaw", spot.yaw);
                }

                String serialized = cfg.saveToString();
                File tmp = new File(crystalsFile.getParentFile(), "crystals.yml.tmp");
                Files.writeString(tmp.toPath(), serialized, StandardCharsets.UTF_8);

                // Protect last known good primary file in crystals.yml.bak + rotating timestamped snapshots
                if (crystalsFile.exists() && crystalsFile.length() > 10L) {
                    Files.copy(crystalsFile.toPath(), crystalsBackupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }

                long now = System.currentTimeMillis();
                if (forceSnapshot || (now - lastTimedBackupMs >= AUTO_SNAPSHOT_INTERVAL_MS && (!savedNodes.isEmpty() || !anomalySpots.isEmpty()))) {
                    crystalsBackupDir.mkdirs();
                    String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date(now));
                    String suffix = (snapshotLabel != null && !snapshotLabel.isBlank())
                            ? "-" + snapshotLabel.replaceAll("[^a-zA-Z0-9_-]", "") : "";
                    File snap = new File(crystalsBackupDir, "crystals-" + stamp + suffix + ".yml");
                    Files.writeString(snap.toPath(), serialized, StandardCharsets.UTF_8);
                    lastTimedBackupMs = now;
                    pruneOldBackups();
                }

                try {
                    Files.move(tmp.toPath(), crystalsFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(tmp.toPath(), crystalsFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                dirty = false;
            } catch (IOException e) {
                plugin.getLogger().warning("[Abyssal] Failed atomic saving crystals.yml: " + e.getMessage());
            }
        }
    }

    private void pruneOldBackups() {
        File[] snaps = crystalsBackupDir.listFiles((dir, name) -> name.endsWith(".yml"));
        if (snaps == null || snaps.length <= MAX_ROLLING_BACKUPS) return;
        Arrays.sort(snaps, Comparator.comparingLong(File::lastModified).reversed());
        for (int i = MAX_ROLLING_BACKUPS; i < snaps.length; i++) {
            try { snaps[i].delete(); } catch (Throwable ignored) {}
        }
    }

    public void start() {
        stop();
        load();
        nextAnomalySpawnAtMs = System.currentTimeMillis() + (Math.min(config.getAnomalyIntervalSeconds(), 180) * 1000L);
        regenAndAnomalyTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickCrystalsAndAnomalies, 20L, 20L);
        fastMiningTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickContinuousMiningAndMagnets, 6L, 2L);
        registerDigPacketListener();
        Bukkit.getScheduler().runTaskLater(plugin, this::attachLoadedCrystalModels, 25L);
    }

    public void attachLoadedCrystalModels() {
        purgeLegacyUmbriteAndMigrate();
        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w == null) return;
        for (Chunk c : w.getLoadedChunks()) {
            ensureChunkCrystalModels(c);
        }
    }

    public int purgeLegacyUmbriteAndMigrate() {
        int removed = 0;
        Iterator<Map.Entry<String, SavedCrystalNode>> sit = savedNodes.entrySet().iterator();
        while (sit.hasNext()) {
            Map.Entry<String, SavedCrystalNode> entry = sit.next();
            SavedCrystalNode node = entry.getValue();
            if (node.type != CrystalType.UMBRITE) continue;
            registerMigratedAnomalySpot(node.worldName, node.x, node.y, node.z, node.mountTag, node.yaw);
            sit.remove();
            UUID ownerUuid = activeBlockOwners.remove(entry.getKey());
            if (ownerUuid != null) {
                Entity ent = Bukkit.getEntity(ownerUuid);
                if (ent instanceof ArmorStand as) {
                    clearNearbyBarriers(as.getLocation(), 1);
                    removeCrystalArmorStandForce(as);
                }
            }
            Block b = node.toBlock();
            if (b != null && b.getChunk().isLoaded() && b.getType() == Material.BARRIER) {
                b.setType(Material.AIR, false);
            }
            removed++;
            dirty = true;
        }

        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w != null) {
            for (Entity ent : w.getEntitiesByClass(ArmorStand.class)) {
                ArmorStand as = (ArmorStand) ent;
                if (identifyCrystalType(as) != CrystalType.UMBRITE) continue;
                if (isTemporaryAnomalyEntity(as.getUniqueId())) continue;
                Block ownerBlock = resolveCrystalOwnerBlock(as);
                String bKey = toBlockKey(ownerBlock);
                if (bKey != null) {
                    savedNodes.remove(bKey);
                    activeBlockOwners.remove(bKey);
                    registerMigratedAnomalySpot(
                            ownerBlock.getWorld().getName(),
                            ownerBlock.getX(), ownerBlock.getY(), ownerBlock.getZ(),
                            resolveMountTag(as).toUpperCase(Locale.ROOT),
                            as.getLocation().getYaw()
                    );
                    if (ownerBlock.getType() == Material.BARRIER) {
                        ownerBlock.setType(Material.AIR, false);
                    }
                }
                clearNearbyBarriers(as.getLocation(), 1);
                removeCrystalArmorStandForce(as);
                removed++;
                dirty = true;
            }
        }
        if (removed > 0 || dirty) {
            save();
        }
        return removed;
    }

    public void ensureChunkCrystalModels(@Nullable Chunk chunk) {
        if (chunk == null || !chunk.isLoaded()) return;
        boolean adoptedAny = false;

        for (Entity ent : chunk.getEntities()) {
            if (!(ent instanceof ArmorStand as)) continue;
            CrystalType ct = identifyCrystalType(as);
            if (ct == null) continue;
            String modelId = resolveRawCrystalModelId(as);
            if (modelId == null || modelId.isBlank()) continue;

            if (!ct.legacyFurniture && !as.isMarker()) {
                as.setMarker(true);
            }
            if (!ct.legacyFurniture && as.isSmall()) {
                as.setSmall(false);
            }

            Block ownerBlock = resolveCrystalOwnerBlock(as);
            String bKey = toBlockKey(ownerBlock);

            // Clean up all static/legacy town Umbrite nodes — Umbrite spawns strictly as rare dynamic Anomalies
            if (ct == CrystalType.UMBRITE && !isTemporaryAnomalyEntity(as.getUniqueId())) {
                if (bKey != null) {
                    savedNodes.remove(bKey);
                    activeBlockOwners.remove(bKey);
                    registerMigratedAnomalySpot(
                            ownerBlock.getWorld().getName(),
                            ownerBlock.getX(), ownerBlock.getY(), ownerBlock.getZ(),
                            resolveMountTag(as).toUpperCase(Locale.ROOT),
                            as.getLocation().getYaw()
                    );
                    adoptedAny = true;
                }
                if (ownerBlock != null && ownerBlock.getType() == Material.BARRIER) {
                    ownerBlock.setType(Material.AIR, false);
                }
                clearNearbyBarriers(as.getLocation(), 1);
                removeCrystalArmorStandForce(as);
                continue;
            }

            if (bKey != null) {
                as.getPersistentDataContainer().set(CRYSTAL_BLOCK_KEY, PersistentDataType.STRING, bKey);
                activeBlockOwners.put(bKey, as.getUniqueId());
                if (!ct.legacyFurniture && !isTemporaryAnomalyEntity(as.getUniqueId()) && !savedNodes.containsKey(bKey)) {
                    String mountTag = resolveMountTag(as).toUpperCase(Locale.ROOT);
                    savedNodes.put(bKey, new SavedCrystalNode(
                            bKey, ownerBlock.getWorld().getName(), ownerBlock.getX(), ownerBlock.getY(), ownerBlock.getZ(),
                            ct, mountTag, as.getLocation().getYaw(), modelId
                    ));
                    adoptedAny = true;
                }
            }

            ActiveCrystalState st = crystalStates.get(as.getUniqueId());
            if (st != null && st.stage >= 3) continue;
            if (!ct.legacyFurniture && ownerBlock != null && ownerBlock.getType().isAir()) {
                ownerBlock.setType(Material.BARRIER, false);
            }
            AbyssalModelBridge.attachCrystalModel(as, modelId, false);
        }

        // Auto-heal any saved node in this chunk whose entity went missing (e.g. accidental entity purge)
        String chunkWorld = chunk.getWorld().getName();
        int cx = chunk.getX();
        int cz = chunk.getZ();
        for (SavedCrystalNode node : savedNodes.values()) {
            if (node.type == CrystalType.UMBRITE) continue;
            if (!node.worldName.equalsIgnoreCase(chunkWorld)) continue;
            if ((node.x >> 4) != cx || (node.z >> 4) != cz) continue;
            UUID ownerUuid = activeBlockOwners.get(node.blockKey);
            Entity existing = ownerUuid != null ? Bukkit.getEntity(ownerUuid) : null;
            if (existing instanceof ArmorStand as && as.isValid()) continue;

            Block b = node.toBlock();
            if (b != null) {
                placeW6CrystalNodeInternal(node.type, b, mountTagToFace(node.mountTag, node.yaw), node.yaw, false, false);
            }
        }

        if (adoptedAny) {
            save();
        }
    }

    private Block resolveCrystalOwnerBlock(ArmorStand as) {
        String pdcKey = as.getPersistentDataContainer().get(CRYSTAL_BLOCK_KEY, PersistentDataType.STRING);
        if (pdcKey != null) {
            SavedCrystalNode known = savedNodes.get(pdcKey);
            if (known != null) {
                Block kb = known.toBlock();
                if (kb != null) return kb;
            }
            String[] parts = pdcKey.split(":");
            if (parts.length == 4) {
                try {
                    World w = Bukkit.getWorld(parts[0]);
                    if (w != null) {
                        return w.getBlockAt(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
        Location l = as.getLocation();
        String mount = resolveMountTag(as);
        if (mount.equalsIgnoreCase("Roof")) {
            return l.clone().add(0, -0.5, 0).getBlock();
        }
        if (mount.equalsIgnoreCase("Wall")) {
            double rad = Math.toRadians(l.getYaw());
            double nx = -Math.sin(rad);
            double nz = Math.cos(rad);
            return l.clone().add(nx * 0.45, 0, nz * 0.45).getBlock();
        }
        return l.clone().add(0, 0.25, 0).getBlock();
    }

    private static BlockFace mountTagToFace(String mountTag, float yaw) {
        if ("ROOF".equalsIgnoreCase(mountTag)) return BlockFace.DOWN;
        if ("WALL".equalsIgnoreCase(mountTag)) {
            float norm = ((yaw % 360f) + 360f) % 360f;
            if (norm >= 315f || norm < 45f) return BlockFace.SOUTH;
            if (norm >= 45f && norm < 135f) return BlockFace.WEST;
            if (norm >= 135f && norm < 225f) return BlockFace.NORTH;
            return BlockFace.EAST;
        }
        return BlockFace.UP;
    }

    public static @Nullable CrystalType getPlacerItemType(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("ItemsAdder")) {
                Class<?> csClass = Class.forName("dev.lone.itemsadder.api.CustomStack");
                Object cs = csClass.getMethod("byItemStack", ItemStack.class).invoke(null, stack);
                if (cs != null) {
                    Object idObj = csClass.getMethod("getNamespacedID").invoke(cs);
                    if (idObj != null) {
                        CrystalType ct = CrystalType.fromFurnitureId(idObj.toString());
                        if (ct != null && !ct.legacyFurniture) return ct;
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (stack.hasItemMeta() && stack.getItemMeta().hasItemModel()) {
            NamespacedKey nk = stack.getItemMeta().getItemModel();
            if (nk != null) {
                String s = nk.toString().toLowerCase(Locale.ROOT);
                if (s.contains("crystal_") && s.contains("_node")) {
                    CrystalType ct = CrystalType.fromFurnitureId(s);
                    if (ct != null && !ct.legacyFurniture) return ct;
                }
            }
        }
        return null;
    }

    /**
     * Spawns a persistent W6 ModelEngine Crystal Ore oriented smoothly onto a Floor, Wall, or Roof block.
     * Prevents placing duplicates in the exact same block coordinate (even if broken/regenerating).
     */
    public @Nullable ArmorStand placeW6CrystalNode(CrystalType type, Block placedBlock, BlockFace attachedFace, float fallbackYaw) {
        if (hasCrystalAtBlock(placedBlock)) return null;
        return placeW6CrystalNodeInternal(type, placedBlock, attachedFace, fallbackYaw, false, true);
    }

    private @Nullable ArmorStand placeW6CrystalNodeInternal(CrystalType type, Block placedBlock, BlockFace attachedFace,
                                                            float fallbackYaw, boolean temporaryAnomaly, boolean saveNow) {
        if (type == null || type.legacyFurniture || placedBlock == null || placedBlock.getWorld() == null) return null;
        World w = placedBlock.getWorld();

        String mountTag;
        Location spawnLoc;
        float storedYaw = fallbackYaw;
        if (attachedFace == BlockFace.DOWN) {
            mountTag = "ROOF";
            spawnLoc = new Location(w, placedBlock.getX() + 0.5, placedBlock.getY() + 1.0, placedBlock.getZ() + 0.5, fallbackYaw, 0.0f);
        } else if (attachedFace == BlockFace.UP || attachedFace == BlockFace.SELF) {
            mountTag = "FLOOR";
            spawnLoc = new Location(w, placedBlock.getX() + 0.5, placedBlock.getY(), placedBlock.getZ() + 0.5, fallbackYaw, 0.0f);
        } else {
            mountTag = "WALL";
            float outYaw = switch (attachedFace) {
                case SOUTH -> 0.0f;
                case WEST -> 90.0f;
                case NORTH -> 180.0f;
                case EAST -> -90.0f;
                default -> fallbackYaw;
            };
            storedYaw = outYaw;
            double bx = placedBlock.getX() + 0.5 - (attachedFace.getModX() * 0.5);
            double by = placedBlock.getY() + 0.5;
            double bz = placedBlock.getZ() + 0.5 - (attachedFace.getModZ() * 0.5);
            spawnLoc = new Location(w, bx, by, bz, outYaw, 0.0f);
        }

        placedBlock.setType(Material.BARRIER, false);
        String modelId = type.modelForMount(mountTag);
        String bKey = toBlockKey(placedBlock);

        ArmorStand stand = w.spawn(spawnLoc, ArmorStand.class, as -> {
            as.setVisible(false);
            as.setGravity(false);
            as.setInvulnerable(true);
            as.setBasePlate(false);
            as.setSmall(false);
            // Marker=true eliminates the 0.5x1.975 invisible ArmorStand collision box so hold-LMB always hits BARRIER cleanly
            as.setMarker(true);
            as.setPersistent(true);
            var pdc = as.getPersistentDataContainer();
            pdc.set(CRYSTAL_TYPE_KEY, PersistentDataType.STRING, type.name());
            pdc.set(CRYSTAL_MOUNT_KEY, PersistentDataType.STRING, mountTag);
            pdc.set(CRYSTAL_MODEL_KEY, PersistentDataType.STRING, modelId);
            if (bKey != null) {
                pdc.set(CRYSTAL_BLOCK_KEY, PersistentDataType.STRING, bKey);
            }
        });

        if (bKey != null) {
            activeBlockOwners.put(bKey, stand.getUniqueId());
            if (!temporaryAnomaly) {
                savedNodes.put(bKey, new SavedCrystalNode(
                        bKey, w.getName(), placedBlock.getX(), placedBlock.getY(), placedBlock.getZ(),
                        type, mountTag, storedYaw, modelId
                ));
                dirty = true;
                if (saveNow) {
                    save();
                }
            }
        }
        AbyssalModelBridge.attachCrystalModel(stand, modelId, true);
        return stand;
    }

    public void stop() {
        unregisterDigPacketListener();
        if (fastMiningTask != null) {
            fastMiningTask.cancel();
            fastMiningTask = null;
        }
        if (regenAndAnomalyTask != null) {
            regenAndAnomalyTask.cancel();
            regenAndAnomalyTask = null;
        }
        miningSessions.clear();
        clearAllCrystalBossBars();
        despawnAllLodDisplays();
        restoreAllShatteredCrystals();
        despawnAllAnomalies();
        save();
    }

    public AnomalySpot addAnomalySpot(String id, Location loc) {
        String key = id.trim().toLowerCase(Locale.ROOT);
        AnomalySpot spot = new AnomalySpot(key, loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ());
        anomalySpots.put(key, spot);
        save();
        return spot;
    }

    public boolean removeAnomalySpot(String id) {
        if (id == null) return false;
        AnomalySpot removed = anomalySpots.remove(id.toLowerCase(Locale.ROOT));
        if (removed != null) {
            save();
            return true;
        }
        return false;
    }

    public Map<String, AnomalySpot> getAnomalySpots() {
        return Collections.unmodifiableMap(anomalySpots);
    }

    public int getActiveAnomalyCount() {
        return activeAnomalies.size();
    }

    /**
     * Restores all shattered static crystals AND immediately materializes Purple Mnemic Anomalies up to cap.
     *
     * @return number of Purple Mnemic Anomalies newly spawned
     */
    public int forceRegenAll() {
        restoreAllShatteredCrystals();
        attachLoadedCrystalModels();
        long now = System.currentTimeMillis();
        int spawned = spawnAnomalyWave(now);
        nextAnomalySpawnAtMs = now + (config.getAnomalyIntervalSeconds() * 1000L);
        return spawned;
    }

    public boolean hasCrystalAtBlock(@Nullable Block block) {
        if (block == null || block.getWorld() == null) return false;
        String bKey = toBlockKey(block);
        if (bKey != null) {
            if (savedNodes.containsKey(bKey)) return true;
            UUID ownerUuid = activeBlockOwners.get(bKey);
            if (ownerUuid != null) {
                Entity ent = Bukkit.getEntity(ownerUuid);
                if (ent instanceof ArmorStand as && as.isValid()) return true;
                activeBlockOwners.remove(bKey);
            }
        }
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        for (Entity ent : block.getWorld().getNearbyEntities(center, 1.15, 1.35, 1.15)) {
            if (ent instanceof ArmorStand as && identifyCrystalType(as) != null) {
                Block owned = resolveCrystalOwnerBlock(as);
                if (owned.getX() == block.getX() && owned.getY() == block.getY() && owned.getZ() == block.getZ()) {
                    return true;
                }
                if (as.getLocation().distanceSquared(center) < 0.65 * 0.65) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean hasNearbyCrystal(Location center, double radius) {
        if (center == null || center.getWorld() == null) return false;
        if (hasCrystalAtBlock(center.getBlock())) return true;
        double rSq = radius * radius;
        for (Entity ent : center.getWorld().getNearbyEntities(center, radius + 0.9, 1.5, radius + 0.9)) {
            if (ent instanceof ArmorStand as && identifyCrystalType(as) != null) {
                Location l = as.getLocation();
                double dx = l.getX() - center.getX();
                double dz = l.getZ() - center.getZ();
                double dy = l.getY() - center.getY();
                if ((dx * dx + dz * dz + dy * dy) <= rSq) {
                    return true;
                }
            }
        }
        return false;
    }

    public void handleCreativeBarrierBreak(Block brokenBarrier) {
        ArmorStand stand = resolveTargetCrystal(null, brokenBarrier);
        String bKey = toBlockKey(brokenBarrier);
        boolean changed = false;
        if (bKey != null) {
            activeBlockOwners.remove(bKey);
            if (savedNodes.remove(bKey) != null) changed = true;
        }
        if (stand != null) {
            UUID uid = stand.getUniqueId();
            crystalStates.remove(uid);
            removeAnomalyEntityByUuid(uid);
            Block owned = resolveCrystalOwnerBlock(stand);
            String standBKey = toBlockKey(owned);
            if (standBKey != null) {
                activeBlockOwners.remove(standBKey);
                if (savedNodes.remove(standBKey) != null) changed = true;
            }
            if (owned.getType() == Material.BARRIER) owned.setType(Material.AIR, false);
            if (brokenBarrier.getType() == Material.BARRIER) brokenBarrier.setType(Material.AIR, false);
            removeCrystalArmorStandForce(stand);
        }
        if (changed) save();
    }

    public record ListedCrystal(
            String targetId,
            CrystalType type,
            String mountTag,
            String statusTag,
            boolean isSpot,
            Location location
    ) {}

    public List<ListedCrystal> scanAllCrystalsInAbyssal(@Nullable String filterRaw) {
        String filter = filterRaw != null ? filterRaw.trim().toLowerCase(Locale.ROOT) : "all";
        List<ListedCrystal> results = new ArrayList<>();
        Set<String> coveredBlockKeys = new HashSet<>();

        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w != null && !filter.equals("anomalies") && !filter.equals("spots")) {
            for (ArmorStand as : w.getEntitiesByClass(ArmorStand.class)) {
                if (!config.isInAbyssalDimension(as.getLocation())) continue;
                CrystalType ct = identifyCrystalType(as);
                if (ct == null) continue;

                Block ownerBlock = resolveCrystalOwnerBlock(as);
                String bKey = toBlockKey(ownerBlock);
                if (bKey != null) coveredBlockKeys.add(bKey);

                ActiveCrystalState st = crystalStates.get(as.getUniqueId());
                if (filter.equals("shattered") && (st == null || st.stage < 3)) continue;
                if (!filter.equals("all") && !filter.equals("shattered")
                        && !ct.name().equalsIgnoreCase(filter) && !ct.label.equalsIgnoreCase(filter)) {
                    continue;
                }

                String mountTag = resolveMountTag(as);
                String statusTag;
                if (st == null || st.stage == 0) {
                    statusTag = "&#55FF55Intact";
                } else if (st.stage < 3) {
                    statusTag = "&#FDE047Stage " + st.stage + "/3";
                } else {
                    long remS = Math.max(1L, (st.respawnAtMs - System.currentTimeMillis()) / 1000L);
                    statusTag = "&#94A3B8Regen " + remS + "s";
                }
                results.add(new ListedCrystal(
                        as.getUniqueId().toString(),
                        ct,
                        mountTag,
                        statusTag,
                        false,
                        as.getLocation().clone().add(0, 1.2, 0)
                ));
            }
        }

        // Also include saved crystals in unloaded chunks so /abyssal crystal list covers all 200+ map crystals
        if (!filter.equals("anomalies") && !filter.equals("spots") && !filter.equals("shattered")) {
            for (SavedCrystalNode node : savedNodes.values()) {
                if (coveredBlockKeys.contains(node.blockKey)) continue;
                if (!filter.equals("all")
                        && !node.type.name().equalsIgnoreCase(filter)
                        && !node.type.label.equalsIgnoreCase(filter)) {
                    continue;
                }
                Location nl = node.toCenterLocation();
                if (nl == null) continue;
                String mountPretty = switch (node.mountTag.toUpperCase(Locale.ROOT)) {
                    case "ROOF" -> "Roof";
                    case "WALL" -> "Wall";
                    default -> "Floor";
                };
                results.add(new ListedCrystal(
                        "node:" + node.blockKey,
                        node.type,
                        mountPretty,
                        "&#94A3B8Saved (Unloaded)",
                        false,
                        nl.clone().add(0, 1.0, 0)
                ));
            }
        }

        if (filter.equals("all") || filter.equals("anomalies") || filter.equals("spots")
                || filter.equals("umbrite") || filter.equals("purple")) {
            for (AnomalySpot sp : anomalySpots.values()) {
                Location sl = sp.toLocation();
                if (sl == null) continue;
                boolean activeNow = activeAnomalies.containsKey(sp.id);
                results.add(new ListedCrystal(
                        sp.id,
                        CrystalType.UMBRITE,
                        "Anomaly Spot",
                        activeNow ? "&#55FF55Active" : "&#94A3B8Idle Spot",
                        true,
                        sl
                ));
            }
        }
        return results;
    }

    private String resolveMountTag(ArmorStand as) {
        if (isTemporaryAnomalyEntity(as.getUniqueId())) return "Anomaly";
        String pdcMount = as.getPersistentDataContainer().get(CRYSTAL_MOUNT_KEY, PersistentDataType.STRING);
        if (pdcMount != null && !pdcMount.isBlank()) {
            return switch (pdcMount.toUpperCase(Locale.ROOT)) {
                case "ROOF" -> "Roof";
                case "WALL" -> "Wall";
                case "ANOMALY" -> "Anomaly";
                default -> "Floor";
            };
        }
        String rawId = resolveRawCrystalModelId(as);
        if (rawId != null) {
            String low = rawId.toLowerCase(Locale.ROOT);
            if (low.endsWith("_roof")) return "Roof";
            if (low.endsWith("_wall")) return "Wall";
        }
        double hx = Math.abs(as.getHeadPose().getX());
        if (hx > 2.1) return "Roof";
        if (hx > 1.0) return "Wall";
        return "Floor";
    }

    public @Nullable Location resolveCrystalTeleportLocation(String target) {
        if (target == null || target.isBlank()) return null;
        String t = target.trim();
        if (t.startsWith("node:")) {
            SavedCrystalNode node = savedNodes.get(t.substring(5));
            return node != null ? node.toCenterLocation() : null;
        }
        try {
            UUID uid = UUID.fromString(t);
            Entity ent = Bukkit.getEntity(uid);
            if (ent != null && ent.isValid()) {
                return ent.getLocation().clone().add(0, 1.25, 0);
            }
        } catch (IllegalArgumentException ignored) {}
        AnomalySpot sp = anomalySpots.get(t.toLowerCase(Locale.ROOT));
        return sp != null ? sp.toLocation() : null;
    }

    public boolean deleteCrystalByTarget(String target) {
        if (target == null || target.isBlank()) return false;
        String t = target.trim();
        if (t.startsWith("node:")) {
            String bKey = t.substring(5);
            SavedCrystalNode removed = savedNodes.remove(bKey);
            UUID ownerUuid = activeBlockOwners.remove(bKey);
            if (ownerUuid != null) {
                crystalStates.remove(ownerUuid);
                Entity ent = Bukkit.getEntity(ownerUuid);
                if (ent instanceof ArmorStand as) removeCrystalArmorStandForce(as);
            }
            if (removed != null) {
                Block b = removed.toBlock();
                if (b != null && b.getChunk().isLoaded() && b.getType() == Material.BARRIER) {
                    b.setType(Material.AIR, false);
                }
                save();
                return true;
            }
            return false;
        }
        try {
            UUID uid = UUID.fromString(t);
            Entity ent = Bukkit.getEntity(uid);
            if (ent instanceof ArmorStand as) {
                crystalStates.remove(uid);
                removeAnomalyEntityByUuid(uid);
                Block owned = resolveCrystalOwnerBlock(as);
                String bKey = toBlockKey(owned);
                if (bKey != null) {
                    activeBlockOwners.remove(bKey);
                    savedNodes.remove(bKey);
                }
                if (owned.getType() == Material.BARRIER) owned.setType(Material.AIR, false);
                if (identifyCrystalType(as) == CrystalType.MUSHROOM) {
                    clearNearbyBarriers(as.getLocation(), 2);
                    clearNearbyBarriers(as.getEyeLocation(), 2);
                }
                removeCrystalArmorStandForce(as);
                save();
                return true;
            }
            return false;
        } catch (IllegalArgumentException ignored) {
            return removeAnomalySpot(t);
        }
    }

    private void removeCrystalArmorStandForce(ArmorStand as) {
        AbyssalModelBridge.detachCrystalModel(as);
        initIaReflection();
        if (iaAvailable && iaByAlreadySpawned != null && iaFurnitureRemove != null) {
            try {
                Object cf = iaByAlreadySpawned.invoke(null, as);
                if (cf != null) {
                    iaFurnitureRemove.invoke(cf, false);
                }
            } catch (Throwable ignored) {}
        }
        if (as.isValid()) {
            as.remove();
        }
    }

    /**
     * Purges every crystal ArmorStand (including orphaned/legacy crystal stands), active Purple Anomaly,
     * transient crystal display, saved crystal node, and crystal-associated BARRIER blocks inside {@code abyssal}.
     * Always creates a safety backup snapshot in {@code backups/crystals/} prior to clearing.
     *
     * @return [removedArmorStands, removedDisplays, clearedBarriers]
     */
    public int[] purgeAllCrystals() {
        if (!savedNodes.isEmpty() || !anomalySpots.isEmpty()) {
            saveInternal(true, "pre-purge");
        }

        int removedStands = 0;
        int removedDisplays = 0;
        int clearedBarriers = 0;

        for (SavedCrystalNode node : savedNodes.values()) {
            Block nb = node.toBlock();
            if (nb != null && nb.getChunk().isLoaded() && nb.getType() == Material.BARRIER) {
                nb.setType(Material.AIR, false);
                clearedBarriers++;
            }
        }
        savedNodes.clear();
        activeBlockOwners.clear();
        despawnAllLodDisplays();

        for (ActiveAnomalyInstance inst : new ArrayList<>(activeAnomalies.values())) {
            Entity ent = Bukkit.getEntity(inst.entityUuid);
            if (ent != null) {
                clearedBarriers += clearNearbyBarriers(ent.getLocation(), 2);
            }
            despawnAnomalyInstance(inst);
            removedStands++;
        }
        activeAnomalies.clear();

        for (ActiveCrystalState st : crystalStates.values()) {
            for (Location bLoc : st.clearedBarrierBlocks) {
                if (bLoc.getWorld() != null && bLoc.getBlock().getType() == Material.BARRIER) {
                    bLoc.getBlock().setType(Material.AIR, false);
                    clearedBarriers++;
                }
            }
        }
        crystalStates.clear();
        miningSessions.clear();

        for (AnomalySpot spot : anomalySpots.values()) {
            Location sl = spot.toLocation();
            if (sl != null && sl.getChunk().isLoaded()) {
                clearedBarriers += clearNearbyBarriers(sl, 2);
            }
        }

        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w != null) {
            for (Entity ent : new ArrayList<>(w.getEntities())) {
                if (ent instanceof org.bukkit.entity.BlockDisplay bd && bd.getScoreboardTags().contains("dce_abyssal_crystal_lod")) {
                    bd.remove();
                    removedDisplays++;
                } else if (ent instanceof ArmorStand as) {
                    if (config.isInAbyssalDimension(as.getLocation()) && isAnyCrystalOrOrphanStand(as)) {
                        clearedBarriers += clearNearbyBarriers(as.getLocation(), 2);
                        clearedBarriers += clearNearbyBarriers(as.getEyeLocation(), 2);
                        removeCrystalArmorStandForce(as);
                        removedStands++;
                    }
                } else if (ent instanceof ItemDisplay disp && config.isInAbyssalDimension(disp.getLocation())) {
                    ItemStack it = disp.getItemStack();
                    if (it != null && it.hasItemMeta() && it.getItemMeta().hasItemModel()) {
                        NamespacedKey m = it.getItemMeta().getItemModel();
                        if (m != null && CrystalType.fromFurnitureId(m.toString()) != null) {
                            disp.remove();
                            removedDisplays++;
                        }
                    }
                }
            }
        }
        save();
        return new int[]{removedStands, removedDisplays, clearedBarriers};
    }

    private boolean isAnyCrystalOrOrphanStand(ArmorStand as) {
        if (identifyCrystalType(as) != null) return true;
        var pdc = as.getPersistentDataContainer();
        if (pdc.has(ORIENTED_KEY, PersistentDataType.BYTE)
                || pdc.has(CRYSTAL_TYPE_KEY, PersistentDataType.STRING)
                || pdc.has(CRYSTAL_MODEL_KEY, PersistentDataType.STRING)) {
            return true;
        }

        var eq = as.getEquipment();
        if (eq != null) {
            ItemStack helmet = eq.getHelmet();
            if (helmet != null && !helmet.getType().isAir()) {
                if (helmet.hasItemMeta()) {
                    String metaStr = helmet.getItemMeta().toString().toLowerCase(Locale.ROOT);
                    if (metaStr.contains("crystal") || metaStr.contains("stalagmite")
                            || metaStr.contains("elitecreatures") || metaStr.contains("_ore")) {
                        return true;
                    }
                }
                return false;
            }
        }

        // Empty-handed, invisible, no-baseplate stand inside abyssal (orphaned crystal base after shatter/restart)
        if (!as.isVisible() && !as.hasBasePlate() && as.customName() == null && eq != null
                && eq.getChestplate().getType().isAir()
                && eq.getLeggings().getType().isAir()
                && eq.getBoots().getType().isAir()
                && eq.getItemInMainHand().getType().isAir()
                && eq.getItemInOffHand().getType().isAir()) {
            return mirrorService == null || mirrorService.findNearestMirror(as.getLocation(), 2.8) == null;
        }
        return false;
    }

    private static int clearNearbyBarriers(Location center, int radius) {
        if (center == null || center.getWorld() == null) return 0;
        int cleared = 0;
        Block b = center.getBlock();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    Block rel = b.getRelative(dx, dy, dz);
                    if (rel.getType() == Material.BARRIER) {
                        rel.setType(Material.AIR, false);
                        cleared++;
                    }
                }
            }
        }
        return cleared;
    }

    // =========================================================================
    // Wall & Ceiling Crystal Auto-Rotation
    // =========================================================================

    public static boolean isCrystalFurnitureItem(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("ItemsAdder")) {
                Class<?> csClass = Class.forName("dev.lone.itemsadder.api.CustomStack");
                Object cs = csClass.getMethod("byItemStack", ItemStack.class).invoke(null, stack);
                if (cs != null) {
                    Object id = csClass.getMethod("getNamespacedID").invoke(cs);
                    return id != null && CrystalType.fromFurnitureId(id.toString()) != null;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    /**
     * Automatically flips ceiling-placed crystals upside down (180 deg) and tilts wall-placed crystals
     * horizontally outward (90 deg) from the attached wall face, skipping already-oriented stands.
     */
    public void orientPlacedCrystal(Location searchCenter, Block placedBlock, BlockFace face) {
        if (searchCenter.getWorld() == null || face == BlockFace.UP) return;

        ArmorStand target = null;
        double bestDistSq = Double.MAX_VALUE;
        for (Entity ent : searchCenter.getWorld().getNearbyEntities(searchCenter, 1.35, 1.85, 1.35)) {
            if (ent instanceof ArmorStand as
                    && !as.getPersistentDataContainer().has(ORIENTED_KEY, PersistentDataType.BYTE)
                    && identifyCrystalType(as) != null) {
                double dSq = as.getLocation().distanceSquared(searchCenter);
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    target = as;
                }
            }
        }
        if (target == null) return;

        target.getPersistentDataContainer().set(ORIENTED_KEY, PersistentDataType.BYTE, (byte) 1);
        Location loc = target.getLocation().clone();
        if (face == BlockFace.DOWN) {
            // display.head translation -30.4 puts base at -1.1875 below pivot (+1.4375); flip 180 deg seats base flush at ceiling (placedY + 1.0)
            target.setHeadPose(new EulerAngle(Math.PI, 0.0, 0.0));
            loc.setY(placedBlock.getY() - 1.62);
            target.teleport(loc);
            return;
        }

        float outYaw = switch (face) {
            case SOUTH -> 0.0f;
            case WEST -> 90.0f;
            case NORTH -> 180.0f;
            case EAST -> -90.0f;
            default -> loc.getYaw();
        };
        // +90 deg HeadPose tilts base backward (-outDir) by ~1.18m; placing stand +0.65 outward seats base flush on wall
        double nudgeX = face.getModX() * 0.65;
        double nudgeZ = face.getModZ() * 0.65;
        loc.setX(placedBlock.getX() + 0.5 + nudgeX);
        loc.setY(placedBlock.getY() - 0.94);
        loc.setZ(placedBlock.getZ() + 0.5 + nudgeZ);
        loc.setYaw(outYaw);
        loc.setPitch(0.0f);
        target.teleport(loc);
        target.setHeadPose(new EulerAngle(Math.PI / 2.0, 0.0, 0.0));
    }

    // =========================================================================
    // Hold-Left-Click Continuous Mining & Toughness Scaling
    // =========================================================================

    public boolean handleCrystalHit(Player player, @Nullable Entity directEntity, @Nullable Block hitBlock) {
        if (player == null || !config.isInAbyssalDimension(player)) return false;

        ArmorStand targetStand = resolveTargetCrystal(directEntity, hitBlock);
        if (targetStand == null || !isCrystalIntact(targetStand)) return false;
        CrystalType type = identifyCrystalType(targetStand);
        if (type == null) return false;

        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (!isValidMiningTool(mainHand)) {
            miningSessions.remove(player.getUniqueId());
            advanceMiningProgress(player, targetStand, type, new MiningSession(), 1.0);
            return true;
        }

        MiningSession session = miningSessions.computeIfAbsent(player.getUniqueId(), k -> new MiningSession());
        session.standUuid = targetStand.getUniqueId();
        session.blockKey = hitBlock != null ? toBlockKey(hitBlock) : toBlockKey(resolveCrystalOwnerBlock(targetStand));
        session.holdingDig = true;
        session.lastSwingMs = System.currentTimeMillis();

        // Single initial click gives a responsive immediate bump while active hold keeps it flowing
        advanceMiningProgress(player, targetStand, type, session, 1.10);
        return true;
    }

    public void handleArmSwing(Player player) {
        if (player == null || !config.isInAbyssalDimension(player)) return;
        if (!isValidMiningTool(player.getInventory().getItemInMainHand())) {
            miningSessions.remove(player.getUniqueId());
            return;
        }
        ArmorStand aimed = findAimedCrystal(player);
        if (aimed == null) {
            return;
        }

        MiningSession session = miningSessions.computeIfAbsent(player.getUniqueId(), k -> new MiningSession());
        session.standUuid = aimed.getUniqueId();
        session.blockKey = toBlockKey(resolveCrystalOwnerBlock(aimed));
        session.lastSwingMs = System.currentTimeMillis();
    }

    private void tickContinuousMiningAndMagnets() {
        fastTickStep++;
        long now = System.currentTimeMillis();

        // 1. Continuous hold-to-mine loop: requires active swings/hold, valid tool, and live crosshair aim
        Iterator<Map.Entry<UUID, MiningSession>> it = miningSessions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, MiningSession> entry = it.next();
            Player player = Bukkit.getPlayer(entry.getKey());
            MiningSession session = entry.getValue();

            if (player == null || !player.isOnline() || !config.isInAbyssalDimension(player)) {
                if (player != null && player.isOnline()) syncDrillVisualState(player, false);
                it.remove();
                continue;
            }
            if (!isValidMiningTool(player.getInventory().getItemInMainHand())) {
                session.holdingDig = false;
                syncDrillVisualState(player, false);
                it.remove();
                continue;
            }
            long maxIdleMs = session.holdingDig ? 650L : 360L;
            if ((now - session.lastSwingMs) > maxIdleMs) {
                session.holdingDig = false;
                syncDrillVisualState(player, false);
                it.remove();
                continue;
            }

            ArmorStand aimed = findAimedCrystal(player);
            if (aimed == null || !aimed.isValid() || aimed.getWorld() != player.getWorld()
                    || !isCrystalIntact(aimed)
                    || aimed.getLocation().distanceSquared(player.getLocation()) > 6.5 * 6.5) {
                // Pause drill spin when crosshair moves off target
                syncDrillVisualState(player, false);
                continue;
            }
            session.standUuid = aimed.getUniqueId();
            session.blockKey = toBlockKey(resolveCrystalOwnerBlock(aimed));

            CrystalType type = identifyCrystalType(aimed);
            if (type == null) {
                syncDrillVisualState(player, false);
                continue;
            }
            syncDrillVisualState(player, true);
            advanceMiningProgress(player, aimed, type, session, 1.0);
        }

        // 2. Decay untouched crystal progress gently after 5s of idle
        for (ActiveCrystalState st : crystalStates.values()) {
            if (st.stage < 3 && st.progress > 0.0 && (now - st.lastProgressAtMs) > 5000L) {
                st.progress = Math.max(0.0, st.progress - 0.02);
                if (st.progress < 0.33) st.stage = 0;
                else if (st.progress < 0.66) st.stage = 1;
            }
        }

        // 3. Crystal Vacuum Magnet pull, BossBar expiry sweep & Wand face preview
        tickMagnetVacuum();
        tickCrystalBossBarTimeouts(now);
        if (fastTickStep % 2 == 0) {
            tickCrystalWandPreview();
        }
    }

    private void advanceMiningProgress(Player player, ArmorStand targetStand, CrystalType type,
                                       MiningSession session, double impulseScale) {
        long now = System.currentTimeMillis();
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (!isValidMiningTool(mainHand)) {
            if (now - session.lastWarnMs > 1800L) {
                session.lastWarnMs = now;
                DCMessage.sendInfo(player, "Equip a &#FFFFFFPickaxe &#BAE6FDor &#FFFFFFDrill &#BAE6FDto mine Abyssal crystals.");
            }
            return;
        }

        int drillTier = getDrillTier(mainHand);
        if ((type == CrystalType.ZIRCON || type == CrystalType.CERULITE) && drillTier < 1) {
            if (now - session.lastWarnMs > 1800L) {
                session.lastWarnMs = now;
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.45f, 1.85f);
                DCMessage.sendWarning(player, "Cavern Roof crystal veins (Zircon & Cerulite) require at least an &#8A00FFAbyssal Resonance Drill I&#FDE047!");
            }
            return;
        }
        if (type == CrystalType.UMBRITE && drillTier < 1) {
            if (now - session.lastWarnMs > 1800L) {
                session.lastWarnMs = now;
                player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.5f, 0.55f);
                DCMessage.sendWarning(player, "Town Umbrite Anomalies require at least an &#8A00FFAbyssal Resonance Drill&#FDE047!");
            }
            return;
        }

        ActiveCrystalState state = crystalStates.computeIfAbsent(
                targetStand.getUniqueId(),
                uid -> new ActiveCrystalState(uid, type, isTemporaryAnomalyEntity(uid))
        );
        if (state.stage >= 3) return;

        int suitTier = armorService.evaluateSuit(player).minTier();
        double armorSpeedMult = switch (suitTier) {
            case 3 -> 1.25;
            case 2 -> 1.05;
            case 1 -> 0.85;
            default -> 0.65;
        };
        double drillSpeedMult = switch (drillTier) {
            case 3 -> 1.12;
            case 2 -> 0.92;
            case 1 -> 0.76;
            default -> 0.55;
        };
        double tempo = readStat(player, ItemStat.TEMPO);
        double step = (0.048 * drillSpeedMult * armorSpeedMult * (1.0 + Math.max(0.0, tempo) / 120.0) * impulseScale) / type.toughness;

        state.progress = Math.min(1.0, state.progress + step);
        state.lastProgressAtMs = now;

        int targetStage = state.progress >= 1.0 ? 3 : (state.progress >= 0.66 ? 2 : (state.progress >= 0.33 ? 1 : 0));

        Location fxLoc = targetStand.getLocation().clone().add(0, 0.75, 0);
        audioEngine.playDrillTick(player, fxLoc, drillTier, state.progress, fastTickStep);

        // Drive built-in W6 ModelEngine hit animation smoothly (0.1667s wobble/squash)
        if (!type.legacyFurniture && (now - state.lastHitAnimMs) >= 160L) {
            state.lastHitAnimMs = now;
            AbyssalModelBridge.playCrystalAnimation(targetStand, resolveRawCrystalModelId(targetStand), "hit", true);
        }

        while (state.stage < targetStage) {
            state.stage++;
            audioEngine.playCrystalCrack(player, fxLoc, state.stage, drillTier >= 1);

            int baseDrops = (state.stage >= 3) ? 2 : 1;
            int extraRoll = rollExtraArmorDrops(suitTier);
            Location dropLoc = resolveOpenAirDropLocation(targetStand, player);
            Vector dropVel = resolveOpenAirDropVelocity(targetStand, dropLoc, player);
            IngredientPurity.Grade highestGrade = dropPurityShards(player, dropLoc, dropVel, type, baseDrops + extraRoll, drillTier, suitTier);

            if (highestGrade.ordinal() >= IngredientPurity.Grade.PURE.ordinal() && isAirborne(player)) {
                applyLuckyKnockback(player, fxLoc, highestGrade);
            }

            if (state.stage < 3) {
                syncDrillVisualState(player, true);
                spawnCrackFx(targetStand, type, state.stage);
            } else {
                syncDrillVisualState(player, false);
                shatterCrystal(targetStand, state);
                if (DCCosmetics.getInstance() != null && DCCosmetics.getInstance().getStoryDialogueRouter() != null) {
                    DCCosmetics.getInstance().getStoryDialogueRouter().recordObjectiveProgress(
                            player, dc.dcessentials.modules.npc.model.StageActionType.ABYSSAL_MINE_CRYSTAL, type.name(), 1);
                }
                showCrystalBossBar(player, type, 1.0,
                        type.hex + "&l✦ " + type.label + " Crystal &8• &#FACC15Shattered! &#94A3B8("
                                + (state.temporaryAnomaly ? "Anomaly Dissipated" : config.getCrystalRegenSeconds() + "s Regen") + ")",
                        BossBar.Color.YELLOW, 1500L);
                return;
            }
        }

        int pct = (int) Math.round(state.progress * 100.0);
        String suitBadge = switch (suitTier) {
            case 3 -> "&#FF5555Apex 1.25x";
            case 2 -> "&#FFD700Vanguard 1.05x";
            case 1 -> "&#8A00FFRecon 0.85x";
            default -> "&7Bypass 0.65x";
        };
        showCrystalBossBar(player, type, state.progress,
                type.hex + "&l" + type.label + " Crystal &8• &f" + pct + "% &8| &#BAE6FDStage " + (state.stage + 1) + "/3 &8| " + suitBadge,
                bossBarColorFor(type), 1600L);
    }

    private static BossBar.Color bossBarColorFor(CrystalType type) {
        return switch (type) {
            case CARMINE -> BossBar.Color.RED;
            case VIRIDIAN -> BossBar.Color.GREEN;
            case MUSHROOM, CERULITE -> BossBar.Color.BLUE;
            case ZIRCON -> BossBar.Color.WHITE;
            case UMBRITE -> BossBar.Color.PURPLE;
        };
    }

    private void showCrystalBossBar(Player player, CrystalType type, double progress,
                                    String rawTitle, BossBar.Color color, long ttlMs) {
        UUID uid = player.getUniqueId();
        float clamped = (float) Math.max(0.0, Math.min(1.0, progress));
        long hideAt = System.currentTimeMillis() + ttlMs;

        CrystalHudBar hud = crystalBossBars.get(uid);
        if (hud == null) {
            BossBar bar = BossBar.bossBar(ColorUtil.toComponent(rawTitle), clamped, color, BossBar.Overlay.NOTCHED_10);
            hud = new CrystalHudBar(bar, hideAt);
            crystalBossBars.put(uid, hud);
            player.showBossBar(bar);
        } else {
            hud.bar.name(ColorUtil.toComponent(rawTitle));
            hud.bar.progress(clamped);
            hud.bar.color(color);
            hud.hideAtMs = hideAt;
        }
    }

    private void hideCrystalBossBar(UUID uid) {
        CrystalHudBar removed = crystalBossBars.remove(uid);
        if (removed == null) return;
        Player p = Bukkit.getPlayer(uid);
        if (p != null && p.isOnline()) {
            p.hideBossBar(removed.bar);
        }
    }

    private void clearAllCrystalBossBars() {
        for (UUID uid : new ArrayList<>(crystalBossBars.keySet())) {
            hideCrystalBossBar(uid);
        }
    }

    private void tickCrystalBossBarTimeouts(long now) {
        if (crystalBossBars.isEmpty()) return;
        for (UUID uid : new ArrayList<>(crystalBossBars.keySet())) {
            CrystalHudBar hud = crystalBossBars.get(uid);
            if (hud == null) continue;
            Player p = Bukkit.getPlayer(uid);
            if (p == null || !p.isOnline() || !config.isInAbyssalDimension(p) || now >= hud.hideAtMs) {
                hideCrystalBossBar(uid);
            }
        }
    }

    private static int rollExtraArmorDrops(int suitTier) {
        if (suitTier == 3) {
            return ThreadLocalRandom.current().nextDouble() < 0.45 ? 1 : 0;
        }
        if (suitTier == 2) {
            return ThreadLocalRandom.current().nextDouble() < 0.18 ? 1 : 0;
        }
        return 0;
    }

    private @Nullable ArmorStand findAimedCrystal(Player player) {
        Location eye = player.getEyeLocation();
        RayTraceResult rt = player.getWorld().rayTraceBlocks(eye, eye.getDirection(), 5.8, FluidCollisionMode.NEVER, true);
        if (rt != null && rt.getHitBlock() != null && rt.getHitBlock().getType() == Material.BARRIER) {
            ArmorStand exact = resolveTargetCrystal(null, rt.getHitBlock());
            if (exact != null && isCrystalIntact(exact)) return exact;
        }
        double maxDist = (rt != null && rt.getHitPosition() != null)
                ? Math.min(5.8, rt.getHitPosition().distance(eye.toVector()) + 0.35) : 5.8;
        RayTraceResult entRt = player.getWorld().rayTraceEntities(eye, eye.getDirection(), maxDist, 0.75,
                e -> {
                    if (!(e instanceof ArmorStand as)) return false;
                    CrystalType ct = identifyCrystalType(as);
                    return ct != null && ct.legacyFurniture && isCrystalIntact(as);
                });
        return (entRt != null && entRt.getHitEntity() instanceof ArmorStand as) ? as : null;
    }

    private boolean isCrystalIntact(ArmorStand stand) {
        ActiveCrystalState st = crystalStates.get(stand.getUniqueId());
        return st == null || st.stage < 3;
    }

    private @Nullable ArmorStand resolveTargetCrystal(@Nullable Entity directEntity, @Nullable Block hitBlock) {
        if (directEntity instanceof ArmorStand as && identifyCrystalType(as) != null && isCrystalIntact(as)) {
            return as;
        }
        if (hitBlock != null && (hitBlock.getType() == Material.BARRIER || hitBlock.getType().isAir())) {
            String bKey = toBlockKey(hitBlock);
            if (bKey != null) {
                UUID exactUuid = activeBlockOwners.get(bKey);
                if (exactUuid != null) {
                    Entity ent = Bukkit.getEntity(exactUuid);
                    if (ent instanceof ArmorStand as && as.isValid() && isCrystalIntact(as)) {
                        return as;
                    }
                }
            }

            Location center = hitBlock.getLocation().add(0.5, 0.5, 0.5);
            ArmorStand bestExact = null;
            ArmorStand bestNear = null;
            double bestDistSq = Double.MAX_VALUE;
            for (Entity near : center.getWorld().getNearbyEntities(center, 1.5, 1.85, 1.5)) {
                if (!(near instanceof ArmorStand as) || identifyCrystalType(as) == null || !isCrystalIntact(as)) {
                    continue;
                }
                String tagKey = as.getPersistentDataContainer().get(CRYSTAL_BLOCK_KEY, PersistentDataType.STRING);
                if (bKey != null && bKey.equals(tagKey)) {
                    bestExact = as;
                    break;
                }
                double dSq = as.getLocation().distanceSquared(center);
                if (dSq < bestDistSq && dSq <= 1.35 * 1.35) {
                    bestDistSq = dSq;
                    bestNear = as;
                }
            }
            return bestExact != null ? bestExact : bestNear;
        }
        return null;
    }

    // =========================================================================
    // Abyssal Crystal Magnet Vacuum Pull
    // =========================================================================

    private void tickMagnetVacuum() {
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return;
        long now = System.currentTimeMillis();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!config.isInAbyssalDimension(player)) continue;
            if (!hasMagnetAccessory(player, reg)) continue;

            Location targetCenter = player.getLocation().clone().add(0, 0.95, 0);
            for (Entity ent : player.getNearbyEntities(12.0, 12.0, 12.0)) {
                if (!(ent instanceof Item drop) || !drop.isValid()) continue;
                ItemStack stack = drop.getItemStack();
                if (!isCrystalShardOrExport(stack, reg)) continue;

                // Enforce 3-minute exclusive drop ownership: never let another player's magnet pull locked drops
                if (!DropOwnershipService.canAccess(player, drop, now)) continue;

                // If player's inventory is full, leave drop safely protected on ground rather than scattering it
                if (!DropOwnershipService.hasSpaceFor(player.getInventory(), stack)) continue;

                drop.setPickupDelay(0);
                double distSq = drop.getLocation().distanceSquared(targetCenter);
                if (distSq <= 1.65 * 1.65) {
                    Map<Integer, ItemStack> rem = player.getInventory().addItem(stack.clone());
                    if (rem.isEmpty()) {
                        drop.remove();
                        player.playSound(targetCenter, Sound.ENTITY_ITEM_PICKUP, 0.35f, 1.55f);
                    } else {
                        int left = rem.values().stream().mapToInt(ItemStack::getAmount).sum();
                        if (left < stack.getAmount()) {
                            ItemStack updated = stack.clone();
                            updated.setAmount(left);
                            drop.setItemStack(updated);
                            player.playSound(targetCenter, Sound.ENTITY_ITEM_PICKUP, 0.3f, 1.5f);
                        }
                    }
                    continue;
                }

                Vector pull = targetCenter.toVector().subtract(drop.getLocation().toVector());
                if (pull.lengthSquared() > 0.01) {
                    drop.setVelocity(pull.normalize().multiply(0.56));
                }
            }
        }
    }

    private boolean hasMagnetAccessory(Player player, ItemRegistry reg) {
        for (ItemStack it : player.getInventory().getContents()) {
            if (it != null && !it.getType().isAir() && MAGNET_ITEM_ID.equalsIgnoreCase(reg.getItemId(it))) {
                return true;
            }
        }
        var profMgr = plugin.getProfileManager();
        if (profMgr != null) {
            PlayerProfile profile = profMgr.getProfile(player);
            if (profile != null) {
                for (String slot : new String[]{"amulet", "cloak", "gloves"}) {
                    ItemStack acc = profile.getEquipment(slot);
                    if (acc != null && !acc.getType().isAir() && MAGNET_ITEM_ID.equalsIgnoreCase(reg.getItemId(acc))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isCrystalShardOrExport(ItemStack stack, ItemRegistry reg) {
        if (stack.hasItemMeta() && stack.getItemMeta().getPersistentDataContainer().has(SHARD_TYPE_KEY, PersistentDataType.STRING)) {
            return true;
        }
        String id = reg.getItemId(stack);
        if (id == null) return false;
        String low = id.toLowerCase(Locale.ROOT);
        return (low.startsWith("abyssal_") && low.endsWith("_shard"))
                || low.equals("abyssal_alloy")
                || low.equals("core_tesseract")
                || low.equals("mnemic_core")
                || low.equals("abyssal_sump_stone");
    }

    // =========================================================================
    // ProtocolLib BLOCK_DIG Continuous Hold Detection
    // =========================================================================

    private void registerDigPacketListener() {
        if (!Bukkit.getPluginManager().isPluginEnabled("ProtocolLib")) return;
        try {
            PacketListener listener = new PacketAdapter(plugin, ListenerPriority.NORMAL, PacketType.Play.Client.BLOCK_DIG) {
                @Override
                public void onPacketReceiving(PacketEvent event) {
                    Player player = event.getPlayer();
                    if (player == null || !config.isInAbyssalDimension(player)) return;
                    EnumWrappers.PlayerDigType digType = event.getPacket().getPlayerDigTypes().read(0);
                    BlockPosition pos = event.getPacket().getBlockPositionModifier().read(0);

                    if (digType == EnumWrappers.PlayerDigType.START_DESTROY_BLOCK) {
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (!player.isOnline() || !isValidMiningTool(player.getInventory().getItemInMainHand())) {
                                miningSessions.remove(player.getUniqueId());
                                return;
                            }
                            Block block = player.getWorld().getBlockAt(pos.getX(), pos.getY(), pos.getZ());
                            ArmorStand crystal = resolveTargetCrystal(null, block);
                            if (crystal != null && isCrystalIntact(crystal)) {
                                MiningSession s = miningSessions.computeIfAbsent(player.getUniqueId(), k -> new MiningSession());
                                s.standUuid = crystal.getUniqueId();
                                s.blockKey = toBlockKey(block);
                                s.holdingDig = true;
                                s.lastSwingMs = System.currentTimeMillis();
                            }
                        });
                    } else if (digType == EnumWrappers.PlayerDigType.ABORT_DESTROY_BLOCK
                            || digType == EnumWrappers.PlayerDigType.STOP_DESTROY_BLOCK) {
                        String posKey = toBlockKey(player.getWorld().getName(), pos.getX(), pos.getY(), pos.getZ());
                        MiningSession s = miningSessions.get(player.getUniqueId());
                        if (s != null && (s.blockKey == null || s.blockKey.equals(posKey))) {
                            s.holdingDig = false;
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                if (player.isOnline()) syncDrillVisualState(player, false);
                            });
                            if (digType == EnumWrappers.PlayerDigType.STOP_DESTROY_BLOCK) {
                                miningSessions.remove(player.getUniqueId());
                            }
                        }
                    }
                }
            };
            ProtocolLibrary.getProtocolManager().addPacketListener(listener);
            this.digPacketListener = listener;
        } catch (Throwable t) {
            plugin.getLogger().warning("[Abyssal] ProtocolLib dig hook unavailable: " + t.getMessage());
        }
    }

    private void unregisterDigPacketListener() {
        if (digPacketListener != null) {
            try {
                ProtocolLibrary.getProtocolManager().removePacketListener(digPacketListener);
            } catch (Throwable ignored) {}
            digPacketListener = null;
        }
    }

    // =========================================================================
    // Crack / Shatter VFX, Regen & Drops
    // =========================================================================

    private void spawnCrackFx(ArmorStand stand, CrystalType type, int stage) {
        Location fx = stand.getLocation().clone().add(0, 0.85, 0);
        Particle.DustOptions opt = new Particle.DustOptions(type.particleColor, stage == 1 ? 1.15f : 1.55f);
        fx.getWorld().spawnParticle(Particle.DUST, fx, 10 + stage * 6, 0.35, 0.45, 0.35, 0.0, opt);
        fx.getWorld().spawnParticle(Particle.END_ROD, fx, 4 * stage, 0.25, 0.35, 0.25, 0.04);

        if (!type.legacyFurniture) {
            AbyssalModelBridge.playCrystalAnimation(stand, resolveRawCrystalModelId(stand), "hit", true);
            return;
        }
        EulerAngle basePose = stand.getHeadPose();
        double amp = stage == 1 ? 0.08 : 0.14;
        stand.setHeadPose(basePose.add(amp, 0, -amp));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (stand.isValid()) {
                stand.setHeadPose(basePose);
            }
        }, 4L);
    }

    private void shatterCrystal(ArmorStand stand, ActiveCrystalState state) {
        Location loc = stand.getLocation().clone();
        Particle.DustOptions opt = new Particle.DustOptions(state.type.particleColor, 1.85f);
        loc.getWorld().spawnParticle(Particle.DUST, loc.clone().add(0, 0.9, 0), 28, 0.55, 0.65, 0.55, 0.0, opt);
        loc.getWorld().spawnParticle(Particle.END_ROD, loc.clone().add(0, 0.9, 0), 16, 0.4, 0.5, 0.4, 0.08);

        if (state.temporaryAnomaly) {
            clearNearbyBarriers(loc, 2);
            clearNearbyBarriers(stand.getEyeLocation(), 2);
            removeAnomalyEntityByUuid(state.entityUuid);
            crystalStates.remove(state.entityUuid);
            if (stand.isValid()) {
                AbyssalModelBridge.detachCrystalModel(stand);
                stand.remove();
            }
            return;
        }

        ItemStack helmet = stand.getEquipment() != null ? stand.getEquipment().getHelmet() : null;
        state.savedHelmet = helmet != null && !helmet.getType().isAir() ? helmet.clone() : null;
        state.savedHeadPose = stand.getHeadPose();
        state.respawnAtMs = System.currentTimeMillis() + (config.getCrystalRegenSeconds() * 1000L);

        if (stand.getEquipment() != null) {
            stand.getEquipment().setHelmet(new ItemStack(Material.AIR));
        }
        if (!state.type.legacyFurniture) {
            AbyssalModelBridge.detachCrystalModel(stand);
            removeLodDisplayForBlockKey(stand.getPersistentDataContainer().get(CRYSTAL_BLOCK_KEY, PersistentDataType.STRING));
        }

        state.clearedBarrierBlocks.clear();
        if (!state.type.legacyFurniture) {
            Block ownedBlock = resolveCrystalOwnerBlock(stand);
            if (ownedBlock.getType() == Material.BARRIER) {
                state.clearedBarrierBlocks.add(ownedBlock.getLocation());
                ownedBlock.setType(Material.AIR, false);
            }
        } else {
            for (Location anchor : List.of(loc, stand.getEyeLocation())) {
                Block centerBlock = anchor.getBlock();
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 2; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            Block rel = centerBlock.getRelative(dx, dy, dz);
                            if (rel.getType() == Material.BARRIER
                                    && rel.getLocation().add(0.5, 0.5, 0.5).distanceSquared(anchor) <= 1.85 * 1.85) {
                                state.clearedBarrierBlocks.add(rel.getLocation());
                                rel.setType(Material.AIR, false);
                            }
                        }
                    }
                }
            }
        }

        if (state.type.legacyFurniture && state.savedHelmet != null) {
            spawnScaleBurstAnimation(loc, stand.getLocation().getYaw(), state.savedHeadPose, state.savedHelmet, true);
        }
    }

    private void spawnScaleBurstAnimation(Location standLoc, float yaw, @Nullable EulerAngle headPose,
                                          ItemStack modelItem, boolean shattering) {
        Location spawnAt = standLoc.clone().add(0, 1.4375, 0);
        spawnAt.setYaw(0.0f);
        spawnAt.setPitch(0.0f);
        if (spawnAt.getWorld() == null) return;

        ItemDisplay display = spawnAt.getWorld().spawn(spawnAt, ItemDisplay.class, entity -> {
            entity.setItemStack(modelItem.clone());
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.HEAD);
            entity.setBrightness(new Display.Brightness(15, 15));
            entity.setInterpolationDuration(4);
            entity.setInterpolationDelay(0);
            Quaternionf rot = new Quaternionf().rotateY((float) Math.toRadians(-yaw));
            if (headPose != null) {
                rot.rotateY((float) -headPose.getY())
                   .rotateX((float) -headPose.getX())
                   .rotateZ((float) headPose.getZ());
            }
            float startScale = shattering ? 0.625f : 0.08f;
            entity.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    rot,
                    new Vector3f(startScale, startScale, startScale),
                    new Quaternionf()
            ));
        });

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!display.isValid()) return;
            Transformation cur = display.getTransformation();
            float peakScale = shattering ? 0.92f : 0.72f;
            display.setInterpolationDuration(3);
            display.setInterpolationDelay(0);
            display.setTransformation(new Transformation(cur.getTranslation(), cur.getLeftRotation(),
                    new Vector3f(peakScale, peakScale, peakScale), cur.getRightRotation()));
        }, 1L);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!display.isValid()) return;
            Transformation cur = display.getTransformation();
            float endScale = shattering ? 0.02f : 0.625f;
            display.setInterpolationDuration(5);
            display.setInterpolationDelay(0);
            display.setTransformation(new Transformation(cur.getTranslation(), cur.getLeftRotation(),
                    new Vector3f(endScale, endScale, endScale), cur.getRightRotation()));
        }, 4L);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (display.isValid()) display.remove();
        }, 11L);
    }

    private void tickCrystalsAndAnomalies() {
        long now = System.currentTimeMillis();

        Iterator<Map.Entry<UUID, ActiveCrystalState>> it = crystalStates.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ActiveCrystalState> entry = it.next();
            ActiveCrystalState st = entry.getValue();
            if (st.stage >= 3 && now >= st.respawnAtMs) {
                restoreCrystalState(st, true);
                it.remove();
            }
        }

        Iterator<Map.Entry<String, ActiveAnomalyInstance>> ait = activeAnomalies.entrySet().iterator();
        while (ait.hasNext()) {
            Map.Entry<String, ActiveAnomalyInstance> entry = ait.next();
            if (now >= entry.getValue().expiresAtMs) {
                despawnAnomalyInstance(entry.getValue());
                ait.remove();
            }
        }

        if (!anomalySpots.isEmpty()
                && activeAnomalies.size() < config.getAnomalyMaxActive()
                && now >= nextAnomalySpawnAtMs) {
            nextAnomalySpawnAtMs = now + (config.getAnomalyIntervalSeconds() * 1000L);
            World abyssWorld = Bukkit.getWorld(config.getAbyssalWorldName());
            if (abyssWorld != null && abyssWorld.getPlayers().stream().anyMatch(config::isInAbyssalDimension)) {
                spawnAnomalyWave(now);
            }
        }

        if (!activeAnomalies.isEmpty()) {
            pulseMnemicWispGuides();
        }

        syncCrystalLodVisibility();

        periodicSaveTick++;
        if (periodicSaveTick >= 180) {
            periodicSaveTick = 0;
            if (dirty) {
                save();
            }
        }
    }

    private void pulseMnemicWispGuides() {
        var petMgr = plugin.getPetManager();
        if (petMgr == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!config.isInAbyssalDimension(p)) continue;
            if (!"mnemic_wisp".equalsIgnoreCase(petMgr.getData(p.getUniqueId()).getActivePetId())) continue;
            Location best = null;
            double bestDistSq = 48.0 * 48.0;
            for (ActiveAnomalyInstance inst : activeAnomalies.values()) {
                Entity ent = Bukkit.getEntity(inst.entityUuid);
                if (ent == null || !ent.isValid() || ent.getWorld() != p.getWorld()) continue;
                double dSq = ent.getLocation().distanceSquared(p.getLocation());
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    best = ent.getLocation().add(0, 1.0, 0);
                }
            }
            if (best != null) {
                Vector dir = best.toVector().subtract(p.getEyeLocation().toVector());
                if (dir.lengthSquared() > 4.0) {
                    dir.normalize();
                    for (int s = 1; s <= 4; s++) {
                        Location mote = p.getEyeLocation().clone().add(dir.clone().multiply(s * 1.4));
                        p.spawnParticle(Particle.END_ROD, mote, 1, 0.08, 0.08, 0.08, 0.004);
                    }
                    p.spawnParticle(Particle.DUST, best, 4, 0.35, 0.45, 0.35, 0.0,
                            new Particle.DustOptions(CrystalType.UMBRITE.particleColor, 1.5f));
                }
            }
        }
    }

    /**
     * Spawns a rare wave of up to {@code config.getAnomalyMaxActive()} (default 3) random Town Umbrite Anomalies
     * and announces the surge once in chat to explorers inside {@code abyssal}.
     */
    public int spawnAnomalyWave(long now) {
        purgeLegacyUmbriteAndMigrate();
        List<AnomalySpot> candidates = new ArrayList<>();
        for (AnomalySpot spot : anomalySpots.values()) {
            if (activeAnomalies.containsKey(spot.id)) continue;
            Location loc = spot.toLocation();
            if (loc != null && loc.getChunk().isLoaded()) {
                candidates.add(spot);
            }
        }
        if (candidates.isEmpty()) return 0;

        Collections.shuffle(candidates);
        int cap = Math.max(1, config.getAnomalyMaxActive());
        int needed = Math.max(0, cap - activeAnomalies.size());
        int spawned = 0;
        World announceWorld = null;

        for (AnomalySpot chosen : candidates) {
            if (spawned >= needed) break;
            Location loc = chosen.toLocation();
            if (loc == null) continue;

            BlockFace face = mountTagToFace(chosen.mountTag, chosen.yaw);
            float useYaw = chosen.yaw != 0.0f ? chosen.yaw : (float) ThreadLocalRandom.current().nextDouble(-180.0, 180.0);
            ArmorStand anomalyStand = placeW6CrystalNodeInternal(CrystalType.UMBRITE, loc.getBlock(), face,
                    useYaw, true, false);
            if (anomalyStand == null) continue;
            anomalyStand.getPersistentDataContainer().set(CRYSTAL_MOUNT_KEY, PersistentDataType.STRING, "ANOMALY");

            activeAnomalies.put(chosen.id, new ActiveAnomalyInstance(
                    chosen.id,
                    anomalyStand.getUniqueId(),
                    null,
                    now + (config.getAnomalyLifetimeSeconds() * 1000L)
            ));
            loc.getWorld().spawnParticle(Particle.END_ROD, loc.clone().add(0, 1.0, 0), 22, 0.5, 0.8, 0.5, 0.04);
            announceWorld = loc.getWorld();
            spawned++;
        }

        if (spawned > 0 && announceWorld != null) {
            for (Player p : announceWorld.getPlayers()) {
                if (config.isInAbyssalDimension(p)) {
                    DCMessage.sendInfo(p, "&#C084FC✦ Rare Anomaly! &f" + spawned
                            + " &#C084FCUmbrite Crystal" + (spawned == 1 ? "" : "s")
                            + " &#BAE6FDrandomly spawned across Sunken Town!");
                    p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.75f, 1.55f);
                }
            }
        }
        return spawned;
    }

    private void restoreCrystalState(ActiveCrystalState st, boolean animateGrow) {
        Entity ent = Bukkit.getEntity(st.entityUuid);
        if (!(ent instanceof ArmorStand stand) || !stand.isValid()) {
            // Never recreate orphaned BARRIER blocks when the underlying crystal ArmorStand is gone
            st.clearedBarrierBlocks.clear();
            return;
        }

        for (Location bLoc : st.clearedBarrierBlocks) {
            if (bLoc.getWorld() != null && bLoc.getBlock().getType().isAir()) {
                bLoc.getBlock().setType(Material.BARRIER, false);
            }
        }
        st.clearedBarrierBlocks.clear();

        if (!st.type.legacyFurniture) {
            String modelId = resolveRawCrystalModelId(stand);
            if (modelId == null) modelId = st.type.modelForMount(resolveMountTag(stand));
            AbyssalModelBridge.attachCrystalModel(stand, modelId, animateGrow);
            return;
        }

        if (animateGrow && st.savedHelmet != null) {
            spawnScaleBurstAnimation(stand.getLocation(), stand.getLocation().getYaw(), st.savedHeadPose, st.savedHelmet, false);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (stand.isValid() && stand.getEquipment() != null && st.savedHelmet != null) {
                    stand.getEquipment().setHelmet(st.savedHelmet.clone());
                    if (st.savedHeadPose != null) stand.setHeadPose(st.savedHeadPose);
                }
            }, 9L);
        } else if (stand.getEquipment() != null && st.savedHelmet != null) {
            stand.getEquipment().setHelmet(st.savedHelmet.clone());
            if (st.savedHeadPose != null) stand.setHeadPose(st.savedHeadPose);
        }
    }

    private void restoreAllShatteredCrystals() {
        for (ActiveCrystalState st : crystalStates.values()) {
            if (st.stage >= 3 && !st.temporaryAnomaly) {
                restoreCrystalState(st, false);
            }
        }
        crystalStates.clear();
    }

    private static final double CRYSTAL_LOD_NEAR_SQ = 43.0 * 43.0;
    private static final double CRYSTAL_ME_ATTACH_SQ = 48.0 * 48.0;
    private static final double CRYSTAL_ME_DETACH_SQ = 58.0 * 58.0;

    private void syncCrystalLodVisibility() {
        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w == null) return;

        List<Player> viewers = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            if (config.isInAbyssalDimension(p)) {
                viewers.add(p);
            }
        }
        if (viewers.isEmpty()) {
            // Unload ModelEngine bone entities and LOD prisms when nobody is inside Abyssal
            if (!lodDisplays.isEmpty()) despawnAllLodDisplays();
            for (UUID ownerUuid : activeBlockOwners.values()) {
                Entity ent = Bukkit.getEntity(ownerUuid);
                if (ent instanceof ArmorStand as && AbyssalModelBridge.isCrystalModelAttached(as)) {
                    AbyssalModelBridge.detachCrystalModel(as);
                }
            }
            return;
        }

        for (SavedCrystalNode node : savedNodes.values()) {
            if (node.type == CrystalType.UMBRITE || node.type.legacyFurniture) continue;
            Block b = node.toBlock();
            if (b == null || !b.getChunk().isLoaded()) continue;

            UUID ownerUuid = activeBlockOwners.get(node.blockKey);
            Entity ownerEnt = ownerUuid != null ? Bukkit.getEntity(ownerUuid) : null;
            if (!(ownerEnt instanceof ArmorStand as) || !as.isValid()) {
                removeLodDisplayForBlockKey(node.blockKey);
                continue;
            }
            ActiveCrystalState st = crystalStates.get(as.getUniqueId());
            if (st != null && st.stage >= 3) {
                removeLodDisplayForBlockKey(node.blockKey);
                continue;
            }

            double minDistSq = Double.MAX_VALUE;
            double nx = node.x + 0.5, ny = node.y + 0.5, nz = node.z + 0.5;
            for (Player p : viewers) {
                Location pl = p.getLocation();
                double dSq = (pl.getX() - nx) * (pl.getX() - nx)
                        + (pl.getY() - ny) * (pl.getY() - ny)
                        + (pl.getZ() - nz) * (pl.getZ() - nz);
                if (dSq < minDistSq) minDistSq = dSq;
            }

            boolean attached = AbyssalModelBridge.isCrystalModelAttached(as);
            if (!attached && minDistSq <= CRYSTAL_ME_ATTACH_SQ) {
                AbyssalModelBridge.attachCrystalModel(as, node.modelId, false);
            } else if (attached && minDistSq > CRYSTAL_ME_DETACH_SQ) {
                AbyssalModelBridge.detachCrystalModel(as);
            }

            org.bukkit.entity.BlockDisplay lod = ensureLodDisplay(w, node);
            if (lod == null) continue;
            for (Player p : viewers) {
                Location pl = p.getLocation();
                double dSq = (pl.getX() - nx) * (pl.getX() - nx)
                        + (pl.getY() - ny) * (pl.getY() - ny)
                        + (pl.getZ() - nz) * (pl.getZ() - nz);
                if (dSq <= CRYSTAL_LOD_NEAR_SQ) {
                    if (p.canSee(lod)) p.hideEntity(plugin, lod);
                } else {
                    if (!p.canSee(lod)) p.showEntity(plugin, lod);
                }
            }
        }
    }

    private @Nullable org.bukkit.entity.BlockDisplay ensureLodDisplay(World w, SavedCrystalNode node) {
        UUID existingUid = lodDisplays.get(node.blockKey);
        if (existingUid != null) {
            Entity e = Bukkit.getEntity(existingUid);
            if (e instanceof org.bukkit.entity.BlockDisplay bd && bd.isValid()) {
                return bd;
            }
        }
        Material mat = switch (node.type) {
            case CARMINE -> Material.REDSTONE_BLOCK;
            case VIRIDIAN -> Material.EMERALD_BLOCK;
            case MUSHROOM -> Material.LIGHT_BLUE_CONCRETE;
            case ZIRCON -> Material.QUARTZ_BLOCK;
            case CERULITE -> Material.LAPIS_BLOCK;
            case UMBRITE -> Material.AMETHYST_BLOCK;
        };
        Location spawnLoc = new Location(w, node.x + 0.5, node.y + 0.5, node.z + 0.5, node.yaw, 0f);
        String mount = node.mountTag != null ? node.mountTag.toUpperCase(Locale.ROOT) : "FLOOR";
        Vector3f scale = switch (mount) {
            case "ROOF", "FLOOR" -> new Vector3f(0.46f, 1.15f, 0.46f);
            default -> new Vector3f(0.44f, 0.44f, 1.05f);
        };
        Vector3f translation = switch (mount) {
            case "ROOF" -> new Vector3f(-0.23f, -1.05f, -0.23f);
            case "FLOOR" -> new Vector3f(-0.23f, -0.10f, -0.23f);
            default -> new Vector3f(-0.22f, -0.22f, -0.05f);
        };
        Quaternionf rot = mount.equals("WALL")
                ? new Quaternionf().rotateY((float) Math.toRadians(-node.yaw))
                : new Quaternionf();

        org.bukkit.entity.BlockDisplay bd = w.spawn(spawnLoc, org.bukkit.entity.BlockDisplay.class, disp -> {
            disp.setBlock(mat.createBlockData());
            disp.setBrightness(new Display.Brightness(15, 15));
            disp.setViewRange(4.0f);
            disp.setShadowRadius(0f);
            disp.setPersistent(false);
            disp.addScoreboardTag("dce_abyssal_crystal_lod");
            disp.setTransformation(new Transformation(translation, rot, scale, new Quaternionf()));
        });
        lodDisplays.put(node.blockKey, bd.getUniqueId());
        return bd;
    }

    private void removeLodDisplayForBlockKey(@Nullable String blockKey) {
        if (blockKey == null) return;
        UUID uid = lodDisplays.remove(blockKey);
        if (uid != null) {
            Entity e = Bukkit.getEntity(uid);
            if (e != null && e.isValid()) e.remove();
        }
    }

    private void despawnAllLodDisplays() {
        for (UUID uid : lodDisplays.values()) {
            Entity e = Bukkit.getEntity(uid);
            if (e != null && e.isValid()) e.remove();
        }
        lodDisplays.clear();
        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w != null) {
            for (Entity e : w.getEntitiesByClass(org.bukkit.entity.BlockDisplay.class)) {
                if (e.getScoreboardTags().contains("dce_abyssal_crystal_lod")) {
                    e.remove();
                }
            }
        }
    }

    private void despawnAllAnomalies() {
        for (ActiveAnomalyInstance inst : activeAnomalies.values()) {
            despawnAnomalyInstance(inst);
        }
        activeAnomalies.clear();
    }

    private void removeAnomalyEntityByUuid(UUID uuid) {
        Iterator<Map.Entry<String, ActiveAnomalyInstance>> it = activeAnomalies.entrySet().iterator();
        while (it.hasNext()) {
            ActiveAnomalyInstance inst = it.next().getValue();
            if (inst.entityUuid.equals(uuid)) {
                despawnAnomalyInstance(inst);
                it.remove();
                return;
            }
        }
    }

    private void despawnAnomalyInstance(ActiveAnomalyInstance inst) {
        Entity ent = Bukkit.getEntity(inst.entityUuid);
        if (ent != null) {
            AbyssalModelBridge.detachCrystalModel(ent);
            clearNearbyBarriers(ent.getLocation(), 2);
            clearNearbyBarriers(ent instanceof LivingEntity le ? le.getEyeLocation() : ent.getLocation(), 2);
        }
        try {
            initIaReflection();
            if (iaFurnitureRemove != null && inst.customFurniture != null) {
                iaFurnitureRemove.invoke(inst.customFurniture, false);
            }
        } catch (Throwable ignored) {}
        if (ent != null && ent.isValid()) ent.remove();
    }

    private boolean isTemporaryAnomalyEntity(UUID uuid) {
        for (ActiveAnomalyInstance inst : activeAnomalies.values()) {
            if (inst.entityUuid.equals(uuid)) return true;
        }
        return false;
    }

    private Location resolveOpenAirDropLocation(ArmorStand stand, @Nullable Player player) {
        Block owner = resolveCrystalOwnerBlock(stand);
        World w = owner.getWorld();
        String mount = resolveMountTag(stand).toUpperCase(Locale.ROOT);
        if (!mount.equals("ROOF") && !mount.equals("WALL") && !mount.equals("FLOOR")) {
            if (owner.getRelative(BlockFace.UP).getType().isSolid() && !owner.getRelative(BlockFace.DOWN).getType().isSolid()) {
                mount = "ROOF";
            } else if (stand.getLocation().getY() - owner.getY() >= 0.85) {
                mount = "ROOF";
            }
        }

        if ("ROOF".equals(mount)) {
            Location below = new Location(w, owner.getX() + 0.5, owner.getY() - 0.35, owner.getZ() + 0.5);
            if (!below.getBlock().getType().isSolid() && below.getBlock().getType() != Material.BARRIER) {
                return below;
            }
            Location lower = new Location(w, owner.getX() + 0.5, owner.getY() - 0.85, owner.getZ() + 0.5);
            if (!lower.getBlock().getType().isSolid()) {
                return lower;
            }
        }

        if ("WALL".equals(mount)) {
            BlockFace yawFace = mountTagToFace("WALL", stand.getLocation().getYaw());
            // Check outward wall normal first, then fallback toward player ray
            Location[] candidates = new Location[6];
            candidates[0] = new Location(w, owner.getX() + 0.5 + yawFace.getModX() * 0.85,
                    owner.getY() + 0.35, owner.getZ() + 0.5 + yawFace.getModZ() * 0.85);
            candidates[1] = new Location(w, owner.getX() + 0.5 - yawFace.getModX() * 0.85,
                    owner.getY() + 0.35, owner.getZ() + 0.5 - yawFace.getModZ() * 0.85);
            BlockFace[] cardinals = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
            for (int i = 0; i < 4; i++) {
                candidates[2 + i] = new Location(w, owner.getX() + 0.5 + cardinals[i].getModX() * 0.85,
                        owner.getY() + 0.35, owner.getZ() + 0.5 + cardinals[i].getModZ() * 0.85);
            }
            Location best = null;
            double bestDistSq = Double.MAX_VALUE;
            for (Location c : candidates) {
                Material m = c.getBlock().getType();
                if (m.isSolid() || m == Material.BARRIER) continue;
                if (player != null && player.getWorld() == w) {
                    double d2 = c.distanceSquared(player.getEyeLocation());
                    if (d2 < bestDistSq) {
                        bestDistSq = d2;
                        best = c;
                    }
                } else {
                    return c;
                }
            }
            if (best != null) return best;
        }

        // FLOOR / open fallback: nudge slightly toward player ray if blocked
        Location def = owner.getLocation().add(0.5, 0.65, 0.5);
        if (!def.getBlock().getType().isSolid()) return def;
        if (player != null && player.getWorld() == w) {
            Vector ray = player.getEyeLocation().toVector().subtract(owner.getLocation().add(0.5, 0.5, 0.5).toVector());
            if (ray.lengthSquared() > 0.01) {
                ray.normalize().multiply(0.85);
                return owner.getLocation().add(0.5 + ray.getX(), 0.5 + ray.getY(), 0.5 + ray.getZ());
            }
        }
        return def;
    }

    private Vector resolveOpenAirDropVelocity(ArmorStand stand, Location dropLoc, @Nullable Player player) {
        String mount = resolveMountTag(stand).toUpperCase(Locale.ROOT);
        double dx = 0.0, dz = 0.0;
        if (player != null && player.getWorld() == dropLoc.getWorld()) {
            Vector h = player.getLocation().toVector().subtract(dropLoc.toVector()).setY(0.0);
            if (h.lengthSquared() > 0.01) {
                h.normalize();
                dx = h.getX();
                dz = h.getZ();
            }
        }
        if ("ROOF".equals(mount) || resolveCrystalOwnerBlock(stand).getRelative(BlockFace.UP).getType().isSolid()) {
            return new Vector(dx * 0.08 + (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.04,
                    -0.12,
                    dz * 0.08 + (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.04);
        }
        if ("WALL".equals(mount)) {
            return new Vector(dx * 0.11 + (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.04,
                    -0.02,
                    dz * 0.11 + (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.04);
        }
        return new Vector(dx * 0.05 + (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.05,
                0.08,
                dz * 0.05 + (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.05);
    }

    private IngredientPurity.Grade dropPurityShards(Player player, Location loc, Vector dropVel, CrystalType type,
                                                    int amount, int drillTier, int suitTier) {
        double prosperity = readStat(player, ItemStat.PROSPERITY);
        double refinement = readStat(player, ItemStat.REFINEMENT);

        double suitProg = switch (suitTier) {
            case 3 -> 0.90;
            case 2 -> 0.55;
            case 1 -> 0.22;
            default -> 0.0;
        };
        double drillProg = switch (drillTier) {
            case 3 -> 0.85;
            case 2 -> 0.52;
            case 1 -> 0.22;
            default -> 0.0;
        };
        double statProg = Math.min(0.70, Math.max(0.0, prosperity) / 75.0)
                + Math.min(0.35, Math.max(0.0, refinement) / 110.0);

        var petMgr = plugin.getPetManager();
        double petProg = (petMgr != null && "mnemic_wisp".equalsIgnoreCase(petMgr.getData(player.getUniqueId()).getActivePetId()))
                ? 0.20 : 0.0;

        double progression = suitProg + drillProg + statProg + petProg;
        double t = Math.max(0.0, Math.min(1.0, progression / 2.80));

        IngredientPurity.Grade highest = IngredientPurity.Grade.IMPURE;
        for (int i = 0; i < amount; i++) {
            IngredientPurity.Grade rolled = rollAbyssalPurityGrade(t);
            if (rolled.ordinal() > highest.ordinal()) {
                highest = rolled;
            }
            ItemStack shard = buildShardDrop(type, rolled);
            if (shard != null && loc.getWorld() != null) {
                DropOwnershipService.dropExclusiveItem(player, loc, shard, dropVel);
            }
            announceRareShardPull(player, loc, type, rolled);
        }
        return highest;
    }

    /**
     * Tier-curved shard purity probabilities:
     * <ul>
     *   <li>Early (t ~ 0.0): ~78% Common, ~18.5% Uncommon, ~3.2% Rare, ~0.27% Epic, ~0.03% Legendary</li>
     *   <li>Mid (t ~ 0.55): ~24% Common, ~57% Uncommon, ~17.5% Rare, ~1.35% Epic, ~0.15% Legendary</li>
     *   <li>Endgame (t ~ 1.0): ~10% Common, ~44% Uncommon, ~42.2% Rare, ~3.30% Epic, ~0.50% Legendary</li>
     * </ul>
     */
    private static IngredientPurity.Grade rollAbyssalPurityGrade(double t) {
        double wCommon;
        double wUncommon;
        double wRare;
        double wEpic;
        double wLeg;
        if (t <= 0.55) {
            double k = t / 0.55;
            wCommon = lerp(78.00, 24.00, k);
            wUncommon = lerp(18.50, 57.00, k);
            wRare = lerp(3.20, 17.50, k);
            wEpic = lerp(0.27, 1.35, k);
            wLeg = lerp(0.03, 0.15, k);
        } else {
            double k = (t - 0.55) / 0.45;
            wCommon = lerp(24.00, 10.00, k);
            wUncommon = lerp(57.00, 44.00, k);
            wRare = lerp(17.50, 42.20, k);
            wEpic = lerp(1.35, 3.30, k);
            wLeg = lerp(0.15, 0.50, k);
        }
        double total = wCommon + wUncommon + wRare + wEpic + wLeg;
        double roll = ThreadLocalRandom.current().nextDouble(total);
        if ((roll -= wCommon) < 0) return IngredientPurity.Grade.IMPURE;
        if ((roll -= wUncommon) < 0) return IngredientPurity.Grade.STANDARD;
        if ((roll -= wRare) < 0) return IngredientPurity.Grade.REFINED;
        if ((roll -= wEpic) < 0) return IngredientPurity.Grade.PURE;
        return IngredientPurity.Grade.PRISTINE;
    }

    private static double lerp(double a, double b, double k) {
        return a + (b - a) * k;
    }

    private void announceRareShardPull(Player player, Location loc, CrystalType type, IngredientPurity.Grade grade) {
        if (grade == IngredientPurity.Grade.PURE) {
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.9f, 1.45f);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.55f);
            if (loc.getWorld() != null) {
                loc.getWorld().spawnParticle(Particle.WITCH, loc.clone().add(0, 0.4, 0), 14, 0.3, 0.3, 0.3, 0.04);
            }
            DCMessage.sendInfo(player, "&#8A00FF✦ EPIC DROP! &#BAE6FDMined a Pure (90%) "
                    + type.hex + type.label + " Crystal Shard&#BAE6FD!");
        } else if (grade == IngredientPurity.Grade.PRISTINE) {
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.25f);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.75f, 1.5f);
            if (loc.getWorld() != null) {
                loc.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, loc.clone().add(0, 0.5, 0), 26, 0.35, 0.45, 0.35, 0.12);
            }
            DCMessage.sendGeneral(player, "&#FFD700✧ LEGENDARY PULL! &#0CBF93Obtained a Pristine (100%) "
                    + type.hex + type.label + " Crystal Shard&#0CBF93!");
        }
    }

    private @Nullable ItemStack buildShardDrop(CrystalType type, IngredientPurity.Grade grade) {
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg != null) {
            ItemStack registered = reg.createItemStack(type.shardItemId, 1, grade);
            if (registered != null && !registered.getType().isAir()) {
                return registered;
            }
        }
        ItemStack stack = new ItemStack(Material.AMETHYST_SHARD, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(grade.getColorHex() + type.label + " Crystal Shard"));
            meta.lore(ColorUtil.toItemLore(List.of(
                    "&7Purity: " + grade.getColorHex() + grade.getIcon() + " " + grade.getDisplayName() + " (" + grade.getPercent() + "%)",
                    grade.getSegmentedBar(),
                    "&7Abyssal crystal fragment mined from " + type.zoneLabel + ".",
                    "&8Refine inside the Abyssal Monument."
            )));
            var pdc = meta.getPersistentDataContainer();
            pdc.set(IngredientPurity.PURITY_PCT_KEY, PersistentDataType.INTEGER, grade.getPercent());
            pdc.set(IngredientPurity.PURITY_TIER_KEY, PersistentDataType.STRING, grade.name());
            pdc.set(SHARD_TYPE_KEY, PersistentDataType.STRING, type.name());
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void applyLuckyKnockback(Player player, Location crystalLoc, IngredientPurity.Grade grade) {
        double poise = Math.min(85.0, readStat(player, ItemStat.WARD) + readStat(player, ItemStat.BASTION) * 0.5);
        double mitigation = 1.0 - (poise / 100.0);
        double baseStrength = (grade == IngredientPurity.Grade.PRISTINE ? 0.72 : 0.48) * mitigation;
        if (baseStrength <= 0.08) return;

        Vector away = player.getLocation().toVector().subtract(crystalLoc.toVector()).setY(0);
        if (away.lengthSquared() < 0.01) {
            away = player.getLocation().getDirection().multiply(-1).setY(0);
        }
        away.normalize().multiply(baseStrength).setY(0.24 * mitigation);
        player.setVelocity(player.getVelocity().add(away));
        player.playSound(player.getLocation(), Sound.ENTITY_SHULKER_BULLET_HIT, 0.55f, 1.55f);
    }

    @SuppressWarnings("UnstableApiUsage")
    private void syncDrillVisualState(Player player, boolean active) {
        if (player == null || !player.isOnline()) return;
        ItemStack main = player.getInventory().getItemInMainHand();
        if (main.getType().isAir() || getDrillTier(main) <= 0) return;
        ItemMeta meta = main.getItemMeta();
        if (meta == null) return;
        CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
        List<String> desired = active ? List.of("mining") : List.of();
        if (Objects.equals(cmd.getStrings(), desired)) return;
        cmd.setStrings(desired);
        meta.setCustomModelDataComponent(cmd);
        main.setItemMeta(meta);
        player.getInventory().setItemInMainHand(main);
    }

    public static int getDrillTier(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) return 0;
        ItemModule mod = DCCosmetics.getInstance().getItemModule();
        if (mod == null || mod.getItemRegistry() == null) return 0;
        String id = mod.getItemRegistry().getItemId(item);
        if (id == null) return 0;
        if ("abyssal_mastery_drill".equalsIgnoreCase(id)) return 3;
        if ("abyssal_legendary_drill".equalsIgnoreCase(id)) return 2;
        if ("abyssal_epic_drill".equalsIgnoreCase(id)) return 1;
        return 0;
    }

    private double readStat(Player player, ItemStat stat) {
        ItemModule mod = plugin.getItemModule();
        if (mod == null || mod.getStatAggregator() == null) return 0.0;
        var snap = mod.getStatAggregator().getSnapshot(player);
        return snap != null ? snap.get(stat) : 0.0;
    }

    private static boolean isValidMiningTool(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        String name = item.getType().name();
        if (name.endsWith("_PICKAXE")) return true;
        ItemModule mod = DCCosmetics.getInstance().getItemModule();
        if (mod != null && mod.getItemRegistry() != null) {
            String id = mod.getItemRegistry().getItemId(item);
            if (id != null && (id.contains("drill") || id.contains("pickaxe"))) return true;
        }
        return false;
    }

    private static boolean isAirborne(Player player) {
        return player.getLocation().clone().subtract(0, 0.16, 0).getBlock().isPassable();
    }

    public @Nullable String resolveRawCrystalModelId(@Nullable ArmorStand stand) {
        if (stand == null) return null;
        String pdcModel = stand.getPersistentDataContainer().get(CRYSTAL_MODEL_KEY, PersistentDataType.STRING);
        if (pdcModel != null && !pdcModel.isBlank()) {
            return pdcModel;
        }
        initIaReflection();
        if (iaAvailable && iaByAlreadySpawned != null && iaFurnitureGetNamespacedId != null) {
            try {
                Object cf = iaByAlreadySpawned.invoke(null, stand);
                if (cf != null) {
                    Object idObj = iaFurnitureGetNamespacedId.invoke(cf);
                    if (idObj != null) {
                        return idObj.toString();
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (stand.getEquipment() != null) {
            ItemStack helmet = stand.getEquipment().getHelmet();
            if (helmet != null && !helmet.getType().isAir()) {
                if (iaAvailable && iaCustomStackByItem != null && iaCustomStackGetNamespacedId != null) {
                    try {
                        Object cs = iaCustomStackByItem.invoke(null, helmet);
                        if (cs != null) {
                            Object idObj = iaCustomStackGetNamespacedId.invoke(cs);
                            if (idObj != null) {
                                return idObj.toString();
                            }
                        }
                    } catch (Throwable ignored) {}
                }
                if (helmet.hasItemMeta() && helmet.getItemMeta().hasItemModel()) {
                    NamespacedKey model = helmet.getItemMeta().getItemModel();
                    if (model != null) {
                        return model.toString();
                    }
                }
            }
        }
        return null;
    }

    public @Nullable CrystalType identifyCrystalType(@Nullable ArmorStand stand) {
        if (stand == null) return null;
        String pdcType = stand.getPersistentDataContainer().get(CRYSTAL_TYPE_KEY, PersistentDataType.STRING);
        if (pdcType != null) {
            CrystalType ct = CrystalType.parse(pdcType);
            if (ct != null) return ct;
        }
        return CrystalType.fromFurnitureId(resolveRawCrystalModelId(stand));
    }

    private void initIaReflection() {
        if (iaInit) return;
        iaInit = true;
        if (!Bukkit.getPluginManager().isPluginEnabled("ItemsAdder")) return;
        try {
            Class<?> cfClass = Class.forName("dev.lone.itemsadder.api.CustomFurniture");
            iaByAlreadySpawned = cfClass.getMethod("byAlreadySpawned", Entity.class);
            iaFurnitureGetNamespacedId = cfClass.getMethod("getNamespacedID");
            iaFurnitureSpawnPrecise = cfClass.getMethod("spawnPreciseNonSolid", String.class, Location.class);
            iaFurnitureRemove = cfClass.getMethod("remove", boolean.class);
            try {
                iaFurnitureGetEntity = cfClass.getMethod("getEntity");
            } catch (NoSuchMethodException e) {
                iaFurnitureGetEntity = cfClass.getMethod("getArmorstand");
            }

            Class<?> csClass = Class.forName("dev.lone.itemsadder.api.CustomStack");
            iaCustomStackByItem = csClass.getMethod("byItemStack", ItemStack.class);
            iaCustomStackGetNamespacedId = csClass.getMethod("getNamespacedID");
            iaAvailable = true;
        } catch (Throwable t) {
            plugin.getLogger().warning("[Abyssal] ItemsAdder reflection init warning: " + t.getMessage());
        }
    }

    private @Nullable Object spawnItemsAdderFurniture(String id, Location loc) {
        initIaReflection();
        if (!iaAvailable || iaFurnitureSpawnPrecise == null) return null;
        try {
            return iaFurnitureSpawnPrecise.invoke(null, id, loc);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private @Nullable Entity extractFurnitureEntity(Object cf) {
        if (cf == null || iaFurnitureGetEntity == null) return null;
        try {
            Object ent = iaFurnitureGetEntity.invoke(cf);
            return ent instanceof Entity e ? e : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // =========================================================================
    // Bulk Crystal Architect Wand (Floor / Wall / Roof 24m Face Placement)
    // =========================================================================

    public enum WandMode {
        SINGLE("Single Place", "Places 1 node on exact aimed block face"),
        CLUSTER_3("Cluster x3", "Places up to 3 spaced nodes on aimed plane"),
        REMOVE("Erase Node", "Deletes targeted crystal node cleanly");

        public final String label;
        public final String desc;

        WandMode(String label, String desc) {
            this.label = label;
            this.desc = desc;
        }

        public static WandMode parse(@Nullable String raw) {
            if (raw != null) {
                for (WandMode m : values()) {
                    if (m.name().equalsIgnoreCase(raw)) return m;
                }
            }
            return SINGLE;
        }
    }

    private static final CrystalType[] WAND_GEMS = {
            CrystalType.CARMINE,
            CrystalType.VIRIDIAN,
            CrystalType.ZIRCON,
            CrystalType.CERULITE,
            CrystalType.UMBRITE
    };

    public boolean isCrystalWand(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return false;
        return stack.getItemMeta().getPersistentDataContainer().has(CRYSTAL_WAND_GEM_KEY, PersistentDataType.STRING);
    }

    public ItemStack createCrystalWand(@Nullable CrystalType initialGem, @Nullable WandMode initialMode) {
        CrystalType gem = (initialGem != null && !initialGem.legacyFurniture) ? initialGem : CrystalType.CARMINE;
        WandMode mode = initialMode != null ? initialMode : WandMode.SINGLE;
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        updateWandMeta(wand, gem, mode);
        return wand;
    }

    private void updateWandMeta(ItemStack wand, CrystalType gem, WandMode mode) {
        ItemMeta meta = wand.getItemMeta();
        if (meta == null) return;
        meta.displayName(ColorUtil.toItemComponent(gem.hex + "&lCrystal Architect Wand &8[" + gem.label + " • " + mode.label + "]"));
        meta.lore(ColorUtil.toItemLore(List.of(
                "&7Reach: &#FFFFFF24 blocks &7| Auto Floor / Wall / Roof face detect",
                "&f",
                "&7Active Gem: " + gem.hex + gem.label + " &8(" + gem.zoneLabel + ")",
                "&7Brush Mode: &#FDE047" + mode.label + " &8(" + mode.desc + ")",
                "&f",
                "&#55FF55Right-Click: &7Apply brush on aimed face",
                "&#38BDF8Left-Click: &7Cycle Gem (Carmine..Umbrite)",
                "&#C084FCShift+Left-Click: &7Switch Mode (Single / Cluster x3 / Erase)"
        )));
        var pdc = meta.getPersistentDataContainer();
        pdc.set(CRYSTAL_WAND_GEM_KEY, PersistentDataType.STRING, gem.name());
        pdc.set(CRYSTAL_WAND_MODE_KEY, PersistentDataType.STRING, mode.name());
        pdc.set(dc.dcessentials.core.gui.GemShopGuiFrame.NO_TOOLTIP_REWRITE_KEY, PersistentDataType.BYTE, (byte) 1);
        meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        wand.setItemMeta(meta);
    }

    private CrystalType readWandGem(ItemStack wand) {
        String raw = wand.getItemMeta().getPersistentDataContainer().get(CRYSTAL_WAND_GEM_KEY, PersistentDataType.STRING);
        CrystalType parsed = CrystalType.parse(raw);
        return (parsed != null && !parsed.legacyFurniture) ? parsed : CrystalType.CARMINE;
    }

    private WandMode readWandMode(ItemStack wand) {
        String raw = wand.getItemMeta().getPersistentDataContainer().get(CRYSTAL_WAND_MODE_KEY, PersistentDataType.STRING);
        return WandMode.parse(raw);
    }

    public boolean handleWandLeftClick(Player player, ItemStack wand) {
        if (!isCrystalWand(wand)) return false;
        CrystalType gem = readWandGem(wand);
        WandMode mode = readWandMode(wand);

        if (player.isSneaking()) {
            WandMode[] modes = WandMode.values();
            mode = modes[(mode.ordinal() + 1) % modes.length];
            updateWandMeta(wand, gem, mode);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.35f);
            player.sendActionBar(ColorUtil.colorize("&#C084FCWand Mode: &f" + mode.label + " &8- &7" + mode.desc));
        } else {
            int idx = 0;
            for (int i = 0; i < WAND_GEMS.length; i++) {
                if (WAND_GEMS[i] == gem) {
                    idx = (i + 1) % WAND_GEMS.length;
                    break;
                }
            }
            gem = WAND_GEMS[idx];
            updateWandMeta(wand, gem, mode);
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.75f, 1.0f + idx * 0.12f);
            player.sendActionBar(ColorUtil.colorize("&#38BDF8Wand Gem: " + gem.hex + gem.label + " &8[" + mode.label + "]"));
        }
        return true;
    }

    public boolean handleWandRightClick(Player player, ItemStack wand) {
        if (!isCrystalWand(wand)) return false;
        RayTraceResult rt = player.getWorld().rayTraceBlocks(
                player.getEyeLocation(), player.getEyeLocation().getDirection(), 24.0, FluidCollisionMode.NEVER, true);
        if (rt == null || rt.getHitBlock() == null || rt.getHitBlockFace() == null) {
            player.sendActionBar(ColorUtil.colorize("&#FCA5A5No block within 24 blocks!"));
            return true;
        }

        Block hitBlock = rt.getHitBlock();
        BlockFace face = rt.getHitBlockFace();
        CrystalType gem = readWandGem(wand);
        WandMode mode = readWandMode(wand);

        if (mode == WandMode.REMOVE) {
            if (hitBlock.getType() == Material.BARRIER || hasCrystalAtBlock(hitBlock)) {
                handleCreativeBarrierBreak(hitBlock);
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.75f, 1.15f);
                player.sendActionBar(ColorUtil.colorize("&#FDE047Removed crystal @ &f" + hitBlock.getX() + "," + hitBlock.getY() + "," + hitBlock.getZ()));
            } else {
                Block adj = hitBlock.getRelative(face);
                if (hasCrystalAtBlock(adj)) {
                    handleCreativeBarrierBreak(adj);
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.75f, 1.15f);
                    player.sendActionBar(ColorUtil.colorize("&#FDE047Removed crystal @ &f" + adj.getX() + "," + adj.getY() + "," + adj.getZ()));
                } else {
                    player.sendActionBar(ColorUtil.colorize("&#94A3B8No crystal found at aimed block."));
                }
            }
            return true;
        }

        if (hitBlock.getType() == Material.BARRIER) {
            player.sendActionBar(ColorUtil.colorize("&#FDE047A crystal already occupies that spot!"));
            return true;
        }

        Block primaryPlace = hitBlock.getRelative(face);
        int placed = 0;
        if (tryPlaceWandNode(primaryPlace, face, gem, player.getLocation().getYaw())) {
            placed++;
        }

        if (mode == WandMode.CLUSTER_3) {
            int attempts = 0;
            while (placed < 3 && attempts < 14) {
                attempts++;
                int d1 = ThreadLocalRandom.current().nextInt(-3, 4);
                int d2 = ThreadLocalRandom.current().nextInt(-3, 4);
                if (Math.abs(d1) + Math.abs(d2) < 2) continue;
                Block cand = offsetAlongPlane(primaryPlace, face, d1, d2);
                Location cLoc = cand.getLocation().add(0.5, 0.5, 0.5);
                Block support = cand.getRelative(face.getOppositeFace());
                if (!support.getType().isSolid() || support.getType() == Material.BARRIER) continue;
                if (!cand.getType().isAir()) continue;
                if (hasCrystalAtBlock(cand) || hasNearbyCrystal(cLoc, 1.35)) continue;
                if (tryPlaceWandNode(cand, face, gem, player.getLocation().getYaw())) {
                    placed++;
                }
            }
        }

        if (placed > 0) {
            String mountLabel = face == BlockFace.DOWN ? "Roof" : (face == BlockFace.UP ? "Floor" : "Wall");
            player.playSound(primaryPlace.getLocation().add(0.5, 0.5, 0.5), Sound.BLOCK_AMETHYST_BLOCK_PLACE, 0.85f, 1.1f);
            player.sendActionBar(ColorUtil.colorize(gem.hex + "Mounted +" + placed + " " + gem.label + " &8[" + mountLabel + "] &8| Total: &f" + savedNodes.size()));
        } else {
            player.sendActionBar(ColorUtil.colorize("&#FDE047Spot occupied or invalid surface!"));
        }
        return true;
    }

    private boolean tryPlaceWandNode(Block placeBlock, BlockFace face, CrystalType gem, float yaw) {
        if (placeBlock == null || (!placeBlock.getType().isAir() && !placeBlock.isPassable())) return false;
        if (hasCrystalAtBlock(placeBlock) || placeBlock.getType() == Material.BARRIER) return false;
        return placeW6CrystalNode(gem, placeBlock, face, yaw) != null;
    }

    private static Block offsetAlongPlane(Block base, BlockFace face, int u, int v) {
        return switch (face) {
            case NORTH, SOUTH -> base.getRelative(u, v, 0);
            case EAST, WEST -> base.getRelative(0, v, u);
            default -> base.getRelative(u, 0, v);
        };
    }

    private void tickCrystalWandPreview() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!config.isInAbyssalDimension(player)) continue;
            ItemStack main = player.getInventory().getItemInMainHand();
            if (!isCrystalWand(main)) continue;

            RayTraceResult rt = player.getWorld().rayTraceBlocks(
                    player.getEyeLocation(), player.getEyeLocation().getDirection(), 24.0, FluidCollisionMode.NEVER, true);
            if (rt == null || rt.getHitBlock() == null || rt.getHitBlockFace() == null) continue;

            CrystalType gem = readWandGem(main);
            WandMode mode = readWandMode(main);
            Color c = mode == WandMode.REMOVE ? Color.fromRGB(239, 68, 68) : gem.particleColor;
            Location preview = rt.getHitPosition().toLocation(player.getWorld())
                    .add(rt.getHitBlockFace().getDirection().multiply(0.12));
            player.spawnParticle(Particle.DUST, preview, 2, 0.05, 0.05, 0.05, 0.0, new Particle.DustOptions(c, 1.25f));
        }
    }
}
