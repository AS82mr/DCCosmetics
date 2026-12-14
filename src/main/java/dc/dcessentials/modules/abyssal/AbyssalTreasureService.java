package dc.dcessentials.modules.abyssal;

import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.animation.handler.AnimationHandler;
import com.ticxo.modelengine.api.events.BaseEntityInteractEvent;
import com.ticxo.modelengine.api.model.ActiveModel;
import com.ticxo.modelengine.api.model.ModeledEntity;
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
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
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
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Curated Abyssal Ground-Floor Treasure Hunting Engine ({@code metal_detector}).
 * <p>
 * Admins curate ground anchor points around the Abyssal garden/cavern floor using
 * {@code /abyssal treasures wand}. The service keeps up to {@code active_target} (default 20)
 * caches buried at random unused curated points; when excavated, replacements roll in immediately.
 * Players holding {@code Abyssal Relic Detector} receive directional signal radar, reveal buried
 * {@code hidden_treasure_marker} caches within 16m, and dig up shards plus rare Refiner exports.
 */
public class AbyssalTreasureService implements Listener {

    public static final String DETECTOR_ITEM_ID = "metal_detector";
    public static final int DETECTOR_CMD = 13370007;
    public static final String TAG_TREASURE_MARKER = "dce_abyssal_treasure_marker";

    public record TreasureSpot(String id, String worldName, double x, double y, double z) {
        public @Nullable Location toLocation() {
            World w = AbyssalConfig.findWorld(worldName);
            return w != null ? new Location(w, x, y, z) : null;
        }
    }

    private static final class ActiveCache {
        final String spotId;
        final Location groundLoc;
        boolean revealed = false;
        @Nullable UUID markerEntityUuid;
        final long createdAtMs;

        ActiveCache(String spotId, Location groundLoc, long createdAtMs) {
            this.spotId = spotId;
            this.groundLoc = groundLoc;
            this.createdAtMs = createdAtMs;
        }
    }

    private final DCCosmetics plugin;
    private final AbyssalConfig config;
    private final AbyssalCrystalService crystalService;
    private final AbyssalAudioEngine audioEngine;
    private final File treasureConfigFile;
    private final NamespacedKey wandKey;

    private boolean enabled = true;
    private int activeTarget = 20;
    private int spawnIntervalSeconds = 10;
    private double markerRevealRadius = 16.0;
    private double radarMaxRadius = 42.0;
    private double digRadius = 4.5;
    private double rareExportChance = 0.055;

