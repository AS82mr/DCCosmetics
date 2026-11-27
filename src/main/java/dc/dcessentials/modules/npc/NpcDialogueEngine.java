package dc.dcessentials.modules.npc;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.AdaptHook;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcStage;
import dc.dcessentials.modules.npc.model.NpcZone;
import dc.dcessentials.modules.npc.model.StageActionType;
import dc.dcessentials.modules.npc.util.DragoncoteColor;
import dc.dcessentials.modules.teleportation.KeystoneDetector;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Handles character interactions, dialogue rendering, discovery dossiers,
 * track/claim buttons, and questline progression matching the Dragoncote aesthetic.
 */
public class NpcDialogueEngine {

    private final NpcRegistry registry;
    private final NpcZoneManager zoneManager;

    // Interaction cooldown debounce to prevent double execution (ms)
    private final Map<UUID, Long> talkCooldown = new ConcurrentHashMap<>();

    // Player quest timeline indices: player UUID -> current timeline index (1 to N)
    private final Map<UUID, Integer> playerTimeline = new ConcurrentHashMap<>();
    // Player completed stages: "uuid:charId:stage"
    private final Set<String> completedStages = ConcurrentHashMap.newKeySet();
    // Claimed cash / items: "uuid:charId:stage"
    private final Set<String> claimedCash = ConcurrentHashMap.newKeySet();
    private final Set<String> claimedItems = ConcurrentHashMap.newKeySet();
    // Activated stages & live action counters: "uuid:charId:stage"
    private final Set<String> activatedStages = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> stageActionProgress = new ConcurrentHashMap<>();
    // Unlocked sound-first Memory Shards: "uuid:shardId"
    private final Set<String> unlockedMemories = ConcurrentHashMap.newKeySet();
    // Met NPCs for discovery dossier bonus: "uuid:charId"
    private final Set<String> metNpcs = ConcurrentHashMap.newKeySet();

    private final java.io.File questDataFile;
    private final org.bukkit.configuration.file.YamlConfiguration questDataCfg;
    private dc.dcessentials.modules.npc.gui.MissionRewardGUI missionRewardGUI;
    private MemoryShardService memoryShardService;

    public void setMemoryShardService(MemoryShardService memoryShardService) {
        this.memoryShardService = memoryShardService;
    }

    public MemoryShardService getMemoryShardService() {
        return memoryShardService;
    }

    public void setMissionRewardGUI(dc.dcessentials.modules.npc.gui.MissionRewardGUI missionRewardGUI) {
        this.missionRewardGUI = missionRewardGUI;
    }

    public void markCashClaimed(Player player, String charId, int stageNum) {
        claimedCash.add(player.getUniqueId().toString() + ":" + charId.toLowerCase() + ":" + stageNum);
    }

    public void markItemClaimed(Player player, String charId, int stageNum) {
        claimedItems.add(player.getUniqueId().toString() + ":" + charId.toLowerCase() + ":" + stageNum);
    }

    public NpcDialogueEngine(NpcRegistry registry, NpcZoneManager zoneManager) {
        this.registry = registry;
        this.zoneManager = zoneManager;

        java.io.File dataDir = new java.io.File(DCCosmetics.getInstance().getDataFolder(), "data");
        if (!dataDir.exists()) dataDir.mkdirs();
        java.io.File newQuest = new java.io.File(dataDir, "player_quests.yml");
        java.io.File oldQuest = new java.io.File(DCCosmetics.getInstance().getDataFolder(), "player_quest_data.yml");
        if (!newQuest.exists() && oldQuest.exists()) oldQuest.renameTo(newQuest);
        this.questDataFile = newQuest.exists() ? newQuest : (oldQuest.exists() ? oldQuest : newQuest);

        if (!questDataFile.exists()) {
            try { questDataFile.createNewFile(); } catch (Exception ignored) {}
        }
        this.questDataCfg = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(questDataFile);
        this.claimedCash.addAll(questDataCfg.getStringList("claimed_cash"));
        this.claimedItems.addAll(questDataCfg.getStringList("claimed_items"));
        this.completedStages.addAll(questDataCfg.getStringList("completed_stages"));
        this.activatedStages.addAll(questDataCfg.getStringList("activated_stages"));
        this.unlockedMemories.addAll(questDataCfg.getStringList("unlocked_memories"));
        this.metNpcs.addAll(questDataCfg.getStringList("met_npcs"));
        if (questDataCfg.contains("stage_progress")) {
            org.bukkit.configuration.ConfigurationSection pSec = questDataCfg.getConfigurationSection("stage_progress");
            if (pSec != null) {
                for (String k : pSec.getKeys(false)) {
                    stageActionProgress.put(k, pSec.getInt(k, 0));
                }
            }
        }
        if (questDataCfg.contains("timelines")) {
            org.bukkit.configuration.ConfigurationSection sec = questDataCfg.getConfigurationSection("timelines");
            if (sec != null) {
                for (String k : sec.getKeys(false)) {
                    try { playerTimeline.put(UUID.fromString(k), sec.getInt(k)); } catch (Exception ignored) {}
                }
            }
        }
    }

    public synchronized void saveQuestData() {
        final List<String> cashSnap = new ArrayList<>(claimedCash);
        final List<String> itemsSnap = new ArrayList<>(claimedItems);
        final List<String> stagesSnap = new ArrayList<>(completedStages);
        final List<String> activatedSnap = new ArrayList<>(activatedStages);
        final List<String> memoriesSnap = new ArrayList<>(unlockedMemories);
        final List<String> metSnap = new ArrayList<>(metNpcs);
        final Map<String, Integer> progSnap = new HashMap<>(stageActionProgress);
        final Map<UUID, Integer> timelineSnap = new HashMap<>(playerTimeline);

        Bukkit.getScheduler().runTaskAsynchronously(DCCosmetics.getInstance(), () -> {
            synchronized (questDataCfg) {
                questDataCfg.set("claimed_cash", cashSnap);
                questDataCfg.set("claimed_items", itemsSnap);
                questDataCfg.set("completed_stages", stagesSnap);
                questDataCfg.set("activated_stages", activatedSnap);
                questDataCfg.set("unlocked_memories", memoriesSnap);
                questDataCfg.set("met_npcs", metSnap);
                questDataCfg.set("stage_progress", null);
                for (Map.Entry<String, Integer> entry : progSnap.entrySet()) {
                    questDataCfg.set("stage_progress." + entry.getKey(), entry.getValue());
                }
                for (Map.Entry<UUID, Integer> entry : timelineSnap.entrySet()) {
                    questDataCfg.set("timelines." + entry.getKey().toString(), entry.getValue());
                }
                try { questDataCfg.save(questDataFile); } catch (Exception ignored) {}
            }
        });
    }

    public int getPlayerTimelineIndex(Player player) {
        return playerTimeline.getOrDefault(player.getUniqueId(), 1);
    }

