package dc.dcessentials.modules.forge.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.gui.ProfileGUI;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.forge.ForgeManager;
import dc.dcessentials.modules.forge.ForgeSlotState;
import dc.dcessentials.modules.forge.PlayerForgeProfile;
import dc.dcessentials.modules.forge.model.ForgeCategory;
import dc.dcessentials.modules.forge.model.ForgeFuelBooster;
import dc.dcessentials.modules.forge.model.ForgeIngredient;
import dc.dcessentials.modules.forge.model.ForgeRecipe;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.KeystoneTier;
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
 * Canonical 54-slot GemShop-standard GUI for The Tech Forge (/forge).
 * Supports 4 clean sidebar tabs (Bays & Fuel, Keystones, Infusions, Relics & Gear),
 * zero-risk Slot 0 target staging directly from the player's inventory, live progress bars,
 * and zero-cursor-reset updates.
 */
public class ForgeGUI implements DceGui {

    private static final int ITEMS_PER_PAGE = GemShopGuiFrame.CANVAS_SLOTS.length;

    private final DCCosmetics plugin;
    private final ForgeManager manager;
    private final Player viewer;
    private final PlayerForgeProfile profile;
    private final Inventory inventory;

    private ForgeCategory currentCategory;
    private ForgeFuelBooster selectedFuel = ForgeFuelBooster.TESSERACT_CUBE;
    private int currentPage = 0;

    private final Map<Integer, Runnable> slotActions = new HashMap<>();
    private final Map<Integer, java.util.function.Consumer<ClickType>> clickActions = new HashMap<>();

