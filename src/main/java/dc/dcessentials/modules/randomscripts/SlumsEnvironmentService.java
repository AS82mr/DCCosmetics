package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Runtime Slums environmental VFX & utility block engine:
 * <ul>
 *     <li><b>{@code dc_slums:toxic_mangrove}:</b> Mangrove-bark block that turns adjacent water toxic with rising green
 *         bubbles and erupts in periodic pressurized steamwater geysers when placed over a {@code MAGMA_BLOCK}.</li>
 *     <li><b>{@code dc_slums:toxic_pipe_emitter}:</b> Invisible passthrough {@code STRUCTURE_VOID} block that blocks water
 *         flow like a barrier while jetting directional green toxic smoke along its placed facing direction.</li>
 * </ul>
 */
public class SlumsEnvironmentService implements Listener {

    public static final String ID_TOXIC_MANGROVE = "dc_slums:toxic_mangrove";
    public static final String ID_PIPE_EMITTER = "dc_slums:toxic_pipe_emitter";

    private static final Particle.DustOptions DUST_TOXIC_BRIGHT = new Particle.DustOptions(Color.fromRGB(56, 232, 108), 1.15f);
    private static final Particle.DustOptions DUST_TOXIC_DEEP = new Particle.DustOptions(Color.fromRGB(22, 163, 74), 1.35f);
    private static final Particle.DustOptions DUST_PIPE_MIST = new Particle.DustOptions(Color.fromRGB(74, 222, 128), 1.25f);

