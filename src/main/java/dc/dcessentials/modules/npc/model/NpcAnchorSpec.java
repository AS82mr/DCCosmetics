package dc.dcessentials.modules.npc.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

/**
 * Immutable/mutable placement specification for a single PhoenixNPC projection anchor.
 * Supports multi-dimension Sanctuary mirrors and per-player conditional stage visibility
 * without duplicating server-side entities.
 */
public class NpcAnchorSpec {

    private final String anchorId;
    private final String characterId;
    private final String anchorKey;
    private String districtId;
    private String worldName;
    private double x;
    private double y;
    private double z;
    private float yaw;
    private float pitch;
    private boolean replicateSpawnDimensions;
    private NpcEngineMode engineMode = NpcEngineMode.PLAYER;
    private String modelId;
    private String idleAnimation = "idle";
    private String interactAnimation;
    private String pose = "STANDING";
    private double scale = 1.0;
    private boolean lookAtPlayer = true;
    private String visibilityRule = "";
    private String situationGuide = "";

    public NpcAnchorSpec(
            String anchorId,
            String characterId,
            String anchorKey,
            String districtId,
            String worldName,
            double x,
            double y,
            double z,
            float yaw,
            float pitch
    ) {
        this.anchorId = anchorId;
        this.characterId = characterId;
        this.anchorKey = anchorKey;
        this.districtId = districtId;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public String getAnchorId() { return anchorId; }
    public String getCharacterId() { return characterId; }
    public String getAnchorKey() { return anchorKey; }
    public String getDistrictId() { return districtId; }
    public void setDistrictId(String districtId) { this.districtId = districtId; }
    public String getWorldName() { return worldName; }
    public void setWorldName(String worldName) { this.worldName = worldName; }
    public double getX() { return x; }
    public void setX(double x) { this.x = x; }
    public double getY() { return y; }
    public void setY(double y) { this.y = y; }
    public double getZ() { return z; }
    public void setZ(double z) { this.z = z; }
    public float getYaw() { return yaw; }
    public void setYaw(float yaw) { this.yaw = yaw; }
    public float getPitch() { return pitch; }
    public void setPitch(float pitch) { this.pitch = pitch; }
    public boolean isReplicateSpawnDimensions() { return replicateSpawnDimensions; }
    public void setReplicateSpawnDimensions(boolean replicateSpawnDimensions) { this.replicateSpawnDimensions = replicateSpawnDimensions; }
    public NpcEngineMode getEngineMode() { return engineMode != null ? engineMode : NpcEngineMode.PLAYER; }
    public void setEngineMode(NpcEngineMode engineMode) { this.engineMode = engineMode != null ? engineMode : NpcEngineMode.PLAYER; }
    public String getModelId() { return modelId; }
    public void setModelId(String modelId) { this.modelId = modelId; }
    public String getIdleAnimation() { return idleAnimation; }
    public void setIdleAnimation(String idleAnimation) { this.idleAnimation = idleAnimation; }
    public String getInteractAnimation() { return interactAnimation; }
    public void setInteractAnimation(String interactAnimation) { this.interactAnimation = interactAnimation; }
    public String getPose() { return pose != null ? pose : "STANDING"; }
    public void setPose(String pose) { this.pose = pose; }
    public double getScale() { return scale > 0.0 ? scale : 1.0; }
    public void setScale(double scale) { this.scale = Math.max(0.1, Math.min(10.0, scale)); }
    public boolean isLookAtPlayer() { return lookAtPlayer; }
    public void setLookAtPlayer(boolean lookAtPlayer) { this.lookAtPlayer = lookAtPlayer; }
    public String getVisibilityRule() { return visibilityRule != null ? visibilityRule : ""; }
    public void setVisibilityRule(String visibilityRule) { this.visibilityRule = visibilityRule != null ? visibilityRule : ""; }
    public String getSituationGuide() { return situationGuide != null ? situationGuide : ""; }
    public void setSituationGuide(String situationGuide) { this.situationGuide = situationGuide != null ? situationGuide : ""; }

    public Location toLocation() {
        if (worldName == null || worldName.isBlank()) return null;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return null;
        return new Location(w, x, y, z, yaw, pitch);
    }

    public Location toLocationInWorld(String targetWorldName) {
        if (targetWorldName == null || targetWorldName.isBlank()) return toLocation();
        World w = Bukkit.getWorld(targetWorldName);
        if (w == null) return null;
        return new Location(w, x, y, z, yaw, pitch);
    }
}
