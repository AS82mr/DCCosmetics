package dc.dcessentials.core.placeholders;

import dc.dcessentials.core.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleFunction;

/**
 * Tracks per-player numeric metric changes (Money, Tesseract Energy, Timeline Heat, Microcharges)
 * and appends a colorized accumulation delta suffix such as {@code (+4)} or {@code (-250)} for
 * a short visibility window whenever a metric changes, before reverting cleanly to the base value.
 */
public final class MetricDeltaTracker {

    private static final long DEFAULT_WINDOW_MS = 5000L;
    private static final DecimalFormat WHOLE_FMT;
    private static final DecimalFormat DECIMAL_FMT;

    static {
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.US);
        WHOLE_FMT = new DecimalFormat("#,##0", symbols);
        DECIMAL_FMT = new DecimalFormat("#,##0.00", symbols);
    }

    private static final Map<String, TrackEntry> ENTRIES = new ConcurrentHashMap<>();

    // Cached Vault Economy reflection handles to avoid repeated lookups on frequent placeholder ticks
    private static volatile Object cachedVaultProvider = null;
    private static volatile Method cachedGetBalanceMethod = null;
    private static volatile long lastVaultProbeMs = 0L;

    private MetricDeltaTracker() {}

    private static final class TrackEntry {
        double lastVal;
        double activeDelta;
        long expiresAtMs;

        TrackEntry(double initialVal) {
            this.lastVal = initialVal;
        }
    }

    /**
     * Records the player's latest value for {@code metricKey} and formats either the plain base
     * value or {@code "<base> (<+delta>)"} while an active delta window has not expired.
     */
    public static String trackAndFormat(
            UUID playerId,
            String metricKey,
            double currentVal,
            double epsilon,
            boolean invertPolarity,
            DoubleFunction<String> valueFormatter,
            DoubleFunction<String> deltaMagFormatter
    ) {
        if (!Double.isFinite(currentVal)) {
            return valueFormatter.apply(0.0);
        }
        String baseText = valueFormatter.apply(currentVal);
        if (playerId == null || metricKey == null) {
            return baseText;
        }

        String mapKey = playerId + ":" + metricKey;
        TrackEntry entry = ENTRIES.get(mapKey);
        if (entry == null) {
            TrackEntry created = new TrackEntry(currentVal);
            TrackEntry raced = ENTRIES.putIfAbsent(mapKey, created);
            if (raced == null) {
                return baseText;
            }
            entry = raced;
        }

        long now = System.currentTimeMillis();
        double deltaToRender;
        synchronized (entry) {
            double stepDiff = currentVal - entry.lastVal;
            if (Math.abs(stepDiff) >= epsilon) {
                if (now < entry.expiresAtMs) {
                    entry.activeDelta += stepDiff;
                } else {
                    entry.activeDelta = stepDiff;
                }
                entry.lastVal = currentVal;
                if (Math.abs(entry.activeDelta) >= epsilon) {
                    entry.expiresAtMs = now + DEFAULT_WINDOW_MS;
                } else {
                    entry.activeDelta = 0.0;
                    entry.expiresAtMs = 0L;
                }
            } else if (now >= entry.expiresAtMs) {
                entry.activeDelta = 0.0;
            }

            if (now >= entry.expiresAtMs || Math.abs(entry.activeDelta) < epsilon) {
                return baseText;
            }
            deltaToRender = entry.activeDelta;
        }

        boolean positive = deltaToRender > 0.0;
        String sign = positive ? "+" : "-";
        String magnitude = deltaMagFormatter.apply(Math.abs(deltaToRender));

        // Heat rise is undesirable (coral red), whereas cooling is positive (emerald).
        boolean goodChange = invertPolarity ? !positive : positive;
        String deltaColor = goodChange ? "&#34D399" : "&#F87171";
        return ColorUtil.colorize(baseText + " " + deltaColor + "(" + sign + magnitude + ")");
    }

    /** Convenience wrapper for integer metrics such as Tesseract Energy, Heat, and Microcharges. */
    public static String trackInt(UUID playerId, String metricKey, long currentVal, boolean invertPolarity) {
        return trackAndFormat(
                playerId,
                metricKey,
                currentVal,
                1.0,
                invertPolarity,
                v -> String.valueOf(Math.round(v)),
                v -> String.valueOf(Math.round(v))
        );
    }

    /** Formats Vault currency cleanly (omits .00 for whole balances) with dynamic change tracking. */
    public static String trackCurrency(Player player) {
        if (player == null) return "0$";
        Double balance = queryVaultBalance(player);
        if (balance == null || !Double.isFinite(balance)) {
            return "0$";
        }
        return trackAndFormat(
                player.getUniqueId(),
                "balance",
                balance,
                0.01,
                false,
                MetricDeltaTracker::formatCurrencyValue,
                MetricDeltaTracker::formatNumberCompact
        );
    }

    /** Returns the player's current Vault balance formatted cleanly (e.g. {@code 3,200$}). */
    public static String formatCurrentBalance(Player player, boolean raw) {
        Double balance = queryVaultBalance(player);
        double val = (balance != null && Double.isFinite(balance)) ? balance : 0.0;
        if (raw) {
            return formatPlainNumber(val);
        }
        return formatCurrencyValue(val);
    }

    /** Returns {@code null} if Vault economy is unavailable or errors, preventing false negative deltas. */
    public static Double queryVaultBalance(Player player) {
        if (player == null) return null;
        try {
            if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) return null;
            Method getBal = cachedGetBalanceMethod;
            Object provider = cachedVaultProvider;
            long now = System.currentTimeMillis();
            if (getBal == null || provider == null || (now - lastVaultProbeMs) > 30000L) {
                lastVaultProbeMs = now;
                Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
                var rsp = Bukkit.getServicesManager().getRegistration(econClass);
                if (rsp != null && rsp.getProvider() != null) {
                    provider = rsp.getProvider();
                    getBal = econClass.getMethod("getBalance", OfflinePlayer.class);
                    cachedVaultProvider = provider;
                    cachedGetBalanceMethod = getBal;
                }
            }
            if (getBal != null && provider != null) {
                Object res = getBal.invoke(provider, player);
                if (res instanceof Number num) {
                    double d = num.doubleValue();
                    return Double.isFinite(d) ? d : null;
                }
            }
        } catch (Throwable ignored) {
            cachedVaultProvider = null;
            cachedGetBalanceMethod = null;
        }
        return null;
    }

    public static String formatCurrencyValue(double val) {
        return formatNumberCompact(val) + "$";
    }

    private static String formatNumberCompact(double val) {
        double rounded = Math.rint(val);
        if (Math.abs(val - rounded) < 0.005) {
            return WHOLE_FMT.format(Math.round(rounded));
        }
        return DECIMAL_FMT.format(val);
    }

    private static String formatPlainNumber(double val) {
        double rounded = Math.rint(val);
        if (Math.abs(val - rounded) < 0.005) {
            return String.valueOf(Math.round(rounded));
        }
        return String.format(Locale.US, "%.2f", val);
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId == null) return;
        String prefix = playerId + ":";
        ENTRIES.keySet().removeIf(k -> k.startsWith(prefix));
    }

    public static void clearAll() {
        ENTRIES.clear();
        cachedVaultProvider = null;
        cachedGetBalanceMethod = null;
    }
}
