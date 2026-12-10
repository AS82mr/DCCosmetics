package dc.dcessentials.modules.npc.command;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.MemoryShardService;
import dc.dcessentials.modules.npc.NpcCanonManager;
import dc.dcessentials.modules.npc.NpcDialogueEngine;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.NpcZoneManager;
import dc.dcessentials.modules.npc.StoryArcRegistry;
import dc.dcessentials.modules.npc.gui.NpcTrackerGUI;
import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcZone;
import dc.dcessentials.modules.npc.scene.SceneManager;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Universal command handler for Dragoncote Multiverse NPCs, Canon Auto-Setup,
 * District Warping, Admin Diagnostics, Setup Wand, Scenes, and Lore Progression.
 */
public class DCNpcCommand implements CommandExecutor, TabCompleter {

    private final NpcRegistry registry;
    private final NpcZoneManager zoneManager;
    private final NpcCanonManager canonManager;
    private final NpcDialogueEngine dialogueEngine;
    private final NpcTrackerGUI trackerGUI;
    private final SceneManager sceneManager;
    private final dc.dcessentials.modules.npc.gui.NpcEditorGUI npcEditorGUI;
    private dc.dcessentials.modules.npc.gui.NpcStageEditorGUI stageEditorGUI;
    private dc.dcessentials.modules.npc.gui.WarpMenuGUI warpMenuGUI;

    public DCNpcCommand(NpcRegistry registry, NpcZoneManager zoneManager,
                        NpcCanonManager canonManager, NpcDialogueEngine dialogueEngine,
                        NpcTrackerGUI trackerGUI, SceneManager sceneManager,
                        dc.dcessentials.modules.npc.gui.NpcEditorGUI npcEditorGUI) {
        this.registry = registry;
        this.zoneManager = zoneManager;
        this.canonManager = canonManager;
        this.dialogueEngine = dialogueEngine;
        this.trackerGUI = trackerGUI;
        this.sceneManager = sceneManager;
        this.npcEditorGUI = npcEditorGUI;
    }

    public void setGuis(dc.dcessentials.modules.npc.gui.NpcStageEditorGUI stageEditorGUI,
                        dc.dcessentials.modules.npc.gui.WarpMenuGUI warpMenuGUI) {
        this.stageEditorGUI = stageEditorGUI;
        this.warpMenuGUI = warpMenuGUI;
    }

