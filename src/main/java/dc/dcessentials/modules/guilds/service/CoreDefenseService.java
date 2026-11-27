package dc.dcessentials.modules.guilds.service;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.guilds.GriefPreventionHook;
import dc.dcessentials.modules.guilds.GuildsHook;
import dc.dcessentials.modules.guilds.model.BastionHardwareType;
import dc.dcessentials.modules.guilds.model.BastionNode;
import dc.dcessentials.modules.guilds.model.CoreLevelSpec;
import dc.dcessentials.modules.guilds.model.GuildBastion;
import dc.dcessentials.modules.guilds.model.RaidDeployable;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Active Clash-of-Clans-style Guild Core defense AI (Lv 1-5) and cable-powered Turret targeting.
 * Punishes under-geared rushers while giving coordinated squads clear counterplay via cutting wires.
 */
public class CoreDefenseService {

    public static final String SENTINEL_TAG = "dce_bastion_sentinel";

    private final DCCosmetics plugin;
    private long tickCounter = 0L;
    private final Map<String, Integer> sentinelStageTriggered = new HashMap<>();

    public CoreDefenseService(DCCosmetics plugin) {
        this.plugin = plugin;
    }

    public void cleanupSentinels() {
        for (World w : Bukkit.getWorlds()) {
            for (Entity ent : w.getEntities()) {
                if (ent.getScoreboardTags().contains(SENTINEL_TAG)) {
                    ent.remove();
                }
            }
        }
        sentinelStageTriggered.clear();
    }

    public void resetBastionCombat(String bastionId) {
        sentinelStageTriggered.remove(bastionId);
        for (World w : Bukkit.getWorlds()) {
            for (Entity ent : w.getEntities()) {
                if (ent.getScoreboardTags().contains(SENTINEL_TAG)
                        && ent.getScoreboardTags().contains("bastion_" + bastionId)) {
                    ent.remove();
                }
            }
        }
    }

    public void tickAll(Collection<GuildBastion> bastions, boolean siegeOpen, BastionManager manager) {
        tickCounter++;
        long now = System.currentTimeMillis();

        for (GuildBastion bastion : bastions) {
            if (!siegeOpen || bastion.isRebuilding() || bastion.getCoreHp() <= 0) continue;

            Location coreCenter = bastion.getCoreCenterLocation();
            if (coreCenter == null || !coreCenter.getChunk().isLoaded()) continue;

            tickOffensiveDeployables(bastion, coreCenter, manager);

            List<Player> hostileTargets = findHostileRaiders(bastion, coreCenter, 28.0, manager);
            if (hostileTargets.isEmpty()) continue;

            tickCoreDefenses(bastion, coreCenter, hostileTargets, manager);
            tickTurrets(bastion, hostileTargets, manager);
        }
    }

