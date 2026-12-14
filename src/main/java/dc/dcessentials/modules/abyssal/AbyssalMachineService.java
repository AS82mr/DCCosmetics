package dc.dcessentials.modules.abyssal;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.IngredientPurity;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.model.ItemStat;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Phase 5 Engine:
 * <ul>
 *     <li><b>Central + Crystal Refiner Monument ({@code abyssal_machine}):</b> Refines mined shards into the 3 transferable exports ({@code abyssal_alloy}, {@code core_tesseract}, {@code mnemic_core}).</li>
 *     <li><b>Synchronized Top-to-Bottom Cascade Animation:</b> Drives full-bright chunk-safe {@link BlockDisplay} pulses &amp; chimes simultaneously down all 4 stained-glass pillars into the central basin.</li>
 *     <li><b>Rift Transfer Machine:</b> Bridges exported Refined items into the player's {@link AbyssalInventoryStore} Transfer Stash for Real-World retrieval.</li>
 * </ul>
 */
public class AbyssalMachineService {

    public enum RefinerCategory {
        CHAMBERS("Chambers", "Manage 5 refining bays & boosters", "&#38BDF8"),
        EXPORTS("Core Exports", "Standard Alloy, Tesseract & Core recipes", "&#FACC15"),
        BULK("Bulk Batches", "Mass multi-output smelts (saves shards & time)", "&#C084FC");

        public final String title;
        public final String desc;
        public final String hex;

        RefinerCategory(String title, String desc, String hex) {
            this.title = title;
            this.desc = desc;
            this.hex = hex;
        }
    }

    public enum RefinerBooster {
        MUSHROOM_SURGE("Mushroom Surge", "-25% Wait", "abyssal_mushroom_shard", 6, 0, 0.25),
        PRISM_CELL("Prism Accelerator", "-50% Wait", "abyssal_alloy", 1, 0, 0.50),
        KEYSTONE_PULSE("Keystone Pulse", "-40% Wait", null, 0, 18, 0.40);

        public final String title;
        public final String badge;
        public final @Nullable String itemId;
        public final int itemCount;
        public final int energyCost;
        public final double shaveFraction;

        RefinerBooster(String title, String badge, @Nullable String itemId, int itemCount, int energyCost, double shaveFraction) {
            this.title = title;
            this.badge = badge;
            this.itemId = itemId;
            this.itemCount = itemCount;
            this.energyCost = energyCost;
            this.shaveFraction = shaveFraction;
        }
    }

    public record ShardRequirement(String itemId, int amount, String shortLabel, boolean purityWeighted) {
        public ShardRequirement(String itemId, int amount, String shortLabel) {
            this(itemId, amount, shortLabel, true);
        }
    }

    public enum RefinerRecipe {
        PRISM_ALLOY(
                "prism_alloy",
                RefinerCategory.EXPORTS,
                "Prism Alloy",
                "abyssal_alloy",
                2,
                30,
                "&#0098FF",
                List.of(
                        new ShardRequirement("abyssal_carmine_shard", 30, "Carmine Shard", true),
                        new ShardRequirement("abyssal_viridian_shard", 30, "Viridian Shard", true),
                        new ShardRequirement("abyssal_mushroom_shard", 8, "Mushroom Shard", true)
                ),
                "Fuses Carmine, Viridian & Mushroom shards into 2x Prism Alloy."
        ),
        CORE_TESSERACT(
                "core_tesseract",
                RefinerCategory.EXPORTS,
                "Core Tesseract",
                "core_tesseract",
                1,
                45,
                "&#FACC15",
                List.of(
                        new ShardRequirement("abyssal_zircon_shard", 40, "Zircon Shard", true),
                        new ShardRequirement("abyssal_cerulite_shard", 40, "Cerulite Shard", true),
                        new ShardRequirement("abyssal_alloy", 2, "Prism Alloy", false)
                ),
                "Compresses Zircon & Cerulite roof shards around Prism Alloy."
        ),
        MNEMIC_CORE(
                "mnemic_core",
                RefinerCategory.EXPORTS,
                "Mnemic Core",
                "mnemic_core",
                1,
                75,
                "&#FF5555",
                List.of(
                        new ShardRequirement("abyssal_umbrite_shard", 32, "Umbrite Shard", true),
                        new ShardRequirement("abyssal_mushroom_shard", 24, "Mushroom Shard", true),
                        new ShardRequirement("core_tesseract", 2, "Core Tesseract", false)
                ),
                "Distills Town Umbrite Anomalies into a Mastery Mnemic Core."
        ),
        PRISM_BULK(
                "prism_bulk",
                RefinerCategory.BULK,
                "Bulk Prism Foundry (8x)",
                "abyssal_alloy",
                8,
                80,
                "&#38BDF8",
                List.of(
                        new ShardRequirement("abyssal_carmine_shard", 108, "Carmine Shard", true),
                        new ShardRequirement("abyssal_viridian_shard", 108, "Viridian Shard", true),
                        new ShardRequirement("abyssal_mushroom_shard", 24, "Mushroom Shard", true)
                ),
                "4x Foundry batch — saves 10% shards and 33% smelt time."
        ),
        PRISM_MEGA(
                "prism_mega",
                RefinerCategory.BULK,
                "Mega Prism Array (20x)",
                "abyssal_alloy",
                20,
                150,
                "&#0CBF93",
                List.of(
                        new ShardRequirement("abyssal_carmine_shard", 240, "Carmine Shard", true),
                        new ShardRequirement("abyssal_viridian_shard", 240, "Viridian Shard", true),
                        new ShardRequirement("abyssal_mushroom_shard", 52, "Mushroom Shard", true)
                ),
                "10x Industrial smelt — saves 20% shards and massive wait."
        ),
        TESSERACT_BULK(
                "tesseract_bulk",
                RefinerCategory.BULK,
                "Tesseract Lattice (4x)",
                "core_tesseract",
                4,
                120,
                "&#FFD700",
                List.of(
                        new ShardRequirement("abyssal_zircon_shard", 144, "Zircon Shard", true),
                        new ShardRequirement("abyssal_cerulite_shard", 144, "Cerulite Shard", true),
                        new ShardRequirement("abyssal_alloy", 6, "Prism Alloy", false)
                ),
                "4x Roof compression — saves Prism Alloy and 33% refine time."
        ),
        MNEMIC_BULK(
                "mnemic_bulk",
                RefinerCategory.BULK,
                "Sovereign Reactor (3x)",
                "mnemic_core",
                3,
                180,
                "&#FF5555",
                List.of(
                        new ShardRequirement("abyssal_umbrite_shard", 84, "Umbrite Shard", true),
                        new ShardRequirement("abyssal_mushroom_shard", 64, "Mushroom Shard", true),
                        new ShardRequirement("core_tesseract", 5, "Core Tesseract", false)
                ),
                "Triple Anomaly reactor — saves Tesseracts & 20% refine time."
        ),
        OVERFLOW_TESSERACT(
                "overflow_tesseract",
                RefinerCategory.BULK,
                "Wall Catalyst Compression",
                "core_tesseract",
                1,
                90,
                "&#A855F7",
                List.of(
                        new ShardRequirement("abyssal_carmine_shard", 75, "Carmine Shard", true),
                        new ShardRequirement("abyssal_viridian_shard", 75, "Viridian Shard", true),
                        new ShardRequirement("abyssal_mushroom_shard", 45, "Mushroom Shard", true)
                ),
                "Converts bulk early-tier shard stockpiles into 1x Core Tesseract."
        );

