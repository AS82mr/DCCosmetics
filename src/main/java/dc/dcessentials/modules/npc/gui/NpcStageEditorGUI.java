package dc.dcessentials.modules.npc.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.StoryArcRegistry;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcStage;
import dc.dcessentials.modules.npc.model.StageActionType;
import dc.dcessentials.modules.npc.model.StoryRewardBundle;
import dc.dcessentials.modules.npc.model.StoryStep;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.function.Consumer;

/**
 * 54-Slot Storyline Steps & Rewards List Editor for Dragoncote NPCs.
 * Reads modular {@link StoryStep} definitions from {@link StoryArcRegistry} (with fallback to legacy stages).
 */
public class NpcStageEditorGUI implements Listener {

    private static final int[] GRID_SLOTS = {
            10, 11, 12, 13, 14, 15,
            19, 20, 21, 22, 23, 24,
            28, 29, 30, 31, 32, 33,
            37, 38, 39, 40, 41, 42
    };

    private final NpcRegistry registry;
    private NpcEditorGUI npcEditorGUI;
    private NpcSingleStageGUI singleStageGUI;

    public NpcStageEditorGUI(NpcRegistry registry) {
        this.registry = registry;
    }

    public void setNpcEditorGUI(NpcEditorGUI npcEditorGUI) { this.npcEditorGUI = npcEditorGUI; }
    public void setSingleStageGUI(NpcSingleStageGUI singleStageGUI) { this.singleStageGUI = singleStageGUI; }

