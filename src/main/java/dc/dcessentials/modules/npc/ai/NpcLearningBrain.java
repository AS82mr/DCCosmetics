package dc.dcessentials.modules.npc.ai;

import dc.dccosmetics.DCCosmetics;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Persistent Spatial Experience &amp; Reinforcement Memory for autonomous DCE NPCs.
 * <ul>
 *     <li><b>Hazard Learning:</b> Penalizes exact block cells where any NPC clipped, stalled, hit leaves/walls, fell, or breached zone bounds.</li>
 *     <li><b>Success Reinforcement:</b> Records verified safe Breadcrumb Nodes whenever NPCs traverse cleanly without incident.</li>
 *     <li><b>Adaptive Rerouting:</b> Selects proven intermediate safe relays when direct paths cross learned hazard clusters.</li>
 *     <li><b>POI Reliability:</b> Demotes chairs/props that repeatedly fail navigation or cause clipping.</li>
 * </ul>
 */
public class NpcLearningBrain {

    public enum HazardType {
        STUCK_GEOMETRY,
        TREE_OR_CLIP,
        BOUNDARY_BREACH,
        VOID_OR_DROP
    }

    public static final class SafeNode {
        public final String id;
        public final double x, y, z;
        public int confidence;
        public long lastSuccessMs;

