package dc.dcessentials.modules.abyssal;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.database.DatabaseManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crash-safe isolated per-player inventory store and mirror/transfer progression ledger.
 * Ensures Real-World inventories and Abyssal Dimension inventories remain 100% separated
 * while worn Abyssal Armor passes freely across the threshold.
 */
public class AbyssalInventoryStore {

    public enum DimensionMode {
        REAL_WORLD,
        ABYSSAL
    }

    public static final class PlayerAbyssalRecord {
        public final UUID uuid;
        public DimensionMode mode = DimensionMode.REAL_WORLD;
        public String realWorldBase64 = "";
        public String abyssalBase64 = "";
        public final List<ItemStack> transferStash = new ArrayList<>();
        public final Set<String> discoveredMirrors = new LinkedHashSet<>();
        public @Nullable Location returnLocation;
        public String returnWorldName = "";
        public double returnX, returnY, returnZ;
        public float returnYaw, returnPitch;

        public PlayerAbyssalRecord(UUID uuid) {
            this.uuid = uuid;
        }

        public void setReturnLocation(@Nullable Location loc) {
            if (loc != null && loc.getWorld() != null) {
                this.returnLocation = loc.clone();
                this.returnWorldName = loc.getWorld().getName();
                this.returnX = loc.getX();
                this.returnY = loc.getY();
                this.returnZ = loc.getZ();
                this.returnYaw = loc.getYaw();
                this.returnPitch = loc.getPitch();
            }
        }

        public @Nullable Location resolveReturnLocation() {
            if (returnWorldName != null && !returnWorldName.isBlank()) {
                World w = AbyssalConfig.findWorld(returnWorldName);
                if (w != null) {
                    Location resolved = new Location(w, returnX, returnY, returnZ, returnYaw, returnPitch);
                    this.returnLocation = resolved;
                    return resolved.clone();
                }
            }
            return returnLocation != null && returnLocation.getWorld() != null ? returnLocation.clone() : null;
        }
    }

    private final DCCosmetics plugin;
    private final File playersDir;
    private final Map<UUID, PlayerAbyssalRecord> cache = new ConcurrentHashMap<>();

    public AbyssalInventoryStore(DCCosmetics plugin, AbyssalConfig config) {
        this.plugin = plugin;
        this.playersDir = new File(config.getBaseDir(), "players");
        if (!playersDir.exists()) playersDir.mkdirs();
        migrateLegacyYamlToDatabase();
    }

    public PlayerAbyssalRecord getOrLoad(UUID uuid) {
        return cache.computeIfAbsent(uuid, this::loadFromDisk);
    }

    public synchronized boolean isInAbyssalMode(UUID uuid) {
        return getOrLoad(uuid).mode == DimensionMode.ABYSSAL;
    }

    /**
     * Switches player into isolated Abyssal Inventory mode.
     * Snapshots current Real-World non-armor inventory safely to disk BEFORE replacing slots.
     */
    public synchronized boolean transitionToAbyssal(Player player, @Nullable Location returnLocation) {
        if (player == null || !player.isOnline()) return false;
        PlayerAbyssalRecord rec = getOrLoad(player.getUniqueId());
        if (rec.mode == DimensionMode.ABYSSAL) {
            if (returnLocation != null) {
                rec.setReturnLocation(returnLocation);
                saveToDisk(rec);
            }
            return false;
        }

        if (returnLocation != null) {
            rec.setReturnLocation(returnLocation);
        }
        rec.realWorldBase64 = encodeNonArmorInventory(player.getInventory());
        rec.mode = DimensionMode.ABYSSAL;
        // Persist real-world snapshot to disk FIRST before mutating active slots (crash protection)
        saveToDisk(rec);

        applyNonArmorInventory(player.getInventory(), rec.abyssalBase64);
        player.setItemOnCursor(null);
        player.updateInventory();
        return true;
    }

