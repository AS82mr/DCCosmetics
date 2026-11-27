package dc.dcessentials.modules.guilds.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persistent territorial stronghold for a Guild inside the Frontier zone.
 * Anchors aClash-of-Clans-style Guild Core plus cable-connected Extractors and Turrets.
 */
public class GuildBastion {

    private final String id;
    private final String guildId;
    private String guildName;
    private final long claimId;
    private final String worldName;
    private final int minX;
    private final int maxX;
    private final int minZ;
    private final int maxZ;

    private int coreX;
    private int coreY;
    private int coreZ;
    private int coreLevel;
    private double coreHp;
    private double maxCoreHp;

    private long rebuildUntil;
    private long conquerCooldownUntil;
    private long dominionUntil;
    private final boolean testBastion;
    private final long createdAt;

    private final Map<String, BastionNode> nodesByPos = new ConcurrentHashMap<>();
    private final Map<String, Integer> blockDamage = new ConcurrentHashMap<>();
    private volatile long lastAttackerPulse = 0L;
    private final Map<UUID, Double> raidDamageByPlayer = new ConcurrentHashMap<>();

    public GuildBastion(
            String id,
            String guildId,
            String guildName,
            long claimId,
            String worldName,
            int minX,
            int maxX,
            int minZ,
            int maxZ,
            int coreX,
            int coreY,
            int coreZ,
            int coreLevel,
            double coreHp,
            long rebuildUntil,
            long conquerCooldownUntil,
            long dominionUntil,
            boolean testBastion,
            long createdAt
    ) {
        this.id = id;
        this.guildId = guildId;
        this.guildName = guildName;
        this.claimId = claimId;
        this.worldName = worldName;
        this.minX = Math.min(minX, maxX);
        this.maxX = Math.max(minX, maxX);
        this.minZ = Math.min(minZ, maxZ);
        this.maxZ = Math.max(minZ, maxZ);
        this.coreX = coreX;
        this.coreY = coreY;
        this.coreZ = coreZ;
        this.coreLevel = Math.max(1, Math.min(5, coreLevel));
        this.maxCoreHp = CoreLevelSpec.of(this.coreLevel).getMaxHp();
        this.coreHp = coreHp > 0 ? Math.min(coreHp, this.maxCoreHp) : this.maxCoreHp;
        this.rebuildUntil = rebuildUntil;
        this.conquerCooldownUntil = conquerCooldownUntil;
        this.dominionUntil = dominionUntil;
        this.testBastion = testBastion;
        this.createdAt = createdAt > 0 ? createdAt : System.currentTimeMillis();
    }

    public String getId() { return id; }
    public String getGuildId() { return guildId; }
    public String getGuildName() { return guildName; }
    public void setGuildName(String guildName) { this.guildName = guildName; }
    public long getClaimId() { return claimId; }
    public String getWorldName() { return worldName; }
    public int getMinX() { return minX; }
    public int getMaxX() { return maxX; }
    public int getMinZ() { return minZ; }
    public int getMaxZ() { return maxZ; }

    public int getCoreX() { return coreX; }
    public int getCoreY() { return coreY; }
    public int getCoreZ() { return coreZ; }
    public void setCoreCoords(int x, int y, int z) { this.coreX = x; this.coreY = y; this.coreZ = z; }

    public int getCoreLevel() { return coreLevel; }
    public CoreLevelSpec getCoreSpec() { return CoreLevelSpec.of(coreLevel); }

    public void setCoreLevel(int level) {
        this.coreLevel = Math.max(1, Math.min(5, level));
        this.maxCoreHp = getCoreSpec().getMaxHp();
        this.coreHp = this.maxCoreHp;
    }

    public double getCoreHp() { return coreHp; }
    public void setCoreHp(double coreHp) { this.coreHp = Math.max(0.0, Math.min(maxCoreHp, coreHp)); }
    public double getMaxCoreHp() { return maxCoreHp; }

    public long getRebuildUntil() { return rebuildUntil; }
    public void setRebuildUntil(long rebuildUntil) { this.rebuildUntil = rebuildUntil; }
    public long getConquerCooldownUntil() { return conquerCooldownUntil; }
    public void setConquerCooldownUntil(long conquerCooldownUntil) { this.conquerCooldownUntil = conquerCooldownUntil; }
    public long getDominionUntil() { return dominionUntil; }
    public void setDominionUntil(long dominionUntil) { this.dominionUntil = dominionUntil; }
    public boolean isTestBastion() { return testBastion; }
    public long getCreatedAt() { return createdAt; }

    public boolean isRebuilding() {
        return System.currentTimeMillis() < rebuildUntil;
    }

    public boolean hasDominionBuff() {
        return System.currentTimeMillis() < dominionUntil;
    }

    public boolean contains(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equalsIgnoreCase(worldName)) return false;
        int x = loc.getBlockX();
        int z = loc.getBlockZ();
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    public boolean isCoreBlock(int x, int y, int z) {
        return x == coreX && y == coreY && z == coreZ;
    }

    public Location getCoreLocation() {
        World w = Bukkit.getWorld(worldName);
        return w != null ? new Location(w, coreX + 0.5, coreY, coreZ + 0.5) : null;
    }

    public Location getCoreCenterLocation() {
        World w = Bukkit.getWorld(worldName);
        return w != null ? new Location(w, coreX + 0.5, coreY + 0.8, coreZ + 0.5) : null;
    }

    public String getCorePosKey() {
        return BastionNode.posKey(coreX, coreY, coreZ);
    }

    public Collection<BastionNode> getNodes() {
        return nodesByPos.values();
    }

    public BastionNode getNodeAt(int x, int y, int z) {
        return nodesByPos.get(BastionNode.posKey(x, y, z));
    }

    public void putNode(BastionNode node) {
        if (node != null) {
            nodesByPos.put(node.getPosKey(), node);
        }
    }

    public BastionNode removeNodeAt(int x, int y, int z) {
        return nodesByPos.remove(BastionNode.posKey(x, y, z));
    }

    public int countNodes(BastionHardwareType.Role role) {
        int c = 0;
        for (BastionNode n : nodesByPos.values()) {
            if (n.getType().getRole() == role) c++;
        }
        return c;
    }

    public int countPoweredNodes(BastionHardwareType.Role role) {
        int c = 0;
        for (BastionNode n : nodesByPos.values()) {
            if (n.getType().getRole() == role && n.isPowered()) c++;
        }
        return c;
    }

    public Map<String, Integer> getBlockDamageMap() {
        return blockDamage;
    }

    public Map<UUID, Double> getRaidDamageByPlayer() {
        return raidDamageByPlayer;
    }

    public void recordRaidDamage(UUID playerUuid, double amount) {
        if (playerUuid == null || amount <= 0) return;
        raidDamageByPlayer.merge(playerUuid, amount, Double::sum);
        lastAttackerPulse = System.currentTimeMillis();
    }

    public long getLastAttackerPulse() { return lastAttackerPulse; }
}
