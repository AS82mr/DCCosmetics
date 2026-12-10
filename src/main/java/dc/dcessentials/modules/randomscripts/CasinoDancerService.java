package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.database.DatabaseManager;
import dc.dcessentials.core.database.DatabaseManager.DancerPoleTipRecord;
import dc.dcessentials.core.database.DatabaseManager.DancerTipRecord;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.core.util.PluginPaths;
import dc.dcessentials.modules.randomscripts.CasinoButlerService.DancerDoorSpec;
import dc.dcessentials.modules.randomscripts.CasinoVipService.ClubAura;
import dc.dcessentials.modules.randomscripts.CasinoVipService.ClubNickname;
import dc.dcessentials.modules.randomscripts.gui.CasinoDancerGUI;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCLeftClickEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.util.PlayerAnimation;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.FireworkEffect;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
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
 * Interactive Nightclub & VIP Stage Pole Dancer engine ({@code Events/casino_dancers.yml}).
 * Anchors smooth 20Hz choreographed Citizens performers onto MyFurniture {@code nightclub_pole}
 * installations (default {@code Y:139..143}), tracks nearby guests with contextual flirty lines,
 * reacts instantly to dropped Casino Chips by dashing, crouching, and picking them up, awards
 * creative Luck / Keep-Sake / Bar Discount / Spotlight Finale perks, and persists Patron totals
 * inside {@code dce_casino_dancer_tips}.
 */
public class CasinoDancerService implements Listener {

    public enum DancerStyle {
        CLUB("Nightlife Stage", "&#EC4899", false),
        VIP_CLUB("VIP Velvet Stage", "&#F43F5E", true);

        private final String displayName;
        private final String hexColor;
        private final boolean vipOnly;

        DancerStyle(String displayName, String hexColor, boolean vipOnly) {
            this.displayName = displayName;
            this.hexColor = hexColor;
            this.vipOnly = vipOnly;
        }

        public String displayName() { return displayName; }
        public String hexColor() { return hexColor; }
        public boolean isVipOnly() { return vipOnly; }

        public static DancerStyle fromString(@Nullable String raw) {
            if (raw == null) return CLUB;
            String n = raw.trim().toUpperCase(Locale.ROOT).replace("-", "_");
            if (n.equals("VIP") || n.equals("VIPCLUB") || n.equals("VIP_CLUB")) {
                return VIP_CLUB;
            }
            return CLUB;
        }
    }

    public enum ChoreoState {
        FLOOR_PROWL,
        POLE_CLIMB_SPIRAL,
        APEX_SUSPEND_FLIRT,
        HELIX_DROP,
        TEASE_WINK,
        DUET_POLE_SYNC,
        CHIP_DASH,
        CHIP_CROUCH_PICKUP,
        TIP_CELEBRATION,
        ENCORE_SHOW,
        DOOR_EXITING_STAGE,
        DOOR_ENTERING_BACKSTAGE,
        DOOR_EXITING_BACKSTAGE,
        DOOR_WALKING_TO_POLE
    }

    public enum EncoreMove {
        SLOW_TEASE("slow_tease", "Velvet Slow Tease", 500.0, "Close stage-edge glide, eye contact & playful wink.", 6000L),
        REVERSE_HELIX("reverse_helix", "Reverse Helix Climb", 1000.0, "Soaring high-speed reverse spiral straight to the spotlight.", 6500L),
        APEX_KISS_DROP("apex_kiss_drop", "Apex Kiss Drop", 2500.0, "Corkscrew launch to the crown, blown kiss & silky drop.", 7500L),
        CHAMPAGNE_HALO("champagne_halo", "Champagne Halo Spin", 4000.0, "Wide high-altitude halo orbit raining champagne gold sparks.", 8500L),
        TWIN_STAGE_DUET("twin_stage_duet", "Twin Spotlight Duet", 6500.0, "Two dancers sync mirrored pole choreography side-by-side!", 11500L),
        TRIO_FINALE("trio_finale", "Grand Stage Finale", 12500.0, "Synchronizes every stage performer for a 12s pyro show!", 12000L);

        private final String id;
        private final String title;
        private final double chipCost;
        private final String description;
        private final long durationMs;

        EncoreMove(String id, String title, double chipCost, String description, long durationMs) {
            this.id = id;
            this.title = title;
            this.chipCost = chipCost;
            this.description = description;
            this.durationMs = durationMs;
        }

        public String id() { return id; }
        public String title() { return title; }
        public double chipCost() { return chipCost; }
        public String description() { return description; }
        public long durationMs() { return durationMs; }
    }

    public static class PoleStation {
        private final String id;
        private DancerStyle style;
        private String displayName;
        private String worldName;
        private double poleX;
        private double floorY;
        private double topY;
        private double poleZ;
        private double orbitRadius;
        private int copySkinNpcId;
        private String skinName;
        private String skinValue;
        private String skinSignature;

        public PoleStation(String id, DancerStyle style, String displayName, String worldName,
                           double poleX, double floorY, double topY, double poleZ, double orbitRadius,
                           int copySkinNpcId, String skinName, String skinValue, String skinSignature) {
            this.id = id;
            this.style = style != null ? style : DancerStyle.CLUB;
            this.displayName = displayName;
            this.worldName = worldName;
            this.poleX = poleX;
            this.floorY = floorY;
            this.topY = Math.max(floorY + 1.5, topY);
            this.poleZ = poleZ;
            this.orbitRadius = Math.max(0.38, Math.min(1.1, orbitRadius));
            this.copySkinNpcId = copySkinNpcId;
            this.skinName = skinName != null ? skinName : "";
            this.skinValue = skinValue != null ? skinValue : "";
            this.skinSignature = skinSignature != null ? skinSignature : "";
        }

        public String getId() { return id; }
        public DancerStyle getStyle() { return style; }
        public String getDisplayName() { return displayName; }
        public String getWorldName() { return worldName; }
        public double getPoleX() { return poleX; }
        public double getFloorY() { return floorY; }
        public double getTopY() { return topY; }
        public double getPoleZ() { return poleZ; }
        public double getOrbitRadius() { return orbitRadius; }

        public double getMaxClimbFootY() {
            return Math.max(floorY + 0.5, topY - 1.72);
        }

        public @Nullable Location getBaseLocation() {
            World w = worldName != null ? Bukkit.getWorld(worldName) : null;
            return w != null ? new Location(w, poleX, floorY, poleZ) : null;
        }
    }

    public static class ActiveDancer {
        private final PoleStation station;
        private NPC npc;
        private TextDisplay overheadHolo;
        private ChoreoState state = ChoreoState.FLOOR_PROWL;
        private ChoreoState lastMajorMove = ChoreoState.HELIX_DROP;

        private String activePersonaId;
        private String activeDisplayName;
        private String activeSkinName;
        private String activeSkinValue;
        private String activeSkinSignature;
        private boolean duetGuestPartner = false;
        private boolean floorPhysicsMode = false;

        private double angleRad = 0.0;
        private int orbitDir = 1;
        private double currentX;
        private double currentY;
        private double currentZ;
        private float smoothYaw = 0f;
        private float smoothPitch = 0f;
        private boolean crouching = false;

        private long stateEnteredAtMs;
        private long stateDurationMs = 5000L;
        private long animTick = 0L;
        private double startY;
        private double targetY;

        private UUID focusPlayerUuid;
        private UUID targetChipEntityUuid;
        private Location targetChipLoc;
        private UUID tipperPlayerUuid;
        private int crouchPhaseTicks = 0;
        private boolean chipPickedUpInCrouch = false;
        private EncoreMove activeEncoreMove;
        private long encoreLockUntilMs = 0L;
        private String syncPartnerKey = null;
        private int dualEncoreSlot = -1; // -1 = solo, 0 = host primary, 1 = co-star secondary on same pole
        private @Nullable EncoreMove pendingGuestEncoreMove = null;
        private boolean holdingDoorOpen = false;
        private String doorStationId = null;
        private String doorHolderKey = null;
        private Location doorInsideSpot = null;
        private Location doorMidpoint = null;
        private Location doorOutsideSpot = null;
        private Location doorSpawnSpot = null;
        private Vector doorOutDir = null;
        private long lastNavProgressAtMs = 0L;
        private Location lastNavProgressLoc = null;
        private PerformerPersona pendingReplacement = null;
        private long lastSkinVerifyAtMs = 0L;
        private long shiftStartedAtMs;
        private long lastEngagedAtMs = 0L;

        private String tempOverheadText;
        private long tempOverheadUntilMs = 0L;

        ActiveDancer(PoleStation station) {
            this.station = station;
            this.activePersonaId = normalizeStatsKey(station.getDisplayName(), station.getId());
            this.activeDisplayName = station.getDisplayName();
            this.activeSkinName = station.skinName;
            this.activeSkinValue = station.skinValue;
            this.activeSkinSignature = station.skinSignature;
            this.currentX = station.getPoleX() + station.getOrbitRadius();
            this.currentY = station.getFloorY();
            this.currentZ = station.getPoleZ();
            this.startY = this.currentY;
            this.targetY = this.currentY;
            long now = System.currentTimeMillis();
            this.stateEnteredAtMs = now;
            this.shiftStartedAtMs = now;
            this.lastEngagedAtMs = now;
        }

        public PoleStation getStation() { return station; }
        public ChoreoState getState() { return state; }
        public String getActiveDisplayName() { return activeDisplayName != null ? activeDisplayName : station.getDisplayName(); }
        public String getDancerStatsKey() { return activePersonaId != null && !activePersonaId.isBlank() ? activePersonaId : station.getId(); }
        public boolean isDuetGuestPartner() { return duetGuestPartner; }
        public @Nullable EncoreMove getActiveEncoreMove() { return activeEncoreMove; }
        public long getEncoreRemainingSeconds() {
            long now = System.currentTimeMillis();
            if (state == ChoreoState.ENCORE_SHOW) {
                return Math.max(1L, ((stateEnteredAtMs + stateDurationMs) - now + 999L) / 1000L);
            }
            if (now < encoreLockUntilMs) {
                return Math.max(1L, (encoreLockUntilMs - now + 999L) / 1000L);
            }
            return 0L;
        }
    }

    public record DancerEarningsSummary(
            String dancerId,
            String displayName,
            String styleHex,
            double totalEarned,
            int tipCount,
            String topPatronName,
            double topPatronAmount
    ) {}

    public record PatronBuffState(double discountPct, long expiresAtMs) {
        public boolean isActive() { return discountPct > 0.0 && System.currentTimeMillis() < expiresAtMs; }
        public long remainingSeconds() { return Math.max(0L, (expiresAtMs - System.currentTimeMillis()) / 1000L); }
    }

    public record ChipStackEntry(int slotIndex, ItemStack stack, double unitValue, int amount, double totalValue) {}

    private static final String TAG_DANCER_HOLO = "dce_dancer_npc_holo";
    private static final String HIDE_NAMETAG_TEAM = "dce_dancer_hide";

    // Default verified Mojang-signed dancer-only skins (7 unique female skins, zero Casino Butlers)
    private static final String SKIN_SCARLET_VAL =
            "ewogICJ0aW1lc3RhbXAiIDogMTc5NTczOTQ2NzM5MCwKICAicHJvZmlsZUlkIiA6ICI2YmU4ODdiZmRmZTk0OWQ0OGViZTcyYzA3OWM3ZGEyMyIsCiAgInByb2ZpbGVOYW1lIiA6ICJGcmFuY3l2b2wiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvN2E0ZGU4ODY4NWU1NmJmYzQ2MzljYjRjYmQ4OWMzNWYwNjZkN2ViYzEwMGNkZTY3NDU0ODBiNjE0NTU5NmU5NiIKICAgIH0KICB9Cn0=";
    private static final String SKIN_SCARLET_SIG =
            "X7WoGyQNMob84Fea80I5KLE0+h5PZoTWOlzWR+YWvqju0Oiw/yeYSFtNVvAP1Cm/sagfjnOWM4KVaGmski9Ji1fZ8LCphkgqNgXlOlPau9kd93tOXHTSBJat1JSHyh6teL8xXn61S95BeQqg4OrQa2Ma5ZEnTdYtvGma50NAbUCZAFdrLRcGkRpcrDtb7TImEIYqxaXkRcoA4McM+1V/1B0MTTz2Ju6b+Pv87gKOHdq/6UgKXPL0+0bO19YdE5n5vkDJZIg93RnvBwFiOxF9uCQhlVLtU6DQwDds+q/aAhebSK0epL9kgHfKo3zbGyZI/5GkQ4kWuuA8jb0Rn7mmXiI4yt/C/sQHEH0caBXTu2iY+j4pJvDCgQDFG9xjwYNZVvqZFnVXKeruw4mj9zHcdE5wfeDo6Khv/TqCCGGjt4FT7nWWC7jqhORKiIS2jBNRVuNqCpY2TQuVp7yfSAMzzOlpgn6sPJ0E+8Z2GYWQGJhiBEQ57Gb8lQFoNN0zWGHN0fJ229VUZWpfOzea1uhgyayQQ+YuPLIJsIrTSWhR+zbAM6bO+BkOgf0SqdxKtjpH4NsAS9q9YGtF03VzsV6u8aAjoDm7yxW88zPPeCbbi+iuBAQn2iRYKtBwRUyI6pOcM4wNoKXkV0fOkKGPSl+QbA6eH+4idrN11aPIXagd8mw=";

    private static final String SKIN_VELVET_VAL =
            "ewogICJ0aW1lc3RhbXAiIDogMTc5NTczNjI3NTQwNywKICAicHJvZmlsZUlkIiA6ICJlYjM0ODc2ODEyZDU0YjVhOGJkZmEwY2U0YWQwNDNkMyIsCiAgInByb2ZpbGVOYW1lIiA6ICJSYXJlczUwMDAiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMTk4ZGMyYjJkYzEzOTFhYTk0ZTU3ZTU5MWEwYWY4YTA4NWUwYWU0ZjU1M2NhYTMwMmZjYzI1ZWM0MzhmOWM4IiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=";
    private static final String SKIN_VELVET_SIG =
            "SsGxC1/Fxa/EqeFJ6L6QFjDZOtNPcYeWKqC+psgbbbRTUVY7KFwiwG+Ti1nPxDn9vhffl3yLIxJsEYDJ+VlpcfjUTLh2tVUsKwNKWzWN5nCua+mONpQVbEWz3af4tEYxo23VzbXmlWLmS7hur53CxO5gVCbufVdKwVrukZUp3NrHOOTMbIo0rqjS30qjRSFSrkwdn9xlsDb2BORwuijsVV1GkYXkErAIyNczAaKYruBCKbo69aL8xBIZCV25W7SR20z1qgU/UM7EYLXP5c+Rv6jOP+mKzuY93ez5r2QBt4wpWNoczVE8KKoLqfpNqMbhTBp83ZWAfuwwEFB/TioGZI5Dz+9LlOAZc2nbjsQ88ZU4AwxStbf/i6RLDJyXRhYH5Myoxfzgwk3LgpsfQ+FF145FBMOEzfqug6TlkALB0wHOdKNdhw30PlLOE3Vfz9i6lunK4KyZfMl+uW4b+bL1on4oUdIRPbgizrZTexVjdZByMGTIiDJmAWgDkjnBVQ6AJLHbkVZoEjzOpbVhm+O1Vv0nwLRmrgbAGwfHyGlvHDXV3MCyW9bTLfDmAkrBox+KNFNN6AhVl8JukzzHPAevpt558rm8pBqCMqPupFvwjiBDQr3tf2ZEfL8DRW5g37wtbIDSaU3A5JAXyKMVVLWPxJBtwQnuSZ0gy4AWbxaZb+8=";

    private static final String SKIN_RUBY_VAL =
            "ewogICJ0aW1lc3RhbXAiIDogMTYzMDEwOTIzNDU0MywKICAicHJvZmlsZUlkIiA6ICJiNjM2OWQ0MzMwNTU0NGIzOWE5OTBhODYyNWY5MmEwNSIsCiAgInByb2ZpbGVOYW1lIiA6ICJCb2JpbmhvXyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS80MTAwNTg3NjM3M2Y3OWE2MTAxYTc4ZTdiYjBlNmE4ODI5N2IyMzViMGQ0ZTlkMmJmNjQxMGZjNDQ5NGJjZTdjIgogICAgfQogIH0KfQ==";
    private static final String SKIN_RUBY_SIG =
            "G8V/lkNHuSSLTJhvXRxV/rADO2bb071tItxlXJSBrWljdJeqTae6VwijDEM+BAeT3Dl5fbmwfUEZ2LKlD4DnnEKmI9JEGZ8Vup/nhegHvg4eetywRzXG+A6tSOQgql8dgKIkIg3hOC9n1b1w6ryAKh4KnBlt5npcZSgVzpWgCViGUKdMgADSdcCgP4ugEnpbkWUD4wYZ4Pj9Ug5yQKpHzp5ZCZ/CbZBbQ8hLQjbPBdl0XOqTdsW4aH8qtMnkWipOFpdOT+vP9WgH56aQZWLaDtchptD8tBeTnMxWKv3W6y0+fTCQhYiT86wjcejIsAOfVHOtjA5jo2g1nMccGt/VdwdUQJVioa6s22tldhTdgdir1tqjuB0i7QssFTWC/uR5Cpi2BjGW1QQW9g6c+nF3apsdaK+bWWmAdk+m390qd0pjY9CFjkVCriZJVX92toZI1g8J98wtrirwZXjPARKcbb6d6nDQZf16tfRCn6U+rEmYNFuW+pDlq380H4Gb5hty6zWogReKnB5SsuKaIryLNp9NxqHhu1xSMDL8f/5xhSahjexaGeVAnKuih8Tgee5FMAsE0cDAytp9pIh2od+YgIKriFQWJmUjb8e/8sSfuZxGwbrXuE8wcxODDtI3hWtUPDzFVnyd4F9i6TwsrhKaFdszDhvG8CNLuwgsUv9bJp8=";

    private static final String SKIN_JADE_VAL =
            "ewogICJ0aW1lc3RhbXAiIDogMTc4MTcwMDQ1MzU0NSwKICAicHJvZmlsZUlkIiA6ICIxNzNkZTMxZjIzODE0YzY1YjVmZWMyMTAyYmIxZjExNSIsCiAgInByb2ZpbGVOYW1lIiA6ICJCSVROVyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS8yNTgwNzU4ZDE1YTY2YTU5MWU3NTM5OWI3MzdlMjA0MWVlMGI2YWI2NTk1MWM0NTc1ZTg3YzdjYWM5ZDk1NDg5IiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=";
    private static final String SKIN_JADE_SIG =
            "mxjbjIHXbIvHcG5SkmlthSYwriXW/K2nVClbI4HkqDeMdiQ5E/nKv5AVi9Ps+5XEg6cUTnFmhc778c0EiKdwsBxcEmDzfVQ4idkDdOgWGPQX0q8hrSyOeg43bJAGry+4q9qU9u12ILIFtGd3CfNJChYC1FYH2cH9lxCXEZnMnsajtKJB9PsSJ1WJ5vc/8WnDv58Tt2Rb6+eF8FVVnYP6m0WWr1sTd9HGp6QUmBeWR7pFntDMyaZ/E8k2mBhzWDvcl9GKOjStHkrJDRIzoMKz6VrSOycQzLwoBoU4s1ZwhPHI8JrZa1YJNhq3SVzim1fZvIkXQtof4RBy+HsbDnTzeSkXCL41XyjRZFSERkrcczkE4At0RgrhbZJuNXgH+9E7sUp+DR+NEf43v/00yzaaSOXzX5wdOk3Meo9XZKe3dilFLwkWrpJUYuoYG/hf6QeZA4m7iXIIfouUatbUOrW0ziUeW4yIyUsIlBtCbCD74cssLQ4tSPWs1f4dDeKt1rGbdYUiPQ7XRyhFomMOLSXLK+niIiJ/4WsIRrUjnRSojtXzjXQXeDYPaZeloy6T6yFb+kpkxIvbE5uDx4t4XXmjO7JO82QZtRIijwcuWF+jKf/xjtUVulhnJ8OXtMFQ/j11YFGmweXLxifMagEcH9gmyILyvJQMwKXA7C1jkne6yOs=";

    private static final String SKIN_KAT_VAL =
            "ewogICJ0aW1lc3RhbXAiIDogMTYxOTg5NDgwMTcyNSwKICAicHJvZmlsZUlkIiA6ICJhYTZhNDA5NjU4YTk0MDIwYmU3OGQwN2JkMzVlNTg5MyIsCiAgInByb2ZpbGVOYW1lIiA6ICJiejE0IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzMwOGZmYTNmN2M2ZjlmMjU3YWFjZWQ1NTVhMjAxNjExZGVmYzg4MzQxNTAzMjJkZmJjY2RmMTEwNTg5YWVjOWQiCiAgICB9CiAgfQp9";
    private static final String SKIN_KAT_SIG =
            "saTm6SIBUoOf+w8+8CtCmyGMf4y9ayVCWEDobE/V+/zXIxehKQGL2oOSXsQZJhWlw947LZkrV2jyLSuMxcQFYpBKZDRhTVLsh3Fy79sTyC9QKEHVYcceCbaFO+9/wo798dpfO2WKX2rfgQ5Reax1i++DMeah1WdYjdzkdR1F45ljJb7gMd7U3CQIDcNmdZR3QY8+sUkJVEK5HOE53Mo0FCoNV6ETP7uXppHBOqTaTPBttLg/WXtWL7M7MoH2uvU6X6tfsHacNFss0vcHUL5O+NS1nQzHrXS2B4tw53v9WCbZhZLLDtLs05uU9lsOgMf/prxcXUzY03COEYTPGo/VLnva7KrEZSSZ9NjdG/SCLV5CtVpAuJAl9DyNCSULKmoS4rZDU6GwC/ltK2AaWTed3zJd/2D0n1eStutkh4o/+P3lPrfKXsrDCc5pzWVuxfnS/JIUk55Wkf6vga4NcX1/9Z3F3kCak1XjMH/LJT2d5JG4KWzCRobohvhAVNyzF0Epx+XUAvhGuFpQ6sjhc0FbVxAGO9j3EZp9jB0nHOXs/Py51vTJHEiOrDDgh+6It/vuDtMxDs+jw4ivzN3TqaVS0wmHk0sIfbz+0eG9RUMkpPQtMbLlkLcVOxCmT1UnxXbNzZ4WeZxw12fzJmK5m4Uk8zqSKA7MIuzaF80AmfGOJz0=";

    private static final String SKIN_SIENNA_VAL =
            "ewogICJ0aW1lc3RhbXAiIDogMTYyMTQ3NjgxMDkxMSwKICAicHJvZmlsZUlkIiA6ICIzOWEzOTMzZWE4MjU0OGU3ODQwNzQ1YzBjNGY3MjU2ZCIsCiAgInByb2ZpbGVOYW1lIiA6ICJkZW1pbmVjcmFmdGVybG9sIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2ZmNmViMTgyYmY0MTQ0NzcyNjVlZWVkNjE3MmIyMDU0NjE2MDlhMDJkYmQ1MTQ1ZDA0YTY5YzcyMjJmNDkyMzMiCiAgICB9CiAgfQp9";
    private static final String SKIN_SIENNA_SIG =
            "JzeMHdc0IGHZ085D96m46NhQBN7dgPB4qHbLB3/JgF/2gxk7BZ6hcAGKSMig+TfhcqUkgsdUOQSTXoVir8A1B3RmejKMkXPsW1po8ormz+bz2HU5ffdwEydqxIVQaW3ask/lTo+8b5F5MPcjjExRInoDOP+HLtuxUu4aeJZiJJ1G38sW5tOcJoHVfsDLTZ6zosN0g8Wyahtq0E4g2oEBxFZRMepAm5SKGEvKeZZvi5NBGkKK8my11+7q8DJNLTgnWu1Haxlgwpl5Drcy+mRnmYEtYYe1KAiU9W3I8gc+88kz1IhwcCfundfSLR7VGhsWuHIcZvmkZ108cXbCRPVn7RlhyadC2d2zYgqEvgdXQatL1kud4tDNbdrLjzKvv+yEW3Rrpsar8b5Zc8N9skjkv4IHOXa1Mq/uynja3srBzr5AUtQxNvbQzt+c1s88HzK6QcwMJAOvnFQipx8EdwBYzx8iIA3Xp+RFz+foLMxaBex2gJ8SeHLts49ny4ReMmOPa1lTqxnFw+OhNKAuxQBAvgpT4G/vbJ4LGnPLsKsh0OivGUpjpwAFHCV0BowndW4WTHEbKGtONkVz3LyvDgST4Bw79ZImuTst8epeZJlg+n/VIYmuQmv5kewmksjZSX8BVAGCK3EVAZJEC9Dt1FOkcDtl4FgCJYgXE45Exm2XdzM=";

    private static final String SKIN_ROXIE_VAL =
            "ewogICJ0aW1lc3RhbXAiIDogMTc5NTczOTQ4NjU1NSwKICAicHJvZmlsZUlkIiA6ICJmODJmNTQ1MDIzZDA0MTFkYmVlYzU4YWI4Y2JlMTNjNyIsCiAgInByb2ZpbGVOYW1lIiA6ICJSZXNwb25kZW50cyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9lN2I3NTY0NDVhZGM5NTRkNzg4MzhmZjkyYjNkODljZTQ3MjFjMWZlMWUxNzdjOGIzOTdmNjU2Y2Q2YTQzMWE1IgogICAgfQogIH0KfQ==";
    private static final String SKIN_ROXIE_SIG =
            "VsUWUTTY6CPy19ZeH7Wet/aWhVWm3jxRLzRHUykdwJ354IF37haOWyz6JSmQnU/p+fVfE/qgEWYN8gOOn6+cP28RpgFKxAalvPDeY0uN84YBJeucLriHl6bwslYLsskJcWdUzpQ1Ascam7mDTQQPOUIvGcmsKZjH/TWk5XZf5Pl62WiaHfgxwjS7QFy5GOCHO+L48WRkoWBKS/4162nWbaBpunPLbPCAvE80YZJT+pQgar5fptSDSrzYCOqR6vYN/F0dhqS+DK/bc9Inm6E2T2QpcQOb8lnjueX66uukcOP7EV+Np9vJXwUXoQnCx0e5jMONc12MDUAXrRnOCL2F0KjyPG2bpGpDWGf08fXN/1bXDEetFq5KyUNIUS4ic2AYy+Jzp+HGmYZtLWSGtV61dbVGlwwMedbkJFypNt8nNC7Dn2K2wpo7YggIau4pW52339oAfQvrM0QoArNwyLjuXdB2k+YUFBX9XfboATaVMA/AQvEFS0M0jbE+LKDyBGZwhAPdlVoIYlviuCraK5KoBBOZtHrvwcjzymjGsmz3MGm7dg6c4mhcqeLtia1MWk+InMbJ11kG16n8V681GFMsg4RB3naq7FsyfvQK6rhDKlB8nHk2AOh6kUu6wsskYIP+utP6vKNhfTEi3nV2xo98UBC1w7bjRarFB6GcEky0R5c=";

    private static final Set<String> EXCLUDED_BUTLER_IDS = Set.of(
            "toshio", "colin", "rykun", "lazulite", "aria", "vesper", "chanel"
    );

    public record PerformerPersona(String id, String displayName, DancerStyle style, String skinName, String skinValue, String skinSignature) {}

    private static final List<PerformerPersona> DEFAULT_PERSONAS = List.of(
            new PerformerPersona("scarlet", "&#EC4899&lScarlet", DancerStyle.CLUB, "Francyvol", SKIN_SCARLET_VAL, SKIN_SCARLET_SIG),
            new PerformerPersona("velvet", "&#F43F5E&lVelvet", DancerStyle.VIP_CLUB, "Rares5000", SKIN_VELVET_VAL, SKIN_VELVET_SIG),
            new PerformerPersona("ruby", "&#FB7185&lRuby", DancerStyle.CLUB, "Bobinho_", SKIN_RUBY_VAL, SKIN_RUBY_SIG),
            new PerformerPersona("jade", "&#34D399&lJade", DancerStyle.CLUB, "BITNW", SKIN_JADE_VAL, SKIN_JADE_SIG),
            new PerformerPersona("kat", "&#A855F7&lKat", DancerStyle.VIP_CLUB, "bz14", SKIN_KAT_VAL, SKIN_KAT_SIG),
            new PerformerPersona("sienna", "&#FB923C&lSienna", DancerStyle.CLUB, "deminecrafterlol", SKIN_SIENNA_VAL, SKIN_SIENNA_SIG),
            new PerformerPersona("roxie", "&#38BDF8&lRoxie", DancerStyle.VIP_CLUB, "Respondents", SKIN_ROXIE_VAL, SKIN_ROXIE_SIG)
    );

