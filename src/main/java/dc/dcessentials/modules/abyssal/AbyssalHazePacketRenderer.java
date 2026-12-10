package dc.dcessentials.modules.abyssal;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.wrappers.WrappedDataValue;
import com.comphenix.protocol.wrappers.WrappedDataWatcher;
import com.comphenix.protocol.wrappers.WrappedWatchableObject;
import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.nms.ProtocolLibAdapter;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Packet-based faux volumetric 3D mist and drifting smoke haze renderer using ProtocolLib {@link ItemDisplay}
 * packets for Paper 1.21.11 / 26.x. Works seamlessly under both Iris Shaders and Fullbright while remaining
 * immune to vanilla Particle / Fog toggles and causing zero eye strain.
 */
public final class AbyssalHazePacketRenderer {

    private static final NamespacedKey MIST_MODEL = NamespacedKey.fromString("dragoncote:vfx/abyssal_mist_plane");
    private static final NamespacedKey[] SMOKE_MODELS = {
            NamespacedKey.fromString("dragoncote:vfx/abyssal_smoke_puff_1"),
            NamespacedKey.fromString("dragoncote:vfx/abyssal_smoke_puff_2"),
            NamespacedKey.fromString("dragoncote:vfx/abyssal_smoke_puff_3")
    };

    private static final class MistPlane {
        final int entityId;
        final UUID uuid;
        final double radius;
        final double angularVel;
        final double yOffset;
        final float scale;
        double angleRad;

        MistPlane(int entityId, UUID uuid, double radius, double angularVel, double yOffset, float scale, double angleRad) {
            this.entityId = entityId;
            this.uuid = uuid;
            this.radius = radius;
            this.angularVel = angularVel;
            this.yOffset = yOffset;
            this.scale = scale;
            this.angleRad = angleRad;
        }
    }

    private static final class SmokePuff {
        final int entityId;
        final UUID uuid;
        final int variantIdx;
        final float scale;
        double relX, relY, relZ;
        double velX, velY, velZ;
        int ageTicks;
        final int maxAgeTicks;

        SmokePuff(int entityId, UUID uuid, int variantIdx, float scale,
                  double relX, double relY, double relZ, double velX, double velY, double velZ, int maxAgeTicks) {
            this.entityId = entityId;
            this.uuid = uuid;
            this.variantIdx = variantIdx;
            this.scale = scale;
            this.relX = relX;
            this.relY = relY;
            this.relZ = relZ;
            this.velX = velX;
            this.velY = velY;
            this.velZ = velZ;
            this.ageTicks = 0;
            this.maxAgeTicks = maxAgeTicks;
        }
    }

    private static final class PlayerHazeRig {
        final UUID playerId;
        final List<MistPlane> mistPlanes = new ArrayList<>(15);
        final List<SmokePuff> smokePuffs = new ArrayList<>(8);
        String worldName;
        int stepCount = 0;

        PlayerHazeRig(UUID playerId, String worldName) {
            this.playerId = playerId;
            this.worldName = worldName;
        }
    }

    private final DCCosmetics plugin;
    private final Map<UUID, PlayerHazeRig> rigs = new ConcurrentHashMap<>();
    private final ItemStack mistStack;
    private final ItemStack[] smokeStacks = new ItemStack[3];

    public AbyssalHazePacketRenderer(DCCosmetics plugin) {
        this.plugin = plugin;
        this.mistStack = buildModelItem(MIST_MODEL);
        for (int i = 0; i < 3; i++) {
            this.smokeStacks[i] = buildModelItem(SMOKE_MODELS[i]);
        }
    }

    private static ItemStack buildModelItem(NamespacedKey modelKey) {
        ItemStack st = new ItemStack(Material.PAPER);
        ItemMeta meta = st.getItemMeta();
        if (meta != null && modelKey != null) {
            meta.setItemModel(modelKey);
            st.setItemMeta(meta);
        }
        return st;
    }

