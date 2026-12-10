package dc.dcessentials.modules.npc.model;

import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.items.util.FontImageUtil;

import java.util.Locale;

/**
 * Canonical Dragoncote faction and district visual themes paired with generated
 * ItemsAdder {@code dcbubbles} speech-bubble sprites and hex palettes.
 */
public enum NpcFactionTheme {
    REBELLION(
            "rebellion", "Resistance", "ʀᴇꜱɪꜱᴛᴀɴᴄᴇ", "🔷",
            "#38BDF8", "#0EA5E9", "#BAE6FD",
            "badge_rebellion", "wing_l_rebellion", "wing_r_rebellion", "tail_rebellion"
    ),
    CASINO(
            "casino", "Casino Syndicate", "ᴄᴀꜱɪɴᴏ", "♠",
            "#F59E0B", "#EC4899", "#FDE68A",
            "badge_casino", "wing_l_casino", "wing_r_casino", "tail_casino"
    ),
    BLACKMARKET(
            "blackmarket", "Underworld", "ᴜɴᴅᴇʀᴡᴏʀʟᴅ", "❖",
            "#A855F7", "#FBBF24", "#E9D5FF",
            "badge_blackmarket", "wing_l_blackmarket", "wing_r_blackmarket", "tail_blackmarket"
    ),
    EMPIRE(
            "empire", "Imperial Spire", "ᴇᴍᴘɪʀᴇ", "🔺",
            "#EF4444", "#B91C1C", "#FECACA",
            "badge_empire", "wing_l_empire", "wing_r_empire", "tail_empire"
    ),
    ABYSSAL(
            "abyssal", "Abyssal Echo", "ᴀʙʏꜱꜱᴀʟ", "◈",
            "#0CBF93", "#C084FC", "#A7F3D0",
            "badge_abyssal", "wing_l_abyssal", "wing_r_abyssal", "tail_abyssal"
    ),
    SLUMS(
            "slums", "LowerCity Slums", "ꜱʟᴜᴍꜱ", "☣",
            "#4ADE80", "#D97706", "#BBF7D0",
            "badge_slums", "wing_l_slums", "wing_r_slums", "tail_slums"
    ),
    CLUB(
            "club", "Velvet Club", "ᴠᴇʟᴠᴇᴛ ᴄʟᴜʙ", "♫",
            "#E879F9", "#818CF8", "#FBCFE8",
            "badge_club", "wing_l_club", "wing_r_club", "tail_club"
    ),
    BW(
            "bw", "Fracture Noir", "ɴᴏɪʀ", "◇",
            "#E5E7EB", "#6B7280", "#F3F4F6",
            "badge_bw", "wing_l_bw", "wing_r_bw", "tail_bw"
    ),
    SNOW(
            "snow", "Frostbound Sanctuary", "ꜰʀᴏꜱᴛ", "❄",
            "#E0F2FE", "#38BDF8", "#F0F9FF",
            "badge_snow", "wing_l_snow", "wing_r_snow", "tail_snow"
    ),
    MAIN(
            "main", "Sanctuary Hub", "ꜱᴀɴᴄᴛᴜᴀʀʏ", "✦",
            "#34D399", "#FBBF24", "#D1FAE5",
            "badge_main", "wing_l_main", "wing_r_main", "tail_main"
    );

    private final String key;
    private final String displayName;
    private final String smallCaps;
    private final String fallbackIcon;
    private final String primaryHex;
    private final String secondaryHex;
    private final String bodyHex;
    private final String badgeGlyph;
    private final String leftWingGlyph;
    private final String rightWingGlyph;
    private final String tailGlyph;

    NpcFactionTheme(
            String key, String displayName, String smallCaps, String fallbackIcon,
            String primaryHex, String secondaryHex, String bodyHex,
            String badgeGlyph, String leftWingGlyph, String rightWingGlyph, String tailGlyph
    ) {
        this.key = key;
        this.displayName = displayName;
        this.smallCaps = smallCaps;
        this.fallbackIcon = fallbackIcon;
        this.primaryHex = primaryHex;
        this.secondaryHex = secondaryHex;
        this.bodyHex = bodyHex;
        this.badgeGlyph = badgeGlyph;
        this.leftWingGlyph = leftWingGlyph;
        this.rightWingGlyph = rightWingGlyph;
        this.tailGlyph = tailGlyph;
    }

    public String getKey() { return key; }
    public String getDisplayName() { return displayName; }
    public String getSmallCaps() { return smallCaps; }
    public String getFallbackIcon() { return fallbackIcon; }
    public String getPrimaryHex() { return primaryHex; }
    public String getSecondaryHex() { return secondaryHex; }
    public String getBodyHex() { return bodyHex; }

