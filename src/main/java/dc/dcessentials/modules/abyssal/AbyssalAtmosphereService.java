package dc.dcessentials.modules.abyssal;

import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.DCMessage;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Biome;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages Abyssal Fever-Dream atmosphere (zero nausea):
 * <ul>
 *     <li>ProtocolLib packet-based {@code ItemDisplay} faux volumetric mist rings (`10m`/`20m`/`34m`) &amp; drifting `64x64` smoke puffs (Iris &amp; Fullbright safe).</li>
 *     <li>12-tick Paper particle haze drift in a 14-block radius (`extra: 0.005`).</li>
 *     <li>ModelEngine volumetric God Ray anchors (`abyssal_godray_cone` / `abyssal_godray_cross`).</li>
 *     <li>Smooth ±2% 8s sine-wave FOV breathing (`Attribute.MOVEMENT_SPEED`), low cave/beacon ambient layering (`0.15-0.25` vol @ `0.55-0.65` pitch), Moon Gravity, and fast Sneak descent.</li>
 * </ul>
 */
public class AbyssalAtmosphereService {

    public static final class GodRayAnchor {
        public final String id;
        public final String blueprintId;
        public final String worldName;
        public final double x, y, z;
        public final float yaw;
        public final double scale;

        public GodRayAnchor(String id, String blueprintId, String worldName,
                            double x, double y, double z, float yaw, double scale) {
            this.id = id;
            this.blueprintId = blueprintId;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.scale = scale;
        }

        public @Nullable Location toLocation() {
            World w = Bukkit.getWorld(worldName);
            return w != null ? new Location(w, x, y, z, yaw, 0.0f) : null;
        }
    }

    private static final Particle.DustOptions HAZE_INDIGO = new Particle.DustOptions(Color.fromRGB(76, 54, 148), 2.1f);
    private static final Particle.DustOptions HAZE_LAVENDER = new Particle.DustOptions(Color.fromRGB(139, 92, 246), 1.65f);
    private static final Particle.DustOptions HAZE_CYAN_DREAM = new Particle.DustOptions(Color.fromRGB(168, 204, 240), 1.45f);

    private final DCCosmetics plugin;
    private final AbyssalConfig config;
    private final AbyssalAudioEngine audioEngine;
    private final AbyssalHazePacketRenderer hazeRenderer;
    private final File raysFile;

    private final NamespacedKey gravityModifierKey;
    private final NamespacedKey jumpModifierKey;
    private final NamespacedKey safeFallModifierKey;
    private final NamespacedKey fallDamageModifierKey;
    private final NamespacedKey speedBreathModifierKey;

    private final Map<UUID, Long> nextAmbientEchoMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> nextCaveBeaconMs = new ConcurrentHashMap<>();
    private final Set<UUID> activePhysicsPlayers = ConcurrentHashMap.newKeySet();

    private final Map<String, GodRayAnchor> rayAnchors = new LinkedHashMap<>();
    private final Map<String, AbyssalModelBridge.RayHandle> spawnedRays = new ConcurrentHashMap<>();

    private BukkitTask movementAndFxTask;
    private int tickStep = 0;

    public AbyssalAtmosphereService(DCCosmetics plugin, AbyssalConfig config, AbyssalAudioEngine audioEngine) {
        this.plugin = plugin;
        this.config = config;
        this.audioEngine = audioEngine;
        this.hazeRenderer = new AbyssalHazePacketRenderer(plugin);
        this.raysFile = new File(config.getBaseDir(), "rays.yml");
        this.gravityModifierKey = new NamespacedKey(plugin, "abyssal_gravity");
        this.jumpModifierKey = new NamespacedKey(plugin, "abyssal_jump");
        this.safeFallModifierKey = new NamespacedKey(plugin, "abyssal_safe_fall");
        this.fallDamageModifierKey = new NamespacedKey(plugin, "abyssal_fall_damage");
        this.speedBreathModifierKey = new NamespacedKey(plugin, "abyssal_dream_breath");
    }

    public AbyssalHazePacketRenderer getHazeRenderer() {
        return hazeRenderer;
    }

