package dc.dcessentials.modules.abyssal.gui;

import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.abyssal.AbyssalArmorService;
import dc.dcessentials.modules.abyssal.AbyssalCrystalService;
import dc.dcessentials.modules.abyssal.AbyssalInventoryStore;
import dc.dcessentials.modules.abyssal.AbyssalManager;
import dc.dcessentials.modules.abyssal.AbyssalMirrorService;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * GemShop-framed Abyssal Dimension Overview Hub ({@code /abyssal}).
 * Categories sit on the right sidebar (Slots 17, 26, 35) with unused interior slots preserved as AIR.
 */
public class AbyssalMenuGUI implements DceGui {

    private static final int TAB_OVERVIEW = 0;
    private static final int TAB_MIRRORS = 1;
    private static final int TAB_CRYSTALS = 2;

    private final Player viewer;
    private final AbyssalManager manager;
    private final Inventory inventory;
    private int activeTab = TAB_OVERVIEW;

    public AbyssalMenuGUI(Player viewer, AbyssalManager manager) {
        this.viewer = viewer;
        this.manager = manager;
        String title = GemShopGuiFrame.resolveTitle(viewer, "Abyssal", "Sunken Town", "&#C084FC");
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public void render() {
        GemShopGuiFrame.applyChrome(inventory, activeTab, -1);

        // Slot 0: Hub Identity
        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_AMETHYST_ORB,
                "&#C084FC&lAbyssal Realm",
                List.of(
                        "&7Corvus's Sunken Town inside the Deep Cavern.",
                        " ",
                        "&7Physics: &#BAE6FDMoon Gravity & Fast Sneak Descent",
                        "&7Armor Gate: &#E2E8F0All 4 Abyssal Armor Pieces"
                ),
                true
        ));

