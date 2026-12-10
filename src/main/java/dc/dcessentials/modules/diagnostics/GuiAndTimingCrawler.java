package dc.dcessentials.modules.diagnostics;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.gui.ProfileStatBreakdownGUI;
import dc.dccosmetics.model.CosmeticTemplate;
import dc.dcessentials.commands.DCEssentialsTabCompleter;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.abyssal.AbyssalInventoryStore;
import dc.dcessentials.modules.abyssal.AbyssalManager;
import dc.dcessentials.modules.abyssal.gui.AbyssalMenuGUI;
import dc.dcessentials.modules.abyssal.gui.AbyssalRefinerGUI;
import dc.dcessentials.modules.abyssal.gui.AbyssalStashGUI;
import dc.dcessentials.modules.abyssal.gui.AbyssalTransferGUI;
import dc.dcessentials.modules.clearance.gui.ClearanceGUI;
import dc.dcessentials.modules.curator.CuratorEntry;
import dc.dcessentials.modules.forge.ForgeManager;
import dc.dcessentials.modules.guilds.GuildHubGUI;
import dc.dcessentials.modules.guilds.model.GuildLevelSpec;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.scroll.ScrollModel;
import dc.dcessentials.modules.items.tooltip.TooltipMode;
import dc.dcessentials.modules.items.tooltip.TooltipRenderer;
import dc.dcessentials.modules.npc.gui.DossierGUI;
import dc.dcessentials.modules.pets.gui.PetMenuGUI;
import dc.dcessentials.modules.pity.gui.PityAdminGUI;
import dc.dcessentials.modules.pity.gui.PityGUI;
import dc.dcessentials.modules.randomscripts.CasinoButlerService;
import dc.dcessentials.modules.randomscripts.gui.CasinoButlerGUI;
import dc.dcessentials.modules.randomscripts.gui.CasinoConciergeGUI;
import dc.dcessentials.modules.randomscripts.gui.LaserGateGUI;
import dc.dcessentials.modules.rng.gui.RngAdminGUI;
import dc.dcessentials.modules.rng.gui.RngGUI;
import dc.dcessentials.modules.teleportation.KeystoneLoreTokens;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import dc.dcessentials.modules.teleportation.gui.KeystoneMenu;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Sandboxed fake-player GUI button auditor, slot-security tester, simultaneous timing fuzzer,
 * and item/tooltip integrity verifier. Paced gently across ticks so live TPS stays unaffected.
 */
public final class GuiAndTimingCrawler {

    private record GuiTarget(String name, String module, boolean adminMode, Runnable opener) {}

    private static final List<String> DEAD_CTA_KEYWORDS = List.of(
            "click to", "left-click", "right-click", "click here", "shift-click",
            "▶ click", "▶ view", "▶ open", "▶ claim", "▶ select", "switch tab", "open tab"
    );

    private static final List<String> PASSIVE_STATUS_KEYWORDS = List.of(
            "currently viewing", "already selected", "you don't own", "currently locked",
            "page 1/1", "no next", "no previous", "empty", "missing requirements",
            "requires ", "max level", "preview:", "coming soon", "unavailable"
    );

    private static final List<String> DESTRUCTIVE_BUTTON_KEYWORDS = List.of(
            "delete", "disband", "reset", "mass import", "spawn", "clear all",
            "rescan", "purge", "destroy", "kick", "siege", "wipe"
    );

    private final DCCosmetics plugin;
    private final BugReportLedger ledger;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public GuiAndTimingCrawler(DCCosmetics plugin, BugReportLedger ledger) {
        this.plugin = plugin;
        this.ledger = ledger;
    }

    public boolean isRunning() {
        return running.get();
    }

    private static final int SLOTS_PER_TICK = 3;
    private static final int ITEMS_PER_TICK = 10;

    private enum CrawlPhase {
        GUIS, TIMING_CHECKS, ITEMS, SCROLLS, INVARIANTS
    }

    public boolean startDeepCrawl(Consumer<String> completionCallback) {
        if (!running.compareAndSet(false, true)) {
            return false;
        }

        final long startMs = System.currentTimeMillis();
        final SandboxFakePlayer fakePlayer = new SandboxFakePlayer(
                SandboxContext.CRAWLER_PLAYER_UUID, "__DCE_Crawler__", false);
        final SandboxFakePlayer fakeAdmin = new SandboxFakePlayer(
                SandboxContext.CRAWLER_ADMIN_UUID, "__DCE_AdminCrawler__", true);

        final List<GuiTarget> targets = buildGuiTargets(fakePlayer, fakeAdmin);
        final ItemModule im = plugin.getItemModule();
        final ItemRegistry reg = im != null ? im.getItemRegistry() : null;
        final List<DCEItem> allItems = reg != null ? new ArrayList<>(reg.getItems()) : Collections.emptyList();
        final List<ScrollModel> allScrolls = (im != null && im.getScrollRegistry() != null)
                ? new ArrayList<>(im.getScrollRegistry().getScrolls()) : Collections.emptyList();
        final KeystoneProfile kp = new KeystoneProfile(fakePlayer.getUuid());
        kp.setTier(KeystoneTier.EPIC);
        kp.setEnergy(250);
        kp.setMicro(18);

        final CrawlPhase[] phase = {CrawlPhase.GUIS};
        final int[] targetIdx = {0};
        final GuiTarget[] activeTarget = {null};
        final SandboxFakePlayer[] activeActor = {null};
        final List<Integer>[] activeSlots = new List[]{Collections.emptyList()};
        final int[] slotCursor = {0};
        final int[] itemCursor = {0};
        final int[] scrollCursor = {0};
        final int[] guisAudited = {0};
        final int[] slotsTested = {0};

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!plugin.isEnabled()) {
                    cleanupSyntheticState(fakePlayer, fakeAdmin);
                    running.set(false);
                    cancel();
                    return;
                }

