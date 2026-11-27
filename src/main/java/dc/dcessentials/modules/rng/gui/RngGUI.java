package dc.dcessentials.modules.rng.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.gui.ProfileGUI;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.clearance.ClearanceBracket;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.rng.RngManager;
import dc.dcessentials.modules.rng.RngModel;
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
 * GemShop-aligned 54-Slot Convergence RNG Matrix (/rng, /rngmeter):
 * - Canonical {@code mygui:gui_menu} frame via {@link GemShopGuiFrame}
 * - Pure category-scoped 24-slot AIR drop canvas starting at Slot 10
 * - Stationary 4-slot right sidebar with single LIME selection indicator
 * - Synchronized custom player heads & real custom-item drop previews
 * - All static controls cleanly anchored to the bottom purple rail
 */
public class RngGUI implements DceGui, Listener {

    private enum DropFilter {
        ALL("All Drops"),
        UNLOCKED("Unlocked Only"),
        READY_OR_SURGING("Ready & Soft-Pity");

        final String label;
        DropFilter(String label) { this.label = label; }
        DropFilter next() {
            DropFilter[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    private enum DropSort {
        DEFAULT("Table Order"),
        HIGHEST_PROGRESS("Highest Progress %"),
        LOWEST_GOAL("Lowest XP Goal");

        final String label;
        DropSort(String label) { this.label = label; }
        DropSort next() {
            DropSort[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    private final Player viewer;
    private String categoryId;
    private int sidebarOffset;
    private int dropPage;
    private DropFilter dropFilter = DropFilter.ALL;
    private DropSort dropSort = DropSort.DEFAULT;
    private final Inventory inventory;

    private final Map<Integer, String> slotToCategory = new HashMap<>();
    private final Map<Integer, RngModel.Drop> slotToDrop = new HashMap<>();
    private boolean hasNextDropPage = false;

    public RngGUI() {
        this.viewer = null;
        this.categoryId = "general";
        this.sidebarOffset = 0;
        this.dropPage = 0;
        this.inventory = null;
    }

    public RngGUI(Player viewer, String categoryId, int catPage) {
        this.viewer = viewer;
        this.categoryId = (categoryId != null && !categoryId.isBlank()) ? categoryId.toLowerCase(Locale.ROOT) : "general";
        this.sidebarOffset = Math.max(0, catPage * GemShopGuiFrame.SIDEBAR_SLOTS.length);
        this.dropPage = 0;

        String title = GemShopGuiFrame.resolveTitle(viewer, "RNG", "Convergence", "&#D946EF");
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        syncSidebarToCategory();
        render();
    }

    public static void open(Player player, String categoryId) {
        if (player == null) return;
        GemShopGuiFrame.captureOpenParent(player);
        RngGUI gui = new RngGUI(player, categoryId, 0);
        GemShopGuiFrame.transition(player, gui.getInventory());
    }

    public String getCategoryId() {
        return categoryId;
    }

    private void syncSidebarToCategory() {
        RngManager mgr = DCCosmetics.getInstance().getRngManager();
        if (mgr == null) return;
        List<RngModel.Category> cats = new ArrayList<>(mgr.getCategories().values());
        for (int i = 0; i < cats.size(); i++) {
            if (cats.get(i).getId().equalsIgnoreCase(categoryId)) {
                int maxStart = Math.max(0, cats.size() - GemShopGuiFrame.SIDEBAR_SLOTS.length);
                sidebarOffset = Math.min(maxStart, Math.max(0, i - 1));
                break;
            }
        }
    }

    private void render() {
        slotToCategory.clear();
        slotToDrop.clear();

        RngManager mgr = DCCosmetics.getInstance().getRngManager();
        if (mgr == null) return;

        List<RngModel.Category> allCats = new ArrayList<>(mgr.getCategories().values());
        if (allCats.isEmpty()) return;

        if (!mgr.getCategories().containsKey(categoryId)) {
            categoryId = allCats.get(0).getId();
        }

        int maxSidebarStart = Math.max(0, allCats.size() - GemShopGuiFrame.SIDEBAR_SLOTS.length);
        sidebarOffset = Math.max(0, Math.min(maxSidebarStart, sidebarOffset));

        int activeSidebarIdx = -1;
        for (int i = 0; i < GemShopGuiFrame.SIDEBAR_SLOTS.length; i++) {
            int idx = sidebarOffset + i;
            if (idx < allCats.size() && allCats.get(idx).getId().equalsIgnoreCase(categoryId)) {
                activeSidebarIdx = i;
                break;
            }
        }

        GemShopGuiFrame.applyChrome(inventory, activeSidebarIdx, -1);

        UUID u = viewer.getUniqueId();
        int catXp = mgr.getCategoryXp(u, categoryId);
        RngModel.Category activeCat = mgr.getCategories().get(categoryId);
        String activeCatName = activeCat != null ? activeCat.getName() : categoryId;
        String activeCatHex = activeCat != null ? activeCat.getHexColor() : "&#D946EF";
        RngManager.LuckBreakdown luck = mgr.getLuckBreakdown(viewer);
        var dcXp = DCCosmetics.getInstance().getDcXpService();
        int clearanceLvl = dcXp != null ? dcXp.getLevel(viewer) : 1;
        double luckMult = 1.0 + (luck.totalPct() / 100.0);

        String selDropId = mgr.getSelectedDrop(u, categoryId);
        RngModel.Drop selDrop = selDropId != null ? mgr.getDrop(categoryId, selDropId) : null;

        // Slot 0: Hub Identity & Quick Target Status
        List<String> hubLore = new ArrayList<>();
        hubLore.add(" ");
        hubLore.add("&7┃ Active Pool: " + activeCatHex + activeCatName);
        hubLore.add("&f┃ &7Stored Pool XP: &#D946EF" + String.format(Locale.US, "%,d XP", catXp));
        if (selDrop != null) {
            double selRatio = Math.min(1.0, (double) catXp / Math.max(1, selDrop.getGoalXp()));
            String selBar = FontImageUtil.buildSegmentedBar("prog_bar", selRatio, 10);
            hubLore.add("&f┃ &7Attuned Target: " + selDrop.getDisplayName());
            hubLore.add("&f┃ &7Target Meter: " + selBar + " &f" + (int) Math.round(selRatio * 100.0) + "%");
            hubLore.add(" ");
            hubLore.add("&#FDE047Shift-Click: Clear Attuned Target (keeps XP)");
        } else {
            hubLore.add("&f┃ &7Attuned Target: &8None Selected");
        }
        hubLore.add(" ");
        hubLore.add("&#FCA5A5Left-Click: Return to Profile");
        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.HUB_CUBE,
                "&#84E2CD&lConvergence Engine",
                hubLore,
                selDrop != null
        ));

        // Sidebar UP (8) & DOWN (53) ONLY when > 4 categories
        if (allCats.size() > GemShopGuiFrame.SIDEBAR_SLOTS.length) {
            int endRange = Math.min(allCats.size(), sidebarOffset + GemShopGuiFrame.SIDEBAR_SLOTS.length);
            inventory.setItem(GemShopGuiFrame.SIDEBAR_UP_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.UP_ARROW,
                    "&#F59E0B&l▲ UP",
                    List.of(
                            " ",
                            "&7┃ Showing Categories &f" + (sidebarOffset + 1) + "–" + endRange + " &7of &f" + allCats.size(),
                            " ",
                            "&#FDE047Click to scroll up!"
                    ),
                    false
            ));
            inventory.setItem(GemShopGuiFrame.SIDEBAR_DOWN_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.DOWN_ARROW,
                    "&#F59E0B&l▼ DOWN",
                    List.of(
                            " ",
                            "&7┃ Showing Categories &f" + (sidebarOffset + 1) + "–" + endRange + " &7of &f" + allCats.size(),
                            " ",
                            "&#FDE047Click to scroll down!"
                    ),
                    false
            ));
        }

        // Right Category Sidebar (17, 26, 35, 44)
        for (int i = 0; i < GemShopGuiFrame.SIDEBAR_SLOTS.length; i++) {
            int catIdx = sidebarOffset + i;
            if (catIdx >= allCats.size()) break;
            RngModel.Category c = allCats.get(catIdx);
            int slot = GemShopGuiFrame.SIDEBAR_SLOTS[i];
            slotToCategory.put(slot, c.getId());

            boolean isSelectedCat = c.getId().equalsIgnoreCase(categoryId);
            int cXp = mgr.getCategoryXp(u, c.getId());
            String cSelId = mgr.getSelectedDrop(u, c.getId());
            RngModel.Drop cSel = cSelId != null ? mgr.getDrop(c.getId(), cSelId) : null;
            int tableSize = mgr.getDropTables().getOrDefault(c.getId(), Collections.emptyList()).size();

            String headTex = (c.getHeadTexture() != null && !c.getHeadTexture().isBlank())
                    ? c.getHeadTexture() : GuiHeadCatalog.defaultCategoryHead(c.getId());

            List<String> lore = new ArrayList<>();
            lore.add(" ");
            lore.add("&7┃ Status: " + FontImageUtil.tag(isSelectedCat ? "state_active" : "state_parked"));
            lore.add("&f┃ &7Stored XP: &#D946EF" + String.format(Locale.US, "%,d XP", cXp));
            lore.add("&f┃ &7Attuned: " + (cSel != null ? cSel.getDisplayName() : "&8None Selected"));
            lore.add("&f┃ &7Drops: &f" + tableSize);
            if (c.getDescription() != null && !c.getDescription().isBlank()) {
                lore.add(" ");
                lore.add("&7" + c.getDescription());
            }
            lore.add(" ");
            lore.add(isSelectedCat ? "&#34D399Currently selected category!" : "&#FDE047Click to open category!");

            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    headTex,
                    c.getHexColor() + "&l" + c.getName(),
                    lore,
                    isSelectedCat
            ));
        }

