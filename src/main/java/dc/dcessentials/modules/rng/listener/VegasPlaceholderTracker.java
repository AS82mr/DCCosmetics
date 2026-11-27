package dc.dcessentials.modules.rng.listener;

import com.github.Shimado.vegasapi.VegasAPI;
import com.github.Shimado.vegasapi.api.DataStorage;
import com.github.Shimado.vegasapi.instances.stats.CasinoGameModeStats;
import com.github.Shimado.vegasapi.instances.stats.PlayerStats;
import dc.dccosmetics.DCCosmetics;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Always-on Vegas Stats Watchdog & Guaranteed Fallback:
 * - Never stopped by VegasHookHandler; dedupes cleanly whenever VegasVictoryHook fired within 5s.
 * - Reads exact unformatted double/int stats directly from VegasAPI.getDataStorage().getPlayerStats(uuid)
 *   first (immune to Vegas "Currency format enabled: true" $1.5K PAPI formatting), with suffix-aware
 *   PlaceholderAPI parsing as secondary fallback.
 * - Excludes P2P / zero-edge modes (Poker, Holdem, TicTacToe, Jackpot) via per-mode stats delta.
 */
public class VegasPlaceholderTracker implements Listener {

    private static final int[] CASINO_WIN_MILESTONES = {5, 15, 30, 75, 150, 300};
    private static final Pattern MONEY_TOKEN_PATTERN = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)\\s*([kKmMbBtT]?)");

    private static class VegasSnapshot {
        int victories;
        int defeats;
        int bonuses;
        int draws;
        double wonMoney;
        double lostMoney;
        final Map<String, Integer> modeGames = new HashMap<>();

        VegasSnapshot(int v, int d, int b, int dr, double won, double lost, Map<String, Integer> modes) {
            this.victories = v;
            this.defeats = d;
            this.bonuses = b;
            this.draws = dr;
            this.wonMoney = won;
            this.lostMoney = lost;
            if (modes != null) {
                this.modeGames.putAll(modes);
            }
        }
    }

    private static final Map<UUID, VegasSnapshot> snapshots = new ConcurrentHashMap<>();
    private static volatile BukkitTask periodicTask = null;
    private static volatile boolean eventsRegistered = false;

    public static synchronized void start() {
        if (!eventsRegistered) {
            Bukkit.getPluginManager().registerEvents(new VegasPlaceholderTracker(), DCCosmetics.getInstance());
            eventsRegistered = true;
        }

        if (periodicTask != null && !periodicTask.isCancelled()) {
            return;
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            samplePlayer(p, true);
        }

        periodicTask = Bukkit.getScheduler().runTaskTimer(
                DCCosmetics.getInstance(),
                () -> {
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        samplePlayer(p, false);
                    }
                },
                20L, 20L
        );

        DCCosmetics.getInstance().getLogger().info("[DCEssentials] VegasStats Watchdog active (1s live deduped poll).");
    }

    public static synchronized void stop() {
        if (periodicTask != null) {
            periodicTask.cancel();
            periodicTask = null;
        }
        snapshots.clear();
    }

    /**
     * Samples player's Vegas stats and awards RNG progress only when VegasVictoryHook did not
     * already handle the round in the last 5 seconds.
     */
    public static void samplePlayer(Player player, boolean initOnly) {
        if (player == null || !player.isOnline()) return;

        UUID uuid = player.getUniqueId();
        try {
            int curV;
            int curD;
            int curB;
            int curDr;
            double curWon;
            double curLost;
            Map<String, Integer> curModes = new HashMap<>();

            PlayerStats direct = resolveDirectStats(uuid);
            if (direct != null) {
                curV = direct.getVictories();
                curD = direct.getDefeats();
                curB = direct.getBonuses();
                curDr = direct.getDraws();
                curWon = direct.getWonMoney();
                curLost = direct.getLostMoney();
                Map<String, CasinoGameModeStats> gameMap = direct.getCasinoGameStats();
                if (gameMap != null) {
                    for (Map.Entry<String, CasinoGameModeStats> e : gameMap.entrySet()) {
                        if (e.getKey() != null && e.getValue() != null) {
                            curModes.put(e.getKey().toUpperCase(Locale.ROOT), e.getValue().getGamesPlayed());
                        }
                    }
                }
            } else {
                if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") == null) return;
                String vStr = PlaceholderAPI.setPlaceholders(player, "%vegas_victories%");
                if (vStr == null || vStr.contains("%vegas_")) return;
                String dStr = PlaceholderAPI.setPlaceholders(player, "%vegas_defeats%");
                String bStr = PlaceholderAPI.setPlaceholders(player, "%vegas_bonuses%");
                String drStr = PlaceholderAPI.setPlaceholders(player, "%vegas_draws%");
                String wStr = PlaceholderAPI.setPlaceholders(player, "%vegas_won_money%");
                String lStr = PlaceholderAPI.setPlaceholders(player, "%vegas_lost_money%");

                curV = (int) Math.round(parseFormattedNumber(vStr));
                curD = (int) Math.round(parseFormattedNumber(dStr));
                curB = (int) Math.round(parseFormattedNumber(bStr));
                curDr = (int) Math.round(parseFormattedNumber(drStr));
                curWon = parseFormattedNumber(wStr);
                curLost = parseFormattedNumber(lStr);
            }

            VegasSnapshot old = snapshots.get(uuid);
            if (old == null || initOnly) {
                snapshots.put(uuid, new VegasSnapshot(curV, curD, curB, curDr, curWon, curLost, curModes));
                return;
            }

            // Guard against async SQLite load spike after login (0 -> historical total)
            if (old.victories == 0 && old.defeats == 0 && old.bonuses == 0
                    && (curV > 3 || curD > 3 || curB > 3)) {
                updateSnapshot(old, curV, curD, curB, curDr, curWon, curLost, curModes);
                return;
            }

            // Dedup: direct VegasVictoryHook already handled this round
            if (VegasHookHandler.wasRecentlyHookTriggered(uuid, 5000L)) {
                updateSnapshot(old, curV, curD, curB, curDr, curWon, curLost, curModes);
                return;
            }

            // Exclude if all newly completed games were excluded P2P modes (Poker/Holdem/TicTacToe/Jackpot)
            if (!curModes.isEmpty() && onlyExcludedModesAdvanced(old.modeGames, curModes)) {
                updateSnapshot(old, curV, curD, curB, curDr, curWon, curLost, curModes);
                return;
            }

            var rng = DCCosmetics.getInstance().getRngManager();
            var pity = DCCosmetics.getInstance().getPityManager();
            var dcXpSvc = DCCosmetics.getInstance().getDcXpService();

            if (curV > old.victories) {
                int deltaV = Math.min(3, curV - old.victories);
                double deltaWon = Math.max(0.0, curWon - old.wonMoney);
                if (deltaWon >= 50.0) {
                    int baseXp = (int) Math.min(1200, Math.round(2.5 * Math.sqrt(deltaWon)));
                    int finalXp = (int) Math.max(1, Math.round(baseXp * 2.0 * deltaV));
                    if (rng != null) rng.processAction(player, "casino", 25.0, finalXp, "casino", null);
                    if (pity != null) pity.processAction(player, "crates");
                    if (dcXpSvc != null) {
                        dcXpSvc.incrementFeatCounter(player, "dir_casino_house_wins", deltaV,
                                CASINO_WIN_MILESTONES, 35, "Verified House Table Victory");
                    }
                }
            }

            if (curD > old.defeats) {
                int deltaD = Math.min(3, curD - old.defeats);
                double deltaLost = Math.max(0.0, curLost - old.lostMoney);
                if (deltaLost >= VegasHookHandler.MIN_WAGER_GATE) {
                    int baseXp = (int) Math.min(540, Math.round(2.5 * Math.sqrt(deltaLost) * 0.45)) * deltaD;
                    if (rng != null) rng.processAction(player, "casino", 0.0, Math.max(1, baseXp), "casino", null);
                    if (pity != null) pity.processAction(player, "crates");
                }
            }

            if (curB > old.bonuses) {
                int deltaB = Math.min(3, curB - old.bonuses);
                double deltaWon = Math.max(0.0, curWon - old.wonMoney);
                if (deltaWon >= 50.0) {
                    int xp = (int) Math.min(1500, Math.round(2.5 * Math.sqrt(deltaWon) * 1.25)) * deltaB;
                    if (rng != null) rng.processAction(player, "casino", 12.0, Math.max(1, xp), "casino", null);
                    if (pity != null) pity.processAction(player, "crates");
                }
            }

            updateSnapshot(old, curV, curD, curB, curDr, curWon, curLost, curModes);
        } catch (Throwable ignored) {}
    }

    private static PlayerStats resolveDirectStats(UUID uuid) {
        try {
            DataStorage ds = VegasAPI.getDataStorage();
            return ds != null ? ds.getPlayerStats(uuid) : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean onlyExcludedModesAdvanced(Map<String, Integer> oldModes, Map<String, Integer> curModes) {
        boolean anyAllowed = false;
        boolean anyExcluded = false;
        for (Map.Entry<String, Integer> e : curModes.entrySet()) {
            int prev = oldModes.getOrDefault(e.getKey(), 0);
            if (e.getValue() > prev) {
                if (VegasHookHandler.isExcludedModeName(e.getKey())) {
                    anyExcluded = true;
                } else {
                    anyAllowed = true;
                }
            }
        }
        return anyExcluded && !anyAllowed;
    }

    private static void updateSnapshot(VegasSnapshot s, int v, int d, int b, int dr,
                                       double won, double lost, Map<String, Integer> modes) {
        s.victories = v;
        s.defeats = d;
        s.bonuses = b;
        s.draws = dr;
        s.wonMoney = won;
        s.lostMoney = lost;
        if (modes != null && !modes.isEmpty()) {
            s.modeGames.clear();
            s.modeGames.putAll(modes);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> samplePlayer(event.getPlayer(), true), 40L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        snapshots.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> samplePlayer(player, false), 5L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> samplePlayer(player, false), 6L);
    }

    static double parseFormattedNumber(String s) {
        if (s == null || s.isBlank()) return 0.0;
        String cleaned = s.replace(",", "").replace("$", "").trim();
        try {
            return Double.parseDouble(cleaned);
        } catch (NumberFormatException ignored) {}

        Matcher m = MONEY_TOKEN_PATTERN.matcher(cleaned);
        if (!m.find()) return 0.0;
        try {
            double val = Double.parseDouble(m.group(1));
            String suffix = m.group(2).toUpperCase(Locale.ROOT);
            return switch (suffix) {
                case "K" -> val * 1_000.0;
                case "M" -> val * 1_000_000.0;
                case "B" -> val * 1_000_000_000.0;
                case "T" -> val * 1_000_000_000_000.0;
                default -> val;
            };
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }
}
