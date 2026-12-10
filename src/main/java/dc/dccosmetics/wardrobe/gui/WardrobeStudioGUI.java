package dc.dccosmetics.wardrobe.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.wardrobe.WardrobeManager;
import dc.dccosmetics.wardrobe.WardrobePresetManager;
import dc.dccosmetics.wardrobe.WardrobeRoom;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compact 36-slot Glass-Free Wardrobe Studio Editor.
 * - Drops the opaque %img_gui_menu% plate and heavy stained-glass chrome so the NPC and
 *   World UIs remain clearly visible behind the empty AIR window.
 * - Uses flat, low-profile icons instead of bulky player-head cubes.
 * - Places [Value] [−] [+] buttons directly side-by-side on the Transform tab.
 */
public class WardrobeStudioGUI implements Listener {

    private static final int GUI_SIZE = 36;

    private static final String[] AXES = {"x", "y", "z", "yaw", "pitch", "width"};
    private static final String[] AXIS_NAMES = {"X", "Y", "Z", "Yaw", "Pitch", "Width"};
    private static final double[] FINE_STEPS = {0.10, 0.05, 0.10, 1.0, 1.0, 0.05};
    private static final double[] COARSE_STEPS = {0.50, 0.25, 0.50, 5.0, 5.0, 0.25};

    // Transform matrix: [ValueSlot, MinusSlot, PlusSlot] adjacent in same row
    private static final int[][] TRANSFORM_SLOTS = {
            {9, 10, 11},   // X
            {18, 19, 20},  // Y
            {27, 28, 29},  // Z
            {15, 16, 17},  // Yaw
            {24, 25, 26},  // Pitch
            {33, 34, 35}   // Width
    };

    private final WardrobeManager manager;

    public WardrobeStudioGUI(WardrobeManager manager) {
        this.manager = manager;
        Bukkit.getPluginManager().registerEvents(this, DCCosmetics.getInstance());
    }

    public static final class StudioHolder implements InventoryHolder {
        private final WardrobeStudioGUI owner;
        private final Player viewer;
        private final Inventory inventory;

        public StudioHolder(WardrobeStudioGUI owner, Player viewer) {
            this.owner = owner;
            this.viewer = viewer;
            String title = ColorUtil.colorize("&8Studio &7| &#84E2CDWardrobe");
            this.inventory = Bukkit.createInventory(this, GUI_SIZE, title);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        public void render() {
            owner.renderInto(viewer, inventory);
        }
    }

    public void open(Player player) {
        if (player == null || !player.isOnline()) return;
        StudioHolder holder = new StudioHolder(this, player);
        holder.render();
        GemShopGuiFrame.transition(player, holder.getInventory());
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.25f);
    }

