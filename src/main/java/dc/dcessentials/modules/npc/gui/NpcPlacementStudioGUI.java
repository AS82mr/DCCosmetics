package dc.dcessentials.modules.npc.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.NpcZoneManager;
import dc.dcessentials.modules.npc.StoryArcRegistry;
import dc.dcessentials.modules.npc.backend.PhoenixNpcBackend;
import dc.dcessentials.modules.npc.migration.CitizensMigrationService;
import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcEngineMode;
import dc.dcessentials.modules.npc.model.StoryDistrict;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * District-First Admin NPC Setup Studio (/dcnpc setup).
 * Shows verified situation placement guides, live PhoenixNPC anchor status,
 * 1-click TP & Precision Placement Wand arming, instant stand-here placement,
 * engine cycling, + Insert New NPC prompt, and Citizens migration controls.
 */
public class NpcPlacementStudioGUI implements Listener {

    private enum FilterMode {
        ALL("All Cast"),
        MISSING("Missing Only"),
        PLACED("Placed Only");

        final String label;
        FilterMode(String label) { this.label = label; }
        FilterMode next() {
            FilterMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private record StudioView(
            StoryDistrict district,
            FilterMode filter,
            int page
    ) {}

    /** Top 2 card rows (columns 1..6) inside canonical GemShop 6x4 AIR canvas; slot+9 directly underneath holds the Green/Red status pane. */
    private static final int[] CARD_ROW_SLOTS = {
            10, 11, 12, 13, 14, 15,
            28, 29, 30, 31, 32, 33
    };

    private final DCCosmetics plugin;
    private final StoryArcRegistry arcRegistry;
    private final PhoenixNpcBackend backend;
    private final NpcZoneManager zoneManager;
    private final CitizensMigrationService migrationService;
    private final SkinBakeGUI skinBakeGUI;

    private final Map<UUID, StoryDistrict> awaitingCreateInput = new ConcurrentHashMap<>();

    public NpcPlacementStudioGUI(
            DCCosmetics plugin,
            StoryArcRegistry arcRegistry,
            PhoenixNpcBackend backend,
            NpcZoneManager zoneManager,
            CitizensMigrationService migrationService,
            SkinBakeGUI skinBakeGUI
    ) {
        this.plugin = plugin;
        this.arcRegistry = arcRegistry;
        this.backend = backend;
        this.zoneManager = zoneManager;
        this.migrationService = migrationService;
        this.skinBakeGUI = skinBakeGUI;
    }

    public void open(Player player) {
        open(player, StoryDistrict.SANCTUARY, FilterMode.ALL, 0);
    }

    public void openDistrictForCharacter(Player player, String charId) {
        NpcCharacter c = charId != null ? arcRegistry.getCharacter(charId) : null;
        StoryDistrict target = (c != null && c.getDistrict() != null) ? c.getDistrict() : StoryDistrict.SANCTUARY;
        open(player, target, FilterMode.ALL, 0);
    }

    public void openDistrictByZoneId(Player player, String zoneId) {
        StoryDistrict target = mapZoneToDistrict(zoneId);
        open(player, target, FilterMode.ALL, 0);
    }

    public static StoryDistrict mapZoneToDistrict(String zoneId) {
        if (zoneId == null || zoneId.isBlank()) return StoryDistrict.SANCTUARY;
        String z = zoneId.trim().toLowerCase(Locale.ROOT);
        if (z.contains("slum") || z.contains("sewer")) return StoryDistrict.SLUMS;
        if (z.contains("casino") || z.contains("club") || z.contains("lounge") || z.contains("vip")) return StoryDistrict.CASINO_CLUB;
        if (z.contains("port") || z.contains("black") || z.contains("bm") || z.contains("dock")) return StoryDistrict.PORT_BLACKMARKET;
        if (z.contains("citadel") || z.contains("spire") || z.contains("throne")) return StoryDistrict.CITADEL;
        if (z.contains("abyss") || z.contains("island") || z.contains("sunken")) return StoryDistrict.ABYSSAL;
        return StoryDistrict.SANCTUARY;
    }

    public void open(Player player, StoryDistrict district, FilterMode filter, int page) {
        if (player == null || !player.isOnline()) return;
        StudioHolder holder = new StudioHolder(player, district != null ? district : StoryDistrict.SANCTUARY,
                filter != null ? filter : FilterMode.ALL, Math.max(0, page));
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    private final class StudioHolder implements DceGui {
        private final Player viewer;
        private final Inventory inventory;
        private final Map<Integer, Consumer<ClickType>> actions = new HashMap<>();
        private StoryDistrict district;
        private FilterMode filter;
        private int page;

        StudioHolder(Player viewer, StoryDistrict district, FilterMode filter, int page) {
            this.viewer = viewer;
            this.district = district;
            this.filter = filter;
            this.page = page;
            String title = ColorUtil.colorize("&#1E293B&lNPC Studio &8| &"
                    + district.getFactionTheme().getPrimaryHex() + "&l" + district.getShortTitle());
            this.inventory = Bukkit.createInventory(this, 54, title);
            render();
        }

        @Override
        public @NotNull Inventory getInventory() { return inventory; }

        void render() {
            actions.clear();
            GemShopGuiFrame.applyChrome(inventory, -1, -1);

            // Slot 0: District Situation Guide
            int totalCast = arcRegistry.getAllCharacters().size();
            long totalPlaced = arcRegistry.getAllCharacters().stream().filter(this::isPlaced).count();
            List<String> guideLore = new ArrayList<>();
            guideLore.add(" ");
            guideLore.add("&7┃ Total Placed: &#0CBF93" + totalPlaced + " / " + totalCast + " Characters");
            guideLore.add("&7┃ Active District: &" + district.getFactionTheme().getPrimaryHex() + district.getFullTitle());
            guideLore.add("&7┃ Default World: &#FFFFFF" + district.getDefaultWorld());
            guideLore.add(" ");
            guideLore.add("&#FBBF24&lMap & Situation Guide:");
            for (String wLine : wrapText(district.getSituationGuide(), 42)) {
                guideLore.add("  &7" + wLine);
            }
            guideLore.add(" ");
            guideLore.add("&#38BDF8▶ Click: Sync visible district beacons (15s)");
            inventory.setItem(0, GemShopGuiFrame.createHead(GuiHeadCatalog.INFO_ORB,
                    "&#84E2CD&lSituation Guide", guideLore, false));
            actions.put(0, click -> showDistrictBeacons(viewer, district));

            // Slots 1..6: District Tabs
            StoryDistrict[] districts = StoryDistrict.values();
            for (int i = 0; i < districts.length && i < 6; i++) {
                StoryDistrict d = districts[i];
                boolean active = d == district;
                List<NpcCharacter> dChars = arcRegistry.getCharactersByDistrict(d);
                long dPlaced = dChars.stream().filter(this::isPlaced).count();
                List<String> tLore = new ArrayList<>();
                tLore.add(" ");
                tLore.add("&7┃ Placed: " + (dPlaced == dChars.size() ? "&#0CBF93" : "&#FBBF24")
                        + dPlaced + " / " + dChars.size());
                tLore.add("&7┃ World: &#FFFFFF" + d.getDefaultWorld());
                tLore.add(" ");
                tLore.add(active ? "&#0CBF93✔ Selected District" : "&#38BDF8» Left-Click: View Roster");
                tLore.add("&#FBBF24» Right-Click: Teleport to District Hub");
                int slot = 1 + i;
                inventory.setItem(slot, GemShopGuiFrame.createHead(
                        d.getHeadBase64(),
                        "&" + d.getFactionTheme().getPrimaryHex() + (active ? "&l" : "") + d.getShortTitle(),
                        tLore,
                        active
                ));
                actions.put(slot, click -> {
                    if (click.isRightClick()) {
                        teleportToDistrictHub(viewer, d);
                    } else {
                        this.district = d;
                        this.page = 0;
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    }
                });
            }

            // Slots 7..8: District Quick Sync & Warp
            inventory.setItem(7, GemShopGuiFrame.createHead(GuiHeadCatalog.HUB_CUBE,
                    "&#0CBF93Sync District Anchors",
                    List.of(" ", "&7Re-applies skins, poses, visibilities & beacons", "&7for all placed anchors in " + district.getShortTitle() + "."),
                    false));
            actions.put(7, click -> {
                int count = 0;
                for (NpcCharacter c : arcRegistry.getCharactersByDistrict(district)) {
                    for (NpcAnchorSpec spec : arcRegistry.getAnchorsForCharacter(c.getId())) {
                        if (migrationService.spawnAnchorAllDimensions(spec)) count++;
                    }
                }
                DCMessage.sendGeneral(viewer, "Synced &#FFFFFF" + count + " &#0CBF93PhoenixNPC anchors in " + district.getFullTitle() + ".");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            inventory.setItem(8, GemShopGuiFrame.createHead(GuiHeadCatalog.CAT_GLOBAL,
                    "&#38BDF8Warp to " + district.getShortTitle(),
                    List.of(" ", "&7Teleports directly to the primary verified", "&7anchor/hub for " + district.getFullTitle() + "."),
                    false));
            actions.put(8, click -> teleportToDistrictHub(viewer, district));

            // Right Sidebar Tools (17, 26, 35, 44) separated cleanly by column-7 divider panes
            inventory.setItem(17, GemShopGuiFrame.createHead(GuiHeadCatalog.STAT_THERMAL,
                    "&#F97316Migration & Clean",
                    List.of(" ", "&7Left-Click: Dry-Run Migration Audit",
                            "&#EF4444Shift+Right: Migrate Citizens -> Phoenix",
                            "&#FBBF24Shift+Left: Clean Legacy (/dcnpc clean)",
                            "&8(Preserves #858/#934/#15257 & AI/Crowd)"),
                    false));
            actions.put(17, click -> {
                if (click == ClickType.SHIFT_LEFT) {
                    migrationService.runLegacyCleanup(viewer);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    return;
                }
                boolean dry = !(click == ClickType.SHIFT_RIGHT);
                migrationService.runMigration(viewer, dry);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            inventory.setItem(26, GemShopGuiFrame.createHead(GuiHeadCatalog.DROP_AMETHYST_ORB,
                    "&#38BDF8Spawn Beacons (15s)",
                    List.of(" ", "&7Highlights all placed anchors in this world",
                            "&7with glowing cyan vertical particle columns."),
                    false));
            actions.put(26, click -> showDistrictBeacons(viewer, district));

            inventory.setItem(35, GemShopGuiFrame.createHead(GuiHeadCatalog.DROP_TAG,
                    "&#C084FCDecoration NPCs",
                    List.of(" ", "&7Open the ambient Decoration NPC manager",
                            "&7(/dcnpc deco gui)."),
                    false));
            actions.put(35, click -> {
                var decoGui = plugin.getDecorationListGUI();
                if (decoGui != null) {
                    viewer.closeInventory();
                    decoGui.open(viewer);
                }
            });

            inventory.setItem(44, GemShopGuiFrame.createHead(GuiHeadCatalog.HUB_CUBE,
                    "&#C084FCReload Story YAML",
                    List.of(" ", "&7Hot-reloads cast/*.yml, arcs/*.yml,", "&7anchors.yml & clears icon cache."),
                    false));
            actions.put(44, click -> {
                arcRegistry.reload();
                dc.dcessentials.modules.items.util.FontImageUtil.clearCache();
                DCMessage.sendGeneral(viewer, "Hot-reloaded all modular cast & story arc YAMLs.");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            // Character Cards + Paired Green/Red Status Panes directly underneath (12 NPCs/page)
            List<NpcCharacter> filtered = new ArrayList<>();
            for (NpcCharacter c : arcRegistry.getCharactersByDistrict(district)) {
                boolean placed = isPlaced(c);
                if (filter == FilterMode.MISSING && placed) continue;
                if (filter == FilterMode.PLACED && !placed) continue;
                filtered.add(c);
            }

            int pageSize = CARD_ROW_SLOTS.length;
            int maxPages = Math.max(1, (int) Math.ceil((double) filtered.size() / pageSize));
            if (page >= maxPages) page = maxPages - 1;
            int start = page * pageSize;

            if (filtered.isEmpty()) {
                inventory.setItem(22, GemShopGuiFrame.createHead(GuiHeadCatalog.EMPTY_FILTER,
                        "&#FBBF24No Matching NPCs",
                        List.of(" ", "&7Try toggling the filter or creating a custom NPC."),
                        false));
            } else {
                for (int i = 0; i < pageSize && (start + i) < filtered.size(); i++) {
                    NpcCharacter c = filtered.get(start + i);
                    int slot = CARD_ROW_SLOTS[i];
                    int statusSlot = slot + 9;
                    boolean placed = isPlaced(c);
                    NpcAnchorSpec primary = c.getPrimaryAnchor();
                    String engLabel = primary != null ? primary.getEngineMode().name() : c.getEngineType();

                    List<String> cLore = new ArrayList<>();
                    cLore.add(" ");
                    cLore.add("&7┃ ID: &#FFFFFF" + c.getId() + " &8| &7Role: &f" + c.getRole());
                    if (placed && primary != null) {
                        cLore.add("&7┃ Status: &#0CBF93✔ Placed (" + primary.getWorldName() + " "
                                + (int) primary.getX() + ", " + (int) primary.getY() + ", " + (int) primary.getZ() + ")");
                    } else {
                        cLore.add("&7┃ Status: &#EF4444✖ Unplaced Anchor");
                    }
                    cLore.add("&7┃ Mode: &#C084FC" + engLabel
                            + (primary != null && primary.getModelId() != null ? " &8(" + primary.getModelId() + ")" : ""));
                    cLore.add(" ");
                    cLore.add("&#FBBF24&lExact Spot Guide:");
                    for (String line : wrapText(c.getSituationNote(), 38)) {
                        cLore.add("  &7" + line);
                    }
                    cLore.add(" ");
                    cLore.add("&#38BDF8» Left-Click: TP to Anchor / District Hub");
                    cLore.add("&#0CBF93» Shift+Left: Place Right at Your Feet NOW");
                    cLore.add("&#C084FC» Right-Click: Full Editor (Stages, Models, Skins)");
                    cLore.add("&#FBBF24» Shift+Right: Cycle Engine Mode");

                    ItemStack card = GemShopGuiFrame.createSimpleItem(c.getIcon(),
                            "&" + c.getFactionTheme().getPrimaryHex() + "&l" + c.getShortName(),
                            cLore, placed);
                    inventory.setItem(slot, card);
                    actions.put(slot, click -> handleCharacterClick(c, click, false));

                    // Paired Green / Red Placement Status Glass Pane directly below NPC Card
                    List<String> statusLore = new ArrayList<>();
                    statusLore.add(" ");
                    if (placed && primary != null) {
                        statusLore.add("&7┃ Location: &#0CBF93" + primary.getWorldName() + " &8("
                                + (int) primary.getX() + ", " + (int) primary.getY() + ", " + (int) primary.getZ() + ")");
                    } else {
                        statusLore.add("&7┃ Anchor not spawned yet in this district.");
                    }
                    statusLore.add("&7┃ Engine: &#C084FC" + engLabel);
                    statusLore.add(" ");
                    statusLore.add("&#0CBF93» Left-Click: Place / Move at Your Feet NOW");
                    statusLore.add("&#38BDF8» Right-Click: Teleport to Anchor / District");
                    statusLore.add("&#FBBF24» Shift+Right: Cycle Engine Mode");

                    ItemStack statusPane = GemShopGuiFrame.createSimpleItem(
                            placed ? Material.LIME_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE,
                            (placed ? "&#0CBF93&l✔ Placed" : "&#EF4444&l✖ Missing") + " &8— &f" + c.getShortName(),
                            statusLore,
                            false
                    );
                    inventory.setItem(statusSlot, statusPane);
                    actions.put(statusSlot, click -> handleCharacterClick(c, click, true));
                }
            }

            // Bottom Rail Controls (45..52)
            inventory.setItem(45, GemShopGuiFrame.createHead(GuiHeadCatalog.ADMIN_EDITOR,
                    "&#0CBF93+ Insert New NPC Here",
                    List.of(" ", "&7Creates a new editable NPC in cast/custom_cast.yml",
                            "&7right where you are standing inside " + district.getShortTitle() + "."),
                    false));
            actions.put(45, click -> {
                viewer.closeInventory();
                awaitingCreateInput.put(viewer.getUniqueId(), district);
                DCMessage.sendGeneral(viewer, "Type the new NPC ID and Display Name in chat: &#FFFFFF<id> <Short Name>");
                DCMessage.sendInfo(viewer, "Example: &#FFFFFFsenator_kane Senator Kane &7(or type &#EF4444cancel &7to abort)");
            });

            inventory.setItem(46, GemShopGuiFrame.createSimpleItem(Material.BARRIER, "&#EF4444Close Studio", List.of(), false));
            actions.put(46, click -> viewer.closeInventory());

            inventory.setItem(47, GemShopGuiFrame.createHead(GuiHeadCatalog.FILTER_SORT,
                    "&#38BDF8Filter: " + filter.label,
                    List.of(" ", "&7Click to cycle All / Missing / Placed."), false));
            actions.put(47, click -> {
                this.filter = this.filter.next();
                this.page = 0;
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            if (page > 0) {
                inventory.setItem(48, GemShopGuiFrame.createHead(GuiHeadCatalog.PREV_PAGE, "&#FBBF24« Prev Page", List.of(), false));
                actions.put(48, click -> {
                    this.page--;
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                });
            }

            inventory.setItem(49, GemShopGuiFrame.createHead(GuiHeadCatalog.CAT_GLOBAL,
                    "&#38BDF8Fast Travel Warps",
                    List.of(" ", "&7Click to open the District Warp Network (/warp)."), false));
            actions.put(49, click -> {
                var warpGui = plugin.getWarpMenuGUI();
                if (warpGui != null) {
                    GemShopGuiFrame.pushBack(viewer, "NPC Studio",
                            () -> new StudioHolder(viewer, district, filter, page).getInventory());
                    warpGui.open(viewer);
                }
            });

            if (page + 1 < maxPages) {
                inventory.setItem(50, GemShopGuiFrame.createHead(GuiHeadCatalog.NEXT_PAGE, "&#FBBF24Next Page »", List.of(), false));
                actions.put(50, click -> {
                    this.page++;
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                });
            }
        }

        private void handleCharacterClick(NpcCharacter c, ClickType click, boolean fromStatusPane) {
            boolean placeNow = (fromStatusPane && click == ClickType.LEFT) || click == ClickType.SHIFT_LEFT;
            if (placeNow) {
                Location here = viewer.getLocation().clone();
                here.setX(here.getBlockX() + 0.5);
                here.setZ(here.getBlockZ() + 0.5);
                String wName = here.getWorld() != null ? here.getWorld().getName() : district.getDefaultWorld();
                NpcAnchorSpec prev = c.getPrimaryAnchor();
                String anchorId = prev != null ? prev.getAnchorId() : (c.getId() + "_default");
                String anchorKey = prev != null ? prev.getAnchorKey() : "default";
                NpcAnchorSpec spec = new NpcAnchorSpec(
                        anchorId, c.getId(), anchorKey, district.getId(),
                        wName, here.getX(), here.getY(), here.getZ(), here.getYaw(), here.getPitch()
                );
                if (prev != null) {
                    spec.setEngineMode(prev.getEngineMode());
                    spec.setModelId(prev.getModelId());
                    spec.setIdleAnimation(prev.getIdleAnimation());
                    spec.setInteractAnimation(prev.getInteractAnimation());
                    spec.setPose(prev.getPose());
                    spec.setScale(prev.getScale());
                    spec.setLookAtPlayer(prev.isLookAtPlayer());
                    spec.setVisibilityRule(prev.getVisibilityRule());
                }
                spec.setReplicateSpawnDimensions(wName.toLowerCase(Locale.ROOT).contains("main") || wName.equalsIgnoreCase("spawn_main"));
                spec.setSituationGuide(c.getSituationNote());
                arcRegistry.saveAnchorLocation(spec);
                migrationService.spawnAnchorAllDimensions(spec);
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.4f);
                DCMessage.sendGeneral(viewer, "Placed &#FFFFFF" + c.getShortName() + " &#0CBF93right at your position ("
                        + here.getBlockX() + ", " + here.getBlockY() + ", " + here.getBlockZ() + ").");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                return;
            }
            if (click == ClickType.SHIFT_RIGHT) {
                NpcAnchorSpec spec = c.getPrimaryAnchor();
                if (spec == null) {
                    DCMessage.sendWarning(viewer, "Place " + c.getShortName() + " first before cycling Engine Mode.");
                    return;
                }
                NpcEngineMode[] modes = NpcEngineMode.values();
                NpcEngineMode next = modes[(spec.getEngineMode().ordinal() + 1) % modes.length];
                spec.setEngineMode(next);
                c.setEngineType(next.isModelEngine() ? "MODEL_ENGINE" : "PLAYER");
                arcRegistry.saveAnchorLocation(spec);
                migrationService.spawnAnchorAllDimensions(spec);
                DCMessage.sendGeneral(viewer, "Switched &#FFFFFF" + c.getShortName() + " &#0CBF93engine mode -> &#C084FC" + next.name());
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                return;
            }
            if (!fromStatusPane && click.isRightClick()) {
                var edGui = plugin.getNpcEditorGUI();
                if (edGui != null) {
                    edGui.open(viewer, c.getId());
                } else if (skinBakeGUI != null) {
                    skinBakeGUI.openChar(viewer, c.getId());
                }
                return;
            }
            // TP to Anchor (or District Hub) cleanly
            viewer.closeInventory();
            NpcAnchorSpec primary = c.getPrimaryAnchor();
            if (primary != null && primary.toLocation() != null) {
                viewer.teleport(primary.toLocation());
                DCMessage.sendWarp(viewer, "Teleported to &#FFFFFF" + c.getShortName() + " &#BAE6FDanchor.");
            } else {
                teleportToDistrictHub(viewer, district);
            }
        }

        private boolean isPlaced(NpcCharacter c) {
            for (NpcAnchorSpec a : arcRegistry.getAnchorsForCharacter(c.getId())) {
                if (backend.hasAnchor(a.getAnchorId())) return true;
            }
            return backend.hasAnchor(c.getId() + "_default");
        }
    }

    private void teleportToDistrictHub(Player p, StoryDistrict d) {
        if (d == StoryDistrict.PORT_BLACKMARKET) {
            zoneManager.warpPlayer(p, "port_blackmarket");
        } else if (d == StoryDistrict.CASINO_CLUB) {
            zoneManager.warpPlayer(p, "casino_vip");
        } else if (d == StoryDistrict.ABYSSAL) {
            zoneManager.warpPlayer(p, "abyssal");
        } else if (d == StoryDistrict.SLUMS) {
            zoneManager.warpPlayer(p, "slums");
        } else if (d == StoryDistrict.CITADEL) {
            zoneManager.warpPlayer(p, "citadel");
        } else {
            zoneManager.warpPlayer(p, "command");
        }
    }

    private void showDistrictBeacons(Player viewer, StoryDistrict district) {
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.3f);
        List<Location> beaconLocs = new ArrayList<>();
        for (NpcCharacter c : arcRegistry.getCharactersByDistrict(district)) {
            for (NpcAnchorSpec spec : arcRegistry.getAnchorsForCharacter(c.getId())) {
                Location l = spec.toLocation();
                if (l != null && l.getWorld() != null && l.getWorld().equals(viewer.getWorld())) {
                    beaconLocs.add(l);
                }
            }
        }
        DCMessage.sendInfo(viewer, "Highlighting &#FFFFFF" + beaconLocs.size()
                + " &#BAE6FD" + district.getShortTitle() + " anchors in &#FFFFFF" + viewer.getWorld().getName() + " &#BAE6FDfor 15s.");
        if (beaconLocs.isEmpty()) return;
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(56, 189, 248), 1.6f);
        for (int t = 0; t < 15; t++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!viewer.isOnline()) return;
                for (Location l : beaconLocs) {
                    if (!l.getWorld().equals(viewer.getWorld())) continue;
                    for (double dy = 0.2; dy <= 5.5; dy += 0.6) {
                        viewer.spawnParticle(Particle.DUST, l.getX(), l.getY() + dy, l.getZ(), 1, 0.05, 0.05, 0.05, 0, dust);
                    }
                }
            }, t * 20L);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof StudioHolder holder)) return;
        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= 54) return;
        Consumer<ClickType> action = holder.actions.get(event.getRawSlot());
        if (action != null) {
            action.accept(event.getClick());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCreateInputChat(AsyncPlayerChatEvent event) {
        Player p = event.getPlayer();
        StoryDistrict dist = awaitingCreateInput.remove(p.getUniqueId());
        if (dist == null) return;
        event.setCancelled(true);
        String msg = event.getMessage().trim();
        if (msg.equalsIgnoreCase("cancel") || msg.isEmpty()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                DCMessage.sendWarning(p, "Cancelled custom NPC creation.");
                open(p, dist, FilterMode.ALL, 0);
            });
            return;
        }
        String[] split = msg.split("\\s+", 2);
        String rawId = split[0];
        String name = split.length > 1 ? split[1] : split[0];
        Bukkit.getScheduler().runTask(plugin, () -> {
            Location loc = p.getLocation().clone();
            loc.setX(loc.getBlockX() + 0.5);
            loc.setZ(loc.getBlockZ() + 0.5);
            if (arcRegistry.createCustomCharacter(rawId, name, dist, "Field Contact", loc)) {
                NpcCharacter created = arcRegistry.getCharacter(rawId.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_"));
                if (created != null && created.getPrimaryAnchor() != null) {
                    migrationService.spawnAnchorAllDimensions(created.getPrimaryAnchor());
                }
                DCMessage.sendGeneral(p, "Created & deployed &#FFFFFF" + name + " &#0CBF93in " + dist.getFullTitle() + "!");
            } else {
                DCMessage.sendError(p, "Could not create NPC '" + rawId + "' (ID already exists or invalid).");
            }
            open(p, dist, FilterMode.ALL, 0);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        awaitingCreateInput.remove(event.getPlayer().getUniqueId());
    }

    private static List<String> wrapText(String raw, int width) {
        if (raw == null || raw.isBlank()) return List.of("No placement guide recorded.");
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String w : raw.split("\\s+")) {
            if (line.length() + w.length() + 1 > width && !line.isEmpty()) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (!line.isEmpty()) line.append(' ');
            line.append(w);
        }
        if (!line.isEmpty()) out.add(line.toString());
        return out;
    }
}