    private boolean hasAdminPerm(CommandSender sender) {
        return sender.hasPermission("dccosmetics.admin") ||
               sender.hasPermission("dragoncote.admin") ||
               sender.hasPermission("dcessentials.admin") ||
               sender.isOp();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player pMain) {
                var studio = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getNpcPlacementStudioGUI() : null;
                if (studio != null) {
                    studio.open(pMain);
                } else if (warpMenuGUI != null) {
                    warpMenuGUI.open(pMain);
                }
            } else {
                DCMessage.sendHelp(sender, "Commands: &#FFFFFFsetup, migrate, clean, status, scene, deco, path, tp, loc, track, warp, talk, claim, stage, reset, skin, memory, puzzle, reload");
            }
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "help":
                sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                DCMessage.sendGeneral(sender, "Dragoncote Multiverse NPC System");
                sender.sendMessage(ColorUtil.colorize("  &#FBBF24Player Commands:"));
                sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc talk <id> &7- Interact with NPC dialogue"));
                sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc claim <id> &7- Claim completed mission rewards"));
                sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc track [next|<id>] &7- Lock HUD waypoint to objective"));
                sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc waypoint clear &7- Clear active HUD waypoint"));
                sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc warp <district> &7- Fast travel via transit network"));
                sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc timeline &7- View storyline campaign timeline"));
                sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc puzzle [status|skip] &7- Check Corvus Memory Shards"));
                if (hasAdminPerm(sender)) {
                    sender.sendMessage(ColorUtil.colorize("  &#FBBF24Admin Commands:"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc setup [district] &7- Open District Placement Studio (or /dcnpc)"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc edit <id> &7- Open Full Character, Anchor, Model & Stage Editor"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc migrate [preview|execute] &7- Migrate Citizens storyline NPCs"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc clean &7- Sweep legacy storyline/deco Citizens & orphans"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc list [world] &7- Audit placed anchors across worlds"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc tp <id> &7| &#FFFFFF/dcnpc loc <id> &7- Jump to or place anchor"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc refresh &7- Resync anchors, skins, holograms & views"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc skin <id> [local|url] &7- Reload character skin & rig"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc reset <player> &7- Reset player story progress to Act I"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc deco|scene|path|venue &7- Manage decorations, scenes & venues"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc memory|puzzle &7- Grant shards or trigger Memory Rifts"));
                    sender.sendMessage(ColorUtil.colorize("  &8• &#FFFFFF/dcnpc reload &7- Reload configs, anchors, arcs & caches"));
                }
                sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                return true;

            case "list":
            case "status":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                String filterWorld = (args.length > 1) ? args[1].toLowerCase(Locale.ROOT) : null;
                StoryArcRegistry arcRegStatus = DCCosmetics.getInstance().getStoryArcRegistry();
                var phoenixStatus = DCCosmetics.getInstance().getPhoenixNpcBackend();
                sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                DCMessage.sendGeneral(sender, "Storyline & District Anchor Audit" + (filterWorld != null ? " &8(World: &#FFFFFF" + filterWorld + "&8)" : ""));
                if (arcRegStatus == null || phoenixStatus == null) {
                    DCMessage.sendWarning(sender, "Story Arc Registry or NPC backend is not initialized.");
                    sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                    return true;
                }
                Map<String, List<NpcAnchorSpec>> anchorsByWorld = new LinkedHashMap<>();
                Set<String> placedChars = new HashSet<>();
                for (NpcAnchorSpec spec : arcRegStatus.getAllAnchors()) {
                    String wName = spec.getWorldName() != null ? spec.getWorldName() : "unknown";
                    if (filterWorld != null && !wName.toLowerCase(Locale.ROOT).contains(filterWorld)) continue;
                    if (phoenixStatus.hasAnchor(spec.getAnchorId())) {
                        anchorsByWorld.computeIfAbsent(wName, k -> new ArrayList<>()).add(spec);
                        placedChars.add(spec.getCharacterId().toLowerCase(Locale.ROOT));
                    }
                }
                int liveAnchors = 0;
                for (Map.Entry<String, List<NpcAnchorSpec>> entry : anchorsByWorld.entrySet()) {
                    List<NpcAnchorSpec> list = entry.getValue();
                    liveAnchors += list.size();
                    sender.sendMessage(ColorUtil.colorize("  &#0CBF93▶ World: &#FFFFFF" + entry.getKey() + " &7(&#0CBF93" + list.size() + " Anchors&7)"));
                    for (NpcAnchorSpec a : list) {
                        NpcCharacter ch = arcRegStatus.getCharacter(a.getCharacterId());
                        String charName = ch != null ? ch.getShortName() : a.getCharacterId();
                        String modeTag = a.getEngineMode().isModelEngine()
                                ? "&#F59E0BMEG(" + a.getModelId() + ")"
                                : "&#38BDF8Player";
                        sender.sendMessage(ColorUtil.colorize("    &8• &#FFFFFF" + a.getAnchorId() + " &8(" + charName + ") &7at &#FFFFFF("
                                + (int) a.getX() + ", " + (int) a.getY() + ", " + (int) a.getZ() + ") &7[" + modeTag + "&7]"));
                    }
                }
                List<String> unplaced = new ArrayList<>();
                for (NpcCharacter c : arcRegStatus.getAllCharacters()) {
                    boolean anyPlaced = false;
                    for (NpcAnchorSpec a : arcRegStatus.getAnchorsForCharacter(c.getId())) {
                        if (phoenixStatus.hasAnchor(a.getAnchorId())) { anyPlaced = true; break; }
                    }
                    if (!anyPlaced && !placedChars.contains(c.getId().toLowerCase(Locale.ROOT))) {
                        unplaced.add(c.getId());
                    }
                }
                sender.sendMessage(ColorUtil.colorize("  &7Active Anchors: &#0CBF93" + liveAnchors + " &7| Worlds: &#38BDF8" + anchorsByWorld.size()));
                if (!unplaced.isEmpty()) {
                    DCMessage.sendWarning(sender, "Unplaced Characters (" + unplaced.size() + "): &#FFFFFF" + String.join(", ", unplaced));
                } else {
                    DCMessage.sendGeneral(sender, "All " + arcRegStatus.getAllCharacters().size() + " canonical characters have active placed anchors.");
                }
                sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                return true;

            // ==============================================================
            // PLACEMENT STUDIO, MIGRATION & INTERACTION ROUTING
            // ==============================================================
            case "setup":
            case "studio":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                if (!(sender instanceof Player pStudio)) {
                    DCMessage.sendError(sender, "Only in-game admins can open the NPC Placement Studio.");
                    return true;
                }
                var studio = DCCosmetics.getInstance().getNpcPlacementStudioGUI();
                if (studio == null) {
                    DCMessage.sendError(sender, "NPC Placement Studio is not initialized.");
                    return true;
                }
                if (args.length > 1) {
                    dc.dcessentials.modules.npc.model.StoryDistrict d =
                            dc.dcessentials.modules.npc.model.StoryDistrict.fromZoneOrId(args[1]);
                    studio.open(pStudio, d, null, 0);
                } else {
                    studio.open(pStudio);
                }
                return true;

            case "migrate":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                var mig = DCCosmetics.getInstance().getCitizensMigrationService();
                if (mig == null) {
                    DCMessage.sendError(sender, "Citizens Migration Service is unavailable.");
                    return true;
                }
                boolean dryRun = args.length <= 1
                        || (!args[1].equalsIgnoreCase("execute")
                        && !args[1].equalsIgnoreCase("apply")
                        && !args[1].equalsIgnoreCase("confirm"));
                mig.runMigration(sender, dryRun);
                return true;

            case "choose":
                if (!(sender instanceof Player pChoice)) return true;
                if (args.length < 3) return true;
                if (DCCosmetics.getInstance().getStoryDialogueRouter() != null) {
                    DCCosmetics.getInstance().getStoryDialogueRouter().handleChoice(pChoice, args[1], args[2]);
                }
                return true;

            case "continue":
                if (!(sender instanceof Player pCont)) return true;
                if (args.length < 2) return true;
                if (DCCosmetics.getInstance().getStoryDialogueRouter() != null) {
                    DCCosmetics.getInstance().getStoryDialogueRouter().handleContinue(pCont, args[1]);
                }
                return true;

            case "clean":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                if (DCCosmetics.getInstance().getCitizensMigrationService() == null) {
                    DCMessage.sendError(sender, "Migration & cleanup service is unavailable.");
                    return true;
                }
                DCCosmetics.getInstance().getCitizensMigrationService().runLegacyCleanup(sender);
                return true;

            case "purge":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                String purgeMode = (args.length > 1) ? args[1].toLowerCase() : "all";
                if (purgeMode.equals("scenes")) {
                    if (sender instanceof Player) {
                        sceneManager.purgeScenes((Player) sender, "all");
                    } else {
                        DCMessage.sendError(sender, "Only players in-world can purge nearby scenes.");
                    }
                } else if (purgeMode.equals("cliff")) {
                    canonManager.purgeCliffAndMisplacedNpcs(sender);
                } else {
                    canonManager.purge(sender, purgeMode);
                }
                return true;

            case "refresh":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                dc.dcessentials.modules.items.util.FontImageUtil.clearCache();
                int syncedAnchors = 0;
                StoryArcRegistry arcRegRef = DCCosmetics.getInstance().getStoryArcRegistry();
                var migRef = DCCosmetics.getInstance().getCitizensMigrationService();
                if (arcRegRef != null && migRef != null) {
                    for (NpcAnchorSpec a : arcRegRef.getAllAnchors()) {
                        if (migRef.spawnAnchorAllDimensions(a)) syncedAnchors++;
                    }
                }
                if (DCCosmetics.getInstance().getDecorationManager() != null) {
                    DCCosmetics.getInstance().getDecorationManager().syncAllDecorations();
                }
                if (DCCosmetics.getInstance().getPhoenixNpcBackend() != null) {
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        DCCosmetics.getInstance().getPhoenixNpcBackend().syncPlayerView(online);
                    }
                }
                DCMessage.sendGeneral(sender, "Refreshed &#FFFFFF" + syncedAnchors + " &#0CBF93anchors, decorations & player views.");
                return true;

            // ==============================================================
            // SCENES & WORKSTATIONS (MODEL ENGINE & MYTHICMOBS)
            // ==============================================================
            case "scene":
            case "scenes":
                if (!(sender instanceof Player)) {
                    DCMessage.sendError(sender, "Only players can manage scenes.");
                    return true;
                }
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                Player pScene = (Player) sender;
                if (args.length < 2) {
                    DCMessage.sendHelp(pScene, "Scene Actions: forge, market, tool, spawn <mobId>, purge [category]");
                    return true;
                }
                String sceneSub = args[1].toLowerCase();
                switch (sceneSub) {
                    case "forge":
                    case "blacksmith":
                        sceneManager.deployForgeScenes(pScene);
                        return true;
                    case "market":
                    case "bazaar":
                        sceneManager.deployMarketScenes(pScene);
                        return true;
                    case "pigeon":
                    case "pigeons":
                        sceneManager.deployPigeons(pScene);
                        return true;
                    case "crow":
                    case "crows":
                        sceneManager.deployCrows(pScene);
                        return true;
                    case "fisherman":
                    case "fishermen":
                    case "docks":
                        sceneManager.deployFishermen(pScene);
                        return true;
                    case "spawner":
                    case "menu":
                        Bukkit.dispatchCommand(pScene, "dm open scenes_spawner " + pScene.getName());
                        return true;
                    case "env":
                    case "environment":
                        Bukkit.dispatchCommand(pScene, "dm open scenes_environment " + pScene.getName());
                        return true;
                    case "auto":
                    case "ambient":
                        String w = pScene.getWorld().getName().toLowerCase();
                        if (w.contains("bw") || w.contains("void") || w.contains("drain")) {
                            sceneManager.deployCrows(pScene);
                        } else {
                            sceneManager.deployPigeons(pScene);
                        }
                        return true;
                    case "tool":
                        sceneManager.giveScenesTool(pScene);
                        return true;
                    case "spawn":
                        if (args.length < 3) {
                            DCMessage.sendHelp(pScene, "Usage: /" + label + " scene spawn <modelId> [customTagName]");
                            return true;
                        }
                        String customTag = null;
                        if (args.length > 3) {
                            StringBuilder sb = new StringBuilder();
                            for (int i = 3; i < args.length; i++) {
                                if (sb.length() > 0) sb.append(" ");
                                sb.append(args[i]);
                            }
                            customTag = sb.toString();
                        }
                        sceneManager.spawnSceneModel(args[2].toLowerCase(), pScene.getLocation(), pScene, customTag);
                        return true;
                    case "purge":
                    case "clear":
                        String pCat = (args.length > 2) ? args[2] : "all";
                        sceneManager.purgeScenes(pScene, pCat);
                        return true;
                    default:
                        DCMessage.sendError(pScene, "Unknown scene action: " + sceneSub + ". Available: forge, market, pigeons, crows, fishermen, spawner, env, auto, tool, spawn, purge");
                        return true;
                }

            // ==============================================================
            // LOCATION & TELEPORTATION
            // ==============================================================
            case "tp":
            case "goto":
                if (!(sender instanceof Player pTp)) {
                    DCMessage.sendError(sender, "Only players can teleport to NPCs.");
                    return true;
                }
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/" + label + " tp <characterId>");
                    return true;
                }
                String tpId = args[1].toLowerCase(Locale.ROOT);
                StoryArcRegistry arcTp = DCCosmetics.getInstance().getStoryArcRegistry();
                NpcCharacter tpChar = arcTp != null ? arcTp.getCharacter(tpId) : null;
                NpcAnchorSpec tpPrimary = tpChar != null ? tpChar.getPrimaryAnchor() : null;
                Location tpLoc = tpPrimary != null ? tpPrimary.toLocation() : null;
                if (tpLoc == null && DCCosmetics.getInstance().getPhoenixNpcBackend() != null) {
                    tpLoc = DCCosmetics.getInstance().getPhoenixNpcBackend().getAnchorLocation(tpId + "_default");
                }
                if (tpLoc != null && tpLoc.getWorld() != null) {
                    pTp.teleport(tpLoc);
                    DCMessage.sendWarp(pTp, "Teleported to &#FFFFFF" + (tpChar != null ? tpChar.getShortName() : tpId) + "&#BAE6FD.");
                } else {
                    canonManager.teleportToNpc(pTp, tpId);
                }
                return true;