    private final DCCosmetics plugin;
    private final CasinoVipService vipService;
    private CasinoButlerService butlerService;
    private final File configFile;
    private FileConfiguration config;

    // Configurable settings
    private String poleFurnitureId = "nightclub_pole";
    private String adminPermission = "dcessentials.admin";
    private double defaultFloorY = 139.0;
    private double defaultTopY = 143.0;
    private double defaultOrbitRadius = 0.54;
    private double proximityFlirtRadius = 4.5;
    private long proximityFlirtCooldownMs = 36_000L;
    private long globalFlirtCooldownMs = 12_000L;
    private double chipPickupRadius = 5.5;
    private double chipDashSpeed = 0.28;
    private double holoYStanding = 2.18;
    private double holoYCrouching = 1.84;
    private double viewerAttentionRadius = 10.5;
    private long shiftRotationIntervalMs = 95_000L;
    private long autoDuetIntervalMs = 55_000L;

    private final List<PerformerPersona> personaRoster = new ArrayList<>();
    private final Map<String, PoleStation> poleStations = new LinkedHashMap<>();
    private final Map<String, ActiveDancer> activeByPoleId = new ConcurrentHashMap<>();
    private final Map<String, ActiveDancer> activeGuestPartners = new ConcurrentHashMap<>();
    private final Map<Integer, ActiveDancer> activeByNpcId = new ConcurrentHashMap<>();

    private final Map<UUID, Long> globalFlirtCooldown = new ConcurrentHashMap<>();
    private final Map<String, Long> perDancerFlirtCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastFlirtLineByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> claimedChipThrowers = new ConcurrentHashMap<>();
    private final Map<UUID, String> claimedChipDancers = new ConcurrentHashMap<>();
    private final Map<UUID, Long> clickDebounceUntil = new ConcurrentHashMap<>();
    private final Map<UUID, PatronBuffState> patronBuffs = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> freeEncoreCredits = new ConcurrentHashMap<>();
    private final Map<UUID, Long> patronSpotlightUntilMs = new ConcurrentHashMap<>();

    // Cached DB leaderboard & per-dancer breakdown
    private final Map<UUID, DancerTipRecord> tipTotalsByPlayer = new ConcurrentHashMap<>();
    private final Map<String, Map<UUID, DancerPoleTipRecord>> tipTotalsByDancerAndPlayer = new ConcurrentHashMap<>();
    private final Map<String, String> dancerDisplayByKey = new ConcurrentHashMap<>();
    private final Map<String, String> dancerHexByKey = new ConcurrentHashMap<>();
    private final List<DancerTipRecord> sortedLeaderboard = new ArrayList<>();
    private volatile UUID topMuseUuid = null;
    private long lastShiftRotationAtMs = System.currentTimeMillis();
    private long lastAutoDuetAtMs = System.currentTimeMillis();

    // Reflections for MyFurniture & Vegas ChipUtil (zero hard crash if absent/reloading)
    private boolean mfInit = false;
    private Object mfPlacedMgr;
    private Method mfPlacedNearMethod;
    private Method mfPlacedByEntityMethod;
    private Method mfPlacedGetIdMethod;
    private Method mfPlacedGetLocMethod;
    private Method mfTargetByPlayerMethod;
    private Method mfTargetGetPlacedMethod;
    private Method mfAllPlacedMethod;

    private boolean vegasInit = false;
    private Object vegasChipUtil;
    private Method vegasIsChipMethod;
    private Method vegasGetOnePriceMethod;
    private Method vegasGetChipsPriceMethod;

    private Listener citizensListener;
    private CasinoDancerGUI guiListener;
    private BukkitTask tickTask;
    private BukkitTask delayedSpawnTask;
    private long globalTickCount = 0L;
    private final Random rng = new Random();

    // Configurable Flirty Lines Pools (zero &l bolding inside prose body)
    private final List<String> linesGeneral = new ArrayList<>();
    private final List<String> linesVip = new ArrayList<>();
    private final List<String> linesChipInHand = new ArrayList<>();
    private final List<String> linesMuse = new ArrayList<>();
    private final List<String> linesTipLow = new ArrayList<>();
    private final List<String> linesTipMid = new ArrayList<>();
    private final List<String> linesTipWhale = new ArrayList<>();

    public CasinoDancerService(DCCosmetics plugin, @Nullable CasinoVipService vipService) {
        this.plugin = plugin;
        this.vipService = vipService;
        this.configFile = PluginPaths.resolveConfigFile(plugin.getDataFolder(), PluginPaths.DIR_EVENTS, "casino_dancers.yml");
    }

    public void setButlerService(@Nullable CasinoButlerService butlerService) {
        this.butlerService = butlerService;
    }

    public void init() {
        purgeOrphanDancerHolograms();
        loadConfig();
        loadTipRecordsFromDb();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        this.guiListener = new CasinoDancerGUI();
        Bukkit.getPluginManager().registerEvents(this.guiListener, plugin);
        registerCitizensHookIfPresent();

        if (tickTask != null) tickTask.cancel();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllDancers, 1L, 1L);
        if (delayedSpawnTask != null) delayedSpawnTask.cancel();
        delayedSpawnTask = Bukkit.getScheduler().runTaskLater(plugin, this::spawnAllLoadedPoles, 40L);

