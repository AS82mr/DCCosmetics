package dc.dcessentials.modules.rng;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.hook.ExecutableItemsHook;
import dc.dcessentials.modules.items.model.ItemStat;
import dc.dcessentials.modules.pets.PetManager;
import dc.dcessentials.modules.pets.model.PetSpec;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * RNG Convergence Meter 2.0:
 * - YAML-driven tables (`rng_tables.yml`) editable live via RngAdminGUI
 * - Soft-Pity surge at 60%+ Goal + Hard-Pity guarantee at 100% Goal
 * - Transparent Convergence Luck scaling (Clearance Level + Prosperity + Companion rarity)
 * - Direct fulfillment for DCE_ITEM, SCROLL, EXECUTABLE_ITEM, PERMISSION (with dupe refund), & COMMAND
 */
public class RngManager {

    public record LuckBreakdown(double clearanceLuckPct, double prosperityLuckPct, double companionLuckPct, double totalPct) {}

    private static final int[] DROP_MILESTONES = {1, 5, 10, 25, 50, 100, 250};

    private final RngSecurity security = new RngSecurity();
    private final Map<String, RngModel.Category> categories = new LinkedHashMap<>();
    private final Map<String, List<RngModel.Drop>> dropTables = new LinkedHashMap<>();

    private final Map<UUID, Map<String, String>> playerSelectedDrops = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Integer>> playerCategoryXp = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastTensionBarMs = new ConcurrentHashMap<>();

    public void registerDefaults() {
        categories.clear();
        dropTables.clear();

        File file = getConfigFile();
        if (file.exists()) {
            loadFromYaml(file);
            if (!categories.isEmpty()) {
                return;
            }
        }

        seedDefaultTables();
        saveToYaml();
    }

    private File getConfigFile() {
        return dc.dcessentials.core.util.PluginPaths.resolveConfigFile(
                DCCosmetics.getInstance().getDataFolder(),
                dc.dcessentials.core.util.PluginPaths.DIR_DROPS,
                "rng_tables.yml");
    }

