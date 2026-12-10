package dc.dccosmetics.wardrobe.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.wardrobe.WardrobeManager;
import dc.dccosmetics.wardrobe.WardrobePresetManager;
import dc.dccosmetics.wardrobe.WardrobeRoom;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * In-world 3D Wardrobe Studio Live Nudge tool + shared Studio selection state.
 * Eliminates chat scroll spam by letting admins adjust X/Y/Z/Yaw/Pitch/Width directly
 * while looking at the NPC & World UIs with real-time ActionBar coordinates.
 */
public class WardrobeStudioNudgeService implements Listener {

    public static class StudioSelection {
        public String angle = "overview";
        public String container = "top";
        public boolean editCamera = false;
        public int tab = 0; // 0=Angles/Panels, 1=Transform, 2=Copy/Paste, 3=Presets
        public int presetPage = 0;
    }

    private static class SavedHotbar {
        ItemStack[] contents;
        int heldSlot;
    }

    private static final NamespacedKey NUDGE_TOOL_KEY = new NamespacedKey("dccosmetics", "wardrobe_studio_tool");

    private final WardrobeManager manager;
    private final Map<UUID, StudioSelection> selections = new HashMap<>();
    private final Map<UUID, SavedHotbar> activeNudgers = new HashMap<>();
    private final Map<UUID, Long> lastActionMs = new HashMap<>();
    private BukkitTask actionbarTask;

    public WardrobeStudioNudgeService(WardrobeManager manager) {
        this.manager = manager;
        Bukkit.getPluginManager().registerEvents(this, DCCosmetics.getInstance());
        startActionbarLoop();
    }

    public StudioSelection getSelection(Player player) {
        StudioSelection sel = selections.computeIfAbsent(player.getUniqueId(), k -> new StudioSelection());
        sel.angle = WardrobeRoom.normalizeAngleKey(sel.angle);
        sel.container = WardrobeRoom.normalizeContainerForAngle(sel.angle, sel.container);
        return sel;
    }

    public boolean isNudging(Player player) {
        return player != null && activeNudgers.containsKey(player.getUniqueId());
    }

