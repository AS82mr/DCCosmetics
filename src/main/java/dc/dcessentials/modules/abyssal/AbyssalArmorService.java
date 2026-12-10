package dc.dcessentials.modules.abyssal;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.ItemRegistry;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Validates Abyssal Armor Dive Suits ({@code abyssal_epic_*}, {@code abyssal_legendary_*},
 * {@code abyssal_mastery_*}) and manages temporary helmet atmospheric overlay binding.
 */
public class AbyssalArmorService {

    public static final NamespacedKey BOUND_OVERLAY_KEY = new NamespacedKey("dcessentials", "abyssal_overlay_bound");

    public record SuitStatus(boolean complete, int minTier, String tierLabel, List<String> missingSlots) {}

    private final DCCosmetics plugin;
    private final AbyssalConfig config;

    public AbyssalArmorService(DCCosmetics plugin, AbyssalConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public SuitStatus evaluateSuit(@Nullable Player player) {
        if (player == null) {
            return new SuitStatus(false, 0, "None", List.of("Helmet", "Chestplate", "Leggings", "Boots"));
        }
        PlayerInventory inv = player.getInventory();
        List<String> missing = new ArrayList<>(4);
        int minTier = Integer.MAX_VALUE;

        int hTier = getAbyssalArmorTier(inv.getHelmet(), "helmet");
        if (hTier <= 0) missing.add("Helmet");
        else minTier = Math.min(minTier, hTier);

        int cTier = getAbyssalArmorTier(inv.getChestplate(), "chestplate");
        if (cTier <= 0) missing.add("Chestplate");
        else minTier = Math.min(minTier, cTier);

        int lTier = getAbyssalArmorTier(inv.getLeggings(), "leggings");
        if (lTier <= 0) missing.add("Leggings");
        else minTier = Math.min(minTier, lTier);

        int bTier = getAbyssalArmorTier(inv.getBoots(), "boots");
        if (bTier <= 0) missing.add("Boots");
        else minTier = Math.min(minTier, bTier);

        if (!missing.isEmpty() || minTier == Integer.MAX_VALUE) {
            return new SuitStatus(false, 0, "Incomplete", missing);
        }
        String label = switch (minTier) {
            case 1 -> "Epic Dive Suit";
            case 2 -> "Legendary Resonant Suit";
            default -> "Mastery Sovereign Suit";
        };
        return new SuitStatus(true, minTier, label, List.of());
    }

    public boolean isAbyssalArmorPiece(@Nullable ItemStack item) {
        return getAbyssalArmorTier(item, null) > 0;
    }

    public int getAbyssalArmorTier(@Nullable ItemStack item, @Nullable String expectedSuffix) {
        if (item == null || item.getType().isAir()) return 0;
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return 0;
        String id = reg.getItemId(item);
        if (id == null || id.isBlank()) return 0;
        String lower = id.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("abyssal_")) return 0;
        if (expectedSuffix != null && !lower.endsWith("_" + expectedSuffix)) return 0;

        if (lower.startsWith("abyssal_diver_mastery_") || lower.startsWith("abyssal_mastery_")) return 3;
        if (lower.startsWith("abyssal_diver_legendary_") || lower.startsWith("abyssal_legendary_")) return 2;
        if (lower.startsWith("abyssal_diver_epic_") || lower.startsWith("abyssal_epic_")) return 1;
        return 0;
    }

    /**
     * Attaches or clears the subtle Abyssal fever-dream visor overlay on the worn Abyssal Helmet
     * ONLY while inside {@code abyssal} (never leaving artifacts in the Real World).
     */
    public void syncHelmetOverlay(Player player, boolean insideAbyssal) {
        if (player == null || !player.isOnline()) return;
        ItemStack helmet = player.getInventory().getHelmet();
        if (helmet == null || helmet.getType().isAir() || !helmet.hasItemMeta()) return;
        ItemMeta meta = helmet.getItemMeta();
        if (meta == null) return;

        boolean shouldHave = insideAbyssal && config.isAtmosphereEnabled() && config.isHelmetOverlayEnabled()
                && getAbyssalArmorTier(helmet, "helmet") > 0;
        boolean currentlyBound = meta.getPersistentDataContainer().has(BOUND_OVERLAY_KEY, PersistentDataType.BYTE);
        NamespacedKey key = NamespacedKey.fromString(config.getHelmetOverlayKey());

        if (shouldHave && key != null) {
            try {
                EquippableComponent eq = meta.getEquippable();
                NamespacedKey curCam = eq.getCameraOverlay();
                if (!currentlyBound || !key.equals(curCam)) {
                    eq.setSlot(EquipmentSlot.HEAD);
                    eq.setModel(null);
                    eq.setSwappable(true);
                    eq.setEquipOnInteract(true);
                    eq.setDispensable(true);
                    eq.setCameraOverlay(key);
                    meta.setEquippable(eq);
                    meta.getPersistentDataContainer().set(BOUND_OVERLAY_KEY, PersistentDataType.BYTE, (byte) 1);
                    helmet.setItemMeta(meta);
                    player.getInventory().setHelmet(helmet);
                }
            } catch (Throwable ignored) {}
        } else if (!shouldHave && currentlyBound) {
            try {
                EquippableComponent eq = meta.getEquippable();
                eq.setSlot(EquipmentSlot.HEAD);
                eq.setModel(null);
                eq.setCameraOverlay(null);
                meta.setEquippable(eq);
                meta.getPersistentDataContainer().remove(BOUND_OVERLAY_KEY);
                helmet.setItemMeta(meta);
                player.getInventory().setHelmet(helmet);
            } catch (Throwable ignored) {}
        }
    }
}