    public void setPlayerTimelineIndex(Player player, int index) {
        playerTimeline.put(player.getUniqueId(), Math.max(1, index));
        saveQuestData();
    }

    public synchronized void resetPlayerQuestProgress(Player player) {
        if (player == null) return;
        UUID uid = player.getUniqueId();
        String prefix = uid.toString() + ":";
        playerTimeline.put(uid, 1);
        completedStages.removeIf(s -> s.startsWith(prefix));
        claimedCash.removeIf(s -> s.startsWith(prefix));
        claimedItems.removeIf(s -> s.startsWith(prefix));
        activatedStages.removeIf(s -> s.startsWith(prefix));
        stageActionProgress.keySet().removeIf(s -> s.startsWith(prefix));
        metNpcs.removeIf(s -> s.startsWith(prefix));
        saveQuestData();

        // Restore and unhide all quest NPCs across all dimensions
        DCCosmetics.getInstance().getNpcCanonManager().resetQuestlineNpcsForPlayer(player);
    }

    public boolean shouldNpcEntityBeHiddenForPlayer(Player player, NPC npc) {
        if (player == null || npc == null) return false;
        if (!npc.data().has("dcnpc_id")) return false;

        String rawId = npc.data().get("dcnpc_id").toString().toLowerCase();
        if (rawId.contains(":")) {
            // Stage-specific instance (e.g. "corvus:2")
            String[] parts = rawId.split(":");
            String charId = parts[0];
            int stageNum = 1;
            try { stageNum = Integer.parseInt(parts[1]); } catch (Exception ignored) {}

            // Must have completed previous stage to see this stage instance
            if (stageNum > 1 && !isStageCompleted(player, charId, stageNum - 1)) {
                return true; // Hide: player has not reached this stage yet
            }

            // If player already completed this stage AND this stage has POOF, hide it
            NpcCharacter c = registry.getCharacter(charId);
            if (c != null) {
                NpcStage s = c.getStage(stageNum);
                if (s != null && "POOF".equalsIgnoreCase(s.getCompletionBehavior())) {
                    if (isStageCompleted(player, charId, stageNum)) {
                        return true;
                    }
                }
            }
            return false;
        }

        // Base / Stage 1 instance (e.g. "corvus")
        String charId = rawId;
        NpcCharacter c = registry.getCharacter(charId);
        if (c == null) return false;

        // If player has completed stage 1:
        if (isStageCompleted(player, charId, 1)) {
            NpcStage s1 = c.getStage(1);
            if (s1 != null && "POOF".equalsIgnoreCase(s1.getCompletionBehavior())) {
                return true; // Stage 1 is done and explicitly poofed for this player
            }

            // If a subsequent stage exists with a distinct stage location or separate spawned NPC, hide base instance
            NpcStage s2 = c.getStage(2);
            if (s2 != null && (s2.getStageLocation() != null || zoneManager.findCitizensNpc(charId + ":2", null) != null)) {
                return true; // Character has relocated to Stage 2 coordinates
            }

            if ("POOF".equalsIgnoreCase(c.getCompletionBehavior())) {
                boolean allDone = true;
                for (int st : c.getStages().keySet()) {
                    if (!isStageCompleted(player, charId, st)) {
                        allDone = false;
                        break;
                    }
                }
                if (allDone) return true;
            }
        }

        return false;
    }

    public boolean shouldNpcBeHiddenForPlayer(Player player, String charId) {
        if (player == null || charId == null) return false;
        NpcCharacter c = registry.getCharacter(charId);
        if (c == null) return false;

        if (isStageCompleted(player, charId, 1)) {
            NpcStage s1 = c.getStage(1);
            if (s1 != null && "POOF".equalsIgnoreCase(s1.getCompletionBehavior())) {
                return true;
            }
            NpcStage s2 = c.getStage(2);
            if (s2 != null && s2.getStageLocation() != null) {
                return true;
            }
        }
        return false;
    }

    public void updatePlayerNpcVisibility(Player player) {
        if (player == null || !player.isOnline() || CitizensAPI.getPlugin() == null) return;
        DCCosmetics.debugNpc("updatePlayerNpcVisibility evaluating for " + player.getName());

        for (NPC npc : CitizensAPI.getNPCRegistry()) {
            if (!npc.data().has("dcnpc_id")) continue;
            boolean hide = shouldNpcEntityBeHiddenForPlayer(player, npc);
            if (hide) {
                DCCosmetics.getInstance().getNpcCanonManager().hideNpcFromPlayer(player, npc);
            } else {
                DCCosmetics.getInstance().getNpcCanonManager().showNpcToPlayer(player, npc);
            }
        }
    }

    public boolean isStageCompleted(Player player, String charId, int stage) {
        return completedStages.contains(player.getUniqueId().toString() + ":" + charId.toLowerCase() + ":" + stage);
    }

    public void markStageCompleted(Player player, String charId, int stage) {
        boolean newlyCompleted = completedStages.add(player.getUniqueId().toString() + ":" + charId.toLowerCase() + ":" + stage);
        saveQuestData();
        if (newlyCompleted) {
            triggerStorylineMemoryConvergence(player, charId, stage);
        }
    }

