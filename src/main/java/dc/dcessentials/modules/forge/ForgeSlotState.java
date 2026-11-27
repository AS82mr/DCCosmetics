package dc.dcessentials.modules.forge;

import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.Locale;

/**
 * Runtime & DB representation of one of a player's 5 Forge Bays.
 */
public class ForgeSlotState {

    public enum Status {
        IDLE,
        FORGING,
        READY
    }

    private final int bayIndex;
    private String recipeId;
    private Status status = Status.IDLE;
    private long startedAt;
    private long endsAt;
    private long totalDurationMs;
    private long fuelBoostMs;
    private String inputItemB64;

    public ForgeSlotState(int bayIndex) {
        this.bayIndex = bayIndex;
    }

    public ForgeSlotState(
            int bayIndex,
            String recipeId,
            Status status,
            long startedAt,
            long endsAt,
            long totalDurationMs,
            long fuelBoostMs,
            String inputItemB64
    ) {
        this.bayIndex = bayIndex;
        this.recipeId = recipeId;
        this.status = status != null ? status : Status.IDLE;
        this.startedAt = startedAt;
        this.endsAt = endsAt;
        this.totalDurationMs = Math.max(0L, totalDurationMs);
        this.fuelBoostMs = Math.max(0L, fuelBoostMs);
        this.inputItemB64 = inputItemB64;
    }

    public int getBayIndex() { return bayIndex; }
    public String getRecipeId() { return recipeId; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status != null ? status : Status.IDLE; }
    public long getStartedAt() { return startedAt; }
    public long getEndsAt() { return endsAt; }
    public long getTotalDurationMs() { return totalDurationMs; }
    public long getFuelBoostMs() { return fuelBoostMs; }
    public String getInputItemB64() { return inputItemB64; }

    public void start(String recipeId, long durationMs, ItemStack inputSnapshot) {
        long now = System.currentTimeMillis();
        this.recipeId = recipeId;
        this.status = Status.FORGING;
        this.startedAt = now;
        this.totalDurationMs = Math.max(1000L, durationMs);
        this.endsAt = now + this.totalDurationMs;
        this.fuelBoostMs = 0L;
        this.inputItemB64 = inputSnapshot != null ? serializeItem(inputSnapshot) : null;
    }

    public void reset() {
        this.recipeId = null;
        this.status = Status.IDLE;
        this.startedAt = 0L;
        this.endsAt = 0L;
        this.totalDurationMs = 0L;
        this.fuelBoostMs = 0L;
        this.inputItemB64 = null;
    }

    public long getRemainingMillis() {
        if (status == Status.READY) return 0L;
        if (status != Status.FORGING) return 0L;
        return Math.max(0L, endsAt - System.currentTimeMillis());
    }

    public double getProgress() {
        if (status == Status.READY) return 1.0;
        if (status != Status.FORGING || totalDurationMs <= 0L) return 0.0;
        long elapsedWithBoost = (System.currentTimeMillis() - startedAt) + fuelBoostMs;
        return Math.max(0.0, Math.min(1.0, (double) elapsedWithBoost / totalDurationMs));
    }

    /**
     * Applies fuel acceleration without exceeding {@code maxTotalBoostMs}.
     * Returns actual milliseconds shaved from the remaining timer.
     */
    public long applyFuelBoost(long requestedMs, long maxTotalBoostMs) {
        if (status != Status.FORGING || requestedMs <= 0L) return 0L;
        long boostRoom = Math.max(0L, maxTotalBoostMs - fuelBoostMs);
        long rem = getRemainingMillis();
        long applied = Math.min(requestedMs, Math.min(boostRoom, rem));
        if (applied <= 0L) return 0L;

        fuelBoostMs += applied;
        endsAt -= applied;
        if (endsAt <= System.currentTimeMillis()) {
            endsAt = System.currentTimeMillis();
            status = Status.READY;
        }
        return applied;
    }

    public boolean tickCompletion() {
        if (status == Status.FORGING && System.currentTimeMillis() >= endsAt) {
            status = Status.READY;
            return true;
        }
        return false;
    }

    public ItemStack deserializeInputItem() {
        return deserializeItem(inputItemB64);
    }

    public static String serializeItem(ItemStack item) {
        if (item == null || item.getType().isAir()) return null;
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (BukkitObjectOutputStream oos = new BukkitObjectOutputStream(baos)) {
                oos.writeObject(item);
            }
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    public static ItemStack deserializeItem(String b64) {
        if (b64 == null || b64.isBlank()) return null;
        try {
            byte[] data = Base64.getDecoder().decode(b64);
            try (BukkitObjectInputStream ois = new BukkitObjectInputStream(new ByteArrayInputStream(data))) {
                Object obj = ois.readObject();
                return (obj instanceof ItemStack st) ? st : null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    public static String formatDuration(long millis) {
        if (millis <= 0L) return "Ready";
        long totalSec = (millis + 999L) / 1000L;
        long hrs = totalSec / 3600L;
        long mins = (totalSec % 3600L) / 60L;
        long secs = totalSec % 60L;
        if (hrs > 0) {
            return String.format(Locale.US, "%dh %dm %ds", hrs, mins, secs);
        }
        if (mins > 0) {
            return String.format(Locale.US, "%dm %ds", mins, secs);
        }
        return secs + "s";
    }
}
