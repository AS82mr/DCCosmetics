package dc.dcessentials.modules.items.listener;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.randomscripts.CasinoDanceFloorService;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemCategory;
import dc.dcessentials.modules.items.model.ItemRegistry;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Autonomous Placeable Nightclub Stage Equipment ({@code items/casino/}).
 * Handles placing the 5 self-running 3D fixtures, owner/staff Left-Click removal,
 * non-interactable protection on Right-Click, and zero-damage stage pyrotechnics.
 */
public class CasinoDiscoItemListener implements Listener {

    private final ItemRegistry itemRegistry;

    public CasinoDiscoItemListener(ItemRegistry itemRegistry) {
        this.itemRegistry = itemRegistry;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlaceBlockCancel(BlockPlaceEvent event) {
        ItemStack stack = event.getItemInHand();
        if (stack.getType().isAir() || !itemRegistry.isDCEItem(stack)) return;
        DCEItem dce = itemRegistry.getItem(itemRegistry.getItemId(stack));
        if (dce != null && dce.getCategory() == ItemCategory.CASINO) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack stack = player.getInventory().getItemInMainHand();
        if (stack.getType().isAir() || !itemRegistry.isDCEItem(stack)) return;

        DCEItem dce = itemRegistry.getItem(itemRegistry.getItemId(stack));
        if (dce == null || dce.getCategory() != ItemCategory.CASINO) return;

        event.setCancelled(true);

        if (action == Action.RIGHT_CLICK_AIR || event.getClickedBlock() == null) {
            player.sendActionBar(ColorUtil.toComponent("&#EC4899✦ Right-Click a block to place "
                    + ColorUtil.stripPlain(dce.getDisplayName()) + "! ✦"));
            return;
        }

        CasinoDanceFloorService floor = getDanceFloor();
        if (floor == null) return;

        Block clicked = event.getClickedBlock();
        Block target = clicked.isPassable() ? clicked : clicked.getRelative(event.getBlockFace());
        Location placeLoc = target.getLocation().add(0.5, 0.0, 0.5);
        float yaw = Math.round((player.getLocation().getYaw() + 180.0f) / 45.0f) * 45.0f;

        if (!floor.placeStageProp(player, dce, placeLoc, yaw)) {
            return;
        }

        if (player.getGameMode() != GameMode.CREATIVE) {
            if (stack.getAmount() > 1) {
                stack.setAmount(stack.getAmount() - 1);
            } else {
                player.getInventory().setItemInMainHand(null);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractPropEntity(PlayerInteractEntityEvent event) {
        CasinoDanceFloorService floor = getDanceFloor();
        if (floor == null) return;
        Entity target = event.getRightClicked();
        if (floor.isClubPropEntity(target)) {
            // Non-interactable placed hardware: absorb cleanly without manual triggers
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        // Guarantee stage pyrotechnics never deal health or armor damage
        if (event.getDamager() instanceof Firework fw
                && fw.getScoreboardTags().contains(CasinoDanceFloorService.TAG_SAFE_FIREWORK)) {
            event.setCancelled(true);
            return;
        }

        CasinoDanceFloorService floor = getDanceFloor();
        if (floor == null || !floor.isClubPropEntity(event.getEntity())) return;

        event.setCancelled(true);
        if (event.getDamager() instanceof Player player) {
            floor.handlePropLeftClick(player, event.getEntity());
        }
    }

    private static CasinoDanceFloorService getDanceFloor() {
        var rsm = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getRandomScriptsManager() : null;
        return rsm != null ? rsm.getCasinoDanceFloorService() : null;
    }
}
