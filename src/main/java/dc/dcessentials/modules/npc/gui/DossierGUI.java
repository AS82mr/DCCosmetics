package dc.dcessentials.modules.npc.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.gui.ProfileGUI;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.npc.MemoryShardService;
import dc.dcessentials.modules.npc.NpcDialogueEngine;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcStage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * GemShop-framed Personnel Dossiers, 25-Chapter Storyline Timeline,
 * and Sound-First Corvus Memory Shards Archive (/lore & /timeline).
 */
public class DossierGUI implements CommandExecutor, TabCompleter, Listener {

    private enum Tab {
        DOSSIERS,
        TIMELINE,
        MEMORIES
    }

    private static final int TAB_DOSSIERS_SLOT = 17;
    private static final int TAB_TIMELINE_SLOT = 26;
    private static final int TAB_MEMORIES_SLOT = 35;
    private static final int SIDEBAR_WAYPOINT_SLOT = 44;

    private final NpcRegistry registry;
    private final NpcDialogueEngine dialogueEngine;

    public DossierGUI(NpcRegistry registry, NpcDialogueEngine dialogueEngine) {
        this.registry = registry;
        this.dialogueEngine = dialogueEngine;
    }

    private final class Session implements DceGui {
        private final Player player;
        private final Inventory inventory;
        private Tab activeTab;
        private int sector;
        private int page;
        private final Map<Integer, String> slotActions = new HashMap<>();

        Session(Player player, Tab activeTab, int sector) {
            this.player = player;
            this.activeTab = activeTab;
            this.sector = Math.max(1, Math.min(4, sector));
            this.page = 0;
            String title = GemShopGuiFrame.resolveTitle(player, "Storyline", "Dossier", "&#C084FC");
            this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
            refresh();
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        void refresh() {
            slotActions.clear();
            int sidebarIdx = switch (activeTab) {
                case DOSSIERS -> 0;
                case TIMELINE -> 1;
                case MEMORIES -> 2;
            };
            GemShopGuiFrame.applyChrome(inventory, sidebarIdx, -1);

            int metCount = dialogueEngine.getMetCount(player);
            int totalNpcs = registry.getAllCharacters().size();
            int currentIdx = dialogueEngine.getPlayerTimelineIndex(player);
            List<String> timeline = registry.getTimelineOrder();
            MemoryShardService memSvc = dialogueEngine.getMemoryShardService();
            int memCount = memSvc != null ? memSvc.getUnlockedCount(player) : 0;
            int totalMems = memSvc != null ? memSvc.getAllShards().size() : 8;

            // Slot 0: Hub Overview
            inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.HUB_CUBE,
                    "&#C084FC&lStoryline & Dossiers",
                    List.of(
                            " ",
                            "&7┃ Contacts Met: &f" + metCount + "&7/&f" + totalNpcs,
                            "&f┃ &7Chapter Progress: &f" + Math.min(currentIdx, timeline.size()) + "&7/&f" + timeline.size(),
                            "&f┃ &7Memory Shards: &#C084FC" + memCount + "&7/&f" + totalMems,
                            " ",
                            "&7Use the right sidebar tabs to inspect",
                            "&7contacts, active tasks, and memory echoes."
                    ),
                    false
            ));

            // Sidebar (17, 26, 35, 44)
            inventory.setItem(TAB_DOSSIERS_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.INFO_ORB,
                    "&#38BDF8&lPersonnel Dossiers",
                    List.of(
                            " ",
                            "&7┃ Sector Filter: &fSector " + sector,
                            "&f┃ &7Discovered: &f" + metCount + "&7/&f" + totalNpcs,
                            " ",
                            activeTab == Tab.DOSSIERS ? "&#34D399Viewing Personnel Files!" : "&#FDE047Click to browse contacts!"
                    ),
                    activeTab == Tab.DOSSIERS
            ));

