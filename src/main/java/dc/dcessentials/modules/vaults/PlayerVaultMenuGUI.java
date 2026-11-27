package dc.dcessentials.modules.vaults;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.hook.PlayerVaultsHook;
import dc.dcessentials.modules.items.util.FontImageUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Unified 24-Slot Storage Vault Hub GUI (/pv, /vaults, /backpacks).
 * Zero third-party plugin leakage; dynamically reflects LuckPerms vault permissions and occupancy.
 */
public class PlayerVaultMenuGUI implements DceGui, Listener {

    private static final String CHEST_HEAD_TEXTURE =
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZGRjYzE4OTYzM2M3ODljYjZkNWU3OGQxM2E1MDQzYjI2ZTdiNDBjZGI3Y2ZjNGUyM2FhMjI3OTU3NDk2N2I0In19fQ==";

    // Sequential 7-wide interior rows (Rows 2-5 cols 2-8 -> 10..16, 19..25, 28..34, 37..43 = 28 slots, first 24 used)
    private static final int[] VAULT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private static final int HEADER_SLOT = 4;
    private static final int BACK_SLOT = 45;
    private static final int REFRESH_SLOT = 48;
    private static final int GUIDE_SLOT = 50;

    private final Player viewer;
    private final VaultService vaultService;
    private final Inventory inventory;
    private final Map<Integer, Integer> slotToVault = new HashMap<>();
    private int unlockedCount;
    private final int maxCap;

    /** Listener-only constructor registered at plugin startup. */
    public PlayerVaultMenuGUI() {
        this.viewer = null;
        this.vaultService = null;
        this.inventory = null;
        this.unlockedCount = 0;
        this.maxCap = VaultService.DEFAULT_MAX_CAP;
    }

    public PlayerVaultMenuGUI(Player viewer, VaultService vaultService) {
        this.viewer = viewer;
        this.vaultService = vaultService;
        this.maxCap = Math.min(VAULT_SLOTS.length, vaultService.getMaxCap());
        this.unlockedCount = Math.min(maxCap, vaultService.getUnlockedVaultCount(viewer));

        String title = ColorUtil.colorize("&#1E293B&lStorage Vaults &8| &#38BDF8" + unlockedCount + "/" + maxCap);
        this.inventory = Bukkit.createInventory(this, 54, title);
        render();
    }

    private void render() {
        slotToVault.clear();
        this.unlockedCount = Math.min(maxCap, vaultService.getUnlockedVaultCount(viewer));

        ItemStack darkGlass = createPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack trimGlass = createPane(Material.CYAN_STAINED_GLASS_PANE);
        for (int i = 0; i < inventory.getSize(); i++) {
            int row = i / 9;
            inventory.setItem(i, (row == 0 || row == 5) ? trimGlass : darkGlass);
        }

        double ratio = maxCap > 0 ? (double) unlockedCount / maxCap : 0.0;
        String bar = FontImageUtil.buildSegmentedBar("prog_bar", ratio, 10);
        int totalUsedSlots = 0;
        for (int v = 1; v <= unlockedCount; v++) {
            totalUsedSlots += PlayerVaultsHook.getVaultItemCount(viewer.getUniqueId(), v);
        }
        int totalCapacitySlots = unlockedCount * 54;
        String capStatusTag = unlockedCount >= maxCap ? (" " + FontImageUtil.tag("state_capped")) : "";

        List<String> headerLore = new ArrayList<>();
        headerLore.add(" ");
        headerLore.add("&7┃ Unlocked Vaults: &f" + unlockedCount + "&7/&f" + maxCap);
        headerLore.add("&f┃ &7Unlock Progress: " + bar);
        headerLore.add("&f┃ &7Total Occupancy: &#38BDF8" + totalUsedSlots + "&7/&f" + totalCapacitySlots + " slots");
        headerLore.add(" ");
        headerLore.add("&7Each Storage Vault holds up to &f54 &7item stacks.");
        headerLore.add("&8Tip: Quick-open directly with &#38BDF8/pv <number>&8.");
        inventory.setItem(HEADER_SLOT, createSimpleItem(Material.ENDER_CHEST,
                "&#38BDF8&lOperative Storage Matrix" + capStatusTag, headerLore));

        int gemFallback = vaultService.getMilestoneGemFallback();
        for (int idx = 0; idx < maxCap; idx++) {
            int vaultNum = idx + 1;
            int slot = VAULT_SLOTS[idx];
            slotToVault.put(slot, vaultNum);

            boolean unlocked = vaultNum <= unlockedCount;
            if (unlocked) {
                int used = PlayerVaultsHook.getVaultItemCount(viewer.getUniqueId(), vaultNum);
                double occRatio = Math.min(1.0, used / 54.0);
                String occBar = FontImageUtil.buildSegmentedBar("prog_bar", occRatio, 10);
                String statusTag = used >= 54 ? FontImageUtil.tag("state_capped") : FontImageUtil.tag("state_ready");

                ItemStack head = HeadUtil.getCustomHead(CHEST_HEAD_TEXTURE);
                head.setAmount(Math.min(64, vaultNum));
                ItemMeta meta = head.getItemMeta();
                if (meta != null) {
                    meta.displayName(ColorUtil.toItemComponent("&#34D399&lStorage Vault #" + vaultNum));
                    meta.lore(ColorUtil.toItemLore(List.of(
                            " ",
                            "&7┃ Status: " + statusTag,
                            "&f┃ &7Occupancy: " + occBar + " &f" + used + "&7/&f54",
                            " ",
                            "&#FDE047Left-Click to open Vault #" + vaultNum + "!"
                    )));
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    head.setItemMeta(meta);
                }
                inventory.setItem(slot, head);
            } else {
                ItemStack locked = new ItemStack(Material.IRON_BARS, Math.min(64, vaultNum));
                ItemMeta meta = locked.getItemMeta();
                if (meta != null) {
                    meta.displayName(ColorUtil.toItemComponent("&#EF4444&lStorage Vault #" + vaultNum));
                    meta.lore(ColorUtil.toItemLore(List.of(
                            " ",
                            "&7┃ Status: " + FontImageUtil.tag("state_locked"),
                            "&f┃ &7Unlocked: &f" + unlockedCount + "&7/&f" + maxCap,
                            " ",
                            "&#BAE6FD&lUnlock Sources:",
                            "&7┃ Storage Vault Vouchers &8(Crates & Events)",
                            "&f┃ &7Clearance Milestones &8(Every 50 Levels)",
                            " ",
                            "&8At max cap (" + maxCap + "), milestones grant &#A855F7+" + gemFallback + " Gems&8."
                    )));
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    locked.setItemMeta(meta);
                }
                inventory.setItem(slot, locked);
            }
        }

        inventory.setItem(BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));