    private void seedDefaultTables() {
        registerCategory("general", "Global Drop Table", Material.NETHER_STAR, "#38BDF8", "Drops obtainable from ANY qualifying activity server-wide.");
        registerCategory("overworld", "Overworld Standard", Material.MOSSY_COBBLESTONE, "#4ADE80", "Surface & cavern hostile encounters.");
        registerCategory("nether", "Nether Fortress & Wastes", Material.MAGMA_CREAM, "#F97316", "Infernal creatures from The Nether.");
        registerCategory("end", "The End & Void", Material.ENDER_EYE, "#A855F7", "Void-touched creatures of The End.");
        registerCategory("bosses", "Apex Vanilla Bosses", Material.DRAGON_HEAD, "#EF4444", "Warden, Wither, Ender Dragon & Elder Guardian.");
        registerCategory("lowercity", "LowerCity Syndicate", Material.CRYING_OBSIDIAN, "#EC4899", "The Emperor, Imperial Sentinels & LowerCity Minibosses.");
        registerCategory("survival_custom", "Wilderness Custom Mobs", Material.ECHO_SHARD, "#14B8A6", "Custom encounters roaming Survival.");
        registerCategory("casino", "Casino & High-Roller", Material.GOLD_BLOCK, "#FACC15", "Verified House Table victories & High-Stakes spins.");
        registerCategory("mining", "Subterranean Mining", Material.NETHERITE_PICKAXE, "#22D3EE", "Natural ores, Deep Slate & Ancient Debris.");
        registerCategory("farming", "Botanical Harvest", Material.GOLDEN_HOE, "#A3E635", "Natural mature crop harvests across Survival.");
        registerCategory("fishing", "Deepwater Fishing", Material.FISHING_ROD, "#60A5FA", "Rare oceanic catches & abyssal treasures.");

        // 2. Seed Drops (Unified Phase 6 Economy)
        registerDrop("general", "gen_chat_crimson", "&#FF1744&lChat Color: Imperial Crimson", Material.RED_DYE, 0.02, 15000,
                "lp user %player% permission set chatcolor.crimson true", "PERMISSION", "chatcolor.crimson", 1, 1, true);
        registerDrop("general", "gen_cosmetic_aura", "&#38BDF8&lInfusion Catalyst", Material.AMETHYST_SHARD, 0.015, 22000,
                "dce give %player% infusion_catalyst 1", "DCE_ITEM", "infusion_catalyst", 1, 1, true);
        registerDrop("general", "gen_mystery_relic", "&#A855F7&lMeow Tag Voucher", Material.NAME_TAG, 0.05, 8000,
                "dce give %player% meowtag 1", "DCE_ITEM", "meowtag", 1, 1, true);

        registerDrop("overworld", "ow_undead_crest", "&#55FFFF&lWarbound Rare Helm", Material.DIAMOND_HELMET, 0.025, 12000,
                "dce give %player% combat_rare_helmet 1", "DCE_ITEM", "combat_rare_helmet", 1, 1, true);
        registerDrop("overworld", "ow_arachnid_silk", "&#F59E0B&lChrono Ember Cache", Material.BLAZE_POWDER, 0.04, 8000,
                "dce give %player% chrono_ember 2", "DCE_ITEM", "chrono_ember", 2, 1, true);

        registerDrop("nether", "neth_infernal_ember", "&#F97316&lInfernal Chrono Embers", Material.BLAZE_POWDER, 0.045, 9000,
                "dce give %player% chrono_ember 3", "DCE_ITEM", "chrono_ember", 3, 1, true);
        registerDrop("nether", "neth_withered_skull", "&#38BDF8&lEmperor Slayer Scroll (+15%)", Material.PAPER, 0.02, 18000,
                "dce give %player% slayer_rare 1", "SCROLL", "slayer_rare", 1, 1, true);

        registerDrop("end", "end_void_singularity", "&#A855F7&lVoid-Tempered Alloy", Material.NETHERITE_INGOT, 0.035, 14000,
                "dce give %player% void_tempered_alloy 1", "DCE_ITEM", "void_tempered_alloy", 1, 1, true);
        registerDrop("end", "end_chrono_slip", "&#EF4444&lChrono-Slip Scroll (Mace)", Material.PAPER, 0.015, 24000,
                "dce give %player% chrono_slip 1", "SCROLL", "chrono_slip", 1, 1, true);

        registerDrop("bosses", "boss_sculk_heart", "&#EC4899&lSovereign Seal Fragment", Material.PRISMARINE_CRYSTALS, 0.45, 5000,
                "dce give %player% sovereign_seal_fragment 1", "DCE_ITEM", "sovereign_seal_fragment", 1, 1, true);
        registerDrop("bosses", "boss_dragon_scale", "&#8A00FF&lVoid-Tempered Alloy (x2)", Material.NETHERITE_INGOT, 0.55, 4500,
                "dce give %player% void_tempered_alloy 2", "DCE_ITEM", "void_tempered_alloy", 2, 1, true);
        registerDrop("bosses", "boss_stasis_core", "&#38BDF8&lTemporal Stasis Core", Material.NETHER_STAR, 0.25, 8000,
                "dce give %player% stasis_core 1", "SCROLL", "stasis_core", 1, 1, true);

        registerDrop("lowercity", "lc_emperor_blade", "&#FFAA00&lVoid Sovereign Greatsword", Material.NETHERITE_SWORD, 0.04, 30000,
                "dce give %player% void_sovereign_blade 1", "DCE_ITEM", "void_sovereign_blade", 1, 1, true);
        registerDrop("lowercity", "lc_cyber_visor", "&#AA00AA&lCombat Epic Visor", Material.NETHERITE_HELMET, 0.09, 15000,
                "dce give %player% combat_epic_helmet 1", "DCE_ITEM", "combat_epic_helmet", 1, 1, true);
        registerDrop("lowercity", "lc_sovereign_seal", "&#EC4899&lSovereign Seal Cache (x2)", Material.PRISMARINE_CRYSTALS, 0.14, 10000,
                "dce give %player% sovereign_seal_fragment 2", "DCE_ITEM", "sovereign_seal_fragment", 2, 1, true);
        registerDrop("lowercity", "lc_memory_shard", "&#C084FC&lCorvus Memory Shard", Material.RECOVERY_COMPASS, 0.08, 12000,
                "dcnpc memory give %player% random", "COMMAND", "", 1, 1, true);

        registerDrop("survival_custom", "surv_ancient_rune", "&#14B8A6&lKeystone Flux Scroll", Material.PRISMARINE_SHARD, 0.04, 14000,
                "dce give %player% ks_flux_epic 1", "SCROLL", "ks_flux_epic", 1, 1, true);

        registerDrop("casino", "cas_highroller_tag", "&#FACC15&lHigh-Roller Jackpot Tag", Material.NAME_TAG, 0.03, 20000,
                "lp user %player% permission set title.highroller true", "PERMISSION", "title.highroller", 1, 1, true);
        registerDrop("casino", "cas_golden_chip", "&#FACC15&lTesseract Cube Reserve (x3)", Material.PLAYER_HEAD, 0.08, 9000,
                "dce give %player% tesseract_cube 3", "DCE_ITEM", "tesseract_cube", 3, 1, true);
        registerDrop("casino", "cas_vip_pass", "&#FACC15&lVIP Casino Pass", Material.PLAYER_HEAD, 0.02, 35000,
                "casinovip give %player% 1", "DCE_ITEM", "casino_vip_pass", 1, 1, true);

        registerDrop("mining", "mine_tesseract_vein", "&#22D3EE&lTesseract Energy Cluster", Material.AMETHYST_CLUSTER, 0.08, 9000,
                "dce give %player% tesseract_cube 2", "DCE_ITEM", "tesseract_cube", 2, 1, true);
        registerDrop("mining", "mine_ancient_core", "&#FFAA00&lChronon Excavator Pickaxe", Material.NETHERITE_PICKAXE, 0.025, 28000,
                "dce give %player% chronon_pickaxe 1", "DCE_ITEM", "chronon_pickaxe", 1, 1, true);

        registerDrop("farming", "farm_botanical_elixir", "&#A3E635&lHarvest Charm Relic", Material.HONEY_BOTTLE, 0.05, 8000,
                "dce give %player% harvest_charm 1", "DCE_ITEM", "harvest_charm", 1, 1, true);

        registerDrop("fishing", "fish_abyssal_pearl", "&#FFAA00&lTidesworn Chronon Rod", Material.FISHING_ROD, 0.04, 22000,
                "dce give %player% tidesworn_rod 1", "DCE_ITEM", "tidesworn_rod", 1, 1, true);
    }

