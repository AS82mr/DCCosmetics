package dc.dcessentials.modules.abyssal.gui;

import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.abyssal.AbyssalInventoryStore;
import dc.dcessentials.modules.abyssal.AbyssalManager;
import dc.dcessentials.modules.items.DropOwnershipService;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;

/**
 * GemShop-framed Abyssal Transfer Stash ({@code /abyssal stash}).
 * Allows previewing transferred items inside {@code abyssal} and claiming them safely in the Real World.
 */
public class AbyssalStashGUI implements DceGui {

    private final Player viewer;
    private final AbyssalManager manager;
    private final Inventory inventory;
    private int page = 0;
    private long lastClaimAtMs = 0L;

    public AbyssalStashGUI(Player viewer, AbyssalManager manager) {
        this.viewer = viewer;
        this.manager = manager;
        String title = GemShopGuiFrame.resolveTitle(viewer, "Abyssal", "Transfer Stash", "&#38BDF8");
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public void render() {
        GemShopGuiFrame.applyChrome(inventory, 0, -1);

        boolean inAbyssal = manager.isRestrictedInAbyssal(viewer);
        List<ItemStack> stash = manager.getInventoryStore().getTransferStashCopy(viewer.getUniqueId());
        int perPage = GemShopGuiFrame.CANVAS_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil(stash.size() / (double) perPage));
        page = Math.max(0, Math.min(page, totalPages - 1));

        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_AZURE_ORB,
                "&#38BDF8&lTransfer Stash",
                List.of(
                        "&7Exports sent from the Abyssal Transfer Machine.",
                        inAbyssal
                                ? "&7Claim Status: &#FCA5A5Sealed inside Abyssal"
                                : "&7Claim Status: &#55FF55Click an item to claim"
                ),
                true
        ));

        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#84E2CD&l" + viewer.getName(),
                List.of(
                        "&7Stored Exports: &#FFFFFF" + stash.size(),
                        "&7Page: &#FFFFFF" + (page + 1) + "/" + totalPages
                )
        ));

        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));

        inventory.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[0], GemShopGuiFrame.createHead(
                GuiHeadCatalog.CAT_CRATES,
                "&#38BDF8&lExports",
                List.of("&7Items bridged across worlds."),
                true
        ));

        if (totalPages > 1) {
            if (page > 0) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.PREV_PAGE, "&#FBBF24&lPrev Page", List.of("&7View earlier exports."), false));
            }
            if (page + 1 < totalPages) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.NEXT_PAGE, "&#FBBF24&lNext Page", List.of("&7View more exports."), false));
            }
        }

        if (stash.isEmpty()) {
            inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[0], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.EMPTY_FILTER,
                    "&#94A3B8&lEmpty Stash",
                    List.of("&7Refine Abyssal shards and transfer them out to claim here."),
                    false
            ));
            return;
        }

        int start = page * perPage;
        for (int i = 0; i < perPage && (start + i) < stash.size(); i++) {
            // Render authentic ItemStack as transferred
            inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[i], stash.get(start + i));
        }
    }

    public void handleClick(InventoryClickEvent event) {
        if (event.getClickedInventory() != inventory) return;
        int slot = event.getRawSlot();
        if (slot == GemShopGuiFrame.BACK_SLOT) {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.goBack(viewer);
            return;
        }
        if (slot == GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT && page > 0) {
            page--;
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            return;
        }
        if (slot == GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT) {
            page++;
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            return;
        }

        for (int i = 0; i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            if (slot != GemShopGuiFrame.CANVAS_SLOTS[i]) continue;
            int stashIdx = (page * GemShopGuiFrame.CANVAS_SLOTS.length) + i;
            AbyssalInventoryStore store = manager.getInventoryStore();
            if (stashIdx >= store.getTransferStashCopy(viewer.getUniqueId()).size()) return;

            if (manager.isRestrictedInAbyssal(viewer)) {
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
                DCMessage.sendError(viewer, "Transfer exports can only be claimed outside the Abyssal Dream!");
                return;
            }

            long now = System.currentTimeMillis();
            if ((now - lastClaimAtMs) < 120L) return;
            lastClaimAtMs = now;

            ItemStack claimed = store.removeTransferStashItem(viewer.getUniqueId(), stashIdx);
            if (claimed != null) {
                DropOwnershipService.deliverOrDropExclusive(viewer, viewer.getLocation(), claimed);
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.25f);
                DCMessage.sendGeneral(viewer, "Claimed exported item from your Abyssal Transfer Stash!");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            }
            return;
        }
    }
}
