package dc.dcessentials.modules.diagnostics;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.util.StringUtil;

import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Administrative handler for {@code /dce diag ...} controlling the sandboxed GUI crawler,
 * SQLite {@code VACUUM INTO} database clone stress tests, 4-day soak watchdog, and report review.
 */
public final class DiagnosticsCommand {

    private DiagnosticsCommand() {}

    public static boolean execute(CommandSender sender, String[] args) {
        if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(sender, "You do not have permission to access Diagnostics.");
            return true;
        }

        DCCosmetics plugin = DCCosmetics.getInstance();
        DiagnosticsManager diag = plugin.getDiagnosticsManager();
        if (diag == null) {
            DCMessage.sendError(sender, "DiagnosticsManager is not initialized.");
            return true;
        }

        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "status", "info" -> {
                sendStatus(sender, diag);
                return true;
            }
            case "crawl", "run", "test" -> {
                if (diag.isCrawlRunning()) {
                    DCMessage.sendWarning(sender, "A sandboxed GUI & timing crawl is already running.");
                    return true;
                }
                DCMessage.sendGeneral(sender, "Cloning database to &#FFFFFFdiagnostics/sandbox_database.db &#0CBF93and starting live GUI + Timing crawler...");
                diag.runFullDiagnosticPass(summary -> {
                    DCMessage.sendGeneral(sender, summary);
                    DCMessage.sendInfo(sender, "Report saved to &#FFFFFFplugins/DCEssentials/diagnostics/crawler_report.md&#BAE6FD.");
                });
                return true;
            }
            case "clone", "db", "dbstress" -> {
                DCMessage.sendGeneral(sender, "Cloning SQLite DB via VACUUM INTO and running concurrent async/sync stress tests on sandbox...");
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    SandboxDatabaseHarness.CloneSummary sum = diag.runDbCloneOnlySync();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (sum.ok()) {
                            DCMessage.sendGeneral(sender, "Sandbox DB verified: &#FFFFFF" + (sum.sizeBytes() / 1024L) + " KB&#0CBF93, Tables: &#FFFFFF"
                                    + sum.tablesVerified() + "&#0CBF93, Sampled UUIDs: &#FFFFFF" + sum.samplePlayers()
                                    + "&#0CBF93, Concurrent Ops: &#FFFFFF" + sum.opsExecuted() + "&#0CBF93.");
                        } else {
                            DCMessage.sendWarning(sender, "Sandbox DB stress ran (" + sum.opsExecuted() + " ops) with clone warning — check /dce diag report.");
                        }
                    });
                });
                return true;
            }
            case "soak" -> {
                String toggle = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "status";
                if (toggle.equals("on") || toggle.equals("start")) {
                    plugin.getConfig().set("diagnostics.auto-soak-on-boot", true);
                    plugin.saveConfig();
                    diag.startSoak(true);
                    DCMessage.sendGeneral(sender, "Continuous 4-day soak watchdog & periodic crawler &#10B981STARTED &#0CBF93(auto-soak-on-boot=true).");
                } else if (toggle.equals("off") || toggle.equals("stop")) {
                    plugin.getConfig().set("diagnostics.auto-soak-on-boot", false);
                    plugin.saveConfig();
                    diag.stopSoak();
                    DCMessage.sendWarning(sender, "Continuous soak watchdog &#EF4444STOPPED &#FDE047and flushed final report.");
                } else {
                    DCMessage.sendInfo(sender, "Soak watchdog is currently: " + (diag.isSoakActive() ? "&#10B981ACTIVE" : "&#FCA5A5STOPPED")
                            + " &#BAE6FD(Use &#FFFFFF/dce diag soak on|off&#BAE6FD).");
                }
                return true;
            }
            case "report", "bugs", "list", "notes" -> {
                BugReportLedger ledger = diag.getLedger();
                ledger.flushReports(true);
                List<BugFinding> all = ledger.getSortedFindings();
                String filterSev = args.length >= 3 ? args[2].toUpperCase(Locale.ROOT) : null;
                sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                DCMessage.sendInfo(sender, "Deduplicated Findings (&#FFFFFF" + all.size() + " unique&#BAE6FD) | File: &#FFFFFFplugins/DCEssentials/diagnostics/crawler_report.md");
                int shown = 0;
                for (BugFinding f : all) {
                    if (filterSev != null && !f.getSeverity().name().equals(filterSev)) continue;
                    String sevCol = switch (f.getSeverity()) {
                        case CRITICAL -> "&#EF4444";
                        case HIGH -> "&#F97316";
                        case MEDIUM -> "&#FACC15";
                        case LOW -> "&#38BDF8";
                        case INFO -> "&#94A3B8";
                    };
                    sender.sendMessage(ColorUtil.colorize("  " + sevCol + "[" + f.getSeverity().name() + "] &f"
                            + f.getCategory().name() + " &7(" + f.getModule() + " &ex" + f.getOccurrences() + "&7)"));
                    sender.sendMessage(ColorUtil.colorize("    &7Source: &f" + f.getSource() + " &8| &7" + f.getSummary()));
                    if (++shown >= 12) {
                        sender.sendMessage(ColorUtil.colorize("  &8... (" + (all.size() - shown) + " more in crawler_report.md)"));
                        break;
                    }
                }
                if (shown == 0) {
                    sender.sendMessage(ColorUtil.colorize("  &#10B981No findings matched."));
                }
                sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                return true;
            }
            case "clear", "reset" -> {
                diag.getLedger().clear();
                DCMessage.sendGeneral(sender, "Cleared deduplicated bug report ledger and reset crawler counters.");
                return true;
            }
            default -> {
                DCMessage.sendHelp(sender, "Usage: &#FFFFFF/dce diag [status|crawl|clone|soak <on|off>|report [severity]|clear]");
                return true;
            }
        }
    }

    private static void sendStatus(CommandSender sender, DiagnosticsManager diag) {
        BugReportLedger ledger = diag.getLedger();
        Map<BugFinding.Severity, Integer> sev = ledger.getSeverityCounts();
        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm:ss");
        String lastCrawl = ledger.getLastCrawlAtMs() > 0
                ? fmt.format(new Date(ledger.getLastCrawlAtMs())) + " (" + ledger.getLastCrawlDurationMs() + "ms)"
                : "Pending";

        sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
        DCMessage.sendGeneral(sender, "Dragoncote Live Crawler & Sandboxed Bug Radar");
        sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Soak Watchdog &8- " + (diag.isSoakActive() ? "&#0CBF93Running (5m checks + 4h deep crawl)" : "&cPaused")));
        sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Cloned Sandbox DB &8- " + (ledger.isLastCloneSuccess() ? "&#0CBF93diagnostics/sandbox_database.db" : "&#FDE047Pending/Check")));
        sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Deep Crawls &8- &f" + ledger.getTotalCrawlsCompleted()
                + " &7(" + ledger.getTotalGuisAudited() + " GUIs, " + ledger.getTotalSlotsTested() + " slot probes, " + ledger.getTotalDbStressOps() + " DB ops)"));
        sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Last Crawl &8- &f" + lastCrawl));
        sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Unique Bugs Found &8- &#EF4444C:" + sev.get(BugFinding.Severity.CRITICAL)
                + " &#F97316H:" + sev.get(BugFinding.Severity.HIGH)
                + " &#FACC15M:" + sev.get(BugFinding.Severity.MEDIUM)
                + " &#38BDF8L:" + sev.get(BugFinding.Severity.LOW)
                + " &#94A3B8I:" + sev.get(BugFinding.Severity.INFO)));
        sender.sendMessage(ColorUtil.colorize("  &8• &#38BDF8Report File &8- &fplugins/DCEssentials/diagnostics/crawler_report.md"));
        sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
    }

    public static List<String> tabComplete(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 2) {
            StringUtil.copyPartialMatches(args[1], List.of("status", "crawl", "clone", "soak", "report", "clear"), out);
            Collections.sort(out);
        } else if (args.length == 3 && args[1].equalsIgnoreCase("soak")) {
            StringUtil.copyPartialMatches(args[2], List.of("on", "off", "status"), out);
        } else if (args.length == 3 && (args[1].equalsIgnoreCase("report") || args[1].equalsIgnoreCase("bugs"))) {
            StringUtil.copyPartialMatches(args[2], List.of("CRITICAL", "HIGH", "MEDIUM", "LOW", "INFO"), out);
        }
        return out;
    }
}