        // Pure 24-Slot AIR Canvas (10..15, 19..24, 28..33, 37..42)
        List<RngModel.Drop> rawDrops = mgr.getDropTables().getOrDefault(categoryId, Collections.emptyList());
        List<RngModel.Drop> drops = new ArrayList<>();
        for (RngModel.Drop d : rawDrops) {
            boolean met = clearanceLvl >= d.getMinClearanceLevel();
            double r = (double) catXp / Math.max(1, d.getGoalXp());
            if (dropFilter == DropFilter.UNLOCKED && !met) continue;
            if (dropFilter == DropFilter.READY_OR_SURGING && !(met && r >= 0.60)) continue;
            drops.add(d);
        }

        if (dropSort == DropSort.HIGHEST_PROGRESS) {
            drops.sort(Comparator.comparingDouble((RngModel.Drop d) -> (double) catXp / Math.max(1, d.getGoalXp())).reversed());
        } else if (dropSort == DropSort.LOWEST_GOAL) {
            drops.sort(Comparator.comparingInt(RngModel.Drop::getGoalXp));
        }

        int canvasCap = GemShopGuiFrame.CANVAS_SLOTS.length;
        int totalDropPages = Math.max(1, (int) Math.ceil((double) drops.size() / canvasCap));
        this.dropPage = Math.max(0, Math.min(totalDropPages - 1, this.dropPage));
        this.hasNextDropPage = (this.dropPage + 1) < totalDropPages;
        int dStart = this.dropPage * canvasCap;