    public void syncPlayer(Player player, boolean insideAbyssal, int tickStep) {
        if (player == null || !player.isOnline()) return;
        UUID uid = player.getUniqueId();
        if (!insideAbyssal) {
            cleanupPlayer(uid);
            return;
        }

        World w = player.getWorld();
        PlayerHazeRig rig = rigs.get(uid);
        if (rig != null && !w.getName().equalsIgnoreCase(rig.worldName)) {
            cleanupPlayer(uid);
            rig = null;
        }

        if (rig == null) {
            rig = spawnRigFor(player);
            if (rig != null) {
                rigs.put(uid, rig);
            }
            return;
        }

        rig.stepCount++;
        // Drift updates roughly every 16 ticks (~0.8s) to leverage client interpolation_duration/teleportDuration smoothly
        if ((rig.stepCount % 8) != 0) return;

        Location center = player.getLocation();
        for (MistPlane plane : rig.mistPlanes) {
            plane.angleRad += plane.angularVel;
            double x = center.getX() + Math.cos(plane.angleRad) * plane.radius;
            double z = center.getZ() + Math.sin(plane.angleRad) * plane.radius;
            double y = center.getY() + plane.yOffset + Math.sin(rig.stepCount * 0.04 + plane.angleRad) * 0.75;
            sendTeleport(player, plane.entityId, new Location(w, x, y, z));
        }

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (SmokePuff puff : rig.smokePuffs) {
            puff.ageTicks += 16;
            puff.relX += puff.velX * 16.0;
            puff.relY += puff.velY * 16.0;
            puff.relZ += puff.velZ * 16.0;

            double distSq = puff.relX * puff.relX + puff.relY * puff.relY + puff.relZ * puff.relZ;
            if (puff.ageTicks >= puff.maxAgeTicks || distSq > 16.0 * 16.0) {
                resetSmokeOffset(puff, rng);
                Location snapLoc = center.clone().add(puff.relX, puff.relY, puff.relZ);
                sendDestroy(player, List.of(puff.entityId));
                spawnDisplay(player, puff.entityId, puff.uuid, snapLoc, smokeStacks[puff.variantIdx],
                        Display.Billboard.CENTER, puff.scale, 24, 24);
            } else {
                sendTeleport(player, puff.entityId, center.clone().add(puff.relX, puff.relY, puff.relZ));
            }
        }
    }

    public void cleanupPlayer(UUID uid) {
        PlayerHazeRig rig = rigs.remove(uid);
        if (rig == null) return;
        Player p = Bukkit.getPlayer(uid);
        if (p == null || !p.isOnline()) return;

        List<Integer> ids = new ArrayList<>(rig.mistPlanes.size() + rig.smokePuffs.size());
        for (MistPlane m : rig.mistPlanes) ids.add(m.entityId);
        for (SmokePuff s : rig.smokePuffs) ids.add(s.entityId);
        sendDestroy(p, ids);
    }

    public void cleanupAll() {
        for (UUID uid : new ArrayList<>(rigs.keySet())) {
            cleanupPlayer(uid);
        }
        rigs.clear();
    }

