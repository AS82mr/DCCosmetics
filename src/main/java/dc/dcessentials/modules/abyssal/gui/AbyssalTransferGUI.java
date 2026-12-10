package dc.dcessentials.modules.abyssal.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.abyssal.AbyssalInventoryStore;
import dc.dcessentials.modules.abyssal.AbyssalManager;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.ItemRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * GemShop-framed Rift Transfer Machine ({@code abyssal_machine}).
 * Bridges explicitly eligible Refined Exports out of the Abyssal inventory into
 * the player's Real-World Transfer Stash.
 */
public class AbyssalTransferGUI implements DceGui {

    private record ExportCandidate(int invSlot, ItemStack stack) {}

    private final Player viewer;
    private final AbyssalManager manager;
    private final Inventory inventory;
    private final List<ExportCandidate> visibleCandidates = new ArrayList<>();

    public AbyssalTransferGUI(Player viewer, AbyssalManager manager) {
        this.viewer = viewer;
        this.manager = manager;
        String title = GemShopGuiFrame.resolveTitle(viewer, "Abyssal", "Transfer Gate", "&#C084FC");
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public void render() {
        GemShopGuiFrame.applyChrome(inventory, 0, -1);
        visibleCandidates.clear();

        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_AMETHYST_ORB,
                "&#C084FC&lRift Transfer",
                List.of(
                        "&7Select any Refined item below to bridge it",
                        "&7from the Abyssal Dream into your Real-World Stash.",
                        "&8Non-transferable shards remain abyssal-bound."
                ),
                true
        ));

        int stashCount = manager.getInventoryStore().getTransferStashCopy(viewer.getUniqueId()).size();
        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#84E2CD&l" + viewer.getName(),
                List.of(
                        "&7Real-World Stash: &#FFFFFF" + stashCount + " stack(s)",
                        "&7Claim in LowerCity via Stash or Terminal."
                )
        ));

        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));

        inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_AZURE_ORB,
                "&#38BDF8&lView Stash",
                List.of(
                        "&7Inspect items already bridged to the Real World.",
                        "&7Stored: &#FFFFFF" + stashCount
                ),
                stashCount > 0
        ));

        inventory.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[0], GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_SPECTRAL,
                "&#C084FC&lTransferable",
                List.of("&7Prism Alloy, Core Tesseract & Mnemic Core."),
                true
        ));

        ItemModule mod = DCCosmetics.getInstance().getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        ItemStack[] storage = viewer.getInventory().getStorageContents();

        for (int slot = 0; slot < storage.length; slot++) {
            ItemStack item = storage[slot];
            if (item == null || item.getType().isAir()) continue;
            if (!manager.getConfig().isTransferableItem(item, reg)) continue;
            if (visibleCandidates.size() >= GemShopGuiFrame.CANVAS_SLOTS.length) break;

            int canvasSlot = GemShopGuiFrame.CANVAS_SLOTS[visibleCandidates.size()];
            visibleCandidates.add(new ExportCandidate(slot, item.clone()));
            inventory.setItem(canvasSlot, buildTransferPreview(item));
        }

        if (visibleCandidates.isEmpty()) {
            inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[0], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.EMPTY_FILTER,
                    "&#94A3B8&lNo Exports Held",
                    List.of(
                            "&7Refine Crystal Shards at the + Monument first.",
                            "&7Only Refined Exports can cross realms."
                    ),
                    false
            ));
        }
    }

    private static ItemStack buildTransferPreview(ItemStack source) {
        ItemStack preview = source.clone();
        ItemMeta meta = preview.getItemMeta();
        if (meta != null) {
            List<String> lore = new ArrayList<>();
            lore.add("&7Stack Ready: &#FFFFFF" + source.getAmount() + "x");
            lore.add(" ");
            lore.add("&#38BDF8Click to Transfer to Real-World Stash!");
            meta.lore(dc.dcessentials.core.util.ColorUtil.toItemLore(lore));
            meta.getPersistentDataContainer().set(GemShopGuiFrame.NO_TOOLTIP_REWRITE_KEY,
                    org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
            preview.setItemMeta(meta);
        }
        return preview;
    }

    public void handleClick(InventoryClickEvent event) {
        if (event.getClickedInventory() != inventory) return;
        int slot = event.getRawSlot();

        if (slot == GemShopGuiFrame.BACK_SLOT) {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.goBack(viewer);
            return;
        }
        if (slot == GemShopGuiFrame.BOTTOM_CENTER_SLOT) {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            GemShopGuiFrame.navigate(viewer, "Transfer",
                    () -> new AbyssalTransferGUI(viewer, manager).getInventory(),
                    new AbyssalStashGUI(viewer, manager).getInventory());
            return;
        }

        for (int i = 0; i < visibleCandidates.size(); i++) {
            if (slot != GemShopGuiFrame.CANVAS_SLOTS[i]) continue;
            ExportCandidate cand = visibleCandidates.get(i);
            ItemStack liveStack = viewer.getInventory().getItem(cand.invSlot());
            ItemModule mod = DCCosmetics.getInstance().getItemModule();
            ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;

            if (liveStack == null || liveStack.getType().isAir()
                    || !manager.getConfig().isTransferableItem(liveStack, reg)) {
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                return;
            }

            AbyssalInventoryStore store = manager.getInventoryStore();
            store.addTransferStashItem(viewer.getUniqueId(), liveStack.clone());
            viewer.getInventory().setItem(cand.invSlot(), new ItemStack(Material.AIR));
            store.flushActiveSnapshot(viewer);
            viewer.updateInventory();

            viewer.playSound(viewer.getLocation(), Sound.BLOCK_END_PORTAL_FRAME_FILL, 0.85f, 1.45f);
            viewer.spawnParticle(Particle.END_ROD, viewer.getLocation().add(0, 1.0, 0), 16, 0.4, 0.5, 0.4, 0.04);
            DCMessage.sendGeneral(viewer, "Exported &#FFFFFF" + liveStack.getAmount() + "x &#0CBF93Refined item into your Real-World Transfer Stash!");
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            return;
        }
    }
}
