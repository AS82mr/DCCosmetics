package dc.dcessentials.modules.npc.state;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.database.DatabaseManager;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates per-player multi-arc Storyline state, flags, faction standing, and Abyssal memories
 * directly against {@link DatabaseManager} SQLite/MySQL v5 storage.
 */
public class StoryProgressStore {

    private final Map<UUID, StoryPlayerState> cache = new ConcurrentHashMap<>();

    public StoryPlayerState getState(Player player) {
        return player == null ? null : getState(player.getUniqueId());
    }

    public StoryPlayerState getState(UUID uuid) {
        if (uuid == null) return null;
        return cache.computeIfAbsent(uuid, this::loadFromDbOrCreate);
    }

    private StoryPlayerState loadFromDbOrCreate(UUID uuid) {
        StoryPlayerState state = new StoryPlayerState(uuid);
        DatabaseManager db = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getDatabaseManager() : null;
        if (db == null) {
            state.setLoaded(true);
            return state;
        }
        DatabaseManager.StoryPlayerSnapshot snap = db.loadStorySnapshotSync(uuid);
        applySnapshot(state, snap);
        state.setLoaded(true);
        return state;
    }

    public void preloadAsync(UUID uuid, Runnable onLoadedMainThread) {
        if (uuid == null) return;
        DatabaseManager db = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getDatabaseManager() : null;
        if (db == null) {
            getState(uuid);
            if (onLoadedMainThread != null) onLoadedMainThread.run();
            return;
        }
        db.loadStorySnapshot(uuid, snap -> {
            StoryPlayerState state = cache.computeIfAbsent(uuid, StoryPlayerState::new);
            applySnapshot(state, snap);
            state.setLoaded(true);
            if (onLoadedMainThread != null) onLoadedMainThread.run();
        });
    }

    private void applySnapshot(StoryPlayerState state, DatabaseManager.StoryPlayerSnapshot snap) {
        if (snap == null) return;
        state.getQuests().clear();
        for (DatabaseManager.StoryQuestRow row : snap.quests().values()) {
            state.getQuests().put(row.questId().toLowerCase(Locale.ROOT), new StoryPlayerState.QuestProgress(
                    row.questId(), row.status(), row.stepIndex(),
                    row.progressData(), row.choiceKey(), row.startedAt(), row.updatedAt()
            ));
        }
        state.getFlags().clear();
        state.getFlags().putAll(snap.flags());
        for (Map.Entry<String, Integer> e : snap.reputation().entrySet()) {
            state.getReputation().put(e.getKey(), e.getValue());
        }
        state.getMemories().clear();
        state.getMemories().addAll(snap.memories());
        state.getMetChars().clear();
        state.getMetChars().addAll(snap.metChars());
    }

    public void persistQuest(UUID uuid, StoryPlayerState.QuestProgress qp) {
        if (uuid == null || qp == null) return;
        DatabaseManager db = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getDatabaseManager() : null;
        if (db != null) {
            db.saveStoryQuest(uuid, new DatabaseManager.StoryQuestRow(
                    qp.getQuestId(), qp.getStatus(), qp.getStepIndex(),
                    qp.encodeProgress(), qp.getChoiceKey(), qp.getStartedAt(), qp.getUpdatedAt()
            ));
        }
    }

    public void setFlag(UUID uuid, String key, String value) {
        if (uuid == null || key == null) return;
        StoryPlayerState state = getState(uuid);
        String normKey = key.toLowerCase(Locale.ROOT);
        String normVal = value != null ? value : "true";
        state.getFlags().put(normKey, normVal);
        DatabaseManager db = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getDatabaseManager() : null;
        if (db != null) {
            db.saveStoryFlag(uuid, normKey, normVal);
        }
    }

    public int adjustReputation(UUID uuid, String factionId, int delta) {
        if (uuid == null || factionId == null) return 0;
        StoryPlayerState state = getState(uuid);
        String key = factionId.toLowerCase(Locale.ROOT);
        int next = state.getRep(key) + delta;
        if (StoryPlayerState.FACTION_IMPERIAL_HEAT.equals(key)) {
            next = Math.max(0, Math.min(1000, next));
        }
        state.getReputation().put(key, next);
        DatabaseManager db = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getDatabaseManager() : null;
        if (db != null) {
            db.saveStoryReputation(uuid, key, next);
        }
        return next;
    }

    public boolean unlockMemory(UUID uuid, String shardId) {
        if (uuid == null || shardId == null) return false;
        StoryPlayerState state = getState(uuid);
        String key = shardId.toLowerCase(Locale.ROOT);
        boolean added = state.getMemories().add(key);
        if (added) {
            DatabaseManager db = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getDatabaseManager() : null;
            if (db != null) db.saveStoryMemory(uuid, key, true);
        }
        return added;
    }

    public boolean markMet(UUID uuid, String charId) {
        if (uuid == null || charId == null) return false;
        StoryPlayerState state = getState(uuid);
        String key = charId.toLowerCase(Locale.ROOT);
        boolean added = state.getMetChars().add(key);
        if (added) {
            DatabaseManager db = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getDatabaseManager() : null;
            if (db != null) db.saveStoryMet(uuid, key);
        }
        return added;
    }

    public void resetPlayer(UUID uuid, boolean keepMemories) {
        if (uuid == null) return;
        StoryPlayerState state = getState(uuid);
        state.getQuests().clear();
        state.getFlags().clear();
        state.getReputation().put(StoryPlayerState.FACTION_REBELLION, 0);
        state.getReputation().put(StoryPlayerState.FACTION_UNDERWORLD, 0);
        state.getReputation().put(StoryPlayerState.FACTION_IMPERIAL_HEAT, 0);
        state.getMetChars().clear();
        state.setPinnedQuestId(null);
        if (!keepMemories) {
            state.getMemories().clear();
        }
        DatabaseManager db = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getDatabaseManager() : null;
        if (db != null) {
            db.wipeStoryProgress(uuid, keepMemories);
        }
    }

    public void unload(UUID uuid) {
        if (uuid != null) cache.remove(uuid);
    }
}
