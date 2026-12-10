package dc.dcessentials.modules.npc.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.NpcZoneManager;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcZone;
import dc.dcessentials.modules.npc.model.StoryDistrict;
import dc.dcessentials.modules.npc.util.DragoncoteColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.function.Consumer;

/**
 * GemShop-aligned 54-Slot Sanctuary & Multiverse Transit Menu (/warp, /warps, /dcnpc warpmenu).
 * Features 4 sector tabs on the stationary right sidebar, clean AIR canvas, cursor-preserving
 * recalibration, and direct Shift-Click routing into the unified /dcnpc Setup Studio.
 */
public class WarpMenuGUI implements Listener {

    private enum TransitSector {
        ALL(0, "All Sectors", "&#38BDF8", GuiHeadCatalog.CAT_GLOBAL),
        SANCTUARY(1, "Sanctuary Hub", "&#0CBF93", GuiHeadCatalog.CAT_OVERWORLD),
        LOWERCITY(2, "LowerCity", "&#EC4899", GuiHeadCatalog.CAT_LOWERCITY),
        SPIRE_ABYSSAL(3, "Spire & Rifts", "&#C084FC", GuiHeadCatalog.CAT_END);

        final int index;
        final String label;
        final String hex;
        final String headTexture;

        TransitSector(int index, String label, String hex, String headTexture) {
            this.index = index;
            this.label = label;
            this.hex = hex;
            this.headTexture = headTexture;
        }
    }

    public static class BindTarget {
        public final String charId;
        public final Integer stageNum;
        public final String stepId;

        public BindTarget(String charId, Integer stageNum) {
            this(charId, stageNum, null);
        }

        public BindTarget(String charId, Integer stageNum, String stepId) {
            this.charId = charId;
            this.stageNum = stageNum;
            this.stepId = stepId;
        }
    }

    private final NpcZoneManager zoneManager;
    private NpcTrackerGUI trackerGUI;
    private NpcEditorGUI npcEditorGUI;
    private NpcSingleStageGUI singleStageGUI;

    private final Map<UUID, BindTarget> bindTargets = new HashMap<>();

    public WarpMenuGUI(NpcZoneManager zoneManager) {
        this.zoneManager = zoneManager;
    }

    public void setTrackerGUI(NpcTrackerGUI trackerGUI) {
        this.trackerGUI = trackerGUI;
    }

    public void setNpcEditorGUI(NpcEditorGUI npcEditorGUI) {
        this.npcEditorGUI = npcEditorGUI;
    }

    public void setSingleStageGUI(NpcSingleStageGUI singleStageGUI) {
        this.singleStageGUI = singleStageGUI;
    }