    public String badgeOrFallback() {
        String tag = FontImageUtil.tag(badgeGlyph);
        return tag.isEmpty() ? ColorUtil.colorize("&" + primaryHex + fallbackIcon) : tag;
    }

    public String leftWing() {
        String tag = FontImageUtil.tag(leftWingGlyph);
        return tag.isEmpty() ? ColorUtil.colorize("&" + primaryHex + "▎") : tag;
    }

    public String rightWing() {
        String tag = FontImageUtil.tag(rightWingGlyph);
        return tag.isEmpty() ? ColorUtil.colorize("&" + secondaryHex + "▕") : tag;
    }

    public String tail() {
        String tag = FontImageUtil.tag(tailGlyph);
        return tag.isEmpty() ? ColorUtil.colorize("&" + primaryHex + "▼") : tag;
    }

    public static NpcFactionTheme parse(String raw) {
        if (raw == null || raw.isBlank()) return MAIN;
        String k = raw.trim().toLowerCase(Locale.ROOT);
        if (k.contains("club") || k.contains("velvet")) return CLUB;
        if (k.contains("casino") || k.contains("vip") || k.contains("drift")) return CASINO;
        if (k.contains("slum") || k.contains("sewer") || k.contains("beggar")) return SLUMS;
        if (k.contains("black") || k.contains("port") || k.contains("under") || k.contains("exiled")) return BLACKMARKET;
        if (k.contains("emp") || k.contains("senat") || k.contains("citadel") || k.contains("spire") || k.contains("imperial") || k.contains("crimson")) return EMPIRE;
        if (k.contains("abyss") || k.contains("mem") || k.contains("echo")) return ABYSSAL;
        if (k.equals("bw") || k.contains("noir") || k.contains("void") || k.contains("drain")) return BW;
        if (k.contains("snow") || k.contains("frost")) return SNOW;
        if (k.contains("resist") || k.contains("rebel") || k.contains("vanguard")) return REBELLION;
        if (k.equals("main") || k.contains("neutral") || k.contains("citizen") || k.contains("sanctuary")) return MAIN;
        return REBELLION;
    }

    /**
     * Resolves bubble visual style using the agreed Dragoncote priority order:
     * 1) spawn_bw -> always monochrome Noir (BW)
     * 2) spawn_snow -> Frosted Glacier (SNOW)
     * 3) Explicit faction (Empire vs Resistance/Blackmarket/Casino/Abyssal) in spawn_main / LowerCity / Islands
     * 4) Venue / District fallback (CLUB / CASINO / SLUMS) for neutral locals or ambient AI
     * 5) Sanctuary MAIN fallback for unaligned overworld speakers
     */
    public static NpcFactionTheme resolveBubbleTheme(NpcCharacter ch, String worldName, NpcFactionTheme locationFallback) {
        String w = worldName != null ? worldName.toLowerCase(Locale.ROOT) : "";
        if (w.contains("bw") || w.contains("void") || w.contains("drain")) {
            return BW;
        }
        if (w.contains("snow")) {
            return SNOW;
        }
        if (ch != null) {
            String rawFaction = ch.getFaction() != null ? ch.getFaction().trim().toLowerCase(Locale.ROOT) : "";
            NpcFactionTheme charTheme = ch.getFactionTheme();
            if (rawFaction.contains("emp") || rawFaction.contains("imperial") || rawFaction.contains("senat") || charTheme == EMPIRE) {
                return EMPIRE;
            }
            if (rawFaction.contains("resist") || rawFaction.contains("rebel") || rawFaction.contains("vanguard") || charTheme == REBELLION) {
                return REBELLION;
            }
            if (rawFaction.contains("black") || rawFaction.contains("smuggl") || charTheme == BLACKMARKET) {
                return BLACKMARKET;
            }
            if (rawFaction.contains("abyss") || charTheme == ABYSSAL) {
                return ABYSSAL;
            }
            String locHint = (ch.getVenueZone() != null ? ch.getVenueZone() : "")
                    + " " + (ch.getZoneId() != null ? ch.getZoneId() : "")
                    + " " + (ch.getDistrict() != null ? ch.getDistrict().getId() : "");
            String l = locHint.toLowerCase(Locale.ROOT);
            if (l.contains("club") || l.contains("velvet")) return CLUB;
            if (l.contains("casino") || charTheme == CASINO) return CASINO;
            if (l.contains("slum")) return SLUMS;
            if (charTheme != null) return charTheme;
        }
        if (locationFallback != null) {
            return locationFallback;
        }
        if (w.contains("slum")) return SLUMS;
        if (w.contains("club")) return CLUB;
        if (w.contains("casino")) return CASINO;
        return MAIN;
    }
}
