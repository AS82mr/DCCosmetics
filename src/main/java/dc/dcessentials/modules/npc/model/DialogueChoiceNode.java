package dc.dcessentials.modules.npc.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Represents one interactive response choice shown in chat when a player speaks to an NPC.
 * Supports branching dialogue, Vegas chip bribes, port blackmail items, skill/Clearance checks,
 * persistent flags, and 3-axis faction reputation shifts.
 */
public class DialogueChoiceNode {

    private final String id;
    private final String label;
    private String tooltip = "";
    private final List<String> nextDialogueLines = new ArrayList<>();
    private final List<String> setFlags = new ArrayList<>();
    private final List<String> requireFlags = new ArrayList<>();
    private final Map<String, Integer> repDeltas = new LinkedHashMap<>();

    private double requireChipValue = 0.0;
    private String requireDceItemId = "";
    private boolean consumeRequiredItem = false;
    private int requireMinClearance = 0;
    private String requireSkill = "";
    private int requireSkillLevel = 0;

    private double cashDelta = 0.0;
    private int chipsDelta = 0;
    private boolean completesStep = false;
    private String followUpHint = "";

    public DialogueChoiceNode(String id, String label) {
        this.id = id != null ? id.trim() : "choice";
        this.label = label != null ? label.trim() : "Continue";
    }

    public String getId() { return id; }
    public String getLabel() { return label; }

    public String getTooltip() { return tooltip; }
    public void setTooltip(String tooltip) { this.tooltip = tooltip != null ? tooltip : ""; }

    public List<String> getNextDialogueLines() { return Collections.unmodifiableList(nextDialogueLines); }
    public void setNextDialogueLines(List<String> lines) {
        nextDialogueLines.clear();
        if (lines != null) nextDialogueLines.addAll(lines);
    }

    public List<String> getSetFlags() { return Collections.unmodifiableList(setFlags); }
    public void setSetFlags(List<String> flags) {
        setFlags.clear();
        if (flags != null) setFlags.addAll(flags);
    }

    public List<String> getRequireFlags() { return Collections.unmodifiableList(requireFlags); }
    public void setRequireFlags(List<String> flags) {
        requireFlags.clear();
        if (flags != null) requireFlags.addAll(flags);
    }

    public Map<String, Integer> getRepDeltas() { return Collections.unmodifiableMap(repDeltas); }
    public void setRepDeltas(Map<String, Integer> deltas) {
        repDeltas.clear();
        if (deltas != null) repDeltas.putAll(deltas);
    }

    public double getRequireChipValue() { return requireChipValue; }
    public void setRequireChipValue(double requireChipValue) { this.requireChipValue = Math.max(0.0, requireChipValue); }

    public String getRequireDceItemId() { return requireDceItemId; }
    public void setRequireDceItemId(String requireDceItemId) {
        this.requireDceItemId = requireDceItemId != null ? requireDceItemId.trim() : "";
    }

    public boolean isConsumeRequiredItem() { return consumeRequiredItem; }
    public void setConsumeRequiredItem(boolean consumeRequiredItem) { this.consumeRequiredItem = consumeRequiredItem; }

    public int getRequireMinClearance() { return requireMinClearance; }
    public void setRequireMinClearance(int requireMinClearance) { this.requireMinClearance = Math.max(0, requireMinClearance); }

    public String getRequireSkill() { return requireSkill; }
    public void setRequireSkill(String requireSkill) {
        this.requireSkill = requireSkill != null ? requireSkill.trim() : "";
    }

    public int getRequireSkillLevel() { return requireSkillLevel; }
    public void setRequireSkillLevel(int requireSkillLevel) { this.requireSkillLevel = Math.max(0, requireSkillLevel); }

    public double getCashDelta() { return cashDelta; }
    public void setCashDelta(double cashDelta) { this.cashDelta = cashDelta; }

    public int getChipsDelta() { return chipsDelta; }
    public void setChipsDelta(int chipsDelta) { this.chipsDelta = chipsDelta; }

    public boolean isCompletesStep() { return completesStep; }
    public void setCompletesStep(boolean completesStep) { this.completesStep = completesStep; }

    public String getFollowUpHint() { return followUpHint; }
    public void setFollowUpHint(String followUpHint) { this.followUpHint = followUpHint != null ? followUpHint : ""; }
}
