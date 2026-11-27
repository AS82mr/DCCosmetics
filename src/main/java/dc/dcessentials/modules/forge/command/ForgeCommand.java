package dc.dcessentials.modules.forge.command;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.forge.ForgeManager;
import dc.dcessentials.modules.forge.ForgeSlotState;
import dc.dcessentials.modules.forge.PlayerForgeProfile;
import dc.dcessentials.modules.forge.model.ForgeCategory;
import dc.dcessentials.modules.forge.model.ForgeRecipe;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Player and admin command handler for The Tech Forge (/forge).
 */
public class ForgeCommand implements CommandExecutor, TabCompleter {

    private final ForgeManager forgeManager;

    public ForgeCommand(ForgeManager forgeManager) {
        this.forgeManager = forgeManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                DCMessage.sendError(sender, "Console usage: /forge status <player> | /forge bays <player> <3-5> | /forge reload");
                return true;
            }
            forgeManager.openGui(player, ForgeCategory.BAYS);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "keystones", "keystone" -> {
                if (!(sender instanceof Player p)) return true;
                forgeManager.openGui(p, ForgeCategory.KEYSTONES);
                return true;
            }
            case "infusions", "infusion", "sockets", "socket" -> {
                if (!(sender instanceof Player p)) return true;
                forgeManager.openGui(p, ForgeCategory.INFUSION);
                return true;
            }
            case "gear", "relics" -> {
                if (!(sender instanceof Player p)) return true;
                forgeManager.openGui(p, ForgeCategory.GEAR);
                return true;
            }
            case "salvage" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Run /forge salvage in-game while holding a DCE item or Scroll.");
                    return true;
                }
                boolean confirmed = args.length >= 2 && args[1].equalsIgnoreCase("confirm");
                int held = p.getInventory().getHeldItemSlot();
                forgeManager.salvageInventorySlot(p, held, confirmed);
                return true;
            }
            case "status" -> {
                Player target;
                if (args.length >= 2) {
                    if (!sender.hasPermission("dcessentials.admin")) {
                        DCMessage.sendError(sender, "No permission to inspect another player's Forge status.");
                        return true;
                    }
                    target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) {
                        DCMessage.sendError(sender, "Player not online: &f" + args[1]);
                        return true;
                    }
                } else if (sender instanceof Player p) {
                    target = p;
                } else {
                    DCMessage.sendError(sender, "Specify a player: /forge status <player>");
                    return true;
                }

                PlayerForgeProfile prof = forgeManager.getProfile(target);
                DCMessage.sendInfo(sender, "&f" + target.getName() + "&#BAE6FD Tech Forge (&f"
                        + prof.getUnlockedBays() + "/" + PlayerForgeProfile.MAX_BAYS + "&#BAE6FD Bays, &f"
                        + prof.getTotalForged() + " &#BAE6FDForged):");
                for (int i = 0; i < prof.getUnlockedBays(); i++) {
                    ForgeSlotState bay = prof.getBay(i);
                    bay.tickCompletion();
                    if (bay.getStatus() == ForgeSlotState.Status.IDLE) {
                        sender.sendMessage(ColorUtil.colorize("  &8• &7Bay #" + (i + 1) + ": &8Idle"));
                    } else {
                        ForgeRecipe rec = forgeManager.getRecipe(bay.getRecipeId());
                        String rName = rec != null ? rec.getName() : bay.getRecipeId();
                        String st = bay.getStatus() == ForgeSlotState.Status.READY
                                ? "&#10B981READY TO CLAIM"
                                : ("&#FDE047" + ForgeSlotState.formatDuration(bay.getRemainingMillis()) + " left");
                        sender.sendMessage(ColorUtil.colorize("  &8• &7Bay #" + (i + 1) + ": &f" + rName + " &8[" + st + "&8]"));
                    }
                }
                return true;
            }
            case "bays" -> {
                if (!sender.hasPermission("dcessentials.admin")) {
                    DCMessage.sendError(sender, "Admin permission required.");
                    return true;
                }
                if (args.length < 3) {
                    DCMessage.sendHelp(sender, "Usage: /forge bays <player> <3-5>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    DCMessage.sendError(sender, "Player must be online: &f" + args[1]);
                    return true;
                }
                int count;
                try {
                    count = Integer.parseInt(args[2]);
                } catch (NumberFormatException e) {
                    DCMessage.sendError(sender, "Invalid bay count: &f" + args[2]);
                    return true;
                }
                int clamped = Math.max(PlayerForgeProfile.DEFAULT_BAYS, Math.min(PlayerForgeProfile.MAX_BAYS, count));
                PlayerForgeProfile prof = forgeManager.getProfile(target);
                prof.setUnlockedBays(clamped);
                if (DCCosmetics.getInstance().getDatabaseManager() != null) {
                    DCCosmetics.getInstance().getDatabaseManager().saveForgeProfile(prof, false);
                }
                DCMessage.sendGeneral(sender, "Set &f" + target.getName() + "&#0CBF93's Forge bays to &f" + clamped + "/5&#0CBF93.");
                return true;
            }
            case "reload" -> {
                if (!sender.hasPermission("dcessentials.admin")) {
                    DCMessage.sendError(sender, "Admin permission required.");
                    return true;
                }
                forgeManager.reload();
                DCMessage.sendGeneral(sender, "Reloaded Tech Forge recipes (&f" + forgeManager.getRecipes().size() + "&#0CBF93 recipes).");
                return true;
            }
            default -> {
                DCMessage.sendHelp(sender, "Commands: &f/forge&7, &f/forge salvage&7, &f/forge status&7, &f/forge keystones&7, &f/forge infusions&7, &f/forge gear");
                return true;
            }
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(Arrays.asList("salvage", "status", "keystones", "infusions", "gear"));
            if (sender.hasPermission("dcessentials.admin")) {
                subs.add("bays");
                subs.add("reload");
            }
            String pref = args[0].toLowerCase(Locale.ROOT);
            subs.removeIf(s -> !s.startsWith(pref));
            return subs;
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("status") || args[0].equalsIgnoreCase("bays"))
                && sender.hasPermission("dcessentials.admin")) {
            List<String> names = new ArrayList<>();
            String pref = args[1].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(pref)) {
                    names.add(p.getName());
                }
            }
            return names;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("bays") && sender.hasPermission("dcessentials.admin")) {
            return Arrays.asList("3", "4", "5");
        }
        return java.util.Collections.emptyList();
    }
}
