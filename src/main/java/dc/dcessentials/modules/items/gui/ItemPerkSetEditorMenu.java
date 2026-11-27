package dc.dcessentials.modules.items.gui;

import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemPerk;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.model.ItemSetBonus;
import dc.dcessentials.modules.pets.model.PetPerkEffectType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * Interactive editor for {@link DCEItem} passive perks, armor set IDs, and full-set bonuses.
 */
public class ItemPerkSetEditorMenu implements Listener {

    private static final int[] ITEM_PERK_SLOTS = {19, 20, 21, 22, 23, 24, 25};
    private static final int[] SET_PERK_SLOTS = {28, 29, 30, 31, 32, 33, 34};
    private static final int[] PICKER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    public enum ViewMode { MAIN, DETAIL, EFFECT_PICKER }
    public enum TargetList { ITEM_PERK, SET_PERK }

    private final ItemRegistry itemRegistry;
    private final ItemEditorGUI parentEditor;

    public static final class Holder implements DceGui {
        private final DCEItem item;
        private ViewMode mode = ViewMode.MAIN;
        private TargetList targetList = TargetList.ITEM_PERK;
        private int editIndex = -1; // -1 when adding new perk via EFFECT_PICKER
        private int pickerPage = 0;
        private Inventory inventory;

        private final Map<Integer, Integer> itemPerkSlotMap = new HashMap<>();
        private final Map<Integer, Integer> setPerkSlotMap = new HashMap<>();
        private final Map<Integer, PetPerkEffectType> pickerSlotMap = new HashMap<>();

        public Holder(DCEItem item) {
            this.item = item;
        }

        public DCEItem getItem() { return item; }
        public ViewMode getMode() { return mode; }
        public void setMode(ViewMode mode) { this.mode = mode; }
        public TargetList getTargetList() { return targetList; }
        public void setTargetList(TargetList targetList) { this.targetList = targetList; }
        public int getEditIndex() { return editIndex; }
        public void setEditIndex(int editIndex) { this.editIndex = editIndex; }
        public int getPickerPage() { return pickerPage; }
        public void setPickerPage(int pickerPage) { this.pickerPage = Math.max(0, pickerPage); }
        public Map<Integer, Integer> getItemPerkSlotMap() { return itemPerkSlotMap; }
        public Map<Integer, Integer> getSetPerkSlotMap() { return setPerkSlotMap; }
        public Map<Integer, PetPerkEffectType> getPickerSlotMap() { return pickerSlotMap; }
        public void setInventory(Inventory inventory) { this.inventory = inventory; }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    public ItemPerkSetEditorMenu(ItemRegistry itemRegistry, ItemEditorGUI parentEditor) {
        this.itemRegistry = itemRegistry;
        this.parentEditor = parentEditor;
    }

    public void open(Player player, DCEItem item) {
        openWithState(player, item, ViewMode.MAIN, TargetList.ITEM_PERK, -1, 0);
    }

    public void openWithState(Player player, DCEItem item, ViewMode mode, TargetList targetList, int editIndex, int pickerPage) {
        Holder holder = new Holder(item);
        holder.setMode(mode);
        holder.setTargetList(targetList);
        holder.setEditIndex(editIndex);
        holder.setPickerPage(pickerPage);
        Inventory gui = Bukkit.createInventory(holder, 54,
                ColorUtil.colorize("<#1E293B>&lPerks & Sets | &r" + item.getRarity().getColor() + item.getId()));
        holder.setInventory(gui);
        refresh(holder);
        player.openInventory(gui);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.25f);
    }

    public void refresh(Holder holder) {
        Inventory gui = holder.getInventory();
        holder.getItemPerkSlotMap().clear();
        holder.getSetPerkSlotMap().clear();
        holder.getPickerSlotMap().clear();

        ItemStack border = parentEditor.createGuiItem(Material.GRAY_STAINED_GLASS_PANE, "&7", null);
        for (int i = 0; i < 54; i++) gui.setItem(i, border);

        switch (holder.getMode()) {
            case MAIN -> renderMain(holder, gui);
            case DETAIL -> renderDetail(holder, gui);
            case EFFECT_PICKER -> renderPicker(holder, gui);
        }
    }

