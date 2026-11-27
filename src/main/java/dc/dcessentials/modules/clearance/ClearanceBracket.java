package dc.dcessentials.modules.clearance;

/**
 * 14 Clearance Brackets across Lv 1..500+, evolving palette & title every 35-40 levels.
 */
public enum ClearanceBracket {
    RECRUIT(1, 34, "Recruit", "&7", 80, "Sanctuary Onboarding"),
    INITIATE(35, 69, "Initiate", "&f", 100, "Field Orientation"),
    OPERATIVE(70, 104, "Operative", "&#55FF55", 120, "LowerCity Entry Clearance"),
    AGENT(105, 139, "Agent", "&#22D3EE", 150, "Sector 2 Field Ops"),
    SPECIALIST(140, 179, "Specialist", "&#0098FF", 180, "Multi-Domain Specialization"),
    PATHFINDER(180, 219, "Pathfinder", "&#6366F1", 220, "Temporal Rift Reconnaissance"),
    VANGUARD(220, 259, "Vanguard", "&#A855F7", 270, "Echo Signal Decryption"),
    CHRONO_AGENT(260, 299, "Chrono-Agent", "&#EC4899", 330, "Timeline Harmonic Tuning"),
    ENFORCER(300, 339, "Enforcer", "&#F59E0B", 400, "Imperial Citadel Infiltration"),
    SOVEREIGN(340, 379, "Sovereign", "&#FFD700", 480, "Cross-Domain Optimization"),
    EXECUTIONER(380, 419, "Executioner", "&#FB923C", 580, "Underworld Pacification"),
    ASCENDANT(420, 459, "Ascendant", "&#EF4444", 700, "Chrono-Collapse Stabilization"),
    HARBINGER(460, 499, "Harbinger", "&#F43F5E", 850, "Threshold of the Paradox"),
    PARADOX(500, 9999, "Paradox", "&#FF5555", 1000, "Paradox Sovereign Prestige");

    private final int minLevel;
    private final int maxLevel;
    private final String title;
    private final String color;
    private final int xpPerLevel;
    private final String loreSubtitle;

    ClearanceBracket(int minLevel, int maxLevel, String title, String color, int xpPerLevel, String loreSubtitle) {
        this.minLevel = minLevel;
        this.maxLevel = maxLevel;
        this.title = title;
        this.color = color;
        this.xpPerLevel = xpPerLevel;
        this.loreSubtitle = loreSubtitle;
    }

    public int getMinLevel() { return minLevel; }
    public int getMaxLevel() { return maxLevel; }
    public String getTitle() { return title; }
    public String getColor() { return color; }
    public int getXpPerLevel() { return xpPerLevel; }
    public String getLoreSubtitle() { return loreSubtitle; }

    public String getFormattedTag(int level) {
        if (this == PARADOX) {
            return "&#FF5555P&#FA4E69a&#F5477Dr&#F04091a&#EB39A5d&#E632B9o&#E12BCDx &8[&#FFD700" + level + "&8]";
        }
        return color + title;
    }

    public static ClearanceBracket fromLevel(int level) {
        int clamped = Math.max(1, level);
        for (ClearanceBracket b : values()) {
            if (clamped >= b.minLevel && clamped <= b.maxLevel) {
                return b;
            }
        }
        return PARADOX;
    }

    /**
     * XP needed to advance from `level` to `level + 1`.
     */
    public static int getXpRequiredForNextLevel(int level) {
        return fromLevel(level).getXpPerLevel();
    }

    /**
     * Cumulative DC XP required to reach `targetLevel` from Lv 1.
     */
    public static int getTotalXpForLevel(int targetLevel) {
        int total = 0;
        int lvl = 1;
        int capped = Math.max(1, targetLevel);
        while (lvl < capped) {
            total += getXpRequiredForNextLevel(lvl);
            lvl++;
        }
        return total;
    }

    /**
     * Derives current Clearance Level (>= 1) cleanly from total cumulative DC XP.
     */
    public static int computeLevelFromTotalXp(int totalXp) {
        if (totalXp <= 0) return 1;
        int remaining = totalXp;
        int level = 1;
        while (level < 9999) {
            int req = getXpRequiredForNextLevel(level);
            if (remaining < req) {
                break;
            }
            remaining -= req;
            level++;
        }
        return level;
    }
}
