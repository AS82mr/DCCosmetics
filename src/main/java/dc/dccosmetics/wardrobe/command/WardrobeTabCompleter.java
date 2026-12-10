package dc.dccosmetics.wardrobe.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class WardrobeTabCompleter implements TabCompleter {

    private final List<String> adminCommands = Arrays.asList("wand", "setup", "setspawn", "setnpc", "setexit", "setsaferoom", "reload", "refresh", "admin", "studio");
    private final List<String> studioSubs = Arrays.asList("gui", "nudge", "presetsave", "presetload", "presetdel", "copy", "paste", "cam", "category", "setcam", "preview", "exitpreview", "set", "setui", "uicont", "autosetup", "uiflip", "uipreview", "uiset", "uisave", "save", "reload", "chatpanel");
    private final List<String> studioCategories = Arrays.asList("overview", "head", "chest", "leggings", "boots", "teleport");
    private final List<String> studioContainers = Arrays.asList("top", "list", "det", "hint");
    private final List<String> studioParams = Arrays.asList("x", "y", "z", "yaw", "pitch", "scale", "forward", "right");
    private final List<String> studioUiParams = Arrays.asList("uix", "uiy", "uiz", "uiyaw", "uipitch", "uiwidth");

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("dccosmetics.admin")) {
            return Collections.emptyList();
        }
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            StringUtil.copyPartialMatches(args[0], adminCommands, completions);
        } else if (args[0].equalsIgnoreCase("studio")) {
            if (args.length == 2) {
                StringUtil.copyPartialMatches(args[1], studioSubs, completions);
            } else if (args.length == 3) {
                String sub = args[1].toLowerCase();
                if (sub.equals("cam") || sub.equals("category") || sub.equals("setcam") || sub.equals("preview")
                        || sub.equals("setui") || sub.equals("uicenter") || sub.equals("uiflip")) {
                    StringUtil.copyPartialMatches(args[2], studioCategories, completions);
                } else if (sub.equals("autosetup")) {
                    List<String> autoOpts = new ArrayList<>(studioCategories);
                    autoOpts.add("all");
                    StringUtil.copyPartialMatches(args[2], autoOpts, completions);
                } else if (sub.equals("uicont")) {
                    StringUtil.copyPartialMatches(args[2], studioContainers, completions);
                } else if (sub.equals("copy")) {
                    StringUtil.copyPartialMatches(args[2], Arrays.asList("panel", "angle"), completions);
                } else if (sub.equals("paste")) {
                    StringUtil.copyPartialMatches(args[2], Arrays.asList("rel", "exact", "mirror", "angle", "all"), completions);
                } else if (sub.equals("presetload") || sub.equals("presetdel")) {
                    var mgr = dc.dccosmetics.DCCosmetics.getInstance().getWardrobeManager();
                    if (mgr != null && mgr.getPresetManager() != null) {
                        List<String> ids = new ArrayList<>();
                        for (var p : mgr.getPresetManager().listPresets()) {
                            ids.add(p.id);
                        }
                        StringUtil.copyPartialMatches(args[2], ids, completions);
                    }
                } else if (sub.equals("uipreview")) {
                    List<String> previewOpts = new ArrayList<>(studioCategories);
                    previewOpts.add("off");
                    StringUtil.copyPartialMatches(args[2], previewOpts, completions);
                } else if (sub.equals("set")) {
                    StringUtil.copyPartialMatches(args[2], studioParams, completions);
                } else if (sub.equals("uiset")) {
                    StringUtil.copyPartialMatches(args[2], studioUiParams, completions);
                } else if (sub.equals("angle")) {
                    StringUtil.copyPartialMatches(args[2], Arrays.asList("full-body", "head", "chest", "waist", "boots"), completions);
                } else if (sub.equals("panel")) {
                    StringUtil.copyPartialMatches(args[2], Arrays.asList("left", "modular", "info", "keybind"), completions);
                }
            } else if (args.length == 4) {
                String sub = args[1].toLowerCase();
                if (sub.equals("setui") || sub.equals("uiflip")) {
                    StringUtil.copyPartialMatches(args[3], studioContainers, completions);
                }
            }
        }

        Collections.sort(completions);
        return completions;
    }
}
