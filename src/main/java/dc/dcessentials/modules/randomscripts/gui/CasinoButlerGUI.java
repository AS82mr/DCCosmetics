package dc.dcessentials.modules.randomscripts.gui;

import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.randomscripts.CasinoButlerService;
import dc.dcessentials.modules.randomscripts.CasinoButlerService.ButlerSession;
import dc.dcessentials.modules.randomscripts.CasinoButlerService.CategoryType;
import dc.dcessentials.modules.randomscripts.CasinoButlerService.EffectSpec;
import dc.dcessentials.modules.randomscripts.CasinoButlerService.MenuItemSpec;
import dc.dcessentials.modules.randomscripts.CasinoButlerService.Section;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;

/**
 * Canonical 54-slot GemShop-framed Casino Butler Room-Service GUI.
 * Renders Cocktails, Champagne, Cuisine & Casino Chips with zero cursor resets,
 * pure AIR interior cutouts, uniform custom cube heads for UI chrome, authentic
 * consumables/chips for order items, and strict Bold discipline.
 */
public class CasinoButlerGUI implements DceGui, Listener {

    private static final Set<Integer> CANVAS_SLOT_SET = Set.of(
            10, 11, 12, 13, 14, 15,
            19, 20, 21, 22, 23, 24,
            28, 29, 30, 31, 32, 33,
            37, 38, 39, 40, 41, 42
    );

    private final CasinoButlerService service;
    private final @Nullable ButlerSession session;
    private final Section section;
    private final Player viewer;
    private final List<CategoryType> categories;
    private final Inventory inventory;
    private final Map<Integer, Consumer<ClickType>> slotActions = new HashMap<>();

    private int activeTabIndex;
    private int currentPage;
    private boolean cashoutMode = false;

    public CasinoButlerGUI() {
        this.service = null;
        this.session = null;
        this.section = Section.STANDARD;
        this.viewer = null;
        this.categories = Collections.emptyList();
        this.inventory = null;
    }

