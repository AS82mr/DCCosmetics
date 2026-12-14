package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Roof-only attachment + permanent "nozzle points DOWN" orientation lock for the
 * {@code dc_slums:ship_thruster} furniture display, plus a light exhaust wash under the nozzle.
 * <p>
 * The model is authored hanging from the roof (mount plate at the top of the block, nozzle and flame
 * below it), so the display must always keep an identity transformation and zero pitch. Whatever the
 * furniture engine does when it spawns the entity (ceiling flips, pitch changes, late metadata
 * packets) is re-corrected here shortly after spawn, on chunk load and by a periodic enforcement pass.
 */
public class ShipThrusterService implements Listener {

    private static final String ID_MARKER = "ship_thruster";

    private final DCCosmetics plugin;
    private final Set<UUID> tracked = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<UUID, Long> lastHintMs = new ConcurrentHashMap<>();
    private BukkitTask vfxTask;
    private BukkitTask enforceTask;
    private boolean loggedSample = false;
    private int enforceTick = 0;

    public ShipThrusterService(DCCosmetics plugin) {
        this.plugin = plugin;
    }

    public void init() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (World w : Bukkit.getWorlds()) {
            for (ItemDisplay display : w.getEntitiesByClass(ItemDisplay.class)) {
                if (isShipThrusterDisplay(display)) normalizeThrusterDisplay(display);
            }
        }
        if (vfxTask != null) vfxTask.cancel();
        vfxTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickThrusterVfx, 20L, 5L);
        if (enforceTask != null) enforceTask.cancel();
        enforceTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickEnforce, 20L, 10L);
        plugin.getLogger().info("[ShipThruster] Roof-thruster orientation lock active (tracking "
                + tracked.size() + " placed thrusters).");
    }

    public void shutdown() {
        if (vfxTask != null) {
            vfxTask.cancel();
            vfxTask = null;
        }
        if (enforceTask != null) {
            enforceTask.cancel();
            enforceTask = null;
        }
        HandlerList.unregisterAll(this);
        tracked.clear();
        lastHintMs.clear();
    }

    // ------------------------------------------------------------------------------------------
    // Roof-only placement
    // ------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;

        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        if (hand == null) return;
        ItemStack used = hand == EquipmentSlot.HAND
                ? player.getInventory().getItemInMainHand()
                : player.getInventory().getItemInOffHand();
        if (!isShipThrusterItem(used)) return;

        // Only the underside of a roof block is a valid anchor
        if (event.getBlockFace() != BlockFace.DOWN) {
            event.setUseItemInHand(Event.Result.DENY);
            event.setCancelled(true);
            sendRoofHint(player, "&#38BDF8✦ Ship Thruster &8• &#FDE047Click the underside of a roof block to attach!");
            return;
        }

        Block below = clicked.getRelative(BlockFace.DOWN);
        if (!below.isReplaceable() && below.getType() != Material.BARRIER) {
            event.setUseItemInHand(Event.Result.DENY);
            event.setCancelled(true);
            sendRoofHint(player, "&#38BDF8✦ Ship Thruster &8• &#FDE047Clear the block directly beneath the roof first!");
        }
    }

    // ------------------------------------------------------------------------------------------
    // Orientation lock
    // ------------------------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitySpawn(EntitySpawnEvent event) {
        if (!(event.getEntity() instanceof ItemDisplay display)) return;
        // The furniture engine fills the item / transformation right after the entity exists -> re-check a few times
        for (long delay : new long[]{1L, 3L, 10L, 40L}) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (display.isValid() && isShipThrusterDisplay(display)) normalizeThrusterDisplay(display);
            }, delay);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!event.getChunk().isLoaded()) return;
            for (Entity ent : event.getChunk().getEntities()) {
                if (ent instanceof ItemDisplay display && isShipThrusterDisplay(display)) {
                    normalizeThrusterDisplay(display);
                }
            }
        }, 20L);
    }

    private static boolean isUpright(ItemDisplay display) {
        Transformation t = display.getTransformation();
        Quaternionf l = t.getLeftRotation();
        Quaternionf r = t.getRightRotation();
        Vector3f s = t.getScale();
        Vector3f tr = t.getTranslation();
        boolean identityL = Math.abs(l.x) < 1e-4 && Math.abs(l.y) < 1e-4 && Math.abs(l.z) < 1e-4 && Math.abs(Math.abs(l.w) - 1f) < 1e-4;
        boolean identityR = Math.abs(r.x) < 1e-4 && Math.abs(r.y) < 1e-4 && Math.abs(r.z) < 1e-4 && Math.abs(Math.abs(r.w) - 1f) < 1e-4;
        boolean unitScale = Math.abs(s.x - 1f) < 1e-3 && Math.abs(s.y - 1f) < 1e-3 && Math.abs(s.z - 1f) < 1e-3;
        boolean noShift = Math.abs(tr.x) < 1e-3 && Math.abs(tr.y) < 1e-3 && Math.abs(tr.z) < 1e-3;
        return identityL && identityR && unitScale && noShift
                && display.getItemDisplayTransform() == ItemDisplay.ItemDisplayTransform.NONE
                && Math.abs(display.getLocation().getPitch()) < 0.01f;
    }

    private void normalizeThrusterDisplay(ItemDisplay display) {
        if (!display.isValid()) return;
        tracked.add(display.getUniqueId());

        if (!loggedSample) {
            loggedSample = true;
            ItemMeta m = display.getItemStack().getItemMeta();
            String comp = m != null ? m.getAsComponentString() : "<no meta>";
            plugin.getLogger().info("[ShipThruster] First thruster display detected; item components: "
                    + (comp.length() > 220 ? comp.substring(0, 220) + "..." : comp));
        }

        if (isUpright(display)) {
            alignToRoof(display);
            return;
        }
        // Mount plate on top, nozzle + flame below: identity transform, zero pitch, yaw snapped to 90deg
        display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
        display.setTransformation(new Transformation(
                new Vector3f(0f, 0f, 0f), new Quaternionf(), new Vector3f(1f, 1f, 1f), new Quaternionf()));
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(0);
        float yaw = Math.round(display.getLocation().getYaw() / 90f) * 90f;
        display.setRotation(yaw, 0f);
        display.setViewRange(Math.max(2.2f, display.getViewRange()));
        alignToRoof(display);
    }

    /** Centers the display in the block directly under the roof block it hangs from. */
    private void alignToRoof(ItemDisplay display) {
        Location loc = display.getLocation();
        World w = loc.getWorld();
        if (w == null) return;
        int bx = loc.getBlockX();
        int bz = loc.getBlockZ();
        int slotY = (int) Math.floor(loc.getY());
        // entity may have been spawned at the roof block itself or one block lower
        if (isRoofSolid(w.getBlockAt(bx, slotY, bz))) slotY -= 1;
        if (!isRoofSolid(w.getBlockAt(bx, slotY + 1, bz))) return;
        double tx = bx + 0.5;
        double ty = slotY + 0.5;
        double tz = bz + 0.5;
        if (Math.abs(loc.getX() - tx) > 0.05 || Math.abs(loc.getY() - ty) > 0.05 || Math.abs(loc.getZ() - tz) > 0.05) {
            display.teleport(new Location(w, tx, ty, tz, loc.getYaw(), 0f));
        }
    }

    private static boolean isRoofSolid(Block b) {
        Material m = b.getType();
        return m.isSolid() && m != Material.BARRIER;
    }

    private void tickEnforce() {
        enforceTick++;
        Iterator<UUID> it = tracked.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            Entity ent = Bukkit.getEntity(id);
            if (!(ent instanceof ItemDisplay display) || !display.isValid()) {
                it.remove();
                continue;
            }
            if (!isUpright(display)) normalizeThrusterDisplay(display);
        }
        // Every ~2s discover thruster displays around players that were never seen via spawn / chunk events
        if (enforceTick % 4 == 0) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                for (Entity ent : p.getNearbyEntities(40, 40, 40)) {
                    if (ent instanceof ItemDisplay display && !tracked.contains(display.getUniqueId())
                            && isShipThrusterDisplay(display)) {
                        normalizeThrusterDisplay(display);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Exhaust wash
    // ------------------------------------------------------------------------------------------

    private void tickThrusterVfx() {
        if (tracked.isEmpty()) return;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (UUID id : tracked) {
            Entity ent = Bukkit.getEntity(id);
            if (!(ent instanceof ItemDisplay display) || !display.isValid()) continue;
            Location loc = display.getLocation();
            World w = loc.getWorld();
            if (w == null) continue;

            boolean near = false;
            for (Player p : w.getPlayers()) {
                if (p.getLocation().distanceSquared(loc) <= 40.0 * 40.0) {
                    near = true;
                    break;
                }
            }
            if (!near) continue;

            // flame tip is ~1 block under the nozzle (block bottom = loc.y - 0.5)
            Location tip = loc.clone().add(rng.nextDouble(-0.10, 0.10), -1.45, rng.nextDouble(-0.10, 0.10));
            w.spawnParticle(Particle.SOUL_FIRE_FLAME, tip, 0,
                    rng.nextDouble(-0.02, 0.02), -0.30, rng.nextDouble(-0.02, 0.02), 1.0);
            if (rng.nextInt(4) == 0) {
                w.spawnParticle(Particle.CLOUD, tip.clone().add(0, -0.4, 0), 0,
                        rng.nextDouble(-0.04, 0.04), -0.20, rng.nextDouble(-0.04, 0.04), 0.7);
            }
        }
    }

    private void sendRoofHint(Player player, String msg) {
        long now = System.currentTimeMillis();
        if (now - lastHintMs.getOrDefault(player.getUniqueId(), 0L) < 900L) return;
        lastHintMs.put(player.getUniqueId(), now);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 0.65f, 0.7f);
        player.sendActionBar(ColorUtil.toComponent(msg));
    }

    // ------------------------------------------------------------------------------------------
    // Detection (engine-agnostic: scans the item's full component string + custom data)
    // ------------------------------------------------------------------------------------------

    private static boolean isShipThrusterDisplay(ItemDisplay display) {
        if (isShipThrusterItem(display.getItemStack())) return true;
        PersistentDataContainer pdc = display.getPersistentDataContainer();
        for (NamespacedKey k : pdc.getKeys()) {
            if (k.toString().toLowerCase().contains(ID_MARKER)) return true;
            try {
                String s = pdc.get(k, PersistentDataType.STRING);
                if (s != null && s.toLowerCase().contains(ID_MARKER)) return true;
            } catch (Throwable ignored) {
                // value is not a string
            }
        }
        for (String tag : display.getScoreboardTags()) {
            if (tag.toLowerCase().contains(ID_MARKER)) return true;
        }
        return false;
    }

    public static boolean isShipThrusterItem(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        try {
            String comps = meta.getAsComponentString();
            if (comps != null && comps.toLowerCase().contains(ID_MARKER)) return true;
        } catch (Throwable ignored) {
            // fall through to PDC scan
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        for (NamespacedKey k : pdc.getKeys()) {
            if (k.toString().toLowerCase().contains(ID_MARKER)) return true;
            try {
                String s = pdc.get(k, PersistentDataType.STRING);
                if (s != null && s.toLowerCase().contains(ID_MARKER)) return true;
            } catch (Throwable ignored) {
                // value is not a string
            }
        }
        return false;
    }
}
