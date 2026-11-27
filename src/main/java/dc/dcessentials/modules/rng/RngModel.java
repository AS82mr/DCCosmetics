package dc.dcessentials.modules.rng;

import org.bukkit.Material;

public class RngModel {

    public static class Category {
        private final String id;
        private String name;
        private Material icon;
        private String headTexture;
        private String hexColor;
        private String description;

        public Category(String id, String name, Material icon, String hexColor, String description) {
            this(id, name, icon, hexColor, description, "");
        }

        public Category(String id, String name, Material icon, String hexColor, String description, String headTexture) {
            this.id = id;
            this.name = name;
            this.icon = icon != null ? icon : Material.CHEST;
            this.hexColor = hexColor != null ? hexColor : "#38BDF8";
            this.description = description != null ? description : "";
            this.headTexture = headTexture != null ? headTexture.trim() : "";
        }

        public String getId() { return id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public Material getIcon() { return icon; }
        public void setIcon(Material icon) { if (icon != null) this.icon = icon; }
        public String getHeadTexture() { return headTexture; }
        public void setHeadTexture(String headTexture) { this.headTexture = headTexture != null ? headTexture.trim() : ""; }
        public String getHexColor() { return hexColor; }
        public void setHexColor(String hexColor) { if (hexColor != null) this.hexColor = hexColor; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description != null ? description : ""; }
    }

    public static class Drop {
        private final String categoryId;
        private final String dropId;
        private String displayName;
        private Material icon;
        private double baseChancePct;
        private int goalXp;
        private String command;
        private String rewardType;
        private String rewardId;
        private int rewardAmount;
        private int minClearanceLevel;
        private boolean softPityEnabled;
        private String headTexture;

        public Drop(String categoryId, String dropId, String displayName, Material icon, double baseChancePct, int goalXp, String command) {
            this(categoryId, dropId, displayName, icon, baseChancePct, goalXp, command, "COMMAND", "", 1, 1, true, "");
        }

        public Drop(String categoryId, String dropId, String displayName, Material icon,
                    double baseChancePct, int goalXp, String command,
                    String rewardType, String rewardId, int rewardAmount,
                    int minClearanceLevel, boolean softPityEnabled) {
            this(categoryId, dropId, displayName, icon, baseChancePct, goalXp, command,
                    rewardType, rewardId, rewardAmount, minClearanceLevel, softPityEnabled, "");
        }

        public Drop(String categoryId, String dropId, String displayName, Material icon,
                    double baseChancePct, int goalXp, String command,
                    String rewardType, String rewardId, int rewardAmount,
                    int minClearanceLevel, boolean softPityEnabled, String headTexture) {
            this.categoryId = categoryId;
            this.dropId = dropId;
            this.displayName = displayName != null ? displayName : dropId;
            this.icon = icon != null ? icon : Material.DIAMOND;
            this.baseChancePct = Math.max(0.0001, baseChancePct);
            this.goalXp = Math.max(1, goalXp);
            this.command = command != null ? command : "";
            this.rewardType = (rewardType != null && !rewardType.isBlank()) ? rewardType.toUpperCase() : "COMMAND";
            this.rewardId = rewardId != null ? rewardId : "";
            this.rewardAmount = Math.max(1, rewardAmount);
            this.minClearanceLevel = Math.max(1, minClearanceLevel);
            this.softPityEnabled = softPityEnabled;
            this.headTexture = headTexture != null ? headTexture.trim() : "";
        }

        public String getCategoryId() { return categoryId; }
        public String getDropId() { return dropId; }
        public String getDisplayName() { return displayName; }
        public void setDisplayName(String displayName) { if (displayName != null) this.displayName = displayName; }
        public Material getIcon() { return icon; }
        public void setIcon(Material icon) { if (icon != null) this.icon = icon; }
        public double getBaseChancePct() { return baseChancePct; }
        public void setBaseChancePct(double baseChancePct) { this.baseChancePct = Math.max(0.0001, baseChancePct); }
        public int getGoalXp() { return goalXp; }
        public void setGoalXp(int goalXp) { this.goalXp = Math.max(1, goalXp); }
        public String getCommand() { return command; }
        public void setCommand(String command) { this.command = command != null ? command : ""; }
        public String getRewardType() { return rewardType; }
        public void setRewardType(String rewardType) { this.rewardType = rewardType != null ? rewardType.toUpperCase() : "COMMAND"; }
        public String getRewardId() { return rewardId; }
        public void setRewardId(String rewardId) { this.rewardId = rewardId != null ? rewardId : ""; }
        public int getRewardAmount() { return rewardAmount; }
        public void setRewardAmount(int rewardAmount) { this.rewardAmount = Math.max(1, rewardAmount); }
        public int getMinClearanceLevel() { return minClearanceLevel; }
        public void setMinClearanceLevel(int minClearanceLevel) { this.minClearanceLevel = Math.max(1, minClearanceLevel); }
        public boolean isSoftPityEnabled() { return softPityEnabled; }
        public void setSoftPityEnabled(boolean softPityEnabled) { this.softPityEnabled = softPityEnabled; }
        public String getHeadTexture() { return headTexture; }
        public void setHeadTexture(String headTexture) { this.headTexture = headTexture != null ? headTexture.trim() : ""; }
    }
}
