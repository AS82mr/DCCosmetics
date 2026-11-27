package dc.dcessentials.modules.guilds.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.UUID;

/**
 * Runtime entity representing a temporary raider-deployed Siege tool inside an active Siege:
 * Offensive Siege Turret, Reusable Aegis Shield, or EMP Beacon.
 */
public class RaidDeployable {

    private final UUID id;
    private final String bastionId;
    private final UUID ownerUuid;
    private final String ownerName;
    private final BastionHardwareType type;
    private final String worldName;
    private final int x;
    private final int y;
    private final int z;
    private final long expiresAt;

    private double hp;
    private final double maxHp;
    private long lastPulseAt;

    public RaidDeployable(
            UUID id,
            String bastionId,
            UUID ownerUuid,
            String ownerName,
            BastionHardwareType type,
            String worldName,
            int x,
            int y,
            int z,
            double hp,
            double maxHp,
            long expiresAt
    ) {
        this.id = id != null ? id : UUID.randomUUID();
        this.bastionId = bastionId;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName != null ? ownerName : "Raider";
        this.type = type;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.maxHp = Math.max(1.0, maxHp);
        this.hp = Math.max(0.0, Math.min(this.maxHp, hp));
        this.expiresAt = expiresAt;
    }

    public UUID getId() { return id; }
    public String getBastionId() { return bastionId; }
    public UUID getOwnerUuid() { return ownerUuid; }
    public String getOwnerName() { return ownerName; }
    public BastionHardwareType getType() { return type; }
    public String getWorldName() { return worldName; }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getZ() { return z; }
    public long getExpiresAt() { return expiresAt; }

    public double getHp() { return hp; }
    public void setHp(double hp) { this.hp = Math.max(0.0, Math.min(maxHp, hp)); }
    public double getMaxHp() { return maxHp; }

    public long getLastPulseAt() { return lastPulseAt; }
    public void setLastPulseAt(long lastPulseAt) { this.lastPulseAt = lastPulseAt; }

    public boolean isExpired(long now) {
        return expiresAt > 0L && now >= expiresAt;
    }

    public boolean isAtBlock(String wName, int bx, int by, int bz) {
        return worldName.equalsIgnoreCase(wName) && x == bx && y == by && z == bz;
    }

    public Location toLocation() {
        World w = Bukkit.getWorld(worldName);
        return w != null ? new Location(w, x + 0.5, y, z + 0.5) : null;
    }

    public Location toCenterLocation() {
        World w = Bukkit.getWorld(worldName);
        return w != null ? new Location(w, x + 0.5, y + 0.6, z + 0.5) : null;
    }
}
