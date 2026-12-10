package dc.dcessentials.modules.abyssal;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.model.ItemStat;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.pets.PetManager;
import dc.dcessentials.modules.teleportation.KeystoneEnergyService;
import dc.dcessentials.modules.teleportation.KeystoneLoreTokens;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.SpendKind;
import dc.dcessentials.modules.teleportation.SpendResult;
import dc.dcessentials.modules.teleportation.TeleportationManager;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 3-Tier Offhand Abyssal Astronaut Thruster Pack Engine:
 * <ul>
 *     <li>Renders Jetpack Thermal Heat, Mode, Altitude Warning &amp; {@code mC} Fuel exclusively on the player's <b>ActionBar</b> (Crystal HP uses BossBar so both never clash).</li>
 *     <li><b>Epic ({@code abyssal_pack_epic_jetpack}):</b> Hard operating ceiling at <b>Y 85</b>; climbing past triggers severe multi-tone siren alarms, lift cutoff, and rapid overheat.</li>
 *     <li><b>Legendary ({@code abyssal_pack_legendary_jetpack}):</b> Flies higher, but <b>Y 100–135+</b> lacks thermal resistance (escalating heat gain, ambient bleed, and warning chirps).</li>
 *     <li><b>Mastery ({@code abyssal_pack_mastery_jetpack}):</b> Full cavern-roof thermal shielding up to Y 155+.</li>
 *     <li><b>Anti-Abuse Thermal Hysteresis:</b> Ignition surge penalizes rapid Space-tapping, 1.4s cooling lockout prevents drop-and-tap recharging mid-air, and significant venting requires landing.</li>
 * </ul>
 */
public class AbyssalJetpackService {

    public enum ThrusterState {
        OFF(""),
        CRUISE("cruise"),
        BOOST("boost");

        public final String modelKey;

        ThrusterState(String modelKey) {
            this.modelKey = modelKey;
        }
    }

    public enum JetpackTier {
        EPIC(1, "Recon Pack", "abyssal_pack_epic_jetpack", "&#8A00FF",
                28, 0.095, 0.38, 0.30,
                8.0, 14.5, 9.0, 8.5, 0.6,
                81.0, 85.0, 85.0),
        LEGENDARY(2, "Vanguard Pack", "abyssal_pack_legendary_jetpack", "&#FACC15",
                22, 0.125, 0.50, 0.38,
                5.5, 10.5, 6.2, 11.0, 0.9,
                100.0, 999.0, 135.0),
        MASTERY(3, "Sovereign Pack", "abyssal_pack_mastery_jetpack", "&#FF5555",
                14, 0.155, 0.62, 0.46,
                0.8, 1.40, 0.42, 18.0, 1.8,
                150.0, 999.0, 165.0);

        public final int tierLevel;
        public final String label;
        public final String itemId;
        public final String hex;
        public final int baseCostPerHalfSec;
        public final double thrustAccel;
        public final double maxAscentSpeed;
        public final double maxHorizontalSpeed;
        public final double ignitionHeatSpike;
        public final double heatGainPerSec;
        public final double hoverHeatPerSec;
        public final double groundCoolPerSec;
        public final double airCoolPerSec;
        public final double thermalWarnY;
        public final double hardCeilingY;
        public final double stressMaxY;

        JetpackTier(int tierLevel, String label, String itemId, String hex,
                    int baseCostPerHalfSec, double thrustAccel, double maxAscentSpeed, double maxHorizontalSpeed,
                    double ignitionHeatSpike, double heatGainPerSec, double hoverHeatPerSec,
                    double groundCoolPerSec, double airCoolPerSec,
                    double thermalWarnY, double hardCeilingY, double stressMaxY) {
            this.tierLevel = tierLevel;
            this.label = label;
            this.itemId = itemId;
            this.hex = hex;
            this.baseCostPerHalfSec = baseCostPerHalfSec;
            this.thrustAccel = thrustAccel;
            this.maxAscentSpeed = maxAscentSpeed;
            this.maxHorizontalSpeed = maxHorizontalSpeed;
            this.ignitionHeatSpike = ignitionHeatSpike;
            this.heatGainPerSec = heatGainPerSec;
            this.hoverHeatPerSec = hoverHeatPerSec;
            this.groundCoolPerSec = groundCoolPerSec;
            this.airCoolPerSec = airCoolPerSec;
            this.thermalWarnY = thermalWarnY;
            this.hardCeilingY = hardCeilingY;
            this.stressMaxY = stressMaxY;
        }

