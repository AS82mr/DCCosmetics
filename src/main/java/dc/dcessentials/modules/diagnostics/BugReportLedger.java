package dc.dcessentials.modules.diagnostics;

import dc.dccosmetics.DCCosmetics;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Thread-safe, restart-persistent, deduplicated bug report ledger and live server log radar.
 * Collapses repeated occurrences into a single prioritized finding with hit count and timestamps.
 */
public final class BugReportLedger {

    private static final int REPORT_SCHEMA_VERSION = 2;
    private static final int MAX_UNIQUE_FINDINGS = 2500;
    private static final Pattern UUID_PATTERN =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("-?\\b\\d+(?:\\.\\d+)?\\b");
    private static final Pattern COORD_PATTERN = Pattern.compile("\\(?-?\\d+(?:\\.\\d+)?,\\s*-?\\d+(?:\\.\\d+)?,\\s*-?\\d+(?:\\.\\d+)?\\)?");

    private final DCCosmetics plugin;
    private final File diagnosticsDir;
    private final File markdownFile;
    private final File yamlFile;

    private final Map<String, BugFinding> findings = new ConcurrentHashMap<>();
    private final AtomicInteger totalCrawlsCompleted = new AtomicInteger(0);
    private final AtomicInteger totalSoakChecksCompleted = new AtomicInteger(0);
    private final AtomicInteger totalGuisAudited = new AtomicInteger(0);
    private final AtomicInteger totalSlotsTested = new AtomicInteger(0);
    private final AtomicInteger totalDbStressOps = new AtomicInteger(0);

    private volatile long startedAtMs = System.currentTimeMillis();
    private volatile long lastCrawlAtMs = 0L;
    private volatile long lastCrawlDurationMs = 0L;
    private volatile long lastCloneAtMs = 0L;
    private volatile boolean lastCloneSuccess = false;
    private volatile long lastFlushAtMs = 0L;
    private volatile boolean dirty = false;

    private Handler logRadarHandler;
    private Logger attachedRootLogger;

    public BugReportLedger(DCCosmetics plugin) {
        this.plugin = plugin;
        this.diagnosticsDir = new File(plugin.getDataFolder(), "diagnostics");
        this.markdownFile = new File(diagnosticsDir, "crawler_report.md");
        this.yamlFile = new File(diagnosticsDir, "crawler_report.yml");
    }

    public synchronized void init() {
        if (!diagnosticsDir.exists()) {
            diagnosticsDir.mkdirs();
        }
        loadExisting();
        attachLogRadar();
    }

    public synchronized void shutdown() {
        detachLogRadar();
        flushReports(true);
    }

    public File getDiagnosticsDir() {
        return diagnosticsDir;
    }

    public File getMarkdownFile() {
        return markdownFile;
    }

    public void attachLogRadar() {
        if (logRadarHandler != null) return;
        final ThreadLocal<Boolean> reentrant = ThreadLocal.withInitial(() -> Boolean.FALSE);
        final java.util.concurrent.atomic.AtomicReference<LogRecord> lastSeenRecord = new java.util.concurrent.atomic.AtomicReference<>();
        logRadarHandler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record == null || Boolean.TRUE.equals(reentrant.get())) return;
                if (record.getLevel().intValue() < Level.WARNING.intValue()) return;
                if (lastSeenRecord.getAndSet(record) == record) return;

                String msg = record.getMessage();
                Throwable thrown = record.getThrown();
                if ((msg == null || msg.isBlank()) && thrown == null) return;
                if (msg != null && (msg.contains("[Diagnostics]") || msg.contains("BugReportLedger"))) return;

                boolean relevant = isDragoncoteRelevant(msg, thrown, record.getLoggerName());
                if (!relevant) return;