    private void renderMain(Holder holder, Inventory gui) {
        DCEItem item = holder.getItem();
        ItemStack emptySlot = parentEditor.createGuiItem(Material.BLACK_STAINED_GLASS_PANE, "&8Empty Slot", null);
        for (int s : ITEM_PERK_SLOTS) gui.setItem(s, emptySlot);
        for (int s : SET_PERK_SLOTS) gui.setItem(s, emptySlot);

        gui.setItem(0, parentEditor.createGuiItem(Material.ARROW, "<#E2E8F0>&l◀ Back to Item Editor",
                List.of("&7Return to " + item.getDisplayName() + " &7editor")));
        gui.setItem(4, itemRegistry.createItemStack(item.getId(), 1));

        // Row 1: Set Configuration (10, 12, 14, 16)
        String setId = item.getSetId();
        ItemSetBonus bonus = item.getSetBonus();
        gui.setItem(10, parentEditor.createGuiItem(Material.NAME_TAG, "<#F59E0B>&lSet ID: " + (setId != null && !setId.isBlank() ? "&f" + setId : "&7None"), List.of(
                "&7Armor pieces sharing the same Set ID",
                "&7contribute toward Set Bonus piece count.",
                "&f",
                "<#FCD34D>&l▶ Left-Click: &7Set ID in chat",
                "<#EF4444>&l▶ Right-Click: &7Clear Set ID & Bonus"
        )));

        String setName = bonus != null ? bonus.setName() : "&7None";
        gui.setItem(12, parentEditor.createGuiItem(Material.GOLDEN_CHESTPLATE, "<#F59E0B>&lSet Bonus Name: &f" + setName, List.of(
                "&7Shown in the Full Set Bonus tooltip section.",
                "&f",
                "<#FCD34D>&l▶ Left-Click: &7Edit Set Name in chat"
        )));

        int reqPieces = bonus != null ? bonus.requiredPieces() : 4;
        gui.setItem(14, parentEditor.createGuiItem(Material.COMPARATOR, "<#F59E0B>&lRequired Set Pieces: &e" + reqPieces, List.of(
                "&7Number of equipped pieces needed",
                "&7to activate Full Set Bonus perks.",
                "&f",
                "<#10B981>&l▶ Left-Click: &a+1 Piece &7(max 6)",
                "<#EF4444>&l▶ Right-Click: &c-1 Piece &7(min 2)"
        )));

        gui.setItem(16, parentEditor.createGuiItem(Material.EMERALD_BLOCK, "<#10B981>&lSAVE & PUSH GLOBAL SYNC", List.of(
                "&7Saves perks & set bonuses and syncs v" + (item.getVersion() + 1),
                "&7to online player inventories.",
                "&f",
                "<#FCD34D>&l▶ Click to Save & Sync"
        )));

        // Row 2: Individual Item Perks (19..25 + Add at 26)
        List<ItemPerk> perks = item.getPerks();
        for (int i = 0; i < ITEM_PERK_SLOTS.length && i < perks.size(); i++) {
            int slot = ITEM_PERK_SLOTS[i];
            holder.getItemPerkSlotMap().put(slot, i);
            gui.setItem(slot, createPerkCard(perks.get(i), i, "<#10B981>Item Perk"));
        }
        gui.setItem(26, parentEditor.createGuiItem(Material.LIME_DYE, "<#10B981>&l+ Add Item Perk", List.of(
                "&7Passive perk always active when",
                "&7this item is worn or slotted.",
                "&f",
                "<#FCD34D>&l▶ Click to Pick Perk Effect"
        )));

        // Row 3: Set Bonus Perks (28..34 + Add at 35)
        List<ItemPerk> setPerks = bonus != null && bonus.perks() != null ? bonus.perks() : List.of();
        for (int i = 0; i < SET_PERK_SLOTS.length && i < setPerks.size(); i++) {
            int slot = SET_PERK_SLOTS[i];
            holder.getSetPerkSlotMap().put(slot, i);
            gui.setItem(slot, createPerkCard(setPerks.get(i), i, "<#F59E0B>Set Bonus Perk"));
        }
        gui.setItem(35, parentEditor.createGuiItem(Material.AMETHYST_SHARD, "<#F59E0B>&l+ Add Set Bonus Perk", List.of(
                "&7Perk unlocked when wearing " + reqPieces + " pieces",
                "&7of this set.",
                "&f",
                "<#FCD34D>&l▶ Click to Pick Set Perk Effect"
        )));

        gui.setItem(45, HeadUtil.createBackButton("<#E2E8F0>&l◀ Back to Item Editor", List.of("&7Return to main editor")));
    }

