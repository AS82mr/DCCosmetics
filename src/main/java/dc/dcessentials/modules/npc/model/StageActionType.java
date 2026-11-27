package dc.dcessentials.modules.npc.model;

import org.bukkit.Material;

import java.util.Locale;

/**
 * Physical world actions required to advance an NpcStage before claiming rewards.
 */
public enum StageActionType {
    NONE("None (Dialogue Only)", Material.BOOK, "Speak with the NPC"),
    INTERACT_BLOCK("Use Nearby Landmark Block", Material.ANVIL, "Inspect / Right-Click"),
    DROP_ITEM("Offer / Drop Item Nearby", Material.HOPPER, "Drop item nearby"),
    BREAK_BLOCK("Harvest / Break Blocks", Material.IRON_PICKAXE, "Break matching blocks"),
    CRAFT_ITEM("Craft Supply Item", Material.CRAFTING_TABLE, "Craft item"),
    SLAY_MOB("Eliminate Hostiles", Material.DIAMOND_SWORD, "Defeat enemies"),
    SUBMERGE_CRYO("Cool Keystone (Water / Snow)", Material.WATER_BUCKET, "Step into water or powder snow"),
    EQUIP_KEYSTONE("Attune Keystone", Material.AMETHYST_SHARD, "Equip a Keystone in /profile"),
    CHARGE_KEYSTONE("Infuse Tesseract Cube", Material.NETHER_STAR, "Charge Keystone with a Cube"),
    REACH_SPOT("Reach Target Spot", Material.COMPASS, "Arrive at the marked spot");

    private final String displayName;
    private final Material icon;
    private final String hintVerb;

    StageActionType(String displayName, Material icon, String hintVerb) {
        this.displayName = displayName;
        this.icon = icon;
        this.hintVerb = hintVerb;
    }

    public String getDisplayName() { return displayName; }
    public Material getIcon() { return icon; }
    public String getHintVerb() { return hintVerb; }

    public StageActionType next() {
        StageActionType[] vals = values();
        return vals[(this.ordinal() + 1) % vals.length];
    }

    public static StageActionType parse(String raw) {
        if (raw == null || raw.isBlank()) return NONE;
        String clean = raw.trim().toUpperCase(Locale.ROOT);
        for (StageActionType t : values()) {
            if (t.name().equals(clean)) return t;
        }
        return NONE;
    }
}