    private void renderInto(Player player, Inventory inv) {
        inv.clear(); // Leave unused slots pure AIR so room/NPC stay visible behind

        WardrobeStudioNudgeService nudge = manager.getStudioNudgeService();
        WardrobeStudioNudgeService.StudioSelection sel = nudge.getSelection(player);
        WardrobeRoom room = manager.getRoom();
        WardrobePresetManager presets = manager.getPresetManager();
        int tab = Math.max(0, Math.min(3, sel.tab));

        // ── Row 0: Minimal Top Tabs & Controls (Slots 4 & 5 stay AIR) ──
        inv.setItem(0, icon(Material.COMPASS, (tab == 0 ? "&#84E2CD&l● " : "&7") + "Angles",
                List.of("&7Select angle & modular panel,", "&7place cameras or auto-align."), tab == 0));

        inv.setItem(1, icon(Material.FEATHER, (tab == 1 ? "&#38BDF8&l● " : "&7") + "Transform",
                List.of("&7Adjacent [Value] [−] [+] controls", "&7for X, Y, Z, Yaw, Pitch & Width."), tab == 1));

        inv.setItem(2, icon(Material.STRING, (tab == 2 ? "&#C084FC&l● " : "&7") + "Copy/Paste",
                List.of("&7Copy panels or angles and paste", "&7exact, relative, or mirrored."), tab == 2));

        inv.setItem(3, icon(Material.PAPER, (tab == 3 ? "&#FBBF24&l● " : "&7") + "Presets",
                List.of("&7Save snapshots, safety backups,", "&7and 1-click restore."), tab == 3));

        boolean previewOn = sel.angle.equalsIgnoreCase(manager.getStudioWorldUiPreview(player));
        boolean nudging = nudge.isNudging(player);

        inv.setItem(6, icon(previewOn ? Material.ENDER_EYE : Material.ENDER_PEARL,
                previewOn ? "&#38BDF8&lPreview: ON" : "&7Preview: OFF",
                List.of("&7Angle: &f" + sel.angle.toUpperCase(Locale.ROOT), "&eClick to toggle live preview."), previewOn));

        inv.setItem(7, icon(nudging ? Material.REDSTONE_TORCH : Material.BLAZE_ROD,
                nudging ? "&#F87171&lExit Live Nudge" : "&#FBBF24&lLive Nudge (3D)",
                nudging
                        ? List.of("&7Currently in 3D Live Nudge.", "&cClick to restore hotbar.")
                        : List.of("&7Zero-GUI mode! Adjust with hotbar", "&7while looking right at the NPC."), nudging));

        inv.setItem(8, icon(Material.GRAY_DYE, "&cClose", List.of("&7Close Studio window."), false));

        switch (tab) {
            case 0 -> renderAnglesTab(inv, sel, room);
            case 1 -> renderTransformTab(inv, sel, room);
            case 2 -> renderCopyPasteTab(inv, player, sel, presets);
            case 3 -> renderPresetsTab(inv, sel, presets);
        }
    }

    private void renderAnglesTab(Inventory inv, WardrobeStudioNudgeService.StudioSelection sel, WardrobeRoom room) {
        String[] angles = WardrobeRoom.WORLD_UI_ANGLES;
        for (int i = 0; i < angles.length && i < 6; i++) {
            String key = angles[i];
            boolean active = key.equalsIgnoreCase(sel.angle);
            Location c = room.getCamera(key);
            inv.setItem(9 + i, icon(
                    active ? Material.CYAN_DYE : Material.LIGHT_GRAY_DYE,
                    (active ? "&#84E2CD&l✔ " : "&7") + key.toUpperCase(Locale.ROOT),
                    List.of(
                            c != null
                                    ? String.format(Locale.US, "&7Cam: &f%.1f, %.1f, %.1f", c.getX(), c.getY(), c.getZ())
                                    : "&cCamera not set",
                            active ? "&aActive angle" : "&eClick to select"
                    ),
                    active));
        }

        String[] conts = WardrobeRoom.getContainersForAngle(sel.angle);
        for (int i = 0; i < conts.length; i++) {
            String cont = conts[i];
            boolean active = cont.equalsIgnoreCase(sel.container);
            WardrobeRoom.WorldUiTransform t = room.getWorldUiTransform(sel.angle, cont);
            inv.setItem(18 + i, icon(
                    active ? Material.MAGENTA_DYE : Material.GRAY_DYE,
                    (active ? "&#C084FC&l✔ " : "&7") + formatContainerLabel(cont),
                    List.of(
                            String.format(Locale.US, "&7Pos: &f%.2f, %.2f, %.2f", t.x, t.y, t.z),
                            String.format(Locale.US, "&7Yaw: &f%.1f° &8| &7Pit: &f%.1f° &8| &7W: &f%.2f", t.yaw, t.pitch, t.width),
                            "&eLeft-Click: &7Select  &8|  &bRight-Click: &7Edit"
                    ),
                    active));
        }

        inv.setItem(27, icon(Material.ENDER_PEARL, "&#FBBF24&lSet Cam Here",
                List.of("&7Save " + sel.angle.toUpperCase() + " cam to your position."), false));
        inv.setItem(28, icon(Material.SPECTRAL_ARROW, "&#38BDF8&lTP To Camera",
                List.of("&7Teleport to " + sel.angle.toUpperCase() + " cam + preview."), false));
        inv.setItem(29, icon(Material.TARGET, "&#6EE7B7&lSnap Panel Here",
                List.of("&7Move active panel to your position."), false));
        inv.setItem(30, icon(Material.SHEARS, "&#F9A8D4&lFlip Yaw 180°",
                List.of("&7Rotate active panel yaw 180°."), false));
        inv.setItem(31, icon(Material.AMETHYST_SHARD, "&#86EFAC&lAuto Angle",
                List.of("&7Auto-align " + sel.angle.toUpperCase() + " panels.", "&8(Auto-backs up first)"), false));
        inv.setItem(32, icon(Material.NETHER_STAR, "&#FDE047&lAuto All 17",
                List.of("&7Auto-align all 17 panels.", "&8(Auto-backs up first)"), false));
    }

