package dc.dcessentials.modules.diagnostics;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.npc.ai.NpcLearningBrain;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.function.Consumer;

/**
 * Coordinates the unattended 4-day live soak watchdog, cloned-DB sandbox stress tests,
 * fake-player GUI crawler, and deduplicated runtime exception radar.
 */
public final class DiagnosticsManager {

    private static final long INITIAL_DELAY_TICKS = 600L;     // 30s post-boot once all plugins finish enabling
    private static final long SOAK_PERIOD_TICKS = 6000L;      // 5 minutes
    private static final int DEEP_CRAWL_EVERY_N_SOAKS = 48;   // ~4 hours between automated full re-crawls

    private final DCCosmetics plugin;
    private final BugReportLedger ledger;
    private final SandboxDatabaseHarness dbHarness;
    private final GuiAndTimingCrawler crawler;

    private volatile boolean soakActive = false;
    private BukkitTask soakTask;
    private BukkitTask bootTask;
    private int soakCycleCounter = 0;

    public DiagnosticsManager(DCCosmetics plugin) {
        this.plugin = plugin;
        this.ledger = new BugReportLedger(plugin);
        this.dbHarness = new SandboxDatabaseHarness(plugin, ledger);
        this.crawler = new GuiAndTimingCrawler(plugin, ledger);
    }

    public void init() {
        ledger.init();
        boolean autoSoak = plugin.getConfig().getBoolean("diagnostics.auto-soak-on-boot", true);
        if (autoSoak) {
            startSoak(true);
        }
        plugin.getLogger().info("[Diagnostics] Bug Radar initialized (Report: plugins/DCEssentials/diagnostics/crawler_report.md, autoSoak=" + autoSoak + ").");
    }

    public void shutdown() {
        stopSoak();
        if (bootTask != null) {
            bootTask.cancel();
            bootTask = null;
        }
        ledger.shutdown();
    }

