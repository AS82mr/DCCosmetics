package dc.dcessentials.modules.npc.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.StoryArcRegistry;
import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcStage;
import dc.dcessentials.modules.npc.model.StageActionType;
import dc.dcessentials.modules.npc.model.StoryRewardBundle;
import dc.dcessentials.modules.npc.model.StoryStep;
import dc.dcessentials.modules.npc.util.DragoncoteColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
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
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 54-Slot Deep Editor for individual Storyline Steps & Stage Rewards.
 * Edits modular {@link StoryStep} rewards (cash, chips, Clearance XP, Skill XP, DCEItems, commands, reputation),
 * stage anchors, post-step transitions ({@code STAY}/{@code POOF_PHASE}), and world action tasks directly in YAML.
 */
public class NpcSingleStageGUI implements Listener {

    private enum PromptType {
        DCE_ITEM_ID,
        ADD_COMMAND,
        REP_DELTA,
        STEP_TITLE,
        STEP_OBJECTIVE,
        NEXT_NPC,
        REWARD_LABEL
    }

    private record StepPrompt(String stepId, String returnCharId, PromptType type) {}

    private static final double[] CHIP_DENOMS = {100.0, 500.0, 1000.0, 5000.0};
    private static final String[] SKILL_TARGETS = {
            "", "combat", "mining", "farming", "foraging", "fishing", "alchemy", "enchanting", "utility"
    };

    private final NpcRegistry registry;
    private NpcStageEditorGUI stageListGUI;
    private WarpMenuGUI warpMenuGUI;

    private final Map<UUID, StageEditSession> legacySessions = new HashMap<>();
    private final Map<UUID, StepPrompt> stepPrompts = new ConcurrentHashMap<>();

    public static class StageEditSession {
        public final String charId;
        public final int stageNum;

        public StageEditSession(String charId, int stageNum) {
            this.charId = charId;
            this.stageNum = stageNum;
        }
    }

    public NpcSingleStageGUI(NpcRegistry registry) {
        this.registry = registry;
    }

    public void setStageListGUI(NpcStageEditorGUI stageListGUI) { this.stageListGUI = stageListGUI; }
    public void setWarpMenuGUI(WarpMenuGUI warpMenuGUI) { this.warpMenuGUI = warpMenuGUI; }

