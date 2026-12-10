package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Ambient wildlife spawner for the {@code highlands} world.
 * Spawns LittleRoom Bulbs ({@code bulb_*}) and Nog's Beavers ({@code nm_beaver})
 * dynamically near active players without modifying global MythicMobs RandomSpawning settings.
 */
public class HighlandsWildlifeService {

    public static final String TAG_WILDLIFE = "dce_wildlife_highlands";
    public static final String TAG_BULB = "dce_wildlife_bulb";
    public static final String TAG_BEAVER = "dce_wildlife_beaver";

    private final DCCosmetics plugin;
    private final File configFile;

    private boolean enabled = true;
    private String worldName = "highlands";
    private long checkIntervalTicks = 100L;
    private double despawnDistance = 84.0;

    private boolean bulbsEnabled = true;
    private int bulbsMaxPerPlayer = 4;
    private int bulbsMaxWorld = 28;
    private double bulbsMinRadius = 14.0;
    private double bulbsMaxRadius = 40.0;

    private boolean beaversEnabled = true;
    private int beaversMaxPerPlayer = 2;
    private int beaversMaxWorld = 14;
    private double beaversMinRadius = 14.0;
    private double beaversMaxRadius = 38.0;

    private BukkitTask task;
    private final Set<UUID> activeBulbs = new HashSet<>();
    private final Set<UUID> activeBeavers = new HashSet<>();

    public HighlandsWildlifeService(DCCosmetics plugin) {
        this.plugin = plugin;
        this.configFile = new File(plugin.getDataFolder(), "wildlife_highlands.yml");
    }

