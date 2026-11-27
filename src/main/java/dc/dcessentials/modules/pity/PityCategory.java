package dc.dcessentials.modules.pity;

import org.bukkit.Material;

public class PityCategory {
    private final String id;
    private String name;
    private Material icon;
    private int maxThreshold;
    private String dropName;
    private String command;
    private int energyBonus;
    private String hexColor;
    private String description;
    private String rewardType;
    private String rewardId;
    private int rewardAmount;
    private boolean softPityEnabled;
    private String headTexture;

    public PityCategory(String id, String name, Material icon, int maxThreshold, String dropName, String command, int energyBonus) {
        this(id, name, icon, maxThreshold, dropName, command, energyBonus, "#38BDF8",
                "Guaranteed progression utility drops.", "COMMAND", "", 1, true, "");
    }

    public PityCategory(String id, String name, Material icon, int maxThreshold, String dropName, String command,
                        int energyBonus, String hexColor, String description,
                        String rewardType, String rewardId, int rewardAmount, boolean softPityEnabled) {
        this(id, name, icon, maxThreshold, dropName, command, energyBonus, hexColor, description,
                rewardType, rewardId, rewardAmount, softPityEnabled, "");
    }

    public PityCategory(String id, String name, Material icon, int maxThreshold, String dropName, String command,
                        int energyBonus, String hexColor, String description,
                        String rewardType, String rewardId, int rewardAmount, boolean softPityEnabled,
                        String headTexture) {
        this.id = id.toLowerCase();
        this.name = name;
        this.icon = icon != null ? icon : Material.NETHER_STAR;
        this.maxThreshold = Math.max(1, maxThreshold);
        this.dropName = dropName != null ? dropName : name;
        this.command = command != null ? command : "";
        this.energyBonus = Math.max(0, energyBonus);
        this.hexColor = hexColor != null ? hexColor : "#38BDF8";
        this.description = description != null ? description : "";
        this.rewardType = (rewardType != null && !rewardType.isBlank()) ? rewardType.toUpperCase() : "COMMAND";
        this.rewardId = rewardId != null ? rewardId : "";
        this.rewardAmount = Math.max(1, rewardAmount);
        this.softPityEnabled = softPityEnabled;
        this.headTexture = headTexture != null ? headTexture.trim() : "";
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { if (name != null) this.name = name; }
    public Material getIcon() { return icon; }
    public void setIcon(Material icon) { if (icon != null) this.icon = icon; }
    public int getMaxThreshold() { return maxThreshold; }
    public void setMaxThreshold(int maxThreshold) { this.maxThreshold = Math.max(1, maxThreshold); }
    public String getDropName() { return dropName; }
    public void setDropName(String dropName) { if (dropName != null) this.dropName = dropName; }
    public String getCommand() { return command; }
    public void setCommand(String command) { this.command = command != null ? command : ""; }
    public int getEnergyBonus() { return energyBonus; }
    public void setEnergyBonus(int energyBonus) { this.energyBonus = Math.max(0, energyBonus); }
    public String getHexColor() { return hexColor; }
    public void setHexColor(String hexColor) { if (hexColor != null) this.hexColor = hexColor; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description != null ? description : ""; }
    public String getRewardType() { return rewardType; }
    public void setRewardType(String rewardType) { this.rewardType = rewardType != null ? rewardType.toUpperCase() : "COMMAND"; }
    public String getRewardId() { return rewardId; }
    public void setRewardId(String rewardId) { this.rewardId = rewardId != null ? rewardId : ""; }
    public int getRewardAmount() { return rewardAmount; }
    public void setRewardAmount(int rewardAmount) { this.rewardAmount = Math.max(1, rewardAmount); }
    public boolean isSoftPityEnabled() { return softPityEnabled; }
    public void setSoftPityEnabled(boolean softPityEnabled) { this.softPityEnabled = softPityEnabled; }
    public String getHeadTexture() { return headTexture; }
    public void setHeadTexture(String headTexture) { this.headTexture = headTexture != null ? headTexture.trim() : ""; }
}
