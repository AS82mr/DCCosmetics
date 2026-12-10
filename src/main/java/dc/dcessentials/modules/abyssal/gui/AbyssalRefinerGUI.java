package dc.dcessentials.modules.abyssal.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.abyssal.AbyssalMachineService;
import dc.dcessentials.modules.abyssal.AbyssalMachineService.ActiveRefinerJob;
import dc.dcessentials.modules.abyssal.AbyssalMachineService.PlayerRefinerProfile;
import dc.dcessentials.modules.abyssal.AbyssalMachineService.RefinerBooster;
import dc.dcessentials.modules.abyssal.AbyssalMachineService.RefinerCategory;
import dc.dcessentials.modules.abyssal.AbyssalMachineService.RefinerRecipe;
import dc.dcessentials.modules.abyssal.AbyssalMachineService.ShardRequirement;
import dc.dcessentials.modules.abyssal.AbyssalManager;
import dc.dcessentials.modules.forge.ForgeManager;
import dc.dcessentials.modules.forge.ForgeSlotState;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.util.FontImageUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Multi-chamber GemShop-framed Central + Monument Crystal Refiner ({@code abyssal_machine}).
 * Mirrors The Tech Forge's 5-bay capacity, overclock fuel boosters, and one-click batch queueing.
 */
public class AbyssalRefinerGUI implements DceGui {

    private final Player viewer;
    private final AbyssalManager manager;
    private final Inventory inventory;

    private RefinerCategory currentCategory = RefinerCategory.CHAMBERS;
    private RefinerBooster selectedBooster = RefinerBooster.MUSHROOM_SURGE;

    private final Map<Integer, java.util.function.Consumer<ClickType>> clickActions = new HashMap<>();

