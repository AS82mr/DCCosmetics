package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.core.util.PluginPaths;
import dc.dcessentials.modules.randomscripts.CasinoVipService.Honorific;
import dc.dcessentials.modules.randomscripts.gui.CasinoButlerGUI;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCLeftClickEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Modular Casino Room-Service Butler engine stored under {@code Events/casino_butler.yml}.
 * Triggered when ringing a MyFurniture desk bell ({@code scifi_bedroom_decoration_lamp}),
 * opening a concealed 2-block backstage wall door, walking a Tuxedo Citizens NPC out to
 * ~2 blocks from the guest, opening the modular Cocktails / Champagne / Cuisine / Chips menu,
 * enforcing bell cooldown & caller distance checks, and returning backstage after 30s idle.
 */
public class CasinoButlerService implements Listener, CommandExecutor, TabCompleter {

    public enum Section {
        STANDARD("Standard Floor", "&#0CBF93", false, false),
        VIP("VIP Lounge", "&#FACC15", true, false),
        CLUB("Club Floor", "&#EC4899", false, true),
        VIP_CLUB("VIP Club", "&#F43F5E", true, true),
        DANCERS("Dancers Stage", "&#EC4899", false, true),
        CLUB_DANCERS("Club Catwalk Dancers", "&#FB7185", false, true);

        private final String displayName;
        private final String hexColor;
        private final boolean vip;
        private final boolean club;

        Section(String displayName, String hexColor, boolean vip, boolean club) {
            this.displayName = displayName;
            this.hexColor = hexColor;
            this.vip = vip;
            this.club = club;
        }

        public String displayName() { return displayName; }
        public String hexColor() { return hexColor; }
        public boolean isVip() { return vip; }
        public boolean isClub() { return club; }
        public boolean isDancerDoor() { return this == DANCERS; }
        public boolean isClubDancerDoor() { return this == CLUB_DANCERS; }

        public Section resolveServiceSection(boolean playerHasVip) {
            if (!playerHasVip) return this;
            return switch (this) {
                case STANDARD -> VIP;
                case CLUB -> VIP_CLUB;
                case VIP, VIP_CLUB, DANCERS, CLUB_DANCERS -> this;
            };
        }

        public static Section fromString(String raw) {
            if (raw == null) return STANDARD;
            String norm = raw.trim().toUpperCase(Locale.ROOT).replace("-", "_");
            return switch (norm) {
                case "VIP", "CASINOVIP", "CASINO_VIP" -> VIP;
                case "CLUB" -> CLUB;
                case "VIPCLUB", "VIP_CLUB", "CLUBVIP", "CLUB_VIP" -> VIP_CLUB;
                case "DANCERS", "DANCER", "STAGE", "DANCER_DOOR", "DANCERS_DOOR" -> DANCERS;
                case "CLUBDANCERS", "CLUB_DANCERS", "CLUBDANCER", "CATWALK", "SUPPERCLUB" -> CLUB_DANCERS;
                default -> STANDARD;
            };
        }
    }

    public enum CategoryType {
        COCKTAILS("cocktails", "Cocktails", "&#EC4899"),
        CHAMPAGNE("champagne", "Champagne", "&#FACC15"),
        CUISINE("cuisine", "Cuisine", "&#FB923C"),
        CHIPS("chips", "Chips", "&#38BDF8"),
        SHOTS("shots", "Shots", "&#F43F5E");

        private final String id;
        private final String label;
        private final String hexColor;

        CategoryType(String id, String label, String hexColor) {
            this.id = id;
            this.label = label;
            this.hexColor = hexColor;
        }

        public String id() { return id; }
        public String label() { return label; }
        public String hexColor() { return hexColor; }

        public static CategoryType fromId(String raw) {
            if (raw == null) return COCKTAILS;
            for (CategoryType t : values()) {
                if (t.id.equalsIgnoreCase(raw)) return t;
            }
            return COCKTAILS;
        }
    }

    public record EffectSpec(PotionEffectType type, int durationSeconds, int amplifier) {}

    public record MenuItemSpec(
            String id,
            CategoryType category,
            String name,
            Material material,
            double price,
            boolean vipOnly,
            boolean glint,
            Color potionColor,
            double chipDenomination,
            List<String> description,
            List<EffectSpec> effects
    ) {}

    public record BlockCoord(String world, int x, int y, int z, String closedDataStr,
                             double exactX, double exactY, double exactZ) {
        public BlockCoord(String world, int x, int y, int z, String closedDataStr) {
            this(world, x, y, z, closedDataStr, Double.NaN, Double.NaN, Double.NaN);
        }

        public boolean hasExactCoords() {
            return Double.isFinite(exactX) && Double.isFinite(exactY) && Double.isFinite(exactZ);
        }

        public @Nullable Location toAnchorLocation() {
            World w = world != null ? Bukkit.getWorld(world) : null;
            if (w == null) return null;
            return hasExactCoords()
                    ? new Location(w, exactX, exactY, exactZ)
                    : new Location(w, x + 0.5, y, z + 0.5);
        }

        public @Nullable Block resolveBlock() {
            World w = world != null ? Bukkit.getWorld(world) : null;
            return w != null ? w.getBlockAt(x, y, z) : null;
        }

        public String key() {
            return (world != null ? world.toLowerCase(Locale.ROOT) : "world") + ":" + x + "," + y + "," + z;
        }
    }

    public static class ButlerStation {
        private final String id;
        private Section section;
        private Location spawnLocation;
        private String guardRegion = "";
        private final List<BlockCoord> doorBlocks = new ArrayList<>();
        private final List<BlockCoord> bellLocations = new ArrayList<>();

        private transient Location cachedDoorMid;
        private transient Vector cachedOutDir;
        private transient Location cachedInsideDoor;
        private transient Location cachedOutsideDoor;
        private transient int cachedMinDoorY = 0;
        private transient int cachedMaxDoorY = 256;

        public ButlerStation(String id, Section section) {
            this.id = id;
            this.section = section != null ? section : Section.STANDARD;
        }

        public String getId() { return id; }
        public Section getSection() { return section; }
        public void setSection(Section section) { this.section = section != null ? section : Section.STANDARD; }
        public Location getSpawnLocation() { return spawnLocation; }
        public void setSpawnLocation(Location spawnLocation) { this.spawnLocation = spawnLocation; }
        public String getGuardRegion() { return guardRegion; }
        public void setGuardRegion(String guardRegion) { this.guardRegion = guardRegion != null ? guardRegion : ""; }
        public List<BlockCoord> getDoorBlocks() { return doorBlocks; }
        public List<BlockCoord> getBellLocations() { return bellLocations; }

        public boolean isReady() {
            return spawnLocation != null && spawnLocation.getWorld() != null && !doorBlocks.isEmpty();
        }

        public @Nullable Location getDoorMidpoint() {
            if (doorBlocks.isEmpty()) return null;
            double sx = 0, sz = 0;
            int minY = Integer.MAX_VALUE;
            World w = null;
            for (BlockCoord bc : doorBlocks) {
                if (w == null && bc.world() != null) w = Bukkit.getWorld(bc.world());
                sx += bc.x() + 0.5;
                if (bc.y() < minY) minY = bc.y();
                sz += bc.z() + 0.5;
            }
            if (w == null || minY == Integer.MAX_VALUE) return null;
            int n = doorBlocks.size();
            return new Location(w, sx / n, minY, sz / n);
        }
    }

    private enum SessionPhase {
        WALKING_TO_DOOR_FROM_INSIDE,
        ENTERING_THROUGH_DOOR,
        WALKING_TO_GUEST,
        ATTENDING,
        WALKING_TO_DOOR,
        ENTERING_BACKSTAGE
    }

    public static class ButlerSession {
        private final String sessionId = UUID.randomUUID().toString();
        private final String stationId;
        private final String bellKey;
        private final Section section;
        private final UUID callerUuid;
        private final String callerName;
        private final Location bellLocation;
        private final Vector outDir;
        private final Location insideDoorSpot;
        private final Location doorMidpoint;
        private final Location outsideDoorSpot;
        private final NPC npc;
        private final long startedAtMs;

        private final @Nullable StaffPersona persona;
        private TextDisplay npcHologram;
        private Location currentNavTarget;
        private long animStep = 0L;
        private SessionPhase phase = SessionPhase.WALKING_TO_DOOR_FROM_INSIDE;
        private boolean holdingDoorOpen = false;
        private boolean menuOpened = false;
        private long phaseEnteredAtMs;
        private long lastInteractionAtMs;
        private long lastNavRetryAtMs = 0L;
        private long lastProgressAtMs;
        private Location lastProgressLoc;
        private Location lastTrackedPlayerLoc;

        ButlerSession(String stationId, String bellKey, Section section, @Nullable StaffPersona persona, Player caller,
                      Location bellLocation, Vector outDir, Location insideDoorSpot, Location doorMidpoint,
                      Location outsideDoorSpot, NPC npc) {
            this.stationId = stationId;
            this.bellKey = bellKey;
            this.section = section;
            this.persona = persona;
            this.callerUuid = caller.getUniqueId();
            this.callerName = caller.getName();
            this.bellLocation = bellLocation.clone();
            this.outDir = outDir.clone();
            this.insideDoorSpot = insideDoorSpot.clone();
            this.doorMidpoint = doorMidpoint.clone();
            this.outsideDoorSpot = outsideDoorSpot.clone();
            this.npc = npc;
            long now = System.currentTimeMillis();
            this.startedAtMs = now;
            this.phaseEnteredAtMs = now;
            this.lastInteractionAtMs = now;
            this.lastProgressAtMs = now;
            this.lastProgressLoc = npc.getEntity() != null ? npc.getEntity().getLocation().clone() : insideDoorSpot.clone();
            this.lastTrackedPlayerLoc = caller.getLocation().clone();
        }

        public String getStationId() { return stationId; }
        public Section getSection() { return section; }
        public @Nullable StaffPersona getPersona() { return persona; }
        public UUID getCallerUuid() { return callerUuid; }
        public void touchInteraction() { this.lastInteractionAtMs = System.currentTimeMillis(); }
    }

    public record StaffPersona(
            String id,
            String displayName,
            String gender,
            boolean club,
            String skinName,
            String skinValue,
            String skinSignature
    ) {}

    private static final String TAG_NPC_HOLO = "dce_butler_npc_holo";
    private static final String TAG_BELL_HOLO = "dce_butler_bell_holo";
    private static final String HIDE_NAMETAG_TEAM = "dce_butler_hide";

    private final DCCosmetics plugin;
    private final CasinoVipService vipService;
    private CasinoDancerService dancerService;
    private final File configFile;
    private FileConfiguration config;

    // Configurable tuning parameters
    private String bellFurnitureId = "scifi_bedroom_decoration_lamp";
    private String adminPermission = "dcessentials.admin";
    private long bellCooldownMs = 45_000L;
    private long idleTimeoutMs = 30_000L;
    private double maxCallerDistance = 10.0;
    private double stopDistance = 2.2;
    private double maxAutoStationDistance = 45.0;
    private float npcWalkSpeed = 1.05f;
    private double vipDiscountPct = 0.0;
    private boolean blockWhenInventoryFull = true;
    private double backstageGuardRadius = 5.5;
    private double guardKnockbackHorizontal = 0.95;
    private double guardKnockbackVertical = 0.36;
    private boolean bellHologramEnabled = true;
    private double bellHologramYOffset = 1.08;
    private float bellHologramScale = 0.58f;
    // Mojang-signed staff skins (6 VIP Casino Butlers: 3M + 3F; 7 Club Girls ready)
    private static final String SKIN_TOSHIO_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTczMDI4NDcyNDQ3MCwKICAicHJvZmlsZUlkIiA6ICIxNTY3ODg4YTAwYWY0ODc2YjYyNTI3YTNiOGY3YTdlYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJUb3NoaW9YdHJlbWUiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNGM5ZDk0ODE4YjkyOGExYzgyZTI4YzJkYTg4YjFiNTE4MmE4ZTIzOGQ0YTZiNjVhZmZjODEzNGIyZDNjODg0NiIKICAgIH0KICB9Cn0=";
    private static final String SKIN_TOSHIO_SIG = "dgZdfxag/wpf4af8eblx346bMSFUHhXolHrrqCzPbp158hQQbHbpqEhbX1JbzVQTBibMruzEsxxE09xRsWPNLwCQYVqh7iUj2t9oG9mzj6Np90+SqV68t0CPm5t9voU+Eec9EFUCgTFHyJPHKGNvi5N+Cxr40lEr8LWSnkaHCR8lEsmWHzcFnbTfggBVeXnQBFvH4ek8lLfcvZASnhVyK+GvS2QWP1iTNh71wB4aqQTxGtc7xKLjH/SLUSCiuIG9d63+agNWpOQ/lDMNl+5YrRtEOdbgnKt7Ug6dnMtnAFtrA+WuJsvhKDeVlWkBdnzwLnhGRYub2NIRlTLLgKR7cDYPLmUjyen4S16fmNZc8dFv2YyNdnrq5LCMZ5I+GD7szabKuXc4+ysqTvsmnmpuW58A1S7wzL/3lIcz5C9iho8nRvwAPtiaibd+aVdJMprzThhRcRm4DpIm3JPSB3SRmr/3aAK1EtzSRJduxChNFLd9g1mRa+fjHOp8WWPrDryLx2q7VFqmKjHwR6DA0Y887VGQQgCe3COuVie1lzvlHffwPyhhRvLSf4wWy9jNFkdj7bLNabJ2E03u/ivfv+M60Dyksyvp6bbGUfXWWo3V38h9Y9T9Klry45VYKBDsVt++qkXABWf+Pm56hsZfCXDmI5HKuSE3OgXTmioB/b/OHJo=";
    private static final String SKIN_COLIN_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTc2MTk5NjI5ODEyNiwKICAicHJvZmlsZUlkIiA6ICI2OTU3YjQyOTZiOTI0NGJkOGQzNWJiZGU4M2JiZDI3OSIsCiAgInByb2ZpbGVOYW1lIiA6ICJjb2xpblBBUEEiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNGM1OGJiMmVlZjU4MTAyNzI4YzY0N2ExNGI2NTM4M2NhZGM1MDc3YWQ4MjZhZWUyZjIwNjQ1Njk4ZGQ4MzUxZCIKICAgIH0KICB9Cn0=";
    private static final String SKIN_COLIN_SIG = "BITrsXiJCKrojguoESd4eyYEBf6LWPofpLK1dS7Yq9a3yhx+BobUyxguOOGxVFwdIkvtfRd1g0X3+dWPZ19jh3DNWLX8sr63ffeuPGkG22o94H94+GVxhxt65AucePp9toBB/BEMi7/oh9mRDolYsrLXvXKVRWJnowmBzmrKTGuDdFmptgHlXJWBNkutnCETZ/Zb8C7E2LDg39WjOEdXfB8ZrhyjuMdV8gs4xXt2jP5wt9HvN7TIfZcam19ZiFYUT4jgYxMNRdTuvBRBGFFhDMYjIYbwhVw27kr5lKqYzejTy5/mjJ6dD0fHYeW95pOuvccG4kRj5xE4ybFvzV1FVeMaOii/PeBBBN4zPeo8EKZlMaK/PWdRlCbcooR1zFVokOvpZgCbhh5hr2ONNUGxGcB9ql8od3mf1X57pdAwwq3siHs7XHaWW+UffQ9xsf5rQgQJjtF35EsHJgap8WNV2golwuOMOKT20SDT9WDduLUVqTjQ0hWaF4C8ZXaUE6bR9tXnStfRFihqokjiVdteiAk6Tedu/2wbuTHkl0wTPyeRz2Kk4gLb6koXeyKio9faurOku+z3jMpipJPwM+zClXYPJh720l1yNs/pdkD1OFB871Gb1tX/qByoU1aTxsfslyS97eOaNvjnPuK3XARQcEoVtUmSA4X3fG1IJR58MPo=";
    private static final String SKIN_RYKUN_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTc1Mjg5NTI4NzI3NSwKICAicHJvZmlsZUlkIiA6ICI3ZGExYjViODdhMTg0NzgyOTQ2ZjZiYTdhMmNiMDhlMiIsCiAgInByb2ZpbGVOYW1lIiA6ICJSeWt1bk9jYXJhIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzY2OGU1MTQ2MWRkMWZhMzRkMTZhNjQzODIxMzhiZjhiOWE2MjBhYjM1NzUxNTMyYjFmZDFlYWU4ZWNkZDdjZTIiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==";
    private static final String SKIN_RYKUN_SIG = "Gf7ovfr/5CvQFr8KDPRhFEclePMm4Qn57nO6LULFG7hWI0U8nmDzVAiZtvmVyt9iZqf3Hjv1tWvPYocylL2HLIY9FkuYW2lpxg9AmwMd/DPbkPCZuLEXhN7LDuGHtGaCUncEkIW+875yBzyoNBpWYNhCHrzAzUxhvMiUofzXkU3wCyhJ8QPiIsw1+nmfgFF47BM8CsoeNnzk4oPjJeoU/kGIIelhMWM8vHPpLBpRrwA9tY8wKaltNMpduWnOSumghAISRFlAyGhw4GFk0ZDs94EJK0NunFi5UWYTTcoPYeyFlQIIVGK1VrOa7qSBhhQWncwHDLQplgY1umwCUQDotmn8A/HXq9tdxagHR7MhxQZiFJyghwjDcDxHvIuvcSRGuCxoqHl4RkcOfxfx36uqyzZxQDZOjdm+id156yhVsTiFJDr+/JxARJ9/ZJ9U1nYzrTSGAn/0wfHTSQC3r6cz6IgvVxu1WOrKhPdznWv1h1vsIHTCWPj3jUOlSJICBeDbX+nQ+KppmZdt1CEhoziLeDUNWumqOj1GuRZguswV0T9ZPgBj+6mchn5vQ2MsB+IxKHymISuD31h4/pwrZG7YdmXcllN9BK1ow3nW3F/I8ELH+fuOvpa4j9oG9slFZymYIyCezApvhxaeI1sZVQyKDc2PiWthgkHQyByHpH/sOus=";
    private static final String SKIN_LAZULITE_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTY1NzI2MzAwMDc0MywKICAicHJvZmlsZUlkIiA6ICIxNmFkYTc5YjFjMDk0MjllOWEyOGQ5MjgwZDNjNjE5ZiIsCiAgInByb2ZpbGVOYW1lIiA6ICJMYXp1bGl0ZV9adG9uZSIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9hOGNhZWJmMWQ2NWY0NTA2OGNiNjI0ODY3NGRiMGQ5NzBmZjgyYjFmY2YwN2MyMGZiODQ3NWZkNjg4YTMxNGQxIiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=";
    private static final String SKIN_LAZULITE_SIG = "KuYWO6Ec2PgSJXIgHXfr0y4UaNExKeA7RWeFibdi/GQnw0rsmr5Oo9/qJRkIs6te4q5Wqg8VXS4yVioN3Fn6HD6ohjX5izl9jj5/Hn0GpdMuuvChZClE3SL0j63FssCjUruBb1hYCP8bXyU/pzceCOZLJ5cV4qGFtXKahvk5ogDQHMkgchUJU2miCGvRN5fFPs9LjetGJR/Z2HcWhpOG8o+WbMmVjpueuxlS3H66SEh2kgk4b8w09UEro9akHqTz8uopGW18X3ovt+1r2yODCG7vIaPeZ8lqfbge8SryFmmWwjIUYNz13WEFPigukzMurXOE/aDtxhRu3nNSeyONT3r10Q2JvH459IbXBuuYcceLXfmnUBPeAlSlRDViu2aHGt5QfkOdGcdDXgzWEVBsEvaXiCU+/c4s94wIOrxXsY020ZAEe75UfQD+0diup2M5Lehtzv4oyiZuHD4ScN82Do/PbDRrZPRK5OqCzokNpIS8BnO8SynauPdUU2ryYTPbPE+SExov42BygR2LbVMhytCYoGAFF8o5qaA9oaFnoxMo8iAgeTTYs7o25unWDIEaLX9wq+bEOBtJKDpbTJXk0u/NR1GOZpVJ0jHz/18H6tB3WAIV50/1zeDLPBhE8UTYlgKl9bR3dydCWxNOBB0hXWdDOpXSpB+kKI737OwqmKA=";
    private static final String SKIN_ARIA_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTc1NjEwMDM0NDg2NCwKICAicHJvZmlsZUlkIiA6ICI0NDAzZGM1NDc1YmM0YjE1YTU0OGNmZGE2YjBlYjdkOSIsCiAgInByb2ZpbGVOYW1lIiA6ICI4Qml0czFCeXRlIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2I4MjQzMjJmNzgzZGZkYWZkNzliMGY1MTdiNmRmOThkNmRjZjgwZjQ1ODZkYWVlMDY3MGNhOGNkYmY5YzRjOTMiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==";
    private static final String SKIN_ARIA_SIG = "m1pbB0coSS0xbvDOM7eDRFvXYAh7324wjlDWP1ypqf8FWEFFjKPOyWs7G4HIRZgoYQousVO9bPrERtuSrwUOQ8CpN2tpgXKMGwMxmYL8SYxOFyh4IR2UQvqnGwnai/50zc8hLDPdAJQOnxL5HdTSySSme3k7zE8zlLchQomhTR5LODIx/G36qdFkaWpmXszOtYaeZQ5ZScTmRE1HvE+GT+f+lXz7BTJU4b2RenDimPINC8gokBgSLMkFatWF9vuckZ2cV9evQu1AyxJ3TnoXFIyuaKP6vfmkb/Rtb1PiDCaRfmD30Pvwqa0kX4Qq3sYXq7fcPet4tVHwe5yCpMwK7BR6OZFH0hmcuaK6vpDlI+vVBVE9Dr5sid+lxlU/Vucs3Cc0fHwxk4aNMtopZKnv9L5dw+6cgIPEmWpUo7ZmUKh4v2gRKSPfWj6jGqZsHVuABzfp+O5hIFJe1cGjOmycUoDgxhSSHJhsY7N2Ks1ua+bU+JiVKcT/oSLUjVEo8KiybiWUnq4ppuzM8MHH6smENai2C6u/Q4T3SBc/i7KQuF+Qny/cEIevK1MjTuyMCcOh2i+owc0lI1mokApLSQWOkpIhOLIuYs2OOFeIq+6zfzvf/64afpedZGe1Dq6Nv8kbuvZlt72I+xJZj2HAIj8mRZ7TtMi7VE9e9j7uABK8kEE=";
    private static final String SKIN_VESPER_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTc2NjAzOTAzMjIwNCwKICAicHJvZmlsZUlkIiA6ICJhYTUwNjRmMDUzOWQ0YmFhYTVkOGMzODllY2JiNGFlMSIsCiAgInByb2ZpbGVOYW1lIiA6ICJ4WF9FbXBsb3ltZW50X1h4IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzIyNzJhOGM0NjM3MWRkZjFjMDBmZDNhMjMxYjIwZDJhMWQzMjk3YTAyZDQzMTYzZWUyODIzY2FjYWYxMGI0NDciLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==";
    private static final String SKIN_VESPER_SIG = "yGJXyLxZKGEQdD2gRfuH6HtfTJUmy8pgboeIAig8qv5w2WWbyUx+ZileCjoNIMgelkFRVujD9VpSm9O1/pnrpmmkGEmhkkoxuM54FT6lLV0rGuXjvHMRS/pIkHUNTWoS2jxFI/MQYONs/IrjAvi/0tuQLZaIBXAyQ4o1nmIzlzSYL6hDJ57zTWiEqPFH+BBgv/TqK/lxY3ojAXne4WD8jOFlqjq92LAmDLo6Qbezd+qBAZjPFIr2JNL38koxngwHXABsHUrpY5RzTRNVEjHNcOnEyCot2/nD3QJnMZoSnMUDHgkqyZkXwdebZ00PFo5/Dzo2WDP/Zu0eNUnGbvfTG+6RIImMmTj4l76JnkhyCaP/VP5iAQaQX9arrW6ZQ0cyDc8ZF3TcALA/7+LKs65XniI59KC55kNA/dpxoyaLCSphs9rksalbc2zq5uoTv0/2WkIYhMcCk5hKEDMxfwZ4MaQe7Au961iOyA6EwYokwTtqe3dOcxasdge6ehfu1nhlLI7QQYYWQ3R6ZnLv89dK2ZhB2OBN4JT69+IP7mSZejoTje97+oYgt7HELhZoB3FzzDh+4mMCs+HGJGWjEmBYPCPxn0S8ozaYdwwWCWv8O8C5qj78lIMHEbBo35I7I3imCU9ok9QHBhI4wgA6c0e5VZBPtDuQDd8TwCxylmRcZ1k=";

