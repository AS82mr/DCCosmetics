package dc.dcessentials.modules.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Per-player Forge profile holding bay unlock count (3..5), total forged count,
 * and active slot states. Target items remain safely inside the player's inventory
 * until a Forge timer actually begins.
 */
public class PlayerForgeProfile {

    public static final int DEFAULT_BAYS = 3;
    public static final int MAX_BAYS = 5;

    private final UUID uuid;
    private int unlockedBays = DEFAULT_BAYS;
    private int totalForged = 0;
    private final List<ForgeSlotState> bays = new ArrayList<>(MAX_BAYS);
    private boolean loaded = false;

    // Transient inventory slot staged into Slot 0 inside ForgeGUI (-1 = none)
    private int stagedInventorySlot = -1;

    public PlayerForgeProfile(UUID uuid) {
        this.uuid = uuid;
        for (int i = 0; i < MAX_BAYS; i++) {
            bays.add(new ForgeSlotState(i));
        }
    }

    public UUID getUuid() { return uuid; }

    public int getUnlockedBays() { return Math.max(DEFAULT_BAYS, Math.min(MAX_BAYS, unlockedBays)); }
    public void setUnlockedBays(int unlockedBays) {
        this.unlockedBays = Math.max(DEFAULT_BAYS, Math.min(MAX_BAYS, unlockedBays));
    }

    public int getTotalForged() { return Math.max(0, totalForged); }
    public void setTotalForged(int totalForged) { this.totalForged = Math.max(0, totalForged); }
    public void incrementTotalForged() { this.totalForged++; }

    public boolean isLoaded() { return loaded; }
    public void setLoaded(boolean loaded) { this.loaded = loaded; }

    public List<ForgeSlotState> getBays() { return bays; }

    public ForgeSlotState getBay(int index) {
        if (index < 0 || index >= bays.size()) return null;
        return bays.get(index);
    }

    public int getActiveCount() {
        int c = 0;
        for (int i = 0; i < getUnlockedBays(); i++) {
            if (bays.get(i).getStatus() == ForgeSlotState.Status.FORGING) c++;
        }
        return c;
    }

    public int getReadyCount() {
        int c = 0;
        for (int i = 0; i < getUnlockedBays(); i++) {
            if (bays.get(i).getStatus() == ForgeSlotState.Status.READY) c++;
        }
        return c;
    }

    public ForgeSlotState findFirstIdleBay() {
        for (int i = 0; i < getUnlockedBays(); i++) {
            ForgeSlotState st = bays.get(i);
            if (st.getStatus() == ForgeSlotState.Status.IDLE) {
                return st;
            }
        }
        return null;
    }

    public ForgeSlotState findFirstForgingBay() {
        for (int i = 0; i < getUnlockedBays(); i++) {
            ForgeSlotState st = bays.get(i);
            if (st.getStatus() == ForgeSlotState.Status.FORGING) {
                return st;
            }
        }
        return null;
    }

    public int getStagedInventorySlot() { return stagedInventorySlot; }
    public void setStagedInventorySlot(int stagedInventorySlot) { this.stagedInventorySlot = stagedInventorySlot; }
}
