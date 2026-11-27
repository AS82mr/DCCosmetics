package dc.dcessentials.modules.guilds;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.gui.ProfileGUI;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.guilds.model.BastionHardwareType;
import dc.dcessentials.modules.guilds.model.CoreLevelSpec;
import dc.dcessentials.modules.guilds.model.GuildBastion;
import dc.dcessentials.modules.guilds.model.GuildLevelSpec;
import dc.dcessentials.modules.guilds.service.BastionManager;
import dc.dcessentials.modules.items.util.FontImageUtil;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Canonical 54-slot GemShop-framed Guild Syndicate, Bastion Manager & Siege Armory GUI (/guild).
 * Enforces 100% uniform custom cube heads and short 1-2 word labels across every slot.
 */
public class GuildHubGUI implements DceGui, Listener {

    private static final int TAB_ROSTER = 0;
    private static final int TAB_BASTION = 1;
    private static final int TAB_SHOP = 2;
    private static final int TAB_MANAGE = 3;

    private static final String[] TAB_TITLES = {"Roster", "Bastion", "Armory", "Manage"};
    private static final String[] TAB_HEXES = {"&#34D399", "&#EF4444", "&#FBBF24", "&#A855F7"};

    private static final Map<UUID, ChatPrompt> CHAT_PROMPTS = new ConcurrentHashMap<>();

    private record ChatPrompt(Consumer<String> callback, Runnable cancelCallback) {}

    private final Player viewer;
    private final Inventory inventory;
    private final Map<Integer, Consumer<ClickType>> slotActions = new HashMap<>();

    private GuildsHook.GuildSummary summary;
    private int activeTab;
    private int currentPage;

    public GuildHubGUI() {
        this.viewer = null;
        this.inventory = null;
        this.activeTab = TAB_ROSTER;
    }

    public GuildHubGUI(Player viewer, int initialTab) {
        this.viewer = viewer;
        this.activeTab = Math.max(0, Math.min(3, initialTab));
        this.currentPage = 0;
        this.summary = GuildsHook.getGuildSummary(viewer);
        String title = GemShopGuiFrame.resolveTitle(
                viewer,
                "Guild",
                summary != null ? summary.name() : "Syndicate",
                "&#34D399"
        );
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    public static void open(Player player) {
        open(player, TAB_ROSTER);
    }

    public static void open(Player player, int tabIndex) {
        if (player == null) return;
        GuildsHook.syncLiveGuildTiers();
        GemShopGuiFrame.captureOpenParent(player);
        GuildHubGUI gui = new GuildHubGUI(player, tabIndex);
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.15f);
        GemShopGuiFrame.transition(player, gui.getInventory());
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    @Override
    public boolean allowBottomInventoryPickup() {
        return false;
    }

    public void render() {
        slotActions.clear();
        inventory.clear();
        this.summary = GuildsHook.getGuildSummary(viewer);

        GemShopGuiFrame.applyChrome(inventory, activeTab, -1);

        renderHubSlot0();
        renderSidebarTabs();
        renderBottomControls();

        switch (activeTab) {
            case TAB_ROSTER -> renderRosterTab();
            case TAB_BASTION -> renderBastionTab();
            case TAB_SHOP -> renderShopTab();
            case TAB_MANAGE -> renderManageTab();
            default -> renderRosterTab();
        }
    }

    // -------------------------------------------------------------------------
    // Chrome Slots (Slot 0, Right Sidebar 17/26/35/44, Bottom Rail 45..52)
    // -------------------------------------------------------------------------

    private void renderHubSlot0() {
        BastionManager bm = DCCosmetics.getInstance().getBastionManager();
        GuildBastion myBastion = (bm != null && summary != null) ? bm.getBastionForGuild(summary.id()) : null;

        if (summary == null) {
            inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.GUILD_EMBLEM,
                    "&#34D399&lGuild Hub",
                    Arrays.asList(
                            "&7Status: &#94A3B8Unaffiliated",
                            "",
                            "&7Create or join a Guild to build",
                            "&7Frontier Bastions & Turrets."
                    ),
                    false
            ));
            return;
        }