    public void loadRays() {
        rayAnchors.clear();
        if (!raysFile.exists()) {
            saveRays();
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(raysFile);
        ConfigurationSection sec = cfg.getConfigurationSection("rays");
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                ConfigurationSection s = sec.getConfigurationSection(id);
                if (s == null) continue;
                rayAnchors.put(id.toLowerCase(Locale.ROOT), new GodRayAnchor(
                        id.toLowerCase(Locale.ROOT),
                        s.getString("blueprint", "abyssal_godray_cone"),
                        s.getString("world", config.getAbyssalWorldName()),
                        s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        (float) s.getDouble("yaw", 0.0),
                        s.getDouble("scale", 1.2)
                ));
            }
        }
    }

    public void saveRays() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (GodRayAnchor anchor : rayAnchors.values()) {
            String path = "rays." + anchor.id;
            cfg.set(path + ".blueprint", anchor.blueprintId);
            cfg.set(path + ".world", anchor.worldName);
            cfg.set(path + ".x", anchor.x);
            cfg.set(path + ".y", anchor.y);
            cfg.set(path + ".z", anchor.z);
            cfg.set(path + ".yaw", anchor.yaw);
            cfg.set(path + ".scale", anchor.scale);
        }
        try {
            cfg.save(raysFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[Abyssal] Failed saving rays.yml: " + e.getMessage());
        }
    }

    public void start() {
        stop();
        loadRays();
        hazeRenderer.cleanupAll();
        AbyssalModelBridge.cleanupAllRays();
        spawnedRays.clear();
        // 2-tick cadence keeps fast-descent Shift, dream time, and ambient audio smooth
        movementAndFxTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAtmosphereAndPhysics, 10L, 2L);
        if (config.isVfxGodRaysEnabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, this::syncAllGodRays, 25L);
        }
    }

    public void stop() {
        if (movementAndFxTask != null) {
            movementAndFxTask.cancel();
            movementAndFxTask = null;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            removeAbyssalEffects(player);
        }
        hazeRenderer.cleanupAll();
        AbyssalModelBridge.cleanupAllRays();
        spawnedRays.clear();
        activePhysicsPlayers.clear();
        nextAmbientEchoMs.clear();
        nextCaveBeaconMs.clear();
    }

    public GodRayAnchor addGodRay(String kindRaw, Location loc, double scale) {
        String bp = "cross".equalsIgnoreCase(kindRaw) ? "abyssal_godray_cross" : "abyssal_godray_cone";
        String id = "ray_" + (rayAnchors.size() + 1) + "_" + (System.currentTimeMillis() % 10000L);
        GodRayAnchor anchor = new GodRayAnchor(id, bp, loc.getWorld().getName(),
                loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), Math.max(0.4, Math.min(4.0, scale)));
        rayAnchors.put(id, anchor);
        saveRays();
        spawnSingleRay(anchor);
        return anchor;
    }

    public int clearGodRays() {
        int count = rayAnchors.size();
        rayAnchors.clear();
        saveRays();
        AbyssalModelBridge.cleanupAllRays();
        spawnedRays.clear();
        return count;
    }

    public Map<String, GodRayAnchor> getRayAnchors() {
        return Collections.unmodifiableMap(rayAnchors);
    }

    public void syncAllGodRays() {
        if (!config.isVfxGodRaysEnabled()) {
            AbyssalModelBridge.cleanupAllRays();
            spawnedRays.clear();
            return;
        }
        for (GodRayAnchor anchor : rayAnchors.values()) {
            if (!spawnedRays.containsKey(anchor.id)) {
                Location l = anchor.toLocation();
                if (l != null && l.getChunk().isLoaded()) {
                    spawnSingleRay(anchor);
                }
            }
        }
    }

    public void ensureGodRaysInChunk(Chunk chunk) {
        if (!config.isVfxGodRaysEnabled() || chunk == null || rayAnchors.isEmpty()) return;
        for (GodRayAnchor anchor : rayAnchors.values()) {
            if (!anchor.worldName.equalsIgnoreCase(chunk.getWorld().getName())) continue;
            if (((int) Math.floor(anchor.x) >> 4) == chunk.getX()
                    && ((int) Math.floor(anchor.z) >> 4) == chunk.getZ()
                    && !spawnedRays.containsKey(anchor.id)) {
                spawnSingleRay(anchor);
            }
        }
    }

    private void spawnSingleRay(GodRayAnchor anchor) {
        if (!config.isVfxGodRaysEnabled()) return;
        Location loc = anchor.toLocation();
        if (loc == null) return;
        AbyssalModelBridge.RayHandle handle = AbyssalModelBridge.spawnGodRay(anchor.blueprintId, loc, anchor.scale);
        if (handle != null) {
            spawnedRays.put(anchor.id, handle);
        }
    }

    public void applyAbyssalEffects(Player player) {
        if (player == null || !player.isOnline()) return;
        applyMoonGravity(player);
        applyDreamTime(player);
        if (config.isAtmosphereEnabled() && config.isVfxMistAndFogEnabled()) {
            hazeRenderer.syncPlayer(player, true, tickStep);
        } else {
            hazeRenderer.cleanupPlayer(player.getUniqueId());
            removeModifier(player, Attribute.MOVEMENT_SPEED, speedBreathModifierKey);
        }
    }

    public void removeAbyssalEffects(Player player) {
        if (player == null) return;
        clearMoonGravity(player);
        hazeRenderer.cleanupPlayer(player.getUniqueId());
        if (player.isOnline()) {
            player.resetPlayerTime();
        }
        activePhysicsPlayers.remove(player.getUniqueId());
        nextAmbientEchoMs.remove(player.getUniqueId());
        nextCaveBeaconMs.remove(player.getUniqueId());
    }

    public void applyMoonGravity(Player player) {
        if (!config.isGravityEnabled() || player == null) return;
        upsertModifier(player, Attribute.GRAVITY, gravityModifierKey,
                config.getGravityScalar(), AttributeModifier.Operation.ADD_SCALAR);
        upsertModifier(player, Attribute.JUMP_STRENGTH, jumpModifierKey,
                config.getJumpScalar(), AttributeModifier.Operation.ADD_SCALAR);
        upsertModifier(player, Attribute.SAFE_FALL_DISTANCE, safeFallModifierKey,
                Math.max(18.0, config.getSafeFallBonus()), AttributeModifier.Operation.ADD_NUMBER);
        upsertModifier(player, Attribute.FALL_DAMAGE_MULTIPLIER, fallDamageModifierKey,
                -0.85, AttributeModifier.Operation.ADD_SCALAR);
        activePhysicsPlayers.add(player.getUniqueId());
    }

    public void clearMoonGravity(Player player) {
        if (player == null) return;
        removeModifier(player, Attribute.GRAVITY, gravityModifierKey);
        removeModifier(player, Attribute.JUMP_STRENGTH, jumpModifierKey);
        removeModifier(player, Attribute.SAFE_FALL_DISTANCE, safeFallModifierKey);
        removeModifier(player, Attribute.FALL_DAMAGE_MULTIPLIER, fallDamageModifierKey);
        removeModifier(player, Attribute.MOVEMENT_SPEED, speedBreathModifierKey);
        activePhysicsPlayers.remove(player.getUniqueId());
    }

    private void applyDreamTime(Player player) {
        if (!config.isAtmosphereEnabled()) return;
        long time = config.getPlayerDreamTime();
        if (time >= 0) {
            player.setPlayerTime(time, false);
        }
    }

    private void tickAtmosphereAndPhysics() {
        tickStep++;
        long now = System.currentTimeMillis();
        // 12-tick cadence (6 * 2 ticks) for Paper ParticleBuilder volumetric haze particles
        boolean emitParticles = (tickStep % 6) == 0;
        boolean updateBreathing = (tickStep % 2) == 0;

        for (Player player : Bukkit.getOnlinePlayers()) {
            boolean inAbyssal = config.isInAbyssalDimension(player);
            UUID uid = player.getUniqueId();

            if (!inAbyssal) {
                if (activePhysicsPlayers.contains(uid)) {
                    removeAbyssalEffects(player);
                }
                continue;
            }

            if (!activePhysicsPlayers.contains(uid)) {
                applyAbyssalEffects(player);
            }

            boolean vfxMist = config.isAtmosphereEnabled() && config.isVfxMistAndFogEnabled();

            // Moon-gravity Shift fast-descent (zero potion wobble)
            if (config.isFastDescentEnabled()
                    && player.isSneaking()
                    && !player.isFlying()
                    && !player.isGliding()
                    && isAirborne(player)) {
                Vector vel = player.getVelocity();
                if (vel.getY() > config.getFastDescentMaxSpeed()) {
                    double nextY = Math.max(config.getFastDescentMaxSpeed(), vel.getY() + config.getFastDescentAccel());
                    player.setVelocity(new Vector(vel.getX(), nextY, vel.getZ()));
                    if (emitParticles && vfxMist) {
                        player.spawnParticle(Particle.WHITE_ASH, player.getLocation().add(0, 0.2, 0),
                                1, 0.18, 0.05, 0.18, 0.005);
                    }
                }
            }

            if (config.isAtmosphereEnabled()) {
                if (vfxMist) {
                    // Packet ItemDisplay mist layers (concentric rings + drifting 64x64 puffs)
                    hazeRenderer.syncPlayer(player, true, tickStep);

                    // Smooth ±2% MOVEMENT_SPEED breathing on an 8-second sine wave (subtle hypnotic FOV drift)
                    if (updateBreathing) {
                        double phaseRad = (now / 8000.0) * (Math.PI * 2.0);
                        double breathScalar = Math.sin(phaseRad) * 0.02;
                        upsertModifier(player, Attribute.MOVEMENT_SPEED, speedBreathModifierKey,
                                breathScalar, AttributeModifier.Operation.ADD_SCALAR);
                    }

                    // 12-tick scheduled ParticleBuilder low-opacity drift motes (4-6 particles in 14m radius, extra 0.005)
                    if (emitParticles) {
                        spawnDreamFogMotes(player);
                    }
                } else {
                    hazeRenderer.cleanupPlayer(uid);
                    removeModifier(player, Attribute.MOVEMENT_SPEED, speedBreathModifierKey);
                }

                if ((tickStep % 5) == 0 && config.getPlayerDreamTime() >= 0) {
                    long pulseOffset = Math.round(Math.sin(tickStep * 0.035) * 320.0);
                    player.setPlayerTime(config.getPlayerDreamTime() + pulseOffset, false);
                }

                // Low-volume (0.15-0.25) cave & beacon ambient sound layering pitched down to 0.55-0.65
                Long nextCave = nextCaveBeaconMs.get(uid);
                if (nextCave == null) {
                    nextCaveBeaconMs.put(uid, now + ThreadLocalRandom.current().nextLong(4000L, 10000L));
                } else if (now >= nextCave) {
                    nextCaveBeaconMs.put(uid, now + ThreadLocalRandom.current().nextLong(11000L, 21000L));
                    triggerCaveBeaconAtmosphere(player);
                }

                // Distant memory chimes / echoes
                Long nextSound = nextAmbientEchoMs.get(uid);
                if (nextSound == null) {
                    nextAmbientEchoMs.put(uid, now + ThreadLocalRandom.current().nextLong(9000L, 18000L));
                } else if (now >= nextSound) {
                    nextAmbientEchoMs.put(uid, now + ThreadLocalRandom.current().nextLong(22000L, 42000L));
                    triggerAmbientEcho(player);
                }
            } else {
                hazeRenderer.cleanupPlayer(uid);
                removeModifier(player, Attribute.MOVEMENT_SPEED, speedBreathModifierKey);
            }
        }
    }

    private static boolean isAirborne(Player player) {
        Location below = player.getLocation().clone().subtract(0, 0.16, 0);
        return below.getBlock().isPassable() && !player.getLocation().getBlock().isLiquid();
    }

    private void spawnDreamFogMotes(Player player) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        Location base = player.getLocation();
        World w = base.getWorld();
        if (w == null) return;

        // 5 oversized slow drift particles within 14-block radius at near-zero velocity (0.005)
        int count = 4 + rng.nextInt(3); // 4-6 per pulse
        for (int i = 0; i < count; i++) {
            double angle = rng.nextDouble(Math.PI * 2);
            double dist = 3.5 + rng.nextDouble(10.5);
            double px = base.getX() + Math.cos(angle) * dist;
            double pz = base.getZ() + Math.sin(angle) * dist;
            double py = base.getY() + rng.nextDouble(-1.5, 5.5);
            Location pLoc = new Location(w, px, py, pz);

            if (i == 0) {
                Particle.CLOUD.builder()
                        .location(pLoc)
                        .receivers(player)
                        .count(1)
                        .offset(0.8, 0.5, 0.8)
                        .extra(0.005)
                        .spawn();
            } else if (i <= 2) {
                Particle.WHITE_ASH.builder()
                        .location(pLoc)
                        .receivers(player)
                        .count(2)
                        .offset(1.2, 0.7, 1.2)
                        .extra(0.005)
                        .spawn();
            } else {
                Particle.DustOptions opt = (i == 3) ? HAZE_CYAN_DREAM : (rng.nextInt(3) == 0 ? HAZE_INDIGO : HAZE_LAVENDER);
                Particle.DUST.builder()
                        .location(pLoc)
                        .receivers(player)
                        .count(1)
                        .offset(1.1, 0.65, 1.1)
                        .extra(0.005)
                        .data(opt)
                        .spawn();
            }
        }
    }

    private void triggerCaveBeaconAtmosphere(Player player) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double angle = rng.nextDouble(Math.PI * 2);
        double dist = 4.0 + rng.nextDouble(8.0);
        Location origin = player.getLocation().clone().add(Math.cos(angle) * dist, rng.nextDouble(-1.0, 2.5), Math.sin(angle) * dist);
        audioEngine.playLowCaveBeaconAtmosphere(player, origin, rng.nextInt(3));
    }

    private void triggerAmbientEcho(Player player) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double angle = rng.nextDouble(Math.PI * 2);
        double dist = 6.0 + rng.nextDouble(8.0);
        Location echoOrigin = player.getLocation().clone().add(Math.cos(angle) * dist, rng.nextDouble(-1.0, 3.5), Math.sin(angle) * dist);
        audioEngine.playAmbientMemoryEcho(player, echoOrigin, rng.nextInt(3));
    }

    public void installAndApplyAbyssalBiome(CommandSender sender, boolean applyChunks) {
        try {
            World primaryWorld = Bukkit.getWorlds().get(0);
            File worldFolder = primaryWorld.getWorldFolder();
            File packDir = new File(worldFolder, "datapacks/CinematicPack/data/cinematic/worldgen/biome/");
            if (!packDir.exists()) packDir.mkdirs();

            File metaFile = new File(worldFolder, "datapacks/CinematicPack/pack.mcmeta");
            if (!metaFile.exists()) {
                try (FileWriter w = new FileWriter(metaFile)) {
                    w.write("{\n  \"pack\": {\n    \"pack_format\": 48,\n    \"supported_formats\": [15, 99],\n"
                            + "    \"description\": \"Dragoncote Cinematic Environments\"\n  }\n}");
                }
            }

            File biomeFile = new File(packDir, "abyssal_dream.json");
            String json = "{\n"
                    + "  \"temperature\": 0.45,\n"
                    + "  \"downfall\": 0.0,\n"
                    + "  \"has_precipitation\": false,\n"
                    + "  \"creature_spawn_probability\": 0.0,\n"
                    + "  \"effects\": {\n"
                    + "    \"sky_color\": " + 0x0B0818 + ",\n"
                    + "    \"fog_color\": " + 0x161130 + ",\n"
                    + "    \"water_color\": " + 0x14102E + ",\n"
                    + "    \"water_fog_color\": " + 0x1D1742 + ",\n"
                    + "    \"grass_color\": " + 0x262140 + ",\n"
                    + "    \"foliage_color\": " + 0x231E3A + ",\n"
                    + "    \"particle\": {\n"
                    + "      \"options\": { \"type\": \"minecraft:white_ash\" },\n"
                    + "      \"probability\": 0.008\n"
                    + "    },\n"
                    + "    \"ambient_sound\": \"minecraft:ambient.soul_sand_valley.loop\",\n"
                    + "    \"mood_sound\": {\n"
                    + "      \"sound\": \"minecraft:ambient.soul_sand_valley.mood\",\n"
                    + "      \"tick_delay\": 2400,\n"
                    + "      \"block_search_extent\": 8,\n"
                    + "      \"offset\": 2.0\n"
                    + "    }\n"
                    + "  },\n"
                    + "  \"spawners\": {},\n"
                    + "  \"spawn_costs\": {},\n"
                    + "  \"carvers\": [],\n"
                    + "  \"features\": []\n"
                    + "}";
            try (FileWriter w = new FileWriter(biomeFile)) {
                w.write(json);
            }

            if (Registry.BIOME.get(new NamespacedKey("cinematic", "abyssal_dream")) == null) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "minecraft:datapack enable \"file/CinematicPack\"");
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "minecraft:reload");
            }

            if (applyChunks) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> paintAbyssalRegionBiome(sender), 20L);
            } else {
                DCMessage.sendGeneral(sender, "Installed biome &#FFFFFFcinematic:abyssal_dream &#0CBF93into CinematicPack.");
            }
        } catch (Throwable t) {
            DCMessage.sendError(sender, "Failed setting up Abyssal biome: &#FFFFFF" + t.getMessage());
        }
    }

    public void paintAbyssalRegionBiome(CommandSender sender) {
        Biome dreamBiome = Registry.BIOME.get(new NamespacedKey("cinematic", "abyssal_dream"));
        if (dreamBiome == null) {
            DCMessage.sendError(sender, "Biome &#FFFFFFcinematic:abyssal_dream &#FCA5A5is not loaded yet. Run &#FFFFFF/abyssal setupbiome &#FCA5A5or restart once.");
            return;
        }
        World w = Bukkit.getWorld(config.getAbyssalWorldName());
        ProtectedRegion reg = config.resolveRegion(config.getAbyssalWorldName(), config.getAbyssalRegionId());
        if (w == null || reg == null) {
            DCMessage.sendError(sender, "Could not resolve WorldGuard region &#FFFFFF" + config.getAbyssalWorldName() + "/" + config.getAbyssalRegionId() + "&#FCA5A5.");
            return;
        }

        int minX = reg.getMinimumPoint().x();
        int maxX = reg.getMaximumPoint().x();
        int minY = Math.max(w.getMinHeight(), reg.getMinimumPoint().y());
        int maxY = Math.min(w.getMaxHeight(), reg.getMaximumPoint().y());
        int minZ = reg.getMinimumPoint().z();
        int maxZ = reg.getMaximumPoint().z();

        Set<Long> touchedChunks = new HashSet<>();
        for (int x = minX; x <= maxX; x += 4) {
            for (int z = minZ; z <= maxZ; z += 4) {
                if (!reg.contains(com.sk89q.worldedit.math.BlockVector3.at(x, (minY + maxY) / 2, z))) continue;
                for (int y = minY; y <= maxY; y += 4) {
                    w.setBiome(x, y, z, dreamBiome);
                }
                touchedChunks.add((((long) (x >> 4)) << 32) | ((z >> 4) & 0xffffffffL));
            }
        }
        for (long key : touchedChunks) {
            int cx = (int) (key >> 32);
            int cz = (int) key;
            if (w.isChunkLoaded(cx, cz)) {
                w.refreshChunk(cx, cz);
            }
        }
        DCMessage.sendGeneral(sender, "Applied &#FFFFFFcinematic:abyssal_dream &#0CBF93fog across &#FFFFFF"
                + touchedChunks.size() + " &#0CBF93region chunks in &#FFFFFF" + w.getName() + "&#0CBF93.");
    }

    private static void upsertModifier(Player player, Attribute attr, NamespacedKey key,
                                       double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst == null) return;
        for (AttributeModifier existing : new ArrayList<>(inst.getModifiers())) {
            if (existing.getKey().equals(key)) {
                if (Math.abs(existing.getAmount() - amount) < 0.0001 && existing.getOperation() == op) {
                    return;
                }
                inst.removeModifier(existing);
            }
        }
        inst.addTransientModifier(new AttributeModifier(key, amount, op, EquipmentSlotGroup.ANY));
    }

    private static void removeModifier(Player player, Attribute attr, NamespacedKey key) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst == null) return;
        for (AttributeModifier existing : new ArrayList<>(inst.getModifiers())) {
            if (existing.getKey().equals(key)) {
                inst.removeModifier(existing);
            }
        }
    }
}
