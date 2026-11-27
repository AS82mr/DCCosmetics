package dc.dcessentials.modules.guilds.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.UUID;

/**
 * Represents a placed physical Bastion network component (cable, mini extractor, turret, or gate).
 */
public class BastionNode {

    private final UUID nodeId;
    private final String bastionId;
    private final BastionHardwareType type;
    private final String worldName;
    private final int x;
    private final int y;
    private final int z;

    private double hp;
    private double maxHp;
    private boolean powered;
    private volatile boolean needsRepeater;
    private double storedCoins;
    private int storedMicro;
    private int storedEmbers;
    private long lastPulseAt;
    private float yaw;

    public BastionNode(
            UUID nodeId,
            String bastionId,
            BastionHardwareType type,
            String worldName,
            int x,
            int y,
            int z,
            double hp,
            double maxHp,
            boolean powered,
            double storedCoins,
            int storedMicro,
            int storedEmbers
    ) {
        this(nodeId, bastionId, type, worldName, x, y, z, hp, maxHp, powered, storedCoins, storedMicro, storedEmbers, 0.0f);
    }

    public BastionNode(
            UUID nodeId,
            String bastionId,
            BastionHardwareType type,
            String worldName,
            int x,
            int y,
            int z,
            double hp,
            double maxHp,
            boolean powered,
            double storedCoins,
            int storedMicro,
            int storedEmbers,
            float yaw
    ) {
        this.nodeId = nodeId != null ? nodeId : UUID.randomUUID();
        this.bastionId = bastionId;
        this.type = type;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.maxHp = maxHp > 0 ? maxHp : type.getNodeHp();
        this.hp = hp > 0 ? Math.min(hp, this.maxHp) : this.maxHp;
        this.powered = powered;
        this.storedCoins = Math.max(0.0, storedCoins);
        this.storedMicro = Math.max(0, storedMicro);
        this.storedEmbers = Math.max(0, storedEmbers);
        this.yaw = yaw;
    }

    public UUID getNodeId() { return nodeId; }
    public String getBastionId() { return bastionId; }
    public BastionHardwareType getType() { return type; }
    public String getWorldName() { return worldName; }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getZ() { return z; }

    public double getHp() { return hp; }
    public void setHp(double hp) { this.hp = Math.max(0.0, Math.min(maxHp, hp)); }
    public double getMaxHp() { return maxHp; }
    public void setMaxHp(double maxHp) { this.maxHp = Math.max(10.0, maxHp); }

    public boolean isPowered() { return powered; }
    public void setPowered(boolean powered) { this.powered = powered; }

    public boolean isNeedsRepeater() { return needsRepeater; }
    public void setNeedsRepeater(boolean needsRepeater) { this.needsRepeater = needsRepeater; }

    public double getStoredCoins() { return storedCoins; }
    public void setStoredCoins(double storedCoins) { this.storedCoins = Math.max(0.0, storedCoins); }
    public int getStoredMicro() { return storedMicro; }
    public void setStoredMicro(int storedMicro) { this.storedMicro = Math.max(0, storedMicro); }
    public int getStoredEmbers() { return storedEmbers; }
    public void setStoredEmbers(int storedEmbers) { this.storedEmbers = Math.max(0, storedEmbers); }

    public long getLastPulseAt() { return lastPulseAt; }
    public void setLastPulseAt(long lastPulseAt) { this.lastPulseAt = lastPulseAt; }

    public float getYaw() { return yaw; }
    public void setYaw(float yaw) { this.yaw = yaw; }

    public String getPosKey() {
        return posKey(x, y, z);
    }

    public static String posKey(int x, int y, int z) {
        return x + ":" + y + ":" + z;
    }

    public Location toLocation() {
        World w = Bukkit.getWorld(worldName);
        return w != null ? new Location(w, x + 0.5, y, z + 0.5) : null;
    }

    public Location toCenterLocation() {
        World w = Bukkit.getWorld(worldName);
        return w != null ? new Location(w, x + 0.5, y + 0.5, z + 0.5) : null;
    }
}
