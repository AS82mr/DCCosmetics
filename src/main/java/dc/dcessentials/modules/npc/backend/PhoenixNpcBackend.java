package dc.dcessentials.modules.npc.backend;

import com.phoenixplugins.phoenixnpcs.PhoenixNPCs;
import com.phoenixplugins.phoenixnpcs.api.ClickType;
import com.phoenixplugins.phoenixnpcs.api.NpcHandle;
import com.phoenixplugins.phoenixnpcs.api.NpcMovement;
import com.phoenixplugins.phoenixnpcs.api.PhoenixNPCsAPI;
import com.phoenixplugins.phoenixnpcs.api.events.NpcInteractEvent;
import com.phoenixplugins.phoenixnpcs.api.events.NpcsLoadEvent;
import com.phoenixplugins.phoenixnpcs.lib.common.nms.interfaces.entity.enums.Pose;
import com.phoenixplugins.phoenixnpcs.limits.NpcRules;
import com.phoenixplugins.phoenixnpcs.managers.NpcsManager;
import com.phoenixplugins.phoenixnpcs.managers.npc.Npc;
import com.phoenixplugins.phoenixnpcs.managers.npc.NpcData;
import com.phoenixplugins.phoenixnpcs.managers.npc.NpcEngine;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import dc.dcessentials.modules.npc.model.NpcEngineMode;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * PhoenixNPCs 1.6.1 packet-based backend for DCNPC v2.
 * <p>
 * Drives zero-entity persistent storyline anchors, per-player visibility conditions
 * ({@code [dcnpc]}), ModelEngine dynamic UserLimb & baked blueprints, overhead
 * interaction speech bubbles, and per-player walk transitions.
 */
public class PhoenixNpcBackend implements NpcVisualBackend, Listener {

    public static final String GROUP_STORY = "dcnpc";
    public static final String GROUP_DECO = "dcnpc_deco";
    public static final String CONDITION_PREFIX = "dcnpc";

    private PhoenixNpcHologramManager hologramManager;
    private final Map<UUID, Set<String>> walkHiddenAnchors = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeWalkDeadlines = new ConcurrentHashMap<>();

    private final DCCosmetics plugin;
    private InteractionHandler interactionHandler;
    private ConditionEvaluator conditionEvaluator;
    private boolean hooksRegistered = false;

