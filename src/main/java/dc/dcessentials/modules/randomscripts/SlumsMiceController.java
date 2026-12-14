package dc.dcessentials.modules.randomscripts;

import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.events.BaseEntityInteractEvent;
import com.ticxo.modelengine.api.model.ActiveModel;
import com.ticxo.modelengine.api.model.ModeledEntity;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.DropOwnershipService;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.npc.ai.NpcLearningBrain;
import dc.dcessentials.modules.npc.venue.NpcNavHelper;
import dc.dcessentials.modules.randomscripts.SlumsTrustStore.TrustTier;
import dc.dcessentials.modules.randomscripts.SlumsWorldService.BunkerSpot;
import dc.dcessentials.modules.randomscripts.SlumsWorldService.PoiType;
import dc.dcessentials.modules.randomscripts.SlumsWorldService.PortalLink;
import dc.dcessentials.modules.randomscripts.SlumsWorldService.PortalPoint;
import dc.dcessentials.modules.randomscripts.SlumsWorldService.ScannedPoi;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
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
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Integrates free-roaming alley mice ({@code black_mouse}, {@code brown_mouse},
 * {@code gray_mouse}, {@code white_mouse}) into {@code SlumsAiService} inside {@code slums_main}.
 * <ul>
 *     <li>Mice forage near City Street Pizza boxes ({@code PoiType.PIZZA}) and street corners.</li>
 *     <li>Players can feed Aged Swiss Wedges ({@code swiss}) with an anti-exploit cooldown for Street Trust
 *         and a live-updating 60-second {@code Black Market Door Scrap} synced with the DCNPC HUD Waypoint.</li>
 * </ul>
 */
public class SlumsMiceController implements Listener {

    public static final String TAG_SLUMS_MOUSE = "dce_slums_mouse";
    private static final String[] MOUSE_VARIANTS = {
            "black_mouse", "brown_mouse", "gray_mouse", "white_mouse"
    };

    private static final int SWISS_CMD = 1110036;
    private static final long MOUSE_EAT_COOLDOWN_MS = 8_000L;
    private static final long SCRAP_LIFETIME_MS = 60_000L;
    private static final long HINT_COOLDOWN_MS = 2_200L;

    private static final class MouseActor {
        final UUID entityUuid;
        final String variant;
        Location lastSafeLoc;
        long feedCooldownUntilMs = 0L;
        long eatingUntilMs = 0L;
        long nextPanicNudgeMs = 0L;
        long nextPizzaSeekAtMs = 0L;
        @Nullable Location pizzaTarget;

        MouseActor(UUID entityUuid, String variant, Location lastSafeLoc) {
            this.entityUuid = entityUuid;
            this.variant = variant;
            this.lastSafeLoc = lastSafeLoc;
        }
    }

    private final DCCosmetics plugin;
    private final SlumsWorldService worldService;
    private final SlumsTrustStore trustStore;
    private final NpcLearningBrain learningBrain;

    private final NamespacedKey scrapDoorIdKey;
    private final NamespacedKey scrapWorldKey;
    private final NamespacedKey scrapHintKey;
    private final NamespacedKey scrapDoorXKey;
    private final NamespacedKey scrapDoorYKey;
    private final NamespacedKey scrapDoorZKey;
    private final NamespacedKey scrapExpiresMsKey;
    private final NamespacedKey scrapTotalDoorsKey;

    private final Map<UUID, MouseActor> mice = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastHintAtMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> playerFeedCooldownUntilMs = new ConcurrentHashMap<>();
    private final Map<UUID, String> activeScrapWaypointDoor = new ConcurrentHashMap<>();
    private long lastScrapRefreshMs = 0L;
    private Listener modelInteractBridge;
    private boolean registered = false;