    public void loadFromYaml(File file) {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection catsSec = cfg.getConfigurationSection("categories");
        if (catsSec == null) return;

        for (String catId : catsSec.getKeys(false)) {
            ConfigurationSection cs = catsSec.getConfigurationSection(catId);
            if (cs == null) continue;
            String name = cs.getString("name", catId);
            Material icon = Material.matchMaterial(cs.getString("icon", "NETHER_STAR"));
            String hex = cs.getString("color", "#38BDF8");
            String desc = cs.getString("description", "");
            String catHead = cs.getString("head_texture", "");
            registerCategory(catId, name, icon, hex, desc, catHead);

            ConfigurationSection dropsSec = cs.getConfigurationSection("drops");
            if (dropsSec != null) {
                for (String dropId : dropsSec.getKeys(false)) {
                    ConfigurationSection ds = dropsSec.getConfigurationSection(dropId);
                    if (ds == null) continue;
                    String dName = ds.getString("display_name", dropId);
                    Material dIcon = Material.matchMaterial(ds.getString("icon", "DIAMOND"));
                    double chance = ds.getDouble("base_chance_pct", 0.05);
                    int goal = ds.getInt("goal_xp", 10000);
                    String cmd = ds.getString("command", "");
                    String rType = ds.getString("reward_type", "COMMAND");
                    String rId = ds.getString("reward_id", "");
                    int rAmt = ds.getInt("reward_amount", 1);
                    int minLvl = ds.getInt("min_clearance_level", 1);
                    boolean softPity = ds.getBoolean("soft_pity", true);
                    String dropHead = ds.getString("head_texture", "");

                    registerDrop(catId, dropId, dName, dIcon, chance, goal, cmd, rType, rId, rAmt, minLvl, softPity, dropHead);
                }
            }
        }
    }

