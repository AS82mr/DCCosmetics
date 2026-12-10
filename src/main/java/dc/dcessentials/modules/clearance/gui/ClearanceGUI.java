package dc.dcessentials.modules.clearance.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.gui.ProfileGUI;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.modules.clearance.ClearanceBracket;
import dc.dcessentials.modules.clearance.DcXpPillar;
import dc.dcessentials.modules.clearance.DcXpService;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.vaults.VaultService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * GemShop-aligned 54-Slot Operative Clearance Matrix (/level, /clearance):
 * - Canonical {@code mygui:gui_menu} frame via {@link GemShopGuiFrame}
 * - 4 stationary right-sidebar view tabs (Slots 17, 26, 35, 44) with single LIME indicator
 * - Serpentine Rank Roadmap Maze (Recruit -> Paradox) + Serpentine Level Maze (Lv.1 -> 500)
 * - 7 DC XP Pillars with inline feat drill-down and live Passives + Advice breakdown
 * - Zero cursor resets (in-place renders + direct inventory transitions)
 */
public class ClearanceGUI implements DceGui, Listener {

    private enum ClearanceTab {
        ROADMAP(0, "Rank Roadmap", "&#C084FC", GuiHeadCatalog.PITY_MILESTONES),
        MAZE(1, "Level Maze", "&#38BDF8", GuiHeadCatalog.PROFILE_CLEARANCE),
        PILLARS(2, "XP Pillars", "&#84E2CD", GuiHeadCatalog.HUB_CUBE),
        PASSIVES(3, "Passives & Advice", "&#34D399", GuiHeadCatalog.SYNERGY_WISDOM);

        final int index;
        final String title;
        final String hex;
        final String headTexture;

        ClearanceTab(int index, String title, String hex, String headTexture) {
            this.index = index;
            this.title = title;
            this.hex = hex;
            this.headTexture = headTexture;
        }
    }

    /** Serpentine 24-slot level path matching Skills timeline flow inside the 6x4 AIR canvas. */
    private static final int[] LEVEL_MAZE_SLOTS = {
            10, 11, 12, 13, 14, 15,
            24, 23, 22, 21, 20, 19,
            28, 29, 30, 31, 32, 33,
            42, 41, 40, 39, 38, 37
    };

    /** 14 Rank slots winding cleanly across Rows 1-3 with 4 visual bridge panes at turns/steps. */
    private static final int[] RANK_MAZE_SLOTS = {
            10, 11, 12, 13, 14, // Recruit .. Specialist (Row 1 L->R)
            24, 23, 22, 21, 20, // Pathfinder .. Sovereign (Row 2 R->L)
            28, 29, 31, 33      // Executioner .. Paradox Apex (Row 3 L->R)
    };
    private static final int[] RANK_BRIDGE_SLOTS = {15, 19, 30, 32};
    private static final int[] RANK_BRIDGE_PRE_INDEX = {4, 9, 11, 12};

    private static final int[] PILLAR_SLOTS = {10, 11, 12, 13, 14, 15, 19};
    private static final int[] FEAT_DRILLDOWN_SLOTS = {
            28, 29, 30, 31, 32, 33,
            37, 38, 39, 40, 41, 42
    };
    private static final int[] PASSIVE_SLOTS = {10, 11, 12, 13, 14, 15};
    private static final int[] ADVICE_SLOTS = {28, 29, 30, 31, 32, 33};

    private static final int LEVELS_PER_PAGE = LEVEL_MAZE_SLOTS.length; // 24
    private static final int MAX_MAZE_PAGE = (DcXpService.MAX_STAT_SCALING_LEVEL - 1) / LEVELS_PER_PAGE; // 20 (Lv 481-500)

    private final Player viewer;
    private final Player target;
    private ClearanceTab activeTab;
    private int mazePage;
    private DcXpPillar selectedPillar;
    private int featPage;
    private final Inventory inventory;

    private final Map<Integer, ClearanceTab> slotToTab = new HashMap<>();
    private final Map<Integer, ClearanceBracket> slotToBracket = new HashMap<>();
    private final Map<Integer, DcXpPillar> slotToPillar = new HashMap<>();
    private boolean hasNextFeatPage = false;

    /** Zero-arg constructor strictly for Bukkit Listener registration. */
    public ClearanceGUI() {
        this.viewer = null;
        this.target = null;
        this.activeTab = ClearanceTab.ROADMAP;
        this.mazePage = 0;
        this.selectedPillar = DcXpPillar.SKILLS;
        this.featPage = 0;
        this.inventory = null;
    }

