package dc.dccosmetics.wardrobe.command;

import dc.dccosmetics.wardrobe.WardrobeManager;
import dc.dccosmetics.wardrobe.WardrobeRoom;
import dc.dcessentials.core.util.DCMessage;
import dc.dccosmetics.wardrobe.WardrobeSession;
import dc.dccosmetics.wardrobe.hud.HudConfig;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /wardrobe studio — Interactive Studio configuration.
 *
 * In V2 (UltimateUI):
 *   Allows configuring camera angles (XYZ, yaw, pitch) per category (overview, head, chest, boots, teleport).
 *   Features:
 *     - Select category camera: [OVERVIEW] [HEAD] [CHEST] [BOOTS] [TELEPORT]
 *     - Set camera to current player location: [📌 SET TO MY POSITION]
 *     - Live preview camera: [👁 PREVIEW VIEWPOINT]
 *     - Fine-tuning sliders: X, Y, Z, Yaw, Pitch
 *     - Save & Reload from wardrobe.yml
 *
 * In V1 (Legacy 3D HUD):
 *   Allows tuning 3D TextDisplay hologram offsets (scale, forward, right, y).
 */
public class WardrobeStudioCommand {

    private static final double STEP_OFFSET = 0.05;
    private static final double STEP_SCALE  = 0.01;

    // Per-player state for V1
    private final Map<UUID, String> selectedAngle = new HashMap<>();
    private final Map<UUID, String> selectedPanel = new HashMap<>();

    // Per-player state for V2
    private final Map<UUID, String> selectedCategory = new HashMap<>();
    private final Map<UUID, String> selectedContainer = new HashMap<>();
    private final Map<UUID, Location> previewReturnLocations = new HashMap<>();

    private final WardrobeManager manager;

    public WardrobeStudioCommand(WardrobeManager manager) {
        this.manager = manager;
    }

    // ─────────────────────────────────────────────────────────────
    //  ENTRY
    // ─────────────────────────────────────────────────────────────

