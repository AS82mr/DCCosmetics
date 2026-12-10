package dc.dcessentials.modules.npc.backend;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.events.PacketListener;
import com.comphenix.protocol.utility.MinecraftReflection;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import com.comphenix.protocol.wrappers.WrappedDataValue;
import com.comphenix.protocol.wrappers.WrappedDataWatcher;
import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.nms.ProtocolLibAdapter;
import dc.dcessentials.core.util.ColorUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * Per-viewer packet {@code TextDisplay} hologram manager for PhoenixNPCs anchors.
 * Renders crisp multi-line floating nameplates + dynamic per-player quest status indicators
 * without requiring PhoenixHolograms or spawning server-side ArmorStands.
 */
public class PhoenixNpcHologramManager implements Listener {

    private static final double VIEW_DISTANCE_SQ = 36.0 * 36.0;
    private static final int DEFAULT_BG_ARGB = 0x7A090E1A; // Translucent midnight slate
    private static final int DEFAULT_BUBBLE_BG_ARGB = 0xCC08111F; // Fallback backing when custom texture unavailable
    private static final float DEFAULT_SCALE = 1.0f;
    private static final float BUBBLE_SCALE = 0.80f;
    private static final float CHOICE_SCALE = 0.64f;
    private static final float CHOICE_HOVER_SCALE = 0.70f;
    private static final long CHOICE_MAX_DURATION_TICKS = 200L; // Strictly 10s max lifetime
    private static final long CHOICE_MAX_DURATION_MS = 10_000L;

    public static final class AnchorHologramSpec {
        public final String anchorId;
        public final Location entityBaseLocation;
        public final double heightOffset;
        public final List<String> fallbackLines;

        public AnchorHologramSpec(String anchorId, Location entityBaseLocation, double heightOffset, List<String> fallbackLines) {
            this.anchorId = anchorId;
            this.entityBaseLocation = entityBaseLocation.clone();
            this.heightOffset = heightOffset;
            this.fallbackLines = fallbackLines != null ? List.copyOf(fallbackLines) : Collections.emptyList();
        }

        public Location displayLocation() {
            return entityBaseLocation.clone().add(0.0, heightOffset, 0.0);
        }
    }

    private static final class ViewerDisplay {
        final int entityId;
        final UUID uuid;
        String lastText;
        String lastWorld;
        double x, y, z;

        ViewerDisplay(int entityId, UUID uuid, String text, Location loc) {
            this.entityId = entityId;
            this.uuid = uuid;
            this.lastText = text;
            this.lastWorld = loc.getWorld() != null ? loc.getWorld().getName() : "";
            this.x = loc.getX();
            this.y = loc.getY();
            this.z = loc.getZ();
        }
    }

    private static volatile boolean serializersReady = false;
    private static WrappedDataWatcher.Serializer vec3Ser;
    private static WrappedDataWatcher.Serializer quatSer;
    private static WrappedDataWatcher.Serializer byteSer;
    private static WrappedDataWatcher.Serializer intSer;
    private static WrappedDataWatcher.Serializer floatSer;
    private static WrappedDataWatcher.Serializer boolSer;
    private static WrappedDataWatcher.Serializer chatSer;
    private static int interactionWidthIdx = 8;
    private static int interactionHeightIdx = 9;
    private static int interactionResponseIdx = 10;
    private static int displayTranslationIdx = 11;
    private static int displayStyleFlagsIdx = 27;

    private final DCCosmetics plugin;
    private final Map<String, AnchorHologramSpec> anchors = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, ViewerDisplay>> activeByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, BubbleDisplay>> activeBubblesByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveChoiceGroup> activeChoicesByPlayer = new ConcurrentHashMap<>();

    private record BubbleDisplay(int textEntityId, int panelEntityId, List<BukkitTask> tasks) {}

    public record FloatingChoiceSpec(
            String stepId,
            String choiceId,
            List<String> normalLines,
            List<String> hoverLines,
            boolean customPanelBacked,
            boolean locked
    ) {}

    public interface ChoiceSelectionCallback {
        void onChoiceSelected(Player player, String stepId, String choiceId);
    }

    private static final class ActiveChoiceEntry {
        final FloatingChoiceSpec spec;
        final int displayId;
        final UUID displayUuid;
        final int panelDisplayId;
        final UUID panelDisplayUuid;
        final int hitboxId;
        final UUID hitboxUuid;
        final Location centerLoc;
        final String normalLegacy;
        final String hoverLegacy;
        final String normalPanelLegacy;
        final String hoverPanelLegacy;
        boolean currentlyHovered;

        ActiveChoiceEntry(FloatingChoiceSpec spec, int displayId, UUID displayUuid,
                          int panelDisplayId, UUID panelDisplayUuid,
                          int hitboxId, UUID hitboxUuid, Location centerLoc,
                          String normalLegacy, String hoverLegacy,
                          String normalPanelLegacy, String hoverPanelLegacy) {
            this.spec = spec;
            this.displayId = displayId;
            this.displayUuid = displayUuid;
            this.panelDisplayId = panelDisplayId;
            this.panelDisplayUuid = panelDisplayUuid;
            this.hitboxId = hitboxId;
            this.hitboxUuid = hitboxUuid;
            this.centerLoc = centerLoc;
            this.normalLegacy = normalLegacy;
            this.hoverLegacy = hoverLegacy;
            this.normalPanelLegacy = normalPanelLegacy;
            this.hoverPanelLegacy = hoverPanelLegacy;
        }
    }

    private static final class ActiveChoiceGroup {
        final String token;
        final String worldName;
        final List<ActiveChoiceEntry> entries;
        final long expiresAtMs;
        final BukkitTask expiryTask;

