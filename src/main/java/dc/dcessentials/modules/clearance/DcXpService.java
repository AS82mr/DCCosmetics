package dc.dcessentials.modules.clearance;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.database.DatabaseManager;
import dc.dcessentials.core.util.AdaptHook;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.guilds.GuildsHook;
import dc.dcessentials.modules.pets.PetManager;
import dc.dcessentials.modules.pets.model.PlayerPetData;
import dc.dcessentials.modules.teleportation.KeystoneDetector;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unified Operative Clearance Engine (Lv 1-500+).
 * Enforces strictly monotonic high-watermarks stored per UUID in SQLite/MySQL
 * so skill resets, guild disband loops, or seasonal DragonPass resets never yield duplicate XP.
 */
public class DcXpService implements Listener, CommandExecutor, TabCompleter {

    public static final int MAX_STAT_SCALING_LEVEL = 500;

    public static final class FeatProgress {
        private int bestValue;
        private int xpGranted;

        public FeatProgress(int bestValue, int xpGranted) {
            this.bestValue = bestValue;
            this.xpGranted = xpGranted;
        }

        public int getBestValue() { return bestValue; }
        public void setBestValue(int bestValue) { this.bestValue = bestValue; }
        public int getXpGranted() { return xpGranted; }
        public void setXpGranted(int xpGranted) { this.xpGranted = xpGranted; }
    }

    public static final class PlayerClearanceState {
        private int totalDcXp;
        private int level = 1;
        private int highestRewardedLevel = 1;
        private boolean loaded = false;
        private final Map<String, FeatProgress> feats = new ConcurrentHashMap<>();

        public int getTotalDcXp() { return totalDcXp; }
        public void setTotalDcXp(int totalDcXp) { this.totalDcXp = Math.max(0, totalDcXp); }
        public int getLevel() { return level; }
        public void setLevel(int level) { this.level = Math.max(1, level); }
        public int getHighestRewardedLevel() { return highestRewardedLevel; }
        public void setHighestRewardedLevel(int highestRewardedLevel) { this.highestRewardedLevel = Math.max(1, highestRewardedLevel); }
        public boolean isLoaded() { return loaded; }
        public void setLoaded(boolean loaded) { this.loaded = loaded; }
        public Map<String, FeatProgress> getFeats() { return feats; }
    }

    private final DCCosmetics plugin;
    private final NamespacedKey maxHpModifierKey;
    private final Map<UUID, PlayerClearanceState> states = new ConcurrentHashMap<>();
    private BukkitTask auditTask;

    private static final int[] DEFAULT_MILESTONES = {1, 5, 10, 25, 50, 100, 250, 500, 1000, 2500, 5000};

    public DcXpService(DCCosmetics plugin) {
        this.plugin = plugin;
        this.maxHpModifierKey = new NamespacedKey(plugin, "dce_clearance_hp");
    }

