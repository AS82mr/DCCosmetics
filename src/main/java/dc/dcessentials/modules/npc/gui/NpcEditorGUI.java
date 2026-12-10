package dc.dcessentials.modules.npc.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.DceGui;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.NpcCanonManager;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.NpcZoneManager;
import dc.dcessentials.modules.npc.StoryArcRegistry;
import dc.dcessentials.modules.npc.backend.PhoenixNpcBackend;
import dc.dcessentials.modules.npc.migration.CitizensMigrationService;
import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcEngineMode;
import dc.dcessentials.modules.npc.model.NpcZone;
import dc.dcessentials.modules.npc.model.StoryStep;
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
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 54-Slot PhoenixNPC Character Dossier & Multi-Stage Anchor Editor (/dcnpc edit <id>).
 * Manages per-stage anchors, yaw/rotation, scale, pose, look-at-player, ModelEngine rigs,
 * Skin Baking, visibility rules, and Storyline Stages & Rewards.
 */
public class NpcEditorGUI implements Listener {

    private enum PromptType {
        NEW_ANCHOR_KEY,
        VISIBILITY_RULE,
        IDLE_ANIMATION,
        INTERACT_ANIMATION
    }

    private record ChatPrompt(String charId, String anchorId, PromptType type) {}

    private static final String[] POSES = {"STANDING", "SNEAKING", "SLEEPING", "SWIMMING"};
    private static final String[] COMMON_ANIMS = {"idle", "work", "talk", "wave", "sit"};

    private final NpcRegistry registry;
    private final NpcZoneManager zoneManager;
    private final NpcCanonManager canonManager;

    private NpcStageEditorGUI stageEditorGUI;
    private NpcTrackerGUI trackerGUI;
    private NpcEngineSelectorGUI engineSelectorGUI;
    private WarpMenuGUI warpMenuGUI;
    private SkinBakeGUI skinBakeGUI;

    private final Map<UUID, ChatPrompt> chatPrompts = new ConcurrentHashMap<>();

    public NpcEditorGUI(NpcRegistry registry, NpcZoneManager zoneManager, NpcCanonManager canonManager) {
        this.registry = registry;
        this.zoneManager = zoneManager;
        this.canonManager = canonManager;
    }

    public void setStageEditorGUI(NpcStageEditorGUI stageEditorGUI) { this.stageEditorGUI = stageEditorGUI; }
    public void setTrackerGUI(NpcTrackerGUI trackerGUI) { this.trackerGUI = trackerGUI; }
    public void setEngineSelectorGUI(NpcEngineSelectorGUI engineSelectorGUI) { this.engineSelectorGUI = engineSelectorGUI; }
    public void setWarpMenuGUI(WarpMenuGUI warpMenuGUI) { this.warpMenuGUI = warpMenuGUI; }
    public void setSkinBakeGUI(SkinBakeGUI skinBakeGUI) { this.skinBakeGUI = skinBakeGUI; }

    public void open(Player player, String charId) {
        open(player, charId, null);
    }

