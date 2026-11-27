package dc.dcessentials.modules.randomscripts.gui;

import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.randomscripts.LaserGateService;
import dc.dcessentials.modules.randomscripts.LaserGateService.ColorPreset;
import dc.dcessentials.modules.randomscripts.LaserGateService.LaserGate;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Canonical 54-slot GemShop-framed GUI for the Holographic Laser Defense Architect.
 */
public class LaserGateGUI implements DceGui, Listener {

    public enum PageMode {
        MAIN,
        EDIT,
        COLORS
    }

    private final LaserGateService service;
    private final Player viewer;
    private final PageMode mode;
    private final @Nullable String gateId;
    private final Inventory inventory;
    private final Map<Integer, Consumer<ClickType>> slotActions = new HashMap<>();

    public LaserGateGUI() {
        this.service = null;
        this.viewer = null;
        this.mode = PageMode.MAIN;
        this.gateId = null;
        this.inventory = null;
    }

    public LaserGateGUI(LaserGateService service, Player viewer, PageMode mode, @Nullable String gateId) {
        this.service = service;
        this.viewer = viewer;
        this.mode = mode;
        this.gateId = gateId;
        String secName = switch (mode) {
            case MAIN -> "Gates";
            case EDIT -> gateId != null ? gateId : "Edit";
            case COLORS -> "Colors";
        };
        String title = GemShopGuiFrame.resolveTitle(viewer, "Laser Grid", secName, "&#FF1744");
        this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
        render();
    }

    public static void openMain(LaserGateService service, Player p) {
        if (service == null || p == null || !p.isOnline()) return;
        LaserGateGUI gui = new LaserGateGUI(service, p, PageMode.MAIN, null);
        GemShopGuiFrame.transition(p, gui.getInventory());
    }

    public static void openEdit(LaserGateService service, Player p, String gateId) {
        if (service == null || p == null || !p.isOnline()) return;
        LaserGateGUI gui = new LaserGateGUI(service, p, PageMode.EDIT, gateId);
        GemShopGuiFrame.transition(p, gui.getInventory());
    }

    public static void openColors(LaserGateService service, Player p, String gateId) {
        if (service == null || p == null || !p.isOnline()) return;
        LaserGateGUI gui = new LaserGateGUI(service, p, PageMode.COLORS, gateId);
        GemShopGuiFrame.transition(p, gui.getInventory());
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public void render() {
        slotActions.clear();
        GemShopGuiFrame.applyChrome(inventory, -1, -1);

        inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_CRIMSON_ORB,
                "&#FF1744&lLaser Defense Grid",
                List.of(
                        " ",
                        "&7┃ Registered Gates: &#FFFFFF" + service.getGates().size(),
                        "&f┃ &7Holographic BlockDisplay Barriers"
                ),
                true
        ));

        inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                viewer,
                "&#FDE68A&l" + viewer.getName(),
                List.of(
                        " ",
                        "&7┃ Test Mode: " + (service.getTestModePlayers().contains(viewer.getUniqueId())
                                ? "&#34D399Active (Takes Damage)" : "&#FCA5A5Bypassed")
                )
        ));

        inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
        slotActions.put(GemShopGuiFrame.BACK_SLOT, c -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            if (mode == PageMode.COLORS && gateId != null) {
                openEdit(service, viewer, gateId);
            } else if (mode == PageMode.EDIT) {
                openMain(service, viewer);
            } else {
                viewer.closeInventory();
            }
        });

        switch (mode) {
            case MAIN -> renderMain();
            case EDIT -> renderEdit();
            case COLORS -> renderColors();
        }
    }

    private void renderMain() {
        List<LaserGate> list = new ArrayList<>(service.getGates().values());
        for (int i = 0; i < GemShopGuiFrame.CANVAS_SLOTS.length && i < list.size(); i++) {
            LaserGate g = list.get(i);
            int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
            String status = g.empLocked ? "&#38BDF8EMP Disrupted" : (g.active ? "&#34D399Active" : "&#FCA5A5Disabled");
            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    g.active && !g.empLocked ? GuiHeadCatalog.DROP_CRIMSON_ORB : GuiHeadCatalog.DROP_SHADOW_ORB,
                    g.color.hex + "&lGate: " + g.id,
                    List.of(
                            " ",
                            "&7┃ Status: " + status,
                            "&f┃ &7Style: &#FFFFFF" + g.style.label + " &8(" + g.stackCount + " Row(s))",
                            "&f┃ &7Color: " + g.color.hex + g.color.label,
                            " ",
                            "&eLeft-Click to edit!",
                            "&cShift+Right-Click to delete!"
                    ),
                    g.active && !g.empLocked
            ));
            slotActions.put(slot, click -> {
                if (click == ClickType.SHIFT_RIGHT) {
                    service.deleteGate(g.id);
                    viewer.playSound(viewer.getLocation(), Sound.BLOCK_ANVIL_BREAK, 0.7f, 1.2f);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else {
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                    openEdit(service, viewer, g.id);
                }
            });
        }

        inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.DROP_RED_DICE,
                "&#FACC15&lGet Architect Wand",
                List.of(" ", "&7┃ Click to receive /laser wand"),
                false
        ));
        slotActions.put(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, c -> {
            service.giveLaserWand(viewer);
            viewer.closeInventory();
        });

        inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                GuiHeadCatalog.SHOP_CRATE,
                "&#34D399&lCreate Gate from Wand",
                List.of(" ", "&7┃ Creates a new gate using your", "&f┃ &7Point 1 & Point 2 wand bounds."),
                false
        ));
        slotActions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, c -> {
            String newId = "gate_" + ThreadLocalRandom.current().nextInt(100, 999);
            LaserGate created = service.createGateFromWand(viewer, newId, null);
            if (created != null) {
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.4f);
                openEdit(service, viewer, created.id);
            }
        });

        boolean hasClip = service.getClipboardMap().containsKey(viewer.getUniqueId());
        inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                hasClip ? GuiHeadCatalog.DROP_AMETHYST_ORB : GuiHeadCatalog.CANCEL_RED,
                hasClip ? "&#C084FC&lPaste & Construct" : "&#FCA5A5&lNo Clipboard Preset",
                List.of(" ", hasClip ? "&7┃ Build a new gate with your copied style!" : "&7┃ Copy a gate style first."),
                hasClip
        ));
        slotActions.put(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, c -> {
            if (!hasClip) return;
            String newId = "gate_" + ThreadLocalRandom.current().nextInt(100, 999);
            LaserGate created = service.pasteCreateFromWand(viewer, newId);
            if (created != null) {
                openEdit(service, viewer, created.id);
            }
        });

        boolean testOn = service.getTestModePlayers().contains(viewer.getUniqueId());
        inventory.setItem(GemShopGuiFrame.ADMIN_SLOT, GemShopGuiFrame.createHead(
                testOn ? GuiHeadCatalog.DROP_GOLD_ORB : GuiHeadCatalog.DROP_AZURE_ORB,
                "&#FACC15&lAdmin Hazard Test",
                List.of(" ", "&7┃ Status: " + (testOn ? "&#34D399ON (Triggers Zaps)" : "&#FCA5A5OFF (Bypass)")),
                testOn
        ));
        slotActions.put(GemShopGuiFrame.ADMIN_SLOT, c -> {
            if (service.getTestModePlayers().remove(viewer.getUniqueId())) {
                DCMessage.sendWarning(viewer, "Admin Laser Test Mode disabled.");
            } else {
                service.getTestModePlayers().add(viewer.getUniqueId());
                DCMessage.sendGeneral(viewer, "Admin Laser Test Mode enabled!");
            }
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        });
    }

    private void renderEdit() {
        LaserGate g = gateId != null ? service.getGate(gateId) : null;
        if (g == null) {
            openMain(service, viewer);
            return;
        }

        // Slot 10: Style
        setEditBtn(10, GuiHeadCatalog.DROP_AMETHYST_ORB, "&#C084FC&lVisual Style",
                List.of(" ", "&7┃ Current: &#FFFFFF" + g.style.label, " ", "&eClick to cycle!"),
                c -> { g.style = g.style.next(); service.saveConfig(); service.respawnGate(g); refreshEdit(); });

        // Slot 11: Color Preset
        setEditBtn(11, GuiHeadCatalog.DROP_CRIMSON_ORB, g.color.hex + "&lColor Preset",
                List.of(" ", "&7┃ Current: " + g.color.hex + g.color.label, " ", "&eClick to pick color!"),
                c -> openColors(service, viewer, g.id));

        // Slot 12: Active / Disabled
        setEditBtn(12, g.active && !g.empLocked ? GuiHeadCatalog.DROP_GOLD_ORB : GuiHeadCatalog.CANCEL_RED,
                g.active && !g.empLocked ? "&#34D399&lState: Active" : "&#FCA5A5&lState: Disabled",
                List.of(" ", "&7┃ Click to toggle gate on/off."),
                c -> { g.empLocked = false; g.active = !g.active; service.saveConfig(); service.respawnGate(g); refreshEdit(); });

        // Slot 13: Zap Damage
        setEditBtn(13, GuiHeadCatalog.DROP_CRIMSON_ORB, "&#EF4444&lZap Damage",
                List.of(" ", "&7┃ Damage: &#FFFFFF" + g.damage + " HP", " ", "&eLeft-Click: +1 | Right-Click: -1"),
                c -> {
                    g.damage = Math.max(0.0, g.damage + (c.isRightClick() ? -1.0 : 1.0));
                    service.saveConfig();
                    refreshEdit();
                });

        // Slot 14: Knockback Repulsion
        setEditBtn(14, g.push ? GuiHeadCatalog.DROP_AZURE_ORB : GuiHeadCatalog.DROP_SHADOW_ORB,
                "&#38BDF8&lRepulsion Push",
                List.of(" ", "&7┃ Knockback: " + (g.push ? "&#34D399ON" : "&#FCA5A5OFF"), " ", "&eClick to toggle!"),
                c -> { g.push = !g.push; service.saveConfig(); refreshEdit(); });

        // Slot 15: Rail Frame Material
        setEditBtn(15, GuiHeadCatalog.SHOP_CRATE, "&#CBD5E1&lRail Framing",
                List.of(" ", "&7┃ Material: &#FFFFFF" + g.railMat.label, " ", "&eClick to cycle!"),
                c -> { g.railMat = g.railMat.next(); service.saveConfig(); service.respawnGate(g); refreshEdit(); });

        // Slot 19: Density
        setEditBtn(19, GuiHeadCatalog.DROP_WHITE_DICE, "&#BAE6FD&lBar Spacing",
                List.of(" ", "&7┃ Spacing: &#FFFFFF" + g.density + "m", " ", "&eClick to cycle!"),
                c -> {
                    double[] opts = {0.7, 1.1, 1.6, 2.2};
                    g.density = nextDouble(opts, g.density);
                    service.saveConfig(); service.respawnGate(g); refreshEdit();
                });

        // Slot 20: Stack Rows
        setEditBtn(20, GuiHeadCatalog.NEXT_PAGE, "&#FACC15&lVertical Rows",
                List.of(" ", "&7┃ Rows: &#FFFFFF" + g.stackCount, " ", "&eClick to cycle (1-8)!"),
                c -> {
                    g.stackCount = (g.stackCount >= 8) ? 1 : (g.stackCount + 1);
                    g.recomputeGeometry(); service.saveConfig(); service.respawnGate(g); refreshEdit();
                });

        // Slot 21: Row Height
        setEditBtn(21, GuiHeadCatalog.NEXT_PAGE, "&#FDE68A&lRow Height",
                List.of(" ", "&7┃ Height: &#FFFFFF" + g.rowHeight + "m", " ", "&eClick to cycle!"),
                c -> {
                    double[] opts = {0.8, 1.0, 1.2, 1.5, 1.8, 2.2, 2.8};
                    g.rowHeight = nextDouble(opts, g.rowHeight);
                    g.recomputeGeometry(); service.saveConfig(); service.respawnGate(g); refreshEdit();
                });

        // Slot 22: Stack Mode
        setEditBtn(22, GuiHeadCatalog.DROP_AMETHYST_ORB, "&#EC4899&lStack Pattern",
                List.of(" ", "&7┃ Pattern: &#FFFFFF" + g.stackMode.label, " ", "&eClick to cycle!"),
                c -> { g.stackMode = g.stackMode.next(); service.saveConfig(); service.respawnGate(g); refreshEdit(); });

        // Slot 23: Animation Mode
        setEditBtn(23, GuiHeadCatalog.DROP_AZURE_ORB, "&#38BDF8&lAnimation Mode",
                List.of(" ", "&7┃ Mode: &#FFFFFF" + g.animMode.label, " ", "&eClick to cycle!"),
                c -> { g.animMode = g.animMode.next(); service.saveConfig(); service.respawnGate(g); refreshEdit(); });

        // Slot 24: Enforcer Hunt Response
        setEditBtn(24, g.spawnEnforcers ? GuiHeadCatalog.DROP_CRIMSON_ORB : GuiHeadCatalog.DROP_SHADOW_ORB,
                "&#EF4444&lEMP Enforcers",
                List.of(" ", "&7┃ Spawn on EMP: " + (g.spawnEnforcers ? "&#34D399ON (" + g.enforcerCount + ")" : "&#FCA5A5OFF"),
                        " ", "&eLeft-Click: Toggle | Right-Click: +Count"),
                c -> {
                    if (c.isRightClick()) {
                        g.enforcerCount = (g.enforcerCount >= 4) ? 1 : (g.enforcerCount + 1);
                    } else {
                        g.spawnEnforcers = !g.spawnEnforcers;
                    }
                    service.saveConfig(); refreshEdit();
                });

        // Slot 28: Copy Style
        setEditBtn(28, GuiHeadCatalog.COINS_TREASURY, "&#FACC15&lCopy Style",
                List.of(" ", "&7┃ Copy this gate's config to clipboard."),
                c -> { service.getClipboardMap().put(viewer.getUniqueId(), new LaserGateService.GateStylePreset(g)); DCMessage.sendGeneral(viewer, "Style copied!"); });

        // Slot 29: Paste Style
        boolean hasClip = service.getClipboardMap().containsKey(viewer.getUniqueId());
        setEditBtn(29, hasClip ? GuiHeadCatalog.DROP_GOLD_ORB : GuiHeadCatalog.CANCEL_RED,
                "&#34D399&lPaste Style",
                List.of(" ", hasClip ? "&7┃ Apply copied preset to this gate." : "&7┃ Clipboard empty."),
                c -> {
                    var clip = service.getClipboardMap().get(viewer.getUniqueId());
                    if (clip != null) { clip.applyTo(g); service.saveConfig(); service.respawnGate(g); refreshEdit(); }
                });

        // Slot 30: Trigger EMP Test
        setEditBtn(30, GuiHeadCatalog.DROP_AZURE_ORB, "&#38BDF8&lTrigger EMP Test",
                List.of(" ", "&7┃ Disrupts gate for " + g.empDurationSeconds + "s & spawns Enforcers."),
                c -> { viewer.closeInventory(); service.disruptGateWithEmp(viewer, g); });

        // Slot 31: Redefine Bounds
        setEditBtn(31, GuiHeadCatalog.SHOP_CRATE, "&#FDE68A&lRedefine Wand Bounds",
                List.of(" ", "&7┃ Updates coordinates to current wand points."),
                c -> { if (service.redefineBoundsFromWand(viewer, g)) { DCMessage.sendGeneral(viewer, "Updated gate bounds!"); refreshEdit(); } });

        // Slot 32: Teleport
        setEditBtn(32, GuiHeadCatalog.DROP_GOLD_ORB, "&#38BDF8&lTeleport to Gate",
                List.of(" ", "&7┃ Teleport to center of gate."),
                c -> {
                    var mid = g.midpoint();
                    if (mid != null) { viewer.closeInventory(); viewer.teleport(mid); }
                });

        // Slot 33: Delete
        setEditBtn(33, GuiHeadCatalog.CANCEL_RED, "&#EF4444&lDelete Gate",
                List.of(" ", "&7┃ Permanently removes this laser gate."),
                c -> { service.deleteGate(g.id); openMain(service, viewer); });

        // Slot 37: Glow Outline Toggle (Minecraft outlines render X-Ray behind walls/NPCs when ON)
        setEditBtn(37, g.glow ? GuiHeadCatalog.DROP_GOLD_ORB : GuiHeadCatalog.DROP_SHADOW_ORB,
                "&#FACC15&lGlow Outline",
                List.of(
                        " ",
                        "&7┃ Outline: " + (g.glow ? "&#FDE047ON (Through-Wall)" : "&#34D399OFF (Solid Full-Bright)"),
                        "&f┃ &7Beams stay full-bright even when OFF.",
                        " ",
                        "&eClick to toggle!"
                ),
                c -> { g.glow = !g.glow; service.saveConfig(); service.respawnGate(g); refreshEdit(); });
    }

    private void renderColors() {
        LaserGate g = gateId != null ? service.getGate(gateId) : null;
        if (g == null) { openMain(service, viewer); return; }
        ColorPreset[] presets = ColorPreset.values();
        for (int i = 0; i < presets.length && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            ColorPreset cp = presets[i];
            int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
            boolean sel = (g.color == cp);
            inventory.setItem(slot, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.DROP_CRIMSON_ORB,
                    cp.hex + "&l" + cp.label,
                    List.of(" ", sel ? "&#34D399Currently Active" : "&eClick to apply!"),
                    sel
            ));
            slotActions.put(slot, c -> {
                g.color = cp;
                service.saveConfig();
                service.respawnGate(g);
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.4f);
                openEdit(service, viewer, g.id);
            });
        }
    }

    private void setEditBtn(int slot, String head, String title, List<String> lore, Consumer<ClickType> action) {
        inventory.setItem(slot, GemShopGuiFrame.createHead(head, title, lore, false));
        slotActions.put(slot, c -> {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
            action.accept(c);
        });
    }

    private void refreshEdit() {
        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
    }

    private static double nextDouble(double[] opts, double cur) {
        for (int i = 0; i < opts.length; i++) {
            if (Math.abs(opts[i] - cur) < 0.05) return opts[(i + 1) % opts.length];
        }
        return opts[0];
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof LaserGateGUI gui)) return;
        event.setCancelled(true);
        int raw = event.getRawSlot();
        if (raw < 0 || raw >= event.getView().getTopInventory().getSize()) return;
        Consumer<ClickType> action = gui.slotActions.get(raw);
        if (action != null) action.accept(event.getClick());
    }
}
