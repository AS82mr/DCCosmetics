package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persistent Street Trust &amp; Beggar Economy profile store ({@code slums/trust.yml}).
 */
public class SlumsTrustStore {

    public enum TrustTier {
        OUTSIDER("Outsider", "&#94A3B8", 0),
        KNOWN_FACE("Known Face", "&#BAE6FD", 15),
        STREET_EAR("Street Ear", "&#34D399", 40),
        SYNDICATE_BLOOD("Syndicate Blood", "&#FBBF24", 80);

        private final String displayName;
        private final String hexColor;
        private final int minScore;

        TrustTier(String displayName, String hexColor, int minScore) {
            this.displayName = displayName;
            this.hexColor = hexColor;
            this.minScore = minScore;
        }

        public String displayName() { return displayName; }
        public String hexColor() { return hexColor; }
        public int minScore() { return minScore; }

        public static TrustTier fromScore(int score) {
            TrustTier match = OUTSIDER;
            for (TrustTier t : values()) {
                if (score >= t.minScore) match = t;
            }
            return match;
        }
    }

    public static final class TrustRecord {
        public String lastKnownName = "Drifter";
        public int score = 0;
        public int coinsTipped = 0;
        public int foodShared = 0;
        public long lastTipAtMs = 0L;
        public long lastRumorAtMs = 0L;
        public long lastAssaultAtMs = 0L;
    }

    private final DCCosmetics plugin;
    private final File file;
    private final Map<UUID, TrustRecord> records = new ConcurrentHashMap<>();
    private volatile boolean dirty = false;

    public SlumsTrustStore(DCCosmetics plugin) {
        this.plugin = plugin;
        this.file = new File(new File(plugin.getDataFolder(), "slums"), "trust.yml");
    }

    public void load() {
        records.clear();
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection playersSec = cfg.getConfigurationSection("players");
        if (playersSec == null) return;
        for (String key : playersSec.getKeys(false)) {
            UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            ConfigurationSection s = playersSec.getConfigurationSection(key);
            if (s == null) continue;
            TrustRecord rec = new TrustRecord();
            rec.lastKnownName = s.getString("name", "Drifter");
            rec.score = Math.max(0, s.getInt("score", 0));
            rec.coinsTipped = Math.max(0, s.getInt("coins_tipped", 0));
            rec.foodShared = Math.max(0, s.getInt("food_shared", 0));
            records.put(uuid, rec);
        }
        dirty = false;
    }

    public void saveIfDirty() {
        if (dirty) save();
    }

    public synchronized void save() {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();

        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<UUID, TrustRecord> e : records.entrySet()) {
            String path = "players." + e.getKey();
            TrustRecord r = e.getValue();
            cfg.set(path + ".name", r.lastKnownName);
            cfg.set(path + ".score", r.score);
            cfg.set(path + ".coins_tipped", r.coinsTipped);
            cfg.set(path + ".food_shared", r.foodShared);
        }
        try {
            cfg.save(file);
            dirty = false;
        } catch (IOException ex) {
            plugin.getLogger().warning("[SlumsTrustStore] Failed saving trust.yml: " + ex.getMessage());
        }
    }

    public TrustRecord getOrCreate(UUID playerId, @Nullable String playerName) {
        TrustRecord rec = records.computeIfAbsent(playerId, k -> new TrustRecord());
        if (playerName != null && !playerName.isBlank()) {
            rec.lastKnownName = playerName;
        }
        return rec;
    }

    public int getScore(UUID playerId) {
        TrustRecord r = records.get(playerId);
        return r != null ? r.score : 0;
    }

    public TrustTier getTier(UUID playerId) {
        return TrustTier.fromScore(getScore(playerId));
    }

    public TrustTier addScore(UUID playerId, @Nullable String playerName, int delta) {
        TrustRecord rec = getOrCreate(playerId, playerName);
        rec.score = Math.max(0, Math.min(500, rec.score + delta));
        dirty = true;
        return TrustTier.fromScore(rec.score);
    }

    public void setScore(UUID playerId, @Nullable String playerName, int value) {
        TrustRecord rec = getOrCreate(playerId, playerName);
        rec.score = Math.max(0, Math.min(500, value));
        dirty = true;
        save();
    }

    public void markDirty() {
        dirty = true;
    }

    public int getTrackedPlayerCount() {
        return records.size();
    }
}