    public SlumsMiceController(DCCosmetics plugin, SlumsWorldService worldService,
                               SlumsTrustStore trustStore, NpcLearningBrain learningBrain) {
        this.plugin = plugin;
        this.worldService = worldService;
        this.trustStore = trustStore;
        this.learningBrain = learningBrain;
        this.scrapDoorIdKey = new NamespacedKey(plugin, "slums_door_scrap_id");
        this.scrapWorldKey = new NamespacedKey(plugin, "slums_door_scrap_world");
        this.scrapHintKey = new NamespacedKey(plugin, "slums_door_scrap_hint");
        this.scrapDoorXKey = new NamespacedKey(plugin, "slums_door_scrap_x");
        this.scrapDoorYKey = new NamespacedKey(plugin, "slums_door_scrap_y");
        this.scrapDoorZKey = new NamespacedKey(plugin, "slums_door_scrap_z");
        this.scrapExpiresMsKey = new NamespacedKey(plugin, "slums_door_scrap_exp");
        this.scrapTotalDoorsKey = new NamespacedKey(plugin, "slums_door_scrap_total");
    }

    public void init() {
        purgeOrphanedMice(Bukkit.getWorld(worldService.getSlumsWorldName()));
        if (!registered) {
            Bukkit.getPluginManager().registerEvents(this, plugin);
            registered = true;
        }
        if (modelInteractBridge == null && Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) {
            try {
                modelInteractBridge = new ModelInteractBridge(this);
                Bukkit.getPluginManager().registerEvents(modelInteractBridge, plugin);
            } catch (Throwable ignored) {}
        }
    }

    public void shutdown() {
        if (modelInteractBridge != null) {
            HandlerList.unregisterAll(modelInteractBridge);
            modelInteractBridge = null;
        }
        if (registered) {
            HandlerList.unregisterAll(this);
            registered = false;
        }
        despawnAll();
        lastHintAtMs.clear();
        playerFeedCooldownUntilMs.clear();
        activeScrapWaypointDoor.clear();
    }

    public void despawnAll() {
        for (UUID uid : new ArrayList<>(mice.keySet())) {
            Entity e = Bukkit.getEntity(uid);
            if (e != null && e.isValid()) e.remove();
        }
        mice.clear();
        purgeOrphanedMice(Bukkit.getWorld(worldService.getSlumsWorldName()));
    }

    public int getActiveCount() {
        return mice.size();
    }

    private void purgeOrphanedMice(@Nullable World w) {
        if (w == null) return;
        for (Entity e : w.getEntities()) {
            if (e.getScoreboardTags().contains(TAG_SLUMS_MOUSE)) {
                e.remove();
            }
        }
    }

    public void syncPopulation(World w, int target, @Nullable Location fallback) {
        if (target <= 0 || !Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) {
            if (target <= 0 && !mice.isEmpty()) despawnAll();
            return;
        }
        Iterator<Map.Entry<UUID, MouseActor>> it = mice.entrySet().iterator();
        while (it.hasNext()) {
            Entity e = Bukkit.getEntity(it.next().getKey());
            if (e == null || !e.isValid() || e.isDead() || !e.getWorld().equals(w)) {
                it.remove();
            }
        }
        if (mice.size() >= target) return;

        int spawnedThisPass = 0;
        while (mice.size() < target && spawnedThisPass < 2) {
            Location spot = pickMouseSpawnSpot(w, fallback);
            if (spot == null) break;
            String variant = MOUSE_VARIANTS[ThreadLocalRandom.current().nextInt(MOUSE_VARIANTS.length)];
            Entity entity = MythicBridge.spawn(variant, spot);
            if (entity == null) break;
            entity.addScoreboardTag(TAG_SLUMS_MOUSE);
            if (entity instanceof LivingEntity le) {
                try { le.setRemoveWhenFarAway(false); } catch (Throwable ignored) {}
            }
            mice.put(entity.getUniqueId(), new MouseActor(entity.getUniqueId(), variant, spot.clone()));
            spawnedThisPass++;
        }
    }

