package dc.dcessentials.modules.npc.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.MemoryShardService;
import dc.dcessentials.modules.npc.NpcDialogueEngine;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.StoryArcRegistry;
import dc.dcessentials.modules.npc.StoryDialogueRouter;
import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcFactionTheme;
import dc.dcessentials.modules.npc.model.StoryArc;
import dc.dcessentials.modules.npc.model.StoryDistrict;
import dc.dcessentials.modules.npc.model.StoryStep;
import dc.dcessentials.modules.npc.state.StoryPlayerState;
import dc.dcessentials.modules.npc.state.StoryProgressStore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Canonical 54-slot GemShop-framed Storyline Hub (/lore, /timeline).
 * Displays Campaign Acts & Active Steps, District Contacts & Faction Reputation,
 * and Relocated Abyssal Childhood Memory Shards (world: islands).
 */
public class DossierGUI implements CommandExecutor, TabCompleter, Listener {

    public enum Tab {
        TIMELINE("Campaign", "&#0CBF93", 0),
        DOSSIERS("Contacts", "&#38BDF8", 1),
        MEMORIES("Memories", "&#C084FC", 2);

        final String label;
        final String hex;
        final int sidebarIdx;
        Tab(String label, String hex, int sidebarIdx) {
            this.label = label;
            this.hex = hex;
            this.sidebarIdx = sidebarIdx;
        }
    }

    private final NpcRegistry registry;
    private final NpcDialogueEngine dialogueEngine;

    public DossierGUI(NpcRegistry registry, NpcDialogueEngine dialogueEngine) {
        this.registry = registry;
        this.dialogueEngine = dialogueEngine;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            DCMessage.sendError(sender, "This story dossier is only viewable in-game.");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("timeline")) {
            openTimeline(player);
        } else {
            openDossier(player, 0);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String alias, @NotNull String[] args) {
        return Collections.emptyList();
    }

    public void openDossier(Player player, int page) {
        if (player == null) return;
        GemShopGuiFrame.captureOpenParent(player);
        HubHolder holder = new HubHolder(player, Tab.DOSSIERS, StoryDistrict.SANCTUARY, null, page);
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.25f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    public void openTimeline(Player player) {
        if (player == null) return;
        GemShopGuiFrame.captureOpenParent(player);
        HubHolder holder = new HubHolder(player, Tab.TIMELINE, StoryDistrict.SANCTUARY, null, 0);
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.7f, 1.35f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    private final class HubHolder implements DceGui {
        private final Player viewer;
        private Tab activeTab;
        private StoryDistrict districtFilter;
        private String focusedArcId;
        private int page;
        private final Inventory inventory;
        private final Map<Integer, Runnable> actions = new HashMap<>();

        HubHolder(Player viewer, Tab activeTab, StoryDistrict districtFilter, String focusedArcId, int page) {
            this.viewer = viewer;
            this.activeTab = activeTab;
            this.districtFilter = districtFilter != null ? districtFilter : StoryDistrict.SANCTUARY;
            this.focusedArcId = focusedArcId;
            this.page = Math.max(0, page);
            String title = GemShopGuiFrame.resolveTitle(viewer, "Story", activeTab.label, activeTab.hex);
            this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
            render();
        }

        @Override
        public @NotNull Inventory getInventory() { return inventory; }

        void render() {
            actions.clear();
            GemShopGuiFrame.applyChrome(inventory, activeTab.sidebarIdx, -1);

            StoryArcRegistry arcReg = DCCosmetics.getInstance().getStoryArcRegistry();
            StoryProgressStore progStore = DCCosmetics.getInstance().getStoryProgressStore();
            StoryDialogueRouter router = DCCosmetics.getInstance().getStoryDialogueRouter();
            MemoryShardService memSvc = dialogueEngine != null ? dialogueEngine.getMemoryShardService() : null;

            StoryPlayerState state = progStore != null ? progStore.getState(viewer) : null;
            int completedCount = 0;
            int totalSteps = arcReg != null ? arcReg.getAllSteps().size() : 0;
            if (state != null && arcReg != null) {
                for (StoryStep st : arcReg.getAllSteps()) {
                    if (state.isQuestCompleted(st.getStepId())) completedCount++;
                }
            }
            int memUnlocked = memSvc != null ? memSvc.getUnlockedCount(viewer) : 0;
            int memTotal = memSvc != null ? memSvc.getAllShards().size() : 8;
            int rebRep = state != null ? state.getRep(StoryPlayerState.FACTION_REBELLION) : 0;
            int undRep = state != null ? state.getRep(StoryPlayerState.FACTION_UNDERWORLD) : 0;
            int heatRep = state != null ? state.getRep(StoryPlayerState.FACTION_IMPERIAL_HEAT) : 0;

            // Slot 0: Storyline & Faction Standing Overview
            inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_GLOBAL,
                    "&#84E2CD&lStory Dossier",
                    List.of(
                            " ",
                            "&7┃ Progress: &#0CBF93" + completedCount + " / " + totalSteps + " Chapters",
                            "&7┃ Memories: &#C084FC" + memUnlocked + " / " + memTotal + " Shards",
                            " ",
                            "&#38BDF8&lFaction Standings",
                            "&7┃ Rebellion Trust: &#38BDF8" + rebRep,
                            "&7┃ Underworld Clout: &#A855F7" + undRep,
                            "&7┃ Imperial Heat: &#EF4444" + heatRep
                    ),
                    false
            ));

            // Sidebar Tab 0: Campaign
            inventory.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[0], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PITY_ALL_TRACKS,
                    "&#0CBF93&lCampaign Acts",
                    List.of(" ", "&7Inspect Acts I-V & side directives.",
                            focusedArcId != null ? "&eViewing single act (click to view all)." : "&aSelect an Act to drill in."),
                    activeTab == Tab.TIMELINE
            ));
            actions.put(GemShopGuiFrame.SIDEBAR_SLOTS[0], () -> {
                this.activeTab = Tab.TIMELINE;
                this.focusedArcId = null;
                this.page = 0;
                refreshWithNewTitleIfTabChanged();
            });