    private final Map<String, TreasureSpot> savedSpots = new LinkedHashMap<>();
    private final Map<String, ActiveCache> activeCaches = new LinkedHashMap<>();
    private final Map<UUID, ActiveCache> markerToCache = new ConcurrentHashMap<>();
    private final Map<UUID, Long> nextBeepAtMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastDigMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastShovelHintMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastWandActionMs = new ConcurrentHashMap<>();
    private final Set<UUID> activeDisplayEntities = ConcurrentHashMap.newKeySet();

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
        this.wandKey = new NamespacedKey(plugin, "abyssal_treasure_wand");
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
        spawnTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSpawner, 40L, spawnIntervalSeconds * 20L);
    }

    public void load() {
        if (!treasureConfigFile.exists()) {
            save();
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(treasureConfigFile);
        this.enabled = cfg.getBoolean("enabled", true);
        this.activeTarget = Math.max(1, Math.min(80, cfg.getInt("active_target",
                cfg.getInt("max_active", 20))));
        this.spawnIntervalSeconds = Math.max(3, Math.min(120, cfg.getInt("spawn_interval_seconds", 10)));
        this.markerRevealRadius = Math.max(6.0, Math.min(28.0, cfg.getDouble("marker_reveal_radius", 16.0)));
        this.radarMaxRadius = Math.max(markerRevealRadius + 4.0, Math.min(64.0, cfg.getDouble("radar_max_radius", 42.0)));
        this.digRadius = Math.max(2.5, Math.min(7.0, cfg.getDouble("dig_radius", 4.5)));
        this.rareExportChance = Math.max(0.005, Math.min(0.35, cfg.getDouble("rare_export_chance", 0.055)));

        savedSpots.clear();
        ConfigurationSection spotsSec = cfg.getConfigurationSection("spots");
        if (spotsSec != null) {
            for (String id : spotsSec.getKeys(false)) {
                ConfigurationSection s = spotsSec.getConfigurationSection(id);
                if (s == null) continue;
                String worldName = s.getString("world", config.getAbyssalWorldName());
                savedSpots.put(id.toLowerCase(Locale.ROOT), new TreasureSpot(
                        id.toLowerCase(Locale.ROOT),
                        worldName,
                        s.getDouble("x"),
                        s.getDouble("y"),
                        s.getDouble("z")
                ));
            }
        }
    }

    public void save() {
        File parent = treasureConfigFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("enabled", enabled);
        cfg.set("active_target", activeTarget);
        cfg.set("spawn_interval_seconds", spawnIntervalSeconds);
        cfg.set("marker_reveal_radius", markerRevealRadius);
        cfg.set("radar_max_radius", radarMaxRadius);
        cfg.set("dig_radius", digRadius);
        cfg.set("rare_export_chance", rareExportChance);
        for (TreasureSpot sp : savedSpots.values()) {
            String p = "spots." + sp.id();
            cfg.set(p + ".world", sp.worldName());
            cfg.set(p + ".x", Math.round(sp.x() * 100.0) / 100.0);
            cfg.set(p + ".y", Math.round(sp.y() * 100.0) / 100.0);
            cfg.set(p + ".z", Math.round(sp.z() * 100.0) / 100.0);
        }
        try {
            cfg.save(treasureConfigFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[Abyssal][Treasure] Failed saving treasures.yml: " + e.getMessage());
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
        for (UUID displayId : activeDisplayEntities) {
            Entity disp = Bukkit.getEntity(displayId);
            if (disp != null && disp.isValid()) {
                disp.remove();
            }
        }
        activeDisplayEntities.clear();
        nextBeepAtMs.clear();
        lastDigMs.clear();
        lastShovelHintMs.clear();
        lastWandActionMs.clear();
    }

    public ItemStack createTreasureWand() {
        ItemStack wand = new ItemStack(Material.AMETHYST_SHARD, 1);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent("&#FACC15&lAbyssal Treasure Spot Wand"));
            meta.lore(List.of(
                    ColorUtil.toItemComponent("&8Curates manual ground treasure anchor points"),
                    Component.empty(),
                    ColorUtil.toItemComponent("&#55FF55Right-Click Block &7Save a treasure floor spot"),
                    ColorUtil.toItemComponent("&#EF4444Left-Click / Sneak+Click &7Remove nearest spot (&f<3.5m&7)")
            ));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
            wand.setItemMeta(meta);
        }
        return wand;
    }

    public boolean isTreasureWand(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return false;
        return stack.getItemMeta().getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }

    public TreasureSpot addSpot(Location loc) {
        int nextNum = savedSpots.size() + 1;
        String id = "spot_" + nextNum;
        while (savedSpots.containsKey(id)) {
            nextNum++;
            id = "spot_" + nextNum;
        }
        TreasureSpot spot = new TreasureSpot(id, loc.getWorld().getName(),
                loc.getBlockX() + 0.5, loc.getBlockY(), loc.getBlockZ() + 0.5);
        savedSpots.put(id, spot);
        save();
        replenishCachesToTarget();
        return spot;
    }

    public boolean removeSpot(String rawId) {
        if (rawId == null || rawId.isBlank()) return false;
        String id = rawId.trim().toLowerCase(Locale.ROOT);
        TreasureSpot removed = savedSpots.remove(id);
        if (removed == null) return false;
        ActiveCache active = activeCaches.remove(id);
        if (active != null) removeMarkerEntity(active);
        save();
        return true;
    }

    public @Nullable TreasureSpot removeNearestSpot(Location loc, double maxDist) {
        if (loc == null || loc.getWorld() == null) return null;
        TreasureSpot best = null;
        double bestSq = maxDist * maxDist;
        for (TreasureSpot sp : savedSpots.values()) {
            if (!sp.worldName().equalsIgnoreCase(loc.getWorld().getName())) continue;
            double dSq = Math.pow(sp.x() - loc.getX(), 2) + Math.pow(sp.y() - loc.getY(), 2) + Math.pow(sp.z() - loc.getZ(), 2);
            if (dSq <= bestSq) {
                bestSq = dSq;
                best = sp;
            }
        }
        if (best != null) {
            removeSpot(best.id());
        }
        return best;
    }

    public int clearAllSpots() {
        int count = savedSpots.size();
        clearAllCaches();
        savedSpots.clear();
        save();
        return count;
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

    public int getSavedSpotCount() {
        return savedSpots.size();
    }

    public int getActiveTarget() {
        return activeTarget;
    }

    public Map<String, TreasureSpot> getSavedSpots() {
        return Collections.unmodifiableMap(savedSpots);
    }

    public int replenishCachesToTarget() {
        if (!enabled || savedSpots.isEmpty()) return 0;
        int target = Math.min(activeTarget, savedSpots.size());
        if (activeCaches.size() >= target) return 0;

        List<TreasureSpot> available = new ArrayList<>();
        for (TreasureSpot sp : savedSpots.values()) {
            if (!activeCaches.containsKey(sp.id())) {
                available.add(sp);
            }
        }
        if (available.isEmpty()) return 0;
        Collections.shuffle(available, ThreadLocalRandom.current());

        int added = 0;
        long now = System.currentTimeMillis();
        for (TreasureSpot sp : available) {
            if (activeCaches.size() >= target) break;
            Location loc = sp.toLocation();
            if (loc == null) continue;
            activeCaches.put(sp.id(), new ActiveCache(sp.id(), loc, now));
            added++;
        }
        return added;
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
        if (!enabled || savedSpots.isEmpty()) return;
        replenishCachesToTarget();
    }

    private void tickRadar() {
        if (!enabled) return;
        long now = System.currentTimeMillis();
        double maxSq = radarMaxRadius * radarMaxRadius;
        double revealSq = markerRevealRadius * markerRevealRadius;

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getGameMode() == GameMode.SPECTATOR) continue;
            if (!config.isInAbyssalDimension(player)) continue;

            // Admin Spot Wand HUD: highlight nearby curated spots with crisp particles
            if (isTreasureWand(player.getInventory().getItemInMainHand())) {
                Location pLoc = player.getLocation();
                for (TreasureSpot sp : savedSpots.values()) {
                    Location sLoc = sp.toLocation();
                    if (sLoc == null || !sLoc.getWorld().equals(pLoc.getWorld())) continue;
                    if (sLoc.distanceSquared(pLoc) <= 28.0 * 28.0) {
                        boolean occupied = activeCaches.containsKey(sp.id());
                        Particle.DustOptions opt = new Particle.DustOptions(
                                occupied ? Color.fromRGB(85, 255, 85) : Color.fromRGB(250, 204, 21), 1.15f);
                        player.spawnParticle(Particle.DUST, sLoc.clone().add(0, 0.55, 0), 2, 0.08, 0.12, 0.08, 0, opt);
                    }
                }
                player.sendActionBar(ColorUtil.toComponent("&#FACC15✦ Treasure Wand &8• &f"
                        + savedSpots.size() + " Saved Spots &8• &#55FF55"
                        + activeCaches.size() + "/" + Math.min(activeTarget, savedSpots.size()) + " Active"));
                continue;
            }

            if (!isHoldingDetector(player)) continue;
            if (activeCaches.isEmpty()) {
                player.sendActionBar(ColorUtil.toComponent("&#94A3B8◈ Relic Sweep &8• &7No buried signal nearby"));
                continue;
            }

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
                bar = "&#55FF55✦ CACHE FOUND " + arrow + " &f" + formattedDist + " &8• &#FACC15Dig here with a Shovel!";
            } else if (dist <= 12.0) {
                bar = "&#FACC15◈ Strong Signal " + arrow + " &f" + formattedDist + " &8• &#BAE6FDMarkers revealed";
            } else if (dist <= 24.0) {
                bar = "&#38BDF8◈ Warm Signal " + arrow + " &f" + formattedDist;
            } else {
                bar = "&#94A3B8◈ Faint Signal " + arrow + " &7" + formattedDist;
            }
            player.sendActionBar(ColorUtil.toComponent(bar));

            long intervalMs = dist <= digRadius ? 320L : (dist <= 12.0 ? 550L : (dist <= 24.0 ? 950L : 1450L));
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
        lastShovelHintMs.remove(uid);
        lastWandActionMs.remove(uid);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        Player player = event.getPlayer();

        // Treasure Spot Wand handling for admins
        if (isTreasureWand(player.getInventory().getItemInMainHand())) {
            if (!player.hasPermission("dcessentials.admin") && !player.isOp()) return;
            event.setCancelled(true);
            long now = System.currentTimeMillis();
            if (now - lastWandActionMs.getOrDefault(player.getUniqueId(), 0L) < 220L) return;
            lastWandActionMs.put(player.getUniqueId(), now);

            Location target = event.getClickedBlock() != null
                    ? event.getClickedBlock().getLocation().add(0.5, 1.0, 0.5)
                    : player.getLocation();

            if (action == Action.LEFT_CLICK_BLOCK || action == Action.LEFT_CLICK_AIR || player.isSneaking()) {
                TreasureSpot removed = removeNearestSpot(target, 3.5);
                if (removed != null) {
                    player.playSound(target, Sound.BLOCK_ANVIL_LAND, SoundCategory.PLAYERS, 0.6f, 1.5f);
                    DCMessage.sendWarning(player, "Removed Treasure Spot &#FFFFFF" + removed.id()
                            + " &#FDE047(Total saved: &#FFFFFF" + savedSpots.size() + "&#FDE047).");
                } else {
                    DCMessage.sendInfo(player, "No saved Treasure Spot within &#FFFFFF3.5m&#BAE6FD.");
                }
                return;
            }

            if (action == Action.RIGHT_CLICK_BLOCK || action == Action.RIGHT_CLICK_AIR) {
                TreasureSpot added = addSpot(target);
                player.playSound(target, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 0.85f, 1.35f);
                DCMessage.sendGeneral(player, "Saved Treasure Spot &#FFFFFF" + added.id() + " &#0CBF93at &#38BDF8"
                        + added.x() + ", " + added.y() + ", " + added.z()
                        + " &#0CBF93(Saved: &#FFFFFF" + savedSpots.size()
                        + "&#0CBF93, Active: &#FFFFFF" + activeCaches.size() + "/" + Math.min(activeTarget, savedSpots.size()) + "&#0CBF93).");
            }
            return;
        }

        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }
        if (!enabled || !config.isInAbyssalDimension(player)) return;
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        boolean holdingShovel = isShovel(mainHand);
        boolean holdingDetector = isMetalDetector(mainHand) || isHoldingDetector(player);
        if (!holdingShovel && !holdingDetector) return;

        Location targetLoc = event.getClickedBlock() != null
                ? event.getClickedBlock().getLocation().add(0.5, 1.0, 0.5)
                : player.getLocation();

        ActiveCache found = findExcavatableCacheNear(targetLoc, player.getLocation());
        if (found == null) return;
        if (!holdingShovel) {
            if (action == Action.RIGHT_CLICK_BLOCK || action == Action.RIGHT_CLICK_AIR) {
                event.setCancelled(true);
            }
            sendShovelRequiredHint(player, found.groundLoc);
            return;
        }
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
        event.setCancelled(true);
        if (!isShovel(player.getInventory().getItemInMainHand())) {
            sendShovelRequiredHint(player, cache.groundLoc);
            return;
        }
        excavateCache(player, cache);
    }

    void handleModelMarkerInteract(Player player, UUID baseUuid) {
        ActiveCache cache = markerToCache.get(baseUuid);
        if (cache == null) return;
        if (!isShovel(player.getInventory().getItemInMainHand())) {
            sendShovelRequiredHint(player, cache.groundLoc);
            return;
        }
        excavateCache(player, cache);
    }

    private void sendShovelRequiredHint(Player player, Location groundLoc) {
        long now = System.currentTimeMillis();
        if (now - lastShovelHintMs.getOrDefault(player.getUniqueId(), 0L) < 1500L) return;
        lastShovelHintMs.put(player.getUniqueId(), now);
        player.playSound(groundLoc, Sound.BLOCK_SAND_HIT, SoundCategory.BLOCKS, 0.7f, 0.85f);
        player.sendActionBar(ColorUtil.toComponent("&#FACC15✦ Treasure Found! &8• &#BAE6FDSwap to a &#FFFFFFShovel &#BAE6FDto dig it up!"));
        DCMessage.sendInfo(player, "Buried Abyssal treasure spotted! Use any &#FFFFFFShovel &#BAE6FDto dig it up.");
    }

    private @Nullable ActiveCache findExcavatableCacheNear(Location clickLoc, Location playerLoc) {
        double clickSq = digRadius * digRadius;
        ActiveCache best = null;
        double bestSq = Double.MAX_VALUE;
        for (ActiveCache c : activeCaches.values()) {
            if (!c.revealed) continue;
            if (!c.groundLoc.getWorld().equals(playerLoc.getWorld())) continue;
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

        if (!activeCaches.remove(cache.spotId, cache)) return;
        removeMarkerEntity(cache);

        Location chestLoc = cache.groundLoc.clone();
        Vector towardPlayer = player.getLocation().toVector().subtract(chestLoc.toVector()).setY(0);
        if (towardPlayer.lengthSquared() > 0.01) {
            chestLoc.setDirection(towardPlayer.normalize());
        }
        player.swingMainHand();

        World w = chestLoc.getWorld();
        Block groundBlock = chestLoc.clone().subtract(0, 0.35, 0).getBlock();
        BlockData digData = groundBlock.getType().isSolid()
                ? groundBlock.getBlockData()
                : Material.SAND.createBlockData();

        if (w != null) {
            w.playSound(chestLoc, Sound.ITEM_SHOVEL_FLATTEN, SoundCategory.BLOCKS, 0.9f, 0.95f);
            w.playSound(chestLoc, Sound.BLOCK_SAND_BREAK, SoundCategory.BLOCKS, 1.0f, 0.85f);
            w.spawnParticle(Particle.BLOCK, chestLoc.clone().add(0, 0.15, 0), 28, 0.32, 0.12, 0.32, 0.08, digData);
        }

        Entity chestEntity = Bukkit.getPluginManager().isPluginEnabled("MythicMobs")
                ? MythicBridge.spawn("hidden_treasure_chest", chestLoc)
                : null;
        ensureChestIdleAnimation(chestEntity);
        if (chestEntity != null) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> ensureChestIdleAnimation(chestEntity), 1L);
        }

        RolledCacheLoot rolled = rollCacheLoot();

        // Tick 7: ground burst & discovery chime as chest emerges from soil
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (w == null) return;
            w.playSound(chestLoc, Sound.ENTITY_PLAYER_LEVELUP, SoundCategory.BLOCKS, 0.7f, 1.35f);
            w.playSound(chestLoc, Sound.BLOCK_SAND_HIT, SoundCategory.BLOCKS, 0.85f, 1.0f);
            w.spawnParticle(Particle.BLOCK, chestLoc.clone().add(0, 0.25, 0), 18, 0.28, 0.15, 0.28, 0.06, digData);
        }, 7L);

        // Tick 18: chest lid pops open -> float & spin glowing preview reward upward above chest
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (w == null || !player.isOnline()) {
                deliverCacheLoot(player, chestLoc, rolled);
                return;
            }
            w.playSound(chestLoc, Sound.BLOCK_CHEST_OPEN, SoundCategory.BLOCKS, 0.9f, 1.12f);
            w.playSound(chestLoc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, 0.95f, 1.4f);
            w.spawnParticle(Particle.HAPPY_VILLAGER, chestLoc.clone().add(0, 0.6, 0), 14, 0.38, 0.25, 0.38, 0.04);
            w.spawnParticle(Particle.END_ROD, chestLoc.clone().add(0, 0.55, 0), 16, 0.28, 0.22, 0.28, 0.04);

            ItemDisplay popDisplay = spawnLootPopDisplay(w, chestLoc, rolled.previewItem, rolled.glowColor);

            BukkitTask spinTask = Bukkit.getScheduler().runTaskTimer(plugin, new Runnable() {
                int step = 0;
                @Override
                public void run() {
                    if (popDisplay == null || !popDisplay.isValid() || step >= 6) return;
                    step++;
                    w.spawnParticle(Particle.END_ROD, chestLoc.clone().add(0, 1.15, 0), 2, 0.18, 0.12, 0.18, 0.01);
                }
            }, 4L, 4L);

            // Tick +26 (total ~44 ticks / 2.2s): pop visual dissolves & actual loot lands in inventory / protected drop
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                spinTask.cancel();
                if (popDisplay != null) {
                    activeDisplayEntities.remove(popDisplay.getUniqueId());
                    if (popDisplay.isValid()) {
                        Location dispLoc = popDisplay.getLocation().clone().add(0, 0.95, 0);
                        w.spawnParticle(Particle.CLOUD, dispLoc, 10, 0.18, 0.18, 0.18, 0.03);
                        w.spawnParticle(Particle.END_ROD, dispLoc, 12, 0.22, 0.22, 0.22, 0.05);
                        popDisplay.remove();
                    }
                }
                deliverCacheLoot(player, chestLoc, rolled);
            }, 26L);
        }, 18L);

        // Roll a replacement at another unused curated anchor so active_target stays topped up
        Bukkit.getScheduler().runTaskLater(plugin, this::replenishCachesToTarget, 40L);
    }

    private void ensureChestIdleAnimation(@Nullable Entity chestEntity) {
        if (chestEntity == null || !chestEntity.isValid()) return;
        if (!Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) return;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(chestEntity);
            if (modeled == null) return;
            ActiveModel am = modeled.getModel("hidden_treasure_chest").orElse(null);
            if (am == null) return;
            AnimationHandler ah = am.getAnimationHandler();
            if (ah == null) return;
            ah.playAnimation("idle", 0.0, 0.0, 1.0, true);
        } catch (Throwable ignored) {}
    }

    private @Nullable ItemDisplay spawnLootPopDisplay(World world, Location chestLoc, ItemStack preview, Color glowColor) {
        if (preview == null || preview.getType().isAir()) return null;
        Location base = chestLoc.clone().add(0, 0.42, 0);
        base.setPitch(0f);
        ItemDisplay display = world.spawn(base, ItemDisplay.class, d -> {
            d.setItemStack(preview);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
            d.setBillboard(Display.Billboard.VERTICAL);
            d.setPersistent(false);
            d.setGlowing(true);
            d.setGlowColorOverride(glowColor);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(36f);
            d.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(0f, 0f, 1f, 0f),
                    new Vector3f(0.18f, 0.18f, 0.18f),
                    new AxisAngle4f(0f, 0f, 1f, 0f)
            ));
        });
        activeDisplayEntities.add(display.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!display.isValid()) return;
            display.setInterpolationDelay(0);
            display.setInterpolationDuration(18);
            display.setTransformation(new Transformation(
                    new Vector3f(0f, 0.92f, 0f),
                    new AxisAngle4f((float) Math.PI, 0f, 1f, 0f),
                    new Vector3f(0.85f, 0.85f, 0.85f),
                    new AxisAngle4f(0f, 0f, 1f, 0f)
            ));
        }, 1L);
        return display;
    }

    private record RolledCacheLoot(
            List<ItemStack> drops,
            List<String> summaryParts,
            ItemStack previewItem,
            Color glowColor,
            @Nullable String rareColor,
            @Nullable String rareLabel
    ) {}

    private RolledCacheLoot rollCacheLoot() {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        ItemModule mod = plugin.getItemModule();
        ItemRegistry registry = mod != null ? mod.getItemRegistry() : null;

        List<ItemStack> drops = new ArrayList<>();
        List<String> summaryParts = new ArrayList<>();
        ItemStack bestPreview = new ItemStack(Material.AMETHYST_SHARD, 1);
        Color glow = Color.fromRGB(85, 255, 85);

        int shardRolls = rng.nextDouble() < 0.45 ? 2 : 1;
        for (int i = 0; i < shardRolls; i++) {
            AbyssalCrystalService.CrystalType type = rollCrystalType(rng);
            IngredientPurity.Grade grade = rollShardGrade(rng);
            int qty = 1 + (rng.nextDouble() < 0.35 ? 1 : 0);
            ItemStack shard = buildCrystalShard(registry, type, grade, qty);
            if (shard != null) {
                drops.add(shard);
                summaryParts.add(grade.getColorHex() + qty + "x " + type.label + " Shard");
                bestPreview = shard.clone();
                bestPreview.setAmount(1);
                glow = switch (grade) {
                    case PRISTINE -> Color.fromRGB(255, 85, 85);
                    case PURE -> Color.fromRGB(255, 215, 0);
                    case REFINED -> Color.fromRGB(138, 0, 255);
                    case STANDARD -> Color.fromRGB(0, 152, 255);
                    default -> Color.fromRGB(85, 255, 85);
                };
            }
        }

        String rareColor = null;
        String rareLabel = null;
        if (rng.nextDouble() < rareExportChance && registry != null) {
            int subRoll = rng.nextInt(100);
            String exportId;
            if (subRoll < 70) {
                exportId = "abyssal_alloy";
                rareColor = "&#0098FF";
                rareLabel = "Abyssal Alloy";
                glow = Color.fromRGB(0, 152, 255);
            } else if (subRoll < 94) {
                exportId = "core_tesseract";
                rareColor = "&#FFD700";
                rareLabel = "Core Tesseract";
                glow = Color.fromRGB(255, 215, 0);
            } else {
                exportId = "mnemic_core";
                rareColor = "&#FF5555";
                rareLabel = "Mnemic Core";
                glow = Color.fromRGB(255, 85, 85);
            }
            ItemStack exportStack = registry.createItemStack(exportId, 1);
            if (exportStack != null && !exportStack.getType().isAir()) {
                drops.add(exportStack);
                bestPreview = exportStack.clone();
            } else {
                rareColor = null;
                rareLabel = null;
            }
        }
        return new RolledCacheLoot(drops, summaryParts, bestPreview, glow, rareColor, rareLabel);
    }

    private void deliverCacheLoot(Player player, Location chestLoc, RolledCacheLoot rolled) {
        Location dropLoc = chestLoc.clone().add(0, 0.85, 0);
        for (ItemStack item : rolled.drops()) {
            DropOwnershipService.deliverOrDropExclusive(player, dropLoc, item);
        }
        if (!player.isOnline()) return;

        if (rolled.rareLabel() != null && rolled.rareColor() != null) {
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 0.85f, 1.25f);
            DCMessage.sendGeneral(player, "Rare Abyssal Cache! Unearthed " + rolled.rareColor() + rolled.rareLabel()
                    + " &#0CBF93(" + String.join("&#0CBF93, ", rolled.summaryParts()) + "&#0CBF93).");
        } else {
            DCMessage.sendInfo(player, "Excavated buried Abyssal cache: " + String.join("&#BAE6FD, ", rolled.summaryParts()) + "&#BAE6FD.");
        }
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

    private static boolean isShovel(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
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
