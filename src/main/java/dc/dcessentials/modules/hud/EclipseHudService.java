package dc.dcessentials.modules.hud;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import dc.dcessentials.modules.teleportation.TeleportationManager;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders the Eclipse Hotbar V2 pixel HUD (Tesseract Energy + Keystone Heat + Health + Hunger)
 * via the isolated eclipse_hotbar:hud font in the ActionBar, compositing any external ActionBar
 * toast cleanly above the bars without flickering.
 */
public class EclipseHudService implements Listener, CommandExecutor, TabCompleter {

    private static final Key HUD_FONT = Key.key("eclipse_hotbar", "hud");
    private static final Key DEFAULT_FONT = Key.key("minecraft", "default");
    private static final Style HUD_STYLE = Style.style()
            .font(HUD_FONT)
            .color(NamedTextColor.WHITE)
            .decoration(TextDecoration.BOLD, false)
            .decoration(TextDecoration.ITALIC, false)
            .build();

    private static final char GLYPH_HOTBAR = '\uE000';
    private static final int BASE_TESSERACT = 0xE100;
    private static final int BASE_HEALTH = 0xE200;
    private static final int BASE_HEAT = 0xE300;
    private static final int BASE_HUNGER = 0xE400;
    private static final int BASE_KEYSTONE = 0xE500;
    private static final int BASE_XP = 0xE600;
    private static final int BASE_XP_DIGIT = 0xE700;
    private static final int BASE_TRACKER = 0xE720;

    // Must stay 1:1 with SPACE_VALUES in eclipse_hotbar/font/hud.json
    private static final int[] SPACE_VALUES = {
            -257, -256, -222, -214, -137, -128, -73, -64, -32, -17, -16, -8, -6, -4, -2, -1,
            1, 2, 4, 6, 8, 16, 32, 37, 39, 43, 64, 120, 128, 256
    };
    private static final char[] SPACE_CHARS = new char[SPACE_VALUES.length];
    static {
        for (int i = 0; i < SPACE_VALUES.length; i++) {
            SPACE_CHARS[i] = (char) (0xE800 + i);
        }
    }

    private static final long TOAST_DURATION_MS = 2200L;
    private static final long REFRESH_KEEPALIVE_MS = 1400L;

    private record ToastEntry(Component component, int widthPx, long expiresAt) {}
    private record BossBarToast(BossBar bar, long expiresAt) {}
    private record WidthMeasure(int widthPx, boolean exact) {}
    private record TrackerMarker(int x, char glyph, int packed) {}
    private record HudState(int tess, int hp, int heat, int hunger, int keystoneIdx, int xpSteps, int xpLevel,
                            int trackerSig, long lastSentAt, long lastToastExpiry) {}

    private static final Map<Character, Integer> EXACT_CHAR_WIDTHS = buildExactWidthTable();

    private final DCCosmetics plugin;
    private final NamespacedKey keyHudDisabled;
    private final Map<UUID, ToastEntry> activeToasts = new ConcurrentHashMap<>();
    private final Map<UUID, BossBarToast> activeBossBars = new ConcurrentHashMap<>();
    private final Map<UUID, HudState> lastStates = new ConcurrentHashMap<>();
    private final ThreadLocal<Boolean> sendingHud = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private BukkitTask tickTask;
    private PacketAdapter packetAdapter;

    public EclipseHudService(DCCosmetics plugin) {
        this.plugin = plugin;
        this.keyHudDisabled = new NamespacedKey(plugin, "dce_eclipse_hud_disabled");
    }