    public void open(Player player, String charId) {
        if (player == null || !player.isOnline()) return;
        if (charId != null && charId.contains(":")) {
            charId = charId.split(":")[0];
        }
        String cleanId = charId != null ? charId.trim().toLowerCase(Locale.ROOT) : "corvus";
        DCCosmetics plugin = DCCosmetics.getInstance();
        StoryArcRegistry arcReg = plugin != null ? plugin.getStoryArcRegistry() : null;
        NpcCharacter c = arcReg != null ? arcReg.getCharacter(cleanId) : null;
        if (c == null) c = registry.getCharacter(cleanId);
        if (c == null) {
            DCMessage.sendError(player, "Character &#FFFFFF" + cleanId + " &#FCA5A5not found.");
            return;
        }
        StagesHolder holder = new StagesHolder(player, c, 0);
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    private final class StagesHolder implements DceGui {
        private final Player viewer;
        private final NpcCharacter character;
        private final Inventory inventory;
        private final Map<Integer, Consumer<ClickType>> actions = new HashMap<>();
        private int page;

        StagesHolder(Player viewer, NpcCharacter character, int page) {
            this.viewer = viewer;
            this.character = character;
            this.page = Math.max(0, page);
            String title = ColorUtil.colorize("&#1E293B&lStages &8| &#FBBF24&l" + character.getShortName());
            this.inventory = Bukkit.createInventory(this, 54, title);
            render();
        }

        @Override
        public @NotNull Inventory getInventory() { return inventory; }

        void render() {
            actions.clear();
            GemShopGuiFrame.applyChrome(inventory, -1, -1);

            DCCosmetics plugin = DCCosmetics.getInstance();
            StoryArcRegistry arcReg = plugin != null ? plugin.getStoryArcRegistry() : null;
            List<StoryStep> storySteps = arcReg != null
                    ? arcReg.getStepsForCharacter(character.getId())
                    : Collections.emptyList();

            // Slot 0: Character Header (Click -> Back to Character Editor)
            inventory.setItem(0, GemShopGuiFrame.createSimpleItem(
                    character.getIcon() != null ? character.getIcon() : Material.PLAYER_HEAD,
                    (character.getHexColor() != null ? character.getHexColor() : "&#84E2CD") + "&l" + character.getShortName(),
                    List.of(" ",
                            "&7┃ Story Steps: &#FBBF24" + storySteps.size(),
                            "&7┃ District: &#38BDF8" + (character.getDistrict() != null ? character.getDistrict().getShortTitle() : "Sanctuary"),
                            " ",
                            "&#38BDF8» Click: Return to Character Editor"),
                    false
            ));
            actions.put(0, click -> {
                if (npcEditorGUI != null) npcEditorGUI.open(viewer, character.getId());
            });

            if (!storySteps.isEmpty()) {
                int maxPages = Math.max(1, (int) Math.ceil((double) storySteps.size() / GRID_SLOTS.length));
                if (page >= maxPages) page = maxPages - 1;
                int start = page * GRID_SLOTS.length;

                for (int i = 0; i < GRID_SLOTS.length && (start + i) < storySteps.size(); i++) {
                    StoryStep st = storySteps.get(start + i);
                    int slot = GRID_SLOTS[i];
                    StoryRewardBundle rew = st.getRewards();

                    List<String> lore = new ArrayList<>();
                    lore.add(" ");
                    lore.add("&7┃ Step ID: &#FFFFFF" + st.getStepId() + " &8(Arc: " + st.getArcId() + ")");
                    lore.add("&7┃ Anchor: &#38BDF8" + st.getNpcAnchorId()
                            + " &8-> &#C084FC" + st.getPostAction().name());
                    if (!st.getRequiresStep().isBlank()) {
                        lore.add("&7┃ Requires: &#FBBF24" + st.getRequiresStep());
                    }
                    if (!st.getRequiresAnySteps().isEmpty()) {
                        lore.add("&7┃ Requires Any: &#FBBF24" + String.join(", ", st.getRequiresAnySteps()));
                    }
                    if (st.getActionType() != StageActionType.NONE) {
                        lore.add("&7┃ Task: &#0CBF93" + st.getActionType().getDisplayName()
                                + " &8(" + st.getActionTarget() + " x" + st.getActionCount() + ")");
                    }
                    if (!st.getObjective().isBlank()) {
                        lore.add("&7┃ Objective: &#CBD5E1" + truncate(st.getObjective(), 44));
                    }
                    lore.add(" ");
                    lore.add("&#FBBF24&lStage Rewards:");
                    lore.add("  &7Cash: &#0CBF93$" + String.format("%.0f", rew.getCash())
                            + " &8| &7Clearance XP: &#38BDF8+" + rew.getClearanceXp());
                    if (rew.getChipsCount() > 0) {
                        lore.add("  &7Chips: &#FDE047" + rew.getChipsCount() + "x $" + String.format("%.0f", rew.getChipDenomination()));
                    }
                    if (!rew.getDceItemId().isBlank()) {
                        lore.add("  &7DCEItem: &#C084FC" + rew.getDceItemAmount() + "x " + rew.getDceItemId());
                    }
                    if (rew.getSkillXp() > 0 && !rew.getSkillTarget().isBlank()) {
                        lore.add("  &7Skill XP: &#0CBF93+" + String.format("%.0f", rew.getSkillXp()) + " " + rew.getSkillTarget());
                    }
                    if (!rew.getCommands().isEmpty()) {
                        lore.add("  &7Commands: &#F97316" + rew.getCommands().size() + " console cmd(s)");
                    }
                    if (!rew.getRepDeltas().isEmpty()) {
                        lore.add("  &7Reputation: &#EC4899" + rew.getRepDeltas());
                    }
                    lore.add(" ");
                    lore.add("&#0CBF93» Left-Click: Edit Rewards, Anchor & Tasks");
                    lore.add("&#38BDF8» Shift+Left: Test Dialogue in Chat");

                    inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                            st.getIcon() != null ? st.getIcon() : Material.WRITABLE_BOOK,
                            "&#FBBF24&l#" + st.getStepIndex() + ": &#FFFFFF" + st.getTitle(),
                            lore, false
                    ));
                    actions.put(slot, click -> {
                        if (click == ClickType.SHIFT_LEFT) {
                            viewer.closeInventory();
                            viewer.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                            DCMessage.sendQuest(viewer, character.getFullName() + " &8[" + st.getStepId() + "]");
                            for (String line : st.getDialogueLines()) {
                                viewer.sendMessage(ColorUtil.colorize("  &#FFFFFF" + line));
                            }
                            if (!st.getCompletionLines().isEmpty()) {
                                viewer.sendMessage(ColorUtil.colorize("  &#0CBF93Completion: &7" + String.join(" ", st.getCompletionLines())));
                            }
                            viewer.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                            viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.9f, 1.2f);
                        } else if (singleStageGUI != null) {
                            singleStageGUI.openStoryStep(viewer, st.getStepId(), character.getId());
                        }
                    });
                }

                if (page > 0) {
                    inventory.setItem(48, GemShopGuiFrame.createHead(GuiHeadCatalog.PREV_PAGE, "&#FBBF24« Prev Page", List.of(), false));
                    actions.put(48, click -> { page--; GemShopGuiFrame.refreshInPlace(viewer, this, this::render); });
                }
                if (page + 1 < maxPages) {
                    inventory.setItem(50, GemShopGuiFrame.createHead(GuiHeadCatalog.NEXT_PAGE, "&#FBBF24Next Page »", List.of(), false));
                    actions.put(50, click -> { page++; GemShopGuiFrame.refreshInPlace(viewer, this, this::render); });
                }
            } else {
                // Legacy fallback for custom legacy-only characters
                NpcCharacter legacyChar = registry.getCharacter(character.getId());
                if (legacyChar != null && !legacyChar.getStages().isEmpty()) {
                    List<Integer> keys = new ArrayList<>(legacyChar.getStages().keySet());
                    Collections.sort(keys);
                    for (int i = 0; i < Math.min(keys.size(), GRID_SLOTS.length); i++) {
                        NpcStage stage = legacyChar.getStage(keys.get(i));
                        if (stage == null) continue;
                        int slot = GRID_SLOTS[i];
                        inventory.setItem(slot, GemShopGuiFrame.createSimpleItem(
                                stage.getIcon() != null ? stage.getIcon() : Material.WRITABLE_BOOK,
                                "&#FBBF24&lChapter " + stage.getStageNumber() + ": &#FFFFFF" + stage.getTitle(),
                                List.of(" ", "&7Objective: &#CBD5E1" + stage.getObjective(),
                                        "&7Cash: &#0CBF93$" + String.format("%.2f", stage.getCashReward()),
                                        " ", "&#0CBF93» Click: Open Legacy Stage Editor"),
                                false
                        ));
                        final int sNum = stage.getStageNumber();
                        actions.put(slot, click -> {
                            if (singleStageGUI != null) singleStageGUI.open(viewer, legacyChar.getId(), sNum);
                        });
                    }
                } else {
                    inventory.setItem(22, GemShopGuiFrame.createHead(
                            GuiHeadCatalog.EMPTY_FILTER,
                            "&#FBBF24No Story Steps Bound",
                            List.of(" ", "&7" + character.getShortName() + " currently has no speaker",
                                    "&7steps in plugins/DCEssentials/npc/arcs/*.yml."),
                            false
                    ));
                }
            }

            // Bottom Rail
            inventory.setItem(46, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PREV_PAGE,
                    "&#38BDF8◀ Back to Character Editor",
                    List.of(" ", "&7Returns to " + character.getShortName() + "'s Editor."),
                    false
            ));
            actions.put(46, click -> {
                if (npcEditorGUI != null) npcEditorGUI.open(viewer, character.getId());
                else viewer.closeInventory();
            });

            inventory.setItem(52, GemShopGuiFrame.createSimpleItem(Material.BARRIER, "&#EF4444✖ Close", List.of(), false));
            actions.put(52, click -> viewer.closeInventory());
        }
    }

    private static String truncate(String text, int max) {
        if (text == null) return "None";
        return text.length() <= max ? text : text.substring(0, max - 3) + "...";
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof StagesHolder holder)) return;
        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= 54) return;
        Consumer<ClickType> action = holder.actions.get(event.getRawSlot());
        if (action != null) action.accept(event.getClick());
    }
}
