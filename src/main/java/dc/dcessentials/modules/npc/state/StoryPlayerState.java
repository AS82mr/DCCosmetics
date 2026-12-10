package dc.dcessentials.modules.npc.state;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory per-player snapshot of DCNPC v2 multi-arc quest states, branching choice flags,
 * faction standing (Rebellion, Underworld, Imperial Heat), discovered NPCs, and Abyssal memories.
 */
public class StoryPlayerState {

    public static final String FACTION_REBELLION = "rebellion";
    public static final String FACTION_UNDERWORLD = "underworld";
    public static final String FACTION_IMPERIAL_HEAT = "imperial_heat";

    public static final class QuestProgress {
        private final String questId;
        private String status; // AVAILABLE, ACTIVE, READY, COMPLETED
        private int stepIndex;
        private final Map<String, Integer> objectiveCounters = new ConcurrentHashMap<>();
        private String choiceKey;
        private long startedAt;
        private long updatedAt;

        public QuestProgress(String questId, String status, int stepIndex, String progressData, String choiceKey, long startedAt, long updatedAt) {
            this.questId = questId.toLowerCase(Locale.ROOT);
            this.status = status != null ? status : "ACTIVE";
            this.stepIndex = Math.max(0, stepIndex);
            this.choiceKey = choiceKey != null ? choiceKey : "";
            this.startedAt = startedAt;
            this.updatedAt = updatedAt;
            decodeProgress(progressData);
        }

        private void decodeProgress(String raw) {
            if (raw == null || raw.isBlank()) return;
            for (String token : raw.split(";")) {
                int eq = token.indexOf('=');
                if (eq <= 0) continue;
                String k = token.substring(0, eq).trim();
                try {
                    int val = Integer.parseInt(token.substring(eq + 1).trim());
                    objectiveCounters.put(k, val);
                } catch (NumberFormatException ignored) {}
            }
        }

        public String encodeProgress() {
            if (objectiveCounters.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> e : objectiveCounters.entrySet()) {
                if (!sb.isEmpty()) sb.append(';');
                sb.append(e.getKey()).append('=').append(e.getValue());
            }
            return sb.toString();
        }

        public String getQuestId() { return questId; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; this.updatedAt = System.currentTimeMillis(); }
        public int getStepIndex() { return stepIndex; }
        public void setStepIndex(int stepIndex) { this.stepIndex = Math.max(0, stepIndex); this.updatedAt = System.currentTimeMillis(); }
        public Map<String, Integer> getObjectiveCounters() { return objectiveCounters; }
        public int getCounter(String objKey) { return objectiveCounters.getOrDefault(objKey, 0); }
        public void setCounter(String objKey, int val) { objectiveCounters.put(objKey, Math.max(0, val)); this.updatedAt = System.currentTimeMillis(); }
        public String getChoiceKey() { return choiceKey; }
        public void setChoiceKey(String choiceKey) { this.choiceKey = choiceKey != null ? choiceKey : ""; this.updatedAt = System.currentTimeMillis(); }
        public long getStartedAt() { return startedAt; }
        public long getUpdatedAt() { return updatedAt; }
    }

    private final UUID playerId;
    private volatile boolean loaded = false;
    private final Map<String, QuestProgress> quests = new ConcurrentHashMap<>();
    private final Map<String, String> flags = new ConcurrentHashMap<>();
    private final Map<String, Integer> reputation = new ConcurrentHashMap<>();
    private final Set<String> memories = ConcurrentHashMap.newKeySet();
    private final Set<String> metChars = ConcurrentHashMap.newKeySet();
    private volatile String pinnedQuestId;

    public StoryPlayerState(UUID playerId) {
        this.playerId = playerId;
        this.reputation.put(FACTION_REBELLION, 0);
        this.reputation.put(FACTION_UNDERWORLD, 0);
        this.reputation.put(FACTION_IMPERIAL_HEAT, 0);
    }

    public UUID getPlayerId() { return playerId; }
    public boolean isLoaded() { return loaded; }
    public void setLoaded(boolean loaded) { this.loaded = loaded; }

    public Map<String, QuestProgress> getQuests() { return quests; }
    public Map<String, String> getFlags() { return flags; }
    public Map<String, Integer> getReputation() { return reputation; }
    public Set<String> getMemories() { return memories; }
    public Set<String> getMetChars() { return metChars; }

    public QuestProgress getQuest(String questId) {
        if (questId == null) return null;
        return quests.get(questId.toLowerCase(Locale.ROOT));
    }

    public boolean isQuestCompleted(String questId) {
        QuestProgress qp = getQuest(questId);
        return qp != null && "COMPLETED".equalsIgnoreCase(qp.getStatus());
    }

    public boolean isQuestActive(String questId) {
        QuestProgress qp = getQuest(questId);
        return qp != null && ("ACTIVE".equalsIgnoreCase(qp.getStatus()) || "READY".equalsIgnoreCase(qp.getStatus()));
    }

    public boolean isQuestReady(String questId) {
        QuestProgress qp = getQuest(questId);
        return qp != null && "READY".equalsIgnoreCase(qp.getStatus());
    }

    public boolean hasFlag(String key) {
        if (key == null) return false;
        String val = flags.get(key.toLowerCase(Locale.ROOT));
        return val != null && !val.isBlank() && !"false".equalsIgnoreCase(val);
    }

    public String getFlag(String key) {
        return key == null ? null : flags.get(key.toLowerCase(Locale.ROOT));
    }

    public int getRep(String factionId) {
        if (factionId == null) return 0;
        return reputation.getOrDefault(factionId.toLowerCase(Locale.ROOT), 0);
    }

    public String getPinnedQuestId() {
        if (pinnedQuestId != null && !isQuestCompleted(pinnedQuestId)) {
            return pinnedQuestId;
        }
        for (QuestProgress qp : quests.values()) {
            if ("READY".equalsIgnoreCase(qp.getStatus()) || "ACTIVE".equalsIgnoreCase(qp.getStatus())) {
                return qp.getQuestId();
            }
        }
        return null;
    }

    public void setPinnedQuestId(String pinnedQuestId) {
        this.pinnedQuestId = pinnedQuestId != null ? pinnedQuestId.toLowerCase(Locale.ROOT) : null;
    }
}
