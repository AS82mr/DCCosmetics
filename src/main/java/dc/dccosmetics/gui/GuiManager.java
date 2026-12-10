package dc.dccosmetics.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.model.CosmeticTemplate;
import org.bukkit.inventory.ItemStack;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class GuiManager implements Listener {
    private final Map<UUID, GuiState> playerStates = new HashMap<>();

    public GuiManager() {
        DCCosmetics.getInstance().getServer().getPluginManager().registerEvents(this, DCCosmetics.getInstance());
    }

    public GuiState getState(Player player) {
        GuiState state = playerStates.get(player.getUniqueId());
        if (state == null || state.isExpired()) {
            state = new GuiState();
            playerStates.put(player.getUniqueId(), state);
        }
        state.touch();
        return state;
    }

    public void openCosmeticsMenu(Player player) {
        CosmeticsGUI gui = new CosmeticsGUI(player, getState(player));
        gui.open();
    }

    public void openProfileMenu(Player viewer, OfflinePlayer target) {
        ProfileGUI gui = new ProfileGUI(viewer, target);
        gui.open();
    }

    public void openCustomiseMenu(Player player, CosmeticTemplate template, ItemStack item) {
        CustomiseGUI gui = new CustomiseGUI(player, template, item);
        gui.open();
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        var top = event.getView().getTopInventory();
        var holder = top.getHolder();
        if (!(holder instanceof CosmeticsGUI) && !(holder instanceof ProfileGUI) && !(holder instanceof CustomiseGUI)) {
            return;
        }
        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        var holder = event.getInventory().getHolder();
        ClickType click = event.getClick();
        InventoryAction act = event.getAction();
        boolean blockedKey = act == InventoryAction.MOVE_TO_OTHER_INVENTORY
                || act == InventoryAction.COLLECT_TO_CURSOR
                || click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT
                || click == ClickType.DOUBLE_CLICK || click == ClickType.NUMBER_KEY
                || click == ClickType.SWAP_OFFHAND || click == ClickType.DROP || click == ClickType.CONTROL_DROP;

        if (holder instanceof CosmeticsGUI gui) {
            event.setCancelled(true);
            if (blockedKey) return;
            int rawSlot = event.getRawSlot();
            int topSize = event.getView().getTopInventory().getSize();
            if (rawSlot < 0 || rawSlot >= topSize || event.getCurrentItem() == null) return;
            gui.handleClick((Player) event.getWhoClicked(), rawSlot, click);
        } else if (holder instanceof ProfileGUI gui) {
            int rawSlot = event.getRawSlot();
            int topSize = event.getView().getTopInventory().getSize();
            if (rawSlot >= topSize || rawSlot < 0) {
                if (blockedKey) event.setCancelled(true);
                return;
            }
            event.setCancelled(true);
            if (click == ClickType.NUMBER_KEY || click == ClickType.SWAP_OFFHAND
                    || click == ClickType.DOUBLE_CLICK || click == ClickType.DROP || click == ClickType.CONTROL_DROP) {
                return;
            }
            gui.handleClick((Player) event.getWhoClicked(), rawSlot, click);
        } else if (holder instanceof CustomiseGUI gui) {
            event.setCancelled(true);
            if (blockedKey) return;
            int rawSlot = event.getRawSlot();
            int topSize = event.getView().getTopInventory().getSize();
            if (rawSlot < 0 || rawSlot >= topSize || event.getCurrentItem() == null) return;
            gui.handleClick(rawSlot);
        }
    }
}