    public void saveToYaml() {
        File file = getConfigFile();
        file.getParentFile().mkdirs();
        YamlConfiguration cfg = new YamlConfiguration();
        for (RngModel.Category cat : categories.values()) {
            String base = "categories." + cat.getId();
            cfg.set(base + ".name", cat.getName());
            cfg.set(base + ".icon", cat.getIcon().name());
            if (cat.getHeadTexture() != null && !cat.getHeadTexture().isBlank()) {
                cfg.set(base + ".head_texture", cat.getHeadTexture());
            }
            cfg.set(base + ".color", cat.getHexColor());
            cfg.set(base + ".description", cat.getDescription());

            List<RngModel.Drop> list = dropTables.getOrDefault(cat.getId(), Collections.emptyList());
            for (RngModel.Drop d : list) {
                String dPath = base + ".drops." + d.getDropId();
                cfg.set(dPath + ".display_name", d.getDisplayName());
                cfg.set(dPath + ".icon", d.getIcon().name());
                if (d.getHeadTexture() != null && !d.getHeadTexture().isBlank()) {
                    cfg.set(dPath + ".head_texture", d.getHeadTexture());
                }
                cfg.set(dPath + ".base_chance_pct", d.getBaseChancePct());
                cfg.set(dPath + ".goal_xp", d.getGoalXp());
                cfg.set(dPath + ".reward_type", d.getRewardType());
                cfg.set(dPath + ".reward_id", d.getRewardId());
                cfg.set(dPath + ".reward_amount", d.getRewardAmount());
                cfg.set(dPath + ".command", d.getCommand());
                cfg.set(dPath + ".min_clearance_level", d.getMinClearanceLevel());
                cfg.set(dPath + ".soft_pity", d.isSoftPityEnabled());
            }
        }
        try {
            cfg.save(file);
        } catch (IOException e) {
            DCCosmetics.getInstance().getLogger().warning("[RngManager] Failed saving rng_tables.yml: " + e.getMessage());
        }
    }

    public void registerCategory(String id, String name, Material icon, String hexColor, String desc) {
        registerCategory(id, name, icon, hexColor, desc, GuiHeadCatalog.defaultCategoryHead(id));
    }

    public void registerCategory(String id, String name, Material icon, String hexColor, String desc, String headTexture) {
        String cleanId = id.toLowerCase(Locale.ROOT);
        categories.put(cleanId, new RngModel.Category(cleanId, name, icon, hexColor, desc, headTexture));
        dropTables.computeIfAbsent(cleanId, k -> new ArrayList<>());
    }

    public void registerDrop(String cat, String id, String name, Material icon, double chance, int goal, String cmd) {
        registerDrop(cat, id, name, icon, chance, goal, cmd, "COMMAND", "", 1, 1, true, "");
    }

    public void registerDrop(String cat, String id, String name, Material icon, double chance, int goal, String cmd,
                             String rewardType, String rewardId, int rewardAmount, int minClearanceLevel, boolean softPity) {
        registerDrop(cat, id, name, icon, chance, goal, cmd, rewardType, rewardId, rewardAmount, minClearanceLevel, softPity, "");
    }

    public void registerDrop(String cat, String id, String name, Material icon, double chance, int goal, String cmd,
                             String rewardType, String rewardId, int rewardAmount, int minClearanceLevel, boolean softPity,
                             String headTexture) {
        String cleanCat = cat.toLowerCase(Locale.ROOT);
        String cleanDrop = id.toLowerCase(Locale.ROOT);
        String resolvedHead = (headTexture != null && !headTexture.isBlank())
                ? headTexture : GuiHeadCatalog.defaultDropHead(cleanCat, cleanDrop);
        dropTables.computeIfAbsent(cleanCat, k -> new ArrayList<>())
                .add(new RngModel.Drop(cleanCat, cleanDrop, name, icon, chance, goal, cmd,
                        rewardType, rewardId, rewardAmount, minClearanceLevel, softPity, resolvedHead));
    }