    /**
     * Modular Storyline -> B&W Memory Puzzle Convergence Hook (Phase 3).
     * Maps 8 key storyline chapters across Sectors 1-4 to the 8 Corvus Childhood Memory Puzzle Variants.
     */
    private void triggerStorylineMemoryConvergence(Player player, String charId, int stageNum) {
        if (player == null || !player.isOnline() || charId == null) return;
        String node = charId.toLowerCase(Locale.ROOT) + ":" + stageNum;
        dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant variant = switch (node) {
            case "corvus:2" -> dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.PIECE_1_COURTYARD;
            case "echo:1" -> dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.PIECE_2_BAKERY_BELL;
            case "prisoner404:1" -> dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.PIECE_3_ORCHARD_SWING;
            case "shade:1" -> dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.PIECE_4_MARKET_ASH;
            case "corvus:3" -> dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.PIECE_5_FORGE_CELLAR;
            case "thorne:1" -> dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.PIECE_6_ARCHIVES_BRIDGE;
            case "vael:1" -> dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.PIECE_7_RUINS_FRACTURE;
            case "emperor:1" -> dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.PIECE_8_DOCKS_OATH;
            default -> null;
        };
        if (variant == null) return;

        var director = DCCosmetics.getInstance().getMemoryPuzzleDirector();
        if (director == null) return;

        if (director.isSpeedrunSkipEnabled(player)) {
            if (memoryShardService != null) {
                memoryShardService.unlockAndPlay(player, variant.getShardId());
            }
            return;
        }

        final var targetVariant = variant;
        Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> {
            if (!player.isOnline() || player.isDead() || director.isPlayerInFlashback(player)) return;
            director.startFlashback(
                    Collections.singletonList(player),
                    targetVariant,
                    dc.dcessentials.modules.boss.MemoryPuzzleDirector.TriggerSource.STORYLINE_CHAPTER,
                    12,
                    null
            );
        }, 25L);
    }

    public boolean isRewardClaimed(Player player, String charId, int stageNum) {
        String claimKey = player.getUniqueId().toString() + ":" + charId.toLowerCase() + ":" + stageNum;
        return claimedCash.contains(claimKey) && claimedItems.contains(claimKey);
    }

    public boolean hasMetNpc(Player player, String charId) {
        if (player == null || charId == null) return false;
        return metNpcs.contains(player.getUniqueId().toString() + ":" + charId.toLowerCase(Locale.ROOT));
    }

    public boolean unlockMemory(Player player, String shardId) {
        if (player == null || shardId == null) return false;
        boolean added = unlockedMemories.add(player.getUniqueId().toString() + ":" + shardId.toLowerCase(Locale.ROOT));
        if (added) saveQuestData();
        return added;
    }

    public boolean isMemoryUnlocked(Player player, String shardId) {
        if (player == null || shardId == null) return false;
        return unlockedMemories.contains(player.getUniqueId().toString() + ":" + shardId.toLowerCase(Locale.ROOT));
    }

    public boolean removeMemory(Player player, String shardId) {
        if (player == null || shardId == null) return false;
        boolean removed = unlockedMemories.remove(player.getUniqueId().toString() + ":" + shardId.toLowerCase(Locale.ROOT));
        if (removed) saveQuestData();
        return removed;
    }

    public int resetMemories(Player player) {
        if (player == null) return 0;
        String prefix = player.getUniqueId().toString() + ":";
        int count = 0;
        Iterator<String> it = unlockedMemories.iterator();
        while (it.hasNext()) {
            if (it.next().startsWith(prefix)) {
                it.remove();
                count++;
            }
        }
        if (count > 0) saveQuestData();
        return count;
    }

    public boolean isStageActivated(Player player, String charId, int stageNum) {
        if (player == null || charId == null) return false;
        return activatedStages.contains(player.getUniqueId().toString() + ":" + charId.toLowerCase(Locale.ROOT) + ":" + stageNum);
    }

    public void markStageActivated(Player player, String charId, int stageNum) {
        if (player == null || charId == null) return;
        if (activatedStages.add(player.getUniqueId().toString() + ":" + charId.toLowerCase(Locale.ROOT) + ":" + stageNum)) {
            saveQuestData();
        }
    }

    public int getStageActionProgress(Player player, String charId, int stageNum) {
        if (player == null || charId == null) return 0;
        return stageActionProgress.getOrDefault(player.getUniqueId().toString() + ":" + charId.toLowerCase(Locale.ROOT) + ":" + stageNum, 0);
    }

    public boolean isStageActionDone(Player player, NpcStage stage) {
        if (stage == null || !stage.hasPhysicalAction()) return true;
        return getStageActionProgress(player, stage.getCharacterId(), stage.getStageNumber()) >= stage.getActionCount();
    }

    public NpcStage getActiveStageForPlayer(Player player) {
        if (player == null) return null;
        int currentIdx = getPlayerTimelineIndex(player);
        List<String> timeline = registry.getTimelineOrder();
        if (currentIdx < 1 || currentIdx > timeline.size()) return null;
        String activeNode = timeline.get(currentIdx - 1);
        String[] parts = activeNode.split(":");
        NpcCharacter c = registry.getCharacter(parts[0]);
        if (c == null) return null;
        int sNum = 1;
        if (parts.length > 1) {
            try { sNum = Integer.parseInt(parts[1]); } catch (NumberFormatException ignored) {}
        }
        return c.getStage(sNum);
    }

    public Location resolveActionAnchorLocation(Player player, NpcCharacter c, NpcStage stage) {
        if (stage != null && stage.getActionLocation() != null && stage.getActionLocation().getWorld() != null) {
            return stage.getActionLocation();
        }
        if (stage != null && stage.getStageLocation() != null && stage.getStageLocation().getWorld() != null) {
            return stage.getStageLocation();
        }
        if (c != null && player != null) {
            NPC n = zoneManager.findCitizensNpc(c.getId(), player.getWorld().getName());
            if (n == null) n = zoneManager.findCitizensNpc(c.getId(), null);
            if (n != null) {
                return (n.isSpawned() && n.getEntity() != null) ? n.getEntity().getLocation() : n.getStoredLocation();
            }
        }
        return null;
    }

    public boolean advanceStageActionProgress(Player player, NpcCharacter c, NpcStage stage, int delta) {
        if (player == null || c == null || stage == null || !stage.hasPhysicalAction()) return false;
        String key = player.getUniqueId().toString() + ":" + c.getId().toLowerCase(Locale.ROOT) + ":" + stage.getStageNumber();
        int goal = stage.getActionCount();
        int prev = stageActionProgress.getOrDefault(key, 0);
        if (prev >= goal) return false;

        int next = Math.min(goal, prev + Math.max(1, delta));
        stageActionProgress.put(key, next);
        saveQuestData();

        if (next < goal) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
            player.sendActionBar(dc.dcessentials.core.util.ColorUtil.colorize(
                    "&#FBBF24◆ " + stage.getObjective() + " &8[&#FFFFFF" + next + "&7/&f" + goal + "&8]"));
        } else {
            markStageCompleted(player, c.getId(), stage.getStageNumber());
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.5f);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.6f);
            player.sendActionBar(dc.dcessentials.core.util.ColorUtil.colorize(
                    "&#10B981✔ Objective Complete! &7Return to &#FFFFFF" + c.getShortName() + " &7to claim."));
            DCMessage.sendQuest(player, "Task ready! Return to &#FFFFFF" + c.getShortName() + " &#F3E8FFto collect your reward.");
            TextComponent trackRow = new TextComponent("");
            appendButtonWithGap(trackRow, buildChatButton(
                    "btn_track_objective",
                    "<#38BDF8>「 <#60A5FA>◆ <#BAE6FD>Track " + c.getShortName() + " <#38BDF8>」",
                    "/dcnpc waypoint " + c.getId(),
                    "§bSet HUD Waypoint back to " + c.getShortName()
            ));
            player.spigot().sendMessage(trackRow);
        }
        return true;
    }

    public int getMetCount(Player player) {
        int count = 0;
        String prefix = player.getUniqueId().toString() + ":";
        for (String entry : metNpcs) {
            if (entry.startsWith(prefix)) count++;
        }
        return count;
    }

    /**
     * Smart Right-Click handler: opens service menu directly if completed/past quest,
     * otherwise triggers dialogue interaction.
     */
    public void handleRightClick(Player player, String charId) {
        NpcCharacter c = registry.getCharacter(charId);
        if (c == null) return;

        int currentIdx = getPlayerTimelineIndex(player);
        List<String> timeline = registry.getTimelineOrder();
        String activeNode = (currentIdx <= timeline.size()) ? timeline.get(currentIdx - 1) : null;

        boolean isCurrentQuestTarget = false;
        if (activeNode != null) {
            String[] parts = activeNode.split(":");
            if (parts[0].equalsIgnoreCase(charId)) {
                isCurrentQuestTarget = true;
            }
        }

        // If player is on their active quest chapter with this NPC, show dialogue
        if (isCurrentQuestTarget) {
            interact(player, charId);
            return;
        }

        // If this character has a registered service command and player isn't actively doing a quest with them
        if (c.getServiceCommand() != null && !c.getServiceCommand().isEmpty()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            player.sendMessage(DragoncoteColor.PREFIX_INFO + "Opening " + c.getServiceTitle() + "...");
            player.performCommand(c.getServiceCommand());
            return;
        }

        // Default fallback: regular interaction
        interact(player, charId);
    }

    /**
     * Central dialogue interaction entry point.
     */
    public void interact(Player player, String charId) {
        // Debounce: prevent duplicate executions within 500ms
        long now = System.currentTimeMillis();
        long last = talkCooldown.getOrDefault(player.getUniqueId(), 0L);
        if (now - last < 500L) {
            return;
        }
        talkCooldown.put(player.getUniqueId(), now);

        String baseId = (charId != null && charId.contains(":")) ? charId.split(":")[0] : charId;
        int clickedStage = 1;
        boolean hasExplicitStage = false;
        if (charId != null && charId.contains(":")) {
            try {
                clickedStage = Integer.parseInt(charId.split(":")[1]);
                hasExplicitStage = true;
            } catch (NumberFormatException ignored) {}
        }

        NpcCharacter c = registry.getCharacter(baseId);
        if (c == null) {
            player.sendMessage(DragoncoteColor.PREFIX_ERROR + "Unknown character ID: §f" + charId);
            return;
        }

        String worldName = player.getWorld().getName();
        boolean isBw = worldName.toLowerCase().contains("bw") || worldName.toLowerCase().contains("drain") || worldName.toLowerCase().contains("void");

        // 1. First Discovery Dossier ($500 + 15 Global XP + Clearance Sync)
        String metKey = player.getUniqueId().toString() + ":" + c.getId();
        if (metNpcs.add(metKey)) {
            giveMoney(player, 500);
            AdaptHook.giveXp(player, "all", 15.0);
            var dcXp = DCCosmetics.getInstance().getDcXpService();
            if (dcXp != null) {
                dcXp.updateHighWatermark(player, "story_met_" + c.getId(), 1, 15, "Met " + c.getShortName());
            }
            int metCount = getMetCount(player);
            DCMessage.sendInfo(player, "Personnel Dossier Unlocked: &#FFFFFF" + c.getShortName()
                    + " &#BAE6FD(&#10B981+$500 &#BAE6FD| &#FBBF24+15 Global XP &#BAE6FD| &#FFFFFF"
                    + metCount + "/" + registry.getAllCharacters().size() + " Met&#BAE6FD)");
            player.playSound(player.getLocation(), Sound.BLOCK_VAULT_INSERT_ITEM, 0.9f, 1.6f);
        }

        // 2. Play speech typewriter audio
        playSpeechAudio(player);

        // 4. Determine Global Storyline Progression State
        int currentIdx = getPlayerTimelineIndex(player);
        List<String> timeline = registry.getTimelineOrder();
        String activeNode = (currentIdx <= timeline.size()) ? timeline.get(currentIdx - 1) : null;

        String targetCharId = "corvus";
        int targetStageNum = 1;
        if (activeNode != null) {
            String[] parts = activeNode.split(":");
            targetCharId = parts[0];
            try {
                targetStageNum = Integer.parseInt(parts[1]);
            } catch (Exception ignored) {}
        }

        // 3. Only clear waypoint if player arrived at their active quest target
        if (baseId.equalsIgnoreCase(targetCharId)) {
            DCCosmetics.getInstance().getWaypointManager().clearWaypoint(player);
        }

        boolean isCurrentTarget = baseId.equalsIgnoreCase(targetCharId) ||
                (hasExplicitStage && clickedStage > 1 && isStageCompleted(player, baseId, clickedStage - 1));

        int stageToClaim;
        if (hasExplicitStage) {
            stageToClaim = clickedStage;
        } else if (baseId.equalsIgnoreCase(targetCharId)) {
            stageToClaim = targetStageNum;
        } else {
            // Find the lowest unclaimed stage for this character instead of hardcoding stage 2
            stageToClaim = 1;
            List<Integer> stgKeys = new ArrayList<>(c.getStages().keySet());
            Collections.sort(stgKeys);
            for (int stgKey : stgKeys) {
                if (!isRewardClaimed(player, baseId, stgKey)) {
                    stageToClaim = stgKey;
                    break;
                }
            }
        }

        String dialogueLine;
        String nextContactId = "corvus";
        boolean canClaim = false;

        if (isCurrentTarget) {
            NpcStage stage = c.getStage(stageToClaim);
            if (stage == null && stageToClaim > 1) {
                stage = c.getStage(1);
                stageToClaim = 1;
            }

            if (stage != null) {
                nextContactId = (stage.getNextCharacterId() != null && !stage.getNextCharacterId().isEmpty()) ?
                        stage.getNextCharacterId() : "corvus";

                String req = stage.getRequires();
                boolean requiresStage = (req != null && !req.isEmpty() && !req.equalsIgnoreCase("none") && req.contains(":"));
                boolean requiresItem = (req != null && !req.isEmpty() && !req.equalsIgnoreCase("none") && !req.contains(":"));

                // 1. Check prerequisite stage completion (e.g. "corvus:1")
                if (requiresStage) {
                    String[] parts = req.split(":");
                    String reqChar = parts[0];
                    int reqStageNum = 1;
                    try { reqStageNum = Integer.parseInt(parts[1]); } catch (NumberFormatException ignored) {}

                    if (!isStageCompleted(player, reqChar, reqStageNum)) {
                        NpcCharacter prereqChar = registry.getCharacter(reqChar);
                        String prereqName = (prereqChar != null) ? prereqChar.getShortName() : reqChar;
                        dialogueLine = "You must first conclude your mission with " + prereqName + " (Stage #" + reqStageNum + ") before I can assist you.";
                        canClaim = false;
                        nextContactId = reqChar;
                        player.sendMessage(DragoncoteColor.PREFIX_WARN + "Prerequisite Incomplete: §7Must complete §f" + prereqName + " §7(Stage #" + reqStageNum + ").");
                        sendFormattedDialogue(player, c, dialogueLine, nextContactId, canClaim, stageToClaim, isBw);
                        return;
                    }
                }

                // 2. Check item delivery requirement
                boolean hasItem = false;
                ItemStack foundItem = null;
                if (requiresItem) {
                    for (ItemStack is : player.getInventory().getContents()) {
                        if (is != null && !is.getType().isAir()) {
                            String name = (is.hasItemMeta() && is.getItemMeta().hasDisplayName()) ? is.getItemMeta().getDisplayName() : is.getType().name();
                            if (name.toLowerCase().contains(req.toLowerCase()) || is.getType().name().equalsIgnoreCase(req)) {
                                hasItem = true;
                                foundItem = is;
                                break;
                            }
                        }
                    }

                    if (!hasItem) {
                        dialogueLine = stage.getDialogueLine();
                        canClaim = false;
                        nextContactId = c.getId();
                        player.sendMessage(DragoncoteColor.PREFIX_WARN + "Objective Required: §7Bring §f" + req + " §7to complete this chapter.");
                        sendFormattedDialogue(player, c, dialogueLine, nextContactId, canClaim, stageToClaim, isBw);
                        return;
                    }

                    // Player delivered required item
                    if (foundItem.getAmount() > 1) {
                        foundItem.setAmount(foundItem.getAmount() - 1);
                    } else {
                        player.getInventory().remove(foundItem);
                    }
                    player.sendMessage(DragoncoteColor.PREFIX_SUCCESS + "Delivered §f" + req + " §7to " + c.getShortName() + "!");
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 1.2f);
                }

                // 3. Physical map-anchored action check (prevents instant click-to-claim spam)
                if (stage.hasPhysicalAction() && !isStageActionDone(player, stage)
                        && !isRewardClaimed(player, c.getId(), stage.getStageNumber())) {
                    // Auto-satisfy EQUIP_KEYSTONE if player already attuned a Keystone
                    boolean alreadySatisfied = false;
                    if (stage.getActionType() == StageActionType.EQUIP_KEYSTONE) {
                        var teleMgr = DCCosmetics.getInstance().getTeleportationManager();
                        if (teleMgr != null && teleMgr.getProfile(player).getTier() != KeystoneTier.NONE) {
                            advanceStageActionProgress(player, c, stage, stage.getActionCount());
                            alreadySatisfied = true;
                        }
                    }

                    if (!alreadySatisfied) {
                        markStageActivated(player, c.getId(), stage.getStageNumber());
                        dialogueLine = stage.getDialogueLine();
                        canClaim = false;
                        nextContactId = c.getId();
                        int curProg = getStageActionProgress(player, c.getId(), stage.getStageNumber());
                        int goal = stage.getActionCount();
                        String reactive = resolveReactiveQuip(player, c);
                        sendFormattedDialogue(player, c, dialogueLine, nextContactId, false, stageToClaim, isBw, stage, curProg, goal, reactive);
                        player.sendActionBar(dc.dcessentials.core.util.ColorUtil.colorize(
                                "&#FBBF24◆ " + stage.getObjective() + " &8[&#FFFFFF" + curProg + "&7/&f" + goal + "&8]"));
                        return;
                    }
                }

                // 4. Objective satisfied (or no requirement)
                if (isRewardClaimed(player, c.getId(), stage.getStageNumber())) {
                    dialogueLine = (stage.getCompletionLine() != null && !stage.getCompletionLine().isEmpty()) ?
                            stage.getCompletionLine() : c.getQuote();
                    canClaim = false;
                } else {
                    markStageCompleted(player, c.getId(), stage.getStageNumber());
                    dialogueLine = (stage.getCompletionLine() != null && !stage.getCompletionLine().isEmpty()) ?
                            stage.getCompletionLine() : stage.getDialogueLine();
                    canClaim = true;
                }
            } else {
                dialogueLine = c.getQuote();
            }
        } else {
            // Player is speaking with someone else in the world
            NpcCharacter activeTargetChar = registry.getCharacter(targetCharId);
            String targetName = (activeTargetChar != null) ? activeTargetChar.getShortName() : "Corvus";
            nextContactId = targetCharId;
            canClaim = false;

            List<String> ambients = c.getAmbientLines();
            String ambientQuote = (!ambients.isEmpty()) ?
                    ambients.get(ThreadLocalRandom.current().nextInt(ambients.size())) : c.getQuote();

            dialogueLine = ambientQuote + " Current contact: " + targetName + ".";

            // Cross-world alert if target is elsewhere
            checkCrossWorldNavigation(player, targetCharId);
        }

        String reactive = resolveReactiveQuip(player, c);
        sendFormattedDialogue(player, c, dialogueLine, nextContactId, canClaim, stageToClaim, isBw, null, 0, 0, reactive);
    }

    private String resolveReactiveQuip(Player player, NpcCharacter c) {
        if (player == null || c == null) return null;

        // 1. Overheated Keystone reaction
        var teleMgr = DCCosmetics.getInstance().getTeleportationManager();
        if (teleMgr != null) {
            var kp = teleMgr.getProfile(player);
            if (kp != null && kp.getHeat() >= 80) {
                if (c.getId().equals("kristoph") || c.getId().equals("lyra") || c.getId().equals("hesper")) {
                    return "Whoa — your Keystone is smoking at " + kp.getHeat() + "/100🔥! Dunk into water or snow right now!";
                }
                return "Step back a second—I can feel your Keystone cooking at " + kp.getHeat() + "/100🔥.";
            }
        }

        // 2. Held item reaction (Memory Shards / Emperor trophies / Singularity)
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!hand.getType().isAir() && hand.hasItemMeta()) {
            var meta = hand.getItemMeta();
            if (meta != null) {
                var pdc = meta.getPersistentDataContainer();
                if (pdc.has(MemoryShardService.MEMORY_SHARD_KEY, org.bukkit.persistence.PersistentDataType.STRING)) {
                    if (c.getId().equals("corvus")) return "Where did you find that echo from home? Hold onto it.";
                    if (c.getId().equals("lyra") || c.getId().equals("echo") || c.getId().equals("vael")) {
                        return "That shard carries pre-attack Sector Null signatures. Absorb it to unlock /lore.";
                    }
                }
                KeystoneTier heldTier = KeystoneDetector.tierOf(hand);
                if (heldTier == KeystoneTier.LEGENDARY) {
                    if (c.getId().equals("kristoph") || c.getId().equals("shade")) {
                        return "Clean Singularity core you're carrying. Handle that lattice carefully.";
                    }
                }
            }
        }

        // 3. Dimensional / Night / Rain awareness
        String wName = player.getWorld().getName().toLowerCase(Locale.ROOT);
        if (c.getSector() == 1 && wName.contains("snow")) {
            return "Sub-zero wind cuts straight through Sanctuary today — keeps Keystones ice-cold, though.";
        }
        if (c.getSector() == 1 && wName.contains("bw")) {
            return "Everything goes gray during the Void Convergence... stay sharp out in the plaza.";
        }
        long time = player.getWorld().getTime();
        if (player.getWorld().hasStorm() && ThreadLocalRandom.current().nextInt(3) == 0) {
            return "Rain drowns Imperial scanners — and cools Keystones fast if you stay soaked.";
        }
        if (time >= 13500 && time <= 22500 && (c.getId().equals("vane") || c.getId().equals("balthazar") || c.getId().equals("finn"))) {
            return "Night shift is quiet until Spire shadows cross the wall.";
        }
        return null;
    }

    private void sendFormattedDialogue(Player player, NpcCharacter c, String line, String nextContactId,
                                       boolean canClaim, int stageNum, boolean isBw) {
        sendFormattedDialogue(player, c, line, nextContactId, canClaim, stageNum, isBw, null, 0, 0, null);
    }

    /**
     * Sends concise 2-3 line district-grounded dialogue, optional live task line, and single-row action buttons.
     */
    private void sendFormattedDialogue(Player player, NpcCharacter c, String line, String nextContactId,
                                       boolean canClaim, int stageNum, boolean isBw,
                                       NpcStage activeTaskStage, int taskProg, int taskGoal, String reactiveQuip) {
        String worldName = player.getWorld().getName();

        // Line 1: Header component with faction badge & click-to-open-dossier
        TextComponent header = registry.getChatHeader(c.getId(), worldName);
        player.spigot().sendMessage(header);

        // Optional crisp 1-line reactive hook
        if (reactiveQuip != null && !reactiveQuip.isBlank()) {
            String rx = isBw ? DragoncoteColor.stripToGrayscale(reactiveQuip)
                    : DragoncoteColor.colorize("&#94A3B8  [Reacts] &o\"" + reactiveQuip + "\"");
            player.sendMessage(rx);
        }

        // Line 2: Concise dialogue text in #E2F6A8
        String bodyText = isBw ? DragoncoteColor.stripToGrayscale(line) : DragoncoteColor.colorize("<#E2F6A8>\"" + line + "\"");
        player.sendMessage(bodyText);

        // Active physical task prompt (if waiting for world verb completion)
        if (activeTaskStage != null && activeTaskStage.hasPhysicalAction()) {
            player.sendMessage(DragoncoteColor.colorize(
                    "  &#FBBF24◆ Task: &f" + activeTaskStage.getObjective()
                            + " &8[&#FFFFFF" + taskProg + "&7/&f" + taskGoal + "&8]"));
        }

        // Distance-based smart navigation chat mechanism
        NpcCharacter nextChar = registry.getCharacter(nextContactId);
        String nextName = (nextChar != null) ? nextChar.getShortName() : "Corvus";
        Location targetLoc = null;
        NPC targetNpc = zoneManager.findCitizensNpc(nextContactId, player.getWorld().getName());
        if (targetNpc != null) {
            targetLoc = (targetNpc.isSpawned() && targetNpc.getEntity() != null) ?
                    targetNpc.getEntity().getLocation() : targetNpc.getStoredLocation();
        }

        double dist = -1;
        if (targetLoc != null && targetLoc.getWorld() != null && targetLoc.getWorld().equals(player.getWorld())) {
            dist = player.getLocation().distance(targetLoc);
        }

        if (dist >= 0 && dist <= 50.0) {
            player.sendMessage(DragoncoteColor.colorize("<#E2F6A8>[" + c.getShortName() + "] &7Just walk, don't be lazy! It's right around &a" + (int)dist + " blocks &7away! &f➜"));
        } else if (dist > 50.0) {
            player.sendMessage(DragoncoteColor.colorize("<#E2F6A8>[" + c.getShortName() + "] &7The next rendezvous is far across the district (&a" + (int)dist + " blocks&7). Take the transit network:"));
        }

        // Line 3: Interactive Action Buttons Row
        TextComponent buttonsRow = new TextComponent("");

        // If stage is ready to claim, display ONLY the Claim button!
        if (canClaim) {
            buttonsRow.addExtra(buildChatButton(
                    "btn_claim_rewards",
                    "<#38BDF8>「 <#FCD34D>✦ <#FEF08A>&lClaim Rewards <#38BDF8>」",
                    "/dcnpc claim " + c.getId() + " " + stageNum,
                    "§aClick to open the Mission Rewards vault!"
            ));
            player.spigot().sendMessage(buttonsRow);
            return;
        }

        // Button 1: [ Track Objective ]
        appendButtonWithGap(buttonsRow, buildChatButton(
                "btn_track_objective",
                "<#38BDF8>「 <#60A5FA>◆ <#BAE6FD>&lTrack Objective <#38BDF8>」",
                "/dcnpc waypoint " + nextContactId,
                "§bTrack waypoint to " + nextName
        ));

        // Fast Travel Warp Button (if distant)
        String warpAlias = (nextChar != null && nextChar.getBoundWarpAlias() != null) ? nextChar.getBoundWarpAlias() :
                (nextChar != null && nextChar.getZoneId() != null ? nextChar.getZoneId() : null);
        if (dist > 50.0 && warpAlias != null) {
            appendButtonWithGap(buttonsRow, buildChatButton(
                    "btn_fast_travel",
                    "<#38BDF8>「 <#F59E0B>⚡ <#FDE68A>&lFast Travel <#38BDF8>」",
                    "/dcnpc warp " + warpAlias,
                    "§eFast travel to " + nextName
            ));
        }

        // Button 2: [ Quest Log ]
        appendButtonWithGap(buttonsRow, buildChatButton(
                "btn_quest_log",
                "<#38BDF8>「 <#FCD34D>✦ <#FEF08A>&lQuest Log <#38BDF8>」",
                "/lore",
                "§eOpen Quest Log"
        ));

        // Button 3: Service Button (if present)
        if (c.getServiceCommand() != null && !c.getServiceCommand().isEmpty()) {
            appendButtonWithGap(buttonsRow, buildChatButton(
                    serviceButtonKey(c.getServiceTitle()),
                    "<#38BDF8>「 <#D946EF>★ <#F0ABFC>&l" + c.getServiceTitle() + " <#38BDF8>」",
                    "/" + c.getServiceCommand(),
                    "§dOpen " + c.getServiceTitle()
            ));
        }

        player.spigot().sendMessage(buttonsRow);
    }

    /**
     * Executes reward claiming for a stage.
     */
    public void claimRewards(Player player, String charId, int stageNum) {
        if (missionRewardGUI != null) {
            missionRewardGUI.open(player, charId, stageNum);
            return;
        }

        NpcCharacter c = registry.getCharacter(charId);
        if (c == null) return;

        NpcStage stage = c.getStage(stageNum);
        if (stage == null) {
            player.sendMessage(DragoncoteColor.PREFIX_ERROR + "No quest stage #" + stageNum + " found for " + c.getShortName());
            return;
        }

        String claimKey = player.getUniqueId().toString() + ":" + c.getId() + ":" + stageNum;
        if (claimedCash.contains(claimKey) && claimedItems.contains(claimKey)) {
            player.sendMessage(DragoncoteColor.PREFIX_INFO + "You have already claimed the rewards for this chapter!");
            return;
        }

        // Deposit Cash
        if (!claimedCash.contains(claimKey)) {
            claimedCash.add(claimKey);
            if (stage.getCashReward() > 0) {
                giveMoney(player, (long) stage.getCashReward());
            }
        }

        // Give Item / Execute Command
        if (!claimedItems.contains(claimKey)) {
            claimedItems.add(claimKey);
            if (stage.getCustomRewardItem() != null && !stage.getCustomRewardItem().getType().isAir()) {
                HashMap<Integer, ItemStack> leftover = player.getInventory().addItem(stage.getCustomRewardItem().clone());
                for (ItemStack drop : leftover.values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), drop);
                }
            }
            if (stage.getExecutionCommand() != null && !stage.getExecutionCommand().equalsIgnoreCase("none") && !stage.getExecutionCommand().isEmpty()) {
                String cmd = stage.getExecutionCommand().replace("%%player%%", player.getName()).replace("%player%", player.getName());
                for (String sub : cmd.split(";")) {
                    if (!sub.trim().isEmpty()) {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), sub.trim());
                    }
                }
            }
        }

        // Give XP cleanly via AdaptHook
        AdaptHook.giveXp(player, "all", 50.0);
        markStageCompleted(player, c.getId(), stageNum);
        int currentTimelineIdx = getPlayerTimelineIndex(player);
        setPlayerTimelineIndex(player, currentTimelineIdx + 1);
        var dcXp = DCCosmetics.getInstance().getDcXpService();
        if (dcXp != null) {
            dcXp.syncPlayerWatermarks(player, true);
        }
        saveQuestData();

        // Safe celebration particles
        Location pLoc = player.getLocation();
        player.spawnParticle(org.bukkit.Particle.FIREWORK, pLoc.clone().add(0, 1.0, 0), 20, 0.4, 0.6, 0.4, 0.05);
        player.playSound(pLoc, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
        player.sendMessage(DragoncoteColor.PREFIX_GENERAL + "Claimed Mission Rewards for §f" + c.getShortName() + " §a(+$" + (long) stage.getCashReward() + " | +50 XP | " + stage.getRewardItemName() + ")!");
    }

    public void dispatchNextMissionDirective(Player player, NpcCharacter c, NpcStage stage) {
        String worldName = player.getWorld().getName();
        String nextCharId = stage.getNextCharacterId();
        if (nextCharId == null || nextCharId.equalsIgnoreCase("none")) {
            nextCharId = registry.getNextTimelineCharacterId(c.getId());
        }
        NpcCharacter nextChar = registry.getCharacter(nextCharId);
        String nextName = (nextChar != null) ? nextChar.getShortName() : "the Spire";
        String nextZone = (nextChar != null && nextChar.getZoneId() != null) ?
                zoneManager.getZoneDisplayName(nextChar.getZoneId()) : "Sanctuary";

        // Header
        player.spigot().sendMessage(registry.getChatHeader(c.getId(), worldName));

        // Dialogue line
        player.sendMessage(DragoncoteColor.colorize("<#E2F6A8>\"Mission complete, Agent. Report to " + nextName + " at " + nextZone + " immediately.\""));

        // Buttons row
        TextComponent buttonsRow = new TextComponent("");

        // [ Track Objective ]
        appendButtonWithGap(buttonsRow, buildChatButton(
                "btn_track_objective",
                "<#38BDF8>「 <#60A5FA>◆ <#BAE6FD>&lTrack Objective <#38BDF8>」",
                "/dcnpc waypoint " + nextCharId,
                "§bTrack waypoint to " + nextName
        ));

        // [ Fast Travel ]
        String warpAlias = (nextChar != null && nextChar.getBoundWarpAlias() != null) ? nextChar.getBoundWarpAlias() :
                (nextChar != null && nextChar.getZoneId() != null ? nextChar.getZoneId() : null);
        if (warpAlias != null) {
            appendButtonWithGap(buttonsRow, buildChatButton(
                    "btn_fast_travel",
                    "<#38BDF8>「 <#F59E0B>⚡ <#FDE68A>&lFast Travel <#38BDF8>」",
                    "/dcessentials:warp " + warpAlias,
                    "§eFast travel to " + nextZone
            ));
        }

        // [ Quest Log ]
        appendButtonWithGap(buttonsRow, buildChatButton(
                "btn_quest_log",
                "<#38BDF8>「 <#FCD34D>✦ <#FEF08A>&lQuest Log <#38BDF8>」",
                "/lore",
                "§eOpen Quest Log"
        ));

        player.spigot().sendMessage(buttonsRow);
    }

    public void giveMoney(Player player, long amount) {
        if (player == null || amount <= 0) return;
        // Prefer Vault Economy directly (prevents CMI + Essentials double-payout!)
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Vault")) {
                Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
                var rsp = Bukkit.getServicesManager().getRegistration(econClass);
                if (rsp != null && rsp.getProvider() != null) {
                    Object econ = rsp.getProvider();
                    econClass.getMethod("depositPlayer", org.bukkit.OfflinePlayer.class, double.class)
                            .invoke(econ, player, (double) amount);
                    return;
                }
            }
        } catch (Throwable ignored) {}
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "cmi money give " + player.getName() + " " + amount);
    }

    private boolean isSanctuarySpawnWorld(String worldName) {
        if (worldName == null) return false;
        String lower = worldName.toLowerCase();
        return lower.equals("main") || lower.equals("snow") || lower.equals("bw") ||
               lower.contains("spawn_main") || lower.contains("spawn_snow") || lower.contains("spawn_bw");
    }

    public void checkCrossWorldNavigation(Player player, String targetCharId) {
        NpcCharacter targetChar = registry.getCharacter(targetCharId);
        if (targetChar == null) return;

        String currentWorld = player.getWorld().getName();
        if (targetChar.getSector() == 1 && isSanctuarySpawnWorld(currentWorld)) {
            // Sanctuary Hub objective inside an active spawn cycle: do not send cross-dimension!
            return;
        }

        NPC citizensNpc = zoneManager.findCitizensNpc(targetCharId, null);
        Location targetLoc = null;
        if (citizensNpc != null) {
            targetLoc = (citizensNpc.isSpawned() && citizensNpc.getEntity() != null) ?
                    citizensNpc.getEntity().getLocation() : citizensNpc.getStoredLocation();
        }

        if (targetLoc == null || targetLoc.getWorld() == null) return;

        String targetWorld = targetLoc.getWorld().getName();
        if (currentWorld.equalsIgnoreCase(targetWorld)) return;

        String targetDisplayName = targetWorld.toLowerCase().contains("lower") ? "LowerCity" : "Sanctuary Hub";
        String tpCmd = targetWorld.toLowerCase().contains("lower") ? "warp slums" : "warp spawn";

        player.sendActionBar("§c§lNavigation: " + targetChar.getShortName() + " is in " + targetDisplayName + "!");

        TextComponent msg = new TextComponent(DragoncoteColor.PREFIX_INFO + "Objective §f" + targetChar.getShortName() + " §7is across dimensions in §c" + targetDisplayName + "§7. ");
        TextComponent warpButton = buildChatButton(
                "btn_fast_travel",
                "<#38BDF8>&l[⚡ Click to Warp]",
                "/" + tpCmd,
                "§aClick to warp across dimensions to §f" + targetDisplayName
        );

        msg.addExtra(warpButton);
        player.spigot().sendMessage(msg);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.4f);
    }

    public void trackNpcWaypoint(Player player, String rawCharId) {
        String baseId = (rawCharId != null && rawCharId.contains(":")) ? rawCharId.split(":")[0] : rawCharId;
        int targetStage = 1;
        if (rawCharId != null && rawCharId.contains(":")) {
            try {
                targetStage = Integer.parseInt(rawCharId.split(":")[1]);
            } catch (NumberFormatException ignored) {}
        } else {
            // Check player's progress on this character to resolve correct stage waypoint
            int s = 1;
            while (isStageCompleted(player, baseId, s)) {
                s++;
            }
            targetStage = s;
        }

        NpcCharacter targetChar = registry.getCharacter(baseId);
        String currentWorld = player.getWorld().getName();
        Location targetLoc = null;

        // 1. If targeting stage > 1, first look for stage-specific NPC: baseId + ":" + targetStage
        if (targetStage > 1) {
            NPC stageNpc = zoneManager.findCitizensNpc(baseId + ":" + targetStage, currentWorld);
            if (stageNpc == null) {
                stageNpc = zoneManager.findCitizensNpc(baseId + ":" + targetStage, null);
                if (stageNpc != null) {
                    Location sLoc = (stageNpc.isSpawned() && stageNpc.getEntity() != null) ?
                            stageNpc.getEntity().getLocation() : stageNpc.getStoredLocation();
                    if (sLoc != null) {
                        targetLoc = sLoc.clone();
                        targetLoc.setWorld(player.getWorld());
                    }
                }
            } else {
                targetLoc = (stageNpc.isSpawned() && stageNpc.getEntity() != null) ?
                        stageNpc.getEntity().getLocation() : stageNpc.getStoredLocation();
            }
            // Fallback: check if the stage object has an explicit stageLocation configured
            if (targetLoc == null && targetChar != null) {
                NpcStage st = targetChar.getStage(targetStage);
                if (st != null && st.getStageLocation() != null) {
                    targetLoc = st.getStageLocation().clone();
                    targetLoc.setWorld(player.getWorld());
                }
            }
        }

        // 2. Base NPC lookup in current world
        if (targetLoc == null) {
            NPC citizensNpc = zoneManager.findCitizensNpc(baseId, currentWorld);
            if (citizensNpc != null) {
                targetLoc = (citizensNpc.isSpawned() && citizensNpc.getEntity() != null) ?
                        citizensNpc.getEntity().getLocation() : citizensNpc.getStoredLocation();
            }
        }

        // 3. If target is in Sanctuary Hub and player is in a spawn cycle, fallback to cross-world anchor
        if (targetLoc == null || targetLoc.getWorld() == null) {
            if (targetChar != null && targetChar.getSector() == 1 && isSanctuarySpawnWorld(currentWorld)) {
                NPC fallback = zoneManager.findCitizensNpc(baseId, null);
                if (fallback != null) {
                    Location fLoc = (fallback.isSpawned() && fallback.getEntity() != null) ?
                            fallback.getEntity().getLocation() : fallback.getStoredLocation();
                    if (fLoc != null) {
                        targetLoc = fLoc.clone();
                        targetLoc.setWorld(player.getWorld());
                    }
                }
                if (targetLoc == null) {
                    Location live = DCCosmetics.getInstance().getNpcCanonManager().getLiveLocation(baseId);
                    if (live != null) {
                        targetLoc = live.clone();
                        targetLoc.setWorld(player.getWorld());
                    }
                }
            }
        }

        if (targetLoc != null && targetLoc.getWorld() != null && targetLoc.getWorld().getName().equalsIgnoreCase(currentWorld)) {
            DCCosmetics.getInstance().getWaypointManager().setWaypoint(player, targetLoc);
            String displayName = (targetChar != null ? targetChar.getShortName() : baseId) + (targetStage > 1 ? " (Stage #" + targetStage + ")" : "");
            player.sendMessage(DragoncoteColor.PREFIX_INFO + "HUD Waypoint locked onto §f" + displayName + "§7.");
            player.playSound(player.getLocation(), Sound.ITEM_LODESTONE_COMPASS_LOCK, 1.0f, 1.5f);
            return;
        }

        checkCrossWorldNavigation(player, baseId);
    }

    public void startEscort(String charId, Player player) {
        NPC npc = zoneManager.findCitizensNpc(charId, player.getWorld().getName());
        if (npc == null || !npc.isSpawned() || npc.getEntity() == null) return;

        Location targetDest = player.getLocation().add(player.getLocation().getDirection().multiply(15));
        targetDest.setY(player.getWorld().getHighestBlockYAt(targetDest) + 1);

        npc.getNavigator().setTarget(targetDest);
        player.sendMessage(DragoncoteColor.PREFIX_INFO + "§f" + npc.getName() + " §7is moving forward to the objective.");
    }

    private static TextComponent buildChatButton(String iaKey, String fallbackLegacyText, String command, String hoverText) {
        String glyph = FontImageUtil.getGlyph(iaKey);
        TextComponent btn;
        if (glyph != null && !glyph.isEmpty() && !glyph.startsWith(":")) {
            btn = new TextComponent(glyph);
            btn.setColor(net.md_5.bungee.api.ChatColor.WHITE);
            btn.setBold(false);
            btn.setItalic(false);
        } else {
            btn = new TextComponent(DragoncoteColor.colorize(fallbackLegacyText));
        }
        btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(hoverText).create()));
        return btn;
    }

    private static void appendButtonWithGap(TextComponent row, TextComponent button) {
        if (row.getExtra() != null && !row.getExtra().isEmpty()) {
            row.addExtra(new TextComponent(" "));
        }
        row.addExtra(button);
    }

    private static String serviceButtonKey(String title) {
        if (title == null || title.isBlank()) return "btn_srv_service";
        return "btn_srv_" + title.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
    }

    private void playSpeechAudio(Player player) {
        float pitch = 1.4f + ThreadLocalRandom.current().nextFloat() * 0.4f;
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.8f, pitch);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.8f);
    }
}
