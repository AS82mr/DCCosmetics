package dc.dcessentials.modules.npc.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.NpcDialogueEngine;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcFactionTheme;
import dc.dcessentials.modules.npc.model.NpcStage;
import dc.dcessentials.modules.npc.model.StoryRewardBundle;
import dc.dcessentials.modules.npc.model.StoryStep;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Canonical 54-slot GemShop-framed Mission Completion & Reward Showcase.
 * Displays cash payouts, starter/bonus Casino Chips, quest-only DCEItem drops,
 * Clearance XP, Skill XP, and Faction Reputation deltas.
 */
public class MissionRewardGUI implements Listener {

    private final NpcRegistry registry;
    private NpcDialogueEngine dialogueEngine;

    public MissionRewardGUI(NpcRegistry registry) {
        this.registry = registry;
    }

    public MissionRewardGUI(NpcRegistry registry, NpcDialogueEngine dialogueEngine,
                            dc.dcessentials.modules.npc.NpcZoneManager zoneManager) {
        this.registry = registry;
        this.dialogueEngine = dialogueEngine;
    }

    public void setDialogueEngine(NpcDialogueEngine dialogueEngine) {
        this.dialogueEngine = dialogueEngine;
    }

    public void open(Player player, String charId, int stageNum) {
        if (player == null || charId == null) return;
        NpcCharacter c = registry != null ? registry.getCharacter(charId) : null;
        NpcStage stg = c != null ? c.getStage(stageNum) : null;
        if (stg != null) {
            open(player, c, stg);
        }
    }

    /**
     * Opens the reward celebration view for a newly completed modular {@link StoryStep}.
     */
    public void openStoryStep(Player player, @Nullable NpcCharacter c, StoryStep step) {
        if (player == null || !player.isOnline() || step == null) return;
        GemShopGuiFrame.captureOpenParent(player);
        RewardHolder holder = new RewardHolder(player, c, step, null);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.75f, 1.3f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    /**
     * Legacy-compatible entrypoint forwarding cleanly into the GemShop-framed showcase.
     */
    public void open(Player player, NpcCharacter c, NpcStage stage) {
        if (player == null || !player.isOnline() || stage == null) return;
        GemShopGuiFrame.captureOpenParent(player);
        RewardHolder holder = new RewardHolder(player, c, null, stage);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.75f, 1.3f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    private final class RewardHolder implements DceGui {
        private final Player viewer;
        private final @Nullable NpcCharacter character;
        private final @Nullable StoryStep storyStep;
        private final @Nullable NpcStage legacyStage;
        private final Inventory inventory;
        private final Map<Integer, Runnable> actions = new HashMap<>();

        RewardHolder(Player viewer, @Nullable NpcCharacter character, @Nullable StoryStep storyStep, @Nullable NpcStage legacyStage) {
            this.viewer = viewer;
            this.character = character;
            this.storyStep = storyStep;
            this.legacyStage = legacyStage;

            NpcFactionTheme theme = character != null ? character.getFactionTheme() : NpcFactionTheme.REBELLION;
            String title = GemShopGuiFrame.resolveTitle(viewer, "Mission", "Cleared", "&" + theme.getPrimaryHex());
            this.inventory = Bukkit.createInventory(this, GemShopGuiFrame.SIZE, title);
            render();
        }

        @Override
        public @NotNull Inventory getInventory() { return inventory; }

        private void render() {
            actions.clear();
            GemShopGuiFrame.applyChrome(inventory, 0, -1);

            NpcFactionTheme theme = character != null ? character.getFactionTheme() : NpcFactionTheme.REBELLION;
            String stepTitle = storyStep != null ? storyStep.getTitle() : (legacyStage != null ? legacyStage.getTitle() : "Mission");
            String speakerName = character != null ? character.getShortName() : "Contact";

            // Slot 0: Hub Overview Card
            inventory.setItem(GemShopGuiFrame.HUB_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PITY_MILESTONES,
                    "&#0CBF93&lMission Cleared",
                    List.of(
                            " ",
                            "&7┃ Chapter: &f" + stepTitle,
                            "&7┃ Contact: &" + theme.getPrimaryHex() + speakerName,
                            " ",
                            "&7All earned currencies and items have",
                            "&7been delivered directly to your profile."
                    ),
                    true
            ));

            // Canvas Slots starting top-left row-by-row inside the 6x4 AIR grid (10..15, 19..24, ...)
            List<ItemStack> cards = buildRewardCards();
            int[] centeredSlots = {
                    10, 11, 12, 13, 14, 15,
                    19, 20, 21, 22, 23, 24,
                    28, 29, 30, 31, 32, 33,
                    37, 38, 39, 40, 41, 42
            };
            for (int i = 0; i < cards.size() && i < centeredSlots.length; i++) {
                inventory.setItem(centeredSlots[i], cards.get(i));
            }

            // Sidebar (17: Story Hub)
            inventory.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[0], GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_GLOBAL,
                    "&#38BDF8&lStory Dossier",
                    List.of(" ", "&7Open /lore to track next missions", "&7or replay Abyssal memories."),
                    false
            ));
            actions.put(GemShopGuiFrame.SIDEBAR_SLOTS[0], () -> {
                if (DCCosmetics.getInstance().getServer().getPluginCommand("lore") != null) {
                    viewer.performCommand("lore");
                } else {
                    viewer.closeInventory();
                }
            });

            // Slot 45 Telemetry
            String nextHint = (storyStep != null && !storyStep.getNextNpcId().isBlank())
                    ? "Seek " + storyStep.getNextNpcId()
                    : "Inspect /lore for available arcs";
            inventory.setItem(GemShopGuiFrame.TELEMETRY_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.INFO_ORB,
                    "&#84E2CD&lNext Vector",
                    List.of(" ", "&7┃ Follow-Up: &f" + nextHint),
                    false
            ));

