package dc.dcessentials.modules.guilds.model;

/**
 * Tiered Townhall / Guild Core progression (Lv 1-5) for Frontier Bastions.
 * Core upgrades require both Coins and Guild Syndicate Levels (e.g., Core Lv.3 -> Guild Lv.5).
 */
public enum CoreLevelSpec {
    LV1(1, "Outpost Core", 1, 0.0, 1500.0, 1, 1, 48, 8, 25000.0, 45, "Shockwave Pulse"),
    LV2(2, "Reactor Core", 3, 75000.0, 2500.0, 2, 2, 64, 10, 60000.0, 90, "Pulse + Arc Lightning"),
    LV3(3, "Citadel Core", 5, 200000.0, 4000.0, 3, 3, 80, 12, 110000.0, 150, "+ Core Sentinels"),
    LV4(4, "Aegis Core", 8, 450000.0, 6000.0, 3, 4, 96, 12, 175000.0, 225, "+ Heat Suppression Aura"),
    LV5(5, "Sovereign Core", 12, 900000.0, 8500.0, 4, 5, 112, 12, 275000.0, 350, "+ Overdrive Beam");

    private final int level;
    private final String shortName;
    private final int requiredGuildLevel;
    private final double upgradeCost;
    private final double maxHp;
    private final int maxExtractors;
    private final int maxTurrets;
    private final int maxCableRange;
    private final int containerCap;
    private final double warSpoilsCoins;
    private final int warSpoilsXp;
    private final String defenseSummary;

    CoreLevelSpec(
            int level,
            String shortName,
            int requiredGuildLevel,
            double upgradeCost,
            double maxHp,
            int maxExtractors,
            int maxTurrets,
            int maxCableRange,
            int containerCap,
            double warSpoilsCoins,
            int warSpoilsXp,
            String defenseSummary
    ) {
        this.level = level;
        this.shortName = shortName;
        this.requiredGuildLevel = requiredGuildLevel;
        this.upgradeCost = upgradeCost;
        this.maxHp = maxHp;
        this.maxExtractors = maxExtractors;
        this.maxTurrets = maxTurrets;
        this.maxCableRange = maxCableRange;
        this.containerCap = containerCap;
        this.warSpoilsCoins = warSpoilsCoins;
        this.warSpoilsXp = warSpoilsXp;
        this.defenseSummary = defenseSummary;
    }

    public int getLevel() { return level; }
    public String getShortName() { return shortName; }
    public int getRequiredGuildLevel() { return requiredGuildLevel; }
    public double getUpgradeCost() { return upgradeCost; }
    public double getMaxHp() { return maxHp; }
    public int getMaxExtractors() { return maxExtractors; }
    public int getMaxTurrets() { return maxTurrets; }
    public int getMaxCableRange() { return maxCableRange; }
    public int getContainerCap() { return containerCap; }
    public double getWarSpoilsCoins() { return warSpoilsCoins; }
    public int getWarSpoilsXp() { return warSpoilsXp; }
    public String getDefenseSummary() { return defenseSummary; }

    public CoreLevelSpec next() {
        return of(level + 1);
    }

    public static CoreLevelSpec of(int level) {
        for (CoreLevelSpec s : values()) {
            if (s.level == level) return s;
        }
        return level <= 1 ? LV1 : LV5;
    }
}