    public AbyssalRefinerGUI(Player viewer, AbyssalManager manager) {
        this.viewer = viewer;
        this.manager = manager;
        String title = GemShopGuiFrame.resolveTitle(viewer, "Crystal Refiner", null, "&#38BDF8");
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
        startAutoRefresh();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    private void startAutoRefresh() {
        Bukkit.getScheduler().runTaskTimer(DCCosmetics.getInstance(), task -> {
            if (!viewer.isOnline() || viewer.getOpenInventory().getTopInventory().getHolder() != this) {
                task.cancel();
                return;
            }
            if (currentCategory == RefinerCategory.CHAMBERS) {
                PlayerRefinerProfile prof = manager.getMachineService().getProfile(viewer.getUniqueId());
                if (!prof.chambers.isEmpty()) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            }
        }, 20L, 20L);
    }

    public void render() {
        clickActions.clear();
        inventory.clear();

        GemShopGuiFrame.applyChrome(inventory, currentCategory.ordinal(), -1);
        AbyssalMachineService machine = manager.getMachineService();
        PlayerRefinerProfile prof = machine.getProfile(viewer.getUniqueId());

        renderHeaderHub(machine, prof);
        renderSidebarTabs(prof);
        renderBottomControls(machine, prof);

        if (currentCategory == RefinerCategory.CHAMBERS) {
            renderChambersAndBoosters(machine, prof);
        } else {
            renderRecipeCanvas(machine, prof);
        }
    }

    private void renderHeaderHub(AbyssalMachineService machine, PlayerRefinerProfile prof) {
        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.PITY_GAUGE,
                "&#38BDF8&lCrystal Refiner",
                List.of(
                        "&7Central + Monument parallel basin.",
                        "&7Unlocked Bays: &#FFFFFF" + prof.unlockedChambers + "/" + AbyssalMachineService.MAX_CHAMBERS,
                        "&7Active / Ready: &#FDE047" + prof.getActiveCount() + " &8/ &#55FF55" + prof.getReadyCount(),
                        " ",
                        "&7Purity Credit Value:",
                        "&8• &7Common &f1x &8| &aUncommon &f1.5x &8| &9Rare &f2.5x",
                        "&8• &5Epic &f5x &8| &6Legendary &f12x"
                ),
                true
        ));
    }

    private void renderSidebarTabs(PlayerRefinerProfile prof) {
        renderSidebarTab(0, RefinerCategory.CHAMBERS, GuiHeadCatalog.PITY_GAUGE,
                "&7Active: &f" + prof.getActiveCount() + "/" + prof.unlockedChambers
                        + " &8| &aReady: " + prof.getReadyCount());
        renderSidebarTab(1, RefinerCategory.EXPORTS, GuiHeadCatalog.CAT_MINING,
                "&7Standard 1x–2x crystal conversions.");
        renderSidebarTab(2, RefinerCategory.BULK, GuiHeadCatalog.PITY_ALL_TRACKS,
                "&7Mass 3x–20x smelts saving shards & time.");
    }

    private void renderSidebarTab(int idx, RefinerCategory cat, String headB64, String detailLine) {
        int slot = GemShopGuiFrame.SIDEBAR_SLOTS[idx];
        boolean active = (cat == currentCategory);
        List<String> lore = List.of(
                "&7" + cat.desc,
                detailLine,
                " ",
                active ? "&#55FF55▶ Currently Viewing" : "&#FDE047Click to open tab"
        );
        inventory.setItem(slot, GemShopGuiFrame.createHead(headB64, cat.hex + "&l" + cat.title, lore, active));
        clickActions.put(slot, c -> {
            if (currentCategory != cat) {
                currentCategory = cat;
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, 1.15f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            }
        });
    }

    private void renderBottomControls(AbyssalMachineService machine, PlayerRefinerProfile prof) {
        var fm = DCCosmetics.getInstance().getForgeManager();
        String coinStr = fm != null ? "$" + ForgeManager.formatCoins(fm.getCoinBalance(viewer)) : "$0";
        var teleMgr = DCCosmetics.getInstance().getTeleportationManager();
        int energy = teleMgr != null ? teleMgr.getProfile(viewer).usableEnergy() : 0;

        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#84E2CD&l" + viewer.getName(),
                List.of(
                        "&7Unlocked Chambers: &#FFFFFF" + prof.unlockedChambers + "/" + AbyssalMachineService.MAX_CHAMBERS,
                        "&7Active / Ready: &#FDE047" + prof.getActiveCount() + " &8/ &#55FF55" + prof.getReadyCount(),
                        "&7Lifetime Refined: &#FFFFFF" + prof.totalRefined,
                        "&7Coin Balance: &#FBBF24" + coinStr,
                        "&7Keystone Energy: &#38BDF8" + energy + " 🗲",
                        "&7Monument Arms: &#FFFFFF" + machine.getIndexedPillarBlockCount() + " blocks"
                )
        ));

        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
        clickActions.put(GemShopGuiFrame.BACK_SLOT, c -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.goBack(viewer);
        });

        int readyCount = prof.getReadyCount();
        if (readyCount > 0) {
            inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.DROP_GOLD_ORB,
                    "&#55FF55&lClaim All Ready (" + readyCount + ")",
                    List.of(
                            "&7Collect all finished Monument exports",
                            "&7into your Abyssal backpack at once.",
                            " ",
                            "&#55FF55Click to Claim All!"
                    ),
                    true
            ));
            clickActions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, c -> {
                if (machine.claimAllCompletedJobs(viewer) > 0) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        } else {
            RefinerRecipe last = RefinerRecipe.fromId(prof.lastRecipeId);
            if (last != null) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.KEYSTONE_DEPOSIT_ALL,
                        "&#38BDF8&lRepeat: " + last.title,
                        List.of(
                                "&7Fill all open chambers with your",
                                "&7last refined blueprint (" + last.title + ").",
                                " ",
                                "&#FDE047Click to Fill Open Chambers"
                        ),
                        false
                ));
                clickActions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, c -> {
                    if (machine.fillChambersWithRecipe(viewer, last) > 0) {
                        currentCategory = RefinerCategory.CHAMBERS;
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    } else {
                        viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 0.9f);
                    }
                });
            }
        }

        inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_AZURE_ORB,
                "&#C084FC&lTransfer Machine",
                List.of(
                        "&7Export finished Refined items out",
                        "&7into your Real-World Transfer Stash.",
                        " ",
                        "&#C084FCClick to open Transfer"
                ),
                false
        ));
        clickActions.put(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, c -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            GemShopGuiFrame.navigate(viewer, "Refiner",
                    () -> new AbyssalRefinerGUI(viewer, manager).getInventory(),
                    new AbyssalTransferGUI(viewer, manager).getInventory());
        });
    }

    private void renderChambersAndBoosters(AbyssalMachineService machine, PlayerRefinerProfile prof) {
        // Row 2 (Slots 10..14): 5 Refiner Chambers
        for (int bay = 0; bay < AbyssalMachineService.MAX_CHAMBERS; bay++) {
            int slot = 10 + bay;
            if (bay >= prof.unlockedChambers) {
                renderLockedChamberSlot(machine, prof, slot, bay);
            } else {
                renderUnlockedChamberSlot(machine, prof.chambers.get(bay), slot, bay);
            }
        }

        // Row 3 (Slots 19..21): Deterministic Overclock Boosters
        RefinerBooster[] boosters = RefinerBooster.values();
        for (int i = 0; i < boosters.length; i++) {
            int slot = 19 + i;
            RefinerBooster booster = boosters[i];
            boolean selected = (booster == selectedBooster);
            int stock = machine.countBoosterStock(viewer, booster);
            String stockStr = booster.energyCost > 0 ? (stock + " 🗲") : (stock + "x");
            String costStr = booster.energyCost > 0
                    ? (booster.energyCost + " 🗲 Keystone Energy")
                    : (booster.itemCount + "x " + (booster.itemId.contains("mushroom") ? "Mushroom Shard" : "Prism Alloy"));
            String head = switch (booster) {
                case MUSHROOM_SURGE -> GuiHeadCatalog.DROP_AZURE_ORB;
                case PRISM_CELL -> GuiHeadCatalog.KEYSTONE_ENERGY_CUBE;
                case KEYSTONE_PULSE -> GuiHeadCatalog.STAT_CONDUIT;
            };

            List<String> lore = List.of(
                    "&7Reduction: &#38BDF8" + booster.badge + " &8(max 75% cap)",
                    "&7Cost per Click: &#FDE047" + costStr,
                    "&7Available: &#FFFFFF" + stockStr,
                    " ",
                    selected ? "&#55FF55✓ Selected Overclock (Click running bay above)"
                            : "&#FDE047Click to select this Overclock"
            );
            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    head,
                    (selected ? "&#55FF55✦ " : "&#38BDF8&l") + booster.title,
                    lore,
                    selected
            ));
            clickActions.put(slot, c -> {
                selectedBooster = booster;
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, 1.2f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }

        // Slot 23: Quick Browse Exports
        inventory.setItem(23, GemShopGuiFrame.createHead(
                GuiHeadCatalog.CAT_MINING,
                "&#FACC15&lStart New Batch",
                List.of(
                        "&7Browse Core Exports or Bulk Batches",
                        "&7to feed idle Monument chambers.",
                        " ",
                        "&#FDE047Left-Click: Core Exports",
                        "&#C084FCShift-Click: Bulk Batches"
                ),
                false
        ));
        clickActions.put(23, c -> {
            currentCategory = c.isShiftClick() ? RefinerCategory.BULK : RefinerCategory.EXPORTS;
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, 1.15f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Slot 24: Claim All / Status Card
        int ready = prof.getReadyCount();
        int running = prof.getActiveCount();
        inventory.setItem(24, GemShopGuiFrame.createHead(
                ready > 0 ? GuiHeadCatalog.DROP_GOLD_ORB : GuiHeadCatalog.INFO_ORB,
                ready > 0 ? "&#55FF55&lCollect Exports (" + ready + ")" : "&#94A3B8&lBasin Telemetry",
                ready > 0
                        ? List.of("&7Chambers Ready: &#55FF55" + ready, "&7Chambers Running: &#FDE047" + running, " ", "&#55FF55Click to Collect All Ready!")
                        : List.of("&7Chambers Running: &#FDE047" + running + "/" + prof.unlockedChambers, "&7Click any running bay to Overclock."),
                ready > 0
        ));
        if (ready > 0) {
            clickActions.put(24, c -> {
                if (machine.claimAllCompletedJobs(viewer) > 0) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    private void renderLockedChamberSlot(AbyssalMachineService machine, PlayerRefinerProfile prof, int slot, int bayIdx) {
        int bayNum = bayIdx + 1;
        boolean nextToUnlock = (bayIdx == prof.unlockedChambers);
        double cost = machine.getChamberUnlockCost(bayNum);
        var fm = DCCosmetics.getInstance().getForgeManager();
        boolean canAfford = fm == null || fm.hasCoinBalance(viewer, cost);
        String costStr = "$" + ForgeManager.formatCoins(cost);

        List<String> lore = new ArrayList<>();
        lore.add("&7Expand simultaneous Abyssal refining bays.");
        lore.add(" ");
        lore.add("&7Unlock Cost: " + (canAfford ? "&#55FF55" : "&#FCA5A5") + costStr);
        lore.add(" ");
        if (!nextToUnlock) {
            lore.add("&#94A3B8Unlock Chamber #" + bayIdx + " first.");
        } else if (canAfford) {
            lore.add("&#FDE047Click to unlock Chamber #" + bayNum + "!");
        } else {
            lore.add("&#FCA5A5Insufficient Coins.");
        }

        inventory.setItem(slot, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_SOCKET_LOCKED,
                "&#94A3B8&lChamber #" + bayNum + " (Locked)",
                lore,
                false
        ));
        if (nextToUnlock) {
            clickActions.put(slot, c -> {
                if (machine.unlockNextChamber(viewer)) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    private void renderUnlockedChamberSlot(AbyssalMachineService machine, ActiveRefinerJob job, int slot, int bayIdx) {
        int bayNum = bayIdx + 1;
        if (job == null) {
            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.HUB_CUBE,
                    "&#94A3B8&lChamber #" + bayNum + " — Idle",
                    List.of(
                            "&7Ready for single or bulk shard loads.",
                            " ",
                            "&#FDE047Left-Click: Browse Core Exports",
                            "&#C084FCShift-Click: Browse Bulk Batches"
                    ),
                    false
            ));
            clickActions.put(slot, c -> {
                currentCategory = c.isShiftClick() ? RefinerCategory.BULK : RefinerCategory.EXPORTS;
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, 1.15f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
            return;
        }

        RefinerRecipe rec = RefinerRecipe.fromId(job.recipeId);
        String label = rec != null ? rec.title : job.outputItemId;
        boolean ready = job.isComplete();
        double prog = job.progressFraction();
        int pct = (int) Math.round(prog * 100.0);
        String bar = FontImageUtil.buildSegmentedBar("prog_bar", prog, 8);

        ItemStack icon = resolveItemPreview(job.outputItemId, Math.min(64, job.outputAmount));
        List<String> lore = new ArrayList<>();
        lore.add("&7Blueprint: &#FFFFFF" + label);
        lore.add("&7Output: &#55FF55" + job.outputAmount + "x"
                + (job.purityBonusTriggered ? " &#FFD700(+Purity Overclock!)" : ""));
        lore.add("&7Progress: " + bar + " &f" + pct + "%");

        if (ready) {
            lore.add("&7Status: &#55FF55✦ Refinement Complete!");
            lore.add(" ");
            lore.add("&#55FF55▶ Click to Collect Export!");
        } else {
            long maxBoostMs = Math.round(job.totalDurationMs * 0.75);
            lore.add("&7Remaining: &#FDE047" + ForgeSlotState.formatDuration(job.remainingMillis()));
            lore.add("&7Overclocked: &#38BDF8" + ForgeSlotState.formatDuration(job.fuelUsedMs)
                    + " &8/ &f" + ForgeSlotState.formatDuration(maxBoostMs));
            lore.add(" ");
            lore.add("&#38BDF8Selected Boost: &f" + selectedBooster.title + " (" + selectedBooster.badge + ")");
            lore.add("&#FDE047Left-Click: Apply Overclock");
            lore.add("&#FCA5A5Shift-Right-Click: Cancel & Refund Shards");
        }

        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(ready
                    ? "&#55FF55&lChamber #" + bayNum + " — READY"
                    : "&#FACC15&lChamber #" + bayNum + " — Refining"));
            meta.lore(ColorUtil.toItemLore(lore));
            meta.addItemFlags(ItemFlag.values());
            GemShopGuiFrame.markNoTooltipRewrite(meta);
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);

        clickActions.put(slot, c -> {
            if (ready) {
                if (machine.claimChamber(viewer, bayIdx)) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            } else if (c == ClickType.SHIFT_RIGHT) {
                if (machine.cancelChamber(viewer, bayIdx)) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            } else {
                if (machine.applyBooster(viewer, bayIdx, selectedBooster)) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            }
        });
    }

    private void renderRecipeCanvas(AbyssalMachineService machine, PlayerRefinerProfile prof) {
        List<RefinerRecipe> list = RefinerRecipe.byCategory(currentCategory);
        Integer firstIdle = prof.findFirstIdleChamber();
        int idleBays = Math.max(0, prof.unlockedChambers - prof.chambers.size());

        for (int i = 0; i < Math.min(list.size(), GemShopGuiFrame.CANVAS_SLOTS.length); i++) {
            RefinerRecipe recipe = list.get(i);
            int guiSlot = GemShopGuiFrame.CANVAS_SLOTS[i];
            boolean canAfford = machine.canCraft(viewer, recipe);

            ItemStack stack = resolveItemPreview(recipe.outputItemId, Math.min(64, recipe.baseOutputAmount));
            List<String> lore = new ArrayList<>();
            lore.add("&7" + recipe.summary);
            lore.add(" ");
            lore.add("&8Ingredients Required:");
            for (ShardRequirement req : recipe.requirements) {
                double havePts = machine.getRequirementProgress(viewer, req);
                String color = havePts >= req.amount() ? "&#55FF55" : "&#FCA5A5";
                String haveStr = (Math.abs(havePts - Math.rint(havePts)) < 0.05)
                        ? String.valueOf((int) Math.round(havePts))
                        : String.format(Locale.US, "%.1f", havePts);
                if (req.purityWeighted()) {
                    int raw = machine.countItemById(viewer, req.itemId());
                    var best = machine.getHighestPurityInBag(viewer, req.itemId());
                    String gradeTag = best != null
                            ? " &8(" + best.getColorHex() + best.getDisplayName() + "&8, " + raw + " raw)"
                            : " &8(&7None&8)";
                    lore.add("&7┃ " + color + haveStr + "/" + req.amount() + " pts &f" + req.shortLabel() + gradeTag);
                } else {
                    lore.add("&7┃ " + color + (int) Math.round(havePts) + "/" + req.amount() + "x &f" + req.shortLabel());
                }
            }
            lore.add(" ");
            lore.add("&7Base Yield: &#FFFFFF" + recipe.baseOutputAmount + "x &8| &7Duration: &#FDE047"
                    + ForgeSlotState.formatDuration(recipe.baseSeconds * 1000L));
            lore.add("&7Higher Purity & Refinement speed up craft + grant bonus yield.");
            lore.add(" ");

            if (firstIdle == null) {
                lore.add("&#FCA5A5All " + prof.unlockedChambers + " Chambers busy! Claim or unlock more.");
            } else if (canAfford) {
                lore.add("&#55FF55Left-Click: Queue in Chamber #" + (firstIdle + 1));
                if (idleBays > 1) {
                    lore.add("&#38BDF8Shift-Click: Fill up to " + idleBays + " Idle Chambers!");
                }
            } else {
                lore.add("&#FCA5A5Missing required Crystal Shard pts / exports.");
            }

            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                meta.displayName(ColorUtil.toItemComponent(recipe.hex + "&l" + recipe.title));
                meta.lore(ColorUtil.toItemLore(lore));
                meta.addItemFlags(ItemFlag.values());
                GemShopGuiFrame.markNoTooltipRewrite(meta);
                stack.setItemMeta(meta);
            }
            inventory.setItem(guiSlot, stack);

            clickActions.put(guiSlot, c -> {
                if (c.isShiftClick()) {
                    if (machine.fillChambersWithRecipe(viewer, recipe) > 0) {
                        currentCategory = RefinerCategory.CHAMBERS;
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    } else {
                        viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 0.9f);
                    }
                } else {
                    if (machine.startRefinement(viewer, recipe, -1)) {
                        currentCategory = RefinerCategory.CHAMBERS;
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    } else {
                        viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 0.9f);
                    }
                }
            });
        }
    }

    private ItemStack resolveItemPreview(String itemId, int amount) {
        ItemModule mod = DCCosmetics.getInstance().getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        ItemStack stack = reg != null ? reg.createItemStack(itemId, Math.max(1, amount)) : null;
        if (stack == null || stack.getType().isAir()) {
            stack = new ItemStack(Material.AMETHYST_CLUSTER, Math.max(1, amount));
        }
        return stack;
    }

    public void handleClick(InventoryClickEvent event) {
        if (event.getClickedInventory() != inventory) return;
        var act = clickActions.get(event.getRawSlot());
        if (act != null) {
            act.accept(event.getClick());
        }
    }
}
