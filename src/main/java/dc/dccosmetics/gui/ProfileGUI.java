package dc.dccosmetics.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.model.ActiveCosmetic;
import dc.dccosmetics.model.CosmeticTemplate;
import dc.dccosmetics.model.PlayerProfile;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.AdaptHook;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.items.model.ItemSetBonus;
import dc.dcessentials.modules.items.model.ItemStat;
import dc.dcessentials.modules.items.model.StatCategory;
import dc.dcessentials.modules.items.scroll.ScrollModel;
import dc.dcessentials.modules.items.stats.PlayerStatSnapshot;
import dc.dcessentials.modules.items.stats.StatAggregator;
import dc.dcessentials.modules.items.tooltip.TooltipRenderer;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.pets.PetManager;
import dc.dcessentials.modules.teleportation.KeystoneDetector;
import dc.dcessentials.modules.teleportation.KeystoneLoreTokens;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import dc.dcessentials.modules.teleportation.LegacyKeystoneConverter;
import dc.dcessentials.modules.teleportation.gui.KeystoneMenu;
import dc.dcessentials.modules.vaults.VaultService;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

public class ProfileGUI implements DceGui {
    private final Player viewer;
    private final OfflinePlayer target;
    private final PlayerProfile targetProfile;
    private final boolean isSelf;
    private final Inventory inventory;

    // Open sliding drawers: "head", "chest", "waist", "boots"
    private final Set<String> openDrawers = new HashSet<>();

    // Column 1 Armor Slots -> Internal Slot Names (10 -> head, 19 -> chest, 28 -> waist, 37 -> boots)
    private final Map<Integer, String> armorDrawerMap = new HashMap<>();

    // Internal Slot Names -> Column 0 Drawer Slots (head -> 9, chest -> 18, waist -> 27, boots -> 36)
    private final Map<String, Integer> drawerSlotMap = new HashMap<>();
    private final Map<Integer, String> drawerReverseMap = new HashMap<>();

    // Column 2 Equipment Storage Slots (11 -> keystone, 20 -> amulet, 29 -> cloak, 38 -> gloves)
    private final Map<Integer, String> equipmentSlotMap = new HashMap<>();

    // Maps Inventory Slots -> Internal Cosmetic Slot Names (legacy/direct fallback)
    private final Map<Integer, String> cosmeticSlotMap = new HashMap<>();

    // Maps Inventory Slots -> List of Commands to execute
    private final Map<Integer, List<String>> leftClickActions = new HashMap<>();
    private final Map<Integer, List<String>> rightClickActions = new HashMap<>();

    // Interactive center-hub cards -> breakdown tab or sub-menu
    private final Map<Integer, ProfileStatBreakdownGUI.Tab> breakdownCardSlots = new HashMap<>();
    private final Set<Integer> companionCardSlots = new HashSet<>();
    private final Set<Integer> vaultCardSlots = new HashSet<>();
    private final Set<Integer> clearanceCardSlots = new HashSet<>();

    public ProfileGUI(Player viewer, OfflinePlayer target) {
        this.viewer = viewer;
        this.target = target;
        this.isSelf = viewer.getUniqueId().equals(target.getUniqueId());
        this.targetProfile = DCCosmetics.getInstance().getProfileManager().getOfflineProfile(target);

        // Setup default column slot associations
        initSlotMappings();

        YamlConfiguration config = DCCosmetics.getInstance().getProfileConfig();
        String rawTitle = config.getString("title", "&8{target}'s Profile");
        String title = formatText(rawTitle);
        int size = config.getInt("size", 54);

        this.inventory = Bukkit.createInventory(this, size, title);
        build(config);
    }

    private void initSlotMappings() {
        // Armor pieces in Column 1
        armorDrawerMap.put(10, "head");
        armorDrawerMap.put(19, "chest");
        armorDrawerMap.put(28, "waist");
        armorDrawerMap.put(37, "boots");

        // Drawer sliding slots in Column 0
        drawerSlotMap.put("head", 9);
        drawerSlotMap.put("chest", 18);
        drawerSlotMap.put("waist", 27);
        drawerSlotMap.put("boots", 36);

        drawerReverseMap.put(9, "head");
        drawerReverseMap.put(18, "chest");
        drawerReverseMap.put(27, "waist");
        drawerReverseMap.put(36, "boots");

        // Equipment storage slots in Column 2
        equipmentSlotMap.put(11, "keystone");
        equipmentSlotMap.put(20, "amulet");
        equipmentSlotMap.put(29, "cloak");
        equipmentSlotMap.put(38, "gloves");
    }

    private void build(YamlConfiguration config) {
        breakdownCardSlots.clear();
        companionCardSlots.clear();
        vaultCardSlots.clear();
        clearanceCardSlots.clear();
        leftClickActions.clear();
        rightClickActions.clear();
        cosmeticSlotMap.clear();

        // 1. Apply standardized %img_gui_menu% chrome first; optional legacy full-fill only when explicitly enabled
        GemShopGuiFrame.applyChrome(inventory, -1, -1);
        if (config.getBoolean("fillItems.enabled", false)) {
            Material fillMat = Material.valueOf(config.getString("fillItems.material", "BLACK_STAINED_GLASS_PANE"));
            ItemStack filler = createItem(fillMat, formatText(config.getString("fillItems.name", " ")), new ArrayList<>());
            for (int i = 0; i < inventory.getSize(); i++) {
                inventory.setItem(i, filler);
            }
        }

        // 2. Load custom equipment slot overrides from config if present
        ConfigurationSection eqSec = config.getConfigurationSection("equipment");
        if (eqSec != null) {
            for (String key : eqSec.getKeys(false)) {
                int slot = eqSec.getInt(key + ".slot", -1);
                if (slot >= 0) {
                    equipmentSlotMap.put(slot, key.toLowerCase());
                }
            }
        }

        // 3. Render Equipment Slots (Column 2)
        for (Map.Entry<Integer, String> entry : equipmentSlotMap.entrySet()) {
            renderEquipmentSlot(entry.getKey(), entry.getValue(), config);
        }

        // 4. Render Closed Drawer Slots (Column 0)
        for (String slotType : drawerSlotMap.keySet()) {
            renderDrawerSlot(slotType, config);
        }

        // 5. Parse General Items (including armor slots in Column 1)
        ConfigurationSection itemsSec = config.getConfigurationSection("items");
        if (itemsSec == null) return;

        for (String key : itemsSec.getKeys(false)) {
            ConfigurationSection itemConfig = itemsSec.getConfigurationSection(key);
            if (itemConfig == null) continue;

            // Check visibility permissions
            boolean onlyOwner = itemConfig.getBoolean("onlyOwner", false);
            boolean onlyVisitor = itemConfig.getBoolean("onlyVisitor", false);
            if (onlyOwner && !isSelf) continue;
            if (onlyVisitor && isSelf) continue;

            List<Integer> slots = itemConfig.getIntegerList("slots");

            // Is this an armor, hand, or live stat showcase slot?
            String playerEquipType = null;
            String mappedSlotType = null;
            String dynamicCardType = null;
            if (itemConfig.contains("type")) {
                String rawType = itemConfig.getString("type").toUpperCase();
                switch (rawType) {
                    case "PLAYER_HELMET": playerEquipType = "HELMET"; break;
                    case "PLAYER_CHESTPLATE": playerEquipType = "CHESTPLATE"; break;
                    case "PLAYER_LEGGINGS": playerEquipType = "LEGGINGS"; break;
                    case "PLAYER_BOOTS": playerEquipType = "BOOTS"; break;
                    case "PLAYER_MAIN_HAND": playerEquipType = "MAIN_HAND"; break;
                    case "PLAYER_OFF_HAND": playerEquipType = "OFF_HAND"; break;
                    case "HELMET": mappedSlotType = "head"; break;
                    case "CHESTPLATE": mappedSlotType = "chest"; break;
                    case "LEGGINGS": mappedSlotType = "waist"; break;
                    case "BOOTS": mappedSlotType = "boots"; break;
                    case "STATS_COMBAT":
                    case "STATS_UTILITY_COSTS":
                    case "STATS_OFFENSE":
                    case "STATS_DEFENSE":
                    case "STATS_UTILITY":
                    case "STATS_WISDOM":
                    case "STATS_COSTS":
                    case "STATS_ALL":
                    case "COMPANION_CARD":
                    case "PROGRESSION_CARD":
                    case "VAULTS_CARD":
                        dynamicCardType = rawType;
                        break;
                }
            }

            for (int slot : slots) {
                if (slot >= inventory.getSize()) continue;

                // Don't overwrite Column 2 equipment slots with generic items
                if (equipmentSlotMap.containsKey(slot)) continue;

                if (playerEquipType != null) {
                    renderPlayerEquipmentSlot(slot, playerEquipType, itemConfig);
                } else if (mappedSlotType != null) {
                    cosmeticSlotMap.put(slot, mappedSlotType);
                    renderCosmeticSlot(slot, mappedSlotType, itemConfig);
                } else if (dynamicCardType != null) {
                    renderDynamicProfileCard(slot, dynamicCardType, itemConfig);
                } else {
                    renderStandardItem(slot, itemConfig);
                }

                // Register Actions
                if (itemConfig.contains("leftClickCommands")) {
                    leftClickActions.put(slot, itemConfig.getStringList("leftClickCommands"));
                }
                if (itemConfig.contains("rightClickCommands")) {
                    rightClickActions.put(slot, itemConfig.getStringList("rightClickCommands"));
                }
            }
        }
    }

