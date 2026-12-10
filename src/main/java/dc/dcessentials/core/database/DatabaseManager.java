package dc.dcessentials.core.database;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.KeystoneSnapshot;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.logging.Logger;

public class DatabaseManager {

    private final Logger log = DCCosmetics.getInstance().getLogger();
    private final boolean sandboxMode;
    private Connection connection;
    private boolean useMySQL = false;
    private File sqliteFile;
    private String host, port, database, username, password;
    private volatile Thread dbWorkerThread;
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "DCEssentials-DB-Worker");
        t.setDaemon(true);
        dbWorkerThread = t;
        return t;
    });

    // Fast in-memory cache for DCNPC questline to eliminate Skript database bottlenecks
    private final Map<UUID, Integer> questIndexCache = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> metNpcsCache = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> claimedStagesCache = new ConcurrentHashMap<>();

    public DatabaseManager() {
        this.sandboxMode = false;
    }

    /**
     * Isolated standalone SQLite constructor used for cloned-DB sandbox diagnostics.
     */
    public DatabaseManager(File standaloneSqliteFile) {
        this.sandboxMode = true;
        this.useMySQL = false;
        this.sqliteFile = standaloneSqliteFile;
    }

    private boolean isBlockedProductionSandboxUuid(UUID uuid) {
        return !sandboxMode && dc.dcessentials.modules.diagnostics.SandboxContext.isSandboxUuid(uuid);
    }

    public File getSqliteFile() {
        return sqliteFile;
    }

    public void executeAsync(Runnable task) {
        if (dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    /**
     * Drains all previously submitted async database tasks on the worker executor so a
     * synchronous write never gets overwritten later by an older queued async write.
     */
    public boolean flushAsyncWrites(long timeoutMs) {
        if (dbExecutor.isShutdown() || Thread.currentThread() == dbWorkerThread) {
            return true;
        }
        try {
            dbExecutor.submit(() -> {}).get(Math.max(100L, timeoutMs), TimeUnit.MILLISECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Initializes an isolated SQLite connection pointed strictly at {@code sqliteFile}
     * without touching live server plugin configuration or MySQL migration logic.
     */
    public synchronized void initStandaloneSqlite() {
        this.useMySQL = false;
        if (sqliteFile != null && sqliteFile.getParentFile() != null && !sqliteFile.getParentFile().exists()) {
            sqliteFile.getParentFile().mkdirs();
        }
        connect();
        createTables();
    }

    /**
     * Creates a consistent snapshot of the live SQLite database into {@code destinationFile}
     * using SQLite {@code VACUUM INTO} (safe while WAL mode is active), falling back to a
     * WAL checkpoint + file copy if needed. Never modifies {@code destinationFile} in-place on source.
     */
    public synchronized boolean cloneSqliteToSandbox(File destinationFile) {
        if (destinationFile == null || useMySQL || sqliteFile == null || !sqliteFile.exists()) {
            return false;
        }
        try {
            if (destinationFile.getParentFile() != null && !destinationFile.getParentFile().exists()) {
                destinationFile.getParentFile().mkdirs();
            }
            if (destinationFile.exists()) {
                destinationFile.delete();
            }
            // Remove stale WAL/SHM sidecars for previous sandbox snapshot if present
            new File(destinationFile.getAbsolutePath() + "-wal").delete();
            new File(destinationFile.getAbsolutePath() + "-shm").delete();

            String escapedPath = destinationFile.getAbsolutePath().replace("'", "''");
            try (Statement st = getConnection().createStatement()) {
                st.execute("PRAGMA wal_checkpoint(PASSIVE);");
                st.execute("VACUUM INTO '" + escapedPath + "';");
                return destinationFile.exists() && destinationFile.length() > 0L;
            } catch (SQLException vacuumEx) {
                log.info("[Database] VACUUM INTO unavailable (" + vacuumEx.getMessage() + "); falling back to checkpoint copy.");
                try (Statement st = getConnection().createStatement()) {
                    st.execute("PRAGMA wal_checkpoint(TRUNCATE);");
                } catch (SQLException ignored) {}
                Files.copy(sqliteFile.toPath(), destinationFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return destinationFile.exists();
            }
        } catch (Throwable t) {
            log.warning("[Database] Failed cloning SQLite to sandbox (" + destinationFile.getName() + "): " + t.getMessage());
            return false;
        }
    }

    public void init() {
        var mainCfg = DCCosmetics.getInstance().getConfig();
        if (mainCfg.isConfigurationSection("database") || mainCfg.isConfigurationSection("mysql")) {
            boolean isMysql = "mysql".equalsIgnoreCase(mainCfg.getString("database.type", "sqlite"))
                    || mainCfg.getBoolean("database.mysql.enabled", false)
                    || mainCfg.getBoolean("mysql.enabled", false);
            this.useMySQL = isMysql;
            String prefix = mainCfg.isConfigurationSection("database.mysql") ? "database.mysql." : (mainCfg.isConfigurationSection("database") ? "database." : "mysql.");
            this.host = mainCfg.getString(prefix + "host", "localhost");
            this.port = mainCfg.getString(prefix + "port", "3306");
            this.database = mainCfg.getString(prefix + "database", "dragoncote");
            this.username = mainCfg.getString(prefix + "username", "root");
            this.password = mainCfg.getString(prefix + "password", "");
        } else {
            File dbConfigFile = new File(DCCosmetics.getInstance().getDataFolder(), "database.yml");
            if (dbConfigFile.exists()) {
                YamlConfiguration config = YamlConfiguration.loadConfiguration(dbConfigFile);
                this.useMySQL = config.getBoolean("mysql.enabled", false);
                this.host = config.getString("mysql.host", "localhost");
                this.port = config.getString("mysql.port", "3306");
                this.database = config.getString("mysql.database", "dragoncote");
                this.username = config.getString("mysql.username", "root");
                this.password = config.getString("mysql.password", "");
            } else {
                this.useMySQL = false;
            }
        }

        resolveSqliteFile();
        connect();
        createTables();
        if (useMySQL) {
            migrateSqliteToMySqlIfNeeded();
        }
    }

    public boolean isMySQL() {
        return useMySQL;
    }

    private String ddlSuffix() {
        return useMySQL ? " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4" : "";
    }

    private void resolveSqliteFile() {
        File dataFolder = DCCosmetics.getInstance().getDataFolder();
        String relPath = DCCosmetics.getInstance().getConfig().getString("database.sqlite.file", "data/database.db");
        if (relPath == null || relPath.isBlank()) {
            relPath = "data/database.db";
        }
        File dbFile = new File(dataFolder, relPath);
        if (dbFile.getParentFile() != null && !dbFile.getParentFile().exists()) {
            dbFile.getParentFile().mkdirs();
        }

        // Seamless migration from legacy root data.db if present
        File legacyDb = new File(dataFolder, "data.db");
        if (legacyDb.exists() && !dbFile.exists()) {
            legacyDb.renameTo(dbFile);
        }
        if (!dbFile.exists() && legacyDb.exists()) {
            dbFile = legacyDb;
        }
        // Remove empty 0-byte root database.db stub if present
        File rootStub = new File(dataFolder, "database.db");
        if (!dbFile.equals(rootStub) && rootStub.exists() && rootStub.length() == 0L) {
            rootStub.delete();
        }
        this.sqliteFile = dbFile;
    }

    private void connect() {
        try {
            if (useMySQL) {
                String url = "jdbc:mysql://" + host + ":" + port + "/" + database
                        + "?useSSL=false&allowPublicKeyRetrieval=true&autoReconnect=true&useUnicode=true&characterEncoding=utf8";
                connection = DriverManager.getConnection(url, username, password);
                log.info("[Database] Connected successfully to MySQL database: " + database);
            } else {
                if (sqliteFile == null) {
                    resolveSqliteFile();
                }
                String url = "jdbc:sqlite:" + sqliteFile.getAbsolutePath();
                connection = DriverManager.getConnection(url);
                try (Statement pragma = connection.createStatement()) {
                    pragma.execute("PRAGMA journal_mode=WAL;");
                    pragma.execute("PRAGMA synchronous=NORMAL;");
                    pragma.execute("PRAGMA busy_timeout=5000;");
                } catch (SQLException ignored) {}
                log.info("[Database] Connected successfully to local SQLite storage (" + sqliteFile.getName() + ", WAL mode).");
            }
        } catch (SQLException e) {
            log.severe("[Database] Connection failed: " + e.getMessage());
        }
    }

    public synchronized Connection getConnection() throws SQLException {
        boolean needsReconnect = (connection == null || connection.isClosed());
        if (!needsReconnect && useMySQL) {
            try {
                if (!connection.isValid(2)) {
                    needsReconnect = true;
                }
            } catch (SQLException e) {
                needsReconnect = true;
            }
        }
        if (needsReconnect) {
            if (connection != null) {
                try { connection.close(); } catch (SQLException ignored) {}
            }
            connect();
        }
        return connection;
    }

    private void createTables() {
        try (Statement s = getConnection().createStatement()) {
            // 1. Keystones
            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_keystones (" +
                    "uuid VARCHAR(36) PRIMARY KEY, " +
                    "tier VARCHAR(16), " +
                    "energy INT, " +
                    "heat INT, " +
                    "shield_until BIGINT)");

            // 2. RNG Player selections & XP
            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_rng_player (" +
                    "uuid VARCHAR(36), " +
                    "category VARCHAR(32), " +
                    "selected_drop VARCHAR(64), " +
                    "rng_xp INT, " +
                    "PRIMARY KEY(uuid, category))");

            // 3. Pity Player tiers & XP
            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_pity_player (" +
                    "uuid VARCHAR(36), " +
                    "category VARCHAR(32), " +
                    "current_tier INT, " +
                    "pity_xp INT, " +
                    "PRIMARY KEY(uuid, category))");

            // 4. DCNPC Questline Persistence
            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_quest_progress (" +
                    "uuid VARCHAR(36) PRIMARY KEY, " +
                    "quest_index INT, " +
                    "active_node VARCHAR(64), " +
                    "met_npcs TEXT, " +
                    "claimed_stages TEXT)");

            // 5. Item Tracking Ledger (replaces monolithic item_tracker_ledger.yml)
            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_item_tracking (" +
                    "instance_uuid VARCHAR(36) PRIMARY KEY, " +
                    "item_id VARCHAR(64) NOT NULL, " +
                    "user_uuid VARCHAR(36), " +
                    "user_name VARCHAR(64), " +
                    "location_type VARCHAR(32) NOT NULL, " +
                    "world VARCHAR(64), " +
                    "x INT, " +
                    "y INT, " +
                    "z INT, " +
                    "vault_number INT, " +
                    "amount INT, " +
                    "last_seen BIGINT)");
            try {
                s.executeUpdate("CREATE INDEX IF NOT EXISTS idx_dce_tracking_item ON dce_item_tracking(item_id)");
                s.executeUpdate("CREATE INDEX IF NOT EXISTS idx_dce_tracking_user ON dce_item_tracking(user_uuid)");
            } catch (SQLException ignored) {}

            // 6. DCEPet Player Persistence Table
            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_pets_player (" +
                    "uuid VARCHAR(36) PRIMARY KEY, " +
                    "active_pet_id VARCHAR(64), " +
                    "visibility_mode VARCHAR(16) NOT NULL DEFAULT 'ALL', " +
                    "auto_cast INT NOT NULL DEFAULT 1, " +
                    "pets_data TEXT, " +
                    "allies_data TEXT)");

            // 7. Keystone v2 Schema Migration & Additional Tables (Section 5.1)
            if (!useMySQL && !hasColumn("dce_keystones", "micro")) {
                backupSqliteBeforeV2Migration(s);
            }
            ensureColumn("dce_keystones", "micro", "ALTER TABLE dce_keystones ADD COLUMN micro INT NOT NULL DEFAULT 0");
            ensureColumn("dce_keystones", "overloaded", "ALTER TABLE dce_keystones ADD COLUMN overloaded INT NOT NULL DEFAULT 0");
            ensureColumn("dce_keystones", "updated_at", "ALTER TABLE dce_keystones ADD COLUMN updated_at BIGINT NOT NULL DEFAULT 0");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_meta (" +
                    "k VARCHAR(32) PRIMARY KEY, " +
                    "v VARCHAR(64))");
            s.executeUpdate("REPLACE INTO dce_meta (k, v) VALUES ('schema_version', '2')");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_player_settings (" +
                    "uuid VARCHAR(36) PRIMARY KEY, " +
                    "tooltip_mode VARCHAR(10) NOT NULL DEFAULT 'COMPACT')");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_cube_drops (" +
                    "uuid VARCHAR(36), " +
                    "hour_bucket BIGINT, " +
                    "n INT, " +
                    "PRIMARY KEY(uuid, hour_bucket))");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_clearance_player (" +
                    "uuid VARCHAR(36) PRIMARY KEY, " +
                    "total_dc_xp INT NOT NULL DEFAULT 0, " +
                    "clearance_level INT NOT NULL DEFAULT 1, " +
                    "highest_rewarded_level INT NOT NULL DEFAULT 1, " +
                    "updated_at BIGINT NOT NULL DEFAULT 0)");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_progression_feats (" +
                    "uuid VARCHAR(36), " +
                    "feat_key VARCHAR(96), " +
                    "best_value INT NOT NULL DEFAULT 0, " +
                    "xp_granted INT NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(uuid, feat_key))");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_forge_player (" +
                    "uuid VARCHAR(36) PRIMARY KEY, " +
                    "unlocked_bays INT NOT NULL DEFAULT 3, " +
                    "total_forged INT NOT NULL DEFAULT 0, " +
                    "updated_at BIGINT NOT NULL DEFAULT 0)");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_forge_slots (" +
                    "uuid VARCHAR(36) NOT NULL, " +
                    "bay_index INT NOT NULL, " +
                    "recipe_id VARCHAR(64), " +
                    "status VARCHAR(16) NOT NULL DEFAULT 'IDLE', " +
                    "started_at BIGINT NOT NULL DEFAULT 0, " +
                    "ends_at BIGINT NOT NULL DEFAULT 0, " +
                    "total_duration_ms BIGINT NOT NULL DEFAULT 0, " +
                    "fuel_boost_ms BIGINT NOT NULL DEFAULT 0, " +
                    "input_item_b64 TEXT, " +
                    "PRIMARY KEY(uuid, bay_index))");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_bastions (" +
                    "id VARCHAR(64) PRIMARY KEY, " +
                    "guild_id VARCHAR(64) NOT NULL, " +
                    "guild_name VARCHAR(64), " +
                    "claim_id BIGINT NOT NULL DEFAULT -1, " +
                    "world VARCHAR(64), " +
                    "min_x INT, max_x INT, min_z INT, max_z INT, " +
                    "core_x INT, core_y INT, core_z INT, " +
                    "core_level INT NOT NULL DEFAULT 1, " +
                    "core_hp DOUBLE NOT NULL DEFAULT 1500, " +
                    "rebuild_until BIGINT NOT NULL DEFAULT 0, " +
                    "conquer_cooldown_until BIGINT NOT NULL DEFAULT 0, " +
                    "dominion_until BIGINT NOT NULL DEFAULT 0, " +
                    "test_bastion INT NOT NULL DEFAULT 0, " +
                    "created_at BIGINT NOT NULL DEFAULT 0)");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_bastion_nodes (" +
                    "node_id VARCHAR(36) PRIMARY KEY, " +
                    "bastion_id VARCHAR(64) NOT NULL, " +
                    "node_type VARCHAR(32) NOT NULL, " +
                    "world VARCHAR(64), " +
                    "x INT, y INT, z INT, " +
                    "hp DOUBLE, max_hp DOUBLE, " +
                    "powered INT NOT NULL DEFAULT 0, " +
                    "stored_coins DOUBLE NOT NULL DEFAULT 0, " +
                    "stored_micro INT NOT NULL DEFAULT 0, " +
                    "stored_embers INT NOT NULL DEFAULT 0)");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_frontier_leases (" +
                    "claim_id BIGINT PRIMARY KEY, " +
                    "owner_uuid VARCHAR(36), " +
                    "world VARCHAR(64), " +
                    "first_seen_at BIGINT NOT NULL DEFAULT 0, " +
                    "last_warn_at BIGINT NOT NULL DEFAULT 0)" + ddlSuffix());

            // 8. Unified Events, Guild Progression & Casino Room-Service Tables (v3)
            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_casino_vip_players (" +
                    "uuid VARCHAR(36) PRIMARY KEY, " +
                    "honorific VARCHAR(32) NOT NULL DEFAULT 'sir', " +
                    "aura VARCHAR(32) NOT NULL DEFAULT 'gold', " +
                    "lounge_speed INT NOT NULL DEFAULT 1, " +
                    "last_elixir BIGINT NOT NULL DEFAULT 0, " +
                    "butler_staff_id VARCHAR(64) DEFAULT '', " +
                    "club_staff_id VARCHAR(64) DEFAULT '', " +
                    "club_nickname VARCHAR(32) NOT NULL DEFAULT 'babe', " +
                    "club_aura VARCHAR(32) NOT NULL DEFAULT 'neon_rose', " +
                    "club_speed INT NOT NULL DEFAULT 1, " +
                    "last_club_shot BIGINT NOT NULL DEFAULT 0, " +
                    "updated_at BIGINT NOT NULL DEFAULT 0)" + ddlSuffix());
            ensureColumn("dce_casino_vip_players", "butler_staff_id",
                    "ALTER TABLE dce_casino_vip_players ADD COLUMN butler_staff_id VARCHAR(64) DEFAULT ''");
            ensureColumn("dce_casino_vip_players", "club_staff_id",
                    "ALTER TABLE dce_casino_vip_players ADD COLUMN club_staff_id VARCHAR(64) DEFAULT ''");
            ensureColumn("dce_casino_vip_players", "club_nickname",
                    "ALTER TABLE dce_casino_vip_players ADD COLUMN club_nickname VARCHAR(32) NOT NULL DEFAULT 'babe'");
            ensureColumn("dce_casino_vip_players", "club_aura",
                    "ALTER TABLE dce_casino_vip_players ADD COLUMN club_aura VARCHAR(32) NOT NULL DEFAULT 'neon_rose'");
            ensureColumn("dce_casino_vip_players", "club_speed",
                    "ALTER TABLE dce_casino_vip_players ADD COLUMN club_speed INT NOT NULL DEFAULT 1");
            ensureColumn("dce_casino_vip_players", "last_club_shot",
                    "ALTER TABLE dce_casino_vip_players ADD COLUMN last_club_shot BIGINT NOT NULL DEFAULT 0");

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_guild_progression (" +
                    "guild_id VARCHAR(64) PRIMARY KEY, " +
                    "xp BIGINT NOT NULL DEFAULT 0, " +
                    "updated_at BIGINT NOT NULL DEFAULT 0)" + ddlSuffix());

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_casino_butler_orders (" +
                    "order_uuid VARCHAR(36) PRIMARY KEY, " +
                    "player_uuid VARCHAR(36) NOT NULL, " +
                    "player_name VARCHAR(64), " +
                    "section VARCHAR(16) NOT NULL DEFAULT 'STANDARD', " +
                    "station_id VARCHAR(64), " +
                    "item_id VARCHAR(64) NOT NULL, " +
                    "item_name VARCHAR(128), " +
                    "quantity INT NOT NULL DEFAULT 1, " +
                    "total_cost DOUBLE NOT NULL DEFAULT 0, " +
                    "ordered_at BIGINT NOT NULL DEFAULT 0)" + ddlSuffix());
            try {
                s.executeUpdate("CREATE INDEX idx_dce_butler_player ON dce_casino_butler_orders(player_uuid)");
            } catch (SQLException ignored) {}

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_casino_dancer_tips (" +
                    "uuid VARCHAR(36) PRIMARY KEY, " +
                    "player_name VARCHAR(64), " +
                    "total_tipped DOUBLE NOT NULL DEFAULT 0, " +
                    "tip_count INT NOT NULL DEFAULT 0, " +
                    "largest_tip DOUBLE NOT NULL DEFAULT 0, " +
                    "last_pole_id VARCHAR(64), " +
                    "updated_at BIGINT NOT NULL DEFAULT 0)" + ddlSuffix());
            try {
                s.executeUpdate("CREATE INDEX idx_dce_dancer_tips_total ON dce_casino_dancer_tips(total_tipped)");
            } catch (SQLException ignored) {}

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_casino_dancer_pole_tips (" +
                    "pole_id VARCHAR(64) NOT NULL, " +
                    "player_uuid VARCHAR(36) NOT NULL, " +
                    "player_name VARCHAR(64), " +
                    "total_tipped DOUBLE NOT NULL DEFAULT 0, " +
                    "tip_count INT NOT NULL DEFAULT 0, " +
                    "largest_tip DOUBLE NOT NULL DEFAULT 0, " +
                    "updated_at BIGINT NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(pole_id, player_uuid))" + ddlSuffix());
            try {
                s.executeUpdate("CREATE INDEX idx_dce_dancer_pole_total ON dce_casino_dancer_pole_tips(pole_id, total_tipped)");
            } catch (SQLException ignored) {}

            // 13. Abyssal Dimension Persistence (isolated inventories, mirrors, anchors & toggle state)
            String bigText = useMySQL ? "MEDIUMTEXT" : "TEXT";
            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_abyssal_players (" +
                    "uuid VARCHAR(36) PRIMARY KEY, " +
                    "mode VARCHAR(16) NOT NULL DEFAULT 'REAL_WORLD', " +
                    "real_inv " + bigText + ", " +
                    "abyssal_inv " + bigText + ", " +
                    "transfer_stash " + bigText + ", " +
                    "discovered_mirrors TEXT, " +
                    "return_world VARCHAR(64), " +
                    "return_x DOUBLE NOT NULL DEFAULT 0, " +
                    "return_y DOUBLE NOT NULL DEFAULT 0, " +
                    "return_z DOUBLE NOT NULL DEFAULT 0, " +
                    "return_yaw FLOAT NOT NULL DEFAULT 0, " +
                    "return_pitch FLOAT NOT NULL DEFAULT 0, " +
                    "updated_at BIGINT NOT NULL DEFAULT 0)" + ddlSuffix());

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_abyssal_state (" +
                    "state_key VARCHAR(64) PRIMARY KEY, " +
                    "state_value " + bigText + ", " +
                    "updated_at BIGINT NOT NULL DEFAULT 0)" + ddlSuffix());

            // 14. DCNPC v2 Multi-Arc Storyline, Choices, Faction Reputation & Memory Persistence (v5)
            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_story_quests (" +
                    "uuid VARCHAR(36) NOT NULL, " +
                    "quest_id VARCHAR(96) NOT NULL, " +
                    "status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE', " +
                    "step_index INT NOT NULL DEFAULT 0, " +
                    "progress_data TEXT, " +
                    "choice_key VARCHAR(64), " +
                    "started_at BIGINT NOT NULL DEFAULT 0, " +
                    "updated_at BIGINT NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(uuid, quest_id))" + ddlSuffix());

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_story_flags (" +
                    "uuid VARCHAR(36) NOT NULL, " +
                    "flag_key VARCHAR(96) NOT NULL, " +
                    "flag_value VARCHAR(255) NOT NULL DEFAULT 'true', " +
                    "updated_at BIGINT NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(uuid, flag_key))" + ddlSuffix());

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_story_reputation (" +
                    "uuid VARCHAR(36) NOT NULL, " +
                    "faction_id VARCHAR(32) NOT NULL, " +
                    "standing INT NOT NULL DEFAULT 0, " +
                    "updated_at BIGINT NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(uuid, faction_id))" + ddlSuffix());

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_story_memories (" +
                    "uuid VARCHAR(36) NOT NULL, " +
                    "shard_id VARCHAR(64) NOT NULL, " +
                    "unlocked_at BIGINT NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(uuid, shard_id))" + ddlSuffix());

            s.executeUpdate("CREATE TABLE IF NOT EXISTS dce_story_met (" +
                    "uuid VARCHAR(36) NOT NULL, " +
                    "char_id VARCHAR(64) NOT NULL, " +
                    "first_met_at BIGINT NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(uuid, char_id))" + ddlSuffix());

            s.executeUpdate("REPLACE INTO dce_meta (k, v) VALUES ('schema_version', '5')");
            log.info("[Database] All core tables (schema v5) verified and ready.");
        } catch (SQLException e) {
            log.warning("[Database] Error creating database tables: " + e.getMessage());
        }
    }

    private void backupSqliteBeforeV2Migration(Statement s) {
        try {
            s.execute("PRAGMA wal_checkpoint(TRUNCATE);");
        } catch (SQLException ignored) {}
        try {
            File dataDir = new File(DCCosmetics.getInstance().getDataFolder(), "data");
            File dbFile = new File(dataDir, "database.db");
            if (!dbFile.exists()) return;
            File backupDir = new File(dataDir, "backup");
            if (!backupDir.exists()) backupDir.mkdirs();
            File dest = new File(backupDir, "database-pre-v2-" + System.currentTimeMillis() + ".db");
            Files.copy(dbFile.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            log.info("[Database] Created pre-v2 SQLite backup at " + dest.getAbsolutePath());
        } catch (Exception e) {
            log.warning("[Database] Failed to create pre-v2 SQLite backup: " + e.getMessage());
        }
    }

    public synchronized boolean hasColumn(String table, String column) {
        try {
            DatabaseMetaData meta = getConnection().getMetaData();
            try (ResultSet rs = meta.getColumns(null, null, table, null)) {
                while (rs.next()) {
                    String colName = rs.getString("COLUMN_NAME");
                    if (colName != null && colName.equalsIgnoreCase(column)) {
                        return true;
                    }
                }
            }
        } catch (SQLException e) {
            log.warning("[Database] Error checking column " + table + "." + column + ": " + e.getMessage());
        }
        return false;
    }

    public synchronized void ensureColumn(String table, String column, String ddl) {
        if (hasColumn(table, column)) return;
        try (Statement s = getConnection().createStatement()) {
            s.executeUpdate(ddl);
            log.info("[Database] Applied schema migration: " + ddl);
        } catch (SQLException e) {
            log.warning("[Database] Error applying migration (" + ddl + "): " + e.getMessage());
        }
    }

    // =========================================================================
    // KEYSTONE ASYNC PERSISTENCE (v2 Snapshot Architecture)
    // =========================================================================

    public void loadKeystoneSnapshot(UUID uuid, Consumer<Optional<KeystoneSnapshot>> callbackMainThread) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) {
            if (callbackMainThread != null) callbackMainThread.accept(Optional.empty());
            return;
        }
        executeAsync(() -> {
            Optional<KeystoneSnapshot> result = Optional.empty();
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "SELECT tier, energy, micro, heat, overloaded, shield_until, updated_at FROM dce_keystones WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            KeystoneSnapshot snap = new KeystoneSnapshot(
                                    uuid,
                                    KeystoneTier.fromString(rs.getString("tier")),
                                    rs.getInt("energy"),
                                    rs.getInt("micro"),
                                    rs.getInt("heat"),
                                    rs.getInt("overloaded") != 0,
                                    rs.getLong("shield_until"),
                                    rs.getLong("updated_at")
                            );
                            result = Optional.of(snap);
                        }
                    }
                } catch (SQLException e) {
                    log.warning("[Database] Error loading Keystone snapshot: " + e.getMessage());
                }
            }
            if (callbackMainThread != null) {
                final Optional<KeystoneSnapshot> finalResult = result;
                if (DCCosmetics.getInstance().isEnabled() && !Bukkit.isPrimaryThread()) {
                    Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> callbackMainThread.accept(finalResult));
                } else {
                    callbackMainThread.accept(finalResult);
                }
            }
        });
    }

    public void saveKeystoneSnapshot(KeystoneSnapshot snap) {
        if (snap == null) return;
        executeAsync(() -> writeKeystoneSnapshotSync(snap));
    }

    public void saveKeystoneSnapshotsBatch(Collection<KeystoneSnapshot> snapshots, boolean sync) {
        if (snapshots == null || snapshots.isEmpty()) return;
        List<KeystoneSnapshot> copy = new ArrayList<>();
        for (KeystoneSnapshot snap : snapshots) {
            if (snap != null && !isBlockedProductionSandboxUuid(snap.uuid())) {
                copy.add(snap);
            }
        }
        if (copy.isEmpty()) return;
        Runnable task = () -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(keystoneUpsertSql())) {
                    for (KeystoneSnapshot snap : copy) {
                        bindSnapshot(ps, snap);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving Keystone snapshot batch: " + e.getMessage());
                }
            }
        };
        if (sync || dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            if (sync) {
                flushAsyncWrites(3000L);
            }
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    private synchronized void writeKeystoneSnapshotSync(KeystoneSnapshot snap) {
        if (snap == null || isBlockedProductionSandboxUuid(snap.uuid())) return;
        try (PreparedStatement ps = getConnection().prepareStatement(keystoneUpsertSql())) {
            bindSnapshot(ps, snap);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warning("[Database] Error saving Keystone snapshot: " + e.getMessage());
        }
    }

    private String keystoneUpsertSql() {
        if (useMySQL) {
            return "INSERT INTO dce_keystones (uuid, tier, energy, micro, heat, overloaded, shield_until, updated_at) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE " +
                    "tier = IF(VALUES(updated_at) >= updated_at, VALUES(tier), tier), " +
                    "energy = IF(VALUES(updated_at) >= updated_at, VALUES(energy), energy), " +
                    "micro = IF(VALUES(updated_at) >= updated_at, VALUES(micro), micro), " +
                    "heat = IF(VALUES(updated_at) >= updated_at, VALUES(heat), heat), " +
                    "overloaded = IF(VALUES(updated_at) >= updated_at, VALUES(overloaded), overloaded), " +
                    "shield_until = IF(VALUES(updated_at) >= updated_at, VALUES(shield_until), shield_until), " +
                    "updated_at = GREATEST(updated_at, VALUES(updated_at))";
        }
        return "INSERT INTO dce_keystones (uuid, tier, energy, micro, heat, overloaded, shield_until, updated_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET " +
                "tier = excluded.tier, energy = excluded.energy, micro = excluded.micro, heat = excluded.heat, " +
                "overloaded = excluded.overloaded, shield_until = excluded.shield_until, updated_at = excluded.updated_at " +
                "WHERE excluded.updated_at >= dce_keystones.updated_at";
    }

    private void bindSnapshot(PreparedStatement ps, KeystoneSnapshot snap) throws SQLException {
        ps.setString(1, snap.uuid().toString());
        ps.setString(2, snap.tier() != null ? snap.tier().name() : KeystoneTier.NONE.name());
        ps.setInt(3, snap.energy());
        ps.setInt(4, snap.micro());
        ps.setInt(5, snap.heat());
        ps.setInt(6, snap.overloaded() ? 1 : 0);
        ps.setLong(7, snap.shieldUntil());
        ps.setLong(8, snap.updatedAt());
    }

    public void loadKeystoneProfile(KeystoneProfile profile) {
        loadKeystoneProfile(profile, null);
    }

    public void loadKeystoneProfile(KeystoneProfile profile, Runnable onCompleteMainThread) {
        loadKeystoneSnapshot(profile.getUuid(), opt -> {
            opt.ifPresent(profile::applySnapshot);
            profile.setLoaded(true);
            if (onCompleteMainThread != null) {
                onCompleteMainThread.run();
            }
        });
    }

    public void saveKeystoneProfile(KeystoneProfile profile) {
        if (profile == null) return;
        KeystoneSnapshot snap = profile.toSnapshot();
        profile.setDirty(false);
        saveKeystoneSnapshot(snap);
    }

    public void loadPlayerTooltipMode(UUID uuid, Consumer<String> callback) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) {
            if (callback != null) callback.accept("COMPACT");
            return;
        }
        executeAsync(() -> {
            String mode = "COMPACT";
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "SELECT tooltip_mode FROM dce_player_settings WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            String val = rs.getString("tooltip_mode");
                            if (val != null && !val.isBlank()) {
                                mode = val.toUpperCase(Locale.ROOT);
                            }
                        }
                    }
                } catch (SQLException e) {
                    log.warning("[Database] Error loading player tooltip_mode: " + e.getMessage());
                }
            }
            if (callback != null) {
                callback.accept(mode);
            }
        });
    }

    public void savePlayerTooltipMode(UUID uuid, String mode) {
        if (uuid == null || mode == null || isBlockedProductionSandboxUuid(uuid)) return;
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_player_settings (uuid, tooltip_mode) VALUES (?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, mode.toUpperCase(Locale.ROOT));
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving player tooltip_mode: " + e.getMessage());
                }
            }
        });
    }

    public void loadRngPlayer(UUID uuid, dc.dcessentials.modules.rng.RngManager rng) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) return;
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "SELECT category, selected_drop, rng_xp FROM dce_rng_player WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String cat = rs.getString("category");
                            String sel = rs.getString("selected_drop");
                            int xp = rs.getInt("rng_xp");
                            rng.setInitialState(uuid, cat, sel, xp);
                        }
                    }
                } catch (SQLException e) {
                    log.warning("[Database] Error loading RNG state: " + e.getMessage());
                }
            }
        });
    }

    public void saveRngPlayer(UUID uuid, String category, String selectedDrop, int rngXp) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) return;
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_rng_player (uuid, category, selected_drop, rng_xp) VALUES (?, ?, ?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, category);
                    ps.setString(3, selectedDrop != null ? selectedDrop : "none");
                    ps.setInt(4, rngXp);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving RNG state: " + e.getMessage());
                }
            }
        });
    }

    public void loadPityPlayer(UUID uuid, dc.dcessentials.modules.pity.PityManager pity) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) return;
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "SELECT category, pity_xp FROM dce_pity_player WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String cat = rs.getString("category");
                            int counter = rs.getInt("pity_xp");
                            pity.setInitialCounter(uuid, cat, counter);
                        }
                    }
                } catch (SQLException e) {
                    log.warning("[Database] Error loading pity state: " + e.getMessage());
                }
            }
        });
    }

    public void savePityPlayer(UUID uuid, String category, int counter) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) return;
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_pity_player (uuid, category, current_tier, pity_xp) VALUES (?, ?, 1, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, category);
                    ps.setInt(3, counter);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving pity state: " + e.getMessage());
                }
            }
        });
    }

    // =========================================================================
    // DCNPC QUESTLINE PERSISTENCE BRIDGE (Zero-Lag SQL Caching)
    // =========================================================================

    public int getQuestIndex(UUID uuid) {
        return questIndexCache.getOrDefault(uuid, 1);
    }

    public void setQuestIndex(UUID uuid, int idx, String activeNode) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) return;
        questIndexCache.put(uuid, idx);
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "INSERT INTO dce_quest_progress (uuid, quest_index, active_node) VALUES (?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE quest_index = VALUES(quest_index), active_node = VALUES(active_node)")) {
                    ps.setString(1, uuid.toString());
                    ps.setInt(2, idx);
                    ps.setString(3, activeNode);
                    ps.executeUpdate();
                } catch (SQLException ignored) {
                    // SQLite fallback
                    try (PreparedStatement ps2 = getConnection().prepareStatement(
                            "REPLACE INTO dce_quest_progress (uuid, quest_index, active_node) VALUES (?, ?, ?)")) {
                        ps2.setString(1, uuid.toString());
                        ps2.setInt(2, idx);
                        ps2.setString(3, activeNode);
                        ps2.executeUpdate();
                    } catch (SQLException e) {
                        log.warning("[Database] Error saving quest progress: " + e.getMessage());
                    }
                }
            }
        });
    }

    // =========================================================================
    // DCNPC V2 MULTI-ARC STORYLINE, FLAGS, FACTION STANDING & MEMORY STORAGE
    // =========================================================================

    public record StoryQuestRow(String questId, String status, int stepIndex, String progressData, String choiceKey, long startedAt, long updatedAt) {}

    public record StoryPlayerSnapshot(
            Map<String, StoryQuestRow> quests,
            Map<String, String> flags,
            Map<String, Integer> reputation,
            Set<String> memories,
            Set<String> metChars
    ) {}

    public StoryPlayerSnapshot loadStorySnapshotSync(UUID uuid) {
        Map<String, StoryQuestRow> quests = new LinkedHashMap<>();
        Map<String, String> flags = new LinkedHashMap<>();
        Map<String, Integer> rep = new LinkedHashMap<>();
        Set<String> memories = new LinkedHashSet<>();
        Set<String> met = new LinkedHashSet<>();
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) {
            return new StoryPlayerSnapshot(quests, flags, rep, memories, met);
        }
        String u = uuid.toString();
        synchronized (DatabaseManager.this) {
            try (PreparedStatement ps = getConnection().prepareStatement(
                    "SELECT quest_id, status, step_index, progress_data, choice_key, started_at, updated_at FROM dce_story_quests WHERE uuid = ?")) {
                ps.setString(1, u);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String qid = rs.getString("quest_id");
                        quests.put(qid.toLowerCase(Locale.ROOT), new StoryQuestRow(
                                qid, rs.getString("status"), rs.getInt("step_index"),
                                rs.getString("progress_data"), rs.getString("choice_key"),
                                rs.getLong("started_at"), rs.getLong("updated_at")));
                    }
                }
            } catch (SQLException e) {
                log.warning("[Database] Error loading dce_story_quests: " + e.getMessage());
            }
            try (PreparedStatement ps = getConnection().prepareStatement(
                    "SELECT flag_key, flag_value FROM dce_story_flags WHERE uuid = ?")) {
                ps.setString(1, u);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        flags.put(rs.getString("flag_key").toLowerCase(Locale.ROOT), rs.getString("flag_value"));
                    }
                }
            } catch (SQLException e) {
                log.warning("[Database] Error loading dce_story_flags: " + e.getMessage());
            }
            try (PreparedStatement ps = getConnection().prepareStatement(
                    "SELECT faction_id, standing FROM dce_story_reputation WHERE uuid = ?")) {
                ps.setString(1, u);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        rep.put(rs.getString("faction_id").toLowerCase(Locale.ROOT), rs.getInt("standing"));
                    }
                }
            } catch (SQLException e) {
                log.warning("[Database] Error loading dce_story_reputation: " + e.getMessage());
            }
            try (PreparedStatement ps = getConnection().prepareStatement(
                    "SELECT shard_id FROM dce_story_memories WHERE uuid = ?")) {
                ps.setString(1, u);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) memories.add(rs.getString("shard_id").toLowerCase(Locale.ROOT));
                }
            } catch (SQLException e) {
                log.warning("[Database] Error loading dce_story_memories: " + e.getMessage());
            }
            try (PreparedStatement ps = getConnection().prepareStatement(
                    "SELECT char_id FROM dce_story_met WHERE uuid = ?")) {
                ps.setString(1, u);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) met.add(rs.getString("char_id").toLowerCase(Locale.ROOT));
                }
            } catch (SQLException e) {
                log.warning("[Database] Error loading dce_story_met: " + e.getMessage());
            }
        }
        return new StoryPlayerSnapshot(quests, flags, rep, memories, met);
    }

    public void loadStorySnapshot(UUID uuid, Consumer<StoryPlayerSnapshot> callbackMainThread) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) {
            if (callbackMainThread != null) {
                callbackMainThread.accept(new StoryPlayerSnapshot(Map.of(), Map.of(), Map.of(), Set.of(), Set.of()));
            }
            return;
        }
        executeAsync(() -> {
            StoryPlayerSnapshot snap = loadStorySnapshotSync(uuid);
            if (callbackMainThread != null) {
                if (DCCosmetics.getInstance().isEnabled() && !Bukkit.isPrimaryThread()) {
                    Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> callbackMainThread.accept(snap));
                } else {
                    callbackMainThread.accept(snap);
                }
            }
        });
    }

    public void saveStoryQuest(UUID uuid, StoryQuestRow row) {
        if (uuid == null || row == null || isBlockedProductionSandboxUuid(uuid)) return;
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_story_quests (uuid, quest_id, status, step_index, progress_data, choice_key, started_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, row.questId().toLowerCase(Locale.ROOT));
                    ps.setString(3, row.status() != null ? row.status() : "ACTIVE");
                    ps.setInt(4, row.stepIndex());
                    ps.setString(5, row.progressData() != null ? row.progressData() : "");
                    ps.setString(6, row.choiceKey() != null ? row.choiceKey() : "");
                    ps.setLong(7, row.startedAt());
                    ps.setLong(8, row.updatedAt());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_story_quests: " + e.getMessage());
                }
            }
        });
    }

    public void saveStoryFlag(UUID uuid, String flagKey, String flagValue) {
        if (uuid == null || flagKey == null || isBlockedProductionSandboxUuid(uuid)) return;
        long now = System.currentTimeMillis();
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_story_flags (uuid, flag_key, flag_value, updated_at) VALUES (?, ?, ?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, flagKey.toLowerCase(Locale.ROOT));
                    ps.setString(3, flagValue != null ? flagValue : "true");
                    ps.setLong(4, now);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_story_flags: " + e.getMessage());
                }
            }
        });
    }

    public void saveStoryReputation(UUID uuid, String factionId, int standing) {
        if (uuid == null || factionId == null || isBlockedProductionSandboxUuid(uuid)) return;
        long now = System.currentTimeMillis();
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_story_reputation (uuid, faction_id, standing, updated_at) VALUES (?, ?, ?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, factionId.toLowerCase(Locale.ROOT));
                    ps.setInt(3, standing);
                    ps.setLong(4, now);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_story_reputation: " + e.getMessage());
                }
            }
        });
    }

    public void saveStoryMemory(UUID uuid, String shardId, boolean unlocked) {
        if (uuid == null || shardId == null || isBlockedProductionSandboxUuid(uuid)) return;
        long now = System.currentTimeMillis();
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                String sql = unlocked
                        ? "REPLACE INTO dce_story_memories (uuid, shard_id, unlocked_at) VALUES (?, ?, ?)"
                        : "DELETE FROM dce_story_memories WHERE uuid = ? AND shard_id = ?";
                try (PreparedStatement ps = getConnection().prepareStatement(sql)) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, shardId.toLowerCase(Locale.ROOT));
                    if (unlocked) ps.setLong(3, now);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_story_memories: " + e.getMessage());
                }
            }
        });
    }

    public void saveStoryMet(UUID uuid, String charId) {
        if (uuid == null || charId == null || isBlockedProductionSandboxUuid(uuid)) return;
        long now = System.currentTimeMillis();
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_story_met (uuid, char_id, first_met_at) VALUES (?, ?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, charId.toLowerCase(Locale.ROOT));
                    ps.setLong(3, now);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_story_met: " + e.getMessage());
                }
            }
        });
    }

    public void wipeStoryProgress(UUID uuid, boolean keepMemories) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) return;
        executeAsync(() -> {
            String u = uuid.toString();
            synchronized (DatabaseManager.this) {
                List<String> tables = new ArrayList<>(List.of("dce_story_quests", "dce_story_flags", "dce_story_reputation", "dce_story_met"));
                if (!keepMemories) tables.add("dce_story_memories");
                for (String t : tables) {
                    try (PreparedStatement ps = getConnection().prepareStatement("DELETE FROM " + t + " WHERE uuid = ?")) {
                        ps.setString(1, u);
                        ps.executeUpdate();
                    } catch (SQLException e) {
                        log.warning("[Database] Error wiping " + t + ": " + e.getMessage());
                    }
                }
            }
        });
    }

    // =========================================================================
    // UNIFIED CLEARANCE LEVEL & HIGH-WATERMARK PROGRESSION FEATS
    // =========================================================================

    public void loadClearancePlayer(UUID uuid, BiConsumer<int[], Map<String, int[]>> callback) {
        if (uuid == null) return;
        if (isBlockedProductionSandboxUuid(uuid)) {
            if (callback != null) callback.accept(new int[]{0, 1, 1}, new HashMap<>());
            return;
        }
        executeAsync(() -> {
            int[] base = new int[]{0, 1, 1};
            Map<String, int[]> feats = new HashMap<>();
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "SELECT total_dc_xp, clearance_level, highest_rewarded_level FROM dce_clearance_player WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            base[0] = Math.max(0, rs.getInt("total_dc_xp"));
                            base[1] = Math.max(1, rs.getInt("clearance_level"));
                            base[2] = Math.max(1, rs.getInt("highest_rewarded_level"));
                        }
                    }
                } catch (SQLException e) {
                    log.warning("[Database] Error loading dce_clearance_player: " + e.getMessage());
                }
                try (PreparedStatement ps2 = getConnection().prepareStatement(
                        "SELECT feat_key, best_value, xp_granted FROM dce_progression_feats WHERE uuid = ?")) {
                    ps2.setString(1, uuid.toString());
                    try (ResultSet rs2 = ps2.executeQuery()) {
                        while (rs2.next()) {
                            String key = rs2.getString("feat_key");
                            if (key != null && !key.isBlank()) {
                                feats.put(key, new int[]{rs2.getInt("best_value"), rs2.getInt("xp_granted")});
                            }
                        }
                    }
                } catch (SQLException e) {
                    log.warning("[Database] Error loading dce_progression_feats: " + e.getMessage());
                }
            }
            if (callback != null) {
                if (DCCosmetics.getInstance().isEnabled() && !Bukkit.isPrimaryThread()) {
                    Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> callback.accept(base, feats));
                } else {
                    callback.accept(base, feats);
                }
            }
        });
    }

    public void saveClearancePlayer(UUID uuid, int totalDcXp, int clearanceLevel, int highestRewardedLevel) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) return;
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_clearance_player (uuid, total_dc_xp, clearance_level, highest_rewarded_level, updated_at) VALUES (?, ?, ?, ?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setInt(2, Math.max(0, totalDcXp));
                    ps.setInt(3, Math.max(1, clearanceLevel));
                    ps.setInt(4, Math.max(1, highestRewardedLevel));
                    ps.setLong(5, System.currentTimeMillis());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_clearance_player: " + e.getMessage());
                }
            }
        });
    }

    public void saveProgressionFeat(UUID uuid, String featKey, int bestValue, int xpGranted) {
        if (uuid == null || featKey == null || isBlockedProductionSandboxUuid(uuid)) return;
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_progression_feats (uuid, feat_key, best_value, xp_granted) VALUES (?, ?, ?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, featKey);
                    ps.setInt(3, bestValue);
                    ps.setInt(4, xpGranted);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_progression_feats: " + e.getMessage());
                }
            }
        });
    }

    // =========================================================================
    // NATIVE DCE FORGE PERSISTENCE (dce_forge_player & dce_forge_slots)
    // =========================================================================

    public void loadForgeProfile(dc.dcessentials.modules.forge.PlayerForgeProfile profile, Runnable onCompleteMainThread) {
        if (profile == null) return;
        UUID uuid = profile.getUuid();
        if (isBlockedProductionSandboxUuid(uuid)) {
            profile.setLoaded(true);
            if (onCompleteMainThread != null) onCompleteMainThread.run();
            return;
        }
        executeAsync(() -> {
            int bays = dc.dcessentials.modules.forge.PlayerForgeProfile.DEFAULT_BAYS;
            int totalForged = 0;
            List<dc.dcessentials.modules.forge.ForgeSlotState> loadedSlots = new ArrayList<>();
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "SELECT unlocked_bays, total_forged FROM dce_forge_player WHERE uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            bays = Math.max(dc.dcessentials.modules.forge.PlayerForgeProfile.DEFAULT_BAYS,
                                    Math.min(dc.dcessentials.modules.forge.PlayerForgeProfile.MAX_BAYS, rs.getInt("unlocked_bays")));
                            totalForged = Math.max(0, rs.getInt("total_forged"));
                        }
                    }
                } catch (SQLException e) {
                    log.warning("[Database] Error loading dce_forge_player: " + e.getMessage());
                }
                try (PreparedStatement ps2 = getConnection().prepareStatement(
                        "SELECT bay_index, recipe_id, status, started_at, ends_at, total_duration_ms, fuel_boost_ms, input_item_b64 FROM dce_forge_slots WHERE uuid = ?")) {
                    ps2.setString(1, uuid.toString());
                    try (ResultSet rs2 = ps2.executeQuery()) {
                        while (rs2.next()) {
                            int bayIdx = rs2.getInt("bay_index");
                            if (bayIdx < 0 || bayIdx >= dc.dcessentials.modules.forge.PlayerForgeProfile.MAX_BAYS) continue;
                            String statusRaw = rs2.getString("status");
                            dc.dcessentials.modules.forge.ForgeSlotState.Status st = dc.dcessentials.modules.forge.ForgeSlotState.Status.IDLE;
                            if (statusRaw != null) {
                                try {
                                    st = dc.dcessentials.modules.forge.ForgeSlotState.Status.valueOf(statusRaw.toUpperCase(Locale.ROOT));
                                } catch (IllegalArgumentException ignored) {}
                            }
                            loadedSlots.add(new dc.dcessentials.modules.forge.ForgeSlotState(
                                    bayIdx,
                                    rs2.getString("recipe_id"),
                                    st,
                                    rs2.getLong("started_at"),
                                    rs2.getLong("ends_at"),
                                    rs2.getLong("total_duration_ms"),
                                    rs2.getLong("fuel_boost_ms"),
                                    rs2.getString("input_item_b64")
                            ));
                        }
                    }
                } catch (SQLException e) {
                    log.warning("[Database] Error loading dce_forge_slots: " + e.getMessage());
                }
            }

            final int finalBays = bays;
            final int finalTotal = totalForged;
            Runnable apply = () -> {
                profile.setUnlockedBays(finalBays);
                profile.setTotalForged(finalTotal);
                for (dc.dcessentials.modules.forge.ForgeSlotState loaded : loadedSlots) {
                    dc.dcessentials.modules.forge.ForgeSlotState target = profile.getBay(loaded.getBayIndex());
                    if (target != null && target.getStatus() == dc.dcessentials.modules.forge.ForgeSlotState.Status.IDLE) {
                        dc.dcessentials.modules.forge.ForgeSlotState updated = loaded;
                        updated.tickCompletion();
                        profile.getBays().set(loaded.getBayIndex(), updated);
                    }
                }
                profile.setLoaded(true);
                if (onCompleteMainThread != null) {
                    onCompleteMainThread.run();
                }
            };
            if (DCCosmetics.getInstance().isEnabled() && !Bukkit.isPrimaryThread()) {
                Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), apply);
            } else {
                apply.run();
            }
        });
    }

    public void saveForgeProfile(dc.dcessentials.modules.forge.PlayerForgeProfile profile, boolean sync) {
        if (profile == null) return;
        final UUID uuid = profile.getUuid();
        if (isBlockedProductionSandboxUuid(uuid)) return;
        final int unlockedBays = profile.getUnlockedBays();
        final int totalForged = profile.getTotalForged();
        final long now = System.currentTimeMillis();
        final List<dc.dcessentials.modules.forge.ForgeSlotState> copySlots = new ArrayList<>();
        for (dc.dcessentials.modules.forge.ForgeSlotState st : profile.getBays()) {
            copySlots.add(new dc.dcessentials.modules.forge.ForgeSlotState(
                    st.getBayIndex(), st.getRecipeId(), st.getStatus(),
                    st.getStartedAt(), st.getEndsAt(), st.getTotalDurationMs(),
                    st.getFuelBoostMs(), st.getInputItemB64()
            ));
        }

        Runnable task = () -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_forge_player (uuid, unlocked_bays, total_forged, updated_at) VALUES (?, ?, ?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setInt(2, unlockedBays);
                    ps.setInt(3, totalForged);
                    ps.setLong(4, now);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_forge_player: " + e.getMessage());
                }
                try (PreparedStatement ps2 = getConnection().prepareStatement(
                        "REPLACE INTO dce_forge_slots (uuid, bay_index, recipe_id, status, started_at, ends_at, total_duration_ms, fuel_boost_ms, input_item_b64) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    for (dc.dcessentials.modules.forge.ForgeSlotState st : copySlots) {
                        ps2.setString(1, uuid.toString());
                        ps2.setInt(2, st.getBayIndex());
                        ps2.setString(3, st.getRecipeId());
                        ps2.setString(4, st.getStatus().name());
                        ps2.setLong(5, st.getStartedAt());
                        ps2.setLong(6, st.getEndsAt());
                        ps2.setLong(7, st.getTotalDurationMs());
                        ps2.setLong(8, st.getFuelBoostMs());
                        ps2.setString(9, st.getInputItemB64());
                        ps2.addBatch();
                    }
                    ps2.executeBatch();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_forge_slots: " + e.getMessage());
                }
            }
        };

        if (sync || dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    // -------------------------------------------------------------------------
    // Phase 5: Guild Bastions, Cable/Turret Nodes & Frontier Lease Persistence
    // -------------------------------------------------------------------------

    public synchronized List<dc.dcessentials.modules.guilds.model.GuildBastion> loadAllBastionsSync() {
        List<dc.dcessentials.modules.guilds.model.GuildBastion> list = new ArrayList<>();
        Map<String, dc.dcessentials.modules.guilds.model.GuildBastion> byId = new LinkedHashMap<>();

        try (Statement s = getConnection().createStatement();
             ResultSet rs = s.executeQuery("SELECT * FROM dce_bastions")) {
            while (rs.next()) {
                dc.dcessentials.modules.guilds.model.GuildBastion b = new dc.dcessentials.modules.guilds.model.GuildBastion(
                        rs.getString("id"),
                        rs.getString("guild_id"),
                        rs.getString("guild_name"),
                        rs.getLong("claim_id"),
                        rs.getString("world"),
                        rs.getInt("min_x"),
                        rs.getInt("max_x"),
                        rs.getInt("min_z"),
                        rs.getInt("max_z"),
                        rs.getInt("core_x"),
                        rs.getInt("core_y"),
                        rs.getInt("core_z"),
                        rs.getInt("core_level"),
                        rs.getDouble("core_hp"),
                        rs.getLong("rebuild_until"),
                        rs.getLong("conquer_cooldown_until"),
                        rs.getLong("dominion_until"),
                        rs.getInt("test_bastion") == 1,
                        rs.getLong("created_at")
                );
                byId.put(b.getId(), b);
                list.add(b);
            }
        } catch (SQLException e) {
            log.warning("[Database] Error loading dce_bastions: " + e.getMessage());
        }

        try (Statement s = getConnection().createStatement();
             ResultSet rs = s.executeQuery("SELECT * FROM dce_bastion_nodes")) {
            while (rs.next()) {
                String bId = rs.getString("bastion_id");
                dc.dcessentials.modules.guilds.model.GuildBastion bastion = byId.get(bId);
                if (bastion == null) continue;
                dc.dcessentials.modules.guilds.model.BastionHardwareType type =
                        dc.dcessentials.modules.guilds.model.BastionHardwareType.parse(rs.getString("node_type"));
                if (type == null) continue;

                UUID nodeUuid = null;
                try {
                    nodeUuid = UUID.fromString(rs.getString("node_id"));
                } catch (Throwable ignored) {}

                dc.dcessentials.modules.guilds.model.BastionNode node = new dc.dcessentials.modules.guilds.model.BastionNode(
                        nodeUuid,
                        bId,
                        type,
                        rs.getString("world"),
                        rs.getInt("x"),
                        rs.getInt("y"),
                        rs.getInt("z"),
                        rs.getDouble("hp"),
                        rs.getDouble("max_hp"),
                        rs.getInt("powered") == 1,
                        rs.getDouble("stored_coins"),
                        rs.getInt("stored_micro"),
                        rs.getInt("stored_embers")
                );
                bastion.putNode(node);
            }
        } catch (SQLException e) {
            log.warning("[Database] Error loading dce_bastion_nodes: " + e.getMessage());
        }
        return list;
    }

    public void saveBastion(dc.dcessentials.modules.guilds.model.GuildBastion bastion, boolean sync) {
        if (bastion == null) return;
        final List<dc.dcessentials.modules.guilds.model.BastionNode> nodesCopy = new ArrayList<>(bastion.getNodes());
        Runnable task = () -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_bastions (id, guild_id, guild_name, claim_id, world, min_x, max_x, min_z, max_z, core_x, core_y, core_z, core_level, core_hp, rebuild_until, conquer_cooldown_until, dominion_until, test_bastion, created_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    ps.setString(1, bastion.getId());
                    ps.setString(2, bastion.getGuildId());
                    ps.setString(3, bastion.getGuildName());
                    ps.setLong(4, bastion.getClaimId());
                    ps.setString(5, bastion.getWorldName());
                    ps.setInt(6, bastion.getMinX());
                    ps.setInt(7, bastion.getMaxX());
                    ps.setInt(8, bastion.getMinZ());
                    ps.setInt(9, bastion.getMaxZ());
                    ps.setInt(10, bastion.getCoreX());
                    ps.setInt(11, bastion.getCoreY());
                    ps.setInt(12, bastion.getCoreZ());
                    ps.setInt(13, bastion.getCoreLevel());
                    ps.setDouble(14, bastion.getCoreHp());
                    ps.setLong(15, bastion.getRebuildUntil());
                    ps.setLong(16, bastion.getConquerCooldownUntil());
                    ps.setLong(17, bastion.getDominionUntil());
                    ps.setInt(18, bastion.isTestBastion() ? 1 : 0);
                    ps.setLong(19, bastion.getCreatedAt());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_bastions: " + e.getMessage());
                }

                try (PreparedStatement del = getConnection().prepareStatement("DELETE FROM dce_bastion_nodes WHERE bastion_id = ?")) {
                    del.setString(1, bastion.getId());
                    del.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error clearing dce_bastion_nodes: " + e.getMessage());
                }

                if (!nodesCopy.isEmpty()) {
                    try (PreparedStatement ins = getConnection().prepareStatement(
                            "REPLACE INTO dce_bastion_nodes (node_id, bastion_id, node_type, world, x, y, z, hp, max_hp, powered, stored_coins, stored_micro, stored_embers) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                        for (var n : nodesCopy) {
                            ins.setString(1, n.getNodeId().toString());
                            ins.setString(2, n.getBastionId());
                            ins.setString(3, n.getType().getId());
                            ins.setString(4, n.getWorldName());
                            ins.setInt(5, n.getX());
                            ins.setInt(6, n.getY());
                            ins.setInt(7, n.getZ());
                            ins.setDouble(8, n.getHp());
                            ins.setDouble(9, n.getMaxHp());
                            ins.setInt(10, n.isPowered() ? 1 : 0);
                            ins.setDouble(11, n.getStoredCoins());
                            ins.setInt(12, n.getStoredMicro());
                            ins.setInt(13, n.getStoredEmbers());
                            ins.addBatch();
                        }
                        ins.executeBatch();
                    } catch (SQLException e) {
                        log.warning("[Database] Error saving dce_bastion_nodes: " + e.getMessage());
                    }
                }
            }
        };

        if (sync || dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    public void deleteBastion(String bastionId, boolean sync) {
        if (bastionId == null) return;
        Runnable task = () -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement p1 = getConnection().prepareStatement("DELETE FROM dce_bastion_nodes WHERE bastion_id = ?");
                     PreparedStatement p2 = getConnection().prepareStatement("DELETE FROM dce_bastions WHERE id = ?")) {
                    p1.setString(1, bastionId);
                    p1.executeUpdate();
                    p2.setString(1, bastionId);
                    p2.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error deleting bastion: " + e.getMessage());
                }
            }
        };
        if (sync || dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    public record FrontierLeaseRecord(long claimId, UUID ownerUuid, String worldName, long firstSeenAt, long lastWarnAt) {}

    public synchronized Map<Long, FrontierLeaseRecord> loadFrontierLeasesSync() {
        Map<Long, FrontierLeaseRecord> out = new HashMap<>();
        try (Statement s = getConnection().createStatement();
             ResultSet rs = s.executeQuery("SELECT claim_id, owner_uuid, world, first_seen_at, last_warn_at FROM dce_frontier_leases")) {
            while (rs.next()) {
                long id = rs.getLong("claim_id");
                UUID u = null;
                try {
                    String raw = rs.getString("owner_uuid");
                    if (raw != null && !raw.isBlank()) u = UUID.fromString(raw);
                } catch (Throwable ignored) {}
                out.put(id, new FrontierLeaseRecord(id, u, rs.getString("world"), rs.getLong("first_seen_at"), rs.getLong("last_warn_at")));
            }
        } catch (SQLException e) {
            log.warning("[Database] Error loading dce_frontier_leases: " + e.getMessage());
        }
        return out;
    }

    public void saveFrontierLease(FrontierLeaseRecord rec) {
        if (rec == null) return;
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_frontier_leases (claim_id, owner_uuid, world, first_seen_at, last_warn_at) VALUES (?, ?, ?, ?, ?)")) {
                    ps.setLong(1, rec.claimId());
                    ps.setString(2, rec.ownerUuid() != null ? rec.ownerUuid().toString() : null);
                    ps.setString(3, rec.worldName());
                    ps.setLong(4, rec.firstSeenAt());
                    ps.setLong(5, rec.lastWarnAt());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_frontier_leases: " + e.getMessage());
                }
            }
        });
    }

    public void deleteFrontierLease(long claimId) {
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement("DELETE FROM dce_frontier_leases WHERE claim_id = ?")) {
                    ps.setLong(1, claimId);
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error deleting dce_frontier_leases: " + e.getMessage());
                }
            }
        });
    }

    // =========================================================================
    // VIP CASINO, GUILD PROGRESSION & CASINO BUTLER UNIFIED PERSISTENCE (v3)
    // =========================================================================

    public record CasinoVipPlayerRecord(String honorific, String aura, boolean loungeSpeed,
                                        long lastElixirMillis, String butlerStaffId, String clubStaffId,
                                        String clubNickname, String clubAura, boolean clubSpeed, long lastClubShotMillis) {}

    public synchronized Map<UUID, CasinoVipPlayerRecord> loadAllCasinoVipPlayersSync() {
        Map<UUID, CasinoVipPlayerRecord> out = new HashMap<>();
        try (Statement s = getConnection().createStatement();
             ResultSet rs = s.executeQuery("SELECT uuid, honorific, aura, lounge_speed, last_elixir, butler_staff_id, club_staff_id, club_nickname, club_aura, club_speed, last_club_shot FROM dce_casino_vip_players")) {
            while (rs.next()) {
                try {
                    UUID uid = UUID.fromString(rs.getString("uuid"));
                    out.put(uid, new CasinoVipPlayerRecord(
                            rs.getString("honorific"),
                            rs.getString("aura"),
                            rs.getInt("lounge_speed") != 0,
                            rs.getLong("last_elixir"),
                            rs.getString("butler_staff_id"),
                            rs.getString("club_staff_id"),
                            rs.getString("club_nickname"),
                            rs.getString("club_aura"),
                            rs.getInt("club_speed") != 0,
                            rs.getLong("last_club_shot")
                    ));
                } catch (IllegalArgumentException ignored) {}
            }
        } catch (SQLException e) {
            log.warning("[Database] Error loading dce_casino_vip_players: " + e.getMessage());
        }
        return out;
    }

    public void saveCasinoVipPlayer(UUID uuid, String honorific, String aura, boolean loungeSpeed,
                                    long lastElixirMillis, String butlerStaffId, String clubStaffId,
                                    String clubNickname, String clubAura, boolean clubSpeed, long lastClubShotMillis,
                                    boolean sync) {
        if (uuid == null) return;
        Runnable task = () -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_casino_vip_players (uuid, honorific, aura, lounge_speed, last_elixir, butler_staff_id, club_staff_id, club_nickname, club_aura, club_speed, last_club_shot, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, honorific != null ? honorific : "sir");
                    ps.setString(3, aura != null ? aura : "gold");
                    ps.setInt(4, loungeSpeed ? 1 : 0);
                    ps.setLong(5, Math.max(0L, lastElixirMillis));
                    ps.setString(6, butlerStaffId != null ? butlerStaffId : "");
                    ps.setString(7, clubStaffId != null ? clubStaffId : "");
                    ps.setString(8, clubNickname != null ? clubNickname : "babe");
                    ps.setString(9, clubAura != null ? clubAura : "neon_rose");
                    ps.setInt(10, clubSpeed ? 1 : 0);
                    ps.setLong(11, Math.max(0L, lastClubShotMillis));
                    ps.setLong(12, System.currentTimeMillis());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_casino_vip_players: " + e.getMessage());
                }
            }
        };
        if (sync || dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    public synchronized Map<String, Long> loadAllGuildProgressionSync() {
        Map<String, Long> out = new HashMap<>();
        try (Statement s = getConnection().createStatement();
             ResultSet rs = s.executeQuery("SELECT guild_id, xp FROM dce_guild_progression")) {
            while (rs.next()) {
                String gid = rs.getString("guild_id");
                if (gid != null && !gid.isBlank()) {
                    out.put(gid, Math.max(0L, rs.getLong("xp")));
                }
            }
        } catch (SQLException e) {
            log.warning("[Database] Error loading dce_guild_progression: " + e.getMessage());
        }
        return out;
    }

    public void saveGuildProgression(String guildId, long xp, boolean sync) {
        if (guildId == null || guildId.isBlank()) return;
        Runnable task = () -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_guild_progression (guild_id, xp, updated_at) VALUES (?, ?, ?)")) {
                    ps.setString(1, guildId);
                    ps.setLong(2, Math.max(0L, xp));
                    ps.setLong(3, System.currentTimeMillis());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_guild_progression: " + e.getMessage());
                }
            }
        };
        if (sync || dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    public void saveGuildProgressionBatch(Map<String, Long> guildXpMap, boolean sync) {
        if (guildXpMap == null || guildXpMap.isEmpty()) return;
        Map<String, Long> snapshot = new HashMap<>(guildXpMap);
        Runnable task = () -> {
            synchronized (DatabaseManager.this) {
                long now = System.currentTimeMillis();
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_guild_progression (guild_id, xp, updated_at) VALUES (?, ?, ?)")) {
                    for (Map.Entry<String, Long> entry : snapshot.entrySet()) {
                        if (entry.getKey() == null || entry.getKey().isBlank()) continue;
                        ps.setString(1, entry.getKey());
                        ps.setLong(2, Math.max(0L, entry.getValue()));
                        ps.setLong(3, now);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                } catch (SQLException e) {
                    log.warning("[Database] Error batch-saving dce_guild_progression: " + e.getMessage());
                }
            }
        };
        if (sync || dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    public void recordCasinoButlerOrder(UUID playerUuid, String playerName, String section,
                                        String stationId, String itemId, String itemName,
                                        int quantity, double totalCost) {
        if (playerUuid == null || itemId == null) return;
        executeAsync(() -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "INSERT INTO dce_casino_butler_orders (order_uuid, player_uuid, player_name, section, station_id, item_id, item_name, quantity, total_cost, ordered_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    ps.setString(1, UUID.randomUUID().toString());
                    ps.setString(2, playerUuid.toString());
                    ps.setString(3, playerName != null ? playerName : "Unknown");
                    ps.setString(4, section != null ? section : "STANDARD");
                    ps.setString(5, stationId != null ? stationId : "default");
                    ps.setString(6, itemId);
                    ps.setString(7, itemName != null ? itemName : itemId);
                    ps.setInt(8, Math.max(1, quantity));
                    ps.setDouble(9, Math.max(0.0, totalCost));
                    ps.setLong(10, System.currentTimeMillis());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error recording dce_casino_butler_orders: " + e.getMessage());
                }
            }
        });
    }

    public record DancerTipRecord(UUID playerUuid, String playerName, double totalTipped,
                                  int tipCount, double largestTip, String lastPoleId, long updatedAt) {}

    public record DancerPoleTipRecord(String poleId, UUID playerUuid, String playerName,
                                      double totalTipped, int tipCount, double largestTip, long updatedAt) {}

    public synchronized List<DancerTipRecord> loadAllDancerTipsSync() {
        List<DancerTipRecord> out = new ArrayList<>();
        try (Statement s = getConnection().createStatement();
             ResultSet rs = s.executeQuery(
                     "SELECT uuid, player_name, total_tipped, tip_count, largest_tip, last_pole_id, updated_at " +
                     "FROM dce_casino_dancer_tips ORDER BY total_tipped DESC")) {
            while (rs.next()) {
                try {
                    UUID uid = UUID.fromString(rs.getString("uuid"));
                    out.add(new DancerTipRecord(
                            uid,
                            rs.getString("player_name"),
                            Math.max(0.0, rs.getDouble("total_tipped")),
                            Math.max(0, rs.getInt("tip_count")),
                            Math.max(0.0, rs.getDouble("largest_tip")),
                            rs.getString("last_pole_id"),
                            rs.getLong("updated_at")
                    ));
                } catch (IllegalArgumentException ignored) {}
            }
        } catch (SQLException e) {
            log.warning("[Database] Error loading dce_casino_dancer_tips: " + e.getMessage());
        }
        return out;
    }

    public synchronized List<DancerPoleTipRecord> loadAllDancerPoleTipsSync() {
        List<DancerPoleTipRecord> out = new ArrayList<>();
        try (Statement s = getConnection().createStatement();
             ResultSet rs = s.executeQuery(
                     "SELECT pole_id, player_uuid, player_name, total_tipped, tip_count, largest_tip, updated_at " +
                     "FROM dce_casino_dancer_pole_tips ORDER BY total_tipped DESC")) {
            while (rs.next()) {
                try {
                    String pid = rs.getString("pole_id");
                    UUID uid = UUID.fromString(rs.getString("player_uuid"));
                    if (pid == null || pid.isBlank()) continue;
                    out.add(new DancerPoleTipRecord(
                            pid.toLowerCase(Locale.ROOT),
                            uid,
                            rs.getString("player_name"),
                            Math.max(0.0, rs.getDouble("total_tipped")),
                            Math.max(0, rs.getInt("tip_count")),
                            Math.max(0.0, rs.getDouble("largest_tip")),
                            rs.getLong("updated_at")
                    ));
                } catch (IllegalArgumentException ignored) {}
            }
        } catch (SQLException e) {
            log.warning("[Database] Error loading dce_casino_dancer_pole_tips: " + e.getMessage());
        }
        return out;
    }

    public void saveDancerPoleTipRecord(DancerPoleTipRecord rec, boolean sync) {
        if (rec == null || rec.poleId() == null || rec.poleId().isBlank() || rec.playerUuid() == null) return;
        Runnable task = () -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_casino_dancer_pole_tips (pole_id, player_uuid, player_name, total_tipped, tip_count, largest_tip, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                    ps.setString(1, rec.poleId().toLowerCase(Locale.ROOT));
                    ps.setString(2, rec.playerUuid().toString());
                    ps.setString(3, rec.playerName() != null ? rec.playerName() : "Guest");
                    ps.setDouble(4, Math.max(0.0, rec.totalTipped()));
                    ps.setInt(5, Math.max(0, rec.tipCount()));
                    ps.setDouble(6, Math.max(0.0, rec.largestTip()));
                    ps.setLong(7, rec.updatedAt() > 0L ? rec.updatedAt() : System.currentTimeMillis());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_casino_dancer_pole_tips: " + e.getMessage());
                }
            }
        };
        if (sync || dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    public void saveDancerTipRecord(DancerTipRecord rec, boolean sync) {
        if (rec == null || rec.playerUuid() == null) return;
        Runnable task = () -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_casino_dancer_tips (uuid, player_name, total_tipped, tip_count, largest_tip, last_pole_id, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                    ps.setString(1, rec.playerUuid().toString());
                    ps.setString(2, rec.playerName() != null ? rec.playerName() : "Guest");
                    ps.setDouble(3, Math.max(0.0, rec.totalTipped()));
                    ps.setInt(4, Math.max(0, rec.tipCount()));
                    ps.setDouble(5, Math.max(0.0, rec.largestTip()));
                    ps.setString(6, rec.lastPoleId() != null ? rec.lastPoleId() : "");
                    ps.setLong(7, rec.updatedAt() > 0L ? rec.updatedAt() : System.currentTimeMillis());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_casino_dancer_tips: " + e.getMessage());
                }
            }
        };
        if (sync || dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    // =========================================================================
    // ABYSSAL DIMENSION PERSISTENCE (Players, Anchors & Overlay/Bypass State)
    // =========================================================================

    public record AbyssalPlayerRow(
            UUID uuid,
            String mode,
            String realInvB64,
            String abyssalInvB64,
            String transferStashEncoded,
            String discoveredMirrorsJoined,
            String returnWorld,
            double returnX,
            double returnY,
            double returnZ,
            float returnYaw,
            float returnPitch,
            long updatedAt
    ) {}

    public synchronized AbyssalPlayerRow loadAbyssalPlayerSync(UUID uuid) {
        if (uuid == null || isBlockedProductionSandboxUuid(uuid)) return null;
        try (PreparedStatement ps = getConnection().prepareStatement(
                "SELECT mode, real_inv, abyssal_inv, transfer_stash, discovered_mirrors, " +
                "return_world, return_x, return_y, return_z, return_yaw, return_pitch, updated_at " +
                "FROM dce_abyssal_players WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new AbyssalPlayerRow(
                        uuid,
                        rs.getString("mode"),
                        rs.getString("real_inv"),
                        rs.getString("abyssal_inv"),
                        rs.getString("transfer_stash"),
                        rs.getString("discovered_mirrors"),
                        rs.getString("return_world"),
                        rs.getDouble("return_x"),
                        rs.getDouble("return_y"),
                        rs.getDouble("return_z"),
                        rs.getFloat("return_yaw"),
                        rs.getFloat("return_pitch"),
                        rs.getLong("updated_at")
                );
            }
        } catch (SQLException e) {
            log.warning("[Database] Error loading dce_abyssal_players for " + uuid + ": " + e.getMessage());
            return null;
        }
    }

    public synchronized List<AbyssalPlayerRow> loadAllAbyssalPlayersSync() {
        List<AbyssalPlayerRow> out = new ArrayList<>();
        try (Statement s = getConnection().createStatement();
             ResultSet rs = s.executeQuery(
                     "SELECT uuid, mode, real_inv, abyssal_inv, transfer_stash, discovered_mirrors, " +
                     "return_world, return_x, return_y, return_z, return_yaw, return_pitch, updated_at " +
                     "FROM dce_abyssal_players")) {
            while (rs.next()) {
                try {
                    UUID uid = UUID.fromString(rs.getString("uuid"));
                    out.add(new AbyssalPlayerRow(
                            uid,
                            rs.getString("mode"),
                            rs.getString("real_inv"),
                            rs.getString("abyssal_inv"),
                            rs.getString("transfer_stash"),
                            rs.getString("discovered_mirrors"),
                            rs.getString("return_world"),
                            rs.getDouble("return_x"),
                            rs.getDouble("return_y"),
                            rs.getDouble("return_z"),
                            rs.getFloat("return_yaw"),
                            rs.getFloat("return_pitch"),
                            rs.getLong("updated_at")
                    ));
                } catch (IllegalArgumentException ignored) {}
            }
        } catch (SQLException e) {
            log.warning("[Database] Error loading all dce_abyssal_players: " + e.getMessage());
        }
        return out;
    }

    public void saveAbyssalPlayer(AbyssalPlayerRow row, boolean sync) {
        if (row == null || row.uuid() == null || isBlockedProductionSandboxUuid(row.uuid())) return;
        Runnable task = () -> {
            synchronized (DatabaseManager.this) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_abyssal_players (" +
                        "uuid, mode, real_inv, abyssal_inv, transfer_stash, discovered_mirrors, " +
                        "return_world, return_x, return_y, return_z, return_yaw, return_pitch, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    ps.setString(1, row.uuid().toString());
                    ps.setString(2, row.mode() != null ? row.mode() : "REAL_WORLD");
                    ps.setString(3, row.realInvB64() != null ? row.realInvB64() : "");
                    ps.setString(4, row.abyssalInvB64() != null ? row.abyssalInvB64() : "");
                    ps.setString(5, row.transferStashEncoded() != null ? row.transferStashEncoded() : "");
                    ps.setString(6, row.discoveredMirrorsJoined() != null ? row.discoveredMirrorsJoined() : "");
                    ps.setString(7, row.returnWorld() != null ? row.returnWorld() : "");
                    ps.setDouble(8, row.returnX());
                    ps.setDouble(9, row.returnY());
                    ps.setDouble(10, row.returnZ());
                    ps.setFloat(11, row.returnYaw());
                    ps.setFloat(12, row.returnPitch());
                    ps.setLong(13, row.updatedAt() > 0L ? row.updatedAt() : System.currentTimeMillis());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    log.warning("[Database] Error saving dce_abyssal_players for " + row.uuid() + ": " + e.getMessage());
                }
            }
        };
        if (sync || dbExecutor.isShutdown() || !DCCosmetics.getInstance().isEnabled()) {
            task.run();
        } else {
            dbExecutor.submit(task);
        }
    }

    public synchronized String getAbyssalStateSync(String key) {
        if (key == null || key.isBlank()) return null;
        try (PreparedStatement ps = getConnection().prepareStatement(
                "SELECT state_value FROM dce_abyssal_state WHERE state_key = ?")) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("state_value");
            }
        } catch (SQLException e) {
            log.warning("[Database] Error reading dce_abyssal_state key=" + key + ": " + e.getMessage());
        }
        return null;
    }

    public synchronized void setAbyssalStateSync(String key, String value) {
        if (key == null || key.isBlank()) return;
        try {
            if (value == null) {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "DELETE FROM dce_abyssal_state WHERE state_key = ?")) {
                    ps.setString(1, key);
                    ps.executeUpdate();
                }
            } else {
                try (PreparedStatement ps = getConnection().prepareStatement(
                        "REPLACE INTO dce_abyssal_state (state_key, state_value, updated_at) VALUES (?, ?, ?)")) {
                    ps.setString(1, key);
                    ps.setString(2, value);
                    ps.setLong(3, System.currentTimeMillis());
                    ps.executeUpdate();
                }
            }
        } catch (SQLException e) {
            log.warning("[Database] Error writing dce_abyssal_state key=" + key + ": " + e.getMessage());
        }
    }

    /**
     * Automatically migrates existing SQLite data into MySQL once when switching {@code database.type}
     * from {@code sqlite} to {@code mysql}, ensuring zero-downtime data preservation across all tables.
     */
    private synchronized void migrateSqliteToMySqlIfNeeded() {
        if (!useMySQL || sqliteFile == null || !sqliteFile.exists() || sqliteFile.length() == 0L) return;
        try {
            try (PreparedStatement chk = getConnection().prepareStatement("SELECT v FROM dce_meta WHERE k = 'mysql_migrated_from_sqlite'");
                 ResultSet rs = chk.executeQuery()) {
                if (rs.next()) return;
            }
        } catch (SQLException ignored) {
            return;
        }

        String sqliteUrl = "jdbc:sqlite:" + sqliteFile.getAbsolutePath();
        try (Connection sqConn = DriverManager.getConnection(sqliteUrl)) {
            List<String> tables = new ArrayList<>();
            try (Statement st = sqConn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT name FROM sqlite_master WHERE type='table' AND name LIKE 'dce_%'")) {
                while (rs.next()) {
                    String tbl = rs.getString("name");
                    if (tbl != null && !tbl.equalsIgnoreCase("dce_meta")) {
                        tables.add(tbl);
                    }
                }
            }
            if (tables.isEmpty()) return;

            Connection mysqlConn = getConnection();
            boolean prevAuto = mysqlConn.getAutoCommit();
            mysqlConn.setAutoCommit(false);
            long totalRows = 0L;
            try {
                for (String tbl : tables) {
                    if (!hasTableOnConnection(mysqlConn, tbl)) continue;
                    try (Statement readSt = sqConn.createStatement();
                         ResultSet rows = readSt.executeQuery("SELECT * FROM " + tbl)) {
                        ResultSetMetaData meta = rows.getMetaData();
                        int colCount = meta.getColumnCount();
                        if (colCount <= 0) continue;

                        StringBuilder cols = new StringBuilder();
                        StringBuilder qMarks = new StringBuilder();
                        for (int i = 1; i <= colCount; i++) {
                            if (i > 1) {
                                cols.append(", ");
                                qMarks.append(", ");
                            }
                            cols.append(meta.getColumnName(i));
                            qMarks.append("?");
                        }
                        String upsert = "REPLACE INTO " + tbl + " (" + cols + ") VALUES (" + qMarks + ")";
                        try (PreparedStatement insert = mysqlConn.prepareStatement(upsert)) {
                            int batchCount = 0;
                            while (rows.next()) {
                                for (int i = 1; i <= colCount; i++) {
                                    insert.setObject(i, rows.getObject(i));
                                }
                                insert.addBatch();
                                totalRows++;
                                if (++batchCount % 250 == 0) {
                                    insert.executeBatch();
                                }
                            }
                            if (batchCount % 250 != 0) {
                                insert.executeBatch();
                            }
                        }
                    }
                }
                try (PreparedStatement mark = mysqlConn.prepareStatement(
                        "REPLACE INTO dce_meta (k, v) VALUES ('mysql_migrated_from_sqlite', ?)")) {
                    mark.setString(1, String.valueOf(System.currentTimeMillis()));
                    mark.executeUpdate();
                }
                mysqlConn.commit();
                log.info("[Database] Automatically migrated " + totalRows + " row(s) across " + tables.size() + " SQLite table(s) into MySQL!");
            } catch (SQLException ex) {
                try { mysqlConn.rollback(); } catch (SQLException ignored) {}
                log.warning("[Database] SQLite -> MySQL migration rolled back: " + ex.getMessage());
            } finally {
                try { mysqlConn.setAutoCommit(prevAuto); } catch (SQLException ignored) {}
            }
        } catch (SQLException e) {
            log.warning("[Database] Could not inspect local SQLite during MySQL migration: " + e.getMessage());
        }
    }

    private boolean hasTableOnConnection(Connection conn, String tableName) {
        try (ResultSet rs = conn.getMetaData().getTables(null, null, tableName, new String[]{"TABLE"})) {
            return rs.next();
        } catch (SQLException e) {
            return false;
        }
    }

    public void close() {
        try {
            dbExecutor.shutdown();
            dbExecutor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        try {
            synchronized (this) {
                if (connection != null && !connection.isClosed()) {
                    connection.close();
                }
            }
        } catch (SQLException ignored) {}
    }
}
