package dc.dcessentials.modules.forge.model;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.hook.ExecutableItemsHook;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemRegistry;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Locale;
import java.util.Map;

/**
 * Deterministic ingredient descriptor supporting Vanilla Materials, native DCEItems,
 * and ExecutableItems, with exact matching, atomic removal, and full refund support.
 */
public record ForgeIngredient(
        Kind kind,
        String id,
        Material material,
        int amount,
        String displayName
) {
    public enum Kind {
        VANILLA,
        DCE_ITEM,
        EXECUTABLE_ITEM
    }

    private static final NamespacedKey EI_ID_KEY = new NamespacedKey("executableitems", "ei-id");

    public static ForgeIngredient vanilla(Material mat, int amount) {
        String pretty = formatMaterialName(mat);
        return new ForgeIngredient(Kind.VANILLA, mat.name(), mat, Math.max(1, amount), pretty);
    }

    public static ForgeIngredient dceItem(String dceId, int amount, String fallbackName, Material fallbackMat) {
        String cleanId = dceId.toLowerCase(Locale.ROOT);
        return new ForgeIngredient(Kind.DCE_ITEM, cleanId, fallbackMat != null ? fallbackMat : Material.AMETHYST_SHARD,
                Math.max(1, amount), fallbackName != null ? fallbackName : cleanId);
    }

    public static ForgeIngredient executableItem(String eiId, int amount, String fallbackName, Material fallbackMat) {
        return new ForgeIngredient(Kind.EXECUTABLE_ITEM, eiId, fallbackMat != null ? fallbackMat : Material.NETHER_STAR,
                Math.max(1, amount), fallbackName != null ? fallbackName : eiId);
    }

    public static ForgeIngredient parseToken(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] parts = raw.trim().split(":");
        if (parts.length < 2) return null;

        int qty = 1;
        if (parts.length >= 3) {
            try {
                qty = Math.max(1, Integer.parseInt(parts[2].trim()));
            } catch (NumberFormatException ignored) {}
        }

        String scope = parts[0].trim().toLowerCase(Locale.ROOT);
        String key = parts[1].trim();
        if (scope.equals("dce") || scope.equals("dce_item")) {
            return dceItem(key, qty, null, Material.AMETHYST_SHARD);
        } else if (scope.equals("ei") || scope.equals("executable")) {
            return executableItem(key, qty, null, Material.NETHER_STAR);
        } else {
            Material mat = Material.matchMaterial(key.toUpperCase(Locale.ROOT));
            if (mat == null && parts.length == 2) {
                mat = Material.matchMaterial(scope.toUpperCase(Locale.ROOT));
                if (mat != null) {
                    try {
                        qty = Math.max(1, Integer.parseInt(key));
                    } catch (NumberFormatException ignored) {}
                }
            }
            if (mat != null) {
                return vanilla(mat, qty);
            }
        }
        return null;
    }

    public String toConfigToken() {
        return switch (kind) {
            case VANILLA -> "vanilla:" + material.name() + ":" + amount;
            case DCE_ITEM -> "dce:" + id + ":" + amount;
            case EXECUTABLE_ITEM -> "ei:" + id + ":" + amount;
        };
    }

    public String resolveDisplayName() {
        if (kind == Kind.DCE_ITEM) {
            ItemModule mod = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getItemModule() : null;
            DCEItem dce = (mod != null && mod.getItemRegistry() != null) ? mod.getItemRegistry().getItem(id) : null;
            if (dce != null && dce.getDisplayName() != null) {
                return ChatColor.stripColor(dc.dcessentials.core.util.ColorUtil.colorize(dce.getDisplayName()));
            }
        }
        return displayName != null ? displayName : id;
    }

    public boolean matches(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) return false;
        ItemMeta meta = stack.hasItemMeta() ? stack.getItemMeta() : null;

        switch (kind) {
            case VANILLA -> {
                if (stack.getType() != material) return false;
                // Strictly require clean vanilla materials (never accidentally consume custom DCE or EI items)
                if (meta != null) {
                    var pdc = meta.getPersistentDataContainer();
                    if (pdc.has(ItemRegistry.ITEM_ID_KEY, PersistentDataType.STRING)) return false;
                    if (pdc.has(EI_ID_KEY, PersistentDataType.STRING)) return false;
                    if (meta.hasCustomModelData()) return false;
                }
                return true;
            }
            case DCE_ITEM -> {
                if (meta == null) return false;
                String itemId = meta.getPersistentDataContainer().get(ItemRegistry.ITEM_ID_KEY, PersistentDataType.STRING);
                if (id.equalsIgnoreCase(itemId)) return true;
                // Compatibility alias: Legacy EI tesseractenergy counts for tesseract_cube if held
                if ("tesseract_cube".equalsIgnoreCase(id)) {
                    String eiId = meta.getPersistentDataContainer().get(EI_ID_KEY, PersistentDataType.STRING);
                    return "tesseractenergy".equalsIgnoreCase(eiId);
                }
                return false;
            }
            case EXECUTABLE_ITEM -> {
                if (meta == null) return false;
                String eiId = meta.getPersistentDataContainer().get(EI_ID_KEY, PersistentDataType.STRING);
                return id.equalsIgnoreCase(eiId);
            }
        }
        return false;
    }

    public int countInInventory(Player player) {
        if (player == null) return 0;
        int total = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (matches(stack)) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    public boolean consumeFromInventory(Player player) {
        if (player == null || countInInventory(player) < amount) return false;
        PlayerInventory inv = player.getInventory();
        ItemStack[] contents = inv.getStorageContents();
        int remaining = amount;

        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack stack = contents[i];
            if (!matches(stack)) continue;
            int take = Math.min(remaining, stack.getAmount());
            int left = stack.getAmount() - take;
            contents[i] = (left <= 0) ? null : stack;
            if (left > 0) stack.setAmount(left);
            remaining -= take;
        }
        inv.setStorageContents(contents);
        return remaining == 0;
    }

    public void refundToPlayer(Player player) {
        if (player == null || !player.isOnline()) return;
        ItemStack refundStack = buildSampleStack(amount);
        if (refundStack == null || refundStack.getType().isAir()) return;

        int maxStack = Math.max(1, refundStack.getMaxStackSize());
        int left = amount;
        while (left > 0) {
            int batch = Math.min(maxStack, left);
            ItemStack chunk = refundStack.clone();
            chunk.setAmount(batch);
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(chunk);
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
            left -= batch;
        }
    }

    public ItemStack buildSampleStack(int qty) {
        int clamped = Math.max(1, qty);
        switch (kind) {
            case VANILLA -> {
                return new ItemStack(material, clamped);
            }
            case DCE_ITEM -> {
                ItemModule mod = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getItemModule() : null;
                if (mod != null && mod.getItemRegistry() != null) {
                    ItemStack created = mod.getItemRegistry().createItemStack(id, clamped);
                    if (created != null) return created;
                }
                return new ItemStack(material, clamped);
            }
            case EXECUTABLE_ITEM -> {
                if (ExecutableItemsHook.isAvailable()) {
                    ItemStack ei = ExecutableItemsHook.buildExecutableItem(id, clamped);
                    if (ei != null) return ei;
                }
                return new ItemStack(material, clamped);
            }
        }
        return new ItemStack(material, clamped);
    }

    private static String formatMaterialName(Material mat) {
        String[] parts = mat.name().split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1).toLowerCase(Locale.ROOT)).append(" ");
        }
        return sb.toString().trim();
    }
}
