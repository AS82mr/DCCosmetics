package dc.dcessentials.modules.pity.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.gui.ProfileGUI;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.modules.clearance.DcXpService;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.pity.PityCategory;
import dc.dcessentials.modules.pity.PityManager;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * GemShop-aligned 54-Slot Deterministic Pity Core GUI (/pity, /pitycore):
 * - Canonical {@code mygui:gui_menu} frame shared cleanly with {@link dc.dcessentials.modules.rng.gui.RngGUI}
 * - Stationary 4-slot right sidebar ("All Tracks" + every Pity track) with single LIME selection indicator
 * - Overview grid starting at Slot 10 + calm 3-card Track Telemetry focus view inside AIR canvas
 */
public class PityGUI implements DceGui, Listener {

    private static final String ALL_TRACKS_ID = "__ALL__";
    private static final int FOCUS_REWARD_SLOT = 20;
    private static final int FOCUS_GAUGE_SLOT = 22;
    private static final int FOCUS_MILESTONES_SLOT = 24;

    private final Player viewer;
    private String selectedTrackId;
    private int sidebarOffset;
    private final Inventory inventory;

    private final Map<Integer, String> slotToSidebarId = new HashMap<>();
    private final Map<Integer, String> slotToCanvasTrackId = new HashMap<>();

    public PityGUI() {
        this.viewer = null;
        this.selectedTrackId = null;
        this.sidebarOffset = 0;
        this.inventory = null;
    }

    public PityGUI(Player viewer) {
        this(viewer, null);
    }

    public PityGUI(Player viewer, String initialTrackId) {
        this.viewer = viewer;
        this.selectedTrackId = (initialTrackId != null && !initialTrackId.isBlank()
                && !ALL_TRACKS_ID.equalsIgnoreCase(initialTrackId))
                ? initialTrackId.toLowerCase(Locale.ROOT)
                : null;
        this.sidebarOffset = 0;

        String title = GemShopGuiFrame.resolveTitle(viewer, "Pity", "Deterministic", "&#38BDF8");
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        syncSidebarToSelection();
        render();
    }

    public static void open(Player player) {
        open(player, null);
    }

    public static void open(Player player, String categoryId) {
        if (player == null) return;
        GemShopGuiFrame.captureOpenParent(player);
        PityGUI gui = new PityGUI(player, categoryId);
        GemShopGuiFrame.transition(player, gui.getInventory());
    }

    public String getSelectedTrackId() {
        return selectedTrackId;
    }

    private List<String> buildSidebarEntryIds(PityManager mgr) {
        List<String> ids = new ArrayList<>();
        ids.add(ALL_TRACKS_ID);
        if (mgr != null) {
            ids.addAll(mgr.getCategories().keySet());
        }
        return ids;
    }

    private void syncSidebarToSelection() {
        PityManager mgr = DCCosmetics.getInstance().getPityManager();
        List<String> entries = buildSidebarEntryIds(mgr);
        String target = selectedTrackId != null ? selectedTrackId : ALL_TRACKS_ID;
        int idx = entries.indexOf(target);
        if (idx >= 0) {
            int maxStart = Math.max(0, entries.size() - GemShopGuiFrame.SIDEBAR_SLOTS.length);
            if (idx < sidebarOffset || idx >= sidebarOffset + GemShopGuiFrame.SIDEBAR_SLOTS.length) {
                sidebarOffset = Math.min(maxStart, Math.max(0, idx - 1));
            }
        }
    }

