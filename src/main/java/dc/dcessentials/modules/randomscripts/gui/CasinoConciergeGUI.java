package dc.dcessentials.modules.randomscripts.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.randomscripts.CasinoButlerService;
import dc.dcessentials.modules.randomscripts.CasinoButlerService.Section;
import dc.dcessentials.modules.randomscripts.CasinoButlerService.StaffPersona;
import dc.dcessentials.modules.randomscripts.CasinoVipService;
import dc.dcessentials.modules.randomscripts.CasinoVipService.ClubAura;
import dc.dcessentials.modules.randomscripts.CasinoVipService.ClubNickname;
import dc.dcessentials.modules.randomscripts.CasinoVipService.ConciergeVenue;
import dc.dcessentials.modules.randomscripts.CasinoVipService.EntryAura;
import dc.dcessentials.modules.randomscripts.CasinoVipService.Honorific;
import dc.dcessentials.modules.randomscripts.CasinoVipService.PlayerVipPrefs;
import dc.dcessentials.modules.rng.RngManager;
import dc.dcessentials.modules.rng.gui.RngGUI;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.function.Consumer;

/**
 * Canonical 54-slot GemShop-framed VIP Concierge GUI:
 * <ul>
 *     <li>{@link ConciergeVenue#CASINO} — Citizens NPC #858 (Casino Lounge, formal titles &amp; VIP Butlers)</li>
 *     <li>{@link ConciergeVenue#CLUB} — Citizens NPC #934 (VIP Velvet Club entrance, club nicknames, vibes &amp; Club Hostesses)</li>
 * </ul>
 */
public class CasinoConciergeGUI implements DceGui, Listener {

    private static final int TAB_HUB = 0;
    private static final int TAB_TITLES = 1;
    private static final int TAB_AURAS = 2;
    private static final int TAB_STAFF = 3;

    private static final String[] CASINO_TAB_NAMES = {"Lounge", "Titles", "Auras", "Butlers"};
    private static final String[] CASINO_TAB_HEXES = {"&#FACC15", "&#FDE68A", "&#C084FC", "&#38BDF8"};

    private static final String[] CLUB_TAB_NAMES = {"VIP Club", "Nicknames", "Vibes", "Hostesses"};
    private static final String[] CLUB_TAB_HEXES = {"&#EC4899", "&#FBCFE8", "&#D946EF", "&#F43F5E"};

    private final CasinoVipService service;
    private final Player viewer;
    private final ConciergeVenue venue;
    private final Inventory inventory;
    private final Map<Integer, Consumer<ClickType>> slotActions = new HashMap<>();
    private int activeTab;

    public CasinoConciergeGUI() {
        this.service = null;
        this.viewer = null;
        this.venue = ConciergeVenue.CASINO;
        this.inventory = null;
        this.activeTab = TAB_HUB;
    }

    public CasinoConciergeGUI(CasinoVipService service, Player viewer, int initialTab) {
        this(service, viewer, ConciergeVenue.CASINO, initialTab);
    }

