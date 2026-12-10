package dc.dccosmetics.wardrobe;

import dc.dccosmetics.DCCosmetics;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Manages full Wardrobe Studio preset backups/restores and per-admin Copy/Paste clipboards
 * (including exact transform paste, camera-relative paste, mirror Left<->Right, and clone-to-all).
 */
public class WardrobePresetManager {

    private static final int MAX_AUTO_BACKUPS = 6;
    private static final SimpleDateFormat FILE_TS = new SimpleDateFormat("MMdd_HHmmss", Locale.ROOT);
    private static final SimpleDateFormat DISPLAY_TS = new SimpleDateFormat("MMM dd HH:mm:ss", Locale.ROOT);

    public static class PresetInfo {
        public String id;
        public String displayName;
        public boolean autoBackup;
        public long createdAt;
        public String createdBy;
        public int cameraCount;
        public int uiCount;
        public File file;

        public String formattedTime() {
            return DISPLAY_TS.format(new Date(createdAt));
        }
    }

    public static class PanelClip {
        public String sourceAngle;
        public String sourceContainer;
        public WardrobeRoom.WorldUiTransform raw;
        public double camOffsetFwd;
        public double camOffsetRight;
        public double camOffsetY;
        public float relYawToCam;
    }

    public static class AngleClip {
        public String sourceAngle;
        public Location cameraCopy;
        public final Map<String, PanelClip> panels = new LinkedHashMap<>();
    }

    private final Map<UUID, PanelClip> panelClipboard = new HashMap<>();
    private final Map<UUID, AngleClip> angleClipboard = new HashMap<>();