    public void openStoryStep(Player player, String stepId, String returnCharId) {
        if (player == null || !player.isOnline()) return;
        DCCosmetics plugin = DCCosmetics.getInstance();
        StoryArcRegistry arcReg = plugin != null ? plugin.getStoryArcRegistry() : null;
        StoryStep step = arcReg != null ? arcReg.getStep(stepId) : null;
        if (step == null) {
            DCMessage.sendError(player, "Story step &#FFFFFF" + stepId + " &#FCA5A5not found.");
            return;
        }
        String charKey = returnCharId != null ? returnCharId : step.getSpeakerId();
        StoryStepHolder holder = new StoryStepHolder(player, step, charKey);
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.25f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    private final class StoryStepHolder implements DceGui {
        private final Player viewer;
        private final StoryStep step;
        private final String returnCharId;
        private final Inventory inventory;
        private final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();

        StoryStepHolder(Player viewer, StoryStep step, String returnCharId) {
            this.viewer = viewer;
            this.step = step;
            this.returnCharId = returnCharId;
            String title = ColorUtil.colorize("&#1E293B&lStep &8| &#FBBF24&l#" + step.getStepIndex() + " " + trimTitle(step.getTitle(), 18));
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
            NpcCharacter speaker = arcReg != null ? arcReg.getCharacter(step.getSpeakerId()) : null;
            StoryRewardBundle rew = step.getRewards();

            // Slot 0: Step Overview
            List<String> headLore = new ArrayList<>();
            headLore.add(" ");
            headLore.add("&7┃ Step ID: &#FFFFFF" + step.getStepId());
            headLore.add("&7┃ Arc: &#38BDF8" + step.getArcId() + " &8(#" + step.getStepIndex() + ")");
            headLore.add("&7┃ Speaker: &#0CBF93" + (speaker != null ? speaker.getFullName() : step.getSpeakerId()));
            if (!step.getObjective().isBlank()) {
                headLore.add("&7┃ Objective: &#CBD5E1" + trimTitle(step.getObjective(), 42));
            }
            if (!step.getDialogueLines().isEmpty()) {
                headLore.add(" ");
                headLore.add("&#FBBF24Dialogue Line 1:");
                headLore.add("  &7\"&o" + trimTitle(step.getDialogueLines().get(0), 42) + "&7\"");
            }
            inventory.setItem(0, GemShopGuiFrame.createSimpleItem(
                    step.getIcon() != null ? step.getIcon() : Material.WRITABLE_BOOK,
                    "&#FBBF24&l" + step.getTitle(),
                    headLore, false
            ));

            // Row 1 (10..15): MULTI-PILLAR REWARDS EDITOR
            // 10: Cash Reward
            inventory.setItem(10, GemShopGuiFrame.createSimpleItem(
                    Material.GOLD_INGOT,
                    "&#0CBF93&lCash: $" + String.format("%.0f", rew.getCash()),
                    List.of(" ",
                            "&7Claimed by player upon step completion.",
                            " ",
                            "&#0CBF93» Left-Click: +$500",
                            "&#EF4444» Right-Click: -$500",
                            "&#0CBF93» Shift+Left: +$2,500",
                            "&#EF4444» Shift+Right: -$2,500"),
                    rew.getCash() > 0
            ));
            actions.put(10, ev -> {
                ClickType c = ev.getClick();
                double delta = (c == ClickType.SHIFT_LEFT) ? 2500.0
                        : (c == ClickType.SHIFT_RIGHT) ? -2500.0
                        : (c == ClickType.LEFT) ? 500.0 : -500.0;
                rew.setCash(Math.max(0.0, rew.getCash() + delta));
                saveAndRefresh(arcReg, Sound.BLOCK_NOTE_BLOCK_CHIME);
            });

            // 11: Clearance XP
            inventory.setItem(11, GemShopGuiFrame.createSimpleItem(
                    Material.EXPERIENCE_BOTTLE,
                    "&#38BDF8&lClearance XP: +" + rew.getClearanceXp(),
                    List.of(" ",
                            "&7High-watermark XP toward player Clearance Level.",
                            " ",
                            "&#0CBF93» Left-Click: +25 XP",
                            "&#EF4444» Right-Click: -25 XP",
                            "&#0CBF93» Shift+Left: +100 XP",
                            "&#EF4444» Shift+Right: -100 XP"),
                    rew.getClearanceXp() > 0
            ));
            actions.put(11, ev -> {
                ClickType c = ev.getClick();
                int delta = (c == ClickType.SHIFT_LEFT) ? 100
                        : (c == ClickType.SHIFT_RIGHT) ? -100
                        : (c == ClickType.LEFT) ? 25 : -25;
                rew.setClearanceXp(Math.max(0, rew.getClearanceXp() + delta));
                saveAndRefresh(arcReg, Sound.BLOCK_NOTE_BLOCK_CHIME);
            });

            // 12: Casino Chips
            inventory.setItem(12, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_CASINO,
                    "&#FDE047&lCasino Chips: " + rew.getChipsCount() + "x $" + String.format("%.0f", rew.getChipDenomination()),
                    List.of(" ",
                            "&7Physical Casino chips awarded with step.",
                            " ",
                            "&#0CBF93» Left-Click: +1 Chip",
                            "&#EF4444» Right-Click: -1 Chip",
                            "&#FBBF24» Shift+Left: Cycle Denomination ($100..$5k)",
                            "&#EF4444» Shift+Right: Clear Chips (0)"),
                    rew.getChipsCount() > 0
            ));
            actions.put(12, ev -> {
                ClickType c = ev.getClick();
                if (c == ClickType.SHIFT_RIGHT) {
                    rew.setChipsCount(0);
                } else if (c == ClickType.SHIFT_LEFT) {
                    int idx = 0;
                    for (int i = 0; i < CHIP_DENOMS.length; i++) {
                        if (Math.abs(CHIP_DENOMS[i] - rew.getChipDenomination()) < 1.0) { idx = i; break; }
                    }
                    rew.setChipDenomination(CHIP_DENOMS[(idx + 1) % CHIP_DENOMS.length]);
                } else if (c.isRightClick()) {
                    rew.setChipsCount(Math.max(0, rew.getChipsCount() - 1));
                } else {
                    rew.setChipsCount(rew.getChipsCount() + 1);
                }
                saveAndRefresh(arcReg, Sound.BLOCK_NOTE_BLOCK_CHIME);
            });

            // 13: DCEItem Reward (Drag & Drop DCEItem OR Chat Input)
            ItemStack previewDce = null;
            var itemMod = plugin != null ? plugin.getItemModule() : null;
            if (!rew.getDceItemId().isBlank() && itemMod != null && itemMod.getItemRegistry() != null) {
                previewDce = itemMod.getItemRegistry().createItemStack(rew.getDceItemId(), rew.getDceItemAmount());
            }
            if (previewDce != null && !previewDce.getType().isAir()) {
                ItemStack icon = previewDce.clone();
                ItemMeta im = icon.getItemMeta();
                if (im != null) {
                    List<String> il = im.hasLore() ? new ArrayList<>(im.getLore()) : new ArrayList<>();
                    il.add(" ");
                    il.add(ColorUtil.colorize("&7┃ ID: &#C084FC" + rew.getDceItemId() + " &8(x" + rew.getDceItemAmount() + ")"));
                    il.add(ColorUtil.colorize("&#0CBF93» Drop DCEItem: Replace Reward"));
                    il.add(ColorUtil.colorize("&#0CBF93» Left-Click: +1 Amount | Right: -1"));
                    il.add(ColorUtil.colorize("&#FBBF24» Shift+Left: Type DCEItem ID"));
                    il.add(ColorUtil.colorize("&#EF4444» Shift+Right: Clear Item Reward"));
                    im.setLore(il);
                    icon.setItemMeta(im);
                }
                inventory.setItem(13, icon);
            } else {
                inventory.setItem(13, GemShopGuiFrame.createSimpleItem(
                        Material.ITEM_FRAME,
                        "&#C084FC&lDCEItem Reward: " + (rew.getDceItemId().isBlank() ? "None" : rew.getDceItemId() + " x" + rew.getDceItemAmount()),
                        List.of(" ",
                                "&7Drop any DCEItem from your inventory here,",
                                "&7or type a DCEItem ID in chat.",
                                " ",
                                "&#0CBF93» Click with DCEItem on cursor: Bind",
                                "&#FBBF24» Shift+Left: Type <dce_item_id> in Chat",
                                "&#EF4444» Shift+Right: Clear Item Reward"),
                        !rew.getDceItemId().isBlank()
                ));
            }
            actions.put(13, ev -> {
                ItemStack cursor = ev.getCursor();
                if (cursor != null && !cursor.getType().isAir()) {
                    String detectedId = itemMod != null && itemMod.getItemRegistry() != null
                            ? itemMod.getItemRegistry().getItemId(cursor) : null;
                    if (detectedId != null && !detectedId.isBlank()) {
                        rew.setDceItemId(detectedId);
                        rew.setDceItemAmount(cursor.getAmount());
                        DCMessage.sendGeneral(viewer, "Bound DCEItem reward: &#FFFFFF" + cursor.getAmount() + "x " + detectedId);
                        saveAndRefresh(arcReg, Sound.ENTITY_ITEM_PICKUP);
                    } else {
                        DCMessage.sendWarning(viewer, "That item is not a registered DCEItem. Use Shift+Left to enter ID or use a console command in Slot 15.");
                    }
                    return;
                }
                ClickType c = ev.getClick();
                if (c == ClickType.SHIFT_RIGHT) {
                    rew.setDceItemId("");
                    rew.setDceItemAmount(1);
                    saveAndRefresh(arcReg, Sound.BLOCK_DISPENSER_FAIL);
                } else if (c == ClickType.SHIFT_LEFT) {
                    promptStepChat(viewer, step.getStepId(), returnCharId, PromptType.DCE_ITEM_ID,
                            "Type &#FFFFFF<dce_item_id> [amount] &#0CBF93(e.g. &#FFFFFFcorvus_signet 1&#0CBF93), &#FFFFFFclear&#0CBF93, or &#EF4444cancel&#0CBF93:");
                } else if (!rew.getDceItemId().isBlank()) {
                    int nextAmt = c.isRightClick() ? Math.max(1, rew.getDceItemAmount() - 1) : (rew.getDceItemAmount() + 1);
                    rew.setDceItemAmount(nextAmt);
                    saveAndRefresh(arcReg, Sound.BLOCK_NOTE_BLOCK_CHIME);
                } else {
                    promptStepChat(viewer, step.getStepId(), returnCharId, PromptType.DCE_ITEM_ID,
                            "Drop a DCEItem or type &#FFFFFF<dce_item_id> [amount] &#0CBF93in chat:");
                }
            });

            // 14: Skill XP
            String skName = rew.getSkillTarget().isBlank() ? "None" : rew.getSkillTarget();
            inventory.setItem(14, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_MINING,
                    "&#0CBF93&lSkill XP: +" + String.format("%.0f", rew.getSkillXp()) + " (" + skName + ")",
                    List.of(" ",
                            "&7Grants XP directly into a Skills tree.",
                            " ",
                            "&#0CBF93» Left-Click: +100 Skill XP",
                            "&#EF4444» Right-Click: -100 Skill XP",
                            "&#FBBF24» Shift+Left: Cycle Skill Target",
                            "&#EF4444» Shift+Right: Clear Skill XP"),
                    rew.getSkillXp() > 0 && !rew.getSkillTarget().isBlank()
            ));
            actions.put(14, ev -> {
                ClickType c = ev.getClick();
                if (c == ClickType.SHIFT_RIGHT) {
                    rew.setSkillTarget("");
                    rew.setSkillXp(0.0);
                } else if (c == ClickType.SHIFT_LEFT) {
                    int idx = 0;
                    for (int i = 0; i < SKILL_TARGETS.length; i++) {
                        if (SKILL_TARGETS[i].equalsIgnoreCase(rew.getSkillTarget())) { idx = i; break; }
                    }
                    String nextTarget = SKILL_TARGETS[(idx + 1) % SKILL_TARGETS.length];
                    rew.setSkillTarget(nextTarget);
                    if (!nextTarget.isBlank() && rew.getSkillXp() <= 0) rew.setSkillXp(100.0);
                } else if (c.isRightClick()) {
                    rew.setSkillXp(Math.max(0.0, rew.getSkillXp() - 100.0));
                } else {
                    if (rew.getSkillTarget().isBlank()) rew.setSkillTarget("utility");
                    rew.setSkillXp(rew.getSkillXp() + 100.0);
                }
                saveAndRefresh(arcReg, Sound.BLOCK_NOTE_BLOCK_CHIME);
            });

            // 15: Console Execution Commands
            List<String> cmdLore = new ArrayList<>();
            cmdLore.add(" ");
            if (rew.getCommands().isEmpty()) {
                cmdLore.add("&7┃ No execution commands configured.");
            } else {
                for (int i = 0; i < rew.getCommands().size(); i++) {
                    cmdLore.add("&7" + (i + 1) + ". &#F97316/" + rew.getCommands().get(i));
                }
            }
            cmdLore.add(" ");
            cmdLore.add("&7Supports &#FFFFFF%player% &7placeholder.");
            cmdLore.add("&#0CBF93» Left-Click: Add Command in Chat");
            cmdLore.add("&#FBBF24» Right-Click: Remove Last Command");
            cmdLore.add("&#EF4444» Shift+Right: Clear All Commands");
            inventory.setItem(15, GemShopGuiFrame.createSimpleItem(
                    Material.COMMAND_BLOCK,
                    "&#F97316&lCommands (" + rew.getCommands().size() + ")",
                    cmdLore, !rew.getCommands().isEmpty()
            ));
            actions.put(15, ev -> {
                ClickType c = ev.getClick();
                if (c == ClickType.SHIFT_RIGHT) {
                    rew.setCommands(Collections.emptyList());
                    saveAndRefresh(arcReg, Sound.BLOCK_DISPENSER_FAIL);
                } else if (c.isRightClick()) {
                    List<String> copy = new ArrayList<>(rew.getCommands());
                    if (!copy.isEmpty()) {
                        copy.remove(copy.size() - 1);
                        rew.setCommands(copy);
                        saveAndRefresh(arcReg, Sound.UI_BUTTON_CLICK);
                    }
                } else {
                    promptStepChat(viewer, step.getStepId(), returnCharId, PromptType.ADD_COMMAND,
                            "Type the console command (without leading &#FFFFFF/&#0CBF93, use &#FFFFFF%player%&#0CBF93), or &#EF4444cancel&#0CBF93:");
                }
            });

            // Row 2 (19..24): REPUTATION, ANCHOR, POST-ACTION, WARP & ACTION TASK
            // 19: Faction Reputation
            List<String> repLore = new ArrayList<>();
            repLore.add(" ");
            if (rew.getRepDeltas().isEmpty()) {
                repLore.add("&7┃ No reputation deltas set.");
            } else {
                for (Map.Entry<String, Integer> e : rew.getRepDeltas().entrySet()) {
                    repLore.add("&7┃ " + e.getKey() + ": " + (e.getValue() >= 0 ? "&#0CBF93+" : "&#EF4444") + e.getValue());
                }
            }
            repLore.add(" ");
            repLore.add("&#0CBF93» Left-Click: Add/Set <faction> <delta>");
            repLore.add("&#EF4444» Right-Click: Clear Reputation Deltas");
            inventory.setItem(19, GemShopGuiFrame.createSimpleItem(
                    Material.EMERALD,
                    "&#EC4899&lFaction Reputation",
                    repLore, !rew.getRepDeltas().isEmpty()
            ));
            actions.put(19, ev -> {
                if (ev.isRightClick()) {
                    rew.setRepDeltas(Collections.emptyMap());
                    saveAndRefresh(arcReg, Sound.BLOCK_DISPENSER_FAIL);
                } else {
                    promptStepChat(viewer, step.getStepId(), returnCharId, PromptType.REP_DELTA,
                            "Type &#FFFFFF<faction> <delta> &#0CBF93(e.g. &#FFFFFFrebellion 15&#0CBF93), or &#EF4444cancel&#0CBF93:");
                }
            });

            // 20: Bound Anchor
            List<NpcAnchorSpec> charAnchors = arcReg != null ? arcReg.getAnchorsForCharacter(step.getSpeakerId()) : Collections.emptyList();
            inventory.setItem(20, GemShopGuiFrame.createSimpleItem(
                    Material.COMPASS,
                    "&#38BDF8&lBound Anchor: " + step.getNpcAnchorId(),
                    List.of(" ",
                            "&7Which anchor NPC projection offers this step.",
                            "&7Available for " + step.getSpeakerId() + ": &#FFFFFF" + charAnchors.size(),
                            " ",
                            "&#0CBF93» Click: Cycle Character Stage Anchors"),
                    false
            ));
            actions.put(20, ev -> {
                if (charAnchors.isEmpty()) return;
                int idx = -1;
                for (int i = 0; i < charAnchors.size(); i++) {
                    if (charAnchors.get(i).getAnchorId().equalsIgnoreCase(step.getNpcAnchorId())) { idx = i; break; }
                }
                step.setNpcAnchorId(charAnchors.get((idx + 1) % charAnchors.size()).getAnchorId());
                saveAndRefresh(arcReg, Sound.UI_BUTTON_CLICK);
            });

            // 21: Post-Action Behavior
            inventory.setItem(21, GemShopGuiFrame.createSimpleItem(
                    Material.ENDER_PEARL,
                    "&#C084FC&lPost-Action: " + step.getPostAction().name(),
                    List.of(" ",
                            "&7• &#FFFFFFSTAY: &7Remains at current anchor.",
                            "&7• &#FFFFFFPOOF_PHASE: &7Poofs in smoke particles & syncs next anchor.",
                            "&7• &#FFFFFFWALK_AND_ANCHOR: &7Walks & switches anchor.",
                            " ",
                            "&#FBBF24» Click to cycle Post-Action"),
                    step.getPostAction() != StoryStep.PostAction.STAY
            ));
            actions.put(21, ev -> {
                StoryStep.PostAction cur = step.getPostAction();
                StoryStep.PostAction next = cur == StoryStep.PostAction.STAY ? StoryStep.PostAction.POOF_PHASE
                        : (cur == StoryStep.PostAction.POOF_PHASE ? StoryStep.PostAction.WALK_AND_ANCHOR : StoryStep.PostAction.STAY);
                step.setPostAction(next);
                saveAndRefresh(arcReg, Sound.UI_BUTTON_CLICK);
            });

            // 22: Next Anchor
            String nxtA = step.getNextAnchorId().isBlank() ? "None" : step.getNextAnchorId();
            inventory.setItem(22, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.NEXT_PAGE,
                    "&#FDE047&lNext Anchor: " + nxtA,
                    List.of(" ",
                            "&7Target anchor shown after POOF_PHASE.",
                            " ",
                            "&#0CBF93» Left-Click: Cycle Speaker Anchors",
                            "&#EF4444» Right-Click: Clear (None)"),
                    false
            ));
            actions.put(22, ev -> {
                if (ev.isRightClick()) {
                    step.setNextAnchorId("");
                    saveAndRefresh(arcReg, Sound.UI_BUTTON_CLICK);
                    return;
                }
                if (charAnchors.isEmpty()) return;
                int idx = -1;
                for (int i = 0; i < charAnchors.size(); i++) {
                    if (charAnchors.get(i).getAnchorId().equalsIgnoreCase(step.getNextAnchorId())) { idx = i; break; }
                }
                step.setNextAnchorId(charAnchors.get((idx + 1) % charAnchors.size()).getAnchorId());
                saveAndRefresh(arcReg, Sound.UI_BUTTON_CLICK);
            });