    public CasinoConciergeGUI(CasinoVipService service, Player viewer, ConciergeVenue venue, int initialTab) {
        this.service = service;
        this.viewer = viewer;
        this.venue = venue != null ? venue : ConciergeVenue.CASINO;
        this.activeTab = Math.max(TAB_HUB, Math.min(TAB_STAFF, initialTab));
        String title = (this.venue == ConciergeVenue.CLUB)
                ? GemShopGuiFrame.resolveTitle(viewer, "VIP", "Club", "&#EC4899")
                : GemShopGuiFrame.resolveTitle(viewer, "VIP", "Casino", "&#FACC15");
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    public static void open(CasinoVipService service, Player player, int tabIndex) {
        open(service, player, ConciergeVenue.CASINO, tabIndex);
    }

    public static void open(CasinoVipService service, Player player, ConciergeVenue venue, int tabIndex) {
        if (service == null || player == null || !player.isOnline()) return;
        GemShopGuiFrame.captureOpenParent(player);
        CasinoConciergeGUI gui = new CasinoConciergeGUI(service, player, venue, tabIndex);
        player.playSound(player.getLocation(),
                venue == ConciergeVenue.CLUB ? Sound.BLOCK_NOTE_BLOCK_CHIME : Sound.BLOCK_AMETHYST_BLOCK_CHIME,
                0.75f,
                venue == ConciergeVenue.CLUB ? 1.45f : 1.3f);
        GemShopGuiFrame.transition(player, gui.getInventory());
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public CasinoVipService getService() {
        return service;
    }

    public ConciergeVenue getVenue() {
        return venue;
    }

    public int getActiveTab() {
        return activeTab;
    }

    private void render() {
        slotActions.clear();
        GemShopGuiFrame.applyChrome(inventory, activeTab, -1);

        PlayerVipPrefs prefs = service.getPrefs(viewer.getUniqueId());
        CasinoButlerService butlerSvc = getButlerService();
        boolean isClub = (venue == ConciergeVenue.CLUB);

        // Slot 0: Venue-specific Hub Identity
        if (isClub) {
            StaffPersona curHost = butlerSvc != null ? butlerSvc.resolveEffectiveStaff(viewer, true) : null;
            String clubIdentityHead = (curHost != null && !curHost.skinValue().isBlank())
                    ? curHost.skinValue()
                    : GuiHeadCatalog.DROP_CRIMSON_ORB;
            inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                    clubIdentityHead,
                    "&#EC4899&lClub Concierge",
                    List.of(
                            " ",
                            "&7┃ Nickname: &#FBCFE8" + prefs.clubNickname().displayTitle(),
                            "&f┃ &7Club Vibe: " + prefs.clubAura().hexColor() + prefs.clubAura().shortLabel(),
                            "&f┃ &7Hostess: &#F43F5E" + (curHost != null ? curHost.displayName() : "Velvet"),
                            " ",
                            "&7┃ Velvet Club nightlife & private",
                            "&f┃ &7booth hospitality for VIP guests."
                    ),
                    true
            ));
        } else {
            StaffPersona curButler = butlerSvc != null ? butlerSvc.resolveEffectiveStaff(viewer, false) : null;
            inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_CASINO,
                    "&#FACC15&lCasino Concierge",
                    List.of(
                            " ",
                            "&7┃ Honorific: &#FFFFFF" + prefs.honorific().displayTitle(),
                            "&f┃ &7Entry Aura: " + prefs.entryAura().hexColor() + prefs.entryAura().shortLabel(),
                            "&f┃ &7Butler: &#FACC15" + (curButler != null ? curButler.displayName() : "Toshio"),
                            " ",
                            "&7┃ Bespoke high-roller hospitality",
                            "&f┃ &7exclusively for VIP Pass holders."
                    ),
                    true
            ));
        }

        // Slot 45: VIP Operative Card
        if (isClub) {
            StaffPersona curHost = butlerSvc != null ? butlerSvc.resolveEffectiveStaff(viewer, true) : null;
            inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                    viewer,
                    "&#EC4899&l" + viewer.getName(),
                    List.of(
                            " ",
                            "&7┃ Clearance: &#34D399VIP Club Pass",
                            "&f┃ &7Pet Name: &#FBCFE8" + prefs.clubNickname().displayTitle(),
                            "&f┃ &7Hostess: &#F43F5E" + (curHost != null ? curHost.displayName() : "Velvet"),
                            " ",
                            "&7┃ Hosts greet you warmly at your booth."
                    )
            ));
        } else {
            int casinoPoolXp = 0;
            RngManager rng = DCCosmetics.getInstance().getRngManager();
            if (rng != null) {
                casinoPoolXp = rng.getCategoryXp(viewer.getUniqueId(), "casino");
            }
            inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                    viewer,
                    "&#FACC15&l" + viewer.getName(),
                    List.of(
                            " ",
                            "&7┃ Clearance: &#34D399VIP Pass Verified",
                            "&f┃ &7Salutation: &#FDE68A" + prefs.honorific().displayTitle(),
                            "&f┃ &7Casino Pool: &#D946EF" + String.format(Locale.US, "%,d XP", casinoPoolXp),
                            " ",
                            "&7┃ Butlers address you formally on entry."
                    )
            ));
        }

        // Slot 46: Canonical Unified Back / Main Menu
        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
        slotActions.put(GemShopGuiFrame.BACK_SLOT, click -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.goBack(viewer);
        });

        // Optional Bottom Admin Test Shortcut (Casino Concierge guard test)
        if (!isClub && (viewer.hasPermission("dcessentials.admin") || viewer.isOp())) {
            boolean testing = service.isInTestMode(viewer.getUniqueId());
            inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.ADMIN_EDITOR,
                    "&#FBBF24&lGuard Test",
                    List.of(
                            " ",
                            "&7┃ Status: " + (testing ? "&#EF4444Blocking Self" : "&#34D399VIP Allowed"),
                            " ",
                            "&eClick to toggle Guard Test!"
                    ),
                    testing
            ));
            slotActions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, click -> {
                boolean nowTesting = service.toggleTestMode(viewer);
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, nowTesting ? 0.85f : 1.25f);
                if (nowTesting) {
                    DCMessage.sendWarning(viewer, "Guard Test Mode &#FFFFFFENABLED&#FDE047!");
                } else {
                    DCMessage.sendGeneral(viewer, "Guard Test Mode &#FCA5A5DISABLED&#0CBF93.");
                }
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }

        renderSidebar();

        switch (activeTab) {
            case TAB_TITLES -> {
                if (isClub) renderClubNicknamesTab(prefs);
                else renderTitlesTab(prefs);
            }
            case TAB_AURAS -> {
                if (isClub) renderClubAurasTab(prefs);
                else renderAurasTab(prefs);
            }
            case TAB_STAFF -> renderStaffTab(prefs);
            default -> {
                if (isClub) renderClubHubTab(prefs);
                else renderLoungeTab(prefs);
            }
        }
    }

    private CasinoButlerService getButlerService() {
        return DCCosmetics.getInstance().getRandomScriptsManager() != null
                ? DCCosmetics.getInstance().getRandomScriptsManager().getCasinoButlerService()
                : null;
    }

    private void renderSidebar() {
        CasinoButlerService butlerSvc = getButlerService();
        boolean isClub = (venue == ConciergeVenue.CLUB);

        String[] names = isClub ? CLUB_TAB_NAMES : CASINO_TAB_NAMES;
        String[] hexes = isClub ? CLUB_TAB_HEXES : CASINO_TAB_HEXES;

        String staffHead;
        if (isClub) {
            StaffPersona clubHost = butlerSvc != null ? butlerSvc.resolveEffectiveStaff(viewer, true) : null;
            staffHead = (clubHost != null && !clubHost.skinValue().isBlank()) ? clubHost.skinValue() : GuiHeadCatalog.DROP_CRIMSON_ORB;
        } else {
            StaffPersona butler = butlerSvc != null ? butlerSvc.resolveEffectiveStaff(viewer, false) : null;
            staffHead = (butler != null && !butler.skinValue().isBlank()) ? butler.skinValue() : GuiHeadCatalog.CAT_CASINO;
        }

        String[] tabHeads = isClub
                ? new String[]{GuiHeadCatalog.DROP_CRIMSON_ORB, GuiHeadCatalog.DROP_TAG, GuiHeadCatalog.DROP_AMETHYST_ORB, staffHead}
                : new String[]{GuiHeadCatalog.CAT_CASINO, GuiHeadCatalog.DROP_TAG, GuiHeadCatalog.DROP_GOLD_ORB, staffHead};
        String[] tabDescs = isClub
                ? new String[]{
                "Nightlife perks, Shot Bar & VIP Club menu.",
                "Pick what Club Hostesses call you.",
                "Choose your pink-neon entrance vibe.",
                "Assign your personal VIP Club Hostess."
        }
                : new String[]{
                "Configure perks, Elixir Bar & tables.",
                "Choose how Casino Butlers address you.",
                "Pick your entrance sound & particles.",
                "Assign your personal VIP Casino Butler."
        };

        for (int i = 0; i < names.length; i++) {
            final int tabIdx = i;
            boolean active = (activeTab == i);
            int slot = GemShopGuiFrame.SIDEBAR_SLOTS[i];
            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    tabHeads[i],
                    hexes[i] + "&l" + names[i],
                    List.of(
                            " ",
                            "&7┃ " + tabDescs[i],
                            " ",
                            active ? "&#34D399Currently Viewing" : "&eClick to switch!"
                    ),
                    active
            ));
            slotActions.put(slot, click -> {
                if (activeTab != tabIdx) {
                    activeTab = tabIdx;
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                }
            });
        }
    }

    private void renderLoungeTab(PlayerVipPrefs prefs) {
        // Slot 10: Honorific Quick Cycle / Open Titles Tab
        inventory.setItem(10, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_TAG,
                "&#FDE68A&lHonorific",
                List.of(
                        " ",
                        "&7┃ Active Title: &#FFFFFF" + prefs.honorific().displayTitle(),
                        "&f┃ &7Greeting: &#FACC15" + prefs.honorific().welcomePhrase(),
                        " ",
                        "&eLeft-Click to cycle title!",
                        "&bRight-Click to browse all titles."
                ),
                false
        ));
        slotActions.put(10, click -> {
            if (click.isRightClick()) {
                activeTab = TAB_TITLES;
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            } else {
                prefs.setHonorific(prefs.honorific().next());
                service.savePlayerPrefs(viewer.getUniqueId());
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.35f);
            }
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Slot 11: Entry Aura Quick Cycle / Preview
        EntryAura aura = prefs.entryAura();
        inventory.setItem(11, GemShopGuiFrame.createHead(
                aura.headTexture(),
                aura.hexColor() + "&lEntry Aura",
                List.of(
                        " ",
                        "&7┃ Active Effect: " + aura.hexColor() + aura.fullName(),
                        "&f┃ &7Triggers smoothly when stepping past guards.",
                        " ",
                        "&eLeft-Click to cycle aura!",
                        "&bRight-Click to preview effect."
                ),
                aura != EntryAura.SILENT
        ));
        slotActions.put(11, click -> {
            if (click.isRightClick()) {
                service.triggerVipWelcome(viewer, prefs, true);
                return;
            }
            prefs.setEntryAura(prefs.entryAura().next());
            service.savePlayerPrefs(viewer.getUniqueId());
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.75f, 1.3f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Slot 12: Velvet Pace (Lounge Speed Perk)
        boolean paceOn = prefs.loungeSpeed();
        inventory.setItem(12, GemShopGuiFrame.createHead(
                GuiHeadCatalog.STAT_TEMPO,
                "&#38BDF8&lVelvet Pace",
                List.of(
                        " ",
                        "&7┃ Status: " + (paceOn ? "&#34D399Enabled" : "&#94A3B8Paused"),
                        "&f┃ &7Grants smooth Speed I exclusively while",
                        "&f┃ &7inside the VIP Casino Lounge.",
                        " ",
                        "&eClick to toggle Lounge Pace!"
                ),
                paceOn
        ));
        slotActions.put(12, click -> {
            prefs.setLoungeSpeed(!prefs.loungeSpeed());
            service.savePlayerPrefs(viewer.getUniqueId());
            service.syncLoungeSpeed(viewer, prefs);
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, prefs.loungeSpeed() ? 1.35f : 0.9f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Slot 14: High-Roller Elixir Bar
        long cdSec = service.getElixirCooldownRemainingSeconds(viewer.getUniqueId());
        boolean ready = cdSec <= 0;
        inventory.setItem(14, GemShopGuiFrame.createHead(
                GuiHeadCatalog.SHOP_CRATE,
                "&#FACC15&lElixir Bar",
                List.of(
                        " ",
                        "&7┃ House Drink: &#FDE68AVelvet Elixir (Luck + Speed)",
                        "&f┃ &7Availability: " + (ready ? "&#34D399Chilled & Ready" : "&#FDE047Ready in " + CasinoVipService.formatDuration(cdSec)),
                        " ",
                        ready ? "&eClick to claim complimentary drink!" : "&7Refreshments recharge every 15m."
                ),
                ready
        ));
        slotActions.put(14, click -> {
            service.claimComplimentaryElixir(viewer);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Slot 15: Replay Welcome Fanfare
        inventory.setItem(15, GemShopGuiFrame.createHead(
                GuiHeadCatalog.INFO_ORB,
                "&#C084FC&lReplay Welcome",
                List.of(
                        " ",
                        "&7┃ Preview your chosen title, sound cues,",
                        "&f┃ &7and entrance aura particles right now.",
                        " ",
                        "&eClick to preview VIP arrival!"
                ),
                false
        ));
        slotActions.put(15, click -> service.triggerVipWelcome(viewer, prefs, true));

        // Slot 28: Open Casino Games Menu (/casino menu)
        inventory.setItem(28, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_RED_DICE,
                "&#FB7185&lCasino Games",
                List.of(
                        " ",
                        "&7┃ Launch the full table games browser",
                        "&f┃ &7to browse slots, roulette & poker.",
                        " ",
                        "&eClick to open Casino Games!"
                ),
                false
        ));
        slotActions.put(28, click -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, 1.15f);
            viewer.closeInventory();
            Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
                if (viewer.isOnline()) {
                    viewer.performCommand("casino menu");
                }
            });
        });

        // Slot 29: Open Casino Convergence RNG Meter (/rng casino)
        inventory.setItem(29, GemShopGuiFrame.createHead(
                GuiHeadCatalog.STAT_PROSPERITY,
                "&#D946EF&lLuck Meter",
                List.of(
                        " ",
                        "&7┃ Track high-roller drop odds & active",
                        "&f┃ &7pool progression inside Casino & High-Roller.",
                        " ",
                        "&eClick to inspect Casino RNG!"
                ),
                false
        ));
        slotActions.put(29, click -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, 1.2f);
            RngGUI.open(viewer, "casino");
        });

        // Slot 30: Personal VIP Butler shortcut (Casino only)
        CasinoButlerService butlerSvc = getButlerService();
        StaffPersona curButler = butlerSvc != null ? butlerSvc.resolveEffectiveStaff(viewer, false) : null;
        String staffHead = (curButler != null && !curButler.skinValue().isBlank())
                ? curButler.skinValue()
                : GuiHeadCatalog.CAT_CASINO;
        inventory.setItem(30, GemShopGuiFrame.createHead(
                staffHead,
                "&#38BDF8&lPersonal Butler",
                List.of(
                        " ",
                        "&7┃ Active Butler: &#FACC15" + (curButler != null ? curButler.displayName() : "Toshio"),
                        "&f┃ &7Serves VIP & standard Casino tables.",
                        " ",
                        "&eClick to choose your personal Butler!"
                ),
                false
        ));
        slotActions.put(30, click -> {
            activeTab = TAB_STAFF;
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, 1.25f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });
    }

    private void renderClubHubTab(PlayerVipPrefs prefs) {
        // Slot 10: Club Nickname Quick Cycle / Open Nicknames Tab
        inventory.setItem(10, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_TAG,
                "&#FBCFE8&lClub Nickname",
                List.of(
                        " ",
                        "&7┃ Active Nickname: &#FFFFFF" + prefs.clubNickname().displayTitle(),
                        "&f┃ &7Line: &#EC4899" + prefs.clubNickname().welcomePhrase(),
                        " ",
                        "&eLeft-Click to cycle nickname!",
                        "&bRight-Click to browse all nicknames."
                ),
                false
        ));
        slotActions.put(10, click -> {
            if (click.isRightClick()) {
                activeTab = TAB_TITLES;
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            } else {
                prefs.setClubNickname(prefs.clubNickname().next());
                service.savePlayerPrefs(viewer.getUniqueId());
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75f, 1.45f);
            }
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Slot 11: Club Vibe Quick Cycle / Preview
        ClubAura clubAura = prefs.clubAura();
        inventory.setItem(11, GemShopGuiFrame.createHead(
                clubAura.headTexture(),
                clubAura.hexColor() + "&lClub Vibe",
                List.of(
                        " ",
                        "&7┃ Active Vibe: " + clubAura.hexColor() + clubAura.fullName(),
                        "&f┃ &7Spotlight ring & chimes on VIP Club entry.",
                        " ",
                        "&eLeft-Click to cycle vibe!",
                        "&bRight-Click to preview vibe."
                ),
                clubAura != ClubAura.LOWKEY
        ));
        slotActions.put(11, click -> {
            if (click.isRightClick()) {
                service.triggerClubWelcome(viewer, prefs, true);
                return;
            }
            prefs.setClubAura(prefs.clubAura().next());
            service.savePlayerPrefs(viewer.getUniqueId());
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.45f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Slot 12: Club Nightlife Pace
        boolean clubPaceOn = prefs.clubSpeed();
        inventory.setItem(12, GemShopGuiFrame.createHead(
                GuiHeadCatalog.STAT_TEMPO,
                "&#F43F5E&lClub Rhythm",
                List.of(
                        " ",
                        "&7┃ Status: " + (clubPaceOn ? "&#34D399Enabled" : "&#94A3B8Paused"),
                        "&f┃ &7Smooth Speed I while dancing or hanging",
                        "&f┃ &7out inside the VIP Velvet Club.",
                        " ",
                        "&eClick to toggle Club Rhythm!"
                ),
                clubPaceOn
        ));
        slotActions.put(12, click -> {
            prefs.setClubSpeed(!prefs.clubSpeed());
            service.savePlayerPrefs(viewer.getUniqueId());
            service.syncLoungeSpeed(viewer, prefs);
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, prefs.clubSpeed() ? 1.4f : 0.9f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Slot 14: Midnight Velvet Shot Bar
        long shotCd = service.getClubShotCooldownRemainingSeconds(viewer.getUniqueId());
        boolean shotReady = shotCd <= 0;
        inventory.setItem(14, GemShopGuiFrame.createHead(
                GuiHeadCatalog.SHOP_CRATE,
                "&#EC4899&lShot Bar",
                List.of(
                        " ",
                        "&7┃ House Shot: &#FBCFE8Midnight Velvet Shot",
                        "&f┃ &7Availability: " + (shotReady ? "&#34D399Poured & Chilled" : "&#FDE047Ready in " + CasinoVipService.formatDuration(shotCd)),
                        " ",
                        shotReady ? "&eClick to grab a free VIP shot!" : "&7Complimentary shots recharge every 15m."
                ),
                shotReady
        ));
        slotActions.put(14, click -> {
            service.claimComplimentaryClubShot(viewer);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });

        // Slot 15: Replay Club Vibe
        inventory.setItem(15, GemShopGuiFrame.createHead(
                GuiHeadCatalog.INFO_ORB,
                "&#D946EF&lReplay Vibe",
                List.of(
                        " ",
                        "&7┃ Preview your Club nickname greeting,",
                        "&f┃ &7chimes & neon heart particles.",
                        " ",
                        "&eClick to preview Club arrival!"
                ),
                false
        ));
        slotActions.put(15, click -> service.triggerClubWelcome(viewer, prefs, true));

        // Slot 28: Preview VIP Club Bottle & Shot Menu
        CasinoButlerService butlerSvc = getButlerService();
        inventory.setItem(28, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_GOLD_ORB,
                "&#FB7185&lBottle Menu",
                List.of(
                        " ",
                        "&7┃ Browse VIP Club Cocktails, Champagnes,",
                        "&f┃ &7midnight snacks & 12 Signature Shots.",
                        " ",
                        "&eClick to preview Club Bottle Menu!"
                ),
                false
        ));
        slotActions.put(28, click -> {
            if (butlerSvc != null) {
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.35f);
                CasinoButlerGUI.openPreview(butlerSvc, viewer, Section.VIP_CLUB, 0);
            }
        });

        // Slot 29: Choose Personal Club Hostess
        StaffPersona curClub = butlerSvc != null ? butlerSvc.resolveEffectiveStaff(viewer, true) : null;
        String hostHead = (curClub != null && !curClub.skinValue().isBlank())
                ? curClub.skinValue()
                : GuiHeadCatalog.DROP_CRIMSON_ORB;
        inventory.setItem(29, GemShopGuiFrame.createHead(
                hostHead,
                "&#F43F5E&lClub Hostess",
                List.of(
                        " ",
                        "&7┃ Active Hostess: &#EC4899" + (curClub != null ? curClub.displayName() : "Velvet"),
                        "&f┃ &7Brings shots, cocktails & dances at your booth.",
                        " ",
                        "&eClick to pick your Club Hostess!"
                ),
                false
        ));
        slotActions.put(29, click -> {
            activeTab = TAB_STAFF;
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.75f, 1.3f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });
    }

    private void renderStaffTab(PlayerVipPrefs prefs) {
        CasinoButlerService butlerSvc = getButlerService();
        if (butlerSvc == null) return;

        if (venue == ConciergeVenue.CLUB) {
            StaffPersona effectiveClub = butlerSvc.resolveEffectiveStaff(viewer, true);
            int[] clubSlots = {10, 11, 12, 13, 14, 15, 19, 20, 21, 22, 23, 24};
            int cIdx = 0;
            for (StaffPersona p : butlerSvc.getClubRoster()) {
                if (cIdx >= clubSlots.length) break;
                int slot = clubSlots[cIdx];
                boolean selected = effectiveClub != null && effectiveClub.id().equalsIgnoreCase(p.id());
                String roleTitle = p.gender().equalsIgnoreCase("Gentleman") ? "VIP Club Host" : "VIP Club Hostess";
                inventory.setItem(slot, GemShopGuiFrame.createHead(
                        p.skinValue().isBlank() ? GuiHeadCatalog.DROP_CRIMSON_ORB : p.skinValue(),
                        (selected ? "&#34D399&l" : "&#EC4899&l") + p.displayName(),
                        List.of(
                                " ",
                                "&7┃ Role: &#FBCFE8" + roleTitle,
                                "&f┃ &7Style: &#FFFFFF" + p.gender(),
                                "&f┃ &7Service: &#F43F5EClub & VIP Club Booths",
                                " ",
                                selected ? "&#34D399Currently Assigned!" : "&eClick to assign Club Host!"
                        ),
                        selected
                ));
                slotActions.put(slot, click -> {
                    prefs.setClubStaffId(p.id());
                    service.savePlayerPrefs(viewer.getUniqueId());
                    viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.45f);
                    DCMessage.sendGeneral(viewer, "Assigned personal VIP Club Host: &#EC4899" + p.displayName() + "&#0CBF93~");
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                });
                cIdx++;
            }
            return;
        }

        // ConciergeVenue.CASINO -> VIP Casino Butlers ONLY
        StaffPersona effectiveButler = butlerSvc.resolveEffectiveStaff(viewer, false);
        int idx = 0;
        for (StaffPersona p : butlerSvc.getCasinoRoster()) {
            if (idx >= 6) break;
            int slot = 10 + idx;
            boolean selected = effectiveButler != null && effectiveButler.id().equalsIgnoreCase(p.id());
            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    p.skinValue().isBlank() ? GuiHeadCatalog.CAT_CASINO : p.skinValue(),
                    (selected ? "&#34D399&l" : "&#FACC15&l") + p.displayName(),
                    List.of(
                            " ",
                            "&7┃ Role: &#FDE68AVIP Casino Butler",
                            "&f┃ &7Style: &#FFFFFF" + p.gender(),
                            "&f┃ &7Service: &#FACC15VIP Casino Tables",
                            " ",
                            selected ? "&#34D399Currently Assigned!" : "&eClick to assign Butler!"
                    ),
                    selected
            ));
            slotActions.put(slot, click -> {
                prefs.setButlerStaffId(p.id());
                service.savePlayerPrefs(viewer.getUniqueId());
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75f, 1.35f);
                DCMessage.sendGeneral(viewer, "Assigned personal VIP Butler: &#FACC15" + p.displayName() + "&#0CBF93.");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
            idx++;
        }
    }

    private void renderClubNicknamesTab(PlayerVipPrefs prefs) {
        ClubNickname[] all = ClubNickname.values();
        for (int i = 0; i < all.length && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            ClubNickname nick = all[i];
            int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
            boolean selected = (prefs.clubNickname() == nick);

            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    selected ? GuiHeadCatalog.DROP_CRIMSON_ORB : GuiHeadCatalog.DROP_TAG,
                    (selected ? "&#34D399&l" : "&#FBCFE8&l") + nick.displayTitle(),
                    List.of(
                            " ",
                            "&7┃ Preview: &#FFFFFF" + nick.welcomePhrase() + ", " + viewer.getName() + "~",
                            " ",
                            selected ? "&#34D399Currently Equipped!" : "&eLeft-Click to select!",
                            "&bRight-Click to test arrival."
                    ),
                    selected
            ));

            slotActions.put(slot, click -> {
                if (click.isRightClick()) {
                    PlayerVipPrefs temp = new PlayerVipPrefs();
                    temp.setClubNickname(nick);
                    temp.setClubAura(prefs.clubAura());
                    service.triggerClubWelcome(viewer, temp, true);
                    return;
                }
                prefs.setClubNickname(nick);
                service.savePlayerPrefs(viewer.getUniqueId());
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.45f);
                DCMessage.sendGeneral(viewer, "Club Hostesses will now call you &#EC4899" + nick.displayTitle() + "&#0CBF93~");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }
    }

    private void renderClubAurasTab(PlayerVipPrefs prefs) {
        ClubAura[] all = ClubAura.values();
        for (int i = 0; i < all.length && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            ClubAura aura = all[i];
            int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
            boolean selected = (prefs.clubAura() == aura);

            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    aura.headTexture(),
                    aura.hexColor() + "&l" + aura.shortLabel(),
                    List.of(
                            " ",
                            "&7┃ Vibe: " + aura.hexColor() + aura.fullName(),
                            "&f┃ &7Neon club chime & heart particles on entry.",
                            " ",
                            selected ? "&#34D399Currently Equipped!" : "&eLeft-Click to select!",
                            "&bRight-Click to preview vibe."
                    ),
                    selected
            ));

            slotActions.put(slot, click -> {
                if (click.isRightClick()) {
                    PlayerVipPrefs temp = new PlayerVipPrefs();
                    temp.setClubNickname(prefs.clubNickname());
                    temp.setClubAura(aura);
                    service.triggerClubWelcome(viewer, temp, true);
                    return;
                }
                prefs.setClubAura(aura);
                service.savePlayerPrefs(viewer.getUniqueId());
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.45f);
                DCMessage.sendGeneral(viewer, "Equipped VIP Club Vibe: " + aura.hexColor() + aura.fullName() + "&#0CBF93~");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }
    }

    private void renderTitlesTab(PlayerVipPrefs prefs) {
        Honorific[] all = Honorific.values();
        for (int i = 0; i < all.length && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            Honorific h = all[i];
            int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
            boolean selected = (prefs.honorific() == h);

            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    selected ? GuiHeadCatalog.DROP_GOLD_ORB : GuiHeadCatalog.DROP_TAG,
                    (selected ? "&#FACC15&l" : "&#FDE68A&l") + h.displayTitle(),
                    List.of(
                            " ",
                            "&7┃ Preview: &#FFFFFF" + h.welcomePhrase() + " " + viewer.getName(),
                            " ",
                            selected ? "&#34D399Currently Equipped!" : "&eLeft-Click to select!",
                            "&bRight-Click to test arrival."
                    ),
                    selected
            ));

            slotActions.put(slot, click -> {
                if (click.isRightClick()) {
                    PlayerVipPrefs temp = new PlayerVipPrefs();
                    temp.setHonorific(h);
                    temp.setEntryAura(prefs.entryAura());
                    service.triggerVipWelcome(viewer, temp, true);
                    return;
                }
                prefs.setHonorific(h);
                service.savePlayerPrefs(viewer.getUniqueId());
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75f, 1.4f);
                DCMessage.sendGeneral(viewer, "Staff will now greet you as &#FACC15" + h.displayTitle() + "&#0CBF93.");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }
    }

    private void renderAurasTab(PlayerVipPrefs prefs) {
        EntryAura[] all = EntryAura.values();
        for (int i = 0; i < all.length && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            EntryAura aura = all[i];
            int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
            boolean selected = (prefs.entryAura() == aura);

            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    aura.headTexture(),
                    aura.hexColor() + "&l" + aura.shortLabel(),
                    List.of(
                            " ",
                            "&7┃ Style: " + aura.hexColor() + aura.fullName(),
                            "&f┃ &7Greeting Chime & Particle Flourish",
                            " ",
                            selected ? "&#34D399Currently Equipped!" : "&eLeft-Click to select!",
                            "&bRight-Click to preview aura."
                    ),
                    selected
            ));

            slotActions.put(slot, click -> {
                if (click.isRightClick()) {
                    PlayerVipPrefs temp = new PlayerVipPrefs();
                    temp.setHonorific(prefs.honorific());
                    temp.setEntryAura(aura);
                    service.triggerVipWelcome(viewer, temp, true);
                    return;
                }
                prefs.setEntryAura(aura);
                service.savePlayerPrefs(viewer.getUniqueId());
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.3f);
                DCMessage.sendGeneral(viewer, "Equipped VIP Entry Aura: " + aura.hexColor() + aura.fullName() + "&#0CBF93.");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CasinoConciergeGUI gui)) return;
        event.setCancelled(true);
        int raw = event.getRawSlot();
        if (raw < 0 || raw >= event.getView().getTopInventory().getSize()) return;
        Consumer<ClickType> action = gui.slotActions.get(raw);
        if (action != null) {
            action.accept(event.getClick());
        }
    }
}
