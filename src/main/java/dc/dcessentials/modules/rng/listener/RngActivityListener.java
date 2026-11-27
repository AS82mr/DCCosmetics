package dc.dcessentials.modules.rng.listener;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.items.gather.PlacedBlockTracker;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Unified Gathering Backbone feeding RNG Convergence 2.0, Pity Core 2.0, and Clearance Feats.
 * Respects PlacedBlockTracker and Silk Touch to eliminate place-and-break exploits.
 */
public class RngActivityListener implements Listener {

    private static final int[] GATHER_MILESTONES = {25, 100, 250, 500, 1000, 2500, 5000, 10000};

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player == null || player.getGameMode() == org.bukkit.GameMode.CREATIVE) return;

        Block block = event.getBlock();
        Material mat = block.getType();
        var itemMod = DCCosmetics.getInstance().getItemModule();
        PlacedBlockTracker tracker = itemMod != null ? itemMod.getPlacedBlockTracker() : null;
        if (tracker != null && tracker.isPlayerPlaced(block)) {
            return;
        }

        ItemStack tool = player.getInventory().getItemInMainHand();
        boolean hasSilk = tool != null && tool.hasItemMeta() && tool.getItemMeta().hasEnchant(Enchantment.SILK_TOUCH);

        String matName = mat.name();
        if (!hasSilk && (matName.endsWith("_ORE")
                || mat == Material.ANCIENT_DEBRIS
                || mat == Material.AMETHYST_CLUSTER
                || mat == Material.GILDED_BLACKSTONE)) {
            int xp = mat == Material.ANCIENT_DEBRIS ? 25
                    : (matName.contains("DIAMOND") || matName.contains("EMERALD") ? 12 : 4);
            double boost = mat == Material.ANCIENT_DEBRIS ? 40.0 : 10.0;

            DCCosmetics.getInstance().getRngManager().processAction(player, "mining", boost, xp, "mining", null);
            DCCosmetics.getInstance().getPityManager().processAction(player, "mining");

            var dcXp = DCCosmetics.getInstance().getDcXpService();
            if (dcXp != null) {
                dcXp.incrementFeatCounter(player, "rng_natural_ores_mined", 1, GATHER_MILESTONES, 30, "Natural Ore Extraction");
            }
            return;
        }

        if (block.getBlockData() instanceof Ageable ageable && ageable.getAge() >= ageable.getMaximumAge()) {
            DCCosmetics.getInstance().getRngManager().processAction(player, "farming", 0.0, 3, "farming", null);
            DCCosmetics.getInstance().getPityManager().processAction(player, "farming");

            var dcXp = DCCosmetics.getInstance().getDcXpService();
            if (dcXp != null) {
                dcXp.incrementFeatCounter(player, "rng_crops_harvested", 1, GATHER_MILESTONES, 25, "Botanical Harvest");
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        Player player = event.getPlayer();
        if (player == null || !player.isOnline()) return;

        DCCosmetics.getInstance().getRngManager().processAction(player, "fishing", 15.0, 12, "fishing", null);
        DCCosmetics.getInstance().getPityManager().processAction(player, "fishing");

        var dcXp = DCCosmetics.getInstance().getDcXpService();
        if (dcXp != null) {
            dcXp.incrementFeatCounter(player, "rng_fish_caught", 1, GATHER_MILESTONES, 30, "Aquatic Salvage");
        }
    }
}