            // 23: Bound Warp Zone
            inventory.setItem(23, GemShopGuiFrame.createSimpleItem(
                    Material.ENDER_EYE,
                    "&#38BDF8&lWarp Zone: " + (step.getWarpZoneId().isBlank() ? "Inherit" : step.getWarpZoneId()),
                    List.of(" ",
                            "&7Fast-travel destination offered for this step.",
                            " ",
                            "&#0CBF93» Left-Click: Pick Warp Zone",
                            "&#EF4444» Right-Click: Clear (Inherit District)"),
                    false
            ));
            actions.put(23, ev -> {
                if (ev.isRightClick()) {
                    step.setWarpZoneId("");
                    saveAndRefresh(arcReg, Sound.UI_BUTTON_CLICK);
                } else if (warpMenuGUI != null) {
                    warpMenuGUI.openForStepBinding(viewer, step.getStepId(), returnCharId);
                }
            });

            // 24: World Action Task
            Location aLoc = step.getActionLocation();
            inventory.setItem(24, GemShopGuiFrame.createSimpleItem(
                    step.getActionType().getIcon(),
                    "&#0CBF93&lAction: " + step.getActionType().name(),
                    List.of(" ",
                            "&7┃ Type: &#FFFFFF" + step.getActionType().getDisplayName(),
                            "&7┃ Target: &#FBBF24" + step.getActionTarget() + " &8(x" + step.getActionCount() + ")",
                            "&7┃ Location: &#CBD5E1" + (aLoc != null && aLoc.getWorld() != null
                                    ? aLoc.getWorld().getName() + " (" + aLoc.getBlockX() + ", " + aLoc.getBlockY() + ", " + aLoc.getBlockZ() + ")"
                                    : "Default / Anywhere"),
                            " ",
                            "&#0CBF93» Left-Click: Cycle Action Type",
                            "&#38BDF8» Right-Click: Set Action Location to Feet",
                            "&#FBBF24» Shift+Left: +1 Count | Shift+Right: Clear Loc"),
                    step.getActionType() != StageActionType.NONE
            ));
            actions.put(24, ev -> {
                ClickType c = ev.getClick();
                if (c == ClickType.SHIFT_RIGHT) {
                    step.setActionLocation(null);
                } else if (c == ClickType.SHIFT_LEFT) {
                    step.setActionCount(step.getActionCount() + 1);
                } else if (c.isRightClick()) {
                    step.setActionLocation(viewer.getLocation().clone());
                } else {
                    step.setActionType(step.getActionType().next());
                }
                saveAndRefresh(arcReg, Sound.BLOCK_NOTE_BLOCK_CHIME);
            });