            inventory.setItem(TAB_TIMELINE_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_GLOBAL,
                    "&#FBBF24&lQuest Timeline",
                    List.of(
                            " ",
                            "&7┃ Current Chapter: &f" + Math.min(currentIdx, timeline.size()) + "&7/&f" + timeline.size(),
                            "&f┃ &7Shows live map-anchored tasks.",
                            " ",
                            activeTab == Tab.TIMELINE ? "&#34D399Inspecting Timeline!" : "&#FDE047Click to view chapters!"
                    ),
                    activeTab == Tab.TIMELINE
            ));

            inventory.setItem(TAB_MEMORIES_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.DROP_AMETHYST_ORB,
                    "&#C084FC&lCorvus Memory Shards",
                    List.of(
                            " ",
                            "&7┃ Recovered: &#C084FC" + memCount + "&7/&f" + totalMems,
                            "&f┃ &7Replay 3s childhood audio flashbacks.",
                            " ",
                            activeTab == Tab.MEMORIES ? "&#34D399Inspecting Memory Archive!" : "&#FDE047Click to open memories!"
                    ),
                    activeTab == Tab.MEMORIES
            ));

            String activeTargetId = resolveActiveTargetCharId(currentIdx, timeline);
            NpcCharacter activeTargetChar = activeTargetId != null ? registry.getCharacter(activeTargetId) : null;
            inventory.setItem(SIDEBAR_WAYPOINT_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_OVERWORLD,
                    activeTargetChar != null
                            ? "&#10B981&lTrack: &f" + activeTargetChar.getShortName()
                            : "&#10B981&lStoryline Complete",
                    List.of(
                            " ",
                            activeTargetChar != null
                                    ? "&7┃ Lock 3D HUD Waypoint onto active contact."
                                    : "&7┃ All storyline chapters finished!",
                            " ",
                            activeTargetChar != null ? "&#10B981Click to lock Waypoint!" : "&aStoryline Finished"
                    ),
                    false
            ));

            // Render active canvas (Slots 10..42 interior)
            int maxPages = switch (activeTab) {
                case DOSSIERS -> renderDossiersCanvas();
                case TIMELINE -> renderTimelineCanvas(currentIdx, timeline);
                case MEMORIES -> renderMemoriesCanvas(memSvc);
            };

            // Bottom Rail Telemetry + Nav (Slots 45..52)
            String activeObj = "All chapters completed";
            NpcStage activeStage = dialogueEngine.getActiveStageForPlayer(player);
            if (activeStage != null) {
                activeObj = activeStage.getObjective();
            }
            inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PITY_GAUGE,
                    "&#84E2CD&lActive Objective",
                    List.of(
                            " ",
                            "&7┃ Target: &f" + (activeTargetChar != null ? activeTargetChar.getShortName() : "None"),
                            "&f┃ &7Directive: &#FDE68A" + activeObj
                    ),
                    false
            ));

            inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(player));

            if (page > 0) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.PREV_PAGE,
                        "&#38BDF8&l« Previous Page",
                        List.of(" ", "&7┃ Page " + page + " of " + maxPages),
                        false
                ));
            }
            if (page + 1 < maxPages) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.NEXT_PAGE,
                        "&#38BDF8&lNext Page »",
                        List.of(" ", "&7┃ Page " + (page + 2) + " of " + maxPages),
                        false
                ));
            }

            if (activeTab == Tab.DOSSIERS) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.FILTER_SORT,
                        "&#FBBF24&lSector Filter: &fSector " + sector,
                        List.of(
                                " ",
                                "&7┃ Showing contacts in Sector " + sector + ".",
                                " ",
                                "&#FDE047Click to cycle Sectors 1 → 4!"
                        ),
                        false
                ));
            }
        }

        private int renderDossiersCanvas() {
            List<NpcCharacter> list = new ArrayList<>();
            for (NpcCharacter c : registry.getAllCharacters()) {
                if (c.getSector() == sector) list.add(c);
            }
            int perPage = GemShopGuiFrame.CANVAS_SLOTS.length;
            int maxPages = Math.max(1, (int) Math.ceil((double) list.size() / perPage));
            if (page >= maxPages) page = maxPages - 1;

            int start = page * perPage;
            int end = Math.min(list.size(), start + perPage);
            var zoneMgr = DCCosmetics.getInstance().getNpcZoneManager();

            for (int idx = start; idx < end; idx++) {
                NpcCharacter c = list.get(idx);
                int slot = GemShopGuiFrame.CANVAS_SLOTS[idx - start];
                boolean met = dialogueEngine.hasMetNpc(player, c.getId());
                String zoneName = (zoneMgr != null && c.getZoneId() != null)
                        ? zoneMgr.getZoneDisplayName(c.getZoneId())
                        : "Sanctuary";

                ItemStack card;
                if (met) {
                    card = GemShopGuiFrame.createSimpleItem(
                            c.getIcon() != null ? c.getIcon() : Material.PAPER,
                            c.getHexColor() + "&l" + c.getShortName() + " &8— &f" + c.getRole(),
                            List.of(
                                    " ",
                                    "&7┃ Faction: " + registry.getFactionHex(c.getFaction()) + c.getFaction(),
                                    "&f┃ &7Location: &e" + zoneName,
                                    "&f┃ &7Note: &7&o\"" + c.getQuote() + "\"",
                                    " ",
                                    "&#10B981Click to lock 3D HUD Waypoint!"
                            ),
                            false
                    );
                } else {
                    card = GemShopGuiFrame.createSimpleItem(
                            Material.GRAY_DYE,
                            "&7??? &8— &7Unknown Contact",
                            List.of(
                                    " ",
                                    "&7┃ District: &e" + zoneName,
                                    "&f┃ &7Speak with this character in-world to",
                                    "&f┃ &7decrypt their dossier (+$500 & +15 XP).",
                                    " ",
                                    "&#FBBF24Click to track general district!"
                            ),
                            false
                    );
                }
                inventory.setItem(slot, card);
                slotActions.put(slot, "track:" + c.getId());
            }
            return maxPages;
        }

        private int renderTimelineCanvas(int currentIdx, List<String> timeline) {
            int perPage = GemShopGuiFrame.CANVAS_SLOTS.length;
            int maxPages = Math.max(1, (int) Math.ceil((double) timeline.size() / perPage));
            if (page >= maxPages) page = maxPages - 1;

            int start = page * perPage;
            int end = Math.min(timeline.size(), start + perPage);
            var zoneMgr = DCCosmetics.getInstance().getNpcZoneManager();

            for (int i = start; i < end; i++) {
                String node = timeline.get(i);
                String[] parts = node.split(":");
                String charId = parts[0];
                int stgNum = parts.length > 1 ? parseSafe(parts[1], 1) : 1;
                NpcCharacter c = registry.getCharacter(charId);
                NpcStage stg = c != null ? c.getStage(stgNum) : null;
                String charName = c != null ? c.getShortName() : charId;
                String zoneName = (zoneMgr != null && c != null && c.getZoneId() != null)
                        ? zoneMgr.getZoneDisplayName(c.getZoneId())
                        : "Sanctuary";
                int chapNum = i + 1;
                int slot = GemShopGuiFrame.CANVAS_SLOTS[i - start];

                if (chapNum < currentIdx) {
                    inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                            Material.LIME_DYE,
                            "&#10B981&l✔ Ch." + chapNum + ": &f" + (stg != null ? stg.getTitle() : charName),
                            List.of(
                                    " ",
                                    "&7┃ Contact: &f" + charName,
                                    "&f┃ &7District: &7" + zoneName,
                                    "&f┃ &7Status: " + FontImageUtil.tag("state_ready")
                            ),
                            false
                    ));
                } else if (chapNum == currentIdx) {
                    int prog = stg != null ? dialogueEngine.getStageActionProgress(player, charId, stgNum) : 0;
                    int goal = stg != null ? stg.getActionCount() : 1;
                    boolean hasAct = stg != null && stg.hasPhysicalAction();
                    List<String> lore = new ArrayList<>();
                    lore.add(" ");
                    lore.add("&7┃ Contact: &f" + charName + " &8(" + zoneName + ")");
                    lore.add("&f┃ &7Directive: &#FDE68A" + (stg != null ? stg.getObjective() : "Speak with " + charName));
                    if (hasAct) {
                        lore.add("&f┃ &7Task Progress: &f" + prog + "&7/&f" + goal
                                + (prog >= goal ? " &#10B981(Ready to Claim!)" : " &#FBBF24(In World)"));
                    }
                    lore.add(" ");
                    lore.add("&#10B981Click to lock 3D HUD Waypoint!");

                    inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                            Material.BEACON,
                            "&#FBBF24&l▶ Active Ch." + chapNum + ": &f" + (stg != null ? stg.getTitle() : charName),
                            lore,
                            true
                    ));
                    slotActions.put(slot, "track:" + charId);
                } else {
                    inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                            Material.GRAY_STAINED_GLASS_PANE,
                            "&7Ch." + chapNum + ": Classified",
                            List.of(" ", "&7┃ Complete prior chapters to unlock."),
                            false
                    ));
                }
            }
            return maxPages;
        }

        private int renderMemoriesCanvas(MemoryShardService memSvc) {
            if (memSvc == null) return 1;
            List<MemoryShardService.MemoryShard> shards = memSvc.getAllShards();
            int perPage = GemShopGuiFrame.CANVAS_SLOTS.length;
            int maxPages = Math.max(1, (int) Math.ceil((double) shards.size() / perPage));
            if (page >= maxPages) page = maxPages - 1;

            int start = page * perPage;
            int end = Math.min(shards.size(), start + perPage);
            var puzzleDirector = DCCosmetics.getInstance().getMemoryPuzzleDirector();
            String puzzleStrip = puzzleDirector != null ? puzzleDirector.buildPuzzleStrip(player) : "";
            for (int i = start; i < end; i++) {
                MemoryShardService.MemoryShard shard = shards.get(i);
                int slot = GemShopGuiFrame.CANVAS_SLOTS[i - start];
                boolean unlocked = dialogueEngine.isMemoryUnlocked(player, shard.id());
                var variant = dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.parse(shard.id());
                String districtInfo = (variant != null) ? ("&7┃ Memory Anchor: &f" + variant.getDistrictName() + " &8(Fragment #" + variant.getPieceIndex() + "/8)") : "";
                if (unlocked) {
                    List<String> lore = new ArrayList<>();
                    lore.add(" ");
                    if (!districtInfo.isEmpty()) lore.add(districtInfo);
                    lore.add("&7┃ " + shard.souvenirDesc());
                    lore.add("&f┃ &o\"" + shard.whisperLine() + "\"");
                    if (!puzzleStrip.isEmpty()) {
                        lore.add("&f┃ &7Puzzle Progress: " + puzzleStrip);
                    }
                    lore.add(" ");
                    lore.add("&#C084FCLeft-Click: Replay 3s audio flash!");
                    lore.add("&#E2E8F0Shift-Click: Enter 12s B&W Memory Diorama!");
                    inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                            shard.icon(),
                            "&#C084FC&l" + shard.title(),
                            lore,
                            true
                    ));
                    slotActions.put(slot, "memory:" + shard.id());
                } else {
                    List<String> lore = new ArrayList<>();
                    lore.add(" ");
                    if (!districtInfo.isEmpty()) lore.add(districtInfo);
                    lore.add("&7┃ Shatter Memory Chains in Phase III Rifts,");
                    lore.add("&f┃ &7storyline convergences, or Sanctuary chests.");
                    if (!puzzleStrip.isEmpty()) {
                        lore.add("&f┃ &7Puzzle Progress: " + puzzleStrip);
                    }
                    inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                            Material.COAL,
                            "&8??? • Lost Memory Piece" + (variant != null ? " #" + variant.getPieceIndex() : ""),
                            lore,
                            false
                    ));
                }
            }
            return maxPages;
        }

        private String resolveActiveTargetCharId(int currentIdx, List<String> timeline) {
            if (currentIdx >= 1 && currentIdx <= timeline.size()) {
                return timeline.get(currentIdx - 1).split(":")[0];
            }
            return null;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            DCMessage.sendError(sender, "Only players can open lore dossiers.");
            return true;
        }

        int sector = 1;
        if (args.length > 0) {
            sector = parseSafe(args[0], 1);
        }

        if (label.equalsIgnoreCase("timeline") || label.equalsIgnoreCase("storyline") || label.equalsIgnoreCase("questline")) {
            openTimeline(player);
        } else {
            openDossier(player, sector);
        }
        return true;
    }

    public void openDossier(Player player, int sector) {
        GemShopGuiFrame.captureOpenParent(player);
        Session session = new Session(player, Tab.DOSSIERS, sector);
        GemShopGuiFrame.transition(player, session.getInventory());
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
    }

    public void openTimeline(Player player) {
        GemShopGuiFrame.captureOpenParent(player);
        Session session = new Session(player, Tab.TIMELINE, 1);
        GemShopGuiFrame.transition(player, session.getInventory());
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
    }

    public void openMemories(Player player) {
        GemShopGuiFrame.captureOpenParent(player);
        Session session = new Session(player, Tab.MEMORIES, 1);
        GemShopGuiFrame.transition(player, session.getInventory());
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Session session)) return;
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;

        int slot = event.getRawSlot();
        if (slot == GemShopGuiFrame.BACK_SLOT) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.0f);
            GemShopGuiFrame.goBack(player);
            return;
        }
        if (slot == TAB_DOSSIERS_SLOT) {
            session.activeTab = Tab.DOSSIERS;
            session.page = 0;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            GemShopGuiFrame.refreshInPlace(player, session, session::refresh);
            return;
        }
        if (slot == TAB_TIMELINE_SLOT) {
            session.activeTab = Tab.TIMELINE;
            session.page = 0;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            GemShopGuiFrame.refreshInPlace(player, session, session::refresh);
            return;
        }
        if (slot == TAB_MEMORIES_SLOT) {
            session.activeTab = Tab.MEMORIES;
            session.page = 0;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
            GemShopGuiFrame.refreshInPlace(player, session, session::refresh);
            return;
        }
        if (slot == SIDEBAR_WAYPOINT_SLOT) {
            int currentIdx = dialogueEngine.getPlayerTimelineIndex(player);
            List<String> timeline = registry.getTimelineOrder();
            if (currentIdx >= 1 && currentIdx <= timeline.size()) {
                String charId = timeline.get(currentIdx - 1).split(":")[0];
                player.closeInventory();
                dialogueEngine.trackNpcWaypoint(player, charId);
            }
            return;
        }
        if (slot == GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT && session.page > 0) {
            session.page--;
            player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.1f);
            GemShopGuiFrame.refreshInPlace(player, session, session::refresh);
            return;
        }
        if (slot == GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT) {
            session.page++;
            player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.2f);
            GemShopGuiFrame.refreshInPlace(player, session, session::refresh);
            return;
        }
        if (slot == GemShopGuiFrame.BOTTOM_CENTER_SLOT && session.activeTab == Tab.DOSSIERS) {
            session.sector = (session.sector % 4) + 1;
            session.page = 0;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.3f);
            GemShopGuiFrame.refreshInPlace(player, session, session::refresh);
            return;
        }

        String action = session.slotActions.get(slot);
        if (action == null) return;
        if (action.startsWith("track:")) {
            String id = action.substring("track:".length());
            player.closeInventory();
            dialogueEngine.trackNpcWaypoint(player, id);
        } else if (action.startsWith("memory:")) {
            String shardId = action.substring("memory:".length());
            if (event.isShiftClick()) {
                var director = DCCosmetics.getInstance().getMemoryPuzzleDirector();
                var variant = dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.parse(shardId);
                if (director != null && variant != null) {
                    player.closeInventory();
                    director.startFlashback(
                            Collections.singletonList(player),
                            variant,
                            dc.dcessentials.modules.boss.MemoryPuzzleDirector.TriggerSource.MANUAL_ECHO,
                            12,
                            null
                    );
                    return;
                }
            }
            MemoryShardService memSvc = dialogueEngine.getMemoryShardService();
            if (memSvc != null) {
                var shard = memSvc.getShard(shardId);
                if (shard != null) {
                    memSvc.playSensoryFlash(player, shard);
                }
            }
        }
    }

    private static int parseSafe(String raw, int def) {
        try { return Integer.parseInt(raw); } catch (Exception ignored) { return def; }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            if (command.getName().equalsIgnoreCase("timeline") || alias.equalsIgnoreCase("timeline")) {
                return Arrays.asList("view", "reset").stream()
                        .filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT)))
                        .toList();
            }
            return Arrays.asList("1", "2", "3", "4").stream()
                    .filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        return Collections.emptyList();
    }
}
