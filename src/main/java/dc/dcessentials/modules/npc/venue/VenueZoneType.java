package dc.dcessentials.modules.npc.venue;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Shared modular venue zones where both ambient AI patrons and storyline DCNPCs
 * can execute autonomous sitting, bar ordering, mingling, and stage activities.
 */
public enum VenueZoneType {
    CLUB_DANCEFLOOR("Club Dance Floor", "club"),
    CLUB_BAR("Club Bar", "bar"),
    CLUB_LOUNGE("Club Lounge", "lounge"),
    STRIPCLUB("Velvet Club", "stripclub"),
    CASINO_MAIN("Casino Floor", "casino"),
    VIP_LOUNGE("VIP Lounge", "vip_lounge"),
    SLUMS("LowerCity Slums", "slums");

    private final String displayName;
    private final String shortKey;

    VenueZoneType(String displayName, String shortKey) {
        this.displayName = displayName;
        this.shortKey = shortKey;
    }

    public String displayName() { return displayName; }
    public String shortKey() { return shortKey; }

    public static @Nullable VenueZoneType parse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String norm = raw.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        if (norm.equals("off") || norm.equals("none") || norm.equals("clear")) return null;
        return switch (norm) {
            case "club", "club_dancefloor", "dancefloor", "disco" -> CLUB_DANCEFLOOR;
            case "bar", "club_bar" -> CLUB_BAR;
            case "lounge", "club_lounge" -> CLUB_LOUNGE;
            case "stripclub", "velvet", "vipclub" -> STRIPCLUB;
            case "casino", "casino_main", "main" -> CASINO_MAIN;
            case "vip", "vip_lounge", "vipcasino" -> VIP_LOUNGE;
            case "slums", "slums_main", "undercity" -> SLUMS;
            default -> {
                for (VenueZoneType t : values()) {
                    if (t.name().equalsIgnoreCase(norm) || t.shortKey.equalsIgnoreCase(norm)) {
                        yield t;
                    }
                }
                yield null;
            }
        };
    }
}