        plugin.getLogger().info("[CasinoDancers] Initialized with " + poleStations.size()
                + " stage pole(s) (" + poleFurnitureId + ") and " + personaRoster.size() + " roster persona(s).");
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        if (delayedSpawnTask != null) {
            delayedSpawnTask.cancel();
            delayedSpawnTask = null;
        }
        flushAllTipRecordsSync();
        despawnAllDancers();
        purgeOrphanDancerHolograms();
        HandlerList.unregisterAll(this);
        if (guiListener != null) {
            HandlerList.unregisterAll(guiListener);
            guiListener = null;
        }
        if (citizensListener != null) {
            HandlerList.unregisterAll(citizensListener);
            citizensListener = null;
        }
        activeByPoleId.clear();
        activeGuestPartners.clear();
        activeByNpcId.clear();
        claimedChipThrowers.clear();
        claimedChipDancers.clear();
        globalFlirtCooldown.clear();
        perDancerFlirtCooldown.clear();
        lastFlirtLineByPlayer.clear();
        clickDebounceUntil.clear();
        patronBuffs.clear();
        freeEncoreCredits.clear();
        patronSpotlightUntilMs.clear();
    }

    private void registerCitizensHookIfPresent() {
        if (citizensListener != null) {
            HandlerList.unregisterAll(citizensListener);
            citizensListener = null;
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
            citizensListener = new DancerCitizensListener();
            Bukkit.getPluginManager().registerEvents(citizensListener, plugin);
        }
    }

    // =========================================================================
    // Configuration & DB Loader
    // =========================================================================

    public void loadConfig() {
        if (!configFile.exists()) {
            writeDefaultConfig();
        }
        config = YamlConfiguration.loadConfiguration(configFile);

        poleFurnitureId = config.getString("settings.pole-furniture-id", "nightclub_pole");
        adminPermission = config.getString("settings.admin-permission", "dcessentials.admin");
        defaultFloorY = config.getDouble("settings.default-floor-y", 139.0);
        defaultTopY = config.getDouble("settings.default-top-y", 143.0);
        defaultOrbitRadius = Math.max(0.38, Math.min(1.1, config.getDouble("settings.default-orbit-radius", 0.54)));
        proximityFlirtRadius = Math.max(2.0, Math.min(10.0, config.getDouble("settings.proximity-flirt-radius", 4.5)));
        proximityFlirtCooldownMs = Math.max(6, config.getInt("settings.proximity-flirt-cooldown-seconds", 36)) * 1000L;
        globalFlirtCooldownMs = Math.max(4, config.getInt("settings.global-flirt-cooldown-seconds", 12)) * 1000L;
        chipPickupRadius = Math.max(2.5, Math.min(10.0, config.getDouble("settings.chip-pickup-radius", 5.5)));
        chipDashSpeed = Math.max(0.14, Math.min(0.55, config.getDouble("settings.chip-dash-speed", 0.28)));
        holoYStanding = config.getDouble("settings.hologram-y-standing", 2.18);
        holoYCrouching = config.getDouble("settings.hologram-y-crouching", 1.84);
        viewerAttentionRadius = Math.max(4.0, Math.min(20.0, config.getDouble("settings.viewer-attention-radius", 10.5)));
        int shiftSec = config.getInt("settings.shift-rotation-seconds", 95);
        shiftRotationIntervalMs = shiftSec > 0 ? Math.max(25, shiftSec) * 1000L : 0L;
        int duetSec = config.getInt("settings.auto-duet-seconds", 55);
        autoDuetIntervalMs = duetSec > 0 ? Math.max(20, duetSec) * 1000L : 0L;

        loadLinePools();
        loadPersonaRoster();
        loadPolesFromConfig();

        despawnAllDancers();
        spawnAllLoadedPoles();
    }

    private void loadPersonaRoster() {
        personaRoster.clear();
        for (PerformerPersona def : DEFAULT_PERSONAS) {
            personaRoster.add(def);
            registerDancerDisplayMeta(def.id(), def.displayName(), def.style().hexColor());
        }
        ConfigurationSection rSec = config.getConfigurationSection("roster");
        if (rSec != null) {
            for (String key : rSec.getKeys(false)) {
                ConfigurationSection s = rSec.getConfigurationSection(key);
                if (s == null) continue;
                String id = normalizeStatsKey(key, key);
                if (EXCLUDED_BUTLER_IDS.contains(id)) continue;
                String name = s.getString("display-name", key);
                DancerStyle st = DancerStyle.fromString(s.getString("style", "CLUB"));
                String skinName = s.getString("skin-name", "");
                String skinVal = s.getString("skin-value", "");
                String skinSig = s.getString("skin-signature", "");
                PerformerPersona custom = new PerformerPersona(id, name, st, skinName, skinVal, skinSig);
                personaRoster.removeIf(p -> p.id().equalsIgnoreCase(id));
                personaRoster.add(custom);
                registerDancerDisplayMeta(id, name, st.hexColor());
            }
        }
    }

    private void registerDancerDisplayMeta(String key, String displayName, String styleHex) {
        if (key == null || key.isBlank()) return;
        String cleanKey = key.toLowerCase(Locale.ROOT);
        if (displayName != null && !displayName.isBlank()) {
            dancerDisplayByKey.put(cleanKey, ChatColor.stripColor(ColorUtil.colorize(displayName)));
        }
        if (styleHex != null && !styleHex.isBlank()) {
            dancerHexByKey.put(cleanKey, styleHex);
        }
    }

    private static String normalizeStatsKey(@Nullable String displayName, String fallbackId) {
        if (displayName != null && !displayName.isBlank()) {
            String stripped = ChatColor.stripColor(ColorUtil.colorize(displayName)).trim().toLowerCase(Locale.ROOT);
            stripped = stripped.replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
            if (!stripped.isBlank()) return stripped;
        }
        return fallbackId != null ? fallbackId.toLowerCase(Locale.ROOT) : "performer";
    }

    private void loadLinePools() {
        loadPool(linesGeneral, "dialogue.general", List.of(
                "Eyes up here, &#FFFFFF%player%&#FBCFE8 — gravity is already working overtime on this pole!",
                "If staring paid interest, you would own half the casino by now, &#FFFFFF%player%&#FBCFE8~",
                "Careful standing that close — my heels are sharper than the roulette house edge!",
                "You walk like you just hit blackjack... or like you are about to tip like you did~",
                "Climbing all the way to Y:143 just to check if you are still watching, &#FFFFFF%player%&#FBCFE8!",
                "Tell the bartender I said put another cherry on your luck tonight, &#FFFFFF%player%&#FBCFE8~",
                "Don't just stand there looking lucky — drop a chip and let's see what happens!"
        ));
        loadPool(linesVip, "dialogue.vip", List.of(
                "Heyy &#EC4899%honorific% &#FFFFFF%player%&#FBCFE8 — front row velvet looks far better with you in it~",
                "Look who brought VIP Club heat to the stage! Keep those eyes right here, &#EC4899%honorific%&#FBCFE8~",
                "VIP Velvet booth privilege suits you, &#EC4899%honorific% &#FFFFFF%player%&#FBCFE8. Ready for an encore?",
                "Careful, &#EC4899%honorific%&#FBCFE8 — one more look like that and I might pause the whole show for you!"
        ));
        loadPool(linesChipInHand, "dialogue.chip-in-hand", List.of(
                "Ooh, is that a &#FACC15$%held% Casino Chip &#FBCFE8glinting in your hand? Toss it on stage, &#FFFFFF%player%&#FBCFE8~",
                "Careful waving a &#FACC15$%held% chip &#FBCFE8that close — I dive faster than anyone on this floor!",
                "Drop that &#FACC15$%held% chip &#FBCFE8by the pole and watch how quick I catch it, &#FFFFFF%player%&#FBCFE8~"
        ));
        loadPool(linesMuse, "dialogue.muse", List.of(
                "&#FACC15Every spotlight belongs to you tonight, &#FFFFFF%player%&#FACC15 — still wearing our Stage Muse crown~",
                "Welcome back to front center, #1 Muse &#FFFFFF%player%&#FACC15! Ready for your favorite move?"
        ));
        loadPool(linesTipLow, "dialogue.tip-low", List.of(
                "Mwah! Caught it before it even settled — a lucky kiss is all yours, &#FFFFFF%player%&#FBCFE8!",
                "Ooh shiny! Here is a little spotlight luck for the tables, &#FFFFFF%player%&#FBCFE8~",
                "Sweet tip, &#FFFFFF%player%&#FBCFE8! Watch this spin just for you~"
        ));
        loadPool(linesTipMid, "dialogue.tip-mid", List.of(
                "Now THAT is a high roller tip! Spotlight luck & bar discount unlocked, &#FACC15%honorific% &#FFFFFF%player%&#FBCFE8~",
                "Oh my — look at &#FACC15%honorific% &#FFFFFF%player% &#FBCFE8spoiling the stage! Grab your chilled Rosé Elixir!"
        ));
        loadPool(linesTipWhale, "dialogue.tip-whale", List.of(
                "&#FACC15Stop the music!! &#FFFFFF%honorific% %player% &#FBCFE8just showered the velvet stage with gold — drinks & luck are ON THE HOUSE!",
                "&#FACC15Unbelievable generosity! &#FFFFFF%player% &#FBCFE8just lit up every pole on the floor — enjoy Sovereign Favor!"
        ));
    }

    private void loadPool(List<String> target, String path, List<String> defaults) {
        target.clear();
        List<String> fromCfg = config.getStringList(path);
        target.addAll((fromCfg != null && !fromCfg.isEmpty()) ? fromCfg : defaults);
    }

    private void loadPolesFromConfig() {
        poleStations.clear();
        ConfigurationSection sec = config.getConfigurationSection("poles");
        if (sec == null) return;
        int idx = 0;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection ps = sec.getConfigurationSection(id);
            if (ps == null) continue;
            PerformerPersona fallbackPersona = personaRoster.isEmpty()
                    ? DEFAULT_PERSONAS.get(idx % DEFAULT_PERSONAS.size())
                    : personaRoster.get(idx % personaRoster.size());
            DancerStyle style = DancerStyle.fromString(ps.getString("style", fallbackPersona.style().name()));
            String displayName = ps.getString("display-name", fallbackPersona.displayName());
            String world = ps.getString("world", "lowercity");
            double x = ps.getDouble("x", 0.0);
            double floorY = ps.getDouble("floor-y", defaultFloorY);
            double topY = ps.getDouble("top-y", defaultTopY);
            double z = ps.getDouble("z", 0.0);
            double radius = ps.getDouble("orbit-radius", defaultOrbitRadius);
            int copyId = ps.getInt("copy-skin-from-npc-id", 0);
            String sName = ps.getString("skin-name", fallbackPersona.skinName());
            String sVal = ps.getString("skin-value", fallbackPersona.skinValue());
            String sSig = ps.getString("skin-signature", fallbackPersona.skinSignature());

            PoleStation stObj = new PoleStation(
                    id.toLowerCase(Locale.ROOT), style, displayName, world,
                    x, floorY, topY, z, radius, copyId, sName, sVal, sSig
            );
            poleStations.put(stObj.getId(), stObj);
            registerDancerDisplayMeta(normalizeStatsKey(displayName, stObj.getId()), displayName, style.hexColor());
            idx++;
        }
    }

    public void savePolesToConfig() {
        if (config == null) config = new YamlConfiguration();
        config.set("poles", null);
        for (PoleStation st : poleStations.values()) {
            String base = "poles." + st.getId();
            config.set(base + ".style", st.getStyle().name());
            config.set(base + ".display-name", st.getDisplayName());
            config.set(base + ".world", st.getWorldName());
            config.set(base + ".x", Math.round(st.getPoleX() * 1000.0) / 1000.0);
            config.set(base + ".floor-y", Math.round(st.getFloorY() * 100.0) / 100.0);
            config.set(base + ".top-y", Math.round(st.getTopY() * 100.0) / 100.0);
            config.set(base + ".z", Math.round(st.getPoleZ() * 1000.0) / 1000.0);
            config.set(base + ".orbit-radius", st.getOrbitRadius());
            config.set(base + ".copy-skin-from-npc-id", st.copySkinNpcId);
            if (!st.skinName.isBlank()) config.set(base + ".skin-name", st.skinName);
            if (!st.skinValue.isBlank()) config.set(base + ".skin-value", st.skinValue);
            if (!st.skinSignature.isBlank()) config.set(base + ".skin-signature", st.skinSignature);
        }
        try {
            config.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoDancers] Failed saving Events/casino_dancers.yml: " + e.getMessage());
        }
    }

    private void writeDefaultConfig() {
        configFile.getParentFile().mkdirs();
        YamlConfiguration def = new YamlConfiguration();
        def.set("settings.pole-furniture-id", poleFurnitureId);
        def.set("settings.admin-permission", adminPermission);
        def.set("settings.default-floor-y", 139.0);
        def.set("settings.default-top-y", 143.0);
        def.set("settings.default-orbit-radius", 0.54);
        def.set("settings.proximity-flirt-radius", 4.5);
        def.set("settings.proximity-flirt-cooldown-seconds", 36);
        def.set("settings.global-flirt-cooldown-seconds", 12);
        def.set("settings.chip-pickup-radius", 5.5);
        def.set("settings.chip-dash-speed", 0.28);
        def.set("settings.hologram-y-standing", 2.18);
        def.set("settings.hologram-y-crouching", 1.84);
        def.set("settings.viewer-attention-radius", 10.5);
        def.set("settings.shift-rotation-seconds", 95);
        def.set("settings.auto-duet-seconds", 55);
        try {
            def.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoDancers] Failed writing default Events/casino_dancers.yml: " + e.getMessage());
        }
    }

    private void loadTipRecordsFromDb() {
        tipTotalsByPlayer.clear();
        tipTotalsByDancerAndPlayer.clear();
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null) return;
        for (DancerTipRecord rec : db.loadAllDancerTipsSync()) {
            tipTotalsByPlayer.put(rec.playerUuid(), rec);
        }
        for (DancerPoleTipRecord pr : db.loadAllDancerPoleTipsSync()) {
            tipTotalsByDancerAndPlayer
                    .computeIfAbsent(pr.poleId().toLowerCase(Locale.ROOT), k -> new ConcurrentHashMap<>())
                    .put(pr.playerUuid(), pr);
        }
        rebuildLeaderboard();
    }

    private void flushAllTipRecordsSync() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null) return;
        for (DancerTipRecord rec : tipTotalsByPlayer.values()) {
            db.saveDancerTipRecord(rec, true);
        }
        for (Map<UUID, DancerPoleTipRecord> perDancer : tipTotalsByDancerAndPlayer.values()) {
            for (DancerPoleTipRecord pr : perDancer.values()) {
                db.saveDancerPoleTipRecord(pr, true);
            }
        }
    }

    private void rebuildLeaderboard() {
        synchronized (sortedLeaderboard) {
            sortedLeaderboard.clear();
            sortedLeaderboard.addAll(tipTotalsByPlayer.values());
            sortedLeaderboard.sort((a, b) -> Double.compare(b.totalTipped(), a.totalTipped()));
            topMuseUuid = sortedLeaderboard.isEmpty() ? null : sortedLeaderboard.get(0).playerUuid();
        }
    }

    public List<DancerTipRecord> getTopTippers(int limit) {
        synchronized (sortedLeaderboard) {
            if (sortedLeaderboard.isEmpty()) return Collections.emptyList();
            return new ArrayList<>(sortedLeaderboard.subList(0, Math.min(limit, sortedLeaderboard.size())));
        }
    }

    public List<DancerPoleTipRecord> getTopTippersForDancer(@Nullable String dancerKey, int limit) {
        if (dancerKey == null || dancerKey.isBlank()) return Collections.emptyList();
        Map<UUID, DancerPoleTipRecord> map = tipTotalsByDancerAndPlayer.get(dancerKey.toLowerCase(Locale.ROOT));
        if (map == null || map.isEmpty()) return Collections.emptyList();
        List<DancerPoleTipRecord> list = new ArrayList<>(map.values());
        list.sort((a, b) -> Double.compare(b.totalTipped(), a.totalTipped()));
        return list.subList(0, Math.min(limit, list.size()));
    }

    public List<DancerEarningsSummary> getDancerSummaries() {
        Set<String> keys = new LinkedHashSet<>();
        for (ActiveDancer d : activeByPoleId.values()) {
            keys.add(d.getDancerStatsKey());
            registerDancerDisplayMeta(d.getDancerStatsKey(), d.getActiveDisplayName(), d.station.getStyle().hexColor());
        }
        for (PoleStation st : poleStations.values()) {
            String k = normalizeStatsKey(st.getDisplayName(), st.getId());
            keys.add(k);
            registerDancerDisplayMeta(k, st.getDisplayName(), st.getStyle().hexColor());
        }
        for (String k : tipTotalsByDancerAndPlayer.keySet()) {
            keys.add(k);
        }

        List<DancerEarningsSummary> out = new ArrayList<>();
        for (String k : keys) {
            Map<UUID, DancerPoleTipRecord> patMap = tipTotalsByDancerAndPlayer.getOrDefault(k, Collections.emptyMap());
            double earned = 0.0;
            int count = 0;
            DancerPoleTipRecord top = null;
            for (DancerPoleTipRecord rec : patMap.values()) {
                earned += rec.totalTipped();
                count += rec.tipCount();
                if (top == null || rec.totalTipped() > top.totalTipped()) top = rec;
            }
            String disp = dancerDisplayByKey.getOrDefault(k, capitalizeWord(k));
            String hex = dancerHexByKey.getOrDefault(k, "&#EC4899");
            out.add(new DancerEarningsSummary(
                    k, disp, hex, earned, count,
                    top != null && top.playerName() != null ? top.playerName() : "None yet",
                    top != null ? top.totalTipped() : 0.0
            ));
        }
        out.sort((a, b) -> {
            int cmp = Double.compare(b.totalEarned(), a.totalEarned());
            return cmp != 0 ? cmp : a.displayName().compareToIgnoreCase(b.displayName());
        });
        return out;
    }

    public double getTotalStageRevenue() {
        double sum = 0.0;
        for (Map<UUID, DancerPoleTipRecord> m : tipTotalsByDancerAndPlayer.values()) {
            for (DancerPoleTipRecord r : m.values()) {
                sum += r.totalTipped();
            }
        }
        if (sum <= 0.0) {
            for (DancerTipRecord r : tipTotalsByPlayer.values()) {
                sum += r.totalTipped();
            }
        }
        return sum;
    }

    public @Nullable String getFavoriteDancerName(@Nullable UUID playerUid) {
        if (playerUid == null) return null;
        String bestKey = null;
        double bestVal = 0.0;
        for (Map.Entry<String, Map<UUID, DancerPoleTipRecord>> e : tipTotalsByDancerAndPlayer.entrySet()) {
            DancerPoleTipRecord r = e.getValue().get(playerUid);
            if (r != null && r.totalTipped() > bestVal) {
                bestVal = r.totalTipped();
                bestKey = e.getKey();
            }
        }
        if (bestKey == null) return null;
        return dancerDisplayByKey.getOrDefault(bestKey, capitalizeWord(bestKey));
    }

    private static String capitalizeWord(String raw) {
        if (raw == null || raw.isBlank()) return "Performer";
        String clean = raw.replace('_', ' ').trim();
        return Character.toUpperCase(clean.charAt(0)) + clean.substring(1);
    }

    public @Nullable DancerTipRecord getPlayerTipRecord(UUID uuid) {
        return uuid != null ? tipTotalsByPlayer.get(uuid) : null;
    }

    public @Nullable UUID getTopMuseUuid() {
        return topMuseUuid;
    }

    public int getEncoreCredits(@Nullable UUID uid) {
        return uid != null ? Math.max(0, freeEncoreCredits.getOrDefault(uid, 0)) : 0;
    }

    private void addEncoreCredits(UUID uid, int delta) {
        if (uid == null || delta <= 0) return;
        freeEncoreCredits.merge(uid, delta, (a, b) -> Math.min(10, a + b));
    }

    private boolean consumeEncoreCredit(UUID uid) {
        if (uid == null) return false;
        Integer prev = freeEncoreCredits.get(uid);
        if (prev == null || prev <= 0) return false;
        if (prev == 1) freeEncoreCredits.remove(uid);
        else freeEncoreCredits.put(uid, prev - 1);
        return true;
    }

    // =========================================================================
    // Dancer Spawning & Transient Citizens Lifecycle
    // =========================================================================

    public void spawnAllLoadedPoles() {
        if (Bukkit.getPluginManager().getPlugin("Citizens") == null || !CitizensAPI.hasImplementation()) {
            return;
        }
        for (PoleStation st : poleStations.values()) {
            spawnPoleDancerIfLoaded(st);
        }
    }

    private void spawnPoleDancerIfLoaded(PoleStation st) {
        if (st == null || st.getWorldName() == null) return;
        if (Bukkit.getPluginManager().getPlugin("Citizens") == null || !CitizensAPI.hasImplementation()) return;
        World w = Bukkit.getWorld(st.getWorldName());
        if (w == null) return;
        int cx = ((int) Math.floor(st.getPoleX())) >> 4;
        int cz = ((int) Math.floor(st.getPoleZ())) >> 4;
        if (!w.isChunkLoaded(cx, cz)) return;

        ActiveDancer existing = activeByPoleId.get(st.getId());
        if (existing != null && existing.npc != null && existing.npc.isSpawned() && existing.npc.getEntity() != null) {
            return;
        }
        if (existing != null) {
            destroyActiveDancer(existing);
        }

        // Snap X/Z onto live MyFurniture pole if available (handles aligned:false fractional coordinates!)
        Location ref = new Location(w, st.getPoleX(), st.getFloorY(), st.getPoleZ());
        Location snappedPole = resolveClosestPoleFurniture(ref, 1.85);
        if (snappedPole != null) {
            st.poleX = snappedPole.getX();
            st.poleZ = snappedPole.getZ();
        }

        ActiveDancer dancer = new ActiveDancer(st);
        if (EXCLUDED_BUTLER_IDS.contains(dancer.getDancerStatsKey())
                || isPersonaOrSkinInUse(dancer.getDancerStatsKey(), dancer.activeSkinValue, null)) {
            PerformerPersona alt = pickNextReplacementPersona(dancer);
            if (alt != null) {
                applyPersonaToActiveDancer(dancer, alt);
            }
        }
        dancer.angleRad = (Math.abs(st.getId().hashCode()) % 360) * Math.PI / 180.0;
        dancer.orbitDir = (st.getId().hashCode() % 2 == 0) ? 1 : -1;
        dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * st.getOrbitRadius();
        dancer.currentY = st.getFloorY();
        dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * st.getOrbitRadius();

        Location spawnAt = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);
        float initialYaw = computeHorizontalYaw(spawnAt, new Location(w, st.getPoleX(), st.getFloorY(), st.getPoleZ()));
        spawnAt.setYaw(initialYaw);
        dancer.smoothYaw = initialYaw;

        if (!spawnNpcForDancer(dancer, spawnAt, true)) {
            return;
        }
        activeByPoleId.put(st.getId(), dancer);
        activeByNpcId.put(dancer.npc.getId(), dancer);
    }

    private boolean spawnNpcForDancer(ActiveDancer dancer, Location spawnAt, boolean polePhysics) {
        String rawName = dancer.getActiveDisplayName();
        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, ColorUtil.colorize(rawName));
        npc.setProtected(true);
        try {
            npc.data().setPersistent(NPC.Metadata.SHOULD_SAVE, false);
            npc.data().setPersistent("should-save", false);
            npc.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
            npc.data().setPersistent(NPC.Metadata.PICKUP_ITEMS, false);
            npc.data().setPersistent(NPC.Metadata.SILENT, true);
            npc.data().setPersistent(NPC.Metadata.RESET_PITCH_ON_TICK, false);
            npc.data().setPersistent(NPC.Metadata.NAMEPLATE_VISIBLE, false);
            npc.data().setPersistent("nameplate-visible", false);
        } catch (Throwable ignored) {}

        applyPerformerSkinToNpc(npc, dancer.activeSkinName, dancer.activeSkinValue, dancer.activeSkinSignature, dancer.station.copySkinNpcId);

        if (!npc.spawn(spawnAt)) {
            npc.destroy();
            return false;
        }
        dancer.npc = npc;
        setDancerFloorPhysics(dancer, !polePhysics);
        hideEntityVanillaNametag(npc.getEntity());
        reinforceSpawnedDancerSkin(dancer, true);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (dancer.npc == npc && npc.isSpawned()) {
                reinforceSpawnedDancerSkin(dancer, true);
            }
        }, 5L);

        attachOverheadHolo(dancer, rawName, spawnAt);
        registerDancerDisplayMeta(dancer.getDancerStatsKey(), rawName, dancer.station.getStyle().hexColor());
        return true;
    }

    private void setDancerFloorPhysics(ActiveDancer dancer, boolean walkFloorMode) {
        dancer.floorPhysicsMode = walkFloorMode;
        if (dancer.npc == null) return;
        try {
            dancer.npc.setFlyable(!walkFloorMode);
            dancer.npc.data().setPersistent(NPC.Metadata.NO_PHYSICS, !walkFloorMode);
            dancer.npc.data().setPersistent(NPC.Metadata.FLYABLE, !walkFloorMode);
        } catch (Throwable ignored) {}
        Entity ent = dancer.npc.getEntity();
        if (ent != null) {
            try { ent.setGravity(walkFloorMode); } catch (Throwable ignored) {}
        }
        if (walkFloorMode && dancer.npc.getNavigator() != null) {
            try {
                var params = dancer.npc.getNavigator().getDefaultParameters();
                params.baseSpeed(1.04f)
                        .range(64.0f)
                        .distanceMargin(0.6)
                        .pathDistanceMargin(0.7)
                        .avoidWater(false)
                        .useNewPathfinder(true)
                        .stuckAction(null);
            } catch (Throwable ignored) {}
        } else if (!walkFloorMode && dancer.npc.getNavigator() != null) {
            try { dancer.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
        }
    }

    private void despawnAllDancers() {
        for (ActiveDancer dancer : new ArrayList<>(activeByPoleId.values())) {
            destroyActiveDancer(dancer);
        }
        for (ActiveDancer guest : new ArrayList<>(activeGuestPartners.values())) {
            destroyActiveDancer(guest);
        }
        activeByPoleId.clear();
        activeGuestPartners.clear();
        activeByNpcId.clear();
    }

    private void destroyActiveDancer(@Nullable ActiveDancer dancer) {
        if (dancer == null) return;
        releaseHeldDoor(dancer);
        if (dancer.duetGuestPartner) {
            activeGuestPartners.values().removeIf(g -> g == dancer);
        } else {
            activeByPoleId.remove(dancer.station.getId(), dancer);
        }
        if (dancer.overheadHolo != null) {
            try {
                if (dancer.overheadHolo.isValid()) dancer.overheadHolo.remove();
            } catch (Throwable ignored) {}
            dancer.overheadHolo = null;
        }
        if (dancer.npc != null) {
            activeByNpcId.remove(dancer.npc.getId(), dancer);
            try { dancer.npc.destroy(); } catch (Throwable ignored) {}
            dancer.npc = null;
        }
    }

    private void releaseHeldDoor(ActiveDancer dancer) {
        if (dancer != null && dancer.holdingDoorOpen && butlerService != null && dancer.doorStationId != null && dancer.doorHolderKey != null) {
            butlerService.releaseDancerDoorOpen(dancer.doorStationId, dancer.doorHolderKey);
        }
        if (dancer != null) dancer.holdingDoorOpen = false;
    }

    private void applyPerformerSkinToNpc(NPC npc, String skinName, String skinValue, String skinSig, int copySkinNpcId) {
        try {
            Class<?> skinTraitCls = Class.forName("net.citizensnpcs.trait.SkinTrait");
            Object skinTrait = npc.getOrAddTrait((Class) skinTraitCls);
            try { skinTraitCls.getMethod("setFetchDefaultSkin", boolean.class).invoke(skinTrait, false); } catch (Throwable ignored) {}
            try { skinTraitCls.getMethod("setShouldUpdateSkins", boolean.class).invoke(skinTrait, false); } catch (Throwable ignored) {}

            if (copySkinNpcId > 0 && CitizensAPI.getNPCRegistry() != null) {
                NPC src = CitizensAPI.getNPCRegistry().getById(copySkinNpcId);
                if (src != null && src.hasTrait((Class) skinTraitCls)) {
                    Object srcSkin = src.getTraitNullable((Class) skinTraitCls);
                    if (srcSkin != null) {
                        String sig = (String) skinTraitCls.getMethod("getSignature").invoke(srcSkin);
                        String tex = (String) skinTraitCls.getMethod("getTexture").invoke(srcSkin);
                        String sName = (String) skinTraitCls.getMethod("getSkinName").invoke(srcSkin);
                        if (tex != null && !tex.isBlank() && sig != null && !sig.isBlank()) {
                            skinTraitCls.getMethod("setSkinPersistent", String.class, String.class, String.class)
                                    .invoke(skinTrait, sName != null ? sName : "Performer", sig, tex);
                            return;
                        }
                    }
                }
            }

            if (skinValue != null && !skinValue.isBlank() && skinSig != null && !skinSig.isBlank()) {
                String safeKey = (skinName != null && !skinName.isBlank()) ? skinName : "Performer";
                skinTraitCls.getMethod("setSkinPersistent", String.class, String.class, String.class)
                        .invoke(skinTrait, safeKey, skinSig, skinValue);
            } else if (skinName != null && !skinName.isBlank()) {
                skinTraitCls.getMethod("setSkinName", String.class).invoke(skinTrait, skinName);
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[CasinoDancers] Could not apply SkinTrait: " + t.getMessage());
        }
    }

    /**
     * Hardens NPC skins against intermittent Citizens/Paper viewer drops by verifying both
     * {@code SkinTrait} (without Mojang default-skin overwrites), Paper {@code PlayerProfile} properties,
     * and explicit viewer packet refresh.
     */
    private void reinforceSpawnedDancerSkin(ActiveDancer dancer, boolean notifyViewers) {
        if (dancer == null || dancer.npc == null || !dancer.npc.isSpawned()) return;
        NPC npc = dancer.npc;
        Entity ent = npc.getEntity();
        dancer.lastSkinVerifyAtMs = System.currentTimeMillis();

        // 1. Ensure SkinTrait still holds signed payload cleanly after entity spawn
        try {
            Class<?> skinTraitCls = Class.forName("net.citizensnpcs.trait.SkinTrait");
            Object skinTrait = npc.getOrAddTrait((Class) skinTraitCls);
            try { skinTraitCls.getMethod("setFetchDefaultSkin", boolean.class).invoke(skinTrait, false); } catch (Throwable ignored) {}
            try { skinTraitCls.getMethod("setShouldUpdateSkins", boolean.class).invoke(skinTrait, false); } catch (Throwable ignored) {}
            String curTex = (String) skinTraitCls.getMethod("getTexture").invoke(skinTrait);
            if ((curTex == null || curTex.isBlank() || "cache".equals(curTex))
                    && dancer.activeSkinValue != null && !dancer.activeSkinValue.isBlank()
                    && dancer.activeSkinSignature != null && !dancer.activeSkinSignature.isBlank()) {
                String safeKey = (dancer.activeSkinName != null && !dancer.activeSkinName.isBlank())
                        ? dancer.activeSkinName : "Performer";
                skinTraitCls.getMethod("setSkinPersistent", String.class, String.class, String.class)
                        .invoke(skinTrait, safeKey, dancer.activeSkinSignature, dancer.activeSkinValue);
            }
        } catch (Throwable ignored) {}

        // 2. Also lock Paper PlayerProfile textures directly onto spawned Player entity
        if (ent instanceof Player np
                && dancer.activeSkinValue != null && !dancer.activeSkinValue.isBlank()
                && dancer.activeSkinSignature != null && !dancer.activeSkinSignature.isBlank()) {
            try {
                com.destroystokyo.paper.profile.PlayerProfile profile = np.getPlayerProfile();
                profile.setProperty(new com.destroystokyo.paper.profile.ProfileProperty(
                        "textures", dancer.activeSkinValue, dancer.activeSkinSignature));
                np.setPlayerProfile(profile);
            } catch (Throwable ignored) {}
        }

        // 3. Push fresh Citizens SkinPacketTracker viewer updates to nearby guests
        if (notifyViewers && ent != null && ent.getWorld() != null) {
            Location loc = ent.getLocation();
            for (Player viewer : ent.getWorld().getPlayers()) {
                if (viewer.getLocation().distanceSquared(loc) <= 48.0 * 48.0) {
                    pushViewerSkinPacket(npc, viewer);
                }
            }
        }
    }

    private void pushViewerSkinPacket(@Nullable NPC npc, @Nullable Player viewer) {
        if (npc == null || !npc.isSpawned() || viewer == null || !viewer.isOnline()) return;
        try {
            Object cosmetic = npc.getClass().getMethod("getCosmeticEntity").invoke(npc);
            Class<?> skinnableCls = Class.forName("net.citizensnpcs.npc.skin.SkinnableEntity");
            if (cosmetic != null && skinnableCls.isInstance(cosmetic)) {
                Object tracker = skinnableCls.getMethod("getSkinTracker").invoke(cosmetic);
                if (tracker != null) {
                    tracker.getClass().getMethod("updateViewer", Player.class).invoke(tracker, viewer);
                }
            }
        } catch (Throwable ignored) {}
    }

    private void refreshDancerSkinsForPlayer(Player player) {
        if (player == null || !player.isOnline()) return;
        Location pLoc = player.getLocation();
        for (ActiveDancer d : activeByPoleId.values()) {
            if (d.npc != null && d.npc.isSpawned() && d.npc.getEntity() != null
                    && d.npc.getEntity().getWorld().equals(pLoc.getWorld())
                    && d.npc.getEntity().getLocation().distanceSquared(pLoc) <= 56.0 * 56.0) {
                reinforceSpawnedDancerSkin(d, false);
                pushViewerSkinPacket(d.npc, player);
            }
        }
        for (ActiveDancer g : activeGuestPartners.values()) {
            if (g.npc != null && g.npc.isSpawned() && g.npc.getEntity() != null
                    && g.npc.getEntity().getWorld().equals(pLoc.getWorld())
                    && g.npc.getEntity().getLocation().distanceSquared(pLoc) <= 56.0 * 56.0) {
                reinforceSpawnedDancerSkin(g, false);
                pushViewerSkinPacket(g.npc, player);
            }
        }
    }

    private void hideEntityVanillaNametag(@Nullable Entity ent) {
        if (ent == null) return;
        try { ent.setCustomNameVisible(false); } catch (Throwable ignored) {}
        try {
            ScoreboardManager mgr = Bukkit.getScoreboardManager();
            if (mgr == null) return;
            Scoreboard board = mgr.getMainScoreboard();
            Team team = board.getTeam(HIDE_NAMETAG_TEAM);
            if (team == null) team = board.registerNewTeam(HIDE_NAMETAG_TEAM);
            team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
            team.addEntity(ent);
        } catch (Throwable ignored) {}
    }

    private void attachOverheadHolo(ActiveDancer dancer, String rawName, Location npcLoc) {
        if (npcLoc == null || npcLoc.getWorld() == null) return;
        if (dancer.overheadHolo != null && dancer.overheadHolo.isValid()) {
            dancer.overheadHolo.remove();
        }
        Location at = npcLoc.clone().add(0.0, dancer.crouching ? holoYCrouching : holoYStanding, 0.0);
        TextDisplay td = npcLoc.getWorld().spawn(at, TextDisplay.class, entity -> {
            entity.text(ColorUtil.toComponent(rawName));
            entity.setBillboard(Display.Billboard.CENTER);
            entity.setAlignment(TextDisplay.TextAlignment.CENTER);
            entity.setShadowed(true);
            entity.setSeeThrough(false);
            entity.setPersistent(false);
            entity.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            entity.setViewRange(0.55f);
            try { entity.setTeleportDuration(1); } catch (Throwable ignored) {}
            entity.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f), new Quaternionf(),
                    new Vector3f(0.92f, 0.92f, 0.92f), new Quaternionf()));
            entity.addScoreboardTag(TAG_DANCER_HOLO);
        });
        dancer.overheadHolo = td;
    }

    private void syncOverheadHolo(ActiveDancer dancer, Location npcLoc, long now) {
        if (npcLoc == null || npcLoc.getWorld() == null) return;
        boolean showReaction = dancer.tempOverheadText != null && now < dancer.tempOverheadUntilMs;
        String expected = showReaction ? dancer.tempOverheadText : dancer.getActiveDisplayName();
        double yOff = dancer.crouching ? holoYCrouching : holoYStanding;
        Location target = npcLoc.clone().add(0.0, yOff, 0.0);

        if (dancer.overheadHolo == null || !dancer.overheadHolo.isValid() || dancer.overheadHolo.isDead()) {
            attachOverheadHolo(dancer, expected, npcLoc);
            return;
        }
        dancer.overheadHolo.text(ColorUtil.toComponent(expected));
        if (!dancer.overheadHolo.getWorld().equals(target.getWorld())
                || dancer.overheadHolo.getLocation().distanceSquared(target) > 0.0001) {
            dancer.overheadHolo.teleport(target);
        }
    }

    private void purgeOrphanDancerHolograms() {
        for (World w : Bukkit.getWorlds()) {
            for (TextDisplay td : w.getEntitiesByClass(TextDisplay.class)) {
                if (td.getScoreboardTags().contains(TAG_DANCER_HOLO)) {
                    boolean owned = activeByPoleId.values().stream()
                            .anyMatch(d -> d.overheadHolo != null && d.overheadHolo.getUniqueId().equals(td.getUniqueId()))
                            || activeGuestPartners.values().stream()
                            .anyMatch(d -> d.overheadHolo != null && d.overheadHolo.getUniqueId().equals(td.getUniqueId()));
                    if (!owned) td.remove();
                }
            }
        }
    }

    // =========================================================================
    // 20Hz Smart Choreography, Eye Tracking, Doors & Synced Duet Engine
    // =========================================================================

    private void tickAllDancers() {
        globalTickCount++;
        long now = System.currentTimeMillis();

        // Periodically ensure newly-loaded poles spawn & prune expired claim/spotlight caches
        if (globalTickCount % 40L == 0L) {
            spawnAllLoadedPoles();
            claimedChipThrowers.keySet().removeIf(uid -> Bukkit.getEntity(uid) == null);
            claimedChipDancers.keySet().removeIf(uid -> Bukkit.getEntity(uid) == null);
            patronSpotlightUntilMs.entrySet().removeIf(e -> e.getValue() < now);
        }

        // Personal Patron Stage Spotlight trails for big whale tippers
        if ((globalTickCount % 4L == 0L) && !patronSpotlightUntilMs.isEmpty()) {
            for (Map.Entry<UUID, Long> e : patronSpotlightUntilMs.entrySet()) {
                if (now >= e.getValue()) continue;
                Player p = Bukkit.getPlayer(e.getKey());
                if (p != null && p.isOnline() && p.getGameMode() != GameMode.SPECTATOR) {
                    World pw = p.getWorld();
                    Location pl = p.getLocation();
                    double theta = globalTickCount * 0.25;
                    Location ring = pl.clone().add(Math.cos(theta) * 0.65, 2.25, Math.sin(theta) * 0.65);
                    Color auraColor = Color.fromRGB(250, 204, 21);
                    if (vipService != null && vipService.isAuthorized(p)) {
                        ClubAura clubAura = vipService.getPrefs(e.getKey()).clubAura();
                        if (clubAura != null && clubAura != ClubAura.LOWKEY) {
                            auraColor = ((globalTickCount / 4L) % 2L == 0L)
                                    ? clubAura.dustPrimary()
                                    : clubAura.dustSecondary();
                        }
                    }
                    try {
                        pw.spawnParticle(Particle.DUST, ring, 1, 0.04, 0.04, 0.04,
                                new Particle.DustOptions(auraColor, 1.0f));
                    } catch (Throwable ignored) {}
                    if (globalTickCount % 12L == 0L) {
                        pw.spawnParticle(Particle.HEART, pl.clone().add(0, 2.35, 0), 1, 0.2, 0.1, 0.2, 0.01);
                    }
                }
            }
        }

        if (activeByPoleId.isEmpty() && activeGuestPartners.isEmpty()) return;

        // Ground Casino Chip sweep around active stages every 2 ticks
        if (globalTickCount % 2L == 0L) {
            scanGroundChipsForDancers();
        }

        // Automatic Dancers Door Shift Rotation & Two-Dancer Synced Duets
        if (globalTickCount % 20L == 0L) {
            maybeTriggerAutomaticShiftOrDuet(now);
        }

        for (ActiveDancer dancer : new ArrayList<>(activeByPoleId.values())) {
            tickDancerLifecycle(dancer, now);
        }
        for (ActiveDancer guest : new ArrayList<>(activeGuestPartners.values())) {
            tickDancerLifecycle(guest, now);
        }

        // Contextual Flirty Proximity Greetings every 10 ticks (0.5s)
        if (globalTickCount % 10L == 0L) {
            tickProximityFlirtGreetings(now);
        }
    }

    private void tickDancerLifecycle(ActiveDancer dancer, long now) {
        PoleStation st = dancer.station;
        World w = Bukkit.getWorld(st.getWorldName());
        if (w == null || !w.isChunkLoaded(((int) Math.floor(st.getPoleX())) >> 4, ((int) Math.floor(st.getPoleZ())) >> 4)) {
            return;
        }
        if (dancer.npc == null || !dancer.npc.isSpawned() || dancer.npc.getEntity() == null) {
            if (dancer.duetGuestPartner) {
                destroyActiveDancer(dancer);
            } else {
                spawnPoleDancerIfLoaded(st);
            }
            return;
        }

        if (dancer.duetGuestPartner) {
            ActiveDancer host = dancer.syncPartnerKey != null ? activeByPoleId.get(dancer.syncPartnerKey) : null;
            if (!isDoorWalkState(dancer.state) && (host == null || host.npc == null || !host.npc.isSpawned()
                    || isDoorWalkState(host.state)
                    || (dancer.state != ChoreoState.DUET_POLE_SYNC && dancer.state != ChoreoState.ENCORE_SHOW))) {
                exitGuestPartnerGracefully(dancer);
                return;
            }
        } else if (dancer.state == ChoreoState.TEASE_WINK && dancer.syncPartnerKey != null) {
            ActiveDancer incoming = activeGuestPartners.get(dancer.syncPartnerKey);
            if (incoming == null || !isDoorWalkState(incoming.state)) {
                dancer.syncPartnerKey = null;
                dancer.encoreLockUntilMs = 0L;
                dancer.dualEncoreSlot = -1;
                transitionState(dancer, ChoreoState.FLOOR_PROWL, now, 4500L);
            }
        }

        // Periodic 8s skin integrity watchdog (re-applies if Paper/Citizens ever dropped textures)
        if ((now - dancer.lastSkinVerifyAtMs) >= 8000L) {
            if (dancer.npc.getEntity() instanceof Player np) {
                boolean hasTex = false;
                try { hasTex = np.getPlayerProfile().hasTextures(); } catch (Throwable ignored) {}
                if (!hasTex) {
                    reinforceSpawnedDancerSkin(dancer, true);
                } else {
                    dancer.lastSkinVerifyAtMs = now;
                }
            }
        }

        // Skip heavy movement/particles when zero players are nearby (<48 blocks) unless closing a door
        Player nearestAudience = findClosestViewer(w, st.getPoleX(), st.getFloorY(), st.getPoleZ(), 48.0);
        if (nearestAudience == null && !isDoorWalkState(dancer.state)) {
            if (dancer.crouching) setDancerCrouching(dancer, false);
            return;
        }

        dancer.animTick++;
        tickSingleDancer(dancer, w, now);
    }

    private static boolean isDoorWalkState(@Nullable ChoreoState s) {
        return s == ChoreoState.DOOR_EXITING_STAGE
                || s == ChoreoState.DOOR_ENTERING_BACKSTAGE
                || s == ChoreoState.DOOR_EXITING_BACKSTAGE
                || s == ChoreoState.DOOR_WALKING_TO_POLE;
    }

    private void maybeTriggerAutomaticShiftOrDuet(long now) {
        if (activeByPoleId.isEmpty()) return;
        boolean clubAreaLoaded = activeByPoleId.values().stream().anyMatch(d -> {
            World w = d.station.getWorldName() != null ? Bukkit.getWorld(d.station.getWorldName()) : null;
            return w != null && findClosestViewer(w, d.station.getPoleX(), d.station.getFloorY(), d.station.getPoleZ(), 64.0) != null;
        });
        if (!clubAreaLoaded) return;

        List<DancerDoorSpec> doors = butlerService != null ? butlerService.getDancerDoorSpecs() : Collections.emptyList();

        // 1. Smart Viewer-Driven Duet: poles with nearby/seated guests earn a synchronized 2nd dancer!
        if (autoDuetIntervalMs > 0 && (now - lastAutoDuetAtMs) >= autoDuetIntervalMs && activeGuestPartners.isEmpty()) {
            ActiveDancer watchedLead = null;
            int bestViewers = 0;
            for (ActiveDancer d : activeByPoleId.values()) {
                if (isAutoChoreoBusy(d, now) || hasCoDancerOnSamePole(d)) continue;
                int v = countViewersNearPole(d, viewerAttentionRadius);
                if (v <= 0) continue;
                if (watchedLead == null || v > bestViewers
                        || (v == bestViewers && d.shiftStartedAtMs < watchedLead.shiftStartedAtMs)) {
                    watchedLead = d;
                    bestViewers = v;
                }
            }
            if (watchedLead != null) {
                lastAutoDuetAtMs = now;
                if (triggerTwinSpotlightDuet(watchedLead, null, 22_000L, !doors.isEmpty(), false)) {
                    return;
                }
            }
        }

        // 2. Smart Unattended Shift Rotation: only poles with 0 nearby viewers cycle fresh girls via Dancers Door!
        if (!doors.isEmpty() && shiftRotationIntervalMs > 0 && (now - lastShiftRotationAtMs) >= shiftRotationIntervalMs) {
            ActiveDancer emptyCandidate = activeByPoleId.values().stream()
                    .filter(d -> !isAutoChoreoBusy(d, now)
                            && !hasCoDancerOnSamePole(d)
                            && (now - d.lastEngagedAtMs) >= 15_000L
                            && countViewersNearPole(d, viewerAttentionRadius) == 0)
                    .min(Comparator.comparingLong(d -> d.shiftStartedAtMs))
                    .orElse(null);
            if (emptyCandidate != null && (now - emptyCandidate.shiftStartedAtMs) >= Math.min(shiftRotationIntervalMs, 60_000L)) {
                lastShiftRotationAtMs = now;
                triggerShiftRotation(emptyCandidate, null);
            }
        }
    }

    private void tickSingleDancer(ActiveDancer dancer, World w, long now) {
        PoleStation st = dancer.station;
        Location poleCenter = new Location(w, st.getPoleX(), dancer.currentY, st.getPoleZ());
        Player nearbyGuest = findClosestViewer(w, st.getPoleX(), st.getFloorY() + 1.0, st.getPoleZ(), 8.5);
        long stateElapsed = now - dancer.stateEnteredAtMs;

        switch (dancer.state) {
            case CHIP_DASH -> {
                Entity chipEnt = dancer.targetChipEntityUuid != null ? Bukkit.getEntity(dancer.targetChipEntityUuid) : null;
                if (!(chipEnt instanceof Item dropped) || !dropped.isValid() || dropped.isDead() || stateElapsed > 8500L) {
                    // Chip vanished, picked up externally, or unreachable -> resume dance cleanly
                    claimedChipDancers.values().removeIf(id -> id.equals(st.getId()));
                    dancer.targetChipEntityUuid = null;
                    dancer.targetChipLoc = null;
                    transitionState(dancer, ChoreoState.FLOOR_PROWL, now, 5200L);
                    break;
                }
                dancer.targetChipLoc = dropped.getLocation().clone();
                double pickupY = Math.max(st.getFloorY() - 0.15, Math.min(st.getTopY() - 0.5, dancer.targetChipLoc.getY()));
                double dx = dancer.targetChipLoc.getX() - dancer.currentX;
                double dz = dancer.targetChipLoc.getZ() - dancer.currentZ;
                double horizDist = Math.hypot(dx, dz);
                double dy = pickupY - dancer.currentY;
                double dist3d = Math.sqrt(dx * dx + dy * dy + dz * dz);

                if (horizDist <= 0.62 && Math.abs(dy) <= 0.85) {
                    // Reached the dropped chip! Instant crouch grab!
                    dancer.crouchPhaseTicks = 0;
                    dancer.chipPickedUpInCrouch = false;
                    setDancerCrouching(dancer, true);
                    dancer.state = ChoreoState.CHIP_CROUCH_PICKUP;
                    dancer.stateEnteredAtMs = now;
                    dancer.stateDurationMs = 1500L;
                    break;
                }

                // Swoop quickly & gracefully directly down/across to the chip
                double speed = Math.min(dist3d, chipDashSpeed + (dancer.currentY > st.getFloorY() + 0.5 ? 0.08 : 0.0));
                if (dist3d > 0.001) {
                    dancer.currentX += (dx / dist3d) * speed;
                    dancer.currentY += (dy / dist3d) * speed;
                    dancer.currentZ += (dz / dist3d) * speed;
                }
                setDancerCrouching(dancer, false);
                Location curSpot = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);
                float targetYaw = computeHorizontalYaw(curSpot, dancer.targetChipLoc);
                dancer.smoothYaw = approachAngle(dancer.smoothYaw, targetYaw, 24.0f);
                dancer.smoothPitch = approachAngle(dancer.smoothPitch, 24.0f, 8.0f);
                if (dancer.animTick % 3L == 0L) {
                    w.spawnParticle(Particle.HEART, curSpot.clone().add(0, 1.5, 0), 1, 0.18, 0.12, 0.18, 0.01);
                }
            }

            case CHIP_CROUCH_PICKUP -> {
                dancer.crouchPhaseTicks++;
                setDancerCrouching(dancer, true);
                Location curSpot = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);
                if (dancer.targetChipLoc != null) {
                    float yawToChip = computeHorizontalYaw(curSpot, dancer.targetChipLoc);
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, yawToChip, 26.0f);
                    dancer.smoothPitch = approachAngle(dancer.smoothPitch, 36.0f, 12.0f);
                }

                if (dancer.crouchPhaseTicks == 3 && dancer.npc.getEntity() instanceof Player np) {
                    try { np.swingMainHand(); } catch (Throwable ignored) {}
                }

                if (dancer.crouchPhaseTicks >= 5 && !dancer.chipPickedUpInCrouch) {
                    dancer.chipPickedUpInCrouch = true;
                    Entity chipEnt = dancer.targetChipEntityUuid != null ? Bukkit.getEntity(dancer.targetChipEntityUuid) : null;
                    double totalCollectedValue = 0.0;
                    int totalCollectedCount = 0;
                    UUID collectorThrower = dancer.tipperPlayerUuid;

                    if (chipEnt instanceof Item dropped && dropped.isValid() && !dropped.isDead()) {
                        ItemStack stack = dropped.getItemStack();
                        if (isVegasChip(stack)) {
                            double val = getVegasChipsTotalValue(stack);
                            if (val > 0.0) {
                                totalCollectedValue += val;
                                totalCollectedCount += stack.getAmount();
                                UUID mappedThrower = claimedChipThrowers.remove(dropped.getUniqueId());
                                if (mappedThrower != null) collectorThrower = mappedThrower;
                                else if (dropped.getThrower() != null) collectorThrower = dropped.getThrower();
                                claimedChipDancers.remove(dropped.getUniqueId());
                                dropped.remove();
                            }
                        }
                    }

                    // Also sweep any extra chips piled right next to it while she's crouched!
                    if (dancer.targetChipLoc != null) {
                        for (Entity near : w.getNearbyEntities(dancer.targetChipLoc, 1.35, 1.2, 1.35)) {
                            if (near instanceof Item extra && extra.isValid() && !extra.isDead()) {
                                ItemStack st2 = extra.getItemStack();
                                if (!isVegasChip(st2)) continue;
                                double extraVal = getVegasChipsTotalValue(st2);
                                if (extraVal <= 0.0) continue;
                                totalCollectedValue += extraVal;
                                totalCollectedCount += st2.getAmount();
                                UUID mapped2 = claimedChipThrowers.remove(extra.getUniqueId());
                                if (collectorThrower == null && mapped2 != null) collectorThrower = mapped2;
                                else if (collectorThrower == null && extra.getThrower() != null) collectorThrower = extra.getThrower();
                                claimedChipDancers.remove(extra.getUniqueId());
                                extra.remove();
                            }
                        }
                    }

                    if (totalCollectedValue > 0.0) {
                        dancer.tipperPlayerUuid = collectorThrower;
                        Player tipper = collectorThrower != null ? Bukkit.getPlayer(collectorThrower) : null;
                        w.playSound(curSpot, Sound.ENTITY_ITEM_PICKUP, 0.9f, 1.45f);
                        w.playSound(curSpot, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.55f);
                        w.spawnParticle(Particle.HAPPY_VILLAGER, curSpot.clone().add(0, 1.1, 0), 8, 0.35, 0.35, 0.35, 0.02);
                        w.spawnParticle(Particle.HEART, curSpot.clone().add(0, 1.4, 0), 6, 0.3, 0.25, 0.3, 0.02);

                        dancer.tempOverheadText = "&#FACC15♥ ᴛʜᴀɴᴋ ʏᴏᴜ +$" + formatMoney(totalCollectedValue) + " ♥";
                        dancer.tempOverheadUntilMs = now + 3000L;

                        if (tipper != null && tipper.isOnline()) {
                            awardTipRewards(tipper, dancer, totalCollectedValue, totalCollectedCount, true);
                        }
                    }
                }

                if (dancer.crouchPhaseTicks >= 11) {
                    setDancerCrouching(dancer, false);
                    transitionState(dancer, ChoreoState.TIP_CELEBRATION, now, 1600L);
                }
            }

            case TIP_CELEBRATION -> {
                setDancerCrouching(dancer, false);
                Player tipper = dancer.tipperPlayerUuid != null ? Bukkit.getPlayer(dancer.tipperPlayerUuid) : null;
                Location curSpot = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);

                // Happy bounce & smooth glide back onto pole ring
                double targetAngle = dancer.angleRad;
                if (tipper != null && tipper.isOnline()) {
                    targetAngle = Math.atan2(tipper.getLocation().getZ() - st.getPoleZ(), tipper.getLocation().getX() - st.getPoleX());
                }
                dancer.angleRad = approachAngleRad(dancer.angleRad, targetAngle, 0.14);
                double desiredX = st.getPoleX() + Math.cos(dancer.angleRad) * (st.getOrbitRadius() + 0.12);
                double desiredZ = st.getPoleZ() + Math.sin(dancer.angleRad) * (st.getOrbitRadius() + 0.12);
                double bounce = Math.abs(Math.sin(dancer.animTick * 0.35)) * 0.14;
                dancer.currentX += (desiredX - dancer.currentX) * 0.25;
                dancer.currentZ += (desiredZ - dancer.currentZ) * 0.25;
                dancer.currentY += ((st.getFloorY() + bounce) - dancer.currentY) * 0.35;

                if (tipper != null && tipper.isOnline()) {
                    float yawFace = computeHorizontalYaw(curSpot, tipper.getEyeLocation());
                    float pitchFace = computeVerticalPitch(curSpot.clone().add(0, 1.62, 0), tipper.getEyeLocation());
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, yawFace, 18.0f);
                    dancer.smoothPitch = approachAngle(dancer.smoothPitch, pitchFace, 10.0f);
                }

                if (dancer.npc.getEntity() instanceof Player np) {
                    if (dancer.animTick % 5L == 0L) {
                        try { np.swingMainHand(); } catch (Throwable ignored) {}
                    } else if (dancer.animTick % 5L == 2L) {
                        try { np.swingOffHand(); } catch (Throwable ignored) {}
                    }
                }
                if (dancer.animTick % 4L == 0L) {
                    w.spawnParticle(Particle.HEART, curSpot.clone().add(0, 1.85, 0), 2, 0.28, 0.18, 0.28, 0.01);
                    w.spawnParticle(Particle.NOTE, curSpot.clone().add(0, 2.05, 0), 1, 0.25, 0.12, 0.25, 1.0);
                }

                if (stateElapsed >= dancer.stateDurationMs) {
                    dancer.tipperPlayerUuid = null;
                    transitionState(dancer, ChoreoState.POLE_CLIMB_SPIRAL, now, 4200L);
                }
            }

            case FLOOR_PROWL -> {
                // Sultry base strut around the pole with audience bias, crouch bounces, and eye contact
                double baseSpeed = 0.045;
                if (nearbyGuest != null) {
                    double guestAngle = Math.atan2(nearbyGuest.getLocation().getZ() - st.getPoleZ(), nearbyGuest.getLocation().getX() - st.getPoleX());
                    double angleDiff = Math.abs(normalizeAngleRad(guestAngle - dancer.angleRad));
                    if (angleDiff < 0.85) {
                        baseSpeed *= 0.62; // Linger longer facing audience!
                    }
                }
                dancer.angleRad += dancer.orbitDir * baseSpeed;
                double radiusPulse = st.getOrbitRadius() + 0.11 * Math.sin(dancer.animTick * 0.12);
                double desiredX = st.getPoleX() + Math.cos(dancer.angleRad) * radiusPulse;
                double desiredZ = st.getPoleZ() + Math.sin(dancer.angleRad) * radiusPulse;

                dancer.currentX += (desiredX - dancer.currentX) * 0.35;
                dancer.currentZ += (desiredZ - dancer.currentZ) * 0.35;
                dancer.currentY += (st.getFloorY() - dancer.currentY) * 0.4;

                long beatTick = dancer.animTick % 32L;
                boolean dip = (beatTick >= 6 && beatTick <= 10) || (beatTick >= 22 && beatTick <= 26);
                setDancerCrouching(dancer, dip);
                if ((beatTick == 4 || beatTick == 20) && dancer.npc.getEntity() instanceof Player np) {
                    try {
                        if (beatTick == 4) np.swingMainHand();
                        else np.swingOffHand();
                    } catch (Throwable ignored) {}
                }

                Location curSpot = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);
                if (nearbyGuest != null) {
                    float yawToGuest = computeHorizontalYaw(curSpot, nearbyGuest.getEyeLocation());
                    float pitchToGuest = computeVerticalPitch(curSpot.clone().add(0, 1.55, 0), nearbyGuest.getEyeLocation());
                    // Glance coyly over shoulder & back toward guest
                    float swayYaw = (float) (Math.sin(dancer.animTick * 0.09) * 26.0);
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, yawToGuest + swayYaw, 11.0f);
                    dancer.smoothPitch = approachAngle(dancer.smoothPitch, Math.max(-18f, Math.min(18f, pitchToGuest)), 6.0f);
                } else {
                    float tangentYaw = (float) Math.toDegrees(dancer.angleRad + (dancer.orbitDir > 0 ? Math.PI * 0.5 : -Math.PI * 0.5)) - 90f;
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, tangentYaw, 10.0f);
                    dancer.smoothPitch = approachAngle(dancer.smoothPitch, (float) (Math.sin(dancer.animTick * 0.08) * 8.0), 5.0f);
                }

                if (dancer.animTick % 16L == 0L) {
                    w.spawnParticle(Particle.NOTE, curSpot.clone().add(0, 1.95, 0), 1, 0.25, 0.15, 0.25, 1.0);
                }

                if (stateElapsed >= dancer.stateDurationMs) {
                    dancer.orbitDir = rng.nextBoolean() ? 1 : -1;
                    long climbDur = 4200L + rng.nextInt(1400);
                    transitionState(dancer, ChoreoState.POLE_CLIMB_SPIRAL, now, climbDur);
                }
            }

            case POLE_CLIMB_SPIRAL -> {
                double t = Math.min(1.0, (double) stateElapsed / Math.max(1000L, dancer.stateDurationMs));
                // Smooth two-tier climb with slight expressive hip hesitation mid-pole!
                double smooth = t * t * (3.0 - 2.0 * t);
                double hesitate = Math.sin(t * Math.PI * 2.0) * 0.04;
                double progress = Math.max(0.0, Math.min(1.0, smooth + hesitate * (1.0 - t)));

                double climbSpan = st.getMaxClimbFootY() - st.getFloorY();
                dancer.currentY = st.getFloorY() + climbSpan * progress;

                double spinRate = 0.085 + 0.035 * Math.sin(t * Math.PI);
                dancer.angleRad += dancer.orbitDir * spinRate;
                double gripRadius = Math.max(0.40, st.getOrbitRadius() - 0.10);
                dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * gripRadius;
                dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * gripRadius;

                boolean midPause = (t > 0.44 && t < 0.53);
                setDancerCrouching(dancer, midPause);
                if (dancer.animTick % 7L == 0L && dancer.npc.getEntity() instanceof Player np) {
                    try {
                        if ((dancer.animTick / 7L) % 2L == 0L) np.swingMainHand();
                        else np.swingOffHand();
                    } catch (Throwable ignored) {}
                }

                Location curSpot = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);
                if (nearbyGuest != null && (dancer.animTick % 40L < 22L)) {
                    float yawLook = computeHorizontalYaw(curSpot, nearbyGuest.getEyeLocation());
                    float pitchLook = computeVerticalPitch(curSpot.clone().add(0, 1.55, 0), nearbyGuest.getEyeLocation());
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, yawLook, 12.0f);
                    dancer.smoothPitch = approachAngle(dancer.smoothPitch, Math.max(-15f, Math.min(35f, pitchLook)), 7.0f);
                } else {
                    float inwardPoleYaw = computeHorizontalYaw(curSpot, new Location(w, st.getPoleX(), curSpot.getY(), st.getPoleZ()));
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, inwardPoleYaw, 14.0f);
                    dancer.smoothPitch = approachAngle(dancer.smoothPitch, -14.0f, 6.0f);
                }

                if (dancer.animTick % 3L == 0L) {
                    spawnStyleSparkle(w, st.getStyle(), curSpot.clone().add(0, 0.45, 0));
                }

                if (t >= 1.0) {
                    transitionState(dancer, ChoreoState.APEX_SUSPEND_FLIRT, now, 3000L + rng.nextInt(1200));
                }
            }

            case APEX_SUSPEND_FLIRT -> {
                double peakY = st.getMaxClimbFootY();
                double hoverBob = Math.sin(dancer.animTick * 0.16) * 0.08;
                dancer.currentY = peakY + hoverBob;
                dancer.angleRad += dancer.orbitDir * 0.036;
                double apexR = Math.max(0.42, st.getOrbitRadius() - 0.06);
                dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * apexR;
                dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * apexR;

                boolean tuckPose = stateElapsed > 900L && stateElapsed < 1750L;
                setDancerCrouching(dancer, tuckPose);

                Location curSpot = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);
                if (nearbyGuest != null) {
                    float yawDown = computeHorizontalYaw(curSpot, nearbyGuest.getEyeLocation());
                    float pitchDown = computeVerticalPitch(curSpot.clone().add(0, 1.55, 0), nearbyGuest.getEyeLocation());
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, yawDown, 13.0f);
                    dancer.smoothPitch = approachAngle(dancer.smoothPitch, Math.max(10f, Math.min(42f, pitchDown)), 8.0f);

                    // Blow a sparkling kiss straight toward guest at apex midpoint!
                    if (dancer.animTick % 30L == 10L) {
                        if (dancer.npc.getEntity() instanceof Player np) {
                            try { np.swingOffHand(); } catch (Throwable ignored) {}
                        }
                        spawnBlownKissTrail(w, curSpot.clone().add(0, 1.55, 0), nearbyGuest.getEyeLocation());
                    }
                } else {
                    float outwardYaw = computeHorizontalYaw(new Location(w, st.getPoleX(), curSpot.getY(), st.getPoleZ()), curSpot);
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, outwardYaw, 10.0f);
                    dancer.smoothPitch = approachAngle(dancer.smoothPitch, 18.0f, 6.0f);
                }

                if (dancer.animTick % 6L == 0L) {
                    w.spawnParticle(Particle.HEART, curSpot.clone().add(0, 1.75, 0), 1, 0.25, 0.15, 0.25, 0.01);
                }

                if (stateElapsed >= dancer.stateDurationMs) {
                    setDancerCrouching(dancer, false);
                    transitionState(dancer, ChoreoState.HELIX_DROP, now, 2400L + rng.nextInt(600));
                }
            }

            case HELIX_DROP -> {
                double t = Math.min(1.0, (double) stateElapsed / Math.max(800L, dancer.stateDurationMs));
                // Dynamic fast corkscrew drop then cushioned velvet floor landing
                double easeDrop = (t < 0.85) ? Math.pow(t / 0.85, 1.35) : 1.0;
                double dropSpan = st.getMaxClimbFootY() - st.getFloorY();
                dancer.currentY = st.getMaxClimbFootY() - dropSpan * easeDrop;

                double spinSpeed = (t < 0.85) ? (0.14 + 0.11 * Math.sin(t * Math.PI)) : 0.03;
                dancer.angleRad += dancer.orbitDir * spinSpeed;
                double dropR = st.getOrbitRadius() + (t >= 0.85 ? 0.12 : -0.05);
                dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * dropR;
                dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * dropR;

                boolean dramaticLandingSplit = (t >= 0.84);
                setDancerCrouching(dancer, dramaticLandingSplit);
                Location curSpot = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);

                if (t < 0.85) {
                    float spinLookYaw = (float) Math.toDegrees(dancer.angleRad) + 45f;
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, spinLookYaw, 28.0f);
                    dancer.smoothPitch = approachAngle(dancer.smoothPitch, 16.0f, 8.0f);
                    if (dancer.animTick % 2L == 0L) {
                        spawnStyleSparkle(w, st.getStyle(), curSpot.clone().add(0, 0.35, 0));
                    }
                } else {
                    if (stateElapsed >= dancer.stateDurationMs - 220 && dancer.animTick % 6L == 0L) {
                        w.spawnParticle(Particle.END_ROD, curSpot.clone().add(0, 0.2, 0), 4, 0.35, 0.08, 0.35, 0.02);
                    }
                    if (nearbyGuest != null) {
                        float yawEnd = computeHorizontalYaw(curSpot, nearbyGuest.getEyeLocation());
                        dancer.smoothYaw = approachAngle(dancer.smoothYaw, yawEnd, 18.0f);
                        dancer.smoothPitch = approachAngle(dancer.smoothPitch, -8.0f, 8.0f);
                    }
                }

                if (t >= 1.0) {
                    setDancerCrouching(dancer, false);
                    dancer.orbitDir = -dancer.orbitDir;
                    transitionState(dancer, ChoreoState.FLOOR_PROWL, now, 4800L + rng.nextInt(1800));
                }
            }

            case TEASE_WINK -> {
                Player focus = dancer.focusPlayerUuid != null ? Bukkit.getPlayer(dancer.focusPlayerUuid) : nearbyGuest;
                Location curSpot = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);
                if (focus != null && focus.isOnline() && focus.getWorld().equals(w)) {
                    double desiredAng = Math.atan2(focus.getLocation().getZ() - st.getPoleZ(), focus.getLocation().getX() - st.getPoleX());
                    dancer.angleRad = approachAngleRad(dancer.angleRad, desiredAng, 0.11);
                    double radius = st.getOrbitRadius() + 0.18;
                    double targetX = st.getPoleX() + Math.cos(dancer.angleRad) * radius;
                    double targetZ = st.getPoleZ() + Math.sin(dancer.angleRad) * radius;
                    dancer.currentX += (targetX - dancer.currentX) * 0.28;
                    dancer.currentZ += (targetZ - dancer.currentZ) * 0.28;
                    dancer.currentY += (st.getFloorY() - dancer.currentY) * 0.35;

                    float yawFace = computeHorizontalYaw(curSpot, focus.getEyeLocation());
                    float pitchFace = computeVerticalPitch(curSpot.clone().add(0, 1.55, 0), focus.getEyeLocation());
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, yawFace, 15.0f);
                    dancer.smoothPitch = approachAngle(dancer.smoothPitch, Math.max(-18f, Math.min(20f, pitchFace)), 9.0f);
                }

                boolean curtsy = stateElapsed > 450L && stateElapsed < 900L;
                setDancerCrouching(dancer, curtsy);
                if (stateElapsed > 350L && stateElapsed < 420L && dancer.npc.getEntity() instanceof Player np) {
                    try { np.swingOffHand(); } catch (Throwable ignored) {}
                }

                if (dancer.syncPartnerKey != null) {
                    ActiveDancer incoming = activeGuestPartners.get(dancer.syncPartnerKey);
                    if (incoming == null || !isDoorWalkState(incoming.state)) {
                        setDancerCrouching(dancer, false);
                        dancer.syncPartnerKey = null;
                        dancer.encoreLockUntilMs = 0L;
                        dancer.dualEncoreSlot = -1;
                        transitionState(dancer, ChoreoState.FLOOR_PROWL, now, 4500L);
                        break;
                    }
                }

                if (stateElapsed >= dancer.stateDurationMs) {
                    setDancerCrouching(dancer, false);
                    dancer.syncPartnerKey = null;
                    dancer.encoreLockUntilMs = 0L;
                    dancer.dualEncoreSlot = -1;
                    transitionState(dancer, ChoreoState.FLOOR_PROWL, now, 4500L);
                }
            }

            case DUET_POLE_SYNC -> {
                ActiveDancer partner = resolveSyncPartner(dancer);
                if (stateElapsed > 1200L && (partner == null || partner.npc == null || !partner.npc.isSpawned()
                        || (partner.state != ChoreoState.DUET_POLE_SYNC && partner.state != ChoreoState.ENCORE_SHOW))) {
                    setDancerCrouching(dancer, false);
                    dancer.syncPartnerKey = null;
                    dancer.dualEncoreSlot = -1;
                    if (dancer.duetGuestPartner) {
                        exitGuestPartnerGracefully(dancer);
                        return;
                    }
                    transitionState(dancer, ChoreoState.FLOOR_PROWL, now, 4800L);
                    break;
                }

                double climbSpan = st.getMaxClimbFootY() - st.getFloorY();
                double duetWave = (Math.sin(globalTickCount * 0.10) + 1.0) * 0.5;
                double targetY = st.getFloorY() + climbSpan * duetWave;
                boolean samePolePair = partner != null && partner.station.getId().equals(st.getId());
                boolean isSecondarySide = dancer.duetGuestPartner
                        || dancer.dualEncoreSlot == 1
                        || (samePolePair && dancer.npc != null && partner.npc != null && dancer.npc.getId() > partner.npc.getId());
                double phaseOffset = samePolePair
                        ? (isSecondarySide ? Math.PI : 0.0)
                        : (dancer.orbitDir > 0 ? 0.0 : Math.PI * 0.5);
                dancer.angleRad = ((globalTickCount * 0.11) + phaseOffset) % (Math.PI * 2.0);
                double r = samePolePair ? Math.max(0.84, st.getOrbitRadius() + 0.30) : st.getOrbitRadius();
                double targetX = st.getPoleX() + Math.cos(dancer.angleRad) * r;
                double targetZ = st.getPoleZ() + Math.sin(dancer.angleRad) * r;
                if (stateElapsed < 500L) {
                    dancer.currentX += (targetX - dancer.currentX) * 0.42;
                    dancer.currentY += (targetY - dancer.currentY) * 0.42;
                    dancer.currentZ += (targetZ - dancer.currentZ) * 0.42;
                } else {
                    dancer.currentX = targetX;
                    dancer.currentY = targetY;
                    dancer.currentZ = targetZ;
                }

                boolean syncCrouch = (globalTickCount % 28L) >= 18L && (globalTickCount % 28L) <= 23L;
                setDancerCrouching(dancer, syncCrouch);
                Location curSpot = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);

                if (partner != null && partner.npc != null && partner.npc.isSpawned() && partner.npc.getEntity() != null) {
                    Location pLoc = partner.npc.getEntity().getLocation();
                    if ((globalTickCount % 40L) < 20L) {
                        dancer.smoothYaw = approachAngle(dancer.smoothYaw, computeHorizontalYaw(curSpot, pLoc), 18.0f);
                        dancer.smoothPitch = approachAngle(dancer.smoothPitch, computeVerticalPitch(curSpot.clone().add(0, 1.55, 0), pLoc.clone().add(0, 1.55, 0)), 10.0f);
                    } else if (nearbyGuest != null) {
                        dancer.smoothYaw = approachAngle(dancer.smoothYaw, computeHorizontalYaw(curSpot, nearbyGuest.getEyeLocation()), 16.0f);
                        dancer.smoothPitch = approachAngle(dancer.smoothPitch, 8.0f, 8.0f);
                    }
                    if (!dancer.duetGuestPartner && globalTickCount % 16L == 0L) {
                        spawnBlownKissTrail(w, curSpot.clone().add(0, 1.65, 0), pLoc.clone().add(0, 1.65, 0));
                    }
                } else if (nearbyGuest != null) {
                    dancer.smoothYaw = approachAngle(dancer.smoothYaw, computeHorizontalYaw(curSpot, nearbyGuest.getEyeLocation()), 16.0f);
                }

                if (dancer.animTick % 9L == 0L && dancer.npc.getEntity() instanceof Player np) {
                    try {
                        if ((dancer.animTick / 9L) % 2L == 0L) np.swingMainHand();
                        else np.swingOffHand();
                    } catch (Throwable ignored) {}
                }
                if (dancer.animTick % 3L == 0L) {
                    spawnStyleSparkle(w, st.getStyle(), curSpot.clone().add(0, 0.55, 0));
                }

                if (stateElapsed >= dancer.stateDurationMs) {
                    setDancerCrouching(dancer, false);
                    dancer.syncPartnerKey = null;
                    dancer.dualEncoreSlot = -1;
                    if (dancer.duetGuestPartner) {
                        exitGuestPartnerGracefully(dancer);
                        return;
                    }
                    transitionState(dancer, ChoreoState.FLOOR_PROWL, now, 4800L);
                }
            }

            case ENCORE_SHOW -> {
                // Player-commanded Encore choreography (supports single OR lockstep dual-dancer on same pole!)
                EncoreMove move = dancer.activeEncoreMove != null ? dancer.activeEncoreMove : EncoreMove.REVERSE_HELIX;
                double t = Math.min(1.0, (double) stateElapsed / Math.max(1000L, dancer.stateDurationMs));
                double climbSpan = st.getMaxClimbFootY() - st.getFloorY();
                Location curSpot = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ);
                boolean dualSync = dancer.dualEncoreSlot >= 0;
                double dualOff = (dancer.dualEncoreSlot == 1) ? Math.PI : 0.0;
                long syncStep = stateElapsed / 50L;

                switch (move) {
                    case REVERSE_HELIX -> {
                        dancer.currentY = st.getFloorY() + climbSpan * Math.sin(t * Math.PI * 0.5);
                        if (dualSync) {
                            dancer.angleRad = (-(t * Math.PI * 4.2) + dualOff + Math.PI * 6.0) % (Math.PI * 2.0);
                        } else {
                            dancer.angleRad -= dancer.orbitDir * (0.14 + 0.06 * Math.sin(t * Math.PI));
                        }
                        double r = dualSync ? Math.max(0.82, st.getOrbitRadius() + 0.28) : (st.getOrbitRadius() - 0.08);
                        dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * r;
                        dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * r;
                        setDancerCrouching(dancer, false);
                        float lookOut = computeHorizontalYaw(new Location(w, st.getPoleX(), curSpot.getY(), st.getPoleZ()), curSpot);
                        dancer.smoothYaw = approachAngle(dancer.smoothYaw, lookOut, 24.0f);
                        if (dancer.animTick % 2L == 0L) {
                            w.spawnParticle(Particle.END_ROD, curSpot.clone().add(0, 0.6, 0), 2, 0.25, 0.2, 0.25, 0.02);
                            w.spawnParticle(Particle.HEART, curSpot.clone().add(0, 1.5, 0), 1, 0.2, 0.15, 0.2, 0.01);
                        }
                    }
                    case APEX_KISS_DROP -> {
                        double segAng;
                        if (t < 0.35) {
                            double u = t / 0.35;
                            dancer.currentY = st.getFloorY() + climbSpan * u;
                            segAng = u * Math.PI * 2.2;
                            if (!dualSync) dancer.angleRad += dancer.orbitDir * 0.18;
                            setDancerCrouching(dancer, false);
                        } else if (t < 0.55) {
                            dancer.currentY = st.getMaxClimbFootY();
                            segAng = Math.PI * 2.2 + ((t - 0.35) / 0.20) * (Math.PI * 0.4);
                            if (!dualSync) dancer.angleRad += dancer.orbitDir * 0.04;
                            if (nearbyGuest != null && (dualSync ? (syncStep % 12L == 0L) : (dancer.animTick % 12L == 0L))) {
                                spawnBlownKissTrail(w, curSpot.clone().add(0, 1.55, 0), nearbyGuest.getEyeLocation());
                            }
                        } else {
                            double d = (t - 0.55) / 0.45;
                            dancer.currentY = st.getMaxClimbFootY() - climbSpan * Math.min(1.0, d * d);
                            segAng = Math.PI * 2.6 + d * (Math.PI * 3.8);
                            if (!dualSync) dancer.angleRad += dancer.orbitDir * 0.26;
                            setDancerCrouching(dancer, d > 0.82);
                        }
                        if (dualSync) dancer.angleRad = (segAng + dualOff) % (Math.PI * 2.0);
                        double r = dualSync ? Math.max(0.82, st.getOrbitRadius() + 0.28) : (st.getOrbitRadius() - 0.06);
                        dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * r;
                        dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * r;
                        dancer.smoothYaw = approachAngle(dancer.smoothYaw, (float) Math.toDegrees(dancer.angleRad), 28.0f);
                        if (dancer.animTick % 2L == 0L) spawnStyleSparkle(w, st.getStyle(), curSpot.clone().add(0, 0.5, 0));
                    }
                    case SLOW_TEASE -> {
                        if (dualSync) {
                            dancer.angleRad = ((t * Math.PI * 1.8) + dualOff) % (Math.PI * 2.0);
                        } else {
                            dancer.angleRad += dancer.orbitDir * 0.032;
                        }
                        double r = dualSync ? Math.max(0.86, st.getOrbitRadius() + 0.30) : (st.getOrbitRadius() + 0.18);
                        dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * r;
                        dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * r;
                        dancer.currentY = st.getFloorY() + Math.sin(t * Math.PI * 2) * 0.25 + 0.25;
                        setDancerCrouching(dancer, (dualSync ? (syncStep % 16L) : (dancer.animTick % 16L)) < 6L);
                        ActiveDancer partner = dualSync ? resolveSyncPartner(dancer) : null;
                        if (dualSync && partner != null && partner.npc != null && partner.npc.isSpawned() && partner.npc.getEntity() != null && (syncStep % 40L) < 16L) {
                            Location pLoc = partner.npc.getEntity().getLocation();
                            dancer.smoothYaw = approachAngle(dancer.smoothYaw, computeHorizontalYaw(curSpot, pLoc), 16.0f);
                            dancer.smoothPitch = approachAngle(dancer.smoothPitch, 0.0f, 6.0f);
                        } else if (nearbyGuest != null) {
                            dancer.smoothYaw = approachAngle(dancer.smoothYaw, computeHorizontalYaw(curSpot, nearbyGuest.getEyeLocation()), 15.0f);
                            dancer.smoothPitch = approachAngle(dancer.smoothPitch, -6.0f, 6.0f);
                        }
                        if (dancer.animTick % 5L == 0L) w.spawnParticle(Particle.HEART, curSpot.clone().add(0, 1.7, 0), 1, 0.2, 0.1, 0.2, 0.01);
                    }
                    case CHAMPAGNE_HALO -> {
                        if (t < 0.22) {
                            dancer.currentY = st.getFloorY() + climbSpan * (t / 0.22);
                        } else if (t < 0.86) {
                            dancer.currentY = st.getMaxClimbFootY() - Math.sin((t - 0.22) * 8.0) * 0.28;
                        } else {
                            dancer.currentY = st.getMaxClimbFootY() - climbSpan * ((t - 0.86) / 0.14);
                        }
                        if (dualSync) {
                            dancer.angleRad = ((t * Math.PI * 6.0) + dualOff) % (Math.PI * 2.0);
                        } else {
                            dancer.angleRad += dancer.orbitDir * 0.20;
                        }
                        double haloR = st.getOrbitRadius() + (t > 0.22 && t < 0.86 ? (dualSync ? 0.42 : 0.34) : (dualSync ? 0.12 : -0.04));
                        dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * haloR;
                        dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * haloR;
                        setDancerCrouching(dancer, t > 0.35 && t < 0.72 && ((dualSync ? (syncStep % 14L) : (dancer.animTick % 14L)) < 5L));
                        dancer.smoothYaw = approachAngle(dancer.smoothYaw, (float) Math.toDegrees(dancer.angleRad) + 90f, 26.0f);
                        if (dancer.animTick % 2L == 0L) {
                            w.spawnParticle(Particle.END_ROD, curSpot.clone().add(0, 0.2, 0), 2, 0.28, 0.22, 0.28, 0.02);
                            try {
                                w.spawnParticle(Particle.DUST, curSpot.clone().add(0, 1.1, 0), 3, 0.35, 0.25, 0.35,
                                        new Particle.DustOptions(Color.fromRGB(250, 204, 21), 1.15f));
                            } catch (Throwable ignored) {}
                        }
                    }
                    case TWIN_STAGE_DUET -> {
                        double syncWave = dualSync
                                ? (Math.sin(t * Math.PI * 3.0) + 1.0) * 0.5
                                : (Math.sin(globalTickCount * 0.11) + 1.0) * 0.5;
                        dancer.currentY = st.getFloorY() + climbSpan * syncWave;
                        double baseAng = dualSync ? (t * Math.PI * 5.0) : (globalTickCount * 0.12);
                        dancer.angleRad = (baseAng + (dualSync ? dualOff : (dancer.duetGuestPartner ? Math.PI : 0.0))) % (Math.PI * 2.0);
                        double r = dualSync ? Math.max(0.84, st.getOrbitRadius() + 0.30) : (st.getOrbitRadius() + 0.16);
                        dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * r;
                        dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * r;
                        long cStep = dualSync ? syncStep : globalTickCount;
                        setDancerCrouching(dancer, (cStep % 26L) >= 17L && (cStep % 26L) <= 22L);
                        dancer.smoothYaw = approachAngle(dancer.smoothYaw, (float) Math.toDegrees(dancer.angleRad) + 90f, 22.0f);
                        if (dancer.animTick % 3L == 0L) {
                            w.spawnParticle(Particle.HEART, curSpot.clone().add(0, 1.75, 0), 2, 0.25, 0.15, 0.25, 0.02);
                            spawnStyleSparkle(w, st.getStyle(), curSpot.clone().add(0, 0.55, 0));
                        }
                        if (dancer.animTick % 10L == 0L && dancer.npc.getEntity() instanceof Player np) {
                            try { np.swingOffHand(); } catch (Throwable ignored) {}
                        }
                    }
                    case TRIO_FINALE -> {
                        // Synchronized wave across all poles using globalTickCount (180° offset when sharing a pole)!
                        double syncWave = (Math.sin(globalTickCount * 0.09) + 1.0) * 0.5;
                        dancer.currentY = st.getFloorY() + climbSpan * syncWave;
                        dancer.angleRad = ((globalTickCount * 0.13) + dualOff) % (Math.PI * 2.0);
                        double r = dualSync ? (st.getOrbitRadius() + 0.18) : (st.getOrbitRadius() - 0.05);
                        dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * r;
                        dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * r;
                        setDancerCrouching(dancer, syncWave < 0.08);
                        dancer.smoothYaw = approachAngle(dancer.smoothYaw, (float) Math.toDegrees(dancer.angleRad) + 90f, 25.0f);
                        if (dancer.animTick % 2L == 0L) {
                            w.spawnParticle(Particle.FIREWORK, curSpot.clone().add(0, 1.4, 0), 2, 0.35, 0.4, 0.35, 0.03);
                            spawnStyleSparkle(w, st.getStyle(), curSpot.clone().add(0, 0.6, 0));
                        }
                        if (dancer.animTick % 10L == 0L && dancer.npc.getEntity() instanceof Player np) {
                            try { np.swingMainHand(); } catch (Throwable ignored) {}
                        }
                    }
                }

                if (t >= 1.0) {
                    setDancerCrouching(dancer, false);
                    dancer.activeEncoreMove = null;
                    dancer.encoreLockUntilMs = 0L;
                    dancer.syncPartnerKey = null;
                    dancer.dualEncoreSlot = -1;
                    if (dancer.duetGuestPartner) {
                        exitGuestPartnerGracefully(dancer);
                        return;
                    }
                    transitionState(dancer, ChoreoState.FLOOR_PROWL, now, 5000L);
                }
            }

            case DOOR_EXITING_STAGE -> {
                Location npcLoc = dancer.npc.getEntity().getLocation();
                dancer.currentX = npcLoc.getX();
                dancer.currentY = npcLoc.getY();
                dancer.currentZ = npcLoc.getZ();
                Location outTarget = dancer.doorOutsideSpot;
                if (outTarget == null || dancer.doorMidpoint == null || dancer.doorSpawnSpot == null) {
                    finalizeOutgoingDoorSwap(dancer);
                    return;
                }
                double distOutSq = horizontalDistSq(npcLoc, outTarget);
                double distMidSq = horizontalDistSq(npcLoc, dancer.doorMidpoint);
                if (butlerService != null && dancer.doorStationId != null && !dancer.holdingDoorOpen
                        && (distOutSq <= 9.0 || distMidSq <= 10.5)) {
                    butlerService.acquireDancerDoorOpen(dancer.doorStationId, dancer.doorHolderKey);
                    dancer.holdingDoorOpen = true;
                }
                if (distOutSq <= 2.25 || distMidSq <= 5.0 || stateElapsed > 6_000L) {
                    if (butlerService != null && dancer.doorStationId != null && !dancer.holdingDoorOpen) {
                        butlerService.acquireDancerDoorOpen(dancer.doorStationId, dancer.doorHolderKey);
                        dancer.holdingDoorOpen = true;
                    }
                    dancer.state = ChoreoState.DOOR_ENTERING_BACKSTAGE;
                    dancer.stateEnteredAtMs = now;
                    dancer.stateDurationMs = 4000L;
                    dancer.lastNavProgressAtMs = now;
                    dancer.lastNavProgressLoc = npcLoc.clone();
                    dancer.npc.getNavigator().setTarget(dancer.doorSpawnSpot);
                } else {
                    if (!dancer.npc.getNavigator().isNavigating()) {
                        dancer.npc.getNavigator().setTarget(outTarget);
                    }
                    nudgeDancerWalkIfStalled(dancer, outTarget, now, 850L);
                }
                syncOverheadHolo(dancer, npcLoc, now);
                return;
            }

            case DOOR_ENTERING_BACKSTAGE -> {
                Location npcLoc = dancer.npc.getEntity().getLocation();
                dancer.currentX = npcLoc.getX();
                dancer.currentY = npcLoc.getY();
                dancer.currentZ = npcLoc.getZ();
                if (dancer.doorMidpoint == null || dancer.doorSpawnSpot == null || dancer.doorOutDir == null) {
                    finalizeOutgoingDoorSwap(dancer);
                    return;
                }
                double inwardProg = -((npcLoc.getX() - dancer.doorMidpoint.getX()) * dancer.doorOutDir.getX()
                        + (npcLoc.getZ() - dancer.doorMidpoint.getZ()) * dancer.doorOutDir.getZ());
                double distSpawnSq = horizontalDistSq(npcLoc, dancer.doorSpawnSpot);
                if (inwardProg >= 0.85 || distSpawnSq <= 2.25 || stateElapsed > 4000L) {
                    finalizeOutgoingDoorSwap(dancer);
                    return;
                }
                if (!dancer.npc.getNavigator().isNavigating()) {
                    dancer.npc.getNavigator().setTarget(dancer.doorSpawnSpot);
                }
                nudgeDancerWalkIfStalled(dancer, dancer.doorSpawnSpot, now, 750L);
                syncOverheadHolo(dancer, npcLoc, now);
                return;
            }

            case DOOR_EXITING_BACKSTAGE -> {
                Location npcLoc = dancer.npc.getEntity().getLocation();
                dancer.currentX = npcLoc.getX();
                dancer.currentY = npcLoc.getY();
                dancer.currentZ = npcLoc.getZ();
                if (dancer.doorMidpoint == null || dancer.doorOutsideSpot == null || dancer.doorOutDir == null) {
                    completeIncomingWalkToPole(dancer, now);
                    return;
                }
                if (stateElapsed >= 200L && !dancer.holdingDoorOpen && butlerService != null && dancer.doorStationId != null) {
                    double distMidSq = horizontalDistSq(npcLoc, dancer.doorMidpoint);
                    if (distMidSq <= 6.25 || stateElapsed > 2500L) {
                        butlerService.acquireDancerDoorOpen(dancer.doorStationId, dancer.doorHolderKey);
                        dancer.holdingDoorOpen = true;
                        dancer.npc.getNavigator().setTarget(dancer.doorOutsideSpot);
                    }
                }
                double outwardProg = ((npcLoc.getX() - dancer.doorMidpoint.getX()) * dancer.doorOutDir.getX()
                        + (npcLoc.getZ() - dancer.doorMidpoint.getZ()) * dancer.doorOutDir.getZ());
                if (outwardProg >= 1.20 || stateElapsed > 6000L) {
                    releaseHeldDoor(dancer);
                    Location poleRingTarget = new Location(w, st.getPoleX() + st.getOrbitRadius(), st.getFloorY(), st.getPoleZ());
                    dancer.doorInsideSpot = poleRingTarget;
                    dancer.state = ChoreoState.DOOR_WALKING_TO_POLE;
                    dancer.stateEnteredAtMs = now;
                    dancer.stateDurationMs = 10_000L;
                    dancer.lastNavProgressAtMs = now;
                    dancer.lastNavProgressLoc = npcLoc.clone();
                    dancer.npc.getNavigator().setTarget(poleRingTarget);
                } else {
                    Location target = dancer.holdingDoorOpen ? dancer.doorOutsideSpot : dancer.doorInsideSpot;
                    if (target != null && !dancer.npc.getNavigator().isNavigating()) {
                        dancer.npc.getNavigator().setTarget(target);
                    }
                    nudgeDancerWalkIfStalled(dancer, target != null ? target : dancer.doorOutsideSpot, now, 1500L);
                }
                syncOverheadHolo(dancer, npcLoc, now);
                return;
            }

            case DOOR_WALKING_TO_POLE -> {
                Location npcLoc = dancer.npc.getEntity().getLocation();
                dancer.currentX = npcLoc.getX();
                dancer.currentY = npcLoc.getY();
                dancer.currentZ = npcLoc.getZ();
                Location poleRingTarget = new Location(w, st.getPoleX() + Math.cos(dancer.angleRad) * st.getOrbitRadius(),
                        st.getFloorY(), st.getPoleZ() + Math.sin(dancer.angleRad) * st.getOrbitRadius());
                double distSq = horizontalDistSq(npcLoc, poleRingTarget);
                if (distSq <= 1.85 || stateElapsed > 9000L) {
                    completeIncomingWalkToPole(dancer, now);
                    return;
                }
                if (!dancer.npc.getNavigator().isNavigating()) {
                    dancer.npc.getNavigator().setTarget(poleRingTarget);
                }
                nudgeDancerWalkIfStalled(dancer, poleRingTarget, now, 1800L);
                if (dancer.animTick % 8L == 0L) {
                    w.spawnParticle(Particle.HEART, npcLoc.clone().add(0, 1.9, 0), 1, 0.2, 0.1, 0.2, 0.01);
                }
                syncOverheadHolo(dancer, npcLoc, now);
                return;
            }
        }

        if (dancer.floorPhysicsMode || isDoorWalkState(dancer.state)) {
            syncOverheadHolo(dancer, dancer.npc.getEntity().getLocation(), now);
            return;
        }

        // Apply final smooth transform + sync non-passenger overhead hologram
        Location finalLoc = new Location(w, dancer.currentX, dancer.currentY, dancer.currentZ, dancer.smoothYaw, dancer.smoothPitch);
        dancer.npc.teleport(finalLoc, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN);
        Entity ent = dancer.npc.getEntity();
        if (ent != null) {
            try { ent.setRotation(dancer.smoothYaw, dancer.smoothPitch); } catch (Throwable ignored) {}
        }
        syncOverheadHolo(dancer, finalLoc, now);
    }

    private void transitionState(ActiveDancer dancer, ChoreoState next, long now, long durationMs) {
        dancer.lastMajorMove = dancer.state;
        dancer.state = next;
        dancer.stateEnteredAtMs = now;
        dancer.stateDurationMs = durationMs;
        dancer.startY = dancer.currentY;
    }

    private void setDancerCrouching(ActiveDancer dancer, boolean crouch) {
        if (dancer.crouching == crouch) return;
        dancer.crouching = crouch;
        if (dancer.npc != null && dancer.npc.isSpawned() && dancer.npc.getEntity() instanceof Player np) {
            try {
                np.setSneaking(crouch);
                if (crouch) PlayerAnimation.SNEAK.play(np);
                else PlayerAnimation.STOP_SNEAKING.play(np);
            } catch (Throwable ignored) {}
        }
    }

    // =========================================================================
    // Dropped Casino Chip Detection & Pickup Dispatch
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        if (poleStations.isEmpty()) return;
        Item drop = event.getItemDrop();
        ItemStack stack = drop.getItemStack();
        if (!isVegasChip(stack)) return;

        Player dropper = event.getPlayer();
        Location dropLoc = dropper.getLocation();
        ActiveDancer closest = findClosestLoadedDancer(dropLoc, chipPickupRadius + 3.0);
        if (closest == null) return;

        // Prevent bystanders or accidental re-pickup before performer reaches it
        drop.setPickupDelay(85);
        claimedChipThrowers.put(drop.getUniqueId(), dropper.getUniqueId());
    }

    private void scanGroundChipsForDancers() {
        long now = System.currentTimeMillis();
        for (ActiveDancer dancer : activeByPoleId.values()) {
            PoleStation st = dancer.station;
            World w = Bukkit.getWorld(st.getWorldName());
            if (w == null) continue;
            if (isAutoChoreoBusy(dancer, now)) {
                continue;
            }

            Location center = new Location(w, st.getPoleX(), st.getFloorY() + 0.5, st.getPoleZ());
            Item bestChip = null;
            double bestDistSq = chipPickupRadius * chipPickupRadius;

            for (Entity e : w.getNearbyEntities(center, chipPickupRadius, 3.5, chipPickupRadius)) {
                if (!(e instanceof Item item) || !item.isValid() || item.isDead()) continue;
                if (!isVegasChip(item.getItemStack())) continue;
                String otherClaim = claimedChipDancers.get(item.getUniqueId());
                if (otherClaim != null && !otherClaim.equals(st.getId())) continue;
                if (item.getTicksLived() < 3) continue; // Let item touch down cleanly near stage

                double dSq = horizontalDistSq(center, item.getLocation());
                if (dSq <= bestDistSq) {
                    bestDistSq = dSq;
                    bestChip = item;
                }
            }

            if (bestChip != null) {
                assignChipDashToDancer(dancer, bestChip);
            }
        }
    }

    private void assignChipDashToDancer(ActiveDancer dancer, Item chipEntity) {
        claimedChipDancers.put(chipEntity.getUniqueId(), dancer.station.getId());
        dancer.targetChipEntityUuid = chipEntity.getUniqueId();
        dancer.targetChipLoc = chipEntity.getLocation().clone();
        UUID thrower = claimedChipThrowers.get(chipEntity.getUniqueId());
        if (thrower == null && chipEntity.getThrower() != null) {
            thrower = chipEntity.getThrower();
        }
        dancer.tipperPlayerUuid = thrower;
        setDancerCrouching(dancer, false);
        transitionState(dancer, ChoreoState.CHIP_DASH, System.currentTimeMillis(), 5000L);
    }

    // =========================================================================
    // Proximity Flirty Greetings
    // =========================================================================

    private void tickProximityFlirtGreetings(long now) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline()) continue;
            UUID uid = player.getUniqueId();
            Long gUntil = globalFlirtCooldown.get(uid);
            if (gUntil != null && now < gUntil) continue;

            Location pLoc = player.getLocation();
            ActiveDancer closest = findClosestLoadedDancer(pLoc, proximityFlirtRadius);
            if (closest == null) continue;
            if (closest.state == ChoreoState.CHIP_DASH || closest.state == ChoreoState.CHIP_CROUCH_PICKUP
                    || isDoorWalkState(closest.state)) {
                continue;
            }

            // Check VIP Club restriction smoothly
            if (closest.station.getStyle().isVipOnly() && vipService != null && !vipService.isAuthorized(player)) {
                continue;
            }

            String pairKey = uid + ":" + closest.getDancerStatsKey();
            Long pUntil = perDancerFlirtCooldown.get(pairKey);
            if (pUntil != null && now < pUntil) continue;

            globalFlirtCooldown.put(uid, now + globalFlirtCooldownMs);
            perDancerFlirtCooldown.put(pairKey, now + proximityFlirtCooldownMs);

            String line = pickContextualFlirtLine(player, closest);
            String formattedSpeaker = closest.station.getStyle().hexColor()
                    + ChatColor.stripColor(ColorUtil.colorize(closest.getActiveDisplayName()))
                    + ": &#FBCFE8";
            DCMessage.sendGeneral(player, formattedSpeaker + line);
            player.playSound(pLoc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.55f, 1.4f);

            // Switch dancer momentarily into flirt wink if prowling floor
            if (closest.state == ChoreoState.FLOOR_PROWL) {
                closest.focusPlayerUuid = uid;
                transitionState(closest, ChoreoState.TEASE_WINK, now, 2400L);
            }
            Location dancerLoc = closest.npc.getEntity().getLocation();
            spawnBlownKissTrail(player.getWorld(), dancerLoc.clone().add(0, 1.55, 0), player.getEyeLocation());
        }
    }

    private String pickContextualFlirtLine(Player player, ActiveDancer dancer) {
        double heldChipVal = getHeldVegasChipValue(player);
        List<String> pool;
        if (heldChipVal > 0.0) {
            pool = linesChipInHand;
        } else if (player.getUniqueId().equals(topMuseUuid)) {
            pool = linesMuse;
        } else if (dancer.station.getStyle().isVipOnly() || (vipService != null && vipService.isAuthorized(player))) {
            pool = linesVip;
        } else {
            pool = linesGeneral;
        }
        if (pool.isEmpty()) pool = linesGeneral;

        String prev = lastFlirtLineByPlayer.get(player.getUniqueId());
        String picked = pool.get(rng.nextInt(pool.size()));
        if (pool.size() > 1 && picked.equals(prev)) {
            picked = pool.get((pool.indexOf(picked) + 1) % pool.size());
        }
        lastFlirtLineByPlayer.put(player.getUniqueId(), picked);
        return applyLinePlaceholders(picked, player, heldChipVal);
    }

    private String applyLinePlaceholders(String raw, Player player, double chipVal) {
        String salutation = resolveClubFlirtSalutation(player);
        return raw.replace("%player%", player.getName())
                .replace("%honorific%", salutation)
                .replace("%held%", formatMoney(chipVal))
                .replace("%tip%", formatMoney(chipVal));
    }

    // =========================================================================
    // Tipping Rewards, Patron Discounts & Keepsakes
    // =========================================================================

    public void processGuiChipTip(Player player, ActiveDancer dancer, double tipValue, int amount) {
        if (player == null || !player.isOnline() || dancer == null || tipValue <= 0.0) return;
        long now = System.currentTimeMillis();
        dancer.tipperPlayerUuid = player.getUniqueId();
        dancer.focusPlayerUuid = player.getUniqueId();
        dancer.lastEngagedAtMs = now;
        setDancerCrouching(dancer, true);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (dancer.npc != null && dancer.npc.isSpawned()) {
                setDancerCrouching(dancer, false);
                dancer.tempOverheadText = "&#FACC15♥ ᴛʜᴀɴᴋ ʏᴏᴜ +$" + formatMoney(tipValue) + " ♥";
                dancer.tempOverheadUntilMs = System.currentTimeMillis() + 3000L;
                if (dancer.state != ChoreoState.DUET_POLE_SYNC && dancer.state != ChoreoState.ENCORE_SHOW) {
                    transitionState(dancer, ChoreoState.TIP_CELEBRATION, System.currentTimeMillis(), 1800L);
                }
            }
        }, 7L);
        awardTipRewards(player, dancer, tipValue, amount, false);
    }

    public @Nullable ActiveDancer getCoDancerOnSamePole(@Nullable ActiveDancer dancer) {
        if (dancer == null) return null;
        String poleId = dancer.station.getId();
        for (ActiveDancer other : activeByPoleId.values()) {
            if (other != dancer && other.station.getId().equals(poleId)
                    && other.npc != null && other.npc.isSpawned() && !isDoorWalkState(other.state)) {
                return other;
            }
        }
        for (ActiveDancer other : activeGuestPartners.values()) {
            if (other != dancer && other.station.getId().equals(poleId)
                    && other.npc != null && other.npc.isSpawned() && !isDoorWalkState(other.state)) {
                return other;
            }
        }
        return null;
    }

    public boolean hasCoDancerOnSamePole(@Nullable ActiveDancer dancer) {
        return getCoDancerOnSamePole(dancer) != null;
    }

    public double getEffectiveEncoreCost(EncoreMove move, boolean dualOnPole) {
        if (move == null) return 0.0;
        return dualOnPole ? move.chipCost() * 2.0 : move.chipCost();
    }

    public boolean isEligibleForMuseFree(UUID playerUid, EncoreMove move, boolean dualOnPole) {
        return playerUid != null && playerUid.equals(topMuseUuid) && getEffectiveEncoreCost(move, dualOnPole) <= 1000.0;
    }

    public boolean isEligibleForCreditFree(UUID playerUid, EncoreMove move, boolean dualOnPole) {
        return playerUid != null && getEffectiveEncoreCost(move, dualOnPole) <= 4000.0 && getEncoreCredits(playerUid) > 0;
    }

    private static boolean isSingleDancerRequestLocked(@Nullable ActiveDancer dancer, long now) {
        if (dancer == null) return false;
        if (dancer.state == ChoreoState.ENCORE_SHOW
                || dancer.state == ChoreoState.CHIP_DASH
                || dancer.state == ChoreoState.CHIP_CROUCH_PICKUP
                || isDoorWalkState(dancer.state)) {
            return true;
        }
        if (dancer.state == ChoreoState.TEASE_WINK && dancer.syncPartnerKey != null) {
            return true;
        }
        return dancer.state != ChoreoState.DUET_POLE_SYNC && now < dancer.encoreLockUntilMs;
    }

    /**
     * Player-facing lock check for purchasing Encore Moves (ambient {@code DUET_POLE_SYNC} stays open for 2x dual requests!).
     */
    public boolean isMoveLocked(ActiveDancer dancer, long now) {
        if (dancer == null) return false;
        if (isSingleDancerRequestLocked(dancer, now)) return true;
        ActiveDancer co = getCoDancerOnSamePole(dancer);
        return co != null && isSingleDancerRequestLocked(co, now);
    }

    /**
     * Internal busy check for automatic shifts / auto-duets / ground chip dashes.
     */
    private boolean isAutoChoreoBusy(@Nullable ActiveDancer dancer, long now) {
        if (dancer == null) return false;
        if (isMoveLocked(dancer, now)) return true;
        if (dancer.state == ChoreoState.DUET_POLE_SYNC || dancer.state == ChoreoState.TEASE_WINK) {
            return true;
        }
        return hasCoDancerOnSamePole(dancer);
    }

    public boolean triggerEncoreRequest(Player player, ActiveDancer dancer, EncoreMove move) {
        if (player == null || !player.isOnline() || dancer == null || move == null) return false;
        long now = System.currentTimeMillis();
        ActiveDancer coPartner = getCoDancerOnSamePole(dancer);
        boolean dualOnPole = (coPartner != null);
        ActiveDancer host = dancer.duetGuestPartner && coPartner != null ? coPartner : dancer;
        ActiveDancer secondary = dualOnPole ? (host == dancer ? coPartner : dancer) : null;
        String dName = dualOnPole
                ? ChatColor.stripColor(ColorUtil.colorize(host.getActiveDisplayName()))
                + " & " + ChatColor.stripColor(ColorUtil.colorize(secondary.getActiveDisplayName()))
                : ChatColor.stripColor(ColorUtil.colorize(dancer.getActiveDisplayName()));

        // Safety Lock 1: Performer (or her co-star on the pole) busy or Encore currently ongoing!
        if (isMoveLocked(dancer, now)) {
            long rem = Math.max(1L, Math.max(dancer.getEncoreRemainingSeconds(),
                    coPartner != null ? coPartner.getEncoreRemainingSeconds() : 0L));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.95f);
            EncoreMove cur = dancer.activeEncoreMove != null ? dancer.activeEncoreMove
                    : (coPartner != null ? coPartner.activeEncoreMove : null);
            String curTitle = cur != null ? cur.title() : "a spotlight routine";
            DCMessage.sendWarning(player, dancer.station.getStyle().hexColor() + dName
                    + " &#FDE047currently performing &#FFFFFF" + curTitle
                    + " &#FDE047(&#FFFFFF" + rem + "s &#FDE047left) — wait until this move finishes!");
            return false;
        }

        // Safety Lock 2: Trio Finale locks all performers (reject if anyone else is locked!)
        if (move == EncoreMove.TRIO_FINALE) {
            for (ActiveDancer other : activeByPoleId.values()) {
                if (isMoveLocked(other, now)) {
                    long rem = Math.max(1L, other.getEncoreRemainingSeconds());
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.95f);
                    String oName = ChatColor.stripColor(ColorUtil.colorize(other.getActiveDisplayName()));
                    DCMessage.sendWarning(player, "Stage Show Busy: &#FFFFFF" + oName + " &#FDE047is finishing a routine (&f"
                            + rem + "s &#FDE047left). Try &#EC4899Grand Stage Finale &#FDE047in a moment!");
                    return false;
                }
            }
            for (ActiveDancer guest : activeGuestPartners.values()) {
                if (isSingleDancerRequestLocked(guest, now)) {
                    long rem = Math.max(1L, guest.getEncoreRemainingSeconds());
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.95f);
                    String oName = ChatColor.stripColor(ColorUtil.colorize(guest.getActiveDisplayName()));
                    DCMessage.sendWarning(player, "Stage Show Busy: &#FFFFFF" + oName + " &#FDE047is finishing a routine (&f"
                            + rem + "s &#FDE047left). Try &#EC4899Grand Stage Finale &#FDE047in a moment!");
                    return false;
                }
            }
        }

        double effectiveCost = getEffectiveEncoreCost(move, dualOnPole);
        // Resolve free privilege using effective cost (#1 Stage Muse <= $1,000, Encore Credit <= $4,000)
        boolean isFreeMuseMove = isEligibleForMuseFree(player.getUniqueId(), move, dualOnPole);
        boolean usedCredit = false;
        if (!isFreeMuseMove && isEligibleForCreditFree(player.getUniqueId(), move, dualOnPole)) {
            usedCredit = consumeEncoreCredit(player.getUniqueId());
        }
        if (!isFreeMuseMove && !usedCredit) {
            if (!consumeInventoryChipsAtLeast(player, effectiveCost)) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.9f);
                DCMessage.sendWarning(player, "Hold at least &#FACC15$" + formatMoney(effectiveCost)
                        + " &#FDE047in Casino Chips in your inventory to request &#FFFFFF" + move.title()
                        + (dualOnPole ? " (2x Dual-Dancer)" : "") + "&#FDE047.");
                return false;
            }
            recordTipTransaction(player, host, effectiveCost, secondary);
        }

        host.lastEngagedAtMs = now;
        if (secondary != null) secondary.lastEngagedAtMs = now;

        if (move == EncoreMove.TRIO_FINALE) {
            launchTrioFinale(now, "&#FACC15✦ ɢʀᴀɴᴅ sᴛᴀɢᴇ ғɪɴᴀʟᴇ ✦", move.durationMs());
            launchStagePyrotechnics(dancer.station.getBaseLocation());
            announceToStageCrowd(player.getLocation(), 32.0, "&#FACC15Stage Show: &#FFFFFF" + player.getName()
                    + " &#FDE047cued the synchronized &#EC4899Grand Stage Finale&#FDE047!");
        } else if (dualOnPole && secondary != null) {
            // Two girls already sharing this pole: perform ANY requested move in lockstep dual-dancer choreography!
            host.activeEncoreMove = move;
            secondary.activeEncoreMove = move;
            host.encoreLockUntilMs = now + move.durationMs();
            secondary.encoreLockUntilMs = now + move.durationMs();
            host.focusPlayerUuid = player.getUniqueId();
            secondary.focusPlayerUuid = player.getUniqueId();
            host.dualEncoreSlot = 0;
            secondary.dualEncoreSlot = 1;
            host.syncPartnerKey = secondary.duetGuestPartner ? secondary.doorHolderKey : secondary.station.getId();
            secondary.syncPartnerKey = host.station.getId();
            String badge = "&#EC4899✦ Dual " + move.title() + " ✦";
            host.tempOverheadText = badge;
            host.tempOverheadUntilMs = now + move.durationMs();
            secondary.tempOverheadText = badge;
            secondary.tempOverheadUntilMs = now + move.durationMs();
            transitionState(host, ChoreoState.ENCORE_SHOW, now, move.durationMs());
            transitionState(secondary, ChoreoState.ENCORE_SHOW, now, move.durationMs());
        } else if (move == EncoreMove.TWIN_STAGE_DUET) {
            triggerTwinSpotlightDuet(host, player, move.durationMs(), true, true);
        } else {
            host.activeEncoreMove = move;
            host.encoreLockUntilMs = now + move.durationMs();
            host.focusPlayerUuid = player.getUniqueId();
            host.dualEncoreSlot = -1;
            host.syncPartnerKey = null;
            host.tempOverheadText = "&#EC4899✦ " + move.title() + " ✦";
            host.tempOverheadUntilMs = now + move.durationMs();
            transitionState(host, ChoreoState.ENCORE_SHOW, now, move.durationMs());
        }

        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.45f);
        String creditNote = usedCredit ? " &#34D399(Complimentary Encore Credit redeemed!)" : "";
        String modeNote = dualOnPole ? " &#EC4899(Synced Dual-Dancer Show)" : "";
        DCMessage.sendGeneral(player, dancer.station.getStyle().hexColor() + dName
                + ": &#FBCFE8All eyes on the pole — performing &#FFFFFF" + move.title()
                + " &#FBCFE8just for you~" + modeNote + creditNote);
        return true;
    }

    private void launchTrioFinale(long now, String overheadText, long durMs) {
        for (ActiveDancer d : activeByPoleId.values()) {
            ActiveDancer guestCo = getCoDancerOnSamePole(d);
            d.activeEncoreMove = EncoreMove.TRIO_FINALE;
            d.encoreLockUntilMs = now + durMs;
            d.dualEncoreSlot = (guestCo != null) ? 0 : -1;
            d.syncPartnerKey = guestCo != null ? guestCo.doorHolderKey : null;
            d.tempOverheadText = overheadText;
            d.tempOverheadUntilMs = now + durMs;
            transitionState(d, ChoreoState.ENCORE_SHOW, now, durMs);
            if (guestCo != null && guestCo.duetGuestPartner) {
                guestCo.activeEncoreMove = EncoreMove.TRIO_FINALE;
                guestCo.encoreLockUntilMs = now + durMs;
                guestCo.dualEncoreSlot = 1;
                guestCo.syncPartnerKey = d.station.getId();
                guestCo.tempOverheadText = overheadText;
                guestCo.tempOverheadUntilMs = now + durMs;
                transitionState(guestCo, ChoreoState.ENCORE_SHOW, now, durMs);
            }
        }
        var em = plugin.getRandomScriptsManager();
        if (em != null && em.getCasinoDanceFloorService() != null) {
            em.getCasinoDanceFloorService().triggerOverdriveRush(durMs);
        }
    }

    private void recordTipTransaction(Player player, ActiveDancer dancer, double amount) {
        recordTipTransaction(player, dancer, amount, null);
    }

    private void recordTipTransaction(Player player, ActiveDancer primary, double amount, @Nullable ActiveDancer coPartner) {
        UUID uid = player.getUniqueId();
        String dancerKey = primary.getDancerStatsKey();
        registerDancerDisplayMeta(dancerKey, primary.getActiveDisplayName(), primary.station.getStyle().hexColor());

        long now = System.currentTimeMillis();
        DancerTipRecord prev = tipTotalsByPlayer.get(uid);
        double newTotal = (prev != null ? prev.totalTipped() : 0.0) + amount;
        int newCount = (prev != null ? prev.tipCount() : 0) + 1;
        double largest = Math.max(prev != null ? prev.largestTip() : 0.0, amount);
        DancerTipRecord updated = new DancerTipRecord(uid, player.getName(), newTotal, newCount, largest, dancerKey, now);
        tipTotalsByPlayer.put(uid, updated);

        List<DancerPoleTipRecord> poleRecords = new ArrayList<>(2);
        if (coPartner != null) {
            double split = amount * 0.5;
            poleRecords.add(updatePoleTipStats(dancerKey, primary.getActiveDisplayName(), primary.station.getStyle().hexColor(), uid, player.getName(), split, now));
            String coKey = coPartner.getDancerStatsKey();
            poleRecords.add(updatePoleTipStats(coKey, coPartner.getActiveDisplayName(), coPartner.station.getStyle().hexColor(), uid, player.getName(), split, now));
        } else {
            poleRecords.add(updatePoleTipStats(dancerKey, primary.getActiveDisplayName(), primary.station.getStyle().hexColor(), uid, player.getName(), amount, now));
        }

        rebuildLeaderboard();
        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null) {
            db.saveDancerTipRecord(updated, false);
            for (DancerPoleTipRecord pr : poleRecords) {
                db.saveDancerPoleTipRecord(pr, false);
            }
        }
        if (plugin.getStoryDialogueRouter() != null) {
            plugin.getStoryDialogueRouter().recordObjectiveProgress(
                    player, dc.dcessentials.modules.npc.model.StageActionType.CASINO_TIP_OR_PLAY, "club_performer_or_bell", 1);
        }
    }

    private DancerPoleTipRecord updatePoleTipStats(String key, String displayName, String hexColor, UUID uid, String playerName, double amount, long now) {
        registerDancerDisplayMeta(key, displayName, hexColor);
        Map<UUID, DancerPoleTipRecord> perDancerMap = tipTotalsByDancerAndPlayer
                .computeIfAbsent(key, k -> new ConcurrentHashMap<>());
        DancerPoleTipRecord prevPole = perDancerMap.get(uid);
        double dTotal = (prevPole != null ? prevPole.totalTipped() : 0.0) + amount;
        int dCount = (prevPole != null ? prevPole.tipCount() : 0) + 1;
        double dLargest = Math.max(prevPole != null ? prevPole.largestTip() : 0.0, amount);
        DancerPoleTipRecord updatedPole = new DancerPoleTipRecord(key, uid, playerName, dTotal, dCount, dLargest, now);
        perDancerMap.put(uid, updatedPole);
        return updatedPole;
    }

    private void awardTipRewards(Player player, ActiveDancer dancer, double tipValue, int chipCount, boolean droppedOnStage) {
        if (player == null || !player.isOnline()) return;
        UUID prevMuse = topMuseUuid;
        recordTipTransaction(player, dancer, tipValue);
        boolean becameMuse = player.getUniqueId().equals(topMuseUuid) && !player.getUniqueId().equals(prevMuse);

        World w = player.getWorld();
        Location pLoc = player.getLocation();
        String dName = ChatColor.stripColor(ColorUtil.colorize(dancer.getActiveDisplayName()));
        String col = dancer.station.getStyle().hexColor();
        long now = System.currentTimeMillis();

        // Non-inflationary creative reward scaling across 4 tiers:
        // Flowers & Bouquets, Club Bar Elixirs & Bites, Perfume Splashes, Confetti Sparklers,
        // Crowd Champagne Toasts, Spotlight Aura, Encore Credits & Autographed Vinyls!
        if (tipValue >= 50_000.0) {
            // Tier 4: Sovereign Muse ($50,000+)
            applyBuff(player, PotionEffectType.LUCK, 5 * 60 * 20, 3);
            applyBuff(player, PotionEffectType.SPEED, 5 * 60 * 20, 1);
            applyBuff(player, PotionEffectType.ABSORPTION, 5 * 60 * 20, 1);
            applyBuff(player, PotionEffectType.HERO_OF_THE_VILLAGE, 5 * 60 * 20, 1);
            grantPatronDiscount(player.getUniqueId(), 20.0, 20 * 60_000L);
            addEncoreCredits(player.getUniqueId(), 2);
            patronSpotlightUntilMs.put(player.getUniqueId(), now + 25_000L);

            giveOrDropItem(player, buildKeepsakeFlower(player, dName, tipValue, 4));
            giveOrDropItem(player, buildCreativeBarElixir(true));
            giveOrDropItem(player, buildCreativeBarBite(true));
            giveOrDropItem(player, buildStagePerfumeSplash(dName));
            giveOrDropItem(player, buildStageConfettiSparkler(dName));
            giveOrDropItem(player, buildAutographedVinyl(player, dName, tipValue));

            launchStagePyrotechnics(dancer.station.getBaseLocation() != null ? dancer.station.getBaseLocation() : pLoc);
            shareCrowdChampagneToast(player, dName, 12.0);

            launchTrioFinale(now, "&#FACC15✦ sᴏᴠᴇʀᴇɪɢɴ ᴇɴᴄᴏʀᴇ ✦", EncoreMove.TRIO_FINALE.durationMs());
            w.playSound(pLoc, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.2f);
            w.spawnParticle(Particle.TOTEM_OF_UNDYING, pLoc.clone().add(0, 1.2, 0), 32, 0.9, 0.9, 0.9, 0.15);

            String line = pickFromPool(linesTipWhale, player, tipValue);
            DCMessage.sendGeneral(player, col + dName + ": &#FBCFE8" + line);
            DCMessage.sendInfo(player, "Sovereign Favor: &#FACC15Luck IV (5m) &#BAE6FD| &#34D39920% Bar Discount (20m) &#BAE6FD| &#EC4899+2 Encore Credits, Signed Vinyl, Spotlight Blossom & Fireworks!");
            announceToStageCrowd(pLoc, 35.0, "&#FACC15Stage Spotlight: &#FFFFFF" + resolveClubNicknameWord(player) + " "
                    + player.getName() + " &#FDE047tipped &#FACC15$" + formatMoney(tipValue) + " &#FDE047on stage — Champagne Round & Trio Finale!");
        } else if (tipValue >= 5_000.0) {
            // Tier 3: Whale Spotlight ($5,000 - $49,999)
            applyBuff(player, PotionEffectType.LUCK, 4 * 60 * 20, 2);
            applyBuff(player, PotionEffectType.HERO_OF_THE_VILLAGE, 5 * 60 * 20, 0);
            applyBuff(player, PotionEffectType.REGENERATION, 2 * 60 * 20, 0);
            grantPatronDiscount(player.getUniqueId(), 15.0, 15 * 60_000L);
            addEncoreCredits(player.getUniqueId(), 1);
            patronSpotlightUntilMs.put(player.getUniqueId(), now + 15_000L);

            giveOrDropItem(player, buildKeepsakeFlower(player, dName, tipValue, 3));
            giveOrDropItem(player, buildCreativeBarElixir(false));
            giveOrDropItem(player, buildCreativeBarBite(false));
            giveOrDropItem(player, buildStagePerfumeSplash(dName));
            giveOrDropItem(player, buildStageConfettiSparkler(dName));
            shareCrowdChampagneToast(player, dName, 10.0);

            w.playSound(pLoc, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
            w.spawnParticle(Particle.FIREWORK, pLoc.clone().add(0, 1.5, 0), 18, 0.6, 0.5, 0.6, 0.06);

            String line = pickFromPool(linesTipMid, player, tipValue);
            DCMessage.sendGeneral(player, col + dName + ": &#FBCFE8" + line);
            DCMessage.sendInfo(player, "Stage Favor: &#FACC15Luck III (4m) &#BAE6FD| &#34D39915% Bar Discount (15m) &#BAE6FD| &#EC4899+1 Encore Credit, Velvet Perfume, Orchid/Lily & Sparkler!");
            announceToStageCrowd(pLoc, 28.0, "&#EC4899Stage Spotlight: &#FFFFFF" + player.getName()
                    + " &#FBCFE8tossed &#FACC15$" + formatMoney(tipValue) + " &#FBCFE8to " + col + dName + " &#FBCFE8— Crowd Toast unlocked!");
        } else if (tipValue >= 500.0) {
            // Tier 2: High Spender ($500 - $4,999)
            applyBuff(player, PotionEffectType.LUCK, 3 * 60 * 20, 1);
            applyBuff(player, PotionEffectType.HASTE, 2 * 60 * 20, 0);
            applyBuff(player, PotionEffectType.NIGHT_VISION, 3 * 60 * 20, 0);
            grantPatronDiscount(player.getUniqueId(), 10.0, 10 * 60_000L);
            giveOrDropItem(player, buildCreativeBarElixir(false));
            giveOrDropItem(player, buildKeepsakeFlower(player, dName, tipValue, 2));
            if (rng.nextInt(100) < 55) {
                giveOrDropItem(player, buildCreativeBarBite(false));
            }

            w.playSound(pLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.5f);
            String line = pickFromPool(linesTipMid, player, tipValue);
            DCMessage.sendGeneral(player, col + dName + ": &#FBCFE8" + line);
            DCMessage.sendInfo(player, "Stage Favor: &#FACC15Luck II (3m) &#BAE6FD| &#34D39910% Club Bar Discount (10m) &#BAE6FD| &#EC4899Bouquet & Bar Elixir");
        } else {
            // Tier 1: Casual Kiss ($10 - $499)
            applyBuff(player, PotionEffectType.LUCK, 90 * 20, 0);
            applyBuff(player, PotionEffectType.SPEED, 60 * 20, 0);
            if (tipValue >= 100.0 && rng.nextInt(100) < 40) {
                giveOrDropItem(player, buildKeepsakeFlower(player, dName, tipValue, 1));
            }
            w.playSound(pLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.6f);
            String line = pickFromPool(linesTipLow, player, tipValue);
            DCMessage.sendGeneral(player, col + dName + ": &#FBCFE8" + line);
            DCMessage.sendInfo(player, "Stage Favor: &#FACC15Lucky Kiss (Luck I 90s + Speed I 60s) &#BAE6FDfor tipping &#FFFFFF$"
                    + formatMoney(tipValue) + "&#BAE6FD.");
        }

        if (becameMuse) {
            player.showTitle(Title.title(
                    ColorUtil.toComponent("&#FACC15&lNEW STAGE MUSE"),
                    ColorUtil.toComponent("&#FBCFE8Every performer on stage now knows your name!"),
                    Title.Times.times(Duration.ofMillis(120), Duration.ofMillis(2100), Duration.ofMillis(450))
            ));
        }
    }

    private void shareCrowdChampagneToast(Player hostTipper, String dancerName, double radius) {
        Location center = hostTipper.getLocation();
        World w = center.getWorld();
        if (w == null) return;
        double rSq = radius * radius;
        for (Player guest : w.getPlayers()) {
            if (guest.getUniqueId().equals(hostTipper.getUniqueId())) continue;
            if (guest.getGameMode() == GameMode.SPECTATOR) continue;
            if (guest.getLocation().distanceSquared(center) <= rSq) {
                applyBuff(guest, PotionEffectType.LUCK, 45 * 20, 0);
                applyBuff(guest, PotionEffectType.SPEED, 30 * 20, 0);
                w.spawnParticle(Particle.HEART, guest.getLocation().clone().add(0, 1.9, 0), 3, 0.25, 0.15, 0.25, 0.01);
                guest.sendActionBar(ColorUtil.toComponent("&#FACC15✦ Champagne Toast from " + hostTipper.getName()
                        + " & " + dancerName + " &#34D399(+Luck I) ✦"));
            }
        }
    }

    private void launchStagePyrotechnics(@Nullable Location center) {
        if (center == null || center.getWorld() == null) return;
        World w = center.getWorld();
        Location burstSpot = center.clone().add((rng.nextDouble() - 0.5) * 1.4, 2.8, (rng.nextDouble() - 0.5) * 1.4);
        w.spawn(burstSpot, Firework.class, fw -> {
            FireworkMeta fm = fw.getFireworkMeta();
            fm.setPower(0);
            fm.addEffect(FireworkEffect.builder()
                    .with(FireworkEffect.Type.STAR)
                    .withColor(Color.fromRGB(236, 72, 153), Color.fromRGB(250, 204, 21))
                    .withFade(Color.WHITE)
                    .withTrail()
                    .build());
            fw.setFireworkMeta(fm);
            try { fw.detonate(); } catch (Throwable ignored) {}
        });
    }

    private ItemStack buildCreativeBarElixir(boolean sovereign) {
        ItemStack pot = new ItemStack(Material.POTION);
        PotionMeta meta = (PotionMeta) pot.getItemMeta();
        if (meta != null) {
            if (sovereign) {
                meta.setColor(Color.fromRGB(250, 204, 21));
                meta.displayName(ColorUtil.toItemComponent("&#FACC15&lSovereign Champagne Coupe"));
                meta.addCustomEffect(new PotionEffect(PotionEffectType.LUCK, 4 * 60 * 20, 1, true, true, true), true);
                meta.addCustomEffect(new PotionEffect(PotionEffectType.SPEED, 3 * 60 * 20, 1, true, true, true), true);
                meta.lore(ColorUtil.toItemLore(List.of(
                        " ",
                        "&7┃ Compliments of the Velvet Stage for",
                        "&f┃ &7unmatched high-roller generosity.",
                        " ",
                        "&f┃ &#34D399+Luck II &7(4m)  &#34D399+Speed II &7(3m)"
                )));
            } else {
                int variant = rng.nextInt(3);
                switch (variant) {
                    case 0 -> {
                        meta.setColor(Color.fromRGB(244, 114, 182));
                        meta.displayName(ColorUtil.toItemComponent("&#EC4899&lRosé Velvet Shot"));
                        meta.addCustomEffect(new PotionEffect(PotionEffectType.LUCK, 120 * 20, 0, true, true, true), true);
                        meta.addCustomEffect(new PotionEffect(PotionEffectType.REGENERATION, 45 * 20, 0, true, true, true), true);
                        meta.lore(ColorUtil.toItemLore(List.of(
                                " ",
                                "&7┃ Chilled house-reserve rosé poured with",
                                "&f┃ &7a spark from the stage performers.",
                                " ",
                                "&f┃ &#34D399+Luck I &7(2m)  &#34D399+Regeneration I &7(45s)"
                        )));
                    }
                    case 1 -> {
                        meta.setColor(Color.fromRGB(251, 146, 60));
                        meta.displayName(ColorUtil.toItemComponent("&#FB923C&lGolden Peach Bellini"));
                        meta.addCustomEffect(new PotionEffect(PotionEffectType.SPEED, 120 * 20, 0, true, true, true), true);
                        meta.addCustomEffect(new PotionEffect(PotionEffectType.HASTE, 90 * 20, 0, true, true, true), true);
                        meta.lore(ColorUtil.toItemLore(List.of(
                                " ",
                                "&7┃ Sparkling white peach purée rimmed",
                                "&f┃ &7in gold sugar backstage.",
                                " ",
                                "&f┃ &#34D399+Speed I &7(2m)  &#34D399+Haste I &7(90s)"
                        )));
                    }
                    default -> {
                        meta.setColor(Color.fromRGB(168, 85, 247));
                        meta.displayName(ColorUtil.toItemComponent("&#C084FC&lStarlight Cosmopolitan"));
                        meta.addCustomEffect(new PotionEffect(PotionEffectType.LUCK, 150 * 20, 0, true, true, true), true);
                        meta.addCustomEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, 180 * 20, 0, true, true, true), true);
                        meta.lore(ColorUtil.toItemLore(List.of(
                                " ",
                                "&7┃ Shaken craneberry-citrus reserve with",
                                "&f┃ &7an iridescent velvet shimmer.",
                                " ",
                                "&f┃ &#34D399+Luck I &7(2.5m)  &#34D399+Night Vision &7(3m)"
                        )));
                    }
                }
            }
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ATTRIBUTES);
            pot.setItemMeta(meta);
        }
        return pot;
    }

    private ItemStack buildCreativeBarBite(boolean vip) {
        Material mat = vip ? Material.GLOW_BERRIES : (rng.nextBoolean() ? Material.GOLDEN_CARROT : Material.BAKED_POTATO);
        ItemStack food = new ItemStack(mat);
        ItemMeta meta = food.getItemMeta();
        if (meta != null) {
            if (vip) {
                meta.displayName(ColorUtil.toItemComponent("&#FACC15&l24K Caviar Tartlet"));
                meta.lore(ColorUtil.toItemLore(List.of(
                        " ",
                        "&7┃ Golden osetra pearls tucked over warm",
                        "&f┃ &7crème fraîche tartlet — club VIP pairing."
                )));
            } else if (mat == Material.GOLDEN_CARROT) {
                meta.displayName(ColorUtil.toItemComponent("&#FB923C&lGlazed Club Canapé"));
                meta.lore(ColorUtil.toItemLore(List.of(
                        " ",
                        "&7┃ Honey-truffle appetizer delivered straight",
                        "&f┃ &7from the club's private late-night kitchen."
                )));
            } else {
                meta.displayName(ColorUtil.toItemComponent("&#FDE68A&lParmesan Truffle Crisps"));
                meta.lore(ColorUtil.toItemLore(List.of(
                        " ",
                        "&7┃ Sea-salted white truffle bites paired cleanly",
                        "&f┃ &7with chilled champagne flutes."
                )));
            }
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            food.setItemMeta(meta);
        }
        return food;
    }

    private ItemStack buildStagePerfumeSplash(String dancerName) {
        ItemStack pot = new ItemStack(Material.SPLASH_POTION);
        PotionMeta meta = (PotionMeta) pot.getItemMeta();
        if (meta != null) {
            meta.setColor(Color.fromRGB(236, 72, 153));
            meta.displayName(ColorUtil.toItemComponent("&#EC4899&lVelvet Stage Perfume"));
            meta.addCustomEffect(new PotionEffect(PotionEffectType.LUCK, 90 * 20, 1, true, true, true), true);
            meta.addCustomEffect(new PotionEffect(PotionEffectType.SPEED, 60 * 20, 0, true, true, true), true);
            meta.lore(ColorUtil.toItemLore(List.of(
                    " ",
                    "&7┃ Signature rose-amber mist worn by &#FFFFFF" + dancerName,
                    "&f┃ &7— splash on the dance floor to share Luck!",
                    " ",
                    "&f┃ &#34D399+Luck II &7(90s)  &#34D399+Speed I &7(60s)"
            )));
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ATTRIBUTES);
            pot.setItemMeta(meta);
        }
        return pot;
    }

    private ItemStack buildStageConfettiSparkler(String dancerName) {
        ItemStack fw = new ItemStack(Material.FIREWORK_ROCKET, 2);
        FireworkMeta fm = (FireworkMeta) fw.getItemMeta();
        if (fm != null) {
            fm.setPower(1);
            fm.addEffect(FireworkEffect.builder()
                    .with(FireworkEffect.Type.BURST)
                    .withColor(Color.fromRGB(236, 72, 153), Color.fromRGB(250, 204, 21), Color.fromRGB(192, 132, 252))
                    .withFade(Color.WHITE)
                    .withFlicker()
                    .build());
            fm.displayName(ColorUtil.toItemComponent("&#F43F5E&lStage Confetti Sparkler"));
            fm.lore(ColorUtil.toItemLore(List.of(
                    " ",
                    "&7┃ Hand-lit club pyrotechnic gifted by &#FFFFFF" + dancerName,
                    "&f┃ &7to light up the celebration."
            )));
            fm.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            fw.setItemMeta(fm);
        }
        return fw;
    }

    private ItemStack buildAutographedVinyl(Player player, String dancerName, double tipValue) {
        Material disc = rng.nextBoolean() ? Material.MUSIC_DISC_PIGSTEP : Material.MUSIC_DISC_RELIC;
        ItemStack item = new ItemStack(disc);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent("&#FACC15&lAutographed Stage Vinyl"));
            meta.lore(ColorUtil.toItemLore(List.of(
                    " ",
                    "&7┃ Collector's Nightclub pressing signed backstage",
                    "&f┃ &7by &#EC4899" + dancerName + " &7after a &#FACC15$" + formatMoney(tipValue) + " &7night.",
                    " ",
                    "&f┃ &7Dedicated to: &#FDE68A" + player.getName()
            )));
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack buildKeepsakeFlower(Player player, String dancerName, double tipValue, int tier) {
        Material mat;
        String title;
        switch (tier) {
            case 4 -> {
                mat = Material.TORCHFLOWER;
                title = "&#FACC15&lGolden Spotlight Blossom";
            }
            case 3 -> {
                mat = rng.nextBoolean() ? Material.BLUE_ORCHID : Material.LILY_OF_THE_VALLEY;
                title = mat == Material.BLUE_ORCHID ? "&#38BDF8&lVIP Sapphire Orchid" : "&#FFFFFF&lDiamond Stage Lily";
            }
            case 2 -> {
                mat = rng.nextBoolean() ? Material.PEONY : Material.ALLIUM;
                title = mat == Material.PEONY ? "&#EC4899&lVelvet Peony Bouquet" : "&#C084FC&lAmethyst Club Allium";
            }
            default -> {
                mat = rng.nextBoolean() ? Material.POPPY : Material.PINK_TULIP;
                title = mat == Material.POPPY ? "&#F43F5E&lKissed Velvet Rose" : "&#FBCFE8&lBlush Stage Tulip";
            }
        }
        ItemStack flower = new ItemStack(mat);
        ItemMeta meta = flower.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(title));
            meta.lore(ColorUtil.toItemLore(List.of(
                    " ",
                    "&7┃ Tossed across the spotlight from &#FFFFFF" + dancerName,
                    "&f┃ &7after a &#FACC15$" + formatMoney(tipValue) + " &7Casino Chip tip.",
                    " ",
                    "&f┃ &7Dedicated to: &#FDE68A" + player.getName()
            )));
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            flower.setItemMeta(meta);
        }
        return flower;
    }

    private String pickFromPool(List<String> pool, Player player, double val) {
        if (pool == null || pool.isEmpty()) return "Thank you, " + player.getName() + "~";
        String raw = pool.get(rng.nextInt(pool.size()));
        return applyLinePlaceholders(raw, player, val);
    }

    private void grantPatronDiscount(UUID uid, double pct, long durationMs) {
        long until = System.currentTimeMillis() + durationMs;
        patronBuffs.compute(uid, (k, existing) -> {
            if (existing != null && existing.isActive() && existing.discountPct() > pct) {
                return new PatronBuffState(existing.discountPct(), Math.max(existing.expiresAtMs(), until));
            }
            return new PatronBuffState(pct, until);
        });
    }

    public double getPatronDiscountPct(@Nullable UUID uid) {
        if (uid == null) return 0.0;
        PatronBuffState st = patronBuffs.get(uid);
        if (st == null || !st.isActive()) {
            if (st != null) patronBuffs.remove(uid);
            return 0.0;
        }
        return st.discountPct();
    }

    public @Nullable PatronBuffState getPatronBuff(@Nullable UUID uid) {
        if (uid == null) return null;
        PatronBuffState st = patronBuffs.get(uid);
        if (st != null && !st.isActive()) {
            patronBuffs.remove(uid);
            return null;
        }
        return st;
    }

    private static void applyBuff(Player p, PotionEffectType type, int ticks, int amp) {
        p.addPotionEffect(new PotionEffect(type, ticks, amp, true, true, true));
    }

    private static void giveOrDropItem(Player player, ItemStack item) {
        if (player == null || item == null) return;
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        if (!overflow.isEmpty()) {
            overflow.values().forEach(extra -> player.getWorld().dropItemNaturally(player.getLocation(), extra));
        }
    }

    // =========================================================================
    // Dancers Door Shift Rotation & Synced Two-Dancer Duets
    // =========================================================================

    private @Nullable DancerDoorSpec findClosestDoor(List<DancerDoorSpec> doors, @Nullable Location near) {
        if (doors == null || doors.isEmpty()) return null;
        if (near == null || near.getWorld() == null) return doors.get(0);
        DancerDoorSpec best = null;
        double bestSq = Double.MAX_VALUE;
        for (DancerDoorSpec d : doors) {
            if (!d.doorMidpoint().getWorld().equals(near.getWorld())) continue;
            double dSq = d.doorMidpoint().distanceSquared(near);
            if (dSq < bestSq) {
                bestSq = dSq;
                best = d;
            }
        }
        return best != null ? best : doors.get(0);
    }

    private boolean isPersonaOrSkinInUse(String candidateKey, @Nullable String candidateSkinVal, @Nullable ActiveDancer exclude) {
        String cKey = candidateKey != null ? candidateKey.toLowerCase(Locale.ROOT) : "";
        String cSkin = candidateSkinVal != null ? candidateSkinVal.trim() : "";
        for (ActiveDancer d : activeByPoleId.values()) {
            if (d == exclude) continue;
            if (!cKey.isEmpty() && d.getDancerStatsKey().equalsIgnoreCase(cKey)) return true;
            if (!cSkin.isEmpty() && d.activeSkinValue != null && d.activeSkinValue.trim().equals(cSkin)) return true;
            if (d.pendingReplacement != null) {
                String pKey = normalizeStatsKey(d.pendingReplacement.displayName(), d.pendingReplacement.id());
                if (!cKey.isEmpty() && pKey.equalsIgnoreCase(cKey)) return true;
                if (!cSkin.isEmpty() && d.pendingReplacement.skinValue().trim().equals(cSkin)) return true;
            }
        }
        for (ActiveDancer g : activeGuestPartners.values()) {
            if (g == exclude) continue;
            if (!cKey.isEmpty() && g.getDancerStatsKey().equalsIgnoreCase(cKey)) return true;
            if (!cSkin.isEmpty() && g.activeSkinValue != null && g.activeSkinValue.trim().equals(cSkin)) return true;
        }
        return false;
    }

    private static void applyPersonaToActiveDancer(ActiveDancer d, PerformerPersona p) {
        if (d == null || p == null) return;
        d.activePersonaId = normalizeStatsKey(p.displayName(), p.id());
        d.activeDisplayName = p.displayName();
        d.activeSkinName = p.skinName();
        d.activeSkinValue = p.skinValue();
        d.activeSkinSignature = p.skinSignature();
    }

    private @Nullable PerformerPersona pickNextReplacementPersona(@Nullable ActiveDancer replacing) {
        if (personaRoster.isEmpty()) return null;
        String excludeKey = replacing != null ? replacing.getDancerStatsKey() : "";
        String excludeSkin = replacing != null && replacing.activeSkinValue != null ? replacing.activeSkinValue.trim() : "";
        List<PerformerPersona> offStage = new ArrayList<>();
        for (PerformerPersona p : personaRoster) {
            String key = normalizeStatsKey(p.displayName(), p.id());
            if (EXCLUDED_BUTLER_IDS.contains(key)) continue;
            if (!excludeKey.isEmpty() && key.equalsIgnoreCase(excludeKey)) continue;
            if (!excludeSkin.isEmpty() && p.skinValue().trim().equals(excludeSkin)) continue;
            if (!isPersonaOrSkinInUse(key, p.skinValue(), replacing)) {
                offStage.add(p);
            }
        }
        if (!offStage.isEmpty()) {
            return offStage.get(rng.nextInt(offStage.size()));
        }
        List<PerformerPersona> nonDuplicate = personaRoster.stream()
                .filter(p -> {
                    String k = normalizeStatsKey(p.displayName(), p.id());
                    return !EXCLUDED_BUTLER_IDS.contains(k)
                            && (excludeKey.isEmpty() || !k.equalsIgnoreCase(excludeKey))
                            && (excludeSkin.isEmpty() || !p.skinValue().trim().equals(excludeSkin));
                })
                .toList();
        if (nonDuplicate.isEmpty()) return personaRoster.get(rng.nextInt(personaRoster.size()));
        return nonDuplicate.get(rng.nextInt(nonDuplicate.size()));
    }

    private @Nullable ActiveDancer resolveSyncPartner(@Nullable ActiveDancer dancer) {
        if (dancer == null || dancer.syncPartnerKey == null) return null;
        ActiveDancer byPole = activeByPoleId.get(dancer.syncPartnerKey);
        if (byPole != null && byPole != dancer) return byPole;
        ActiveDancer byGuest = activeGuestPartners.get(dancer.syncPartnerKey);
        return (byGuest != null && byGuest != dancer) ? byGuest : null;
    }

    private void exitGuestPartnerGracefully(ActiveDancer guest) {
        if (guest == null) return;
        guest.syncPartnerKey = null;
        guest.activeEncoreMove = null;
        guest.encoreLockUntilMs = 0L;
        guest.dualEncoreSlot = -1;
        setDancerCrouching(guest, false);
        if (guest.npc != null && guest.npc.isSpawned() && guest.npc.getEntity() != null && butlerService != null) {
            Location cur = guest.npc.getEntity().getLocation();
            DancerDoorSpec door = findClosestDoor(butlerService.getDancerDoorSpecs(), cur);
            if (door != null && door.spawnLoc().getWorld().equals(cur.getWorld())) {
                sendDancerOutThroughDoor(guest, door, null);
                return;
            }
        }
        destroyActiveDancer(guest);
    }

    public boolean triggerShiftRotation(ActiveDancer dancer, @Nullable PerformerPersona forcedPersona) {
        if (dancer == null || butlerService == null || dancer.duetGuestPartner) return false;
        long now = System.currentTimeMillis();
        if (isAutoChoreoBusy(dancer, now)) return false;

        Location poleBase = dancer.station.getBaseLocation();
        DancerDoorSpec door = findClosestDoor(butlerService.getDancerDoorSpecs(), poleBase);
        if (door == null || !door.spawnLoc().getWorld().equals(poleBase != null ? poleBase.getWorld() : null)) {
            return false;
        }
        PerformerPersona next = forcedPersona != null ? forcedPersona : pickNextReplacementPersona(dancer);
        if (next == null) return false;

        dancer.tempOverheadText = "&#FBCFE8✦ ʙʀʙ — sʜɪғᴛ sᴡᴀᴘ! ✦";
        dancer.tempOverheadUntilMs = now + 5000L;
        dancer.encoreLockUntilMs = now + 15_000L;
        sendDancerOutThroughDoor(dancer, door, next);
        return true;
    }

    private void sendDancerOutThroughDoor(ActiveDancer dancer, DancerDoorSpec door, @Nullable PerformerPersona replacement) {
        if (dancer == null || door == null || dancer.npc == null || !dancer.npc.isSpawned()) {
            if (dancer != null) destroyActiveDancer(dancer);
            return;
        }
        long now = System.currentTimeMillis();
        setDancerCrouching(dancer, false);

        // If hovering mid-air on the pole or clipping its hitbox, dismount cleanly onto clear stage floor facing the door first!
        PoleStation st = dancer.station;
        Location curLoc = dancer.npc.getEntity() != null ? dancer.npc.getEntity().getLocation() : st.getBaseLocation();
        World w = st.getWorldName() != null ? Bukkit.getWorld(st.getWorldName()) : (curLoc != null ? curLoc.getWorld() : null);
        if (w != null) {
            Vector toDoor = door.outsideDoor().toVector().subtract(new Vector(st.getPoleX(), st.getFloorY(), st.getPoleZ())).setY(0);
            if (toDoor.lengthSquared() < 0.01) toDoor = new Vector(1, 0, 0);
            else toDoor.normalize();
            double stepRadius = Math.max(1.15, st.getOrbitRadius() + 0.55);
            Location floorStep = new Location(w,
                    st.getPoleX() + toDoor.getX() * stepRadius,
                    st.getFloorY(),
                    st.getPoleZ() + toDoor.getZ() * stepRadius);
            if (!floorStep.getBlock().isPassable() && floorStep.getBlock().getRelative(BlockFace.UP).isPassable()) {
                floorStep.setY(st.getFloorY() + 1.0);
            }
            floorStep.setYaw(computeHorizontalYaw(floorStep, door.outsideDoor()));
            floorStep.setPitch(0.0f);
            boolean needsDismount = curLoc == null
                    || curLoc.getY() > st.getFloorY() + 0.18
                    || horizontalDistSq(curLoc, new Location(w, st.getPoleX(), st.getFloorY(), st.getPoleZ())) < 1.0;
            if (needsDismount) {
                dancer.npc.teleport(floorStep, PlayerTeleportEvent.TeleportCause.PLUGIN);
                dancer.currentX = floorStep.getX();
                dancer.currentY = floorStep.getY();
                dancer.currentZ = floorStep.getZ();
                syncOverheadHolo(dancer, floorStep, now);
            }
        }

        setDancerFloorPhysics(dancer, true);

        dancer.pendingReplacement = replacement;
        dancer.doorStationId = door.stationId();
        dancer.doorHolderKey = "dancer_" + st.getId() + "_" + System.nanoTime();
        dancer.doorSpawnSpot = door.spawnLoc().clone();
        dancer.doorInsideSpot = door.insideDoor().clone();
        dancer.doorMidpoint = door.doorMidpoint().clone();
        dancer.doorOutsideSpot = door.outsideDoor().clone();
        dancer.doorOutDir = door.outDir().clone();
        dancer.lastNavProgressAtMs = now;
        Location navStart = dancer.npc.getEntity() != null ? dancer.npc.getEntity().getLocation().clone() : st.getBaseLocation();
        dancer.lastNavProgressLoc = navStart;

        dancer.state = ChoreoState.DOOR_EXITING_STAGE;
        dancer.stateEnteredAtMs = now;
        dancer.stateDurationMs = 11_000L;
        dancer.npc.getNavigator().setTarget(dancer.doorOutsideSpot);
    }

    private void finalizeOutgoingDoorSwap(ActiveDancer outgoing) {
        if (outgoing == null) return;
        PoleStation st = outgoing.station;
        PerformerPersona next = outgoing.pendingReplacement;
        String doorStationId = outgoing.doorStationId;
        boolean wasGuest = outgoing.duetGuestPartner;
        destroyActiveDancer(outgoing);

        if (!wasGuest && next != null && butlerService != null) {
            DancerDoorSpec door = butlerService.getDancerDoorSpecs().stream()
                    .filter(d -> d.stationId().equals(doorStationId))
                    .findFirst().orElse(findClosestDoor(butlerService.getDancerDoorSpecs(), st.getBaseLocation()));
            if (door != null) {
                spawnIncomingDoorDancer(st, next, door);
            } else {
                spawnPoleDancerIfLoaded(st);
            }
        }
    }

    private void spawnIncomingDoorDancer(PoleStation st, PerformerPersona persona, DancerDoorSpec door) {
        ActiveDancer incoming = new ActiveDancer(st);
        incoming.activePersonaId = normalizeStatsKey(persona.displayName(), persona.id());
        incoming.activeDisplayName = persona.displayName();
        incoming.activeSkinName = persona.skinName();
        incoming.activeSkinValue = persona.skinValue();
        incoming.activeSkinSignature = persona.skinSignature();
        incoming.currentX = door.spawnLoc().getX();
        incoming.currentY = door.spawnLoc().getY();
        incoming.currentZ = door.spawnLoc().getZ();
        incoming.angleRad = 0.0;

        Location spawnAt = door.spawnLoc().clone();
        spawnAt.setDirection(door.doorMidpoint().toVector().subtract(spawnAt.toVector()).setY(0));
        if (!spawnNpcForDancer(incoming, spawnAt, false)) {
            return;
        }

        long now = System.currentTimeMillis();
        incoming.doorStationId = door.stationId();
        incoming.doorHolderKey = "dancer_in_" + st.getId() + "_" + System.nanoTime();
        incoming.doorSpawnSpot = door.spawnLoc().clone();
        incoming.doorInsideSpot = door.insideDoor().clone();
        incoming.doorMidpoint = door.doorMidpoint().clone();
        incoming.doorOutsideSpot = door.outsideDoor().clone();
        incoming.doorOutDir = door.outDir().clone();
        incoming.lastNavProgressAtMs = now;
        incoming.lastNavProgressLoc = spawnAt.clone();
        incoming.encoreLockUntilMs = now + 14_000L;
        incoming.tempOverheadText = "&#EC4899✦ ᴊᴜsᴛ ᴀʀʀɪᴠᴇᴅ~ ✦";
        incoming.tempOverheadUntilMs = now + 4500L;
        incoming.state = ChoreoState.DOOR_EXITING_BACKSTAGE;
        incoming.stateEnteredAtMs = now;
        incoming.stateDurationMs = 7000L;

        activeByPoleId.put(st.getId(), incoming);
        activeByNpcId.put(incoming.npc.getId(), incoming);
        incoming.npc.getNavigator().setTarget(incoming.doorInsideSpot);
    }

    private void completeIncomingWalkToPole(ActiveDancer dancer, long now) {
        if (dancer == null) return;
        releaseHeldDoor(dancer);
        setDancerFloorPhysics(dancer, false);
        dancer.encoreLockUntilMs = 0L;
        dancer.shiftStartedAtMs = now;
        dancer.lastEngagedAtMs = now;
        PoleStation st = dancer.station;
        Location cur = dancer.npc != null && dancer.npc.isSpawned() && dancer.npc.getEntity() != null
                ? dancer.npc.getEntity().getLocation() : st.getBaseLocation();
        if (cur != null) {
            dancer.angleRad = Math.atan2(cur.getZ() - st.getPoleZ(), cur.getX() - st.getPoleX());
        }
        dancer.currentX = st.getPoleX() + Math.cos(dancer.angleRad) * st.getOrbitRadius();
        dancer.currentY = st.getFloorY();
        dancer.currentZ = st.getPoleZ() + Math.sin(dancer.angleRad) * st.getOrbitRadius();
        if (dancer.npc != null && dancer.npc.isSpawned()) {
            dancer.npc.teleport(new Location(cur != null ? cur.getWorld() : Bukkit.getWorld(st.getWorldName()),
                    dancer.currentX, dancer.currentY, dancer.currentZ, dancer.smoothYaw, 0f),
                    PlayerTeleportEvent.TeleportCause.PLUGIN);
        }
        reinforceSpawnedDancerSkin(dancer, true);

        if (dancer.duetGuestPartner && dancer.syncPartnerKey != null) {
            ActiveDancer host = activeByPoleId.get(dancer.syncPartnerKey);
            if (host != null && host.npc != null && host.npc.isSpawned() && !isDoorWalkState(host.state)) {
                setDancerCrouching(host, false);
                host.syncPartnerKey = dancer.doorHolderKey;
                host.lastEngagedAtMs = now;
                if (dancer.pendingGuestEncoreMove != null) {
                    EncoreMove move = dancer.pendingGuestEncoreMove;
                    dancer.pendingGuestEncoreMove = null;
                    long showDur = move.durationMs();
                    dancer.activeEncoreMove = move;
                    host.activeEncoreMove = move;
                    dancer.dualEncoreSlot = 1;
                    host.dualEncoreSlot = 0;
                    dancer.encoreLockUntilMs = now + showDur;
                    host.encoreLockUntilMs = now + showDur;
                    host.tempOverheadText = "&#EC4899✦ ᴛᴡɪɴ ᴅᴜᴇᴛ! ✦";
                    host.tempOverheadUntilMs = now + showDur;
                    dancer.tempOverheadText = "&#FACC15✦ ᴛᴡɪɴ ᴅᴜᴇᴛ! ✦";
                    dancer.tempOverheadUntilMs = now + showDur;
                    transitionState(host, ChoreoState.ENCORE_SHOW, now, showDur);
                    transitionState(dancer, ChoreoState.ENCORE_SHOW, now, showDur);
                } else {
                    long syncDur = 22_000L;
                    dancer.activeEncoreMove = null;
                    host.activeEncoreMove = null;
                    dancer.dualEncoreSlot = -1;
                    host.dualEncoreSlot = -1;
                    dancer.encoreLockUntilMs = 0L;
                    host.encoreLockUntilMs = 0L;
                    host.tempOverheadText = "&#EC4899✦ sʏɴᴄᴇᴅ ᴅᴜᴇᴛ! ✦";
                    host.tempOverheadUntilMs = now + 5000L;
                    dancer.tempOverheadText = "&#FACC15✦ sʏɴᴄᴇᴅ ᴅᴜᴇᴛ! ✦";
                    dancer.tempOverheadUntilMs = now + 5000L;
                    transitionState(host, ChoreoState.DUET_POLE_SYNC, now, syncDur);
                    transitionState(dancer, ChoreoState.DUET_POLE_SYNC, now, syncDur);
                }
                return;
            }
            destroyActiveDancer(dancer);
            return;
        }
        transitionState(dancer, ChoreoState.POLE_CLIMB_SPIRAL, now, 4200L);
    }

    private void nudgeDancerWalkIfStalled(ActiveDancer dancer, @Nullable Location target, long now, long thresholdMs) {
        if (dancer == null || target == null || dancer.npc == null || !dancer.npc.isSpawned()) return;
        Entity ent = dancer.npc.getEntity();
        if (ent == null) return;
        if ((now - dancer.lastNavProgressAtMs) < thresholdMs) return;
        Location cur = ent.getLocation();
        double movedSq = (dancer.lastNavProgressLoc != null && cur.getWorld().equals(dancer.lastNavProgressLoc.getWorld()))
                ? cur.distanceSquared(dancer.lastNavProgressLoc) : 1.0;
        dancer.lastNavProgressAtMs = now;
        dancer.lastNavProgressLoc = cur.clone();
        if (movedSq >= 0.05) return;

        Vector delta = target.toVector().subtract(cur.toVector()).setY(0);
        if (delta.lengthSquared() < 0.01) return;
        delta.normalize().multiply(0.55);
        Location step = cur.clone().add(delta);
        if (!step.getBlock().isPassable() && step.getBlock().getRelative(BlockFace.UP).isPassable()) {
            step.setY(Math.floor(cur.getY()) + 1.0);
        }
        step.setDirection(delta);
        dancer.npc.teleport(step, PlayerTeleportEvent.TeleportCause.PLUGIN);
        dancer.npc.getNavigator().setTarget(target);
    }

    public boolean triggerAmbientOrDoorDuet(@Nullable ActiveDancer preferredLead, boolean forceGuestDoor) {
        if (activeByPoleId.isEmpty()) return false;
        long now = System.currentTimeMillis();
        ActiveDancer lead = preferredLead != null ? preferredLead : activeByPoleId.values().stream()
                .filter(d -> !isAutoChoreoBusy(d, now) && countViewersNearPole(d, viewerAttentionRadius) > 0)
                .max(Comparator.comparingInt(d -> countViewersNearPole(d, viewerAttentionRadius)))
                .orElseGet(() -> activeByPoleId.values().stream()
                        .filter(d -> !isAutoChoreoBusy(d, now))
                        .findFirst().orElse(null));
        if (lead == null) return false;
        return triggerTwinSpotlightDuet(lead, null, 22_000L, forceGuestDoor, false);
    }

    private boolean triggerTwinSpotlightDuet(ActiveDancer lead, @Nullable Player requester, long durMs,
                                             boolean preferDoorPartner, boolean asPaidEncore) {
        long now = System.currentTimeMillis();
        if (isAutoChoreoBusy(lead, now)) return false;
        List<DancerDoorSpec> doors = butlerService != null ? butlerService.getDancerDoorSpecs() : Collections.emptyList();

        // Option A: If Dancers Door is configured AND preferDoorPartner, walk a guest partner out onto this same pole!
        if (preferDoorPartner && !doors.isEmpty() && activeGuestPartners.isEmpty()) {
            DancerDoorSpec door = findClosestDoor(doors, lead.station.getBaseLocation());
            PerformerPersona guestPersona = pickNextReplacementPersona(lead);
            if (door != null && guestPersona != null
                    && lead.station.getBaseLocation() != null
                    && door.spawnLoc().getWorld().equals(lead.station.getBaseLocation().getWorld())) {
                ActiveDancer guest = new ActiveDancer(lead.station);
                guest.duetGuestPartner = true;
                applyPersonaToActiveDancer(guest, guestPersona);
                guest.syncPartnerKey = lead.station.getId();
                guest.pendingGuestEncoreMove = (asPaidEncore || requester != null) ? EncoreMove.TWIN_STAGE_DUET : null;
                guest.currentX = door.spawnLoc().getX();
                guest.currentY = door.spawnLoc().getY();
                guest.currentZ = door.spawnLoc().getZ();
                Location spawnAt = door.spawnLoc().clone();
                spawnAt.setDirection(door.doorMidpoint().toVector().subtract(spawnAt.toVector()).setY(0));

                if (spawnNpcForDancer(guest, spawnAt, false)) {
                    guest.doorStationId = door.stationId();
                    guest.doorHolderKey = "guest_duet_" + System.nanoTime();
                    guest.doorSpawnSpot = door.spawnLoc().clone();
                    guest.doorInsideSpot = door.insideDoor().clone();
                    guest.doorMidpoint = door.doorMidpoint().clone();
                    guest.doorOutsideSpot = door.outsideDoor().clone();
                    guest.doorOutDir = door.outDir().clone();
                    guest.lastNavProgressAtMs = now;
                    guest.lastNavProgressLoc = spawnAt.clone();
                    guest.tempOverheadText = "&#EC4899✦ ᴅᴜᴇᴛ ᴇɴᴛʀᴀɴᴄᴇ~ ✦";
                    guest.tempOverheadUntilMs = now + 5000L;
                    guest.state = ChoreoState.DOOR_EXITING_BACKSTAGE;
                    guest.stateEnteredAtMs = now;
                    guest.stateDurationMs = 7000L;
                    guest.encoreLockUntilMs = now + 22_000L;

                    lead.encoreLockUntilMs = now + 20_000L;
                    lead.syncPartnerKey = guest.doorHolderKey;
                    lead.lastEngagedAtMs = now;
                    lead.tempOverheadText = "&#FACC15✦ ᴅᴜᴇᴛ sᴛᴀʀᴛɪɴɢ~ ✦";
                    lead.tempOverheadUntilMs = now + 8000L;
                    transitionState(lead, ChoreoState.TEASE_WINK, now, 20_000L);

                    activeGuestPartners.put(guest.doorHolderKey, guest);
                    activeByNpcId.put(guest.npc.getId(), guest);
                    guest.npc.getNavigator().setTarget(guest.doorInsideSpot);
                    return true;
                }
            }
        }

        // Option B: Sync lead with closest idle pole partner side-by-side!
        ActiveDancer partner = activeByPoleId.values().stream()
                .filter(d -> d != lead && !isAutoChoreoBusy(d, now)
                        && horizontalDistSq(d.station.getBaseLocation(), lead.station.getBaseLocation()) <= 18.0 * 18.0)
                .min(Comparator.comparingDouble(d -> horizontalDistSq(d.station.getBaseLocation(), lead.station.getBaseLocation())))
                .orElse(null);

        if (partner != null) {
            boolean paid = asPaidEncore || requester != null;
            lead.syncPartnerKey = partner.station.getId();
            partner.syncPartnerKey = lead.station.getId();
            lead.dualEncoreSlot = -1;
            partner.dualEncoreSlot = -1;
            lead.activeEncoreMove = paid ? EncoreMove.TWIN_STAGE_DUET : null;
            partner.activeEncoreMove = paid ? EncoreMove.TWIN_STAGE_DUET : null;
            lead.encoreLockUntilMs = paid ? (now + durMs) : 0L;
            partner.encoreLockUntilMs = paid ? (now + durMs) : 0L;
            lead.lastEngagedAtMs = now;
            partner.lastEngagedAtMs = now;
            lead.tempOverheadText = "&#EC4899✦ sʏɴᴄᴇᴅ ᴅᴜᴇᴛ ✦";
            lead.tempOverheadUntilMs = now + durMs;
            partner.tempOverheadText = "&#EC4899✦ sʏɴᴄᴇᴅ ᴅᴜᴇᴛ ✦";
            partner.tempOverheadUntilMs = now + durMs;
            ChoreoState duetState = paid ? ChoreoState.ENCORE_SHOW : ChoreoState.DUET_POLE_SYNC;
            transitionState(lead, duetState, now, durMs);
            transitionState(partner, duetState, now, durMs);
            return true;
        }

        // Single-pole fallback if alone on stage
        if (requester != null) {
            lead.activeEncoreMove = EncoreMove.CHAMPAGNE_HALO;
            lead.dualEncoreSlot = -1;
            lead.encoreLockUntilMs = now + EncoreMove.CHAMPAGNE_HALO.durationMs();
            transitionState(lead, ChoreoState.ENCORE_SHOW, now, EncoreMove.CHAMPAGNE_HALO.durationMs());
            return true;
        }
        return false;
    }

    private void announceToStageCrowd(Location center, double radius, String message) {
        if (center == null || center.getWorld() == null) return;
        double rSq = radius * radius;
        for (Player p : center.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(center) <= rSq) {
                DCMessage.sendEvent(p, message);
            }
        }
    }

    // =========================================================================
    // Listeners: NPC Click (GUI + Fast Shift-Tip), ChunkLoad, Quit
    // =========================================================================

    private class DancerCitizensListener implements Listener {
        @EventHandler(priority = EventPriority.LOWEST)
        public void onNpcRightClick(NPCRightClickEvent event) {
            handleDancerClick(event.getClicker(), event.getNPC(), event, false);
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void onNpcLeftClick(NPCLeftClickEvent event) {
            handleDancerClick(event.getClicker(), event.getNPC(), event, true);
        }
    }

    private void handleDancerClick(Player clicker, NPC npc, org.bukkit.event.Cancellable event, boolean leftClick) {
        if (npc == null) return;
        ActiveDancer dancer = activeByNpcId.get(npc.getId());
        if (dancer == null) return;
        event.setCancelled(true);

        long now = System.currentTimeMillis();
        Long until = clickDebounceUntil.get(clicker.getUniqueId());
        if (until != null && now < until) return;
        clickDebounceUntil.put(clicker.getUniqueId(), now + 350L);

        if (dancer.state == ChoreoState.DOOR_EXITING_STAGE || dancer.state == ChoreoState.DOOR_ENTERING_BACKSTAGE) {
            DCMessage.sendInfo(clicker, dancer.station.getStyle().hexColor()
                    + ChatColor.stripColor(ColorUtil.colorize(dancer.getActiveDisplayName()))
                    + ": &#FBCFE8Heading backstage between sets — catch my replacement walking out now~");
            return;
        }

        if (dancer.station.getStyle().isVipOnly() && vipService != null && !vipService.isAuthorized(clicker)) {
            clicker.playSound(clicker.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.85f, 1.0f);
            DCMessage.sendWarning(clicker, "Velvet Stage: &#FDE047VIP Stage performers are reserved exclusively for &#FACC15VIP Casino Pass &#FDE047guests.");
            return;
        }

        dancer.lastEngagedAtMs = now;
        ActiveDancer co = getCoDancerOnSamePole(dancer);
        if (co != null) co.lastEngagedAtMs = now;

        // Fast 1-click tip when sneaking while holding a Casino Chip!
        ItemStack held = clicker.getInventory().getItemInMainHand();
        if (clicker.isSneaking() && isVegasChip(held)) {
            double onePrice = getOneChipValue(held);
            if (onePrice > 0.0) {
                if (held.getAmount() > 1) {
                    held.setAmount(held.getAmount() - 1);
                } else {
                    clicker.getInventory().setItemInMainHand(null);
                }
                clicker.updateInventory();
                processGuiChipTip(clicker, dancer, onePrice, 1);
                return;
            }
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (clicker.isOnline()) {
                CasinoDancerGUI.open(CasinoDancerService.this, dancer, clicker, 0);
            }
        });
    }

    @EventHandler
    public void onPlayerJoinSkinRefresh(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> refreshDancerSkinsForPlayer(p), 10L);
    }

    @EventHandler
    public void onPlayerChangedWorldSkinRefresh(PlayerChangedWorldEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> refreshDancerSkinsForPlayer(p), 8L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleportSkinRefresh(PlayerTeleportEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;
        if (from.getWorld() != null && from.getWorld().equals(to.getWorld()) && from.distanceSquared(to) < 196.0) {
            return;
        }
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> refreshDancerSkinsForPlayer(p), 6L);
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        World w = event.getWorld();
        int cx = event.getChunk().getX();
        int cz = event.getChunk().getZ();
        for (Entity e : event.getChunk().getEntities()) {
            if (e.getScoreboardTags().contains(TAG_DANCER_HOLO)) {
                boolean owned = activeByPoleId.values().stream()
                        .anyMatch(d -> d.overheadHolo != null && d.overheadHolo.getUniqueId().equals(e.getUniqueId()))
                        || activeGuestPartners.values().stream()
                        .anyMatch(d -> d.overheadHolo != null && d.overheadHolo.getUniqueId().equals(e.getUniqueId()));
                if (!owned) e.remove();
            }
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!w.isChunkLoaded(cx, cz)) return;
            for (PoleStation st : poleStations.values()) {
                if (st.getWorldName() != null && st.getWorldName().equalsIgnoreCase(w.getName())
                        && (((int) Math.floor(st.getPoleX())) >> 4) == cx
                        && (((int) Math.floor(st.getPoleZ())) >> 4) == cz) {
                    spawnPoleDancerIfLoaded(st);
                }
            }
        }, 2L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        globalFlirtCooldown.remove(uid);
        lastFlirtLineByPlayer.remove(uid);
        clickDebounceUntil.remove(uid);
        patronSpotlightUntilMs.remove(uid);
    }

    // =========================================================================
    // Admin Setup Commands (Routed via /casinobutler setpole|scanpoles|shift|duet|delpole|poles)
    // =========================================================================

    public boolean handlePoleSubcommand(CommandSender sender, String sub, String[] args) {
        switch (sub) {
            case "setpole" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Run this command in-game beside a placed club pole.");
                    return true;
                }
                if (args.length < 2) {
                    DCMessage.sendHelp(p, "Usage: &#FFFFFF/casinobutler setpole <poleId> [club|vipclub] [DisplayName...]");
                    return true;
                }
                String poleId = args[1].toLowerCase(Locale.ROOT);
                DancerStyle style = args.length >= 3
                        ? DancerStyle.fromString(args[2])
                        : ((vipService != null && vipService.isInVipZone(p.getLocation())) ? DancerStyle.VIP_CLUB : DancerStyle.CLUB);

                List<PerformerPersona> roster = personaRoster.isEmpty() ? DEFAULT_PERSONAS : personaRoster;
                PerformerPersona persona = roster.get(poleStations.size() % roster.size());
                String dispName = args.length >= 4
                        ? String.join(" ", Arrays.copyOfRange(args, 3, args.length))
                        : persona.displayName();
                if (!dispName.contains("&") && !dispName.contains("&#")) {
                    dispName = style.hexColor() + "&l" + dispName;
                }

                Location foundPole = resolveClosestPoleFurniture(p.getLocation(), 6.5);
                Location anchor = foundPole != null ? foundPole : p.getLocation();
                double floorY = defaultFloorY;
                double topY = defaultTopY;
                // Keep Y:139..143 whenever placed in that elevation band; adapt automatically if installed elsewhere!
                if (anchor.getY() < defaultFloorY - 2.5 || anchor.getY() > defaultTopY + 1.5) {
                    floorY = Math.floor(anchor.getY());
                    topY = floorY + 4.0;
                }

                PoleStation created = new PoleStation(
                        poleId, style, dispName, anchor.getWorld().getName(),
                        anchor.getX(), floorY, topY, anchor.getZ(), defaultOrbitRadius,
                        0, persona.skinName(), persona.skinValue(), persona.skinSignature()
                );
                PoleStation old = poleStations.put(poleId, created);
                if (old != null) destroyActiveDancer(activeByPoleId.get(poleId));
                savePolesToConfig();
                spawnPoleDancerIfLoaded(created);

                String snappedNote = foundPole != null ? " &#34D399(snapped exact to " + poleFurnitureId + ")" : " &#FDE047(player coords — stand closer to snap)";
                DCMessage.sendGeneral(p, "Set Stage Pole &#FFFFFF" + poleId + " &#0CBF93(" + style.displayName()
                        + " &8| &#FFFFFFY:" + (int) floorY + ".." + (int) topY + "&#0CBF93)" + snappedNote);
                return true;
            }
            case "scanpoles" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Run this command in-game inside the club stage room.");
                    return true;
                }
                double radius = 35.0;
                if (args.length >= 2) {
                    try { radius = Math.max(5.0, Math.min(80.0, Double.parseDouble(args[1]))); } catch (NumberFormatException ignored) {}
                }
                List<Location> discovered = scanDistinctPolesInWorld(p.getLocation(), radius);
                if (discovered.isEmpty()) {
                    DCMessage.sendWarning(p, "No &#FFFFFF" + poleFurnitureId + " &#FDE047installations found within &#FFFFFF" + (int) radius + " &#FDE047blocks.");
                    return true;
                }

                List<PerformerPersona> roster = personaRoster.isEmpty() ? DEFAULT_PERSONAS : personaRoster;
                int added = 0;
                for (Location poleLoc : discovered) {
                    boolean alreadyBound = false;
                    for (PoleStation st : poleStations.values()) {
                        if (st.getWorldName().equalsIgnoreCase(poleLoc.getWorld().getName())
                                && Math.hypot(st.getPoleX() - poleLoc.getX(), st.getPoleZ() - poleLoc.getZ()) < 1.15) {
                            alreadyBound = true;
                            break;
                        }
                    }
                    if (alreadyBound) continue;

                    int nextIdx = poleStations.size();
                    String nextId = "pole" + (nextIdx + 1);
                    while (poleStations.containsKey(nextId)) {
                        nextIdx++;
                        nextId = "pole" + (nextIdx + 1);
                    }
                    PerformerPersona persona = roster.get(poleStations.size() % roster.size());
                    DancerStyle detectedStyle = (vipService != null && vipService.isInVipZone(poleLoc))
                            ? DancerStyle.VIP_CLUB : persona.style();

                    double floorY = defaultFloorY;
                    double topY = defaultTopY;
                    if (poleLoc.getY() < defaultFloorY - 2.5 || poleLoc.getY() > defaultTopY + 1.5) {
                        floorY = Math.floor(poleLoc.getY());
                        topY = floorY + 4.0;
                    }

                    PoleStation created = new PoleStation(
                            nextId, detectedStyle, persona.displayName(), poleLoc.getWorld().getName(),
                            poleLoc.getX(), floorY, topY, poleLoc.getZ(), defaultOrbitRadius,
                            0, persona.skinName(), persona.skinValue(), persona.skinSignature()
                    );
                    poleStations.put(nextId, created);
                    spawnPoleDancerIfLoaded(created);
                    added++;
                }
                if (added > 0) savePolesToConfig();
                DCMessage.sendGeneral(p, "Auto-scanned &#FFFFFF" + discovered.size() + " &#0CBF93pole(s): bound &#FFFFFF"
                        + added + " &#0CBF93new dancer station(s) under Events/casino_dancers.yml!");
                return true;
            }
            case "shift", "rotatedancer", "rotatedancers" -> {
                if (butlerService == null || butlerService.getDancerDoorSpecs().isEmpty()) {
                    DCMessage.sendWarning(sender, "Assign a Dancers backstage door first with &#FFFFFF/casinobutler setspawn <id> dancers &#FDE047and &#FFFFFF/casinobutler setdoor <id>&#FDE047!");
                    return true;
                }
                ActiveDancer target = args.length >= 2
                        ? activeByPoleId.get(args[1].toLowerCase(Locale.ROOT))
                        : activeByPoleId.values().stream()
                        .filter(d -> !isMoveLocked(d, System.currentTimeMillis()))
                        .findFirst().orElse(null);
                if (target == null) {
                    DCMessage.sendWarning(sender, "No idle pole performer available to swap shifts right now.");
                    return true;
                }
                if (triggerShiftRotation(target, null)) {
                    DCMessage.sendGeneral(sender, "Started backstage shift swap on &#FFFFFF" + target.station.getId() + "&#0CBF93!");
                } else {
                    DCMessage.sendWarning(sender, "Performer is busy right now or no Dancers door matched world.");
                }
                return true;
            }
            case "duet" -> {
                long nowMs = System.currentTimeMillis();
                ActiveDancer lead = args.length >= 2
                        ? activeByPoleId.get(args[1].toLowerCase(Locale.ROOT))
                        : activeByPoleId.values().stream()
                        .filter(d -> !isAutoChoreoBusy(d, nowMs) && countViewersNearPole(d, viewerAttentionRadius) > 0)
                        .max(Comparator.comparingInt(d -> countViewersNearPole(d, viewerAttentionRadius)))
                        .orElseGet(() -> activeByPoleId.values().stream()
                                .filter(d -> !isAutoChoreoBusy(d, nowMs))
                                .findFirst().orElse(null));
                if (lead == null) {
                    DCMessage.sendWarning(sender, "No available stage performer to start a synced duet right now.");
                    return true;
                }
                boolean hasDoor = butlerService != null && !butlerService.getDancerDoorSpecs().isEmpty();
                if (triggerTwinSpotlightDuet(lead, null, 22_000L, hasDoor, false)) {
                    DCMessage.sendGeneral(sender, "Launched synced &#EC48992-Girl Stage Duet &#0CBF93on &#FFFFFF" + lead.station.getId() + "&#0CBF93!");
                } else {
                    DCMessage.sendWarning(sender, "Could not start duet — ensure performers or Dancers door are nearby.");
                }
                return true;
            }
            case "delpole", "removepole" -> {
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/casinobutler delpole <poleId>");
                    return true;
                }
                String id = args[1].toLowerCase(Locale.ROOT);
                PoleStation removed = poleStations.remove(id);
                if (removed == null) {
                    DCMessage.sendError(sender, "Stage pole &#FFFFFF" + id + " &#FCA5A5not found.");
                    return true;
                }
                destroyActiveDancer(activeByPoleId.remove(id));
                savePolesToConfig();
                DCMessage.sendGeneral(sender, "Removed Stage Pole &#FFFFFF" + id + " &#0CBF93and despawned its performer.");
                return true;
            }
            case "poles", "dancers" -> {
                if (poleStations.isEmpty()) {
                    DCMessage.sendInfo(sender, "No Club Stage Poles configured yet. Stand in the club and run &#FFFFFF/casinobutler scanpoles&#BAE6FD!");
                    return true;
                }
                DCMessage.sendInfo(sender, "Configured Stage Poles (&f" + poleStations.size() + "&#BAE6FD):");
                for (PoleStation st : poleStations.values()) {
                    ActiveDancer active = activeByPoleId.get(st.getId());
                    String stateLabel = active != null
                            ? " &#34D399[" + ChatColor.stripColor(ColorUtil.colorize(active.getActiveDisplayName())) + " - " + active.state.name() + "]"
                            : " &#94A3B8[UNLOADED]";
                    DCMessage.sendHelp(sender, "&8• &#FFFFFF" + st.getId() + " " + st.getStyle().hexColor() + st.getStyle().name()
                            + String.format(Locale.US, " &8@ (%.2f, Y:%.0f..%.0f, %.2f)", st.getPoleX(), st.getFloorY(), st.getTopY(), st.getPoleZ())
                            + stateLabel);
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    public List<String> getPoleIds() {
        return new ArrayList<>(poleStations.keySet());
    }

    // =========================================================================
    // MyFurniture Pole Snapping & Vegas Chip Integration Helpers
    // =========================================================================

    private void ensureMyFurnitureReflection() {
        if (mfInit) return;
        mfInit = true;
        try {
            Class<?> mgrCls = Class.forName("com.ssomar.myfurniture.furniture.placedfurniture.FurniturePlacedManager");
            mfPlacedMgr = mgrCls.getMethod("getInstance").invoke(null);
            mfPlacedNearMethod = mgrCls.getMethod("getFurniturePlacedNear", Location.class, double.class);
            mfPlacedByEntityMethod = mgrCls.getMethod("getFurniturePlaced", Entity.class);
            mfTargetByPlayerMethod = mgrCls.getMethod("getFurniturePlacedDisplayTargetByPlayer", Player.class);
            try { mfAllPlacedMethod = mgrCls.getMethod("getAllFurniturePlaced"); } catch (Throwable ignored) {}

            Class<?> targetCls = Class.forName("com.ssomar.myfurniture.furniture.placedfurniture.TargetResult");
            mfTargetGetPlacedMethod = targetCls.getMethod("getFurniturePlaced");

            Class<?> placedCls = Class.forName("com.ssomar.myfurniture.furniture.placedfurniture.FurniturePlaced");
            mfPlacedGetIdMethod = placedCls.getMethod("getFurnitureID");
            mfPlacedGetLocMethod = placedCls.getMethod("getLocation");
        } catch (Throwable t) {
            plugin.getLogger().warning("[CasinoDancers] MyFurniture hook unavailable: " + t.getMessage());
        }
    }

    private @Nullable Location resolveClosestPoleFurniture(@Nullable Location ref, double radius) {
        if (ref == null || ref.getWorld() == null) return null;
        if (Bukkit.getPluginManager().getPlugin("MyFurniture") == null) return null;
        ensureMyFurnitureReflection();
        if (mfPlacedMgr == null) return null;

        Location best = null;
        double bestDistSq = radius * radius;
        try {
            if (mfPlacedNearMethod != null) {
                Object res = mfPlacedNearMethod.invoke(mfPlacedMgr, ref, radius);
                if (res instanceof Iterable<?> list) {
                    for (Object candidate : list) {
                        if (candidate == null) continue;
                        String id = mfPlacedGetIdMethod != null ? String.valueOf(mfPlacedGetIdMethod.invoke(candidate)) : null;
                        if (id == null || !id.equalsIgnoreCase(poleFurnitureId)) continue;
                        Object rawLoc = mfPlacedGetLocMethod != null ? mfPlacedGetLocMethod.invoke(candidate) : null;
                        if (!(rawLoc instanceof Location l) || l.getWorld() == null || !l.getWorld().equals(ref.getWorld())) continue;
                        double dSq = horizontalDistSq(ref, l);
                        if (dSq < bestDistSq) {
                            bestDistSq = dSq;
                            best = l.clone();
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}

        if (best == null && mfPlacedByEntityMethod != null) {
            try {
                for (Entity ent : ref.getWorld().getNearbyEntities(ref, radius, 5.0, radius)) {
                    Object opt = mfPlacedByEntityMethod.invoke(mfPlacedMgr, ent);
                    Object cand = (opt instanceof Optional<?> o) ? o.orElse(null) : opt;
                    if (cand == null) continue;
                    String id = mfPlacedGetIdMethod != null ? String.valueOf(mfPlacedGetIdMethod.invoke(cand)) : null;
                    if (id == null || !id.equalsIgnoreCase(poleFurnitureId)) continue;
                    Location l = ent.getLocation();
                    double dSq = horizontalDistSq(ref, l);
                    if (dSq < bestDistSq) {
                        bestDistSq = dSq;
                        best = l.clone();
                    }
                }
            } catch (Throwable ignored) {}
        }
        return best;
    }

    private List<Location> scanDistinctPolesInWorld(Location origin, double radius) {
        List<Location> raw = new ArrayList<>();
        if (origin == null || origin.getWorld() == null) return raw;
        if (Bukkit.getPluginManager().getPlugin("MyFurniture") != null) {
            ensureMyFurnitureReflection();
            if (mfPlacedMgr != null && mfPlacedNearMethod != null) {
                try {
                    Object res = mfPlacedNearMethod.invoke(mfPlacedMgr, origin, radius);
                    if (res instanceof Iterable<?> list) {
                        for (Object candidate : list) {
                            if (candidate == null) continue;
                            String id = mfPlacedGetIdMethod != null ? String.valueOf(mfPlacedGetIdMethod.invoke(candidate)) : null;
                            if (id == null || !id.equalsIgnoreCase(poleFurnitureId)) continue;
                            Object rawLoc = mfPlacedGetLocMethod != null ? mfPlacedGetLocMethod.invoke(candidate) : null;
                            if (rawLoc instanceof Location l && l.getWorld() != null && l.getWorld().equals(origin.getWorld())) {
                                raw.add(l.clone());
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
        // Cluster stacked vertical poles (within 0.95 horizontal blocks) into single distinct X/Z axis centers
        List<Location> clustered = new ArrayList<>();
        for (Location cand : raw) {
            boolean merged = false;
            for (Location existing : clustered) {
                if (Math.hypot(existing.getX() - cand.getX(), existing.getZ() - cand.getZ()) <= 0.95) {
                    if (cand.getY() < existing.getY()) {
                        existing.setY(cand.getY());
                    }
                    merged = true;
                    break;
                }
            }
            if (!merged) {
                clustered.add(cand);
            }
        }
        clustered.sort(Comparator.comparingDouble(l -> horizontalDistSq(origin, l)));
        return clustered;
    }

    private void ensureVegasReflection() {
        if (vegasInit && vegasChipUtil != null) return;
        if (!Bukkit.getPluginManager().isPluginEnabled("Vegas")) return;
        vegasInit = true;
        try {
            Class<?> apiCls = Class.forName("com.github.Shimado.vegasapi.VegasAPI");
            vegasChipUtil = apiCls.getMethod("getChipUtil").invoke(null);
            if (vegasChipUtil == null) {
                Object vp = Bukkit.getPluginManager().getPlugin("Vegas");
                if (vp != null) vegasChipUtil = vp.getClass().getMethod("getChipUtil").invoke(vp);
            }
            if (vegasChipUtil != null) {
                Class<?> cuCls = vegasChipUtil.getClass();
                vegasIsChipMethod = cuCls.getMethod("isChip", ItemStack.class);
                vegasGetOnePriceMethod = cuCls.getMethod("getOneChipPrice", ItemStack.class);
                vegasGetChipsPriceMethod = cuCls.getMethod("getChipsPrice", ItemStack.class);
            }
        } catch (Throwable ignored) {}
    }

    public boolean isVegasChip(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        ensureVegasReflection();
        if (vegasChipUtil == null || vegasIsChipMethod == null) return false;
        try {
            return Boolean.TRUE.equals(vegasIsChipMethod.invoke(vegasChipUtil, stack));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public double getOneChipValue(@Nullable ItemStack stack) {
        if (!isVegasChip(stack) || vegasGetOnePriceMethod == null) return 0.0;
        try {
            Object v = vegasGetOnePriceMethod.invoke(vegasChipUtil, stack);
            return (v instanceof Number n) ? Math.max(0.0, n.doubleValue()) : 0.0;
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    public double getVegasChipsTotalValue(@Nullable ItemStack stack) {
        if (!isVegasChip(stack)) return 0.0;
        if (vegasGetChipsPriceMethod != null) {
            try {
                Object v = vegasGetChipsPriceMethod.invoke(vegasChipUtil, stack);
                if (v instanceof Number n) return Math.max(0.0, n.doubleValue());
            } catch (Throwable ignored) {}
        }
        return getOneChipValue(stack) * Math.max(1, stack.getAmount());
    }

    public double getHeldVegasChipValue(@Nullable Player player) {
        if (player == null) return 0.0;
        double main = getVegasChipsTotalValue(player.getInventory().getItemInMainHand());
        if (main > 0.0) return main;
        return getVegasChipsTotalValue(player.getInventory().getItemInOffHand());
    }

    public double getTotalInventoryChipsValue(@Nullable Player player) {
        if (player == null) return 0.0;
        double sum = 0.0;
        for (ItemStack slot : player.getInventory().getStorageContents()) {
            if (isVegasChip(slot)) sum += getVegasChipsTotalValue(slot);
        }
        return sum;
    }

    public List<ChipStackEntry> getInventoryChipEntries(Player player) {
        List<ChipStackEntry> out = new ArrayList<>();
        if (player == null) return out;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack st = contents[i];
            if (!isVegasChip(st)) continue;
            double one = getOneChipValue(st);
            if (one <= 0.0) continue;
            out.add(new ChipStackEntry(i, st.clone(), one, st.getAmount(), one * st.getAmount()));
        }
        return out;
    }

    public boolean consumeSlotChip(Player player, int slotIndex, int count) {
        if (player == null || slotIndex < 0) return false;
        ItemStack st = player.getInventory().getItem(slotIndex);
        if (!isVegasChip(st)) return false;
        int take = Math.max(1, Math.min(st.getAmount(), count));
        if (st.getAmount() > take) {
            st.setAmount(st.getAmount() - take);
            player.getInventory().setItem(slotIndex, st);
        } else {
            player.getInventory().setItem(slotIndex, null);
        }
        player.updateInventory();
        return true;
    }

    /**
     * Greedily consumes Casino Chips summing to at least {@code minTarget} using largest denominations <= remaining first.
     */
    public boolean consumeInventoryChipsAtLeast(Player player, double minTarget) {
        if (player == null || minTarget <= 0.0) return false;
        List<ChipStackEntry> entries = getInventoryChipEntries(player);
        double totalAvail = entries.stream().mapToDouble(ChipStackEntry::totalValue).sum();
        if (totalAvail + 1e-6 < minTarget) return false;

        // Sort descending by single chip denomination to minimize overpayment
        entries.sort((a, b) -> Double.compare(b.unitValue(), a.unitValue()));
        double remaining = minTarget;
        Map<Integer, Integer> toDeduct = new LinkedHashMap<>();

        // Pass 1: Fit denominations <= remaining cleanly
        for (ChipStackEntry e : entries) {
            if (remaining <= 1e-6) break;
            if (e.unitValue() <= remaining + 1e-6) {
                int needed = (int) Math.min(e.amount(), Math.floor((remaining + 1e-6) / e.unitValue()));
                if (needed > 0) {
                    toDeduct.merge(e.slotIndex(), needed, Integer::sum);
                    remaining -= needed * e.unitValue();
                }
            }
        }
        // Pass 2: If remainder left, consume smallest single chip >= remainder
        if (remaining > 1e-6) {
            ChipStackEntry smallestCover = null;
            for (ChipStackEntry e : entries) {
                int already = toDeduct.getOrDefault(e.slotIndex(), 0);
                if (e.amount() - already <= 0) continue;
                if (smallestCover == null || e.unitValue() < smallestCover.unitValue()) {
                    smallestCover = e;
                }
            }
            if (smallestCover != null) {
                toDeduct.merge(smallestCover.slotIndex(), 1, Integer::sum);
                remaining -= smallestCover.unitValue();
            }
        }
        if (remaining > 1e-6) return false;

        for (Map.Entry<Integer, Integer> dec : toDeduct.entrySet()) {
            consumeSlotChip(player, dec.getKey(), dec.getValue());
        }
        return true;
    }

    // =========================================================================
    // Math & Effect Utilities
    // =========================================================================

    private @Nullable ActiveDancer findClosestLoadedDancer(Location loc, double maxRadius) {
        if (loc == null || loc.getWorld() == null) return null;
        ActiveDancer best = null;
        double bestDistSq = maxRadius * maxRadius;
        for (ActiveDancer d : activeByPoleId.values()) {
            if (!d.station.getWorldName().equalsIgnoreCase(loc.getWorld().getName())) continue;
            if (d.npc == null || !d.npc.isSpawned()) continue;
            if (Math.abs(d.station.getFloorY() - loc.getY()) > 4.5) continue;
            double dx = loc.getX() - d.station.getPoleX();
            double dz = loc.getZ() - d.station.getPoleZ();
            double dSq = (dx * dx) + (dz * dz);
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                best = d;
            }
        }
        return best;
    }

    private int countViewersNearPole(ActiveDancer dancer, double maxRadius) {
        if (dancer == null || dancer.station.getWorldName() == null) return 0;
        World w = Bukkit.getWorld(dancer.station.getWorldName());
        if (w == null) return 0;
        double maxSq = maxRadius * maxRadius;
        int count = 0;
        for (Player p : w.getPlayers()) {
            if (!p.isOnline() || p.getGameMode() == GameMode.SPECTATOR) continue;
            Location pl = p.getLocation();
            if (Math.abs(pl.getY() - dancer.station.getFloorY()) > 5.0) continue;
            double dx = pl.getX() - dancer.station.getPoleX();
            double dz = pl.getZ() - dancer.station.getPoleZ();
            if ((dx * dx) + (dz * dz) <= maxSq) {
                count++;
            }
        }
        return count;
    }

    private @Nullable Player findClosestViewer(World w, double x, double y, double z, double maxRadius) {
        Location c = new Location(w, x, y, z);
        double maxSq = maxRadius * maxRadius;
        Player best = null;
        double bestSq = maxSq;
        for (Player p : w.getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            double dSq = p.getLocation().distanceSquared(c);
            if (dSq <= bestSq) {
                bestSq = dSq;
                best = p;
            }
        }
        return best;
    }

    private void spawnStyleSparkle(World w, DancerStyle style, Location at) {
        Color dustColor = style.isVipOnly() ? Color.fromRGB(244, 63, 94) : Color.fromRGB(236, 72, 153);
        try {
            w.spawnParticle(Particle.DUST, at, 1, 0.14, 0.12, 0.14, new Particle.DustOptions(dustColor, 1.0f));
        } catch (Throwable ignored) {}
        if (rng.nextInt(3) == 0) {
            w.spawnParticle(Particle.END_ROD, at, 1, 0.15, 0.1, 0.15, 0.01);
        }
    }

    private void spawnBlownKissTrail(World w, Location from, Location to) {
        Vector step = to.toVector().subtract(from.toVector());
        double len = step.length();
        if (len < 0.2) return;
        step.normalize();
        int dots = Math.min(5, Math.max(2, (int) len));
        for (int i = 1; i <= dots; i++) {
            double dist = (len * i) / (dots + 1);
            Location pt = from.clone().add(step.clone().multiply(dist));
            w.spawnParticle(Particle.HEART, pt, 1, 0.06, 0.06, 0.06, 0.01);
        }
    }

    public String resolveClubNicknameWord(Player player) {
        if (vipService == null || player == null || !vipService.isAuthorized(player)) return "Guest";
        ClubNickname n = vipService.getPrefs(player.getUniqueId()).clubNickname();
        return n != null ? n.displayTitle() : "Babe";
    }

    public String resolveClubFlirtSalutation(Player player) {
        if (vipService == null || player == null || !vipService.isAuthorized(player)) return "Sweetie";
        ClubNickname n = vipService.getPrefs(player.getUniqueId()).clubNickname();
        return n != null ? n.displayTitle() : "Babe";
    }

    public String resolveHonorificWord(Player player) {
        return resolveClubNicknameWord(player);
    }

    public Collection<PoleStation> getPoleStations() {
        return Collections.unmodifiableCollection(poleStations.values());
    }

    public static String formatMoney(double val) {
        return String.format(Locale.US, "%,.0f", Math.max(0.0, val));
    }

    private static double horizontalDistSq(@Nullable Location a, @Nullable Location b) {
        if (a == null || b == null || a.getWorld() == null || !a.getWorld().equals(b.getWorld())) return Double.MAX_VALUE;
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return (dx * dx) + (dz * dz);
    }

    private static float computeHorizontalYaw(Location from, Location to) {
        Vector dir = to.toVector().subtract(from.toVector()).setY(0);
        if (dir.lengthSquared() < 0.0001) return from.getYaw();
        Location tmp = from.clone().setDirection(dir);
        return tmp.getYaw();
    }

    private static float computeVerticalPitch(Location fromEye, Location toTarget) {
        Vector dir = toTarget.toVector().subtract(fromEye.toVector());
        if (dir.lengthSquared() < 0.0001) return 0f;
        Location tmp = fromEye.clone().setDirection(dir);
        return tmp.getPitch();
    }

    private static float approachAngle(float currentDeg, float targetDeg, float maxStepDeg) {
        float diff = ((targetDeg - currentDeg + 540.0f) % 360.0f) - 180.0f;
        if (Math.abs(diff) <= maxStepDeg) return targetDeg;
        return currentDeg + Math.copySign(maxStepDeg, diff);
    }

    private static double normalizeAngleRad(double rad) {
        double twoPi = Math.PI * 2.0;
        double out = (rad + Math.PI) % twoPi;
        if (out < 0) out += twoPi;
        return out - Math.PI;
    }

    private static double approachAngleRad(double cur, double target, double maxStep) {
        double diff = normalizeAngleRad(target - cur);
        if (Math.abs(diff) <= maxStep) return target;
        return cur + Math.copySign(maxStep, diff);
    }
}