    public ClearanceGUI(Player viewer, Player target, int initialTab, DcXpPillar drilldownPillar) {
        this.viewer = viewer;
        this.target = target;
        DcXpService dcXp = DCCosmetics.getInstance().getDcXpService();
        int curLevel = (dcXp != null && target != null) ? dcXp.getLevel(target) : 1;
        this.mazePage = Math.max(0, Math.min(MAX_MAZE_PAGE, (Math.min(DcXpService.MAX_STAT_SCALING_LEVEL, Math.max(1, curLevel)) - 1) / LEVELS_PER_PAGE));

        if (drilldownPillar != null) {
            this.activeTab = ClearanceTab.PILLARS;
            this.selectedPillar = drilldownPillar;
        } else {
            this.selectedPillar = DcXpPillar.SKILLS;
            ClearanceTab[] tabs = ClearanceTab.values();
            this.activeTab = (initialTab >= 0 && initialTab < tabs.length) ? tabs[initialTab] : ClearanceTab.ROADMAP;
        }
        this.featPage = 0;

        String title = GemShopGuiFrame.resolveTitle(
                viewer,
                "Clearance",
                target != null ? target.getName() : "Matrix",
                "&#84E2CD"
        );
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    public static void open(Player viewer, Player target) {
        if (viewer == null || target == null) return;
        GemShopGuiFrame.captureOpenParent(viewer);
        ClearanceGUI gui = new ClearanceGUI(viewer, target, 0, null);
        GemShopGuiFrame.transition(viewer, gui.getInventory());
    }

    public Player getTarget() {
        return target;
    }

    private void render() {
        if (inventory == null || viewer == null || target == null) return;

        slotToTab.clear();
        slotToBracket.clear();
        slotToPillar.clear();
        hasNextFeatPage = false;

        GemShopGuiFrame.applyChrome(inventory, activeTab.index, -1);

        DcXpService dcXp = DCCosmetics.getInstance().getDcXpService();
        if (dcXp == null) return;

        renderIdentityAndChrome(dcXp);
        renderSidebar(dcXp);

        switch (activeTab) {
            case ROADMAP -> renderRoadmapTab(dcXp);
            case MAZE -> renderLevelMazeTab(dcXp);
            case PILLARS -> renderPillarsTab(dcXp);
            case PASSIVES -> renderPassivesTab(dcXp);
        }
    }

    private void renderIdentityAndChrome(DcXpService dcXp) {
        int level = dcXp.getLevel(target);
        int effLevel = dcXp.getEffectiveLevel(target);
        int totalXp = dcXp.getTotalDcXp(target);
        int curXp = dcXp.getXpIntoCurrentLevel(target);
        int reqXp = dcXp.getXpRequiredForNextLevel(target);
        double ratio = reqXp > 0 ? Math.min(1.0, (double) curXp / reqXp) : 1.0;
        int pct = (int) Math.min(100, Math.round(ratio * 100.0));

        ClearanceBracket bracket = ClearanceBracket.fromLevel(level);
        String rankTag = FontImageUtil.clearanceTag(level);
        String bar = FontImageUtil.buildSegmentedBar("prog_bar", ratio, 10);

        List<String> hubLore = new ArrayList<>();
        hubLore.add(" ");
        hubLore.add("&7┃ Rank: " + rankTag);
        hubLore.add("&f┃ &7Level: " + bracket.getColor() + "Lv." + level
                + " &8/ " + DcXpService.MAX_STAT_SCALING_LEVEL
                + (level > DcXpService.MAX_STAT_SCALING_LEVEL ? " &#34D399(Paradox)" : ""));
        hubLore.add("&f┃ &7Sector: &f" + bracket.getLoreSubtitle());
        hubLore.add("&f┃ &7Progress: " + bar + " &f" + fmtInt(curXp) + "&7/&f" + fmtInt(reqXp) + " " + FontImageUtil.dcLogoTag() + " &7XP &8(" + pct + "%)");
        hubLore.add("&f┃ &7Lifetime XP: &#38BDF8" + fmtInt(totalXp) + " " + FontImageUtil.dcLogoTag() + " &#38BDF8XP");
        if (level > effLevel) {
            hubLore.add("&f┃ &7Stat Scaling Cap: &#34D399Lv." + effLevel + " Maxed");
        }
        hubLore.add(" ");
        hubLore.add("&#FBBF24Click to return to Profile");

        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createPlayerHead(
                target,
                bracket.getColor() + "&l" + target.getName() + " &8| &#84E2CDLv." + level,
                hubLore
        ));

        // Slot 45: Live Telemetry Orb
        VaultService vs = DCCosmetics.getInstance().getVaultService();
        int vaultsUnlocked = vs != null ? vs.getUnlockedVaultCount(target) : 0;
        int vaultsCap = vs != null ? vs.getMaxCap() : VaultService.DEFAULT_MAX_CAP;

        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.INFO_ORB,
                "&#84E2CD&lActive Clearance Telemetry",
                List.of(
                        " ",
                        "&7┃ Max Health: &#EF4444+" + fmt(dcXp.getClearanceMaxHpBonus(target)) + " HP",
                        "&f┃ &7Skill Wisdom: &#84E2CD+" + fmt(dcXp.getClearanceWisdomPct(target)) + "%",
                        "&f┃ &7RNG Luck: &#FBBF24+" + fmt(dcXp.getClearanceLuckPct(target)) + "%",
                        "&f┃ &7Surge / Ward: &#F59E0B+" + fmt(dcXp.getClearanceSurgeBonus(target))
                                + "% &7/ &#60A5FA+" + fmt(dcXp.getClearanceWardBonus(target)) + "%",
                        "&f┃ &7Keystone Energy: &#38BDF8+" + dcXp.getClearanceMaxEnergyBonus(target)
                                + " &8(Cost -" + fmt(dcXp.getClearanceCostReductionPct(target)) + "%)",
                        "&f┃ &7Storage Vaults: &#34D399" + vaultsUnlocked + "&7/&f" + vaultsCap
                ),
                false
        ));

        // Slot 46: Canonical Back Button
        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
    }

    private void renderSidebar(DcXpService dcXp) {
        int level = dcXp.getLevel(target);
        ClearanceBracket bracket = ClearanceBracket.fromLevel(level);
        DcXpService.PlayerClearanceState state = dcXp.getState(target.getUniqueId());
        int recordedFeats = state != null ? state.getFeats().size() : 0;

        for (ClearanceTab tab : ClearanceTab.values()) {
            int slot = GemShopGuiFrame.SIDEBAR_SLOTS[tab.index];
            slotToTab.put(slot, tab);
            boolean active = (tab == activeTab);

            List<String> lore = new ArrayList<>();
            lore.add(" ");
            switch (tab) {
                case ROADMAP -> {
                    lore.add("&7┃ View all 14 Operative Brackets");
                    lore.add("&f┃ &7along the winding Rank Maze.");
                    lore.add(" ");
                    lore.add("&7┃ Active Rank: " + FontImageUtil.clearanceTag(level)
                            + " " + bracket.getColor() + bracket.getTitle());
                    lore.add("&f┃ &7Click any Rank to inspect its levels.");
                }
                case MAZE -> {
                    int startLv = (mazePage * LEVELS_PER_PAGE) + 1;
                    int endLv = Math.min(DcXpService.MAX_STAT_SCALING_LEVEL, startLv + LEVELS_PER_PAGE - 1);
                    lore.add("&7┃ Interactive serpentine trail from");
                    lore.add("&f┃ &7Clearance Lv.1 up to Lv.500 Paradox.");
                    lore.add(" ");
                    lore.add("&7┃ Page Range: &#38BDF8Lv." + startLv + "–" + endLv);
                    lore.add("&f┃ &7Current Target: " + bracket.getColor() + "Lv." + Math.min(500, level + 1));
                }
                case PILLARS -> {
                    lore.add("&7┃ Breakdown of all 7 exploit-free");
                    lore.add("&f┃ " + FontImageUtil.dcLogoTag() + " &7XP Pillars and milestone feats.");
                    lore.add(" ");
                    lore.add("&7┃ Selected: " + selectedPillar.getColorHex() + selectedPillar.getDisplayName());
                    lore.add("&f┃ &7Tracked Feats: &#34D399" + recordedFeats);
                }
                case PASSIVES -> {
                    lore.add("&7┃ Review cumulative passive stat");
                    lore.add("&f┃ &7scaling and fastest XP paths.");
                    lore.add(" ");
                    lore.add("&7┃ Max HP / Wisdom: &#EF4444+" + fmt(dcXp.getClearanceMaxHpBonus(target))
                            + " &7/ &#84E2CD+" + fmt(dcXp.getClearanceWisdomPct(target)) + "%");
                    lore.add("&f┃ &7Recommended Actions: &#34D399Up to 6");
                }
            }
            lore.add(" ");
            lore.add(active ? "&#34D399▶ Currently Selected" : "&#FDE047Click to Open Tab");

            ItemStack tabItem = (tab == ClearanceTab.MAZE)
                    ? GuiHeadCatalog.createClearanceEmblem(tab.hex + "&l" + tab.title, lore, active)
                    : GemShopGuiFrame.createHead(tab.headTexture, tab.hex + "&l" + tab.title, lore, active);
            inventory.setItem(slot, tabItem);
        }
    }

    private void renderRoadmapTab(DcXpService dcXp) {
        int level = dcXp.getLevel(target);
        ClearanceBracket currentBracket = ClearanceBracket.fromLevel(level);
        ClearanceBracket[] brackets = ClearanceBracket.values();

        // 4 turn/bridge connectors uniting Rows 1 -> 2 -> 3 cleanly inside the 6x4 canvas
        for (int i = 0; i < RANK_BRIDGE_SLOTS.length; i++) {
            int preIdx = RANK_BRIDGE_PRE_INDEX[i];
            ClearanceBracket pre = brackets[preIdx];
            Material paneMat;
            if (level > pre.getMaxLevel()) {
                paneMat = Material.LIME_STAINED_GLASS_PANE;
            } else if (pre == currentBracket) {
                paneMat = Material.YELLOW_STAINED_GLASS_PANE;
            } else {
                paneMat = Material.GRAY_STAINED_GLASS_PANE;
            }
            inventory.setItem(RANK_BRIDGE_SLOTS[i], GemShopGuiFrame.createPane(paneMat));
        }

        for (int i = 0; i < brackets.length && i < RANK_MAZE_SLOTS.length; i++) {
            ClearanceBracket b = brackets[i];
            int slot = RANK_MAZE_SLOTS[i];
            slotToBracket.put(slot, b);

            boolean pastCleared = level > b.getMaxLevel();
            boolean isCurrent = (b == currentBracket);
            boolean reached = level >= b.getMinLevel();

            String badge = FontImageUtil.clearanceTag(b.getMinLevel());
            String statusTag = pastCleared
                    ? FontImageUtil.tag("state_ready")
                    : (isCurrent ? FontImageUtil.tag("state_active") : FontImageUtil.tag("state_locked"));

            int spanLevels = (b == ClearanceBracket.PARADOX)
                    ? 1
                    : (b.getMaxLevel() - b.getMinLevel() + 1);
            int curIntoBracket = Math.max(0, Math.min(spanLevels, level - b.getMinLevel() + (isCurrent || pastCleared ? 1 : 0)));
            double ratio = (b == ClearanceBracket.PARADOX)
                    ? (reached ? 1.0 : 0.0)
                    : ((double) curIntoBracket / spanLevels);
            String bar = FontImageUtil.buildSegmentedBar("prog_bar", ratio, 10);

            String rangeText = b.getMinLevel() >= DcXpService.MAX_STAT_SCALING_LEVEL
                    ? "Lv.500+"
                    : "Lv." + b.getMinLevel() + "–" + b.getMaxLevel();

            List<String> lore = new ArrayList<>();
            lore.add(" ");
            lore.add("&7┃ Rank #" + (i + 1) + ": " + badge + " " + statusTag);
            lore.add("&f┃ &7Range: &f" + rangeText + " &8(" + b.getXpPerLevel() + " XP/Lv)");
            lore.add("&f┃ &7Sector: &7" + b.getLoreSubtitle());
            lore.add(" ");
            lore.add("&7┃ Bracket Bar: " + bar);
            lore.add("&f┃ &7Tier Unlocks: &#34D399" + summarizeBracketPerks(b));
            lore.add(" ");
            lore.add("&#38BDF8Click to inspect " + rangeText + " on the Level Maze");

            ItemStack icon;
            String title = b.getColor() + "&l" + (i + 1) + ". " + b.getTitle() + " &8(" + rangeText + ")";
            if (isCurrent) {
                icon = GemShopGuiFrame.createPlayerHead(target, title, lore);
                GemShopGuiFrame.applyMeta(icon, title, lore, true);
            } else if (pastCleared) {
                Material mat = (b == ClearanceBracket.PARADOX) ? Material.NETHER_STAR : Material.EMERALD;
                icon = GemShopGuiFrame.createSimpleItem(mat, title, lore, true);
            } else {
                Material lockedMat = (b.getMinLevel() >= 320) ? Material.GOLD_NUGGET : Material.IRON_NUGGET;
                icon = GemShopGuiFrame.createSimpleItem(lockedMat, title, lore, false);
            }
            inventory.setItem(slot, icon);
        }
    }

    private void renderLevelMazeTab(DcXpService dcXp) {
        int currentLevel = dcXp.getLevel(target);
        int curXp = dcXp.getXpIntoCurrentLevel(target);
        int reqXp = dcXp.getXpRequiredForNextLevel(target);
        double curRatio = reqXp > 0 ? Math.min(1.0, (double) curXp / reqXp) : 1.0;
        int curPct = (int) Math.min(100, Math.round(curRatio * 100.0));

        int startLv = (mazePage * LEVELS_PER_PAGE) + 1;
        int endLv = Math.min(DcXpService.MAX_STAT_SCALING_LEVEL, startLv + LEVELS_PER_PAGE - 1);

        for (int i = 0; i < LEVEL_MAZE_SLOTS.length; i++) {
            int lvl = startLv + i;
            if (lvl > DcXpService.MAX_STAT_SCALING_LEVEL) break;

            int slot = LEVEL_MAZE_SLOTS[i];
            ClearanceBracket b = ClearanceBracket.fromLevel(lvl);
            boolean completed = currentLevel >= lvl;
            boolean isNextTarget = (lvl == currentLevel + 1)
                    || (currentLevel >= DcXpService.MAX_STAT_SCALING_LEVEL && lvl == DcXpService.MAX_STAT_SCALING_LEVEL);
            boolean isMilestone = (lvl % 25 == 0) || (b.getMinLevel() == lvl);

            List<String> lore = new ArrayList<>();
            lore.add("&8Clearance Milestone | " + b.getColor() + b.getTitle());
            lore.add(" ");

            if (isNextTarget && currentLevel < DcXpService.MAX_STAT_SCALING_LEVEL) {
                lore.add("&#FFD166✦ &lProgress to Lv." + lvl + ":");
                lore.add("&7┃ " + FontImageUtil.buildSegmentedBar("prog_bar", curRatio, 10)
                        + " &f" + fmtInt(curXp) + "&7/&f" + fmtInt(reqXp) + " XP &8(" + curPct + "%)");
                lore.add("&f┃ &7Remaining: &#FBBF24" + fmtInt(Math.max(0, reqXp - curXp)) + " XP");
                lore.add(" ");
            } else if (completed) {
                lore.add("&#ABE284✦ &lMilestone Cleared:");
                lore.add("&7┃ Status: " + FontImageUtil.tag("state_ready")
                        + " &8(" + b.getXpPerLevel() + " XP step)");
                lore.add(" ");
            } else {
                int deltaXp = Math.max(0, ClearanceBracket.getTotalXpForLevel(lvl) - dcXp.getTotalDcXp(target));
                lore.add("&8✦ &lLocked Milestone:");
                lore.add("&7┃ Requires reaching &#FFFFFFLv." + (lvl - 1) + " &7first.");
                lore.add("&f┃ &7Total XP Needed: &#38BDF8" + fmtInt(deltaXp) + " XP away");
                lore.add(" ");
            }

            lore.add("&#84E2CD✦ &lRewards at Lv." + lvl + ":");
            appendLevelRewards(lore, lvl, b);

            String titlePrefix = isNextTarget && currentLevel < DcXpService.MAX_STAT_SCALING_LEVEL
                    ? "&#FFD166&lLv." + lvl + " &8| &#FFD166&l▶ Next Target"
                    : (completed
                    ? b.getColor() + "&lLv." + lvl + " &8| &#ABE284✔ Cleared"
                    : "&7&lLv." + lvl + " &8| &8🔒 Locked");

            ItemStack node;
            if (isNextTarget && currentLevel < DcXpService.MAX_STAT_SCALING_LEVEL) {
                node = GemShopGuiFrame.createPlayerHead(target, titlePrefix, lore);
                GemShopGuiFrame.applyMeta(node, titlePrefix, lore, true);
            } else if (completed) {
                Material mat = (lvl == DcXpService.MAX_STAT_SCALING_LEVEL)
                        ? Material.NETHER_STAR
                        : (isMilestone ? Material.EMERALD : Material.LIME_DYE);
                node = GemShopGuiFrame.createSimpleItem(mat, titlePrefix, lore, isMilestone);
            } else {
                Material mat = isMilestone ? Material.GOLD_NUGGET : Material.IRON_NUGGET;
                node = GemShopGuiFrame.createSimpleItem(mat, titlePrefix, lore, false);
            }
            inventory.setItem(slot, node);
        }

        // Bottom Rail Pagination (48, 49, 50)
        if (mazePage > 0) {
            inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PREV_PAGE,
                    "&#38BDF8&l« Previous 24 Levels (" + mazePage + "/" + (MAX_MAZE_PAGE + 1) + ")",
                    List.of(" ", "&7┃ Jump back to earlier Clearance tiers."),
                    false
            ));
        }

        int activePage = Math.max(0, Math.min(MAX_MAZE_PAGE, (Math.min(DcXpService.MAX_STAT_SCALING_LEVEL, Math.max(1, currentLevel)) - 1) / LEVELS_PER_PAGE));
        inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.HUB_CUBE,
                "&#84E2CD&lMaze Page " + (mazePage + 1) + " / " + (MAX_MAZE_PAGE + 1),
                List.of(
                        " ",
                        "&7┃ Viewing: &#FFFFFFLv." + startLv + "–" + endLv,
                        "&f┃ &7Your Level: " + ClearanceBracket.fromLevel(currentLevel).getColor() + "Lv." + currentLevel,
                        " ",
                        mazePage == activePage
                                ? "&#34D399▶ Viewing your active level page"
                                : "&#FDE047Click to jump to your active page (" + (activePage + 1) + ")"
                ),
                mazePage != activePage
        ));

        if (mazePage < MAX_MAZE_PAGE) {
            inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.NEXT_PAGE,
                    "&#38BDF8&lNext 24 Levels (" + (mazePage + 2) + "/" + (MAX_MAZE_PAGE + 1) + ") »",
                    List.of(" ", "&7┃ Advance further toward Paradox Lv.500."),
                    false
            ));
        }
    }

    private void renderPillarsTab(DcXpService dcXp) {
        Map<DcXpPillar, Integer> breakdown = dcXp.getPillarXpBreakdown(target.getUniqueId());
        int totalXp = Math.max(1, dcXp.getTotalDcXp(target));
        DcXpService.PlayerClearanceState state = dcXp.getState(target.getUniqueId());
        Map<String, DcXpService.FeatProgress> allFeats = state != null ? state.getFeats() : Collections.emptyMap();

        // Top 7 Pillar Selector Nodes (Slots 10..15, 19)
        DcXpPillar[] pillars = DcXpPillar.values();
        for (int i = 0; i < pillars.length && i < PILLAR_SLOTS.length; i++) {
            DcXpPillar pillar = pillars[i];
            int slot = PILLAR_SLOTS[i];
            slotToPillar.put(slot, pillar);

            int xp = breakdown.getOrDefault(pillar, 0);
            double share = Math.min(1.0, (double) xp / totalXp);
            int pct = (int) Math.round(share * 100.0);
            long featCount = allFeats.keySet().stream()
                    .filter(k -> k.startsWith(pillar.getFeatPrefix()))
                    .count();
            boolean selected = (pillar == selectedPillar);

            List<String> lore = new ArrayList<>();
            lore.add(" ");
            for (String wrapped : wrapLine(pillar.getDescription(), 38)) {
                lore.add("&7┃ " + wrapped);
            }
            lore.add(" ");
            lore.add("&7┃ Total XP Contributed: &#38BDF8" + fmtInt(xp) + " " + FontImageUtil.dcLogoTag() + " &#38BDF8XP &8(" + pct + "%)");
            lore.add("&f┃ &7Share: " + FontImageUtil.buildSegmentedBar("prog_bar", share, 8));
            lore.add("&f┃ &7Recorded Feats: &#34D399" + featCount);
            lore.add(" ");
            lore.add(selected ? "&#34D399▶ Inspecting below" : "&#FDE047Click to filter feats below");

            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    pillarHead(pillar),
                    pillar.getColorHex() + "&l" + pillar.getDisplayName(),
                    lore,
                    selected
            ));
        }

        // Inline Selected Pillar Feat Drill-Down (Rows 3-4: 28..33, 37..42 = 12 slots/page)
        List<Map.Entry<String, DcXpService.FeatProgress>> pillarFeats = new ArrayList<>();
        for (Map.Entry<String, DcXpService.FeatProgress> e : allFeats.entrySet()) {
            if (e.getKey().startsWith(selectedPillar.getFeatPrefix())) {
                pillarFeats.add(e);
            }
        }
        pillarFeats.sort(Comparator.comparingInt((Map.Entry<String, DcXpService.FeatProgress> e) -> e.getValue().getXpGranted()).reversed());

        if (pillarFeats.isEmpty()) {
            inventory.setItem(FEAT_DRILLDOWN_SLOTS[0], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.EMPTY_FILTER,
                    "&7&lNo " + selectedPillar.getDisplayName() + " Feats Yet",
                    List.of(
                            " ",
                            "&7┃ " + selectedPillar.getDescription(),
                            "&f┃ &7Progress in this pillar locks in permanent XP."
                    ),
                    false
            ));
            return;
        }

        int perPage = FEAT_DRILLDOWN_SLOTS.length;
        int totalPages = Math.max(1, (pillarFeats.size() + perPage - 1) / perPage);
        if (featPage >= totalPages) featPage = totalPages - 1;
        if (featPage < 0) featPage = 0;

        int start = featPage * perPage;
        int end = Math.min(pillarFeats.size(), start + perPage);
        hasNextFeatPage = end < pillarFeats.size();

        for (int i = start; i < end; i++) {
            Map.Entry<String, DcXpService.FeatProgress> entry = pillarFeats.get(i);
            DcXpService.FeatProgress fp = entry.getValue();
            int slot = FEAT_DRILLDOWN_SLOTS[i - start];
            String pretty = prettifyFeatKey(entry.getKey());

            inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                    selectedPillar.getIcon(),
                    selectedPillar.getColorHex() + "&l" + pretty,
                    List.of(
                            " ",
                            "&7┃ Status: " + FontImageUtil.tag("state_ready"),
                            "&f┃ &7Best Watermark: &#FFFFFF" + fmtInt(fp.getBestValue()),
                            "&f┃ &7XP Granted: &#34D399+" + fmtInt(fp.getXpGranted()) + " " + FontImageUtil.dcLogoTag() + " &#34D399XP"
                    ),
                    fp.getXpGranted() >= 500
            ));
        }

        if (totalPages > 1) {
            if (featPage > 0) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.PREV_PAGE,
                        "&#38BDF8&l« Previous Feats (" + featPage + "/" + totalPages + ")",
                        List.of(" ", "&7┃ View earlier feats in this pillar."),
                        false
                ));
            }
            if (hasNextFeatPage) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.NEXT_PAGE,
                        "&#38BDF8&lNext Feats (" + (featPage + 2) + "/" + totalPages + ") »",
                        List.of(" ", "&7┃ View more feats in this pillar."),
                        false
                ));
            }
        }
    }

    private void renderPassivesTab(DcXpService dcXp) {
        int level = dcXp.getLevel(target);
        int eff = dcXp.getEffectiveLevel(target);

        // Row 1 (Slots 10..15): 6 Passive Scaling Cards
        double hp = dcXp.getClearanceMaxHpBonus(target);
        double wisdom = dcXp.getClearanceWisdomPct(target);
        double luck = dcXp.getClearanceLuckPct(target);
        double surge = dcXp.getClearanceSurgeBonus(target);
        double ward = dcXp.getClearanceWardBonus(target);
        int maxEnergy = dcXp.getClearanceMaxEnergyBonus(target);
        double costShield = dcXp.getClearanceCostReductionPct(target);

        VaultService vs = DCCosmetics.getInstance().getVaultService();
        int vaultsUnlocked = vs != null ? vs.getUnlockedVaultCount(target) : 0;
        int vaultsCap = vs != null ? vs.getMaxCap() : VaultService.DEFAULT_MAX_CAP;
        int nextVaultLevel = ((Math.min(DcXpService.MAX_STAT_SCALING_LEVEL, level) / 50) + 1) * 50;

        inventory.setItem(PASSIVE_SLOTS[0], GemShopGuiFrame.createHead(
                GuiHeadCatalog.STAT_BASTION,
                "&#EF4444&lVitality Scaling (Max HP)",
                List.of(
                        " ",
                        "&7┃ Active Bonus: &#FFFFFF+" + fmt(hp) + " Max HP",
                        "&f┃ &7Bar: " + FontImageUtil.buildSegmentedBar("prog_bar", hp / 50.0, 8),
                        "&f┃ &7Curve: &7+0.1 HP per level &8(Cap +50.0 at Lv.500)"
                ),
                hp >= 50.0
        ));

        inventory.setItem(PASSIVE_SLOTS[1], GemShopGuiFrame.createHead(
                GuiHeadCatalog.SYNERGY_WISDOM,
                "&#84E2CD&lSkill Wisdom Scaling",
                List.of(
                        " ",
                        "&7┃ Active Bonus: &#FFFFFF+" + fmt(wisdom) + "% Skill Wisdom",
                        "&f┃ &7Bar: " + FontImageUtil.buildSegmentedBar("prog_bar", wisdom / 50.0, 8),
                        "&f┃ &7Curve: &7+0.1% Skill XP per level &8(Cap +50.0% at Lv.500)"
                ),
                wisdom >= 50.0
        ));

        inventory.setItem(PASSIVE_SLOTS[2], GemShopGuiFrame.createHead(
                GuiHeadCatalog.SYNERGY_LUCK,
                "&#FBBF24&lConvergence Luck",
                List.of(
                        " ",
                        "&7┃ Active Bonus: &#FFFFFF+" + fmt(luck) + "% RNG Luck",
                        "&f┃ &7Bar: " + FontImageUtil.buildSegmentedBar("prog_bar", luck / 100.0, 8),
                        "&f┃ &7Curve: &7+0.2% RNG Odds per level &8(Cap +100.0% at Lv.500)"
                ),
                luck >= 100.0
        ));

        inventory.setItem(PASSIVE_SLOTS[3], GemShopGuiFrame.createHead(
                GuiHeadCatalog.STAT_SURGE,
                "&#F59E0B&lSurge & &#60A5FA&lWard Cadence",
                List.of(
                        " ",
                        "&7┃ Active Surge: &#F59E0B+" + fmt(surge) + "% &8(+0.25% every 10 Lv)",
                        "&f┃ &7Active Ward: &#60A5FA+" + fmt(ward) + "% &8(+0.25% at Lv.5, 15, 25...)",
                        "&f┃ &7Cap Bonus: &7+12.5% Surge / +12.5% Ward"
                ),
                eff >= 500
        ));

        inventory.setItem(PASSIVE_SLOTS[4], GemShopGuiFrame.createHead(
                GuiHeadCatalog.STAT_CONDUIT,
                "&#38BDF8&lKeystone Capacity & Cost",
                List.of(
                        " ",
                        "&7┃ Max Energy: &#38BDF8+" + maxEnergy + " Energy &8(+15 every 25 Lv)",
                        "&f┃ &7Cost Shield: &#22D3EE-" + fmt(costShield) + "% Cost &8(-0.5% every 25 Lv)",
                        "&f┃ &7Cap Bonus: &7+300 Energy / -10.0% Cost Shield"
                ),
                eff >= 500
        ));

        inventory.setItem(PASSIVE_SLOTS[5], GemShopGuiFrame.createHead(
                GuiHeadCatalog.PROFILE_VAULTS,
                "&#34D399&lVault Milestones (/pv)",
                List.of(
                        " ",
                        "&7┃ Unlocked Vaults: &#34D399" + vaultsUnlocked + "&7/&f" + vaultsCap,
                        "&f┃ &7Schedule: &7+1 Vault Slot every 50 Levels",
                        "&f┃ &7Next Milestone: " + (nextVaultLevel <= 500 ? "&#FBBF24Lv." + nextVaultLevel : "&#34D399All Earned"),
                        "&f┃ &7Maxed Fallback: &#C084FC+75 Gems &8(Level-up only)"
                ),
                vaultsUnlocked >= vaultsCap
        ));

        // Row 3 (Slots 28..33): Live Fastest XP Recommendations
        List<String> recs = dcXp.getSmartRecommendations(target);
        if (recs.isEmpty()) {
            inventory.setItem(ADVICE_SLOTS[0], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.KEYSTONE_MISSION,
                    "&#34D399&lOptimal Operative Cadence",
                    List.of(
                            " ",
                            "&7┃ Keep advancing Skills, Companions, Bosses,",
                            "&f┃ &7and Guild Warfare to scale Clearance XP!"
                    ),
                    true
            ));
            return;
        }

        for (int i = 0; i < recs.size() && i < ADVICE_SLOTS.length; i++) {
            String rec = sanitizeDisplayText(recs.get(i));
            List<String> lore = new ArrayList<>();
            lore.add(" ");
            for (String line : wrapLine(rec, 36)) {
                lore.add("&7┃ " + line);
            }
            lore.add(" ");
            lore.add("&#84E2CDFastest live Clearance XP target");

            inventory.setItem(ADVICE_SLOTS[i], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.KEYSTONE_MISSION,
                    "&#FBBF24&lPriority Directive #" + (i + 1),
                    lore,
                    i == 0
            ));
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ClearanceGUI gui)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player clicker)) return;

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;

        if (slot == GemShopGuiFrame.BACK_SLOT) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.goBack(clicker);
            return;
        }
        if (slot == GemShopGuiFrame.HUB_SLOT) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.transition(clicker, new dc.dccosmetics.gui.ProfileGUI(clicker, gui.target).getInventory());
            return;
        }

        ClearanceTab clickedTab = gui.slotToTab.get(slot);
        if (clickedTab != null) {
            if (gui.activeTab != clickedTab) {
                gui.activeTab = clickedTab;
                clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            }
            return;
        }

        if (gui.activeTab == ClearanceTab.ROADMAP) {
            ClearanceBracket clickedBracket = gui.slotToBracket.get(slot);
            if (clickedBracket != null) {
                gui.activeTab = ClearanceTab.MAZE;
                gui.mazePage = Math.max(0, Math.min(MAX_MAZE_PAGE, (clickedBracket.getMinLevel() - 1) / LEVELS_PER_PAGE));
                clicker.playSound(clicker.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.75f, 1.2f);
                GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            }
            return;
        }

        if (gui.activeTab == ClearanceTab.MAZE) {
            if (slot == GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT && gui.mazePage > 0) {
                gui.mazePage--;
                clicker.playSound(clicker.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.15f);
                GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
                return;
            }
            if (slot == GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT && gui.mazePage < MAX_MAZE_PAGE) {
                gui.mazePage++;
                clicker.playSound(clicker.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.15f);
                GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
                return;
            }
            if (slot == GemShopGuiFrame.BOTTOM_CENTER_SLOT) {
                DcXpService dcXp = DCCosmetics.getInstance().getDcXpService();
                int lvl = dcXp != null ? dcXp.getLevel(gui.target) : 1;
                int activePage = Math.max(0, Math.min(MAX_MAZE_PAGE, (Math.min(DcXpService.MAX_STAT_SCALING_LEVEL, Math.max(1, lvl)) - 1) / LEVELS_PER_PAGE));
                if (gui.mazePage != activePage) {
                    gui.mazePage = activePage;
                    clicker.playSound(clicker.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.35f);
                    GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
                }
            }
            return;
        }

        if (gui.activeTab == ClearanceTab.PILLARS) {
            DcXpPillar clickedPillar = gui.slotToPillar.get(slot);
            if (clickedPillar != null && clickedPillar != gui.selectedPillar) {
                gui.selectedPillar = clickedPillar;
                gui.featPage = 0;
                clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
                GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
                return;
            }
            if (slot == GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT && gui.featPage > 0) {
                gui.featPage--;
                clicker.playSound(clicker.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.15f);
                GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
                return;
            }
            if (slot == GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT && gui.hasNextFeatPage) {
                gui.featPage++;
                clicker.playSound(clicker.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.15f);
                GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            }
        }
    }

    private static void appendLevelRewards(List<String> lore, int lvl, ClearanceBracket bracket) {
        lore.add("&7┃ +0.1 Max HP &8(Survival vitality)");
        lore.add("&f┃ &7+0.1% Skill Wisdom &8(All skills)");
        lore.add("&f┃ &7+0.2% Convergence Luck &8(RNG & Pity)");
        if (lvl % 10 == 0) {
            lore.add("&f┃ &#F59E0B+0.25% Surge &8(10-level step)");
        }
        if (lvl >= 5 && lvl % 10 == 5) {
            lore.add("&f┃ &#60A5FA+0.25% Ward &8(10-level offset)");
        }
        if (lvl % 25 == 0) {
            lore.add("&f┃ &#38BDF8+15 Max Keystone Energy");
            lore.add("&f┃ &#22D3EE-0.5% Keystone Cost Shield");
        }
        if (lvl % 50 == 0) {
            lore.add("&f┃ &#34D399+1 Permanent Storage Vault &8(+75 Gems if maxed)");
        }
        if (bracket.getMinLevel() == lvl) {
            lore.add("&f┃ " + FontImageUtil.clearanceTag(lvl) + " " + bracket.getColor()
                    + "Bracket Unlock: " + bracket.getTitle());
        }
    }

    private static String summarizeBracketPerks(ClearanceBracket b) {
        StringBuilder sb = new StringBuilder();
        sb.append("+").append(b == ClearanceBracket.PARADOX ? "Max Cap" : "Full Lv").append(" Stats");
        boolean hasVault = false;
        for (int lv = b.getMinLevel(); lv <= Math.min(b.getMaxLevel(), DcXpService.MAX_STAT_SCALING_LEVEL); lv++) {
            if (lv % 50 == 0) {
                hasVault = true;
                break;
            }
        }
        if (hasVault) {
            sb.append(", Vault Slot");
        } else {
            sb.append(", Energy/Surge");
        }
        return sb.toString();
    }

    private static String pillarHead(DcXpPillar pillar) {
        return switch (pillar) {
            case SKILLS -> GuiHeadCatalog.SYNERGY_WISDOM;
            case COMPANIONS -> GuiHeadCatalog.PROFILE_COMPANION;
            case STORYLINE -> GuiHeadCatalog.KEYSTONE_MISSION;
            case TEMPORAL -> GuiHeadCatalog.KEYSTONE_ENERGY_CUBE;
            case CONVERGENCE -> GuiHeadCatalog.CAT_BOSSES;
            case GUILDS -> GuiHeadCatalog.STAT_DEFENSE;
            case DIRECTIVES -> GuiHeadCatalog.CAT_CASINO;
        };
    }

    private static String prettifyFeatKey(String key) {
        if (key == null || key.isBlank()) return "Feat";
        String clean = key;
        for (DcXpPillar p : DcXpPillar.values()) {
            if (clean.startsWith(p.getFeatPrefix())) {
                clean = clean.substring(p.getFeatPrefix().length());
                break;
            }
        }
        clean = sanitizeDisplayText(clean).replace('_', ' ').trim();
        if (clean.isEmpty()) return "Milestone";
        StringBuilder sb = new StringBuilder();
        for (String part : clean.split("\\s+")) {
            if (part.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)))
              .append(part.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static String sanitizeDisplayText(String raw) {
        if (raw == null) return "";
        return raw
                .replaceAll("(?i)\\badapt\\b", "Skill")
                .replaceAll("(?i)\\bmastery\\b", "Milestone")
                .replaceAll("(?i)\\bmaster\\b", "Senior");
    }

    private static List<String> wrapLine(String text, int maxLen) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        String[] words = text.trim().split("\\s+");
        StringBuilder cur = new StringBuilder();
        for (String w : words) {
            if (cur.length() + w.length() + 1 > maxLen && !cur.isEmpty()) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            if (!cur.isEmpty()) cur.append(' ');
            cur.append(w);
        }
        if (!cur.isEmpty()) out.add(cur.toString());
        return out;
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

    private static String fmtInt(int val) {
        return String.format(Locale.US, "%,d", val);
    }
}