    public void init() {
        loadConfig();
        cleanupExistingTaggedMobs();
        if (task != null) task.cancel();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 80L, checkIntervalTicks);
    }

    public void loadConfig() {
        if (!configFile.exists()) {
            saveDefaultConfig();
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
        this.enabled = cfg.getBoolean("enabled", true);
        this.worldName = cfg.getString("world", "highlands");
        this.checkIntervalTicks = Math.max(40L, cfg.getLong("check_interval_ticks", 100L));
        this.despawnDistance = Math.max(48.0, cfg.getDouble("despawn_distance", 84.0));

        this.bulbsEnabled = cfg.getBoolean("bulbs.enabled", true);
        this.bulbsMaxPerPlayer = Math.max(0, Math.min(12, cfg.getInt("bulbs.max_per_player", 4)));
        this.bulbsMaxWorld = Math.max(0, Math.min(80, cfg.getInt("bulbs.max_world", 28)));
        this.bulbsMinRadius = Math.max(8.0, cfg.getDouble("bulbs.min_radius", 14.0));
        this.bulbsMaxRadius = Math.max(bulbsMinRadius + 4.0, cfg.getDouble("bulbs.max_radius", 40.0));

        this.beaversEnabled = cfg.getBoolean("beavers.enabled", true);
        this.beaversMaxPerPlayer = Math.max(0, Math.min(8, cfg.getInt("beavers.max_per_player", 2)));
        this.beaversMaxWorld = Math.max(0, Math.min(40, cfg.getInt("beavers.max_world", 14)));
        this.beaversMinRadius = Math.max(8.0, cfg.getDouble("beavers.min_radius", 14.0));
        this.beaversMaxRadius = Math.max(beaversMinRadius + 4.0, cfg.getDouble("beavers.max_radius", 38.0));

        if (task != null) {
            task.cancel();
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, checkIntervalTicks, checkIntervalTicks);
        }
    }

    private void saveDefaultConfig() {
        File parent = configFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("enabled", enabled);
        cfg.set("world", worldName);
        cfg.set("check_interval_ticks", checkIntervalTicks);
        cfg.set("despawn_distance", despawnDistance);
        cfg.set("bulbs.enabled", bulbsEnabled);
        cfg.set("bulbs.max_per_player", bulbsMaxPerPlayer);
        cfg.set("bulbs.max_world", bulbsMaxWorld);
        cfg.set("bulbs.min_radius", bulbsMinRadius);
        cfg.set("bulbs.max_radius", bulbsMaxRadius);
        cfg.set("beavers.enabled", beaversEnabled);
        cfg.set("beavers.max_per_player", beaversMaxPerPlayer);
        cfg.set("beavers.max_world", beaversMaxWorld);
        cfg.set("beavers.min_radius", beaversMinRadius);
        cfg.set("beavers.max_radius", beaversMaxRadius);
        try {
            cfg.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[Wildlife] Failed saving wildlife_highlands.yml: " + e.getMessage());
        }
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        despawnTracked(activeBulbs);
        despawnTracked(activeBeavers);
        cleanupExistingTaggedMobs();
    }

    private void cleanupExistingTaggedMobs() {
        World world = Bukkit.getWorld(worldName);
        if (world == null) return;
        for (Entity e : world.getEntities()) {
            if (e.getScoreboardTags().contains(TAG_WILDLIFE)) {
                e.remove();
            }
        }
    }

    private void despawnTracked(Set<UUID> ids) {
        for (UUID uid : ids) {
            Entity e = Bukkit.getEntity(uid);
            if (e != null && e.isValid()) {
                e.remove();
            }
        }
        ids.clear();
    }

    private void tick() {
        if (!enabled || !Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) return;
        World world = Bukkit.getWorld(worldName);
        if (world == null) return;

        List<Player> players = new ArrayList<>();
        for (Player p : world.getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            players.add(p);
        }
        if (players.isEmpty()) {
            despawnTracked(activeBulbs);
            despawnTracked(activeBeavers);
            return;
        }

        double despawnSq = despawnDistance * despawnDistance;
        pruneTracked(activeBulbs, world, players, despawnSq);
        pruneTracked(activeBeavers, world, players, despawnSq);

        if (bulbsEnabled && activeBulbs.size() < bulbsMaxWorld) {
            for (Player player : players) {
                if (activeBulbs.size() >= bulbsMaxWorld) break;
                if (countNearby(activeBulbs, player.getLocation(), 52.0) < bulbsMaxPerPlayer) {
                    trySpawnBulbNear(world, player);
                }
            }
        }

        if (beaversEnabled && activeBeavers.size() < beaversMaxWorld) {
            for (Player player : players) {
                if (activeBeavers.size() >= beaversMaxWorld) break;
                if (countNearby(activeBeavers, player.getLocation(), 52.0) < beaversMaxPerPlayer) {
                    trySpawnBeaverNear(world, player);
                }
            }
        }
    }

    private void pruneTracked(Set<UUID> tracked, World world, List<Player> players, double despawnSq) {
        Iterator<UUID> it = tracked.iterator();
        while (it.hasNext()) {
            Entity e = Bukkit.getEntity(it.next());
            if (e == null || !e.isValid() || !e.getWorld().equals(world)) {
                it.remove();
                continue;
            }
            boolean nearAny = false;
            Location loc = e.getLocation();
            for (Player p : players) {
                if (p.getLocation().distanceSquared(loc) <= despawnSq) {
                    nearAny = true;
                    break;
                }
            }
            if (!nearAny) {
                e.remove();
                it.remove();
            }
        }
    }

    private int countNearby(Set<UUID> tracked, Location center, double radius) {
        double rSq = radius * radius;
        int count = 0;
        for (UUID uid : tracked) {
            Entity e = Bukkit.getEntity(uid);
            if (e != null && e.isValid() && e.getWorld().equals(center.getWorld())
                    && e.getLocation().distanceSquared(center) <= rSq) {
                count++;
            }
        }
        return count;
    }

    private void trySpawnBulbNear(World world, Player player) {
        Location spot = findSurfaceSpot(world, player.getLocation(), bulbsMinRadius, bulbsMaxRadius, false);
        if (spot == null) return;
        String mobId = chooseBulbVariant(spot.getBlock().getBiome());
        Entity spawned = MythicMobBridge.spawn(mobId, spot);
        if (spawned != null) {
            spawned.addScoreboardTag(TAG_WILDLIFE);
            spawned.addScoreboardTag(TAG_BULB);
            activeBulbs.add(spawned.getUniqueId());
        }
    }

    private void trySpawnBeaverNear(World world, Player player) {
        Location spot = findSurfaceSpot(world, player.getLocation(), beaversMinRadius, beaversMaxRadius, true);
        if (spot == null) return;
        Entity spawned = MythicMobBridge.spawn("nm_beaver", spot);
        if (spawned != null) {
            spawned.addScoreboardTag(TAG_WILDLIFE);
            spawned.addScoreboardTag(TAG_BEAVER);
            activeBeavers.add(spawned.getUniqueId());
        }
    }

    private @Nullable Location findSurfaceSpot(World world, Location center, double minR, double maxR, boolean preferWaterEdge) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        Location fallback = null;
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = rng.nextDouble(0.0, Math.PI * 2.0);
            double dist = rng.nextDouble(minR, maxR);
            int x = (int) Math.floor(center.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(center.getZ() + Math.sin(angle) * dist);
            if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;

            int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            if (y < 52 || y > world.getMaxHeight() - 6) continue;

            Block ground = world.getBlockAt(x, y, z);
            if (!isNaturalSurface(ground.getType())) continue;

            Block head1 = world.getBlockAt(x, y + 1, z);
            Block head2 = world.getBlockAt(x, y + 2, z);
            if (!head1.isPassable() || head1.isLiquid() || !head2.isPassable() || head2.isLiquid()) continue;

            Location candidate = new Location(world, x + 0.5, y + 1.0, z + 0.5, rng.nextFloat(0f, 360f), 0f);
            if (!preferWaterEdge) return candidate;

            if (hasNearbyWater(world, x, y, z, 6)) {
                return candidate;
            }
            if (fallback == null) {
                fallback = candidate;
            }
        }
        return preferWaterEdge && isRiverOrForestBiome(center.getBlock().getBiome()) ? fallback : null;
    }

    private static boolean hasNearbyWater(World world, int cx, int cy, int cz, int radius) {
        for (int dx = -radius; dx <= radius; dx += 2) {
            for (int dz = -radius; dz <= radius; dz += 2) {
                for (int dy = -2; dy <= 1; dy++) {
                    if (world.getBlockAt(cx + dx, cy + dy, cz + dz).getType() == Material.WATER) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isNaturalSurface(Material m) {
        if (!m.isSolid() || m.isInteractable()) return false;
        return switch (m) {
            case GRASS_BLOCK, DIRT, COARSE_DIRT, ROOTED_DIRT, PODZOL, MOSS_BLOCK,
                    SAND, RED_SAND, GRAVEL, CLAY, MUD, SNOW_BLOCK, MYCELIUM, STONE -> true;
            default -> false;
        };
    }

    private static boolean isRiverOrForestBiome(Biome biome) {
        String key = biome.getKey().getKey();
        return key.contains("river") || key.contains("forest") || key.contains("swamp")
                || key.contains("taiga") || key.contains("birch") || key.contains("meadow");
    }

    private static String chooseBulbVariant(Biome biome) {
        String key = biome.getKey().getKey();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        if (key.contains("desert") || key.contains("badlands") || key.contains("savanna")) {
            return rng.nextDouble() < 0.72 ? "bulb_cacti" : "bulb_sunflower";
        }
        if (key.contains("mushroom") || key.contains("dark_forest") || key.contains("swamp") || key.contains("lush")) {
            return rng.nextDouble() < 0.60 ? "bulb_shroom" : "bulb_fungi";
        }
        if (key.contains("sunflower") || key.contains("cherry") || key.contains("flower")) {
            return rng.nextDouble() < 0.65 ? "bulb_sunflower" : "bulb_sprig";
        }
        int roll = rng.nextInt(100);
        if (roll < 42) return "bulb_sprig";
        if (roll < 66) return "bulb_sunflower";
        if (roll < 84) return "bulb_shroom";
        if (roll < 95) return "bulb_fungi";
        return "bulb_wither";
    }

    private static final class MythicMobBridge {
        static @Nullable Entity spawn(String mobId, Location loc) {
            try {
                if (MythicBukkit.inst() == null || MythicBukkit.inst().getMobManager() == null) return null;
                ActiveMob am = MythicBukkit.inst().getMobManager().spawnMob(mobId, loc);
                return am != null && am.getEntity() != null ? am.getEntity().getBukkitEntity() : null;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }
}