    public ForgeGUI(
            DCCosmetics plugin,
            ForgeManager manager,
            Player viewer,
            PlayerForgeProfile profile,
            ForgeCategory initialCategory
    ) {
        this.plugin = plugin;
        this.manager = manager;
        this.viewer = viewer;
        this.profile = profile;
        this.currentCategory = initialCategory != null ? initialCategory : ForgeCategory.BAYS;
        String title = GemShopGuiFrame.resolveTitle(
                viewer,
                "The Forge",
                null,
                "&#FBBF24"
        );
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    public Player getViewer() {
        return viewer;
    }

    public boolean isAutoRefreshTab() {
        return currentCategory == ForgeCategory.BAYS;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    @Override
    public boolean allowBottomInventoryPickup() {
        // Forge handles bottom clicks as non-destructive Slot 0 staging; no items move onto cursor.
        return true;
    }

    public void render() {
        slotActions.clear();
        clickActions.clear();
        inventory.clear();

        int sidebarIdx = currentCategory.ordinal();
        GemShopGuiFrame.applyChrome(inventory, sidebarIdx, -1);

        renderStagedSlot0();
        renderSidebarTabs();
        renderBottomControls();

        if (currentCategory == ForgeCategory.BAYS) {
            renderBaysAndFuelCanvas();
        } else {
            renderRecipeCanvas();
        }
    }

    private void renderStagedSlot0() {
        int stagedSlot = profile.getStagedInventorySlot();
        ItemStack stagedItem = (stagedSlot >= 0 && stagedSlot < 36)
                ? viewer.getInventory().getItem(stagedSlot)
                : null;

        if (stagedItem != null && !stagedItem.getType().isAir()) {
            ItemStack preview = stagedItem.clone();
            preview.setAmount(1);
            ItemMeta meta = preview.getItemMeta();
            if (meta != null) {
                List<String> lore = meta.hasLore() && meta.getLore() != null
                        ? new ArrayList<>(meta.getLore())
                        : new ArrayList<>();
                lore.add("");
                lore.add("&#10B981✓ Staged Forge Target (Slot #" + (stagedSlot + 1) + ")");
                lore.add("&7Safe in your inventory until craft begins.");
                lore.add("&#FBBF24Right-Click to Clear Staging");
                meta.setLore(ColorUtil.colorize(lore));
                GemShopGuiFrame.markNoTooltipRewrite(meta);
                preview.setItemMeta(meta);
            }
            inventory.setItem(GemShopGuiFrame.HUB_SLOT, preview);
            slotActions.put(GemShopGuiFrame.HUB_SLOT, () -> {
                profile.setStagedInventorySlot(-1);
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 0.9f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
            return;
        }

        profile.setStagedInventorySlot(-1);
        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.HUB_CUBE,
                "&#38BDF8&lForge Target Staging",
                Arrays.asList(
                        "&7Required for Keystone upgrades and",
                        "&7Infusion Socket etching recipes.",
                        "",
                        "&#FBBF24Click any gear in your inventory",
                        "&#FBBF24below to stage it safely here!"
                ),
                false
        ));
    }

    private void renderSidebarTabs() {
        renderSidebarItem(0, ForgeCategory.BAYS, GuiHeadCatalog.PITY_GAUGE);
        renderSidebarItem(1, ForgeCategory.KEYSTONES, GuiHeadCatalog.KEYSTONE_ENERGY_CUBE);
        renderSidebarItem(2, ForgeCategory.INFUSION, GuiHeadCatalog.KEYSTONE_INJECTOR);
        renderSidebarItem(3, ForgeCategory.GEAR, GuiHeadCatalog.CAT_BOSSES);
    }

    private void renderSidebarItem(int idx, ForgeCategory cat, String headB64) {
        int slot = GemShopGuiFrame.SIDEBAR_SLOTS[idx];
        boolean active = (cat == currentCategory);

        List<String> lore = new ArrayList<>();
        lore.add("&7" + cat.getDescription());
        lore.add("");
        if (cat == ForgeCategory.BAYS) {
            lore.add("&7Active Crafting: &f" + profile.getActiveCount() + "/" + profile.getUnlockedBays());
            lore.add("&7Ready to Claim: &#10B981" + profile.getReadyCount());
        } else {
            lore.add("&7Recipes Available: &f" + manager.getRecipes(cat).size());
        }
        lore.add("");
        lore.add(active ? "&#10B981▶ Currently Viewing" : "&#FBBF24Click to open tab");

        inventory.setItem(slot, GemShopGuiFrame.createHead(
                headB64,
                cat.getHexColor() + "&l" + cat.getTitle(),
                lore,
                active
        ));
        slotActions.put(slot, () -> {
            if (currentCategory != cat) {
                currentCategory = cat;
                currentPage = 0;
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.15f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            }
        });
    }

    private void renderBottomControls() {
        KeystoneProfile ksProf = plugin.getTeleportationManager() != null
                ? plugin.getTeleportationManager().getProfile(viewer)
                : null;
        int energy = ksProf != null && ksProf.getTier() != KeystoneTier.NONE ? ksProf.usableEnergy() : 0;
        int maxEnergy = (ksProf != null && ksProf.getTier() != KeystoneTier.NONE && plugin.getTeleportationManager() != null)
                ? plugin.getTeleportationManager().getEnergyService().getEffectiveMaxEnergy(viewer, ksProf)
                : 0;

        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#38BDF8&lForge Telemetry",
                Arrays.asList(
                        "&7Unlocked Bays: &f" + profile.getUnlockedBays() + "/" + PlayerForgeProfile.MAX_BAYS,
                        "&7Active / Ready: &e" + profile.getActiveCount() + " &8/ &#10B981" + profile.getReadyCount(),
                        "&7Lifetime Forged: &f" + profile.getTotalForged(),
                        "&7Coin Balance: &#FBBF24$" + ForgeManager.formatCoins(manager.getCoinBalance(viewer)),
                        "&7Keystone Energy: &#38BDF8" + energy + "/" + maxEnergy + " 🗲"
                )
        ));

        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
        slotActions.put(GemShopGuiFrame.BACK_SLOT, () -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 0.9f);
            GemShopGuiFrame.goBack(viewer);
        });

        // Slot 49: Quick Auto-Stage Held Item OR Clear Staging
        int stagedSlot = profile.getStagedInventorySlot();
        if (stagedSlot >= 0) {
            inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CANCEL_RED,
                    "&#FBBF24&lClear Stage",
                    Arrays.asList(
                            "&7Currently staging Slot &f#" + (stagedSlot + 1),
                            "&7into Slot 0.",
                            "",
                            "&#FBBF24Click to clear target staging"
                    ),
                    false
            ));
            slotActions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, () -> {
                profile.setStagedInventorySlot(-1);
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 0.9f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        } else {
            inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.KEYSTONE_DEPOSIT_ALL,
                    "&#38BDF8&lStage Item",
                    Arrays.asList(
                            "&7Click any item in your inventory below",
                            "&7or stage the item held in hand.",
                            "",
                            "&#FBBF24Click to stage held item"
                    ),
                    false
            ));
            slotActions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, () -> {
                int held = viewer.getInventory().getHeldItemSlot();
                ItemStack item = viewer.getInventory().getItem(held);
                if (item == null || item.getType().isAir()) {
                    DCMessage.sendError(viewer, "Hold an equipment piece or click one in your inventory below to stage it!");
                    viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
                    return;
                }
                profile.setStagedInventorySlot(held);
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }

        // Pagination arrows on bottom rail ONLY when multi-page
        if (currentCategory != ForgeCategory.BAYS) {
            List<ForgeRecipe> list = manager.getRecipes(currentCategory);
            int totalPages = Math.max(1, (int) Math.ceil((double) list.size() / ITEMS_PER_PAGE));
            if (totalPages > 1) {
                if (currentPage > 0) {
                    inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                            GuiHeadCatalog.PREV_PAGE,
                            "&#38BDF8&l« Previous Page",
                            Arrays.asList("&7Page &f" + currentPage + " &7of &f" + totalPages),
                            false
                    ));
                    slotActions.put(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, () -> {
                        currentPage--;
                        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    });
                }
                if (currentPage < totalPages - 1) {
                    inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                            GuiHeadCatalog.NEXT_PAGE,
                            "&#38BDF8&lNext Page »",
                            Arrays.asList("&7Page &f" + (currentPage + 2) + " &7of &f" + totalPages),
                            false
                    ));
                    slotActions.put(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, () -> {
                        currentPage++;
                        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    });
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Tab 0: Active Bays (Row 2: Slots 10..14) + Fuel Boosters (Row 3: Slots 19..22)
    // -------------------------------------------------------------------------

    private void renderBaysAndFuelCanvas() {
        for (int bayIdx = 0; bayIdx < PlayerForgeProfile.MAX_BAYS; bayIdx++) {
            int slot = 10 + bayIdx;
            if (bayIdx >= profile.getUnlockedBays()) {
                renderLockedBaySlot(slot, bayIdx);
                continue;
            }
            ForgeSlotState bay = profile.getBay(bayIdx);
            if (bay != null) {
                bay.tickCompletion();
            }
            renderUnlockedBaySlot(slot, bayIdx, bay);
        }

        // Row 3 (Slots 19..22): Deterministic Fuel & Tesseract Boosters
        ForgeFuelBooster[] boosters = ForgeFuelBooster.values();
        for (int i = 0; i < boosters.length; i++) {
            int slot = 19 + i;
            ForgeFuelBooster booster = boosters[i];
            boolean selected = (booster == selectedFuel);
            String stockText = resolveFuelStockText(booster);

            List<String> lore = new ArrayList<>();
            lore.add("&7Time Shaved: " + booster.getBadgeText());
            lore.add("&7Available: &f" + stockText);
            lore.add("");
            if (selected) {
                lore.add("&#10B981✓ Selected Booster");
                lore.add("&7Click any Forging bay above to apply!");
            } else {
                lore.add("&#FBBF24Click to select this fuel booster");
            }

            ItemStack icon = GemShopGuiFrame.createHead(
                    booster.getHeadTexture(),
                    (selected ? "&#10B981&l✦ " : "&#38BDF8&l") + booster.getDisplayName(),
                    lore,
                    selected
            );

            inventory.setItem(slot, icon);
            slotActions.put(slot, () -> {
                selectedFuel = booster;
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }

        // Slot 24: Anti-Inflation Salvage Station (consumes staged item -> non-cash Forge catalysts)
        renderSalvageStationSlot(24);
    }

    private void renderSalvageStationSlot(int slot) {
        int stagedSlot = profile.getStagedInventorySlot();
        ItemStack stagedItem = (stagedSlot >= 0 && stagedSlot < 36)
                ? viewer.getInventory().getItem(stagedSlot)
                : null;
        ForgeManager.SalvagePlan plan = manager.previewSalvage(stagedItem);

        List<String> lore = new ArrayList<>();
        lore.add("&7Recycle duplicate gear, Scrolls,");
        lore.add("&7or Keystones into Forge catalysts.");
        lore.add("");
        if (plan.valid()) {
            String rCol = ForgeManager.rarityColor(plan.rarity().name());
            lore.add("&7Staged: " + rCol + plan.displayName());
            lore.add("&7Salvage Return:");
            for (Map.Entry<String, Integer> e : plan.catalystYields().entrySet()) {
                lore.add("  &8• &#34D399+" + e.getValue() + "x " + ForgeManager.formatCatalystLabel(e.getKey()));
            }
            lore.add("");
            lore.add(plan.requiresConfirm()
                    ? "&#EF4444Shift-Click to Salvage (" + plan.rarity().getDisplayName() + ")"
                    : "&#FBBF24Click to Salvage staged item!");
        } else {
            lore.add("&#94A3B8" + plan.reason());
        }

        inventory.setItem(slot, GemShopGuiFrame.createHead(
                GuiHeadCatalog.STAT_REFINEMENT,
                "&#F59E0B&lSalvage Station",
                lore,
                plan.valid()
        ));
        clickActions.put(slot, click -> {
            if (stagedSlot < 0) {
                DCMessage.sendError(viewer, "Click an item in your inventory below to stage it first!");
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.8f, 0.8f);
                return;
            }
            if (manager.salvageInventorySlot(viewer, stagedSlot, click.isShiftClick())) {
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            }
        });
    }

    private void renderLockedBaySlot(int guiSlot, int bayIdx) {
        int bayNum = bayIdx + 1;
        boolean nextToUnlock = (bayIdx == profile.getUnlockedBays());
        double cost = manager.getBayUnlockCost(bayNum);
        boolean canAfford = manager.hasCoinBalance(viewer, cost);

        List<String> lore = new ArrayList<>();
        lore.add("&7Expand your simultaneous Forge capacity.");
        lore.add("");
        lore.add("&7Unlock Cost: " + (canAfford ? "&#10B981" : "&#EF4444") + "$" + ForgeManager.formatCoins(cost));
        lore.add("");
        if (!nextToUnlock) {
            lore.add("&#94A3B8Unlock Bay #" + bayIdx + " first.");
        } else if (canAfford) {
            lore.add("&#FBBF24Click to unlock Forge Bay #" + bayNum + "!");
        } else {
            lore.add("&#FCA5A5Insufficient Coins.");
        }

        inventory.setItem(guiSlot, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_SOCKET_LOCKED,
                "&#94A3B8&lBay #" + bayNum + " (Locked)",
                lore,
                false
        ));
        if (nextToUnlock) {
            slotActions.put(guiSlot, () -> {
                if (manager.unlockNextBay(viewer)) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    private void renderUnlockedBaySlot(int guiSlot, int bayIdx, ForgeSlotState bay) {
        int bayNum = bayIdx + 1;
        if (bay == null || bay.getStatus() == ForgeSlotState.Status.IDLE) {
            inventory.setItem(guiSlot, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.HUB_CUBE,
                    "&#94A3B8&lBay #" + bayNum + " — Idle",
                    Arrays.asList(
                            "&7Cooled and ready for crafting.",
                            "",
                            "&#FBBF24Click to browse recipes!"
                    ),
                    false
            ));
            slotActions.put(guiSlot, () -> {
                currentCategory = ForgeCategory.KEYSTONES;
                currentPage = 0;
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.15f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
            return;
        }

        ForgeRecipe recipe = manager.getRecipe(bay.getRecipeId());
        String recipeName = recipe != null ? recipe.getName() : bay.getRecipeId();
        ItemStack baseIcon = manager.buildRecipePreviewIcon(recipe, bay).clone();
        baseIcon.setAmount(1);

        boolean ready = bay.getStatus() == ForgeSlotState.Status.READY;
        double progress = bay.getProgress();
        int pct = (int) Math.round(progress * 100.0);
        String bar = FontImageUtil.buildSegmentedBar("prog_bar", progress, 8);

        List<String> lore = new ArrayList<>();
        lore.add("&7Recipe: &f" + recipeName);
        lore.add("&7Progress: " + bar + " &f" + pct + "%");

        if (ready) {
            lore.add("&7Status: &#10B981✦ Complete & Ready!");
            if (recipe != null && recipe.getClearanceXp() > 0) {
                lore.add("&7Clearance Reward: &#38BDF8+" + recipe.getClearanceXp() + " XP");
            }
            lore.add("");
            lore.add("&#10B981▶ Left-Click: Claim Output!");
        } else {
            int capPct = recipe != null ? recipe.getFuelBoostCapPct() : 75;
            long maxBoostMs = Math.round(bay.getTotalDurationMs() * (capPct / 100.0));
            lore.add("&7Remaining: &#FDE047" + ForgeSlotState.formatDuration(bay.getRemainingMillis()));
            lore.add("&7Fuel Boost Used: &#38BDF8"
                    + ForgeSlotState.formatDuration(bay.getFuelBoostMs())
                    + " &8/ &f" + ForgeSlotState.formatDuration(maxBoostMs));
            lore.add("");
            lore.add("&#38BDF8Selected Fuel: &f" + selectedFuel.getDisplayName() + " (" + selectedFuel.getBadgeText() + ")");
            lore.add("&#FBBF24Left-Click: Apply Selected Fuel");
            lore.add("&#FCA5A5Shift-Right-Click: Cancel & Full Refund");
        }

        ItemMeta meta = baseIcon.getItemMeta();
        if (meta != null) {
            String title = ready
                    ? ("&#10B981&lForge Bay #" + bayNum + " — READY!")
                    : ("&#FBBF24&lForge Bay #" + bayNum + " — Forging");
            meta.setDisplayName(ColorUtil.colorize(title));
            meta.setLore(ColorUtil.colorize(lore));
            meta.addItemFlags(ItemFlag.values());
            GemShopGuiFrame.markNoTooltipRewrite(meta);
            baseIcon.setItemMeta(meta);
        }
        inventory.setItem(guiSlot, baseIcon);
    }

    private String resolveFuelStockText(ForgeFuelBooster booster) {
        if (booster == ForgeFuelBooster.KEYSTONE_PULSE) {
            if (plugin.getTeleportationManager() == null) return "0 🗲";
            KeystoneProfile ksProf = plugin.getTeleportationManager().getProfile(viewer);
            return (ksProf != null ? ksProf.usableEnergy() : 0) + " 🗲";
        }
        ForgeIngredient cost = booster.getItemCost();
        return String.valueOf(cost != null ? cost.countInInventory(viewer) : 0);
    }

    // -------------------------------------------------------------------------
    // Recipe Tabs (Keystones, Infusions, Relics & Gear — starting cleanly at Slot 10)
    // -------------------------------------------------------------------------

    private void renderRecipeCanvas() {
        List<ForgeRecipe> recipes = manager.getRecipes(currentCategory);
        if (recipes.isEmpty()) {
            inventory.setItem(GemShopGuiFrame.CANVAS_SLOTS[0], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.EMPTY_FILTER,
                    "&#94A3B8&lNo Recipes Configured",
                    Arrays.asList("&7Check &fplugins/DCEssentials/forge.yml"),
                    false
            ));
            return;
        }

        int start = currentPage * ITEMS_PER_PAGE;
        int end = Math.min(recipes.size(), start + ITEMS_PER_PAGE);

        ItemStack stagedItem = profile.getStagedInventorySlot() >= 0
                ? viewer.getInventory().getItem(profile.getStagedInventorySlot())
                : null;
        if (stagedItem == null || stagedItem.getType().isAir()) {
            ItemStack mainHand = viewer.getInventory().getItemInMainHand();
            if (!mainHand.getType().isAir()) {
                stagedItem = mainHand;
            }
        }

        for (int idx = start; idx < end; idx++) {
            ForgeRecipe recipe = recipes.get(idx);
            int guiSlot = GemShopGuiFrame.CANVAS_SLOTS[idx - start];

            ItemStack icon = manager.buildRecipePreviewIcon(recipe, null).clone();
            icon.setAmount(Math.min(64, recipe.getResultAmount()));

            boolean hasIdleBay = profile.findFirstIdleBay() != null;
            boolean targetOk = true;
            String targetStatus = null;
            if (recipe.requiresTargetItem()) {
                String err = recipe.validateTargetItem(stagedItem);
                targetOk = (err == null);
                targetStatus = targetOk
                        ? "&#10B981✓ Eligible target staged/held"
                        : ("&#EF4444✗ " + err);
            }

            boolean allIngredientsOk = true;
            List<String> lore = new ArrayList<>();
            for (String line : recipe.getDescription()) {
                lore.add("&7" + line);
            }
            lore.add("");
            lore.add("&7Forge Time: &#FDE047" + ForgeSlotState.formatDuration(recipe.getDurationMillis())
                    + " &8(" + recipe.getFuelBoostCapPct() + "% fuel cap)");
            if (recipe.getClearanceXp() > 0) {
                lore.add("&7Clearance Reward: &#38BDF8+" + recipe.getClearanceXp() + " XP");
            }
            if (targetStatus != null) {
                lore.add(targetStatus);
            }

            lore.add("");
            lore.add("&#CBD5E1&lRequired Materials");
            for (ForgeIngredient ing : recipe.getIngredients()) {
                int have = ing.countInInventory(viewer);
                boolean ok = have >= ing.amount();
                if (!ok) allIngredientsOk = false;
                lore.add((ok ? "&#10B981✓ " : "&#EF4444✗ ")
                        + ing.resolveDisplayName() + " &8(" + have + "/" + ing.amount() + ")");
            }

            boolean coinOk = manager.hasCoinBalance(viewer, recipe.getCoinCost());
            if (recipe.getCoinCost() > 0) {
                lore.add((coinOk ? "&#10B981✓ " : "&#EF4444✗ ")
                        + "Coins: $" + ForgeManager.formatCoins(recipe.getCoinCost()));
            }

            lore.add("");
            if (!hasIdleBay) {
                lore.add("&#FCA5A5All Forge bays are busy!");
            } else if (targetOk && allIngredientsOk && coinOk) {
                ForgeSlotState idle = profile.findFirstIdleBay();
                lore.add("&#10B981▶ Click to Start (Bay #" + (idle.getBayIndex() + 1) + ")");
            } else {
                lore.add("&#FCA5A5Missing requirements above");
            }

            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                String rCol = ForgeManager.rarityColor(recipe.getRarityTag());
                meta.setDisplayName(ColorUtil.colorize(rCol + "&l" + recipe.getName()));
                meta.setLore(ColorUtil.colorize(lore));
                meta.addItemFlags(ItemFlag.values());
                GemShopGuiFrame.markNoTooltipRewrite(meta);
                icon.setItemMeta(meta);
            }
            inventory.setItem(guiSlot, icon);

            slotActions.put(guiSlot, () -> {
                if (manager.startRecipe(viewer, recipe.getId(), -1, profile.getStagedInventorySlot())) {
                    currentCategory = ForgeCategory.BAYS;
                    currentPage = 0;
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    // -------------------------------------------------------------------------
    // Click Dispatcher (Bottom Inventory Staging + Top Bay/Recipe Actions)
    // -------------------------------------------------------------------------

    public void handleClick(InventoryClickEvent event) {
        int rawSlot = event.getRawSlot();
        int topSize = event.getView().getTopInventory().getSize();

        // Bottom player inventory click: stage item into Slot 0 safely without picking up
        if (rawSlot >= topSize) {
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;

            int playerInvSlot = event.getSlot();
            if (playerInvSlot < 0 || playerInvSlot >= 36) {
                DCMessage.sendWarning(viewer, "Place or click items in your main storage/hotbar to stage them.");
                return;
            }
            profile.setStagedInventorySlot(playerInvSlot);
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.35f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            return;
        }

        // Dynamic Bay slot click on BAYS tab (Slots 10..14)
        if (currentCategory == ForgeCategory.BAYS && rawSlot >= 10 && rawSlot < 10 + profile.getUnlockedBays()) {
            int bayIdx = rawSlot - 10;
            ForgeSlotState bay = profile.getBay(bayIdx);
            if (bay != null && bay.getStatus() != ForgeSlotState.Status.IDLE) {
                if (bay.tickCompletion() || bay.getStatus() == ForgeSlotState.Status.READY) {
                    if (manager.claimBay(viewer, bayIdx)) {
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    }
                    return;
                }
                if (event.getClick() == ClickType.SHIFT_RIGHT) {
                    if (manager.cancelBay(viewer, bayIdx)) {
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    }
                    return;
                }
                if (manager.applyFuel(viewer, bayIdx, selectedFuel)) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
                return;
            }
        }

        var clickAct = clickActions.get(rawSlot);
        if (clickAct != null) {
            clickAct.accept(event.getClick());
            return;
        }

        Runnable action = slotActions.get(rawSlot);
        if (action != null) {
            action.run();
        }
    }
}