    public void tick(World w, long now, boolean threatActive) {
        for (Iterator<Map.Entry<UUID, MouseActor>> it = mice.entrySet().iterator(); it.hasNext(); ) {
            MouseActor m = it.next().getValue();
            Entity e = Bukkit.getEntity(m.entityUuid);
            if (e == null || !e.isValid() || e.isDead() || !e.getWorld().equals(w)) {
                it.remove();
                continue;
            }
            Location loc = e.getLocation();
            if (loc.getY() < 126.0 || !worldService.isInsideSlums(loc)) {
                e.teleport(m.lastSafeLoc);
                continue;
            }
            if (e.isOnGround() && NpcLearningBrain.isCleanOpenSpot(loc)) {
                m.lastSafeLoc = loc.clone();
            }

            if (now < m.eatingUntilMs) {
                if (now % 600L < 220L) {
                    w.spawnParticle(Particle.HEART, loc.clone().add(0, 0.35, 0), 1, 0.12, 0.1, 0.12, 0.02);
                }
                continue;
            }

            if (threatActive && now >= m.nextPanicNudgeMs && e instanceof Mob mob) {
                m.nextPanicNudgeMs = now + 2600L;
                m.pizzaTarget = null;
                List<BunkerSpot> bunkers = worldService.getBunkers();
                if (!bunkers.isEmpty()) {
                    BunkerSpot b = bunkers.get(ThreadLocalRandom.current().nextInt(bunkers.size()));
                    mob.getPathfinder().moveTo(new Location(w, b.x(), b.y(), b.z()), 1.25);
                }
                continue;
            }

            // Ambient foraging toward City Street Pizza boxes inside slums_main
            if (e instanceof Mob mob && !threatActive) {
                if (m.pizzaTarget != null) {
                    if (loc.distanceSquared(m.pizzaTarget) <= 1.45 * 1.45) {
                        m.pizzaTarget = null;
                        m.eatingUntilMs = now + 2600L;
                        m.nextPizzaSeekAtMs = now + ThreadLocalRandom.current().nextLong(14_000L, 26_000L);
                        playMouseCheeseAnimation(e, m.variant);
                        w.playSound(loc, Sound.ENTITY_GENERIC_EAT, SoundCategory.NEUTRAL, 0.65f, 1.85f);
                        if (e instanceof LivingEntity le) {
                            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 45, 5, false, false, false));
                        }
                    } else if (now >= m.nextPizzaSeekAtMs) {
                        m.pizzaTarget = null;
                    }
                } else if (now >= m.nextPizzaSeekAtMs) {
                    m.nextPizzaSeekAtMs = now + ThreadLocalRandom.current().nextLong(9_000L, 18_000L);
                    Location pizzaLoc = findNearestPizzaSpot(w, loc, 16.0);
                    if (pizzaLoc != null) {
                        m.pizzaTarget = pizzaLoc;
                        mob.getPathfinder().moveTo(pizzaLoc, 1.08);
                    }
                }
            }
        }

        // Live 1Hz countdown & 60s expiry sweep on Door Scraps across online players
        if (now - lastScrapRefreshMs >= 1000L) {
            lastScrapRefreshMs = now;
            refreshActiveDoorScraps(now);
        }
    }

    private @Nullable Location findNearestPizzaSpot(World w, Location origin, double radius) {
        double maxSq = radius * radius;
        Location best = null;
        double bestSq = maxSq;
        for (ScannedPoi p : worldService.getPois()) {
            if (p.type() != PoiType.PIZZA) continue;
            double dSq = (p.x() - origin.getX()) * (p.x() - origin.getX())
                    + (p.y() - origin.getY()) * (p.y() - origin.getY())
                    + (p.z() - origin.getZ()) * (p.z() - origin.getZ());
            if (dSq <= bestSq) {
                bestSq = dSq;
                best = new Location(w, p.x(), p.y(), p.z());
            }
        }
        return best;
    }

    private void refreshActiveDoorScraps(long now) {
        PortalLink live = worldService.getActivePortalLink();
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerInventory inv = p.getInventory();
            for (int slot = 0; slot < inv.getSize(); slot++) {
                ItemStack stack = inv.getItem(slot);
                if (stack == null || stack.getType() != Material.PAPER || !stack.hasItemMeta()) continue;
                ItemMeta meta = stack.getItemMeta();
                var pdc = meta.getPersistentDataContainer();
                String doorId = pdc.get(scrapDoorIdKey, PersistentDataType.STRING);
                if (doorId == null || doorId.isBlank()) continue;

                long exp = pdc.getOrDefault(scrapExpiresMsKey, PersistentDataType.LONG, 0L);
                boolean portalRotated = live != null && !live.door().id().equalsIgnoreCase(doorId);
                if (now >= exp || portalRotated) {
                    inv.setItem(slot, null);
                    clearWaypointIfScrapActive(p, doorId);
                    p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, SoundCategory.PLAYERS, 0.65f, 0.75f);
                    DCMessage.sendInfo(p, portalRotated
                            ? "Your Black Market Door Scrap crumbled — the active doorway just shifted."
                            : "Your Black Market Door Scrap crumbled into unreadable dust.");
                    continue;
                }

                long remSec = Math.max(1L, (exp - now + 999L) / 1000L);
                String doorHint = pdc.getOrDefault(scrapHintKey, PersistentDataType.STRING, "Unknown Landmark");
                int dx = pdc.getOrDefault(scrapDoorXKey, PersistentDataType.INTEGER, 0);
                int dy = pdc.getOrDefault(scrapDoorYKey, PersistentDataType.INTEGER, 131);
                int dz = pdc.getOrDefault(scrapDoorZKey, PersistentDataType.INTEGER, 0);
                int totalDoors = pdc.getOrDefault(scrapTotalDoorsKey, PersistentDataType.INTEGER,
                        Math.max(1, worldService.getPortalDoors().size()));
                meta.lore(buildScrapLore(doorId, totalDoors, doorHint, dx, dy, dz, remSec,
                        doorId.equalsIgnoreCase(activeScrapWaypointDoor.get(p.getUniqueId()))));
                stack.setItemMeta(meta);
            }
        }
    }

    private @Nullable Location pickMouseSpawnSpot(World w, @Nullable Location fallback) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        List<ScannedPoi> pois = worldService.getPois();
        for (int attempt = 0; attempt < 10; attempt++) {
            Location anchor = null;
            if (!pois.isEmpty()) {
                ScannedPoi p = pois.get(rng.nextInt(pois.size()));
                anchor = new Location(w, p.x(), p.y(), p.z());
            } else if (fallback != null) {
                anchor = fallback;
            }
            if (anchor == null) return null;

            Location candidate = learningBrain.pickRandomVerifiedSafeLocation(w, anchor, 1.5, 10.0);
            if (candidate != null && worldService.isInsideSlums(candidate)) {
                return candidate;
            }
            double y = NpcNavHelper.findWalkableY(w, anchor.getBlockX(), anchor.getBlockY(), anchor.getBlockZ(), 2);
            Location direct = new Location(w, anchor.getX(), y, anchor.getZ());
            if (worldService.isInsideSlums(direct) && NpcLearningBrain.isCleanOpenSpot(direct)) {
                return direct;
            }
        }
        return fallback != null && worldService.isInsideSlums(fallback) ? fallback.clone() : null;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        lastHintAtMs.remove(uid);
        playerFeedCooldownUntilMs.remove(uid);
        activeScrapWaypointDoor.remove(uid);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        MouseActor mouse = mice.get(event.getRightClicked().getUniqueId());
        if (mouse == null) return;
        event.setCancelled(true);
        handleMouseInteract(event.getPlayer(), event.getRightClicked(), mouse);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerUseDoorScrap(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action act = event.getAction();
        if (act != Action.RIGHT_CLICK_AIR && act != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.PAPER || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        var pdc = meta.getPersistentDataContainer();
        String scrapDoorId = pdc.get(scrapDoorIdKey, PersistentDataType.STRING);
        if (scrapDoorId == null || scrapDoorId.isBlank()) return;

        Player player = event.getPlayer();
        event.setCancelled(true);

        long now = System.currentTimeMillis();
        long exp = pdc.getOrDefault(scrapExpiresMsKey, PersistentDataType.LONG, 0L);
        PortalLink live = worldService.getActivePortalLink();
        if (now >= exp || live == null || !live.door().id().equalsIgnoreCase(scrapDoorId)) {
            player.getInventory().setItemInMainHand(null);
            clearWaypointIfScrapActive(player, scrapDoorId);
            DCMessage.sendWarning(player, "This Door Scrap has expired — feed an alley mouse to locate the new doorway.");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 0.7f, 0.75f);
            return;
        }

        if (!player.getWorld().getName().equalsIgnoreCase(live.door().world())) {
            DCMessage.sendInfo(player, "Track this doorway inside &#FFFFFFLowerCity Slums&#BAE6FD.");
            return;
        }

        // Toggle DCNPC 3D HUD Waypoint ON/OFF on right-click
        String currentWpDoor = activeScrapWaypointDoor.get(player.getUniqueId());
        var wpMgr = plugin.getWaypointManager();
        if (currentWpDoor != null && currentWpDoor.equalsIgnoreCase(scrapDoorId)) {
            activeScrapWaypointDoor.remove(player.getUniqueId());
            if (wpMgr != null) wpMgr.clearWaypoint(player);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.PLAYERS, 0.6f, 0.8f);
            DCMessage.sendInfo(player, "Doorway HUD Waypoint toggled &#FCA5A5OFF&#BAE6FD.");
        } else {
            Location doorLoc = new Location(player.getWorld(), live.door().x(), live.door().y(), live.door().z());
            activeScrapWaypointDoor.put(player.getUniqueId(), scrapDoorId);
            if (wpMgr != null) wpMgr.setWaypoint(player, doorLoc, true);
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 0.75f, 1.45f);
            String doorLabel = formatDoorNumber(live.door().id());
            double dist = player.getLocation().distance(doorLoc);
            DCMessage.sendGeneral(player, "HUD Waypoint locked on &#FFFFFF" + doorLabel
                    + " &#0CBF93(&#FFFFFF" + String.format(Locale.US, "%.1fm", dist)
                    + "&#0CBF93). Right-Click scrap again to clear.");
        }
    }

    private void clearWaypointIfScrapActive(Player player, String doorId) {
        String active = activeScrapWaypointDoor.get(player.getUniqueId());
        if (active != null && active.equalsIgnoreCase(doorId)) {
            activeScrapWaypointDoor.remove(player.getUniqueId());
            if (plugin.getWaypointManager() != null) {
                plugin.getWaypointManager().clearWaypoint(player);
            }
        }
    }

    void handleModelMouseInteract(Player player, UUID entityUuid) {
        MouseActor mouse = mice.get(entityUuid);
        if (mouse == null) return;
        Entity entity = Bukkit.getEntity(entityUuid);
        if (entity == null || !entity.isValid()) return;
        handleMouseInteract(player, entity, mouse);
    }

    private void handleMouseInteract(Player player, Entity entity, MouseActor mouse) {
        EquipmentSlot cheeseSlot = findHeldSwissSlot(player);
        long now = System.currentTimeMillis();

        if (cheeseSlot == null) {
            long prevHint = lastHintAtMs.getOrDefault(player.getUniqueId(), 0L);
            if (now - prevHint >= HINT_COOLDOWN_MS) {
                lastHintAtMs.put(player.getUniqueId(), now);
                player.playSound(entity.getLocation(), Sound.ENTITY_FOX_AMBIENT, SoundCategory.NEUTRAL, 0.9f, 1.85f);
                player.sendActionBar(ColorUtil.toComponent("&#BAE6FDAlley Mouse sniffs... hold &#FACC15Aged Swiss Wedge &#BAE6FDfor Black Market door intel!"));
            }
            return;
        }

        // Per-player cooldown prevents spamming cheese every 7s to farm infinite Street Trust
        long playerReadyAt = playerFeedCooldownUntilMs.getOrDefault(player.getUniqueId(), 0L);
        if (now < playerReadyAt) {
            long remSec = Math.max(1L, (playerReadyAt - now + 999L) / 1000L);
            DCMessage.sendInfo(player, "The alley mice already sniffed your scent — wait &#FFFFFF"
                    + formatDuration(remSec) + " &#BAE6FDbefore bribing again.");
            return;
        }

        if (now < mouse.feedCooldownUntilMs) {
            long remSec = Math.max(1L, (mouse.feedCooldownUntilMs - now + 999L) / 1000L);
            DCMessage.sendInfo(player, "This alley mouse is still chewing (&#FFFFFF" + remSec + "s&#BAE6FD).");
            return;
        }

        consumeOneCheese(player, cheeseSlot);
        TrustTier curTier = trustStore.getTier(player.getUniqueId());
        long rewardCooldownMs = switch (curTier) {
            case SYNDICATE_BLOOD -> 75_000L;
            case STREET_EAR -> 120_000L;
            case KNOWN_FACE -> 150_000L;
            default -> 180_000L;
        };
        playerFeedCooldownUntilMs.put(player.getUniqueId(), now + rewardCooldownMs);
        mouse.feedCooldownUntilMs = now + MOUSE_EAT_COOLDOWN_MS;
        mouse.eatingUntilMs = now + 2200L;
        mouse.pizzaTarget = null;

        if (entity instanceof LivingEntity le) {
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 45, 6, false, false, false));
        }
        playMouseCheeseAnimation(entity, mouse.variant);
        Location mLoc = entity.getLocation();
        World w = mLoc.getWorld();
        if (w != null) {
            w.playSound(mLoc, Sound.ENTITY_GENERIC_EAT, SoundCategory.NEUTRAL, 1.0f, 1.85f);
            w.spawnParticle(Particle.HEART, mLoc.clone().add(0, 0.4, 0), 6, 0.2, 0.15, 0.2, 0.03);
        }

        TrustTier before = TrustTier.fromScore(trustStore.getScore(player.getUniqueId()));
        TrustTier after = trustStore.addScore(player.getUniqueId(), player.getName(), 4);
        var rec = trustStore.getOrCreate(player.getUniqueId(), player.getName());

        PortalLink link = worldService.getActivePortalLink();
        if (link == null) {
            DCMessage.sendGeneral(player, "The alley mouse enjoyed the Aged Swiss Wedge (&#FFFFFF+4 Street Trust&#0CBF93), though no Black Market doorway is pulsing right now.");
            return;
        }

        ItemStack scrap = buildDoorScrap(link, now);
        DropOwnershipService.deliverOrDropExclusive(player, mLoc.clone().add(0, 0.4, 0), scrap);

        String doorLabel = formatDoorNumber(link.door().id());
        DCMessage.sendGeneral(player, "Alley mouse dropped a &#C084FCBlack Market Door Scrap &#0CBF93-> &#FFFFFF"
                + doorLabel + " &#0CBF93(&#FFFFFF+4 Street Trust&#0CBF93, total &#FFFFFF" + rec.score + "&#0CBF93). Right-Click scrap to toggle Waypoint!");
        if (after != before) {
            DCMessage.sendInfo(player, "Street Trust standing rose to " + after.hexColor() + after.displayName()
                    + " &#BAE6FD(Smuggler discounts & lower bribes unlocked!).");
        }
    }

    private ItemStack buildDoorScrap(PortalLink link, long nowMs) {
        PortalPoint door = link.door();
        int totalDoors = Math.max(1, worldService.getPortalDoors().size());
        long lifeMs = Math.min(SCRAP_LIFETIME_MS, Math.max(5_000L, link.remainingSeconds() * 1000L));
        long expiresAtMs = nowMs + lifeMs;
        long remSec = Math.max(1L, (lifeMs + 999L) / 1000L);
        int dx = (int) Math.floor(door.x());
        int dy = (int) Math.floor(door.y());
        int dz = (int) Math.floor(door.z());

        ItemStack scrap = new ItemStack(Material.PAPER, 1);
        ItemMeta meta = scrap.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent("&#C084FCBlack Market Door Scrap"));
            meta.lore(buildScrapLore(door.id(), totalDoors, link.landmarkHint(), dx, dy, dz, remSec, false));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);

            var pdc = meta.getPersistentDataContainer();
            pdc.set(scrapDoorIdKey, PersistentDataType.STRING, door.id());
            pdc.set(scrapWorldKey, PersistentDataType.STRING, door.world());
            pdc.set(scrapHintKey, PersistentDataType.STRING, link.landmarkHint());
            pdc.set(scrapDoorXKey, PersistentDataType.INTEGER, dx);
            pdc.set(scrapDoorYKey, PersistentDataType.INTEGER, dy);
            pdc.set(scrapDoorZKey, PersistentDataType.INTEGER, dz);
            pdc.set(scrapExpiresMsKey, PersistentDataType.LONG, expiresAtMs);
            pdc.set(scrapTotalDoorsKey, PersistentDataType.INTEGER, totalDoors);
            scrap.setItemMeta(meta);
        }
        return scrap;
    }

    private static List<Component> buildScrapLore(String doorId, int totalDoors, String landmarkHint,
                                                    int dx, int dy, int dz, long remainingSeconds, boolean waypointOn) {
        String doorLabel = formatDoorNumber(doorId);
        List<Component> lore = new ArrayList<>();
        lore.add(ColorUtil.toItemComponent("&8Underworld Relic  •  Undercity Note"));
        lore.add(Component.empty());
        lore.add(ColorUtil.toItemComponent("&#94A3B8• Active Doorway: &#FFFFFF" + doorLabel + " &8(" + totalDoors + " total)"));
        lore.add(ColorUtil.toItemComponent("&#94A3B8• Landmark: &#38BDF8" + landmarkHint));
        lore.add(ColorUtil.toItemComponent("&#94A3B8• Coordinates: &#FACC15X " + dx + ", Y " + dy + ", Z " + dz));
        lore.add(ColorUtil.toItemComponent("&#94A3B8• Scrap Decay: " + (remainingSeconds <= 15 ? "&#EF4444" : "&#55FF55") + remainingSeconds + "s"));
        lore.add(Component.empty());
        lore.add(ColorUtil.toItemComponent("§8§m=§r &8ʀɪɢʜᴛ-ᴄʟɪᴄᴋ &8• "
                + (waypointOn ? "&#55FF55Waypoint ON &8• &7Click to Hide" : "&#38BDF8Waypoint OFF &8• &7Click to Track")));
        lore.add(ColorUtil.toItemComponent("&7┃ &#C084FCAlley Lead: &r&7Toggles your 3D HUD Waypoint onto"));
        lore.add(ColorUtil.toItemComponent("&f┃ &7the active Black Market door before ink fades."));
        return lore;
    }

    private static String formatDoorNumber(String rawId) {
        if (rawId == null || rawId.isBlank()) return "Unknown Door";
        String digits = rawId.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? rawId : "Door #" + digits;
    }

    private static String formatDuration(long totalSec) {
        long m = totalSec / 60L;
        long s = totalSec % 60L;
        return m > 0 ? m + "m " + s + "s" : s + "s";
    }

    private static @Nullable EquipmentSlot findHeldSwissSlot(Player player) {
        if (isSwissCheese(player.getInventory().getItemInMainHand())) return EquipmentSlot.HAND;
        if (isSwissCheese(player.getInventory().getItemInOffHand())) return EquipmentSlot.OFF_HAND;
        return null;
    }

    public static boolean isSwissCheese(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        String id = meta.getPersistentDataContainer().get(ItemRegistry.ITEM_ID_KEY, PersistentDataType.STRING);
        if ("swiss".equalsIgnoreCase(id)) return true;
        return item.getType() == Material.PAPER && meta.hasCustomModelData() && meta.getCustomModelData() == SWISS_CMD;
    }

    private static void consumeOneCheese(Player player, EquipmentSlot slot) {
        if (player.getGameMode() == GameMode.CREATIVE) return;
        ItemStack stack = slot == EquipmentSlot.OFF_HAND
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
        if (stack.getType().isAir()) return;
        if (stack.getAmount() <= 1) {
            if (slot == EquipmentSlot.OFF_HAND) player.getInventory().setItemInOffHand(null);
            else player.getInventory().setItemInMainHand(null);
        } else {
            stack.setAmount(stack.getAmount() - 1);
        }
    }

    private static void playMouseCheeseAnimation(Entity entity, String variant) {
        if (!Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) return;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(entity);
            if (modeled == null) return;
            Optional<ActiveModel> opt = modeled.getModel(variant);
            if (opt.isPresent()) {
                opt.get().getAnimationHandler().playAnimation("cheese", 0.1, 0.2, 1.0, false);
            }
        } catch (Throwable ignored) {}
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
        private final SlumsMiceController controller;

        ModelInteractBridge(SlumsMiceController controller) {
            this.controller = controller;
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void onBaseInteract(BaseEntityInteractEvent event) {
            if (event.getSlot() != EquipmentSlot.HAND) return;
            Player player = event.getPlayer();
            if (player == null || event.getBaseEntity() == null) return;
            controller.handleModelMouseInteract(player, event.getBaseEntity().getUUID());
        }
    }
}
