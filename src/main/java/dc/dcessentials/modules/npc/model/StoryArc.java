package dc.dcessentials.modules.npc.model;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Modular storyline arc loaded from {@code plugins/DCEssentials/npc/arcs/<id>.yml}.
 */
public class StoryArc {

    private final String id;
    private String title;
    private StoryDistrict district = StoryDistrict.SANCTUARY;
    private NpcFactionTheme faction = NpcFactionTheme.REBELLION;
    private boolean mainStoryline = true;
    private int sortOrder = 100;
    private String summary = "";
    private Material icon = Material.NETHER_STAR;
    private final List<StoryStep> steps = new ArrayList<>();

    public StoryArc(String id, String title) {
        this.id = id.toLowerCase();
        this.title = title != null ? title : id;
    }

    public String getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title != null ? title : id; }

    public StoryDistrict getDistrict() { return district; }
    public void setDistrict(StoryDistrict district) {
        if (district != null) this.district = district;
    }

    public NpcFactionTheme getFaction() { return faction; }
    public void setFaction(NpcFactionTheme faction) {
        if (faction != null) this.faction = faction;
    }

    public boolean isMainStoryline() { return mainStoryline; }
    public void setMainStoryline(boolean mainStoryline) { this.mainStoryline = mainStoryline; }

    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary != null ? summary : ""; }

    public Material getIcon() { return icon; }
    public void setIcon(Material icon) { this.icon = icon != null ? icon : Material.NETHER_STAR; }

    public List<StoryStep> getSteps() { return Collections.unmodifiableList(steps); }

    public void addStep(StoryStep step) {
        if (step == null) return;
        steps.removeIf(s -> s.getStepId().equalsIgnoreCase(step.getStepId()));
        steps.add(step);
        steps.sort(Comparator.comparingInt(StoryStep::getStepIndex));
    }

    public StoryStep getStepById(String stepId) {
        if (stepId == null) return null;
        for (StoryStep s : steps) {
            if (s.getStepId().equalsIgnoreCase(stepId)) return s;
        }
        return null;
    }

    public StoryStep getStepByIndex(int index) {
        for (StoryStep s : steps) {
            if (s.getStepIndex() == index) return s;
        }
        return null;
    }
}
