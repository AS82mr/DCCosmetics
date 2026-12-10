package dc.dcessentials.modules.items.listener;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.events.BaseEntityInteractEvent;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.abyssal.AbyssalCrystalService;
import dc.dcessentials.modules.items.model.ItemRegistry;
import io.papermc.paper.event.player.PlayerArmSwingEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Native runtime controller for the Little Room Gravity Gun ({@code gravity_gun}).
 * <p>
 * Supports grabbing and launching mobs, ModelEngine cargo containers ({@code smuggler_container_*}
 * with simulated gravity, floor landing, and wall collisions), and region-permitted world blocks
 * (converted to physics {@link FallingBlock} entities) without requiring MythicCrucible.
 */
public class GravityGunListener implements Listener {

    private static final int CMD_OFF = 13370005;
    private static final int CMD_ON = 13370006;

    private static final double RAYTRACE_RANGE = 16.0;
    private static final double GRAB_DISTANCE = 4.2;
    private static final double HOLD_FORWARD_DIST = 2.45;
    private static final double HOLD_CARGO_DIST = 3.6;
    private static final long DRYFIRE_COOLDOWN_MS = 250L;
    private static final long DROP_LOCKOUT_MS = 260L;
    private static final long RIGHT_CLICK_DEBOUNCE_MS = 90L;
    private static final long LEFT_CLICK_DEBOUNCE_MS = 160L;
    private static final long ATTACK_SUPPRESS_AFTER_LAUNCH_MS = 260L;

    private static final String SOUND_PICKUP = "littleroom_gravity_gun:gravitygun.pickup";
    private static final String SOUND_HOLD_LOOP = "littleroom_gravity_gun:gravitygun.hold_loop";
    private static final String SOUND_LAUNCH = "littleroom_gravity_gun:gravitygun.launch";
    private static final String SOUND_DROP = "littleroom_gravity_gun:gravitygun.drop";
    private static final String SOUND_DRYFIRE = "littleroom_gravity_gun:gravitygun.dryfire";

    private static final class HoldState {
        final UUID targetId;
        final long grabbedAtMs;
        final boolean largeModel;
        long nextLoopSoundMs;

        HoldState(UUID targetId, long grabbedAtMs, boolean largeModel) {
            this.targetId = targetId;
            this.grabbedAtMs = grabbedAtMs;
            this.largeModel = largeModel;
            this.nextLoopSoundMs = grabbedAtMs + 350L;
        }
    }

    /** Tracks thrown velocity-driven entities for airborne collision damage. */
    private static final class ThrownState {
        final UUID holderId;
        final UUID entityId;
        int remainingTicks;

        ThrownState(UUID holderId, UUID entityId, int remainingTicks) {
            this.holderId = holderId;
            this.entityId = entityId;
            this.remainingTicks = remainingTicks;
        }
    }

    /** Full kinematic physics simulation for NoAI entities (such as ModelEngine cargo containers). */
    private static final class PhysicsBody {
        final @Nullable UUID throwerId;
        final UUID entityId;
        final Vector velocity;
        final boolean largeModel;
        int remainingTicks;
        boolean damageActive;

        PhysicsBody(@Nullable UUID throwerId, UUID entityId, Vector velocity, boolean largeModel, int remainingTicks, boolean damageActive) {
            this.throwerId = throwerId;
            this.entityId = entityId;
            this.velocity = velocity;
            this.largeModel = largeModel;
            this.remainingTicks = remainingTicks;
            this.damageActive = damageActive;
        }
    }

    private final ItemRegistry itemRegistry;
    private final Map<UUID, HoldState> activeHolds = new ConcurrentHashMap<>();
    private final Map<UUID, ThrownState> activeThrows = new ConcurrentHashMap<>();
    private final Map<UUID, PhysicsBody> physicsBodies = new ConcurrentHashMap<>();
    private final Map<UUID, Long> dryfireCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> rightDebounce = new ConcurrentHashMap<>();
    private final Map<UUID, Long> leftDebounce = new ConcurrentHashMap<>();

    private @Nullable BukkitTask tickTask;
    private boolean modelEngineBridgeRegistered = false;

    public GravityGunListener(ItemRegistry itemRegistry) {
        this.itemRegistry = itemRegistry;
    }

    public void start() {
        stop();
        if (!modelEngineBridgeRegistered && Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) {
            Bukkit.getPluginManager().registerEvents(new ModelEngineInteractBridge(), DCCosmetics.getInstance());
            modelEngineBridgeRegistered = true;
        }
        this.tickTask = Bukkit.getScheduler().runTaskTimer(DCCosmetics.getInstance(), this::tickAll, 1L, 1L);
    }

