package dc.dcessentials.modules.rng.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.hook.ExecutableItemsHook;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.rng.RngManager;
import dc.dcessentials.modules.rng.RngModel;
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
 * In-Game RNG Admin Editor (`/dce rngeditor`) supporting live cursor-drop reward binding
 * (DCEItems, Scrolls, ExecutableItems, Permissions), Soft-Pity tuning, 1,000-Roll simulation,
 * and in-place mutations so cursor never resets while adjusting weights.
 */
public class RngAdminGUI implements DceGui, Listener {

    private static final int[] INTERIOR_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final Map<UUID, ChatPrompt> CHAT_PROMPTS = new ConcurrentHashMap<>();

    private record ChatPrompt(Consumer<String> callback, Runnable cancelCallback) {}

    private final Player viewer;
    private String selectedCat;
    private RngModel.Drop selectedDrop;
    private final Inventory inventory;
    private final Map<Integer, String> catSlots = new HashMap<>();
    private final Map<Integer, RngModel.Drop> dropSlots = new HashMap<>();

    public RngAdminGUI() {
        this.viewer = null;
        this.selectedCat = null;
        this.selectedDrop = null;
        this.inventory = null;
    }

    public RngAdminGUI(Player viewer, String selectedCat, RngModel.Drop selectedDrop) {
        this.viewer = viewer;
        this.selectedCat = selectedCat;
        this.selectedDrop = selectedDrop;

        String title = ColorUtil.colorize("&#D946EF&lRNG Admin &8| &#F8FAFCConfig Editor");
        this.inventory = Bukkit.createInventory(this, 54, title);
        render();
    }

    public static void open(Player admin, String categoryId) {
        new RngAdminGUI(admin, categoryId, null).open();
    }

