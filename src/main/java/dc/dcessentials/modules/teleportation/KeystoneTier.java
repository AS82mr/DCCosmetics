package dc.dcessentials.modules.teleportation;

public enum KeystoneTier {
    NONE("None", null, "&7None", "&7Unattuned", 0, 0, 0, 1, 12, 8.0, 0.8, "&c0% (Unattuned)"),
    RARE("Rare", "tesseract", "&#0098FF&lRare", "&b&lTesseract", 200, 1, 0, 1, 4, 10.0, 1.2, "&aStandard (0% Cost | 1x Cool)"),
    EPIC("Epic", "chronolith", "&#8A00FF&lEpic", "&5&lChronolith", 400, 2, 15, 2, 2, 12.0, 1.8, "&d-15% Cost | 2x Cool"),
    LEGENDARY("Legendary", "singularity", "&#FFD700&lLegendary", "&6&lSingularity", 600, 3, 30, 4, 1, 15.0, 2.8, "&6-30% Cost | 4x Cool");

    private final String id;
    private final String itemId;
    private final String displayName;
    private final String keystoneName;
    private final int maxEnergy;
    private final int sockets;
    private final int costReductionPct;
    private final int passiveDecay;
    private final int baseHeat;
    private final double motorTolerance;
    private final double motorCoolPerSec;
    private final String efficiencyText;

    KeystoneTier(String id, String itemId, String displayName, String keystoneName,
                 int maxEnergy, int sockets, int costReductionPct, int passiveDecay,
                 int baseHeat, double motorTolerance, double motorCoolPerSec, String efficiencyText) {
        this.id = id;
        this.itemId = itemId;
        this.displayName = displayName;
        this.keystoneName = keystoneName;
        this.maxEnergy = maxEnergy;
        this.sockets = sockets;
        this.costReductionPct = costReductionPct;
        this.passiveDecay = passiveDecay;
        this.baseHeat = baseHeat;
        this.motorTolerance = motorTolerance;
        this.motorCoolPerSec = motorCoolPerSec;
        this.efficiencyText = efficiencyText;
    }

    public String getId() { return id; }
    public String getItemId() { return itemId; }
    public String getDisplayName() { return displayName; }
    public String getKeystoneName() { return keystoneName; }
    public int getMaxEnergy() { return maxEnergy; }
    public int getSockets() { return sockets; }
    public int getCostReductionPct() { return costReductionPct; }
    public int getPassiveDecay() { return passiveDecay; }
    public int getBaseHeat() { return baseHeat; }
    public double getMotorTolerance() { return motorTolerance; }
    public double getMotorCoolPerSec() { return motorCoolPerSec; }
    public String getEfficiencyText() { return efficiencyText; }

    @Deprecated
    public double getInsulation() { return costReductionPct / 100.0; }

    public static KeystoneTier fromString(String str) {
        if (str == null || str.isEmpty()) return NONE;
        for (KeystoneTier t : values()) {
            if (t.name().equalsIgnoreCase(str)
                    || t.id.equalsIgnoreCase(str)
                    || (t.itemId != null && t.itemId.equalsIgnoreCase(str))) {
                return t;
            }
        }
        return NONE;
    }
}
