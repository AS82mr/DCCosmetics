package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.core.util.PluginPaths;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemRegistry;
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
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Interactive Nightclub LED Dance Floor Engine ({@code Events/casino_dancefloor.yml}).
 * Manages the physical base + zero-lag packet-animated LED matrix over
 * {@code (115, 130, 283)}..{@code (123, 130, 292)} in {@code lowercity}, interactive footstep/jump
 * shockwave ripples, 4 corner fountain jets, rotating 3D crystal disco ball {@link BlockDisplay},
 * sweeping RGB laser beams, and 8 BPM light-show choreography modes.
 */
public class CasinoDanceFloorService implements Listener, CommandExecutor, TabCompleter {

    public enum FloorMode {
        NEON_SPECTRUM("Neon Spectrum Wave"),
        CLUB_EQUALIZER("Club EQ Bars"),
        HEARTBEAT_VELVET("Velvet Heartbeat"),
        ROULETTE_PINWHEEL("Roulette Pinwheel"),
        STROBE_MATRIX("Strobe Checker Matrix"),
        PLASMA_RIPPLE("Plasma Pulse Rings"),
        STARLIGHT_COSMOS("Starlight Cosmos"),
        LASER_OVERDRIVE("Laser Overdrive Rush");

        private final String displayName;
        FloorMode(String displayName) { this.displayName = displayName; }
        public String displayName() { return displayName; }

        public FloorMode nextRegular() {
            FloorMode[] vals = values();
            int nextIdx = (this.ordinal() + 1) % (vals.length - 1); // exclude LASER_OVERDRIVE from slow rotation
            return vals[nextIdx];
        }

        public static @Nullable FloorMode fromString(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            String norm = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
            for (FloorMode m : values()) {
                if (m.name().equals(norm) || m.name().contains(norm)) return m;
            }
            return null;
        }
    }

    private record TileRipple(double x, double z, long startedAtMs, double maxRadius, Color tint) {}

    public static final String TAG_DISCO_DISPLAY = "dce_disco_ball_part";
    public static final String TAG_CLUB_PROP = "dce_club_prop";
    public static final String TAG_SAFE_FIREWORK = "dce_safe_fw";

    private static final class PlacedProp {
        final UUID propId;
        final String itemId;
        final String worldName;
        final double x;
        final double y;
        final double z;
        final float yaw;
        final @Nullable UUID ownerUuid;
        final String ownerName;
        boolean active;
        ItemDisplay displayEnt;
        Interaction hitboxEnt;
        long lastAutoAtMs;
        long lastManualAtMs;
        long nextDropAtMs;

        PlacedProp(UUID propId, String itemId, String worldName, double x, double y, double z,
                   float yaw, @Nullable UUID ownerUuid, String ownerName, boolean active) {
            this.propId = propId;
            this.itemId = itemId;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.ownerUuid = ownerUuid;
            this.ownerName = ownerName != null ? ownerName : "Staff";
            this.active = active;
            this.lastAutoAtMs = 0L;
            this.lastManualAtMs = 0L;
            this.nextDropAtMs = System.currentTimeMillis() + 8_000L;
        }
    }

    private final DCCosmetics plugin;
    private final File configFile;
    private final NamespacedKey propIdKey;
    private FileConfiguration config;

    // Region & Settings
    private boolean enabled = true;
    private String worldName = "lowercity";
    private int minX = 115;
    private int maxX = 123;
    private int floorY = 130;
    private int minZ = 283;
    private int maxZ = 292;
    private int autoCycleSeconds = 16;
    private boolean discoBallEnabled = true;
    private boolean laserBeamsEnabled = true;
    private double discoBallHeightOffset = 4.6;

    private FloorMode currentMode = FloorMode.NEON_SPECTRUM;
    private boolean autoCycle = true;
    private long lastModeSwitchAtMs = System.currentTimeMillis();
    private long overdriveUntilMs = 0L;
    private volatile long lastBassDropAtMs = 0L;

    // Cached BlockData palette (created once -> zero allocations inside 10Hz frame loop)
    private BlockData[] spectrumPalette;
    private BlockData darkBase;
    private BlockData seaLantern;
    private BlockData pearlescentFrog;
    private BlockData ochreFrog;
    private BlockData verdantFrog;
    private BlockData amethyst;
    private BlockData cryingObsidian;
    private BlockData goldBlock;
    private BlockData diamondBlock;
    private BlockData redstoneBlock;
    private BlockData magentaConcrete;
    private BlockData pinkGlass;
    private BlockData sculk;
    private BlockData redstoneLampLit;

    // Runtime state
    private BukkitTask tickTask;
    private long tickCount = 0L;
    private double resolvedBallY = -1.0;
    private final List<BlockDisplay> ballDisplays = new ArrayList<>();
    private final List<TileRipple> activeRipples = Collections.synchronizedList(new ArrayList<>());
    private final Map<Long, Long> stepGlowUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> playerAirborneOnFloor = new ConcurrentHashMap<>();
    private final Set<UUID> viewersWithLedView = ConcurrentHashMap.newKeySet();
    private record FurnitureDisplaySpec(float scale, double customY, boolean glow) {}
    private final Map<String, FurnitureDisplaySpec> myFurnitureSpecs = new ConcurrentHashMap<>();

    private final double[] eqColumnHeights = new double[16];
    private final double[] eqPeakHold = new double[16];
    private final Map<UUID, PlacedProp> placedProps = new ConcurrentHashMap<>();
    private final Random rng = new Random();

    public CasinoDanceFloorService(DCCosmetics plugin) {
        this.plugin = plugin;
        this.configFile = PluginPaths.resolveConfigFile(plugin.getDataFolder(), PluginPaths.DIR_EVENTS, "casino_dancefloor.yml");
        this.propIdKey = new NamespacedKey(plugin, "dce_club_prop_id");
        initPalette();
    }

    private void initPalette() {
        darkBase = Material.BLACK_CONCRETE.createBlockData();
        seaLantern = Material.SEA_LANTERN.createBlockData();
        pearlescentFrog = Material.PEARLESCENT_FROGLIGHT.createBlockData();
        ochreFrog = Material.OCHRE_FROGLIGHT.createBlockData();
        verdantFrog = Material.VERDANT_FROGLIGHT.createBlockData();
        amethyst = Material.AMETHYST_BLOCK.createBlockData();
        cryingObsidian = Material.CRYING_OBSIDIAN.createBlockData();
        goldBlock = Material.GOLD_BLOCK.createBlockData();
        diamondBlock = Material.DIAMOND_BLOCK.createBlockData();
        redstoneBlock = Material.REDSTONE_BLOCK.createBlockData();
        magentaConcrete = Material.MAGENTA_CONCRETE.createBlockData();
        pinkGlass = Material.PINK_STAINED_GLASS.createBlockData();
        sculk = Material.SCULK.createBlockData();
        BlockData lamp = Material.REDSTONE_LAMP.createBlockData();
        if (lamp instanceof org.bukkit.block.data.Lightable lit) {
            lit.setLit(true);
        }
        redstoneLampLit = lamp;

        spectrumPalette = new BlockData[] {
                Material.MAGENTA_CONCRETE.createBlockData(),
                Material.PURPLE_CONCRETE.createBlockData(),
                Material.LIGHT_BLUE_CONCRETE.createBlockData(),
                Material.CYAN_CONCRETE.createBlockData(),
                Material.LIME_CONCRETE.createBlockData(),
                Material.YELLOW_CONCRETE.createBlockData(),
                Material.ORANGE_CONCRETE.createBlockData(),
                Material.PINK_CONCRETE.createBlockData(),
                pearlescentFrog,
                seaLantern
        };
    }

