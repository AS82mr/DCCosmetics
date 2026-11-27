package dc.dcessentials.modules.guilds.model;

import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.modules.items.model.ItemRarity;
import org.bukkit.Material;

import java.util.List;
import java.util.Locale;

/**
 * Purchasable Bastion hardware, power cables, turrets, extractors, and offensive siege gear.
 * All items register into DCEItems (ItemCategory.GUILDS) for unified tooltips, Guild/Core gates, and delivery.
 */
public enum BastionHardwareType {
    CABLE_STRAIGHT(
            "cable_straight", "guild_power_cable", "Power Cable", Role.CABLE,
            "&#38BDF8", ItemRarity.COMMON, 4, 2500.0, 1, 1, 40.0,
            "elitecreatures:scifi_wire", Material.LIGHTNING_ROD, GuiHeadCatalog.BASTION_CABLE,
            "Links Core power orthogonally (10 blocks before Repeater).",
            List.of(
                    "§8§m=§r &8ᴘʟᴀᴄᴇ (ᴏʀᴛʜᴏɢᴏɴᴀʟ) &8• &b40 HP",
                    "&7┃ <#43a191>&lConduit Link: &r&7Transfers Core power face-to-face",
                    "&f┃ &7up to &b10 cables &7per segment."
            )
    ),
    CABLE_CORNER(
            "cable_corner", "guild_flex_repeater", "Flex Repeater", Role.CABLE,
            "&#34D399", ItemRarity.UNCOMMON, 2, 4500.0, 2, 1, 55.0,
            "elitecreatures:scifi_wire_2", Material.END_ROD, GuiHeadCatalog.BASTION_CABLE,
            "Signal booster that resets cable attenuation after 10 blocks.",
            List.of(
                    "§8§m=§r &8ᴘʟᴀᴄᴇ (ɪɴ-ʟɪɴᴇ) &8• &b55 HP",
                    "&7┃ <#43a191>&lArc Booster: &r&7Resets cable attenuation back to &f0&7,",
                    "&f┃ &7extending circuits another &b10 cables&7."
            )
    ),
    CABLE_NODE(
            "cable_node", "guild_relay_cable", "Relay Cable", Role.CABLE,
            "&#22D3EE", ItemRarity.RARE, 2, 4000.0, 5, 2, 75.0,
            "elitecreatures:scifi_wire_3", Material.COPPER_BULB, GuiHeadCatalog.STAT_CONDUIT,
            "Reinforced heavy cable node with elevated siege HP.",
            List.of(
                    "§8§m=§r &8ᴘʟᴀᴄᴇ (ᴏʀᴛʜᴏɢᴏɴᴀʟ) &8• &b75 HP",
                    "&7┃ <#43a191>&lArmored Wire: &r&7Reinforced conduit junction carrying",
                    "&f┃ &7Bastion power through &fchoke lines&7."
            )
    ),
    MINI_EXTRACTOR(
            "mini_extractor", "guild_mini_extractor", "Mini Extractor", Role.EXTRACTOR,
            "&#34D399", ItemRarity.RARE, 1, 45000.0, 1, 1, 180.0,
            "elitecreatures:scifi_crate_2", Material.BREWING_STAND, GuiHeadCatalog.EXTRACTOR_POD,
            "Generates coins & 🗲 buffer while wired directly to Core.",
            List.of(
                    "§8§m=§r &8ᴘᴀꜱꜱɪᴠᴇ (ᴡʜᴇɴ ᴡɪʀᴇᴅ) &8• &a⌚ 60s &8• &b180 HP",
                    "&7┃ <#43a191>&lBuffered Siphon: &r&7Generates passive &fCoins&7, &b🗲 &7& &fEmbers&7;",
                    "&f┃ &7enemies loot &b50% &7if destroyed or conquered."
            )
    ),
    TURRET_LASER(
            "turret_laser", "guild_laser_turret", "Laser Turret", Role.TURRET,
            "&#EF4444", ItemRarity.RARE, 1, 60000.0, 2, 1, 220.0,
            "elitecreatures:scifi_lamp", Material.REDSTONE_LAMP, GuiHeadCatalog.TURRET_LASER,
            "Rapid beam turret tracking nearby & gliding raiders.",
            List.of(
                    "§8§m=§r &8ᴀᴜᴛᴏ-ᴛᴀʀɢᴇᴛ (ᴡɪʀᴇᴅ) &8• &a⌚ 1.5s &8• &b18m Range",
                    "&7┃ <#43a191>&lOverwatch Beam: &r&7Locks onto nearby invaders and deals",
                    "&f┃ &7bonus &banti-elytra &7laser damage."
            )
    ),
    TURRET_CRYO(
            "turret_cryo", "guild_cryo_turret", "Cryo Turret", Role.TURRET,
            "&#38BDF8", ItemRarity.EPIC, 1, 85000.0, 5, 2, 260.0,
            "elitecreatures:scifi_lamp_2", Material.SEA_LANTERN, GuiHeadCatalog.TURRET_CRYO,
            "Slows invaders and builds Keystone Heat on impact.",
            List.of(
                    "§8§m=§r &8ᴀᴜᴛᴏ-ᴛᴀʀɢᴇᴛ (ᴡɪʀᴇᴅ) &8• &b⌚ 2s &8• &b14m Range",
                    "&7┃ <#43a191>&lCryo Surge: &r&7Fires chilling bolts applying &bSlowness II",
                    "&f┃ &7and &f+6 Keystone Heat &7to raiders."
            )
    ),
    TURRET_MORTAR(
            "turret_mortar", "guild_mortar_turret", "Mortar Turret", Role.TURRET,
            "&#F59E0B", ItemRarity.LEGENDARY, 1, 130000.0, 8, 3, 320.0,
            "elitecreatures:scifi_barrier_2", Material.DISPENSER, GuiHeadCatalog.TURRET_MORTAR,
            "Long-range artillery firing splash shells at breach squads.",
            List.of(
                    "§8§m=§r &8ᴀᴜᴛᴏ-ᴛᴀʀɢᴇᴛ (ᴡɪʀᴇᴅ) &8• &b⌚ 4s &8• &b5-24m Arc",
                    "&7┃ <#43a191>&lConcussion Shell: &r&7Launches artillery shells detonating",
                    "&f┃ &7in a &b3.5m splash &7around breachers."
            )
    ),
    BASTION_WALL(
            "bastion_wall", "guild_armor_wall", "Armor Wall", Role.DEFENSE_BLOCK,
            "&#94A3B8", ItemRarity.UNCOMMON, 8, 12000.0, 1, 1, 300.0,
            "elitecreatures:scifi_barrier", Material.REINFORCED_DEEPSLATE, GuiHeadCatalog.BASTION_WALL,
            "Reinforced 300 HP Bastion bulkhead wall segment.",
            List.of(
                    "§8§m=§r &8ᴘʟᴀᴄᴇ (ɪɴ ʙᴀꜱᴛɪᴏɴ) &8• &b300 HP",
                    "&7┃ <#43a191>&lReinforced Bulkhead: &r&7Heavy Bastion fortification built to",
                    "&f┃ &7shield &fCore rooms &7& cable trenches."
            )
    ),
    BASTION_GATE(
            "bastion_gate", "guild_blast_gate", "Blast Gate", Role.DEFENSE_BLOCK,
            "&#FBBF24", ItemRarity.RARE, 1, 35000.0, 4, 2, 350.0,
            "elitecreatures:scifi_gate", Material.IRON_DOOR, GuiHeadCatalog.BASTION_GATE,
            "Heavy 350 HP checkpoint gate guarding inner halls.",
            List.of(
                    "§8§m=§r &8ᴘʟᴀᴄᴇ (ɪɴ ʙᴀꜱᴛɪᴏɴ) &8• &b350 HP",
                    "&7┃ <#43a191>&lBlast Lock: &r&7High-integrity checkpoint barricade",
                    "&f┃ &7guarding inner &fCore corridors&7."
            )
    ),
    SIEGE_CHARGE(
            "siege_charge", "guild_breach_charge", "Breach Charge", Role.SIEGE_ITEM,
            "&#EF4444", ItemRarity.RARE, 2, 18000.0, 3, 1, 0.0,
            null, Material.TNT, GuiHeadCatalog.SIEGE_CHARGE,
            "High-yield raid charge dealing 450 damage to walls & Cores.",
            List.of(
                    "§8§m=§r &8ᴘʟᴀᴄᴇ (ᴇɴᴇᴍʏ ʙᴀꜱᴛɪᴏɴ) &8• &b⌚ 1.8s Fuse",
                    "&7┃ <#43a191>&lShaped Blast: &r&7Detonates inside active Sieges for &b450 DMG",
                    "&f┃ &7against reinforced walls, nodes & Cores."
            )
    ),
    SIEGE_TURRET(
            "siege_turret", "guild_siege_turret", "Siege Turret", Role.RAID_DEPLOYABLE,
            "&#F97316", ItemRarity.EPIC, 1, 95000.0, 7, 1, 240.0,
            "elitecreatures:scifi_crate", Material.DISPENSER, GuiHeadCatalog.TURRET_LASER,
            "Offensive raid cannon firing at enemy Cores & defender turrets.",
            List.of(
                    "§8§m=§r &8ᴘʟᴀᴄᴇ (ᴇɴᴇᴍʏ ʙᴀꜱᴛɪᴏɴ) &8• &b⌚ 2s &8• &b180s Active",
                    "&7┃ <#43a191>&lAuto-Siege Cannon: &r&7Locks onto hostile Cores (&b22m&7),",
                    "&f┃ &7defender turrets, and &fCore Sentinels&7."
            )
    ),
    AEGIS_SHIELD(
            "aegis_shield", "guild_aegis_shield", "Aegis Shield", Role.RAID_DEPLOYABLE,
            "&#38BDF8", ItemRarity.EPIC, 1, 140000.0, 9, 1, 500.0,
            "elitecreatures:scifi_barrier_3", Material.SHIELD, GuiHeadCatalog.STAT_BASTION,
            "Reusable 5.5m barrier vs Core & Turret fire; recharge via Keystone.",
            List.of(
                    "§8§m=§r &8ʀɪɢʜᴛ-ᴄʟɪᴄᴋ (ɢʀᴏᴜɴᴅ) &8• &b5.5m Dome",
                    "&7┃ <#43a191>&lHard-Light Dome: &r&7Deploys a reusable shield blocking",
                    "&f┃ &7enemy Core beams, pulses & turret fire.",
                    "&f",
                    "§8§m=§r &8ꜱʜɪꜰᴛ + ʀɪɢʜᴛ-ᴄʟɪᴄᴋ (ɪɴ ʜᴀɴᴅ) &8• &a⌚ 0s &8• &e -8⚡/pt",
                    "&7┃ <#43a191>&lTesseract Recharge: &r&7Restores shield integrity from",
                    "&f┃ &7your equipped &bKeystone&7's active energy.",
                    "&f",
                    "§8§m=§r &8ꜱʜɪꜰᴛ + ᴄʟɪᴄᴋ / ʙʀᴇᴀᴋ (ꜱʜɪᴇʟᴅ)",
                    "&7┃ <#43a191>&lIntegrity Recovery: &r&7Picks shield back up preserving",
                    "&f┃ &7remaining durability (&b500 max&7)."
            )
    ),
    EMP_BEACON(
            "emp_beacon", "guild_emp_beacon", "EMP Beacon", Role.RAID_DEPLOYABLE,
            "&#A855F7", ItemRarity.RARE, 1, 70000.0, 6, 1, 140.0,
            "elitecreatures:scifi_bin_small", Material.LODESTONE, GuiHeadCatalog.STAT_CONDUIT,
            "Overloads & jams nearby enemy turrets for 15s during Siege.",
            List.of(
                    "§8§m=§r &8ᴘʟᴀᴄᴇ (ᴇɴᴇᴍʏ ʙᴀꜱᴛɪᴏɴ) &8• &b12m Radius &8• &b15s Pulse",
                    "&7┃ <#43a191>&lEMP Sabotage: &r&7Silences nearby defender turrets for &b8s",
                    "&f┃ &7per pulse and shocks &fCore Sentinels&7."
            )
    );