    private static final String DEFAULT_CLUB_SKIN_VALUE =
            "ewogICJ0aW1lc3RhbXAiIDogMTc4MTcwMDQ1MzU0NSwKICAicHJvZmlsZUlkIiA6ICIxNzNkZTMxZjIzODE0YzY1YjVmZWMyMTAyYmIxZjExNSIsCiAgInByb2ZpbGVOYW1lIiA6ICJCSVROVyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS8yNTgwNzU4ZDE1YTY2YTU5MWU3NTM5OWI3MzdlMjA0MWVlMGI2YWI2NTk1MWM0NTc1ZTg3YzdjYWM5ZDk1NDg5IiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=";
    private static final String DEFAULT_CLUB_SKIN_SIGNATURE =
            "mxjbjIHXbIvHcG5SkmlthSYwriXW/K2nVClbI4HkqDeMdiQ5E/nKv5AVi9Ps+5XEg6cUTnFmhc778c0EiKdwsBxcEmDzfVQ4idkDdOgWGPQX0q8hrSyOeg43bJAGry+4q9qU9u12ILIFtGd3CfNJChYC1FYH2cH9lxCXEZnMnsajtKJB9PsSJ1WJ5vc/8WnDv58Tt2Rb6+eF8FVVnYP6m0WWr1sTd9HGp6QUmBeWR7pFntDMyaZ/E8k2mBhzWDvcl9GKOjStHkrJDRIzoMKz6VrSOycQzLwoBoU4s1ZwhPHI8JrZa1YJNhq3SVzim1fZvIkXQtof4RBy+HsbDnTzeSkXCL41XyjRZFSERkrcczkE4At0RgrhbZJuNXgH+9E7sUp+DR+NEf43v/00yzaaSOXzX5wdOk3Meo9XZKe3dilFLwkWrpJUYuoYG/hf6QeZA4m7iXIIfouUatbUOrW0ziUeW4yIyUsIlBtCbCD74cssLQ4tSPWs1f4dDeKt1rGbdYUiPQ7XRyhFomMOLSXLK+niIiJ/4WsIRrUjnRSojtXzjXQXeDYPaZeloy6T6yFb+kpkxIvbE5uDx4t4XXmjO7JO82QZtRIijwcuWF+jKf/xjtUVulhnJ8OXtMFQ/j11YFGmweXLxifMagEcH9gmyILyvJQMwKXA7C1jkne6yOs=";
    private static final String SKIN_SCARLETT_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTczNzQxNDc4Mzc0NywKICAicHJvZmlsZUlkIiA6ICIzY2I3YTA3YWY3ZjM0ZWZiYTlkNGI4ODQ3NDM4Mzc0ZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJBUkJVWklLMTIwMTMiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOTA5MTg3NzFkZjZkYmQ3ZTk5ZTY0YmY0M2E1M2E0NTJjMDQzMjNhN2ViYjc5NjJlNjU5MDdjNDA2MGJkNGEzNSIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9";
    private static final String SKIN_SCARLETT_SIG = "P37BkW71XwNzwBRRQGy9TAch/Lp1aknPRPL3skariSq/eOIiLSzCP7Hcb3AD1vvajN8UupACmeF3uWi4vcMgJp4H13A6vfee2TYVKkqRx6txDoS5esPGftm3KnRb4iE4pgNPN6cIR8nj/aQ80tm3IZG9GNZXHhAd5myXMU2NJ/EeBMrCD1RwxWyrorNRzukQL8niaJpo/Sk54fTIipHiGs3XElt8+gpOHj4gaPuxbYAqRUmT9+zFoNptsDh4m5HT0VrA5NVj1jizmk8HIa4erkNkQIq89610NkIbR6qGRJ5RBc2u7MuBd0Bl0t3saX20LNfFhILS6bBJSq4AAxwLdEXtNKifqHOa6g1E9JkJl7d6fvzhCQ1IfTyuFB32OvHoOZbvGBrRPeflmYdQyP6DWEXGwU2NpuN8mT9W/G3uDFGF9rbYzfm1BuTxekDf6lWbbQ++UwCYIHcfyKjfnD2EPDAFPquJkz+msIvWRqMqiA1LjsyxdI9qj73TmZCkhq0WroQSHtV1Mxsp1WamrKBO7ASBBwFsggqFz4uoG9Cvli0dJIvLnkIrQnmLlhL6RY66P1f8GCkzmf84IuHeMBVSoQ9mYIhjhMEazjfgChlH9oRIk4NENWtb3Ge1ydFD3wIiJvDWtYCjEeh6EpVa1OZRXKHM5KhxWWMMcv633JXASQY=";
    private static final String SKIN_RUBY_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTYzMDEwOTIzNDU0MywKICAicHJvZmlsZUlkIiA6ICJiNjM2OWQ0MzMwNTU0NGIzOWE5OTBhODYyNWY5MmEwNSIsCiAgInByb2ZpbGVOYW1lIiA6ICJCb2JpbmhvXyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS80MTAwNTg3NjM3M2Y3OWE2MTAxYTc4ZTdiYjBlNmE4ODI5N2IyMzViMGQ0ZTlkMmJmNjQxMGZjNDQ5NGJjZTdjIgogICAgfQogIH0KfQ==";
    private static final String SKIN_RUBY_SIG = "G8V/lkNHuSSLTJhvXRxV/rADO2bb071tItxlXJSBrWljdJeqTae6VwijDEM+BAeT3Dl5fbmwfUEZ2LKlD4DnnEKmI9JEGZ8Vup/nhegHvg4eetywRzXG+A6tSOQgql8dgKIkIg3hOC9n1b1w6ryAKh4KnBlt5npcZSgVzpWgCViGUKdMgADSdcCgP4ugEnpbkWUD4wYZ4Pj9Ug5yQKpHzp5ZCZ/CbZBbQ8hLQjbPBdl0XOqTdsW4aH8qtMnkWipOFpdOT+vP9WgH56aQZWLaDtchptD8tBeTnMxWKv3W6y0+fTCQhYiT86wjcejIsAOfVHOtjA5jo2g1nMccGt/VdwdUQJVioa6s22tldhTdgdir1tqjuB0i7QssFTWC/uR5Cpi2BjGW1QQW9g6c+nF3apsdaK+bWWmAdk+m390qd0pjY9CFjkVCriZJVX92toZI1g8J98wtrirwZXjPARKcbb6d6nDQZf16tfRCn6U+rEmYNFuW+pDlq380H4Gb5hty6zWogReKnB5SsuKaIryLNp9NxqHhu1xSMDL8f/5xhSahjexaGeVAnKuih8Tgee5FMAsE0cDAytp9pIh2od+YgIKriFQWJmUjb8e/8sSfuZxGwbrXuE8wcxODDtI3hWtUPDzFVnyd4F9i6TwsrhKaFdszDhvG8CNLuwgsUv9bJp8=";
    private static final String SKIN_KAT_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTYxOTg5NDgwMTcyNSwKICAicHJvZmlsZUlkIiA6ICJhYTZhNDA5NjU4YTk0MDIwYmU3OGQwN2JkMzVlNTg5MyIsCiAgInByb2ZpbGVOYW1lIiA6ICJiejE0IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzMwOGZmYTNmN2M2ZjlmMjU3YWFjZWQ1NTVhMjAxNjExZGVmYzg4MzQxNTAzMjJkZmJjY2RmMTEwNTg5YWVjOWQiCiAgICB9CiAgfQp9";
    private static final String SKIN_KAT_SIG = "saTm6SIBUoOf+w8+8CtCmyGMf4y9ayVCWEDobE/V+/zXIxehKQGL2oOSXsQZJhWlw947LZkrV2jyLSuMxcQFYpBKZDRhTVLsh3Fy79sTyC9QKEHVYcceCbaFO+9/wo798dpfO2WKX2rfgQ5Reax1i++DMeah1WdYjdzkdR1F45ljJb7gMd7U3CQIDcNmdZR3QY8+sUkJVEK5HOE53Mo0FCoNV6ETP7uXppHBOqTaTPBttLg/WXtWL7M7MoH2uvU6X6tfsHacNFss0vcHUL5O+NS1nQzHrXS2B4tw53v9WCbZhZLLDtLs05uU9lsOgMf/prxcXUzY03COEYTPGo/VLnva7KrEZSSZ9NjdG/SCLV5CtVpAuJAl9DyNCSULKmoS4rZDU6GwC/ltK2AaWTed3zJd/2D0n1eStutkh4o/+P3lPrfKXsrDCc5pzWVuxfnS/JIUk55Wkf6vga4NcX1/9Z3F3kCak1XjMH/LJT2d5JG4KWzCRobohvhAVNyzF0Epx+XUAvhGuFpQ6sjhc0FbVxAGO9j3EZp9jB0nHOXs/Py51vTJHEiOrDDgh+6It/vuDtMxDs+jw4ivzN3TqaVS0wmHk0sIfbz+0eG9RUMkpPQtMbLlkLcVOxCmT1UnxXbNzZ4WeZxw12fzJmK5m4Uk8zqSKA7MIuzaF80AmfGOJz0=";
    private static final String SKIN_SIENNA_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTYyMTQ3NjgxMDkxMSwKICAicHJvZmlsZUlkIiA6ICIzOWEzOTMzZWE4MjU0OGU3ODQwNzQ1YzBjNGY3MjU2ZCIsCiAgInByb2ZpbGVOYW1lIiA6ICJkZW1pbmVjcmFmdGVybG9sIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2ZmNmViMTgyYmY0MTQ0NzcyNjVlZWVkNjE3MmIyMDU0NjE2MDlhMDJkYmQ1MTQ1ZDA0YTY5YzcyMjJmNDkyMzMiCiAgICB9CiAgfQp9";
    private static final String SKIN_SIENNA_SIG = "JzeMHdc0IGHZ085D96m46NhQBN7dgPB4qHbLB3/JgF/2gxk7BZ6hcAGKSMig+TfhcqUkgsdUOQSTXoVir8A1B3RmejKMkXPsW1po8ormz+bz2HU5ffdwEydqxIVQaW3ask/lTo+8b5F5MPcjjExRInoDOP+HLtuxUu4aeJZiJJ1G38sW5tOcJoHVfsDLTZ6zosN0g8Wyahtq0E4g2oEBxFZRMepAm5SKGEvKeZZvi5NBGkKK8my11+7q8DJNLTgnWu1Haxlgwpl5Drcy+mRnmYEtYYe1KAiU9W3I8gc+88kz1IhwcCfundfSLR7VGhsWuHIcZvmkZ108cXbCRPVn7RlhyadC2d2zYgqEvgdXQatL1kud4tDNbdrLjzKvv+yEW3Rrpsar8b5Zc8N9skjkv4IHOXa1Mq/uynja3srBzr5AUtQxNvbQzt+c1s88HzK6QcwMJAOvnFQipx8EdwBYzx8iIA3Xp+RFz+foLMxaBex2gJ8SeHLts49ny4ReMmOPa1lTqxnFw+OhNKAuxQBAvgpT4G/vbJ4LGnPLsKsh0OivGUpjpwAFHCV0BowndW4WTHEbKGtONkVz3LyvDgST4Bw79ZImuTst8epeZJlg+n/VIYmuQmv5kewmksjZSX8BVAGCK3EVAZJEC9Dt1FOkcDtl4FgCJYgXE45Exm2XdzM=";
    private static final String SKIN_ROXIE_VAL = "ewogICJ0aW1lc3RhbXAiIDogMTc5NTczOTQ4NjU1NSwKICAicHJvZmlsZUlkIiA6ICJmODJmNTQ1MDIzZDA0MTFkYmVlYzU4YWI4Y2JlMTNjNyIsCiAgInByb2ZpbGVOYW1lIiA6ICJSZXNwb25kZW50cyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9lN2I3NTY0NDVhZGM5NTRkNzg4MzhmZjkyYjNkODljZTQ3MjFjMWZlMWUxNzdjOGIzOTdmNjU2Y2Q2YTQzMWE1IgogICAgfQogIH0KfQ==";
    private static final String SKIN_ROXIE_SIG = "VsUWUTTY6CPy19ZeH7Wet/aWhVWm3jxRLzRHUykdwJ354IF37haOWyz6JSmQnU/p+fVfE/qgEWYN8gOOn6+cP28RpgFKxAalvPDeY0uN84YBJeucLriHl6bwslYLsskJcWdUzpQ1Ascam7mDTQQPOUIvGcmsKZjH/TWk5XZf5Pl62WiaHfgxwjS7QFy5GOCHO+L48WRkoWBKS/4162nWbaBpunPLbPCAvE80YZJT+pQgar5fptSDSrzYCOqR6vYN/F0dhqS+DK/bc9Inm6E2T2QpcQOb8lnjueX66uukcOP7EV+Np9vJXwUXoQnCx0e5jMONc12MDUAXrRnOCL2F0KjyPG2bpGpDWGf08fXN/1bXDEetFq5KyUNIUS4ic2AYy+Jzp+HGmYZtLWSGtV61dbVGlwwMedbkJFypNt8nNC7Dn2K2wpo7YggIau4pW52339oAfQvrM0QoArNwyLjuXdB2k+YUFBX9XfboATaVMA/AQvEFS0M0jbE+LKDyBGZwhAPdlVoIYlviuCraK5KoBBOZtHrvwcjzymjGsmz3MGm7dg6c4mhcqeLtia1MWk+InMbJ11kG16n8V681GFMsg4RB3naq7FsyfvQK6rhDKlB8nHk2AOh6kUu6wsskYIP+utP6vKNhfTEi3nV2xo98UBC1w7bjRarFB6GcEky0R5c=";
    private static final String DEFAULT_VIP_CLUB_SKIN_VALUE =
            "ewogICJ0aW1lc3RhbXAiIDogMTc5NTczNjI3NTQwNywKICAicHJvZmlsZUlkIiA6ICJlYjM0ODc2ODEyZDU0YjVhOGJkZmEwY2U0YWQwNDNkMyIsCiAgInByb2ZpbGVOYW1lIiA6ICJSYXJlczUwMDAiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMTk4ZGMyYjJkYzEzOTFhYTk0ZTU3ZTU5MWEwYWY4YTA4NWUwYWU0ZjU1M2NhYTMwMmZjYzI1ZWM0MzhmOWM4IiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=";
    private static final String DEFAULT_VIP_CLUB_SKIN_SIGNATURE =
            "SsGxC1/Fxa/EqeFJ6L6QFjDZOtNPcYeWKqC+psgbbbRTUVY7KFwiwG+Ti1nPxDn9vhffl3yLIxJsEYDJ+VlpcfjUTLh2tVUsKwNKWzWN5nCua+mONpQVbEWz3af4tEYxo23VzbXmlWLmS7hur53CxO5gVCbufVdKwVrukZUp3NrHOOTMbIo0rqjS30qjRSFSrkwdn9xlsDb2BORwuijsVV1GkYXkErAIyNczAaKYruBCKbo69aL8xBIZCV25W7SR20z1qgU/UM7EYLXP5c+Rv6jOP+mKzuY93ez5r2QBt4wpWNoczVE8KKoLqfpNqMbhTBp83ZWAfuwwEFB/TioGZI5Dz+9LlOAZc2nbjsQ88ZU4AwxStbf/i6RLDJyXRhYH5Myoxfzgwk3LgpsfQ+FF145FBMOEzfqug6TlkALB0wHOdKNdhw30PlLOE3Vfz9i6lunK4KyZfMl+uW4b+bL1on4oUdIRPbgizrZTexVjdZByMGTIiDJmAWgDkjnBVQ6AJLHbkVZoEjzOpbVhm+O1Vv0nwLRmrgbAGwfHyGlvHDXV3MCyW9bTLfDmAkrBox+KNFNN6AhVl8JukzzHPAevpt558rm8pBqCMqPupFvwjiBDQr3tf2ZEfL8DRW5g37wtbIDSaU3A5JAXyKMVVLWPxJBtwQnuSZ0gy4AWbxaZb+8=";

    private record SectionProfile(String npcName, int copySkinNpcId, String skinName, String skinValue, String skinSignature) {}

    private String bellHologramTextStandard = "&#0CBF93✦ &#BAE6FDʀɪɴɢ ғᴏʀ ʙᴜᴛʟᴇʀ &#0CBF93✦";
    private String bellHologramTextVip = "&#FACC15✦ &#FEF08Aʀɪɴɢ ғᴏʀ ᴠɪᴘ ʙᴜᴛʟᴇʀ &#FACC15✦";
    private String bellHologramTextClub = "&#EC4899✦ &#FBCFE8ʀɪɴɢ ғᴏʀ ᴄʟᴜʙ ɢɪʀʟ &#EC4899✦";
    private String bellHologramTextVipClub = "&#F43F5E✦ &#FDE68Aʀɪɴɢ ғᴏʀ ᴠɪᴘ ᴄʟᴜʙ &#F43F5E✦";

    private final Map<Section, SectionProfile> sectionProfiles = new EnumMap<>(Section.class);
    private final Map<String, StaffPersona> casinoRoster = new LinkedHashMap<>();
    private final Map<String, StaffPersona> clubRoster = new LinkedHashMap<>();

    private final Map<String, ButlerStation> stations = new LinkedHashMap<>();
    private final Map<CategoryType, List<MenuItemSpec>> catalog = new EnumMap<>(CategoryType.class);
    private final Map<String, MenuItemSpec> itemsById = new LinkedHashMap<>();

    private final Map<String, ButlerSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<String, ButlerSession> activeByBellKey = new ConcurrentHashMap<>();
    private final Map<UUID, ButlerSession> activeByCaller = new ConcurrentHashMap<>();
    private final Map<Integer, ButlerSession> activeByNpcId = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> doorHoldersByStation = new ConcurrentHashMap<>();
    private final Map<String, Long> bellCooldownUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Long> clickDebounceUntil = new ConcurrentHashMap<>();
    private final Map<UUID, String> pendingBellBind = new ConcurrentHashMap<>();
    private final Map<String, BlockData[]> savedClosedDoors = new ConcurrentHashMap<>();
    private final Map<String, TextDisplay> bellHologramsByKey = new ConcurrentHashMap<>();
    private final Set<UUID> backstageTestPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> guardDenyCooldowns = new ConcurrentHashMap<>();

    private Listener citizensNpcListener;
    private CasinoButlerGUI guiListener;
    private BukkitTask tickTask;
    private BukkitTask bellRefreshTask;
    private CasinoStaffService staffService;

    // Reflection caches for MyFurniture target resolution (zero compile-time hard coupling)
    private boolean mfReflectionInit = false;
    private Object mfPlacedManagerInstance;
    private Method mfTargetByPlayerMethod;
    private Method mfPlacedByBlockMethod;
    private Method mfPlacedByEntityMethod;
    private Method mfPlacedNearMethod;
    private Method mfTargetGetPlacedMethod;
    private Method mfPlacedGetIdMethod;
    private Method mfPlacedGetLocMethod;
    private Method mfPlacedGetCreationMethod;
    private Method mfDisplayGetBoxesMethod;
    private Method mfBoxGetPointsMethod;

    public CasinoButlerService(DCCosmetics plugin, CasinoVipService vipService) {
        this.plugin = plugin;
        this.vipService = vipService;
        this.configFile = PluginPaths.resolveConfigFile(plugin.getDataFolder(), PluginPaths.DIR_EVENTS, "casino_butler.yml");
    }

