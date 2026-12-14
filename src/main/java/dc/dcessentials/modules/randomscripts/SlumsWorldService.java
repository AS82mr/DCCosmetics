package dc.dcessentials.modules.randomscripts;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.IngredientPurity;
import dc.dcessentials.modules.items.stats.StatAggregator;
import dc.dcessentials.modules.items.model.ItemStat;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Ladder;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.util.Vector;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages the LowerCity Slums world environment ({@code LowerCity / slums_main}):
 * <ul>
 *     <li>Region POI &amp; Ladder Scanner (auto-detecting benches, cushions, campfires, ATMs, telephone boxes, vending machines, signs &amp; Y131↔Y138 ladders)</li>
 *     <li>Admin Bunker Safe-Spot Wand &amp; {@code 2x4 CRIMSON_MINION} March Spine Wand</li>
 *     <li>Verified Dead-Drop Landmark Tagging (so NPCs only ever cite real crates)</li>
 *     <li>Rotating Black Market Doorway &amp; Static Backroom Portal Registry</li>
 *     <li>Physical Purity-graded Abyssal Sump ground drop hooks</li>
 * </ul>
 */
public class SlumsWorldService implements Listener, CommandExecutor, TabCompleter {

    public static final String DEFAULT_SLUMS_WORLD = "LowerCity";
    public static final String DEFAULT_SLUMS_REGION = "slums_main";

    public enum PoiType {
        BENCH, CUSHION, CAMPFIRE, ATM, TELEPHONE, VENDING, TRASH, BARREL, TOXIC_WATER, COPPER_PIPE, PIZZA, SIGN, DEADDROP_BOX
    }

    public record ScannedPoi(String id, PoiType type, String sourceId, double x, double y, double z, float yaw) {}
    public record LadderLink(String id, int x, int baseY, int topY, int z, String facing) {}
    public record BunkerSpot(String id, double x, double y, double z, float yaw, int capacity) {}
    public record MarchPoint(double x, double y, double z) {}
    public record DeadDropEntry(String id, String sourceId, int x, int y, int z, @Nullable String landmarkLabel) {
        public boolean isVerified() {
            return landmarkLabel != null && !landmarkLabel.isBlank();
        }
    }
    public record PortalPoint(String id, String world, double x, double y, double z, float yaw, float pitch) {}
    public record BlockCoord(String world, int x, int y, int z, String blockDataStr) {
        public @Nullable Block resolveBlock() {
            World w = Bukkit.getWorld(world);
            return w != null ? w.getBlockAt(x, y, z) : null;
        }
    }
    public record DoorGate(String id, String world, double centerX, double centerY, double centerZ, float exitYaw, List<BlockCoord> blocks) {}
    public record PortalScanner(String doorId, String world, double x, double y, double z) {}
    public record ResolvedFurniture(String id, Location location) {}
    public record PortalLink(PortalPoint door, PortalPoint room, String landmarkHint, long remainingSeconds) {}

    private final DCCosmetics plugin;
    private final File configFile;
    private final NamespacedKey keyBunkerWand;
    private final NamespacedKey keyMarchWand;
    private final NamespacedKey keySeatWand;
    private final NamespacedKey keyBikePlacer;

    private String slumsWorldName = DEFAULT_SLUMS_WORLD;
    private String slumsRegionId = DEFAULT_SLUMS_REGION;

    private final List<ScannedPoi> pois = new ArrayList<>();
    private final List<ScannedPoi> manualSeats = new ArrayList<>();
    private final List<MarchPoint> upperDecks = new ArrayList<>();
    private final List<LadderLink> ladders = new ArrayList<>();
    private final List<BunkerSpot> bunkers = new ArrayList<>();
    private final List<MarchPoint> marchRoute = new ArrayList<>();
    private final List<DeadDropEntry> deadDrops = new ArrayList<>();
    private final Map<String, PortalPoint> portalDoors = new LinkedHashMap<>();
    private final Map<String, PortalPoint> portalShips = new LinkedHashMap<>();
    private final Map<String, PortalPoint> portalRooms = new LinkedHashMap<>();
    private final Map<String, PortalPoint> portalExits = new LinkedHashMap<>();
    private final Map<String, PortalScanner> portalScanners = new LinkedHashMap<>();
    private final Map<String, DoorGate> portalSecretDoors = new LinkedHashMap<>();
    private @Nullable PortalPoint marchBarracksSpawn;
    private @Nullable DoorGate marchBarracksDoor;
    private @Nullable DoorGate marchExitDoor;
    private final Set<String> abyssalRegions = new LinkedHashSet<>(List.of("abyssal_sump", "diving_cave"));
    private final Map<UUID, String> pendingScannerBind = new HashMap<>();
    private final Map<UUID, Long> justBoundScannerUntilMs = new HashMap<>();

    public boolean wasScannerJustBound(@Nullable UUID uid) {
        if (uid == null) return false;
        Long until = justBoundScannerUntilMs.get(uid);
        if (until == null) return false;
        if (System.currentTimeMillis() > until) {
            justBoundScannerUntilMs.remove(uid);
            return false;
        }
        return true;
    }

    public enum MarchWandMode { WAYPOINT, BARRACKS_SPAWN, BARRACKS_DOOR }
    private final Map<UUID, MarchWandMode> marchWandModes = new HashMap<>();
    private @Nullable String activePortalDoorId;
    private @Nullable String activePortalRoomId;
    private long nextPortalRotateAtMs;
    private long portalRotateIntervalMs = 600_000L;

    private Method iaByItemStackMethod;
    private Method iaGetNamespacedIdMethod;
    private boolean iaChecked = false;
    private boolean mfReflectionInit = false;
    private Object mfPlacedManagerInstance;
    private Method mfTargetByPlayerMethod;
    private Method mfPlacedByBlockMethod;
    private Method mfPlacedByEntityMethod;
    private Method mfPlacedNearMethod;
    private Method mfTargetGetPlacedMethod;
    private Method mfPlacedGetIdMethod;
    private Method mfPlacedGetLocMethod;
    private @Nullable SlumsOperationsService operationsService;
    private @Nullable SlumsEnvironmentService environmentService;
    private @Nullable BukkitTask wandHighlightTask;

    public void setOperationsService(@Nullable SlumsOperationsService operationsService) {
        this.operationsService = operationsService;
    }

    public void setEnvironmentService(@Nullable SlumsEnvironmentService environmentService) {
        this.environmentService = environmentService;
    }

    public SlumsWorldService(DCCosmetics plugin) {
        this.plugin = plugin;
        this.configFile = new File(new File(plugin.getDataFolder(), "slums"), "environment.yml");
        this.keyBunkerWand = new NamespacedKey(plugin, "dce_slums_bunker_wand");
        this.keyMarchWand = new NamespacedKey(plugin, "dce_slums_march_wand");
        this.keySeatWand = new NamespacedKey(plugin, "dce_slums_seat_wand");
        this.keyBikePlacer = new NamespacedKey(plugin, "dce_slums_bike_placer");
    }

