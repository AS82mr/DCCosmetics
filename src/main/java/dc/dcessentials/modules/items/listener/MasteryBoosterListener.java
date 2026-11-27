package dc.dcessentials.modules.items.listener;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.AdaptHook;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.items.scroll.ScrollModel;
import dc.dcessentials.modules.items.scroll.ScrollRegistry;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

public class MasteryBoosterListener implements Listener {

    private final ScrollRegistry scrollRegistry;

    public MasteryBoosterListener(ScrollRegistry scrollRegistry) {
        this.scrollRegistry = scrollRegistry;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;

        ItemStack weapon = killer.getInventory().getItemInMainHand();
        if (weapon.getType().isAir() || !weapon.hasItemMeta()) return;

        java.util.List<String> installed = dc.dcessentials.modules.items.util.SocketCapacityHelper.getInstalledScrollIds(
                weapon, dc.dcessentials.modules.items.scroll.ScrollType.MASTERY);
        if (installed.isEmpty()) return;

        double bonusBase = event.getEntity() instanceof Monster ? 15.0 : 5.0;
        for (String scrollId : installed) {
            ScrollModel scroll = scrollRegistry.getScroll(scrollId);
            if (scroll == null) continue;
            String skillId = scroll.getMechanic("skill_id", "swords");
            double multiplier = scroll.getMechanic("xp_multiplier", 1.20);
            double bonusXp = bonusBase * (multiplier - 1.0);
            if (bonusXp > 0) {
                AdaptHook.giveXp(killer, skillId, bonusXp);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        if (tool.getType().isAir() || !tool.hasItemMeta()) return;

        String matName = event.getBlock().getType().name();
        if (!matName.contains("ORE") && !matName.contains("DEBRIS") && !matName.contains("AMETHYST")) return;

        java.util.List<String> installed = dc.dcessentials.modules.items.util.SocketCapacityHelper.getInstalledScrollIds(
                tool, dc.dcessentials.modules.items.scroll.ScrollType.MASTERY);
        if (installed.isEmpty()) return;

        for (String scrollId : installed) {
            ScrollModel scroll = scrollRegistry.getScroll(scrollId);
            if (scroll == null) continue;
            String skillId = scroll.getMechanic("skill_id", "pickaxe");
            double multiplier = scroll.getMechanic("xp_multiplier", 1.20);
            double bonusXp = 10.0 * (multiplier - 1.0);
            if (bonusXp > 0) {
                AdaptHook.giveXp(player, skillId, bonusXp);
            }
        }
    }
}
