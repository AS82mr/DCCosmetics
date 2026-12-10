package dc.dcessentials.modules.diagnostics;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Deduplicated diagnostic finding captured by the GUI crawler, simultaneous timing fuzzer,
 * sandbox DB stress test, or live server exception radar.
 */
public final class BugFinding {

    public enum Severity {
        CRITICAL(4),
        HIGH(3),
        MEDIUM(2),
        LOW(1),
        INFO(0);

        private final int weight;

        Severity(int weight) {
            this.weight = weight;
        }

        public int getWeight() {
            return weight;
        }
    }

    public enum Category {
        EXCEPTION,
        LOG_ERROR,
        GUI_OPEN_ERROR,
        GUI_CLICK_ERROR,
        GUI_DRAG_LEAK,
        GUI_SLOT_LEAK,
        GUI_DEAD_BUTTON,
        DB_SANDBOX_RACE,
        ITEM_ROUNDTRIP,
        TOOLTIP_RENDER,
        COMMAND_FUZZ,
        WORLD_WATCHDOG
    }

    private final String fingerprint;
    private final Severity severity;
    private final Category category;
    private final String module;
    private final String source;
    private final String summary;
    private final String reproHint;
    private final String stackSnippet;
    private final long firstSeenMs;
    private volatile long lastSeenMs;
    private final AtomicInteger occurrences;

    public BugFinding(
            String fingerprint,
            Severity severity,
            Category category,
            String module,
            String source,
            String summary,
            String reproHint,
            String stackSnippet,
            long firstSeenMs,
            long lastSeenMs,
            int initialCount
    ) {
        this.fingerprint = fingerprint;
        this.severity = severity;
        this.category = category;
        this.module = module;
        this.source = source;
        this.summary = summary;
        this.reproHint = reproHint;
        this.stackSnippet = stackSnippet;
        this.firstSeenMs = firstSeenMs;
        this.lastSeenMs = lastSeenMs;
        this.occurrences = new AtomicInteger(Math.max(1, initialCount));
    }

    public void recordHit(long nowMs) {
        this.lastSeenMs = nowMs;
        this.occurrences.incrementAndGet();
    }

    public String getFingerprint() { return fingerprint; }
    public Severity getSeverity() { return severity; }
    public Category getCategory() { return category; }
    public String getModule() { return module; }
    public String getSource() { return source; }
    public String getSummary() { return summary; }
    public String getReproHint() { return reproHint; }
    public String getStackSnippet() { return stackSnippet; }
    public long getFirstSeenMs() { return firstSeenMs; }
    public long getLastSeenMs() { return lastSeenMs; }
    public int getOccurrences() { return occurrences.get(); }
}
