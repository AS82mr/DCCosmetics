package dc.dcessentials.modules.npc;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.npc.model.DialogueChoiceNode;
import dc.dcessentials.modules.npc.model.NpcAnchorSpec;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcEngineMode;
import dc.dcessentials.modules.npc.model.NpcFactionTheme;
import dc.dcessentials.modules.npc.model.StageActionType;
import dc.dcessentials.modules.npc.model.StoryArc;
import dc.dcessentials.modules.npc.model.StoryDistrict;
import dc.dcessentials.modules.npc.model.StoryRewardBundle;
import dc.dcessentials.modules.npc.model.StoryStep;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Modular YAML Cast, Anchor, and Story Arc Registry.
 * Reads hot-reloadable definitions from:
 * <ul>
 *     <li>{@code plugins/DCEssentials/npc/cast/*.yml}</li>
 *     <li>{@code plugins/DCEssentials/npc/arcs/*.yml}</li>
 *     <li>{@code plugins/DCEssentials/npc/anchors.yml}</li>
 * </ul>
 */
public class StoryArcRegistry {

    private final DCCosmetics plugin;
    private final File npcDir;
    private final File castDir;
    private final File arcsDir;
    private final File anchorsFile;

    private final Map<String, NpcCharacter> characters = new LinkedHashMap<>();
    private final Map<String, StoryArc> arcs = new LinkedHashMap<>();
    private final Map<String, StoryStep> stepsById = new LinkedHashMap<>();
    private final Map<String, NpcAnchorSpec> anchorsById = new LinkedHashMap<>();
    private final Map<String, List<NpcAnchorSpec>> anchorsByChar = new LinkedHashMap<>();
    private final Map<String, File> castFileByChar = new LinkedHashMap<>();
    private final Map<String, File> arcFileByStep = new LinkedHashMap<>();
    private final Map<String, String> stepKeyByStep = new LinkedHashMap<>();

    public StoryArcRegistry(DCCosmetics plugin) {
        this.plugin = plugin;
        this.npcDir = new File(plugin.getDataFolder(), "npc");
        this.castDir = new File(npcDir, "cast");
        this.arcsDir = new File(npcDir, "arcs");
        this.anchorsFile = new File(npcDir, "anchors.yml");
    }

    public void reload() {
        if (!npcDir.exists()) npcDir.mkdirs();
        if (!castDir.exists()) castDir.mkdirs();
        if (!arcsDir.exists()) arcsDir.mkdirs();

        DefaultStoryContentSeeder.seedDefaultsIfMissing(castDir, arcsDir);

        characters.clear();
        arcs.clear();
        stepsById.clear();
        anchorsById.clear();
        anchorsByChar.clear();
        castFileByChar.clear();
        arcFileByStep.clear();
        stepKeyByStep.clear();

        loadCastDirectory();
        loadAnchorsFile();
        loadArcsDirectory();

        plugin.getLogger().info("[StoryArcRegistry] Loaded " + characters.size() + " cast characters, "
                + arcs.size() + " story arcs (" + stepsById.size() + " steps), and "
                + anchorsById.size() + " PhoenixNPC anchors.");
    }

    private void loadCastDirectory() {
        File[] files = castDir.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files == null) return;
        java.util.Arrays.sort(files, Comparator.comparing(File::getName));
        for (File file : files) {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
            ConfigurationSection castSec = cfg.getConfigurationSection("cast");
            if (castSec == null) continue;
            for (String charKey : castSec.getKeys(false)) {
                ConfigurationSection cSec = castSec.getConfigurationSection(charKey);
                if (cSec == null) continue;
                NpcCharacter ch = parseCharacter(charKey, cSec);
                characters.put(ch.getId(), ch);
                castFileByChar.put(ch.getId(), file);
            }
        }
    }

    private NpcCharacter parseCharacter(String key, ConfigurationSection sec) {
        String id = key.trim().toLowerCase(Locale.ROOT);
        String shortName = sec.getString("short_name", id);
        String fullName = sec.getString("full_name", shortName);
        String factionRaw = sec.getString("faction", "rebellion");
        NpcFactionTheme theme = NpcFactionTheme.parse(factionRaw);
        String hex = sec.getString("hex_color", theme.getPrimaryHex());
        String skin = sec.getString("skin", "MHF_Steve");
        int sector = sec.getInt("sector", 1);
        String role = sec.getString("role", "Operative");
        String quote = sec.getString("quote", "");
        Material icon = parseMaterial(sec.getString("icon"), Material.PLAYER_HEAD);
        String districtRaw = sec.getString("district", "sanctuary");
        StoryDistrict district = StoryDistrict.fromZoneOrId(districtRaw);
        String zoneId = sec.getString("zone_id", district.getId());
        String situation = sec.getString("situation", district.getSituationGuide());

        NpcCharacter c = new NpcCharacter(id, shortName, fullName, hex, skin, sector, theme.getKey(), role, quote, icon, situation, zoneId);
        c.setDistrict(district);
        c.setFactionTheme(theme);
        c.setSituationNote(situation);
        if (sec.contains("skin_snow")) c.setSkinSnow(sec.getString("skin_snow"));
        if (sec.contains("skin_bw")) c.setSkinBw(sec.getString("skin_bw"));
        if (sec.contains("service_command")) c.setServiceCommand(sec.getString("service_command"));
        if (sec.contains("service_title")) c.setServiceTitle(sec.getString("service_title"));

        String eng = sec.getString("engine", "PLAYER");
        c.setEngineType(eng);
        if (sec.contains("model_id")) c.setModelId(sec.getString("model_id"));
        if (sec.contains("behavior")) {
            c.getBehaviorProfile().loadFrom(sec.getConfigurationSection("behavior"));
        }
        for (String line : sec.getStringList("ambient_lines")) {
            c.addAmbientLine(line);
        }

        ConfigurationSection anchSec = sec.getConfigurationSection("anchors");
        if (anchSec != null) {
            for (String aKey : anchSec.getKeys(false)) {
                ConfigurationSection a = anchSec.getConfigurationSection(aKey);
                if (a == null) continue;
                String fullAnchorId = aKey.contains("_") ? aKey.toLowerCase(Locale.ROOT) : (id + "_" + aKey.toLowerCase(Locale.ROOT));
                NpcAnchorSpec spec = parseAnchorSpec(fullAnchorId, id, aKey, district, c.getBehaviorProfile(), a);
                registerAnchor(spec);
                c.putAnchor(spec);
            }
        } else if (sec.contains("default_anchor")) {
            ConfigurationSection a = sec.getConfigurationSection("default_anchor");
            if (a != null) {
                NpcAnchorSpec spec = parseAnchorSpec(id + "_default", id, "default", district, c.getBehaviorProfile(), a);
                registerAnchor(spec);
                c.putAnchor(spec);
            }
        }
        return c;
    }

    private void loadAnchorsFile() {
        if (!anchorsFile.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(anchorsFile);
        ConfigurationSection sec = cfg.getConfigurationSection("anchors");
        if (sec == null) return;
        for (String anchorId : sec.getKeys(false)) {
            ConfigurationSection a = sec.getConfigurationSection(anchorId);
            if (a == null) continue;
            String charId = a.getString("character_id", anchorId.contains("_") ? anchorId.substring(0, anchorId.indexOf('_')) : anchorId).toLowerCase(Locale.ROOT);
            NpcCharacter ch = characters.get(charId);
            StoryDistrict dist = ch != null
                    ? ch.getDistrict()
                    : StoryDistrict.fromZoneOrId(a.getString("district", "sanctuary"));
            var prof = ch != null ? ch.getBehaviorProfile() : null;
            String aKey = a.getString("anchor_key", anchorId.startsWith(charId + "_") ? anchorId.substring(charId.length() + 1) : "default");
            NpcAnchorSpec spec = parseAnchorSpec(anchorId.toLowerCase(Locale.ROOT), charId, aKey, dist, prof, a);
            registerAnchor(spec);
            if (ch != null) ch.putAnchor(spec);
        }
    }

    private NpcAnchorSpec parseAnchorSpec(
            String anchorId,
            String charId,
            String anchorKey,
            StoryDistrict district,
            dc.dcessentials.modules.npc.model.NpcBehaviorProfile profile,
            ConfigurationSection a
    ) {
        String worldName = a.getString("world", district != null ? district.getDefaultWorld() : "spawn_main");
        double x = a.getDouble("x", 0.0);
        double y = a.getDouble("y", 64.0);
        double z = a.getDouble("z", 0.0);
        float yaw = (float) a.getDouble("yaw", 0.0);
        float pitch = (float) a.getDouble("pitch", 0.0);

        String rawEng = a.getString("engine", profile != null ? profile.getEngineType() : "PLAYER");
        NpcEngineMode engine = NpcEngineMode.parse(rawEng);
        if (a.getBoolean("baked", false) && engine == NpcEngineMode.MODEL_ENGINE_DYNAMIC) {
            engine = NpcEngineMode.MODEL_ENGINE_BAKED;
        }
        String modelId = a.getString("model_id", profile != null ? profile.getModelId() : null);
        String idleAnim = a.getString("idle_animation", profile != null ? profile.getFixedAnimation() : "idle");
        String interactAnim = a.getString("interact_animation", null);
        String pose = a.getString("pose", "STANDING");
        double scale = a.getDouble("scale", 1.0);
        boolean lookAt = a.getBoolean("look_at_player", true);
        boolean syncSpawn = a.getBoolean("replicate_spawn_dimensions", a.getBoolean("sync_spawn_worlds", worldName.equalsIgnoreCase("spawn_main") || worldName.equalsIgnoreCase("main")));

        NpcAnchorSpec spec = new NpcAnchorSpec(
                anchorId, charId, anchorKey != null ? anchorKey : "default",
                district != null ? district.getId() : "sanctuary",
                worldName, x, y, z, yaw, pitch
        );
        spec.setEngineMode(engine);
        spec.setModelId(modelId);
        spec.setIdleAnimation(idleAnim);
        spec.setInteractAnimation(interactAnim);
        spec.setPose(pose);
        spec.setScale(scale);
        spec.setLookAtPlayer(lookAt);
        spec.setReplicateSpawnDimensions(syncSpawn);
        spec.setVisibilityRule(a.getString("visibility_rule", a.getString("unlock_condition", "")));
        spec.setSituationGuide(a.getString("situation", a.getString("note", "")));
        return spec;
    }

    private void loadArcsDirectory() {
        File[] files = arcsDir.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files == null) return;
        java.util.Arrays.sort(files, Comparator.comparing(File::getName));
        for (File file : files) {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
            String arcId = cfg.getString("arc.id", file.getName().replace(".yml", "")).toLowerCase(Locale.ROOT);
            String title = cfg.getString("arc.title", arcId);
            StoryArc arc = new StoryArc(arcId, title);
            arc.setDistrict(StoryDistrict.fromZoneOrId(cfg.getString("arc.district", "sanctuary")));
            arc.setFaction(NpcFactionTheme.parse(cfg.getString("arc.faction", arc.getDistrict().getFactionTheme().getKey())));
            arc.setMainStoryline(cfg.getBoolean("arc.main_storyline", true));
            arc.setSortOrder(cfg.getInt("arc.sort_order", 100));
            arc.setSummary(cfg.getString("arc.summary", ""));
            arc.setIcon(parseMaterial(cfg.getString("arc.icon"), Material.NETHER_STAR));

            ConfigurationSection stepsSec = cfg.getConfigurationSection("steps");
            if (stepsSec != null) {
                for (String stepKey : stepsSec.getKeys(false)) {
                    ConfigurationSection sSec = stepsSec.getConfigurationSection(stepKey);
                    if (sSec == null) continue;
                    StoryStep step = parseStep(arcId, stepKey, sSec);
                    arc.addStep(step);
                    stepsById.put(step.getStepId(), step);
                    arcFileByStep.put(step.getStepId(), file);
                    stepKeyByStep.put(step.getStepId(), stepKey);
                }
            }
            arcs.put(arc.getId(), arc);
        }
    }

    private StoryStep parseStep(String arcId, String stepKey, ConfigurationSection s) {
        String stepId = s.getString("id", stepKey).toLowerCase(Locale.ROOT);
        int idx = s.getInt("index", 1);
        String speakerId = s.getString("speaker", "corvus");
        StoryStep step = new StoryStep(arcId, idx, stepId, speakerId);
        step.setTitle(s.getString("title", stepId));
        step.setNpcAnchorId(s.getString("anchor", step.getSpeakerId() + "_default"));
        step.setRequiresStep(s.getString("requires", ""));
        step.setRequiresAnySteps(readNormalizedTokenList(s, "requires_any"));
        step.setForbidCompletedSteps(readNormalizedTokenList(s, "forbid_step_done"));
        step.setRequirePermission(s.getString("require_permission", ""));
        step.setForbidPermission(s.getString("forbid_permission", ""));
        step.setMinClearance(s.getInt("min_clearance", 0));
        step.setRequiredSkill(s.getString("required_skill", ""));
        step.setRequiredSkillLevel(s.getInt("required_skill_level", 0));
        step.setObjective(s.getString("objective", ""));
        step.setHintNote(s.getString("hint", ""));
        step.setIcon(parseMaterial(s.getString("icon"), Material.AMETHYST_SHARD));
        step.setDialogueLines(s.getStringList("dialogue"));
        step.setCompletionLines(s.getStringList("completion"));
        step.setActionType(StageActionType.parse(s.getString("action.type", "NONE")));
        step.setActionTarget(s.getString("action.target", "none"));
        step.setActionCount(s.getInt("action.count", 1));
        step.setActionRadius(s.getDouble("action.radius", 18.0));
        step.setPostAction(StoryStep.PostAction.parse(s.getString("post_action", "STAY")));
        step.setNextAnchorId(s.getString("next_anchor", ""));
        step.setNextNpcId(s.getString("next_npc", ""));
        step.setWarpZoneId(s.getString("warp_zone", ""));

        if (s.contains("action.location.world")) {
            World w = Bukkit.getWorld(s.getString("action.location.world", "spawn_main"));
            if (w != null) {
                step.setActionLocation(new Location(
                        w,
                        s.getDouble("action.location.x"),
                        s.getDouble("action.location.y"),
                        s.getDouble("action.location.z")
                ));
            }
        }

        ConfigurationSection rew = s.getConfigurationSection("rewards");
        if (rew != null) {
            StoryRewardBundle bundle = step.getRewards();
            bundle.setCash(rew.getDouble("cash", 0.0));
            bundle.setChipsCount(rew.getInt("chips_count", 0));
            bundle.setChipDenomination(rew.getDouble("chip_denomination", 100.0));
            bundle.setDceItemId(rew.getString("dce_item", ""));
            bundle.setDceItemAmount(rew.getInt("dce_item_amount", 1));
            bundle.setClearanceXp(rew.getInt("clearance_xp", 25));
            bundle.setSkillTarget(rew.getString("skill_target", ""));
            bundle.setSkillXp(rew.getDouble("skill_xp", 0.0));
            bundle.setRewardLabel(rew.getString("label", ""));
            bundle.setCommands(rew.getStringList("commands"));
            ConfigurationSection rep = rew.getConfigurationSection("reputation");
            if (rep != null) {
                Map<String, Integer> map = new LinkedHashMap<>();
                for (String k : rep.getKeys(false)) {
                    map.put(k.toLowerCase(Locale.ROOT), rep.getInt(k));
                }
                bundle.setRepDeltas(map);
            }
        }

        ConfigurationSection chSec = s.getConfigurationSection("choices");
        if (chSec != null) {
            List<DialogueChoiceNode> nodes = new ArrayList<>();
            for (String cKey : chSec.getKeys(false)) {
                ConfigurationSection cn = chSec.getConfigurationSection(cKey);
                if (cn == null) continue;
                DialogueChoiceNode node = new DialogueChoiceNode(cKey, cn.getString("label", cKey));
                node.setTooltip(cn.getString("tooltip", ""));
                node.setNextDialogueLines(cn.getStringList("reply"));
                node.setSetFlags(cn.getStringList("set_flags"));
                node.setRequireFlags(cn.getStringList("require_flags"));
                node.setRequireChipValue(cn.getDouble("require_chips_value", 0.0));
                node.setRequireDceItemId(cn.getString("require_dce_item", ""));
                node.setConsumeRequiredItem(cn.getBoolean("consume_item", false));
                node.setRequireMinClearance(cn.getInt("require_min_clearance", 0));
                node.setRequireSkill(cn.getString("require_skill", ""));
                node.setRequireSkillLevel(cn.getInt("require_skill_level", 0));
                node.setCashDelta(cn.getDouble("cash_delta", 0.0));
                node.setChipsDelta(cn.getInt("chips_delta", 0));
                node.setCompletesStep(cn.getBoolean("completes_step", false));
                node.setFollowUpHint(cn.getString("follow_up_hint", ""));
                ConfigurationSection cRep = cn.getConfigurationSection("reputation");
                if (cRep != null) {
                    Map<String, Integer> map = new LinkedHashMap<>();
                    for (String k : cRep.getKeys(false)) {
                        map.put(k.toLowerCase(Locale.ROOT), cRep.getInt(k));
                    }
                    node.setRepDeltas(map);
                }
                nodes.add(node);
            }
            step.setChoices(nodes);
        }
        return step;
    }

    public void registerAnchor(NpcAnchorSpec spec) {
        if (spec == null) return;
        String aid = spec.getAnchorId().toLowerCase(Locale.ROOT);
        anchorsById.put(aid, spec);
        String cid = spec.getCharacterId().toLowerCase(Locale.ROOT);
        List<NpcAnchorSpec> list = anchorsByChar.computeIfAbsent(cid, k -> new ArrayList<>());
        list.removeIf(a -> a.getAnchorId().equalsIgnoreCase(aid));
        list.add(spec);
    }

    public void saveAnchorLocation(NpcAnchorSpec spec) {
        if (spec == null) return;
        registerAnchor(spec);
        NpcCharacter ch = getCharacter(spec.getCharacterId());
        if (ch != null) ch.putAnchor(spec);

        YamlConfiguration cfg = anchorsFile.exists()
                ? YamlConfiguration.loadConfiguration(anchorsFile)
                : new YamlConfiguration();
        String p = "anchors." + spec.getAnchorId();
        cfg.set(p + ".character_id", spec.getCharacterId());
        cfg.set(p + ".anchor_key", spec.getAnchorKey());
        cfg.set(p + ".district", spec.getDistrictId());
        cfg.set(p + ".world", spec.getWorldName());
        cfg.set(p + ".x", spec.getX());
        cfg.set(p + ".y", spec.getY());
        cfg.set(p + ".z", spec.getZ());
        cfg.set(p + ".yaw", spec.getYaw());
        cfg.set(p + ".pitch", spec.getPitch());
        cfg.set(p + ".engine", spec.getEngineMode().name());
        cfg.set(p + ".model_id", (spec.getModelId() != null && !spec.getModelId().isBlank()) ? spec.getModelId() : null);
        cfg.set(p + ".idle_animation", (spec.getIdleAnimation() != null && !spec.getIdleAnimation().isBlank()) ? spec.getIdleAnimation() : null);
        cfg.set(p + ".interact_animation", (spec.getInteractAnimation() != null && !spec.getInteractAnimation().isBlank()) ? spec.getInteractAnimation() : null);
        cfg.set(p + ".pose", spec.getPose());
        cfg.set(p + ".scale", spec.getScale());
        cfg.set(p + ".look_at_player", spec.isLookAtPlayer());
        cfg.set(p + ".replicate_spawn_dimensions", spec.isReplicateSpawnDimensions());
        cfg.set(p + ".visibility_rule", !spec.getVisibilityRule().isBlank() ? spec.getVisibilityRule() : null);
        if (!spec.getSituationGuide().isBlank()) {
            cfg.set(p + ".situation", spec.getSituationGuide());
        }
        try {
            cfg.save(anchorsFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[StoryArcRegistry] Failed saving anchors.yml: " + e.getMessage());
        }
    }

    public boolean createCustomCharacter(String rawId, String shortName, StoryDistrict district, String role, Location anchorLoc) {
        if (rawId == null || rawId.isBlank()) return false;
        String cleanId = rawId.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        if (characters.containsKey(cleanId)) return false;

        StoryDistrict d = district != null ? district : StoryDistrict.SANCTUARY;
        NpcFactionTheme theme = d.getFactionTheme();
        File customCastFile = new File(castDir, "custom_cast.yml");
        YamlConfiguration cfg = customCastFile.exists()
                ? YamlConfiguration.loadConfiguration(customCastFile)
                : new YamlConfiguration();

        String p = "cast." + cleanId;
        cfg.set(p + ".short_name", shortName != null ? shortName : cleanId);
        cfg.set(p + ".full_name", shortName != null ? shortName : cleanId);
        cfg.set(p + ".faction", theme.getKey());
        cfg.set(p + ".district", d.getId());
        cfg.set(p + ".zone_id", d.getId());
        cfg.set(p + ".role", role != null ? role : "Field Contact");
        cfg.set(p + ".situation", "Custom NPC added via Setup Studio (" + d.getFullTitle() + ").");
        cfg.set(p + ".engine", "PLAYER");
        cfg.set(p + ".ambient_lines", List.of("Stay sharp out here, Operative."));
        try {
            cfg.save(customCastFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[StoryArcRegistry] Failed saving custom_cast.yml: " + e.getMessage());
            return false;
        }

        reload();
        if (anchorLoc != null && anchorLoc.getWorld() != null) {
            String wName = anchorLoc.getWorld().getName();
            NpcAnchorSpec spec = new NpcAnchorSpec(
                    cleanId + "_default", cleanId, "default", d.getId(), wName,
                    anchorLoc.getX(), anchorLoc.getY(), anchorLoc.getZ(),
                    anchorLoc.getYaw(), anchorLoc.getPitch()
            );
            spec.setReplicateSpawnDimensions(wName.equalsIgnoreCase("spawn_main") || wName.equalsIgnoreCase("main"));
            saveAnchorLocation(spec);
        }
        return true;
    }

    public Collection<NpcCharacter> getAllCharacters() {
        return Collections.unmodifiableCollection(characters.values());
    }

    public NpcCharacter getCharacter(String id) {
        return id == null ? null : characters.get(id.trim().toLowerCase(Locale.ROOT));
    }

    public List<NpcCharacter> getCharactersByDistrict(StoryDistrict district) {
        List<NpcCharacter> out = new ArrayList<>();
        for (NpcCharacter c : characters.values()) {
            if (c.getDistrict() == district) out.add(c);
        }
        return out;
    }

    public Collection<StoryArc> getAllArcs() {
        List<StoryArc> out = new ArrayList<>(arcs.values());
        out.sort(Comparator.comparingInt(StoryArc::getSortOrder));
        return out;
    }

    public StoryArc getArc(String arcId) {
        return arcId == null ? null : arcs.get(arcId.trim().toLowerCase(Locale.ROOT));
    }

    public StoryStep getStep(String stepId) {
        return stepId == null ? null : stepsById.get(stepId.trim().toLowerCase(Locale.ROOT));
    }

    public Collection<StoryStep> getAllSteps() {
        return Collections.unmodifiableCollection(stepsById.values());
    }

    public NpcAnchorSpec getAnchor(String anchorId) {
        return anchorId == null ? null : anchorsById.get(anchorId.trim().toLowerCase(Locale.ROOT));
    }

    public Collection<NpcAnchorSpec> getAllAnchors() {
        return Collections.unmodifiableCollection(anchorsById.values());
    }

    public List<NpcAnchorSpec> getAnchorsForCharacter(String charId) {
        if (charId == null) return Collections.emptyList();
        return anchorsByChar.getOrDefault(charId.trim().toLowerCase(Locale.ROOT), Collections.emptyList());
    }

    /** Returns all StorySteps where the given character is the primary speaker, sorted by arc sortOrder and stepIndex. */
    public List<StoryStep> getStepsForCharacter(String charId) {
        if (charId == null || charId.isBlank()) return Collections.emptyList();
        String key = charId.trim().toLowerCase(Locale.ROOT);
        List<StoryStep> out = new ArrayList<>();
        for (StoryArc arc : getAllArcs()) {
            for (StoryStep step : arc.getSteps()) {
                if (step.getSpeakerId().equalsIgnoreCase(key)) {
                    out.add(step);
                }
            }
        }
        return out;
    }

    /** Creates or updates a stage anchor for a character and persists it to anchors.yml. */
    public NpcAnchorSpec createStageAnchor(NpcCharacter character, String keySuffix, Location loc) {
        if (character == null || loc == null || loc.getWorld() == null) return null;
        String cleanKey = (keySuffix == null || keySuffix.isBlank())
                ? "stage_" + (getAnchorsForCharacter(character.getId()).size() + 1)
                : keySuffix.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        if (cleanKey.isEmpty()) return null;
        String anchorId = cleanKey.startsWith(character.getId() + "_")
                ? cleanKey
                : character.getId() + "_" + cleanKey;
        if (anchorsById.containsKey(anchorId)) return null;

        String wName = loc.getWorld().getName();
        String districtId = character.getDistrict() != null ? character.getDistrict().getId() : "sanctuary";
        NpcAnchorSpec primary = character.getPrimaryAnchor();
        NpcAnchorSpec spec = new NpcAnchorSpec(
                anchorId, character.getId(), cleanKey, districtId, wName,
                loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch()
        );
        if (primary != null) {
            spec.setEngineMode(primary.getEngineMode());
            spec.setModelId(primary.getModelId());
            spec.setIdleAnimation(primary.getIdleAnimation());
            spec.setInteractAnimation(primary.getInteractAnimation());
            spec.setPose(primary.getPose());
            spec.setScale(primary.getScale());
            spec.setLookAtPlayer(primary.isLookAtPlayer());
            spec.setReplicateSpawnDimensions(primary.isReplicateSpawnDimensions());
        } else {
            spec.setEngineMode(NpcEngineMode.parse(character.getEngineType()));
            spec.setModelId(character.getModelId());
            spec.setReplicateSpawnDimensions(wName.equalsIgnoreCase("spawn_main"));
        }
        saveAnchorLocation(spec);
        return spec;
    }

    /** Removes a non-default stage anchor from memory and anchors.yml. */
    public boolean deleteExtraAnchor(String anchorId) {
        if (anchorId == null || anchorId.isBlank()) return false;
        String cleanId = anchorId.trim().toLowerCase(Locale.ROOT);
        NpcAnchorSpec spec = anchorsById.get(cleanId);
        if (spec == null || "default".equalsIgnoreCase(spec.getAnchorKey()) || cleanId.endsWith("_default")) {
            return false;
        }
        anchorsById.remove(cleanId);
        List<NpcAnchorSpec> list = anchorsByChar.get(spec.getCharacterId().toLowerCase(Locale.ROOT));
        if (list != null) {
            list.removeIf(a -> a.getAnchorId().equalsIgnoreCase(cleanId));
        }
        YamlConfiguration cfg = anchorsFile.exists()
                ? YamlConfiguration.loadConfiguration(anchorsFile)
                : new YamlConfiguration();
        cfg.set("anchors." + cleanId, null);
        try {
            cfg.save(anchorsFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[StoryArcRegistry] Failed deleting anchor from anchors.yml: " + e.getMessage());
            return false;
        }
        return true;
    }

    /** Persists editable character metadata (engine, model_id, district, zone_id) back to cast/*.yml. */
    public void saveCharacterMeta(NpcCharacter c) {
        if (c == null) return;
        File file = castFileByChar.get(c.getId().toLowerCase(Locale.ROOT));
        if (file == null || !file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        String p = "cast." + c.getId();
        if (!cfg.contains(p)) return;
        cfg.set(p + ".engine", c.getEngineType());
        cfg.set(p + ".model_id", (c.getModelId() != null && !c.getModelId().isBlank()) ? c.getModelId() : null);
        if (c.getDistrict() != null) cfg.set(p + ".district", c.getDistrict().getId());
        if (c.getZoneId() != null && !c.getZoneId().isBlank()) cfg.set(p + ".zone_id", c.getZoneId());
        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("[StoryArcRegistry] Failed saving cast file for " + c.getId() + ": " + e.getMessage());
        }
    }

    /** Persists editable StoryStep settings and StoryRewardBundle back to its arcs/*.yml file. */
    public boolean saveStoryStep(StoryStep step) {
        if (step == null) return false;
        File file = arcFileByStep.get(step.getStepId());
        String key = stepKeyByStep.getOrDefault(step.getStepId(), step.getStepId());
        if (file == null || !file.exists()) return false;

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        String p = "steps." + key;
        if (!cfg.contains(p)) return false;

        cfg.set(p + ".title", step.getTitle());
        cfg.set(p + ".objective", step.getObjective());
        cfg.set(p + ".hint", !step.getHintNote().isBlank() ? step.getHintNote() : null);
        cfg.set(p + ".anchor", step.getNpcAnchorId());
        cfg.set(p + ".post_action", step.getPostAction().name());
        cfg.set(p + ".next_anchor", !step.getNextAnchorId().isBlank() ? step.getNextAnchorId() : null);
        cfg.set(p + ".next_npc", !step.getNextNpcId().isBlank() ? step.getNextNpcId() : null);
        cfg.set(p + ".warp_zone", !step.getWarpZoneId().isBlank() ? step.getWarpZoneId() : null);

        if (step.getActionType() != StageActionType.NONE) {
            cfg.set(p + ".action.type", step.getActionType().name());
            cfg.set(p + ".action.target", step.getActionTarget());
            cfg.set(p + ".action.count", step.getActionCount());
            cfg.set(p + ".action.radius", step.getActionRadius());
            Location aLoc = step.getActionLocation();
            if (aLoc != null && aLoc.getWorld() != null) {
                cfg.set(p + ".action.location.world", aLoc.getWorld().getName());
                cfg.set(p + ".action.location.x", aLoc.getX());
                cfg.set(p + ".action.location.y", aLoc.getY());
                cfg.set(p + ".action.location.z", aLoc.getZ());
            } else {
                cfg.set(p + ".action.location", null);
            }
        } else {
            cfg.set(p + ".action", null);
        }

        StoryRewardBundle rew = step.getRewards();
        cfg.set(p + ".rewards", null);
        cfg.set(p + ".rewards.cash", rew.getCash() > 0 ? rew.getCash() : null);
        cfg.set(p + ".rewards.chips_count", rew.getChipsCount() > 0 ? rew.getChipsCount() : null);
        cfg.set(p + ".rewards.chip_denomination", rew.getChipsCount() > 0 ? rew.getChipDenomination() : null);
        cfg.set(p + ".rewards.dce_item", !rew.getDceItemId().isBlank() ? rew.getDceItemId() : null);
        cfg.set(p + ".rewards.dce_item_amount", !rew.getDceItemId().isBlank() ? rew.getDceItemAmount() : null);
        cfg.set(p + ".rewards.clearance_xp", rew.getClearanceXp());
        cfg.set(p + ".rewards.skill_target", !rew.getSkillTarget().isBlank() ? rew.getSkillTarget() : null);
        cfg.set(p + ".rewards.skill_xp", rew.getSkillXp() > 0 ? rew.getSkillXp() : null);
        cfg.set(p + ".rewards.label", !rew.getRewardLabel().isBlank() ? rew.getRewardLabel() : null);
        cfg.set(p + ".rewards.commands", !rew.getCommands().isEmpty() ? new ArrayList<>(rew.getCommands()) : null);
        if (!rew.getRepDeltas().isEmpty()) {
            for (Map.Entry<String, Integer> rep : rew.getRepDeltas().entrySet()) {
                cfg.set(p + ".rewards.reputation." + rep.getKey(), rep.getValue());
            }
        }

        try {
            cfg.save(file);
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("[StoryArcRegistry] Failed saving story step '" + step.getStepId() + "': " + e.getMessage());
            return false;
        }
    }

    private static List<String> readNormalizedTokenList(ConfigurationSection sec, String key) {
        List<String> out = new ArrayList<>();
        if (sec == null || !sec.contains(key)) return out;
        if (sec.isList(key)) {
            for (String item : sec.getStringList(key)) {
                if (item != null && !item.isBlank()) {
                    for (String part : item.split(",")) {
                        String clean = part.trim().toLowerCase(Locale.ROOT);
                        if (!clean.isEmpty()) out.add(clean);
                    }
                }
            }
        } else {
            String raw = sec.getString(key, "");
            for (String part : raw.split(",")) {
                String clean = part.trim().toLowerCase(Locale.ROOT);
                if (!clean.isEmpty()) out.add(clean);
            }
        }
        return out;
    }

    private static Material parseMaterial(String raw, Material fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        Material m = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
        return m != null ? m : fallback;
    }
}