        SafeNode(String id, double x, double y, double z, int confidence, long lastSuccessMs) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.z = z;
            this.confidence = confidence;
            this.lastSuccessMs = lastSuccessMs;
        }
    }

    public static final class HazardCell {
        public final int x, y, z;
        public double penalty;
        public HazardType lastCause;
        public long lastHitMs;

        HazardCell(int x, int y, int z, double penalty, HazardType lastCause, long lastHitMs) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.penalty = penalty;
            this.lastCause = lastCause;
            this.lastHitMs = lastHitMs;
        }
    }

    public static final class SafeEdge {
        public final String fromId;
        public final String toId;
        public int successes;
        public int failures;

        SafeEdge(String fromId, String toId, int successes, int failures) {
            this.fromId = fromId;
            this.toId = toId;
            this.successes = successes;
            this.failures = failures;
        }
    }

    private static final int MAX_SAFE_NODES = 420;
    private static final int MAX_HAZARD_CELLS = 450;

    private final DCCosmetics plugin;
    private final File memoryFile;

    private final Map<String, SafeNode> safeNodes = new ConcurrentHashMap<>();
    private final Map<String, SafeEdge> safeEdges = new ConcurrentHashMap<>();
    private final Map<String, HazardCell> hazards = new ConcurrentHashMap<>();
    private final Map<String, Double> poiReliability = new ConcurrentHashMap<>();

    private long totalStuckRecoveries = 0L;
    private long totalBoundaryRecalls = 0L;
    private long totalSuccessfulTrips = 0L;
    private volatile boolean dirty = false;

    public NpcLearningBrain(DCCosmetics plugin, File memoryFile) {
        this.plugin = plugin;
        this.memoryFile = memoryFile;
    }

    public void load() {
        safeNodes.clear();
        safeEdges.clear();
        hazards.clear();
        poiReliability.clear();
        if (!memoryFile.exists()) return;

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(memoryFile);
        this.totalStuckRecoveries = cfg.getLong("metrics.stuck_recoveries", 0L);
        this.totalBoundaryRecalls = cfg.getLong("metrics.boundary_recalls", 0L);
        this.totalSuccessfulTrips = cfg.getLong("metrics.successful_trips", 0L);

        ConfigurationSection nSec = cfg.getConfigurationSection("safe_nodes");
        if (nSec != null) {
            for (String k : nSec.getKeys(false)) {
                ConfigurationSection s = nSec.getConfigurationSection(k);
                if (s == null) continue;
                safeNodes.put(k, new SafeNode(k, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        Math.max(1, s.getInt("confidence", 1)), s.getLong("last_ms", System.currentTimeMillis())));
            }
        }
        ConfigurationSection hSec = cfg.getConfigurationSection("hazards");
        if (hSec != null) {
            for (String k : hSec.getKeys(false)) {
                ConfigurationSection s = hSec.getConfigurationSection(k);
                if (s == null) continue;
                HazardType cause = HazardType.STUCK_GEOMETRY;
                try { cause = HazardType.valueOf(s.getString("cause", "STUCK_GEOMETRY")); } catch (IllegalArgumentException ignored) {}
                hazards.put(k, new HazardCell(s.getInt("x"), s.getInt("y"), s.getInt("z"),
                        s.getDouble("penalty", 1.0), cause, s.getLong("last_ms", System.currentTimeMillis())));
            }
        }
        ConfigurationSection pSec = cfg.getConfigurationSection("poi_reliability");
        if (pSec != null) {
            for (String k : pSec.getKeys(false)) {
                poiReliability.put(k, pSec.getDouble(k, 1.0));
            }
        }
        ConfigurationSection eSec = cfg.getConfigurationSection("safe_edges");
        if (eSec != null) {
            for (String k : eSec.getKeys(false)) {
                ConfigurationSection s = eSec.getConfigurationSection(k);
                if (s == null) continue;
                String f = s.getString("from", "");
                String t = s.getString("to", "");
                if (!f.isEmpty() && !t.isEmpty()) {
                    safeEdges.put(k, new SafeEdge(f, t, Math.max(0, s.getInt("ok", 1)), Math.max(0, s.getInt("fail", 0))));
                }
            }
        }
        dirty = false;
    }

    public void saveIfDirty() {
        if (dirty) save();
    }

    public synchronized void save() {
        File parent = memoryFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();

        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("metrics.stuck_recoveries", totalStuckRecoveries);
        cfg.set("metrics.boundary_recalls", totalBoundaryRecalls);
        cfg.set("metrics.successful_trips", totalSuccessfulTrips);

        for (SafeNode n : safeNodes.values()) {
            String p = "safe_nodes." + n.id;
            cfg.set(p + ".x", Math.round(n.x * 10.0) / 10.0);
            cfg.set(p + ".y", Math.round(n.y * 10.0) / 10.0);
            cfg.set(p + ".z", Math.round(n.z * 10.0) / 10.0);
            cfg.set(p + ".confidence", n.confidence);
            cfg.set(p + ".last_ms", n.lastSuccessMs);
        }
        for (HazardCell h : hazards.values()) {
            String p = "hazards." + cellKey(h.x, h.y, h.z);
            cfg.set(p + ".x", h.x);
            cfg.set(p + ".y", h.y);
            cfg.set(p + ".z", h.z);
            cfg.set(p + ".penalty", Math.round(h.penalty * 100.0) / 100.0);
            cfg.set(p + ".cause", h.lastCause.name());
            cfg.set(p + ".last_ms", h.lastHitMs);
        }
        for (Map.Entry<String, Double> e : poiReliability.entrySet()) {
            cfg.set("poi_reliability." + e.getKey(), Math.round(e.getValue() * 100.0) / 100.0);
        }
        for (Map.Entry<String, SafeEdge> e : safeEdges.entrySet()) {
            String p = "safe_edges." + e.getKey();
            SafeEdge se = e.getValue();
            cfg.set(p + ".from", se.fromId);
            cfg.set(p + ".to", se.toId);
            cfg.set(p + ".ok", se.successes);
            cfg.set(p + ".fail", se.failures);
        }
        try {
            cfg.save(memoryFile);
            dirty = false;
        } catch (IOException ex) {
            plugin.getLogger().warning("[NpcLearningBrain] Failed saving brain_memory.yml: " + ex.getMessage());
        }
    }

    public void reset() {
        safeNodes.clear();
        safeEdges.clear();
        hazards.clear();
        poiReliability.clear();
        totalStuckRecoveries = 0L;
        totalBoundaryRecalls = 0L;
        totalSuccessfulTrips = 0L;
        dirty = true;
        save();
    }

    // =========================================================================
    // Live Experience Recording (Reinforcement & Hazard Penalties)
    // =========================================================================

    public @Nullable String recordSafeTraversal(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        totalSuccessfulTrips++;
        // Cluster to 3.5-block cells so memory stays tight & high-signal
        int cx = Math.round((float) (loc.getX() / 3.5)) * 3;
        int cy = (int) Math.round(loc.getY());
        int cz = Math.round((float) (loc.getZ() / 3.5)) * 3;
        String id = "n_" + cx + "_" + cy + "_" + cz;

        SafeNode existing = safeNodes.get(id);
        if (existing != null) {
            existing.confidence = Math.min(250, existing.confidence + 1);
            existing.lastSuccessMs = System.currentTimeMillis();
        } else {
            if (safeNodes.size() >= MAX_SAFE_NODES) pruneOldestSafeNode();
            safeNodes.put(id, new SafeNode(id, loc.getX(), loc.getY(), loc.getZ(), 1, System.currentTimeMillis()));
        }
        // Slowly heal minor nearby hazard noise if repeatedly crossed cleanly
        String hk = cellKey(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        HazardCell hc = hazards.get(hk);
        if (hc != null) {
            hc.penalty -= 0.35;
            if (hc.penalty <= 0.1) hazards.remove(hk);
        }
        dirty = true;
        return id;
    }

    public void recordEdgeTransition(@Nullable String fromNodeId, @Nullable String toNodeId, boolean success) {
        if (fromNodeId == null || toNodeId == null || fromNodeId.equals(toNodeId)) return;
        String a = fromNodeId.compareTo(toNodeId) <= 0 ? fromNodeId : toNodeId;
        String b = fromNodeId.compareTo(toNodeId) <= 0 ? toNodeId : fromNodeId;
        String key = a + "__" + b;
        SafeEdge edge = safeEdges.get(key);
        if (edge == null) {
            if (safeEdges.size() >= 1400) return;
            edge = new SafeEdge(a, b, success ? 1 : 0, success ? 0 : 1);
            safeEdges.put(key, edge);
        } else if (success) {
            edge.successes = Math.min(300, edge.successes + 1);
            if (edge.failures > 0 && (edge.successes % 3) == 0) edge.failures--;
        } else {
            edge.failures = Math.min(30, edge.failures + 1);
        }
        dirty = true;
    }

    public @Nullable String nearestSafeNodeId(@Nullable Location loc, double maxRadius) {
        if (loc == null) return null;
        double bestDistSq = maxRadius * maxRadius;
        String bestId = null;
        for (SafeNode n : safeNodes.values()) {
            if (Math.abs(n.y - loc.getY()) > 3.5) continue;
            double dSq = Math.pow(n.x - loc.getX(), 2) + Math.pow(n.z - loc.getZ(), 2);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                bestId = n.id;
            }
        }
        return bestId;
    }

    /** Seeds verified mushroom-platform & bridge coordinates so NPCs know elevated routes from tick 1. */
    public void seedVerifiedWaypoints(List<Location> waypoints) {
        if (waypoints == null || waypoints.isEmpty()) return;
        String prevId = null;
        Location prevLoc = null;
        for (Location loc : waypoints) {
            if (loc == null || loc.getWorld() == null) continue;
            int cx = Math.round((float) (loc.getX() / 3.5)) * 3;
            int cy = (int) Math.round(loc.getY());
            int cz = Math.round((float) (loc.getZ() / 3.5)) * 3;
            String id = "n_" + cx + "_" + cy + "_" + cz;
            SafeNode node = safeNodes.get(id);
            if (node == null) {
                if (safeNodes.size() >= MAX_SAFE_NODES) pruneOldestSafeNode();
                safeNodes.put(id, new SafeNode(id, loc.getX(), loc.getY(), loc.getZ(), 12, System.currentTimeMillis()));
                dirty = true;
            } else if (node.confidence < 12) {
                node.confidence = 12;
                dirty = true;
            }
            if (prevId != null && prevLoc != null && prevLoc.distanceSquared(loc) <= 8.5 * 8.5) {
                recordEdgeTransition(prevId, id, true);
            }
            prevId = id;
            prevLoc = loc;
        }
    }

    public void recordHazard(@Nullable Location loc, HazardType type, double penaltyDelta) {
        if (loc == null) return;
        if (type == HazardType.BOUNDARY_BREACH) totalBoundaryRecalls++;
        else totalStuckRecoveries++;

        int bx = loc.getBlockX();
        int by = loc.getBlockY();
        int bz = loc.getBlockZ();
        String key = cellKey(bx, by, bz);

        HazardCell hc = hazards.get(key);
        if (hc != null) {
            hc.penalty = Math.min(30.0, hc.penalty + penaltyDelta);
            hc.lastCause = type;
            hc.lastHitMs = System.currentTimeMillis();
        } else {
            if (hazards.size() >= MAX_HAZARD_CELLS) pruneOldestHazard();
            hazards.put(key, new HazardCell(bx, by, bz, penaltyDelta, type, System.currentTimeMillis()));
        }
        dirty = true;
    }

    public void recordPoiOutcome(String poiId, boolean success) {
        double cur = poiReliability.getOrDefault(poiId, 1.0);
        double next = success ? Math.min(2.0, cur + 0.12) : Math.max(0.05, cur - 0.30);
        poiReliability.put(poiId, next);
        dirty = true;
    }

    public double getPoiWeight(String poiId, Location loc) {
        double base = poiReliability.getOrDefault(poiId, 1.0);
        double haz = getLocalHazardScore(loc, 2.5);
        return Math.max(0.02, base / (1.0 + haz * 0.8));
    }

    // =========================================================================
    // Adaptive Path Planning & Geometry Sanity Checks
    // =========================================================================

    public double getLocalHazardScore(@Nullable Location loc, double radius) {
        if (loc == null) return 0.0;
        double radSq = radius * radius;
        double sum = 0.0;
        for (HazardCell h : hazards.values()) {
            if (Math.abs(h.y - loc.getY()) > 2.5) continue;
            double dx = h.x + 0.5 - loc.getX();
            double dz = h.z + 0.5 - loc.getZ();
            double dSq = dx * dx + dz * dz;
            if (dSq <= radSq) {
                sum += h.penalty * (1.0 - (dSq / (radSq * 1.4)));
            }
        }
        return sum;
    }

    /** Returns true if the direct corridor from {@code from} to {@code to} has no learned hazard spikes. */
    public boolean isPathClearOfHazards(@Nullable Location from, @Nullable Location to) {
        if (from == null || to == null || from.getWorld() == null || !from.getWorld().equals(to.getWorld())) return false;
        double dist = from.distance(to);
        int steps = Math.max(2, Math.min(16, (int) Math.ceil(dist / 1.25)));
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            Location probe = new Location(from.getWorld(),
                    from.getX() + (to.getX() - from.getX()) * t,
                    from.getY() + (to.getY() - from.getY()) * t,
                    from.getZ() + (to.getZ() - from.getZ()) * t);
            if (getLocalHazardScore(probe, 2.0) >= 2.2) return false;
        }
        return true;
    }

    /**
     * Sweeps previously saved false-positive STUCK_GEOMETRY hazards sitting on flat, open walkable
     * slabs/bridges (caused by older feet-height checks or near-target stalls).
     */
    public int purgeFalseHazards(@Nullable World w) {
        if (w == null || hazards.isEmpty()) return 0;
        int removed = 0;
        Iterator<Map.Entry<String, HazardCell>> it = hazards.entrySet().iterator();
        while (it.hasNext()) {
            HazardCell h = it.next().getValue();
            if (h.lastCause != HazardType.STUCK_GEOMETRY) continue;
            if (!w.isChunkLoaded(h.x >> 4, h.z >> 4)) continue;
            Location probe = new Location(w, h.x + 0.5, h.y + 0.05, h.z + 0.5);
            if (isCleanOpenSpot(probe) && !isTrappedInGeometry(probe)) {
                it.remove();
                removed++;
            }
        }
        if (removed > 0) dirty = true;
        return removed;
    }

    /**
     * Checks whether the straight-line corridor {@code from -> to} passes through known
     * hazard clusters; if so, picks a high-confidence SafeNode relay that curves around it!
     */
    public @Nullable Location suggestAdaptiveRelay(Location from, Location to) {
        if (from.getWorld() == null || !from.getWorld().equals(to.getWorld())) return null;
        double directDist = from.distance(to);
        if (directDist < 6.0 || safeNodes.isEmpty()) return null;

        // Sample corridor points between from and to
        double maxCorridorHaz = 0.0;
        for (int i = 1; i <= 4; i++) {
            double t = i / 5.0;
            Location probe = new Location(from.getWorld(),
                    from.getX() + (to.getX() - from.getX()) * t,
                    from.getY() + (to.getY() - from.getY()) * t,
                    from.getZ() + (to.getZ() - from.getZ()) * t);
            maxCorridorHaz = Math.max(maxCorridorHaz, getLocalHazardScore(probe, 2.5));
        }
        if (maxCorridorHaz < 2.2) return null; // Direct line is healthy

        SafeNode best = null;
        double bestScore = -1e9;
        for (SafeNode n : safeNodes.values()) {
            if (Math.abs(n.y - from.getY()) > 4.5) continue;
            double dFrom = Math.hypot(n.x - from.getX(), n.z - from.getZ());
            double dTo = Math.hypot(to.getX() - n.x, to.getZ() - n.z);
            if (dFrom < 2.5 || dTo < 2.0 || (dFrom + dTo) > directDist * 1.85) continue;
            Location nLoc = new Location(from.getWorld(), n.x, n.y, n.z);
            double nHaz = getLocalHazardScore(nLoc, 2.5);
            if (nHaz >= 2.0) continue;

            double score = Math.min(20.0, n.confidence * 1.5) - (dFrom + dTo) * 0.45 - nHaz * 4.0;
            if (score > bestScore) {
                bestScore = score;
                best = n;
            }
        }
        return best != null ? new Location(from.getWorld(), best.x, best.y, best.z) : null;
    }

    public @Nullable Location pickRandomVerifiedSafeLocation(World w, Location near, double minDist, double maxDist) {
        List<SafeNode> candidates = new ArrayList<>();
        double minSq = minDist * minDist;
        double maxSq = maxDist * maxDist;
        for (SafeNode n : safeNodes.values()) {
            if (Math.abs(n.y - near.getY()) > 2.8) continue;
            double dSq = Math.pow(n.x - near.getX(), 2) + Math.pow(n.z - near.getZ(), 2);
            if (dSq >= minSq && dSq <= maxSq) {
                Location l = new Location(w, n.x, n.y, n.z);
                if (getLocalHazardScore(l, 2.0) < 2.0 && isCleanOpenSpot(l)) {
                    candidates.add(n);
                }
            }
        }
        if (candidates.isEmpty()) return null;
        SafeNode pick = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        return new Location(w, pick.x, pick.y, pick.z);
    }

    /**
     * Multi-hop Dijkstra safest-path solver over learned SafeNodes &amp; SafeEdges.
     * Routes around learned hazard clusters &amp; failed edges while preferring well-traveled highways.
     */
    public List<Location> computeSafestPath(@Nullable Location from, @Nullable Location to) {
        List<Location> result = new ArrayList<>();
        if (from == null || to == null || from.getWorld() == null || !from.getWorld().equals(to.getWorld())) {
            return result;
        }
        World w = from.getWorld();
        double directDist = from.distance(to);
        if (directDist <= 5.5 || (isPathClearOfHazards(from, to) && directDist <= 14.0)) {
            result.add(to.clone());
            return result;
        }
        if (safeNodes.size() < 2) {
            Location relay = suggestAdaptiveRelay(from, to);
            if (relay != null) result.add(relay);
            result.add(to.clone());
            return result;
        }

        // Build lightweight adjacency from learned edges + close clean neighbors (< 6.5m, |dy| <= 2.5)
        List<SafeNode> nodes = new ArrayList<>(safeNodes.values());
        Map<String, List<String>> adj = new HashMap<>();
        for (SafeEdge se : safeEdges.values()) {
            if (se.failures >= 4 && se.failures > se.successes * 2) continue;
            adj.computeIfAbsent(se.fromId, k -> new ArrayList<>()).add(se.toId);
            adj.computeIfAbsent(se.toId, k -> new ArrayList<>()).add(se.fromId);
        }

        String startVirtual = "__START__";
        String goalVirtual = "__GOAL__";
        Map<String, Double> dist = new HashMap<>();
        Map<String, String> prev = new HashMap<>();
        PriorityQueue<Map.Entry<String, Double>> pq = new PriorityQueue<>(Map.Entry.comparingByValue());
        dist.put(startVirtual, 0.0);
        pq.add(Map.entry(startVirtual, 0.0));

        // Connect __START__ to nearby clean SafeNodes on the same elevation tier within 9.5m
        for (SafeNode n : nodes) {
            if (Math.abs(n.y - from.getY()) > 2.4) continue;
            double d = Math.hypot(n.x - from.getX(), n.z - from.getZ());
            if (d >= 2.2 && d <= 9.5) {
                Location nl = new Location(w, n.x, n.y, n.z);
                double haz = getLocalHazardScore(nl, 2.0);
                double wCost = d + haz * 7.0;
                dist.put(n.id, wCost);
                prev.put(n.id, startVirtual);
                pq.add(Map.entry(n.id, wCost));
            }
        }

        while (!pq.isEmpty()) {
            var top = pq.poll();
            String uId = top.getKey();
            double dU = top.getValue();
            if (dU > dist.getOrDefault(uId, Double.MAX_VALUE) + 0.001) continue;
            if (uId.equals(goalVirtual)) break;

            SafeNode u = safeNodes.get(uId);
            if (u == null) continue;
            Location uLoc = new Location(w, u.x, u.y, u.z);

            // Can we step straight from u to __GOAL__?
            double toGoalDist = uLoc.distance(to);
            if (toGoalDist <= 9.5 && Math.abs(u.y - to.getY()) <= 2.4) {
                double midHaz = isPathClearOfHazards(uLoc, to) ? 0.0 : 18.0;
                double cand = dU + toGoalDist + midHaz;
                if (cand < dist.getOrDefault(goalVirtual, Double.MAX_VALUE)) {
                    dist.put(goalVirtual, cand);
                    prev.put(goalVirtual, uId);
                    pq.add(Map.entry(goalVirtual, cand));
                }
            }

            List<String> neighbors = adj.get(uId);
            if (neighbors != null) {
                for (String vId : neighbors) {
                    SafeNode v = safeNodes.get(vId);
                    if (v == null) continue;
                    Location vLoc = new Location(w, v.x, v.y, v.z);
                    double step = uLoc.distance(vLoc);
                    double haz = getLocalHazardScore(vLoc, 2.0);
                    SafeEdge edge = safeEdges.get(uId.compareTo(vId) <= 0 ? uId + "__" + vId : vId + "__" + uId);
                    double edgeFail = edge != null ? edge.failures * 5.0 : 0.0;
                    double edgeBonus = edge != null ? Math.min(2.5, edge.successes * 0.2) : 0.0;
                    double cand = dU + Math.max(0.5, step - edgeBonus) + haz * 8.0 + edgeFail;
                    if (cand < dist.getOrDefault(vId, Double.MAX_VALUE)) {
                        dist.put(vId, cand);
                        prev.put(vId, uId);
                        pq.add(Map.entry(vId, cand));
                    }
                }
            }
        }

        if (prev.containsKey(goalVirtual)) {
            LinkedList<Location> chain = new LinkedList<>();
            String cur = prev.get(goalVirtual);
            int guard = 0;
            while (cur != null && !cur.equals(startVirtual) && guard++ < 24) {
                SafeNode n = safeNodes.get(cur);
                if (n != null) chain.addFirst(new Location(w, n.x, n.y, n.z));
                cur = prev.get(cur);
            }
            result.addAll(chain);
        } else {
            Location relay = suggestAdaptiveRelay(from, to);
            if (relay != null) result.add(relay);
        }
        result.add(to.clone());
        return result;
    }

    /** Real-time local hazard avoidance: if immediate path ahead hits a HazardCell, steer to a clean SafeNode. */
    public @Nullable Location pickAvoidanceStep(World w, Location cur, Location goal) {
        if (w == null || cur == null || goal == null) return null;
        double dx = goal.getX() - cur.getX();
        double dz = goal.getZ() - cur.getZ();
        double len = Math.hypot(dx, dz);
        if (len < 1.8) return null;
        Location ahead = new Location(w, cur.getX() + (dx / len) * 1.8, cur.getY(), cur.getZ() + (dz / len) * 1.8);
        if (getLocalHazardScore(ahead, 1.8) < 2.2) return null;

        SafeNode best = null;
        double bestScore = -1e9;
        for (SafeNode n : safeNodes.values()) {
            if (Math.abs(n.y - cur.getY()) > 3.0) continue;
            double dCur = Math.hypot(n.x - cur.getX(), n.z - cur.getZ());
            if (dCur < 1.8 || dCur > 7.5) continue;
            Location nl = new Location(w, n.x, n.y, n.z);
            double haz = getLocalHazardScore(nl, 2.0);
            if (haz >= 2.0 || !isPathClearOfHazards(cur, nl)) continue;
            double dGoal = Math.hypot(goal.getX() - n.x, goal.getZ() - n.z);
            double score = Math.min(12.0, n.confidence * 0.8) - dGoal * 0.5 - haz * 5.0;
            if (score > bestScore) {
                bestScore = score;
                best = n;
            }
        }
        return best != null ? new Location(w, best.x, best.y, best.z) : null;
    }

    /** Rejects spots inside solid walls/pillars/lava; allows walking across decorative leaves & mushroom platforms! */
    public static boolean isCleanOpenSpot(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        World w = loc.getWorld();
        int x = loc.getBlockX();
        int y = (int) Math.floor(loc.getY() + 0.45);
        int z = loc.getBlockZ();

        Block floor = w.getBlockAt(x, y - 1, z);
        Block feet = w.getBlockAt(x, y, z);
        Block head = w.getBlockAt(x, y + 1, z);

        if (!floor.getType().isSolid()) return false;
        if (feet.getType().isOccluding() || head.getType().isOccluding()) return false;
        return floor.getType() != Material.LAVA
                && floor.getType() != Material.MAGMA_BLOCK
                && feet.getType() != Material.CAMPFIRE
                && feet.getType() != Material.SOUL_CAMPFIRE;
    }

    public static boolean isTrappedInGeometry(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        World w = loc.getWorld();
        int x = loc.getBlockX();
        int torsoY = (int) Math.floor(loc.getY() + 0.65); // Above slabs/carpets/decorative leaves
        int headY = (int) Math.floor(loc.getY() + 1.50);
        int z = loc.getBlockZ();
        Material torso = w.getBlockAt(x, torsoY, z).getType();
        Material head = w.getBlockAt(x, headY, z).getType();
        return torso.isOccluding() || head.isOccluding();
    }

    // =========================================================================
    // Telemetry & Visual Debugging
    // =========================================================================

    public void visualizeNear(Player viewer) {
        World w = viewer.getWorld();
        Location pLoc = viewer.getLocation();
        for (SafeNode n : safeNodes.values()) {
            Location l = new Location(w, n.x, n.y + 0.4, n.z);
            if (l.distanceSquared(pLoc) <= 45.0 * 45.0) {
                w.spawnParticle(Particle.HAPPY_VILLAGER, l, 4, 0.15, 0.2, 0.15, 0.01);
            }
        }
        for (HazardCell h : hazards.values()) {
            Location l = new Location(w, h.x + 0.5, h.y + 0.8, h.z + 0.5);
            if (l.distanceSquared(pLoc) <= 45.0 * 45.0) {
                w.spawnParticle(Particle.FLAME, l, Math.min(10, (int) Math.ceil(h.penalty)), 0.15, 0.4, 0.15, 0.01);
            }
        }
    }

    public int getSafeNodeCount() { return safeNodes.size(); }
    public int getHazardCount() { return hazards.size(); }
    public long getTotalStuckRecoveries() { return totalStuckRecoveries; }
    public long getTotalBoundaryRecalls() { return totalBoundaryRecalls; }
    public long getTotalSuccessfulTrips() { return totalSuccessfulTrips; }

    private void pruneOldestSafeNode() {
        String oldest = null;
        long minTs = Long.MAX_VALUE;
        for (SafeNode n : safeNodes.values()) {
            long weight = n.lastSuccessMs + (n.confidence * 60_000L);
            if (weight < minTs) { minTs = weight; oldest = n.id; }
        }
        if (oldest != null) safeNodes.remove(oldest);
    }

    private void pruneOldestHazard() {
        String oldest = null;
        long minTs = Long.MAX_VALUE;
        for (Map.Entry<String, HazardCell> e : hazards.entrySet()) {
            if (e.getValue().lastHitMs < minTs) { minTs = e.getValue().lastHitMs; oldest = e.getKey(); }
        }
        if (oldest != null) hazards.remove(oldest);
    }

    private static String cellKey(int x, int y, int z) {
        return x + "_" + y + "_" + z;
    }
}