        public final String id;
        public final RefinerCategory category;
        public final String title;
        public final String outputItemId;
        public final int baseOutputAmount;
        public final int baseSeconds;
        public final String hex;
        public final List<ShardRequirement> requirements;
        public final String summary;

        RefinerRecipe(String id, RefinerCategory category, String title, String outputItemId, int baseOutputAmount,
                      int baseSeconds, String hex, List<ShardRequirement> requirements, String summary) {
            this.id = id;
            this.category = category;
            this.title = title;
            this.outputItemId = outputItemId;
            this.baseOutputAmount = baseOutputAmount;
            this.baseSeconds = baseSeconds;
            this.hex = hex;
            this.requirements = requirements;
            this.summary = summary;
        }

        public static @Nullable RefinerRecipe fromId(@Nullable String id) {
            if (id == null) return null;
            for (RefinerRecipe r : values()) {
                if (r.id.equalsIgnoreCase(id)) return r;
            }
            return null;
        }

        public static List<RefinerRecipe> byCategory(RefinerCategory cat) {
            List<RefinerRecipe> list = new ArrayList<>();
            for (RefinerRecipe r : values()) {
                if (r.category == cat) list.add(r);
            }
            return list;
        }
    }

    public static final int MAX_CHAMBERS = 5;

    public static final class ActiveRefinerJob {
        public final int bayIndex;
        public final String recipeId;
        public final String outputItemId;
        public final int outputAmount;
        public final long startedAtMs;
        public long finishesAtMs;
        public final long totalDurationMs;
        public long fuelUsedMs;
        public final boolean purityBonusTriggered;

        public ActiveRefinerJob(int bayIndex, String recipeId, String outputItemId, int outputAmount,
                                long startedAtMs, long finishesAtMs, long totalDurationMs,
                                long fuelUsedMs, boolean purityBonusTriggered) {
            this.bayIndex = bayIndex;
            this.recipeId = recipeId;
            this.outputItemId = outputItemId;
            this.outputAmount = outputAmount;
            this.startedAtMs = startedAtMs;
            this.finishesAtMs = finishesAtMs;
            this.totalDurationMs = Math.max(1000L, totalDurationMs);
            this.fuelUsedMs = fuelUsedMs;
            this.purityBonusTriggered = purityBonusTriggered;
        }

        public boolean isComplete() {
            return System.currentTimeMillis() >= finishesAtMs;
        }

        public long remainingMillis() {
            return Math.max(0L, finishesAtMs - System.currentTimeMillis());
        }

        public int remainingSeconds() {
            return (int) Math.ceil(remainingMillis() / 1000.0);
        }

        public double progressFraction() {
            if (isComplete()) return 1.0;
            long rem = remainingMillis();
            double frac = 1.0 - (rem / (double) Math.max(1L, totalDurationMs));
            return Math.max(0.0, Math.min(1.0, frac));
        }
    }

    public static final class PlayerRefinerProfile {
        public int unlockedChambers = 1;
        public int totalRefined = 0;
        public @Nullable String lastRecipeId;
        public final Map<Integer, ActiveRefinerJob> chambers = new TreeMap<>();

        public @Nullable Integer findFirstIdleChamber() {
            for (int i = 0; i < unlockedChambers; i++) {
                if (!chambers.containsKey(i)) return i;
            }
            return null;
        }

        public int getActiveCount() {
            int c = 0;
            for (ActiveRefinerJob j : chambers.values()) {
                if (!j.isComplete()) c++;
            }
            return c;
        }

        public int getReadyCount() {
            int c = 0;
            for (ActiveRefinerJob j : chambers.values()) {
                if (j.isComplete()) c++;
            }
            return c;
        }
    }

    private static final Particle.DustOptions MONUMENT_CYAN = new Particle.DustOptions(Color.fromRGB(56, 189, 248), 1.6f);
    private static final Particle.DustOptions MONUMENT_VIOLET = new Particle.DustOptions(Color.fromRGB(168, 85, 247), 1.55f);

    private static final Set<Material> MONUMENT_GLASS_MATERIALS = EnumSet.of(
            Material.CYAN_STAINED_GLASS,
            Material.LIGHT_BLUE_STAINED_GLASS,
            Material.BLUE_STAINED_GLASS,
            Material.CYAN_STAINED_GLASS_PANE,
            Material.LIGHT_BLUE_STAINED_GLASS_PANE,
            Material.SEA_LANTERN
    );

    private final DCCosmetics plugin;
    private final AbyssalConfig config;
    private final AbyssalInventoryStore inventoryStore;
    private final AbyssalAudioEngine audioEngine;
    private final File machineFile;

    private record AnchorPos(String worldName, double x, double y, double z, float yaw, float pitch) {
        static @Nullable AnchorPos fromLocation(@Nullable Location loc) {
            if (loc == null || loc.getWorld() == null) return null;
            return new AnchorPos(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        }

        static @Nullable AnchorPos readYaml(@Nullable ConfigurationSection sec) {
            if (sec == null) return null;
            String world = sec.getString("world", "");
            if (world == null || world.isBlank()) return null;
            return new AnchorPos(
                    world,
                    sec.getDouble("x"),
                    sec.getDouble("y"),
                    sec.getDouble("z"),
                    (float) sec.getDouble("yaw", 0.0),
                    (float) sec.getDouble("pitch", 0.0)
            );
        }

        void writeYaml(ConfigurationSection sec) {
            sec.set("world", worldName);
            sec.set("x", x);
            sec.set("y", y);
            sec.set("z", z);
            sec.set("yaw", yaw);
            sec.set("pitch", pitch);
        }

        String encode() {
            return worldName + ";" + x + ";" + y + ";" + z + ";" + yaw + ";" + pitch;
        }

        static @Nullable AnchorPos decode(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            String[] p = raw.split(";");
            if (p.length < 4 || p[0].isBlank()) return null;
            try {
                float yaw = p.length >= 5 ? Float.parseFloat(p[4]) : 0.0f;
                float pitch = p.length >= 6 ? Float.parseFloat(p[5]) : 0.0f;
                return new AnchorPos(
                        p[0],
                        Double.parseDouble(p[1]),
                        Double.parseDouble(p[2]),
                        Double.parseDouble(p[3]),
                        yaw,
                        pitch
                );
            } catch (NumberFormatException ignored) {
                return null;
            }
        }

        @Nullable Location toLocation() {
            World w = AbyssalConfig.findWorld(worldName);
            return w != null ? new Location(w, x, y, z, yaw, pitch) : null;
        }
    }

    private @Nullable AnchorPos refinerAnchor;
    private @Nullable AnchorPos transferAnchor;
    private @Nullable AnchorPos realTerminalAnchor;