    private void renderDetail(Holder holder, Inventory gui) {
        List<ItemPerk> list = getTargetPerkList(holder.getItem(), holder.getTargetList());
        int idx = holder.getEditIndex();
        if (idx < 0 || idx >= list.size()) {
            holder.setMode(ViewMode.MAIN);
            renderMain(holder, gui);
            return;
        }
        ItemPerk perk = list.get(idx);

        gui.setItem(0, parentEditor.createGuiItem(Material.ARROW, "<#E2E8F0>&l◀ Back to Perks Overview", null));
        gui.setItem(4, createPerkCard(perk, idx, holder.getTargetList() == TargetList.ITEM_PERK ? "<#10B981>Item Perk" : "<#F59E0B>Set Perk"));

        gui.setItem(20, parentEditor.createGuiItem(Material.NAME_TAG, "<#38BDF8>&lPerk Name: &f" + perk.name(), List.of(
                "&7Shown in tooltip header for this perk.",
                "&f",
                "<#FCD34D>&l▶ Click to Edit Name in Chat"
        )));

        gui.setItem(22, parentEditor.createGuiItem(Material.NETHER_STAR, "<#A855F7>&lEffect Type: &f" + perk.effectType().name(), List.of(
                "&7Functional gameplay hook triggered",
                "&7by this perk.",
                "&f",
                "<#FCD34D>&l▶ Click to Change Effect Type"
        )));

        gui.setItem(24, parentEditor.createGuiItem(Material.EXPERIENCE_BOTTLE, "<#10B981>&lEffect Value: &f" + perk.value(), List.of(
                "&7Strength / percentage value.",
                "&f",
                "<#10B981>&l▶ Left / Right: &a+1 &7/ &c-1",
                "<#38BDF8>&l▶ Shift-Left / Right: &b+5 &7/ &6-5",
                "<#FCD34D>&l▶ Drop (Q): &7Type exact number in chat"
        )));

        gui.setItem(31, parentEditor.createGuiItem(Material.WRITABLE_BOOK, "<#FBBF24>&lDescription", List.of(
                "&7Current: &r" + ColorUtil.colorize(perk.description() == null || perk.description().isEmpty() ? "&8None" : perk.description()),
                "&f",
                "<#FCD34D>&l▶ Click to Edit Description in Chat"
        )));

        gui.setItem(40, parentEditor.createGuiItem(Material.TNT, "<#EF4444>&lDelete This Perk", List.of(
                "&7Removes this perk from the item.",
                "&f",
                "<#EF4444>&l▶ Click to Remove"
        )));
    }

    private void renderPicker(Holder holder, Inventory gui) {
        ItemStack bg = parentEditor.createGuiItem(Material.BLACK_STAINED_GLASS_PANE, "&7", null);
        for (int s : PICKER_SLOTS) gui.setItem(s, bg);

        List<PetPerkEffectType> effects = new ArrayList<>();
        for (PetPerkEffectType t : PetPerkEffectType.values()) {
            if (t != PetPerkEffectType.NONE) effects.add(t);
        }
        int perPage = PICKER_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil((double) effects.size() / perPage));
        int page = Math.min(holder.getPickerPage(), totalPages - 1);
        holder.setPickerPage(page);

        gui.setItem(0, parentEditor.createGuiItem(Material.ARROW, "<#E2E8F0>&l◀ Cancel Picker", null));
        gui.setItem(4, parentEditor.createGuiItem(Material.BEACON, "<#A855F7>&lSelect Perk Effect (" + (page + 1) + "/" + totalPages + ")",
                List.of("&7Click any effect type to assign it.")));

        int start = page * perPage;
        for (int i = 0; i < perPage; i++) {
            int idx = start + i;
            if (idx >= effects.size()) break;
            PetPerkEffectType eff = effects.get(idx);
            int slot = PICKER_SLOTS[i];
            holder.getPickerSlotMap().put(slot, eff);
            gui.setItem(slot, parentEditor.createGuiItem(Material.ENCHANTED_BOOK, "<#38BDF8>&l" + eff.name(), List.of(
                    eff.getMappedStat() != null ? "&7Stat: " + eff.getMappedStat().getColor() + eff.getMappedStat().getDisplayName() : "&7Special Gameplay Effect",
                    "&f",
                    "<#FCD34D>&l▶ Click to Select"
            )));
        }

