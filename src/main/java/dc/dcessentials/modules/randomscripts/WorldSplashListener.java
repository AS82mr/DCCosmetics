package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.metadata.MetadataValue;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Triggers custom World Splash animations ({@code wsc_splash_water} / {@code wsc_splash_lava})
 * when players enter or plunge into water or lava.
 */
public class WorldSplashListener implements Listener {

    private static final long SPLASH_COOLDOWN_MS = 650L;

    private final DCCosmetics plugin;
    private final Map<UUID, Material> lastFootLiquid = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastSplashMs = new ConcurrentHashMap<>();

    public WorldSplashListener(DCCosmetics plugin) {
        this.plugin = plugin;
    }

    public void init() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void shutdown() {
        HandlerList.unregisterAll(this);
        lastFootLiquid.clear();
        lastSplashMs.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        lastFootLiquid.remove(uid);
        lastSplashMs.remove(uid);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || isVanished(player)) {
            lastFootLiquid.remove(player.getUniqueId());
            return;
        }
        Location to = event.getTo();
        Location from = event.getFrom();
        if (to == null || !to.getWorld().equals(from.getWorld())) return;

        Material toLiquid = resolveLiquidAt(to);
        Material prevLiquid = lastFootLiquid.put(player.getUniqueId(), toLiquid != null ? toLiquid : Material.AIR);

        if (toLiquid == null || (prevLiquid != null && prevLiquid != Material.AIR)) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) return;

        double dy = to.getY() - from.getY();
        double horizSq = (to.getX() - from.getX()) * (to.getX() - from.getX())
                + (to.getZ() - from.getZ()) * (to.getZ() - from.getZ());
        if (dy > -0.04 && player.getFallDistance() < 0.35f && horizSq < 0.015) {
            return;
        }

        long now = System.currentTimeMillis();
        Long prevAt = lastSplashMs.get(player.getUniqueId());
        if (prevAt != null && now - prevAt < SPLASH_COOLDOWN_MS) return;
        lastSplashMs.put(player.getUniqueId(), now);

        Location surface = findLiquidSurface(to, toLiquid);
        String mobId = toLiquid == Material.LAVA ? "wsc_splash_lava" : "wsc_splash_water";
        MythicSplashBridge.spawn(mobId, surface);
    }

    private static Material resolveLiquidAt(Location loc) {
        Block feet = loc.getBlock();
        Material t = feet.getType();
        if (t == Material.WATER || t == Material.LAVA) return t;
        if (feet.getBlockData() instanceof org.bukkit.block.data.Waterlogged wl && wl.isWaterlogged()) {
            return Material.WATER;
        }
        return null;
    }

    private static Location findLiquidSurface(Location origin, Material liquid) {
        Block block = origin.getBlock();
        for (int i = 0; i < 4; i++) {
            Block above = block.getRelative(0, 1, 0);
            if (above.getType() != liquid) break;
            block = above;
        }
        return new Location(origin.getWorld(), origin.getX(), block.getY() + 0.05, origin.getZ(), 0f, 0f);
    }

    private static boolean isVanished(Player player) {
        for (MetadataValue meta : player.getMetadata("vanished")) {
            if (meta.asBoolean()) return true;
        }
        return false;
    }

    private static final class MythicSplashBridge {
        static void spawn(String mobId, Location loc) {
            try {
                if (MythicBukkit.inst() == null || MythicBukkit.inst().getMobManager() == null) return;
                ActiveMob am = MythicBukkit.inst().getMobManager().spawnMob(mobId, loc);
                if (am != null && am.getEntity() != null) {
                    Entity bukkit = am.getEntity().getBukkitEntity();
                    if (bukkit != null) {
                        bukkit.addScoreboardTag("dce_world_splash");
                    }
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
