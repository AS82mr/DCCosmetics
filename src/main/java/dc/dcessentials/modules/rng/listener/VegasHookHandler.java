package dc.dcessentials.modules.rng.listener;

import com.github.Shimado.vegasapi.VegasAPI;
import com.github.Shimado.vegasapi.api.CasinoGameModeRegister;
import com.github.Shimado.vegasapi.api.ChipUtil;
import com.github.Shimado.vegasapi.api.VictoryUtil;
import com.github.Shimado.vegasapi.instances.CasinoBet;
import com.github.Shimado.vegasapi.instances.CasinoGameMode;
import com.github.Shimado.vegasapi.interfaces.PlacedCasinoTable;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.DCMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authoritative Vegas VictoryUtil Hook:
 * - Intercepts VegasAPI.setVictoryUtil AND patches cached VictoryUtil fields inside
 *   Vegas main plugin, CasinoGameModeUtilImpl, TableHandler, InventoryHandler, and every CasinoGameMode.
 * - Resolves wagers using Vegas's own CommonUtil.getBetPrice + ChipUtil + moneyBet fallback.
 * - Enforces a strict $100 minimum staked wager gate so $1/$10/$50 micro-bets yield zero RNG XP.
 * - Scales rewards monotonically with stake size ($100 -> $500 -> $10k -> $140k+) where
 *   Victories (2.0x) and Bonuses (1.25x) strongly outpace Defeats (0.45x).
 * - Excludes P2P / zero-house-edge modes (Poker, Holdem, TicTacToe, Jackpot), Draws, and Free Spins.
 */
public class VegasHookHandler {

    public static final double MIN_WAGER_GATE = 100.0;

    private static volatile boolean victoryHookActive = false;
    private static volatile boolean loggedSummary = false;
    private static volatile boolean loggedPatchFailure = false;
    private static final Map<UUID, Long> LAST_HOOK_CALLBACK_MS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_NOTICE_MS = new ConcurrentHashMap<>();

    public static boolean isVictoryHookActive() {
        return victoryHookActive;
    }

    public static boolean wasRecentlyHookTriggered(UUID uuid, long windowMs) {
        if (uuid == null) return false;
        Long ts = LAST_HOOK_CALLBACK_MS.get(uuid);
        return ts != null && (System.currentTimeMillis() - ts) <= windowMs;
    }

    public static boolean isExcludedMode(CasinoGameMode gameMode) {
        if (gameMode == null || gameMode.getModeName() == null) return false;
        return isExcludedModeName(gameMode.getModeName());
    }

    public static boolean isExcludedModeName(String modeName) {
        if (modeName == null) return false;
        String mode = modeName.toUpperCase(Locale.ROOT);
        return mode.contains("POKER")
                || mode.contains("HOLDEM")
                || mode.contains("TICTACTOE")
                || mode.contains("JACKPOT");
    }

    public static void register() {
        try {
            VictoryUtil current = VegasAPI.getVictoryUtil();
            VegasVictoryHook hook = (current instanceof VegasVictoryHook existing)
                    ? existing
                    : new VegasVictoryHook(current);

            if (!(current instanceof VegasVictoryHook)) {
                VegasAPI.setVictoryUtil(hook);
            }

            List<String> patchedTargets = new ArrayList<>();
            int[] counts = patchInternalVegasFields(hook, patchedTargets);
            int newlyPatched = counts[0];
            int totalHooked = counts[1];
            victoryHookActive = totalHooked > 0;

            if (!loggedSummary || newlyPatched > 0) {
                loggedSummary = true;
                DCCosmetics.getInstance().getLogger().info(
                        "[DCEssentials] Hooked Vegas VictoryUtil (newlyPatched=" + newlyPatched
                                + ", activeTargets=" + totalHooked
                                + (patchedTargets.isEmpty() ? "" : " [" + String.join(", ", patchedTargets) + "]")
                                + "; $" + (int) MIN_WAGER_GATE + "+ wager gate & sqrt stake scaling active).");
            }
        } catch (Throwable t) {
            victoryHookActive = false;
            DCCosmetics.getInstance().getLogger().warning("[DCEssentials] Could not hook into Vegas VictoryUtil: " + t.getMessage());
        }
    }

