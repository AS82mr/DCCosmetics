package dc.dccosmetics.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.model.PlayerProfile;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.AdaptHook;
import dc.dcessentials.modules.clearance.ClearanceBracket;
import dc.dcessentials.modules.items.model.ItemSetBonus;
import dc.dcessentials.modules.items.model.ItemStat;
import dc.dcessentials.modules.items.model.StatCategory;
import dc.dcessentials.modules.items.stats.PlayerStatSnapshot;
import dc.dcessentials.modules.items.stats.StatAggregator;
import dc.dcessentials.modules.items.tooltip.TooltipRenderer;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.pets.PetManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * De-bloated GemShop-framed 54-Slot Operative Stat Inspector (/profile stats):
 * - Canonical {@code mygui:gui_menu} frame via {@link GemShopGuiFrame}
 * - 4 clean sidebar domains (Offense, Defense, Utility, Synergy & Costs) with single LIME indicator
 * - Calm AIR canvas showing 5-6 stat cards on Row 1 + inline single-stat source drill-down on Rows 3-4
 * - Zero rainbow borders, zero duplicate buttons, zero cursor resets
 */
public class ProfileStatBreakdownGUI implements DceGui, Listener {

    public enum Tab {
        ALL("Offense (6)", GuiHeadCatalog.STAT_OFFENSE, StatCategory.OFFENSE, "#F87171", 0),
        OFFENSE("Offense (6)", GuiHeadCatalog.STAT_OFFENSE, StatCategory.OFFENSE, "#F87171", 0),
        DEFENSE("Defense (5)", GuiHeadCatalog.STAT_DEFENSE, StatCategory.DEFENSE, "#60A5FA", 1),
        UTILITY("Utility (5)", GuiHeadCatalog.STAT_UTILITY, StatCategory.UTILITY, "#A3E635", 2),
        WISDOM_COSTS("Synergy & Costs", GuiHeadCatalog.STAT_SYNERGY, null, "#C084FC", 3);

        private final String label;
        private final String headTexture;
        private final StatCategory statCategory;
        private final String hexColor;
        private final int sidebarIndex;

        Tab(String label, String headTexture, StatCategory statCategory, String hexColor, int sidebarIndex) {
            this.label = label;
            this.headTexture = headTexture;
            this.statCategory = statCategory;
            this.hexColor = hexColor;
            this.sidebarIndex = sidebarIndex;
        }

        public String getLabel() { return label; }
        public String getHeadTexture() { return headTexture; }
        public StatCategory getStatCategory() { return statCategory; }
        public String getHexColor() { return hexColor; }
        public int getSidebarIndex() { return sidebarIndex; }
    }

    private static final Tab[] SIDEBAR_TABS = {Tab.OFFENSE, Tab.DEFENSE, Tab.UTILITY, Tab.WISDOM_COSTS};
    private static final int[] DRILLDOWN_SLOTS = {
            28, 29, 30, 31, 32, 33,
            37, 38, 39, 40, 41, 42
    };

    private final Player viewer;
    private final OfflinePlayer target;
    private Tab activeTab;
    private ItemStat inspectedStat = null;
    private final Inventory inventory;

    private final Map<Integer, ItemStat> clickableStatSlots = new HashMap<>();

    public ProfileStatBreakdownGUI() {
        this.viewer = null;
        this.target = null;
        this.activeTab = Tab.OFFENSE;
        this.inventory = null;
    }

    public ProfileStatBreakdownGUI(Player viewer, OfflinePlayer target, Tab tab) {
        this.viewer = viewer;
        this.target = target != null ? target : viewer;
        this.activeTab = (tab == null || tab == Tab.ALL) ? Tab.OFFENSE : tab;

        String title = GemShopGuiFrame.resolveTitle(viewer, "Stats", "Inspector", "&#38BDF8");
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    private void render() {
        clickableStatSlots.clear();
        GemShopGuiFrame.applyChrome(inventory, activeTab.getSidebarIndex(), -1);

        Player onlineTarget = target.isOnline() ? target.getPlayer() : null;
        var itemMod = DCCosmetics.getInstance().getItemModule();
        StatAggregator agg = itemMod != null ? itemMod.getStatAggregator() : null;
        PlayerStatSnapshot snap = (onlineTarget != null && agg != null) ? agg.getSnapshot(onlineTarget) : null;

        renderSubjectHubHead(onlineTarget, snap);
        renderSidebarTabs();
        renderAllStatsGlanceHead(snap);

        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));