    public void init() {
        loadConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        purgeOrphanDisplays();
        purgeOrphanPropEntities();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            ensureFloorBaseIfLoaded();
            spawnOrSyncDiscoBall();
            spawnOrSyncPropEntities();
        }, 25L);

        if (tickTask != null) tickTask.cancel();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickFloor, 2L, 2L); // 10Hz silky-smooth LED matrix + 3D disco ball + club stage gear
        plugin.getLogger().info("[CasinoDanceFloor] Initialized LED dance floor ("
                + minX + "," + floorY + "," + minZ + ") -> (" + maxX + "," + floorY + "," + maxZ + ") in " + worldName
                + " with " + placedProps.size() + " placed club prop(s).");
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        restoreAllViewersToRealBase();
        removeDiscoBall();
        removeAllPropEntities();
        purgeOrphanDisplays();
        purgeOrphanPropEntities();
        HandlerList.unregisterAll(this);
        activeRipples.clear();
        stepGlowUntil.clear();
        playerAirborneOnFloor.clear();
    }

    public void loadConfig() {
        if (!configFile.exists()) {
            writeDefaultConfig();
        }
        config = YamlConfiguration.loadConfiguration(configFile);
        enabled = config.getBoolean("settings.enabled", true);
        worldName = config.getString("settings.world", "lowercity");
        minX = Math.min(config.getInt("region.min-x", 115), config.getInt("region.max-x", 123));
        maxX = Math.max(config.getInt("region.min-x", 115), config.getInt("region.max-x", 123));
        floorY = config.getInt("region.y", 130);
        minZ = Math.min(config.getInt("region.min-z", 283), config.getInt("region.max-z", 292));
        maxZ = Math.max(config.getInt("region.min-z", 283), config.getInt("region.max-z", 292));
        autoCycleSeconds = Math.max(6, config.getInt("settings.auto-cycle-seconds", 16));
        discoBallEnabled = config.getBoolean("settings.disco-ball-enabled", true);
        laserBeamsEnabled = config.getBoolean("settings.laser-beams-enabled", true);
        discoBallHeightOffset = Math.max(2.6, Math.min(8.0, config.getDouble("settings.disco-ball-height-offset", 4.6)));
        autoCycle = config.getBoolean("settings.auto-cycle", true);
        FloorMode parsed = FloorMode.fromString(config.getString("settings.default-mode", "NEON_SPECTRUM"));
        if (parsed != null) currentMode = parsed;

        removeAllPropEntities();
        placedProps.clear();
        Set<String> validAutoIds = Set.of(
                "club_smoke_machine",
                "club_pyro_mortar",
                "club_music_deck",
                "club_bass_cannon",
                "club_laser_prism"
        );
        boolean prunedLegacy = false;
        ConfigurationSection propSec = config.getConfigurationSection("placed-props");
        if (propSec != null) {
            for (String key : propSec.getKeys(false)) {
                ConfigurationSection ps = propSec.getConfigurationSection(key);
                if (ps == null) continue;
                try {
                    UUID pid = UUID.fromString(key);
                    String itemId = ps.getString("item_id");
                    String wName = ps.getString("world", worldName);
                    if (itemId == null || itemId.isBlank() || wName == null) continue;
                    String normId = itemId.toLowerCase(Locale.ROOT);
                    // Only load valid autonomous CASINO props or custom non-legacy CASINO props
                    if (normId.startsWith("disco_") || normId.equals("bass_drop_pyro")
                            || normId.equals("vip_firework_launcher") || normId.equals("prism_disco_wand")
                            || normId.equals("confetti_champagne_popper") || normId.equals("dj_hypedrop_controller")) {
                        prunedLegacy = true;
                        continue;
                    }
                    double px = ps.getDouble("x");
                    double py = ps.getDouble("y");
                    double pz = ps.getDouble("z");
                    float pyaw = (float) ps.getDouble("yaw", 0.0);
                    UUID ownerId = null;
                    String rawOwner = ps.getString("owner_uuid");
                    if (rawOwner != null && !rawOwner.isBlank()) {
                        try { ownerId = UUID.fromString(rawOwner); } catch (IllegalArgumentException ignored) {}
                    }
                    String ownerName = ps.getString("owner_name", "Staff");
                    boolean act = ps.getBoolean("active", true);
                    placedProps.put(pid, new PlacedProp(pid, itemId, wName, px, py, pz, pyaw, ownerId, ownerName, act));
                } catch (IllegalArgumentException ignored) {}
            }
        }
        if (prunedLegacy) {
            savePlacedProps();
        }
        loadMyFurnitureDisplaySpecs();
        if (Bukkit.isPrimaryThread()) {
            removeAllPropEntities();
            spawnOrSyncPropEntities();
        }
    }

    private void writeDefaultConfig() {
        configFile.getParentFile().mkdirs();
        YamlConfiguration def = new YamlConfiguration();
        def.set("settings.enabled", true);
        def.set("settings.world", worldName);
        def.set("settings.auto-cycle", true);
        def.set("settings.auto-cycle-seconds", 16);
        def.set("settings.default-mode", "NEON_SPECTRUM");
        def.set("settings.disco-ball-enabled", true);
        def.set("settings.laser-beams-enabled", true);
        def.set("settings.disco-ball-height-offset", 4.6);
        def.set("region.min-x", 115);
        def.set("region.max-x", 123);
        def.set("region.y", 130);
        def.set("region.min-z", 283);
        def.set("region.max-z", 292);
        try {
            def.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoDanceFloor] Failed saving Events/casino_dancefloor.yml: " + e.getMessage());
        }
    }

    public int ensureFloorBaseIfLoaded() {
        World w = Bukkit.getWorld(worldName);
        if (w == null || !isFloorLoaded(w)) return 0;
        int placed = 0;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                Block b = w.getBlockAt(x, floorY, z);
                Material t = b.getType();
                if (t == Material.AIR || t == Material.CAVE_AIR || t == Material.VOID_AIR || !t.isSolid()) {
                    b.setBlockData(darkBase, false);
                    placed++;
                }
            }
        }
        return placed;
    }

    public int rebuildFloorBaseSolid() {
        World w = Bukkit.getWorld(worldName);
        if (w == null || !isFloorLoaded(w)) return 0;
        int count = 0;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                boolean border = (x == minX || x == maxX || z == minZ || z == maxZ);
                BlockData bd = border ? cryingObsidian : darkBase;
                w.getBlockAt(x, floorY, z).setBlockData(bd, false);
                count++;
            }
        }
        return count;
    }

    private boolean isFloorLoaded(World w) {
        return w.isChunkLoaded(minX >> 4, minZ >> 4) && w.isChunkLoaded(maxX >> 4, maxZ >> 4);
    }

    public boolean isNearFloor(@Nullable Location loc, double radius) {
        if (loc == null || loc.getWorld() == null || !loc.getWorld().getName().equalsIgnoreCase(worldName)) return false;
        double cx = (minX + maxX + 1) * 0.5;
        double cz = (minZ + maxZ + 1) * 0.5;
        double dx = loc.getX() - cx;
        double dz = loc.getZ() - cz;
        return Math.abs(loc.getY() - floorY) <= 10.0 && ((dx * dx) + (dz * dz)) <= (radius * radius);
    }

    public boolean isOnFloor(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null || !loc.getWorld().getName().equalsIgnoreCase(worldName)) return false;
        int bx = loc.getBlockX();
        int bz = loc.getBlockZ();
        return bx >= minX && bx <= maxX && bz >= minZ && bz <= maxZ
                && loc.getY() >= (floorY - 0.5) && loc.getY() <= (floorY + 4.0);
    }

    public FloorMode cycleNextMode() {
        currentMode = currentMode.nextRegular();
        lastModeSwitchAtMs = System.currentTimeMillis();
        return currentMode;
    }

    public void setMode(FloorMode mode, boolean keepManual) {
        if (mode == null) return;
        this.currentMode = mode;
        this.autoCycle = !keepManual;
        this.lastModeSwitchAtMs = System.currentTimeMillis();
    }

    public void triggerOverdriveRush(long durationMs) {
        long until = System.currentTimeMillis() + Math.max(4000L, durationMs);
        if (until > overdriveUntilMs) overdriveUntilMs = until;
        World w = Bukkit.getWorld(worldName);
        if (w != null && isFloorLoaded(w)) {
            double cx = (minX + maxX + 1) * 0.5;
            double cz = (minZ + maxZ + 1) * 0.5;
            spawnRipple(new Location(w, cx, floorY + 1.0, cz), 6.5);
        }
    }

    public void spawnRipple(@Nullable Location center, double maxRadius) {
        if (center == null) return;
        activeRipples.add(new TileRipple(center.getX(), center.getZ(), System.currentTimeMillis(), maxRadius, Color.fromRGB(236, 72, 153)));
        if (activeRipples.size() > 14) {
            activeRipples.remove(0);
        }
    }

    private void tickFloor() {
        tickCount++;
        long now = System.currentTimeMillis();
        tickPlacedProps(now);
        if (!enabled) return;

        World w = Bukkit.getWorld(worldName);
        if (w == null || !isFloorLoaded(w)) return;

        // Collect viewers within 48 blocks
        double cx = (minX + maxX + 1) * 0.5;
        double cz = (minZ + maxZ + 1) * 0.5;
        Location floorCenter = new Location(w, cx, floorY + 0.5, cz);
        List<Player> viewers = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            if (p.isOnline() && p.getLocation().distanceSquared(floorCenter) <= 48.0 * 48.0) {
                viewers.add(p);
            }
        }
        // Clean up viewers who left range
        Set<UUID> currentIds = new HashSet<>(viewers.size());
        for (Player p : viewers) currentIds.add(p.getUniqueId());
        viewersWithLedView.removeIf(uid -> {
            if (!currentIds.contains(uid)) {
                Player left = Bukkit.getPlayer(uid);
                if (left != null && left.isOnline() && left.getWorld().equals(w)) {
                    restoreRealBlocksForPlayer(left, w);
                }
                return true;
            }
            return false;
        });

        if (viewers.isEmpty()) {
            return;
        }

        // Prune expired ripples & footstep tiles
        synchronized (activeRipples) {
            activeRipples.removeIf(r -> (now - r.startedAtMs()) > 1300L);
        }
        stepGlowUntil.entrySet().removeIf(e -> now >= e.getValue());

        // Auto cycle choreography
        boolean inOverdrive = now < overdriveUntilMs;
        if (autoCycle && !inOverdrive && (now - lastModeSwitchAtMs) >= (autoCycleSeconds * 1000L)) {
            currentMode = currentMode.nextRegular();
            lastModeSwitchAtMs = now;
        }
        FloorMode activePattern = inOverdrive ? FloorMode.LASER_OVERDRIVE : currentMode;

        // Update Equalizer bar physics every frame
        if (activePattern == FloorMode.CLUB_EQUALIZER || inOverdrive) {
            int cols = (maxX - minX + 1);
            int rows = (maxZ - minZ + 1);
            for (int c = 0; c < cols; c++) {
                double targetH = 1.5 + ((Math.sin(tickCount * 0.55 + c * 0.85) + 1.0) * 0.5) * (rows - 1.5);
                if (rng.nextInt(100) < 28) targetH = Math.min(rows, targetH + 2.5);
                eqColumnHeights[c] += (targetH - eqColumnHeights[c]) * 0.55;
                if (eqColumnHeights[c] > eqPeakHold[c]) {
                    eqPeakHold[c] = eqColumnHeights[c];
                } else {
                    eqPeakHold[c] = Math.max(0.5, eqPeakHold[c] - 0.18);
                }
            }
        }

        // Track dancer footsteps on floor
        for (Player p : viewers) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            if (isOnFloor(p.getLocation())) {
                long tileKey = packTile(p.getLocation().getBlockX(), p.getLocation().getBlockZ());
                stepGlowUntil.put(tileKey, now + 450L);
                if (tickCount % 4L == 0L) {
                    w.spawnParticle(Particle.NOTE, p.getLocation().clone().add(0, 0.25, 0), 1, 0.15, 0.05, 0.15, 1.0);
                }
            }
        }

        // Build 9x10 LED BlockData frame (zero server chunk edits!)
        Map<Location, BlockData> frame = new LinkedHashMap<>((maxX - minX + 1) * (maxZ - minZ + 1));
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                BlockData bd = computeTileBlock(activePattern, x, z, cx, cz, now);
                frame.put(new Location(w, x, floorY, z), bd);
            }
        }

        for (Player p : viewers) {
            viewersWithLedView.add(p.getUniqueId());
            p.sendMultiBlockChange(frame);
        }

        // Animate 3D Crystal Disco Ball & sweeping laser beams
        if (discoBallEnabled) {
            tickDiscoBallAndLasers(w, cx, cz, now, inOverdrive);
        }
    }

    private BlockData computeTileBlock(FloorMode mode, int x, int z, double cx, double cz, long now) {
        // Check active ripples first for interactive pop!
        synchronized (activeRipples) {
            for (TileRipple r : activeRipples) {
                double elapsed = (now - r.startedAtMs()) / 1000.0;
                double ringR = elapsed * 6.5;
                if (ringR <= r.maxRadius()) {
                    double dist = Math.hypot((x + 0.5) - r.x(), (z + 0.5) - r.z());
                    if (Math.abs(dist - ringR) <= 0.72) {
                        return (ringR % 1.4 < 0.7) ? pearlescentFrog : seaLantern;
                    }
                }
            }
        }

        // Player live boot highlight
        if (stepGlowUntil.containsKey(packTile(x, z))) {
            return ((tickCount / 2L) % 2L == 0L) ? seaLantern : pearlescentFrog;
        }

        int lx = x - minX;
        int lz = z - minZ;
        int width = maxX - minX + 1;
        int depth = maxZ - minZ + 1;

        switch (mode) {
            case NEON_SPECTRUM -> {
                int idx = Math.floorMod((int) (lx + lz + (tickCount / 2L)), spectrumPalette.length);
                return spectrumPalette[idx];
            }
            case CLUB_EQUALIZER -> {
                double h = eqColumnHeights[Math.min(lx, eqColumnHeights.length - 1)];
                double peak = eqPeakHold[Math.min(lx, eqPeakHold.length - 1)];
                int rowFromFront = lz; // 0..9
                if (Math.abs(rowFromFront - peak) < 0.65) return pearlescentFrog;
                if (rowFromFront <= h) {
                    if (rowFromFront >= depth - 2) return magentaConcrete;
                    if (rowFromFront >= depth - 4) return ochreFrog;
                    return verdantFrog;
                }
                return darkBase;
            }
            case HEARTBEAT_VELVET -> {
                double dx = ((x + 0.5) - cx) / (width * 0.42);
                double dz = -((z + 0.5) - cz) / (depth * 0.42);
                // Double beat curve
                long beatPhase = tickCount % 20L;
                double scale = (beatPhase < 3L) ? 1.18 : (beatPhase >= 5L && beatPhase < 8L ? 1.10 : 0.92);
                double sx = dx / scale;
                double sz = dz / scale;
                double eq = Math.pow(sx * sx + sz * sz - 0.65, 3) - (sx * sx * Math.pow(sz, 3) * 1.1);
                if (eq <= 0.0) {
                    if (beatPhase < 3L || (beatPhase >= 5L && beatPhase < 8L)) {
                        return (eq > -0.09) ? pearlescentFrog : redstoneBlock;
                    }
                    return (eq > -0.09) ? pinkGlass : magentaConcrete;
                }
                return ((lx + lz) % 2 == 0) ? darkBase : cryingObsidian;
            }
            case ROULETTE_PINWHEEL -> {
                double angle = Math.atan2((z + 0.5) - cz, (x + 0.5) - cx) + (tickCount * 0.14);
                int arm = Math.floorMod((int) Math.floor((angle / (Math.PI * 2.0)) * 8.0), 8);
                return switch (arm) {
                    case 0, 4 -> seaLantern;
                    case 1, 5 -> magentaConcrete;
                    case 2, 6 -> ochreFrog;
                    default -> darkBase;
                };
            }
            case STROBE_MATRIX -> {
                boolean flip = ((tickCount / 4L) % 2L) == 0L;
                boolean checker = ((lx + lz) % 2 == 0) == flip;
                if (!checker) return darkBase;
                return switch ((int) ((tickCount / 4L) % 3L)) {
                    case 0 -> seaLantern;
                    case 1 -> ochreFrog;
                    default -> amethyst;
                };
            }
            case PLASMA_RIPPLE -> {
                double dist = Math.hypot((x + 0.5) - cx, (z + 0.5) - cz);
                int band = Math.floorMod((int) Math.floor(dist - (tickCount * 0.45)), 6);
                return switch (band) {
                    case 0 -> seaLantern;
                    case 1 -> diamondBlock;
                    case 2 -> amethyst;
                    case 3 -> magentaConcrete;
                    case 4 -> ochreFrog;
                    default -> darkBase;
                };
            }
            case STARLIGHT_COSMOS -> {
                long hash = (x * 73856093L) ^ (z * 19349663L) ^ ((tickCount / 5L) * 83492791L);
                int r = (int) (Math.abs(hash) % 29L);
                if (r == 0) return seaLantern;
                if (r == 1) return goldBlock;
                if (r == 2) return pearlescentFrog;
                if (r <= 5) return amethyst;
                return ((lx + lz) % 2 == 0) ? sculk : cryingObsidian;
            }
            case LASER_OVERDRIVE -> {
                long beat = tickCount % 4L;
                boolean border = (x == minX || x == maxX || z == minZ || z == maxZ);
                if (border) {
                    return (beat < 2L) ? goldBlock : seaLantern;
                }
                int diag = Math.floorMod((int) (lx - lz + tickCount), 6);
                return switch (diag) {
                    case 0 -> redstoneLampLit;
                    case 1 -> goldBlock;
                    case 2 -> pearlescentFrog;
                    case 3 -> diamondBlock;
                    case 4 -> magentaConcrete;
                    default -> ochreFrog;
                };
            }
        }
        return darkBase;
    }

    private void tickDiscoBallAndLasers(World w, double cx, double cz, long now, boolean overdrive) {
        if (ballDisplays.isEmpty() || ballDisplays.stream().anyMatch(bd -> bd == null || !bd.isValid())) {
            spawnOrSyncDiscoBall();
        }
        if (resolvedBallY <= floorY) return;

        float spin = (float) ((tickCount * 0.14) % (Math.PI * 2.0));
        float counterSpin = -spin * 0.7f;
        for (int i = 0; i < ballDisplays.size(); i++) {
            BlockDisplay bd = ballDisplays.get(i);
            if (bd == null || !bd.isValid()) continue;
            Quaternionf rot = new Quaternionf().rotateY(i % 2 == 0 ? spin : counterSpin);
            if (i > 0) rot.rotateX(0.45f).rotateZ(0.35f * (i % 3));
            float s = (i == 0) ? 0.62f : 0.74f;
            Transformation tr = new Transformation(
                    new Vector3f(-s * 0.5f, -s * 0.5f, -s * 0.5f),
                    rot,
                    new Vector3f(s, s, s),
                    new Quaternionf()
            );
            bd.setInterpolationDelay(0);
            bd.setInterpolationDuration(2);
            bd.setTransformation(tr);
        }

        if (!laserBeamsEnabled) return;

        Location origin = new Location(w, cx, resolvedBallY - 0.15, cz);
        Color[] laserCols = {
                Color.fromRGB(236, 72, 153),
                Color.fromRGB(56, 189, 248),
                Color.fromRGB(250, 204, 21),
                Color.fromRGB(168, 85, 247),
                Color.fromRGB(52, 211, 153),
                Color.fromRGB(244, 63, 94)
        };
        int beamCount = overdrive ? 6 : 4;
        for (int b = 0; b < beamCount; b++) {
            double ang = (tickCount * 0.11) + b * (Math.PI * 2.0 / beamCount);
            double sweepR = 2.6 + Math.sin(tickCount * 0.16 + b) * 1.4;
            Location target = new Location(w, cx + Math.cos(ang) * sweepR, floorY + 1.05, cz + Math.sin(ang) * sweepR);
            org.bukkit.util.Vector step = target.toVector().subtract(origin.toVector());
            int samples = overdrive ? 10 : 7;
            step.multiply(1.0 / samples);
            Color col = laserCols[b % laserCols.length];
            for (int s = 1; s <= samples; s++) {
                Location pt = origin.clone().add(step.clone().multiply(s));
                w.spawnParticle(Particle.DUST, pt, 1, 0, 0, 0, new Particle.DustOptions(col, 0.9f));
            }
            if (tickCount % 2L == 0L) {
                w.spawnParticle(Particle.END_ROD, target, 1, 0.05, 0.02, 0.05, 0.01);
            }
        }

        // Corner stage fountain jets during Overdrive rush
        if (overdrive && tickCount % 3L == 0L) {
            double[][] corners = {
                    {minX + 0.5, minZ + 0.5},
                    {maxX + 0.5, minZ + 0.5},
                    {minX + 0.5, maxZ + 0.5},
                    {maxX + 0.5, maxZ + 0.5}
            };
            for (double[] c : corners) {
                w.spawnParticle(Particle.END_ROD, new Location(w, c[0], floorY + 1.15, c[1]), 2, 0.08, 0.6, 0.08, 0.08);
            }
        }
    }

    private void spawnOrSyncDiscoBall() {
        removeDiscoBall();
        World w = Bukkit.getWorld(worldName);
        if (w == null || !discoBallEnabled || !isFloorLoaded(w)) return;

        double cx = (minX + maxX + 1) * 0.5;
        double cz = (minZ + maxZ + 1) * 0.5;
        int checkX = (int) Math.floor(cx);
        int checkZ = (int) Math.floor(cz);

        // Find highest unobstructed height up to desired offset so disco ball never clips ceiling
        int maxClearY = floorY + 2;
        int desiredTop = (int) Math.floor(floorY + discoBallHeightOffset);
        for (int y = floorY + 2; y <= desiredTop; y++) {
            Material m = w.getBlockAt(checkX, y, checkZ).getType();
            if (m.isSolid()) break;
            maxClearY = y;
        }
        resolvedBallY = Math.min(floorY + discoBallHeightOffset, maxClearY + 0.2);
        Location anchor = new Location(w, cx, resolvedBallY, cz);

        BlockData[] layers = {
                seaLantern,
                Material.MAGENTA_STAINED_GLASS.createBlockData(),
                Material.LIGHT_BLUE_STAINED_GLASS.createBlockData(),
                Material.AMETHYST_CLUSTER.createBlockData()
        };
        for (BlockData layer : layers) {
            BlockDisplay bd = w.spawn(anchor, BlockDisplay.class, ent -> {
                ent.setBlock(layer);
                ent.setPersistent(false);
                ent.setBrightness(new Display.Brightness(15, 15));
                ent.setViewRange(0.75f);
                ent.addScoreboardTag(TAG_DISCO_DISPLAY);
            });
            ballDisplays.add(bd);
        }
    }

    private void removeDiscoBall() {
        for (BlockDisplay bd : ballDisplays) {
            if (bd != null && bd.isValid()) {
                try { bd.remove(); } catch (Throwable ignored) {}
            }
        }
        ballDisplays.clear();
    }

    private void purgeOrphanDisplays() {
        for (World w : Bukkit.getWorlds()) {
            for (BlockDisplay bd : w.getEntitiesByClass(BlockDisplay.class)) {
                if (bd.getScoreboardTags().contains(TAG_DISCO_DISPLAY) && !ballDisplays.contains(bd)) {
                    try { bd.remove(); } catch (Throwable ignored) {}
                }
            }
        }
    }

    private void restoreAllViewersToRealBase() {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        for (UUID uid : new ArrayList<>(viewersWithLedView)) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline() && p.getWorld().equals(w)) {
                restoreRealBlocksForPlayer(p, w);
            }
        }
        viewersWithLedView.clear();
    }

    private void restoreRealBlocksForPlayer(Player player, World w) {
        if (!isFloorLoaded(w)) return;
        Map<Location, BlockData> real = new LinkedHashMap<>();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                real.put(new Location(w, x, floorY, z), w.getBlockAt(x, floorY, z).getBlockData());
            }
        }
        player.sendMultiBlockChange(real);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!enabled) return;
        Player p = event.getPlayer();
        if (p.getGameMode() == GameMode.SPECTATOR) return;
        Location to = event.getTo();
        if (!isOnFloor(to)) {
            playerAirborneOnFloor.remove(p.getUniqueId());
            return;
        }
        boolean wasAir = playerAirborneOnFloor.getOrDefault(p.getUniqueId(), false);
        boolean onGround = p.isOnGround();
        if (wasAir && onGround) {
            // Landing jump on the dance floor spawns a neon shockwave ripple!
            spawnRipple(to, 4.2);
            World w = to.getWorld();
            if (w != null) {
                w.playSound(to, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.5f, 1.45f);
            }
        }
        playerAirborneOnFloor.put(p.getUniqueId(), !onGround);
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        for (Entity e : event.getChunk().getEntities()) {
            if (e.getScoreboardTags().contains(TAG_DISCO_DISPLAY) && !ballDisplays.contains(e)) {
                e.remove();
            } else if (e.getScoreboardTags().contains(TAG_CLUB_PROP) && !isTrackedPropEntity(e)) {
                e.remove();
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (event.getWorld().getName().equalsIgnoreCase(worldName)) {
                ensureFloorBaseIfLoaded();
                if (discoBallEnabled && ballDisplays.isEmpty()) {
                    spawnOrSyncDiscoBall();
                }
            }
            spawnOrSyncPropEntities();
        }, 10L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        viewersWithLedView.remove(uid);
        playerAirborneOnFloor.remove(uid);
    }

    // =========================================================================
    // Command Interface (/dancefloor & /casinobutler dancefloor)
    // =========================================================================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("dcessentials.admin") && !sender.isOp()) {
            DCMessage.sendError(sender, "You don't have permission to control the Club Dance Floor.");
            return true;
        }
        return handleSubcommand(sender, args, 0);
    }

    public boolean handleSubcommand(CommandSender sender, String[] args, int offset) {
        if (args.length <= offset) {
            sendHelp(sender);
            return true;
        }
        String sub = args[offset].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> {
                DCMessage.sendInfo(sender, "Dance Floor (&f" + minX + "," + floorY + "," + minZ + " &7-> &f"
                        + maxX + "," + floorY + "," + maxZ + "&#BAE6FD @ &#FFFFFF" + worldName + "&#BAE6FD):");
                DCMessage.sendHelp(sender, "Enabled: &#FFFFFF" + enabled + " &8| Mode: &#EC4899" + currentMode.displayName()
                        + " &8| AutoCycle: &#FFFFFF" + autoCycle + " &8| Viewers: &#34D399" + viewersWithLedView.size());
            }
            case "rebuild", "build" -> {
                int count = rebuildFloorBaseSolid();
                spawnOrSyncDiscoBall();
                DCMessage.sendGeneral(sender, "Built solid dark LED floor backing (&f" + count
                        + " &#0CBF93blocks) and synced 3D crystal disco ball!");
            }
            case "rush", "drop", "overdrive" -> {
                triggerOverdriveRush(14_000L);
                DCMessage.sendGeneral(sender, "Triggered &#FACC1514s Laser Overdrive Rush &#0CBF93on the dance floor!");
            }
            case "pause", "off" -> {
                enabled = false;
                restoreAllViewersToRealBase();
                removeDiscoBall();
                DCMessage.sendWarning(sender, "Dance Floor LED show paused.");
            }
            case "resume", "on" -> {
                enabled = true;
                ensureFloorBaseIfLoaded();
                spawnOrSyncDiscoBall();
                DCMessage.sendGeneral(sender, "Dance Floor LED show resumed!");
            }
            case "mode" -> {
                if (args.length <= offset + 1) {
                    DCMessage.sendHelp(sender, "Modes: &#FFFFFFauto, neon_spectrum, club_equalizer, heartbeat_velvet, roulette_pinwheel, strobe_matrix, plasma_ripple, starlight_cosmos, laser_overdrive");
                    return true;
                }
                String mArg = args[offset + 1].toLowerCase(Locale.ROOT);
                if (mArg.equals("auto")) {
                    autoCycle = true;
                    DCMessage.sendGeneral(sender, "Dance Floor auto-cycling &#34D399ENABLED&#0CBF93!");
                    return true;
                }
                FloorMode m = FloorMode.fromString(mArg);
                if (m == null) {
                    DCMessage.sendError(sender, "Unknown dance floor mode: &#FFFFFF" + mArg);
                    return true;
                }
                setMode(m, true);
                DCMessage.sendGeneral(sender, "Locked Dance Floor mode to &#EC4899" + m.displayName() + "&#0CBF93.");
            }
            case "props" -> {
                if (placedProps.isEmpty()) {
                    DCMessage.sendInfo(sender, "No club stage fixtures are currently placed. Grab items from &#FFFFFF/dce items &#BAE6FD(Casino) and Right-Click blocks to place them!");
                    return true;
                }
                DCMessage.sendInfo(sender, "Placed Club Stage Props (&#FFFFFF" + placedProps.size() + "&#BAE6FD):");
                for (PlacedProp p : placedProps.values()) {
                    DCMessage.sendHelp(sender, "&#EC4899" + p.itemId + " &8@ &f" + (int) Math.floor(p.x) + ","
                            + (int) Math.floor(p.y) + "," + (int) Math.floor(p.z)
                            + " &8| Active: " + (p.active ? "&#34D399ON" : "&#FCA5A5OFF")
                            + " &8| Owner: &#FFFFFF" + p.ownerName);
                }
            }
            case "clearprops" -> {
                int removed = placedProps.size();
                removeAllPropEntities();
                placedProps.clear();
                savePlacedProps();
                DCMessage.sendGeneral(sender, "Cleared &#FFFFFF" + removed + " &#0CBF93placed club stage fixture(s).");
            }
            case "reload" -> {
                loadConfig();
                ensureFloorBaseIfLoaded();
                spawnOrSyncDiscoBall();
                spawnOrSyncPropEntities();
                DCMessage.sendGeneral(sender, "Reloaded &#FFFFFFEvents/casino_dancefloor.yml&#0CBF93!");
            }
            default -> sendHelp(sender);
        }
        return true;
    }

    private void sendHelp(CommandSender sender) {
        DCMessage.sendHelp(sender, "Club LED Dance Floor Commands:");
        DCMessage.sendHelp(sender, "&#FFFFFF/dancefloor rebuild &#CBD5E1- Populate solid dark LED base blocks");
        DCMessage.sendHelp(sender, "&#FFFFFF/dancefloor mode <pattern|auto> &#CBD5E1- Set or auto-cycle light show");
        DCMessage.sendHelp(sender, "&#FFFFFF/dancefloor rush &#CBD5E1- Trigger 14s Laser Overdrive Rush");
        DCMessage.sendHelp(sender, "&#FFFFFF/dancefloor props | clearprops | pause | resume | status | reload");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("dcessentials.admin") && !sender.isOp()) return Collections.emptyList();
        return completeSubcommand(args, 0);
    }

    public List<String> completeSubcommand(String[] args, int offset) {
        if (args.length == offset + 1) {
            String p = args[offset].toLowerCase(Locale.ROOT);
            return List.of("status", "rebuild", "mode", "rush", "props", "clearprops", "pause", "resume", "reload").stream()
                    .filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == offset + 2 && args[offset].equalsIgnoreCase("mode")) {
            String p = args[offset + 1].toLowerCase(Locale.ROOT);
            List<String> modes = new ArrayList<>();
            modes.add("auto");
            for (FloorMode m : FloorMode.values()) modes.add(m.name().toLowerCase(Locale.ROOT));
            return modes.stream().filter(s -> s.startsWith(p)).toList();
        }
        return Collections.emptyList();
    }

    private static long packTile(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xffffffffL);
    }

    // =========================================================================
    // Placeable Club Stage Equipment & Autonomous Hype Engine
    // =========================================================================

    public boolean placeStageProp(Player player, DCEItem dceItem, Location loc, float yaw) {
        if (player == null || dceItem == null || loc == null || loc.getWorld() == null) return false;
        World w = loc.getWorld();

        for (PlacedProp existing : placedProps.values()) {
            if (!existing.worldName.equalsIgnoreCase(w.getName())) continue;
            double dx = existing.x - loc.getX();
            double dy = existing.y - loc.getY();
            double dz = existing.z - loc.getZ();
            if ((dx * dx) + (dy * dy) + (dz * dz) < 0.55 * 0.55) {
                DCMessage.sendError(player, "There is already a stage fixture placed in that spot!");
                return false;
            }
        }

        UUID pid = UUID.randomUUID();
        PlacedProp prop = new PlacedProp(
                pid,
                dceItem.getId(),
                w.getName(),
                loc.getX(),
                loc.getY(),
                loc.getZ(),
                yaw,
                player.getUniqueId(),
                player.getName(),
                true
        );
        placedProps.put(pid, prop);
        spawnPropEntities(prop);
        savePlacedProps();

        w.playSound(loc, Sound.BLOCK_ANVIL_PLACE, 0.45f, 1.35f);
        w.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.45f);
        w.spawnParticle(Particle.END_ROD, loc.clone().add(0, 0.7, 0), 10, 0.3, 0.3, 0.3, 0.04);
        player.sendActionBar(ColorUtil.toComponent("&#34D399✦ Placed "
                + ColorUtil.stripPlain(dceItem.getDisplayName())
                + " &#FDE047— Running Autonomously! &8(Left-Click to Pick Up)"));
        return true;
    }

    public boolean isClubPropEntity(@Nullable Entity entity) {
        return entity != null && entity.getScoreboardTags().contains(TAG_CLUB_PROP);
    }

    private boolean isTrackedPropEntity(@Nullable Entity entity) {
        if (entity == null) return false;
        for (PlacedProp p : placedProps.values()) {
            if (entity.equals(p.displayEnt) || entity.equals(p.hitboxEnt)) {
                return true;
            }
        }
        return false;
    }

    private @Nullable PlacedProp findPropByEntity(@Nullable Entity entity) {
        if (entity == null) return null;
        String raw = entity.getPersistentDataContainer().get(propIdKey, PersistentDataType.STRING);
        if (raw != null) {
            try {
                PlacedProp byId = placedProps.get(UUID.fromString(raw));
                if (byId != null) return byId;
            } catch (IllegalArgumentException ignored) {}
        }
        for (PlacedProp p : placedProps.values()) {
            if (entity.equals(p.displayEnt) || entity.equals(p.hitboxEnt)) return p;
        }
        return null;
    }

    public String getWorldName() { return worldName; }
    public int getMinX() { return minX; }
    public int getMaxX() { return maxX; }
    public int getFloorY() { return floorY; }
    public int getMinZ() { return minZ; }
    public int getMaxZ() { return maxZ; }
    public boolean isOverdriveActive() { return System.currentTimeMillis() < overdriveUntilMs; }
    public long getLastBassDropAtMs() { return lastBassDropAtMs; }

    public @Nullable Location getFloorCenterLocation() {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return null;
        return new Location(w, (minX + maxX + 1) * 0.5, floorY + 1.0, (minZ + maxZ + 1) * 0.5);
    }

    public List<Location> getMusicDeckLocations() {
        List<Location> out = new ArrayList<>();
        for (PlacedProp p : placedProps.values()) {
            if ("club_music_deck".equalsIgnoreCase(p.itemId)) {
                Location l = getPropLocation(p);
                if (l != null) out.add(l);
            }
        }
        return out;
    }

    public void handlePropLeftClick(Player player, Entity hit) {
        PlacedProp prop = findPropByEntity(hit);
        if (prop == null) return;

        boolean canRemove = prop.ownerUuid == null
                || prop.ownerUuid.equals(player.getUniqueId())
                || player.hasPermission("dcessentials.admin")
                || player.isOp();
        if (!canRemove) {
            DCMessage.sendError(player, "Only &#FFFFFF" + prop.ownerName + " &#FCA5A5or staff can pick up this stage fixture.");
            return;
        }

        Location loc = getPropLocation(prop);
        removeSinglePropEntities(prop);
        placedProps.remove(prop.propId);
        savePlacedProps();

        ItemRegistry reg = getItemRegistry();
        ItemStack refund = reg != null ? reg.createItemStack(prop.itemId, 1) : null;
        if (refund != null) {
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(refund);
            for (ItemStack rem : leftover.values()) {
                player.getWorld().dropItemNaturally(loc != null ? loc : player.getLocation(), rem);
            }
        }
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.9f, 1.15f);
        player.sendActionBar(ColorUtil.toComponent("&#BAE6FD✦ Picked up " + getPropLabel(prop.itemId) + " ✦"));
    }

    /**
     * Re-syncs all placed casino props once ItemModule & MyFurniture models are loaded (fixes PlugMan reload NoteBlocks).
     */
    public void refreshPlacedPropsNow() {
        loadMyFurnitureDisplaySpecs();
        if (Bukkit.isPrimaryThread()) {
            removeAllPropEntities();
            ensureFloorBaseIfLoaded();
            spawnOrSyncDiscoBall();
            spawnOrSyncPropEntities();
        }
    }

    private void spawnOrSyncPropEntities() {
        ItemRegistry reg = getItemRegistry();
        for (PlacedProp prop : placedProps.values()) {
            boolean isFallbackNoteBlock = false;
            if (prop.displayEnt != null && prop.displayEnt.isValid() && reg != null && reg.getItem(prop.itemId) != null) {
                ItemStack cur = prop.displayEnt.getItemStack();
                if (cur != null && cur.getType() == Material.NOTE_BLOCK) {
                    isFallbackNoteBlock = true;
                }
            }
            boolean needsSpawn = prop.displayEnt == null || !prop.displayEnt.isValid()
                    || prop.hitboxEnt == null || !prop.hitboxEnt.isValid()
                    || isFallbackNoteBlock;
            if (needsSpawn) {
                spawnPropEntities(prop);
            }
        }
    }

    private void spawnPropEntities(PlacedProp prop) {
        World w = Bukkit.getWorld(prop.worldName);
        if (w == null) return;
        int cx = ((int) Math.floor(prop.x)) >> 4;
        int cz = ((int) Math.floor(prop.z)) >> 4;
        if (!w.isChunkLoaded(cx, cz)) return;

        removeSinglePropEntities(prop);

        ItemRegistry reg = getItemRegistry();
        DCEItem dceItem = reg != null ? reg.getItem(prop.itemId) : null;
        ItemStack modelStack = reg != null ? reg.createItemStack(prop.itemId, 1) : new ItemStack(Material.NOTE_BLOCK);
        if (modelStack == null || modelStack.getType().isAir()) {
            modelStack = new ItemStack(Material.NOTE_BLOCK);
        }

        String modelKey = dceItem != null ? dceItem.getItemModel() : null;
        if ((modelKey == null || modelKey.isBlank()) && modelStack.hasItemMeta()
                && modelStack.getItemMeta() != null && modelStack.getItemMeta().hasItemModel()
                && modelStack.getItemMeta().getItemModel() != null) {
            modelKey = modelStack.getItemMeta().getItemModel().toString();
        }
        FurnitureDisplaySpec spec = modelKey != null
                ? myFurnitureSpecs.getOrDefault(modelKey.toLowerCase(Locale.ROOT), new FurnitureDisplaySpec(1.0f, 0.0, false))
                : new FurnitureDisplaySpec(1.0f, 0.0, false);

        float scale = spec.scale();
        double anchorY = prop.y + (0.5 * scale) + spec.customY();
        Location dispLoc = new Location(w, prop.x, anchorY, prop.z, prop.yaw, 0.0f);
        final ItemStack finalStack = modelStack;
        ItemDisplay display = w.spawn(dispLoc, ItemDisplay.class, ent -> {
            ent.setItemStack(finalStack);
            ent.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            ent.setBillboard(Display.Billboard.FIXED);
            ent.setRotation(prop.yaw, 0.0f);
            ent.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new Quaternionf(),
                    new Vector3f(scale, scale, scale),
                    new Quaternionf()
            ));
            ent.setGlowing(spec.glow());
            ent.setBrightness(prop.active ? new Display.Brightness(15, 15) : new Display.Brightness(4, 4));
            ent.setViewRange(1.0f);
            ent.setPersistent(false);
            ent.addScoreboardTag(TAG_CLUB_PROP);
            ent.getPersistentDataContainer().set(propIdKey, PersistentDataType.STRING, prop.propId.toString());
        });

        Location hitLoc = new Location(w, prop.x, prop.y + spec.customY(), prop.z);
        Interaction hitbox = w.spawn(hitLoc, Interaction.class, ent -> {
            ent.setInteractionWidth(Math.max(0.85f, Math.min(2.5f, scale)));
            ent.setInteractionHeight(Math.max(1.0f, Math.min(3.0f, 1.2f * scale)));
            ent.setResponsive(false);
            ent.setPersistent(false);
            ent.addScoreboardTag(TAG_CLUB_PROP);
            ent.getPersistentDataContainer().set(propIdKey, PersistentDataType.STRING, prop.propId.toString());
        });

        prop.displayEnt = display;
        prop.hitboxEnt = hitbox;
    }

    private void removeSinglePropEntities(PlacedProp prop) {
        if (prop.displayEnt != null && prop.displayEnt.isValid()) {
            try { prop.displayEnt.remove(); } catch (Throwable ignored) {}
        }
        if (prop.hitboxEnt != null && prop.hitboxEnt.isValid()) {
            try { prop.hitboxEnt.remove(); } catch (Throwable ignored) {}
        }
        prop.displayEnt = null;
        prop.hitboxEnt = null;
    }

    private void removeAllPropEntities() {
        for (PlacedProp prop : placedProps.values()) {
            removeSinglePropEntities(prop);
        }
    }

    private void purgeOrphanPropEntities() {
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getScoreboardTags().contains(TAG_CLUB_PROP) && !isTrackedPropEntity(e)) {
                    try { e.remove(); } catch (Throwable ignored) {}
                }
            }
        }
    }

    private void savePlacedProps() {
        if (config == null) {
            config = configFile.exists() ? YamlConfiguration.loadConfiguration(configFile) : new YamlConfiguration();
        }
        config.set("placed-props", null);
        for (PlacedProp p : placedProps.values()) {
            String base = "placed-props." + p.propId;
            config.set(base + ".item_id", p.itemId);
            config.set(base + ".world", p.worldName);
            config.set(base + ".x", p.x);
            config.set(base + ".y", p.y);
            config.set(base + ".z", p.z);
            config.set(base + ".yaw", p.yaw);
            config.set(base + ".owner_uuid", p.ownerUuid != null ? p.ownerUuid.toString() : null);
            config.set(base + ".owner_name", p.ownerName);
            config.set(base + ".active", p.active);
        }
        try {
            config.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoDanceFloor] Failed saving placed props: " + e.getMessage());
        }
    }

    private void tickPlacedProps(long now) {
        if (placedProps.isEmpty()) return;
        boolean overdrive = now < overdriveUntilMs;

        for (PlacedProp prop : placedProps.values()) {
            World w = Bukkit.getWorld(prop.worldName);
            if (w == null) continue;
            int chunkX = ((int) Math.floor(prop.x)) >> 4;
            int chunkZ = ((int) Math.floor(prop.z)) >> 4;
            if (!w.isChunkLoaded(chunkX, chunkZ)) continue;

            if (prop.displayEnt == null || !prop.displayEnt.isValid()
                    || prop.hitboxEnt == null || !prop.hitboxEnt.isValid()) {
                spawnPropEntities(prop);
            }
            if (!prop.active) continue;

            Location propLoc = new Location(w, prop.x, prop.y, prop.z);
            boolean playerNear = false;
            for (Player p : w.getPlayers()) {
                if (p.isOnline() && p.getLocation().distanceSquared(propLoc) <= 30.0 * 30.0) {
                    playerNear = true;
                    break;
                }
            }
            if (!playerNear) continue;

            String key = prop.itemId.toLowerCase(Locale.ROOT);
            long timeOfDay = w.getTime() % 24000L;
            boolean isNightPeak = timeOfDay >= 13000L && timeOfDay <= 22500L;

            switch (key) {
                case "club_smoke_machine" -> {
                    long interval = overdrive ? 2000L : (isNightPeak ? 3600L : 7500L);
                    if (now - prop.lastAutoAtMs >= interval) {
                        prop.lastAutoAtMs = now;
                        emitCryoSmokeJet(prop, overdrive ? 9 : 6);
                    }
                }
                case "club_bass_cannon" -> {
                    if (tickCount % (isNightPeak ? 8L : 14L) == 0L) {
                        emitSubBassBeatRing(prop);
                    }
                    if (now >= prop.nextDropAtMs) {
                        prop.nextDropAtMs = now + (overdrive ? 10_000L : (isNightPeak ? 16_000L : 32_000L));
                        triggerFakeBassDropAt(propLoc, false);
                    }
                }
                case "club_pyro_mortar" -> {
                    long interval = overdrive ? 4800L : (isNightPeak ? 15_000L : 36_000L);
                    if (now - prop.lastAutoAtMs >= interval) {
                        prop.lastAutoAtMs = now;
                        fireStagePyroSalvoAt(propLoc, overdrive ? 2 : 1);
                    }
                }
                case "club_laser_prism" -> {
                    emitPropLaserSweep(prop, overdrive || isNightPeak);
                    if (!overdrive && now - prop.lastAutoAtMs >= 20_000L) {
                        prop.lastAutoAtMs = now;
                        cycleNextMode();
                    }
                }
                case "club_music_deck" -> {
                    if (tickCount % 3L == 0L) {
                        playClubMusicBeat(propLoc, overdrive, isNightPeak);
                    }
                    if (tickCount % 5L == 0L) {
                        emitDjDeckEqualizer(propLoc);
                    }
                    if (isNightPeak && now >= prop.nextDropAtMs) {
                        prop.nextDropAtMs = now + 26_000L;
                        triggerDjOverdriveAt(propLoc, null);
                    }
                }
                default -> {
                    if (now - prop.lastAutoAtMs >= 2400L) {
                        prop.lastAutoAtMs = now;
                        Location top = propLoc.clone().add(0, 1.0, 0);
                        w.spawnParticle(Particle.NOTE, top, 2, 0.4, 0.25, 0.4, 1.0);
                        w.spawnParticle(Particle.END_ROD, top, 3, 0.35, 0.35, 0.35, 0.02);
                    }
                }
            }
        }
    }

    private Vector resolvePropDirection(PlacedProp prop) {
        Location propLoc = getPropLocation(prop);
        if (propLoc != null && isNearFloor(propLoc, 26.0)) {
            double cx = (minX + maxX + 1) * 0.5;
            double cz = (minZ + maxZ + 1) * 0.5;
            Vector toFloor = new Vector(cx - prop.x, (floorY + 1.0) - (prop.y + 0.7), cz - prop.z);
            if (toFloor.lengthSquared() > 0.01) return toFloor.normalize();
        }
        double rad = Math.toRadians(prop.yaw);
        return new Vector(-Math.sin(rad), 0.12, Math.cos(rad)).normalize();
    }

    private void emitCryoSmokeJet(PlacedProp prop, int steps) {
        Location base = getPropLocation(prop);
        if (base == null || base.getWorld() == null) return;
        World w = base.getWorld();
        Location nozzle = base.clone().add(0, 0.75, 0);
        Vector dir = resolvePropDirection(prop);

        new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                if (tick >= steps) {
                    cancel();
                    return;
                }
                double reach = 1.6 + tick * 0.42;
                for (double d = 0.8; d <= reach; d += 0.75) {
                    double spread = 0.16 + d * 0.11;
                    Location pt = nozzle.clone().add(dir.clone().multiply(d));
                    w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, pt, 1, spread, spread * 0.55, spread, 0.012);
                    w.spawnParticle(Particle.CLOUD, pt, 1, spread * 0.85, spread * 0.5, spread * 0.85, 0.015);
                    if (tick % 2 == 0) {
                        w.spawnParticle(Particle.SNOWFLAKE, pt, 1, spread, spread * 0.4, spread, 0.01);
                    }
                }
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 3L);

        for (Player nearby : w.getPlayers()) {
            if (nearby.getGameMode() != GameMode.SPECTATOR && nearby.getLocation().distanceSquared(nozzle) <= 100.0) {
                nearby.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 4 * 20, 0, true, false, true));
            }
        }
    }

    private void emitSubBassBeatRing(PlacedProp prop) {
        Location loc = getPropLocation(prop);
        if (loc == null || loc.getWorld() == null) return;
        World w = loc.getWorld();
        Location c = loc.clone().add(0, 0.35, 0);
        w.playSound(c, Sound.BLOCK_NOTE_BLOCK_BASS, 0.35f, 0.75f);
        Color col = (tickCount % 20L == 0L) ? Color.fromRGB(239, 68, 68) : Color.fromRGB(236, 72, 153);
        for (int a = 0; a < 12; a++) {
            double ang = a * (Math.PI * 2.0 / 12.0);
            w.spawnParticle(Particle.DUST, c.clone().add(Math.cos(ang) * 0.85, 0, Math.sin(ang) * 0.85),
                    1, 0, 0, 0, new Particle.DustOptions(col, 1.15f));
        }
    }

    private void triggerFakeBassDropAt(Location origin, boolean loud) {
        World w = origin.getWorld();
        if (w == null) return;

        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                Location center = origin.clone().add(0, 0.4, 0);
                if (step < 5) {
                    float pitch = 0.65f + step * 0.22f;
                    w.playSound(center, Sound.BLOCK_NOTE_BLOCK_BASS, loud ? 1.0f : 0.6f, pitch);
                    w.playSound(center, Sound.BLOCK_NOTE_BLOCK_HAT, loud ? 0.65f : 0.4f, 1.15f + step * 0.1f);
                    double r = 2.4 - step * 0.35;
                    for (int a = 0; a < 14; a++) {
                        double ang = a * (Math.PI * 2.0 / 14.0);
                        w.spawnParticle(Particle.DUST, center.clone().add(Math.cos(ang) * r, 0.1, Math.sin(ang) * r),
                                1, 0, 0, 0, new Particle.DustOptions(Color.fromRGB(239, 68, 68), 1.3f));
                    }
                    step++;
                    return;
                }

                w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, loud ? 0.85f : 0.55f, 1.15f);
                w.playSound(center, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, loud ? 0.9f : 0.6f, 1.05f);
                w.spawnParticle(Particle.EXPLOSION_EMITTER, center.clone().add(0, 0.8, 0), 1, 0.6, 0.3, 0.6, 0.0);
                w.spawnParticle(Particle.FLASH, center.clone().add(0, 1.0, 0), 1);

                for (int ring = 1; ring <= 3; ring++) {
                    double rad = ring * 1.45;
                    Color rc = (ring % 2 == 0) ? Color.fromRGB(250, 204, 21) : Color.fromRGB(236, 72, 153);
                    for (int a = 0; a < 20; a++) {
                        double ang = a * (Math.PI * 2.0 / 20.0);
                        w.spawnParticle(Particle.DUST, center.clone().add(Math.cos(ang) * rad, 0.15, Math.sin(ang) * rad),
                                1, 0, 0, 0, new Particle.DustOptions(rc, 1.35f));
                    }
                }

                for (Player p : w.getPlayers()) {
                    if (p.getGameMode() == GameMode.SPECTATOR) continue;
                    if (p.getLocation().distanceSquared(center) <= 49.0 || isOnFloor(p.getLocation())) {
                        if (p.isOnGround()) {
                            Vector v = p.getVelocity();
                            p.setVelocity(new Vector(v.getX(), Math.max(v.getY(), 0.38), v.getZ()));
                        }
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 6 * 20, 0, true, false, true));
                    }
                }

                if (isNearFloor(center, 28.0)) {
                    lastBassDropAtMs = System.currentTimeMillis();
                    triggerOverdriveRush(12_000L);
                    spawnRipple(center, 4.2);
                }
                cancel();
            }
        }.runTaskTimer(plugin, 0L, 4L);
    }

    private void fireStagePyroSalvoAt(Location base, int rockets) {
        World w = base.getWorld();
        if (w == null) return;
        Color[][] palettes = {
                {Color.fromRGB(236, 72, 153), Color.fromRGB(250, 204, 21)},
                {Color.fromRGB(56, 189, 248), Color.fromRGB(168, 85, 247)},
                {Color.fromRGB(244, 63, 94), Color.WHITE}
        };
        for (int i = 0; i < rockets; i++) {
            final int idx = i;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!w.isChunkLoaded(((int) Math.floor(base.getX())) >> 4, ((int) Math.floor(base.getZ())) >> 4)) return;
                Location launch = base.clone().add((idx - 1) * 0.55, 1.1, (rng.nextDouble() - 0.5) * 0.5);
                w.spawn(launch, Firework.class, fw -> {
                    fw.addScoreboardTag(TAG_SAFE_FIREWORK);
                    FireworkMeta fm = fw.getFireworkMeta();
                    fm.setPower(0);
                    fm.addEffect(FireworkEffect.builder()
                            .with(idx % 2 == 0 ? FireworkEffect.Type.BURST : FireworkEffect.Type.STAR)
                            .withColor(palettes[(idx + rng.nextInt(3)) % palettes.length])
                            .withFade(Color.WHITE)
                            .withTrail()
                            .withFlicker()
                            .build());
                    fw.setFireworkMeta(fm);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (fw.isValid()) {
                            try { fw.detonate(); } catch (Throwable ignored) {}
                        }
                    }, 6L);
                });
            }, i * 5L);
        }
    }

    private void emitPropLaserSweep(PlacedProp prop, boolean overdrive) {
        Location base = getPropLocation(prop);
        if (base == null || base.getWorld() == null) return;
        World w = base.getWorld();
        Location origin = base.clone().add(0, 0.85, 0);
        Color[] cols = {
                Color.fromRGB(236, 72, 153), Color.fromRGB(56, 189, 248),
                Color.fromRGB(250, 204, 21), Color.fromRGB(168, 85, 247)
        };
        boolean nearFloor = isNearFloor(base, 28.0);
        double floorCx = (minX + maxX + 1) * 0.5;
        double floorCz = (minZ + maxZ + 1) * 0.5;

        int beams = overdrive ? 3 : 2;
        for (int b = 0; b < beams; b++) {
            double ang = (tickCount * 0.14) + (prop.propId.hashCode() * 0.1) + b * (Math.PI * 2.0 / beams);
            Location target;
            if (nearFloor) {
                double rx = 2.6 * Math.cos(ang);
                double rz = 2.6 * Math.sin(ang);
                target = new Location(w, floorCx + rx, floorY + 1.05, floorCz + rz);
            } else {
                Vector fwd = resolvePropDirection(prop);
                target = origin.clone().add(fwd.multiply(5.5)).add(Math.cos(ang) * 1.4, -0.5, Math.sin(ang) * 1.4);
            }
            Vector step = target.toVector().subtract(origin.toVector());
            int samples = 7;
            step.multiply(1.0 / samples);
            Color c = cols[(b + (int) (tickCount / 6L)) % cols.length];
            for (int s = 1; s <= samples; s++) {
                w.spawnParticle(Particle.DUST, origin.clone().add(step.clone().multiply(s)),
                        1, 0, 0, 0, new Particle.DustOptions(c, 0.9f));
            }
            if (tickCount % 2L == 0L) {
                w.spawnParticle(Particle.END_ROD, target, 1, 0.04, 0.02, 0.04, 0.01);
            }
        }
    }

    private void playClubMusicBeat(Location base, boolean overdrive, boolean nightPeak) {
        World w = base.getWorld();
        if (w == null) return;
        int beatIdx = (int) ((tickCount / 3L) % 16L);
        float vol = nightPeak ? 0.55f : 0.30f;

        // 4-on-the-floor kick drum + crisp hi-hat offbeat + upbeat club synth arpeggio
        if (beatIdx % 4 == 0) {
            w.playSound(base, Sound.BLOCK_NOTE_BLOCK_BASEDRUM, vol + 0.1f, 0.85f);
        } else if (beatIdx % 2 == 1) {
            w.playSound(base, Sound.BLOCK_NOTE_BLOCK_HAT, vol * 0.65f, 1.35f);
        }
        float[] bassLine = {0.75f, 0.75f, 0.89f, 1.0f, 0.89f, 0.75f, 1.12f, 1.0f};
        if (beatIdx % 2 == 0) {
            w.playSound(base, Sound.BLOCK_NOTE_BLOCK_BASS, vol * 0.75f, bassLine[(beatIdx / 2) % bassLine.length]);
        }
        float[] synthLead = {1.0f, 1.19f, 1.33f, 1.5f, 1.33f, 1.5f, 1.78f, 1.5f};
        if (overdrive || beatIdx % 2 == 0) {
            w.playSound(base, Sound.BLOCK_NOTE_BLOCK_BIT, vol * 0.55f, synthLead[(beatIdx) % synthLead.length]);
        }
    }

    private void emitDjDeckEqualizer(Location base) {
        World w = base.getWorld();
        if (w == null) return;
        Location deck = base.clone().add(0, 1.25, 0);
        w.spawnParticle(Particle.NOTE, deck, 2, 0.65, 0.25, 0.65, 1.0);
        w.spawnParticle(Particle.END_ROD, deck, 2, 0.55, 0.3, 0.55, 0.02);
    }

    private void triggerDjOverdriveAt(Location base, @Nullable Player initiator) {
        World w = base.getWorld();
        if (w == null) return;
        float[] pitches = {1.0f, 1.25f, 1.5f};
        for (int beat = 0; beat < 3; beat++) {
            final float pt = pitches[beat];
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                w.playSound(base, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.85f, pt);
                w.playSound(base, Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, pt * 0.7f);
                w.spawnParticle(Particle.NOTE, base.clone().add(0, 1.7, 0), 10, 1.8, 0.5, 1.8, 1.0);
                w.spawnParticle(Particle.END_ROD, base.clone().add(0, 1.1, 0), 8, 1.2, 0.4, 1.2, 0.05);
            }, beat * 5L);
        }
        lastBassDropAtMs = System.currentTimeMillis();
        if (isNearFloor(base, 32.0)) {
            triggerOverdriveRush(14_000L);
            spawnRipple(base, 4.8);
        } else {
            spawnRipple(base, 4.2);
        }
    }

    private @Nullable Location getPropLocation(PlacedProp prop) {
        World w = Bukkit.getWorld(prop.worldName);
        return w != null ? new Location(w, prop.x, prop.y, prop.z, prop.yaw, 0.0f) : null;
    }

    private String getPropLabel(String itemId) {
        ItemRegistry reg = getItemRegistry();
        DCEItem dce = reg != null ? reg.getItem(itemId) : null;
        return dce != null ? ColorUtil.stripPlain(dce.getDisplayName()) : itemId;
    }

    private static @Nullable ItemRegistry getItemRegistry() {
        ItemModule mod = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getItemModule() : null;
        return mod != null ? mod.getItemRegistry() : null;
    }

    private void loadMyFurnitureDisplaySpecs() {
        myFurnitureSpecs.clear();
        File pluginsDir = plugin.getDataFolder().getParentFile();
        if (pluginsDir == null) return;
        File mfRoot = new File(pluginsDir, "MyFurniture" + File.separator + "furniture");
        if (!mfRoot.isDirectory()) return;
        scanMyFurnitureFolder(mfRoot);
    }

    private void scanMyFurnitureFolder(File dir) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File f : children) {
            if (f.isDirectory()) {
                scanMyFurnitureFolder(f);
            } else if (f.getName().endsWith(".yml")) {
                try {
                    YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
                    ConfigurationSection df = cfg.getConfigurationSection("displayFeatures");
                    if (df == null) continue;
                    String modelKey = df.getString("itemModel");
                    if (modelKey == null || modelKey.isBlank()) continue;
                    float scale = (float) Math.max(0.2, Math.min(4.0, df.getDouble("scale", 1.0)));
                    double customY = df.getDouble("customY", 0.0);
                    boolean glow = df.getBoolean("glow", false);
                    myFurnitureSpecs.put(modelKey.toLowerCase(Locale.ROOT), new FurnitureDisplaySpec(scale, customY, glow));
                } catch (Throwable ignored) {}
            }
        }
    }
}