    public void removeDrop(String cat, String dropId) {
        List<RngModel.Drop> list = dropTables.get(cat.toLowerCase(Locale.ROOT));
        if (list != null) {
            list.removeIf(d -> d.getDropId().equalsIgnoreCase(dropId));
        }
        saveToYaml();
    }

    public LuckBreakdown getLuckBreakdown(Player player) {
        if (player == null) return new LuckBreakdown(0.0, 0.0, 0.0, 0.0);
        double clearanceLuck = 0.0;
        var dcXp = DCCosmetics.getInstance().getDcXpService();
        if (dcXp != null) {
            clearanceLuck = dcXp.getClearanceLuckPct(player);
        }

        double prosperityLuck = 0.0;
        var itemMod = DCCosmetics.getInstance().getItemModule();
        if (itemMod != null && itemMod.getStatAggregator() != null) {
            prosperityLuck = itemMod.getStatAggregator().getTotalStat(player, ItemStat.PROSPERITY) * 0.50;
        }

        double companionLuck = 0.0;
        PetManager petMgr = DCCosmetics.getInstance().getPetManager();
        if (petMgr != null) {
            var pData = petMgr.getData(player.getUniqueId());
            if (pData != null && pData.getActivePetId() != null) {
                PetSpec spec = petMgr.getRegistry().getPet(pData.getActivePetId());
                if (spec != null) {
                    var entry = pData.getPetEntry(spec.getId());
                    var rarity = (entry != null && entry.getRarityOverride() != null) ? entry.getRarityOverride() : spec.getRarity();
                    companionLuck = switch (rarity) {
                        case COMMON -> 2.0;
                        case UNCOMMON -> 4.0;
                        case RARE -> 7.0;
                        case EPIC -> 11.0;
                        case LEGENDARY -> 15.0;
                        case MASTERY -> 20.0;
                    };
                }
            }
        }
        double total = clearanceLuck + prosperityLuck + companionLuck;
        return new LuckBreakdown(clearanceLuck, prosperityLuck, companionLuck, total);
    }

    public double getPlayerConvergenceLuckPct(Player player) {
        return getLuckBreakdown(player).totalPct();
    }

    public void setInitialState(UUID uuid, String category, String selectedDrop, int xp) {
        String cat = category.toLowerCase(Locale.ROOT);
        if (selectedDrop != null && !selectedDrop.equalsIgnoreCase("none")) {
            playerSelectedDrops.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(cat, selectedDrop.toLowerCase(Locale.ROOT));
        }
        playerCategoryXp.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(cat, Math.max(0, xp));
    }

    public String getSelectedDrop(UUID uuid, String category) {
        Map<String, String> map = playerSelectedDrops.get(uuid);
        if (map != null && map.containsKey(category.toLowerCase(Locale.ROOT))) {
            return map.get(category.toLowerCase(Locale.ROOT));
        }
        return null;
    }