    public void start() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            loadPlayer(p);
        }
        this.auditTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                syncPlayerWatermarks(p, false);
            }
        }, 100L, 100L);
    }

    public void shutdown() {
        if (auditTask != null) {
            auditTask.cancel();
            auditTask = null;
        }
        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null) {
            for (Map.Entry<UUID, PlayerClearanceState> e : states.entrySet()) {
                if (e.getValue().isLoaded()) {
                    db.saveClearancePlayer(e.getKey(), e.getValue().getTotalDcXp(),
                            e.getValue().getLevel(), e.getValue().getHighestRewardedLevel());
                }
            }
        }
        states.clear();
    }

    public PlayerClearanceState getState(UUID uuid) {
        return states.computeIfAbsent(uuid, k -> new PlayerClearanceState());
    }

    public void loadPlayer(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        PlayerClearanceState state = getState(uuid);
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null) {
            state.setLoaded(true);
            return;
        }
        db.loadClearancePlayer(uuid, (base, loadedFeats) -> {
            state.setTotalDcXp(base[0]);
            state.setLevel(Math.max(1, ClearanceBracket.computeLevelFromTotalXp(base[0])));
            state.setHighestRewardedLevel(Math.max(state.getLevel(), base[2]));
            for (Map.Entry<String, int[]> e : loadedFeats.entrySet()) {
                int[] arr = e.getValue();
                state.getFeats().put(e.getKey(), new FeatProgress(arr[0], arr[1]));
            }
            state.setLoaded(true);
            if (player.isOnline()) {
                syncPlayerWatermarks(player, true);
                applyClearanceAttributes(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                loadPlayer(p);
            }
        }, 40L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        PlayerClearanceState st = states.remove(uuid);
        if (st != null && st.isLoaded() && plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveClearancePlayer(uuid, st.getTotalDcXp(),
                    st.getLevel(), st.getHighestRewardedLevel());
        }
    }

    /**
     * Grants XP only if `currentValue` exceeds the persisted lifetime `best_value` on this player UUID.
     */
    public int updateHighWatermark(Player player, String featKey, int currentValue, int xpPerUnit, String reasonLabel) {
        if (player == null || !player.isOnline() || featKey == null || xpPerUnit <= 0) return 0;
        PlayerClearanceState state = getState(player.getUniqueId());
        if (!state.isLoaded()) return 0;

        FeatProgress fp = state.getFeats().computeIfAbsent(featKey, k -> new FeatProgress(0, 0));
        if (currentValue <= fp.getBestValue()) return 0;

        int deltaUnits = currentValue - fp.getBestValue();
        int deltaXp = deltaUnits * xpPerUnit;
        fp.setBestValue(currentValue);
        fp.setXpGranted(fp.getXpGranted() + deltaXp);

        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveProgressionFeat(
                    player.getUniqueId(), featKey, fp.getBestValue(), fp.getXpGranted());
        }

        grantRawDcXp(player, deltaXp, reasonLabel);
        return deltaXp;
    }

    /**
     * Increments a monotonic lifetime action counter and rewards one-time milestone XP when thresholds are crossed.
     */
    public int incrementFeatCounter(Player player, String featKey, int delta, int[] thresholds, int xpPerMilestone, String reasonLabel) {
        if (player == null || !player.isOnline() || featKey == null || delta <= 0) return 0;
        PlayerClearanceState state = getState(player.getUniqueId());
        if (!state.isLoaded()) return 0;

        FeatProgress fp = state.getFeats().computeIfAbsent(featKey, k -> new FeatProgress(0, 0));
        int prevVal = fp.getBestValue();
        int nextVal = prevVal + delta;
        fp.setBestValue(nextVal);

        int[] table = (thresholds != null && thresholds.length > 0) ? thresholds : DEFAULT_MILESTONES;
        int newlyReached = 0;
        for (int t : table) {
            if (prevVal < t && nextVal >= t) {
                newlyReached++;
            }
        }
        int xpToGrant = newlyReached * xpPerMilestone;
        if (xpToGrant > 0) {
            fp.setXpGranted(fp.getXpGranted() + xpToGrant);
            grantRawDcXp(player, xpToGrant, reasonLabel);
        }
        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveProgressionFeat(
                    player.getUniqueId(), featKey, fp.getBestValue(), fp.getXpGranted());
        }
        return xpToGrant;
    }

    /**
     * Directly adds raw DC XP (e.g., admin grant or verified boss/event reward).
     */
    public void grantRawDcXp(Player player, int amount, String sourceLabel) {
        if (player == null || amount <= 0) return;
        PlayerClearanceState state = getState(player.getUniqueId());
        int prevLevel = state.getLevel();
        int nextTotal = state.getTotalDcXp() + amount;
        state.setTotalDcXp(nextTotal);

        int nextLevel = ClearanceBracket.computeLevelFromTotalXp(nextTotal);
        state.setLevel(nextLevel);

        if (nextLevel > prevLevel) {
            handleLevelUp(player, state, prevLevel, nextLevel);
        }

        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveClearancePlayer(
                    player.getUniqueId(), state.getTotalDcXp(), state.getLevel(), state.getHighestRewardedLevel());
        }
    }

    public void setLevelAdmin(Player target, int targetLevel) {
        if (target == null) return;
        int lvl = Math.max(1, targetLevel);
        int totalXp = ClearanceBracket.getTotalXpForLevel(lvl);
        PlayerClearanceState state = getState(target.getUniqueId());
        state.setLoaded(true);
        state.setTotalDcXp(totalXp);
        state.setLevel(lvl);
        state.setHighestRewardedLevel(Math.max(state.getHighestRewardedLevel(), lvl));

        applyClearanceAttributes(target);
        if (plugin.getItemModule() != null && plugin.getItemModule().getStatAggregator() != null) {
            plugin.getItemModule().getStatAggregator().invalidate(target);
        }
        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveClearancePlayer(
                    target.getUniqueId(), totalXp, lvl, state.getHighestRewardedLevel());
        }
    }

    private void handleLevelUp(Player player, PlayerClearanceState state, int oldLvl, int newLvl) {
        ClearanceBracket oldB = ClearanceBracket.fromLevel(oldLvl);
        ClearanceBracket newB = ClearanceBracket.fromLevel(newLvl);

        applyClearanceAttributes(player);
        if (plugin.getItemModule() != null && plugin.getItemModule().getStatAggregator() != null) {
            plugin.getItemModule().getStatAggregator().invalidate(player);
        }

        // Check Lv 50 / 100 / 150... major vault milestones without ever double-rewarding
        int highestRewarded = state.getHighestRewardedLevel();
        if (newLvl > highestRewarded) {
            for (int m = ((highestRewarded / 50) + 1) * 50; m <= newLvl; m += 50) {
                if (m <= 0) continue;
                var vs = plugin.getVaultService();
                if (vs != null) {
                    vs.grantNextVault(Bukkit.getConsoleSender(), player, true);
                }
            }
            state.setHighestRewardedLevel(newLvl);
        }

        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.85f, 1.25f);
        String msg = "Clearance Level Up! " + oldB.getColor() + "Lv." + oldLvl
                + " &#0CBF93→ " + newB.getColor() + "Lv." + newLvl
                + " &8(" + newB.getFormattedTag(newLvl) + "&8)";
        DCMessage.sendGeneral(player, msg);

        if (oldB != newB) {
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.15f);
            Bukkit.broadcastMessage(DCMessage.broadcast("&#FFFFFF" + player.getName()
                    + " &#F3E8FFunlocked new Clearance Tier: "
                    + newB.getFormattedTag(newLvl) + " &#F3E8FF(Lv." + newLvl + ")!"));
        }
    }

    /**
     * Audits live game systems against persisted high-watermarks cleanly without any infinite-loop exploit vector.
     */
    public void syncPlayerWatermarks(Player player, boolean silent) {
        if (player == null || !player.isOnline()) return;
        PlayerClearanceState state = getState(player.getUniqueId());
        if (!state.isLoaded()) return;

        // 1. Skills Pillar (High-watermarked per UUID; resets grant 0 XP)
        int totalSkills = AdaptHook.getTotalSkillLevel(player);
        if (totalSkills > 0) {
            updateHighWatermark(player, "sk_total_skill_level", totalSkills, 4, "Skills Leveling");
        }
        int adaptations = AdaptHook.getUnlockedAdaptationCount(player);
        if (adaptations > 0) {
            updateHighWatermark(player, "sk_unlocked_adaptations", adaptations, 8, "Abilities Unlocked");
        }

        // 2. Companions Pillar
        PetManager petMgr = plugin.getPetManager();
        if (petMgr != null) {
            PlayerPetData pData = petMgr.getData(player.getUniqueId());
            if (pData != null) {
                int ownedCount = pData.getOwnedPets().size();
                if (ownedCount > 0) {
                    updateHighWatermark(player, "pet_owned_count", ownedCount, 30, "Companions Unlocked");
                }
                int levelSum = 0;
                for (PlayerPetData.OwnedPetEntry e : pData.getOwnedPets().values()) {
                    levelSum += e.getLevel();
                }
                if (levelSum > 0) {
                    updateHighWatermark(player, "pet_total_levels", levelSum, 2, "Companion Training");
                }
            }
        }

        // 3. Storyline Pillar
        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null) {
            int qIdx = Math.max(0, db.getQuestIndex(player.getUniqueId()) - 1);
            if (qIdx > 0) {
                updateHighWatermark(player, "story_quest_stage", qIdx, 40, "Storyline Progress");
            }
        }

        // 4. Temporal & Storage Vaults Pillar
        var vs = plugin.getVaultService();
        if (vs != null) {
            int unlockedVaults = vs.getUnlockedVaultCount(player);
            if (unlockedVaults > 1) {
                updateHighWatermark(player, "temp_vaults_unlocked", unlockedVaults - 1, 15, "Storage Vault Expansion");
            }
        }
        var tpMgr = plugin.getTeleportationManager();
        if (tpMgr != null) {
            KeystoneProfile kp = tpMgr.getProfile(player);
            if (kp != null && kp.getTier() != null && kp.getTier() != KeystoneTier.NONE) {
                int tierOrdinal = switch (kp.getTier()) {
                    case RARE -> 1;
                    case EPIC -> 2;
                    case LEGENDARY -> 3;
                    default -> 0;
                };
                if (tierOrdinal > 0) {
                    updateHighWatermark(player, "temp_keystone_tier", tierOrdinal, 60, "Keystone Attunement");
                }
            }
            ItemStack equippedKs = tpMgr.getEquippedKeystoneItem(player);
            int sockets = equippedKs != null ? KeystoneDetector.socketedScrolls(equippedKs).size() : 0;
            if (sockets > 0) {
                updateHighWatermark(player, "temp_keystone_sockets", sockets, 25, "Keystone Sockets");
            }
        }

        // 5. Guilds Pillar (Permanent player-locked high-watermark; disband/recreate yields 0 extra XP)
        int gTier = GuildsHook.getPlayerGuildTier(player);
        if (gTier > 0) {
            updateHighWatermark(player, "guild_highest_tier", gTier, 25, "Guild Tier Milestone");
        }

        // 6. Directives Pillar (Seasonal resets grant 0 XP until passing personal lifetime tier record)
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                String bpTier = PlaceholderAPI.setPlaceholders(player, "%battlepass_tier%");
                if (bpTier != null && !bpTier.contains("%battlepass_")) {
                    int parsed = Integer.parseInt(bpTier.trim().replaceAll("[^0-9]", ""));
                    if (parsed > 0) {
                        updateHighWatermark(player, "dir_bp_highest_tier", parsed, 5, "DragonPass Tier");
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    public void applyClearanceAttributes(Player player) {
        if (player == null || !player.isOnline()) return;
        try {
            AttributeInstance maxHp = player.getAttribute(Attribute.MAX_HEALTH);
            if (maxHp != null) {
                maxHp.removeModifier(maxHpModifierKey);
                int eff = getEffectiveLevel(player);
                double hpBonus = Math.round((eff * 0.10) * 10.0) / 10.0;
                if (hpBonus > 0.0) {
                    maxHp.addTransientModifier(new AttributeModifier(
                            maxHpModifierKey, hpBonus, AttributeModifier.Operation.ADD_NUMBER));
                }
            }
        } catch (Throwable ignored) {}
    }

    public int getLevel(Player player) {
        if (player == null) return 1;
        return getState(player.getUniqueId()).getLevel();
    }

    public int getEffectiveLevel(Player player) {
        return Math.min(MAX_STAT_SCALING_LEVEL, getLevel(player));
    }

    public int getTotalDcXp(Player player) {
        if (player == null) return 0;
        return getState(player.getUniqueId()).getTotalDcXp();
    }

    public int getXpIntoCurrentLevel(Player player) {
        if (player == null) return 0;
        PlayerClearanceState st = getState(player.getUniqueId());
        return Math.max(0, st.getTotalDcXp() - ClearanceBracket.getTotalXpForLevel(st.getLevel()));
    }

    public int getXpRequiredForNextLevel(Player player) {
        return ClearanceBracket.getXpRequiredForNextLevel(getLevel(player));
    }

    public double getClearanceWisdomPct(Player player) {
        return getEffectiveLevel(player) * 0.10;
    }

    public double getClearanceLuckPct(Player player) {
        return getEffectiveLevel(player) * 0.20;
    }

    public double getClearanceSurgeBonus(Player player) {
        return (getEffectiveLevel(player) / 10) * 0.25;
    }

    public double getClearanceWardBonus(Player player) {
        return ((getEffectiveLevel(player) + 5) / 10) * 0.25;
    }

    public int getClearanceMaxEnergyBonus(Player player) {
        return (getEffectiveLevel(player) / 25) * 15;
    }

    public double getClearanceCostReductionPct(Player player) {
        return (getEffectiveLevel(player) / 25) * 0.5;
    }

    public double getClearanceMaxHpBonus(Player player) {
        return Math.round((getEffectiveLevel(player) * 0.10) * 10.0) / 10.0;
    }

    public Map<DcXpPillar, Integer> getPillarXpBreakdown(UUID uuid) {
        EnumMap<DcXpPillar, Integer> map = new EnumMap<>(DcXpPillar.class);
        for (DcXpPillar p : DcXpPillar.values()) map.put(p, 0);
        PlayerClearanceState st = states.get(uuid);
        if (st == null) return map;

        for (Map.Entry<String, FeatProgress> e : st.getFeats().entrySet()) {
            String key = e.getKey().toLowerCase(Locale.ROOT);
            for (DcXpPillar p : DcXpPillar.values()) {
                if (key.startsWith(p.getFeatPrefix())) {
                    map.put(p, map.get(p) + e.getValue().getXpGranted());
                    break;
                }
            }
        }
        return map;
    }

    public List<String> getSmartRecommendations(Player player) {
        List<String> tips = new ArrayList<>();
        PlayerClearanceState st = getState(player.getUniqueId());
        var feats = st.getFeats();
        String dcIcon = dc.dcessentials.modules.items.util.FontImageUtil.dcLogoTag();

        int gTier = feats.containsKey("guild_highest_tier") ? feats.get("guild_highest_tier").getBestValue() : 0;
        if (gTier < 1) {
            tips.add("Join or form a Guild (+25 " + dcIcon + " &7XP per Guild Tier watermark)");
        }
        var tpMgr = plugin.getTeleportationManager();
        if (tpMgr != null && tpMgr.getProfile(player).getTier() == KeystoneTier.NONE) {
            tips.add("Attune a Temporal Keystone (+60 " + dcIcon + " &7XP per Keystone tier)");
        }
        int skLvl = AdaptHook.getTotalSkillLevel(player);
        tips.add("Train lowest Skills (Currently Total Lv." + skLvl + " | +4 " + dcIcon + " &7XP per level)");
        int questIdx = plugin.getDatabaseManager() != null ? plugin.getDatabaseManager().getQuestIndex(player.getUniqueId()) : 1;
        if (questIdx <= 25) {
            tips.add("Continue /timeline Storyline Chapter " + questIdx + "/25 (+40 " + dcIcon + " &7XP each)");
        }
        var vs = plugin.getVaultService();
        if (vs != null && !vs.isAtCap(player)) {
            tips.add("Unlock Storage Vaults via Vouchers or Lv.50 milestones (+15 " + dcIcon + " &7XP each)");
        }
        if (tips.size() > 3) {
            return tips.subList(0, 3);
        }
        return tips;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            DCMessage.sendError(sender, "This command can only be executed by players.");
            return true;
        }
        Player target = player;
        if (args.length >= 1) {
            Player lookup = Bukkit.getPlayerExact(args[0]);
            if (lookup == null) {
                DCMessage.sendError(player, "Player '" + args[0] + "' is not online.");
                return true;
            }
            target = lookup;
        }
        syncPlayerWatermarks(target, true);
        dc.dcessentials.modules.clearance.gui.ClearanceGUI.open(player, target);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
            return names;
        }
        return Collections.emptyList();
    }
}
