package dc.dcessentials.modules.randomscripts.gui;

import dc.dcessentials.core.database.DatabaseManager.DancerPoleTipRecord;
import dc.dcessentials.core.database.DatabaseManager.DancerTipRecord;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.randomscripts.CasinoDancerService;
import dc.dcessentials.modules.randomscripts.CasinoDancerService.ActiveDancer;
import dc.dcessentials.modules.randomscripts.CasinoDancerService.ChipStackEntry;
import dc.dcessentials.modules.randomscripts.CasinoDancerService.DancerEarningsSummary;
import dc.dcessentials.modules.randomscripts.CasinoDancerService.EncoreMove;
import dc.dcessentials.modules.randomscripts.CasinoDancerService.PatronBuffState;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.function.Consumer;

/**
 * 54-slot GemShop-framed interactive menu for Nightclub &amp; VIP Stage Pole Performers.
 * Tabs:
 *  0: Tip Chips    - Tip carried Casino Chips directly (or drop them on stage for crouch-pickup)
 *  1: Request Move - Command live pole choreography &amp; Trio Spotlight Finale
 *  2: Top Patrons  - Persistent Stage Muse leaderboard (SQLite / MySQL)
 *  3: Stage Perks  - Tiered Luck buffs, Club Bar Discounts &amp; Keepsakes overview
 */
public class CasinoDancerGUI implements DceGui, Listener {

    private static final String[] TAB_LABELS = {"Tip Chips", "Request Move", "Top Patrons", "Stage Perks"};
    private static final String[] TAB_HEADS = {
            GuiHeadCatalog.DROP_GOLD_ORB,
            GuiHeadCatalog.DROP_AMETHYST_ORB,
            GuiHeadCatalog.CAT_CASINO,
            GuiHeadCatalog.SYNERGY_LUCK
    };
    private static final String[] TAB_HEX = {"&#FACC15", "&#EC4899", "&#38BDF8", "&#34D399"};
    private static final String[] TAB_DESC = {
            "Tip carried Casino Chips or toss them onto the stage!",
            "Request live pole choreography and Trio Show spotlights.",
            "Server-wide Stage Muse & high-roller patron leaderboard.",
            "Explore Luck buffs, Club Bar discounts & keepsake gifts."
    };

    private final CasinoDancerService service;
    private final ActiveDancer dancer;
    private final Player viewer;
    private final Inventory inventory;
    private final Map<Integer, Consumer<ClickType>> slotActions = new HashMap<>();

    private int activeTabIndex;
    private @org.jetbrains.annotations.Nullable String selectedDancerFilter = null; // null = All Performers

    public CasinoDancerGUI() {
        this.service = null;
        this.dancer = null;
        this.viewer = null;
        this.inventory = null;
    }