    private void render() {
        slotToSidebarId.clear();
        slotToCanvasTrackId.clear();

        PityManager pity = DCCosmetics.getInstance().getPityManager();
        if (pity == null) return;

        if (selectedTrackId != null && pity.getCategory(selectedTrackId) == null) {
            selectedTrackId = null;
        }

        List<String> sidebarIds = buildSidebarEntryIds(pity);
        int maxSidebarStart = Math.max(0, sidebarIds.size() - GemShopGuiFrame.SIDEBAR_SLOTS.length);
        sidebarOffset = Math.max(0, Math.min(maxSidebarStart, sidebarOffset));

        String activeKey = selectedTrackId != null ? selectedTrackId : ALL_TRACKS_ID;
        int activeSidebarIdx = -1;
        for (int i = 0; i < GemShopGuiFrame.SIDEBAR_SLOTS.length; i++) {
            int idx = sidebarOffset + i;
            if (idx < sidebarIds.size() && sidebarIds.get(idx).equalsIgnoreCase(activeKey)) {
                activeSidebarIdx = i;
                break;
            }
        }

        GemShopGuiFrame.applyChrome(inventory, activeSidebarIdx, -1);

        var rng = DCCosmetics.getInstance().getRngManager();
        double luckPct = rng != null ? rng.getPlayerConvergenceLuckPct(viewer) : 0.0;
        UUID u = viewer.getUniqueId();

        // Slot 0: Pity Core Identity Head
        List<String> hubLore = new ArrayList<>();
        hubLore.add(" ");
        hubLore.add("&7┃ Mechanics: &f1 / (N - k) &7narrowing odds");
        hubLore.add("&f┃ &7Soft-Pity Surge: &#FBBF24Engages above 60% threshold");
        hubLore.add("&f┃ &7Convergence Luck: &#D946EF+" + fmt(luckPct) + "%");
        hubLore.add(" ");
        if (selectedTrackId != null) {
            hubLore.add("&#FDE047Shift-Click: Return to All Pity Tracks");
        }
        hubLore.add("&#FCA5A5Left-Click: Return to Profile");
        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.HUB_CUBE,
                "&#38BDF8&lDeterministic Pity Core",
                hubLore,
                false
        ));

        // Sidebar UP (8) & DOWN (53) arrows ONLY if > 4 entries
        if (sidebarIds.size() > GemShopGuiFrame.SIDEBAR_SLOTS.length) {
            int endRange = Math.min(sidebarIds.size(), sidebarOffset + GemShopGuiFrame.SIDEBAR_SLOTS.length);
            inventory.setItem(GemShopGuiFrame.SIDEBAR_UP_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.UP_ARROW,
                    "&#F59E0B&l▲ UP",
                    List.of(
                            " ",
                            "&7┃ Showing Tracks &f" + (sidebarOffset + 1) + "–" + endRange + " &7of &f" + sidebarIds.size(),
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
                            "&7┃ Showing Tracks &f" + (sidebarOffset + 1) + "–" + endRange + " &7of &f" + sidebarIds.size(),
                            " ",
                            "&#FDE047Click to scroll down!"
                    ),
                    false
            ));
        }

        // Count ready / surging tracks for telemetry
        int readyOrSurging = 0;
        for (PityCategory cat : pity.getCategories().values()) {
            int k = pity.getPlayerCounter(u, cat.getId());
            int n = cat.getMaxThreshold();
            if (k >= n - 1 || (cat.isSoftPityEnabled() && k >= (n * 0.60))) {
                readyOrSurging++;
            }
        }

        // Right Sidebar Tabs (17, 26, 35, 44)
        for (int i = 0; i < GemShopGuiFrame.SIDEBAR_SLOTS.length; i++) {
            int idx = sidebarOffset + i;
            if (idx >= sidebarIds.size()) break;
            String id = sidebarIds.get(idx);
            int slot = GemShopGuiFrame.SIDEBAR_SLOTS[i];
            slotToSidebarId.put(slot, id);

            if (ALL_TRACKS_ID.equals(id)) {
                boolean active = selectedTrackId == null;
                inventory.setItem(slot, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.PITY_ALL_TRACKS,
                        "&#38BDF8&lAll Pity Tracks",
                        List.of(
                                " ",
                                "&7┃ Status: " + FontImageUtil.tag(active ? "state_active" : "state_parked"),
                                "&f┃ &7Tracked Pillars: &f" + pity.getCategories().size(),
                                "&f┃ &7Ready / Surging: &#34D399" + readyOrSurging,
                                " ",
                                active ? "&#34D399Viewing all Pity tracks!" : "&#FDE047Click to view all tracks!"
                        ),
                        active
                ));
            } else {
                PityCategory cat = pity.getCategory(id);
                if (cat == null) continue;
                boolean active = id.equalsIgnoreCase(selectedTrackId);
                int k = pity.getPlayerCounter(u, cat.getId());
                int n = cat.getMaxThreshold();
                int effDenom = pity.getEffectiveDenominator(viewer, cat);
                String headTex = (cat.getHeadTexture() != null && !cat.getHeadTexture().isBlank())
                        ? cat.getHeadTexture() : GuiHeadCatalog.defaultCategoryHead(cat.getId());

                inventory.setItem(slot, GemShopGuiFrame.createHead(
                        headTex,
                        cat.getHexColor() + "&l" + cat.getName(),
                        List.of(
                                " ",
                                "&7┃ Status: " + FontImageUtil.tag(active ? "state_active" : "state_parked"),
                                "&f┃ &7Progress: &f" + k + "&7/&f" + n + " &8(" + pity.getPercent(viewer, cat.getId()) + "%)",
                                "&f┃ &7Odds: &#34D3991/" + effDenom,
                                " ",
                                active ? "&#34D399Currently inspecting this track!" : "&#FDE047Click to inspect track telemetry!"
                        ),
                        active
                ));
            }
        }

        // Main Canvas Content
        if (selectedTrackId == null) {
            renderAllTracksOverview(pity, u);
        } else {
            PityCategory focused = pity.getCategory(selectedTrackId);
            if (focused != null) {
                renderFocusedTrack(pity, focused, u, luckPct);
            }
        }

        // Slot 45: Player Keystone & Pity Status Skull
        var tpMgr = DCCosmetics.getInstance().getTeleportationManager();
        KeystoneProfile kp = tpMgr != null ? tpMgr.getProfile(viewer) : null;
        String ksTierName = (kp != null && kp.getTier() != null) ? kp.getTier().getDisplayName() : "&7None";
        int usableEnergy = kp != null ? kp.usableEnergy() : 0;

        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#84E2CD&l" + viewer.getName() + " &8| &#38BDF8Pity Status",
                List.of(
                        " ",
                        "&7┃ Keystone Tier: " + ksTierName,
                        "&f┃ &7Tesseract Energy: &#38BDF8" + usableEnergy + " 🗲",
                        "&f┃ &7Convergence Luck: &#D946EF+" + fmt(luckPct) + "%",
                        "&f┃ &7Ready / Surging Tracks: &#34D399" + readyOrSurging + "&7/&f" + pity.getCategories().size(),
                        " ",
                        "&8Guaranteed drops recharge your Keystone Energy!"
                )
        ));

        // Bottom Static Utility Rail (Only Back + Staff Admin Editor)
        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));

        if (viewer.hasPermission("dragoncote.admin") || viewer.hasPermission("dcessentials.admin")) {
            inventory.setItem(GemShopGuiFrame.ADMIN_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.ADMIN_EDITOR,
                    "&#F59E0B&lEdit Pity Tables",
                    List.of(" ", "&7┃ Open in-game Pity Admin Editor."),
                    false
            ));
        }
    }

    private void renderAllTracksOverview(PityManager pity, UUID u) {
        int idx = 0;
        for (PityCategory cat : pity.getCategories().values()) {
            if (idx >= GemShopGuiFrame.CANVAS_SLOTS.length) break;
            int slot = GemShopGuiFrame.CANVAS_SLOTS[idx++];
            slotToCanvasTrackId.put(slot, cat.getId());

            int k = pity.getPlayerCounter(u, cat.getId());
            int n = cat.getMaxThreshold();
            int effDenom = pity.getEffectiveDenominator(viewer, cat);
            int pct = pity.getPercent(viewer, cat.getId());
            String bar = FontImageUtil.buildSegmentedBar("prog_bar", n > 0 ? Math.min(1.0, (double) k / n) : 0.0, 10);

            boolean guaranteedNext = k >= n - 1;
            boolean softPity = !guaranteedNext && cat.isSoftPityEnabled() && k >= (n * 0.60);
            String stateTag = guaranteedNext
                    ? FontImageUtil.tag("state_ready")
                    : (softPity ? FontImageUtil.tag("state_surging")
                    : (k > 0 ? FontImageUtil.tag("state_active") : FontImageUtil.tag("state_locked")));

            String headTex = (cat.getHeadTexture() != null && !cat.getHeadTexture().isBlank())
                    ? cat.getHeadTexture() : GuiHeadCatalog.defaultCategoryHead(cat.getId());

            List<String> lore = new ArrayList<>();
            lore.add(" ");
            lore.add("&7┃ State: " + stateTag);
            if (cat.getDescription() != null && !cat.getDescription().isBlank()) {
                lore.add("&f┃ &7" + cat.getDescription());
            }
            lore.add(" ");
            lore.add("&#BAE6FD&lGuaranteed Drop Telemetry:");
            lore.add("&7┃ Reward: " + cat.getDropName());
            if (cat.getEnergyBonus() > 0) {
                lore.add("&f┃ &7Keystone Surge: &#38BDF8+" + cat.getEnergyBonus() + " 🗲");
            }
            lore.add("&f┃ &7Meter: " + bar + " &f" + k + "&7/&f" + n + " &8(" + pct + "%)");
            lore.add("&f┃ &7Current Odds: &#34D3991/" + effDenom
                    + (softPity ? " &#FDE047(Soft-Pity Surge!)" : ""));
            lore.add(" ");
            lore.add(guaranteedNext
                    ? "&#34D399Next qualifying action guarantees this drop!"
                    : "&#FDE047Click to open detailed Track Telemetry!");

            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    headTex,
                    cat.getHexColor() + "&l" + cat.getName(),
                    lore,
                    guaranteedNext || softPity
            ));
        }
    }

    private void renderFocusedTrack(PityManager pity, PityCategory cat, UUID u, double luckPct) {
        int k = pity.getPlayerCounter(u, cat.getId());
        int n = cat.getMaxThreshold();
        int effDenom = pity.getEffectiveDenominator(viewer, cat);
        int pct = pity.getPercent(viewer, cat.getId());
        double ratio = n > 0 ? Math.min(1.0, (double) k / n) : 0.0;
        String bar = FontImageUtil.buildSegmentedBar("prog_bar", ratio, 10);

        boolean guaranteedNext = k >= n - 1;
        boolean softPity = !guaranteedNext && cat.isSoftPityEnabled() && k >= (n * 0.60);
        String stateTag = guaranteedNext
                ? FontImageUtil.tag("state_ready")
                : (softPity ? FontImageUtil.tag("state_surging")
                : (k > 0 ? FontImageUtil.tag("state_active") : FontImageUtil.tag("state_locked")));

        // Card 1 (Slot 20): Guaranteed Reward Preview
        ItemStack rewardIcon = GuiHeadCatalog.resolveRewardPreviewIcon(
                cat.getRewardType(),
                cat.getRewardId(),
                cat.getHeadTexture(),
                GuiHeadCatalog.defaultCategoryHead(cat.getId()),
                cat.getIcon()
        );
        List<String> rewardLore = new ArrayList<>();
        rewardLore.add(" ");
        rewardLore.add("&7┃ Reward: " + cat.getDropName());
        rewardLore.add("&f┃ &7Type: &#38BDF8" + cat.getRewardType()
                + (cat.getRewardAmount() > 1 ? " &8(x" + cat.getRewardAmount() + ")" : ""));
        if (cat.getEnergyBonus() > 0) {
            rewardLore.add("&f┃ &7Keystone Energy Surge: &#38BDF8+" + cat.getEnergyBonus() + " 🗲");
        }
        rewardLore.add(" ");
        rewardLore.add("&7Delivered straight to your inventory");
        rewardLore.add("&7when your Pity Roll hits.");
        GemShopGuiFrame.applyMeta(rewardIcon, "&#FBBF24&lGuaranteed Pity Drop", rewardLore, guaranteedNext);
        inventory.setItem(FOCUS_REWARD_SLOT, rewardIcon);

        // Card 2 (Slot 22): Live Pity Gauge & Formula
        inventory.setItem(FOCUS_GAUGE_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.PITY_GAUGE,
                cat.getHexColor() + "&lLive Odds Gauge",
                List.of(
                        " ",
                        "&7┃ State: " + stateTag,
                        "&f┃ &7Progress: " + bar + " &f" + k + "&7/&f" + n + " &8(" + pct + "%)",
                        "&f┃ &7Effective Odds: &#34D3991/" + effDenom,
                        "&f┃ &7Soft-Pity (60%+): " + (cat.isSoftPityEnabled()
                                ? (softPity ? "&#FDE047Active Amplification!" : "&aArmed at " + (int) Math.ceil(n * 0.60))
                                : "&8Disabled"),
                        "&f┃ &7Convergence Luck Bonus: &#D946EF+" + fmt(luckPct) + "%",
                        " ",
                        guaranteedNext
                                ? "&#34D399Next qualifying action is 100% guaranteed!"
                                : "&7Each miss reduces remaining denominator by 1."
                ),
                guaranteedNext || softPity
        ));

        // Card 3 (Slot 24): Qualifying Activity & Lifetime Triggers
        int lifetimeTriggers = 0;
        DcXpService dcXp = DCCosmetics.getInstance().getDcXpService();
        if (dcXp != null) {
            var feat = dcXp.getState(u).getFeats().get("rng_pity_triggers");
            if (feat != null) {
                lifetimeTriggers = feat.getBestValue();
            }
        }
        inventory.setItem(FOCUS_MILESTONES_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.PITY_MILESTONES,
                "&#84E2CD&lActivity & Milestones",
                List.of(
                        " ",
                        "&7┃ Pillar: " + cat.getHexColor() + cat.getName(),
                        "&f┃ &7Trigger: &7" + (cat.getDescription() != null && !cat.getDescription().isBlank()
                                ? cat.getDescription() : "Complete qualifying actions in this domain."),
                        "&f┃ &7Lifetime Pity Triggers: &#34D399" + lifetimeTriggers,
                        " ",
                        "&7Clearance Milestones track triggers at",
                        "&f1 &8/ &f5 &8/ &f10 &8/ &f25 &8/ &f50 &8/ &f100 &7(+35 " + FontImageUtil.dcLogoTag() + " &7XP each)."
                ),
                false
        ));
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PityGUI gui)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player clicker)) return;

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;

        PityManager mgr = DCCosmetics.getInstance().getPityManager();
        if (mgr == null) return;

        if (slot == GemShopGuiFrame.BACK_SLOT) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.goBack(clicker);
            return;
        }
        if (slot == GemShopGuiFrame.HUB_SLOT) {
            if (event.isShiftClick() && gui.selectedTrackId != null) {
                gui.selectedTrackId = null;
                gui.syncSidebarToSelection();
                clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
                GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            }
            return;
        }
        if (slot == GemShopGuiFrame.ADMIN_SLOT
                && (clicker.hasPermission("dragoncote.admin") || clicker.hasPermission("dcessentials.admin"))) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            PityCategory selectedCat = gui.selectedTrackId != null ? mgr.getCategory(gui.selectedTrackId) : null;
            final String backTrackId = gui.selectedTrackId;
            GemShopGuiFrame.navigate(clicker, "Pity",
                    () -> new PityGUI(clicker, backTrackId).getInventory(),
                    new PityAdminGUI(clicker, selectedCat).getInventory());
            return;
        }

        List<String> sidebarIds = gui.buildSidebarEntryIds(mgr);
        if (slot == GemShopGuiFrame.SIDEBAR_UP_SLOT && sidebarIds.size() > GemShopGuiFrame.SIDEBAR_SLOTS.length) {
            int maxStart = Math.max(0, sidebarIds.size() - GemShopGuiFrame.SIDEBAR_SLOTS.length);
            gui.sidebarOffset = gui.sidebarOffset > 0 ? gui.sidebarOffset - 1 : maxStart;
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.65f, 1.3f);
            GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            return;
        }
        if (slot == GemShopGuiFrame.SIDEBAR_DOWN_SLOT && sidebarIds.size() > GemShopGuiFrame.SIDEBAR_SLOTS.length) {
            int maxStart = Math.max(0, sidebarIds.size() - GemShopGuiFrame.SIDEBAR_SLOTS.length);
            gui.sidebarOffset = gui.sidebarOffset < maxStart ? gui.sidebarOffset + 1 : 0;
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.65f, 1.1f);
            GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            return;
        }

        String sidebarPick = gui.slotToSidebarId.get(slot);
        if (sidebarPick != null) {
            String nextId = ALL_TRACKS_ID.equals(sidebarPick) ? null : sidebarPick;
            if (!Objects.equals(gui.selectedTrackId, nextId)) {
                gui.selectedTrackId = nextId;
                clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                GemShopGuiFrame.refreshInPlace(clicker, gui, gui::render);
            }
            return;
        }

        String canvasTrackPick = gui.slotToCanvasTrackId.get(slot);
        if (canvasTrackPick != null) {
            gui.selectedTrackId = canvasTrackPick;
            gui.syncSidebarToSelection();
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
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