    public void init() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        registerProtocolListener();
        if (tickTask != null) tickTask.cancel();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 10L, 4L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        if (packetAdapter != null && Bukkit.getPluginManager().isPluginEnabled("ProtocolLib")) {
            try {
                ProtocolLibrary.getProtocolManager().removePacketListener(packetAdapter);
            } catch (Throwable ignored) {}
            packetAdapter = null;
        }
        HandlerList.unregisterAll(this);
        for (Player p : Bukkit.getOnlinePlayers()) {
            hideBossBarToast(p);
        }
        activeBossBars.clear();
        activeToasts.clear();
        lastStates.clear();
    }

    public boolean isHudEnabled(Player player) {
        if (player == null) return false;
        Byte val = player.getPersistentDataContainer().get(keyHudDisabled, PersistentDataType.BYTE);
        return val == null || val == 0;
    }

    private boolean shouldRenderHud(Player player) {
        if (player == null || !player.isOnline() || !isHudEnabled(player)) return false;
        if (player.hasMetadata("in_wardrobe")) return false;
        if (plugin.getWardrobeManager() != null && plugin.getWardrobeManager().isInWardrobe(player)) return false;
        GameMode gm = player.getGameMode();
        return gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE;
    }

    public void suppressForWardrobe(Player player) {
        if (player == null) return;
        lastStates.remove(player.getUniqueId());
        activeToasts.remove(player.getUniqueId());
        hideBossBarToast(player);
        sendRawHud(player, Component.empty());
    }

    public void restoreAfterWardrobe(Player player) {
        if (player == null) return;
        lastStates.remove(player.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (shouldRenderHud(player)) {
                renderFor(player, true);
            }
        }, 2L);
    }

    public void setHudEnabled(Player player, boolean enabled) {
        if (player == null) return;
        if (enabled) {
            player.getPersistentDataContainer().remove(keyHudDisabled);
            lastStates.remove(player.getUniqueId());
            if (shouldRenderHud(player)) {
                renderFor(player, true);
            }
        } else {
            player.getPersistentDataContainer().set(keyHudDisabled, PersistentDataType.BYTE, (byte) 1);
            lastStates.remove(player.getUniqueId());
            activeToasts.remove(player.getUniqueId());
            hideBossBarToast(player);
            sendRawHud(player, Component.empty());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        lastStates.remove(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (shouldRenderHud(p)) {
                renderFor(p, true);
            }
        }, 25L);
    }

    @EventHandler
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Player p = event.getPlayer();
        GameMode next = event.getNewGameMode();
        if (next == GameMode.CREATIVE || next == GameMode.SPECTATOR) {
            lastStates.remove(p.getUniqueId());
            activeToasts.remove(p.getUniqueId());
            hideBossBarToast(p);
            sendRawHud(p, Component.empty());
        } else {
            lastStates.remove(p.getUniqueId());
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (shouldRenderHud(p)) {
                    renderFor(p, true);
                }
            });
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        activeToasts.remove(id);
        activeBossBars.remove(id);
        lastStates.remove(id);
    }

    private void registerProtocolListener() {
        if (!Bukkit.getPluginManager().isPluginEnabled("ProtocolLib")) return;
        try {
            List<PacketType> types = new ArrayList<>();
            types.add(PacketType.Play.Server.SET_ACTION_BAR_TEXT);
            if (PacketType.Play.Server.SYSTEM_CHAT.isSupported()) {
                types.add(PacketType.Play.Server.SYSTEM_CHAT);
            }
            packetAdapter = new PacketAdapter(plugin, ListenerPriority.HIGHEST, types) {
                @Override
                public void onPacketSending(PacketEvent event) {
                    if (Boolean.TRUE.equals(sendingHud.get())) return;
                    Player p = event.getPlayer();
                    if (!shouldRenderHud(p)) return;

                    if (event.getPacketType() == PacketType.Play.Server.SYSTEM_CHAT) {
                        Boolean overlay = event.getPacket().getBooleans().readSafely(0);
                        if (!Boolean.TRUE.equals(overlay)) return;
                    }

                    WrappedChatComponent wcc = event.getPacket().getChatComponents().readSafely(0);
                    if (wcc == null) {
                        // Do not allow an unparsed overlay packet to wipe the HUD
                        event.setCancelled(true);
                        return;
                    }
                    String json = wcc.getJson();
                    if (json == null || json.contains("eclipse_hotbar")) return;

                    event.setCancelled(true);

                    if (json.isBlank()) {
                        clearExternalToasts(p);
                        return;
                    }

                    Component rawToast;
                    try {
                        rawToast = GsonComponentSerializer.gson().deserialize(json);
                    } catch (Throwable ignored) {
                        return;
                    }
                    Component rendered = flattenToastComponent(GlobalTranslator.render(rawToast, p.locale()));
                    if (PlainTextComponentSerializer.plainText().serialize(rendered).isBlank()) {
                        clearExternalToasts(p);
                        return;
                    }

                    WidthMeasure measure = measureExactComponentWidth(rendered);
                    long expiry = System.currentTimeMillis() + TOAST_DURATION_MS;
                    if (!measure.exact() || measure.widthPx() > 420) {
                        activeToasts.remove(p.getUniqueId());
                        scheduleBossBarToast(p, rendered, expiry);
                    } else {
                        scheduleHideBossBarToast(p);
                        activeToasts.put(p.getUniqueId(), new ToastEntry(rendered, Math.max(1, measure.widthPx()), expiry));
                    }

                    if (Bukkit.isPrimaryThread()) {
                        renderFor(p, true);
                    } else {
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (p.isOnline()) renderFor(p, true);
                        });
                    }
                }
            };
            ProtocolLibrary.getProtocolManager().addPacketListener(packetAdapter);
        } catch (Throwable t) {
            plugin.getLogger().warning("[EclipseHudService] Could not hook ProtocolLib ActionBar: " + t.getMessage());
        }
    }

    private void clearExternalToasts(Player p) {
        boolean hadToast = activeToasts.remove(p.getUniqueId()) != null;
        scheduleHideBossBarToast(p);
        if (hadToast) {
            if (Bukkit.isPrimaryThread()) {
                renderFor(p, true);
            } else {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (p.isOnline()) renderFor(p, true);
                });
            }
        }
    }

    private void scheduleBossBarToast(Player p, Component title, long expiry) {
        Runnable task = () -> {
            if (!p.isOnline() || !shouldRenderHud(p)) return;
            hideBossBarToast(p);
            BossBar bar = BossBar.bossBar(title, 1.0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
            activeBossBars.put(p.getUniqueId(), new BossBarToast(bar, expiry));
            p.showBossBar(bar);
        };
        if (Bukkit.isPrimaryThread()) task.run();
        else Bukkit.getScheduler().runTask(plugin, task);
    }

    private void scheduleHideBossBarToast(Player p) {
        if (!activeBossBars.containsKey(p.getUniqueId())) return;
        if (Bukkit.isPrimaryThread()) {
            hideBossBarToast(p);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) hideBossBarToast(p);
            });
        }
    }

    private void hideBossBarToast(Player p) {
        BossBarToast existing = activeBossBars.remove(p.getUniqueId());
        if (existing != null && p.isOnline()) {
            p.hideBossBar(existing.bar());
        }
    }

    private void tickAll() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!shouldRenderHud(p)) {
                if (lastStates.remove(p.getUniqueId()) != null) {
                    activeToasts.remove(p.getUniqueId());
                    hideBossBarToast(p);
                    sendRawHud(p, Component.empty());
                }
                continue;
            }
            BossBarToast bb = activeBossBars.get(p.getUniqueId());
            if (bb != null && now >= bb.expiresAt()) {
                hideBossBarToast(p);
            }
            ToastEntry toast = activeToasts.get(p.getUniqueId());
            if (toast != null && now >= toast.expiresAt()) {
                activeToasts.remove(p.getUniqueId());
                renderFor(p, true);
                continue;
            }
            renderFor(p, false);
        }
    }

    private void renderFor(Player p, boolean force) {
        if (!shouldRenderHud(p)) return;

        int hpSteps = computeHealthSteps(p);
        int hungerSteps = computeHungerSteps(p);
        int tessSteps = computeTesseractSteps(p);
        int heatSteps = computeHeatSteps(p);
        int keystoneIdx = resolveKeystoneIndex(p);
        int xpSteps = computeXpSteps(p);
        int xpLevel = Math.max(0, p.getLevel());
        List<TrackerMarker> markers = computeTrackerMarkers(p);
        int trackerSig = computeTrackerSignature(markers);

        long now = System.currentTimeMillis();
        ToastEntry toast = activeToasts.get(p.getUniqueId());
        if (toast != null && now >= toast.expiresAt()) {
            activeToasts.remove(p.getUniqueId());
            toast = null;
        }
        long toastExp = toast != null ? toast.expiresAt() : 0L;

        HudState prev = lastStates.get(p.getUniqueId());
        if (!force && prev != null
                && prev.tess() == tessSteps
                && prev.hp() == hpSteps
                && prev.heat() == heatSteps
                && prev.hunger() == hungerSteps
                && prev.keystoneIdx() == keystoneIdx
                && prev.xpSteps() == xpSteps
                && prev.xpLevel() == xpLevel
                && prev.trackerSig() == trackerSig
                && prev.lastToastExpiry() == toastExp
                && (now - prev.lastSentAt()) < REFRESH_KEEPALIVE_MS) {
            return;
        }

        Component composite = buildCompositeComponent(tessSteps, hpSteps, heatSteps, hungerSteps, keystoneIdx, xpSteps, xpLevel, markers, toast);
        lastStates.put(p.getUniqueId(), new HudState(tessSteps, hpSteps, heatSteps, hungerSteps, keystoneIdx, xpSteps, xpLevel, trackerSig, now, toastExp));
        sendRawHud(p, composite);
    }

    private void sendRawHud(Player p, Component component) {
        sendingHud.set(Boolean.TRUE);
        try {
            p.sendActionBar(component);
        } finally {
            sendingHud.set(Boolean.FALSE);
        }
    }

    private int computeHealthSteps(Player p) {
        AttributeInstance attr = p.getAttribute(Attribute.MAX_HEALTH);
        double max = attr != null && attr.getValue() > 0 ? attr.getValue() : 20.0;
        double ratio = Math.max(0.0, Math.min(1.0, p.getHealth() / max));
        int steps = (int) Math.round(ratio * 25.0);
        if (p.getHealth() > 0.0 && steps == 0) steps = 1;
        return Math.max(0, Math.min(25, steps));
    }

    private int computeHungerSteps(Player p) {
        double ratio = Math.max(0.0, Math.min(1.0, p.getFoodLevel() / 20.0));
        return Math.max(0, Math.min(25, (int) Math.round(ratio * 25.0)));
    }

    private int computeTesseractSteps(Player p) {
        TeleportationManager tm = plugin.getTeleportationManager();
        if (tm == null) return 0;
        KeystoneProfile profile = tm.getProfile(p);
        if (profile == null || profile.getTier() == KeystoneTier.NONE) return 0;
        int max = tm.getEnergyService() != null ? tm.getEnergyService().getEffectiveMaxEnergy(p, profile) : 0;
        if (max <= 0) return 0;
        double ratio = Math.max(0.0, Math.min(1.0, profile.usableEnergy() / (double) max));
        int steps = (int) Math.round(ratio * 25.0);
        if (profile.usableEnergy() > 0 && steps == 0) steps = 1;
        return Math.max(0, Math.min(25, steps));
    }

    private int computeHeatSteps(Player p) {
        TeleportationManager tm = plugin.getTeleportationManager();
        if (tm == null) return 0;
        KeystoneProfile profile = tm.getProfile(p);
        if (profile == null) return 0;
        int heat = profile.getHeat();
        if (heat <= 0) return 0;
        double ratio = Math.max(0.0, Math.min(1.0, heat / 100.0));
        int steps = (int) Math.round(ratio * 25.0);
        return Math.max(1, Math.min(25, steps));
    }

    private int resolveKeystoneIndex(Player p) {
        TeleportationManager tm = plugin.getTeleportationManager();
        if (tm == null) return 0;
        KeystoneProfile profile = tm.getProfile(p);
        if (profile == null || profile.getTier() == null) return 0;
        return switch (profile.getTier()) {
            case RARE -> 1;       // Tesseract
            case EPIC -> 2;       // Chronolith
            case LEGENDARY -> 3;  // Singularity
            default -> 0;         // None (Red Cross)
        };
    }

    private int computeXpSteps(Player p) {
        double ratio = Math.max(0.0, Math.min(1.0, p.getExp()));
        if (ratio <= 0.0) return 0;
        int steps = (int) Math.round(ratio * 36.0);
        return Math.max(1, Math.min(36, steps));
    }

    private List<TrackerMarker> computeTrackerMarkers(Player viewer) {
        List<Player> worldPlayers = viewer.getWorld().getPlayers();
        if (worldPlayers.size() <= 1) return Collections.emptyList();

        double vx = viewer.getX();
        double vy = viewer.getY();
        double vz = viewer.getZ();
        float vyaw = viewer.getLocation().getYaw();
        List<TrackerMarker> markers = new ArrayList<>();

        for (Player other : worldPlayers) {
            if (other == viewer || !other.isOnline()) continue;
            if (other.getGameMode() == GameMode.SPECTATOR) continue;
            if (other.isSneaking() || !viewer.canSee(other)) continue;

            double dx = other.getX() - vx;
            double dz = other.getZ() - vz;
            if ((dx * dx + dz * dz) < 0.25) continue;

            double bearing = Math.toDegrees(Math.atan2(-dx, dz));
            double diff = wrapDegrees(bearing - vyaw); // [-180, 180]
            double clamped = Math.max(-60.0, Math.min(60.0, diff));
            double t = (clamped + 60.0) / 120.0; // [0, 1]

            // Map left half [0, 0.5) across left wing [43..107], right half [0.5, 1.0] across right wing [140..204]
            int x;
            if (t < 0.5) {
                x = 43 + (int) Math.round((t / 0.5) * 64.0);
            } else {
                x = 140 + (int) Math.round(((t - 0.5) / 0.5) * 64.0);
            }

            double dy = other.getY() - vy;
            int elev = dy > 15.0 ? 1 : (dy < -15.0 ? 2 : 0);
            int colorIdx = Math.floorMod(other.getUniqueId().hashCode(), 6);
            char glyph = (char) (BASE_TRACKER + colorIdx * 3 + elev);
            int packed = (x << 6) | (colorIdx << 2) | elev;
            markers.add(new TrackerMarker(x, glyph, packed));
            if (markers.size() >= 12) break;
        }

        if (markers.size() > 1) {
            markers.sort(Comparator.comparingInt(TrackerMarker::x));
        }
        return markers;
    }

    private static int computeTrackerSignature(List<TrackerMarker> markers) {
        int h = markers.size();
        for (TrackerMarker m : markers) {
            h = 31 * h + m.packed();
        }
        return h;
    }

    private static double wrapDegrees(double deg) {
        double d = deg % 360.0;
        if (d >= 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }

    private Component buildCompositeComponent(int tessSteps, int hpSteps, int heatSteps, int hungerSteps,
                                              int keystoneIdx, int xpSteps, int xpLevel,
                                              List<TrackerMarker> markers, @Nullable ToastEntry toast) {
        StringBuilder hud = new StringBuilder(48);
        hud.append(GLYPH_HOTBAR);         // 0 -> 257

        // Center Keystone badge dead-center in dome at x=119 (adv=17 -> 136)
        appendSpace(hud, -138);           // 257 -> 119
        hud.append((char) (BASE_KEYSTONE + keystoneIdx)); // 119 -> 136

        // Wing XP progress bar at x=43 (adv=171 -> 214), then return to x=35
        if (xpSteps > 0) {
            appendSpace(hud, -93);        // 136 -> 43
            hud.append((char) (BASE_XP + xpSteps)); // 43 -> 214
            appendSpace(hud, -179);       // 214 -> 35
        } else {
            appendSpace(hud, -101);       // 136 -> 35
        }

        if (tessSteps > 0) {
            hud.append((char) (BASE_TESSERACT + tessSteps)); // 35 -> 108
            appendSpace(hud, -73);        // 108 -> 35
        }
        if (hpSteps > 0) {
            hud.append((char) (BASE_HEALTH + hpSteps)); // 35 -> 108
            appendSpace(hud, 39);         // 108 -> 147
        } else {
            appendSpace(hud, 73);
            appendSpace(hud, 39);         // 35 -> 147
        }

        if (heatSteps > 0) {
            hud.append((char) (BASE_HEAT + heatSteps)); // 147 -> 220
            appendSpace(hud, -73);        // 220 -> 147
        }
        if (hungerSteps > 0) {
            hud.append((char) (BASE_HUNGER + hungerSteps)); // 147 -> 220
        } else {
            appendSpace(hud, 73);         // 147 -> 220
        }

        int cursor = 220;

        // XP Level digits centered at x=127 above the Keystone dome
        if (xpLevel > 0) {
            String lvlStr = Integer.toString(xpLevel);
            int startX = 127 - (lvlStr.length() * 6 - 1) / 2;
            appendSpace(hud, startX - cursor);
            for (int i = 0; i < lvlStr.length(); i++) {
                int digit = lvlStr.charAt(i) - '0';
                if (digit >= 0 && digit <= 9) {
                    hud.append((char) (BASE_XP_DIGIT + digit));
                } else {
                    appendSpace(hud, 6);
                }
            }
            cursor = startX + lvlStr.length() * 6;
        }

        // User tracker (nearby player locator diamonds) along wing track
        for (TrackerMarker m : markers) {
            appendSpace(hud, m.x() - cursor);
            hud.append(m.glyph()); // advances 8px (7x7 + right anchor)
            cursor = m.x() + 8;
        }

        appendSpace(hud, 257 - cursor);

        TextComponent.Builder builder = Component.text()
                .append(Component.text(hud.toString(), HUD_STYLE));

        if (toast != null) {
            int toastW = Math.max(1, toast.widthPx());
            int shiftLeft = (257 + toastW) / 2;
            int shiftRight = shiftLeft - toastW;

            StringBuilder pre = new StringBuilder();
            appendSpace(pre, -shiftLeft);
            StringBuilder post = new StringBuilder();
            appendSpace(post, shiftRight);

            Component cleanToast = toast.component();
            if (cleanToast.font() == null) {
                cleanToast = cleanToast.font(DEFAULT_FONT);
            }
            builder.append(Component.text(pre.toString(), HUD_STYLE))
                    .append(cleanToast)
                    .append(Component.text(post.toString(), HUD_STYLE));
        }

        return builder.build();
    }

    private static Component flattenToastComponent(Component comp) {
        Component out = comp;
        if (out instanceof TextComponent tc) {
            String content = tc.content();
            if (content.indexOf('\n') >= 0 || content.indexOf('\r') >= 0) {
                out = tc.content(content.replace('\r', ' ').replace('\n', ' '));
            }
        }
        if (out.children().isEmpty()) {
            return out.font() == null ? out.font(DEFAULT_FONT) : out;
        }
        List<Component> mapped = new ArrayList<>(out.children().size());
        for (Component child : out.children()) {
            mapped.add(flattenToastComponent(child));
        }
        out = out.children(mapped);
        return out.font() == null ? out.font(DEFAULT_FONT) : out;
    }

    private static final java.util.Set<String> LOGGED_MISSES = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());

    private static WidthMeasure measureExactComponentWidth(Component root) {
        int[] total = {0};
        boolean[] exact = {true};
        measureRecursive(root, false, total, exact);
        return new WidthMeasure(total[0], exact[0]);
    }

    private static void measureRecursive(Component comp, boolean inheritBold, int[] total, boolean[] exact) {
        if (!exact[0]) return;
        Key f = comp.font();
        if (f != null && !DEFAULT_FONT.equals(f)) {
            if (LOGGED_MISSES.add("font:" + f.asString())) {
                DCCosmetics.getInstance().getLogger().info("[EclipseHud] Skipping inline toast (custom font: " + f.asString() + ")");
            }
            exact[0] = false;
            return;
        }
        if (comp instanceof TranslatableComponent) {
            exact[0] = false;
            return;
        }
        TextDecoration.State boldState = comp.decoration(TextDecoration.BOLD);
        boolean bold = switch (boldState) {
            case TRUE -> true;
            case FALSE -> false;
            case NOT_SET -> inheritBold;
        };
        if (comp instanceof TextComponent tc) {
            String s = tc.content();
            boolean localBold = bold;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\u00A7' && i + 1 < s.length()) {
                    char code = Character.toLowerCase(s.charAt(++i));
                    if (code == 'l') localBold = true;
                    else if (code == 'r' || (code >= '0' && code <= '9') || (code >= 'a' && code <= 'f') || code == 'x') {
                        localBold = false;
                    }
                    continue;
                }
                Integer w = EXACT_CHAR_WIDTHS.get(c);
                if (w == null) {
                    w = getDynamicBarWidth(c);
                }
                if (w == null) {
                    if (LOGGED_MISSES.add("char:" + Integer.toHexString(c))) {
                        DCCosmetics.getInstance().getLogger().info("[EclipseHud] Unknown ActionBar char width U+" + String.format("%04X", (int) c));
                    }
                    exact[0] = false;
                    return;
                }
                total[0] += w + (localBold && c != ' ' ? 1 : 0);
            }
        }
        for (Component child : comp.children()) {
            measureRecursive(child, bold, total, exact);
            if (!exact[0]) return;
        }
    }

    private static Map<Character, Integer> buildExactWidthTable() {
        Map<Character, Integer> m = new HashMap<>(160);
        // Exact Minecraft 1.21.11 ascii.png bitmap advances
        for (char c : new char[]{'!', '\'', ',', '.', ':', ';', 'i', '|'}) m.put(c, 2);
        for (char c : new char[]{'`', 'l'}) m.put(c, 3);
        for (char c : new char[]{' ', '"', '(', ')', '*', 'I', '[', ']', 't', '{', '}'}) m.put(c, 4);
        for (char c : new char[]{'<', '>', 'f', 'k'}) m.put(c, 5);
        for (char c : "#$%&+-/0123456789=?ABCDEFGHJKLMNOPQRSTUVWXYZ\\^_abcdeghjmnopqrsuvwxyz".toCharArray()) {
            m.put(c, 6);
        }
        m.put('@', 7);
        m.put('~', 7);
        // Exact nonlatin_european.png / accented.png advances for common HUD/chat symbols
        m.put('\u00B7', 2); // ·
        m.put('\u2022', 3); // •
        m.put('\u25AA', 4); // ▪
        m.put('\u25AB', 4); // ▫
        m.put('\u25AE', 4); // ▮
        m.put('\u25AF', 4); // ▯
        m.put('\u00B0', 5); // °
        m.put('\u258C', 5); // ▌
        m.put('\u25CF', 5); // ●
        for (char c : new char[]{'\u00B1', '\u00D7', '\u00F7', '\u21AF', '\u2502', '\u25B2', '\u25BC', '\u25C6', '\u2660', '\u2663', '\u2666', '\u26A0', '\u26A1'}) {
            m.put(c, 6); // ± × ÷ ↯ │ ▲ ▼ ◆ ♠ ♣ ♦ ⚠ ⚡
        }
        for (char c : new char[]{'\u00AB', '\u00BB', '\u25B6', '\u25C0'}) m.put(c, 7); // « » ▶ ◀
        for (char c : new char[]{'\u2026', '\u2602', '\u2603', '\u2604', '\u2605', '\u2606', '\u2620', '\u2694', '\u2764'}) {
            m.put(c, 8); // … ☂ ☃ ☄ ★ ☆ ☠ ⚔ ❤
        }
        for (char c : new char[]{'\u2580', '\u2584', '\u2588', '\u2600', '\u2601', '\u26CF'}) {
            m.put(c, 9); // ▀ ▄ █ ☀ ☁ ⛏
        }
        m.put('\u262F', 10); // ☯
        // Default lztooltips segmented bar glyph slots (6x9 sprites at scale_ratio: 7 -> 6px advance)
        for (char c = '\uE070'; c <= '\uE07B'; c++) m.put(c, 6);
        for (char c = '\uE086'; c <= '\uE09B'; c++) m.put(c, 6);
        m.put('\uE084', 8); // heat_shield
        return Collections.unmodifiableMap(m);
    }

    private static final Map<Character, Integer> DYNAMIC_BAR_WIDTHS = new ConcurrentHashMap<>();
    private static volatile boolean dynamicBarsResolved = false;

    public static void clearDynamicBarCache() {
        DYNAMIC_BAR_WIDTHS.clear();
        LOGGED_MISSES.clear();
        dynamicBarsResolved = false;
    }

    private static void registerDynamicGlyphString(@Nullable String g, int width) {
        if (g == null || g.isEmpty() || g.startsWith(":")) return;
        for (int j = 0; j < g.length(); j++) {
            char ch = g.charAt(j);
            if (ch == '\u00A7' && j + 1 < g.length()) {
                j++;
                continue;
            }
            if (ch >= '\uE000' && ch <= '\uF8FF') {
                DYNAMIC_BAR_WIDTHS.put(ch, width);
            }
        }
    }

    private static @Nullable Integer getDynamicBarWidth(char c) {
        if (!dynamicBarsResolved) {
            try {
                String probe = FontImageUtil.getGlyph("prog_empty");
                if (probe != null && !probe.isEmpty() && !probe.startsWith(":")) {
                    dynamicBarsResolved = true;
                    String[] barKeys = {
                            "prog_empty", "prog_max",
                            "dc_bar_full", "dc_bar_half", "dc_bar_empty", "dc_bar_max",
                            "rng_bar_full", "rng_bar_half", "rng_bar_empty", "rng_bar_max",
                            "pity_bar_full", "pity_bar_half", "pity_bar_empty", "pity_bar_ready",
                            "skill_bar_full", "skill_bar_half", "skill_bar_empty", "skill_bar_max"
                    };
                    for (String k : barKeys) {
                        registerDynamicGlyphString(FontImageUtil.getGlyph(k), 6);
                    }
                    for (int i = 0; i < 10; i++) {
                        for (String suf : new String[]{"_full", "_half"}) {
                            registerDynamicGlyphString(FontImageUtil.getGlyph("prog_s" + i + suf), 6);
                        }
                    }
                    registerDynamicGlyphString(FontImageUtil.getGlyph("heat_shield"), 8);
                }
            } catch (Throwable ignored) {}
        }
        return DYNAMIC_BAR_WIDTHS.get(c);
    }

    private static void appendSpace(StringBuilder sb, int targetDelta) {
        if (targetDelta == 0) return;
        for (int i = 0; i < SPACE_VALUES.length; i++) {
            if (SPACE_VALUES[i] == targetDelta) {
                sb.append(SPACE_CHARS[i]);
                return;
            }
        }
        int rem = targetDelta;
        if (rem < 0) {
            int[] negs = {-256, -128, -64, -32, -16, -8, -4, -2, -1};
            for (int v : negs) {
                while (rem <= v) {
                    sb.append(spaceCharFor(v));
                    rem -= v;
                }
            }
        } else {
            int[] poss = {256, 128, 64, 32, 16, 8, 4, 2, 1};
            for (int v : poss) {
                while (rem >= v) {
                    sb.append(spaceCharFor(v));
                    rem -= v;
                }
            }
        }
    }

    private static char spaceCharFor(int val) {
        for (int i = 0; i < SPACE_VALUES.length; i++) {
            if (SPACE_VALUES[i] == val) return SPACE_CHARS[i];
        }
        return ' ';
    }

    // =========================================================================
    // Command (/hud, /eclipsehud, /hotbar)
    // =========================================================================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player p)) {
            DCMessage.sendError(sender, "Run this command in-game.");
            return true;
        }
        boolean next = !isHudEnabled(p);
        if (args.length > 0) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("on") || sub.equals("enable")) next = true;
            else if (sub.equals("off") || sub.equals("disable")) next = false;
            else if (sub.equals("refresh")) {
                renderFor(p, true);
                DCMessage.sendInfo(p, "Custom HUD refreshed.");
                return true;
            }
        }
        setHudEnabled(p, next);
        DCMessage.sendInfo(p, "Custom Hotbar HUD " + (next ? "&#55FF55enabled" : "&#FCA5A5disabled") + "&#BAE6FD.");
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return Arrays.asList("on", "off", "toggle", "refresh").stream()
                    .filter(s -> s.startsWith(prefix))
                    .toList();
        }
        return Collections.emptyList();
    }
}