    // Indexed monument pillar crystal layers sorted descending Y -> List of [x, z] block coords
    private final TreeMap<Integer, List<int[]>> pillarLayers = new TreeMap<>(Comparator.reverseOrder());
    private final Map<UUID, PlayerRefinerProfile> refinerProfiles = new ConcurrentHashMap<>();
    private final Map<String, List<ItemStack>> jobRefundSnapshots = new ConcurrentHashMap<>();
    private final Set<BlockDisplay> activeAnimDisplays = ConcurrentHashMap.newKeySet();
    private final Set<org.bukkit.entity.TextDisplay> activeHolograms = ConcurrentHashMap.newKeySet();

    private BukkitTask ambientTask;
    private BukkitTask animTask;
    private long lastCascadeAtMs = 0L;
    private volatile boolean loaded = false;

    public AbyssalMachineService(DCCosmetics plugin, AbyssalConfig config,
                                 AbyssalInventoryStore inventoryStore, AbyssalAudioEngine audioEngine) {
        this.plugin = plugin;
        this.config = config;
        this.inventoryStore = inventoryStore;
        this.audioEngine = audioEngine;
        this.machineFile = new File(config.getBaseDir(), "machine.yml");
    }

    public void load() {
        pillarLayers.clear();
        refinerProfiles.clear();
        jobRefundSnapshots.clear();
        YamlConfiguration cfg = machineFile.exists()
                ? YamlConfiguration.loadConfiguration(machineFile)
                : new YamlConfiguration();
        var db = plugin.getDatabaseManager();

        AnchorPos ymlRefiner = AnchorPos.readYaml(cfg.getConfigurationSection("anchors.refiner"));
        AnchorPos ymlTransfer = AnchorPos.readYaml(cfg.getConfigurationSection("anchors.transfer"));
        AnchorPos ymlTerminal = AnchorPos.readYaml(cfg.getConfigurationSection("anchors.real-terminal"));

        this.refinerAnchor = ymlRefiner != null ? ymlRefiner
                : (db != null ? AnchorPos.decode(db.getAbyssalStateSync("machine.anchor.refiner")) : null);
        this.transferAnchor = ymlTransfer != null ? ymlTransfer
                : (db != null ? AnchorPos.decode(db.getAbyssalStateSync("machine.anchor.transfer")) : null);
        this.realTerminalAnchor = ymlTerminal != null ? ymlTerminal
                : (db != null ? AnchorPos.decode(db.getAbyssalStateSync("machine.anchor.real_terminal")) : null);
        this.loaded = true;

        if (!machineFile.exists()) {
            save();
            return;
        }

        ConfigurationSection layersSec = cfg.getConfigurationSection("monument-layers");
        if (layersSec != null) {
            for (String yKey : layersSec.getKeys(false)) {
                try {
                    int y = Integer.parseInt(yKey);
                    List<int[]> coords = new ArrayList<>();
                    for (String raw : layersSec.getStringList(yKey)) {
                        String[] p = raw.split(",");
                        if (p.length == 2) {
                            coords.add(new int[]{Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim())});
                        }
                    }
                    if (!coords.isEmpty()) pillarLayers.put(y, coords);
                } catch (NumberFormatException ignored) {}
            }
        }

        ConfigurationSection profSec = cfg.getConfigurationSection("profiles");
        if (profSec != null) {
            for (String uuidStr : profSec.getKeys(false)) {
                try {
                    UUID uid = UUID.fromString(uuidStr);
                    ConfigurationSection ps = profSec.getConfigurationSection(uuidStr);
                    if (ps == null) continue;
                    PlayerRefinerProfile prof = new PlayerRefinerProfile();
                    prof.unlockedChambers = Math.max(1, Math.min(MAX_CHAMBERS, ps.getInt("unlocked-chambers", 1)));
                    prof.totalRefined = Math.max(0, ps.getInt("total-refined", 0));
                    prof.lastRecipeId = ps.getString("last-recipe", null);
                    ConfigurationSection chSec = ps.getConfigurationSection("chambers");
                    if (chSec != null) {
                        for (String idxKey : chSec.getKeys(false)) {
                            try {
                                int idx = Integer.parseInt(idxKey);
                                ConfigurationSection j = chSec.getConfigurationSection(idxKey);
                                if (j == null || idx < 0 || idx >= MAX_CHAMBERS) continue;
                                long start = j.getLong("started-at", System.currentTimeMillis());
                                long fin = j.getLong("finishes-at", start + 30000L);
                                long dur = j.getLong("total-duration-ms", Math.max(3000L, fin - start));
                                prof.chambers.put(idx, new ActiveRefinerJob(
                                        idx,
                                        j.getString("recipe-id", "prism_alloy"),
                                        j.getString("output-id", "abyssal_alloy"),
                                        Math.max(1, j.getInt("output-amount", 1)),
                                        start, fin, dur,
                                        Math.max(0L, j.getLong("fuel-used-ms", 0L)),
                                        j.getBoolean("purity-bonus", false)
                                ));
                            } catch (NumberFormatException ignored) {}
                        }
                    }
                    refinerProfiles.put(uid, prof);
                } catch (IllegalArgumentException ignored) {}
            }
        }

        // Migrate legacy single-slot jobs smoothly into Chamber #1 (index 0)
        ConfigurationSection legacyJobsSec = cfg.getConfigurationSection("active-jobs");
        if (legacyJobsSec != null) {
            for (String uuidStr : legacyJobsSec.getKeys(false)) {
                try {
                    UUID uid = UUID.fromString(uuidStr);
                    ConfigurationSection j = legacyJobsSec.getConfigurationSection(uuidStr);
                    if (j == null) continue;
                    PlayerRefinerProfile prof = refinerProfiles.computeIfAbsent(uid, k -> new PlayerRefinerProfile());
                    if (!prof.chambers.containsKey(0)) {
                        long start = j.getLong("started-at", System.currentTimeMillis());
                        long fin = j.getLong("finishes-at", start + 30000L);
                        prof.chambers.put(0, new ActiveRefinerJob(
                                0,
                                j.getString("recipe-id", "prism_alloy"),
                                j.getString("output-id", "abyssal_alloy"),
                                Math.max(1, j.getInt("output-amount", 1)),
                                start, fin, Math.max(3000L, fin - start), 0L, false
                        ));
                    }
                } catch (IllegalArgumentException ignored) {}
            }
        }
    }

    public void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        if (refinerAnchor != null) refinerAnchor.writeYaml(cfg.createSection("anchors.refiner"));
        if (transferAnchor != null) transferAnchor.writeYaml(cfg.createSection("anchors.transfer"));
        if (realTerminalAnchor != null) realTerminalAnchor.writeYaml(cfg.createSection("anchors.real-terminal"));

        var db = plugin.getDatabaseManager();
        if (db != null) {
            if (refinerAnchor != null) db.setAbyssalStateSync("machine.anchor.refiner", refinerAnchor.encode());
            if (transferAnchor != null) db.setAbyssalStateSync("machine.anchor.transfer", transferAnchor.encode());
            if (realTerminalAnchor != null) db.setAbyssalStateSync("machine.anchor.real_terminal", realTerminalAnchor.encode());
        }

        for (Map.Entry<Integer, List<int[]>> e : pillarLayers.entrySet()) {
            List<String> serialized = new ArrayList<>(e.getValue().size());
            for (int[] xz : e.getValue()) {
                serialized.add(xz[0] + "," + xz[1]);
            }
            cfg.set("monument-layers." + e.getKey(), serialized);
        }

