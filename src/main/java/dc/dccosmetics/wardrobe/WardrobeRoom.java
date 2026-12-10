package dc.dccosmetics.wardrobe;

import dc.dccosmetics.DCCosmetics;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public class WardrobeRoom {

    private Location spawn;
    private Location npcStand;
    private Location fallbackExit;
    private Location safeRoom;
    private Location tpPreview;
    private boolean returnToPrevious;

    private Location regionMin;
    private Location regionMax;

    // V2 Category Cameras (keyed by category name, e.g. "overview", "head", "chest", "leggings", "boots", "teleport")
    public static final String[] WORLD_UI_ANGLES = {"overview", "head", "chest", "leggings", "boots", "teleport"};
    private static final String[] OVERVIEW_CONTAINERS = {"top", "hint"};
    private static final String[] SLOT_CONTAINERS = {"list", "det", "hint"};
    private final Map<String, Location> cameras = new LinkedHashMap<>();

    private static java.lang.reflect.Field cachedApiPluginField;
    private static java.lang.reflect.Method cachedWorldMgrGetter;
    private static java.lang.reflect.Field cachedEntityMapField;
    private static boolean reflectChecked = false;

    public static String normalizeAngleKey(String category) {
        if (category == null || category.isEmpty()) return "overview";
        String lower = category.toLowerCase();
        return "waist".equals(lower) ? "leggings" : lower;
    }

    public static String normalizeSlotKey(String category) {
        if (category == null || category.isEmpty()) return "head";
        String lower = category.toLowerCase();
        return "leggings".equals(lower) ? "waist" : lower;
    }

    public static String[] getContainersForAngle(String angle) {
        String key = normalizeAngleKey(angle);
        return "overview".equals(key) ? OVERVIEW_CONTAINERS : SLOT_CONTAINERS;
    }

    public static String normalizeContainerForAngle(String angle, String container) {
        String[] allowed = getContainersForAngle(angle);
        if (container != null) {
            String low = container.toLowerCase();
            for (String a : allowed) {
                if (a.equals(low)) return a;
            }
        }
        return allowed[0];
    }

    public static String getModularWorldUiId(String angle, String container) {
        String normAngle = normalizeAngleKey(angle);
        String normCont = normalizeContainerForAngle(normAngle, container);
        return "wb_" + normAngle + "_" + normCont;
    }

    public static String getPageNameForContainer(String angle, String container) {
        String normCont = normalizeContainerForAngle(angle, container);
        switch (normCont) {
            case "top":  return "wardrobe_ov_top";
            case "list": return "wardrobe_mod_list";
            case "det":  return "wardrobe_mod_det";
            case "hint":
            default:     return "wardrobe_mod_hint";
        }
    }

    public static File getWorldUiFile(String worldUiId) {
        File worldDir = new File(new File(DCCosmetics.getInstance().getDataFolder().getParentFile(), "UltimateUI/contents"), "world");
        if (!worldDir.exists()) worldDir.mkdirs();
        return new File(worldDir, worldUiId + ".yml");
    }

    public static class WorldUiTransform {
        public String world = "Spawn";
        public double x;
        public double y;
        public double z;
        public float yaw;
        public float pitch;
        public double width = 2.0;
    }

    public void load() {
        File file = WardrobeManager.getWardrobeConfigFile();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);

        String worldName = config.getString("room.world", "world");
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            DCCosmetics.getInstance().getLogger().warning("[Wardrobe] World '" + worldName + "' not found! Wardrobe might not function properly.");
            return;
        }

        spawn        = loadLoc(world, config, "room.spawn");
        npcStand     = loadLoc(world, config, "room.npc");
        fallbackExit = loadLoc(world, config, "room.fallback_exit");
        safeRoom     = config.contains("room.safe_room") ? loadLoc(world, config, "room.safe_room") : null;
        if (config.contains("room.tp_preview.x")) {
            String tpWorldName = config.getString("room.tp_preview.world", worldName);
            World tpWorld = Bukkit.getWorld(tpWorldName);
            tpPreview = tpWorld != null ? loadLoc(tpWorld, config, "room.tp_preview") : null;
        } else {
            tpPreview = null;
        }

        returnToPrevious = config.getBoolean("room.return_to_previous_location", true);

        if (config.contains("room.region.min.x")) {
            regionMin = new Location(world,
                config.getDouble("room.region.min.x"),
                config.getDouble("room.region.min.y"),
                config.getDouble("room.region.min.z"));
        }
        if (config.contains("room.region.max.x")) {
            regionMax = new Location(world,
                config.getDouble("room.region.max.x"),
                config.getDouble("room.region.max.y"),
                config.getDouble("room.region.max.z"));
        }

        // Load V2 Category Cameras
        cameras.clear();
        if (config.isConfigurationSection("room.cameras")) {
            for (String key : config.getConfigurationSection("room.cameras").getKeys(false)) {
                Location loc = loadLoc(world, config, "room.cameras." + key);
                if (loc != null) {
                    cameras.put(key.toLowerCase(), loc);
                }
            }
        }
    }

    private Location loadLoc(World world, YamlConfiguration config, String path) {
        if (!config.contains(path + ".x")) return null;
        double x     = config.getDouble(path + ".x");
        double y     = config.getDouble(path + ".y");
        double z     = config.getDouble(path + ".z");
        float  yaw   = (float) config.getDouble(path + ".yaw");
        float  pitch = (float) config.getDouble(path + ".pitch");
        return new Location(world, x, y, z, yaw, pitch);
    }

    // ── Savers ────────────────────────────────────────────────────

    public void saveSpawn(Location loc) {
        this.spawn = loc;
        saveLoc("room.spawn", loc);
    }

    public void saveNpcStand(Location loc) {
        this.npcStand = loc;
        saveLoc("room.npc", loc);
    }

    public void saveFallbackExit(Location loc) {
        this.fallbackExit = loc;
        saveLoc("room.fallback_exit", loc);
    }

    public void saveSafeRoom(Location loc) {
        this.safeRoom = loc;
        saveLoc("room.safe_room", loc);
    }

    public void saveTpPreview(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        this.tpPreview = loc.clone();
        File file = WardrobeManager.getWardrobeConfigFile();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        config.set("room.tp_preview.world", loc.getWorld().getName());
        config.set("room.tp_preview.x",     loc.getX());
        config.set("room.tp_preview.y",     loc.getY());
        config.set("room.tp_preview.z",     loc.getZ());
        config.set("room.tp_preview.yaw",   loc.getYaw());
        config.set("room.tp_preview.pitch", loc.getPitch());
        try { config.save(file); } catch (Exception e) { e.printStackTrace(); }
    }

    public void saveCamera(String category, Location loc) {
        if (category == null || loc == null) return;
        cameras.put(category.toLowerCase(), loc.clone());
        saveLoc("room.cameras." + category.toLowerCase(), loc);
    }

    public void saveRegion(Location min, Location max) {
        this.regionMin = min;
        this.regionMax = max;
        File file = WardrobeManager.getWardrobeConfigFile();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);

        config.set("room.region.min.x", min.getX());
        config.set("room.region.min.y", min.getY());
        config.set("room.region.min.z", min.getZ());
        config.set("room.region.max.x", max.getX());
        config.set("room.region.max.y", max.getY());
        config.set("room.region.max.z", max.getZ());

        try { config.save(file); } catch (Exception e) { e.printStackTrace(); }
    }

    private void saveLoc(String path, Location loc) {
        File file = WardrobeManager.getWardrobeConfigFile();
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);

        config.set("room.world", loc.getWorld().getName());
        config.set(path + ".x",     loc.getX());
        config.set(path + ".y",     loc.getY());
        config.set(path + ".z",     loc.getZ());
        config.set(path + ".yaw",   loc.getYaw());
        config.set(path + ".pitch", loc.getPitch());

        try { config.save(file); } catch (Exception e) { e.printStackTrace(); }
    }

    // ── Getters ───────────────────────────────────────────────────

    public Location getSpawn() { return spawn; }

    public Location getNpcStand() {
        if (npcStand != null) return npcStand;
        if (spawn != null) {
            Vector forward = spawn.getDirection().normalize();
            Location loc = spawn.clone().add(forward.multiply(4));
            loc.setDirection(forward.multiply(-1));
            loc.setPitch(0);
            return loc;
        }
        return null;
    }

    /** Where players' bodies are held during camera mode. Falls back to spawn if not set. */
    public Location getSafeRoom() {
        return safeRoom != null ? safeRoom : spawn;
    }

    /** Dedicated open-sky preview location for full 3D camera teleport effects. */
    public Location getTpPreview() {
        return tpPreview != null ? tpPreview.clone() : null;
    }

    public Location getFallbackExit() { return fallbackExit; }
    public boolean isReturnToPrevious() { return returnToPrevious; }

    public Map<String, Location> getCameras() {
        return Collections.unmodifiableMap(cameras);
    }

    /**
     * Retrieves camera location for a given category.
     * If configured in wardrobe.yml under room.cameras.<cat>, returns that location.
     * Otherwise dynamically computes a precise camera location facing the mannequin.
     */
    public Location getCamera(String category) {
        if (category == null) category = "overview";
        String cat = normalizeAngleKey(category);

        if (cameras.containsKey(cat)) {
            return cameras.get(cat).clone();
        }
        if ("leggings".equals(cat) && cameras.containsKey("waist")) {
            return cameras.get("waist").clone();
        }

        // Dynamic fallback calculations relative to NPC
        Location npc = getNpcStand();
        Location root = getSpawn();
        if (root == null) return null;

        if ("overview".equals(cat)) {
            if (npc != null && root.getWorld() != null && root.getWorld().equals(npc.getWorld())) {
                Vector toNpc = new Vector(npc.getX() - root.getX(), 0, npc.getZ() - root.getZ());
                if (toNpc.lengthSquared() > 0.25) {
                    Vector fwd = toNpc.normalize();
                    double nudge = Math.min(0.85, toNpc.length() * 0.25);
                    Location eye = root.clone().add(fwd.clone().multiply(nudge)).add(0, 1.62, 0);
                    Location target = npc.clone().add(0, 1.15, 0);
                    eye.setDirection(target.toVector().subtract(eye.toVector()).normalize());
                    return eye;
                }
            }
            Location eye = root.clone().add(0, 1.62, 0);
            eye.setYaw(root.getYaw());
            eye.setPitch(root.getPitch());
            return eye;
        }

        if (npc == null) {
            return root.clone().add(0, 1.62, 0);
        }

        Vector forward = new Vector(npc.getX() - root.getX(), 0, npc.getZ() - root.getZ()).normalize();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX()).normalize();

        Location targetPoint;
        Location cameraEye;

        switch (cat) {
            case "head":
                targetPoint = npc.clone().add(0, 1.65, 0);
                cameraEye = targetPoint.clone()
                    .subtract(forward.clone().multiply(1.8))
                    .add(right.clone().multiply(0.25))
                    .add(0, 0.05, 0);
                break;
            case "chest":
                targetPoint = npc.clone().add(0, 1.20, 0);
                cameraEye = targetPoint.clone()
                    .subtract(forward.clone().multiply(2.2))
                    .add(right.clone().multiply(0.20));
                break;
            case "leggings":
            case "waist":
                targetPoint = npc.clone().add(0, 0.78, 0);
                cameraEye = targetPoint.clone()
                    .subtract(forward.clone().multiply(2.05))
                    .add(right.clone().multiply(0.22))
                    .add(0, 0.22, 0);
                break;
            case "boots":
                targetPoint = npc.clone().add(0, 0.35, 0);
                cameraEye = targetPoint.clone()
                    .subtract(forward.clone().multiply(2.0))
                    .add(right.clone().multiply(0.25))
                    .add(0, 0.45, 0);
                break;
            case "teleport":
                targetPoint = npc.clone().add(0, 0.10, 0);
                cameraEye = targetPoint.clone()
                    .subtract(forward.clone().multiply(3.0))
                    .add(0, 1.10, 0);
                break;
            default:
                Location eye = root.clone().add(0, 1.62, 0);
                eye.setYaw(root.getYaw());
                eye.setPitch(root.getPitch());
                return eye;
        }

        Vector look = targetPoint.toVector().subtract(cameraEye.toVector()).normalize();
        cameraEye.setDirection(look);
        return cameraEye;
    }

    public boolean isInsideRegion(Location loc) {
        if (regionMin == null || regionMax == null) return false;
        if (loc.getWorld() != regionMin.getWorld()) return false;
        double x = loc.getX(), y = loc.getY(), z = loc.getZ();
        double minX = Math.min(regionMin.getX(), regionMax.getX());
        double maxX = Math.max(regionMin.getX(), regionMax.getX());
        double minY = Math.min(regionMin.getY(), regionMax.getY());
        double maxY = Math.max(regionMin.getY(), regionMax.getY());
        double minZ = Math.min(regionMin.getZ(), regionMax.getZ());
        double maxZ = Math.max(regionMin.getZ(), regionMax.getZ());
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    // ── UltimateUI Modular World UI Transform & Auto-Setup Engine ─

    public WorldUiTransform computeDefaultWorldUiTransform(String angle, String container) {
        String key = normalizeAngleKey(angle);
        String cont = normalizeContainerForAngle(key, container);
        WorldUiTransform t = new WorldUiTransform();

        Location npc = getNpcStand();
        Location cam = getCamera(key);
        if (npc == null || npc.getWorld() == null) return t;

        t.world = npc.getWorld().getName();
        if (cam == null || cam.getWorld() == null || !cam.getWorld().equals(npc.getWorld())) {
            cam = getSpawn();
        }
        if (cam == null) return t;

        Vector horizToCam = new Vector(cam.getX() - npc.getX(), 0, cam.getZ() - npc.getZ());
        if (horizToCam.lengthSquared() < 0.01) {
            horizToCam = cam.getDirection().clone().setY(0).multiply(-1);
        }
        if (horizToCam.lengthSquared() < 0.01) {
            horizToCam = new Vector(0, 0, -1);
        }
        horizToCam.normalize();

        Vector camFwd = horizToCam.clone().multiply(-1);
        Vector camRight = new Vector(-camFwd.getZ(), 0, camFwd.getX()).normalize();
        double horizDist = Math.hypot(cam.getX() - npc.getX(), cam.getZ() - npc.getZ());
        float faceYaw = yawFromDir(horizToCam);

        if ("overview".equals(key)) {
            double sc = clamp(horizDist * 0.62, 1.85, 2.75);
            if ("top".equals(cont)) {
                Location pos = npc.clone().add(horizToCam.clone().multiply(0.15)).add(0, 2.38, 0);
                t.x = round2(pos.getX());
                t.y = round2(pos.getY());
                t.z = round2(pos.getZ());
                t.yaw = round2F(faceYaw);
                t.pitch = clampF(pitchToward(pos, cam), -25.0f, 25.0f);
                t.width = round2(sc);
            } else {
                Location pos = npc.clone().add(horizToCam.clone().multiply(0.45)).add(0, 0.18, 0);
                t.x = round2(pos.getX());
                t.y = round2(pos.getY());
                t.z = round2(pos.getZ());
                t.yaw = round2F(faceYaw);
                t.pitch = clampF(pitchToward(pos, cam), -25.0f, 25.0f);
                t.width = round2(sc * 0.92);
            }
            return t;
        }

        double focusY;
        double baseScale;
        switch (key) {
            case "head":     focusY = 1.65; baseScale = clamp(horizDist * 0.37, 0.60, 0.90); break;
            case "chest":    focusY = 1.18; baseScale = clamp(horizDist * 0.37, 0.72, 1.00); break;
            case "leggings": focusY = 0.78; baseScale = clamp(horizDist * 0.37, 0.70, 0.95); break;
            case "boots":    focusY = 0.40; baseScale = clamp(horizDist * 0.36, 0.68, 0.92); break;
            case "teleport":
            default:         focusY = 1.05; baseScale = clamp(horizDist * 0.34, 0.85, 1.15); break;
        }

        double sideDist = 1.02 * baseScale;
        Location focus = npc.clone().add(0, focusY, 0);

        if ("list".equals(cont)) {
            Location pos = focus.clone().subtract(camRight.clone().multiply(sideDist)).add(horizToCam.clone().multiply(0.15 * baseScale));
            t.x = round2(pos.getX());
            t.y = round2(pos.getY());
            t.z = round2(pos.getZ());
            t.yaw = round2F(Location.normalizeYaw(faceYaw + 14.0f));
            t.pitch = clampF(pitchToward(pos, cam) * 0.5f, -20.0f, 20.0f);
            t.width = round2(0.88 * baseScale);
        } else if ("det".equals(cont)) {
            Location pos = focus.clone().add(camRight.clone().multiply(sideDist)).add(horizToCam.clone().multiply(0.15 * baseScale));
            t.x = round2(pos.getX());
            t.y = round2(pos.getY());
            t.z = round2(pos.getZ());
            t.yaw = round2F(Location.normalizeYaw(faceYaw - 14.0f));
            t.pitch = clampF(pitchToward(pos, cam) * 0.5f, -20.0f, 20.0f);
            t.width = round2(0.84 * baseScale);
        } else {
            double hy = Math.max(npc.getY() + 0.14, focus.getY() - 0.78 * baseScale);
            Location pos = npc.clone().add(horizToCam.clone().multiply(0.38 * baseScale));
            pos.setY(hy);
            t.x = round2(pos.getX());
            t.y = round2(pos.getY());
            t.z = round2(pos.getZ());
            t.yaw = round2F(faceYaw);
            t.pitch = clampF(pitchToward(pos, cam), -28.0f, 28.0f);
            t.width = round2(1.95 * baseScale);
        }
        return t;
    }

    public WorldUiTransform getWorldUiTransform(String angle, String container) {
        String key = normalizeAngleKey(angle);
        String cont = normalizeContainerForAngle(key, container);
        String uiId = getModularWorldUiId(key, cont);
        File file = getWorldUiFile(uiId);
        WorldUiTransform fallback = computeDefaultWorldUiTransform(key, cont);
        if (!file.exists()) {
            return fallback;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        WorldUiTransform t = new WorldUiTransform();
        t.world = cfg.getString("location.world", fallback.world);
        t.x = cfg.contains("location.x") ? cfg.getDouble("location.x") : fallback.x;
        t.y = cfg.contains("location.y") ? cfg.getDouble("location.y") : fallback.y;
        t.z = cfg.contains("location.z") ? cfg.getDouble("location.z") : fallback.z;
        t.yaw = (float) (cfg.contains("location.yaw") ? cfg.getDouble("location.yaw") : fallback.yaw);
        t.pitch = (float) (cfg.contains("location.pitch") ? cfg.getDouble("location.pitch") : fallback.pitch);
        t.width = cfg.getDouble("width", fallback.width);
        return t;
    }

    public void saveWorldUiTransform(String angle, String container, WorldUiTransform t, boolean reloadUui) {
        saveWorldUiTransform(angle, container, t, reloadUui, false);
    }

    public void saveWorldUiTransform(String angle, String container, WorldUiTransform t, boolean reloadUui, boolean pitchOnly) {
        String key = normalizeAngleKey(angle);
        String cont = normalizeContainerForAngle(key, container);
        String uiId = getModularWorldUiId(key, cont);
        File file = getWorldUiFile(uiId);
        YamlConfiguration cfg = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();

        cfg.set("page", getPageNameForContainer(key, cont));
        cfg.set("enabled", true);
        if (!cfg.contains("mode")) cfg.set("mode", "static");
        if (!cfg.contains("look-at")) cfg.set("look-at", "off");
        cfg.set("interactive", false);
        cfg.set("per-player", true);
        if (!cfg.contains("interact-distance")) cfg.set("interact-distance", 6.0);
        cfg.set("width", round2(Math.max(0.3, Math.min(12.0, t.width))));
        cfg.set("location.world", t.world != null ? t.world : "Spawn");
        cfg.set("location.x", round2(t.x));
        cfg.set("location.y", round2(t.y));
        cfg.set("location.z", round2(t.z));
        cfg.set("location.yaw", round2(t.yaw));
        cfg.set("location.pitch", round2(clamp(t.pitch, -89.0, 89.0)));
        cfg.set("visible-to", "all");
        cfg.set("permission", "dccosmetics.wardrobe.view." + key);
        if (!cfg.contains("view-distance")) cfg.set("view-distance", 32.0);
        cfg.set("refresh", 4);
        if (!cfg.contains("brightness")) cfg.set("brightness", 15);
        if (!cfg.contains("layer-gap")) cfg.set("layer-gap", 0.001);
        cfg.set("clickable", false);

        try {
            cfg.save(file);
        } catch (Exception e) {
            e.printStackTrace();
        }

        if (pitchOnly) {
            WardrobeManager mgr = DCCosmetics.getInstance().getWardrobeManager();
            if (mgr != null) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (mgr.isInWardrobe(online) || key.equalsIgnoreCase(mgr.getStudioWorldUiPreview(online))) {
                        applyWorldUiPitchToViewer(online, key, true);
                    }
                }
            }
        } else if (reloadUui) {
            reloadUltimateUiWorldUis(key);
        }
    }

    public void autoSetupAngle(String angle, boolean reloadUui) {
        String key = normalizeAngleKey(angle);
        for (String cont : getContainersForAngle(key)) {
            WorldUiTransform t = computeDefaultWorldUiTransform(key, cont);
            saveWorldUiTransform(key, cont, t, false);
        }
        if (reloadUui) {
            reloadUltimateUiWorldUis(key);
        }
    }

    public void autoSetupAll() {
        for (String angle : WORLD_UI_ANGLES) {
            autoSetupAngle(angle, false);
        }
        reloadUltimateUiWorldUis("overview");
    }

    public void flipWorldUiYaw(String angle, String container) {
        WorldUiTransform cur = getWorldUiTransform(angle, container);
        cur.yaw = round2F(Location.normalizeYaw(cur.yaw + 180.0f));
        saveWorldUiTransform(angle, container, cur, true);
    }

    public void reloadUltimateUiWorldUis(String updatedAngle) {
        if (!Bukkit.getPluginManager().isPluginEnabled("UltimateUI")) return;
        try {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "uui world reload");
        } catch (Throwable ignored) {}

        WardrobeManager mgr = DCCosmetics.getInstance().getWardrobeManager();
        if (mgr == null) return;
        Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> {
            mgr.refreshWorldUiViewers(updatedAngle);
        }, 2L);
    }

    public void applyWorldUiPitchToViewer(Player player, String angle) {
        applyWorldUiPitchToViewer(player, angle, false);
    }

    @SuppressWarnings("unchecked")
    public void applyWorldUiPitchToViewer(Player player, String angle, boolean forceZero) {
        if (player == null || !player.isOnline() || !Bukkit.getPluginManager().isPluginEnabled("UltimateUI")) return;
        ensureUltimateUiReflection();
        if (cachedApiPluginField == null || cachedWorldMgrGetter == null || cachedEntityMapField == null) return;

        String key = normalizeAngleKey(angle);
        try {
            Object api = dev.xqedii.ultimateUI.api.UltimateUIAPI.get();
            Object pluginObj = cachedApiPluginField.get(api);
            Object worldMgr = cachedWorldMgrGetter.invoke(pluginObj);
            if (worldMgr == null) return;
            Map<Integer, Object> entityMap = (Map<Integer, Object>) cachedEntityMapField.get(worldMgr);
            if (entityMap == null || entityMap.isEmpty()) return;

            String prefix = "wb_" + key + "_";
            java.util.UUID viewerUuid = player.getUniqueId();

            for (String cont : getContainersForAngle(key)) {
                String uiId = getModularWorldUiId(key, cont);
                WorldUiTransform t = getWorldUiTransform(key, cont);
                if (!forceZero && Math.abs(t.pitch) < 0.05f) continue;

                World w = t.world != null ? Bukkit.getWorld(t.world) : player.getWorld();
                if (w == null) continue;

                double yawRad = Math.toRadians(t.yaw);
                double hx = -Math.sin(yawRad);
                double hz = Math.cos(yawRad);
                double pitchRad = Math.toRadians(t.pitch);
                double cosP = Math.cos(pitchRad);
                double sinP = Math.sin(pitchRad);
                // Tilted panel normal F' = cosP*H - sinP*U, tilted local UP U' = sinP*H + cosP*U
                double fx = cosP * hx, fy = -sinP, fz = cosP * hz;
                double ux = sinP * hx, uy = cosP,  uz = sinP * hz;

                for (Map.Entry<Integer, Object> entry : entityMap.entrySet()) {
                    Object rec = entry.getValue();
                    if (rec == null) continue;
                    String recText = rec.toString();
                    if (!recText.contains(uiId) && !recText.contains(prefix)) continue;

                    java.lang.reflect.Method viewerM = rec.getClass().getMethod("viewerId");
                    java.lang.reflect.Method keyM = rec.getClass().getMethod("instanceKey");
                    java.util.UUID vid = (java.util.UUID) viewerM.invoke(rec);
                    String ikey = (String) keyM.invoke(rec);
                    if (viewerUuid.equals(vid) && ikey != null
                            && (ikey.equalsIgnoreCase(uiId) || ikey.toLowerCase().startsWith(uiId.toLowerCase() + ":"))) {
                        double[] base = dc.dccosmetics.wardrobe.listener.WardrobePacketListener
                                .getCachedDisplayPos(entry.getKey());
                        if (base == null) continue;

                        double dx = base[0] - t.x;
                        double dy = base[1] - t.y;
                        double dz = base[2] - t.z;
                        double h = dx * hx + dz * hz;
                        double rx = dx - h * hx;
                        double rz = dz - h * hz;
                        double nx = t.x + rx + h * fx + dy * ux;
                        double ny = t.y      + h * fy + dy * uy;
                        double nz = t.z + rz + h * fz + dy * uz;

                        Location targetLoc = new Location(w, nx, ny, nz, t.yaw, t.pitch);
                        dc.dccosmetics.wardrobe.camera.CinematicCameraEngine.sendFullPrecisionDisplaySync(
                                player, entry.getKey(), targetLoc, t.yaw, t.pitch);
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void ensureUltimateUiReflection() {
        if (reflectChecked) return;
        reflectChecked = true;
        try {
            Class<?> apiClazz = Class.forName("dev.xqedii.ultimateUI.api.UltimateUIAPI");
            cachedApiPluginField = apiClazz.getDeclaredField("Xqedii_348hxz7");
            cachedApiPluginField.setAccessible(true);
            Class<?> pluginClazz = cachedApiPluginField.getType();
            cachedWorldMgrGetter = pluginClazz.getMethod("Xqedii_k5a5fqp");
            Class<?> worldMgrClazz = Class.forName("dev.xqedii.ultimateUI.Xqedii_snbs7jm");
            cachedEntityMapField = worldMgrClazz.getField("Xqedii_2oiql8b");
        } catch (Throwable ignored) {}
    }

    private static float yawFromDir(Vector v) {
        Location tmp = new Location(null, 0, 0, 0);
        tmp.setDirection(v);
        return tmp.getYaw();
    }

    private static float pitchToward(Location from, Location to) {
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        double hd = Math.hypot(dx, dz);
        if (hd < 1e-4) return 0f;
        return round2F((float) -Math.toDegrees(Math.atan2(dy, hd)));
    }

    private static double clamp(double v, double mn, double mx) {
        return Math.max(mn, Math.min(mx, v));
    }

    private static float clampF(float v, float mn, float mx) {
        return Math.max(mn, Math.min(mx, v));
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static float round2F(float v) {
        return Math.round(v * 100.0f) / 100.0f;
    }
}