        inventory.setItem(REFRESH_SLOT, createSimpleItem(Material.SUNFLOWER,
                "&#34D399&lRefresh Vault Occupancy",
                List.of(" ", "&7┃ Re-scans all Storage Vault capacities in-place.", " ", "&#FDE047Click to refresh!"),
                false));

        inventory.setItem(GUIDE_SLOT, createSimpleItem(Material.KNOWLEDGE_BOOK,
                "&#A855F7&lVault Expansion Guide",
                List.of(
                        " ",
                        "&7┃ Capacity Cap: &#38BDF8" + maxCap + " Storage Vaults",
                        " ",
                        "&#BAE6FD&lUnlock Additional Vaults:",
                        "&7┃ &fStorage Vault Vouchers &7from Crates",
                        "&f┃ &fClearance Level &7every 50 levels",
                        " ",
                        "&#BAE6FD&lMax-Cap Protection (" + maxCap + "/" + maxCap + "):",
                        "&7┃ Clearance milestones convert to &#A855F7+" + gemFallback + " Gems",
                        "&f┃ &7Vouchers stay safely unconsumed in inventory"
                )));
    }

    public void open() {
        if (viewer != null && inventory != null) {
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 0.7f, 1.15f);
            viewer.openInventory(inventory);
        }
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PlayerVaultMenuGUI gui)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player clicker)) return;

        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= event.getView().getTopInventory().getSize()) return;

        if (rawSlot == BACK_SLOT) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.goBack(clicker);
            return;
        }

        if (rawSlot == REFRESH_SLOT) {
            clicker.playSound(clicker.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.35f);
            GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            return;
        }

        Integer vaultNum = gui.slotToVault.get(rawSlot);
        if (vaultNum == null) return;

        if (vaultNum <= gui.unlockedCount) {
            clicker.playSound(clicker.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.75f, 1.15f);
            clicker.closeInventory();
            Bukkit.getScheduler().runTask(DCCosmetics.getInstance(),
                    () -> clicker.performCommand("pv " + vaultNum));
        } else {
            clicker.playSound(clicker.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.85f, 0.95f);
            DCMessage.sendError(clicker, "Storage Vault #" + vaultNum
                    + " &#FCA5A5is locked! Unlock more via Storage Vault Vouchers or Clearance milestones.");
        }
    }

    private static ItemStack createPane(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            meta.setHideTooltip(true);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private static ItemStack createSimpleItem(Material mat, String displayName, List<String> lore) {
        return createSimpleItem(mat, displayName, lore, false);
    }

    private static ItemStack createSimpleItem(Material mat, String displayName, List<String> lore, boolean glint) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(displayName));
            if (lore != null && !lore.isEmpty()) {
                meta.lore(ColorUtil.toItemLore(lore));
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            if (glint) meta.setEnchantmentGlintOverride(true);
            item.setItemMeta(meta);
        }
        return item;
    }
}