    private static int[] patchInternalVegasFields(VegasVictoryHook hook, List<String> patchedTargets) {
        int newlyPatched = 0;
        int totalHooked = 0;
        Plugin vegas = Bukkit.getPluginManager().getPlugin("Vegas");
        if (vegas == null || !vegas.isEnabled()) return new int[]{0, 0};

        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());

        int[] rMain = injectVictoryUtilFields(vegas, hook, visited);
        newlyPatched += rMain[0];
        totalHooked += rMain[1];
        if (rMain[0] > 0) patchedTargets.add("VegasMain(" + rMain[0] + ")");

        for (String getter : new String[]{
                "getCasinoGameModeUtil", "getInvSession", "getTableHandler",
                "getInvHandler", "getConfigDataLoader", "getDecorationsHandler"
        }) {
            try {
                Object component = vegas.getClass().getMethod(getter).invoke(vegas);
                if (component != null) {
                    int[] rComp = injectVictoryUtilFields(component, hook, visited);
                    newlyPatched += rComp[0];
                    totalHooked += rComp[1];
                    if (rComp[0] > 0) patchedTargets.add(getter + "(" + rComp[0] + ")");
                }
            } catch (Throwable ignored) {}
        }

        try {
            CasinoGameModeRegister<?> reg = VegasAPI.getCasinoGameModeRegister();
            if (reg == null) {
                Object rawReg = vegas.getClass().getMethod("getCasinoGameModeRegister").invoke(vegas);
                if (rawReg instanceof CasinoGameModeRegister<?> r) reg = r;
            }
            if (reg != null && reg.getGames() != null) {
                for (Map.Entry<?, ?> entry : reg.getGames().entrySet()) {
                    Object game = entry.getValue();
                    if (game != null) {
                        int[] rGame = injectVictoryUtilFields(game, hook, visited);
                        newlyPatched += rGame[0];
                        totalHooked += rGame[1];
                        if (rGame[0] > 0) patchedTargets.add(String.valueOf(entry.getKey()));
                    }
                }
            }
        } catch (Throwable ignored) {}