    public boolean handle(Player player, String[] args) {
        if (manager.getWardrobeVersion() == 2) {
            return handleV2(player, args);
        } else {
            return handleV1(player, args);
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  V2: CAMERA STUDIO
    // ─────────────────────────────────────────────────────────────

    private boolean handleV2(Player player, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase() : "gui";

        switch (sub) {
            case "gui":
            case "menu":
            case "show":
                manager.getStudioGUI().open(player);
                break;

            case "chatpanel":
                sendCameraPanel(player);
                break;

            case "nudge":
                if (manager.getStudioNudgeService().isNudging(player)) {
                    manager.getStudioNudgeService().stopNudge(player, false);
                } else {
                    manager.getStudioNudgeService().startNudge(player);
                }
                break;

            case "presetsave": {
                String name = args.length >= 3 ? String.join("_", Arrays.copyOfRange(args, 2, args.length)) : null;
                String id = manager.getPresetManager().savePreset(manager.getRoom(), name, player, false);
                if (id != null) {
                    DCMessage.sendWardrobe(player, "Saved Wardrobe Studio preset: &#FFFFFF" + id);
                } else {
                    DCMessage.sendError(player, "Failed to save preset.");
                }
                break;
            }

            case "presetload": {
                if (args.length < 3) {
                    DCMessage.sendHelp(player, "Usage: /wardrobe studio presetload <preset_id>");
                    return true;
                }
                if (manager.getPresetManager().restorePreset(manager.getRoom(), args[2], player)) {
                    DCMessage.sendWardrobe(player, "Restored preset &#FFFFFF" + args[2] + " &#FBCFE8(safety auto-backup created first).");
                } else {
                    DCMessage.sendError(player, "Preset '" + args[2] + "' not found.");
                }
                break;
            }

            case "presetdel": {
                if (args.length < 3) {
                    DCMessage.sendHelp(player, "Usage: /wardrobe studio presetdel <preset_id>");
                    return true;
                }
                if (manager.getPresetManager().deletePreset(args[2])) {
                    DCMessage.sendWardrobe(player, "Deleted preset &#FFFFFF" + args[2] + ".");
                } else {
                    DCMessage.sendError(player, "Preset '" + args[2] + "' not found.");
                }
                break;
            }

            case "copy": {
                String mode = args.length >= 3 ? args[2].toLowerCase() : "panel";
                String cat = getSelectedCategory(player);
                String cont = getSelectedContainer(player, cat);
                if ("angle".equals(mode)) {
                    manager.getPresetManager().copyAngle(manager.getRoom(), player, cat);
                    DCMessage.sendWardrobe(player, "Copied whole angle &#FFFFFF" + cat.toUpperCase() + " &#FBCFE8to Studio clipboard.");
                } else {
                    manager.getPresetManager().copyPanel(manager.getRoom(), player, cat, cont);
                    DCMessage.sendWardrobe(player, "Copied panel &#FFFFFF" + WardrobeRoom.getModularWorldUiId(cat, cont) + " &#FBCFE8to Studio clipboard.");
                }
                break;
            }

            case "paste": {
                String mode = args.length >= 3 ? args[2].toLowerCase() : "rel";
                String cat = getSelectedCategory(player);
                String cont = getSelectedContainer(player, cat);
                boolean ok = false;
                switch (mode) {
                    case "exact" -> ok = manager.getPresetManager().pastePanelExact(manager.getRoom(), player, cat, cont);
                    case "mirror" -> ok = manager.getPresetManager().pastePanelRelative(manager.getRoom(), player, cat, cont, true);
                    case "angle" -> ok = manager.getPresetManager().pasteAngleRelative(manager.getRoom(), player, cat);
                    case "all" -> {
                        int n = manager.getPresetManager().pasteAngleToAllSlots(manager.getRoom(), player);
                        ok = n > 0;
                        if (ok) DCMessage.sendWardrobe(player, "Cloned angle layout to &#FFFFFF" + n + " &#FBCFE8slot panels (safety backup created).");
                    }
                    default -> ok = manager.getPresetManager().pastePanelRelative(manager.getRoom(), player, cat, cont, false);
                }
                if (!ok) {
                    DCMessage.sendError(player, "Clipboard empty for mode '" + mode + "'. Run /wardrobe studio copy [panel|angle] first.");
                } else if (!"all".equals(mode)) {
                    DCMessage.sendWardrobe(player, "Pasted (" + mode + ") onto &#FFFFFF" + cat.toUpperCase() + " › " + cont.toUpperCase() + ".");
                }
                break;
            }

            case "cam":
            case "category": {
                if (args.length < 3) {
                    DCMessage.sendHelp(player, "Usage: /wardrobe studio cam <category>");
                    return true;
                }
                String normCat = WardrobeRoom.normalizeAngleKey(args[2]);
                setSelectedState(player, normCat, null);
                if (manager.getStudioWorldUiPreview(player) != null) {
                    manager.setStudioWorldUiPreview(player, normCat);
                }
                manager.getStudioNudgeService().sendActionBar(player);
                DCMessage.sendWardrobe(player, "Selected angle &#FFFFFF" + normCat.toUpperCase() + " &8(› " + getSelectedContainer(player, normCat).toUpperCase() + ")");
                break;
            }

            case "uicont":
            case "container": {
                String selCat = getSelectedCategory(player);
                if (args.length < 3) {
                    DCMessage.sendHelp(player, "Usage: /wardrobe studio uicont <" + String.join("|", WardrobeRoom.getContainersForAngle(selCat)) + ">");
                    return true;
                }
                String normCont = WardrobeRoom.normalizeContainerForAngle(selCat, args[2]);
                selectedContainer.put(player.getUniqueId(), normCont);
                sendCameraPanel(player);
                break;
            }

            case "autosetup": {
                String target = args.length >= 3 ? args[2].toLowerCase() : getSelectedCategory(player);
                if ("all".equals(target)) {
                    manager.getPresetManager().autoBackup(manager.getRoom(), "before_auto_all", player);
                    manager.getRoom().autoSetupAll();
                    String activePrev = manager.getStudioWorldUiPreview(player);
                    if (activePrev != null) {
                        manager.setStudioWorldUiPreview(player, activePrev);
                    }
                    DCMessage.sendWardrobe(player, "Auto-computed all 17 modular World UIs (safety backup saved first).");
                } else {
                    String targetCat = WardrobeRoom.normalizeAngleKey(target);
                    manager.getPresetManager().autoBackup(manager.getRoom(), "before_auto_" + targetCat, player);
                    setSelectedState(player, targetCat, null);
                    manager.getRoom().autoSetupAngle(targetCat, true);
                    if (manager.getStudioWorldUiPreview(player) != null) {
                        manager.setStudioWorldUiPreview(player, targetCat);
                    }
                    DCMessage.sendWardrobe(player, "Auto-aligned modular World UIs for " + targetCat.toUpperCase() + ".");
                }
                break;
            }

            case "setcam": {
                String rawCat = args.length >= 3 ? args[2] : selectedCategory.get(player.getUniqueId());
                if (rawCat == null) {
                    DCMessage.sendHelp(player, "Usage: /wardrobe studio setcam <category>");
                    return true;
                }
                String targetCat = dc.dccosmetics.wardrobe.WardrobeRoom.normalizeAngleKey(rawCat);
                manager.getRoom().saveCamera(targetCat, player.getLocation());
                selectedCategory.put(player.getUniqueId(), targetCat);
                DCMessage.sendWardrobe(player, "Camera for " + targetCat.toUpperCase() + " saved to current position!");
                sendCameraPanel(player);
                break;
            }

            case "preview": {
                String rawCat = args.length >= 3 ? args[2] : selectedCategory.get(player.getUniqueId());
                if (rawCat == null) {
                    DCMessage.sendError(player, "Select a category camera to preview first.");
                    return true;
                }
                String prevCat = dc.dccosmetics.wardrobe.WardrobeRoom.normalizeAngleKey(rawCat);
                Location cam = manager.getRoom().getCamera(prevCat);
                if (cam == null) {
                    DCMessage.sendError(player, "Camera for " + prevCat + " not found!");
                    return true;
                }
                previewReturnLocations.put(player.getUniqueId(), player.getLocation());
                player.teleport(cam);
                manager.setStudioWorldUiPreview(player, prevCat);
                DCMessage.sendWardrobe(player, "Previewing " + prevCat.toUpperCase() + " camera & World UI.");
                ComponentBuilder exitCb = new ComponentBuilder("  ");
                TextComponent exitBtn = new TextComponent("§c§l[ CLICK TO EXIT PREVIEW ]");
                exitBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wardrobe studio exitpreview"));
                exitCb.append(exitBtn);
                player.spigot().sendMessage(exitCb.create());
                break;
            }

            case "exitpreview": {
                Location ret = previewReturnLocations.remove(player.getUniqueId());
                manager.setStudioWorldUiPreview(player, "off");
                if (ret != null) {
                    player.teleport(ret);
                    DCMessage.sendWardrobe(player, "Returned from camera & World UI preview.");
                } else {
                    DCMessage.sendWarning(player, "Turned off World UI preview.");
                }
                sendCameraPanel(player);
                break;
            }

            case "setui": {
                String rawCat = args.length >= 3 ? args[2] : getSelectedCategory(player);
                String targetCat = WardrobeRoom.normalizeAngleKey(rawCat);
                String cont = args.length >= 4
                        ? WardrobeRoom.normalizeContainerForAngle(targetCat, args[3])
                        : getSelectedContainer(player, targetCat);
                selectedCategory.put(player.getUniqueId(), targetCat);
                selectedContainer.put(player.getUniqueId(), cont);
                var ui = manager.getRoom().getWorldUiTransform(targetCat, cont);
                Location pLoc = player.getLocation();
                ui.world = pLoc.getWorld() != null ? pLoc.getWorld().getName() : ui.world;
                ui.x = pLoc.getX();
                ui.y = pLoc.getY();
                ui.z = pLoc.getZ();
                ui.yaw = pLoc.getYaw();
                ui.pitch = pLoc.getPitch();
                manager.getRoom().saveWorldUiTransform(targetCat, cont, ui, true);
                DCMessage.sendWardrobe(player, "Moved World UI " + WardrobeRoom.getModularWorldUiId(targetCat, cont) + " to your position.");
                sendCameraPanel(player);
                break;
            }

            case "uicenter": {
                String rawCat = args.length >= 3 ? args[2] : getSelectedCategory(player);
                String targetCat = WardrobeRoom.normalizeAngleKey(rawCat);
                selectedCategory.put(player.getUniqueId(), targetCat);
                selectedContainer.put(player.getUniqueId(), WardrobeRoom.normalizeContainerForAngle(
                        targetCat, selectedContainer.get(player.getUniqueId())));
                manager.getRoom().autoSetupAngle(targetCat, true);
                if (manager.getStudioWorldUiPreview(player) != null) {
                    manager.setStudioWorldUiPreview(player, targetCat);
                }
                DCMessage.sendWardrobe(player, "Auto-aligned modular World UIs for " + targetCat.toUpperCase() + " around NPC facing camera.");
                sendCameraPanel(player);
                break;
            }

            case "uiflip": {
                String rawCat = args.length >= 3 ? args[2] : getSelectedCategory(player);
                String targetCat = WardrobeRoom.normalizeAngleKey(rawCat);
                String cont = args.length >= 4
                        ? WardrobeRoom.normalizeContainerForAngle(targetCat, args[3])
                        : getSelectedContainer(player, targetCat);
                selectedCategory.put(player.getUniqueId(), targetCat);
                selectedContainer.put(player.getUniqueId(), cont);
                manager.getRoom().flipWorldUiYaw(targetCat, cont);
                DCMessage.sendWardrobe(player, "Flipped World UI " + WardrobeRoom.getModularWorldUiId(targetCat, cont) + " facing yaw by 180°.");
                sendCameraPanel(player);
                break;
            }

            case "uipreview": {
                String argCat = args.length >= 3 ? args[2].toLowerCase() : null;
                String selCat = getSelectedCategory(player);
                if ("off".equals(argCat)) {
                    manager.setStudioWorldUiPreview(player, "off");
                    DCMessage.sendWardrobe(player, "World UI studio preview disabled.");
                } else {
                    String chosen = (argCat != null) ? WardrobeRoom.normalizeAngleKey(argCat) : selCat;
                    String current = manager.getStudioWorldUiPreview(player);
                    if (argCat == null && chosen.equalsIgnoreCase(current)) {
                        manager.setStudioWorldUiPreview(player, "off");
                        DCMessage.sendWardrobe(player, "World UI studio preview disabled.");
                    } else {
                        selectedCategory.put(player.getUniqueId(), chosen);
                        selectedContainer.put(player.getUniqueId(), WardrobeRoom.normalizeContainerForAngle(
                                chosen, selectedContainer.get(player.getUniqueId())));
                        manager.setStudioWorldUiPreview(player, chosen);
                        DCMessage.sendWardrobe(player, "Showing live modular World UIs for " + chosen.toUpperCase() + ".");
                    }
                }
                sendCameraPanel(player);
                break;
            }

            case "uiset": {
                if (args.length < 4) {
                    DCMessage.sendHelp(player, "Usage: /wardrobe studio uiset <uix|uiy|uiz|uiyaw|uipitch|uiwidth> <value>");
                    return true;
                }
                handleUiSetV2(player, args[2].toLowerCase(), args[3]);
                break;
            }

            case "uisave": {
                String selCat = selectedCategory.getOrDefault(player.getUniqueId(), "overview");
                manager.getRoom().reloadUltimateUiWorldUis(selCat);
                DCMessage.sendWardrobe(player, "Reloaded placed World UIs.");
                break;
            }

            case "set":
                // /wardrobe studio set <param> <value>
                if (args.length < 4) {
                    DCMessage.sendHelp(player, "Usage: /wardrobe studio set <param> <value>");
                    return true;
                }
                handleSetV2(player, args[2].toLowerCase(), args[3]);
                break;

            case "save":
                DCMessage.sendWardrobe(player, "Saved cameras & World UI coordinates.");
                break;

            case "reload":
                manager.getRoom().load();
                manager.getRoom().reloadUltimateUiWorldUis(selectedCategory.getOrDefault(player.getUniqueId(), "overview"));
                DCMessage.sendWardrobe(player, "Reloaded cameras & World UIs.");
                sendCameraPanel(player);
                break;

            default:
                manager.getStudioGUI().open(player);
                break;
        }
        return true;
    }

    private void setSelectedState(Player player, String cat, String cont) {
        var sel = manager.getStudioNudgeService().getSelection(player);
        if (cat != null) sel.angle = WardrobeRoom.normalizeAngleKey(cat);
        if (cont != null) sel.container = WardrobeRoom.normalizeContainerForAngle(sel.angle, cont);
        else sel.container = WardrobeRoom.normalizeContainerForAngle(sel.angle, sel.container);
        selectedCategory.put(player.getUniqueId(), sel.angle);
        selectedContainer.put(player.getUniqueId(), sel.container);
        manager.getStudioNudgeService().refreshHotbarLabels(player);
    }

    private String getSelectedCategory(Player player) {
        var sel = manager.getStudioNudgeService().getSelection(player);
        selectedCategory.put(player.getUniqueId(), sel.angle);
        return sel.angle;
    }

    private String getSelectedContainer(Player player, String cat) {
        var sel = manager.getStudioNudgeService().getSelection(player);
        sel.angle = WardrobeRoom.normalizeAngleKey(cat);
        sel.container = WardrobeRoom.normalizeContainerForAngle(sel.angle, sel.container);
        selectedContainer.put(player.getUniqueId(), sel.container);
        return sel.container;
    }

    private void handleUiSetV2(Player player, String param, String rawValue) {
        String cat = getSelectedCategory(player);
        String cont = getSelectedContainer(player, cat);
        var ui = manager.getRoom().getWorldUiTransform(cat, cont);
        try {
            double v = Double.parseDouble(rawValue);
            switch (param) {
                case "uix":
                case "x":       ui.x = round(v); break;
                case "uiy":
                case "y":       ui.y = round(v); break;
                case "uiz":
                case "z":       ui.z = round(v); break;
                case "uiyaw":
                case "yaw":     ui.yaw = (float) round(v); break;
                case "uipitch":
                case "pitch":   ui.pitch = (float) clamp(round(v), -89.0, 89.0); break;
                case "uiwidth":
                case "width":   ui.width = clamp(round(v), 0.5, 12.0); break;
                default:
                    DCMessage.sendError(player, "Unknown UI param. Use: uix, uiy, uiz, uiyaw, uipitch, uiwidth");
                    return;
            }
            if (manager.getStudioWorldUiPreview(player) == null) {
                manager.setStudioWorldUiPreview(player, cat);
            }
            manager.getRoom().saveWorldUiTransform(cat, cont, ui, true);
        } catch (NumberFormatException e) {
            DCMessage.sendError(player, "Invalid number: " + rawValue);
            return;
        }
        sendCameraPanel(player);
    }

    private void handleSetV2(Player player, String param, String rawValue) {
        String cat = selectedCategory.get(player.getUniqueId());
        if (cat == null) {
            player.sendMessage("§cSelect a category camera first.");
            return;
        }

        Location loc = manager.getRoom().getCamera(cat);
        if (loc == null) {
            loc = player.getLocation().clone();
        }

        try {
            double v = Double.parseDouble(rawValue);
            switch (param) {
                case "x":     loc.setX(round(v)); break;
                case "y":     loc.setY(round(v)); break;
                case "z":     loc.setZ(round(v)); break;
                case "yaw":   loc.setYaw((float) round(v)); break;
                case "pitch": loc.setPitch((float) round(v)); break;
                default:
                    player.sendMessage("§cUnknown param. Use: x, y, z, yaw, pitch");
                    return;
            }
            manager.getRoom().saveCamera(cat, loc);
        } catch (NumberFormatException e) {
            player.sendMessage("§cInvalid number: " + rawValue);
            return;
        }

        sendCameraPanel(player);
    }

    private void sendCameraPanel(Player player) {
        String selCat = selectedCategory.get(player.getUniqueId());
        if (selCat == null) {
            selCat = "overview";
            selectedCategory.put(player.getUniqueId(), "overview");
        }

        player.sendMessage("");
        player.spigot().sendMessage(txt("  §b§l◈  WARDROBE CAMERA STUDIO (V2)  ◈"));
        player.sendMessage("");

        // ── Row 1: Camera Category selector ───────────────────────
        player.spigot().sendMessage(txt("  §7Select Camera & World UI Angle:"));
        ComponentBuilder catRow = new ComponentBuilder("  ");

        String[] defaultKeys = {"overview", "head", "chest", "leggings", "boots", "teleport"};

        for (String key : defaultKeys) {
            boolean sel = key.equalsIgnoreCase(selCat);
            String label = getCategoryBadge(key);
            TextComponent btn = new TextComponent((sel ? "§a§l" : "§7") + "[" + label + (sel ? " §a✔" : "") + "§7] ");
            btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wardrobe studio cam " + key));
            btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder("§7Configure §e" + key.toUpperCase() + " §7camera & World UI").create()));
            catRow.append(btn, ComponentBuilder.FormatRetention.NONE);
        }
        player.spigot().sendMessage(catRow.create());
        player.sendMessage("");

        // ── Row 2: Selected Camera Coordinates & Actions ───────────
        Location loc = manager.getRoom().getCamera(selCat);
        if (loc != null) {
            player.spigot().sendMessage(txt("  §e§lCamera: §f" + selCat.toUpperCase()
                    + String.format("  §8(X: %.2f  Y: %.2f  Z: %.2f  Yaw: %.1f°  Pitch: %.1f°)",
                    loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch())));

            ComponentBuilder actionRow = new ComponentBuilder("  ");
            TextComponent setBtn = new TextComponent("§a§l[ 📌 SET CAM HERE ]  ");
            setBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wardrobe studio setcam " + selCat));
            setBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder("§aSet " + selCat.toUpperCase() + " camera to where you are standing now").create()));

