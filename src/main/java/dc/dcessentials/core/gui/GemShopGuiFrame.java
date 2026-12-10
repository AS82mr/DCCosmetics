package dc.dcessentials.core.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.util.ColorUtil;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Code-enforced GemShop {@code mygui:gui_menu} spatial contract (54 slots).
 * Guarantees clean {@code AIR} cutouts across the 6x4 interior canvas,
 * tooltip-hidden purple/black bezels, and at most ONE active {@code LIME} sidebar indicator.
 */
public final class GemShopGuiFrame {

    public record BackDestination(String label, Supplier<Inventory> opener) {}

    private static final Map<UUID, Deque<BackDestination>> NAV_STACK = new ConcurrentHashMap<>();
    private static final Set<UUID> TRANSITIONING = ConcurrentHashMap.newKeySet();

    public static final int SIZE = 54;
    public static final int HUB_SLOT = 0;
    public static final int SIDEBAR_UP_SLOT = 8;
    public static final int SIDEBAR_DOWN_SLOT = 53;
    public static final int TELEMETRY_SLOT = 45;
    public static final int BACK_SLOT = 46;
    public static final int BOTTOM_PREV_PAGE_SLOT = 48;
    public static final int BOTTOM_CENTER_SLOT = 49;
    public static final int BOTTOM_NEXT_PAGE_SLOT = 50;
    public static final int ADMIN_SLOT = 51;

    public static final NamespacedKey NO_TOOLTIP_REWRITE_KEY = new NamespacedKey("dcessentials", "no_tooltip_rewrite");

    public static final int[] SIDEBAR_SLOTS = {17, 26, 35, 44};
    public static final int[] SIDEBAR_INDICATOR_SLOTS = {16, 25, 34, 43};
    public static final int[] LEFT_RAIL_SLOTS = {9, 18, 27, 36};

    public static final int[] CANVAS_ROW_1 = {10, 11, 12, 13, 14, 15};
    public static final int[] CANVAS_ROW_2 = {19, 20, 21, 22, 23, 24};
    public static final int[] CANVAS_ROW_3 = {28, 29, 30, 31, 32, 33};
    public static final int[] CANVAS_ROW_4 = {37, 38, 39, 40, 41, 42};

    public static final int[] CANVAS_SLOTS = {
            10, 11, 12, 13, 14, 15,
            19, 20, 21, 22, 23, 24,
            28, 29, 30, 31, 32, 33,
            37, 38, 39, 40, 41, 42
    };

    private GemShopGuiFrame() {}