        public static @Nullable JetpackTier fromItemId(@Nullable String id) {
            if (id == null || id.isBlank()) return null;
            for (JetpackTier t : values()) {
                if (t.itemId.equalsIgnoreCase(id)) return t;
            }
            return null;
        }
    }

    private static final long COOL_LOCKOUT_AFTER_THRUST_MS = 1400L;
    private static final double OVERHEAT_UNLOCK_THRESHOLD = 15.0;
    private static final int MASTERY_BOOST_COST = 120;
    private static final double MASTERY_BOOST_HEAT_SPIKE = 5.0;
    private static final long MASTERY_BOOST_COOLDOWN_MS = 5000L;
    private static final double MASTERY_BOOST_TARGET_Y = 120.0;
    private static final long MASTERY_BOOST_MAX_DURATION_MS = 4000L;

    private static final class JetpackState {
        double heat = 0.0; // 0..100
        boolean overheated = false;
        boolean hoverLocked = false;
        boolean wasThrusting = false;
        boolean rocketBoosting = false;
        boolean rocketSneakReleased = false;
        double rocketTargetY = MASTERY_BOOST_TARGET_Y;
        long rocketStartedAtMs = 0L;
        long rocketEndsAtMs = 0L;
        long rocketCooldownUntilMs = 0L;
        int lastInteractTick = -1;
        double hoverTargetY = 0.0;
        double curVx = 0.0;
        double curVz = 0.0;
        int thrustTicks = 0;
        ThrusterState thrusterState = ThrusterState.OFF;
        long lastFuelSpendMs = 0L;
        long lastRightClickMs = 0L;
        long lastActionbarMs = 0L;
        long lastDeniedWarnMs = 0L;
        long lastThrustAtMs = 0L;
        long overheatedAtMs = 0L;
        long lastAltWarnMsgMs = 0L;
    }

    private final DCCosmetics plugin;
    private final AbyssalConfig config;
    private final AbyssalAudioEngine audioEngine;
    private final Map<UUID, JetpackState> states = new ConcurrentHashMap<>();
    private BukkitTask tickTask;
    private int tickCounter = 0;

    public AbyssalJetpackService(DCCosmetics plugin, AbyssalConfig config, AbyssalAudioEngine audioEngine) {
        this.plugin = plugin;
        this.config = config;
        this.audioEngine = audioEngine;
    }

