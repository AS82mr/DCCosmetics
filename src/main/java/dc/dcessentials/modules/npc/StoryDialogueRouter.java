package dc.dcessentials.modules.npc;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.AdaptHook;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.backend.PhoenixNpcBackend;
import dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer;
import dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.DialogueChoiceButton;
import dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.TranscriptActionBar;
import dc.dcessentials.modules.npc.model.DialogueChoiceNode;
import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcFactionTheme;
import dc.dcessentials.modules.npc.model.StageActionType;
import dc.dcessentials.modules.npc.model.StoryArc;
import dc.dcessentials.modules.npc.model.StoryRewardBundle;
import dc.dcessentials.modules.npc.model.StoryStep;
import dc.dcessentials.modules.npc.scene.DecorationManager;
import dc.dcessentials.modules.npc.state.StoryPlayerState;
import dc.dcessentials.modules.npc.state.StoryProgressStore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Core DCNPC v2 interactive story engine powered by PhoenixNPCs.
 * Strictly interaction-activated (speech bubbles + chat transcripts trigger only when
 * players engage with an NPC, with zero proximity spam).
 */
public class StoryDialogueRouter implements Listener {

    private final DCCosmetics plugin;
    private final StoryArcRegistry arcRegistry;
    private final StoryProgressStore progressStore;
    private final PhoenixNpcBackend backend;
    private final DecorationManager decorationManager;

    private final Map<UUID, Long> clickCooldownMs = new ConcurrentHashMap<>();

    public StoryDialogueRouter(
            DCCosmetics plugin,
            StoryArcRegistry arcRegistry,
            StoryProgressStore progressStore,
            PhoenixNpcBackend backend,
            DecorationManager decorationManager
    ) {
        this.plugin = plugin;
        this.arcRegistry = arcRegistry;
        this.progressStore = progressStore;
        this.backend = backend;
        this.decorationManager = decorationManager;
    }

    public void wireBackendHooks() {
        backend.setConditionEvaluator(this::evaluateVisibilityRule);
        backend.setInteractionCallback(this::onAnchorInteract);
        backend.setHologramLineResolver(query -> buildAnchorHologramLines(query.viewer(), query.anchorId()));
        backend.setChoiceSelectionHandler(this::handleChoice);
        backend.registerHooks();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        progressStore.preloadAsync(p.getUniqueId(), () -> {
            if (p.isOnline()) {
                backend.syncPlayerView(p);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                backend.syncPlayerView(p);
            }
        }, 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        clickCooldownMs.remove(uid);
        progressStore.unload(uid);
    }

    public boolean evaluateVisibilityRule(Player player, String ruleExpr) {
        if (player == null || ruleExpr == null || ruleExpr.isBlank()) return true;
        StoryPlayerState state = progressStore.getState(player);
        for (String token : ruleExpr.split(",")) {
            String t = token.trim();
            if (t.isEmpty()) continue;
            if (t.startsWith("!flag:")) {
                if (state.hasFlag(t.substring(6))) return false;
            } else if (t.startsWith("flag:")) {
                if (!state.hasFlag(t.substring(5))) return false;
            } else if (t.startsWith("!step_done:")) {
                if (state.isQuestCompleted(t.substring(11))) return false;
            } else if (t.startsWith("step_done:")) {
                if (!state.isQuestCompleted(t.substring(10))) return false;
            } else if (t.startsWith("step_active:")) {
                String id = t.substring(12);
                if (!state.isQuestActive(id) && !state.isQuestCompleted(id)) return false;
            } else if (t.startsWith("clearance>=")) {
                try {
                    int min = Integer.parseInt(t.substring(11).trim());
                    if (getClearanceLevel(player) < min) return false;
                } catch (NumberFormatException ignored) {}
            }
        }
        return true;
    }

    public List<String> buildAnchorHologramLines(Player viewer, String anchorId) {
        if (viewer == null || anchorId == null || anchorId.isBlank()) return Collections.emptyList();
        String norm = anchorId.toLowerCase(Locale.ROOT);
        String baseAnchorId = norm.endsWith("__snow") ? norm.substring(0, norm.length() - 6)
                : (norm.endsWith("__bw") ? norm.substring(0, norm.length() - 4) : norm);

        if (norm.startsWith("deco_") && decorationManager != null) {
            String rawDeco = baseAnchorId.substring("deco_".length());
            var deco = decorationManager.getDecoration(rawDeco);
            if (deco == null || !deco.isShowNameplate()) return Collections.emptyList();
            String disp = deco.getDisplayName();
            if (disp == null || disp.isBlank()) return Collections.emptyList();
            return Collections.singletonList(disp);
        }

        NpcAnchorSpec spec = arcRegistry.getAnchor(norm);
        if (spec == null) spec = arcRegistry.getAnchor(baseAnchorId);
        if (spec == null) return Collections.emptyList();

        NpcCharacter ch = arcRegistry.getCharacter(spec.getCharacterId());
        if (ch == null) return Collections.emptyList();
        NpcFactionTheme theme = ch.getFactionTheme();

        List<String> lines = new ArrayList<>(3);
        StoryPlayerState state = progressStore.getState(viewer);
        String indicator = resolveHologramIndicator(viewer, state, ch.getId());
        if (indicator != null) {
            lines.add(indicator);
        }

        String hex = ch.getHexColor();
        if (hex != null && !hex.startsWith("&") && !hex.startsWith("<")) {
            hex = hex.startsWith("#") ? "&" + hex : "&#" + hex;
        } else if (hex == null || hex.isBlank()) {
            hex = "&" + theme.getPrimaryHex();
        }
        lines.add(hex + "&l" + ch.getShortName() + " &8· &" + theme.getSecondaryHex() + theme.getSmallCaps());
        if (ch.getRole() != null && !ch.getRole().isBlank()) {
            lines.add("&7" + ch.getRole());
        }
        return lines;
    }

    private String resolveHologramIndicator(Player viewer, StoryPlayerState state, String charId) {
        if (state == null || charId == null) return null;
        String activeCandidate = null;
        String availableCandidate = null;
        for (StoryArc arc : arcRegistry.getAllArcs()) {
            for (StoryStep step : arc.getSteps()) {
                if (!step.getSpeakerId().equalsIgnoreCase(charId)) continue;
                StoryPlayerState.QuestProgress qp = state.getQuest(step.getStepId());
                if (qp != null) {
                    if ("READY".equalsIgnoreCase(qp.getStatus())) {
                        return "&#10B981&l[ ✔ ] &#A7F3D0Turn In Ready";
                    }
                    if ("ACTIVE".equalsIgnoreCase(qp.getStatus()) && activeCandidate == null) {
                        activeCandidate = "&#38BDF8&l[ ? ] &#BAE6FDIn Progress";
                    }
                } else if (isPrerequisiteMet(viewer, state, step)
                        && (step.getMinClearance() <= 0 || getClearanceLevel(viewer) >= step.getMinClearance())) {
                    if (availableCandidate == null) {
                        availableCandidate = "&#FBBF24&l[ ! ] &#FDE68ANew Directive";
                    }
                }
            }
        }
        return availableCandidate != null ? availableCandidate : activeCandidate;
    }

    public void onAnchorInteract(Player player, String anchorId, boolean leftClick) {
        if (player == null || anchorId == null || !player.isOnline()) return;

        long now = System.currentTimeMillis();
        long elapsed = now - clickCooldownMs.getOrDefault(player.getUniqueId(), 0L);
        if (elapsed < 2000L) {
            if (elapsed >= 400L) {
                double waitSec = Math.max(0.1, (2000L - elapsed) / 1000.0);
                player.sendActionBar(dc.dcessentials.core.util.ColorUtil.toComponent(
                        "&#FDE047Wait " + String.format(Locale.US, "%.1fs", waitSec) + " before interacting again."));
            }
            return;
        }
        clickCooldownMs.put(player.getUniqueId(), now);

        String baseId = stripMirrorSuffix(anchorId);
        // 1. Out-of-storyline Decoration NPCs
        if (baseId.startsWith("deco_") && decorationManager != null) {
            decorationManager.triggerAmbientDialogue(player, baseId);
            return;
        }

        // 2. Resolve canonical character ID from anchor
        NpcAnchorSpec anchor = arcRegistry.getAnchor(baseId);
        String charId = anchor != null
                ? anchor.getCharacterId()
                : (baseId.contains("_") ? baseId.substring(0, baseId.lastIndexOf('_')) : baseId);
        NpcCharacter ch = arcRegistry.getCharacter(charId);
        if (ch == null) {
            ch = plugin.getNpcRegistry() != null ? plugin.getNpcRegistry().getCharacter(charId) : null;
        }
        if (ch == null) return;

        // First-contact discovery bonus
        if (progressStore.markMet(player.getUniqueId(), ch.getId())) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.35f);
            DCMessage.sendGeneral(player, "Contact Dossier Unlocked: &#FFFFFF" + ch.getShortName()
                    + " &8— &#F3E8FF" + ch.getRole());
        }