        if (drops.isEmpty()) {
            inventory.setItem(21, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.EMPTY_FILTER,
                    "&7No Drops Match Filter",
                    List.of(
                            " ",
                            "&7┃ Active Filter: &#FDE047" + dropFilter.label,
                            "&f┃ &7Category: " + activeCatHex + activeCatName,
                            " ",
                            "&#FDE047Use the Filter & Sort button below to reset."
                    ),
                    false
            ));
        } else {
            for (int i = 0; i < canvasCap && (dStart + i) < drops.size(); i++) {
                RngModel.Drop drop = drops.get(dStart + i);
                int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
                slotToDrop.put(slot, drop);

                boolean isSelected = drop.getDropId().equalsIgnoreCase(selDropId);
                boolean clearanceMet = clearanceLvl >= drop.getMinClearanceLevel();
                int goalXp = drop.getGoalXp();
                double ratio = Math.min(1.0, (double) catXp / Math.max(1, goalXp));
                int pct = (int) Math.min(100, Math.round(ratio * 100.0));
                double meterMult = isSelected ? mgr.computeSelectedMultiplier(drop, catXp) : 1.0;
                double effChance = Math.min(100.0, drop.getBaseChancePct() * meterMult * luckMult);
                String bar = FontImageUtil.buildSegmentedBar("prog_bar", ratio, 10);

                boolean softPityActive = drop.isSoftPityEnabled() && ratio >= 0.60 && isSelected;
                String stateTag;
                if (!clearanceMet) {
                    stateTag = FontImageUtil.tag("state_locked");
                } else if (ratio >= 1.0) {
                    stateTag = FontImageUtil.tag("state_ready");
                } else if (softPityActive) {
                    stateTag = FontImageUtil.tag("state_surging");
                } else if (isSelected) {
                    stateTag = FontImageUtil.tag("state_active");
                } else {
                    stateTag = FontImageUtil.tag("state_parked");
                }

                List<String> lore = new ArrayList<>();
                lore.add(" ");
                lore.add("&7┃ State: " + stateTag);
                lore.add("&f┃ &7Base Rate: &f" + String.format(Locale.US, "%.4f%%", drop.getBaseChancePct()));
                lore.add("&f┃ &7Meter Multiplier: &#FBBF24" + String.format(Locale.US, "%.2fx", meterMult)
                        + (softPityActive ? " &#FDE047(Soft-Pity!)" : ""));
                lore.add("&f┃ &7Effective Odds: &#34D399" + String.format(Locale.US, "%.4f%%", effChance));
                lore.add(" ");
                lore.add("&7┃ Meter: " + bar + " &f" + String.format(Locale.US, "%,d", catXp)
                        + "&7/&f" + String.format(Locale.US, "%,d", goalXp) + " &8(" + pct + "%)");
                if (drop.getMinClearanceLevel() > 1) {
                    lore.add("&f┃ &7Req. Clearance: " + (clearanceMet ? "&#34D399" : "&#EF4444") + "Lv." + drop.getMinClearanceLevel());
                }
                lore.add(" ");
                if (isSelected) {
                    lore.add("&#34D399Left-Click: &7Detach Attuned Target");
                } else {
                    lore.add("&#FDE047Left-Click: &7Attune Meter to this drop");
                }
                lore.add("&#38BDF8Right-Click: &7Simulate 250 live rolls!");

                ItemStack icon = GuiHeadCatalog.resolveRewardPreviewIcon(
                        drop.getRewardType(),
                        drop.getRewardId(),
                        drop.getHeadTexture(),
                        GuiHeadCatalog.defaultDropHead(categoryId, drop.getDropId()),
                        drop.getIcon()
                );
                GemShopGuiFrame.applyMeta(icon, drop.getDisplayName(), lore, isSelected);
                inventory.setItem(slot, icon);
            }
        }

