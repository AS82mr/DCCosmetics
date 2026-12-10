package dc.dcessentials.modules.abyssal;

import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.DropOwnershipService;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.IngredientPurity;
import dc.dcessentials.modules.items.model.ItemRegistry;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Husk;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages Abyssal Sunken Town Dormant Junk-Bots spawning around Y 34-35:
 * <ul>
 *     <li>Uses LittleRoom's {@code junkbot} ModelEngine blueprint + subtle vanilla copper/crafter mechanical audio.</li>
 *     <li>Spawns powered-down (dormant, AI off) in 3-4 bot clusters across street level (Y 34-35).</li>
 *     <li>Powering up only triggers when attacked repeatedly (2 hits) or when an already active unit takes aggro — waking 3-4 nearby units together!</li>
 *     <li>Drops Abyssal Refiner crafting essentials directly into inventory or owner-locked for 3 minutes via {@link DropOwnershipService}.</li>
 * </ul>
 */
public class AbyssalJunkBotService implements Listener {

    public static final NamespacedKey JUNKBOT_KEY = new NamespacedKey("dcessentials", "abyssal_junkbot");
    public static final String MODEL_ID = "junkbot";

    private static final int MIN_SPAWN_Y = 34;
    private static final int MAX_SPAWN_Y = 35;
    private static final int TARGET_TOWN_CLUSTERS = 4;
    private static final int MAX_ACTIVE_BOTS = 16;
    private static final double CLUSTER_AGGRO_RADIUS = 18.0;
    private static final int MAX_CLUSTER_WAKE_SIZE = 4;
    private static final long REPOPULATE_COOLDOWN_MS = 60_000L;

    private static final class BotState {
        final UUID entityUuid;
        final Location homeLoc;
        boolean awake = false;
        boolean dying = false;
        int wakeHits = 0;
        long lastWakeHitMs = 0L;
        @Nullable UUID targetUuid;
        long lastCombatMs = 0L;
        long nextAttackAnimMs = 0L;
        long nextGlitchMs = 0L;

        BotState(UUID entityUuid, Location homeLoc) {
            this.entityUuid = entityUuid;
            this.homeLoc = homeLoc.clone();
        }
    }

    private final DCCosmetics plugin;
    private final AbyssalConfig config;
    private final Map<UUID, BotState> bots = new ConcurrentHashMap<>();
    private final List<Location> cachedStreetSpots = new ArrayList<>();

    private BukkitTask aiTask;
    private BukkitTask populationTask;
    private long lastPopulateMs = 0L;
    private int tickCounter = 0;

