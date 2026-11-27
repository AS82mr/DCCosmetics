package dc.dcessentials.modules.items.gui;

import com.destroystokyo.paper.profile.ProfileProperty;
import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.hook.ExecutableItemsHook;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemCategory;
import dc.dcessentials.modules.items.model.ItemRarity;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.model.ItemStat;
import dc.dcessentials.modules.items.model.StatCategory;
import dc.dcessentials.modules.items.scroll.ScrollRegistry;
import dc.dcessentials.modules.items.scroll.ScrollType;
import dc.dcessentials.modules.items.tooltip.TooltipRenderer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ItemEditorGUI implements Listener {

    private static final String TITLE_PREFIX = ColorUtil.colorize("<#1E293B>&lDCE Editor | &r");
    private static final List<String> EQUIPMENT_SLOTS = Arrays.asList(
            null, "MAINHAND", "OFFHAND", "HEAD", "CHEST", "LEGS", "FEET",
            "KEYSTONE", "AMULET", "CLOAK", "GLOVES"
    );
    private static final Pattern TEX_URL_PATTERN = Pattern.compile("https?://textures\\.minecraft\\.net/texture/([0-9a-fA-F]{32,128})");
    private static final Pattern HEX_HASH_PATTERN = Pattern.compile("^[0-9a-fA-F]{40,128}$");

    private final ItemRegistry itemRegistry;
    private final ScrollRegistry scrollRegistry;
    private final ItemStatEditorMenu statEditorMenu;
    private final ItemLoreEditorMenu loreEditorMenu;
    private final ItemPerkSetEditorMenu perkSetEditorMenu;
    private final ItemModelPickerGUI modelPickerGUI;

    // Open sessions: Player UUID -> DCEItem being edited
    private final Map<UUID, DCEItem> openSessions = new HashMap<>();
    private final Map<UUID, ChatPrompt> pendingPrompts = new HashMap<>();

    private record ChatPrompt(Consumer<String> onInput, Runnable onCancel) {}

    public static final class Holder implements DceGui {
        private final DCEItem item;
        private Inventory inventory;

        public Holder(DCEItem item) {
            this.item = item;
        }

        public DCEItem getItem() {
            return item;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public ItemEditorGUI(ItemRegistry itemRegistry, ScrollRegistry scrollRegistry) {
        this.itemRegistry = itemRegistry;
        this.scrollRegistry = scrollRegistry;
        this.statEditorMenu = new ItemStatEditorMenu(itemRegistry, this);
        this.loreEditorMenu = new ItemLoreEditorMenu(itemRegistry, this);
        this.perkSetEditorMenu = new ItemPerkSetEditorMenu(itemRegistry, this);
        this.modelPickerGUI = new ItemModelPickerGUI(this);
    }

    public ItemModelPickerGUI getModelPickerGUI() {
        return modelPickerGUI;
    }

    public ItemStatEditorMenu getStatEditorMenu() {
        return statEditorMenu;
    }

    public ItemLoreEditorMenu getLoreEditorMenu() {
        return loreEditorMenu;
    }

    public ItemPerkSetEditorMenu getPerkSetEditorMenu() {
        return perkSetEditorMenu;
    }

    public void open(Player player, DCEItem item) {
        openSessions.put(player.getUniqueId(), item);
        Holder holder = new Holder(item);
        Inventory gui = Bukkit.createInventory(holder, 54, TITLE_PREFIX + ColorUtil.colorize(item.getRarity().getColor() + item.getId()));
        holder.setInventory(gui);
        refreshGUI(gui, item);
        player.openInventory(gui);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f);
    }

    public void promptChat(Player player, String promptTitle, String currentVal, String hint,
                           Consumer<String> onInput, Runnable onCancel) {
        player.closeInventory();
        player.sendMessage(ColorUtil.colorize("&8&m────────────────────────────────────────"));
        player.sendMessage(ColorUtil.colorize("<#38BDF8>&l✎ " + promptTitle));
        if (currentVal != null && !currentVal.isEmpty()) {
            player.sendMessage(ColorUtil.colorize("&7Current: &f" + currentVal.replace("§", "&")));
        }
        if (hint != null && !hint.isEmpty()) {
            player.sendMessage(ColorUtil.colorize("&7Hint: &e" + hint));
        }
        player.sendMessage(ColorUtil.colorize("&8Type &c'cancel' &8in chat to abort."));
        player.sendMessage(ColorUtil.colorize("&8&m────────────────────────────────────────"));
        pendingPrompts.put(player.getUniqueId(), new ChatPrompt(onInput, onCancel));
    }

    public int saveAndSyncGlobal(DCEItem item) {
        item.bumpVersion();
        itemRegistry.registerItem(item);

        int updatedTotal = 0;
        var mod = DCCosmetics.getInstance().getItemModule();
        for (Player online : Bukkit.getOnlinePlayers()) {
            boolean playerChanged = false;
            for (ItemStack invItem : online.getInventory().getContents()) {
                if (invItem != null && itemRegistry.isDCEItem(invItem) &&
                        itemRegistry.getItemId(invItem).equalsIgnoreCase(item.getId())) {
                    if (itemRegistry.updateItemToLatest(invItem)) {
                        updatedTotal++;
                        playerChanged = true;
                    }
                }
            }
            if (playerChanged && mod != null && mod.getStatAggregator() != null) {
                mod.getStatAggregator().invalidate(online);
            }
        }
        return updatedTotal;
    }

    public void refreshGUI(Inventory gui, DCEItem item) {
        ItemStack border = createGuiItem(Material.GRAY_STAINED_GLASS_PANE, "&7", null);
        for (int i = 0; i < 54; i++) {
            gui.setItem(i, border);
        }

        boolean isCosmetic = item.getCategory() == ItemCategory.COSMETIC_SCROLL || item.getCategory() == ItemCategory.COSMETIC;

        // Live Render Preview (Slot 4)
        gui.setItem(4, itemRegistry.createItemStack(item.getId(), 1));

        // Rarity Picker (Slot 10)
        gui.setItem(10, createGuiItem(Material.NETHER_STAR, "<#FFAA00>&lRarity: " + item.getRarity().getColor() + item.getRarity().getDisplayName(), List.of(
                "&7Current: " + item.getRarity().getColor() + item.getRarity().name(),
                "&f",
                "<#FCD34D>&l▶ Left-Click to Cycle Next",
                "<#38BDF8>&l▶ Right-Click to Cycle Previous"
        )));

        if (!isCosmetic) {
            // Display Name (Slot 2)
            String rawNameEscaped = item.getDisplayName() != null ? item.getDisplayName().replace("§", "&") : "";
            gui.setItem(2, createGuiItem(Material.NAME_TAG, "<#38BDF8>&lDisplay Name", List.of(
                    "&7Preview: &r" + ColorUtil.colorize(item.getDisplayName()),
                    "&7Raw: &f" + rawNameEscaped,
                    "&f",
                    "<#FCD34D>&l▶ Left-Click: &7Edit Name in Chat",
                    "<#EF4444>&l▶ Right-Click: &7Reset to Material Name"
            )));

            // Star Tier Rating (Slot 6)
            gui.setItem(6, createGuiItem(Material.GOLD_NUGGET, "<#FBBF24>&lStars: &e" + (item.getStars() > 0 ? "★".repeat(item.getStars()) : "&7None"), List.of(
                    "&7Current Stars: &e" + item.getStars() + " / 5",
                    "&f",
                    "<#FCD34D>&l▶ Left-Click: &7Add Star",
                    "<#38BDF8>&l▶ Right-Click: &7Reset to 0"
            )));

            // Category Picker (Slot 11)
            gui.setItem(11, createGuiItem(Material.COMPASS, "<#38BDF8>&lCategory: &f" + item.getCategory().getDisplayName(), List.of(
                    "&7Current: &f" + item.getCategory().name(),
                    "&f",
                    "<#FCD34D>&l▶ Left-Click: &7Cycle Next",
                    "<#38BDF8>&l▶ Right-Click: &7Cycle Previous"
            )));

            // Material Replacer (Slot 12)
            Material iconMat = (item.getMaterial() != null && item.getMaterial().isItem() && !item.getMaterial().isAir())
                    ? item.getMaterial()
                    : Material.STONE;
            gui.setItem(12, createGuiItem(iconMat, "<#34D399>&lMaterial: &f" + item.getMaterial().name(), List.of(
                    "&7Replaces the underlying item material.",
                    "&f",
                    "<#10B981>&l▶ Drop Item on Cursor: &7Copy Material",
                    "<#FCD34D>&l▶ Left-Click: &7Type Material in Chat"
            )));

            // Head Texture Replacer (Slot 13)
            String tex = item.getHeadTexture();
            boolean hasTex = tex != null && !tex.isEmpty();
            ItemStack headBtn = hasTex ? HeadUtil.getCustomHead(tex) : new ItemStack(Material.PLAYER_HEAD);
            List<String> headLore = new ArrayList<>();
            headLore.add("&7Status: " + (hasTex ? "&aCustom Texture Set" : "&7None (Default)"));
            if (hasTex) {
                String shortTex = tex.length() > 32 ? tex.substring(0, 32) + "..." : tex;
                headLore.add("&7Value: &8" + shortTex);
            }
            if (item.getMaterial() != Material.PLAYER_HEAD) {
                headLore.add("&e⚠ Material is " + item.getMaterial().name() + " (setting texture switches to PLAYER_HEAD)");
            }
            headLore.add("&f");
            headLore.add("<#10B981>&l▶ Drop Player Head: &7Copy Head Texture");
            headLore.add("<#FCD34D>&l▶ Left-Click: &7Paste Base64 or URL in Chat");
            headLore.add("<#EF4444>&l▶ Right-Click: &7Clear Head Texture");
            applyButtonMeta(headBtn, "<#A855F7>&lHead Texture Value", headLore);
            gui.setItem(13, headBtn);

            // CustomModelData (Slot 14)
            Integer cmd = item.getCustomModelData();
            gui.setItem(14, createGuiItem(Material.PAINTING, "<#F59E0B>&lCustomModelData: " + (cmd != null ? "&f" + cmd : "&7None"), List.of(
                    "&7Resource pack / ItemsAdder model override ID.",
                    "&f",
                    "<#FCD34D>&l▶ Left-Click: &7Type Number in Chat",
                    "<#38BDF8>&l▶ Shift-Left / Right: &b+1 &7/ &6-1",
                    "<#EF4444>&l▶ Right-Click: &7Clear Model Data"
            )));

            // Equipment Slot (Slot 15)
            String eqSlot = item.getEquipmentSlot();
            gui.setItem(15, createGuiItem(Material.ARMOR_STAND, "<#38BDF8>&lEquipment Slot: &f" + (eqSlot != null ? eqSlot : "&7None"), List.of(
                    "&7Sets equip slot & accessory tag",
                    "&7(HEAD..MAINHAND, KEYSTONE, AMULET, CLOAK, GLOVES).",
                    "&f",
                    "<#FCD34D>&l▶ Left-Click: &7Cycle Next",
                    "<#38BDF8>&l▶ Right-Click: &7Cycle Previous"
            )));

            // ExecutableItems Link (Slot 16)
            String eiId = item.getExecutableItemId();
            String eiStatus;
            if (eiId == null || eiId.isBlank()) {
                eiStatus = "&7Unlinked";
            } else if (!ExecutableItemsHook.isAvailable()) {
                eiStatus = "&e" + eiId + " &8(EI Inactive)";
            } else if (ExecutableItemsHook.buildExecutableItem(eiId, 1) != null) {
                eiStatus = "&a" + eiId + " &8(Active Link)";
            } else {
                eiStatus = "&c" + eiId + " &8(Not Found in EI!)";
            }
            gui.setItem(16, createGuiItem(Material.COMMAND_BLOCK, "<#F97316>&lExecutableItems Link", List.of(
                    "&7Current EI ID: " + eiStatus,
                    "&7Linked items inherit live EI activators.",
                    "&f",
                    "<#FCD34D>&l▶ Left-Click: &7Set EI ID in Chat",
                    "<#EF4444>&l▶ Right-Click: &7Unlink EI ID"
            )));

            // MyFurniture / ItemsAdder 3D Model Picker (Slot 19)
            String activeModel = item.getItemModel();
            String activeIa = item.getItemsAdderId();
            gui.setItem(19, createGuiItem(Material.ITEM_FRAME, "<#EC4899>&l3D Model: "
                    + (activeModel != null ? "&b" + activeModel : (activeIa != null ? "&e" + activeIa : "&7None")), List.of(
                    "&7Assigns a MyFurniture (itemModel) or",
                    "&7ItemsAdder CustomStack model override.",
                    "&7• itemModel: " + (activeModel != null ? "&b" + activeModel : "&8None"),
                    "&7• ItemsAdder: " + (activeIa != null ? "&e" + activeIa : "&8None"),
                    "&f",
                    "<#FCD34D>&l▶ Left-Click: &7Browse MyFurniture / IA Models",
                    "<#10B981>&l▶ Drop Item on Cursor: &7Copy Model / IA ID",
                    "<#38BDF8>&l▶ Shift-Left-Click: &7Type Model Key in Chat",
                    "<#EF4444>&l▶ Right-Click: &7Clear Model Override"
            )));

            // Manage Stats Button (Slot 20)
            List<String> statLore = new ArrayList<>();
            int activeStatCount = 0;
            for (ItemStat st : ItemStat.values()) {
                double val = item.getStat(st);
                if (val > 0.0) {
                    activeStatCount++;
                    statLore.add("  " + st.getColor() + st.getIcon() + " " + st.getDisplayName() + "&8: "
                            + st.getColor() + TooltipRenderer.formatStatValue(st, val));
                }
            }
            if (activeStatCount == 0) {
                statLore.add("&7No active stats configured.");
            }
            statLore.add("&f");
            statLore.add("&7Configure all &f16 Dragoncote Stats &7across");
            statLore.add("&cOffense&7, &9Defense&7, and &bUtility &7tabs.");
            statLore.add("&f");
            statLore.add("<#FCD34D>&l▶ Click to Open Stat Matrix");
            gui.setItem(20, createGuiItem(Material.ENCHANTING_TABLE, "<#38BDF8>&l⚔ Manage Stats &8(&f" + activeStatCount + " Active&8)", statLore));

            // Manage Custom Lore & Abilities (Slot 22)
            List<String> loreBtnDesc = new ArrayList<>();
            List<String> customLines = item.getCustomLore();
            loreBtnDesc.add("&7Configured Lines: &f" + customLines.size());
            if (customLines.isEmpty()) {
                loreBtnDesc.add("&8No custom lore lines.");
            } else {
                int previewLimit = Math.min(4, customLines.size());
                for (int i = 0; i < previewLimit; i++) {
                    String preview = ColorUtil.colorize(customLines.get(i));
                    if (ChatColor.stripColor(preview).trim().isEmpty()) {
                        loreBtnDesc.add("  &8#" + (i + 1) + " [Spacer]");
                    } else {
                        loreBtnDesc.add("  &8#" + (i + 1) + " &r" + preview);
                    }
                }
                if (customLines.size() > previewLimit) {
                    loreBtnDesc.add("  &8... and " + (customLines.size() - previewLimit) + " more");
                }
            }
            loreBtnDesc.add("&f");
            loreBtnDesc.add("<#FCD34D>&l▶ Click to Edit Custom Lore Lines");
            gui.setItem(22, createGuiItem(Material.WRITABLE_BOOK, "<#FBBF24>&l✎ Manage Custom Lore & Abilities", loreBtnDesc));

            // Manage Perks & Set Bonus (Slot 24)
            List<String> perkBtnDesc = new ArrayList<>();
            perkBtnDesc.add("&7Item Perks: &a" + item.getPerks().size());
            perkBtnDesc.add("&7Set ID: " + (item.getSetId() != null ? "&f" + item.getSetId() : "&8None"));
            if (item.getSetBonus() != null) {
                perkBtnDesc.add("&7Set Bonus: &6" + item.getSetBonus().setName() + " &8(" + item.getSetBonus().requiredPieces() + " pcs, " + item.getSetBonus().perks().size() + " perks)");
            } else {
                perkBtnDesc.add("&7Set Bonus: &8None");
            }
            perkBtnDesc.add("&f");
            perkBtnDesc.add("<#FCD34D>&l▶ Click to Edit Perks & Set Bonus");
            gui.setItem(24, createGuiItem(Material.EMERALD, "<#10B981>&l✦ Manage Perks & Set Bonus", perkBtnDesc));

            // Sockets Row with Slot Capacity (Slots 29, 30, 32, 33)
            renderSocketButton(gui, 29, ScrollType.COSMETIC, "<#B996E2>&lCosmetic Socket", Material.AMETHYST_SHARD, item);
            renderSocketButton(gui, 30, ScrollType.COMBAT, "<#EF4444>&lCombat Socket", Material.BLAZE_POWDER, item);
            renderSocketButton(gui, 32, ScrollType.KEYSTONE, "<#06B6D4>&lKeystone Socket", Material.PRISMARINE_SHARD, item);
            renderSocketButton(gui, 33, ScrollType.MASTERY, "<#10B981>&lMastery Socket", Material.EXPERIENCE_BOTTLE, item);

            // Drop Full Template Updater (Slot 46)
            gui.setItem(46, createGuiItem(Material.ANVIL, "<#38BDF8>&lDROP FULL TEMPLATE", List.of(
                    "&7Drag & drop a complete item here on cursor",
                    "&7to overwrite template, material, head, CMD & lore.",
                    "&f",
                    "&8Bumps version and live-syncs server-wide!"
            )));

            // Delete Button (Slot 48)
            gui.setItem(48, createGuiItem(Material.TNT, "<#EF4444>&lDELETE ITEM", List.of(
                    "&7Permanently deletes this item from",
                    "&7the registry and disk file.",
                    "&f",
                    "<#EF4444>&l▶ Click to Open Confirmation Menu"
            )));

            // Copy / Duplicate Button (Slot 50)
            gui.setItem(50, createGuiItem(Material.BOOK, "<#A855F7>&lCOPY / DUPLICATE ITEM", List.of(
                    "&7Creates an exact cloned copy of this item.",
                    "&f",
                    "<#FCD34D>&l▶ Click to Duplicate Item"
            )));
        }

        // Give Button (Slot 47)
        gui.setItem(47, createGuiItem(Material.CHEST, "<#38BDF8>&lGIVE TO INVENTORY", List.of(
                "&7Receive a copy of this item directly.",
                "&f",
                "<#FCD34D>&l▶ Left-Click: &7Give 1x",
                "<#38BDF8>&l▶ Shift-Click: &7Give 64x (if stackable)"
        )));

        // Save & Push Global Sync (Slot 49)
        gui.setItem(49, createGuiItem(Material.EMERALD_BLOCK, "<#10B981>&lSAVE & PUSH GLOBAL SYNC", List.of(
                "&7Saves changes to disk.",
                "&7Bumps item version to &b" + (item.getVersion() + 1) + "&7.",
                "&7Automatically updates every matching item in",
                "&7player inventories across the server!",
                "&f",
                "<#FCD34D>&l▶ Click to Save & Broadcast Sync"
        )));

        // Global Tracker & Dupe Inspection (Slot 51)
        gui.setItem(51, createGuiItem(Material.SPYGLASS, "<#06B6D4>&lTRACK ITEM LOCATIONS & DUPES", List.of(
                "&7Inspect everywhere this item exists:",
                "&7• Online/Offline Player Inventories",
                "&7• World Storage Chests & Shulkers",
                "&7• PlayerVaults",
                "&f",
                "<#06B6D4>&l▶ Click to Open Global Tracker"
        )));

        // Back button (Slot 45)
        gui.setItem(45, HeadUtil.createBackButton("<#E2E8F0>&l◀ Back to " + item.getCategory().getDisplayName(),
                List.of("&7Return to " + item.getCategory().getDisplayName() + " list")));
    }

    private void renderSocketButton(Inventory gui, int slot, ScrollType type, String title, Material mat, DCEItem item) {
        boolean active = item.allowsSocket(type);
        int cap = item.getSocketCapacity(type);
        gui.setItem(slot, createGuiItem(mat, title, List.of(
                "&7Status: " + (active ? "&a&lENABLED &8(&f" + cap + " Slot" + (cap == 1 ? "" : "s") + "&8)" : "&c&lDISABLED"),
                "&f",
                "<#10B981>&l▶ Left-Click: &a+1 Slot &7(Enable / up to 5)",
                "<#EF4444>&l▶ Right-Click: &c-1 Slot &7(0 = Disable)",
                "<#94A3B8>&l▶ Drop (Q): &7Disable Socket"
        )));
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) return;

        int slot = event.getRawSlot();
        int topSize = event.getView().getTopInventory().getSize();
        if (slot >= topSize || slot < 0) {
            return;
        }

        event.setCancelled(true);
        DCEItem item = holder.getItem();
        boolean isCosmetic = item.getCategory() == ItemCategory.COSMETIC_SCROLL || item.getCategory() == ItemCategory.COSMETIC;

        if (slot == 10) { // Rarity
            ItemRarity[] rarities = ItemRarity.values();
            int curIdx = item.getRarity().ordinal();
            curIdx = event.isRightClick()
                    ? (curIdx - 1 + rarities.length) % rarities.length
                    : (curIdx + 1) % rarities.length;
            item.setRarity(rarities[curIdx]);

            if (isCosmetic) {
                var tm = DCCosmetics.getInstance().getTemplateRegistry();
                var temp = tm != null ? tm.getTemplate(item.getId()) : null;
                if (temp != null) {
                    temp.setRarity(rarities[curIdx].name().toLowerCase());
                    java.io.File file = tm.getTemplateFile(item.getId());
                    if (file != null && file.exists()) {
                        try {
                            org.bukkit.configuration.file.YamlConfiguration cfg = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file);
                            cfg.set("rarity", rarities[curIdx].name().toLowerCase());
                            cfg.save(file);
                        } catch (Exception ex) {
                            DCCosmetics.getInstance().getLogger().warning("Failed to save cosmetic rarity: " + ex.getMessage());
                        }
                    }
                }
                ItemStack newScroll = DCCosmetics.getInstance().createScroll(item.getId(), null);
                item.setTemplate(newScroll);
            }

            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            refreshGUI(event.getInventory(), item);
            return;
        }

        if (slot == 45) { // Back
            openSessions.remove(player.getUniqueId());
            var mod = DCCosmetics.getInstance().getItemModule();
            if (mod != null && mod.getItemBrowserGUI() != null) {
                mod.getItemBrowserGUI().openItems(player, item.getCategory(), item.getRarity(), 0);
            } else {
                new ItemBrowserGUI(itemRegistry, this).open(player);
            }
            return;
        }

        if (slot == 47) { // Give
            int qty = event.isShiftClick() && itemRegistry.isStackableItem(itemRegistry.createItemStack(item.getId(), 1)) ? 64 : 1;
            ItemStack toGive = itemRegistry.createItemStack(item.getId(), qty);
            player.getInventory().addItem(toGive).values().forEach(drop ->
                    player.getWorld().dropItemNaturally(player.getLocation(), drop));
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.4f);
            DCMessage.sendGeneral(player, "Delivered &#FFFFFF" + qty + "x " + item.getDisplayName() + "&#0CBF93!");
            return;
        }

        if (slot == 49) { // SAVE & PUSH GLOBAL SYNC
            int updatedTotal = saveAndSyncGlobal(item);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
            DCMessage.sendGeneral(player, "Saved & pushed global update for &#FCD34D" + item.getId() + " &8(v" + item.getVersion() + ")!");
            if (updatedTotal > 0) {
                DCMessage.sendInfo(player, "Updated &#38BDF8" + updatedTotal + " &#BAE6FDactive items held by players.");
            }
            refreshGUI(event.getInventory(), item);
            return;
        }

        if (slot == 51) { // Global Tracker
            openSessions.remove(player.getUniqueId());
            var mod = DCCosmetics.getInstance().getItemModule();
            if (mod != null && mod.getItemTrackerManager() != null) {
                new dc.dcessentials.modules.items.tracker.ItemTrackerGUI(mod.getItemTrackerManager(), itemRegistry)
                        .open(player, item.getId(), 0, dc.dcessentials.modules.items.tracker.ItemTrackerManager.SortMode.MOST_AMOUNT);
            }
            return;
        }

        if (isCosmetic) {
            return;
        }

        if (slot == 2) { // Display Name
            if (event.isRightClick()) {
                item.setDisplayName(formatMaterialName(item.getMaterial()));
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                refreshGUI(event.getInventory(), item);
                return;
            }
            promptChat(player,
                    "Edit Display Name (" + item.getId() + ")",
                    item.getDisplayName(),
                    "Supports &#RRGGBB and & color codes",
                    raw -> {
                        String trimmed = raw.trim();
                        if (!trimmed.isEmpty()) {
                            item.setDisplayName(trimmed);
                        }
                        open(player, item);
                    },
                    () -> open(player, item));
        } else if (slot == 6) { // Stars
            if (event.isRightClick()) {
                item.setStars(0);
            } else {
                item.setStars((item.getStars() + 1) % 6);
            }
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.4f);
            refreshGUI(event.getInventory(), item);
        } else if (slot == 11) { // Category
            ItemCategory[] cats = ItemCategory.values();
            int curIdx = event.isRightClick()
                    ? (item.getCategory().ordinal() - 1 + cats.length) % cats.length
                    : (item.getCategory().ordinal() + 1) % cats.length;
            item.setCategory(cats[curIdx]);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            refreshGUI(event.getInventory(), item);
        } else if (slot == 12) { // Material Replace
            ItemStack cursor = event.getCursor();
            if (cursor != null && !cursor.getType().isAir()) {
                applyMaterial(player, item, cursor.getType());
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.3f);
                refreshGUI(event.getInventory(), item);
                return;
            }
            promptChat(player,
                    "Replace Item Material (" + item.getId() + ")",
                    item.getMaterial().name(),
                    "Type any valid item material, e.g. NETHERITE_SWORD or PLAYER_HEAD",
                    raw -> {
                        String clean = raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
                        Material matched = Material.matchMaterial(clean);
                        if (matched == null || !matched.isItem() || matched.isAir()) {
                            DCMessage.sendError(player, "Unknown or non-item material: &#FFFFFF" + raw.trim());
                        } else {
                            applyMaterial(player, item, matched);
                            DCMessage.sendGeneral(player, "Updated material of &#FCD34D" + item.getId() + " &#0CBF93to &#FFFFFF" + matched.name() + "&#0CBF93.");
                        }
                        open(player, item);
                    },
                    () -> open(player, item));
        } else if (slot == 13) { // Head Texture Replace
            if (event.isRightClick()) {
                item.setHeadTexture(null);
                player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.7f, 1.2f);
                DCMessage.sendInfo(player, "Cleared head texture for &#FFFFFF" + item.getId() + "&#BAE6FD.");
                refreshGUI(event.getInventory(), item);
                return;
            }
            ItemStack cursor = event.getCursor();
            if (cursor != null && !cursor.getType().isAir()) {
                String extracted = extractHeadTexture(cursor);
                if (extracted == null) {
                    DCMessage.sendError(player, "Dropped item is not a Player Head with a custom texture!");
                    return;
                }
                applyHeadTexture(player, item, extracted);
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.4f);
                refreshGUI(event.getInventory(), item);
                return;
            }
            promptChat(player,
                    "Set Head Texture (" + item.getId() + ")",
                    item.getHeadTexture() != null ? "(custom texture set)" : "None",
                    "Paste Base64 (eyJ...), basehead-..., textures.minecraft.net URL, or texture hash",
                    raw -> {
                        String resolved = resolveHeadTextureInput(raw);
                        if (resolved == null) {
                            DCMessage.sendError(player, "Invalid head texture input.");
                        } else {
                            applyHeadTexture(player, item, resolved);
                        }
                        open(player, item);
                    },
                    () -> open(player, item));
        } else if (slot == 14) { // CustomModelData
            if (event.isRightClick() && !event.isShiftClick()) {
                item.setCustomModelData(null);
                player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.7f, 1.2f);
                refreshGUI(event.getInventory(), item);
                return;
            }
            if (event.isShiftClick()) {
                int cur = item.getCustomModelData() != null ? item.getCustomModelData() : 0;
                int next = event.isRightClick() ? Math.max(0, cur - 1) : cur + 1;
                item.setCustomModelData(next);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.3f);
                refreshGUI(event.getInventory(), item);
                return;
            }
            promptChat(player,
                    "Set CustomModelData (" + item.getId() + ")",
                    item.getCustomModelData() != null ? String.valueOf(item.getCustomModelData()) : "None",
                    "Enter an integer (e.g. 10042) or 'clear'",
                    raw -> {
                        String t = raw.trim();
                        if (t.equalsIgnoreCase("clear") || t.equalsIgnoreCase("none")) {
                            item.setCustomModelData(null);
                        } else {
                            try {
                                item.setCustomModelData(Integer.parseInt(t));
                            } catch (NumberFormatException ex) {
                                DCMessage.sendError(player, "Invalid integer: &#FFFFFF" + t);
                            }
                        }
                        open(player, item);
                    },
                    () -> open(player, item));
        } else if (slot == 15) { // Equipment Slot
            int idx = findEquipmentSlotIndex(item.getEquipmentSlot());
            int nextIdx = event.isRightClick()
                    ? (idx - 1 + EQUIPMENT_SLOTS.size()) % EQUIPMENT_SLOTS.size()
                    : (idx + 1) % EQUIPMENT_SLOTS.size();
            item.setEquipmentSlot(EQUIPMENT_SLOTS.get(nextIdx));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            refreshGUI(event.getInventory(), item);
        } else if (slot == 16) { // ExecutableItems Link
            if (event.isRightClick()) {
                item.setExecutableItemId(null);
                player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.7f, 1.2f);
                DCMessage.sendInfo(player, "Unlinked ExecutableItems ID from &#FFFFFF" + item.getId() + "&#BAE6FD.");
                refreshGUI(event.getInventory(), item);
                return;
            }
            promptChat(player,
                    "Set ExecutableItems Link (" + item.getId() + ")",
                    item.getExecutableItemId(),
                    "Enter EI item ID (or 'clear' to unlink)",
                    raw -> {
                        String t = raw.trim();
                        if (t.equalsIgnoreCase("clear") || t.equalsIgnoreCase("none")) {
                            item.setExecutableItemId(null);
                        } else if (!t.isEmpty()) {
                            item.setExecutableItemId(t);
                            if (ExecutableItemsHook.isAvailable() && ExecutableItemsHook.buildExecutableItem(t, 1) == null) {
                                DCMessage.sendWarning(player, "Linked EI ID &#FFFFFF" + t + "&#FDE047, note: not currently found in ExecutableItems.");
                            } else {
                                DCMessage.sendGeneral(player, "Linked EI ID &#FFFFFF" + t + "&#0CBF93.");
                            }
                        }
                        open(player, item);
                    },
                    () -> open(player, item));
        } else if (slot == 19) { // MyFurniture / ItemsAdder Model Picker
            if (event.isRightClick() && !event.isShiftClick()) {
                item.setItemModel(null);
                item.setItemsAdderId(null);
                player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.7f, 1.2f);
                DCMessage.sendInfo(player, "Cleared 3D model override from &#FFFFFF" + item.getId() + "&#BAE6FD.");
                refreshGUI(event.getInventory(), item);
                return;
            }
            ItemStack cursor = event.getCursor();
            if (cursor != null && !cursor.getType().isAir()) {
                applyModelFromCursor(player, item, cursor);
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.35f);
                refreshGUI(event.getInventory(), item);
                return;
            }
            if (event.isShiftClick()) {
                promptChat(player,
                        "Set 3D Model / ItemsAdder ID (" + item.getId() + ")",
                        item.getItemModel() != null ? item.getItemModel() : item.getItemsAdderId(),
                        "Enter e.g. myfurniture:nightclub_ball_discotect, elitecreatures:nightclub_light, or 'clear'",
                        raw -> {
                            String t = raw.trim();
                            if (t.equalsIgnoreCase("clear") || t.equalsIgnoreCase("none")) {
                                item.setItemModel(null);
                                item.setItemsAdderId(null);
                            } else if (!t.isEmpty()) {
                                ItemStack ia = dc.dcessentials.modules.guilds.service.BastionManager.resolveItemsAdderStackStatic(t, 1);
                                if (ia != null && !ia.getType().isAir()) {
                                    item.setItemsAdderId(t);
                                    item.setMaterial(ia.getType());
                                    if (ia.hasItemMeta()) {
                                        ItemMeta m = ia.getItemMeta();
                                        if (m.hasCustomModelData()) item.setCustomModelData(m.getCustomModelData());
                                        if (m.hasItemModel() && m.getItemModel() != null) item.setItemModel(m.getItemModel().toString());
                                    }
                                    DCMessage.sendGeneral(player, "Linked ItemsAdder model &#FFFFFF" + t + "&#0CBF93.");
                                } else {
                                    org.bukkit.NamespacedKey nk = org.bukkit.NamespacedKey.fromString(t);
                                    if (nk == null) {
                                        DCMessage.sendError(player, "Invalid namespaced model key: &#FFFFFF" + t);
                                    } else {
                                        item.setItemsAdderId(null);
                                        item.setItemModel(nk.toString());
                                        DCMessage.sendGeneral(player, "Applied itemModel &#FFFFFF" + nk + "&#0CBF93.");
                                    }
                                }
                            }
                            open(player, item);
                        },
                        () -> open(player, item));
                return;
            }
            modelPickerGUI.open(player, item, 0, ItemModelPickerGUI.FilterMode.CLUB_CASINO);
        } else if (slot == 20) { // Stats Matrix
            statEditorMenu.open(player, item, StatCategory.OFFENSE);
        } else if (slot == 22) { // Custom Lore Editor
            loreEditorMenu.open(player, item, 0);
        } else if (slot == 24) { // Perks & Set Bonus Editor
            perkSetEditorMenu.open(player, item);
        } else if (slot == 29) {
            adjustSocket(player, event, item, ScrollType.COSMETIC);
        } else if (slot == 30) {
            adjustSocket(player, event, item, ScrollType.COMBAT);
        } else if (slot == 32) {
            adjustSocket(player, event, item, ScrollType.KEYSTONE);
        } else if (slot == 33) {
            adjustSocket(player, event, item, ScrollType.MASTERY);
        } else if (slot == 46) { // Drop Full Template Updater
            ItemStack cursor = event.getCursor();
            if (cursor != null && !cursor.getType().isAir()) {
                item.setTemplate(cursor.clone());
                item.setMaterial(cursor.getType());
                if (cursor.getType() == Material.PLAYER_HEAD) {
                    String tex = extractHeadTexture(cursor);
                    item.setHeadTexture(tex);
                } else {
                    item.setHeadTexture(null);
                }
                if (cursor.hasItemMeta()) {
                    ItemMeta cm = cursor.getItemMeta();
                    if (cm.hasCustomModelData()) {
                        item.setCustomModelData(cm.getCustomModelData());
                    }
                    if (cm.hasLore() && cm.getLore() != null) {
                        List<String> rawLore = cm.getLore();
                        List<String> preserved = new ArrayList<>();
                        for (String l : rawLore) {
                            String stripped = ChatColor.stripColor(l).trim();
                            if (stripped.startsWith(":") && stripped.endsWith(":")) continue;
                            if (stripped.contains("component(s)")) continue;
                            if (stripped.startsWith("minecraft:")) continue;
                            preserved.add(l);
                        }
                        if (!preserved.isEmpty()) {
                            item.setCustomLore(preserved);
                        }
                    }
                }
                saveAndSyncGlobal(item);
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0f, 1.4f);
                DCMessage.sendGeneral(player, "Updated master template for &#FCD34D" + item.getId() + " &8(v" + item.getVersion() + ") &aand live-synced!");
                refreshGUI(event.getInventory(), item);
            } else {
                DCMessage.sendWarning(player, "Please hold an item on your cursor and click this slot to overwrite template!");
            }
        } else if (slot == 48) { // Delete
            openSessions.remove(player.getUniqueId());
            new ItemDeleteConfirmGUI(item, itemRegistry).open(player);
        } else if (slot == 50) { // Copy / Duplicate
            DCEItem copied = itemRegistry.copyItem(item, null);
            openSessions.put(player.getUniqueId(), copied);
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.4f);
            DCMessage.sendGeneral(player, "Duplicated item into &#FCD34D" + copied.getId() + "&#0CBF93!");
            open(player, copied);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        ChatPrompt prompt = pendingPrompts.remove(player.getUniqueId());
        if (prompt == null) return;

        event.setCancelled(true);
        String msg = event.getMessage();
        if (msg.trim().equalsIgnoreCase("cancel")) {
            Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
                DCMessage.sendInfo(player, "Input cancelled.");
                if (prompt.onCancel() != null) prompt.onCancel().run();
            });
            return;
        }

        Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> prompt.onInput().accept(msg));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingPrompts.remove(event.getPlayer().getUniqueId());
        openSessions.remove(event.getPlayer().getUniqueId());
    }

    private void adjustSocket(Player player, InventoryClickEvent event, DCEItem item, ScrollType type) {
        ClickType click = event.getClick();
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP || click == ClickType.MIDDLE) {
            item.removeAllowedSocket(type);
        } else {
            int cur = item.getSocketCapacity(type);
            if (event.isRightClick()) {
                item.setSocketCapacity(type, Math.max(0, cur - 1));
            } else {
                item.setSocketCapacity(type, Math.min(5, cur + 1));
            }
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
        refreshGUI(event.getInventory(), item);
    }

    private void applyMaterial(Player player, DCEItem item, Material newMat) {
        item.setMaterial(newMat);
        if (item.getTemplate() != null) {
            ItemStack updatedTpl = item.getTemplate().clone();
            updatedTpl.setType(newMat);
            item.setTemplate(updatedTpl);
        }
        if (newMat != Material.PLAYER_HEAD && item.getHeadTexture() != null) {
            item.setHeadTexture(null);
            DCMessage.sendInfo(player, "Cleared old head texture since material changed to &#FFFFFF" + newMat.name() + "&#BAE6FD.");
        }
    }

    private void applyHeadTexture(Player player, DCEItem item, String base64) {
        item.setHeadTexture(base64);
        if (item.getMaterial() != Material.PLAYER_HEAD) {
            item.setMaterial(Material.PLAYER_HEAD);
            DCMessage.sendInfo(player, "Switched material to &#FFFFFFPLAYER_HEAD &#BAE6FDfor custom head texture.");
        }
        ItemStack freshHead = HeadUtil.getCustomHead(base64);
        if (item.getTemplate() != null) {
            ItemStack tplCopy = item.getTemplate().clone();
            if (tplCopy.getType() != Material.PLAYER_HEAD) {
                tplCopy.setType(Material.PLAYER_HEAD);
            }
            if (freshHead.getItemMeta() instanceof SkullMeta freshSkull
                    && tplCopy.getItemMeta() instanceof SkullMeta tplSkull) {
                tplSkull.setOwnerProfile(freshSkull.getOwnerProfile());
                tplCopy.setItemMeta(tplSkull);
                item.setTemplate(tplCopy);
            } else {
                item.setTemplate(freshHead);
            }
        } else {
            item.setTemplate(freshHead);
        }
        DCMessage.sendGeneral(player, "Applied custom head texture to &#FCD34D" + item.getId() + "&#0CBF93.");
    }

    private void applyModelFromCursor(Player player, DCEItem item, ItemStack cursor) {
        item.setMaterial(cursor.getType());
        if (Bukkit.getPluginManager().getPlugin("ItemsAdder") != null) {
            try {
                Class<?> csCls = Class.forName("dev.lone.itemsadder.api.CustomStack");
                Object inst = csCls.getMethod("byItemStack", ItemStack.class).invoke(null, cursor);
                if (inst != null) {
                    String iaId = String.valueOf(csCls.getMethod("getNamespacedID").invoke(inst));
                    item.setItemsAdderId(iaId);
                } else {
                    item.setItemsAdderId(null);
                }
            } catch (Throwable ignored) {}
        }
        if (cursor.hasItemMeta()) {
            ItemMeta m = cursor.getItemMeta();
            if (m.hasCustomModelData()) item.setCustomModelData(m.getCustomModelData());
            if (m.hasItemModel() && m.getItemModel() != null) {
                item.setItemModel(m.getItemModel().toString());
            }
        }
        DCMessage.sendGeneral(player, "Copied 3D model from cursor item onto &#FCD34D" + item.getId() + "&#0CBF93.");
    }

    private static String extractHeadTexture(ItemStack stack) {
        if (stack == null || stack.getType() != Material.PLAYER_HEAD || !stack.hasItemMeta()) return null;
        if (stack.getItemMeta() instanceof SkullMeta skull && skull.getPlayerProfile() != null) {
            for (ProfileProperty prop : skull.getPlayerProfile().getProperties()) {
                if ("textures".equals(prop.getName()) && prop.getValue() != null && !prop.getValue().isEmpty()) {
                    return prop.getValue();
                }
            }
        }
        return null;
    }

    private static String resolveHeadTextureInput(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        if (s.startsWith("head;")) s = s.substring(5).trim();
        else if (s.startsWith("basehead-")) s = s.substring(9).trim();

        Matcher urlMatcher = TEX_URL_PATTERN.matcher(s);
        if (urlMatcher.find()) {
            String hash = urlMatcher.group(1);
            String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + hash + "\"}}}";
            return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        }
        if (HEX_HASH_PATTERN.matcher(s).matches()) {
            String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + s + "\"}}}";
            return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(s);
            if (decoded.length > 0) return s;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        return null;
    }

    private static int findEquipmentSlotIndex(String current) {
        if (current == null || current.isBlank()) return 0;
        String upper = current.trim().toUpperCase(Locale.ROOT);
        for (int i = 1; i < EQUIPMENT_SLOTS.size(); i++) {
            if (EQUIPMENT_SLOTS.get(i).equals(upper)) return i;
        }
        return 0;
    }

    private static String formatMaterialName(Material mat) {
        if (mat == null) return "Item";
        String[] parts = mat.name().split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1).toLowerCase(Locale.ROOT)).append(" ");
        }
        return sb.toString().trim();
    }

    public ItemStack createGuiItem(Material mat, String name, List<String> lore) {
        Material safeMat = (mat != null && mat.isItem() && !mat.isAir()) ? mat : Material.STONE;
        ItemStack item = new ItemStack(safeMat);
        return applyButtonMeta(item, name, lore);
    }

    private ItemStack applyButtonMeta(ItemStack item, String name, List<String> lore) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (name != null) meta.setDisplayName(ColorUtil.colorize(name));
            if (lore != null) {
                List<String> colored = new ArrayList<>();
                for (String l : lore) colored.add(ColorUtil.colorize(l));
                meta.setLore(colored);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
