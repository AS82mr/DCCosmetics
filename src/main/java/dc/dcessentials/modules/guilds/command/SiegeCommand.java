package dc.dcessentials.modules.guilds.command;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.guilds.GuildHubGUI;
import dc.dcessentials.modules.guilds.GuildsHook;
import dc.dcessentials.modules.guilds.model.BastionHardwareType;
import dc.dcessentials.modules.guilds.model.GuildBastion;
import dc.dcessentials.modules.guilds.service.BastionManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Unified Frontier Bastion & Guild Siege command (/siege, /bastion).
 * Includes solo Admin testing workflows (/siege testspawn [1-5], /siege start, /siege testclear).
 */
public class SiegeCommand implements CommandExecutor, TabCompleter {

    private final BastionManager manager;

    public SiegeCommand(BastionManager manager) {
        this.manager = manager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) {
                GuildHubGUI.open(p, 1);
            } else {
                sendConsoleStatus(sender);
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        boolean isAdmin = sender.hasPermission("dcessentials.admin");

        switch (sub) {
            case "status", "info" -> {
                if (sender instanceof Player p) {
                    GuildBastion b = manager.getBastionAt(p.getLocation());
                    DCMessage.sendEvent(p, "Siege State: "
                            + (manager.isSiegeOpen() ? "&#EF4444OPEN" : "&#34D399FORTIFIED")
                            + " &8| &#FDE047" + BastionManager.formatDuration(manager.getSecondsUntilNextTransition())
                            + (b != null ? " &8| Standing: &#FFFFFF" + b.getGuildName() + " (Lv." + b.getCoreLevel() + ")" : ""));
                } else {
                    sendConsoleStatus(sender);
                }
                return true;
            }
            case "radar", "bastion" -> {
                if (sender instanceof Player p) GuildHubGUI.open(p, 1);
                return true;
            }
            case "shop", "armory" -> {
                if (sender instanceof Player p) GuildHubGUI.open(p, 2);
                return true;
            }
            case "claim", "promote" -> {
                if (sender instanceof Player p) manager.promoteStandingClaimToBastion(p);
                return true;
            }
            case "upgrade" -> {
                if (sender instanceof Player p) manager.upgradeCore(p);
                return true;
            }
            case "collect", "harvest" -> {
                if (sender instanceof Player p) manager.collectExtractors(p);
                return true;
            }
            case "repaircore", "synccore" -> {
                if (sender instanceof Player p) manager.repairBastionCore(p);
                return true;
            }
            case "movecore", "relocatecore" -> {
                if (sender instanceof Player p) manager.relocateCore(p);
                return true;
            }
            case "track" -> {
                if (!(sender instanceof Player p)) return true;
                if (args.length < 2 || args[1].equalsIgnoreCase("clear")) {
                    if (DCCosmetics.getInstance().getWaypointManager() != null) {
                        DCCosmetics.getInstance().getWaypointManager().clearWaypoint(p);
                    }
                    DCMessage.sendInfo(p, "Siege Waypoint cleared.");
                    return true;
                }
                String query = String.join(" ", Arrays.copyOfRange(args, 1, args.length)).toLowerCase(Locale.ROOT);
                for (GuildBastion b : manager.getAllBastions()) {
                    if (b.getGuildName().toLowerCase(Locale.ROOT).contains(query) || b.getId().equalsIgnoreCase(query)) {
                        Location loc = b.getCoreLocation();
                        if (loc != null && DCCosmetics.getInstance().getWaypointManager() != null) {
                            DCCosmetics.getInstance().getWaypointManager().setWaypoint(p, loc, true);
                            DCMessage.sendGeneral(p, "Tracking Core: &#FFFFFF" + b.getGuildName() + "&#0CBF93!");
                        }
                        return true;
                    }
                }
                DCMessage.sendError(p, "Bastion not found: " + query);
                return true;
            }
            case "start", "open" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                long mins = 60L;
                if (args.length >= 2) {
                    try {
                        mins = Math.max(1L, Long.parseLong(args[1]));
                    } catch (NumberFormatException ignored) {}
                }
                manager.startRaidWindow(mins * 60L, true);
                DCMessage.sendGeneral(sender, "Started Admin Siege Window for &#FFFFFF" + mins + " minute(s)&#0CBF93.");
                if (sender instanceof Player admin) {
                    GuildBastion standing = manager.getBastionAt(admin.getLocation());
                    if (standing != null && !standing.isTestBastion()
                            && dc.dcessentials.modules.guilds.GuildsHook.isPlayerInBastionGuild(admin, standing.getGuildId())
                            && !manager.isAdminTestRaider(admin)) {
                        manager.setAdminTestRaider(admin, true);
                        DCMessage.sendInfo(admin, "Self-Raid Test Mode auto-enabled — your Bastion Core & turrets treat you as hostile (/siege selftest to toggle).");
                    }
                }
                return true;
            }
            case "stop", "close" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                manager.stopRaidWindow(true);
                DCMessage.sendGeneral(sender, "Stopped Siege Window and restored active Bastion structures.");
                return true;
            }
            case "selftest", "testmode", "testraid", "attackself" -> {
                if (!isAdmin || !(sender instanceof Player admin)) {
                    DCMessage.sendError(sender, "Requires dcessentials.admin in-game.");
                    return true;
                }
                boolean nowOn;
                if (args.length >= 2 && (args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("true"))) {
                    manager.setAdminTestRaider(admin, true);
                    nowOn = true;
                } else if (args.length >= 2 && (args[1].equalsIgnoreCase("off") || args[1].equalsIgnoreCase("false"))) {
                    manager.setAdminTestRaider(admin, false);
                    nowOn = false;
                } else {
                    nowOn = manager.toggleAdminTestRaider(admin);
                }
                DCMessage.sendGeneral(admin, "Admin Self-Raid Mode: " + (nowOn
                        ? "&#10B981ENABLED &#0CBF93(you can damage your own Core, defenses target you & Rebuild Shield is bypassed)"
                        : "&#94A3B8DISABLED"));
                return true;
            }
            case "clearrebuild", "clearshield", "resetrebuild", "resetshield" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                GuildBastion targetBastion = resolveTargetBastion(sender, args);
                if (targetBastion == null) {
                    DCMessage.sendError(sender, "Stand inside a Bastion or pass a Bastion ID / Guild name.");
                    return true;
                }
                manager.clearRebuildShield(targetBastion);
                DCMessage.sendGeneral(sender, "Cleared Rebuild Shield & Conquer cooldown for &#FFFFFF"
                        + targetBastion.getGuildName() + "&#0CBF93 (" + targetBastion.getId() + ").");
                return true;
            }
            case "snapshot", "savesnap" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                GuildBastion targetBastion = resolveTargetBastion(sender, args);
                if (targetBastion == null) {
                    DCMessage.sendError(sender, "Stand inside a Bastion or pass a Bastion ID / Guild name.");
                    return true;
                }
                boolean hasSchem = manager.saveBastionSnapshotNow(sender, targetBastion);
                DCMessage.sendGeneral(sender, "Captured Bastion Snapshot for &#FFFFFF"
                        + targetBastion.getGuildName() + "&#0CBF93 (" + targetBastion.getNodes().size()
                        + " hardware nodes" + (hasSchem ? " + block schematic" : " only; schematic skipped") + ").");
                return true;
            }
            case "restore", "restoresnap" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                GuildBastion targetBastion = resolveTargetBastion(sender, args);
                if (targetBastion == null) {
                    DCMessage.sendError(sender, "Stand inside a Bastion or pass a Bastion ID / Guild name.");
                    return true;
                }
                manager.restoreBastionSnapshotNow(sender, targetBastion);
                DCMessage.sendGeneral(sender, "Restored Bastion Snapshot & pre-raid hardware for &#FFFFFF"
                        + targetBastion.getGuildName() + "&#0CBF93.");
                return true;
            }
            case "cleanup", "clean", "wipeghosts", "purge" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                int radius = 64;
                if (args.length >= 2) {
                    try {
                        radius = Math.max(8, Math.min(128, Integer.parseInt(args[1])));
                    } catch (NumberFormatException ignored) {}
                }
                Player pActor = (sender instanceof Player p) ? p : null;
                var rep = manager.cleanupBastionGhosts(pActor, radius);
                DCMessage.sendGeneral(sender, "Bastion Ghost Wipe Complete: &#FFFFFF" + rep.ghostNodes()
                        + "&#0CBF93 ghost nodes, &#FFFFFF" + rep.orphanHolograms()
                        + "&#0CBF93 holos, &#FFFFFF" + rep.orphanBarriers()
                        + "&#0CBF93 barriers, &#FFFFFF" + rep.strayEntities() + "&#0CBF93 entities cleared.");
                return true;
            }
            case "testspawn" -> {
                if (!isAdmin || !(sender instanceof Player admin)) {
                    DCMessage.sendError(sender, "Requires dcessentials.admin in-game.");
                    return true;
                }
                int lvl = 3;
                if (args.length >= 2) {
                    try {
                        lvl = Math.max(1, Math.min(5, Integer.parseInt(args[1])));
                    } catch (NumberFormatException ignored) {}
                }
                GuildBastion b = manager.spawnTestBastion(admin, lvl);
                if (b != null) {
                    DCMessage.sendQuest(admin, "Spawned Solo Test Bastion &#FFFFFF" + b.getGuildName()
                            + "&#F3E8FF (with wires, extractors & turrets)!");
                    DCMessage.sendInfo(admin, "Run &#FFFFFF/siege start&#BAE6FD and switch to Survival (/gms) to raid it solo, or &#FFFFFF/siege testclear&#BAE6FD when done.");
                }
                return true;
            }
            case "testclear" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                int cleared = manager.clearTestBastions();
                DCMessage.sendGeneral(sender, "Removed &#FFFFFF" + cleared + "&#0CBF93 Test Bastion(s).");
                return true;
            }
            case "give" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                if (args.length < 3) {
                    DCMessage.sendHelp(sender, "Usage: /siege give <player> <hardware> [amount]");
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                BastionHardwareType hw = BastionHardwareType.parse(args[2]);
                if (target == null || hw == null) {
                    DCMessage.sendError(sender, "Invalid player or hardware type.");
                    return true;
                }
                int amt = hw.getBundleAmount();
                if (args.length >= 4) {
                    try {
                        amt = Math.max(1, Math.min(64, Integer.parseInt(args[3])));
                    } catch (NumberFormatException ignored) {}
                }
                ItemStack stack = manager.buildHardwareItem(hw, amt);
                target.getInventory().addItem(stack).values().forEach(d -> target.getWorld().dropItemNaturally(target.getLocation(), d));
                DCMessage.sendGeneral(sender, "Gave &#FFFFFF" + amt + "x " + hw.getShortName() + "&#0CBF93 to &#FFFFFF" + target.getName() + "&#0CBF93.");
                return true;
            }
            case "tp" -> {
                if (!isAdmin || !(sender instanceof Player admin)) {
                    DCMessage.sendError(sender, "Requires dcessentials.admin in-game.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: /siege tp <bastionId|guild>");
                    return true;
                }
                String q = args[1].toLowerCase(Locale.ROOT);
                for (GuildBastion b : manager.getAllBastions()) {
                    if (b.getId().equalsIgnoreCase(q) || b.getGuildName().toLowerCase(Locale.ROOT).contains(q)) {
                        Location loc = b.getCoreLocation();
                        if (loc != null) admin.teleport(loc.clone().add(0, 1.5, 2));
                        return true;
                    }
                }
                DCMessage.sendError(sender, "Bastion not found.");
                return true;
            }
            case "guildxp" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                if (args.length < 3) {
                    DCMessage.sendHelp(sender, "Usage: /siege guildxp <player|bastionId|guild> <amount>");
                    return true;
                }
                String[] resolved = resolveGuildIdentity(args[1]);
                if (resolved == null) {
                    DCMessage.sendError(sender, "Could not resolve an active Guild for &#FFFFFF" + args[1] + "&#FCA5A5.");
                    return true;
                }
                long amount;
                try {
                    amount = Long.parseLong(args[2]);
                } catch (NumberFormatException ex) {
                    DCMessage.sendError(sender, "Invalid XP amount: &#FFFFFF" + args[2]);
                    return true;
                }
                if (amount <= 0L) {
                    DCMessage.sendError(sender, "XP amount must be positive.");
                    return true;
                }
                amount = Math.min(amount, 10_000_000L);
                manager.addGuildXp(resolved[0], amount);
                long totalXp = manager.getGuildXp(resolved[0]);
                DCMessage.sendGeneral(sender, "Granted &#FFFFFF+" + amount + " Guild XP&#0CBF93 to &#FFFFFF"
                        + resolved[1] + " &#0CBF93(Total: &#FFFFFF" + totalXp + " XP&#0CBF93).");
                return true;
            }
            case "guildlevel" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                if (args.length < 3) {
                    DCMessage.sendHelp(sender, "Usage: /siege guildlevel <player|bastionId|guild> <1-15>");
                    return true;
                }
                String[] resolved = resolveGuildIdentity(args[1]);
                if (resolved == null) {
                    DCMessage.sendError(sender, "Could not resolve an active Guild for &#FFFFFF" + args[1] + "&#FCA5A5.");
                    return true;
                }
                int level;
                try {
                    level = Integer.parseInt(args[2]);
                } catch (NumberFormatException ex) {
                    DCMessage.sendError(sender, "Invalid level: &#FFFFFF" + args[2]);
                    return true;
                }
                if (level < 1 || level > 15) {
                    DCMessage.sendError(sender, "Guild level must be between &#FFFFFF1 &#FCA5A5and &#FFFFFF15&#FCA5A5.");
                    return true;
                }
                if (manager.adminSetGuildLevel(resolved[0], resolved[1], level)) {
                    DCMessage.sendGeneral(sender, "Set Guild &#FFFFFF" + resolved[1] + " &#0CBF93to &#FACC15Lv." + level
                            + " &#0CBF93(XP synced: &#FFFFFF" + manager.getGuildXp(resolved[0]) + "&#0CBF93).");
                } else {
                    DCMessage.sendError(sender, "Failed setting live Guild level for &#FFFFFF" + resolved[1] + "&#FCA5A5.");
                }
                return true;
            }
            case "guildreset" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: /siege guildreset <player|bastionId|guild>");
                    return true;
                }
                String[] resolved = resolveGuildIdentity(args[1]);
                if (resolved == null) {
                    DCMessage.sendError(sender, "Could not resolve an active Guild for &#FFFFFF" + args[1] + "&#FCA5A5.");
                    return true;
                }
                if (manager.adminResetGuildProgress(resolved[0], resolved[1])) {
                    DCMessage.sendGeneral(sender, "Reset Guild &#FFFFFF" + resolved[1]
                            + " &#0CBF93to &#FACC15Lv.1 (0 XP, Core Lv.1)&#0CBF93 and saved live Guild state.");
                } else {
                    DCMessage.sendError(sender, "Failed resetting Guild progress for &#FFFFFF" + resolved[1] + "&#FCA5A5.");
                }
                return true;
            }
            case "reload" -> {
                if (!isAdmin) {
                    DCMessage.sendError(sender, "No permission.");
                    return true;
                }
                manager.reload();
                DCMessage.sendGeneral(sender, "Reloaded Bastions configuration and power networks.");
                return true;
            }
            default -> {
                DCMessage.sendHelp(sender, "Usage: /" + label + " <status|claim|upgrade|collect|repaircore|movecore|shop|track|radar>");
                return true;
            }
        }
    }

    private String[] resolveGuildIdentity(String query) {
        if (query == null || query.isBlank()) return null;
        Player target = Bukkit.getPlayerExact(query);
        if (target == null) target = Bukkit.getPlayer(query);
        if (target != null) {
            GuildsHook.GuildSummary gs = GuildsHook.getGuildSummary(target);
            if (gs != null && gs.id() != null && !gs.id().isBlank()) {
                return new String[]{gs.id(), gs.name() != null && !gs.name().isBlank() ? gs.name() : gs.id()};
            }
        }
        String q = query.toLowerCase(Locale.ROOT);
        for (GuildBastion b : manager.getAllBastions()) {
            if (b.getId().equalsIgnoreCase(q)
                    || (b.getGuildId() != null && b.getGuildId().equalsIgnoreCase(q))
                    || (b.getGuildName() != null && b.getGuildName().toLowerCase(Locale.ROOT).contains(q))) {
                String gid = b.getGuildId();
                String gname = b.getGuildName() != null && !b.getGuildName().isBlank() ? b.getGuildName() : gid;
                if (gid != null && !gid.isBlank()) return new String[]{gid, gname};
            }
        }
        return GuildsHook.findGuildIdentity(query);
    }

    private GuildBastion resolveTargetBastion(CommandSender sender, String[] args) {
        if (args.length >= 2) {
            String q = args[1].toLowerCase(Locale.ROOT);
            for (GuildBastion b : manager.getAllBastions()) {
                if (b.getId().equalsIgnoreCase(q) || b.getGuildName().toLowerCase(Locale.ROOT).contains(q)) {
                    return b;
                }
            }
        }
        if (sender instanceof Player p) {
            GuildBastion at = manager.getBastionAt(p.getLocation());
            if (at != null) return at;
            return manager.getBastionForPlayer(p);
        }
        return null;
    }

    private void sendConsoleStatus(CommandSender sender) {
        sender.sendMessage("[Bastions] Active=" + manager.getAllBastions().size()
                + ", SiegeOpen=" + manager.isSiegeOpen()
                + ", NextTransition=" + BastionManager.formatDuration(manager.getSecondsUntilNextTransition()));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        boolean isAdmin = sender.hasPermission("dcessentials.admin");
        if (args.length == 1) {
            List<String> opts = new ArrayList<>(Arrays.asList("status", "claim", "upgrade", "collect", "repaircore", "movecore", "shop", "track", "radar"));
            if (isAdmin) {
                Collections.addAll(opts, "start", "stop", "selftest", "clearrebuild", "snapshot", "restore",
                        "cleanup", "testspawn", "testclear", "give", "guildxp", "guildlevel", "guildreset", "tp", "reload");
            }
            return opts.stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).collect(Collectors.toList());
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("testspawn")) return List.of("1", "2", "3", "4", "5");
            if (sub.equals("give") && isAdmin) {
                return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT)))
                        .collect(Collectors.toList());
            }
            if ((sub.equals("guildxp") || sub.equals("guildlevel") || sub.equals("guildreset")) && isAdmin) {
                List<String> targets = new ArrayList<>();
                Bukkit.getOnlinePlayers().forEach(p -> targets.add(p.getName()));
                for (GuildBastion b : manager.getAllBastions()) {
                    targets.add(b.getId());
                    if (b.getGuildName() != null && !b.getGuildName().contains(" ")) targets.add(b.getGuildName());
                }
                return targets.stream().filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT)))
                        .distinct().collect(Collectors.toList());
            }
            if (sub.equals("track") || (isAdmin && (sub.equals("tp") || sub.equals("clearrebuild")
                    || sub.equals("snapshot") || sub.equals("restore")))) {
                List<String> names = new ArrayList<>();
                if (sub.equals("track")) names.add("clear");
                for (GuildBastion b : manager.getAllBastions()) names.add(b.getId());
                return names.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT)))
                        .collect(Collectors.toList());
            }
        }
        if (args.length == 3 && isAdmin) {
            if (args[0].equalsIgnoreCase("give")) {
                return Arrays.stream(BastionHardwareType.values()).map(BastionHardwareType::getId)
                        .filter(s -> s.startsWith(args[2].toLowerCase(Locale.ROOT)))
                        .collect(Collectors.toList());
            }
            if (args[0].equalsIgnoreCase("guildxp")) {
                return List.of("250", "1000", "5000", "25000").stream()
                        .filter(s -> s.startsWith(args[2].toLowerCase(Locale.ROOT)))
                        .collect(Collectors.toList());
            }
            if (args[0].equalsIgnoreCase("guildlevel")) {
                return List.of("1", "2", "3", "5", "8", "12", "15").stream()
                        .filter(s -> s.startsWith(args[2].toLowerCase(Locale.ROOT)))
                        .collect(Collectors.toList());
            }
        }
        return Collections.emptyList();
    }
}
