package dc.dcessentials.modules.items.util;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.items.listener.ScrollDragListener;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemCategory;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.scroll.ScrollType;
import dc.dcessentials.modules.teleportation.KeystoneDetector;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/**
 * Unified Infusion Socket capacity & multi-slot PDC persistence helper (Phase 4 Forge).
 * Honors base DCEItem socket definitions PLUS permanent Forge-unlocked socket expansions
 * stored in item PDC (`dce_extra_sockets`, `socket_combat_slots`, `socket_mastery_slots`).
 */
public final class SocketCapacityHelper {

    public static final NamespacedKey EXTRA_SOCKETS_KEY = new NamespacedKey(DCCosmetics.getInstance(), "dce_extra_sockets");
    public static final NamespacedKey SOCKET_COMBAT_SLOTS_KEY = new NamespacedKey(DCCosmetics.getInstance(), "socket_combat_slots");
    public static final NamespacedKey SOCKET_MASTERY_SLOTS_KEY = new NamespacedKey(DCCosmetics.getInstance(), "socket_mastery_slots");

    private SocketCapacityHelper() {}

    public static Map<ScrollType, Integer> getExtraSocketsMap(ItemStack item) {
        Map<ScrollType, Integer> map = new EnumMap<>(ScrollType.class);
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return map;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return map;
        String raw = meta.getPersistentDataContainer().get(EXTRA_SOCKETS_KEY, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) return map;

        for (String token : raw.split(",")) {
            String[] kv = token.trim().split(":");
            if (kv.length != 2) continue;
            try {
                ScrollType type = ScrollType.valueOf(kv[0].trim().toUpperCase(Locale.ROOT));
                int count = Math.max(0, Integer.parseInt(kv[1].trim()));
                if (count > 0) {
                    map.put(type, count);
                }
            } catch (Exception ignored) {}
        }
        return map;
    }

    public static int getExtraSocketCount(ItemStack item, ScrollType type) {
        if (item == null || type == null) return 0;
        return getExtraSocketsMap(item).getOrDefault(type, 0);
    }

    public static int getTotalExtraSockets(ItemStack item) {
        int sum = 0;
        for (int v : getExtraSocketsMap(item).values()) sum += v;
        return sum;
    }

    public static int getMaxAllowedCapacity(DCEItem dceItem, ItemStack item, ScrollType type) {
        if (type == null) return 0;
        return switch (type) {
            case COMBAT, MASTERY -> 2;
            case COSMETIC -> 1;
            case KEYSTONE -> {
                KeystoneTier tier = KeystoneDetector.tierOf(item);
                if (tier == KeystoneTier.NONE) yield 0;
                yield Math.min(4, tier.getSockets() + 1);
            }
            case UTILITY -> 1;
        };
    }

    public static boolean isEligibleForSocketUnlock(DCEItem dceItem, ItemStack item, ScrollType type) {
        if (item == null || item.getType().isAir() || type == null) return false;
        if (type == ScrollType.KEYSTONE) {
            if (KeystoneDetector.tierOf(item) == KeystoneTier.NONE) return false;
        } else if (dceItem != null) {
            ItemCategory cat = dceItem.getCategory();
            if (cat == ItemCategory.SCROLL || cat == ItemCategory.COSMETIC_SCROLL
                    || cat == ItemCategory.COSMETIC || cat == ItemCategory.PET
                    || cat == ItemCategory.VOUCHER || cat == ItemCategory.ITEM
                    || cat == ItemCategory.INGREDIENT || cat == ItemCategory.KEYSTONE) {
                return false;
            }
            if (type == ScrollType.COMBAT && cat != ItemCategory.WEAPON && cat != ItemCategory.ACCESSORY) {
                return false;
            }
            if (type == ScrollType.COSMETIC && cat != ItemCategory.ARMOR && cat != ItemCategory.WEAPON && cat != ItemCategory.TOOL) {
                return false;
            }
        } else {
            if (!ItemRegistry.isEligibleEquipment(item.getType())) return false;
            ItemCategory detected = ItemCategory.detectFromMaterial(item.getType());
            if (type == ScrollType.COMBAT && detected != ItemCategory.WEAPON) return false;
        }
        int current = getEffectiveCapacity(dceItem, item, type);
        int maxAllowed = getMaxAllowedCapacity(dceItem, item, type);
        return current < maxAllowed;
    }

