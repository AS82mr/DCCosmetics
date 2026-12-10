package dc.dcessentials.modules.abyssal;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import dc.dccosmetics.DCCosmetics;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Per-player isolated Abyssal Psychological Hallucination Engine (100% immune to "Particles OFF" &amp; "Fog OFF").
 * Vanishes are dead-silent to preserve mystery, NPCs track the player's eyes with real head pitch &amp; yaw,
 * and includes 5 distinct psychological phenomena:
 * {@code CHILD_RUNNER}, {@code WATCHER}, {@code MIRAGE_LANTERN}, {@code SHADOW_STALKER}, and {@code DOPPELGANGER}.
 */
public class AbyssalHallucinationService {

    public static final NamespacedKey HALLUCINATION_KEY = new NamespacedKey("dcessentials", "abyssal_hallucination");

    public enum Kind {
        CHILD_RUNNER("Child Runner"),
        WATCHER("Alley Watcher"),
        MIRAGE_LANTERN("Mirage Lantern"),
        SHADOW_STALKER("Shadow Stalker"),
        DOPPELGANGER("Mirror Doppelganger"),
        PERIPHERAL_SILHOUETTE("Peripheral Silhouette");

        public final String displayName;

        Kind(String displayName) {
            this.displayName = displayName;
        }