    public static final int AEGIS_SHIELD_MAX_DURABILITY = 500;

    public enum Role {
        CABLE,
        EXTRACTOR,
        TURRET,
        DEFENSE_BLOCK,
        SIEGE_ITEM,
        RAID_DEPLOYABLE
    }

    private final String id;
    private final String dceItemId;
    private final String shortName;
    private final Role role;
    private final String hexColor;
    private final ItemRarity rarity;
    private final int bundleAmount;
    private final double coinCost;
    private final int minGuildLevel;
    private final int minCoreLevel;
    private final double nodeHp;
    private final String itemsAdderId;
    private final Material fallbackMaterial;
    private final String headTexture;
    private final String summary;
    private final List<String> loreLines;

    BastionHardwareType(
            String id,
            String dceItemId,
            String shortName,
            Role role,
            String hexColor,
            ItemRarity rarity,
            int bundleAmount,
            double coinCost,
            int minGuildLevel,
            int minCoreLevel,
            double nodeHp,
            String itemsAdderId,
            Material fallbackMaterial,
            String headTexture,
            String summary,
            List<String> loreLines
    ) {
        this.id = id;
        this.dceItemId = dceItemId;
        this.shortName = shortName;
        this.role = role;
        this.hexColor = hexColor;
        this.rarity = rarity;
        this.bundleAmount = bundleAmount;
        this.coinCost = coinCost;
        this.minGuildLevel = minGuildLevel;
        this.minCoreLevel = minCoreLevel;
        this.nodeHp = nodeHp;
        this.itemsAdderId = itemsAdderId;
        this.fallbackMaterial = fallbackMaterial;
        this.headTexture = headTexture;
        this.summary = summary;
        this.loreLines = loreLines;
    }

