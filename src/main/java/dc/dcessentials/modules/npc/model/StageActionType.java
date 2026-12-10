package dc.dcessentials.modules.npc.model;

import org.bukkit.Material;

import java.util.Locale;

/**
 * Physical world actions required to advance an NpcStage before claiming rewards.
 */
public enum StageActionType {
    NONE("Dialogue Only", Material.BOOK, "Speak with the contact"),
    TALK_CHOICE("Select Response", Material.WRITABLE_BOOK, "Pick a dialogue response"),
    INTERACT_BLOCK("Inspect Block", Material.ANVIL, "Inspect / Right-Click target block"),
    DROP_ITEM("Deliver Item", Material.HOPPER, "Drop required item nearby"),
    BREAK_BLOCK("Harvest Blocks", Material.IRON_PICKAXE, "Break matching blocks"),
    CRAFT_ITEM("Craft Supply", Material.CRAFTING_TABLE, "Craft required item"),
    SLAY_MOB("Neutralize Targets", Material.DIAMOND_SWORD, "Defeat marked hostiles"),
    SUBMERGE_CRYO("Cryo Cooling", Material.WATER_BUCKET, "Cool Keystone in water or powder snow"),
    EQUIP_KEYSTONE("Attune Keystone", Material.AMETHYST_SHARD, "Equip a Keystone in /profile"),
    CHARGE_KEYSTONE("Infuse Cube", Material.NETHER_STAR, "Charge Keystone with a Tesseract Cube"),
    REACH_SPOT("Reach Sector", Material.COMPASS, "Arrive at the marked location"),
    FIRE_EMP("Disable Laser Gate", Material.REDSTONE_TORCH, "Fire EMP Charge at a Laser Gate"),
    CASINO_TIP_OR_PLAY("Casino & Club", Material.GOLD_INGOT, "Play Casino tables or tip Club performers"),
    PORT_GRAVITY_HEIST("Gravity Cargo", Material.BEACON, "Launch smuggled Port cargo with Gravity Gun"),
    ABYSSAL_MINE_CRYSTAL("Abyssal Mining", Material.PRISMARINE_CRYSTALS, "Shatter crystal nodes in Sunken Town"),
    ABYSSAL_REFINE_TRANSFER("Refine & Transfer", Material.NETHER_STAR, "Refine Abyssal loot & extract via Transfer Stash"),
    ABYSSAL_MEMORY_MIRROR("Memory Mirror", Material.AMETHYST_CLUSTER, "Examine Memory Mirror in Abyssal Sunken Town"),
    CLEARANCE_GATE("Clearance Rank", Material.EXPERIENCE_BOTTLE, "Reach required Clearance Level"),
    SKILL_CHECK("Skill Training", Material.IRON_SWORD, "Level up Skill in /skills"),
    ESCORT_WALK("Escort Walk", Material.LEATHER_BOOTS, "Follow NPC to next anchor");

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