    public void setSelectedDrop(UUID uuid, String category, String dropId) {
        String cat = category.toLowerCase(Locale.ROOT);
        if (dropId == null || dropId.equalsIgnoreCase("none")) {
            Map<String, String> map = playerSelectedDrops.get(uuid);
            if (map != null) map.remove(cat);
        } else {
            playerSelectedDrops.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>())
                    .put(cat, dropId.toLowerCase(Locale.ROOT));
        }
        int curXp = getCategoryXp(uuid, cat);
        DCCosmetics.getInstance().getDatabaseManager().saveRngPlayer(uuid, cat, dropId, curXp);
    }

    public int getCategoryXp(UUID uuid, String category) {
        return playerCategoryXp.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>())
                .getOrDefault(category.toLowerCase(Locale.ROOT), 0);
    }

    public void setCategoryXp(UUID uuid, String category, int xp) {
        String cat = category.toLowerCase(Locale.ROOT);
        int safeXp = Math.max(0, xp);
        playerCategoryXp.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(cat, safeXp);
        String selDrop = getSelectedDrop(uuid, cat);
        DCCosmetics.getInstance().getDatabaseManager().saveRngPlayer(uuid, cat, selDrop, safeXp);
    }

    public void addCategoryXp(UUID uuid, String category, int delta) {
        setCategoryXp(uuid, category, getCategoryXp(uuid, category) + delta);
    }

    public int getRngXp(UUID uuid, String dropOrCategory) {
        String key = dropOrCategory.toLowerCase(Locale.ROOT);
        if (categories.containsKey(key)) return getCategoryXp(uuid, key);
        for (Map.Entry<String, List<RngModel.Drop>> entry : dropTables.entrySet()) {
            for (RngModel.Drop d : entry.getValue()) {
                if (d.getDropId().equalsIgnoreCase(key)) {
                    return getCategoryXp(uuid, entry.getKey());
                }
            }
        }
        return getCategoryXp(uuid, key);
    }

    public void setRngXp(UUID uuid, String dropOrCategory, int xp) {
        String key = dropOrCategory.toLowerCase(Locale.ROOT);
        if (categories.containsKey(key)) {
            setCategoryXp(uuid, key, xp);
            return;
        }
        for (Map.Entry<String, List<RngModel.Drop>> entry : dropTables.entrySet()) {
            for (RngModel.Drop d : entry.getValue()) {
                if (d.getDropId().equalsIgnoreCase(key)) {
                    setCategoryXp(uuid, entry.getKey(), xp);
                    return;
                }
            }
        }
        setCategoryXp(uuid, key, xp);
    }

    public RngModel.Drop getDrop(String category, String dropId) {
        List<RngModel.Drop> list = dropTables.get(category.toLowerCase(Locale.ROOT));
        if (list == null) return null;
        for (RngModel.Drop d : list) {
            if (d.getDropId().equalsIgnoreCase(dropId)) return d;
        }
        return null;
    }

    public Map<String, RngModel.Category> getCategories() { return categories; }
    public Map<String, List<RngModel.Drop>> getDropTables() { return dropTables; }
    public RngSecurity getSecurity() { return security; }

    public double computeSelectedMultiplier(RngModel.Drop drop, int categoryXp) {
        if (drop == null) return 1.0;
        double ratio = Math.min(1.0, (double) categoryXp / drop.getGoalXp());
        double mult = 1.0 + (2.0 * ratio);
        if (drop.isSoftPityEnabled() && ratio >= 0.60) {
            double exponent = Math.max(0.0, (ratio - 0.60) * 10.0);
            mult = Math.min(12.0, mult * Math.pow(1.18, exponent));
        }
        return mult;
    }

    /**
     * Simulates N natural rolls for Admin verification.
     */
    public int simulateRolls(Player player, RngModel.Drop drop, int trialCount) {
        if (drop == null || trialCount <= 0) return 0;
        double luckMult = 1.0 + (getPlayerConvergenceLuckPct(player) / 100.0);
        int catXp = player != null ? getCategoryXp(player.getUniqueId(), drop.getCategoryId()) : 0;
        boolean selected = player != null && drop.getDropId().equalsIgnoreCase(getSelectedDrop(player.getUniqueId(), drop.getCategoryId()));
        double meterMult = selected ? computeSelectedMultiplier(drop, catXp) : 1.0;
        double effChance = Math.min(100.0, drop.getBaseChancePct() * meterMult * luckMult);

        int hits = 0;
        ThreadLocalRandom rand = ThreadLocalRandom.current();
        for (int i = 0; i < trialCount; i++) {
            if (rand.nextDouble(0.00001, 100.00001) <= effChance) {
                hits++;
            }
        }
        return hits;
    }

    public void processAction(Player player, String categoryId, double generalBoostPct, int xpAmount, String sourceType, Entity victim) {
        if (player == null || !player.isOnline()) return;

        RngSecurity.SecurityResult sec = security.validateAction(player, victim, sourceType);
        if (!sec.allowed) return;

        int finalXp = (int) Math.max(1, Math.round(xpAmount * sec.xpMultiplier));
        double finalBoost = sec.forceZeroBoost ? 0.0 : generalBoostPct;

        rollCategoryDrop(player, "general", finalBoost, finalXp);

        if (categoryId != null && !categoryId.equalsIgnoreCase("general")) {
            rollCategoryDrop(player, categoryId, 0.0, finalXp);
        }
    }

    private void rollCategoryDrop(Player player, String category, double sourceBoostPct, int xpEarned) {
        UUID uuid = player.getUniqueId();
        List<RngModel.Drop> drops = dropTables.get(category.toLowerCase(Locale.ROOT));
        if (drops == null || drops.isEmpty()) return;

        addCategoryXp(uuid, category, xpEarned);
        int totalCategoryXp = getCategoryXp(uuid, category);

        String selectedId = getSelectedDrop(uuid, category);
        RngModel.Drop selectedDrop = (selectedId != null && !selectedId.equalsIgnoreCase("none"))
                ? getDrop(category, selectedId) : null;

        var dcXpSvc = DCCosmetics.getInstance().getDcXpService();
        int playerClearance = dcXpSvc != null ? dcXpSvc.getLevel(player) : 1;

        if (selectedDrop != null && playerClearance >= selectedDrop.getMinClearanceLevel()) {
            double ratio = (double) totalCategoryXp / selectedDrop.getGoalXp();
            if (ratio >= 1.0) {
                grantDrop(player, selectedDrop, true);
                int remainingXp = totalCategoryXp - selectedDrop.getGoalXp();
                setCategoryXp(uuid, category, Math.max(0, remainingXp));
                return;
            }
            if (selectedDrop.isSoftPityEnabled() && ratio >= 0.80) {
                long now = System.currentTimeMillis();
                long last = lastTensionBarMs.getOrDefault(uuid, 0L);
                if (now - last > 8000L) {
                    lastTensionBarMs.put(uuid, now);
                    int pct = Math.min(99, (int) Math.round(ratio * 100.0));
                    String bar = ColorUtil.colorize("&#D946EFTimeline Convergence: " + pct + "% — Soft-Pity Surge Active");
                    player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(bar));
                }
            }
        }

        double sourceMult = 1.0 + (sourceBoostPct / 100.0);
        double luckMult = 1.0 + (getPlayerConvergenceLuckPct(player) / 100.0);

        for (RngModel.Drop drop : drops) {
            if (playerClearance < drop.getMinClearanceLevel()) continue;

            boolean isSelected = selectedDrop != null && selectedDrop.getDropId().equalsIgnoreCase(drop.getDropId());
            int goalXp = drop.getGoalXp();
            double meterMult = isSelected ? computeSelectedMultiplier(drop, totalCategoryXp) : 1.0;

            double finalChance = drop.getBaseChancePct() * sourceMult * meterMult * luckMult;
            double roll = ThreadLocalRandom.current().nextDouble(0.00001, 100.00001);
            if (roll <= finalChance) {
                grantDrop(player, drop, false);
                if (isSelected) {
                    int remainingXp = getCategoryXp(uuid, category) - goalXp;
                    setCategoryXp(uuid, category, Math.max(0, remainingXp));
                }
                return;
            }
        }
    }

    private void grantDrop(Player player, RngModel.Drop drop, boolean guaranteed) {
        fulfillDropReward(player, drop);

        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.4f);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);

        String prefix = ColorUtil.colorize(
                "&7&l<&#FBBF24E&#F5B31Fv&#F0A71Ae&#EA9B15n&#E48F10t&#DF830Bs&7&l> ");
        String label = guaranteed ? "&#D946EFGuaranteed Convergence" : "&#38BDF8RNG Jackpot";
        String msg = prefix + ColorUtil.colorize("&#FFFFFF" + player.getName()
                + " &#FDE047triggered " + label + "&#FDE047: " + drop.getDisplayName() + "&#FDE047!");
        Bukkit.broadcastMessage(msg);

        var dcXp = DCCosmetics.getInstance().getDcXpService();
        if (dcXp != null) {
            dcXp.updateHighWatermark(player, "rng_jackpot_" + drop.getDropId(), 1, 50, "RNG Discovery: " + drop.getDropId());
            dcXp.incrementFeatCounter(player, "rng_total_drops", 1, DROP_MILESTONES, 40, "RNG Convergence Drop");
        }
    }

    private void fulfillDropReward(Player player, RngModel.Drop drop) {
        String rType = drop.getRewardType() != null ? drop.getRewardType().toUpperCase(Locale.ROOT) : "COMMAND";
        String rId = drop.getRewardId() != null ? drop.getRewardId().trim() : "";
        int amt = Math.max(1, drop.getRewardAmount());

        switch (rType) {
            case "DCE_ITEM" -> {
                var itemMod = DCCosmetics.getInstance().getItemModule();
                String resolvedId = ("casino_vip_pass".equalsIgnoreCase(rId) && player.hasPermission("dragoncote.casino.vip"))
                        ? "infusion_catalyst" : rId;
                int resolvedAmt = ("casino_vip_pass".equalsIgnoreCase(rId) && !resolvedId.equalsIgnoreCase(rId)) ? 2 : amt;
                ItemStack stack = (itemMod != null && itemMod.getItemRegistry() != null && !resolvedId.isEmpty())
                        ? itemMod.getItemRegistry().createItemStack(resolvedId, resolvedAmt) : null;
                if (stack != null) {
                    giveOrDrop(player, stack);
                    if (!resolvedId.equalsIgnoreCase(rId)) {
                        DCMessage.sendInfo(player, "Already hold VIP Casino clearance — converted duplicate pass into &#FFFFFF2x Infusion Catalyst&#BAE6FD!");
                    }
                    return;
                }
            }
            case "SCROLL" -> {
                var itemMod = DCCosmetics.getInstance().getItemModule();
                ItemStack stack = (itemMod != null && itemMod.getScrollRegistry() != null && !rId.isEmpty())
                        ? itemMod.getScrollRegistry().createScrollItem(rId, amt) : null;
                if (stack != null) {
                    giveOrDrop(player, stack);
                    return;
                }
            }
            case "EXECUTABLE_ITEM" -> {
                ItemStack stack = !rId.isEmpty() ? ExecutableItemsHook.buildExecutableItem(rId, amt) : null;
                if (stack != null) {
                    giveOrDrop(player, stack);
                    return;
                }
            }
            case "PERMISSION" -> {
                if (!rId.isEmpty()) {
                    if (player.hasPermission(rId)) {
                        addCategoryXp(player.getUniqueId(), drop.getCategoryId(), 2500);
                        DCMessage.sendInfo(player, "You already own unlock &#FFFFFF" + rId
                                + " &#BAE6FD— converted duplicate into &#34D399+2,500 RNG XP&#BAE6FD!");
                        return;
                    }
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp user " + player.getName() + " permission set " + rId + " true");
                    player.recalculatePermissions();
                }
            }
            default -> {}
        }

        if (drop.getCommand() != null && !drop.getCommand().isBlank()) {
            String cmd = drop.getCommand().replace("%player%", player.getName());
            for (String sub : cmd.split(";")) {
                if (!sub.trim().isEmpty()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), sub.trim());
                }
            }
        }
    }

    private void giveOrDrop(Player player, ItemStack stack) {
        Map<Integer, ItemStack> left = player.getInventory().addItem(stack);
        for (ItemStack extra : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), extra);
        }
    }

    public String getPlaceholder(Player player, String category) {
        UUID u = player.getUniqueId();
        int catXp = getCategoryXp(u, category);
        String sel = getSelectedDrop(u, category);
        if (sel == null || sel.equalsIgnoreCase("none")) {
            return String.format(Locale.US, "%,d XP (No Target)", catXp);
        }
        RngModel.Drop d = getDrop(category, sel);
        if (d == null) return String.format(Locale.US, "%,d XP", catXp);

        int goal = d.getGoalXp();
        int pct = Math.min(100, (int) Math.round(((double) catXp / goal) * 100));
        return String.format(Locale.US, "%,d/%,d (%d%%)", catXp, goal, pct);
    }
}