    public String getId() { return id; }
    public String getDceItemId() { return dceItemId; }
    public String getShortName() { return shortName; }
    public Role getRole() { return role; }
    public String getHexColor() { return hexColor; }
    public ItemRarity getRarity() { return rarity; }
    public int getBundleAmount() { return bundleAmount; }
    public double getCoinCost() { return coinCost; }
    public int getMinGuildLevel() { return minGuildLevel; }
    public int getMinCoreLevel() { return minCoreLevel; }
    public double getNodeHp() { return nodeHp; }
    public String getItemsAdderId() { return itemsAdderId; }
    public Material getFallbackMaterial() { return fallbackMaterial; }
    public String getHeadTexture() { return headTexture; }
    public String getSummary() { return summary; }
    public List<String> getLoreLines() { return loreLines; }

    public boolean isCable() { return role == Role.CABLE; }
    public boolean isRepeater() { return this == CABLE_CORNER; }
    public boolean isExtractor() { return role == Role.EXTRACTOR; }
    public boolean isTurret() { return role == Role.TURRET; }
    public boolean isDefenseBlock() { return role == Role.DEFENSE_BLOCK; }
    public boolean isOffensiveSiegeGear() { return role == Role.SIEGE_ITEM || role == Role.RAID_DEPLOYABLE; }

    public static BastionHardwareType parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String clean = raw.trim().toLowerCase(Locale.ROOT);
        for (BastionHardwareType type : values()) {
            if (type.id.equals(clean)
                    || type.dceItemId.equals(clean)
                    || type.name().equalsIgnoreCase(clean)) {
                return type;
            }
        }
        return null;
    }

    public static BastionHardwareType fromDceItemId(String dceId) {
        if (dceId == null || dceId.isBlank()) return null;
        for (BastionHardwareType type : values()) {
            if (type.dceItemId.equalsIgnoreCase(dceId)) {
                return type;
            }
        }
        return null;
    }

    public static BastionHardwareType fromItemsAdderId(String iaId) {
        if (iaId == null || iaId.isBlank()) return null;
        for (BastionHardwareType type : values()) {
            if (type.itemsAdderId != null && type.itemsAdderId.equalsIgnoreCase(iaId)) {
                return type;
            }
        }
        return null;
    }
}