    private void renderTransformTab(Inventory inv, WardrobeStudioNudgeService.StudioSelection sel, WardrobeRoom room) {
        Location cam = room.getCamera(sel.angle);
        WardrobeRoom.WorldUiTransform ui = room.getWorldUiTransform(sel.angle, sel.container);

        // Center column (13, 22, 30..32) — surrounding slots 12, 14, 21, 23 stay pure AIR
        inv.setItem(13, icon(
                sel.editCamera ? Material.ORANGE_DYE : Material.LIGHT_BLUE_DYE,
                sel.editCamera ? "&#FBBF24&lTarget: CAMERA" : "&#C084FC&lTarget: WORLD UI",
                List.of(
                        "&7Angle: &f" + sel.angle.toUpperCase() + " &8(Right-Click next)",
                        "&eLeft-Click: &7Toggle UI <-> CAMERA"
                ),
                true));

        inv.setItem(22, icon(
                Material.NAME_TAG,
                "&#84E2CD&l" + sel.angle.toUpperCase() + " &8› &#C084FC" + formatContainerLabel(sel.container),
                List.of(
                        "&7Left-Click: &7Cycle Panel (TOP/LIST/DET/HINT)",
                        "&7Right-Click: &7Cycle Angle"
                ),
                false));

        inv.setItem(30, icon(Material.TARGET, "&#6EE7B7&lSnap Here",
                List.of("&7Move target to your position."), false));
        inv.setItem(31, icon(Material.SHEARS, "&#F9A8D4&lFlip 180°",
                List.of("&7Flip active yaw 180°."), false));
        inv.setItem(32, icon(Material.CLOCK, "&7Pit 0°",
                List.of("&7Reset active pitch to 0.0°."), false));

        // 6 axes with [Value] [−] [+] strictly side-by-side in the same row
        for (int i = 0; i < 6; i++) {
            String axis = AXES[i];
            int valSlot = TRANSFORM_SLOTS[i][0];
            int minSlot = TRANSFORM_SLOTS[i][1];
            int plsSlot = TRANSFORM_SLOTS[i][2];

            if (sel.editCamera && "width".equals(axis)) {
                inv.setItem(valSlot, icon(Material.SPECTRAL_ARROW, "&#38BDF8&lTP To Cam",
                        List.of("&7Teleport to " + sel.angle.toUpperCase() + " camera."), false));
                continue;
            }

            double val = switch (axis) {
                case "x" -> sel.editCamera ? (cam != null ? cam.getX() : 0) : ui.x;
                case "y" -> sel.editCamera ? (cam != null ? cam.getY() : 0) : ui.y;
                case "z" -> sel.editCamera ? (cam != null ? cam.getZ() : 0) : ui.z;
                case "yaw" -> sel.editCamera ? (cam != null ? cam.getYaw() : 0) : ui.yaw;
                case "pitch" -> sel.editCamera ? (cam != null ? cam.getPitch() : 0) : ui.pitch;
                default -> ui.width;
            };

            double f = FINE_STEPS[i];
            double c = COARSE_STEPS[i];
            String unit = ("yaw".equals(axis) || "pitch".equals(axis)) ? "°" : "";

            inv.setItem(valSlot, icon(Material.PAPER,
                    "&#84E2CD&l" + AXIS_NAMES[i] + ": &f" + String.format(Locale.US, "%.2f", val) + unit,
                    List.of("&7Adjacent: &c[−] &7and &a[+] &7right beside."), false));

            inv.setItem(minSlot, icon(Material.RED_DYE,
                    "&c&l− " + AXIS_NAMES[i],
                    List.of("&eClick: &c−" + f + unit, "&6Shift: &4−" + c + unit), false));

            inv.setItem(plsSlot, icon(Material.LIME_DYE,
                    "&a&l+ " + AXIS_NAMES[i],
                    List.of("&eClick: &a+" + f + unit, "&6Shift: &2+" + c + unit), false));
        }
    }

