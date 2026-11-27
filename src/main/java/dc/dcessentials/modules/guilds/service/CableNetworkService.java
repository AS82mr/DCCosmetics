package dc.dcessentials.modules.guilds.service;

import dc.dcessentials.modules.guilds.model.BastionHardwareType;
import dc.dcessentials.modules.guilds.model.BastionNode;
import dc.dcessentials.modules.guilds.model.CoreLevelSpec;
import dc.dcessentials.modules.guilds.model.GuildBastion;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

/**
 * Strict orthogonal (6-way face-to-face) power grid solver with Flex Repeater signal boosting.
 * Power propagates physically along connected cables (max 10 regular cables per segment before a
 * Flex Repeater is required; exceeding 10 emits red warning particles).
 */
public class CableNetworkService {

    public static final int MAX_REGULAR_CABLES_BEFORE_REPEATER = 10;

    private static final int[][] ORTHO_DIRS = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
    };

    private static final Particle.DustOptions DUST_POWERED = new Particle.DustOptions(Color.fromRGB(34, 211, 238), 0.75f);
    private static final Particle.DustOptions DUST_CORE_LINK = new Particle.DustOptions(Color.fromRGB(52, 211, 153), 0.85f);
    private static final Particle.DustOptions DUST_UNPOWERED_LINK = new Particle.DustOptions(Color.fromRGB(251, 191, 36), 0.75f);
    private static final Particle.DustOptions DUST_ISOLATED = new Particle.DustOptions(Color.fromRGB(239, 68, 68), 0.90f);

    public record NetworkStats(
            int totalCables,
            int poweredCables,
            int repeaterBlockedCables,
            int totalExtractors,
            int poweredExtractors,
            int maxExtractors,
            int totalTurrets,
            int poweredTurrets,
            int maxTurrets
    ) {}

    public NetworkStats recalculate(GuildBastion bastion) {
        return recalculate(bastion, null);
    }

    public NetworkStats recalculate(GuildBastion bastion, int[] coreStubOffset) {
        if (bastion == null) {
            return new NetworkStats(0, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        for (BastionNode n : bastion.getNodes()) {
            n.setPowered(false);
            n.setNeedsRepeater(false);
        }

        CoreLevelSpec spec = bastion.getCoreSpec();
        int maxRange = spec.getMaxCableRange();

        // BFS / shortest-attenuation walk: value = minimum regular cables traversed since Core or last Flex Repeater
        Map<String, Integer> bestRun = new HashMap<>();
        Map<String, Integer> bestDist = new HashMap<>();
        Queue<int[]> queue = new ArrayDeque<>();

        String coreKey = bastion.getCorePosKey();
        queue.add(new int[]{bastion.getCoreX(), bastion.getCoreY(), bastion.getCoreZ(), 0, 0});
        bestRun.put(coreKey, 0);
        bestDist.put(coreKey, 0);

        // Include the generator's built-in front cable stub block as an active dist=0 Core port
        if (coreStubOffset != null && coreStubOffset.length >= 2 && (coreStubOffset[0] != 0 || coreStubOffset[1] != 0)) {
            int sx = bastion.getCoreX() + coreStubOffset[0];
            int sy = bastion.getCoreY();
            int sz = bastion.getCoreZ() + coreStubOffset[1];
            String stubKey = BastionNode.posKey(sx, sy, sz);
            bestRun.put(stubKey, 0);
            bestDist.put(stubKey, 0);
            queue.add(new int[]{sx, sy, sz, 0, 0});
        }

        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            int cx = cur[0], cy = cur[1], cz = cur[2], dist = cur[3], run = cur[4];
            if (dist >= maxRange) continue;

            String curKey = BastionNode.posKey(cx, cy, cz);
            if (run > bestRun.getOrDefault(curKey, Integer.MAX_VALUE)) {
                continue;
            }

            for (int[] d : ORTHO_DIRS) {
                int nx = cx + d[0], ny = cy + d[1], nz = cz + d[2];
                String nKey = BastionNode.posKey(nx, ny, nz);
                BastionNode node = bastion.getNodeAt(nx, ny, nz);
                if (node == null || !node.getType().isCable()) continue;

                int nextRun;
                if (node.getType().isRepeater()) {
                    if (run > MAX_REGULAR_CABLES_BEFORE_REPEATER) {
                        continue;
                    }
                    nextRun = 0; // Flex Repeater restores full signal strength for another 10 regular cables
                } else {
                    nextRun = run + 1;
                    if (nextRun > MAX_REGULAR_CABLES_BEFORE_REPEATER) {
                        if (!node.isPowered()) {
                            node.setNeedsRepeater(true);
                        }
                        continue;
                    }
                }

                if (nextRun < bestRun.getOrDefault(nKey, Integer.MAX_VALUE)) {
                    node.setPowered(true);
                    node.setNeedsRepeater(false);
                    bestRun.put(nKey, nextRun);
                    bestDist.put(nKey, dist + 1);
                    queue.add(new int[]{nx, ny, nz, dist + 1, nextRun});
                }
            }
        }

        // Propagate needsRepeater warning downstream on directly linked unpowered segments so red stops are obvious
        List<BastionNode> cutoffQueue = new ArrayList<>();
        for (BastionNode node : bastion.getNodes()) {
            if (node.isPowered()) {
                node.setNeedsRepeater(false);
            } else if (node.isNeedsRepeater()) {
                cutoffQueue.add(node);
            }
        }
        int qIdx = 0;
        while (qIdx < cutoffQueue.size()) {
            BastionNode stalled = cutoffQueue.get(qIdx++);
            for (int[] d : ORTHO_DIRS) {
                BastionNode neighbor = bastion.getNodeAt(stalled.getX() + d[0], stalled.getY() + d[1], stalled.getZ() + d[2]);
                if (neighbor != null && neighbor.getType().isCable() && !neighbor.isPowered() && !neighbor.isNeedsRepeater()) {
                    neighbor.setNeedsRepeater(true);
                    cutoffQueue.add(neighbor);
                }
            }
        }

        int poweredExtractors = 0;
        int poweredTurrets = 0;
        int totalExtractors = 0;
        int totalTurrets = 0;
        int totalCables = 0;
        int poweredCables = 0;
        int repeaterBlockedCables = 0;

        for (BastionNode node : bastion.getNodes()) {
            BastionHardwareType.Role role = node.getType().getRole();
            if (role == BastionHardwareType.Role.CABLE) {
                totalCables++;
                if (node.isPowered()) poweredCables++;
                else if (node.isNeedsRepeater()) repeaterBlockedCables++;
                continue;
            }
            if (role != BastionHardwareType.Role.EXTRACTOR && role != BastionHardwareType.Role.TURRET) {
                continue;
            }

            if (role == BastionHardwareType.Role.EXTRACTOR) totalExtractors++;
            else totalTurrets++;

            // Machine MUST physically touch the Core or a powered Cable on one of its 6 orthogonal faces
            boolean touchedPower = false;
            for (int[] d : ORTHO_DIRS) {
                String probe = BastionNode.posKey(node.getX() + d[0], node.getY() + d[1], node.getZ() + d[2]);
                if (bestDist.containsKey(probe)) {
                    touchedPower = true;
                    break;
                }
            }

            if (!touchedPower) continue;

            if (role == BastionHardwareType.Role.EXTRACTOR && poweredExtractors < spec.getMaxExtractors()) {
                node.setPowered(true);
                poweredExtractors++;
            } else if (role == BastionHardwareType.Role.TURRET && poweredTurrets < spec.getMaxTurrets()) {
                node.setPowered(true);
                poweredTurrets++;
            }
        }

        return new NetworkStats(
                totalCables, poweredCables, repeaterBlockedCables,
                totalExtractors, poweredExtractors, spec.getMaxExtractors(),
                totalTurrets, poweredTurrets, spec.getMaxTurrets()
        );
    }

    /**
     * Emits subtle pulses strictly along physical cable lines (no wide energy field haze).
     */
    public void pulseVisuals(GuildBastion bastion, Player focusViewer) {
        pulseVisuals(bastion, focusViewer, null);
    }

    public void pulseVisuals(GuildBastion bastion, Player focusViewer, int[] coreStubOffset) {
        if (bastion == null) return;
        if (focusViewer != null) {
            renderGuidedParticles(bastion, focusViewer, coreStubOffset);
            return;
        }
        World world = org.bukkit.Bukkit.getWorld(bastion.getWorldName());
        if (world == null) return;

        for (BastionNode node : bastion.getNodes()) {
            if (!node.getType().isCable()) continue;
            if (!node.isPowered() && !node.isNeedsRepeater()) continue;
            Location loc = nodeAnchor(world, node);
            if (!loc.getChunk().isLoaded()) continue;
            Particle.DustOptions opts = node.isNeedsRepeater() ? DUST_ISOLATED : DUST_POWERED;
            world.spawnParticle(Particle.DUST, loc, 1, 0.02, 0.01, 0.02, 0.0, opts);
        }
    }

    /**
     * Renders clean guided line traces while holding/placing grid hardware:
     * emerald/cyan along powered cables, red where a Flex Repeater is required (or isolated),
     * and amber for unpowered offline segments.
     */
    public void renderGuidedParticles(GuildBastion bastion, Player viewer) {
        renderGuidedParticles(bastion, viewer, null);
    }

    public void renderGuidedParticles(GuildBastion bastion, Player viewer, int[] coreStubOffset) {
        if (bastion == null || viewer == null || !viewer.isOnline()) return;
        World world = org.bukkit.Bukkit.getWorld(bastion.getWorldName());
        if (world == null || !viewer.getWorld().equals(world)) return;

        Location coreLoc = coreAnchor(bastion, world);
        if (!coreLoc.getChunk().isLoaded() || viewer.getLocation().distanceSquared(coreLoc) > 2304.0) return;

        // Subtle port hints on the 4 horizontal faces of the Core + built-in front cable stub
        viewer.spawnParticle(Particle.DUST, coreLoc.clone().add(0.45, -0.2, 0.0), 1, 0, 0, 0, 0, DUST_CORE_LINK);
        viewer.spawnParticle(Particle.DUST, coreLoc.clone().add(-0.45, -0.2, 0.0), 1, 0, 0, 0, 0, DUST_CORE_LINK);
        viewer.spawnParticle(Particle.DUST, coreLoc.clone().add(0.0, -0.2, 0.45), 1, 0, 0, 0, 0, DUST_CORE_LINK);
        viewer.spawnParticle(Particle.DUST, coreLoc.clone().add(0.0, -0.2, -0.45), 1, 0, 0, 0, 0, DUST_CORE_LINK);
        if (coreStubOffset != null && coreStubOffset.length >= 2 && (coreStubOffset[0] != 0 || coreStubOffset[1] != 0)) {
            Location stubLoc = coreLoc.clone().add(coreStubOffset[0], -0.18, coreStubOffset[1]);
            viewer.spawnParticle(Particle.DUST, stubLoc, 1, 0, 0, 0, 0, DUST_CORE_LINK);
        }

        List<BastionNode> nodes = collectGridNodes(bastion);
        int count = nodes.size();
        if (count == 0) return;

        boolean[] hasNeighbor = new boolean[count];
        Location[] anchors = new Location[count];

        for (int i = 0; i < count; i++) {
            BastionNode n = nodes.get(i);
            anchors[i] = nodeAnchor(world, n);
            if (!anchors[i].getChunk().isLoaded()) continue;
            if (touchesCore(bastion, n, coreStubOffset)) {
                hasNeighbor[i] = true;
                Particle.DustOptions dust = n.isNeedsRepeater() ? DUST_ISOLATED : DUST_CORE_LINK;
                Location linkFrom = touchesCoreCenterOnly(bastion, n)
                        ? coreLoc
                        : coreLoc.clone().add(coreStubOffset[0], -0.15, coreStubOffset[1]);
                drawSegment(viewer, linkFrom, anchors[i], dust, 4);
            }
        }

        for (int i = 0; i < count; i++) {
            Location aLoc = anchors[i];
            if (aLoc == null || !aLoc.getChunk().isLoaded()) continue;
            BastionNode a = nodes.get(i);
            for (int j = i + 1; j < count; j++) {
                BastionNode b = nodes.get(j);
                if (!isLinkedPair(a, b)) continue;
                hasNeighbor[i] = true;
                hasNeighbor[j] = true;
                Particle.DustOptions beamDust;
                if (a.isNeedsRepeater() || b.isNeedsRepeater()) {
                    beamDust = DUST_ISOLATED;
                } else if (a.isPowered() && b.isPowered()) {
                    beamDust = DUST_POWERED;
                } else {
                    beamDust = DUST_UNPOWERED_LINK;
                }
                drawSegment(viewer, aLoc, anchors[j], beamDust, 3);
            }
        }

        for (int i = 0; i < count; i++) {
            BastionNode n = nodes.get(i);
            Location nLoc = anchors[i];
            if (nLoc == null || !nLoc.getChunk().isLoaded()) continue;
            if (!hasNeighbor[i] || n.isNeedsRepeater()) {
                viewer.spawnParticle(Particle.DUST, nLoc.clone().add(0, 0.12, 0), 2, 0.05, 0.04, 0.05, 0.0, DUST_ISOLATED);
            }
        }
    }

    /**
     * Immediately highlights newly formed links or repeater cutoffs when placing grid hardware.
     * Returns orthogonal neighbor count (including direct Core hookup).
     */
    public int renderPlacementFeedback(GuildBastion bastion, Player viewer, BastionNode placed) {
        return renderPlacementFeedback(bastion, viewer, placed, null);
    }

    public int renderPlacementFeedback(GuildBastion bastion, Player viewer, BastionNode placed, int[] coreStubOffset) {
        if (bastion == null || viewer == null || placed == null) return 0;
        renderGuidedParticles(bastion, viewer, coreStubOffset);

        World world = org.bukkit.Bukkit.getWorld(bastion.getWorldName());
        if (world == null || !viewer.getWorld().equals(world)) return 0;

        Location pAnchor = nodeAnchor(world, placed);
        int neighbors = touchesCore(bastion, placed, coreStubOffset) ? 1 : 0;
        for (BastionNode other : collectGridNodes(bastion)) {
            if (other == placed || other.getPosKey().equals(placed.getPosKey())) continue;
            if (isLinkedPair(placed, other)) {
                neighbors++;
            }
        }

        if (placed.isPowered()) {
            viewer.spawnParticle(Particle.ELECTRIC_SPARK, pAnchor.clone().add(0, 0.1, 0), 8, 0.08, 0.06, 0.08, 0.02);
        } else if (placed.isNeedsRepeater()) {
            viewer.spawnParticle(Particle.DUST, pAnchor.clone().add(0, 0.16, 0), 8, 0.08, 0.06, 0.08, 0.0, DUST_ISOLATED);
        } else if (neighbors > 0) {
            viewer.spawnParticle(Particle.DUST, pAnchor.clone().add(0, 0.15, 0), 5, 0.08, 0.05, 0.08, 0.0, DUST_UNPOWERED_LINK);
        } else {
            viewer.spawnParticle(Particle.DUST, pAnchor.clone().add(0, 0.16, 0), 6, 0.08, 0.06, 0.08, 0.0, DUST_ISOLATED);
        }
        return neighbors;
    }

    private List<BastionNode> collectGridNodes(GuildBastion bastion) {
        List<BastionNode> list = new ArrayList<>();
        for (BastionNode n : bastion.getNodes()) {
            if (n.getType().isCable() || n.getType().isExtractor() || n.getType().isTurret()) {
                list.add(n);
            }
        }
        return list;
    }

    private boolean touchesCoreCenterOnly(GuildBastion bastion, BastionNode n) {
        int manhattan = Math.abs(n.getX() - bastion.getCoreX())
                + Math.abs(n.getY() - bastion.getCoreY())
                + Math.abs(n.getZ() - bastion.getCoreZ());
        return manhattan == 1;
    }

    private boolean touchesCore(GuildBastion bastion, BastionNode n, int[] coreStubOffset) {
        if (touchesCoreCenterOnly(bastion, n)) return true;
        if (coreStubOffset == null || coreStubOffset.length < 2 || (coreStubOffset[0] == 0 && coreStubOffset[1] == 0)) {
            return false;
        }
        int sx = bastion.getCoreX() + coreStubOffset[0];
        int sy = bastion.getCoreY();
        int sz = bastion.getCoreZ() + coreStubOffset[1];
        int manhattan = Math.abs(n.getX() - sx)
                + Math.abs(n.getY() - sy)
                + Math.abs(n.getZ() - sz);
        return manhattan <= 1;
    }

    private boolean isLinkedPair(BastionNode a, BastionNode b) {
        boolean aCable = a.getType().isCable();
        boolean bCable = b.getType().isCable();
        if (!aCable && !bCable) return false;
        int manhattan = Math.abs(a.getX() - b.getX())
                + Math.abs(a.getY() - b.getY())
                + Math.abs(a.getZ() - b.getZ());
        return manhattan == 1;
    }

    private static Location coreAnchor(GuildBastion bastion, World world) {
        return new Location(world, bastion.getCoreX() + 0.5, bastion.getCoreY() + 0.30, bastion.getCoreZ() + 0.5);
    }

    private static Location nodeAnchor(World world, BastionNode node) {
        double yOff = node.getType().isCable() ? 0.10 : 0.42;
        return new Location(world, node.getX() + 0.5, node.getY() + yOff, node.getZ() + 0.5);
    }

    private static void drawSegment(Player viewer, Location a, Location b, Particle.DustOptions dust, int steps) {
        World w = a.getWorld();
        if (w == null || !w.equals(b.getWorld())) return;
        for (int s = 1; s < steps; s++) {
            double t = (double) s / steps;
            double x = a.getX() + (b.getX() - a.getX()) * t;
            double y = a.getY() + (b.getY() - a.getY()) * t;
            double z = a.getZ() + (b.getZ() - a.getZ()) * t;
            viewer.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, dust);
        }
    }
}
