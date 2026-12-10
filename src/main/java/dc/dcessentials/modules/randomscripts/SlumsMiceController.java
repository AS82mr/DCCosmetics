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
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Integrates free-roaming alley mice ({@code black_mouse}, {@code brown_mouse},
 * {@code gray_mouse}, {@code white_mouse}) into {@code SlumsAiService} inside {@code slums_main}.
 * Players can feed Aged Swiss Wedges ({@code swiss}) to mice in exchange for
 * Black Market Door Scraps revealing the active Black Market portal ship doorway.
 */
public class SlumsMiceController implements Listener {

    public static final String TAG_SLUMS_MOUSE = "dce_slums_mouse";
    private static final String[] MOUSE_VARIANTS = {
            "black_mouse", "brown_mouse", "gray_mouse", "white_mouse"
    };

    private static final int SWISS_CMD = 1110036;
    private static final int SCRAP_CMD = 1110037;
    private static final long FEED_COOLDOWN_MS = 7000L;
    private static final long HINT_COOLDOWN_MS = 2200L;

    private static final class MouseActor {
        final UUID entityUuid;
        final String variant;
        Location lastSafeLoc;
        long feedCooldownUntilMs = 0L;
        long eatingUntilMs = 0L;
        long nextPanicNudgeMs = 0L;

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
    private final NamespacedKey scrapCreatedMsKey;

    private final Map<UUID, MouseActor> mice = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastHintAtMs = new ConcurrentHashMap<>();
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
        this.scrapCreatedMsKey = new NamespacedKey(plugin, "slums_door_scrap_ts");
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
                List<BunkerSpot> bunkers = worldService.getBunkers();
                if (!bunkers.isEmpty()) {
                    BunkerSpot b = bunkers.get(ThreadLocalRandom.current().nextInt(bunkers.size()));
                    mob.getPathfinder().moveTo(new Location(w, b.x(), b.y(), b.z()), 1.25);
                }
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
        String scrapDoorId = meta.getPersistentDataContainer().get(scrapDoorIdKey, PersistentDataType.STRING);
        if (scrapDoorId == null || scrapDoorId.isBlank()) return;

        Player player = event.getPlayer();
        event.setCancelled(true);

        PortalLink live = worldService.getActivePortalLink();
        if (live == null) {
            DCMessage.sendWarning(player, "The Black Market signal is currently dormant.");
            return;
        }
        if (!live.door().id().equalsIgnoreCase(scrapDoorId)) {
            DCMessage.sendWarning(player, "This Door Scrap is outdated! Feed another alley mouse to locate the new doorway.");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 0.7f, 0.75f);
            return;
        }
        if (!player.getWorld().getName().equalsIgnoreCase(live.door().world())) {
            DCMessage.sendInfo(player, "Track this doorway inside &#FFFFFFLowerCity Slums&#BAE6FD.");
            return;
        }

