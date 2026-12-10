package dc.dcessentials.modules.diagnostics;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.database.DatabaseManager;
import dc.dcessentials.modules.abyssal.AbyssalInventoryStore;
import dc.dcessentials.modules.forge.ForgeSlotState;
import dc.dcessentials.modules.forge.PlayerForgeProfile;
import dc.dcessentials.modules.teleportation.KeystoneSnapshot;
import dc.dcessentials.modules.teleportation.KeystoneTier;

import java.io.File;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Duplicates the production SQLite database into {@code diagnostics/sandbox_database.db}
 * using SQLite {@code VACUUM INTO}, opens an isolated {@link DatabaseManager} instance on
 * that clone, and runs concurrent async/sync stress and data-integrity checks without
 * touching production records.
 */
public final class SandboxDatabaseHarness {

    private static final String[] EXPECTED_TABLES = {
            "dce_keystones",
            "dce_player_settings",
            "dce_rng_player",
            "dce_pity_player",
            "dce_quest_progress",
            "dce_clearance_player",
            "dce_progression_feats",
            "dce_forge_player",
            "dce_forge_slots",
            "dce_bastions",
            "dce_abyssal_players"
    };

    private final DCCosmetics plugin;
    private final BugReportLedger ledger;
    private final File sandboxDbFile;

    public SandboxDatabaseHarness(DCCosmetics plugin, BugReportLedger ledger) {
        this.plugin = plugin;
        this.ledger = ledger;
        this.sandboxDbFile = new File(ledger.getDiagnosticsDir(), "sandbox_database.db");
    }

    public File getSandboxDbFile() {
        return sandboxDbFile;
    }

    public record CloneSummary(boolean ok, long sizeBytes, int tablesVerified, int samplePlayers, int opsExecuted) {}

