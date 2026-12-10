package dc.dcessentials.modules.teleportation.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.gui.ProfileGUI;
import dc.dccosmetics.model.PlayerProfile;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.scroll.ScrollModel;
import dc.dcessentials.modules.items.scroll.ScrollRegistry;
import dc.dcessentials.modules.items.scroll.ScrollType;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.teleportation.KeystoneDetector;
import dc.dcessentials.modules.teleportation.KeystoneEnergyService;
import dc.dcessentials.modules.teleportation.KeystoneLoreTokens;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import dc.dcessentials.modules.teleportation.TeleportationManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GemShop-aligned 54-Slot Temporal Keystone Matrix (/keystone):
 * - Canonical {@code mygui:gui_menu} frame via {@link GemShopGuiFrame}
 * - Tab 1 (Energy Vault): 3-digit Energy heads, Microcharge Buffer, Thermal Heat gauge, & Deposit/Withdraw heads
 * - Tab 2 (Scroll Sockets): Dedicated misclick-safe Sockets #1-#3 infusion bay & guide
 * - Sidebar shortcuts for Teleportation Cosmetics (/tpcolor) & Mission Waypoint
 */
public class KeystoneMenu implements DceGui {

    public static final String GUI_TITLE = GemShopGuiFrame.resolveTitle(null, "Keystone", "Matrix", "&#38BDF8");

    private enum Tab {
        ENERGY,
        SOCKETS
    }

    private static final int SIDEBAR_ENERGY_SLOT = 17;
    private static final int SIDEBAR_SOCKETS_SLOT = 26;
    private static final int SIDEBAR_TP_COSMETICS_SLOT = 35;
    private static final int SIDEBAR_MISSION_SLOT = 44;

    private static final int DEPOSIT_1_SLOT = 28;
    private static final int DEPOSIT_10_SLOT = 29;
    private static final int DEPOSIT_ALL_SLOT = 30;
    private static final int CURSOR_INJECT_SLOT = 31;
    private static final int WITHDRAW_1_SLOT = 32;
    private static final int WITHDRAW_10_SLOT = 33;

    private static final Set<UUID> OP_IN_FLIGHT = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final Map<UUID, Integer> LAST_OP_TICK = new ConcurrentHashMap<>();

    private final Player player;
    private final Inventory inventory;
    private Tab activeTab = Tab.ENERGY;

    public KeystoneMenu(Player player) {
        this.player = player;
        String title = GemShopGuiFrame.resolveTitle(player, "Keystone", "Matrix", "&#38BDF8");
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        refresh();
    }

    public static void open(Player player) {
        if (player == null || !player.isOnline()) return;
        GemShopGuiFrame.captureOpenParent(player);
        KeystoneMenu menu = new KeystoneMenu(player);
        GemShopGuiFrame.transition(player, menu.getInventory());
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.4f);
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public Player getPlayer() {
        return player;
    }

    public void refresh() {
        TeleportationManager teleMgr = DCCosmetics.getInstance().getTeleportationManager();
        KeystoneProfile profile = teleMgr.getProfile(player);
        KeystoneEnergyService energyService = teleMgr.getEnergyService();

        KeystoneTier tier = profile.getTier();
        int energy = profile.usableEnergy();
        int parked = profile.parkedEnergy();
        int effectiveMax = energyService.getEffectiveMaxEnergy(player, profile);
        int micro = profile.getMicro();
        int heat = profile.getHeat();
        boolean overloaded = profile.isOverloaded();

        GemShopGuiFrame.applyChrome(inventory, activeTab == Tab.ENERGY ? 0 : 1, -1);

        // Slot 0: Equipped Keystone Preview & Attunement Summary
        ItemStack equippedKeystone = getEquippedKeystone(player);
        int effectiveSocketCap = equippedKeystone != null
                ? Math.max(tier.getSockets(), KeystoneDetector.getEffectiveSocketCapacity(equippedKeystone))
                : tier.getSockets();
        List<ScrollModel> socketedModels = equippedKeystone != null
                ? KeystoneDetector.resolveSocketedScrollModels(equippedKeystone)
                : Collections.emptyList();

        List<String> hubLore = new ArrayList<>();
        hubLore.add(" ");
        hubLore.add("&7┃ Keystone: " + (tier != KeystoneTier.NONE
                ? tier.getDisplayName() + " &8(" + tier.getKeystoneName() + "&8)" : "&cNone Equipped"));
        hubLore.add("&f┃ &7Capacity: &f" + effectiveMax + " &#38BDF8🗲");
        hubLore.add("&f┃ &7Cost Efficiency: " + tier.getEfficiencyText());
        hubLore.add("&f┃ &7Passive Cooling: &b-" + tier.getPassiveDecay() + " 🔥 &7/ 30s");
        hubLore.add("&f┃ &7Motor Tolerance: &b" + (int) tier.getMotorTolerance() + " dashes &8(" + String.format(Locale.US, "%.1f", energyService.getEffectiveMotorCoolPerSec(player, profile)) + "/s cool)");
        hubLore.add("&f┃ &7Second Chance: " + (energyService.isSecondChanceReady(player, profile)
                ? "&#10B981Ready &8(" + teleMgr.getSecondChanceCostCharges() + " 🗲)"
                : "&#FCA5A5Unavailable &8(Needs ≥" + teleMgr.getSecondChanceCostCharges() + " 🗲 & <80🔥)"));
        hubLore.add("&f┃ &7Sockets Used: &f" + socketedModels.size() + " &7/ &f" + effectiveSocketCap);
        if (!socketedModels.isEmpty()) {
            hubLore.add(" ");
            hubLore.add("&#38BDF8&lActive Socket Infusions:");
            for (ScrollModel sm : socketedModels) {
                hubLore.add("&7┃ &f" + sm.getSocketDisplay());
            }
        }
        hubLore.add(" ");
        hubLore.add("&#FCA5A5Click to return to Profile (/profile)");

        String ksStateBadge = FontImageUtil.tag(KeystoneLoreTokens.resolveKeystoneStateTagKey(profile));
        String hubTitle = ksStateBadge + " &#0098FF&lKeystone Matrix: " + tier.getDisplayName();
        ItemStack hubItem = (equippedKeystone != null && !equippedKeystone.getType().isAir())
                ? equippedKeystone.clone()
                : HeadUtil.getCustomHead(GuiHeadCatalog.KEYSTONE_SOCKET_EMPTY);
        hubItem.setAmount(1);
        GemShopGuiFrame.applyMeta(hubItem, hubTitle, hubLore, false);
        inventory.setItem(GemShopGuiFrame.HUB_SLOT, hubItem);

        // Sidebar (17, 26, 35, 44)
        boolean energyActive = activeTab == Tab.ENERGY;
        inventory.setItem(SIDEBAR_ENERGY_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_ENERGY_CUBE,
                "&#38BDF8&lEnergy Vault",
                List.of(
                        " ",
                        "&7┃ Status: " + FontImageUtil.tag(energyActive ? "state_active" : "state_parked"),
                        "&f┃ &7Usable Charge: &f" + energy + "&7/&f" + effectiveMax + " &#38BDF8🗲",
                        "&f┃ &7Microcharges: &#38BDF8" + micro + "&7/1000 " + KeystoneLoreTokens.MICRO_ICON,
                        " ",
                        energyActive ? "&#34D399Managing Charge & Heat!" : "&#FDE047Click to manage Tesseract Energy!"
                ),
                energyActive
        ));

