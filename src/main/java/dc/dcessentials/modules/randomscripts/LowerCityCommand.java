package dc.dcessentials.modules.randomscripts;

import dc.dcessentials.core.util.DCMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Unified LowerCity hub command ({@code /lowercity}, alias {@code /lc}) organizing:
 * <ul>
 *     <li>{@code vip} -> {@link CasinoVipService}</li>
 *     <li>{@code butler} -> {@link CasinoButlerService}</li>
 *     <li>{@code dancefloor} -> {@link CasinoDanceFloorService}</li>
 *     <li>{@code catwalk} -> {@link CasinoCatwalkService}</li>
 *     <li>{@code npcai <club|slums|port>} -> Modular LowerCity Crowd, Port &amp; Guard AI</li>
 *     <li>{@code slums} -> {@link SlumsWorldService}</li>
 * </ul>
 */
public class LowerCityCommand implements CommandExecutor, TabCompleter {

    private static final List<String> ROOT_SUBS = List.of(
            "vip", "butler", "dancefloor", "catwalk", "npcai", "slums", "reload", "help"
    );

    private final RandomScriptsManager manager;

    public LowerCityCommand(RandomScriptsManager manager) {
        this.manager = manager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) {
                warpToLowerCity(p);
                return true;
            }
            sendHelp(sender, label);
            return true;
        }
        if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(sender, "You do not have permission to execute LowerCity admin commands.");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        String[] tail = Arrays.copyOfRange(args, 1, args.length);

        switch (sub) {
            case "vip", "casinovip" -> {
                CasinoVipService svc = manager.getCasinoVipService();
                if (svc == null) {
                    DCMessage.sendError(sender, "VIP Casino service is not loaded.");
                    return true;
                }
                return svc.onCommand(sender, command, label + " vip", tail);
            }
            case "butler", "casinobutler" -> {
                CasinoButlerService svc = manager.getCasinoButlerService();
                if (svc == null) {
                    DCMessage.sendError(sender, "Butler service is not loaded.");
                    return true;
                }
                return svc.onCommand(sender, command, label + " butler", tail);
            }
            case "dancefloor", "disco" -> {
                CasinoDanceFloorService svc = manager.getCasinoDanceFloorService();
                if (svc == null) {
                    DCMessage.sendError(sender, "Dance floor service is not loaded.");
                    return true;
                }
                return svc.onCommand(sender, command, label + " dancefloor", tail);
            }
            case "catwalk", "supperclub" -> {
                CasinoCatwalkService svc = manager.getCasinoCatwalkService();
                if (svc == null) {
                    DCMessage.sendError(sender, "Catwalk service is not loaded.");
                    return true;
                }
                return svc.onCommand(sender, command, label + " catwalk", tail);
            }
            case "npcai", "ai" -> {
                return handleNpcAi(sender, command, label, tail);
            }
            case "slums" -> {
                SlumsWorldService svc = manager.getSlumsWorldService();
                if (svc == null) {
                    DCMessage.sendError(sender, "Slums World service is not loaded.");
                    return true;
                }
                return svc.onCommand(sender, command, label + " slums", tail);
            }
            case "reload" -> {
                manager.loadConfigs();
                DCMessage.sendGeneral(sender, "Reloaded all LowerCity modules (VIP, Butler, DanceFloor, Catwalk, NPCAI & Slums).");
                return true;
            }
            default -> {
                sendHelp(sender, label);
                return true;
            }
        }
    }

    private boolean handleNpcAi(CommandSender sender, Command command, String rootLabel, String[] args) {
        if (args.length == 0) {
            DCMessage.sendHelp(sender, "Usage: &#FFFFFF/" + rootLabel + " npcai <club|slums|port> [args...]");
            return true;
        }
        String domain = args[0].toLowerCase(Locale.ROOT);
        String[] tail = Arrays.copyOfRange(args, 1, args.length);
        switch (domain) {
            case "club", "casino" -> {
                CasinoClubAiService clubAi = manager.getCasinoClubAiService();
                if (clubAi == null) {
                    DCMessage.sendError(sender, "Club NPC AI service is not loaded.");
                    return true;
                }
                return clubAi.onCommand(sender, command, rootLabel + " npcai club", tail);
            }
            case "slums" -> {
                SlumsAiService slumsAi = manager.getSlumsAiService();
                if (slumsAi == null) {
                    DCMessage.sendError(sender, "Slums NPC AI service is not loaded.");
                    return true;
                }
                return slumsAi.onCommand(sender, command, rootLabel + " npcai slums", tail);
            }
            case "port", "blackmarket" -> {
                PortAiService portAi = manager.getPortAiService();
                if (portAi == null) {
                    DCMessage.sendError(sender, "Port NPC AI service is not loaded.");
                    return true;
                }
                return portAi.onCommand(sender, command, rootLabel + " npcai port", tail);
            }
            default -> {
                DCMessage.sendHelp(sender, "Usage: &#FFFFFF/" + rootLabel + " npcai <club|slums|port> [args...]");
                return true;
            }
        }
    }

    private void warpToLowerCity(Player p) {
        World lc = Bukkit.getWorld("lowercity");
        if (lc == null) {
            DCMessage.sendError(p, "LowerCity world is currently unavailable.");
            return;
        }
        Location spawn = lc.getSpawnLocation();
        if (Math.abs(spawn.getX()) < 1.0 && Math.abs(spawn.getZ()) < 1.0) {
            spawn = new Location(lc, 135.0, 131.0625, 253.0, 91.95f, 13.95f);
        }
        p.teleport(spawn, PlayerTeleportEvent.TeleportCause.COMMAND);
        DCMessage.sendWarp(p, "Warped to &#FFFFFFLowerCity&#BAE6FD.");
    }

    private void sendHelp(CommandSender sender, String label) {
        String cmd = "/" + label;
        DCMessage.sendHelp(sender, "LowerCity Control Hub (&#FFFFFF" + cmd + "&#CBD5E1):");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " vip <...> &#CBD5E1- VIP Casino security & Concierge UI");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " butler <...> &#CBD5E1- Butler stations, poles, bells & staff");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " dancefloor <...> &#CBD5E1- LED Dance Floor & disco props");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " catwalk <...> &#CBD5E1- Supperclub Catwalk performers & lights");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " npcai <club|slums|port> <...> &#CBD5E1- LowerCity Patron, Beggar, Port & Guard AI");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " slums <...> &#CBD5E1- Scan slums_main, Bunkers, Dead-Drops & Portals");
        DCMessage.sendHelp(sender, "&#FFFFFF" + cmd + " reload &#CBD5E1- Reload all LowerCity configurations");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (String s : ROOT_SUBS) {
                if (s.startsWith(prefix)) out.add(s);
            }
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String[] tail = Arrays.copyOfRange(args, 1, args.length);
        return switch (sub) {
            case "vip", "casinovip" -> delegateTab(manager.getCasinoVipService(), sender, command, alias, tail);
            case "butler", "casinobutler" -> delegateTab(manager.getCasinoButlerService(), sender, command, alias, tail);
            case "dancefloor", "disco" -> delegateTab(manager.getCasinoDanceFloorService(), sender, command, alias, tail);
            case "catwalk", "supperclub" -> delegateTab(manager.getCasinoCatwalkService(), sender, command, alias, tail);
            case "slums" -> delegateTab(manager.getSlumsWorldService(), sender, command, alias, tail);
            case "npcai", "ai" -> {
                if (tail.length == 1) {
                    String prefix = tail[0].toLowerCase(Locale.ROOT);
                    yield List.of("club", "slums", "port").stream().filter(s -> s.startsWith(prefix)).toList();
                }
                if (tail.length >= 2) {
                    if ("club".equalsIgnoreCase(tail[0]) || "casino".equalsIgnoreCase(tail[0])) {
                        yield delegateTab(manager.getCasinoClubAiService(), sender, command, alias,
                                Arrays.copyOfRange(tail, 1, tail.length));
                    }
                    if ("slums".equalsIgnoreCase(tail[0])) {
                        yield delegateTab(manager.getSlumsAiService(), sender, command, alias,
                                Arrays.copyOfRange(tail, 1, tail.length));
                    }
                    if ("port".equalsIgnoreCase(tail[0]) || "blackmarket".equalsIgnoreCase(tail[0])) {
                        yield delegateTab(manager.getPortAiService(), sender, command, alias,
                                Arrays.copyOfRange(tail, 1, tail.length));
                    }
                }
                yield Collections.emptyList();
            }
            default -> Collections.emptyList();
        };
    }

    private static List<String> delegateTab(@Nullable TabCompleter completer, CommandSender sender, Command cmd, String alias, String[] tail) {
        if (completer == null) return Collections.emptyList();
        List<String> res = completer.onTabComplete(sender, cmd, alias, tail);
        return res != null ? res : Collections.emptyList();
    }
}
