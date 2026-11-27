package dc.dcessentials.modules.pity;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.hook.ExecutableItemsHook;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Deterministic Pity Progression Core 2.0 (YAML-driven, Soft-Pity + Convergence Luck scaling).
 */
public class PityManager {

    private static final int[] PITY_MILESTONES = {1, 5, 10, 25, 50, 100};

    private final Map<String, PityCategory> categories = new LinkedHashMap<>();
    private final Map<UUID, Map<String, Integer>> playerCounters = new ConcurrentHashMap<>();

    public void registerDefaults() {
        categories.clear();
        File file = getConfigFile();
        if (file.exists()) {
            loadFromYaml(file);
            if (!categories.isEmpty()) {
                return;
            }
        }
        seedDefaultCategories();
        saveToYaml();
    }

    private File getConfigFile() {
        return dc.dcessentials.core.util.PluginPaths.resolveConfigFile(
                DCCosmetics.getInstance().getDataFolder(),
                dc.dcessentials.core.util.PluginPaths.DIR_DROPS,
                "pity_tables.yml");
    }

    private void seedDefaultCategories() {
        registerCategory(new PityCategory(
                "combat_mobs",
                "Hostile Mob Combat",
                Material.IRON_SWORD,
                100,
                "&#38BDF8Chrono Ember & Tesseract Energy (+25)",
                "dce give %player% chrono_ember 1",
                25,
                "#38BDF8",
                "Combat kills increment your deterministic Pity denominator.",
                "DCE_ITEM", "chrono_ember", 1, true
        ));
        registerCategory(new PityCategory(
                "fishing",
                "Aquatic Fishing & Salvage",
                Material.FISHING_ROD,
                80,
                "&#60A5FAChrono Ember & Aqua Energy (+15)",
                "dce give %player% chrono_ember 1",
                15,
                "#60A5FA",
                "Deepwater catches charge aquatic stabilization drops.",
                "DCE_ITEM", "chrono_ember", 1, true
        ));
        registerCategory(new PityCategory(
                "farming",
                "Botanical Cultivation & Harvest",
                Material.GOLDEN_HOE,
                150,
                "&#A3E635Tesseract Energy Cube (+10 Energy)",
                "dce give %player% tesseract_cube 1",
                10,
                "#A3E635",
                "Mature crop harvests guarantee Catalyst energy.",
                "DCE_ITEM", "tesseract_cube", 1, true
        ));
        registerCategory(new PityCategory(
                "mining",
                "Subterranean Mining & Extraction",
                Material.DIAMOND_PICKAXE,
                200,
                "&#22D3EEInfusion Catalyst (+20 Energy)",
                "dce give %player% infusion_catalyst 1",
                20,
                "#22D3EE",
                "Natural ore veins restore Keystone Energy.",
                "DCE_ITEM", "infusion_catalyst", 1, true
        ));
        registerCategory(new PityCategory(
                "bosses",
                "World Boss & Emperor Hunts",
                Material.DRAGON_HEAD,
                15,
                "&#EF4444Sovereign Seal Fragment (+35 Energy)",
                "dce give %player% sovereign_seal_fragment 1",
                35,
                "#EF4444",
                "High-tier boss eliminations accelerate Sovereign Seal drops.",
                "DCE_ITEM", "sovereign_seal_fragment", 1, true
        ));
        registerCategory(new PityCategory(
                "crates",
                "Supply Caches & Casino Play",
                Material.CHEST,
                50,
                "&#F59E0BVoid-Tempered Alloy (+20 Energy)",
                "dce give %player% void_tempered_alloy 1",
                20,
                "#F59E0B",
                "Opening caches & verified casino rounds guarantees Void Alloys.",
                "DCE_ITEM", "void_tempered_alloy", 1, true
        ));
    }