    public void init() {
        loadConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        wandHighlightTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickBunkerWandHighlights, 20L, 6L);
    }

    public void shutdown() {
        if (wandHighlightTask != null) {
            wandHighlightTask.cancel();
            wandHighlightTask = null;
        }
        HandlerList.unregisterAll(this);
        saveConfig();
    }

    public String getSlumsWorldName() { return slumsWorldName; }
    public String getSlumsRegionId() { return slumsRegionId; }
    public Set<String> getAbyssalRegions() { return Collections.unmodifiableSet(abyssalRegions); }
    public int getPoiCount() { return pois.size(); }
    public int getBunkerCount() { return bunkers.size(); }
    public int getMarchWaypointCount() { return marchRoute.size(); }
    public List<ScannedPoi> getPois() { return Collections.unmodifiableList(pois); }
    public List<MarchPoint> getUpperDecks() { return Collections.unmodifiableList(upperDecks); }
    public List<LadderLink> getLadders() { return Collections.unmodifiableList(ladders); }
    public List<BunkerSpot> getBunkers() { return Collections.unmodifiableList(bunkers); }
    public List<MarchPoint> getMarchRoute() { return Collections.unmodifiableList(marchRoute); }
    public List<DeadDropEntry> getDeadDrops() { return Collections.unmodifiableList(deadDrops); }
    public Map<String, PortalPoint> getPortalDoors() { return Collections.unmodifiableMap(portalDoors); }
    public Map<String, PortalPoint> getPortalShips() { return Collections.unmodifiableMap(portalShips); }
    public Map<String, PortalPoint> getPortalRooms() { return Collections.unmodifiableMap(portalRooms); }
    public Map<String, PortalPoint> getPortalExits() { return Collections.unmodifiableMap(portalExits); }
    public Map<String, PortalScanner> getPortalScanners() { return Collections.unmodifiableMap(portalScanners); }
    public Map<String, DoorGate> getPortalSecretDoors() { return Collections.unmodifiableMap(portalSecretDoors); }
    public @Nullable PortalPoint getMarchBarracksSpawn() { return marchBarracksSpawn; }
    public @Nullable DoorGate getMarchBarracksDoor() { return marchBarracksDoor; }
    public @Nullable DoorGate getMarchExitDoor() { return marchExitDoor; }
    public @Nullable PortalPoint getRoomExit(String roomId) {
        return portalExits.get(roomId.toLowerCase(Locale.ROOT));
    }

    public List<DeadDropEntry> getVerifiedDeadDrops() {
        List<DeadDropEntry> out = new ArrayList<>();
        for (DeadDropEntry dd : deadDrops) {
            if (dd.isVerified()) out.add(dd);
        }
        return out;
    }

    public synchronized @Nullable PortalLink getActivePortalLink() {
        if (portalDoors.isEmpty() || portalRooms.isEmpty()) return null;
        long now = System.currentTimeMillis();
        if (activePortalDoorId == null || !portalDoors.containsKey(activePortalDoorId)
                || activePortalRoomId == null || !portalRooms.containsKey(activePortalRoomId)
                || now >= nextPortalRotateAtMs) {
            forceRotatePortal();
        }
        PortalPoint door = activePortalDoorId != null ? portalDoors.get(activePortalDoorId) : null;
        PortalPoint room = activePortalRoomId != null ? portalRooms.get(activePortalRoomId) : null;
        if (door == null || room == null) return null;
        long rem = Math.max(0L, (nextPortalRotateAtMs - now) / 1000L);
        return new PortalLink(door, room, describePortalDoorLandmark(door), rem);
    }

    public synchronized @Nullable PortalLink forceRotatePortal() {
        return forceRotatePortal(null);
    }

    public synchronized @Nullable PortalLink forceRotatePortal(@Nullable String preferredDoorId) {
        if (portalDoors.isEmpty() || portalRooms.isEmpty()) {
            activePortalDoorId = null;
            activePortalRoomId = null;
            return null;
        }
        List<String> doorKeys = new ArrayList<>(portalDoors.keySet());
        List<String> roomKeys = new ArrayList<>(portalRooms.keySet());
        if (preferredDoorId != null && portalDoors.containsKey(preferredDoorId.toLowerCase(Locale.ROOT))) {
            activePortalDoorId = preferredDoorId.toLowerCase(Locale.ROOT);
        } else {
            if (doorKeys.size() > 1 && activePortalDoorId != null) {
                doorKeys.remove(activePortalDoorId);
            }
            activePortalDoorId = doorKeys.get(ThreadLocalRandom.current().nextInt(doorKeys.size()));
        }
        activePortalRoomId = roomKeys.get(ThreadLocalRandom.current().nextInt(roomKeys.size()));
        nextPortalRotateAtMs = System.currentTimeMillis() + portalRotateIntervalMs;
        PortalPoint door = portalDoors.get(activePortalDoorId);
        PortalPoint room = portalRooms.get(activePortalRoomId);
        if (door == null || room == null) return null;
        return new PortalLink(door, room, describePortalDoorLandmark(door), portalRotateIntervalMs / 1000L);
    }

    private String describePortalDoorLandmark(PortalPoint door) {
        double bestDistSq = 18.0 * 18.0;
        String clue = null;
        for (DeadDropEntry dd : deadDrops) {
            if (!dd.isVerified()) continue;
            double dSq = distSq(door.x(), door.y(), door.z(), dd.x(), dd.y(), dd.z());
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                clue = "near crate \"" + dd.landmarkLabel() + "\"";
            }
        }
        for (ScannedPoi p : pois) {
            if (p.type() == PoiType.DEADDROP_BOX || p.type() == PoiType.SIGN || p.type() == PoiType.PIZZA) continue;
            double dSq = distSq(door.x(), door.y(), door.z(), p.x(), p.y(), p.z());
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                clue = "by a " + friendlyPoiName(p.type()) + " (around Y" + (int) Math.round(p.y()) + ")";
            }
        }
        for (LadderLink l : ladders) {
            double dSq = distSq(door.x(), door.y(), door.z(), l.x(), l.baseY(), l.z());
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                clue = "beside the ladder climbing to Y" + l.topY();
            }
        }
        if (clue != null) return clue;
        return "behind alley door #" + door.id() + " on tier Y" + (int) Math.round(door.y());
    }

    private static double distSq(double ax, double ay, double az, double bx, double by, double bz) {
        double dx = ax - bx, dy = ay - by, dz = az - bz;
        return dx * dx + dy * dy + dz * dz;
    }

    private static String friendlyPoiName(PoiType t) {
        return switch (t) {
            case BENCH -> "rusted street bench";
            case CUSHION -> "alley cushion";
            case CAMPFIRE -> "barrel campfire";
            case ATM -> "flickering ATM terminal";
            case TELEPHONE -> "broken payphone booth";
            case VENDING -> "jammed vending unit";
            case TRASH -> "scrap bin";
            case BARREL -> "biohazard drum";
            case TOXIC_WATER -> "poisoned basin";
            case COPPER_PIPE -> "copper pipe grate";
            case PIZZA -> "alley pizza stash";
            default -> "alley marker";
        };
    }

    // =========================================================================
    // Config Persistence
    // =========================================================================

    public void loadConfig() {
        pois.clear();
        manualSeats.clear();
        upperDecks.clear();
        ladders.clear();
        bunkers.clear();
        marchRoute.clear();
        deadDrops.clear();
        portalDoors.clear();
        portalShips.clear();
        portalRooms.clear();
        portalExits.clear();
        portalScanners.clear();
        portalSecretDoors.clear();
        marchBarracksSpawn = null;
        marchBarracksDoor = null;
        marchExitDoor = null;

        if (!configFile.exists()) {
            saveConfig();
            return;
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
        this.slumsWorldName = cfg.getString("region.world", DEFAULT_SLUMS_WORLD);
        this.slumsRegionId = cfg.getString("region.id", DEFAULT_SLUMS_REGION);

        List<String> loadedAbyssal = cfg.getStringList("abyssal_regions");
        if (!loadedAbyssal.isEmpty()) {
            abyssalRegions.clear();
            for (String s : loadedAbyssal) {
                if (s != null && !s.isBlank()) abyssalRegions.add(s.trim().toLowerCase(Locale.ROOT));
            }
        }

        ConfigurationSection poiSec = cfg.getConfigurationSection("pois");
        if (poiSec != null) {
            for (String k : poiSec.getKeys(false)) {
                ConfigurationSection s = poiSec.getConfigurationSection(k);
                if (s == null) continue;
                try {
                    PoiType t = PoiType.valueOf(s.getString("type", "BENCH").toUpperCase(Locale.ROOT));
                    String src = s.getString("source", "");
                    String srcLow = src.toLowerCase(Locale.ROOT);
                    if (t == PoiType.CUSHION && (srcLow.contains("carpet") || srcLow.contains("shelf"))) continue;
                    pois.add(new ScannedPoi(k, t, src,
                            s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float) s.getDouble("yaw", 0.0)));
                } catch (IllegalArgumentException ignored) {}
            }
        }
        ConfigurationSection msSec = cfg.getConfigurationSection("manual_seats");
        if (msSec != null) {
            for (String k : msSec.getKeys(false)) {
                ConfigurationSection s = msSec.getConfigurationSection(k);
                if (s == null) continue;
                ScannedPoi seat = new ScannedPoi(k, PoiType.CUSHION, s.getString("source", "manual_seat"),
                        s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float) s.getDouble("yaw", 0.0));
                manualSeats.add(seat);
                pois.add(seat);
            }
        }

        ConfigurationSection ladSec = cfg.getConfigurationSection("ladders");
        if (ladSec != null) {
            for (String k : ladSec.getKeys(false)) {
                ConfigurationSection s = ladSec.getConfigurationSection(k);
                if (s == null) continue;
                ladders.add(new LadderLink(k, s.getInt("x"), s.getInt("base_y"), s.getInt("top_y"),
                        s.getInt("z"), s.getString("facing", "NORTH")));
            }
        }

        ConfigurationSection bSec = cfg.getConfigurationSection("bunkers");
        if (bSec != null) {
            for (String k : bSec.getKeys(false)) {
                ConfigurationSection s = bSec.getConfigurationSection(k);
                if (s == null) continue;
                bunkers.add(new BunkerSpot(k, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        (float) s.getDouble("yaw", 0.0), Math.max(1, s.getInt("capacity", 2))));
            }
        }

        for (String line : cfg.getStringList("march_route")) {
            String[] p = line.split(",");
            if (p.length >= 3) {
                try {
                    marchRoute.add(new MarchPoint(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])));
                } catch (NumberFormatException ignored) {}
            }
        }
        for (String line : cfg.getStringList("upper_decks")) {
            String[] p = line.split(",");
            if (p.length >= 3) {
                try {
                    upperDecks.add(new MarchPoint(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])));
                } catch (NumberFormatException ignored) {}
            }
        }

        ConfigurationSection ddSec = cfg.getConfigurationSection("dead_drops");
        if (ddSec != null) {
            for (String k : ddSec.getKeys(false)) {
                ConfigurationSection s = ddSec.getConfigurationSection(k);
                if (s == null) continue;
                deadDrops.add(new DeadDropEntry(k, s.getString("source", "box"),
                        s.getInt("x"), s.getInt("y"), s.getInt("z"), s.getString("label", null)));
            }
        }

        loadPortalSection(cfg.getConfigurationSection("portals.doors"), portalDoors);
        loadPortalSection(cfg.getConfigurationSection("portals.ships"), portalShips);
        loadPortalSection(cfg.getConfigurationSection("portals.rooms"), portalRooms);
        loadPortalSection(cfg.getConfigurationSection("portals.exits"), portalExits);

        ConfigurationSection scSec = cfg.getConfigurationSection("portals.scanners");
        if (scSec != null) {
            for (String k : scSec.getKeys(false)) {
                ConfigurationSection s = scSec.getConfigurationSection(k);
                if (s == null) continue;
                portalScanners.put(k.toLowerCase(Locale.ROOT), new PortalScanner(k.toLowerCase(Locale.ROOT),
                        s.getString("world", slumsWorldName), s.getDouble("x"), s.getDouble("y"), s.getDouble("z")));
            }
        }
        ConfigurationSection sdSec = cfg.getConfigurationSection("portals.secret_doors");
        if (sdSec != null) {
            for (String k : sdSec.getKeys(false)) {
                DoorGate dg = loadDoorGate(k.toLowerCase(Locale.ROOT), sdSec.getConfigurationSection(k));
                if (dg != null) portalSecretDoors.put(dg.id(), dg);
            }
        }
        if (cfg.isConfigurationSection("march_doors.spawn")) {
            ConfigurationSection sp = cfg.getConfigurationSection("march_doors.spawn");
            this.marchBarracksSpawn = new PortalPoint("barracks_spawn",
                    sp.getString("world", slumsWorldName), sp.getDouble("x"), sp.getDouble("y"), sp.getDouble("z"),
                    (float) sp.getDouble("yaw", 0.0), (float) sp.getDouble("pitch", 0.0));
        }
        this.marchBarracksDoor = loadDoorGate("entry", cfg.getConfigurationSection("march_doors.entry"));
        this.marchExitDoor = loadDoorGate("exit", cfg.getConfigurationSection("march_doors.exit"));
    }

    private @Nullable DoorGate loadDoorGate(String id, @Nullable ConfigurationSection sec) {
        if (sec == null) return null;
        String w = sec.getString("world", slumsWorldName);
        float yaw = (float) sec.getDouble("yaw", 0.0);
        double cx = sec.getDouble("center_x");
        double cy = sec.getDouble("center_y");
        double cz = sec.getDouble("center_z");
        List<BlockCoord> list = new ArrayList<>();
        for (String line : sec.getStringList("blocks")) {
            String[] p = line.split(";", 4);
            if (p.length >= 4) {
                try {
                    list.add(new BlockCoord(w, Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), p[3]));
                } catch (NumberFormatException ignored) {}
            }
        }
        return list.isEmpty() ? null : new DoorGate(id, w, cx, cy, cz, yaw, list);
    }

    private void loadPortalSection(@Nullable ConfigurationSection sec, Map<String, PortalPoint> target) {
        if (sec == null) return;
        for (String k : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(k);
            if (s == null) continue;
            target.put(k, new PortalPoint(k, s.getString("world", slumsWorldName),
                    s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                    (float) s.getDouble("yaw", 0.0), (float) s.getDouble("pitch", 0.0)));
        }
    }

    public void saveConfig() {
        File parent = configFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();

        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("region.world", slumsWorldName);
        cfg.set("region.id", slumsRegionId);
        cfg.set("abyssal_regions", new ArrayList<>(abyssalRegions));

        for (ScannedPoi p : pois) {
            if (p.id().startsWith("mseat_")) continue;
            String path = "pois." + p.id();
            cfg.set(path + ".type", p.type().name());
            cfg.set(path + ".source", p.sourceId());
            cfg.set(path + ".x", round2(p.x()));
            cfg.set(path + ".y", round2(p.y()));
            cfg.set(path + ".z", round2(p.z()));
            cfg.set(path + ".yaw", round2(p.yaw()));
        }
        for (ScannedPoi ms : manualSeats) {
            String path = "manual_seats." + ms.id();
            cfg.set(path + ".source", ms.sourceId());
            cfg.set(path + ".x", round2(ms.x()));
            cfg.set(path + ".y", round2(ms.y()));
            cfg.set(path + ".z", round2(ms.z()));
            cfg.set(path + ".yaw", round2(ms.yaw()));
        }

        for (LadderLink l : ladders) {
            String path = "ladders." + l.id();
            cfg.set(path + ".x", l.x());
            cfg.set(path + ".base_y", l.baseY());
            cfg.set(path + ".top_y", l.topY());
            cfg.set(path + ".z", l.z());
            cfg.set(path + ".facing", l.facing());
        }

        for (BunkerSpot b : bunkers) {
            String path = "bunkers." + b.id();
            cfg.set(path + ".x", round2(b.x()));
            cfg.set(path + ".y", round2(b.y()));
            cfg.set(path + ".z", round2(b.z()));
            cfg.set(path + ".yaw", round2(b.yaw()));
            cfg.set(path + ".capacity", b.capacity());
        }

        List<String> routeStrings = new ArrayList<>(marchRoute.size());
        for (MarchPoint mp : marchRoute) {
            routeStrings.add(round2(mp.x()) + "," + round2(mp.y()) + "," + round2(mp.z()));
        }
        cfg.set("march_route", routeStrings);

        List<String> deckStrings = new ArrayList<>(upperDecks.size());
        for (MarchPoint dp : upperDecks) {
            deckStrings.add(round2(dp.x()) + "," + round2(dp.y()) + "," + round2(dp.z()));
        }
        cfg.set("upper_decks", deckStrings);

        for (DeadDropEntry dd : deadDrops) {
            String path = "dead_drops." + dd.id();
            cfg.set(path + ".source", dd.sourceId());
            cfg.set(path + ".x", dd.x());
            cfg.set(path + ".y", dd.y());
            cfg.set(path + ".z", dd.z());
            if (dd.landmarkLabel() != null && !dd.landmarkLabel().isBlank()) {
                cfg.set(path + ".label", dd.landmarkLabel());
            }
        }

        for (PortalPoint pt : portalDoors.values()) {
            savePortal(cfg, "portals.doors." + pt.id(), pt);
        }
        for (PortalPoint pt : portalShips.values()) {
            savePortal(cfg, "portals.ships." + pt.id(), pt);
        }
        for (PortalPoint pt : portalRooms.values()) {
            savePortal(cfg, "portals.rooms." + pt.id(), pt);
        }
        for (PortalPoint pt : portalExits.values()) {
            savePortal(cfg, "portals.exits." + pt.id(), pt);
        }
        for (PortalScanner ps : portalScanners.values()) {
            String base = "portals.scanners." + ps.doorId();
            cfg.set(base + ".world", ps.world());
            cfg.set(base + ".x", round2(ps.x()));
            cfg.set(base + ".y", round2(ps.y()));
            cfg.set(base + ".z", round2(ps.z()));
        }
        for (DoorGate dg : portalSecretDoors.values()) {
            saveDoorGate(cfg, "portals.secret_doors." + dg.id(), dg);
        }
        if (marchBarracksSpawn != null) savePortal(cfg, "march_doors.spawn", marchBarracksSpawn);
        if (marchBarracksDoor != null) saveDoorGate(cfg, "march_doors.entry", marchBarracksDoor);
        if (marchExitDoor != null) saveDoorGate(cfg, "march_doors.exit", marchExitDoor);

        try {
            cfg.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[SlumsWorldService] Failed to save environment.yml: " + e.getMessage());
        }
    }

    private void savePortal(YamlConfiguration cfg, String base, PortalPoint pt) {
        cfg.set(base + ".world", pt.world());
        cfg.set(base + ".x", round2(pt.x()));
        cfg.set(base + ".y", round2(pt.y()));
        cfg.set(base + ".z", round2(pt.z()));
        cfg.set(base + ".yaw", round2(pt.yaw()));
        cfg.set(base + ".pitch", round2(pt.pitch()));
    }

    private void saveDoorGate(YamlConfiguration cfg, String base, DoorGate dg) {
        cfg.set(base + ".world", dg.world());
        cfg.set(base + ".yaw", round2(dg.exitYaw()));
        cfg.set(base + ".center_x", round2(dg.centerX()));
        cfg.set(base + ".center_y", round2(dg.centerY()));
        cfg.set(base + ".center_z", round2(dg.centerZ()));
        List<String> lines = new ArrayList<>(dg.blocks().size());
        for (BlockCoord bc : dg.blocks()) {
            lines.add(bc.x() + ";" + bc.y() + ";" + bc.z() + ";" + bc.blockDataStr());
        }
        cfg.set(base + ".blocks", lines);
    }

    public static void openDoorGate(@Nullable DoorGate gate) {
        if (gate == null || gate.blocks().isEmpty()) return;
        Location soundAt = null;
        for (BlockCoord bc : gate.blocks()) {
            Block b = bc.resolveBlock();
            if (b == null) continue;
            if (soundAt == null) soundAt = b.getLocation().add(0.5, 0.5, 0.5);
            b.setType(Material.AIR, false);
        }
        if (soundAt != null && soundAt.getWorld() != null) {
            soundAt.getWorld().playSound(soundAt, Sound.BLOCK_IRON_DOOR_OPEN, 0.85f, 1.1f);
            soundAt.getWorld().spawnParticle(Particle.POOF, soundAt, 8, 0.3, 0.5, 0.3, 0.02);
        }
    }

    public static void closeDoorGate(@Nullable DoorGate gate) {
        if (gate == null || gate.blocks().isEmpty()) return;
        Location soundAt = null;
        for (BlockCoord bc : gate.blocks()) {
            Block b = bc.resolveBlock();
            if (b == null) continue;
            try {
                b.setBlockData(Bukkit.createBlockData(bc.blockDataStr()), false);
            } catch (Throwable ignored) {}
            if (soundAt == null) soundAt = b.getLocation().add(0.5, 0.5, 0.5);
        }
        if (soundAt != null && soundAt.getWorld() != null) {
            soundAt.getWorld().playSound(soundAt, Sound.BLOCK_IRON_DOOR_CLOSE, 0.85f, 0.9f);
        }
    }

    // =========================================================================
    // WorldGuard Helper & Region Scan
    // =========================================================================

    private @Nullable ProtectedRegion resolveRegion(String worldName, String regionId) {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return null;
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager rm = container.get(BukkitAdapter.adapt(w));
            return rm != null ? rm.getRegion(regionId) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Public accessor so peer modules (e.g. {@link PortAiService}) reuse WG resolution without duplication. */
    public @Nullable ProtectedRegion getWorldGuardRegion(String worldName, String regionId) {
        return resolveRegion(worldName, regionId);
    }

    /** Returns WorldGuard regions covering {@code loc} sorted smallest-volume first (excluding {@code __global__}). */
    public List<String> getWorldGuardRegionsAt(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return Collections.emptyList();
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager rm = container.get(BukkitAdapter.adapt(loc.getWorld()));
            if (rm == null) return Collections.emptyList();
            var set = rm.getApplicableRegions(BlockVector3.at(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
            List<ProtectedRegion> list = new ArrayList<>();
            for (ProtectedRegion r : set) {
                if (!r.getId().equalsIgnoreCase("__global__")) list.add(r);
            }
            list.sort(Comparator.comparingInt(ProtectedRegion::volume));
            List<String> out = new ArrayList<>(list.size());
            for (ProtectedRegion r : list) out.add(r.getId());
            return out;
        } catch (Throwable ignored) {
            return Collections.emptyList();
        }
    }

    public boolean isInsideSlums(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equalsIgnoreCase(slumsWorldName)) return false;
        ProtectedRegion region = resolveRegion(slumsWorldName, slumsRegionId);
        if (region == null) return false;
        return region.contains(BlockVector3.at(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
    }

    public boolean isInsideAnyAbyssalHole(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager rm = container.get(BukkitAdapter.adapt(loc.getWorld()));
            if (rm == null) return false;
            BlockVector3 vec = BlockVector3.at(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
            for (String regId : abyssalRegions) {
                ProtectedRegion reg = rm.getRegion(regId);
                if (reg != null && reg.contains(vec)) return true;
            }
            for (String holeId : List.of("hole1", "hole2")) {
                ProtectedRegion reg = rm.getRegion(holeId);
                if (reg != null && reg.contains(vec)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public @Nullable Location getSlumsSafeFallbackLoc() {
        World w = Bukkit.getWorld(slumsWorldName);
        if (w == null) return null;
        if (!bunkers.isEmpty()) {
            BunkerSpot b = bunkers.get(0);
            return new Location(w, b.x() + 0.5, b.y(), b.z() + 0.5);
        }
        return new Location(w, -15.0, 131.0, 260.0);
    }

    private void scanSlumsRegion(CommandSender sender, @Nullable String overrideWorld, @Nullable String overrideRegion) {
        String targetWorld = overrideWorld != null ? overrideWorld : slumsWorldName;
        String targetRegion = overrideRegion != null ? overrideRegion : slumsRegionId;
        World world = Bukkit.getWorld(targetWorld);
        if (world == null) {
            DCMessage.sendError(sender, "World &#FFFFFF" + targetWorld + " &#FCA5A5is not loaded.");
            return;
        }
        ProtectedRegion region = resolveRegion(targetWorld, targetRegion);
        if (region == null) {
            DCMessage.sendError(sender, "WorldGuard region &#FFFFFF" + targetRegion + " &#FCA5A5not found in &#FFFFFF" + targetWorld + "&#FCA5A5.");
            return;
        }

        this.slumsWorldName = world.getName();
        this.slumsRegionId = region.getId();

        // Preserve existing verified dead-drop landmark labels matched within 1 block
        List<DeadDropEntry> priorDrops = new ArrayList<>(deadDrops);

        pois.clear();
        manualSeats.clear();
        upperDecks.clear();
        ladders.clear();
        deadDrops.clear();

        BlockVector3 min = region.getMinimumPoint();
        BlockVector3 max = region.getMaximumPoint();
        int minY = Math.max(world.getMinHeight(), min.y());
        int maxY = Math.min(world.getMaxHeight() - 1, max.y());

        Set<Long> visitedLadderCols = new HashSet<>();
        Set<String> dedupeKeys = new HashSet<>();
        List<int[]> campfiresFound = new ArrayList<>();
        int poiIdx = 1;
        int ladderIdx = 1;
        int dropIdx = 1;

        // 1. Block scan inside polygon for Ladders (Y131 -> Y138 treehouses) & Campfires
        for (int x = min.x(); x <= max.x(); x++) {
            for (int z = min.z(); z <= max.z(); z++) {
                if (!region.contains(BlockVector3.at(x, minY, z))) continue;
                for (int y = minY; y <= maxY; y++) {
                    Block b = world.getBlockAt(x, y, z);
                    Material mat = b.getType();
                    if (mat == Material.CAMPFIRE || mat == Material.SOUL_CAMPFIRE) {
                        String key = "CAMP:" + x + "," + y + "," + z;
                        if (dedupeKeys.add(key)) {
                            pois.add(new ScannedPoi("poi_" + poiIdx++, PoiType.CAMPFIRE, mat.name(),
                                    x + 0.5, y, z + 0.5, 0f));
                            campfiresFound.add(new int[]{x, y, z});
                        }
                    } else if (mat == Material.WAXED_EXPOSED_COPPER_GRATE || mat == Material.EXPOSED_COPPER_GRATE) {
                        if (hasAdjacentTrapdoorOrCopper(b)) {
                            String cKey = "PIPE:" + (x >> 2) + "," + (y >> 1) + "," + (z >> 2);
                            if (dedupeKeys.add(cKey)) {
                                pois.add(new ScannedPoi("poi_" + poiIdx++, PoiType.COPPER_PIPE, mat.name().toLowerCase(Locale.ROOT),
                                        x + 0.5, y, z + 0.5, 0f));
                            }
                        }
                    } else if (mat == Material.WATER && isToxicWaterBlock(b)) {
                        String tKey = "TOXIC:" + (x >> 2) + "," + (y >> 1) + "," + (z >> 2);
                        if (dedupeKeys.add(tKey)) {
                            pois.add(new ScannedPoi("poi_" + poiIdx++, PoiType.TOXIC_WATER, "toxic_water",
                                    x + 0.5, y + 1.0, z + 0.5, 0f));
                        }
                    } else if ((mat == Material.PLAYER_HEAD || snHasShelf(mat)) && !b.getRelative(BlockFace.UP).getType().isSolid()) {
                        String key = "CUSHION:" + x + "," + y + "," + z;
                        if (dedupeKeys.add(key)) {
                            pois.add(new ScannedPoi("poi_" + poiIdx++, PoiType.CUSHION, "block:" + mat.name().toLowerCase(Locale.ROOT),
                                    x + 0.5, y, z + 0.5, 0f));
                        }
                    } else if (mat == Material.LADDER) {
                        long colKey = (((long) x) << 32) ^ (z & 0xFFFFFFFFL);
                        if (visitedLadderCols.contains(colKey)) continue;
                        int base = y;
                        while (base - 1 >= world.getMinHeight() && world.getBlockAt(x, base - 1, z).getType() == Material.LADDER) {
                            base--;
                        }
                        int top = y;
                        while (top + 1 < world.getMaxHeight() && world.getBlockAt(x, top + 1, z).getType() == Material.LADDER) {
                            top++;
                        }
                        if ((top - base) >= 1) {
                            String facing = b.getBlockData() instanceof Ladder lad ? lad.getFacing().name() : "NORTH";
                            ladders.add(new LadderLink("ladder_" + ladderIdx++, x, base, top, z, facing));
                            visitedLadderCols.add(colKey);
                        }
                    } else if (y >= 134 && (x & 3) == 0 && (z & 3) == 0 && mat.isSolid() && !mat.name().contains("LEAVES") && !mat.name().contains("MUSHROOM")) {
                        Material feet = b.getRelative(BlockFace.UP).getType();
                        Material head = b.getRelative(0, 2, 0).getType();
                        if (!feet.isOccluding() && !head.isOccluding() && !feet.name().contains("LEAVES") && !head.name().contains("LEAVES")) {
                            String dKey = "DECK:" + x + "," + (y + 1) + "," + z;
                            if (dedupeKeys.add(dKey)) {
                                double surfaceY = (mat.name().endsWith("_SLAB") || mat.name().endsWith("_STAIRS")) ? (y + 0.6) : (y + 1.0);
                                upperDecks.add(new MarchPoint(x + 0.5, surfaceY, z + 0.5));
                            }
                        }
                    }
                }
            }
        }

        // 1b. Detect real cushions/stools/heads/shelves/slabs placed around each campfire (never flat floor carpets!)
        for (int[] cf : campfiresFound) {
            int cx = cf[0], cy = cf[1], cz = cf[2];
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 4; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    if ((dx * dx + dz * dz) > 20) continue;
                    for (int dy = -1; dy <= 1; dy++) {
                        int sx = cx + dx, sy = cy + dy, sz = cz + dz;
                        Block seatB = world.getBlockAt(sx, sy, sz);
                        Material sm = seatB.getType();
                        String sn = sm.name();
                        boolean isCushionBlock = sm == Material.PLAYER_HEAD || sm == Material.PLAYER_WALL_HEAD
                                || snHasShelf(sm)
                                || sn.endsWith("_BED") || sn.endsWith("_STAIRS")
                                || (sn.endsWith("_SLAB") && !seatB.getRelative(BlockFace.UP).getType().isSolid())
                                || sm == Material.HAY_BLOCK;
                        if (!isCushionBlock) continue;
                        if (seatB.getRelative(BlockFace.UP).getType().isSolid()) continue;
                        String key = "CUSHION:" + sx + "," + sy + "," + sz;
                        if (!dedupeKeys.add(key)) continue;
                        float yawToFire = (float) Math.toDegrees(Math.atan2(-(cx - sx), cz - sz));
                        pois.add(new ScannedPoi("poi_" + poiIdx++, PoiType.CUSHION, "campfire_seat:" + sn.toLowerCase(Locale.ROOT),
                                sx + 0.5, sy, sz + 0.5, yawToFire));
                    }
                }
            }
        }
        // Preserve manually placed Seat Wand cushions
        pois.addAll(manualSeats);

        // 2. Entity & MyFurniture scan inside slums_main
        int minChunkX = min.x() >> 4;
        int maxChunkX = max.x() >> 4;
        int minChunkZ = min.z() >> 4;
        int maxChunkZ = max.z() >> 4;
        Set<UUID> seenEntities = new HashSet<>();

        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                Chunk chunk = world.getChunkAt(cx, cz);
                for (Entity ent : chunk.getEntities()) {
                    if (!seenEntities.add(ent.getUniqueId())) continue;
                    Location loc = ent.getLocation();
                    if (!region.contains(BlockVector3.at(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()))) continue;

                    String sourceId = null;
                    ResolvedFurniture mf = resolveMyFurniture(null, null, ent);
                    if (mf != null) {
                        sourceId = mf.id();
                        loc = mf.location();
                    } else {
                        ItemStack stack = null;
                        if (ent instanceof ItemFrame frame) {
                            stack = frame.getItem();
                        } else if (ent instanceof ItemDisplay disp) {
                            stack = disp.getItemStack();
                        } else if (ent instanceof ArmorStand as && as.getEquipment() != null) {
                            ItemStack helm = as.getEquipment().getHelmet();
                            stack = (helm != null && !helm.getType().isAir()) ? helm : as.getEquipment().getItemInMainHand();
                        }
                        if (stack != null && !stack.getType().isAir()) {
                            sourceId = resolveItemsAdderId(stack);
                        }
                    }

                    if (sourceId == null) continue;
                    PoiType type = classifyProp(sourceId);
                    if (type == null) continue;
                    String key = type.name() + ":" + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
                    if (!dedupeKeys.add(key)) continue;

                    if (type == PoiType.DEADDROP_BOX) {
                        int bx = loc.getBlockX();
                        int by = loc.getBlockY();
                        int bz = loc.getBlockZ();
                        String prevLabel = findMatchingLabel(priorDrops, bx, by, bz);
                        deadDrops.add(new DeadDropEntry("drop_" + dropIdx++, sourceId, bx, by, bz, prevLabel));
                    } else {
                        pois.add(new ScannedPoi("poi_" + poiIdx++, type, sourceId,
                                loc.getX(), loc.getY(), loc.getZ(), loc.getYaw()));
                    }
                }
            }
        }

        // 2b. Direct MyFurniture grid query (covers packet/non-entity Display furniture!)
        ensureMyFurnitureReflection();
        if (mfPlacedManagerInstance != null && mfPlacedNearMethod != null && mfPlacedGetIdMethod != null && mfPlacedGetLocMethod != null) {
            int midY = (minY + maxY) / 2;
            for (int gx = min.x(); gx <= max.x(); gx += 20) {
                for (int gz = min.z(); gz <= max.z(); gz += 20) {
                    Location probe = new Location(world, gx, midY, gz);
                    try {
                        Object nearObj = mfPlacedNearMethod.invoke(mfPlacedManagerInstance, probe, 24.0);
                        if (!(nearObj instanceof Iterable<?> it)) continue;
                        for (Object placed : it) {
                            if (placed == null) continue;
                            String fid = String.valueOf(mfPlacedGetIdMethod.invoke(placed));
                            Object rawLoc = mfPlacedGetLocMethod.invoke(placed);
                            if (!(rawLoc instanceof Location fl) || fl.getWorld() == null || !fl.getWorld().equals(world)) continue;
                            if (!region.contains(BlockVector3.at(fl.getBlockX(), fl.getBlockY(), fl.getBlockZ()))) continue;
                            PoiType type = classifyProp(fid);
                            if (type == null) continue;
                            String key = type.name() + ":" + fl.getBlockX() + "," + fl.getBlockY() + "," + fl.getBlockZ();
                            if (!dedupeKeys.add(key)) continue;
                            if (type == PoiType.DEADDROP_BOX) {
                                int bx = fl.getBlockX(), by = fl.getBlockY(), bz = fl.getBlockZ();
                                deadDrops.add(new DeadDropEntry("drop_" + dropIdx++, fid, bx, by, bz, findMatchingLabel(priorDrops, bx, by, bz)));
                            } else {
                                pois.add(new ScannedPoi("poi_" + poiIdx++, type, fid, fl.getX(), fl.getY(), fl.getZ(), fl.getYaw()));
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }

        saveConfig();
        long verifiedCount = deadDrops.stream().filter(DeadDropEntry::isVerified).count();
        DCMessage.sendGeneral(sender, "Scanned &#FFFFFF" + targetWorld + "/" + targetRegion
                + "&#0CBF93: POIs=&#FFFFFF" + pois.size()
                + "&#0CBF93, Ladders=&#FFFFFF" + ladders.size()
                + "&#0CBF93, Dead-Drop Boxes=&#FFFFFF" + deadDrops.size()
                + " &#7F8C8D(" + verifiedCount + " labeled)&#0CBF93.");
    }

    public List<ResolvedFurniture> scanMyFurnitureNear(Location probe, double radius) {
        List<ResolvedFurniture> out = new ArrayList<>();
        if (probe == null || probe.getWorld() == null || !Bukkit.getPluginManager().isPluginEnabled("MyFurniture")) {
            return out;
        }
        ensureMyFurnitureReflection();
        if (mfPlacedManagerInstance == null || mfPlacedNearMethod == null
                || mfPlacedGetIdMethod == null || mfPlacedGetLocMethod == null) {
            return out;
        }
        try {
            Object nearObj = mfPlacedNearMethod.invoke(mfPlacedManagerInstance, probe, radius);
            if (nearObj instanceof Iterable<?> it) {
                for (Object placed : it) {
                    if (placed == null) continue;
                    String fid = String.valueOf(mfPlacedGetIdMethod.invoke(placed));
                    Object rawLoc = mfPlacedGetLocMethod.invoke(placed);
                    if (rawLoc instanceof Location fl && fl.getWorld() != null) {
                        out.add(new ResolvedFurniture(fid, fl));
                    }
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public @Nullable String resolveItemsAdderItemId(@Nullable ItemStack stack) {
        return resolveItemsAdderId(stack);
    }

    public @Nullable PoiType classifyWorldProp(@Nullable String rawId) {
        return rawId != null ? classifyProp(rawId) : null;
    }

    private static @Nullable String findMatchingLabel(List<DeadDropEntry> prior, int x, int y, int z) {
        for (DeadDropEntry old : prior) {
            if (!old.isVerified()) continue;
            if (Math.abs(old.x() - x) <= 1 && Math.abs(old.y() - y) <= 1 && Math.abs(old.z() - z) <= 1) {
                return old.landmarkLabel();
            }
        }
        return null;
    }

    private @Nullable String resolveItemsAdderId(ItemStack stack) {
        initItemsAdderReflection();
        if (iaByItemStackMethod != null && iaGetNamespacedIdMethod != null) {
            try {
                Object cs = iaByItemStackMethod.invoke(null, stack);
                if (cs != null) {
                    Object id = iaGetNamespacedIdMethod.invoke(cs);
                    if (id != null) return String.valueOf(id);
                }
            } catch (Throwable ignored) {}
        }
        if (stack.hasItemMeta() && stack.getItemMeta().hasItemModel() && stack.getItemMeta().getItemModel() != null) {
            return stack.getItemMeta().getItemModel().toString();
        }
        return null;
    }

    private void initItemsAdderReflection() {
        if (iaChecked) return;
        iaChecked = true;
        if (!Bukkit.getPluginManager().isPluginEnabled("ItemsAdder")) return;
        try {
            Class<?> cs = Class.forName("dev.lone.itemsadder.api.CustomStack");
            iaByItemStackMethod = cs.getMethod("byItemStack", ItemStack.class);
            iaGetNamespacedIdMethod = cs.getMethod("getNamespacedID");
        } catch (Throwable ignored) {}
    }

    private static boolean snHasShelf(Material mat) {
        return mat.name().contains("CUSHION");
    }

    private static boolean hasAdjacentTrapdoorOrCopper(Block b) {
        for (BlockFace f : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN}) {
            String n = b.getRelative(f).getType().name();
            if (n.contains("TRAPDOOR") || n.contains("COPPER")) return true;
        }
        return false;
    }

    private static boolean isToxicWaterBlock(Block b) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                Material m = b.getRelative(dx, 0, dz).getType();
                Material below = b.getRelative(dx, -1, dz).getType();
                if (m == Material.MANGROVE_WOOD || m == Material.MANGROVE_LOG || m == Material.LILY_PAD
                        || below == Material.MAGMA_BLOCK || below == Material.MUD) {
                    return true;
                }
            }
        }
        return false;
    }

    private static @Nullable PoiType classifyProp(String rawId) {
        String id = rawId.toLowerCase(Locale.ROOT);
        if (id.contains("pizza")) return PoiType.PIZZA;
        if (id.contains("biohard") || id.contains("biohazard") || id.contains("barrel")) return PoiType.BARREL;
        if (id.contains("trash") || id.contains("bin") || id.contains("dumpster")) return PoiType.TRASH;
        if (id.contains("box_0") || id.contains("carton") || id.contains("robotbox") || id.contains("scifi_crate")) return PoiType.DEADDROP_BOX;
        if (id.contains("bench")) return PoiType.BENCH;
        if (id.contains("cushion") || id.contains("pillow") || id.contains("pouf")
                || id.contains("sofa") || id.contains("chair") || id.contains("stool")
                || id.contains("couch")) return PoiType.CUSHION;
        if (id.contains("campfire")) return PoiType.CAMPFIRE;
        if (id.contains("atm")) return PoiType.ATM;
        if (id.contains("telephone") || id.contains("phone")) return PoiType.TELEPHONE;
        if (id.contains("vending") || id.contains("newspaper")) return PoiType.VENDING;
        if (id.contains("sign") || id.contains("graffiti") || id.contains("hologram")) return PoiType.SIGN;
        return null;
    }

    /** Strictly resolves a direct MyFurniture target/block/entity hit or tight crosshair ray onto a registered scanner (no wall spillover). */
    public @Nullable ResolvedFurniture resolveExactScanner(@Nullable Player player, @Nullable Block block, @Nullable Entity entity) {
        boolean isBinding = player != null && pendingScannerBind.containsKey(player.getUniqueId());
        if (!Bukkit.getPluginManager().isPluginEnabled("MyFurniture")) {
            return resolveScannerByExactRay(player, block, 0.72);
        }
        ensureMyFurnitureReflection();
        try {
            Object placed = null;
            if (mfPlacedManagerInstance != null) {
                if (entity != null && mfPlacedByEntityMethod != null) {
                    placed = unwrapOptional(mfPlacedByEntityMethod.invoke(mfPlacedManagerInstance, entity));
                } else if (block != null && mfPlacedByBlockMethod != null) {
                    placed = unwrapOptional(mfPlacedByBlockMethod.invoke(mfPlacedManagerInstance, block));
                }
            }
            if (placed != null) {
                Object rawId = mfPlacedGetIdMethod != null ? mfPlacedGetIdMethod.invoke(placed) : null;
                Object rawLoc = mfPlacedGetLocMethod != null ? mfPlacedGetLocMethod.invoke(placed) : null;
                String id = rawId != null ? String.valueOf(rawId) : null;
                Location loc = (rawLoc instanceof Location l) ? l.clone()
                        : (block != null ? block.getLocation() : (entity != null ? entity.getLocation() : null));
                if (id != null && loc != null && loc.getWorld() != null && id.toLowerCase(Locale.ROOT).contains("scan")) {
                    if (isBinding || isNearRegisteredScanner(loc, 2.2)) {
                        return new ResolvedFurniture(id, loc);
                    }
                }
            }

            if (player != null) {
                // Wall-mounted MyFurniture ItemDisplays fire RIGHT_CLICK_BLOCK on the backing wall or RIGHT_CLICK_AIR:
                // use MyFurniture's exact display target raytrace first, then fallback to exact registered scanner ray.
                if (mfPlacedManagerInstance != null && mfTargetByPlayerMethod != null && mfTargetGetPlacedMethod != null) {
                    Object targetRes = unwrapOptional(mfTargetByPlayerMethod.invoke(mfPlacedManagerInstance, player));
                    if (targetRes != null) {
                        Object tPlaced = mfTargetGetPlacedMethod.invoke(targetRes);
                        if (tPlaced != null) {
                            Object rawId = mfPlacedGetIdMethod != null ? mfPlacedGetIdMethod.invoke(tPlaced) : null;
                            Object rawLoc = mfPlacedGetLocMethod != null ? mfPlacedGetLocMethod.invoke(tPlaced) : null;
                            String id = rawId != null ? String.valueOf(rawId) : null;
                            if (id != null && id.toLowerCase(Locale.ROOT).contains("scan")
                                    && rawLoc instanceof Location l && l.getWorld() != null
                                    && l.getWorld().equals(player.getWorld())
                                    && (isBinding || isNearRegisteredScanner(l, 2.2))) {
                                return new ResolvedFurniture(id, l.clone());
                            }
                        }
                    }
                }

                ResolvedFurniture byRay = resolveScannerByExactRay(player, block, 0.72);
                if (byRay != null) return byRay;
            }
            return null;
        } catch (Throwable ignored) {
            return resolveScannerByExactRay(player, block, 0.72);
        }
    }

    private boolean isNearRegisteredScanner(Location loc, double maxDist) {
        if (loc == null || loc.getWorld() == null) return false;
        String w = loc.getWorld().getName();
        double maxSq = maxDist * maxDist;
        for (PortalScanner ps : portalScanners.values()) {
            if (!w.equalsIgnoreCase(ps.world())) continue;
            double dSq = Math.pow(loc.getX() - ps.x(), 2) + Math.pow(loc.getY() - ps.y(), 2) + Math.pow(loc.getZ() - ps.z(), 2);
            if (dSq <= maxSq) return true;
        }
        return false;
    }

    private @Nullable ResolvedFurniture resolveScannerByExactRay(@Nullable Player player, @Nullable Block clickedBlock, double maxPerpDist) {
        if (player == null || portalScanners.isEmpty()) return null;
        Location eye = player.getEyeLocation();
        World w = eye.getWorld();
        if (w == null) return null;
        PortalScanner best = null;
        double bestPerpSq = maxPerpDist * maxPerpDist;
        for (PortalScanner ps : portalScanners.values()) {
            if (!w.getName().equalsIgnoreCase(ps.world())) continue;
            Location sLoc = new Location(w, ps.x(), ps.y(), ps.z());
            Location sCenter = new Location(w, Math.floor(ps.x()) + 0.5, Math.floor(ps.y()) + 0.5, Math.floor(ps.z()) + 0.5);
            Double p1 = rayPerpDistSqIfWithinReach(eye, sLoc, clickedBlock, 4.8);
            Double p2 = rayPerpDistSqIfWithinReach(eye, sCenter, clickedBlock, 4.8);
            Double perpSq = (p1 != null && p2 != null) ? Double.valueOf(Math.min(p1, p2)) : (p1 != null ? p1 : p2);
            if (perpSq != null && perpSq <= bestPerpSq) {
                bestPerpSq = perpSq;
                best = ps;
            }
        }
        return best != null ? new ResolvedFurniture("scifi_bedroom_decoration_scan", new Location(w, best.x(), best.y(), best.z())) : null;
    }

    private static boolean rayHitsPoint(Location eye, Location pt, @Nullable Block clickedBlock, double maxPerpDist, double maxReach) {
        Double perpSq = rayPerpDistSqIfWithinReach(eye, pt, clickedBlock, maxReach);
        return perpSq != null && perpSq <= (maxPerpDist * maxPerpDist);
    }

    private static @Nullable Double rayPerpDistSqIfWithinReach(Location eye, Location pt, @Nullable Block clickedBlock, double maxReach) {
        Vector dir = eye.getDirection().normalize();
        Vector toPt = pt.toVector().subtract(eye.toVector());
        double t = toPt.dot(dir);
        if (t < 0.1 || t > maxReach) return null;
        if (clickedBlock != null) {
            double wallDist = clickedBlock.getLocation().add(0.5, 0.5, 0.5).distance(eye);
            if (t > wallDist + 0.65) return null; // Never trigger scanner hidden behind a closer solid wall
        }
        Vector closest = eye.toVector().add(dir.multiply(t));
        return closest.distanceSquared(pt.toVector());
    }

    public @Nullable ResolvedFurniture resolveMyFurniture(@Nullable Player player, @Nullable Block block, @Nullable Entity entity) {
        if (!Bukkit.getPluginManager().isPluginEnabled("MyFurniture")) return null;
        ensureMyFurnitureReflection();
        if (mfPlacedManagerInstance == null) return null;
        try {
            Object placed = null;
            if (entity != null && mfPlacedByEntityMethod != null) {
                placed = unwrapOptional(mfPlacedByEntityMethod.invoke(mfPlacedManagerInstance, entity));
            }
            if (placed == null && block != null && mfPlacedByBlockMethod != null) {
                placed = unwrapOptional(mfPlacedByBlockMethod.invoke(mfPlacedManagerInstance, block));
            }
            if (placed == null && player != null && mfTargetByPlayerMethod != null && mfTargetGetPlacedMethod != null) {
                Object targetRes = unwrapOptional(mfTargetByPlayerMethod.invoke(mfPlacedManagerInstance, player));
                if (targetRes != null) placed = mfTargetGetPlacedMethod.invoke(targetRes);
            }
            if (placed == null && block != null && mfPlacedNearMethod != null) {
                Object nearObj = mfPlacedNearMethod.invoke(mfPlacedManagerInstance, block.getLocation().add(0.5, 0.5, 0.5), 1.65);
                if (nearObj instanceof Iterable<?> it) {
                    for (Object cand : it) {
                        if (cand != null) { placed = cand; break; }
                    }
                }
            }
            if (placed == null) return null;
            Object rawId = mfPlacedGetIdMethod != null ? mfPlacedGetIdMethod.invoke(placed) : null;
            Object rawLoc = mfPlacedGetLocMethod != null ? mfPlacedGetLocMethod.invoke(placed) : null;
            String id = rawId != null ? String.valueOf(rawId) : null;
            Location loc = (rawLoc instanceof Location l) ? l.clone()
                    : (block != null ? block.getLocation() : (entity != null ? entity.getLocation() : null));
            if (id == null || loc == null || loc.getWorld() == null) return null;
            return new ResolvedFurniture(id, loc);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void ensureMyFurnitureReflection() {
        if (mfReflectionInit) return;
        mfReflectionInit = true;
        if (!Bukkit.getPluginManager().isPluginEnabled("MyFurniture")) return;
        try {
            Class<?> mgrCls = Class.forName("com.ssomar.myfurniture.furniture.placedfurniture.FurniturePlacedManager");
            mfPlacedManagerInstance = mgrCls.getMethod("getInstance").invoke(null);
            mfTargetByPlayerMethod = mgrCls.getMethod("getFurniturePlacedDisplayTargetByPlayer", Player.class);
            mfPlacedByBlockMethod = mgrCls.getMethod("getFurniturePlaced", Block.class);
            mfPlacedByEntityMethod = mgrCls.getMethod("getFurniturePlaced", Entity.class);
            try { mfPlacedNearMethod = mgrCls.getMethod("getFurniturePlacedNear", Location.class, double.class); } catch (Throwable ignored) {}
            mfTargetGetPlacedMethod = Class.forName("com.ssomar.myfurniture.furniture.placedfurniture.TargetResult").getMethod("getFurniturePlaced");
            Class<?> placedCls = Class.forName("com.ssomar.myfurniture.furniture.placedfurniture.FurniturePlaced");
            mfPlacedGetIdMethod = placedCls.getMethod("getFurnitureID");
            mfPlacedGetLocMethod = placedCls.getMethod("getLocation");
        } catch (Throwable ignored) {}
    }

    private static @Nullable Object unwrapOptional(@Nullable Object obj) {
        if (obj instanceof Optional<?> opt) return opt.orElse(null);
        return obj;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPendingScannerBlockClick(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        String doorId = pendingScannerBind.get(event.getPlayer().getUniqueId());
        if (doorId == null) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_AIR) return;
        ResolvedFurniture rf = resolveExactScanner(event.getPlayer(), event.getClickedBlock(), null);
        if (rf == null) return;
        event.setCancelled(true);
        bindScannerAt(event.getPlayer(), doorId, rf.location());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPendingScannerEntityClick(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        String doorId = pendingScannerBind.get(event.getPlayer().getUniqueId());
        if (doorId == null) return;
        ResolvedFurniture rf = resolveExactScanner(event.getPlayer(), null, event.getRightClicked());
        if (rf == null) return;
        event.setCancelled(true);
        bindScannerAt(event.getPlayer(), doorId, rf.location());
    }

    private void bindScannerAt(Player p, String doorId, Location loc) {
        pendingScannerBind.remove(p.getUniqueId());
        justBoundScannerUntilMs.put(p.getUniqueId(), System.currentTimeMillis() + 500L);
        String key = doorId.toLowerCase(Locale.ROOT);
        portalScanners.put(key, new PortalScanner(key, loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ()));
        saveConfig();
        loc.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, loc.clone().add(0, 0.5, 0), 16, 0.25, 0.25, 0.25, 0.02);
        DCMessage.sendGeneral(p, "Bound scanner (&#FFFFFFscifi_bedroom_decoration_scan&#0CBF93) to &#FFFFFF" + key
                + " &#0CBF93@ (&#FFFFFF" + round2(loc.getX()) + ", " + round2(loc.getY()) + ", " + round2(loc.getZ()) + "&#0CBF93).");
    }

    public static String describeDoorBlocks(@Nullable DoorGate dg) {
        if (dg == null || dg.blocks().isEmpty()) return "none";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < dg.blocks().size(); i++) {
            BlockCoord bc = dg.blocks().get(i);
            if (i > 0) sb.append(", ");
            sb.append("(").append(bc.x()).append(",").append(bc.y()).append(",").append(bc.z()).append(")");
        }
        return sb.toString();
    }

    public static void highlightDoorBlocks(@Nullable DoorGate dg) {
        if (dg == null) return;
        for (BlockCoord bc : dg.blocks()) {
            Block b = bc.resolveBlock();
            if (b != null && b.getWorld() != null) {
                b.getWorld().spawnParticle(Particle.END_ROD, b.getLocation().add(0.5, 0.5, 0.5), 6, 0.25, 0.25, 0.25, 0.01);
            }
        }
    }

    private @Nullable DoorGate captureDoorBlocks(Player p, String id, int width, int height) {
        Block target = p.getTargetBlockExact(8);
        if (target == null || target.getType().isAir()) {
            DCMessage.sendError(p, "Look directly at the wall/door block (within 8 blocks).");
            return null;
        }
        Block base = target;
        if (height > 2) {
            while (!base.getRelative(BlockFace.DOWN).getType().isAir()
                    && base.getRelative(BlockFace.DOWN).getType() == target.getType()) {
                base = base.getRelative(BlockFace.DOWN);
            }
        } else {
            // Detect 2-block doorway opening cleanly whether aiming at bottom block, top block, or lintel above it
            BlockFace hitFace = p.getTargetBlockFace(8);
            Block front = (hitFace != null && hitFace.getModY() == 0) ? target.getRelative(hitFace) : null;
            if (front != null) {
                if (front.getRelative(0, -1, 0).getType().isSolid()) {
                    base = target; // aimed at bottom doorway block
                } else if (front.getRelative(0, -2, 0).getType().isSolid()) {
                    base = target.getRelative(BlockFace.DOWN); // aimed at top doorway block
                } else if (front.getRelative(0, -3, 0).getType().isSolid()) {
                    base = target.getRelative(0, -2, 0); // aimed at header block directly above 2-block door
                }
            }
            if (base.getY() == target.getY() && target.getRelative(BlockFace.UP).getType().isAir()
                    && !target.getRelative(BlockFace.DOWN).getType().isAir()) {
                base = target.getRelative(BlockFace.DOWN);
            }
        }

        // Lateral axis perpendicular to player's look direction for multi-wide gates
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 0.01) dir = new Vector(0, 0, 1);
        dir.normalize();
        BlockFace sideFace = Math.abs(dir.getX()) > Math.abs(dir.getZ()) ? BlockFace.SOUTH : BlockFace.EAST;

        List<BlockCoord> coords = new ArrayList<>();
        double sumX = 0, sumY = 0, sumZ = 0;
        for (int wIdx = 0; wIdx < width; wIdx++) {
            Block colBase = base;
            if (wIdx == 1) {
                Block candPos = base.getRelative(sideFace);
                Block candNeg = base.getRelative(sideFace.getOppositeFace());
                colBase = !candPos.getType().isAir() ? candPos : candNeg;
            }
            for (int yOff = 0; yOff < height; yOff++) {
                Block b = colBase.getRelative(0, yOff, 0);
                coords.add(new BlockCoord(b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), b.getBlockData().getAsString()));
                sumX += b.getX() + 0.5;
                sumY += b.getY();
                sumZ += b.getZ() + 0.5;
            }
        }
        if (coords.isEmpty()) return null;
        return new DoorGate(id, base.getWorld().getName(),
                sumX / coords.size(), base.getY(), sumZ / coords.size(),
                p.getLocation().getYaw(), coords);
    }

    // =========================================================================
    // Abyssal Sump Physical Mining Drops (Purity System, Pre-Recycling)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAbyssalVeinBreak(BlockBreakEvent event) {
        Player p = event.getPlayer();
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;
        Block block = event.getBlock();
        Location loc = block.getLocation();
        if (!isInsideAbyssalRegion(loc)) return;

        ItemStack tool = p.getInventory().getItemInMainHand();
        if (tool.hasItemMeta() && tool.getItemMeta().hasEnchant(Enchantment.SILK_TOUCH)) return;

        String dropItemId = mapAbyssalBlockToIngredient(block.getType());
        if (dropItemId == null) return;

        ItemModule itemMod = plugin.getItemModule();
        if (itemMod == null) return;

        double fortuneFactor = resolveAbyssalLuck(p);
        IngredientPurity.Grade rolled = IngredientPurity.rollDropGrade(fortuneFactor);
        ItemStack stack = itemMod.getItemRegistry().createItemStack(dropItemId, 1, rolled);
        if (stack == null) return;

        event.setDropItems(false);
        loc.getWorld().dropItemNaturally(loc.clone().add(0.5, 0.35, 0.5), stack);
    }

    private boolean isInsideAbyssalRegion(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null || abyssalRegions.isEmpty()) return false;
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager rm = container.get(BukkitAdapter.adapt(loc.getWorld()));
            if (rm == null) return false;
            BlockVector3 vec = BlockVector3.at(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
            for (String regId : abyssalRegions) {
                ProtectedRegion reg = rm.getRegion(regId);
                if (reg != null && reg.contains(vec)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static @Nullable String mapAbyssalBlockToIngredient(Material mat) {
        return switch (mat) {
            case PRISMARINE, DARK_PRISMARINE, PRISMARINE_BRICKS, SEA_LANTERN -> "kouroush_vein_shard";
            case RAW_COPPER_BLOCK, COPPER_ORE, DEEPSLATE_COPPER_ORE, OXIDIZED_COPPER, WEATHERED_COPPER -> "kouroush_ore_chunk";
            case DEEPSLATE, COBBLED_DEEPSLATE, TUFF, BLACKSTONE -> "abyssal_sump_stone";
            case SCULK, SCULK_VEIN, MUD, MUDDY_MANGROVE_ROOTS -> "sump_trench_residue";
            default -> null;
        };
    }

    private double resolveAbyssalLuck(Player player) {
        ItemModule mod = plugin.getItemModule();
        if (mod == null || mod.getStatAggregator() == null) return 0.0;
        var snap = mod.getStatAggregator().getSnapshot(player);
        double prosperity = snap != null ? snap.get(ItemStat.PROSPERITY) : 0.0;
        return Math.max(0.0, prosperity / 50.0);
    }

    // =========================================================================
    // Admin Wands (Bunker Safe Spots & March Spine)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onWandInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir() || !hand.hasItemMeta()) return;
        var pdc = hand.getItemMeta().getPersistentDataContainer();

        boolean isBunker = pdc.has(keyBunkerWand, PersistentDataType.BYTE);
        boolean isMarch = pdc.has(keyMarchWand, PersistentDataType.BYTE);
        boolean isSeat = pdc.has(keySeatWand, PersistentDataType.BYTE);
        String bikeTarget = pdc.get(keyBikePlacer, PersistentDataType.STRING);
        if (!isBunker && !isMarch && !isSeat && bikeTarget == null) return;

        event.setCancelled(true);
        if (!p.hasPermission("dragoncote.admin") && !p.hasPermission("dcessentials.admin")) return;

        Action action = event.getAction();
        if (isMarch && p.isSneaking() && (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK)) {
            MarchWandMode cur = marchWandModes.getOrDefault(p.getUniqueId(), MarchWandMode.WAYPOINT);
            MarchWandMode next = switch (cur) {
                case BARRACKS_SPAWN -> MarchWandMode.BARRACKS_DOOR;
                case BARRACKS_DOOR -> MarchWandMode.WAYPOINT;
                case WAYPOINT -> MarchWandMode.BARRACKS_SPAWN;
            };
            marchWandModes.put(p.getUniqueId(), next);
            String desc = switch (next) {
                case BARRACKS_SPAWN -> "Mode [1/3]: &#38BDF8Barracks Spawn Room &8(Right-click floor inside barracks room)";
                case BARRACKS_DOOR -> "Mode [2/3]: &#FBBF24Barracks Door Blocks &8(Right-click individual door blocks to toggle; Left-click to clear)";
                case WAYPOINT -> "Mode [3/3]: &#EF4444March Avenue Waypoints &8(Right-click street spine; Left-click to preview)";
            };
            DCMessage.sendInfo(p, desc);
            return;
        }

        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.LEFT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;

        if (isSeat) {
            ResolvedFurniture rf = resolveMyFurniture(p, clicked, null);
            String label = rf != null ? rf.id() : clicked.getType().name().toLowerCase(Locale.ROOT);
            Location seatLoc = rf != null ? rf.location() : clicked.getLocation().add(0.5, 0.0, 0.5);
            toggleManualSeat(p, seatLoc, label, p.isSneaking());
            return;
        }
        if (bikeTarget != null && action == Action.RIGHT_CLICK_BLOCK) {
            int colon = bikeTarget.indexOf(':');
            String kind = colon > 0 ? bikeTarget.substring(0, colon) : "ship";
            String id = (colon > 0 ? bikeTarget.substring(colon + 1) : bikeTarget).toLowerCase(Locale.ROOT);
            Location placeLoc = clicked.getLocation().add(0.5, clicked.getType() == Material.BARRIER ? 0.5 : 1.0, 0.5);
            placeLoc.setYaw(p.getLocation().getYaw());
            placeLoc.setPitch(0f);
            PortalPoint pt = new PortalPoint(id, placeLoc.getWorld().getName(), placeLoc.getX(), placeLoc.getY(), placeLoc.getZ(), placeLoc.getYaw(), 0f);
            if ("exit".equalsIgnoreCase(kind)) {
                portalExits.put(id, pt);
            } else {
                portalShips.put(id, pt);
                portalDoors.putIfAbsent(id, pt);
            }
            if (operationsService != null) operationsService.syncShipHolograms();
            saveConfig();
            placeLoc.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, placeLoc.clone().add(0, 0.7, 0), 16, 0.3, 0.3, 0.3, 0.04);
            p.playSound(placeLoc, Sound.BLOCK_ANVIL_PLACE, 0.65f, 1.35f);
            DCMessage.sendGeneral(p, "Placed parked Sci-Fi Bike (" + ("exit".equalsIgnoreCase(kind) ? "Return Exit" : "Bay Shuttle")
                    + ") &#FFFFFF" + id + " &#0CBF93@ (" + round2(placeLoc.getX()) + ", " + round2(placeLoc.getY()) + ", " + round2(placeLoc.getZ()) + ").");
            return;
        }

        Location spot = clicked.getLocation().add(0.5, 1.0, 0.5);
        spot.setYaw(p.getLocation().getYaw());

        if (!isInsideSlums(spot)) {
            DCMessage.sendError(p, "Spot is outside WorldGuard region &#FFFFFF" + slumsRegionId + " &#FCA5A5in &#FFFFFF" + slumsWorldName + "&#FCA5A5.");
            return;
        }

        if (isBunker) {
            handleBunkerWandClick(p, spot, action);
        } else {
            handleMarchWandClick(p, clicked, spot, action);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSeatWandEntityClick(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir() || !hand.hasItemMeta()) return;
        if (!hand.getItemMeta().getPersistentDataContainer().has(keySeatWand, PersistentDataType.BYTE)) return;
        event.setCancelled(true);
        if (!p.hasPermission("dragoncote.admin") && !p.hasPermission("dcessentials.admin")) return;

        Entity ent = event.getRightClicked();
        ResolvedFurniture rf = resolveMyFurniture(p, null, ent);
        String label = rf != null ? rf.id() : ent.getType().name().toLowerCase(Locale.ROOT);
        Location seatLoc = rf != null ? rf.location() : ent.getLocation();
        toggleManualSeat(p, seatLoc, label, p.isSneaking());
    }

    private void toggleManualSeat(Player p, Location loc, String sourceLabel, boolean removeMode) {
        if (!isInsideSlums(loc)) {
            DCMessage.sendError(p, "Seat spot must be inside &#FFFFFF" + slumsRegionId + "&#FCA5A5.");
            return;
        }
        for (int i = 0; i < manualSeats.size(); i++) {
            ScannedPoi existing = manualSeats.get(i);
            double dSq = Math.pow(existing.x() - loc.getX(), 2) + Math.pow(existing.y() - loc.getY(), 2) + Math.pow(existing.z() - loc.getZ(), 2);
            if (dSq <= 1.2 * 1.2) {
                if (removeMode) {
                    manualSeats.remove(i);
                    pois.removeIf(sp -> sp.id().equals(existing.id()));
                    saveConfig();
                    DCMessage.sendWarning(p, "Removed manual cushion seat &#FFFFFF" + existing.id() + " &#FDE047(" + existing.sourceId() + ").");
                } else {
                    DCMessage.sendInfo(p, "Already registered as seat &#FFFFFF" + existing.id() + " &#BAE6FD[" + sourceLabel + "]. Sneak+Right-Click to remove.");
                }
                return;
            }
        }
        float yaw = p.getLocation().getYaw();
        // Auto-face nearest campfire within 5 blocks if present
        double bestFire = 25.0;
        for (ScannedPoi sp : pois) {
            if (sp.type() != PoiType.CAMPFIRE) continue;
            double d = Math.pow(sp.x() - loc.getX(), 2) + Math.pow(sp.z() - loc.getZ(), 2);
            if (d < bestFire) {
                bestFire = d;
                yaw = (float) Math.toDegrees(Math.atan2(-(sp.x() - loc.getX()), sp.z() - loc.getZ()));
            }
        }
        String id = "mseat_" + (manualSeats.size() + 1) + "_" + (System.currentTimeMillis() % 1000);
        ScannedPoi seat = new ScannedPoi(id, PoiType.CUSHION, "manual:" + sourceLabel, loc.getX(), loc.getY(), loc.getZ(), yaw);
        manualSeats.add(seat);
        pois.add(seat);
        saveConfig();
        loc.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, loc.clone().add(0, 0.5, 0), 12, 0.2, 0.2, 0.2, 0.01);
        DCMessage.sendGeneral(p, "Registered Cushion Seat &#FFFFFF" + id + " &#0CBF93[&#FFFFFF" + sourceLabel + "&#0CBF93].");
    }

    private void tickBunkerWandHighlights() {
        World w = Bukkit.getWorld(slumsWorldName);
        if (w == null || bunkers.isEmpty()) return;
        for (Player p : w.getPlayers()) {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (hand.getType().isAir() || !hand.hasItemMeta()) continue;
            if (!hand.getItemMeta().getPersistentDataContainer().has(keyBunkerWand, PersistentDataType.BYTE)) continue;
            if (!p.hasPermission("dragoncote.admin") && !p.hasPermission("dcessentials.admin")) continue;

            Location pLoc = p.getLocation();
            BunkerSpot nearest = null;
            double bestDistSq = 36.0; // 6m ActionBar callout radius
            for (BunkerSpot b : bunkers) {
                double dSq = Math.pow(b.x() - pLoc.getX(), 2) + Math.pow(b.y() - pLoc.getY(), 2) + Math.pow(b.z() - pLoc.getZ(), 2);
                if (dSq <= 64.0 * 64.0) {
                    Location base = new Location(w, b.x(), b.y(), b.z());
                    w.spawnParticle(Particle.HAPPY_VILLAGER, base.clone().add(0, 0.35, 0), 4, 0.25, 0.12, 0.25, 0.0);
                    w.spawnParticle(Particle.END_ROD, base.clone().add(0, 1.35, 0), 3, 0.04, 0.75, 0.04, 0.0);
                }
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    nearest = b;
                }
            }
            if (nearest != null) {
                p.sendActionBar(ColorUtil.toComponent("&#34D399◈ Bunker &f" + nearest.id()
                        + " &7(" + (int) nearest.x() + "," + (int) nearest.y() + "," + (int) nearest.z()
                        + ", cap " + nearest.capacity() + ") &8| &#FDE047Sneak+Right-Click to remove"));
            }
        }
    }

    private void handleBunkerWandClick(Player p, Location spot, Action action) {
        if (action == Action.LEFT_CLICK_BLOCK) {
            int idx = findNearestBunkerIndex(spot, 3.2);
            if (idx < 0) {
                DCMessage.sendInfo(p, "No Bunker spot within 3.2 blocks. Right-click to add one.");
                return;
            }
            BunkerSpot cur = bunkers.get(idx);
            int nextCap = (cur.capacity() % 3) + 1;
            bunkers.set(idx, new BunkerSpot(cur.id(), cur.x(), cur.y(), cur.z(), cur.yaw(), nextCap));
            saveConfig();
            DCMessage.sendGeneral(p, "Bunker &#FFFFFF" + cur.id() + " &#0CBF93capacity set to &#FFFFFF" + nextCap + " NPC(s)&#0CBF93.");
            return;
        }

        if (p.isSneaking()) {
            int idx = findNearestBunkerIndex(spot, 3.2);
            if (idx >= 0) {
                BunkerSpot removed = bunkers.remove(idx);
                saveConfig();
                DCMessage.sendWarning(p, "Removed Bunker spot &#FFFFFF" + removed.id() + "&#FDE047.");
            } else {
                DCMessage.sendInfo(p, "No Bunker spot within 3.2 blocks to remove (or use /lc slums bunkers del <id>).");
            }
            return;
        }

        String id = "bunker_" + (bunkers.size() + 1);
        Set<String> used = new HashSet<>();
        for (BunkerSpot b : bunkers) used.add(b.id());
        int n = 1;
        while (used.contains("bunker_" + n)) n++;
        id = "bunker_" + n;

        bunkers.add(new BunkerSpot(id, spot.getX(), spot.getY(), spot.getZ(), spot.getYaw(), 2));
        saveConfig();
        spot.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, spot.clone().add(0, 0.5, 0), 12, 0.25, 0.25, 0.25, 0.02);
        DCMessage.sendGeneral(p, "Added Bunker spot &#FFFFFF" + id + " &#0CBF93(cap 2) at &#FFFFFF"
                + spot.getBlockX() + ", " + spot.getBlockY() + ", " + spot.getBlockZ() + "&#0CBF93.");
    }

    private void handleMarchWandClick(Player p, Block clicked, Location spot, Action action) {
        MarchWandMode mode = marchWandModes.getOrDefault(p.getUniqueId(), MarchWandMode.WAYPOINT);

        if (mode == MarchWandMode.BARRACKS_SPAWN) {
            if (action == Action.LEFT_CLICK_BLOCK) {
                previewMarchRoute(p);
                return;
            }
            marchBarracksSpawn = new PortalPoint("barracks_spawn", spot.getWorld().getName(),
                    spot.getX(), spot.getY(), spot.getZ(), p.getLocation().getYaw(), 0f);
            saveConfig();
            spot.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, spot.clone().add(0, 0.5, 0), 14, 0.25, 0.3, 0.25, 0.02);
            DCMessage.sendGeneral(p, "Set Barracks Room Spawn @ &#FFFFFF"
                    + spot.getBlockX() + ", " + spot.getBlockY() + ", " + spot.getBlockZ() + "&#0CBF93.");
            return;
        }

        if (mode == MarchWandMode.BARRACKS_DOOR) {
            if (action == Action.LEFT_CLICK_BLOCK) {
                marchBarracksDoor = null;
                saveConfig();
                DCMessage.sendWarning(p, "Cleared Barracks Entry Door blocks.");
                return;
            }
            toggleSingleBlockInMarchDoor(p, clicked);
            return;
        }

        if (action == Action.LEFT_CLICK_BLOCK) {
            previewMarchRoute(p);
            return;
        }
        if (p.isSneaking()) {
            if (marchRoute.isEmpty()) {
                DCMessage.sendInfo(p, "March route is already empty.");
                return;
            }
            marchRoute.remove(marchRoute.size() - 1);
            saveConfig();
            DCMessage.sendWarning(p, "Removed last March waypoint. Total remaining: &#FFFFFF" + marchRoute.size() + "&#FDE047.");
            previewMarchRoute(p);
            return;
        }

        if (!marchRoute.isEmpty()) {
            MarchPoint prev = marchRoute.get(marchRoute.size() - 1);
            double distSq = Math.pow(spot.getX() - prev.x(), 2) + Math.pow(spot.getZ() - prev.z(), 2);
            if (distSq < 4.0) {
                DCMessage.sendWarning(p, "Place March waypoints at least &#FFFFFF2 blocks &#FDE047apart.");
                return;
            }
        }
        marchRoute.add(new MarchPoint(spot.getX(), spot.getY(), spot.getZ()));
        saveConfig();
        DCMessage.sendGeneral(p, "Added March waypoint &#FFFFFF#" + marchRoute.size() + " &#0CBF93at &#FFFFFF"
                + spot.getBlockX() + ", " + spot.getBlockY() + ", " + spot.getBlockZ() + "&#0CBF93.");
        previewMarchRoute(p);
    }

    private void toggleSingleBlockInMarchDoor(Player p, Block b) {
        List<BlockCoord> list = marchBarracksDoor != null ? new ArrayList<>(marchBarracksDoor.blocks()) : new ArrayList<>();
        int removedIdx = -1;
        for (int i = 0; i < list.size(); i++) {
            BlockCoord bc = list.get(i);
            if (bc.x() == b.getX() && bc.y() == b.getY() && bc.z() == b.getZ()) {
                removedIdx = i;
                break;
            }
        }
        if (removedIdx >= 0) {
            list.remove(removedIdx);
        } else {
            list.add(new BlockCoord(b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), b.getBlockData().getAsString()));
        }
        if (list.isEmpty()) {
            marchBarracksDoor = null;
        } else {
            double sx = 0, minY = Double.MAX_VALUE, sz = 0;
            for (BlockCoord bc : list) {
                sx += bc.x() + 0.5;
                if (bc.y() < minY) minY = bc.y();
                sz += bc.z() + 0.5;
            }
            marchBarracksDoor = new DoorGate("entry", b.getWorld().getName(),
                    sx / list.size(), minY, sz / list.size(), p.getLocation().getYaw(), list);
        }
        saveConfig();
        highlightDoorBlocks(marchBarracksDoor);
        DCMessage.sendGeneral(p, (removedIdx >= 0 ? "Removed" : "Added") + " door block (" + b.getX() + "," + b.getY() + "," + b.getZ()
                + ") — Barracks Door blocks: &#FFFFFF" + list.size() + "&#0CBF93.");
    }

    private void previewMarchRoute(Player viewer) {
        World w = viewer.getWorld();
        if (marchBarracksSpawn != null && w.getName().equalsIgnoreCase(marchBarracksSpawn.world())) {
            w.spawnParticle(Particle.HAPPY_VILLAGER, marchBarracksSpawn.x(), marchBarracksSpawn.y() + 0.8, marchBarracksSpawn.z(), 14, 0.25, 0.3, 0.25, 0.02);
        }
        highlightDoorBlocks(marchBarracksDoor);
        highlightDoorBlocks(marchExitDoor);
        for (int i = 0; i < marchRoute.size(); i++) {
            MarchPoint a = marchRoute.get(i);
            w.spawnParticle(Particle.FLAME, a.x(), a.y() + 0.5, a.z(), 8, 0.1, 0.2, 0.1, 0.0);
            if (i + 1 < marchRoute.size()) {
                MarchPoint b = marchRoute.get(i + 1);
                double dist = Math.sqrt(Math.pow(b.x() - a.x(), 2) + Math.pow(b.y() - a.y(), 2) + Math.pow(b.z() - a.z(), 2));
                int steps = Math.max(2, (int) Math.ceil(dist * 2));
                for (int s = 0; s <= steps; s++) {
                    double t = s / (double) steps;
                    w.spawnParticle(Particle.ELECTRIC_SPARK,
                            a.x() + (b.x() - a.x()) * t,
                            a.y() + 0.35 + (b.y() - a.y()) * t,
                            a.z() + (b.z() - a.z()) * t,
                            1, 0, 0, 0, 0);
                }
            }
        }
    }

    private int findNearestBunkerIndex(Location loc, double maxDist) {
        double best = maxDist * maxDist;
        int bestIdx = -1;
        for (int i = 0; i < bunkers.size(); i++) {
            BunkerSpot b = bunkers.get(i);
            double d = Math.pow(b.x() - loc.getX(), 2) + Math.pow(b.y() - loc.getY(), 2) + Math.pow(b.z() - loc.getZ(), 2);
            if (d <= best) {
                best = d;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private void giveWand(Player p, boolean bunker) {
        ItemStack wand = new ItemStack(bunker ? Material.AMETHYST_SHARD : Material.BLAZE_ROD);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(bunker
                    ? "<#34D399>&lSlums Bunker Wand"
                    : "<#EF4444>&lSlums March Route Wand"));
            List<Component> lore = bunker ? List.of(
                    ColorUtil.toItemComponent("&7Right-click inside &fslums_main &7to add a Bunker spot"),
                    ColorUtil.toItemComponent("&7Left-click near a spot to cycle capacity (1-3 NPCs)"),
                    ColorUtil.toItemComponent("&7Sneak + Right-click to remove nearest Bunker spot")
            ) : List.of(
                    ColorUtil.toItemComponent("&7Sneak + Left-Click anywhere to cycle 3 Modes:"),
                    ColorUtil.toItemComponent("&b1. Barracks Spawn &8| &e2. Toggle Door Blocks"),
                    ColorUtil.toItemComponent("&c3. March Avenue Waypoints &7(Left-click = Preview)")
            );
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(bunker ? keyBunkerWand : keyMarchWand, PersistentDataType.BYTE, (byte) 1);
            wand.setItemMeta(meta);
        }
        p.getInventory().addItem(wand);
        DCMessage.sendGeneral(p, "Delivered &#FFFFFF" + (bunker ? "Slums Bunker Wand" : "Slums March Route Wand") + "&#0CBF93.");
    }

    private void giveSeatWand(Player p) {
        ItemStack wand = new ItemStack(Material.FEATHER);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent("&#38BDF8&lSlums Seat & Cushion Wand"));
            meta.lore(List.of(
                    ColorUtil.toItemComponent("&7Right-click any black cushion / stool / block to register"),
                    ColorUtil.toItemComponent("&7Auto-faces nearest campfire & prints exact ID/Material"),
                    ColorUtil.toItemComponent("&7Sneak + Right-click to remove a registered seat")
            ));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(keySeatWand, PersistentDataType.BYTE, (byte) 1);
            wand.setItemMeta(meta);
        }
        p.getInventory().addItem(wand);
        DCMessage.sendGeneral(p, "Delivered &#FFFFFFSlums Seat & Cushion Wand&#0CBF93.");
    }

    // =========================================================================
    // Command Handling (/lowercity slums <...>)
    // =========================================================================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(sender, "You lack permission to manage LowerCity Slums.");
            return true;
        }
        if (args.length == 0) {
            sendHelp(sender, label);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "scan" -> scanSlumsRegion(sender, args.length >= 2 ? args[1] : null, args.length >= 3 ? args[2] : null);
            case "bunkerwand" -> {
                if (!(sender instanceof Player p)) { DCMessage.sendError(sender, "Run in-game."); return true; }
                giveWand(p, true);
            }
            case "marchwand" -> {
                if (!(sender instanceof Player p)) { DCMessage.sendError(sender, "Run in-game."); return true; }
                giveWand(p, false);
            }
            case "seatwand" -> {
                if (!(sender instanceof Player p)) { DCMessage.sendError(sender, "Run in-game."); return true; }
                giveSeatWand(p);
            }
            case "rolewand", "npcwand" -> {
                if (operationsService != null) operationsService.giveRoleWand(sender, args);
                else DCMessage.sendError(sender, "Operations service is not loaded.");
            }
            case "bunkers" -> handleBunkersSub(sender, args);
            case "march" -> handleMarchSub(sender, args);
            case "deaddrop", "deaddrops" -> handleDeadDropSub(sender, args);
            case "portal", "portals" -> handlePortalSub(sender, args);
            case "port" -> {
                if (operationsService != null) operationsService.handlePortCommand(sender, args);
                else DCMessage.sendError(sender, "Port Heist service is not loaded.");
            }
            case "smuggler" -> {
                if (operationsService != null) operationsService.handleSmugglerCommand(sender, args);
                else DCMessage.sendError(sender, "Smuggler service is not loaded.");
            }
            case "bounty" -> {
                if (operationsService != null) operationsService.handleBountyCommand(sender, args);
                else DCMessage.sendError(sender, "Bounty service is not loaded.");
            }
            case "bypass" -> {
                if (operationsService != null) operationsService.toggleBypassAdmin(sender, args.length >= 2 ? args[1] : null);
                else DCMessage.sendError(sender, "Operations service is not loaded.");
            }
            case "env" -> {
                if (environmentService != null) environmentService.handleCommand(sender, args);
                else DCMessage.sendError(sender, "Environment service is not loaded.");
            }
            case "abyssal" -> handleAbyssalSub(sender, args);
            case "audit" -> runReadinessAudit(sender);
            case "info", "status" -> {
                long verified = deadDrops.stream().filter(DeadDropEntry::isVerified).count();
                DCMessage.sendInfo(sender, "Slums World (&#FFFFFF" + slumsWorldName + "/" + slumsRegionId + "&#BAE6FD): "
                        + "POIs=&#FFFFFF" + pois.size() + "&#BAE6FD, Ladders=&#FFFFFF" + ladders.size()
                        + "&#BAE6FD, Bunkers=&#FFFFFF" + bunkers.size() + "&#BAE6FD, March=&#FFFFFF" + marchRoute.size()
                        + "&#BAE6FD, DeadDrops=&#FFFFFF" + verified + "/" + deadDrops.size()
                        + "&#BAE6FD, Portals=&#FFFFFF" + portalDoors.size() + " doors / " + portalRooms.size() + " rooms&#BAE6FD.");
            }
            case "reload" -> {
                loadConfig();
                DCMessage.sendGeneral(sender, "Reloaded Slums environment configuration.");
            }
            default -> sendHelp(sender, label);
        }
        return true;
    }

    private void handleBunkersSub(CommandSender sender, String[] args) {
        String act = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "list";
        if (act.equals("clear")) {
            bunkers.clear();
            saveConfig();
            DCMessage.sendWarning(sender, "Cleared all Bunker spots.");
        } else if (act.equals("del") || act.equals("remove")) {
            if (args.length < 3) {
                DCMessage.sendHelp(sender, "Usage: &#FFFFFF/lc slums bunkers del <bunker_id>");
                return;
            }
            String id = args[2];
            boolean removed = bunkers.removeIf(b -> b.id().equalsIgnoreCase(id));
            if (removed) {
                saveConfig();
                DCMessage.sendWarning(sender, "Removed Bunker spot &#FFFFFF" + id + "&#FDE047.");
            } else {
                DCMessage.sendError(sender, "Bunker spot &#FFFFFF" + id + " &#FCA5A5not found.");
            }
        } else if (act.equals("show") && sender instanceof Player p) {
            for (BunkerSpot b : bunkers) {
                p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, b.x(), b.y() + 0.5, b.z(), 12, 0.2, 0.3, 0.2, 0.0);
                p.getWorld().spawnParticle(Particle.END_ROD, b.x(), b.y() + 1.4, b.z(), 6, 0.05, 0.8, 0.05, 0.0);
            }
            DCMessage.sendInfo(sender, "Highlighted &#FFFFFF" + bunkers.size() + " &#BAE6FDregistered Bunker spots.");
        } else {
            DCMessage.sendInfo(sender, "Registered Bunkers (&#FFFFFF" + bunkers.size() + "&#BAE6FD):");
            for (BunkerSpot b : bunkers) {
                DCMessage.sendInfo(sender, " • &#FFFFFF" + b.id() + " &#BAE6FD@ (" + (int) b.x() + ", " + (int) b.y() + ", " + (int) b.z() + ") cap=" + b.capacity());
            }
        }
    }

    private void handleMarchSub(CommandSender sender, String[] args) {
        String act = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "list";
        if (act.equals("clear")) {
            marchRoute.clear();
            saveConfig();
            DCMessage.sendWarning(sender, "Cleared March route waypoints.");
        } else if (act.equals("preview") && sender instanceof Player p) {
            previewMarchRoute(p);
            DCMessage.sendInfo(sender, "Previewing &#FFFFFF" + marchRoute.size() + " &#BAE6FDMarch waypoints.");
        } else if (act.equals("setspawn") && sender instanceof Player p) {
            Location l = p.getLocation();
            marchBarracksSpawn = new PortalPoint("barracks_spawn", l.getWorld().getName(),
                    l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
            saveConfig();
            l.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, l.clone().add(0, 0.8, 0), 14, 0.25, 0.3, 0.25, 0.02);
            DCMessage.sendGeneral(p, "Saved Military March Barracks Spawn @ &#FFFFFF"
                    + l.getBlockX() + ", " + l.getBlockY() + ", " + l.getBlockZ() + "&#0CBF93.");
        } else if ((act.equals("setdoor") || act.equals("setexit")) && sender instanceof Player p) {
            int width = 2;
            if (args.length >= 3) { try { width = Math.max(1, Math.min(3, Integer.parseInt(args[2]))); } catch (NumberFormatException ignored) {} }
            boolean isEntry = act.equals("setdoor");
            DoorGate dg = captureDoorBlocks(p, isEntry ? "entry" : "exit", width, 3);
            if (dg == null) return;
            if (isEntry) marchBarracksDoor = dg;
            else marchExitDoor = dg;
            saveConfig();
            highlightDoorBlocks(dg);
            DCMessage.sendGeneral(p, "Saved " + (isEntry ? "Barracks Entry Door" : "Exit Gate")
                    + " (&#FFFFFF" + dg.blocks().size() + " blocks&#0CBF93): &7" + describeDoorBlocks(dg));
        } else if (act.equals("testdoor")) {
            if (marchBarracksDoor == null) { DCMessage.sendError(sender, "No Barracks Door set."); return; }
            openDoorGate(marchBarracksDoor);
            DCMessage.sendInfo(sender, "Opened Barracks Door for 3s: &7" + describeDoorBlocks(marchBarracksDoor));
            Bukkit.getScheduler().runTaskLater(plugin, () -> closeDoorGate(marchBarracksDoor), 60L);
        } else {
            DCMessage.sendInfo(sender, "March Route (&#FFFFFF" + marchRoute.size()
                    + " pts&#BAE6FD), Spawn=" + (marchBarracksSpawn != null ? "SET" : "NONE")
                    + ", EntryDoor=" + (marchBarracksDoor != null ? marchBarracksDoor.blocks().size() + " blks" : "NONE")
                    + ", ExitDoor=" + (marchExitDoor != null ? marchExitDoor.blocks().size() + " blks" : "NONE") + ":");
            for (int i = 0; i < marchRoute.size(); i++) {
                MarchPoint mp = marchRoute.get(i);
                DCMessage.sendInfo(sender, " • &#FFFFFF#" + (i + 1) + " &#BAE6FD(" + (int) mp.x() + ", " + (int) mp.y() + ", " + (int) mp.z() + ")");
            }
        }
    }

    private void handleDeadDropSub(CommandSender sender, String[] args) {
        String act = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "list";
        if (act.equals("label")) {
            if (args.length < 4) {
                DCMessage.sendHelp(sender, "Usage: &#FFFFFF/lc slums deaddrop label <id> <landmark description> "
                        + "&#CBD5E1(e.g. &#FFFFFF/lc slums deaddrop label drop_1 Under the mossy bridge&#CBD5E1)");
                return;
            }
            String id = args[2];
            String text = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
            for (int i = 0; i < deadDrops.size(); i++) {
                DeadDropEntry dd = deadDrops.get(i);
                if (dd.id().equalsIgnoreCase(id)) {
                    deadDrops.set(i, new DeadDropEntry(dd.id(), dd.sourceId(), dd.x(), dd.y(), dd.z(), text));
                    saveConfig();
                    DCMessage.sendGeneral(sender, "Labeled Dead-Drop &#FFFFFF" + dd.id() + " &#0CBF93as: \"&#FFFFFF" + text + "&#0CBF93\"");
                    return;
                }
            }
            DCMessage.sendError(sender, "Dead-Drop &#FFFFFF" + id + " &#FCA5A5not found. Run &#FFFFFF/lc slums scan &#FCA5A5first.");
            return;
        }
        if (act.equals("del") || act.equals("remove")) {
            if (args.length < 3) {
                DCMessage.sendHelp(sender, "Usage: &#FFFFFF/lc slums deaddrop del <id>");
                return;
            }
            String id = args[2];
            boolean removed = deadDrops.removeIf(d -> d.id().equalsIgnoreCase(id));
            if (removed) {
                saveConfig();
                DCMessage.sendWarning(sender, "Removed Dead-Drop &#FFFFFF" + id + "&#FDE047.");
            } else {
                DCMessage.sendError(sender, "Dead-Drop &#FFFFFF" + id + " &#FCA5A5not found.");
            }
            return;
        }
        if (act.equals("clear")) {
            deadDrops.clear();
            saveConfig();
            DCMessage.sendWarning(sender, "Cleared all Dead-Drop boxes.");
            return;
        }
        if (act.equals("show") && sender instanceof Player p) {
            World w = p.getWorld();
            for (DeadDropEntry dd : deadDrops) {
                Location l = new Location(w, dd.x() + 0.5, dd.y() + 1.0, dd.z() + 0.5);
                w.spawnParticle(dd.isVerified() ? Particle.HAPPY_VILLAGER : Particle.FLAME, l, 12, 0.25, 0.4, 0.25, 0.01);
            }
            DCMessage.sendInfo(p, "Highlighted &#FFFFFF" + deadDrops.size() + " &#BAE6FDDead-Drops (Green=labeled, Flame=unlabeled).");
            return;
        }
        if (act.equals("tp")) {
            if (!(sender instanceof Player p)) {
                DCMessage.sendError(sender, "Run in-game.");
                return;
            }
            if (args.length < 3) {
                DCMessage.sendHelp(sender, "Usage: &#FFFFFF/lc slums deaddrop tp <id>");
                return;
            }
            for (DeadDropEntry dd : deadDrops) {
                if (dd.id().equalsIgnoreCase(args[2])) {
                    World w = Bukkit.getWorld(slumsWorldName);
                    if (w != null) {
                        Location tpLoc = new Location(w, dd.x() + 0.5, dd.y() + 1.0, dd.z() + 0.5);
                        p.teleport(tpLoc);
                        w.spawnParticle(Particle.HAPPY_VILLAGER, tpLoc.clone().add(0, 0.4, 0), 16, 0.25, 0.35, 0.25, 0.02);
                        DCMessage.sendInfo(p, "Teleported to Dead-Drop &#FFFFFF" + dd.id() + " &#8F9BA8(" + dd.sourceId() + ")&#BAE6FD.");
                    }
                    return;
                }
            }
            DCMessage.sendError(sender, "Dead-Drop &#FFFFFF" + args[2] + " &#FCA5A5not found.");
            return;
        }
        if (!act.equals("list")) {
            DCMessage.sendHelp(sender, "Usage: &#FFFFFF/lc slums deaddrop <list|label <id> <text>|tp <id>|show|del <id>|clear>");
            return;
        }
        DCMessage.sendInfo(sender, "Scanned Dead-Drop Boxes (&#FFFFFF" + deadDrops.size() + "&#BAE6FD):");
        for (DeadDropEntry dd : deadDrops) {
            String status = dd.isVerified() ? "&#55FF55[" + dd.landmarkLabel() + "]" : "&#FCA5A5[UNLABELED]";
            DCMessage.sendInfo(sender, " • &#FFFFFF" + dd.id() + " &#8F9BA8(" + dd.sourceId() + ") @ " + dd.x() + "," + dd.y() + "," + dd.z() + " " + status);
        }
    }

    private void handlePortalSub(CommandSender sender, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            PortalLink cur = getActivePortalLink();
            String activeDoor = cur != null ? cur.door().id() : "none";
            DCMessage.sendInfo(sender, "Black Market Doors (&#FFFFFF" + portalDoors.size()
                    + "&#BAE6FD) / Boarding Ships (&#FFFFFF" + portalShips.size()
                    + "&#BAE6FD) / Spaceship Decks (&#FFFFFF" + portalRooms.size() + "&#BAE6FD) | Active: &#34D399" + activeDoor);
            for (PortalPoint pt : portalDoors.values()) {
                String tag = pt.id().equalsIgnoreCase(activeDoor) ? " &#34D399[ACTIVE]" : "";
                int doorBlk = portalSecretDoors.containsKey(pt.id()) ? portalSecretDoors.get(pt.id()).blocks().size() : 0;
                int scanCnt = portalScanners.containsKey(pt.id()) ? 1 : 0;
                DCMessage.sendInfo(sender, " • Door &#FFFFFF" + pt.id() + tag + " &#BAE6FD@ " + pt.world()
                        + " (" + (int) pt.x() + "," + (int) pt.y() + "," + (int) pt.z() + ") &8[Blocks:" + doorBlk + ", Scanner:" + scanCnt + "]");
            }
            for (PortalPoint pt : portalShips.values()) {
                DCMessage.sendInfo(sender, " • Ship &#FFFFFF" + pt.id() + " &#BAE6FD@ " + pt.world() + " (" + (int) pt.x() + "," + (int) pt.y() + "," + (int) pt.z() + ")");
            }
            for (PortalPoint pt : portalRooms.values()) {
                DCMessage.sendInfo(sender, " • Spaceship Deck &#FFFFFF" + pt.id() + " &#BAE6FD@ " + pt.world() + " (" + (int) pt.x() + "," + (int) pt.y() + "," + (int) pt.z() + ")");
            }
            for (PortalPoint pt : portalExits.values()) {
                DCMessage.sendInfo(sender, " • Return Exit &#FFFFFF" + pt.id() + " &#BAE6FD@ " + pt.world() + " (" + (int) pt.x() + "," + (int) pt.y() + "," + (int) pt.z() + ")");
            }
            return;
        }
        String act = args[1].toLowerCase(Locale.ROOT);
        if (act.equals("bypass")) {
            if (operationsService != null) operationsService.toggleBypassAdmin(sender, args.length >= 3 ? args[2] : null);
            else DCMessage.sendError(sender, "Operations service is not loaded.");
            return;
        }
        if (act.equals("preview") && sender instanceof Player p) {
            World w = p.getWorld();
            for (PortalPoint pt : portalDoors.values()) {
                if (w.getName().equalsIgnoreCase(pt.world())) w.spawnParticle(Particle.ELECTRIC_SPARK, pt.x(), pt.y() + 1.1, pt.z(), 14, 0.25, 0.5, 0.25, 0.02);
            }
            for (PortalPoint pt : portalShips.values()) {
                if (w.getName().equalsIgnoreCase(pt.world())) w.spawnParticle(Particle.SOUL_FIRE_FLAME, pt.x(), pt.y() + 1.1, pt.z(), 14, 0.35, 0.4, 0.35, 0.02);
            }
            for (PortalPoint pt : portalRooms.values()) {
                if (w.getName().equalsIgnoreCase(pt.world())) w.spawnParticle(Particle.HAPPY_VILLAGER, pt.x(), pt.y() + 1.1, pt.z(), 14, 0.25, 0.5, 0.25, 0.02);
            }
            for (PortalPoint pt : portalExits.values()) {
                if (w.getName().equalsIgnoreCase(pt.world())) w.spawnParticle(Particle.PORTAL, pt.x(), pt.y() + 1.1, pt.z(), 14, 0.25, 0.5, 0.25, 0.02);
            }
            DCMessage.sendInfo(p, "Highlighted Black Market Doors, Boarding Ships, Spaceship Decks & Return Exits.");
            return;
        }
        if (act.equals("rotate")) {
            String pref = args.length >= 3 ? args[2] : null;
            PortalLink link = forceRotatePortal(pref);
            if (link == null) {
                DCMessage.sendError(sender, "Add at least one door/ship (adddoor/addship) and one room (addroom) first.");
            } else {
                DCMessage.sendGeneral(sender, "Rotated Black Market portal to door &#FFFFFF" + link.door().id()
                        + " &#0CBF93-> room &#FFFFFF" + link.room().id() + " &#0CBF93(" + link.landmarkHint() + ").");
            }
            return;
        }
        if (act.equals("addscanner") && args.length >= 3 && sender instanceof Player p) {
            String doorId = args[2].toLowerCase(Locale.ROOT);
            ResolvedFurniture rf = resolveMyFurniture(p, p.getTargetBlockExact(8), null);
            if (rf != null && rf.id().toLowerCase(Locale.ROOT).contains("scan")) {
                bindScannerAt(p, doorId, rf.location());
            } else {
                pendingScannerBind.put(p.getUniqueId(), doorId);
                DCMessage.sendInfo(p, "Right-click a placed &#FFFFFFscifi_bedroom_decoration_scan &#BAE6FDscanner now to bind it to door &#FFFFFF" + doorId + "&#BAE6FD.");
            }
            return;
        }
        if (act.equals("adddoor") && args.length >= 3 && sender instanceof Player p) {
            String doorId = args[2].toLowerCase(Locale.ROOT);
            int width = 1;
            if (args.length >= 4) { try { width = Math.max(1, Math.min(2, Integer.parseInt(args[3]))); } catch (NumberFormatException ignored) {} }
            DoorGate dg = captureDoorBlocks(p, doorId, width, 2);
            if (dg == null) return;
            portalSecretDoors.put(doorId, dg);
            PortalPoint doorPt = new PortalPoint(doorId, dg.world(), dg.centerX(), dg.centerY(), dg.centerZ(), p.getLocation().getYaw(), 0f);
            portalDoors.put(doorId, doorPt);
            saveConfig();
            highlightDoorBlocks(dg);
            DCMessage.sendGeneral(p, "Saved secret door for &#FFFFFF" + doorId
                    + " &#0CBF93(" + dg.blocks().size() + " blocks): &7" + describeDoorBlocks(dg));
            return;
        }
        if ((act.equals("giveship") || act.equals("giveroomship") || act.equals("giveexit")) && args.length >= 3 && sender instanceof Player p) {
            String kind = (act.equals("giveroomship") || act.equals("giveexit")) ? "exit" : "ship";
            String id = args[2].toLowerCase(Locale.ROOT);
            ItemStack placer = new ItemStack(Material.RECOVERY_COMPASS);
            var meta = placer.getItemMeta();
            if (meta != null) {
                meta.displayName(ColorUtil.toItemComponent("&#38BDF8&lSci-Fi Bike Placer &8[" + id + "]"));
                meta.lore(ColorUtil.toItemLore(List.of(
                        "&7Mode: &#FFFFFF" + (kind.equals("exit") ? "Room Return Bike (addroomship)" : "Bay Boarding Bike (addship)"),
                        "&7Bound ID: &#34D399" + id,
                        " ",
                        "&#55FF55Right-Click ground &7to place & park the Sci-Fi Bike."
                )));
                meta.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
                meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
                meta.getPersistentDataContainer().set(keyBikePlacer, PersistentDataType.STRING, kind + ":" + id);
                placer.setItemMeta(meta);
            }
            p.getInventory().addItem(placer);
            DCMessage.sendGeneral(p, "Gave &#38BDF8Sci-Fi Bike Placer &#0CBF93for " + kind + " &#FFFFFF" + id + "&#0CBF93 — Right-Click the floor to place it!");
            return;
        }
        if ((act.equals("addship") || act.equals("addroom") || act.equals("addroomship") || act.equals("addexit"))
                && args.length >= 3 && sender instanceof Player p) {
            String id = args[2].toLowerCase(Locale.ROOT);
            Location l = p.getLocation();
            if (act.equals("addship") || act.equals("addroomship") || act.equals("addexit")) {
                var entHit = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(), 6.0,
                        e -> !e.getUniqueId().equals(p.getUniqueId())
                                && !e.getPersistentDataContainer().has(new NamespacedKey(plugin, "slums_ship_door_id"), PersistentDataType.STRING)
                                && !e.getPersistentDataContainer().has(new NamespacedKey(plugin, "slums_exit_room_id"), PersistentDataType.STRING));
                if (entHit != null && entHit.getHitEntity() != null) {
                    l = entHit.getHitEntity().getLocation().clone();
                    l.setYaw(p.getLocation().getYaw());
                } else {
                    Block looked = p.getTargetBlockExact(6);
                    if (looked != null && !looked.getType().isAir()) {
                        l = looked.getLocation().add(0.5, looked.getType() == Material.BARRIER ? 0.5 : 1.0, 0.5);
                        l.setYaw(p.getLocation().getYaw());
                    }
                }
                if (act.equals("addship") && !isInsideSlums(l)) {
                    DCMessage.sendWarning(p, "Warning: current spot is outside " + slumsRegionId + ", saved anyway.");
                }
            }
            PortalPoint pt = new PortalPoint(id, l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
            if (act.equals("addship")) {
                portalShips.put(id, pt);
                portalDoors.putIfAbsent(id, pt);
                if (operationsService != null) operationsService.syncShipHolograms();
            } else if (act.equals("addroom")) {
                portalRooms.put(id, pt);
                if (operationsService != null) operationsService.syncShipHolograms();
            } else {
                portalExits.put(id, pt);
                if (operationsService != null) operationsService.syncShipHolograms();
            }
            saveConfig();
            l.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, l.clone().add(0, 0.5, 0), 12, 0.2, 0.2, 0.2, 0.02);
            String labelTxt = switch (act) {
                case "addship" -> "Boarding Sci-Fi Bike";
                case "addroom" -> "Player Drop-Off";
                default -> "Room Parking Ship";
            };
            DCMessage.sendGeneral(p, "Placed & Saved Black Market " + labelTxt + " &#FFFFFF" + id + " &#0CBF93@ ("
                    + round2(l.getX()) + ", " + round2(l.getY()) + ", " + round2(l.getZ()) + ").");
            return;
        }
        if (act.equals("del") && args.length >= 3) {
            String id = args[2].toLowerCase(Locale.ROOT);
            boolean rem = portalDoors.remove(id) != null
                    | portalShips.remove(id) != null
                    | portalRooms.remove(id) != null
                    | portalExits.remove(id) != null
                    | portalScanners.remove(id) != null
                    | portalSecretDoors.remove(id) != null;
            if (operationsService != null) operationsService.syncShipHolograms();
            saveConfig();
            if (rem) DCMessage.sendWarning(sender, "Removed portal point &#FFFFFF" + id + "&#FDE047.");
            else DCMessage.sendError(sender, "Portal point &#FFFFFF" + id + " &#FCA5A5not found.");
        }
    }

    private void handleAbyssalSub(CommandSender sender, String[] args) {
        if (args.length >= 3 && args[1].equalsIgnoreCase("add")) {
            abyssalRegions.add(args[2].toLowerCase(Locale.ROOT));
            saveConfig();
            DCMessage.sendGeneral(sender, "Registered Abyssal Vein WorldGuard region &#FFFFFF" + args[2] + "&#0CBF93.");
            return;
        }
        if (args.length >= 3 && args[1].equalsIgnoreCase("remove")) {
            abyssalRegions.remove(args[2].toLowerCase(Locale.ROOT));
            saveConfig();
            DCMessage.sendWarning(sender, "Removed Abyssal Vein region &#FFFFFF" + args[2] + "&#FDE047.");
            return;
        }
        DCMessage.sendInfo(sender, "Abyssal Vein regions: &#FFFFFF" + String.join(", ", abyssalRegions));
    }

    private void runReadinessAudit(CommandSender sender) {
        boolean wgOk = resolveRegion(slumsWorldName, slumsRegionId) != null;
        long verifiedDrops = deadDrops.stream().filter(DeadDropEntry::isVerified).count();
        int guards = operationsService != null ? operationsService.getGuardCount() : 0;
        int cargos = operationsService != null ? operationsService.getCargoCount() : 0;
        int alarms = operationsService != null ? operationsService.getAlarmCount() : 0;
        int smugglers = operationsService != null ? operationsService.getSmugglerNpcCount() : 0;

        DCMessage.sendInfo(sender, "LowerCity Slums & Port Readiness Audit:");
        sendAuditLine(sender, wgOk, "WorldGuard " + slumsWorldName + "/" + slumsRegionId);
        sendAuditLine(sender, !pois.isEmpty(), "Scanned Decor POIs (" + pois.size() + ", Ladders: " + ladders.size() + ")");
        sendAuditLine(sender, bunkers.size() >= 2, "Bunker Safe Spots (" + bunkers.size() + ", need >=2)");
        sendAuditLine(sender, marchRoute.size() >= 2, "2x4 March Route Waypoints (" + marchRoute.size() + ", need >=2)");
        sendAuditLine(sender, verifiedDrops >= 1, "Labeled Dead-Drops (" + verifiedDrops + "/" + deadDrops.size() + ")");
        sendAuditLine(sender, !portalDoors.isEmpty() && !portalRooms.isEmpty() && !portalExits.isEmpty(),
                "Black Market Portals (Doors:" + portalDoors.size() + " Rooms:" + portalRooms.size() + " Exits:" + portalExits.size() + ")");
        sendAuditLine(sender, !abyssalRegions.isEmpty(), "Abyssal Sump Regions (" + String.join(", ", abyssalRegions) + ")");
        sendAuditLine(sender, smugglers >= 1, "Bound Smuggler NPCs (" + smugglers + ")");
        sendAuditLine(sender, guards >= 2 && cargos >= 1, "Spaceport Heist (Guards:" + guards + " Cargo:" + cargos + " Alarms:" + alarms + ")");
    }

    private static void sendAuditLine(CommandSender sender, boolean ok, String label) {
        DCMessage.sendInfo(sender, (ok ? "&#55FF55[READY] &#BAE6FD" : "&#FCA5A5[MISSING] &#BAE6FD") + label);
    }

    private void sendHelp(CommandSender sender, String label) {
        String cmd = "/" + label;
        DCMessage.sendHelp(sender, "LowerCity Slums World Tools (&#FFFFFF" + cmd + "&#CBD5E1):");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " scan [world] [region] &#CBD5E1- Scan props, ladders (Y131-138) & crates in slums_main");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " bunkerwand &#CBD5E1- Wand to place NPC bunker hiding spots");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " marchwand &#CBD5E1- 3-Mode Wand (Spawn / Door Blocks / Spine)");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " seatwand &#CBD5E1- Wand to mark/inspect black cushions & seats");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " rolewand [smuggler|bounty] &#CBD5E1- Butler-style wand to spawn/convert NPCs with skins");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " march <setdoor|setexit|list|preview|clear> &#CBD5E1- March Barracks Doors & waypoints");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " deaddrop <list|label <id> <text>|tp <id>|show|del <id>> &#CBD5E1- Verify crate landmark hints");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " portal <adddoor|addscanner|addship|giveship|addroom|addroomship|giveroomship|rotate|bypass|preview|list|del> <id>");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " port <list|addguard|addcargo|addalarm|setescape|del> &#CBD5E1- Spaceport Heist setup");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " smuggler <menu|bindnpc|rotate|list> &#CBD5E1- Unique Smuggler roster & rotation");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " bounty <menu|bindnpc|rotate|list> &#CBD5E1- Unique Bounty Hunter contracts");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " env <give|scan|show|delnearest> &#CBD5E1- Toxic Mangrove & Invisible Pipe blocks");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " abyssal <list|add|remove> [region] &#CBD5E1- Register diving cave mining regions");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " audit &#CBD5E1- Verify full Phase 1-4 setup readiness checklist");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " info &#CBD5E1- Show scanned POIs, ladders, bunkers & dead drops");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            return List.of("scan", "bunkerwand", "marchwand", "seatwand", "rolewand", "bunkers", "march", "deaddrop", "portal", "bypass", "port", "smuggler", "bounty", "env", "abyssal", "audit", "info", "reload")
                    .stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2) {
            String s0 = args[0].toLowerCase(Locale.ROOT);
            String p = args[1].toLowerCase(Locale.ROOT);
            return switch (s0) {
                case "bunkers" -> List.of("list", "show", "del", "clear").stream().filter(s -> s.startsWith(p)).toList();
                case "rolewand", "npcwand" -> List.of("smuggler", "bounty").stream().filter(s -> s.startsWith(p)).toList();
                case "march" -> List.of("list", "preview", "setspawn", "setdoor", "setexit", "testdoor", "clear").stream().filter(s -> s.startsWith(p)).toList();
                case "deaddrop", "deaddrops" -> List.of("list", "label", "tp", "show", "del", "clear").stream().filter(s -> s.startsWith(p)).toList();
                case "portal", "portals" -> List.of("list", "adddoor", "addscanner", "addship", "giveship", "addroom", "addroomship", "giveroomship", "addexit", "giveexit", "rotate", "bypass", "preview", "del").stream().filter(s -> s.startsWith(p)).toList();
                case "bypass" -> List.of("on", "off").stream().filter(s -> s.startsWith(p)).toList();
                case "port" -> List.of("list", "wand", "addguard", "addcargo", "addalarm", "setescape", "test", "cancel", "preview", "del").stream().filter(s -> s.startsWith(p)).toList();
                case "smuggler" -> List.of("menu", "wand", "bindnpc", "rotate", "list").stream().filter(s -> s.startsWith(p)).toList();
                case "bounty" -> List.of("menu", "wand", "bindnpc", "rotate", "list").stream().filter(s -> s.startsWith(p)).toList();
                case "env" -> List.of("give", "scan", "show", "delnearest").stream().filter(s -> s.startsWith(p)).toList();
                case "abyssal" -> List.of("list", "add", "remove").stream().filter(s -> s.startsWith(p)).toList();
                default -> Collections.emptyList();
            };
        }
        if (args.length == 3) {
            String s0 = args[0].toLowerCase(Locale.ROOT);
            String s1 = args[1].toLowerCase(Locale.ROOT);
            String p = args[2].toLowerCase(Locale.ROOT);
            if (s0.equals("bunkers") && (s1.equals("del") || s1.equals("remove"))) {
                return bunkers.stream().map(BunkerSpot::id).filter(id -> id.toLowerCase(Locale.ROOT).startsWith(p)).toList();
            }
            if (s0.equals("deaddrop") || s0.equals("deaddrops")) {
                return deadDrops.stream().map(DeadDropEntry::id).filter(id -> id.toLowerCase(Locale.ROOT).startsWith(p)).toList();
            }
            if (s0.equals("portal") || s0.equals("portals")) {
                Set<String> ids = new LinkedHashSet<>();
                if (s1.equals("adddoor") || s1.equals("addscanner") || s1.equals("addship") || s1.equals("giveship")) {
                    ids.addAll(portalDoors.keySet());
                    ids.addAll(portalShips.keySet());
                    ids.addAll(portalScanners.keySet());
                    if (ids.isEmpty()) ids.add("door1");
                } else if (s1.equals("addroom") || s1.equals("addroomship") || s1.equals("giveroomship") || s1.equals("addexit") || s1.equals("giveexit")) {
                    ids.addAll(portalRooms.keySet());
                    if (ids.isEmpty()) ids.add("room1");
                } else if (s1.equals("del")) {
                    ids.addAll(portalDoors.keySet());
                    ids.addAll(portalShips.keySet());
                    ids.addAll(portalRooms.keySet());
                    ids.addAll(portalExits.keySet());
                    ids.addAll(portalScanners.keySet());
                }
                return ids.stream().filter(id -> id.toLowerCase(Locale.ROOT).startsWith(p)).toList();
            }
            if (s0.equals("port")) {
                if (s1.equals("del") && operationsService != null) {
                    return operationsService.getAllPortIds().stream().filter(id -> id.toLowerCase(Locale.ROOT).startsWith(p)).toList();
                }
                if (s1.equals("setescape")) return List.of("30", "38", "50").stream().filter(s -> s.startsWith(p)).toList();
            }
            if (s0.equals("march") && (s1.equals("setdoor") || s1.equals("setexit"))) {
                return List.of("2", "1", "3").stream().filter(s -> s.startsWith(p)).toList();
            }
            if (s0.equals("abyssal") && s1.equals("remove")) {
                return abyssalRegions.stream().filter(s -> s.startsWith(p)).toList();
            }
        }
        if (args.length == 4) {
            String s0 = args[0].toLowerCase(Locale.ROOT);
            String s1 = args[1].toLowerCase(Locale.ROOT);
            String p = args[3].toLowerCase(Locale.ROOT);
            if ((s0.equals("portal") || s0.equals("portals")) && s1.equals("adddoor")) {
                return List.of("1", "2").stream().filter(s -> s.startsWith(p)).toList();
            }
            if (s0.equals("port") && s1.equals("addguard")) {
                return List.of("2.0", "3.5", "5.0").stream().filter(s -> s.startsWith(p)).toList();
            }
        }
        return Collections.emptyList();
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