            case "loc":
            case "setloc":
                if (!(sender instanceof Player pLoc)) {
                    DCMessage.sendError(sender, "Only players can set NPC locations.");
                    return true;
                }
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/" + label + " loc <characterId>");
                    return true;
                }
                String locCharId = args[1].toLowerCase(Locale.ROOT);
                StoryArcRegistry arcLoc = DCCosmetics.getInstance().getStoryArcRegistry();
                NpcCharacter targetChar = arcLoc != null ? arcLoc.getCharacter(locCharId) : null;
                if (targetChar == null) targetChar = registry.getCharacter(locCharId);
                if (targetChar == null) {
                    DCMessage.sendError(sender, "Unknown character ID: &#FFFFFF" + locCharId);
                    return true;
                }
                Location here = pLoc.getLocation().clone();
                String wName = here.getWorld() != null ? here.getWorld().getName() : "spawn_main";
                String districtId = targetChar.getDistrict() != null ? targetChar.getDistrict().getId() : "sanctuary";
                NpcAnchorSpec prevSpec = targetChar.getPrimaryAnchor();
                String anchorId = prevSpec != null ? prevSpec.getAnchorId() : (targetChar.getId() + "_default");
                NpcAnchorSpec newSpec = new NpcAnchorSpec(
                        anchorId, targetChar.getId(), prevSpec != null ? prevSpec.getAnchorKey() : "default",
                        districtId, wName, here.getX(), here.getY(), here.getZ(), here.getYaw(), here.getPitch()
                );
                if (prevSpec != null) {
                    newSpec.setEngineMode(prevSpec.getEngineMode());
                    newSpec.setModelId(prevSpec.getModelId());
                    newSpec.setIdleAnimation(prevSpec.getIdleAnimation());
                    newSpec.setInteractAnimation(prevSpec.getInteractAnimation());
                    newSpec.setPose(prevSpec.getPose());
                    newSpec.setScale(prevSpec.getScale());
                    newSpec.setLookAtPlayer(prevSpec.isLookAtPlayer());
                    newSpec.setVisibilityRule(prevSpec.getVisibilityRule());
                }
                newSpec.setReplicateSpawnDimensions(wName.toLowerCase(Locale.ROOT).contains("main") || wName.equalsIgnoreCase("spawn_main"));
                newSpec.setSituationGuide(targetChar.getSituationNote());
                if (arcLoc != null) {
                    arcLoc.saveAnchorLocation(newSpec);
                }
                if (DCCosmetics.getInstance().getCitizensMigrationService() != null) {
                    DCCosmetics.getInstance().getCitizensMigrationService().spawnAnchorAllDimensions(newSpec);
                }
                DCMessage.sendGeneral(sender, "Saved & synced anchor for &#FFFFFF" + targetChar.getShortName()
                        + " &#0CBF93at your location (" + here.getBlockX() + ", " + here.getBlockY() + ", " + here.getBlockZ() + ").");
                return true;

            case "editor":
            case "edit":
                if (!(sender instanceof Player pEd)) {
                    DCMessage.sendError(sender, "Only players can open the NPC editor.");
                    return true;
                }
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                if (args.length > 1) {
                    npcEditorGUI.open(pEd, args[1].toLowerCase(Locale.ROOT));
                } else {
                    var edStudio = DCCosmetics.getInstance().getNpcPlacementStudioGUI();
                    if (edStudio != null) {
                        edStudio.open(pEd);
                    } else {
                        npcEditorGUI.open(pEd, "corvus");
                    }
                }
                return true;

            case "warp":
                if (!(sender instanceof Player)) {
                    DCMessage.sendError(sender, "Only players can warp.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/" + label + " warp <zoneId>");
                    return true;
                }
                boolean success = zoneManager.warpPlayer((Player) sender, args[1].toLowerCase());
                if (!success) {
                    DCMessage.sendError(sender, "District &#FFFFFF" + args[1] + " &#FCA5A5has no configured warp anchor.");
                }
                return true;

            // ==============================================================
            // WAYPOINT & NAVIGATION
            // ==============================================================
            case "waypoint":
            case "track":
                if (!(sender instanceof Player)) {
                    DCMessage.sendError(sender, "Only players can track waypoints.");
                    return true;
                }
                Player pTrack = (Player) sender;
                var router = DCCosmetics.getInstance().getStoryDialogueRouter();
                if (args.length >= 2 && (args[1].equalsIgnoreCase("clear") || args[1].equalsIgnoreCase("off") || args[1].equalsIgnoreCase("none"))) {
                    DCCosmetics.getInstance().getWaypointManager().clearWaypoint(pTrack);
                    DCMessage.sendInfo(sender, "Cleared active HUD Waypoint.");
                    return true;
                }
                if (args.length < 2 || args[1].equalsIgnoreCase("next")) {
                    if (router != null && router.trackActiveObjective(pTrack)) {
                        return true;
                    }
                    int currentIdx = dialogueEngine.getPlayerTimelineIndex(pTrack);
                    List<String> timeline = registry.getTimelineOrder();
                    if (currentIdx > timeline.size()) {
                        DCMessage.sendGeneral(sender, "You have completed all storyline quest chapters.");
                        return true;
                    }
                    String node = timeline.get(currentIdx - 1);
                    String targetId = node.split(":")[0];
                    dialogueEngine.trackNpcWaypoint(pTrack, targetId);
                    return true;
                }
                if (router != null && router.trackTarget(pTrack, args[1].toLowerCase())) {
                    return true;
                }
                dialogueEngine.trackNpcWaypoint(pTrack, args[1].toLowerCase());
                return true;

            // ==============================================================
            // INTERACTION & PROGRESSION
            // ==============================================================
            case "talk":
                if (!(sender instanceof Player pTalk)) {
                    DCMessage.sendError(sender, "Only players can talk to NPCs.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/" + label + " talk <characterId>");
                    return true;
                }
                String talkId = args[1].toLowerCase(Locale.ROOT);
                var talkRouter = DCCosmetics.getInstance().getStoryDialogueRouter();
                if (talkRouter != null) {
                    talkRouter.onAnchorInteract(pTalk, talkId + "_default", false);
                } else {
                    dialogueEngine.interact(pTalk, talkId);
                }
                return true;

            case "claim":
                if (!(sender instanceof Player pClaim)) {
                    DCMessage.sendError(sender, "Only players can claim mission rewards.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/" + label + " claim <characterId>");
                    return true;
                }
                String cId = args[1].toLowerCase(Locale.ROOT);
                var claimRouter = DCCosmetics.getInstance().getStoryDialogueRouter();
                if (claimRouter != null) {
                    claimRouter.onAnchorInteract(pClaim, cId + "_default", false);
                    return true;
                }
                int stg = 1;
                if (args.length > 2) {
                    try { stg = Integer.parseInt(args[2]); } catch (NumberFormatException ignored) {}
                }
                dialogueEngine.claimRewards(pClaim, cId, stg);
                return true;

            case "stage":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: /" + label + " stage <player> [characterId] [stageNumber]");
                    return true;
                }
                Player targetPlayer = Bukkit.getPlayer(args[1]);
                if (targetPlayer == null) {
                    DCMessage.sendError(sender, "Player not found: " + args[1]);
                    return true;
                }
                if (args.length == 2) {
                    int pIdx = dialogueEngine.getPlayerTimelineIndex(targetPlayer);
                    DCMessage.sendQuest(sender, targetPlayer.getName() + " Timeline Chapter: &#FBBF24#" + pIdx);
                    return true;
                }
                if (args.length >= 4) {
                    String sCharId = args[2].toLowerCase(Locale.ROOT);
                    int sNum = 1;
                    try { sNum = Integer.parseInt(args[3]); } catch (NumberFormatException ignored) {}
                    dialogueEngine.markStageCompleted(targetPlayer, sCharId, sNum);
                    DCMessage.sendQuest(sender, "Marked Stage #" + sNum + " for " + sCharId + " as completed for " + targetPlayer.getName() + ".");
                    return true;
                }
                return true;

            case "skin":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: /" + label + " skin <charOrDecoId> [file|url|playerName] [citizens|model|all]");
                    return true;
                }
                String targetSkinKey = args[1].toLowerCase(Locale.ROOT);
                StoryArcRegistry skinArcReg = DCCosmetics.getInstance().getStoryArcRegistry();
                NpcCharacter sChar = skinArcReg != null ? skinArcReg.getCharacter(targetSkinKey) : null;
                if (sChar == null) sChar = registry.getCharacter(targetSkinKey);
                final StoryArcRegistry finalSkinArc = skinArcReg;
                final NpcCharacter finalSChar = sChar;
                dc.dcessentials.modules.npc.model.DecorationNpc sDeco = (sChar == null && DCCosmetics.getInstance().getDecorationManager() != null)
                        ? DCCosmetics.getInstance().getDecorationManager().getDecoration(targetSkinKey)
                        : null;
                if (sChar == null && sDeco == null) {
                    DCMessage.sendError(sender, "Character or Decoration NPC '" + targetSkinKey + "' not found.");
                    return true;
                }

                String skinDirId = (sChar != null) ? sChar.getId() : sDeco.getSkinId();
                dc.dcessentials.modules.npc.model.NpcBehaviorProfile targetProfile = (sChar != null)
                        ? sChar.getBehaviorProfile()
                        : sDeco.getProfile();
                String targetFallback = (sChar != null) ? sChar.getSkin() : sDeco.getFallbackSkinName();
                String targetDisplay = (sChar != null) ? sChar.getShortName() : sDeco.getId();

                String skinSource = (args.length > 2) ? args[2] : "file";
                String bakeScope = (args.length > 3) ? args[3].toLowerCase() : "all"; // citizens, model, all
                boolean bakeCitizens = !bakeScope.equals("model");
                boolean bakeModel = bakeScope.equals("model") || bakeScope.equals("all");

                DCMessage.sendInfo(sender, "Processing skin for " + targetDisplay + " (source: " + skinSource + ", scope: " + bakeScope + ")...");
                DCCosmetics.getInstance().getSkinProcessor().processSkin(skinDirId, skinSource).thenAccept(res -> {
                    Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
                        if (!res) {
                            DCMessage.sendError(sender, "Failed to process skin. Ensure default.png exists in /plugins/DCEssentials/npcs/" + skinDirId + "/");
                            return;
                        }
                        targetProfile.bumpSkinRevision();

                        boolean modelBaked = false;
                        if (bakeModel && targetProfile.isModelEngine()
                                && DCCosmetics.getInstance().getSceneCatalog() != null
                                && DCCosmetics.getInstance().getBbmodelSkinBaker() != null) {
                            dc.dcessentials.modules.npc.scene.SceneCatalog.SceneModelInfo info =
                                    DCCosmetics.getInstance().getSceneCatalog().getModel(targetProfile.getModelId());
                            if (info != null && info.bbmodelFile != null) {
                                java.io.File dir = DCCosmetics.getInstance().getSkinProcessor().getNpcDirectory(skinDirId);
                                java.io.File png = new java.io.File(dir, "default.png");
                                java.io.File bwPng = new java.io.File(dir, "spawn_bw.png");
                                dc.dcessentials.modules.npc.skin.BbmodelSkinBaker.BakeResult bakeRes =
                                        DCCosmetics.getInstance().getBbmodelSkinBaker().bakeSkinIntoBbmodel(
                                                info.bbmodelFile, targetSkinKey, png, bwPng.exists() ? bwPng : null, info.modelId);
                                if (bakeRes.success) {
                                    targetProfile.setBakedModelId(bakeRes.coloredModelId);
                                    targetProfile.setBakedModelBwId(bakeRes.bwModelId);
                                    DCCosmetics.getInstance().getBbmodelSkinBaker().reloadModelEngineAsync();
                                    modelBaked = true;
                                }
                            }
                        }

                        if (finalSChar != null) {
                            registry.saveCustomStages(DCCosmetics.getInstance().getDataFolder());
                        } else if (DCCosmetics.getInstance().getDecorationManager() != null) {
                            DCCosmetics.getInstance().getDecorationManager().save();
                        }

                        Runnable applyRunnable = () -> {
                            int updated = 0;
                            if (CitizensAPI.getPlugin() != null && CitizensAPI.hasImplementation()) {
                                for (NPC npc : CitizensAPI.getNPCRegistry()) {
                                    boolean match = false;
                                    if (finalSChar != null) {
                                        String canId = canonManager.resolveCanonId(npc);
                                        match = canId != null && canId.equalsIgnoreCase(finalSChar.getId());
                                    } else if (npc.data().has("dcnpc_deco_id")) {
                                        match = npc.data().get("dcnpc_deco_id").toString().equalsIgnoreCase(sDeco.getId());
                                    }
                                    if (match && npc.isSpawned() && npc.getEntity() != null) {
                                        String npcWorldName = npc.getEntity().getWorld().getName();
                                        if (bakeCitizens) {
                                            DCCosmetics.getInstance().getSkinProcessor().applyProfileSkin(
                                                    npc, npcWorldName, skinDirId, targetFallback, targetProfile.getSkinRevision());
                                        }
                                        canonManager.applyProfileEngine(npc, targetProfile, targetSkinKey, skinDirId, targetFallback);
                                        updated++;
                                    }
                                }
                            }
                            if (finalSChar != null && finalSkinArc != null && DCCosmetics.getInstance().getCitizensMigrationService() != null) {
                                for (NpcAnchorSpec anchorSpec : finalSkinArc.getAnchorsForCharacter(finalSChar.getId())) {
                                    if (DCCosmetics.getInstance().getCitizensMigrationService().spawnAnchorAllDimensions(anchorSpec)) {
                                        updated++;
                                    }
                                }
                            } else if (sDeco != null && DCCosmetics.getInstance().getDecorationManager() != null) {
                                DCCosmetics.getInstance().getDecorationManager().syncDecorationInstances(sDeco);
                            }
                            if (DCCosmetics.getInstance().getPhoenixNpcBackend() != null) {
                                for (Player online : Bukkit.getOnlinePlayers()) {
                                    DCCosmetics.getInstance().getPhoenixNpcBackend().syncPlayerView(online);
                                }
                            }
                            DCMessage.sendGeneral(sender, "Applied baked skin (rev #" + targetProfile.getSkinRevision() + ") to " + updated + " instance(s) of " + targetDisplay + ".");
                        };

                        if (modelBaked) {
                            DCMessage.sendInfo(sender, "Baked custom .bbmodel (" + targetProfile.getBakedModelId() + " & _bw). Reloading ModelEngine...");
                            Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> {
                                if (DCCosmetics.getInstance().getSceneCatalog() != null) {
                                    DCCosmetics.getInstance().getSceneCatalog().reload();
                                }
                                applyRunnable.run();
                            }, 45L);
                        } else {
                            applyRunnable.run();
                        }
                    });
                });
                return true;

            case "reset":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                Player pReset = (args.length > 1) ? Bukkit.getPlayer(args[1]) : (sender instanceof Player ? (Player) sender : null);
                if (pReset == null) {
                    DCMessage.sendError(sender, "Player not found.");
                    return true;
                }
                dialogueEngine.resetPlayerQuestProgress(pReset);
                if (DCCosmetics.getInstance().getStoryProgressStore() != null) {
                    DCCosmetics.getInstance().getStoryProgressStore().resetPlayer(pReset.getUniqueId(), false);
                }
                if (DCCosmetics.getInstance().getWaypointManager() != null) {
                    DCCosmetics.getInstance().getWaypointManager().clearWaypoint(pReset);
                }
                if (DCCosmetics.getInstance().getPhoenixNpcBackend() != null) {
                    DCCosmetics.getInstance().getPhoenixNpcBackend().clearWalkOverrides(pReset.getUniqueId());
                    DCCosmetics.getInstance().getPhoenixNpcBackend().syncPlayerView(pReset);
                }
                DCMessage.sendQuest(sender, "Completely reset storyline progress, flags, faction standing, and memories for &#FFFFFF"
                        + pReset.getName() + " &#F3E8FFback to Act I (Echo -> Corvus).");
                if (pReset.isOnline() && !pReset.equals(sender)) {
                    DCMessage.sendQuest(pReset, "Your storyline progression has been reset to Act I. Speak with &#38BDF8Echo &#F3E8FFin Sanctuary Plaza.");
                }
                return true;

            case "venue":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                if (args.length < 3) {
                    DCMessage.sendHelp(sender, "Usage: /" + label + " venue <characterId> <club|stripclub|casino|vip_lounge|bar|lounge|off>");
                    return true;
                }
                NpcCharacter cVen = registry.getCharacter(args[1].toLowerCase());
                if (cVen == null) {
                    DCMessage.sendError(sender, "Character not found: " + args[1]);
                    return true;
                }
                dc.dcessentials.modules.npc.venue.VenueZoneType parsedZone =
                        dc.dcessentials.modules.npc.venue.VenueZoneType.parse(args[2]);
                if (parsedZone == null && !args[2].equalsIgnoreCase("off")
                        && !args[2].equalsIgnoreCase("none") && !args[2].equalsIgnoreCase("clear")) {
                    DCMessage.sendError(sender, "Unknown venue zone: &#FFFFFF" + args[2]
                            + " &#FCA5A5(use club, stripclub, casino, vip_lounge, bar, lounge, or off)");
                    return true;
                }
                cVen.setVenueZone(parsedZone != null ? parsedZone.name() : null);
                registry.saveCustomStages(DCCosmetics.getInstance().getDataFolder());
                if (parsedZone == null) {
                    DCMessage.sendGeneral(sender, "Cleared autonomous Venue AI role for &#FFFFFF" + cVen.getShortName() + "&#0CBF93.");
                } else {
                    DCMessage.sendGeneral(sender, "Bound &#FFFFFF" + cVen.getShortName()
                            + " &#0CBF93to modular Venue AI zone &#EC4899" + parsedZone.displayName() + "&#0CBF93!");
                }
                return true;

            case "memory":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                MemoryShardService shardSvc = dialogueEngine.getMemoryShardService();
                if (shardSvc == null) {
                    DCMessage.sendError(sender, "Memory Shard service is not active.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: /" + label + " memory <list|give <player> <shardId>|grant <player> <shardId>|play [player] <shardId>>");
                    return true;
                }
                String memSub = args[1].toLowerCase();
                switch (memSub) {
                    case "list":
                        sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                        DCMessage.sendQuest(sender, "Corvus Childhood Memory Shards (" + shardSvc.getAllShards().size() + ")");
                        for (MemoryShardService.MemoryShard sh : shardSvc.getAllShards()) {
                            sender.sendMessage(ColorUtil.colorize("  &8• &#C084FC" + sh.id() + " &8- &#FFFFFF" + sh.title() + " &8(" + sh.audioTheme().name() + ")"));
                        }
                        sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                        return true;

                    case "give": {
                        if (args.length < 4) {
                            DCMessage.sendHelp(sender, "Usage: /" + label + " memory give <player> <shardId>");
                            return true;
                        }
                        Player target = Bukkit.getPlayer(args[2]);
                        if (target == null) {
                            DCMessage.sendError(sender, "Player not found: " + args[2]);
                            return true;
                        }
                        String requestedShard = args[3];
                        MemoryShardService.MemoryShard shard;
                        if ("random".equalsIgnoreCase(requestedShard)) {
                            List<MemoryShardService.MemoryShard> locked = new ArrayList<>();
                            for (MemoryShardService.MemoryShard s : shardSvc.getAllShards()) {
                                if (!dialogueEngine.isMemoryUnlocked(target, s.id())) {
                                    locked.add(s);
                                }
                            }
                            if (locked.isEmpty()) {
                                var fm = DCCosmetics.getInstance().getForgeManager();
                                if (fm != null) {
                                    org.bukkit.inventory.ItemStack fallback = fm.createRecipeResultItem("chrono_ember", 2);
                                    if (fallback != null) {
                                        target.getInventory().addItem(fallback).values()
                                                .forEach(rem -> target.getWorld().dropItemNaturally(target.getLocation(), rem));
                                    }
                                }
                                DCMessage.sendInfo(target, "Memory Archive 8/8 complete — converted shard into &#FFFFFF2x Chrono Ember&#BAE6FD!");
                                DCMessage.sendQuest(sender, "Player already has 8/8 Memory Shards; granted 2x Chrono Ember to &#FFFFFF" + target.getName() + "&#F3E8FF.");
                                return true;
                            }
                            shard = locked.get(new java.util.Random().nextInt(locked.size()));
                        } else {
                            shard = shardSvc.getShard(requestedShard);
                        }
                        if (shard == null) {
                            DCMessage.sendError(sender, "Unknown memory shard ID: " + requestedShard);
                            return true;
                        }
                        org.bukkit.inventory.ItemStack item = shardSvc.createShardItem(shard.id());
                        if (item != null) {
                            Map<Integer, org.bukkit.inventory.ItemStack> leftover = target.getInventory().addItem(item);
                            for (org.bukkit.inventory.ItemStack rem : leftover.values()) {
                                target.getWorld().dropItemNaturally(target.getLocation(), rem);
                            }
                            DCMessage.sendQuest(sender, "Gave Memory Shard &#FFFFFF" + shard.title() + " &#F3E8FFto &#FFFFFF" + target.getName() + "&#F3E8FF.");
                        }
                        return true;
                    }

                    case "grant": {
                        if (args.length < 4) {
                            DCMessage.sendHelp(sender, "Usage: /" + label + " memory grant <player> <shardId>");
                            return true;
                        }
                        Player target = Bukkit.getPlayer(args[2]);
                        if (target == null) {
                            DCMessage.sendError(sender, "Player not found: " + args[2]);
                            return true;
                        }
                        String requestedShard = args[3];
                        MemoryShardService.MemoryShard shard;
                        if ("random".equalsIgnoreCase(requestedShard)) {
                            List<MemoryShardService.MemoryShard> locked = new ArrayList<>();
                            for (MemoryShardService.MemoryShard s : shardSvc.getAllShards()) {
                                if (!dialogueEngine.isMemoryUnlocked(target, s.id())) {
                                    locked.add(s);
                                }
                            }
                            if (locked.isEmpty()) {
                                var fm = DCCosmetics.getInstance().getForgeManager();
                                if (fm != null) {
                                    org.bukkit.inventory.ItemStack fallback = fm.createRecipeResultItem("chrono_ember", 2);
                                    if (fallback != null) {
                                        target.getInventory().addItem(fallback).values()
                                                .forEach(rem -> target.getWorld().dropItemNaturally(target.getLocation(), rem));
                                    }
                                }
                                DCMessage.sendInfo(target, "Memory Archive 8/8 complete — converted shard into &#FFFFFF2x Chrono Ember&#BAE6FD!");
                                DCMessage.sendQuest(sender, "Player already has 8/8 Memory Shards; granted 2x Chrono Ember to &#FFFFFF" + target.getName() + "&#F3E8FF.");
                                return true;
                            }
                            shard = locked.get(new java.util.Random().nextInt(locked.size()));
                        } else {
                            shard = shardSvc.getShard(requestedShard);
                        }
                        if (shard == null) {
                            DCMessage.sendError(sender, "Unknown memory shard ID: " + requestedShard);
                            return true;
                        }
                        boolean newly = shardSvc.unlockAndPlay(target, shard.id());
                        DCMessage.sendQuest(sender, (newly ? "Unlocked & played" : "Replayed already-unlocked")
                                + " memory &#FFFFFF" + shard.title() + " &#F3E8FFfor &#FFFFFF" + target.getName() + "&#F3E8FF.");
                        return true;
                    }

                    case "play": {
                        Player target;
                        String shardId;
                        if (args.length >= 4) {
                            target = Bukkit.getPlayer(args[2]);
                            shardId = args[3];
                        } else if (args.length == 3 && sender instanceof Player pPlay) {
                            target = pPlay;
                            shardId = args[2];
                        } else {
                            DCMessage.sendHelp(sender, "Usage: /" + label + " memory play [player] <shardId>");
                            return true;
                        }
                        if (target == null) {
                            DCMessage.sendError(sender, "Player not found.");
                            return true;
                        }
                        MemoryShardService.MemoryShard shard = shardSvc.getShard(shardId);
                        if (shard == null) {
                            DCMessage.sendError(sender, "Unknown memory shard ID: " + shardId);
                            return true;
                        }
                        shardSvc.playSensoryFlash(target, shard);
                        DCMessage.sendQuest(sender, "Triggered sensory audio flash &#FFFFFF" + shard.title() + " &#F3E8FFfor &#FFFFFF" + target.getName() + "&#F3E8FF.");
                        return true;
                    }

                    default:
                        DCMessage.sendHelp(sender, "Usage: /" + label + " memory <list|give|grant|play>");
                        return true;
                }

            case "puzzle": {
                var director = DCCosmetics.getInstance().getMemoryPuzzleDirector();
                if (director == null) {
                    DCMessage.sendError(sender, "MemoryPuzzleDirector is not active.");
                    return true;
                }
                String pSub = (args.length >= 2) ? args[1].toLowerCase(Locale.ROOT) : "status";
                if (pSub.equals("skip")) {
                    if (!(sender instanceof Player pSkip)) {
                        DCMessage.sendError(sender, "Only players can toggle their memory skip setting.");
                        return true;
                    }
                    boolean skipOn = director.toggleSpeedrunSkip(pSkip);
                    DCMessage.sendInfo(pSkip, "Memory Rift Speedrun Skip is now "
                            + (skipOn ? "&#A3E635ENABLED" : "&#FCA5A5DISABLED") + "&#BAE6FD.");
                    return true;
                }
                if (pSub.equals("status")) {
                    Player target = (args.length >= 3 && hasAdminPerm(sender))
                            ? Bukkit.getPlayer(args[2])
                            : (sender instanceof Player p ? p : null);
                    if (target == null) {
                        DCMessage.sendError(sender, "Player not found.");
                        return true;
                    }
                    sendPuzzleArchiveSummary(sender, director, target);
                    return true;
                }
                if (pSub.equals("add") || pSub.equals("grant") || pSub.equals("remove") || pSub.equals("take")) {
                    if (!hasAdminPerm(sender)) {
                        DCMessage.sendError(sender, "You do not have permission to edit Memory Puzzle progress.");
                        return true;
                    }
                    boolean isAdd = pSub.equals("add") || pSub.equals("grant");
                    if (args.length < 4) {
                        DCMessage.sendError(sender, "Usage: /" + label + " puzzle " + (isAdd ? "add" : "remove") + " <player> <1-8|key|all>");
                        return true;
                    }
                    Player target = Bukkit.getPlayer(args[2]);
                    if (target == null) {
                        DCMessage.sendError(sender, "Player not found: " + args[2]);
                        return true;
                    }
                    if (args[3].equalsIgnoreCase("all")) {
                        if (isAdd) {
                            int added = 0;
                            for (var v : dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.values()) {
                                if (dialogueEngine.unlockMemory(target, v.getShardId())) added++;
                            }
                            DCMessage.sendQuest(sender, "Unlocked &#FFFFFF" + added + "&#F3E8FF new Memory Puzzle piece(s) for &#FFFFFF" + target.getName() + "&#F3E8FF.");
                        } else {
                            int cleared = dialogueEngine.resetMemories(target);
                            DCMessage.sendQuest(sender, "Cleared &#FFFFFF" + cleared + "&#F3E8FF Memory Puzzle piece(s) from &#FFFFFF" + target.getName() + "&#F3E8FF.");
                        }
                        sendPuzzleArchiveSummary(sender, director, target);
                        return true;
                    }
                    var variant = dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.parse(args[3]);
                    if (variant == null) {
                        DCMessage.sendError(sender, "Unknown puzzle variant: " + args[3]);
                        return true;
                    }
                    boolean changed = isAdd
                            ? dialogueEngine.unlockMemory(target, variant.getShardId())
                            : dialogueEngine.removeMemory(target, variant.getShardId());
                    if (changed) {
                        DCMessage.sendQuest(sender, (isAdd ? "Added " : "Removed ") + "&#FFFFFF" + variant.getTitle()
                                + "&#F3E8FF (" + variant.getKey() + ") for &#FFFFFF" + target.getName() + "&#F3E8FF.");
                    } else {
                        DCMessage.sendWarning(sender, target.getName() + (isAdd ? " already has " : " does not have ") + variant.getTitle() + " unlocked.");
                    }
                    sendPuzzleArchiveSummary(sender, director, target);
                    return true;
                }
                if (pSub.equals("reset") || pSub.equals("clear")) {
                    if (!hasAdminPerm(sender)) {
                        DCMessage.sendError(sender, "You do not have permission to reset Memory Puzzle progress.");
                        return true;
                    }
                    Player target = (args.length >= 3) ? Bukkit.getPlayer(args[2]) : (sender instanceof Player p ? p : null);
                    if (target == null) {
                        DCMessage.sendError(sender, "Usage: /" + label + " puzzle reset <player>");
                        return true;
                    }
                    int cleared = dialogueEngine.resetMemories(target);
                    DCMessage.sendQuest(sender, "Reset &#FFFFFF" + cleared + "&#F3E8FF Memory Puzzle piece(s) for &#FFFFFF" + target.getName() + "&#F3E8FF.");
                    sendPuzzleArchiveSummary(sender, director, target);
                    return true;
                }
                if (pSub.equals("trigger") || pSub.equals("start") || pSub.equals("play")) {
                    if (!hasAdminPerm(sender)) {
                        DCMessage.sendError(sender, "You do not have permission to trigger Memory Puzzle Rifts.");
                        return true;
                    }
                    Player target = (args.length >= 3) ? Bukkit.getPlayer(args[2]) : (sender instanceof Player p ? p : null);
                    if (target == null) {
                        DCMessage.sendError(sender, "Usage: /" + label + " puzzle trigger <player> [variant|next]");
                        return true;
                    }
                    dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant variant = null;
                    if (args.length >= 4 && !args[3].equalsIgnoreCase("next")) {
                        variant = dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.parse(args[3]);
                        if (variant == null) {
                            DCMessage.sendError(sender, "Unknown puzzle variant: " + args[3]);
                            return true;
                        }
                    }
                    boolean ok = director.startFlashback(
                            Collections.singletonList(target),
                            variant,
                            dc.dcessentials.modules.boss.MemoryPuzzleDirector.TriggerSource.MANUAL_ECHO,
                            24,
                            null
                    );
                    if (ok) {
                        DCMessage.sendQuest(sender, "Triggered B&W Memory Puzzle Rift for &#FFFFFF" + target.getName() + "&#F3E8FF.");
                    } else {
                        DCMessage.sendWarning(sender, target.getName() + " is already inside an active Memory Rift.");
                    }
                    return true;
                }
                DCMessage.sendHelp(sender, "Usage: /" + label + " puzzle <status|skip|trigger <player> [variant|next]|add <player> <1-8|key|all>|remove <player> <1-8|key|all>|reset <player>>");
                return true;
            }

            case "warpmenu":
            case "warpgui":
                if (sender instanceof Player && warpMenuGUI != null) {
                    warpMenuGUI.open((Player) sender);
                }
                return true;

            case "deco":
            case "decoration":
            case "decorations":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to manage Decoration NPCs.");
                    return true;
                }
                return handleDecoCommand(sender, label, args);

            case "path":
            case "patrol":
                if (!(sender instanceof Player pPath)) {
                    DCMessage.sendError(sender, "Only in-game players can record patrol paths.");
                    return true;
                }
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to configure patrol paths.");
                    return true;
                }
                return handlePathCommand(pPath, label, args);

            case "reload":
                if (!hasAdminPerm(sender)) {
                    DCMessage.sendError(sender, "You do not have permission to execute this command.");
                    return true;
                }
                zoneManager.loadConfig();
                canonManager.loadLocations();
                registry.initializeDefaults();
                registry.loadCustomStages(DCCosmetics.getInstance().getDataFolder());
                if (DCCosmetics.getInstance().getStoryArcRegistry() != null) {
                    DCCosmetics.getInstance().getStoryArcRegistry().reload();
                    var migSvc = DCCosmetics.getInstance().getCitizensMigrationService();
                    if (migSvc != null) {
                        for (var anchor : DCCosmetics.getInstance().getStoryArcRegistry().getAllAnchors()) {
                            migSvc.spawnAnchorAllDimensions(anchor);
                        }
                    }
                }
                dc.dcessentials.modules.items.util.FontImageUtil.clearCache();
                if (DCCosmetics.getInstance().getSceneCatalog() != null) DCCosmetics.getInstance().getSceneCatalog().reload();
                if (DCCosmetics.getInstance().getDecorationManager() != null) {
                    DCCosmetics.getInstance().getDecorationManager().load();
                    DCCosmetics.getInstance().getDecorationManager().syncAllDecorations();
                }
                if (DCCosmetics.getInstance().getPhoenixNpcBackend() != null) {
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        DCCosmetics.getInstance().getPhoenixNpcBackend().syncPlayerView(online);
                    }
                }
                DCMessage.sendGeneral(sender, "Reloaded districts, anchors, cast, story arcs & decorations.");
                return true;

            case "gui":
            case "admin":
            case "tracker":
                if (sender instanceof Player pGui) {
                    var guiStudio = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getNpcPlacementStudioGUI() : null;
                    if (guiStudio != null) {
                        guiStudio.open(pGui);
                    } else if (warpMenuGUI != null) {
                        warpMenuGUI.open(pGui);
                    }
                } else {
                    StoryArcRegistry arcCon = DCCosmetics.getInstance().getStoryArcRegistry();
                    int chars = arcCon != null ? arcCon.getAllCharacters().size() : 0;
                    int anchors = arcCon != null ? arcCon.getAllAnchors().size() : 0;
                    sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                    DCMessage.sendGeneral(sender, "Dragoncote District & NPC Status");
                    sender.sendMessage(ColorUtil.colorize("  &7Total Districts: &#FFFFFF" + zoneManager.getAllZones().size()
                            + " &8| &7Cast: &#FFFFFF" + chars + " &8| &7Anchors: &#0CBF93" + anchors));
                    sender.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
                }
                return true;

            case "timeline":
                if (args.length > 1 && args[1].equalsIgnoreCase("reset")) {
                    if (!hasAdminPerm(sender)) {
                        DCMessage.sendError(sender, "You do not have permission to execute this command.");
                        return true;
                    }
                    Player pTReset = (args.length > 2) ? Bukkit.getPlayer(args[2]) : (sender instanceof Player ? (Player) sender : null);
                    if (pTReset == null) {
                        DCMessage.sendError(sender, "Player not found.");
                        return true;
                    }
                    dialogueEngine.resetPlayerQuestProgress(pTReset);
                    if (DCCosmetics.getInstance().getWaypointManager() != null) {
                        DCCosmetics.getInstance().getWaypointManager().clearWaypoint(pTReset);
                    }
                    if (DCCosmetics.getInstance().getStoryProgressStore() != null) {
                        DCCosmetics.getInstance().getStoryProgressStore().resetPlayer(pTReset.getUniqueId(), false);
                        if (DCCosmetics.getInstance().getPhoenixNpcBackend() != null) {
                            DCCosmetics.getInstance().getPhoenixNpcBackend().clearWalkOverrides(pTReset.getUniqueId());
                            DCCosmetics.getInstance().getPhoenixNpcBackend().syncPlayerView(pTReset);
                        }
                    }
                    DCMessage.sendQuest(sender, "Completely reset storyline progress for " + pTReset.getName() + ".");
                    return true;
                }
                if (sender instanceof Player) {
                    Bukkit.dispatchCommand(sender, "timeline");
                }
                return true;

            default:
                DCMessage.sendError(sender, "Unknown subcommand. Type /" + label + " help to view available commands.");
                return true;
        }
    }

    private boolean handleDecoCommand(CommandSender sender, String label, String[] args) {
        dc.dcessentials.modules.npc.scene.DecorationManager dm = DCCosmetics.getInstance().getDecorationManager();
        if (dm == null) {
            DCMessage.sendError(sender, "DecorationManager is not initialized.");
            return true;
        }
        String sub = (args.length >= 2) ? args[1].toLowerCase() : "gui";
        switch (sub) {
            case "gui":
            case "list":
            case "menu":
                if (sender instanceof Player p && DCCosmetics.getInstance().getDecorationListGUI() != null) {
                    DCCosmetics.getInstance().getDecorationListGUI().open(p);
                } else {
                    DCMessage.sendGeneral(sender, "Decoration NPCs (" + dm.getAllDecorations().size() + "): "
                            + dm.getAllDecorations().stream().map(dc.dcessentials.modules.npc.model.DecorationNpc::getId).collect(Collectors.joining(", ")));
                }
                return true;
            case "create":
                if (!(sender instanceof Player pCreate)) {
                    DCMessage.sendError(sender, "Only players can create a Decoration NPC in-world.");
                    return true;
                }
                String rawId = (args.length >= 3) ? args[2] : ("deco_" + (dm.getAllDecorations().size() + 1));
                String disp = (args.length >= 4) ? String.join(" ", Arrays.copyOfRange(args, 3, args.length)) : ("<#E2F6A8>" + rawId);
                dc.dcessentials.modules.npc.model.DecorationNpc created = dm.createDecoration(rawId, disp, pCreate.getLocation());
                DCMessage.sendGeneral(sender, "Created Decoration NPC §f" + created.getId() + " §7at your location.");
                if (DCCosmetics.getInstance().getDecorationEditorGUI() != null) {
                    DCCosmetics.getInstance().getDecorationEditorGUI().open(pCreate, created.getId());
                }
                return true;
            case "edit":
                if (!(sender instanceof Player pEdit) || args.length < 3) {
                    DCMessage.sendHelp(sender, "Usage: /" + label + " deco edit <id>");
                    return true;
                }
                if (DCCosmetics.getInstance().getDecorationEditorGUI() != null) {
                    DCCosmetics.getInstance().getDecorationEditorGUI().open(pEdit, args[2]);
                }
                return true;
            case "delete":
            case "remove":
                if (args.length < 3) {
                    DCMessage.sendHelp(sender, "Usage: /" + label + " deco delete <id>");
                    return true;
                }
                if (dm.deleteDecoration(args[2])) {
                    if (DCCosmetics.getInstance().getNpcBehaviorController() != null) {
                        DCCosmetics.getInstance().getNpcBehaviorController().resetStatesForTag(args[2], true);
                    }
                    DCMessage.sendWarning(sender, "Deleted Decoration NPC '" + args[2] + "'.");
                } else {
                    DCMessage.sendError(sender, "Decoration NPC '" + args[2] + "' not found.");
                }
                return true;
            case "rename":
                if (args.length < 4) {
                    DCMessage.sendHelp(sender, "Usage: /" + label + " deco rename <id> <newDisplayName...>");
                    return true;
                }
                dc.dcessentials.modules.npc.model.DecorationNpc dRen = dm.getDecoration(args[2]);
                if (dRen == null) {
                    DCMessage.sendError(sender, "Decoration NPC not found: " + args[2]);
                    return true;
                }
                dRen.setDisplayName(String.join(" ", Arrays.copyOfRange(args, 3, args.length)));
                dm.save();
                dm.syncDecorationInstances(dRen);
                DCMessage.sendGeneral(sender, "Updated display name of " + dRen.getId() + ".");
                return true;
            case "quote":
                if (args.length < 4) {
                    DCMessage.sendHelp(sender, "Usage: /" + label + " deco quote <id> <quoteText...>");
                    return true;
                }
                dc.dcessentials.modules.npc.model.DecorationNpc dQ = dm.getDecoration(args[2]);
                if (dQ == null) {
                    DCMessage.sendError(sender, "Decoration NPC not found: " + args[2]);
                    return true;
                }
                dQ.getAmbientLines().add(String.join(" ", Arrays.copyOfRange(args, 3, args.length)));
                dm.save();
                DCMessage.sendGeneral(sender, "Added ambient quote #" + dQ.getAmbientLines().size() + " to " + dQ.getId() + ".");
                return true;
            case "clearquotes":
                if (args.length < 3) {
                    DCMessage.sendHelp(sender, "Usage: /" + label + " deco clearquotes <id>");
                    return true;
                }
                dc.dcessentials.modules.npc.model.DecorationNpc dCQ = dm.getDecoration(args[2]);
                if (dCQ == null) {
                    DCMessage.sendError(sender, "Decoration NPC not found: " + args[2]);
                    return true;
                }
                dCQ.getAmbientLines().clear();
                dm.save();
                DCMessage.sendWarning(sender, "Cleared ambient quotes for " + dCQ.getId() + ".");
                return true;
            case "sync":
                dm.syncAllDecorations();
                DCMessage.sendGeneral(sender, "Synchronized all Decoration NPCs across active worlds.");
                return true;
            default:
                DCMessage.sendHelp(sender, "/" + label + " deco <gui|create|edit|delete|rename|quote|clearquotes|sync>");
                return true;
        }
    }

    private boolean handlePathCommand(Player player, String label, String[] args) {
        dc.dcessentials.modules.npc.behavior.NpcBehaviorController bc = DCCosmetics.getInstance().getNpcBehaviorController();
        if (bc == null) {
            DCMessage.sendError(player, "Behavior controller is not initialized.");
            return true;
        }
        String sub = (args.length >= 2) ? args[1].toLowerCase() : "help";
        switch (sub) {
            case "start":
                if (args.length < 3) {
                    DCMessage.sendHelp(player, "Usage: /" + label + " path start <charOrDecoId>");
                    return true;
                }
                String target = args[2].toLowerCase();
                NpcCharacter c = registry.getCharacter(target);
                if (c != null) {
                    bc.startRecording(player, "CHAR", c.getId(), canonManager.getLiveLocation(c.getId()));
                    return true;
                }
                dc.dcessentials.modules.npc.scene.DecorationManager dm = DCCosmetics.getInstance().getDecorationManager();
                dc.dcessentials.modules.npc.model.DecorationNpc deco = (dm != null) ? dm.getDecoration(target) : null;
                if (deco != null) {
                    bc.startRecording(player, "DECO", deco.getId(), deco.getAnchorLocation());
                    return true;
                }
                DCMessage.sendError(player, "No storyline or decoration NPC found with id '" + target + "'.");
                return true;
            case "save":
                if (!bc.saveRecording(player)) {
                    DCMessage.sendWarning(player, "No active patrol recording with >= 2 waypoints.");
                }
                return true;
            case "undo":
                bc.undoRecordedWaypoint(player);
                return true;
            case "cancel":
                bc.cancelRecording(player);
                return true;
            default:
                DCMessage.sendHelp(player, "/" + label + " path <start <id>|save|undo|cancel>");
                return true;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean isAdmin = hasAdminPerm(sender);

        if (args.length == 1) {
            List<String> subs = new ArrayList<>();
            if (isAdmin) {
                subs.addAll(Arrays.asList(
                    "help", "setup", "studio", "migrate", "clean", "purge", "list", "status", "refresh",
                    "tp", "loc", "editor", "edit", "skin", "stage", "reset", "timeline",
                    "scene", "deco", "path", "venue", "memory", "puzzle", "track", "waypoint",
                    "warp", "warpmenu", "talk", "claim", "gui", "admin", "reload"
                ));
            } else {
                subs.addAll(Arrays.asList("help", "track", "waypoint", "talk", "claim", "warp", "gui", "timeline", "puzzle"));
            }
            return subs.stream().filter(s -> s.startsWith(args[0].toLowerCase())).collect(Collectors.toList());
        }

        if (args.length == 2) {
            String sub = args[0].toLowerCase();

            switch (sub) {
                case "studio":
                case "setup":
                    return Arrays.stream(dc.dcessentials.modules.npc.model.StoryDistrict.values())
                            .map(dc.dcessentials.modules.npc.model.StoryDistrict::getId)
                            .filter(s -> s.startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "migrate":
                    return Arrays.asList("preview", "execute").stream()
                            .filter(s -> s.startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "clean":
                    return Collections.emptyList();

                case "purge":
                    return Arrays.asList("all", "test", "live", "cliff", "scenes").stream()
                            .filter(s -> s.startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "scene":
                case "scenes":
                    return Arrays.asList("forge", "market", "pigeons", "crows", "fishermen", "spawner", "env", "auto", "tool", "spawn", "purge").stream()
                            .filter(s -> s.startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "editor":
                case "edit":
                case "talk":
                case "tp":
                case "goto":
                case "loc":
                case "setloc":
                case "skin":
                    Set<String> charOpts = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                    StoryArcRegistry tabArc = DCCosmetics.getInstance().getStoryArcRegistry();
                    if (tabArc != null) {
                        tabArc.getAllCharacters().forEach(c -> charOpts.add(c.getId()));
                    }
                    registry.getAllCharacters().forEach(c -> charOpts.add(c.getId()));
                    if (sub.equals("skin") && DCCosmetics.getInstance().getDecorationManager() != null) {
                        for (dc.dcessentials.modules.npc.model.DecorationNpc d : DCCosmetics.getInstance().getDecorationManager().getAllDecorations()) {
                            charOpts.add(d.getId());
                        }
                    }
                    return charOpts.stream().filter(id -> id.toLowerCase().startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "deco":
                case "decoration":
                case "decorations":
                    return Arrays.asList("gui", "list", "create", "edit", "delete", "rename", "quote", "clearquotes", "sync").stream()
                            .filter(s -> s.startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "path":
                case "patrol":
                    return Arrays.asList("start", "save", "undo", "cancel").stream()
                            .filter(s -> s.startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "claim":
                case "venue":
                    Set<String> cOpts = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                    StoryArcRegistry tabArc2 = DCCosmetics.getInstance().getStoryArcRegistry();
                    if (tabArc2 != null) tabArc2.getAllCharacters().forEach(c -> cOpts.add(c.getId()));
                    registry.getAllCharacters().forEach(c -> cOpts.add(c.getId()));
                    return cOpts.stream().filter(id -> id.toLowerCase().startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "memory":
                    return Arrays.asList("list", "give", "grant", "play").stream()
                            .filter(s -> s.startsWith(args[1].toLowerCase()))
                            .collect(Collectors.toList());

                case "puzzle":
                    List<String> pOpts = isAdmin
                            ? Arrays.asList("status", "skip", "trigger", "add", "remove", "reset")
                            : Arrays.asList("status", "skip");
                    return pOpts.stream().filter(s -> s.startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "warp":
                    Set<String> warpOpts = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                    for (NpcZone z : zoneManager.getAllZones()) {
                        warpOpts.add(z.getId());
                        warpOpts.addAll(z.getAliases());
                    }
                    return warpOpts.stream().filter(s -> s.toLowerCase().startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "track":
                case "waypoint":
                    List<String> trackOpts = new ArrayList<>(Arrays.asList("next", "clear"));
                    trackOpts.addAll(registry.getAllCharacters().stream().map(NpcCharacter::getId).collect(Collectors.toList()));
                    return trackOpts.stream().filter(s -> s.startsWith(args[1].toLowerCase())).collect(Collectors.toList());

                case "stage":
                case "reset":
                    return Bukkit.getOnlinePlayers().stream()
                            .map(Player::getName)
                            .filter(n -> n.toLowerCase().startsWith(args[1].toLowerCase()))
                            .collect(Collectors.toList());

                case "timeline":
                    return Arrays.asList("view", "reset").stream()
                            .filter(s -> s.startsWith(args[1].toLowerCase())).collect(Collectors.toList());
            }
        }

        if (args.length == 3) {
            String sub = args[0].toLowerCase();
            if (sub.equals("stage")) {
                return registry.getAllCharacters().stream()
                        .map(NpcCharacter::getId)
                        .filter(id -> id.startsWith(args[2].toLowerCase()))
                        .collect(Collectors.toList());
            }
            if (sub.equals("skin")) {
                return Arrays.asList("file", "local", "https://").stream()
                        .filter(s -> s.startsWith(args[2].toLowerCase()))
                        .collect(Collectors.toList());
            }
            if (sub.equals("venue")) {
                return Arrays.asList("club", "stripclub", "casino", "vip_lounge", "bar", "lounge", "off").stream()
                        .filter(s -> s.startsWith(args[2].toLowerCase()))
                        .collect(Collectors.toList());
            }
            if (sub.equals("memory")) {
                String mSub = args[1].toLowerCase();
                if (mSub.equals("give") || mSub.equals("grant")) {
                    return Bukkit.getOnlinePlayers().stream()
                            .map(Player::getName)
                            .filter(n -> n.toLowerCase().startsWith(args[2].toLowerCase()))
                            .collect(Collectors.toList());
                }
                if (mSub.equals("play")) {
                    List<String> opts = Bukkit.getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList());
                    MemoryShardService svc = dialogueEngine.getMemoryShardService();
                    if (svc != null) {
                        svc.getAllShards().forEach(sh -> opts.add(sh.id()));
                    }
                    return opts.stream().filter(s -> s.toLowerCase().startsWith(args[2].toLowerCase())).collect(Collectors.toList());
                }
            }
            if (sub.equals("puzzle") && isAdmin) {
                String pSub = args[1].toLowerCase(Locale.ROOT);
                if (pSub.equals("trigger") || pSub.equals("start") || pSub.equals("play")
                        || pSub.equals("status") || pSub.equals("add") || pSub.equals("grant")
                        || pSub.equals("remove") || pSub.equals("take")
                        || pSub.equals("reset") || pSub.equals("clear")) {
                    return Bukkit.getOnlinePlayers().stream()
                            .map(Player::getName)
                            .filter(n -> n.toLowerCase().startsWith(args[2].toLowerCase()))
                            .collect(Collectors.toList());
                }
            }
            if (sub.equals("claim")) {
                return Arrays.asList("1", "2", "3", "4", "5").stream()
                        .filter(s -> s.startsWith(args[2]))
                        .collect(Collectors.toList());
            }
            if (sub.equals("scene") || sub.equals("scenes")) {
                if (args[1].equalsIgnoreCase("spawn")) {
                    return sceneManager.getAllSceneModelIds().stream()
                            .filter(s -> s.toLowerCase().startsWith(args[2].toLowerCase()))
                            .collect(Collectors.toList());
                }
                if (args[1].equalsIgnoreCase("purge") || args[1].equalsIgnoreCase("clear")) {
                    return Arrays.asList("all", "blacksmith", "market", "pigeons", "crows", "fishermen", "townsfolk", "farmers", "hoverrides").stream()
                            .filter(s -> s.startsWith(args[2].toLowerCase())).collect(Collectors.toList());
                }
            }
        }

        if (args.length == 4 && args[0].equalsIgnoreCase("stage")) {
            return Arrays.asList("1", "2", "3", "4", "5").stream()
                    .filter(s -> s.startsWith(args[3]))
                    .collect(Collectors.toList());
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("memory")) {
            String mSub = args[1].toLowerCase();
            if (mSub.equals("give") || mSub.equals("grant") || mSub.equals("play")) {
                MemoryShardService svc = dialogueEngine.getMemoryShardService();
                if (svc != null) {
                    return svc.getAllShards().stream()
                            .map(MemoryShardService.MemoryShard::id)
                            .filter(id -> id.toLowerCase().startsWith(args[3].toLowerCase()))
                            .collect(Collectors.toList());
                }
            }
        }

        if (args.length == 4 && args[0].equalsIgnoreCase("puzzle")) {
            String pSub = args[1].toLowerCase(Locale.ROOT);
            if (pSub.equals("trigger") || pSub.equals("start") || pSub.equals("play")
                    || pSub.equals("add") || pSub.equals("grant")
                    || pSub.equals("remove") || pSub.equals("take")) {
                List<String> vOpts = new ArrayList<>();
                if (pSub.equals("trigger") || pSub.equals("start") || pSub.equals("play")) {
                    vOpts.add("next");
                } else {
                    vOpts.add("all");
                }
                Collections.addAll(vOpts, "1", "2", "3", "4", "5", "6", "7", "8");
                for (dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant v : dc.dcessentials.modules.boss.MemoryPuzzleDirector.PuzzleVariant.values()) {
                    vOpts.add(v.getKey());
                }
                return vOpts.stream().filter(s -> s.startsWith(args[3].toLowerCase())).collect(Collectors.toList());
            }
        }

        return Collections.emptyList();
    }

    private void sendPuzzleArchiveSummary(CommandSender sender, dc.dcessentials.modules.boss.MemoryPuzzleDirector director, Player target) {
        int unlockedCount = dialogueEngine.getMemoryShardService() != null
                ? dialogueEngine.getMemoryShardService().getUnlockedCount(target)
                : 0;
        DCMessage.sendQuest(sender, "Corvus Memory Puzzle for &#FFFFFF" + target.getName()
                + "&#F3E8FF: " + director.buildPuzzleStrip(target));
        sender.sendMessage(ColorUtil.colorize("  &#C084FC┃ &7Archive Power: &#A3E635+"
                + dc.dcessentials.modules.boss.MemoryPuzzleDirector.formatArchivePercent(unlockedCount * 0.5)
                + "% Sovereign Pierce &8| &#38BDF8-"
                + dc.dcessentials.modules.boss.MemoryPuzzleDirector.formatArchivePercent(unlockedCount * 0.25)
                + "% Heat Gain"));
    }
}