    private static volatile java.util.Map<String, Particle> customParticleIndex;
    private static final java.util.Set<String> warnedParticleErrors = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static java.util.Map<String, Particle> getParticleIndex() {
        java.util.Map<String, Particle> idx = customParticleIndex;
        if (idx != null) return idx;
        java.util.Map<String, Particle> built = new java.util.HashMap<>();
        try {
            for (Particle p : org.bukkit.Registry.PARTICLE_TYPE) {
                try {
                    String key = p.getKey().getKey().toLowerCase(java.util.Locale.ROOT);
                    built.putIfAbsent(key, p);
                    built.putIfAbsent(p.getKey().toString().toLowerCase(java.util.Locale.ROOT), p);
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        for (Particle p : Particle.values()) {
            String enumKey = p.name().toLowerCase(java.util.Locale.ROOT);
            built.putIfAbsent(enumKey, p);
        }
        customParticleIndex = built;
        return built;
    }

    private static Particle resolveParticle(Particle fallback, String... candidateKeys) {
        java.util.Map<String, Particle> idx = getParticleIndex();
        for (String candidate : candidateKeys) {
            if (candidate == null || candidate.isEmpty()) continue;
            String norm = candidate.toLowerCase(java.util.Locale.ROOT);
            Particle direct = idx.get(norm);
            if (direct != null) return direct;
            // Hybrid servers often prefix mod namespace onto Bukkit Particle enum names (e.g. ALEXSCAVES_NOXIOUS_GAS)
            for (java.util.Map.Entry<String, Particle> e : idx.entrySet()) {
                String k = e.getKey();
                if (k.endsWith(":" + norm) || k.endsWith("_" + norm)) {
                    return e.getValue();
                }
            }
        }
        return fallback;
    }

    private static void spawnSafeParticle(World w, Particle primary, Particle fallback,
                                          double x, double y, double z,
                                          int count, double ox, double oy, double oz, double extra,
                                          Object preferredData) {
        Particle target = primary != null ? primary : fallback;
        if (target == null) return;
        String warnKey = target.name();
        if (warnedParticleErrors.contains(warnKey)) {
            target = fallback;
            if (target == null || warnedParticleErrors.contains(target.name())) return;
        }
        try {
            Class<?> dataType = target.getDataType();
            if (dataType == Void.class) {
                w.spawnParticle(target, x, y, z, count, ox, oy, oz, extra);
            } else if (preferredData != null && dataType.isInstance(preferredData)) {
                w.spawnParticle(target, x, y, z, count, ox, oy, oz, extra, preferredData);
            } else if (dataType == Particle.DustOptions.class) {
                w.spawnParticle(target, x, y, z, count, ox, oy, oz, extra, DUST_TOXIC_BRIGHT);
            } else if (dataType == Color.class) {
                w.spawnParticle(target, x, y, z, count, ox, oy, oz, extra, Color.fromRGB(56, 232, 108));
            } else if (dataType == Float.class) {
                w.spawnParticle(target, x, y, z, count, ox, oy, oz, extra, 1.0f);
            } else if (dataType == Integer.class) {
                w.spawnParticle(target, x, y, z, count, ox, oy, oz, extra, 0);
            } else if (fallback != null && fallback != target) {
                spawnSafeParticle(w, fallback, null, x, y, z, count, ox, oy, oz, extra, preferredData);
            }
        } catch (Throwable ex) {
            warnedParticleErrors.add(warnKey);
            if (fallback != null && fallback != target) {
                try {
                    spawnSafeParticle(w, fallback, null, x, y, z, count, ox, oy, oz, extra, preferredData);
                } catch (Throwable ignored) {}
            }
        }
    }

    public record MangroveNode(String key, String world, int x, int y, int z) {}
    public record PipeEmitterNode(String key, String world, int x, int y, int z, BlockFace face) {}

    private static final class GeyserCycle {
        long nextEruptAtMs;
        long eruptEndsAtMs;
        boolean playedSoundThisBurst;
        GeyserCycle(long nextEruptAtMs) {
            this.nextEruptAtMs = nextEruptAtMs;
        }
    }

    private final DCCosmetics plugin;
    private final File configFile;

    private final Map<String, MangroveNode> mangroves = new ConcurrentHashMap<>();
    private final Map<String, PipeEmitterNode> pipeEmitters = new ConcurrentHashMap<>();
    private final Map<String, GeyserCycle> geyserStates = new ConcurrentHashMap<>();
    private final Map<UUID, Long> clickCooldownMs = new ConcurrentHashMap<>();

    private boolean iaInit = false;
    private Method iaCustomStackByItem;
    private Method iaCustomStackById;
    private Method iaCustomStackGetItem;
    private Method iaCustomStackGetNsId;
    private Method iaCustomBlockByPlaced;
    private Method iaCustomBlockGetNsId;

    private BukkitTask tickTask;
    private int tickCounter = 0;

    public SlumsEnvironmentService(DCCosmetics plugin) {
        this.plugin = plugin;
        this.configFile = new File(new File(plugin.getDataFolder(), "slums"), "env_blocks.yml");
    }

    public void init() {
        loadConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 3L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        HandlerList.unregisterAll(this);
        saveConfig();
    }

    public void loadConfig() {
        mangroves.clear();
        pipeEmitters.clear();
        geyserStates.clear();
        if (!configFile.exists()) return;

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
        ConfigurationSection mSec = cfg.getConfigurationSection("toxic_mangroves");
        if (mSec != null) {
            for (String k : mSec.getKeys(false)) {
                ConfigurationSection s = mSec.getConfigurationSection(k);
                if (s == null) continue;
                String w = s.getString("world", "lowercity");
                int x = s.getInt("x"), y = s.getInt("y"), z = s.getInt("z");
                String key = coordKey(w, x, y, z);
                mangroves.put(key, new MangroveNode(key, w, x, y, z));
            }
        }
        ConfigurationSection pSec = cfg.getConfigurationSection("pipe_emitters");
        if (pSec != null) {
            for (String k : pSec.getKeys(false)) {
                ConfigurationSection s = pSec.getConfigurationSection(k);
                if (s == null) continue;
                String w = s.getString("world", "lowercity");
                int x = s.getInt("x"), y = s.getInt("y"), z = s.getInt("z");
                BlockFace face = BlockFace.NORTH;
                try { face = BlockFace.valueOf(s.getString("face", "NORTH").toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException ignored) {}
                String key = coordKey(w, x, y, z);
                pipeEmitters.put(key, new PipeEmitterNode(key, w, x, y, z, face));
            }
        }
    }

    public void saveConfig() {
        File parent = configFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        YamlConfiguration cfg = new YamlConfiguration();
        int mIdx = 1;
        for (MangroveNode m : mangroves.values()) {
            String p = "toxic_mangroves.m_" + (mIdx++);
            cfg.set(p + ".world", m.world());
            cfg.set(p + ".x", m.x());
            cfg.set(p + ".y", m.y());
            cfg.set(p + ".z", m.z());
        }
        int pIdx = 1;
        for (PipeEmitterNode pe : pipeEmitters.values()) {
            String p = "pipe_emitters.p_" + (pIdx++);
            cfg.set(p + ".world", pe.world());
            cfg.set(p + ".x", pe.x());
            cfg.set(p + ".y", pe.y());
            cfg.set(p + ".z", pe.z());
            cfg.set(p + ".face", pe.face().name());
        }
        try {
            cfg.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[SlumsEnvironmentService] Failed to save env_blocks.yml: " + e.getMessage());
        }
    }

    // =========================================================================
    // Placement, Breaking & Water Protection Listeners
    // =========================================================================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        String id = resolveItemsAdderStackId(event.getItemInHand());
        if (!ID_TOXIC_MANGROVE.equalsIgnoreCase(id)) return;
        Block b = event.getBlockPlaced();
        String key = coordKey(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        mangroves.put(key, new MangroveNode(key, b.getWorld().getName(), b.getX(), b.getY(), b.getZ()));
        saveConfig();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block b = event.getBlock();
        String key = coordKey(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        boolean changed = mangroves.remove(key) != null;
        geyserStates.remove(key);
        if (pipeEmitters.remove(key) != null) {
            changed = true;
            if (event.getPlayer().getGameMode() != GameMode.CREATIVE) {
                ItemStack drop = resolveItemsAdderItem(ID_PIPE_EMITTER);
                if (drop != null) b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.4, 0.5), drop);
            }
        }
        if (changed) saveConfig();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPipeEmitterInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        String id = resolveItemsAdderStackId(hand);
        if (!ID_PIPE_EMITTER.equalsIgnoreCase(id)) return;

        event.setCancelled(true);
        long now = System.currentTimeMillis();
        if (now < clickCooldownMs.getOrDefault(p.getUniqueId(), 0L)) return;
        clickCooldownMs.put(p.getUniqueId(), now + 180L);

        Action act = event.getAction();
        if (act == Action.LEFT_CLICK_AIR || act == Action.LEFT_CLICK_BLOCK) {
            // Allow breaking nearby invisible emitter cleanly up to 5 blocks along gaze
            if (removeTargetedEmitterAlongRay(p)) return;
            return;
        }

        if (act != Action.RIGHT_CLICK_BLOCK && act != Action.RIGHT_CLICK_AIR) return;
        if (!canBuild(p, p.getLocation())) return;

        Block target = null;
        if (act == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            Block clicked = event.getClickedBlock();
            target = clicked.getRelative(event.getBlockFace());
        } else if (p.isSneaking()) {
            // Mid-air placement next to overhead pipes
            target = p.getEyeLocation().add(p.getEyeLocation().getDirection().normalize().multiply(2.0)).getBlock();
        }
        if (target == null) return;
        if (!target.isEmpty() && !target.isLiquid() && target.getType() != Material.STRUCTURE_VOID) {
            p.sendActionBar(ColorUtil.toComponent("&#FCA5A5Target space is obstructed."));
            return;
        }

        target.setType(Material.STRUCTURE_VOID, false);
        BlockFace facing = resolve6WayFacing(p.getEyeLocation().getDirection());
        String key = coordKey(target.getWorld().getName(), target.getX(), target.getY(), target.getZ());
        pipeEmitters.put(key, new PipeEmitterNode(key, target.getWorld().getName(), target.getX(), target.getY(), target.getZ(), facing));
        saveConfig();

        if (p.getGameMode() != GameMode.CREATIVE) {
            if (hand.getAmount() > 1) hand.setAmount(hand.getAmount() - 1);
            else p.getInventory().setItemInMainHand(null);
        }

        p.playSound(target.getLocation(), Sound.BLOCK_COPPER_PLACE, 0.7f, 1.35f);
        emitPipeSmoke(target.getWorld(), pipeEmitters.get(key));
        p.sendActionBar(ColorUtil.toComponent("&#34D399◈ Pipe Emitter placed &8[&fFacing: " + facing.name() + "&8]"));
    }

    private boolean removeTargetedEmitterAlongRay(Player p) {
        World w = p.getWorld();
        Location eye = p.getEyeLocation();
        Vector step = eye.getDirection().normalize().multiply(0.35);
        Location cur = eye.clone();
        for (int i = 0; i < 15; i++) {
            cur.add(step);
            Block curBlk = cur.getBlock();
            String key = coordKey(w.getName(), curBlk.getX(), curBlk.getY(), curBlk.getZ());
            PipeEmitterNode node = pipeEmitters.remove(key);
            if (node != null) {
                Block b = w.getBlockAt(node.x(), node.y(), node.z());
                if (b.getType() == Material.STRUCTURE_VOID) {
                    b.setType(Material.AIR, false);
                }
                saveConfig();
                if (p.getGameMode() != GameMode.CREATIVE) {
                    ItemStack drop = resolveItemsAdderItem(ID_PIPE_EMITTER);
                    if (drop != null) p.getInventory().addItem(drop);
                }
                p.playSound(b.getLocation(), Sound.BLOCK_COPPER_BREAK, 0.75f, 1.1f);
                p.sendActionBar(ColorUtil.toComponent("&#FDE047Removed Pipe Emitter at " + node.x() + "," + node.y() + "," + node.z()));
                return true;
            }
            if (curBlk.getType().isOccluding()) {
                return false;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFluidFlow(BlockFromToEvent event) {
        Block to = event.getToBlock();
        String key = coordKey(to.getWorld().getName(), to.getX(), to.getY(), to.getZ());
        if (pipeEmitters.containsKey(key)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonMove(BlockPistonExtendEvent event) {
        for (Block b : event.getBlocks()) {
            String key = coordKey(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
            if (pipeEmitters.containsKey(key) || mangroves.containsKey(key)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // =========================================================================
    // Ticker: Toxic Bubbles, Magma Steam Geysers & Directional Green Pipe Smoke
    // =========================================================================

    private void tick() {
        tickCounter++;
        long now = System.currentTimeMillis();

        // 1. Toxic Mangrove water bubbles & magma steam geysers
        for (MangroveNode node : mangroves.values()) {
            World w = Bukkit.getWorld(node.world());
            if (w == null || !w.isChunkLoaded(node.x() >> 4, node.z() >> 4)) continue;
            if (!hasPlayerNear(w, node.x() + 0.5, node.y() + 0.5, node.z() + 0.5, 44.0)) continue;

            Block b = w.getBlockAt(node.x(), node.y(), node.z());
            if (b.getType().isAir()) {
                mangroves.remove(node.key());
                geyserStates.remove(node.key());
                continue;
            }

            if (hasAdjacentWater(b)) {
                spawnToxicWaterBubbles(w, b);
                if (b.getRelative(BlockFace.DOWN).getType() == Material.MAGMA_BLOCK) {
                    tickMagmaGeyser(w, b, node.key(), now);
                }
            }
        }

        // 2. Invisible Pipe Emitters: green directional smoke + builder marker highlight
        boolean showMarkerTick = (tickCounter % 3) == 0;
        for (PipeEmitterNode pe : pipeEmitters.values()) {
            World w = Bukkit.getWorld(pe.world());
            if (w == null || !w.isChunkLoaded(pe.x() >> 4, pe.z() >> 4)) continue;
            if (!hasPlayerNear(w, pe.x() + 0.5, pe.y() + 0.5, pe.z() + 0.5, 44.0)) continue;

            Block b = w.getBlockAt(pe.x(), pe.y(), pe.z());
            if (b.getType() != Material.STRUCTURE_VOID) {
                if (b.getType().isAir()) {
                    b.setType(Material.STRUCTURE_VOID, false);
                } else {
                    pipeEmitters.remove(pe.key());
                    continue;
                }
            }
            emitPipeSmoke(w, pe);
            if (showMarkerTick) highlightForHolders(w, pe);
        }
    }

    private static boolean hasAdjacentWater(Block b) {
        BlockFace[] faces = {BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
        for (BlockFace f : faces) {
            Block rel = b.getRelative(f);
            if (rel.getType() == Material.WATER) return true;
            if (rel.getBlockData() instanceof Waterlogged wl && wl.isWaterlogged()) return true;
        }
        return false;
    }

    private static void spawnToxicWaterBubbles(World w, Block b) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        Block above = b.getRelative(BlockFace.UP);
        double baseX = b.getX() + 0.15 + rng.nextDouble(0.7);
        double baseZ = b.getZ() + 0.15 + rng.nextDouble(0.7);

        Particle noxiousGas = resolveParticle(Particle.CAMPFIRE_COSY_SMOKE, "noxious_gas");
        Particle noxiousParticle = resolveParticle(Particle.DUST, "noxious_gas_particle", "noxious_gas_cloud");
        Particle sulfurBubbles = resolveParticle(Particle.BUBBLE_COLUMN_UP, "sulfur_bubbles");
        Particle geyserPoof = resolveParticle(Particle.CLOUD, "geyser_poof");
        Particle geyserBase = resolveParticle(Particle.CLOUD, "geyser_base");

        if (above.getType() == Material.WATER) {
            int waterTop = above.getY();
            for (int dy = 1; dy <= 5; dy++) {
                if (b.getRelative(0, dy, 0).getType() == Material.WATER) waterTop = b.getY() + dy;
                else break;
            }
            double sy = b.getY() + 1.05 + rng.nextDouble(Math.max(0.2, waterTop - b.getY() - 0.1));
            // Random sulfur bubbles rising from toxic mangrove water
            if (rng.nextInt(100) < 62) {
                spawnSafeParticle(w, sulfurBubbles, Particle.BUBBLE_COLUMN_UP,
                        baseX, sy, baseZ, 1 + rng.nextInt(2), 0.25, 0.2, 0.25, 0.02, DUST_TOXIC_BRIGHT);
            }
            // Toxic gas & gas particles drifting above the surface
            if (rng.nextInt(100) < 42) {
                spawnSafeParticle(w, noxiousParticle, Particle.DUST,
                        baseX, waterTop + 0.95, baseZ, 1, 0.22, 0.15, 0.22, 0.015,
                        rng.nextBoolean() ? DUST_TOXIC_BRIGHT : DUST_TOXIC_DEEP);
            }
            if (rng.nextInt(100) < 28) {
                spawnSafeParticle(w, noxiousGas, Particle.CAMPFIRE_COSY_SMOKE,
                        b.getX() + 0.5, waterTop + 0.98, b.getZ() + 0.5, 1, 0.22, 0.1, 0.22, 0.015, DUST_TOXIC_DEEP);
            }
            // Subtle surface steam puffs
            if (rng.nextInt(100) < 22) {
                spawnSafeParticle(w, rng.nextBoolean() ? geyserBase : geyserPoof, Particle.CLOUD,
                        baseX, waterTop + 0.92, baseZ, 1, 0.2, 0.08, 0.2, 0.015, DUST_PIPE_MIST);
            }
        } else {
            // Side water contact ambient gas & bubbles
            if (rng.nextInt(100) < 55) {
                spawnSafeParticle(w, sulfurBubbles, Particle.BUBBLE_POP,
                        baseX, b.getY() + 0.65, baseZ, 1, 0.35, 0.25, 0.35, 0.02, DUST_TOXIC_BRIGHT);
            }
            if (rng.nextInt(100) < 45) {
                spawnSafeParticle(w, noxiousParticle, Particle.DUST,
                        baseX, b.getY() + 0.72, baseZ, 1, 0.32, 0.22, 0.32, 0.015, DUST_TOXIC_BRIGHT);
            }
            if (rng.nextInt(100) < 25) {
                spawnSafeParticle(w, noxiousGas, Particle.CAMPFIRE_COSY_SMOKE,
                        baseX, b.getY() + 0.85, baseZ, 1, 0.25, 0.15, 0.25, 0.015, DUST_TOXIC_DEEP);
            }
        }
    }

    private void tickMagmaGeyser(World w, Block b, String key, long now) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        GeyserCycle cyc = geyserStates.computeIfAbsent(key, k -> new GeyserCycle(now + rng.nextLong(4000L, 11_000L)));

        if (now >= cyc.nextEruptAtMs - 1400L && now < cyc.nextEruptAtMs) {
            // Pre-eruption rapid boil
            w.spawnParticle(Particle.BUBBLE_COLUMN_UP, b.getX() + 0.5, b.getY() + 1.05, b.getZ() + 0.5, 4, 0.25, 0.2, 0.25, 0.08);
            w.spawnParticle(Particle.DUST, b.getX() + 0.5, b.getY() + 1.1, b.getZ() + 0.5, 2, 0.22, 0.15, 0.22, 0.0, DUST_TOXIC_BRIGHT);
            return;
        }

        if (now >= cyc.nextEruptAtMs && cyc.eruptEndsAtMs < cyc.nextEruptAtMs) {
            cyc.eruptEndsAtMs = now + rng.nextLong(1800L, 2600L);
            cyc.playedSoundThisBurst = false;
        }

        if (now <= cyc.eruptEndsAtMs) {
            double cx = b.getX() + 0.5;
            double cy = b.getY() + 1.05;
            double cz = b.getZ() + 0.5;
            if (!cyc.playedSoundThisBurst) {
                cyc.playedSoundThisBurst = true;
                w.playSound(new Location(w, cx, cy, cz), Sound.BLOCK_LAVA_EXTINGUISH, 0.34f, 0.78f);
                w.playSound(new Location(w, cx, cy, cz), Sound.ENTITY_GENERIC_SPLASH, 0.42f, 0.68f);
            }
            // High-pressure toxic steamwater geyser eruption (geyser_poof -> geyser_base -> geyser_plume + gas & bubbles)
            Particle geyserPoof = resolveParticle(Particle.CLOUD, "geyser_poof");
            Particle geyserBase = resolveParticle(Particle.CLOUD, "geyser_base");
            Particle geyserPlume = resolveParticle(Particle.CAMPFIRE_COSY_SMOKE, "geyser_plume", "geyser");
            Particle sulfurBubbles = resolveParticle(Particle.BUBBLE_COLUMN_UP, "sulfur_bubbles");
            Particle noxiousGas = resolveParticle(Particle.CAMPFIRE_COSY_SMOKE, "noxious_gas");
            Particle noxiousParticle = resolveParticle(Particle.DUST, "noxious_gas_particle", "noxious_gas_cloud");

            spawnSafeParticle(w, geyserPoof, Particle.CLOUD, cx, cy + 0.1, cz, 4, 0.32, 0.08, 0.32, 0.02, null);
            spawnSafeParticle(w, geyserBase, Particle.CLOUD, cx, cy + 0.4, cz, 4, 0.28, 0.22, 0.28, 0.03, null);
            for (int step = 0; step < 4; step++) {
                spawnSafeParticle(w, geyserPlume, Particle.CAMPFIRE_COSY_SMOKE,
                        cx + rng.nextDouble(-0.18, 0.18), cy + 0.65 + step * 0.72, cz + rng.nextDouble(-0.18, 0.18),
                        2, 0.16, 0.22, 0.16, 0.035, null);
                if (rng.nextInt(100) < 70) {
                    spawnSafeParticle(w, sulfurBubbles, Particle.BUBBLE_POP,
                            cx + rng.nextDouble(-0.3, 0.3), cy + 0.4 + step * 0.65, cz + rng.nextDouble(-0.3, 0.3),
                            2, 0.2, 0.25, 0.2, 0.03, DUST_TOXIC_BRIGHT);
                }
            }
            spawnSafeParticle(w, noxiousGas, Particle.CAMPFIRE_COSY_SMOKE,
                    cx, cy + 1.2, cz, 2, 0.25, 0.45, 0.25, 0.025, DUST_TOXIC_DEEP);
            spawnSafeParticle(w, noxiousParticle, Particle.DUST,
                    cx, cy + 1.0, cz, 3, 0.28, 0.55, 0.28, 0.02, DUST_TOXIC_BRIGHT);
            return;
        }

        if (now > cyc.eruptEndsAtMs && cyc.nextEruptAtMs <= cyc.eruptEndsAtMs) {
            cyc.nextEruptAtMs = now + rng.nextLong(7000L, 14_000L);
        }
    }

    private static void emitPipeSmoke(World w, PipeEmitterNode pe) {
        BlockFace f = pe.face();
        double fx = f.getModX();
        double fy = f.getModY();
        double fz = f.getModZ();
        double sx = pe.x() + 0.5 + fx * 0.48;
        double sy = pe.y() + 0.5 + fy * 0.48;
        double sz = pe.z() + 0.5 + fz * 0.48;
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        Particle geyserPoof = resolveParticle(Particle.CLOUD, "geyser_poof");
        Particle geyserBase = resolveParticle(Particle.CLOUD, "geyser_base");
        Particle noxiousGas = resolveParticle(Particle.CAMPFIRE_COSY_SMOKE, "noxious_gas");
        Particle noxiousParticle = resolveParticle(Particle.DUST, "noxious_gas_particle", "noxious_gas_cloud");
        Particle sulfurBubbles = resolveParticle(Particle.BUBBLE_COLUMN_UP, "sulfur_bubbles");

        spawnSafeParticle(w, geyserPoof, Particle.CLOUD,
                sx + fx * 0.25, sy + fy * 0.25, sz + fz * 0.25, 2, 0.14, 0.14, 0.14, 0.018, null);
        spawnSafeParticle(w, geyserBase, Particle.CLOUD,
                sx + fx * 0.55, sy + fy * 0.55, sz + fz * 0.55, 2, 0.18, 0.16, 0.18, 0.02, null);

        for (int i = 0; i < 3; i++) {
            double reach = 0.22 + i * 0.48 + rng.nextDouble(0.22);
            double px = sx + fx * reach + rng.nextDouble(-0.14, 0.14);
            double py = sy + fy * reach + rng.nextDouble(-0.14, 0.14) + i * 0.06;
            double pz = sz + fz * reach + rng.nextDouble(-0.14, 0.14);
            spawnSafeParticle(w, noxiousGas, Particle.CAMPFIRE_COSY_SMOKE,
                    px, py, pz, 1, 0.08, 0.08, 0.08, 0.015, DUST_TOXIC_DEEP);
            spawnSafeParticle(w, noxiousParticle, Particle.DUST,
                    px, py, pz, 1, 0.12, 0.12, 0.12, 0.01, DUST_TOXIC_BRIGHT);
            if (rng.nextInt(100) < 55) {
                spawnSafeParticle(w, sulfurBubbles, Particle.BUBBLE_POP,
                        px, py, pz, 1, 0.1, 0.1, 0.1, 0.015, null);
            }
        }
    }

    private void highlightForHolders(World w, PipeEmitterNode pe) {
        Location center = new Location(w, pe.x() + 0.5, pe.y() + 0.5, pe.z() + 0.5);
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(center) > 24.0 * 24.0) continue;
            ItemStack main = p.getInventory().getItemInMainHand();
            if (main.getType() == Material.STRUCTURE_VOID || ID_PIPE_EMITTER.equalsIgnoreCase(resolveItemsAdderStackId(main))) {
                p.spawnParticle(Particle.END_ROD, center, 1, 0.08, 0.08, 0.08, 0.0);
                Vector dir = pe.face().getDirection();
                p.spawnParticle(Particle.END_ROD, center.clone().add(dir.clone().multiply(0.55)), 1, 0, 0, 0, 0);
            }
        }
    }

    // =========================================================================
    // Admin Commands (/lc slums env ...)
    // =========================================================================

    public void handleCommand(CommandSender sender, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "give" -> {
                if (!(sender instanceof Player p)) { DCMessage.sendError(sender, "Run in-game."); return; }
                givePackItem(p, ID_TOXIC_MANGROVE, 16);
                givePackItem(p, ID_PIPE_EMITTER, 16);
                DCMessage.sendGeneral(p, "Delivered Slums custom blocks: &#FFFFFFToxic Mangrove (x16)&#0CBF93 & "
                        + "&#FFFFFFPipe Emitter (x16)&#0CBF93.");
            }
            case "scan" -> {
                if (!(sender instanceof Player p)) { DCMessage.sendError(sender, "Run in-game."); return; }
                int rad = 24;
                if (args.length >= 3) { try { rad = Math.max(4, Math.min(48, Integer.parseInt(args[2]))); } catch (NumberFormatException ignored) {} }
                int found = scanWorldMangroves(p.getLocation(), rad);
                DCMessage.sendGeneral(p, "Scanned within &#FFFFFF" + rad + "m&#0CBF93: registered &#FFFFFF"
                        + found + " &#0CBF93Toxic Mangrove blocks (total &#FFFFFF" + mangroves.size() + "&#0CBF93).");
            }
            case "show" -> {
                if (!(sender instanceof Player p)) { DCMessage.sendError(sender, "Run in-game."); return; }
                World w = p.getWorld();
                for (MangroveNode m : mangroves.values()) {
                    if (w.getName().equalsIgnoreCase(m.world())) {
                        w.spawnParticle(Particle.DUST, m.x() + 0.5, m.y() + 1.2, m.z() + 0.5, 8, 0.25, 0.25, 0.25, 0.0, DUST_TOXIC_BRIGHT);
                    }
                }
                for (PipeEmitterNode pe : pipeEmitters.values()) {
                    if (w.getName().equalsIgnoreCase(pe.world())) {
                        w.spawnParticle(Particle.HAPPY_VILLAGER, pe.x() + 0.5, pe.y() + 0.5, pe.z() + 0.5, 8, 0.2, 0.2, 0.2, 0.0);
                    }
                }
                DCMessage.sendInfo(p, "Highlighted &#FFFFFF" + mangroves.size() + " &#BAE6FDToxic Mangroves & &#FFFFFF"
                        + pipeEmitters.size() + " &#BAE6FDPipe Emitters.");
            }
            case "delnearest" -> {
                if (!(sender instanceof Player p)) { DCMessage.sendError(sender, "Run in-game."); return; }
                Location loc = p.getLocation();
                PipeEmitterNode bestPe = null;
                double bestDist = 36.0;
                for (PipeEmitterNode pe : pipeEmitters.values()) {
                    if (!loc.getWorld().getName().equalsIgnoreCase(pe.world())) continue;
                    double d = Math.pow(pe.x() + 0.5 - loc.getX(), 2) + Math.pow(pe.y() + 0.5 - loc.getY(), 2) + Math.pow(pe.z() + 0.5 - loc.getZ(), 2);
                    if (d < bestDist) { bestDist = d; bestPe = pe; }
                }
                if (bestPe != null) {
                    pipeEmitters.remove(bestPe.key());
                    Block b = p.getWorld().getBlockAt(bestPe.x(), bestPe.y(), bestPe.z());
                    if (b.getType() == Material.STRUCTURE_VOID) b.setType(Material.AIR, false);
                    saveConfig();
                    DCMessage.sendWarning(p, "Removed nearest Pipe Emitter at &#FFFFFF" + bestPe.x() + "," + bestPe.y() + "," + bestPe.z() + "&#FDE047.");
                } else {
                    DCMessage.sendError(p, "No Pipe Emitter within 6 blocks.");
                }
            }
            default -> DCMessage.sendInfo(sender, "Slums Environment: ToxicMangroves=&#FFFFFF" + mangroves.size()
                    + "&#BAE6FD, PipeEmitters=&#FFFFFF" + pipeEmitters.size()
                    + "&#BAE6FD. Usage: &#FFFFFF/lc slums env <give|scan|show|delnearest>");
        }
    }

    private int scanWorldMangroves(Location center, int rad) {
        World w = center.getWorld();
        if (w == null) return 0;
        int added = 0;
        int cx = center.getBlockX(), cy = center.getBlockY(), cz = center.getBlockZ();
        int minY = Math.max(w.getMinHeight(), cy - rad);
        int maxY = Math.min(w.getMaxHeight() - 1, cy + rad);
        for (int x = cx - rad; x <= cx + rad; x++) {
            for (int z = cz - rad; z <= cz + rad; z++) {
                if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = minY; y <= maxY; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (b.getType() != Material.NOTE_BLOCK) continue;
                    String cbId = resolveItemsAdderPlacedBlockId(b);
                    if (ID_TOXIC_MANGROVE.equalsIgnoreCase(cbId)) {
                        String key = coordKey(w.getName(), x, y, z);
                        if (!mangroves.containsKey(key)) {
                            mangroves.put(key, new MangroveNode(key, w.getName(), x, y, z));
                            added++;
                        }
                    }
                }
            }
        }
        if (added > 0) saveConfig();
        return added;
    }

    private void givePackItem(Player p, String namespacedId, int amount) {
        ItemStack stack = resolveItemsAdderItem(namespacedId);
        if (stack != null) {
            stack.setAmount(amount);
            p.getInventory().addItem(stack);
        } else {
            DCMessage.sendWarning(p, "ItemsAdder item &#FFFFFF" + namespacedId + " &#FDE047not loaded yet (run /iareload & /iazip).");
        }
    }

    // =========================================================================
    // ItemsAdder Reflection & Utilities
    // =========================================================================

    private void ensureIaInit() {
        if (iaInit) return;
        iaInit = true;
        if (!Bukkit.getPluginManager().isPluginEnabled("ItemsAdder")) return;
        try {
            Class<?> cs = Class.forName("dev.lone.itemsadder.api.CustomStack");
            iaCustomStackByItem = cs.getMethod("byItemStack", ItemStack.class);
            iaCustomStackById = cs.getMethod("getInstance", String.class);
            iaCustomStackGetItem = cs.getMethod("getItemStack");
            iaCustomStackGetNsId = cs.getMethod("getNamespacedID");
        } catch (Throwable ignored) {}
        try {
            Class<?> cb = Class.forName("dev.lone.itemsadder.api.CustomBlock");
            iaCustomBlockByPlaced = cb.getMethod("byAlreadyPlaced", Block.class);
            iaCustomBlockGetNsId = cb.getMethod("getNamespacedID");
        } catch (Throwable ignored) {}
    }

    public @Nullable String resolveItemsAdderStackId(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        ensureIaInit();
        if (iaCustomStackByItem == null || iaCustomStackGetNsId == null) return null;
        try {
            Object cs = iaCustomStackByItem.invoke(null, stack);
            if (cs == null) return null;
            Object id = iaCustomStackGetNsId.invoke(cs);
            return id != null ? String.valueOf(id) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public @Nullable ItemStack resolveItemsAdderItem(String namespacedId) {
        ensureIaInit();
        if (iaCustomStackById == null || iaCustomStackGetItem == null) return null;
        try {
            Object cs = iaCustomStackById.invoke(null, namespacedId);
            if (cs == null) return null;
            Object stack = iaCustomStackGetItem.invoke(cs);
            return stack instanceof ItemStack is ? is.clone() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public @Nullable String resolveItemsAdderPlacedBlockId(Block block) {
        ensureIaInit();
        if (iaCustomBlockByPlaced == null || iaCustomBlockGetNsId == null) return null;
        try {
            Object cb = iaCustomBlockByPlaced.invoke(null, block);
            if (cb == null) return null;
            Object id = iaCustomBlockGetNsId.invoke(cb);
            return id != null ? String.valueOf(id) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static BlockFace resolve6WayFacing(Vector dir) {
        if (dir.getY() >= 0.62) return BlockFace.UP;
        if (dir.getY() <= -0.62) return BlockFace.DOWN;
        if (Math.abs(dir.getX()) >= Math.abs(dir.getZ())) {
            return dir.getX() >= 0 ? BlockFace.EAST : BlockFace.WEST;
        }
        return dir.getZ() >= 0 ? BlockFace.SOUTH : BlockFace.NORTH;
    }

    private static boolean hasPlayerNear(World w, double x, double y, double z, double rad) {
        double rSq = rad * rad;
        for (Player p : w.getPlayers()) {
            Location l = p.getLocation();
            double dx = l.getX() - x, dy = l.getY() - y, dz = l.getZ() - z;
            if (dx * dx + dy * dy + dz * dz <= rSq) return true;
        }
        return false;
    }

    private static boolean canBuild(Player p, Location loc) {
        return p.hasPermission("dragoncote.admin") || p.hasPermission("dcessentials.admin") || p.getGameMode() == GameMode.CREATIVE;
    }

    private static String coordKey(String world, int x, int y, int z) {
        return world.toLowerCase(Locale.ROOT) + ":" + x + "," + y + "," + z;
    }
}