                try {
                    switch (phase[0]) {
                        case GUIS -> {
                            if (activeTarget[0] == null) {
                                if (targetIdx[0] < targets.size()) {
                                    GuiTarget next = targets.get(targetIdx[0]++);
                                    SandboxFakePlayer actor = next.adminMode() ? fakeAdmin : fakePlayer;
                                    int[] checksOut = {0};
                                    List<Integer> slots = beginGuiAudit(actor, next, checksOut);
                                    slotsTested[0] += checksOut[0];
                                    if (slots.isEmpty()) {
                                        guisAudited[0]++;
                                    } else {
                                        activeTarget[0] = next;
                                        activeActor[0] = actor;
                                        activeSlots[0] = slots;
                                        slotCursor[0] = 0;
                                    }
                                    return;
                                }
                                phase[0] = CrawlPhase.TIMING_CHECKS;
                                return;
                            }

                            int processed = 0;
                            while (slotCursor[0] < activeSlots[0].size() && processed < SLOTS_PER_TICK) {
                                int slot = activeSlots[0].get(slotCursor[0]++);
                                slotsTested[0] += auditSingleSlot(activeActor[0], activeTarget[0], slot);
                                processed++;
                            }
                            if (slotCursor[0] >= activeSlots[0].size()) {
                                SandboxContext.setActiveProbe(null);
                                guisAudited[0]++;
                                activeTarget[0] = null;
                            }
                        }
                        case TIMING_CHECKS -> {
                            runRaceTimingProbes(fakePlayer);
                            phase[0] = CrawlPhase.ITEMS;
                        }
                        case ITEMS -> {
                            int processed = 0;
                            if (im != null && reg != null) {
                                SandboxContext.setActiveProbe("Invariant: ItemRegistry & TooltipRenderer roundtrip");
                                while (itemCursor[0] < allItems.size() && processed < ITEMS_PER_TICK) {
                                    validateItemRoundtrip(im, kp, allItems.get(itemCursor[0]++), fakePlayer);
                                    processed++;
                                }
                            }
                            if (itemCursor[0] >= allItems.size()) {
                                SandboxContext.setActiveProbe(null);
                                phase[0] = CrawlPhase.SCROLLS;
                            }
                        }
                        case SCROLLS -> {
                            int processed = 0;
                            if (im != null && im.getScrollRegistry() != null) {
                                SandboxContext.setActiveProbe("Invariant: ScrollRegistry roundtrip");
                                while (scrollCursor[0] < allScrolls.size() && processed < ITEMS_PER_TICK) {
                                    validateScrollRoundtrip(im, allScrolls.get(scrollCursor[0]++));
                                    processed++;
                                }
                            }
                            if (scrollCursor[0] >= allScrolls.size()) {
                                SandboxContext.setActiveProbe(null);
                                phase[0] = CrawlPhase.INVARIANTS;
                            }
                        }
                        case INVARIANTS -> {
                            runInvariantAndFuzzProbes(fakePlayer);
                            cleanupSyntheticState(fakePlayer, fakeAdmin);

                            long elapsed = System.currentTimeMillis() - startMs;
                            ledger.recordCrawlStats(guisAudited[0], slotsTested[0], elapsed);
                            ledger.flushReports(true);
                            running.set(false);
                            cancel();

                            if (completionCallback != null) {
                                completionCallback.accept("Crawled " + guisAudited[0] + " GUIs ("
                                        + slotsTested[0] + " slot actions) + Timing/Tooltip/Command suite in "
                                        + elapsed + "ms. Unique issues: " + ledger.getUniqueCount());
                            }
                        }
                    }
                } catch (Throwable t) {
                    SandboxContext.setActiveProbe(null);
                    cleanupSyntheticState(fakePlayer, fakeAdmin);
                    ledger.recordException(BugFinding.Severity.HIGH, BugFinding.Category.EXCEPTION,
                            "diagnostics", "GuiAndTimingCrawler.tick",
                            "Unexpected exception during crawl loop",
                            "Inspect diagnostics crawler stacktrace.", t);
                    running.set(false);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 2L, 2L);

