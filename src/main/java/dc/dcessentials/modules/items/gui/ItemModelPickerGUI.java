package dc.dcessentials.modules.items.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.guilds.service.BastionManager;
import dc.dcessentials.modules.items.model.DCEItem;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.lang.reflect.Method;
import java.util.*;

/**
 * Interactive Visual Model Picker for {@link DCEItem} inside {@link ItemEditorGUI}.
 * Auto-discovers MyFurniture models ({@code plugins/MyFurniture/furniture/**\/*.yml}) and
 * ItemsAdder custom items ({@code CustomStack} registry + pack YAML configs) so admins can
 * assign 3D models in one click.
 */
public class ItemModelPickerGUI implements Listener {

    private static final int PAGE_SIZE = 45;

    public enum ModelSource {
        MY_FURNITURE("MyFurniture"),
        ITEMS_ADDER("ItemsAdder");

        private final String label;
        ModelSource(String label) { this.label = label; }
        public String label() { return label; }
    }

    public enum FilterMode {
        CLUB_CASINO("Club & Casino"),
        ALL("All Models");

        private final String label;
        FilterMode(String label) { this.label = label; }
        public String label() { return label; }
    }

    public record ModelEntry(
            ModelSource source,
            String id,
            String displayName,
            String itemModelKey,
            String itemsAdderId,
            Material material,
            Integer customModelData
    ) {}

    public static class PickerHolder implements InventoryHolder {
        private final DCEItem item;
        private final int page;
        private final FilterMode filterMode;
        private final List<ModelEntry> entries;
        private Inventory inventory;

        public PickerHolder(DCEItem item, int page, FilterMode filterMode, List<ModelEntry> entries) {
            this.item = item;
            this.page = page;
            this.filterMode = filterMode;
            this.entries = entries;
        }

        public DCEItem getItem() { return item; }
        public int getPage() { return page; }
        public FilterMode getFilterMode() { return filterMode; }
        public List<ModelEntry> getEntries() { return entries; }
        public void setInventory(Inventory inv) { this.inventory = inv; }
        @Override public Inventory getInventory() { return inventory; }
    }

    private final ItemEditorGUI parentEditor;

    public ItemModelPickerGUI(ItemEditorGUI parentEditor) {
        this.parentEditor = parentEditor;
    }

