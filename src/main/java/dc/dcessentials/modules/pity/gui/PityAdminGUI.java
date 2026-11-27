package dc.dcessentials.modules.pity.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.hook.ExecutableItemsHook;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.pity.PityCategory;
import dc.dcessentials.modules.pity.PityManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * In-Game Pity Core Admin Editor (`/dce pityeditor`) with live threshold, Energy, Soft-Pity,
 * cursor-drop reward binding saved cleanly to pity_tables.yml, and zero cursor reset on adjustments.
 */
public class PityAdminGUI implements DceGui, Listener {

    private static final int[] INTERIOR_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25
    };
    private static final Map<UUID, ChatPrompt> CHAT_PROMPTS = new ConcurrentHashMap<>();

    private record ChatPrompt(Consumer<String> callback, Runnable cancelCallback) {}

    private final Player viewer;
    private PityCategory selectedCategory;
    private final Inventory inventory;
    private final Map<Integer, PityCategory> slotToCategory = new HashMap<>();

    public PityAdminGUI() {
        this.viewer = null;
        this.selectedCategory = null;
        this.inventory = null;
    }

    public PityAdminGUI(Player viewer, PityCategory selectedCategory) {
        this.viewer = viewer;
        this.selectedCategory = selectedCategory;
        String title = ColorUtil.colorize("&#38BDF8&lPity Admin &8| &#F8FAFCConfig Editor");
        this.inventory = Bukkit.createInventory(this, 54, title);
        render();
    }

    public static void open(Player admin) {
        new PityAdminGUI(admin, null).open();
    }

    private void render() {
        slotToCategory.clear();

        ItemStack darkGlass = createPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack trimGlass = createPane(Material.LIGHT_BLUE_STAINED_GLASS_PANE);
        for (int i = 0; i < inventory.getSize(); i++) {
            int row = i / 9;
            inventory.setItem(i, (row == 0 || row == 5) ? trimGlass : darkGlass);
        }

        PityManager mgr = DCCosmetics.getInstance().getPityManager();
        if (selectedCategory == null) {
            inventory.setItem(4, createSimpleItem(Material.ANVIL,
                    "&#38BDF8&lPity Tables Admin Editor",
                    List.of(" ", "&7┃ Select any Pity category to tune thresholds & drops.")));
            int i = 0;
            for (PityCategory cat : mgr.getCategories().values()) {
                if (i >= INTERIOR_SLOTS.length) break;
                int slot = INTERIOR_SLOTS[i++];
                slotToCategory.put(slot, cat);
                inventory.setItem(slot, createSimpleItem(cat.getIcon(),
                        cat.getHexColor() + "&l" + cat.getName(),
                        List.of(
                                " ",
                                "&7┃ Category ID: &f" + cat.getId(),
                                "&f┃ &7Threshold N: &#FBBF24" + cat.getMaxThreshold(),
                                "&f┃ &7Energy Surge: &#38BDF8+" + cat.getEnergyBonus() + " ↯",
                                "&f┃ &7Reward Type: &f" + cat.getRewardType(),
                                " ",
                                "&#FDE047Click to edit category in-place!"
                        )));
            }
            inventory.setItem(45, HeadUtil.createBackButton("&#FBBF24&l« Back to Pity Core",
                    List.of(" ", "&7┃ Return to player Pity view.")));
            return;
        }

        inventory.setItem(4, createSimpleItem(selectedCategory.getIcon(),
                selectedCategory.getHexColor() + "&l" + selectedCategory.getName(),
                List.of(
                        " ",
                        "&7┃ Category ID: &f" + selectedCategory.getId(),
                        "&f┃ &8All edits auto-save live to pity_tables.yml."
                )));

        inventory.setItem(11, createSimpleItem(Material.NAME_TAG,
                "&#38BDF8&lEdit Drop Label",
                List.of(
                        " ",
                        "&7┃ Current: " + selectedCategory.getDropName(),
                        " ",
                        "&#FDE047Click to rename in chat."
                )));

        inventory.setItem(13, createSimpleItem(selectedCategory.getIcon(),
                "&#A855F7&lCursor-Drop Reward Binding",
                List.of(
                        " ",
                        "&7┃ Type: &#38BDF8" + selectedCategory.getRewardType(),
                        "&f┃ &7Reward ID: &f" + (selectedCategory.getRewardId().isEmpty() ? "(Command)" : selectedCategory.getRewardId() + " x" + selectedCategory.getRewardAmount()),
                        " ",
                        "&#34D399Click WITH any item on cursor to bind!"
                )));

        inventory.setItem(20, createSimpleItem(Material.CLOCK,
                "&#FBBF24&lPity Goal N: &f" + selectedCategory.getMaxThreshold(),
                List.of(
                        " ",
                        "&7┃ Left-Click: &c-10 &8| &7Shift-Left: &c-50",
                        "&f┃ &7Right-Click: &a+10 &8| &7Shift-Right: &a+50"
                )));

        inventory.setItem(22, createSimpleItem(Material.AMETHYST_SHARD,
                "&#38BDF8&lKeystone Energy Bonus: &f+" + selectedCategory.getEnergyBonus() + " ↯",
                List.of(
                        " ",
                        "&7┃ Left-Click: &c-5 &8| &7Shift-Left: &c-15",
                        "&f┃ &7Right-Click: &a+5 &8| &7Shift-Right: &a+15"
                )));

        inventory.setItem(24, createSimpleItem(selectedCategory.isSoftPityEnabled() ? Material.REDSTONE_TORCH : Material.LEVER,
                "&#34D399&lSoft-Pity Surge: " + FontImageUtil.tag(selectedCategory.isSoftPityEnabled() ? "state_active" : "state_locked"),
                List.of(
                        " ",
                        "&7┃ Boosts 1/(N-k) speed exponentially above 60%.",
                        " ",
                        "&#FDE047Click to toggle in-place!"
                )));

        inventory.setItem(29, createSimpleItem(Material.COMMAND_BLOCK,
                "&#F59E0B&lFallback Command",
                List.of(
                        " ",
                        "&7┃ Command: &f" + (selectedCategory.getCommand().isEmpty() ? "(none)" : selectedCategory.getCommand()),
                        " ",
                        "&#FDE047Click to edit in chat."
                )));

        boolean hasCustomHead = selectedCategory.getHeadTexture() != null && !selectedCategory.getHeadTexture().isBlank();
        String previewHeadTex = hasCustomHead
                ? selectedCategory.getHeadTexture()
                : GuiHeadCatalog.defaultCategoryHead(selectedCategory.getId());
        inventory.setItem(31, GemShopGuiFrame.createHead(previewHeadTex,
                "&#C084FC&lSet Custom Head (Base64)",
                List.of(
                        " ",
                        "&7┃ Current: " + (hasCustomHead ? "&#34D399Custom YAML Base64" : "&8Catalog Default"),
                        "&f┃ &7Supports any &ftextures.minecraft.net &7Base64 string.",
                        " ",
                        "&#FDE047Click to paste Base64 in chat (or 'clear' to reset)."
                ), hasCustomHead));

        inventory.setItem(45, HeadUtil.createBackButton("&#FBBF24&l« Back to Pity Categories",
                List.of(" ", "&7┃ Save & return in-place.")));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof PityAdminGUI gui)) return;
        if (!(event.getWhoClicked() instanceof Player clicker)) return;

        int rawSlot = event.getRawSlot();
        int topSize = event.getView().getTopInventory().getSize();
        if (rawSlot < 0 || rawSlot >= topSize) return;
        event.setCancelled(true);

        PityManager mgr = DCCosmetics.getInstance().getPityManager();
        if (rawSlot == 45) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            if (gui.selectedCategory != null) {
                mgr.saveToYaml();
                gui.selectedCategory = null;
                gui.render();
                clicker.updateInventory();
            } else {
                GemShopGuiFrame.goBack(clicker);
            }
            return;
        }

        if (gui.selectedCategory == null) {
            PityCategory cat = gui.slotToCategory.get(rawSlot);
            if (cat != null) {
                clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                gui.selectedCategory = cat;
                gui.render();
                clicker.updateInventory();
            }
            return;
        }

        PityCategory cat = gui.selectedCategory;
        ClickType click = event.getClick();
        switch (rawSlot) {
            case 11 -> promptChat(clicker, "Enter Drop Label (hex &#RRGGBB supported):", input -> {
                cat.setDropName(input.trim());
                mgr.saveToYaml();
                new PityAdminGUI(clicker, cat).open();
            }, () -> new PityAdminGUI(clicker, cat).open());
            case 13 -> {
                ItemStack cursor = clicker.getItemOnCursor();
                if (cursor != null && !cursor.getType().isAir()) {
                    bindReward(clicker, cat, cursor);
                    mgr.saveToYaml();
                    clicker.playSound(clicker.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.3f);
                    gui.render();
                    clicker.updateInventory();
                }
            }
            case 20 -> {
                int step = click.isShiftClick() ? 50 : 10;
                cat.setMaxThreshold(click.isRightClick() ? cat.getMaxThreshold() + step : Math.max(5, cat.getMaxThreshold() - step));
                mgr.saveToYaml();
                gui.render();
                clicker.updateInventory();
            }
            case 22 -> {
                int step = click.isShiftClick() ? 15 : 5;
                cat.setEnergyBonus(click.isRightClick() ? cat.getEnergyBonus() + step : Math.max(0, cat.getEnergyBonus() - step));
                mgr.saveToYaml();
                gui.render();
                clicker.updateInventory();
            }
            case 24 -> {
                cat.setSoftPityEnabled(!cat.isSoftPityEnabled());
                mgr.saveToYaml();
                clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
                gui.render();
                clicker.updateInventory();
            }
            case 29 -> promptChat(clicker, "Enter Console Command (use %player%):", input -> {
                cat.setCommand(input.trim());
                mgr.saveToYaml();
                new PityAdminGUI(clicker, cat).open();
            }, () -> new PityAdminGUI(clicker, cat).open());
            case 31 -> promptChat(clicker, "Paste Base64 head texture (or type 'clear' to reset to default):", input -> {
                String clean = input.trim();
                if (clean.startsWith("basehead-")) clean = clean.substring(9);
                else if (clean.startsWith("head;")) clean = clean.substring(5);
                if ("clear".equalsIgnoreCase(clean)) {
                    cat.setHeadTexture(GuiHeadCatalog.defaultCategoryHead(cat.getId()));
                    mgr.saveToYaml();
                    DCMessage.sendGeneral(clicker, "Reset category head texture to synchronized catalog default.");
                } else if (isValidHeadBase64(clean)) {
                    cat.setHeadTexture(clean);
                    mgr.saveToYaml();
                    DCMessage.sendGeneral(clicker, "Updated custom head texture for &#FFFFFF" + cat.getId() + "&#0CBF93!");
                } else {
                    DCMessage.sendError(clicker, "Invalid Base64 texture! Paste a valid minecraft-heads.com Base64 value.");
                }
                new PityAdminGUI(clicker, cat).open();
            }, () -> new PityAdminGUI(clicker, cat).open());
            default -> {}
        }
    }

    private void bindReward(Player admin, PityCategory cat, ItemStack cursor) {
        cat.setRewardAmount(Math.max(1, cursor.getAmount()));
        if (cursor.hasItemMeta() && cursor.getItemMeta().hasDisplayName()) {
            cat.setDropName(cursor.getItemMeta().getDisplayName());
        }
        var itemMod = DCCosmetics.getInstance().getItemModule();
        if (itemMod != null && itemMod.getItemRegistry() != null && itemMod.getItemRegistry().isDCEItem(cursor)) {
            cat.setRewardType("DCE_ITEM");
            cat.setRewardId(itemMod.getItemRegistry().getItemId(cursor));
            DCMessage.sendGeneral(admin, "Bound Pity reward to Custom Item &#FFFFFF" + cat.getRewardId() + "&#0CBF93.");
            return;
        }
        if (itemMod != null && itemMod.getScrollRegistry() != null && itemMod.getScrollRegistry().isScrollItem(cursor)) {
            cat.setRewardType("SCROLL");
            cat.setRewardId(itemMod.getScrollRegistry().getScrollId(cursor));
            DCMessage.sendGeneral(admin, "Bound Pity reward to Scroll &#FFFFFF" + cat.getRewardId() + "&#0CBF93.");
            return;
        }
        String eiId = ExecutableItemsHook.getExecutableItemId(cursor);
        if (eiId != null && !eiId.isBlank()) {
            cat.setRewardType("EXECUTABLE_ITEM");
            cat.setRewardId(eiId);
            DCMessage.sendGeneral(admin, "Bound Pity reward to Voucher/Item &#FFFFFF" + eiId + "&#0CBF93.");
            return;
        }
        cat.setRewardType("COMMAND");
        cat.setRewardId("");
        cat.setCommand("give %player% " + cursor.getType().name().toLowerCase(Locale.ROOT) + " " + cursor.getAmount());
    }

    private static void promptChat(Player player, String prompt, Consumer<String> onInput, Runnable onCancel) {
        player.closeInventory();
        DCMessage.sendHelp(player, prompt + " &8(Type 'cancel' to abort)");
        CHAT_PROMPTS.put(player.getUniqueId(), new ChatPrompt(onInput, onCancel));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        ChatPrompt prompt = CHAT_PROMPTS.remove(event.getPlayer().getUniqueId());
        if (prompt == null) return;
        event.setCancelled(true);
        String msg = ChatColor.stripColor(event.getMessage());
        Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
            if ("cancel".equalsIgnoreCase(msg.trim())) {
                if (prompt.cancelCallback() != null) prompt.cancelCallback().run();
            } else {
                prompt.callback().accept(event.getMessage());
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        CHAT_PROMPTS.remove(event.getPlayer().getUniqueId());
    }

    public void open() {
        if (viewer != null && inventory != null) {
            viewer.openInventory(inventory);
        }
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private static boolean isValidHeadBase64(String b64) {
        if (b64 == null || b64.length() < 40) return false;
        try {
            byte[] decoded = java.util.Base64.getDecoder().decode(b64);
            String json = new String(decoded, java.nio.charset.StandardCharsets.UTF_8);
            return json.contains("textures.minecraft.net/texture/");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static ItemStack createPane(Material mat) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            meta.setHideTooltip(true);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static ItemStack createSimpleItem(Material mat, String displayName, List<String> lore) {
        ItemStack item = new ItemStack(mat != null ? mat : Material.STONE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(displayName));
            if (lore != null && !lore.isEmpty()) {
                meta.lore(ColorUtil.toItemLore(lore));
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            item.setItemMeta(meta);
        }
        return item;
    }
}