    /**
     * Switches player back to Real-World Inventory mode.
     * Snapshots Abyssal non-armor inventory safely to disk BEFORE restoring Real-World items.
     */
    public synchronized boolean transitionToRealWorld(Player player) {
        if (player == null || !player.isOnline()) return false;
        PlayerAbyssalRecord rec = getOrLoad(player.getUniqueId());
        if (rec.mode != DimensionMode.ABYSSAL) {
            return false;
        }

        rec.abyssalBase64 = encodeNonArmorInventory(player.getInventory());
        rec.mode = DimensionMode.REAL_WORLD;
        saveToDisk(rec);

        applyNonArmorInventory(player.getInventory(), rec.realWorldBase64);
        player.setItemOnCursor(null);
        player.updateInventory();
        return true;
    }

    /**
     * Safely flushes the active inventory snapshot for players still in Abyssal mode during shutdown/quit.
     */
    public synchronized void flushActiveSnapshot(Player player) {
        if (player == null) return;
        PlayerAbyssalRecord rec = getOrLoad(player.getUniqueId());
        if (rec.mode == DimensionMode.ABYSSAL) {
            rec.abyssalBase64 = encodeNonArmorInventory(player.getInventory());
        } else {
            rec.realWorldBase64 = encodeNonArmorInventory(player.getInventory());
        }
        saveToDisk(rec);
    }

    public synchronized void unload(UUID uuid) {
        PlayerAbyssalRecord rec = cache.remove(uuid);
        if (rec != null) saveToDisk(rec);
    }