    public void renderDrawerSlot(String slotType, YamlConfiguration config) {
        Integer drawerSlot = drawerSlotMap.get(slotType);
        if (drawerSlot == null || drawerSlot >= inventory.getSize()) return;

        if (!openDrawers.contains(slotType)) {
            // Closed: restore left-rail chrome pane (or configured filler when enabled)
            if (config.getBoolean("fillItems.enabled", false)) {
                Material fillMat = Material.valueOf(config.getString("fillItems.material", "BLACK_STAINED_GLASS_PANE"));
                inventory.setItem(drawerSlot, createItem(fillMat, formatText(config.getString("fillItems.name", " ")), new ArrayList<>()));
            } else {
                inventory.setItem(drawerSlot, GemShopGuiFrame.createPane(Material.BLACK_STAINED_GLASS_PANE));
            }
            return;
        }

        // Open: check if player's armor has a cosmetic scroll applied to it!
        ItemStack armor = getTargetArmorItem(slotType);
        String cosmeticId = null;
        String cosmeticColor = null;

        if (armor != null && armor.hasItemMeta()) {
            PersistentDataContainer pdc = armor.getItemMeta().getPersistentDataContainer();
            NamespacedKey idKey = new NamespacedKey(DCCosmetics.getInstance(), "cosmetic_id");
            NamespacedKey colKey = new NamespacedKey(DCCosmetics.getInstance(), "cosmetic_color");
            if (pdc.has(idKey, PersistentDataType.STRING)) {
                cosmeticId = pdc.get(idKey, PersistentDataType.STRING);
                cosmeticColor = pdc.has(colKey, PersistentDataType.STRING) ? pdc.get(colKey, PersistentDataType.STRING) : "#FFFFFF";
            }
        }

        // Fallback to active holographic cosmetic on target
        if (cosmeticId == null) {
            ActiveCosmetic active = targetProfile.getActiveCosmetic(slotType);
            if (active != null) {
                cosmeticId = active.getTemplate().getId();
                cosmeticColor = active.getColorHex();
            }
        }

        if (cosmeticId != null) {
            CosmeticTemplate template = DCCosmetics.getInstance().getTemplateRegistry().getTemplate(cosmeticId);
            if (template != null) {
                String hexColor = (cosmeticColor != null && cosmeticColor.startsWith("#") && cosmeticColor.length() == 7)
                        ? cosmeticColor : "#FFFFFF";
                String rarity = template.getRarity() != null ? template.getRarity() : "Common";

                ItemStack item = HeadUtil.getCustomHead(template.getGuiIconBase64());
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.displayName(dc.dcessentials.core.util.ColorUtil.toItemComponent(
                            "&#" + hexColor.substring(1) + "&l" + template.getItemName()));

                    List<String> lore = new ArrayList<>();
                    lore.add("&7┃ Rarity: &f" + rarity);
                    lore.add("&f┃ Color: &#" + hexColor.substring(1) + hexColor);
                    lore.add("");
                    lore.add("&#FDE047Left-Click to customize or detach!");
                    lore.add("&8Click armor piece again to close drawer.");
                    meta.lore(dc.dcessentials.core.util.ColorUtil.toItemLore(lore));
                    item.setItemMeta(meta);
                }

                inventory.setItem(drawerSlot, item);
                return;
            }
        }

