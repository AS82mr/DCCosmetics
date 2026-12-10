package dc.dcessentials.modules.npc.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Multi-pillar reward bundle granted upon completing a {@link StoryStep}.
 * Supports currency, Casino table chips (Vegas), quest-specific DCEItems,
 * Clearance XP, targeted Skill XP, and faction reputation adjustments.
 */
public class StoryRewardBundle {

    private double cash = 0.0;
    private int chipsCount = 0;
    private double chipDenomination = 100.0;
    private String dceItemId = "";
    private int dceItemAmount = 1;
    private int clearanceXp = 25;
    private String skillTarget = "";
    private double skillXp = 0.0;
    private final Map<String, Integer> repDeltas = new LinkedHashMap<>();
    private final List<String> commands = new ArrayList<>();
    private String rewardLabel = "";

    public double getCash() { return cash; }
    public void setCash(double cash) { this.cash = Math.max(0.0, cash); }

    public int getChipsCount() { return chipsCount; }
    public void setChipsCount(int chipsCount) { this.chipsCount = Math.max(0, chipsCount); }

    public double getChipDenomination() { return chipDenomination; }
    public void setChipDenomination(double chipDenomination) { this.chipDenomination = Math.max(1.0, chipDenomination); }

    public String getDceItemId() { return dceItemId; }
    public void setDceItemId(String dceItemId) { this.dceItemId = dceItemId != null ? dceItemId.trim() : ""; }

    public int getDceItemAmount() { return dceItemAmount; }
    public void setDceItemAmount(int dceItemAmount) { this.dceItemAmount = Math.max(1, dceItemAmount); }

    public int getClearanceXp() { return clearanceXp; }
    public void setClearanceXp(int clearanceXp) { this.clearanceXp = Math.max(0, clearanceXp); }

    public String getSkillTarget() { return skillTarget; }
    public void setSkillTarget(String skillTarget) { this.skillTarget = skillTarget != null ? skillTarget.trim() : ""; }

    public double getSkillXp() { return skillXp; }
    public void setSkillXp(double skillXp) { this.skillXp = Math.max(0.0, skillXp); }

    public Map<String, Integer> getRepDeltas() { return Collections.unmodifiableMap(repDeltas); }
    public void setRepDeltas(Map<String, Integer> deltas) {
        repDeltas.clear();
        if (deltas != null) repDeltas.putAll(deltas);
    }

    public List<String> getCommands() { return Collections.unmodifiableList(commands); }
    public void setCommands(List<String> cmds) {
        commands.clear();
        if (cmds != null) commands.addAll(cmds);
    }

    public String getRewardLabel() { return rewardLabel; }
    public void setRewardLabel(String rewardLabel) { this.rewardLabel = rewardLabel != null ? rewardLabel : ""; }

    public boolean hasAnyReward() {
        return cash > 0
                || chipsCount > 0
                || !dceItemId.isEmpty()
                || clearanceXp > 0
                || skillXp > 0
                || !repDeltas.isEmpty()
                || !commands.isEmpty();
    }
}