    public synchronized void saveAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            flushActiveSnapshot(player);
        }
        for (PlayerAbyssalRecord rec : cache.values()) {
            saveToDisk(rec);
        }
    }

    public synchronized boolean recordDiscoveredMirror(UUID uuid, String mirrorId) {
        if (mirrorId == null || mirrorId.isBlank()) return false;
        PlayerAbyssalRecord rec = getOrLoad(uuid);
        boolean added = rec.discoveredMirrors.add(mirrorId.toLowerCase(Locale.ROOT));
        if (added) saveToDisk(rec);
        return added;
    }

    public synchronized Set<String> getDiscoveredMirrors(UUID uuid) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(getOrLoad(uuid).discoveredMirrors));
    }

    public synchronized void addTransferStashItem(UUID uuid, ItemStack item) {
        if (item == null || item.getType().isAir()) return;
        PlayerAbyssalRecord rec = getOrLoad(uuid);
        rec.transferStash.add(item.clone());
        saveToDisk(rec);
    }

    public synchronized List<ItemStack> getTransferStashCopy(UUID uuid) {
        PlayerAbyssalRecord rec = getOrLoad(uuid);
        List<ItemStack> copy = new ArrayList<>(rec.transferStash.size());
        for (ItemStack it : rec.transferStash) {
            if (it != null && !it.getType().isAir()) copy.add(it.clone());
        }
        return copy;
    }

    public synchronized @Nullable ItemStack removeTransferStashItem(UUID uuid, int index) {
        PlayerAbyssalRecord rec = getOrLoad(uuid);
        if (index < 0 || index >= rec.transferStash.size()) return null;
        ItemStack removed = rec.transferStash.remove(index);
        saveToDisk(rec);
        return removed;
    }

    public synchronized @Nullable Location getReturnLocation(UUID uuid) {
        return getOrLoad(uuid).resolveReturnLocation();
    }

    private static String encodeNonArmorInventory(PlayerInventory inv) {
        // 36 storage slots + 1 offhand slot = 37 items
        ItemStack[] bundle = new ItemStack[37];
        ItemStack[] storage = inv.getStorageContents();
        for (int i = 0; i < 36; i++) {
            bundle[i] = (i < storage.length && storage[i] != null) ? storage[i].clone() : null;
        }
        ItemStack offhand = inv.getItemInOffHand();
        bundle[36] = !offhand.getType().isAir() ? offhand.clone() : null;
        byte[] bytes = ItemStack.serializeItemsAsBytes(bundle);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static void applyNonArmorInventory(PlayerInventory inv, String base64) {
        ItemStack[] cleared = new ItemStack[36];
        inv.setStorageContents(cleared);
        inv.setItemInOffHand(new ItemStack(Material.AIR));

        if (base64 == null || base64.isBlank()) return;
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            ItemStack[] bundle = ItemStack.deserializeItemsFromBytes(bytes);
            ItemStack[] storage = new ItemStack[36];
            for (int i = 0; i < Math.min(36, bundle.length); i++) {
                storage[i] = bundle[i];
            }
            inv.setStorageContents(storage);
            if (bundle.length > 36 && bundle[36] != null) {
                inv.setItemInOffHand(bundle[36]);
            }
        } catch (Throwable t) {
            Bukkit.getLogger().warning("[Abyssal] Failed deserializing isolated inventory bundle: " + t.getMessage());
        }
    }

    private void migrateLegacyYamlToDatabase() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null) return;
        if (db.getAbyssalStateSync("yaml_players_migrated_at") != null) return;

        File[] files = playersDir.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files == null || files.length == 0) {
            db.setAbyssalStateSync("yaml_players_migrated_at", String.valueOf(System.currentTimeMillis()));
            return;
        }
        int migrated = 0;
        for (File file : files) {
            String base = file.getName().substring(0, file.getName().length() - 4);
            try {
                UUID uid = UUID.fromString(base);
                if (db.loadAbyssalPlayerSync(uid) != null) continue;
                PlayerAbyssalRecord rec = loadFromYamlFile(uid, file);
                if (rec != null) {
                    saveToDatabase(db, rec, true);
                    migrated++;
                }
            } catch (IllegalArgumentException ignored) {}
        }
        db.setAbyssalStateSync("yaml_players_migrated_at", String.valueOf(System.currentTimeMillis()));
        if (migrated > 0) {
            plugin.getLogger().info("[Abyssal] Migrated " + migrated + " legacy Abyssal player file(s) into SQL database.");
        }
    }

    private PlayerAbyssalRecord loadFromDisk(UUID uuid) {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null) {
            DatabaseManager.AbyssalPlayerRow row = db.loadAbyssalPlayerSync(uuid);
            if (row != null) {
                PlayerAbyssalRecord rec = new PlayerAbyssalRecord(uuid);
                try {
                    rec.mode = DimensionMode.valueOf((row.mode() != null ? row.mode() : "REAL_WORLD").toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ignored) {
                    rec.mode = DimensionMode.REAL_WORLD;
                }
                rec.realWorldBase64 = row.realInvB64() != null ? row.realInvB64() : "";
                rec.abyssalBase64 = row.abyssalInvB64() != null ? row.abyssalInvB64() : "";
                if (row.returnWorld() != null && !row.returnWorld().isBlank()) {
                    rec.returnWorldName = row.returnWorld();
                    rec.returnX = row.returnX();
                    rec.returnY = row.returnY();
                    rec.returnZ = row.returnZ();
                    rec.returnYaw = row.returnYaw();
                    rec.returnPitch = row.returnPitch();
                    rec.resolveReturnLocation();
                }
                if (row.discoveredMirrorsJoined() != null && !row.discoveredMirrorsJoined().isBlank()) {
                    for (String m : row.discoveredMirrorsJoined().split("\\R")) {
                        if (m != null && !m.isBlank()) rec.discoveredMirrors.add(m.trim());
                    }
                }
                if (row.transferStashEncoded() != null && !row.transferStashEncoded().isBlank()) {
                    for (String b64 : row.transferStashEncoded().split("\\R")) {
                        if (b64 == null || b64.isBlank()) continue;
                        try {
                            ItemStack stack = ItemStack.deserializeBytes(Base64.getDecoder().decode(b64.trim()));
                            if (!stack.getType().isAir()) rec.transferStash.add(stack);
                        } catch (Throwable ignored) {}
                    }
                }
                return rec;
            }
        }

        File file = new File(playersDir, uuid + ".yml");
        PlayerAbyssalRecord rec = loadFromYamlFile(uuid, file);
        if (rec == null) return new PlayerAbyssalRecord(uuid);
        if (db != null) {
            saveToDatabase(db, rec, true);
        }
        return rec;
    }

    private @Nullable PlayerAbyssalRecord loadFromYamlFile(UUID uuid, File file) {
        if (file == null || !file.exists()) return null;
        PlayerAbyssalRecord rec = new PlayerAbyssalRecord(uuid);
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        try {
            rec.mode = DimensionMode.valueOf(cfg.getString("mode", "REAL_WORLD").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            rec.mode = DimensionMode.REAL_WORLD;
        }
        rec.realWorldBase64 = cfg.getString("real-world-inventory", "");
        rec.abyssalBase64 = cfg.getString("abyssal-inventory", "");
        var retSec = cfg.getConfigurationSection("return-location");
        if (retSec != null) {
            rec.returnWorldName = retSec.getString("world", "");
            rec.returnX = retSec.getDouble("x");
            rec.returnY = retSec.getDouble("y");
            rec.returnZ = retSec.getDouble("z");
            rec.returnYaw = (float) retSec.getDouble("yaw", 0.0);
            rec.returnPitch = (float) retSec.getDouble("pitch", 0.0);
            rec.resolveReturnLocation();
        }
        rec.discoveredMirrors.addAll(cfg.getStringList("discovered-mirrors"));

        for (String b64 : cfg.getStringList("transfer-stash")) {
            if (b64 == null || b64.isBlank()) continue;
            try {
                ItemStack stack = ItemStack.deserializeBytes(Base64.getDecoder().decode(b64));
                if (!stack.getType().isAir()) rec.transferStash.add(stack);
            } catch (Throwable ignored) {}
        }
        return rec;
    }

    private void saveToDatabase(DatabaseManager db, PlayerAbyssalRecord rec, boolean sync) {
        List<String> encodedStash = new ArrayList<>(rec.transferStash.size());
        for (ItemStack it : rec.transferStash) {
            if (it == null || it.getType().isAir()) continue;
            encodedStash.add(Base64.getEncoder().encodeToString(it.serializeAsBytes()));
        }
        String retWorld = rec.returnWorldName;
        double rx = rec.returnX, ry = rec.returnY, rz = rec.returnZ;
        float ryaw = rec.returnYaw, rpitch = rec.returnPitch;
        if ((retWorld == null || retWorld.isBlank()) && rec.returnLocation != null && rec.returnLocation.getWorld() != null) {
            retWorld = rec.returnLocation.getWorld().getName();
            rx = rec.returnLocation.getX();
            ry = rec.returnLocation.getY();
            rz = rec.returnLocation.getZ();
            ryaw = rec.returnLocation.getYaw();
            rpitch = rec.returnLocation.getPitch();
        }
        db.saveAbyssalPlayer(new DatabaseManager.AbyssalPlayerRow(
                rec.uuid,
                rec.mode.name(),
                rec.realWorldBase64,
                rec.abyssalBase64,
                String.join("\n", encodedStash),
                String.join("\n", rec.discoveredMirrors),
                retWorld, rx, ry, rz, ryaw, rpitch,
                System.currentTimeMillis()
        ), sync);
    }

    private void saveToDisk(PlayerAbyssalRecord rec) {
        if (rec == null || dc.dcessentials.modules.diagnostics.SandboxContext.isSandboxUuid(rec.uuid)) {
            return;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null) {
            saveToDatabase(db, rec, true);
            return;
        }
        File target = new File(playersDir, rec.uuid + ".yml");
        File temp = new File(playersDir, rec.uuid + ".yml.tmp");
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("mode", rec.mode.name());
        cfg.set("real-world-inventory", rec.realWorldBase64);
        cfg.set("abyssal-inventory", rec.abyssalBase64);
        Location retLoc = rec.resolveReturnLocation();
        if (retLoc != null) {
            AbyssalConfig.writeLocation(cfg.createSection("return-location"), retLoc);
        }
        cfg.set("discovered-mirrors", new ArrayList<>(rec.discoveredMirrors));

        List<String> encodedStash = new ArrayList<>(rec.transferStash.size());
        for (ItemStack it : rec.transferStash) {
            if (it == null || it.getType().isAir()) continue;
            encodedStash.add(Base64.getEncoder().encodeToString(it.serializeAsBytes()));
        }
        cfg.set("transfer-stash", encodedStash);

        try {
            cfg.save(temp);
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFallback) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("[Abyssal] Failed atomic save for " + rec.uuid + ": " + e.getMessage());
        }
    }
}
