package dc.dcessentials.modules.abyssal;

import com.ticxo.modelengine.api.events.BaseEntityInteractEvent;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.DropOwnershipService;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.IngredientPurity;
import dc.dcessentials.modules.items.model.ItemRegistry;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Abyssal Ground-Floor Treasure Hunting Engine ({@code metal_detector}).
 * <p>
 * Buries hidden caches across walkable cavern floors in {@code islands / abyssal}.
 * Holding {@code Abyssal Relic Detector} guides players via directional signal chimes &amp; ActionBar radar,
 * reveals buried {@code hidden_treasure_marker} caches within 16m, and yields Abyssal shards plus rare
 * Refiner exports ({@code abyssal_alloy}, {@code core_tesseract}, {@code mnemic_core}) on excavation.
 */
public class AbyssalTreasureService implements Listener {

    public static final String DETECTOR_ITEM_ID = "metal_detector";
    public static final int DETECTOR_CMD = 13370007;
    public static final String TAG_TREASURE_MARKER = "dce_abyssal_treasure_marker";

    private static final class ActiveCache {
        final String id;
        final Location groundLoc;
        boolean revealed = false;
        @Nullable UUID markerEntityUuid;
        final long createdAtMs;

        ActiveCache(String id, Location groundLoc, long createdAtMs) {
            this.id = id;
            this.groundLoc = groundLoc;
            this.createdAtMs = createdAtMs;
        }
    }

    private final DCCosmetics plugin;
    private final AbyssalConfig config;
    private final AbyssalCrystalService crystalService;
    private final AbyssalAudioEngine audioEngine;
    private final File treasureConfigFile;
    private final File crystalsFile;

    private boolean enabled = true;
    private int maxActiveCaches = 14;
    private int spawnIntervalSeconds = 18;
    private double markerRevealRadius = 16.0;
    private double radarMaxRadius = 36.0;
    private double digRadius = 4.5;
    private double rareExportChance = 0.055; // ~5.5% rare roll for Refiner exports

    private final Map<String, ActiveCache> activeCaches = new LinkedHashMap<>();
    private final Map<UUID, ActiveCache> markerToCache = new ConcurrentHashMap<>();
    private final List<Location> floorSeedAnchors = new ArrayList<>();
    private final Map<UUID, Long> nextBeepAtMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastDigMs = new ConcurrentHashMap<>();

    private BukkitTask radarTask;
    private BukkitTask spawnTask;
    private Listener modelInteractBridge;

    public AbyssalTreasureService(DCCosmetics plugin, AbyssalConfig config,
                                  AbyssalCrystalService crystalService, AbyssalAudioEngine audioEngine) {
        this.plugin = plugin;
        this.config = config;
        this.crystalService = crystalService;
        this.audioEngine = audioEngine;
        this.treasureConfigFile = new File(config.getBaseDir(), "treasures.yml");
        this.crystalsFile = new File(config.getBaseDir(), "crystals.yml");
    }

    public void start() {
        load();
        cleanupStrayMarkers();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        if (Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) {
            try {
                this.modelInteractBridge = new ModelInteractBridge(this);
                Bukkit.getPluginManager().registerEvents(this.modelInteractBridge, plugin);
            } catch (Throwable ignored) {}
        }
        if (radarTask != null) radarTask.cancel();
        radarTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickRadar, 20L, 5L);

