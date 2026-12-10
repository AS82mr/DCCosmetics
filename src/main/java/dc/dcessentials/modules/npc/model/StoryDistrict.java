package dc.dcessentials.modules.npc.model;

import dc.dcessentials.core.gui.GuiHeadCatalog;

import java.util.Locale;

/**
 * Six canonical districts organizing Dragoncote's storyline arcs and the Setup Studio.
 * Situation descriptions encode exact verified world layout & landmark notes so builders
 * always know where each NPC stands across spawn_main, lowercity, and islands.
 */
public enum StoryDistrict {
    SANCTUARY(
            "sanctuary",
            "Sanctuary",
            "The Sanctuary Ring",
            NpcFactionTheme.REBELLION,
            GuiHeadCatalog.CAT_OVERWORLD,
            "spawn_main",
            "Main Overworld Spawn Hub (plus mirrored spawn_snow & spawn_bw). " +
                    "Key landmarks: Central Plaza, Tech Forge (SE), Library/Archives (NE/N), " +
                    "Markets & Auction House (N), Bank (E), Bakery (SW-Center), Mines (Spruce S), " +
                    "Snow Colosseum (NW), Fisherman Docks (Swamp W), Ruins (Dead SW)."
    ),
    SLUMS(
            "slums",
            "Slums",
            "LowerCity Slums",
            NpcFactionTheme.REBELLION,
            GuiHeadCatalog.CAT_LOWERCITY,
            "lowercity",
            "LowerCity resistance underground & drainage tunnels (/lc). " +
                    "Includes Prisoner 404's Cell, Sewer Bunkers (bunker_1..10) under Imperial sweeps, " +
                    "Rotating Door1/Door2 Scanners, Holographic Laser Gates (EMP-vulnerable), " +
                    "and Dead Drop Stashes (drop_1..15)."
    ),
    CASINO_CLUB(
            "casino_club",
            "Casino & Club",
            "Drift Casino & Club",
            NpcFactionTheme.CASINO,
            GuiHeadCatalog.CAT_CASINO,
            "lowercity",
            "The Black Drift Casino (Main Tables + #858 VIP Lounge at 135.5, 138.0, 225.5; " +
                    "upstairs VIP tables around 114, 138, 196) & Velvet Club (#934 VIP Club Entrance " +
                    "at 135.6, 138.0, 280.5; Club Bar ~110, 131, 282; Catwalk Stage X=91..115 Z=316..318). " +
                    "Senators mingle inside VIP Lounge/Club rooms."
    ),
    PORT_BLACKMARKET(
            "port_blackmarket",
            "Port & BM",
            "Spaceport & Blackmarket",
            NpcFactionTheme.BLACKMARKET,
            GuiHeadCatalog.CAT_GLOBAL,
            "lowercity",
            "All-in-one multi-floor Spaceport Dock & Black Market structure anchored at room1 " +
                    "(lowercity 886.58, 115.0, -389.64; exit 881.5, 115.0, -384.5). " +
                    "First landing section houses Port docks, Imperial cargo crates & guards; " +
                    "the central core water elevator connects upper/lower Black Market decks."
    ),
    CITADEL(
            "citadel",
            "Citadel",
            "Imperial Citadel & Spire",
            NpcFactionTheme.EMPIRE,
            GuiHeadCatalog.DROP_CRIMSON_ORB,
            "lowercity",
            "Fortified Imperial Bastion, interrogation perimeter & Spire Throne Room. " +
                    "Clearance-gated infiltrations lead to Commander Kael and the Temporal Sovereign."
    ),
    ABYSSAL(
            "abyssal",
            "Abyssal",
            "Abyssal Sunken Town",
            NpcFactionTheme.ABYSSAL,
            GuiHeadCatalog.DROP_AMETHYST_ORB,
            "islands",
            "Submerged low-gravity ruins in world 'islands' (hub ~ -49.4, 66.0, -27.5). " +
                    "Houses 3-Stage Toughness Crystal veins, Central Refiner Monument, " +
                    "Rift Transfer Stash, and Corvus's 8 Childhood Memory Mirrors."
    );

    private final String id;
    private final String shortTitle;
    private final String fullTitle;
    private final NpcFactionTheme factionTheme;
    private final String headBase64;
    private final String defaultWorld;
    private final String situationGuide;

    StoryDistrict(
            String id,
            String shortTitle,
            String fullTitle,
            NpcFactionTheme factionTheme,
            String headBase64,
            String defaultWorld,
            String situationGuide
    ) {
        this.id = id;
        this.shortTitle = shortTitle;
        this.fullTitle = fullTitle;
        this.factionTheme = factionTheme;
        this.headBase64 = headBase64;
        this.defaultWorld = defaultWorld;
        this.situationGuide = situationGuide;
    }

    public String getId() { return id; }
    public String getShortTitle() { return shortTitle; }
    public String getFullTitle() { return fullTitle; }
    public NpcFactionTheme getFactionTheme() { return factionTheme; }
    public String getHeadBase64() { return headBase64; }
    public String getDefaultWorld() { return defaultWorld; }
    public String getSituationGuide() { return situationGuide; }

    public static StoryDistrict fromZoneOrId(String raw) {
        if (raw == null || raw.isBlank()) return SANCTUARY;
        String k = raw.trim().toLowerCase(Locale.ROOT);
        for (StoryDistrict d : values()) {
            if (d.id.equals(k)) return d;
        }
        if (k.contains("abyss") || k.contains("island") || k.contains("mirror") || k.contains("sunken")) {
            return ABYSSAL;
        }
        if (k.contains("citadel") || k.contains("spire") || k.contains("empire") || k.contains("throne")) {
            return CITADEL;
        }
        if (k.contains("port") || k.contains("dock") || k.contains("black") || k.contains("market") && k.contains("bm")) {
            return PORT_BLACKMARKET;
        }
        if (k.equals("blackmarket") || k.equals("bm") || k.equals("chopshop")) {
            return PORT_BLACKMARKET;
        }
        if (k.contains("casino") || k.contains("club") || k.contains("vip") || k.contains("lounge")) {
            return CASINO_CLUB;
        }
        if (k.contains("slum") || k.contains("sewer") || k.contains("bunker")) {
            return SLUMS;
        }
        return SANCTUARY;
    }
}
