package dc.dcessentials.modules.forge.model;

/**
 * Right-sidebar categories for the 54-slot GemShop Forge GUI (/forge).
 */
public enum ForgeCategory {
    BAYS("Bays & Fuel", "&#FBBF24", "Manage active timed Forge bays & fuel boosts"),
    KEYSTONES("Keystones", "&#38BDF8", "Forge & tier-up Keystones & energy"),
    INFUSION("Infusions", "&#A855F7", "Craft catalysts & unlock extra sockets"),
    GEAR("Relics", "&#10B981", "Forge Dragoncote weapons, tools & scrolls");

    private final String title;
    private final String hexColor;
    private final String description;

    ForgeCategory(String title, String hexColor, String description) {
        this.title = title;
        this.hexColor = hexColor;
        this.description = description;
    }

    public String getTitle() { return title; }
    public String getHexColor() { return hexColor; }
    public String getDescription() { return description; }
}