    public void open(Player player, String charId, String selectedAnchorId) {
        if (player == null || !player.isOnline()) return;
        if (charId != null && charId.contains(":")) {
            charId = charId.split(":")[0];
        }
        String cleanId = charId != null ? charId.trim().toLowerCase(Locale.ROOT) : "corvus";
        NpcCharacter c = resolveCharacter(cleanId);
        if (c == null) {
            DCMessage.sendError(player, "Character &#FFFFFF" + cleanId + " &#FCA5A5not found in registry.");
            return;
        }
        EditorHolder holder = new EditorHolder(player, c, selectedAnchorId);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.7f, 1.25f);
        GemShopGuiFrame.transition(player, holder.getInventory());
    }

    private NpcCharacter resolveCharacter(String charId) {
        DCCosmetics plugin = DCCosmetics.getInstance();
        StoryArcRegistry arcReg = plugin != null ? plugin.getStoryArcRegistry() : null;
        if (arcReg != null) {
            NpcCharacter c = arcReg.getCharacter(charId);
            if (c != null) return c;
        }
        return registry.getCharacter(charId);
    }

    private final class EditorHolder implements DceGui {
        private final Player viewer;
        private final Inventory inventory;
        private final Map<Integer, Consumer<ClickType>> actions = new HashMap<>();
        private NpcCharacter character;
        private String selectedAnchorId;

        EditorHolder(Player viewer, NpcCharacter character, String selectedAnchorId) {
            this.viewer = viewer;
            this.character = character;
            this.selectedAnchorId = selectedAnchorId;
            String title = ColorUtil.colorize("&#1E293B&lNPC Editor &8| "
                    + (character.getHexColor() != null ? character.getHexColor() : "&#84E2CD")
                    + "&l" + character.getShortName());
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
            CitizensMigrationService mig = plugin != null ? plugin.getCitizensMigrationService() : null;
            PhoenixNpcBackend backend = plugin != null ? plugin.getPhoenixNpcBackend() : null;

            NpcCharacter refreshed = resolveCharacter(character.getId());
            if (refreshed != null) character = refreshed;

            List<NpcAnchorSpec> anchors = arcReg != null
                    ? new ArrayList<>(arcReg.getAnchorsForCharacter(character.getId()))
                    : Collections.emptyList();
            NpcAnchorSpec selected = resolveSelectedAnchor(anchors);

            // Slot 0: Character Dossier Header
            List<String> idLore = new ArrayList<>();
            idLore.add(" ");
            idLore.add("&7┃ ID: &#FFFFFF" + character.getId());
            idLore.add("&7┃ Full Name: &#FFFFFF" + character.getFullName());
            idLore.add("&7┃ Role: &#FDE047" + character.getRole());
            idLore.add("&7┃ District: &#38BDF8" + (character.getDistrict() != null ? character.getDistrict().getFullTitle() : "Sanctuary"));
            idLore.add("&7┃ Placed Anchors: &#0CBF93" + anchors.size());
            if (character.getQuote() != null && !character.getQuote().isBlank()) {
                idLore.add(" ");
                idLore.add("&7\"&o" + character.getQuote() + "&7\"");
            }
            inventory.setItem(0, GemShopGuiFrame.createSimpleItem(
                    character.getIcon() != null ? character.getIcon() : Material.PLAYER_HEAD,
                    (character.getHexColor() != null ? character.getHexColor() : "&#84E2CD") + "&l" + character.getShortName(),
                    idLore, false
            ));

            // Slot 2: Rendering Engine & 3D Model Selector
            NpcEngineMode mode = selected != null ? selected.getEngineMode() : NpcEngineMode.parse(character.getEngineType());
            String activeModel = selected != null && selected.getModelId() != null
                    ? selected.getModelId() : character.getModelId();
            List<String> engLore = new ArrayList<>();
            engLore.add(" ");
            engLore.add("&7┃ Anchor: &#FFFFFF" + (selected != null ? selected.getAnchorId() : "Unplaced"));
            engLore.add("&7┃ Engine Mode: &#C084FC" + mode.name());
            engLore.add("&7┃ 3D Model ID: &#FBBF24" + (activeModel != null && !activeModel.isBlank() ? activeModel : "None (Player Rig)"));
            engLore.add("&7┃ Idle Anim: &#38BDF8" + (selected != null ? selected.getIdleAnimation() : "idle"));
            engLore.add(" ");
            engLore.add("&#0CBF93» Left-Click: Choose 3D Model & Anims");
            engLore.add("&#FBBF24» Right-Click: Cycle Engine Mode");
            inventory.setItem(2, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PITY_ALL_TRACKS,
                    "&#C084FC&lEngine & 3D Models",
                    engLore, mode.isModelEngine()
            ));
            actions.put(2, click -> {
                if (click.isRightClick()) {
                    if (selected == null) {
                        DCMessage.sendWarning(viewer, "Place an anchor first before cycling engine mode.");
                        return;
                    }
                    NpcEngineMode[] vals = NpcEngineMode.values();
                    NpcEngineMode next = vals[(selected.getEngineMode().ordinal() + 1) % vals.length];
                    selected.setEngineMode(next);
                    character.setEngineType(next.isModelEngine() ? "MODEL_ENGINE" : "PLAYER");
                    persistAnchorAndRespawn(selected, arcReg, mig);
                    DCMessage.sendGeneral(viewer, "Switched &#FFFFFF" + selected.getAnchorId() + " &#0CBF93-> &#C084FC" + next.name());
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else if (engineSelectorGUI != null) {
                    engineSelectorGUI.openForAnchor(viewer, character.getId(), selected != null ? selected.getAnchorId() : null);
                }
            });

            // Slot 4: Storyline Steps & Stage Rewards Editor
            List<StoryStep> steps = arcReg != null ? arcReg.getStepsForCharacter(character.getId()) : Collections.emptyList();
            List<String> stepLore = new ArrayList<>();
            stepLore.add(" ");
            stepLore.add("&7┃ Storyline Steps: &#FBBF24" + steps.size());
            if (steps.isEmpty()) {
                stepLore.add("  &8(Legacy stages: " + character.getStages().size() + ")");
            } else {
                int shown = 0;
                for (StoryStep st : steps) {
                    if (shown++ >= 5) {
                        stepLore.add("  &8... +" + (steps.size() - 5) + " more steps");
                        break;
                    }
                    String rewStr = st.getRewards().getCash() > 0
                            ? " &#0CBF93($" + (int) st.getRewards().getCash() + ")" : "";
                    stepLore.add("  &7• &#FFFFFF" + st.getStepId() + rewStr);
                }
            }
            stepLore.add(" ");
            stepLore.add("&#0CBF93» Left-Click: Edit Stages, Rewards & Triggers");
            stepLore.add("&#38BDF8» Right-Click: Print Step Dossier to Chat");
            inventory.setItem(4, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PITY_MILESTONES,
                    "&#FBBF24&lStages & Rewards",
                    stepLore, !steps.isEmpty()
            ));
            actions.put(4, click -> {
                if (click.isRightClick()) {
                    printStepsDossier(viewer, character, steps);
                } else if (stageEditorGUI != null) {
                    stageEditorGUI.open(viewer, character.getId());
                }
            });

            // Slot 6: Skin & .bbmodel Baker
            var skinProc = plugin != null ? plugin.getSkinProcessor() : null;
            boolean hasPng = skinProc != null && skinProc.hasLocalPng(character.getId());
            boolean hasPrime = skinProc != null && skinProc.hasSignedCache(character.getId(), "prime");
            List<String> skLore = new ArrayList<>();
            skLore.add(" ");
            skLore.add("&7┃ Skin Key: &#FFFFFF" + character.getSkin());
            skLore.add("&7┃ Local PNG: " + (hasPng ? "&#0CBF93✔ default.png" : "&8✖ None"));
            skLore.add("&7┃ Signed Cache: " + (hasPrime ? "&#0CBF93✔ Baked" : "&8Not Baked"));
            skLore.add(" ");
            skLore.add("&#0CBF93» Left-Click: Open Skin & .bbmodel Baker");
            skLore.add("&#38BDF8» Right-Click: Live Respawn All Anchors");
            inventory.setItem(6, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.DROP_AMETHYST_ORB,
                    "&#EC4899&lSkin & Baker",
                    skLore, false
            ));
            actions.put(6, click -> {
                if (click.isRightClick()) {
                    int n = respawnAllCharacterAnchors(character, arcReg, mig);
                    DCMessage.sendGeneral(viewer, "Refreshed &#FFFFFF" + n + " &#0CBF93anchor(s) for " + character.getShortName() + ".");
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else if (skinBakeGUI != null) {
                    skinBakeGUI.openChar(viewer, character.getId());
                }
            });

            // Slot 8: Quick TP
            inventory.setItem(8, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_GLOBAL,
                    "&#38BDF8&lTeleport to NPC",
                    List.of(" ", "&7Teleports to the selected anchor", "&7(or district hub if unplaced)."),
                    false
            ));
            actions.put(8, click -> teleportToAnchor(viewer, selected));

            // Row 1 inside Canvas (10..15): Multi-Stage Anchor Tabs + [+ New Stage Anchor]
            int tabSlotIdx = 0;
            int[] anchorSlots = {10, 11, 12, 13, 14, 15};
            for (NpcAnchorSpec a : anchors) {
                if (tabSlotIdx >= anchorSlots.length - (anchors.size() < anchorSlots.length ? 1 : 0)) break;
                int s = anchorSlots[tabSlotIdx++];
                boolean isSel = selected != null && a.getAnchorId().equalsIgnoreCase(selected.getAnchorId());
                boolean isLive = backend != null && backend.hasAnchor(a.getAnchorId());
                List<String> aLore = new ArrayList<>();
                aLore.add(" ");
                aLore.add("&7┃ Key: &#FFFFFF" + a.getAnchorKey());
                aLore.add("&7┃ World: &#FFFFFF" + a.getWorldName() + " &8(" + (int) a.getX() + ", " + (int) a.getY() + ", " + (int) a.getZ() + ")");
                aLore.add("&7┃ Engine: &#C084FC" + a.getEngineMode().name()
                        + (a.getModelId() != null ? " &8(" + a.getModelId() + ")" : ""));
                aLore.add("&7┃ Rule: &#FDE047" + (a.getVisibilityRule().isBlank() ? "Always Visible" : a.getVisibilityRule()));
                aLore.add("&7┃ Live: " + (isLive ? "&#0CBF93✔ Active" : "&#EF4444✖ Not Spawned"));
                aLore.add(" ");
                aLore.add(isSel ? "&#0CBF93✔ Selected for Editing" : "&#38BDF8» Left-Click: Select Anchor");
                aLore.add("&#FBBF24» Shift+Left: Teleport Here");
                aLore.add("&#0CBF93» Right-Click: Move THIS Anchor to Feet");
                inventory.setItem(s, GemShopGuiFrame.createSimpleItem(
                        isSel ? Material.LIME_CONCRETE : Material.CYAN_TERRACOTTA,
                        (isSel ? "&#0CBF93&l" : "&#38BDF8&l") + a.getAnchorId(),
                        aLore, isSel
                ));
                actions.put(s, click -> {
                    if (click == ClickType.SHIFT_LEFT) {
                        teleportToAnchor(viewer, a);
                    } else if (click.isRightClick()) {
                        moveAnchorToPlayer(viewer, a, arcReg, mig);
                        this.selectedAnchorId = a.getAnchorId();
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    } else {
                        this.selectedAnchorId = a.getAnchorId();
                        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    }
                });
            }

            if (tabSlotIdx < anchorSlots.length && arcReg != null) {
                int addSlot = anchorSlots[tabSlotIdx];
                inventory.setItem(addSlot, GemShopGuiFrame.createHead(
                        GuiHeadCatalog.ADMIN_EDITOR,
                        "&#0CBF93&l+ New Stage Anchor",
                        List.of(" ",
                                "&7Creates an additional stage anchor",
                                "&7at your feet for multi-location arcs.",
                                " ",
                                "&#0CBF93» Left-Click: Auto-name & Place Here",
                                "&#FBBF24» Right-Click: Type Custom Key in Chat"),
                        false
                ));
                actions.put(addSlot, click -> {
                    if (click.isRightClick()) {
                        promptChat(viewer, character.getId(), null, PromptType.NEW_ANCHOR_KEY,
                                "Type the stage anchor key suffix in chat (e.g. &#FFFFFFvault_post&#0CBF93), or &#EF4444cancel&#0CBF93.");
                    } else {
                        NpcAnchorSpec created = arcReg.createStageAnchor(character, null, viewer.getLocation().clone());
                        if (created != null) {
                            if (mig != null) mig.spawnAnchorAllDimensions(created);
                            this.selectedAnchorId = created.getAnchorId();
                            DCMessage.sendGeneral(viewer, "Created stage anchor &#FFFFFF" + created.getAnchorId() + " &#0CBF93at your feet!");
                            viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.4f);
                            GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                        } else {
                            DCMessage.sendError(viewer, "Could not create stage anchor at this location.");
                        }
                    }
                });
            }

            // Row 2 inside Canvas (19..24): Selected Anchor Transform & Behavior Controls
            // 19: Position & Delete
            List<String> posLore = new ArrayList<>();
            posLore.add(" ");
            if (selected != null) {
                posLore.add("&7┃ Anchor: &#FFFFFF" + selected.getAnchorId());
                posLore.add("&7┃ World: &#FFFFFF" + selected.getWorldName());
                posLore.add("&7┃ XYZ: &#0CBF93" + String.format("%.2f, %.2f, %.2f", selected.getX(), selected.getY(), selected.getZ()));
                posLore.add("&7┃ Yaw/Pitch: &#FDE047" + String.format("%.1f° / %.1f°", selected.getYaw(), selected.getPitch()));
                posLore.add(" ");
                posLore.add("&#0CBF93» Left-Click: Move Anchor to YOUR Position");
                posLore.add("&#38BDF8» Right-Click: Teleport to Anchor");
                if (!selected.getAnchorId().endsWith("_default")) {
                    posLore.add("&#EF4444» Shift+Right: Delete Stage Anchor");
                }
            } else {
                posLore.add("&7No anchor placed yet.");
                posLore.add(" ");
                posLore.add("&#0CBF93» Left-Click: Create Primary Anchor Here");
            }
            inventory.setItem(19, GemShopGuiFrame.createHead(GuiHeadCatalog.CAT_OVERWORLD, "&#38BDF8&lAnchor Position", posLore, false));
            actions.put(19, click -> {
                if (selected == null && arcReg != null) {
                    Location here = viewer.getLocation().clone();
                    NpcAnchorSpec primary = new NpcAnchorSpec(
                            character.getId() + "_default", character.getId(), "default",
                            character.getDistrict() != null ? character.getDistrict().getId() : "sanctuary",
                            here.getWorld() != null ? here.getWorld().getName() : "spawn_main",
                            here.getX(), here.getY(), here.getZ(), here.getYaw(), here.getPitch()
                    );
                    primary.setReplicateSpawnDimensions(primary.getWorldName().equalsIgnoreCase("spawn_main"));
                    persistAnchorAndRespawn(primary, arcReg, mig);
                    this.selectedAnchorId = primary.getAnchorId();
                    DCMessage.sendGeneral(viewer, "Placed primary anchor &#FFFFFF" + primary.getAnchorId() + "&#0CBF93!");
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    return;
                }
                if (selected == null) return;
                if (click == ClickType.SHIFT_RIGHT && arcReg != null) {
                    if (arcReg.deleteExtraAnchor(selected.getAnchorId())) {
                        if (backend != null) {
                            backend.removeAnchor(selected.getAnchorId());
                            backend.removeAnchor(selected.getAnchorId() + "__snow");
                            backend.removeAnchor(selected.getAnchorId() + "__bw");
                        }
                        DCMessage.sendWarning(viewer, "Deleted stage anchor &#FFFFFF" + selected.getAnchorId() + "&#FDE047.");
                        this.selectedAnchorId = null;
                        GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                    } else {
                        DCMessage.sendError(viewer, "Primary _default anchors cannot be deleted.");
                    }
                    return;
                }
                if (click.isRightClick()) {
                    teleportToAnchor(viewer, selected);
                    return;
                }
                moveAnchorToPlayer(viewer, selected, arcReg, mig);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            // 20: Rotation / Yaw
            float curYaw = selected != null ? selected.getYaw() : 0f;
            inventory.setItem(20, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PITY_GAUGE,
                    "&#FBBF24&lRotation: " + String.format("%.1f°", curYaw),
                    List.of(" ",
                            "&7Adjusts saved facing yaw on this anchor.",
                            " ",
                            "&#0CBF93» Left-Click: +15°",
                            "&#EF4444» Right-Click: -15°",
                            "&#38BDF8» Shift+Left: Face YOU",
                            "&#C084FC» Shift+Right: Copy YOUR Yaw"),
                    false
            ));
            actions.put(20, click -> {
                if (selected == null) return;
                float newYaw = selected.getYaw();
                if (click == ClickType.SHIFT_LEFT) {
                    Location pLoc = viewer.getLocation();
                    double dx = pLoc.getX() - selected.getX();
                    double dz = pLoc.getZ() - selected.getZ();
                    newYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                } else if (click == ClickType.SHIFT_RIGHT) {
                    newYaw = viewer.getLocation().getYaw();
                } else if (click.isRightClick()) {
                    newYaw -= 15f;
                } else {
                    newYaw += 15f;
                }
                while (newYaw > 180f) newYaw -= 360f;
                while (newYaw <= -180f) newYaw += 360f;
                selected.setYaw(newYaw);
                persistAnchorAndRespawn(selected, arcReg, mig);
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.35f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            // 21: Scale
            double curScale = selected != null ? selected.getScale() : 1.0;
            inventory.setItem(21, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.STAT_THERMAL,
                    "&#0CBF93&lScale: " + String.format("%.2fx", curScale),
                    List.of(" ",
                            "&7Scales the NPC or 3D rig size (0.5x – 2.5x).",
                            " ",
                            "&#0CBF93» Left-Click: +0.1x",
                            "&#EF4444» Right-Click: -0.1x",
                            "&#FBBF24» Shift+Left: Reset 1.0x"),
                    false
            ));
            actions.put(21, click -> {
                if (selected == null) return;
                double nextScale = selected.getScale();
                if (click == ClickType.SHIFT_LEFT) {
                    nextScale = 1.0;
                } else if (click.isRightClick()) {
                    nextScale = Math.max(0.5, Math.round((nextScale - 0.1) * 100.0) / 100.0);
                } else {
                    nextScale = Math.min(2.5, Math.round((nextScale + 0.1) * 100.0) / 100.0);
                }
                selected.setScale(nextScale);
                persistAnchorAndRespawn(selected, arcReg, mig);
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.35f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            // 22: Pose
            String curPose = selected != null ? selected.getPose() : "STANDING";
            inventory.setItem(22, GemShopGuiFrame.createSimpleItem(
                    Material.ARMOR_STAND,
                    "&#38BDF8&lPose: " + curPose,
                    List.of(" ", "&7Click to cycle entity pose:",
                            "&8STANDING / SNEAKING / SLEEPING / SWIMMING"),
                    false
            ));
            actions.put(22, click -> {
                if (selected == null) return;
                int idx = 0;
                for (int i = 0; i < POSES.length; i++) {
                    if (POSES[i].equalsIgnoreCase(selected.getPose())) { idx = i; break; }
                }
                selected.setPose(POSES[(idx + 1) % POSES.length]);
                persistAnchorAndRespawn(selected, arcReg, mig);
                viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            // 23: Look At Player
            boolean lookAt = selected == null || selected.isLookAtPlayer();
            inventory.setItem(23, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.INFO_ORB,
                    (lookAt ? "&#0CBF93" : "&#EF4444") + "&lLook At Player: " + (lookAt ? "ON" : "OFF"),
                    List.of(" ", "&7Turns NPC head toward nearby players.", " ", "&#FBBF24» Click to toggle"),
                    lookAt
            ));
            actions.put(23, click -> {
                if (selected == null) return;
                selected.setLookAtPlayer(!selected.isLookAtPlayer());
                persistAnchorAndRespawn(selected, arcReg, mig);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            // 24: Spawn Dimension Mirroring
            boolean repSpawn = selected != null && selected.isReplicateSpawnDimensions();
            inventory.setItem(24, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_END,
                    (repSpawn ? "&#0CBF93" : "&#94A3B8") + "&lMirror Dimensions: " + (repSpawn ? "ON" : "OFF"),
                    List.of(" ", "&7Automatically mirrors anchor across", "&fspawn_main, spawn_snow & spawn_bw.", " ", "&#FBBF24» Click to toggle"),
                    repSpawn
            ));
            actions.put(24, click -> {
                if (selected == null) return;
                selected.setReplicateSpawnDimensions(!selected.isReplicateSpawnDimensions());
                persistAnchorAndRespawn(selected, arcReg, mig);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            // Row 3 inside Canvas (28..33)
            // 28: Pick 3D Model Shortcut
            inventory.setItem(28, GemShopGuiFrame.createSimpleItem(
                    Material.NETHER_STAR,
                    "&#C084FC&l3D Model Picker",
                    List.of(" ", "&7Active Model: &#FFFFFF" + (activeModel != null ? activeModel : "None"),
                            "&7Opens full categorized Scenes & ModelEngine",
                            "&7blueprint selector for this anchor."),
                    false
            ));
            actions.put(28, click -> {
                if (engineSelectorGUI != null) {
                    engineSelectorGUI.openForAnchor(viewer, character.getId(), selected != null ? selected.getAnchorId() : null);
                }
            });

            // 29: Idle & Interact Animations
            String idleAnim = selected != null && selected.getIdleAnimation() != null ? selected.getIdleAnimation() : "idle";
            String interAnim = selected != null && selected.getInteractAnimation() != null ? selected.getInteractAnimation() : "None";
            inventory.setItem(29, GemShopGuiFrame.createSimpleItem(
                    Material.BLAZE_POWDER,
                    "&#F97316&lAnimations",
                    List.of(" ", "&7┃ Idle Anim: &#FFFFFF" + idleAnim,
                            "&7┃ Interact Anim: &#FFFFFF" + interAnim,
                            " ",
                            "&#0CBF93» Left-Click: Type Idle Anim in Chat",
                            "&#FBBF24» Right-Click: Cycle Common Idle Anim",
                            "&#38BDF8» Shift+Left: Type Interact Anim",
                            "&#EF4444» Shift+Right: Clear Interact Anim"),
                    false
            ));
            actions.put(29, click -> {
                if (selected == null) return;
                if (click == ClickType.SHIFT_RIGHT) {
                    selected.setInteractAnimation(null);
                    persistAnchorAndRespawn(selected, arcReg, mig);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else if (click == ClickType.SHIFT_LEFT) {
                    promptChat(viewer, character.getId(), selected.getAnchorId(), PromptType.INTERACT_ANIMATION,
                            "Type the ModelEngine interact_animation name (or &#EF4444cancel&#0CBF93):");
                } else if (click.isRightClick()) {
                    int idx = 0;
                    for (int i = 0; i < COMMON_ANIMS.length; i++) {
                        if (COMMON_ANIMS[i].equalsIgnoreCase(selected.getIdleAnimation())) { idx = i; break; }
                    }
                    selected.setIdleAnimation(COMMON_ANIMS[(idx + 1) % COMMON_ANIMS.length]);
                    persistAnchorAndRespawn(selected, arcReg, mig);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else {
                    promptChat(viewer, character.getId(), selected.getAnchorId(), PromptType.IDLE_ANIMATION,
                            "Type the ModelEngine idle_animation name (e.g. &#FFFFFFidle&#0CBF93), or &#EF4444cancel&#0CBF93:");
                }
            });

            // 30: Visibility Rule
            String visRule = selected != null ? selected.getVisibilityRule() : "";
            inventory.setItem(30, GemShopGuiFrame.createSimpleItem(
                    Material.ENDER_EYE,
                    "&#FDE047&lVisibility Rule",
                    List.of(" ", "&7Current Rule:",
                            "  &#FFFFFF" + (visRule.isBlank() ? "Always Visible" : visRule),
                            " ",
                            "&7Examples: &#CBD5E1step_done:a1_s2_corvus_briefing",
                            "&#0CBF93» Left-Click: Set Rule in Chat",
                            "&#EF4444» Right-Click: Clear (Always Visible)"),
                    !visRule.isBlank()
            ));
            actions.put(30, click -> {
                if (selected == null) return;
                if (click.isRightClick()) {
                    selected.setVisibilityRule("");
                    persistAnchorAndRespawn(selected, arcReg, mig);
                    GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
                } else {
                    promptChat(viewer, character.getId(), selected.getAnchorId(), PromptType.VISIBILITY_RULE,
                            "Type visibility rule (e.g. &#FFFFFFstep_done:a1_s2_corvus_briefing&#0CBF93), &#FFFFFFclear&#0CBF93, or &#EF4444cancel&#0CBF93:");
                }
            });

            // 31: Bound District Warp
            String zoneId = character.getBoundWarpAlias() != null ? character.getBoundWarpAlias()
                    : (character.getZoneId() != null ? character.getZoneId() : "sanctuary");
            NpcZone zone = zoneManager.getZone(zoneId);
            inventory.setItem(31, GemShopGuiFrame.createSimpleItem(
                    Material.COMPASS,
                    "&#38BDF8&lBound District Warp",
                    List.of(" ", "&7┃ Assigned Zone: &#FFFFFF" + (zone != null ? zone.getDisplayName() : zoneId),
                            "&7┃ Shortcut: &#FBBF24/warp " + (zone != null ? zone.getId() : zoneId),
                            " ",
                            "&#0CBF93» Left-Click: Select Warp in Menu",
                            "&#38BDF8» Right-Click: Fast Travel to Warp"),
                    false
            ));
            actions.put(31, click -> {
                if (click.isRightClick()) {
                    viewer.closeInventory();
                    zoneManager.warpPlayer(viewer, zone != null ? zone.getId() : zoneId);
                } else if (warpMenuGUI != null) {
                    warpMenuGUI.openForBinding(viewer, character.getId(), null);
                }
            });

            // 32: Sync Engine/Scale/Model Across All Character Anchors
            inventory.setItem(32, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.HUB_CUBE,
                    "&#0CBF93&lSync Character Anchors",
                    List.of(" ", "&7┃ Left-Click: Respawn all " + anchors.size() + " anchors now",
                            "&7┃ Shift+Left: Copy Engine/Model/Scale/Anim",
                            "  &7from selected anchor to ALL anchors"),
                    false
            ));
            actions.put(32, click -> {
                if (click == ClickType.SHIFT_LEFT && selected != null && arcReg != null) {
                    for (NpcAnchorSpec other : anchors) {
                        other.setEngineMode(selected.getEngineMode());
                        other.setModelId(selected.getModelId());
                        other.setIdleAnimation(selected.getIdleAnimation());
                        other.setInteractAnimation(selected.getInteractAnimation());
                        other.setScale(selected.getScale());
                        other.setLookAtPlayer(selected.isLookAtPlayer());
                        arcReg.saveAnchorLocation(other);
                    }
                    character.setEngineType(selected.getEngineMode().isModelEngine() ? "MODEL_ENGINE" : "PLAYER");
                    character.setModelId(selected.getModelId());
                    arcReg.saveCharacterMeta(character);
                }
                int count = respawnAllCharacterAnchors(character, arcReg, mig);
                DCMessage.sendGeneral(viewer, "Respawned &#FFFFFF" + count + " &#0CBF93PhoenixNPC projection(s).");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            // Right Sidebar (17, 26, 35, 44)
            inventory.setItem(17, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.CAT_LOWERCITY,
                    "&#0CBF93Place Primary Here",
                    List.of(" ", "&7Places or moves " + character.getId() + "_default", "&7to your current coordinates."),
                    false
            ));
            actions.put(17, click -> {
                NpcAnchorSpec def = character.getAnchor("default");
                if (def == null && !anchors.isEmpty()) def = anchors.get(0);
                if (def != null) {
                    moveAnchorToPlayer(viewer, def, arcReg, mig);
                    this.selectedAnchorId = def.getAnchorId();
                } else if (arcReg != null) {
                    Location here = viewer.getLocation().clone();
                    NpcAnchorSpec primary = new NpcAnchorSpec(
                            character.getId() + "_default", character.getId(), "default",
                            character.getDistrict() != null ? character.getDistrict().getId() : "sanctuary",
                            here.getWorld() != null ? here.getWorld().getName() : "spawn_main",
                            here.getX(), here.getY(), here.getZ(), here.getYaw(), here.getPitch()
                    );
                    persistAnchorAndRespawn(primary, arcReg, mig);
                    this.selectedAnchorId = primary.getAnchorId();
                }
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            inventory.setItem(26, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PITY_ALL_TRACKS,
                    "&#C084FCCycle Engine Mode",
                    List.of(" ", "&7Cycles selected anchor between", "&fPLAYER / MODEL_ENGINE_DYNAMIC / BAKED"),
                    false
            ));
            actions.put(26, click -> {
                if (selected == null) return;
                NpcEngineMode[] vals = NpcEngineMode.values();
                NpcEngineMode next = vals[(selected.getEngineMode().ordinal() + 1) % vals.length];
                selected.setEngineMode(next);
                character.setEngineType(next.isModelEngine() ? "MODEL_ENGINE" : "PLAYER");
                persistAnchorAndRespawn(selected, arcReg, mig);
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            inventory.setItem(35, GemShopGuiFrame.createSimpleItem(
                    Material.WRITABLE_BOOK,
                    "&#FBBF24Edit Story Steps",
                    List.of(" ", "&7Opens Storyline Steps & Rewards", "&7for " + character.getShortName() + " (" + steps.size() + " steps)."),
                    false
            ));
            actions.put(35, click -> {
                if (stageEditorGUI != null) stageEditorGUI.open(viewer, character.getId());
            });

            inventory.setItem(44, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.FILTER_SORT,
                    "&#38BDF8Reload Cast & Arcs",
                    List.of(" ", "&7Hot-reloads cast/*.yml, anchors.yml,", "&7arcs/*.yml and refreshes this NPC."),
                    false
            ));
            actions.put(44, click -> {
                if (arcReg != null) arcReg.reload();
                dc.dcessentials.modules.items.util.FontImageUtil.clearCache();
                respawnAllCharacterAnchors(character, arcReg, mig);
                DCMessage.sendGeneral(viewer, "Reloaded modular NPC YAML definitions.");
                GemShopGuiFrame.refreshInPlace(viewer, this, this::render);
            });

            // Bottom Rail Controls
            inventory.setItem(46, GemShopGuiFrame.createHead(
                    GuiHeadCatalog.PREV_PAGE,
                    "&#38BDF8◀ Back to NPC Studio",
                    List.of(" ", "&7Returns to the District Placement Studio."),
                    false
            ));
            actions.put(46, click -> {
                var studio = plugin != null ? plugin.getNpcPlacementStudioGUI() : null;
                if (studio != null) {
                    studio.openDistrictForCharacter(viewer, character.getId());
                } else {
                    viewer.closeInventory();
                }
            });

            inventory.setItem(52, GemShopGuiFrame.createSimpleItem(Material.BARRIER, "&#EF4444✖ Close Editor", List.of(), false));
            actions.put(52, click -> viewer.closeInventory());
        }

        private NpcAnchorSpec resolveSelectedAnchor(List<NpcAnchorSpec> anchors) {
            if (anchors.isEmpty()) return null;
            if (selectedAnchorId != null) {
                for (NpcAnchorSpec a : anchors) {
                    if (a.getAnchorId().equalsIgnoreCase(selectedAnchorId)) return a;
                }
            }
            selectedAnchorId = anchors.get(0).getAnchorId();
            return anchors.get(0);
        }
    }

    private void moveAnchorToPlayer(Player viewer, NpcAnchorSpec spec, StoryArcRegistry arcReg, CitizensMigrationService mig) {
        Location here = viewer.getLocation().clone();
        spec.setWorldName(here.getWorld() != null ? here.getWorld().getName() : spec.getWorldName());
        spec.setX(here.getX());
        spec.setY(here.getY());
        spec.setZ(here.getZ());
        spec.setYaw(here.getYaw());
        spec.setPitch(here.getPitch());
        persistAnchorAndRespawn(spec, arcReg, mig);
        viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.35f);
        DCMessage.sendGeneral(viewer, "Moved &#FFFFFF" + spec.getAnchorId() + " &#0CBF93to ("
                + here.getBlockX() + ", " + here.getBlockY() + ", " + here.getBlockZ()
                + ", yaw " + String.format("%.1f°", here.getYaw()) + ").");
    }

    private void persistAnchorAndRespawn(NpcAnchorSpec spec, StoryArcRegistry arcReg, CitizensMigrationService mig) {
        if (arcReg != null) {
            arcReg.saveAnchorLocation(spec);
        }
        if (mig != null) {
            mig.spawnAnchorAllDimensions(spec);
        }
        var backend = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getPhoenixNpcBackend() : null;
        if (backend != null) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                backend.syncPlayerView(online);
            }
        }
    }

    private int respawnAllCharacterAnchors(NpcCharacter ch, StoryArcRegistry arcReg, CitizensMigrationService mig) {
        if (ch == null || arcReg == null || mig == null) return 0;
        int n = 0;
        for (NpcAnchorSpec spec : arcReg.getAnchorsForCharacter(ch.getId())) {
            if (mig.spawnAnchorAllDimensions(spec)) n++;
        }
        var backend = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getPhoenixNpcBackend() : null;
        if (backend != null) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                backend.syncPlayerView(online);
            }
        }
        return n;
    }

    private void teleportToAnchor(Player viewer, NpcAnchorSpec spec) {
        viewer.closeInventory();
        Location loc = spec != null ? spec.toLocation() : null;
        if (loc != null && loc.getWorld() != null) {
            viewer.teleport(loc);
            DCMessage.sendWarp(viewer, "Teleported to &#FFFFFF" + spec.getAnchorId() + "&#BAE6FD.");
        } else {
            DCMessage.sendError(viewer, "Anchor has no loaded world location.");
        }
    }

    private void printStepsDossier(Player player, NpcCharacter ch, List<StoryStep> steps) {
        player.closeInventory();
        player.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
        DCMessage.sendInfo(player, "Storyline Steps for &#FFFFFF" + ch.getFullName() + " &#BAE6FD(" + steps.size() + "):");
        for (StoryStep st : steps) {
            player.sendMessage(ColorUtil.colorize("  &#FBBF24" + st.getStepId() + " &8[&#FFFFFF" + st.getTitle() + "&8]"
                    + " &7@ &#38BDF8" + st.getNpcAnchorId() + " &8-> &#C084FC" + st.getPostAction().name()));
            if (!st.getObjective().isBlank()) {
                player.sendMessage(ColorUtil.colorize("    &7Obj: &#CBD5E1" + st.getObjective()));
            }
        }
        player.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.9f, 1.2f);
    }

    private void promptChat(Player player, String charId, String anchorId, PromptType type, String promptMsg) {
        player.closeInventory();
        chatPrompts.put(player.getUniqueId(), new ChatPrompt(charId, anchorId, type));
        DCMessage.sendGeneral(player, promptMsg);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (!(event.getInventory().getHolder() instanceof EditorHolder holder)) return;
        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= 54) return;
        Consumer<ClickType> action = holder.actions.get(event.getRawSlot());
        if (action != null) {
            action.accept(event.getClick());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChatPrompt(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        ChatPrompt prompt = chatPrompts.remove(player.getUniqueId());
        if (prompt == null) return;
        event.setCancelled(true);
        String msg = event.getMessage().trim();
        DCCosmetics plugin = DCCosmetics.getInstance();
        if (plugin == null) return;

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (msg.equalsIgnoreCase("cancel") || msg.isEmpty()) {
                DCMessage.sendWarning(player, "Edit cancelled.");
                open(player, prompt.charId(), prompt.anchorId());
                return;
            }
            StoryArcRegistry arcReg = plugin.getStoryArcRegistry();
            CitizensMigrationService mig = plugin.getCitizensMigrationService();
            NpcCharacter ch = resolveCharacter(prompt.charId());
            if (arcReg == null || ch == null) return;

            if (prompt.type() == PromptType.NEW_ANCHOR_KEY) {
                NpcAnchorSpec created = arcReg.createStageAnchor(ch, msg, player.getLocation().clone());
                if (created != null) {
                    if (mig != null) mig.spawnAnchorAllDimensions(created);
                    DCMessage.sendGeneral(player, "Created stage anchor &#FFFFFF" + created.getAnchorId() + "&#0CBF93!");
                    open(player, prompt.charId(), created.getAnchorId());
                } else {
                    DCMessage.sendError(player, "Invalid or duplicate anchor key: &#FFFFFF" + msg);
                    open(player, prompt.charId(), prompt.anchorId());
                }
                return;
            }

            NpcAnchorSpec spec = prompt.anchorId() != null ? arcReg.getAnchor(prompt.anchorId()) : null;
            if (spec == null) {
                open(player, prompt.charId(), prompt.anchorId());
                return;
            }

            switch (prompt.type()) {
                case VISIBILITY_RULE -> {
                    spec.setVisibilityRule(msg.equalsIgnoreCase("clear") || msg.equalsIgnoreCase("none") ? "" : msg);
                    DCMessage.sendGeneral(player, "Updated visibility_rule for &#FFFFFF" + spec.getAnchorId() + "&#0CBF93.");
                }
                case IDLE_ANIMATION -> {
                    spec.setIdleAnimation(msg);
                    DCMessage.sendGeneral(player, "Set idle_animation -> &#FFFFFF" + msg);
                }
                case INTERACT_ANIMATION -> {
                    spec.setInteractAnimation(msg.equalsIgnoreCase("clear") || msg.equalsIgnoreCase("none") ? null : msg);
                    DCMessage.sendGeneral(player, "Updated interact_animation -> &#FFFFFF" + msg);
                }
                default -> {}
            }
            persistAnchorAndRespawn(spec, arcReg, mig);
            open(player, prompt.charId(), spec.getAnchorId());
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        chatPrompts.remove(event.getPlayer().getUniqueId());
    }
}