    public AbyssalJunkBotService(DCCosmetics plugin, AbyssalConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public static boolean isJunkBot(@Nullable Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(JUNKBOT_KEY, PersistentDataType.BYTE);
    }

    public boolean isBlueprintLoaded() {
        return AbyssalModelBridge.hasBlueprint(MODEL_ID);
    }

    public void start() {
        stop();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        // Re-register after all startup plugins finish enabling so our HIGHEST un-canceller stays last
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!plugin.isEnabled()) return;
            org.bukkit.event.HandlerList.unregisterAll(this);
            Bukkit.getPluginManager().registerEvents(this, plugin);
        }, 40L);
        aiTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickBots, 12L, 10L);
        populationTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAutoPopulate, 60L, 100L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            adoptExistingLoadedBots();
            populateTownClustersIfNeeded(false);
        }, 45L);
    }

    public void stop() {
        org.bukkit.event.HandlerList.unregisterAll(this);
        if (aiTask != null) {
            aiTask.cancel();
            aiTask = null;
        }
        if (populationTask != null) {
            populationTask.cancel();
            populationTask = null;
        }
        clearAllBots();
    }

    public int clearAllBots() {
        int removed = 0;
        for (UUID uid : new ArrayList<>(bots.keySet())) {
            Entity ent = Bukkit.getEntity(uid);
            if (ent != null) {
                AbyssalModelBridge.detachCrystalModel(ent);
                ent.remove();
                removed++;
            }
        }
        bots.clear();

        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w != null) {
            for (Entity ent : new ArrayList<>(w.getEntities())) {
                if (isJunkBot(ent)) {
                    AbyssalModelBridge.detachCrystalModel(ent);
                    ent.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    public int getActiveCount() {
        bots.entrySet().removeIf(e -> {
            Entity ent = Bukkit.getEntity(e.getKey());
            return ent == null || !ent.isValid() || ent.isDead();
        });
        return bots.size();
    }

    public int getAwakeCount() {
        int count = 0;
        for (BotState st : bots.values()) {
            if (st.awake && !st.dying) count++;
        }
        return count;
    }

    /**
     * Spawns a small cluster of {@code count} dormant Junk-Bots right around {@code center}
     * snapped to safe floor spots (used by both admin commands and auto town spawning).
     */
    public int spawnClusterNear(Location center, int count) {
        if (center == null || center.getWorld() == null) return 0;
        int spawned = 0;
        List<Location> used = new ArrayList<>();
        int attempts = Math.max(24, count * 10);

        for (int i = 0; i < attempts && spawned < count; i++) {
            double ang = ThreadLocalRandom.current().nextDouble(Math.PI * 2.0);
            double dist = spawned == 0 ? 0.4 : ThreadLocalRandom.current().nextDouble(1.8, 5.2);
            int bx = (int) Math.floor(center.getX() + Math.cos(ang) * dist);
            int bz = (int) Math.floor(center.getZ() + Math.sin(ang) * dist);
            Location floor = findWalkableFloorAtColumn(center.getWorld(), bx, bz,
                    (int) Math.floor(center.getY()) - 2, (int) Math.floor(center.getY()) + 2);
            if (floor == null) continue;
            if (isTooCloseToList(floor, used, 1.75) || isNearBot(floor, 1.6)) continue;

            if (spawnSingleDormantBot(floor) != null) {
                used.add(floor);
                spawned++;
            }
        }
        if (spawned == 0 && count > 0) {
            Location direct = center.getBlock().getLocation().add(0.5, 0.0, 0.5);
            if (spawnSingleDormantBot(direct) != null) {
                spawned = 1;
            }
        }
        return spawned;
    }

    public int populateTownClustersIfNeeded(boolean force) {
        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w == null) return 0;

        long now = System.currentTimeMillis();
        if (!force && (now - lastPopulateMs) < REPOPULATE_COOLDOWN_MS) {
            return 0;
        }
        int cur = getActiveCount();
        if (!force && cur >= MAX_ACTIVE_BOTS) return 0;
        if (cachedStreetSpots.isEmpty()) {
            scanTownStreetFloors(w);
        }
        if (cachedStreetSpots.isEmpty()) return 0;

        lastPopulateMs = now;
        List<Location> pool = new ArrayList<>(cachedStreetSpots);
        Collections.shuffle(pool);

        int spawnedTotal = 0;
        int clusterCount = 0;
        for (Location anchor : pool) {
            if (getActiveCount() >= MAX_ACTIVE_BOTS || clusterCount >= TARGET_TOWN_CLUSTERS) break;
            if (!anchor.getChunk().isLoaded()) continue;
            if (isNearBot(anchor, 15.0)) continue;

            int groupSize = ThreadLocalRandom.current().nextInt(3, 5); // 3-4 bots per cluster
            groupSize = Math.min(groupSize, MAX_ACTIVE_BOTS - getActiveCount());
            int made = spawnClusterNear(anchor, groupSize);
            if (made > 0) {
                spawnedTotal += made;
                clusterCount++;
            }
        }
        return spawnedTotal;
    }

    public @Nullable Husk spawnSingleDormantBot(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        Location spawnAt = loc.clone();
        spawnAt.getChunk().load();
        if (spawnAt.getWorld().getDifficulty() == Difficulty.PEACEFUL) {
            plugin.getLogger().warning("[AbyssalJunkBot] Cannot spawn Husk while world '" + spawnAt.getWorld().getName() + "' is PEACEFUL; forcing NORMAL.");
            spawnAt.getWorld().setDifficulty(Difficulty.NORMAL);
        }
        spawnAt.setYaw((float) ThreadLocalRandom.current().nextDouble(-180.0, 180.0));
        spawnAt.setPitch(0.0f);

        // Temporarily append a tail HIGHEST listener so it always executes after WorldGuard / Lands / My_Worlds / etc.
        Listener tailBypass = new Listener() {
            @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
            public void onTempSpawn(CreatureSpawnEvent event) {
                if (isJunkBot(event.getEntity())) {
                    event.setCancelled(false);
                }
            }
        };
        Bukkit.getPluginManager().registerEvents(tailBypass, plugin);
        Husk husk;
        try {
            husk = spawnAt.getWorld().spawn(spawnAt, Husk.class, mob -> {
                mob.setPersistent(false);
                mob.setRemoveWhenFarAway(false);
                mob.setCanPickupItems(false);
                mob.setSilent(true);
                mob.setAdult();
                mob.setAI(false);
                mob.setCollidable(true);
                mob.customName(ColorUtil.toItemComponent("&8[&7⚡ Off&8] &7Dormant Junk-Bot"));
                mob.setCustomNameVisible(false);

                AttributeInstance maxHp = mob.getAttribute(Attribute.MAX_HEALTH);
                if (maxHp != null) maxHp.setBaseValue(55.0);
                mob.setHealth(55.0);

                AttributeInstance atk = mob.getAttribute(Attribute.ATTACK_DAMAGE);
                if (atk != null) atk.setBaseValue(5.5);

                AttributeInstance spd = mob.getAttribute(Attribute.MOVEMENT_SPEED);
                if (spd != null) spd.setBaseValue(0.30);

                AttributeInstance kb = mob.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
                if (kb != null) kb.setBaseValue(0.35);

                mob.getPersistentDataContainer().set(JUNKBOT_KEY, PersistentDataType.BYTE, (byte) 1);
            });
        } finally {
            org.bukkit.event.HandlerList.unregisterAll(tailBypass);
        }

        if (!husk.isValid() || husk.isDead()) {
            plugin.getLogger().warning("[AbyssalJunkBot] Spawn cancelled (region/plugin blocked; diff="
                    + spawnAt.getWorld().getDifficulty() + ") at " + spawnAt);
            return null;
        }

        boolean modeled = AbyssalModelBridge.attachMobModel(husk, MODEL_ID, "idle");
        if (!modeled) {
            applyFallbackArmorVisuals(husk);
            husk.setCustomNameVisible(true);
        }
        bots.put(husk.getUniqueId(), new BotState(husk.getUniqueId(), spawnAt));
        return husk;
    }

    private static void applyFallbackArmorVisuals(Husk husk) {
        EntityEquipment eq = husk.getEquipment();
        if (eq == null) return;
        eq.setHelmet(new ItemStack(Material.IRON_HELMET));
        eq.setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
        eq.setLeggings(new ItemStack(Material.IRON_LEGGINGS));
        eq.setBoots(new ItemStack(Material.IRON_BOOTS));
        eq.setHelmetDropChance(0.0f);
        eq.setChestplateDropChance(0.0f);
        eq.setLeggingsDropChance(0.0f);
        eq.setBootsDropChance(0.0f);
    }

    private void adoptExistingLoadedBots() {
        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w == null) return;
        for (Entity ent : w.getEntities()) {
            if (!(ent instanceof Husk husk) || !isJunkBot(husk)) continue;
            if (!bots.containsKey(husk.getUniqueId())) {
                if (!AbyssalModelBridge.attachMobModel(husk, MODEL_ID, "idle")) {
                    applyFallbackArmorVisuals(husk);
                    husk.setCustomNameVisible(true);
                } else if (husk.getEquipment() != null) {
                    husk.getEquipment().clear();
                }
                husk.setAI(false);
                husk.setTarget(null);
                bots.put(husk.getUniqueId(), new BotState(husk.getUniqueId(), husk.getLocation()));
            }
        }
    }

    private void tickAutoPopulate() {
        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        if (w == null) return;
        boolean playerInside = w.getPlayers().stream().anyMatch(config::isInAbyssalDimension);
        if (!playerInside) return;
        populateTownClustersIfNeeded(false);
    }

    private void tickBots() {
        tickCounter++;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, BotState>> it = bots.entrySet().iterator();

        while (it.hasNext()) {
            Map.Entry<UUID, BotState> entry = it.next();
            BotState st = entry.getValue();
            Entity raw = Bukkit.getEntity(entry.getKey());
            if (!(raw instanceof Husk husk) || !husk.isValid() || husk.isDead()) {
                if (raw != null) AbyssalModelBridge.detachCrystalModel(raw);
                it.remove();
                continue;
            }
            if (st.dying) continue;

            if (!st.awake) {
                if (husk.hasAI()) husk.setAI(false);
                husk.setTarget(null);
                if (tickCounter % 5 == 0 && ThreadLocalRandom.current().nextDouble() < 0.35) {
                    husk.getWorld().spawnParticle(Particle.SMOKE, husk.getLocation().add(0, 1.0, 0),
                            1, 0.18, 0.25, 0.18, 0.005);
                }
                continue;
            }

            // Awake combat AI loop
            Player target = st.targetUuid != null ? Bukkit.getPlayer(st.targetUuid) : null;
            boolean validTarget = target != null && target.isOnline() && !target.isDead()
                    && target.getGameMode() != GameMode.SPECTATOR && target.getGameMode() != GameMode.CREATIVE
                    && target.getWorld() == husk.getWorld()
                    && config.isInAbyssalDimension(target)
                    && target.getLocation().distanceSquared(husk.getLocation()) <= 32.0 * 32.0;

            if (!validTarget) {
                if ((now - st.lastCombatMs) >= 18_000L) {
                    powerDownBot(husk, st);
                    continue;
                }
                // Re-acquire nearest survival player within 18 blocks if original ran briefly
                Player nearest = findNearestCombatPlayer(husk.getLocation(), 18.0);
                if (nearest != null) {
                    st.targetUuid = nearest.getUniqueId();
                    st.lastCombatMs = now;
                    husk.setTarget(nearest);
                }
                continue;
            }

            st.lastCombatMs = now;
            if (!husk.hasAI()) husk.setAI(true);
            husk.setTarget(target);

            double distSq = husk.getLocation().distanceSquared(target.getLocation());
            if (distSq <= 4.4 && now >= st.nextAttackAnimMs) {
                st.nextAttackAnimMs = now + 1350L;
                AbyssalModelBridge.playMobAnimation(husk, MODEL_ID, "attack", 1.15, true);
            } else if (now >= st.nextGlitchMs) {
                st.nextGlitchMs = now + ThreadLocalRandom.current().nextLong(7000L, 14000L);
                AbyssalModelBridge.playMobAnimation(husk, MODEL_ID, "glitch", 1.25, false);
                husk.getWorld().playSound(husk.getLocation(), Sound.BLOCK_COPPER_BULB_TURN_ON, SoundCategory.HOSTILE, 0.65f, 1.6f);
                husk.getWorld().playSound(husk.getLocation(), Sound.BLOCK_CRAFTER_CRAFT, SoundCategory.HOSTILE, 0.5f, 1.4f);
                husk.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, husk.getLocation().add(0, 1.2, 0),
                        10, 0.28, 0.35, 0.28, 0.04);
            }
        }
    }

    private void powerDownBot(Husk husk, BotState st) {
        st.awake = false;
        st.targetUuid = null;
        st.wakeHits = 0;
        husk.setTarget(null);
        husk.setAI(false);
        husk.customName(ColorUtil.toItemComponent("&8[&7⚡ Off&8] &7Dormant Junk-Bot"));
        husk.setCustomNameVisible(false);
        AbyssalModelBridge.stopMobAnimation(husk, MODEL_ID, "walk");
        AbyssalModelBridge.playMobAnimation(husk, MODEL_ID, "idle", 1.0, true);
        husk.getWorld().playSound(husk.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.HOSTILE, 0.55f, 0.85f);
    }

    private void wakeSingleBot(Husk husk, BotState st, Player target) {
        st.awake = true;
        st.targetUuid = target.getUniqueId();
        st.lastCombatMs = System.currentTimeMillis();
        st.wakeHits = 0;
        husk.setAI(true);
        husk.setTarget(target);
        husk.customName(ColorUtil.toItemComponent("&#EF4444&l⚡ &cJunk-Bot"));
        husk.setCustomNameVisible(true);
        AbyssalModelBridge.playMobAnimation(husk, MODEL_ID, "glitch", 1.4, true);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (husk.isValid() && !husk.isDead() && st.awake && !st.dying) {
                AbyssalModelBridge.playMobAnimation(husk, MODEL_ID, "walk", 1.0, false);
            }
        }, 12L);
        husk.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, husk.getLocation().add(0, 1.1, 0),
                18, 0.35, 0.4, 0.35, 0.08);
    }

    private int wakeNearbyCluster(Husk triggerHusk, Player attacker) {
        int woken = 0;
        BotState triggerState = bots.get(triggerHusk.getUniqueId());
        if (triggerState != null && !triggerState.awake) {
            wakeSingleBot(triggerHusk, triggerState, attacker);
            woken++;
        }

        double maxDistSq = CLUSTER_AGGRO_RADIUS * CLUSTER_AGGRO_RADIUS;
        List<Map.Entry<Double, Husk>> candidates = new ArrayList<>();
        for (BotState other : bots.values()) {
            if (other.dying || other.entityUuid.equals(triggerHusk.getUniqueId())) continue;
            Entity raw = Bukkit.getEntity(other.entityUuid);
            if (!(raw instanceof Husk oh) || !oh.isValid() || oh.isDead()) continue;
            if (oh.getWorld() != triggerHusk.getWorld()) continue;
            double dSq = oh.getLocation().distanceSquared(triggerHusk.getLocation());
            if (dSq <= maxDistSq) {
                candidates.add(Map.entry(dSq, oh));
            }
        }
        candidates.sort(Comparator.comparingDouble(Map.Entry::getKey));

        for (Map.Entry<Double, Husk> cand : candidates) {
            if (woken >= MAX_CLUSTER_WAKE_SIZE) break;
            Husk peer = cand.getValue();
            BotState ps = bots.get(peer.getUniqueId());
            if (ps == null) continue;
            if (!ps.awake) {
                wakeSingleBot(peer, ps, attacker);
                woken++;
            } else {
                ps.targetUuid = attacker.getUniqueId();
                ps.lastCombatMs = System.currentTimeMillis();
                peer.setTarget(attacker);
            }
        }

        if (woken > 0) {
            triggerHusk.getWorld().playSound(triggerHusk.getLocation(), Sound.BLOCK_COPPER_BULB_TURN_ON, SoundCategory.HOSTILE, 0.8f, 1.75f);
            triggerHusk.getWorld().playSound(triggerHusk.getLocation(), Sound.BLOCK_TRIAL_SPAWNER_DETECT_PLAYER, SoundCategory.HOSTILE, 0.55f, 1.45f);
            triggerHusk.getWorld().playSound(triggerHusk.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.HOSTILE, 0.6f, 1.45f);
            DCMessage.sendWarning(attacker, "Junk-Bots rebooted! &#FFFFFF" + woken + "&#FDE047 nearby units locked onto you!");
        }
        return woken;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBotSpawn(CreatureSpawnEvent event) {
        if (isJunkBot(event.getEntity())) {
            event.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBotDamaged(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Husk husk)) return;
        BotState st = bots.get(husk.getUniqueId());
        if (st == null && !isJunkBot(husk)) return;
        if (st == null) {
            st = new BotState(husk.getUniqueId(), husk.getLocation());
            bots.put(husk.getUniqueId(), st);
        }
        if (st.dying) {
            event.setCancelled(true);
            return;
        }

        Player attacker = resolvePlayerAttacker(event.getDamager());
        husk.getWorld().playSound(husk.getLocation(), Sound.ENTITY_IRON_GOLEM_HURT, SoundCategory.HOSTILE, 0.7f, 1.35f);
        husk.getWorld().spawnParticle(Particle.CRIT, husk.getLocation().add(0, 1.0, 0), 10, 0.25, 0.3, 0.25, 0.08);
        if (attacker == null) return;

        long now = System.currentTimeMillis();
        if (!st.awake) {
            if (now - st.lastWakeHitMs > 6000L) st.wakeHits = 0;
            st.wakeHits++;
            st.lastWakeHitMs = now;

            boolean anyPeerAwake = hasAwakeBotNearby(husk.getLocation(), CLUSTER_AGGRO_RADIUS);
            if (st.wakeHits >= 2 || anyPeerAwake) {
                wakeNearbyCluster(husk, attacker);
            } else {
                husk.customName(ColorUtil.toItemComponent("&#FACC15⚙ Booting Junk-Bot..."));
                husk.setCustomNameVisible(true);
                AbyssalModelBridge.playMobAnimation(husk, MODEL_ID, "glitch", 1.6, true);
                husk.getWorld().playSound(husk.getLocation(), Sound.BLOCK_COPPER_BULB_TURN_ON, SoundCategory.HOSTILE, 0.75f, 0.75f);
                husk.getWorld().playSound(husk.getLocation(), Sound.BLOCK_CRAFTER_CRAFT, SoundCategory.HOSTILE, 0.55f, 0.65f);
                husk.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, husk.getLocation().add(0, 1.15, 0),
                        12, 0.3, 0.35, 0.3, 0.05);
            }
        } else {
            st.targetUuid = attacker.getUniqueId();
            st.lastCombatMs = now;
            // Also wake any remaining dormant bots in cluster if fighting near them
            wakeNearbyCluster(husk, attacker);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBotTarget(EntityTargetLivingEntityEvent event) {
        if (!isJunkBot(event.getEntity())) return;
        BotState st = bots.get(event.getEntity().getUniqueId());
        if (st == null || !st.awake || st.dying) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getTarget() instanceof Player target) || !config.isInAbyssalDimension(target)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBotDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Husk husk) || !isJunkBot(husk)) return;
        event.getDrops().clear();
        event.setDroppedExp(18);

        BotState st = bots.get(husk.getUniqueId());
        if (st != null) st.dying = true;

        Location loc = husk.getLocation().clone();
        loc.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.HOSTILE, 0.65f, 1.25f);
        loc.getWorld().spawnParticle(Particle.LARGE_SMOKE, loc.add(0, 1.0, 0), 14, 0.3, 0.3, 0.3, 0.04);
        loc.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, loc, 18, 0.4, 0.4, 0.4, 0.08);

        Player killer = husk.getKiller();
        if (killer != null) {
            dropTerminalEssentials(killer, loc);
        }

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            bots.remove(husk.getUniqueId());
            AbyssalModelBridge.detachCrystalModel(husk);
        }, 25L);
    }

    private void dropTerminalEssentials(Player killer, Location loc) {
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return;

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        List<ItemStack> loot = new ArrayList<>();

        // 1. Core wall crystal shards needed to synthesize Prism Alloy in the Refiner Terminal
        String wallShard = rng.nextBoolean() ? "abyssal_carmine_shard" : "abyssal_viridian_shard";
        IngredientPurity.Grade wallGrade = rng.nextDouble() < 0.25 ? IngredientPurity.Grade.STANDARD : IngredientPurity.Grade.IMPURE;
        int wallQty = rng.nextInt(1, 3);
        for (int i = 0; i < wallQty; i++) {
            ItemStack st = reg.createItemStack(wallShard, 1, wallGrade);
            if (st != null) loot.add(st);
        }

        // 2. Mushroom Shard (Refiner Booster & Prism Alloy catalyst)
        if (rng.nextDouble() < 0.75) {
            ItemStack shroom = reg.createItemStack("abyssal_mushroom_shard", 1, IngredientPurity.Grade.STANDARD);
            if (shroom != null) loot.add(shroom);
        }

        // 3. Sump Stone (Town Scrap)
        if (rng.nextDouble() < 0.55) {
            ItemStack sump = reg.createItemStack("abyssal_sump_stone", 1, IngredientPurity.Grade.IMPURE);
            if (sump != null) loot.add(sump);
        }

        // 4. Roof Shard sample (Zircon / Cerulite for Core Tesseract)
        if (rng.nextDouble() < 0.22) {
            String roofId = rng.nextBoolean() ? "abyssal_zircon_shard" : "abyssal_cerulite_shard";
            ItemStack roof = reg.createItemStack(roofId, 1, IngredientPurity.Grade.STANDARD);
            if (roof != null) loot.add(roof);
        }

        // 5. Salvaged Prism Alloy core (12%) or ultra-rare Core Tesseract (2%)
        if (rng.nextDouble() < 0.12) {
            ItemStack alloy = reg.createItemStack("abyssal_alloy", 1);
            if (alloy != null) loot.add(alloy);
        } else if (rng.nextDouble() < 0.02) {
            ItemStack core = reg.createItemStack("core_tesseract", 1);
            if (core != null) loot.add(core);
        }

        for (ItemStack reward : loot) {
            DropOwnershipService.deliverOrDropExclusive(killer, loc, reward);
        }
    }

    private boolean hasAwakeBotNearby(Location center, double radius) {
        double rSq = radius * radius;
        for (BotState st : bots.values()) {
            if (!st.awake || st.dying) continue;
            Entity ent = Bukkit.getEntity(st.entityUuid);
            if (ent != null && ent.isValid() && ent.getWorld() == center.getWorld()
                    && ent.getLocation().distanceSquared(center) <= rSq) {
                return true;
            }
        }
        return false;
    }

    private boolean isNearBot(Location center, double radius) {
        double rSq = radius * radius;
        for (BotState st : bots.values()) {
            Entity ent = Bukkit.getEntity(st.entityUuid);
            if (ent != null && ent.isValid() && ent.getWorld() == center.getWorld()
                    && ent.getLocation().distanceSquared(center) <= rSq) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTooCloseToList(Location target, List<Location> existing, double minDist) {
        double minSq = minDist * minDist;
        for (Location l : existing) {
            if (l.getWorld() == target.getWorld() && l.distanceSquared(target) < minSq) return true;
        }
        return false;
    }

    private @Nullable Player findNearestCombatPlayer(Location origin, double radius) {
        double bestSq = radius * radius;
        Player best = null;
        for (Player p : origin.getWorld().getPlayers()) {
            if (!p.isOnline() || p.isDead()) continue;
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) continue;
            if (!config.isInAbyssalDimension(p)) continue;
            double dSq = p.getLocation().distanceSquared(origin);
            if (dSq < bestSq) {
                bestSq = dSq;
                best = p;
            }
        }
        return best;
    }

    private static @Nullable Player resolvePlayerAttacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof org.bukkit.entity.Projectile proj && proj.getShooter() instanceof Player p) return p;
        return null;
    }

    private void scanTownStreetFloors(World world) {
        cachedStreetSpots.clear();
        ProtectedRegion machineRegion = resolveRegion(world, config.getMachineRegionId());
        ProtectedRegion abyssalRegion = resolveRegion(world, config.getAbyssalRegionId());
        Location spawn = config.getSpawnLocation();

        int minX = abyssalRegion != null ? Math.max(-75, abyssalRegion.getMinimumPoint().x() + 6) : -65;
        int maxX = abyssalRegion != null ? Math.min(75, abyssalRegion.getMaximumPoint().x() - 6) : 65;
        int minZ = abyssalRegion != null ? Math.max(-75, abyssalRegion.getMinimumPoint().z() + 6) : -65;
        int maxZ = abyssalRegion != null ? Math.min(75, abyssalRegion.getMaximumPoint().z() - 6) : 65;

        for (int x = minX; x <= maxX; x += 4) {
            for (int z = minZ; z <= maxZ; z += 4) {
                Location floor = findWalkableFloorAtColumn(world, x, z, MIN_SPAWN_Y, MAX_SPAWN_Y);
                if (floor == null) continue;
                if (machineRegion != null && machineRegion.contains(x, (int) floor.getY(), z)) continue;
                if (spawn != null && spawn.getWorld() == world && spawn.distanceSquared(floor) < 8.0 * 8.0) continue;
                cachedStreetSpots.add(floor);
            }
        }
    }

    private static @Nullable Location findWalkableFloorAtColumn(World w, int x, int z, int yMin, int yMax) {
        for (int y = yMax; y >= yMin; y--) {
            Block ground = w.getBlockAt(x, y - 1, z);
            Block feet = w.getBlockAt(x, y, z);
            Block head = w.getBlockAt(x, y + 1, z);
            if (!ground.getType().isSolid() || ground.getType() == Material.BARRIER) continue;
            if (!feet.getType().isAir() || !head.getType().isAir()) continue;
            return new Location(w, x + 0.5, y, z + 0.5);
        }
        return null;
    }

    private static @Nullable ProtectedRegion resolveRegion(World w, String id) {
        try {
            var rm = WorldGuard.getInstance().getPlatform().getRegionContainer().get(com.sk89q.worldedit.bukkit.BukkitAdapter.adapt(w));
            return rm != null ? rm.getRegion(id) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
