package dc.dcessentials.modules.randomscripts;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.wrappers.WrappedDataValue;
import com.comphenix.protocol.wrappers.WrappedDataWatcher;
import com.comphenix.protocol.wrappers.WrappedWatchableObject;
import com.ssomar.myfurniture.features.display.boundingboxzones.boundingboxzone.BoundingBoxZoneFeature;
import com.ssomar.myfurniture.features.display.boundingboxzones.group.BoundingBoxZoneGroupFeature;
import com.ssomar.myfurniture.furniture.Furniture;
import com.ssomar.myfurniture.furniture.FurnitureManager;
import com.ssomar.myfurniture.furniture.creations.Display;
import com.ssomar.myfurniture.furniture.placedfurniture.FurniturePlaced;
import com.ssomar.myfurniture.furniture.placedfurniture.FurniturePlacedManager;
import com.ssomar.myfurniture.utils.NotCartesianParralelBoundingBox;
import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.nms.ProtocolLibAdapter;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Direct MyFurniture + SCore integration for {@code /shulkerwand}.
 * Computes MyFurniture's exact 0.35m-deduped shulker positions, renders crisp client-only
 * glowing {@link BlockDisplay} boxes per shulker via ProtocolLib, edits {@code displayFeatures.boundingBoxZones}
 * on disk and across all loaded placed instances, and supports full Undo.
 */
public final class MyFurnitureShulkerBridge {

    public record ZoneSnapshot(String zoneId, double[] from, double[] to) {}

    public record UndoEntry(String furnitureId, String actionDesc, Map<String, ZoneSnapshot> previousZones) {}

    public record DedupedShulker(
            FurniturePlaced placed,
            Display display,
            NotCartesianParralelBoundingBox box,
            Vector3f basePos
    ) {}

    public record AimedShulker(
            FurniturePlaced placed,
            Display display,
            NotCartesianParralelBoundingBox box,
            Vector3f hitPoint,
            Vector3f aimedShulkerPos,
            double distanceSq,
            int zoneShulkerCount
    ) {}

    public record ScanSummary(
            int furnitureCount,
            int zoneCount,
            int shulkerCount,
            AimedShulker aimed,
            PlacePreview placePreview
    ) {}

    public record PlacePreview(
            FurniturePlaced placed,
            Vector3f worldPos,
            double[] localCoords,
            boolean valid
    ) {}

    public record EditResult(
            boolean success,
            String message,
            String furnitureId,
            int updatedPlacedCount,
            int remainingZones
    ) {}

    public record InspectData(
            String furnitureId,
            String aimedZoneId,
            String configPath,
            int placedCount,
            int undoCount,
            Map<String, ZoneSnapshot> zones
    ) {}

    private static final class ViewerBoxState {
        String signature = "";
        final List<Integer> entityIds = new ArrayList<>();
    }

    public enum PlaceAnchor {
        FACE_SNAP,
        FREE_RAY
    }

    public static final class PlaceSettings {
        public float stepDist = 0.42f;
        public float yOffset = 0.0f;
        public float rayDepth = 2.25f;
        public PlaceAnchor anchor = PlaceAnchor.FACE_SNAP;
    }

    private final DCCosmetics plugin;
    private final Map<UUID, ArrayDeque<UndoEntry>> undoStacks = new ConcurrentHashMap<>();
    private final Map<UUID, ViewerBoxState> viewerBoxes = new ConcurrentHashMap<>();
    private final Map<UUID, PlaceSettings> placeSettingsByPlayer = new ConcurrentHashMap<>();

    public MyFurnitureShulkerBridge(DCCosmetics plugin) {
        this.plugin = plugin;
    }