        for (Map.Entry<UUID, PlayerRefinerProfile> e : refinerProfiles.entrySet()) {
            String base = "profiles." + e.getKey();
            PlayerRefinerProfile prof = e.getValue();
            cfg.set(base + ".unlocked-chambers", prof.unlockedChambers);
            cfg.set(base + ".total-refined", prof.totalRefined);
            if (prof.lastRecipeId != null) cfg.set(base + ".last-recipe", prof.lastRecipeId);
            for (Map.Entry<Integer, ActiveRefinerJob> ce : prof.chambers.entrySet()) {
                String path = base + ".chambers." + ce.getKey();
                ActiveRefinerJob job = ce.getValue();
                cfg.set(path + ".recipe-id", job.recipeId);
                cfg.set(path + ".output-id", job.outputItemId);
                cfg.set(path + ".output-amount", job.outputAmount);
                cfg.set(path + ".started-at", job.startedAtMs);
                cfg.set(path + ".finishes-at", job.finishesAtMs);
                cfg.set(path + ".total-duration-ms", job.totalDurationMs);
                cfg.set(path + ".fuel-used-ms", job.fuelUsedMs);
                cfg.set(path + ".purity-bonus", job.purityBonusTriggered);
            }
        }

        try {
            cfg.save(machineFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[Abyssal] Failed saving machine.yml: " + e.getMessage());
        }
    }