    public File getPresetsDir() {
        File dir = new File(DCCosmetics.getInstance().getDataFolder(), "wardrobe/presets");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public List<PresetInfo> listPresets() {
        File dir = getPresetsDir();
        File[] files = dir.listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        List<PresetInfo> out = new ArrayList<>();
        if (files == null) return out;

        for (File f : files) {
            try {
                YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
                PresetInfo info = new PresetInfo();
                info.file = f;
                info.id = f.getName().substring(0, f.getName().length() - 4);
                info.displayName = cfg.getString("meta.name", info.id);
                info.autoBackup = cfg.getBoolean("meta.auto", false);
                info.createdAt = cfg.getLong("meta.createdAt", f.lastModified());
                info.createdBy = cfg.getString("meta.createdBy", "System");
                ConfigurationSection camSec = cfg.getConfigurationSection("cameras");
                ConfigurationSection uiSec = cfg.getConfigurationSection("worldUis");
                info.cameraCount = camSec != null ? camSec.getKeys(false).size() : 0;
                info.uiCount = uiSec != null ? uiSec.getKeys(false).size() : 0;
                out.add(info);
            } catch (Throwable ignored) {}
        }

        // Manual presets first (newest first), then auto-backups (newest first)
        out.sort(Comparator
                .comparing((PresetInfo p) -> p.autoBackup)
                .thenComparing(Comparator.comparingLong((PresetInfo p) -> p.createdAt).reversed()));
        return out;
    }

    public String savePreset(WardrobeRoom room, String rawName, Player actor, boolean autoBackup) {
        if (room == null) return null;
        String clean = rawName == null ? "" : rawName.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        if (clean.isEmpty()) {
            clean = (autoBackup ? "auto_" : "preset_") + FILE_TS.format(new Date());
        } else if (autoBackup && !clean.startsWith("auto_")) {
            clean = "auto_" + clean;
        }
        String display = (rawName != null && !rawName.isBlank()) ? rawName.trim() : clean;

        File file = new File(getPresetsDir(), clean + ".yml");
        if (!autoBackup && file.exists()) {
            clean = clean + "_" + FILE_TS.format(new Date());
            file = new File(getPresetsDir(), clean + ".yml");
        }

        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("meta.name", display);
        cfg.set("meta.auto", autoBackup);
        cfg.set("meta.createdAt", System.currentTimeMillis());
        cfg.set("meta.createdBy", actor != null ? actor.getName() : "Console");

        for (String angle : WardrobeRoom.WORLD_UI_ANGLES) {
            Location cam = room.getCamera(angle);
            if (cam != null && cam.getWorld() != null) {
                String path = "cameras." + angle;
                cfg.set(path + ".world", cam.getWorld().getName());
                cfg.set(path + ".x", cam.getX());
                cfg.set(path + ".y", cam.getY());
                cfg.set(path + ".z", cam.getZ());
                cfg.set(path + ".yaw", (double) cam.getYaw());
                cfg.set(path + ".pitch", (double) cam.getPitch());
            }

            for (String cont : WardrobeRoom.getContainersForAngle(angle)) {
                WardrobeRoom.WorldUiTransform t = room.getWorldUiTransform(angle, cont);
                String uiId = WardrobeRoom.getModularWorldUiId(angle, cont);
                String path = "worldUis." + uiId;
                cfg.set(path + ".angle", angle);
                cfg.set(path + ".container", cont);
                cfg.set(path + ".world", t.world);
                cfg.set(path + ".x", t.x);
                cfg.set(path + ".y", t.y);
                cfg.set(path + ".z", t.z);
                cfg.set(path + ".yaw", (double) t.yaw);
                cfg.set(path + ".pitch", (double) t.pitch);
                cfg.set(path + ".width", t.width);
            }
        }

        try {
            cfg.save(file);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }

        if (autoBackup) {
            pruneAutoBackups();
        }
        return clean;
    }

    public String autoBackup(WardrobeRoom room, String reason, Player actor) {
        String tag = (reason == null ? "backup" : reason) + "_" + FILE_TS.format(new Date());
        return savePreset(room, tag, actor, true);
    }

    private void pruneAutoBackups() {
        List<PresetInfo> autos = new ArrayList<>();
        for (PresetInfo p : listPresets()) {
            if (p.autoBackup) autos.add(p);
        }
        if (autos.size() <= MAX_AUTO_BACKUPS) return;
        for (int i = MAX_AUTO_BACKUPS; i < autos.size(); i++) {
            try {
                autos.get(i).file.delete();
            } catch (Throwable ignored) {}
        }
    }

    public boolean restorePreset(WardrobeRoom room, String id, Player actor) {
        if (room == null || id == null || id.isBlank()) return false;
        File file = new File(getPresetsDir(), id + ".yml");
        if (!file.exists()) return false;

        // Protect current layout before restoring
        autoBackup(room, "before_restore", actor);

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection camSec = cfg.getConfigurationSection("cameras");
        if (camSec != null) {
            for (String angle : camSec.getKeys(false)) {
                ConfigurationSection c = camSec.getConfigurationSection(angle);
                if (c == null) continue;
                World w = Bukkit.getWorld(c.getString("world", "Spawn"));
                if (w == null) continue;
                Location loc = new Location(w,
                        c.getDouble("x"), c.getDouble("y"), c.getDouble("z"),
                        (float) c.getDouble("yaw"), (float) c.getDouble("pitch"));
                room.saveCamera(angle, loc);
            }
        }

        ConfigurationSection uiSec = cfg.getConfigurationSection("worldUis");
        if (uiSec != null) {
            for (String uiId : uiSec.getKeys(false)) {
                ConfigurationSection u = uiSec.getConfigurationSection(uiId);
                if (u == null) continue;
                String angle = u.getString("angle", "");
                String cont = u.getString("container", "");
                if (angle.isEmpty() || cont.isEmpty()) continue;

                WardrobeRoom.WorldUiTransform t = new WardrobeRoom.WorldUiTransform();
                t.world = u.getString("world", "Spawn");
                t.x = u.getDouble("x");
                t.y = u.getDouble("y");
                t.z = u.getDouble("z");
                t.yaw = (float) u.getDouble("yaw");
                t.pitch = (float) u.getDouble("pitch");
                t.width = u.getDouble("width", 1.0);
                room.saveWorldUiTransform(angle, cont, t, false);
            }
        }

        room.reloadUltimateUiWorldUis("overview");
        return true;
    }

    public boolean deletePreset(String id) {
        if (id == null || id.isBlank()) return false;
        File file = new File(getPresetsDir(), id + ".yml");
        return file.exists() && file.delete();
    }

    // ── Copy & Paste Clipboard Engine ─────────────────────────────

    public PanelClip copyPanel(WardrobeRoom room, Player player, String angle, String container) {
        if (room == null || player == null) return null;
        String key = WardrobeRoom.normalizeAngleKey(angle);
        String cont = WardrobeRoom.normalizeContainerForAngle(key, container);
        PanelClip clip = capturePanelClip(room, key, cont);
        panelClipboard.put(player.getUniqueId(), clip);
        return clip;
    }

    public AngleClip copyAngle(WardrobeRoom room, Player player, String angle) {
        if (room == null || player == null) return null;
        String key = WardrobeRoom.normalizeAngleKey(angle);
        AngleClip aClip = new AngleClip();
        aClip.sourceAngle = key;
        Location cam = room.getCamera(key);
        aClip.cameraCopy = cam != null ? cam.clone() : null;
        for (String cont : WardrobeRoom.getContainersForAngle(key)) {
            aClip.panels.put(cont, capturePanelClip(room, key, cont));
        }
        angleClipboard.put(player.getUniqueId(), aClip);
        return aClip;
    }

    public PanelClip getPanelClip(Player player) {
        return player != null ? panelClipboard.get(player.getUniqueId()) : null;
    }

    public AngleClip getAngleClip(Player player) {
        return player != null ? angleClipboard.get(player.getUniqueId()) : null;
    }

    public boolean pastePanelExact(WardrobeRoom room, Player player, String targetAngle, String targetContainer) {
        PanelClip clip = getPanelClip(player);
        if (room == null || clip == null) return false;

        String key = WardrobeRoom.normalizeAngleKey(targetAngle);
        String cont = WardrobeRoom.normalizeContainerForAngle(key, targetContainer);
        WardrobeRoom.WorldUiTransform cur = room.getWorldUiTransform(key, cont);
        WardrobeRoom.WorldUiTransform next = copyTransform(clip.raw);
        if (cur.world != null) next.world = cur.world;
        room.saveWorldUiTransform(key, cont, next, true);
        return true;
    }

    public boolean pastePanelRelative(WardrobeRoom room, Player player, String targetAngle, String targetContainer, boolean mirror) {
        PanelClip clip = getPanelClip(player);
        if (room == null || clip == null) return false;
        String key = WardrobeRoom.normalizeAngleKey(targetAngle);
        String cont = WardrobeRoom.normalizeContainerForAngle(key, targetContainer);
        WardrobeRoom.WorldUiTransform out = applyClipRelativeToAngle(room, clip, key, mirror);
        if (out == null) return false;
        room.saveWorldUiTransform(key, cont, out, true);
        return true;
    }

    public boolean pasteAngleRelative(WardrobeRoom room, Player player, String targetAngle) {
        AngleClip aClip = getAngleClip(player);
        if (room == null || aClip == null || aClip.panels.isEmpty()) return false;
        String key = WardrobeRoom.normalizeAngleKey(targetAngle);
        autoBackup(room, "before_paste_" + key, player);

        for (String cont : WardrobeRoom.getContainersForAngle(key)) {
            PanelClip pClip = aClip.panels.get(cont);
            if (pClip == null) continue;
            WardrobeRoom.WorldUiTransform out = applyClipRelativeToAngle(room, pClip, key, false);
            if (out != null) {
                room.saveWorldUiTransform(key, cont, out, false);
            }
        }
        room.reloadUltimateUiWorldUis(key);
        return true;
    }

    public int pasteAngleToAllSlots(WardrobeRoom room, Player player) {
        AngleClip aClip = getAngleClip(player);
        if (room == null || aClip == null || aClip.panels.isEmpty()) return 0;
        autoBackup(room, "before_paste_all_slots", player);

        List<String> slotAngles = Arrays.asList("head", "chest", "leggings", "boots", "teleport");
        int count = 0;
        for (String targetAngle : slotAngles) {
            for (String cont : WardrobeRoom.getContainersForAngle(targetAngle)) {
                PanelClip pClip = aClip.panels.get(cont);
                if (pClip == null) continue;
                WardrobeRoom.WorldUiTransform out = applyClipRelativeToAngle(room, pClip, targetAngle, false);
                if (out != null) {
                    room.saveWorldUiTransform(targetAngle, cont, out, false);
                    count++;
                }
            }
        }
        room.reloadUltimateUiWorldUis(aClip.sourceAngle);
        return count;
    }

    private PanelClip capturePanelClip(WardrobeRoom room, String angle, String cont) {
        WardrobeRoom.WorldUiTransform t = room.getWorldUiTransform(angle, cont);
        PanelClip clip = new PanelClip();
        clip.sourceAngle = angle;
        clip.sourceContainer = cont;
        clip.raw = copyTransform(t);

        Location cam = resolveRefCamera(room, angle);
        Location npc = room.getNpcStand();
        if (cam != null) {
            Vector fwd = resolveCamForward(cam, npc);
            Vector right = new Vector(-fwd.getZ(), 0, fwd.getX()).normalize();
            Vector toUi = new Vector(t.x - cam.getX(), 0, t.z - cam.getZ());
            clip.camOffsetFwd = toUi.dot(fwd);
            clip.camOffsetRight = toUi.dot(right);
            clip.camOffsetY = t.y - cam.getY();

            float faceYaw = yawFromDir(fwd.clone().multiply(-1));
            clip.relYawToCam = wrapAngle180(t.yaw - faceYaw);
        }
        return clip;
    }

    private WardrobeRoom.WorldUiTransform applyClipRelativeToAngle(WardrobeRoom room, PanelClip clip, String targetAngle, boolean mirror) {
        Location cam = resolveRefCamera(room, targetAngle);
        Location npc = room.getNpcStand();
        if (cam == null) return copyTransform(clip.raw);

        Vector fwd = resolveCamForward(cam, npc);
        Vector right = new Vector(-fwd.getZ(), 0, fwd.getX()).normalize();

        double useRight = mirror ? -clip.camOffsetRight : clip.camOffsetRight;
        float useRelYaw = mirror ? -clip.relYawToCam : clip.relYawToCam;

        WardrobeRoom.WorldUiTransform out = new WardrobeRoom.WorldUiTransform();
        out.world = cam.getWorld() != null ? cam.getWorld().getName() : clip.raw.world;
        out.x = cam.getX() + fwd.getX() * clip.camOffsetFwd + right.getX() * useRight;
        out.z = cam.getZ() + fwd.getZ() * clip.camOffsetFwd + right.getZ() * useRight;
        out.y = cam.getY() + clip.camOffsetY;

        float faceYaw = yawFromDir(fwd.clone().multiply(-1));
        out.yaw = Location.normalizeYaw(faceYaw + useRelYaw);
        out.pitch = clip.raw.pitch;
        out.width = clip.raw.width;
        return out;
    }

    private static Location resolveRefCamera(WardrobeRoom room, String angle) {
        Location cam = room.getCamera(angle);
        if (cam == null) cam = room.getSpawn();
        return cam;
    }

    private static Vector resolveCamForward(Location cam, Location npc) {
        if (npc != null && cam.getWorld() != null && cam.getWorld().equals(npc.getWorld())) {
            Vector d = new Vector(npc.getX() - cam.getX(), 0, npc.getZ() - cam.getZ());
            if (d.lengthSquared() >= 0.01) {
                return d.normalize();
            }
        }
        Vector dir = cam.getDirection().clone().setY(0);
        if (dir.lengthSquared() < 0.01) dir = new Vector(0, 0, 1);
        return dir.normalize();
    }

    private static WardrobeRoom.WorldUiTransform copyTransform(WardrobeRoom.WorldUiTransform src) {
        WardrobeRoom.WorldUiTransform t = new WardrobeRoom.WorldUiTransform();
        t.world = src.world;
        t.x = src.x;
        t.y = src.y;
        t.z = src.z;
        t.yaw = src.yaw;
        t.pitch = src.pitch;
        t.width = src.width;
        return t;
    }

    private static float yawFromDir(Vector v) {
        Location tmp = new Location(null, 0, 0, 0);
        tmp.setDirection(v);
        return tmp.getYaw();
    }

    private static float wrapAngle180(float angle) {
        float a = angle % 360f;
        if (a < -180f) a += 360f;
        if (a > 180f) a -= 360f;
        return a;
    }
}
