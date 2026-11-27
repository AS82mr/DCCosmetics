package dc.dcessentials.modules.npc.venue;

import net.citizensnpcs.api.ai.NavigatorParameters;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

/**
 * Shared long-range, stair-safe Citizens pathfinding &amp; smooth stepping helper
 * used by DCNPC stage transitions, patrol loops, and autonomous club/venue NPCs.
 */
public final class NpcNavHelper {

    private static final double DEFAULT_SEGMENT_LEN = 22.0;

    private NpcNavHelper() {}

    /**
     * Configures Citizens Navigator parameters so long-distance walks don't prematurely
     * cancel, freeze on stairs/slabs, or throttle down mid-route.
     */
    public static void configureNavigator(NPC npc, float speed) {
        if (npc == null) return;
        NavigatorParameters params = npc.getNavigator().getDefaultParameters();
        params.baseSpeed(speed)
                .range(128.0f)
                .distanceMargin(0.95)
                .pathDistanceMargin(1.25)
                .stationaryTicks(120)
                .avoidWater(false)
                .useNewPathfinder(true)
                .stuckAction(null);
    }

    /**
     * Computes a responsive intermediate target along the route if {@code finalDest}
     * is farther than 22 blocks so Citizens A* solves fast without stalling or slowing down.
     */
    public static Location computeSubTarget(Location from, Location finalDest) {
        if (from == null || finalDest == null || from.getWorld() == null
                || !from.getWorld().equals(finalDest.getWorld())) {
            return finalDest;
        }
        double dx = finalDest.getX() - from.getX();
        double dz = finalDest.getZ() - from.getZ();
        double horizSq = (dx * dx) + (dz * dz);
        if (horizSq <= DEFAULT_SEGMENT_LEN * DEFAULT_SEGMENT_LEN) {
            return finalDest;
        }
        double dist = Math.sqrt(horizSq);
        double ratio = DEFAULT_SEGMENT_LEN / dist;
        double sx = from.getX() + (dx * ratio);
        double sz = from.getZ() + (dz * ratio);
        double expectedY = from.getY() + ((finalDest.getY() - from.getY()) * ratio);
        World w = from.getWorld();
        int chunkX = ((int) Math.floor(sx)) >> 4;
        int chunkZ = ((int) Math.floor(sz)) >> 4;
        if (!w.isChunkLoaded(chunkX, chunkZ)) {
            w.getChunkAt(chunkX, chunkZ);
        }
        double standY = findWalkableY(w, (int) Math.floor(sx), (int) Math.round(expectedY), (int) Math.floor(sz), 4);
        Location sub = new Location(w, Math.floor(sx) + 0.5, standY, Math.floor(sz) + 0.5);
        sub.setDirection(new Vector(dx, 0, dz));
        return sub;
    }

    /**
     * Navigates smoothly using segmented A* checkpoints toward {@code finalDest}.
     */
    public static void navigateSegmented(NPC npc, Location finalDest, float speed) {
        if (npc == null || !npc.isSpawned() || npc.getEntity() == null || finalDest == null) return;
        configureNavigator(npc, speed);
        Location from = npc.getEntity().getLocation();
        Location sub = computeSubTarget(from, finalDest);
        if (sub.getWorld() != null) {
            int cx = sub.getBlockX() >> 4;
            int cz = sub.getBlockZ() >> 4;
            if (!sub.getWorld().isChunkLoaded(cx, cz)) {
                sub.getWorld().getChunkAt(cx, cz);
            }
        }
        npc.getNavigator().setTarget(sub);
    }

    /**
     * Terrain-aware brisk step fallback when Citizens A* stalls on stairs, carpets, or tight doors.
     * Moves at full walking pace horizontally while snapping Y onto walkable steps (-2..+1.5 blocks).
     */
    public static boolean stepBriskToward(NPC npc, Location target, double stepLength) {
        if (npc == null || !npc.isSpawned() || npc.getEntity() == null || target == null) return false;
        Entity ent = npc.getEntity();
        Location cur = ent.getLocation();
        if (cur.getWorld() == null || !cur.getWorld().equals(target.getWorld())) return false;

        Vector dir = target.toVector().subtract(cur.toVector());
        dir.setY(0);
        double horizLen = dir.length();
        if (horizLen < 0.08) return false;

        dir.multiply(Math.min(stepLength, horizLen) / horizLen);
        double nextX = cur.getX() + dir.getX();
        double nextZ = cur.getZ() + dir.getZ();
        World w = cur.getWorld();
        int bx = (int) Math.floor(nextX);
        int bz = (int) Math.floor(nextZ);
        if (!w.isChunkLoaded(bx >> 4, bz >> 4)) {
            w.getChunkAt(bx >> 4, bz >> 4);
        }

        double nextY = findWalkableY(w, bx, (int) Math.floor(cur.getY() + 0.3), bz, 2);
        if (Math.abs(nextY - cur.getY()) > 2.2) {
            nextY = cur.getY();
        }
        Location step = new Location(w, nextX, nextY, nextZ);
        step.setDirection(dir);
        npc.teleport(step, PlayerTeleportEvent.TeleportCause.PLUGIN);
        return true;
    }

    public static double findWalkableY(World w, int x, int refY, int z, int verticalScan) {
        if (w == null) return refY;
        for (int dy = 0; dy <= verticalScan; dy++) {
            for (int sign : (dy == 0 ? new int[]{0} : new int[]{1, -1})) {
                int y = refY + (dy * sign);
                if (isStandableSpot(w, x, y, z)) {
                    Block below = w.getBlockAt(x, y - 1, z);
                    Material m = below.getType();
                    if (m.name().endsWith("_SLAB") || m.name().contains("STAIRS")) {
                        return y - 0.35;
                    }
                    return y;
                }
            }
        }
        return refY;
    }

    private static boolean isStandableSpot(World w, int x, int y, int z) {
        Block feet = w.getBlockAt(x, y, z);
        Block head = w.getBlockAt(x, y + 1, z);
        Block floor = w.getBlockAt(x, y - 1, z);
        return floor.getType().isSolid() && !feet.getType().isSolid() && !head.getType().isSolid();
    }

    public static void lookAt(NPC npc, @Nullable Location lookTarget) {
        if (npc == null || !npc.isSpawned() || npc.getEntity() == null || lookTarget == null) return;
        Location cur = npc.getEntity().getLocation();
        if (cur.getWorld() == null || !cur.getWorld().equals(lookTarget.getWorld())) return;
        Vector diff = lookTarget.toVector().subtract(cur.toVector());
        if (diff.lengthSquared() < 0.001) return;
        Location faced = cur.clone().setDirection(diff);
        npc.faceLocation(lookTarget);
        npc.getEntity().setRotation(faced.getYaw(), Math.max(-25f, Math.min(25f, faced.getPitch())));
    }
}