        boolean isBw = isBwWorld(player.getWorld().getName());
        StoryPlayerState state = progressStore.getState(player);

        // Priority A: Active READY step spoken by this character -> complete & award!
        StoryStep readyStep = findStepForSpeaker(player, state, ch.getId(), StepMatchMode.READY_OR_INSTANT);
        if (readyStep != null) {
            if (completeStepAndReward(player, state, ch, readyStep, anchorId, isBw)) {
                return;
            }
        }

        // Priority B: Active IN-PROGRESS step spoken by this character -> show reminder / choices
        StoryStep inProgStep = findStepForSpeaker(player, state, ch.getId(), StepMatchMode.ACTIVE_ONLY);
        if (inProgStep != null) {
            presentStepConversation(player, state, ch, inProgStep, anchorId, isBw, true);
            return;
        }

        // Priority C: Next UNLOCKED available step spoken by this character
        StoryStep nextAvail = findStepForSpeaker(player, state, ch.getId(), StepMatchMode.AVAILABLE);
        if (nextAvail != null) {
            if (!checkGatesAndExplain(player, ch, nextAvail, anchorId, isBw)) {
                return;
            }
            activateStep(player, state, nextAvail);
            // Instant-complete NONE steps with no branching choices cleanly after briefing
            if (nextAvail.getActionType() == StageActionType.NONE && nextAvail.getChoices().isEmpty()) {
                presentStepConversation(player, state, ch, nextAvail, anchorId, isBw, false);
                completeStepAndReward(player, state, ch, nextAvail, anchorId, isBw);
            } else {
                presentStepConversation(player, state, ch, nextAvail, anchorId, isBw, false);
            }
            return;
        }

