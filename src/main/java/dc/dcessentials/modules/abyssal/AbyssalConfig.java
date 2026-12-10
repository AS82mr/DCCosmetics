package dc.dcessentials.modules.abyssal;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.randomscripts.RandomScriptsManager;
import dc.dcessentials.modules.randomscripts.SlumsWorldService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * Authoritative configuration and WorldGuard boundary resolver for the Abyssal Dimension
 * (Corvus's Sunken Town in {@code islands / abyssal} entered from LowerCity {@code hole1} / {@code hole2}).
 */
public class AbyssalConfig {

    public static final NamespacedKey TRANSFERABLE_KEY = new NamespacedKey("dcessentials", "abyssal_transferable");

    private final DCCosmetics plugin;
    private final File baseDir;
    private final File configFile;

    private String abyssalWorldName = "islands";
    private String abyssalRegionId = "abyssal";
    private String machineRegionId = "abyssal_machine";
    private String lowerCityWorldName = "lowercity";
    private final Set<String> configuredHoleRegions = new LinkedHashSet<>(List.of("hole1", "hole2"));

    private @Nullable Location spawnLocation;
    private @Nullable Location exitLocation;

    // Containment flags
    private boolean requireFullAbyssalArmor = true;
    private boolean soulbindArmorInAbyssal = true;
    private boolean blockFly = true;
    private boolean blockVaults = true;
    private boolean blockTeleports = true;
    private boolean blockAdapt = true;
    private boolean blockVoidWarper = true;

    private final Set<String> blockedCommands = new LinkedHashSet<>();
    private final Set<String> transferableItemIds = new LinkedHashSet<>();

    // Gravity & movement
    private boolean gravityEnabled = true;
    private double gravityScalar = -0.65;
    private double jumpScalar = 0.38;
    private double safeFallBonus = 11.0;
    private boolean fastDescentEnabled = true;
    private double fastDescentAccel = -0.085;
    private double fastDescentMaxSpeed = -0.65;

    // Fever-dream atmosphere & audio
    private boolean atmosphereEnabled = true;
    private long playerDreamTime = 14400L;
    private boolean helmetOverlayEnabled = false;
    private String helmetOverlayKey = "dragoncote:misc/abyssal_dream_vignette";
    private boolean vfxMistAndFogEnabled = false;
    private boolean vfxGodRaysEnabled = false;
    private boolean customSoundsEnabled = true;
    private boolean fallbackChimesEnabled = true;

    // Crystal mining & Purple anomaly tuning
    private int crystalRegenSeconds = 60;
    private int anomalyIntervalSeconds = 900;
    private int anomalyMaxActive = 3;
    private int anomalyLifetimeSeconds = 300;
    private int anomalyMinY = 34;
    private int anomalyMaxY = 50;

    public AbyssalConfig(DCCosmetics plugin) {
        this.plugin = plugin;
        this.baseDir = new File(plugin.getDataFolder(), "abyssal");
        if (!baseDir.exists()) baseDir.mkdirs();
        this.configFile = new File(baseDir, "config.yml");
    }

    public File getBaseDir() { return baseDir; }
    public String getAbyssalWorldName() { return abyssalWorldName; }
    public String getAbyssalRegionId() { return abyssalRegionId; }
    public String getMachineRegionId() { return machineRegionId; }
    public String getLowerCityWorldName() { return lowerCityWorldName; }

    public boolean isRequireFullAbyssalArmor() { return requireFullAbyssalArmor; }
    public boolean isSoulbindArmorInAbyssal() { return soulbindArmorInAbyssal; }
    public boolean isBlockFly() { return blockFly; }
    public boolean isBlockVaults() { return blockVaults; }
    public boolean isBlockTeleports() { return blockTeleports; }
    public boolean isBlockAdapt() { return blockAdapt; }
    public boolean isBlockVoidWarper() { return blockVoidWarper; }

    public boolean isGravityEnabled() { return gravityEnabled; }
    public double getGravityScalar() { return gravityScalar; }
    public double getJumpScalar() { return jumpScalar; }
    public double getSafeFallBonus() { return safeFallBonus; }
    public boolean isFastDescentEnabled() { return fastDescentEnabled; }
    public double getFastDescentAccel() { return fastDescentAccel; }
    public double getFastDescentMaxSpeed() { return fastDescentMaxSpeed; }

    public boolean isAtmosphereEnabled() { return atmosphereEnabled; }
    public long getPlayerDreamTime() { return playerDreamTime; }
    public boolean isHelmetOverlayEnabled() { return helmetOverlayEnabled; }
    public void setHelmetOverlayEnabled(boolean enabled) { this.helmetOverlayEnabled = enabled; }
    public String getHelmetOverlayKey() { return helmetOverlayKey; }
    public boolean isVfxMistAndFogEnabled() { return vfxMistAndFogEnabled; }
    public boolean isVfxGodRaysEnabled() { return vfxGodRaysEnabled; }
    public boolean isCustomSoundsEnabled() { return customSoundsEnabled; }
    public boolean isFallbackChimesEnabled() { return fallbackChimesEnabled; }

    public int getCrystalRegenSeconds() { return crystalRegenSeconds; }
    public int getAnomalyIntervalSeconds() { return anomalyIntervalSeconds; }
    public int getAnomalyMaxActive() { return anomalyMaxActive; }
    public int getAnomalyLifetimeSeconds() { return anomalyLifetimeSeconds; }
    public int getAnomalyMinY() { return anomalyMinY; }
    public int getAnomalyMaxY() { return anomalyMaxY; }

    public @Nullable Location getSpawnLocation() {
        return spawnLocation != null ? spawnLocation.clone() : resolveDefaultAbyssalSpawn();
    }

    public void setSpawnLocation(Location loc) {
        this.spawnLocation = loc != null ? loc.clone() : null;
        save();
    }

    public @Nullable Location getExitLocation() {
        return exitLocation != null ? exitLocation.clone() : resolveDefaultLowerCityExit();
    }

    public void setExitLocation(Location loc) {
        this.exitLocation = loc != null ? loc.clone() : null;
        save();
    }

    public void load() {
        if (!configFile.exists()) {
            populateDefaultLists();
            save();
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);

        this.abyssalWorldName = cfg.getString("dimension.world", "islands");
        this.abyssalRegionId = cfg.getString("dimension.region", "abyssal");
        this.machineRegionId = cfg.getString("dimension.machine-region", "abyssal_machine");
        this.lowerCityWorldName = cfg.getString("dimension.lowercity-world", "lowercity");

        configuredHoleRegions.clear();
        List<String> holeList = cfg.getStringList("dimension.entry-hole-regions");
        if (holeList.isEmpty()) {
            configuredHoleRegions.addAll(List.of("hole1", "hole2"));
        } else {
            for (String h : holeList) {
                if (h != null && !h.isBlank()) configuredHoleRegions.add(h.trim().toLowerCase(Locale.ROOT));
            }
        }

        this.spawnLocation = readLocation(cfg.getConfigurationSection("locations.spawn"));
        this.exitLocation = readLocation(cfg.getConfigurationSection("locations.exit"));

        this.requireFullAbyssalArmor = cfg.getBoolean("restrictions.require-full-abyssal-armor", true);
        this.soulbindArmorInAbyssal = cfg.getBoolean("restrictions.soulbind-armor-in-abyssal", true);
        this.blockFly = cfg.getBoolean("restrictions.block-fly", true);
        this.blockVaults = cfg.getBoolean("restrictions.block-vaults", true);
        this.blockTeleports = cfg.getBoolean("restrictions.block-teleports", true);
        this.blockAdapt = cfg.getBoolean("restrictions.block-adapt", true);
        this.blockVoidWarper = cfg.getBoolean("restrictions.block-void-warper", true);

        blockedCommands.clear();
        List<String> loadedBlocked = cfg.getStringList("restrictions.blocked-commands");
        if (loadedBlocked.isEmpty()) {
            populateDefaultBlockedCommands();
        } else {
            for (String cmd : loadedBlocked) {
                if (cmd != null && !cmd.isBlank()) blockedCommands.add(cmd.trim().toLowerCase(Locale.ROOT));
            }
        }

        transferableItemIds.clear();
        List<String> loadedTransfer = cfg.getStringList("restrictions.transferable-item-ids");
        if (loadedTransfer.isEmpty()) {
            populateDefaultTransferableIds();
        } else {
            for (String id : loadedTransfer) {
                if (id != null && !id.isBlank()) transferableItemIds.add(id.trim().toLowerCase(Locale.ROOT));
            }
        }

        this.gravityEnabled = cfg.getBoolean("gravity.enabled", true);
        this.gravityScalar = cfg.getDouble("gravity.gravity-scalar", -0.65);
        this.jumpScalar = cfg.getDouble("gravity.jump-scalar", 0.38);
        this.safeFallBonus = cfg.getDouble("gravity.safe-fall-bonus", 11.0);
        this.fastDescentEnabled = cfg.getBoolean("gravity.fast-descent-enabled", true);
        this.fastDescentAccel = cfg.getDouble("gravity.fast-descent-accel", -0.085);
        this.fastDescentMaxSpeed = cfg.getDouble("gravity.fast-descent-max-speed", -0.65);

        this.atmosphereEnabled = cfg.getBoolean("atmosphere.enabled", true);
        this.playerDreamTime = cfg.getLong("atmosphere.player-time", 14400L);
        this.helmetOverlayEnabled = cfg.getBoolean("atmosphere.helmet-overlay-enabled", false);
        String loadedOverlay = cfg.getString("atmosphere.helmet-overlay-key", "dragoncote:misc/abyssal_dream_vignette");
        if (loadedOverlay != null && loadedOverlay.startsWith("futuristic:")) {
            loadedOverlay = "dragoncote:misc/abyssal_dream_vignette";
        }
        this.helmetOverlayKey = loadedOverlay;
        this.vfxMistAndFogEnabled = cfg.getBoolean("atmosphere.vfx-mist-and-fog-enabled", false);
        this.vfxGodRaysEnabled = cfg.getBoolean("atmosphere.vfx-godrays-enabled", false);
        this.customSoundsEnabled = cfg.getBoolean("atmosphere.custom-sounds-enabled", true);
        this.fallbackChimesEnabled = cfg.getBoolean("atmosphere.fallback-chimes-enabled", true);

        this.crystalRegenSeconds = Math.max(5, cfg.getInt("crystals.regen-seconds", 60));
        this.anomalyIntervalSeconds = Math.max(30, cfg.getInt("crystals.anomaly-spawn-interval-seconds", 900));
        this.anomalyMaxActive = Math.max(1, cfg.getInt("crystals.anomaly-max-active", 3));
        this.anomalyLifetimeSeconds = Math.max(30, cfg.getInt("crystals.anomaly-lifetime-seconds", 300));
        this.anomalyMinY = cfg.getInt("crystals.anomaly-y-min", 34);
        this.anomalyMaxY = cfg.getInt("crystals.anomaly-y-max", 50);

        save();
    }

    public void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("dimension.world", abyssalWorldName);
        cfg.set("dimension.region", abyssalRegionId);
        cfg.set("dimension.machine-region", machineRegionId);
        cfg.set("dimension.lowercity-world", lowerCityWorldName);
        cfg.set("dimension.entry-hole-regions", new ArrayList<>(configuredHoleRegions));

        if (spawnLocation != null) writeLocation(cfg.createSection("locations.spawn"), spawnLocation);
        if (exitLocation != null) writeLocation(cfg.createSection("locations.exit"), exitLocation);

        cfg.set("restrictions.require-full-abyssal-armor", requireFullAbyssalArmor);
        cfg.set("restrictions.soulbind-armor-in-abyssal", soulbindArmorInAbyssal);
        cfg.set("restrictions.block-fly", blockFly);
        cfg.set("restrictions.block-vaults", blockVaults);
        cfg.set("restrictions.block-teleports", blockTeleports);
        cfg.set("restrictions.block-adapt", blockAdapt);
        cfg.set("restrictions.block-void-warper", blockVoidWarper);
        cfg.set("restrictions.blocked-commands", new ArrayList<>(blockedCommands));
        cfg.set("restrictions.transferable-item-ids", new ArrayList<>(transferableItemIds));

        cfg.set("gravity.enabled", gravityEnabled);
        cfg.set("gravity.gravity-scalar", gravityScalar);
        cfg.set("gravity.jump-scalar", jumpScalar);
        cfg.set("gravity.safe-fall-bonus", safeFallBonus);
        cfg.set("gravity.fast-descent-enabled", fastDescentEnabled);
        cfg.set("gravity.fast-descent-accel", fastDescentAccel);
        cfg.set("gravity.fast-descent-max-speed", fastDescentMaxSpeed);

        cfg.set("atmosphere.enabled", atmosphereEnabled);
        cfg.set("atmosphere.player-time", playerDreamTime);
        cfg.set("atmosphere.helmet-overlay-enabled", helmetOverlayEnabled);
        cfg.set("atmosphere.helmet-overlay-key", helmetOverlayKey);
        cfg.set("atmosphere.vfx-mist-and-fog-enabled", vfxMistAndFogEnabled);
        cfg.set("atmosphere.vfx-godrays-enabled", vfxGodRaysEnabled);
        cfg.set("atmosphere.custom-sounds-enabled", customSoundsEnabled);
        cfg.set("atmosphere.fallback-chimes-enabled", fallbackChimesEnabled);

        cfg.set("crystals.regen-seconds", crystalRegenSeconds);
        cfg.set("crystals.anomaly-spawn-interval-seconds", anomalyIntervalSeconds);
        cfg.set("crystals.anomaly-max-active", anomalyMaxActive);
        cfg.set("crystals.anomaly-lifetime-seconds", anomalyLifetimeSeconds);
        cfg.set("crystals.anomaly-y-min", anomalyMinY);
        cfg.set("crystals.anomaly-y-max", anomalyMaxY);

        try {
            cfg.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[Abyssal] Failed saving abyssal/config.yml: " + e.getMessage());
        }
    }

    private void populateDefaultLists() {
        populateDefaultBlockedCommands();
        populateDefaultTransferableIds();
    }

    private void populateDefaultBlockedCommands() {
        blockedCommands.clear();
        blockedCommands.addAll(List.of(
                "fly", "pv", "playervaults", "vault", "vaults", "backpack", "backpacks",
                "ec", "enderchest", "echest",
                "tp", "teleport", "tpa", "tpahere", "tpaccept", "tpyes", "tpall", "tphere", "tppos",
                "home", "homes", "sethome", "delhome", "warp", "warps", "setwarp", "pwarp", "pw", "pwset",
                "spawn", "hub", "lobby", "back", "rtp", "wild", "lc", "lowercity",
                "ah", "auc", "auction", "auctionhouse", "trade", "trademe",
                "cinetp", "wardrobe", "adapt", "skills"
        ));
    }

    private void populateDefaultTransferableIds() {
        transferableItemIds.clear();
        transferableItemIds.addAll(List.of(
                "abyssal_alloy",
                "core_tesseract",
                "mnemic_core"
        ));
    }

    public Set<String> getAllEntryHoleRegions() {
        Set<String> merged = new LinkedHashSet<>(configuredHoleRegions);
        RandomScriptsManager rsm = plugin.getRandomScriptsManager();
        if (rsm != null && rsm.getSlumsWorldService() != null) {
            SlumsWorldService sw = rsm.getSlumsWorldService();
            merged.addAll(sw.getAbyssalRegions());
        }
        return merged;
    }

    public boolean isInAbyssalDimension(@Nullable Player player) {
        return player != null && isInAbyssalDimension(player.getLocation());
    }

    public boolean isInAbyssalDimension(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equalsIgnoreCase(abyssalWorldName)) return false;
        return containsRegion(loc, abyssalRegionId);
    }

    public boolean isInAbyssalMachine(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equalsIgnoreCase(abyssalWorldName)) return false;
        return containsRegion(loc, machineRegionId);
    }

    public boolean isInLowerCity(@Nullable Location loc) {
        return loc != null && loc.getWorld() != null && loc.getWorld().getName().equalsIgnoreCase(lowerCityWorldName);
    }

    public boolean isInEntryHole(@Nullable Location loc) {
        if (!isInLowerCity(loc)) return false;
        return containsAnyRegion(loc, getAllEntryHoleRegions());
    }

    public static @Nullable World findWorld(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        World exact = Bukkit.getWorld(name);
        if (exact != null) return exact;
        for (World w : Bukkit.getWorlds()) {
            if (w.getName().equalsIgnoreCase(name.trim())) return w;
        }
        return null;
    }

    public @Nullable ProtectedRegion resolveRegion(String worldName, String regionId) {
        if (worldName == null || regionId == null) return null;
        World world = findWorld(worldName);
        if (world == null) return null;
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager rm = container.get(BukkitAdapter.adapt(world));
            return rm != null ? rm.getRegion(regionId) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private boolean containsRegion(Location loc, String regionId) {
        if (loc == null || loc.getWorld() == null || regionId == null || regionId.isBlank()) return false;
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager rm = container.get(BukkitAdapter.adapt(loc.getWorld()));
            if (rm == null) return false;
            ProtectedRegion reg = rm.getRegion(regionId);
            return reg != null && reg.contains(BlockVector3.at(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean containsAnyRegion(Location loc, Collection<String> regionIds) {
        if (loc == null || loc.getWorld() == null || regionIds == null || regionIds.isEmpty()) return false;
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionManager rm = container.get(BukkitAdapter.adapt(loc.getWorld()));
            if (rm == null) return false;
            BlockVector3 vec = BlockVector3.at(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
            for (String regId : regionIds) {
                ProtectedRegion reg = rm.getRegion(regId);
                if (reg != null && reg.contains(vec)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public boolean isBlockedCommand(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) return false;
        String trimmed = rawMessage.trim();
        if (trimmed.startsWith("/")) trimmed = trimmed.substring(1).trim();
        if (trimmed.isEmpty()) return false;
        String[] parts = trimmed.split("\\s+");
        String first = stripNamespace(parts[0].toLowerCase(Locale.ROOT));
        if (first.equals("abyssal")) return false;
        if (blockedCommands.contains(first)) return true;
        if ((first.equals("cmi") || first.equals("essentials") || first.equals("ess") || first.equals("mv") || first.equals("mw"))
                && parts.length >= 2) {
            String second = stripNamespace(parts[1].toLowerCase(Locale.ROOT));
            return blockedCommands.contains(second);
        }
        return false;
    }

    public boolean isTransferableItem(@Nullable ItemStack item, @Nullable ItemRegistry registry) {
        if (item == null || item.getType().isAir()) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.getPersistentDataContainer().has(TRANSFERABLE_KEY, PersistentDataType.BYTE)) {
            return true;
        }
        if (registry != null) {
            String dceId = registry.getItemId(item);
            if (dceId != null && transferableItemIds.contains(dceId.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    public static String stripNamespace(String token) {
        if (token == null) return "";
        int idx = token.indexOf(':');
        return idx >= 0 ? token.substring(idx + 1) : token;
    }

    private @Nullable Location resolveDefaultAbyssalSpawn() {
        World w = findWorld(abyssalWorldName);
        if (w == null) return null;
        return new Location(w, 2.5, 74.0, 2.5, 0.0f, 0.0f);
    }

    private @Nullable Location resolveDefaultLowerCityExit() {
        World w = findWorld(lowerCityWorldName);
        if (w == null) return null;
        return w.getSpawnLocation();
    }

    public static @Nullable Location readLocation(@Nullable ConfigurationSection sec) {
        if (sec == null) return null;
        String worldName = sec.getString("world");
        if (worldName == null || worldName.isBlank()) return null;
        World world = findWorld(worldName);
        if (world == null) return null;
        return new Location(
                world,
                sec.getDouble("x"),
                sec.getDouble("y"),
                sec.getDouble("z"),
                (float) sec.getDouble("yaw", 0.0),
                (float) sec.getDouble("pitch", 0.0)
        );
    }

    public static void writeLocation(ConfigurationSection sec, Location loc) {
        if (sec == null || loc == null || loc.getWorld() == null) return;
        sec.set("world", loc.getWorld().getName());
        sec.set("x", loc.getX());
        sec.set("y", loc.getY());
        sec.set("z", loc.getZ());
        sec.set("yaw", loc.getYaw());
        sec.set("pitch", loc.getPitch());
    }
}