        return new int[]{newlyPatched, totalHooked};
    }

    private static int[] injectVictoryUtilFields(Object target, VegasVictoryHook hook, Set<Object> visited) {
        if (target == null || !visited.add(target)) return new int[]{0, 0};
        int newlyPatched = 0;
        int totalHooked = 0;

        for (Class<?> cls = target.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
            for (Field f : cls.getDeclaredFields()) {
                if (VictoryUtil.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object cur = f.get(target);
                        if (cur instanceof VegasVictoryHook) {
                            totalHooked++;
                        } else {
                            f.set(target, hook);
                            newlyPatched++;
                            totalHooked++;
                        }
                    } catch (Throwable t) {
                        if (!loggedPatchFailure) {
                            loggedPatchFailure = true;
                            DCCosmetics.getInstance().getLogger().warning(
                                    "[DCEssentials] Failed patching Vegas VictoryUtil field on "
                                            + target.getClass().getSimpleName() + "." + f.getName()
                                            + " (VegasStats watchdog will handle payouts cleanly): " + t.getMessage());
                        }
                    }
                }
            }
        }
        return new int[]{newlyPatched, totalHooked};
    }

    private enum Outcome {
        VICTORY,
        BONUS,
        DEFEAT
    }

    public static class VegasVictoryHook implements VictoryUtil {

        private static final int[] CASINO_WIN_MILESTONES = {5, 15, 30, 75, 150, 300};

        private final VictoryUtil delegate;
        private final Map<UUID, DailyCounter> dailyHands = new ConcurrentHashMap<>();

        private static final class DailyCounter {
            LocalDate date;
            int hands;
            DailyCounter(LocalDate date, int hands) {
                this.date = date;
                this.hands = hands;
            }
        }

        public VegasVictoryHook(VictoryUtil delegate) {
            this.delegate = delegate;
        }

        private ChipUtil resolveChipUtil() {
            ChipUtil cu = VegasAPI.getChipUtil();
            if (cu != null) return cu;
            try {
                Plugin vegas = Bukkit.getPluginManager().getPlugin("Vegas");
                if (vegas != null) {
                    Object raw = vegas.getClass().getMethod("getChipUtil").invoke(vegas);
                    if (raw instanceof ChipUtil c) return c;
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private double resolveViaCommonUtil(CasinoBet b) {
            if (b == null) return 0.0;
            try {
                Plugin vegas = Bukkit.getPluginManager().getPlugin("Vegas");
                if (vegas != null) {
                    Object commonUtil = vegas.getClass().getMethod("getCommonUtil").invoke(vegas);
                    if (commonUtil != null) {
                        Method m = commonUtil.getClass().getMethod("getBetPrice", CasinoBet.class);
                        Object res = m.invoke(commonUtil, b);
                        if (res instanceof Number num) {
                            return Math.max(0.0, num.doubleValue());
                        }
                    }
                }
            } catch (Throwable ignored) {}
            return 0.0;
        }

        private double resolveBetValue(CasinoBet b) {
            if (b == null) return 0.0;
            double total = Math.max(0.0, b.getMoneyBet());
            if (b.getChipsBet() != null) {
                try {
                    ChipUtil cu = resolveChipUtil();
                    if (cu != null) {
                        total += Math.max(0.0, cu.getChipsPrice(b.getChipsBet()));
                    } else {
                        total += b.getChipsBet().getAmount() * 100.0;
                    }
                } catch (Throwable ignored) {
                    total += b.getChipsBet().getAmount() * 100.0;
                }
            }
            if (total <= 0.0) {
                total = resolveViaCommonUtil(b);
            }
            if (total <= 0.0 && b.getItemsBet() != null) {
                total = b.getItemsBet().getAmount() * 100.0;
            }
            return total;
        }

        private double sumBetsList(List<CasinoBet> bets) {
            if (bets == null || bets.isEmpty()) return 0.0;
            double sum = 0.0;
            for (CasinoBet b : bets) {
                if (b != null) {
                    if (b.isFreeSpin()) return -1.0;
                    sum += resolveBetValue(b);
                }
            }
            return sum;
        }

        private void notifyOncePerMinute(Player player, String msg) {
            if (player == null) return;
            long now = System.currentTimeMillis();
            Long last = LAST_NOTICE_MS.get(player.getUniqueId());
            if (last == null || (now - last) >= 60_000L) {
                LAST_NOTICE_MS.put(player.getUniqueId(), now);
                DCMessage.sendInfo(player, msg);
            }
        }

        private void handleProgression(Player player, CasinoBet bet, CasinoGameMode gameMode,
                                       Outcome outcome, double effectiveWager, double actualPayoutDollars) {
            if (player == null || !player.isOnline()) return;

            LAST_HOOK_CALLBACK_MS.put(player.getUniqueId(), System.currentTimeMillis());

            if (isExcludedMode(gameMode)) {
                return;
            }
            if (bet != null && bet.isFreeSpin()) {
                return;
            }

            double stake = effectiveWager;
            if (stake <= 0.0 && actualPayoutDollars > 0.0) {
                stake = actualPayoutDollars;
            }

            if (stake < MIN_WAGER_GATE) {
                if (stake > 0.0) {
                    notifyOncePerMinute(player,
                            "Casino stakes under &#FFFFFF$" + (int) MIN_WAGER_GATE
                                    + " &#BAE6FDdo not advance Casino RNG Convergence.");
                }
                return;
            }

            DailyCounter dc = dailyHands.compute(player.getUniqueId(), (uuid, old) -> {
                LocalDate today = LocalDate.now();
                if (old == null || !today.equals(old.date)) {
                    return new DailyCounter(today, 1);
                }
                old.hands++;
                return old;
            });

            double dimFactor = dc.hands <= 30 ? 1.0 : (dc.hands <= 100 ? 0.50 : 0.15);

            double basis = Math.max(stake, actualPayoutDollars);
            double scaledBase = Math.min(1200.0, 2.5 * Math.sqrt(basis));
            double outcomeMult = switch (outcome) {
                case VICTORY -> 2.0;
                case BONUS -> 1.25;
                case DEFEAT -> 0.45;
            };
            int finalXp = (int) Math.max(1, Math.round(scaledBase * outcomeMult * dimFactor));
            double boost = switch (outcome) {
                case VICTORY -> 25.0 * dimFactor;
                case BONUS -> 12.0 * dimFactor;
                case DEFEAT -> 0.0;
            };

            var rng = DCCosmetics.getInstance().getRngManager();
            if (rng != null) {
                rng.processAction(player, "casino", boost, finalXp, "casino", null);
            }
            var pity = DCCosmetics.getInstance().getPityManager();
            if (pity != null) {
                pity.processAction(player, "crates");
            }

            if (outcome == Outcome.VICTORY) {
                var dcXpSvc = DCCosmetics.getInstance().getDcXpService();
                if (dcXpSvc != null) {
                    dcXpSvc.incrementFeatCounter(player, "dir_casino_house_wins", 1,
                            CASINO_WIN_MILESTONES, 35, "Verified House Table Victory");
                }
            }
        }

        private Outcome resolveWinOrBonusOutcome(CasinoGameMode mode, double multiplier) {
            if (multiplier < 1.0 && mode != null && mode.isIfWinMultiplierLessThanOneConsiderAsBonus()) {
                return Outcome.BONUS;
            }
            return Outcome.VICTORY;
        }

        @Override
        public void victory(Player player, CasinoBet bet, CasinoGameMode gameMode, double multiplier, Location loc, UUID tableUuid) {
            double wager = resolveBetValue(bet);
            if (delegate != null) delegate.victory(player, bet, gameMode, multiplier, loc, tableUuid);
            if (wager <= 0.0) wager = resolveBetValue(bet);
            double payout = wager * Math.max(0.0, multiplier);
            handleProgression(player, bet, gameMode, resolveWinOrBonusOutcome(gameMode, multiplier), wager, payout);
        }

        @Override
        public void victory(Player player, CasinoBet bet, CasinoGameMode gameMode, double multiplier, PlacedCasinoTable table) {
            double wager = resolveBetValue(bet);
            if (delegate != null) delegate.victory(player, bet, gameMode, multiplier, table);
            if (wager <= 0.0) wager = resolveBetValue(bet);
            double payout = wager * Math.max(0.0, multiplier);
            handleProgression(player, bet, gameMode, resolveWinOrBonusOutcome(gameMode, multiplier), wager, payout);
        }

        @Override
        public void victory(Player player, CasinoBet bet, List<CasinoBet> wonBets, CasinoGameMode gameMode, Location loc) {
            double listValue = sumBetsList(wonBets);
            double wager = resolveBetValue(bet);
            if (delegate != null) delegate.victory(player, bet, wonBets, gameMode, loc);
            if (listValue < 0.0) return; // free spin present
            if (wager <= 0.0) wager = listValue;
            handleProgression(player, bet, gameMode, Outcome.VICTORY, wager, Math.max(wager, listValue));
        }

        @Override
        public void victory(Player player, CasinoBet bet, List<CasinoBet> wonBets, CasinoGameMode gameMode, PlacedCasinoTable table) {
            double listValue = sumBetsList(wonBets);
            double wager = resolveBetValue(bet);
            if (delegate != null) delegate.victory(player, bet, wonBets, gameMode, table);
            if (listValue < 0.0) return; // free spin present
            if (wager <= 0.0) wager = listValue;
            handleProgression(player, bet, gameMode, Outcome.VICTORY, wager, Math.max(wager, listValue));
        }

        @Override
        public void bonus(Player player, CasinoBet bet, CasinoGameMode gameMode, double multiplier, Location loc, UUID tableUuid) {
            double wager = resolveBetValue(bet);
            if (delegate != null) delegate.bonus(player, bet, gameMode, multiplier, loc, tableUuid);
            if (wager <= 0.0) wager = resolveBetValue(bet);
            double payout = wager * Math.max(0.0, multiplier);
            handleProgression(player, bet, gameMode, Outcome.BONUS, wager, payout);
        }

        @Override
        public void bonus(Player player, CasinoBet bet, CasinoGameMode gameMode, double multiplier, PlacedCasinoTable table) {
            double wager = resolveBetValue(bet);
            if (delegate != null) delegate.bonus(player, bet, gameMode, multiplier, table);
            if (wager <= 0.0) wager = resolveBetValue(bet);
            double payout = wager * Math.max(0.0, multiplier);
            handleProgression(player, bet, gameMode, Outcome.BONUS, wager, payout);
        }

        @Override
        public void defeat(Player player, CasinoBet bet, CasinoGameMode gameMode, Location loc, UUID tableUuid) {
            double wager = resolveBetValue(bet);
            if (delegate != null) delegate.defeat(player, bet, gameMode, loc, tableUuid);
            if (wager <= 0.0) wager = resolveBetValue(bet);
            handleProgression(player, bet, gameMode, Outcome.DEFEAT, wager, 0.0);
        }

        @Override
        public void defeat(Player player, CasinoBet bet, CasinoGameMode gameMode, PlacedCasinoTable table) {
            double wager = resolveBetValue(bet);
            if (delegate != null) delegate.defeat(player, bet, gameMode, table);
            if (wager <= 0.0) wager = resolveBetValue(bet);
            handleProgression(player, bet, gameMode, Outcome.DEFEAT, wager, 0.0);
        }

        @Override
        public void defeat(Player player, CasinoBet bet, CasinoGameMode gameMode, double lossMultiplierOrAmount, Location loc, UUID tableUuid) {
            double wager = resolveBetValue(bet);
            if (delegate != null) delegate.defeat(player, bet, gameMode, lossMultiplierOrAmount, loc, tableUuid);
            if (wager <= 0.0) wager = resolveBetValue(bet);
            double absExtra = lossMultiplierOrAmount < 0 ? Math.abs(lossMultiplierOrAmount) : 0.0;
            handleProgression(player, bet, gameMode, Outcome.DEFEAT, Math.max(wager, absExtra), 0.0);
        }

        @Override
        public void defeat(Player player, CasinoBet bet, CasinoGameMode gameMode, double lossMultiplierOrAmount, PlacedCasinoTable table) {
            double wager = resolveBetValue(bet);
            if (delegate != null) delegate.defeat(player, bet, gameMode, lossMultiplierOrAmount, table);
            if (wager <= 0.0) wager = resolveBetValue(bet);
            double absExtra = lossMultiplierOrAmount < 0 ? Math.abs(lossMultiplierOrAmount) : 0.0;
            handleProgression(player, bet, gameMode, Outcome.DEFEAT, Math.max(wager, absExtra), 0.0);
        }

        @Override
        public void draw(Player player, CasinoBet bet, CasinoGameMode gameMode) {
            if (delegate != null) delegate.draw(player, bet, gameMode);
            if (player != null) {
                LAST_HOOK_CALLBACK_MS.put(player.getUniqueId(), System.currentTimeMillis());
            }
        }
    }
}