    public void stop() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        for (UUID playerId : activeHolds.keySet()) {
            Player p = Bukkit.getPlayer(playerId);
            if (p != null) {
                releaseHold(p, false);
            }
        }
        activeHolds.clear();
        activeThrows.clear();
        physicsBodies.clear();
        dryfireCooldowns.clear();
    }

    public boolean isGravityGun(@Nullable ItemStack item) {
        if (item == null || item.getType() != Material.INK_SAC) return false;
        String id = itemRegistry.getItemId(item);
        if ("gravity_gun".equalsIgnoreCase(id)) return true;

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        int cmd = readModelNumber(meta);
        return cmd == CMD_OFF || cmd == CMD_ON;
    }

    @SuppressWarnings("UnstableApiUsage")
    private int readModelNumber(ItemMeta meta) {
        if (meta.hasCustomModelDataComponent()) {
            List<Float> floats = meta.getCustomModelDataComponent().getFloats();
            if (!floats.isEmpty()) {
                return Math.round(floats.get(0));
            }
        }
        return meta.hasCustomModelData() ? meta.getCustomModelData() : 0;
    }

    @SuppressWarnings("UnstableApiUsage")
    private void setHeldModelState(Player player, boolean active) {
        ItemStack main = player.getInventory().getItemInMainHand();
        if (!isGravityGun(main)) return;
        ItemMeta meta = main.getItemMeta();
        if (meta == null) return;
        int targetCmd = active ? CMD_ON : CMD_OFF;
        if (readModelNumber(meta) == targetCmd) return;

        meta.setCustomModelData(targetCmd);
        CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
        cmd.setFloats(List.of((float) targetCmd));
        meta.setCustomModelDataComponent(cmd);
        main.setItemMeta(meta);
        player.getInventory().setItemInMainHand(main);
    }

    private boolean isRecentlyLaunched(UUID playerId) {
        Long last = leftDebounce.get(playerId);
        return last != null && (System.currentTimeMillis() - last) < ATTACK_SUPPRESS_AFTER_LAUNCH_MS;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action == Action.PHYSICAL) return;

        Player player = event.getPlayer();
        if (!isGravityGun(player.getInventory().getItemInMainHand())) return;

        event.setCancelled(true);
        if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            handleRightClick(player, null);
        } else if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            handleLeftClick(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        if (!isGravityGun(player.getInventory().getItemInMainHand())) return;

        event.setCancelled(true);
        handleRightClick(player, event.getRightClicked());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPreAttackEntity(PrePlayerAttackEntityEvent event) {
        Player player = event.getPlayer();
        if (!isGravityGun(player.getInventory().getItemInMainHand())) return;
        if (activeHolds.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
            handleLeftClick(player);
        } else if (isRecentlyLaunched(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        if (!isGravityGun(player.getInventory().getItemInMainHand())) return;

        if (activeHolds.containsKey(player.getUniqueId())) {
            event.setCancelled(true);
            handleLeftClick(player);
        } else if (isRecentlyLaunched(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArmSwing(PlayerArmSwingEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        HoldState hold = activeHolds.get(player.getUniqueId());
        if (hold == null) return;
        if (!isGravityGun(player.getInventory().getItemInMainHand())) return;

        long now = System.currentTimeMillis();
        if ((now - hold.grabbedAtMs) < 160L) return;
        Long lastRight = rightDebounce.get(player.getUniqueId());
        if (lastRight != null && (now - lastRight) < 160L) return;

        handleLeftClick(player);
    }

    private final class ModelEngineInteractBridge implements Listener {
        @EventHandler(priority = EventPriority.LOWEST)
        public void onBaseInteract(BaseEntityInteractEvent event) {
            if (event.getSlot() != EquipmentSlot.HAND) return;
            Player player = event.getPlayer();
            if (player == null || !isGravityGun(player.getInventory().getItemInMainHand())) return;

            if (event.getAction() == BaseEntityInteractEvent.Action.ATTACK) {
                if (activeHolds.containsKey(player.getUniqueId())) {
                    handleLeftClick(player);
                }
                return;
            }

            if (event.getAction() == BaseEntityInteractEvent.Action.INTERACT
                    || event.getAction() == BaseEntityInteractEvent.Action.INTERACT_ON) {
                Entity direct = null;
                if (event.getBaseEntity() != null) {
                    direct = Bukkit.getEntity(event.getBaseEntity().getUUID());
                }
                handleRightClick(player, direct);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemHeldChange(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        ItemStack oldItem = player.getInventory().getItem(event.getPreviousSlot());
        ItemStack newItem = player.getInventory().getItem(event.getNewSlot());
        if (isGravityGun(oldItem)) {
            releaseHold(player, true);
            setSlotModelOff(player, event.getPreviousSlot());
        }
        if (isGravityGun(newItem)) {
            Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> setHeldModelState(player, false));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (isGravityGun(event.getMainHandItem()) || isGravityGun(event.getOffHandItem())) {
            releaseHold(player, true);
            Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> setHeldModelState(player, false));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDrop(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        ItemStack dropped = event.getItemDrop().getItemStack();
        if (isGravityGun(dropped)) {
            rightDebounce.put(player.getUniqueId(), System.currentTimeMillis());
            releaseHold(player, false);
            resetItemModelOff(dropped);
            event.getItemDrop().setItemStack(dropped);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && activeHolds.containsKey(player.getUniqueId())) {
            Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
                if (!isGravityGun(player.getInventory().getItemInMainHand())) {
                    releaseHold(player, true);
                }
            });
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        releaseHold(event.getPlayer(), false);
        rightDebounce.remove(event.getPlayer().getUniqueId());
        leftDebounce.remove(event.getPlayer().getUniqueId());
        dryfireCooldowns.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        releaseHold(event.getEntity(), false);
    }

    private void setSlotModelOff(Player player, int slot) {
        ItemStack stack = player.getInventory().getItem(slot);
        if (!isGravityGun(stack)) return;
        resetItemModelOff(stack);
        player.getInventory().setItem(slot, stack);
    }

    @SuppressWarnings("UnstableApiUsage")
    private void resetItemModelOff(ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return;
        if (readModelNumber(meta) == CMD_OFF) return;
        meta.setCustomModelData(CMD_OFF);
        CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
        cmd.setFloats(List.of((float) CMD_OFF));
        meta.setCustomModelDataComponent(cmd);
        stack.setItemMeta(meta);
    }

    private void handleRightClick(Player player, @Nullable Entity directTarget) {
        long now = System.currentTimeMillis();
        Long lastClick = rightDebounce.get(player.getUniqueId());
        if (lastClick != null && (now - lastClick) < RIGHT_CLICK_DEBOUNCE_MS) {
            return;
        }
        rightDebounce.put(player.getUniqueId(), now);

        HoldState currentHold = activeHolds.get(player.getUniqueId());
        if (currentHold != null) {
            if ((now - currentHold.grabbedAtMs) >= DROP_LOCKOUT_MS) {
                releaseHold(player, true);
            }
            return;
        }

        Entity target = (directTarget != null && isValidTarget(player, directTarget))
                ? directTarget
                : raytraceTarget(player, RAYTRACE_RANGE);

        // If no entity matched, try plucking a non-protected solid block into a physics FallingBlock
        if (target == null) {
            RayTraceResult blockHit = player.rayTraceBlocks(RAYTRACE_RANGE, FluidCollisionMode.NEVER);
            if (blockHit != null && blockHit.getHitBlock() != null) {
                Block block = blockHit.getHitBlock();
                if (canGrabBlock(player, block)) {
                    BlockData data = block.getBlockData().clone();
                    Location spawnLoc = block.getLocation().add(0.5, 0.08, 0.5);
                    block.setType(Material.AIR, true);
                    FallingBlock fb = block.getWorld().spawnFallingBlock(spawnLoc, data);
                    fb.setDropItem(player.getGameMode() != GameMode.CREATIVE);
                    fb.setHurtEntities(true);
                    fb.setDamagePerBlock(2.0f);
                    fb.setMaxDamage(14);
                    target = fb;
                }
            }
        }

        if (target == null) {
            playDryfire(player, now);
            return;
        }

        double dist = target.getLocation().distance(player.getEyeLocation());
        if (dist <= GRAB_DISTANCE) {
            grabEntity(player, target, now);
            return;
        }

        // Pull target from 4.2m..16m toward the player
        final Entity pullTarget = target;
        physicsBodies.remove(pullTarget.getUniqueId());
        if (pullTarget instanceof FallingBlock fb) {
            fb.setGravity(true);
        }
        playDryfire(player, now);
        new BukkitRunnable() {
            int pulses = 0;

            @Override
            public void run() {
                pulses++;
                if (pulses > 6 || !player.isOnline() || !pullTarget.isValid() || pullTarget.isDead()
                        || !isGravityGun(player.getInventory().getItemInMainHand())
                        || activeHolds.containsKey(player.getUniqueId())) {
                    if (isNoAiEntity(pullTarget) && pullTarget.isValid() && !activeHolds.containsKey(player.getUniqueId())) {
                        physicsBodies.put(pullTarget.getUniqueId(), new PhysicsBody(null, pullTarget.getUniqueId(),
                                new Vector(0, -0.05, 0), isModeledEntity(pullTarget), 240, false));
                    }
                    cancel();
                    return;
                }
                Vector pull = player.getEyeLocation().toVector().subtract(pullTarget.getLocation().toVector());
                double len = pull.length();
                if (len <= GRAB_DISTANCE) {
                    grabEntity(player, pullTarget, System.currentTimeMillis());
                    cancel();
                    return;
                }
                pull.normalize().multiply(0.95);
                if (pull.getY() < 0.14) pull.setY(0.14);
                moveEntitySmooth(pullTarget, pull);
                pullTarget.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, pullTarget.getLocation().add(0, 0.6, 0), 4, 0.2, 0.2, 0.2, 0.02);
            }
        }.runTaskTimer(DCCosmetics.getInstance(), 0L, 1L);
    }

    private void playDryfire(Player player, long now) {
        Long last = dryfireCooldowns.get(player.getUniqueId());
        if (last != null && (now - last) < DRYFIRE_COOLDOWN_MS) return;
        dryfireCooldowns.put(player.getUniqueId(), now);
        player.getWorld().playSound(player.getLocation(), SOUND_DRYFIRE, SoundCategory.PLAYERS, 1.0f, 1.0f);
    }

    private void grabEntity(Player player, Entity target, long now) {
        physicsBodies.remove(target.getUniqueId());
        activeThrows.remove(target.getUniqueId());
        boolean largeModel = isModeledEntity(target);
        if (target instanceof FallingBlock fb) {
            fb.setGravity(false);
            fb.setVelocity(new Vector(0, 0, 0));
        }
        activeHolds.put(player.getUniqueId(), new HoldState(target.getUniqueId(), now, largeModel));
        setHeldModelState(player, true);
        player.getWorld().playSound(player.getLocation(), SOUND_PICKUP, SoundCategory.PLAYERS, 1.0f, 1.0f);
        target.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, target.getLocation().add(0, 0.7, 0), 10, 0.3, 0.3, 0.3, 0.04);
        player.sendActionBar(ColorUtil.toComponent("&#FACC15⚡ Gravity Lock Engaged &8• &#BAE6FDLeft-Click to launch &8| &#BAE6FDRight-Click to drop"));
    }

    private void releaseHold(Player player, boolean playDropSound) {
        HoldState removed = activeHolds.remove(player.getUniqueId());
        setHeldModelState(player, false);
        player.stopSound(SOUND_HOLD_LOOP, SoundCategory.PLAYERS);
        player.stopSound(SOUND_PICKUP, SoundCategory.PLAYERS);
        if (removed != null) {
            Entity held = Bukkit.getEntity(removed.targetId);
            if (held != null && held.isValid()) {
                if (held instanceof FallingBlock fb) {
                    fb.setGravity(true);
                } else if (isNoAiEntity(held)) {
                    // Apply real gravity & landing physics to NoAI cargo containers on drop
                    physicsBodies.put(held.getUniqueId(), new PhysicsBody(null, held.getUniqueId(),
                            new Vector(0, -0.06, 0), removed.largeModel, 300, false));
                }
                held.setFallDistance(0f);
            }
            if (playDropSound && player.isOnline()) {
                player.getWorld().playSound(player.getLocation(), SOUND_DROP, SoundCategory.PLAYERS, 1.0f, 1.0f);
            }
        }
    }

    private void handleLeftClick(Player player) {
        HoldState hold = activeHolds.get(player.getUniqueId());
        if (hold == null) return;

        long now = System.currentTimeMillis();
        Long last = leftDebounce.get(player.getUniqueId());
        if (last != null && (now - last) < LEFT_CLICK_DEBOUNCE_MS) return;
        leftDebounce.put(player.getUniqueId(), now);

        Entity target = Bukkit.getEntity(hold.targetId);
        activeHolds.remove(player.getUniqueId());
        setHeldModelState(player, false);
        player.stopSound(SOUND_HOLD_LOOP, SoundCategory.PLAYERS);
        player.getWorld().playSound(player.getLocation(), SOUND_LAUNCH, SoundCategory.PLAYERS, 1.0f, 1.0f);

        if (target == null || !target.isValid() || target.isDead()) {
            return;
        }

        if (target instanceof FallingBlock fb) {
            fb.setGravity(true);
            fb.setHurtEntities(true);
        }

        Vector dir = player.getEyeLocation().getDirection().normalize();
        Location flashLoc = target.getLocation().add(0, Math.max(0.5, target.getHeight() * 0.5), 0);
        try {
            target.getWorld().spawnParticle(Particle.FLASH, flashLoc, 1, 0, 0, 0, 0, Color.fromRGB(255, 205, 90));
            target.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, flashLoc, 14, 0.25, 0.25, 0.25, 0.08);
        } catch (Throwable ignored) {}

        // Strong forward + upward arc so targets soar cleanly rather than slamming into the floor at your feet
        double upVy = Math.max(0.45, dir.getY() * 1.45 + 0.45);
        final Vector launchVel = new Vector(dir.getX() * 2.05, upVy, dir.getZ() * 2.05);
        target.setFallDistance(0f);

        if (isNoAiEntity(target)) {
            physicsBodies.put(target.getUniqueId(), new PhysicsBody(
                    player.getUniqueId(),
                    target.getUniqueId(),
                    launchVel.clone(),
                    hold.largeModel,
                    300,
                    true
            ));
        } else {
            // Slight lift if sitting flush on ground before applying velocity
            Location loc = target.getLocation();
            if (loc.clone().add(0, -0.1, 0).getBlock().getType().isSolid()) {
                target.teleport(loc.clone().add(0, 0.22, 0));
            }
            target.setVelocity(launchVel);
            // Re-affirm impulse 1 tick later so melee/AI frames never swallow the throw
            final Entity launched = target;
            Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
                if (launched.isValid() && !launched.isDead() && !activeHolds.containsKey(player.getUniqueId())) {
                    launched.setVelocity(launchVel);
                }
            });
            activeThrows.put(target.getUniqueId(), new ThrownState(player.getUniqueId(), target.getUniqueId(), 40));
        }

        if (DCCosmetics.getInstance() != null && DCCosmetics.getInstance().getStoryDialogueRouter() != null) {
            DCCosmetics.getInstance().getStoryDialogueRouter().recordObjectiveProgress(
                    player, dc.dcessentials.modules.npc.model.StageActionType.PORT_GRAVITY_HEIST, "gravity_gun", 1);
        }
    }

    private boolean isModeledEntity(Entity entity) {
        if (!Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) return false;
        try {
            return ModelEngineAPI.getModeledEntity(entity) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isNoAiEntity(Entity entity) {
        return entity instanceof LivingEntity le && !le.hasAI();
    }

    private void moveEntitySmooth(Entity target, Vector stepOrVel) {
        if (!isNoAiEntity(target) && !(target instanceof FallingBlock fb && !fb.hasGravity())) {
            target.setVelocity(stepOrVel);
            return;
        }
        Location cur = target.getLocation();
        Location next = cur.clone().add(stepOrVel);
        if (next.getBlock().getType().isSolid()) {
            next = cur.clone().add(0, Math.max(0.05, stepOrVel.getY()), 0);
        }
        next.setYaw(cur.getYaw());
        next.setPitch(cur.getPitch());
        target.teleport(next);
    }

    private void tickAll() {
        long now = System.currentTimeMillis();

        // 1. Maintain suspended targets in front of active Gravity Gun holders
        Iterator<Map.Entry<UUID, HoldState>> holdIt = activeHolds.entrySet().iterator();
        while (holdIt.hasNext()) {
            Map.Entry<UUID, HoldState> entry = holdIt.next();
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline() || player.isDead()
                    || !isGravityGun(player.getInventory().getItemInMainHand())) {
                if (player != null) {
                    player.stopSound(SOUND_HOLD_LOOP, SoundCategory.PLAYERS);
                    setHeldModelState(player, false);
                }
                holdIt.remove();
                continue;
            }

            HoldState hold = entry.getValue();
            Entity target = Bukkit.getEntity(hold.targetId);
            if (target == null || !target.isValid() || target.isDead() || target.getWorld() != player.getWorld()) {
                player.stopSound(SOUND_HOLD_LOOP, SoundCategory.PLAYERS);
                setHeldModelState(player, false);
                holdIt.remove();
                continue;
            }

            if (target instanceof FallingBlock fb) {
                fb.setGravity(false);
                fb.setTicksLived(1);
            }

            Location eye = player.getEyeLocation();
            double forward = hold.largeModel ? HOLD_CARGO_DIST : HOLD_FORWARD_DIST;
            Location anchor = eye.clone().add(eye.getDirection().normalize().multiply(forward))
                    .add(0, hold.largeModel ? -0.75 : -0.35, 0);
            if (target instanceof FallingBlock || hold.largeModel) {
                double minY = player.getLocation().getY() + 0.35;
                if (anchor.getY() < minY) anchor.setY(minY);
            }

            Vector delta = anchor.toVector().subtract(target.getLocation().toVector());
            if (delta.lengthSquared() > 81.0) {
                if (target instanceof FallingBlock fb) fb.setGravity(true);
                else if (isNoAiEntity(target)) {
                    physicsBodies.put(target.getUniqueId(), new PhysicsBody(null, target.getUniqueId(),
                            new Vector(0, -0.06, 0), hold.largeModel, 300, false));
                }
                player.stopSound(SOUND_HOLD_LOOP, SoundCategory.PLAYERS);
                setHeldModelState(player, false);
                holdIt.remove();
                continue;
            }

            Vector vel = delta.multiply(0.55);
            if (vel.lengthSquared() > 1.8) {
                vel.normalize().multiply(1.34);
            }
            moveEntitySmooth(target, vel);
            target.setFallDistance(0f);

            if (now >= hold.nextLoopSoundMs) {
                hold.nextLoopSoundMs = now + 2450L;
                player.getWorld().playSound(player.getLocation(), SOUND_HOLD_LOOP, SoundCategory.PLAYERS, 0.85f, 1.0f);
            }
        }

        // 2. Simulate real gravity, wall/floor collisions, and mob impact for NoAI entities (cargo containers)
        Iterator<Map.Entry<UUID, PhysicsBody>> physIt = physicsBodies.entrySet().iterator();
        while (physIt.hasNext()) {
            PhysicsBody body = physIt.next().getValue();
            body.remainingTicks--;
            Entity ent = Bukkit.getEntity(body.entityId);
            if (body.remainingTicks <= 0 || ent == null || !ent.isValid() || ent.isDead()) {
                physIt.remove();
                continue;
            }

            // Gravity acceleration (-0.08 blocks/tick^2 matching Minecraft entities)
            body.velocity.setY(Math.max(-1.6, body.velocity.getY() - 0.08));

            Location loc = ent.getLocation().clone();
            World world = loc.getWorld();
            double speed = body.velocity.length();
            int steps = Math.max(1, (int) Math.ceil(speed / 0.32));
            double dx = body.velocity.getX() / steps;
            double dy = body.velocity.getY() / steps;
            double dz = body.velocity.getZ() / steps;

            boolean landed = false;
            double checkY1 = body.largeModel ? 0.65 : 0.25;
            double checkY2 = body.largeModel ? 1.45 : 0.55;

            for (int s = 0; s < steps; s++) {
                // Horizontal wall check at chest/mid height (so floor doesn't block forward throw)
                Location nextX = loc.clone().add(dx, 0, 0);
                if (isSolidAt(world, nextX.getX(), nextX.getY() + checkY1, nextX.getZ())
                        || isSolidAt(world, nextX.getX(), nextX.getY() + checkY2, nextX.getZ())) {
                    dx = 0;
                    body.velocity.setX(-body.velocity.getX() * 0.28);
                    body.velocity.setZ(body.velocity.getZ() * 0.65);
                } else {
                    loc.setX(nextX.getX());
                }

                Location nextZ = loc.clone().add(0, 0, dz);
                if (isSolidAt(world, nextZ.getX(), nextZ.getY() + checkY1, nextZ.getZ())
                        || isSolidAt(world, nextZ.getX(), nextZ.getY() + checkY2, nextZ.getZ())) {
                    dz = 0;
                    body.velocity.setZ(-body.velocity.getZ() * 0.28);
                    body.velocity.setX(body.velocity.getX() * 0.65);
                } else {
                    loc.setZ(nextZ.getZ());
                }

                // Vertical floor / ceiling collision
                if (dy < 0) {
                    double nextY = loc.getY() + dy;
                    Block feetBlock = world.getBlockAt(loc.getBlockX(), (int) Math.floor(nextY), loc.getBlockZ());
                    if (!feetBlock.isPassable() && !feetBlock.isLiquid()) {
                        double topY = Math.max(feetBlock.getY(), feetBlock.getBoundingBox().getMaxY());
                        if (nextY <= topY + 0.05) {
                            loc.setY(topY);
                            if (body.velocity.getY() < -0.45) {
                                world.playSound(loc, Sound.BLOCK_IRON_TRAPDOOR_CLOSE, SoundCategory.BLOCKS, 0.85f, 0.72f);
                                world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, loc.clone().add(0, 0.2, 0), 6, 0.4, 0.1, 0.4, 0.02);
                            }
                            body.velocity.setY(0.0);
                            body.velocity.setX(body.velocity.getX() * 0.68);
                            body.velocity.setZ(body.velocity.getZ() * 0.68);
                            dy = 0;
                            landed = true;
                        } else {
                            loc.setY(nextY);
                        }
                    } else {
                        loc.setY(nextY);
                    }
                } else if (dy > 0) {
                    double headY = loc.getY() + dy + (body.largeModel ? 1.8 : 0.7);
                    if (isSolidAt(world, loc.getX(), headY, loc.getZ())) {
                        dy = 0;
                        body.velocity.setY(0.0);
                    } else {
                        loc.setY(loc.getY() + dy);
                    }
                }

                // Kinetic collision damage on mobs hit by thrown cargo
                if (body.damageActive && body.velocity.lengthSquared() > 0.20) {
                    Player holder = body.throwerId != null ? Bukkit.getPlayer(body.throwerId) : null;
                    double hitRange = body.largeModel ? 1.55 : 1.0;
                    for (Entity nearby : world.getNearbyEntities(loc.clone().add(0, 0.8, 0), hitRange, 1.2, hitRange)) {
                        if (!(nearby instanceof LivingEntity living) || nearby.equals(ent)) continue;
                        if (holder != null && nearby.equals(holder)) continue;
                        if (!isValidTarget(holder, nearby)) continue;

                        world.spawnParticle(Particle.CRIT, nearby.getLocation().add(0, 1.0, 0), 14, 0.3, 0.3, 0.3, 0.12);
                        if (holder != null) {
                            living.damage(body.largeModel ? 4.0 : 2.0, holder);
                        } else {
                            living.damage(body.largeModel ? 4.0 : 2.0);
                        }
                        Vector kb = body.velocity.clone().setY(0.38);
                        if (kb.lengthSquared() > 0.01) {
                            kb.normalize().multiply(0.95).setY(0.38);
                            living.setVelocity(kb);
                        }
                        body.damageActive = false;
                        break;
                    }
                }
            }

            ent.teleport(loc);
            ent.setFallDistance(0f);

            double horizSq = body.velocity.getX() * body.velocity.getX() + body.velocity.getZ() * body.velocity.getZ();
            if (landed && horizSq < 0.0025) {
                physIt.remove();
            }
        }

        // 3. Track normal velocity-thrown entities for impact damage
        Iterator<Map.Entry<UUID, ThrownState>> throwIt = activeThrows.entrySet().iterator();
        while (throwIt.hasNext()) {
            ThrownState ts = throwIt.next().getValue();
            ts.remainingTicks--;
            Entity thrown = Bukkit.getEntity(ts.entityId);
            if (ts.remainingTicks <= 0 || thrown == null || !thrown.isValid() || thrown.isDead()) {
                throwIt.remove();
                continue;
            }
            if (thrown.getVelocity().length() < 0.45) continue;

            Player holder = Bukkit.getPlayer(ts.holderId);
            for (Entity nearby : thrown.getNearbyEntities(1.15, 1.15, 1.15)) {
                if (!(nearby instanceof LivingEntity living) || nearby.equals(thrown)) continue;
                if (holder != null && nearby.equals(holder)) continue;
                if (!isValidTarget(holder, nearby)) continue;

                thrown.getWorld().spawnParticle(Particle.CRIT, nearby.getLocation().add(0, 1.0, 0), 12, 0.25, 0.25, 0.25, 0.1);
                if (holder != null) {
                    living.damage(2.0, holder);
                } else {
                    living.damage(2.0);
                }
                Vector kb = thrown.getVelocity().clone().setY(0.35);
                if (kb.lengthSquared() > 0.01) {
                    kb.normalize().multiply(0.9).setY(0.35);
                    living.setVelocity(kb);
                }
                throwIt.remove();
                break;
            }
        }
    }

    private boolean isSolidAt(World world, double x, double y, double z) {
        Block b = world.getBlockAt((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
        return !b.isPassable() && !b.isLiquid();
    }

    private @Nullable Entity raytraceTarget(Player player, double maxDist) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();

        RayTraceResult directHit = player.getWorld().rayTraceEntities(
                eye,
                dir,
                maxDist,
                0.85,
                entity -> isValidTarget(player, entity)
        );
        Entity best = directHit != null ? directHit.getHitEntity() : null;
        double bestDistSq = best != null ? best.getLocation().distanceSquared(eye) : Double.MAX_VALUE;

        // Also ray-box check ModelEngine entities (e.g. shipping_container_* around tiny Silverfish base entity)
        if (Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) {
            Location mid = eye.clone().add(dir.clone().multiply(maxDist * 0.5));
            double r = maxDist * 0.6 + 2.5;
            for (Entity e : player.getWorld().getNearbyEntities(mid, r, r, r)) {
                if (!isValidTarget(player, e) || !isModeledEntity(e)) continue;
                BoundingBox box = BoundingBox.of(e.getLocation().add(0, 1.0, 0), 1.65, 1.35, 1.65);
                RayTraceResult boxHit = box.rayTrace(eye.toVector(), dir, maxDist);
                if (boxHit != null) {
                    double dSq = boxHit.getHitPosition().distanceSquared(eye.toVector());
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        best = e;
                    }
                }
            }
        }
        return best;
    }

    private boolean isValidTarget(@Nullable Player holder, Entity entity) {
        if (entity == null || !entity.isValid() || entity.isDead()) return false;
        if (holder != null && entity.equals(holder)) return false;

        if (entity instanceof ArmorStand || entity instanceof Display || entity instanceof Interaction) {
            return false;
        }
        if (entity.hasMetadata("NPC") || entity.hasMetadata("shopkeeper")) {
            return false;
        }
        if (entity.getPersistentDataContainer().has(AbyssalCrystalService.ORIENTED_KEY, PersistentDataType.BYTE)) {
            return false;
        }
        for (NamespacedKey k : entity.getPersistentDataContainer().getKeys()) {
            String keyStr = k.toString().toLowerCase();
            if (keyStr.contains("crystal") || keyStr.contains("npc") || keyStr.contains("furniture")
                    || keyStr.contains("casino") || keyStr.contains("mirror")) {
                return false;
            }
        }

        if (entity instanceof Player targetPlayer) {
            if (targetPlayer.getGameMode() == GameMode.SPECTATOR || targetPlayer.getGameMode() == GameMode.CREATIVE) {
                return false;
            }
            if (!canPvpAt(targetPlayer.getLocation())) {
                return false;
            }
        }

        if (!(entity instanceof LivingEntity) && !(entity instanceof FallingBlock)
                && !(entity instanceof Minecart) && !(entity instanceof Boat)) {
            return false;
        }

        return !entity.isInvulnerable();
    }

    private boolean canGrabBlock(Player player, Block block) {
        Material mat = block.getType();
        if (mat.isAir() || block.isLiquid()) return false;
        if (mat.getHardness() < 0) return false;
        if (mat == Material.SPAWNER || mat == Material.TRIAL_SPAWNER || mat == Material.VAULT
                || mat == Material.NETHER_PORTAL || mat == Material.END_PORTAL
                || mat == Material.END_GATEWAY || mat == Material.BUDDING_AMETHYST) {
            return false;
        }
        if (block.getState(false) instanceof TileState || block.getState(false) instanceof InventoryHolder) {
            return false;
        }

        var abyssalMgr = DCCosmetics.getInstance().getAbyssalManager();
        if (abyssalMgr != null && abyssalMgr.getConfig().isInAbyssalDimension(block.getLocation())) {
            return false;
        }

        if (Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) {
            try {
                LocalPlayer lp = WorldGuardPlugin.inst().wrapPlayer(player);
                boolean bypass = player.isOp() || WorldGuard.getInstance().getPlatform().getSessionManager().hasBypass(lp, lp.getWorld());
                if (!bypass) {
                    RegionQuery query = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery();
                    if (!query.testBuild(BukkitAdapter.adapt(block.getLocation()), lp, Flags.BUILD)) {
                        return false;
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (Bukkit.getPluginManager().isPluginEnabled("GriefPrevention")) {
            try {
                Class<?> gpCls = Class.forName("me.ryanhamshire.GriefPrevention.GriefPrevention");
                Field instField = gpCls.getField("instance");
                Object gp = instField.get(null);
                if (gp != null) {
                    Method allowBreak = gpCls.getMethod("allowBreak", Player.class, Block.class, Location.class);
                    Object denyReason = allowBreak.invoke(gp, player, block, block.getLocation());
                    if (denyReason != null) {
                        return false;
                    }
                }
            } catch (Throwable ignored) {}
        }
        return true;
    }

    private boolean canPvpAt(Location loc) {
        World w = loc.getWorld();
        if (w == null) return false;
        if (!w.getPVP()) return false;
        if (!Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) return true;
        try {
            RegionQuery query = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery();
            ApplicableRegionSet set = query.getApplicableRegions(BukkitAdapter.adapt(loc));
            return set.testState(null, Flags.PVP);
        } catch (Throwable ignored) {
            return true;
        }
    }
}