    public void init() {
        purgeTaggedHolograms(TAG_NPC_HOLO);
        purgeTaggedHolograms(TAG_BELL_HOLO);
        loadConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        this.guiListener = new CasinoButlerGUI();
        Bukkit.getPluginManager().registerEvents(this.guiListener, plugin);
        registerCitizensHookIfPresent();

        if (tickTask != null) tickTask.cancel();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllSessions, 2L, 2L);
        if (bellRefreshTask != null) bellRefreshTask.cancel();
        bellRefreshTask = Bukkit.getScheduler().runTaskLater(plugin, this::refreshBellHolograms, 40L);
        if (staffService == null) {
            staffService = new CasinoStaffService(plugin, this, vipService);
        }
        staffService.init();
        plugin.getLogger().info("[CasinoButler] Initialized with " + stations.size()
                + " backstage station(s) and " + itemsById.size() + " modular menu item(s).");
    }

    public void shutdown() {
        if (staffService != null) {
            staffService.shutdown();
        }
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        if (bellRefreshTask != null) {
            bellRefreshTask.cancel();
            bellRefreshTask = null;
        }
        // Clean up active butler NPCs and guarantee every secret wall door is closed synchronously
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder() instanceof CasinoButlerGUI gui) {
                gui.returnCashoutItemsTo(online);
            }
        }
        for (ButlerSession session : new ArrayList<>(activeSessions.values())) {
            Player p = Bukkit.getPlayer(session.callerUuid);
            if (p != null && p.getOpenInventory().getTopInventory().getHolder() instanceof CasinoButlerGUI) {
                p.closeInventory();
            }
            cleanupSessionImmediate(session);
        }
        cleanupBellHolograms();
        purgeTaggedHolograms(TAG_NPC_HOLO);
        purgeTaggedHolograms(TAG_BELL_HOLO);
        doorHoldersByStation.clear();
        for (ButlerStation st : stations.values()) {
            closeDoorBlocks(st);
        }
        HandlerList.unregisterAll(this);
        if (guiListener != null) {
            HandlerList.unregisterAll(guiListener);
            guiListener = null;
        }
        if (citizensNpcListener != null) {
            HandlerList.unregisterAll(citizensNpcListener);
            citizensNpcListener = null;
        }
        activeSessions.clear();
        activeByBellKey.clear();
        activeByCaller.clear();
        activeByNpcId.clear();
        bellCooldownUntil.clear();
        clickDebounceUntil.clear();
        pendingBellBind.clear();
        backstageTestPlayers.clear();
        guardDenyCooldowns.clear();
    }

    private void registerCitizensHookIfPresent() {
        if (citizensNpcListener != null) {
            HandlerList.unregisterAll(citizensNpcListener);
            citizensNpcListener = null;
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
            citizensNpcListener = new ButlerCitizensListener();
            Bukkit.getPluginManager().registerEvents(citizensNpcListener, plugin);
        }
    }

    // =========================================================================
    // Configuration & Catalog Loader (Events/casino_butler.yml)
    // =========================================================================

    public void loadConfig() {
        if (!configFile.exists()) {
            writeDefaultConfig();
        }
        config = YamlConfiguration.loadConfiguration(configFile);

        bellFurnitureId = config.getString("settings.bell-furniture-id", "scifi_bedroom_decoration_lamp");
        adminPermission = config.getString("settings.admin-permission", "dcessentials.admin");
        bellCooldownMs = Math.max(5, config.getInt("settings.bell-cooldown-seconds", 45)) * 1000L;
        idleTimeoutMs = Math.max(10, config.getInt("settings.idle-timeout-seconds", 30)) * 1000L;
        maxCallerDistance = Math.max(4.0, config.getDouble("settings.max-caller-distance", 10.0));
        stopDistance = Math.max(1.5, Math.min(4.0, config.getDouble("settings.stop-distance", 2.2)));
        maxAutoStationDistance = Math.max(8.0, config.getDouble("settings.max-station-auto-distance", 45.0));
        npcWalkSpeed = (float) Math.max(0.5, Math.min(2.0, config.getDouble("settings.npc-walk-speed", 1.05)));
        vipDiscountPct = Math.max(0.0, Math.min(90.0, config.getDouble("settings.vip-discount-pct", 0.0)));
        blockWhenInventoryFull = !"DROP".equalsIgnoreCase(config.getString("settings.inventory-full-mode", "BLOCK"));

        backstageGuardRadius = Math.max(2.5, Math.min(16.0, config.getDouble("settings.backstage-guard-radius", 5.5)));
        guardKnockbackHorizontal = Math.max(0.3, Math.min(2.2, config.getDouble("settings.guard-knockback-horizontal", 0.95)));
        guardKnockbackVertical = Math.max(0.1, Math.min(0.9, config.getDouble("settings.guard-knockback-vertical", 0.36)));
        bellHologramEnabled = config.getBoolean("settings.bell-hologram-enabled", true);
        bellHologramYOffset = Math.max(0.4, Math.min(2.5, config.getDouble("settings.bell-hologram-y-offset", 1.08)));
        bellHologramScale = (float) Math.max(0.35, Math.min(1.5, config.getDouble("settings.bell-hologram-scale", 0.58)));
        bellHologramTextStandard = config.getString("settings.bell-hologram-text-standard", "&#0CBF93✦ &#BAE6FDʀɪɴɢ ғᴏʀ ʙᴜᴛʟᴇʀ &#0CBF93✦");
        bellHologramTextVip = config.getString("settings.bell-hologram-text-vip", "&#FACC15✦ &#FEF08Aʀɪɴɢ ғᴏʀ ᴠɪᴘ ʙᴜᴛʟᴇʀ &#FACC15✦");
        bellHologramTextClub = config.getString("settings.bell-hologram-text-club", "&#EC4899✦ &#FBCFE8ʀɪɴɢ ғᴏʀ ᴄʟᴜʙ ɢɪʀʟ &#EC4899✦");
        bellHologramTextVipClub = config.getString("settings.bell-hologram-text-vip-club", "&#F43F5E✦ &#FDE68Aʀɪɴɢ ғᴏʀ ᴠɪᴘ ᴄʟᴜʙ &#F43F5E✦");

        sectionProfiles.clear();
        sectionProfiles.put(Section.STANDARD, loadSectionProfile("STANDARD", "&#0CBF93&lCasino Butler", 0, "colinPAPA", SKIN_COLIN_VAL, SKIN_COLIN_SIG));
        sectionProfiles.put(Section.VIP, loadSectionProfile("VIP", "&#FACC15&lVIP Butler", 0, "ToshioXtreme", SKIN_TOSHIO_VAL, SKIN_TOSHIO_SIG));
        sectionProfiles.put(Section.CLUB, loadSectionProfile("CLUB", "&#EC4899&lClub Girl", 0, "BITNW", DEFAULT_CLUB_SKIN_VALUE, DEFAULT_CLUB_SKIN_SIGNATURE));
        String vipClubKey = config.contains("sections.VIP_CLUB") ? "VIP_CLUB" : (config.contains("sections.VIPCLUB") ? "VIPCLUB" : "VIP_CLUB");
        sectionProfiles.put(Section.VIP_CLUB, loadSectionProfile(vipClubKey, "&#F43F5E&lVIP Club Girl", 0, "Lenticchie", DEFAULT_VIP_CLUB_SKIN_VALUE, DEFAULT_VIP_CLUB_SKIN_SIGNATURE));

        loadStaffRosterFromConfig();
        loadStationsFromConfig();
        loadCatalogFromConfig();
        refreshBellHolograms();
    }

    private void loadStaffRosterFromConfig() {
        casinoRoster.clear();
        clubRoster.clear();

        // Default 6 VIP Casino Butlers (3 Men + 3 Women)
        registerDefaultStaff(casinoRoster, new StaffPersona("toshio", "Toshio", "Gentleman", false, "ToshioXtreme", SKIN_TOSHIO_VAL, SKIN_TOSHIO_SIG));
        registerDefaultStaff(casinoRoster, new StaffPersona("colin", "Colin", "Gentleman", false, "colinPAPA", SKIN_COLIN_VAL, SKIN_COLIN_SIG));
        registerDefaultStaff(casinoRoster, new StaffPersona("rykun", "Rykun", "Gentleman", false, "RykunOcara", SKIN_RYKUN_VAL, SKIN_RYKUN_SIG));
        registerDefaultStaff(casinoRoster, new StaffPersona("lazulite", "Lazulite", "Lady", false, "Lazulite_Ztone", SKIN_LAZULITE_VAL, SKIN_LAZULITE_SIG));
        registerDefaultStaff(casinoRoster, new StaffPersona("aria", "Aria", "Lady", false, "8Bits1Byte", SKIN_ARIA_VAL, SKIN_ARIA_SIG));
        registerDefaultStaff(casinoRoster, new StaffPersona("vesper", "Vesper", "Lady", false, "xX_Employment_Xx", SKIN_VESPER_VAL, SKIN_VESPER_SIG));

        // Default 7 Club Girls
        registerDefaultStaff(clubRoster, new StaffPersona("jade", "Jade", "Lady", true, "BITNW", DEFAULT_CLUB_SKIN_VALUE, DEFAULT_CLUB_SKIN_SIGNATURE));
        registerDefaultStaff(clubRoster, new StaffPersona("scarlett", "Scarlett", "Lady", true, "Francyvol", SKIN_SCARLETT_VAL, SKIN_SCARLETT_SIG));
        registerDefaultStaff(clubRoster, new StaffPersona("ruby", "Ruby", "Lady", true, "Bobinho_", SKIN_RUBY_VAL, SKIN_RUBY_SIG));
        registerDefaultStaff(clubRoster, new StaffPersona("velvet", "Velvet", "Lady", true, "Rares5000", DEFAULT_VIP_CLUB_SKIN_VALUE, DEFAULT_VIP_CLUB_SKIN_SIGNATURE));
        registerDefaultStaff(clubRoster, new StaffPersona("kat", "Kat", "Lady", true, "bz14", SKIN_KAT_VAL, SKIN_KAT_SIG));
        registerDefaultStaff(clubRoster, new StaffPersona("sienna", "Sienna", "Lady", true, "deminecrafterlol", SKIN_SIENNA_VAL, SKIN_SIENNA_SIG));
        registerDefaultStaff(clubRoster, new StaffPersona("roxie", "Roxie", "Lady", true, "Respondents", SKIN_ROXIE_VAL, SKIN_ROXIE_SIG));

        readRosterOverrides("staff-roster.casino", casinoRoster, false);
        readRosterOverrides("staff-roster.club", clubRoster, true);
    }

    private static void registerDefaultStaff(Map<String, StaffPersona> map, StaffPersona p) {
        map.put(p.id(), p);
    }

    private void readRosterOverrides(String path, Map<String, StaffPersona> target, boolean club) {
        ConfigurationSection sec = config.getConfigurationSection(path);
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s == null) continue;
            String id = key.toLowerCase(Locale.ROOT);
            StaffPersona prev = target.get(id);
            String name = s.getString("display-name", prev != null ? prev.displayName() : key);
            String gender = s.getString("gender", prev != null ? prev.gender() : "Lady");
            String skinName = s.getString("skin-name", prev != null ? prev.skinName() : name);
            String skinVal = s.getString("skin-value", prev != null ? prev.skinValue() : "");
            String skinSig = s.getString("skin-signature", prev != null ? prev.skinSignature() : "");
            if (prev != null && skinVal != null && skinVal.equals(prev.skinValue()) && (skinSig == null || skinSig.isBlank())) {
                skinSig = prev.skinSignature();
            }
            target.put(id, new StaffPersona(id, name, gender, club, skinName,
                    skinVal != null ? skinVal : "", skinSig != null ? skinSig : ""));
        }
    }

    private SectionProfile loadSectionProfile(String yamlKey, String defName, int defCopyId, String defSkinName, String defVal, String defSig) {
        String p = "sections." + yamlKey;
        String val = config.getString(p + ".skin-value", defVal);
        String sig = config.getString(p + ".skin-signature", defSig);
        if (val != null && val.equals(defVal) && (sig == null || sig.isBlank())) {
            sig = defSig;
        }
        return new SectionProfile(
                config.getString(p + ".npc-name", defName),
                config.getInt(p + ".copy-skin-from-npc-id", defCopyId),
                config.getString(p + ".skin-name", defSkinName),
                val != null ? val : "",
                sig != null ? sig : ""
        );
    }

    private void loadStationsFromConfig() {
        stations.clear();
        ConfigurationSection sec = config.getConfigurationSection("stations");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection stSec = sec.getConfigurationSection(id);
            if (stSec == null) continue;
            ButlerStation station = new ButlerStation(id.toLowerCase(Locale.ROOT), Section.fromString(stSec.getString("section", "STANDARD")));
            station.setGuardRegion(stSec.getString("guard-region", ""));

            ConfigurationSection sp = stSec.getConfigurationSection("spawn");
            if (sp != null) {
                World w = Bukkit.getWorld(sp.getString("world", "lowercity"));
                if (w != null) {
                    station.setSpawnLocation(new Location(w,
                            sp.getDouble("x"), sp.getDouble("y"), sp.getDouble("z"),
                            (float) sp.getDouble("yaw", 0.0), (float) sp.getDouble("pitch", 0.0)));
                }
            }

            List<Map<?, ?>> doorList = stSec.getMapList("door");
            for (Map<?, ?> m : doorList) {
                String world = m.get("world") != null ? String.valueOf(m.get("world")) : "lowercity";
                int x = toInt(m.get("x"), 0);
                int y = toInt(m.get("y"), 64);
                int z = toInt(m.get("z"), 0);
                String data = m.get("closed-data") != null ? String.valueOf(m.get("closed-data")) : "minecraft:polished_blackstone_bricks";
                station.getDoorBlocks().add(new BlockCoord(world, x, y, z, data));
            }

            List<Map<?, ?>> bellList = stSec.getMapList("bells");
            for (Map<?, ?> m : bellList) {
                String world = m.get("world") != null ? String.valueOf(m.get("world")) : "lowercity";
                int x = toInt(m.get("x"), 0);
                int y = toInt(m.get("y"), 64);
                int z = toInt(m.get("z"), 0);
                double fx = toDouble(m.get("fx"), Double.NaN);
                double fy = toDouble(m.get("fy"), Double.NaN);
                double fz = toDouble(m.get("fz"), Double.NaN);
                station.getBellLocations().add(new BlockCoord(world, x, y, z, "", fx, fy, fz));
            }

            recomputeStationGeometry(station);
            stations.put(station.getId(), station);
        }
    }

    private void loadCatalogFromConfig() {
        for (CategoryType ct : CategoryType.values()) {
            catalog.put(ct, new ArrayList<>());
        }
        itemsById.clear();

        ConfigurationSection menuSec = config.getConfigurationSection("menu");
        if (menuSec == null) return;

        for (CategoryType ct : CategoryType.values()) {
            ConfigurationSection catSec = menuSec.getConfigurationSection(ct.id());
            if (catSec == null) continue;
            for (String itemId : catSec.getKeys(false)) {
                ConfigurationSection is = catSec.getConfigurationSection(itemId);
                if (is == null) continue;
                String name = is.getString("name", itemId);
                Material mat = Material.matchMaterial(is.getString("material", ct == CategoryType.CUISINE ? "COOKED_BEEF" : "POTION"));
                if (mat == null) mat = (ct == CategoryType.CUISINE ? Material.COOKED_BEEF : Material.POTION);
                double price = Math.max(0.0, is.getDouble("price", 100.0));
                boolean vipOnly = is.getBoolean("vip-only", false);
                boolean glint = is.getBoolean("glint", false);
                Color color = parseHexColor(is.getString("potion-color", "#FACC15"));
                double chipDenom = is.getDouble("chip-denomination", 0.0);
                List<String> desc = is.getStringList("lore");

                List<EffectSpec> effects = new ArrayList<>();
                for (String rawEff : is.getStringList("effects")) {
                    EffectSpec parsed = parseEffectSpec(rawEff);
                    if (parsed != null) effects.add(parsed);
                }

                MenuItemSpec spec = new MenuItemSpec(
                        itemId.toLowerCase(Locale.ROOT), ct, name, mat, price, vipOnly, glint,
                        color, chipDenom, desc, effects
                );
                catalog.get(ct).add(spec);
                itemsById.put(spec.id(), spec);
            }
        }
    }

    public void saveStationsToConfig() {
        if (config == null) config = new YamlConfiguration();
        config.set("stations", null);
        for (ButlerStation st : stations.values()) {
            recomputeStationGeometry(st);
            String base = "stations." + st.getId();
            config.set(base + ".section", st.getSection().name());
            if (st.getGuardRegion() != null && !st.getGuardRegion().isBlank()) {
                config.set(base + ".guard-region", st.getGuardRegion());
            }
            if (st.getSpawnLocation() != null && st.getSpawnLocation().getWorld() != null) {
                Location s = st.getSpawnLocation();
                config.set(base + ".spawn.world", s.getWorld().getName());
                config.set(base + ".spawn.x", Math.round(s.getX() * 100.0) / 100.0);
                config.set(base + ".spawn.y", Math.round(s.getY() * 100.0) / 100.0);
                config.set(base + ".spawn.z", Math.round(s.getZ() * 100.0) / 100.0);
                config.set(base + ".spawn.yaw", Math.round(s.getYaw() * 10.0) / 10.0);
                config.set(base + ".spawn.pitch", Math.round(s.getPitch() * 10.0) / 10.0);
            }
            List<Map<String, Object>> doors = new ArrayList<>();
            for (BlockCoord bc : st.getDoorBlocks()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("world", bc.world());
                m.put("x", bc.x());
                m.put("y", bc.y());
                m.put("z", bc.z());
                m.put("closed-data", bc.closedDataStr());
                doors.add(m);
            }
            config.set(base + ".door", doors);

            List<Map<String, Object>> bells = new ArrayList<>();
            for (BlockCoord bc : st.getBellLocations()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("world", bc.world());
                m.put("x", bc.x());
                m.put("y", bc.y());
                m.put("z", bc.z());
                if (bc.hasExactCoords()) {
                    m.put("fx", Math.round(bc.exactX() * 1000.0) / 1000.0);
                    m.put("fy", Math.round(bc.exactY() * 1000.0) / 1000.0);
                    m.put("fz", Math.round(bc.exactZ() * 1000.0) / 1000.0);
                }
                bells.add(m);
            }
            config.set(base + ".bells", bells);
        }
        try {
            config.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoButler] Failed saving Events/casino_butler.yml: " + e.getMessage());
        }
    }

    private void writeDefaultConfig() {
        configFile.getParentFile().mkdirs();
        YamlConfiguration def = new YamlConfiguration();

        def.set("settings.bell-furniture-id", bellFurnitureId);
        def.set("settings.admin-permission", adminPermission);
        def.set("settings.bell-cooldown-seconds", 45);
        def.set("settings.idle-timeout-seconds", 30);
        def.set("settings.max-caller-distance", 10.0);
        def.set("settings.stop-distance", 2.2);
        def.set("settings.max-station-auto-distance", 45.0);
        def.set("settings.npc-walk-speed", 1.05);
        def.set("settings.vip-discount-pct", 0.0);
        def.set("settings.inventory-full-mode", "BLOCK");
        def.set("settings.backstage-guard-radius", 5.5);
        def.set("settings.guard-knockback-horizontal", 0.95);
        def.set("settings.guard-knockback-vertical", 0.36);
        def.set("settings.bell-hologram-enabled", true);
        def.set("settings.bell-hologram-y-offset", 1.08);
        def.set("settings.bell-hologram-scale", 0.58);
        def.set("settings.bell-hologram-text-standard", "&#0CBF93✦ &#BAE6FDʀɪɴɢ ғᴏʀ ʙᴜᴛʟᴇʀ &#0CBF93✦");
        def.set("settings.bell-hologram-text-vip", "&#FACC15✦ &#FEF08Aʀɪɴɢ ғᴏʀ ᴠɪᴘ ʙᴜᴛʟᴇʀ &#FACC15✦");
        def.set("settings.bell-hologram-text-club", "&#EC4899✦ &#FBCFE8ʀɪɴɢ ғᴏʀ ᴄʟᴜʙ ɢɪʀʟ &#EC4899✦");
        def.set("settings.bell-hologram-text-vip-club", "&#F43F5E✦ &#FDE68Aʀɪɴɢ ғᴏʀ ᴠɪᴘ ᴄʟᴜʙ &#F43F5E✦");

        def.set("sections.STANDARD.npc-name", "&#0CBF93&lCasino Butler");
        def.set("sections.STANDARD.copy-skin-from-npc-id", 0);
        def.set("sections.STANDARD.skin-name", "colinPAPA");
        def.set("sections.STANDARD.skin-value", SKIN_COLIN_VAL);
        def.set("sections.STANDARD.skin-signature", SKIN_COLIN_SIG);
        def.set("sections.VIP.npc-name", "&#FACC15&lVIP Butler");
        def.set("sections.VIP.copy-skin-from-npc-id", 0);
        def.set("sections.VIP.skin-name", "ToshioXtreme");
        def.set("sections.VIP.skin-value", SKIN_TOSHIO_VAL);
        def.set("sections.VIP.skin-signature", SKIN_TOSHIO_SIG);
        def.set("sections.CLUB.npc-name", "&#EC4899&lClub Girl");
        def.set("sections.CLUB.copy-skin-from-npc-id", 0);
        def.set("sections.CLUB.skin-name", "BITNW");
        def.set("sections.CLUB.skin-value", DEFAULT_CLUB_SKIN_VALUE);
        def.set("sections.CLUB.skin-signature", DEFAULT_CLUB_SKIN_SIGNATURE);
        def.set("sections.VIP_CLUB.npc-name", "&#F43F5E&lVIP Club Girl");
        def.set("sections.VIP_CLUB.copy-skin-from-npc-id", 0);
        def.set("sections.VIP_CLUB.skin-name", "Lenticchie");
        def.set("sections.VIP_CLUB.skin-value", DEFAULT_VIP_CLUB_SKIN_VALUE);
        def.set("sections.VIP_CLUB.skin-signature", DEFAULT_VIP_CLUB_SKIN_SIGNATURE);

        // 14 Iconic Cocktails (12 floor classics + 2 VIP Signature)
        addDefaultDrink(def, "cocktails", "pornstar_martini", "&#FACC15&lPornstar Martini", 350, false, true, "#FBBF24",
                List.of("Chilled vanilla vodka shaken with fresh", "passionfruit and a prosecco chaser."),
                List.of("SPEED:120:1", "LUCK:120:0"));
        addDefaultDrink(def, "cocktails", "sex_on_the_beach", "&#FB7185&lSex on the Beach", 320, false, false, "#FB7185",
                List.of("Vodka, peach schnapps, orange nectar,", "and sun-ripened cranberry over crystal ice."),
                List.of("REGENERATION:120:0", "SPEED:120:0"));
        addDefaultDrink(def, "cocktails", "mango_daiquiri", "&#F59E0B&lMango Daiquiri", 280, false, false, "#F59E0B",
                List.of("Velvety golden mango purée whipped", "with aged white rum and pressed lime."),
                List.of("JUMP_BOOST:120:0", "LUCK:120:0"));
        addDefaultDrink(def, "cocktails", "mango_passion_fizz", "&#FCD34D&lMango Tango Cooler", 300, false, false, "#FCD34D",
                List.of("Crisp spiced rum, crushed island mango,", "and sparkling citrus soda over crushed ice."),
                List.of("SPEED:120:0", "HASTE:120:0"));
        addDefaultDrink(def, "cocktails", "espresso_martini", "&#D97706&lEspresso Martini", 380, false, false, "#78350F",
                List.of("Freshly pulled double espresso shaken hard", "with coffee liqueur and roasted beans."),
                List.of("HASTE:120:1", "NIGHT_VISION:120:0"));
        addDefaultDrink(def, "cocktails", "cosmopolitan", "&#EC4899&lCosmopolitan", 340, false, false, "#EC4899",
                List.of("Citron vodka, Cointreau, fresh lime,", "and ruby cranberry served in a frosted coupe."),
                List.of("REGENERATION:90:0", "LUCK:120:0"));
        addDefaultDrink(def, "cocktails", "mojito_royale", "&#34D399&lMojito Royale", 330, false, false, "#34D399",
                List.of("Muddled garden mint, raw cane sugar,", "lime zest, rum, and a champagne float."),
                List.of("SPEED:120:0", "WATER_BREATHING:120:0"));
        addDefaultDrink(def, "cocktails", "old_fashioned", "&#EA580C&lSmoked Old Fashioned", 400, false, false, "#C2410C",
                List.of("Small-batch bourbon stirred over hand-cut", "ice with Angostura bitters and orange peel."),
                List.of("RESISTANCE:90:0", "SATURATION:40:0"));
        addDefaultDrink(def, "cocktails", "negroni", "&#EF4444&lNegroni Classico", 420, false, false, "#DC2626",
                List.of("Equal parts botanical gin, Campari,", "and sweet red vermouth over rock crystal."),
                List.of("STRENGTH:90:0"));
        addDefaultDrink(def, "cocktails", "pina_colada", "&#FEF08A&lPiña Colada", 300, false, false, "#FEF08A",
                List.of("Silky coconut cream, pressed pineapple,", "and dark rum crowned with golden garnish."),
                List.of("REGENERATION:90:0", "SLOW_FALLING:90:0"));
        addDefaultDrink(def, "cocktails", "spicy_margarita", "&#84CC16&lSpicy Margarita", 360, false, false, "#84CC16",
                List.of("Reposado tequila, agave, lime nectar,", "and smoked sea-salt chili rim."),
                List.of("FIRE_RESISTANCE:120:0", "SPEED:120:0"));
        addDefaultDrink(def, "cocktails", "blue_hawaiian", "&#38BDF8&lBlue Hawaiian", 350, false, false, "#0284C7",
                List.of("Light rum, blue curaçao, pineapple,", "and chilled coconut mist."),
                List.of("DOLPHINS_GRACE:90:0", "NIGHT_VISION:120:0"));
        addDefaultDrink(def, "cocktails", "diamond_martini", "&#67E8F9&lDiamond Martini", 1250, true, true, "#22D3EE",
                List.of("VIP Reserve: Top-shelf sapphire distillate", "garnished with shimmering 24k gold dust."),
                List.of("LUCK:180:1", "SPEED:180:1", "ABSORPTION:120:1"));
        addDefaultDrink(def, "cocktails", "sovereign_negroni", "&#C084FC&lSovereign Negroni", 1500, true, true, "#9333EA",
                List.of("VIP Reserve: Cask-aged vintage vermouth", "finished with black truffle smoke."),
                List.of("STRENGTH:180:0", "RESISTANCE:180:0", "LUCK:180:1"));

        // 6 Luxury Champagne Bottles
        addDefaultDrink(def, "champagne", "prosecco", "&#FEF08A&lProsecco Classico", 450, false, false, "#FDE047",
                List.of("Crisp Italian sparkling reserve poured", "ice-cold in tall crystal flutes."),
                List.of("SPEED:120:0"));
        addDefaultDrink(def, "champagne", "moet_brut", "&#FACC15&lMoët Brut Impérial", 850, false, false, "#FACC15",
                List.of("Golden orchard pear, toasted brioche,", "and celebratory table sparkle."),
                List.of("LUCK:180:0", "SPEED:120:0"));
        addDefaultDrink(def, "champagne", "veuve_gold", "&#F59E0B&lVeuve Reserve Gold", 1100, false, false, "#F59E0B",
                List.of("Full-bodied pinot noir vintage with", "crisp vanilla bean and almond notes."),
                List.of("LUCK:180:0", "REGENERATION:120:0"));
        addDefaultDrink(def, "champagne", "rose_brut", "&#FDA4AF&lRosé de Nuit", 1200, false, false, "#FB7185",
                List.of("Wild strawberry and ruby grapefruit", "effervescence for late-night tables."),
                List.of("REGENERATION:150:1", "SPEED:150:0"));
        addDefaultDrink(def, "champagne", "dom_perignon", "&#FDE68A&lDom Pérignon Vintage", 2500, true, true, "#EAB308",
                List.of("VIP Cellar: Iconic prestige cuvée", "chilled in sterling silver buckets."),
                List.of("LUCK:240:1", "SPEED:240:1", "ABSORPTION:180:0"));
        addDefaultDrink(def, "champagne", "cristal_magnum", "&#FFFBEB&lCristal Magnum", 4500, true, true, "#FBBF24",
                List.of("VIP Cellar: Rare royal estate magnum", "presented tableside with chilled caviar."),
                List.of("LUCK:300:2", "SPEED:240:1", "HERO_OF_THE_VILLAGE:300:0"));

        // 10 Casino Dining Plates & Snacks
        addDefaultCuisine(def, "tomahawk_steak", "&#FB923C&lTomahawk Steak", "COOKED_BEEF", 950, false, true,
                List.of("32oz dry-aged bone-in ribeye seared over", "hickory embers with garlic rosemary butter."),
                List.of("SATURATION:60:0", "REGENERATION:120:0"));
        addDefaultCuisine(def, "truffle_fries", "&#FDE047&lBlack Truffle Fries", "BAKED_POTATO", 240, false, false,
                List.of("Crisp shoestring potatoes tossed in white", "truffle oil and shaved Parmigiano."),
                List.of());
        addDefaultCuisine(def, "garlic_prawns", "&#FB923C&lSizzling Prawns", "COOKED_COD", 380, false, false,
                List.of("Wild tiger prawns glazed in roasted", "garlic, lemon butter, and cayenne."),
                List.of());
        addDefaultCuisine(def, "salmon_canapes", "&#FDA4AF&lSmoked Salmon Blini", "COOKED_SALMON", 340, false, false,
                List.of("Cold-smoked Atlantic salmon over buckwheat", "crisp with lemon-dill crème."),
                List.of());
        addDefaultCuisine(def, "club_sandwich", "&#FDE68A&lGrand Club Sandwich", "BREAD", 260, false, false,
                List.of("Toasted brioche layered with smoked turkey,", "crispy pancetta, and herb aioli."),
                List.of());
        addDefaultCuisine(def, "wagyu_sliders", "&#EF4444&lWagyu Sliders", "COOKED_PORKCHOP", 550, false, false,
                List.of("Seared A5 Wagyu patties on butter brioche", "with caramelized shallot jam."),
                List.of("SATURATION:40:0"));
        addDefaultCuisine(def, "chocolate_tart", "&#A855F7&lObsidian Fondant", "PUMPKIN_PIE", 420, false, false,
                List.of("Dark single-origin ganache tart dusted", "in 24-karat edible gold flake."),
                List.of("SPEED:90:0"));
        addDefaultCuisine(def, "olive_skewers", "&#A3E635&lSpiced Olives & Cheese", "GOLDEN_CARROT", 180, false, false,
                List.of("Castelvetrano olives paired with aged", "Manchego and toasted marcona almonds."),
                List.of());
        addDefaultCuisine(def, "lobster_thermidor", "&#FB7185&lLobster Thermidor", "COOKED_SALMON", 1400, true, true,
                List.of("VIP Kitchen: Cognac-flambéed Maine", "lobster baked beneath Gruyère crust."),
                List.of("SATURATION:90:0", "ABSORPTION:120:0"));
        addDefaultCuisine(def, "caviar_blini", "&#FACC15&lImperial Osetra Caviar", "GLOW_BERRIES", 1800, true, true,
                List.of("VIP Kitchen: Golden Osetra caviar service", "with mother-of-pearl spoon & crème fraîche."),
                List.of("LUCK:180:1", "SATURATION:90:0"));

        // 9 Casino Chips (matching Vegas/config.yml denominations 10..100,000)
        addDefaultChip(def, "chip_10", "&#CBD5E1&l$10 Casino Chip", 10.0, false);
        addDefaultChip(def, "chip_50", "&#93C5FD&l$50 Casino Chip", 50.0, false);
        addDefaultChip(def, "chip_100", "&#34D399&l$100 Casino Chip", 100.0, false);
        addDefaultChip(def, "chip_500", "&#FBBF24&l$500 Casino Chip", 500.0, false);
        addDefaultChip(def, "chip_1000", "&#F97316&l$1,000 Casino Chip", 1000.0, false);
        addDefaultChip(def, "chip_5000", "&#EC4899&l$5,000 Casino Chip", 5000.0, false);
        addDefaultChip(def, "chip_10000", "&#C084FC&l$10,000 VIP Chip", 10000.0, true);
        addDefaultChip(def, "chip_50000", "&#EF4444&l$50,000 VIP Chip", 50000.0, true);
        addDefaultChip(def, "chip_100000", "&#FACC15&l$100,000 Sovereign Chip", 100000.0, true);

        // 12 Club Shots & VIP Shooters (sold exclusively in Club / VIP Club sections)
        addDefaultDrink(def, "shots", "tequila_rose", "&#FB7185&lTequila Rose Shot", 140, false, false, "#FDA4AF",
                List.of("Strawberry cream liqueur & chilled", "silver tequila served straight at the booth."),
                List.of("SPEED:45:0"));
        addDefaultDrink(def, "shots", "b52", "&#F59E0B&lB-52 Layered Shot", 180, false, false, "#D97706",
                List.of("Kahlúa, Baileys, and Grand Marnier", "layered in crystal glass & lightly torched."),
                List.of("HASTE:60:0", "FIRE_RESISTANCE:45:0"));
        addDefaultDrink(def, "shots", "kamikaze", "&#38BDF8&lBlue Kamikaze Shot", 150, false, false, "#0EA5E9",
                List.of("Ice-cold vodka, blue curaçao, and", "fresh-squeezed lime on the rocks."),
                List.of("SPEED:60:1"));
        addDefaultDrink(def, "shots", "jagerbomb", "&#22C55E&lJägerbomb", 210, false, false, "#16A34A",
                List.of("Chilled botanical herbal drop plunged", "into high-voltage sparkling energy mist."),
                List.of("SPEED:90:1", "JUMP_BOOST:60:0"));
        addDefaultDrink(def, "shots", "lemon_drop", "&#FACC15&lSugared Lemon Drop", 140, false, false, "#FDE047",
                List.of("Crisp citrus distillate chased by", "Sicilian lemon & raw cane sugar crystal."),
                List.of("LUCK:60:0"));
        addDefaultDrink(def, "shots", "green_tea_shot", "&#84CC16&lEmerald Tea Shot", 170, false, false, "#84CC16",
                List.of("Velvety whiskey, sweet peach nectar,", "and crisp sour splash shaken cold."),
                List.of("REGENERATION:45:0", "SPEED:60:0"));
        addDefaultDrink(def, "shots", "baby_guinness", "&#78350F&lBaby Guinness Shot", 190, false, false, "#451A03",
                List.of("Dark roasted espresso liqueur", "crowned with chilled Irish cream float."),
                List.of("RESISTANCE:60:0"));
        addDefaultDrink(def, "shots", "watermelon_shooter", "&#F43F5E&lNeon Watermelon Shot", 160, false, false, "#F43F5E",
                List.of("Fresh muddled watermelon syrup,", "smooth vodka, and club nightberry fizz."),
                List.of("JUMP_BOOST:60:0", "LUCK:45:0"));
        addDefaultDrink(def, "shots", "flaming_lamborghini", "&#F97316&lFlaming Lamborghini", 750, true, true, "#EA580C",
                List.of("VIP Table Show: Towering blue-flame", "Sambuca & Baileys waterfall served hot."),
                List.of("SPEED:120:1", "STRENGTH:60:0", "FIRE_RESISTANCE:120:0"));
        addDefaultDrink(def, "shots", "24k_gold_tequila", "&#FACC15&l24K Gold Don Julio", 880, true, true, "#FACC15",
                List.of("VIP Reserve: Barrel-aged añejo poured", "chilled with drifting 24k gold flake."),
                List.of("LUCK:150:1", "ABSORPTION:90:0"));
        addDefaultDrink(def, "shots", "crystal_absinthe", "&#34D399&lCrystal Green Fairy", 950, true, true, "#10B981",
                List.of("VIP Reserve: Authentic wormwood absinthe", "dripped through a carved crystal sugar cone."),
                List.of("NIGHT_VISION:180:0", "SPEED:120:1", "LUCK:150:0"));
        addDefaultDrink(def, "shots", "velvet_empress_shot", "&#C084FC&lVelvet Empress Flight", 1100, true, true, "#A855F7",
                List.of("VIP Reserve: Champagne-spiked triple", "shooter tray finished with diamond glitter."),
                List.of("LUCK:180:1", "REGENERATION:90:1", "SPEED:120:1"));

        try {
            def.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoButler] Could not write Events/casino_butler.yml: " + e.getMessage());
        }
    }

    private static void addDefaultDrink(YamlConfiguration cfg, String cat, String id, String name,
                                        double price, boolean vipOnly, boolean glint, String hex,
                                        List<String> lore, List<String> effects) {
        String p = "menu." + cat + "." + id;
        cfg.set(p + ".name", name);
        cfg.set(p + ".material", "POTION");
        cfg.set(p + ".price", price);
        cfg.set(p + ".vip-only", vipOnly);
        cfg.set(p + ".glint", glint);
        cfg.set(p + ".potion-color", hex);
        cfg.set(p + ".lore", lore);
        cfg.set(p + ".effects", effects);
    }

    private static void addDefaultCuisine(YamlConfiguration cfg, String id, String name, String mat,
                                          double price, boolean vipOnly, boolean glint,
                                          List<String> lore, List<String> effects) {
        String p = "menu.cuisine." + id;
        cfg.set(p + ".name", name);
        cfg.set(p + ".material", mat);
        cfg.set(p + ".price", price);
        cfg.set(p + ".vip-only", vipOnly);
        cfg.set(p + ".glint", glint);
        cfg.set(p + ".lore", lore);
        cfg.set(p + ".effects", effects);
    }

    private static void addDefaultChip(YamlConfiguration cfg, String id, String name, double denom, boolean vipOnly) {
        String p = "menu.chips." + id;
        cfg.set(p + ".name", name);
        cfg.set(p + ".material", "DIAMOND");
        cfg.set(p + ".price", denom);
        cfg.set(p + ".chip-denomination", denom);
        cfg.set(p + ".vip-only", vipOnly);
        cfg.set(p + ".glint", vipOnly);
        cfg.set(p + ".lore", List.of("Official Casino table chip delivered", "fresh in velvet trays to your hand."));
    }

    // =========================================================================
    // MyFurniture Desk-Bell Detection (scifi_bedroom_decoration_lamp)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteractBell(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR) return;

        Player player = event.getPlayer();
        ResolvedFurniture hit = resolveMyFurnitureInteraction(player, event.getClickedBlock(), null);
        if (hit == null || !isTargetBellId(hit.id())) return;

        if (isDebounced(player)) {
            event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        handleBellRing(player, hit.location());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteractEntityBell(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        ResolvedFurniture hit = resolveMyFurnitureInteraction(player, null, event.getRightClicked());
        if (hit == null || !isTargetBellId(hit.id())) return;

        if (isDebounced(player)) {
            event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        handleBellRing(player, hit.location());
    }

    private boolean isDebounced(Player player) {
        long now = System.currentTimeMillis();
        Long until = clickDebounceUntil.get(player.getUniqueId());
        if (until != null && now < until) return true;
        clickDebounceUntil.put(player.getUniqueId(), now + 350L);
        return false;
    }

    private boolean isTargetBellId(String id) {
        return id != null && id.equalsIgnoreCase(bellFurnitureId);
    }

    private record ResolvedFurniture(String id, Location location) {}

    private @Nullable ResolvedFurniture resolveMyFurnitureInteraction(Player player, @Nullable Block block, @Nullable Entity entity) {
        if (Bukkit.getPluginManager().getPlugin("MyFurniture") == null) return null;
        ensureMyFurnitureReflection();
        if (mfPlacedManagerInstance == null) return null;

        try {
            Object placed = null;
            if (entity != null && mfPlacedByEntityMethod != null) {
                placed = unwrapOptional(mfPlacedByEntityMethod.invoke(mfPlacedManagerInstance, entity));
            }
            if (placed == null && block != null && mfPlacedByBlockMethod != null) {
                placed = unwrapOptional(mfPlacedByBlockMethod.invoke(mfPlacedManagerInstance, block));
            }
            if (placed == null && mfTargetByPlayerMethod != null && mfTargetGetPlacedMethod != null) {
                Object targetRes = unwrapOptional(mfTargetByPlayerMethod.invoke(mfPlacedManagerInstance, player));
                if (targetRes != null) {
                    placed = mfTargetGetPlacedMethod.invoke(targetRes);
                }
            }
            if (placed == null) return null;

            Object rawId = mfPlacedGetIdMethod != null ? mfPlacedGetIdMethod.invoke(placed) : null;
            Object rawLoc = mfPlacedGetLocMethod != null ? mfPlacedGetLocMethod.invoke(placed) : null;
            String id = rawId != null ? String.valueOf(rawId) : null;
            Location loc = (rawLoc instanceof Location l) ? l.clone() : (block != null ? block.getLocation() : player.getLocation());
            if (id == null || loc == null || loc.getWorld() == null) return null;
            Location centered = extractVisualCenterFromPlaced(placed, loc);
            return new ResolvedFurniture(id, centered != null ? centered : loc);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void ensureMyFurnitureReflection() {
        if (mfReflectionInit) return;
        mfReflectionInit = true;
        try {
            Class<?> mgrCls = Class.forName("com.ssomar.myfurniture.furniture.placedfurniture.FurniturePlacedManager");
            mfPlacedManagerInstance = mgrCls.getMethod("getInstance").invoke(null);
            mfTargetByPlayerMethod = mgrCls.getMethod("getFurniturePlacedDisplayTargetByPlayer", Player.class);
            mfPlacedByBlockMethod = mgrCls.getMethod("getFurniturePlaced", Block.class);
            mfPlacedByEntityMethod = mgrCls.getMethod("getFurniturePlaced", Entity.class);
            try {
                mfPlacedNearMethod = mgrCls.getMethod("getFurniturePlacedNear", Location.class, double.class);
            } catch (Throwable ignored) {}

            Class<?> targetCls = Class.forName("com.ssomar.myfurniture.furniture.placedfurniture.TargetResult");
            mfTargetGetPlacedMethod = targetCls.getMethod("getFurniturePlaced");

            Class<?> placedCls = Class.forName("com.ssomar.myfurniture.furniture.placedfurniture.FurniturePlaced");
            mfPlacedGetIdMethod = placedCls.getMethod("getFurnitureID");
            mfPlacedGetLocMethod = placedCls.getMethod("getLocation");
            try {
                mfPlacedGetCreationMethod = placedCls.getMethod("getCreation");
            } catch (Throwable ignored) {}
            try {
                Class<?> dispCls = Class.forName("com.ssomar.myfurniture.furniture.creations.Display");
                mfDisplayGetBoxesMethod = dispCls.getMethod("getBoundingBoxes");
                Class<?> boxCls = Class.forName("com.ssomar.myfurniture.utils.NotCartesianParralelBoundingBox");
                mfBoxGetPointsMethod = boxCls.getMethod("getPoints");
            } catch (Throwable ignored) {}
        } catch (Throwable t) {
            plugin.getLogger().warning("[CasinoButler] Failed initializing MyFurniture hooks: " + t.getMessage());
        }
    }

    private @Nullable Location resolveExactPlacedBellCenter(@Nullable Location ref) {
        if (ref == null || ref.getWorld() == null) return null;
        if (Bukkit.getPluginManager().getPlugin("MyFurniture") == null) return null;
        ensureMyFurnitureReflection();
        if (mfPlacedManagerInstance == null) return null;

        Object bestPlaced = null;
        Location bestLoc = null;
        double bestDistSq = Double.MAX_VALUE;

        try {
            if (mfPlacedNearMethod != null) {
                Object nearObj = mfPlacedNearMethod.invoke(mfPlacedManagerInstance, ref, 2.25);
                if (nearObj instanceof Iterable<?> iterable) {
                    for (Object candidate : iterable) {
                        if (candidate == null) continue;
                        String id = mfPlacedGetIdMethod != null ? String.valueOf(mfPlacedGetIdMethod.invoke(candidate)) : null;
                        if (!isTargetBellId(id)) continue;
                        Object rawLoc = mfPlacedGetLocMethod != null ? mfPlacedGetLocMethod.invoke(candidate) : null;
                        if (!(rawLoc instanceof Location l) || l.getWorld() == null || !l.getWorld().equals(ref.getWorld())) continue;
                        double dSq = l.distanceSquared(ref);
                        if (dSq < bestDistSq) {
                            bestDistSq = dSq;
                            bestPlaced = candidate;
                            bestLoc = l;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        if (bestPlaced == null && mfPlacedByEntityMethod != null) {
            try {
                for (Entity ent : ref.getWorld().getNearbyEntities(ref, 2.25, 2.25, 2.25)) {
                    Object candidate = unwrapOptional(mfPlacedByEntityMethod.invoke(mfPlacedManagerInstance, ent));
                    if (candidate == null) continue;
                    String id = mfPlacedGetIdMethod != null ? String.valueOf(mfPlacedGetIdMethod.invoke(candidate)) : null;
                    if (!isTargetBellId(id)) continue;
                    Object rawLoc = mfPlacedGetLocMethod != null ? mfPlacedGetLocMethod.invoke(candidate) : null;
                    Location l = (rawLoc instanceof Location loc) ? loc : ent.getLocation();
                    double dSq = l.distanceSquared(ref);
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        bestPlaced = candidate;
                        bestLoc = l;
                    }
                }
            } catch (Throwable ignored) {}
        }

        if (bestPlaced == null) return null;
        return extractVisualCenterFromPlaced(bestPlaced, bestLoc);
    }

    private @Nullable Location extractVisualCenterFromPlaced(@Nullable Object placed, @Nullable Location fallbackLoc) {
        if (placed == null) return fallbackLoc;
        try {
            Location entityLoc = fallbackLoc;
            if (mfPlacedGetLocMethod != null) {
                Object rawLoc = mfPlacedGetLocMethod.invoke(placed);
                if (rawLoc instanceof Location l && l.getWorld() != null) {
                    entityLoc = l.clone();
                }
            }
            if (mfPlacedGetCreationMethod != null && mfDisplayGetBoxesMethod != null && mfBoxGetPointsMethod != null && entityLoc != null) {
                Object creation = mfPlacedGetCreationMethod.invoke(placed);
                if (creation != null && mfDisplayGetBoxesMethod.getDeclaringClass().isInstance(creation)) {
                    Object boxesObj = mfDisplayGetBoxesMethod.invoke(creation);
                    if (boxesObj instanceof Iterable<?> boxes) {
                        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
                        double minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
                        boolean any = false;
                        for (Object box : boxes) {
                            if (box == null) continue;
                            Object ptsObj = mfBoxGetPointsMethod.invoke(box);
                            if (ptsObj instanceof Iterable<?> pts) {
                                for (Object pt : pts) {
                                    if (pt instanceof Vector3f v) {
                                        if (v.x < minX) minX = v.x;
                                        if (v.x > maxX) maxX = v.x;
                                        if (v.z < minZ) minZ = v.z;
                                        if (v.z > maxZ) maxZ = v.z;
                                        any = true;
                                    }
                                }
                            }
                        }
                        if (any) {
                            return new Location(entityLoc.getWorld(), (minX + maxX) * 0.5, entityLoc.getY(), (minZ + maxZ) * 0.5);
                        }
                    }
                }
            }
            return entityLoc;
        } catch (Throwable ignored) {
            return fallbackLoc;
        }
    }

    private static @Nullable Object unwrapOptional(@Nullable Object maybeOpt) {
        if (maybeOpt instanceof Optional<?> opt) {
            return opt.orElse(null);
        }
        return maybeOpt;
    }

    // =========================================================================
    // Bell Summoning & Station Resolution
    // =========================================================================

    private void handleBellRing(Player player, Location bellLoc) {
        String pendingStationId = pendingBellBind.remove(player.getUniqueId());
        if (pendingStationId != null && (player.hasPermission(adminPermission) || player.isOp())) {
            bindBellToStation(player, pendingStationId, bellLoc);
            return;
        }

        // Play tactile desk-bell ring + gold note effect immediately
        ringBellSoundAndParticles(bellLoc);

        Section detectedSection = (vipService != null && vipService.isInVipZone(bellLoc)) ? Section.VIP : Section.STANDARD;
        if (detectedSection == Section.VIP && vipService != null && !vipService.isAuthorized(player)) {
            DCMessage.sendWarning(player, "Casino Staff: &#FDE047VIP table bells respond only to authorized &#FACC15VIP Casino Pass &#FDE047guests.");
            return;
        }

        // 1. If this player ALREADY has an active attending Butler nearby, re-open menu cleanly
        ButlerSession callerExisting = activeByCaller.get(player.getUniqueId());
        if (callerExisting != null) {
            if (callerExisting.phase == SessionPhase.ATTENDING) {
                callerExisting.touchInteraction();
                CasinoButlerGUI.open(this, callerExisting, player, 0);
                return;
            }
            if (callerExisting.phase == SessionPhase.WALKING_TO_DOOR_FROM_INSIDE
                    || callerExisting.phase == SessionPhase.ENTERING_THROUGH_DOOR
                    || callerExisting.phase == SessionPhase.WALKING_TO_GUEST) {
                String walkingMsg = callerExisting.section.isClub()
                        ? "Hang tight babe, heading to your booth right now~"
                        : "Your Butler is already on the way...";
                sendPoliteActionBar(player, callerExisting.section, walkingMsg);
                return;
            }
        }

        ButlerStation station = resolveStationForBell(bellLoc, detectedSection);
        if (station == null || !station.isReady()) {
            if (player.hasPermission(adminPermission) || player.isOp()) {
                DCMessage.sendInfo(player, "Bell triggered (" + detectedSection.displayName() + "). Setup a station with: "
                        + "&#FFFFFF/casinobutler setspawn <id> " + detectedSection.name().toLowerCase(Locale.ROOT)
                        + " &#BAE6FD-> &#FFFFFFsetdoor <id> &#BAE6FD-> &#FFFFFFsetbell <id>");
            } else {
                DCMessage.sendWarning(player, "All backstage staff are resting at the moment — notify Casino Staff to assign a service door here.");
            }
            return;
        }

        boolean playerHasVip = vipService != null && vipService.isAuthorized(player);
        if (station.getSection().isVip() && !playerHasVip) {
            String denyMsg = station.getSection().isClub()
                    ? "Club Security: &#FDE047This VIP table & hostess service requires a &#FACC15VIP Pass&#FDE047!"
                    : "Casino Staff: &#FDE047This service station is dedicated exclusively to our &#FACC15VIP Lounge&#FDE047.";
            DCMessage.sendWarning(player, denyMsg);
            return;
        }

        Section serviceSection = station.getSection().resolveServiceSection(playerHasVip);

        if (Bukkit.getPluginManager().getPlugin("Citizens") == null || !CitizensAPI.hasImplementation()) {
            // Clean graceful menu fallback if Citizens is temporarily disabled
            CasinoButlerGUI.openPreview(this, player, serviceSection, 0);
            return;
        }

        // Prevent concurrent overlapping calls from the EXACT SAME bell while allowing multiple bells on one station
        String bellKey = bellBlockKey(bellLoc);
        ButlerSession bellBusy = activeByBellKey.get(bellKey);
        if (bellBusy != null && bellBusy.phase != SessionPhase.WALKING_TO_DOOR && bellBusy.phase != SessionPhase.ENTERING_BACKSTAGE) {
            DCMessage.sendWarning(player, "Service Bell: &#FDE047A " + getHonorTitlePrefix(bellBusy.section)
                    + " is already attending this bell.");
            return;
        }

        // Anti-spam per-bell cooldown
        long now = System.currentTimeMillis();
        Long cdUntil = bellCooldownUntil.get(bellKey);
        if (cdUntil != null && now < cdUntil && !player.hasPermission(adminPermission)) {
            long remSec = Math.max(1L, (cdUntil - now + 999L) / 1000L);
            DCMessage.sendWarning(player, "Service Bell: &#FDE047Please allow &#FFFFFF" + remSec
                    + "s &#FDE047before ringing this bell again.");
            return;
        }
        bellCooldownUntil.put(bellKey, now + bellCooldownMs);

        summonButler(player, station, serviceSection, bellLoc, bellKey);
    }

    private @Nullable ButlerStation resolveStationForBell(Location bellLoc, Section preferredSection) {
        if (bellLoc == null || bellLoc.getWorld() == null) return null;
        String worldName = bellLoc.getWorld().getName();

        // 1. Exact explicitly bound bell check first (2.0 block tolerance on FurniturePlaced coords)
        for (ButlerStation st : stations.values()) {
            if (!st.isReady() || st.getSection().isDancerDoor()) continue;
            for (BlockCoord bc : st.getBellLocations()) {
                if (bc.world() != null && bc.world().equalsIgnoreCase(worldName)) {
                    double dSq = Math.pow(bellLoc.getX() - (bc.x() + 0.5), 2)
                            + Math.pow(bellLoc.getY() - bc.y(), 2)
                            + Math.pow(bellLoc.getZ() - (bc.z() + 0.5), 2);
                    if (dSq <= 4.0) return st;
                }
            }
        }

        // 2. Nearest station in matching section within auto-distance
        ButlerStation best = null;
        double bestDistSq = maxAutoStationDistance * maxAutoStationDistance;
        for (ButlerStation st : stations.values()) {
            if (!st.isReady() || st.getSection().isDancerDoor() || st.getSection() != preferredSection) continue;
            Location mid = st.getDoorMidpoint();
            if (mid == null || !mid.getWorld().equals(bellLoc.getWorld())) continue;
            double dSq = mid.distanceSquared(bellLoc);
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                best = st;
            }
        }
        return best;
    }

    private void ringBellSoundAndParticles(Location bellLoc) {
        World w = bellLoc.getWorld();
        if (w == null) return;
        Location exact = resolveExactPlacedBellCenter(bellLoc);
        Location base = exact != null ? exact : bellLoc;
        boolean integerBlock = (base.getX() == base.getBlockX() && base.getZ() == base.getBlockZ());
        Location chimeLoc = base.clone().add(integerBlock ? 0.5 : 0.0, 0.55, integerBlock ? 0.5 : 0.0);
        w.playSound(chimeLoc, Sound.BLOCK_NOTE_BLOCK_BELL, 1.0f, 1.65f);
        w.spawnParticle(Particle.NOTE, chimeLoc.clone().add(0, 0.35, 0), 3, 0.15, 0.1, 0.15, 1.0);
        w.spawnParticle(Particle.END_ROD, chimeLoc.clone().add(0, 0.25, 0), 6, 0.18, 0.15, 0.18, 0.02);
        Bukkit.getScheduler().runTaskLater(plugin, () ->
                w.playSound(chimeLoc, Sound.BLOCK_NOTE_BLOCK_BELL, 0.9f, 1.95f), 4L);
    }

    // =========================================================================
    // Backstage Door Animation & Citizens Tuxedo NPC Lifecycle
    // =========================================================================

    private void recomputeStationGeometry(@Nullable ButlerStation station) {
        if (station == null) return;
        Location doorMid = station.getDoorMidpoint();
        station.cachedDoorMid = doorMid;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (BlockCoord bc : station.getDoorBlocks()) {
            if (bc.y() < minY) minY = bc.y();
            if (bc.y() > maxY) maxY = bc.y();
        }
        station.cachedMinDoorY = minY != Integer.MAX_VALUE ? minY : 0;
        station.cachedMaxDoorY = maxY != Integer.MIN_VALUE ? maxY : 256;

        if (doorMid == null) {
            station.cachedOutDir = null;
            station.cachedInsideDoor = null;
            station.cachedOutsideDoor = null;
            return;
        }
        Location refBell = null;
        if (!station.getBellLocations().isEmpty()) {
            Block firstBell = station.getBellLocations().get(0).resolveBlock();
            if (firstBell != null) refBell = firstBell.getLocation().add(0.5, 0.0, 0.5);
        }
        Vector outDir = resolveOutwardAxis(station, doorMid, refBell);
        station.cachedOutDir = outDir;
        station.cachedInsideDoor = doorMid.clone().subtract(outDir.clone().multiply(1.15));
        station.cachedOutsideDoor = doorMid.clone().add(outDir.clone().multiply(1.85));
    }

    private Vector resolveOutwardAxis(ButlerStation station, Location doorMid, @Nullable Location bellLoc) {
        Location spawn = station.getSpawnLocation();
        Block center = doorMid.getBlock();

        boolean xCorridor = isPassableNpcColumn(center.getRelative(BlockFace.EAST))
                && isPassableNpcColumn(center.getRelative(BlockFace.WEST));
        boolean zCorridor = isPassableNpcColumn(center.getRelative(BlockFace.NORTH))
                && isPassableNpcColumn(center.getRelative(BlockFace.SOUTH));

        double rawDx;
        double rawDz;
        if (spawn != null && spawn.getWorld() != null && spawn.getWorld().equals(doorMid.getWorld())) {
            rawDx = doorMid.getX() - spawn.getX();
            rawDz = doorMid.getZ() - spawn.getZ();
        } else if (bellLoc != null && bellLoc.getWorld() != null && bellLoc.getWorld().equals(doorMid.getWorld())) {
            rawDx = bellLoc.getX() - doorMid.getX();
            rawDz = bellLoc.getZ() - doorMid.getZ();
        } else {
            rawDx = 0.0;
            rawDz = 1.0;
        }

        if (zCorridor && !xCorridor) {
            return new Vector(0, 0, rawDz >= 0 ? 1 : -1);
        }
        if (xCorridor && !zCorridor) {
            return new Vector(rawDx >= 0 ? 1 : -1, 0, 0);
        }
        if (Math.abs(rawDz) >= Math.abs(rawDx)) {
            return new Vector(0, 0, rawDz >= 0 ? 1 : -1);
        }
        return new Vector(rawDx >= 0 ? 1 : -1, 0, 0);
    }

    private void summonButler(Player caller, ButlerStation station, Section serviceSection, Location bellLoc, String bellKey) {
        Location doorMid = station.getDoorMidpoint();
        Location spawnLoc = station.getSpawnLocation();
        if (doorMid == null || spawnLoc == null || spawnLoc.getWorld() == null) return;
        Section effectiveSection = serviceSection != null ? serviceSection : station.getSection();

        recomputeStationGeometry(station);
        Vector outDir = resolveOutwardAxis(station, doorMid, bellLoc);
        station.cachedOutDir = outDir.clone();
        station.cachedDoorMid = doorMid.clone();
        Location insideDoor = doorMid.clone().subtract(outDir.clone().multiply(1.15));
        Location outsideDoor = doorMid.clone().add(outDir.clone().multiply(1.85));
        station.cachedInsideDoor = insideDoor.clone();
        station.cachedOutsideDoor = outsideDoor.clone();

        Location spawnFacingDoor = spawnLoc.clone();
        Vector toDoor = doorMid.toVector().subtract(spawnLoc.toVector()).setY(0);
        if (toDoor.lengthSquared() >= 0.01) {
            spawnFacingDoor.setDirection(toDoor);
        } else {
            spawnFacingDoor.setDirection(outDir);
        }

        // Create & configure transient Citizens NPC with native nameplate disabled
        // (we attach a smooth non-passenger TextDisplay so the label never drops to torso/floor)
        SectionProfile secProfile = getProfile(effectiveSection);
        StaffPersona persona = resolvePersonaForCall(caller, effectiveSection);
        String rawName = resolveSessionDisplayName(effectiveSection, persona);
        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, ColorUtil.colorize(rawName));
        npc.setProtected(true);
        try {
            npc.data().set("should-save", false);
            npc.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
            npc.data().setPersistent(NPC.Metadata.NAMEPLATE_VISIBLE, false);
            npc.data().setPersistent("nameplate-visible", false);
        } catch (Throwable ignored) {}
        applyPersonaSkin(npc, effectiveSection, persona);

        if (!npc.spawn(spawnFacingDoor)) {
            npc.destroy();
            DCMessage.sendError(caller, "Failed summoning host NPC at backstage spot — check chunk/spawn coordinates.");
            return;
        }
        if (npc.getEntity() instanceof org.bukkit.entity.LivingEntity le) {
            try { le.setCollidable(false); } catch (Throwable ignored) {}
        }

        hideEntityVanillaNametag(npc.getEntity());
        configureNpcNavigator(npc);

        ButlerSession session = new ButlerSession(
                station.getId(), bellKey, effectiveSection, persona, caller, bellLoc,
                outDir, insideDoor, doorMid, outsideDoor, npc
        );
        session.currentNavTarget = insideDoor.clone();
        attachButlerHologram(session, rawName, npc.getEntity().getLocation());

        activeSessions.put(session.sessionId, session);
        activeByBellKey.put(bellKey, session);
        activeByCaller.put(caller.getUniqueId(), session);
        activeByNpcId.put(npc.getId(), session);

        // Phase 1: Walk from hidden spawn point up to the secret wall door before opening it
        npc.getNavigator().setTarget(insideDoor);

        String staffLabel = persona != null ? persona.displayName() : "";
        switch (effectiveSection) {
            case VIP -> {
                String title = resolveHonorificWord(caller);
                String speaker = staffLabel.isEmpty() ? "VIP Butler" : ("VIP Butler (" + staffLabel + ")");
                DCMessage.sendGeneral(caller, "&#FACC15" + speaker + ": &#FDE68ARight away, " + title
                        + " &#FFFFFF" + caller.getName() + "&#FDE68A — stepping out to your table now.");
            }
            case CLUB -> {
                String speaker = staffLabel.isEmpty() ? "Club Girl" : ("Club Girl (" + staffLabel + ")");
                DCMessage.sendGeneral(caller, "&#EC4899" + speaker + ": &#FBCFE8Coming hun! Walking over to your booth right now~");
            }
            case VIP_CLUB -> {
                String nick = resolveClubNicknameWord(caller);
                String speaker = staffLabel.isEmpty() ? "VIP Club Girl" : ("VIP Club Girl (" + staffLabel + ")");
                DCMessage.sendGeneral(caller, "&#F43F5E" + speaker + ": &#FBCFE8Oooh VIP guest~ Heading straight to your booth, &#EC4899"
                        + nick + " &#FFFFFF" + caller.getName() + "&#FBCFE8!");
            }
            case STANDARD, DANCERS, CLUB_DANCERS -> {
                String speaker = staffLabel.isEmpty() ? "Casino Butler" : ("Casino Butler (" + staffLabel + ")");
                DCMessage.sendGeneral(caller, "&#0CBF93" + speaker + ": &#BAE6FDHeard the bell! Coming right over to serve you.");
            }
        }
    }

    private void configureNpcNavigator(NPC npc) {
        if (npc == null || npc.getNavigator() == null) return;
        var params = npc.getNavigator().getDefaultParameters();
        params.baseSpeed(npcWalkSpeed)
                .range((float) Math.max(64.0, maxAutoStationDistance + 24.0))
                .distanceMargin(0.65)
                .pathDistanceMargin(0.75)
                .avoidWater(false)
                .useNewPathfinder(true);
        try {
            params.stuckAction(null);
        } catch (Throwable ignored) {}
    }

    private void hideEntityVanillaNametag(@Nullable Entity ent) {
        if (ent == null) return;
        try { ent.setCustomNameVisible(false); } catch (Throwable ignored) {}
        try {
            ScoreboardManager mgr = Bukkit.getScoreboardManager();
            if (mgr == null) return;
            Scoreboard board = mgr.getMainScoreboard();
            Team team = board.getTeam(HIDE_NAMETAG_TEAM);
            if (team == null) {
                team = board.registerNewTeam(HIDE_NAMETAG_TEAM);
            }
            team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
            team.addEntity(ent);
        } catch (Throwable ignored) {}
    }

    private void attachButlerHologram(ButlerSession session, String rawName, Location npcLoc) {
        if (session == null || npcLoc == null || npcLoc.getWorld() == null) return;
        removeButlerHologram(session);
        Location spawnAt = npcLoc.clone().add(0.0, 2.22, 0.0);
        TextDisplay td = npcLoc.getWorld().spawn(spawnAt, TextDisplay.class, entity -> {
            entity.text(ColorUtil.toComponent(rawName));
            entity.setBillboard(Display.Billboard.CENTER);
            entity.setShadowed(true);
            entity.setSeeThrough(false);
            entity.setPersistent(false);
            entity.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            entity.setViewRange(0.55f);
            try { entity.setTeleportDuration(2); } catch (Throwable ignored) {}
            entity.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f), new Quaternionf(),
                    new Vector3f(0.95f, 0.95f, 0.95f), new Quaternionf()));
            entity.addScoreboardTag(TAG_NPC_HOLO);
        });
        session.npcHologram = td;
    }

    private String resolveSessionDisplayName(Section section, @Nullable StaffPersona persona) {
        Section s = section != null ? section : Section.STANDARD;
        if (persona != null && !persona.displayName().isBlank()) {
            return switch (s) {
                case VIP -> "&#FACC15&lVIP " + persona.displayName();
                case CLUB, DANCERS, CLUB_DANCERS -> "&#EC4899&lClub " + persona.displayName();
                case VIP_CLUB -> "&#F43F5E&lVIP " + persona.displayName();
                case STANDARD -> "&#0CBF93&lButler " + persona.displayName();
            };
        }
        return getProfile(s).npcName();
    }

    private @Nullable StaffPersona resolvePersonaForCall(@Nullable Player caller, Section effectiveSection) {
        boolean club = effectiveSection != null && effectiveSection.isClub();
        if (effectiveSection != null && effectiveSection.isVip() && caller != null && vipService != null) {
            return resolveEffectiveStaff(caller, club);
        }
        return club ? clubRoster.getOrDefault("jade", firstRoster(clubRoster))
                    : casinoRoster.getOrDefault("colin", firstRoster(casinoRoster));
    }

    private static @Nullable StaffPersona firstRoster(Map<String, StaffPersona> roster) {
        return roster.isEmpty() ? null : roster.values().iterator().next();
    }

    private void syncButlerHologram(ButlerSession session, Location npcLoc) {
        if (session == null || npcLoc == null || npcLoc.getWorld() == null) return;
        if (session.npcHologram == null || !session.npcHologram.isValid() || session.npcHologram.isDead()) {
            attachButlerHologram(session, resolveSessionDisplayName(session.section, session.persona), npcLoc);
            return;
        }
        boolean sneaking = session.npc != null && session.npc.getEntity() instanceof Player p && p.isSneaking();
        Location target = npcLoc.clone().add(0.0, sneaking ? 2.02 : 2.22, 0.0);
        if (!session.npcHologram.getWorld().equals(target.getWorld())) {
            session.npcHologram.teleport(target);
        } else if (session.npcHologram.getLocation().distanceSquared(target) > 0.0004) {
            session.npcHologram.teleport(target);
        }
    }

    private void removeButlerHologram(ButlerSession session) {
        if (session == null || session.npcHologram == null) return;
        try {
            if (session.npcHologram.isValid()) session.npcHologram.remove();
        } catch (Throwable ignored) {}
        session.npcHologram = null;
    }

    private SectionProfile getProfile(Section section) {
        Section s = section != null ? section : Section.STANDARD;
        SectionProfile prof = sectionProfiles.get(s);
        if (prof != null) return prof;
        return switch (s) {
            case VIP -> new SectionProfile("&#FACC15&lVIP Butler", 0, "ToshioXtreme", SKIN_TOSHIO_VAL, SKIN_TOSHIO_SIG);
            case CLUB, DANCERS, CLUB_DANCERS -> new SectionProfile("&#EC4899&lClub Girl", 0, "BITNW", DEFAULT_CLUB_SKIN_VALUE, DEFAULT_CLUB_SKIN_SIGNATURE);
            case VIP_CLUB -> new SectionProfile("&#F43F5E&lVIP Club Girl", 0, "Lenticchie", DEFAULT_VIP_CLUB_SKIN_VALUE, DEFAULT_VIP_CLUB_SKIN_SIGNATURE);
            case STANDARD -> new SectionProfile("&#0CBF93&lCasino Butler", 0, "colinPAPA", SKIN_COLIN_VAL, SKIN_COLIN_SIG);
        };
    }

    private void applyPersonaSkin(NPC npc, Section section, @Nullable StaffPersona persona) {
        try {
            Class<?> skinTraitCls = Class.forName("net.citizensnpcs.trait.SkinTrait");
            Object skinTrait = npc.getOrAddTrait((Class) skinTraitCls);
            try { skinTraitCls.getMethod("setFetchDefaultSkin", boolean.class).invoke(skinTrait, false); } catch (Throwable ignored) {}
            try { skinTraitCls.getMethod("setShouldUpdateSkins", boolean.class).invoke(skinTrait, false); } catch (Throwable ignored) {}
            SectionProfile prof = getProfile(section);

            // Personal player-selected VIP persona skin takes priority
            if (persona != null && !persona.skinValue().isBlank() && !persona.skinSignature().isBlank()) {
                skinTraitCls.getMethod("setSkinPersistent", String.class, String.class, String.class)
                        .invoke(skinTrait, persona.skinName(), persona.skinSignature(), persona.skinValue());
                return;
            }

            // Fallback: copy server Citizens NPC skin if copySkinNpcId > 0
            if (prof.copySkinNpcId() > 0 && CitizensAPI.getNPCRegistry() != null) {
                NPC sourceNpc = CitizensAPI.getNPCRegistry().getById(prof.copySkinNpcId());
                if (sourceNpc != null && sourceNpc.hasTrait((Class) skinTraitCls)) {
                    Object srcSkin = sourceNpc.getTraitNullable((Class) skinTraitCls);
                    if (srcSkin != null) {
                        String sig = (String) skinTraitCls.getMethod("getSignature").invoke(srcSkin);
                        String tex = (String) skinTraitCls.getMethod("getTexture").invoke(srcSkin);
                        String sName = (String) skinTraitCls.getMethod("getSkinName").invoke(srcSkin);
                        if (tex != null && !tex.isBlank() && sig != null && !sig.isBlank()) {
                            skinTraitCls.getMethod("setSkinPersistent", String.class, String.class, String.class)
                                    .invoke(skinTrait, sName != null ? sName : "CasinoStaff", sig, tex);
                            return;
                        }
                    }
                }
            }

            if (!prof.skinValue().isBlank() && !prof.skinSignature().isBlank()) {
                skinTraitCls.getMethod("setSkinPersistent", String.class, String.class, String.class)
                        .invoke(skinTrait, prof.skinName(), prof.skinSignature(), prof.skinValue());
            } else if (!prof.skinName().isBlank()) {
                skinTraitCls.getMethod("setSkinName", String.class).invoke(skinTrait, prof.skinName());
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[CasinoButler] Could not apply SkinTrait: " + t.getMessage());
        }
    }

    private void tickAllSessions() {
        tickBackstageGuards();
        if (activeSessions.isEmpty()) return;
        long now = System.currentTimeMillis();

        for (ButlerSession session : new ArrayList<>(activeSessions.values())) {
            ButlerStation station = stations.get(session.stationId);
            NPC npc = session.npc;
            if (station == null || npc == null || !npc.isSpawned() || npc.getEntity() == null) {
                if (station != null && session.holdingDoorOpen) {
                    releaseDoorOpen(station, session.sessionId);
                    session.holdingDoorOpen = false;
                }
                cleanupSessionImmediate(session);
                continue;
            }

            Player caller = Bukkit.getPlayer(session.callerUuid);
            Location npcLoc = npc.getEntity().getLocation();
            syncButlerHologram(session, npcLoc);
            if (session.section.isClub()) {
                tickClubDanceAnimation(session, npcLoc, caller);
            }

            // Caller disconnect / world-swap / walked too far watchdog during arrival or attending
            if (session.phase == SessionPhase.WALKING_TO_DOOR_FROM_INSIDE
                    || session.phase == SessionPhase.ENTERING_THROUGH_DOOR
                    || session.phase == SessionPhase.WALKING_TO_GUEST
                    || session.phase == SessionPhase.ATTENDING) {
                if (caller == null || !caller.isOnline()) {
                    beginExitSequence(session, station, false);
                    continue;
                }
                if (!caller.getWorld().equals(session.bellLocation.getWorld())
                        || caller.getLocation().distanceSquared(session.bellLocation) > maxCallerDistance * maxCallerDistance) {
                    if (caller.getOpenInventory().getTopInventory().getHolder() instanceof CasinoButlerGUI) {
                        caller.closeInventory();
                    }
                    notifyWalkedAway(caller, session.section);
                    beginExitSequence(session, station, false);
                    continue;
                }
            }

            switch (session.phase) {
                case WALKING_TO_DOOR_FROM_INSIDE -> {
                    long elapsed = now - session.phaseEnteredAtMs;
                    double distInsideSpotSq = horizontalDistSq(npcLoc, session.insideDoorSpot);
                    double distDoorMidSq = horizontalDistSq(npcLoc, session.doorMidpoint);

                    if ((elapsed >= 250L && (distInsideSpotSq <= 1.6 || distDoorMidSq <= 3.6)) || elapsed > 4000L) {
                        acquireDoorOpen(station, session.sessionId);
                        session.holdingDoorOpen = true;
                        session.phase = SessionPhase.ENTERING_THROUGH_DOOR;
                        session.phaseEnteredAtMs = now;
                        session.lastProgressAtMs = now;
                        session.lastProgressLoc = npcLoc.clone();
                        session.currentNavTarget = session.outsideDoorSpot.clone();
                        npc.getNavigator().setTarget(session.outsideDoorSpot);
                    } else {
                        if (!npc.getNavigator().isNavigating()) {
                            npc.getNavigator().setTarget(session.insideDoorSpot);
                        }
                        nudgeDoorwayIfStalled(session, session.insideDoorSpot, now, 1500L);
                    }
                }
                case ENTERING_THROUGH_DOOR -> {
                    long elapsed = now - session.phaseEnteredAtMs;
                    double outwardProgress = signedProgress(npcLoc, session.doorMidpoint, session.outDir);

                    if (outwardProgress >= 1.20) {
                        // Butler completely cleared the 2-block wall -> close the door behind him
                        if (session.holdingDoorOpen) {
                            releaseDoorOpen(station, session.sessionId);
                            session.holdingDoorOpen = false;
                        }
                        session.phase = SessionPhase.WALKING_TO_GUEST;
                        session.phaseEnteredAtMs = now;
                        session.lastProgressAtMs = now;
                        session.lastProgressLoc = npcLoc.clone();
                        navigateToStandOffPoint(session, caller, now, true);
                    } else if (elapsed > 6000L) {
                        // Failsafe so Butler never closes the door on himself if Citizens stalled
                        npc.teleport(session.outsideDoorSpot, PlayerTeleportEvent.TeleportCause.PLUGIN);
                        syncButlerHologram(session, session.outsideDoorSpot);
                        if (session.holdingDoorOpen) {
                            releaseDoorOpen(station, session.sessionId);
                            session.holdingDoorOpen = false;
                        }
                        session.phase = SessionPhase.WALKING_TO_GUEST;
                        session.phaseEnteredAtMs = now;
                        session.lastProgressAtMs = now;
                        session.lastProgressLoc = session.outsideDoorSpot.clone();
                        navigateToStandOffPoint(session, caller, now, true);
                    } else {
                        if (!npc.getNavigator().isNavigating()) {
                            npc.getNavigator().setTarget(session.outsideDoorSpot);
                        }
                        nudgeDoorwayIfStalled(session, session.outsideDoorSpot, now, 1500L);
                    }
                }
                case WALKING_TO_GUEST -> {
                    if (caller == null) {
                        beginExitSequence(session, station, false);
                        continue;
                    }
                    double distToCaller = Math.sqrt(sameWorldDistSq(npcLoc, caller.getLocation()));
                    if (distToCaller <= stopDistance + 0.65) {
                        npc.getNavigator().cancelNavigation();
                        faceLocation(npc.getEntity(), caller.getLocation());
                        onButlerArrived(session, caller);
                        continue;
                    }

                    long elapsed = now - session.phaseEnteredAtMs;
                    if (elapsed >= 10_000L && distToCaller <= stopDistance + 2.15) {
                        npc.getNavigator().cancelNavigation();
                        faceLocation(npc.getEntity(), caller.getLocation());
                        onButlerArrived(session, caller);
                        continue;
                    }

                    // Only repath if navigation ended or caller shifted meaningfully (> 1.5 blocks)
                    double playerMovedSq = sameWorldDistSq(caller.getLocation(), session.lastTrackedPlayerLoc);
                    if (!npc.getNavigator().isNavigating()) {
                        navigateToStandOffPoint(session, caller, now, true);
                    } else if (playerMovedSq > 2.25 && (now - session.lastNavRetryAtMs) >= 1200L) {
                        navigateToStandOffPoint(session, caller, now, false);
                    }

                    // Smooth stall recovery WITHOUT spamming teleports or resetting path mid-stride
                    if ((now - session.lastProgressAtMs) >= 2000L) {
                        double movedSq = sameWorldDistSq(npcLoc, session.lastProgressLoc);
                        session.lastProgressAtMs = now;
                        session.lastProgressLoc = npcLoc.clone();
                        if (movedSq < 0.04) {
                            navigateToAlternateStandOff(session, caller, now);
                        }
                    }
                }
                case ATTENDING -> {
                    if (caller == null) {
                        beginExitSequence(session, station, false);
                        continue;
                    }
                    double distToCaller = Math.sqrt(sameWorldDistSq(npcLoc, caller.getLocation()));
                    double followThreshold = Math.max(stopDistance + 1.85, 4.0);
                    if (distToCaller > followThreshold) {
                        // Track caller smoothly only when they move noticeably further away
                        if (!npc.getNavigator().isNavigating() && (now - session.lastNavRetryAtMs) >= 1200L) {
                            navigateToStandOffPoint(session, caller, now, true);
                        }
                    } else {
                        if (npc.getNavigator().isNavigating()) {
                            npc.getNavigator().cancelNavigation();
                        }
                        if (!session.section.isClub()) {
                            faceLocation(npc.getEntity(), caller.getLocation());
                        }
                    }

                    if ((now - session.lastInteractionAtMs) >= idleTimeoutMs) {
                        if (caller.getOpenInventory().getTopInventory().getHolder() instanceof CasinoButlerGUI) {
                            caller.closeInventory();
                        }
                        switch (session.section) {
                            case VIP -> DCMessage.sendInfo(caller, "&#FACC15VIP Butler: &#FDE68AIt has been my pleasure, "
                                    + resolveHonorificWord(caller) + ". Ring your bell anytime should you wish more service.");
                            case CLUB -> DCMessage.sendInfo(caller, "&#EC4899Club Girl: &#FBCFE8Enjoy the music hun! Buzz the bell whenever you want more drinks or shots~");
                            case VIP_CLUB -> DCMessage.sendInfo(caller, "&#F43F5EVIP Club Girl: &#FBCFE8Catch you in a bit, &#EC4899"
                                    + resolveClubNicknameWord(caller) + "&#FBCFE8~ Buzz whenever you're ready for another round!");
                            case STANDARD, DANCERS, CLUB_DANCERS -> DCMessage.sendInfo(caller, "&#0CBF93Casino Butler: &#BAE6FDThank you! Ring the table bell anytime you need another round.");
                        }
                        beginExitSequence(session, station, false);
                    }
                }
                case WALKING_TO_DOOR -> {
                    long elapsed = now - session.phaseEnteredAtMs;
                    double distOutsideSpotSq = horizontalDistSq(npcLoc, session.outsideDoorSpot);
                    double distDoorMidSq = horizontalDistSq(npcLoc, session.doorMidpoint);
                    if (!session.holdingDoorOpen && (distOutsideSpotSq <= 9.0 || distDoorMidSq <= 9.0)) {
                        acquireDoorOpen(station, session.sessionId);
                        session.holdingDoorOpen = true;
                    }
                    if (distOutsideSpotSq <= 2.4 || distDoorMidSq <= 5.0 || elapsed > 6000L) {
                        if (!session.holdingDoorOpen) {
                            acquireDoorOpen(station, session.sessionId);
                            session.holdingDoorOpen = true;
                        }
                        session.phase = SessionPhase.ENTERING_BACKSTAGE;
                        session.phaseEnteredAtMs = now;
                        session.lastProgressAtMs = now;
                        session.lastProgressLoc = npcLoc.clone();
                        session.currentNavTarget = station.getSpawnLocation().clone();
                        npc.getNavigator().setTarget(station.getSpawnLocation());
                    } else {
                        if (!npc.getNavigator().isNavigating()) {
                            npc.getNavigator().setTarget(session.outsideDoorSpot);
                        }
                        nudgeDoorwayIfStalled(session, session.outsideDoorSpot, now, 900L);
                    }
                }
                case ENTERING_BACKSTAGE -> {
                    long elapsed = now - session.phaseEnteredAtMs;
                    double inwardProgress = -signedProgress(npcLoc, session.doorMidpoint, session.outDir);
                    double distSpawnSq = sameWorldDistSq(npcLoc, station.getSpawnLocation());
                    if (inwardProgress >= 0.85 || distSpawnSq <= 2.25 || elapsed > 4000L) {
                        if (session.holdingDoorOpen) {
                            releaseDoorOpen(station, session.sessionId);
                            session.holdingDoorOpen = false;
                        }
                        cleanupSessionImmediate(session);
                    } else {
                        if (!npc.getNavigator().isNavigating()) {
                            npc.getNavigator().setTarget(station.getSpawnLocation());
                        }
                        nudgeDoorwayIfStalled(session, station.getSpawnLocation(), now, 750L);
                    }
                }
            }
        }
    }

    private void nudgeDoorwayIfStalled(ButlerSession session, @Nullable Location target, long now, long stallThresholdMs) {
        if (session == null || target == null || session.npc == null || !session.npc.isSpawned()) return;
        Entity ent = session.npc.getEntity();
        if (ent == null) return;
        Location cur = ent.getLocation();

        if ((now - session.lastProgressAtMs) < stallThresholdMs) return;

        double movedSq = sameWorldDistSq(cur, session.lastProgressLoc);
        session.lastProgressAtMs = now;
        session.lastProgressLoc = cur.clone();
        if (movedSq >= 0.04) return;

        Vector delta = target.toVector().subtract(cur.toVector()).setY(0);
        if (delta.lengthSquared() < 0.01) return;
        delta.normalize().multiply(0.45);

        Location next = cur.clone().add(delta);
        if (!isPassableNpcColumn(next.getBlock())) {
            boolean nearOpenDoor = session.holdingDoorOpen
                    && session.doorMidpoint != null
                    && horizontalDistSq(cur, session.doorMidpoint) <= 12.0;
            Block feet = next.getBlock();
            Block head = feet.getRelative(BlockFace.UP);
            Block aboveHead = head.getRelative(BlockFace.UP);
            if (isPassableForNpc(head) && isPassableForNpc(aboveHead)) {
                next.setY(Math.floor(cur.getY()) + 1.0);
            } else if (!nearOpenDoor) {
                Vector perp = new Vector(-delta.getZ(), 0, delta.getX());
                Location s1 = cur.clone().add(perp);
                Location s2 = cur.clone().subtract(perp);
                if (isPassableNpcColumn(s1.getBlock())) {
                    next = s1;
                } else if (isPassableNpcColumn(s2.getBlock())) {
                    next = s2;
                } else {
                    return;
                }
            }
        }
        next.setDirection(delta);
        session.npc.teleport(next, PlayerTeleportEvent.TeleportCause.PLUGIN);
        syncButlerHologram(session, next);
        session.npc.getNavigator().setTarget(target);
    }

    private Location findWalkableStandOffSpot(Location npcLoc, Location callerLoc, Location bellLoc) {
        Vector away = npcLoc.toVector().subtract(callerLoc.toVector()).setY(0);
        if (away.lengthSquared() < 0.04) {
            away = bellLoc.toVector().subtract(callerLoc.toVector()).setY(0);
        }
        if (away.lengthSquared() < 0.04) {
            away = new Vector(0, 0, 1);
        } else {
            away.normalize();
        }
        double baseYawRad = Math.atan2(away.getZ(), away.getX());

        double[] radii = {stopDistance, Math.max(1.5, stopDistance - 0.55), stopDistance + 0.8, stopDistance + 1.55};
        int[] angleOffsetsDeg = {0, 35, -35, 70, -70, 105, -105, 145, -145, 180};
        int[] yOffsets = {0, -1, 1};

        for (double r : radii) {
            for (int deg : angleOffsetsDeg) {
                double rad = baseYawRad + Math.toRadians(deg);
                double cx = callerLoc.getX() + Math.cos(rad) * r;
                double cz = callerLoc.getZ() + Math.sin(rad) * r;
                for (int dy : yOffsets) {
                    Location cand = new Location(callerLoc.getWorld(), cx, callerLoc.getBlockY() + dy, cz);
                    if (horizontalDistSq(cand, bellLoc) < 0.85) continue;
                    if (isStandableLoungeSpot(cand)) {
                        return cand;
                    }
                }
            }
        }

        // Fallback: search clean open floor tiles around the service bell
        for (int deg : angleOffsetsDeg) {
            double rad = baseYawRad + Math.toRadians(deg);
            double cx = bellLoc.getX() + 0.5 + Math.cos(rad) * 1.6;
            double cz = bellLoc.getZ() + 0.5 + Math.sin(rad) * 1.6;
            for (int dy : yOffsets) {
                Location cand = new Location(bellLoc.getWorld(), cx, bellLoc.getBlockY() + dy, cz);
                if (isStandableLoungeSpot(cand)) {
                    return cand;
                }
            }
        }

        Location fallback = callerLoc.clone().add(away.multiply(stopDistance));
        fallback.setY(callerLoc.getY());
        return fallback;
    }

    private boolean isStandableLoungeSpot(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        Block feet = loc.getBlock();
        if (!isPassableNpcColumn(feet)) return false;

        Block below = feet.getRelative(BlockFace.DOWN);
        boolean solidBelow = below.getType().isSolid()
                || below.getType().name().endsWith("_CARPET")
                || (!feet.getType().isAir() && below.getRelative(BlockFace.DOWN).getType().isSolid());
        if (!solidBelow) return false;

        if (findViolatedStation(loc) != null) return false;

        // Avoid MyFurniture chairs/tables/plants rendered via Interaction or non-marker ArmorStands
        Location checkCenter = loc.clone().add(0, 0.9, 0);
        for (Entity e : loc.getWorld().getNearbyEntities(checkCenter, 0.42, 0.65, 0.42)) {
            if (e instanceof Player || e.hasMetadata("NPC")) continue;
            if (e.getScoreboardTags().contains(TAG_NPC_HOLO) || e.getScoreboardTags().contains(TAG_BELL_HOLO)) continue;
            EntityType t = e.getType();
            if (t == EntityType.INTERACTION) return false;
            if (e instanceof org.bukkit.entity.ArmorStand as && !as.isMarker()) return false;
        }
        return true;
    }

    private void navigateToStandOffPoint(ButlerSession session, Player caller, long now, boolean forceSetTarget) {
        Location npcLoc = session.npc.getEntity().getLocation();
        Location target = findWalkableStandOffSpot(npcLoc, caller.getLocation(), session.bellLocation);
        if (!forceSetTarget && session.currentNavTarget != null
                && horizontalDistSq(target, session.currentNavTarget) < 0.81) {
            return;
        }
        session.currentNavTarget = target.clone();
        session.lastTrackedPlayerLoc = caller.getLocation().clone();
        session.npc.getNavigator().setTarget(target);
        session.lastNavRetryAtMs = now;
    }

    private void navigateToAlternateStandOff(ButlerSession session, Player caller, long now) {
        Location npcLoc = session.npc.getEntity().getLocation();
        Location bell = session.bellLocation;
        // Try shifting around the caller/bell perpendicular to current vector
        Location base = findWalkableStandOffSpot(
                npcLoc.clone().add(bell.getZ() - caller.getLocation().getZ(), 0, caller.getLocation().getX() - bell.getX()),
                caller.getLocation(),
                bell
        );
        session.currentNavTarget = base.clone();
        session.lastTrackedPlayerLoc = caller.getLocation().clone();
        session.npc.getNavigator().setTarget(base);
        session.lastNavRetryAtMs = now;
    }

    private void tickClubDanceAnimation(ButlerSession session, Location npcLoc, @Nullable Player caller) {
        if (session == null || session.npc == null || !session.npc.isSpawned()) return;
        Entity ent = session.npc.getEntity();
        if (ent == null || npcLoc == null || npcLoc.getWorld() == null) return;
        session.animStep++;
        long step = session.animStep;
        Player npcPlayer = (ent instanceof Player p) ? p : null;
        boolean walking = session.phase != SessionPhase.ATTENDING || session.npc.getNavigator().isNavigating();

        // Natural Citizens NPC posture: calm natural idle with subtle periodic dance flourish
        if (!walking) {
            Location lookTarget = (caller != null && caller.isOnline()) ? caller.getLocation() : session.bellLocation;
            float baseYaw = computeHorizontalYaw(npcLoc, lookTarget);

            long mod = step % 100; // 10-second cadence (2 ticks/step -> 10 steps/sec)
            if (mod >= 20 && mod <= 30) {
                if ((mod % 2) == 0) {
                    int beat = (int) ((mod - 20) / 2); // 0..5 brief 1.2s dance burst
                    if (npcPlayer != null) {
                        try { npcPlayer.setSneaking(beat == 2); } catch (Throwable ignored) {}
                        if (beat == 0 || beat == 4) {
                            npcPlayer.swingMainHand();
                        } else if (beat == 2) {
                            npcPlayer.swingOffHand();
                        }
                    }
                    float yawOff = switch (beat) {
                        case 0 -> 14.0f;
                        case 1 -> 6.0f;
                        case 2 -> -14.0f;
                        case 3 -> -6.0f;
                        case 4 -> 10.0f;
                        default -> 0.0f;
                    };
                    float pitchOff = (beat % 2 == 0) ? 7.0f : -4.0f;
                    ent.setRotation(baseYaw + yawOff, pitchOff);
                    if (beat == 2 || beat == 4) {
                        Particle pType = (beat == 2) ? Particle.NOTE : Particle.HEART;
                        npcLoc.getWorld().spawnParticle(pType, npcLoc.clone().add(0, 1.9, 0), 1, 0.22, 0.12, 0.22, 0.02);
                    }
                }
            } else {
                if (npcPlayer != null && npcPlayer.isSneaking()) {
                    try { npcPlayer.setSneaking(false); } catch (Throwable ignored) {}
                }
                if ((step % 4) == 0) {
                    ent.setRotation(baseYaw, 0.0f);
                }
            }
            return;
        }

        // Upright strut walk (zero crouch-spam, subtle hand swing & sparkle)
        if (npcPlayer != null) {
            if (npcPlayer.isSneaking()) {
                try { npcPlayer.setSneaking(false); } catch (Throwable ignored) {}
            }
            if (step % 18 == 0) {
                npcPlayer.swingMainHand();
            } else if (step % 18 == 9) {
                npcPlayer.swingOffHand();
            }
        }
        if (step % 24 == 0) {
            Particle pType = ((step / 24) % 2 == 0) ? Particle.NOTE : Particle.HEART;
            npcLoc.getWorld().spawnParticle(pType, npcLoc.clone().add(0, 1.95, 0), 1, 0.2, 0.1, 0.2, 0.4);
        }
    }

    private static float computeHorizontalYaw(Location from, Location to) {
        if (from == null || to == null) return 0.0f;
        Vector dir = to.toVector().subtract(from.toVector()).setY(0);
        if (dir.lengthSquared() < 0.0001) return from.getYaw();
        Location tmp = from.clone().setDirection(dir);
        return tmp.getYaw();
    }

    private void onButlerArrived(ButlerSession session, Player caller) {
        session.phase = SessionPhase.ATTENDING;
        session.touchInteraction();
        if (!session.menuOpened) {
            session.menuOpened = true;
            World w = caller.getWorld();
            Location npcLoc = session.npc.getEntity().getLocation();
            String staffLabel = session.persona != null ? session.persona.displayName() : "";
            switch (session.section) {
                case VIP -> {
                    w.playSound(npcLoc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.85f, 1.35f);
                    w.spawnParticle(Particle.END_ROD, npcLoc.clone().add(0, 1.4, 0), 10, 0.35, 0.4, 0.35, 0.02);
                    String speaker = staffLabel.isEmpty() ? "VIP Butler" : ("VIP Butler (" + staffLabel + ")");
                    DCMessage.sendGeneral(caller, "&#FACC15" + speaker + ": &#FDE68AGood evening, " + resolveHonorificWord(caller)
                            + " &#FFFFFF" + caller.getName() + "&#FDE68A. Our cellar & private kitchen are at your command.");
                }
                case CLUB -> {
                    w.playSound(npcLoc, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 1.45f);
                    w.spawnParticle(Particle.HEART, npcLoc.clone().add(0, 1.5, 0), 6, 0.35, 0.35, 0.35, 0.02);
                    String speaker = staffLabel.isEmpty() ? "Club Girl" : ("Club Girl (" + staffLabel + ")");
                    DCMessage.sendGeneral(caller, "&#EC4899" + speaker + ": &#FBCFE8Heyyy " + caller.getName()
                            + "! Ready for shots, cocktails or bites? Take a peek~");
                }
                case VIP_CLUB -> {
                    w.playSound(npcLoc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.45f);
                    w.playSound(npcLoc, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.6f);
                    w.spawnParticle(Particle.HEART, npcLoc.clone().add(0, 1.5, 0), 8, 0.35, 0.4, 0.35, 0.02);
                    String speaker = staffLabel.isEmpty() ? "VIP Club Girl" : ("VIP Club Girl (" + staffLabel + ")");
                    DCMessage.sendGeneral(caller, "&#F43F5E" + speaker + ": &#FBCFE8Heyyy &#EC4899"
                            + resolveClubNicknameWord(caller) + " &#FFFFFF" + caller.getName() + "&#FBCFE8~ Looking good tonight! Anything from the VIP bottle stash is yours~");
                }
                case STANDARD, DANCERS, CLUB_DANCERS -> {
                    w.playSound(npcLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.65f, 1.25f);
                    String speaker = staffLabel.isEmpty() ? "Casino Butler" : ("Casino Butler (" + staffLabel + ")");
                    DCMessage.sendGeneral(caller, "&#0CBF93" + speaker + ": &#BAE6FDRight beside your table! Browse our cocktails, plates & chips.");
                }
            }
            CasinoButlerGUI.open(this, session, caller, 0);
        }
    }

    public void beginExitSequence(ButlerSession session, @Nullable ButlerStation station, boolean silent) {
        if (session == null) return;
        ButlerStation st = station != null ? station : stations.get(session.stationId);
        if (st == null || session.npc == null || !session.npc.isSpawned() || session.npc.getEntity() == null) {
            if (st != null && session.holdingDoorOpen) {
                releaseDoorOpen(st, session.sessionId);
                session.holdingDoorOpen = false;
            }
            cleanupSessionImmediate(session);
            return;
        }
        if (session.npc.getEntity() instanceof Player np) {
            try { np.setSneaking(false); } catch (Throwable ignored) {}
        }
        if (session.phase == SessionPhase.WALKING_TO_DOOR || session.phase == SessionPhase.ENTERING_BACKSTAGE) {
            return;
        }
        if (silent) {
            if (session.holdingDoorOpen) {
                releaseDoorOpen(st, session.sessionId);
                session.holdingDoorOpen = false;
            }
            cleanupSessionImmediate(session);
            return;
        }
        if (session.phase == SessionPhase.WALKING_TO_DOOR_FROM_INSIDE) {
            // Never stepped out onto the floor yet — go straight back to spawn and close cleanly
            session.phase = SessionPhase.ENTERING_BACKSTAGE;
            session.phaseEnteredAtMs = System.currentTimeMillis();
            session.lastProgressAtMs = System.currentTimeMillis();
            session.lastProgressLoc = session.npc.getEntity().getLocation().clone();
            session.currentNavTarget = st.getSpawnLocation().clone();
            session.npc.getNavigator().setTarget(st.getSpawnLocation());
            return;
        }
        if (session.phase == SessionPhase.ENTERING_THROUGH_DOOR) {
            // Walk directly back to spawn while door is still open!
            session.phase = SessionPhase.ENTERING_BACKSTAGE;
            session.phaseEnteredAtMs = System.currentTimeMillis();
            session.lastProgressAtMs = System.currentTimeMillis();
            session.lastProgressLoc = session.npc.getEntity().getLocation().clone();
            session.currentNavTarget = st.getSpawnLocation().clone();
            session.npc.getNavigator().setTarget(st.getSpawnLocation());
            return;
        }
        session.phase = SessionPhase.WALKING_TO_DOOR;
        session.phaseEnteredAtMs = System.currentTimeMillis();
        session.lastProgressAtMs = System.currentTimeMillis();
        session.lastProgressLoc = session.npc.getEntity().getLocation().clone();
        session.currentNavTarget = session.outsideDoorSpot.clone();
        session.npc.getNavigator().setTarget(session.outsideDoorSpot);
    }

    private void cleanupSessionImmediate(ButlerSession session) {
        if (session == null) return;
        activeSessions.remove(session.sessionId, session);
        activeByBellKey.remove(session.bellKey, session);
        activeByCaller.remove(session.callerUuid, session);
        removeButlerHologram(session);
        if (session.npc != null) {
            activeByNpcId.remove(session.npc.getId(), session);
            try {
                if (session.npc.isSpawned() && session.npc.getEntity() != null) {
                    Location loc = session.npc.getEntity().getLocation();
                    loc.getWorld().spawnParticle(Particle.CLOUD, loc.clone().add(0, 1.0, 0), 8, 0.25, 0.4, 0.25, 0.02);
                }
                session.npc.destroy();
            } catch (Throwable ignored) {}
        }
    }

    private void acquireDoorOpen(ButlerStation station, String sessionId) {
        if (station == null) return;
        Set<String> holders = doorHoldersByStation.computeIfAbsent(station.getId(), k -> ConcurrentHashMap.newKeySet());
        boolean wasEmpty = holders.isEmpty();
        holders.add(sessionId);
        if (wasEmpty) {
            openDoorBlocks(station);
        }
    }

    private void releaseDoorOpen(ButlerStation station, String sessionId) {
        if (station == null) return;
        Set<String> holders = doorHoldersByStation.get(station.getId());
        if (holders == null) {
            closeDoorBlocks(station);
            return;
        }
        holders.remove(sessionId);
        if (holders.isEmpty()) {
            closeDoorBlocks(station);
        }
    }

    private void openDoorBlocks(ButlerStation station) {
        if (station == null || station.getDoorBlocks().isEmpty()) return;
        List<BlockCoord> coords = station.getDoorBlocks();
        BlockData[] closedArr = savedClosedDoors.computeIfAbsent(station.getId(), k -> new BlockData[coords.size()]);
        Location soundLoc = null;
        for (int i = 0; i < coords.size(); i++) {
            Block b = coords.get(i).resolveBlock();
            if (b == null) continue;
            if (!b.getType().isAir()) {
                closedArr[i] = b.getBlockData().clone();
            } else if (closedArr[i] == null) {
                closedArr[i] = parseBlockDataSafe(coords.get(i).closedDataStr());
            }
            if (soundLoc == null) soundLoc = b.getLocation().add(0.5, 0.5, 0.5);
            b.setType(Material.AIR, false);
        }
        if (soundLoc != null && soundLoc.getWorld() != null) {
            soundLoc.getWorld().playSound(soundLoc, Sound.BLOCK_IRON_DOOR_OPEN, 0.75f, 1.15f);
            soundLoc.getWorld().spawnParticle(Particle.POOF, soundLoc, 6, 0.3, 0.5, 0.3, 0.02);
        }
    }

    private void closeDoorBlocks(ButlerStation station) {
        if (station == null || station.getDoorBlocks().isEmpty()) return;
        List<BlockCoord> coords = station.getDoorBlocks();
        BlockData[] cached = savedClosedDoors.get(station.getId());
        Location soundLoc = null;
        for (int i = 0; i < coords.size(); i++) {
            Block b = coords.get(i).resolveBlock();
            if (b == null) continue;
            BlockData restore = (cached != null && i < cached.length && cached[i] != null)
                    ? cached[i]
                    : parseBlockDataSafe(coords.get(i).closedDataStr());
            b.setBlockData(restore, false);
            if (soundLoc == null) soundLoc = b.getLocation().add(0.5, 0.5, 0.5);
        }
        if (soundLoc != null && soundLoc.getWorld() != null) {
            soundLoc.getWorld().playSound(soundLoc, Sound.BLOCK_IRON_DOOR_CLOSE, 0.75f, 0.95f);
        }
    }

    private static double horizontalDistSq(@Nullable Location a, @Nullable Location b) {
        if (a == null || b == null || a.getWorld() == null || !a.getWorld().equals(b.getWorld())) {
            return Double.MAX_VALUE;
        }
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return (dx * dx) + (dz * dz);
    }

    private static double signedProgress(Location pos, Location origin, Vector dir) {
        return (pos.getX() - origin.getX()) * dir.getX() + (pos.getZ() - origin.getZ()) * dir.getZ();
    }

    private static boolean isPassableNpcColumn(Block feet) {
        return isPassableForNpc(feet) && isPassableForNpc(feet.getRelative(BlockFace.UP));
    }

    private static boolean isPassableForNpc(Block b) {
        if (b == null) return false;
        Material m = b.getType();
        if (m.isAir() || b.isPassable()) return true;
        String n = m.name();
        return n.endsWith("_CARPET") || n.endsWith("_PRESSURE_PLATE") || n.contains("BANNER") || n.contains("SIGN");
    }

    private static BlockData parseBlockDataSafe(String raw) {
        if (raw != null && !raw.isBlank()) {
            try {
                return Bukkit.createBlockData(raw);
            } catch (Throwable ignored) {}
        }
        return Material.POLISHED_BLACKSTONE_BRICKS.createBlockData();
    }

    private void notifyWalkedAway(Player player, Section section) {
        if (player == null || !player.isOnline()) return;
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.75f, 1.0f);
        switch (section) {
            case VIP -> DCMessage.sendWarning(player, "&#FACC15VIP Butler: &#FDE047It appears " + resolveHonorificWord(player)
                    + " stepped away from the table — room service cancelled and returned backstage.");
            case CLUB -> DCMessage.sendWarning(player, "&#EC4899Club Girl: &#FBCFE8Heyy where'd ya go?! Ring the bell again if you still want drinks~");
            case VIP_CLUB -> DCMessage.sendWarning(player, "&#F43F5EVIP Club Girl: &#FBCFE8Aww where'd ya wander off to, &#EC4899"
                    + resolveClubNicknameWord(player) + "&#FBCFE8 — ring when you're back at the booth!");
            case STANDARD, DANCERS, CLUB_DANCERS -> DCMessage.sendWarning(player, "You stepped too far from the bell — the Casino Butler cancelled the call and returned backstage.");
        }
    }

    // =========================================================================
    // Purchase Fulfillment, Economy & Inventory-Full Safety Fallback
    // =========================================================================

    public boolean purchaseItem(Player player, @Nullable ButlerSession session, Section section, MenuItemSpec item, int qty) {
        if (player == null || !player.isOnline() || item == null) return false;
        int amount = Math.max(1, Math.min(64, qty));

        if (section.isClub() && item.category() == CategoryType.CHIPS) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.95f);
            DCMessage.sendWarning(player, "Casino Chips are only served on the main Casino floor — grab a drink or shot instead!");
            return false;
        }

        if (item.vipOnly() && !section.isVip()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.95f);
            String secTitle = section.isClub() ? "VIP Club" : "VIP Lounge";
            DCMessage.sendWarning(player, "This reserve selection is reserved exclusively for &#FACC15" + secTitle + " &#FDE047guests.");
            return false;
        }

        if (session != null) {
            session.touchInteraction();
        }

        ItemStack prototype = buildDeliverableItem(item, 1);
        if (prototype == null || prototype.getType().isAir()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
            DCMessage.sendError(player, "Could not prepare that order right now (Casino Chips module unavailable).");
            return false;
        }

        double unitPrice = resolveEffectivePrice(player, section, item.category(), item.price());
        double totalCost = unitPrice * amount;

        // Inventory-Full safety check BEFORE withdrawing coins!
        if (blockWhenInventoryFull && !hasInventorySpaceFor(player, prototype, amount)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.95f);
            DCMessage.sendWarning(player, "Inventory Full: &#FDE047Clear space for &#FFFFFF" + amount + "x "
                    + org.bukkit.ChatColor.stripColor(ColorUtil.colorize(item.name())) + " &#FDE047before ordering — no coins were charged.");
            return false;
        }

        double bal = getCoinBalance(player);
        if (bal + 1e-6 < totalCost) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
            DCMessage.sendError(player, "Insufficient funds! Requires &#FFFFFF$" + formatMoney(totalCost)
                    + " &#FCA5A5(Balance: &#FFFFFF$" + formatMoney(bal) + "&#FCA5A5).");
            return false;
        }

        if (totalCost > 0 && !withdrawCoins(player, totalCost)) {
            DCMessage.sendError(player, "Payment transaction could not be completed.");
            return false;
        }

        // Deliver items safely across full stack amounts with refund/drop fail-safe if race occurred
        int remaining = amount;
        List<ItemStack> leftoverDrops = new ArrayList<>();
        int maxStack = Math.max(1, prototype.getMaxStackSize());
        while (remaining > 0) {
            int batch = Math.min(maxStack, remaining);
            remaining -= batch;
            ItemStack delivery = buildDeliverableItem(item, batch);
            if (delivery == null) continue;
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(delivery);
            leftoverDrops.addAll(overflow.values());
        }
        if (!leftoverDrops.isEmpty()) {
            for (ItemStack extra : leftoverDrops) {
                player.getWorld().dropItemNaturally(player.getLocation(), extra);
            }
            DCMessage.sendInfo(player, "Some items overflowed onto the carpet beside your feet.");
        }

        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().recordCasinoButlerOrder(
                    player.getUniqueId(), player.getName(), section.name(),
                    session != null ? session.stationId : "preview",
                    item.id(), org.bukkit.ChatColor.stripColor(ColorUtil.colorize(item.name())),
                    amount, totalCost
            );
        }

        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.65f, 1.55f);
        if (plugin.getStoryDialogueRouter() != null) {
            plugin.getStoryDialogueRouter().recordObjectiveProgress(
                    player, dc.dcessentials.modules.npc.model.StageActionType.CASINO_TIP_OR_PLAY, "club_performer_or_bell", 1);
        }
        String prefixSpeaker = switch (section) {
            case VIP -> "&#FACC15VIP Butler: &#FDE68AVery good, " + resolveHonorificWord(player) + " — ";
            case CLUB -> "&#EC4899Club Girl: &#FBCFE8Here ya go sweetie — ";
            case VIP_CLUB -> "&#F43F5EVIP Club Girl: &#FBCFE8Coming right up, &#EC4899" + resolveClubNicknameWord(player) + " &#FBCFE8— ";
            case STANDARD, DANCERS, CLUB_DANCERS -> "&#0CBF93Casino Butler: &#BAE6FDServed fresh — ";
        };
        DCMessage.sendGeneral(player, prefixSpeaker + "&#FFFFFF" + amount + "x " + item.name()
                + " &#0CBF93for &#FACC15$" + formatMoney(totalCost) + "&#0CBF93.");
        if (plugin.getRandomScriptsManager() != null && plugin.getRandomScriptsManager().getCasinoClubAiService() != null) {
            plugin.getRandomScriptsManager().getCasinoClubAiService().notifyPlayerOrderedDrink(player, item.category() == CategoryType.SHOTS || item.category() == CategoryType.COCKTAILS || item.category() == CategoryType.CHAMPAGNE);
        }
        return true;
    }

    public double resolveEffectivePrice(Section section, double basePrice) {
        return resolveEffectivePrice(null, section, null, basePrice);
    }

    public double resolveEffectivePrice(@Nullable Player player, Section section, @Nullable CategoryType category, double basePrice) {
        double discount = 0.0;
        if (section != null && section.isVip() && vipDiscountPct > 0.0) {
            discount = Math.max(discount, vipDiscountPct);
        }
        // Patron Stage Bar Discount applies only to beverages/cuisine (never Chips face value!)
        if (player != null && category != CategoryType.CHIPS && dancerService != null) {
            double patronPct = dancerService.getPatronDiscountPct(player.getUniqueId());
            if (patronPct > 0.0) {
                discount = Math.min(40.0, discount + patronPct);
            }
        }
        if (discount > 0.0) {
            return Math.max(0.0, Math.round(basePrice * (1.0 - (discount / 100.0)) * 100.0) / 100.0);
        }
        return basePrice;
    }

    public @Nullable ItemStack buildDeliverableItem(MenuItemSpec spec, int amount) {
        if (spec == null) return null;
        if (spec.chipDenomination() > 0.0) {
            ItemStack chip = createVegasChip(spec.chipDenomination(), amount);
            return chip;
        }
        ItemStack stack = new ItemStack(spec.material(), Math.max(1, amount));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(spec.name()));
            List<String> lore = new ArrayList<>();
            lore.add(" ");
            for (String line : spec.description()) {
                lore.add("&7┃ &7" + line);
            }
            if (!spec.effects().isEmpty()) {
                lore.add(" ");
                for (EffectSpec eff : spec.effects()) {
                    lore.add("&f┃ &#34D399+" + formatEffectName(eff.type()) + " "
                            + romanNumeral(eff.amplifier() + 1) + " &8(" + eff.durationSeconds() + "s)");
                }
            }
            meta.lore(ColorUtil.toItemLore(lore));
            meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ATTRIBUTES);
            if (spec.glint()) {
                meta.setEnchantmentGlintOverride(true);
            }
            if (meta instanceof PotionMeta pm) {
                pm.setColor(spec.potionColor());
                for (EffectSpec eff : spec.effects()) {
                    pm.addCustomEffect(new PotionEffect(eff.type(), eff.durationSeconds() * 20, eff.amplifier(), true, true, true), true);
                }
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private @Nullable ItemStack createVegasChip(double denomination, int amount) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vegas")) return null;
        try {
            Class<?> apiCls = Class.forName("com.github.Shimado.vegasapi.VegasAPI");
            Object chipUtil = apiCls.getMethod("getChipUtil").invoke(null);
            if (chipUtil == null) {
                Object vegasPlugin = Bukkit.getPluginManager().getPlugin("Vegas");
                if (vegasPlugin != null) {
                    chipUtil = vegasPlugin.getClass().getMethod("getChipUtil").invoke(vegasPlugin);
                }
            }
            if (chipUtil != null) {
                Object res = chipUtil.getClass().getMethod("getChip", double.class, int.class)
                        .invoke(chipUtil, denomination, Math.max(1, amount));
                if (res instanceof ItemStack st && !st.getType().isAir()) {
                    return st;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static boolean hasInventorySpaceFor(Player player, ItemStack prototype, int quantity) {
        if (player == null || prototype == null || quantity <= 0) return true;
        int maxStack = Math.max(1, prototype.getMaxStackSize());
        int remaining = quantity;
        for (ItemStack slot : player.getInventory().getStorageContents()) {
            if (slot == null || slot.getType().isAir()) {
                remaining -= maxStack;
            } else if (slot.isSimilar(prototype) && slot.getAmount() < maxStack) {
                remaining -= (maxStack - slot.getAmount());
            }
            if (remaining <= 0) return true;
        }
        return false;
    }

    public double getCoinBalance(Player player) {
        var fm = plugin.getForgeManager();
        return fm != null ? fm.getCoinBalance(player) : 0.0;
    }

    private boolean withdrawCoins(Player player, double amount) {
        var fm = plugin.getForgeManager();
        return fm != null && fm.withdrawCoins(player, amount);
    }

    public boolean depositCoins(Player player, double amount) {
        if (player == null || amount <= 0) return false;
        var fm = plugin.getForgeManager();
        if (fm == null) return false;
        fm.depositCoins(player, amount);
        return true;
    }

    /**
     * Evaluates the total cash value of a Vegas casino chip stack (returns 0.0 if not a valid Vegas chip).
     */
    public double evaluateVegasChip(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !Bukkit.getPluginManager().isPluginEnabled("Vegas")) {
            return 0.0;
        }
        try {
            Class<?> apiCls = Class.forName("com.github.Shimado.vegasapi.VegasAPI");
            Object chipUtil = apiCls.getMethod("getChipUtil").invoke(null);
            if (chipUtil == null) {
                Object vegasPlugin = Bukkit.getPluginManager().getPlugin("Vegas");
                if (vegasPlugin != null) {
                    chipUtil = vegasPlugin.getClass().getMethod("getChipUtil").invoke(vegasPlugin);
                }
            }
            if (chipUtil != null) {
                Object isChip = chipUtil.getClass().getMethod("isChip", ItemStack.class).invoke(chipUtil, stack);
                if (Boolean.TRUE.equals(isChip)) {
                    Object total = chipUtil.getClass().getMethod("getChipsPrice", ItemStack.class).invoke(chipUtil, stack);
                    if (total instanceof Number n && n.doubleValue() > 0.0) {
                        return n.doubleValue();
                    }
                    Object one = chipUtil.getClass().getMethod("getOneChipPrice", ItemStack.class).invoke(chipUtil, stack);
                    if (one instanceof Number n && n.doubleValue() > 0.0) {
                        return n.doubleValue() * stack.getAmount();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return 0.0;
    }

    public DCCosmetics getPlugin() {
        return plugin;
    }

    public @Nullable CasinoStaffService getStaffService() {
        return staffService;
    }

    // =========================================================================
    // Listeners for Butler NPC Interaction & Cleanup
    // =========================================================================

    private class ButlerCitizensListener implements Listener {
        @EventHandler(priority = EventPriority.LOWEST)
        public void onNpcRightClick(NPCRightClickEvent event) {
            handleButlerNpcClick(event.getClicker(), event.getNPC(), event);
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void onNpcLeftClick(NPCLeftClickEvent event) {
            handleButlerNpcClick(event.getClicker(), event.getNPC(), event);
        }

        private void handleButlerNpcClick(Player clicker, NPC npc, org.bukkit.event.Cancellable event) {
            if (npc == null) return;
            ButlerSession session = activeByNpcId.get(npc.getId());
            if (session == null) return;
            event.setCancelled(true);

            if (!clicker.getUniqueId().equals(session.callerUuid)) {
                String busyMsg = session.section.isClub()
                        ? (session.section.hexColor() + getHonorTitlePrefix(session.section)
                            + ": &#FBCFE8Sorry babe — I'm serving this booth right now! Ring your own bell~")
                        : "Casino Butler: &#BAE6FDPardon me — I am attending another guest at the moment. Ring a desk bell anytime!";
                DCMessage.sendInfo(clicker, busyMsg);
                return;
            }
            session.touchInteraction();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (clicker.isOnline()) {
                    CasinoButlerGUI.open(CasinoButlerService.this, session, clicker, 0);
                }
            });
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        clickDebounceUntil.remove(uid);
        pendingBellBind.remove(uid);
        backstageTestPlayers.remove(uid);
        guardDenyCooldowns.remove(uid);
        ButlerSession active = activeByCaller.get(uid);
        if (active != null) {
            beginExitSequence(active, stations.get(active.stationId), false);
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        World world = event.getWorld();
        int cx = event.getChunk().getX();
        int cz = event.getChunk().getZ();
        for (Entity e : event.getChunk().getEntities()) {
            if (e.getScoreboardTags().contains(TAG_BELL_HOLO)) {
                e.remove();
            } else if (e.getScoreboardTags().contains(TAG_NPC_HOLO)) {
                boolean activeOwned = activeSessions.values().stream()
                        .anyMatch(s -> s.npcHologram != null && s.npcHologram.getUniqueId().equals(e.getUniqueId()));
                if (!activeOwned) {
                    e.remove();
                }
            }
        }
        if (!bellHologramEnabled) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!bellHologramEnabled || !world.isChunkLoaded(cx, cz)) return;
            for (ButlerStation st : stations.values()) {
                for (BlockCoord bc : st.getBellLocations()) {
                    if (bc.world() != null && bc.world().equalsIgnoreCase(world.getName())
                            && (bc.x() >> 4) == cx && (bc.z() >> 4) == cz) {
                        spawnBellHologram(st, bc);
                    }
                }
            }
        }, 2L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerMoveBackstageGuard(PlayerMoveEvent event) {
        Location to = event.getTo();
        Location from = event.getFrom();
        if (to == null) return;
        if (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ()
                && from.getWorld() != null && from.getWorld().equals(to.getWorld())) {
            return;
        }
        Player player = event.getPlayer();
        if (isAuthorizedForBackstage(player)) return;

        ButlerStation violated = findViolatedStation(to);
        if (violated == null) return;

        Location safeOut = computeSafeOutsideEject(violated, from);
        Vector push = computeOutwardKnockbackVector(violated, to, safeOut);
        if (player.isInsideVehicle()) player.leaveVehicle();
        if (player.isGliding()) player.setGliding(false);

        event.setTo(safeOut);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                player.setVelocity(push);
            }
        });
        playBackstageDenyFeedback(player, to);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerTeleportBackstageGuard(PlayerTeleportEvent event) {
        Location to = event.getTo();
        if (to == null) return;
        Player player = event.getPlayer();
        if (isAuthorizedForBackstage(player)) return;

        ButlerStation violated = findViolatedStation(to);
        if (violated == null) return;

        event.setCancelled(true);
        Location cur = player.getLocation();
        Location safeOut = computeSafeOutsideEject(violated, cur);
        Vector push = computeOutwardKnockbackVector(violated, cur, safeOut);
        if (player.isInsideVehicle()) player.leaveVehicle();
        if (player.isGliding()) player.setGliding(false);

        if (findViolatedStation(cur) != null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    player.teleport(safeOut, PlayerTeleportEvent.TeleportCause.PLUGIN);
                    player.setVelocity(push);
                }
            });
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) player.setVelocity(push);
            });
        }
        playBackstageDenyFeedback(player, to);
    }

    // =========================================================================
    // Backstage Protection & Small-Font Bell Holograms
    // =========================================================================

    private boolean isAuthorizedForBackstage(@Nullable Player player) {
        if (player == null) return false;
        return (player.hasPermission(adminPermission) || player.isOp())
                && !backstageTestPlayers.contains(player.getUniqueId());
    }

    private void tickBackstageGuards() {
        if (stations.isEmpty()) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isAuthorizedForBackstage(player)) continue;
            ButlerStation violated = findViolatedStation(player.getLocation());
            if (violated != null) {
                Location cur = player.getLocation();
                Location safeOut = computeSafeOutsideEject(violated, cur);
                Vector push = computeOutwardKnockbackVector(violated, cur, safeOut);
                if (player.isInsideVehicle()) player.leaveVehicle();
                if (player.isGliding()) player.setGliding(false);
                player.teleport(safeOut, PlayerTeleportEvent.TeleportCause.PLUGIN);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) player.setVelocity(push);
                });
                playBackstageDenyFeedback(player, cur);
            }
        }
    }

    private @Nullable ButlerStation findViolatedStation(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        for (ButlerStation st : stations.values()) {
            if (!st.isReady()) continue;
            Location spawn = st.getSpawnLocation();
            if (spawn == null || spawn.getWorld() == null || !spawn.getWorld().equals(loc.getWorld())) continue;

            if (st.getGuardRegion() != null && !st.getGuardRegion().isBlank()
                    && isInOptionalWorldGuardRegion(loc, st.getGuardRegion())) {
                return st;
            }

            if (st.cachedDoorMid == null || st.cachedOutDir == null) {
                recomputeStationGeometry(st);
            }
            if (st.cachedDoorMid == null || st.cachedOutDir == null) continue;

            double minY = Math.min(st.cachedMinDoorY, spawn.getY()) - 1.2;
            double maxY = Math.max(st.cachedMaxDoorY, spawn.getY()) + 2.8;
            if (loc.getY() < minY || loc.getY() > maxY) continue;

            double prog = signedProgress(loc, st.cachedDoorMid, st.cachedOutDir);
            double doorDistSq = horizontalDistSq(loc, st.cachedDoorMid);
            // Stepping into or across the secret 2-block wall door opening
            if (doorDistSq <= 2.35 && prog <= 0.42) {
                return st;
            }

            // Inside the backstage tunnel room behind the door
            double spawnDistSq = horizontalDistSq(loc, spawn);
            if (spawnDistSq <= backstageGuardRadius * backstageGuardRadius && prog <= 0.25) {
                if (spawnDistSq <= 4.0
                        || hasClearBackstageLos(loc, spawn, st)
                        || (st.cachedInsideDoor != null && hasClearBackstageLos(loc, st.cachedInsideDoor, st))) {
                    return st;
                }
            }
        }
        return null;
    }

    private boolean hasClearBackstageLos(Location from, Location to, ButlerStation st) {
        if (from.getWorld() == null || to.getWorld() == null || !from.getWorld().equals(to.getWorld())) return false;
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double horizLen = Math.hypot(dx, dz);
        if (horizLen < 0.35) return true;

        int steps = Math.max(2, (int) Math.ceil(horizLen / 0.45));
        double checkY = Math.min(to.getY(), from.getY()) + 1.0;
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            int bx = (int) Math.floor(from.getX() + dx * t);
            int by = (int) Math.floor(checkY);
            int bz = (int) Math.floor(from.getZ() + dz * t);
            boolean isDoorCoord = false;
            for (BlockCoord bc : st.getDoorBlocks()) {
                if (bc.x() == bx && bc.z() == bz && Math.abs(bc.y() - by) <= 1) {
                    isDoorCoord = true;
                    break;
                }
            }
            if (isDoorCoord) continue;
            Block b = from.getWorld().getBlockAt(bx, by, bz);
            if (!isPassableForNpc(b)) {
                return false;
            }
        }
        return true;
    }

    private Location computeSafeOutsideEject(ButlerStation st, Location playerLoc) {
        Location doorMid = st.cachedDoorMid != null ? st.cachedDoorMid : st.getDoorMidpoint();
        Vector out = st.cachedOutDir != null ? st.cachedOutDir.clone() : new Vector(0, 0, 1);
        if (doorMid == null || doorMid.getWorld() == null) {
            return playerLoc.clone();
        }
        double[] dists = {2.15, 2.45, 1.85};
        for (double d : dists) {
            Location cand = doorMid.clone().add(out.clone().multiply(d));
            cand.setY(doorMid.getY());
            if (isPassableNpcColumn(cand.getBlock())) {
                cand.setYaw(playerLoc.getYaw());
                cand.setPitch(playerLoc.getPitch());
                return cand;
            }
        }
        Location fallback = doorMid.clone().add(out.clone().multiply(2.15));
        fallback.setY(doorMid.getY());
        fallback.setYaw(playerLoc.getYaw());
        fallback.setPitch(playerLoc.getPitch());
        return fallback;
    }

    private Vector computeOutwardKnockbackVector(ButlerStation st, Location fromLoc, Location safeOut) {
        Vector dir = st.cachedOutDir != null ? st.cachedOutDir.clone().setY(0) : safeOut.toVector().subtract(fromLoc.toVector()).setY(0);
        if (dir.lengthSquared() < 0.01) dir = new Vector(0, 0, 1);
        dir.normalize().multiply(guardKnockbackHorizontal);
        dir.setY(guardKnockbackVertical);
        return dir;
    }

    private void playBackstageDenyFeedback(Player player, Location effectLoc) {
        long now = System.currentTimeMillis();
        Long until = guardDenyCooldowns.get(player.getUniqueId());
        if (until != null && now < until) return;
        guardDenyCooldowns.put(player.getUniqueId(), now + 900L);

        World w = player.getWorld();
        Location pt = effectLoc != null ? effectLoc : player.getLocation();
        w.playSound(pt, Sound.ENTITY_IRON_GOLEM_ATTACK, 0.85f, 0.9f);
        w.playSound(pt, Sound.ITEM_SHIELD_BLOCK, 0.9f, 0.8f);
        w.spawnParticle(Particle.LARGE_SMOKE, pt.clone().add(0, 1.0, 0), 10, 0.35, 0.35, 0.35, 0.03);
        try {
            w.spawnParticle(Particle.DUST, pt.clone().add(0, 1.1, 0), 14, 0.35, 0.35, 0.35,
                    new Particle.DustOptions(Color.fromRGB(239, 68, 68), 1.3f));
        } catch (Throwable ignored) {}

        player.showTitle(Title.title(
                ColorUtil.toComponent("&#EF4444&lSTAFF ONLY"),
                ColorUtil.toComponent("&#FCA5A5Backstage service area — guests prohibited"),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1100), Duration.ofMillis(300))
        ));
        DCMessage.sendWarning(player, "Staff Only: &#FDE047That secret passage is restricted to &#FFFFFFCasino Service Staff&#FDE047.");
    }

    private boolean isInOptionalWorldGuardRegion(Location loc, String regionName) {
        try {
            if (Bukkit.getPluginManager().getPlugin("WorldGuard") == null) return false;
            Class<?> wgCls = Class.forName("com.sk89q.worldguard.WorldGuard");
            Object wg = wgCls.getMethod("getInstance").invoke(null);
            Object platform = wg.getClass().getMethod("getPlatform").invoke(wg);
            Object container = platform.getClass().getMethod("getRegionContainer").invoke(platform);
            Object query = container.getClass().getMethod("createQuery").invoke(container);
            Class<?> bukkitAdapterCls = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
            Object weLoc = bukkitAdapterCls.getMethod("adapt", Location.class).invoke(null, loc);
            Object regionSet = query.getClass().getMethod("getApplicableRegions", Class.forName("com.sk89q.worldedit.util.Location")).invoke(query, weLoc);
            @SuppressWarnings("unchecked")
            Iterable<Object> regions = (Iterable<Object>) regionSet;
            for (Object rg : regions) {
                String id = String.valueOf(rg.getClass().getMethod("getId").invoke(rg));
                if (id.equalsIgnoreCase(regionName)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public void refreshBellHolograms() {
        cleanupBellHolograms();
        purgeTaggedHolograms(TAG_BELL_HOLO);
        if (!bellHologramEnabled) return;
        for (ButlerStation st : stations.values()) {
            for (BlockCoord bc : st.getBellLocations()) {
                spawnBellHologram(st, bc);
            }
        }
    }

    private void spawnBellHologram(ButlerStation st, BlockCoord bc) {
        if (!bellHologramEnabled || bc.world() == null) return;
        World w = Bukkit.getWorld(bc.world());
        if (w == null || !w.isChunkLoaded(bc.x() >> 4, bc.z() >> 4)) return;

        String key = bc.key();
        TextDisplay existing = bellHologramsByKey.get(key);
        if (existing != null && existing.isValid() && !existing.isDead()) {
            existing.remove();
        }

        Location savedAnchor = bc.toAnchorLocation();
        if (savedAnchor == null) {
            savedAnchor = new Location(w, bc.x() + 0.5, bc.y(), bc.z() + 0.5);
        }
        Location liveCenter = resolveExactPlacedBellCenter(savedAnchor);
        Location anchor = liveCenter != null ? liveCenter : savedAnchor;
        double baseBlockY = Math.floor(anchor.getY());
        double holoY = Math.max(baseBlockY + bellHologramYOffset, anchor.getY() + 0.65);

        Location loc = new Location(w, anchor.getX(), holoY, anchor.getZ());
        String text = switch (st.getSection()) {
            case VIP -> bellHologramTextVip;
            case CLUB -> bellHologramTextClub;
            case VIP_CLUB -> bellHologramTextVipClub;
            case STANDARD, DANCERS, CLUB_DANCERS -> bellHologramTextStandard;
        };
        TextDisplay td = w.spawn(loc, TextDisplay.class, entity -> {
            entity.text(ColorUtil.toComponent(text));
            entity.setBillboard(Display.Billboard.CENTER);
            entity.setAlignment(TextDisplay.TextAlignment.CENTER);
            entity.setLineWidth(200);
            entity.setShadowed(true);
            entity.setSeeThrough(false);
            entity.setPersistent(false);
            entity.setBackgroundColor(Color.fromARGB(120, 12, 18, 30));
            entity.setViewRange(0.25f);
            entity.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f), new Quaternionf(),
                    new Vector3f(bellHologramScale, bellHologramScale, bellHologramScale), new Quaternionf()));
            entity.addScoreboardTag(TAG_BELL_HOLO);
        });
        bellHologramsByKey.put(key, td);
    }

    private void cleanupBellHolograms() {
        for (TextDisplay td : bellHologramsByKey.values()) {
            try {
                if (td != null && td.isValid()) td.remove();
            } catch (Throwable ignored) {}
        }
        bellHologramsByKey.clear();
    }

    private void purgeTaggedHolograms(String tag) {
        for (World w : Bukkit.getWorlds()) {
            for (TextDisplay td : w.getEntitiesByClass(TextDisplay.class)) {
                if (td.getScoreboardTags().contains(tag)) {
                    td.remove();
                }
            }
        }
    }

    // =========================================================================
    // Admin Setup & Diagnostic Command (/casinobutler, /butler)
    // =========================================================================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission(adminPermission) && !sender.isOp()) {
            DCMessage.sendError(sender, "You do not have permission to use this command.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "setspawn" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Run this command in-game inside a backstage tunnel.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/casinobutler setspawn <stationId> [standard|vip|club|vipclub|dancers|clubdancers]");
                    return true;
                }
                String stId = args[1].toLowerCase(Locale.ROOT);
                Section sec = args.length >= 3
                        ? Section.fromString(args[2])
                        : ((vipService != null && vipService.isInVipZone(p.getLocation())) ? Section.VIP : Section.STANDARD);
                ButlerStation st = stations.computeIfAbsent(stId, id -> new ButlerStation(id, sec));
                if (args.length >= 3) st.setSection(sec);
                st.setSpawnLocation(p.getLocation().clone());
                saveStationsToConfig();
                DCMessage.sendGeneral(p, "Saved backstage spawn for &#FFFFFF" + stId + " &#0CBF93("
                        + st.getSection().displayName() + ") at your current location.");
            }
            case "setdoor" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Look at a 2-block wall door in-game.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/casinobutler setdoor <stationId>");
                    return true;
                }
                String stId = args[1].toLowerCase(Locale.ROOT);
                ButlerStation st = stations.computeIfAbsent(stId, id -> new ButlerStation(id, Section.STANDARD));
                Block target = p.getTargetBlockExact(8);
                if (target == null || target.getType().isAir()) {
                    DCMessage.sendError(p, "Look directly at the secret wall block (within 8 blocks) to set the 2-block door.");
                    return true;
                }
                Block lower = target;
                Block upper = target.getRelative(BlockFace.UP);
                if (upper.getType().isAir() && !target.getRelative(BlockFace.DOWN).getType().isAir()) {
                    lower = target.getRelative(BlockFace.DOWN);
                    upper = target;
                }
                st.getDoorBlocks().clear();
                st.getDoorBlocks().add(new BlockCoord(lower.getWorld().getName(), lower.getX(), lower.getY(), lower.getZ(), lower.getBlockData().getAsString()));
                st.getDoorBlocks().add(new BlockCoord(upper.getWorld().getName(), upper.getX(), upper.getY(), upper.getZ(), upper.getBlockData().getAsString()));
                savedClosedDoors.remove(st.getId());
                saveStationsToConfig();
                DCMessage.sendGeneral(p, "Set 2-block secret door for &#FFFFFF" + stId + " &#0CBF93("
                        + lower.getX() + ", " + lower.getY() + "-" + upper.getY() + ", " + lower.getZ() + ").");
            }
            case "setbell" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Run in-game.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/casinobutler setbell <stationId>");
                    return true;
                }
                String stId = args[1].toLowerCase(Locale.ROOT);
                ButlerStation stCheck = stations.get(stId);
                if (stCheck == null) {
                    DCMessage.sendError(p, "Station &#FFFFFF" + stId + " &#FCA5A5does not exist yet. Run /casinobutler setspawn " + stId + " first.");
                    return true;
                }
                if (stCheck.getSection().isDancerDoor()) {
                    DCMessage.sendWarning(p, "Dancer backstage doors power automatic stage shifts & duets — bind service bells only to standard, vip, club, or vipclub stations.");
                    return true;
                }
                ResolvedFurniture lookedAt = resolveMyFurnitureInteraction(p, p.getTargetBlockExact(8), null);
                if (lookedAt != null && isTargetBellId(lookedAt.id())) {
                    bindBellToStation(p, stId, lookedAt.location());
                } else {
                    pendingBellBind.put(p.getUniqueId(), stId);
                    DCMessage.sendInfo(p, "Right-click a placed &#FFFFFF" + bellFurnitureId + " &#BAE6FDbell now to bind it to &#FFFFFF" + stId
                            + " &#BAE6FD(multiple bells can be added sequentially).");
                }
            }
            case "clearbells" -> {
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/casinobutler clearbells <stationId>");
                    return true;
                }
                String stId = args[1].toLowerCase(Locale.ROOT);
                ButlerStation st = stations.get(stId);
                if (st == null) {
                    DCMessage.sendError(sender, "Station &#FFFFFF" + stId + " &#FCA5A5not found.");
                    return true;
                }
                int prevCount = st.getBellLocations().size();
                st.getBellLocations().clear();
                saveStationsToConfig();
                refreshBellHolograms();
                DCMessage.sendGeneral(sender, "Cleared &#FFFFFF" + prevCount + " &#0CBF93bound bell(s) from &#FFFFFF" + stId + "&#0CBF93.");
            }
            case "menu", "preview" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Run in-game.");
                    return true;
                }
                Section sec = args.length >= 2 ? Section.fromString(args[1]) : Section.STANDARD;
                if (sec == Section.DANCERS) sec = Section.CLUB;
                CasinoButlerGUI.openPreview(this, p, sec, 0);
            }
            case "test" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Run in-game.");
                    return true;
                }
                UUID uid = p.getUniqueId();
                if (backstageTestPlayers.remove(uid)) {
                    DCMessage.sendGeneral(p, "Backstage guard test mode &#FFFFFFDISABLED &#0CBF93— admin bypass restored.");
                } else {
                    backstageTestPlayers.add(uid);
                    DCMessage.sendWarning(p, "Backstage guard test mode &#FFFFFFENABLED &#FDE047— walking toward a secret door will knock you back!");
                }
            }
            case "list" -> {
                if (stations.isEmpty()) {
                    DCMessage.sendInfo(sender, "No Casino Butler backstage stations configured yet.");
                    return true;
                }
                DCMessage.sendInfo(sender, "Configured Casino Butler Stations (&f" + stations.size() + "&#BAE6FD):");
                for (ButlerStation st : stations.values()) {
                    long activeCount = activeSessions.values().stream()
                            .filter(s -> s.stationId.equals(st.getId())).count();
                    String busy = activeCount > 0 ? " &#FACC15[" + activeCount + " ACTIVE]" : " &#34D399[IDLE]";
                    DCMessage.sendHelp(sender, "&8• &#FFFFFF" + st.getId() + " &8(" + st.getSection().hexColor() + st.getSection().name()
                            + "&8) Spawn=" + (st.getSpawnLocation() != null ? "Yes" : "No")
                            + " DoorBlocks=" + st.getDoorBlocks().size()
                            + " Bells=" + st.getBellLocations().size() + busy);
                }
            }
            case "remove", "delete" -> {
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/casinobutler remove <stationId>");
                    return true;
                }
                String stId = args[1].toLowerCase(Locale.ROOT);
                ButlerStation removed = stations.remove(stId);
                if (removed == null) {
                    DCMessage.sendError(sender, "Station &#FFFFFF" + stId + " &#FCA5A5not found.");
                    return true;
                }
                for (ButlerSession active : new ArrayList<>(activeSessions.values())) {
                    if (active.stationId.equals(stId)) {
                        cleanupSessionImmediate(active);
                    }
                }
                doorHoldersByStation.remove(stId);
                closeDoorBlocks(removed);
                saveStationsToConfig();
                refreshBellHolograms();
                DCMessage.sendGeneral(sender, "Removed Casino Butler station &#FFFFFF" + stId + "&#0CBF93.");
            }
            case "setpole", "scanpoles", "delpole", "removepole", "poles", "dancers",
                 "shift", "rotatedancer", "rotatedancers", "duet" -> {
                if (dancerService == null) {
                    DCMessage.sendError(sender, "Stage Performer service is not initialized yet.");
                    return true;
                }
                return dancerService.handlePoleSubcommand(sender, sub, args);
            }
            case "dancefloor", "floor", "disco" -> {
                var df = plugin.getRandomScriptsManager() != null ? plugin.getRandomScriptsManager().getCasinoDanceFloorService() : null;
                if (df == null) {
                    DCMessage.sendError(sender, "Dance Floor service is not initialized yet.");
                    return true;
                }
                return df.handleSubcommand(sender, args, 1);
            }
            case "catwalk", "supperclub", "clubdancers" -> {
                var cw = plugin.getRandomScriptsManager() != null ? plugin.getRandomScriptsManager().getCasinoCatwalkService() : null;
                if (cw == null) {
                    DCMessage.sendError(sender, "Catwalk Supperclub Dancers service is not initialized yet.");
                    return true;
                }
                return cw.handleSubcommand(sender, args, 1);
            }
            case "wand", "staffwand" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Run this command in-game to receive the Casino Butler Wand.");
                    return true;
                }
                if (staffService == null) {
                    DCMessage.sendError(sender, "Casino Staff service is not initialized yet.");
                    return true;
                }
                CasinoStaffService.StaffCategory mode = args.length >= 2
                        ? CasinoStaffService.StaffCategory.fromString(args[1])
                        : CasinoStaffService.StaffCategory.TABLE;
                staffService.giveWand(p, mode);
            }
            case "reload" -> {
                loadConfig();
                if (staffService != null) {
                    staffService.loadConfig();
                }
                if (dancerService != null) {
                    dancerService.loadConfig();
                }
                registerCitizensHookIfPresent();
                int poleCount = dancerService != null ? dancerService.getPoleStations().size() : 0;
                DCMessage.sendGeneral(sender, "Reloaded Casino & Club configs (&f" + stations.size() + " &#0CBF93stations, &f"
                        + poleCount + " &#0CBF93stage poles, &f" + itemsById.size() + " &#0CBF93items).");
            }
            default -> sendHelp(sender);
        }
        return true;
    }

    private void bindBellToStation(Player player, String stationId, Location bellLoc) {
        ButlerStation st = stations.get(stationId.toLowerCase(Locale.ROOT));
        if (st == null) return;
        Location exact = resolveExactPlacedBellCenter(bellLoc);
        Location snap = exact != null ? exact : bellLoc;
        BlockCoord bc = new BlockCoord(
                snap.getWorld().getName(),
                snap.getBlockX(),
                snap.getBlockY(),
                snap.getBlockZ(),
                "",
                snap.getX(),
                snap.getY(),
                snap.getZ()
        );
        boolean replaced = false;
        List<BlockCoord> bells = st.getBellLocations();
        for (int i = 0; i < bells.size(); i++) {
            if (bells.get(i).key().equals(bc.key())) {
                bells.set(i, bc);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            bells.add(bc);
        }
        saveStationsToConfig();
        spawnBellHologram(st, bc);
        ringBellSoundAndParticles(snap);
        DCMessage.sendGeneral(player, "Bound service bell (&f" + bc.x() + ", " + bc.y() + ", " + bc.z()
                + "&#0CBF93) to Butler station &#FFFFFF" + st.getId() + " &#0CBF93(" + st.getSection().displayName()
                + " &8| &#FFFFFF" + st.getBellLocations().size() + " bell(s) assigned&#0CBF93).");
    }

    private void sendHelp(CommandSender sender) {
        DCMessage.sendHelp(sender, "Casino & Club Service Commands:");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler setspawn <id> [standard|vip|club|vipclub|dancers|clubdancers] &#CBD5E1- Set hidden tunnel spawn");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler setdoor <id> &#CBD5E1- Set 2-block secret wall door you look at");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler setbell <id> &#CBD5E1- Add/bind a table bell to station (repeatable)");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler clearbells <id> &#CBD5E1- Clear bound bells from station");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler menu [standard|vip|club|vipclub] &#CBD5E1- Preview service menu");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler test &#CBD5E1- Toggle backstage knockback test mode");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler scanpoles [radius] &#CBD5E1- Auto-detect & populate all club stage poles");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler setpole <id> [club|vipclub] [name] &#CBD5E1- Bind/configure one stage pole");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler shift [poleId] | duet &#CBD5E1- Rotate dancer through Dancers Door or cue synced duet");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler poles | delpole <id> &#CBD5E1- Inspect or remove pole performers");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler dancefloor <rebuild|mode|rush|status> &#CBD5E1- Control LED Dance Floor");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler catwalk <status|train|next|pause|resume|reload> &#CBD5E1- Control Supperclub Catwalk");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler wand [table|vip|standing|barman|bouncer|dj] &#CBD5E1- Get the Casino Staff converter wand");
        DCMessage.sendHelp(sender, "&#FFFFFF/casinobutler list | remove <id> | reload &#CBD5E1- Manage stations & config");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission(adminPermission) && !sender.isOp()) return Collections.emptyList();
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            return List.of("wand", "setspawn", "setdoor", "setbell", "clearbells", "menu", "test",
                            "scanpoles", "setpole", "shift", "duet", "delpole", "poles", "dancefloor", "catwalk", "list", "remove", "reload").stream()
                    .filter(s -> s.startsWith(p)).toList();
        }
        if (args.length >= 2 && (args[0].equalsIgnoreCase("dancefloor") || args[0].equalsIgnoreCase("floor") || args[0].equalsIgnoreCase("disco"))) {
            var df = plugin.getRandomScriptsManager() != null ? plugin.getRandomScriptsManager().getCasinoDanceFloorService() : null;
            if (df != null) return df.completeSubcommand(args, 1);
        }
        if (args.length >= 2 && (args[0].equalsIgnoreCase("catwalk") || args[0].equalsIgnoreCase("supperclub") || args[0].equalsIgnoreCase("clubdancers"))) {
            var cw = plugin.getRandomScriptsManager() != null ? plugin.getRandomScriptsManager().getCasinoCatwalkService() : null;
            if (cw != null) return cw.completeSubcommand(args, 1);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String p = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("wand") || sub.equals("staffwand")) {
                return List.of("table", "vip", "standing", "barman", "bouncer", "dj").stream().filter(s -> s.startsWith(p)).toList();
            }
            if (sub.equals("menu") || sub.equals("preview")) {
                return List.of("standard", "vip", "club", "vipclub").stream().filter(s -> s.startsWith(p)).toList();
            }
            if (List.of("delpole", "removepole", "setpole", "shift", "rotatedancer").contains(sub) && dancerService != null) {
                return dancerService.getPoleIds().stream().filter(s -> s.startsWith(p)).toList();
            }
            if (List.of("setdoor", "setbell", "clearbells", "remove", "delete", "setspawn").contains(sub)) {
                return stations.keySet().stream().filter(s -> s.startsWith(p)).toList();
            }
        }
        if (args.length == 3) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String p = args[2].toLowerCase(Locale.ROOT);
            if (sub.equals("setspawn")) {
                return List.of("standard", "vip", "club", "vipclub", "dancers", "clubdancers").stream().filter(s -> s.startsWith(p)).toList();
            }
            if (sub.equals("setpole")) {
                return List.of("club", "vipclub").stream().filter(s -> s.startsWith(p)).toList();
            }
        }
        return Collections.emptyList();
    }

    // =========================================================================
    // Getters & Helpers
    // =========================================================================

    public void setDancerService(@Nullable CasinoDancerService dancerService) {
        this.dancerService = dancerService;
    }

    public Collection<StaffPersona> getCasinoRoster() {
        return Collections.unmodifiableCollection(casinoRoster.values());
    }

    public Collection<StaffPersona> getClubRoster() {
        return Collections.unmodifiableCollection(clubRoster.values());
    }

    public @Nullable StaffPersona getStaffPersona(@Nullable String id, boolean club) {
        if (id == null || id.isBlank()) return null;
        Map<String, StaffPersona> map = club ? clubRoster : casinoRoster;
        return map.get(id.toLowerCase(Locale.ROOT));
    }

    public StaffPersona resolveEffectiveStaff(@Nullable Player player, boolean club) {
        Map<String, StaffPersona> map = club ? clubRoster : casinoRoster;
        if (player != null && vipService != null) {
            var prefs = vipService.getPrefs(player.getUniqueId());
            String chosen = club ? prefs.clubStaffId() : prefs.butlerStaffId();
            if (chosen != null && !chosen.isBlank()) {
                StaffPersona found = map.get(chosen.toLowerCase(Locale.ROOT));
                if (found != null) return found;
            }
        }
        String fallbackKey = club ? "velvet" : "toshio";
        StaffPersona def = map.get(fallbackKey);
        return def != null ? def : firstRoster(map);
    }

    public static List<CategoryType> getCategoriesForSection(@Nullable Section section) {
        if (section != null && section.isClub()) {
            return List.of(CategoryType.COCKTAILS, CategoryType.CHAMPAGNE, CategoryType.CUISINE, CategoryType.SHOTS);
        }
        return List.of(CategoryType.COCKTAILS, CategoryType.CHAMPAGNE, CategoryType.CUISINE, CategoryType.CHIPS);
    }

    public List<MenuItemSpec> getItemsForCategory(CategoryType cat, Section section) {
        List<MenuItemSpec> all = catalog.getOrDefault(cat, Collections.emptyList());
        if (section != null && section.isVip()) return all;
        return all.stream().filter(i -> !i.vipOnly()).toList();
    }

    public String resolveHonorificWord(Player player) {
        if (vipService == null || player == null) return "Guest";
        Honorific h = vipService.getPrefs(player.getUniqueId()).honorific();
        return h != null ? h.displayTitle() : "Sir";
    }

    public String resolveClubNicknameWord(Player player) {
        if (vipService == null || player == null) return "Gorgeous";
        CasinoVipService.ClubNickname n = vipService.getPrefs(player.getUniqueId()).clubNickname();
        return n != null ? n.displayTitle() : "Babe";
    }

    public @Nullable ButlerStation getStation(String id) {
        return id != null ? stations.get(id.toLowerCase(Locale.ROOT)) : null;
    }

    public record DancerDoorSpec(
            String stationId,
            Location spawnLoc,
            Location insideDoor,
            Location doorMidpoint,
            Location outsideDoor,
            Vector outDir
    ) {}

    public List<DancerDoorSpec> getDancerDoorSpecs() {
        return collectDoorSpecs(Section::isDancerDoor);
    }

    public List<DancerDoorSpec> getClubDancerDoorSpecs() {
        return collectDoorSpecs(Section::isClubDancerDoor);
    }

    private List<DancerDoorSpec> collectDoorSpecs(java.util.function.Predicate<Section> filter) {
        List<DancerDoorSpec> list = new ArrayList<>();
        for (ButlerStation st : stations.values()) {
            if (!st.isReady() || !filter.test(st.getSection())) continue;
            recomputeStationGeometry(st);
            if (st.cachedDoorMid == null || st.cachedOutDir == null
                    || st.cachedInsideDoor == null || st.cachedOutsideDoor == null) {
                continue;
            }
            list.add(new DancerDoorSpec(
                    st.getId(),
                    st.getSpawnLocation().clone(),
                    st.cachedInsideDoor.clone(),
                    st.cachedDoorMid.clone(),
                    st.cachedOutsideDoor.clone(),
                    st.cachedOutDir.clone()
            ));
        }
        return list;
    }

    public void acquireDancerDoorOpen(@Nullable String stationId, @Nullable String holderId) {
        if (stationId == null || holderId == null) return;
        ButlerStation st = stations.get(stationId.toLowerCase(Locale.ROOT));
        if (st != null) acquireDoorOpen(st, holderId);
    }

    public void releaseDancerDoorOpen(@Nullable String stationId, @Nullable String holderId) {
        if (stationId == null || holderId == null) return;
        ButlerStation st = stations.get(stationId.toLowerCase(Locale.ROOT));
        if (st != null) releaseDoorOpen(st, holderId);
    }

    private static String getHonorTitlePrefix(Section sec) {
        if (sec == null) return "Casino Butler";
        return switch (sec) {
            case VIP -> "VIP Butler";
            case CLUB, DANCERS, CLUB_DANCERS -> "Club Girl";
            case VIP_CLUB -> "VIP Club Girl";
            case STANDARD -> "Casino Butler";
        };
    }

    private void sendPoliteActionBar(Player player, Section section, String text) {
        String col = section != null ? section.hexColor() : "&#0CBF93";
        player.sendActionBar(ColorUtil.toComponent(col + text));
    }

    private static String bellBlockKey(Location loc) {
        return (loc.getWorld() != null ? loc.getWorld().getName().toLowerCase(Locale.ROOT) : "world")
                + ":" + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }

    private static double sameWorldDistSq(@Nullable Location a, @Nullable Location b) {
        if (a == null || b == null || a.getWorld() == null || !a.getWorld().equals(b.getWorld())) {
            return Double.MAX_VALUE;
        }
        return a.distanceSquared(b);
    }

    private static void faceLocation(Entity entity, Location lookAt) {
        if (entity == null || lookAt == null) return;
        Location cur = entity.getLocation();
        Vector dir = lookAt.toVector().subtract(cur.toVector());
        if (dir.lengthSquared() < 0.0001) return;
        cur.setDirection(dir);
        entity.setRotation(cur.getYaw(), 0.0f);
    }

    private static Color parseHexColor(String hex) {
        if (hex == null || !hex.startsWith("#") || hex.length() != 7) return Color.fromRGB(250, 204, 21);
        try {
            return Color.fromRGB(Integer.parseInt(hex.substring(1), 16));
        } catch (NumberFormatException e) {
            return Color.fromRGB(250, 204, 21);
        }
    }

    private static @Nullable EffectSpec parseEffectSpec(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] parts = raw.split(":");
        try {
            PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(parts[0].trim().toLowerCase(Locale.ROOT)));
            if (type == null) type = PotionEffectType.getByName(parts[0].trim().toUpperCase(Locale.ROOT));
            if (type == null) return null;
            int sec = parts.length >= 2 ? Integer.parseInt(parts[1].trim()) : 120;
            int amp = parts.length >= 3 ? Integer.parseInt(parts[2].trim()) : 0;
            return new EffectSpec(type, Math.max(5, sec), Math.max(0, Math.min(4, amp)));
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String formatEffectName(PotionEffectType type) {
        if (type == null) return "Buff";
        String raw = type.getKey().getKey().replace('_', ' ');
        String[] words = raw.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    public static String romanNumeral(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(n);
        };
    }

    public static String formatMoney(double val) {
        return String.format(Locale.US, "%,.0f", Math.max(0.0, val));
    }

    private static int toInt(Object o, int def) {
        if (o instanceof Number num) return num.intValue();
        try {
            return o != null ? Integer.parseInt(String.valueOf(o)) : def;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static double toDouble(Object o, double def) {
        if (o instanceof Number num) return num.doubleValue();
        try {
            return o != null ? Double.parseDouble(String.valueOf(o)) : def;
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