        // Priority D: Ambient / post-quest warm conversation
        playAmbientConversation(player, ch, anchorId, isBw);
    }

    public void handleChoice(Player player, String stepId, String choiceId) {
        if (player == null || stepId == null || choiceId == null) return;
        StoryStep step = arcRegistry.getStep(stepId);
        if (step == null) return;
        StoryPlayerState state = progressStore.getState(player);
        StoryPlayerState.QuestProgress qp = state.getQuest(step.getStepId());
        if (qp == null || "COMPLETED".equalsIgnoreCase(qp.getStatus())) {
            DCMessage.sendInfo(player, "This conversation branch is already resolved.");
            return;
        }

        DialogueChoiceNode chosen = null;
        for (DialogueChoiceNode n : step.getChoices()) {
            if (n.getId().equalsIgnoreCase(choiceId)) {
                chosen = n;
                break;
            }
        }
        if (chosen == null) return;

        // Check choice conditions
        for (String reqFlag : chosen.getRequireFlags()) {
            if (!state.hasFlag(reqFlag)) {
                DCMessage.sendWarning(player, "You lack the required lead/evidence (&f" + reqFlag + "&#FDE047) for that option.");
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
                return;
            }
        }
        if (chosen.getRequireMinClearance() > 0 && getClearanceLevel(player) < chosen.getRequireMinClearance()) {
            DCMessage.sendWarning(player, "Requires Operative Clearance &#FFFFFFLv." + chosen.getRequireMinClearance() + "&#FDE047.");
            return;
        }
        if (!chosen.getRequireSkill().isBlank() && chosen.getRequireSkillLevel() > 0) {
            int sLvl = getPlayerSkillLevel(player, chosen.getRequireSkill());
            if (sLvl < chosen.getRequireSkillLevel()) {
                DCMessage.sendWarning(player, "Requires Skill &#FFFFFF" + chosen.getRequireSkill()
                        + " Lv." + chosen.getRequireSkillLevel() + " &#FDE047(/skills).");
                return;
            }
        }
        if (chosen.getRequireChipValue() > 0.0) {
            if (!consumePlayerChipsValue(player, chosen.getRequireChipValue(), chosen.isConsumeRequiredItem())) {
                DCMessage.sendWarning(player, "Requires at least &#FFFFFF$" + (long) chosen.getRequireChipValue()
                        + " &#FDE047in Casino Chips in your inventory!");
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
                return;
            }
        }
        if (!chosen.getRequireDceItemId().isBlank()) {
            if (!checkAndConsumeDceItem(player, chosen.getRequireDceItemId(), chosen.isConsumeRequiredItem())) {
                DCMessage.sendWarning(player, "Requires item &#FFFFFF" + chosen.getRequireDceItemId() + " &#FDE047in your inventory!");
                return;
            }
        }

        // Apply flags, rep, cash, and chips
        for (String f : chosen.getSetFlags()) {
            progressStore.setFlag(player.getUniqueId(), f, "true");
        }
        for (var e : chosen.getRepDeltas().entrySet()) {
            String fam = normalizeFactionKey(e.getKey());
            progressStore.adjustReputation(player.getUniqueId(), fam, e.getValue());
        }
        if (chosen.getCashDelta() > 0 && plugin.getForgeManager() != null) {
            plugin.getForgeManager().depositCoins(player, chosen.getCashDelta());
        }
        if (chosen.getChipsDelta() > 0) {
            giveCasinoChips(player, chosen.getChipsDelta(), 100.0);
        }

        qp.setChoiceKey(chosen.getId());
        progressStore.persistQuest(player.getUniqueId(), qp);

        backend.clearChoiceBubbles(player);
        NpcCharacter ch = resolveCharacter(step.getSpeakerId());
        boolean isBw = isBwWorld(player.getWorld().getName());
        String replyText = resolveDynamicTokens(String.join(" ", chosen.getNextDialogueLines()));
        String anchorId = resolveWorldAnchorId(player, step.getNpcAnchorId());
        var theme = ch != null ? ch.getFactionTheme() : NpcFactionTheme.REBELLION;
        if (!replyText.isBlank()) {
            backend.speakSlides(anchorId, player, SpeechBubbleRenderer.buildOverheadBubbleSlides(bubbleTheme(player, ch), replyText, isBw));
        }

        String nextHint = !chosen.getFollowUpHint().isBlank()
                ? "&#38BDF8Next: &#BAE6FD" + resolveDynamicTokens(chosen.getFollowUpHint()) : null;
        NavGuidance nav = !chosen.isCompletesStep() && !step.getNextNpcId().isBlank()
                ? buildNavGuidance(player, ch != null ? ch.getId() : null, step.getNextNpcId(), step.getWarpZoneId(),
                        nextHint != null ? nextHint : "&#38BDF8Next Contact: &#FFFFFF" + formatNpcName(step.getNextNpcId()))
                : new NavGuidance(null, null, null, nextHint);
        TranscriptActionBar actionBar = new TranscriptActionBar(
                nav.trackTarget(),
                nav.trackLabel(),
                nav.warpZone(),
                null,
                false,
                null,
                null
        );
        SpeechBubbleRenderer.sendChatTranscript(
                player,
                ch != null ? ch.getShortName() : step.getSpeakerId(),
                ch != null ? ch.getRole() : "",
                theme,
                replyText,
                null,
                nav.hintLine(),
                List.of(),
                actionBar,
                isBw
        );
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.35f);

        if (chosen.isCompletesStep()) {
            completeStepAndReward(player, state, ch, step, anchorId, isBw);
        }
    }

    public void handleContinue(Player player, String stepId) {
        if (player == null || stepId == null) return;
        StoryStep step = arcRegistry.getStep(stepId);
        if (step == null) return;
        StoryPlayerState state = progressStore.getState(player);
        NpcCharacter ch = resolveCharacter(step.getSpeakerId());
        String anchorId = resolveWorldAnchorId(player, step.getNpcAnchorId());
        if (step.getActionType() == StageActionType.NONE) {
            completeStepAndReward(player, state, ch, step, anchorId, isBwWorld(player.getWorld().getName()));
        }
    }

    /**
     * Advances progress on any active player StoryStep whose ActionType matches {@code type}.
     */
    public void recordObjectiveProgress(Player player, StageActionType type, @Nullable String targetHint, int delta) {
        if (player == null || type == null || delta <= 0) return;
        StoryPlayerState state = progressStore.getState(player);

        for (StoryStep step : arcRegistry.getAllSteps()) {
            if (step.getActionType() != type) continue;
            StoryPlayerState.QuestProgress qp = state.getQuest(step.getStepId());
            if (qp == null || !"ACTIVE".equalsIgnoreCase(qp.getStatus())) continue;

            if (!matchesActionTarget(step, targetHint)) continue;

            int cur = qp.getCounter(type.name());
            int req = step.getActionCount();
            if (cur >= req) continue;

            int next = Math.min(req, cur + delta);
            // Special check: if ABYSSAL_MEMORY_MIRROR has min:4, use unlocked shard count too
            if (type == StageActionType.ABYSSAL_MEMORY_MIRROR && plugin.getNpcDialogueEngine() != null
                    && plugin.getNpcDialogueEngine().getMemoryShardService() != null) {
                next = Math.max(next, plugin.getNpcDialogueEngine().getMemoryShardService().getUnlockedCount(player));
                next = Math.min(req, next);
            }
            qp.setCounter(type.name(), next);

            if (next >= req) {
                qp.setStatus("READY");
                progressStore.persistQuest(player.getUniqueId(), qp);
                NpcCharacter sp = resolveCharacter(step.getSpeakerId());
                String spName = sp != null ? sp.getShortName() : step.getSpeakerId();
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.3f);
                DCMessage.sendQuest(player, "Objective Complete: &#FFFFFF" + step.getTitle()
                        + " &#F3E8FF— Speak with &#FFFFFF" + spName + "&#F3E8FF!");
            } else {
                progressStore.persistQuest(player.getUniqueId(), qp);
                player.sendActionBar(ColorUtil.toComponent("&#38BDF8" + step.getTitle() + " &8• &#0CBF93" + next + "/" + req));
            }
        }
    }

    /**
     * Checks passive periodic requirements (Clearance level, Skill level, Keystone equipped/cooled, Reach spot).
     */
    public void evaluatePassiveObjectives(Player player) {
        if (player == null || !player.isOnline()) return;
        StoryPlayerState state = progressStore.getState(player);

        for (StoryStep step : arcRegistry.getAllSteps()) {
            StoryPlayerState.QuestProgress qp = state.getQuest(step.getStepId());
            if (qp == null || !"ACTIVE".equalsIgnoreCase(qp.getStatus())) continue;

            StageActionType type = step.getActionType();
            if (type == StageActionType.CLEARANCE_GATE) {
                int lvl = getClearanceLevel(player);
                if (lvl >= step.getActionCount()) {
                    recordObjectiveProgress(player, StageActionType.CLEARANCE_GATE, null, lvl);
                }
            } else if (type == StageActionType.SKILL_CHECK) {
                String tgt = step.getActionTarget();
                String skillName = tgt.contains(":") ? tgt.split(":")[0] : tgt;
                int reqLvl = step.getActionCount();
                if (getPlayerSkillLevel(player, skillName) >= reqLvl) {
                    recordObjectiveProgress(player, StageActionType.SKILL_CHECK, null, reqLvl);
                }
            } else if (type == StageActionType.REACH_SPOT) {
                if (matchesReachTarget(player, step)) {
                    recordObjectiveProgress(player, StageActionType.REACH_SPOT, step.getActionTarget(), step.getActionCount());
                }
            }
        }
    }

    private boolean matchesReachTarget(Player player, StoryStep step) {
        String tgt = step.getActionTarget().toLowerCase(Locale.ROOT);
        String w = player.getWorld().getName().toLowerCase(Locale.ROOT);
        if (tgt.equals("world:lowercity")) return w.contains("lowercity");
        if (tgt.equals("world:islands")) return w.contains("islands");
        if (tgt.equals("room1")) {
            return w.contains("lowercity")
                    && player.getLocation().distanceSquared(new Location(player.getWorld(), 886.58, 115.0, -389.64))
                    <= step.getActionRadius() * step.getActionRadius();
        }
        Location anchor = step.getActionLocation();
        if (anchor != null && anchor.getWorld() != null && anchor.getWorld().equals(player.getWorld())) {
            return player.getLocation().distanceSquared(anchor) <= step.getActionRadius() * step.getActionRadius();
        }
        return false;
    }

    private boolean matchesActionTarget(StoryStep step, @Nullable String hint) {
        String tgt = step.getActionTarget();
        if (tgt == null || tgt.isBlank() || tgt.equalsIgnoreCase("none") || tgt.equalsIgnoreCase("any")
                || tgt.startsWith("any:") || tgt.startsWith("min:")) {
            return true;
        }
        if (hint == null || hint.isBlank()) return false;
        String hLower = hint.toLowerCase(Locale.ROOT);
        String tLower = tgt.toLowerCase(Locale.ROOT);
        return hLower.equals(tLower) || hLower.contains(tLower) || tLower.contains(hLower);
    }

    private void presentStepConversation(
            Player player,
            StoryPlayerState state,
            NpcCharacter ch,
            StoryStep step,
            String anchorId,
            boolean isBw,
            boolean isReminder
    ) {
        String fullSpeech = resolveDynamicTokens(String.join(" ", step.getDialogueLines()));
        backend.speakSlides(anchorId, player,
                SpeechBubbleRenderer.buildOverheadBubbleSlides(bubbleTheme(player, ch), fullSpeech, isBw));

        StoryPlayerState.QuestProgress qp = state.getQuest(step.getStepId());
        int prog = qp != null ? qp.getCounter(step.getActionType().name()) : 0;
        String resolvedObj = resolveDynamicTokens(step.getObjective());
        String taskLine = step.hasPhysicalAction()
                ? ("&#FBBF24Objective: &#FFFFFF" + resolvedObj
                + (step.getActionCount() > 1 ? " &8[&#0CBF93" + prog + "/" + step.getActionCount() + "&8]" : ""))
                : (!resolvedObj.isBlank() ? "&#38BDF8Objective: &#BAE6FD" + resolvedObj : null);

        List<DialogueChoiceButton> btns = new ArrayList<>();
        for (DialogueChoiceNode node : step.getChoices()) {
            boolean locked = false;
            StringBuilder hover = new StringBuilder(node.getTooltip());
            for (String rf : node.getRequireFlags()) {
                if (!state.hasFlag(rf)) {
                    locked = true;
                    hover.append("\n&cMissing Lead: ").append(rf);
                }
            }
            if (node.getRequireMinClearance() > 0 && getClearanceLevel(player) < node.getRequireMinClearance()) {
                locked = true;
                hover.append("\n&cRequires Clearance Lv.").append(node.getRequireMinClearance());
            }
            if (!node.getRequireSkill().isBlank() && node.getRequireSkillLevel() > 0
                    && getPlayerSkillLevel(player, node.getRequireSkill()) < node.getRequireSkillLevel()) {
                locked = true;
                hover.append("\n&cRequires Skill ").append(node.getRequireSkill()).append(" Lv.").append(node.getRequireSkillLevel());
            }
            btns.add(new DialogueChoiceButton(
                    node.getLabel(),
                    "/dcnpc choose " + step.getStepId() + " " + node.getId(),
                    hover.toString().trim(),
                    locked,
                    ch.getFactionTheme().getPrimaryHex()
            ));
        }

        // Spawn left/right floating interactive Question Bubbles (10s max) when this step asks a choice question
        if (!step.getChoices().isEmpty()) {
            List<dc.dcessentials.modules.npc.backend.PhoenixNpcHologramManager.FloatingChoiceSpec> floating = new ArrayList<>();
            for (int i = 0; i < step.getChoices().size() && i < 3; i++) {
                DialogueChoiceNode node = step.getChoices().get(i);
                DialogueChoiceButton btn = btns.get(i);
                var normVis = SpeechBubbleRenderer.buildChoiceBubbleVisual(btn, i, false, isBw);
                var hovVis = SpeechBubbleRenderer.buildChoiceBubbleVisual(btn, i, true, isBw);
                floating.add(new dc.dcessentials.modules.npc.backend.PhoenixNpcHologramManager.FloatingChoiceSpec(
                        step.getStepId(), node.getId(),
                        normVis.lines(), hovVis.lines(),
                        normVis.customPanelBacked(), btn.locked()
                ));
            }
            backend.showChoiceBubbles(anchorId, player, floating);
        }

        if (btns.isEmpty() && isReminder && step.getActionType() == StageActionType.NONE) {
            btns.add(new DialogueChoiceButton("Claim & Continue", "/dcnpc continue " + step.getStepId(), "Claim chapter rewards", false, "#0CBF93"));
        }

        String continueCmd = (btns.isEmpty() && isReminder && step.getActionType() == StageActionType.NONE)
                ? "/dcnpc continue " + step.getStepId()
                : null;
        // Player is already standing at step's assigned speaker: never show redundant [TRACK] or [TRAVEL]
        TranscriptActionBar actionBar = new TranscriptActionBar(
                null,
                null,
                null,
                continueCmd,
                continueCmd != null && step.getRewards().hasAnyReward(),
                ch.getServiceCommand(),
                ch.getServiceTitle()
        );

        SpeechBubbleRenderer.sendChatTranscript(
                player,
                ch.getShortName(),
                ch.getRole(),
                ch.getFactionTheme(),
                fullSpeech,
                isReminder ? "Let's review your current objective..." : null,
                taskLine,
                btns,
                actionBar,
                isBw
        );
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.35f);
    }

    private boolean completeStepAndReward(
            Player player,
            StoryPlayerState state,
            @Nullable NpcCharacter ch,
            StoryStep step,
            String anchorId,
            boolean isBw
    ) {
        // Guard: steps requiring TALK_CHOICE cannot auto-complete until choice selected
        StoryPlayerState.QuestProgress qp = state.getQuest(step.getStepId());
        if (qp == null) {
            qp = activateStep(player, state, step);
        }
        if ("COMPLETED".equalsIgnoreCase(qp.getStatus())) return false;
        if (step.requiresChoiceSelection() && qp.getChoiceKey().isBlank()) return false;
        if (step.hasPhysicalAction() && !"READY".equalsIgnoreCase(qp.getStatus())
                && qp.getCounter(step.getActionType().name()) < step.getActionCount()) {
            return false;
        }

        qp.setStatus("COMPLETED");
        progressStore.persistQuest(player.getUniqueId(), qp);

        String speakerName = ch != null ? ch.getShortName() : step.getSpeakerId();
        String speakerRole = ch != null ? ch.getRole() : "";
        NpcFactionTheme theme = ch != null ? ch.getFactionTheme() : NpcFactionTheme.REBELLION;

        String compText = String.join(" ", step.getCompletionLines());
        if (!compText.isBlank()) {
            backend.speakSlides(anchorId, player,
                    SpeechBubbleRenderer.buildOverheadBubbleSlides(bubbleTheme(player, ch), compText, isBw));
            String nextId = !step.getNextNpcId().isBlank() ? step.getNextNpcId() : null;
            NavGuidance nav = nextId != null
                    ? buildNavGuidance(player, ch != null ? ch.getId() : null, nextId, step.getWarpZoneId(),
                            "&#0CBF93Next Contact: &#FFFFFF" + formatNpcName(nextId))
                    : new NavGuidance(null, null, null, null);
            TranscriptActionBar compBar = new TranscriptActionBar(
                    nav.trackTarget(),
                    nav.trackLabel(),
                    nav.warpZone(),
                    null,
                    false,
                    ch != null ? ch.getServiceCommand() : null,
                    ch != null ? ch.getServiceTitle() : null
            );
            SpeechBubbleRenderer.sendChatTranscript(player, speakerName, speakerRole, theme, compText, null,
                    nav.hintLine(), List.of(), compBar, isBw);
        }

        // Apply multi-pillar rewards directly
        StoryRewardBundle rew = step.getRewards();
        grantRewards(player, step, rew);

        // Execute post-completion NPC cinematic walk/phase BEFORE syncing view so destination anchor waits for arrival
        if (step.getPostAction() == StoryStep.PostAction.WALK_AND_ANCHOR && !step.getNextAnchorId().isBlank()) {
            triggerWalkTransition(player, ch, step, anchorId, isBw);
        } else if (step.getPostAction() == StoryStep.PostAction.POOF_PHASE && !step.getNextAnchorId().isBlank()) {
            triggerPoofTransition(player, ch, step, anchorId);
        }

        // Auto-activate next sequential step if its speaker is ready, and sync NPC visibility
        backend.syncPlayerView(player);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.85f, 1.3f);

        // Open GemShop Mission Reward showcase when rewarding tangible items/chips/cash
        if (rew.hasAnyReward() && plugin.getMissionRewardGUI() != null) {
            plugin.getMissionRewardGUI().openStoryStep(player, ch, step);
        }
        return true;
    }

    private void grantRewards(Player player, StoryStep step, StoryRewardBundle rew) {
        if (rew.getCash() > 0 && plugin.getForgeManager() != null) {
            plugin.getForgeManager().depositCoins(player, rew.getCash());
        }
        if (rew.getChipsCount() > 0) {
            giveCasinoChips(player, rew.getChipsCount(), rew.getChipDenomination());
        }
        if (!rew.getDceItemId().isBlank()) {
            giveDceItem(player, rew.getDceItemId(), rew.getDceItemAmount());
        }
        if (rew.getClearanceXp() > 0 && plugin.getDcXpService() != null) {
            plugin.getDcXpService().updateHighWatermark(
                    player, "story_step_" + step.getStepId(), 1, rew.getClearanceXp(), "Story: " + step.getTitle());
        }
        if (rew.getSkillXp() > 0 && !rew.getSkillTarget().isBlank()) {
            AdaptHook.giveXp(player, rew.getSkillTarget(), rew.getSkillXp());
        }
        for (var e : rew.getRepDeltas().entrySet()) {
            progressStore.adjustReputation(player.getUniqueId(), normalizeFactionKey(e.getKey()), e.getValue());
        }
        for (String cmd : rew.getCommands()) {
            if (cmd == null || cmd.isBlank()) continue;
            String formatted = cmd.replace("%player%", player.getName()).replace("%%player%%", player.getName());
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), formatted);
        }
    }

    private boolean checkGatesAndExplain(Player player, NpcCharacter ch, StoryStep step, String anchorId, boolean isBw) {
        if (step.getMinClearance() > 0 && getClearanceLevel(player) < step.getMinClearance()) {
            String msg = "Clearance Gate: You need Operative Clearance Lv." + step.getMinClearance()
                    + " before this dossier opens. Check /clearance to advance!";
            backend.speakSlides(anchorId, player,
                    SpeechBubbleRenderer.buildOverheadBubbleSlides(bubbleTheme(player, ch), msg, isBw));
            DCMessage.sendWarning(player, msg);
            player.playSound(player.getLocation(), Sound.BLOCK_CHEST_LOCKED, 0.8f, 1.0f);
            return false;
        }
        if (!step.getRequiredSkill().isBlank() && step.getRequiredSkillLevel() > 0
                && getPlayerSkillLevel(player, step.getRequiredSkill()) < step.getRequiredSkillLevel()) {
            String msg = "Skill Check: Train Skill '" + step.getRequiredSkill() + "' to Level "
                    + step.getRequiredSkillLevel() + " inside /skills first.";
            backend.speakSlides(anchorId, player,
                    SpeechBubbleRenderer.buildOverheadBubbleSlides(bubbleTheme(player, ch), msg, isBw));
            DCMessage.sendWarning(player, msg);
            return false;
        }
        return true;
    }

    private StoryPlayerState.QuestProgress activateStep(Player player, StoryPlayerState state, StoryStep step) {
        long now = System.currentTimeMillis();
        StoryPlayerState.QuestProgress qp = new StoryPlayerState.QuestProgress(
                step.getStepId(), "ACTIVE", step.getStepIndex(), "", "", now, now
        );
        state.getQuests().put(step.getStepId(), qp);
        state.setPinnedQuestId(step.getStepId());
        progressStore.persistQuest(player.getUniqueId(), qp);
        return qp;
    }

    private enum StepMatchMode {
        READY_OR_INSTANT, ACTIVE_ONLY, AVAILABLE
    }

    private StoryStep findStepForSpeaker(Player player, StoryPlayerState state, String charId, StepMatchMode mode) {
        List<StoryArc> sortedArcs = new ArrayList<>(arcRegistry.getAllArcs());
        sortedArcs.sort(Comparator.comparingInt(StoryArc::getSortOrder));
        for (StoryArc arc : sortedArcs) {
            for (StoryStep step : arc.getSteps()) {
                if (!step.getSpeakerId().equalsIgnoreCase(charId)) continue;
                StoryPlayerState.QuestProgress qp = state.getQuest(step.getStepId());
                boolean isDone = qp != null && "COMPLETED".equalsIgnoreCase(qp.getStatus());
                boolean isActive = qp != null && ("ACTIVE".equalsIgnoreCase(qp.getStatus()) || "READY".equalsIgnoreCase(qp.getStatus()));
                boolean isReady = qp != null && "READY".equalsIgnoreCase(qp.getStatus());

                if (mode == StepMatchMode.READY_OR_INSTANT) {
                    if (isReady || (isActive && step.getActionType() == StageActionType.NONE && !step.requiresChoiceSelection())) {
                        return step;
                    }
                } else if (mode == StepMatchMode.ACTIVE_ONLY) {
                    if (isActive && !isDone) return step;
                } else if (mode == StepMatchMode.AVAILABLE) {
                    if (!isDone && !isActive && isPrerequisiteMet(player, state, step)) {
                        return step;
                    }
                }
            }
        }
        return null;
    }

    public boolean isPrerequisiteMet(StoryPlayerState state, StoryStep step) {
        return isPrerequisiteMet(null, state, step);
    }

    public boolean isPrerequisiteMet(@Nullable Player player, StoryPlayerState state, StoryStep step) {
        if (step.getRequiresStep() != null && !step.getRequiresStep().isBlank()) {
            if (!state.isQuestCompleted(step.getRequiresStep())) return false;
        }
        if (!step.getRequiresAnySteps().isEmpty()) {
            boolean anyMet = false;
            for (String reqId : step.getRequiresAnySteps()) {
                if (state.isQuestCompleted(reqId)) {
                    anyMet = true;
                    break;
                }
            }
            if (!anyMet) return false;
        }
        for (String forbidId : step.getForbidCompletedSteps()) {
            if (state.isQuestCompleted(forbidId)) {
                return false;
            }
        }
        if (!step.getRequirePermission().isBlank()) {
            if (player == null || !player.hasPermission(step.getRequirePermission())) return false;
        }
        if (!step.getForbidPermission().isBlank()) {
            if (player != null && player.hasPermission(step.getForbidPermission())) return false;
        }
        return true;
    }

    public StoryStep getPrimaryActiveOrNextStep(Player player) {
        StoryPlayerState state = progressStore.getState(player);
        List<StoryArc> sortedArcs = new ArrayList<>(arcRegistry.getAllArcs());
        sortedArcs.sort(Comparator.comparingInt(StoryArc::getSortOrder));
        for (StoryArc arc : sortedArcs) {
            if (!arc.isMainStoryline()) continue;
            for (StoryStep step : arc.getSteps()) {
                if (state.isQuestCompleted(step.getStepId())) continue;
                if (!isPrerequisiteMet(player, state, step)) continue;
                return step;
            }
        }
        return null;
    }

    private void playAmbientConversation(Player player, NpcCharacter ch, String anchorId, boolean isBw) {
        List<String> lines = ch.getAmbientLines();
        String quote = resolveDynamicTokens(!lines.isEmpty()
                ? lines.get(ThreadLocalRandom.current().nextInt(lines.size()))
                : (ch.getQuote() != null && !ch.getQuote().isBlank() ? ch.getQuote() : "Stay sharp, Operative."));

        backend.speakSlides(anchorId, player,
                SpeechBubbleRenderer.buildOverheadBubbleSlides(bubbleTheme(player, ch), quote, isBw));

        StoryStep active = getPrimaryActiveOrNextStep(player);
        NavGuidance nav;
        if (active != null && !active.getSpeakerId().equalsIgnoreCase(ch.getId())) {
            String targetWarp = resolveWarpForNpc(active.getSpeakerId(), null);
            nav = buildNavGuidance(player, ch.getId(), active.getSpeakerId(), targetWarp,
                    "&#94A3B8Active Directive: &#FFFFFF" + active.getTitle());
        } else {
            String doneOrHere = active == null
                    ? "&#0CBF93All main chapters cleared — explore Memory Mirrors in Abyssal!"
                    : "&#94A3B8Active Directive: &#FFFFFF" + active.getTitle() + " &8— &#0CBF93Speak right here to proceed.";
            nav = new NavGuidance(null, null, null, doneOrHere);
        }
        TranscriptActionBar ambientBar = new TranscriptActionBar(
                nav.trackTarget(),
                nav.trackLabel(),
                nav.warpZone(),
                null,
                false,
                ch.getServiceCommand(),
                ch.getServiceTitle()
        );
        SpeechBubbleRenderer.sendChatTranscript(
                player, ch.getShortName(), ch.getRole(), ch.getFactionTheme(), quote, null, nav.hintLine(), List.of(), ambientBar, isBw
        );
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.55f, 1.45f);
    }

    public void giveCasinoChips(Player player, int count, double denom) {
        if (player == null || count <= 0) return;
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Vegas")) {
                Class<?> apiCls = Class.forName("com.github.Shimado.vegasapi.VegasAPI");
                Object chipUtil = apiCls.getMethod("getChipUtil").invoke(null);
                if (chipUtil == null) {
                    Object vp = Bukkit.getPluginManager().getPlugin("Vegas");
                    if (vp != null) chipUtil = vp.getClass().getMethod("getChipUtil").invoke(vp);
                }
                if (chipUtil != null) {
                    Object res = chipUtil.getClass().getMethod("getChip", double.class, int.class).invoke(chipUtil, denom, count);
                    if (res instanceof ItemStack st && !st.getType().isAir()) {
                        var left = player.getInventory().addItem(st);
                        left.values().forEach(rem -> player.getWorld().dropItemNaturally(player.getLocation(), rem));
                        DCMessage.sendGeneral(player, "Received &#FACC15" + count + "x $" + (long) denom + " Casino Chips&#0CBF93!");
                        return;
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (plugin.getForgeManager() != null) {
            plugin.getForgeManager().depositCoins(player, count * denom);
        }
    }

    private boolean consumePlayerChipsValue(Player player, double minTotal, boolean consume) {
        var rs = plugin.getRandomScriptsManager();
        var butler = rs != null ? rs.getCasinoButlerService() : null;
        if (butler == null) return false;

        double total = 0.0;
        List<Integer> matchingSlots = new ArrayList<>();
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack st = contents[i];
            if (st == null || st.getType().isAir()) continue;
            double v = butler.evaluateVegasChip(st);
            if (v > 0.0) {
                total += v;
                matchingSlots.add(i);
            }
        }
        if (total + 1e-6 < minTotal) return false;
        if (!consume) return true;

        double remainingToTake = minTotal;
        for (int slot : matchingSlots) {
            if (remainingToTake <= 1e-6) break;
            ItemStack st = player.getInventory().getItem(slot);
            if (st == null || st.getType().isAir()) continue;
            double stackVal = butler.evaluateVegasChip(st);
            double singleVal = stackVal / Math.max(1, st.getAmount());
            if (stackVal <= remainingToTake + 1e-6) {
                player.getInventory().setItem(slot, null);
                remainingToTake -= stackVal;
            } else {
                int removeUnits = (int) Math.ceil(remainingToTake / singleVal);
                int left = Math.max(0, st.getAmount() - removeUnits);
                if (left == 0) player.getInventory().setItem(slot, null);
                else st.setAmount(left);
                remainingToTake = 0.0;
            }
        }
        player.updateInventory();
        return true;
    }

    private void giveDceItem(Player player, String itemId, int amount) {
        var itemMod = plugin.getItemModule();
        if (itemMod == null || itemMod.getItemRegistry() == null) return;
        ItemStack stack = itemMod.getItemRegistry().createItemStack(itemId, Math.max(1, amount));
        if (stack == null || stack.getType().isAir()) return;
        String niceName = resolveReadableItemName(stack, itemId);
        var overflow = player.getInventory().addItem(stack);
        overflow.values().forEach(drop -> player.getWorld().dropItemNaturally(player.getLocation(), drop));
        DCMessage.sendGeneral(player, "Acquired Item: &#FACC15" + amount + "x &r" + niceName);
    }

    private static String resolveReadableItemName(ItemStack stack, String fallbackId) {
        if (stack != null && stack.hasItemMeta()) {
            var meta = stack.getItemMeta();
            if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
                String ser = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
                        .legacySection().serialize(meta.displayName());
                if (!ser.isBlank()) {
                    return ser;
                }
            }
        }
        if (fallbackId == null || fallbackId.isBlank()) return "Item";
        String[] parts = fallbackId.replace('-', '_').split("_");
        StringBuilder out = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1).toLowerCase(Locale.ROOT));
        }
        return !out.isEmpty() ? out.toString() : fallbackId;
    }

    private boolean checkAndConsumeDceItem(Player player, String itemId, boolean consume) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st == null || st.getType().isAir() || !st.hasItemMeta()) continue;
            String id = st.getItemMeta().getPersistentDataContainer().get(
                    dc.dcessentials.modules.items.model.ItemRegistry.ITEM_ID_KEY,
                    org.bukkit.persistence.PersistentDataType.STRING
            );
            if (id != null && id.equalsIgnoreCase(itemId)) {
                if (consume) {
                    if (st.getAmount() > 1) st.setAmount(st.getAmount() - 1);
                    else inv.setItem(i, null);
                }
                return true;
            }
        }
        return false;
    }

    public int getClearanceLevel(Player player) {
        var svc = plugin.getDcXpService();
        return svc != null ? svc.getState(player.getUniqueId()).getLevel() : 1;
    }

    private int getPlayerSkillLevel(Player player, String skillName) {
        if (skillName == null || skillName.isBlank() || skillName.equalsIgnoreCase("any")) {
            return AdaptHook.getHighestSkillLevel(player);
        }
        return AdaptHook.getSkillLevel(player, skillName);
    }

    private NpcCharacter resolveCharacter(String charId) {
        NpcCharacter c = arcRegistry.getCharacter(charId);
        if (c == null && plugin.getNpcRegistry() != null) {
            c = plugin.getNpcRegistry().getCharacter(charId);
        }
        return c;
    }

    private String formatNpcName(String charId) {
        NpcCharacter c = resolveCharacter(charId);
        return c != null ? c.getShortName() : charId;
    }

    public boolean trackActiveObjective(Player player) {
        if (player == null) return false;
        StoryStep next = getPrimaryActiveOrNextStep(player);
        if (next == null) {
            DCMessage.sendGeneral(player, "You have completed all main storyline chapters!");
            return false;
        }
        return trackTarget(player, next.getSpeakerId());
    }

    private record NavGuidance(
            @Nullable String trackTarget,
            @Nullable String trackLabel,
            @Nullable String warpZone,
            @Nullable String hintLine
    ) {}

    private NavGuidance buildNavGuidance(
            Player player,
            @Nullable String currentSpeakerId,
            @Nullable String targetNpcId,
            @Nullable String preferredWarpZone,
            String hintPrefix
    ) {
        if (targetNpcId == null || targetNpcId.isBlank()) {
            return new NavGuidance(null, null, null, hintPrefix);
        }
        // Already standing at the target NPC -> suppress both [TRACK] and [TRAVEL]
        if (currentSpeakerId != null && targetNpcId.equalsIgnoreCase(currentSpeakerId)) {
            return new NavGuidance(null, null, null, hintPrefix);
        }

        String targetName = formatNpcName(targetNpcId);
        Location targetLoc = resolveNpcTargetLocation(player, targetNpcId);
        if (targetLoc == null || targetLoc.getWorld() == null) {
            // Unplaced/unloaded NPC anchor: never claim distance or broken fast-travel
            return new NavGuidance(null, null, null, hintPrefix + " &8— &7Speak with &#FFFFFF" + targetName + "&7.");
        }

        boolean sameWorld = targetLoc.getWorld().equals(player.getWorld());
        double distance = sameWorld ? player.getLocation().distance(targetLoc) : -1.0;

        // Already practically standing beside the target NPC
        if (sameWorld && distance < 18.0) {
            return new NavGuidance(null, null, null, hintPrefix + " &8— &#0CBF93Speak with &#FFFFFF" + targetName + " &#0CBF93right here.");
        }

        String pWorldLow = player.getWorld().getName().toLowerCase(Locale.ROOT);
        String tWorldLow = targetLoc.getWorld().getName().toLowerCase(Locale.ROOT);
        boolean bothInSpawnHub = sameWorld && (pWorldLow.startsWith("spawn_") || pWorldLow.equals("spawn"))
                && (tWorldLow.startsWith("spawn_") || tWorldLow.equals("spawn"));
        double travelThreshold = bothInSpawnHub ? 500.0 : 350.0;
        boolean farAway = (!sameWorld || distance >= travelThreshold);

        if (farAway) {
            String warp = resolveWarpForNpc(targetNpcId, preferredWarpZone);
            String farMsg = hintPrefix + " &8— &#38BDF8" + targetName + " is quite far, fast travel below.";
            return new NavGuidance(targetNpcId, targetName, warp, farMsg);
        }

        String closeMsg = hintPrefix + " &8— &7" + targetName + " is close (" + Math.round(distance) + "m), just make your way there.";
        return new NavGuidance(targetNpcId, targetName, null, closeMsg);
    }

    private String resolveWarpForNpc(String charId, @Nullable String explicitWarp) {
        if (explicitWarp != null && !explicitWarp.isBlank()) {
            return explicitWarp;
        }
        // Check if any prerequisite step specifies the destination warp for this speaker
        if (charId != null) {
            for (StoryArc arc : arcRegistry.getAllArcs()) {
                for (StoryStep st : arc.getSteps()) {
                    if (charId.equalsIgnoreCase(st.getNextNpcId()) && !st.getWarpZoneId().isBlank()) {
                        return st.getWarpZoneId();
                    }
                }
            }
        }
        return resolveDistrictWarp(charId);
    }

    private String resolveDistrictWarp(String charId) {
        NpcCharacter ch = resolveCharacter(charId);
        if (ch == null || ch.getDistrict() == null) return "command";
        return switch (ch.getDistrict()) {
            case PORT_BLACKMARKET -> "port_blackmarket";
            case CASINO_CLUB -> "casino_vip";
            case ABYSSAL -> "abyssal";
            case SLUMS -> "slums";
            case CITADEL -> "citadel";
            default -> "command";
        };
    }

    private @Nullable Location resolveNpcTargetLocation(Player player, String rawTargetId) {
        if (player == null || rawTargetId == null || rawTargetId.isBlank()) return null;
        String clean = rawTargetId.contains(":") ? rawTargetId.split(":")[0] : rawTargetId;
        StoryStep asStep = arcRegistry.getStep(clean);
        String charId = asStep != null ? asStep.getSpeakerId() : clean.toLowerCase(Locale.ROOT);
        NpcCharacter ch = resolveCharacter(charId);
        if (ch == null) return null;

        NpcAnchorSpec chosenSpec = null;
        for (NpcAnchorSpec spec : arcRegistry.getAnchorsForCharacter(ch.getId())) {
            if (evaluateVisibilityRule(player, spec.getVisibilityRule())) {
                chosenSpec = spec;
                break;
            }
        }
        if (chosenSpec == null) {
            chosenSpec = ch.getPrimaryAnchor();
        }
        Location targetLoc = null;
        if (chosenSpec != null) {
            String wAnchor = resolveWorldAnchorId(player, chosenSpec.getAnchorId());
            targetLoc = backend.getAnchorLocation(wAnchor);
            if (targetLoc == null) {
                targetLoc = mapLocationToPlayerWorld(player, chosenSpec.toLocation());
            }
        }
        if (targetLoc == null) {
            targetLoc = backend.getAnchorLocation(resolveWorldAnchorId(player, ch.getId() + "_default"));
        }
        return targetLoc;
    }

    public boolean trackTarget(Player player, String rawTargetId) {
        if (player == null || rawTargetId == null || rawTargetId.isBlank()) return false;
        String clean = rawTargetId.contains(":") ? rawTargetId.split(":")[0] : rawTargetId;
        StoryStep asStep = arcRegistry.getStep(clean);
        String charId = asStep != null ? asStep.getSpeakerId() : clean.toLowerCase(Locale.ROOT);
        NpcCharacter ch = resolveCharacter(charId);
        Location targetLoc = resolveNpcTargetLocation(player, rawTargetId);
        if (ch == null || targetLoc == null || targetLoc.getWorld() == null) return false;

        if (!targetLoc.getWorld().equals(player.getWorld())) {
            DCMessage.sendWarp(player, "&#FFFFFF" + ch.getShortName() + " &#BAE6FDis stationed in district world &#FFFFFF"
                    + targetLoc.getWorld().getName() + "&#BAE6FD.");
            return true;
        }
        if (plugin.getWaypointManager() != null) {
            plugin.getWaypointManager().setWaypoint(player, targetLoc, true);
        }
        DCMessage.sendGeneral(player, "HUD Waypoint locked on &#FFFFFF" + ch.getShortName()
                + " &8(" + targetLoc.getBlockX() + ", " + targetLoc.getBlockY() + ", " + targetLoc.getBlockZ() + ")&#0CBF93.");
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.4f);
        return true;
    }

    private void triggerPoofTransition(Player player, @Nullable NpcCharacter ch, StoryStep step, String spokenAnchorId) {
        String fromBase = stripMirrorSuffix(spokenAnchorId != null && !spokenAnchorId.isBlank() ? spokenAnchorId : step.getNpcAnchorId());
        String toBase = stripMirrorSuffix(step.getNextAnchorId());
        if (toBase.isBlank() || fromBase.equalsIgnoreCase(toBase)) return;

        Location fromLoc = backend.getAnchorLocation(resolveWorldAnchorId(player, fromBase));
        if (fromLoc == null) {
            NpcAnchorSpec fs = arcRegistry.getAnchor(fromBase);
            if (fs != null) fromLoc = mapLocationToPlayerWorld(player, fs.toLocation());
        }
        Location toLoc = backend.getAnchorLocation(resolveWorldAnchorId(player, toBase));
        if (toLoc == null) {
            NpcAnchorSpec ts = arcRegistry.getAnchor(toBase);
            if (ts != null) toLoc = mapLocationToPlayerWorld(player, ts.toLocation());
        }
        if (fromLoc != null && fromLoc.getWorld() != null && fromLoc.getWorld().equals(player.getWorld())) {
            player.spawnParticle(Particle.CLOUD, fromLoc.clone().add(0, 1.0, 0), 18, 0.35, 0.45, 0.35, 0.03);
            player.spawnParticle(Particle.PORTAL, fromLoc.clone().add(0, 1.0, 0), 22, 0.35, 0.5, 0.35, 0.08);
            player.playSound(fromLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.75f, 1.25f);
        }
        if (toLoc != null && toLoc.getWorld() != null && toLoc.getWorld().equals(player.getWorld())) {
            Location arrival = toLoc.clone().add(0, 1.0, 0);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && arrival.getWorld().equals(player.getWorld())) {
                    player.spawnParticle(Particle.END_ROD, arrival, 14, 0.3, 0.45, 0.3, 0.02);
                }
            }, 3L);
        }
    }

    private void triggerWalkTransition(Player player, @Nullable NpcCharacter ch, StoryStep step, String spokenAnchorId, boolean isBw) {
        String fromBase = stripMirrorSuffix(spokenAnchorId != null && !spokenAnchorId.isBlank() ? spokenAnchorId : step.getNpcAnchorId());
        String toBase = stripMirrorSuffix(step.getNextAnchorId());
        if (toBase.isBlank() || fromBase.equalsIgnoreCase(toBase)) return;

        String worldFromAnchor = resolveWorldAnchorId(player, fromBase);
        String worldToAnchor = resolveWorldAnchorId(player, toBase);

        Location startLoc = backend.getAnchorLocation(worldFromAnchor);
        if (startLoc == null) {
            NpcAnchorSpec fs = arcRegistry.getAnchor(fromBase);
            if (fs != null) startLoc = mapLocationToPlayerWorld(player, fs.toLocation());
        }
        Location destLoc = backend.getAnchorLocation(worldToAnchor);
        if (destLoc == null) {
            NpcAnchorSpec ts = arcRegistry.getAnchor(toBase);
            if (ts != null) destLoc = mapLocationToPlayerWorld(player, ts.toLocation());
        }
        if (startLoc == null || destLoc == null || startLoc.getWorld() == null
                || !startLoc.getWorld().equals(destLoc.getWorld())) {
            return;
        }

        String wLower = player.getWorld().getName().toLowerCase(Locale.ROOT);
        boolean isSnow = wLower.contains("snow");
        var skinVar = plugin.getCitizensMigrationService() != null
                ? plugin.getCitizensMigrationService().resolveSkinVariant(step.getSpeakerId())
                : PhoenixNpcBackend.SignedSkinVariant.EMPTY;
        String skinVal = isBw && !skinVar.bwVal().isBlank() ? skinVar.bwVal()
                : (isSnow && !skinVar.snowVal().isBlank() ? skinVar.snowVal() : skinVar.primeVal());
        String skinSig = isBw && !skinVar.bwSig().isBlank() ? skinVar.bwSig()
                : (isSnow && !skinVar.snowSig().isBlank() ? skinVar.snowSig() : skinVar.primeSig());
        String display = ch != null ? ("&" + ch.getFactionTheme().getPrimaryHex() + "&l" + ch.getShortName()) : step.getSpeakerId();

        backend.setWalkAnchorHidden(player.getUniqueId(), worldFromAnchor, true);
        backend.setWalkAnchorHidden(player.getUniqueId(), worldToAnchor, true);
        Location finalDest = destLoc.clone();
        backend.spawnWalkTransition(player, step.getSpeakerId(), display, startLoc, finalDest, skinVal, skinSig, () -> {
            backend.setWalkAnchorHidden(player.getUniqueId(), worldFromAnchor, false);
            backend.setWalkAnchorHidden(player.getUniqueId(), worldToAnchor, false);
            if (player.isOnline()) {
                backend.syncPlayerView(player);
                if (finalDest.getWorld() != null && finalDest.getWorld().equals(player.getWorld())) {
                    player.spawnParticle(Particle.END_ROD, finalDest.clone().add(0, 1.0, 0), 12, 0.25, 0.45, 0.25, 0.02);
                }
            }
        });
    }

    private Location mapLocationToPlayerWorld(Player player, Location loc) {
        if (player == null || loc == null || loc.getWorld() == null) return loc;
        String pW = player.getWorld().getName().toLowerCase(Locale.ROOT);
        String lW = loc.getWorld().getName().toLowerCase(Locale.ROOT);
        boolean playerSpawn = pW.contains("spawn");
        boolean locSpawn = lW.contains("spawn");
        if (playerSpawn && locSpawn && !pW.equals(lW)) {
            Location mapped = loc.clone();
            mapped.setWorld(player.getWorld());
            return mapped;
        }
        return loc;
    }

    private String resolveWorldAnchorId(Player player, String baseAnchorId) {
        if (baseAnchorId == null || baseAnchorId.isBlank()) return "";
        String w = player.getWorld().getName().toLowerCase(Locale.ROOT);
        if (w.contains("snow") && backend.hasAnchor(baseAnchorId + "__snow")) return baseAnchorId + "__snow";
        if ((w.contains("bw") || w.contains("void")) && backend.hasAnchor(baseAnchorId + "__bw")) return baseAnchorId + "__bw";
        return baseAnchorId;
    }

    private static String stripMirrorSuffix(String raw) {
        return raw == null ? "" : raw.replaceFirst("__(snow|bw)$", "");
    }

    /** World -> Faction -> Venue bubble style (BW / Snow / Empire / Resistance / Slums / Club / Casino / Main). */
    private static NpcFactionTheme bubbleTheme(Player player, NpcCharacter ch) {
        String w = player != null && player.getWorld() != null ? player.getWorld().getName() : "";
        return NpcFactionTheme.resolveBubbleTheme(ch, w, null);
    }

    private static boolean isBwWorld(String wName) {
        if (wName == null) return false;
        String l = wName.toLowerCase(Locale.ROOT);
        return l.contains("bw") || l.contains("void") || l.contains("drain");
    }

    private static String normalizeFactionKey(String raw) {
        if (raw == null) return StoryPlayerState.FACTION_REBELLION;
        String k = raw.trim().toLowerCase(Locale.ROOT);
        if (k.contains("under") || k.contains("black") || k.contains("casino")) return StoryPlayerState.FACTION_UNDERWORLD;
        if (k.contains("imp") || k.contains("heat") || k.contains("emp")) return StoryPlayerState.FACTION_IMPERIAL_HEAT;
        return StoryPlayerState.FACTION_REBELLION;
    }

    public static String resolveDynamicTokens(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) return raw == null ? "" : raw;
        if (!raw.contains("%dragoncote_slums_door_count%")) return raw;
        int count = 6;
        try {
            DCCosmetics inst = DCCosmetics.getInstance();
            if (inst != null && inst.getRandomScriptsManager() != null
                    && inst.getRandomScriptsManager().getSlumsWorldService() != null) {
                int c = inst.getRandomScriptsManager().getSlumsWorldService().getPortalDoors().size();
                if (c > 0) count = c;
            }
        } catch (Throwable ignored) {}
        return raw.replace("%dragoncote_slums_door_count%", String.valueOf(count));
    }
}