    /**
     * Permanently increments PDC extra socket capacity for {@code type} on {@code item}.
     * Returns true if capacity increased.
     */
    public static boolean addExtraSocket(DCEItem dceItem, ItemStack item, ScrollType type) {
        if (!isEligibleForSocketUnlock(dceItem, item, type)) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;

        Map<ScrollType, Integer> map = getExtraSocketsMap(item);
        map.put(type, map.getOrDefault(type, 0) + 1);

        List<String> parts = new ArrayList<>();
        for (Map.Entry<ScrollType, Integer> e : map.entrySet()) {
            if (e.getValue() > 0) {
                parts.add(e.getKey().name() + ":" + e.getValue());
            }
        }
        meta.getPersistentDataContainer().set(EXTRA_SOCKETS_KEY, PersistentDataType.STRING, String.join(",", parts));
        item.setItemMeta(meta);
        return true;
    }

    public static int getEffectiveCapacity(DCEItem dceItem, ItemStack item, ScrollType type) {
        if (type == null) return 0;
        int base = (dceItem != null && dceItem.allowsSocket(type)) ? dceItem.getSocketCapacity(type) : 0;
        if (type == ScrollType.KEYSTONE && base == 0 && item != null) {
            KeystoneTier kt = KeystoneDetector.tierOf(item);
            if (kt != KeystoneTier.NONE) base = kt.getSockets();
        }
        int extra = getExtraSocketCount(item, type);
        int total = base + extra;
        int cap = getMaxAllowedCapacity(dceItem, item, type);
        return cap > 0 ? Math.min(cap, total) : total;
    }

    public static List<String> getInstalledScrollIds(ItemStack item, ScrollType type) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta() || type == null) {
            return Collections.emptyList();
        }
        if (type == ScrollType.KEYSTONE) {
            return KeystoneDetector.socketedScrolls(item);
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return Collections.emptyList();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();

        NamespacedKey listKey = (type == ScrollType.COMBAT) ? SOCKET_COMBAT_SLOTS_KEY
                : (type == ScrollType.MASTERY ? SOCKET_MASTERY_SLOTS_KEY : null);
        NamespacedKey singleKey = (type == ScrollType.COMBAT) ? ScrollDragListener.SOCKET_COMBAT_KEY
                : (type == ScrollType.MASTERY ? ScrollDragListener.SOCKET_MASTERY_KEY : null);

        if (listKey != null && pdc.has(listKey, PersistentDataType.STRING)) {
            String raw = pdc.get(listKey, PersistentDataType.STRING);
            if (raw != null && !raw.isBlank()) {
                List<String> out = new ArrayList<>();
                for (String token : raw.split(",")) {
                    String trimmed = token.trim();
                    if (!trimmed.isEmpty()) out.add(trimmed);
                }
                return Collections.unmodifiableList(out);
            }
        }
        if (singleKey != null && pdc.has(singleKey, PersistentDataType.STRING)) {
            String single = pdc.get(singleKey, PersistentDataType.STRING);
            if (single != null && !single.isBlank()) {
                return List.of(single.trim());
            }
        }
        return Collections.emptyList();
    }

    public static void writeInstalledScrollIds(ItemStack item, ScrollType type, List<String> scrollIds) {
        if (item == null || item.getType().isAir() || type == null) return;
        if (type == ScrollType.KEYSTONE) {
            KeystoneDetector.writeSocketedScrolls(item, scrollIds);
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        List<String> cleaned = new ArrayList<>();
        if (scrollIds != null) {
            for (String s : scrollIds) {
                if (s != null && !s.isBlank()) cleaned.add(s.trim());
            }
        }

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        NamespacedKey listKey = (type == ScrollType.COMBAT) ? SOCKET_COMBAT_SLOTS_KEY
                : (type == ScrollType.MASTERY ? SOCKET_MASTERY_SLOTS_KEY : null);
        NamespacedKey singleKey = (type == ScrollType.COMBAT) ? ScrollDragListener.SOCKET_COMBAT_KEY
                : (type == ScrollType.MASTERY ? ScrollDragListener.SOCKET_MASTERY_KEY : null);

        if (cleaned.isEmpty()) {
            if (listKey != null) pdc.remove(listKey);
            if (singleKey != null) pdc.remove(singleKey);
        } else {
            if (listKey != null) pdc.set(listKey, PersistentDataType.STRING, String.join(",", cleaned));
            if (singleKey != null) pdc.set(singleKey, PersistentDataType.STRING, cleaned.get(0));
        }
        item.setItemMeta(meta);
    }
}
