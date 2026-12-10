package dc.dcessentials.modules.npc.model;

import org.bukkit.Location;
import org.bukkit.Material;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Single narrative and gameplay step within a modular {@link StoryArc}.
 */
public class StoryStep {

    public enum PostAction {
        STAY,
        WALK_AND_ANCHOR,
        POOF_PHASE;

        public static PostAction parse(String raw) {
            if (raw == null || raw.isBlank()) return STAY;
            String k = raw.trim().toUpperCase();
            if (k.startsWith("WALK")) return WALK_AND_ANCHOR;
            if (k.startsWith("POOF")) return POOF_PHASE;
            return STAY;
        }
    }

    private final String arcId;
    private final int stepIndex;
    private final String stepId;
    private String title;
    private String speakerId;
    private String npcAnchorId;
    private String requiresStep = "";
    private final List<String> requiresAnySteps = new ArrayList<>();
    private final List<String> forbidCompletedSteps = new ArrayList<>();
    private String requirePermission = "";
    private String forbidPermission = "";
    private int minClearance = 0;
    private String requiredSkill = "";
    private int requiredSkillLevel = 0;

    private String objective = "";
    private String hintNote = "";
    private Material icon = Material.AMETHYST_SHARD;

    private final List<String> dialogueLines = new ArrayList<>();
    private final List<String> completionLines = new ArrayList<>();
    private final List<DialogueChoiceNode> choices = new ArrayList<>();

    private StageActionType actionType = StageActionType.NONE;
    private String actionTarget = "none";
    private int actionCount = 1;
    private double actionRadius = 18.0;
    private Location actionLocation;

    private final StoryRewardBundle rewards = new StoryRewardBundle();
    private PostAction postAction = PostAction.STAY;
    private String nextAnchorId = "";
    private String nextNpcId = "";
    private String warpZoneId = "";

    public StoryStep(String arcId, int stepIndex, String stepId, String speakerId) {
        this.arcId = arcId.toLowerCase();
        this.stepIndex = stepIndex;
        this.stepId = stepId.toLowerCase();
        this.speakerId = speakerId != null ? speakerId.toLowerCase() : "corvus";
        this.npcAnchorId = this.speakerId + "_default";
        this.title = "Step " + stepIndex;
    }

    public String getArcId() { return arcId; }
    public int getStepIndex() { return stepIndex; }
    public String getStepId() { return stepId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title != null ? title : stepId; }

    public String getSpeakerId() { return speakerId; }
    public void setSpeakerId(String speakerId) {
        if (speakerId != null && !speakerId.isBlank()) {
            this.speakerId = speakerId.trim().toLowerCase();
        }
    }

    public String getNpcAnchorId() { return npcAnchorId; }
    public void setNpcAnchorId(String npcAnchorId) {
        if (npcAnchorId != null && !npcAnchorId.isBlank()) {
            this.npcAnchorId = npcAnchorId.trim().toLowerCase();
        }
    }

    public String getRequiresStep() { return requiresStep; }
    public void setRequiresStep(String requiresStep) {
        this.requiresStep = requiresStep != null ? requiresStep.trim().toLowerCase() : "";
    }

    public List<String> getRequiresAnySteps() { return Collections.unmodifiableList(requiresAnySteps); }
    public void setRequiresAnySteps(List<String> steps) {
        requiresAnySteps.clear();
        if (steps != null) {
            for (String st : steps) {
                if (st != null && !st.isBlank()) requiresAnySteps.add(st.trim().toLowerCase());
            }
        }
    }

    public List<String> getForbidCompletedSteps() { return Collections.unmodifiableList(forbidCompletedSteps); }
    public void setForbidCompletedSteps(List<String> steps) {
        forbidCompletedSteps.clear();
        if (steps != null) {
            for (String st : steps) {
                if (st != null && !st.isBlank()) forbidCompletedSteps.add(st.trim().toLowerCase());
            }
        }
    }

    public String getRequirePermission() { return requirePermission; }
    public void setRequirePermission(String requirePermission) {
        this.requirePermission = requirePermission != null ? requirePermission.trim() : "";
    }