        public static @Nullable Kind parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "child", "kid", "runner", "child_runner" -> CHILD_RUNNER;
                case "watcher", "shadow" -> WATCHER;
                case "lantern", "wisp", "mirage", "mirage_lantern" -> MIRAGE_LANTERN;
                case "stalker", "behind", "shadow_stalker" -> SHADOW_STALKER;
                case "doppelganger", "doppleganger", "mirror", "clone", "self" -> DOPPELGANGER;
                case "peripheral", "corner", "silhouette", "peripheral_silhouette" -> PERIPHERAL_SILHOUETTE;
                default -> null;
            };
        }
    }

    private static final class ActiveHallucination {
        final UUID playerId;
        final Kind kind;
        final Entity entity;
        final long expiresAtMs;
        double curX, curY, curZ;
        double dirX, dirZ;
        int pauseTicksRemaining = -1;
        int lookGazeTicks = 0;
        int stepCount = 0;
        boolean playedEndWhisper = false;

        ActiveHallucination(UUID playerId, Kind kind, Entity entity, long now, long durationMs,
                            double x, double y, double z, double dirX, double dirZ) {
            this.playerId = playerId;
            this.kind = kind;
            this.entity = entity;
            this.expiresAtMs = now + durationMs;
            this.curX = x;
            this.curY = y;
            this.curZ = z;
            this.dirX = dirX;
            this.dirZ = dirZ;
        }
    }

    private static final String[] KID_SKIN_A = {
            "ewogICJ0aW1lc3RhbXAiIDogMTYyMDMwMzAzOTU0OCwKICAicHJvZmlsZUlkIiA6ICI1ZWE0ODg2NTg2OWI0Y2ZhOWRjNTg5YmFlZWQwNzM5MCIsCiAgInByb2ZpbGVOYW1lIiA6ICJfUllOMF8iLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOTYzZTk4NTJhZmE4YWUwODA4YjVmOWJiZDQwYzI5NjBhZjI2NWFhNmRlYTAyMjZkY2I4OWNlZWE2MDViNjkwYiIKICAgIH0KICB9Cn0=",
            "pYS3UaLevA/xSUfqMqPBUYT94lszYSNmc99HEwzB8TMzUY1G/lkLzssCVjJX3ZvnkONfYR8OlWCqx1eMrxSez2c5w+9XXHsERkqAmt10AA+6QNZ/VgdbAlAALlvq0Ynga8GYU0Oc0gloGi8ANe26mpikwDQBv2gosdDCwnJ8l27TAgqFdVcW1JWqLBMxfcp1A9f7nsaoosHhowpUzeKpCg5S5SCJgu4jbm8PxzBwTsLv0bsChhm1IT9TzRWLeR/yzD2wPzt2VwLLiwbKy9LOlP20ZJNdNA6Dm/3HgSNshbTipD8/AP6E5i0zD8dBJrknNttn9fX9XmIPOvFhPV7+xSGEmqDOBc10V3C0k/BUDXJMGh+mxcS14S6cOoWeXLOD5Uj9C5oyYPNS3r92A9LqW16KwnlFeOohBzGQaBryF7S0RG3hl5Fh8JrVCW4CmAdvlme4ivq1gv8lK13ILboUnQp31uM96OjLjr24Of7wddSeVQohDZPeE0hqp1KiUZAf/0qveiWp59zDpxieWPONE1q85xKL9YqOiabigBM1a43yYzZcaLczCgtYuBz5muKZr41WErXDu/aUrH1OUWYbVR4N1LLs7A3tPpHANpQoNi9KUR0JsOMTq2Gj/W699e1X0Jg/5LCj9YrVQ4i7KAyVtWAfu7DHyryqIuBmsQgWwRo="
    };
    private static final String[] KID_SKIN_B = {
            "ewogICJ0aW1lc3RhbXAiIDogMTY4ODQ1MTUzNTgxNywKICAicHJvZmlsZUlkIiA6ICI3NTE0NDQ4MTkxZTY0NTQ2OGM5NzM5YTZlMzk1N2JlYiIsCiAgInByb2ZpbGVOYW1lIiA6ICJUaGFua3NNb2phbmciLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvM2YyMTQ1YTIzZGZhZDA3NjQ1NDQyZTFhODhlMmE0Mzg5NjVmZTQ1OWRhNGQ3MzllMTE0YjBhZjkwMTRmYjg2YyIKICAgIH0KICB9Cn0=",
            "SVZCC6UbW0Im7TbiySxFOoz0QzglcgqT6imdI3BUl28jOaelU75aZ2VSdT/jdZKyAgeoeYbf8+9EhU9bNjmXSmcJWFE+fsUv8LhS+HDDqmYu37oF72QJ8jvsRN2leJKA4e1ovgJxcF4nM61QDWRRA/UUkNe9PgCPsGnlQa0Gu7t70fbv3LHYTGr2VeciwESC5FjKN/v0O+LdKqsKULP3lmGcBNfm3HqylGn7SdBr/Hj9e2iZY97zY2TL00crxbcrW9Ldi+otCqrEwaUpD+qyOQa807qhQ/sEMgLEL43Nyn7nzIfkaKp+75bofM1m+awKAPardtKWjUHPTxuHR22RpIj4/QTKgY0orVDDt20YSutmNBirurnVfGpkfMCoq2FaUEkmG98w5FDOuqw6YyPuz5zBARtr6bNgCx2LtGXtufQuHXo8Vf7tL4r05msm3NFyF0UcweipxitEGKKXn6DK4Wb09DIF9EnHqWNhN2fUFvOc2FcB6P+xw6ASjzm7MEjwP55Hz7Cr3V6OBAXjv1dZblmp+PPJbjqrg1L117MdXej6Kw98yjpYpp6GpeR0hYNn51uVBx2GYzLQzbuBcboH5Jpthw24zHzMjgL92nrYgoUVbKrOzROwSmytbmrqm5qI5W9ygbaM6DrFHIjwAzHgYxBL76Lq/M9H96/8pG8hu/I="
    };
    private static final String[] WATCHER_SKIN = {
            "ewogICJ0aW1lc3RhbXAiIDogMTYzMDMxNjkxMjk5NywKICAicHJvZmlsZUlkIiA6ICJmMTA0NzMxZjljYTU0NmI0OTkzNjM4NTlkZWY5N2NjNiIsCiAgInByb2ZpbGVOYW1lIiA6ICJ6aWFkODciLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTljZGY3YmNkZjQ2OGYzY2YwYWQ2YmQxM2NlYWNlODE1MzI2Nzg3NjU1MmRmYTFlMGZlOGZmNThiOTk1MjI2MSIKICAgIH0KICB9Cn0=",
            "T4tbMxrkEcJRT/HetjdDVSrwsEsr6l4qlGt0iFDm1SpfjGgQ4U/VNsEnlsjbrLzXnqYsjWEpb1zMZ6qwQMwXaNUMVY/mTJvNQ8t9F/1itBcb6bsYjrOCc7AYf3yL7X5sRzBJFlqTyh9zMbJG3NoAwh71IEjdeQUpP5ADzVKR3dGn3h/1xL4D1tm5j1qRk93kuc200p55wgR0z+O+A4x8phRPMFStkuRxruIpGeGApu5euP+6r29mLeKKfs6Mk/CM1ABy1ZEd/qE9r2im1yiLUdzY2vUc55yfnPlIrc04dShVMROdxgHbKk03EFeRhddcNMNtoMY+nR/0jZLVvvDNC7yMgmW5RqHA0kmCuLPdBfsQ0AGnii+i8bUgrV31ePboemgI6p1+VM8aCfiFepW9j6noNwHozTEKP1BXKxTsUbVzau5LKRR7fIdg9tzExUiz3AIq1vlRC16TGSvk3N2dYNI85nwgCnEefYznzVvtsxUiQW4tqIuZ5H/d1xU/zqulKfHiwn2cqMcRGMXAyK+2xB3tVk1vxftYGK1vPwkymzddMcyieZQLUPCP7buMGRHenqFmuRK7kijc0Nehs/xAYCSYM1QWlkyAphrsYEpZsb2H8HNeEQCofffyaC2WUA9httin4PSqXHJ+JL/Dy2K1wCiItwHhqoVu1H3+fY/WZSg="
    };

    private static final String[] CHILD_WHISPERS = {
            "...did you hear me...?",
            "...follow the glass...",
            "...not everyone woke up...",
            "...we used to play here...",
            "...don't turn around..."
    };

    private static final String[] STALKER_WHISPERS = {
            "...it was standing right behind you...",
            "...something is breathing down your neck...",
            "...don't look back too fast..."
    };

    private static final String[] DOPPEL_WHISPERS = {
            "...did we switch places...?",
            "...which one of us fell down here...?",
            "...your mask remembers my face..."
    };

    private final DCCosmetics plugin;
    private final AbyssalConfig config;
    private final @Nullable AbyssalHazePacketRenderer hazeRenderer;
    private final Map<UUID, ActiveHallucination> active = new ConcurrentHashMap<>();
    private final Map<UUID, Long> nextTriggerMs = new ConcurrentHashMap<>();
    private BukkitTask task;

    public AbyssalHallucinationService(DCCosmetics plugin, AbyssalConfig config,
                                       @Nullable AbyssalHazePacketRenderer hazeRenderer) {
        this.plugin = plugin;
        this.config = config;
        this.hazeRenderer = hazeRenderer;
    }

    public void start() {
        stop();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 2L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (UUID uid : new ArrayList<>(active.keySet())) {
            cleanupPlayer(uid);
        }
        active.clear();
        nextTriggerMs.clear();
    }

    public void cleanupPlayer(UUID uid) {
        ActiveHallucination hal = active.remove(uid);
        if (hal != null && hal.entity.isValid()) {
            hal.entity.remove();
        }
        nextTriggerMs.remove(uid);
    }

    public boolean triggerHallucination(Player player, @Nullable Kind forcedKind) {
        return triggerHallucinationDetailed(player, forcedKind) != null;
    }

    public @Nullable String triggerHallucinationDetailed(Player player, @Nullable Kind forcedKind) {
        if (player == null || !player.isOnline()) return null;
        cleanupPlayer(player.getUniqueId());

        Kind kind = forcedKind != null ? forcedKind : pickWeightedKind();
        boolean spawned = switch (kind) {
            case CHILD_RUNNER -> spawnChildRunner(player);
            case WATCHER -> spawnWatcher(player);
            case MIRAGE_LANTERN -> spawnMirageLantern(player);
            case SHADOW_STALKER -> spawnShadowStalker(player);
            case DOPPELGANGER -> spawnDoppelganger(player);
            case PERIPHERAL_SILHOUETTE -> spawnPeripheralSilhouette(player);
        };
        if (spawned) {
            nextTriggerMs.put(player.getUniqueId(), System.currentTimeMillis() + ThreadLocalRandom.current().nextLong(24_000L, 44_000L));
            ActiveHallucination hal = active.get(player.getUniqueId());
            if (hal != null) {
                return kind.displayName + " @ " + (int) Math.floor(hal.curX) + "," + (int) Math.floor(hal.curY) + "," + (int) Math.floor(hal.curZ);
            }
            return kind.displayName;
        }
        return null;
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uid = player.getUniqueId();
            if (!config.isInAbyssalDimension(player) || !config.isAtmosphereEnabled()) {
                if (active.containsKey(uid) || nextTriggerMs.containsKey(uid)) {
                    cleanupPlayer(uid);
                }
                continue;
            }

            ActiveHallucination cur = active.get(uid);
            if (cur != null) {
                tickActive(player, cur, now);
                continue;
            }

            Long nextAt = nextTriggerMs.get(uid);
            if (nextAt == null) {
                nextTriggerMs.put(uid, now + ThreadLocalRandom.current().nextLong(14_000L, 26_000L));
            } else if (now >= nextAt) {
                if (!triggerHallucination(player, null)) {
                    nextTriggerMs.put(uid, now + 6000L);
                }
            }
        }
    }

    private void tickActive(Player player, ActiveHallucination hal, long now) {
        if (!hal.entity.isValid() || hal.entity.getWorld() != player.getWorld() || now >= hal.expiresAtMs) {
            silentVanish(player, hal);
            return;
        }

        hal.stepCount++;
        double distSq = player.getLocation().distanceSquared(new Location(player.getWorld(), hal.curX, hal.curY, hal.curZ));

        switch (hal.kind) {
            case CHILD_RUNNER -> {
                if (hal.pauseTicksRemaining > 0) {
                    hal.pauseTicksRemaining--;
                    faceEyes(hal, player.getEyeLocation());
                    if (hal.pauseTicksRemaining == 0) {
                        silentVanish(player, hal);
                    }
                    return;
                }
                if (distSq < 5.0 * 5.0 || hal.stepCount >= 34) {
                    hal.pauseTicksRemaining = 11;
                    faceEyes(hal, player.getEyeLocation());
                    playWhisper(player, hal, CHILD_WHISPERS);
                    return;
                }

                double speed = 0.25;
                double nx = hal.curX + hal.dirX * speed;
                double nz = hal.curZ + hal.dirZ * speed;
                Integer groundY = findSurfaceY(player.getWorld(), (int) Math.floor(nx), (int) Math.round(hal.curY), (int) Math.floor(nz), 3);
                if (groundY != null) {
                    hal.curY = groundY;
                }
                hal.curX = nx;
                hal.curZ = nz;
                float yaw = (float) Math.toDegrees(Math.atan2(-hal.dirX, hal.dirZ));
                Location nextLoc = new Location(player.getWorld(), hal.curX, hal.curY, hal.curZ, yaw, -4f);
                hal.entity.teleport(nextLoc);

                if (hal.entity instanceof Mannequin man && hal.stepCount % 3 == 0) {
                    man.swingMainHand();
                }
                if (hal.stepCount % 4 == 0) {
                    player.playSound(nextLoc, Sound.BLOCK_STONE_STEP, 0.55f, 1.48f);
                }
            }
            case WATCHER -> {
                faceEyes(hal, player.getEyeLocation());
                double dot = computeLookDot(player, hal);
                if (dot > 0.93) {
                    hal.lookGazeTicks++;
                } else {
                    hal.lookGazeTicks = 0;
                }
                if (distSq < 6.5 * 6.5 || (hal.stepCount > 14 && hal.lookGazeTicks >= 11)) {
                    playWhisper(player, hal, CHILD_WHISPERS);
                    silentVanish(player, hal);
                }
            }
            case SHADOW_STALKER -> {
                faceEyes(hal, player.getEyeLocation());
                double dot = computeLookDot(player, hal);
                if (dot < 0.25 && distSq > 4.2 * 4.2 && hal.stepCount % 3 == 0) {
                    // Creeping slow footsteps directly behind the player's back while they aren't looking
                    Vector toward = player.getLocation().toVector().subtract(new Vector(hal.curX, hal.curY, hal.curZ)).setY(0);
                    if (toward.lengthSquared() > 0.25) {
                        toward.normalize().multiply(0.32);
                        hal.curX += toward.getX();
                        hal.curZ += toward.getZ();
                        Integer gy = findSurfaceY(player.getWorld(), (int) Math.floor(hal.curX), (int) Math.round(hal.curY), (int) Math.floor(hal.curZ), 3);
                        if (gy != null) hal.curY = gy;
                        Location next = new Location(player.getWorld(), hal.curX, hal.curY, hal.curZ);
                        hal.entity.teleport(next);
                        faceEyes(hal, player.getEyeLocation());
                        player.playSound(next, Sound.BLOCK_SCULK_STEP, 0.6f, 0.65f);
                        if (hal.stepCount % 12 == 0) {
                            player.playSound(next, Sound.ENTITY_WARDEN_HEARTBEAT, 0.4f, 0.8f);
                        }
                    }
                }
                if (dot > 0.86) {
                    hal.lookGazeTicks++;
                    if (hal.lookGazeTicks == 2) {
                        playWhisper(player, hal, STALKER_WHISPERS);
                    }
                    if (hal.lookGazeTicks >= 9) {
                        silentVanish(player, hal);
                    }
                } else if (distSq < 3.5 * 3.5) {
                    playWhisper(player, hal, STALKER_WHISPERS);
                    silentVanish(player, hal);
                }
            }
            case DOPPELGANGER -> {
                faceEyes(hal, player.getEyeLocation());
                if (hal.stepCount == 12 && hal.entity instanceof Mannequin man) {
                    man.swingMainHand();
                }
                double dot = computeLookDot(player, hal);
                if (dot > 0.92) {
                    hal.lookGazeTicks++;
                } else {
                    hal.lookGazeTicks = 0;
                }
                if (distSq < 5.5 * 5.5 || (hal.stepCount > 18 && hal.lookGazeTicks >= 12)) {
                    playWhisper(player, hal, DOPPEL_WHISPERS);
                    silentVanish(player, hal, true);
                }
            }
            case PERIPHERAL_SILHOUETTE -> {
                faceEyes(hal, player.getEyeLocation());
                double dot = computeLookDot(player, hal);
                // Dissolve smoothly within <= 0.4s (4-7 two-tick steps) once player turns toward peripheral zone (< 52 deg)
                if (dot > 0.62) {
                    hal.lookGazeTicks++;
                    if (hal.lookGazeTicks >= (dot > 0.88 ? 4 : 7)) {
                        silentVanish(player, hal, true);
                    }
                } else {
                    hal.lookGazeTicks = 0;
                }
            }
            case MIRAGE_LANTERN -> {
                double t = hal.stepCount * 0.16;
                hal.curX += hal.dirX * 0.15;
                hal.curZ += hal.dirZ * 0.15;
                double bobY = hal.curY + Math.sin(t) * 0.45;
                hal.entity.teleport(new Location(player.getWorld(), hal.curX, bobY, hal.curZ));
                if (distSq < 4.5 * 4.5) {
                    silentVanish(player, hal);
                }
            }
        }
    }

    private boolean spawnChildRunner(Player player) {
        Location spot = findSpot(player, 9.0, 17.0, 48.0, false, true);
        if (spot == null) return false;

        Vector forward = player.getLocation().getDirection().setY(0);
        if (forward.lengthSquared() < 0.01) forward = new Vector(0, 0, 1);
        forward.normalize();
        Vector across = new Vector(-forward.getZ(), 0, forward.getX());
        if (ThreadLocalRandom.current().nextBoolean()) across.multiply(-1);
        Vector moveDir = across.multiply(0.85).add(forward.clone().multiply(0.45)).normalize();

        String[] skin = ThreadLocalRandom.current().nextBoolean() ? KID_SKIN_A : KID_SKIN_B;
        float yaw = (float) Math.toDegrees(Math.atan2(-moveDir.getX(), moveDir.getZ()));
        Location spawnLoc = spot.clone();
        spawnLoc.setYaw(yaw);

        LivingEntity kid = spawnIsolatedFigure(player, spawnLoc, skin, null, 0.56, Color.fromRGB(58, 46, 98), true);
        if (kid == null) return false;

        active.put(player.getUniqueId(), new ActiveHallucination(
                player.getUniqueId(), Kind.CHILD_RUNNER, kid, System.currentTimeMillis(), 5600L,
                spawnLoc.getX(), spawnLoc.getY(), spawnLoc.getZ(), moveDir.getX(), moveDir.getZ()
        ));

        player.playSound(spawnLoc, Sound.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM, 0.7f, 1.55f);
        if (config.isCustomSoundsEnabled()) {
            player.playSound(spawnLoc, "scenes:abyssal_memory_chime", SoundCategory.MASTER, 0.65f, 1.35f);
        }
        return true;
    }

    private boolean spawnWatcher(Player player) {
        Location spot = findSpot(player, 11.0, 20.0, 38.0, false, true);
        if (spot == null) return false;

        Location spawnLoc = spot.clone();
        LivingEntity watcher = spawnIsolatedFigure(player, spawnLoc, WATCHER_SKIN, null, 1.04, Color.fromRGB(20, 16, 40), false);
        if (watcher == null) return false;

        ActiveHallucination hal = new ActiveHallucination(
                player.getUniqueId(), Kind.WATCHER, watcher, System.currentTimeMillis(), 7600L,
                spawnLoc.getX(), spawnLoc.getY(), spawnLoc.getZ(), 0, 0
        );
        faceEyes(hal, player.getEyeLocation());
        active.put(player.getUniqueId(), hal);

        player.playSound(spawnLoc, Sound.BLOCK_PORTAL_AMBIENT, 0.3f, 1.45f);
        return true;
    }

    private boolean spawnShadowStalker(Player player) {
        Location spot = findSpot(player, 7.5, 11.5, 36.0, true, true);
        if (spot == null) return false;

        Location spawnLoc = spot.clone();
        LivingEntity stalker = spawnIsolatedFigure(player, spawnLoc, WATCHER_SKIN, null, 1.08, Color.fromRGB(12, 10, 22), false);
        if (stalker == null) return false;

        ActiveHallucination hal = new ActiveHallucination(
                player.getUniqueId(), Kind.SHADOW_STALKER, stalker, System.currentTimeMillis(), 9000L,
                spawnLoc.getX(), spawnLoc.getY(), spawnLoc.getZ(), 0, 0
        );
        faceEyes(hal, player.getEyeLocation());
        active.put(player.getUniqueId(), hal);

        player.playSound(spawnLoc, Sound.ENTITY_WARDEN_HEARTBEAT, 0.45f, 0.78f);
        if (config.isCustomSoundsEnabled()) {
            player.playSound(spawnLoc, "scenes:abyssal_dream_whisper", SoundCategory.MASTER, 0.7f, 0.85f);
        }
        return true;
    }

    private boolean spawnDoppelganger(Player player) {
        Location spot = findSpot(player, 10.0, 15.0, 32.0, false, true);
        if (spot == null) return false;

        Location spawnLoc = spot.clone();
        LivingEntity clone = spawnIsolatedFigure(player, spawnLoc, null, player.getPlayerProfile(), 1.0, Color.fromRGB(48, 36, 82), false);
        if (clone == null) return false;

        // Mirror player's currently equipped Dive Armor & Offhand onto their own doppelganger
        EntityEquipment eq = clone.getEquipment();
        if (eq != null) {
            var inv = player.getInventory();
            if (inv.getHelmet() != null) eq.setHelmet(inv.getHelmet().clone());
            if (inv.getChestplate() != null) eq.setChestplate(inv.getChestplate().clone());
            if (inv.getLeggings() != null) eq.setLeggings(inv.getLeggings().clone());
            if (inv.getBoots() != null) eq.setBoots(inv.getBoots().clone());
            if (!inv.getItemInOffHand().getType().isAir()) eq.setItemInOffHand(inv.getItemInOffHand().clone());
        }

        ActiveHallucination hal = new ActiveHallucination(
                player.getUniqueId(), Kind.DOPPELGANGER, clone, System.currentTimeMillis(), 8200L,
                spawnLoc.getX(), spawnLoc.getY(), spawnLoc.getZ(), 0, 0
        );
        faceEyes(hal, player.getEyeLocation());
        active.put(player.getUniqueId(), hal);

        player.playSound(spawnLoc, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.65f, 0.65f);
        return true;
    }

    /**
     * Spawns a stalking NPC silhouette strictly in peripheral vision (70-110 degrees off crosshair).
     */
    private boolean spawnPeripheralSilhouette(Player player) {
        Location spot = findPeripheralSpot(player, 8.0, 14.0);
        if (spot == null) return false;

        Location spawnLoc = spot.clone();
        LivingEntity figure = spawnIsolatedFigure(player, spawnLoc, WATCHER_SKIN, null, 1.04, Color.fromRGB(16, 14, 28), false);
        if (figure == null) return false;

        ActiveHallucination hal = new ActiveHallucination(
                player.getUniqueId(), Kind.PERIPHERAL_SILHOUETTE, figure, System.currentTimeMillis(), 10_000L,
                spawnLoc.getX(), spawnLoc.getY(), spawnLoc.getZ(), 0, 0
        );
        faceEyes(hal, player.getEyeLocation());
        active.put(player.getUniqueId(), hal);
        return true;
    }

    private boolean spawnMirageLantern(Player player) {
        Location spot = findSpot(player, 9.0, 16.0, 42.0, false, true);
        if (spot == null) return false;

        Vector forward = player.getLocation().getDirection().setY(0);
        if (forward.lengthSquared() < 0.01) forward = new Vector(0, 0, 1);
        Vector across = new Vector(-forward.getZ(), 0, forward.getX()).normalize();
        if (ThreadLocalRandom.current().nextBoolean()) across.multiply(-1);

        Location spawnLoc = spot.clone().add(0, 1.4, 0);
        BlockDisplay display = spawnLoc.getWorld().spawn(spawnLoc, BlockDisplay.class, bd -> {
            bd.getPersistentDataContainer().set(HALLUCINATION_KEY, PersistentDataType.BYTE, (byte) 1);
            bd.setVisibleByDefault(false);
            bd.setPersistent(false);
            bd.setBlock(Material.SOUL_LANTERN.createBlockData());
            bd.setBrightness(new Display.Brightness(15, 15));
            bd.setTeleportDuration(3);
            bd.setViewRange(64.0f);
            bd.setTransformation(new Transformation(
                    new Vector3f(-0.27f, -0.27f, -0.27f),
                    new Quaternionf(),
                    new Vector3f(0.55f, 0.55f, 0.55f),
                    new Quaternionf()
            ));
        });
        revealToViewer(player, display);

        active.put(player.getUniqueId(), new ActiveHallucination(
                player.getUniqueId(), Kind.MIRAGE_LANTERN, display, System.currentTimeMillis(), 5000L,
                spawnLoc.getX(), spawnLoc.getY(), spawnLoc.getZ(), across.getX(), across.getZ()
        ));

        player.playSound(spawnLoc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 0.9f);
        return true;
    }

    private @Nullable LivingEntity spawnIsolatedFigure(Player viewer, Location loc, @Nullable String[] skinPair,
                                                       @Nullable PlayerProfile directProfile, double scale,
                                                       Color cloakColor, boolean childScale) {
        try {
            Mannequin man = loc.getWorld().spawn(loc, Mannequin.class, m -> {
                m.getPersistentDataContainer().set(HALLUCINATION_KEY, PersistentDataType.BYTE, (byte) 1);
                m.setVisibleByDefault(false);
                m.setPersistent(false);
                m.setInvulnerable(true);
                m.setSilent(true);
                m.setImmovable(true);
                m.setDescription(Component.empty());

                PlayerProfile prof = directProfile;
                if (prof == null && skinPair != null) {
                    prof = Bukkit.createProfile(UUID.randomUUID(), "Echo");
                    prof.setProperty(new ProfileProperty("textures", skinPair[0], skinPair[1]));
                }
                if (prof != null) {
                    m.setProfile(ResolvableProfile.resolvableProfile(prof));
                }

                AttributeInstance sc = m.getAttribute(Attribute.SCALE);
                if (sc != null) {
                    sc.setBaseValue(scale);
                }

                if (directProfile == null) {
                    EntityEquipment eq = m.getEquipment();
                    eq.setChestplate(tintedLeather(Material.LEATHER_CHESTPLATE, cloakColor));
                    eq.setLeggings(tintedLeather(Material.LEATHER_LEGGINGS, cloakColor));
                    eq.setBoots(tintedLeather(Material.LEATHER_BOOTS, cloakColor));
                }
            });
            if (man.isValid()) {
                revealToViewer(viewer, man);
                return man;
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[AbyssalHallucination] Mannequin spawn fell back to ArmorStand: " + t.getMessage());
        }

        try {
            ArmorStand stand = loc.getWorld().spawn(loc, ArmorStand.class, as -> {
                as.getPersistentDataContainer().set(HALLUCINATION_KEY, PersistentDataType.BYTE, (byte) 1);
                as.setVisibleByDefault(false);
                as.setPersistent(false);
                as.setInvulnerable(true);
                as.setGravity(false);
                as.setSmall(childScale);
                as.setBasePlate(false);
                as.setArms(true);

                ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                if (head.getItemMeta() instanceof SkullMeta sm) {
                    PlayerProfile prof = directProfile;
                    if (prof == null && skinPair != null) {
                        prof = Bukkit.createProfile(UUID.randomUUID(), "Echo");
                        prof.setProperty(new ProfileProperty("textures", skinPair[0], skinPair[1]));
                    }
                    if (prof != null) sm.setPlayerProfile(prof);
                    head.setItemMeta(sm);
                }
                EntityEquipment eq = as.getEquipment();
                if (eq != null) {
                    eq.setHelmet(head);
                    eq.setChestplate(tintedLeather(Material.LEATHER_CHESTPLATE, cloakColor));
                    eq.setLeggings(tintedLeather(Material.LEATHER_LEGGINGS, cloakColor));
                    eq.setBoots(tintedLeather(Material.LEATHER_BOOTS, cloakColor));
                }
            });
            if (stand.isValid()) {
                revealToViewer(viewer, stand);
                return stand;
            }
        } catch (Throwable t2) {
            plugin.getLogger().warning("[AbyssalHallucination] ArmorStand fallback failed: " + t2.getMessage());
        }
        return null;
    }

    private void revealToViewer(Player viewer, Entity ent) {
        viewer.showEntity(plugin, ent);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (viewer.isOnline() && ent.isValid()) {
                viewer.showEntity(plugin, ent);
            }
        }, 1L);
    }

    private void playWhisper(Player player, ActiveHallucination hal, String[] pool) {
        if (hal.playedEndWhisper) return;
        hal.playedEndWhisper = true;
        Location fx = new Location(player.getWorld(), hal.curX, hal.curY + 1.0, hal.curZ);
        if (config.isCustomSoundsEnabled()) {
            player.playSound(fx, "scenes:abyssal_dream_whisper", SoundCategory.MASTER, 0.72f, 1.05f);
        }
        String whisper = pool[ThreadLocalRandom.current().nextInt(pool.length)];
        player.showTitle(Title.title(
                Component.empty(),
                dc.dcessentials.core.util.ColorUtil.toComponent("&#C4B5FD&o" + whisper),
                Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(1300), Duration.ofMillis(700))
        ));
    }

    private void silentVanish(Player player, ActiveHallucination hal) {
        silentVanish(player, hal, false);
    }

    /**
     * Dead-silent vanish (zero pop/beep sound) so hallucinations feel uncanny &amp; unexplained.
     */
    private void silentVanish(Player player, ActiveHallucination hal, boolean mistDissolve) {
        active.remove(player.getUniqueId(), hal);
        if (mistDissolve && config.isVfxMistAndFogEnabled() && hazeRenderer != null) {
            hazeRenderer.spawnDissolveMistBurst(player, new Location(player.getWorld(), hal.curX, hal.curY, hal.curZ));
        }
        if (hal.entity.isValid()) {
            hal.entity.remove();
        }
    }

    private static double computeLookDot(Player player, ActiveHallucination hal) {
        Vector toEnt = new Vector(hal.curX - player.getEyeLocation().getX(),
                (hal.curY + 1.35) - player.getEyeLocation().getY(),
                hal.curZ - player.getEyeLocation().getZ()).normalize();
        return player.getEyeLocation().getDirection().normalize().dot(toEnt);
    }

    private static void faceEyes(ActiveHallucination hal, Location targetEye) {
        double eyeHeight = hal.kind == Kind.CHILD_RUNNER ? 0.92 : 1.62;
        double dx = targetEye.getX() - hal.curX;
        double dy = targetEye.getY() - (hal.curY + eyeHeight);
        double dz = targetEye.getZ() - hal.curZ;
        double horiz = Math.hypot(dx, dz);
        if (horiz < 0.05) return;

        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(-Math.atan2(dy, horiz));
        Location loc = hal.entity.getLocation();
        loc.setYaw(yaw);
        loc.setPitch(pitch);
        hal.entity.teleport(loc);
    }

    private static @Nullable Location findSpot(Player player, double minDist, double maxDist,
                                               double maxHalfAngleDeg, boolean behindPlayer, boolean allowMidAirFallback) {
        Location eye = player.getLocation();
        World w = eye.getWorld();
        if (w == null) return null;
        double baseYaw = Math.toRadians(eye.getYaw() + (behindPlayer ? 180.0 : 0.0));
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        for (int attempt = 0; attempt < 18; attempt++) {
            double offsetDeg = (attempt < 4) ? rng.nextDouble(-18.0, 18.0) : rng.nextDouble(-maxHalfAngleDeg, maxHalfAngleDeg);
            double rad = baseYaw + Math.toRadians(offsetDeg);
            double dist = rng.nextDouble(minDist, maxDist);
            double x = eye.getX() - Math.sin(rad) * dist;
            double z = eye.getZ() + Math.cos(rad) * dist;
            Integer y = findSurfaceY(w, (int) Math.floor(x), eye.getBlockY(), (int) Math.floor(z), 14);
            if (y != null) {
                return new Location(w, Math.floor(x) + 0.5, y, Math.floor(z) + 0.5);
            }
        }
        if (allowMidAirFallback) {
            double dist = (minDist + maxDist) * 0.48;
            double x = eye.getX() - Math.sin(baseYaw) * dist;
            double z = eye.getZ() + Math.cos(baseYaw) * dist;
            return new Location(w, x, eye.getY(), z);
        }
        return null;
    }

    private static @Nullable Integer findSurfaceY(World w, int bx, int refY, int bz, int maxSearchDelta) {
        for (int dy = 0; dy <= maxSearchDelta; dy++) {
            int[] checks = (dy == 0) ? new int[]{refY} : new int[]{refY + dy, refY - dy};
            for (int y : checks) {
                if (y <= w.getMinHeight() + 2 || y >= w.getMaxHeight() - 3) continue;
                Block feet = w.getBlockAt(bx, y, bz);
                Block head = w.getBlockAt(bx, y + 1, bz);
                Block floor = w.getBlockAt(bx, y - 1, bz);
                if (feet.isPassable() && !feet.isLiquid()
                        && head.isPassable() && !head.isLiquid()
                        && floor.getType().isSolid()) {
                    return y;
                }
            }
        }
        return null;
    }

    private static ItemStack tintedLeather(Material mat, Color col) {
        ItemStack st = new ItemStack(mat);
        if (st.getItemMeta() instanceof LeatherArmorMeta meta) {
            meta.setColor(col);
            st.setItemMeta(meta);
        }
        return st;
    }

    private static @Nullable Location findPeripheralSpot(Player player, double minDist, double maxDist) {
        Location eye = player.getLocation();
        World w = eye.getWorld();
        if (w == null) return null;
        double baseYaw = Math.toRadians(eye.getYaw());
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        for (int attempt = 0; attempt < 18; attempt++) {
            double side = rng.nextBoolean() ? 1.0 : -1.0;
            double offsetDeg = side * rng.nextDouble(70.0, 110.0);
            double rad = baseYaw + Math.toRadians(offsetDeg);
            double dist = rng.nextDouble(minDist, maxDist);
            double x = eye.getX() - Math.sin(rad) * dist;
            double z = eye.getZ() + Math.cos(rad) * dist;
            Integer y = findSurfaceY(w, (int) Math.floor(x), eye.getBlockY(), (int) Math.floor(z), 12);
            if (y != null) {
                return new Location(w, Math.floor(x) + 0.5, y, Math.floor(z) + 0.5);
            }
        }
        double side = rng.nextBoolean() ? 1.0 : -1.0;
        double rad = baseYaw + Math.toRadians(side * 88.0);
        double dist = (minDist + maxDist) * 0.5;
        return new Location(w, eye.getX() - Math.sin(rad) * dist, eye.getY(), eye.getZ() + Math.cos(rad) * dist);
    }

    private static Kind pickWeightedKind() {
        int roll = ThreadLocalRandom.current().nextInt(100);
        if (roll < 26) return Kind.PERIPHERAL_SILHOUETTE;
        if (roll < 52) return Kind.CHILD_RUNNER;
        if (roll < 68) return Kind.WATCHER;
        if (roll < 82) return Kind.SHADOW_STALKER;
        if (roll < 92) return Kind.DOPPELGANGER;
        return Kind.MIRAGE_LANTERN;
    }
}