    /**
     * Resolves the canonical GemShop custom plate title using PlaceholderAPI when active,
     * falling back cleanly to a sleek non-resourcepack title if glyphs are unavailable.
     */
    public static String resolveTitle(Player viewer, String hubName, String sectionName, String sectionHex) {
        String safeHub = hubName != null ? hubName : "Dragoncote";
        String safeSec = sectionName != null ? sectionName.trim() : "";
        String safeHex = (sectionHex != null && !sectionHex.isBlank()) ? sectionHex : "&#38BDF8";
        String titleBody = safeSec.isEmpty()
                ? ("&#84E2CD&l" + safeHub)
                : ("&#84E2CD&l" + safeHub + " &#DFE6E9&l| " + safeHex + "&l" + safeSec);
        String raw = "&f%img_offset_-48%%img_gui_menu%%img_offset_-161%" + titleBody;

        if (viewer != null && Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                String parsed = PlaceholderAPI.setPlaceholders(viewer, raw);
                if (parsed != null && !parsed.contains("%img_")) {
                    return ColorUtil.colorize(parsed);
                }
            } catch (Throwable ignored) {}
        }
        return ColorUtil.colorize(safeSec.isEmpty()
                ? ("&#1E293B&l" + safeHub)
                : ("&#1E293B&l" + safeHub + " &8| " + safeHex + "&l" + safeSec));
    }

    /**
     * Applies the canonical GemShop frame across all 54 slots:
     * - 6x4 interior canvas slots set to AIR (null)
     * - Top (1..8) & bottom (46..53) rails set to tooltip-hidden PURPLE panes
     * - Left rail (9, 18, 27, 36) BLACK panes & right divider (16, 25, 34, 43) GRAY panes
     * - Single active LIME indicator directly left of {@code activeSidebarIndex} (0..3)
     * - Optional Row-1 horizontal sub-tab LIME indicator at slot 9 and slot (1 + activeTopSubTabCol)
     */
    public static void applyChrome(Inventory inv, int activeSidebarIndex, int activeTopSubTabCol) {
        if (inv == null || inv.getSize() < SIZE) return;

        ItemStack purple = createPane(Material.PURPLE_STAINED_GLASS_PANE);
        ItemStack black = createPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack gray = createPane(Material.GRAY_STAINED_GLASS_PANE);
        ItemStack lime = createPane(Material.LIME_STAINED_GLASS_PANE);

        for (int s : CANVAS_SLOTS) {
            inv.setItem(s, null);
        }

        inv.setItem(HUB_SLOT, null);
        for (int s = 1; s <= 8; s++) {
            inv.setItem(s, purple);
        }

        inv.setItem(TELEMETRY_SLOT, null);
        for (int s = 46; s <= 53; s++) {
            inv.setItem(s, purple);
        }

        for (int s : LEFT_RAIL_SLOTS) {
            inv.setItem(s, black);
        }
        for (int s : SIDEBAR_INDICATOR_SLOTS) {
            inv.setItem(s, gray);
        }
        for (int s : SIDEBAR_SLOTS) {
            inv.setItem(s, null);
        }

        if (activeTopSubTabCol >= 0 && activeTopSubTabCol < 6) {
            inv.setItem(9, lime);
            inv.setItem(1 + activeTopSubTabCol, lime);
        }

        if (activeSidebarIndex >= 0 && activeSidebarIndex < SIDEBAR_INDICATOR_SLOTS.length) {
            inv.setItem(SIDEBAR_INDICATOR_SLOTS[activeSidebarIndex], lime);
        }
    }

    /**
     * Opens the next inventory cleanly on the next tick without calling closeInventory(),
     * escaping Paper's handleContainerClick suppression and avoiding client cursor resets.
     */
    public static void transition(Player player, Inventory nextInventory) {
        if (player == null || nextInventory == null || !player.isOnline()) return;
        Runnable doOpen = () -> {
            if (!player.isOnline()) return;
            UUID uid = player.getUniqueId();
            TRANSITIONING.add(uid);
            try {
                player.openInventory(nextInventory);
            } finally {
                TRANSITIONING.remove(uid);
            }
        };
        DCCosmetics plugin = DCCosmetics.getInstance();
        if (plugin != null && plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, doOpen);
        } else {
            doOpen.run();
        }
    }

    public static void navigate(Player player, String parentLabel, Supplier<Inventory> parentOpener, Inventory nextInventory) {
        pushBack(player, parentLabel, parentOpener);
        transition(player, nextInventory);
    }

    public static void pushBack(Player player, String parentLabel, Supplier<Inventory> parentOpener) {
        if (player == null || parentLabel == null || parentOpener == null) return;
        Deque<BackDestination> stack = NAV_STACK.computeIfAbsent(player.getUniqueId(), k -> new ArrayDeque<>());
        BackDestination top = stack.peek();
        if (top != null && top.label().equalsIgnoreCase(parentLabel)) {
            stack.pop();
        }
        while (stack.size() >= 8) {
            stack.removeLast();
        }
        stack.push(new BackDestination(parentLabel, parentOpener));
    }

    /**
     * Captures the currently open parent GUI onto the Back stack when opening another menu,
     * or clears history if opened directly from chat with no parent GUI.
     */
    public static void captureOpenParent(Player player) {
        if (player == null) return;
        var view = player.getOpenInventory();
        Inventory top = view != null ? view.getTopInventory() : null;
        InventoryHolder holder = top != null ? top.getHolder() : null;
        if (holder instanceof dc.dccosmetics.gui.ProfileGUI prof) {
            OfflinePlayer tgt = prof.getTarget();
            pushBack(player, "Profile", () -> new dc.dccosmetics.gui.ProfileGUI(player, tgt).getInventory());
        } else if (holder instanceof dc.dcessentials.modules.rng.gui.RngGUI rng) {
            String cat = rng.getCategoryId();
            pushBack(player, "RNG", () -> new dc.dcessentials.modules.rng.gui.RngGUI(player, cat, 0).getInventory());
        } else if (holder instanceof dc.dcessentials.modules.pity.gui.PityGUI pity) {
            String tr = pity.getSelectedTrackId();
            pushBack(player, "Pity", () -> new dc.dcessentials.modules.pity.gui.PityGUI(player, tr).getInventory());
        } else if (holder instanceof dc.dcessentials.modules.teleportation.gui.KeystoneMenu) {
            pushBack(player, "Keystone", () -> new dc.dcessentials.modules.teleportation.gui.KeystoneMenu(player).getInventory());
        } else if (holder instanceof dc.dcessentials.modules.clearance.gui.ClearanceGUI cl) {
            Player tgt = cl.getTarget();
            pushBack(player, "Clearance", () -> new dc.dcessentials.modules.clearance.gui.ClearanceGUI(player, tgt, 0, null).getInventory());
        } else if (holder instanceof dc.dcessentials.modules.guilds.GuildHubGUI) {
            pushBack(player, "Guild", () -> new dc.dcessentials.modules.guilds.GuildHubGUI(player, 0).getInventory());
        } else if (holder instanceof dc.dcessentials.modules.randomscripts.gui.CasinoConciergeGUI concierge) {
            int tab = concierge.getActiveTab();
            var svc = concierge.getService();
            var venue = concierge.getVenue();
            String label = venue == dc.dcessentials.modules.randomscripts.CasinoVipService.ConciergeVenue.CLUB ? "VIP Club" : "VIP Lounge";
            pushBack(player, label, () -> new dc.dcessentials.modules.randomscripts.gui.CasinoConciergeGUI(svc, player, venue, tab).getInventory());
        } else if (holder == null && top != null
                && top.getType() == org.bukkit.event.inventory.InventoryType.CHEST
                && view.getTitle() != null && view.getTitle().contains("Claims")) {
            pushBack(player, "Claims", () -> {
                player.performCommand("claim");
                return null;
            });
        } else if (!(holder instanceof DceGui)) {
            resetHistory(player);
        }
    }

    public static void resetHistory(Player player) {
        if (player != null) {
            NAV_STACK.remove(player.getUniqueId());
            TRANSITIONING.remove(player.getUniqueId());
        }
    }

    public static void onInventoryClose(Player player) {
        if (player == null) return;
        UUID uid = player.getUniqueId();
        if (!TRANSITIONING.contains(uid)) {
            NAV_STACK.remove(uid);
        }
    }

    public static boolean hasBack(Player player) {
        if (player == null) return false;
        Deque<BackDestination> stack = NAV_STACK.get(player.getUniqueId());
        return stack != null && !stack.isEmpty();
    }

    public static ItemStack createBackButton(Player player) {
        Deque<BackDestination> stack = player != null ? NAV_STACK.get(player.getUniqueId()) : null;
        BackDestination top = (stack != null) ? stack.peek() : null;
        if (top != null) {
            return HeadUtil.createBackButton(
                    "&#FBBF24&l« Back to " + top.label(),
                    List.of(" ", "&7┃ Return to the previous " + top.label() + " menu.")
            );
        }
        return HeadUtil.createBackButton(
                "&#FBBF24&l« Main Menu",
                List.of(" ", "&7┃ Return to the Main Menu (/menu).")
        );
    }

    public static void goBack(Player player) {
        if (player == null || !player.isOnline()) return;
        Deque<BackDestination> stack = NAV_STACK.get(player.getUniqueId());
        BackDestination dest = (stack != null) ? stack.poll() : null;
        if (dest != null && dest.opener() != null) {
            Inventory inv = dest.opener().get();
            if (inv != null) {
                transition(player, inv);
                return;
            }
            // Opener handled its own command-based menu (e.g. /claim)
            return;
        }
        player.performCommand("menu");
    }

    /**
     * Re-renders and syncs an open GUI on the next server tick after Paper finishes
     * container-click remote update suppression, preventing non-clicked slots from staying stale.
     */
    public static void refreshInPlace(Player player, InventoryHolder expectedHolder, Runnable renderAction) {
        if (player == null || expectedHolder == null || renderAction == null) return;
        DCCosmetics plugin = DCCosmetics.getInstance();
        if (plugin != null && plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (player.getOpenInventory().getTopInventory().getHolder() != expectedHolder) return;
                renderAction.run();
                player.updateInventory();
            });
        } else {
            renderAction.run();
            player.updateInventory();
        }
    }

    public static ItemStack createPane(Material mat) {
        ItemStack item = new ItemStack(mat != null ? mat : Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            meta.setHideTooltip(true);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static ItemStack createHead(String base64, String displayName, List<String> lore, boolean glint) {
        ItemStack head = (base64 != null && !base64.isBlank())
                ? HeadUtil.getCustomHead(base64)
                : new ItemStack(Material.PLAYER_HEAD);
        return applyMeta(head, displayName, lore, glint);
    }

    public static ItemStack createPlayerHead(OfflinePlayer target, String displayName, List<String> lore) {
        if (target == null || dc.dcessentials.modules.diagnostics.SandboxContext.isSandboxUuid(target.getUniqueId())) {
            return createHead(GuiHeadCatalog.HUB_CUBE, displayName, lore, false);
        }
        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        if (meta != null) {
            meta.setOwningPlayer(target);
            if (displayName != null) {
                meta.displayName(ColorUtil.toItemComponent(displayName));
            }
            if (lore != null && !lore.isEmpty()) {
                meta.lore(ColorUtil.toItemLore(lore));
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            skull.setItemMeta(meta);
        }
        return skull;
    }

    public static ItemStack createSimpleItem(Material mat, String displayName, List<String> lore, boolean glint) {
        ItemStack item = new ItemStack(mat != null ? mat : Material.STONE);
        return applyMeta(item, displayName, lore, glint);
    }

    public static ItemStack applyMeta(ItemStack item, String displayName, List<String> lore, boolean glint) {
        if (item == null) return null;
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (displayName != null) {
                meta.displayName(ColorUtil.toItemComponent(displayName));
            }
            if (lore != null && !lore.isEmpty()) {
                meta.lore(ColorUtil.toItemLore(lore));
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            markNoTooltipRewrite(meta);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static void markNoTooltipRewrite(ItemMeta meta) {
        if (meta != null) {
            meta.getPersistentDataContainer().set(NO_TOOLTIP_REWRITE_KEY, PersistentDataType.BYTE, (byte) 1);
        }
    }

    public static boolean shouldSkipTooltipRewrite(ItemMeta meta) {
        return meta != null && meta.getPersistentDataContainer().has(NO_TOOLTIP_REWRITE_KEY, PersistentDataType.BYTE);
    }
}