    public CasinoButlerGUI(CasinoButlerService service, @Nullable ButlerSession session,
                           Section section, Player viewer, int tabIndex) {
        this.service = service;
        this.session = session;
        this.section = section != null ? section : Section.STANDARD;
        this.viewer = viewer;
        this.categories = CasinoButlerService.getCategoriesForSection(this.section);
        this.activeTabIndex = Math.max(0, Math.min(this.categories.size() - 1, tabIndex));
        this.currentPage = 0;

        String hubLabel = switch (this.section) {
            case VIP -> "VIP Butler";
            case CLUB, DANCERS, CLUB_DANCERS -> "Club Hostess";
            case VIP_CLUB -> "VIP Hostess";
            case STANDARD -> "Butler";
        };
        String secLabel = switch (this.section) {
            case VIP -> "Lounge";
            case CLUB, DANCERS, CLUB_DANCERS -> "Nightclub";
            case VIP_CLUB -> "Private";
            case STANDARD -> "Service";
        };
        String secHex = this.section.hexColor();
        String title = GemShopGuiFrame.resolveTitle(viewer, hubLabel, secLabel, secHex);
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    public static void open(CasinoButlerService service, ButlerSession session, Player player, int tabIndex) {
        if (service == null || player == null || !player.isOnline()) return;
        GemShopGuiFrame.captureOpenParent(player);
        CasinoButlerGUI gui = new CasinoButlerGUI(service, session, session != null ? session.getSection() : Section.STANDARD, player, tabIndex);
        GemShopGuiFrame.transition(player, gui.getInventory());
    }

    public static void openPreview(CasinoButlerService service, Player player, Section section, int tabIndex) {
        if (service == null || player == null || !player.isOnline()) return;
        GemShopGuiFrame.captureOpenParent(player);
        CasinoButlerGUI gui = new CasinoButlerGUI(service, null, section, player, tabIndex);
        GemShopGuiFrame.transition(player, gui.getInventory());
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public void render() {
        slotActions.clear();
        if (cashoutMode) {
            renderCashoutTrayInitial();
            return;
        }
        CategoryType activeCategory = categories.get(activeTabIndex);
        GemShopGuiFrame.applyChrome(inventory, activeTabIndex, -1);

        // Slot 0: Hub Identity
        String titleName = switch (section) {
            case VIP -> "&#FACC15&lVIP Butler";
            case CLUB, DANCERS, CLUB_DANCERS -> "&#EC4899&lClub Girl";
            case VIP_CLUB -> "&#F43F5E&lVIP Club Girl";
            case STANDARD -> "&#0CBF93&lCasino Butler";
        };
        String serviceNote = switch (section) {
            case VIP -> "Private VIP Lounge Cellar & Kitchen";
            case CLUB, DANCERS, CLUB_DANCERS -> "Nightclub Floor Bar & Shots Service";
            case VIP_CLUB -> "Exclusive VIP Club Bottle & Shot Booths";
            case STANDARD -> "Main Floor Table Room Service";
        };
        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.CAT_CASINO,
                titleName,
                List.of(
                        " ",
                        "&7┃ " + serviceNote,
                        "&f┃ &7Category: " + activeCategory.hexColor() + activeCategory.label(),
                        "&f┃ &7Auto-departs after 30s idle."
                ),
                true
        ));

        // Slot 45: Guest Telemetry & Live Coin Balance
        double balance = service.getCoinBalance(viewer);
        String honorific = section.isVip()
                ? (section.isClub() ? service.resolveClubNicknameWord(viewer) : service.resolveHonorificWord(viewer))
                : "Guest";
        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#FDE68A&l" + honorific + " " + viewer.getName(),
                List.of(
                        " ",
                        "&7┃ Section: " + section.hexColor() + section.displayName(),
                        "&f┃ &7Coin Balance: &#FACC15$" + CasinoButlerService.formatMoney(balance)
                )
        ));

        // Slot 46: Close / Back button
        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
        slotActions.put(GemShopGuiFrame.BACK_SLOT, click -> {
            if (session != null) session.touchInteraction();
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            if (GemShopGuiFrame.hasBack(viewer)) {
                GemShopGuiFrame.goBack(viewer);
            } else {
                viewer.closeInventory();
            }
        });

        // Slot 49: Dismiss server early button (when summoned by NPC)
        if (session != null) {
            String dismissTitle = section.isClub() ? "&#FCA5A5&lDismiss Hostess" : "&#FCA5A5&lDismiss Butler";
            String dismissVerb = section.isClub() ? "send her back backstage." : "send the Butler back inside.";
            inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CANCEL_RED,
                    dismissTitle,
                    List.of(
                            " ",
                            "&7┃ Politely finish service now and",
                            "&f┃ &7" + dismissVerb,
                            " ",
                            "&eClick to dismiss!"
                    ),
                    false
            ));
            slotActions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, click -> {
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, 0.9f);
                viewer.closeInventory();
                service.beginExitSequence(session, null, false);
            });
        }

        // Slot 51: Cash Out Chips Switch (available on Standard & VIP Casino Butler menus)
        if (!section.isClub()) {
            inventory.setItem(GemShopGuiFrame.ADMIN_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.COINS_TREASURY,
                    "&#34D399&lCash Out Chips",
                    List.of(
                            " ",
                            "&7┃ Open the Chip Cash-Out Tray to",
                            "&f┃ &7turn any Vegas Casino Chips back",
                            "&f┃ &7into Coins instantly.",
                            " ",
                            "&eClick to switch to Cash Out!"
                    ),
                    false
            ));
            slotActions.put(GemShopGuiFrame.ADMIN_SLOT, click -> {
                if (session != null) session.touchInteraction();
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.25f);
                cashoutMode = true;
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }

        renderSidebar();
        renderItemsCanvas(activeCategory, balance);
    }

    private void renderCashoutTrayInitial() {
        GemShopGuiFrame.applyChrome(inventory, -1, -1);
        renderSidebar();
        renderCashoutControlsAndSummary();
    }

    public void refreshCashoutSummaryOnly() {
        if (!cashoutMode || viewer == null || !viewer.isOnline()) return;
        renderCashoutControlsAndSummary();
        viewer.updateInventory();
    }

    private void renderCashoutControlsAndSummary() {
        double trayTotal = 0.0;
        int chipCount = 0;
        for (int slot : GemShopGuiFrame.CANVAS_SLOTS) {
            ItemStack st = inventory.getItem(slot);
            if (st == null || st.getType().isAir()) continue;
            double val = service.evaluateVegasChip(st);
            if (val > 0.0) {
                trayTotal += val;
                chipCount += st.getAmount();
            }
        }

        // Slot 0: Tray Instructions
        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.COINS_TREASURY,
                "&#34D399&lChip Cash-Out Tray",
                List.of(
                        " ",
                        "&7┃ Place any Casino Chips into the",
                        "&f┃ &7open center slots, then click",
                        "&f┃ &#34D399Confirm Cash Out &7below!",
                        " ",
                        "&7┃ Chips Staged: &#FFFFFF" + chipCount + " &8(&#FACC15$" + CasinoButlerService.formatMoney(trayTotal) + "&8)"
                ),
                trayTotal > 0.0
        ));

        // Slot 45: Live Coin Balance
        double balance = service.getCoinBalance(viewer);
        String honorific = section.isVip() ? service.resolveHonorificWord(viewer) : "Guest";
        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#FDE68A&l" + honorific + " " + viewer.getName(),
                List.of(
                        " ",
                        "&7┃ Section: " + section.hexColor() + section.displayName(),
                        "&f┃ &7Coin Balance: &#FACC15$" + CasinoButlerService.formatMoney(balance)
                )
        ));

        // Slot 46: Return items safely & switch back to Buy Chips
        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
        slotActions.put(GemShopGuiFrame.BACK_SLOT, click -> {
            if (session != null) session.touchInteraction();
            returnCashoutItemsTo(viewer);
            cashoutMode = false;
            int chipsIdx = categories.indexOf(CategoryType.CHIPS);
            if (chipsIdx >= 0) activeTabIndex = chipsIdx;
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Slot 48: Quick-Load All Inv Chips into Tray
        inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_GOLD_ORB,
                "&#FACC15&lLoad All Inv Chips",
                List.of(
                        " ",
                        "&7┃ Moves all Vegas Casino Chips from",
                        "&f┃ &7your inventory into the tray.",
                        " ",
                        "&eClick to load chips!"
                ),
                false
        ));
        slotActions.put(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, click -> {
            if (session != null) session.touchInteraction();
            loadAllInventoryChipsIntoTray();
        });

        // Slot 49: Confirm Cash Out!
        boolean hasValue = trayTotal > 0.0;
        inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                hasValue ? GuiHeadCatalog.COINS_TREASURY : GuiHeadCatalog.CANCEL_RED,
                hasValue ? "&#34D399&lConfirm Cash Out" : "&#FCA5A5&lTray Empty",
                List.of(
                        " ",
                        "&7┃ Staged Chips: &#FFFFFF" + chipCount,
                        "&f┃ &7Total Payout: &#FACC15$" + CasinoButlerService.formatMoney(trayTotal),
                        " ",
                        hasValue ? "&eClick to cash out now!" : "&7Place chips in the center tray!"
                ),
                hasValue
        ));
        slotActions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, click -> {
            if (session != null) session.touchInteraction();
            confirmCashout();
        });

        // Slot 51: Bottom Switch back to Buy Chips Menu
        inventory.setItem(GemShopGuiFrame.ADMIN_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_RED_DICE,
                "&#38BDF8&lSwitch: Buy Chips",
                List.of(
                        " ",
                        "&7┃ Safely returns any tray chips and",
                        "&f┃ &7switches back to buying Chips.",
                        " ",
                        "&eClick to switch back!"
                ),
                false
        ));
        slotActions.put(GemShopGuiFrame.ADMIN_SLOT, click -> {
            if (session != null) session.touchInteraction();
            returnCashoutItemsTo(viewer);
            cashoutMode = false;
            int chipsIdx = categories.indexOf(CategoryType.CHIPS);
            if (chipsIdx >= 0) activeTabIndex = chipsIdx;
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.15f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });
    }

    private void loadAllInventoryChipsIntoTray() {
        ItemStack[] contents = viewer.getInventory().getStorageContents();
        int movedStacks = 0;
        for (int i = 0; i < contents.length; i++) {
            ItemStack st = contents[i];
            if (st == null || st.getType().isAir() || service.evaluateVegasChip(st) <= 0.0) continue;
            int emptyTraySlot = -1;
            for (int ts : GemShopGuiFrame.CANVAS_SLOTS) {
                ItemStack existing = inventory.getItem(ts);
                if (existing == null || existing.getType().isAir()) {
                    emptyTraySlot = ts;
                    break;
                }
            }
            if (emptyTraySlot < 0) break;
            inventory.setItem(emptyTraySlot, st.clone());
            viewer.getInventory().setItem(i, null);
            movedStacks++;
        }
        if (movedStacks > 0) {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.35f);
        } else {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.0f);
        }
        refreshCashoutSummaryOnly();
    }

    private void confirmCashout() {
        double totalPayout = 0.0;
        int totalChips = 0;
        List<ItemStack> nonChips = new ArrayList<>();

        for (int slot : GemShopGuiFrame.CANVAS_SLOTS) {
            ItemStack st = inventory.getItem(slot);
            if (st == null || st.getType().isAir()) continue;
            double val = service.evaluateVegasChip(st);
            if (val > 0.0) {
                totalPayout += val;
                totalChips += st.getAmount();
                inventory.setItem(slot, null);
            } else {
                nonChips.add(st.clone());
                inventory.setItem(slot, null);
            }
        }

        for (ItemStack extra : nonChips) {
            Map<Integer, ItemStack> left = viewer.getInventory().addItem(extra);
            for (ItemStack drop : left.values()) {
                viewer.getWorld().dropItemNaturally(viewer.getLocation(), drop);
            }
        }

        if (totalPayout <= 0.0) {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 0.95f);
            dc.dcessentials.core.util.DCMessage.sendWarning(viewer, "Place Vegas Casino Chips into the tray before clicking Confirm Cash Out.");
            refreshCashoutSummaryOnly();
            return;
        }

        if (!service.depositCoins(viewer, totalPayout)) {
            dc.dcessentials.core.util.DCMessage.sendError(viewer, "Could not complete deposit right now.");
            refreshCashoutSummaryOnly();
            return;
        }

        viewer.playSound(viewer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.45f);
        viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
        dc.dcessentials.core.util.DCMessage.sendGeneral(viewer,
                "Cashed out &#FFFFFF" + totalChips + "x Casino Chip(s) &#0CBF93for &#FACC15$"
                        + CasinoButlerService.formatMoney(totalPayout) + "&#0CBF93!");
        refreshCashoutSummaryOnly();
    }

    public void returnCashoutItemsTo(Player player) {
        if (player == null || inventory == null) return;
        for (int slot : GemShopGuiFrame.CANVAS_SLOTS) {
            ItemStack st = inventory.getItem(slot);
            if (st == null || st.getType().isAir()) continue;
            inventory.setItem(slot, null);
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(st);
            for (ItemStack drop : overflow.values()) {
                if (drop != null && !drop.getType().isAir()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), drop);
                }
            }
        }
    }

    private void renderSidebar() {
        for (int i = 0; i < categories.size() && i < GemShopGuiFrame.SIDEBAR_SLOTS.length; i++) {
            final int tabIdx = i;
            CategoryType ct = categories.get(i);
            boolean active = (!cashoutMode && activeTabIndex == i);
            int slot = GemShopGuiFrame.SIDEBAR_SLOTS[i];
            String tabHead = switch (ct) {
                case COCKTAILS -> GuiHeadCatalog.DROP_AMETHYST_ORB;
                case CHAMPAGNE -> GuiHeadCatalog.DROP_GOLD_ORB;
                case CUISINE -> GuiHeadCatalog.SHOP_CRATE;
                case CHIPS -> GuiHeadCatalog.DROP_RED_DICE;
                case SHOTS -> GuiHeadCatalog.DROP_CRIMSON_ORB;
            };
            String tabDesc = switch (ct) {
                case COCKTAILS -> "Handcrafted signature cocktails.";
                case CHAMPAGNE -> "Chilled vintages & celebratory bottles.";
                case CUISINE -> "Freshly seared plates & bar bites.";
                case CHIPS -> "Fresh stacks of Casino Chips.";
                case SHOTS -> "Chilled bar shots & fiery VIP shooters.";
            };
            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    tabHead,
                    ct.hexColor() + "&l" + ct.label(),
                    List.of(
                            " ",
                            "&7┃ " + tabDesc,
                            " ",
                            active ? "&#34D399Currently Viewing" : "&eClick to browse!"
                    ),
                    active
            ));
            slotActions.put(slot, click -> {
                if (session != null) session.touchInteraction();
                if (cashoutMode) {
                    returnCashoutItemsTo(viewer);
                    cashoutMode = false;
                    activeTabIndex = tabIdx;
                    currentPage = 0;
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else if (activeTabIndex != tabIdx) {
                    activeTabIndex = tabIdx;
                    currentPage = 0;
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    private void renderItemsCanvas(CategoryType cat, double playerBalance) {
        List<MenuItemSpec> items = service.getItemsForCategory(cat, section);
        int perPage = GemShopGuiFrame.CANVAS_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil((double) items.size() / perPage));
        if (currentPage >= totalPages) currentPage = totalPages - 1;
        if (currentPage < 0) currentPage = 0;

        int start = currentPage * perPage;
        for (int i = 0; i < perPage; i++) {
            int idx = start + i;
            if (idx >= items.size()) break;
            MenuItemSpec spec = items.get(idx);
            int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
            inventory.setItem(slot, buildPreviewIcon(spec, playerBalance));
            slotActions.put(slot, click -> {
                int qty;
                if (click == ClickType.SHIFT_RIGHT) {
                    ItemStack proto = service.buildDeliverableItem(spec, 1);
                    int stackMax = proto != null ? Math.max(1, proto.getMaxStackSize()) : 64;
                    qty = (cat == CategoryType.CHIPS) ? Math.min(64, stackMax) : Math.min(16, stackMax);
                } else {
                    qty = click.isRightClick() ? 5 : 1;
                }
                service.purchaseItem(viewer, session, section, spec, qty);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }

        if (totalPages > 1) {
            if (currentPage > 0) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.PREV_PAGE,
                        "&#38BDF8&lPrevious Page",
                        List.of(" ", "&7┃ Page " + currentPage + " / " + totalPages),
                        false
                ));
                slotActions.put(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, click -> {
                    if (session != null) session.touchInteraction();
                    currentPage--;
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                });
            }
            if (currentPage + 1 < totalPages) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.NEXT_PAGE,
                        "&#38BDF8&lNext Page",
                        List.of(" ", "&7┃ Page " + (currentPage + 2) + " / " + totalPages),
                        false
                ));
                slotActions.put(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, click -> {
                    if (session != null) session.touchInteraction();
                    currentPage++;
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                });
            }
        }
    }

    private ItemStack buildPreviewIcon(MenuItemSpec spec, double balance) {
        ItemStack icon = service.buildDeliverableItem(spec, 1);
        if (icon == null) {
            icon = new ItemStack(spec.material());
        } else {
            icon = icon.clone();
        }
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(spec.name()));
            List<String> lore = new ArrayList<>();
            lore.add(" ");
            for (String descLine : spec.description()) {
                lore.add("&7┃ &7" + descLine);
            }
            if (!spec.effects().isEmpty()) {
                lore.add(" ");
                for (EffectSpec eff : spec.effects()) {
                    lore.add("&f┃ &#34D399+" + CasinoButlerService.formatEffectName(eff.type()) + " "
                            + CasinoButlerService.romanNumeral(eff.amplifier() + 1)
                            + " &8(" + eff.durationSeconds() + "s)");
                }
            }
            double unitPrice = service.resolveEffectivePrice(viewer, section, spec.category(), spec.price());
            boolean canAfford = balance + 1e-6 >= unitPrice;
            lore.add(" ");
            if (spec.vipOnly()) {
                lore.add("&#FACC15Exclusive VIP Selection");
            }
            lore.add("&7┃ Unit Price: &#FACC15$" + CasinoButlerService.formatMoney(unitPrice)
                    + (canAfford ? " &#34D399(Affordable)" : " &#FCA5A5(Low Funds)"));
            lore.add("&f┃ &7Pack of 5: &#FDE68A$" + CasinoButlerService.formatMoney(unitPrice * 5.0));
            if (spec.category() == CategoryType.CHIPS) {
                lore.add("&f┃ &7Full Stack (64): &#FACC15$" + CasinoButlerService.formatMoney(unitPrice * 64.0));
            }
            lore.add(" ");
            lore.add("&eLeft-Click to order 1!");
            lore.add("&bRight-Click to order 5!");
            if (spec.category() == CategoryType.CHIPS) {
                lore.add("&#FACC15Shift+Right-Click to order 64!");
            }

            meta.lore(ColorUtil.toItemLore(lore));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            if (spec.glint()) {
                meta.setEnchantmentGlintOverride(true);
            }
            GemShopGuiFrame.markNoTooltipRewrite(meta);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CasinoButlerGUI gui)) return;
        if (gui.session != null) gui.session.touchInteraction();

        if (!gui.cashoutMode) {
            event.setCancelled(true);
            int raw = event.getRawSlot();
            if (raw < 0 || raw >= event.getView().getTopInventory().getSize()) return;
            Consumer<ClickType> action = gui.slotActions.get(raw);
            if (action != null) {
                action.accept(event.getClick());
            }
            return;
        }

        // Interactive Cash-Out Tray Mode
        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
            return;
        }

        int raw = event.getRawSlot();
        int topSize = event.getView().getTopInventory().getSize();
        if (raw >= topSize) {
            // Clicking inside player's bottom inventory
            if (event.isShiftClick()) {
                ItemStack clicked = event.getCurrentItem();
                if (clicked != null && !clicked.getType().isAir() && gui.service.evaluateVegasChip(clicked) <= 0.0) {
                    event.setCancelled(true);
                    if (event.getWhoClicked() instanceof Player p) {
                        p.sendActionBar(ColorUtil.toComponent("&#FCA5A5Only Vegas Casino Chips can be placed in the Cash-Out Tray!"));
                    }
                    return;
                }
            }
            scheduleCashoutRefresh(gui);
            return;
        }

        if (raw >= 0 && CANVAS_SLOT_SET.contains(raw)) {
            ItemStack cursor = event.getCursor();
            if (cursor != null && !cursor.getType().isAir() && gui.service.evaluateVegasChip(cursor) <= 0.0) {
                event.setCancelled(true);
                if (event.getWhoClicked() instanceof Player p) {
                    p.sendActionBar(ColorUtil.toComponent("&#FCA5A5Only Vegas Casino Chips can be placed in the Cash-Out Tray!"));
                }
                return;
            }
            if (event.getClick() == ClickType.NUMBER_KEY && event.getWhoClicked() instanceof Player p) {
                ItemStack hotbar = p.getInventory().getItem(event.getHotbarButton());
                if (hotbar != null && !hotbar.getType().isAir() && gui.service.evaluateVegasChip(hotbar) <= 0.0) {
                    event.setCancelled(true);
                    p.sendActionBar(ColorUtil.toComponent("&#FCA5A5Only Vegas Casino Chips can be placed in the Cash-Out Tray!"));
                    return;
                }
            }
            scheduleCashoutRefresh(gui);
            return;
        }

        event.setCancelled(true);
        Consumer<ClickType> action = gui.slotActions.get(raw);
        if (action != null) {
            action.accept(event.getClick());
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getInventory().getHolder() instanceof CasinoButlerGUI gui)) return;
        if (!gui.cashoutMode) {
            event.setCancelled(true);
            return;
        }
        boolean touchesTop = false;
        for (int raw : event.getRawSlots()) {
            if (raw < GemShopGuiFrame.SIZE) {
                touchesTop = true;
                if (!CANVAS_SLOT_SET.contains(raw)) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
        if (touchesTop && gui.service.evaluateVegasChip(event.getOldCursor()) <= 0.0) {
            event.setCancelled(true);
            return;
        }
        if (touchesTop) {
            scheduleCashoutRefresh(gui);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof CasinoButlerGUI gui)) return;
        if (gui.cashoutMode && event.getPlayer() instanceof Player p) {
            gui.returnCashoutItemsTo(p);
        }
    }

    private static void scheduleCashoutRefresh(CasinoButlerGUI gui) {
        if (gui.service == null || gui.service.getPlugin() == null || !gui.service.getPlugin().isEnabled()) return;
        Bukkit.getScheduler().runTask(gui.service.getPlugin(), gui::refreshCashoutSummaryOnly);
    }
}