        ActiveChoiceGroup(String token, String worldName, List<ActiveChoiceEntry> entries, long expiresAtMs, BukkitTask expiryTask) {
            this.token = token;
            this.worldName = worldName;
            this.entries = entries;
            this.expiresAtMs = expiresAtMs;
            this.expiryTask = expiryTask;
        }
    }

    private volatile BiPredicate<Player, String> visibilityCheck = (p, a) -> true;
    private volatile Function<HologramRenderQuery, List<String>> lineResolver;
    private volatile ChoiceSelectionCallback choiceSelectionCallback;
    private BukkitTask tickerTask;
    private BukkitTask choiceHoverTask;
    private PacketListener useEntityListener;
    private boolean bukkitListenerRegistered = false;

    public record HologramRenderQuery(Player viewer, String anchorId, AnchorHologramSpec spec) {}

    public PhoenixNpcHologramManager(DCCosmetics plugin) {
        this.plugin = plugin;
        initSerializers();
    }

    private static synchronized void initSerializers() {
        if (serializersReady) return;
        serializersReady = true;
        try {
            byteSer = WrappedDataWatcher.Registry.get(Byte.class);
            floatSer = WrappedDataWatcher.Registry.get(Float.class);
            boolSer = WrappedDataWatcher.Registry.get(Boolean.class);
            chatSer = WrappedDataWatcher.Registry.getChatComponentSerializer(false);
            Class<?> nmsSer = MinecraftReflection.getMinecraftClass("network.syncher.EntityDataSerializers");
            Field vec3 = nmsSer.getDeclaredField("VECTOR3");
            Field quat = nmsSer.getDeclaredField("QUATERNION");
            Field intF = nmsSer.getDeclaredField("INT");
            vec3.setAccessible(true);
            quat.setAccessible(true);
            intF.setAccessible(true);
            vec3Ser = WrappedDataWatcher.Registry.fromHandle(vec3.get(null));
            quatSer = WrappedDataWatcher.Registry.fromHandle(quat.get(null));
            intSer = WrappedDataWatcher.Registry.fromHandle(intF.get(null));

            // Resolve runtime Interaction EntityDataAccessor indices safely (Paper 1.21 / 26.3 Mojang-mapped or fallback)
            try {
                Class<?> interCls = Class.forName("net.minecraft.world.entity.Interaction");
                List<Integer> accessorIds = new ArrayList<>();
                for (Field f : interCls.getDeclaredFields()) {
                    if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    Object val = f.get(null);
                    if (val == null) continue;
                    String typeName = f.getType().getSimpleName();
                    if (typeName.contains("EntityDataAccessor")) {
                        int id = -1;
                        try {
                            id = (int) val.getClass().getMethod("id").invoke(val);
                        } catch (Throwable t1) {
                            try { id = (int) val.getClass().getMethod("getId").invoke(val); } catch (Throwable ignored) {}
                        }
                        if (id >= 0) {
                            String fname = f.getName();
                            if ("DATA_WIDTH_ID".equals(fname)) interactionWidthIdx = id;
                            else if ("DATA_HEIGHT_ID".equals(fname)) interactionHeightIdx = id;
                            else if ("DATA_RESPONSE_ID".equals(fname)) interactionResponseIdx = id;
                            accessorIds.add(id);
                        }
                    }
                }
                if (accessorIds.size() >= 3 && interactionWidthIdx == 8 && interactionHeightIdx == 9 && interactionResponseIdx == 10) {
                    interactionWidthIdx = accessorIds.get(0);
                    interactionHeightIdx = accessorIds.get(1);
                    interactionResponseIdx = accessorIds.get(2);
                }
            } catch (Throwable ignored) {}

            try {
                Class<?> dispCls = Class.forName("net.minecraft.world.entity.Display");
                Field fTrans = dispCls.getDeclaredField("DATA_TRANSLATION_ID");
                fTrans.setAccessible(true);
                Object vTrans = fTrans.get(null);
                if (vTrans != null) {
                    try { displayTranslationIdx = (int) vTrans.getClass().getMethod("id").invoke(vTrans); }
                    catch (Throwable t1) { displayTranslationIdx = (int) vTrans.getClass().getMethod("getId").invoke(vTrans); }
                }
            } catch (Throwable ignored) {}
            try {
                Class<?> tdCls = Class.forName("net.minecraft.world.entity.Display$TextDisplay");
                Field fFlags = tdCls.getDeclaredField("DATA_STYLE_FLAGS_ID");
                fFlags.setAccessible(true);
                Object vFlags = fFlags.get(null);
                if (vFlags != null) {
                    try { displayStyleFlagsIdx = (int) vFlags.getClass().getMethod("id").invoke(vFlags); }
                    catch (Throwable t1) { displayStyleFlagsIdx = (int) vFlags.getClass().getMethod("getId").invoke(vFlags); }
                }
            } catch (Throwable ignored) {}
        } catch (Throwable t) {
            intSer = WrappedDataWatcher.Registry.get(Integer.class);
        }
    }