        // Slot 45: Player Suit Telemetry
        AbyssalArmorService.SuitStatus suit = manager.getArmorService().evaluateSuit(viewer);
        boolean inAbyssal = manager.getInventoryStore().isInAbyssalMode(viewer.getUniqueId());
        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#84E2CD&l" + viewer.getName(),
                List.of(
                        "&7State: " + (inAbyssal ? "&#C084FCIn Abyssal Dream" : "&#55FF55Real World"),
                        "&7Suit Seal: " + (suit.complete() ? "&#55FF55" + suit.tierLabel() : "&#FCA5A5Incomplete"),
                        "&7Stash Items: &#FBBF24" + manager.getInventoryStore().getTransferStashCopy(viewer.getUniqueId()).size()
                )
        ));

        // Slot 46: Canonical Back/Close Button
        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));

        // Slot 49: Quick jump to Transfer Stash
        int stashCount = manager.getInventoryStore().getTransferStashCopy(viewer.getUniqueId()).size();
        inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_AZURE_ORB,
                "&#38BDF8&lTransfer Stash",
                List.of(
                        "&7Claim refined Abyssal exports sent to the Real World.",
                        "&7Stored Items: &#FFFFFF" + stashCount,
                        " ",
                        "&#38BDF8Click to open Stash"
                ),
                stashCount > 0
        ));

        // Right Sidebar Tabs (17, 26, 35)
        inventory.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[0], GemShopGuiFrame.createHead(
                GuiHeadCatalog.INFO_ORB,
                "&#C084FC&lOverview",
                List.of("&7Suit seal, gravity rules & containment status."),
                activeTab == TAB_OVERVIEW
        ));
        inventory.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[1], GemShopGuiFrame.createHead(
                GuiHeadCatalog.PITY_MILESTONES,
                "&#38BDF8&lMirrors",
                List.of("&7Corvus memory reflections discovered across town."),
                activeTab == TAB_MIRRORS
        ));
        inventory.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[2], GemShopGuiFrame.createHead(
                GuiHeadCatalog.CAT_MINING,
                "&#FACC15&lCrystals",
                List.of("&7Four-zone 3-stage shattering crystal ecology."),
                activeTab == TAB_CRYSTALS
        ));

        if (activeTab == TAB_OVERVIEW) {
            renderOverviewCanvas(suit, inAbyssal);
        } else if (activeTab == TAB_MIRRORS) {
            renderMirrorsCanvas();
        } else {
            renderCrystalsCanvas();
        }
    }

    private void renderOverviewCanvas(AbyssalArmorService.SuitStatus suit, boolean inAbyssal) {
        inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[0], GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_SHADOW_ORB,
                "&#8A00FF&lDive Suit",
                List.of(
                        "&7Status: " + (suit.complete() ? "&#55FF55Sealed (" + suit.tierLabel() + ")" : "&#FCA5A5Unsealed"),
                        suit.missingSlots().isEmpty()
                                ? "&7All 4 suit pieces verified for pressure."
                                : "&7Missing: &#FCA5A5" + String.join(", ", suit.missingSlots()),
                        "&7Required via LowerCity holes: &#FFFFFFhole1 & hole2"
                ),
                suit.complete()
        ));

        inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[1], GemShopGuiFrame.createHead(
                GuiHeadCatalog.CAT_LOWERCITY,
                "&#38BDF8&lMoon Physics",
                List.of(
                        "&7Gravity: &#BAE6FDLow Lunar Float (0.028)",
                        "&7Jump Arc: &#BAE6FDHigher Cavern Bounds",
                        "&7Sneak Descent: &#55FF55Hold Shift mid-air to drop fast"
                ),
                false
        ));

        inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[2], GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_CRIMSON_ORB,
                "&#F87171&lContainment",
                List.of(
                        "&7Inventory: &#FFFFFF100% Isolated Abyssal Loadout",
                        "&7Armor: &#FDE047Soul-bound while inside dimension",
                        "&7Sealed: &#FCA5A5/fly, Vaults, Warps, Void Warper & Skills"
                ),
                inAbyssal
        ));

        Set<String> foundMirrors = manager.getInventoryStore().getDiscoveredMirrors(viewer.getUniqueId());
        long memoryTotal = manager.getMirrorService().getMirrors().values().stream().filter(m -> !m.exitMirror).count();
        inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[3], GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_SPECTRAL,
                "&#C084FC&lMemory Progress",
                List.of(
                        "&7Mirrors Attuned: &#FFFFFF" + foundMirrors.size() + "/" + Math.max(0, memoryTotal),
                        "&7Interact with Mirrors in town to unlock Corvus's lore."
                ),
                !foundMirrors.isEmpty()
        ));
    }

    private void renderMirrorsCanvas() {
        Set<String> found = manager.getInventoryStore().getDiscoveredMirrors(viewer.getUniqueId());
        int idx = 0;
        for (AbyssalMirrorService.MirrorAnchor anchor : manager.getMirrorService().getMirrors().values()) {
            if (idx >= GemShopGuiFrame.CANVAS_SLOTS.length) break;
            boolean unlocked = anchor.exitMirror || found.contains(anchor.id);
            List<String> lore = new ArrayList<>();
            if (anchor.exitMirror) {
                lore.add("&7Type: &#C084FCExtraction Mirror");
                lore.add("&7Right-click this mirror to return to LowerCity.");
            } else if (unlocked) {
                lore.add("&7Status: &#55FF55Memory Attuned");
                for (String line : anchor.memoryLines) {
                    lore.add("&7" + line);
                }
            } else {
                lore.add("&7Status: &#94A3B8Undiscovered Reflection");
                lore.add("&7Explore Corvus's Sunken Town to locate this mirror.");
            }
            Location loc = anchor.toLocation();
            if (loc != null && viewer.hasPermission("dcessentials.admin")) {
                lore.add("&8Admin Pos: " + Math.round(loc.getX()) + ", " + Math.round(loc.getY()) + ", " + Math.round(loc.getZ()));
            }
            inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[idx++], GemShopGuiFrame.createHead(
                    unlocked ? GuiHeadCatalog.DROP_SPECTRAL : GuiHeadCatalog.EMPTY_FILTER,
                    (unlocked ? "&#C084FC&l" : "&#94A3B8&l") + anchor.title,
                    lore,
                    unlocked
            ));
        }
        if (idx == 0) {
            inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[0], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.EMPTY_FILTER,
                    "&#94A3B8&lNo Mirrors",
                    List.of("&7Admins can place Mirrors with /abyssal mirror add <id>."),
                    false
            ));
        }
    }

    private void renderCrystalsCanvas() {
        int idx = 0;
        for (AbyssalCrystalService.CrystalType ct : AbyssalCrystalService.CrystalType.values()) {
            if (idx >= GemShopGuiFrame.CANVAS_SLOTS.length) break;
            inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[idx++], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.DROP_AMETHYST_ORB,
                    ct.hex + "&l" + ct.label + " Crystal",
                    List.of(
                            "&7Zone: &#FFFFFF" + ct.zoneLabel,
                            "&7Shatter Stages: &#FDE0473 Hits (60s Regrow)",
                            "&7Drop: &#E2E8F0Purity-graded Shards (Prosp. & Tempo)"
                    ),
                    ct == AbyssalCrystalService.CrystalType.UMBRITE
            ));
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
        if (slot == GemShopGuiFrame.BOTTOM_CENTER_SLOT) {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            GemShopGuiFrame.navigate(viewer, "Abyssal", () -> new AbyssalMenuGUI(viewer, manager).getInventory(),
                    new AbyssalStashGUI(viewer, manager).getInventory());
            return;
        }
        for (int i = 0; i < 3; i++) {
            if (slot == GemShopGuiFrame.SIDEBAR_SLOTS[i] && activeTab != i) {
                activeTab = i;
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.65f, 1.15f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                return;
            }
        }
    }
}