            // Row 3 (28..30): Title/Objective, Next NPC, Reward Label
            inventory.setItem(28, GemShopGuiFrame.createSimpleItem(
                    Material.NAME_TAG,
                    "&#FFFFFF&lTitle & Objective",
                    List.of(" ",
                            "&7┃ Title: &#FBBF24" + step.getTitle(),
                            "&7┃ Objective: &#CBD5E1" + trimTitle(step.getObjective(), 38),
                            " ",
                            "&#0CBF93» Left-Click: Edit Title in Chat",
                            "&#38BDF8» Right-Click: Edit Objective in Chat"),
                    false
            ));
            actions.put(28, ev -> promptStepChat(viewer, step.getStepId(), returnCharId,
                    ev.isRightClick() ? PromptType.STEP_OBJECTIVE : PromptType.STEP_TITLE,
                    ev.isRightClick()
                            ? "Type the new step objective in chat (or &#EF4444cancel&#0CBF93):"
                            : "Type the new step title in chat (or &#EF4444cancel&#0CBF93):"));

            inventory.setItem(29, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_GLOBAL,
                    "&#38BDF8&lNext NPC: " + (step.getNextNpcId().isBlank() ? "Arc Finale" : step.getNextNpcId()),
                    List.of(" ", "&7Next NPC contact ID for HUD tracking.", " ",
                            "&#0CBF93» Left-Click: Type Next NPC ID",
                            "&#EF4444» Right-Click: Clear"),
                    false
            ));
            actions.put(29, ev -> {
                if (ev.isRightClick()) {
                    step.setNextNpcId("");
                    saveAndRefresh(arcReg, Sound.UI_BUTTON_CLICK);
                } else {
                    promptStepChat(viewer, step.getStepId(), returnCharId, PromptType.NEXT_NPC,
                            "Type the next_npc character ID (or &#FFFFFFclear&#0CBF93 / &#EF4444cancel&#0CBF93):");
                }
            });

            inventory.setItem(30, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.DROP_TAG,
                    "&#FBBF24&lReward Label",
                    List.of(" ",
                            "&7Current: &#FFFFFF" + (rew.getRewardLabel().isBlank() ? "Auto" : rew.getRewardLabel()),
                            " ",
                            "&#0CBF93» Left-Click: Type Custom Reward Label",
                            "&#EF4444» Right-Click: Clear"),
                    false
            ));
            actions.put(30, ev -> {
                if (ev.isRightClick()) {
                    rew.setRewardLabel("");
                    saveAndRefresh(arcReg, Sound.UI_BUTTON_CLICK);
                } else {
                    promptStepChat(viewer, step.getStepId(), returnCharId, PromptType.REWARD_LABEL,
                            "Type the custom rewards display label (or &#FFFFFFclear&#0CBF93 / &#EF4444cancel&#0CBF93):");
                }
            });

            // Bottom Bar
            inventory.setItem(46, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PREV_PAGE,
                    "&#38BDF8◀ Back to Stage List",
                    List.of(" ", "&7Returns to all stages for " + returnCharId + "."),
                    false
            ));
            actions.put(46, ev -> {
                if (stageListGUI != null) stageListGUI.open(viewer, returnCharId);
                else viewer.closeInventory();
            });

            inventory.setItem(49, GemShopGuiFrame.createSimpleItem(
                    Material.NETHER_STAR,
                    "&#0CBF93&lSave Step to YAML",
                    List.of(" ", "&7Saves edits to plugins/DCEssentials/npc/arcs/*.yml."),
                    false
            ));
            actions.put(49, ev -> {
                if (arcReg != null && arcReg.saveStoryStep(step)) {
                    DCMessage.sendGeneral(viewer, "Saved &#FFFFFF" + step.getStepId() + " &#0CBF93to disk.");
                    viewer.playSound(viewer.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.3f);
                }
            });

            inventory.setItem(52, GemShopGuiFrame.createSimpleItem(Material.BARRIER, "&#EF4444✖ Close", List.of(), false));
            actions.put(52, ev -> viewer.closeInventory());
        }

        private void saveAndRefresh(StoryArcRegistry arcReg, Sound sound) {
            if (arcReg != null) arcReg.saveStoryStep(step);
            viewer.playSound(viewer.getLocation(), sound, 0.8f, 1.25f);
            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
        }
    }

    private void promptStepChat(Player player, String stepId, String returnCharId, PromptType type, String msg) {
        player.closeInventory();
        stepPrompts.put(player.getUniqueId(), new StepPrompt(stepId, returnCharId, type));
        DCMessage.sendGeneral(player, msg);
    }

    private static String trimTitle(String s, int max) {
        if (s == null || s.isBlank()) return "Untitled";
        return s.length() > max ? s.substring(0, max - 2) + ".." : s;
    }

    // Legacy fallback for custom legacy-only stages
    public void open(Player player, String charId, int stageNum) {
        NpcCharacter c = registry.getCharacter(charId);
        if (c == null) return;
        NpcStage stage = c.getStage(stageNum);
        if (stage == null) {
            player.sendMessage(DragoncoteColor.PREFIX_ERROR + "Stage #" + stageNum + " does not exist for " + c.getShortName());
            return;
        }
        legacySessions.put(player.getUniqueId(), new StageEditSession(charId.toLowerCase(), stageNum));
        Inventory inv = Bukkit.createInventory(null, 54, "§8[Edit Ch." + stageNum + "] §d" + c.getShortName());
        ItemStack pane = GemShopGuiFrame.createSimpleItem(Material.GRAY_STAINED_GLASS_PANE, "§7", List.of(), false);
        for (int i = 0; i < 54; i++) inv.setItem(i, pane);
        inv.setItem(13, GemShopGuiFrame.createSimpleItem(Material.GOLD_INGOT,
                "§6§lCash Allocation: §a$" + String.format("%.2f", stage.getCashReward()),
                List.of("§e▶ Left-Click: §a+$500", "§e▶ Right-Click: §c-$500"), false));
        inv.setItem(45, GemShopGuiFrame.createSimpleItem(Material.ARROW, "§c§l◀ Back to Chapter List", List.of(), false));
        player.openInventory(inv);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        if (event.getInventory().getHolder() instanceof StoryStepHolder holder) {
            int rawSlot = event.getRawSlot();
            if (rawSlot >= 54) {
                // Allow picking up a DCEItem from own inventory to drop onto Slot 13
                return;
            }
            event.setCancelled(true);
            Consumer<InventoryClickEvent> action = holder.actions.get(rawSlot);
            if (action != null) action.accept(event);
            return;
        }

        // Legacy fallback handling
        StageEditSession session = legacySessions.get(player.getUniqueId());
        if (session == null || !event.getView().getTitle().startsWith("§8[Edit Ch.")) return;
        int rawSlot = event.getRawSlot();
        if (rawSlot < 54) event.setCancelled(true);
        else return;
        NpcCharacter c = registry.getCharacter(session.charId);
        NpcStage stage = c != null ? c.getStage(session.stageNum) : null;
        if (stage == null) return;
        if (rawSlot == 13) {
            double delta = event.isRightClick() ? -500.0 : 500.0;
            stage.setCashReward(Math.max(0.0, stage.getCashReward() + delta));
            registry.saveCustomStages(DCCosmetics.getInstance().getDataFolder());
            open(player, session.charId, session.stageNum);
        } else if (rawSlot == 45 && stageListGUI != null) {
            stageListGUI.open(player, session.charId);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onStepPromptChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        StepPrompt prompt = stepPrompts.remove(player.getUniqueId());
        if (prompt == null) return;
        event.setCancelled(true);
        String msg = event.getMessage().trim();
        DCCosmetics plugin = DCCosmetics.getInstance();
        if (plugin == null) return;

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (msg.equalsIgnoreCase("cancel") || msg.isEmpty()) {
                DCMessage.sendWarning(player, "Edit cancelled.");
                openStoryStep(player, prompt.stepId(), prompt.returnCharId());
                return;
            }
            StoryArcRegistry arcReg = plugin.getStoryArcRegistry();
            StoryStep step = arcReg != null ? arcReg.getStep(prompt.stepId()) : null;
            if (step == null) return;
            StoryRewardBundle rew = step.getRewards();

            switch (prompt.type()) {
                case DCE_ITEM_ID -> {
                    if (msg.equalsIgnoreCase("clear") || msg.equalsIgnoreCase("none")) {
                        rew.setDceItemId("");
                        rew.setDceItemAmount(1);
                    } else {
                        String[] parts = msg.split("\\s+");
                        rew.setDceItemId(parts[0].trim());
                        if (parts.length > 1) {
                            try { rew.setDceItemAmount(Integer.parseInt(parts[1])); } catch (NumberFormatException ignored) {}
                        }
                    }
                }
                case ADD_COMMAND -> {
                    List<String> cmds = new ArrayList<>(rew.getCommands());
                    cmds.add(msg.startsWith("/") ? msg.substring(1) : msg);
                    rew.setCommands(cmds);
                }
                case REP_DELTA -> {
                    String[] parts = msg.split("\\s+");
                    if (parts.length >= 2) {
                        try {
                            int delta = Integer.parseInt(parts[1]);
                            Map<String, Integer> map = new LinkedHashMap<>(rew.getRepDeltas());
                            map.put(parts[0].toLowerCase(Locale.ROOT), delta);
                            rew.setRepDeltas(map);
                        } catch (NumberFormatException e) {
                            DCMessage.sendError(player, "Invalid number: &#FFFFFF" + parts[1]);
                        }
                    }
                }
                case STEP_TITLE -> step.setTitle(msg);
                case STEP_OBJECTIVE -> step.setObjective(msg);
                case NEXT_NPC -> step.setNextNpcId(msg.equalsIgnoreCase("clear") || msg.equalsIgnoreCase("none") ? "" : msg);
                case REWARD_LABEL -> rew.setRewardLabel(msg.equalsIgnoreCase("clear") || msg.equalsIgnoreCase("none") ? "" : msg);
            }
            arcReg.saveStoryStep(step);
            DCMessage.sendGeneral(player, "Saved step edit for &#FFFFFF" + step.getStepId() + "&#0CBF93.");
            openStoryStep(player, prompt.stepId(), prompt.returnCharId());
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        legacySessions.remove(event.getPlayer().getUniqueId());
        stepPrompts.remove(event.getPlayer().getUniqueId());
    }
}