    public void startNudge(Player player) {
        if (player == null || !player.isOnline()) return;
        if (manager.isInWardrobe(player)) {
            manager.exitWardrobe(player);
            Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> startNudgeInternal(player), 2L);
            return;
        }
        startNudgeInternal(player);
    }

    private void startNudgeInternal(Player player) {
        if (player == null || !player.isOnline()) return;
        UUID uid = player.getUniqueId();
        if (!activeNudgers.containsKey(uid)) {
            SavedHotbar saved = new SavedHotbar();
            saved.contents = player.getInventory().getContents().clone();
            saved.heldSlot = player.getInventory().getHeldItemSlot();
            activeNudgers.put(uid, saved);
        }

        StudioSelection sel = getSelection(player);
        manager.setStudioWorldUiPreview(player, sel.angle);
        equipNudgeHotbar(player, sel);
        sendActionBar(player);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.35f);
        DCMessage.sendWardrobe(player, "Live Nudge enabled! Watch the ActionBar — zero chat spam. Hold Slot 9 (Right-Click) to reopen the Studio Window.");
    }

    public void stopNudge(Player player, boolean silent) {
        if (player == null) return;
        SavedHotbar saved = activeNudgers.remove(player.getUniqueId());
        if (saved == null) return;
        player.getInventory().setContents(saved.contents);
        player.getInventory().setHeldItemSlot(Math.max(0, Math.min(8, saved.heldSlot)));
        player.updateInventory();
        if (!silent && player.isOnline()) {
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.6f, 1.1f);
            DCMessage.sendWardrobe(player, "Exited Live Nudge mode and restored your inventory.");
        }
    }

    public void shutdown() {
        if (actionbarTask != null) {
            actionbarTask.cancel();
            actionbarTask = null;
        }
        for (UUID uid : activeNudgers.keySet().toArray(new UUID[0])) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null) stopNudge(p, true);
        }
        activeNudgers.clear();
    }

    private void startActionbarLoop() {
        actionbarTask = Bukkit.getScheduler().runTaskTimer(DCCosmetics.getInstance(), () -> {
            for (UUID uid : activeNudgers.keySet().toArray(new UUID[0])) {
                Player p = Bukkit.getPlayer(uid);
                if (p == null || !p.isOnline()) {
                    activeNudgers.remove(uid);
                    continue;
                }
                sendActionBar(p);
            }
        }, 5L, 10L);
    }

    public void refreshHotbarLabels(Player player) {
        if (!isNudging(player)) return;
        equipNudgeHotbar(player, getSelection(player));
        sendActionBar(player);
    }

    private void equipNudgeHotbar(Player player, StudioSelection sel) {
        player.getInventory().clear();
        String modeLabel = sel.editCamera ? "&#FBBF24CAM" : "&#C084FCUI";
        String target = sel.angle.toUpperCase(Locale.ROOT) + " › " + (sel.editCamera ? "CAMERA" : sel.container.toUpperCase(Locale.ROOT));

        player.getInventory().setItem(0, toolIcon(Material.RED_DYE, "&#FCA5A5&lNudge X", "x",
                "&7Target: &f" + target + " &8(" + modeLabel + "&8)",
                "&cLeft-Click: &f-0.10  &8(Shift: -0.50)",
                "&aRight-Click: &f+0.10  &8(Shift: +0.50)"));

        player.getInventory().setItem(1, toolIcon(Material.LIME_DYE, "&#86EFAC&lNudge Y", "y",
                "&7Target: &f" + target + " &8(" + modeLabel + "&8)",
                "&cLeft-Click: &f-0.05  &8(Shift: -0.25)",
                "&aRight-Click: &f+0.05  &8(Shift: +0.25)"));

        player.getInventory().setItem(2, toolIcon(Material.LIGHT_BLUE_DYE, "&#93C5FD&lNudge Z", "z",
                "&7Target: &f" + target + " &8(" + modeLabel + "&8)",
                "&cLeft-Click: &f-0.10  &8(Shift: -0.50)",
                "&aRight-Click: &f+0.10  &8(Shift: +0.50)"));

        player.getInventory().setItem(3, toolIcon(Material.YELLOW_DYE, "&#FDE047&lNudge Yaw", "yaw",
                "&7Target: &f" + target + " &8(" + modeLabel + "&8)",
                "&cLeft-Click: &f-1.0°  &8(Shift: -5.0°)",
                "&aRight-Click: &f+1.0°  &8(Shift: +5.0°)",
                "&eDrop (Q): &7Flip Yaw 180°"));

        player.getInventory().setItem(4, toolIcon(Material.PINK_DYE, "&#F9A8D4&lNudge Pitch", "pitch",
                "&7Target: &f" + target + " &8(" + modeLabel + "&8)",
                "&cLeft-Click: &f-1.0°  &8(Shift: -5.0°)",
                "&aRight-Click: &f+1.0°  &8(Shift: +5.0°)",
                "&eDrop (Q): &7Reset Pitch to 0.0°"));

        player.getInventory().setItem(5, toolIcon(Material.FEATHER,
                sel.editCamera ? "&#38BDF8&lTP To Camera" : "&#6EE7B7&lNudge Width", "width",
                sel.editCamera ? "&bRight-Click: &7Teleport to " + sel.angle.toUpperCase() + " cam"
                        : "&cLeft-Click: &f-0.05  &8(Shift: -0.25)",
                sel.editCamera ? "&7Left-Click: &7Set Camera to your feet"
                        : "&aRight-Click: &f+0.05  &8(Shift: +0.25)"));

        player.getInventory().setItem(6, toolIcon(Material.AMETHYST_SHARD,
                "&#C084FC&lPanel: &f" + sel.container.toUpperCase(Locale.ROOT) + " &8[" + modeLabel + "&8]", "mode",
                "&bRight-Click: &7Cycle Container (TOP/LIST/DET/HINT)",
                "&eLeft-Click: &7Toggle Edit Mode (UI <-> CAMERA)",
                "&aSwap Hands (F): &7Snap Panel / Cam To Me"));

        player.getInventory().setItem(7, toolIcon(Material.COMPASS,
                "&#84E2CD&lAngle: &f" + sel.angle.toUpperCase(Locale.ROOT), "angle",
                "&bLeft-Click: &7Previous Angle",
                "&aRight-Click: &7Next Angle",
                "&eShift + Click: &7Teleport To Camera"));

        player.getInventory().setItem(8, toolIcon(Material.PAPER,
                "&#38BDF8&lStudio Menu & Backup", "menu",
                "&bRight-Click: &7Open Studio Window",
                "&aLeft-Click: &7Save Quick Safety Preset",
                "&cShift + Left-Click: &7Exit Live Nudge"));

        player.updateInventory();
    }

    private ItemStack toolIcon(Material mat, String name, String toolId, String... lore) {
        ItemStack item = GemShopGuiFrame.createSimpleItem(mat, name, Arrays.asList(lore), false);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(NUDGE_TOOL_KEY, PersistentDataType.STRING, toolId);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String getToolId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(NUDGE_TOOL_KEY, PersistentDataType.STRING);
    }

    public void sendActionBar(Player player) {
        if (player == null || !player.isOnline()) return;
        StudioSelection sel = getSelection(player);
        String msg;
        if (sel.editCamera) {
            Location cam = manager.getRoom().getCamera(sel.angle);
            if (cam == null) {
                msg = "&#FBBF24&lCAM &8| &f" + sel.angle.toUpperCase() + " &8| &cNot Set (F to set here)";
            } else {
                msg = String.format(Locale.US,
                        "&#FBBF24&lCAM &8| &f%s &8| &cX:&f%.2f &aY:&f%.2f &9Z:&f%.2f &eYaw:&f%.1f° &dPit:&f%.1f°",
                        sel.angle.toUpperCase(Locale.ROOT),
                        cam.getX(), cam.getY(), cam.getZ(), cam.getYaw(), cam.getPitch());
            }
        } else {
            WardrobeRoom.WorldUiTransform t = manager.getRoom().getWorldUiTransform(sel.angle, sel.container);
            msg = String.format(Locale.US,
                    "&#84E2CD&lUI &8| &f%s›%s &8| &cX:&f%.2f &aY:&f%.2f &9Z:&f%.2f &eYaw:&f%.1f° &dPit:&f%.1f° &bW:&f%.2f",
                    sel.angle.toUpperCase(Locale.ROOT),
                    sel.container.toUpperCase(Locale.ROOT),
                    t.x, t.y, t.z, t.yaw, t.pitch, t.width);
        }
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(ColorUtil.colorize(msg)));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!isNudging(player)) return;
        if (event.getHand() != EquipmentSlot.HAND) return;

        ItemStack item = event.getItem();
        String toolId = getToolId(item);
        if (toolId == null) return;

        event.setCancelled(true);
        Action act = event.getAction();
        boolean left = act == Action.LEFT_CLICK_AIR || act == Action.LEFT_CLICK_BLOCK;
        boolean right = act == Action.RIGHT_CLICK_AIR || act == Action.RIGHT_CLICK_BLOCK;
        if (!left && !right) return;

        long now = System.currentTimeMillis();
        Long prev = lastActionMs.get(player.getUniqueId());
        if (prev != null && (now - prev) < 60L) return;
        lastActionMs.put(player.getUniqueId(), now);

        StudioSelection sel = getSelection(player);
        boolean shift = player.isSneaking();
        int sign = right ? 1 : -1;

        switch (toolId) {
            case "x":
                applyAxisDelta(player, sel, "x", sign * (shift ? 0.5 : 0.1));
                break;
            case "y":
                applyAxisDelta(player, sel, "y", sign * (shift ? 0.25 : 0.05));
                break;
            case "z":
                applyAxisDelta(player, sel, "z", sign * (shift ? 0.5 : 0.1));
                break;
            case "yaw":
                applyAxisDelta(player, sel, "yaw", sign * (shift ? 5.0 : 1.0));
                break;
            case "pitch":
                applyAxisDelta(player, sel, "pitch", sign * (shift ? 5.0 : 1.0));
                break;
            case "width":
                if (sel.editCamera) {
                    if (right) {
                        Location cam = manager.getRoom().getCamera(sel.angle);
                        if (cam != null) player.teleport(cam);
                    } else {
                        manager.getRoom().saveCamera(sel.angle, player.getLocation());
                    }
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
                    sendActionBar(player);
                } else {
                    applyAxisDelta(player, sel, "width", sign * (shift ? 0.25 : 0.05));
                }
                break;
            case "mode":
                if (right) {
                    cycleContainer(sel, 1);
                } else {
                    sel.editCamera = !sel.editCamera;
                }
                refreshHotbarLabels(player);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                break;
            case "angle":
                if (shift) {
                    Location cam = manager.getRoom().getCamera(sel.angle);
                    if (cam != null) player.teleport(cam);
                } else {
                    cycleAngle(sel, sign);
                    manager.setStudioWorldUiPreview(player, sel.angle);
                }
                refreshHotbarLabels(player);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
                break;
            case "menu":
                if (shift && left) {
                    stopNudge(player, false);
                } else if (left) {
                    WardrobePresetManager pm = manager.getPresetManager();
                    String savedId = pm.savePreset(manager.getRoom(), null, player, false);
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
                    DCMessage.sendWardrobe(player, "Saved Preset snapshot: &#FFFFFF" + savedId);
                } else {
                    manager.getStudioGUI().open(player);
                }
                break;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        if (!isNudging(player)) return;
        event.setCancelled(true);

        String toolId = getToolId(event.getItemDrop().getItemStack());
        if (toolId == null) return;
        StudioSelection sel = getSelection(player);
        if ("yaw".equals(toolId) && !sel.editCamera) {
            manager.getRoom().flipWorldUiYaw(sel.angle, sel.container);
            player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.4f);
            sendActionBar(player);
        } else if ("pitch".equals(toolId)) {
            if (sel.editCamera) {
                Location cam = manager.getRoom().getCamera(sel.angle);
                if (cam != null) {
                    cam.setPitch(0.0f);
                    manager.getRoom().saveCamera(sel.angle, cam);
                }
            } else {
                var ui = manager.getRoom().getWorldUiTransform(sel.angle, sel.container);
                ui.pitch = 0.0f;
                manager.getRoom().saveWorldUiTransform(sel.angle, sel.container, ui, false, true);
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.5f);
            sendActionBar(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (!isNudging(player)) return;
        event.setCancelled(true);

        StudioSelection sel = getSelection(player);
        Location pLoc = player.getLocation();
        if (sel.editCamera) {
            manager.getRoom().saveCamera(sel.angle, pLoc);
        } else {
            var ui = manager.getRoom().getWorldUiTransform(sel.angle, sel.container);
            ui.world = pLoc.getWorld() != null ? pLoc.getWorld().getName() : ui.world;
            ui.x = pLoc.getX();
            ui.y = pLoc.getY();
            ui.z = pLoc.getZ();
            ui.yaw = pLoc.getYaw();
            ui.pitch = pLoc.getPitch();
            manager.getRoom().saveWorldUiTransform(sel.angle, sel.container, ui, true);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f);
        sendActionBar(player);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && isNudging(player)) {
            if (event.getView().getTopInventory().getHolder() instanceof WardrobeStudioGUI) {
                return;
            }
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onHeldChange(PlayerItemHeldEvent event) {
        if (isNudging(event.getPlayer())) {
            Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> sendActionBar(event.getPlayer()));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stopNudge(event.getPlayer(), true);
        selections.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDisable(PluginDisableEvent event) {
        if (event.getPlugin() == DCCosmetics.getInstance()) {
            shutdown();
        }
    }

    public void applyAxisDelta(Player player, StudioSelection sel, String axis, double delta) {
        if (sel.editCamera) {
            Location cam = manager.getRoom().getCamera(sel.angle);
            if (cam == null) cam = player.getLocation().clone();
            switch (axis) {
                case "x":     cam.setX(round2(cam.getX() + delta)); break;
                case "y":     cam.setY(round2(cam.getY() + delta)); break;
                case "z":     cam.setZ(round2(cam.getZ() + delta)); break;
                case "yaw":   cam.setYaw((float) round2(Location.normalizeYaw((float) (cam.getYaw() + delta)))); break;
                case "pitch": cam.setPitch((float) clamp(round2(cam.getPitch() + delta), -89.0, 89.0)); break;
                default: return;
            }
            manager.getRoom().saveCamera(sel.angle, cam);
        } else {
            var ui = manager.getRoom().getWorldUiTransform(sel.angle, sel.container);
            boolean pitchOnly = false;
            switch (axis) {
                case "x":     ui.x = round2(ui.x + delta); break;
                case "y":     ui.y = round2(ui.y + delta); break;
                case "z":     ui.z = round2(ui.z + delta); break;
                case "yaw":   ui.yaw = (float) round2(Location.normalizeYaw((float) (ui.yaw + delta))); break;
                case "pitch": ui.pitch = (float) clamp(round2(ui.pitch + delta), -89.0, 89.0); pitchOnly = true; break;
                case "width": ui.width = clamp(round2(ui.width + delta), 0.3, 12.0); break;
                default: return;
            }
            if (manager.getStudioWorldUiPreview(player) == null) {
                manager.setStudioWorldUiPreview(player, sel.angle);
            }
            manager.getRoom().saveWorldUiTransform(sel.angle, sel.container, ui, !pitchOnly, pitchOnly);
        }
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.45f, 1.35f);
        sendActionBar(player);
    }

    public static void cycleContainer(StudioSelection sel, int step) {
        String[] conts = WardrobeRoom.getContainersForAngle(sel.angle);
        int idx = 0;
        for (int i = 0; i < conts.length; i++) {
            if (conts[i].equalsIgnoreCase(sel.container)) {
                idx = i;
                break;
            }
        }
        idx = Math.floorMod(idx + step, conts.length);
        sel.container = conts[idx];
    }

    public static void cycleAngle(StudioSelection sel, int step) {
        String[] angles = WardrobeRoom.WORLD_UI_ANGLES;
        int idx = 0;
        for (int i = 0; i < angles.length; i++) {
            if (angles[i].equalsIgnoreCase(sel.angle)) {
                idx = i;
                break;
            }
        }
        idx = Math.floorMod(idx + step, angles.length);
        sel.angle = angles[idx];
        sel.container = WardrobeRoom.normalizeContainerForAngle(sel.angle, sel.container);
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