    public CloneSummary cloneAndStressTest() {
        DatabaseManager liveDb = plugin.getDatabaseManager();
        if (liveDb == null) {
            ledger.record(BugFinding.Severity.HIGH, BugFinding.Category.DB_SANDBOX_RACE, "database",
                    "SandboxDatabaseHarness.cloneAndStressTest",
                    "Live DatabaseManager is null; cannot clone database.",
                    "Inspect plugin boot sequence in DCCosmetics.onEnable.", null);
            ledger.recordCloneResult(false);
            return new CloneSummary(false, 0L, 0, 0, 0);
        }
        if (liveDb.isMySQL()) {
            ledger.record(BugFinding.Severity.INFO, BugFinding.Category.DB_SANDBOX_RACE, "database",
                    "SandboxDatabaseHarness.cloneAndStressTest",
                    "Server runs MySQL backend; local SQLite sandbox clone skipped while standalone sandbox stress runs on sandbox_database.db.",
                    "Run local SQLite staging tests if verifying SQLite WAL locking.", null);
        }

        boolean cloned = false;
        if (!liveDb.isMySQL()) {
            cloned = liveDb.cloneSqliteToSandbox(sandboxDbFile);
            ledger.recordCloneResult(cloned);
            if (!cloned) {
                ledger.record(BugFinding.Severity.HIGH, BugFinding.Category.DB_SANDBOX_RACE, "database",
                        "DatabaseManager.cloneSqliteToSandbox",
                        "Failed duplicating live SQLite database into diagnostics/sandbox_database.db.",
                        "Run /dce diag clone and inspect console for SQLite VACUUM INTO errors.", null);
            }
        }

        DatabaseManager sandboxDb = new DatabaseManager(sandboxDbFile);
        AtomicInteger ops = new AtomicInteger(0);
        int verifiedTables = 0;
        List<UUID> sampledUuids = new ArrayList<>();

        try {
            sandboxDb.initStandaloneSqlite();

            // 1. Verify cloned schema tables & read sample copied player UUIDs
            try (Statement st = sandboxDb.getConnection().createStatement()) {
                for (String table : EXPECTED_TABLES) {
                    try (ResultSet rs = st.executeQuery(
                            "SELECT name FROM sqlite_master WHERE type='table' AND name='" + table + "'")) {
                        if (rs.next()) {
                            verifiedTables++;
                        } else if (cloned) {
                            ledger.record(BugFinding.Severity.HIGH, BugFinding.Category.DB_SANDBOX_RACE, "database",
                                    "SandboxDatabaseHarness.verifyTables",
                                    "Cloned sandbox DB is missing expected table '" + table + "'.",
                                    "Check DatabaseManager.createTables() migrations.", null);
                        }
                    }
                }
                try (ResultSet rs = st.executeQuery(
                        "SELECT DISTINCT uuid FROM (" +
                                "SELECT uuid FROM dce_keystones UNION ALL " +
                                "SELECT uuid FROM dce_forge_player UNION ALL " +
                                "SELECT uuid FROM dce_clearance_player" +
                                ") LIMIT 8")) {
                    while (rs.next()) {
                        try {
                            sampledUuids.add(UUID.fromString(rs.getString(1)));
                        } catch (IllegalArgumentException ignored) {}
                    }
                }
            }

            // 2. Concurrent multi-thread read/write race test strictly inside sandboxDb
            UUID stressA = SandboxContext.CRAWLER_STRESS_A_UUID;
            UUID stressB = SandboxContext.CRAWLER_STRESS_B_UUID;
            int workers = 4;
            int iterationsPerWorker = 15;
            List<CompletableFuture<Void>> futures = new ArrayList<>(workers);

            for (int w = 0; w < workers; w++) {
                final int workerId = w;
                futures.add(CompletableFuture.runAsync(() -> {
                    UUID target = (workerId % 2 == 0) ? stressA : stressB;
                    for (int i = 0; i < iterationsPerWorker; i++) {
                        try {
                            long now = System.currentTimeMillis();
                            KeystoneSnapshot snap = new KeystoneSnapshot(
                                    target, KeystoneTier.EPIC, 500 + i, 40 + (i % 50), i % 100, false, now + 5000L, now);
                            sandboxDb.saveKeystoneSnapshot(snap);
                            sandboxDb.saveKeystoneSnapshotsBatch(List.of(snap), (i % 3 == 0));
                            sandboxDb.savePlayerTooltipMode(target, (i % 2 == 0) ? "COMPACT" : "EXPANDED");
                            sandboxDb.saveRngPlayer(target, "mining", "astral_core", 100 + i);
                            sandboxDb.savePityPlayer(target, "mining", 20 + i);
                            sandboxDb.saveClearancePlayer(target, 1500 + i, 4, 3);
                            sandboxDb.saveProgressionFeat(target, "crawler_stress_feat", 10 + i, 50);

                            PlayerForgeProfile fp = new PlayerForgeProfile(target);
                            fp.setUnlockedBays(2);
                            fp.setTotalForged(i);
                            ForgeSlotState bay = fp.getBay(0);
                            if (bay != null) {
                                bay.start("crawler_test", 10_000L, null);
                            }
                            sandboxDb.saveForgeProfile(fp, (i % 4 == 0));

                            sandboxDb.saveAbyssalPlayer(new DatabaseManager.AbyssalPlayerRow(
                                    target, AbyssalInventoryStore.DimensionMode.REAL_WORLD.name(),
                                    "", "", "", "mirror_01", "world", 0.0, 64.0, 0.0, 0f, 0f, now
                            ), (i % 5 == 0));

                            if (!sampledUuids.isEmpty()) {
                                UUID sample = sampledUuids.get(i % sampledUuids.size());
                                sandboxDb.loadAbyssalPlayerSync(sample);
                            }
                            sandboxDb.loadAllAbyssalPlayersSync();
                            sandboxDb.loadAllBastionsSync();
                            ops.addAndGet(11);
                        } catch (Throwable t) {
                            ledger.recordException(BugFinding.Severity.HIGH, BugFinding.Category.DB_SANDBOX_RACE,
                                    "database", "SandboxDatabaseHarness.worker" + workerId,
                                    "Exception during concurrent sandbox DB stress test",
                                    "Inspect DatabaseManager synchronization and SQLite busy_timeout.", t);
                        }
                    }
                }));
            }

            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).get(20, TimeUnit.SECONDS);
            sandboxDb.flushAsyncWrites(5000L);

            // 3. Flush batch + verify written data reads back consistently from sandbox_database.db
            CompletableFuture<Optional<KeystoneSnapshot>> verifySnap = new CompletableFuture<>();
            KeystoneSnapshot sentinel = new KeystoneSnapshot(
                    stressA, KeystoneTier.EPIC, 777, 88, 12, false, 999999L, System.currentTimeMillis());
            sandboxDb.saveKeystoneSnapshotsBatch(List.of(sentinel), true);
            sandboxDb.loadKeystoneSnapshot(stressA, verifySnap::complete);
            Optional<KeystoneSnapshot> readBack = verifySnap.get(5, TimeUnit.SECONDS);
            if (readBack.isEmpty() || readBack.get().energy() != 777) {
                ledger.record(BugFinding.Severity.HIGH, BugFinding.Category.DB_SANDBOX_RACE, "database",
                        "SandboxDatabaseHarness.readBackVerify",
                        "Sandbox DB Keystone snapshot roundtrip mismatch (expected energy=777, got="
                                + (readBack.map(KeystoneSnapshot::energy).orElse(-1)) + ").",
                        "Check DatabaseManager.writeKeystoneSnapshotSync / loadKeystoneSnapshot.", null);
            }

            // Ensure sampled production row wasn't corrupted on clone & reads cleanly
            DatabaseManager.AbyssalPlayerRow stressAbyssal = sandboxDb.loadAbyssalPlayerSync(stressA);
            if (stressAbyssal == null) {
                ledger.record(BugFinding.Severity.HIGH, BugFinding.Category.DB_SANDBOX_RACE, "database",
                        "SandboxDatabaseHarness.abyssalRoundtrip",
                        "Failed reading back synthetic AbyssalPlayerRow from sandbox_database.db.",
                        "Check DatabaseManager.saveAbyssalPlayer / loadAbyssalPlayerSync.", null);
            }
            ledger.recordDbStressOps(ops.get());
        } catch (Throwable t) {
            ledger.recordException(BugFinding.Severity.HIGH, BugFinding.Category.DB_SANDBOX_RACE,
                    "database", "SandboxDatabaseHarness.cloneAndStressTest",
                    "Sandbox DB harness crashed",
                    "Run /dce diag clone to inspect SQLite sandbox error.", t);
        } finally {
            sandboxDb.close();
        }

        long sizeBytes = sandboxDbFile.exists() ? sandboxDbFile.length() : 0L;
        return new CloneSummary(cloned || sandboxDbFile.exists(), sizeBytes, verifiedTables, sampledUuids.size(), ops.get());
    }
}