    public synchronized void startSoak(boolean runInitialCrawl) {
        if (soakActive) return;
        soakActive = true;
        soakCycleCounter = 0;

        if (runInitialCrawl) {
            if (bootTask != null) bootTask.cancel();
            bootTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (plugin.isEnabled() && soakActive) {
                    runFullDiagnosticPass(summary -> plugin.getLogger().info("[Diagnostics] " + summary));
                }
            }, INITIAL_DELAY_TICKS);
        }

        if (soakTask != null) soakTask.cancel();
        soakTask = Bukkit.getScheduler().runTaskTimer(plugin, this::runSoakWatchdogTick, SOAK_PERIOD_TICKS, SOAK_PERIOD_TICKS);
    }

    public synchronized void stopSoak() {
        soakActive = false;
        if (soakTask != null) {
            soakTask.cancel();
            soakTask = null;
        }
        if (bootTask != null) {
            bootTask.cancel();
            bootTask = null;
        }
        ledger.flushReports(true);
    }

    public boolean runFullDiagnosticPass(Consumer<String> onCompleteMainThread) {
        if (crawler.isRunning()) {
            return false;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            SandboxDatabaseHarness.CloneSummary dbSum = dbHarness.cloneAndStressTest();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!plugin.isEnabled()) return;
                boolean started = crawler.startDeepCrawl(crawlMsg -> {
                    String full = "SandboxDB[clone=" + dbSum.ok() + ", tables=" + dbSum.tablesVerified()
                            + ", ops=" + dbSum.opsExecuted() + "] | " + crawlMsg;
                    if (onCompleteMainThread != null) {
                        onCompleteMainThread.accept(full);
                    }
                });
                if (!started && onCompleteMainThread != null) {
                    onCompleteMainThread.accept("Crawl already in progress (DB ops completed: " + dbSum.opsExecuted() + ").");
                }
            });
        });
        return true;
    }

    public SandboxDatabaseHarness.CloneSummary runDbCloneOnlySync() {
        SandboxDatabaseHarness.CloneSummary sum = dbHarness.cloneAndStressTest();
        ledger.flushReports(true);
        return sum;
    }

    private void runSoakWatchdogTick() {
        if (!plugin.isEnabled() || !soakActive) return;
        soakCycleCounter++;
        ledger.recordSoakTick();

        try {
            // 1. JVM Heap pressure monitor
            Runtime rt = Runtime.getRuntime();
            long max = rt.maxMemory();
            long used = rt.totalMemory() - rt.freeMemory();
            if (max > 0L) {
                double pct = (used * 100.0) / max;
                if (pct >= 90.0) {
                    ledger.record(BugFinding.Severity.HIGH, BugFinding.Category.WORLD_WATCHDOG,
                            "core", "DiagnosticsManager.heapWatchdog",
                            String.format("High JVM heap occupancy detected during soak: %.1f%% (%dMB / %dMB).",
                                    pct, used / (1024L * 1024L), max / (1024L * 1024L)),
                            "Inspect Spark/heap dump if sustained >90% across multiple soak checks.", null);
                }
            }

            // 2. Display / ArmorStand chunk congestion watchdog
            for (World world : Bukkit.getWorlds()) {
                for (Chunk chunk : world.getLoadedChunks()) {
                    Entity[] entities = chunk.getEntities();
                    if (entities.length <= 280) continue;
                    int visuals = 0;
                    for (Entity e : entities) {
                        if (e instanceof Display || e instanceof ArmorStand) {
                            visuals++;
                        }
                    }
                    if (visuals > 280) {
                        ledger.record(BugFinding.Severity.MEDIUM, BugFinding.Category.WORLD_WATCHDOG,
                                "core", "DiagnosticsManager.entityWatchdog",
                                "Dense Display/ArmorStand accumulation (" + visuals + " entities) in world '"
                                        + world.getName() + "' chunk [" + chunk.getX() + "," + chunk.getZ() + "].",
                                "Teleport to chunk block [" + (chunk.getX() << 4) + ", ~, " + (chunk.getZ() << 4) + "] and inspect hologram/prop cleanup.", null);
                    }
                }
            }

            // 3. AI Learning Brain sanity checks (Slums / Port / Casino)
            var rs = plugin.getRandomScriptsManager();
            if (rs != null) {
                if (rs.getSlumsAiService() != null) inspectBrain("SlumsAI", rs.getSlumsAiService().getLearningBrain());
                if (rs.getPortAiService() != null) inspectBrain("PortAI", rs.getPortAiService().getLearningBrain());
                if (rs.getCasinoClubAiService() != null) inspectBrain("CasinoAI", rs.getCasinoClubAiService().getLearningBrain());
            }

            // 4. Periodic deep re-crawl + sandbox DB refresh every ~4 hours
            if ((soakCycleCounter % DEEP_CRAWL_EVERY_N_SOAKS) == 0 && !crawler.isRunning()) {
                runFullDiagnosticPass(summary -> plugin.getLogger().info("[Diagnostics] Scheduled Soak " + summary));
            }
        } catch (Throwable t) {
            ledger.recordException(BugFinding.Severity.MEDIUM, BugFinding.Category.WORLD_WATCHDOG,
                    "diagnostics", "DiagnosticsManager.runSoakWatchdogTick",
                    "Watchdog soak tick encountered error",
                    "Inspect Watchdog tick logs.", t);
        }

        ledger.flushIfDirty();
    }

    private void inspectBrain(String label, NpcLearningBrain brain) {
        if (brain == null) return;
        if (brain.getHazardCount() > 500 || brain.getSafeNodeCount() > 500) {
            ledger.record(BugFinding.Severity.LOW, BugFinding.Category.WORLD_WATCHDOG,
                    "npc", label + ".NpcLearningBrain",
                    label + " learning brain exceeded cap (safeNodes=" + brain.getSafeNodeCount()
                            + ", hazards=" + brain.getHazardCount() + ").",
                    "Inspect NpcLearningBrain pruning thresholds.", null);
        }
    }

    public boolean isSoakActive() { return soakActive; }
    public boolean isCrawlRunning() { return crawler.isRunning(); }
    public BugReportLedger getLedger() { return ledger; }
    public SandboxDatabaseHarness getDbHarness() { return dbHarness; }
}