            // Slot 46 Back + Slot 49 Continue
            inventory.setItem(GemShopGuiFrame.BACK_SLOT, GemShopGuiFrame.createBackButton(viewer));
            actions.put(GemShopGuiFrame.BACK_SLOT, () -> GemShopGuiFrame.goBack(viewer));

            inventory.setItem(GemShopGuiFrame.BOTTOM_CENTER_SLOT, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.NEXT_PAGE,
                    "&#0CBF93&lClaimed & Continue",
                    List.of(" ", "&7Click to close showcase."),
                    false
            ));
            actions.put(GemShopGuiFrame.BOTTOM_CENTER_SLOT, viewer::closeInventory);
        }

        private List<ItemStack> buildRewardCards() {
            List<ItemStack> out = new ArrayList<>();
            if (storyStep != null) {
                StoryRewardBundle rew = storyStep.getRewards();
                if (rew.getCash() > 0) {
                    out.add(GemShopGuiFrame.createHead(
                            GuiHeadCatalog.DROP_GOLD_ORB,
                            "&#FACC15&lCurrency Payout",
                            List.of(" ", "&7┃ Credited: &#FFFFFF$" + (long) rew.getCash()),
                            true
                    ));
                }
                if (rew.getChipsCount() > 0) {
                    out.add(GemShopGuiFrame.createHead(
                            GuiHeadCatalog.CAT_CASINO,
                            "&#EC4899&lCasino Chips",
                            List.of(" ", "&7┃ Issued: &#FFFFFF" + rew.getChipsCount() + "x $" + (long) rew.getChipDenomination() + " Chips",
                                    "&7Use at Drift tables or Club booths."),
                            true
                    ));
                }
                if (!rew.getDceItemId().isBlank()) {
                    ItemStack real = GuiHeadCatalog.resolveRewardPreviewIcon(
                            "DCE_ITEM", rew.getDceItemId(), null, GuiHeadCatalog.KEYSTONE_ENERGY_CUBE, Material.NETHER_STAR
                    );
                    out.add(real);
                }
                if (rew.getClearanceXp() > 0) {
                    out.add(GuiHeadCatalog.createClearanceEmblem(
                            "&#C084FC&lClearance XP",
                            List.of(" ", "&7┃ Storyline Grant: &#FFFFFF+" + rew.getClearanceXp() + " " + dc.dcessentials.modules.items.util.FontImageUtil.dcLogoTag() + " &#FFFFFFXP"),
                            false
                    ));
                }
                if (rew.getSkillXp() > 0 && !rew.getSkillTarget().isBlank()) {
                    out.add(GemShopGuiFrame.createHead(
                            GuiHeadCatalog.STAT_OFFENSE,
                            "&#84E2CD&lSkill Experience",
                            List.of(" ", "&7┃ Skill: &#FFFFFF" + rew.getSkillTarget(),
                                    "&7┃ Bonus XP: &#0CBF93+" + (long) rew.getSkillXp() + " XP"),
                            false
                    ));
                }
                if (!rew.getRepDeltas().isEmpty()) {
                    List<String> repLore = new ArrayList<>();
                    repLore.add(" ");
                    for (var e : rew.getRepDeltas().entrySet()) {
                        String sign = e.getValue() >= 0 ? "&#0CBF93+" : "&#EF4444";
                        repLore.add("&7┃ " + e.getKey() + ": " + sign + e.getValue());
                    }
                    out.add(GemShopGuiFrame.createHead(
                            GuiHeadCatalog.SYNERGY_WISDOM,
                            "&#38BDF8&lFaction Standing",
                            repLore,
                            false
                    ));
                }
                if (out.isEmpty()) {
                    out.add(GemShopGuiFrame.createHead(
                            GuiHeadCatalog.INFO_ORB,
                            "&#0CBF93&lArchive Updated",
                            List.of(" ", "&7Step recorded cleanly in /lore."),
                            false
                    ));
                }
            } else if (legacyStage != null) {
                if (legacyStage.getCashReward() > 0) {
                    out.add(GemShopGuiFrame.createHead(
                            GuiHeadCatalog.DROP_GOLD_ORB,
                            "&#FACC15&lCurrency Payout",
                            List.of(" ", "&7┃ Credited: &#FFFFFF$" + (long) legacyStage.getCashReward()),
                            true
                    ));
                }
                if (legacyStage.getCustomRewardItem() != null && !legacyStage.getCustomRewardItem().getType().isAir()) {
                    out.add(legacyStage.getCustomRewardItem().clone());
                }
            }
            return out;
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof RewardHolder holder)) return;
        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= GemShopGuiFrame.SIZE) return;
        Runnable action = holder.actions.get(event.getRawSlot());
        if (action != null) {
            action.run();
        }
    }
}
