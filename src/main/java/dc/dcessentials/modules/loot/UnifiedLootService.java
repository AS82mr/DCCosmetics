package dc.dcessentials.modules.loot;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.hook.ExecutableItemsHook;
import dc.dcessentials.modules.npc.MemoryShardService;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Phase 6 Centralized Loot Pool Coordinator & Anti-Duplication Dispatcher.
 * Synchronizes weighted rewards across The Emperor, Imperial Sentinels,
 * PhoenixCrates bonuses, DragonPass caches, DCNPC stages, and RNG/Pity.
 */
public class UnifiedLootService {

    public enum EntryType {
        DCE_ITEM,
        SCROLL,
        EXECUTABLE_ITEM,
        MEMORY_SHARD,
        KEY,
        COMMAND
    }

    public record LootEntry(
            String id,
            String displayName,
            EntryType type,
            String rewardId,
            int minAmount,
            int maxAmount,
            double weight,
            boolean broadcast,
            String command
    ) {}

    public static class LootPool {
        private final String id;
        private final double triggerChancePct;
        private final List<LootEntry> entries = new ArrayList<>();

        public LootPool(String id, double triggerChancePct) {
            this.id = id;
            this.triggerChancePct = Math.max(0.0, Math.min(100.0, triggerChancePct));
        }

        public String getId() { return id; }
        public double getTriggerChancePct() { return triggerChancePct; }
        public List<LootEntry> getEntries() { return entries; }
    }

    private final DCCosmetics plugin;
    private final Map<String, LootPool> pools = new LinkedHashMap<>();
    private final Map<UUID, Long> emperorLootCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> sentinelCooldown = new ConcurrentHashMap<>();

    public UnifiedLootService(DCCosmetics plugin) {
        this.plugin = plugin;
    }

    public void start() {
        reload();
    }

    public void reload() {
        pools.clear();
        File file = dc.dcessentials.core.util.PluginPaths.resolveConfigFile(
                plugin.getDataFolder(),
                dc.dcessentials.core.util.PluginPaths.DIR_DROPS,
                "loot_pools.yml");
        if (!file.exists()) {
            seedDefaultPools(file);
        }
        loadFromYaml(file);
        if (pools.isEmpty()) {
            seedDefaultPools(file);
            loadFromYaml(file);
        }
        plugin.getLogger().info("[UnifiedLoot] Loaded " + pools.size() + " centralized loot pools.");
    }

    public Map<String, LootPool> getPools() {
        return Collections.unmodifiableMap(pools);
    }

    public @Nullable LootPool getPool(String id) {
        if (id == null) return null;
        return pools.get(id.toLowerCase(Locale.ROOT));
    }

    // -------------------------------------------------------------------------
    // Emperor & Imperial Sentinel Boss Integration
    // -------------------------------------------------------------------------

    public void rewardEmperorFighters(Collection<Player> participants) {
        if (participants == null || participants.isEmpty()) return;
        long now = System.currentTimeMillis();

        for (Player fighter : participants) {
            if (fighter == null || !fighter.isOnline()) continue;
            UUID uid = fighter.getUniqueId();
            Long last = emperorLootCooldown.get(uid);
            if (last != null && (now - last) < 45_000L) {
                continue;
            }
            emperorLootCooldown.put(uid, now);

            // Guaranteed Sovereign Victory Trophy Bundle
            giveDceItem(fighter, "sovereign_seal_fragment", ThreadLocalRandom.current().nextInt(1, 3));
            giveDceItem(fighter, "tesseract_cube", 2);

            var dcXp = plugin.getDcXpService();
            if (dcXp != null) {
                dcXp.incrementFeatCounter(fighter, "emperor_victories", 1, new int[]{1, 3, 5, 10, 25}, 120, "Sovereign Vanquished");
            }

            // Weighted Emperor Bonus Drop
            LootEntry bonus = rollPool("emperor_boss", fighter, true);
            if (bonus != null) {
                DCMessage.sendEvent(fighter, "Emperor Spoils: &#FFFFFF" + bonus.displayName()
                        + " &#FDE047+ &#FFFFFFSovereign Seal Fragment &#FDE047!");
            }
        }
    }

    public void rollSentinelDrop(@Nullable Player killer) {
        if (killer == null || !killer.isOnline()) return;
        long now = System.currentTimeMillis();
        Long last = sentinelCooldown.get(killer.getUniqueId());
        if (last != null && (now - last) < 1200L) return;
        sentinelCooldown.put(killer.getUniqueId(), now);

        LootEntry drop = rollPool("imperial_sentinel", killer, false);
        if (drop != null) {
            DCMessage.sendGeneral(killer, "Sentinel Drop: &#FFFFFF" + drop.displayName() + "&#0CBF93!");
        }
    }

