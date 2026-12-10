package dc.dcessentials.modules.vaults;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.util.DCMessage;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Authoritative Storage Vault Capacity, Command Interceptor, and Upgrade Service.
 * Hard cap (default 24) with GemShop fallback ONLY on Clearance milestones (never on EI Vouchers).
 */
public class VaultService implements Listener, CommandExecutor, TabCompleter {

    public static final int DEFAULT_MAX_CAP = 24;
    public static final int DEFAULT_MILESTONE_GEM_FALLBACK = 75;

    public enum GrantOutcome {
        UNLOCKED_NEXT,
        MILESTONE_GEM_FALLBACK,
        VOUCHER_AT_CAP_REJECTED,
        ERROR
    }

    public record GrantResult(GrantOutcome outcome, int previousCount, int newCount, int gemsAwarded) {}

    private final DCCosmetics plugin;
    private volatile int maxCap = DEFAULT_MAX_CAP;
    private volatile int milestoneGemFallback = DEFAULT_MILESTONE_GEM_FALLBACK;

    public VaultService(DCCosmetics plugin) {
        this.plugin = plugin;
        loadConfig();
    }

    public void loadConfig() {
        this.maxCap = Math.max(1, plugin.getConfig().getInt("vaults.max-cap", DEFAULT_MAX_CAP));
        this.milestoneGemFallback = Math.max(0, plugin.getConfig().getInt("vaults.milestone-gem-fallback", DEFAULT_MILESTONE_GEM_FALLBACK));
    }

    public int getMaxCap() {
        return maxCap;
    }

    public int getMilestoneGemFallback() {
        return milestoneGemFallback;
    }

    public int getUnlockedVaultCount(Player player) {
        if (player == null) return 0;
        int limit = Math.max(99, maxCap);
        for (int i = limit; i >= 1; i--) {
            if (player.hasPermission("playervaults.amount." + i)) {
                return Math.min(maxCap, i);
            }
        }
        return 0;
    }

    public int getUnlockedVaultCountOffline(OfflinePlayer target) {
        if (target == null) return 0;
        if (target.getPlayer() != null) {
            return getUnlockedVaultCount(target.getPlayer());
        }
        UUID uuid = target.getUniqueId();
        try {
            Class<?> lpProviderClass = Class.forName("net.luckperms.api.LuckPermsProvider");
            Object lp = lpProviderClass.getMethod("get").invoke(null);
            Object userMgr = lp.getClass().getMethod("getUserManager").invoke(lp);
            Object user = userMgr.getClass().getMethod("getUser", UUID.class).invoke(userMgr, uuid);
            if (user == null) {
                Object futureObj = userMgr.getClass().getMethod("loadUser", UUID.class).invoke(userMgr, uuid);
                if (futureObj instanceof CompletableFuture<?> cf) {
                    user = cf.get(2, TimeUnit.SECONDS);
                }
            }
            if (user != null) {
                Object cachedData = user.getClass().getMethod("getCachedData").invoke(user);
                Object permData = cachedData.getClass().getMethod("getPermissionData").invoke(cachedData);
                Method checkPerm = permData.getClass().getMethod("checkPermission", String.class);
                int limit = Math.max(99, maxCap);
                for (int i = limit; i >= 1; i--) {
                    Object tristate = checkPerm.invoke(permData, "playervaults.amount." + i);
                    boolean val = (boolean) tristate.getClass().getMethod("asBoolean").invoke(tristate);
                    if (val) {
                        return Math.min(maxCap, i);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    public boolean isVaultUnlocked(Player player, int vaultNumber) {
        if (player == null || vaultNumber < 1 || vaultNumber > maxCap) return false;
        return getUnlockedVaultCount(player) >= vaultNumber;
    }

    public boolean isAtCap(Player player) {
        return getUnlockedVaultCount(player) >= maxCap;
    }

    /**
     * Grants +1 Storage Vault slot up to maxCap.
     * - If fromMilestone == true and already at cap: awards GemShop fallback (default 75 Gems).
     * - If fromMilestone == false (EI Voucher) and already at cap: rejects with Error, never awards Gems.
     */
    public GrantResult grantNextVault(CommandSender sender, OfflinePlayer target, boolean fromMilestone) {
        if (target == null || target.getName() == null || target.getName().isBlank()) {
            return new GrantResult(GrantOutcome.ERROR, 0, 0, 0);
        }

        String targetName = target.getName();
        int current = getUnlockedVaultCountOffline(target);
        if (current >= maxCap) {
            if (fromMilestone) {
                if (milestoneGemFallback > 0) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                            "gem give " + targetName + " " + milestoneGemFallback);
                }
                if (target.getPlayer() != null && target.getPlayer().isOnline()) {
                    Player online = target.getPlayer();
                    DCMessage.sendGeneral(online, "Your Storage Vaults are at maximum capacity (&#FFFFFF"
                            + maxCap + "/" + maxCap + "&#0CBF93)! Awarded &#A855F7+"
                            + milestoneGemFallback + " Gems &#0CBF93instead!");
                    online.playSound(online.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.3f);
                }
                return new GrantResult(GrantOutcome.MILESTONE_GEM_FALLBACK, current, current, milestoneGemFallback);
            } else {
                if (target.getPlayer() != null && target.getPlayer().isOnline()) {
                    Player online = target.getPlayer();
                    DCMessage.sendError(online, "You already have the maximum possible &#FFFFFF"
                            + maxCap + " &#FCA5A5Storage Vaults unlocked! This voucher was not consumed.");
                    online.playSound(online.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 0.9f);
                }
                return new GrantResult(GrantOutcome.VOUCHER_AT_CAP_REJECTED, current, current, 0);
            }
        }

        int next = Math.min(maxCap, current + 1);
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                "lp user " + targetName + " permission set playervaults.amount." + next + " true");
        if (current > 0) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "lp user " + targetName + " permission unset playervaults.amount." + current);
        }

        if (target.getPlayer() != null && target.getPlayer().isOnline()) {
            Player online = target.getPlayer();
            online.recalculatePermissions();
            DCMessage.sendGeneral(online, "Unlocked &#FFFFFFStorage Vault #" + next
                    + " &#0CBF93(&#FFFFFF" + next + "/" + maxCap
                    + "&#0CBF93)! Open anytime with &#38BDF8/pv&#0CBF93.");
            online.playSound(online.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.3f);
        }

        return new GrantResult(GrantOutcome.UNLOCKED_NEXT, current, next, 0);
    }

