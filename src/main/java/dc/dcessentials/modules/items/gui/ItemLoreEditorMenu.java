package dc.dcessentials.modules.items.gui;

import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemRegistry;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/**
 * Interactive multi-line Custom Lore & Ability Block editor for a {@link DCEItem}.
 */
public class ItemLoreEditorMenu implements Listener {

    private static final int[] GRID_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ItemRegistry itemRegistry;
    private final ItemEditorGUI parentEditor;

    public static final class Holder implements DceGui {
        private final DCEItem item;
        private int page;
        private Inventory inventory;
        private final Map<Integer, Integer> slotToLineIndex = new HashMap<>();

        public Holder(DCEItem item, int page) {
            this.item = item;
            this.page = Math.max(0, page);
        }

        public DCEItem getItem() { return item; }
        public int getPage() { return page; }
        public void setPage(int page) { this.page = Math.max(0, page); }
        public Map<Integer, Integer> getSlotToLineIndex() { return slotToLineIndex; }
        public void setInventory(Inventory inventory) { this.inventory = inventory; }

        @Override
        public Inventory getInventory() { return inventory; }
    }

    public ItemLoreEditorMenu(ItemRegistry itemRegistry, ItemEditorGUI parentEditor) {
        this.itemRegistry = itemRegistry;
        this.parentEditor = parentEditor;
    }

