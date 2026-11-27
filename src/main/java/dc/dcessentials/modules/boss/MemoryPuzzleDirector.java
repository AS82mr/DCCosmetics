package dc.dcessentials.modules.boss;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.util.FontImageUtil;
import dc.dcessentials.modules.npc.MemoryShardService;
import dc.dcessentials.modules.npc.NpcDialogueEngine;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Modular B&W Memory Puzzle & Hazy Flashback Engine (Phase 3 + Dream Overhaul).
 *
 * Connects the 8 Corvus Childhood Memory Shards (`MemoryShardService`) to 8 interactive,
 * hazy monochrome dream encounters anchored across `spawn_bw` with 4 distinct gameplay archetypes:
 * - SHADOW_DUEL: Parry/intercept orbiting & lunging childhood sparring shadows.
 * - RESONANT_SEQUENCE: Strike numbered bell/chronometer nodes in exact order (#1 -> #2 -> #3).
 * - EMBER_PURGE: Dash through or extinguish smoldering Imperial curse braziers.
 * - SANCTUARY_BEACON: Outrun contracting Crimson Shadow pulses to ignite all 3 light beacons.
 *
 * Solving fragments permanently grants +2% Sovereign Pierce & -1% Keystone Heat Gain per fragment
 * (up to +16% / -8% at 8/8) plus Forge Catalyst archive rewards.
 */
public class MemoryPuzzleDirector implements Listener {

    public static final String PUZZLE_ENT_TAG = "dce_bw_puzzle_ent";

    public enum TriggerSource {
        EMPEROR_PHASE3("Emperor Phase III Mask Shatter"),
        STORYLINE_CHAPTER("Storyline Memory Convergence"),
        MANUAL_ECHO("Chrono Memory Echo");

        private final String label;

        TriggerSource(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public enum PuzzleArchetype {
        SHADOW_DUEL("Shadow Parry", "Parry the lunging memory phantoms!"),
        RESONANT_SEQUENCE("Harmonic Sequence", "Strike Echoes in exact order: #1 → #2 → #3!"),
        EMBER_PURGE("Ember Quench", "Sprint close or strike flames to quench all 3 embers!"),
        SANCTUARY_BEACON("Shadow Pulse", "Step into or click beacons before the crimson wave hits!");

        private final String title;
        private final String hint;

        PuzzleArchetype(String title, String hint) {
            this.title = title;
            this.hint = hint;
        }

        public String getTitle() { return title; }
        public String getHint() { return hint; }
    }

    /**
     * 8 Interlocking Corvus Memory Puzzle Variants in `spawn_bw`, mapped 1-to-1 with `MemoryShardService`.
     */
    public enum PuzzleVariant {
        PIECE_1_COURTYARD(
                1, "courtyard", "mem_wooden_sword", PuzzleArchetype.SHADOW_DUEL,
                "Fragment I: The Courtyard Spar", "Central Town Square",
                -2.5, 51.0, 0.5, -91.0f,
                "scenes_combat_1", "scene_townsfolk_vol3_readers",
                "Young Corvus & Father Sparring",
                "Wood blades clacking in a sunlit courtyard — \"Keep your guard up, Corvus!\"",
                "Sparring Phantom", Material.WOODEN_SWORD
        ),
        PIECE_2_BAKERY_BELL(
                2, "bakery", "mem_hearth_bell", PuzzleArchetype.RESONANT_SEQUENCE,
                "Fragment II: The Three-Chime Alarm", "Hearthstone Bakery",
                -90.5, 54.0, -50.5, -94.7f,
                "scene_townsfolk_vol3_beggar", "vfx_earthquake_rupture_1",
                "Hearthstone Square Tocsin",
                "Three iron bell tolls across the square... then the sky split crimson above the bakery.",
                "Tocsin Chime", Material.BELL
        ),
        PIECE_3_ORCHARD_SWING(
                3, "orchard", "mem_mothers_locket", PuzzleArchetype.SANCTUARY_BEACON,
                "Fragment III: Mother's Locket", "Golden Terraced Orchards",
                182.5, 42.0, 138.5, 59.2f,
                "scene_townsfolk_vol3_swing", "nocsy_drakonin_shadowspell",
                "Empty Childhood Swing",
                "\"Don't look back at the spire, Corvus—run until the river cold hits your boots.\"",
                "Lantern Haven", Material.HEART_OF_THE_SEA
        ),
        PIECE_4_MARKET_ASH(
                4, "market", "mem_ash_lantern", PuzzleArchetype.EMBER_PURGE,
                "Fragment IV: Soot Over Flower Stalls", "Sanctuary Markets",
                71.5, 48.0, -22.5, -90.7f,
                "scene_market_1", "scene_guards",
                "Scorched Market Stalls",
                "Black soot buried the flower stalls while Imperial shadows swept door to door.",
                "Imperial Ember", Material.SOUL_LANTERN
        ),
        PIECE_5_FORGE_CELLAR(
                5, "cellar", "mem_cellar_key", PuzzleArchetype.EMBER_PURGE,
                "Fragment V: The Locked Storm Hatch", "Old Blacksmith Yard",
                -50.5, 48.0, 61.5, 101.2f,
                "scene_blacksmith_1", "vfx_rubbles",
                "Father's Anvil & Storm Hatch",
                "Steel bolt slid shut from the outside. Footsteps marched past — then thunder swallowed the street.",
                "Storm Ember", Material.TRIPWIRE_HOOK
        ),
        PIECE_6_ARCHIVES_BRIDGE(
                6, "bridge", "mem_broken_compass", PuzzleArchetype.RESONANT_SEQUENCE,
                "Fragment VI: Sector Null Flagstones", "Spacetime Archives Bridge",
                160.5, 47.0, 13.5, -89.2f,
                "scene_townsfolk_vol3_writer", "nocsy_drakonin_roots",
                "Fractured Bridge Chronometer",
                "Its needle doesn't point north anymore — it spins toward the monochrome fracture.",
                "Chrono Node", Material.RECOVERY_COMPASS
        ),
        PIECE_7_RUINS_FRACTURE(
                7, "ruins", "mem_sky_fracture", PuzzleArchetype.SHADOW_DUEL,
                "Fragment VII: The Sovereign's Cadence", "Ancient Dead Ruins",
                -106.5, 39.0, -175.5, 149.9f,
                "fallen_mauler_statue", "vfx_earthquake_rupture_3",
                "Shattered Sovereign Monolith",
                "A cold laugh above the smoke: someone wearing Corvus's own cadence stood in the embers.",
                "Sovereign Shade", Material.AMETHYST_SHARD
        ),
        PIECE_8_DOCKS_OATH(
                8, "docks", "mem_torn_banner", PuzzleArchetype.SANCTUARY_BEACON,
                "Fragment VIII: Birth of the Resistance", "Sanctuary Foggy Docks",
                -10.5, 43.0, -222.5, -154.0f,
                "scene_fishermen", "scene_guards2",
                "Last Evacuation Skiff",
                "Survivors tied blue cloth over soot-stained coats. That night, the Resistance was born.",
                "Oath Beacon", Material.CYAN_BANNER
        );

        private final int pieceIndex;
        private final String key;
        private final String shardId;
        private final PuzzleArchetype archetype;
        private final String title;
        private final String districtName;
        private final double x;
        private final double y;
        private final double z;
        private final float yaw;
        private final String primaryModelId;
        private final String secondaryModelId;
        private final String dioramaLabel;
        private final String whisperLine;
        private final String nodeTitle;
        private final Material relicIcon;

        PuzzleVariant(int pieceIndex, String key, String shardId, PuzzleArchetype archetype,
                      String title, String districtName,
                      double x, double y, double z, float yaw,
                      String primaryModelId, String secondaryModelId,
                      String dioramaLabel, String whisperLine, String nodeTitle, Material relicIcon) {
            this.pieceIndex = pieceIndex;
            this.key = key;
            this.shardId = shardId;
            this.archetype = archetype;
            this.title = title;
            this.districtName = districtName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.primaryModelId = primaryModelId;
            this.secondaryModelId = secondaryModelId;
            this.dioramaLabel = dioramaLabel;
            this.whisperLine = whisperLine;
            this.nodeTitle = nodeTitle;
            this.relicIcon = relicIcon;
        }

        public int getPieceIndex() { return pieceIndex; }
        public String getKey() { return key; }
        public String getShardId() { return shardId; }
        public PuzzleArchetype getArchetype() { return archetype; }
        public String getTitle() { return title; }
        public String getDistrictName() { return districtName; }
        public String getPrimaryModelId() { return primaryModelId; }
        public String getSecondaryModelId() { return secondaryModelId; }
        public String getDioramaLabel() { return dioramaLabel; }
        public String getWhisperLine() { return whisperLine; }
        public String getNodeTitle() { return nodeTitle; }
        public Material getRelicIcon() { return relicIcon; }

        public Location resolveBaseLocation(World world) {
            return new Location(world, x, y, z, yaw, 0.0f);
        }

        public static PuzzleVariant parse(String raw) {
            if (raw == null || raw.isBlank()) return null;
            String clean = raw.trim().toLowerCase(Locale.ROOT);
            for (PuzzleVariant v : values()) {
                if (v.key.equals(clean)
                        || v.name().equalsIgnoreCase(clean)
                        || v.shardId.equalsIgnoreCase(clean)
                        || String.valueOf(v.pieceIndex).equals(clean)
                        || ("piece_" + v.pieceIndex).equals(clean)) {
                    return v;
                }
            }
            return null;
        }
    }

    private record PlayerSnapshot(
            UUID playerId,
            Location returnLocation,
            boolean wasAllowFlight,
            boolean wasFlying
    ) {}

    private static final class MemoryNode {
        final int index;
        final double baseAngle;
        Location location;
        int hp;
        final int maxHp;
        boolean resolved = false;
        Entity hitboxEntity;
        ArmorStand actorEntity;
        ItemDisplay relicDisplay;
        TextDisplay labelDisplay;
        long lastHitMillis = 0L;

        MemoryNode(int index, double baseAngle, Location location, int maxHp) {
            this.index = index;
            this.baseAngle = baseAngle;
            this.location = location;
            this.maxHp = maxHp;
            this.hp = maxHp;
        }
    }

    private final class ActiveFlashbackSession {
        final String sessionId = UUID.randomUUID().toString().substring(0, 8);
        final PuzzleVariant variant;
        final TriggerSource source;
        final Location dioramaCenter;
        final Map<UUID, PlayerSnapshot> participants = new LinkedHashMap<>();
        final List<MemoryNode> nodes = new ArrayList<>();
        final List<Entity> spawnedEntities = new ArrayList<>();
        final BossBar dreamBossBar;
        final int durationSeconds;
        int elapsedTicks = 0;
        int sequenceCursor = 0;
        double waveRadius = 11.5;
        boolean finished = false;
        BukkitTask loopTask;
        LivingEntity lockedBoss;
        Location lockedBossAnchor;

        ActiveFlashbackSession(PuzzleVariant variant, TriggerSource source, Location dioramaCenter, int durationSeconds) {
            this.variant = variant;
            this.source = source;
            this.dioramaCenter = dioramaCenter;
            this.durationSeconds = durationSeconds;
            this.dreamBossBar = BossBar.bossBar(
                    Component.text("✦ MEMORY RIFT: " + variant.getTitle() + " (0/3) ✦", NamedTextColor.LIGHT_PURPLE),
                    1.0f,
                    BossBar.Color.PURPLE,
                    BossBar.Overlay.NOTCHED_10
            );
        }

        int getResolvedCount() {
            int c = 0;
            for (MemoryNode n : nodes) {
                if (n.resolved) c++;
            }
            return c;
        }
    }

    private final DCCosmetics plugin;
    private final Map<String, ActiveFlashbackSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerToSession = new ConcurrentHashMap<>();
    private final Map<UUID, Location> pendingDisconnectRestores = new ConcurrentHashMap<>();
    private final Map<UUID, Long> postReturnImmunityUntil = new ConcurrentHashMap<>();
    private final Set<UUID> speedrunSkipPlayers = ConcurrentHashMap.newKeySet();
    private int roundRobinCursor = 0;

    public MemoryPuzzleDirector(DCCosmetics plugin) {
        this.plugin = plugin;
    }

    public boolean isPlayerInFlashback(Player player) {
        return player != null && playerToSession.containsKey(player.getUniqueId());
    }

    public boolean isEmperorFlashbackActive() {
        for (ActiveFlashbackSession s : activeSessions.values()) {
            if (!s.finished && s.source == TriggerSource.EMPEROR_PHASE3) {
                return true;
            }
        }
        return false;
    }

    public boolean isSpeedrunSkipEnabled(Player player) {
        return player != null && speedrunSkipPlayers.contains(player.getUniqueId());
    }

    public boolean toggleSpeedrunSkip(Player player) {
        if (player == null) return false;
        UUID id = player.getUniqueId();
        if (speedrunSkipPlayers.contains(id)) {
            speedrunSkipPlayers.remove(id);
            return false;
        } else {
            speedrunSkipPlayers.add(id);
            return true;
        }
    }

    public PuzzleVariant selectNextPuzzleVariant(Collection<Player> players) {
        NpcDialogueEngine engine = plugin.getNpcDialogueEngine();
        if (engine != null && players != null && !players.isEmpty()) {
            for (PuzzleVariant v : PuzzleVariant.values()) {
                for (Player p : players) {
                    if (p != null && p.isOnline() && !engine.isMemoryUnlocked(p, v.getShardId())) {
                        return v;
                    }
                }
            }
        }
        PuzzleVariant[] all = PuzzleVariant.values();
        return all[Math.floorMod(roundRobinCursor++, all.length)];
    }

    public String buildPuzzleStrip(Player player) {
        NpcDialogueEngine engine = plugin.getNpcDialogueEngine();
        String unlockedGlyph = FontImageUtil.tag("mem_piece_unlocked");
        if (unlockedGlyph.isEmpty()) unlockedGlyph = ColorUtil.colorize("&#C084FC✦");
        String lockedGlyph = FontImageUtil.tag("mem_piece_locked");
        if (lockedGlyph.isEmpty()) lockedGlyph = ColorUtil.colorize("&8◇");

        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (PuzzleVariant v : PuzzleVariant.values()) {
            boolean has = engine != null && player != null && engine.isMemoryUnlocked(player, v.getShardId());
            if (has) count++;
            sb.append(has ? unlockedGlyph : lockedGlyph);
        }
        sb.append(ColorUtil.colorize(" &#E2E8F0(" + count + "/8)"));
        return sb.toString();
    }

    public boolean triggerEmperorPhase3Flashback(LivingEntity emperor, Collection<Player> arenaFighters) {
        if (emperor == null || arenaFighters == null || arenaFighters.isEmpty()) return false;
        if (isEmperorFlashbackActive()) return false;

        boolean inStasis = emperor.getScoreboardTags().contains("frozen_stasis");
        boolean alreadyPhase4 = emperor.getScoreboardTags().contains("reached_p4")
                || emperor.getScoreboardTags().contains("phase4_ascended")
                || emperor.getScoreboardTags().contains("phase5_rebirthing");
        boolean allOptedSkip = arenaFighters.stream().allMatch(this::isSpeedrunSkipEnabled);

        if (inStasis || alreadyPhase4 || allOptedSkip) {
            String reason = inStasis
                    ? "Temporal Stasis Core locked the Sovereign's anchor"
                    : (alreadyPhase4 ? "Overwhelming burst shattered Phase III instantly" : "Speedrun Memory Skip active");
            for (Player p : arenaFighters) {
                if (p != null && p.isOnline()) {
                    DCMessage.sendInfo(p, reason + " — &#FFFFFFPhase III Memory Rift bypassed&#BAE6FD!");
                    p.sendActionBar(ColorUtil.toComponent("&#38BDF8⚡ PHASE SKIP &8| &#FFFFFF" + reason));
                    p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.0f, 1.55f);
                }
            }
            return false;
        }

        PuzzleVariant variant = selectNextPuzzleVariant(arenaFighters);
        return startFlashback(arenaFighters, variant, TriggerSource.EMPEROR_PHASE3, 22, emperor);
    }

    public boolean startFlashback(Collection<Player> players, PuzzleVariant requestedVariant,
                                  TriggerSource source, int durationSeconds, LivingEntity bossToLock) {
        if (players == null || players.isEmpty()) return false;

        List<Player> validPlayers = new ArrayList<>();
        for (Player p : players) {
            if (p != null && p.isOnline() && !p.isDead() && !isPlayerInFlashback(p)) {
                validPlayers.add(p);
            }
        }
        if (validPlayers.isEmpty()) return false;

        World bwWorld = Bukkit.getWorld("spawn_bw");
        if (bwWorld == null) bwWorld = Bukkit.getWorld("spawn_main");
        if (bwWorld == null) bwWorld = validPlayers.get(0).getWorld();

        PuzzleVariant variant = (requestedVariant != null) ? requestedVariant : selectNextPuzzleVariant(validPlayers);
        Location rawCenter = variant.resolveBaseLocation(bwWorld);
        Location center = snapToSafeGround(rawCenter);
        center.getChunk().load();

        ActiveFlashbackSession session = new ActiveFlashbackSession(
                variant,
                source != null ? source : TriggerSource.MANUAL_ECHO,
                center,
                Math.max(10, Math.min(40, durationSeconds))
        );

        if (bossToLock != null && bossToLock.isValid() && !bossToLock.isDead()) {
            session.lockedBoss = bossToLock;
            session.lockedBossAnchor = bossToLock.getLocation().clone();
            bossToLock.addScoreboardTag("emperor_dream_lock");
            bossToLock.setAI(false);
        }

        spawnMemoryDiorama(session, center);
        spawnInteractiveNodes(session, center);

        activeSessions.put(session.sessionId, session);

        int idx = 0;
        for (Player p : validPlayers) {
            session.participants.put(p.getUniqueId(), new PlayerSnapshot(
                    p.getUniqueId(),
                    p.getLocation().clone(),
                    p.getAllowFlight(),
                    p.isFlying()
            ));
            playerToSession.put(p.getUniqueId(), session.sessionId);

            double angle = (Math.PI * 2.0 * idx) / Math.max(1, validPlayers.size());
            double spawnRadius = 5.4;
            Location arrival = snapToSafeGround(center.clone().add(Math.cos(angle) * spawnRadius, 0.5, Math.sin(angle) * spawnRadius));
            Vector lookDir = center.toVector().subtract(arrival.toVector());
            if (lookDir.lengthSquared() > 0.01) {
                arrival.setDirection(lookDir.normalize());
            }

            p.teleport(arrival);
            p.setFallDistance(0f);
            applyDreamHazeState(p, center);
            p.showBossBar(session.dreamBossBar);

            playEntryHazeAndAudio(p, variant, session.source);
            idx++;
        }

        startSessionTicker(session);
        return true;
    }

    private void applyDreamHazeState(Player p, Location center) {
        // 1. Virtual WorldBorder vignette around the player's screen corners
        WorldBorder dreamBorder = Bukkit.createWorldBorder();
        dreamBorder.setCenter(center);
        dreamBorder.setSize(32.0);
        dreamBorder.setWarningDistance(32);
        dreamBorder.setDamageAmount(0.0);
        p.setWorldBorder(dreamBorder);

        // 2. Layered screen haze: brief blindness fade + wavy nausea drift + lingering darkness mist
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 26, 0, false, false, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 85, 0, false, false, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 120, 0, false, false, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 35, 0, false, false, false));
    }

    private void playEntryHazeAndAudio(Player p, PuzzleVariant variant, TriggerSource source) {
        String hazeL = FontImageUtil.tag("mem_haze_left");
        String hazeR = FontImageUtil.tag("mem_haze_right");
        String riftBadge = FontImageUtil.tag("mem_rift_badge");
        if (riftBadge.isEmpty()) riftBadge = "✦";

        String titleText = (hazeL.isEmpty() ? "§8§l« " : hazeL + " ")
                + ColorUtil.colorize("&#E2E8F0" + variant.getTitle())
                + (hazeR.isEmpty() ? " §8§l»" : " " + hazeR);
        String subText = ColorUtil.colorize("&#C084FC" + riftBadge + " &7" + variant.getArchetype().getTitle()
                + " &8• &#E2E8F0" + variant.getArchetype().getHint());

        p.showTitle(Title.title(
                ColorUtil.toComponent(titleText),
                ColorUtil.toComponent(subText),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(3200), Duration.ofMillis(600))
        ));

        DCMessage.sendQuest(p, "&#E2E8F0" + source.getLabel() + " &8• &#FFFFFF" + variant.getTitle()
                + " &#F3E8FF(" + variant.getDistrictName() + ")");
        p.sendMessage(ColorUtil.colorize("  &#94A3B8┃ &7&o\"" + variant.getWhisperLine() + "\""));
        p.sendMessage(ColorUtil.colorize("  &#C084FC┃ &7" + variant.getArchetype().getHint() + " &8" + buildPuzzleStrip(p)));

        Location loc = p.getLocation();
        // Clean horror / ethereal audio without any crow_steve or villager placeholders
        playCustomSoundSafe(p, "ec_killeffects_sfx3:kill_fx.shadow_merge", 0.9f, 0.85f);
        playCustomSoundSafe(p, "awakened_mage_sounds:samus.awakened_mage.mana_barrier_break", 0.7f, 0.9f);
        p.playSound(loc, Sound.BLOCK_PORTAL_TRAVEL, 0.35f, 1.45f);
        p.playSound(loc, Sound.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM, 0.9f, 1.65f);
        p.playSound(loc, Sound.BLOCK_BELL_RESONATE, 0.8f, 0.7f);
        // Paper 1.21.9+ / 26.2 requires org.bukkit.Color data for Particle.FLASH
        p.spawnParticle(Particle.FLASH, loc.clone().add(0, 1.2, 0), 1, 0, 0, 0, 0, Color.fromRGB(226, 232, 240));
        p.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, loc.clone().add(0, 1.3, 0), 22, 1.4, 0.8, 1.4, 0.015);
        p.spawnParticle(Particle.ASH, loc.clone().add(0, 1.4, 0), 45, 1.8, 1.2, 1.8, 0.02);
    }

    private void spawnMemoryDiorama(ActiveFlashbackSession session, Location center) {
        World world = center.getWorld();
        if (world == null) return;

        Entity primary = spawnTransientModel(session.variant.getPrimaryModelId(), center.clone());
        if (primary != null) {
            session.spawnedEntities.add(primary);
        } else {
            ItemDisplay fallbackRelic = world.spawn(center.clone().add(0, 1.45, 0), ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(session.variant.getRelicIcon()));
                d.setGlowing(true);
                d.setGlowColorOverride(Color.fromRGB(192, 132, 252));
                d.addScoreboardTag(PUZZLE_ENT_TAG);
                Transformation t = d.getTransformation();
                t.getScale().set(1.5f, 1.5f, 1.5f);
                d.setTransformation(t);
            });
            session.spawnedEntities.add(fallbackRelic);
        }

        Location secLoc = snapToSafeGround(center.clone().add(1.9, 0, -1.5));
        Entity secondary = spawnTransientModel(session.variant.getSecondaryModelId(), secLoc);
        if (secondary != null) {
            session.spawnedEntities.add(secondary);
        }

        TextDisplay hologram = world.spawn(center.clone().add(0, 2.75, 0), TextDisplay.class, d -> {
            String lines = ColorUtil.colorize(
                    "&#E2E8F0✦ " + session.variant.getTitle() + " ✦\n"
                    + "&#C084FC" + session.variant.getArchetype().getTitle() + " &8• &7" + session.variant.getDioramaLabel() + "\n"
                    + "&#CBD5E1&o\"" + session.variant.getWhisperLine() + "\""
            );
            d.text(ColorUtil.toComponent(lines));
            d.setBillboard(Display.Billboard.CENTER);
            d.setSeeThrough(true);
            d.setShadowed(true);
            d.setViewRange(48.0f);
            d.setBackgroundColor(Color.fromARGB(130, 12, 12, 18));
            d.addScoreboardTag(PUZZLE_ENT_TAG);
            Transformation t = d.getTransformation();
            t.getScale().set(0.95f, 0.95f, 0.95f);
            d.setTransformation(t);
        });
        session.spawnedEntities.add(hologram);
    }

    private void spawnInteractiveNodes(ActiveFlashbackSession session, Location center) {
        World world = center.getWorld();
        if (world == null) return;

        PuzzleArchetype arch = session.variant.getArchetype();
        double radius = arch == PuzzleArchetype.SANCTUARY_BEACON ? 5.2 : 4.2;

        for (int i = 0; i < 3; i++) {
            double angle = (Math.PI * 2.0 * i) / 3.0;
            Location nodeLoc = snapToSafeGround(center.clone().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius));
            int maxHp = (arch == PuzzleArchetype.SHADOW_DUEL) ? 2 : 1;
            MemoryNode node = new MemoryNode(i, angle, nodeLoc, maxHp);
            String nodeTag = "dce_memory_chain:" + session.sessionId + ":" + i;

            ArmorStand actor = (ArmorStand) world.spawnEntity(nodeLoc, EntityType.ARMOR_STAND);
            actor.setVisible(arch == PuzzleArchetype.SHADOW_DUEL);
            actor.setGravity(false);
            actor.setSmall(arch == PuzzleArchetype.SHADOW_DUEL);
            actor.setBasePlate(false);
            actor.setGlowing(arch == PuzzleArchetype.SHADOW_DUEL);
            actor.setRemoveWhenFarAway(false);
            actor.addScoreboardTag(PUZZLE_ENT_TAG);
            actor.addScoreboardTag(nodeTag);

            if (arch == PuzzleArchetype.SHADOW_DUEL && actor.getEquipment() != null) {
                actor.getEquipment().setHelmet(new ItemStack(Material.SKELETON_SKULL));
                actor.getEquipment().setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
                actor.getEquipment().setItem(EquipmentSlot.HAND, new ItemStack(session.variant.getRelicIcon()));
            }
            node.actorEntity = actor;
            session.spawnedEntities.add(actor);

            Interaction hitbox = world.spawn(nodeLoc, Interaction.class, inter -> {
                inter.setInteractionWidth(1.5f);
                inter.setInteractionHeight(2.35f);
                inter.setResponsive(true);
                inter.addScoreboardTag(PUZZLE_ENT_TAG);
                inter.addScoreboardTag(nodeTag);
            });
            node.hitboxEntity = hitbox;
            session.spawnedEntities.add(hitbox);

            Material dispMat = switch (arch) {
                case RESONANT_SEQUENCE -> session.variant.getRelicIcon();
                case EMBER_PURGE -> Material.SOUL_CAMPFIRE;
                case SANCTUARY_BEACON -> Material.SEA_LANTERN;
                case SHADOW_DUEL -> session.variant.getRelicIcon();
            };

            ItemDisplay crystal = world.spawn(nodeLoc.clone().add(0, arch == PuzzleArchetype.SHADOW_DUEL ? 2.05 : 1.15, 0), ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(dispMat));
                d.setGlowing(true);
                d.setGlowColorOverride(resolveNodeGlow(session, node));
                d.addScoreboardTag(PUZZLE_ENT_TAG);
                Transformation t = d.getTransformation();
                float s = arch == PuzzleArchetype.SHADOW_DUEL ? 0.65f : 1.25f;
                t.getScale().set(s, s, s);
                d.setTransformation(t);
            });
            node.relicDisplay = crystal;
            session.spawnedEntities.add(crystal);

            TextDisplay label = world.spawn(nodeLoc.clone().add(0, 2.35, 0), TextDisplay.class, d -> {
                d.text(buildNodeLabelComponent(session, node));
                d.setBillboard(Display.Billboard.CENTER);
                d.setSeeThrough(true);
                d.setShadowed(true);
                d.setViewRange(40.0f);
                d.setBackgroundColor(Color.fromARGB(120, 14, 14, 22));
                d.addScoreboardTag(PUZZLE_ENT_TAG);
                Transformation t = d.getTransformation();
                t.getScale().set(0.88f, 0.88f, 0.88f);
                d.setTransformation(t);
            });
            node.labelDisplay = label;
            session.spawnedEntities.add(label);

            session.nodes.add(node);
        }
    }

    private Color resolveNodeGlow(ActiveFlashbackSession session, MemoryNode node) {
        if (node.resolved) return Color.fromRGB(52, 211, 153);
        return switch (session.variant.getArchetype()) {
            case RESONANT_SEQUENCE -> (node.index == session.sequenceCursor)
                    ? Color.fromRGB(251, 191, 36) : Color.fromRGB(100, 116, 139);
            case EMBER_PURGE -> Color.fromRGB(239, 68, 68);
            case SANCTUARY_BEACON -> Color.fromRGB(56, 189, 248);
            case SHADOW_DUEL -> Color.fromRGB(192, 132, 252);
        };
    }

    private Component buildNodeLabelComponent(ActiveFlashbackSession session, MemoryNode node) {
        PuzzleArchetype arch = session.variant.getArchetype();
        if (node.resolved) {
            String doneTxt = switch (arch) {
                case RESONANT_SEQUENCE -> "✦ Harmonic #" + (node.index + 1) + " Aligned!";
                case EMBER_PURGE -> "✦ Flame Quenched!";
                case SANCTUARY_BEACON -> "✦ Safe Haven Lit!";
                case SHADOW_DUEL -> "✦ Echo Parried!";
            };
            return ColorUtil.toComponent("&#A3E635" + doneTxt);
        }

        return switch (arch) {
            case RESONANT_SEQUENCE -> {
                boolean isNext = (node.index == session.sequenceCursor);
                yield ColorUtil.toComponent((isNext ? "&#FBBF24✦ NEXT #" : "&#94A3B8⏳ Seal #")
                        + (node.index + 1) + " — " + session.variant.getNodeTitle()
                        + "\n" + (isNext ? "&#FDE047Strike Now!" : "&7Strike #" + (session.sequenceCursor + 1) + " first"));
            }
            case EMBER_PURGE -> ColorUtil.toComponent("&#EF4444🔥 " + session.variant.getNodeTitle()
                    + " #" + (node.index + 1) + "\n&#FDE047Sprint Near or Strike to Quench!");
            case SANCTUARY_BEACON -> ColorUtil.toComponent("&#38BDF8✦ Beacon #" + (node.index + 1)
                    + "\n&#BAE6FDStep Into Light to Anchor!");
            case SHADOW_DUEL -> {
                String hearts = "❤".repeat(Math.max(1, node.hp)) + "♡".repeat(Math.max(0, node.maxHp - node.hp));
                yield ColorUtil.toComponent("&#C084FC⚔ " + session.variant.getNodeTitle() + " #" + (node.index + 1)
                        + " &#FCA5A5[" + hearts + "]\n&#E2E8F0Intercept & Strike!");
            }
        };
    }

    private void startSessionTicker(ActiveFlashbackSession session) {
        session.loopTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (session.finished) {
                    cancel();
                    return;
                }

                session.elapsedTicks += 5;
                int totalTicks = session.durationSeconds * 20;
                int remainingSec = Math.max(0, (int) Math.ceil((totalTicks - session.elapsedTicks) / 20.0));
                int solved = session.getResolvedCount();

                if (session.lockedBoss != null && session.lockedBoss.isValid() && !session.lockedBoss.isDead()) {
                    session.lockedBoss.setVelocity(new Vector(0, 0, 0));
                    if (session.lockedBossAnchor != null && session.lockedBoss.getWorld().equals(session.lockedBossAnchor.getWorld())) {
                        if (session.lockedBoss.getLocation().distanceSquared(session.lockedBossAnchor) > 1.5) {
                            session.lockedBoss.teleport(session.lockedBossAnchor);
                        }
                    }
                    session.lockedBoss.getWorld().spawnParticle(
                            Particle.ASH, session.lockedBoss.getLocation().add(0, 1.3, 0),
                            14, 0.8, 1.0, 0.8, 0.02
                    );
                }

                float progress = Math.max(0.0f, Math.min(1.0f, (float) (totalTicks - session.elapsedTicks) / totalTicks));
                session.dreamBossBar.progress(progress);
                session.dreamBossBar.name(Component.text(
                        "✦ " + session.variant.getTitle() + " [" + session.variant.getArchetype().getTitle()
                                + " • " + solved + "/3 • " + remainingSec + "s] ✦",
                        solved >= 3 ? NamedTextColor.GREEN : NamedTextColor.LIGHT_PURPLE
                ));

                World w = session.dioramaCenter.getWorld();
                if (w != null) {
                    tickArchetypeNodes(session, w);
                }

                List<UUID> toRemove = new ArrayList<>();
                for (UUID uuid : session.participants.keySet()) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p == null || !p.isOnline() || p.isDead()) {
                        toRemove.add(uuid);
                        continue;
                    }

                    // Keep players inside 15.5m dream arena
                    if (p.getWorld().equals(session.dioramaCenter.getWorld())
                            && p.getLocation().distanceSquared(session.dioramaCenter) > (15.5 * 15.5)) {
                        Vector pull = session.dioramaCenter.toVector().subtract(p.getLocation().toVector()).normalize().multiply(0.65);
                        pull.setY(0.2);
                        p.setVelocity(pull);
                        p.sendActionBar(ColorUtil.toComponent("&#C084FC✦ The memory boundary pulls you back toward the echo! ✦"));
                    }

                    // Heavy atmospheric dream mist & darkness haze directly around the player
                    Location pEye = p.getLocation().add(0, 1.4, 0);
                    p.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, pEye, 6, 1.6, 0.7, 1.6, 0.008);
                    p.spawnParticle(Particle.WHITE_ASH, pEye, 16, 2.5, 1.2, 2.5, 0.01);
                    if (session.elapsedTicks % 30 == 0) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 95, 0, false, false, false));
                    }

                    // Eerie dream audio layers (zero Steve memes, zero villager voices)
                    if (session.elapsedTicks == 35) {
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.35f);
                        p.playSound(p.getLocation(), Sound.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM, 0.75f, 1.75f);
                        playCustomSoundSafe(p, "ec_killeffects_sfxv5_16x:kill_fx.northstar_recalls", 0.65f, 1.0f);
                    } else if (session.elapsedTicks == 95) {
                        p.playSound(p.getLocation(), Sound.BLOCK_BELL_RESONATE, 0.85f, 0.68f);
                        p.playSound(p.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_AMBIENT, 0.75f, 0.85f);
                    } else if (session.elapsedTicks % 40 == 0) {
                        p.playSound(p.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 0.9f, 0.95f);
                    }

                    String riftBadge = FontImageUtil.tag("mem_rift_badge");
                    if (riftBadge.isEmpty()) riftBadge = "&#C084FC✦";
                    p.sendActionBar(ColorUtil.toComponent(
                            riftBadge + " &#E2E8F0" + session.variant.getArchetype().getTitle()
                                    + ": &#FFFFFF" + solved + "/3 &8| " + buildPuzzleStrip(p) + " &8| &#94A3B8" + remainingSec + "s"
                    ));
                }

                for (UUID rem : toRemove) {
                    restoreSingleParticipant(session, rem, false);
                }

                if (session.participants.isEmpty()) {
                    finishSession(session, false);
                    cancel();
                    return;
                }

                if (solved >= 3) {
                    finishSession(session, true);
                    cancel();
                    return;
                }

                if (session.elapsedTicks >= totalTicks) {
                    finishSession(session, false);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 5L, 5L);
    }

    private void tickArchetypeNodes(ActiveFlashbackSession session, World w) {
        Location hub = session.dioramaCenter.clone().add(0, 1.3, 0);
        w.spawnParticle(Particle.ASH, hub, 24, 4.5, 2.0, 4.5, 0.02);
        w.spawnParticle(Particle.CLOUD, hub, 6, 3.8, 0.4, 3.8, 0.005);

        PuzzleArchetype arch = session.variant.getArchetype();
        double spinPhase = session.elapsedTicks * 0.075;

        // SANCTUARY_BEACON contracting shadow wave ring
        if (arch == PuzzleArchetype.SANCTUARY_BEACON) {
            session.waveRadius -= 0.45;
            if (session.waveRadius < 1.2) {
                session.waveRadius = 11.5;
                Particle.DustOptions crimsonDust = new Particle.DustOptions(Color.fromRGB(185, 28, 28), 1.4f);
                w.spawnParticle(Particle.DUST, hub, 28, 2.2, 0.6, 2.2, 0.02, crimsonDust);
                for (UUID uid : session.participants.keySet()) {
                    Player p = Bukkit.getPlayer(uid);
                    if (p == null || !p.isOnline()) continue;
                    boolean insideSafeBeacon = false;
                    for (MemoryNode n : session.nodes) {
                        if (n.resolved && n.location.getWorld().equals(p.getWorld())
                                && n.location.distanceSquared(p.getLocation()) <= 6.25) {
                            insideSafeBeacon = true;
                            break;
                        }
                    }
                    if (!insideSafeBeacon && p.getLocation().distanceSquared(session.dioramaCenter) <= 130.0) {
                        p.playSound(p.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 0.35f, 1.45f);
                        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20, 0, false, false, false));
                        Vector push = p.getLocation().toVector().subtract(session.dioramaCenter.toVector());
                        if (push.lengthSquared() > 0.01) {
                            push.normalize().multiply(0.42).setY(0.18);
                            p.setVelocity(push);
                        }
                    }
                }
            } else {
                Particle.DustOptions shadowDust = new Particle.DustOptions(Color.fromRGB(127, 29, 29), 1.15f);
                for (int i = 0; i < 18; i++) {
                    double a = (Math.PI * 2.0 * i) / 18.0;
                    Location ringPt = session.dioramaCenter.clone().add(
                            Math.cos(a) * session.waveRadius, 0.85, Math.sin(a) * session.waveRadius);
                    w.spawnParticle(Particle.DUST, ringPt, 1, 0, 0, 0, 0, shadowDust);
                }
            }
        }

        for (MemoryNode node : session.nodes) {
            if (node.resolved) {
                if (arch == PuzzleArchetype.SANCTUARY_BEACON) {
                    w.spawnParticle(Particle.END_ROD, node.location.clone().add(0, 1.5, 0), 3, 0.3, 1.2, 0.3, 0.01);
                }
                continue;
            }

            // SHADOW_DUEL: Orbit phantoms gently around the diorama & occasionally lunge toward nearest fighter
            if (arch == PuzzleArchetype.SHADOW_DUEL) {
                double orbitAngle = node.baseAngle + (spinPhase * (node.index % 2 == 0 ? 1.0 : -0.85));
                double orbitRad = 3.6 + Math.sin(spinPhase + node.index) * 1.1;
                Location targetLoc = snapToSafeGround(session.dioramaCenter.clone().add(
                        Math.cos(orbitAngle) * orbitRad, 0, Math.sin(orbitAngle) * orbitRad));

                Player nearest = findNearestParticipant(session, targetLoc);
                if (nearest != null) {
                    Vector dir = nearest.getLocation().toVector().subtract(targetLoc.toVector());
                    if (dir.lengthSquared() > 0.01) targetLoc.setDirection(dir.normalize());
                }
                moveNodeEntities(node, targetLoc);
                w.spawnParticle(Particle.SOUL, targetLoc.clone().add(0, 1.0, 0), 3, 0.2, 0.35, 0.2, 0.02);
            }

            Location cTop = node.location.clone().add(0, 1.25, 0);
            if (arch == PuzzleArchetype.EMBER_PURGE) {
                w.spawnParticle(Particle.FLAME, cTop, 6, 0.25, 0.35, 0.25, 0.02);
                w.spawnParticle(Particle.LARGE_SMOKE, cTop, 3, 0.25, 0.4, 0.25, 0.02);
            } else if (arch == PuzzleArchetype.RESONANT_SEQUENCE) {
                if (node.index == session.sequenceCursor) {
                    w.spawnParticle(Particle.END_ROD, cTop, 5, 0.25, 0.45, 0.25, 0.02);
                } else {
                    w.spawnParticle(Particle.SOUL_FIRE_FLAME, cTop, 2, 0.15, 0.25, 0.15, 0.01);
                }
            } else if (arch == PuzzleArchetype.SANCTUARY_BEACON) {
                w.spawnParticle(Particle.SOUL_FIRE_FLAME, cTop, 4, 0.2, 0.35, 0.2, 0.01);
            }

            if (node.relicDisplay != null && node.relicDisplay.isValid()) {
                Location rotLoc = node.relicDisplay.getLocation();
                rotLoc.setYaw((rotLoc.getYaw() + 18.0f) % 360.0f);
                node.relicDisplay.teleport(rotLoc);
            }

            // Particle tether to center
            Vector dir = hub.toVector().subtract(cTop.toVector());
            Vector stepVec = dir.multiply(1.0 / 6.0);
            Location cursor = cTop.clone();
            for (int s = 0; s < 6; s++) {
                cursor.add(stepVec);
                w.spawnParticle(Particle.END_ROD, cursor, 1, 0, 0, 0, 0.0);
            }
        }
    }

    private void moveNodeEntities(MemoryNode node, Location newLoc) {
        node.location = newLoc;
        if (node.actorEntity != null && node.actorEntity.isValid()) {
            node.actorEntity.teleport(newLoc);
        }
        if (node.hitboxEntity != null && node.hitboxEntity.isValid()) {
            node.hitboxEntity.teleport(newLoc);
        }
        if (node.relicDisplay != null && node.relicDisplay.isValid()) {
            Location iconLoc = newLoc.clone().add(0, 2.05, 0);
            iconLoc.setYaw(node.relicDisplay.getLocation().getYaw());
            node.relicDisplay.teleport(iconLoc);
        }
        if (node.labelDisplay != null && node.labelDisplay.isValid()) {
            node.labelDisplay.teleport(newLoc.clone().add(0, 2.45, 0));
        }
    }

    private Player findNearestParticipant(ActiveFlashbackSession session, Location target) {
        Player best = null;
        double bestDist = Double.MAX_VALUE;
        for (UUID uid : session.participants.keySet()) {
            Player p = Bukkit.getPlayer(uid);
            if (p == null || !p.isOnline() || !p.getWorld().equals(target.getWorld())) continue;
            double d = p.getLocation().distanceSquared(target);
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    private void interactNode(ActiveFlashbackSession session, MemoryNode node, Player actor) {
        if (session == null || session.finished || node == null || node.resolved) return;
        long now = System.currentTimeMillis();
        if (now - node.lastHitMillis < 160L) return;
        node.lastHitMillis = now;

        PuzzleArchetype arch = session.variant.getArchetype();
        World w = node.location.getWorld();

        // Check Harmonic Sequence order constraint
        if (arch == PuzzleArchetype.RESONANT_SEQUENCE && node.index != session.sequenceCursor) {
            actor.playSound(actor.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.55f);
            actor.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 18, 0, false, false, false));
            actor.sendActionBar(ColorUtil.toComponent("&#EF4444✗ Out of sequence! Strike Seal #" + (session.sequenceCursor + 1) + " first!"));
            return;
        }

        node.hp = Math.max(0, node.hp - 1);
        if (node.hp <= 0) {
            node.resolved = true;
            if (arch == PuzzleArchetype.RESONANT_SEQUENCE) {
                session.sequenceCursor++;
            }

            if (node.hitboxEntity != null && node.hitboxEntity.isValid()) node.hitboxEntity.remove();
            if (node.actorEntity != null && node.actorEntity.isValid()) node.actorEntity.remove();
            if (arch != PuzzleArchetype.SANCTUARY_BEACON && node.relicDisplay != null && node.relicDisplay.isValid()) {
                node.relicDisplay.remove();
            } else if (node.relicDisplay != null && node.relicDisplay.isValid()) {
                node.relicDisplay.setGlowColorOverride(resolveNodeGlow(session, node));
            }

            // Refresh remaining node labels (especially RESONANT_SEQUENCE next-step indicator)
            for (MemoryNode n : session.nodes) {
                if (n.labelDisplay != null && n.labelDisplay.isValid()) {
                    n.labelDisplay.text(buildNodeLabelComponent(session, n));
                }
                if (n.relicDisplay != null && n.relicDisplay.isValid()) {
                    n.relicDisplay.setGlowColorOverride(resolveNodeGlow(session, n));
                }
            }

            if (w != null) {
                Location fx = node.location.clone().add(0, 1.2, 0);
                if (arch == PuzzleArchetype.EMBER_PURGE) {
                    w.playSound(fx, Sound.BLOCK_FIRE_EXTINGUISH, 1.3f, 1.1f);
                    w.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, fx, 24, 0.5, 0.6, 0.5, 0.04);
                } else if (arch == PuzzleArchetype.RESONANT_SEQUENCE) {
                    float pitch = 0.9f + (node.index * 0.28f);
                    w.playSound(fx, Sound.BLOCK_BELL_RESONATE, 1.4f, pitch);
                    w.playSound(fx, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.5f, pitch + 0.15f);
                } else if (arch == PuzzleArchetype.SHADOW_DUEL) {
                    playCustomSoundSafe(actor, "scenes:memory_sword_echo", 0.9f, 1.15f);
                    w.playSound(fx, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 1.35f);
                } else {
                    playCustomSoundSafe(actor, "ec_killeffects_sfx2:kill_fx.sound_wave_disperse", 0.9f, 1.2f);
                    w.playSound(fx, Sound.BLOCK_BEACON_ACTIVATE, 1.1f, 1.4f);
                }
                // Paper 1.21.9+ / 26.2 requires org.bukkit.Color data for Particle.FLASH
                w.spawnParticle(Particle.FLASH, fx, 1, 0, 0, 0, 0, Color.fromRGB(192, 132, 252));
                w.spawnParticle(Particle.END_ROD, fx, 28, 0.45, 0.65, 0.45, 0.08);
            }

            int solved = session.getResolvedCount();
            for (UUID uid : session.participants.keySet()) {
                Player p = Bukkit.getPlayer(uid);
                if (p != null && p.isOnline()) {
                    playCustomSoundSafe(p, "ec_killeffects_sfx3:kill_fx.mirror", 0.7f, 1.25f);
                    DCMessage.sendQuest(p, "&#A3E635Resolved " + session.variant.getNodeTitle()
                            + " &#FFFFFF(" + solved + "/3)&#F3E8FF!");
                }
            }

            if (solved >= 3) {
                finishSession(session, true);
            }
        } else {
            if (node.labelDisplay != null && node.labelDisplay.isValid()) {
                node.labelDisplay.text(buildNodeLabelComponent(session, node));
            }
            if (w != null) {
                Location fx = node.location.clone().add(0, 1.2, 0);
                playCustomSoundSafe(actor, "scenes:memory_sword_echo", 0.85f, 1.35f);
                w.playSound(fx, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.1f, 1.2f);
                w.spawnParticle(Particle.CRIT, fx, 16, 0.35, 0.45, 0.35, 0.08);
            }
        }
    }

    private void finishSession(ActiveFlashbackSession session, boolean allSolved) {
        if (session == null || session.finished) return;
        session.finished = true;
        if (session.loopTask != null) {
            session.loopTask.cancel();
            session.loopTask = null;
        }

        for (Entity e : session.spawnedEntities) {
            if (e != null && e.isValid()) {
                e.remove();
            }
        }
        session.spawnedEntities.clear();

        MemoryShardService shardSvc = (plugin.getNpcDialogueEngine() != null)
                ? plugin.getNpcDialogueEngine().getMemoryShardService()
                : null;

        List<UUID> uids = new ArrayList<>(session.participants.keySet());
        for (UUID uid : uids) {
            Player p = Bukkit.getPlayer(uid);
            restoreSingleParticipant(session, uid, true);
            if (p == null || !p.isOnline()) continue;

            if (!allSolved) {
                p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.9f, 0.7f);
                DCMessage.sendWarning(p, "Memory Rift faded before completion (&f"
                        + session.getResolvedCount() + "/3&#FDE047 resolved). Complete all 3 to claim this shard's permanent Sovereign Pierce.");
                continue;
            }

            boolean wasAlreadyUnlocked = plugin.getNpcDialogueEngine() != null
                    && plugin.getNpcDialogueEngine().isMemoryUnlocked(p, session.variant.getShardId());
            if (shardSvc != null) {
                shardSvc.unlockAndPlay(p, session.variant.getShardId());
            }

            int totalUnlocked = shardSvc != null ? shardSvc.getUnlockedCount(p) : 0;
            if (!wasAlreadyUnlocked && plugin.getDcXpService() != null) {
                plugin.getDcXpService().grantRawDcXp(p, 35, "Memory Archive: " + session.variant.getTitle());
            }

            double piercePct = totalUnlocked * 0.5;
            double heatPct = totalUnlocked * 0.25;
            p.sendMessage(ColorUtil.colorize("  &#C084FC┃ &7Corvus Memory Archive: " + buildPuzzleStrip(p)));
            p.sendMessage(ColorUtil.colorize("  &#A3E635┃ &7Permanent Archive Bonus: &#A3E635+" + formatArchivePercent(piercePct)
                    + "% Sovereign Pierce &8| &#38BDF8-" + formatArchivePercent(heatPct) + "% Heat Gain"));

            if (!wasAlreadyUnlocked && shardSvc != null && totalUnlocked >= PuzzleVariant.values().length) {
                if (plugin.getDcXpService() != null) {
                    plugin.getDcXpService().updateHighWatermark(p, "story_corvus_puzzle_8_8", 1, 150,
                            "Reconstructed All 8 Corvus Childhood Memory Pieces");
                }
                var mod = plugin.getItemModule();
                if (mod != null && mod.getItemRegistry() != null) {
                    ItemStack embers = mod.getItemRegistry().createItemStack("chrono_ember", 2);
                    ItemStack cat = mod.getItemRegistry().createItemStack("infusion_catalyst", 1);
                    if (embers != null) p.getInventory().addItem(embers).values().forEach(d -> p.getWorld().dropItemNaturally(p.getLocation(), d));
                    if (cat != null) p.getInventory().addItem(cat).values().forEach(d -> p.getWorld().dropItemNaturally(p.getLocation(), d));
                }
                DCMessage.sendQuest(p, "&#FDE047✦ Complete Memory Archive (8/8): &#FFFFFF+4% Sovereign Pierce, -2% Heat Gain & Forge Catalyst Cache unlocked!");
            }
        }

        if (session.lockedBoss != null && session.lockedBoss.isValid() && !session.lockedBoss.isDead()) {
            LivingEntity boss = session.lockedBoss;
            boss.removeScoreboardTag("emperor_dream_lock");

            if (allSolved) {
                applyEmperorMemoryStun(boss, 100);
            } else {
                boss.setAI(true);
            }
        }

        activeSessions.remove(session.sessionId);
    }

    private void applyEmperorMemoryStun(LivingEntity boss, int durationTicks) {
        boss.addScoreboardTag("frozen_stasis");
        boss.setAI(false);
        Location bLoc = boss.getLocation();
        World w = bLoc.getWorld();
        if (w == null) return;

        w.playSound(bLoc, Sound.ITEM_TRIDENT_THUNDER, 1.8f, 1.15f);
        w.playSound(bLoc, Sound.BLOCK_GLASS_BREAK, 1.8f, 0.65f);
        // Paper 1.21.9+ / 26.2 requires org.bukkit.Color data for Particle.FLASH
        w.spawnParticle(Particle.FLASH, bLoc.clone().add(0, 1.4, 0), 2, 0.2, 0.2, 0.2, 0, Color.fromRGB(192, 132, 252));
        w.spawnParticle(Particle.END_ROD, bLoc.clone().add(0, 1.4, 0), 40, 1.0, 1.2, 1.0, 0.1);

        TextDisplay stunBanner = w.spawn(bLoc.clone().add(0, 2.75, 0), TextDisplay.class, d -> {
            d.text(ColorUtil.toComponent("&#C084FC✦ MEMORY SHATTERED — SOVEREIGN STUNNED (5s) ✦\n&#A3E635+50% Mace & Melee Vulnerability"));
            d.setBillboard(Display.Billboard.CENTER);
            d.setSeeThrough(true);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(120, 15, 10, 25));
            d.addScoreboardTag(PUZZLE_ENT_TAG);
        });

        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(bLoc) <= 80.0 * 80.0) {
                DCMessage.sendQuest(p, "&#A3E635Memory Echo Resolved! &#FFFFFFThe Emperor is stunned by his own childhood memory for &#FDE0475 seconds&#FFFFFF!");
            }
        }

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 10;
                if (!boss.isValid() || boss.isDead() || ticks >= durationTicks) {
                    if (boss.isValid()) {
                        boss.removeScoreboardTag("frozen_stasis");
                        boss.setAI(true);
                    }
                    if (stunBanner.isValid()) {
                        stunBanner.remove();
                    }
                    cancel();
                    return;
                }
                Location cur = boss.getLocation().add(0, 1.2, 0);
                w.spawnParticle(Particle.SOUL_FIRE_FLAME, cur, 10, 0.7, 0.9, 0.7, 0.02);
                if (stunBanner.isValid()) {
                    stunBanner.teleport(boss.getLocation().add(0, 2.75, 0));
                }
            }
        }.runTaskTimer(plugin, 10L, 10L);
    }

    private void restoreSingleParticipant(ActiveFlashbackSession session, UUID uuid, boolean grantImmunity) {
        playerToSession.remove(uuid);
        PlayerSnapshot snap = session.participants.remove(uuid);
        Player p = Bukkit.getPlayer(uuid);
        if (p == null) {
            if (snap != null && snap.returnLocation() != null) {
                pendingDisconnectRestores.put(uuid, snap.returnLocation());
            }
            return;
        }

        p.setWorldBorder(null);
        p.hideBossBar(session.dreamBossBar);
        p.removePotionEffect(PotionEffectType.DARKNESS);
        p.removePotionEffect(PotionEffectType.BLINDNESS);
        p.removePotionEffect(PotionEffectType.NAUSEA);
        p.removePotionEffect(PotionEffectType.SLOW_FALLING);

        if (grantImmunity) {
            postReturnImmunityUntil.put(uuid, System.currentTimeMillis() + 3000L);
        }

        if (snap != null && snap.returnLocation() != null && snap.returnLocation().getWorld() != null) {
            p.setFallDistance(0f);
            p.teleport(snap.returnLocation());
            p.setAllowFlight(snap.wasAllowFlight());
            p.setFlying(snap.wasAllowFlight() && snap.wasFlying());
        }
    }

    public void shutdown() {
        for (ActiveFlashbackSession session : new ArrayList<>(activeSessions.values())) {
            finishSession(session, false);
        }
        activeSessions.clear();
        playerToSession.clear();
        purgeStrayPuzzleEntities();
    }

    public int purgeStrayPuzzleEntities() {
        int removed = 0;
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getScoreboardTags().contains(PUZZLE_ENT_TAG)) {
                    e.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onChainLeftClick(EntityDamageByEntityEvent event) {
        Entity victim = event.getEntity();
        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
        }
        if (attacker == null) return;

        if (handleNodeHitEntity(victim, attacker)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onChainRightClick(PlayerInteractEntityEvent event) {
        if (handleNodeHitEntity(event.getRightClicked(), event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onChainRightClickAt(PlayerInteractAtEntityEvent event) {
        if (handleNodeHitEntity(event.getRightClicked(), event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerProximityTrigger(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        String sid = playerToSession.get(p.getUniqueId());
        if (sid == null) return;

        ActiveFlashbackSession session = activeSessions.get(sid);
        if (session == null || session.finished) return;

        PuzzleArchetype arch = session.variant.getArchetype();
        boolean proximityAllowed = (arch == PuzzleArchetype.EMBER_PURGE || arch == PuzzleArchetype.SANCTUARY_BEACON)
                || p.isSprinting() || p.isGliding();
        if (!proximityAllowed) return;

        Location pLoc = p.getLocation();
        double hitRadiusSq = (arch == PuzzleArchetype.SANCTUARY_BEACON || arch == PuzzleArchetype.EMBER_PURGE)
                ? 4.84 : 2.25;
        for (MemoryNode node : session.nodes) {
            if (!node.resolved && node.location.getWorld().equals(pLoc.getWorld())
                    && node.location.distanceSquared(pLoc) <= hitRadiusSq) {
                interactNode(session, node, p);
            }
        }
    }

    private boolean handleNodeHitEntity(Entity entity, Player player) {
        if (entity == null || player == null) return false;
        for (String tag : entity.getScoreboardTags()) {
            if (tag.startsWith("dce_memory_chain:")) {
                String[] parts = tag.split(":");
                if (parts.length == 3) {
                    ActiveFlashbackSession session = activeSessions.get(parts[1]);
                    if (session != null && !session.finished) {
                        try {
                            int idx = Integer.parseInt(parts[2]);
                            if (idx >= 0 && idx < session.nodes.size()) {
                                interactNode(session, session.nodes.get(idx), player);
                                return true;
                            }
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onParticipantDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        UUID uid = p.getUniqueId();
        if (playerToSession.containsKey(uid)) {
            event.setCancelled(true);
            return;
        }
        Long immuneUntil = postReturnImmunityUntil.get(uid);
        if (immuneUntil != null) {
            if (System.currentTimeMillis() < immuneUntil) {
                event.setCancelled(true);
            } else {
                postReturnImmunityUntil.remove(uid);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLockedBossDamage(EntityDamageEvent event) {
        if (event.getEntity().getScoreboardTags().contains("emperor_dream_lock")) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        String sid = playerToSession.get(p.getUniqueId());
        if (sid != null) {
            ActiveFlashbackSession session = activeSessions.get(sid);
            if (session != null) {
                restoreSingleParticipant(session, p.getUniqueId(), false);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        p.setWorldBorder(null);
        Location pending = pendingDisconnectRestores.remove(p.getUniqueId());
        if (pending != null && pending.getWorld() != null) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) {
                    p.teleport(pending);
                }
            }, 5L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        String sid = playerToSession.get(p.getUniqueId());
        if (sid != null) {
            ActiveFlashbackSession session = activeSessions.get(sid);
            if (session != null) {
                restoreSingleParticipant(session, p.getUniqueId(), false);
            }
        }
    }

    private Location snapToSafeGround(Location base) {
        if (base == null || base.getWorld() == null) return base;
        World w = base.getWorld();
        int bx = base.getBlockX();
        int by = base.getBlockY();
        int bz = base.getBlockZ();

        for (int dy = 4; dy >= -6; dy--) {
            Block floor = w.getBlockAt(bx, by + dy - 1, bz);
            Block body = w.getBlockAt(bx, by + dy, bz);
            Block head = w.getBlockAt(bx, by + dy + 1, bz);
            if (floor.getType().isSolid() && body.isPassable() && head.isPassable()) {
                return new Location(w, base.getX(), by + dy, base.getZ(), base.getYaw(), base.getPitch());
            }
        }
        return base.clone();
    }

    private void playCustomSoundSafe(Player player, String soundKey, float volume, float pitch) {
        if (player == null || !player.isOnline()) return;
        try {
            player.playSound(player.getLocation(), soundKey, SoundCategory.MASTER, volume, pitch);
        } catch (Throwable ignored) {}
    }

    private Entity spawnTransientModel(String blueprintId, Location loc) {
        if (blueprintId == null || blueprintId.isBlank() || loc == null || loc.getWorld() == null) return null;
        ArmorStand stand = null;
        try {
            Class<?> apiClass = Class.forName("com.ticxo.modelengine.api.ModelEngineAPI");
            Method createModel = apiClass.getMethod("createActiveModel", String.class);
            Method getOrCreate = apiClass.getMethod("getOrCreateModeledEntity", Entity.class);

            Object activeModel = createModel.invoke(null, blueprintId);
            if (activeModel == null) return null;

            stand = (ArmorStand) loc.getWorld().spawnEntity(loc, EntityType.ARMOR_STAND);
            stand.setVisible(false);
            stand.setGravity(false);
            stand.setInvulnerable(true);
            stand.setBasePlate(false);
            stand.setRemoveWhenFarAway(false);
            stand.addScoreboardTag(PUZZLE_ENT_TAG);

            Object modeledEntity = getOrCreate.invoke(null, stand);
            if (modeledEntity == null) {
                stand.remove();
                return null;
            }
            Method setBaseVisible = modeledEntity.getClass().getMethod("setBaseEntityVisible", boolean.class);
            setBaseVisible.invoke(modeledEntity, false);

            for (Method m : modeledEntity.getClass().getMethods()) {
                if (m.getName().equals("addModel") && m.getParameterCount() == 2) {
                    m.invoke(modeledEntity, activeModel, true);
                    break;
                }
            }
            return stand;
        } catch (Throwable t) {
            if (stand != null && stand.isValid()) {
                stand.remove();
            }
            return null;
        }
    }

    public static String formatArchivePercent(double value) {
        String formatted = String.format(Locale.US, "%.2f", value);
        if (formatted.endsWith("00")) {
            return formatted.substring(0, formatted.length() - 3);
        }
        return formatted.endsWith("0") ? formatted.substring(0, formatted.length() - 1) : formatted;
    }
}