            // Sidebar Tab 1: District Contacts
            inventory.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[1], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PROFILE_COMPANION,
                    "&#38BDF8&lDistrict Contacts",
                    List.of(" ", "&7Browse cast & situation locations", "&7by district (6 sectors)."),
                    activeTab == Tab.DOSSIERS
            ));
            actions.put(GemShopGuiFrame.SIDEBAR_SLOTS[1], () -> {
                this.activeTab = Tab.DOSSIERS;
                this.focusedArcId = null;
                this.page = 0;
                refreshWithNewTitleIfTabChanged();
            });

            // Sidebar Tab 2: Abyssal Memories
            inventory.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[2], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.DROP_AMETHYST_ORB,
                    "&#C084FC&lAbyssal Memories",
                    List.of(" ", "&7Recovered: &#C084FC" + memUnlocked + " / " + memTotal,
                            "&7Unlocked via Abyssal Memory Mirrors",
                            "&7inside world 'islands'."),
                    activeTab == Tab.MEMORIES
            ));
            actions.put(GemShopGuiFrame.SIDEBAR_SLOTS[2], () -> {
                this.activeTab = Tab.MEMORIES;
                this.focusedArcId = null;
                this.page = 0;
                refreshWithNewTitleIfTabChanged();
            });

            // Sidebar Tab 3: Active Objective HUD Tracker
            StoryStep nextStep = router != null ? router.getPrimaryActiveOrNextStep(viewer) : null;
            NpcCharacter nextChar = nextStep != null && arcReg != null ? arcReg.getCharacter(nextStep.getSpeakerId()) : null;
            inventory.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[3], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_OVERWORLD,
                    "&#FACC15&lTrack Objective",
                    List.of(
                            " ",
                            nextStep != null ? "&7┃ Active: &f" + nextStep.getTitle() : "&aCampaign Complete!",
                            nextChar != null ? "&7┃ Contact: &#38BDF8" + nextChar.getShortName() : "",
                            " ",
                            "&eClick to lock Compass Waypoint!"
                    ),
                    false
            ));
            actions.put(GemShopGuiFrame.SIDEBAR_SLOTS[3], () -> {
                if (nextStep != null) {
                    trackTargetStep(nextStep, nextChar);
                    viewer.closeInventory();
                } else {
                    DCMessage.sendGeneral(viewer, "All main campaign directives are complete!");
                }
            });

            // Canvas Content
            int maxPages = switch (activeTab) {
                case TIMELINE -> renderCampaignCanvas(arcReg, state, router);
                case DOSSIERS -> renderContactsCanvas(arcReg, state);
                case MEMORIES -> renderMemoriesCanvas(memSvc, state);
            };

            // Slot 45 Telemetry
            inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PITY_GAUGE,
                    "&#84E2CD&lActive Directive",
                    List.of(
                            " ",
                            nextStep != null ? "&7┃ Step: &f" + nextStep.getTitle() : "&aAll Acts Complete",
                            nextStep != null ? "&7┃ Task: &#FDE68A" + dc.dcessentials.modules.npc.StoryDialogueRouter.resolveDynamicTokens(nextStep.getObjective()) : "&7Explore Sunken Town Mirrors (/warp abyssal)"
                    ),
                    false
            ));

            // Slot 46 Back
            inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
            actions.put(GemShopGuiFrame.BACK_SLOT, () -> {
                if (activeTab == Tab.TIMELINE && focusedArcId != null) {
                    focusedArcId = null;
                    page = 0;
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else {
                    GemShopGuiFrame.goBack(viewer);
                }
            });

            if (page > 0) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.PREV_PAGE, "&#38BDF8&l« Prev Page", List.of(), false));
                actions.put(GemShopGuiFrame.BOTTOM_PREV_PAGE_SLOT, () -> {
                    page--;
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                });
            }
            if (page + 1 < maxPages) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.NEXT_PAGE, "&#38BDF8&lNext Page »", List.of(), false));
                actions.put(GemShopGuiFrame.BOTTOM_NEXT_PAGE_SLOT, () -> {
                    page++;
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                });
            }

            if (activeTab == Tab.DOSSIERS) {
                inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.FILTER_SORT,
                        "&#FBBF24&lDistrict: &f" + districtFilter.getShortTitle(),
                        List.of(" ", "&7Click to cycle 6 world districts."),
                        false
                ));
                actions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, () -> {
                    StoryDistrict[] vals = StoryDistrict.values();
                    districtFilter = vals[(districtFilter.ordinal() + 1) % vals.length];
                    page = 0;
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                });
            }
        }

        private int renderCampaignCanvas(StoryArcRegistry arcReg, StoryPlayerState state, StoryDialogueRouter router) {
            if (arcReg == null) return 1;
            if (focusedArcId == null) {
                List<StoryArc> arcs = new ArrayList<>(arcReg.getAllArcs());
                int slotIdx = 0;
                for (StoryArc arc : arcs) {
                    if (slotIdx >= GemShopGuiFrame.CANVAS_SLOTS.length) break;
                    int slot = GemShopGuiFrame.CANVAS_SLOTS[slotIdx++];
                    int done = 0;
                    for (StoryStep st : arc.getSteps()) {
                        if (state != null && state.isQuestCompleted(st.getStepId())) done++;
                    }
                    int total = arc.getSteps().size();
                    boolean allDone = total > 0 && done == total;
                    List<String> lore = new ArrayList<>();
                    lore.add(" ");
                    lore.add("&7┃ District: &" + arc.getFaction().getPrimaryHex() + arc.getDistrict().getFullTitle());
                    lore.add("&7┃ Completion: " + (allDone ? "&#0CBF93✔ " : "&#FACC15") + done + " / " + total + " Steps");
                    lore.add(" ");
                    for (String w : wrapText(dc.dcessentials.modules.npc.StoryDialogueRouter.resolveDynamicTokens(arc.getSummary()), 36)) lore.add("&7" + w);
                    lore.add(" ");
                    lore.add("&#38BDF8Click to inspect chapters!");

                    inventory.setItem(slot, GemShopGuiFrame.createHead(
                            arc.getDistrict().getHeadBase64(),
                            "&" + arc.getFaction().getPrimaryHex() + "&l" + arc.getTitle(),
                            lore,
                            allDone
                    ));
                    actions.put(slot, () -> {
                        focusedArcId = arc.getId();
                        page = 0;
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    });
                }
                return 1;
            }

            StoryArc arc = arcReg.getArc(focusedArcId);
            if (arc == null) return 1;
            List<StoryStep> steps = arc.getSteps();
            int perPage = GemShopGuiFrame.CANVAS_SLOTS.length;
            int maxPages = Math.max(1, (int) Math.ceil((double) steps.size() / perPage));
            if (page >= maxPages) page = maxPages - 1;

            int start = page * perPage;
            for (int i = 0; i < perPage && (start + i) < steps.size(); i++) {
                StoryStep step = steps.get(start + i);
                int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
                boolean done = state != null && state.isQuestCompleted(step.getStepId());
                boolean active = state != null && state.isQuestActive(step.getStepId());
                boolean avail = !done && !active && router != null && (state == null || router.isPrerequisiteMet(viewer, state, step));
                NpcCharacter ch = arcReg.getCharacter(step.getSpeakerId());

                String badge = done ? "&#0CBF93&l✔ " : (active ? "&#FACC15&l▶ " : (avail ? "&#38BDF8&l✦ " : "&8🔒 "));
                List<String> lore = new ArrayList<>();
                lore.add(" ");
                lore.add("&7┃ Contact: &f" + (ch != null ? ch.getShortName() : step.getSpeakerId()));
                if (!step.getObjective().isBlank()) {
                    lore.add("&7┃ Task: &#FDE68A" + dc.dcessentials.modules.npc.StoryDialogueRouter.resolveDynamicTokens(step.getObjective()));
                }
                if (!step.getHintNote().isBlank()) {
                    lore.add(" ");
                    for (String w : wrapText(dc.dcessentials.modules.npc.StoryDialogueRouter.resolveDynamicTokens(step.getHintNote()), 36)) lore.add("&7" + w);
                }
                if (active || avail) {
                    lore.add(" ");
                    lore.add("&#0CBF93Click to set Compass Waypoint!");
                }

                Material mat = done ? Material.LIME_DYE : (active ? step.getIcon() : (avail ? Material.AMETHYST_SHARD : Material.GRAY_DYE));
                inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                        mat, badge + "&f" + step.getTitle(), lore, active
                ));
                if (active || avail) {
                    actions.put(slot, () -> {
                        trackTargetStep(step, ch);
                        viewer.closeInventory();
                    });
                }
            }
            return maxPages;
        }

        private int renderContactsCanvas(StoryArcRegistry arcReg, StoryPlayerState state) {
            if (arcReg == null) return 1;
            List<NpcCharacter> list = arcReg.getCharactersByDistrict(districtFilter);
            int perPage = GemShopGuiFrame.CANVAS_SLOTS.length;
            int maxPages = Math.max(1, (int) Math.ceil((double) list.size() / perPage));
            if (page >= maxPages) page = maxPages - 1;

            int start = page * perPage;
            for (int i = 0; i < perPage && (start + i) < list.size(); i++) {
                NpcCharacter c = list.get(start + i);
                int slot = GemShopGuiFrame.CANVAS_SLOTS[i];
                boolean met = state != null && state.getMetChars().contains(c.getId());

                if (met) {
                    List<String> lore = new ArrayList<>();
                    lore.add(" ");
                    lore.add("&7┃ Role: &f" + c.getRole());
                    lore.add("&7┃ Faction: &" + c.getFactionTheme().getPrimaryHex() + c.getFactionTheme().getDisplayName());
                    lore.add(" ");
                    for (String w : wrapText(c.getSituationNote(), 36)) lore.add("&7" + w);
                    lore.add(" ");
                    lore.add("&#38BDF8Click to lock Compass Waypoint!");
                    inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                            c.getIcon(), "&" + c.getFactionTheme().getPrimaryHex() + "&l" + c.getShortName(), lore, false
                    ));
                } else {
                    inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                            Material.GRAY_DYE,
                            "&7??? &8— &7Unmet Contact",
                            List.of(" ", "&7┃ District: &e" + districtFilter.getFullTitle(),
                                    "&7Speak to this contact to record dossier.",
                                    " ", "&#FBBF24Click to ping District area!"),
                            false
                    ));
                }
                actions.put(slot, () -> {
                    trackCharacterAnchor(c);
                    viewer.closeInventory();
                });
            }
            return maxPages;
        }

        private int renderMemoriesCanvas(MemoryShardService memSvc, StoryPlayerState state) {
            if (memSvc == null) return 1;
            int idx = 0;
            for (MemoryShardService.MemoryShard sh : memSvc.getAllShards()) {
                if (idx >= GemShopGuiFrame.CANVAS_SLOTS.length) break;
                int slot = GemShopGuiFrame.CANVAS_SLOTS[idx++];
                boolean unlocked = (dialogueEngine != null && dialogueEngine.isMemoryUnlocked(viewer, sh.id()))
                        || (state != null && state.getMemories().contains(sh.id().toLowerCase()));
                if (unlocked) {
                    inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                            sh.icon(),
                            "&#C084FC&l✦ " + sh.title(),
                            List.of(
                                    " ",
                                    "&7┃ Archive: &f" + sh.souvenirDesc(),
                                    "&7┃ Abyssal Echo: &o\"" + sh.whisperLine() + "\"",
                                    " ",
                                    "&#C084FCClick to replay Memory Flash!"
                            ),
                            true
                    ));
                    actions.put(slot, () -> {
                        viewer.closeInventory();
                        memSvc.playSensoryFlash(viewer, sh);
                    });
                } else {
                    inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                            Material.GRAY_DYE,
                            "&8Locked Memory Fragment",
                            List.of(
                                    " ",
                                    "&7┃ Origin: &#0CBF93Abyssal Sunken Town (world: islands)",
                                    "&7Inspect Memory Mirrors across sunken ruins",
                                    "&7to recover Corvus's buried past."
                            ),
                            false
                    ));
                }
            }
            return 1;
        }

        private void refreshWithNewTitleIfTabChanged() {
            HubHolder refreshed = new HubHolder(viewer, activeTab, districtFilter, focusedArcId, page);
            GemShopGuiFrame.transition(viewer, refreshed.getInventory());
        }

        private void trackTargetStep(StoryStep step, NpcCharacter ch) {
            StoryArcRegistry arcReg = DCCosmetics.getInstance().getStoryArcRegistry();
            NpcAnchorSpec spec = arcReg != null ? arcReg.getAnchor(step.getNpcAnchorId()) : null;
            if (spec != null && spec.toLocation() != null) {
                setCompassTarget(spec.toLocation(), ch != null ? ch.getShortName() : step.getTitle());
                return;
            }
            if (ch != null) {
                trackCharacterAnchor(ch);
            } else {
                DCMessage.sendInfo(viewer, "Objective: &#FFFFFF" + step.getObjective()
                        + (!step.getHintNote().isBlank() ? " &8(" + step.getHintNote() + ")" : ""));
            }
        }

        private void trackCharacterAnchor(NpcCharacter c) {
            NpcAnchorSpec primary = c.getPrimaryAnchor();
            if (primary != null && primary.toLocation() != null) {
                setCompassTarget(primary.toLocation(), c.getShortName());
                return;
            }
            DCMessage.sendInfo(viewer, "District Guide for &#FFFFFF" + c.getShortName()
                    + "&8: &7" + c.getSituationNote());
        }

        private void setCompassTarget(Location loc, String label) {
            var wp = DCCosmetics.getInstance().getWaypointManager();
            if (wp != null) {
                wp.setWaypoint(viewer, loc, true);
            }
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.8f, 1.35f);
            DCMessage.sendGeneral(viewer, "HUD Waypoint locked -> &#FFFFFF" + label
                    + " &8(" + (loc.getWorld() != null ? loc.getWorld().getName() : "?")
                    + " " + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")");
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof HubHolder holder)) return;
        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= GemShopGuiFrame.SIZE) return;
        Runnable action = holder.actions.get(event.getRawSlot());
        if (action != null) {
            action.run();
        }
    }

    private static List<String> wrapText(String raw, int width) {
        if (raw == null || raw.isBlank()) return Collections.emptyList();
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