        return true;
    }

    private List<GuiTarget> buildGuiTargets(SandboxFakePlayer fakePlayer, SandboxFakePlayer fakeAdmin) {
        List<GuiTarget> list = new ArrayList<>();
        Player p = fakePlayer.getPlayer();
        Player a = fakeAdmin.getPlayer();

        list.add(new GuiTarget("ProfileGUI (Self)", "cosmetics", false,
                () -> plugin.getGuiManager().openProfileMenu(p, p)));
        list.add(new GuiTarget("ProfileStatBreakdownGUI", "cosmetics", false,
                () -> new ProfileStatBreakdownGUI(p, p, ProfileStatBreakdownGUI.Tab.ALL).open()));
        list.add(new GuiTarget("CosmeticsGUI", "cosmetics", false,
                () -> plugin.getGuiManager().openCosmeticsMenu(p)));

        CosmeticTemplate sampleTemplate = firstCosmeticTemplate();
        if (sampleTemplate != null) {
            list.add(new GuiTarget("CustomiseGUI", "cosmetics", false, () -> {
                ItemStack sword = buildSyntheticCosmeticItem(Material.DIAMOND_SWORD, sampleTemplate);
                plugin.getGuiManager().openCustomiseMenu(p, sampleTemplate, sword);
            }));
        }

        if (plugin.getTeleportationManager() != null) {
            list.add(new GuiTarget("KeystoneMenu", "teleportation", false, () -> KeystoneMenu.open(p)));
        }

        if (plugin.getForgeManager() != null) {
            list.add(new GuiTarget("ForgeGUI", "forge", false, () -> {
                fakePlayer.getPlayer().getInventory().setItem(0, new ItemStack(Material.NETHERITE_SWORD));
                plugin.getForgeManager().openGui(p);
            }));
        }

        AbyssalManager am = plugin.getAbyssalManager();
        if (am != null) {
            list.add(new GuiTarget("AbyssalMenuGUI", "abyssal", false,
                    () -> p.openInventory(new AbyssalMenuGUI(p, am).getInventory())));
            list.add(new GuiTarget("AbyssalRefinerGUI", "abyssal", false,
                    () -> p.openInventory(new AbyssalRefinerGUI(p, am).getInventory())));
            list.add(new GuiTarget("AbyssalTransferGUI", "abyssal", false, () -> {
                fakePlayer.getPlayer().getInventory().setItem(0, new ItemStack(Material.AMETHYST_SHARD, 4));
                p.openInventory(new AbyssalTransferGUI(p, am).getInventory());
            }));
            list.add(new GuiTarget("AbyssalStashGUI", "abyssal", false,
                    () -> p.openInventory(new AbyssalStashGUI(p, am).getInventory())));
        }

        list.add(new GuiTarget("GuildHubGUI", "guilds", false, () -> GuildHubGUI.open(p)));

        if (plugin.getPetManager() != null) {
            list.add(new GuiTarget("PetMenuGUI (Player)", "pets", false,
                    () -> new PetMenuGUI(p, plugin.getPetManager(), 0).open()));
            list.add(new GuiTarget("PetMenuGUI (Admin)", "pets", true,
                    () -> new PetMenuGUI(a, plugin.getPetManager(), 0, null, true).open()));
        }

        if (plugin.getRngManager() != null) {
            list.add(new GuiTarget("RngGUI", "rng-pity", false, () -> RngGUI.open(p, null)));
            list.add(new GuiTarget("RngAdminGUI", "rng-pity", true, () -> RngAdminGUI.open(a, null)));
        }

        if (plugin.getPityManager() != null) {
            list.add(new GuiTarget("PityGUI", "rng-pity", false, () -> PityGUI.open(p)));
            list.add(new GuiTarget("PityAdminGUI", "rng-pity", true, () -> PityAdminGUI.open(a)));
        }

        if (plugin.getDcXpService() != null) {
            list.add(new GuiTarget("ClearanceGUI", "clearance", false, () -> ClearanceGUI.open(p, p)));
        }

        if (plugin.getVaultService() != null) {
            list.add(new GuiTarget("PlayerVaultMenuGUI", "vaults", false,
                    () -> plugin.getVaultService().openVaultMenu(p)));
        }

        if (plugin.getEventManager() != null) {
            list.add(new GuiTarget("EventCalendarGUI", "event", false,
                    () -> plugin.getEventManager().openCalendarGUI(p, 0)));
        }

        ItemModule im = plugin.getItemModule();
        if (im != null && im.getItemBrowserGUI() != null) {
            list.add(new GuiTarget("ItemBrowserGUI (Admin)", "items", true,
                    () -> im.getItemBrowserGUI().open(a)));
        }

        if (plugin.getCuratorManager() != null) {
            list.add(new GuiTarget("CuratorGUI (Admin)", "curator", true,
                    () -> plugin.getCuratorManager().openGui(a, CuratorEntry.FilterMode.ALL)));
        }

        if (plugin.getNpcRegistry() != null && plugin.getNpcDialogueEngine() != null) {
            DossierGUI dossier = new DossierGUI(plugin.getNpcRegistry(), plugin.getNpcDialogueEngine());
            list.add(new GuiTarget("DossierGUI (Dossier)", "npc", false, () -> dossier.openDossier(p, 0)));
            list.add(new GuiTarget("DossierGUI (Timeline)", "npc", false, () -> dossier.openTimeline(p)));
        }

        if (plugin.getWarpMenuGUI() != null) {
            list.add(new GuiTarget("WarpMenuGUI", "npc", true, () -> plugin.getWarpMenuGUI().open(a)));
        }

        var rs = plugin.getRandomScriptsManager();
        if (rs != null) {
            if (rs.getSlumsOperationsService() != null) {
                list.add(new GuiTarget("SlumsBountyGUI", "randomscripts", false,
                        () -> rs.getSlumsOperationsService().openBountyGui(p)));
                list.add(new GuiTarget("SlumsSmugglerGUI", "randomscripts", false,
                        () -> rs.getSlumsOperationsService().openSmugglerGui(p)));
            }
            if (rs.getCasinoButlerService() != null) {
                list.add(new GuiTarget("CasinoButlerGUI", "randomscripts", false,
                        () -> CasinoButlerGUI.openPreview(rs.getCasinoButlerService(), p, CasinoButlerService.Section.STANDARD, 0)));
            }
            if (rs.getCasinoVipService() != null) {
                list.add(new GuiTarget("CasinoConciergeGUI", "randomscripts", false,
                        () -> CasinoConciergeGUI.open(rs.getCasinoVipService(), p, 0)));
            }
            if (rs.getLaserGateService() != null) {
                list.add(new GuiTarget("LaserGateGUI (Admin)", "randomscripts", true,
                        () -> LaserGateGUI.openMain(rs.getLaserGateService(), a)));
            }
        }

        return list;
    }

    private List<Integer> beginGuiAudit(SandboxFakePlayer actor, GuiTarget target, int[] checksOut) {
        actor.resetInventoryAndView();
        SandboxContext.setActiveProbe(target.name() + " [open]");

        try {
            target.opener().run();
        } catch (Throwable t) {
            ledger.recordException(BugFinding.Severity.HIGH, BugFinding.Category.GUI_OPEN_ERROR,
                    target.module(), target.name(),
                    "Exception opening GUI " + target.name(),
                    "Open " + target.name() + " with a player lacking data / in empty state.", t);
            actor.cleanupWorldDropArtifacts();
            SandboxContext.setActiveProbe(null);
            return Collections.emptyList();
        }

        Inventory top = actor.getActiveTopInventory();
        if (actor.getTrace().openedInventories.isEmpty() || top == null || top.getHolder() == null) {
            // Some menus intentionally decline to open if prerequisites aren't met (e.g. Warp/Guild if disabled)
            SandboxContext.setActiveProbe(null);
            return Collections.emptyList();
        }

        // Snapshot non-empty slots before testing clicks/drags
        int topSize = top.getSize();
        List<Integer> populatedSlots = new ArrayList<>();
        for (int s = 0; s < topSize; s++) {
            ItemStack item = top.getItem(s);
            if (item != null && !item.getType().isAir()) {
                populatedSlots.add(s);
                checkLoreFormatting(target, s, item);
            }
        }

        // 1. Test InventoryDragEvent protection over top inventory slots
        if (!populatedSlots.isEmpty()) {
            int probeSlot = populatedSlots.get(0);
            SandboxContext.setActiveProbe(target.name() + " [drag@" + probeSlot + "]");
            InventoryView view = actor.getActiveView();
            Map<Integer, ItemStack> dragMap = new HashMap<>();
            dragMap.put(probeSlot, new ItemStack(Material.DIRT, 1));
            InventoryDragEvent dragEvent = new InventoryDragEvent(
                    view, new ItemStack(Material.AIR), new ItemStack(Material.DIRT, 1), false, dragMap);
            try {
                Bukkit.getPluginManager().callEvent(dragEvent);
                checksOut[0]++;
                if (!dragEvent.isCancelled()) {
                    ledger.record(BugFinding.Severity.CRITICAL, BugFinding.Category.GUI_DRAG_LEAK,
                            target.module(), target.name() + "[drag]",
                            "InventoryDragEvent onto top GUI slots is NOT cancelled!",
                            "Drag items across top slots of " + target.name() + " (potential item insertion/overwrite).", null);
                }
            } catch (Throwable t) {
                ledger.recordException(BugFinding.Severity.HIGH, BugFinding.Category.GUI_CLICK_ERROR,
                        target.module(), target.name() + "[drag]",
                        "Exception handling InventoryDragEvent",
                        "Drag item across " + target.name(), t);
            }
        }

        return populatedSlots;
    }

    private int auditSingleSlot(SandboxFakePlayer actor, GuiTarget target, int slot) {
        int slotChecks = 0;
        actor.resetInventoryAndView();
        SandboxContext.setActiveProbe(target.name() + " [reopen@" + slot + "]");
        try {
            target.opener().run();
        } catch (Throwable ignored) {
            return 0;
        }
        Inventory curTop = actor.getActiveTopInventory();
        if (curTop == null || slot >= curTop.getSize()) return 0;
        ItemStack slotItem = curTop.getItem(slot);
        if (slotItem == null || slotItem.getType().isAir()) return 0;

        // Skip static glass borders/background panes for CTA audit, still test shift leak once
        boolean isFillerPane = slotItem.getType().name().endsWith("_STAINED_GLASS_PANE");
        if (isFillerPane && slot != 0 && slot != 9 && slot != 16) {
            if (slot == 1) {
                checkSlotSecurityClick(actor, target, slot);
                slotChecks++;
            }
            return slotChecks;
        }

        if (isDestructiveAdminButton(target, slotItem)) {
            checkSlotSecurityClick(actor, target, slot);
            return slotChecks + 1;
        }

        // Security check (SHIFT_LEFT / NUMBER_KEY / SWAP_OFFHAND)
        checkSlotSecurityClick(actor, target, slot);
        slotChecks++;

        // Reset clean copy for functional CTA test (LEFT click, then RIGHT if inert)
        actor.resetInventoryAndView();
        try {
            target.opener().run();
        } catch (Throwable ignored) {
            actor.cleanupWorldDropArtifacts();
            return slotChecks;
        }
        curTop = actor.getActiveTopInventory();
        if (curTop == null || slot >= curTop.getSize()) {
            actor.cleanupWorldDropArtifacts();
            return slotChecks;
        }
        ItemStack freshItem = curTop.getItem(slot);
        if (freshItem == null || freshItem.getType().isAir()) {
            actor.cleanupWorldDropArtifacts();
            return slotChecks;
        }

        String itemFingerprint = describeSlotItem(freshItem);
        String[] beforeSnapshot = snapshotInventoryStrings(curTop);
        actor.getTrace().reset();

        SandboxContext.setActiveProbe(target.name() + " [LEFT@" + slot + " " + itemFingerprint + "]");
        boolean reacted = dispatchClickAndDetectReaction(
                actor, target, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL, beforeSnapshot);
        slotChecks++;

        if (!reacted && expectsInteractiveAction(freshItem, slot)) {
            actor.resetInventoryAndView();
            try {
                target.opener().run();
            } catch (Throwable ignored) {
                actor.cleanupWorldDropArtifacts();
                return slotChecks;
            }
            curTop = actor.getActiveTopInventory();
            if (curTop != null && slot < curTop.getSize()) {
                String[] beforeRight = snapshotInventoryStrings(curTop);
                actor.getTrace().reset();
                SandboxContext.setActiveProbe(target.name() + " [RIGHT@" + slot + " " + itemFingerprint + "]");
                reacted = dispatchClickAndDetectReaction(
                        actor, target, slot, ClickType.RIGHT, InventoryAction.PICKUP_HALF, beforeRight);
                slotChecks++;
            }
            if (!reacted) {
                ledger.record(BugFinding.Severity.MEDIUM, BugFinding.Category.GUI_DEAD_BUTTON,
                        target.module(), target.name() + "[slot " + slot + "]",
                        "Button advertises interaction ('" + itemFingerprint + "') but Left+Right clicks produced zero response.",
                        "Open " + target.name() + " and click slot " + slot + " (" + itemFingerprint + ").",
                        null);
            }
        }

        actor.cleanupWorldDropArtifacts();
        return slotChecks;
    }

    private void checkSlotSecurityClick(SandboxFakePlayer actor, GuiTarget target, int slot) {
        ClickType[] dangerousClicks = {ClickType.SHIFT_LEFT, ClickType.NUMBER_KEY, ClickType.SWAP_OFFHAND};
        InventoryAction[] actions = {InventoryAction.MOVE_TO_OTHER_INVENTORY, InventoryAction.HOTBAR_SWAP, InventoryAction.HOTBAR_SWAP};

        for (int i = 0; i < dangerousClicks.length; i++) {
            // Re-open fresh GUI before each security click so menu-closing buttons don't leak onto Crafting view
            actor.resetInventoryAndView();
            SandboxContext.setActiveProbe(target.name() + " [" + dangerousClicks[i] + "@" + slot + "]");
            try {
                target.opener().run();
            } catch (Throwable ignored) {
                continue;
            }
            Inventory top = actor.getActiveTopInventory();
            if (top == null || top.getHolder() == null || slot >= top.getSize()) {
                continue;
            }

            InventoryView view = actor.getActiveView();
            InventoryClickEvent ev = (dangerousClicks[i] == ClickType.NUMBER_KEY)
                    ? new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, slot, dangerousClicks[i], actions[i], 0)
                    : new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, slot, dangerousClicks[i], actions[i]);
            try {
                Bukkit.getPluginManager().callEvent(ev);
                if (!ev.isCancelled()) {
                    ledger.record(BugFinding.Severity.CRITICAL, BugFinding.Category.GUI_SLOT_LEAK,
                            target.module(), target.name() + "[slot " + slot + "]",
                            dangerousClicks[i].name() + " click on top slot was NOT cancelled!",
                            "Attempt " + dangerousClicks[i].name() + " on slot " + slot + " of " + target.name() + ".", null);
                }
            } catch (Throwable t) {
                ledger.recordException(BugFinding.Severity.HIGH, BugFinding.Category.GUI_CLICK_ERROR,
                        target.module(), target.name() + "[slot " + slot + "]",
                        "Exception during " + dangerousClicks[i].name() + " click",
                        "Click slot " + slot + " with " + dangerousClicks[i].name() + " in " + target.name(), t);
            }
        }
    }

    private boolean dispatchClickAndDetectReaction(
            SandboxFakePlayer actor,
            GuiTarget target,
            int slot,
            ClickType clickType,
            InventoryAction action,
            String[] beforeSnapshot
    ) {
        InventoryView view = actor.getActiveView();
        InventoryClickEvent click = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, slot, clickType, action);
        Inventory topBefore = actor.getActiveTopInventory();
        try {
            Bukkit.getPluginManager().callEvent(click);
        } catch (Throwable t) {
            ledger.recordException(BugFinding.Severity.HIGH, BugFinding.Category.GUI_CLICK_ERROR,
                    target.module(), target.name() + "[slot " + slot + "]",
                    "Exception during " + clickType.name() + " click",
                    "Click slot " + slot + " in " + target.name(), t);
            return true;
        }
        if (!click.isCancelled() && !isExplicitlyWhitelistedTopSlot(topBefore, slot)) {
            ledger.record(BugFinding.Severity.CRITICAL, BugFinding.Category.GUI_SLOT_LEAK,
                    target.module(), target.name() + "[slot " + slot + "]",
                    clickType.name() + " click on top GUI item was NOT cancelled!",
                    "Click slot " + slot + " in " + target.name() + ".", null);
        }
        if (actor.getTrace().hasReaction()) {
            return true;
        }
        Inventory topAfter = actor.getActiveTopInventory();
        if (topAfter != topBefore) {
            return true;
        }
        String[] afterSnapshot = snapshotInventoryStrings(topAfter);
        return !Arrays.equals(beforeSnapshot, afterSnapshot);
    }

    private static boolean isExplicitlyWhitelistedTopSlot(Inventory top, int slot) {
        if (top != null && top.getHolder() instanceof DceGui dce) {
            // Check only explicit whitelisting if future GUIs permit real item pickup
            return false;
        }
        return false;
    }

    private void runRaceTimingProbes(SandboxFakePlayer fakePlayer) {
        // 1. Rapid same-tick AbyssalStashGUI double-claim race
        AbyssalManager am = plugin.getAbyssalManager();
        if (am != null && am.getInventoryStore() != null) {
            SandboxContext.setActiveProbe("Timing: AbyssalStashGUI rapid double-claim");
            AbyssalInventoryStore store = am.getInventoryStore();
            try {
                UUID uid = fakePlayer.getUuid();
                store.addTransferStashItem(uid, new ItemStack(Material.DIAMOND, 1));
                store.addTransferStashItem(uid, new ItemStack(Material.EMERALD, 1));

                fakePlayer.resetInventoryAndView();
                AbyssalStashGUI stashGui = new AbyssalStashGUI(fakePlayer.getPlayer(), am);
                fakePlayer.getPlayer().openInventory(stashGui.getInventory());
                InventoryView view = fakePlayer.getActiveView();

                InventoryClickEvent c1 = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, 10, ClickType.LEFT, InventoryAction.PICKUP_ALL);
                InventoryClickEvent c2 = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, 10, ClickType.LEFT, InventoryAction.PICKUP_ALL);
                Bukkit.getPluginManager().callEvent(c1);
                Bukkit.getPluginManager().callEvent(c2);

                int remaining = store.getTransferStashCopy(uid).size();
                if (remaining == 0) {
                    ledger.record(BugFinding.Severity.HIGH, BugFinding.Category.GUI_CLICK_ERROR,
                            "abyssal", "AbyssalStashGUI.handleClick",
                            "Rapid same-tick double-click claimed BOTH stacked stash slots in 1 tick (cooldown lock failed).",
                            "Rapidly double-click slot 10 in AbyssalStashGUI within the same server tick.", null);
                }
            } catch (Throwable t) {
                ledger.recordException(BugFinding.Severity.HIGH, BugFinding.Category.EXCEPTION,
                        "abyssal", "Timing.AbyssalStashGUI",
                        "Exception in same-tick AbyssalStashGUI double-claim test",
                        "Double-click slot 10 in AbyssalStashGUI.", t);
            } finally {
                store.unload(fakePlayer.getUuid());
                fakePlayer.cleanupWorldDropArtifacts();
            }
        }

        // 2. Same-tick CustomiseGUI full-inventory double-detach exploit test
        CosmeticTemplate temp = firstCosmeticTemplate();
        if (temp != null && plugin.getGuiManager() != null) {
            SandboxContext.setActiveProbe("Timing: CustomiseGUI full-inv double-detach");
            try {
                fakePlayer.resetInventoryAndView();
                Inventory inv = fakePlayer.getPlayer().getInventory();
                for (int i = 0; i < 36; i++) {
                    inv.setItem(i, new ItemStack(Material.COBBLESTONE, 64));
                }
                ItemStack sword = buildSyntheticCosmeticItem(Material.DIAMOND_SWORD, temp);
                plugin.getGuiManager().openCustomiseMenu(fakePlayer.getPlayer(), temp, sword);
                InventoryView view = fakePlayer.getActiveView();

                int detachSlot = plugin.getCustomiseConfig() != null
                        ? plugin.getCustomiseConfig().getInt("detachItem.slot", 40)
                        : 40;
                InventoryClickEvent d1 = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, detachSlot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
                InventoryClickEvent d2 = new InventoryClickEvent(view, InventoryType.SlotType.CONTAINER, detachSlot, ClickType.LEFT, InventoryAction.PICKUP_ALL);
                Bukkit.getPluginManager().callEvent(d1);
                Bukkit.getPluginManager().callEvent(d2);

                NamespacedKey idKey = new NamespacedKey(plugin, "cosmetic_id");
                if (sword.hasItemMeta() && sword.getItemMeta().getPersistentDataContainer().has(idKey, PersistentDataType.STRING)) {
                    ledger.record(BugFinding.Severity.MEDIUM, BugFinding.Category.GUI_CLICK_ERROR,
                            "cosmetics", "CustomiseGUI.handleClick",
                            "Detach click did not strip cosmetic_id PDC from held item.",
                            "Open CustomiseGUI with full inventory and click detach slot " + detachSlot + ".", null);
                }
            } catch (Throwable t) {
                ledger.recordException(BugFinding.Severity.HIGH, BugFinding.Category.EXCEPTION,
                        "cosmetics", "Timing.CustomiseGUI",
                        "Exception in CustomiseGUI full-inventory detach stress test",
                        "Open CustomiseGUI with full inventory and click detach.", t);
            } finally {
                fakePlayer.cleanupWorldDropArtifacts();
            }
        }

        // 3. Forge READY-bay stuck output protection check (in memory only)
        ForgeManager fm = plugin.getForgeManager();
        if (fm != null) {
            SandboxContext.setActiveProbe("Timing: Forge missing-recipe READY bay guard");
            try {
                fakePlayer.resetInventoryAndView();
                var prof = fm.getProfile(fakePlayer.getPlayer());
                var bay = prof.getBay(0);
                if (bay != null) {
                    bay.start("__nonexistent_crawler_recipe__", 1000L, null);
                    bay.setStatus(dc.dcessentials.modules.forge.ForgeSlotState.Status.READY);
                    boolean handled = fm.claimBay(fakePlayer.getPlayer(), 0);
                    if (bay.getStatus() != dc.dcessentials.modules.forge.ForgeSlotState.Status.IDLE) {
                        ledger.record(BugFinding.Severity.HIGH, BugFinding.Category.EXCEPTION,
                                "forge", "ForgeManager.claimBay",
                                "Missing recipe READY bay remained stuck instead of resetting/refunding cleanly (handled=" + handled + ").",
                                "Set Forge bay recipeId to unknown id and call claimBay.", null);
                        bay.reset();
                    }
                }
            } catch (Throwable t) {
                ledger.recordException(BugFinding.Severity.HIGH, BugFinding.Category.EXCEPTION,
                        "forge", "Timing.ForgeReadyBay",
                        "Exception testing Forge READY bay fallback refund",
                        "Test ForgeManager.claimBay on missing recipe id.", t);
            } finally {
                fm.unloadSandboxProfile(fakePlayer.getUuid());
                fakePlayer.cleanupWorldDropArtifacts();
            }
        }
        SandboxContext.setActiveProbe(null);
    }

    private void validateItemRoundtrip(ItemModule im, KeystoneProfile kp, DCEItem item, SandboxFakePlayer fakePlayer) {
        ItemRegistry reg = im.getItemRegistry();
        var scrollReg = im.getScrollRegistry();
        if (reg == null || item == null) return;
        try {
            ItemStack stack = reg.createItemStack(item.getId(), 1);
            if (stack == null || stack.getType().isAir()) {
                ledger.record(BugFinding.Severity.MEDIUM, BugFinding.Category.ITEM_ROUNDTRIP,
                        "items", "ItemRegistry.createItemStack",
                        "DCEItem '" + item.getId() + "' produced null or AIR ItemStack.",
                        "Inspect YAML definition for DCE item '" + item.getId() + "'.", null);
                return;
            }
            if (!reg.isDCEItem(stack)) {
                ledger.record(BugFinding.Severity.HIGH, BugFinding.Category.ITEM_ROUNDTRIP,
                        "items", "ItemRegistry.isDCEItem",
                        "Newly created DCEItem '" + item.getId() + "' is missing dce_item_id PDC identity!",
                        "Run /dce give <player> " + item.getId(), null);
            }
            TooltipRenderer.renderItem(item, stack, scrollReg, TooltipMode.COMPACT, fakePlayer.getPlayer());
            TooltipRenderer.renderItem(item, stack, scrollReg, TooltipMode.EXPANDED, fakePlayer.getPlayer());
            KeystoneLoreTokens.bakeIntoItem(stack, fakePlayer.getPlayer(), kp);
            KeystoneLoreTokens.revertToBaseRate(stack);
            validateRenderedMeta(item.getId(), stack);
        } catch (Throwable t) {
            ledger.recordException(BugFinding.Severity.MEDIUM, BugFinding.Category.TOOLTIP_RENDER,
                    "items", "TooltipRenderer[" + item.getId() + "]",
                    "Exception rendering tooltip/tokens for DCEItem '" + item.getId() + "'",
                    "Give and inspect item " + item.getId() + " with active Keystone.", t);
        }
    }

    private void validateScrollRoundtrip(ItemModule im, ScrollModel sc) {
        var scrollReg = im.getScrollRegistry();
        if (scrollReg == null || sc == null) return;
        try {
            ItemStack stack = scrollReg.createScrollItem(sc.getId(), 1);
            if (stack == null || stack.getType().isAir()) {
                ledger.record(BugFinding.Severity.MEDIUM, BugFinding.Category.ITEM_ROUNDTRIP,
                        "items", "ScrollRegistry.createScrollItem",
                        "Scroll '" + sc.getId() + "' produced null or AIR ItemStack.",
                        "Check scroll YAML definition for '" + sc.getId() + "'.", null);
            }
        } catch (Throwable t) {
            ledger.recordException(BugFinding.Severity.MEDIUM, BugFinding.Category.ITEM_ROUNDTRIP,
                    "items", "ScrollModel[" + sc.getId() + "]",
                    "Exception constructing scroll '" + sc.getId() + "'",
                    "Check scroll template '" + sc.getId() + "'.", t);
        }
    }

    private void runInvariantAndFuzzProbes(SandboxFakePlayer fakePlayer) {
        // 5. GuildLevelSpec progression monotonicity invariant check
        SandboxContext.setActiveProbe("Invariant: GuildLevelSpec monotonicity");
        double prevCap = 0;
        int prevVaults = 0;
        int prevMembers = 0;
        for (int lvl = 1; lvl <= GuildLevelSpec.MAX_LEVEL; lvl++) {
            GuildLevelSpec spec = GuildLevelSpec.of(lvl);
            if (spec.getMaxBankBalance() < prevCap || spec.getVaults() < prevVaults || spec.getMaxMembers() < prevMembers) {
                ledger.record(BugFinding.Severity.MEDIUM, BugFinding.Category.EXCEPTION,
                        "guilds", "GuildLevelSpec[" + lvl + "]",
                        "GuildLevelSpec regression at Lv." + lvl + " (caps/vaults/members decreased from previous tier).",
                        "Inspect GuildLevelSpec.java.", null);
            }
            prevCap = spec.getMaxBankBalance();
            prevVaults = spec.getVaults();
            prevMembers = spec.getMaxMembers();
        }

        // 6. Adversarial TabComplete & safe read-only command edge-case fuzz
        SandboxContext.setActiveProbe("Fuzz: TabCompleter edge cases");
        DCEssentialsTabCompleter tab = new DCEssentialsTabCompleter();
        PluginCommand dceCmd = plugin.getCommand("dcessentials");
        String[][] edgeArgs = {
                {""},
                {"unknownsubcmd"},
                {"give", ""},
                {"give", "missingplayer", "unknown", "-1"},
                {"selectdrop", "mining", ""},
                {"givexp", "x", "abc", ""},
                {"level", "setlevel", "", "999"},
                {"diag", ""},
                {"loot", "roll", ""}
        };
        for (String[] args : edgeArgs) {
            try {
                tab.onTabComplete(fakePlayer.getPlayer(), dceCmd, "dce", args);
            } catch (Throwable t) {
                ledger.recordException(BugFinding.Severity.MEDIUM, BugFinding.Category.COMMAND_FUZZ,
                        "core", "DCEssentialsTabCompleter",
                        "TabCompleter threw exception on args " + Arrays.toString(args),
                        "Type /dce " + String.join(" ", args) + " and press Tab.", t);
            }
        }

        SandboxContext.setActiveProbe(null);
    }

    private void checkLoreFormatting(GuiTarget target, int slot, ItemStack item) {
        if (!item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        String title = meta.displayName() != null
                ? PlainTextComponentSerializer.plainText().serialize(meta.displayName())
                : (meta.hasDisplayName() ? meta.getDisplayName() : "");
        if (containsUnrenderedHexTag(title)) {
            ledger.record(BugFinding.Severity.LOW, BugFinding.Category.TOOLTIP_RENDER,
                    target.module(), target.name() + "[slot " + slot + "]",
                    "Unrendered hex color code in GUI item display name: '" + title + "'",
                    "Check ColorUtil.colorize() call in " + target.name(), null);
        }
        if (meta.hasLore() && meta.getLore() != null) {
            for (String line : meta.getLore()) {
                if (containsUnrenderedHexTag(line)) {
                    ledger.record(BugFinding.Severity.LOW, BugFinding.Category.TOOLTIP_RENDER,
                            target.module(), target.name() + "[slot " + slot + "]",
                            "Unrendered hex code in GUI lore line: '" + ChatColor.stripColor(line) + "'",
                            "Check ColorUtil.colorize() in " + target.name(), null);
                    break;
                }
            }
        }
    }

    private void validateRenderedMeta(String itemId, ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return;
        List<String> lore = meta.getLore();
        if (lore == null) return;
        for (String line : lore) {
            if (line == null) {
                ledger.record(BugFinding.Severity.MEDIUM, BugFinding.Category.TOOLTIP_RENDER,
                        "items", "TooltipRenderer[" + itemId + "]",
                        "Rendered lore contains a null line element.",
                        "Inspect lore configuration for DCEItem '" + itemId + "'.", null);
                break;
            }
            if (containsUnrenderedHexTag(line)) {
                ledger.record(BugFinding.Severity.LOW, BugFinding.Category.TOOLTIP_RENDER,
                        "items", "TooltipRenderer[" + itemId + "]",
                        "Unrendered hex tag left in item lore: '" + ChatColor.stripColor(line) + "'",
                        "Inspect lore formatting on DCEItem '" + itemId + "'.", null);
                break;
            }
        }
    }

    private static boolean containsUnrenderedHexTag(String s) {
        if (s == null || s.isEmpty()) return false;
        return s.contains("&#") || s.contains("<#") || s.contains("{#");
    }

    private static boolean expectsInteractiveAction(ItemStack item, int slot) {
        String text = fullPlainText(item).toLowerCase(Locale.ROOT);
        if (text.isBlank()) return false;
        for (String passive : PASSIVE_STATUS_KEYWORDS) {
            if (text.contains(passive)) return false;
        }
        // Check CTA phrases line-by-line while ignoring passive instructional notes/tips
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("tip:") || trimmed.startsWith("note:")) continue;
            for (String cta : DEAD_CTA_KEYWORDS) {
                if (trimmed.contains(cta)) return true;
            }
        }
        return false;
    }

    private static boolean isDestructiveAdminButton(GuiTarget target, ItemStack item) {
        if (!target.adminMode() && !"guilds".equals(target.module())) {
            return false;
        }
        String text = fullPlainText(item).toLowerCase(Locale.ROOT);
        for (String kw : DESTRUCTIVE_BUTTON_KEYWORDS) {
            if (text.contains(kw)) return true;
        }
        return false;
    }

    private static String fullPlainText(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return "";
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return "";
        StringBuilder sb = new StringBuilder();
        if (meta.displayName() != null) {
            sb.append(PlainTextComponentSerializer.plainText().serialize(meta.displayName())).append('\n');
        } else if (meta.hasDisplayName()) {
            sb.append(ChatColor.stripColor(meta.getDisplayName())).append('\n');
        }
        if (meta.hasLore() && meta.getLore() != null) {
            for (String line : meta.getLore()) {
                sb.append(ChatColor.stripColor(line)).append('\n');
            }
        }
        return sb.toString();
    }

    private static String describeSlotItem(ItemStack item) {
        if (item == null) return "AIR";
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (meta.displayName() != null) {
                String p = PlainTextComponentSerializer.plainText().serialize(meta.displayName()).trim();
                if (!p.isEmpty()) return p;
            }
            if (meta.hasDisplayName()) {
                String p = ChatColor.stripColor(meta.getDisplayName()).trim();
                if (!p.isEmpty()) return p;
            }
        }
        return item.getType().name();
    }

    private static String[] snapshotInventoryStrings(Inventory inv) {
        if (inv == null) return new String[0];
        String[] arr = new String[inv.getSize()];
        for (int i = 0; i < arr.length; i++) {
            ItemStack it = inv.getItem(i);
            arr[i] = (it == null || it.getType().isAir())
                    ? "AIR"
                    : it.getType().name() + "x" + it.getAmount() + ":" + describeSlotItem(it);
        }
        return arr;
    }

    private CosmeticTemplate firstCosmeticTemplate() {
        if (plugin.getTemplateRegistry() == null) return null;
        for (CosmeticTemplate t : plugin.getTemplateRegistry().getAllTemplates()) {
            if (t != null) return t;
        }
        return null;
    }

    private ItemStack buildSyntheticCosmeticItem(Material mat, CosmeticTemplate template) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            var pdc = meta.getPersistentDataContainer();
            pdc.set(new NamespacedKey(plugin, "cosmetic_id"), PersistentDataType.STRING, template.getId());
            pdc.set(new NamespacedKey(plugin, "cosmetic_color"), PersistentDataType.STRING, plugin.getSafeColor(template, null));
            pdc.set(new NamespacedKey(plugin, "cosmetic_original_name"), PersistentDataType.STRING, plugin.formatMaterialName(mat));
            meta.setLore(ColorUtil.colorize(List.of("&7✦ Cosmetic: " + template.getItemName())));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void cleanupSyntheticState(SandboxFakePlayer fakePlayer, SandboxFakePlayer fakeAdmin) {
        fakePlayer.cleanupWorldDropArtifacts();
        fakeAdmin.cleanupWorldDropArtifacts();
        if (plugin.getProfileManager() != null) {
            plugin.getProfileManager().unloadProfile(fakePlayer.getPlayer());
            plugin.getProfileManager().unloadProfile(fakeAdmin.getPlayer());
        }
        if (plugin.getForgeManager() != null) {
            plugin.getForgeManager().unloadSandboxProfile(fakePlayer.getUuid());
            plugin.getForgeManager().unloadSandboxProfile(fakeAdmin.getUuid());
        }
        if (plugin.getPetManager() != null) {
            plugin.getPetManager().unloadSandboxProfile(fakePlayer.getUuid());
            plugin.getPetManager().unloadSandboxProfile(fakeAdmin.getUuid());
        }
        if (plugin.getAbyssalManager() != null && plugin.getAbyssalManager().getInventoryStore() != null) {
            plugin.getAbyssalManager().getInventoryStore().unload(fakePlayer.getUuid());
            plugin.getAbyssalManager().getInventoryStore().unload(fakeAdmin.getUuid());
        }
    }
}