    public CasinoDancerGUI(CasinoDancerService service, ActiveDancer dancer, Player viewer, int tabIndex) {
        this.service = service;
        this.dancer = dancer;
        this.viewer = viewer;
        this.activeTabIndex = Math.max(0, Math.min(TAB_LABELS.length - 1, tabIndex));

        String rawName = dancer != null
                ? ChatColor.stripColor(ColorUtil.colorize(dancer.getActiveDisplayName()))
                : "Performer";
        String secHex = dancer != null ? dancer.getStation().getStyle().hexColor() : "&#EC4899";
        String secSub = (dancer != null && dancer.getStation().getStyle().isVipOnly()) ? "VIP Stage" : "Club Stage";
        String title = GemShopGuiFrame.resolveTitle(viewer, rawName, secSub, secHex);
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    public static void open(CasinoDancerService service, ActiveDancer dancer, Player player, int tabIndex) {
        if (service == null || dancer == null || player == null || !player.isOnline()) return;
        GemShopGuiFrame.captureOpenParent(player);
        CasinoDancerGUI gui = new CasinoDancerGUI(service, dancer, player, tabIndex);
        GemShopGuiFrame.transition(player, gui.getInventory());
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public void render() {
        slotActions.clear();
        GemShopGuiFrame.applyChrome(inventory, activeTabIndex, -1);

        var station = dancer.getStation();
        String secHex = station.getStyle().hexColor();

        ActiveDancer coPartner = service.getCoDancerOnSamePole(dancer);
        boolean dualOnPole = (coPartner != null);
        String hubTitle = dualOnPole
                ? dancer.getActiveDisplayName() + " &7& " + coPartner.getActiveDisplayName()
                : dancer.getActiveDisplayName();

        // Slot 0: Performer Identity (dynamically shows Stage/Performer Revenue on Top Patrons tab!)
        List<String> hubLore = new ArrayList<>();
        hubLore.add(" ");
        hubLore.add("&7┃ Stage: " + secHex + station.getStyle().displayName());
        if (dualOnPole) {
            hubLore.add("&f┃ &7Lineup: &#EC48992 Girls on Pole (2x Dual Moves!)");
        }
        hubLore.add("&f┃ &7Tab: " + TAB_HEX[activeTabIndex] + TAB_LABELS[activeTabIndex]);
        if (activeTabIndex == 2) {
            List<DancerEarningsSummary> summaries = service.getDancerSummaries();
            if (selectedDancerFilter == null) {
                hubLore.add("&f┃ &7Filter: &#34D399All Performers");
                hubLore.add("&f┃ &7Total Stage Revenue: &#FACC15$" + CasinoDancerService.formatMoney(service.getTotalStageRevenue()));
            } else {
                DancerEarningsSummary activeSum = summaries.stream()
                        .filter(s -> s.dancerId().equalsIgnoreCase(selectedDancerFilter))
                        .findFirst().orElse(null);
                String filtName = activeSum != null ? activeSum.displayName() : selectedDancerFilter;
                double earned = activeSum != null ? activeSum.totalEarned() : 0.0;
                int count = activeSum != null ? activeSum.tipCount() : 0;
                hubLore.add("&f┃ &7Filter: &#EC4899" + filtName);
                hubLore.add("&f┃ &7Dancer Revenue: &#FACC15$" + CasinoDancerService.formatMoney(earned) + " &8(" + count + " tips)");
            }
        } else {
            hubLore.add("&f┃ &7Drop Casino Chips by the pole to watch");
            hubLore.add("&f┃ &7her dash over, crouch & scoop them up!");
        }

        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.CAT_CASINO,
                hubTitle,
                hubLore,
                true
        ));

        // Slot 45: Guest Telemetry, Encore Credits & Stage Favor Status
        double heldTotal = service.getTotalInventoryChipsValue(viewer);
        DancerTipRecord rec = service.getPlayerTipRecord(viewer.getUniqueId());
        double lifetime = rec != null ? rec.totalTipped() : 0.0;
        PatronBuffState buff = service.getPatronBuff(viewer.getUniqueId());
        int credits = service.getEncoreCredits(viewer.getUniqueId());
        String buffLine = (buff != null && buff.isActive())
                ? "&#34D399+" + (int) buff.discountPct() + "% Bar Discount &7(" + formatSec(buff.remainingSeconds()) + ")"
                : "&7Tip $500+ chips to unlock Club Bar discounts";

        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#FDE68A&l" + service.resolveClubNicknameWord(viewer) + " " + viewer.getName(),
                List.of(
                        " ",
                        "&7┃ Carried Chips: &#FACC15$" + CasinoDancerService.formatMoney(heldTotal),
                        "&f┃ &7Lifetime Tipped: &#EC4899$" + CasinoDancerService.formatMoney(lifetime),
                        "&f┃ &7Encore Credits: &#38BDF8" + credits + " &7free move(s) <= $4,000",
                        "&f┃ &7Club Favor: " + buffLine
                )
        ));

        // Slot 46: Mandatory Back / Close button
        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
        slotActions.put(GemShopGuiFrame.BACK_SLOT, click -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            if (GemShopGuiFrame.hasBack(viewer)) {
                GemShopGuiFrame.goBack(viewer);
            } else {
                viewer.closeInventory();
            }
        });

        renderSidebar();

        switch (activeTabIndex) {
            case 0 -> renderTipChipsTab(heldTotal);
            case 1 -> renderEncoreMovesTab(credits);
            case 2 -> renderLeaderboardTab();
            case 3 -> renderPerksTab(buff, credits);
        }
    }

    private void renderSidebar() {
        for (int i = 0; i < TAB_LABELS.length; i++) {
            final int tabIdx = i;
            boolean active = (activeTabIndex == i);
            int slot = GemShopGuiFrame.SIDEBAR_SLOTS[i];
            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    TAB_HEADS[i],
                    TAB_HEX[i] + "&l" + TAB_LABELS[i],
                    List.of(
                            " ",
                            "&7┃ " + TAB_DESC[i],
                            " ",
                            active ? "&#34D399Currently Viewing" : "&eClick to switch!"
                    ),
                    active
            ));
            slotActions.put(slot, click -> {
                if (activeTabIndex != tabIdx) {
                    activeTabIndex = tabIdx;
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    private void renderTipChipsTab(double heldTotal) {
        List<ChipStackEntry> chips = service.getInventoryChipEntries(viewer);
        if (chips.isEmpty()) {
            inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[0], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.DROP_RED_DICE,
                    "&#FDE047&lNo Casino Chips Carried",
                    List.of(
                            " ",
                            "&7┃ You aren't holding any Casino Chips right now.",
                            "&f┃ &7Purchase chips from any table Butler bell",
                            "&f┃ &7on the main floor, or via &#FFFFFF/casino&7!",
                            " ",
                            "&f┃ &7Tip: Toss chips onto the stage with &#FFFFFFQ",
                            "&f┃ &7for the instant crouch-pickup show!"
                    ),
                    false
            ));
            return;
        }

        int max = Math.min(GemShopGuiFrame.CANVAS_SLOTS.length, chips.size());
        for (int i = 0; i < max; i++) {
            ChipStackEntry entry = chips.get(i);
            int slot = GemShopGuiFrame.CANVAS_SLOTS[i];

            ItemStack icon = entry.stack().clone();
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                String origName = meta.hasDisplayName() && meta.displayName() != null
                        ? null
                        : ("&#FACC15&l$" + CasinoDancerService.formatMoney(entry.unitValue()) + " Casino Chip");
                if (origName != null) {
                    meta.displayName(ColorUtil.toItemComponent(origName));
                }
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                lore.add("&7┃ Stack Amount: &#FFFFFF" + entry.amount() + "x");
                lore.add("&f┃ &7Single Value: &#FACC15$" + CasinoDancerService.formatMoney(entry.unitValue()));
                lore.add("&f┃ &7Whole Stack: &#34D399$" + CasinoDancerService.formatMoney(entry.totalValue()));
                lore.add(" ");
                lore.add("&eLeft-Click to tip 1x!");
                if (entry.amount() > 1) {
                    lore.add("&bRight-Click to tip whole stack!");
                }
                meta.lore(ColorUtil.toItemLore(lore));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
                GemShopGuiFrame.markNoTooltipRewrite(meta);
                icon.setItemMeta(meta);
            }
            inventory.setItem(slot, icon);
            slotActions.put(slot, click -> {
                int qty = (click.isRightClick() && entry.amount() > 1) ? entry.amount() : 1;
                if (service.consumeSlotChip(viewer, entry.slotIndex(), qty)) {
                    double totalTip = entry.unitValue() * qty;
                    service.processGuiChipTip(viewer, dancer, totalTip, qty);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else {
                    viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    private void renderEncoreMovesTab(int credits) {
        ActiveDancer coPartner = service.getCoDancerOnSamePole(dancer);
        boolean dualOnPole = (coPartner != null);
        long remSec = Math.max(dancer.getEncoreRemainingSeconds(),
                coPartner != null ? coPartner.getEncoreRemainingSeconds() : 0L);
        EncoreMove activeMove = dancer.getActiveEncoreMove() != null
                ? dancer.getActiveEncoreMove()
                : (coPartner != null ? coPartner.getActiveEncoreMove() : null);
        boolean dancerBusy = service.isMoveLocked(dancer, System.currentTimeMillis());

        EncoreMove[] moves = EncoreMove.values();
        for (int i = 0; i < moves.length && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            EncoreMove move = moves[i];
            int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
            double effectiveCost = service.getEffectiveEncoreCost(move, dualOnPole);
            boolean freeMuse = service.isEligibleForMuseFree(viewer.getUniqueId(), move, dualOnPole);
            boolean freeCredit = !freeMuse && service.isEligibleForCreditFree(viewer.getUniqueId(), move, dualOnPole);
            String headTex = switch (move) {
                case SLOW_TEASE -> GuiHeadCatalog.DROP_AMETHYST_ORB;
                case REVERSE_HELIX -> GuiHeadCatalog.DROP_AZURE_ORB;
                case APEX_KISS_DROP -> GuiHeadCatalog.DROP_CRIMSON_ORB;
                case CHAMPAGNE_HALO -> GuiHeadCatalog.DROP_GOLD_ORB;
                case TWIN_STAGE_DUET -> GuiHeadCatalog.DROP_SHADOW_ORB;
                case TRIO_FINALE -> GuiHeadCatalog.CAT_CASINO;
            };
            String priceLine;
            if (freeMuse) {
                priceLine = "&f┃ &7Chip Cost: &#34D399FREE (#1 Stage Muse Privilege!)";
            } else if (freeCredit) {
                priceLine = "&f┃ &7Chip Cost: &#38BDF8FREE (1x Encore Credit Available!)";
            } else {
                priceLine = "&f┃ &7Chip Cost: &#FACC15$" + CasinoDancerService.formatMoney(effectiveCost)
                        + (dualOnPole ? " &#EC4899(2x Dual-Dancer)" : " &7(in Chips)");
            }

            List<String> lore = new ArrayList<>();
            lore.add(" ");
            lore.add("&7┃ " + move.description());
            if (dualOnPole) {
                lore.add("&f┃ &#EC4899Both girls on this pole perform this move in sync!");
            }
            lore.add(" ");
            lore.add("&f┃ &7Duration: &#FFFFFF" + String.format(Locale.US, "%.1fs", move.durationMs() / 1000.0));
            lore.add(priceLine);
            lore.add(" ");
            if (dancerBusy) {
                String curName = activeMove != null ? activeMove.title() : "Spotlight Routine";
                lore.add("&#FCA5A5Busy: " + curName + " (" + remSec + "s left)");
            } else {
                lore.add(dualOnPole ? "&eClick to cue synced 2-girl routine!" : "&eClick to cue this routine!");
            }

            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    headTex,
                    "&#EC4899&l" + (dualOnPole ? "Dual " + move.title() : move.title()),
                    lore,
                    move == EncoreMove.TRIO_FINALE || move == EncoreMove.TWIN_STAGE_DUET || move == EncoreMove.CHAMPAGNE_HALO || dualOnPole
            ));
            slotActions.put(slot, click -> {
                if (service.triggerEncoreRequest(viewer, dancer, move)) {
                    viewer.closeInventory();
                } else {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    private void renderLeaderboardTab() {
        List<DancerEarningsSummary> summaries = service.getDancerSummaries();
        if (selectedDancerFilter != null && summaries.stream().noneMatch(s -> s.dancerId().equalsIgnoreCase(selectedDancerFilter))) {
            selectedDancerFilter = null;
        }

        // Bottom-center Slot 49: Performer Earnings Filter (All Performers -> per-dancer breakdown)
        List<String> filterLore = new ArrayList<>();
        filterLore.add(" ");
        filterLore.add((selectedDancerFilter == null ? "&#34D399▶ " : "&7  ")
                + "All Performers &8- &#FACC15$" + CasinoDancerService.formatMoney(service.getTotalStageRevenue()));
        for (DancerEarningsSummary sum : summaries) {
            boolean match = sum.dancerId().equalsIgnoreCase(selectedDancerFilter);
            filterLore.add((match ? "&#34D399▶ " : "&7  ")
                    + sum.styleHex() + sum.displayName()
                    + " &8- &#FACC15$" + CasinoDancerService.formatMoney(sum.totalEarned()));
        }
        filterLore.add(" ");
        filterLore.add("&eLeft-Click to cycle performer!");
        filterLore.add("&bRight-Click to view All Performers!");
        inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.FILTER_SORT,
                "&#38BDF8&lFilter By Performer",
                filterLore,
                selectedDancerFilter != null
        ));
        slotActions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, click -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            if (click.isRightClick() || summaries.isEmpty()) {
                selectedDancerFilter = null;
            } else {
                List<String> order = new ArrayList<>();
                order.add(null);
                for (DancerEarningsSummary s : summaries) order.add(s.dancerId());
                int cur = -1;
                for (int i = 0; i < order.size(); i++) {
                    if (Objects.equals(order.get(i), selectedDancerFilter)) {
                        cur = i;
                        break;
                    }
                }
                selectedDancerFilter = order.get((cur + 1) % order.size());
            }
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Filtered view: Top donators for one specific performer!
        if (selectedDancerFilter != null) {
            List<DancerPoleTipRecord> filtered = service.getTopTippersForDancer(selectedDancerFilter, GemShopGuiFrame.CANVAS_SLOTS.length);
            if (filtered.isEmpty()) {
                inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[0], GemShopGuiFrame.createHead(
                        GuiHeadCatalog.EMPTY_FILTER,
                        "&#BAE6FD&lNo Performer Tips Yet",
                        List.of(
                                " ",
                                "&7┃ No patron tips recorded for this performer yet.",
                                "&f┃ &7Drop Casino Chips nearby to claim her #1 spot!"
                        ),
                        false
                ));
                return;
            }
            for (int i = 0; i < filtered.size() && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
                DancerPoleTipRecord rec = filtered.get(i);
                int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
                int rank = i + 1;
                String rankColor = switch (rank) {
                    case 1 -> "&#FACC15";
                    case 2 -> "&#E2E8F0";
                    case 3 -> "&#FB923C";
                    default -> "&#BAE6FD";
                };
                String title = (rank == 1 ? "&#FACC15&l#1 Patron • " : rankColor + "&l#" + rank + " ")
                        + "&#FFFFFF" + (rec.playerName() != null ? rec.playerName() : "Guest");
                List<String> lore = List.of(
                        " ",
                        "&7┃ Tipped This Dancer: &#FACC15$" + CasinoDancerService.formatMoney(rec.totalTipped()),
                        "&f┃ &7Tips Dropped Here: &#EC4899" + rec.tipCount(),
                        "&f┃ &7Biggest Single Tip: &#34D399$" + CasinoDancerService.formatMoney(rec.largestTip())
                );
                inventory.setItem(slot, buildPatronSkull(rec.playerUuid(), rank, title, lore));
            }
            return;
        }

        // Default view: All Performers combined Stage Muse Leaderboard
        List<DancerTipRecord> top = service.getTopTippers(GemShopGuiFrame.CANVAS_SLOTS.length);
        if (top.isEmpty()) {
            inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[0], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.INFO_ORB,
                    "&#BAE6FD&lNo Patrons Yet",
                    List.of(
                            " ",
                            "&7┃ Be the very first guest to tip the",
                            "&f┃ &7stage and claim the #1 Stage Muse crown!"
                    ),
                    false
            ));
            return;
        }

        for (int i = 0; i < top.size() && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            DancerTipRecord rec = top.get(i);
            int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
            int rank = i + 1;
            String rankColor = switch (rank) {
                case 1 -> "&#FACC15";
                case 2 -> "&#E2E8F0";
                case 3 -> "&#FB923C";
                default -> "&#BAE6FD";
            };
            String crownTitle = (rank == 1 ? "&#FACC15&l#1 Stage Muse • " : rankColor + "&l#" + rank + " ")
                    + "&#FFFFFF" + (rec.playerName() != null ? rec.playerName() : "Guest");
            String fav = service.getFavoriteDancerName(rec.playerUuid());

            List<String> lore = new ArrayList<>();
            lore.add(" ");
            lore.add("&7┃ Total Tipped: &#FACC15$" + CasinoDancerService.formatMoney(rec.totalTipped()));
            lore.add("&f┃ &7Tips Dropped: &#EC4899" + rec.tipCount());
            lore.add("&f┃ &7Biggest Single Tip: &#34D399$" + CasinoDancerService.formatMoney(rec.largestTip()));
            if (fav != null && !fav.isBlank()) {
                lore.add("&f┃ &7Top Supported Dancer: &#C084FC" + fav);
            }

            inventory.setItem(slot, buildPatronSkull(rec.playerUuid(), rank, crownTitle, lore));
        }
    }

    private ItemStack buildPatronSkull(UUID uid, int rank, String title, List<String> lore) {
        Player online = uid != null ? Bukkit.getPlayer(uid) : null;
        if (online != null) {
            return GemShopGuiFrame.createPlayerHead(online, title, lore);
        }
        String fallbackHead = switch (rank) {
            case 1 -> GuiHeadCatalog.DROP_GOLD_ORB;
            case 2 -> GuiHeadCatalog.DROP_AZURE_ORB;
            case 3 -> GuiHeadCatalog.DROP_CRIMSON_ORB;
            default -> GuiHeadCatalog.CAT_CASINO;
        };
        return GemShopGuiFrame.createHead(fallbackHead, title, lore, rank == 1);
    }

    private void renderPerksTab(@org.jetbrains.annotations.Nullable PatronBuffState buff, int credits) {
        inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[0], GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_AZURE_ORB,
                "&#38BDF8&lTier I: Casual Kiss ($10+)",
                List.of(
                        " ",
                        "&7┃ Reward: &#34D399Luck I (90s) &7+ &#34D399Speed I (60s)",
                        "&f┃ &7Floral Stem: Chance for Rose or Blush Tulip ($100+)."
                ),
                false
        ));
        inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[1], GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_AMETHYST_ORB,
                "&#EC4899&lTier II: High Spender ($500+)",
                List.of(
                        " ",
                        "&7┃ Reward: &#34D399Luck II (3m) &7+ &#34D399Haste I &7+ &#34D399Night Vision",
                        "&f┃ &7Bonus: &#FACC1510% Club Bar Discount (10m) &7+ Bar Elixir!",
                        "&f┃ &7Floral Stem: Peony Bouquet or Allium + Bar Bites."
                ),
                false
        ));
        inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[2], GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_CRIMSON_ORB,
                "&#F43F5E&lTier III: Whale Spotlight ($5,000+)",
                List.of(
                        " ",
                        "&7┃ Reward: &#34D399Luck III (4m) &7+ &#34D399Hero Aura &7+ &#34D399Regen I",
                        "&f┃ &7Bonus: &#FACC1515% Bar Discount (15m) &7+ &#38BDF8+1 Encore Credit",
                        "&f┃ &7Gifts: Orchid/Lily, Velvet Perfume, Sparklers & Crowd Toast!"
                ),
                true
        ));
        inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[3], GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_GOLD_ORB,
                "&#FACC15&lTier IV: Sovereign Muse ($50,000+)",
                List.of(
                        " ",
                        "&7┃ Reward: &#34D399Luck IV (5m) &7+ &#34D399Absorption II &7+ &#34D399Speed II",
                        "&f┃ &7Bonus: &#FACC1520% Bar Discount (20m) &7+ &#38BDF8+2 Encore Credits",
                        "&f┃ &7Gifts: Autographed Vinyl, Blossom, Pyro & Trio Finale!"
                ),
                true
        ));

        if ((buff != null && buff.isActive()) || credits > 0) {
            List<String> favLore = new ArrayList<>();
            favLore.add(" ");
            if (buff != null && buff.isActive()) {
                favLore.add("&7┃ Bar Discount: &#FACC15" + (int) buff.discountPct() + "% OFF &8(" + formatSec(buff.remainingSeconds()) + ")");
            }
            favLore.add("&f┃ &7Encore Credits: &#38BDF8" + credits + " &7free move(s) <= $4,000");
            favLore.add("&f┃ &7Bar discounts apply automatically at Club Hostesses!");
            inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[4], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_CASINO,
                    "&#34D399&lActive Club Favor",
                    favLore,
                    true
            ));
        }
    }

    private static String formatSec(long sec) {
        long m = sec / 60L;
        long s = sec % 60L;
        return m > 0 ? (m + "m " + s + "s") : (s + "s");
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CasinoDancerGUI gui)) return;
        event.setCancelled(true);
        int raw = event.getRawSlot();
        if (raw < 0 || raw >= event.getView().getTopInventory().getSize()) return;
        Consumer<ClickType> action = gui.slotActions.get(raw);
        if (action != null) {
            action.accept(event.getClick());
        }
    }
}
