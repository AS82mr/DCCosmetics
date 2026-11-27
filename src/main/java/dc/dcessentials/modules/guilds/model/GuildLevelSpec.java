package dc.dcessentials.modules.guilds.model;

/**
 * 15-Level Guild Syndicate Progression matching plugins/Guilds/tiers.yml.
 * Couples Guild Levels with Bank Caps, Vaults, Member Slots, Bastion Core Levels, and Armory unlocks.
 */
public enum GuildLevelSpec {
    LV1(1, "Initiate", 0.0, 0, 1, 8, 1, 500_000.0, "Base Outpost, Power Cable, Wall, Extractor"),
    LV2(2, "Outpost", 50_000.0, 250, 1, 10, 1, 1_000_000.0, "Laser Turret, Flex Repeater"),
    LV3(3, "Vanguard", 100_000.0, 750, 1, 12, 2, 2_000_000.0, "Core Lv.2, Breach Charge, Vault #2"),
    LV4(4, "Sentinel", 175_000.0, 1_500, 1, 15, 2, 3_500_000.0, "Blast Gate, 15 Members"),
    LV5(5, "Bastion", 275_000.0, 2_600, 1, 18, 3, 5_000_000.0, "Core Lv.3, Cryo Turret, Relay Cable, Vault #3"),
    LV6(6, "Bulwark", 400_000.0, 4_200, 2, 20, 3, 7_500_000.0, "EMP Beacon, 20 Members"),
    LV7(7, "Warden", 600_000.0, 6_500, 2, 24, 4, 10_000_000.0, "Siege Turret, Vault #4"),
    LV8(8, "Citadel", 850_000.0, 9_500, 2, 28, 4, 15_000_000.0, "Core Lv.4, Mortar Turret"),
    LV9(9, "Dominion", 1_150_000.0, 13_500, 2, 32, 5, 20_000_000.0, "Aegis Shield, Vault #5"),
    LV10(10, "Harbinger", 1_500_000.0, 18_500, 3, 36, 5, 25_000_000.0, "$25M Bank Cap, 36 Members"),
    LV11(11, "Ascendant", 2_000_000.0, 25_000, 3, 40, 6, 35_000_000.0, "Vault #6, $35M Bank Cap"),
    LV12(12, "Archon", 2_750_000.0, 33_000, 3, 45, 7, 50_000_000.0, "Core Lv.5 (Sovereign Core), Vault #7"),
    LV13(13, "Paragon", 3_750_000.0, 44_000, 4, 50, 8, 75_000_000.0, "Vault #8, 50 Members"),
    LV14(14, "Overlord", 5_000_000.0, 58_000, 4, 55, 9, 100_000_000.0, "Vault #9, $100M Bank Cap"),
    LV15(15, "Sovereign", 7_500_000.0, 75_000, 5, 60, 10, 250_000_000.0, "Max Prestige: 10 Vaults, $250M Bank Cap");

    public static final int MAX_LEVEL = 15;

    private final int level;
    private final String title;
    private final double bankCost;
    private final long requiredGuildXp;
    private final int requiredCoreLevel;
    private final int maxMembers;
    private final int vaults;
    private final double maxBankBalance;
    private final String unlockSummary;

    GuildLevelSpec(
            int level,
            String title,
            double bankCost,
            long requiredGuildXp,
            int requiredCoreLevel,
            int maxMembers,
            int vaults,
            double maxBankBalance,
            String unlockSummary
    ) {
        this.level = level;
        this.title = title;
        this.bankCost = bankCost;
        this.requiredGuildXp = requiredGuildXp;
        this.requiredCoreLevel = requiredCoreLevel;
        this.maxMembers = maxMembers;
        this.vaults = vaults;
        this.maxBankBalance = maxBankBalance;
        this.unlockSummary = unlockSummary;
    }

    public int getLevel() { return level; }
    public String getTitle() { return title; }
    public double getBankCost() { return bankCost; }
    public long getRequiredGuildXp() { return requiredGuildXp; }
    public int getRequiredCoreLevel() { return requiredCoreLevel; }
    public int getMaxMembers() { return maxMembers; }
    public int getVaults() { return vaults; }
    public double getMaxBankBalance() { return maxBankBalance; }
    public String getUnlockSummary() { return unlockSummary; }

    public GuildLevelSpec next() {
        return of(Math.min(MAX_LEVEL, level + 1));
    }

    public static GuildLevelSpec of(int level) {
        for (GuildLevelSpec spec : values()) {
            if (spec.level == level) return spec;
        }
        return level <= 1 ? LV1 : LV15;
    }
}