        boolean socketsActive = activeTab == Tab.SOCKETS;
        inventory.setItem(SIDEBAR_SOCKETS_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_SOCKETS_TAB,
                "&#A855F7&lScroll Infusion Bay",
                List.of(
                        " ",
                        "&7┃ Status: " + FontImageUtil.tag(socketsActive ? "state_active" : "state_parked"),
                        "&f┃ &7Sockets Active: &f" + socketedModels.size() + "&7/&f" + effectiveSocketCap,
                        " ",
                        socketsActive ? "&#34D399Inspecting Keystone Sockets!" : "&#FDE047Click to infuse or detach Scrolls!"
                ),
                socketsActive
        ));

        inventory.setItem(SIDEBAR_TP_COSMETICS_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_TP_COSMETICS,
                "&#A855F7&lTeleportation Visuals",
                List.of(
                        " ",
                        "&7┃ Customize departure particles, colors,",
                        "&f┃ &7and 3D voxel arrival animations.",
                        " ",
                        "&#A855F7Click to open Teleportation Effects (/tpcolor)!"
                ),
                false
        ));

        String nextNpc = getNextQuestContact(player);
        boolean isFinished = nextNpc == null || nextNpc.isEmpty() || nextNpc.equalsIgnoreCase("finished")
                || nextNpc.toLowerCase(Locale.ROOT).contains("completed");
        if (isFinished) {
            inventory.setItem(SIDEBAR_MISSION_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.KEYSTONE_MISSION,
                    "&#10B981&lStoryline Complete",
                    List.of(
                            " ",
                            "&7┃ Status: " + FontImageUtil.tag("state_ready"),
                            "&f┃ &7All current Storyline chapters resolved.",
                            " ",
                            "&#38BDF8Click to open Personnel Dossier (/lore)!"
                    ),
                    false
            ));
        } else {
            inventory.setItem(SIDEBAR_MISSION_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.KEYSTONE_MISSION,
                    "&#FBBF24&lMission Target: &f" + nextNpc,
                    List.of(
                            " ",
                            "&7┃ Next Contact: &f" + nextNpc,
                            "&f┃ &7Status: &eAwaiting arrival",
                            " ",
                            "&#10B981Left-Click: &7Set 3D HUD Waypoint",
                            "&#38BDF8Right-Click: &7Open Quest Dossier (/lore)"
                    ),
                    false
            ));
        }

        // Main Canvas Content
        String energyBar = FontImageUtil.buildSegmentedBar("prog_bar",
                effectiveMax > 0 ? (double) energy / effectiveMax : 0.0, 10);
        String microBar = FontImageUtil.buildSegmentedBar("prog_bar",
                (double) micro / KeystoneProfile.MICRO_PER_CHARGE, 10);
        String heatBar = FontImageUtil.buildHeatBar(heat / 100.0, 10);

        if (activeTab == Tab.ENERGY) {
            renderEnergyVaultTab(teleMgr, profile, energyService, energy, parked, effectiveMax, micro, heat, overloaded,
                    energyBar, microBar, heatBar);
        } else {
            renderScrollSocketsTab(tier, equippedKeystone);
        }

        // Slot 45: Persistent Matrix Telemetry Summary Head
        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_ENERGY_CUBE,
                "&#38BDF8&lMatrix Telemetry",
                List.of(
                        " ",
                        "&7┃ Energy: " + energyBar + " &f" + energy + "&7/&f" + effectiveMax + " &#38BDF8🗲",
                        "&f┃ &7Buffer: " + microBar + " &#38BDF8" + micro + "&7/1000 " + KeystoneLoreTokens.MICRO_ICON,
                        "&f┃ &7Heat: " + heatBar + " &#EF4444" + heat + "&7/&c100 🔥",
                        "&f┃ &7Stability: " + profile.getStability()
                ),
                false
        ));

        // Slot 46: Contextual Back / Close
        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(player));
    }

    private void renderEnergyVaultTab(
            TeleportationManager teleMgr,
            KeystoneProfile profile,
            KeystoneEnergyService energyService,
            int energy,
            int parked,
            int effectiveMax,
            int micro,
            int heat,
            boolean overloaded,
            String energyBar,
            String microBar,
            String heatBar
    ) {
        // Row 1 (10, 11, 12): 3-Digit Energy Counter Heads; Slot 13 stays AIR
        int energyPct = effectiveMax > 0 ? (int) Math.min(100, Math.round((energy * 100.0) / effectiveMax)) : 0;
        List<String> energyLore = new ArrayList<>();
        energyLore.add(" ");
        energyLore.add("&7┃ Usable Energy: &f" + energy + "&7/&f" + effectiveMax + " &#38BDF8🗲 &8(" + energyPct + "%)");
        energyLore.add("&f┃ &7Reserve: " + energyBar);
        if (parked > 0) {
            energyLore.add("&f┃ &7Parked Energy: &#FBBF24" + parked + " 🗲 &8(Attune higher tier to unlock)");
        }
        energyLore.add(" ");
        energyLore.add("&7Warps (/home, /tpa) draw &b1–3 🗲&7, or crack");
        energyLore.add("&7into Microcharges for custom item abilities.");

        int clampedDisplayEnergy = Math.max(0, Math.min(999, energy));
        int hundredsDigit = (clampedDisplayEnergy / 100) % 10;
        int tensDigit = (clampedDisplayEnergy / 10) % 10;
        int onesDigit = clampedDisplayEnergy % 10;
        String energyTitle = "&#38BDF8&lTesseract Energy: &f" + energy + "&7/&f" + effectiveMax + " &#38BDF8🗲";
        inventory.setItem(10, createDigitHead(hundredsDigit, energyTitle + " &8(Hundreds)", energyLore));
        inventory.setItem(11, createDigitHead(tensDigit, energyTitle + " &8(Tens)", energyLore));
        inventory.setItem(12, createDigitHead(onesDigit, energyTitle + " &8(Ones)", energyLore));

        // Slot 14: Microcharge Buffer
        String exactStr = String.format(Locale.US, "%d.%03d", energy, micro);
        inventory.setItem(14, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_MICRO_BUFFER,
                "&#06B6D4&lMicrocharge Buffer",
                Arrays.asList(
                        " ",
                        "&7┃ Buffer: " + microBar + " &#38BDF8" + micro + "&7/&f1000 " + KeystoneLoreTokens.MICRO_ICON,
                        "&f┃ &7Exact Reserve: &f" + exactStr + " &#38BDF8🗲",
                        " ",
                        "&71 Tesseract Charge = &#38BDF81,000 " + KeystoneLoreTokens.MICRO_ICON + "&7.",
                        "&7Item abilities drain from this capacitor",
                        "&7before cracking a whole charge."
                ),
                false
        ));

        // Slot 15: Timeline Heat & Stability
        ItemStack equippedKeystone = getEquippedKeystone(player);
        int effClearBelow = teleMgr.getEffectiveOverloadClearBelow(player);
        energyService.tickMotorCooling(player, profile);
        KeystoneTier curTier = profile.getTier() != null ? profile.getTier() : KeystoneTier.NONE;
        double motorStrain = profile.getMotorStrain();
        double motorTol = Math.max(1.0, curTier.getMotorTolerance());
        int motorPct = (int) Math.min(100, Math.round((motorStrain / motorTol) * 100.0));
        String motorBar = FontImageUtil.buildHeatBar(Math.min(1.0, motorStrain / motorTol), 10);

        List<String> heatLore = new ArrayList<>();
        heatLore.add(" ");
        heatLore.add("&7┃ Timeline Heat: &#EF4444" + heat + "&7/&c100 🔥");
        heatLore.add("&f┃ &7Thermal Load: " + heatBar);
        heatLore.add("&f┃ &7Motor Strain: " + motorBar + " &f" + motorPct + "% &8(" + String.format(Locale.US, "%.1f", motorStrain) + "/" + (int) motorTol + ")");
        heatLore.add("&f┃ &7Stability: " + profile.getStability());
        heatLore.add("&f┃ &7Second Chance: " + (energyService.isSecondChanceReady(player, profile)
                ? "&#10B981Ready &7(" + teleMgr.getSecondChanceCostCharges() + " 🗲 → " + teleMgr.getSecondChanceHeatSpike() + " 🔥)"
                : "&#EF4444Offline &7(Requires ≥" + teleMgr.getSecondChanceCostCharges() + " 🗲 & <80 🔥)"));
        if (KeystoneDetector.hasPhaseVentAnchor(equippedKeystone)) {
            long cdMs = Math.max(10L, KeystoneDetector.getPhaseVentCooldownSeconds(equippedKeystone)) * 1000L;
            long remMs = cdMs - (System.currentTimeMillis() - profile.getLastPhaseVent());
            String status = remMs <= 0L
                    ? "&aReady (-" + KeystoneDetector.getPhaseVentHeatReduction(equippedKeystone) + " Heat)"
                    : "&eCooldown: " + ((remMs + 999L) / 1000L) + "s";
            heatLore.add("&f┃ &7Phase-Vent Anchor: " + status);
        }
        var itemMod = DCCosmetics.getInstance().getItemModule();
        var agg = itemMod != null ? itemMod.getStatAggregator() : null;
        if (agg != null) {
            var hb = agg.getHeatResistanceBreakdown(player);
            if (hb.effectiveHeatReductionPct() > 0.0 || hb.memoryShards() > 0) {
                heatLore.add("&f┃ &7Heat Mitigation: &#7DD3FC-"
                        + String.format(Locale.US, "%.2f", hb.effectiveHeatReductionPct()).replaceAll("\\.?0+$", "")
                        + "% &8(Thermal + Scrolls + " + hb.memoryShards() + "/8 Shards)");
            }
            if (hb.memoryShards() > 0) {
                double mHeat = hb.memoryHeatPct();
                double mPierce = hb.memoryShards() * 0.5;
                heatLore.add("&f┃ &7Memory Archive &8(" + hb.memoryShards() + "/8): &#C084FC-"
                        + String.format(Locale.US, "%.2f", mHeat).replaceAll("\\.?0+$", "")
                        + "% Heat &8| &#A3E635+"
                        + String.format(Locale.US, "%.1f", mPierce).replaceAll("\\.?0+$", "") + "% Pierce");
            }
        }
        if (overloaded) {
            heatLore.add(" ");
            heatLore.add("&#EF4444&l⚠ Matrix Overloaded:");
            heatLore.add("&cCharged warps and abilities are locked!");
            heatLore.add("&7Cool down to &f≤ " + effClearBelow + " 🔥 &7to clear Overload.");
        } else if (heat >= 80) {
            heatLore.add(" ");
            heatLore.add("&#F59E0B&l⚠ Unstable Timeline (≥80 🔥):");
            heatLore.add("&7Arrival jitter active; &c+15% &7Boss/Void/Sonic dmg.");
        }
        heatLore.add(" ");
        heatLore.add(profile.hasNewbieShield()
                ? "&a✦ Temporal Shield: &fActive (0 Heat jumps)"
                : "&7Water or powder snow cools Timeline Heat rapidly.");

        String heatHeadTex = overloaded ? GuiHeadCatalog.KEYSTONE_HEAT_OVERLOAD
                : (heat >= 80 ? GuiHeadCatalog.KEYSTONE_HEAT_HOT : GuiHeadCatalog.KEYSTONE_HEAT_COOL);
        inventory.setItem(15, GemShopGuiFrame.createHead(
                heatHeadTex,
                overloaded ? "&#EF4444&l⚠ Matrix Overloaded" : "&#FBBF24&lTimeline Heat & Stability",
                heatLore,
                overloaded
        ));

        // Row 3 (28..33): Synchronized Custom-Head Deposit / Withdraw Controls (Row 2 & Row 4 stay pure AIR)
        int carriedCubes = energyService.countEnergyCubesInInventory(player);
        int space = Math.max(0, effectiveMax - energy);

        inventory.setItem(DEPOSIT_1_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_DEPOSIT_1,
                "&#10B981&lDeposit +1 Cube",
                Arrays.asList(
                        " ",
                        "&7┃ Carried Cubes: &f" + carriedCubes,
                        "&f┃ &7Available Space: &b" + space + " 🗲",
                        " ",
                        "&#10B981Click to deposit 1x Tesseract Cube (+1 🗲)"
                ),
                false
        ));

        inventory.setItem(DEPOSIT_10_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_DEPOSIT_10,
                "&#10B981&lDeposit +10 Cubes",
                Arrays.asList(
                        " ",
                        "&7┃ Carried Cubes: &f" + carriedCubes,
                        "&f┃ &7Available Space: &b" + space + " 🗲",
                        " ",
                        "&#10B981Click to deposit up to 10x Cubes (+10 🗲)"
                ),
                false
        ));

        inventory.setItem(DEPOSIT_ALL_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_DEPOSIT_ALL,
                "&#38BDF8&lDeposit All Cubes",
                Arrays.asList(
                        " ",
                        "&7┃ Carried Cubes: &f" + carriedCubes,
                        "&f┃ &7Will Deposit: &b" + Math.min(carriedCubes, space) + "x Cubes",
                        "&8(Surplus cubes are never consumed)",
                        " ",
                        "&#38BDF8Click to fill Keystone up to " + effectiveMax + " 🗲"
                ),
                false
        ));

        inventory.setItem(CURSOR_INJECT_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_INJECTOR,
                "&#FBBF24&lCursor Cube Injector",
                Arrays.asList(
                        " ",
                        "&7┃ Available Space: &b" + space + " 🗲",
                        " ",
                        "&7Pick up Tesseract Cubes from your inventory",
                        "&7below and click here to inject them."
                ),
                false
        ));

        inventory.setItem(WITHDRAW_1_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_WITHDRAW_1,
                "&#F59E0B&lWithdraw 1 Cube",
                Arrays.asList(
                        " ",
                        "&7┃ Whole Charges Available: &f" + energy + " 🗲",
                        " ",
                        "&#F59E0BClick to withdraw 1 🗲 as a Cube item"
                ),
                false
        ));

        inventory.setItem(WITHDRAW_10_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.KEYSTONE_WITHDRAW_10,
                "&#F59E0B&lWithdraw 10 Cubes",
                Arrays.asList(
                        " ",
                        "&7┃ Whole Charges Available: &f" + energy + " 🗲",
                        " ",
                        "&#F59E0BClick to withdraw up to 10 🗲 as Cube items"
                ),
                false
        ));
    }

    private void renderScrollSocketsTab(KeystoneTier tier, ItemStack equippedKeystone) {
        List<String> socketIds = equippedKeystone != null
                ? KeystoneDetector.socketedScrolls(equippedKeystone)
                : Collections.emptyList();
        var itemMod = DCCosmetics.getInstance().getItemModule();
        ScrollRegistry scrollReg = itemMod != null ? itemMod.getScrollRegistry() : null;
        int maxSockets = equippedKeystone != null
                ? Math.max(tier.getSockets(), KeystoneDetector.getEffectiveSocketCapacity(equippedKeystone))
                : tier.getSockets();

        int[] socketGuiSlots = {20, 21, 22, 23};
        String[] reqTierNames = {
                "&9Rare (Tesseract)",
                "&5Epic (Chronolith)",
                "&6Legendary (Singularity)",
                "&#A855F7Forged Matrix Unlock (/forge)"
        };
        for (int idx = 0; idx < 4; idx++) {
            int guiSlot = socketGuiSlots[idx];
            if (idx >= maxSockets) {
                inventory.setItem(guiSlot, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.KEYSTONE_SOCKET_LOCKED,
                        "&#EF4444&lLocked Socket #" + (idx + 1),
                        Arrays.asList(
                                " ",
                                "&7┃ Status: " + FontImageUtil.tag("state_locked"),
                                "&f┃ &7Requires: " + reqTierNames[idx],
                                " ",
                                idx == 3 ? "&7Unlock +1 extra socket via /forge Infusions."
                                        : "&7Attune a higher tier Keystone to unlock."
                        ),
                        false
                ));
            } else if (idx < socketIds.size() && !socketIds.get(idx).isBlank()) {
                String sId = socketIds.get(idx);
                ScrollModel sm = scrollReg != null ? scrollReg.getScroll(sId) : null;
                Material mat = sm != null ? sm.getIcon() : Material.PAPER;
                String title = sm != null ? sm.getName() : ("&#38BDF8&lSocket #" + (idx + 1) + ": &f" + sId);
                List<String> sLore = new ArrayList<>();
                sLore.add(" ");
                sLore.add("&7┃ Slot: &fKeystone Socket #" + (idx + 1));
                if (sm != null) {
                    sLore.add("&f┃ &7Effect: " + sm.getSocketDisplay());
                    sLore.add("&f┃ &7Mechanic: &f" + sm.getMechanic("type", "KEYSTONE"));
                } else {
                    sLore.add("&f┃ &7Scroll ID: &f" + sId);
                }
                sLore.add(" ");
                sLore.add("&#EF4444Shift-Click: &cDetach & Return Scroll");
                sLore.add("&#38BDF8Cursor Click: &7Swap with another Keystone Scroll");
                ItemStack socketIcon = new ItemStack(mat);
                if (sm != null && sm.getCustomModelData() != null) {
                    ItemMeta smMeta = socketIcon.getItemMeta();
                    if (smMeta != null) {
                        smMeta.setCustomModelData(sm.getCustomModelData());
                        socketIcon.setItemMeta(smMeta);
                    }
                }
                GemShopGuiFrame.applyMeta(socketIcon, title, sLore, true);
                inventory.setItem(guiSlot, socketIcon);
            } else {
                inventory.setItem(guiSlot, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.KEYSTONE_SOCKET_EMPTY,
                        "&#38BDF8&lEmpty Socket #" + (idx + 1),
                        Arrays.asList(
                                " ",
                                "&7┃ Status: " + FontImageUtil.tag("state_parked"),
                                " ",
                                "&#FCD34DPick up a Keystone Scroll below",
                                "&#FCD34Dand click this socket to infuse it!"
                        ),
                        false
                ));
            }
        }

        // Row 4 (39): Concise Infusion Guide Head
        inventory.setItem(39, GemShopGuiFrame.createHead(
                GuiHeadCatalog.INFO_ORB,
                "&#38BDF8&lInfusion Matrix Guide",
                Arrays.asList(
                        " ",
                        "&7┃ Socket Capacity by Tier:",
                        "&f┃ &9Rare (1 Socket) &8| &5Epic (2) &8| &6Legendary (3) &8| &#A855F7+1 /forge",
                        " ",
                        "&7Each Keystone allows one unique augment",
                        "&7per mechanic family (Capacitor, Flux, Cryo, Anchor)."
                ),
                false
        ));
    }

    private static final String[] DIGIT_TEXTURES = new String[]{
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvN2ExMzI5NTZiY2JmOTUyMTNhNTIxYWE5MzQ1NmQ0YTE1Yzc5Y2YxNzM2ZWNiYWJmZTgxZTVmNWU0NCJ9fX0=",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNzM0N2I3YTVhNmJiNjQxOWQzM2ViNDYxMDI2NTBjYzkxYmZkYzE1OWQ4ZmYxZjU1OTk2ZDRmMGFkNWJjNzU4In19fQ==",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMjBiYTQxMmFhNzZhOGUxMTlhZTNlY2EwNzE0MjhmM2Q5ZTIwNDJiNDk1MmJkODMzNThkNjI5NmU4MTJiZTgifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMzZkYmZkZmFjMTVlMjg0YzJlYzAyZTM4OTExYjRlYzVkODE1YmZiMWU1ZWVlNTIyZDU1N2FmMzVkODQwZGMifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYTdhYzUzMjMzYWU4NDJhZWJiMzhjMTNiZWNjZTdjOTFmOGQ1ZjY3OTc2MzMyY2UxYmE4OGRjMGU2ODJmOGQ0In19fQ==",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMmE2NzE0NGIzMjNhZDRkY2ViZmQxYzZhNjMwNzQzYzcwMmM0ZGE0NTUyMjg5YTkyNDIxZWFmYzRjMmQ0YjQzIn19fQ==",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDEyYWFiNDAxZDY5YTVmMGM1Y2FkY2IzYzFkMTM3YjEwNzk0YzQzYjA1OGY5MzYzMGI4MTQ1YjgzNDk3YTQwIn19fQ==",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNDRlMjgyNGVlZDI1M2FjOTMyY2E4MWRmN2VmYzUxMDZiZDQ2NWMzNDlhMThiZGU2OTk2MzhjMWYxNDZmNTQifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjQ1ODhkOGVmZDk5NTExYjhkMmNhMzk1NjQ4ZDMyMmZhOGNkYzk4ZDQyYmQ3OWUzYzBkNjEwM2M5NDhlNjgifX19",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvN2MyYTUxYzRkZjc4MjliMDViYWM5YjM4YTk5YzcyNzNiMWEzYjFkNDZiZmIyYTljNjVlNjE3NDBiZjYyNDRhYyJ9fX0="
    };

    private static ItemStack createDigitHead(int digit, String name, List<String> lore) {
        int idx = Math.max(0, Math.min(9, digit));
        return GemShopGuiFrame.createHead(DIGIT_TEXTURES[idx], name, lore, false);
    }

    private static ItemStack getEquippedKeystone(Player player) {
        var profileMgr = DCCosmetics.getInstance().getProfileManager();
        if (profileMgr == null) return null;
        PlayerProfile pp = profileMgr.getProfile(player);
        if (pp == null) return null;
        ItemStack eq = pp.getEquipment("keystone");
        if (eq == null || eq.getType().isAir()) return null;
        return eq;
    }

    private static String getNextQuestContact(Player player) {
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                String target = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%dragoncote_next_contact%");
                if (target != null && !target.isEmpty() && !target.startsWith("%")) {
                    return target;
                }
            }
        } catch (Exception ignored) {}
        return "Corvus";
    }

    /**
     * Checks and acquires the per-player per-tick operation lock.
     */
    public static boolean tryAcquireOpLock(Player player) {
        UUID uuid = player.getUniqueId();
        int tick = player.getTicksLived();
        Integer lastTick = LAST_OP_TICK.get(uuid);
        if (lastTick != null && lastTick == tick) {
            return false;
        }
        if (!OP_IN_FLIGHT.add(uuid)) {
            return false;
        }
        LAST_OP_TICK.put(uuid, tick);
        return true;
    }

    public static void releaseOpLock(Player player) {
        OP_IN_FLIGHT.remove(player.getUniqueId());
    }

    /**
     * Removes up to {@code maxToRemove} energy cubes from the player's main storage contents first,
     * returning the exact count removed (remove items first -> verify count -> add energy).
     */
    public static int removeCubesFromInventoryFirst(Player player, int maxToRemove) {
        if (maxToRemove <= 0) return 0;
        ItemStack[] contents = player.getInventory().getStorageContents();
        int remaining = maxToRemove;
        int removed = 0;

        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType().isAir()) continue;
            if (!KeystoneDetector.isEnergyCube(stack)) continue;

            int take = Math.min(remaining, stack.getAmount());
            if (take <= 0) continue;

            int newAmt = stack.getAmount() - take;
            if (newAmt <= 0) {
                contents[i] = null;
            } else {
                stack.setAmount(newAmt);
            }
            removed += take;
            remaining -= take;
        }

        if (removed > 0) {
            player.getInventory().setStorageContents(contents);
        }
        return removed;
    }

    public static class MenuListener implements Listener {

        @EventHandler(priority = EventPriority.NORMAL)
        public void onInventoryClick(InventoryClickEvent event) {
            if (!(event.getWhoClicked() instanceof Player player)) return;
            if (!(event.getView().getTopInventory().getHolder() instanceof KeystoneMenu menu)) return;

            int rawSlot = event.getRawSlot();
            int topSize = event.getView().getTopInventory().getSize();

            // Allow clicks in bottom player inventory for normal left/right cursor pickup
            if (rawSlot >= topSize || rawSlot < 0) {
                return;
            }

            event.setCancelled(true);

            if (!tryAcquireOpLock(player)) {
                return;
            }
            try {
                handleTopSlotClick(player, menu, rawSlot, event);
            } finally {
                releaseOpLock(player);
            }
        }

        private void handleTopSlotClick(Player player, KeystoneMenu menu, int slot, InventoryClickEvent event) {
            TeleportationManager teleMgr = DCCosmetics.getInstance().getTeleportationManager();
            KeystoneProfile profile = teleMgr.getProfile(player);
            KeystoneEnergyService energyService = teleMgr.getEnergyService();

            if (slot == GemShopGuiFrame.BACK_SLOT) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
                GemShopGuiFrame.goBack(player);
                return;
            }
            if (slot == GemShopGuiFrame.HUB_SLOT) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
                GemShopGuiFrame.transition(player, new dc.dccosmetics.gui.ProfileGUI(player, player).getInventory());
                return;
            }

            if (slot == SIDEBAR_ENERGY_SLOT) {
                if (menu.activeTab != Tab.ENERGY) {
                    menu.activeTab = Tab.ENERGY;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
                    GemShopGuiFrame.refreshInPlace(player, menu, menu::refresh);
                }
                return;
            }

            if (slot == SIDEBAR_SOCKETS_SLOT) {
                if (menu.activeTab != Tab.SOCKETS) {
                    menu.activeTab = Tab.SOCKETS;
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
                    GemShopGuiFrame.refreshInPlace(player, menu, menu::refresh);
                }
                return;
            }

            if (slot == SIDEBAR_TP_COSMETICS_SLOT) {
                if (Bukkit.getPluginManager().isPluginEnabled("DeluxeMenus")) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "dm open tpcolor " + player.getName());
                } else {
                    player.performCommand("tpeffect");
                }
                return;
            }

            if (slot == SIDEBAR_MISSION_SLOT) {
                String nextNpc = getNextQuestContact(player);
                boolean isFinished = nextNpc == null || nextNpc.isEmpty() || nextNpc.equalsIgnoreCase("finished")
                        || nextNpc.toLowerCase(Locale.ROOT).contains("completed");
                player.closeInventory();
                if (isFinished || event.isRightClick()) {
                    player.performCommand("lore");
                } else {
                    player.performCommand("dcnpc waypoint");
                }
                return;
            }

            if (menu.activeTab == Tab.SOCKETS) {
                if (slot >= 20 && slot <= 23) {
                    handleSocketSlotClick(player, menu, slot - 20, event);
                }
                return;
            }

            // Tab.ENERGY actions
            if (slot == DEPOSIT_1_SLOT || slot == DEPOSIT_10_SLOT || slot == DEPOSIT_ALL_SLOT) {
                if (profile.getTier() == KeystoneTier.NONE) {
                    DCMessage.sendError(player, "Equip a Keystone in /profile first to charge your matrix!");
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    return;
                }
                int effectiveMax = energyService.getEffectiveMaxEnergy(player, profile);
                int space = Math.max(0, effectiveMax - profile.getEnergy());
                if (space <= 0) {
                    DCMessage.sendWarning(player, "Your Keystone is already at maximum capacity (&#FFFFFF" + effectiveMax + " 🗲&#FDE047)!");
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
                    return;
                }

                int requested = (slot == DEPOSIT_1_SLOT) ? 1 : (slot == DEPOSIT_10_SLOT ? 10 : space);
                int maxToTake = Math.min(requested, space);

                int removed = removeCubesFromInventoryFirst(player, maxToTake);
                if (removed <= 0) {
                    DCMessage.sendError(player, "You do not have any Tesseract Energy Cubes in your inventory!");
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    return;
                }

                int accepted = profile.addCharges(removed, effectiveMax);
                if (accepted < removed) {
                    energyService.giveEnergyCubes(player, removed - accepted);
                }
                teleMgr.getPersistence().saveNow(profile);
                KeystoneLoreTokens.scheduleInventoryRefresh(player);
                if (accepted > 0 && DCCosmetics.getInstance().getStoryDialogueRouter() != null) {
                    DCCosmetics.getInstance().getStoryDialogueRouter().recordObjectiveProgress(
                            player, dc.dcessentials.modules.npc.model.StageActionType.CHARGE_KEYSTONE, "tesseract_cube", accepted);
                }

                player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.9f, 1.3f);
                DCMessage.sendGeneral(player, "Injected &#FFFFFF+" + accepted + " 🗲 &#0CBF93into your Keystone (&#FFFFFF" + profile.getEnergy() + "/" + effectiveMax + " 🗲&#0CBF93).");
                GemShopGuiFrame.refreshInPlace(player, menu, menu::refresh);
                return;
            }

            if (slot == CURSOR_INJECT_SLOT) {
                ItemStack cursor = event.getCursor();
                if (cursor == null || cursor.getType().isAir() || !KeystoneDetector.isEnergyCube(cursor)) {
                    DCMessage.sendWarning(player, "Pick up Tesseract Energy Cubes on your cursor and click here to inject them!");
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
                    return;
                }
                if (profile.getTier() == KeystoneTier.NONE) {
                    DCMessage.sendError(player, "Equip a Keystone in /profile first to charge your matrix!");
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    return;
                }
                int effectiveMax = energyService.getEffectiveMaxEnergy(player, profile);
                int space = Math.max(0, effectiveMax - profile.getEnergy());
                if (space <= 0) {
                    DCMessage.sendWarning(player, "Your Keystone is already at maximum capacity (&#FFFFFF" + effectiveMax + " 🗲&#FDE047)!");
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
                    return;
                }

                int take = Math.min(cursor.getAmount(), space);
                if (take <= 0) return;

                int leftoverAmt = cursor.getAmount() - take;
                if (leftoverAmt <= 0) {
                    event.getView().setCursor(null);
                } else {
                    cursor.setAmount(leftoverAmt);
                    event.getView().setCursor(cursor);
                }

                int accepted = profile.addCharges(take, effectiveMax);
                if (accepted < take) {
                    energyService.giveEnergyCubes(player, take - accepted);
                }
                teleMgr.getPersistence().saveNow(profile);
                KeystoneLoreTokens.scheduleInventoryRefresh(player);
                if (accepted > 0 && DCCosmetics.getInstance().getStoryDialogueRouter() != null) {
                    DCCosmetics.getInstance().getStoryDialogueRouter().recordObjectiveProgress(
                            player, dc.dcessentials.modules.npc.model.StageActionType.CHARGE_KEYSTONE, "tesseract_cube", accepted);
                }

                player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.9f, 1.4f);
                DCMessage.sendGeneral(player, "Injected &#FFFFFF+" + accepted + " 🗲 &#0CBF93from cursor (&#FFFFFF" + profile.getEnergy() + "/" + effectiveMax + " 🗲&#0CBF93).");
                GemShopGuiFrame.refreshInPlace(player, menu, menu::refresh);
                return;
            }

            if (slot == WITHDRAW_1_SLOT || slot == WITHDRAW_10_SLOT) {
                int available = profile.usableEnergy();
                if (available <= 0) {
                    DCMessage.sendError(player, "Your Keystone has no whole Tesseract charges available to withdraw!");
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    return;
                }
                int requested = (slot == WITHDRAW_1_SLOT) ? 1 : 10;
                int withdrawn = energyService.withdrawCharges(player, requested);
                if (withdrawn <= 0) return;

                energyService.giveEnergyCubes(player, withdrawn);
                KeystoneLoreTokens.scheduleInventoryRefresh(player);

                player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.9f, 1.2f);
                DCMessage.sendGeneral(player, "Withdrew &#FFFFFF" + withdrawn + "x Tesseract Energy Cube &#0CBF93from your Keystone.");
                GemShopGuiFrame.refreshInPlace(player, menu, menu::refresh);
            }
        }

        private void handleSocketSlotClick(Player player, KeystoneMenu menu, int socketIdx, InventoryClickEvent event) {
            TeleportationManager teleMgr = DCCosmetics.getInstance().getTeleportationManager();
            KeystoneProfile kProfile = teleMgr.getProfile(player);
            KeystoneTier tier = kProfile.getTier();
            var profileMgr = DCCosmetics.getInstance().getProfileManager();
            PlayerProfile pp = profileMgr != null ? profileMgr.getProfile(player) : null;
            ItemStack equipped = pp != null ? pp.getEquipment("keystone") : null;
            int maxSockets = equipped != null
                    ? Math.max(tier.getSockets(), KeystoneDetector.getEffectiveSocketCapacity(equipped))
                    : tier.getSockets();

            if (socketIdx < 0 || socketIdx >= maxSockets) {
                DCMessage.sendError(player, socketIdx == 3
                        ? "Unlock a Forged Matrix Socket on this Keystone in /forge!"
                        : "This Keystone socket requires a higher tier Keystone!");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.8f, 0.8f);
                return;
            }
            if (equipped == null || equipped.getType().isAir() || KeystoneDetector.tierOf(equipped) == KeystoneTier.NONE) {
                DCMessage.sendError(player, "You do not have a valid Keystone equipped in /profile!");
                return;
            }

            var itemMod = DCCosmetics.getInstance().getItemModule();
            ScrollRegistry scrollReg = itemMod != null ? itemMod.getScrollRegistry() : null;
            if (scrollReg == null) return;

            var abyssalMgr = DCCosmetics.getInstance().getAbyssalManager();
            if (abyssalMgr != null && abyssalMgr.isRestrictedInAbyssal(player)) {
                DCMessage.sendWarning(player, "Keystone infusions are soul-bound while inside the Abyssal Dream!");
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.35f, 1.55f);
                return;
            }

            List<String> current = new ArrayList<>(KeystoneDetector.socketedScrolls(equipped));
            ItemStack cursor = event.getCursor();
            boolean hasCursorItem = cursor != null && !cursor.getType().isAir();

            // 1. Shift-Click (empty cursor) -> Detach & Refund scroll
            if (!hasCursorItem && event.isShiftClick()) {
                if (socketIdx >= current.size()) {
                    return;
                }
                String removedId = current.remove(socketIdx);
                KeystoneDetector.writeSocketedScrolls(equipped, current);
                pp.setEquipment("keystone", equipped);
                profileMgr.saveProfile(player);

                ItemStack refundScroll = scrollReg.createScrollItem(removedId, 1);
                if (refundScroll != null) {
                    player.getInventory().addItem(refundScroll).values().forEach(drop ->
                            player.getWorld().dropItemNaturally(player.getLocation(), drop));
                }

                int newEffMax = teleMgr.getEnergyService().getEffectiveMaxEnergy(player, kProfile);
                int overflow = kProfile.trimToTier(newEffMax);
                if (overflow > 0) {
                    teleMgr.getEnergyService().giveEnergyCubes(player, overflow);
                    DCMessage.sendInfo(player, "Returned &#FFFFFF" + overflow + "x Tesseract Energy Cube &#BAE6FDabove your updated capacity.");
                }
                teleMgr.getPersistence().saveNow(kProfile);
                if (itemMod.getStatAggregator() != null) {
                    itemMod.getStatAggregator().invalidate(player);
                }
                KeystoneLoreTokens.scheduleInventoryRefresh(player);

                player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.9f, 1.3f);
                DCMessage.sendGeneral(player, "Detached &#FCD34D" + removedId + " &#0CBF93from your Keystone and returned it to your inventory.");
                GemShopGuiFrame.refreshInPlace(player, menu, menu::refresh);
                return;
            }

            // 2. Click with a Keystone Scroll on cursor -> Attach / Swap
            if (hasCursorItem) {
                String scrollId = scrollReg.getScrollId(cursor);
                ScrollModel newScroll = scrollId != null ? scrollReg.getScroll(scrollId) : null;
                if (newScroll == null || newScroll.getType() != ScrollType.KEYSTONE) {
                    DCMessage.sendError(player, "Only Keystone Scrolls can be infused into Keystone sockets!");
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.8f, 0.8f);
                    return;
                }

                String newMechType = newScroll.getMechanic("type", "");
                int targetIndex = socketIdx < current.size() ? socketIdx : current.size();

                for (int i = 0; i < current.size(); i++) {
                    String existingId = current.get(i);
                    if (existingId.equalsIgnoreCase(newScroll.getId())) {
                        DCMessage.sendWarning(player, "Your Keystone already has " + newScroll.getName() + " &#FDE047infused!");
                        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.8f, 0.8f);
                        return;
                    }
                    if (i != targetIndex) {
                        ScrollModel existingModel = scrollReg.getScroll(existingId);
                        String oldMechType = existingModel != null ? existingModel.getMechanic("type", "") : "";
                        if (!newMechType.isEmpty() && newMechType.equalsIgnoreCase(oldMechType)) {
                            DCMessage.sendError(player, "Your Keystone already has a &e" + newMechType.replace("KEYSTONE_", "") + " &caugment in another socket!");
                            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.8f, 0.8f);
                            return;
                        }
                    }
                }

                if (cursor.getAmount() > 1) {
                    cursor.setAmount(cursor.getAmount() - 1);
                    event.getView().setCursor(cursor);
                } else {
                    event.getView().setCursor(null);
                }

                String replacedId = null;
                if (targetIndex < current.size()) {
                    replacedId = current.set(targetIndex, newScroll.getId());
                } else {
                    current.add(newScroll.getId());
                }

                KeystoneDetector.writeSocketedScrolls(equipped, current);
                pp.setEquipment("keystone", equipped);
                profileMgr.saveProfile(player);

                if (replacedId != null) {
                    ItemStack oldScrollItem = scrollReg.createScrollItem(replacedId, 1);
                    if (oldScrollItem != null) {
                        player.getInventory().addItem(oldScrollItem).values().forEach(drop ->
                                player.getWorld().dropItemNaturally(player.getLocation(), drop));
                        DCMessage.sendInfo(player, "Previous infusion &#FCD34D" + replacedId + " &#BAE6FDwas returned to your inventory.");
                    }
                }

                int newEffMax = teleMgr.getEnergyService().getEffectiveMaxEnergy(player, kProfile);
                int overflow = kProfile.trimToTier(newEffMax);
                if (overflow > 0) {
                    teleMgr.getEnergyService().giveEnergyCubes(player, overflow);
                }
                teleMgr.getPersistence().saveNow(kProfile);
                if (itemMod.getStatAggregator() != null) {
                    itemMod.getStatAggregator().invalidate(player);
                }
                KeystoneLoreTokens.scheduleInventoryRefresh(player);

                player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.9f, 1.4f);
                DCMessage.sendGeneral(player, "Infused " + newScroll.getName() + " &#0CBF93into Keystone Socket #" + (targetIndex + 1) + "!");
                GemShopGuiFrame.refreshInPlace(player, menu, menu::refresh);
            }
        }
    }
}