        if (page > 0) {
            gui.setItem(48, parentEditor.createGuiItem(Material.SPECTRAL_ARROW, "<#38BDF8>&l◀ Previous Page", null));
        }
        if (page + 1 < totalPages) {
            gui.setItem(50, parentEditor.createGuiItem(Material.SPECTRAL_ARROW, "<#38BDF8>&lNext Page ▶", null));
        }
    }

    private ItemStack createPerkCard(ItemPerk perk, int index, String kindLabel) {
        List<String> lore = new ArrayList<>();
        lore.add("&7Type: " + kindLabel);
        lore.add("&7Effect: &b" + perk.effectType().name());
        lore.add("&7Value: &a" + perk.value());
        if (perk.description() != null && !perk.description().isEmpty()) {
            lore.add("&7Desc: &r" + ColorUtil.colorize(perk.description()));
        }
        lore.add("&f");
        lore.add("<#FCD34D>&l▶ Left-Click: &7Edit Name / Effect / Value / Desc");
        lore.add("<#EF4444>&l▶ Drop (Q): &7Remove Perk");
        return parentEditor.createGuiItem(Material.NETHER_STAR, "&f#" + (index + 1) + " &a" + perk.name(), lore);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) return;

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;
        event.setCancelled(true);

        DCEItem item = holder.getItem();

        if (holder.getMode() == ViewMode.EFFECT_PICKER) {
            if (slot == 0) {
                holder.setMode(holder.getEditIndex() >= 0 ? ViewMode.DETAIL : ViewMode.MAIN);
                refresh(holder);
                return;
            }
            if (slot == 48 && holder.getPickerPage() > 0) {
                holder.setPickerPage(holder.getPickerPage() - 1);
                refresh(holder);
                return;
            }
            if (slot == 50) {
                holder.setPickerPage(holder.getPickerPage() + 1);
                refresh(holder);
                return;
            }
            PetPerkEffectType chosen = holder.getPickerSlotMap().get(slot);
            if (chosen == null) return;

            if (holder.getEditIndex() >= 0) {
                updatePerkAt(item, holder.getTargetList(), holder.getEditIndex(),
                        old -> new ItemPerk(old.name(), chosen, old.value(), old.description()));
                holder.setMode(ViewMode.DETAIL);
            } else {
                String friendly = formatEffectName(chosen);
                ItemPerk created = new ItemPerk(friendly, chosen, 5.0, "+" + 5.0 + " " + friendly);
                addPerk(item, holder.getTargetList(), created);
                int newIdx = getTargetPerkList(item, holder.getTargetList()).size() - 1;
                holder.setEditIndex(newIdx);
                holder.setMode(ViewMode.DETAIL);
            }
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
            refresh(holder);
            return;
        }

        if (holder.getMode() == ViewMode.DETAIL) {
            int idx = holder.getEditIndex();
            TargetList tList = holder.getTargetList();
            List<ItemPerk> list = getTargetPerkList(item, tList);
            if (slot == 0 || idx < 0 || idx >= list.size()) {
                holder.setMode(ViewMode.MAIN);
                refresh(holder);
                return;
            }
            ItemPerk current = list.get(idx);

            if (slot == 20) {
                parentEditor.promptChat(player, "Edit Perk Name", current.name(), "Type perk display name",
                        raw -> {
                            String trimmed = raw.trim();
                            if (!trimmed.isEmpty()) {
                                updatePerkAt(item, tList, idx, old -> new ItemPerk(trimmed, old.effectType(), old.value(), old.description()));
                            }
                            openWithState(player, item, ViewMode.DETAIL, tList, idx, 0);
                        },
                        () -> openWithState(player, item, ViewMode.DETAIL, tList, idx, 0));
                return;
            }
            if (slot == 22) {
                holder.setMode(ViewMode.EFFECT_PICKER);
                holder.setPickerPage(0);
                refresh(holder);
                return;
            }
            if (slot == 24) {
                ClickType click = event.getClick();
                if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
                    parentEditor.promptChat(player, "Edit Perk Value", String.valueOf(current.value()), "Enter a decimal value (e.g. 12.5)",
                            raw -> {
                                try {
                                    double v = Double.parseDouble(raw.trim());
                                    updatePerkAt(item, tList, idx, old -> new ItemPerk(old.name(), old.effectType(), v, old.description()));
                                } catch (NumberFormatException ignored) {
                                    DCMessage.sendError(player, "Invalid number.");
                                }
                                openWithState(player, item, ViewMode.DETAIL, tList, idx, 0);
                            },
                            () -> openWithState(player, item, ViewMode.DETAIL, tList, idx, 0));
                    return;
                }
                double step = event.isShiftClick() ? 5.0 : 1.0;
                double delta = event.isRightClick() ? -step : step;
                double next = Math.round((current.value() + delta) * 100.0) / 100.0;
                updatePerkAt(item, tList, idx, old -> new ItemPerk(old.name(), old.effectType(), next, old.description()));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.3f);
                refresh(holder);
                return;
            }
            if (slot == 31) {
                parentEditor.promptChat(player, "Edit Perk Description", current.description(), "Supports &#RRGGBB / & codes (type 'clear' to empty)",
                        raw -> {
                            String desc = raw.trim().equalsIgnoreCase("clear") ? "" : raw;
                            updatePerkAt(item, tList, idx, old -> new ItemPerk(old.name(), old.effectType(), old.value(), desc));
                            openWithState(player, item, ViewMode.DETAIL, tList, idx, 0);
                        },
                        () -> openWithState(player, item, ViewMode.DETAIL, tList, idx, 0));
                return;
            }
            if (slot == 40) {
                removePerkAt(item, tList, idx);
                holder.setMode(ViewMode.MAIN);
                holder.setEditIndex(-1);
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.7f, 1.2f);
                refresh(holder);
                return;
            }
            return;
        }

        // MAIN mode clicks
        if (slot == 0 || slot == 45) {
            parentEditor.open(player, item);
            return;
        }
        if (slot == 16) {
            int updated = parentEditor.saveAndSyncGlobal(item);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
            DCMessage.sendGeneral(player, "Saved & synced perks/sets for &#FCD34D" + item.getId() + " &8(v" + item.getVersion() + ")!");
            if (updated > 0) DCMessage.sendInfo(player, "Updated &#38BDF8" + updated + " &#BAE6FDheld items.");
            refresh(holder);
            return;
        }
        if (slot == 10) {
            if (event.isRightClick()) {
                item.setSetId(null);
                item.setSetBonus(null);
                player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.7f, 1.2f);
                refresh(holder);
                return;
            }
            parentEditor.promptChat(player, "Set Armor Set ID", item.getSetId(), "e.g. abyssal_coreguard",
                    raw -> {
                        String trimmed = raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
                        if (!trimmed.isEmpty()) {
                            item.setSetId(trimmed);
                            ItemSetBonus cur = item.getSetBonus();
                            if (cur != null) {
                                item.setSetBonus(new ItemSetBonus(trimmed, cur.setName(), cur.requiredPieces(), cur.perks()));
                            }
                        }
                        open(player, item);
                    },
                    () -> open(player, item));
            return;
        }
        if (slot == 12) {
            String curName = item.getSetBonus() != null ? item.getSetBonus().setName() : null;
            parentEditor.promptChat(player, "Set Bonus Title", curName, "e.g. Tectonic Sovereign",
                    raw -> {
                        String trimmed = raw.trim();
                        if (!trimmed.isEmpty()) {
                            String sid = item.getSetId() != null && !item.getSetId().isBlank() ? item.getSetId() : item.getId();
                            item.setSetId(sid);
                            ItemSetBonus cur = item.getSetBonus();
                            int req = cur != null ? cur.requiredPieces() : 4;
                            List<ItemPerk> pList = cur != null ? cur.perks() : new ArrayList<>();
                            item.setSetBonus(new ItemSetBonus(sid, trimmed, req, pList));
                        }
                        open(player, item);
                    },
                    () -> open(player, item));
            return;
        }
        if (slot == 14) {
            ItemSetBonus cur = item.getSetBonus();
            int req = cur != null ? cur.requiredPieces() : 4;
            int next = event.isRightClick() ? Math.max(2, req - 1) : Math.min(6, req + 1);
            String sid = item.getSetId() != null && !item.getSetId().isBlank() ? item.getSetId() : item.getId();
            item.setSetId(sid);
            String sName = cur != null ? cur.setName() : formatTitle(sid);
            List<ItemPerk> pList = cur != null ? cur.perks() : new ArrayList<>();
            item.setSetBonus(new ItemSetBonus(sid, sName, next, pList));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.3f);
            refresh(holder);
            return;
        }
        if (slot == 26) {
            if (item.getPerks().size() >= ITEM_PERK_SLOTS.length) {
                DCMessage.sendError(player, "Max 7 individual item perks reached.");
                return;
            }
            holder.setTargetList(TargetList.ITEM_PERK);
            holder.setEditIndex(-1);
            holder.setMode(ViewMode.EFFECT_PICKER);
            holder.setPickerPage(0);
            refresh(holder);
            return;
        }
        if (slot == 35) {
            List<ItemPerk> setPerks = getTargetPerkList(item, TargetList.SET_PERK);
            if (setPerks.size() >= SET_PERK_SLOTS.length) {
                DCMessage.sendError(player, "Max 7 set bonus perks reached.");
                return;
            }
            holder.setTargetList(TargetList.SET_PERK);
            holder.setEditIndex(-1);
            holder.setMode(ViewMode.EFFECT_PICKER);
            holder.setPickerPage(0);
            refresh(holder);
            return;
        }

        Integer itemPerkIdx = holder.getItemPerkSlotMap().get(slot);
        if (itemPerkIdx != null) {
            handlePerkCardClick(player, holder, TargetList.ITEM_PERK, itemPerkIdx, event.getClick());
            return;
        }
        Integer setPerkIdx = holder.getSetPerkSlotMap().get(slot);
        if (setPerkIdx != null) {
            handlePerkCardClick(player, holder, TargetList.SET_PERK, setPerkIdx, event.getClick());
        }
    }

    private void handlePerkCardClick(Player player, Holder holder, TargetList listType, int idx, ClickType click) {
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
            removePerkAt(holder.getItem(), listType, idx);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.7f, 1.2f);
            refresh(holder);
            return;
        }
        holder.setTargetList(listType);
        holder.setEditIndex(idx);
        holder.setMode(ViewMode.DETAIL);
        refresh(holder);
    }

    private List<ItemPerk> getTargetPerkList(DCEItem item, TargetList target) {
        if (target == TargetList.ITEM_PERK) return item.getPerks();
        return item.getSetBonus() != null && item.getSetBonus().perks() != null
                ? item.getSetBonus().perks()
                : Collections.emptyList();
    }

    private void addPerk(DCEItem item, TargetList target, ItemPerk perk) {
        if (target == TargetList.ITEM_PERK) {
            item.addPerk(perk);
            return;
        }
        String sid = item.getSetId() != null && !item.getSetId().isBlank() ? item.getSetId() : item.getId();
        item.setSetId(sid);
        ItemSetBonus cur = item.getSetBonus();
        String sName = cur != null ? cur.setName() : formatTitle(sid);
        int req = cur != null ? cur.requiredPieces() : 4;
        List<ItemPerk> next = cur != null && cur.perks() != null ? new ArrayList<>(cur.perks()) : new ArrayList<>();
        next.add(perk);
        item.setSetBonus(new ItemSetBonus(sid, sName, req, next));
    }

    private void updatePerkAt(DCEItem item, TargetList target, int idx, java.util.function.UnaryOperator<ItemPerk> updater) {
        if (target == TargetList.ITEM_PERK) {
            List<ItemPerk> list = item.getPerks();
            if (idx >= 0 && idx < list.size()) list.set(idx, updater.apply(list.get(idx)));
            return;
        }
        ItemSetBonus cur = item.getSetBonus();
        if (cur == null || cur.perks() == null || idx < 0 || idx >= cur.perks().size()) return;
        List<ItemPerk> next = new ArrayList<>(cur.perks());
        next.set(idx, updater.apply(next.get(idx)));
        item.setSetBonus(new ItemSetBonus(cur.setId(), cur.setName(), cur.requiredPieces(), next));
    }

    private void removePerkAt(DCEItem item, TargetList target, int idx) {
        if (target == TargetList.ITEM_PERK) {
            List<ItemPerk> list = item.getPerks();
            if (idx >= 0 && idx < list.size()) list.remove(idx);
            return;
        }
        ItemSetBonus cur = item.getSetBonus();
        if (cur == null || cur.perks() == null || idx < 0 || idx >= cur.perks().size()) return;
        List<ItemPerk> next = new ArrayList<>(cur.perks());
        next.remove(idx);
        item.setSetBonus(new ItemSetBonus(cur.setId(), cur.setName(), cur.requiredPieces(), next));
    }

    private static String formatEffectName(PetPerkEffectType type) {
        return formatTitle(type.name().replaceFirst("^STAT_", ""));
    }

    private static String formatTitle(String raw) {
        if (raw == null || raw.isBlank()) return "Custom Set";
        String[] parts = raw.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1).toLowerCase(Locale.ROOT)).append(" ");
        }
        return sb.toString().trim();
    }
}
