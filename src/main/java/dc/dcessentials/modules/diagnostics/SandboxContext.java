package dc.dcessentials.modules.diagnostics;

import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks synthetic UUIDs used exclusively by the live GUI/Timing crawler so
 * production persistence ({@code data/players/*.yml} and live SQLite {@code database.db})
 * can never be polluted or modified during automated soak verification.
 */
public final class SandboxContext {

    public static final UUID CRAWLER_PLAYER_UUID =
            UUID.nameUUIDFromBytes("DCEssentials-Diagnostics-Player".getBytes(StandardCharsets.UTF_8));
    public static final UUID CRAWLER_ADMIN_UUID =
            UUID.nameUUIDFromBytes("DCEssentials-Diagnostics-Admin".getBytes(StandardCharsets.UTF_8));
    public static final UUID CRAWLER_STRESS_A_UUID =
            UUID.nameUUIDFromBytes("DCEssentials-Diagnostics-StressA".getBytes(StandardCharsets.UTF_8));
    public static final UUID CRAWLER_STRESS_B_UUID =
            UUID.nameUUIDFromBytes("DCEssentials-Diagnostics-StressB".getBytes(StandardCharsets.UTF_8));

    private static final Set<UUID> SANDBOX_UUIDS = ConcurrentHashMap.newKeySet();
    private static volatile String activeProbe = "";

    static {
        SANDBOX_UUIDS.add(CRAWLER_PLAYER_UUID);
        SANDBOX_UUIDS.add(CRAWLER_ADMIN_UUID);
        SANDBOX_UUIDS.add(CRAWLER_STRESS_A_UUID);
        SANDBOX_UUIDS.add(CRAWLER_STRESS_B_UUID);
    }

    private SandboxContext() {}

    public static void setActiveProbe(String probe) {
        activeProbe = probe != null ? probe : "";
    }

    public static String getActiveProbe() {
        return activeProbe;
    }

    public static void registerSandboxUuid(@Nullable UUID uuid) {
        if (uuid != null) {
            SANDBOX_UUIDS.add(uuid);
        }
    }

    public static boolean isSandboxUuid(@Nullable UUID uuid) {
        return uuid != null && SANDBOX_UUIDS.contains(uuid);
    }
}