    public void start() {
        stop();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickJetpacks, 4L, 2L);
    }

    public void stop() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        for (UUID uid : new ArrayList<>(states.keySet())) {
            cleanupPlayer(uid);
        }
        states.clear();
    }

    public void cleanupPlayer(UUID uuid) {
        states.remove(uuid);
        Player p = Bukkit.getPlayer(uuid);
        if (p != null && p.isOnline()) {
            applyOffhandModelState(p, ThrusterState.OFF);
        }
    }

    public @Nullable JetpackTier getEquippedOffhandJetpack(@Nullable Player player) {
        if (player == null) return null;
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (offhand.getType().isAir()) return null;
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return null;
        return JetpackTier.fromItemId(reg.getItemId(offhand));
    }

    public boolean handleControllerRightClick(Player player) {
        JetpackTier tier = getEquippedOffhandJetpack(player);
        if (tier == null) return false;
        if (!config.isInAbyssalDimension(player)) return false;

        JetpackState st = states.computeIfAbsent(player.getUniqueId(), k -> new JetpackState());
        int curTick = Bukkit.getCurrentTick();
        if (st.lastInteractTick == curTick) return false;
        st.lastInteractTick = curTick;

        if (player.isSneaking() && tier == JetpackTier.MASTERY) {
            st.lastRightClickMs = 0L;
            return triggerMasteryRoofBoost(player, st, tier);
        }

        long now = System.currentTimeMillis();
        if (now - st.lastRightClickMs <= 420L) {
            st.lastRightClickMs = 0L;
            toggleHoverLock(player, st, tier);
            return true;
        }
        st.lastRightClickMs = now;
        return false;
    }

    private boolean triggerMasteryRoofBoost(Player player, JetpackState st, JetpackTier tier) {
        long now = System.currentTimeMillis();
        if (st.overheated) {
            player.playSound(player.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 0.7f, 0.9f);
            DCMessage.sendWarning(player, "Jetpack thrusters overheated! Land cleanly until Thermal Heat vents to " + (int) OVERHEAT_UNLOCK_THRESHOLD + "%.");
            return true;
        }
        if (player.isFlying() || player.getGameMode() == GameMode.SPECTATOR) {
            return false;
        }
        double curY = player.getLocation().getY();
        if (curY >= MASTERY_BOOST_TARGET_Y - 0.5) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.55f, 1.1f);
            sendHudBar(player, st, tier, "&#FACC15Already at Roof (Y120+)", null);
            return true;
        }
        if (st.rocketBoosting) {
            return true;
        }
        if (now < st.rocketCooldownUntilMs) {
            double left = (st.rocketCooldownUntilMs - now) / 1000.0;
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.55f, 0.85f);
            sendHudBar(player, st, tier, "&eBooster Cooldown (" + String.format(Locale.US, "%.1fs", left) + ")", null);
            return true;
        }

        if (player.getGameMode() != GameMode.CREATIVE) {
            TeleportationManager tele = plugin.getTeleportationManager();
            if (tele != null && tele.getEnergyService() != null) {
                KeystoneEnergyService energy = tele.getEnergyService();
                if (!energy.authorizeAbility(player)) {
                    DCMessage.sendError(player, "Sonic Booster sealed while Keystone Matrix is Overloaded!");
                    return true;
                }
                SpendResult res = energy.spend(player, SpendKind.ABILITY, MASTERY_BOOST_COST, player.getLocation());
                if (!res.authorized()) {
                    DCMessage.sendError(player, "Sonic Booster requires &#FFFFFF" + MASTERY_BOOST_COST + KeystoneLoreTokens.MICRO_ICON + " &#FCA5A5fuel!");
                    return true;
                }
            }
        }

        st.rocketBoosting = true;
        st.rocketSneakReleased = false;
        st.rocketTargetY = MASTERY_BOOST_TARGET_Y;
        st.rocketStartedAtMs = now;
        st.rocketEndsAtMs = now + MASTERY_BOOST_MAX_DURATION_MS;
        st.rocketCooldownUntilMs = now + MASTERY_BOOST_COOLDOWN_MS;
        st.hoverLocked = false;
        st.lastThrustAtMs = now;
        st.heat = Math.min(100.0, st.heat + MASTERY_BOOST_HEAT_SPIKE * computeHeatMitigation(player));
        if (st.heat >= 100.0) {
            st.rocketBoosting = false;
            triggerOverheat(player, st, tier, now, false);
            return true;
        }

        // Lift clean of ground friction so Shift + Right-Click launches instantaneously without pressing Spacebar
        Vector vel = player.getVelocity();
        if (isGrounded(player)) {
            player.teleport(player.getLocation().add(0, 0.22, 0));
        }
        player.setVelocity(new Vector(vel.getX() * 0.45, 1.52, vel.getZ() * 0.45));
        player.setFallDistance(0.0f);

        Location loc = player.getLocation();
        loc.getWorld().playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.95f, 1.2f);
        loc.getWorld().playSound(loc, Sound.ENTITY_BREEZE_WIND_BURST, 0.85f, 0.9f);
        loc.getWorld().playSound(loc, Sound.BLOCK_BEACON_POWER_SELECT, 0.65f, 1.7f);
        spawnBoostShockwaveRing(loc, 1.25);
        loc.getWorld().spawnParticle(Particle.FLAME, loc.clone().add(0, 0.25, 0), 26, 0.3, 0.18, 0.3, 0.08);
        loc.getWorld().spawnParticle(Particle.END_ROD, loc.clone().add(0, 0.4, 0), 16, 0.35, 0.25, 0.35, 0.08);

        st.thrusterState = ThrusterState.BOOST;
        applyOffhandModelState(player, ThrusterState.BOOST);
        sendHudBar(player, st, tier, "&#FF7A00Sonic Ascent to Y120", null);
        return true;
    }

    private void toggleHoverLock(Player player, JetpackState st, JetpackTier tier) {
        if (st.hoverLocked) {
            st.hoverLocked = false;
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.65f, 1.45f);
            sendHudBar(player, st, tier, "&eHover-Lock Disengaged", null);
            return;
        }
        if (st.overheated) {
            player.playSound(player.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 0.7f, 0.9f);
            DCMessage.sendWarning(player, "Jetpack thrusters overheated! Land cleanly until Thermal Heat vents to " + (int) OVERHEAT_UNLOCK_THRESHOLD + "%.");
            return;
        }
        double curY = player.getLocation().getY();
        if (curY > tier.hardCeilingY) {
            audioEngine.playJetpackAltitudeAlarm(player, tickCounter, true);
            DCMessage.sendWarning(player, tier.label + " cannot hold Hover-Lock above Y" + (int) tier.hardCeilingY + "!");
            return;
        }
        if (isGrounded(player)) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.55f, 0.8f);
            sendHudBar(player, st, tier, "&7Jump airborne first to engage Hover-Lock", null);
            return;
        }
        if (!hasMicrochargeAuthorization(player)) return;

        st.hoverLocked = true;
        st.hoverTargetY = curY;
        player.setFallDistance(0.0f);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.55f);
        sendHudBar(player, st, tier, "&#38BDF8Hover-Lock Engaged", null);
    }

    private void tickJetpacks() {
        tickCounter++;
        long now = System.currentTimeMillis();

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uid = player.getUniqueId();
            JetpackTier tier = getEquippedOffhandJetpack(player);
            boolean inAbyssal = config.isInAbyssalDimension(player);

            if (tier == null || !inAbyssal || player.getGameMode() == GameMode.SPECTATOR) {
                JetpackState st = states.get(uid);
                if (st != null) {
                    if (st.thrusterState != ThrusterState.OFF) {
                        st.thrusterState = ThrusterState.OFF;
                        applyOffhandModelState(player, ThrusterState.OFF);
                    }
                    st.hoverLocked = false;
                    st.rocketBoosting = false;
                    st.wasThrusting = false;
                    st.thrustTicks = 0;
                    st.curVx = 0.0;
                    st.curVz = 0.0;
                    st.heat = Math.max(0.0, st.heat - 2.5);
                    if (st.heat <= OVERHEAT_UNLOCK_THRESHOLD) st.overheated = false;
                }
                continue;
            }

            JetpackState st = states.computeIfAbsent(uid, k -> new JetpackState());
            boolean grounded = isGrounded(player);
            double curY = player.getLocation().getY();
            Input input = player.getCurrentInput();
            boolean holdingSpace = input.isJump();
            boolean holdingSneak = input.isSneak();

            if (holdingSneak && st.hoverLocked) {
                st.hoverLocked = false;
                player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.55f, 1.2f);
            }
            if (grounded && st.hoverLocked && !holdingSpace) {
                st.hoverLocked = false;
            }

            // Hard altitude envelope check for Epic ceiling (> Y85) & Legendary thermal strain (Y100..Y135)
            boolean hardCeilingBreach = (curY > tier.hardCeilingY) && !player.isFlying();
            double altStressRatio = 0.0;
            if (!hardCeilingBreach && curY >= tier.thermalWarnY) {
                double span = Math.max(1.0, tier.stressMaxY - tier.thermalWarnY);
                altStressRatio = Math.max(0.0, Math.min(1.45, (curY - tier.thermalWarnY) / span));
            }

            String altBanner = null;
            if (hardCeilingBreach) {
                altBanner = "&#EF4444⚠ Y" + (int) tier.hardCeilingY + " Ceiling Limit";
                if (st.hoverLocked) {
                    st.hoverLocked = false;
                }
            } else if (tier == JetpackTier.LEGENDARY && curY >= 100.0) {
                altBanner = "&#F97316⚠ Thermal Strain Y" + (int) Math.floor(curY);
            } else if (tier == JetpackTier.EPIC && curY >= 81.0) {
                altBanner = "&#FACC15⚠ Near Y85 Limit";
            }

            boolean thrustingNow = false;
            boolean activeClimbPush = false;

            if (st.rocketBoosting) {
                if (!holdingSneak) {
                    st.rocketSneakReleased = true;
                }
                boolean manualAbort = st.rocketSneakReleased && holdingSneak && (now - st.rocketStartedAtMs) >= 350L;
                if (tier != JetpackTier.MASTERY || st.overheated || player.isFlying()
                        || curY >= st.rocketTargetY - 0.25 || now >= st.rocketEndsAtMs || manualAbort) {
                    st.rocketBoosting = false;
                    if (curY >= st.rocketTargetY - 2.0 && !st.overheated) {
                        updateHorizontalAirSteering(player, st, tier, input);
                        player.setVelocity(new Vector(st.curVx * 0.7, 0.06, st.curVz * 0.7));
                        player.setFallDistance(0.0f);
                        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.55f, 1.55f);
                        sendHudBar(player, st, tier, "&#55FF55Roof Altitude Reached", altBanner);
                    }
                } else {
                    thrustingNow = true;
                    activeClimbPush = true;
                    st.lastThrustAtMs = now;
                    st.thrustTicks++;
                    double dy = st.rocketTargetY - curY;
                    double rocketVy = dy > 14.0 ? 1.62 : Math.max(0.45, dy * 0.12);
                    updateHorizontalAirSteering(player, st, tier, input);
                    player.setVelocity(new Vector(st.curVx, rocketVy, st.curVz));
                    player.setFallDistance(0.0f);

                    Location plumeLoc = player.getLocation().add(0, 0.25, 0);
                    double ang = st.thrustTicks * 0.85;
                    Location spiralA = plumeLoc.clone().add(Math.cos(ang) * 0.45, 0.0, Math.sin(ang) * 0.45);
                    Location spiralB = plumeLoc.clone().add(-Math.cos(ang) * 0.45, 0.0, -Math.sin(ang) * 0.45);
                    plumeLoc.getWorld().spawnParticle(Particle.FLAME, plumeLoc, 6, 0.16, 0.1, 0.16, 0.03);
                    plumeLoc.getWorld().spawnParticle(Particle.END_ROD, spiralA, 1, 0.03, 0.03, 0.03, 0.01);
                    plumeLoc.getWorld().spawnParticle(Particle.END_ROD, spiralB, 1, 0.03, 0.03, 0.03, 0.01);
                    if (tickCounter % 3 == 0) {
                        spawnBoostShockwaveRing(plumeLoc, 0.95);
                        plumeLoc.getWorld().spawnParticle(Particle.CLOUD, plumeLoc, 3, 0.18, 0.08, 0.18, 0.02);
                    }
                }
            }

            if (!st.rocketBoosting && !st.overheated && (holdingSpace || st.hoverLocked) && !player.isFlying()) {
                boolean skipFuel = (player.getGameMode() == GameMode.CREATIVE);
                boolean fuelOk = skipFuel || checkAndDrainFuel(player, st, tier, now);

                if (fuelOk) {
                    thrustingNow = true;
                    st.lastThrustAtMs = now;
                    Vector vel = player.getVelocity();
                    double nextY;

                    if (holdingSpace) {
                        activeClimbPush = true;
                        st.thrustTicks++;
                        if (st.hoverLocked) {
                            st.hoverTargetY += 0.14;
                        }
                        nextY = Math.min(tier.maxAscentSpeed, Math.max(vel.getY(), 0.04) + tier.thrustAccel);
                    } else {
                        st.thrustTicks = Math.max(st.thrustTicks, 18);
                        double dy = st.hoverTargetY - curY;
                        nextY = Math.max(-0.18, Math.min(0.24, dy * 0.42 + 0.025));
                    }

                    // Epic cannot rise past Y 85 ceiling! Clamp lift smoothly downward
                    if (hardCeilingBreach) {
                        nextY = Math.min(vel.getY(), Math.min(-0.04, (tier.hardCeilingY + 0.05) - curY));
                        if (st.hoverTargetY > tier.hardCeilingY) {
                            st.hoverTargetY = tier.hardCeilingY;
                        }
                    }

                    updateHorizontalAirSteering(player, st, tier, input);
                    player.setVelocity(new Vector(st.curVx, nextY, st.curVz));
                    player.setFallDistance(0.0f);

                    double heatGain = (st.hoverLocked && !holdingSpace ? tier.hoverHeatPerSec : tier.heatGainPerSec) * 0.1;

                    // Penalty ignition spike each time player restarts thrust -> discourages tapping Spacebar repeatedly
                    if (!st.wasThrusting) {
                        heatGain += tier.ignitionHeatSpike;
                    }

                    // Apply high-altitude thermal amplification for non-insulated altitude zones
                    if (hardCeilingBreach) {
                        heatGain += 4.6; // ~46%/s thermal surge on Y85 breach -> forces fast emergency overheat
                    } else if (tier == JetpackTier.LEGENDARY && altStressRatio > 0.0) {
                        heatGain *= (1.15 + altStressRatio * 2.05);
                    } else if (tier == JetpackTier.EPIC && curY >= tier.thermalWarnY) {
                        heatGain *= 1.45;
                    }

                    heatGain *= computeHeatMitigation(player);
                    st.heat = Math.min(100.0, st.heat + heatGain);
                    if (st.heat >= 100.0) {
                        triggerOverheat(player, st, tier, now, hardCeilingBreach);
                    }
                } else {
                    st.hoverLocked = false;
                    st.thrustTicks = 0;
                    st.curVx *= 0.7;
                    st.curVz *= 0.7;
                }
            } else {
                st.thrustTicks = 0;
                st.curVx *= 0.7;
                st.curVz *= 0.7;

                // Even if thrusters aren't actively firing, exceeding Epic's Y85 ceiling or hovering inside Legendary Y100-135 adds ambient heat
                if (hardCeilingBreach && !st.overheated) {
                    st.heat = Math.min(100.0, st.heat + 3.2);
                    st.lastThrustAtMs = now;
                    if (st.heat >= 100.0) {
                        triggerOverheat(player, st, tier, now, true);
                    }
                } else if (!grounded && tier == JetpackTier.LEGENDARY && altStressRatio > 0.0 && !st.overheated) {
                    st.heat = Math.min(100.0, st.heat + (altStressRatio * 0.52) * computeHeatMitigation(player));
                    if (st.heat >= 100.0) {
                        triggerOverheat(player, st, tier, now, false);
                    }
                }
            }

            st.wasThrusting = thrustingNow;

            // Update 3D model flames on Offhand pack
            ThrusterState desiredFire = ThrusterState.OFF;
            if (thrustingNow && !st.overheated) {
                if (activeClimbPush && (grounded || st.thrustTicks <= 14)) {
                    desiredFire = ThrusterState.BOOST;
                } else {
                    desiredFire = ThrusterState.CRUISE;
                }
            }
            if (st.thrusterState != desiredFire) {
                ThrusterState prev = st.thrusterState;
                st.thrusterState = desiredFire;
                applyOffhandModelState(player, desiredFire);
                if (prev == ThrusterState.OFF && desiredFire == ThrusterState.BOOST) {
                    audioEngine.playJetpackIgnition(player, tier);
                }
            }

            // Strict cooling rules: locked for 1.4s after releasing thrust & near-zero cooling while airborne (zero in high thermal zone)
            boolean coolingAllowed = !thrustingNow
                    && st.heat > 0.0
                    && (now - st.lastThrustAtMs) >= COOL_LOCKOUT_AFTER_THRUST_MS;
            if (coolingAllowed) {
                double baseCoolRate;
                if (grounded) {
                    baseCoolRate = tier.groundCoolPerSec;
                } else if (hardCeilingBreach || curY >= tier.thermalWarnY) {
                    baseCoolRate = 0.0;
                } else {
                    baseCoolRate = tier.airCoolPerSec;
                }
                if (baseCoolRate > 0.0) {
                    double coolBonus = computeCoolingMultiplier(player);
                    st.heat = Math.max(0.0, st.heat - (baseCoolRate * coolBonus * 0.1));
                }
                // Overheat requires landing & dropping heat cleanly back below threshold before restarting
                if (st.overheated && grounded && st.heat <= OVERHEAT_UNLOCK_THRESHOLD) {
                    st.overheated = false;
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75f, 1.35f);
                    sendHudBar(player, st, tier, "&#55FF55Thrusters Cooled", altBanner);
                }
            }

            // Audio cues: rapid "pbew bew bbew bew" alarm when breaching Y85 or running dangerous high heat in Y100..135
            if (hardCeilingBreach && (thrustingNow || !grounded)) {
                audioEngine.playJetpackAltitudeAlarm(player, tickCounter, true);
                if (now - st.lastAltWarnMsgMs >= 3200L) {
                    st.lastAltWarnMsgMs = now;
                    DCMessage.sendWarning(player, tier.label + " exceeding Y" + (int) tier.hardCeilingY
                            + " limit! Emergency overheat imminent — descend!");
                }
            } else if (tier == JetpackTier.LEGENDARY && altStressRatio > 0.0 && st.heat >= 62.0 && !grounded) {
                int interval = st.heat >= 85.0 ? 2 : 4;
                if (tickCounter % interval == 0) {
                    audioEngine.playJetpackAltitudeAlarm(player, tickCounter / interval, st.heat >= 85.0);
                }
                if (now - st.lastAltWarnMsgMs >= 4500L) {
                    st.lastAltWarnMsgMs = now;
                    DCMessage.sendWarning(player, "High-altitude thermal zone (Y100–Y135)! Heat rising fast — land soon to cool.");
                }
            }

            if (thrustingNow && (tickCounter % 4 == 0)) {
                audioEngine.playJetpackThrustLoop(player, tier, desiredFire);
            } else if (st.overheated && (tickCounter % 2 == 0)) {
                player.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, player.getLocation().add(0, 1.0, 0),
                        2, 0.25, 0.18, 0.25, 0.02);
            }

            if ((thrustingNow || st.hoverLocked || st.heat >= 1.5 || st.overheated || hardCeilingBreach)
                    && (now - st.lastActionbarMs) >= 200L) {
                st.lastActionbarMs = now;
                sendHudBar(player, st, tier, null, altBanner);
            }
        }
    }

    private void updateHorizontalAirSteering(Player player, JetpackState st, JetpackTier tier, Input input) {
        double fwdInput = (input.isForward() ? 1.0 : 0.0) - (input.isBackward() ? 1.0 : 0.0);
        double strafeInput = (input.isRight() ? 1.0 : 0.0) - (input.isLeft() ? 1.0 : 0.0);

        if (fwdInput == 0.0 && strafeInput == 0.0) {
            st.curVx *= 0.80;
            st.curVz *= 0.80;
            return;
        }

        double yawRad = Math.toRadians(player.getLocation().getYaw());
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);

        double dirX = fwdX * fwdInput + rightX * strafeInput;
        double dirZ = fwdZ * fwdInput + rightZ * strafeInput;
        double len = Math.hypot(dirX, dirZ);
        if (len > 0.001) {
            dirX /= len;
            dirZ /= len;
        }

        double speedScale = tier.maxHorizontalSpeed * (input.isSprint() && fwdInput > 0 ? 1.18 : 1.0);
        double targetVx = dirX * speedScale;
        double targetVz = dirZ * speedScale;

        st.curVx = st.curVx * 0.68 + targetVx * 0.32;
        st.curVz = st.curVz * 0.68 + targetVz * 0.32;
    }

    @SuppressWarnings("UnstableApiUsage")
    private void applyOffhandModelState(Player player, ThrusterState desired) {
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (offhand.getType().isAir() || getEquippedOffhandJetpack(player) == null) return;
        ItemMeta meta = offhand.getItemMeta();
        if (meta == null) return;

        CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
        List<String> next = desired.modelKey.isEmpty() ? List.of() : List.of(desired.modelKey);
        if (Objects.equals(cmd.getStrings(), next)) return;

        cmd.setStrings(next);
        meta.setCustomModelDataComponent(cmd);
        offhand.setItemMeta(meta);
        player.getInventory().setItemInOffHand(offhand);
    }

    private void triggerOverheat(Player player, JetpackState st, JetpackTier tier, long now, boolean ceilingBreach) {
        st.overheated = true;
        st.overheatedAtMs = now;
        st.hoverLocked = false;
        st.rocketBoosting = false;
        st.wasThrusting = false;
        st.thrusterState = ThrusterState.OFF;
        applyOffhandModelState(player, ThrusterState.OFF);
        player.playSound(player.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 1.0f, 0.72f);
        audioEngine.playJetpackAltitudeAlarm(player, 0, true);
        player.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, player.getLocation().add(0, 1.1, 0), 16, 0.35, 0.3, 0.35, 0.05);
        if (ceilingBreach) {
            DCMessage.sendError(player, tier.label + " thermal overload from exceeding Y"
                    + (int) tier.hardCeilingY + "! Land until cooled below " + (int) OVERHEAT_UNLOCK_THRESHOLD + "%.");
        } else {
            DCMessage.sendWarning(player, tier.label + " overheated (100%)! Land cleanly until cooled below "
                    + (int) OVERHEAT_UNLOCK_THRESHOLD + "%.");
        }
        sendHudBar(player, st, tier, "&#EF4444Overheated", null);
    }

    private static final Particle.DustOptions BOOST_RING_ORANGE = new Particle.DustOptions(Color.fromRGB(255, 136, 18), 1.35f);

    private static void spawnBoostShockwaveRing(Location center, double radius) {
        World w = center.getWorld();
        if (w == null) return;
        for (int i = 0; i < 10; i++) {
            double a = (Math.PI * 2.0 * i) / 10.0;
            w.spawnParticle(Particle.DUST,
                    center.getX() + Math.cos(a) * radius,
                    center.getY(),
                    center.getZ() + Math.sin(a) * radius,
                    1, 0.02, 0.02, 0.02, 0.0, BOOST_RING_ORANGE);
        }
    }

    private boolean hasMicrochargeAuthorization(Player player) {
        TeleportationManager tele = plugin.getTeleportationManager();
        if (tele == null || tele.getEnergyService() == null) return true;
        return tele.getEnergyService().authorizeAbility(player);
    }

    private boolean checkAndDrainFuel(Player player, JetpackState st, JetpackTier tier, long now) {
        long intervalMs = st.hoverLocked && !player.getCurrentInput().isJump() ? 950L : 500L;
        if (now - st.lastFuelSpendMs < intervalMs) {
            return true;
        }
        TeleportationManager tele = plugin.getTeleportationManager();
        if (tele == null || tele.getEnergyService() == null) {
            st.lastFuelSpendMs = now;
            return true;
        }
        KeystoneEnergyService energy = tele.getEnergyService();
        if (!energy.authorizeAbility(player)) {
            if (now - st.lastDeniedWarnMs > 2500L) {
                st.lastDeniedWarnMs = now;
                DCMessage.sendError(player, "Jetpack thrusters sealed while Keystone Matrix is Overloaded!");
            }
            return false;
        }

        SpendResult res = energy.spend(player, SpendKind.ABILITY, tier.baseCostPerHalfSec, player.getLocation());
        st.lastFuelSpendMs = now;
        if (!res.authorized()) {
            if (now - st.lastDeniedWarnMs > 2500L) {
                st.lastDeniedWarnMs = now;
                DCMessage.sendError(player, "Out of &#FFFFFF" + KeystoneLoreTokens.MICRO_ICON + " &#FCA5A5fuel for Jetpack propulsion!");
            }
            return false;
        }
        return true;
    }

    private double computeHeatMitigation(Player player) {
        double thermal = readStat(player, ItemStat.THERMAL);
        PetManager petMgr = plugin.getPetManager();
        if (petMgr != null && "mnemic_wisp".equalsIgnoreCase(petMgr.getData(player.getUniqueId()).getActivePetId())) {
            thermal += 10.0;
        }
        return 1.0 - Math.min(0.65, thermal / 100.0);
    }

    private double computeCoolingMultiplier(Player player) {
        double thermal = readStat(player, ItemStat.THERMAL);
        PetManager petMgr = plugin.getPetManager();
        double wispBoost = (petMgr != null && "mnemic_wisp".equalsIgnoreCase(petMgr.getData(player.getUniqueId()).getActivePetId()))
                ? 0.25 : 0.0;
        return 1.0 + Math.max(0.0, thermal / 80.0) + wispBoost;
    }

    private double readStat(Player player, ItemStat stat) {
        ItemModule mod = plugin.getItemModule();
        if (mod == null || mod.getStatAggregator() == null) return 0.0;
        var snap = mod.getStatAggregator().getSnapshot(player);
        return snap != null ? snap.get(stat) : 0.0;
    }

    private void sendHudBar(Player player, JetpackState st, JetpackTier tier,
                            @Nullable String overrideBanner, @Nullable String altBanner) {
        String heatBar = buildCompactHeatBar(st.heat);
        int heatPct = (int) Math.round(st.heat);
        String modeTag;
        if (overrideBanner != null) {
            modeTag = overrideBanner;
        } else if (st.overheated) {
            modeTag = "&#EF4444Overheated";
        } else if (st.rocketBoosting) {
            modeTag = "&#FF7A00Sonic Ascent";
        } else if (altBanner != null) {
            modeTag = altBanner;
        } else if (st.thrusterState == ThrusterState.BOOST) {
            modeTag = "&#F97316Boosting";
        } else if (st.hoverLocked) {
            modeTag = "&#38BDF8Hover Lock";
        } else if (st.thrusterState == ThrusterState.CRUISE) {
            modeTag = "&#A3E635Cruising";
        } else {
            modeTag = "&#A3E635Standby";
        }

        String fuelStr = "";
        TeleportationManager tele = plugin.getTeleportationManager();
        if (tele != null) {
            KeystoneProfile kp = tele.getProfile(player.getUniqueId());
            fuelStr = " &8| &#FCD34D" + kp.getMicro() + KeystoneLoreTokens.MICRO_ICON;
        }

        player.sendActionBar(ColorUtil.colorize(
                tier.hex + tier.label + " &8• " + modeTag + " &8| " + heatBar + " &f" + heatPct + "%" + fuelStr
        ));
    }

    private static String buildCompactHeatBar(double heat) {
        double ratio = Math.max(0.0, Math.min(1.0, heat / 100.0));
        return FontImageUtil.buildHeatBar(ratio, 10);
    }

    private static boolean isGrounded(Player player) {
        if (player.isOnGround()) return true;
        Location below = player.getLocation().clone().subtract(0, 0.16, 0);
        return !below.getBlock().isPassable();
    }
}