            TextComponent prevBtn = new TextComponent("§b§l[ 👁 PREVIEW ]");
            prevBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wardrobe studio preview " + selCat));
            prevBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder("§bTeleport to " + selCat.toUpperCase() + " camera & show its World UI").create()));

            actionRow.append(setBtn, ComponentBuilder.FormatRetention.NONE);
            actionRow.append(prevBtn, ComponentBuilder.FormatRetention.NONE);
            player.spigot().sendMessage(actionRow.create());

            player.spigot().sendMessage(sliderRow("Cam X", "x", loc.getX(), 0.1, 0.5, "/wardrobe studio set "));
            player.spigot().sendMessage(sliderRow("Cam Y", "y", loc.getY(), 0.1, 0.5, "/wardrobe studio set "));
            player.spigot().sendMessage(sliderRow("Cam Z", "z", loc.getZ(), 0.1, 0.5, "/wardrobe studio set "));
            player.spigot().sendMessage(sliderRow("Cam Yaw", "yaw", loc.getYaw(), 1.0, 5.0, "/wardrobe studio set "));
            player.spigot().sendMessage(sliderRow("Cam Pit", "pitch", loc.getPitch(), 1.0, 5.0, "/wardrobe studio set "));
            player.sendMessage("");
        }

        // ── Row 3: Modular World-Placed UI Transform ─────────────
        String selCont = getSelectedContainer(player, selCat);
        var ui = manager.getRoom().getWorldUiTransform(selCat, selCont);
        String worldUiId = WardrobeRoom.getModularWorldUiId(selCat, selCont);
        boolean previewOn = selCat.equalsIgnoreCase(manager.getStudioWorldUiPreview(player));

        ComponentBuilder contRow = new ComponentBuilder("  §7Container: ");
        for (String cKey : WardrobeRoom.getContainersForAngle(selCat)) {
            boolean cSel = cKey.equalsIgnoreCase(selCont);
            String cLabel = cKey.equals("det") ? "DETAIL" : cKey.toUpperCase();
            TextComponent cBtn = new TextComponent((cSel ? "§d§l" : "§7") + "[" + cLabel + (cSel ? " §a✔" : "") + "§7] ");
            cBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wardrobe studio uicont " + cKey));
            cBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder("§dSelect modular panel §f" + WardrobeRoom.getModularWorldUiId(selCat, cKey)).create()));
            contRow.append(cBtn, ComponentBuilder.FormatRetention.NONE);
        }
        player.spigot().sendMessage(contRow.create());

        player.spigot().sendMessage(txt("  §d§lWorld UI: §f" + worldUiId
                + String.format("  §8(X: %.2f  Y: %.2f  Z: %.2f  Yaw: %.1f°  Pit: %.1f°  W: %.2f)",
                ui.x, ui.y, ui.z, ui.yaw, ui.pitch, ui.width)));

        ComponentBuilder uiAct = new ComponentBuilder("  ");
        uiAct.append(footerBtn("/wardrobe studio autosetup " + selCat, "§a§l[ ✨ AUTO ANGLE ]", "§aAuto-position all panels for " + selCat.toUpperCase() + " from camera & NPC"), ComponentBuilder.FormatRetention.NONE);
        uiAct.append(new TextComponent("  "), ComponentBuilder.FormatRetention.NONE);
        uiAct.append(footerBtn("/wardrobe studio autosetup all", "§2§l[ ✨ AUTO ALL ]", "§2Auto-position all 17 modular World UIs across every camera"), ComponentBuilder.FormatRetention.NONE);
        uiAct.append(new TextComponent("  "), ComponentBuilder.FormatRetention.NONE);
        uiAct.append(footerBtn("/wardrobe studio setui " + selCat + " " + selCont, "§b§l[ 📍 TO ME ]", "§bMove " + worldUiId + " to your position, yaw & pitch"), ComponentBuilder.FormatRetention.NONE);
        uiAct.append(new TextComponent("  "), ComponentBuilder.FormatRetention.NONE);
        uiAct.append(footerBtn("/wardrobe studio uiflip " + selCat + " " + selCont, "§e§l[ 🔄 FLIP 180° ]", "§eFlip " + worldUiId + " yaw 180 degrees"), ComponentBuilder.FormatRetention.NONE);
        uiAct.append(new TextComponent("  "), ComponentBuilder.FormatRetention.NONE);
        uiAct.append(footerBtn(previewOn ? "/wardrobe studio uipreview off" : "/wardrobe studio uipreview " + selCat,
                previewOn ? "§c§l[ 👁 PREVIEW: ON ]" : "§7§l[ 👁 PREVIEW: OFF ]",
                "§7Toggle live in-world preview of " + selCat.toUpperCase() + " panels"), ComponentBuilder.FormatRetention.NONE);
        player.spigot().sendMessage(uiAct.create());

        player.spigot().sendMessage(sliderRow("UI X", "uix", ui.x, 0.1, 0.5, "/wardrobe studio uiset "));
        player.spigot().sendMessage(sliderRow("UI Y", "uiy", ui.y, 0.05, 0.25, "/wardrobe studio uiset "));
        player.spigot().sendMessage(sliderRow("UI Z", "uiz", ui.z, 0.1, 0.5, "/wardrobe studio uiset "));
        player.spigot().sendMessage(sliderRow("UI Yaw", "uiyaw", ui.yaw, 1.0, 5.0, "/wardrobe studio uiset "));
        player.spigot().sendMessage(sliderRow("UI Pit", "uipitch", ui.pitch, 1.0, 5.0, "/wardrobe studio uiset "));
        player.spigot().sendMessage(sliderRow("UI Wdth", "uiwidth", ui.width, 0.1, 0.5, "/wardrobe studio uiset "));
        player.sendMessage("");

        // ── Footer ────────────────────────────────────────────────
        ComponentBuilder footer = new ComponentBuilder("  ");
        footer.append(footerBtn("/wardrobe studio uisave", "§a§l[ RELOAD WORLD UIs ]", "§aReload placed World UIs in-game"));
        footer.append(new TextComponent("  "), ComponentBuilder.FormatRetention.NONE);
        footer.append(footerBtn("/wardrobe studio reload", "§e§l[ RELOAD CONFIG ]", "§eReload wardrobe.yml & World UIs"));
        player.spigot().sendMessage(footer.create());
        player.sendMessage("");
    }

    private BaseComponent[] sliderRow(String label, String param, double current, double fineStep, double coarseStep) {
        return sliderRow(label, param, current, fineStep, coarseStep, "/wardrobe studio set ");
    }

    private BaseComponent[] sliderRow(String label, String param, double current, double fineStep, double coarseStep, String cmdPrefix) {
        double fMinus = round(current - fineStep);
        double fPlus  = round(current + fineStep);
        double cMinus = round(current - coarseStep);
        double cPlus  = round(current + coarseStep);

        ComponentBuilder cb = new ComponentBuilder("  §7" + padRight(label, 8));

        TextComponent fMin = new TextComponent("§c§l[−]");
        fMin.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmdPrefix + param + " " + fMinus));
        fMin.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder("§c− " + fineStep).create()));

        TextComponent val = new TextComponent(" §f" + fmt(current) + " ");

        TextComponent fPls = new TextComponent("§a§l[+]");
        fPls.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmdPrefix + param + " " + fPlus));
        fPls.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder("§a+ " + fineStep).create()));

        TextComponent cMin = new TextComponent("  §4[−−]");
        cMin.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmdPrefix + param + " " + cMinus));
        cMin.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder("§4− " + coarseStep).create()));

        TextComponent cPls = new TextComponent("§2[++]");
        cPls.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmdPrefix + param + " " + cPlus));
        cPls.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder("§2+ " + coarseStep).create()));

        cb.append(fMin,  ComponentBuilder.FormatRetention.NONE);
        cb.append(val,   ComponentBuilder.FormatRetention.NONE);
        cb.append(fPls,  ComponentBuilder.FormatRetention.NONE);
        cb.append(cMin,  ComponentBuilder.FormatRetention.NONE);
        cb.append(cPls,  ComponentBuilder.FormatRetention.NONE);
        return cb.create();
    }

    private String getCategoryBadge(String cat) {
        switch (cat.toLowerCase()) {
            case "overview": return "§6🌐 OVERVIEW";
            case "head":     return "§e⛑ HEAD";
            case "chest":    return "§b🛡 CHEST";
            case "leggings":
            case "waist":    return "§d👖 LEGGINGS";
            case "boots":    return "§a👢 BOOTS";
            case "teleport": return "§5🌀 TELEPORT";
            default:         return "§f" + cat.toUpperCase();
        }
    }

    // ─────────────────────────────────────────────────────────────
    //  V1: LEGACY 3D HUD STUDIO
    // ─────────────────────────────────────────────────────────────

    private boolean handleV1(Player player, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase() : "show";

        switch (sub) {
            case "angle":
                if (args.length < 3) { player.sendMessage("§cUsage: /wardrobe studio angle <name>"); return true; }
                selectedAngle.put(player.getUniqueId(), args[2].toLowerCase());
                selectedPanel.remove(player.getUniqueId());
                sendPanelV1(player);
                break;

            case "panel":
                if (args.length < 3) { player.sendMessage("§cUsage: /wardrobe studio panel <name>"); return true; }
                selectedPanel.put(player.getUniqueId(), args[2].toLowerCase());
                sendPanelV1(player);
                break;

            case "set":
                if (args.length < 4) { player.sendMessage("§cUsage: /wardrobe studio set <param> <value>"); return true; }
                handleSetV1(player, args[2].toLowerCase(), args[3]);
                break;

            case "save":
                HudConfig.get().save();
                DCMessage.sendWardrobe(player, "Saved to wardrobe.yml.");
                break;

            case "reload":
                HudConfig.get().load();
                applyToAll();
                DCMessage.sendWardrobe(player, "Reloaded from wardrobe.yml.");
                sendPanelV1(player);
                break;

            case "apply":
                applyToAll();
                DCMessage.sendWardrobe(player, "Repositioned all active sessions.");
                break;

            default:
                sendPanelV1(player);
        }
        return true;
    }

    private void handleSetV1(Player player, String param, String rawValue) {
        String angle = selectedAngle.get(player.getUniqueId());
        String panel = selectedPanel.get(player.getUniqueId());
        if (angle == null || panel == null) {
            player.sendMessage("§cSelect an angle AND a panel first.");
            return;
        }

        HudConfig.PanelConfig p = HudConfig.get().panelByKey(angle, panel);
        if (p == null) { player.sendMessage("§cInvalid angle/panel combination."); return; }

        try {
            double v = Double.parseDouble(rawValue);
            switch (param) {
                case "scale":   p.scale       = clampF((float) v, 0.02f, 3.0f); break;
                case "forward": p.forward     = clamp(v, 0.2, 8.0);  break;
                case "right":   p.rightOffset = clamp(v, -8.0, 8.0); break;
                case "y":       p.yOffset     = clamp(v, -5.0, 5.0); break;
                default: player.sendMessage("§cUnknown param. Use: scale, forward, right, y"); return;
            }
        } catch (NumberFormatException e) {
            player.sendMessage("§cInvalid number: " + rawValue);
            return;
        }

        applyToAll();
        sendPanelV1(player);
    }

    private void applyToAll() {
        for (WardrobeSession session : manager.getActiveSessions()) {
            if (session.getHud() != null
                    && session.getCurrentCameraLocation() != null
                    && session.getHud().getLastMannequinLoc() != null) {
                session.getHud().repositionForCamera(
                        session.getCurrentCameraLocation(),
                        session.getHud().getLastMannequinLoc()
                );
            }
        }
    }

    private void sendPanelV1(Player player) {
        String selAngle = selectedAngle.get(player.getUniqueId());
        String selPanel = selectedPanel.get(player.getUniqueId());

        player.sendMessage("");
        player.spigot().sendMessage(txt("  §b§l◈  WARDROBE HUD STUDIO (V1)  ◈"));
        player.sendMessage("");

        player.spigot().sendMessage(txt("  §7Camera Angle:"));
        ComponentBuilder angleRow = new ComponentBuilder("  ");
        String[] angleKeys   = {"full-body", "head", "chest", "waist", "boots"};
        String[] angleLabels = {"§6FULL BODY", "§e⛑ HEAD", "§b🛡 CHEST", "§d🎽 WAIST", "§a👢 BOOTS"};
        for (int i = 0; i < angleKeys.length; i++) {
            boolean sel = angleKeys[i].equals(selAngle);
            TextComponent btn = new TextComponent((sel ? "§a§l" : "§7") + "[" + angleLabels[i] + (sel ? " §a§l✔" : "") + "§7] ");
            btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wardrobe studio angle " + angleKeys[i]));
            btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new ComponentBuilder("§7Edit panels for §e" + angleKeys[i] + " §7view").create()));
            angleRow.append(btn, ComponentBuilder.FormatRetention.NONE);
        }
        player.spigot().sendMessage(angleRow.create());
        player.sendMessage("");

        if (selAngle != null) {
            player.spigot().sendMessage(txt("  §7Panel:"));
            ComponentBuilder panelRow = new ComponentBuilder("  ");
            String[][] panels = {{"left", "§3LEFT"}, {"modular", "§dMODULAR"}, {"info", "§5INFO"}, {"keybind", "§cKEYBIND"}};
            for (String[] p : panels) {
                boolean sel = p[0].equals(selPanel);
                TextComponent btn = new TextComponent((sel ? "§a§l" : "§7") + "[" + p[1] + (sel ? " §a§l✔" : "") + "§7]  ");
                btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/wardrobe studio panel " + p[0]));
                btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        new ComponentBuilder("§7Edit §e" + p[0] + " §7panel for §e" + selAngle).create()));
                panelRow.append(btn, ComponentBuilder.FormatRetention.NONE);
            }
            player.spigot().sendMessage(panelRow.create());
            player.sendMessage("");
        }

        if (selAngle != null && selPanel != null) {
            HudConfig.PanelConfig p = HudConfig.get().panelByKey(selAngle, selPanel);
            if (p != null) {
                player.spigot().sendMessage(txt("  §e§lEditing: §f" + selAngle.toUpperCase() + " §8→ §f" + selPanel.toUpperCase()));
                player.spigot().sendMessage(txt("  §8──────────────────────────────"));
                player.spigot().sendMessage(sliderRow("Scale",    "scale",   p.scale,       STEP_SCALE, 0.1));
                player.spigot().sendMessage(sliderRow("Forward",  "forward", p.forward,     STEP_OFFSET, 0.5));
                player.spigot().sendMessage(sliderRow("Right X",  "right",   p.rightOffset, STEP_OFFSET, 0.5));
                player.spigot().sendMessage(sliderRow("Up/Down Y","y",       p.yOffset,     STEP_OFFSET, 0.5));
                player.sendMessage("");
            }
        }

        ComponentBuilder footer = new ComponentBuilder("  ");
        footer.append(footerBtn("/wardrobe studio save",   "§a§l[ SAVE ]",   "§aPersist to wardrobe.yml"));
        footer.append(new TextComponent("  "), ComponentBuilder.FormatRetention.NONE);
        footer.append(footerBtn("/wardrobe studio reload", "§e§l[ RELOAD ]", "§eLoad from wardrobe.yml"));
        footer.append(new TextComponent("  "), ComponentBuilder.FormatRetention.NONE);
        footer.append(footerBtn("/wardrobe studio apply",  "§b§l[ APPLY ]",  "§bReposition live sessions"));
        player.spigot().sendMessage(footer.create());
        player.sendMessage("");
    }

    private TextComponent footerBtn(String cmd, String label, String hover) {
        TextComponent btn = new TextComponent(label);
        btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd));
        btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(hover).create()));
        return btn;
    }

    private BaseComponent[] txt(String t) { return new ComponentBuilder(t).create(); }

    private String padRight(String s, int n)  { return String.format("%-" + n + "s", s); }
    private String fmt(double v)               { return String.format("%.2f", v); }
    private double round(double v)             { return Math.round(v * 100.0) / 100.0; }
    private double clamp(double v, double mn, double mx) { return Math.max(mn, Math.min(mx, v)); }
    private float  clampF(float v, float mn, float mx)   { return Math.max(mn, Math.min(mx, v)); }
}