    private void render() {
        catSlots.clear();
        dropSlots.clear();

        ItemStack darkGlass = createPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack trimGlass = createPane(Material.PURPLE_STAINED_GLASS_PANE);
        for (int i = 0; i < inventory.getSize(); i++) {
            int row = i / 9;
            inventory.setItem(i, (row == 0 || row == 5) ? trimGlass : darkGlass);
        }

        RngManager mgr = DCCosmetics.getInstance().getRngManager();

        if (selectedCat == null) {
            inventory.setItem(4, createSimpleItem(Material.ANVIL,
                    "&#D946EF&lRNG Drop Table Admin",
                    List.of(" ", "&7┃ Select any RNG category to inspect or edit drops.")));
            int i = 0;
            for (RngModel.Category c : mgr.getCategories().values()) {
                if (i >= INTERIOR_SLOTS.length) break;
                int slot = INTERIOR_SLOTS[i++];
                catSlots.put(slot, c.getId());
                int count = mgr.getDropTables().getOrDefault(c.getId(), Collections.emptyList()).size();
                inventory.setItem(slot, createSimpleItem(c.getIcon(),
                        c.getHexColor() + "&l" + c.getName(),
                        List.of(
                                " ",
                                "&7┃ Drops Configured: &f" + count,
                                " ",
                                "&#FDE047Click to manage drops in-place!"
                        )));
            }
            inventory.setItem(45, HeadUtil.createBackButton("&#FBBF24&l« Back to RNG Meter",
                    List.of(" ", "&7┃ Return to player RNG Meter view.")));
            return;
        }

        if (selectedDrop == null) {
            inventory.setItem(4, createSimpleItem(Material.CHEST,
                    "&#D946EF&lCategory: &f" + selectedCat,
                    List.of(" ", "&7┃ Click any drop to edit or Slot 49 to create.")));
            List<RngModel.Drop> drops = mgr.getDropTables().getOrDefault(selectedCat.toLowerCase(Locale.ROOT), Collections.emptyList());
            for (int i = 0; i < drops.size() && i < INTERIOR_SLOTS.length; i++) {
                RngModel.Drop d = drops.get(i);
                int slot = INTERIOR_SLOTS[i];
                dropSlots.put(slot, d);
                inventory.setItem(slot, createSimpleItem(d.getIcon(),
                        d.getDisplayName(),
                        List.of(
                                " ",
                                "&7┃ Drop ID: &f" + d.getDropId(),
                                "&f┃ &7Type: &#38BDF8" + d.getRewardType()
                                        + (d.getRewardId().isEmpty() ? "" : " &8(" + d.getRewardId() + " x" + d.getRewardAmount() + "&8)"),
                                "&f┃ &7Base Odds: &#34D399" + String.format(Locale.US, "%.4f%%", d.getBaseChancePct()),
                                "&f┃ &7Goal XP: &#FBBF24" + String.format(Locale.US, "%,d XP", d.getGoalXp()),
                                " ",
                                "&#FDE047Click to edit drop properties in-place!"
                        )));
            }
            inventory.setItem(49, createSimpleItem(Material.NETHER_STAR,
                    "&#34D399&l+ Create New Drop",
                    List.of(" ", "&7┃ Click to enter a new drop ID in chat.")));
            inventory.setItem(45, HeadUtil.createBackButton("&#FBBF24&l« All Categories",
                    List.of(" ", "&7┃ Back to category list in-place.")));
            return;
        }

        // Drop Detail Editor
        inventory.setItem(4, createSimpleItem(selectedDrop.getIcon(),
                selectedDrop.getDisplayName(),
                List.of(
                        " ",
                        "&7┃ Category: &f" + selectedCat + " &8| &7ID: &f" + selectedDrop.getDropId(),
                        "&f┃ &8All changes auto-save live to rng_tables.yml."
                )));

        inventory.setItem(11, createSimpleItem(Material.NAME_TAG,
                "&#38BDF8&lEdit Display Name",
                List.of(
                        " ",
                        "&7┃ Current: " + selectedDrop.getDisplayName(),
                        " ",
                        "&#FDE047Click to edit in chat."
                )));

        inventory.setItem(13, createSimpleItem(selectedDrop.getIcon(),
                "&#A855F7&lCursor-Drop Reward Binding",
                List.of(
                        " ",
                        "&7┃ Current Type: &#38BDF8" + selectedDrop.getRewardType(),
                        "&f┃ &7Reward ID: &f" + (selectedDrop.getRewardId().isEmpty() ? "(Command)" : selectedDrop.getRewardId() + " x" + selectedDrop.getRewardAmount()),
                        " ",
                        "&#34D399Click WITH any item on cursor to bind",
                        "&#34D399custom Item, Scroll, Voucher, or Material!",
                        "&8Empty-hand click cycles reward_type in-place."
                )));

        inventory.setItem(15, createSimpleItem(selectedDrop.isSoftPityEnabled() ? Material.REDSTONE_TORCH : Material.LEVER,
                "&#FBBF24&lSoft-Pity Surge: " + FontImageUtil.tag(selectedDrop.isSoftPityEnabled() ? "state_active" : "state_locked"),
                List.of(
                        " ",
                        "&7┃ Exponential surge engages above 60% Goal XP.",
                        " ",
                        "&#FDE047Click to toggle in-place!"
                )));

        inventory.setItem(20, createSimpleItem(Material.EMERALD,
                "&#34D399&lBase Probability: &f" + String.format(Locale.US, "%.4f%%", selectedDrop.getBaseChancePct()),
                List.of(
                        " ",
                        "&7┃ Left-Click: &c-0.01% &8| &7Shift-Left: &c-0.10%",
                        "&f┃ &7Right-Click: &a+0.01% &8| &7Shift-Right: &a+0.10%",
                        "&f┃ &7Drop Key (Q) / Middle: &bExact chat input"
                )));

        inventory.setItem(22, createSimpleItem(Material.EXPERIENCE_BOTTLE,
                "&#D946EF&lHard-Pity Goal XP: &f" + String.format(Locale.US, "%,d", selectedDrop.getGoalXp()),
                List.of(
                        " ",
                        "&7┃ Left-Click: &c-500 &8| &7Shift-Left: &c-2,500",
                        "&f┃ &7Right-Click: &a+500 &8| &7Shift-Right: &a+2,500",
                        "&f┃ &7Drop Key (Q): &bExact chat input"
                )));

        inventory.setItem(24, createSimpleItem(Material.NETHER_STAR,
                "&#84E2CD&lMin Clearance Level: &fLv." + selectedDrop.getMinClearanceLevel(),
                List.of(
                        " ",
                        "&7┃ Left-Click: &c-5 &8| &7Right-Click: &a+5",
                        "&f┃ &7Shift-Left: &7Reset Lv.1 &8| &7Shift-Right: &a+25"
                )));

        inventory.setItem(29, createSimpleItem(Material.COMMAND_BLOCK,
                "&#F59E0B&lCommand / Permission Node",
                List.of(
                        " ",
                        "&7┃ Command: &f" + (selectedDrop.getCommand().isEmpty() ? "(none)" : selectedDrop.getCommand()),
                        "&f┃ &7Reward ID: &f" + (selectedDrop.getRewardId().isEmpty() ? "(none)" : selectedDrop.getRewardId()),
                        " ",
                        "&#FDE047Left-Click: Edit Command | Right-Click: Edit Reward ID"
                )));

        inventory.setItem(31, createSimpleItem(Material.COMPASS,
                "&#38BDF8&lSimulate 1,000 Rolls",
                List.of(
                        " ",
                        "&7┃ Tests real Drop Odds scaled by your live",
                        "&f┃ &7Convergence Luck & Soft-Pity multiplier."
                )));

        inventory.setItem(33, createSimpleItem(Material.TNT,
                "&#EF4444&lDelete Drop",
                List.of(
                        " ",
                        "&7┃ Shift+Right-Click to delete permanently."
                )));

        boolean hasCustomHead = selectedDrop.getHeadTexture() != null && !selectedDrop.getHeadTexture().isBlank();
        String previewHeadTex = hasCustomHead
                ? selectedDrop.getHeadTexture()
                : GuiHeadCatalog.defaultDropHead(selectedCat, selectedDrop.getDropId());
        inventory.setItem(40, GemShopGuiFrame.createHead(previewHeadTex,
                "&#C084FC&lSet Custom Head (Base64)",
                List.of(
                        " ",
                        "&7┃ Current: " + (hasCustomHead ? "&#34D399Custom YAML Base64" : "&8Catalog Default"),
                        "&f┃ &7Supports any &ftextures.minecraft.net &7Base64 string.",
                        " ",
                        "&#FDE047Click to paste Base64 in chat (or 'clear' to reset)."
                ), hasCustomHead));

        inventory.setItem(45, HeadUtil.createBackButton("&#FBBF24&l« Back to Drops",
                List.of(" ", "&7┃ Save & return to category drops in-place.")));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof RngAdminGUI gui)) return;
        if (!(event.getWhoClicked() instanceof Player clicker)) return;

        int rawSlot = event.getRawSlot();
        int topSize = event.getView().getTopInventory().getSize();
        if (rawSlot < 0 || rawSlot >= topSize) {
            return;
        }
        event.setCancelled(true);

        RngManager mgr = DCCosmetics.getInstance().getRngManager();
        if (rawSlot == 45) {
            clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            if (gui.selectedDrop != null) {
                mgr.saveToYaml();
                gui.selectedDrop = null;
                gui.render();
                clicker.updateInventory();
            } else if (gui.selectedCat != null) {
                gui.selectedCat = null;
                gui.render();
                clicker.updateInventory();
            } else {
                GemShopGuiFrame.goBack(clicker);
            }
            return;
        }

        if (gui.selectedCat == null) {
            String catId = gui.catSlots.get(rawSlot);
            if (catId != null) {
                clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                gui.selectedCat = catId;
                gui.render();
                clicker.updateInventory();
            }
            return;
        }

        if (gui.selectedDrop == null) {
            if (rawSlot == 49) {
                promptChat(clicker, "Enter new Drop ID (lowercase, underscores):", idRaw -> {
                    String id = idRaw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
                    if (id.isEmpty()) {
                        new RngAdminGUI(clicker, gui.selectedCat, null).open();
                        return;
                    }
                    mgr.registerDrop(gui.selectedCat, id, "&#38BDF8&l" + id, Material.NETHER_STAR, 0.05, 10000, "");
                    mgr.saveToYaml();
                    new RngAdminGUI(clicker, gui.selectedCat, mgr.getDrop(gui.selectedCat, id)).open();
                }, () -> new RngAdminGUI(clicker, gui.selectedCat, null).open());
                return;
            }
            RngModel.Drop d = gui.dropSlots.get(rawSlot);
            if (d != null) {
                clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                gui.selectedDrop = d;
                gui.render();
                clicker.updateInventory();
            }
            return;
        }

        RngModel.Drop drop = gui.selectedDrop;
        ClickType click = event.getClick();
        switch (rawSlot) {
            case 11 -> promptChat(clicker, "Enter Display Name (hex &#RRGGBB supported):", input -> {
                drop.setDisplayName(input.trim());
                mgr.saveToYaml();
                new RngAdminGUI(clicker, gui.selectedCat, drop).open();
            }, () -> new RngAdminGUI(clicker, gui.selectedCat, drop).open());
            case 13 -> {
                ItemStack cursor = clicker.getItemOnCursor();
                if (cursor != null && !cursor.getType().isAir()) {
                    bindItemReward(clicker, drop, cursor);
                    mgr.saveToYaml();
                    clicker.playSound(clicker.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.3f);
                } else {
                    String nextType = switch (drop.getRewardType()) {
                        case "COMMAND" -> "PERMISSION";
                        case "PERMISSION" -> "DCE_ITEM";
                        case "DCE_ITEM" -> "SCROLL";
                        case "SCROLL" -> "EXECUTABLE_ITEM";
                        default -> "COMMAND";
                    };
                    drop.setRewardType(nextType);
                    mgr.saveToYaml();
                    clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                }
                gui.render();
                clicker.updateInventory();
            }
            case 15 -> {
                drop.setSoftPityEnabled(!drop.isSoftPityEnabled());
                mgr.saveToYaml();
                clicker.playSound(clicker.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
                gui.render();
                clicker.updateInventory();
            }
            case 20 -> {
                if (click == ClickType.DROP || click == ClickType.MIDDLE) {
                    promptChat(clicker, "Enter exact Base Chance % (e.g. 0.025):", input -> {
                        try {
                            drop.setBaseChancePct(Double.parseDouble(input.trim().replace("%", "")));
                            mgr.saveToYaml();
                        } catch (NumberFormatException ignored) {}
                        new RngAdminGUI(clicker, gui.selectedCat, drop).open();
                    }, () -> new RngAdminGUI(clicker, gui.selectedCat, drop).open());
                } else {
                    double step = click.isShiftClick() ? 0.10 : 0.01;
                    double next = click.isRightClick() ? drop.getBaseChancePct() + step : Math.max(0.001, drop.getBaseChancePct() - step);
                    drop.setBaseChancePct(Math.round(next * 10000.0) / 10000.0);
                    mgr.saveToYaml();
                    gui.render();
                    clicker.updateInventory();
                }
            }
            case 22 -> {
                if (click == ClickType.DROP) {
                    promptChat(clicker, "Enter exact Hard-Pity Goal XP (e.g. 15000):", input -> {
                        try {
                            drop.setGoalXp(Integer.parseInt(input.trim()));
                            mgr.saveToYaml();
                        } catch (NumberFormatException ignored) {}
                        new RngAdminGUI(clicker, gui.selectedCat, drop).open();
                    }, () -> new RngAdminGUI(clicker, gui.selectedCat, drop).open());
                } else {
                    int step = click.isShiftClick() ? 2500 : 500;
                    drop.setGoalXp(click.isRightClick() ? drop.getGoalXp() + step : Math.max(100, drop.getGoalXp() - step));
                    mgr.saveToYaml();
                    gui.render();
                    clicker.updateInventory();
                }
            }
            case 24 -> {
                int lvl = drop.getMinClearanceLevel();
                if (click == ClickType.SHIFT_LEFT) lvl = 1;
                else if (click == ClickType.SHIFT_RIGHT) lvl += 25;
                else if (click.isRightClick()) lvl += 5;
                else lvl = Math.max(1, lvl - 5);
                drop.setMinClearanceLevel(lvl);
                mgr.saveToYaml();
                gui.render();
                clicker.updateInventory();
            }
            case 29 -> {
                if (click.isRightClick()) {
                    promptChat(clicker, "Enter Reward ID / Permission Node (e.g. chatcolor.crimson):", input -> {
                        drop.setRewardId(input.trim());
                        mgr.saveToYaml();
                        new RngAdminGUI(clicker, gui.selectedCat, drop).open();
                    }, () -> new RngAdminGUI(clicker, gui.selectedCat, drop).open());
                } else {
                    promptChat(clicker, "Enter Console Command (use %player%):", input -> {
                        drop.setCommand(input.trim());
                        mgr.saveToYaml();
                        new RngAdminGUI(clicker, gui.selectedCat, drop).open();
                    }, () -> new RngAdminGUI(clicker, gui.selectedCat, drop).open());
                }
            }
            case 31 -> {
                int hits = mgr.simulateRolls(clicker, drop, 1000);
                double pct = (hits / 1000.0) * 100.0;
                clicker.playSound(clicker.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                DCMessage.sendInfo(clicker, "Simulated &#FFFFFF1,000 &#BAE6FDrolls on " + drop.getDisplayName()
                        + " &#BAE6FD→ &#34D399" + hits + " hits &#84E2CD(" + String.format(Locale.US, "%.2f%%", pct) + ")&#BAE6FD.");
            }
            case 33 -> {
                if (click == ClickType.SHIFT_RIGHT) {
                    mgr.removeDrop(gui.selectedCat, drop.getDropId());
                    clicker.playSound(clicker.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 0.8f);
                    gui.selectedDrop = null;
                    gui.render();
                    clicker.updateInventory();
                }
            }
            case 40 -> promptChat(clicker, "Paste Base64 head texture (or type 'clear' to reset to default):", input -> {
                String clean = input.trim();
                if (clean.startsWith("basehead-")) clean = clean.substring(9);
                else if (clean.startsWith("head;")) clean = clean.substring(5);
                if ("clear".equalsIgnoreCase(clean)) {
                    drop.setHeadTexture(GuiHeadCatalog.defaultDropHead(gui.selectedCat, drop.getDropId()));
                    mgr.saveToYaml();
                    DCMessage.sendGeneral(clicker, "Reset drop head texture to synchronized catalog default.");
                } else if (isValidHeadBase64(clean)) {
                    drop.setHeadTexture(clean);
                    mgr.saveToYaml();
                    DCMessage.sendGeneral(clicker, "Updated custom head texture for &#FFFFFF" + drop.getDropId() + "&#0CBF93!");
                } else {
                    DCMessage.sendError(clicker, "Invalid Base64 texture! Paste a valid minecraft-heads.com Base64 value.");
                }
                new RngAdminGUI(clicker, gui.selectedCat, drop).open();
            }, () -> new RngAdminGUI(clicker, gui.selectedCat, drop).open());
            default -> {}
        }
    }

    private void bindItemReward(Player admin, RngModel.Drop drop, ItemStack cursor) {
        drop.setIcon(cursor.getType());
        drop.setRewardAmount(Math.max(1, cursor.getAmount()));
        if (cursor.hasItemMeta() && cursor.getItemMeta().hasDisplayName()) {
            drop.setDisplayName(cursor.getItemMeta().getDisplayName());
        }

        var itemMod = DCCosmetics.getInstance().getItemModule();
        if (itemMod != null && itemMod.getItemRegistry() != null && itemMod.getItemRegistry().isDCEItem(cursor)) {
            drop.setRewardType("DCE_ITEM");
            drop.setRewardId(itemMod.getItemRegistry().getItemId(cursor));
            DCMessage.sendGeneral(admin, "Bound reward to Custom Item &#FFFFFF" + drop.getRewardId() + " x" + drop.getRewardAmount() + "&#0CBF93.");
            return;
        }
        if (itemMod != null && itemMod.getScrollRegistry() != null && itemMod.getScrollRegistry().isScrollItem(cursor)) {
            drop.setRewardType("SCROLL");
            drop.setRewardId(itemMod.getScrollRegistry().getScrollId(cursor));
            DCMessage.sendGeneral(admin, "Bound reward to Scroll &#FFFFFF" + drop.getRewardId() + " x" + drop.getRewardAmount() + "&#0CBF93.");
            return;
        }
        String eiId = ExecutableItemsHook.getExecutableItemId(cursor);
        if (eiId != null && !eiId.isBlank()) {
            drop.setRewardType("EXECUTABLE_ITEM");
            drop.setRewardId(eiId);
            DCMessage.sendGeneral(admin, "Bound reward to Voucher/Item &#FFFFFF" + eiId + " x" + drop.getRewardAmount() + "&#0CBF93.");
            return;
        }
        drop.setRewardType("COMMAND");
        drop.setRewardId("");
        drop.setCommand("give %player% " + cursor.getType().name().toLowerCase(Locale.ROOT) + " " + cursor.getAmount());
        DCMessage.sendGeneral(admin, "Bound reward to vanilla material command: &#FFFFFF" + drop.getCommand() + "&#0CBF93.");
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