        Location doorLoc = new Location(player.getWorld(), live.door().x(), live.door().y(), live.door().z());
        double dist = player.getLocation().distance(doorLoc);
        String arrow = directionArrow(player, doorLoc);
        int doorCount = Math.max(1, worldService.getPortalDoors().size());
        String doorNum = formatDoorNumber(live.door().id());
        player.sendActionBar(ColorUtil.toComponent("&#C084FC" + arrow + " Active Black Market " + doorNum
                + " &8(" + doorCount + " doors) &8• &#55FF55" + String.format(Locale.US, "%.1fm", dist)
                + " &8• &#38BDF8" + live.landmarkHint()));
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 0.65f, 1.45f);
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

        if (now < mouse.feedCooldownUntilMs) {
            long remSec = Math.max(1L, (mouse.feedCooldownUntilMs - now + 999L) / 1000L);
            DCMessage.sendInfo(player, "This alley mouse is still nibbling its cheese (&#FFFFFF" + remSec + "s&#BAE6FD).");
            return;
        }

        consumeOneCheese(player, cheeseSlot);
        mouse.feedCooldownUntilMs = now + FEED_COOLDOWN_MS;
        mouse.eatingUntilMs = now + 2200L;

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

        ItemStack scrap = buildDoorScrap(link);
        DropOwnershipService.deliverOrDropExclusive(player, mLoc.clone().add(0, 0.4, 0), scrap);

        String doorLabel = formatDoorNumber(link.door().id());
        DCMessage.sendGeneral(player, "The alley mouse nibbled your cheese and dropped a &#C084FCBlack Market Door Scrap &#0CBF93-> &#FFFFFF"
                + doorLabel + " &#0CBF93near &#38BDF8" + link.landmarkHint()
                + " &#0CBF93(&#FFFFFF+4 Street Trust&#0CBF93, total &#FFFFFF" + rec.score + "&#0CBF93).");
        if (after != before) {
            DCMessage.sendInfo(player, "Street Trust standing rose to " + after.hexColor() + after.displayName() + "&#BAE6FD.");
        }
    }

    private ItemStack buildDoorScrap(PortalLink link) {
        PortalPoint door = link.door();
        PortalPoint ship = worldService.getPortalShips().get(door.id());
        int totalDoors = Math.max(1, worldService.getPortalDoors().size());
        String doorLabel = formatDoorNumber(door.id());
        long mins = link.remainingSeconds() / 60L;
        long secs = link.remainingSeconds() % 60L;
        String window = mins > 0 ? mins + "m " + secs + "s" : secs + "s";

        ItemStack scrap = new ItemStack(Material.PAPER, 1);
        ItemMeta meta = scrap.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent("&#C084FCBlack Market Door Scrap"));
            List<Component> lore = new ArrayList<>();
            lore.add(ColorUtil.toItemComponent("&#64748BMouse-Chewed Underworld Note"));
            lore.add(Component.empty());
            lore.add(ColorUtil.toItemComponent("&#BAE6FDAfter nibbling your Aged Swiss Wedge,"));
            lore.add(ColorUtil.toItemComponent("&#BAE6FDan alley mouse dragged this slip from a vent:"));
            lore.add(Component.empty());
            lore.add(ColorUtil.toItemComponent("&#94A3B8• Active Doorway: &#FFFFFF" + doorLabel + " &#64748B(" + totalDoors + " total)"));
            lore.add(ColorUtil.toItemComponent("&#94A3B8• Landmark: &#38BDF8" + link.landmarkHint()));
            lore.add(ColorUtil.toItemComponent("&#94A3B8• Door Coords: &#FACC15X " + (int) Math.floor(door.x())
                    + ", Y " + (int) Math.floor(door.y()) + ", Z " + (int) Math.floor(door.z())));
            if (ship != null) {
                lore.add(ColorUtil.toItemComponent("&#94A3B8• Ship Mooring: &#0CBF93X " + (int) Math.floor(ship.x())
                        + ", Y " + (int) Math.floor(ship.y()) + ", Z " + (int) Math.floor(ship.z())));
            }
            lore.add(ColorUtil.toItemComponent("&#94A3B8• Signal Window: &#55FF55~" + window + " remaining"));
            lore.add(Component.empty());
            lore.add(ColorUtil.toItemComponent("&#38BDF8Right-Click in LowerCity to ping live direction"));
            meta.lore(lore);
            meta.setCustomModelData(SCRAP_CMD);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);

            var pdc = meta.getPersistentDataContainer();
            pdc.set(scrapDoorIdKey, PersistentDataType.STRING, door.id());
            pdc.set(scrapWorldKey, PersistentDataType.STRING, door.world());
            pdc.set(scrapCreatedMsKey, PersistentDataType.LONG, System.currentTimeMillis());
            scrap.setItemMeta(meta);
        }
        return scrap;
    }

    private static String formatDoorNumber(String rawId) {
        if (rawId == null || rawId.isBlank()) return "Unknown Door";
        String digits = rawId.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? rawId : "Door #" + digits;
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
        if (item.getType() == Material.PAPER && meta.hasCustomModelData() && meta.getCustomModelData() == SWISS_CMD) {
            return true;
        }
        return false;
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
