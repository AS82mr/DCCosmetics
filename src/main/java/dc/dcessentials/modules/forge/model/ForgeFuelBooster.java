package dc.dcessentials.modules.forge.model;

import dc.dcessentials.core.gui.GuiHeadCatalog;
import org.bukkit.Material;

/**
 * Deterministic fuels & Tesseract boosters used to accelerate active Forge timers.
 */
public enum ForgeFuelBooster {
    COAL_BLOCK("Coal Fuel", Material.COAL_BLOCK, GuiHeadCatalog.DROP_SHADOW_ORB, 600L, "&#94A3B8-10m", ForgeIngredient.vanilla(Material.COAL_BLOCK, 1)),
    BLAZE_ROD("Blaze Fuel", Material.BLAZE_ROD, GuiHeadCatalog.STAT_THERMAL, 1200L, "&#F59E0B-20m", ForgeIngredient.vanilla(Material.BLAZE_ROD, 1)),
    TESSERACT_CUBE("Energy Cube", Material.AMETHYST_BLOCK, GuiHeadCatalog.KEYSTONE_ENERGY_CUBE, 7200L, "&#38BDF8-2h", ForgeIngredient.dceItem("tesseract_cube", 1, "Energy Cube", Material.PLAYER_HEAD)),
    KEYSTONE_PULSE("Core Pulse", Material.NETHER_STAR, GuiHeadCatalog.STAT_CONDUIT, 3600L, "&#22D3EE-1h", null);

    private final String displayName;
    private final Material icon;
    private final String headTexture;
    private final long reductionSeconds;
    private final String badgeText;
    private final ForgeIngredient itemCost;

    ForgeFuelBooster(String displayName, Material icon, String headTexture, long reductionSeconds, String badgeText, ForgeIngredient itemCost) {
        this.displayName = displayName;
        this.icon = icon;
        this.headTexture = headTexture;
        this.reductionSeconds = reductionSeconds;
        this.badgeText = badgeText;
        this.itemCost = itemCost;
    }

    public String getDisplayName() { return displayName; }
    public Material getIcon() { return icon; }
    public String getHeadTexture() { return headTexture; }
    public long getReductionSeconds() { return reductionSeconds; }
    public long getReductionMillis() { return reductionSeconds * 1000L; }
    public String getBadgeText() { return badgeText; }
    public ForgeIngredient getItemCost() { return itemCost; }

    public int getKeystoneChargeCost() {
        return this == KEYSTONE_PULSE ? 10 : 0;
    }
}