        // Slot 45: Player Telemetry Skull (Clearance + Full Convergence Luck Breakdown)
        ClearanceBracket bracket = ClearanceBracket.fromLevel(clearanceLvl);
        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#84E2CD&l" + viewer.getName() + " &8| &#D946EFTelemetry",
                List.of(
                        " ",
                        "&7┃ Clearance: " + FontImageUtil.clearanceTag(clearanceLvl) + " " + bracket.getColor() + "Lv." + clearanceLvl,
                        "&f┃ &7Clearance Luck: &#84E2CD+" + fmt(luck.clearanceLuckPct()) + "%",
                        "&f┃ &7Prosperity Stat: &#FBBF24+" + fmt(luck.prosperityLuckPct()) + "%",
                        "&f┃ &7Active Companion: &#A855F7+" + fmt(luck.companionLuckPct()) + "%",
                        "&f┃ &7Total Convergence Luck: &#34D399+" + fmt(luck.totalPct()) + "%",
                        " ",
                        "&8Right-Click any drop to simulate 250 rolls!"
                )
        ));

        // Bottom Static Utility Rail (46..52)
        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));

        if (totalDropPages > 1) {
            if (this.dropPage > 0) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.PREV_PAGE,
                        "&#38BDF8&l« Previous Page (" + this.dropPage + "/" + totalDropPages + ")",
                        List.of(" ", "&7┃ View previous drops in this pool."),
                        false
                ));
            }
            if (this.dropPage + 1 < totalDropPages) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.NEXT_PAGE,
                        "&#38BDF8&lNext Page (" + (this.dropPage + 2) + "/" + totalDropPages + ") »",
                        List.of(" ", "&7┃ View remaining drops in this pool."),
                        false
                ));
            }
        }

        inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.FILTER_SORT,
                "&#FBBF24&lFilter & Sort Drops",
                List.of(
                        " ",
                        "&7┃ Filter: &#34D399" + dropFilter.label,
                        "&f┃ &7Sort: &#38BDF8" + dropSort.label,
                        " ",
                        "&#FDE047Left-Click: &7Cycle Filter",
                        "&#38BDF8Right-Click: &7Cycle Sort Order",
                        "&cShift-Click: &7Reset Both"
                ),
                dropFilter != DropFilter.ALL || dropSort != DropSort.DEFAULT
        ));

        if (viewer.hasPermission("dragoncote.admin") || viewer.hasPermission("dcessentials.admin")) {
            inventory.setItem(GemShopGuiFrame.ADMIN_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.ADMIN_EDITOR,
                    "&#F59E0B&lEdit Drop Tables",
                    List.of(" ", "&7┃ Open in-game RNG table editor."),
                    false
            ));
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof RngGUI gui)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player clicker)) return;

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;

        RngManager mgr = DCCosmetics.getInstance().getRngManager();
        if (mgr == null) return;

        if (slot == GemShopGuiFrame.BACK_SLOT) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.goBack(clicker);
            return;
        }
        if (slot == GemShopGuiFrame.HUB_SLOT) {
            if (event.isShiftClick()) {
                String curSel = mgr.getSelectedDrop(clicker.getUniqueId(), gui.categoryId);
                if (curSel != null) {
                    mgr.setSelectedDrop(clicker.getUniqueId(), gui.categoryId, "none");
                    clicker.playSound(clicker.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.7f, 1.2f);
                    DCMessage.sendGeneral(clicker, "Cleared Convergence Target in &#FFFFFF" + gui.categoryId + "&#0CBF93 (Pool XP preserved).");
                    GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
                }
            }
            return;
        }
        if (slot == GemShopGuiFrame.ADMIN_SLOT
                && (clicker.hasPermission("dragoncote.admin") || clicker.hasPermission("dcessentials.admin"))) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            final String backCat = gui.categoryId;
            GemShopGuiFrame.navigate(clicker, "RNG",
                    () -> new RngGUI(clicker, backCat, 0).getInventory(),
                    new RngAdminGUI(clicker, gui.categoryId, null).getInventory());
            return;
        }
        if (slot == GemShopGuiFrame.SIDEBAR_UP_SLOT && mgr.getCategories().size() > GemShopGuiFrame.SIDEBAR_SLOTS.length) {
            int maxStart = Math.max(0, mgr.getCategories().size() - GemShopGuiFrame.SIDEBAR_SLOTS.length);
            gui.sidebarOffset = gui.sidebarOffset > 0 ? gui.sidebarOffset - 1 : maxStart;
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.65f, 1.3f);
            GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            return;
        }
        if (slot == GemShopGuiFrame.SIDEBAR_DOWN_SLOT && mgr.getCategories().size() > GemShopGuiFrame.SIDEBAR_SLOTS.length) {
            int maxStart = Math.max(0, mgr.getCategories().size() - GemShopGuiFrame.SIDEBAR_SLOTS.length);
            gui.sidebarOffset = gui.sidebarOffset < maxStart ? gui.sidebarOffset + 1 : 0;
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.65f, 1.1f);
            GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            return;
        }
        if (slot == GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT && gui.dropPage > 0) {
            gui.dropPage--;
            clicker.playSound(clicker.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.15f);
            GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            return;
        }
        if (slot == GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT && gui.hasNextDropPage) {
            gui.dropPage++;
            clicker.playSound(clicker.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.15f);
            GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            return;
        }
        if (slot == GemShopGuiFrame.BOTTOM_CENTER_SLOT) {
            if (event.isShiftClick()) {
                gui.dropFilter = DropFilter.ALL;
                gui.dropSort = DropSort.DEFAULT;
            } else if (event.isRightClick()) {
                gui.dropSort = gui.dropSort.next();
            } else {
                gui.dropFilter = gui.dropFilter.next();
            }
            gui.dropPage = 0;
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            return;
        }

        String clickedCat = gui.slotToCategory.get(slot);
        if (clickedCat != null) {
            if (!clickedCat.equalsIgnoreCase(gui.categoryId)) {
                gui.categoryId = clickedCat;
                gui.dropPage = 0;
                clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            }
            return;
        }

        RngModel.Drop drop = gui.slotToDrop.get(slot);
        if (drop != null) {
            ClickType click = event.getClick();
            if (click.isRightClick()) {
                int hits = mgr.simulateRolls(clicker, drop, 250);
                double simPct = (hits / 250.0) * 100.0;
                clicker.playSound(clicker.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.45f);
                DCMessage.sendInfo(clicker, "Simulated &#FFFFFF250 &#BAE6FDlive rolls for " + drop.getDisplayName()
                        + " &#BAE6FD→ &#34D399" + hits + " hits &#84E2CD(" + String.format(Locale.US, "%.2f%%", simPct) + ")&#BAE6FD.");
                return;
            }

            String curSel = mgr.getSelectedDrop(clicker.getUniqueId(), gui.categoryId);
            if (drop.getDropId().equalsIgnoreCase(curSel)) {
                mgr.setSelectedDrop(clicker.getUniqueId(), gui.categoryId, "none");
                clicker.playSound(clicker.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.7f, 1.2f);
                DCMessage.sendGeneral(clicker, "Detached target " + drop.getDisplayName() + " &#0CBF93(Category XP preserved).");
            } else {
                mgr.setSelectedDrop(clicker.getUniqueId(), gui.categoryId, drop.getDropId());
                clicker.playSound(clicker.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN, 0.8f, 1.4f);
                DCMessage.sendGeneral(clicker, "Attuned Convergence Meter to " + drop.getDisplayName() + "&#0CBF93!");
            }
            GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
        }
    }

    public void open() {
        if (viewer != null && inventory != null) {
            viewer.openInventory(inventory);
        }
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private static String fmt(double val) {
        if (Math.abs(val - Math.rint(val)) < 1e-4) {
            return String.valueOf((long) Math.rint(val));
        }
        return String.format(Locale.US, "%.1f", val);
    }
}
