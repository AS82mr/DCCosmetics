package dc.dcessentials.commands;

import dc.dcessentials.modules.rng.gui.RngAdminGUI;
import dc.dcessentials.modules.rng.gui.RngGUI;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class RngCommand implements CommandExecutor {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            dc.dcessentials.core.util.DCMessage.sendError(sender, "This command can only be executed by players.");
            return true;
        }

        if (args.length >= 1 && (args[0].equalsIgnoreCase("admin") || args[0].equalsIgnoreCase("edit"))) {
            if (player.hasPermission("dragoncote.admin") || player.hasPermission("dcessentials.admin")) {
                RngAdminGUI.open(player, args.length >= 2 ? args[1] : null);
            } else {
                dc.dcessentials.core.util.DCMessage.sendError(player, "You do not have permission to edit drop tables.");
            }
            return true;
        }

        String cat = args.length >= 1 ? args[0] : "general";
        RngGUI.open(player, cat);
        return true;
    }
}