    private void renderCopyPasteTab(Inventory inv, Player player, WardrobeStudioNudgeService.StudioSelection sel,
                                    WardrobePresetManager presets) {
        WardrobePresetManager.PanelClip pClip = presets.getPanelClip(player);
        WardrobePresetManager.AngleClip aClip = presets.getAngleClip(player);

        inv.setItem(9, icon(Material.STRING, "&#38BDF8&lCopy Panel",
                List.of("&7Copy " + sel.angle.toUpperCase() + " › " + sel.container.toUpperCase()), false));
        inv.setItem(10, icon(Material.BOOK, "&#C084FC&lCopy Angle",
                List.of("&7Copy all panels of " + sel.angle.toUpperCase()), false));

        List<String> info = new ArrayList<>();
        info.add(pClip != null ? "&7Panel: &f" + pClip.sourceAngle + "›" + pClip.sourceContainer : "&7Panel: &8Empty");
        info.add(aClip != null ? "&7Angle: &f" + aClip.sourceAngle + " (" + aClip.panels.size() + ")" : "&7Angle: &8Empty");
        inv.setItem(11, icon(Material.PAPER, "&#84E2CD&lClipboard", info, false));

        inv.setItem(13, icon(pClip != null ? Material.LIME_DYE : Material.GRAY_DYE, "&#6EE7B7&lPaste Exact",
                pClip == null ? List.of("&cCopy a panel first") : List.of("&7Exact X/Y/Z/Yaw/Pitch/Width."), pClip != null));
        inv.setItem(14, icon(pClip != null ? Material.LIGHT_BLUE_DYE : Material.GRAY_DYE, "&#38BDF8&lPaste Relative",
                pClip == null ? List.of("&cCopy a panel first") : List.of("&7Relative to " + sel.angle.toUpperCase() + " cam."), pClip != null));
        inv.setItem(15, icon(pClip != null ? Material.PINK_DYE : Material.GRAY_DYE, "&#F9A8D4&lMirror L↔R",
                pClip == null ? List.of("&cCopy a panel first") : List.of("&7Mirror across center onto " + sel.container.toUpperCase()), pClip != null));
        inv.setItem(16, icon(aClip != null ? Material.YELLOW_DYE : Material.GRAY_DYE, "&#FBBF24&lPaste Angle",
                aClip == null ? List.of("&cCopy an angle first") : List.of("&7Apply angle layout onto " + sel.angle.toUpperCase()), aClip != null));
        inv.setItem(17, icon(aClip != null ? Material.ORANGE_DYE : Material.GRAY_DYE, "&#FDE047&lClone All 5 Slots",
                aClip == null ? List.of("&cCopy an angle first") : List.of("&7Clone across head..teleport."), aClip != null));

        String[] angles = WardrobeRoom.WORLD_UI_ANGLES;
        for (int i = 0; i < angles.length && i < 6; i++) {
            String key = angles[i];
            boolean active = key.equalsIgnoreCase(sel.angle);
            inv.setItem(18 + i, icon(active ? Material.CYAN_DYE : Material.LIGHT_GRAY_DYE,
                    (active ? "&#84E2CD&l✔ " : "&7") + key.toUpperCase(), List.of("&7Target angle."), active));
        }

        String[] conts = WardrobeRoom.getContainersForAngle(sel.angle);
        for (int i = 0; i < conts.length; i++) {
            String c = conts[i];
            boolean active = c.equalsIgnoreCase(sel.container);
            inv.setItem(27 + i, icon(active ? Material.MAGENTA_DYE : Material.GRAY_DYE,
                    (active ? "&#C084FC&l✔ " : "&7") + formatContainerLabel(c), List.of("&7Target panel."), active));
        }
    }

