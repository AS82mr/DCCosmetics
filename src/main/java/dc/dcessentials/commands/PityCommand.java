package dc.dcessentials.commands;

import dc.dcessentials.modules.pity.gui.PityAdminGUI;
import dc.dcessentials.modules.pity.gui.PityGUI;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class PityCommand implements CommandExecutor {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            dc.dcessentials.core.util.DCMessage.sendError(sender, "This command can only be executed by players.");
            return true;
        }

        if (args.length >= 1 && (args[0].equalsIgnoreCase("admin") || args[0].equalsIgnoreCase("edit"))) {
            if (player.hasPermission("dragoncote.admin") || player.hasPermission("dcessentials.admin")) {
                PityAdminGUI.open(player);
            } else {
                dc.dcessentials.core.util.DCMessage.sendError(player, "You do not have permission to edit pity tables.");
            }
            return true;
        }

        PityGUI.open(player);
        return true;
    }
}
