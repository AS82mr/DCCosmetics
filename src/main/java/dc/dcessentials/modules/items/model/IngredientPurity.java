package dc.dcessentials.modules.items.model;

import dc.dccosmetics.DCCosmetics;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Dragoncote Ingredient Purity system — replaces "compacted/enchanted" item tiers with
 * stackable Purity Grades stored in item PDC ({@code dce_purity_pct} / {@code dce_purity_tier}).
 * Higher purity grades scale both drop rarity VFX and future Recycling yield multipliers.
 */
public final class IngredientPurity {

    public static final NamespacedKey PURITY_PCT_KEY = DCCosmetics.getInstance() != null
            ? new NamespacedKey(DCCosmetics.getInstance(), "dce_purity_pct")
            : new NamespacedKey("dcessentials", "dce_purity_pct");
    public static final NamespacedKey PURITY_TIER_KEY = DCCosmetics.getInstance() != null
            ? new NamespacedKey(DCCosmetics.getInstance(), "dce_purity_tier")
            : new NamespacedKey("dcessentials", "dce_purity_tier");

    public enum Grade {
        IMPURE("Impure", 20, ItemRarity.COMMON, "&7", "◇", 1.0, 46.0),
        STANDARD("Standard", 45, ItemRarity.UNCOMMON, "<#55FF55>", "◈", 1.75, 28.0),
        REFINED("Refined", 70, ItemRarity.RARE, "<#0098FF>", "❖", 3.0, 15.0),
        PURE("Pure", 90, ItemRarity.EPIC, "<#8A00FF>", "✦", 5.5, 8.0),
        PRISTINE("Pristine", 100, ItemRarity.LEGENDARY, "<#FFD700>", "✧", 10.0, 3.0);

        private final String displayName;
        private final int percent;
        private final ItemRarity rarity;
        private final String colorHex;
        private final String icon;
        private final double valueMultiplier;
        private final double baseDropWeight;

        Grade(String displayName, int percent, ItemRarity rarity, String colorHex,
              String icon, double valueMultiplier, double baseDropWeight) {
            this.displayName = displayName;
            this.percent = percent;
            this.rarity = rarity;
            this.colorHex = colorHex;
            this.icon = icon;
            this.valueMultiplier = valueMultiplier;
            this.baseDropWeight = baseDropWeight;
        }

        public String getDisplayName() { return displayName; }
        public int getPercent() { return percent; }
        public ItemRarity getRarity() { return rarity; }
        public String getColorHex() { return colorHex; }
        public String getIcon() { return icon; }
        public double getValueMultiplier() { return valueMultiplier; }
        public double getBaseDropWeight() { return baseDropWeight; }

        public String getSegmentedBar() {
            int filled = Math.max(1, Math.min(10, Math.round(percent / 10.0f)));
            StringBuilder sb = new StringBuilder(colorHex);
            for (int i = 0; i < filled; i++) sb.append('■');
            if (filled < 10) {
                sb.append("&8");
                for (int i = filled; i < 10; i++) sb.append('▪');
            }
            return sb.toString();
        }
    }

    private IngredientPurity() {}

    public static @Nullable Grade parse(@Nullable String input) {
        if (input == null || input.isBlank()) return null;
        String clean = input.trim().toLowerCase(Locale.ROOT);
        for (Grade g : Grade.values()) {
            if (g.name().equalsIgnoreCase(clean) || g.getDisplayName().equalsIgnoreCase(clean)) {
                return g;
            }
        }
        try {
            int pct = Integer.parseInt(clean.replace("%", ""));
            return fromPercent(pct);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static Grade fromPercent(int pct) {
        if (pct >= 98) return Grade.PRISTINE;
        if (pct >= 82) return Grade.PURE;
        if (pct >= 58) return Grade.REFINED;
        if (pct >= 32) return Grade.STANDARD;
        return Grade.IMPURE;
    }

    /**
     * Weighted drop roll for mined/looted Abyssal Sump ingredients.
     * Higher {@code fortuneFactor} (e.g. from Gathering Prosperity / skills) shifts weights toward Pure/Pristine.
     */
    public static Grade rollDropGrade(double fortuneFactor) {
        double boost = Math.max(0.0, Math.min(3.0, fortuneFactor));
        double wImpure = Math.max(12.0, Grade.IMPURE.baseDropWeight - boost * 9.0);
        double wStd = Grade.STANDARD.baseDropWeight;
        double wRef = Grade.REFINED.baseDropWeight * (1.0 + boost * 0.45);
        double wPure = Grade.PURE.baseDropWeight * (1.0 + boost * 0.75);
        double wPrist = Grade.PRISTINE.baseDropWeight * (1.0 + boost * 1.15);

        double total = wImpure + wStd + wRef + wPure + wPrist;
        double roll = ThreadLocalRandom.current().nextDouble(total);
        if ((roll -= wImpure) < 0) return Grade.IMPURE;
        if ((roll -= wStd) < 0) return Grade.STANDARD;
        if ((roll -= wRef) < 0) return Grade.REFINED;
        if ((roll -= wPure) < 0) return Grade.PURE;
        return Grade.PRISTINE;
    }

    public static boolean hasPurity(@Nullable ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return false;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return false;
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        return pdc.has(PURITY_PCT_KEY, PersistentDataType.INTEGER)
                || pdc.has(PURITY_TIER_KEY, PersistentDataType.STRING);
    }

    public static @Nullable Grade getGrade(@Nullable ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return null;
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String tier = pdc.get(PURITY_TIER_KEY, PersistentDataType.STRING);
        if (tier != null) {
            Grade parsed = parse(tier);
            if (parsed != null) return parsed;
        }
        Integer pct = pdc.get(PURITY_PCT_KEY, PersistentDataType.INTEGER);
        return pct != null ? fromPercent(pct) : null;
    }

    public static void stampPurity(@Nullable ItemStack stack, @Nullable Grade grade) {
        if (stack == null || grade == null) return;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return;
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(PURITY_PCT_KEY, PersistentDataType.INTEGER, grade.getPercent());
        pdc.set(PURITY_TIER_KEY, PersistentDataType.STRING, grade.name());
        pdc.set(ItemRegistry.RARITY_KEY, PersistentDataType.STRING, grade.getRarity().name());
        stack.setItemMeta(meta);
    }

    public static ItemRarity resolveEffectiveRarity(@Nullable DCEItem master, @Nullable ItemStack stack) {
        Grade grade = getGrade(stack);
        if (grade != null) {
            return grade.getRarity();
        }
        return master != null ? master.getRarity() : ItemRarity.COMMON;
    }

    /** Returns raw purity percentage (20..100), or {@code 0} if unstamped. */
    public static int getPurityPercent(@Nullable ItemStack stack) {
        Grade g = getGrade(stack);
        return g != null ? g.getPercent() : 0;
    }

    /** Recycling / extraction multiplier for external recycling plugins ({@code 1.0x .. 10.0x}). */
    public static double getRecyclingMultiplier(@Nullable ItemStack stack) {
        Grade g = getGrade(stack);
        return g != null ? g.getValueMultiplier() : 1.0;
    }
}
