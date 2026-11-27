package dc.dcessentials.modules.clearance;

import org.bukkit.Material;

/**
 * The 7 Exploit-Free Progression Pillars feeding Unified Operative Clearance (Lv 1-500).
 */
public enum DcXpPillar {
    SKILLS("Skills & Unlocks", Material.EXPERIENCE_BOTTLE, "&#84E2CD", "sk_",
            "High-watermarked skill levels and ability unlocks across all combat and gathering trees."),
    COMPANIONS("Companions & Taming", Material.HEART_OF_THE_SEA, "&#FBBF24", "pet_",
            "Unique companions unlocked and cumulative companion leveling progress."),
    STORYLINE("Storyline & Dossiers", Material.WRITABLE_BOOK, "&#C084FC", "story_",
            "Resistance storyline chapters decrypted across Sectors 1-4 and personnel dossiers."),
    TEMPORAL("Keystone & Vaults", Material.AMETHYST_SHARD, "&#38BDF8", "temp_",
            "Attuned Keystone tier calibration and permanent Storage Vault expansion."),
    CONVERGENCE("Bosses, RNG & Pity", Material.DRAGON_HEAD, "&#EF4444", "rng_",
            "Milestone bosses slain, RNG Jackpots triggered, Pity drops completed, and gathering feats."),
    GUILDS("Guilds & Warfare", Material.SHIELD, "&#34D399", "guild_",
            "Permanent player-locked Guild Tier high-watermarks and lifetime Guild War victories."),
    DIRECTIVES("DragonPass & Casino", Material.GOLD_BLOCK, "&#F59E0B", "dir_",
            "Seasonal DragonPass directive milestones and verified high-stakes house table victories.");

    private final String displayName;
    private final Material icon;
    private final String colorHex;
    private final String featPrefix;
    private final String description;

    DcXpPillar(String displayName, Material icon, String colorHex, String featPrefix, String description) {
        this.displayName = displayName;
        this.icon = icon;
        this.colorHex = colorHex;
        this.featPrefix = featPrefix;
        this.description = description;
    }

    public String getDisplayName() { return displayName; }
    public Material getIcon() { return icon; }
    public String getColorHex() { return colorHex; }
    public String getFeatPrefix() { return featPrefix; }
    public String getDescription() { return description; }
}