    private List<Player> findHostileRaiders(GuildBastion bastion, Location origin, double radius, BastionManager manager) {
        World w = origin.getWorld();
        if (w == null) return List.of();
        double maxSq = radius * radius;
        List<Player> out = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            if (p.isDead() || !p.isValid()) continue;
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) continue;
            if (!bastion.contains(p.getLocation()) && p.getLocation().distanceSquared(origin) > maxSq) continue;
            if (!manager.isHostileToBastion(p, bastion)) continue;
            out.add(p);
        }
        return out;
    }

    private boolean isCoreEmpSuppressed(GuildBastion bastion, Location coreCenter, BastionManager manager) {
        for (RaidDeployable d : manager.getRaidDeployables()) {
            if (d.getType() != BastionHardwareType.EMP_BEACON || !d.getBastionId().equals(bastion.getId())) continue;
            Location dc = d.toCenterLocation();
            if (dc != null && dc.getWorld().equals(coreCenter.getWorld()) && dc.distanceSquared(coreCenter) <= 225.0) {
                return true;
            }
        }
        return false;
    }

    private void tickCoreDefenses(GuildBastion bastion, Location coreCenter, List<Player> raiders, BastionManager manager) {
        int lvl = bastion.getCoreLevel();
        World w = coreCenter.getWorld();
        if (w == null) return;
        boolean empSlowed = isCoreEmpSuppressed(bastion, coreCenter, manager);

        // Lv 1+: Every 5s Shockwave Pulse around Core (6.5m radius; slowed when EMP active)
        if (tickCounter % (empSlowed ? 10 : 5) == 0) {
            boolean hitAny = false;
            for (Player r : raiders) {
                if (r.getLocation().distanceSquared(coreCenter) <= 6.5 * 6.5) {
                    hitAny = true;
                    double remDmg = manager.tryAbsorbWithAegisShield(bastion, r, 2.0 + (lvl * 0.5), 0);
                    if (remDmg <= 0.0) continue;

                    Vector push = r.getLocation().toVector().subtract(coreCenter.toVector());
                    if (push.lengthSquared() < 0.01) push = new Vector(0, 0.4, 0.5);
                    else push.normalize().multiply(0.95).setY(0.38);
                    r.setVelocity(push);
                    r.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 0, true, false));
                    r.damage(remDmg);
                }
            }
            if (hitAny) {
                w.playSound(coreCenter, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.9f, 1.3f);
                w.spawnParticle(Particle.EXPLOSION, coreCenter, 1);
            }
        }

        // Lv 2+: Every 4s Arc Lightning Zap on up to 2 targets within 12m
        if (lvl >= 2 && tickCounter % (empSlowed ? 8 : 4) == 0) {
            int maxZaps = lvl >= 4 ? 2 : 1;
            int zapped = 0;
            for (Player r : raiders) {
                if (zapped >= maxZaps) break;
                if (r.getLocation().distanceSquared(coreCenter) <= 12.0 * 12.0) {
                    drawBeam(coreCenter, r.getEyeLocation(), Color.fromRGB(56, 189, 248), 10);
                    double remDmg = manager.tryAbsorbWithAegisShield(bastion, r, 3.0 + lvl, 0);
                    if (remDmg > 0.0) {
                        r.damage(remDmg);
                    }
                    w.playSound(r.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.7f, 1.5f);
                    zapped++;
                }
            }
        }

        // Lv 3+: Core Sentinels spawn at 75% and 40% Core HP thresholds
        if (lvl >= 3 && bastion.getMaxCoreHp() > 0) {
            double pct = bastion.getCoreHp() / bastion.getMaxCoreHp();
            int prevStage = sentinelStageTriggered.getOrDefault(bastion.getId(), 0);
            int targetStage = pct <= 0.40 ? 2 : (pct <= 0.75 ? 1 : 0);
            if (targetStage > prevStage) {
                sentinelStageTriggered.put(bastion.getId(), targetStage);
                spawnCoreSentinels(bastion, coreCenter, lvl >= 5 ? 2 : 1, manager);
            }
        }

        // Lv 4+: Anti-Dash Suppression Aura adds +4 Keystone Heat every 3s inside 16m
        if (lvl >= 4 && tickCounter % (empSlowed ? 6 : 3) == 0 && plugin.getTeleportationManager() != null) {
            var tm = plugin.getTeleportationManager();
            for (Player r : raiders) {
                if (r.getLocation().distanceSquared(coreCenter) <= 16.0 * 16.0) {
                    double rem = manager.tryAbsorbWithAegisShield(bastion, r, 0.1, 4);
                    if (rem <= 0.0) continue;
                    var prof = tm.getProfile(r);
                    if (prof != null) {
                        prof.addHeat(4, tm.getEffectiveOverloadClearBelow(r));
                    }
                }
            }
        }

        // Lv 5: Sovereign Overdrive Beam every 2s inside 15m
        if (lvl >= 5 && tickCounter % (empSlowed ? 4 : 2) == 0) {
            Player nearest = findNearest(coreCenter, raiders, 15.0);
            if (nearest != null) {
                drawBeam(coreCenter.clone().add(0, 0.7, 0), nearest.getEyeLocation(), Color.fromRGB(239, 68, 68), 12);
                double remDmg = manager.tryAbsorbWithAegisShield(bastion, nearest, 5.5, 0);
                if (remDmg > 0.0) {
                    nearest.damage(remDmg);
                    nearest.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 40, 0, true, false));
                    nearest.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 50, 0, true, false));
                }
            }
        }
    }

    private void tickTurrets(GuildBastion bastion, List<Player> raiders, BastionManager manager) {
        long now = System.currentTimeMillis();
        for (BastionNode node : bastion.getNodes()) {
            if (!node.isPowered() || !node.getType().isTurret()) continue;
            if (manager.isTurretJammed(node)) continue;
            Location turretOrigin = node.toCenterLocation();
            if (turretOrigin == null || !turretOrigin.getChunk().isLoaded()) continue;
            World w = turretOrigin.getWorld();
            if (w == null) continue;

            switch (node.getType()) {
                case TURRET_LASER -> {
                    if (now - node.getLastPulseAt() < 1500L) continue;
                    Player target = findNearest(turretOrigin, raiders, 18.0);
                    if (target == null) continue;
                    node.setLastPulseAt(now);
                    drawBeam(turretOrigin.clone().add(0, 0.8, 0), target.getEyeLocation(), Color.fromRGB(239, 68, 68), 10);
                    double rawDmg = 3.5 + (target.isGliding() ? 3.0 : 0.0);
                    double remDmg = manager.tryAbsorbWithAegisShield(bastion, target, rawDmg, 0);
                    if (remDmg > 0.0) {
                        target.damage(remDmg);
                    }
                    w.playSound(turretOrigin, Sound.ENTITY_GUARDIAN_ATTACK, 0.8f, 1.7f);
                }
                case TURRET_CRYO -> {
                    if (now - node.getLastPulseAt() < 2500L) continue;
                    Player target = findNearest(turretOrigin, raiders, 14.0);
                    if (target == null) continue;
                    node.setLastPulseAt(now);
                    drawBeam(turretOrigin.clone().add(0, 0.8, 0), target.getEyeLocation(), Color.fromRGB(56, 189, 248), 9);
                    double remDmg = manager.tryAbsorbWithAegisShield(bastion, target, 2.0, 6);
                    if (remDmg > 0.0) {
                        target.damage(remDmg);
                        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1, true, false));
                        if (plugin.getTeleportationManager() != null) {
                            var tm = plugin.getTeleportationManager();
                            var prof = tm.getProfile(target);
                            if (prof != null) {
                                prof.addHeat(6, tm.getEffectiveOverloadClearBelow(target));
                            }
                        }
                    }
                    w.playSound(turretOrigin, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.8f);
                }
                case TURRET_MORTAR -> {
                    if (now - node.getLastPulseAt() < 4000L) continue;
                    Player target = findNearestInRing(turretOrigin, raiders, 5.0, 24.0);
                    if (target == null) continue;
                    node.setLastPulseAt(now);
                    Location impact = target.getLocation().clone();
                    drawBeam(turretOrigin.clone().add(0, 1.1, 0), impact.clone().add(0, 0.5, 0), Color.fromRGB(245, 158, 11), 14);
                    w.spawnParticle(Particle.EXPLOSION, impact, 1);
                    w.playSound(impact, Sound.ENTITY_GENERIC_EXPLODE, 0.85f, 1.35f);
                    for (Player splash : raiders) {
                        if (splash.getLocation().distanceSquared(impact) <= 3.5 * 3.5) {
                            double remDmg = manager.tryAbsorbWithAegisShield(bastion, splash, 5.0, 0);
                            if (remDmg > 0.0) {
                                splash.damage(remDmg);
                            }
                        }
                    }
                }
                default -> {}
            }
        }
    }

    private void tickOffensiveDeployables(GuildBastion bastion, Location coreCenter, BastionManager manager) {
        long now = System.currentTimeMillis();
        World w = coreCenter.getWorld();
        if (w == null) return;

        for (RaidDeployable dep : new ArrayList<>(manager.getRaidDeployables())) {
            if (!dep.getBastionId().equals(bastion.getId())) continue;
            Location origin = dep.toCenterLocation();
            if (origin == null || !origin.getWorld().equals(w) || !origin.getChunk().isLoaded()) continue;

            if (dep.getType() == BastionHardwareType.EMP_BEACON) {
                if (now - dep.getLastPulseAt() < 2000L) continue;
                dep.setLastPulseAt(now);

                w.spawnParticle(Particle.ELECTRIC_SPARK, origin.clone().add(0, 0.6, 0), 18, 2.2, 0.4, 2.2, 0.08);
                w.playSound(origin, Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 1.8f);

                for (BastionNode node : bastion.getNodes()) {
                    if (!node.getType().isTurret()) continue;
                    Location nLoc = node.toCenterLocation();
                    if (nLoc != null && nLoc.getWorld().equals(w) && nLoc.distanceSquared(origin) <= 144.0) {
                        manager.jamTurret(node, 8000L);
                        drawBeam(origin.clone().add(0, 0.5, 0), nLoc, Color.fromRGB(168, 85, 247), 8);
                    }
                }
                for (Entity ent : w.getNearbyEntities(origin, 12.0, 8.0, 12.0)) {
                    if (ent instanceof LivingEntity living && ent.getScoreboardTags().contains(SENTINEL_TAG)) {
                        drawBeam(origin.clone().add(0, 0.5, 0), living.getEyeLocation(), Color.fromRGB(168, 85, 247), 7);
                        living.damage(35.0);
                    }
                }
            } else if (dep.getType() == BastionHardwareType.SIEGE_TURRET) {
                if (now - dep.getLastPulseAt() < 1800L) continue;
                Player owner = dep.getOwnerUuid() != null ? Bukkit.getPlayer(dep.getOwnerUuid()) : null;

                // Priority 1: Enemy Powered Turret within 18m
                BastionNode targetTurret = null;
                double bestSq = 324.0;
                for (BastionNode node : bastion.getNodes()) {
                    if (!node.getType().isTurret()) continue;
                    Location nLoc = node.toCenterLocation();
                    if (nLoc == null || !nLoc.getWorld().equals(w)) continue;
                    double dSq = nLoc.distanceSquared(origin);
                    if (dSq <= bestSq) {
                        bestSq = dSq;
                        targetTurret = node;
                    }
                }
                if (targetTurret != null) {
                    dep.setLastPulseAt(now);
                    Location tLoc = targetTurret.toCenterLocation();
                    if (tLoc != null) {
                        drawBeam(origin.clone().add(0, 0.8, 0), tLoc, Color.fromRGB(249, 115, 22), 10);
                        w.playSound(origin, Sound.ENTITY_BLAZE_SHOOT, 0.75f, 1.55f);
                        manager.damageNode(bastion, targetTurret, owner, 45.0, "&#F97316⚙ Siege Turret");
                    }
                    continue;
                }

                // Priority 2: Core Sentinel within 16m
                LivingEntity targetSentinel = null;
                double sSq = 256.0;
                for (Entity ent : w.getNearbyEntities(origin, 16.0, 8.0, 16.0)) {
                    if (ent instanceof LivingEntity living && ent.getScoreboardTags().contains(SENTINEL_TAG)) {
                        double dSq = living.getLocation().distanceSquared(origin);
                        if (dSq <= sSq) {
                            sSq = dSq;
                            targetSentinel = living;
                        }
                    }
                }
                if (targetSentinel != null) {
                    dep.setLastPulseAt(now);
                    drawBeam(origin.clone().add(0, 0.8, 0), targetSentinel.getEyeLocation(), Color.fromRGB(249, 115, 22), 10);
                    w.playSound(origin, Sound.ENTITY_BLAZE_SHOOT, 0.75f, 1.55f);
                    targetSentinel.damage(45.0);
                    continue;
                }

                // Priority 3: Guild Core within 22m
                if (origin.distanceSquared(coreCenter) <= 484.0) {
                    dep.setLastPulseAt(now);
                    drawBeam(origin.clone().add(0, 0.8, 0), coreCenter.clone().add(0, 0.4, 0), Color.fromRGB(239, 68, 68), 12);
                    w.playSound(origin, Sound.ENTITY_BLAZE_SHOOT, 0.8f, 1.35f);
                    manager.damageCore(bastion, owner, 55.0, "&#F97316⚙ Siege Turret");
                }
            }
        }
    }

    private void spawnCoreSentinels(GuildBastion bastion, Location origin, int count, BastionManager manager) {
        World w = origin.getWorld();
        if (w == null) return;
        for (int i = 0; i < count; i++) {
            Location spawn = origin.clone().add((i == 0 ? 2.5 : -2.5), 0.2, 2.0);
            if (i % 2 == 0) {
                IronGolem golem = w.spawn(spawn, IronGolem.class, g -> {
                    g.setPlayerCreated(false);
                    g.customName(ColorUtil.toComponent("&#FBBF24&lCore Sentinel"));
                    g.setCustomNameVisible(true);
                    g.addScoreboardTag(SENTINEL_TAG);
                    g.addScoreboardTag("bastion_" + bastion.getId());
                });
                assignNearestTarget(golem, origin, 20.0, bastion, manager);
            } else {
                Blaze blaze = w.spawn(spawn.add(0, 1.5, 0), Blaze.class, b -> {
                    b.customName(ColorUtil.toComponent("&#EF4444&lReactor Warden"));
                    b.setCustomNameVisible(true);
                    b.addScoreboardTag(SENTINEL_TAG);
                    b.addScoreboardTag("bastion_" + bastion.getId());
                });
                assignNearestTarget(blaze, origin, 22.0, bastion, manager);
            }
        }
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(origin) <= 32.0 * 32.0) {
                DCMessage.sendWarning(p, bastion.getGuildName() + " Core deployed Sentinel Defenders!");
            }
        }
    }

    private void assignNearestTarget(LivingEntity mob, Location origin, double radius, GuildBastion bastion, BastionManager manager) {
        if (!(mob instanceof org.bukkit.entity.Mob m)) return;
        List<Player> hostiles = findHostileRaiders(bastion, origin, radius, manager);
        if (!hostiles.isEmpty()) {
            m.setTarget(hostiles.get(0));
        }
    }

    private Player findNearest(Location origin, List<Player> candidates, double maxDist) {
        double bestSq = maxDist * maxDist;
        Player best = null;
        for (Player p : candidates) {
            double dSq = p.getLocation().distanceSquared(origin);
            if (dSq <= bestSq) {
                bestSq = dSq;
                best = p;
            }
        }
        return best;
    }

    private Player findNearestInRing(Location origin, List<Player> candidates, double minDist, double maxDist) {
        double minSq = minDist * minDist;
        double bestSq = maxDist * maxDist;
        Player best = null;
        for (Player p : candidates) {
            double dSq = p.getLocation().distanceSquared(origin);
            if (dSq >= minSq && dSq <= bestSq) {
                bestSq = dSq;
                best = p;
            }
        }
        return best;
    }

    private void drawBeam(Location from, Location to, Color color, int steps) {
        World w = from.getWorld();
        if (w == null || !w.equals(to.getWorld())) return;
        Vector step = to.toVector().subtract(from.toVector()).multiply(1.0 / Math.max(2, steps));
        Location cur = from.clone();
        Particle.DustOptions opts = new Particle.DustOptions(color, 1.15f);
        for (int i = 0; i <= steps; i++) {
            w.spawnParticle(Particle.DUST, cur, 1, 0, 0, 0, 0, opts);
            cur.add(step);
        }
    }
}
