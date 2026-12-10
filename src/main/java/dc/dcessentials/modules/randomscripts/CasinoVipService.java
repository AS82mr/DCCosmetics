package dc.dcessentials.modules.randomscripts;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector2;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.randomscripts.gui.CasinoConciergeGUI;
import net.citizensnpcs.api.event.NPCLeftClickEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Native VIP Casino Lounge guard, physical knockback enforcer, aristocratic VIP welcome
 * engine, and Citizens Concierge NPC (#858) controller. Replaces {@code casino_vip.sk}
 * cleanly without deprecated Skript region syntaxes.
 */
public class CasinoVipService implements Listener, CommandExecutor, TabCompleter {

    public enum Honorific {
        SIR("sir", "Sir", "At your service, Sir"),
        LADY("lady", "Lady", "Charmed as always, Lady"),
        BOSS("boss", "Boss", "The floor is yours, Boss"),
        HIGH_ROLLER("high_roller", "High Roller", "Champagne on ice, High Roller"),
        BARON("baron", "Baron", "Your table awaits, Baron"),
        YOUR_GRACE("your_grace", "Your Grace", "Stepping onto velvet, Your Grace");

        private final String id;
        private final String displayTitle;
        private final String welcomePhrase;

        Honorific(String id, String displayTitle, String welcomePhrase) {
            this.id = id;
            this.displayTitle = displayTitle;
            this.welcomePhrase = welcomePhrase;
        }

        public String id() { return id; }
        public String displayTitle() { return displayTitle; }
        public String welcomePhrase() { return welcomePhrase; }

        public Honorific next() {
            Honorific[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static Honorific fromId(String raw) {
            if (raw != null) {
                for (Honorific h : values()) {
                    if (h.id.equalsIgnoreCase(raw) || h.name().equalsIgnoreCase(raw)) {
                        return h;
                    }
                }
            }
            return SIR;
        }
    }

    public enum EntryAura {
        CHAMPAGNE_GOLD(
                "gold",
                "Champagne",
                "Champagne Gold",
                "&#FACC15",
                GuiHeadCatalog.DROP_GOLD_ORB,
                Color.fromRGB(250, 204, 21),
                Color.fromRGB(255, 243, 176)
        ),
        ROYAL_AMETHYST(
                "amethyst",
                "Amethyst",
                "Royal Amethyst",
                "&#C084FC",
                GuiHeadCatalog.DROP_AMETHYST_ORB,
                Color.fromRGB(192, 132, 252),
                Color.fromRGB(233, 213, 255)
        ),
        CRIMSON_VELVET(
                "crimson",
                "Crimson",
                "Crimson Velvet",
                "&#FB7185",
                GuiHeadCatalog.DROP_CRIMSON_ORB,
                Color.fromRGB(251, 113, 133),
                Color.fromRGB(253, 224, 71)
        ),
        SILENT(
                "silent",
                "Discreet",
                "Silent Entrance",
                "&#94A3B8",
                GuiHeadCatalog.DROP_SHADOW_ORB,
                Color.fromRGB(148, 163, 184),
                Color.fromRGB(100, 116, 139)
        );

        private final String id;
        private final String shortLabel;
        private final String fullName;
        private final String hexColor;
        private final String headTexture;
        private final Color dustPrimary;
        private final Color dustSecondary;

        EntryAura(String id, String shortLabel, String fullName, String hexColor,
                  String headTexture, Color dustPrimary, Color dustSecondary) {
            this.id = id;
            this.shortLabel = shortLabel;
            this.fullName = fullName;
            this.hexColor = hexColor;
            this.headTexture = headTexture;
            this.dustPrimary = dustPrimary;
            this.dustSecondary = dustSecondary;
        }

        public String id() { return id; }
        public String shortLabel() { return shortLabel; }
        public String fullName() { return fullName; }
        public String hexColor() { return hexColor; }
        public String headTexture() { return headTexture; }
        public Color dustPrimary() { return dustPrimary; }
        public Color dustSecondary() { return dustSecondary; }

        public EntryAura next() {
            EntryAura[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static EntryAura fromId(String raw) {
            if (raw != null) {
                for (EntryAura a : values()) {
                    if (a.id.equalsIgnoreCase(raw) || a.name().equalsIgnoreCase(raw)) {
                        return a;
                    }
                }
            }
            return CHAMPAGNE_GOLD;
        }
    }

    public enum ConciergeVenue {
        CASINO,
        CLUB
    }

    public enum ClubNickname {
        BABE("babe", "Babe", "Heyy Babe, your private booth is waiting"),
        GORGEOUS("gorgeous", "Gorgeous", "Looking dangerously good tonight, Gorgeous"),
        HANDSOME("handsome", "Handsome", "Smooth entrance as always, Handsome"),
        DARLING("darling", "Darling", "Save a dance for us, Darling"),
        KING("king", "King", "Bottles are popping for the King"),
        QUEEN("queen", "Queen", "All eyes on you tonight, Queen");

        private final String id;
        private final String displayTitle;
        private final String welcomePhrase;

        ClubNickname(String id, String displayTitle, String welcomePhrase) {
            this.id = id;
            this.displayTitle = displayTitle;
            this.welcomePhrase = welcomePhrase;
        }

        public String id() { return id; }
        public String displayTitle() { return displayTitle; }
        public String welcomePhrase() { return welcomePhrase; }

        public ClubNickname next() {
            ClubNickname[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static ClubNickname fromId(String raw) {
            if (raw != null) {
                for (ClubNickname n : values()) {
                    if (n.id.equalsIgnoreCase(raw) || n.name().equalsIgnoreCase(raw)) {
                        return n;
                    }
                }
            }
            return BABE;
        }
    }

    public enum ClubAura {
        NEON_ROSE(
                "neon_rose",
                "Neon Rose",
                "Neon Rose Spotlight",
                "&#EC4899",
                GuiHeadCatalog.DROP_CRIMSON_ORB,
                Color.fromRGB(236, 72, 153),
                Color.fromRGB(251, 207, 232)
        ),
        MIDNIGHT_MAGENTA(
                "magenta",
                "Magenta",
                "Midnight Magenta",
                "&#D946EF",
                GuiHeadCatalog.DROP_AMETHYST_ORB,
                Color.fromRGB(217, 70, 239),
                Color.fromRGB(244, 63, 94)
        ),
        VELVET_GOLD(
                "velvet_gold",
                "Velvet Gold",
                "Velvet Gold Glow",
                "&#F43F5E",
                GuiHeadCatalog.DROP_GOLD_ORB,
                Color.fromRGB(244, 63, 94),
                Color.fromRGB(250, 204, 21)
        ),
        LOWKEY(
                "lowkey",
                "Lowkey",
                "Lowkey Booth Entry",
                "&#94A3B8",
                GuiHeadCatalog.DROP_SHADOW_ORB,
                Color.fromRGB(148, 163, 184),
                Color.fromRGB(100, 116, 139)
        );

        private final String id;
        private final String shortLabel;
        private final String fullName;
        private final String hexColor;
        private final String headTexture;
        private final Color dustPrimary;
        private final Color dustSecondary;

        ClubAura(String id, String shortLabel, String fullName, String hexColor,
                 String headTexture, Color dustPrimary, Color dustSecondary) {
            this.id = id;
            this.shortLabel = shortLabel;
            this.fullName = fullName;
            this.hexColor = hexColor;
            this.headTexture = headTexture;
            this.dustPrimary = dustPrimary;
            this.dustSecondary = dustSecondary;
        }

        public String id() { return id; }
        public String shortLabel() { return shortLabel; }
        public String fullName() { return fullName; }
        public String hexColor() { return hexColor; }
        public String headTexture() { return headTexture; }
        public Color dustPrimary() { return dustPrimary; }
        public Color dustSecondary() { return dustSecondary; }

        public ClubAura next() {
            ClubAura[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static ClubAura fromId(String raw) {
            if (raw != null) {
                for (ClubAura a : values()) {
                    if (a.id.equalsIgnoreCase(raw) || a.name().equalsIgnoreCase(raw)) {
                        return a;
                    }
                }
            }
            return NEON_ROSE;
        }
    }

    public static class PlayerVipPrefs {
        private Honorific honorific = Honorific.SIR;
        private EntryAura entryAura = EntryAura.CHAMPAGNE_GOLD;
        private boolean loungeSpeed = true;
        private long lastElixirMillis = 0L;
        private String butlerStaffId = "";
        private String clubStaffId = "";
        private ClubNickname clubNickname = ClubNickname.BABE;
        private ClubAura clubAura = ClubAura.NEON_ROSE;
        private boolean clubSpeed = true;
        private long lastClubShotMillis = 0L;

        public Honorific honorific() { return honorific; }
        public void setHonorific(Honorific honorific) { this.honorific = honorific != null ? honorific : Honorific.SIR; }

        public EntryAura entryAura() { return entryAura; }
        public void setEntryAura(EntryAura entryAura) { this.entryAura = entryAura != null ? entryAura : EntryAura.CHAMPAGNE_GOLD; }

        public boolean loungeSpeed() { return loungeSpeed; }
        public void setLoungeSpeed(boolean loungeSpeed) { this.loungeSpeed = loungeSpeed; }

        public long lastElixirMillis() { return lastElixirMillis; }
        public void setLastElixirMillis(long lastElixirMillis) { this.lastElixirMillis = Math.max(0L, lastElixirMillis); }

        public String butlerStaffId() { return butlerStaffId; }
        public void setButlerStaffId(String butlerStaffId) { this.butlerStaffId = butlerStaffId != null ? butlerStaffId : ""; }

        public String clubStaffId() { return clubStaffId; }
        public void setClubStaffId(String clubStaffId) { this.clubStaffId = clubStaffId != null ? clubStaffId : ""; }

        public ClubNickname clubNickname() { return clubNickname; }
        public void setClubNickname(ClubNickname clubNickname) { this.clubNickname = clubNickname != null ? clubNickname : ClubNickname.BABE; }

        public ClubAura clubAura() { return clubAura; }
        public void setClubAura(ClubAura clubAura) { this.clubAura = clubAura != null ? clubAura : ClubAura.NEON_ROSE; }

        public boolean clubSpeed() { return clubSpeed; }
        public void setClubSpeed(boolean clubSpeed) { this.clubSpeed = clubSpeed; }

        public long lastClubShotMillis() { return lastClubShotMillis; }
        public void setLastClubShotMillis(long lastClubShotMillis) { this.lastClubShotMillis = Math.max(0L, lastClubShotMillis); }
    }

    private final DCCosmetics plugin;
    private final File configFile;
    private FileConfiguration config;

    private String regionName = "vip_casino";
    private String clubRegionName = "vip_club";
    private String regionWorld = "lowercity";
    private String vipPermission = "dragoncote.casino.vip";
    private String adminPermission = "dcessentials.admin";
    private int conciergeNpcId = 858;
    private int clubConciergeNpcId = 934;
    private double knockbackHorizontal = 0.95;
    private double knockbackVertical = 0.36;
    private long welcomeCooldownMs = 20_000L;
    private long elixirCooldownMs = 15L * 60_000L;

    private boolean elevatorEnabled = true;
    private long elevatorCrouchWindowMs = 650L;
    private long elevatorCooldownMs = 1100L;
    private double elevatorBridgeSplitY = 134.8;
    private int elevatorGroundMinY = 124;
    private int elevatorGroundMaxY = 134;
    private int elevatorVipMinY = 135;
    private int elevatorVipMaxY = 144;
    private int elevatorHorizontalMargin = 0;

    private String exitWorld = "lowercity";
    private double exitX = 140.5;
    private double exitY = 138.0;
    private double exitZ = 232.5;
    private float exitYaw = 180.0f;
    private float exitPitch = 0.0f;

    private final Map<UUID, PlayerVipPrefs> playerPrefs = new ConcurrentHashMap<>();
    private final Map<UUID, Location> lastSafeLocations = new ConcurrentHashMap<>();
    private final Map<UUID, Long> denyCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> welcomeCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> clubWelcomeCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> suppressCasinoCmdUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastCrouchPressMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> elevatorCooldownUntil = new ConcurrentHashMap<>();
    private final Set<UUID> testModePlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> insideLounge = ConcurrentHashMap.newKeySet();
    private final Set<UUID> insideClubLounge = ConcurrentHashMap.newKeySet();

    private Listener citizensBridgeListener;
    private CasinoConciergeGUI conciergeGuiListener;
    private BukkitTask sweepTask;
    private int sweepTickCounter = 0;

    public CasinoVipService(DCCosmetics plugin) {
        this.plugin = plugin;
        this.configFile = dc.dcessentials.core.util.PluginPaths.resolveConfigFile(
                plugin.getDataFolder(),
                dc.dcessentials.core.util.PluginPaths.DIR_EVENTS,
                "casino_vip.yml");
    }

    public void init() {
        loadConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        this.conciergeGuiListener = new CasinoConciergeGUI();
        Bukkit.getPluginManager().registerEvents(this.conciergeGuiListener, plugin);
        registerCitizensHookIfPresent();

        if (sweepTask != null) {
            sweepTask.cancel();
        }
        sweepTask = Bukkit.getScheduler().runTaskTimer(plugin, this::runSweepTick, 4L, 4L);
    }

    public void shutdown() {
        if (sweepTask != null) {
            sweepTask.cancel();
            sweepTask = null;
        }
        flushAllPlayerPrefsSync();
        saveConfig();
        HandlerList.unregisterAll(this);
        if (conciergeGuiListener != null) {
            HandlerList.unregisterAll(conciergeGuiListener);
            conciergeGuiListener = null;
        }
        if (citizensBridgeListener != null) {
            HandlerList.unregisterAll(citizensBridgeListener);
            citizensBridgeListener = null;
        }
        lastSafeLocations.clear();
        denyCooldowns.clear();
        welcomeCooldowns.clear();
        suppressCasinoCmdUntil.clear();
        lastCrouchPressMs.clear();
        elevatorCooldownUntil.clear();
        testModePlayers.clear();
        insideLounge.clear();
    }

    private void registerCitizensHookIfPresent() {
        if (citizensBridgeListener != null) {
            HandlerList.unregisterAll(citizensBridgeListener);
            citizensBridgeListener = null;
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
            citizensBridgeListener = new CitizensBridgeListener();
            Bukkit.getPluginManager().registerEvents(citizensBridgeListener, plugin);
        }
    }

    public void loadConfig() {
        if (!configFile.exists()) {
            writeDefaultConfig();
        }
        config = YamlConfiguration.loadConfiguration(configFile);

        regionName = config.getString("settings.region-name", "vip_casino");
        clubRegionName = config.getString("settings.club-region-name", "vip_club");
        regionWorld = config.getString("settings.region-world", "lowercity");
        vipPermission = config.getString("settings.vip-permission", "dragoncote.casino.vip");
        adminPermission = config.getString("settings.admin-permission", "dcessentials.admin");
        conciergeNpcId = config.getInt("settings.concierge-npc-id", 858);
        clubConciergeNpcId = config.getInt("settings.club-concierge-npc-id", 934);
        knockbackHorizontal = Math.max(0.25, Math.min(2.5, config.getDouble("settings.knockback.horizontal", 0.95)));
        knockbackVertical = Math.max(0.10, Math.min(1.0, config.getDouble("settings.knockback.vertical", 0.36)));
        welcomeCooldownMs = Math.max(2, config.getInt("settings.welcome-cooldown-seconds", 20)) * 1000L;
        elixirCooldownMs = Math.max(1, config.getInt("settings.elixir-cooldown-minutes", 15)) * 60_000L;

        elevatorEnabled = config.getBoolean("settings.elevator.enabled", true);
        elevatorCrouchWindowMs = Math.max(250L, Math.min(2000L, config.getLong("settings.elevator.double-crouch-window-ms", 650L)));
        elevatorCooldownMs = Math.max(300L, Math.min(5000L, config.getLong("settings.elevator.cooldown-ms", 1100L)));
        elevatorBridgeSplitY = config.getDouble("settings.elevator.bridge-split-y", 134.8);
        elevatorGroundMinY = config.getInt("settings.elevator.ground-min-y", 124);
        elevatorGroundMaxY = config.getInt("settings.elevator.ground-max-y", 134);
        elevatorVipMinY = config.getInt("settings.elevator.vip-min-y", 135);
        elevatorVipMaxY = config.getInt("settings.elevator.vip-max-y", 144);
        elevatorHorizontalMargin = Math.max(0, Math.min(3, config.getInt("settings.elevator.horizontal-margin", 0)));

        exitWorld = config.getString("settings.exit.world", "lowercity");
        exitX = config.getDouble("settings.exit.x", 140.5);
        exitY = config.getDouble("settings.exit.y", 138.0);
        exitZ = config.getDouble("settings.exit.z", 232.5);
        exitYaw = (float) config.getDouble("settings.exit.yaw", 180.0);
        exitPitch = (float) config.getDouble("settings.exit.pitch", 0.0);

        playerPrefs.clear();
        var db = plugin.getDatabaseManager();
        if (db != null) {
            for (var entry : db.loadAllCasinoVipPlayersSync().entrySet()) {
                var rec = entry.getValue();
                PlayerVipPrefs prefs = new PlayerVipPrefs();
                prefs.setHonorific(Honorific.fromId(rec.honorific()));
                prefs.setEntryAura(EntryAura.fromId(rec.aura()));
                prefs.setLoungeSpeed(rec.loungeSpeed());
                prefs.setLastElixirMillis(rec.lastElixirMillis());
                prefs.setButlerStaffId(rec.butlerStaffId());
                prefs.setClubStaffId(rec.clubStaffId());
                prefs.setClubNickname(ClubNickname.fromId(rec.clubNickname()));
                prefs.setClubAura(ClubAura.fromId(rec.clubAura()));
                prefs.setClubSpeed(rec.clubSpeed());
                prefs.setLastClubShotMillis(rec.lastClubShotMillis());
                playerPrefs.put(entry.getKey(), prefs);
            }
        }

        // One-time migration of legacy YAML 'players:' data into unified database
        ConfigurationSection playersSec = config.getConfigurationSection("players");
        if (playersSec != null) {
            int migrated = 0;
            for (String key : playersSec.getKeys(false)) {
                try {
                    UUID uid = UUID.fromString(key);
                    ConfigurationSection ps = playersSec.getConfigurationSection(key);
                    if (ps == null) continue;
                    PlayerVipPrefs prefs = playerPrefs.computeIfAbsent(uid, k -> new PlayerVipPrefs());
                    prefs.setHonorific(Honorific.fromId(ps.getString("honorific", prefs.honorific().id())));
                    prefs.setEntryAura(EntryAura.fromId(ps.getString("aura", prefs.entryAura().id())));
                    prefs.setLoungeSpeed(ps.getBoolean("lounge-speed", prefs.loungeSpeed()));
                    prefs.setLastElixirMillis(Math.max(prefs.lastElixirMillis(), ps.getLong("last-elixir", 0L)));
                    if (db != null) {
                        db.saveCasinoVipPlayer(uid, prefs.honorific().id(), prefs.entryAura().id(),
                                prefs.loungeSpeed(), prefs.lastElixirMillis(), prefs.butlerStaffId(), prefs.clubStaffId(),
                                prefs.clubNickname().id(), prefs.clubAura().id(), prefs.clubSpeed(), prefs.lastClubShotMillis(), true);
                    }
                    migrated++;
                } catch (IllegalArgumentException ignored) {}
            }
            config.set("players", null);
            saveConfig();
            if (migrated > 0) {
                plugin.getLogger().info("[CasinoVIP] Migrated " + migrated + " VIP guest preference record(s) from casino_vip.yml into unified database.");
            }
        }
    }

    private void writeDefaultConfig() {
        configFile.getParentFile().mkdirs();
        FileConfiguration def = new YamlConfiguration();
        def.set("settings.region-name", regionName);
        def.set("settings.club-region-name", clubRegionName);
        def.set("settings.region-world", regionWorld);
        def.set("settings.vip-permission", vipPermission);
        def.set("settings.admin-permission", adminPermission);
        def.set("settings.concierge-npc-id", conciergeNpcId);
        def.set("settings.club-concierge-npc-id", clubConciergeNpcId);
        def.set("settings.knockback.horizontal", knockbackHorizontal);
        def.set("settings.knockback.vertical", knockbackVertical);
        def.set("settings.welcome-cooldown-seconds", 20);
        def.set("settings.elixir-cooldown-minutes", 15);
        def.set("settings.elevator.enabled", elevatorEnabled);
        def.set("settings.elevator.double-crouch-window-ms", elevatorCrouchWindowMs);
        def.set("settings.elevator.cooldown-ms", elevatorCooldownMs);
        def.set("settings.elevator.bridge-split-y", elevatorBridgeSplitY);
        def.set("settings.elevator.ground-min-y", elevatorGroundMinY);
        def.set("settings.elevator.ground-max-y", elevatorGroundMaxY);
        def.set("settings.elevator.vip-min-y", elevatorVipMinY);
        def.set("settings.elevator.vip-max-y", elevatorVipMaxY);
        def.set("settings.elevator.horizontal-margin", elevatorHorizontalMargin);
        def.set("settings.exit.world", exitWorld);
        def.set("settings.exit.x", exitX);
        def.set("settings.exit.y", exitY);
        def.set("settings.exit.z", exitZ);
        def.set("settings.exit.yaw", exitYaw);
        def.set("settings.exit.pitch", exitPitch);
        try {
            def.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoVIP] Could not create Events/casino_vip.yml: " + e.getMessage());
        }
    }

    public void saveConfig() {
        if (config == null) {
            config = new YamlConfiguration();
        }
        config.set("settings.exit.world", exitWorld);
        config.set("settings.exit.x", exitX);
        config.set("settings.exit.y", exitY);
        config.set("settings.exit.z", exitZ);
        config.set("settings.exit.yaw", exitYaw);
        config.set("settings.exit.pitch", exitPitch);
        config.set("players", null);

        try {
            config.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoVIP] Could not save Events/casino_vip.yml: " + e.getMessage());
        }
    }

    public void savePlayerPrefs(UUID playerId) {
        if (playerId == null) return;
        PlayerVipPrefs prefs = playerPrefs.get(playerId);
        var db = plugin.getDatabaseManager();
        if (prefs != null && db != null) {
            db.saveCasinoVipPlayer(playerId, prefs.honorific().id(), prefs.entryAura().id(),
                    prefs.loungeSpeed(), prefs.lastElixirMillis(), prefs.butlerStaffId(), prefs.clubStaffId(),
                    prefs.clubNickname().id(), prefs.clubAura().id(), prefs.clubSpeed(), prefs.lastClubShotMillis(), false);
        }
    }

    private void flushAllPlayerPrefsSync() {
        var db = plugin.getDatabaseManager();
        if (db == null) return;
        for (Map.Entry<UUID, PlayerVipPrefs> entry : playerPrefs.entrySet()) {
            PlayerVipPrefs p = entry.getValue();
            db.saveCasinoVipPlayer(entry.getKey(), p.honorific().id(), p.entryAura().id(),
                    p.loungeSpeed(), p.lastElixirMillis(), p.butlerStaffId(), p.clubStaffId(),
                    p.clubNickname().id(), p.clubAura().id(), p.clubSpeed(), p.lastClubShotMillis(), true);
        }
    }

    public PlayerVipPrefs getPrefs(UUID playerId) {
        return playerPrefs.computeIfAbsent(playerId, k -> new PlayerVipPrefs());
    }

    public boolean isAuthorized(Player player) {
        if (player == null) return false;
        if (testModePlayers.contains(player.getUniqueId())) {
            return false;
        }
        return player.hasPermission(vipPermission)
                || player.hasPermission(adminPermission)
                || player.isOp();
    }

    public boolean isInTestMode(UUID playerId) {
        return testModePlayers.contains(playerId);
    }

    public boolean toggleTestMode(Player player) {
        UUID uid = player.getUniqueId();
        if (testModePlayers.remove(uid)) {
            return false;
        }
        testModePlayers.add(uid);
        insideLounge.remove(uid);
        insideClubLounge.remove(uid);
        return true;
    }

    public boolean isInVipZone(Location loc) {
        return isInRegion(loc, regionName);
    }

    public boolean isInClubZone(Location loc) {
        if (clubRegionName == null || clubRegionName.isBlank() || clubRegionName.equalsIgnoreCase(regionName)) {
            return false;
        }
        return isInRegion(loc, clubRegionName);
    }

    public boolean isInRestrictedVipZone(Location loc) {
        return isInVipZone(loc) || isInClubZone(loc);
    }

    private boolean isInRegion(Location loc, String targetRegion) {
        if (targetRegion == null || targetRegion.isBlank() || loc == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equalsIgnoreCase(regionWorld)) return false;
        if (!Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) return false;
        try {
            com.sk89q.worldedit.util.Location weLoc = BukkitAdapter.adapt(loc);
            ApplicableRegionSet regions = WorldGuard.getInstance()
                    .getPlatform()
                    .getRegionContainer()
                    .createQuery()
                    .getApplicableRegions(weLoc);
            for (ProtectedRegion region : regions) {
                if (region.getId().equalsIgnoreCase(targetRegion)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public Location getExitLocation(@Nullable Player referencePlayer) {
        World w = Bukkit.getWorld(exitWorld);
        if (w == null) {
            w = Bukkit.getWorld(regionWorld);
        }
        if (w == null && referencePlayer != null) {
            w = referencePlayer.getWorld();
        }
        return new Location(w, exitX, exitY, exitZ, exitYaw, exitPitch);
    }

    // -------------------------------------------------------------------------
    // Periodic Sweep, Safe Spot Tracking & VIP Perk Maintenance
    // -------------------------------------------------------------------------

    private void runSweepTick() {
        sweepTickCounter++;
        boolean refreshBuff = (sweepTickCounter % 12 == 0);

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline()) continue;
            UUID uid = player.getUniqueId();
            Location loc = player.getLocation();

            if (!player.getWorld().getName().equalsIgnoreCase(regionWorld)) {
                insideClubLounge.remove(uid);
                if (insideLounge.remove(uid)) {
                    removeLoungeSpeedIfManaged(player);
                }
                continue;
            }

            boolean inCasino = isInVipZone(loc);
            boolean inClub = isInClubZone(loc);
            boolean inAnyVip = inCasino || inClub;

            if (inAnyVip && !isAuthorized(player)) {
                insideLounge.remove(uid);
                insideClubLounge.remove(uid);
                ejectPlayerWithKnockback(player, loc, null, true);
                continue;
            }

            if (inCasino) {
                boolean entered = insideLounge.add(uid);
                PlayerVipPrefs prefs = getPrefs(uid);
                if (entered) {
                    onVipEntered(player, prefs);
                } else if (refreshBuff) {
                    syncLoungeSpeed(player, prefs);
                }
            } else {
                insideLounge.remove(uid);
            }

            if (inClub) {
                boolean enteredClub = insideClubLounge.add(uid);
                PlayerVipPrefs prefs = getPrefs(uid);
                if (enteredClub) {
                    onClubEntered(player, prefs);
                } else if (refreshBuff) {
                    syncLoungeSpeed(player, prefs);
                }
            } else {
                insideClubLounge.remove(uid);
            }

            if (!inAnyVip) {
                lastSafeLocations.put(uid, loc.clone());
                removeLoungeSpeedIfManaged(player);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Movement, Teleport & Login Enforcement
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || from.getWorld() == null) return;
        if (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ()) {
            return;
        }
        if (!to.getWorld().getName().equalsIgnoreCase(regionWorld)) {
            return;
        }

        Player player = event.getPlayer();
        boolean toCasino = isInVipZone(to);
        boolean toClub = isInClubZone(to);
        boolean toRestricted = toCasino || toClub;
        boolean fromRestricted = from.getWorld().getName().equalsIgnoreCase(regionWorld) && isInRestrictedVipZone(from);

        if (toRestricted) {
            if (!isAuthorized(player)) {
                if (!fromRestricted) {
                    Location safeFrom = from.clone();
                    safeFrom.setYaw(to.getYaw());
                    safeFrom.setPitch(to.getPitch());
                    event.setTo(safeFrom);
                    dismountAndStopGliding(player);
                    applyKnockbackImpulse(player, computeOutwardVector(player, to, safeFrom));
                    notifyDeny(player);
                } else {
                    ejectPlayerWithKnockback(player, to, null, true);
                }
                return;
            }

            if (toCasino && insideLounge.add(player.getUniqueId())) {
                onVipEntered(player, getPrefs(player.getUniqueId()));
            }
            if (toClub && insideClubLounge.add(player.getUniqueId())) {
                onClubEntered(player, getPrefs(player.getUniqueId()));
            }
        } else {
            lastSafeLocations.put(player.getUniqueId(), to.clone());
            boolean leftAny = insideLounge.remove(player.getUniqueId()) | insideClubLounge.remove(player.getUniqueId());
            if (fromRestricted && leftAny) {
                removeLoungeSpeedIfManaged(player);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleMove(VehicleMoveEvent event) {
        Location to = event.getTo();
        if (to.getWorld() == null || !to.getWorld().getName().equalsIgnoreCase(regionWorld)) return;
        if (!isInRestrictedVipZone(to)) return;

        for (var passenger : new ArrayList<>(event.getVehicle().getPassengers())) {
            if (passenger instanceof Player player && !isAuthorized(player)) {
                ejectPlayerWithKnockback(player, to, event.getFrom(), true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Location to = event.getTo();
        if (to == null || to.getWorld() == null) return;

        Player player = event.getPlayer();
        if (!to.getWorld().getName().equalsIgnoreCase(regionWorld)) {
            boolean removed = insideLounge.remove(player.getUniqueId()) | insideClubLounge.remove(player.getUniqueId());
            if (removed) {
                Bukkit.getScheduler().runTask(plugin, () -> removeLoungeSpeedIfManaged(player));
            }
            return;
        }

        if (isInRestrictedVipZone(to)) {
            if (!isAuthorized(player)) {
                event.setCancelled(true);
                dismountAndStopGliding(player);
                applyKnockbackImpulse(player, computeOutwardVector(player, to, player.getLocation()));
                notifyDeny(player);
                return;
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline() || !isAuthorized(player)) return;
                Location cur = player.getLocation();
                if (isInVipZone(cur) && insideLounge.add(player.getUniqueId())) {
                    onVipEntered(player, getPrefs(player.getUniqueId()));
                }
                if (isInClubZone(cur) && insideClubLounge.add(player.getUniqueId())) {
                    onClubEntered(player, getPrefs(player.getUniqueId()));
                }
            }, 2L);
        } else {
            boolean removed = insideLounge.remove(player.getUniqueId()) | insideClubLounge.remove(player.getUniqueId());
            if (removed) {
                Bukkit.getScheduler().runTask(plugin, () -> removeLoungeSpeedIfManaged(player));
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            Location loc = player.getLocation();
            if (!isInRestrictedVipZone(loc)) return;
            if (!isAuthorized(player)) {
                lastSafeLocations.remove(player.getUniqueId());
                ejectPlayerWithKnockback(player, loc, null, true);
            } else {
                if (isInVipZone(loc) && insideLounge.add(player.getUniqueId())) {
                    onVipEntered(player, getPrefs(player.getUniqueId()));
                }
                if (isInClubZone(loc) && insideClubLounge.add(player.getUniqueId())) {
                    onClubEntered(player, getPrefs(player.getUniqueId()));
                }
            }
        }, 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        lastSafeLocations.remove(uid);
        denyCooldowns.remove(uid);
        welcomeCooldowns.remove(uid);
        clubWelcomeCooldowns.remove(uid);
        suppressCasinoCmdUntil.remove(uid);
        lastCrouchPressMs.remove(uid);
        elevatorCooldownUntil.remove(uid);
        testModePlayers.remove(uid);
        insideLounge.remove(uid);
        insideClubLounge.remove(uid);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerToggleSneak(PlayerToggleSneakEvent event) {
        if (!elevatorEnabled || !event.isSneaking()) return;
        Player player = event.getPlayer();
        if (player.isFlying() || player.isInsideVehicle()) return;

        Location loc = player.getLocation();
        World w = loc.getWorld();
        if (w == null || !w.getName().equalsIgnoreCase(regionWorld)) return;
        if (!isAuthorized(player)) return;

        UUID uid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long cdUntil = elevatorCooldownUntil.get(uid);
        if (cdUntil != null && now < cdUntil) return;

        ProtectedRegion vipRegion = getRegionByName(w, regionName);
        ProtectedRegion clubRegion = getRegionByName(w, clubRegionName);
        boolean inVipScope = vipRegion != null && (isInVipZone(loc)
                || isColumnInVipFootprint(w, loc.getBlockX(), loc.getBlockZ(), vipRegion, elevatorHorizontalMargin));
        boolean inClubScope = clubRegion != null && (isInClubZone(loc)
                || isColumnInVipFootprint(w, loc.getBlockX(), loc.getBlockZ(), clubRegion, elevatorHorizontalMargin));
        if (!inVipScope && !inClubScope) {
            return;
        }

        Long prevTap = lastCrouchPressMs.get(uid);
        long windowMs = Math.max(elevatorCrouchWindowMs, 850L);
        if (prevTap == null || (now - prevTap) > windowMs) {
            lastCrouchPressMs.put(uid, now);
            return;
        }
        lastCrouchPressMs.remove(uid);

        ElevatorResult dest = null;
        if (inVipScope) {
            dest = findElevatorDestination(loc, vipRegion, false);
        }
        if (dest == null && inClubScope) {
            dest = findElevatorDestination(loc, clubRegion, true);
        }
        if (dest == null) {
            player.sendActionBar(ColorUtil.toComponent("&#94A3B8VIP Elevator: No clear landing spot directly "
                    + (loc.getY() < elevatorBridgeSplitY ? "above" : "below") + "."));
            return;
        }

        elevatorCooldownUntil.put(uid, now + elevatorCooldownMs);
        dismountAndStopGliding(player);
        player.setFallDistance(0.0f);

        Location origin = loc.clone();
        playElevatorParticles(origin, getPrefs(uid), dest.ascending());

        player.teleport(dest.destination(), PlayerTeleportEvent.TeleportCause.PLUGIN);
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0.0, dest.ascending() ? 0.08 : 0.0, 0.0));

        playElevatorArrivalEffects(player, dest.destination(), getPrefs(uid), dest.ascending());
    }

    private record ElevatorResult(boolean ascending, Location destination) {}

    private @Nullable ProtectedRegion getVipRegion(@Nullable World world) {
        return getRegionByName(world, regionName);
    }

    private @Nullable ProtectedRegion getRegionByName(@Nullable World world, @Nullable String name) {
        if (name == null || name.isBlank() || world == null || !world.getName().equalsIgnoreCase(regionWorld)) return null;
        if (!Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) return null;
        try {
            RegionManager rm = WorldGuard.getInstance()
                    .getPlatform()
                    .getRegionContainer()
                    .get(BukkitAdapter.adapt(world));
            return rm != null ? rm.getRegion(name) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private boolean isColumnInVipFootprint(World world, int bx, int bz, @Nullable ProtectedRegion vipRegion, int margin) {
        if (vipRegion == null) return false;
        for (int dx = -margin; dx <= margin; dx++) {
            for (int dz = -margin; dz <= margin; dz++) {
                if (vipRegion.contains(BlockVector2.at(bx + dx, bz + dz))) {
                    return true;
                }
            }
        }
        return false;
    }

    private @Nullable ElevatorResult findElevatorDestination(Location loc, ProtectedRegion targetRegion, boolean dynamicBounds) {
        World world = loc.getWorld();
        if (world == null || targetRegion == null) return null;

        int bx = loc.getBlockX();
        int bz = loc.getBlockZ();
        double py = loc.getY();

        int regMinY = targetRegion.getMinimumPoint().y();
        int regMaxY = targetRegion.getMaximumPoint().y();
        double splitY = dynamicBounds ? (regMinY - 0.2) : Math.min(elevatorBridgeSplitY, regMinY - 0.2);
        if (!dynamicBounds && regMinY >= elevatorVipMinY && regMinY <= elevatorVipMaxY) {
            splitY = elevatorBridgeSplitY;
        }
        int upMinY = dynamicBounds ? regMinY : Math.max(elevatorVipMinY, regMinY);
        int upMaxY = dynamicBounds ? Math.max(regMinY + 6, Math.min(regMaxY, regMinY + 12)) : Math.max(elevatorVipMaxY, regMinY + 6);
        int downMinY = dynamicBounds ? Math.max(world.getMinHeight() + 2, regMinY - 14) : Math.min(elevatorGroundMinY, regMinY - 12);
        int downMaxY = dynamicBounds ? (regMinY - 1) : Math.min(elevatorGroundMaxY, regMinY - 1);

        if (py < splitY) {
            if (py < downMinY - 2.0) return null;
            if (!isColumnInVipFootprint(world, bx, bz, targetRegion, elevatorHorizontalMargin)) return null;
            Location dest = findSafeSurfaceInRange(world, loc, bx, bz,
                    upMinY, upMaxY, true, true, targetRegion);
            return dest != null ? new ElevatorResult(true, dest) : null;
        } else {
            if (py > Math.max(regMaxY, upMaxY) + 2.5) return null;
            if (!targetRegion.contains(bx, (int) Math.floor(py), bz)
                    && !isColumnInVipFootprint(world, bx, bz, targetRegion, elevatorHorizontalMargin)) {
                return null;
            }
            int topDownStart = Math.min(downMaxY, (int) Math.floor(py) - 2);
            if (topDownStart < downMinY) return null;
            Location dest = findSafeSurfaceInRange(world, loc, bx, bz,
                    downMinY, topDownStart, false, false, targetRegion);
            return dest != null ? new ElevatorResult(false, dest) : null;
        }
    }

    private @Nullable Location findSafeSurfaceInRange(World world, Location origin, int baseX, int baseZ,
                                                       int minY, int maxY, boolean bottomUp,
                                                       boolean mustBeInVipZone, ProtectedRegion vipRegion) {
        List<int[]> offsets = new ArrayList<>();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if ((dx * dx + dz * dz) <= 5) {
                    offsets.add(new int[]{dx, dz});
                }
            }
        }
        offsets.sort(Comparator.comparingInt(a -> a[0] * a[0] + a[1] * a[1]));

        double rawFracX = origin.getX() - Math.floor(origin.getX());
        double rawFracZ = origin.getZ() - Math.floor(origin.getZ());
        double clampedFracX = Math.max(0.28, Math.min(0.72, rawFracX));
        double clampedFracZ = Math.max(0.28, Math.min(0.72, rawFracZ));

        for (int[] off : offsets) {
            int tx = baseX + off[0];
            int tz = baseZ + off[1];
            if (mustBeInVipZone && !vipRegion.contains(BlockVector2.at(tx, tz))) {
                continue;
            }
            boolean exactCol = (off[0] == 0 && off[1] == 0);
            double lx = tx + (exactCol ? clampedFracX : 0.5);
            double lz = tz + (exactCol ? clampedFracZ : 0.5);

            if (bottomUp) {
                for (int y = minY; y <= maxY; y++) {
                    Location cand = tryLandingAt(world, tx, y, tz, lx, lz, origin.getYaw(), origin.getPitch(),
                            mustBeInVipZone, vipRegion);
                    if (cand != null) return cand;
                }
            } else {
                for (int y = maxY; y >= minY; y--) {
                    Location cand = tryLandingAt(world, tx, y, tz, lx, lz, origin.getYaw(), origin.getPitch(),
                            false, vipRegion);
                    if (cand != null) return cand;
                }
            }
        }
        return null;
    }

    private @Nullable Location tryLandingAt(World world, int bx, int y, int bz, double x, double z,
                                            float yaw, float pitch, boolean mustBeInVipZone, ProtectedRegion vipRegion) {
        if (y <= world.getMinHeight() + 1 || y >= world.getMaxHeight() - 2) return null;
        if (mustBeInVipZone && !vipRegion.contains(bx, y, bz) && !vipRegion.contains(bx, y + 1, bz)) {
            return null;
        }
        Block feet = world.getBlockAt(bx, y, bz);
        Block head = feet.getRelative(BlockFace.UP);
        Block below = feet.getRelative(BlockFace.DOWN);
        if (!isElevatorPassable(feet) || !isElevatorPassable(head)) return null;
        if (!below.getType().isSolid() && !below.getType().name().endsWith("_CARPET")) return null;

        double landY = y;
        if (feet.getType().name().endsWith("_CARPET")) {
            landY = y + 0.0625;
        } else {
            double boxMaxY = below.getBoundingBox().getMaxY();
            if (boxMaxY >= y - 0.99 && boxMaxY <= y) {
                landY = boxMaxY;
            }
        }

        // Skip spots occupied by sofas, tables, or slot-machine hitboxes
        Location center = new Location(world, x, landY + 0.85, z);
        for (Entity e : world.getNearbyEntities(center, 0.38, 0.65, 0.38)) {
            if (e instanceof Player || e.hasMetadata("NPC")) continue;
            if (e.getType() == EntityType.INTERACTION) return null;
            if (e instanceof ArmorStand as && !as.isMarker()) return null;
        }
        return new Location(world, x, landY, z, yaw, pitch);
    }

    private static boolean isElevatorPassable(Block b) {
        if (b == null) return false;
        Material m = b.getType();
        if (m.isAir() || b.isPassable()) return true;
        String name = m.name();
        return name.endsWith("_CARPET") || name.endsWith("_PRESSURE_PLATE")
                || name.contains("BANNER") || name.contains("SIGN");
    }

    private void playElevatorParticles(Location loc, PlayerVipPrefs prefs, boolean ascending) {
        World w = loc.getWorld();
        if (w == null || prefs.entryAura() == EntryAura.SILENT) return;
        Particle.DustOptions dust = new Particle.DustOptions(
                ascending ? prefs.entryAura().dustPrimary() : Color.fromRGB(56, 189, 248), 1.15f);
        for (int i = 0; i < 12; i++) {
            double ang = (Math.PI * 2.0 / 12.0) * i;
            w.spawnParticle(Particle.DUST,
                    loc.getX() + Math.cos(ang) * 0.65,
                    loc.getY() + (ascending ? i * 0.14 : 1.7 - i * 0.12),
                    loc.getZ() + Math.sin(ang) * 0.65,
                    1, 0, 0, 0, 0, dust);
        }
    }

    private void playElevatorArrivalEffects(Player player, Location dest, PlayerVipPrefs prefs, boolean ascending) {
        playElevatorParticles(dest, prefs, ascending);
        if (ascending) {
            player.playSound(dest, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.85f, 1.35f);
            player.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.4f, 1.35f);
            player.sendActionBar(ColorUtil.toComponent("&#FACC15▲ &#FDE68AElevating to &#FFFFFFVIP Lounge"));
        } else {
            player.playSound(dest, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.75f, 0.9f);
            player.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.4f, 0.9f);
            player.sendActionBar(ColorUtil.toComponent("&#38BDF8▼ &#BAE6FDDescending to &#FFFFFFCasino Floor"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        Long until = suppressCasinoCmdUntil.get(uid);
        if (until == null) return;
        if (System.currentTimeMillis() > until) {
            suppressCasinoCmdUntil.remove(uid);
            return;
        }
        String msg = event.getMessage().trim().toLowerCase(Locale.ROOT);
        if (msg.equals("/casino menu") || msg.equals("/vegas:casino menu") || msg.equals("casino menu")) {
            event.setCancelled(true);
            suppressCasinoCmdUntil.remove(uid);
        }
    }

    // -------------------------------------------------------------------------
    // Physical Knockback, Refusal & VIP Welcome Effects
    // -------------------------------------------------------------------------

    private void dismountAndStopGliding(Player player) {
        if (player.isInsideVehicle()) {
            player.leaveVehicle();
        }
        if (player.isGliding()) {
            player.setGliding(false);
        }
    }

    private void ejectPlayerWithKnockback(Player player, Location curLoc, @Nullable Location safeHint, boolean withTeleport) {
        dismountAndStopGliding(player);

        UUID uid = player.getUniqueId();
        Location safe = (safeHint != null && !isInRestrictedVipZone(safeHint)) ? safeHint.clone() : lastSafeLocations.get(uid);
        if (safe == null || safe.getWorld() == null
                || !safe.getWorld().getName().equalsIgnoreCase(regionWorld)
                || isInRestrictedVipZone(safe)) {
            safe = getExitLocation(player);
        }

        Vector push = computeOutwardVector(player, curLoc, safe);
        if (withTeleport && safe.getWorld() != null) {
            Location dest = new Location(
                    safe.getWorld(),
                    safe.getX(),
                    safe.getY(),
                    safe.getZ(),
                    curLoc != null ? curLoc.getYaw() : safe.getYaw(),
                    curLoc != null ? curLoc.getPitch() : safe.getPitch()
            );
            player.teleport(dest);
        }

        applyKnockbackImpulse(player, push);
        notifyDeny(player);
    }

    private Vector computeOutwardVector(Player player, @Nullable Location insideOrTarget, @Nullable Location outsideHint) {
        Location cur = insideOrTarget != null ? insideOrTarget : player.getLocation();

        double dx = 0;
        double dz = 0;
        if (outsideHint != null && outsideHint.getWorld() != null && outsideHint.getWorld().equals(cur.getWorld())) {
            dx = outsideHint.getX() - cur.getX();
            dz = outsideHint.getZ() - cur.getZ();
        }

        double lenSq = dx * dx + dz * dz;
        if (lenSq < 0.0025 && cur.getWorld() != null) {
            String regId = isInClubZone(cur) ? clubRegionName : regionName;
            Location center = computeRegionCenter(cur.getWorld(), regId);
            if (center != null) {
                dx = cur.getX() - center.getX();
                dz = cur.getZ() - center.getZ();
                lenSq = dx * dx + dz * dz;
            }
        }

        if (lenSq < 0.0025) {
            Location exit = getExitLocation(player);
            dx = exit.getX() - cur.getX();
            dz = exit.getZ() - cur.getZ();
            lenSq = dx * dx + dz * dz;
        }

        if (lenSq < 0.0025) {
            return new Vector(0.0, knockbackVertical, knockbackHorizontal);
        }

        double len = Math.sqrt(lenSq);
        return new Vector((dx / len) * knockbackHorizontal, knockbackVertical, (dz / len) * knockbackHorizontal);
    }

    private @Nullable Location computeRegionCenter(World world, String targetRegion) {
        if (!Bukkit.getPluginManager().isPluginEnabled("WorldGuard") || targetRegion == null || targetRegion.isBlank()) return null;
        try {
            RegionManager rm = WorldGuard.getInstance().getPlatform().getRegionContainer().get(BukkitAdapter.adapt(world));
            if (rm == null) return null;
            ProtectedRegion region = rm.getRegion(targetRegion);
            if (region == null) return null;
            var min = region.getMinimumPoint();
            var max = region.getMaximumPoint();
            return new Location(world, (min.x() + max.x()) / 2.0, (min.y() + max.y()) / 2.0, (min.z() + max.z()) / 2.0);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void applyKnockbackImpulse(Player player, Vector velocity) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                player.setVelocity(velocity);
            }
        });
    }

    private void notifyDeny(Player player) {
        UUID uid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = denyCooldowns.get(uid);
        if (last != null && (now - last) < 1250L) {
            return;
        }
        denyCooldowns.put(uid, now);

        Location loc = player.getLocation();
        player.playSound(loc, Sound.ENTITY_IRON_GOLEM_ATTACK, 0.7f, 0.7f);
        player.playSound(loc, Sound.ITEM_SHIELD_BLOCK, 0.85f, 0.85f);
        player.playSound(loc, Sound.ENTITY_VILLAGER_NO, 0.9f, 0.9f);

        World w = loc.getWorld();
        if (w != null) {
            Location center = loc.clone().add(0, 1.05, 0);
            w.spawnParticle(Particle.LARGE_SMOKE, center, 10, 0.35, 0.25, 0.35, 0.04);
            Particle.DustOptions guardDust = new Particle.DustOptions(Color.fromRGB(239, 68, 68), 1.35f);
            w.spawnParticle(Particle.DUST, center, 16, 0.45, 0.4, 0.45, 0.02, guardDust);
        }

        player.showTitle(Title.title(
                ColorUtil.toComponent("&#EF4444&lACCESS DENIED"),
                ColorUtil.toComponent("&#FDE047Requires a &#FACC15VIP Casino Pass"),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(1700), Duration.ofMillis(400))
        ));
        player.sendActionBar(ColorUtil.toComponent("&#FCA5A5Casino Guards: VIP Casino clearance required!"));
        DCMessage.sendWarning(player, "Casino Guards: &#FFFFFFHold it! &#FDE047You need a &#FACC15VIP Casino Pass &#FDE047to enter this lounge.");
    }

    private void onVipEntered(Player player, PlayerVipPrefs prefs) {
        syncLoungeSpeed(player, prefs);

        long now = System.currentTimeMillis();
        Long last = welcomeCooldowns.get(player.getUniqueId());
        if (last != null && (now - last) < welcomeCooldownMs) {
            return;
        }
        welcomeCooldowns.put(player.getUniqueId(), now);
        triggerVipWelcome(player, prefs, false);
    }

    public void triggerVipWelcome(Player player, PlayerVipPrefs prefs, boolean preview) {
        if (player == null || !player.isOnline()) return;

        EntryAura aura = prefs.entryAura();
        Honorific honorific = prefs.honorific();

        if (aura == EntryAura.SILENT && !preview) {
            player.sendActionBar(ColorUtil.toComponent(
                    "&#FACC15VIP Lounge &#8E9DAB• Welcome back, " + honorific.displayTitle() + " &#FFFFFF" + player.getName()
            ));
            return;
        }

        Location loc = player.getLocation();
        World w = loc.getWorld();

        player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.25f);
        player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.7f, 1.35f);
        player.playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55f, 1.45f);

        if (w != null && aura != EntryAura.SILENT) {
            Particle.DustOptions dustA = new Particle.DustOptions(aura.dustPrimary(), 1.25f);
            Particle.DustOptions dustB = new Particle.DustOptions(aura.dustSecondary(), 1.05f);
            for (int i = 0; i < 16; i++) {
                double angle = (Math.PI * 2.0 / 16.0) * i;
                double rx = Math.cos(angle) * 0.85;
                double rz = Math.sin(angle) * 0.85;
                Location ringPt = loc.clone().add(rx, 0.25 + (i % 4) * 0.35, rz);
                w.spawnParticle(Particle.DUST, ringPt, 1, 0, 0, 0, 0, (i % 2 == 0) ? dustA : dustB);
            }
            w.spawnParticle(Particle.END_ROD, loc.clone().add(0, 1.1, 0), 8, 0.35, 0.4, 0.35, 0.03);
        }

        player.showTitle(Title.title(
                ColorUtil.toComponent(aura.hexColor() + "&lVIP Casino Lounge"),
                ColorUtil.toComponent("&#FDE68A" + honorific.welcomePhrase() + " &#FFFFFF" + player.getName()),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(2100), Duration.ofMillis(500))
        ));
        player.sendActionBar(ColorUtil.toComponent(
                aura.hexColor() + honorific.displayTitle() + " &#FFFFFF" + player.getName()
                        + " &#8E9DAB• &#FDE68AConcierge awaits at the velvet rope"
        ));
        DCMessage.sendGeneral(player, "Casino Staff: &#FDE68A" + honorific.welcomePhrase()
                + " &#FFFFFF" + player.getName() + "&#0CBF93. Right-click our Concierge anytime to customize your VIP experience.");
    }

    public void onClubEntered(Player player, PlayerVipPrefs prefs) {
        syncLoungeSpeed(player, prefs);
        long now = System.currentTimeMillis();
        Long last = clubWelcomeCooldowns.get(player.getUniqueId());
        if (last != null && (now - last) < welcomeCooldownMs) {
            return;
        }
        clubWelcomeCooldowns.put(player.getUniqueId(), now);
        triggerClubWelcome(player, prefs, false);
    }

    public void triggerClubWelcome(Player player, PlayerVipPrefs prefs, boolean preview) {
        if (player == null || !player.isOnline()) return;

        ClubAura aura = prefs.clubAura();
        ClubNickname nick = prefs.clubNickname();

        if (aura == ClubAura.LOWKEY && !preview) {
            player.sendActionBar(ColorUtil.toComponent(
                    "&#EC4899VIP Velvet Club &#8E9DAB• Welcome in, " + nick.displayTitle() + " &#FFFFFF" + player.getName()
            ));
            return;
        }

        Location loc = player.getLocation();
        World w = loc.getWorld();

        player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.45f);
        player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.75f, 1.55f);

        if (w != null && aura != ClubAura.LOWKEY) {
            Particle.DustOptions dustA = new Particle.DustOptions(aura.dustPrimary(), 1.25f);
            Particle.DustOptions dustB = new Particle.DustOptions(aura.dustSecondary(), 1.05f);
            for (int i = 0; i < 16; i++) {
                double angle = (Math.PI * 2.0 / 16.0) * i;
                double rx = Math.cos(angle) * 0.85;
                double rz = Math.sin(angle) * 0.85;
                Location ringPt = loc.clone().add(rx, 0.25 + (i % 4) * 0.35, rz);
                w.spawnParticle(Particle.DUST, ringPt, 1, 0, 0, 0, 0, (i % 2 == 0) ? dustA : dustB);
            }
            w.spawnParticle(Particle.HEART, loc.clone().add(0, 1.25, 0), 8, 0.35, 0.4, 0.35, 0.02);
        }

        player.showTitle(Title.title(
                ColorUtil.toComponent(aura.hexColor() + "&lVIP Velvet Club"),
                ColorUtil.toComponent("&#FBCFE8" + nick.welcomePhrase() + " &#FFFFFF" + player.getName() + "&#FBCFE8~"),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(2100), Duration.ofMillis(500))
        ));
        player.sendActionBar(ColorUtil.toComponent(
                aura.hexColor() + nick.displayTitle() + " &#FFFFFF" + player.getName()
                        + " &#8E9DAB• &#FBCFE8Our Club Concierge awaits at the Velvet Entrance"
        ));
        DCMessage.sendGeneral(player, "Club Hostess: &#FBCFE8" + nick.welcomePhrase()
                + ", &#FFFFFF" + player.getName() + "&#0CBF93~ Chat with our Club Concierge anytime for private booth perks.");
    }

    public void syncLoungeSpeed(Player player, PlayerVipPrefs prefs) {
        if (player == null || !player.isOnline()) return;
        boolean wantSpeed = isAuthorized(player)
                && ((prefs.loungeSpeed() && isInVipZone(player.getLocation()))
                || (prefs.clubSpeed() && isInClubZone(player.getLocation())));
        if (wantSpeed) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 120, 0, true, false, false));
        } else {
            removeLoungeSpeedIfManaged(player);
        }
    }

    private void removeLoungeSpeedIfManaged(Player player) {
        if (player == null || !player.isOnline()) return;
        PotionEffect existing = player.getPotionEffect(PotionEffectType.SPEED);
        if (existing != null && existing.getAmplifier() == 0 && existing.getDuration() <= 130 && existing.isAmbient()) {
            player.removePotionEffect(PotionEffectType.SPEED);
        }
    }

    // -------------------------------------------------------------------------
    // High-Roller Complimentary Elixir Bar & VIP Club Shot Bar
    // -------------------------------------------------------------------------

    public long getElixirCooldownRemainingSeconds(UUID playerId) {
        PlayerVipPrefs prefs = getPrefs(playerId);
        long remMs = (prefs.lastElixirMillis() + elixirCooldownMs) - System.currentTimeMillis();
        return Math.max(0L, (remMs + 999L) / 1000L);
    }

    public boolean claimComplimentaryElixir(Player player) {
        long rem = getElixirCooldownRemainingSeconds(player.getUniqueId());
        if (rem > 0) {
            DCMessage.sendWarning(player, "Casino Bar: Your next Velvet Elixir will be chilled in &#FFFFFF"
                    + formatDuration(rem) + "&#FDE047.");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return false;
        }

        ItemStack elixir = buildVelvetElixir();
        PlayerVipPrefs prefs = getPrefs(player.getUniqueId());
        prefs.setLastElixirMillis(System.currentTimeMillis());
        savePlayerPrefs(player.getUniqueId());

        Map<Integer, ItemStack> overflow = player.getInventory().addItem(elixir);
        if (!overflow.isEmpty()) {
            overflow.values().forEach(drop -> player.getWorld().dropItemNaturally(player.getLocation(), drop));
        }

        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.65f);
        DCMessage.sendGeneral(player, "Casino Bar: Compliments of the house, &#FACC15"
                + prefs.honorific().displayTitle() + " &#FFFFFF" + player.getName()
                + "&#0CBF93! Enjoy a chilled Velvet High-Roller Elixir.");
        return true;
    }

    public long getClubShotCooldownRemainingSeconds(UUID playerId) {
        PlayerVipPrefs prefs = getPrefs(playerId);
        long remMs = (prefs.lastClubShotMillis() + elixirCooldownMs) - System.currentTimeMillis();
        return Math.max(0L, (remMs + 999L) / 1000L);
    }

    public boolean claimComplimentaryClubShot(Player player) {
        long rem = getClubShotCooldownRemainingSeconds(player.getUniqueId());
        if (rem > 0) {
            DCMessage.sendWarning(player, "Club Bar: Next Midnight Velvet Shot chills in &#FFFFFF"
                    + formatDuration(rem) + "&#FDE047~");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return false;
        }

        ItemStack shot = buildClubVelvetShot();
        PlayerVipPrefs prefs = getPrefs(player.getUniqueId());
        prefs.setLastClubShotMillis(System.currentTimeMillis());
        savePlayerPrefs(player.getUniqueId());

        Map<Integer, ItemStack> overflow = player.getInventory().addItem(shot);
        if (!overflow.isEmpty()) {
            overflow.values().forEach(drop -> player.getWorld().dropItemNaturally(player.getLocation(), drop));
        }

        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.75f);
        DCMessage.sendGeneral(player, "Club Bar: Poured fresh on the house, &#EC4899"
                + prefs.clubNickname().displayTitle() + " &#FFFFFF" + player.getName()
                + "&#0CBF93~ Enjoy your Midnight Velvet Shot!");
        return true;
    }

    private ItemStack buildClubVelvetShot() {
        ItemStack potion = new ItemStack(Material.POTION);
        PotionMeta meta = (PotionMeta) potion.getItemMeta();
        if (meta != null) {
            meta.setColor(Color.fromRGB(236, 72, 153));
            meta.displayName(ColorUtil.toItemComponent("&#EC4899&lMidnight Velvet Shot"));
            meta.addCustomEffect(new PotionEffect(PotionEffectType.LUCK, 3 * 60 * 20, 0, true, true, true), true);
            meta.addCustomEffect(new PotionEffect(PotionEffectType.SPEED, 3 * 60 * 20, 0, true, false, true), true);
            meta.addCustomEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 3 * 60 * 20, 0, true, false, true), true);
            meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ATTRIBUTES);
            meta.lore(ColorUtil.toItemLore(List.of(
                    " ",
                    "&7┃ <#EC4899>&lClub House Pour: &r&7Sweet neon raspberry chaser",
                    "&f┃ &7served exclusively inside VIP Velvet Club (3m)."
            )));
            potion.setItemMeta(meta);
        }
        return potion;
    }

    private ItemStack buildVelvetElixir() {
        ItemStack potion = new ItemStack(Material.POTION);
        PotionMeta meta = (PotionMeta) potion.getItemMeta();
        if (meta != null) {
            meta.setColor(Color.fromRGB(250, 204, 21));
            meta.displayName(ColorUtil.toItemComponent("&#FACC15&lVelvet High-Roller Elixir"));
            meta.addCustomEffect(new PotionEffect(PotionEffectType.LUCK, 3 * 60 * 20, 0, true, true, true), true);
            meta.addCustomEffect(new PotionEffect(PotionEffectType.SPEED, 3 * 60 * 20, 0, true, false, true), true);
            meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ATTRIBUTES);
            meta.lore(ColorUtil.toItemLore(List.of(
                    " ",
                    "&7┃ <#43a191>&lHouse Reserve: &r&7Hand-crafted privately for",
                    "&f┃ &7VIP Lounge guests (+Luck & Velvet Pace for 3m)."
            )));
            potion.setItemMeta(meta);
        }
        return potion;
    }

    public static String formatDuration(long seconds) {
        long m = seconds / 60;
        long s = seconds % 60;
        return m > 0 ? (m + "m " + s + "s") : (s + "s");
    }

    // -------------------------------------------------------------------------
    // Citizens NPCs #858 (Casino) & #934 (VIP Club) Bridge
    // -------------------------------------------------------------------------

    private class CitizensBridgeListener implements Listener {

        @EventHandler(priority = EventPriority.LOWEST)
        public void onNpcRightClick(NPCRightClickEvent event) {
            ConciergeVenue venue = resolveVenueForNpcId(event.getNPC().getId());
            if (venue == null) return;
            handleConciergeInteract(event.getClicker(), venue);
            event.setCancelled(true);
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void onNpcLeftClick(NPCLeftClickEvent event) {
            ConciergeVenue venue = resolveVenueForNpcId(event.getNPC().getId());
            if (venue == null) return;
            handleConciergeInteract(event.getClicker(), venue);
            event.setCancelled(true);
        }
    }

    private @Nullable ConciergeVenue resolveVenueForNpcId(int npcId) {
        if (npcId == conciergeNpcId) return ConciergeVenue.CASINO;
        if (npcId == clubConciergeNpcId) return ConciergeVenue.CLUB;
        return null;
    }

    private void handleConciergeInteract(Player player, ConciergeVenue venue) {
        if (player == null || !player.isOnline()) return;
        suppressCasinoCmdUntil.put(player.getUniqueId(), System.currentTimeMillis() + 450L);

        if (!isAuthorized(player)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.85f, 1.0f);
            if (venue == ConciergeVenue.CLUB) {
                DCMessage.sendWarning(player, "Club Hostess: &#FBCFE8Sorry sugar — &#FFFFFFthe VIP Velvet Club &#FDE047requires a &#EC4899VIP Casino Pass&#FDE047! Hang out down on the club floor or grab VIP access~");
            } else {
                DCMessage.sendWarning(player, "Casino Staff: &#FFFFFFMy apologies — &#FDE047only holders of a &#FACC15VIP Casino Pass &#FDE047may access our private Concierge. Public tables await via &#FFFFFF/casino&#FDE047.");
            }
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                CasinoConciergeGUI.open(this, player, venue, 0);
            }
        });
    }

    // -------------------------------------------------------------------------
    // Native Command & Tab Completion (/casinovip)
    // -------------------------------------------------------------------------

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission(adminPermission) && !sender.isOp()) {
            if (sender instanceof Player player && args.length >= 1 && args[0].equalsIgnoreCase("concierge") && isAuthorized(player)) {
                ConciergeVenue venue = (args.length >= 2 && args[1].equalsIgnoreCase("club"))
                        ? ConciergeVenue.CLUB
                        : ConciergeVenue.CASINO;
                CasinoConciergeGUI.open(this, player, venue, 0);
                return true;
            }
            DCMessage.sendError(sender, "You do not have permission to use this command.");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendAdminHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "test", "testmode" -> {
                if (!(sender instanceof Player player)) {
                    DCMessage.sendError(sender, "Run this command in-game.");
                    return true;
                }
                boolean enabled = toggleTestMode(player);
                if (enabled) {
                    DCMessage.sendWarning(player, "Guard Test Mode &#FFFFFFENABLED&#FDE047! Guards will now block & knock you back from &#FFFFFF"
                            + regionName + " &#FDE047and &#FFFFFF" + clubRegionName + "&#FDE047.");
                } else {
                    DCMessage.sendGeneral(player, "Guard Test Mode &#FCA5A5DISABLED&#0CBF93. You now pass VIP Guards normally.");
                }
            }
            case "setexit" -> {
                if (!(sender instanceof Player player)) {
                    DCMessage.sendError(sender, "Run this command in-game.");
                    return true;
                }
                if (!player.getWorld().getName().equalsIgnoreCase(regionWorld)) {
                    DCMessage.sendError(player, "Stand inside world &#FFFFFF" + regionWorld + " &#FCA5A5outside the VIP entrance.");
                    return true;
                }
                Location loc = player.getLocation();
                if (isInRestrictedVipZone(loc)) {
                    DCMessage.sendError(player, "Stand &#FFFFFFoutside &#FCA5A5" + regionName + " and " + clubRegionName + " before setting the exit.");
                    return true;
                }
                exitWorld = loc.getWorld().getName();
                exitX = loc.getX();
                exitY = loc.getY();
                exitZ = loc.getZ();
                exitYaw = loc.getYaw();
                exitPitch = loc.getPitch();
                saveConfig();
                DCMessage.sendGeneral(player, "Updated Casino Guard kick-out exit to &#FFFFFF"
                        + Math.round(exitX) + ", " + Math.round(exitY) + ", " + Math.round(exitZ)
                        + " &#0CBF93in " + exitWorld + ".");
            }
            case "give" -> handleGiveCommand(sender, args);
            case "grant" -> {
                if (args.length < 2) {
                    DCMessage.sendError(sender, "Usage: &#FFFFFF/casinovip grant <player>");
                    return true;
                }
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp user " + args[1] + " permission set " + vipPermission);
                DCMessage.sendGeneral(sender, "Granted &#FFFFFF" + vipPermission + " &#0CBF93to &#FFFFFF" + args[1] + "&#0CBF93.");
            }
            case "revoke" -> {
                if (args.length < 2) {
                    DCMessage.sendError(sender, "Usage: &#FFFFFF/casinovip revoke <player>");
                    return true;
                }
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp user " + args[1] + " permission unset " + vipPermission);
                DCMessage.sendGeneral(sender, "Revoked &#FFFFFF" + vipPermission + " &#0CBF93from &#FFFFFF" + args[1] + "&#0CBF93.");
            }
            case "open", "concierge", "gui" -> {
                ConciergeVenue venue = ConciergeVenue.CASINO;
                Player target = null;
                if (args.length >= 2) {
                    if (args[1].equalsIgnoreCase("club") || args[1].equalsIgnoreCase("vipclub")) {
                        venue = ConciergeVenue.CLUB;
                        target = (args.length >= 3) ? Bukkit.getPlayerExact(args[2]) : (sender instanceof Player p ? p : null);
                    } else if (args[1].equalsIgnoreCase("casino") || args[1].equalsIgnoreCase("vip")) {
                        venue = ConciergeVenue.CASINO;
                        target = (args.length >= 3) ? Bukkit.getPlayerExact(args[2]) : (sender instanceof Player p ? p : null);
                    } else {
                        target = Bukkit.getPlayerExact(args[1]);
                    }
                } else if (sender instanceof Player p) {
                    target = p;
                }
                if (target == null) {
                    DCMessage.sendError(sender, "Specify an online player.");
                    return true;
                }
                CasinoConciergeGUI.open(this, target, venue, 0);
            }
            case "status" -> {
                Player chk = (args.length >= 2) ? Bukkit.getPlayerExact(args[1])
                        : (sender instanceof Player p ? p : null);
                if (chk == null) {
                    DCMessage.sendError(sender, "Player is not online.");
                    return true;
                }
                PlayerVipPrefs prefs = getPrefs(chk.getUniqueId());
                DCMessage.sendInfo(sender, "VIP Status for &#FFFFFF" + chk.getName()
                        + "&#BAE6FD: Allowed=&#FFFFFF" + isAuthorized(chk)
                        + " &#BAE6FD| CasinoTitle=&#FFFFFF" + prefs.honorific().displayTitle()
                        + " &#BAE6FD| ClubNick=&#EC4899" + prefs.clubNickname().displayTitle()
                        + " &#BAE6FD| NPCs=#&#FFFFFF" + conciergeNpcId + "/#" + clubConciergeNpcId);
            }
            case "reload" -> {
                loadConfig();
                registerCitizensHookIfPresent();
                DCMessage.sendGeneral(sender, "Reloaded Casino VIP settings (Casino NPC #" + conciergeNpcId
                        + ", VIP Club NPC #" + clubConciergeNpcId + ").");
            }
            default -> sendAdminHelp(sender);
        }
        return true;
    }

    private void handleGiveCommand(CommandSender sender, String[] args) {
        Player target = (args.length >= 2) ? Bukkit.getPlayerExact(args[1])
                : (sender instanceof Player p ? p : null);
        if (target == null) {
            DCMessage.sendError(sender, "Player not found or offline.");
            return;
        }
        int amt = 1;
        if (args.length >= 3) {
            try {
                amt = Math.max(1, Math.min(64, Integer.parseInt(args[2])));
            } catch (NumberFormatException ignored) {}
        }

        var itemMod = plugin.getItemModule();
        if (itemMod == null || itemMod.getItemRegistry() == null) {
            DCMessage.sendError(sender, "Item registry is not initialized.");
            return;
        }
        ItemStack pass = itemMod.getItemRegistry().createItemStack("casino_vip_pass", amt);
        if (pass == null) {
            DCMessage.sendError(sender, "Missing item definition: &#FFFFFFcasino_vip_pass&#FCA5A5.");
            return;
        }
        Map<Integer, ItemStack> overflow = target.getInventory().addItem(pass);
        if (!overflow.isEmpty()) {
            overflow.values().forEach(drop -> target.getWorld().dropItemNaturally(target.getLocation(), drop));
        }
        DCMessage.sendGeneral(sender, "Gave &#FFFFFF" + amt + "x VIP Casino Pass &#0CBF93to &#FFFFFF" + target.getName() + "&#0CBF93.");
    }

    private void sendAdminHelp(CommandSender sender) {
        DCMessage.sendHelp(sender, "Casino VIP Concierge & Guard Commands:");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinovip test &#CBD5E1- Toggle Guard & knockback test on yourself");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinovip setexit &#CBD5E1- Set default Guard knockback exit to your spot");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinovip give <player> [amt] &#CBD5E1- Give VIP Casino Pass voucher");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinovip grant|revoke <player> &#CBD5E1- Grant or revoke " + vipPermission);
        DCMessage.sendHelp(sender, "&#FFFFFF/casinovip concierge [casino|club] [player] &#CBD5E1- Open Casino (#858) or Club (#934) UI");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinovip status [player] &#CBD5E1- Inspect VIP clearance, titles & NPCs");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinovip reload &#CBD5E1- Hot-reload Events/casino_vip.yml");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission(adminPermission) && !sender.isOp()) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            String partial = args[0].toLowerCase(Locale.ROOT);
            List<String> subs = List.of("test", "setexit", "give", "grant", "revoke", "concierge", "status", "reload");
            List<String> out = new ArrayList<>();
            for (String s : subs) {
                if (s.startsWith(partial)) out.add(s);
            }
            return out;
        }
        if (args.length == 2 && List.of("give", "grant", "revoke", "concierge", "status").contains(args[0].toLowerCase(Locale.ROOT))) {
            String partial = args[1].toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>();
            if (args[0].equalsIgnoreCase("concierge")) {
                for (String v : List.of("casino", "club")) {
                    if (v.startsWith(partial)) names.add(v);
                }
            }
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(partial)) {
                    names.add(p.getName());
                }
            }
            return names;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("concierge")) {
            String partial = args[2].toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(partial)) {
                    names.add(p.getName());
                }
            }
            return names;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            return List.of("1", "5", "16", "64");
        }
        return Collections.emptyList();
    }

    public DCCosmetics getPlugin() { return plugin; }
    public String getRegionName() { return regionName; }
    public int getConciergeNpcId() { return conciergeNpcId; }
    public int getClubConciergeNpcId() { return clubConciergeNpcId; }
}