    public void start() {
        stopTasksAndVisuals();
        load();
        ambientTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAnchorHalos, 20L, 14L);
    }

    public void stop() {
        stopTasksAndVisuals();
        if (loaded) {
            save();
        }
    }

    private void stopTasksAndVisuals() {
        if (ambientTask != null) {
            ambientTask.cancel();
            ambientTask = null;
        }
        if (animTask != null) {
            animTask.cancel();
            animTask = null;
        }
        cleanupAnimDisplays();
        cleanupHolograms();
    }

    public @Nullable Location getRefinerAnchor() { return refinerAnchor != null ? refinerAnchor.toLocation() : null; }
    public @Nullable Location getTransferAnchor() { return transferAnchor != null ? transferAnchor.toLocation() : null; }
    public @Nullable Location getRealTerminalAnchor() { return realTerminalAnchor != null ? realTerminalAnchor.toLocation() : null; }
    public int getIndexedPillarBlockCount() {
        return pillarLayers.values().stream().mapToInt(List::size).sum();
    }

    public void setRefinerAnchor(Location loc) {
        this.refinerAnchor = AnchorPos.fromLocation(loc);
        cleanupHolograms();
        save();
    }

    public void setTransferAnchor(Location loc) {
        this.transferAnchor = AnchorPos.fromLocation(loc);
        cleanupHolograms();
        save();
    }

    public void setRealTerminalAnchor(Location loc) {
        this.realTerminalAnchor = AnchorPos.fromLocation(loc);
        cleanupHolograms();
        save();
    }

    public boolean clearRefinerAnchor() {
        boolean had = this.refinerAnchor != null;
        this.refinerAnchor = null;
        var db = plugin.getDatabaseManager();
        if (db != null) db.setAbyssalStateSync("machine.anchor.refiner", null);
        cleanupHolograms();
        save();
        return had;
    }

    public boolean clearTransferAnchor() {
        boolean had = this.transferAnchor != null;
        this.transferAnchor = null;
        var db = plugin.getDatabaseManager();
        if (db != null) db.setAbyssalStateSync("machine.anchor.transfer", null);
        cleanupHolograms();
        save();
        return had;
    }

    public boolean clearRealTerminalAnchor() {
        boolean had = this.realTerminalAnchor != null;
        this.realTerminalAnchor = null;
        cleanupHolograms();
        save();
        return had;
    }

    public void clearAllAnchors() {
        this.refinerAnchor = null;
        this.transferAnchor = null;
        this.realTerminalAnchor = null;
        cleanupHolograms();
        save();
    }

    public PlayerRefinerProfile getProfile(UUID uuid) {
        return refinerProfiles.computeIfAbsent(uuid, k -> new PlayerRefinerProfile());
    }

    public @Nullable ActiveRefinerJob getJob(UUID uuid) {
        PlayerRefinerProfile p = refinerProfiles.get(uuid);
        if (p == null || p.chambers.isEmpty()) return null;
        return p.chambers.values().iterator().next();
    }

    /**
     * Scans {@code abyssal_machine} in {@code islands} for stained-glass crystal blocks in the 4 + arms,
     * keeping up to 4 representative surface blocks per arm per Y layer for crisp zero-lag cascades.
     */
    public int scanMonumentPillars(@Nullable CommandSender feedback) {
        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        ProtectedRegion reg = config.resolveRegion(config.getAbyssalWorldName(), config.getMachineRegionId());
        if (w == null || reg == null) {
            if (feedback != null) {
                DCMessage.sendError(feedback, "Cannot resolve WorldGuard region &#FFFFFF"
                        + config.getAbyssalWorldName() + "/" + config.getMachineRegionId() + "&#FCA5A5.");
            }
            return 0;
        }

        int minX = reg.getMinimumPoint().x();
        int maxX = reg.getMaximumPoint().x();
        int minY = reg.getMinimumPoint().y();
        int maxY = reg.getMaximumPoint().y();
        int minZ = reg.getMinimumPoint().z();
        int maxZ = reg.getMaximumPoint().z();
        int centerX = (minX + maxX) / 2;
        int centerZ = (minZ + maxZ) / 2;

        TreeMap<Integer, List<int[]>> scanned = new TreeMap<>(Comparator.reverseOrder());
        int rawBlocks = 0;

        for (int y = maxY; y >= minY + 3; y--) {
            // Keep at most 1 outer-face highlight block per + arm (+N, +S, +E, +W) on each Y tier
            int[][] bestPerQuadrant = new int[4][];
            int[] bestDistSq = {-1, -1, -1, -1};

            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Material mat = w.getBlockAt(x, y, z).getType();
                    if (!MONUMENT_GLASS_MATERIALS.contains(mat)) continue;
                    rawBlocks++;
                    int dx = x - centerX;
                    int dz = z - centerZ;
                    int q = Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? 0 : 1) : (dz >= 0 ? 2 : 3);
                    int dSq = dx * dx + dz * dz;
                    if (dSq > bestDistSq[q]) {
                        bestDistSq[q] = dSq;
                        bestPerQuadrant[q] = new int[]{x, z};
                    }
                }
            }
            List<int[]> tierNodes = new ArrayList<>(4);
            for (int q = 0; q < 4; q++) {
                if (bestPerQuadrant[q] != null) tierNodes.add(bestPerQuadrant[q]);
            }
            if (!tierNodes.isEmpty()) {
                scanned.put(y, tierNodes);
            }
        }

        pillarLayers.clear();
        pillarLayers.putAll(scanned);
        save();

        if (feedback != null) {
            DCMessage.sendGeneral(feedback, "Indexed + Monument: &#FFFFFF" + scanned.size()
                    + " &#0CBF93Y-layers across &#FFFFFF" + rawBlocks + " &#0CBF93crystal pillar blocks.");
        }
        return rawBlocks;
    }

    /**
     * Plays the synchronized top-to-bottom + Monument energy cascade across all 4 crystal arms.
     */
    public void playMonumentCascade() {
        long now = System.currentTimeMillis();
        if (now - lastCascadeAtMs < 3000L) return; // debounce overlapping bursts
        lastCascadeAtMs = now;

        if (pillarLayers.isEmpty()) {
            scanMonumentPillars(null);
        }

        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w == null) return;

        Location coreLoc = resolveCoreCenter(w);

        // Initial resonant startup audio sequence for nearby divers
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(coreLoc) <= 95.0 * 95.0) {
                p.playSound(coreLoc, Sound.BLOCK_BEACON_ACTIVATE, 0.95f, 0.85f);
                p.playSound(coreLoc, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.0f, 0.72f);
                if (config.isCustomSoundsEnabled()) {
                    p.playSound(coreLoc, "scenes:abyssal_dream_hum", SoundCategory.MASTER, 0.85f, 1.05f);
                }
            }
        }

        if (pillarLayers.isEmpty()) {
            // Clean fallback vertical beam cascade at monument center if pillars haven't been scanned
            triggerCentralFallbackCascade(w, coreLoc);
            return;
        }

        List<Map.Entry<Integer, List<int[]>>> orderedLayers = new ArrayList<>(pillarLayers.entrySet());
        if (animTask != null) {
            animTask.cancel();
            cleanupAnimDisplays();
        }

        animTask = new org.bukkit.scheduler.BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (step >= orderedLayers.size()) {
                    triggerBasinConvergenceFlash(w, coreLoc);
                    cancel();
                    animTask = null;
                    return;
                }

                Map.Entry<Integer, List<int[]>> layer = orderedLayers.get(step);
                int y = layer.getKey();
                for (int[] xz : layer.getValue()) {
                    Location fxLoc = new Location(w, xz[0] + 0.5, y + 0.5, xz[1] + 0.5);
                    if (!fxLoc.getChunk().isLoaded()) continue;

                    w.spawnParticle(Particle.END_ROD, fxLoc, 3, 0.35, 0.25, 0.35, 0.02);
                    w.spawnParticle(Particle.DUST, fxLoc, 4, 0.45, 0.25, 0.45, 0.0,
                            (step % 2 == 0) ? MONUMENT_CYAN : MONUMENT_VIOLET);

                    spawnPulseBlockDisplay(new Location(w, xz[0], y, xz[1]));
                }

                if (step % 3 == 0) {
                    float pitch = Math.min(1.85f, 0.75f + (step / (float) Math.max(1, orderedLayers.size())) * 0.9f);
                    for (Player p : w.getPlayers()) {
                        if (p.getLocation().distanceSquared(coreLoc) <= 95.0 * 95.0) {
                            p.playSound(coreLoc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, pitch);
                        }
                    }
                }
                step++;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void spawnPulseBlockDisplay(Location blockLoc) {
        if (blockLoc.getWorld() == null) return;
        BlockDisplay bd = blockLoc.getWorld().spawn(blockLoc, BlockDisplay.class, ent -> {
            ent.setBlock(Material.SEA_LANTERN.createBlockData());
            ent.setPersistent(false);
            ent.setBrightness(new Display.Brightness(15, 15));
            ent.setInterpolationDuration(3);
            ent.setViewRange(80.0f);
            ent.setTransformation(new Transformation(
                    new Vector3f(-0.02f, -0.02f, -0.02f),
                    new Quaternionf(),
                    new Vector3f(1.04f, 1.04f, 1.04f),
                    new Quaternionf()
            ));
        });
        activeAnimDisplays.add(bd);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            activeAnimDisplays.remove(bd);
            if (bd.isValid()) bd.remove();
        }, 6L);
    }

    private void triggerCentralFallbackCascade(World w, Location core) {
        new org.bukkit.scheduler.BukkitRunnable() {
            int dy = 26;

            @Override
            public void run() {
                if (dy <= 0) {
                    triggerBasinConvergenceFlash(w, core);
                    cancel();
                    return;
                }
                Location ringLoc = core.clone().add(0, dy, 0);
                w.spawnParticle(Particle.END_ROD, ringLoc, 8, 1.2, 0.25, 1.2, 0.02);
                w.spawnParticle(Particle.DUST, ringLoc, 8, 1.4, 0.2, 1.4, 0.0, MONUMENT_CYAN);
                dy -= 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void triggerBasinConvergenceFlash(World w, Location core) {
        w.spawnParticle(Particle.END_ROD, core.clone().add(0, 1.2, 0), 30, 1.1, 0.9, 1.1, 0.06);
        w.spawnParticle(Particle.DUST, core.clone().add(0, 1.2, 0), 24, 1.2, 0.7, 1.2, 0.0, MONUMENT_VIOLET);
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(core) <= 95.0 * 95.0) {
                p.playSound(core, Sound.BLOCK_BEACON_POWER_SELECT, 0.95f, 1.25f);
                if (config.isCustomSoundsEnabled()) {
                    p.playSound(core, "scenes:abyssal_memory_chime", SoundCategory.MASTER, 0.8f, 1.1f);
                }
            }
        }
    }

    private void cleanupAnimDisplays() {
        for (BlockDisplay bd : activeAnimDisplays) {
            if (bd.isValid()) bd.remove();
        }
        activeAnimDisplays.clear();
    }

    private Location resolveCoreCenter(World w) {
        Location resolvedRefiner = getRefinerAnchor();
        if (resolvedRefiner != null && resolvedRefiner.getWorld() == w) return resolvedRefiner;
        ProtectedRegion reg = config.resolveRegion(config.getAbyssalWorldName(), config.getMachineRegionId());
        if (reg != null) {
            double cx = (reg.getMinimumPoint().x() + reg.getMaximumPoint().x()) / 2.0 + 0.5;
            double cz = (reg.getMinimumPoint().z() + reg.getMaximumPoint().z()) / 2.0 + 0.5;
            return new Location(w, cx, reg.getMinimumPoint().y() + 6.0, cz);
        }
        return w.getSpawnLocation();
    }

    // =========================================================================
    // Refinement Processing & Transferable Export Validation
    // =========================================================================

    public boolean canCraft(Player player, RefinerRecipe recipe) {
        for (ShardRequirement req : recipe.requirements) {
            if (getRequirementProgress(player, req) < req.amount) return false;
        }
        return true;
    }

    public double getRequirementProgress(Player player, ShardRequirement req) {
        return req.purityWeighted ? getPurityCreditsById(player, req.itemId) : countItemById(player, req.itemId);
    }

    public int countItemById(Player player, String targetId) {
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return 0;
        int total = 0;
        for (ItemStack it : player.getInventory().getStorageContents()) {
            if (it == null || it.getType().isAir()) continue;
            if (targetId.equalsIgnoreCase(reg.getItemId(it))) {
                total += it.getAmount();
            }
        }
        return total;
    }

    /**
     * Weighted shard credits scaling sharply with rarer IngredientPurity pulls:
     * Impure (Common) = 1.0x, Standard (Uncommon) = 1.5x, Refined (Rare) = 2.5x,
     * Pure (Epic) = 5.0x, Pristine (Legendary) = 12.0x.
     */
    public double getPurityCreditsById(Player player, String targetId) {
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return 0.0;
        double credits = 0.0;
        for (ItemStack it : player.getInventory().getStorageContents()) {
            if (it == null || it.getType().isAir()) continue;
            if (targetId.equalsIgnoreCase(reg.getItemId(it))) {
                IngredientPurity.Grade g = IngredientPurity.getGrade(it);
                credits += creditPerShard(g) * it.getAmount();
            }
        }
        return credits;
    }

    public @Nullable IngredientPurity.Grade getHighestPurityInBag(Player player, String targetId) {
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return null;
        IngredientPurity.Grade best = null;
        for (ItemStack it : player.getInventory().getStorageContents()) {
            if (it == null || it.getType().isAir()) continue;
            if (targetId.equalsIgnoreCase(reg.getItemId(it))) {
                IngredientPurity.Grade g = IngredientPurity.getGrade(it);
                if (g == null) g = IngredientPurity.Grade.STANDARD;
                if (best == null || g.ordinal() > best.ordinal()) best = g;
            }
        }
        return best;
    }

    private static double creditPerShard(@Nullable IngredientPurity.Grade g) {
        if (g == null) return 1.0;
        return switch (g) {
            case PRISTINE -> 12.0;
            case PURE -> 5.0;
            case REFINED -> 2.5;
            case STANDARD -> 1.5;
            case IMPURE -> 1.0;
        };
    }

    public double getChamberUnlockCost(int nextChamberNumber) {
        return switch (nextChamberNumber) {
            case 2 -> 150_000.0;
            case 3 -> 500_000.0;
            case 4 -> 1_500_000.0;
            case 5 -> 4_000_000.0;
            default -> 0.0;
        };
    }

    public synchronized boolean unlockNextChamber(Player player) {
        if (player == null) return false;
        PlayerRefinerProfile prof = getProfile(player.getUniqueId());
        if (prof.unlockedChambers >= MAX_CHAMBERS) {
            DCMessage.sendInfo(player, "All &#FFFFFF" + MAX_CHAMBERS + " &#BAE6FDRefiner Chambers are already unlocked!");
            return false;
        }
        int nextNum = prof.unlockedChambers + 1;
        double cost = getChamberUnlockCost(nextNum);
        var fm = plugin.getForgeManager();
        if (cost > 0 && fm != null) {
            if (!fm.hasCoinBalance(player, cost)) {
                DCMessage.sendError(player, "Unlocking Chamber &#FFFFFF#" + nextNum + " &#FCA5A5costs &#FFFFFF$"
                        + dc.dcessentials.modules.forge.ForgeManager.formatCoins(cost) + "&#FCA5A5.");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
                return false;
            }
            if (!fm.withdrawCoins(player, cost)) {
                DCMessage.sendError(player, "Coin withdrawal failed while unlocking Chamber &#FFFFFF#" + nextNum + "&#FCA5A5.");
                return false;
            }
        }
        prof.unlockedChambers = nextNum;
        save();
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.35f);
        DCMessage.sendGeneral(player, "Unlocked Monument Refiner Chamber &#FFFFFF#" + nextNum
                + "&#0CBF93! You can now refine up to &#FFFFFF" + nextNum + "/" + MAX_CHAMBERS + " &#0CBF93batches simultaneously.");
        return true;
    }

    public synchronized boolean startRefinement(Player player, RefinerRecipe recipe) {
        return startRefinement(player, recipe, -1);
    }

    public synchronized boolean startRefinement(Player player, RefinerRecipe recipe, int preferredBay) {
        if (player == null || recipe == null) return false;
        PlayerRefinerProfile prof = getProfile(player.getUniqueId());
        Integer bay = (preferredBay >= 0 && preferredBay < prof.unlockedChambers && !prof.chambers.containsKey(preferredBay))
                ? preferredBay
                : prof.findFirstIdleChamber();
        if (bay == null) {
            DCMessage.sendWarning(player, "All unlocked Refiner Chambers (&#FFFFFF" + prof.unlockedChambers
                    + "/" + MAX_CHAMBERS + "&#FDE047) are occupied! Unlock more or wait for a chamber to finish.");
            return false;
        }
        if (!canCraft(player, recipe)) {
            DCMessage.sendError(player, "Insufficient Crystal Shards or Exports for &#FFFFFF" + recipe.title + "&#FCA5A5!");
            return false;
        }

        double puritySum = 0.0;
        int purityCount = 0;
        List<ItemStack> takenSnapshot = new ArrayList<>();
        for (ShardRequirement req : recipe.requirements) {
            double[] consumedStats = req.purityWeighted
                    ? consumeShardsWithPurity(player, req.itemId, req.amount, takenSnapshot)
                    : consumeExactItems(player, req.itemId, req.amount, takenSnapshot);
            if (req.purityWeighted) {
                puritySum += consumedStats[0];
                purityCount += (int) consumedStats[1];
            }
        }
        player.updateInventory();

        double avgPurity = purityCount > 0 ? (puritySum / purityCount) : 35.0;
        double refinement = readStat(player, ItemStat.REFINEMENT);

        double timeMult = 1.0 - Math.min(0.50, (avgPurity / 240.0) + (refinement / 160.0));
        long durationMs = Math.max(4000L, Math.round(recipe.baseSeconds * 1000.0 * timeMult));

        int yield = recipe.baseOutputAmount;
        boolean guaranteedPurityBonus = avgPurity >= 88.0;
        double bonusChance = Math.min(0.65, (avgPurity / 120.0) * 0.35 + (refinement / 120.0) * 0.35);
        boolean procBonus = guaranteedPurityBonus || ThreadLocalRandom.current().nextDouble() < bonusChance;
        int bonusAmt = procBonus ? Math.max(1, recipe.baseOutputAmount / 4) : 0;
        yield += bonusAmt;

        long now = System.currentTimeMillis();
        ActiveRefinerJob job = new ActiveRefinerJob(
                bay, recipe.id, recipe.outputItemId, yield,
                now, now + durationMs, durationMs, 0L, procBonus
        );
        prof.chambers.put(bay, job);
        prof.lastRecipeId = recipe.id;
        jobRefundSnapshots.put(player.getUniqueId() + ":" + bay, takenSnapshot);
        save();

        playMonumentCascade();
        DCMessage.sendGeneral(player, "Chamber #" + (bay + 1) + " Ignited! Refining &#FFFFFF" + yield + "x " + recipe.title
                + " &#0CBF93(" + (durationMs / 1000) + "s" + (procBonus ? ", &#FFD700+" + bonusAmt + " Purity Overclock!&#0CBF93" : "") + ").");
        return true;
    }

    public synchronized int fillChambersWithRecipe(Player player, RefinerRecipe recipe) {
        if (player == null || recipe == null) return 0;
        PlayerRefinerProfile prof = getProfile(player.getUniqueId());
        int started = 0;
        while (prof.findFirstIdleChamber() != null && canCraft(player, recipe)) {
            if (!startRefinement(player, recipe, -1)) break;
            started++;
        }
        if (started == 0 && prof.findFirstIdleChamber() == null) {
            DCMessage.sendWarning(player, "No idle Refiner Chambers left to fill!");
        } else if (started == 0) {
            DCMessage.sendError(player, "Not enough shards/items for &#FFFFFF" + recipe.title + "&#FCA5A5!");
        } else if (started > 1) {
            DCMessage.sendGeneral(player, "Batch Queued &#FFFFFF" + started + "x &#0CBF93Monument Chambers with &#FFFFFF" + recipe.title + "&#0CBF93!");
        }
        return started;
    }

    public synchronized boolean claimChamber(Player player, int bayIndex) {
        PlayerRefinerProfile prof = getProfile(player.getUniqueId());
        ActiveRefinerJob job = prof.chambers.get(bayIndex);
        if (job == null) return false;
        if (!job.isComplete()) {
            DCMessage.sendInfo(player, "Chamber #" + (bayIndex + 1) + " finishes in &#FFFFFF" + job.remainingSeconds() + "s&#BAE6FD.");
            return false;
        }

        ItemStack result = createExportableStack(job.outputItemId, job.outputAmount);
        if (result == null) {
            DCMessage.sendError(player, "Could not resolve refined item &#FFFFFF" + job.outputItemId + "&#FCA5A5.");
            return false;
        }

        prof.chambers.remove(bayIndex);
        prof.totalRefined += job.outputAmount;
        jobRefundSnapshots.remove(player.getUniqueId() + ":" + bayIndex);
        save();

        Map<Integer, ItemStack> overflow = player.getInventory().addItem(result);
        overflow.values().forEach(rem -> player.getWorld().dropItemNaturally(player.getLocation(), rem));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.75f, 1.35f);
        DCMessage.sendGeneral(player, "Chamber #" + (bayIndex + 1) + " Collected &#FFFFFF" + job.outputAmount
                + "x &#0CBF93Refined Export! Deposit at the &#38BDF8Transfer Machine &#0CBF93to send home.");
        if (DCCosmetics.getInstance() != null && DCCosmetics.getInstance().getStoryDialogueRouter() != null) {
            DCCosmetics.getInstance().getStoryDialogueRouter().recordObjectiveProgress(
                    player, dc.dcessentials.modules.npc.model.StageActionType.ABYSSAL_REFINE_TRANSFER, job.outputItemId, 1);
        }
        return true;
    }

    public synchronized int claimAllCompletedJobs(Player player) {
        PlayerRefinerProfile prof = getProfile(player.getUniqueId());
        int claimed = 0;
        for (Integer bay : new ArrayList<>(prof.chambers.keySet())) {
            ActiveRefinerJob job = prof.chambers.get(bay);
            if (job != null && job.isComplete() && claimChamber(player, bay)) {
                claimed++;
            }
        }
        return claimed;
    }

    public synchronized boolean claimCompletedJob(Player player) {
        return claimAllCompletedJobs(player) > 0;
    }

    public synchronized boolean cancelChamber(Player player, int bayIndex) {
        PlayerRefinerProfile prof = getProfile(player.getUniqueId());
        ActiveRefinerJob job = prof.chambers.get(bayIndex);
        if (job == null) return false;
        if (job.isComplete()) return claimChamber(player, bayIndex);

        prof.chambers.remove(bayIndex);
        List<ItemStack> snap = jobRefundSnapshots.remove(player.getUniqueId() + ":" + bayIndex);
        if (snap != null && !snap.isEmpty()) {
            for (ItemStack it : snap) {
                Map<Integer, ItemStack> over = player.getInventory().addItem(it.clone());
                over.values().forEach(r -> player.getWorld().dropItemNaturally(player.getLocation(), r));
            }
        } else {
            RefinerRecipe rec = RefinerRecipe.fromId(job.recipeId);
            if (rec != null) {
                ItemModule mod = plugin.getItemModule();
                ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
                if (reg != null) {
                    for (ShardRequirement req : rec.requirements) {
                        ItemStack fallback = req.purityWeighted
                                ? reg.createItemStack(req.itemId, req.amount, IngredientPurity.Grade.IMPURE)
                                : createExportableStack(req.itemId, req.amount);
                        if (fallback != null && !fallback.getType().isAir()) {
                            Map<Integer, ItemStack> over = player.getInventory().addItem(fallback);
                            over.values().forEach(r -> player.getWorld().dropItemNaturally(player.getLocation(), r));
                        }
                    }
                }
            }
        }
        save();
        player.playSound(player.getLocation(), Sound.BLOCK_LAVA_EXTINGUISH, 0.7f, 1.0f);
        DCMessage.sendInfo(player, "Cancelled Chamber #" + (bayIndex + 1) + "&#BAE6FD and refunded consumed shards.");
        return true;
    }

    public synchronized boolean applyBooster(Player player, int bayIndex, RefinerBooster booster) {
        PlayerRefinerProfile prof = getProfile(player.getUniqueId());
        ActiveRefinerJob job = prof.chambers.get(bayIndex);
        if (job == null || job.isComplete()) return false;

        long maxBoostMs = Math.round(job.totalDurationMs * 0.75);
        long room = Math.max(0L, maxBoostMs - job.fuelUsedMs);
        if (room <= 0L) {
            DCMessage.sendWarning(player, "Chamber #" + (bayIndex + 1) + " has reached the &#FFFFFF75% &#FDE047Overclock cap!");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.85f);
            return false;
        }

        if (booster.energyCost > 0) {
            var teleMgr = plugin.getTeleportationManager();
            if (teleMgr == null) return false;
            var ksProf = teleMgr.getProfile(player);
            if (ksProf.usableEnergy() < booster.energyCost || !ksProf.consumeEnergy(booster.energyCost)) {
                DCMessage.sendError(player, "Need at least &#FFFFFF" + booster.energyCost + " &#FCA5A5Keystone Energy!");
                return false;
            }
        } else if (booster.itemId != null && booster.itemCount > 0) {
            if (countItemById(player, booster.itemId) < booster.itemCount) {
                DCMessage.sendError(player, "Need &#FFFFFF" + booster.itemCount + "x " + booster.title + " &#FCA5A5catalyst item in bag!");
                return false;
            }
            consumeExactItems(player, booster.itemId, booster.itemCount, new ArrayList<>());
            player.updateInventory();
        }

        long shave = Math.min(room, Math.round(job.totalDurationMs * booster.shaveFraction));
        job.fuelUsedMs += shave;
        job.finishesAtMs = Math.max(System.currentTimeMillis(), job.finishesAtMs - shave);
        save();

        player.playSound(player.getLocation(), Sound.ITEM_FIRECHARGE_USE, 0.85f, 1.25f);
        if (job.isComplete()) {
            DCMessage.sendGeneral(player, "Chamber #" + (bayIndex + 1) + " Overclocked to completion via &#FFFFFF" + booster.title + "&#0CBF93!");
        } else {
            DCMessage.sendInfo(player, "Shaved &#FFFFFF" + (shave / 1000L) + "s &#BAE6FDfrom Chamber #" + (bayIndex + 1) + "!");
        }
        return true;
    }

    public int countBoosterStock(Player player, RefinerBooster booster) {
        if (booster.energyCost > 0) {
            var teleMgr = plugin.getTeleportationManager();
            if (teleMgr == null) return 0;
            return teleMgr.getProfile(player).usableEnergy();
        }
        return booster.itemId != null ? countItemById(player, booster.itemId) : 0;
    }

    private @Nullable ItemStack createExportableStack(String id, int amount) {
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return null;
        ItemStack stack = reg.createItemStack(id, amount);
        if (stack != null && !stack.getType().isAir()) {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                meta.getPersistentDataContainer().set(AbyssalConfig.TRANSFERABLE_KEY, PersistentDataType.BYTE, (byte) 1);
                stack.setItemMeta(meta);
            }
        }
        return stack;
    }

    private double[] consumeShardsWithPurity(Player player, String itemId, int creditsNeeded, List<ItemStack> refundSink) {
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return new double[]{0.0, 0.0};

        double remainingCredits = creditsNeeded;
        double purityTotal = 0.0;
        int counted = 0;

        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remainingCredits > 0.01; i++) {
            ItemStack it = contents[i];
            if (it == null || it.getType().isAir()) continue;
            if (!itemId.equalsIgnoreCase(reg.getItemId(it))) continue;

            IngredientPurity.Grade grade = IngredientPurity.getGrade(it);
            double pct = grade != null ? grade.getPercent() : 45.0;
            double perShardCredit = creditPerShard(grade);
            int maxNeedThisStack = (int) Math.ceil(remainingCredits / perShardCredit);
            int take = Math.min(maxNeedThisStack, it.getAmount());

            ItemStack took = it.clone();
            took.setAmount(take);
            refundSink.add(took);

            purityTotal += pct * take;
            counted += take;
            remainingCredits -= take * perShardCredit;

            if (it.getAmount() <= take) {
                contents[i] = null;
            } else {
                it.setAmount(it.getAmount() - take);
            }
        }
        player.getInventory().setStorageContents(contents);
        return new double[]{purityTotal, counted};
    }

    private double[] consumeExactItems(Player player, String itemId, int countNeeded, List<ItemStack> refundSink) {
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return new double[]{0.0, 0.0};

        int rem = countNeeded;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && rem > 0; i++) {
            ItemStack it = contents[i];
            if (it == null || it.getType().isAir()) continue;
            if (!itemId.equalsIgnoreCase(reg.getItemId(it))) continue;
            int take = Math.min(rem, it.getAmount());
            ItemStack took = it.clone();
            took.setAmount(take);
            refundSink.add(took);
            rem -= take;
            if (it.getAmount() <= take) {
                contents[i] = null;
            } else {
                it.setAmount(it.getAmount() - take);
            }
        }
        player.getInventory().setStorageContents(contents);
        return new double[]{0.0, 0.0};
    }

    private double readStat(Player player, ItemStat stat) {
        ItemModule mod = plugin.getItemModule();
        if (mod == null || mod.getStatAggregator() == null) return 0.0;
        var snap = mod.getStatAggregator().getSnapshot(player);
        return snap != null ? snap.get(stat) : 0.0;
    }

    // =========================================================================
    // Interact Routing & Ambient Anchor Shimmers
    // =========================================================================

    public boolean isNearAnchor(@Nullable Location anchor, @Nullable Location hitLoc) {
        if (anchor == null || hitLoc == null || anchor.getWorld() == null || hitLoc.getWorld() == null) return false;
        if (!anchor.getWorld().getName().equalsIgnoreCase(hitLoc.getWorld().getName())) return false;
        double dx = anchor.getX() - hitLoc.getX();
        double dz = anchor.getZ() - hitLoc.getZ();
        double dy = anchor.getY() - hitLoc.getY();
        return (dx * dx + dz * dz) <= 2.75 * 2.75 && Math.abs(dy) <= 3.5;
    }

    public boolean isPlayerAimingAtAnchor(Player player, @Nullable Location anchor) {
        if (player == null || anchor == null || anchor.getWorld() == null) return false;
        if (!anchor.getWorld().getName().equalsIgnoreCase(player.getWorld().getName())) return false;
        Location eye = player.getEyeLocation();
        if (eye.distanceSquared(anchor) > 5.5 * 5.5) return false;
        org.bukkit.util.Vector toAnchor = anchor.clone().add(0, 0.8, 0).toVector().subtract(eye.toVector()).normalize();
        return eye.getDirection().normalize().dot(toAnchor) >= 0.82;
    }

    private void tickAnchorHalos() {
        spawnAnchorHalo(getRefinerAnchor(), MONUMENT_CYAN, Particle.END_ROD);
        spawnAnchorHalo(getTransferAnchor(), MONUMENT_VIOLET, Particle.PORTAL);
        spawnAnchorHalo(getRealTerminalAnchor(), MONUMENT_CYAN, Particle.END_ROD);
        syncHolograms();
    }

    private void syncHolograms() {
        activeHolograms.removeIf(td -> !td.isValid());
        ensureHologram("refiner", getRefinerAnchor(),
                "&#38BDF8&l⬡ Crystal Refiner\n&7Right-Click to Refine Shards");
        ensureHologram("transfer", getTransferAnchor(),
                "&#C084FC&l✦ Rift Transfer Gate\n&7Right-Click to Export to Stash");
        ensureHologram("real_terminal", getRealTerminalAnchor(),
                "&#55FF55&l✦ Abyssal Claim Terminal\n&7Right-Click to Collect Stash");
    }

    private void ensureHologram(String key, @Nullable Location anchor, String text) {
        if (anchor == null || anchor.getWorld() == null || !anchor.getChunk().isLoaded()) return;
        Location holoLoc = anchor.clone().add(0, 2.05, 0);
        for (org.bukkit.entity.TextDisplay td : activeHolograms) {
            if (td.isValid() && td.getWorld().getName().equalsIgnoreCase(holoLoc.getWorld().getName())
                    && td.getLocation().distanceSquared(holoLoc) < 0.25) {
                return;
            }
        }
        try {
            org.bukkit.entity.TextDisplay td = holoLoc.getWorld().spawn(holoLoc, org.bukkit.entity.TextDisplay.class, disp -> {
                disp.setPersistent(false);
                disp.setBillboard(Display.Billboard.CENTER);
                disp.setBrightness(new Display.Brightness(15, 15));
                disp.setShadowed(true);
                disp.setSeeThrough(false);
                disp.setViewRange(36.0f);
                disp.setBackgroundColor(Color.fromARGB(130, 14, 12, 28));
                disp.text(dc.dcessentials.core.util.ColorUtil.toComponent(text));
            });
            activeHolograms.add(td);
        } catch (Throwable ignored) {}
    }

    private void cleanupHolograms() {
        for (org.bukkit.entity.TextDisplay td : activeHolograms) {
            if (td.isValid()) td.remove();
        }
        activeHolograms.clear();
    }

    private static void spawnAnchorHalo(@Nullable Location loc, Particle.DustOptions dust, Particle accent) {
        if (loc == null || loc.getWorld() == null || !loc.getChunk().isLoaded()) return;
        for (Player p : loc.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(loc) <= 44.0 * 44.0) {
                Location fx = loc.clone().add(0, 0.85, 0);
                loc.getWorld().spawnParticle(Particle.DUST, fx, 3, 0.35, 0.45, 0.35, 0.0, dust);
                loc.getWorld().spawnParticle(accent, fx, 2, 0.25, 0.4, 0.25, 0.01);
                break;
            }
        }
    }
}