                reentrant.set(Boolean.TRUE);
                try {
                    BugFinding.Severity sev = thrown != null || record.getLevel().intValue() >= Level.SEVERE.intValue()
                            ? BugFinding.Severity.HIGH
                            : BugFinding.Severity.MEDIUM;
                    String source = thrown != null ? extractTopPluginFrame(thrown) : safeLoggerSource(record.getLoggerName());
                    String summary = msg != null && !msg.isBlank()
                            ? msg
                            : (thrown.getClass().getSimpleName() + ": " + thrown.getMessage());
                    String stack = thrown != null ? formatStackSnippet(thrown, 10) : "";
                    String probe = SandboxContext.getActiveProbe();
                    String hint = (probe != null && !probe.isEmpty())
                            ? "Triggered during active crawler probe: " + probe
                            : "Captured live by server LogRadar during normal/soak operation.";
                    record(
                            sev,
                            thrown != null ? BugFinding.Category.EXCEPTION : BugFinding.Category.LOG_ERROR,
                            inferModule(source + " " + summary + " " + stack + " " + probe),
                            source,
                            trimLen(summary, 220),
                            hint,
                            stack
                    );
                } catch (Throwable ignored) {
                } finally {
                    reentrant.set(Boolean.FALSE);
                }
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        try {
            attachedRootLogger = Logger.getLogger("");
            attachedRootLogger.addHandler(logRadarHandler);
        } catch (Throwable ignored) {}
    }

    public void detachLogRadar() {
        if (logRadarHandler != null && attachedRootLogger != null) {
            try {
                attachedRootLogger.removeHandler(logRadarHandler);
            } catch (Throwable ignored) {}
        }
        logRadarHandler = null;
        attachedRootLogger = null;
    }

    public boolean record(
            BugFinding.Severity severity,
            BugFinding.Category category,
            String module,
            String source,
            String summary,
            String reproHint,
            @Nullable String stackSnippet
    ) {
        String safeModule = module == null || module.isBlank() ? "core" : module;
        String safeSource = source == null || source.isBlank() ? "unknown" : source;
        String safeSummary = summary == null || summary.isBlank() ? category.name() : summary.trim();
        String safeHint = reproHint == null ? "" : reproHint.trim();
        String safeStack = stackSnippet == null ? "" : stackSnippet.trim();

        String normalized = normalizeForFingerprint(safeSummary);
        String fingerprint = sha256Short(category.name() + "|" + safeSource + "|" + normalized);

        long now = System.currentTimeMillis();
        BugFinding existing = findings.get(fingerprint);
        if (existing != null) {
            existing.recordHit(now);
            dirty = true;
            return false;
        }

        if (findings.size() >= MAX_UNIQUE_FINDINGS) {
            pruneOldestLowSeverity();
        }
        BugFinding created = new BugFinding(
                fingerprint,
                severity,
                category,
                safeModule,
                safeSource,
                safeSummary,
                safeHint,
                safeStack,
                now,
                now,
                1
        );
        BugFinding raced = findings.putIfAbsent(fingerprint, created);
        if (raced != null) {
            raced.recordHit(now);
            dirty = true;
            return false;
        }
        dirty = true;
        return true;
    }

    public boolean recordException(
            BugFinding.Severity severity,
            BugFinding.Category category,
            String module,
            String contextSource,
            String summary,
            String reproHint,
            Throwable t
    ) {
        String frame = extractTopPluginFrame(t);
        String fullSource = (contextSource != null && !contextSource.isBlank()) ? contextSource + " -> " + frame : frame;
        String detail = summary + " [" + t.getClass().getSimpleName() + ": " + safeMsg(t.getMessage()) + "]";
        return record(severity, category, module, fullSource, detail, reproHint, formatStackSnippet(t, 10));
    }

    public void recordCrawlStats(int guisAudited, int slotsTested, long durationMs) {
        totalCrawlsCompleted.incrementAndGet();
        totalGuisAudited.addAndGet(guisAudited);
        totalSlotsTested.addAndGet(slotsTested);
        lastCrawlAtMs = System.currentTimeMillis();
        lastCrawlDurationMs = Math.max(0L, durationMs);
        dirty = true;
    }

    public void recordSoakTick() {
        totalSoakChecksCompleted.incrementAndGet();
        dirty = true;
    }

    public void recordDbStressOps(int ops) {
        totalDbStressOps.addAndGet(ops);
        dirty = true;
    }

    public void recordCloneResult(boolean success) {
        lastCloneAtMs = System.currentTimeMillis();
        lastCloneSuccess = success;
        dirty = true;
    }

    public synchronized void clear() {
        findings.clear();
        totalCrawlsCompleted.set(0);
        totalSoakChecksCompleted.set(0);
        totalGuisAudited.set(0);
        totalSlotsTested.set(0);
        totalDbStressOps.set(0);
        startedAtMs = System.currentTimeMillis();
        dirty = true;
        flushReports(true);
    }

    public List<BugFinding> getSortedFindings() {
        List<BugFinding> list = new ArrayList<>(findings.values());
        list.sort((a, b) -> {
            int sev = Integer.compare(b.getSeverity().getWeight(), a.getSeverity().getWeight());
            if (sev != 0) return sev;
            int cnt = Integer.compare(b.getOccurrences(), a.getOccurrences());
            if (cnt != 0) return cnt;
            return Long.compare(b.getLastSeenMs(), a.getLastSeenMs());
        });
        return list;
    }

    public Map<BugFinding.Severity, Integer> getSeverityCounts() {
        EnumMap<BugFinding.Severity, Integer> counts = new EnumMap<>(BugFinding.Severity.class);
        for (BugFinding.Severity s : BugFinding.Severity.values()) {
            counts.put(s, 0);
        }
        for (BugFinding f : findings.values()) {
            counts.merge(f.getSeverity(), 1, Integer::sum);
        }
        return counts;
    }

    public int getUniqueCount() { return findings.size(); }
    public int getTotalCrawlsCompleted() { return totalCrawlsCompleted.get(); }
    public int getTotalSoakChecksCompleted() { return totalSoakChecksCompleted.get(); }
    public int getTotalGuisAudited() { return totalGuisAudited.get(); }
    public int getTotalSlotsTested() { return totalSlotsTested.get(); }
    public int getTotalDbStressOps() { return totalDbStressOps.get(); }
    public long getLastCrawlAtMs() { return lastCrawlAtMs; }
    public long getLastCrawlDurationMs() { return lastCrawlDurationMs; }
    public long getLastCloneAtMs() { return lastCloneAtMs; }
    public boolean isLastCloneSuccess() { return lastCloneSuccess; }

    public synchronized void flushIfDirty() {
        if (dirty && (System.currentTimeMillis() - lastFlushAtMs) >= 15_000L) {
            flushReports(false);
        }
    }

    public synchronized void flushReports(boolean force) {
        if (!force && !dirty) return;
        if (!diagnosticsDir.exists()) {
            diagnosticsDir.mkdirs();
        }
        lastFlushAtMs = System.currentTimeMillis();
        dirty = false;

        try {
            saveYamlAtomic();
        } catch (Throwable t) {
            plugin.getLogger().warning("[Diagnostics] Failed writing crawler_report.yml: " + t.getMessage());
        }
        try {
            saveMarkdownAtomic();
        } catch (Throwable t) {
            plugin.getLogger().warning("[Diagnostics] Failed writing crawler_report.md: " + t.getMessage());
        }
    }

    private void loadExisting() {
        if (!yamlFile.exists()) return;
        try {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(yamlFile);
            if (cfg.getInt("meta.schema_version", 1) < REPORT_SCHEMA_VERSION) {
                // Discard pre-v2 crawler artifacts cleanly once after probe/Mojang-429 calibration update
                dirty = true;
                return;
            }
            this.startedAtMs = cfg.getLong("meta.started_at_ms", System.currentTimeMillis());
            this.totalCrawlsCompleted.set(cfg.getInt("meta.crawls_completed", 0));
            this.totalSoakChecksCompleted.set(cfg.getInt("meta.soak_checks", 0));
            this.totalGuisAudited.set(cfg.getInt("meta.guis_audited", 0));
            this.totalSlotsTested.set(cfg.getInt("meta.slots_tested", 0));
            this.totalDbStressOps.set(cfg.getInt("meta.db_stress_ops", 0));
            this.lastCrawlAtMs = cfg.getLong("meta.last_crawl_at_ms", 0L);
            this.lastCrawlDurationMs = cfg.getLong("meta.last_crawl_duration_ms", 0L);

            ConfigurationSection sec = cfg.getConfigurationSection("findings");
            if (sec == null) return;
            for (String fp : sec.getKeys(false)) {
                ConfigurationSection s = sec.getConfigurationSection(fp);
                if (s == null) continue;
                BugFinding.Severity sev = BugFinding.Severity.MEDIUM;
                try { sev = BugFinding.Severity.valueOf(s.getString("severity", "MEDIUM")); } catch (IllegalArgumentException ignored) {}
                BugFinding.Category cat = BugFinding.Category.EXCEPTION;
                try { cat = BugFinding.Category.valueOf(s.getString("category", "EXCEPTION")); } catch (IllegalArgumentException ignored) {}
                findings.put(fp, new BugFinding(
                        fp,
                        sev,
                        cat,
                        s.getString("module", "core"),
                        s.getString("source", "unknown"),
                        s.getString("summary", ""),
                        s.getString("repro_hint", ""),
                        s.getString("stack", ""),
                        s.getLong("first_seen_ms", System.currentTimeMillis()),
                        s.getLong("last_seen_ms", System.currentTimeMillis()),
                        Math.max(1, s.getInt("occurrences", 1))
                ));
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[Diagnostics] Failed reloading prior crawler_report.yml: " + t.getMessage());
        }
    }

    private void saveYamlAtomic() throws Exception {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("meta.schema_version", REPORT_SCHEMA_VERSION);
        cfg.set("meta.started_at_ms", startedAtMs);
        cfg.set("meta.updated_at_ms", System.currentTimeMillis());
        cfg.set("meta.crawls_completed", totalCrawlsCompleted.get());
        cfg.set("meta.soak_checks", totalSoakChecksCompleted.get());
        cfg.set("meta.guis_audited", totalGuisAudited.get());
        cfg.set("meta.slots_tested", totalSlotsTested.get());
        cfg.set("meta.db_stress_ops", totalDbStressOps.get());
        cfg.set("meta.last_crawl_at_ms", lastCrawlAtMs);
        cfg.set("meta.last_crawl_duration_ms", lastCrawlDurationMs);

        for (BugFinding f : getSortedFindings()) {
            String base = "findings." + f.getFingerprint() + ".";
            cfg.set(base + "severity", f.getSeverity().name());
            cfg.set(base + "category", f.getCategory().name());
            cfg.set(base + "module", f.getModule());
            cfg.set(base + "source", f.getSource());
            cfg.set(base + "summary", f.getSummary());
            cfg.set(base + "repro_hint", f.getReproHint());
            cfg.set(base + "stack", f.getStackSnippet());
            cfg.set(base + "first_seen_ms", f.getFirstSeenMs());
            cfg.set(base + "last_seen_ms", f.getLastSeenMs());
            cfg.set(base + "occurrences", f.getOccurrences());
        }

        File tmp = new File(diagnosticsDir, "crawler_report.yml.tmp");
        cfg.save(tmp);
        atomicReplace(tmp, yamlFile);
    }

    private void saveMarkdownAtomic() throws Exception {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        List<BugFinding> sorted = getSortedFindings();
        Map<BugFinding.Severity, Integer> sevCounts = getSeverityCounts();

        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
        long maxMb = rt.maxMemory() / (1024L * 1024L);

        StringBuilder md = new StringBuilder(4096);
        md.append("# DCEssentials Live Crawler & Soak Bug Report\n\n");
        md.append("- **Generated:** ").append(fmt.format(new Date())).append('\n');
        md.append("- **Ledger Started:** ").append(fmt.format(new Date(startedAtMs))).append('\n');
        md.append("- **Sandbox Isolation:** Cloned SQLite `diagnostics/sandbox_database.db` (`VACUUM INTO`) + virtual `SandboxFakePlayer` proxies\n");
        md.append("- **DB Clone Status:** ").append(lastCloneAtMs > 0
                ? (lastCloneSuccess ? "OK (" + fmt.format(new Date(lastCloneAtMs)) + ")" : "FAILED/SKIPPED (" + fmt.format(new Date(lastCloneAtMs)) + ")")
                : "Pending").append('\n');
        md.append("- **Deep Crawls Completed:** ").append(totalCrawlsCompleted.get())
                .append(" (GUIs audited: ").append(totalGuisAudited.get())
                .append(", Slots/Actions tested: ").append(totalSlotsTested.get())
                .append(", Sandbox DB ops: ").append(totalDbStressOps.get()).append(")\n");
        md.append("- **Soak Watchdog Checks:** ").append(totalSoakChecksCompleted.get()).append('\n');
        md.append("- **JVM Heap:** ").append(usedMb).append(" MB / ").append(maxMb).append(" MB\n\n");

        md.append("## Summary by Severity\n\n");
        md.append("| Severity | Unique Findings |\n| :--- | :--- |\n");
        for (BugFinding.Severity s : BugFinding.Severity.values()) {
            md.append("| ").append(s.name()).append(" | ").append(sevCounts.getOrDefault(s, 0)).append(" |\n");
        }
        md.append('\n');

        if (sorted.isEmpty()) {
            md.append("> No bugs or anomalies detected yet.\n");
        } else {
            md.append("## Deduplicated Findings (").append(sorted.size()).append(" unique)\n\n");
            int idx = 1;
            for (BugFinding f : sorted) {
                md.append("### ").append(idx++).append(". [").append(f.getSeverity().name()).append("] ")
                        .append(f.getCategory().name()).append(" — `").append(f.getModule()).append("` (x")
                        .append(f.getOccurrences()).append(")\n");
                md.append("- **Source:** `").append(f.getSource()).append("`\n");
                md.append("- **Summary:** ").append(f.getSummary()).append('\n');
                if (!f.getReproHint().isEmpty()) {
                    md.append("- **Reproduction:** ").append(f.getReproHint()).append('\n');
                }
                md.append("- **Window:** ").append(fmt.format(new Date(f.getFirstSeenMs())))
                        .append(" -> ").append(fmt.format(new Date(f.getLastSeenMs())))
                        .append(" (`").append(f.getFingerprint()).append("`)\n");
                if (!f.getStackSnippet().isEmpty()) {
                    md.append("```text\n").append(f.getStackSnippet()).append("\n```\n");
                }
                md.append('\n');
            }
        }

        File tmp = new File(diagnosticsDir, "crawler_report.md.tmp");
        Files.writeString(tmp.toPath(), md.toString(), StandardCharsets.UTF_8);
        atomicReplace(tmp, markdownFile);
    }

    private static void atomicReplace(File tmp, File target) throws Exception {
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception fallback) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void pruneOldestLowSeverity() {
        String dropKey = null;
        long oldest = Long.MAX_VALUE;
        int minWeight = Integer.MAX_VALUE;
        for (Map.Entry<String, BugFinding> e : findings.entrySet()) {
            BugFinding f = e.getValue();
            int w = f.getSeverity().getWeight();
            if (w < minWeight || (w == minWeight && f.getLastSeenMs() < oldest)) {
                minWeight = w;
                oldest = f.getLastSeenMs();
                dropKey = e.getKey();
            }
        }
        if (dropKey != null) {
            findings.remove(dropKey);
        }
    }

    private static boolean isDragoncoteRelevant(@Nullable String msg, @Nullable Throwable thrown, @Nullable String loggerName) {
        if (msg != null && (msg.contains("DCEssentials") || msg.contains("DCCosmetics")
                || msg.contains("[Database]") || msg.contains("[Forge]") || msg.contains("[Abyssal]")
                || msg.contains("[Bastion]") || msg.contains("[DCEPets]") || msg.contains("[DCNPC]")
                || msg.contains("Could not pass event"))) {
            if (thrown == null && msg.contains("Could not pass event") && !msg.contains("DCEssentials") && !msg.contains("DCCosmetics")) {
                return false;
            }
            return true;
        }
        if (thrown != null) {
            for (StackTraceElement el : thrown.getStackTrace()) {
                if (el.getClassName().startsWith("dc.dc")) return true;
            }
            Throwable cause = thrown.getCause();
            if (cause != null) {
                for (StackTraceElement el : cause.getStackTrace()) {
                    if (el.getClassName().startsWith("dc.dc")) return true;
                }
            }
        }
        return loggerName != null && (loggerName.contains("DCEssentials") || loggerName.contains("DCCosmetics"));
    }

    private static String extractTopPluginFrame(Throwable t) {
        if (t == null) return "unknown";
        for (StackTraceElement el : t.getStackTrace()) {
            if (el.getClassName().startsWith("dc.dc")) {
                return el.getClassName().substring(el.getClassName().lastIndexOf('.') + 1)
                        + "." + el.getMethodName() + ":" + el.getLineNumber();
            }
        }
        if (t.getCause() != null) {
            for (StackTraceElement el : t.getCause().getStackTrace()) {
                if (el.getClassName().startsWith("dc.dc")) {
                    return el.getClassName().substring(el.getClassName().lastIndexOf('.') + 1)
                            + "." + el.getMethodName() + ":" + el.getLineNumber();
                }
            }
        }
        StackTraceElement[] st = t.getStackTrace();
        if (st.length > 0) {
            StackTraceElement top = st[0];
            return top.getClassName().substring(top.getClassName().lastIndexOf('.') + 1)
                    + "." + top.getMethodName() + ":" + top.getLineNumber();
        }
        return t.getClass().getSimpleName();
    }

    private static String formatStackSnippet(Throwable t, int maxLines) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        String[] lines = sw.toString().split("\\R");
        StringBuilder sb = new StringBuilder();
        int count = Math.min(maxLines, lines.length);
        for (int i = 0; i < count; i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines[i]);
        }
        return sb.toString();
    }

    private static String normalizeForFingerprint(String raw) {
        String s = UUID_PATTERN.matcher(raw).replaceAll("<uuid>");
        s = COORD_PATTERN.matcher(s).replaceAll("<xyz>");
        s = NUMBER_PATTERN.matcher(s).replaceAll("<n>");
        return s.trim();
    }

    private static String sha256Short(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                hex.append(String.format("%02x", hash[i]));
            }
            return hex.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private static String inferModule(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains(".forge.") || lower.contains("forge")) return "forge";
        if (lower.contains(".abyssal.") || lower.contains("abyssal")) return "abyssal";
        if (lower.contains(".guilds.") || lower.contains("bastion")) return "guilds";
        if (lower.contains(".teleportation.") || lower.contains("keystone")) return "teleportation";
        if (lower.contains(".pets.") || lower.contains("pet")) return "pets";
        if (lower.contains(".items.") || lower.contains("tooltip")) return "items";
        if (lower.contains(".randomscripts.") || lower.contains("slums") || lower.contains("casino") || lower.contains("port")) return "randomscripts";
        if (lower.contains(".npc.") || lower.contains("dossier")) return "npc";
        if (lower.contains(".rng.") || lower.contains("pity")) return "rng-pity";
        if (lower.contains(".clearance.") || lower.contains("dcxp")) return "clearance";
        if (lower.contains("database") || lower.contains("sqlite")) return "database";
        if (lower.contains("cosmetic") || lower.contains("profile") || lower.contains("customise")) return "cosmetics";
        return "core";
    }

    private static String safeLoggerSource(@Nullable String loggerName) {
        if (loggerName == null || loggerName.isBlank()) return "ServerLog";
        int dot = loggerName.lastIndexOf('.');
        return dot >= 0 ? loggerName.substring(dot + 1) : loggerName;
    }

    private static String safeMsg(@Nullable String s) {
        return s == null ? "null" : trimLen(s, 140);
    }

    private static String trimLen(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }
}