        if (onlineTarget == null || agg == null || snap == null) {
            inventory.setItem(21, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.EMPTY_FILTER,
                    "&#EF4444&lOperative Offline",
                    List.of(" ", "&7┃ Live stats and equipment breakdown", "&f┃ require the operative to be online."),
                    false
            ));
            return;
        }

        if (activeTab == Tab.WISDOM_COSTS) {
            renderSynergyAndCostsTab(onlineTarget, agg);
        } else {
            renderDomainStatsAndDrilldown(onlineTarget, agg, snap, activeTab.getStatCategory());
        }
    }

    private void renderSubjectHubHead(Player onlineTarget, PlayerStatSnapshot snap) {
        String targetName = target.getName() != null ? target.getName() : "Operative";
        List<String> lore = new ArrayList<>();
        lore.add(" ");
        if (onlineTarget != null && snap != null) {
            int activeCount = 0;
            int cappedCount = 0;
            for (ItemStat st : ItemStat.values()) {
                double val = snap.get(st);
                if (val > 0.0) {
                    activeCount++;
                    if (computeCapRatio(st, val) >= 0.999) cappedCount++;
                }
            }
            var dcXp = DCCosmetics.getInstance().getDcXpService();
            int lvl = dcXp != null ? dcXp.getLevel(onlineTarget) : 1;
            ClearanceBracket bracket = ClearanceBracket.fromLevel(lvl);
            lore.add("&7┃ Clearance: " + FontImageUtil.clearanceTag(lvl) + " "
                    + bracket.getColor() + "Lv." + lvl + " " + bracket.getTitle());
            lore.add("&f┃ &7Active Stats: &#34D399" + activeCount + "&7/&f16 &8| &7At Cap: &#FBBF24" + cappedCount);
            var npcEng = DCCosmetics.getInstance().getNpcDialogueEngine();
            int memCount = (npcEng != null && npcEng.getMemoryShardService() != null)
                    ? Math.min(8, npcEng.getMemoryShardService().getUnlockedCount(onlineTarget))
                    : 0;
            if (memCount > 0) {
                lore.add("&f┃ &7Memory Archive: &#C084FC" + memCount + "/8 &8(&#A3E635+"
                        + formatNum(memCount * 0.5) + "% Pierce &8| &#7DD3FC-" + formatNum(memCount * 0.25) + "% Heat&8)");
            }
        } else {
            lore.add("&7┃ Status: &cOffline");
        }
        lore.add("&f┃ &7Domain: " + activeTab.getHexColor() + activeTab.getLabel());
        lore.add(" ");
        lore.add("&#FCA5A5Click to return to Profile!");

        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createPlayerHead(
                target,
                "&#38BDF8&l" + targetName + " &8— &fStats",
                lore
        ));
    }

    private void renderSidebarTabs() {
        for (int i = 0; i < SIDEBAR_TABS.length; i++) {
            Tab tab = SIDEBAR_TABS[i];
            int slot = GemShopGuiFrame.SIDEBAR_SLOTS[i];
            boolean selected = tab == this.activeTab;

            String subtitle = switch (tab) {
                case OFFENSE -> "&7Bursts, cadence, armor cleave & finishers.";
                case DEFENSE -> "&7Mitigation, lifesteal, deflect, poise & ward.";
                case UTILITY -> "&7Fortune, gather cadence, artisan & keystone.";
                default -> "&7Cost shield, thermal shield, wisdom, sets & bond.";
            };

            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    tab.getHeadTexture(),
                    tab.getHexColor() + "&l" + tab.getLabel(),
                    List.of(
                            " ",
                            "&7┃ Status: " + FontImageUtil.tag(selected ? "state_active" : "state_parked"),
                            "&f┃ " + subtitle,
                            " ",
                            selected ? "&#34D399Viewing this domain!" : "&#FDE047Click to switch domain!"
                    ),
                    selected
            ));
        }
    }

    private void renderAllStatsGlanceHead(PlayerStatSnapshot snap) {
        List<String> lore = new ArrayList<>();
        lore.add(" ");
        if (snap == null) {
            lore.add("&7┃ Operative offline.");
        } else {
            appendGlanceGroup(lore, "&#F87171&lOffense:", StatCategory.OFFENSE, snap);
            lore.add(" ");
            appendGlanceGroup(lore, "&#60A5FA&lDefense:", StatCategory.DEFENSE, snap);
            lore.add(" ");
            appendGlanceGroup(lore, "&#A3E635&lUtility:", StatCategory.UTILITY, snap);
        }
        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.INFO_ORB,
                "&#84E2CD&lAll 16 Stats — Quick Glance",
                lore,
                false
        ));
    }

    private void appendGlanceGroup(List<String> lore, String heading, StatCategory cat, PlayerStatSnapshot snap) {
        lore.add(heading);
        for (ItemStat st : ItemStat.values()) {
            if (st.getCategory() != cat) continue;
            double v = snap.get(st);
            String formatted = TooltipRenderer.formatStatValue(st, v);
            lore.add("&7┃ " + st.getColor() + st.getIcon() + " &7" + st.getDisplayName() + ": "
                    + (v > 0.0 ? "&f" + formatted : "&8" + formatted));
        }
    }

    private void renderDomainStatsAndDrilldown(Player player, StatAggregator agg, PlayerStatSnapshot snap, StatCategory cat) {
        StatAggregator.DetailedBreakdown breakdown = agg.getDetailedBreakdown(player);
        List<ItemStat> stats = statsByCategory(cat);

        // Row 1 (Slots 10..15): Crisp stat cards; Row 2 (19..24) stays pure AIR breathing space
        for (int i = 0; i < stats.size() && i < GemShopGuiFrame.CANVAS_ROW_1.length; i++) {
            ItemStat stat = stats.get(i);
            int slot = GemShopGuiFrame.CANVAS_ROW_1[i];
            clickableStatSlots.put(slot, stat);
            inventory.setItem(slot, buildStatCard(stat, snap, breakdown));
        }

        // Rows 3-4: Clean inline drill-down ONLY when player selects a stat card
        if (inspectedStat == null || inspectedStat.getCategory() != cat) {
            return;
        }

        List<StatAggregator.StatSourceContribution> sources = breakdown.getSources(inspectedStat);
        if (sources.isEmpty()) {
            inventory.setItem(30, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.EMPTY_FILTER,
                    "&7No Active Sources: " + inspectedStat.getColor() + inspectedStat.getDisplayName(),
                    List.of(
                            " ",
                            "&7┃ Status: " + FontImageUtil.tag("state_locked"),
                            "&f┃ &7Equip gear, accessories, scrolls, or Companions",
                            "&f┃ &7that grant " + inspectedStat.getDisplayName() + "."
                    ),
                    false
            ));
            return;
        }

        double total = snap.get(inspectedStat);
        double rawSum = 0.0;
        for (var src : sources) {
            if (inspectedStat != ItemStat.RESONANCE) rawSum += src.value();
        }

        for (int i = 0; i < sources.size() && i < DRILLDOWN_SLOTS.length; i++) {
            var src = sources.get(i);
            ItemStack sourceCard = resolveSourceVisualItem(player, src.label());

            List<String> lore = new ArrayList<>();
            lore.add(" ");
            String valStr = inspectedStat == ItemStat.RESONANCE
                    ? (formatNum(src.value()) + "-Hit Cadence")
                    : ("+" + formatNum(src.value()) + "%");
            lore.add("&7┃ Contribution: " + inspectedStat.getColor() + valStr);
            if (inspectedStat != ItemStat.RESONANCE && rawSum > 0.0) {
                double share = (src.value() / rawSum) * 100.0;
                String bar = FontImageUtil.buildSegmentedBar("prog_bar", Math.min(1.0, src.value() / rawSum), 10);
                lore.add("&f┃ &7Share: " + bar + " &f" + formatNum(share) + "%");
            }
            if (total > 0.0 && inspectedStat != ItemStat.RESONANCE && rawSum > total + 0.01) {
                lore.add("&f┃ &8Raw Sum (" + formatNum(rawSum) + "%) clamped to Hard Cap.");
            }

            GemShopGuiFrame.applyMeta(sourceCard, inspectedStat.getColor() + "&l" + src.label(), lore, false);
            inventory.setItem(DRILLDOWN_SLOTS[i], sourceCard);
        }
    }

    private ItemStack buildStatCard(ItemStat stat, PlayerStatSnapshot snap, StatAggregator.DetailedBreakdown breakdown) {
        double total = snap.get(stat);
        List<StatAggregator.StatSourceContribution> sources = breakdown.getSources(stat);
        String formattedTotal = TooltipRenderer.formatStatValue(stat, total);

        double cap = StatAggregator.STAT_CAPS.getOrDefault(stat, stat.getHardCap());
        double ratio = computeCapRatio(stat, total);
        double rawSum = 0.0;
        if (stat != ItemStat.RESONANCE) {
            for (var c : sources) rawSum += c.value();
        }
        boolean isCapped = stat == ItemStat.RESONANCE
                ? (total > 0.0 && total <= 2.0)
                : (cap > 0.0 && (total >= cap - 0.01 || rawSum > cap + 0.01));
        boolean isInspecting = inspectedStat == stat;

        String stateTag = total <= 0.0
                ? FontImageUtil.tag("state_locked")
                : (isCapped ? FontImageUtil.tag("state_capped") : FontImageUtil.tag("state_active"));

        List<String> lore = new ArrayList<>();
        lore.add(" ");
        lore.add("&7┃ Status: " + stateTag);
        lore.add("&f┃ &7Role: " + stat.getColor() + stat.getSummary());
        lore.add(" ");
        for (String line : wrapText(stat.getDescription(), 36)) {
            lore.add("&7" + line);
        }
        lore.add(" ");

        String bar = FontImageUtil.buildSegmentedBar("prog_bar", ratio, 10);
        if (stat == ItemStat.RESONANCE) {
            lore.add("&7┃ Cadence: " + bar + " &f" + formattedTotal + " &8(Cap 2-Hit)");
        } else {
            lore.add("&7┃ Output: " + bar + " &f" + formattedTotal
                    + (cap > 0.0 ? " &8/ " + formatNum(cap) + "%" : ""));
        }
        lore.add("&f┃ &7Active Contributors: &#34D399" + sources.size());
        lore.add(" ");
        lore.add(isInspecting
                ? "&#34D399Inspecting contributors below! (Click to collapse)"
                : "&#FDE047Click to inspect contributors below!");

        String headerSuffix = isCapped ? " " + FontImageUtil.tag("state_capped") : "";
        return GemShopGuiFrame.createHead(
                GuiHeadCatalog.resolveStatHead(stat),
                stat.getColor() + "&l" + stat.getIcon() + " " + stat.getDisplayName() + " &8— &f" + formattedTotal + headerSuffix,
                lore,
                isInspecting || (total > 0.0 && inspectedStat == null)
        );
    }

    private void renderSynergyAndCostsTab(Player player, StatAggregator agg) {
        inventory.setItem(10, buildCostEfficiencyCard(player, agg));
        inventory.setItem(11, buildHeatShieldCard(player, agg));
        inventory.setItem(12, buildSkillWisdomAndBoonsCard(player, agg));
        inventory.setItem(13, buildArmorSetSummaryCard(player, agg));
        inventory.setItem(14, buildTamingBondCard(player));
        inventory.setItem(15, buildClearanceAndLuckCard(player));
    }

    private ItemStack buildCostEfficiencyCard(Player player, StatAggregator agg) {
        var cost = agg.getCostEfficiencyBreakdown(player);
        double ratio = cost.capPct() > 0 ? Math.min(1.0, cost.effectivePct() / cost.capPct()) : 0.0;
        boolean capped = cost.effectivePct() >= cost.capPct() - 0.01;
        List<String> lore = new ArrayList<>();
        lore.add(" ");
        lore.add("&7┃ Reduction: " + FontImageUtil.buildSegmentedBar("prog_bar", ratio, 10)
                + " &#22D3EE-" + formatNum(cost.effectivePct()) + "% &8/ " + cost.capPct() + "%");
        if (cost.rawTotalPct() > cost.capPct() + 0.01) {
            lore.add("&f┃ &8Raw Total: -" + formatNum(cost.rawTotalPct()) + "% (clamped)");
        }
        lore.add(" ");
        lore.add("&#BAE6FD&lSources:");
        lore.add("&7┃ Keystone Tier &8(" + cost.keystoneTierName() + "&8) → &#38BDF8-" + cost.keystoneTierPct() + "%");
        lore.add("&f┃ &7Conduit Stat → &#22D3EE-" + formatNum(cost.conduitPct()) + "%");
        lore.add("&f┃ &7Flux Scrolls → &#A855F7-" + cost.scrollPct() + "%");
        lore.add("&f┃ &7Clearance Passives → &#84E2CD-" + formatNum(cost.clearancePct()) + "%");
        return GemShopGuiFrame.createHead(
                GuiHeadCatalog.STAT_CONDUIT,
                "&#22D3EE&lKeystone Cost Efficiency" + (capped ? " " + FontImageUtil.tag("state_capped") : ""),
                lore,
                cost.effectivePct() > 0.0
        );
    }

    private ItemStack buildHeatShieldCard(Player player, StatAggregator agg) {
        var heat = agg.getHeatResistanceBreakdown(player);
        double ratio = heat.capPct() > 0.0 ? Math.min(1.0, heat.effectiveHeatReductionPct() / heat.capPct()) : 0.0;
        boolean active = heat.effectiveHeatReductionPct() > 0.0 || heat.dimAnchor() || heat.phaseVent();
        List<String> lore = new ArrayList<>();
        lore.add(" ");
        lore.add("&7┃ Heat Shield: " + FontImageUtil.buildSegmentedBar("prog_bar", ratio, 10)
                + " &#7DD3FC-" + formatNum(heat.effectiveHeatReductionPct()) + "% &8/ " + formatNum(heat.capPct()) + "%");
        lore.add(" ");
        lore.add("&#BAE6FD&lSources:");
        lore.add("&7┃ Thermal Stat → &#7DD3FC-" + formatNum(heat.thermalPct()) + "% Heat &8| &f+" + ((int) Math.floor(heat.thermalPct() / 20.0)) + " cool/30s");
        lore.add("&f┃ &7Cryo-Coolant Scroll → &#38BDF8-" + heat.scrollHeatPct() + "% Heat &8| &f+" + heat.scrollCoolPct() + "% rate");
        lore.add("&f┃ &7Memory Archive &8(" + heat.memoryShards() + "/8) &7→ &#C084FC-" + formatNum(heat.memoryHeatPct()) + "% Heat");
        lore.add("&f┃ &7Dimension Anchor → " + (heat.dimAnchor() ? "&#34D399Active (No Nether 2x)" : "&8Inactive"));
        lore.add("&f┃ &7Phase-Vent Anchor → " + (heat.phaseVent() ? "&#34D399Active (-35 Overload)" : "&8Inactive"));
        return GemShopGuiFrame.createHead(
                GuiHeadCatalog.STAT_THERMAL,
                "&#7DD3FC&lThermal & Heat Shield",
                lore,
                active
        );
    }

    private ItemStack buildSkillWisdomAndBoonsCard(Player player, StatAggregator agg) {
        long wisdom = AdaptHook.getWisdom(player);
        double globalMult = AdaptHook.getGlobalMultiplier(player);
        double wisdomPct = Math.max(0.0, (globalMult - 1.0) * 100.0);
        double refinementPct = agg.getTotalStat(player, ItemStat.REFINEMENT);
        var dcXp = DCCosmetics.getInstance().getDcXpService();
        double clearanceWisdom = dcXp != null ? dcXp.getClearanceWisdomPct(player) : 0.0;
        List<StatAggregator.SkillBoonEntry> boons = agg.getSkillBoonScrolls(player);

        List<String> lore = new ArrayList<>();
        lore.add(" ");
        lore.add("&7┃ Global Multiplier: &#84E2CD" + String.format(Locale.US, "%.2fx", globalMult)
                + " &8(" + (wisdomPct > 0 ? "+" + formatNum(wisdomPct) + "%" : "Base") + ")");
        lore.add("&f┃ &7Skill Wisdom Pool: &#38BDF8" + wisdom);
        lore.add("&f┃ &7Clearance Wisdom: &#84E2CD+" + formatNum(clearanceWisdom) + "%");
        lore.add("&f┃ &7Refinement Stat: &#C084FC+" + formatNum(refinementPct) + "% Artisan XP");
        lore.add(" ");
        lore.add("&#BAE6FD&lEquipped Skill Boons (" + boons.size() + "):");
        if (boons.isEmpty()) {
            lore.add("&7┃ &8None socketed on active gear");
        } else {
            int shown = 0;
            for (var b : boons) {
                if (shown++ >= 4) {
                    lore.add("&f┃ &8+" + (boons.size() - 4) + " more...");
                    break;
                }
                String prettySkill = Character.toUpperCase(b.skillId().charAt(0)) + b.skillId().substring(1);
                lore.add("&7┃ &7" + b.sourceSlot() + ": &#34D399+" + formatNum(b.xpBonusPct()) + "% " + prettySkill + " XP");
            }
        }
        return GemShopGuiFrame.createHead(
                GuiHeadCatalog.SYNERGY_WISDOM,
                "&#84E2CD&lSkill Wisdom & Boons",
                lore,
                globalMult > 1.0 || !boons.isEmpty()
        );
    }

    private ItemStack buildArmorSetSummaryCard(Player player, StatAggregator agg) {
        List<ItemSetBonus> setBonuses = agg.getActiveArmorSetBonuses(player);
        List<String> lore = new ArrayList<>();
        lore.add(" ");
        lore.add("&7┃ Status: " + FontImageUtil.tag(setBonuses.isEmpty() ? "state_locked" : "state_active"));
        if (setBonuses.isEmpty()) {
            lore.add("&f┃ &7No full 4/4 Armor Set Bonus active.");
            lore.add(" ");
            lore.add("&8Equip 4 matching pieces of any Armor Set");
            lore.add("&8to awaken passive set stats and combat perks.");
        } else {
            lore.add(" ");
            lore.add("&#BAE6FD&lActive Full Set Bonuses:");
            for (ItemSetBonus bonus : setBonuses) {
                lore.add("&7┃ &#FBBF24" + bonus.setName() + " &8(" + bonus.requiredPieces() + "/" + bonus.requiredPieces() + ")");
                for (var perk : bonus.perks()) {
                    lore.add("&f┃   &7" + perk.effectType().name() + " → &#34D399+" + formatNum(perk.value()));
                }
            }
        }
        return GemShopGuiFrame.createHead(
                GuiHeadCatalog.SYNERGY_SET_BONUS,
                "&#FBBF24&lArmor Set Bonuses &8(" + setBonuses.size() + ")",
                lore,
                !setBonuses.isEmpty()
        );
    }

    private ItemStack buildTamingBondCard(Player player) {
        PetManager petMgr = DCCosmetics.getInstance().getPetManager();
        PetManager.ActivePetDiagnosticInfo petInfo = petMgr != null ? petMgr.getActivePetDiagnosticInfo(player) : null;
        int tamingLvl = AdaptHook.getSkillLevel(player, "taming");
        int bondLvl = petMgr != null ? petMgr.getTamingBattleBondLevel(player) : 0;
        double petPowMult = petMgr != null ? petMgr.getEffectiveSkillPowerMultiplier(player) : 1.0;
        double petCdMult = petMgr != null ? petMgr.getEffectiveSkillCooldownMultiplier(player) : 1.0;

        List<String> lore = new ArrayList<>();
        lore.add(" ");
        lore.add("&7┃ State: " + FontImageUtil.tag(petInfo != null ? "state_active" : "state_parked"));
        lore.add("&f┃ &7Companion: " + (petInfo != null ? "&#FBBF24" + petInfo.petName() + " &8[Lv." + petInfo.level() + "]" : "&8None Summoned"));
        lore.add("&f┃ &7Taming Skill: &#84E2CDLv." + tamingLvl);
        lore.add(" ");
        lore.add("&#BAE6FD&lSynergy Multipliers:");
        lore.add("&7┃ Power Scale → &#FBBF24" + formatNum(petPowMult * 100.0) + "%");
        lore.add("&f┃ &7Cooldown Scale → &#38BDF8" + formatNum(petCdMult * 100.0) + "%");
        lore.add("&f┃ &7Battle Bond → "
                + (bondLvl > 0 ? ("&#FCD34D+" + bondLvl + "% Surge & &#3B82F6+" + bondLvl + "% Ward") : "&8Lv.0 (Inactive)"));
        return GemShopGuiFrame.createHead(
                GuiHeadCatalog.PROFILE_COMPANION,
                "&#FBBF24&lCompanion & Taming Bond",
                lore,
                petInfo != null
        );
    }

    private ItemStack buildClearanceAndLuckCard(Player player) {
        var dcXp = DCCosmetics.getInstance().getDcXpService();
        var rng = DCCosmetics.getInstance().getRngManager();
        var luck = rng != null ? rng.getLuckBreakdown(player) : null;
        int lvl = dcXp != null ? dcXp.getLevel(player) : 1;
        ClearanceBracket bracket = ClearanceBracket.fromLevel(lvl);

        List<String> lore = new ArrayList<>();
        lore.add(" ");
        lore.add("&7┃ Clearance: " + FontImageUtil.clearanceTag(lvl) + " " + bracket.getColor() + "Lv." + lvl);
        if (dcXp != null) {
            lore.add("&f┃ &7Max Health → &#34D399+" + formatNum(dcXp.getClearanceMaxHpBonus(player)) + " HP");
            lore.add("&f┃ &7Surge / Ward → &#FCD34D+" + formatNum(dcXp.getClearanceSurgeBonus(player))
                    + "% &8/ &#3B82F6+" + formatNum(dcXp.getClearanceWardBonus(player)) + "%");
            lore.add("&f┃ &7Keystone Capacity → &#38BDF8+" + dcXp.getClearanceMaxEnergyBonus(player) + " 🗲");
        }
        lore.add(" ");
        lore.add("&#BAE6FD&lConvergence Luck:");
        if (luck != null) {
            lore.add("&7┃ Total Luck → &#D946EF+" + formatNum(luck.totalPct()) + "%");
            lore.add("&f┃ &7Clearance / Prosperity / Companion → "
                    + "&#0CBF93+" + formatNum(luck.clearanceLuckPct()) + "% &8/ "
                    + "&#FBBF24+" + formatNum(luck.prosperityLuckPct()) + "% &8/ "
                    + "&#F472B6+" + formatNum(luck.companionLuckPct()) + "%");
        } else {
            lore.add("&7┃ &8Unavailable");
        }
        return GuiHeadCatalog.createClearanceEmblem(
                "&#0CBF93&lClearance Passives & Luck",
                lore,
                lvl > 1 || (luck != null && luck.totalPct() > 0.0)
        );
    }

    private ItemStack resolveSourceVisualItem(Player player, String label) {
        if (label == null) return HeadUtil.getCustomHead(GuiHeadCatalog.INFO_ORB);
        ItemStack eq = null;
        if (label.startsWith("Main Hand:")) eq = player.getInventory().getItemInMainHand();
        else if (label.startsWith("Off-Hand:")) eq = player.getInventory().getItemInOffHand();
        else if (label.startsWith("Helmet:")) eq = player.getInventory().getHelmet();
        else if (label.startsWith("Chestplate:")) eq = player.getInventory().getChestplate();
        else if (label.startsWith("Leggings:")) eq = player.getInventory().getLeggings();
        else if (label.startsWith("Boots:")) eq = player.getInventory().getBoots();
        else {
            PlayerProfile prof = DCCosmetics.getInstance().getProfileManager() != null
                    ? DCCosmetics.getInstance().getProfileManager().getProfile(player) : null;
            if (prof != null) {
                if (label.startsWith("Amulet:")) eq = prof.getEquipment("amulet");
                else if (label.startsWith("Cloak:")) eq = prof.getEquipment("cloak");
                else if (label.startsWith("Gloves:")) eq = prof.getEquipment("gloves");
                else if (label.startsWith("Keystone:")) eq = prof.getEquipment("keystone");
            }
        }
        if (eq != null && eq.getType() != Material.AIR) {
            ItemStack clone = eq.clone();
            clone.setAmount(1);
            ItemMeta meta = clone.getItemMeta();
            if (meta != null) {
                PersistentDataContainer pdc = meta.getPersistentDataContainer();
                for (NamespacedKey key : new ArrayList<>(pdc.getKeys())) {
                    pdc.remove(key);
                }
                clone.setItemMeta(meta);
            }
            return clone;
        }
        if (label.startsWith("Pet:") || label.startsWith("Perk [") || label.startsWith("Taming Bond")) {
            return HeadUtil.getCustomHead(GuiHeadCatalog.PROFILE_COMPANION);
        }
        if (label.startsWith("Clearance Level")) {
            return GuiHeadCatalog.getClearanceEmblemRaw();
        }
        if (label.startsWith("Set Bonus")) {
            return HeadUtil.getCustomHead(GuiHeadCatalog.SYNERGY_SET_BONUS);
        }
        return HeadUtil.getCustomHead(GuiHeadCatalog.INFO_ORB);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof ProfileStatBreakdownGUI gui)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player clicker)) return;

        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= event.getView().getTopInventory().getSize()) return;

        if (rawSlot == GemShopGuiFrame.BACK_SLOT) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.goBack(clicker);
            return;
        }
        if (rawSlot == GemShopGuiFrame.HUB_SLOT) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.transition(clicker, new ProfileGUI(clicker, gui.target).getInventory());
            return;
        }

        for (int i = 0; i < SIDEBAR_TABS.length; i++) {
            if (rawSlot == GemShopGuiFrame.SIDEBAR_SLOTS[i]) {
                Tab next = SIDEBAR_TABS[i];
                if (next != gui.activeTab || gui.inspectedStat != null) {
                    gui.activeTab = next;
                    gui.inspectedStat = null;
                    clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                    GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
                }
                return;
            }
        }

        ItemStat stat = gui.clickableStatSlots.get(rawSlot);
        if (stat != null) {
            gui.inspectedStat = (gui.inspectedStat == stat) ? null : stat;
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.35f);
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

    private static List<ItemStat> statsByCategory(StatCategory cat) {
        List<ItemStat> list = new ArrayList<>();
        if (cat == null) return list;
        for (ItemStat st : ItemStat.values()) {
            if (st.getCategory() == cat) list.add(st);
        }
        return list;
    }

    private static double computeCapRatio(ItemStat stat, double total) {
        if (stat == ItemStat.RESONANCE) {
            return total > 0.0 ? Math.max(0.15, Math.min(1.0, (9.0 - total) / 7.0)) : 0.0;
        }
        double cap = StatAggregator.STAT_CAPS.getOrDefault(stat, stat.getHardCap());
        return cap > 0.0 ? Math.min(1.0, total / cap) : 0.0;
    }

    private static String formatNum(double val) {
        if (Math.abs(val - Math.rint(val)) < 1e-4) {
            return String.valueOf((long) Math.rint(val));
        }
        return String.format(Locale.US, "%.1f", val);
    }

    private static List<String> wrapText(String text, int maxLen) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isBlank()) return lines;
        String[] words = text.split("\\s+");
        StringBuilder cur = new StringBuilder();
        for (String w : words) {
            if (cur.length() + w.length() + 1 > maxLen && cur.length() > 0) {
                lines.add(cur.toString());
                cur = new StringBuilder(w);
            } else {
                if (cur.length() > 0) cur.append(" ");
                cur.append(w);
            }
        }
        if (cur.length() > 0) lines.add(cur.toString());
        return lines;
    }
}