    private void renderPresetsTab(Inventory inv, WardrobeStudioNudgeService.StudioSelection sel, WardrobePresetManager presets) {
        inv.setItem(9, icon(Material.LIME_DYE, "&#6EE7B7&l+ Save Preset",
                List.of("&7Save all 6 cams & 17 panels."), false));
        inv.setItem(10, icon(Material.PURPLE_DYE, "&#C084FC&l+ Safety Backup",
                List.of("&7Quick backup snapshot.", "&8Custom: /wardrobe studio presetsave <name>"), false));

        List<WardrobePresetManager.PresetInfo> all = presets.listPresets();
        int perPage = 18;
        int maxPage = Math.max(0, (all.size() - 1) / perPage);
        sel.presetPage = Math.max(0, Math.min(sel.presetPage, maxPage));

        if (sel.presetPage > 0) {
            inv.setItem(16, icon(Material.ARROW, "&e← Prev", List.of("&7Page " + sel.presetPage), false));
        }
        if (sel.presetPage < maxPage) {
            inv.setItem(17, icon(Material.ARROW, "&eNext →", List.of("&7Page " + (sel.presetPage + 2)), false));
        }

        int start = sel.presetPage * perPage;
        for (int i = 0; i < perPage; i++) {
            int idx = start + i;
            if (idx >= all.size()) break;
            WardrobePresetManager.PresetInfo info = all.get(idx);
            String badge = info.autoBackup ? "&8[AUTO] " : "&#FBBF24[PRESET] ";
            inv.setItem(18 + i, icon(
                    info.autoBackup ? Material.GRAY_DYE : Material.PAPER,
                    badge + "&#FFFFFF" + info.displayName,
                    List.of(
                            "&7" + info.formattedTime() + " &8(" + info.createdBy + ")",
                            "&b" + info.cameraCount + " cams &8| &d" + info.uiCount + " panels",
                            "&aClick: &7Restore  &8|  &cShift+R: &7Delete"
                    ),
                    !info.autoBackup));
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof StudioHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() != top) return;

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= GUI_SIZE) return;

        ItemStack clicked = top.getItem(slot);
        if (clicked == null || clicked.getType().isAir()) return;

        WardrobeStudioNudgeService nudge = manager.getStudioNudgeService();
        WardrobeStudioNudgeService.StudioSelection sel = nudge.getSelection(player);
        WardrobeRoom room = manager.getRoom();
        WardrobePresetManager presets = manager.getPresetManager();
        ClickType click = event.getClick();
        boolean right = click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT;
        boolean shift = click.isShiftClick();