    public void open(Player player, DCEItem item, int page, FilterMode filterMode) {
        if (player == null || item == null) return;
        List<ModelEntry> entries = collectModels(filterMode);
        int totalPages = Math.max(1, (int) Math.ceil(entries.size() / (double) PAGE_SIZE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        String title = ColorUtil.colorize("<#1E293B>&lModel Picker &8(&f" + filterMode.label() + " " + (safePage + 1) + "/" + totalPages + "&8)");
        PickerHolder holder = new PickerHolder(item, safePage, filterMode, entries);
        Inventory gui = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(gui);

        int start = safePage * PAGE_SIZE;
        for (int slot = 0; slot < PAGE_SIZE; slot++) {
            int idx = start + slot;
            if (idx >= entries.size()) break;
            ModelEntry entry = entries.get(idx);
            gui.setItem(slot, buildPreviewIcon(entry, item));
        }

        ItemStack filler = parentEditor.createGuiItem(Material.GRAY_STAINED_GLASS_PANE, "&7", null);
        for (int s = 45; s < 54; s++) gui.setItem(s, filler);

        gui.setItem(45, parentEditor.createGuiItem(Material.OAK_DOOR, "<#E2E8F0>&l◀ Back to Item Editor",
                List.of("&7Return without changing current selection.")));

        if (safePage > 0) {
            gui.setItem(47, parentEditor.createGuiItem(Material.ARROW, "<#38BDF8>&l◀ Previous Page",
                    List.of("&7Page " + safePage + " of " + totalPages)));
        }

        FilterMode nextFilter = (filterMode == FilterMode.CLUB_CASINO) ? FilterMode.ALL : FilterMode.CLUB_CASINO;
        gui.setItem(49, parentEditor.createGuiItem(Material.HOPPER, "<#EC4899>&lFilter: &f" + filterMode.label(), List.of(
                "&7Showing &f" + entries.size() + " &7model(s)",
                "&f",
                "<#FCD34D>&l▶ Click to switch to: &f" + nextFilter.label()
        )));

        if (safePage + 1 < totalPages) {
            gui.setItem(51, parentEditor.createGuiItem(Material.ARROW, "<#38BDF8>&lNext Page ▶",
                    List.of("&7Page " + (safePage + 2) + " of " + totalPages)));
        }

        gui.setItem(53, parentEditor.createGuiItem(Material.BARRIER, "<#EF4444>&lClear Model Override", List.of(
                "&7Removes item_model & ItemsAdder ID",
                "&7from " + item.getId() + "."
        )));

        player.openInventory(gui);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
    }

    private ItemStack buildPreviewIcon(ModelEntry entry, DCEItem current) {
        ItemStack stack = null;
        if (entry.itemsAdderId() != null && !entry.itemsAdderId().isBlank()) {
            stack = BastionManager.resolveItemsAdderStackStatic(entry.itemsAdderId(), 1);
        }
        if (stack == null || stack.getType().isAir()) {
            Material baseMat = (entry.material() != null && entry.material().isItem() && !entry.material().isAir())
                    ? entry.material()
                    : Material.PAPER;
            stack = new ItemStack(baseMat);
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            if (entry.itemModelKey() != null && !entry.itemModelKey().isBlank()) {
                NamespacedKey nk = NamespacedKey.fromString(entry.itemModelKey());
                if (nk != null) meta.setItemModel(nk);
            }
            if (entry.customModelData() != null) {
                meta.setCustomModelData(entry.customModelData());
            }
            boolean selected = (entry.itemModelKey() != null && entry.itemModelKey().equalsIgnoreCase(current.getItemModel()))
                    || (entry.itemsAdderId() != null && entry.itemsAdderId().equalsIgnoreCase(current.getItemsAdderId()));
            String badge = entry.source() == ModelSource.MY_FURNITURE ? "<#34D399>[MyFurniture]" : "<#F59E0B>[ItemsAdder]";
            meta.setDisplayName(ColorUtil.colorize((selected ? "&#34D399✔ " : "") + badge + " &f" + entry.displayName()));
            List<String> lore = new ArrayList<>();
            lore.add(ColorUtil.colorize("&7Source: &f" + entry.source().label()));
            lore.add(ColorUtil.colorize("&7ID: &f" + entry.id()));
            if (entry.itemModelKey() != null) {
                lore.add(ColorUtil.colorize("&7itemModel: &b" + entry.itemModelKey()));
            }
            if (entry.itemsAdderId() != null) {
                lore.add(ColorUtil.colorize("&7ItemsAdder: &e" + entry.itemsAdderId()));
            }
            if (entry.customModelData() != null) {
                lore.add(ColorUtil.colorize("&7CustomModelData: &6" + entry.customModelData()));
            }
            lore.add(ColorUtil.colorize("&f"));
            lore.add(ColorUtil.colorize(selected ? "&#34D399▶ Currently Assigned!" : "<#FCD34D>▶ Click to Assign Model"));
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof PickerHolder holder)) return;
        event.setCancelled(true);

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 54) return;
        DCEItem item = holder.getItem();

        if (slot == 45) {
            parentEditor.open(player, item);
            return;
        }
        if (slot == 47 && holder.getPage() > 0) {
            open(player, item, holder.getPage() - 1, holder.getFilterMode());
            return;
        }
        if (slot == 49) {
            FilterMode next = holder.getFilterMode() == FilterMode.CLUB_CASINO ? FilterMode.ALL : FilterMode.CLUB_CASINO;
            open(player, item, 0, next);
            return;
        }
        if (slot == 51) {
            int maxPage = Math.max(0, (int) Math.ceil(holder.getEntries().size() / (double) PAGE_SIZE) - 1);
            if (holder.getPage() < maxPage) {
                open(player, item, holder.getPage() + 1, holder.getFilterMode());
            }
            return;
        }
        if (slot == 53) {
            item.setItemModel(null);
            item.setItemsAdderId(null);
            player.playSound(player.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.7f, 1.2f);
            DCMessage.sendInfo(player, "Cleared model override on &#FFFFFF" + item.getId() + "&#BAE6FD.");
            parentEditor.open(player, item);
            return;
        }

        if (slot < PAGE_SIZE) {
            int idx = holder.getPage() * PAGE_SIZE + slot;
            if (idx >= holder.getEntries().size()) return;
            ModelEntry chosen = holder.getEntries().get(idx);
            if (chosen.itemsAdderId() != null && !chosen.itemsAdderId().isBlank()) {
                item.setItemsAdderId(chosen.itemsAdderId());
                ItemStack ia = BastionManager.resolveItemsAdderStackStatic(chosen.itemsAdderId(), 1);
                if (ia != null && !ia.getType().isAir()) {
                    item.setMaterial(ia.getType());
                    if (ia.hasItemMeta()) {
                        ItemMeta m = ia.getItemMeta();
                        if (m.hasCustomModelData()) item.setCustomModelData(m.getCustomModelData());
                        if (m.hasItemModel() && m.getItemModel() != null) {
                            item.setItemModel(m.getItemModel().toString());
                        }
                    }
                }
            } else {
                item.setItemsAdderId(null);
            }
            if (chosen.itemModelKey() != null && !chosen.itemModelKey().isBlank()) {
                item.setItemModel(chosen.itemModelKey());
                if (item.getMaterial() == null || item.getMaterial().isAir()) {
                    item.setMaterial(Material.PAPER);
                }
            }
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.35f);
            DCMessage.sendGeneral(player, "Assigned model &#FFFFFF"
                    + (chosen.itemModelKey() != null ? chosen.itemModelKey() : chosen.itemsAdderId())
                    + " &#0CBF93to &#FCD34D" + item.getId() + "&#0CBF93! Click Save & Push to broadcast.");
            parentEditor.open(player, item);
        }
    }

    private List<ModelEntry> collectModels(FilterMode filterMode) {
        Map<String, ModelEntry> unique = new LinkedHashMap<>();

        // 1. Scan MyFurniture models (plugins/MyFurniture/furniture/**/*.yml)
        File pluginsDir = DCCosmetics.getInstance().getDataFolder().getParentFile();
        File mfRoot = new File(pluginsDir, "MyFurniture/furniture");
        if (mfRoot.exists() && mfRoot.isDirectory()) {
            scanMyFurnitureDir(mfRoot, unique, filterMode);
        }

        // 2. Scan live ItemsAdder CustomStack registry (via reflection so zero hard dep)
        if (Bukkit.getPluginManager().getPlugin("ItemsAdder") != null) {
            try {
                Class<?> csCls = Class.forName("dev.lone.itemsadder.api.CustomStack");
                Method getAll = csCls.getMethod("getNamespacedIdsInRegistry");
                Object rawIds = getAll.invoke(null);
                if (rawIds instanceof Collection<?> ids) {
                    List<String> sorted = new ArrayList<>();
                    for (Object o : ids) {
                        if (o != null) sorted.add(String.valueOf(o));
                    }
                    Collections.sort(sorted);
                    for (String nsId : sorted) {
                        if (filterMode == FilterMode.CLUB_CASINO && !matchesClubCasino(nsId, nsId)) continue;
                        ItemStack stack = BastionManager.resolveItemsAdderStackStatic(nsId, 1);
                        Material mat = stack != null ? stack.getType() : Material.PAPER;
                        Integer cmd = (stack != null && stack.hasItemMeta() && stack.getItemMeta().hasCustomModelData())
                                ? stack.getItemMeta().getCustomModelData() : null;
                        String modelStr = (stack != null && stack.hasItemMeta() && stack.getItemMeta().hasItemModel()
                                && stack.getItemMeta().getItemModel() != null)
                                ? stack.getItemMeta().getItemModel().toString() : null;
                        String shortName = nsId.contains(":") ? nsId.substring(nsId.indexOf(':') + 1) : nsId;
                        unique.putIfAbsent("ia:" + nsId.toLowerCase(Locale.ROOT), new ModelEntry(
                                ModelSource.ITEMS_ADDER, nsId, shortName, modelStr, nsId, mat, cmd
                        ));
                    }
                }
            } catch (Throwable ignored) {}
        }

        List<ModelEntry> out = new ArrayList<>(unique.values());
        out.sort(Comparator
                .comparingInt((ModelEntry e) -> e.source() == ModelSource.MY_FURNITURE ? 0 : 1)
                .thenComparing(ModelEntry::id, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static void scanMyFurnitureDir(File dir, Map<String, ModelEntry> out, FilterMode filterMode) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                scanMyFurnitureDir(f, out, filterMode);
            } else if (f.getName().endsWith(".yml") || f.getName().endsWith(".yaml")) {
                try {
                    YamlConfiguration cfg = YamlConfiguration.loadConfiguration(f);
                    ConfigurationSection df = cfg.getConfigurationSection("displayFeatures");
                    if (df == null) continue;
                    String itemModel = df.getString("itemModel");
                    if (itemModel == null || itemModel.isBlank()) continue;
                    String id = cfg.getString("executableItem", f.getName().replace(".yml", "").replace(".yaml", ""));
                    String pathLower = f.getAbsolutePath().toLowerCase(Locale.ROOT);
                    if (filterMode == FilterMode.CLUB_CASINO && !matchesClubCasino(pathLower, itemModel + " " + id)) {
                        continue;
                    }
                    out.putIfAbsent("mf:" + itemModel.toLowerCase(Locale.ROOT), new ModelEntry(
                            ModelSource.MY_FURNITURE, id, id, itemModel.trim(), null, Material.PAPER, null
                    ));
                } catch (Throwable ignored) {}
            }
        }
    }

    private static boolean matchesClubCasino(String pathOrNs, String label) {
        String s = (pathOrNs + " " + label).toLowerCase(Locale.ROOT);
        return s.contains("nightclub") || s.contains("casino") || s.contains("disco")
                || s.contains("club") || s.contains("vegas") || s.contains("speaker")
                || s.contains("mixer") || s.contains("light") || s.contains("dj")
                || s.contains("chip") || s.contains("champagne") || s.contains("scifi");
    }
}