    public static boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("MyFurniture")
                && Bukkit.getPluginManager().isPluginEnabled("SCore");
    }

    public void clearPlayer(UUID uuid) {
        Player p = Bukkit.getPlayer(uuid);
        if (p != null) {
            clearBoxes(p);
        } else {
            viewerBoxes.remove(uuid);
        }
        undoStacks.remove(uuid);
        placeSettingsByPlayer.remove(uuid);
    }

    public PlaceSettings getPlaceSettings(UUID uuid) {
        return placeSettingsByPlayer.computeIfAbsent(uuid, k -> new PlaceSettings());
    }

    public void clearAllBoxes() {
        for (UUID uid : new ArrayList<>(viewerBoxes.keySet())) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) {
                clearBoxes(p);
            } else {
                viewerBoxes.remove(uid);
            }
        }
    }

    public void clearBoxes(Player player) {
        if (player == null) return;
        ViewerBoxState state = viewerBoxes.remove(player.getUniqueId());
        if (state == null || state.entityIds.isEmpty()) return;
        destroyPacketEntities(player, state.entityIds);
    }

    public int getUndoCount(UUID uuid) {
        ArrayDeque<UndoEntry> stack = undoStacks.get(uuid);
        return stack == null ? 0 : stack.size();
    }

    /** Returns true if {@code entityId} is one of MyFurniture's client-side packet entities shown to {@code player}. */
    public boolean isPacketEntityOfPlacedFurniture(Player player, int entityId) {
        if (!isAvailable() || player == null) return false;
        FurniturePlacedManager mgr = FurniturePlacedManager.getInstance();
        if (mgr == null) return false;
        for (FurniturePlaced placed : mgr.getFurniturePlacedNear(player.getLocation(), 12.0)) {
            if (placed == null || placed.getPacketsEntities() == null) continue;
            List<Integer> ids = placed.getPacketsEntities().get(player);
            if (ids != null && ids.contains(entityId)) {
                return true;
            }
        }
        return false;
    }

    public ScanSummary scanAndRender(Player player) {
        return scanAndRender(player, false);
    }

    /**
     * Scans nearby MyFurniture instances (24m), spawns/updates crisp glowing client-only BlockDisplay boxes
     * at each deduped Shulker position, outlines the aimed zone's corners lightly, renders a green ghost
     * cube when {@code placeMode} is enabled, and returns telemetry.
     */
    public ScanSummary scanAndRender(Player player, boolean placeMode) {
        if (!isAvailable() || player == null || !player.isOnline()) {
            return new ScanSummary(0, 0, 0, null, null);
        }
        FurniturePlacedManager placedMgr = FurniturePlacedManager.getInstance();
        if (placedMgr == null) {
            return new ScanSummary(0, 0, 0, null, null);
        }

        Location eye = player.getEyeLocation();
        Vector dirVec = eye.getDirection().normalize();
        Vector3f rayOrigin = new Vector3f((float) eye.getX(), (float) eye.getY(), (float) eye.getZ());
        Vector3f rayDir = new Vector3f((float) dirVec.getX(), (float) dirVec.getY(), (float) dirVec.getZ());

        List<FurniturePlaced> near = placedMgr.getFurniturePlacedNear(player.getLocation(), 5.0);
        List<DedupedShulker> allShulkers = new ArrayList<>();
        Map<NotCartesianParralelBoundingBox, Integer> zoneCounts = new IdentityHashMap<>();

        int furnitureWithShulkers = 0;
        int totalZones = 0;

        for (FurniturePlaced placed : near) {
            if (!(placed.getCreation() instanceof Display display)) continue;
            List<NotCartesianParralelBoundingBox> boxes = display.getBoundingBoxes();
            if (boxes == null || boxes.isEmpty()) continue;

            furnitureWithShulkers++;
            List<Vector3f> furnitureDeduped = new ArrayList<>();

            for (NotCartesianParralelBoundingBox box : boxes) {
                totalZones++;
                int zoneCnt = 0;
                List<Vector3f> pts = box.getAllBorderPoints();
                if (pts != null) {
                    for (Vector3f pt : pts) {
                        if (isWithinDist(furnitureDeduped, pt, 0.35f)) continue;
                        furnitureDeduped.add(pt);
                        allShulkers.add(new DedupedShulker(placed, display, box, pt));
                        zoneCnt++;
                    }
                }
                zoneCounts.put(box, zoneCnt);
            }
        }

        AimedShulker aimed = findAimed(near, rayOrigin, rayDir, allShulkers, zoneCounts);
        PlacePreview preview = placeMode ? computePlacePreview(player, eye, dirVec, rayOrigin, rayDir, near, allShulkers, aimed) : null;

        // Update crisp client-only glowing BlockDisplay boxes only when locations/target changed
        updateGlowBoxes(player, eye.getWorld(), allShulkers, aimed, preview);

        // Light 1px-dot outline ONLY on the 8 corners of the currently aimed zone
        if (aimed != null && eye.getWorld() != null) {
            Particle.DustOptions cornerGold = new Particle.DustOptions(Color.fromRGB(250, 204, 21), 0.7f);
            NotCartesianParralelBoundingBox b = aimed.box();
            Vector3f[] corners = {b.getP0(), b.getP1(), b.getP2(), b.getP3(), b.getP4(), b.getP5(), b.getP6(), b.getP7()};
            for (Vector3f c : corners) {
                if (c == null) continue;
                player.spawnParticle(Particle.DUST, new Location(eye.getWorld(), c.x, c.y, c.z),
                        1, 0, 0, 0, 0, cornerGold);
            }
        }

        return new ScanSummary(furnitureWithShulkers, totalZones, allShulkers.size(), aimed, preview);
    }

    public AimedShulker findAimed(Player player) {
        if (!isAvailable() || player == null || !player.isOnline()) return null;
        FurniturePlacedManager placedMgr = FurniturePlacedManager.getInstance();
        if (placedMgr == null) return null;
        Location eye = player.getEyeLocation();
        Vector dirVec = eye.getDirection().normalize();
        Vector3f rayOrigin = new Vector3f((float) eye.getX(), (float) eye.getY(), (float) eye.getZ());
        Vector3f rayDir = new Vector3f((float) dirVec.getX(), (float) dirVec.getY(), (float) dirVec.getZ());
        List<FurniturePlaced> near = placedMgr.getFurniturePlacedNear(player.getLocation(), 5.5);

        List<DedupedShulker> shulkers = new ArrayList<>();
        Map<NotCartesianParralelBoundingBox, Integer> zoneCounts = new IdentityHashMap<>();
        for (FurniturePlaced placed : near) {
            if (!(placed.getCreation() instanceof Display display)) continue;
            List<NotCartesianParralelBoundingBox> boxes = display.getBoundingBoxes();
            if (boxes == null || boxes.isEmpty()) continue;
            List<Vector3f> furnitureDeduped = new ArrayList<>();
            for (NotCartesianParralelBoundingBox box : boxes) {
                int zCnt = 0;
                List<Vector3f> pts = box.getAllBorderPoints();
                if (pts != null) {
                    for (Vector3f pt : pts) {
                        if (isWithinDist(furnitureDeduped, pt, 0.35f)) continue;
                        furnitureDeduped.add(pt);
                        shulkers.add(new DedupedShulker(placed, display, box, pt));
                        zCnt++;
                    }
                }
                zoneCounts.put(box, zCnt);
            }
        }
        return findAimed(near, rayOrigin, rayDir, shulkers, zoneCounts);
    }

    private AimedShulker findAimed(
            List<FurniturePlaced> near,
            Vector3f rayOrigin,
            Vector3f rayDir,
            List<DedupedShulker> shulkers,
            Map<NotCartesianParralelBoundingBox, Integer> zoneCounts
    ) {
        AimedShulker best = null;
        double bestDistSq = 6.5 * 6.5;

        // 1. Direct raytrace against every rendered Shulker cube (exact crosshair targeting at any angle/pitch)
        Vector eyeVec = new Vector(rayOrigin.x, rayOrigin.y, rayOrigin.z);
        Vector dirVec = new Vector(rayDir.x, rayDir.y, rayDir.z);
        for (DedupedShulker ds : shulkers) {
            org.bukkit.util.BoundingBox shulkerBox = new org.bukkit.util.BoundingBox(
                    ds.basePos().x - 0.14, ds.basePos().y - 0.14, ds.basePos().z - 0.14,
                    ds.basePos().x + 0.14, ds.basePos().y + 0.14, ds.basePos().z + 0.14
            );
            RayTraceResult hit = shulkerBox.rayTrace(eyeVec, dirVec, 6.5);
            if (hit == null) continue;
            Vector hp = hit.getHitPosition();
            Vector3f hitVec = new Vector3f((float) hp.getX(), (float) hp.getY(), (float) hp.getZ());
            double dSq = hitVec.distanceSquared(rayOrigin);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                int count = Math.max(1, zoneCounts.getOrDefault(ds.box(), 1));
                best = new AimedShulker(ds.placed(), ds.display(), ds.box(), hitVec, ds.basePos(), dSq, count);
            }
        }
        if (best != null) return best;

        // 2. Fallback raytrace against full NotCartesianParralelBoundingBox zone faces
        for (FurniturePlaced placed : near) {
            if (!(placed.getCreation() instanceof Display display)) continue;
            List<NotCartesianParralelBoundingBox> boxes = display.getBoundingBoxes();
            if (boxes == null || boxes.isEmpty()) continue;

            for (NotCartesianParralelBoundingBox box : boxes) {
                try {
                    RayTraceResult hit = box.rayTrace(rayOrigin, rayDir);
                    if (hit == null) continue;
                    Vector hp = hit.getHitPosition();
                    Vector3f hitVec = new Vector3f((float) hp.getX(), (float) hp.getY(), (float) hp.getZ());
                    double dSq = hitVec.distanceSquared(rayOrigin);
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        Vector3f closestPt = null;
                        float bestPtDistSq = Float.MAX_VALUE;
                        for (DedupedShulker ds : shulkers) {
                            if (ds.box() != box) continue;
                            float pd = ds.basePos().distanceSquared(hitVec);
                            if (pd < bestPtDistSq) {
                                bestPtDistSq = pd;
                                closestPt = ds.basePos();
                            }
                        }
                        int count = Math.max(1, zoneCounts.getOrDefault(box, 1));
                        best = new AimedShulker(placed, display, box, hitVec, closestPt, dSq, count);
                    }
                } catch (Throwable ignored) {}
            }
        }
        return best;
    }

    private PlacePreview computePlacePreview(
            Player player,
            Location eye,
            Vector dirVec,
            Vector3f rayOrigin,
            Vector3f rayDir,
            List<FurniturePlaced> near,
            List<DedupedShulker> allShulkers,
            AimedShulker aimed
    ) {
        Vector eyeVec = new Vector(rayOrigin.x, rayOrigin.y, rayOrigin.z);
        PlaceSettings settings = getPlaceSettings(player.getUniqueId());
        FurniturePlaced targetPlaced = null;
        Vector3f candidate = null;

        // Resolve nearest furniture either via direct hit or proximity to look ray
        if (aimed != null) {
            targetPlaced = aimed.placed();
        } else {
            targetPlaced = findClosestFurnitureToRay(near, rayOrigin, rayDir, 8.0);
        }
        if (targetPlaced == null) return null;

        // Gather all deduped shulker positions on this specific placed furniture
        List<Vector3f> sameFurniturePts = new ArrayList<>();
        for (DedupedShulker ds : allShulkers) {
            if (ds.placed() == targetPlaced) {
                sameFurniturePts.add(ds.basePos());
            }
        }

        if (settings.anchor == PlaceAnchor.FREE_RAY) {
            // Free Ray mode: place directly at rayOrigin + rayDir * rayDepth + Y offset
            candidate = new Vector3f(rayOrigin).fma(settings.rayDepth, rayDir);
            candidate.y += settings.yOffset;
        } else {
            // Face Snap mode: offset by configured stepDist outward from aimed face, or project onto seat plane
            if (aimed != null && aimed.aimedShulkerPos() != null) {
                org.bukkit.util.BoundingBox cube = new org.bukkit.util.BoundingBox(
                        aimed.aimedShulkerPos().x - 0.14, aimed.aimedShulkerPos().y - 0.14, aimed.aimedShulkerPos().z - 0.14,
                        aimed.aimedShulkerPos().x + 0.14, aimed.aimedShulkerPos().y + 0.14, aimed.aimedShulkerPos().z + 0.14
                );
                RayTraceResult cubeHit = cube.rayTrace(eyeVec, dirVec, 9.0);
                if (cubeHit != null && cubeHit.getHitBlockFace() != null) {
                    var face = cubeHit.getHitBlockFace();
                    candidate = new Vector3f(
                            aimed.aimedShulkerPos().x + face.getModX() * settings.stepDist,
                            aimed.aimedShulkerPos().y + face.getModY() * settings.stepDist + settings.yOffset,
                            aimed.aimedShulkerPos().z + face.getModZ() * settings.stepDist
                    );
                } else {
                    candidate = new Vector3f(aimed.hitPoint());
                    candidate.y += settings.yOffset;
                }
            } else if (aimed != null) {
                candidate = new Vector3f(aimed.hitPoint());
                candidate.y += settings.yOffset;
            }

            if (candidate == null) {
                Location baseLoc = getPlacedBaseLocation(targetPlaced);
                double planeY = baseLoc != null ? baseLoc.getY() + 0.5 : eye.getY() - 0.5;
                double bestRayDistSq = Double.MAX_VALUE;
                for (Vector3f pt : sameFurniturePts) {
                    float t = Math.max(0f, new Vector3f(pt).sub(rayOrigin).dot(rayDir));
                    Vector3f closestOnRay = new Vector3f(rayOrigin).fma(t, rayDir);
                    double dSq = closestOnRay.distanceSquared(pt);
                    if (dSq < bestRayDistSq) {
                        bestRayDistSq = dSq;
                        planeY = pt.y;
                    }
                }
                planeY += settings.yOffset;

                if (Math.abs(rayDir.y) > 0.08f) {
                    float t = (float) ((planeY - rayOrigin.y) / rayDir.y);
                    if (t > 0.2f && t <= 8.5f) {
                        candidate = new Vector3f(rayOrigin).fma(t, rayDir);
                    }
                }
                if (candidate == null) {
                    RayTraceResult blockHit = player.rayTraceBlocks(8.0);
                    if (blockHit != null) {
                        Vector hp = blockHit.getHitPosition();
                        candidate = new Vector3f((float) hp.getX(), (float) planeY, (float) hp.getZ());
                    } else if (baseLoc != null) {
                        candidate = new Vector3f((float) baseLoc.getX(), (float) planeY, (float) baseLoc.getZ());
                    }
                }
            }

            if (candidate != null) {
                // Guard against MyFurniture's hardcoded 0.35m dedupe eating the new shulker
                candidate = pushClearOfExisting(candidate, sameFurniturePts, Math.max(0.356f, Math.min(0.42f, settings.stepDist)));
            }
        }

        if (candidate == null) return null;

        double[] local = worldToLocalUnits(targetPlaced, candidate);
        if (local == null) return null;

        // Clamp within reasonable range around the furniture (±4 blocks)
        if (Math.abs(local[0]) > 64 || Math.abs(local[1]) > 64 || Math.abs(local[2]) > 64) {
            return null;
        }
        return new PlacePreview(targetPlaced, candidate, local, !isWithinDist(sameFurniturePts, candidate, 0.352f));
    }

    private static FurniturePlaced findClosestFurnitureToRay(List<FurniturePlaced> near, Vector3f rayOrigin, Vector3f rayDir, double maxRange) {
        FurniturePlaced best = null;
        double bestScore = Double.MAX_VALUE;
        for (FurniturePlaced placed : near) {
            Location loc = getPlacedBaseLocation(placed);
            if (loc == null) continue;
            Vector3f center = new Vector3f((float) loc.getX(), (float) loc.getY() + 0.5f, (float) loc.getZ());
            float t = center.sub(rayOrigin, new Vector3f()).dot(rayDir);
            if (t < 0 || t > maxRange) continue;
            Vector3f proj = new Vector3f(rayOrigin).fma(t, rayDir);
            double perpDistSq = proj.distanceSquared(center);
            if (perpDistSq <= 2.4 * 2.4 && perpDistSq < bestScore) {
                bestScore = perpDistSq;
                best = placed;
            }
        }
        return best;
    }

    private static Vector3f pushClearOfExisting(Vector3f candidate, List<Vector3f> existing, float minClearance) {
        Vector3f res = new Vector3f(candidate);
        float minSq = minClearance * minClearance;
        for (int pass = 0; pass < 6; pass++) {
            Vector3f nearest = null;
            float bestSq = minSq;
            for (Vector3f pt : existing) {
                float dSq = res.distanceSquared(pt);
                if (dSq < bestSq) {
                    bestSq = dSq;
                    nearest = pt;
                }
            }
            if (nearest == null) break;
            Vector3f away = new Vector3f(res).sub(nearest);
            if (pass < 4) {
                away.y = 0; // First try horizontal ring adjustment at seat height
            }
            if (away.lengthSquared() < 1e-5f) {
                away.set(0f, pass >= 4 ? 1f : 0f, pass >= 4 ? 0f : 1f);
            } else {
                away.normalize();
            }
            res = new Vector3f(nearest).fma(minClearance, away);
            if (pass < 4) res.y = candidate.y;
        }
        return res;
    }

    private static Location getPlacedBaseLocation(FurniturePlaced placed) {
        if (placed == null) return null;
        return placed.getMainEntity() != null ? placed.getMainEntity().getLocation() : placed.getLocation();
    }

    private static double[] worldToLocalUnits(FurniturePlaced placed, Vector3f worldPt) {
        Location baseLoc = getPlacedBaseLocation(placed);
        if (baseLoc == null || worldPt == null) return null;
        float angleRad = (float) Math.toRadians(-baseLoc.getYaw() + 180.0);
        Vector3f local = new Vector3f(
                (float) (worldPt.x - baseLoc.getX()),
                (float) (worldPt.y - baseLoc.getY()),
                (float) (worldPt.z - baseLoc.getZ())
        ).rotateY(-angleRad).add(0.5f, 0.5f, 0.5f).mul(16.0f);
        return new double[]{round3(local.x), round3(local.y), round3(local.z)};
    }

    private void updateGlowBoxes(Player player, World world, List<DedupedShulker> shulkers, AimedShulker aimed, PlacePreview preview) {
        if (world == null || !Bukkit.getPluginManager().isPluginEnabled("ProtocolLib")) return;

        // Build deterministic signature of shulker positions + aimed shulker + green ghost preview
        StringBuilder sigBuilder = new StringBuilder(world.getName()).append(':').append(shulkers.size());
        for (DedupedShulker ds : shulkers) {
            boolean isAimedShulker = aimed != null && aimed.aimedShulkerPos() == ds.basePos();
            boolean isAimedZone = aimed != null && aimed.box() == ds.box();
            sigBuilder.append('|')
                    .append(Math.round(ds.basePos().x * 20)).append(',')
                    .append(Math.round(ds.basePos().y * 20)).append(',')
                    .append(Math.round(ds.basePos().z * 20)).append(':')
                    .append(isAimedShulker ? 'G' : (isAimedZone ? 'C' : 'M'));
        }
        if (preview != null) {
            sigBuilder.append("|P:")
                    .append(Math.round(preview.worldPos().x * 20)).append(',')
                    .append(Math.round(preview.worldPos().y * 20)).append(',')
                    .append(Math.round(preview.worldPos().z * 20)).append(':')
                    .append(preview.valid() ? 'V' : 'X');
        }
        String newSig = sigBuilder.toString();

        ViewerBoxState state = viewerBoxes.computeIfAbsent(player.getUniqueId(), k -> new ViewerBoxState());
        if (newSig.equals(state.signature)) return;

        if (!state.entityIds.isEmpty()) {
            destroyPacketEntities(player, state.entityIds);
            state.entityIds.clear();
        }
        state.signature = newSig;

        int maxBoxes = Math.min(shulkers.size(), 160);
        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        for (int i = 0; i < maxBoxes; i++) {
            DedupedShulker ds = shulkers.get(i);
            boolean isAimedShulker = aimed != null && aimed.aimedShulkerPos() == ds.basePos();
            boolean isAimedZone = aimed != null && aimed.box() == ds.box();

            Material mat = isAimedShulker
                    ? Material.GOLD_BLOCK
                    : (isAimedZone ? Material.LIGHT_BLUE_STAINED_GLASS : Material.MAGENTA_STAINED_GLASS);
            Color glowCol = isAimedShulker
                    ? Color.fromRGB(250, 204, 21)
                    : (isAimedZone ? Color.fromRGB(56, 189, 248) : Color.fromRGB(236, 72, 153));
            float size = isAimedShulker ? 0.16f : (isAimedZone ? 0.12f : 0.10f);

            Location loc = new Location(world, ds.basePos().x, ds.basePos().y, ds.basePos().z);
            int eid = spawnGlowBoxForPlayer(pm, player, loc, mat, glowCol, size);
            if (eid != -1) {
                state.entityIds.add(eid);
            }
        }

        if (preview != null) {
            Material pMat = preview.valid() ? Material.LIME_STAINED_GLASS : Material.ORANGE_STAINED_GLASS;
            Color pCol = preview.valid() ? Color.fromRGB(74, 222, 128) : Color.fromRGB(251, 146, 60);
            Location pLoc = new Location(world, preview.worldPos().x, preview.worldPos().y, preview.worldPos().z);
            int eid = spawnGlowBoxForPlayer(pm, player, pLoc, pMat, pCol, 0.15f);
            if (eid != -1) {
                state.entityIds.add(eid);
            }
        }
    }

    private int spawnGlowBoxForPlayer(ProtocolManager pm, Player player, Location centerLoc,
                                      Material mat, Color glowColor, float size) {
        try {
            int eid = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
            UUID uuid = UUID.randomUUID();

            PacketContainer spawn = pm.createPacket(PacketType.Play.Server.SPAWN_ENTITY);
            spawn.getIntegers().write(0, eid);
            spawn.getUUIDs().write(0, uuid);
            spawn.getEntityTypeModifier().write(0, EntityType.BLOCK_DISPLAY);
            spawn.getDoubles().write(0, centerLoc.getX());
            spawn.getDoubles().write(1, centerLoc.getY());
            spawn.getDoubles().write(2, centerLoc.getZ());

            BlockDisplay dummy = centerLoc.getWorld().createEntity(centerLoc, BlockDisplay.class);
            dummy.setBlock(mat.createBlockData());
            float half = size * 0.5f;
            dummy.setTransformation(new Transformation(
                    new Vector3f(-half, -half, -half),
                    new Quaternionf(),
                    new Vector3f(size, size, size),
                    new Quaternionf()
            ));
            dummy.setGlowing(true);
            dummy.setGlowColorOverride(glowColor);
            dummy.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
            dummy.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);
            dummy.setViewRange(1.5f);

            WrappedDataWatcher watcher = WrappedDataWatcher.getEntityWatcher(dummy);
            List<WrappedDataValue> dataValues = new ArrayList<>();
            for (WrappedWatchableObject obj : watcher.getWatchableObjects()) {
                dataValues.add(new WrappedDataValue(
                        obj.getIndex(),
                        obj.getWatcherObject().getSerializer(),
                        obj.getRawValue()
                ));
            }
            PacketContainer meta = pm.createPacket(PacketType.Play.Server.ENTITY_METADATA);
            meta.getIntegers().write(0, eid);
            meta.getDataValueCollectionModifier().write(0, dataValues);

            pm.sendServerPacket(player, spawn);
            pm.sendServerPacket(player, meta);
            return eid;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private void destroyPacketEntities(Player player, List<Integer> entityIds) {
        if (player == null || !player.isOnline() || entityIds.isEmpty()) return;
        if (!Bukkit.getPluginManager().isPluginEnabled("ProtocolLib")) return;
        try {
            PacketContainer destroy = ProtocolLibrary.getProtocolManager().createPacket(PacketType.Play.Server.ENTITY_DESTROY);
            destroy.getIntLists().write(0, new ArrayList<>(entityIds));
            ProtocolLibrary.getProtocolManager().sendServerPacket(player, destroy);
        } catch (Throwable ignored) {}
    }

    /**
     * Removes ONLY the single aimed Shulker. If its zone only spawns 1 Shulker, deletes that zone;
     * if the zone is a multi-shulker box, bakes that zone into individual remaining 3u micro-zones
     * minus the clicked Shulker so all other Shulkers stay intact (and Undo restores the whole zone).
     */
    public EditResult removeSingleAimedShulker(Player player) {
        AimedShulker aimed = findAimed(player);
        if (aimed == null) {
            return new EditResult(false, "No MyFurniture Shulker targeted within 9m.", null, 0, 0);
        }
        String furnitureId = aimed.placed().getFurnitureID();
        String zoneId = aimed.box().getId();
        if (aimed.zoneShulkerCount() <= 1 || aimed.aimedShulkerPos() == null) {
            return removeZoneById(player, furnitureId, zoneId);
        }

        Furniture furniture = FurnitureManager.getInstance().getFurniture(furnitureId).orElse(null);
        if (furniture == null || furniture.getDisplayFeatures() == null
                || furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature() == null) {
            return new EditResult(false, "Furniture config not loaded for '" + furnitureId + "'.", furnitureId, 0, 0);
        }

        BoundingBoxZoneGroupFeature group = furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature();
        Map<String, BoundingBoxZoneFeature> current = group.getBoundingBoxZones();
        if (current == null || !current.containsKey(zoneId)) {
            return new EditResult(false, "Zone '" + zoneId + "' not found in " + furnitureId + " config.", furnitureId, 0, 0);
        }

        Location baseLoc = aimed.placed().getMainEntity() != null
                ? aimed.placed().getMainEntity().getLocation()
                : aimed.placed().getLocation();
        if (baseLoc == null) {
            return removeZoneById(player, furnitureId, zoneId);
        }

        // Reproduce MyFurniture's exact 0.35m dedupe across the furniture's boxes to isolate remaining points in this zone
        List<Vector3f> furnitureDeduped = new ArrayList<>();
        List<Vector3f> remainingPoints = new ArrayList<>();
        List<NotCartesianParralelBoundingBox> boxes = aimed.display().getBoundingBoxes();
        if (boxes != null) {
            for (NotCartesianParralelBoundingBox b : boxes) {
                List<Vector3f> pts = b.getAllBorderPoints();
                if (pts == null) continue;
                for (Vector3f pt : pts) {
                    if (isWithinDist(furnitureDeduped, pt, 0.35f)) continue;
                    furnitureDeduped.add(pt);
                    if (b == aimed.box()) {
                        if (pt != aimed.aimedShulkerPos() && pt.distanceSquared(aimed.aimedShulkerPos()) > 1e-6f) {
                            remainingPoints.add(pt);
                        }
                    }
                }
            }
        }

        pushUndoSnapshot(player.getUniqueId(), furnitureId,
                "Remove 1 shulker from '" + zoneId + "'", current);

        Map<String, BoundingBoxZoneFeature> updated = new LinkedHashMap<>();
        for (Map.Entry<String, BoundingBoxZoneFeature> e : current.entrySet()) {
            if (e.getKey().equals(zoneId)) continue;
            updated.put(e.getKey(), e.getValue());
        }

        float angleRad = (float) Math.toRadians(-baseLoc.getYaw() + 180.0);
        double bx = baseLoc.getX();
        double by = baseLoc.getY();
        double bz = baseLoc.getZ();

        int idx = 0;
        for (Vector3f pt : remainingPoints) {
            // Exact inverse of MyFurniture Display.loadBoundingBoxes transform
            Vector3f local = new Vector3f(
                    (float) (pt.x - bx),
                    (float) (pt.y - by),
                    (float) (pt.z - bz)
            ).rotateY(-angleRad).add(0.5f, 0.5f, 0.5f).mul(16.0f);

            double u = round3(local.x);
            double v = round3(local.y);
            double w = round3(local.z);

            String newKey = zoneId + "_s" + idx;
            while (updated.containsKey(newKey)) {
                idx++;
                newKey = zoneId + "_s" + idx;
            }
            idx++;

            // 2.0u cube (p0 = exact point, max diagonal ~0.217m < 0.35m) => spawns 1 Shulker at exact spot
            BoundingBoxZoneFeature micro = new BoundingBoxZoneFeature(group, newKey);
            micro.getFrom().setValue(new Double[]{u, v, w});
            micro.getTo().setValue(new Double[]{round3(u + 2.0), round3(v + 2.0), round3(w + 2.0)});
            updated.put(newKey, micro);
        }

        group.setBoundingBoxZones(updated);
        saveZonesToYaml(furniture, updated);
        int updatedCount = refreshAllPlacedInstances(furnitureId, furniture);
        clearBoxes(player);
        return new EditResult(true,
                "Removed 1 shulker from " + furnitureId + " (" + remainingPoints.size() + " left in zone '" + zoneId + "')!",
                furnitureId, updatedCount, updated.size());
    }

    /**
     * Places a single 2.0u micro-shulker onto the targeted furniture at the exact green ghost preview
     * position, saves YAML, refreshes all placed server instances, and supports full Undo.
     */
    public EditResult addSingleShulkerAtAim(Player player) {
        if (!isAvailable() || player == null) {
            return new EditResult(false, "MyFurniture / SCore is not loaded.", null, 0, 0);
        }
        FurniturePlacedManager placedMgr = FurniturePlacedManager.getInstance();
        if (placedMgr == null) {
            return new EditResult(false, "FurniturePlacedManager unavailable.", null, 0, 0);
        }

        Location eye = player.getEyeLocation();
        Vector dirVec = eye.getDirection().normalize();
        Vector3f rayOrigin = new Vector3f((float) eye.getX(), (float) eye.getY(), (float) eye.getZ());
        Vector3f rayDir = new Vector3f((float) dirVec.getX(), (float) dirVec.getY(), (float) dirVec.getZ());

        List<FurniturePlaced> near = placedMgr.getFurniturePlacedNear(player.getLocation(), 5.5);
        List<DedupedShulker> allShulkers = new ArrayList<>();
        Map<NotCartesianParralelBoundingBox, Integer> zoneCounts = new IdentityHashMap<>();
        for (FurniturePlaced placed : near) {
            if (!(placed.getCreation() instanceof Display display)) continue;
            List<NotCartesianParralelBoundingBox> boxes = display.getBoundingBoxes();
            if (boxes == null) continue;
            List<Vector3f> furnitureDeduped = new ArrayList<>();
            for (NotCartesianParralelBoundingBox box : boxes) {
                int zCnt = 0;
                List<Vector3f> pts = box.getAllBorderPoints();
                if (pts != null) {
                    for (Vector3f pt : pts) {
                        if (isWithinDist(furnitureDeduped, pt, 0.35f)) continue;
                        furnitureDeduped.add(pt);
                        allShulkers.add(new DedupedShulker(placed, display, box, pt));
                        zCnt++;
                    }
                }
                zoneCounts.put(box, zCnt);
            }
        }

        AimedShulker aimed = findAimed(near, rayOrigin, rayDir, allShulkers, zoneCounts);
        PlacePreview preview = computePlacePreview(player, eye, dirVec, rayOrigin, rayDir, near, allShulkers, aimed);
        if (preview == null) {
            return new EditResult(false, "Look at a MyFurniture piece or gap to place a Shulker.", null, 0, 0);
        }
        if (!preview.valid()) {
            return new EditResult(false, "Too close (<0.35m) to an existing Shulker here.", preview.placed().getFurnitureID(), 0, 0);
        }

        String furnitureId = preview.placed().getFurnitureID();
        Furniture furniture = FurnitureManager.getInstance().getFurniture(furnitureId).orElse(null);
        if (furniture == null || furniture.getDisplayFeatures() == null
                || furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature() == null) {
            return new EditResult(false, "Furniture config not loaded for '" + furnitureId + "'.", furnitureId, 0, 0);
        }

        BoundingBoxZoneGroupFeature group = furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature();
        Map<String, BoundingBoxZoneFeature> current = group.getBoundingBoxZones() != null
                ? new LinkedHashMap<>(group.getBoundingBoxZones()) : new LinkedHashMap<>();

        pushUndoSnapshot(player.getUniqueId(), furnitureId, "Add 1 shulker", current);

        String newKey = nextUniqueKey(current, "s");
        double[] locU = preview.localCoords();
        BoundingBoxZoneFeature micro = new BoundingBoxZoneFeature(group, newKey);
        micro.getFrom().setValue(new Double[]{locU[0], locU[1], locU[2]});
        micro.getTo().setValue(new Double[]{round3(locU[0] + 2.0), round3(locU[1] + 2.0), round3(locU[2] + 2.0)});
        current.put(newKey, micro);

        group.setBoundingBoxZones(current);
        saveZonesToYaml(furniture, current);
        int updatedCount = refreshAllPlacedInstances(furnitureId, furniture);
        clearBoxes(player);
        return new EditResult(true,
                "Added shulker '" + newKey + "' on " + furnitureId + " at ["
                        + locU[0] + ", " + locU[1] + ", " + locU[2] + "]!",
                furnitureId, updatedCount, current.size());
    }

    /**
     * Automatically fills hollow interior gaps across a furniture piece's horizontal span at the aimed
     * seat/surface Y level using 6.4u (~0.40m) spacing so players never sink into wide couches or tables.
     */
    public EditResult fillSurfaceGaps(Player player, String explicitId) {
        if (!isAvailable() || player == null) {
            return new EditResult(false, "MyFurniture / SCore is not loaded.", null, 0, 0);
        }
        FurniturePlacedManager placedMgr = FurniturePlacedManager.getInstance();
        if (placedMgr == null) {
            return new EditResult(false, "FurniturePlacedManager unavailable.", null, 0, 0);
        }

        Location eye = player.getEyeLocation();
        Vector dirVec = eye.getDirection().normalize();
        Vector3f rayOrigin = new Vector3f((float) eye.getX(), (float) eye.getY(), (float) eye.getZ());
        Vector3f rayDir = new Vector3f((float) dirVec.getX(), (float) dirVec.getY(), (float) dirVec.getZ());

        List<FurniturePlaced> near = placedMgr.getFurniturePlacedNear(player.getLocation(), 5.5);
        FurniturePlaced targetPlaced = null;
        AimedShulker aimed = findAimed(player);
        if (explicitId != null && !explicitId.isBlank()) {
            for (FurniturePlaced fp : near) {
                if (explicitId.equalsIgnoreCase(fp.getFurnitureID())) {
                    targetPlaced = fp;
                    break;
                }
            }
        }
        if (targetPlaced == null && aimed != null) {
            targetPlaced = aimed.placed();
        }
        if (targetPlaced == null) {
            targetPlaced = findClosestFurnitureToRay(near, rayOrigin, rayDir, 10.0);
        }
        if (targetPlaced == null || !(targetPlaced.getCreation() instanceof Display display)) {
            return new EditResult(false, "Look at the furniture whose hollow gaps you want to fill.", explicitId, 0, 0);
        }

        String furnitureId = targetPlaced.getFurnitureID();
        Furniture furniture = FurnitureManager.getInstance().getFurniture(furnitureId).orElse(null);
        if (furniture == null || furniture.getDisplayFeatures() == null
                || furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature() == null) {
            return new EditResult(false, "Furniture config not loaded for '" + furnitureId + "'.", furnitureId, 0, 0);
        }

        BoundingBoxZoneGroupFeature group = furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature();
        Map<String, BoundingBoxZoneFeature> current = group.getBoundingBoxZones();
        if (current == null || current.isEmpty()) {
            return new EditResult(false, furnitureId + " has no zones yet (use Add 1x1x1 Zone first).", furnitureId, 0, 0);
        }

        // Collect all existing local-space points + span across existing zones
        double minU = Double.MAX_VALUE, maxU = -Double.MAX_VALUE;
        double minW = Double.MAX_VALUE, maxW = -Double.MAX_VALUE;
        List<double[]> existingLocalPts = new ArrayList<>();
        List<Vector3f> furnitureDeduped = new ArrayList<>();
        if (display.getBoundingBoxes() != null) {
            for (NotCartesianParralelBoundingBox box : display.getBoundingBoxes()) {
                List<Vector3f> pts = box.getAllBorderPoints();
                if (pts == null) continue;
                for (Vector3f pt : pts) {
                    if (isWithinDist(furnitureDeduped, pt, 0.35f)) continue;
                    furnitureDeduped.add(pt);
                    double[] lp = worldToLocalUnits(targetPlaced, pt);
                    if (lp != null) {
                        existingLocalPts.add(lp);
                        minU = Math.min(minU, lp[0]);
                        maxU = Math.max(maxU, lp[0]);
                        minW = Math.min(minW, lp[2]);
                        maxW = Math.max(maxW, lp[2]);
                    }
                }
            }
        }
        if (existingLocalPts.isEmpty()) {
            return new EditResult(false, "Could not resolve existing shulker bounds on " + furnitureId + ".", furnitureId, 0, 0);
        }

        // Target Y height: aimed shulker's local Y if looking at one, otherwise midpoint Y (~seat height), plus Y offset
        PlaceSettings settings = getPlaceSettings(player.getUniqueId());
        double targetV = 8.0;
        if (aimed != null && aimed.placed() == targetPlaced && aimed.aimedShulkerPos() != null) {
            double[] aimedLocal = worldToLocalUnits(targetPlaced, aimed.aimedShulkerPos());
            if (aimedLocal != null) targetV = aimedLocal[1];
        } else {
            double minV = Double.MAX_VALUE, maxV = -Double.MAX_VALUE;
            for (double[] lp : existingLocalPts) {
                minV = Math.min(minV, lp[1]);
                maxV = Math.max(maxV, lp[1]);
            }
            targetV = round3((minV + maxV) * 0.5);
        }
        targetV = round3(targetV + settings.yOffset * 16.0);

        pushUndoSnapshot(player.getUniqueId(), furnitureId, "Fill gaps at Y=" + round2(targetV), current);
        Map<String, BoundingBoxZoneFeature> updated = new LinkedHashMap<>(current);

        int added = 0;
        double stepDistMeters = Math.max(0.355, Math.min(1.0, settings.stepDist));
        double stepU = stepDistMeters * 16.0;
        double minClearUnitsSq = (0.352 * 16.0) * (0.352 * 16.0);

        // Also include exact center point first so tiny/small objects get filled cleanly if clear
        List<double[]> candidateCoords = new ArrayList<>();
        candidateCoords.add(new double[]{round3((minU + maxU) * 0.5), targetV, round3((minW + maxW) * 0.5)});
        for (double u = minU + 2.0; u <= maxU - 2.0; u += stepU) {
            for (double w = minW + 2.0; w <= maxW - 2.0; w += stepU) {
                candidateCoords.add(new double[]{round3(u), targetV, round3(w)});
            }
        }

        for (double[] c : candidateCoords) {
            double ru = c[0], rv = c[1], rw = c[2];
            boolean tooClose = false;
            for (double[] ex : existingLocalPts) {
                double dx = ex[0] - ru;
                double dy = ex[1] - rv;
                double dz = ex[2] - rw;
                if (dx * dx + dy * dy + dz * dz < minClearUnitsSq) {
                    tooClose = true;
                    break;
                }
            }
            if (tooClose) continue;

            String key = nextUniqueKey(updated, "fill");
            BoundingBoxZoneFeature micro = new BoundingBoxZoneFeature(group, key);
            micro.getFrom().setValue(new Double[]{ru, rv, rw});
            micro.getTo().setValue(new Double[]{round3(ru + 2.0), round3(rv + 2.0), round3(rw + 2.0)});
            updated.put(key, micro);
            existingLocalPts.add(new double[]{ru, rv, rw});
            added++;
            if (added >= 80) break;
        }

        if (added == 0) {
            undoStacks.get(player.getUniqueId()).pop(); // No change made
            return new EditResult(false, "No hollow gaps (>=0.37m) found at Y=" + round2(targetV) + " on " + furnitureId + ".", furnitureId, 0, updated.size());
        }

        group.setBoundingBoxZones(updated);
        saveZonesToYaml(furniture, updated);
        int updatedCount = refreshAllPlacedInstances(furnitureId, furniture);
        clearBoxes(player);
        return new EditResult(true,
                "Filled " + added + " hollow gap shulker(s) on " + furnitureId + " at Y=" + round2(targetV) + "u!",
                furnitureId, updatedCount, updated.size());
    }

    private static String nextUniqueKey(Map<String, BoundingBoxZoneFeature> map, String prefix) {
        int i = 0;
        while (map.containsKey(prefix + i)) {
            i++;
        }
        return prefix + i;
    }

    public EditResult removeAimedZone(Player player) {
        AimedShulker aimed = findAimed(player);
        if (aimed == null) {
            return new EditResult(false, "No MyFurniture Shulker targeted within 9m.", null, 0, 0);
        }
        return removeZoneById(player, aimed.placed().getFurnitureID(), aimed.box().getId());
    }

    public EditResult removeZoneById(Player player, String furnitureId, String zoneId) {
        Furniture furniture = FurnitureManager.getInstance().getFurniture(furnitureId).orElse(null);
        if (furniture == null || furniture.getDisplayFeatures() == null
                || furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature() == null) {
            return new EditResult(false, "Furniture config not loaded for '" + furnitureId + "'.", furnitureId, 0, 0);
        }

        BoundingBoxZoneGroupFeature group = furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature();
        Map<String, BoundingBoxZoneFeature> current = group.getBoundingBoxZones();
        if (current == null || !current.containsKey(zoneId)) {
            return new EditResult(false, "Zone '" + zoneId + "' not found in " + furnitureId + " config.", furnitureId, 0, 0);
        }

        pushUndoSnapshot(player.getUniqueId(), furnitureId, "Remove zone '" + zoneId + "'", current);

        Map<String, BoundingBoxZoneFeature> updated = new LinkedHashMap<>(current);
        updated.remove(zoneId);
        group.setBoundingBoxZones(updated);

        saveZonesToYaml(furniture, updated);
        int updatedCount = refreshAllPlacedInstances(furnitureId, furniture);
        clearBoxes(player);
        return new EditResult(true,
                "Removed zone '" + zoneId + "' from " + furnitureId + "!",
                furnitureId, updatedCount, updated.size());
    }

    public EditResult clearAllZones(Player player, String furnitureId) {
        Furniture furniture = FurnitureManager.getInstance().getFurniture(furnitureId).orElse(null);
        if (furniture == null || furniture.getDisplayFeatures() == null
                || furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature() == null) {
            return new EditResult(false, "Furniture config not loaded for '" + furnitureId + "'.", furnitureId, 0, 0);
        }
        BoundingBoxZoneGroupFeature group = furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature();
        Map<String, BoundingBoxZoneFeature> current = group.getBoundingBoxZones();
        if (current == null || current.isEmpty()) {
            return new EditResult(false, furnitureId + " already has 0 shulker zones.", furnitureId, 0, 0);
        }
        pushUndoSnapshot(player.getUniqueId(), furnitureId, "Clear all zones", current);
        Map<String, BoundingBoxZoneFeature> empty = new LinkedHashMap<>();
        group.setBoundingBoxZones(empty);
        saveZonesToYaml(furniture, empty);
        int updatedCount = refreshAllPlacedInstances(furnitureId, furniture);
        clearBoxes(player);
        return new EditResult(true,
                "Cleared ALL (" + current.size() + ") shulker zones from " + furnitureId + "!",
                furnitureId, updatedCount, 0);
    }

    public EditResult setZoneBounds(Player player, String furnitureId, String zoneId,
                                    double[] from, double[] to) {
        Furniture furniture = FurnitureManager.getInstance().getFurniture(furnitureId).orElse(null);
        if (furniture == null || furniture.getDisplayFeatures() == null
                || furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature() == null) {
            return new EditResult(false, "Furniture config not loaded for '" + furnitureId + "'.", furnitureId, 0, 0);
        }
        BoundingBoxZoneGroupFeature group = furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature();
        Map<String, BoundingBoxZoneFeature> current = group.getBoundingBoxZones() != null
                ? new LinkedHashMap<>(group.getBoundingBoxZones()) : new LinkedHashMap<>();

        pushUndoSnapshot(player.getUniqueId(), furnitureId, "Set zone '" + zoneId + "'", current);

        BoundingBoxZoneFeature zone = current.get(zoneId);
        boolean isNew = zone == null;
        if (zone == null) {
            zone = new BoundingBoxZoneFeature(group, zoneId);
            current.put(zoneId, zone);
        }
        zone.getFrom().setValue(new Double[]{round2(from[0]), round2(from[1]), round2(from[2])});
        zone.getTo().setValue(new Double[]{round2(to[0]), round2(to[1]), round2(to[2])});
        group.setBoundingBoxZones(current);

        saveZonesToYaml(furniture, current);
        int updatedCount = refreshAllPlacedInstances(furnitureId, furniture);
        clearBoxes(player);
        return new EditResult(true,
                (isNew ? "Added" : "Updated") + " zone '" + zoneId + "' on " + furnitureId + "!",
                furnitureId, updatedCount, current.size());
    }

    public EditResult addDefaultZone(Player player, String furnitureId) {
        Furniture furniture = FurnitureManager.getInstance().getFurniture(furnitureId).orElse(null);
        if (furniture == null || furniture.getDisplayFeatures() == null
                || furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature() == null) {
            return new EditResult(false, "Furniture config not loaded for '" + furnitureId + "'.", furnitureId, 0, 0);
        }
        Map<String, BoundingBoxZoneFeature> current = furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature().getBoundingBoxZones();
        int idx = 0;
        while (current != null && current.containsKey(String.valueOf(idx))) idx++;
        return setZoneBounds(player, furnitureId, String.valueOf(idx), new double[]{0, 0, 0}, new double[]{16, 16, 16});
    }

    public EditResult trimNearestEdge(Player player) {
        AimedShulker aimed = findAimed(player);
        if (aimed == null) {
            return new EditResult(false, "No MyFurniture Shulker targeted within 9m.", null, 0, 0);
        }
        String furnitureId = aimed.placed().getFurnitureID();
        String zoneId = aimed.box().getId();

        Furniture furniture = FurnitureManager.getInstance().getFurniture(furnitureId).orElse(null);
        if (furniture == null || furniture.getDisplayFeatures() == null
                || furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature() == null) {
            return new EditResult(false, "Furniture config not loaded for '" + furnitureId + "'.", furnitureId, 0, 0);
        }

        BoundingBoxZoneGroupFeature group = furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature();
        Map<String, BoundingBoxZoneFeature> current = group.getBoundingBoxZones();
        BoundingBoxZoneFeature targetZone = current != null ? current.get(zoneId) : null;
        if (targetZone == null) {
            return new EditResult(false, "Zone '" + zoneId + "' not found in " + furnitureId + " config.", furnitureId, 0, 0);
        }

        double[] from = readTriple(targetZone.getFrom().getValue(), 0.0);
        double[] to = readTriple(targetZone.getTo().getValue(), 16.0);

        int bestFace = pickClosestTrimFace(aimed.box(), aimed.hitPoint(), from, to);
        if (bestFace < 0) {
            return removeZoneById(player, furnitureId, zoneId);
        }

        pushUndoSnapshot(player.getUniqueId(), furnitureId, "Trim zone '" + zoneId + "'", current);

        int axis = bestFace / 2;
        boolean isMax = (bestFace % 2) == 1;
        double span = to[axis] - from[axis];
        double trim = Math.min(16.0, Math.max(4.0, span - 8.0));
        if (isMax) {
            to[axis] = round2(to[axis] - trim);
        } else {
            from[axis] = round2(from[axis] + trim);
        }

        targetZone.getFrom().setValue(new Double[]{from[0], from[1], from[2]});
        targetZone.getTo().setValue(new Double[]{to[0], to[1], to[2]});

        saveZonesToYaml(furniture, current);
        int updatedCount = refreshAllPlacedInstances(furnitureId, furniture);
        clearBoxes(player);
        String axisName = axis == 0 ? "X" : (axis == 1 ? "Y" : "Z");
        return new EditResult(true,
                "Trimmed " + (isMax ? "+" : "-") + axisName + " face of '" + zoneId + "' on " + furnitureId
                        + " (" + (int) trim + "u).",
                furnitureId, updatedCount, current.size());
    }

    public EditResult undoLastEdit(Player player) {
        ArrayDeque<UndoEntry> stack = undoStacks.get(player.getUniqueId());
        if (stack == null || stack.isEmpty()) {
            return new EditResult(false, "Nothing to undo.", null, 0, 0);
        }
        UndoEntry entry = stack.pop();
        Furniture furniture = FurnitureManager.getInstance().getFurniture(entry.furnitureId()).orElse(null);
        if (furniture == null || furniture.getDisplayFeatures() == null
                || furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature() == null) {
            return new EditResult(false, "Cannot undo: furniture '" + entry.furnitureId() + "' is not loaded.", entry.furnitureId(), 0, 0);
        }

        BoundingBoxZoneGroupFeature group = furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature();
        Map<String, BoundingBoxZoneFeature> restored = new LinkedHashMap<>();
        for (Map.Entry<String, ZoneSnapshot> e : entry.previousZones().entrySet()) {
            ZoneSnapshot snap = e.getValue();
            BoundingBoxZoneFeature zone = new BoundingBoxZoneFeature(group, snap.zoneId());
            zone.getFrom().setValue(new Double[]{snap.from()[0], snap.from()[1], snap.from()[2]});
            zone.getTo().setValue(new Double[]{snap.to()[0], snap.to()[1], snap.to()[2]});
            restored.put(snap.zoneId(), zone);
        }
        group.setBoundingBoxZones(restored);
        saveZonesToYaml(furniture, restored);
        int updatedCount = refreshAllPlacedInstances(entry.furnitureId(), furniture);
        clearBoxes(player);
        return new EditResult(true,
                "Undid [" + entry.actionDesc() + "] on " + entry.furnitureId() + "!",
                entry.furnitureId(), updatedCount, restored.size());
    }

    /** Resolves aimed furniture either via Shulker box raytrace OR MyFurniture's display raytrace (even when 0 shulkers!). */
    public InspectData inspectAimed(Player player, String explicitId) {
        if (!isAvailable() || player == null) return null;
        String furnitureId = explicitId;
        String aimedZoneId = null;

        if (furnitureId == null || furnitureId.isBlank()) {
            AimedShulker aimed = findAimed(player);
            if (aimed != null) {
                furnitureId = aimed.placed().getFurnitureID();
                aimedZoneId = aimed.box().getId();
            } else {
                var targetOpt = FurniturePlacedManager.getInstance().getFurniturePlacedDisplayTargetByPlayer(player);
                if (targetOpt.isPresent()) {
                    furnitureId = targetOpt.get().getFurniturePlaced().getFurnitureID();
                } else {
                    Location eye = player.getEyeLocation();
                    Vector dirVec = eye.getDirection().normalize();
                    Vector3f rayOrigin = new Vector3f((float) eye.getX(), (float) eye.getY(), (float) eye.getZ());
                    Vector3f rayDir = new Vector3f((float) dirVec.getX(), (float) dirVec.getY(), (float) dirVec.getZ());
                    List<FurniturePlaced> near = FurniturePlacedManager.getInstance().getFurniturePlacedNear(player.getLocation(), 10.0);
                    FurniturePlaced closest = findClosestFurnitureToRay(near, rayOrigin, rayDir, 9.0);
                    if (closest != null) {
                        furnitureId = closest.getFurnitureID();
                    }
                }
            }
        }
        if (furnitureId == null || furnitureId.isBlank()) return null;

        Furniture furniture = FurnitureManager.getInstance().getFurniture(furnitureId).orElse(null);
        String cfgPath = "unknown";
        Map<String, ZoneSnapshot> zones = new LinkedHashMap<>();
        if (furniture != null) {
            File f = resolveConfigFile(furniture);
            if (f != null) cfgPath = f.getPath().replace("\\", "/");
            if (furniture.getDisplayFeatures() != null
                    && furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature() != null) {
                Map<String, BoundingBoxZoneFeature> raw =
                        furniture.getDisplayFeatures().getBoundingBoxZoneGroupFeature().getBoundingBoxZones();
                if (raw != null) {
                    for (Map.Entry<String, BoundingBoxZoneFeature> e : raw.entrySet()) {
                        zones.put(e.getKey(), new ZoneSnapshot(
                                e.getKey(),
                                readTriple(e.getValue().getFrom().getValue(), 0.0),
                                readTriple(e.getValue().getTo().getValue(), 16.0)
                        ));
                    }
                }
            }
        }
        return new InspectData(
                furnitureId,
                aimedZoneId,
                cfgPath,
                countPlacedInstances(furnitureId),
                getUndoCount(player.getUniqueId()),
                zones
        );
    }

    private void pushUndoSnapshot(UUID playerId, String furnitureId, String desc,
                                  Map<String, BoundingBoxZoneFeature> currentZones) {
        Map<String, ZoneSnapshot> snapMap = new LinkedHashMap<>();
        for (Map.Entry<String, BoundingBoxZoneFeature> e : currentZones.entrySet()) {
            double[] fr = readTriple(e.getValue().getFrom().getValue(), 0.0);
            double[] to = readTriple(e.getValue().getTo().getValue(), 16.0);
            snapMap.put(e.getKey(), new ZoneSnapshot(e.getKey(), fr, to));
        }
        ArrayDeque<UndoEntry> stack = undoStacks.computeIfAbsent(playerId, k -> new ArrayDeque<>());
        while (stack.size() >= 30) {
            stack.removeLast();
        }
        stack.push(new UndoEntry(furnitureId, desc, snapMap));
    }

    private void saveZonesToYaml(Furniture furniture, Map<String, BoundingBoxZoneFeature> zones) {
        File cfgFile = resolveConfigFile(furniture);
        if (cfgFile == null || !cfgFile.exists()) {
            plugin.getLogger().warning("[ShulkerWand] Could not locate YAML file for MyFurniture '" + furniture.getId() + "'!");
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(cfgFile);
        yaml.set("displayFeatures.boundingBoxZones", null);
        if (zones.isEmpty()) {
            yaml.createSection("displayFeatures.boundingBoxZones");
        } else {
            for (Map.Entry<String, BoundingBoxZoneFeature> e : zones.entrySet()) {
                double[] fr = readTriple(e.getValue().getFrom().getValue(), 0.0);
                double[] to = readTriple(e.getValue().getTo().getValue(), 16.0);
                String base = "displayFeatures.boundingBoxZones." + e.getKey();
                yaml.set(base + ".from", List.of(fr[0], fr[1], fr[2]));
                yaml.set(base + ".to", List.of(to[0], to[1], to[2]));
            }
        }
        try {
            yaml.save(cfgFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("[ShulkerWand] Failed saving MyFurniture config " + cfgFile.getName() + ": " + ex.getMessage());
        }
    }

    private File resolveConfigFile(Furniture furniture) {
        File f = furniture.getFile();
        if (f != null && f.exists()) return f;
        File mfDir = new File(plugin.getDataFolder().getParentFile(), "MyFurniture/furniture");
        return findYamlRecursive(mfDir, furniture.getId() + ".yml");
    }

    private static File findYamlRecursive(File dir, String targetName) {
        if (dir == null || !dir.isDirectory()) return null;
        File[] children = dir.listFiles();
        if (children == null) return null;
        for (File ch : children) {
            if (ch.isDirectory()) {
                File found = findYamlRecursive(ch, targetName);
                if (found != null) return found;
            } else if (ch.getName().equalsIgnoreCase(targetName)) {
                return ch;
            }
        }
        return null;
    }

    private int refreshAllPlacedInstances(String furnitureId, Furniture updatedConfig) {
        FurniturePlacedManager placedMgr = FurniturePlacedManager.getInstance();
        if (placedMgr == null) return 0;
        int updatedCount = 0;
        for (FurniturePlaced placed : new ArrayList<>(placedMgr.getObjects())) {
            if (placed == null || !furnitureId.equalsIgnoreCase(placed.getFurnitureID())) continue;
            placed.removeBoundingBoxesForEveryone();
            placed.replaceFurnitureConfig(updatedConfig);
            Location fLoc = placed.getLocation();
            if (fLoc != null && fLoc.getWorld() != null) {
                for (Player online : fLoc.getWorld().getPlayers()) {
                    placed.update(online, online.getLocation().distance(fLoc), null);
                }
            }
            updatedCount++;
        }
        return updatedCount;
    }

    private int countPlacedInstances(String furnitureId) {
        FurniturePlacedManager placedMgr = FurniturePlacedManager.getInstance();
        if (placedMgr == null) return 0;
        int c = 0;
        for (FurniturePlaced placed : placedMgr.getObjects()) {
            if (placed != null && furnitureId.equalsIgnoreCase(placed.getFurnitureID())) c++;
        }
        return c;
    }

    private static boolean isWithinDist(List<Vector3f> pts, Vector3f candidate, float minDist) {
        float minSq = minDist * minDist;
        for (Vector3f existing : pts) {
            if (existing.distanceSquared(candidate) < minSq) return true;
        }
        return false;
    }

    private static int pickClosestTrimFace(NotCartesianParralelBoundingBox box, Vector3f hit, double[] from, double[] to) {
        Vector3f[] faces = {
                avg(box.getP0(), box.getP3(), box.getP4(), box.getP7()),
                avg(box.getP1(), box.getP2(), box.getP5(), box.getP6()),
                avg(box.getP0(), box.getP1(), box.getP2(), box.getP3()),
                avg(box.getP4(), box.getP5(), box.getP6(), box.getP7()),
                avg(box.getP0(), box.getP1(), box.getP4(), box.getP5()),
                avg(box.getP2(), box.getP3(), box.getP6(), box.getP7())
        };
        int bestFace = -1;
        float bestDistSq = Float.MAX_VALUE;
        for (int f = 0; f < 6; f++) {
            int axis = f / 2;
            if ((to[axis] - from[axis]) <= 16.01) continue;
            float d = faces[f].distanceSquared(hit);
            if (d < bestDistSq) {
                bestDistSq = d;
                bestFace = f;
            }
        }
        return bestFace;
    }

    private static Vector3f avg(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        return new Vector3f(
                (a.x + b.x + c.x + d.x) * 0.25f,
                (a.y + b.y + c.y + d.y) * 0.25f,
                (a.z + b.z + c.z + d.z) * 0.25f
        );
    }

    private static double[] readTriple(Object[] arr, double fallback) {
        double x = parseArrayDouble(arr, 0, fallback);
        double y = parseArrayDouble(arr, 1, fallback);
        double z = parseArrayDouble(arr, 2, fallback);
        return new double[]{round3(x), round3(y), round3(z)};
    }

    private static double parseArrayDouble(Object[] arr, int idx, double fallback) {
        if (arr == null || idx >= arr.length || arr[idx] == null) return fallback;
        Object val = arr[idx];
        if (val instanceof Number num) return num.doubleValue();
        try {
            return Double.parseDouble(val.toString().trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