    public void open(Player player, DCEItem item, int page) {
        Holder holder = new Holder(item, page);
        Inventory gui = Bukkit.createInventory(holder, 54,
                ColorUtil.colorize("<#1E293B>&lLore Editor | &r" + item.getRarity().getColor() + item.getId()));
        holder.setInventory(gui);
        refresh(holder);
        player.openInventory(gui);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.25f);
    }

    public void refresh(Holder holder) {
        Inventory gui = holder.getInventory();
        DCEItem item = holder.getItem();
        holder.getSlotToLineIndex().clear();

        ItemStack border = parentEditor.createGuiItem(Material.GRAY_STAINED_GLASS_PANE, "&7", null);
        for (int i = 0; i < 54; i++) gui.setItem(i, border);

        ItemStack innerBg = parentEditor.createGuiItem(Material.BLACK_STAINED_GLASS_PANE, "&7", null);
        for (int slot : GRID_SLOTS) gui.setItem(slot, innerBg);

        List<String> lines = item.getCustomLore();
        int perPage = GRID_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil((double) lines.size() / perPage));
        int page = Math.min(holder.getPage(), totalPages - 1);
        holder.setPage(page);

        gui.setItem(0, parentEditor.createGuiItem(Material.ARROW, "<#E2E8F0>&l◀ Back to Item Editor",
                List.of("&7Return to " + item.getDisplayName() + " &7editor")));
        gui.setItem(4, itemRegistry.createItemStack(item.getId(), 1));
        gui.setItem(8, parentEditor.createGuiItem(Material.BARRIER, "<#EF4444>&lClear All Custom Lore", List.of(
                "&7Current lines: &f" + lines.size(),
                "&f",
                "<#EF4444>&l▶ Shift-Click to Wipe All Lines"
        )));

        int start = page * perPage;
        for (int i = 0; i < perPage; i++) {
            int idx = start + i;
            if (idx >= lines.size()) break;
            int slot = GRID_SLOTS[i];
            holder.getSlotToLineIndex().put(slot, idx);
            gui.setItem(slot, createLineButton(idx, lines.get(idx)));
        }

        gui.setItem(45, HeadUtil.createBackButton("<#E2E8F0>&l◀ Back to Item Editor",
                List.of("&7Return to main editor")));
        gui.setItem(47, parentEditor.createGuiItem(Material.WRITABLE_BOOK, "<#10B981>&l+ Add Line at End", List.of(
                "&7Appends a new custom lore line.",
                "&7Supports &f&#RRGGBB &7and &f& &7color codes.",
                "&f",
                "<#FCD34D>&l▶ Click to Type Line in Chat"
        )));

        if (page > 0) {
            gui.setItem(48, parentEditor.createGuiItem(Material.SPECTRAL_ARROW, "<#38BDF8>&l◀ Previous Page",
                    List.of("&7Page " + page + " / " + totalPages)));
        }

        gui.setItem(49, parentEditor.createGuiItem(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "<#94A3B8>&l+ Insert Blank Spacer", List.of(
                "&7Appends a &f&f &7blank divider line",
                "&7to separate ability blocks cleanly.",
                "&f",
                "<#FCD34D>&l▶ Click to Append Spacer"
        )));

        if (page + 1 < totalPages) {
            gui.setItem(50, parentEditor.createGuiItem(Material.SPECTRAL_ARROW, "<#38BDF8>&lNext Page ▶",
                    List.of("&7Page " + (page + 2) + " / " + totalPages)));
        }

        gui.setItem(51, parentEditor.createGuiItem(Material.BLAZE_POWDER, "<#F59E0B>&l+ Append Ability Template", List.of(
                "&7Appends a pre-formatted Dragoncote",
                "&7ability block (trigger, cooldown, mC, body).",
                "&f",
                "<#FCD34D>&l▶ Click to Append Block"
        )));

        gui.setItem(53, parentEditor.createGuiItem(Material.EMERALD_BLOCK, "<#10B981>&lSAVE & PUSH GLOBAL SYNC", List.of(
                "&7Saves item and pushes v" + (item.getVersion() + 1),
                "&7across online inventories.",
                "&f",
                "<#FCD34D>&l▶ Click to Save & Sync"
        )));
    }

    private ItemStack createLineButton(int idx, String raw) {
        boolean isBlank = ChatColor.stripColor(ColorUtil.colorize(raw)).trim().isEmpty();
        Material mat = isBlank ? Material.LIGHT_GRAY_STAINED_GLASS_PANE : Material.PAPER;
        String preview = isBlank ? "&8[Blank Spacer]" : ColorUtil.colorize(raw);
        String escapedRaw = raw.replace("§", "&");

        List<String> lore = new ArrayList<>();
        lore.add("&7Rendered: &r" + preview);
        lore.add("&7Raw: &f" + (escapedRaw.isEmpty() ? "<empty>" : escapedRaw));
        lore.add("&f");
        lore.add("<#FCD34D>&l▶ Left-Click: &7Edit this line");
        lore.add("<#38BDF8>&l▶ Right-Click: &7Insert new line below");
        lore.add("<#10B981>&l▶ Shift-Left / Right: &7Move Up / Down");
        lore.add("<#EF4444>&l▶ Drop (Q): &7Delete line");

        ItemStack stack = parentEditor.createGuiItem(mat, "<#38BDF8>&lLine #" + (idx + 1), lore);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && !isBlank) {
            stack.setItemMeta(meta);
        }
        return stack;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder holder)) return;

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;
        event.setCancelled(true);

        DCEItem item = holder.getItem();
        int currentPage = holder.getPage();

        if (slot == 0 || slot == 45) {
            parentEditor.open(player, item);
            return;
        }

        if (slot == 8) {
            if (!event.isShiftClick()) {
                DCMessage.sendWarning(player, "Shift-Click the Barrier to wipe all custom lore lines.");
                return;
            }
            item.getCustomLore().clear();
            player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.8f, 1.2f);
            DCMessage.sendGeneral(player, "Cleared all custom lore lines on &#FCD34D" + item.getId() + "&#0CBF93.");
            refresh(holder);
            return;
        }

        if (slot == 48 && currentPage > 0) {
            holder.setPage(currentPage - 1);
            refresh(holder);
            return;
        }

        if (slot == 50) {
            int maxPage = Math.max(0, (item.getCustomLore().size() - 1) / GRID_SLOTS.length);
            if (currentPage < maxPage) {
                holder.setPage(currentPage + 1);
                refresh(holder);
            }
            return;
        }

        if (slot == 49) {
            item.getCustomLore().add("&f");
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.4f);
            refresh(holder);
            return;
        }

        if (slot == 51) {
            item.getCustomLore().add("§8§m=§r &8ᴛʀɪɢɢᴇʀ &8• &a⌚ 5s &8• &e -25↯");
            item.getCustomLore().add("&7┃ <#43a191>&lAbility Name: &r&7Concise effect description,");
            item.getCustomLore().add("&f┃ &7continuation line.");
            item.getCustomLore().add("&f");
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
            refresh(holder);
            return;
        }

        if (slot == 47) {
            parentEditor.promptChat(player,
                    "Add Custom Lore Line (" + item.getId() + ")",
                    null,
                    "Supports &#RRGGBB / & codes. Type 'blank' for spacer.",
                    raw -> {
                        String val = raw.trim().equalsIgnoreCase("blank") ? "&f" : raw;
                        item.getCustomLore().add(val);
                        open(player, item, Math.max(0, (item.getCustomLore().size() - 1) / GRID_SLOTS.length));
                    },
                    () -> open(player, item, currentPage));
            return;
        }

        if (slot == 53) {
            int updated = parentEditor.saveAndSyncGlobal(item);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
            DCMessage.sendGeneral(player, "Saved & pushed lore update for &#FCD34D" + item.getId() + " &8(v" + item.getVersion() + ")!");
            if (updated > 0) {
                DCMessage.sendInfo(player, "Updated &#38BDF8" + updated + " &#BAE6FDactive items held by players.");
            }
            refresh(holder);
            return;
        }

        Integer lineIdx = holder.getSlotToLineIndex().get(slot);
        if (lineIdx == null) return;
        List<String> lines = item.getCustomLore();
        if (lineIdx < 0 || lineIdx >= lines.size()) return;

        ClickType click = event.getClick();
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP || click == ClickType.MIDDLE) {
            lines.remove((int) lineIdx);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.7f, 1.3f);
            refresh(holder);
            return;
        }

        if (event.isShiftClick()) {
            if (event.isLeftClick() && lineIdx > 0) {
                Collections.swap(lines, lineIdx, lineIdx - 1);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.5f);
                refresh(holder);
            } else if (event.isRightClick() && lineIdx + 1 < lines.size()) {
                Collections.swap(lines, lineIdx, lineIdx + 1);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
                refresh(holder);
            }
            return;
        }

        if (event.isRightClick()) {
            int insertAt = lineIdx + 1;
            parentEditor.promptChat(player,
                    "Insert Lore Line Below #" + (lineIdx + 1),
                    null,
                    "Supports &#RRGGBB / & codes. Type 'blank' for spacer.",
                    raw -> {
                        String val = raw.trim().equalsIgnoreCase("blank") ? "&f" : raw;
                        int safeIdx = Math.min(insertAt, item.getCustomLore().size());
                        item.getCustomLore().add(safeIdx, val);
                        open(player, item, currentPage);
                    },
                    () -> open(player, item, currentPage));
            return;
        }

        if (event.isLeftClick()) {
            String curRaw = lines.get(lineIdx).replace("§", "&");
            parentEditor.promptChat(player,
                    "Edit Lore Line #" + (lineIdx + 1),
                    curRaw,
                    "Supports &#RRGGBB / & codes. Type 'blank' for spacer.",
                    raw -> {
                        String val = raw.trim().equalsIgnoreCase("blank") ? "&f" : raw;
                        if (lineIdx < item.getCustomLore().size()) {
                            item.getCustomLore().set(lineIdx, val);
                        }
                        open(player, item, currentPage);
                    },
                    () -> open(player, item, currentPage));
        }
    }
}