    public void loadFromYaml(File file) {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = cfg.getConfigurationSection("categories");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection cs = root.getConfigurationSection(id);
            if (cs == null) continue;
            String name = cs.getString("name", id);
            Material icon = Material.matchMaterial(cs.getString("icon", "NETHER_STAR"));
            int max = cs.getInt("max_threshold", 100);
            String dropName = cs.getString("drop_name", name);
            String cmd = cs.getString("command", "");
            int energy = cs.getInt("energy_bonus", 0);
            String color = cs.getString("color", "#38BDF8");
            String desc = cs.getString("description", "");
            String rType = cs.getString("reward_type", "COMMAND");
            String rId = cs.getString("reward_id", "");
            int rAmt = cs.getInt("reward_amount", 1);
            boolean softPity = cs.getBoolean("soft_pity", true);
            String headTex = cs.getString("head_texture", GuiHeadCatalog.defaultCategoryHead(id));

            registerCategory(new PityCategory(id, name, icon, max, dropName, cmd, energy, color, desc, rType, rId, rAmt, softPity, headTex));
        }
    }

    public void saveToYaml() {
        File file = getConfigFile();
        file.getParentFile().mkdirs();
        YamlConfiguration cfg = new YamlConfiguration();
        for (PityCategory c : categories.values()) {
            String base = "categories." + c.getId();
            cfg.set(base + ".name", c.getName());
            cfg.set(base + ".icon", c.getIcon().name());
            if (c.getHeadTexture() != null && !c.getHeadTexture().isBlank()) {
                cfg.set(base + ".head_texture", c.getHeadTexture());
            }
            cfg.set(base + ".max_threshold", c.getMaxThreshold());
            cfg.set(base + ".drop_name", c.getDropName());
            cfg.set(base + ".command", c.getCommand());
            cfg.set(base + ".energy_bonus", c.getEnergyBonus());
            cfg.set(base + ".color", c.getHexColor());
            cfg.set(base + ".description", c.getDescription());
            cfg.set(base + ".reward_type", c.getRewardType());
            cfg.set(base + ".reward_id", c.getRewardId());
            cfg.set(base + ".reward_amount", c.getRewardAmount());
            cfg.set(base + ".soft_pity", c.isSoftPityEnabled());
        }
        try {
            cfg.save(file);
        } catch (IOException e) {
            DCCosmetics.getInstance().getLogger().warning("[PityManager] Failed saving pity_tables.yml: " + e.getMessage());
        }
    }

    public void registerCategory(PityCategory category) {
        if (category.getHeadTexture() == null || category.getHeadTexture().isBlank()) {
            category.setHeadTexture(GuiHeadCatalog.defaultCategoryHead(category.getId()));
        }
        categories.put(category.getId().toLowerCase(Locale.ROOT), category);
    }

    public PityCategory getCategory(String id) {
        if (id == null) return null;
        String key = id.toLowerCase(Locale.ROOT);
        if (categories.containsKey(key)) return categories.get(key);
        if (key.equals("mobs") || key.equals("combat") || key.equals("general") || key.equals("overworld")) {
            return categories.get("combat_mobs");
        }
        if (key.equals("casino")) {
            return categories.get("crates");
        }
        return null;
    }

    public Map<String, PityCategory> getCategories() {
        return categories;
    }

    public int getPlayerCounter(UUID uuid, String category) {
        PityCategory cat = getCategory(category);
        String catId = cat != null ? cat.getId() : category.toLowerCase(Locale.ROOT);
        return playerCounters.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>())
                .getOrDefault(catId, 0);
    }

    public void setPlayerCounter(UUID uuid, String category, int counter) {
        PityCategory cat = getCategory(category);
        String catId = cat != null ? cat.getId() : category.toLowerCase(Locale.ROOT);
        int safeCounter = Math.max(0, counter);
        playerCounters.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>())
                .put(catId, safeCounter);
        DCCosmetics.getInstance().getDatabaseManager().savePityPlayer(uuid, catId, safeCounter);
    }

    public void setInitialCounter(UUID uuid, String category, int counter) {
        PityCategory cat = getCategory(category);
        String catId = cat != null ? cat.getId() : category.toLowerCase(Locale.ROOT);
        playerCounters.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>())
                .put(catId, Math.max(0, counter));
    }

    public int getEffectiveDenominator(Player player, PityCategory cat) {
        if (cat == null) return 100;
        int currentK = player != null ? getPlayerCounter(player.getUniqueId(), cat.getId()) : 0;
        int maxN = cat.getMaxThreshold();
        int rawDenom = Math.max(1, maxN - currentK);
        if (rawDenom == 1) return 1;

        double luckMult = 1.0;
        var rngMgr = DCCosmetics.getInstance().getRngManager();
        if (player != null && rngMgr != null) {
            luckMult += (rngMgr.getPlayerConvergenceLuckPct(player) / 100.0);
        }
        double softMult = 1.0;
        double ratio = (double) currentK / maxN;
        if (cat.isSoftPityEnabled() && ratio >= 0.60) {
            softMult = 1.0 + ((ratio - 0.60) * 5.0); // up to 3.0x surge near threshold
        }
        return Math.max(1, (int) Math.round(rawDenom / (luckMult * softMult)));
    }

    public void processAction(Player player, String categoryId) {
        if (player == null || !player.isOnline()) return;

        PityCategory cat = getCategory(categoryId);
        if (cat == null) return;

        UUID uuid = player.getUniqueId();
        int currentK = getPlayerCounter(uuid, cat.getId());
        int maxN = cat.getMaxThreshold();
        int denominator = getEffectiveDenominator(player, cat);

        int roll = ThreadLocalRandom.current().nextInt(denominator);
        if (roll == 0) {
            setPlayerCounter(uuid, cat.getId(), 0);
            fulfillPityReward(player, cat);

            if (cat.getEnergyBonus() > 0) {
                KeystoneProfile kp = DCCosmetics.getInstance().getTeleportationManager().getProfile(player);
                if (kp != null && kp.getTier() != KeystoneTier.NONE) {
                    kp.addEnergy(cat.getEnergyBonus());
                }
            }

            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.5f);
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.9f);
            DCMessage.sendGeneral(player, "Pity Drop Triggered: " + cat.getDropName()
                    + " &#0CBF93(&#38BDF81/" + denominator + " &#0CBF93effective odds)!");

            var dcXp = DCCosmetics.getInstance().getDcXpService();
            if (dcXp != null) {
                dcXp.incrementFeatCounter(player, "rng_pity_triggers", 1, PITY_MILESTONES, 35, "Pity Milestone Trigger");
            }
        } else {
            int nextK = Math.min(maxN - 1, currentK + 1);
            setPlayerCounter(uuid, cat.getId(), nextK);
        }
    }

    private void fulfillPityReward(Player player, PityCategory cat) {
        String rType = cat.getRewardType() != null ? cat.getRewardType().toUpperCase(Locale.ROOT) : "COMMAND";
        String rId = cat.getRewardId() != null ? cat.getRewardId().trim() : "";
        int amt = Math.max(1, cat.getRewardAmount());

        if ("DCE_ITEM".equals(rType) && !rId.isEmpty()) {
            var itemMod = DCCosmetics.getInstance().getItemModule();
            ItemStack st = (itemMod != null && itemMod.getItemRegistry() != null)
                    ? itemMod.getItemRegistry().createItemStack(rId, amt) : null;
            if (st != null) {
                player.getInventory().addItem(st).values().forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
                return;
            }
        } else if ("SCROLL".equals(rType) && !rId.isEmpty()) {
            var itemMod = DCCosmetics.getInstance().getItemModule();
            ItemStack st = (itemMod != null && itemMod.getScrollRegistry() != null)
                    ? itemMod.getScrollRegistry().createScrollItem(rId, amt) : null;
            if (st != null) {
                player.getInventory().addItem(st).values().forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
                return;
            }
        } else if ("EXECUTABLE_ITEM".equals(rType) && !rId.isEmpty()) {
            ItemStack st = ExecutableItemsHook.buildExecutableItem(rId, amt);
            if (st != null) {
                player.getInventory().addItem(st).values().forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
                return;
            }
        }

        if (cat.getCommand() != null && !cat.getCommand().isBlank()) {
            String cmd = cat.getCommand().replace("%player%", player.getName());
            for (String subCmd : cmd.split(";")) {
                if (!subCmd.trim().isEmpty()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), subCmd.trim());
                }
            }
        }
    }

    public String getPlaceholder(Player player, String params) {
        PityCategory cat = getCategory(params);
        if (cat == null) return "N/A";
        UUID u = player.getUniqueId();
        int k = getPlayerCounter(u, cat.getId());
        int n = cat.getMaxThreshold();
        int d = getEffectiveDenominator(player, cat);
        return k + "/" + n + " (1/" + d + ")";
    }

    public int getProgress(Player player, String category) {
        if (player == null) return 0;
        return getPlayerCounter(player.getUniqueId(), category);
    }

    public int getMax(String category) {
        PityCategory cat = getCategory(category);
        return cat != null ? cat.getMaxThreshold() : 100;
    }

    public String getOdds(Player player, String category) {
        if (player == null) return "1/100";
        PityCategory cat = getCategory(category);
        int d = getEffectiveDenominator(player, cat);
        return "1/" + d;
    }

    public int getPercent(Player player, String category) {
        if (player == null) return 0;
        PityCategory cat = getCategory(category);
        int n = cat != null ? cat.getMaxThreshold() : 100;
        int k = getPlayerCounter(player.getUniqueId(), category);
        return Math.min(100, Math.max(0, (int) Math.round(((double) k / n) * 100)));
    }

    public String getProgressBar(Player player, String category) {
        PityCategory cat = getCategory(category);
        int n = cat != null ? cat.getMaxThreshold() : 100;
        int k = player != null ? getPlayerCounter(player.getUniqueId(), category) : 0;
        double ratio = n > 0 ? Math.min(1.0, (double) k / n) : 0.0;
        return FontImageUtil.buildSegmentedBar("pity_bar", ratio, 10);
    }
}