    // -------------------------------------------------------------------------
    // Weighted Roll & Anti-Dupe Fulfillment
    // -------------------------------------------------------------------------

    public @Nullable LootEntry rollPool(String poolId, Player target, boolean announce) {
        if (target == null || !target.isOnline()) return null;
        LootPool pool = getPool(poolId);
        if (pool == null || pool.getEntries().isEmpty()) return null;

        if (pool.getTriggerChancePct() < 100.0) {
            double gate = ThreadLocalRandom.current().nextDouble(100.0);
            if (gate > pool.getTriggerChancePct()) {
                return null;
            }
        }

        double totalWeight = 0.0;
        for (LootEntry e : pool.getEntries()) {
            totalWeight += Math.max(0.0, e.weight());
        }
        if (totalWeight <= 0.0) return null;

        double r = ThreadLocalRandom.current().nextDouble(totalWeight);
        double acc = 0.0;
        LootEntry picked = pool.getEntries().get(pool.getEntries().size() - 1);
        for (LootEntry e : pool.getEntries()) {
            acc += Math.max(0.0, e.weight());
            if (r <= acc) {
                picked = e;
                break;
            }
        }

        fulfillEntry(target, picked, announce);
        return picked;
    }

    public void fulfillEntry(Player target, LootEntry entry, boolean announce) {
        if (target == null || entry == null) return;
        int qty = (entry.maxAmount() > entry.minAmount())
                ? ThreadLocalRandom.current().nextInt(entry.minAmount(), entry.maxAmount() + 1)
                : Math.max(1, entry.minAmount());

        String resolvedDisplay = entry.displayName();
        switch (entry.type()) {
            case MEMORY_SHARD -> {
                String out = grantAntiDupeMemoryShard(target, entry.rewardId());
                if (out != null) {
                    resolvedDisplay = out;
                }
            }
            case DCE_ITEM -> {
                // Anti-dupe: convert duplicate lifetime VIP pass into Forge catalysts
                if ("casino_vip_pass".equalsIgnoreCase(entry.rewardId())
                        && target.hasPermission("dragoncote.casino.vip")) {
                    giveDceItem(target, "infusion_catalyst", 2);
                    DCMessage.sendInfo(target, "Already hold VIP Casino clearance — converted duplicate pass into &#FFFFFF2x Infusion Catalyst&#BAE6FD!");
                    return;
                }
                if (!giveDceItem(target, entry.rewardId(), qty)) {
                    ItemModule mod = plugin.getItemModule();
                    ItemStack scroll = (mod != null && mod.getScrollRegistry() != null)
                            ? mod.getScrollRegistry().createScrollItem(entry.rewardId(), qty) : null;
                    if (scroll != null) giveOrDrop(target, scroll);
                }
            }
            case SCROLL -> {
                ItemModule mod = plugin.getItemModule();
                ItemStack stack = (mod != null && mod.getScrollRegistry() != null)
                        ? mod.getScrollRegistry().createScrollItem(entry.rewardId(), qty)
                        : null;
                if (stack != null) {
                    giveOrDrop(target, stack);
                } else {
                    giveDceItem(target, entry.rewardId(), qty);
                }
            }
            case EXECUTABLE_ITEM -> {
                ItemStack stack = ExecutableItemsHook.buildExecutableItem(entry.rewardId(), qty);
                if (stack != null) {
                    giveOrDrop(target, stack);
                }
            }
            case KEY -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "pcrate giveKey " + entry.rewardId() + " " + target.getName() + " " + qty);
            case COMMAND -> {
                if (entry.command() != null && !entry.command().isBlank()) {
                    String cmd = entry.command()
                            .replace("%player%", target.getName())
                            .replace("%amount%", String.valueOf(qty));
                    for (String sub : cmd.split(";")) {
                        if (!sub.trim().isEmpty()) {
                            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), sub.trim());
                        }
                    }
                }
            }
        }

        target.playSound(target.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.35f);
        if (announce && entry.broadcast()) {
            String msg = ColorUtil.colorize(DCMessage.PREFIX_EVENTS + "&#FFFFFF" + target.getName()
                    + " &#FDE047claimed &#FFFFFF" + qty + "x " + resolvedDisplay + "&#FDE047!");
            Bukkit.broadcastMessage(msg);
        }
    }

    private @Nullable String grantAntiDupeMemoryShard(Player player, String preferredId) {
        var eng = plugin.getNpcDialogueEngine();
        MemoryShardService svc = eng != null ? eng.getMemoryShardService() : null;
        if (svc == null) {
            giveDceItem(player, "chrono_ember", 2);
            return "2x Chrono Ember";
        }

        List<MemoryShardService.MemoryShard> locked = new ArrayList<>();
        for (MemoryShardService.MemoryShard s : svc.getAllShards()) {
            if (!eng.isMemoryUnlocked(player, s.id()) && !playerAlreadyCarriesShard(player, s.id())) {
                locked.add(s);
            }
        }

        MemoryShardService.MemoryShard chosen = null;
        if (preferredId != null && !preferredId.isBlank() && !"random".equalsIgnoreCase(preferredId)) {
            MemoryShardService.MemoryShard pref = svc.getShard(preferredId);
            if (pref != null && !eng.isMemoryUnlocked(player, pref.id()) && !playerAlreadyCarriesShard(player, pref.id())) {
                chosen = pref;
            }
        }
        if (chosen == null && !locked.isEmpty()) {
            chosen = locked.get(ThreadLocalRandom.current().nextInt(locked.size()));
        }

        if (chosen == null) {
            // Player owns all 8/8 shards: convert cleanly into Forge + Convergence progression
            giveDceItem(player, "chrono_ember", 2);
            if (plugin.getRngManager() != null) {
                plugin.getRngManager().addCategoryXp(player.getUniqueId(), "lowercity", 1500);
            }
            DCMessage.sendInfo(player, "Memory Archive 8/8 complete — converted shard into &#FFFFFF2x Chrono Ember &#BAE6FD+ &#D946EF1,500 RNG XP&#BAE6FD!");
            return "2x Chrono Ember";
        }

        ItemStack shardStack = svc.createShardItem(chosen.id());
        if (shardStack != null) {
            giveOrDrop(player, shardStack);
            return chosen.title();
        }
        return null;
    }

    private boolean playerAlreadyCarriesShard(Player player, String shardId) {
        for (ItemStack st : player.getInventory().getContents()) {
            if (st == null || st.getType().isAir() || !st.hasItemMeta()) continue;
            var pdc = st.getItemMeta().getPersistentDataContainer();
            String held = pdc.get(MemoryShardService.MEMORY_SHARD_KEY, org.bukkit.persistence.PersistentDataType.STRING);
            if (shardId.equalsIgnoreCase(held)) return true;
        }
        return false;
    }

    private boolean giveDceItem(Player player, String id, int qty) {
        ItemModule mod = plugin.getItemModule();
        if (mod == null || mod.getItemRegistry() == null) return false;
        ItemStack stack = mod.getItemRegistry().createItemStack(id, Math.max(1, qty));
        if (stack != null) {
            giveOrDrop(player, stack);
            return true;
        }
        return false;
    }

    private void giveOrDrop(Player player, ItemStack stack) {
        Map<Integer, ItemStack> left = player.getInventory().addItem(stack);
        for (ItemStack extra : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), extra);
        }
    }

    // -------------------------------------------------------------------------
    // YAML Configuration & Seed Pools
    // -------------------------------------------------------------------------

    private void loadFromYaml(File file) {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection poolsSec = cfg.getConfigurationSection("pools");
        if (poolsSec == null) return;

        for (String poolId : poolsSec.getKeys(false)) {
            ConfigurationSection ps = poolsSec.getConfigurationSection(poolId);
            if (ps == null) continue;
            double chance = ps.getDouble("trigger_chance_pct", 100.0);
            LootPool pool = new LootPool(poolId.toLowerCase(Locale.ROOT), chance);

            ConfigurationSection entriesSec = ps.getConfigurationSection("entries");
            if (entriesSec != null) {
                for (String eId : entriesSec.getKeys(false)) {
                    ConfigurationSection es = entriesSec.getConfigurationSection(eId);
                    if (es == null) continue;
                    EntryType type = EntryType.DCE_ITEM;
                    try {
                        type = EntryType.valueOf(es.getString("type", "DCE_ITEM").toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ignored) {}

                    pool.getEntries().add(new LootEntry(
                            eId,
                            es.getString("display_name", eId),
                            type,
                            es.getString("reward_id", ""),
                            Math.max(1, es.getInt("min_amount", 1)),
                            Math.max(1, es.getInt("max_amount", 1)),
                            Math.max(0.0, es.getDouble("weight", 10.0)),
                            es.getBoolean("broadcast", false),
                            es.getString("command", "")
                    ));
                }
            }
            pools.put(pool.getId(), pool);
        }
    }

    private void seedDefaultPools(File file) {
        file.getParentFile().mkdirs();
        YamlConfiguration cfg = new YamlConfiguration();

        // 1. Emperor (helly) Boss Drop Pool
        cfg.set("pools.emperor_boss.trigger_chance_pct", 100.0);
        addSeed(cfg, "emperor_boss", "void_alloy", "Void-Tempered Alloy", "DCE_ITEM", "void_tempered_alloy", 1, 2, 28.0, false, "");
        addSeed(cfg, "emperor_boss", "infusion_catalyst", "Infusion Catalyst", "DCE_ITEM", "infusion_catalyst", 1, 1, 22.0, false, "");
        addSeed(cfg, "emperor_boss", "memory_shard", "Corvus Memory Shard", "MEMORY_SHARD", "random", 1, 1, 18.0, false, "");
        addSeed(cfg, "emperor_boss", "slayer_rare", "Emperor Slayer Scroll (+15%)", "SCROLL", "slayer_rare", 1, 1, 12.0, false, "");
        addSeed(cfg, "emperor_boss", "slayer_epic", "Emperor Slayer Scroll (+20%)", "SCROLL", "slayer_epic", 1, 1, 8.0, false, "");
        addSeed(cfg, "emperor_boss", "chrono_slip", "Chrono-Slip Scroll (Mace)", "SCROLL", "chrono_slip", 1, 1, 6.0, false, "");
        addSeed(cfg, "emperor_boss", "stasis_core", "Temporal Stasis Core", "SCROLL", "stasis_core", 1, 1, 5.0, false, "");
        addSeed(cfg, "emperor_boss", "sovereign_cloak", "&#FFAA00Sovereign Shadow Cloak", "DCE_ITEM", "sovereign_cloak", 1, 1, 3.0, true, "");
        addSeed(cfg, "emperor_boss", "sovereign_gloves", "&#FFAA00Sovereign War Gloves", "DCE_ITEM", "sovereign_gloves", 1, 1, 3.0, true, "");
        addSeed(cfg, "emperor_boss", "sovereign_amulet", "&#FFAA00Sovereign Blood Amulet", "DCE_ITEM", "sovereign_amulet", 1, 1, 2.5, true, "");
        addSeed(cfg, "emperor_boss", "void_sovereign_blade", "&#FFAA00Void Sovereign Greatsword", "DCE_ITEM", "void_sovereign_blade", 1, 1, 2.0, true, "");
        addSeed(cfg, "emperor_boss", "astral_tesseract", "&#FF5555Astral Tesseract Matrix", "DCE_ITEM", "astral_tesseract", 1, 1, 0.6, true, "");

        // 2. Imperial Sentinel / Defender / Enforcer Pool (22% chance on kill)
        cfg.set("pools.imperial_sentinel.trigger_chance_pct", 22.0);
        addSeed(cfg, "imperial_sentinel", "tesseract_cube", "Tesseract Energy Cube", "DCE_ITEM", "tesseract_cube", 1, 1, 45.0, false, "");
        addSeed(cfg, "imperial_sentinel", "chrono_ember", "Chrono Ember", "DCE_ITEM", "chrono_ember", 1, 1, 35.0, false, "");
        addSeed(cfg, "imperial_sentinel", "sovereign_seal_fragment", "Sovereign Seal Fragment", "DCE_ITEM", "sovereign_seal_fragment", 1, 1, 15.0, false, "");
        addSeed(cfg, "imperial_sentinel", "infusion_catalyst", "Infusion Catalyst", "DCE_ITEM", "infusion_catalyst", 1, 1, 5.0, false, "");

        // 3. BattlePass & Crate Bonus Pools
        cfg.set("pools.battlepass_cache.trigger_chance_pct", 100.0);
        addSeed(cfg, "battlepass_cache", "tesseract_cube", "Tesseract Energy Cube", "DCE_ITEM", "tesseract_cube", 2, 3, 35.0, false, "");
        addSeed(cfg, "battlepass_cache", "chrono_ember", "Chrono Ember", "DCE_ITEM", "chrono_ember", 2, 3, 30.0, false, "");
        addSeed(cfg, "battlepass_cache", "infusion_catalyst", "Infusion Catalyst", "DCE_ITEM", "infusion_catalyst", 1, 1, 15.0, false, "");
        addSeed(cfg, "battlepass_cache", "sovereign_seal_fragment", "Sovereign Seal Fragment", "DCE_ITEM", "sovereign_seal_fragment", 1, 1, 12.0, false, "");
        addSeed(cfg, "battlepass_cache", "memory_shard", "Corvus Memory Shard", "MEMORY_SHARD", "random", 1, 1, 8.0, false, "");

        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("[UnifiedLoot] Failed to write loot_pools.yml: " + e.getMessage());
        }
    }

    private void addSeed(YamlConfiguration cfg, String pool, String id, String display, String type,
                         String rewardId, int minAmt, int maxAmt, double weight, boolean broadcast, String cmd) {
        String base = "pools." + pool + ".entries." + id + ".";
        cfg.set(base + "display_name", display);
        cfg.set(base + "type", type);
        cfg.set(base + "reward_id", rewardId);
        cfg.set(base + "min_amount", minAmt);
        cfg.set(base + "max_amount", maxAmt);
        cfg.set(base + "weight", weight);
        cfg.set(base + "broadcast", broadcast);
        if (cmd != null && !cmd.isEmpty()) cfg.set(base + "command", cmd);
    }
}
