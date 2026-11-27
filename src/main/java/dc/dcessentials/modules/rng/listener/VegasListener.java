package dc.dcessentials.modules.rng.listener;

import dc.dccosmetics.DCCosmetics;
import org.bukkit.Bukkit;
import org.bukkit.event.Listener;
import org.bukkit.scheduler.BukkitTask;

public class VegasListener implements Listener {

    private static BukkitTask monitorTask = null;

    public static void registerIfAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vegas")) {
            return;
        }
        try {
            Class.forName("com.github.Shimado.vegasapi.api.VictoryUtil");
            VegasHookHandler.register();
            VegasPlaceholderTracker.start();
            if (DCCosmetics.getInstance().isEnabled()) {
                Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), VegasHookHandler::register, 40L);
                if (monitorTask != null) {
                    monitorTask.cancel();
                }
                // Periodically re-verify VictoryUtil fields in case /vegas reload re-instantiates games
                monitorTask = Bukkit.getScheduler().runTaskTimer(
                        DCCosmetics.getInstance(), VegasHookHandler::register, 200L, 200L);
            }
        } catch (ClassNotFoundException e) {
            DCCosmetics.getInstance().getLogger().info("[DCEssentials] Vegas API classes not found; skipping Vegas hook.");
        } catch (Throwable t) {
            DCCosmetics.getInstance().getLogger().warning("[DCEssentials] Could not hook into Vegas: " + t.getMessage());
        }
    }
}