    public void openForBinding(Player player, String charId, Integer stageNum) {
        if (player == null || charId == null) return;
        GemShopGuiFrame.captureOpenParent(player);
        bindTargets.put(player.getUniqueId(), new BindTarget(charId.toLowerCase(Locale.ROOT), stageNum, null));
        WarpHolder holder = new WarpHolder(player, TransitSector.ALL, 0, true, charId.toLowerCase(Locale.ROOT));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 0.8f, 1.35f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    public void openForStepBinding(Player player, String stepId, String returnCharId) {
        if (player == null || stepId == null) return;
        GemShopGuiFrame.captureOpenParent(player);
        String charKey = returnCharId != null ? returnCharId.toLowerCase(Locale.ROOT) : "corvus";
        bindTargets.put(player.getUniqueId(), new BindTarget(charKey, null, stepId.toLowerCase(Locale.ROOT)));
        WarpHolder holder = new WarpHolder(player, TransitSector.ALL, 0, true, charKey);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 0.8f, 1.35f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    public void open(Player player) {
        if (player == null || !player.isOnline()) return;
        GemShopGuiFrame.captureOpenParent(player);
        bindTargets.remove(player.getUniqueId());
        WarpHolder holder = new WarpHolder(player, TransitSector.ALL, 0, false, null);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 0.8f, 1.4f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    private final class WarpHolder implements DceGui {
        private final Player viewer;
        private final Inventory inventory;
        private final Map<Integer, Consumer<ClickType>> actions = new HashMap<>();
        private final boolean bindingMode;
        private final String bindingCharId;
        private TransitSector sector;
        private int page;

        WarpHolder(Player viewer, TransitSector sector, int page, boolean bindingMode, String bindingCharId) {
            this.viewer = viewer;
            this.sector = sector;
            this.page = page;
            this.bindingMode = bindingMode;
            this.bindingCharId = bindingCharId;
            String title = bindingMode && bindingCharId != null
                    ? GemShopGuiFrame.resolveTitle(viewer, "Bind Warp", bindingCharId.toUpperCase(Locale.ROOT), "&#FBBF24")
                    : GemShopGuiFrame.resolveTitle(viewer, "Fast Travel", sector.label, sector.hex);
            this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
            render();
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        void render() {
            actions.clear();
            GemShopGuiFrame.applyChrome(inventory, sector.index, -1);

            boolean isAdmin = hasAdminPerm(viewer);
            Collection<NpcZone> allZones = zoneManager.getAllZones();
            long onlineAnchors = allZones.stream().filter(NpcZone::isMapped).count();

            // Slot 0: Hub Identity
            List<String> hubLore = new ArrayList<>();
            hubLore.add(" ");
            hubLore.add("&7┃ Total Districts: &#FFFFFF" + allZones.size());
            hubLore.add("&f┃ &7Calibrated Anchors: &#0CBF93" + onlineAnchors + "&7/&f" + allZones.size());
            hubLore.add("&f┃ &7Active Sector: " + sector.hex + sector.label);
            hubLore.add(" ");
            if (bindingMode && bindingCharId != null) {
                hubLore.add("&#FBBF24Click any district below to bind");
                hubLore.add("&#FFFFFF" + bindingCharId.toUpperCase(Locale.ROOT) + " &#FBBF24to that warp point.");
            } else {
                hubLore.add("&#38BDF8Click any destination to warp immediately.");
            }
            inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.INFO_ORB,
                    "&#84E2CD&lSanctuary Transit Network",
                    hubLore,
                    false
            ));

            // Sidebar Tabs (Slots 17, 26, 35, 44)
            for (TransitSector tab : TransitSector.values()) {
                int slot = GemShopGuiFrame.SIDEBAR_SLOTS[tab.index];
                boolean active = (tab == sector);
                List<NpcZone> matching = filterZones(allZones, tab);
                long calibrated = matching.stream().filter(NpcZone::isMapped).count();

                inventory.setItem(slot, GemShopGuiFrame.createHead(
                        tab.headTexture,
                        tab.hex + "&l" + tab.label,
                        List.of(
                                " ",
                                "&7┃ Destinations: &#FFFFFF" + matching.size(),
                                "&f┃ &7Calibrated: &#0CBF93" + calibrated + "&7/&f" + matching.size(),
                                " ",
                                active ? "&#34D399▶ Viewing Sector" : "&#FDE047Click to Switch Sector"
                        ),
                        active
                ));
                actions.put(slot, click -> {
                    this.sector = tab;
                    this.page = 0;
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.25f);
                });
            }

            // Interior 6x4 District Cards (Slots 10..15, 19..24, 28..33, 37..42)
            List<NpcZone> filtered = filterZones(allZones, sector);
            int perPage = GemShopGuiFrame.CANVAS_SLOTS.length;
            int maxPages = Math.max(1, (int) Math.ceil(filtered.size() / (double) perPage));
            if (page >= maxPages) page = maxPages - 1;
            if (page < 0) page = 0;

            int start = page * perPage;
            int end = Math.min(filtered.size(), start + perPage);
            for (int i = start; i < end; i++) {
                NpcZone zone = filtered.get(i);
                int slot = GemShopGuiFrame.CANVAS_SLOTS[i - start];
                boolean mapped = zone.getWarpLocation() != null && zone.getWarpLocation().getWorld() != null;

                List<String> lore = new ArrayList<>();
                lore.add("&8Sector: " + resolveSectorLabel(zone.getId()));
                lore.add(" ");
                lore.add("&7┃ Command: &#FBBF24/warp " + zone.getId()
                        + (zone.getAliases().isEmpty() ? "" : " &8(/warp " + zone.getAliases().get(0) + ")"));
                if (mapped) {
                    var loc = zone.getWarpLocation();
                    lore.add("&f┃ &7Status: &#0CBF93✔ Online & Calibrated");
                    lore.add("&f┃ &7Coords: &f" + loc.getWorld().getName()
                            + " &8(" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")");
                } else {
                    lore.add("&f┃ &7Status: &#FDE047⚡ Standby &8(/" + zone.getWarpCommand() + ")");
                }
                lore.add("&f┃ &7Contacts: &#FFFFFF" + zone.getBoundNpcIds().size() + " NPCs");
                lore.add(" ");
                if (bindingMode) {
                    lore.add("&#FBBF24▶ Click: Bind NPC to this Warp");
                } else {
                    lore.add("&#34D399▶ Left-Click: Fast Travel Now");
                    if (isAdmin) {
                        lore.add("&#FBBF24▶ Right-Click: Calibrate Warp Here");
                        lore.add("&#C084FC▶ Shift-Click: Open in NPC Studio");
                    }
                }

                inventory.setItem(slot, GemShopGuiFrame.createHead(
                        resolveZoneHead(zone.getId()),
                        (mapped ? "&#38BDF8" : "&7") + "&l" + zone.getDisplayName(),
                        lore,
                        false
                ));
                actions.put(slot, click -> handleZoneClick(zone, click));
            }

            // Bottom Slot 45: Viewer Telemetry
            String curWorld = viewer.getWorld() != null ? viewer.getWorld().getName() : "unknown";
            inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createPlayerHead(
                    viewer,
                    "&#84E2CD&l" + viewer.getName() + " &8| Transit",
                    List.of(
                            " ",
                            "&7┃ World: &#FFFFFF" + curWorld,
                            "&f┃ &7Position: &f" + viewer.getLocation().getBlockX()
                                    + ", " + viewer.getLocation().getBlockY()
                                    + ", " + viewer.getLocation().getBlockZ(),
                            "&f┃ &7Keystone Gate: &#0CBF93Active"
                    )
            ));

            // Bottom Slot 46: Contextual Back or Close
            if (bindingMode || GemShopGuiFrame.hasBack(viewer)) {
                inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
                actions.put(GemShopGuiFrame.BACK_SLOT, click -> {
                    bindTargets.remove(viewer.getUniqueId());
                    GemShopGuiFrame.goBack(viewer);
                });
            } else {
                inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createSimpleItem(
                        Material.BARRIER, "&#EF4444&lClose Navigation",
                        List.of(" ", "&7┃ Click to close transit menu."), false));
                actions.put(GemShopGuiFrame.BACK_SLOT, click -> viewer.closeInventory());
            }

            // Bottom Pagination (only when > 1 page)
            if (maxPages > 1) {
                if (page > 0) {
                    inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                            GuiHeadCatalog.PREV_PAGE, "&#38BDF8&l« Previous", List.of(), false));
                    actions.put(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, click -> {
                        this.page--;
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    });
                }
                if (page + 1 < maxPages) {
                    inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                            GuiHeadCatalog.NEXT_PAGE, "&#38BDF8&lNext »", List.of(), false));
                    actions.put(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, click -> {
                        this.page++;
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    });
                }
            }

            // Bottom Slot 51: Admin direct link to unified /dcnpc Studio (replaces old Wand/Tracker loop)
            if (isAdmin) {
                inventory.setItem(GemShopGuiFrame.ADMIN_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.ADMIN_EDITOR,
                        "&#C084FC&lNPC Placement Studio",
                        List.of(
                                " ",
                                "&7┃ Manage storyline & ambient NPCs,",
                                "&f┃ &7anchors, skins, and placements.",
                                " ",
                                "&#C084FC▶ Click to Open /dcnpc Studio"
                        ),
                        false
                ));
                actions.put(GemShopGuiFrame.ADMIN_SLOT, click -> {
                    var studio = DCCosmetics.getInstance() != null
                            ? DCCosmetics.getInstance().getNpcPlacementStudioGUI() : null;
                    if (studio != null) {
                        GemShopGuiFrame.pushBack(viewer, "Fast Travel",
                                () -> new WarpHolder(viewer, sector, page, bindingMode, bindingCharId).getInventory());
                        studio.open(viewer);
                    }
                });
            }
        }

        private void handleZoneClick(NpcZone zone, ClickType click) {
            if (bindingMode) {
                BindTarget bt = bindTargets.remove(viewer.getUniqueId());
                if (bt != null && DCCosmetics.getInstance() != null) {
                    var arcReg = DCCosmetics.getInstance().getStoryArcRegistry();
                    if (bt.stepId != null && arcReg != null) {
                        var step = arcReg.getStep(bt.stepId);
                        if (step != null) {
                            step.setWarpZoneId(zone.getId());
                            arcReg.saveStoryStep(step);
                            viewer.sendMessage(DragoncoteColor.PREFIX_SUCCESS + "Bound step §f" + step.getStepId()
                                    + " §ato warp zone §b" + zone.getDisplayName() + " §7(/warp " + zone.getId() + ")!");
                            viewer.playSound(viewer.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.5f);
                            if (singleStageGUI != null) {
                                singleStageGUI.openStoryStep(viewer, step.getStepId(), bt.charId);
                                return;
                            }
                        }
                    }
                    NpcCharacter arcChar = arcReg != null ? arcReg.getCharacter(bt.charId) : null;
                    if (arcChar != null && bt.stageNum == null) {
                        arcChar.setBoundWarpAlias(zone.getId());
                        arcChar.setZoneId(zone.getId());
                        arcReg.saveCharacterMeta(arcChar);
                    }
                    NpcCharacter c = DCCosmetics.getInstance().getNpcRegistry() != null
                            ? DCCosmetics.getInstance().getNpcRegistry().getCharacter(bt.charId) : null;
                    if (c != null) {
                        if (bt.stageNum != null) {
                            var stg = c.getStage(bt.stageNum);
                            if (stg != null) stg.setBoundWarpAlias(zone.getId());
                        } else {
                            c.setBoundWarpAlias(zone.getId());
                        }
                        DCCosmetics.getInstance().getNpcRegistry().saveCustomStages(DCCosmetics.getInstance().getDataFolder());
                    }
                    if (arcChar != null || c != null) {
                        String shortName = arcChar != null ? arcChar.getShortName() : c.getShortName();
                        viewer.sendMessage(DragoncoteColor.PREFIX_SUCCESS + "Bound " + shortName
                                + " to warp zone §b" + zone.getDisplayName() + " §7(/warp " + zone.getId() + ")!");
                        viewer.playSound(viewer.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.5f);
                        if (bt.stageNum != null && singleStageGUI != null) {
                            singleStageGUI.open(viewer, bt.charId, bt.stageNum);
                        } else if (npcEditorGUI != null) {
                            npcEditorGUI.open(viewer, bt.charId);
                        } else if (DCCosmetics.getInstance().getNpcPlacementStudioGUI() != null) {
                            DCCosmetics.getInstance().getNpcPlacementStudioGUI().openDistrictByZoneId(viewer, zone.getId());
                        }
                        return;
                    }
                }
            }

            boolean isAdmin = hasAdminPerm(viewer);
            if (isAdmin && click.isShiftClick()) {
                var studio = DCCosmetics.getInstance() != null
                        ? DCCosmetics.getInstance().getNpcPlacementStudioGUI() : null;
                if (studio != null) {
                    GemShopGuiFrame.pushBack(viewer, "Fast Travel",
                            () -> new WarpHolder(viewer, sector, page, false, null).getInventory());
                    studio.openDistrictByZoneId(viewer, zone.getId());
                } else {
                    StoryDistrict d = NpcPlacementStudioGUI.mapZoneToDistrict(zone.getId());
                    DCMessage.sendInfo(viewer, "District: &#FFFFFF" + d.getFullTitle());
                }
                return;
            }

            if (isAdmin && click == ClickType.RIGHT) {
                zoneManager.setZoneWarpLocation(zone.getId(), viewer.getLocation());
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.5f);
                DCMessage.sendWarp(viewer, "Set warp anchor for &#FFFFFF" + zone.getDisplayName() + " &#BAE6FDto your coordinates!");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                return;
            }

            viewer.closeInventory();
            zoneManager.warpPlayer(viewer, zone.getId());
        }
    }

    private static List<NpcZone> filterZones(Collection<NpcZone> all, TransitSector sector) {
        List<NpcZone> out = new ArrayList<>();
        for (NpcZone z : all) {
            if (z == null) continue;
            if (sector == TransitSector.ALL || resolveSector(z.getId()) == sector) {
                out.add(z);
            }
        }
        return out;
    }

    private static TransitSector resolveSector(String zoneId) {
        if (zoneId == null) return TransitSector.SANCTUARY;
        return switch (zoneId.toLowerCase(Locale.ROOT)) {
            case "slums", "casino", "casino_vip", "club_vip", "port_blackmarket" -> TransitSector.LOWERCITY;
            case "citadel", "spire", "abyssal" -> TransitSector.SPIRE_ABYSSAL;
            default -> TransitSector.SANCTUARY;
        };
    }

    private static String resolveSectorLabel(String zoneId) {
        return switch (resolveSector(zoneId)) {
            case LOWERCITY -> "LowerCity Underground & Strip";
            case SPIRE_ABYSSAL -> "Imperial Spire & Dimensional Rifts";
            default -> "Sanctuary Central Hub";
        };
    }

    private static String resolveZoneHead(String zoneId) {
        if (zoneId == null) return GuiHeadCatalog.CAT_OVERWORLD;
        return switch (zoneId.toLowerCase(Locale.ROOT)) {
            case "forge" -> GuiHeadCatalog.STAT_REFINEMENT;
            case "archives", "observatory" -> GuiHeadCatalog.SYNERGY_WISDOM;
            case "market", "stylist" -> GuiHeadCatalog.HUB_CUBE;
            case "auction", "bank" -> GuiHeadCatalog.DROP_GOLD_ORB;
            case "colosseum" -> GuiHeadCatalog.STAT_OFFENSE;
            case "fisherman" -> GuiHeadCatalog.CAT_FISHING;
            case "mines" -> GuiHeadCatalog.CAT_MINING;
            case "farms" -> GuiHeadCatalog.CAT_FARMING;
            case "ruins" -> GuiHeadCatalog.DROP_SHADOW_ORB;
            case "north_gate" -> GuiHeadCatalog.STAT_BASTION;
            case "slums" -> GuiHeadCatalog.CAT_LOWERCITY;
            case "casino", "casino_vip", "club_vip" -> GuiHeadCatalog.CAT_CASINO;
            case "port_blackmarket" -> GuiHeadCatalog.CAT_GLOBAL;
            case "citadel", "spire" -> GuiHeadCatalog.DROP_CRIMSON_ORB;
            case "abyssal" -> GuiHeadCatalog.DROP_AMETHYST_ORB;
            default -> GuiHeadCatalog.CAT_OVERWORLD;
        };
    }

    private static boolean hasAdminPerm(Player p) {
        return p.hasPermission("dccosmetics.admin") || p.hasPermission("dragoncote.admin") || p.isOp();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof WarpHolder holder)) return;
        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= GemShopGuiFrame.SIZE) return;
        Consumer<ClickType> action = holder.actions.get(slot);
        if (action != null) {
            action.accept(event.getClick());
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        bindTargets.remove(event.getPlayer().getUniqueId());
    }
}