        if (spawnTask != null) spawnTask.cancel();
        spawnTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSpawner, 60L, spawnIntervalSeconds * 20L);
    }

    public void load() {
        if (!treasureConfigFile.exists()) {
            saveDefaultConfig();
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(treasureConfigFile);
        this.enabled = cfg.getBoolean("enabled", true);
        this.maxActiveCaches = Math.max(4, Math.min(36, cfg.getInt("max_active", 14)));
        this.spawnIntervalSeconds = Math.max(5, Math.min(120, cfg.getInt("spawn_interval_seconds", 18)));
        this.markerRevealRadius = Math.max(6.0, Math.min(28.0, cfg.getDouble("marker_reveal_radius", 16.0)));
        this.radarMaxRadius = Math.max(markerRevealRadius + 4.0, Math.min(64.0, cfg.getDouble("radar_max_radius", 36.0)));
        this.digRadius = Math.max(2.5, Math.min(7.0, cfg.getDouble("dig_radius", 4.5)));
        this.rareExportChance = Math.max(0.005, Math.min(0.35, cfg.getDouble("rare_export_chance", 0.055)));

        loadFloorAnchors();
    }

    private void saveDefaultConfig() {
        File parent = treasureConfigFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("enabled", enabled);
        cfg.set("max_active", maxActiveCaches);
        cfg.set("spawn_interval_seconds", spawnIntervalSeconds);
        cfg.set("marker_reveal_radius", markerRevealRadius);
        cfg.set("radar_max_radius", radarMaxRadius);
        cfg.set("dig_radius", digRadius);
        cfg.set("rare_export_chance", rareExportChance);
        try {
            cfg.save(treasureConfigFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[Abyssal][Treasure] Failed saving treasures.yml: " + e.getMessage());
        }
    }

    private void loadFloorAnchors() {
        floorSeedAnchors.clear();
        if (!crystalsFile.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(crystalsFile);
        ConfigurationSection nodesSec = cfg.getConfigurationSection("nodes");
        if (nodesSec == null) return;
        for (String key : nodesSec.getKeys(false)) {
            ConfigurationSection s = nodesSec.getConfigurationSection(key);
            if (s == null) continue;
            if (!"FLOOR".equalsIgnoreCase(s.getString("mount", ""))) continue;
            String worldName = s.getString("world", config.getAbyssalWorldName());
            World world = AbyssalConfig.findWorld(worldName);
            if (world == null) continue;
            double x = s.getDouble("x") + 0.5;
            double y = s.getDouble("y");
            double z = s.getDouble("z") + 0.5;
            floorSeedAnchors.add(new Location(world, x, y, z));
        }
    }

    public void stop() {
        if (radarTask != null) {
            radarTask.cancel();
            radarTask = null;
        }
        if (spawnTask != null) {
            spawnTask.cancel();
            spawnTask = null;
        }
        if (modelInteractBridge != null) {
            HandlerList.unregisterAll(modelInteractBridge);
            modelInteractBridge = null;
        }
        HandlerList.unregisterAll(this);
        clearAllCaches();
        cleanupStrayMarkers();
        nextBeepAtMs.clear();
        lastDigMs.clear();
    }

    public int clearAllCaches() {
        int count = activeCaches.size();
        for (ActiveCache c : activeCaches.values()) {
            removeMarkerEntity(c);
        }
        activeCaches.clear();
        markerToCache.clear();
        return count;
    }

    public int getActiveCount() {
        return activeCaches.size();
    }

    public int getFloorAnchorCount() {
        return floorSeedAnchors.size();
    }

    public int spawnCachesNow(int requestedCount) {
        int spawned = 0;
        for (int i = 0; i < requestedCount && activeCaches.size() < maxActiveCaches; i++) {
            if (trySpawnCache()) spawned++;
        }
        return spawned;
    }

    public boolean spawnCacheAt(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        Location ground = snapToAbyssalFloor(loc);
        if (ground == null) return false;
        String id = "cache_" + UUID.randomUUID().toString().substring(0, 8);
        ActiveCache cache = new ActiveCache(id, ground, System.currentTimeMillis());
        activeCaches.put(id, cache);
        return true;
    }

    private void cleanupStrayMarkers() {
        World w = AbyssalConfig.findWorld(config.getAbyssalWorldName());
        if (w == null) return;
        for (Entity e : w.getEntities()) {
            if (e.getScoreboardTags().contains(TAG_TREASURE_MARKER)) {
                e.remove();
            }
        }
    }

    private void tickSpawner() {
        if (!enabled) return;
        World w = AbyssalConfig.findWorld(config.getAbyssalWorldName());
        if (w == null) return;

        boolean anyoneInAbyssal = false;
        for (Player p : w.getPlayers()) {
            if (config.isInAbyssalDimension(p)) {
                anyoneInAbyssal = true;
                break;
            }
        }
        if (!anyoneInAbyssal) return;

        // Prune caches older than 12 minutes so spots keep rotating cleanly
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, ActiveCache>> it = activeCaches.entrySet().iterator();
        while (it.hasNext()) {
            ActiveCache c = it.next().getValue();
            if (now - c.createdAtMs > 720_000L) {
                removeMarkerEntity(c);
                it.remove();
            }
        }

        if (activeCaches.size() < maxActiveCaches) {
            trySpawnCache();
            if (activeCaches.size() < Math.min(6, maxActiveCaches)) {
                trySpawnCache();
            }
        }
    }

    private boolean trySpawnCache() {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        if (!floorSeedAnchors.isEmpty()) {
            for (int attempt = 0; attempt < 16; attempt++) {
                Location anchor = floorSeedAnchors.get(rng.nextInt(floorSeedAnchors.size()));
                if (anchor.getWorld() == null) continue;
                int chunkX = anchor.getBlockX() >> 4;
                int chunkZ = anchor.getBlockZ() >> 4;
                if (!anchor.getWorld().isChunkLoaded(chunkX, chunkZ)) continue;

                double angle = rng.nextDouble(0.0, Math.PI * 2.0);
                double dist = rng.nextDouble(4.0, 14.0);
                Location probe = anchor.clone().add(Math.cos(angle) * dist, 3.0, Math.sin(angle) * dist);
                Location snapped = snapToAbyssalFloor(probe);
                if (snapped == null || isTooCloseToExisting(snapped, 8.5)) continue;

                String id = "cache_" + UUID.randomUUID().toString().substring(0, 8);
                activeCaches.put(id, new ActiveCache(id, snapped, System.currentTimeMillis()));
                return true;
            }
        }

        World w = AbyssalConfig.findWorld(config.getAbyssalWorldName());
        if (w == null) return false;
        List<Player> abyssalPlayers = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            if (config.isInAbyssalDimension(p)) abyssalPlayers.add(p);
        }
        if (abyssalPlayers.isEmpty()) return false;

        Player pick = abyssalPlayers.get(rng.nextInt(abyssalPlayers.size()));
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = rng.nextDouble(0.0, Math.PI * 2.0);
            double dist = rng.nextDouble(12.0, 32.0);
            Location probe = pick.getLocation().add(Math.cos(angle) * dist, 4.0, Math.sin(angle) * dist);
            Location snapped = snapToAbyssalFloor(probe);
            if (snapped == null || isTooCloseToExisting(snapped, 8.5)) continue;

            String id = "cache_" + UUID.randomUUID().toString().substring(0, 8);
            activeCaches.put(id, new ActiveCache(id, snapped, System.currentTimeMillis()));
            return true;
        }
        return false;
    }

    private @Nullable Location snapToAbyssalFloor(Location probe) {
        World w = probe.getWorld();
        if (w == null) return null;
        int bx = probe.getBlockX();
        int bz = probe.getBlockZ();
        int startY = Math.min(92, Math.max(50, probe.getBlockY()));
        for (int dy = 0; dy <= 10; dy++) {
            int y = startY - dy;
            if (y < 46) break;
            Block ground = w.getBlockAt(bx, y, bz);
            Block above1 = w.getBlockAt(bx, y + 1, bz);
            Block above2 = w.getBlockAt(bx, y + 2, bz);
            if (!ground.getType().isSolid() || ground.getType() == Material.BARRIER) continue;
            if (!above1.isPassable() || above1.isLiquid()) continue;
            if (!above2.isPassable() || above2.isLiquid()) continue;

            Location surface = new Location(w, bx + 0.5, y + 1.0, bz + 0.5);
            if (!config.isInAbyssalDimension(surface) || config.isInAbyssalMachine(surface)) continue;
            return surface;
        }
        return null;
    }

    private boolean isTooCloseToExisting(Location loc, double minDist) {
        double rSq = minDist * minDist;
        for (ActiveCache c : activeCaches.values()) {
            if (c.groundLoc.getWorld().equals(loc.getWorld())
                    && c.groundLoc.distanceSquared(loc) < rSq) {
                return true;
            }
        }
        return false;
    }

    private void tickRadar() {
        if (!enabled || activeCaches.isEmpty()) return;
        long now = System.currentTimeMillis();
        double maxSq = radarMaxRadius * radarMaxRadius;
        double revealSq = markerRevealRadius * markerRevealRadius;

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getGameMode() == GameMode.SPECTATOR) continue;
            if (!config.isInAbyssalDimension(player)) continue;
            if (!isHoldingDetector(player)) continue;

            Location pLoc = player.getLocation();
            ActiveCache nearest = null;
            double bestDistSq = maxSq;
            for (ActiveCache c : activeCaches.values()) {
                if (!c.groundLoc.getWorld().equals(pLoc.getWorld())) continue;
                double dSq = c.groundLoc.distanceSquared(pLoc);
                if (dSq <= bestDistSq) {
                    bestDistSq = dSq;
                    nearest = c;
                }
            }

            if (nearest == null) {
                player.sendActionBar(ColorUtil.toComponent("&#94A3B8◈ Relic Sweep &8• &7No buried signal nearby"));
                continue;
            }

            double dist = Math.sqrt(bestDistSq);
            if (bestDistSq <= revealSq) {
                ensureMarkerSpawned(nearest);
                Location glint = nearest.groundLoc.clone().add(0, 0.35, 0);
                player.spawnParticle(Particle.END_ROD, glint, 2, 0.18, 0.15, 0.18, 0.01);
            }

            String arrow = directionArrow(player, nearest.groundLoc);
            String formattedDist = String.format(Locale.US, "%.1fm", dist);
            String bar;
            if (dist <= digRadius) {
                bar = "&#55FF55✦ CACHE LOCKED " + arrow + " &f" + formattedDist + " &8• &#FACC15Right-Click ground to excavate!";
            } else if (dist <= 12.0) {
                bar = "&#FACC15◈ Strong Signal " + arrow + " &f" + formattedDist + " &8• &#BAE6FDMarkers revealed";
            } else if (dist <= 22.0) {
                bar = "&#38BDF8◈ Warm Signal " + arrow + " &f" + formattedDist;
            } else {
                bar = "&#94A3B8◈ Faint Signal " + arrow + " &7" + formattedDist;
            }
            player.sendActionBar(ColorUtil.toComponent(bar));

            long intervalMs = dist <= digRadius ? 320L : (dist <= 12.0 ? 550L : (dist <= 22.0 ? 950L : 1450L));
            long nextBeep = nextBeepAtMs.getOrDefault(player.getUniqueId(), 0L);
            if (now >= nextBeep) {
                nextBeepAtMs.put(player.getUniqueId(), now + intervalMs);
                float pitch = (float) Math.max(0.65, Math.min(1.95, 1.95 - (dist / radarMaxRadius) * 1.25));
                player.playSound(pLoc, Sound.BLOCK_NOTE_BLOCK_BIT, SoundCategory.PLAYERS, 0.55f, pitch);
            }
        }
    }

    private void ensureMarkerSpawned(ActiveCache cache) {
        if (cache.markerEntityUuid != null) {
            Entity existing = Bukkit.getEntity(cache.markerEntityUuid);
            if (existing != null && existing.isValid()) {
                cache.revealed = true;
                return;
            }
            markerToCache.remove(cache.markerEntityUuid);
            cache.markerEntityUuid = null;
        }
        Location spawnLoc = cache.groundLoc.clone();
        Entity entity = null;
        if (Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) {
            entity = MythicBridge.spawn("hidden_treasure_marker", spawnLoc);
        }
        if (entity != null) {
            entity.addScoreboardTag(TAG_TREASURE_MARKER);
            cache.markerEntityUuid = entity.getUniqueId();
            cache.revealed = true;
            markerToCache.put(entity.getUniqueId(), cache);
            spawnLoc.getWorld().playSound(spawnLoc, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.BLOCKS, 0.85f, 1.35f);
        }
    }

    private void removeMarkerEntity(ActiveCache cache) {
        if (cache.markerEntityUuid == null) return;
        markerToCache.remove(cache.markerEntityUuid);
        Entity existing = Bukkit.getEntity(cache.markerEntityUuid);
        if (existing != null && existing.isValid()) {
            existing.remove();
        }
        cache.markerEntityUuid = null;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        nextBeepAtMs.remove(uid);
        lastDigMs.remove(uid);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        if (!enabled || !config.isInAbyssalDimension(player)) return;
        if (!isDigTool(player.getInventory().getItemInMainHand()) && !isHoldingDetector(player)) return;

        Location targetLoc = event.getClickedBlock() != null
                ? event.getClickedBlock().getLocation().add(0.5, 1.0, 0.5)
                : player.getLocation();

        ActiveCache found = findExcavatableCacheNear(targetLoc, player.getLocation());
        if (found == null) return;
        if (action == Action.RIGHT_CLICK_BLOCK || action == Action.RIGHT_CLICK_AIR) {
            event.setCancelled(true);
        }
        excavateCache(player, found);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        ActiveCache cache = markerToCache.get(event.getRightClicked().getUniqueId());
        if (cache == null) return;
        Player player = event.getPlayer();
        if (!isDigTool(player.getInventory().getItemInMainHand()) && !isHoldingDetector(player)) {
            DCMessage.sendInfo(player, "Equip an &#FFFFFFAbyssal Relic Detector &#BAE6FDor shovel to excavate this cache.");
            return;
        }
        event.setCancelled(true);
        excavateCache(player, cache);
    }

    void handleModelMarkerInteract(Player player, UUID baseUuid) {
        ActiveCache cache = markerToCache.get(baseUuid);
        if (cache == null) return;
        if (!isDigTool(player.getInventory().getItemInMainHand()) && !isHoldingDetector(player)) {
            DCMessage.sendInfo(player, "Equip an &#FFFFFFAbyssal Relic Detector &#BAE6FDor shovel to excavate this cache.");
            return;
        }
        excavateCache(player, cache);
    }

    private @Nullable ActiveCache findExcavatableCacheNear(Location clickLoc, Location playerLoc) {
        double clickSq = digRadius * digRadius;
        ActiveCache best = null;
        double bestSq = Double.MAX_VALUE;
        for (ActiveCache c : activeCaches.values()) {
            if (!c.groundLoc.getWorld().equals(playerLoc.getWorld())) continue;
            if (!c.revealed && c.groundLoc.distanceSquared(playerLoc) > 9.0) continue;
            double dClick = c.groundLoc.distanceSquared(clickLoc);
            double dPlayer = c.groundLoc.distanceSquared(playerLoc);
            if (dClick <= clickSq && dPlayer <= (digRadius + 1.5) * (digRadius + 1.5) && dClick < bestSq) {
                bestSq = dClick;
                best = c;
            }
        }
        return best;
    }

    private void excavateCache(Player player, ActiveCache cache) {
        long now = System.currentTimeMillis();
        long prev = lastDigMs.getOrDefault(player.getUniqueId(), 0L);
        if (now - prev < 450L) return;
        lastDigMs.put(player.getUniqueId(), now);

        if (!activeCaches.remove(cache.id, cache)) return;
        removeMarkerEntity(cache);

        Location chestLoc = cache.groundLoc.clone();
        if (Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) {
            MythicBridge.spawn("hidden_treasure_chest", chestLoc);
        }

        World w = chestLoc.getWorld();
        if (w != null) {
            w.playSound(chestLoc, Sound.BLOCK_SAND_BREAK, SoundCategory.BLOCKS, 1.0f, 0.85f);
            w.playSound(chestLoc, Sound.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.85f, 1.15f);
            w.spawnParticle(Particle.HAPPY_VILLAGER, chestLoc.clone().add(0, 0.55, 0), 14, 0.45, 0.3, 0.45, 0.05);
            w.spawnParticle(Particle.END_ROD, chestLoc.clone().add(0, 0.45, 0), 18, 0.35, 0.25, 0.35, 0.04);
        }

        grantCacheLoot(player, chestLoc);
    }

    private void grantCacheLoot(Player player, Location chestLoc) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        ItemModule mod = plugin.getItemModule();
        ItemRegistry registry = mod != null ? mod.getItemRegistry() : null;
        Location dropLoc = chestLoc.clone().add(0, 0.85, 0);

        List<String> summaryParts = new ArrayList<>();

        // Always yield 1-2 Abyssal crystal shard rolls
        int shardRolls = rng.nextDouble() < 0.45 ? 2 : 1;
        for (int i = 0; i < shardRolls; i++) {
            AbyssalCrystalService.CrystalType type = rollCrystalType(rng);
            IngredientPurity.Grade grade = rollShardGrade(rng);
            int qty = 1 + (rng.nextDouble() < 0.35 ? 1 : 0);
            ItemStack shard = buildCrystalShard(registry, type, grade, qty);
            if (shard != null) {
                DropOwnershipService.deliverOrDropExclusive(player, dropLoc, shard);
                summaryParts.add(grade.getColorHex() + qty + "x " + type.label + " Shard");
            }
        }

        // Rare Refiner Export roll: abyssal_alloy / core_tesseract / mnemic_core
        boolean rareHit = rng.nextDouble() < rareExportChance;
        if (rareHit && registry != null) {
            int subRoll = rng.nextInt(100);
            String exportId;
            String exportColor;
            String exportLabel;
            if (subRoll < 70) {
                exportId = "abyssal_alloy";
                exportColor = "&#0098FF";
                exportLabel = "Abyssal Alloy";
            } else if (subRoll < 94) {
                exportId = "core_tesseract";
                exportColor = "&#FFD700";
                exportLabel = "Core Tesseract";
            } else {
                exportId = "mnemic_core";
                exportColor = "&#FF5555";
                exportLabel = "Mnemic Core";
            }
            ItemStack exportStack = registry.createItemStack(exportId, 1);
            if (exportStack != null && !exportStack.getType().isAir()) {
                DropOwnershipService.deliverOrDropExclusive(player, dropLoc, exportStack);
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 0.85f, 1.25f);
                DCMessage.sendGeneral(player, "Rare Abyssal Cache! Unearthed " + exportColor + exportLabel
                        + " &#0CBF93(" + String.join("&#0CBF93, ", summaryParts) + "&#0CBF93).");
                return;
            }
        }

        DCMessage.sendInfo(player, "Excavated buried Abyssal cache: " + String.join("&#BAE6FD, ", summaryParts) + "&#BAE6FD.");
    }

    private static AbyssalCrystalService.CrystalType rollCrystalType(ThreadLocalRandom rng) {
        int roll = rng.nextInt(100);
        if (roll < 30) return AbyssalCrystalService.CrystalType.CARMINE;
        if (roll < 56) return AbyssalCrystalService.CrystalType.VIRIDIAN;
        if (roll < 74) return AbyssalCrystalService.CrystalType.MUSHROOM;
        if (roll < 87) return AbyssalCrystalService.CrystalType.ZIRCON;
        if (roll < 96) return AbyssalCrystalService.CrystalType.CERULITE;
        return AbyssalCrystalService.CrystalType.UMBRITE;
    }

    private static IngredientPurity.Grade rollShardGrade(ThreadLocalRandom rng) {
        int roll = rng.nextInt(100);
        if (roll < 42) return IngredientPurity.Grade.IMPURE;
        if (roll < 74) return IngredientPurity.Grade.STANDARD;
        if (roll < 92) return IngredientPurity.Grade.REFINED;
        if (roll < 98) return IngredientPurity.Grade.PURE;
        return IngredientPurity.Grade.PRISTINE;
    }

    private @Nullable ItemStack buildCrystalShard(@Nullable ItemRegistry reg, AbyssalCrystalService.CrystalType type,
                                                  IngredientPurity.Grade grade, int amount) {
        if (reg != null) {
            ItemStack registered = reg.createItemStack(type.shardItemId, amount, grade);
            if (registered != null && !registered.getType().isAir()) {
                return registered;
            }
        }
        ItemStack fallback = new ItemStack(Material.AMETHYST_SHARD, amount);
        ItemMeta meta = fallback.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(grade.getColorHex() + type.label + " Crystal Shard"));
            meta.getPersistentDataContainer().set(IngredientPurity.PURITY_PCT_KEY, PersistentDataType.INTEGER, grade.getPercent());
            meta.getPersistentDataContainer().set(IngredientPurity.PURITY_TIER_KEY, PersistentDataType.STRING, grade.name());
            fallback.setItemMeta(meta);
        }
        return fallback;
    }

    public static boolean isHoldingDetector(Player player) {
        return isMetalDetector(player.getInventory().getItemInMainHand())
                || isMetalDetector(player.getInventory().getItemInOffHand());
    }

    public static boolean isMetalDetector(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        String id = meta.getPersistentDataContainer().get(ItemRegistry.ITEM_ID_KEY, PersistentDataType.STRING);
        if (DETECTOR_ITEM_ID.equalsIgnoreCase(id)) return true;
        return item.getType() == Material.INK_SAC && meta.hasCustomModelData() && meta.getCustomModelData() == DETECTOR_CMD;
    }

    private static boolean isDigTool(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        if (isMetalDetector(item)) return true;
        return item.getType().name().endsWith("_SHOVEL");
    }

    private static String directionArrow(Player player, Location target) {
        Location eye = player.getLocation();
        Vector toTarget = new Vector(target.getX() - eye.getX(), 0, target.getZ() - eye.getZ());
        if (toTarget.lengthSquared() < 0.05) return "✦";
        Vector look = eye.getDirection().setY(0);
        if (look.lengthSquared() < 0.001) return "⬆";

        double targetAng = Math.atan2(-toTarget.getX(), toTarget.getZ());
        double lookAng = Math.atan2(-look.getX(), look.getZ());
        double rel = Math.toDegrees(targetAng - lookAng);
        while (rel <= -180.0) rel += 360.0;
        while (rel > 180.0) rel -= 360.0;

        if (rel >= -22.5 && rel < 22.5) return "⬆";
        if (rel >= 22.5 && rel < 67.5) return "↗";
        if (rel >= 67.5 && rel < 112.5) return "➡";
        if (rel >= 112.5 && rel < 157.5) return "↘";
        if (rel >= -67.5 && rel < -22.5) return "↖";
        if (rel >= -112.5 && rel < -67.5) return "⬅";
        if (rel >= -157.5 && rel < -112.5) return "↙";
        return "⬇";
    }

    private static final class MythicBridge {
        static @Nullable Entity spawn(String mobId, Location loc) {
            try {
                if (MythicBukkit.inst() == null || MythicBukkit.inst().getMobManager() == null) return null;
                ActiveMob am = MythicBukkit.inst().getMobManager().spawnMob(mobId, loc);
                return am != null && am.getEntity() != null ? am.getEntity().getBukkitEntity() : null;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    private static final class ModelInteractBridge implements Listener {
        private final AbyssalTreasureService service;

        ModelInteractBridge(AbyssalTreasureService service) {
            this.service = service;
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void onBaseInteract(BaseEntityInteractEvent event) {
            if (event.getSlot() != EquipmentSlot.HAND) return;
            Player player = event.getPlayer();
            if (player == null || event.getBaseEntity() == null) return;
            service.handleModelMarkerInteract(player, event.getBaseEntity().getUUID());
        }
    }
}
