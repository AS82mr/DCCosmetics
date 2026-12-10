package dc.dcessentials.commands;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.AdaptHook;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.DCEItem;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public class DCEssentialsCommand implements CommandExecutor {

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
            DCMessage.sendGeneral(sender, "Dragoncote Essentials &7(v2.0)");
            sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Cosmetics & Hologram Engine &8- &#0CBF93Active"));
            sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF83D Navigational Waypoint &8- &#0CBF93Active"));
            sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Temporal Keystone Matrix &8- &#0CBF93Active"));
            var fm = DCCosmetics.getInstance().getForgeManager();
            sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Tech Forge & Infusion &8- "
                    + (fm != null ? "&#0CBF93Active (" + fm.getRecipes().size() + " recipes)" : "&cDisabled")));
            sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Unified RNG Meter Engine &8- &#0CBF93Active"));
            sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Deterministic Pity Core &8- &#0CBF93Active"));
            sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8SQL Async Database Bridge &8- &#0CBF93Active"));
            sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
            return true;
        }

        String sub = args[0].toLowerCase();

        if (sub.equals("reload")) {
            if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(sender, "You do not have permission to execute this command.");
                return true;
            }
            DCCosmetics.getInstance().reloadConfigs();
            DCMessage.sendGeneral(sender, "Reloaded all configurations, master items (hierarchical), elixirs, world cycles, drop tables, NPC zones, waypoints, and pity milestones.");
            return true;
        }

        if (sub.equals("event") || sub.equals("events") || sub.equals("calendar")) {
            String[] forwardedArgs = (args.length > 1) ? java.util.Arrays.copyOfRange(args, 1, args.length) : new String[0];
            org.bukkit.command.PluginCommand cmd = DCCosmetics.getInstance().getCommand("events");
            if (cmd != null) {
                return cmd.execute(sender, label, forwardedArgs);
            }
            return true;
        }

        if (sub.equals("forge")) {
            String[] forwardedArgs = (args.length > 1) ? java.util.Arrays.copyOfRange(args, 1, args.length) : new String[0];
            var fm = DCCosmetics.getInstance().getForgeManager();
            if (fm != null) {
                return new dc.dcessentials.modules.forge.command.ForgeCommand(fm)
                        .onCommand(sender, command, "forge", forwardedArgs);
            }
            DCMessage.sendError(sender, "ForgeManager is not loaded.");
            return true;
        }

        if (sub.equals("emperor") || sub.equals("emp") || sub.equals("boss")) {
            String[] forwardedArgs = (args.length > 1) ? java.util.Arrays.copyOfRange(args, 1, args.length) : new String[0];
            var empCmd = DCCosmetics.getInstance().getEmperorCommand();
            if (empCmd != null) {
                return empCmd.onCommand(sender, command, "emperor", forwardedArgs);
            }
            DCMessage.sendError(sender, "EmperorBossManager is not loaded.");
            return true;
        }

        if (sub.equals("givexp") || sub.equals("addxp") || sub.equals("xp")) {
            if (!sender.hasPermission("dragoncote.admin")) {
                DCMessage.sendError(sender, "You do not have permission to execute this command.");
                return true;
            }
            if (args.length < 3) {
                DCMessage.sendHelp(sender, "Usage: &#FFFFFF/dce givexp <player> <amount> [skillName|all]");
                return true;
            }

            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                DCMessage.sendError(sender, "Player '" + args[1] + "' not found or offline.");
                return true;
            }

            double amount;
            try {
                amount = Double.parseDouble(args[2]);
            } catch (NumberFormatException e) {
                DCMessage.sendError(sender, "Invalid XP amount: " + args[2]);
                return true;
            }

            String skillTarget = (args.length >= 4) ? args[3] : "all";
            boolean success = AdaptHook.giveXp(target, skillTarget, amount);
            if (success) {
                DCMessage.sendGeneral(sender, "Successfully awarded &#FFFFFF" + (int) amount + " " + (skillTarget.equalsIgnoreCase("all") ? "Skills" : skillTarget) + " XP &#0CBF93directly to &#FFFFFF" + target.getName() + "&#0CBF93.");
            } else {
                DCMessage.sendError(sender, "Failed to grant XP to " + target.getName() + ". Check console logs.");
            }
            return true;
        }

        if (sub.equals("grantvault") || sub.equals("pvgrant")) {
            if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(sender, "You do not have permission to execute this command.");
                return true;
            }
            if (args.length < 3) {
                DCMessage.sendHelp(sender, "Usage: &#FFFFFF/dce grantvault <player> <milestone|voucher>");
                return true;
            }
            var vs = DCCosmetics.getInstance().getVaultService();
            if (vs == null) {
                DCMessage.sendError(sender, "VaultService is not loaded.");
                return true;
            }

            Player online = Bukkit.getPlayerExact(args[1]);
            OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayerIfCached(args[1]);
            if (target == null) {
                target = Bukkit.getOfflinePlayer(args[1]);
            }

            String mode = args[2].toLowerCase();
            if (!mode.equals("milestone") && !mode.equals("voucher")) {
                DCMessage.sendHelp(sender, "Usage: &#FFFFFF/dce grantvault <player> <milestone|voucher>");
                return true;
            }
            boolean fromMilestone = mode.equals("milestone");
            var res = vs.grantNextVault(sender, target, fromMilestone);
            switch (res.outcome()) {
                case UNLOCKED_NEXT -> DCMessage.sendGeneral(sender, "Granted &#FFFFFFStorage Vault #"
                        + res.newCount() + " &#0CBF93(&#FFFFFF" + res.newCount() + "/" + vs.getMaxCap()
                        + "&#0CBF93) to &#FFFFFF" + (target.getName() != null ? target.getName() : args[1]) + "&#0CBF93.");
                case MILESTONE_GEM_FALLBACK -> DCMessage.sendGeneral(sender, "Target &#FFFFFF"
                        + (target.getName() != null ? target.getName() : args[1])
                        + " &#0CBF93is at Storage Vault cap (" + vs.getMaxCap() + ") — awarded &#A855F7+"
                        + res.gemsAwarded() + " Gems &#0CBF93fallback.");
                case VOUCHER_AT_CAP_REJECTED -> DCMessage.sendError(sender, "Target &#FFFFFF"
                        + (target.getName() != null ? target.getName() : args[1])
                        + " &#FCA5A5is already at the " + vs.getMaxCap() + " Storage Vault cap (Voucher rejected; 0 Gems given).");
                default -> DCMessage.sendError(sender, "Failed to grant vault slot to '" + args[1] + "'.");
            }
            return true;
        }

        if (sub.equals("rngeditor")) {
            if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(sender, "You don't have permission to open the RNG Admin Editor.");
                return true;
            }
            if (!(sender instanceof Player p)) {
                DCMessage.sendError(sender, "This command can only be executed by players.");
                return true;
            }
            String catArg = args.length >= 2 ? args[1].toLowerCase(java.util.Locale.ROOT) : null;
            dc.dcessentials.modules.rng.gui.RngAdminGUI.open(p, catArg);
            return true;
        }

        if (sub.equals("pityeditor")) {
            if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(sender, "You don't have permission to open the Pity Admin Editor.");
                return true;
            }
            if (!(sender instanceof Player p)) {
                DCMessage.sendError(sender, "This command can only be executed by players.");
                return true;
            }
            dc.dcessentials.modules.pity.gui.PityAdminGUI.open(p);
            return true;
        }

        if (sub.equals("level") && args.length >= 3) {
            if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(sender, "You don't have permission to manage Clearance Levels.");
                return true;
            }
            var dcXp = DCCosmetics.getInstance().getDcXpService();
            if (dcXp == null) {
                DCMessage.sendError(sender, "Clearance Leveling service is not initialized.");
                return true;
            }
            String action = args[1].toLowerCase(java.util.Locale.ROOT);
            Player target = Bukkit.getPlayerExact(args[2]);
            if (target == null) {
                DCMessage.sendError(sender, "Player '" + args[2] + "' must be online.");
                return true;
            }
            switch (action) {
                case "sync" -> {
                    dcXp.syncPlayerWatermarks(target, false);
                    DCMessage.sendInfo(sender, "Synchronized Clearance high-watermarks for &#FFFFFF"
                            + target.getName() + " &#BAE6FD(Lv." + dcXp.getLevel(target) + ").");
                }
                case "addxp" -> {
                    if (args.length < 4) {
                        DCMessage.sendError(sender, "Usage: /dce level addxp <player> <amount>");
                        return true;
                    }
                    try {
                        int amt = Integer.parseInt(args[3]);
                        dcXp.grantRawDcXp(target, amt, "Admin Grant");
                        DCMessage.sendInfo(sender, "Granted &#38BDF8+" + amt + " " + dc.dcessentials.modules.items.util.FontImageUtil.dcLogoTag() + " &#38BDF8XP &#BAE6FDto &#FFFFFF"
                                + target.getName() + " &#BAE6FD(now Lv." + dcXp.getLevel(target) + ").");
                    } catch (NumberFormatException ex) {
                        DCMessage.sendError(sender, "Invalid XP amount: " + args[3]);
                    }
                }
                case "setlevel" -> {
                    if (args.length < 4) {
                        DCMessage.sendError(sender, "Usage: /dce level setlevel <player> <level>");
                        return true;
                    }
                    try {
                        int lvl = Integer.parseInt(args[3]);
                        dcXp.setLevelAdmin(target, lvl);
                        DCMessage.sendInfo(sender, "Set &#FFFFFF" + target.getName()
                                + "&#BAE6FD's Clearance Level to &#34D399Lv." + dcXp.getLevel(target) + "&#BAE6FD.");
                    } catch (NumberFormatException ex) {
                        DCMessage.sendError(sender, "Invalid level: " + args[3]);
                    }
                }
                default -> DCMessage.sendError(sender, "Usage: /dce level <sync|addxp|setlevel> <player> [value]");
            }
            return true;
        }

        if (sub.equals("waypoint") && args.length >= 2) {
            // Forward to cosmetics waypoint command handler
            return DCCosmetics.getInstance().getCommand("cosmetics").execute(sender, label, args);
        }

        if (sub.equals("selectdrop") && args.length >= 4) {
            Player target = Bukkit.getPlayer(args[1]);
            if (target != null) {
                String cat = args[2].toLowerCase();
                String dropId = args[3].toLowerCase();
                String curSelected = DCCosmetics.getInstance().getRngManager().getSelectedDrop(target.getUniqueId(), cat);

                if (dropId.equalsIgnoreCase(curSelected) || dropId.equalsIgnoreCase("none")) {
                    // DESELECT
                    DCCosmetics.getInstance().getRngManager().setSelectedDrop(target.getUniqueId(), cat, null);
                    target.playSound(target.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 0.8f);
                    DCMessage.sendGeneral(target, "Deselected active target for category &#FFFFFF" + cat + "&#0CBF93. Your accumulated category XP remains safe in your pool!");
                } else {
                    // SELECT
                    DCCosmetics.getInstance().getRngManager().setSelectedDrop(target.getUniqueId(), cat, dropId);
                    target.playSound(target.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.4f);
                    DCMessage.sendGeneral(target, "Selected &#FFFFFF" + dropId + " &#0CBF93as active guaranteed RNG goal for category &#FFFFFF" + cat + "&#0CBF93.");
                }
            }
            return true;
        }

        if (sub.equals("items") || sub.equals("item") || sub.equals("itemstat")) {
            ItemModule mod = DCCosmetics.getInstance().getItemModule();
            if (mod == null) {
                DCMessage.sendError(sender, "ItemModule is not loaded.");
                return true;
            }

            // Subcommand: /dce items scroll give <player> <scroll_id> [amount]
            if (args.length >= 2 && args[1].equalsIgnoreCase("scroll")) {
                if (args.length >= 5 && args[2].equalsIgnoreCase("give")) {
                    if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
                        DCMessage.sendError(sender, "You do not have permission to execute this command.");
                        return true;
                    }
                    Player target = Bukkit.getPlayer(args[3]);
                    if (target == null) {
                        DCMessage.sendError(sender, "Player '" + args[3] + "' not found or offline.");
                        return true;
                    }
                    String scrollId = args[4];
                    int amount = 1;
                    if (args.length >= 6) {
                        try { amount = Integer.parseInt(args[5]); } catch (NumberFormatException ignored) {}
                    }

                    ItemStack scrollItem = mod.getScrollRegistry().createScrollItem(scrollId, amount);
                    if (scrollItem != null) {
                        target.getInventory().addItem(scrollItem).values().forEach(drop ->
                                target.getWorld().dropItemNaturally(target.getLocation(), drop));
                        DCMessage.sendGeneral(sender, "Delivered &#FFFFFF" + amount + "x " + scrollId + " &#0CBF93to &#FFFFFF" + target.getName() + "&#0CBF93.");
                    } else {
                        DCMessage.sendError(sender, "Scroll/Infusion '" + scrollId + "' not found in scrolls.yml.");
                    }
                    return true;
                } else {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/dce items scroll give <player> <scroll_id> [amount]");
                    return true;
                }
            }

            if (sender instanceof Player p) {
                mod.getItemBrowserGUI().open(p);
            } else {
                DCMessage.sendError(sender, "This command can only be executed by players.");
            }
            return true;
        }

        if (sub.equals("editor")) {
            if (sender instanceof Player p) {
                ItemModule mod = DCCosmetics.getInstance().getItemModule();
                if (mod == null) {
                    DCMessage.sendError(sender, "ItemModule is not loaded.");
                    return true;
                }

                if (args.length >= 2) {
                    DCEItem item = mod.getItemRegistry().getItem(args[1]);
                    if (item != null) {
                        mod.getItemEditorGUI().open(p, item);
                    } else {
                        DCMessage.sendError(sender, "Item '" + args[1] + "' does not exist in the DCE registry.");
                    }
                } else {
                    ItemStack hand = p.getInventory().getItemInMainHand();
                    if (mod.getItemRegistry().isDCEItem(hand)) {
                        String id = mod.getItemRegistry().getItemId(hand);
                        DCEItem item = mod.getItemRegistry().getItem(id);
                        if (item != null) {
                            mod.getItemEditorGUI().open(p, item);
                            return true;
                        }
                    }
                    mod.getItemBrowserGUI().open(p);
                }
            } else {
                DCMessage.sendError(sender, "This command can only be executed by players.");
            }
            return true;
        }

        if (sub.equals("import")) {
            if (sender instanceof Player p) {
                ItemModule mod = DCCosmetics.getInstance().getItemModule();
                if (mod != null) {
                    mod.getMassImportGUI().open(p);
                } else {
                    DCMessage.sendError(sender, "ItemModule is not loaded.");
                }
            } else {
                DCMessage.sendError(sender, "This command can only be executed by players.");
            }
            return true;
        }

        if (sub.equals("give") && args.length >= 3) {
            if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(sender, "You do not have permission to execute this command.");
                return true;
            }
            Player target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                DCMessage.sendError(sender, "Player '" + args[1] + "' not found or offline.");
                return true;
            }
            String itemId = args[2];
            int amount = 1;
            if (args.length >= 4) {
                try { amount = Integer.parseInt(args[3]); } catch (NumberFormatException ignored) {}
            }
            dc.dcessentials.modules.items.model.IngredientPurity.Grade explicitPurity = null;
            if (args.length >= 5) {
                if ("roll".equalsIgnoreCase(args[4]) || "random".equalsIgnoreCase(args[4])) {
                    explicitPurity = dc.dcessentials.modules.items.model.IngredientPurity.rollDropGrade(0.0);
                } else {
                    explicitPurity = dc.dcessentials.modules.items.model.IngredientPurity.parse(args[4]);
                }
            }

            ItemModule mod = DCCosmetics.getInstance().getItemModule();
            if (mod == null) {
                DCMessage.sendError(sender, "ItemModule is not loaded.");
                return true;
            }

            ItemStack stack = mod.getItemRegistry().createItemStack(itemId, amount, explicitPurity);
            if (stack == null) {
                // Try scroll registry as fallback
                stack = mod.getScrollRegistry().createScrollItem(itemId, amount);
            }

            if (stack != null) {
                target.getInventory().addItem(stack).values().forEach(drop ->
                        target.getWorld().dropItemNaturally(target.getLocation(), drop));
                String purityTag = explicitPurity != null ? " (" + explicitPurity.getDisplayName() + " " + explicitPurity.getPercent() + "%)" : "";
                DCMessage.sendGeneral(sender, "Delivered &#FFFFFF" + amount + "x " + itemId + purityTag + " &#0CBF93to &#FFFFFF" + target.getName() + "&#0CBF93.");
            } else {
                DCMessage.sendError(sender, "Item or scroll '" + itemId + "' not found.");
            }
            return true;
        }

        if (sub.equals("update") && args.length >= 2) {
            if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(sender, "You do not have permission to execute this command.");
                return true;
            }
            ItemModule mod = DCCosmetics.getInstance().getItemModule();
            if (mod == null) {
                DCMessage.sendError(sender, "ItemModule is not loaded.");
                return true;
            }

            DCEItem item = mod.getItemRegistry().getItem(args[1]);
            if (item == null) {
                DCMessage.sendError(sender, "Item '" + args[1] + "' does not exist.");
                return true;
            }

            item.bumpVersion();
            mod.getItemRegistry().registerItem(item);

            int updated = 0;
            for (Player p : Bukkit.getOnlinePlayers()) {
                for (ItemStack invItem : p.getInventory().getContents()) {
                    if (invItem != null && mod.getItemRegistry().isDCEItem(invItem) &&
                            mod.getItemRegistry().getItemId(invItem).equalsIgnoreCase(item.getId())) {
                        if (mod.getItemRegistry().updateItemToLatest(invItem)) {
                            updated++;
                        }
                    }
                }
            }
            DCMessage.sendGeneral(sender, "Bumped &#FFFFFF" + item.getId() + " &#0CBF93to v" + item.getVersion() + " and live-synced &#FFFFFF" + updated + " &#0CBF93items in player inventories.");
            return true;
        }

        if (sub.equals("gui")) {
            if (sender instanceof Player p) {
                p.performCommand("keystone");
            }
            return true;
        }

        if (sub.equals("inspect")) {
            if (sender instanceof Player p) {
                ItemModule mod = DCCosmetics.getInstance().getItemModule();
                if (mod != null) {
                    dc.dcessentials.modules.items.gui.ItemInspectGUI.open(p, mod.getItemRegistry(), mod.getScrollRegistry());
                } else {
                    DCMessage.sendError(p, "ItemModule is not loaded.");
                }
            } else {
                DCMessage.sendError(sender, "This command can only be executed by players.");
            }
            return true;
        }

        if (sub.equals("tester") || sub.equals("dummy")) {
            if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(sender, "You do not have permission to execute this command.");
                return true;
            }
            if (!(sender instanceof Player p)) {
                DCMessage.sendError(sender, "This command can only be executed by players.");
                return true;
            }
            ItemModule mod = DCCosmetics.getInstance().getItemModule();
            if (mod != null && mod.getStatTesterManager() != null) {
                var tester = mod.getStatTesterManager();
                String action = (args.length >= 2) ? args[1].toLowerCase() : "spawn";
                switch (action) {
                    case "clear", "remove" -> {
                        int removed = tester.clearDummies(p.getWorld());
                        DCMessage.sendGeneral(p, "Removed &#FFFFFF" + removed + " &#0CBF93combat stat testing dummies.");
                    }
                    case "chat", "toggle" -> {
                        boolean enabled = tester.toggleChatDebug(p);
                        if (enabled) {
                            DCMessage.sendGeneral(p, "Live Stat Telemetry Chat &aENABLED &#0CBF93(applies to Dummy, Mobs, The Emperor, Defense, Mining & Fishing).");
                        } else {
                            DCMessage.sendWarning(p, "Live Stat Telemetry Chat &cDISABLED&#FDE047.");
                        }
                    }
                    case "on", "enable" -> {
                        tester.setChatDebugEnabled(p, true);
                        DCMessage.sendGeneral(p, "Live Stat Telemetry Chat &aENABLED&#0CBF93.");
                    }
                    case "off", "disable" -> {
                        tester.setChatDebugEnabled(p, false);
                        DCMessage.sendWarning(p, "Live Stat Telemetry Chat &cDISABLED&#FDE047.");
                    }
                    case "stats", "sheet", "info" -> tester.printFullStatDiagnosticSheet(p);
                    case "webhook", "discord" -> {
                        if (args.length < 3) {
                            boolean active = dc.dcessentials.modules.items.tester.TesterDiscordWebhook.isEnabled();
                            DCMessage.sendGeneral(p, "Discord Webhook Telemetry: " + (active ? "&aACTIVE" : "&cNOT SET")
                                    + " &#0CBF93| Use &#38BDF8/dce tester webhook <url|test|off|status>");
                            return true;
                        }
                        String arg = args[2];
                        if (arg.equalsIgnoreCase("test")) {
                            dc.dcessentials.modules.items.tester.TesterDiscordWebhook.sendTestPing(p);
                        } else if (arg.equalsIgnoreCase("status")) {
                            boolean active = dc.dcessentials.modules.items.tester.TesterDiscordWebhook.isEnabled();
                            String url = dc.dcessentials.modules.items.tester.TesterDiscordWebhook.getConfiguredUrl();
                            String masked = url.length() > 42 ? url.substring(0, 42) + "..." : (url.isEmpty() ? "(none)" : url);
                            DCMessage.sendGeneral(p, "Discord Webhook: " + (active ? "&aENABLED" : "&cDISABLED")
                                    + " &#0CBF93| Endpoint: &f" + masked);
                        } else if (arg.equalsIgnoreCase("off") || arg.equalsIgnoreCase("clear") || arg.equalsIgnoreCase("disable")) {
                            DCCosmetics plugin = DCCosmetics.getInstance();
                            plugin.getConfig().set("tester.discord-webhook-url", "");
                            plugin.saveConfig();
                            DCMessage.sendWarning(p, "Stat Tester Discord Webhook &cCLEARED&#FDE047.");
                        } else if (dc.dcessentials.modules.items.tester.TesterDiscordWebhook.isValidWebhookUrl(arg)) {
                            DCCosmetics plugin = DCCosmetics.getInstance();
                            plugin.getConfig().set("tester.discord-webhook-enabled", true);
                            plugin.getConfig().set("tester.discord-webhook-url", arg.trim());
                            plugin.saveConfig();
                            DCMessage.sendGeneral(p, "Saved Discord Webhook URL to config.yml! Sending test embed...");
                            dc.dcessentials.modules.items.tester.TesterDiscordWebhook.sendTestPing(p);
                        } else {
                            DCMessage.sendError(p, "Invalid Discord webhook URL (must start with https://discord.com/api/webhooks/).");
                        }
                    }
                    default -> {
                        tester.spawnDummy(p.getLocation());
                        tester.setChatDebugEnabled(p, true);
                        DCMessage.sendGeneral(p, "Spawned &#FFFFFFCombat Stat Dummy &#0CBF93with &aLive Chat Telemetry ON&#0CBF93! Use &#38BDF8/dce tester chat &#0CBF93to toggle live breakdown.");
                    }
                }
            } else {
                DCMessage.sendError(p, "ItemModule or StatTesterManager is not loaded.");
            }
            return true;
        }

        if (sub.equals("unbind") || sub.equals("strip")) {
            if (sender instanceof Player p) {
                if (!p.hasPermission("dragoncote.admin") && !p.hasPermission("dcessentials.admin")) {
                    DCMessage.sendError(p, "You do not have permission to execute this command.");
                    return true;
                }
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.getType().isAir() || !hand.hasItemMeta()) {
                    DCMessage.sendError(p, "You must hold an item in your main hand.");
                    return true;
                }
                ItemMeta meta = hand.getItemMeta();
                var pdc = meta.getPersistentDataContainer();
                pdc.remove(new NamespacedKey(DCCosmetics.getInstance(), "dce_item_id"));
                pdc.remove(new NamespacedKey(DCCosmetics.getInstance(), "dce_item_version"));
                pdc.remove(new NamespacedKey(DCCosmetics.getInstance(), "dce_item_uuid"));
                pdc.remove(new NamespacedKey(DCCosmetics.getInstance(), "dce_category"));
                pdc.remove(new NamespacedKey(DCCosmetics.getInstance(), "dce_rarity"));
                hand.setItemMeta(meta);
                DCMessage.sendGeneral(p, "Successfully un-bound and stripped all DCE tags from held item.");
            } else {
                DCMessage.sendError(sender, "This command can only be executed by players.");
            }
            return true;
        }

        if (sub.equals("curator") || sub.equals("curate") || sub.equals("models")) {
            if (!(sender instanceof Player p)) {
                DCMessage.sendError(sender, "This command can only be executed by players.");
                return true;
            }
            if (!p.hasPermission("dragoncote.admin") && !p.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(p, "You do not have permission to execute this command.");
                return true;
            }
            var curator = DCCosmetics.getInstance().getCuratorManager();
            if (curator == null) {
                DCMessage.sendError(p, "Curator module is not loaded.");
                return true;
            }
            String action = args.length >= 2 ? args[1].toLowerCase() : "wand";
            switch (action) {
                case "wand" -> {
                    p.getInventory().addItem(curator.createWand());
                    DCMessage.sendGeneral(p, "Gave &#FFFFFFModel & Texture Curator Wand&#0CBF93! Right=Spawn (auto-animates), Left=+1, Shift+Right=-1, Shift+Left=Clear All, Shift+Q=▶Anim, F=★Fav, Q=✖Remove, Shift+F=GUI.");
                }
                case "scenewand", "scene", "scenes" -> {
                    p.getInventory().addItem(curator.createSceneWand());
                    DCMessage.sendGeneral(p, "Gave &#38BDF8Scenes Subgroup Lineup Wand&#0CBF93! Right-Click=Spawn ALL subgroup poses in a row, Left=+1 Scene, Shift+Right=-1 Scene, Shift+Left=Clear All.");
                }
                case "anim", "animation", "animate" -> {
                    String animSub = args.length >= 3 ? args[2].toLowerCase() : "next";
                    switch (animSub) {
                        case "next", "cycle" -> curator.cycleAnimationOnLatest(p);
                        case "list" -> curator.sendClickableAnimationList(p);
                        case "auto", "toggle" -> curator.toggleAutoAnimate(p);
                        case "stop", "static" -> curator.stopAnimationOnLatest(p);
                        case "play" -> {
                            if (args.length < 4) {
                                curator.sendClickableAnimationList(p);
                            } else {
                                curator.playNamedAnimationOnLatest(p, args[3]);
                            }
                        }
                        default -> curator.playNamedAnimationOnLatest(p, args[2]);
                    }
                }
                case "gui", "menu" -> {
                    var mode = dc.dcessentials.modules.curator.CuratorEntry.FilterMode.ALL;
                    if (args.length >= 3) {
                        if (args[2].equalsIgnoreCase("favorites") || args[2].equalsIgnoreCase("fav")) {
                            mode = dc.dcessentials.modules.curator.CuratorEntry.FilterMode.FAVORITES;
                        } else if (args[2].equalsIgnoreCase("cleanup") || args[2].equalsIgnoreCase("remove") || args[2].equalsIgnoreCase("del")) {
                            mode = dc.dcessentials.modules.curator.CuratorEntry.FilterMode.CLEANUP;
                        }
                    }
                    curator.openGui(p, mode);
                }
                case "clear" -> curator.clearPlayerPreviews(p, true);
                case "rescan" -> {
                    curator.rescanAll();
                    DCMessage.sendGeneral(p, "Rescanned ModelEngine blueprints & ItemsAdder configs and updated reports.");
                }
                case "export" -> {
                    curator.writeReports();
                    DCMessage.sendGeneral(p, "Exported reports to &#FFFFFFplugins/DCEssentials/curator/cleanup_report.md &#0CBF93& &#FFFFFFfavorites_report.md&#0CBF93.");
                }
                case "filter" -> {
                    if (args.length < 3) {
                        curator.setPlayerSourceFilter(p, curator.getPlayerSourceFilter(p).next());
                    } else {
                        String f = args[2].toLowerCase();
                        var sf = switch (f) {
                            case "meg" -> dc.dcessentials.modules.curator.CuratorEntry.SourceFilter.MEG;
                            case "furniture", "ia_furniture" -> dc.dcessentials.modules.curator.CuratorEntry.SourceFilter.IA_FURNITURE;
                            case "item", "items", "ia_item" -> dc.dcessentials.modules.curator.CuratorEntry.SourceFilter.IA_ITEM;
                            default -> dc.dcessentials.modules.curator.CuratorEntry.SourceFilter.ALL;
                        };
                        curator.setPlayerSourceFilter(p, sf);
                    }
                    DCMessage.sendGeneral(p, "Curator source filter set to &#FFFFFF" + curator.getPlayerSourceFilter(p).getLabel() + "&#0CBF93.");
                }
                case "jump" -> {
                    if (args.length < 3) {
                        DCMessage.sendHelp(p, "Usage: &#FFFFFF/dce curator jump <query>");
                        return true;
                    }
                    if (!curator.jumpByQuery(p, args[2])) {
                        DCMessage.sendError(p, "No indexed model matching '" + args[2] + "'.");
                    }
                }
                default -> DCMessage.sendHelp(p, "Usage: &#FFFFFF/dce curator [wand|gui|clear|rescan|export|filter|jump <id>]");
            }
            return true;
        }

        if (sub.equals("diag") || sub.equals("diagnostics") || sub.equals("crawler") || sub.equals("radar")) {
            return dc.dcessentials.modules.diagnostics.DiagnosticsCommand.execute(sender, args);
        }

        if (sub.equals("loot")) {
            if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(sender, "You do not have permission to access loot pools.");
                return true;
            }
            var loot = DCCosmetics.getInstance().getUnifiedLootService();
            if (loot == null) {
                DCMessage.sendError(sender, "UnifiedLootService is not loaded.");
                return true;
            }
            if (args.length < 2 || args[1].equalsIgnoreCase("pools")) {
                DCMessage.sendInfo(sender, "Centralized Loot Pools: &#FFFFFF" + String.join(", ", loot.getPools().keySet()));
                return true;
            }
            if (args[1].equalsIgnoreCase("reload")) {
                loot.reload();
                DCMessage.sendGeneral(sender, "Reloaded loot_pools.yml (&f" + loot.getPools().size() + " &#0CBF93pools).");
                return true;
            }
            if (args[1].equalsIgnoreCase("roll") && args.length >= 3) {
                Player target = args.length >= 4 ? Bukkit.getPlayerExact(args[3]) : (sender instanceof Player p ? p : null);
                if (target == null) {
                    DCMessage.sendError(sender, "Specify an online player.");
                    return true;
                }
                var rolled = loot.rollPool(args[2], target, false);
                if (rolled == null) {
                    DCMessage.sendWarning(sender, "No drop rolled for pool &#FFFFFF" + args[2] + " &#FDE047(unknown pool or chance gate).");
                } else {
                    DCMessage.sendGeneral(sender, "Rolled &#FFFFFF" + rolled.displayName() + " &#0CBF93from &#FFFFFF" + args[2] + " &#0CBF93for &#FFFFFF" + target.getName() + "&#0CBF93.");
                }
                return true;
            }
            DCMessage.sendHelp(sender, "Usage: &#FFFFFF/dce loot <pools|roll <pool> [player]|reload>");
            return true;
        }

        DCMessage.sendHelp(sender, "Usage: &#FFFFFF/dce [items|editor|import|tester|curator|give|update|unbind|emperor|loot|events|diag|status|reload]");
        return true;
    }
}