    public void start() {
        stop();
        registerInputHooks();
        tickerTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player online : Bukkit.getOnlinePlayers()) {
                syncPlayer(online);
            }
        }, 15L, 12L);
        choiceHoverTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickActiveChoices, 4L, 4L);
    }

    public void stop() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
        if (choiceHoverTask != null) {
            choiceHoverTask.cancel();
            choiceHoverTask = null;
        }
        unregisterInputHooks();
        for (Player online : Bukkit.getOnlinePlayers()) {
            destroyAllForPlayer(online);
        }
        activeByPlayer.clear();
        activeBubblesByPlayer.clear();
        activeChoicesByPlayer.clear();
    }

    public void setChoiceSelectionCallback(ChoiceSelectionCallback callback) {
        this.choiceSelectionCallback = callback;
    }

    public void setVisibilityCheck(BiPredicate<Player, String> visibilityCheck) {
        if (visibilityCheck != null) {
            this.visibilityCheck = visibilityCheck;
        }
    }

    public void setLineResolver(Function<HologramRenderQuery, List<String>> lineResolver) {
        this.lineResolver = lineResolver;
    }

    public void registerAnchor(String anchorId, Location baseLoc, double heightOffset, List<String> fallbackLines) {
        if (anchorId == null || baseLoc == null || baseLoc.getWorld() == null) return;
        String key = anchorId.toLowerCase(Locale.ROOT);
        anchors.put(key, new AnchorHologramSpec(key, baseLoc, heightOffset, fallbackLines));
    }

    public void unregisterAnchor(String anchorId) {
        if (anchorId == null) return;
        String key = anchorId.toLowerCase(Locale.ROOT);
        anchors.remove(key);
        for (Player p : Bukkit.getOnlinePlayers()) {
            removeSingleDisplay(p, key);
        }
    }

    public void unregisterByPrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) return;
        String norm = prefix.toLowerCase(Locale.ROOT);
        List<String> keys = new ArrayList<>();
        for (String id : anchors.keySet()) {
            if (id.startsWith(norm)) keys.add(id);
        }
        for (String id : keys) {
            unregisterAnchor(id);
        }
    }

    public void syncAllPlayers() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            syncPlayer(p);
        }
    }

    public void clearPlayerCache(UUID playerId) {
        if (playerId != null) {
            activeByPlayer.remove(playerId);
            Map<String, BubbleDisplay> bubbles = activeBubblesByPlayer.remove(playerId);
            if (bubbles != null) {
                for (BubbleDisplay bd : bubbles.values()) {
                    for (BukkitTask t : bd.tasks()) t.cancel();
                }
            }
            ActiveChoiceGroup cg = activeChoicesByPlayer.remove(playerId);
            if (cg != null && cg.expiryTask != null) {
                cg.expiryTask.cancel();
            }
        }
    }

    public void destroyAllForPlayer(Player player) {
        if (player == null) return;
        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        List<Integer> ids = new ArrayList<>();

        Map<String, ViewerDisplay> map = activeByPlayer.remove(player.getUniqueId());
        if (map != null) {
            for (ViewerDisplay vd : map.values()) {
                ids.add(vd.entityId);
            }
        }
        Map<String, BubbleDisplay> bubbles = activeBubblesByPlayer.remove(player.getUniqueId());
        if (bubbles != null) {
            for (BubbleDisplay bd : bubbles.values()) {
                for (BukkitTask t : bd.tasks()) t.cancel();
                ids.add(bd.textEntityId());
                if (bd.panelEntityId() >= 0) ids.add(bd.panelEntityId());
            }
        }
        ActiveChoiceGroup cg = activeChoicesByPlayer.remove(player.getUniqueId());
        if (cg != null) {
            if (cg.expiryTask != null) cg.expiryTask.cancel();
            for (ActiveChoiceEntry ce : cg.entries) {
                ids.add(ce.displayId);
                if (ce.panelDisplayId >= 0) ids.add(ce.panelDisplayId);
                ids.add(ce.hitboxId);
            }
        }
        if (pm != null && !ids.isEmpty()) {
            sendDestroyPacket(pm, player, ids);
        }
    }

    public void clearChoiceBubbles(Player player) {
        if (player == null) return;
        ActiveChoiceGroup cg = activeChoicesByPlayer.remove(player.getUniqueId());
        if (cg == null) return;
        if (cg.expiryTask != null) cg.expiryTask.cancel();
        List<Integer> ids = new ArrayList<>(cg.entries.size() * 3);
        for (ActiveChoiceEntry ce : cg.entries) {
            ids.add(ce.displayId);
            if (ce.panelDisplayId >= 0) ids.add(ce.panelDisplayId);
            ids.add(ce.hitboxId);
        }
        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        if (pm != null && player.isOnline() && !ids.isEmpty()) {
            sendDestroyPacket(pm, player, ids);
        }
    }

    /**
     * Spawns a temporary per-viewer packet {@code TextDisplay} speech bubble
     * floating directly above the NPC's nameplate for {@code durationSeconds}.
     */
    public void showSpeechBubble(Player player, String anchorId, Location fallbackBaseLoc, List<String> lines, int durationSeconds) {
        if (lines == null || lines.isEmpty()) return;
        int ticks = Math.max(40, Math.max(2, durationSeconds) * 20);
        showSpeechSequence(player, anchorId, fallbackBaseLoc,
                Collections.singletonList(new SpeechBubbleRenderer.OverheadBubbleSlide(lines, false, ticks)));
    }

    /**
     * Plays a multi-slide overhead dialogue sequence directly above an NPC's nameplate,
     * updating smoothly in-place slide-by-slide until the end of the spoken text.
     */
    public void showSpeechSequence(
            Player player,
            String anchorId,
            Location fallbackBaseLoc,
            List<SpeechBubbleRenderer.OverheadBubbleSlide> slides
    ) {
        if (player == null || !player.isOnline()) return;
        if (byteSer == null || chatSer == null) return;
        if (anchorId == null || slides == null || slides.isEmpty()) return;
        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        if (pm == null) return;

        String key = anchorId.toLowerCase(Locale.ROOT);
        AnchorHologramSpec spec = anchors.get(key);
        SpeechBubbleRenderer.OverheadBubbleSlide first = slides.get(0);
        BubbleLayerPayload firstLayer = splitBubbleLayer(first);
        if (firstLayer.textLegacy.isBlank()) return;

        // Place speech bubble clearly above NPC nameplate (adapts upward when status tag lines appear above name)
        int nameplateLines = countRenderedNameplateLines(player, key, spec);
        Location bubbleLoc = resolveBubbleLocation(spec, fallbackBaseLoc, first.customPanelBacked(), nameplateLines);
        if (bubbleLoc == null || !bubbleLoc.getWorld().equals(player.getWorld())) return;

        Map<String, BubbleDisplay> playerBubbles = activeBubblesByPlayer.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>());
        BubbleDisplay prev = playerBubbles.remove(key);
        if (prev != null) {
            for (BukkitTask t : prev.tasks()) t.cancel();
            List<Integer> prevIds = prev.panelEntityId() >= 0
                    ? List.of(prev.textEntityId(), prev.panelEntityId())
                    : Collections.singletonList(prev.textEntityId());
            sendDestroyPacket(pm, player, prevIds);
        }

        boolean needsPanelEntity = false;
        for (SpeechBubbleRenderer.OverheadBubbleSlide s : slides) {
            if (s.customPanelBacked()) {
                needsPanelEntity = true;
                break;
            }
        }

        int panelEntityId = -1;
        if (needsPanelEntity) {
            panelEntityId = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
            ViewerDisplay panelStub = new ViewerDisplay(panelEntityId, UUID.randomUUID(), firstLayer.panelLegacy, bubbleLoc);
            if (sendSpawnPacket(pm, player, panelStub, bubbleLoc)) {
                sendMetadataPacket(pm, player, panelEntityId, firstLayer.panelLegacy, BUBBLE_SCALE, 0x00000000,
                        new org.joml.Vector3f(0f, 0f, -0.02f), (byte) 0x00);
            } else {
                panelEntityId = -1;
            }
        }

        int entityId = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
        UUID uuid = UUID.randomUUID();
        ViewerDisplay spawnStub = new ViewerDisplay(entityId, uuid, firstLayer.textLegacy, bubbleLoc);
        if (!sendSpawnPacket(pm, player, spawnStub, bubbleLoc)) {
            if (panelEntityId >= 0) {
                sendDestroyPacket(pm, player, Collections.singletonList(panelEntityId));
            }
            return;
        }
        sendMetadataPacket(pm, player, entityId, firstLayer.textLegacy, BUBBLE_SCALE, firstLayer.textBgArgb,
                firstLayer.textTranslation, (byte) 0x01);

        final int boundPanelId = panelEntityId;
        List<BukkitTask> scheduled = new ArrayList<>();
        long cumulativeTicks = Math.max(40L, first.durationTicks());
        for (int i = 1; i < slides.size(); i++) {
            SpeechBubbleRenderer.OverheadBubbleSlide slide = slides.get(i);
            BubbleLayerPayload layer = splitBubbleLayer(slide);
            BukkitTask nextTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) return;
                Map<String, BubbleDisplay> curMap = activeBubblesByPlayer.get(player.getUniqueId());
                if (curMap == null) return;
                BubbleDisplay cur = curMap.get(key);
                if (cur == null || cur.textEntityId() != entityId) return;
                ProtocolManager mgr = ProtocolLibrary.getProtocolManager();
                if (mgr != null) {
                    if (boundPanelId >= 0) {
                        sendMetadataPacket(mgr, player, boundPanelId, layer.panelLegacy, BUBBLE_SCALE, 0x00000000,
                                new org.joml.Vector3f(0f, 0f, -0.02f), (byte) 0x00);
                    }
                    if (!layer.textLegacy.isBlank()) {
                        sendMetadataPacket(mgr, player, entityId, layer.textLegacy, BUBBLE_SCALE, layer.textBgArgb,
                                layer.textTranslation, (byte) 0x01);
                    }
                }
            }, cumulativeTicks);
            scheduled.add(nextTask);
            cumulativeTicks += Math.max(40L, slide.durationTicks());
        }

        BukkitTask expiryTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Map<String, BubbleDisplay> curMap = activeBubblesByPlayer.get(player.getUniqueId());
            if (curMap == null) return;
            BubbleDisplay cur = curMap.get(key);
            if (cur != null && cur.textEntityId() == entityId) {
                curMap.remove(key);
                if (player.isOnline()) {
                    ProtocolManager mgr = ProtocolLibrary.getProtocolManager();
                    if (mgr != null) {
                        List<Integer> expireIds = boundPanelId >= 0
                                ? List.of(entityId, boundPanelId)
                                : Collections.singletonList(entityId);
                        sendDestroyPacket(mgr, player, expireIds);
                    }
                }
            }
        }, cumulativeTicks);
        scheduled.add(expiryTask);
        playerBubbles.put(key, new BubbleDisplay(entityId, boundPanelId, scheduled));
    }

    private record BubbleLayerPayload(
            String panelLegacy,
            String textLegacy,
            int textBgArgb,
            org.joml.Vector3f textTranslation
    ) {}

    private static BubbleLayerPayload splitBubbleLayer(SpeechBubbleRenderer.OverheadBubbleSlide slide) {
        List<String> lines = slide.lines();
        if (slide.customPanelBacked() && lines != null && lines.size() >= 2) {
            String panelSprite = ColorUtil.colorize(lines.get(0));
            List<String> textLines = lines.subList(1, lines.size());
            StringBuilder panelSb = new StringBuilder(panelSprite);
            for (int i = 0; i < textLines.size(); i++) {
                panelSb.append("\n ");
            }
            return new BubbleLayerPayload(
                    panelSb.toString(),
                    buildLegacyBlock(textLines),
                    0x00000000,
                    new org.joml.Vector3f(0f, 0.015f, 0.07f)
            );
        }
        return new BubbleLayerPayload(
                "",
                buildLegacyBlock(lines != null ? lines : Collections.emptyList()),
                DEFAULT_BUBBLE_BG_ARGB,
                new org.joml.Vector3f(0f, 0f, 0.04f)
        );
    }

    /**
     * Spawns clickable floating question-choice bubbles left and right of the NPC
     * with per-viewer packet Interaction hitboxes and crosshair hover highlight (strictly 10s max).
     */
    public void showChoiceBubbles(
            Player viewer,
            String anchorId,
            Location fallbackBaseLoc,
            List<FloatingChoiceSpec> choices
    ) {
        if (viewer == null || !viewer.isOnline() || byteSer == null || chatSer == null) return;
        if (choices == null || choices.isEmpty()) return;
        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        if (pm == null) return;

        clearChoiceBubbles(viewer);

        String key = anchorId != null ? anchorId.toLowerCase(Locale.ROOT) : "";
        AnchorHologramSpec spec = anchors.get(key);
        Location npcBase = (spec != null && spec.entityBaseLocation.getWorld() != null)
                ? spec.entityBaseLocation.clone()
                : (fallbackBaseLoc != null ? fallbackBaseLoc.clone() : null);
        if (npcBase == null || npcBase.getWorld() == null || !npcBase.getWorld().equals(viewer.getWorld())) return;

        double dx = npcBase.getX() - viewer.getLocation().getX();
        double dz = npcBase.getZ() - viewer.getLocation().getZ();
        double len = Math.hypot(dx, dz);
        double nx = len > 0.05 ? dx / len : 0.0;
        double nz = len > 0.05 ? dz / len : 1.0;
        // Perpendicular horizontal vector pointing right from the viewer's perspective
        double rx = -nz;
        double rz = nx;
        double baseH = (spec != null ? spec.heightOffset : 2.15);
        Location planeAnchor = npcBase.clone().add(0.0, baseH, 0.0);
        Location faceDirLoc = planeAnchor.clone();
        faceDirLoc.setDirection(viewer.getEyeLocation().toVector().subtract(planeAnchor.toVector()));
        float planeYaw = faceDirLoc.getYaw();
        float planePitch = Math.max(-16.0f, Math.min(16.0f, faceDirLoc.getPitch()));
        double fwdX = -nx * 0.22;
        double fwdZ = -nz * 0.22;

        int count = Math.min(3, choices.size());
        List<ActiveChoiceEntry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            FloatingChoiceSpec cs = choices.get(i);
            double latOffset;
            double vertOffset;
            if (count == 1) {
                latOffset = -1.35;
                vertOffset = baseH - 0.36;
            } else if (i == 0) {
                latOffset = -1.46;
                vertOffset = count == 3 ? baseH - 0.14 : baseH - 0.36;
            } else if (i == 1) {
                latOffset = 1.46;
                vertOffset = count == 3 ? baseH - 0.14 : baseH - 0.36;
            } else {
                latOffset = -1.46;
                vertOffset = baseH - 0.68;
            }

            Location cLoc = npcBase.clone().add(fwdX + rx * latOffset, vertOffset, fwdZ + rz * latOffset);
            cLoc.setYaw(planeYaw);
            cLoc.setPitch(planePitch);
            boolean splitChoice = cs.customPanelBacked() && cs.normalLines() != null && cs.normalLines().size() >= 2;
            String normPanelTxt = "";
            String hovPanelTxt = "";
            String normTxt;
            String hovTxt;
            if (splitChoice) {
                normPanelTxt = ColorUtil.colorize(cs.normalLines().get(0)) + "\n ".repeat(cs.normalLines().size() - 1);
                normTxt = buildLegacyBlock(cs.normalLines().subList(1, cs.normalLines().size()));
                if (cs.hoverLines() != null && cs.hoverLines().size() >= 2) {
                    hovPanelTxt = ColorUtil.colorize(cs.hoverLines().get(0)) + "\n ".repeat(cs.hoverLines().size() - 1);
                    hovTxt = buildLegacyBlock(cs.hoverLines().subList(1, cs.hoverLines().size()));
                } else {
                    hovPanelTxt = normPanelTxt;
                    hovTxt = normTxt;
                }
            } else {
                normTxt = buildLegacyBlock(cs.normalLines());
                hovTxt = buildLegacyBlock(cs.hoverLines());
            }
            if (normTxt.isBlank()) continue;

            int panelDispId = -1;
            UUID panelDispUuid = null;
            if (splitChoice) {
                panelDispId = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
                panelDispUuid = UUID.randomUUID();
                if (sendSpawnPacket(pm, viewer, new ViewerDisplay(panelDispId, panelDispUuid, normPanelTxt, cLoc), cLoc)) {
                    sendMetadataPacket(pm, viewer, panelDispId, normPanelTxt, CHOICE_SCALE, 0x00000000,
                            new org.joml.Vector3f(0f, 0f, -0.02f), (byte) 0x00, (byte) 0);
                } else {
                    panelDispId = -1;
                    panelDispUuid = null;
                }
            }

            int dispId = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
            UUID dispUuid = UUID.randomUUID();
            int hitId = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
            UUID hitUuid = UUID.randomUUID();

            if (!sendSpawnPacket(pm, viewer, new ViewerDisplay(dispId, dispUuid, normTxt, cLoc), cLoc)) {
                if (panelDispId >= 0) {
                    sendDestroyPacket(pm, viewer, Collections.singletonList(panelDispId));
                }
                continue;
            }
            int cBg = cs.customPanelBacked() ? 0x00000000 : DEFAULT_BUBBLE_BG_ARGB;
            org.joml.Vector3f choiceTextOffset = cs.customPanelBacked()
                    ? new org.joml.Vector3f(0f, 0.01f, 0.06f)
                    : new org.joml.Vector3f(0f, 0f, 0.04f);
            sendMetadataPacket(pm, viewer, dispId, normTxt, CHOICE_SCALE, cBg, choiceTextOffset, (byte) 0x01, (byte) 0);

            Location hitLoc = cLoc.clone().add(0.0, -0.22, 0.0);
            if (sendGenericSpawnPacket(pm, viewer, hitId, hitUuid, EntityType.INTERACTION, hitLoc)) {
                sendInteractionMetadata(pm, viewer, hitId, 1.25f, 0.48f);
            }

            entries.add(new ActiveChoiceEntry(cs, dispId, dispUuid, panelDispId, panelDispUuid,
                    hitId, hitUuid, cLoc, normTxt, hovTxt, normPanelTxt, hovPanelTxt));
        }

        if (entries.isEmpty()) return;
        String token = UUID.randomUUID().toString();
        BukkitTask expiryTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            ActiveChoiceGroup cur = activeChoicesByPlayer.get(viewer.getUniqueId());
            if (cur != null && cur.token.equals(token)) {
                clearChoiceBubbles(viewer);
            }
        }, CHOICE_MAX_DURATION_TICKS);

        activeChoicesByPlayer.put(viewer.getUniqueId(), new ActiveChoiceGroup(
                token, npcBase.getWorld().getName(), entries, System.currentTimeMillis() + CHOICE_MAX_DURATION_MS, expiryTask
        ));
    }

    private int countRenderedNameplateLines(Player player, String anchorId, AnchorHologramSpec spec) {
        if (spec == null) return 2;
        List<String> lines = resolveLines(player, anchorId, spec);
        if (lines == null || lines.isEmpty()) return 2;
        int total = 0;
        for (String line : lines) {
            if (line != null && !line.isEmpty()) {
                total += line.split("\n", -1).length;
            }
        }
        return Math.max(2, total);
    }

    private static Location resolveBubbleLocation(
            AnchorHologramSpec spec,
            Location fallbackBaseLoc,
            boolean customPanelBacked,
            int nameplateLines
    ) {
        int extraLines = Math.max(0, nameplateLines - 2);
        double lift = (customPanelBacked ? 0.66 : 0.58) + (extraLines * 0.30);
        if (spec != null && spec.entityBaseLocation.getWorld() != null) {
            return spec.entityBaseLocation.clone().add(0.0, spec.heightOffset + lift, 0.0);
        }
        if (fallbackBaseLoc != null && fallbackBaseLoc.getWorld() != null) {
            return fallbackBaseLoc.clone().add(0.0, 2.20 + lift, 0.0);
        }
        return null;
    }

    public void syncPlayer(Player player) {
        if (player == null || !player.isOnline()) return;
        if (byteSer == null || chatSer == null) return;
        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        if (pm == null) return;

        Location pLoc = player.getLocation();
        World pWorld = pLoc.getWorld();
        if (pWorld == null) return;

        Map<String, ViewerDisplay> existing = activeByPlayer.computeIfAbsent(player.getUniqueId(), id -> new ConcurrentHashMap<>());
        Set<String> shouldKeep = new HashSet<>();

        for (Map.Entry<String, AnchorHologramSpec> entry : anchors.entrySet()) {
            String anchorId = entry.getKey();
            AnchorHologramSpec spec = entry.getValue();
            Location dLoc = spec.displayLocation();
            World dWorld = dLoc.getWorld();
            if (dWorld == null || !dWorld.equals(pWorld)) continue;
            if (dLoc.distanceSquared(pLoc) > VIEW_DISTANCE_SQ) continue;
            if (!visibilityCheck.test(player, anchorId)) continue;

            List<String> lines = resolveLines(player, anchorId, spec);
            if (lines == null || lines.isEmpty()) continue;

            String rendered = buildLegacyBlock(lines);
            if (rendered.isBlank()) continue;

            shouldKeep.add(anchorId);
            ViewerDisplay vd = existing.get(anchorId);
            if (vd == null) {
                int entityId = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
                UUID uuid = UUID.randomUUID();
                vd = new ViewerDisplay(entityId, uuid, rendered, dLoc);
                if (sendSpawnPacket(pm, player, vd, dLoc)) {
                    sendMetadataPacket(pm, player, entityId, rendered);
                    existing.put(anchorId, vd);
                }
            } else {
                boolean moved = !vd.lastWorld.equals(dWorld.getName())
                        || Math.abs(vd.x - dLoc.getX()) > 0.08
                        || Math.abs(vd.y - dLoc.getY()) > 0.08
                        || Math.abs(vd.z - dLoc.getZ()) > 0.08;
                if (moved) {
                    sendDestroyPacket(pm, player, Collections.singletonList(vd.entityId));
                    int newId = ProtocolLibAdapter.ENTITY_ID_COUNTER.getAndIncrement();
                    ViewerDisplay respawned = new ViewerDisplay(newId, UUID.randomUUID(), rendered, dLoc);
                    if (sendSpawnPacket(pm, player, respawned, dLoc)) {
                        sendMetadataPacket(pm, player, newId, rendered);
                        existing.put(anchorId, respawned);
                    } else {
                        existing.remove(anchorId);
                    }
                } else if (!rendered.equals(vd.lastText)) {
                    vd.lastText = rendered;
                    sendMetadataPacket(pm, player, vd.entityId, rendered);
                }
            }
        }

        // Destroy stale holograms that went out of range, changed world, or phased out
        List<Integer> toDestroy = new ArrayList<>();
        Iterator<Map.Entry<String, ViewerDisplay>> it = existing.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, ViewerDisplay> e = it.next();
            if (!shouldKeep.contains(e.getKey())) {
                toDestroy.add(e.getValue().entityId);
                it.remove();
            }
        }
        if (!toDestroy.isEmpty()) {
            sendDestroyPacket(pm, player, toDestroy);
        }
    }

    private void removeSingleDisplay(Player player, String anchorId) {
        Map<String, ViewerDisplay> map = activeByPlayer.get(player.getUniqueId());
        if (map == null) return;
        ViewerDisplay vd = map.remove(anchorId);
        if (vd != null) {
            ProtocolManager pm = ProtocolLibrary.getProtocolManager();
            if (pm != null) sendDestroyPacket(pm, player, Collections.singletonList(vd.entityId));
        }
    }

    private List<String> resolveLines(Player player, String anchorId, AnchorHologramSpec spec) {
        if (lineResolver != null) {
            try {
                List<String> resolved = lineResolver.apply(new HologramRenderQuery(player, anchorId, spec));
                if (resolved != null && !resolved.isEmpty()) {
                    return resolved;
                }
            } catch (Throwable ignored) {}
        }
        return spec.fallbackLines;
    }

    private static String buildLegacyBlock(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(ColorUtil.colorize(lines.get(i)));
        }
        return sb.toString();
    }

    private boolean sendSpawnPacket(ProtocolManager pm, Player viewer, ViewerDisplay vd, Location loc) {
        return sendGenericSpawnPacket(pm, viewer, vd.entityId, vd.uuid, EntityType.TEXT_DISPLAY, loc);
    }

    private boolean sendGenericSpawnPacket(ProtocolManager pm, Player viewer, int entityId, UUID uuid, EntityType type, Location loc) {
        try {
            PacketContainer spawn = pm.createPacket(PacketType.Play.Server.SPAWN_ENTITY);
            spawn.getIntegers().write(0, entityId);
            spawn.getUUIDs().write(0, uuid);
            spawn.getEntityTypeModifier().write(0, type);
            spawn.getDoubles().write(0, loc.getX());
            spawn.getDoubles().write(1, loc.getY());
            spawn.getDoubles().write(2, loc.getZ());
            spawn.getBytes().write(0, (byte) (loc.getPitch() * 256.0f / 360.0f));
            spawn.getBytes().write(1, (byte) (loc.getYaw() * 256.0f / 360.0f));
            spawn.getBytes().write(2, (byte) (loc.getYaw() * 256.0f / 360.0f));
            pm.sendServerPacket(viewer, spawn);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void sendInteractionMetadata(ProtocolManager pm, Player viewer, int entityId, float width, float height) {
        if (floatSer == null || boolSer == null) return;
        try {
            PacketContainer meta = pm.createPacket(PacketType.Play.Server.ENTITY_METADATA);
            meta.getIntegers().write(0, entityId);
            List<WrappedDataValue> values = new ArrayList<>(3);
            values.add(new WrappedDataValue(interactionWidthIdx, floatSer, width));
            values.add(new WrappedDataValue(interactionHeightIdx, floatSer, height));
            values.add(new WrappedDataValue(interactionResponseIdx, boolSer, Boolean.TRUE));
            meta.getDataValueCollectionModifier().write(0, values);
            pm.sendServerPacket(viewer, meta);
        } catch (Exception ignored) {}
    }

    private void registerInputHooks() {
        if (!bukkitListenerRegistered && plugin != null) {
            Bukkit.getPluginManager().registerEvents(this, plugin);
            bukkitListenerRegistered = true;
        }
        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        if (pm != null && useEntityListener == null && plugin != null) {
            useEntityListener = new PacketAdapter(plugin, PacketType.Play.Client.USE_ENTITY) {
                @Override
                public void onPacketReceiving(PacketEvent event) {
                    Player p = event.getPlayer();
                    if (p == null) return;
                    ActiveChoiceGroup grp = activeChoicesByPlayer.get(p.getUniqueId());
                    if (grp == null) return;
                    int targetEntityId = -1;
                    try {
                        targetEntityId = event.getPacket().getIntegers().read(0);
                    } catch (Throwable ignored) {}
                    for (ActiveChoiceEntry entry : grp.entries) {
                        if (entry.hitboxId == targetEntityId || entry.displayId == targetEntityId || entry.panelDisplayId == targetEntityId) {
                            event.setCancelled(true);
                            Bukkit.getScheduler().runTask(plugin, () -> triggerChoiceEntry(p, entry));
                            return;
                        }
                    }
                }
            };
            pm.addPacketListener(useEntityListener);
        }
    }

    private void unregisterInputHooks() {
        if (bukkitListenerRegistered) {
            HandlerList.unregisterAll(this);
            bukkitListenerRegistered = false;
        }
        if (useEntityListener != null) {
            ProtocolManager pm = ProtocolLibrary.getProtocolManager();
            if (pm != null) {
                pm.removePacketListener(useEntityListener);
            }
            useEntityListener = null;
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerAimClickChoice(PlayerInteractEvent event) {
        Action act = event.getAction();
        if (act != Action.LEFT_CLICK_AIR && act != Action.RIGHT_CLICK_AIR) return;
        Player p = event.getPlayer();
        ActiveChoiceEntry aimed = findAimedChoice(p);
        if (aimed == null) return;
        event.setCancelled(true);
        triggerChoiceEntry(p, aimed);
    }

    private void triggerChoiceEntry(Player player, ActiveChoiceEntry entry) {
        if (player == null || !player.isOnline()) return;
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.72f, 1.45f);
        clearChoiceBubbles(player);
        ChoiceSelectionCallback cb = this.choiceSelectionCallback;
        if (cb != null) {
            cb.onChoiceSelected(player, entry.spec.stepId(), entry.spec.choiceId());
        }
    }

    private void tickActiveChoices() {
        if (activeChoicesByPlayer.isEmpty()) return;
        ProtocolManager pm = ProtocolLibrary.getProtocolManager();
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            ActiveChoiceGroup grp = activeChoicesByPlayer.get(p.getUniqueId());
            if (grp == null) continue;
            if (now >= grp.expiresAtMs || p.getWorld() == null || !p.getWorld().getName().equals(grp.worldName)) {
                clearChoiceBubbles(p);
                continue;
            }
            ActiveChoiceEntry aimed = findAimedChoice(p);
            for (ActiveChoiceEntry entry : grp.entries) {
                boolean isHov = (entry == aimed);
                if (isHov != entry.currentlyHovered) {
                    entry.currentlyHovered = isHov;
                    if (isHov) {
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.38f, 1.75f);
                    }
                    if (pm != null) {
                        float scale = isHov ? CHOICE_HOVER_SCALE : CHOICE_SCALE;
                        if (entry.panelDisplayId >= 0) {
                            sendMetadataPacket(pm, p, entry.panelDisplayId,
                                    isHov ? entry.hoverPanelLegacy : entry.normalPanelLegacy,
                                    scale, 0x00000000, new org.joml.Vector3f(0f, 0f, -0.02f), (byte) 0x00, (byte) 0);
                        }
                        int bg = entry.spec.customPanelBacked() ? 0x00000000 : DEFAULT_BUBBLE_BG_ARGB;
                        org.joml.Vector3f textOff = entry.spec.customPanelBacked()
                                ? new org.joml.Vector3f(0f, 0.01f, 0.06f)
                                : new org.joml.Vector3f(0f, 0f, 0.04f);
                        sendMetadataPacket(pm, p, entry.displayId,
                                isHov ? entry.hoverLegacy : entry.normalLegacy,
                                scale, bg, textOff, (byte) 0x01, (byte) 0);
                    }
                }
            }
        }
    }

    private ActiveChoiceEntry findAimedChoice(Player player) {
        ActiveChoiceGroup grp = activeChoicesByPlayer.get(player.getUniqueId());
        if (grp == null || player.getWorld() == null || !player.getWorld().getName().equals(grp.worldName)) return null;
        Location eye = player.getEyeLocation();
        Vector origin = eye.toVector();
        Vector dir = eye.getDirection().normalize();

        ActiveChoiceEntry best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (ActiveChoiceEntry entry : grp.entries) {
            Vector target = entry.centerLoc.toVector();
            Vector toTarget = target.clone().subtract(origin);
            double along = toTarget.dot(dir);
            if (along < 0.3 || along > 7.0) continue;
            Vector closest = origin.clone().add(dir.clone().multiply(along));
            double perpDistSq = closest.distanceSquared(target);
            if (perpDistSq <= 0.36 && along < bestDistSq) {
                bestDistSq = along;
                best = entry;
            }
        }
        return best;
    }

    private void sendMetadataPacket(ProtocolManager pm, Player viewer, int entityId, String legacyText) {
        sendMetadataPacket(pm, viewer, entityId, legacyText, DEFAULT_SCALE, DEFAULT_BG_ARGB, null, (byte) 0x00);
    }

    private void sendMetadataPacket(
            ProtocolManager pm,
            Player viewer,
            int entityId,
            String legacyText,
            float scale,
            int bgArgb,
            org.joml.Vector3f translation,
            byte styleFlags
    ) {
        sendMetadataPacket(pm, viewer, entityId, legacyText, scale, bgArgb, translation, styleFlags, (byte) 3);
    }

    private void sendMetadataPacket(
            ProtocolManager pm,
            Player viewer,
            int entityId,
            String legacyText,
            float scale,
            int bgArgb,
            org.joml.Vector3f translation,
            byte styleFlags,
            byte billboardMode
    ) {
        try {
            PacketContainer meta = pm.createPacket(PacketType.Play.Server.ENTITY_METADATA);
            meta.getIntegers().write(0, entityId);
            List<WrappedDataValue> values = new ArrayList<>();
            if (vec3Ser != null && translation != null) {
                values.add(new WrappedDataValue(displayTranslationIdx, vec3Ser, translation));
            }
            if (vec3Ser != null && quatSer != null) {
                org.joml.Quaternionf idRot = new org.joml.Quaternionf(0f, 0f, 0f, 1f);
                org.joml.Vector3f scaleVec = new org.joml.Vector3f(scale, scale, scale);
                values.add(new WrappedDataValue(12, vec3Ser, scaleVec));
                values.add(new WrappedDataValue(13, quatSer, idRot));
                values.add(new WrappedDataValue(14, quatSer, idRot));
            }
            values.add(new WrappedDataValue(15, byteSer, billboardMode));
            values.add(new WrappedDataValue(23, chatSer, WrappedChatComponent.fromLegacyText(legacyText).getHandle()));
            if (intSer != null) {
                values.add(new WrappedDataValue(25, intSer, bgArgb));
            }
            if (byteSer != null && styleFlags != 0) {
                values.add(new WrappedDataValue(displayStyleFlagsIdx, byteSer, styleFlags));
            }
            meta.getDataValueCollectionModifier().write(0, values);
            pm.sendServerPacket(viewer, meta);
        } catch (Exception ignored) {}
    }

    private void sendDestroyPacket(ProtocolManager pm, Player viewer, List<Integer> entityIds) {
        if (entityIds == null || entityIds.isEmpty()) return;
        try {
            PacketContainer destroy = pm.createPacket(PacketType.Play.Server.ENTITY_DESTROY);
            destroy.getIntLists().write(0, entityIds);
            pm.sendServerPacket(viewer, destroy);
        } catch (Exception ignored) {}
    }
}