        // Row 0 globals
        if (slot == 0) { sel.tab = 0; clickSound(player); GemShopGuiFrame.refreshInPlace(player, holder, holder::render); return; }
        if (slot == 1) { sel.tab = 1; clickSound(player); GemShopGuiFrame.refreshInPlace(player, holder, holder::render); return; }
        if (slot == 2) { sel.tab = 2; clickSound(player); GemShopGuiFrame.refreshInPlace(player, holder, holder::render); return; }
        if (slot == 3) { sel.tab = 3; clickSound(player); GemShopGuiFrame.refreshInPlace(player, holder, holder::render); return; }
        if (slot == 6) {
            boolean currentlyOn = sel.angle.equalsIgnoreCase(manager.getStudioWorldUiPreview(player));
            manager.setStudioWorldUiPreview(player, currentlyOn ? "off" : sel.angle);
            clickSound(player);
            GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
            return;
        }
        if (slot == 7) {
            player.closeInventory();
            if (nudge.isNudging(player)) {
                nudge.stopNudge(player, false);
            } else {
                nudge.startNudge(player);
            }
            return;
        }
        if (slot == 8) {
            player.closeInventory();
            return;
        }

        switch (sel.tab) {
            case 0 -> handleAnglesTabClick(player, holder, slot, right, sel, room, presets, nudge);
            case 1 -> handleTransformTabClick(player, holder, slot, right, shift, sel, room, nudge);
            case 2 -> handleCopyPasteTabClick(player, holder, slot, sel, room, presets, nudge);
            case 3 -> handlePresetsTabClick(player, holder, slot, shift && right, sel, room, presets);
        }
    }

    private void handleAnglesTabClick(Player player, StudioHolder holder, int slot, boolean right,
                                      WardrobeStudioNudgeService.StudioSelection sel, WardrobeRoom room,
                                      WardrobePresetManager presets, WardrobeStudioNudgeService nudge) {
        String[] angles = WardrobeRoom.WORLD_UI_ANGLES;
        if (slot >= 9 && slot < 9 + Math.min(6, angles.length)) {
            sel.angle = angles[slot - 9];
            sel.container = WardrobeRoom.normalizeContainerForAngle(sel.angle, sel.container);
            if (manager.getStudioWorldUiPreview(player) != null) {
                manager.setStudioWorldUiPreview(player, sel.angle);
            }
            nudge.refreshHotbarLabels(player);
            clickSound(player);
            GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
            return;
        }

        String[] conts = WardrobeRoom.getContainersForAngle(sel.angle);
        if (slot >= 18 && slot < 18 + conts.length) {
            sel.container = conts[slot - 18];
            if (right) sel.tab = 1;
            nudge.refreshHotbarLabels(player);
            clickSound(player);
            GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
            return;
        }

        switch (slot) {
            case 27 -> {
                room.saveCamera(sel.angle, player.getLocation());
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
            }
            case 28 -> {
                Location cam = room.getCamera(sel.angle);
                if (cam != null) {
                    player.closeInventory();
                    player.teleport(cam);
                    manager.setStudioWorldUiPreview(player, sel.angle);
                    return;
                }
            }
            case 29 -> snapToPlayer(player, sel, room);
            case 30 -> {
                room.flipWorldUiYaw(sel.angle, sel.container);
                player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.4f);
            }
            case 31 -> {
                presets.autoBackup(room, "before_auto_" + sel.angle, player);
                room.autoSetupAngle(sel.angle, true);
                manager.setStudioWorldUiPreview(player, sel.angle);
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
            }
            case 32 -> {
                presets.autoBackup(room, "before_auto_all", player);
                room.autoSetupAll();
                manager.setStudioWorldUiPreview(player, sel.angle);
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f);
            }
        }
        GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
    }

    private void handleTransformTabClick(Player player, StudioHolder holder, int slot, boolean right, boolean shift,
                                         WardrobeStudioNudgeService.StudioSelection sel, WardrobeRoom room,
                                         WardrobeStudioNudgeService nudge) {
        if (slot == 13) {
            if (right) {
                WardrobeStudioNudgeService.cycleAngle(sel, 1);
                if (manager.getStudioWorldUiPreview(player) != null) {
                    manager.setStudioWorldUiPreview(player, sel.angle);
                }
            } else {
                sel.editCamera = !sel.editCamera;
            }
            nudge.refreshHotbarLabels(player);
            clickSound(player);
        } else if (slot == 22) {
            if (right) {
                WardrobeStudioNudgeService.cycleAngle(sel, 1);
                if (manager.getStudioWorldUiPreview(player) != null) {
                    manager.setStudioWorldUiPreview(player, sel.angle);
                }
            } else {
                WardrobeStudioNudgeService.cycleContainer(sel, 1);
            }
            nudge.refreshHotbarLabels(player);
            clickSound(player);
        } else if (slot == 30) {
            snapToPlayer(player, sel, room);
        } else if (slot == 31) {
            if (sel.editCamera) {
                nudge.applyAxisDelta(player, sel, "yaw", 180.0);
            } else {
                room.flipWorldUiYaw(sel.angle, sel.container);
                player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.4f);
            }
        } else if (slot == 32) {
            if (sel.editCamera) {
                Location cam = room.getCamera(sel.angle);
                if (cam != null) {
                    cam.setPitch(0.0f);
                    room.saveCamera(sel.angle, cam);
                }
            } else {
                var ui = room.getWorldUiTransform(sel.angle, sel.container);
                ui.pitch = 0.0f;
                room.saveWorldUiTransform(sel.angle, sel.container, ui, false, true);
            }
            clickSound(player);
        } else {
            for (int i = 0; i < 6; i++) {
                String axis = AXES[i];
                double step = shift ? COARSE_STEPS[i] : FINE_STEPS[i];
                if (slot == TRANSFORM_SLOTS[i][1]) {
                    nudge.applyAxisDelta(player, sel, axis, -step);
                    break;
                } else if (slot == TRANSFORM_SLOTS[i][2]) {
                    nudge.applyAxisDelta(player, sel, axis, step);
                    break;
                } else if (slot == TRANSFORM_SLOTS[i][0]) {
                    if (sel.editCamera && "width".equals(axis)) {
                        Location cam = room.getCamera(sel.angle);
                        if (cam != null) {
                            player.closeInventory();
                            player.teleport(cam);
                            manager.setStudioWorldUiPreview(player, sel.angle);
                            return;
                        }
                    } else {
                        nudge.applyAxisDelta(player, sel, axis, right ? step : -step);
                    }
                    break;
                }
            }
        }
        GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
    }

    private void handleCopyPasteTabClick(Player player, StudioHolder holder, int slot,
                                         WardrobeStudioNudgeService.StudioSelection sel, WardrobeRoom room,
                                         WardrobePresetManager presets, WardrobeStudioNudgeService nudge) {
        switch (slot) {
            case 9 -> {
                presets.copyPanel(room, player, sel.angle, sel.container);
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.4f);
            }
            case 10 -> {
                presets.copyAngle(room, player, sel.angle);
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.2f);
            }
            case 13 -> {
                if (presets.pastePanelExact(room, player, sel.angle, sel.container)) {
                    manager.setStudioWorldUiPreview(player, sel.angle);
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                }
            }
            case 14 -> {
                if (presets.pastePanelRelative(room, player, sel.angle, sel.container, false)) {
                    manager.setStudioWorldUiPreview(player, sel.angle);
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                }
            }
            case 15 -> {
                if (presets.pastePanelRelative(room, player, sel.angle, sel.container, true)) {
                    manager.setStudioWorldUiPreview(player, sel.angle);
                    player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.3f);
                }
            }
            case 16 -> {
                if (presets.pasteAngleRelative(room, player, sel.angle)) {
                    manager.setStudioWorldUiPreview(player, sel.angle);
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
                }
            }
            case 17 -> {
                int cnt = presets.pasteAngleToAllSlots(room, player);
                if (cnt > 0) {
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f);
                    DCMessage.sendWardrobe(player, "Cloned layout across " + cnt + " slot panels (safety backup saved first).");
                }
            }
            default -> {
                String[] angles = WardrobeRoom.WORLD_UI_ANGLES;
                if (slot >= 18 && slot < 18 + Math.min(6, angles.length)) {
                    sel.angle = angles[slot - 18];
                    sel.container = WardrobeRoom.normalizeContainerForAngle(sel.angle, sel.container);
                    if (manager.getStudioWorldUiPreview(player) != null) {
                        manager.setStudioWorldUiPreview(player, sel.angle);
                    }
                    nudge.refreshHotbarLabels(player);
                    clickSound(player);
                }
                String[] conts = WardrobeRoom.getContainersForAngle(sel.angle);
                if (slot >= 27 && slot < 27 + conts.length) {
                    sel.container = conts[slot - 27];
                    nudge.refreshHotbarLabels(player);
                    clickSound(player);
                }
            }
        }
        GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
    }

    private void handlePresetsTabClick(Player player, StudioHolder holder, int slot, boolean shiftRight,
                                       WardrobeStudioNudgeService.StudioSelection sel, WardrobeRoom room,
                                       WardrobePresetManager presets) {
        if (slot == 9) {
            String id = presets.savePreset(room, null, player, false);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
            DCMessage.sendWardrobe(player, "Saved Preset: &#FFFFFF" + id);
            GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
            return;
        }
        if (slot == 10) {
            String id = presets.autoBackup(room, "manual_backup", player);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
            DCMessage.sendWardrobe(player, "Created safety backup: &#FFFFFF" + id);
            GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
            return;
        }
        if (slot == 16 && sel.presetPage > 0) {
            sel.presetPage--;
            clickSound(player);
            GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
            return;
        }
        if (slot == 17) {
            sel.presetPage++;
            clickSound(player);
            GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
            return;
        }

        if (slot >= 18 && slot < 36) {
            List<WardrobePresetManager.PresetInfo> all = presets.listPresets();
            int idx = (sel.presetPage * 18) + (slot - 18);
            if (idx >= all.size()) return;
            WardrobePresetManager.PresetInfo info = all.get(idx);
            if (shiftRight) {
                presets.deletePreset(info.id);
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.6f, 1.2f);
                DCMessage.sendWardrobe(player, "Deleted preset: &#FFFFFF" + info.displayName);
            } else {
                if (presets.restorePreset(room, info.id, player)) {
                    manager.setStudioWorldUiPreview(player, sel.angle);
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.35f);
                    DCMessage.sendWardrobe(player, "Restored layout preset &#FFFFFF" + info.displayName + " &#FBCFE8(auto-backup saved first).");
                }
            }
            GemShopGuiFrame.refreshInPlace(player, holder, holder::render);
        }
    }

    private void snapToPlayer(Player player, WardrobeStudioNudgeService.StudioSelection sel, WardrobeRoom room) {
        Location pLoc = player.getLocation();
        if (sel.editCamera) {
            room.saveCamera(sel.angle, pLoc);
        } else {
            var ui = room.getWorldUiTransform(sel.angle, sel.container);
            ui.world = pLoc.getWorld() != null ? pLoc.getWorld().getName() : ui.world;
            ui.x = pLoc.getX();
            ui.y = pLoc.getY();
            ui.z = pLoc.getZ();
            ui.yaw = pLoc.getYaw();
            ui.pitch = pLoc.getPitch();
            room.saveWorldUiTransform(sel.angle, sel.container, ui, true);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
    }

    private static ItemStack icon(Material mat, String name, List<String> lore, boolean glint) {
        return GemShopGuiFrame.createSimpleItem(mat, name, lore, glint);
    }

    private static void clickSound(Player player) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.2f);
    }

    private static String formatContainerLabel(String cont) {
        return switch (cont.toLowerCase(Locale.ROOT)) {
            case "top" -> "TOP BAR";
            case "list" -> "LIST PANEL";
            case "det" -> "DETAIL PANEL";
            case "hint" -> "HINT BAR";
            default -> cont.toUpperCase(Locale.ROOT);
        };
    }
}