        int curTier = Math.max(1, Math.min(GuildLevelSpec.MAX_LEVEL, summary.tier()));
        GuildLevelSpec curSpec = GuildLevelSpec.of(curTier);
        long curXp = bm != null ? bm.getGuildXp(summary.id()) : 0L;
        double tierRatio = Math.min(1.0, Math.max(0.0, (double) curTier / GuildLevelSpec.MAX_LEVEL));
        String tierBar = FontImageUtil.buildSegmentedBar("prog_bar", tierRatio, 10);
        List<String> lore = new ArrayList<>();
        lore.add("&7Leader: &#FBBF24" + summary.masterName());
        lore.add("&7Level: " + tierBar + " &f" + curTier + "/" + GuildLevelSpec.MAX_LEVEL + " &8(" + curSpec.getTitle() + ")");
        if (curTier < GuildLevelSpec.MAX_LEVEL) {
            GuildLevelSpec nextSpec = curSpec.next();
            lore.add("&7Guild XP: &#38BDF8" + curXp + "&7/&f" + nextSpec.getRequiredGuildXp());
        } else {
            lore.add("&7Guild XP: &#10B981" + curXp + " &8(Max Level)");
        }
        lore.add("&7Members: &#34D399" + summary.onlineCount() + "&7/" + summary.memberCount() + "/" + summary.maxMembers());
        lore.add("&7Bank: &#FACC15$" + BastionManager.formatMoney(summary.balance())
                + " &7/ &f$" + BastionManager.formatMoney(curSpec.getMaxBankBalance()));
        if (myBastion != null) {
            lore.add("&7Bastion: &#38BDF8Core Lv." + myBastion.getCoreLevel()
                    + " &8(" + Math.round(myBastion.getCoreHp()) + " HP)");
        } else {
            lore.add("&7Bastion: &#94A3B8None");
        }
        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.GUILD_EMBLEM,
                "&#34D399&l" + summary.name(),
                lore,
                myBastion != null
        ));
    }

    private void renderSidebarTabs() {
        String[] heads = {
                GuiHeadCatalog.GUILD_EMBLEM,
                GuiHeadCatalog.BASTION_CORE,
                GuiHeadCatalog.SHOP_CRATE,
                GuiHeadCatalog.AUCTION_CHEST
        };
        String[] desc = {
                "Members, roles & invites",
                "Core, power grid & siege targets",
                "Buy turrets, cables & charges",
                "Vault, bank, home & settings"
        };

        for (int i = 0; i < 4; i++) {
            final int tabIdx = i;
            boolean active = (activeTab == i);
            int slot = GemShopGuiFrame.SIDEBAR_SLOTS[i];
            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    heads[i],
                    TAB_HEXES[i] + "&l" + TAB_TITLES[i],
                    Arrays.asList(
                            "&7" + desc[i],
                            "",
                            active ? "&#10B981▶ Viewing" : "&#FBBF24Click to open"
                    ),
                    active
            ));
            slotActions.put(slot, c -> {
                if (activeTab != tabIdx) {
                    activeTab = tabIdx;
                    currentPage = 0;
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.15f);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    private void renderBottomControls() {
        BastionManager bm = DCCosmetics.getInstance().getBastionManager();
        double bal = DCCosmetics.getInstance().getForgeManager() != null
                ? DCCosmetics.getInstance().getForgeManager().getCoinBalance(viewer) : 0.0;
        String siegeState = (bm != null && bm.isSiegeOpen())
                ? "&#EF4444OPEN (" + BastionManager.formatDuration(bm.getSecondsUntilNextTransition()) + ")"
                : ("&#34D399Next: " + (bm != null ? BastionManager.formatDuration(bm.getSecondsUntilNextTransition()) : "--"));

        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#38BDF8&l" + viewer.getName(),
                Arrays.asList(
                        "&7Coins: &#FACC15$" + BastionManager.formatMoney(bal),
                        "&7Siege: " + siegeState,
                        "&7Guild: " + (summary != null ? "&#34D399" + summary.name() : "&7None")
                )
        ));

        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
        slotActions.put(GemShopGuiFrame.BACK_SLOT, c -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 0.9f);
            GemShopGuiFrame.goBack(viewer);
        });

        inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.PITY_GAUGE,
                "&#34D399&lRefresh",
                Collections.singletonList("&7Sync live Guild & Siege status"),
                false
        ));
        slotActions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, c -> {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.35f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        if (viewer.hasPermission("dcessentials.admin") && bm != null) {
            boolean open = bm.isSiegeOpen();
            boolean selfRaid = bm.isAdminTestRaider(viewer);
            inventory.setItem(GemShopGuiFrame.ADMIN_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.ADMIN_EDITOR,
                    "&#F59E0B&lAdmin Siege",
                    Arrays.asList(
                            "&7Left: " + (open ? "&cStop Raid" : "&aStart Raid"),
                            "&7Shift+Left: &#38BDF8Self-Raid " + (selfRaid ? "&#10B981[ON]" : "&7[OFF]")
                                    + (selfRaid ? " &8(Shield Bypass)" : ""),
                            "&7Right: &#38BDF8Spawn Test Base",
                            "&7Shift+Right: &#FBBF24Clean Ghosts"
                    ),
                    open || selfRaid
            ));
            slotActions.put(GemShopGuiFrame.ADMIN_SLOT, click -> {
                if (click.isRightClick() && click.isShiftClick()) {
                    var rep = bm.cleanupBastionGhosts(viewer, 64);
                    DCMessage.sendGeneral(viewer, "Cleaned Ghosts: &#FFFFFF" + rep.ghostNodes()
                            + " nodes, " + rep.orphanHolograms() + " holos, " + rep.orphanBarriers() + " barriers.");
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else if (click.isRightClick()) {
                    viewer.closeInventory();
                    bm.spawnTestBastion(viewer, 3);
                    DCMessage.sendQuest(viewer, "Spawned Test Bastion Lv.3 in front of you!");
                } else if (click.isShiftClick()) {
                    boolean nowOn = bm.toggleAdminTestRaider(viewer);
                    DCMessage.sendInfo(viewer, "Admin Self-Raid Mode: " + (nowOn ? "&#10B981ENABLED &7(own Core & turrets attack you)" : "&#94A3B8DISABLED"));
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else {
                    if (bm.isSiegeOpen()) {
                        bm.stopRaidWindow(true);
                    } else {
                        bm.startRaidWindow(3600L, true);
                        GuildBastion standing = bm.getBastionAt(viewer.getLocation());
                        if (standing != null && !standing.isTestBastion()
                                && GuildsHook.isPlayerInBastionGuild(viewer, standing.getGuildId())
                                && !bm.isAdminTestRaider(viewer)) {
                            bm.setAdminTestRaider(viewer, true);
                            DCMessage.sendInfo(viewer, "Self-Raid Mode auto-enabled so you can attack your own Bastion (Shift+Left to toggle).");
                        }
                    }
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    // -------------------------------------------------------------------------
    // Tab 0: Roster & Membership
    // -------------------------------------------------------------------------

    private void renderRosterTab() {
        if (summary == null) {
            setCanvasItem(0, GuiHeadCatalog.ADD_GREEN, "&#34D399&lNew Guild",
                    Arrays.asList("&7Found your own Guild", "", "&#FDE047Click to create"), true, c ->
                            promptChat(viewer, "Enter Guild Name (optional [Prefix]):",
                                    in -> viewer.performCommand("guild create " + in.trim()), () -> open(viewer, TAB_ROSTER)));

            setCanvasItem(1, GuiHeadCatalog.SIEGE_RADAR, "&#38BDF8&lFind Guilds",
                    Arrays.asList("&7Browse active server Guilds", "", "&#FDE047Click to browse"), false, c -> {
                        viewer.closeInventory();
                        viewer.performCommand("guild list");
                    });

            setCanvasItem(2, GuiHeadCatalog.KEYSTONE_MISSION, "&#FBBF24&lInvites",
                    Arrays.asList("&7View pending Guild invites", "", "&#FDE047Click to check"), false, c -> {
                        viewer.closeInventory();
                        viewer.performCommand("guild check");
                    });
            return;
        }

        List<GuildsHook.MemberEntry> members = summary.members();
        int pageSize = GemShopGuiFrame.CANVAS_SLOTS.length;
        int totalPages = Math.max(1, (int) Math.ceil((double) members.size() / pageSize));
        int page = Math.min(currentPage, totalPages - 1);
        int start = page * pageSize;
        int end = Math.min(members.size(), start + pageSize);

        renderPageArrows(page, totalPages);
        inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.PITY_GAUGE,
                "&#34D399&lRoster Page " + (page + 1) + "/" + totalPages,
                Arrays.asList(
                        "&7Members: &#34D399" + members.size() + "&7/&f" + summary.maxMembers(),
                        "&7Online: &#10B981" + summary.onlineCount(),
                        "",
                        "&#FBBF24Click to refresh"
                ),
                false
        ));

        boolean canManage = GuildsHook.getPlayerRoleLevel(viewer) <= 1;
        var dcXp = DCCosmetics.getInstance().getDcXpService();
        int idxOut = 0;
        for (int i = start; i < end; i++) {
            GuildsHook.MemberEntry m = members.get(i);
            int guiSlot = GemShopGuiFrame.CANVAS_SLOTS[idxOut++];

            ItemStack skull = new ItemStack(org.bukkit.Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) skull.getItemMeta();
            if (meta != null) {
                if (m.uuid() != null) {
                    meta.setOwningPlayer(Bukkit.getOfflinePlayer(m.uuid()));
                }
                String col = m.online() ? "&#34D399" : "&7";
                meta.displayName(ColorUtil.toItemComponent(col + "&l" + m.name()));
                List<String> lore = new ArrayList<>();
                lore.add("&7Role: &#38BDF8" + m.roleName());
                lore.add("&7Status: " + (m.online() ? "&#10B981Online" : "&7Offline"));
                if (m.uuid() != null && dcXp != null && Bukkit.getPlayer(m.uuid()) != null) {
                    int lvl = dcXp.getLevel(Bukkit.getPlayer(m.uuid()));
                    lore.add("&7Clearance: &#0CBF93Lv." + lvl);
                }
                boolean targetManageable = canManage && m.roleLevel() > 0 && !m.name().equalsIgnoreCase(viewer.getName());
                if (targetManageable) {
                    lore.add("");
                    lore.add("&#34D399Left-Click: Promote");
                    lore.add("&#FBBF24Right-Click: Demote");
                    lore.add("&#FCA5A5Shift+Right: Kick");
                }
                meta.lore(ColorUtil.toItemLore(lore));
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                GemShopGuiFrame.markNoTooltipRewrite(meta);
                skull.setItemMeta(meta);
            }
            inventory.setItem(guiSlot, skull);
            if (canManage && m.roleLevel() > 0 && !m.name().equalsIgnoreCase(viewer.getName())) {
                slotActions.put(guiSlot, c -> {
                    if (c.isShiftClick() && c.isRightClick()) {
                        viewer.performCommand("guild kick " + m.name());
                    } else if (c.isRightClick()) {
                        viewer.performCommand("guild demote " + m.name());
                    } else {
                        viewer.performCommand("guild promote " + m.name());
                    }
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                });
            }
        }
    }

    // -------------------------------------------------------------------------
    // Tab 1: Bastion Core, Power Grid & Siege Radar
    // -------------------------------------------------------------------------

    private void renderBastionTab() {
        BastionManager bm = DCCosmetics.getInstance().getBastionManager();
        if (bm == null) return;

        GuildBastion mine = summary != null ? bm.getBastionForGuild(summary.id()) : null;
        int cursor = 0;

        // 0: Core Management / Promotion Card
        if (mine == null) {
            setCanvasItem(cursor++, GuiHeadCatalog.BASTION_CORE, "&#34D399&lAnchor Core",
                    Arrays.asList(
                            "&7World: &f" + bm.getFrontierWorldName() + " (<= " + bm.getFrontierRadius() + "m)",
                            "&7Min Claim: &f25x25 (" + bm.getMinBastionArea() + " blocks)",
                            "&7Core Height: &fY=" + bm.getCoreMinY() + ".." + bm.getCoreMaxY() + " (<=15 roof)",
                            "",
                            "&#FBBF24Click to claim here!"
                    ), true, c -> {
                        if (bm.promoteStandingClaimToBastion(viewer)) {
                            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                        }
                    });
        } else {
            CoreLevelSpec spec = mine.getCoreSpec();
            boolean maxLvl = mine.getCoreLevel() >= 5;
            int gTier = summary != null ? summary.tier() : 0;
            double hpRatio = mine.getMaxCoreHp() > 0 ? mine.getCoreHp() / mine.getMaxCoreHp() : 0.0;
            String bar = FontImageUtil.buildSegmentedBar("prog_bar", hpRatio, 10);
            List<String> lore = new ArrayList<>();
            lore.add("&7Tier: &#38BDF8" + spec.getShortName() + " &8(Lv." + mine.getCoreLevel() + "/5)");
            lore.add("&7HP: " + bar + " &f" + Math.round(mine.getCoreHp()) + "/" + Math.round(mine.getMaxCoreHp()));
            lore.add("&7Coords: &f" + mine.getCoreX() + ", " + mine.getCoreY() + ", " + mine.getCoreZ());
            lore.add("&7Defense: &#FBBF24" + spec.getDefenseSummary());
            if (!maxLvl) {
                CoreLevelSpec next = spec.next();
                boolean gOk = gTier >= next.getRequiredGuildLevel();
                lore.add("&7Next Cost: &#FACC15$" + BastionManager.formatMoney(next.getUpgradeCost()));
                lore.add("&7Guild Req: " + (gOk ? "&#10B981" : "&#FCA5A5") + "Guild Lv." + next.getRequiredGuildLevel()
                        + " &8(You: Lv." + gTier + ")");
                lore.add("");
                lore.add(gOk ? "&#FBBF24Left-Click: Upgrade Core" : "&#FCA5A5Level up Guild first (/guild Manage)");
                lore.add("&#38BDF8Right-Click: Repair / Resync Core");
            } else {
                lore.add("");
                lore.add("&#10B981✦ Max Core Level");
                lore.add("&#38BDF8Right-Click: Repair / Resync Core");
            }
            setCanvasItem(cursor++, GuiHeadCatalog.BASTION_CORE, "&#38BDF8&lCore Lv." + mine.getCoreLevel(), lore, true, c -> {
                if (c.isRightClick()) {
                    if (bm.repairBastionCore(viewer)) {
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    }
                } else if (!maxLvl && bm.upgradeCore(viewer)) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });

            // 1: Power Grid Diagnostics
            var net = bm.recalculateGrid(mine);
            setCanvasItem(cursor++, GuiHeadCatalog.BASTION_CABLE, "&#22D3EE&lPower Grid",
                    Arrays.asList(
                            "&7Cables: &#38BDF8" + net.poweredCables() + "/" + net.totalCables(),
                            "&7Extractors: &#34D399" + net.poweredExtractors() + "/" + net.maxExtractors(),
                            "&7Turrets: &#EF4444" + net.poweredTurrets() + "/" + net.maxTurrets(),
                            "",
                            "&#FBBF24Click to pulse wires"
                    ), net.poweredCables() > 0, c -> {
                        bm.pulseVisualsWithStub(mine, viewer);
                        viewer.playSound(viewer.getLocation(), Sound.BLOCK_BEACON_AMBIENT, 0.8f, 1.5f);
                    });

            // 2: Collect Extractors
            double coins = 0; int micro = 0; int embers = 0;
            for (var n : mine.getNodes()) {
                if (n.getType().isExtractor()) {
                    coins += n.getStoredCoins();
                    micro += n.getStoredMicro();
                    embers += n.getStoredEmbers();
                }
            }
            setCanvasItem(cursor++, GuiHeadCatalog.EXTRACTOR_POD, "&#34D399&lCollect Loot",
                    Arrays.asList(
                            "&7Coins: &#FACC15$" + BastionManager.formatMoney(coins),
                            "&7Energy: &#38BDF8" + micro + " 🗲 &8| &#F59E0B" + embers + " Embers",
                            "",
                            bm.isSiegeOpen() ? "&#EF4444Locked during Raid" : "&#FBBF24Click to harvest"
                    ), coins > 0 || micro > 0, c -> {
                        if (bm.collectExtractors(viewer) > 0) {
                            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                        }
                    });
        }

        // 3: Raid Schedule Clock
        boolean open = bm.isSiegeOpen();
        setCanvasItem(cursor++, GuiHeadCatalog.CAT_BOSSES,
                open ? "&#EF4444&lSiege Open" : "&#34D399&lRaid Timer",
                Arrays.asList(
                        "&7Status: " + (open ? "&#EF4444LIVE RAIDING" : "&#34D399Fortified"),
                        "&7" + (open ? "Ends in: " : "Next in: ") + "&#FFFFFF" + BastionManager.formatDuration(bm.getSecondsUntilNextTransition()),
                        "&7World: &f" + bm.getFrontierWorldName()
                ), open, null);

        // Remaining Canvas: Hostile & Test Bastion Targets on Radar
        for (GuildBastion target : bm.getAllBastions()) {
            if (cursor >= GemShopGuiFrame.CANVAS_SLOTS.length) break;
            if (mine != null && target.getId().equals(mine.getId())) continue;
            Location cLoc = target.getCoreLocation();
            String coords = cLoc != null ? (cLoc.getBlockX() + ", " + cLoc.getBlockY() + ", " + cLoc.getBlockZ()) : "--";
            String tag = target.isTestBastion() ? "&#F59E0B&l" + target.getGuildName() : "&#EF4444&l" + target.getGuildName();
            setCanvasItem(cursor++, GuiHeadCatalog.SIEGE_RADAR, tag,
                    Arrays.asList(
                            "&7Core: &#38BDF8Lv." + target.getCoreLevel() + " &8(" + Math.round(target.getCoreHp()) + " HP)",
                            "&7Coords: &f" + coords,
                            "&7Loot: &#FACC15$" + BastionManager.formatMoney(target.getCoreSpec().getWarSpoilsCoins()),
                            "",
                            "&#FBBF24Left-Click: Track Core"
                    ), open, c -> {
                        if (cLoc != null && DCCosmetics.getInstance().getWaypointManager() != null) {
                            DCCosmetics.getInstance().getWaypointManager().setWaypoint(viewer, cLoc, true);
                            DCMessage.sendGeneral(viewer, "3D Waypoint locked onto &#FFFFFF" + target.getGuildName() + "&#0CBF93!");
                            viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                        }
                    });
        }
    }

    // -------------------------------------------------------------------------
    // Tab 2: Armory / Siege Shop (100% Uniform Custom Heads + Short Names)
    // -------------------------------------------------------------------------

    private void renderShopTab() {
        BastionManager bm = DCCosmetics.getInstance().getBastionManager();
        if (bm == null) return;
        GuildBastion mine = summary != null ? bm.getBastionForGuild(summary.id()) : null;
        double bal = DCCosmetics.getInstance().getForgeManager() != null
                ? DCCosmetics.getInstance().getForgeManager().getCoinBalance(viewer) : 0.0;

        var itemMod = DCCosmetics.getInstance().getItemModule();
        var reg = itemMod != null ? itemMod.getItemRegistry() : null;

        BastionHardwareType[] items = BastionHardwareType.values();
        int guildLvl = summary != null ? summary.tier() : 0;
        int curCore = mine != null ? mine.getCoreLevel() : 0;
        int idx = 0;
        for (BastionHardwareType hw : items) {
            if (idx >= GemShopGuiFrame.CANVAS_SLOTS.length) break;
            boolean guildOk = guildLvl >= hw.getMinGuildLevel();
            boolean coreOk = hw.isOffensiveSiegeGear() || (mine != null && curCore >= hw.getMinCoreLevel());
            boolean coinsOk = bal >= hw.getCoinCost();

            ItemStack display = (reg != null)
                    ? reg.createItemStack(hw.getDceItemId(), 1)
                    : bm.buildHardwareItem(hw, 1);
            if (display == null) {
                display = bm.buildHardwareItem(hw, 1);
            }
            var meta = display.getItemMeta();
            if (meta != null) {
                List<net.kyori.adventure.text.Component> lore = meta.hasLore() && meta.lore() != null
                        ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(net.kyori.adventure.text.Component.empty());
                lore.add(ColorUtil.toItemComponent("&7Bundle: &#FFFFFFx" + hw.getBundleAmount()
                        + " &8| &7Cost: " + (coinsOk ? "&#10B981" : "&#EF4444") + "$" + BastionManager.formatMoney(hw.getCoinCost())));
                lore.add(ColorUtil.toItemComponent("&7Guild Req: " + (guildOk ? "&#10B981✔ Guild Lv." : "&#FCA5A5✖ Guild Lv.")
                        + hw.getMinGuildLevel() + " &8(You: Lv." + guildLvl + ")"));
                if (!hw.isOffensiveSiegeGear()) {
                    lore.add(ColorUtil.toItemComponent("&7Core Req: " + (coreOk ? "&#38BDF8✔ Core Lv." : "&#FCA5A5✖ Core Lv.")
                            + hw.getMinCoreLevel() + " &8(" + (mine != null ? "Lv." + curCore : "No Bastion") + ")"));
                }
                lore.add(ColorUtil.toItemComponent((guildOk && coreOk && coinsOk)
                        ? "&#FBBF24Click to Purchase"
                        : (!guildOk ? "&#FCA5A5Locked — Upgrade Guild Level"
                        : (!coreOk ? "&#FCA5A5Locked — Upgrade Bastion Core" : "&#FCA5A5Insufficient Coins"))));
                meta.lore(lore);
                GemShopGuiFrame.markNoTooltipRewrite(meta);
                display.setItemMeta(meta);
            }

            int guiSlot = GemShopGuiFrame.CANVAS_SLOTS[idx++];
            inventory.setItem(guiSlot, display);
            slotActions.put(guiSlot, c -> {
                if (bm.purchaseHardware(viewer, hw)) {
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    // -------------------------------------------------------------------------
    // Tab 3: Bank, Vaults, Home & Social Management
    // -------------------------------------------------------------------------

    private void renderManageTab() {
        if (summary == null) {
            setCanvasItem(0, GuiHeadCatalog.EMPTY_FILTER, "&#94A3B8&lNo Guild",
                    Collections.singletonList("&7Join or create a Guild in Roster first"), false, null);
            return;
        }

        BastionManager bm = DCCosmetics.getInstance().getBastionManager();
        GuildBastion mine = bm != null ? bm.getBastionForGuild(summary.id()) : null;
        int curLvl = Math.max(1, Math.min(GuildLevelSpec.MAX_LEVEL, summary.tier()));
        GuildLevelSpec curSpec = GuildLevelSpec.of(curLvl);
        long curXp = bm != null ? bm.getGuildXp(summary.id()) : 0L;

        setCanvasItem(0, GuiHeadCatalog.PROFILE_VAULTS, "&#FBBF24&lVaults",
                Arrays.asList(
                        "&7Unlocked: &#FFFFFF" + curSpec.getVaults() + " &7Vault(s)",
                        "",
                        "&#FBBF24Click to open"
                ), false, c -> {
                    viewer.closeInventory();
                    viewer.performCommand("guild vault");
                });

        setCanvasItem(1, GuiHeadCatalog.COINS_TREASURY, "&#FACC15&lGuild Bank",
                Arrays.asList(
                        "&7Balance: &#FACC15$" + BastionManager.formatMoney(summary.balance()),
                        "&7Bank Cap: &#FFFFFF$" + BastionManager.formatMoney(curSpec.getMaxBankBalance()),
                        "&8Safe from enemy Bastion raids",
                        "",
                        "&#34D399Left: &7Deposit &8| &#FBBF24Right: &7Withdraw"
                ), false, c -> {
                    String op = c.isRightClick() ? "withdraw" : "deposit";
                    promptChat(viewer, "Enter Guild Bank " + op + " amount:",
                            in -> viewer.performCommand("guild bank " + op + " " + in.trim()), () -> open(viewer, TAB_MANAGE));
                });

        List<String> lvlLore = new ArrayList<>();
        lvlLore.add("&7Rank: &#FACC15Lv." + curLvl + "/" + GuildLevelSpec.MAX_LEVEL + " &8(" + curSpec.getTitle() + ")");
        if (curLvl < GuildLevelSpec.MAX_LEVEL) {
            GuildLevelSpec next = curSpec.next();
            double xpRatio = next.getRequiredGuildXp() > 0 ? Math.min(1.0, (double) curXp / next.getRequiredGuildXp()) : 1.0;
            String xpBar = FontImageUtil.buildSegmentedBar("prog_bar", xpRatio, 10);
            boolean xpOk = curXp >= next.getRequiredGuildXp();
            double walletBal = DCCosmetics.getInstance().getForgeManager() != null
                    ? DCCosmetics.getInstance().getForgeManager().getCoinBalance(viewer) : 0.0;
            boolean bankOk = summary.balance() + walletBal + 0.001 >= next.getBankCost();
            int curCore = mine != null ? mine.getCoreLevel() : 0;
            boolean coreOk = next.getRequiredCoreLevel() <= 1 || curCore >= next.getRequiredCoreLevel();

            lvlLore.add("&7Guild XP: " + xpBar + " " + (xpOk ? "&#10B981" : "&#38BDF8") + curXp + "&7/&f" + next.getRequiredGuildXp());
            lvlLore.add("&7Upgrade Cost: " + (bankOk ? "&#10B981" : "&#FCA5A5") + "$" + BastionManager.formatMoney(next.getBankCost())
                    + " &8(Bank + Wallet)");
            if (next.getRequiredCoreLevel() > 1) {
                lvlLore.add("&7Core Req: " + (coreOk ? "&#10B981" : "&#FCA5A5") + "Core Lv." + next.getRequiredCoreLevel()
                        + " &8(Current: Lv." + curCore + ")");
            }
            lvlLore.add("&7Unlocks: &#38BDF8" + next.getUnlockSummary());
            lvlLore.add("");
            lvlLore.add((xpOk && bankOk && coreOk) ? "&#10B981Left-Click: Upgrade to Lv." + next.getLevel() : "&#FCA5A5Left-Click: Attempt Level Up");
            lvlLore.add("&#FBBF24Right-Click: Donate $25k (+250 XP)");
            lvlLore.add("&#38BDF8Shift+Right: Donate 1x Cube (+150 XP)");
        } else {
            lvlLore.add("&7Guild XP: &#10B981" + curXp + " &8(Prestige Maxed)");
            lvlLore.add("&7Unlocks: &#34D399All Guild Systems Maxed");
        }
        setCanvasItem(2, GuiHeadCatalog.PROFILE_CLEARANCE, "&#34D399&lGuild Level",
                lvlLore, curLvl < GuildLevelSpec.MAX_LEVEL, c -> {
                    if (bm == null) return;
                    if (c.isShiftClick() && c.isRightClick()) {
                        if (bm.contributeGuildXp(viewer, true)) GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    } else if (c.isRightClick()) {
                        if (bm.contributeGuildXp(viewer, false)) GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    } else {
                        if (bm.upgradeGuildLevel(viewer)) GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    }
                });

        setCanvasItem(3, GuiHeadCatalog.KEYSTONE_MISSION, "&#38BDF8&lGuild Home",
                Arrays.asList("&#34D399Left: &7Teleport &8| &#FBBF24Right: &7Set Here"), false, c -> {
                    viewer.closeInventory();
                    viewer.performCommand(c.isRightClick() ? "guild sethome" : "guild home");
                });

        setCanvasItem(4, GuiHeadCatalog.GUILD_CHAT_BUBBLE, "&#C084FC&lChat Mode",
                Arrays.asList("&#34D399Left: &7Guild Chat &8| &#38BDF8Right: &7Ally Chat"), false, c -> {
                    viewer.closeInventory();
                    viewer.performCommand(c.isRightClick() ? "guild ally chat" : "guild chat");
                });

        setCanvasItem(5, GuiHeadCatalog.ADD_GREEN, "&#34D399&lInvite",
                Arrays.asList("&7Invite a player to your Guild", "", "&#FBBF24Click to enter name"), false, c ->
                        promptChat(viewer, "Enter player name to invite:",
                                in -> viewer.performCommand("guild invite " + in.trim()), () -> open(viewer, TAB_MANAGE)));

        setCanvasItem(6, GuiHeadCatalog.STAT_BASTION, "&#38BDF8&lClaims",
                Arrays.asList("&7Open Claim Management menu", "", "&#FBBF24Click to open"), false, c -> {
                    viewer.closeInventory();
                    viewer.performCommand("claim");
                });

        setCanvasItem(7, GuiHeadCatalog.CANCEL_RED, "&#EF4444&lLeave Guild",
                Arrays.asList("&7Step down from " + summary.name(), "", "&#FCA5A5Click to leave"), false, c -> {
                    viewer.closeInventory();
                    viewer.performCommand("guild leave");
                });
    }

    // -------------------------------------------------------------------------
    // Canvas & Pagination Helpers
    // -------------------------------------------------------------------------

    private void setCanvasItem(int canvasIndex, String headTexture, String name, List<String> lore, boolean glint, Consumer<ClickType> action) {
        if (canvasIndex < 0 || canvasIndex >= GemShopGuiFrame.CANVAS_SLOTS.length) return;
        int slot = GemShopGuiFrame.CANVAS_SLOTS[canvasIndex];
        inventory.setItem(slot, GemShopGuiFrame.createHead(headTexture, name, lore, glint));
        if (action != null) {
            slotActions.put(slot, action);
        }
    }

    private void renderPageArrows(int page, int totalPages) {
        if (totalPages <= 1) return;
        if (page > 0) {
            inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PREV_PAGE, "&#38BDF8&l« Prev",
                    Collections.singletonList("&7Page " + page + "/" + totalPages), false));
            slotActions.put(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, c -> {
                currentPage--;
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }
        if (page < totalPages - 1) {
            inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.NEXT_PAGE, "&#38BDF8&lNext »",
                    Collections.singletonList("&7Page " + (page + 2) + "/" + totalPages), false));
            slotActions.put(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, c -> {
                currentPage++;
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }
    }

    // -------------------------------------------------------------------------
    // Command Interceptor, Click Handling & Chat Input Prompts
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onGuildCommandPreprocess(PlayerCommandPreprocessEvent event) {
        if (!GuildsHook.isAvailable()) return;
        String raw = event.getMessage();
        if (raw == null || raw.length() < 2 || raw.charAt(0) != '/') return;
        String[] parts = raw.substring(1).trim().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) return;

        String cmd = parts[0].toLowerCase(Locale.ROOT);
        int colon = cmd.indexOf(':');
        if (colon != -1) cmd = cmd.substring(colon + 1);
        if (!cmd.equals("guild") && !cmd.equals("guilds") && !cmd.equals("g")) return;

        if (parts.length == 1 || (parts.length == 2 && (parts[1].equalsIgnoreCase("hub")
                || parts[1].equalsIgnoreCase("gui") || parts[1].equalsIgnoreCase("menu")))) {
            event.setCancelled(true);
            open(event.getPlayer(), TAB_ROSTER);
        } else if (parts.length == 2 && (parts[1].equalsIgnoreCase("bastion")
                || parts[1].equalsIgnoreCase("core") || parts[1].equalsIgnoreCase("radar"))) {
            event.setCancelled(true);
            open(event.getPlayer(), TAB_BASTION);
        } else if (parts.length == 2 && (parts[1].equalsIgnoreCase("armory")
                || parts[1].equalsIgnoreCase("shop") || parts[1].equalsIgnoreCase("turrets"))) {
            event.setCancelled(true);
            open(event.getPlayer(), TAB_SHOP);
        } else if (parts.length == 2 && (parts[1].equalsIgnoreCase("manage")
                || parts[1].equalsIgnoreCase("settings"))) {
            event.setCancelled(true);
            open(event.getPlayer(), TAB_MANAGE);
        } else if (parts.length == 2 && (parts[1].equalsIgnoreCase("buff")
                || parts[1].equalsIgnoreCase("buffs"))) {
            event.setCancelled(true);
            DCMessage.sendInfo(event.getPlayer(), "Guild Buffs have been retired. Progress your Guild Level & Bastion Core in /guild!");
        } else if (parts.length == 2 && parts[1].equalsIgnoreCase("upgrade")) {
            event.setCancelled(true);
            BastionManager bm = DCCosmetics.getInstance().getBastionManager();
            if (bm != null) {
                bm.upgradeGuildLevel(event.getPlayer());
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof GuildHubGUI gui)) return;
        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;
        Consumer<ClickType> action = gui.slotActions.get(slot);
        if (action != null) {
            action.accept(event.getClick());
        }
    }

    private static void promptChat(Player player, String prompt, Consumer<String> onInput, Runnable onCancel) {
        player.closeInventory();
        DCMessage.sendHelp(player, prompt + " &8(Type 'cancel' to abort)");
        CHAT_PROMPTS.put(player.getUniqueId(), new ChatPrompt(onInput, onCancel));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        ChatPrompt prompt = CHAT_PROMPTS.remove(event.getPlayer().getUniqueId());
        if (prompt == null) return;
        event.setCancelled(true);
        String msg = ChatColor.stripColor(event.getMessage());
        Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
            if ("cancel".equalsIgnoreCase(msg.trim())) {
                if (prompt.cancelCallback() != null) prompt.cancelCallback().run();
            } else {
                prompt.callback().accept(msg);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        CHAT_PROMPTS.remove(event.getPlayer().getUniqueId());
    }
}