    /**
     * Spawns an uncannily silent, translucent smoke burst when a peripheral silhouette dissolves on sight.
     */
    public void spawnDissolveMistBurst(Player viewer, Location loc) {
        if (viewer == null || !viewer.isOnline() || loc == null || loc.getWorld() == null) return;
        // Soft vanilla haze fallback particles (muted, zero eye strain)
        viewer.spawnParticle(Particle.WHITE_ASH, loc.clone().add(0, 1.0, 0), 14, 0.45, 0.65, 0.45, 0.005);
        viewer.spawnParticle(Particle.CLOUD, loc.clone().add(0, 1.0, 0), 5, 0.35, 0.55, 0.35, 0.005);

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        List<Integer> burstIds = new ArrayList<>(2);
        for (int i = 0; i < 2; i++) {
            int eid = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
            UUID euuid = UUID.randomUUID();
            Location pLoc = loc.clone().add(rng.nextDouble(-0.35, 0.35), 0.9 + i * 0.45, rng.nextDouble(-0.35, 0.35));
            if (spawnDisplay(viewer, eid, euuid, pLoc, smokeStacks[i % 3], Display.Billboard.CENTER, 2.2f, 10, 10)) {
                burstIds.add(eid);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (viewer.isOnline()) {
                        sendTeleport(viewer, eid, pLoc.clone().add(rng.nextDouble(-0.3, 0.3), 0.55, rng.nextDouble(-0.3, 0.3)));
                    }
                }, 2L);
            }
        }
        if (!burstIds.isEmpty()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (viewer.isOnline()) sendDestroy(viewer, burstIds);
            }, 9L);
        }
    }

    private PlayerHazeRig spawnRigFor(Player player) {
        World w = player.getWorld();
        Location base = player.getLocation();
        PlayerHazeRig rig = new PlayerHazeRig(player.getUniqueId(), w.getName());
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        // Concentric volumetric mist rings at 10m, 20m, and 34m scaled 12.0 - 20.0 (billboard=VERTICAL, interp=60)
        double[][] ringSpecs = {
                {10.0, 4, 12.2, +0.020, 0.25},
                {20.0, 5, 16.0, -0.013, 0.65},
                {34.0, 6, 20.0, +0.008, 1.15}
        };
        for (int rIdx = 0; rIdx < ringSpecs.length; rIdx++) {
            double rad = ringSpecs[rIdx][0];
            int count = (int) ringSpecs[rIdx][1];
            float sc = (float) ringSpecs[rIdx][2];
            double angVel = ringSpecs[rIdx][3];
            double yBase = ringSpecs[rIdx][4];
            double phase = (rIdx * Math.PI) / count;

            for (int i = 0; i < count; i++) {
                double ang = phase + (i * (Math.PI * 2.0) / count);
                double yOff = yBase + ((i % 2 == 0) ? 0.5 : 2.1);
                int eid = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
                UUID euuid = UUID.randomUUID();
                Location loc = new Location(w, base.getX() + Math.cos(ang) * rad, base.getY() + yOff, base.getZ() + Math.sin(ang) * rad);
                if (spawnDisplay(player, eid, euuid, loc, mistStack, Display.Billboard.VERTICAL, sc, 60, 40)) {
                    rig.mistPlanes.add(new MistPlane(eid, euuid, rad, angVel, yOff, sc, ang));
                }
            }
        }

        // 8 slow drifting close smoke puffs within 14m radius
        for (int i = 0; i < 8; i++) {
            int eid = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
            UUID euuid = UUID.randomUUID();
            SmokePuff puff = new SmokePuff(eid, euuid, i % 3, (float) rng.nextDouble(2.0, 3.2),
                    0, 0, 0, 0, 0, 0, rng.nextInt(180, 320));
            resetSmokeOffset(puff, rng);
            Location pLoc = base.clone().add(puff.relX, puff.relY, puff.relZ);
            if (spawnDisplay(player, eid, euuid, pLoc, smokeStacks[puff.variantIdx], Display.Billboard.CENTER, puff.scale, 24, 24)) {
                rig.smokePuffs.add(puff);
            }
        }
        return rig;
    }

    private static void resetSmokeOffset(SmokePuff puff, ThreadLocalRandom rng) {
        double angle = rng.nextDouble(Math.PI * 2.0);
        double dist = rng.nextDouble(3.5, 13.5);
        puff.relX = Math.cos(angle) * dist;
        puff.relZ = Math.sin(angle) * dist;
        puff.relY = rng.nextDouble(-0.5, 4.8);
        double dirAngle = rng.nextDouble(Math.PI * 2.0);
        double spd = rng.nextDouble(0.012, 0.024);
        puff.velX = Math.cos(dirAngle) * spd;
        puff.velZ = Math.sin(dirAngle) * spd;
        puff.velY = rng.nextDouble(-0.004, 0.006);
        puff.ageTicks = 0;
    }

    private boolean spawnDisplay(Player viewer, int entityId, UUID uuid, Location loc, ItemStack stack,
                                 Display.Billboard billboard, float scale, int interpTicks, int teleportTicks) {
        try {
            World w = loc.getWorld();
            if (w == null) return false;

            PacketContainer spawn = ProtocolLibrary.getProtocolManager().createPacket(PacketType.Play.Server.SPAWN_ENTITY);
            spawn.getIntegers().write(0, entityId);
            spawn.getUUIDs().write(0, uuid);
            spawn.getEntityTypeModifier().write(0, EntityType.ITEM_DISPLAY);
            spawn.getDoubles().write(0, loc.getX()).write(1, loc.getY()).write(2, loc.getZ());
            if (spawn.getVectors().size() > 0) {
                spawn.getVectors().write(0, new Vector(0, 0, 0));
            }

            ItemDisplay dummy = w.createEntity(loc, ItemDisplay.class);
            try {
                dummy.setItemStack(stack);
                dummy.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                dummy.setBillboard(billboard);
                dummy.setBrightness(new Display.Brightness(15, 15));
                dummy.setViewRange(96.0f);
                dummy.setInterpolationDuration(interpTicks);
                dummy.setTeleportDuration(teleportTicks);
                dummy.setTransformation(new Transformation(
                        new Vector3f(0f, 0f, 0f),
                        new Quaternionf(),
                        new Vector3f(scale, scale, scale),
                        new Quaternionf()
                ));

                PacketContainer meta = ProtocolLibrary.getProtocolManager().createPacket(PacketType.Play.Server.ENTITY_METADATA);
                meta.getIntegers().write(0, entityId);
                WrappedDataWatcher watcher = WrappedDataWatcher.getEntityWatcher(dummy);
                List<WrappedDataValue> values = new ArrayList<>();
                for (WrappedWatchableObject entry : watcher.getWatchableObjects()) {
                    if (entry == null) continue;
                    WrappedDataWatcher.WrappedDataWatcherObject obj = entry.getWatcherObject();
                    values.add(new WrappedDataValue(obj.getIndex(), obj.getSerializer(), entry.getRawValue()));
                }
                meta.getDataValueCollectionModifier().write(0, values);

                ProtocolLibrary.getProtocolManager().sendServerPacket(viewer, spawn);
                ProtocolLibrary.getProtocolManager().sendServerPacket(viewer, meta);
            } finally {
                try { dummy.remove(); } catch (Throwable ignored) {}
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void sendTeleport(Player viewer, int entityId, Location loc) {
        try {
            PacketContainer tp = ProtocolLibrary.getProtocolManager().createPacket(PacketType.Play.Server.ENTITY_TELEPORT);
            tp.getIntegers().write(0, entityId);
            if (tp.getDoubles().size() >= 3) {
                tp.getDoubles().write(0, loc.getX()).write(1, loc.getY()).write(2, loc.getZ());
                if (tp.getBytes().size() >= 2) {
                    tp.getBytes().write(0, (byte) 0).write(1, (byte) 0);
                }
            } else {
                try {
                    Class<?> wrapClass = Class.forName("com.comphenix.protocol.wrappers.WrappedPositionMoveRotation");
                    var createMethod = wrapClass.getMethod("create", Vector.class, Vector.class, float.class, float.class);
                    Object wrapped = createMethod.invoke(null, new Vector(loc.getX(), loc.getY(), loc.getZ()), new Vector(0, 0, 0), 0f, 0f);
                    Object handle = wrapClass.getMethod("getHandle").invoke(wrapped);
                    if (handle != null && tp.getModifier().size() > 1) {
                        tp.getModifier().write(1, handle);
                    }
                } catch (Throwable ignored) {}
            }
            if (tp.getBooleans().size() >= 1) {
                tp.getBooleans().write(0, false);
            }
            ProtocolLibrary.getProtocolManager().sendServerPacket(viewer, tp);
        } catch (Throwable ignored) {}
    }

    private void sendDestroy(Player viewer, List<Integer> entityIds) {
        if (entityIds == null || entityIds.isEmpty()) return;
        try {
            PacketContainer destroy = ProtocolLibrary.getProtocolManager().createPacket(PacketType.Play.Server.ENTITY_DESTROY);
            destroy.getIntLists().write(0, entityIds);
            ProtocolLibrary.getProtocolManager().sendServerPacket(viewer, destroy);
        } catch (Throwable ignored) {}
    }
}