    public void openVaultMenu(Player player) {
        if (player == null) return;
        var abyssalMgr = plugin.getAbyssalManager();
        if (abyssalMgr != null && abyssalMgr.getConfig().isBlockVaults() && abyssalMgr.isRestrictedInAbyssal(player)) {
            DCMessage.sendError(player, "Storage Vaults are sealed inside the Abyssal Dream!");
            return;
        }
        GemShopGuiFrame.captureOpenParent(player);
        GemShopGuiFrame.transition(player, new PlayerVaultMenuGUI(player, this).getInventory());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onVaultCommandPreprocess(PlayerCommandPreprocessEvent event) {
        String raw = event.getMessage();
        if (raw == null || raw.length() < 2 || raw.charAt(0) != '/') return;

        String[] parts = raw.substring(1).trim().split("\\s+");
        if (parts.length == 0 || parts[0].isEmpty()) return;

        String cmd = parts[0].toLowerCase(Locale.ROOT);
        int colon = cmd.indexOf(':');
        if (colon != -1) {
            cmd = cmd.substring(colon + 1);
        }

        boolean isVaultCmd = cmd.equals("pv")
                || cmd.equals("playervaults")
                || cmd.equals("vault")
                || cmd.equals("vaults")
                || cmd.equals("backpack")
                || cmd.equals("backpacks");
        if (!isVaultCmd) return;

        Player player = event.getPlayer();
        var abyssalMgr = plugin.getAbyssalManager();
        if (abyssalMgr != null && abyssalMgr.getConfig().isBlockVaults() && abyssalMgr.isRestrictedInAbyssal(player)) {
            event.setCancelled(true);
            DCMessage.sendError(player, "Storage Vaults are sealed inside the Abyssal Dream!");
            return;
        }
        if (parts.length == 1) {
            event.setCancelled(true);
            openVaultMenu(player);
            return;
        }

        if (parts.length == 2) {
            try {
                int num = Integer.parseInt(parts[1]);
                if (num > maxCap && !player.hasPermission("dragoncote.admin")) {
                    event.setCancelled(true);
                    DCMessage.sendError(player, "Storage Vault capacity is currently capped at &#FFFFFF"
                            + maxCap + " &#FCA5A5vaults.");
                }
            } catch (NumberFormatException ignored) {
                // Allow non-numeric arguments (e.g. /pv help) to pass through cleanly
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            DCMessage.sendError(sender, "This command can only be executed by players.");
            return true;
        }
        if (args.length >= 1) {
            try {
                int num = Integer.parseInt(args[0]);
                if (num > maxCap && !player.hasPermission("dragoncote.admin")) {
                    DCMessage.sendError(player, "Storage Vault capacity is currently capped at &#FFFFFF"
                            + maxCap + " &#FCA5A5vaults.");
                    return true;
                }
                player.performCommand("pv " + num);
                return true;
            } catch (NumberFormatException ignored) {
                // Fall through to open vault menu
            }
        }
        openVaultMenu(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender instanceof Player p) {
            int unlocked = getUnlockedVaultCount(p);
            List<String> nums = new java.util.ArrayList<>(unlocked);
            for (int i = 1; i <= unlocked; i++) {
                nums.add(String.valueOf(i));
            }
            return nums;
        }
        return Collections.emptyList();
    }
}