    public String getForbidPermission() { return forbidPermission; }
    public void setForbidPermission(String forbidPermission) {
        this.forbidPermission = forbidPermission != null ? forbidPermission.trim() : "";
    }

    public int getMinClearance() { return minClearance; }
    public void setMinClearance(int minClearance) { this.minClearance = Math.max(0, minClearance); }

    public String getRequiredSkill() { return requiredSkill; }
    public void setRequiredSkill(String requiredSkill) {
        this.requiredSkill = requiredSkill != null ? requiredSkill.trim().toLowerCase() : "";
    }

    public int getRequiredSkillLevel() { return requiredSkillLevel; }
    public void setRequiredSkillLevel(int requiredSkillLevel) { this.requiredSkillLevel = Math.max(0, requiredSkillLevel); }

    public String getObjective() { return objective; }
    public void setObjective(String objective) { this.objective = objective != null ? objective : ""; }

    public String getHintNote() { return hintNote; }
    public void setHintNote(String hintNote) { this.hintNote = hintNote != null ? hintNote : ""; }

    public Material getIcon() { return icon; }
    public void setIcon(Material icon) { this.icon = icon != null ? icon : Material.AMETHYST_SHARD; }

    public List<String> getDialogueLines() { return Collections.unmodifiableList(dialogueLines); }
    public void setDialogueLines(List<String> lines) {
        dialogueLines.clear();
        if (lines != null) dialogueLines.addAll(lines);
    }

    public List<String> getCompletionLines() { return Collections.unmodifiableList(completionLines); }
    public void setCompletionLines(List<String> lines) {
        completionLines.clear();
        if (lines != null) completionLines.addAll(lines);
    }

    public List<DialogueChoiceNode> getChoices() { return Collections.unmodifiableList(choices); }
    public void setChoices(List<DialogueChoiceNode> nodes) {
        choices.clear();
        if (nodes != null) choices.addAll(nodes);
    }

    public StageActionType getActionType() { return actionType; }
    public void setActionType(StageActionType actionType) {
        this.actionType = actionType != null ? actionType : StageActionType.NONE;
    }

    public String getActionTarget() { return actionTarget; }
    public void setActionTarget(String actionTarget) {
        this.actionTarget = (actionTarget != null && !actionTarget.isBlank()) ? actionTarget.trim() : "none";
    }

    public int getActionCount() { return actionCount; }
    public void setActionCount(int actionCount) { this.actionCount = Math.max(1, actionCount); }

    public double getActionRadius() { return actionRadius; }
    public void setActionRadius(double actionRadius) { this.actionRadius = Math.max(2.0, actionRadius); }

    public Location getActionLocation() { return actionLocation; }
    public void setActionLocation(Location actionLocation) { this.actionLocation = actionLocation != null ? actionLocation.clone() : null; }

    public StoryRewardBundle getRewards() { return rewards; }

    public PostAction getPostAction() { return postAction; }
    public void setPostAction(PostAction postAction) { this.postAction = postAction != null ? postAction : PostAction.STAY; }

    public String getNextAnchorId() { return nextAnchorId; }
    public void setNextAnchorId(String nextAnchorId) {
        this.nextAnchorId = nextAnchorId != null ? nextAnchorId.trim().toLowerCase() : "";
    }

    public String getNextNpcId() { return nextNpcId; }
    public void setNextNpcId(String nextNpcId) {
        this.nextNpcId = nextNpcId != null ? nextNpcId.trim().toLowerCase() : "";
    }

    public String getWarpZoneId() { return warpZoneId; }
    public void setWarpZoneId(String warpZoneId) {
        this.warpZoneId = warpZoneId != null ? warpZoneId.trim().toLowerCase() : "";
    }

    public boolean requiresChoiceSelection() {
        return !choices.isEmpty() && actionType == StageActionType.TALK_CHOICE;
    }

    public boolean hasPhysicalAction() {
        return actionType != StageActionType.NONE && actionType != StageActionType.TALK_CHOICE;
    }
}
