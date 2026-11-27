package dc.dcessentials.modules.forge.model;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.scroll.ScrollType;
import dc.dcessentials.modules.items.util.SocketCapacityHelper;
import dc.dcessentials.modules.teleportation.KeystoneDetector;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.Collections;
import java.util.List;

/**
 * Deterministic timed Forge recipe definition (Phase 4).
 * Zero RNG loss or gamble — every recipe guarantees a clear outcome after the Forge timer completes.
 */
public class ForgeRecipe {

    public enum ResultType {
        DCE_ITEM,
        UPGRADE_KEYSTONE,
        UNLOCK_SOCKET
    }

    public enum InputFilter {
        NONE,
        KEYSTONE_RARE,
        KEYSTONE_EPIC,
        SOCKETABLE_COMBAT,
        SOCKETABLE_MASTERY,
        SOCKETABLE_KEYSTONE,
        SOCKETABLE_COSMETIC
    }

    private final String id;
    private final String name;
    private final ForgeCategory category;
    private final String rarityTag;
    private final Material iconMaterial;
    private final String iconHeadTexture;
    private final long durationSeconds;
    private final ResultType resultType;
    private final String resultId;
    private final int resultAmount;
    private final ScrollType unlockSocketType;
    private final InputFilter inputFilter;
    private final List<ForgeIngredient> ingredients;
    private final double coinCost;
    private final int clearanceXp;
    private final int fuelBoostCapPct;
    private final List<String> description;

    public ForgeRecipe(
            String id,
            String name,
            ForgeCategory category,
            String rarityTag,
            Material iconMaterial,
            String iconHeadTexture,
            long durationSeconds,
            ResultType resultType,
            String resultId,
            int resultAmount,
            ScrollType unlockSocketType,
            InputFilter inputFilter,
            List<ForgeIngredient> ingredients,
            double coinCost,
            int clearanceXp,
            int fuelBoostCapPct,
            List<String> description
    ) {
        this.id = id;
        this.name = name;
        this.category = category != null ? category : ForgeCategory.GEAR;
        this.rarityTag = rarityTag != null ? rarityTag : "RARE";
        this.iconMaterial = iconMaterial != null ? iconMaterial : Material.ANVIL;
        this.iconHeadTexture = iconHeadTexture;
        this.durationSeconds = Math.max(5L, durationSeconds);
        this.resultType = resultType != null ? resultType : ResultType.DCE_ITEM;
        this.resultId = resultId;
        this.resultAmount = Math.max(1, resultAmount);
        this.unlockSocketType = unlockSocketType;
        this.inputFilter = inputFilter != null ? inputFilter : InputFilter.NONE;
        this.ingredients = ingredients != null ? List.copyOf(ingredients) : Collections.emptyList();
        this.coinCost = Math.max(0.0, coinCost);
        this.clearanceXp = Math.max(0, clearanceXp);
        this.fuelBoostCapPct = Math.max(0, Math.min(80, fuelBoostCapPct));
        this.description = description != null ? List.copyOf(description) : Collections.emptyList();
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public ForgeCategory getCategory() { return category; }
    public String getRarityTag() { return rarityTag; }
    public Material getIconMaterial() { return iconMaterial; }
    public String getIconHeadTexture() { return iconHeadTexture; }
    public long getDurationSeconds() { return durationSeconds; }
    public long getDurationMillis() { return durationSeconds * 1000L; }
    public ResultType getResultType() { return resultType; }
    public String getResultId() { return resultId; }
    public int getResultAmount() { return resultAmount; }
    public ScrollType getUnlockSocketType() { return unlockSocketType; }
    public InputFilter getInputFilter() { return inputFilter; }
    public boolean requiresTargetItem() { return inputFilter != InputFilter.NONE; }
    public List<ForgeIngredient> getIngredients() { return ingredients; }
    public double getCoinCost() { return coinCost; }
    public int getClearanceXp() { return clearanceXp; }
    public int getFuelBoostCapPct() { return fuelBoostCapPct; }
    public List<String> getDescription() { return description; }

    public String validateTargetItem(ItemStack candidate) {
        if (!requiresTargetItem()) return null;
        if (candidate == null || candidate.getType().isAir()) {
            return switch (inputFilter) {
                case KEYSTONE_RARE -> "Place a Rare Tesseract Keystone into Slot 0 (or hold it) to upgrade!";
                case KEYSTONE_EPIC -> "Place an Epic Chronolith Keystone into Slot 0 (or hold it) to upgrade!";
                case SOCKETABLE_KEYSTONE -> "Select any Tesseract, Chronolith, or Singularity Keystone in Slot 0!";
                case SOCKETABLE_COMBAT -> "Select an eligible Weapon or Accessory in Slot 0!";
                case SOCKETABLE_COSMETIC -> "Select an eligible Armor, Weapon, or Tool in Slot 0!";
                default -> "Place an eligible piece of Armor, Weapon, Tool, or Accessory into Slot 0!";
            };
        }

        var mod = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getItemModule() : null;
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        DCEItem dce = (reg != null && reg.isDCEItem(candidate)) ? reg.getItem(reg.getItemId(candidate)) : null;

        return switch (inputFilter) {
            case NONE -> null;
            case KEYSTONE_RARE -> KeystoneDetector.tierOf(candidate) == KeystoneTier.RARE
                    ? null : "Target must be a Rare Tesseract Keystone.";
            case KEYSTONE_EPIC -> KeystoneDetector.tierOf(candidate) == KeystoneTier.EPIC
                    ? null : "Target must be an Epic Chronolith Keystone.";
            case SOCKETABLE_COMBAT -> SocketCapacityHelper.isEligibleForSocketUnlock(dce, candidate, ScrollType.COMBAT)
                    ? null : "Item cannot unlock additional Combat sockets (only Weapons/Accessories, max 2).";
            case SOCKETABLE_MASTERY -> SocketCapacityHelper.isEligibleForSocketUnlock(dce, candidate, ScrollType.MASTERY)
                    ? null : "Item is already at max Skill/Mastery socket capacity (max 2) or incompatible.";
            case SOCKETABLE_KEYSTONE -> SocketCapacityHelper.isEligibleForSocketUnlock(dce, candidate, ScrollType.KEYSTONE)
                    ? null : "Keystone already has its extra Forged socket unlocked (max +1).";
            case SOCKETABLE_COSMETIC -> SocketCapacityHelper.isEligibleForSocketUnlock(dce, candidate, ScrollType.COSMETIC)
                    ? null : "Item already possesses a Cosmetic socket or cannot hold skins.";
        };
    }
}