        // No cosmetic attached: render empty drawer item
        ConfigurationSection emptyDrawerSec = config.getConfigurationSection("drawer.emptyItem");
        if (emptyDrawerSec != null) {
            renderStandardItem(drawerSlot, emptyDrawerSec);
        } else {
            ItemStack emptyItem = createItem(Material.GRAY_STAINED_GLASS_PANE, "&8No Cosmetic Attached",
                    List.of("&7┃ No cosmetic scroll attached", "&f┃ to this armor piece.", "",
                            "&8Apply a cosmetic scroll in your", "&8inventory to inspect it here."));
            inventory.setItem(drawerSlot, emptyItem);
        }
    }

    public void renderEquipmentSlot(int slot, String equipKey, YamlConfiguration config) {
        ItemStack equipped = targetProfile.getEquipment(equipKey);
        if (equipped != null && equipped.getType() != Material.AIR) {
            ItemStack display = equipped.clone();
            ItemMeta meta = display.getItemMeta();
            if (meta != null) {
                List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                if ("keystone".equalsIgnoreCase(equipKey)) {
                    var teleMgr = DCCosmetics.getInstance().getTeleportationManager();
                    Player onlineTarget = target.isOnline() ? target.getPlayer() : null;
                    KeystoneProfile kProfile = onlineTarget != null ? teleMgr.getProfile(onlineTarget) : null;
                    KeystoneTier itemTier = KeystoneDetector.tierOf(display);
                    int effMax = KeystoneLoreTokens.computeDisplayMax(display, onlineTarget, kProfile, itemTier);

                    // Resolve static {ks:*} tokens in the item's lore first (Task P2-08)
                    lore = KeystoneLoreTokens.resolve(lore, kProfile, effMax);

                    // Append live matrix summary lines (Task P2-07)
                    int energy = kProfile != null ? kProfile.usableEnergy() : 0;
                    int parked = kProfile != null ? kProfile.parkedEnergy() : 0;
                    int micro = kProfile != null ? kProfile.getMicro() : 0;
                    int heat = kProfile != null ? kProfile.getHeat() : 0;
                    String stability = kProfile != null ? kProfile.getStability() : "&a100% Stable";
                    String ksStateTag = FontImageUtil.tag(KeystoneLoreTokens.resolveKeystoneStateTagKey(kProfile));
                    String energyBar = FontImageUtil.buildSegmentedBar("prog_bar", effMax > 0 ? (double) energy / effMax : 0.0, 10);
                    String microBar = KeystoneLoreTokens.formatMicroBar(micro);
                    List<ScrollModel> sockets = KeystoneDetector.resolveSocketedScrollModels(display);

                    lore.add(formatText("&8────────────────────────"));
                    lore.add(formatText("&7Matrix Status: " + ksStateTag));
                    lore.add(formatText("&7┃ Attuned Tier: " + itemTier.getDisplayName() + " &8(" + itemTier.getKeystoneName() + "&8)"));
                    lore.add(formatText("&7┃ Energy: " + energyBar + " &f" + energy + "&7/&f" + effMax + " &#38BDF8🗲"
                            + (parked > 0 ? " &8(&e+" + parked + " Parked&8)" : "")));
                    lore.add(formatText("&f┃ &7Buffer: " + microBar + " &#38BDF8" + micro + "&7/1000 &#38BDF8" + KeystoneLoreTokens.MICRO_ICON));
                    lore.add(formatText("&7┃ Heat: &#EF4444" + heat + "&7/100 🔥 &7(" + stability + "&7)"));
                    lore.add(formatText("&7┃ Sockets: &f" + sockets.size() + "&7/&f" + itemTier.getSockets()));
                    for (ScrollModel sm : sockets) {
                        lore.add(formatText("&f┃ " + sm.getSocketDisplay()));
                    }
                    lore.add(formatText("&8────────────────────────"));
                    lore.add(formatText("&eLeft-Click: Open Keystone Matrix"));
                } else {
                    lore.add(formatText("&8────────────────────────"));
                }
                if (isSelf) {
                    lore.add(formatText("&cRight-Click: Unequip to inventory"));
                }
                meta.lore(ColorUtil.toItemLore(lore));
                if ("keystone".equalsIgnoreCase(equipKey)) {
                    dc.dcessentials.core.gui.GemShopGuiFrame.markNoTooltipRewrite(meta);
                }
                display.setItemMeta(meta);
            }
            inventory.setItem(slot, display);
            return;
        }

        // Empty slot placeholder from config
        ConfigurationSection eqItemSec = config.getConfigurationSection("equipment." + equipKey + ".emptyItem");
        if (eqItemSec != null) {
            renderStandardItem(slot, eqItemSec);
        } else {
            Material mat = Material.LIGHT_GRAY_STAINED_GLASS_PANE;
            String name = formatText("&7Empty " + Character.toUpperCase(equipKey.charAt(0)) + equipKey.substring(1) + " Slot");
            inventory.setItem(slot, createItem(mat, name, List.of(formatText("&7Click with an item to equip!"))));
        }
    }

    private ItemStack getTargetArmorItem(String slotType) {
        if (!target.isOnline() || target.getPlayer() == null) return null;
        Player p = target.getPlayer();
        switch (slotType.toLowerCase()) {
            case "head": return p.getInventory().getHelmet();
            case "chest": return p.getInventory().getChestplate();
            case "waist": return p.getInventory().getLeggings();
            case "boots": return p.getInventory().getBoots();
            case "sword": return p.getInventory().getItemInMainHand();
            default: return null;
        }
    }

    private void renderPlayerEquipmentSlot(int slot, String equipType, ConfigurationSection fallbackConfig) {
        ItemStack equip = null;
        if (target.isOnline()) {
            Player p = target.getPlayer();
            if (p != null && p.getInventory() != null) {
                switch (equipType) {
                    case "HELMET": equip = p.getInventory().getHelmet(); break;
                    case "CHESTPLATE": equip = p.getInventory().getChestplate(); break;
                    case "LEGGINGS": equip = p.getInventory().getLeggings(); break;
                    case "BOOTS": equip = p.getInventory().getBoots(); break;
                    case "MAIN_HAND": equip = p.getInventory().getItemInMainHand(); break;
                    case "OFF_HAND": equip = p.getInventory().getItemInOffHand(); break;
                }
            }
        }

        if (equip != null && equip.getType() != Material.AIR) {
            ItemStack display = equip.clone();
            // Add helpful discovery lore for armor pieces
            if (armorDrawerMap.containsKey(slot)) {
                ItemMeta meta = display.getItemMeta();
                if (meta != null) {
                    List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                    lore.add(formatText("&f"));
                    lore.add(formatText("&eClick to slide out cosmetic drawer ◀"));
                    meta.setLore(lore);
                    display.setItemMeta(meta);
                }
            }
            inventory.setItem(slot, display);
        } else {
            renderStandardItem(slot, fallbackConfig);
        }
    }

    private void renderCosmeticSlot(int slot, String internalSlot, ConfigurationSection fallbackConfig) {
        ActiveCosmetic active = targetProfile.getActiveCosmetic(internalSlot);
        if (active != null) {
            CosmeticTemplate template = active.getTemplate();
            if (template != null) {
                String rawHex = active.getColorHex();
                String hex = (rawHex != null && rawHex.startsWith("#") && rawHex.length() == 7) ? rawHex.substring(1) : "FFFFFF";

                ItemStack item = HeadUtil.getCustomHead(template.getGuiIconBase64());
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.displayName(dc.dcessentials.core.util.ColorUtil.toItemComponent("&#" + hex + "&l" + template.getId()));

                    List<String> lore = new ArrayList<>();
                    lore.add("&7┃ Rarity: &f" + (template.getRarity() != null ? template.getRarity() : "Common"));
                    if (isSelf) {
                        lore.add("");
                        lore.add("&#FDE047Click to edit your " + internalSlot + "!");
                    }
                    meta.lore(dc.dcessentials.core.util.ColorUtil.toItemLore(lore));
                    item.setItemMeta(meta);
                }

                inventory.setItem(slot, item);
                return;
            }
        }
        renderStandardItem(slot, fallbackConfig);
    }

    private void renderDynamicProfileCard(int slot, String cardType, ConfigurationSection config) {
        Player onlineTarget = target.isOnline() ? target.getPlayer() : null;
        var itemMod = DCCosmetics.getInstance().getItemModule();
        StatAggregator agg = itemMod != null ? itemMod.getStatAggregator() : null;
        PlayerStatSnapshot snap = (onlineTarget != null && agg != null) ? agg.getSnapshot(onlineTarget) : null;

        switch (cardType) {
            case "STATS_COMBAT" -> {
                breakdownCardSlots.put(slot, ProfileStatBreakdownGUI.Tab.OFFENSE);
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                lore.add("&#F87171&lOffense Domain (6):");
                appendCategoryLines(lore, StatCategory.OFFENSE, snap);
                lore.add(" ");
                lore.add("&#60A5FA&lDefense Domain (5):");
                appendCategoryLines(lore, StatCategory.DEFENSE, snap);
                lore.add(" ");
                lore.add("&#FBBF24Click to inspect Combat Breakdown!");
                boolean glint = snap != null && (hasAnyCategoryStat(StatCategory.OFFENSE, snap) || hasAnyCategoryStat(StatCategory.DEFENSE, snap));
                setCardHead(slot, GuiHeadCatalog.STAT_OFFENSE,
                        "&#FBBF24&l⚔ Combat Stats &8(11)",
                        lore, glint);
            }
            case "STATS_UTILITY_COSTS" -> {
                breakdownCardSlots.put(slot, ProfileStatBreakdownGUI.Tab.UTILITY);
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                lore.add("&#A3E635&lUtility Domain (5):");
                appendCategoryLines(lore, StatCategory.UTILITY, snap);
                lore.add(" ");
                if (onlineTarget != null && agg != null) {
                    var cost = agg.getCostEfficiencyBreakdown(onlineTarget);
                    var heat = agg.getHeatResistanceBreakdown(onlineTarget);
                    double mult = AdaptHook.getGlobalMultiplier(onlineTarget);
                    lore.add("&#22D3EE&lSynergy & Efficiency:");
                    lore.add("&7┃ ↯ Cost Shield: &#22D3EE-" + fmtCardNum(cost.effectivePct()) + "% &8/ " + cost.capPct() + "%");
                    lore.add("&f┃ &7Heat Shield: &#7DD3FC-" + fmtCardNum(heat.effectiveHeatReductionPct()) + "% &8/ " + fmtCardNum(heat.capPct()) + "%");
                    lore.add("&f┃ &7Skill Wisdom: &#84E2CD" + String.format(Locale.US, "%.2fx", mult));
                    lore.add(" ");
                }
                lore.add("&#A3E635Click to inspect Utility & Costs!");
                boolean glint = snap != null && hasAnyCategoryStat(StatCategory.UTILITY, snap);
                setCardHead(slot, GuiHeadCatalog.STAT_UTILITY,
                        "&#A3E635&l❖ Utility, Wisdom & Costs",
                        lore, glint);
            }
            case "STATS_OFFENSE" -> {
                breakdownCardSlots.put(slot, ProfileStatBreakdownGUI.Tab.OFFENSE);
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                appendCategoryLines(lore, StatCategory.OFFENSE, snap);
                lore.add(" ");
                lore.add("&#FBBF24Click to open Offense Breakdown!");
                setCardHead(slot, GuiHeadCatalog.STAT_OFFENSE,
                        "&#FBBF24&l⚔ Offense Stats &8(6)",
                        lore, snap != null && hasAnyCategoryStat(StatCategory.OFFENSE, snap));
            }
            case "STATS_DEFENSE" -> {
                breakdownCardSlots.put(slot, ProfileStatBreakdownGUI.Tab.DEFENSE);
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                appendCategoryLines(lore, StatCategory.DEFENSE, snap);
                lore.add(" ");
                lore.add("&#60A5FAClick to open Defense Breakdown!");
                setCardHead(slot, GuiHeadCatalog.STAT_DEFENSE,
                        "&#60A5FA&l🛡 Defense Stats &8(5)",
                        lore, snap != null && hasAnyCategoryStat(StatCategory.DEFENSE, snap));
            }
            case "STATS_UTILITY" -> {
                breakdownCardSlots.put(slot, ProfileStatBreakdownGUI.Tab.UTILITY);
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                appendCategoryLines(lore, StatCategory.UTILITY, snap);
                lore.add(" ");
                lore.add("&#A3E635Click to open Utility Breakdown!");
                setCardHead(slot, GuiHeadCatalog.STAT_UTILITY,
                        "&#A3E635&l❖ Utility Stats &8(5)",
                        lore, snap != null && hasAnyCategoryStat(StatCategory.UTILITY, snap));
            }
            case "STATS_WISDOM" -> {
                breakdownCardSlots.put(slot, ProfileStatBreakdownGUI.Tab.WISDOM_COSTS);
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                if (onlineTarget == null || agg == null) {
                    lore.add("&7Operative offline — inspect when online.");
                } else {
                    long wisdom = AdaptHook.getWisdom(onlineTarget);
                    double mult = AdaptHook.getGlobalMultiplier(onlineTarget);
                    double refinement = agg.getTotalStat(onlineTarget, ItemStat.REFINEMENT);
                    List<StatAggregator.SkillBoonEntry> boons = agg.getSkillBoonScrolls(onlineTarget);
                    lore.add("&7┃ Global Multiplier: &#84E2CD" + String.format(Locale.US, "%.2fx", mult));
                    lore.add("&7┃ Skill Wisdom Score: &#38BDF8" + wisdom);
                    lore.add("&7┃ Refinement Boost: &#C084FC+" + fmtCardNum(refinement) + "%");
                    lore.add("&7┃ Equipped Skill Boons: &#34D399" + boons.size());
                    int shown = 0;
                    for (var b : boons) {
                        if (shown++ >= 3) break;
                        String sk = Character.toUpperCase(b.skillId().charAt(0)) + b.skillId().substring(1);
                        lore.add("&f┃ &7" + b.sourceSlot() + ": &#34D399+" + fmtCardNum(b.xpBonusPct()) + "% " + sk + " XP");
                    }
                }
                lore.add(" ");
                lore.add("&#84E2CDClick to inspect Wisdom, Costs & Bonds!");
                setCardItem(slot, Material.EXPERIENCE_BOTTLE,
                        "&#84E2CD&l✦ Skill Wisdom & Boons",
                        lore, false);
            }
            case "STATS_COSTS" -> {
                breakdownCardSlots.put(slot, ProfileStatBreakdownGUI.Tab.WISDOM_COSTS);
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                if (onlineTarget == null || agg == null) {
                    lore.add("&7Operative offline — inspect when online.");
                } else {
                    var cost = agg.getCostEfficiencyBreakdown(onlineTarget);
                    var heat = agg.getHeatResistanceBreakdown(onlineTarget);
                    String costBar = FontImageUtil.buildSegmentedBar("prog_bar", cost.capPct() > 0 ? cost.effectivePct() / cost.capPct() : 0.0, 10);
                    String heatResBar = FontImageUtil.buildSegmentedBar("prog_bar", heat.capPct() > 0 ? heat.effectiveHeatReductionPct() / heat.capPct() : 0.0, 10);
                    lore.add("&7┃ Total ↯ Reduction: &#22D3EE-" + fmtCardNum(cost.effectivePct()) + "% &8/ " + cost.capPct() + "% Cap");
                    lore.add("&f┃ &7Efficiency: " + costBar);
                    lore.add("&f┃ &7Keystone (" + cost.keystoneTierName() + "&7): &#38BDF8-" + cost.keystoneTierPct() + "%");
                    lore.add("&f┃ &7Conduit Stat: &#22D3EE-" + fmtCardNum(cost.conduitPct()) + "% &8(+Kill Siphon)");
                    lore.add("&f┃ &7Flux Scrolls: &#A855F7-" + cost.scrollPct() + "% &8| &7Clearance: &#84E2CD-" + fmtCardNum(cost.clearancePct()) + "%");
                    lore.add(" ");
                    lore.add("&7┃ Heat Shield: &#7DD3FC-" + fmtCardNum(heat.effectiveHeatReductionPct()) + "% &8/ 60%");
                    lore.add("&f┃ &7Resistance: " + heatResBar);
                    lore.add("&f┃ &7Thermal: &#7DD3FC-" + fmtCardNum(heat.thermalPct()) + "% &8| &7Coolant: -" + heat.scrollHeatPct() + "%");
                }
                lore.add(" ");
                lore.add("&#22D3EEClick for full Keystone Cost breakdown!");
                setCardItem(slot, Material.AMETHYST_SHARD,
                        "&#22D3EE&l⚛ Keystone Costs & Heat Shield",
                        lore, true);
            }
            case "STATS_ALL" -> {
                breakdownCardSlots.put(slot, ProfileStatBreakdownGUI.Tab.ALL);
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                if (onlineTarget == null || snap == null || agg == null) {
                    lore.add("&7Operative offline — inspect when online.");
                } else {
                    int activeCount = 0;
                    for (ItemStat st : ItemStat.values()) {
                        if (snap.get(st) > 0.0) activeCount++;
                    }
                    List<ItemSetBonus> sets = agg.getActiveArmorSetBonuses(onlineTarget);
                    String activeBar = FontImageUtil.buildSegmentedBar("prog_bar", activeCount / 16.0, 10);
                    lore.add("&7┃ Active Stats: &#34D399" + activeCount + "&7/&f16 " + activeBar);
                    lore.add("&7┃ Active 4/4 Set Bonuses: &#FBBF24" + sets.size());
                    for (ItemSetBonus bonus : sets) {
                        lore.add("&f┃ &#FBBF24" + bonus.setName());
                    }
                    lore.add(" ");
                    lore.add("&7Interactive domain matrix & per-piece source");
                    lore.add("&7inspector across gear, accessories, pets & scrolls.");
                }
                lore.add(" ");
                lore.add("&#38BDF8Click to open 16-Stat Inspector!");
                setCardItem(slot, Material.SPYGLASS,
                        "&#38BDF8&lFull 16-Stat Inspector",
                        lore, false);
            }
            case "COMPANION_CARD" -> {
                companionCardSlots.add(slot);
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                PetManager petMgr = DCCosmetics.getInstance().getPetManager();
                if (onlineTarget == null || petMgr == null) {
                    lore.add("&7Operative offline — inspect when online.");
                } else {
                    PetManager.ActivePetDiagnosticInfo info = petMgr.getActivePetDiagnosticInfo(onlineTarget);
                    int tamingLvl = AdaptHook.getSkillLevel(onlineTarget, "taming");
                    int bondLvl = petMgr.getTamingBattleBondLevel(onlineTarget);
                    String statusTag = FontImageUtil.tag(info != null ? "state_active" : "state_parked");
                    lore.add("&7Status: " + statusTag);
                    if (info == null) {
                        lore.add("&7┃ Active Companion: &8None Summoned");
                    } else {
                        lore.add("&7┃ Companion: &#FBBF24" + info.petName() + " &8(Lv." + info.level() + ")");
                        lore.add("&f┃ &7Unlocked Perks: &#34D399" + info.unlockedPerks().size());
                    }
                    lore.add("&7┃ Taming Skill: &#84E2CDLv." + tamingLvl);
                    lore.add("&f┃ &7Battle Bond: "
                            + (bondLvl > 0 ? "&#FCD34D+" + bondLvl + "% Surge & &#3B82F6+" + bondLvl + "% Ward" : "&8Inactive"));
                }
                lore.add(" ");
                lore.add(isSelf ? "&#FBBF24Click to manage Companions (/pets)!" : "&#FBBF24Click to inspect Taming Bond details!");
                setCardHead(slot, GuiHeadCatalog.PROFILE_COMPANION,
                        "&#FBBF24&lCompanion & Taming Bond",
                        lore, false);
            }
            case "PROGRESSION_CARD" -> {
                clearanceCardSlots.add(slot);
                List<String> lore = new ArrayList<>();
                String titleSuffix = "";
                if (onlineTarget == null) {
                    lore.add(" ");
                    lore.add("&7Operative offline — inspect when online.");
                } else {
                    var dcXp = DCCosmetics.getInstance().getDcXpService();
                    int cLvl = dcXp != null ? dcXp.getLevel(onlineTarget) : 1;
                    int curXp = dcXp != null ? dcXp.getXpIntoCurrentLevel(onlineTarget) : 0;
                    int reqXp = dcXp != null ? dcXp.getXpRequiredForNextLevel(onlineTarget) : 80;
                    double ratio = reqXp > 0 ? Math.min(1.0, (double) curXp / reqXp) : 1.0;
                    var bracket = dc.dcessentials.modules.clearance.ClearanceBracket.fromLevel(cLvl);
                    int totalSkills = AdaptHook.getTotalSkillLevel(onlineTarget);
                    int abilities = AdaptHook.getUnlockedAdaptationCount(onlineTarget);
                    long wisdom = AdaptHook.getWisdom(onlineTarget);
                    VaultService vs = DCCosmetics.getInstance().getVaultService();
                    int vaultsUnlocked = vs != null ? vs.getUnlockedVaultCount(onlineTarget) : 0;
                    int vaultsCap = vs != null ? vs.getMaxCap() : VaultService.DEFAULT_MAX_CAP;
                    String rankTag = FontImageUtil.clearanceTag(cLvl);
                    titleSuffix = " " + rankTag;
                    lore.add(" ");
                    lore.add("&7┃ Clearance: " + rankTag + " " + bracket.getColor() + "Lv." + cLvl);
                    lore.add("&f┃ &7Level Bar: " + FontImageUtil.buildSegmentedBar("prog_bar", ratio, 10)
                            + " &f" + curXp + "&7/&f" + reqXp + " XP");
                    lore.add("&7┃ Account Level (Skills): &#84E2CDLv." + totalSkills);
                    lore.add("&7┃ Abilities Unlocked: &#38BDF8" + abilities);
                    lore.add("&7┃ Skill Wisdom: &#C084FC" + wisdom);
                    lore.add("&7┃ Storage Vaults: &#34D399" + vaultsUnlocked + "&7/&f" + vaultsCap);
                }
                lore.add(" ");
                lore.add("&#C084FCClick to open Clearance Matrix (/level)!");
                inventory.setItem(slot, GuiHeadCatalog.createClearanceEmblem(
                        "&#C084FC&lOperative Progression" + titleSuffix,
                        lore, false));
            }
            case "VAULTS_CARD" -> {
                vaultCardSlots.add(slot);
                VaultService vs = DCCosmetics.getInstance().getVaultService();
                int cap = vs != null ? vs.getMaxCap() : VaultService.DEFAULT_MAX_CAP;
                int unlocked = (vs != null && onlineTarget != null)
                        ? vs.getUnlockedVaultCount(onlineTarget)
                        : (vs != null ? vs.getUnlockedVaultCountOffline(target) : 0);
                String bar = FontImageUtil.buildSegmentedBar("prog_bar", cap > 0 ? (double) unlocked / cap : 0.0, 10);
                String capTag = unlocked >= cap ? (" " + FontImageUtil.tag("state_ready")) : "";
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                lore.add("&7┃ Unlocked Vaults: &#34D399" + unlocked + "&7/&f" + cap);
                lore.add("&f┃ &7Capacity: " + bar);
                lore.add(" ");
                lore.add(isSelf ? "&#34D399Click to open Storage Vaults (/pv)!" : "&8Owner-only private storage.");
                setCardHead(slot, GuiHeadCatalog.PROFILE_VAULTS,
                        "&#34D399&lStorage Vaults &8(" + unlocked + "/" + cap + ")" + capTag,
                        lore, unlocked >= cap);
            }
            default -> renderStandardItem(slot, config);
        }
    }

    private void appendCategoryLines(List<String> lore, StatCategory cat, PlayerStatSnapshot snap) {
        for (ItemStat st : ItemStat.values()) {
            if (st.getCategory() != cat) continue;
            double val = snap != null ? snap.get(st) : 0.0;
            String valText = snap == null ? "&8Offline" : (val > 0.0 ? "&f" + TooltipRenderer.formatStatValue(st, val) : "&80%");
            lore.add("&7┃ " + st.getColor() + st.getIcon() + " &7" + st.getDisplayName() + ": " + valText);
        }
    }

    private boolean hasAnyCategoryStat(StatCategory cat, PlayerStatSnapshot snap) {
        for (ItemStat st : ItemStat.values()) {
            if (st.getCategory() == cat && snap.get(st) > 0.0) return true;
        }
        return false;
    }

    private void setCardHead(int slot, String headTex, String name, List<String> lore, boolean glint) {
        inventory.setItem(slot, GemShopGuiFrame.createHead(headTex, name, lore, glint));
    }

    private void setCardItem(int slot, Material mat, String name, List<String> lore, boolean glint) {
        ItemStack item = createItem(mat, name, lore);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            if (glint) meta.setEnchantmentGlintOverride(true);
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
    }

    private String fmtCardNum(double val) {
        if (Math.abs(val - Math.rint(val)) < 1e-4) {
            return String.valueOf((long) Math.rint(val));
        }
        return String.format(Locale.US, "%.1f", val);
    }

    private void renderStandardItem(int slot, ConfigurationSection config) {
        String matString = config.getString("material", "STONE");
        String name = formatText(config.getString("name", "&f"));
        List<String> lore = new ArrayList<>();
        for (String l : config.getStringList("lore")) lore.add(formatText(l));

        ItemStack item;
        if (matString.equalsIgnoreCase("head;{target}") || matString.equalsIgnoreCase("playerhead;{target}")) {
            if (target == null || dc.dcessentials.modules.diagnostics.SandboxContext.isSandboxUuid(target.getUniqueId())) {
                item = HeadUtil.getCustomHead(dc.dcessentials.core.gui.GuiHeadCatalog.HUB_CUBE);
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.displayName(ColorUtil.toItemComponent(name));
                    meta.lore(ColorUtil.toItemLore(lore));
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    item.setItemMeta(meta);
                }
            } else {
                item = new ItemStack(Material.PLAYER_HEAD);
                SkullMeta meta = (SkullMeta) item.getItemMeta();
                if (meta != null) {
                    meta.setOwningPlayer(target);
                    meta.displayName(ColorUtil.toItemComponent(name));
                    meta.lore(ColorUtil.toItemLore(lore));
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    item.setItemMeta(meta);
                }
            }
        } else if (matString.startsWith("head;") || matString.startsWith("basehead-")) {
            item = HeadUtil.getCustomHead(matString);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(ColorUtil.toItemComponent(name));
                meta.lore(ColorUtil.toItemLore(lore));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                item.setItemMeta(meta);
            }
        } else {
            Material mat;
            try {
                mat = Material.valueOf(matString.toUpperCase());
            } catch (Exception e) {
                mat = Material.STONE;
            }
            item = createItem(mat, name, lore);
        }
        inventory.setItem(slot, item);
    }

    private ItemStack createItem(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(name));
            if (lore != null && !lore.isEmpty()) {
                meta.lore(ColorUtil.toItemLore(lore));
            }
            if ((lore == null || lore.isEmpty()) && ChatColor.stripColor(name).trim().isEmpty()) {
                meta.setHideTooltip(true);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    public String formatText(String text) {
        if (text == null) return "";
        text = text.replace("{target}", target.getName() != null ? target.getName() : "Unknown");
        text = text.replace("%player_name%", viewer.getName());

        // Dragoncote lore branding prefixes
        text = text.replace("{@prefix_corvus}", "§7§l<§#38BDF8C§#2EA7DFo§#2390E0r§#197AE1v§#0E63E2u§#006FE9s§7§l>§r §#BAE6FD");
        text = text.replace("{@prefix_corvus_warn}", "§7§l<§#FBBF24C§#F5B31Fa§#F0A71Ar§#EA9B15v§#E48F10u§#DF830Bs§7§l>§r §#FDE047");
        text = text.replace("{@prefix_corvus_danger}", "§7§l<§#EF4444C§#DA3A3Ao§#C43030r§#AF2525v§#991B1Bu§#831212s§7§l>§r §#FCA5A5");

        // 1. Soft-depend PlaceholderAPI parsing FIRST
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            try {
                Class<?> papiClass = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
                java.lang.reflect.Method setPlaceholders = papiClass.getMethod("setPlaceholders", org.bukkit.OfflinePlayer.class, String.class);
                text = (String) setPlaceholders.invoke(null, target, text);
                if (text.contains("%img_") && viewer != null) {
                    text = (String) setPlaceholders.invoke(null, viewer, text);
                }
            } catch (Exception ignored) {}
        }

        // 2. Parse all hex and standard colors using universal ColorUtil
        text = dc.dcessentials.core.util.ColorUtil.colorize(text);

        // 3. Handle pure empty clearing
        if (ChatColor.stripColor(text).trim().isEmpty()) {
            text = " ";
        }

        return text;
    }

    public void handleClick(Player clicker, int slot, ClickType clickType) {
        YamlConfiguration config = DCCosmetics.getInstance().getProfileConfig();

        // 1. Clicked an Armor Piece in Column 1 (10, 19, 28, 37) -> Toggle Drawer!
        if (armorDrawerMap.containsKey(slot)) {
            String slotType = armorDrawerMap.get(slot);
            if (openDrawers.contains(slotType)) {
                openDrawers.remove(slotType);
                clicker.playSound(clicker.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.8f, 1.4f);
            } else {
                openDrawers.add(slotType);
                clicker.playSound(clicker.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_OPEN, 0.8f, 1.6f);
            }
            GemShopGuiFrame.refreshInPlace(clicker, this, () -> renderDrawerSlot(slotType, config));
            return;
        }

        // 2. Clicked a Drawer Slot in Column 0 (9, 18, 27, 36) -> Customise Attached Cosmetic!
        if (drawerReverseMap.containsKey(slot)) {
            String slotType = drawerReverseMap.get(slot);
            if (openDrawers.contains(slotType)) {
                if (isSelf) {
                    ItemStack armor = getTargetArmorItem(slotType);
                    if (armor != null && armor.hasItemMeta()) {
                        NamespacedKey idKey = new NamespacedKey(DCCosmetics.getInstance(), "cosmetic_id");
                        if (armor.getItemMeta().getPersistentDataContainer().has(idKey, PersistentDataType.STRING)) {
                            String cosmeticId = armor.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
                            CosmeticTemplate template = DCCosmetics.getInstance().getTemplateRegistry().getTemplate(cosmeticId);
                            if (template != null) {
                                clicker.closeInventory();
                                DCCosmetics.getInstance().getGuiManager().openCustomiseMenu(clicker, template, armor);
                                return;
                            }
                        }
                    }
                    clicker.sendMessage(formatText("{@prefix_corvus}&cNo cosmetic scroll is attached to this armor piece."));
                    clicker.playSound(clicker.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                }
            }
            return;
        }

        // 3. Clicked an Equipment Storage Slot in Column 2 (11, 20, 29, 38)
        if (equipmentSlotMap.containsKey(slot)) {
            if (!isSelf) return; // Read-only for visitors

            String equipKey = equipmentSlotMap.get(slot);
            ItemStack equipped = targetProfile.getEquipment(equipKey);

            var abyssalMgr = DCCosmetics.getInstance().getAbyssalManager();
            if (abyssalMgr != null && abyssalMgr.isRestrictedInAbyssal(clicker)) {
                // Allow read-only inspection of an already-equipped Keystone without removing/swapping it
                if ("keystone".equalsIgnoreCase(equipKey) && clickType.isLeftClick()
                        && equipped != null && equipped.getType() != Material.AIR
                        && detectKeystoneTier(equipped) != null
                        && (clicker.getItemOnCursor() == null || clicker.getItemOnCursor().getType().isAir())) {
                    GemShopGuiFrame.navigate(clicker, "Profile",
                            () -> new ProfileGUI(clicker, target).getInventory(),
                            new KeystoneMenu(clicker).getInventory());
                    return;
                }
                clicker.sendMessage(dc.dcessentials.core.util.DCMessage.warning("Your equipped Accessories & Keystone are soul-bound while inside the Abyssal Dream!"));
                clicker.playSound(clicker.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.35f, 1.55f);
                return;
            }

            if (equipped != null && equipped.getType() != Material.AIR) {
                ItemStack cursor = clicker.getItemOnCursor();
                // Support direct Keystone swap when clicking an occupied Slot 11 with another Keystone on cursor
                if ("keystone".equalsIgnoreCase(equipKey) && cursor != null && !cursor.getType().isAir()) {
                    String newTier = detectKeystoneTier(cursor);
                    if (newTier != null) {
                        ItemStack toEquip = cursor.clone();
                        toEquip.setAmount(1);
                        toEquip = LegacyKeystoneConverter.convert(toEquip).orElse(toEquip);
                        if (cursor.getAmount() > 1) {
                            cursor.setAmount(cursor.getAmount() - 1);
                            clicker.setItemOnCursor(cursor);
                        } else {
                            clicker.setItemOnCursor(new ItemStack(Material.AIR));
                        }

                        targetProfile.setEquipment("keystone", toEquip);
                        DCCosmetics.getInstance().getProfileManager().saveProfile(clicker);

                        Map<Integer, ItemStack> leftover = clicker.getInventory().addItem(equipped);
                        for (ItemStack drop : leftover.values()) {
                            clicker.getWorld().dropItemNaturally(clicker.getLocation(), drop);
                        }

                        applyKeystoneStats(clicker, newTier);
                        KeystoneLoreTokens.scheduleInventoryRefresh(clicker);
                        refreshInventoryInPlace(clicker, config);
                        return;
                    }
                }

                if (clickType.isRightClick()) {
                    // UNEQUIP ACTION (P1-03 / X1: never wipes energy; energy stays parked)
                    targetProfile.setEquipment(equipKey, null);
                    DCCosmetics.getInstance().getProfileManager().saveProfile(clicker);

                    if ("keystone".equalsIgnoreCase(equipKey)) {
                        var teleMgr = DCCosmetics.getInstance().getTeleportationManager();
                        var kProfile = teleMgr.getProfile(clicker);
                        kProfile.setTier(KeystoneTier.NONE);
                        teleMgr.getPersistence().saveNow(kProfile);
                        KeystoneLoreTokens.scheduleInventoryRefresh(clicker);
                        clicker.sendMessage(dc.dcessentials.core.util.DCMessage.warning("Keystone unequipped and returned to your inventory (stored energy remains safely parked)."));
                        clicker.sendMessage(dc.dcessentials.core.util.DCMessage.error("Warning: Your Keystone matrix is now unattuned! Teleporting will run in Overdraw (Heat)."));
                        clicker.playSound(clicker.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.8f, 1.0f);
                    } else {
                        clicker.playSound(clicker.getLocation(), Sound.ITEM_ARMOR_EQUIP_GENERIC, 0.8f, 1.0f);
                    }
                    invalidatePlayerStats(clicker);

                    // Return item to player inventory or drop
                    Map<Integer, ItemStack> leftover = clicker.getInventory().addItem(equipped);
                    for (ItemStack drop : leftover.values()) {
                        clicker.getWorld().dropItemNaturally(clicker.getLocation(), drop);
                    }
                    refreshInventoryInPlace(clicker, config);
                    return;
                } else if (clickType.isLeftClick()) {
                    if ("keystone".equalsIgnoreCase(equipKey)) {
                        String tier = detectKeystoneTier(equipped);
                        if (tier == null) {
                            // Invalid item was previously stuck in keystone slot: unequip it back to player
                            targetProfile.setEquipment("keystone", null);
                            DCCosmetics.getInstance().getProfileManager().saveProfile(clicker);
                            Map<Integer, ItemStack> leftover = clicker.getInventory().addItem(equipped);
                            for (ItemStack drop : leftover.values()) {
                                clicker.getWorld().dropItemNaturally(clicker.getLocation(), drop);
                            }
                            refreshInventoryInPlace(clicker, config);
                            return;
                        }
                        GemShopGuiFrame.navigate(clicker, "Profile",
                                () -> new ProfileGUI(clicker, target).getInventory(),
                                new KeystoneMenu(clicker).getInventory());
                        return;
                    }
                }
            } else {
                // EMPTY SLOT: Check cursor for equipping, or auto-equip
                ItemStack cursor = clicker.getItemOnCursor();
                if (cursor != null && cursor.getType() != Material.AIR) {
                    if ("keystone".equalsIgnoreCase(equipKey)) {
                        String tier = detectKeystoneTier(cursor);
                        if (tier == null) {
                            clicker.sendMessage(dc.dcessentials.core.util.DCMessage.error("Only Keystones can be equipped in this slot!"));
                            clicker.playSound(clicker.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                            return;
                        }

                        ItemStack toEquip = cursor.clone();
                        toEquip.setAmount(1);
                        toEquip = dc.dcessentials.modules.teleportation.LegacyKeystoneConverter.convert(toEquip).orElse(toEquip);
                        if (cursor.getAmount() > 1) {
                            cursor.setAmount(cursor.getAmount() - 1);
                            clicker.setItemOnCursor(cursor);
                        } else {
                            clicker.setItemOnCursor(new ItemStack(Material.AIR));
                        }

                        targetProfile.setEquipment("keystone", toEquip);
                        DCCosmetics.getInstance().getProfileManager().saveProfile(clicker);
                        applyKeystoneStats(clicker, tier);
                        KeystoneLoreTokens.scheduleInventoryRefresh(clicker);
                        refreshInventoryInPlace(clicker, config);
                        return;
                    } else {
                        // Validate accessory type (amulet, cloak, gloves)
                        if (!isValidAccessory(cursor, equipKey)) {
                            String prettySlot = Character.toUpperCase(equipKey.charAt(0)) + equipKey.substring(1).toLowerCase();
                            clicker.sendMessage(dc.dcessentials.core.util.DCMessage.error("Only a valid " + prettySlot + " can be equipped in this slot!"));
                            clicker.playSound(clicker.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                            return;
                        }

                        ItemStack toEquip = cursor.clone();
                        toEquip.setAmount(1);
                        if (cursor.getAmount() > 1) {
                            cursor.setAmount(cursor.getAmount() - 1);
                            clicker.setItemOnCursor(cursor);
                        } else {
                            clicker.setItemOnCursor(new ItemStack(Material.AIR));
                        }

                        targetProfile.setEquipment(equipKey, toEquip);
                        DCCosmetics.getInstance().getProfileManager().saveProfile(clicker);
                        invalidatePlayerStats(clicker);
                        clicker.playSound(clicker.getLocation(), Sound.ITEM_ARMOR_EQUIP_GENERIC, 0.8f, 1.0f);
                        refreshInventoryInPlace(clicker, config);
                        return;
                    }
                } else {
                    // Empty cursor: Auto-equip Keystone from inventory
                    if ("keystone".equalsIgnoreCase(equipKey)) {
                        ItemStack found = findHighestKeystoneInInventory(clicker);
                        if (found != null) {
                            String tier = detectKeystoneTier(found);
                            ItemStack toEquip = found.clone();
                            toEquip.setAmount(1);
                            toEquip = dc.dcessentials.modules.teleportation.LegacyKeystoneConverter.convert(toEquip).orElse(toEquip);

                            if (found.getAmount() > 1) {
                                found.setAmount(found.getAmount() - 1);
                            } else {
                                clicker.getInventory().removeItem(found);
                            }

                            targetProfile.setEquipment("keystone", toEquip);
                            DCCosmetics.getInstance().getProfileManager().saveProfile(clicker);
                            applyKeystoneStats(clicker, tier);
                            KeystoneLoreTokens.scheduleInventoryRefresh(clicker);
                            refreshInventoryInPlace(clicker, config);
                        } else {
                            clicker.sendMessage(dc.dcessentials.core.util.DCMessage.error("No Keystone found in your inventory! Obtain one from Kristoph at Spawn."));
                            clicker.playSound(clicker.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                        }
                        return;
                    }
                }
            }
            return;
        }

        // 4. Legacy/Direct Cosmetic Slot Click
        if (cosmeticSlotMap.containsKey(slot)) {
            if (isSelf) {
                clicker.closeInventory();
                GuiState state = DCCosmetics.getInstance().getGuiManager().getState(clicker);
                state.setSelectedType(cosmeticSlotMap.get(slot));
                state.setViewedCosmeticId(null);
                DCCosmetics.getInstance().getGuiManager().openCosmeticsMenu(clicker);
            }
            return;
        }

        // 4.5 Interactive Stats & Sub-Hub Cards
        if (breakdownCardSlots.containsKey(slot)) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            GemShopGuiFrame.navigate(clicker, "Profile",
                    () -> new ProfileGUI(clicker, target).getInventory(),
                    new ProfileStatBreakdownGUI(clicker, target, breakdownCardSlots.get(slot)).getInventory());
            return;
        }
        if (companionCardSlots.contains(slot)) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            if (isSelf) {
                clicker.performCommand("pets");
            } else {
                GemShopGuiFrame.navigate(clicker, "Profile",
                        () -> new ProfileGUI(clicker, target).getInventory(),
                        new ProfileStatBreakdownGUI(clicker, target, ProfileStatBreakdownGUI.Tab.WISDOM_COSTS).getInventory());
            }
            return;
        }
        if (vaultCardSlots.contains(slot)) {
            if (isSelf) {
                clicker.playSound(clicker.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 0.7f, 1.15f);
                VaultService vs = DCCosmetics.getInstance().getVaultService();
                if (vs != null) {
                    vs.openVaultMenu(clicker);
                } else {
                    clicker.performCommand("pv");
                }
            } else {
                clicker.playSound(clicker.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            }
            return;
        }
        if (clearanceCardSlots.contains(slot)) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            Player online = target.isOnline() ? target.getPlayer() : null;
            if (online != null) {
                dc.dcessentials.modules.clearance.gui.ClearanceGUI.open(clicker, online);
            } else {
                GemShopGuiFrame.navigate(clicker, "Profile",
                        () -> new ProfileGUI(clicker, target).getInventory(),
                        new ProfileStatBreakdownGUI(clicker, target, ProfileStatBreakdownGUI.Tab.WISDOM_COSTS).getInventory());
            }
            return;
        }

        // 5. Configured Action Commands (Teleport, Trade, Auctions, Back, etc.)
        List<String> commands = (clickType.isLeftClick()) ? leftClickActions.get(slot) : rightClickActions.get(slot);
        if (commands != null) {
            boolean refreshMenu = false;
            for (String cmd : commands) {
                String formattedCmd = formatText(cmd);
                if (formattedCmd.startsWith("[CLOSE]")) { clicker.closeInventory(); }
                else if (formattedCmd.startsWith("[PLAYER] ")) {
                    String pCmd = formattedCmd.substring(9);
                    clicker.performCommand(pCmd);
                    if (pCmd.toLowerCase().startsWith("tooltip")) {
                        refreshMenu = true;
                    }
                }
                else if (formattedCmd.startsWith("[CONSOLE] ")) { Bukkit.dispatchCommand(Bukkit.getConsoleSender(), formattedCmd.substring(10)); }
            }
            if (refreshMenu) {
                refreshInventoryInPlace(clicker, config);
            }
        }
    }

    private void refreshInventoryInPlace(Player clicker, YamlConfiguration config) {
        GemShopGuiFrame.refreshInPlace(clicker, this, () -> build(config));
    }

    private boolean isValidAccessory(ItemStack item, String equipKey) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        String keyLower = equipKey.toLowerCase();

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        for (NamespacedKey k : pdc.getKeys()) {
            String val = pdc.has(k, PersistentDataType.STRING) ? pdc.get(k, PersistentDataType.STRING) : null;
            if (val != null && val.toLowerCase().contains(keyLower)) {
                return true;
            }
        }

        if (meta.hasDisplayName()) {
            String stripped = ChatColor.stripColor(meta.getDisplayName()).toLowerCase();
            if (stripped.contains(keyLower)) return true;
        }
        return false;
    }

    public String detectKeystoneTier(ItemStack item) {
        var tier = KeystoneDetector.tierOf(item);
        return tier == KeystoneTier.NONE ? null : tier.name();
    }

    private void applyKeystoneStats(Player player, String tier) {
        int max = 200;
        String tierName = "&#0098FF&lTesseract Keystone";
        if ("LEGENDARY".equalsIgnoreCase(tier)) {
            max = 600;
            tierName = "&#FFD700&lLegendary Keystone";
        } else if ("EPIC".equalsIgnoreCase(tier)) {
            max = 400;
            tierName = "&#8A00FF&lEpic Keystone";
        }

        String finalTier = tier != null ? tier.toUpperCase() : "RARE";
        var kTier = dc.dcessentials.modules.teleportation.KeystoneTier.fromString(finalTier);
        var teleMgr = DCCosmetics.getInstance().getTeleportationManager();
        var kProfile = teleMgr.getProfile(player);
        kProfile.setTier(kTier);
        int effMax = teleMgr.getEnergyService().getEffectiveMaxEnergy(player, kProfile);
        int overflow = kProfile.trimToTier(effMax);
        if (overflow > 0) {
            teleMgr.getEnergyService().giveEnergyCubes(player, overflow);
            player.sendMessage(dc.dcessentials.core.util.DCMessage.info("Returned &#FFFFFF" + overflow + "x Tesseract Energy Cube &#BAE6FDabove your new Keystone's capacity."));
        }
        boolean heatCleared = false;
        if (kProfile.getHeat() > 0 && kProfile.getTotalMicro() > 0) {
            kProfile.setHeat(0, teleMgr.getOverloadClearBelow());
            kProfile.setOverloaded(false);
            heatCleared = true;
        }
        teleMgr.getPersistence().saveNow(kProfile);
        invalidatePlayerStats(player);

        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_DIAMOND, 0.8f, 1.0f);
        player.sendMessage(dc.dcessentials.core.util.DCMessage.general("Equipped " + tierName + " &#0CBF93. Max Capacity: &#38BDF8" + effMax + " 🗲&#0CBF93."));
        if (heatCleared) {
            player.sendMessage(dc.dcessentials.core.util.DCMessage.info("Activated parked Tesseract Energy — Matrix cooled Timeline Heat to &#FFFFFF0/100 🔥&#BAE6FD."));
        }
    }

    private void invalidatePlayerStats(Player player) {
        var itemMod = DCCosmetics.getInstance().getItemModule();
        if (itemMod != null && itemMod.getStatAggregator() != null) {
            itemMod.getStatAggregator().invalidate(player);
        }
    }

    private ItemStack findHighestKeystoneInInventory(Player player) {
        ItemStack candidate = null;
        int highestPriority = 0; // 3 = Legendary, 2 = Epic, 1 = Rare

        for (ItemStack it : player.getInventory().getContents()) {
            if (it == null || it.getType().isAir()) continue;
            String tier = detectKeystoneTier(it);
            if (tier != null) {
                int prio = "LEGENDARY".equalsIgnoreCase(tier) ? 3 : ("EPIC".equalsIgnoreCase(tier) ? 2 : 1);
                if (prio > highestPriority) {
                    highestPriority = prio;
                    candidate = it;
                    if (prio == 3) break; // Maximum tier already found
                }
            }
        }
        return candidate;
    }

    public void open() { GemShopGuiFrame.resetHistory(viewer); viewer.openInventory(inventory); }
    public OfflinePlayer getTarget() { return target; }
    @Override public Inventory getInventory() { return inventory; }
}