    public PhoenixNpcBackend(DCCosmetics plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean isAvailable() {
        try {
            Plugin p = Bukkit.getPluginManager().getPlugin("PhoenixNPCs");
            return p != null && p.isEnabled() && PhoenixNPCsAPI.isAvailable();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private PhoenixNPCs corePlugin() {
        NpcsManager mgr = null;
        try {
            Object api = PhoenixNPCsAPI.get();
            // Register condition & inspect via official PhoenixNPCs plugin singleton cleanly
            Plugin p = Bukkit.getPluginManager().getPlugin("PhoenixNPCs");
            if (p != null) {
                var getPlugin = p.getClass().getMethod("getPlugin");
                return (PhoenixNPCs) getPlugin.invoke(p);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    @Override
    public void setInteractionCallback(InteractionHandler callback) {
        this.interactionHandler = callback;
    }

    @Override
    public void setConditionEvaluator(ConditionEvaluator evaluator) {
        this.conditionEvaluator = evaluator;
    }

    @Override
    public void registerHooks() {
        ensureHologramManagerStarted();
        if (!hooksRegistered) {
            Bukkit.getPluginManager().registerEvents(this, plugin);
            hooksRegistered = true;
        }
        if (!isAvailable()) return;

        try {
            PhoenixNPCsAPI.get().unregisterCondition(CONDITION_PREFIX);
            PhoenixNPCsAPI.get().registerCondition(CONDITION_PREFIX, "<rule>", (player, expr) -> {
                if (conditionEvaluator == null) return "true";
                return conditionEvaluator.test(player, expr) ? "true" : "false";
            });
            PhoenixNPCsAPI.get().unregisterAction("DCNPC_TALK");
            PhoenixNPCsAPI.get().registerAction("DCNPC_TALK", "<anchorId>", (npc, player, arg) -> {
                if (interactionHandler != null && player != null) {
                    interactionHandler.onInteract(player, npc.getIdentifier(), false);
                }
                return true;
            });
        } catch (Throwable t) {
            plugin.getLogger().warning("[PhoenixNpcBackend] Hook registration deferred: " + t.getMessage());
        }
    }

    @Override
    public void unregisterHooks() {
        if (hologramManager != null) {
            hologramManager.stop();
        }
        if (hooksRegistered) {
            HandlerList.unregisterAll(this);
            hooksRegistered = false;
        }
        if (!isAvailable()) return;
        try {
            PhoenixNPCsAPI.get().unregisterCondition(CONDITION_PREFIX);
            PhoenixNPCsAPI.get().unregisterAction("DCNPC_TALK");
            PhoenixNPCsAPI.get().removeAll(plugin);
        } catch (Throwable ignored) {}
    }

    @Override
    public boolean upsertAnchor(
            NpcAnchorSpec spec,
            String displayName,
            String groupName,
            SignedSkinVariant skin,
            String indicatorSymbol,
            String indicatorCond
    ) {
        if (!isAvailable() || spec == null) return false;
        Location loc = spec.toLocation();
        if (loc == null || loc.getWorld() == null) return false;

        PhoenixNPCs core = corePlugin();
        if (core == null) return false;
        NpcsManager mgr = core.getNpcsManager();
        if (mgr == null) return false;

        String id = sanitizeId(spec.getAnchorId());
        Npc existing = mgr.byIdentifier(id);

        // Cleanly fetch or create persistent NPC through official API
        if (existing == null) {
            if (PhoenixNPCsAPI.get().getNpc(id).isPresent()) {
                existing = mgr.byIdentifier(id);
            }
            if (existing == null) {
                PhoenixNPCsAPI.get().createPersistent(id, loc);
                existing = mgr.byIdentifier(id);
            }
        }
        if (existing == null) return false;

        NpcData data = existing.getData();
        data.setLocation(loc);
        data.setEnabled(true);
        data.setGroup(groupName != null ? groupName : GROUP_STORY);
        data.setDisplayName(FontImageUtil.replaceFontImages(ColorUtil.colorize(displayName != null ? displayName : spec.getCharacterId())));
        data.setLookAtPlayer(spec.isLookAtPlayer());
        data.setScale(spec.getScale());
        data.setShowInTab(false);
        data.setInteractionCooldown(0L);
        data.setPose(parsePose(spec.getPose()));
        data.setOcclusionCulling(false);
        data.setShowThroughWalls(false);

        // Enforce strictly zero proximity auto-talk or proximity spam + suppress vanilla floating tag duplicate
        data.setProximityActions(new ArrayList<>());
        if (data.getAppearance() != null) {
            data.getAppearance().setTalkLines(new ArrayList<>());
            data.getAppearance().setNameplateOnHover(true);
            data.getAppearance().setHoverDistance(0.01);
        }

        // World-specific skin selection (spawn_bw grayscale vs spawn_snow frost vs prime)
        String wLower = loc.getWorld().getName().toLowerCase(Locale.ROOT);
        boolean isBw = wLower.contains("bw") || wLower.contains("void");
        boolean isSnow = wLower.contains("snow");

        String val = skin.primeVal();
        String sig = skin.primeSig();
        if (isBw && skin.bwVal() != null && !skin.bwVal().isBlank()) {
            val = skin.bwVal();
            sig = skin.bwSig();
        } else if (isSnow && skin.snowVal() != null && !skin.snowVal().isBlank()) {
            val = skin.snowVal();
            sig = skin.snowSig();
        }

        NpcEngineMode mode = spec.getEngineMode();
        if (mode.isModelEngine() && spec.getModelId() != null && !spec.getModelId().isBlank()) {
            String resolvedModel = spec.getModelId();
            if (mode == NpcEngineMode.MODEL_ENGINE_BAKED && isBw && !resolvedModel.endsWith("_bw")) {
                resolvedModel = resolvedModel + "_bw";
            }
            data.setEngine(NpcEngine.MODEL_ENGINE);
            data.setModelId(resolvedModel);
            data.setIdleAnimation(spec.getIdleAnimation() != null ? spec.getIdleAnimation() : "idle");
            if (spec.getInteractAnimation() != null && !spec.getInteractAnimation().isBlank()) {
                data.setInteractAnimation(spec.getInteractAnimation());
            }
            if (val != null && !val.isBlank()) {
                data.setSkinValue(val);
                data.setSkinSignature(sig != null ? sig : "");
            }
        } else {
            data.setEngine(NpcEngine.ENTITY);
            data.setEntityType("PLAYER");
            data.setModelId("");
            if (val != null && !val.isBlank()) {
                data.setSkinValue(val);
                data.setSkinSignature(sig != null ? sig : "");
            }
        }

        // Per-player visibility condition without duplicating entities
        NpcRules rules = data.getRules();
        if (rules == null) {
            rules = new NpcRules();
            data.setRules(rules);
        }
        String visRule = spec.getVisibilityRule();
        if (visRule != null && !visRule.isBlank()) {
            rules.setShowConditions(List.of(CONDITION_PREFIX + ":" + visRule.trim() + " == true"));
        } else {
            rules.setShowConditions(new ArrayList<>());
        }

        // Floating quest status glyph indicator if provided
        if (indicatorSymbol != null && !indicatorSymbol.isBlank()) {
            data.setIndicatorSymbol(FontImageUtil.replaceFontImages(ColorUtil.colorize(indicatorSymbol)));
            data.setIndicatorCondition(indicatorCond != null ? indicatorCond : "");
            data.setIndicatorOffset(0.55);
            data.setIndicatorBob(0.08);
        } else {
            data.setIndicatorSymbol("");
            data.setIndicatorCondition("");
        }

        mgr.save(existing);
        existing.respawn();
        ensureHologramManagerStarted();
        if (hologramManager != null) {
            double baseH = existing.getHeight() > 0.2 ? existing.getHeight()
                    : (mode.isModelEngine() ? 2.35 * spec.getScale() : 1.95 * spec.getScale());
            String cleanFallback = FontImageUtil.replaceFontImages(ColorUtil.colorize(displayName != null ? displayName : spec.getCharacterId()));
            hologramManager.registerAnchor(id, loc, baseH + 0.35, Collections.singletonList(cleanFallback));
            hologramManager.syncAllPlayers();
        }
        return true;
    }

    @Override
    public boolean removeAnchor(String anchorId) {
        if (hologramManager != null && anchorId != null) {
            hologramManager.unregisterAnchor(sanitizeId(anchorId));
        }
        if (!isAvailable() || anchorId == null) return false;
        PhoenixNPCs core = corePlugin();
        if (core == null || core.getNpcsManager() == null) return false;
        Npc npc = core.getNpcsManager().byIdentifier(sanitizeId(anchorId));
        if (npc == null) return false;
        core.getNpcsManager().remove(npc);
        return true;
    }

    @Override
    public boolean hasAnchor(String anchorId) {
        if (!isAvailable() || anchorId == null) return false;
        PhoenixNPCs core = corePlugin();
        if (core == null || core.getNpcsManager() == null) return false;
        Npc npc = core.getNpcsManager().byIdentifier(sanitizeId(anchorId));
        return npc != null && npc.isEnabled();
    }

    @Override
    public Location getAnchorLocation(String anchorId) {
        if (!isAvailable() || anchorId == null) return null;
        return PhoenixNPCsAPI.get().getNpc(sanitizeId(anchorId))
                .map(com.phoenixplugins.phoenixnpcs.api.Npc::getLocation)
                .orElse(null);
    }

    @Override
    public void syncPlayerView(Player player) {
        if (!isAvailable() || player == null || !player.isOnline()) return;
        PhoenixNPCs core = corePlugin();
        if (core == null || core.getNpcsManager() == null) return;

        for (Npc npc : core.getNpcsManager().getNpcs()) {
            String grp = npc.getGroup();
            if (!GROUP_STORY.equalsIgnoreCase(grp)) continue;
            boolean walkHidden = isAnchorWalkHidden(player.getUniqueId(), npc.getIdentifier());
            npc.setHiddenFrom(player, walkHidden);
            npc.reshow(player);
            npc.updateIndicator(player);
        }
        if (hologramManager != null) {
            hologramManager.syncPlayer(player);
        }
    }

    @Override
    public boolean speak(String anchorId, Player player, String formattedLines, int durationSeconds) {
        if (!isAvailable() || player == null || formattedLines == null) return false;
        PhoenixNPCs core = corePlugin();
        if (core == null || core.getNpcsManager() == null) return false;
        String id = sanitizeId(anchorId);
        Npc npc = core.getNpcsManager().byIdentifier(id);
        if (npc == null || !npc.isSpawned()) return false;
        if (!npc.isVisibleTo(player)) {
            npc.reshow(player);
        }
        ensureHologramManagerStarted();
        if (hologramManager != null) {
            List<String> lines = Arrays.asList(formattedLines.split("\\r?\\n"));
            hologramManager.showSpeechBubble(player, id, npc.getLocation(), lines, Math.max(3, durationSeconds));
            return true;
        }
        npc.speak(player, formattedLines, Math.max(2, durationSeconds));
        return true;
    }

    @Override
    public void spawnWalkTransition(
            Player viewer,
            String walkKey,
            String displayName,
            Location start,
            Location destination,
            String skinVal,
            String skinSig,
            Runnable onArrival
    ) {
        if (!isAvailable() || viewer == null || start == null || destination == null
                || start.getWorld() == null || !start.getWorld().equals(destination.getWorld())) {
            if (onArrival != null) onArrival.run();
            return;
        }
        String tempId = sanitizeId("walk_" + walkKey + "_" + viewer.getUniqueId().toString().substring(0, 6));
        AtomicBoolean completed = new AtomicBoolean(false);
        Runnable finishOnce = () -> {
            if (completed.compareAndSet(false, true) && onArrival != null) {
                onArrival.run();
            }
        };
        try {
            PhoenixNPCsAPI.get().remove(tempId);
            NpcHandle handle = PhoenixNPCsAPI.get().create(plugin, tempId, start);
            if (skinVal != null && !skinVal.isBlank()) {
                handle.setSkin(skinVal, skinSig != null ? skinSig : "");
            }
            handle.setDisplayName(List.of(FontImageUtil.replaceFontImages(ColorUtil.colorize(displayName))));
            handle.setLookAtPlayer(false);
            handle.setShowThroughWalls(false);
            handle.setNameplateOnHover(false);

            // Isolate walker strictly to this player
            for (Player online : Bukkit.getOnlinePlayers()) {
                handle.setVisibleTo(online, online.getUniqueId().equals(viewer.getUniqueId()));
            }

            handle.getNpc().ifPresentOrElse(npc -> {
                NpcMovement mv = npc.getMovement();
                mv.moveTo(destination).thenAccept(arrived -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (handle.isValid()) handle.remove();
                    finishOnce.run();
                }));
            }, () -> {
                if (handle.isValid()) handle.remove();
                finishOnce.run();
            });

            // Hard safety timeout cleanup (22s max walk) so player never gets stuck waiting for post anchor
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (handle.isValid()) {
                    handle.remove();
                }
                finishOnce.run();
            }, 440L);
        } catch (Throwable t) {
            plugin.getLogger().warning("[PhoenixNpcBackend] Temp walk transition failed: " + t.getMessage());
            finishOnce.run();
        }
    }

    @Override
    public int purgeManagedAnchors() {
        if (!isAvailable()) return 0;
        PhoenixNPCs core = corePlugin();
        if (core == null || core.getNpcsManager() == null) return 0;
        int removed = 0;
        for (Npc npc : new ArrayList<>(core.getNpcsManager().getNpcs())) {
            String grp = npc.getGroup();
            if (GROUP_STORY.equalsIgnoreCase(grp) || GROUP_DECO.equalsIgnoreCase(grp)) {
                if (hologramManager != null) {
                    hologramManager.unregisterAnchor(npc.getIdentifier());
                }
                core.getNpcsManager().remove(npc);
                removed++;
            }
        }
        return removed;
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) syncPlayerView(p);
        }, 5L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        clearWalkOverrides(uid);
        if (hologramManager != null) {
            hologramManager.clearPlayerCache(uid);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPhoenixNpcInteract(NpcInteractEvent event) {
        Player player = event.getPlayer();
        com.phoenixplugins.phoenixnpcs.api.Npc npc = event.getNpc();
        if (player == null || npc == null) return;

        String grp = npc.getGroup();
        if (!GROUP_STORY.equalsIgnoreCase(grp) && !GROUP_DECO.equalsIgnoreCase(grp)) return;

        event.setCancelled(true);
        if (interactionHandler != null) {
            boolean left = event.getClick() == ClickType.LEFT;
            interactionHandler.onInteract(player, npc.getIdentifier(), left);
        }
    }

    @EventHandler
    public void onPhoenixNpcsLoad(NpcsLoadEvent event) {
        registerHooks();
        for (Player p : Bukkit.getOnlinePlayers()) {
            syncPlayerView(p);
        }
    }

    private void ensureHologramManagerStarted() {
        if (hologramManager == null && plugin != null) {
            hologramManager = new PhoenixNpcHologramManager(plugin);
            hologramManager.setVisibilityCheck((viewer, anchorId) ->
                    !isAnchorWalkHidden(viewer.getUniqueId(), anchorId) && isAnchorConditionMet(viewer, anchorId));
            hologramManager.start();
        }
    }

    public PhoenixNpcHologramManager getHologramManager() {
        ensureHologramManagerStarted();
        return hologramManager;
    }

    public void setHologramLineResolver(java.util.function.Function<PhoenixNpcHologramManager.HologramRenderQuery, List<String>> resolver) {
        ensureHologramManagerStarted();
        if (hologramManager != null) {
            hologramManager.setLineResolver(resolver);
        }
    }

    public boolean speakSlides(
            String anchorId,
            Player player,
            List<SpeechBubbleRenderer.OverheadBubbleSlide> slides
    ) {
        if (!isAvailable() || player == null || slides == null || slides.isEmpty()) return false;
        PhoenixNPCs core = corePlugin();
        if (core == null || core.getNpcsManager() == null) return false;
        String id = sanitizeId(anchorId);
        Npc npc = core.getNpcsManager().byIdentifier(id);
        if (npc == null || !npc.isSpawned()) return false;
        if (!npc.isVisibleTo(player)) {
            npc.reshow(player);
        }
        ensureHologramManagerStarted();
        if (hologramManager != null) {
            hologramManager.showSpeechSequence(player, id, npc.getLocation(), slides);
            return true;
        }
        return false;
    }

    public void showChoiceBubbles(
            String anchorId,
            Player player,
            List<PhoenixNpcHologramManager.FloatingChoiceSpec> choices
    ) {
        if (!isAvailable() || player == null || choices == null || choices.isEmpty()) return;
        PhoenixNPCs core = corePlugin();
        Location fallbackLoc = null;
        if (core != null && core.getNpcsManager() != null) {
            Npc npc = core.getNpcsManager().byIdentifier(sanitizeId(anchorId));
            if (npc != null) fallbackLoc = npc.getLocation();
        }
        ensureHologramManagerStarted();
        if (hologramManager != null) {
            hologramManager.showChoiceBubbles(player, sanitizeId(anchorId), fallbackLoc, choices);
        }
    }

    public void clearChoiceBubbles(Player player) {
        if (hologramManager != null && player != null) {
            hologramManager.clearChoiceBubbles(player);
        }
    }

    public void setChoiceSelectionHandler(PhoenixNpcHologramManager.ChoiceSelectionCallback cb) {
        ensureHologramManagerStarted();
        if (hologramManager != null) {
            hologramManager.setChoiceSelectionCallback(cb);
        }
    }

    public void setWalkAnchorHidden(UUID playerId, String anchorId, boolean hidden) {
        if (playerId == null || anchorId == null || anchorId.isBlank()) return;
        String key = sanitizeId(anchorId);
        if (hidden) {
            walkHiddenAnchors.computeIfAbsent(playerId, k -> ConcurrentHashMap.newKeySet()).add(key);
        } else {
            Set<String> set = walkHiddenAnchors.get(playerId);
            if (set != null) {
                set.remove(key);
                if (set.isEmpty()) walkHiddenAnchors.remove(playerId);
            }
        }
    }

    public void clearWalkOverrides(UUID playerId) {
        if (playerId == null) return;
        walkHiddenAnchors.remove(playerId);
        activeWalkDeadlines.remove(playerId);
    }

    private boolean isAnchorWalkHidden(UUID playerId, String anchorId) {
        Set<String> hidden = walkHiddenAnchors.get(playerId);
        return hidden != null && hidden.contains(sanitizeId(anchorId));
    }

    private boolean isAnchorConditionMet(Player viewer, String anchorId) {
        if (conditionEvaluator == null) return true;
        PhoenixNPCs core = corePlugin();
        if (core == null || core.getNpcsManager() == null) return true;
        Npc npc = core.getNpcsManager().byIdentifier(anchorId);
        if (npc == null) return true;
        NpcData d = npc.getData();
        if (d.getRules() == null || d.getRules().getShowConditions() == null) return true;
        for (String cond : d.getRules().getShowConditions()) {
            if (cond == null || cond.isBlank()) continue;
            String trimmed = cond.trim();
            if (trimmed.endsWith("== true")) {
                trimmed = trimmed.substring(0, trimmed.length() - 7).trim();
            } else if (trimmed.endsWith("= true")) {
                trimmed = trimmed.substring(0, trimmed.length() - 6).trim();
            }
            String expr = null;
            if (trimmed.startsWith(CONDITION_PREFIX + ":")) {
                expr = trimmed.substring((CONDITION_PREFIX + ":").length()).trim();
            } else if (trimmed.startsWith("%" + CONDITION_PREFIX + "_") && trimmed.endsWith("%")) {
                expr = trimmed.substring(("%" + CONDITION_PREFIX + "_").length(), trimmed.length() - 1).trim();
            }
            if (expr != null && !expr.isBlank() && !conditionEvaluator.test(viewer, expr)) {
                return false;
            }
        }
        return true;
    }

    public static String sanitizeId(String raw) {
        if (raw == null || raw.isBlank()) return "dc_npc";
        String clean = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
        return clean.length() > 32 ? clean.substring(0, 32) : clean;
    }

    private static Pose parsePose(String raw) {
        if (raw == null || raw.isBlank()) return Pose.STANDING;
        try {
            return Pose.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return Pose.STANDING;
        }
    }
}
