package dc.dcessentials.modules.items;

import dc.dccosmetics.DCCosmetics;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Enforces 3-minute owner-exclusive drop locks across crystal mining, mob kills,
 * block breaks, Magnet vacuums, and vanilla/hopper pickups.
 *
 * <p>Overflow drops left on the ground remain exclusively claimable by their owner for
 * {@link #EXCLUSIVE_DURATION_MS} (3 minutes), after which they automatically open to anyone.
 */
public final class DropOwnershipService implements Listener {

    public static final NamespacedKey OWNER_UUID_KEY = new NamespacedKey("dcessentials", "drop_owner_uuid");
    public static final NamespacedKey UNLOCK_AT_MS_KEY = new NamespacedKey("dcessentials", "drop_unlock_ms");
    public static final long EXCLUSIVE_DURATION_MS = 180_000L; // 3 minutes

    private DropOwnershipService() {}

    public static void register(DCCosmetics plugin) {
        Bukkit.getPluginManager().registerEvents(new DropOwnershipService(), plugin);
    }

    /**
     * Tries inserting {@code stack} directly into {@code owner}'s inventory; any overflow
     * that cannot fit drops at {@code dropLoc} locked exclusively to {@code owner} for 3 minutes.
     */
    public static void deliverOrDropExclusive(@Nullable Player owner, Location dropLoc, @Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir() || dropLoc == null || dropLoc.getWorld() == null) return;
        if (owner == null || !owner.isOnline()) {
            dropLoc.getWorld().dropItemNaturally(dropLoc, stack.clone());
            return;
        }
        Map<Integer, ItemStack> overflow = owner.getInventory().addItem(stack.clone());
        if (overflow.isEmpty()) {
            owner.playSound(owner.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.35f, 1.45f);
            return;
        }
        for (ItemStack rem : overflow.values()) {
            if (rem != null && !rem.getType().isAir()) {
                dropExclusiveItem(owner, dropLoc, rem);
            }
        }
    }

    /**
     * Spawns a natural ground drop tagged exclusively for {@code owner} for 3 minutes.
     */
    public static @Nullable Item dropExclusiveItem(@Nullable Player owner, Location dropLoc, @Nullable ItemStack stack) {
        return dropExclusiveItem(owner, dropLoc, stack, null);
    }

    /**
     * Spawns a ground drop tagged exclusively for {@code owner} for 3 minutes at the exact
     * {@code dropLoc} with optional deterministic velocity (avoids upward scatter into ceilings/walls).
     */
    public static @Nullable Item dropExclusiveItem(@Nullable Player owner, Location dropLoc, @Nullable ItemStack stack,
                                                   @Nullable org.bukkit.util.Vector velocity) {
        if (stack == null || stack.getType().isAir() || dropLoc == null || dropLoc.getWorld() == null) return null;
        Item drop = (velocity != null)
                ? dropLoc.getWorld().dropItem(dropLoc, stack.clone(), ent -> ent.setVelocity(velocity))
                : dropLoc.getWorld().dropItemNaturally(dropLoc, stack.clone());
        if (owner != null) {
            tagDrop(owner.getUniqueId(), drop, System.currentTimeMillis());
        }
        return drop;
    }

    public static void tagDrop(@Nullable UUID ownerUuid, @Nullable Item drop, long nowMs) {
        if (ownerUuid == null || drop == null || !drop.isValid()) return;
        PersistentDataContainer pdc = drop.getPersistentDataContainer();
        pdc.set(OWNER_UUID_KEY, PersistentDataType.STRING, ownerUuid.toString());
        pdc.set(UNLOCK_AT_MS_KEY, PersistentDataType.LONG, nowMs + EXCLUSIVE_DURATION_MS);
    }

    /**
     * Returns {@code true} if {@code drop} has no active exclusive lock, its 3-minute lock
     * has expired, or {@code accessor} is the rightful owner.
     */
    public static boolean canAccess(@Nullable Entity accessor, @Nullable Item drop, long nowMs) {
        if (drop == null || !drop.isValid()) return false;
        PersistentDataContainer pdc = drop.getPersistentDataContainer();
        String ownerStr = pdc.get(OWNER_UUID_KEY, PersistentDataType.STRING);
        if (ownerStr == null || ownerStr.isBlank()) return true;

        Long unlockAt = pdc.get(UNLOCK_AT_MS_KEY, PersistentDataType.LONG);
        if (unlockAt != null && nowMs >= unlockAt) {
            // 3 minutes elapsed -> unlock publicly for anyone
            pdc.remove(OWNER_UUID_KEY);
            pdc.remove(UNLOCK_AT_MS_KEY);
            return true;
        }
        return accessor instanceof Player player && player.getUniqueId().toString().equals(ownerStr);
    }

    public static boolean isLockedToAnyone(Item drop, long nowMs) {
        PersistentDataContainer pdc = drop.getPersistentDataContainer();
        String ownerStr = pdc.get(OWNER_UUID_KEY, PersistentDataType.STRING);
        if (ownerStr == null || ownerStr.isBlank()) return false;
        Long unlockAt = pdc.get(UNLOCK_AT_MS_KEY, PersistentDataType.LONG);
        if (unlockAt != null && nowMs >= unlockAt) {
            pdc.remove(OWNER_UUID_KEY);
            pdc.remove(UNLOCK_AT_MS_KEY);
            return false;
        }
        return true;
    }

    /**
     * Fast check whether at least 1 item of {@code stack} can fit in {@code inv} without blocking
     * ground drops owned by full-inventory players in Magnet loops.
     */
    public static boolean hasSpaceFor(@Nullable Inventory inv, @Nullable ItemStack stack) {
        if (inv == null || stack == null || stack.getType().isAir()) return false;
        if (inv.firstEmpty() != -1) return true;
        int maxStack = stack.getMaxStackSize();
        for (ItemStack slot : inv.getStorageContents()) {
            if (slot == null || slot.getType().isAir()) return true;
            if (slot.getAmount() < maxStack && slot.isSimilar(stack)) return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPickup(EntityPickupItemEvent event) {
        if (!canAccess(event.getEntity(), event.getItem(), System.currentTimeMillis())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent event) {
        if (isLockedToAnyone(event.getItem(), System.currentTimeMillis())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockDrop(BlockDropItemEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;
        long now = System.currentTimeMillis();
        for (Item drop : event.getItems()) {
            tagDrop(player.getUniqueId(), drop, now);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityDeath(EntityDeathEvent event) {
        if (event.getEntity() instanceof Player) return;
        Player killer = event.getEntity().getKiller();
        if (killer == null || event.getDrops().isEmpty()) return;

        // Custom JunkBots manage their own direct-or-exclusive drops inside AbyssalJunkBotService
        if (dc.dcessentials.modules.abyssal.AbyssalJunkBotService.isJunkBot(event.getEntity())) {
            return;
        }

        Location dropLoc = event.getEntity().getLocation().clone().add(0, 0.25, 0);
        List<ItemStack> items = new ArrayList<>(event.getDrops());
        event.getDrops().clear();
        for (ItemStack item : items) {
            if (item != null && !item.getType().isAir()) {
                dropExclusiveItem(killer, dropLoc, item);
            }
        }
    }
}
