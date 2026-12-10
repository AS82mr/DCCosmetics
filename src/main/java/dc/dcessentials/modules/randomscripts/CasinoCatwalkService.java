package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.core.util.PluginPaths;
import dc.dcessentials.modules.npc.skin.SkinProcessor;
import dc.dcessentials.modules.npc.venue.NpcNavHelper;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCLeftClickEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.trait.LookClose;
import net.citizensnpcs.trait.SkinTrait;
import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Puente Romano / Marbella Supperclub Catwalk Performer Engine ({@code Events/casino_catwalk.yml}).
 * <p>
 * Drives an 8-member roster (6 female + 2 six-pack male performers) entering through
 * {@code CasinoButlerService.Section.CLUB_DANCERS} ("clubdancers") secret doors, strutting
 * 1–2 chill runway loops across the 3-block catwalk {@code (115, 131, 318)..(91, 131, 316)}
 * past the 3 stage poles ({@code X=96, 103, 110; Z=317; Y=132..137}), with single-color ambient
 * supperclub floor ripples and subtle GTA 6 trouble escalation into the Club Bouncer.
 */
public class CasinoCatwalkService implements Listener, CommandExecutor, TabCompleter {

    public enum CatwalkState {
        DOOR_ENTERING,
        DOOR_EXITING_INWARD,
        APPROACH_STAIRS,
        RUNWAY_WALK,
        POLE_DANCE,
        CHAMPAGNE_TRAIN,
        EXIT_STAIRS,
        WALKING_TO_DOOR
    }

    private static final class CatwalkPerformer {
        final String id;
        final String displayName;
        final String colorCode; // short legacy color+bold e.g. "&d&l"
        final boolean male;
        String skinValue;
        String skinSignature;

        CatwalkPerformer(String id, String displayName, String colorCode, boolean male, String skinValue, String skinSignature) {
            this.id = id;
            this.displayName = displayName;
            this.colorCode = colorCode;
            this.male = male;
            this.skinValue = skinValue != null ? skinValue : "";
            this.skinSignature = skinSignature != null ? skinSignature : "";
        }
    }

    private static final class ActiveWalker {
        final CatwalkPerformer performer;
        final NPC npc;
        final String sessionKey;
        final @Nullable CasinoButlerService.DancerDoorSpec door;
        CatwalkState state;
        int targetLaps;
        int currentLap = 0;
        int waypointIdx = 0;
        long stateStartedMs = System.currentTimeMillis();
        long poseEndsAtMs = 0L;
        long poleStartedAtMs = 0L;
        double activePoleX = 0.0;
        double activePoleZ = 0.0;
        double poleEntryAngle = 0.0;
        int activePoleBlockX = -1;
        int poleDuetSlot = 0;
        int trainSlot = -1;
        long nextSkinCheckMs = 0L;
        long nextTouchMsgMs = 0L;
        long lastProgressAtMs = System.currentTimeMillis();
        @Nullable Location lastProgressLoc;
        final List<Location> runwayRoute = new ArrayList<>();
        Location currentTarget;

        ActiveWalker(CatwalkPerformer performer, NPC npc, String sessionKey,
                     @Nullable CasinoButlerService.DancerDoorSpec door, int targetLaps) {
            this.performer = performer;
            this.npc = npc;
            this.sessionKey = sessionKey;
            this.door = door;
            this.targetLaps = targetLaps;
        }
    }

    private static final class ActiveBubble {
        final dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.WorldLayeredBubble bubble;
        final Entity follow;
        final long expiresAtMs;
        ActiveBubble(dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.WorldLayeredBubble bubble, Entity follow, long expiresAtMs) {
            this.bubble = bubble;
            this.follow = follow;
            this.expiresAtMs = expiresAtMs;
        }
    }

    public static final String TAG_CATWALK_NPC = "dce_club_catwalk_npc";
    public static final String TAG_CATWALK_BUBBLE = "dce_club_catwalk_bubble";

    // Embedded signed MineSkin textures for the 8 Marbella Supperclub Catwalk performers (no 429 rate-limit fallback)
    private static final Map<String, String[]> DEFAULT_BAKED_SKINS = Map.of(
            "abbie", new String[]{
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5NTc5MDExNjI0MCwKICAicHJvZmlsZUlkIiA6ICI1OWJlOTUyY2EyNjc0OWE4OTM1YmQ5MGQxNmMyN2M4OCIsCiAgInByb2ZpbGVOYW1lIiA6ICJUaGVQZW5zcGlubmV1ciIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9jZmY0Yzc0YzE4MjZhNGNmN2FiNzEzZjA2ODJjMjMyMDkwMTc4MTY4ZjhmOWVhODlhNzc4MmJjYTkxZjkyMDRhIiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=",
                    "J8M0qm2ZoSXcDGqoTIHJTL/3FCe5f8F0scwK+wVAteFKgFTbHttOP9o4+JeBFpxfbjJB0xLgpSmhSlnFsBHJITGaSDpTJMgaRqUmu3EKkWMvG4tYFyVitdSKmorEKX1QcB9f8Ro+1PrgHh57cHeWiTj9ctIl9UviwuyTS8sTcYx3sCWxCuoFgXRShOiVBUJ4erU8AR0dlPHJx+nDbWNnymh8yf/iBfTKy6yDLL9HPQ7BObnhepJd6lgKIfYyfh/pDKP516ZjS15xvClex7nc3m6hlQ+wCBfGuPCbToJJD3pK7qjpnduadTcNwdWHum6C8gWV+W4oed3QvMZMognhyTfZjHDTqAIhwlGZQ3CVoa5H5BGYlFyDzxwANaoXRsw4h4kQffkuYI8Y+VzG72y9zo60e90kICCZN8PDnWWbA6wFMsNs7D2lN86MjeZk3paydbZnq+7AjF5Fc6GPhfU9qJj7zkkoDX1PobJnq0q4nbBXfXem+LHPb0RS/O2+V2dhXIK1Hktq3B/DEQzHwuXlUw8UbL/asKSbvOFNKyDZaXXpicLNoZwY3BdQxD/n8XEi8dQjRngrMjzdfCmuQWcwVaqL8lSsL9RHsqn5S50tMgNn9ARzAackirQv9JiNDJyCFv6CIta8VyeRbnKl4CkiDK4H/NEh3XwDGI/J16AUjPA="
            },
            "kira", new String[]{
                    "ewogICJ0aW1lc3RhbXAiIDogMTYyNDg5MDI4MjYyOSwKICAicHJvZmlsZUlkIiA6ICJmZDYwZjM2ZjU4NjE0ZjEyYjNjZDQ3YzJkODU1Mjk5YSIsCiAgInByb2ZpbGVOYW1lIiA6ICJSZWFkIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2E2ZmQ1NTJjMTYxOTYyMDQwYzczYThjMGRkYzY2NTI3Y2M0YjM3ZjhiMWVkMDY0M2IxMWJlMjdiZDFlODMzMDAiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==",
                    "Wyg8nNNWxEwNPChuL9SD/q7v11tkVUzrvaCS/5H3f+fgcDRPuDlaNz2uvEOWKPTNJmUsoNSKeSzBVL0XT3TmGtNxBZM+r2Cuc0TXb7WqHTyHxagsCKyny3A3h+kP26pZV6GYMygxkhHKfOU9ZK6UNej16evlrAEgBB/ds9FSfPEXx9fU7W95MHaTwtbh36SM8qWOkXk3PPiSc0rU6HbYGsHwKAWJlPDL+UMI627HMOMqXSkimUqkhr9iKmXt1Pb8uWld3ZbISKd3FnqkO6DkyjanlwrdWYQkxxvRwjbdD4PtfZ7zmfx6Ab1CXikig5fj0QAC2V/VHIXuxoP5q2MUfrrZfEATVM1pe+h0ctIH1ps9I/7VILI3vuLm2b3CH9f7X9IoITSvRRQlSxnlp5Wpu9SZGWAwrATkhUe8eGODXDryYstzN+fLJ9Q7XlSAPBsb2RvMctWeZP8LIIA3gGTA6ZuSE6VcWCEiW7tY1CUTlQTRttBBZfoFlINmQHaZeb6rld2PUral+CDLgQSihjy9BpxpUDqj/3B+UaSGg4hGDqtGFdqIzxEPKiXBoHI0XIkwWZSdRdz4O24U1bWvgIDFdBiwHJa+oKusyfbQKKN1ZvFnd6hZZ4aG0zvgpQdv1hUR2rD4i2dn7HGl95PN9/E3Z092cYlhniqM0sppn3sb7M4="
            },
            "bianca", new String[]{
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5NTc5MDEzMzMzMCwKICAicHJvZmlsZUlkIiA6ICI5ZjJiY2M1M2U4YzM0OTY4YTc5Yzc0NTExYWQ2NmQyYyIsCiAgInByb2ZpbGVOYW1lIiA6ICJLYWJveWlvIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzJlM2U5Y2UyNWJkMzdkYjdkOWJmNTkzZTYxZmFjYjA3YWYzNDhhZDVkOTcwMTM4YWUzN2NkOTg2NzczYzlmMzEiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==",
                    "OFnu+xjMans1CD3tl54N5XONT8sjx+5E+Y68vTtHi1cpqTYq0xBVWhcHg7tBekFqCMbDn28pUoGmDuII4IE/dJn7Qq0VFtyOr8TkgP9L+FAENjis3kMCwV45sdtpFtZ5kUhM/PiHJfHOZnXjdOyaA6IhRjunTf0xf5FTG5woisJITIF86zDQoVpq/jTUljcj9L7cpn7gRck8kYoHytZW/bFzPyAZmmYG7ALQww9R2DW1tnM1lUL/2oaMHlsQITR0Cl0MUEjNlD49e+u8+OtivVfhcYSmuRIY2aT4wslwzrZFGrQqC3RBxkyQjnkk84PNII97Krf93sb0LUGESDwu4TDMD0zsn2TubflrZKAMVEJ5GJxgqWm6jhjxSKrSUH5cEn6el4tGxjS9vbR77f3dYshm0tHDkwprB1dZD9qIRj8dghXcgRZiN4AND+DYKLPgaUwhQ94BUGSvWt8fYYZ6wQBHfR0t3kBegy4OtIzou4NWi03izPQkhm+qai10ubSv4aKtGc9dxZf7GV7e+E9wgCvLmp08lqjU910uHg6+9LHvkXdV5bt/rF6yC69uqgp0ml+6oqIu/q49rUGTWKTja/idUwQnAU23m/zA/2NRaUAFt7bqCq8FTf6MM58IwJZRM4wCBEUlIMBIR8cgaOmh7p/pqrN8Ys+K0ZESo3NJmXk="
            },
            "sasha", new String[]{
                    "ewogICJ0aW1lc3RhbXAiIDogMTc1MDcyNDU1ODIxNCwKICAicHJvZmlsZUlkIiA6ICJiMTM1MDRmMjMxOGI0OWNjYWFkZDcyYWVhYmMyNTQ1MCIsCiAgInByb2ZpbGVOYW1lIiA6ICJUeXBrZW4iLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMzgzMWZkNGEwM2EwYTNkNzc5MmI0MTZkZTI1NWIxZGUyOWIyN2QwN2QzYjMwOTYxNDMzZjUzOGM0YjMwZGI1NyIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9",
                    "E1wxLmosPYPlnmW3SunhbZiY5p+RaO46TfDFzKC2LeBHe5pP6HL7iy5Mef//SSI0j7yyBIOZP/Q8KN6Q0XrHxwuvzlA8c4oImAMZ9Yc25puVP7gnqVLlsk25DqnT2mKPAd2yg97KQDF7/VE9y1/MFZJaLQFB1hUrp0dArhpaOCOWaViSTezz7W/v6olGuZPrMFrke7xOXaFVP4fs6fVm5cuCxmplVRUpXsnUpkCmWWRf1XH36TTs4v+8IoYXWV1zMuhYphNsOAAg+GwyCCNXgDSSO1EQOeJFIVNJnRToVHLl5NLwMTS/dU2ySSlzZurimB0nQFI290ZoMp7ltytoZTEi9TuBO74xiBUiqdGGO5dPFW//lnEfbJbvyGbpJugxt8dZxlqmqyqLhtZvcKZF5IgHCiaOsJf+6RTprqOVRAuCtyCQaH/MSJ+Zky/cbf+zKNoXLRf8/ybWhoWSUknjwiLF98X4CBSZGZHYsOKc515p2y718+ZHsp+DHFp3y/tIRjGPjxHOaxA/L6LPG0ONbh78cCB/Nf5J1mw6vdtNNK14fwvCdIZn3HEoyGs1f2LYhkQ+UzGbVx1JvcLbO/wX6IfZzFXZjhXVDfuqs7lveT+BMW5lAbqeY69LjwQogvFoOfmcMOQyTL/Lur2SrOLtKeyVMOqH7eEvUo2rhs2SZ9A="
            },
            "minty", new String[]{
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5NTc5MDE1MDM2MSwKICAicHJvZmlsZUlkIiA6ICJjMWU1NzlmZjc0NjI0OTkzYTI5NTdlNjNjZGU5NDY1NyIsCiAgInByb2ZpbGVOYW1lIiA6ICJNaW5lU2tpbl8xNiIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS84ODAxNWE3MzViZmVhYTRjMzVhYzAzYmY3Y2VhOTZlMTFiNjgzYmI2MmIxMmFiNDQyYTkzNTA1OGFmYzNiZDNkIiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=",
                    "NBSajaNthd7gOO0Co1on+p6LE16spXLRTqva3Di0A/x5O6tFNEIUZWC64POcYq36I137gC6TfPz5ieXktsLrpzjLTBh/jnCJc7lBX9UHniI2/W41aYbeIdTAyuRi7ranp3ARYaCfJFaQc2p3LS3oq2eKC4WuKAx8FtBdy8+v8d5p9J5rgJY2Z6wyApgRSaa7NkqGLpQY5/Hb+G4SApuM5xYzCRFtpqjN4k6ihy00rZvmNnjoz6sm9rnhez8MKs4X6okSZ03At1MR2Hdx3pfuS2Fg8VDG09sBh9GJrY983NhMEMTWaI5K9xTdsREw5OEhPQOj/VY2EoLOZyN9g+gDv/MEWxSw4xiv31g5IOipd1C/+upH+xUqbbPJ5AkebzsAvb4eE74ls3jXDOD9doZzkBCad9jXJ0jg/eyIws3DjbZEEtmhyngMquCBekI7tSaICRZug9fnIJQADMxPWrvt2fPD84vu+JZs72/1Nb8umXD6/Lt6ZXgJQO2ycPrx3EcRmmR3Q2IKgnafSvokx9nIcODHWRooTqTb4coTG98RadMuYKv1QLoTWLVilCHppfs4sfmi8+Ny1Q4i2bIosSa220r9SNalCwyMeUieqIfujmNBAqfx3HzD0Fz2DWcGr1MQHVnzfo1uI/LowB34b7YRABMS88/r/5O6W/1eY/nz0As="
            },
            "camila", new String[]{
                    "ewogICJ0aW1lc3RhbXAiIDogMTY0NzU0ODg4Mjc2MCwKICAicHJvZmlsZUlkIiA6ICJlMmVkYTM1YjMzZGU0M2UxOTVhZmRkNDgxNzQ4ZDlhOSIsCiAgInByb2ZpbGVOYW1lIiA6ICJDaGFsa19SaWNlR0kiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOWRkYjY0MzUxYmQ5MjZhZjAzZDdmN2U3ZDQzYzgyODMxOWYxNTM1NDQyYTQyMGI1NzlhYTYxZGMwYjBlODVhNiIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9",
                    "Z/IppqxV8Ra1wMR2EV3CGSzY0T28Wouy9yBFkvcEmw1aDjwba3kSdZI84ZloDAdchh/yWG96JMQAJgJIsLdhbNpWKVh4Pew+yvJvqYFnydecugKke2qW8vLDiptnrcWJb2ipPuGD3NnT63qWW72j6tF46g1AoLyGeevxB5Jh9apiHeY392xudH8B0UB/+CEaaHM/Do+a4hEKhVkeWNfvp3eQs4n/WTCHr+pumuZ/z1FxmaOgapHr0GGfD+7vHaUOA0E5mVmyAWcUEdENZrdxPPnZa4soZdxXsm3X1LUgMugP1sIFOFIblQuQo7A5rWThEVW//WEc7JDaY3qWnhnPuVvfVtVcOnvbDowi/vijP+s1slve8kHMh2kPCyeZa8HWUeVNyudnmtp9BCL/ASqymDaJQV9vsFLWnNZmhfJ6y9BNfsg4JEUyW45hG7WuDLC8fXtViRf6+zba+N7jEgZDnq/woFnR/mvyXdVTjXZG/WTx6KeYAs0hAfdM9fOD3jqs7+zwqqza2RZRrORzpINP8FHYKm15tLuYy+L/zkme4NX2JIdCtPPlWJ6j2iqryENHvN5C1SzsJiZGXa/AX+ocQNkOG6CN1F7KYVSE7exa+dY//hsFfDH0DVH6tI2JPDX6frUUijX53M0tiIcALluuHjqYHrmnpWZl/mnWuhXkpuo="
            },
            "landon", new String[]{
                    "ewogICJ0aW1lc3RhbXAiIDogMTYyMjczNjIxNDc0MSwKICAicHJvZmlsZUlkIiA6ICIxYTc1ZTNiYmI1NTk0MTc2OTVjMmY4NTY1YzNlMDAzZCIsCiAgInByb2ZpbGVOYW1lIiA6ICJUZXJvZmFyIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzhkMDFiNjYxNWQ1ODhlNGFhOTgzMGRiYWViN2I3NzIxZmQ4YTNkYzU3ZDJmZGQxN2MzOTJmNzI5MjZkNDA4NmQiCiAgICB9CiAgfQp9",
                    "inmMLvhMzBput56ywwEhGdq0Ff4NbcMCylcObyZD1UMAwxdFN7WZmxeHZr0Pt9DW43a5hQ6WP5FoGFhqkjj2xJr33GKqDA/CfQJRkafyxFjh9tt4r4sjNj5CBWluF7Z9QZloi76kQc8NEzaG3Sgpmg5gbNschixb5NPvxY/hYjg25yQcSIfmVl9ExClQxLzZHRx1kEZa3PkU7B5gQ/Zcz+BhmTw1Y59cMfJ8eQk+SKGJ/i12uSRW0qj6kA/fbD8tpf5WM5iwfbMQnY0QIhmMusV41+vp5py2++Am0kZpVv8u6ehZIZPwHC5bYL3JgwqLZ64lQpsG2x8dn/PUVdjkIgp3ZFj0bKn8p4l8akbLxUkhsmuqeMw/wfJGXWOvdhxp4ajmthwFVc70PBSlR5ksA18dKcnW+pJF+KX6KUJ3GCsCeaEi/tRlGNAmJ6KacK6p9RypTxB3bmfyaeKnqqbo9YsqIVbAuKAQAd3Prg0GNm8phqeoakPvBxa0M2UrkUqBj+pd3lQHM2NdYw0D4VPz6aY3JcT0dYkDYo3sSrGB/9aDkouQ2nPUfNxHsA59kEY3TLRiWwrd/wJvSbY/XTCO/g2oHK221JfosOLZ4j7zYig5DNEdRhm9XfqONtbNCZgl8l9sVNQoLU9NoPz7VtxEU6nCatl6veTWTfz0Gnt4aIw="
            },
            "dante", new String[]{
                    "ewogICJ0aW1lc3RhbXAiIDogMTcyNTUzMjYzNjIwNSwKICAicHJvZmlsZUlkIiA6ICIyZGI4ZTYzYzFlMTc0NGE3ODIyZDNmNjBlYmNmYzI5ZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJBcmtTYW5kYm94IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2UzNDQ2NTM5MDVjZGM3ZTMwNzViYTQyMGFkN2Y5OWVjYmMxZmI3MDQzOGFkNzQ2MzU0YWEzYTIwOTc2MjEwNmUiCiAgICB9CiAgfQp9",
                    "wbiQVzttuTezAxw4r8sDod8Vl3Zfn+ueS7jnNC65liv23WT7jDjOUovWmfWvWhG5CjeRYWTHvwOJ8R/p+Wd4YACOjz5rD/oYm0gHLI//V23JknG4MqNBSDDrPWQo42c5dhhMjg6TmHMyVNoPUYpDYQSZq1p0d3rs6dd80bdKEfR/xDK/4WL6TUjT96M6usXX0rqC2+2VjIUlSVYa7nG/MsHZRVBWKc9JAGzbJZ5v1N6un2GBMtc9z2VO3/UeVYbS440GmnMnNJQ7D7xdG1/MpAUb3gB4q0XNYiWcSLKJFQNyUmsnTyn8hgiISoa4zjIVbgjbUI0HWEEHN/d2InRn8Rbn33TCgqk5XXVzk+jwIE+sMVPrDlpKhpMqRVAEkL3ugJSPFmYmiDK+sQcSAGzK6MflNQQgrmZIPdYcUwX33YYNxWHn1FlsKpE0yyUetDZJuEJngx1tiaXItSF/VsOsicIKAsmRc4hSF9OG0fu3ocVkM55zM0IqJgrp/Gr6nw3hTdXcJalMYtzD1Jg0VP0JEiYjyI1VAQ8ky2anslOUlLRJ+1HON7no1U50H4QOMhjq5wMBsO79UUIN9BFJlASAFAjj3dXAPSzibYAGuApLbadQOWlxh+ZwJbp+aN5FIdeq79aERB1irFfhbC47tHyQHKmK3Kcrwbk82cR2D6xiWJU="
            }
    );

    private static final List<String> SUPPERCLUB_GREETINGS = List.of(
            "&#FBCFE8Enjoying the steaks tonight, darling?",
            "&#FDE68AMarbella nights always taste better here~",
            "&#FBCFE8Save a tip if you like the runway walk~",
            "&#E2E8F0Good evening! Lovely crowd at the tables."
    );

    private static final List<String> TOUCH_WARN_LINES = List.of(
            "&#FCA5A5Excuse you?! Hands off the catwalk!",
            "&#FCA5A5Hey! Keep it classy or I'm waving security!",
            "&#FDE047Whoa back up, supperclub guests stay at their tables!"
    );

    private final DCCosmetics plugin;
    private final CasinoButlerService butlerService;
    private final File configFile;
    private FileConfiguration config;

    private boolean enabled = true;
    private String worldName = "lowercity";
    private int minX = 91;
    private int maxX = 115;
    private int floorY = 131;
    private int minZ = 316;
    private int maxZ = 318;
    private int[] poleXs = {96, 103, 110};
    private int poleZ = 317;
    private int stairsX = 90;
    private int stairsY = 131;
    private int stairsMinZ = 316;
    private int stairsMaxZ = 318;
    private int nightMaxPerformers = 4;
    private int dayMaxPerformers = 3;
    private boolean autoBakingRunning = false;

    private boolean trainActive = false;
    private long trainStartedAtMs = 0L;
    private long trainDurationMs = 11_800L;
    private long nextTrainAllowedAtMs = 0L;
    private long lastTrainFwBurstAtMs = 0L;

    private final Map<String, CatwalkPerformer> roster = new LinkedHashMap<>();
    private final List<String> rotationQueue = new ArrayList<>();
    private int rotationCursor = 0;
    private final List<ActiveWalker> activeWalkers = new ArrayList<>();
    private final List<ActiveBubble> activeBubbles = Collections.synchronizedList(new ArrayList<>());
    private final Set<UUID> floorViewers = ConcurrentHashMap.newKeySet();

    private BlockData baseTile;
    private BlockData chillTrailTile;
    private BlockData poleRingTile;

    private BukkitTask tickTask;
    private long tickCount = 0L;
    private long nextSpawnAtMs = 0L;

    public CasinoCatwalkService(DCCosmetics plugin, CasinoButlerService butlerService) {
        this.plugin = plugin;
        this.butlerService = butlerService;
        this.configFile = PluginPaths.resolveConfigFile(plugin.getDataFolder(), PluginPaths.DIR_EVENTS, "casino_catwalk.yml");
        this.baseTile = Material.BLACK_CONCRETE.createBlockData();
        this.chillTrailTile = Material.PURPLE_CONCRETE.createBlockData();
        this.poleRingTile = Material.CRYING_OBSIDIAN.createBlockData();
    }

    public void init() {
        loadConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        purgeOrphanEntities();
        Bukkit.getScheduler().runTaskLater(plugin, this::bakeMissingSkinsFromPngAsync, 40L);

        if (tickTask != null) tickTask.cancel();
        nextTrainAllowedAtMs = System.currentTimeMillis() + 18_000L;
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickService, 20L, 2L); // Smooth 10Hz pole & catwalk engine
        plugin.getLogger().info("[CasinoCatwalk] Supperclub Runway initialized (" + minX + ".." + maxX
                + ", Y=" + floorY + ", Z=" + minZ + ".." + maxZ + ") with " + roster.size() + " performers.");
    }

    public void shutdown() {
        if (tickTask != null) { tickTask.cancel(); tickTask = null; }
        restoreAllFloorViewers();
        despawnAllPerformers();
        clearBubbles();
        purgeOrphanEntities();
        HandlerList.unregisterAll(this);
    }

    public void loadConfig() {
        if (!configFile.exists()) {
            writeDefaultConfig();
        }
        config = YamlConfiguration.loadConfiguration(configFile);
        enabled = config.getBoolean("settings.enabled", true);
        worldName = config.getString("settings.world", "lowercity");
        minX = Math.min(config.getInt("catwalk.min-x", 91), config.getInt("catwalk.max-x", 115));
        maxX = Math.max(config.getInt("catwalk.min-x", 91), config.getInt("catwalk.max-x", 115));
        floorY = config.getInt("catwalk.y", 131);
        minZ = Math.min(config.getInt("catwalk.min-z", 316), config.getInt("catwalk.max-z", 318));
        maxZ = Math.max(config.getInt("catwalk.min-z", 316), config.getInt("catwalk.max-z", 318));
        poleZ = config.getInt("catwalk.pole-z", 317);
        List<Integer> cfgPoles = config.getIntegerList("catwalk.pole-xs");
        if (!cfgPoles.isEmpty()) {
            poleXs = cfgPoles.stream().mapToInt(Integer::intValue).toArray();
        }
        stairsX = config.getInt("stairs.x", 90);
        stairsY = config.getInt("stairs.y", 131);
        stairsMinZ = Math.min(config.getInt("stairs.min-z", 316), config.getInt("stairs.max-z", 318));
        stairsMaxZ = Math.max(config.getInt("stairs.min-z", 316), config.getInt("stairs.max-z", 318));
        nightMaxPerformers = Math.max(3, Math.min(6, config.getInt("settings.night-performers", 4)));
        dayMaxPerformers = Math.max(3, Math.min(6, config.getInt("settings.day-performers", 3)));

        Material accentMat = Material.matchMaterial(config.getString("settings.chill-glow-block", "PURPLE_CONCRETE"));
        if (accentMat != null && accentMat.isBlock()) chillTrailTile = accentMat.createBlockData();

        roster.clear();
        rotationQueue.clear();
        boolean needsSkinHeal = false;
        ConfigurationSection rs = config.getConfigurationSection("performers");
        if (rs != null) {
            for (String id : rs.getKeys(false)) {
                ConfigurationSection s = rs.getConfigurationSection(id);
                if (s == null) continue;
                String key = id.toLowerCase(Locale.ROOT);
                String name = s.getString("display-name", id);
                String col = s.getString("color", "&d&l");
                boolean male = s.getBoolean("male", false);
                String val = s.getString("skin-value", "");
                String sig = s.getString("skin-signature", "");
                String[] baked = DEFAULT_BAKED_SKINS.get(key);
                if (baked != null && (val.isBlank() || sig.isBlank())) {
                    val = baked[0];
                    sig = baked[1];
                    needsSkinHeal = true;
                }
                roster.put(key, new CatwalkPerformer(key, name, col, male, val, sig));
                rotationQueue.add(key);
            }
        }
        if (needsSkinHeal) {
            saveSignedSkins();
        }
        Collections.shuffle(rotationQueue);
    }

    private void writeDefaultConfig() {
        configFile.getParentFile().mkdirs();
        YamlConfiguration def = new YamlConfiguration();
        def.set("settings.enabled", true);
        def.set("settings.world", "lowercity");
        def.set("settings.night-performers", 4);
        def.set("settings.day-performers", 3);
        def.set("settings.chill-glow-block", "PURPLE_CONCRETE");
        def.set("catwalk.min-x", 91);
        def.set("catwalk.max-x", 115);
        def.set("catwalk.y", 131);
        def.set("catwalk.min-z", 316);
        def.set("catwalk.max-z", 318);
        def.set("catwalk.pole-z", 317);
        def.set("catwalk.pole-xs", List.of(96, 103, 110));
        def.set("stairs.x", 90);
        def.set("stairs.y", 131);
        def.set("stairs.min-z", 316);
        def.set("stairs.max-z", 318);

        // Exact 8 club dancers (6 girls + 2 six-pack boys) with embedded signed MineSkin payloads
        Object[][] cast = {
                {"abbie", "Abbie", "&d&l", false},
                {"kira", "Kira", "&5&l", false},
                {"bianca", "Bianca", "&c&l", false},
                {"sasha", "Sasha", "&e&l", false},
                {"minty", "Minty", "&a&l", false},
                {"camila", "Camila", "&6&l", false},
                {"landon", "Landon", "&b&l", true},
                {"dante", "Dante", "&3&l", true}
        };
        for (Object[] row : cast) {
            String key = (String) row[0];
            String base = "performers." + key;
            String[] baked = DEFAULT_BAKED_SKINS.getOrDefault(key, new String[]{"", ""});
            def.set(base + ".display-name", row[1]);
            def.set(base + ".color", row[2]);
            def.set(base + ".male", row[3]);
            def.set(base + ".skin-value", baked[0]);
            def.set(base + ".skin-signature", baked[1]);
        }
        try {
            def.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoCatwalk] Failed creating Events/casino_catwalk.yml: " + e.getMessage());
        }
    }

    private void bakeMissingSkinsFromPngAsync() {
        if (autoBakingRunning) return;
        File skinsDir = new File(plugin.getDataFolder(), "catwalk_skins");
        List<CatwalkPerformer> missing = new ArrayList<>();
        for (CatwalkPerformer p : roster.values()) {
            if (p.skinValue.isBlank() || p.skinSignature.isBlank()) {
                File png = new File(skinsDir, p.id + ".png");
                if (png.isFile()) missing.add(p);
            }
        }
        if (missing.isEmpty()) return;

        autoBakingRunning = true;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean anySaved = false;
            try {
                for (CatwalkPerformer p : missing) {
                    File png = new File(skinsDir, p.id + ".png");
                    if (!png.isFile()) continue;
                    String[] signed = SkinProcessor.uploadFileToMineskin(png, !p.male);
                    if (signed != null && signed.length == 2) {
                        p.skinValue = signed[0];
                        p.skinSignature = signed[1];
                        anySaved = true;
                        plugin.getLogger().info("[CasinoCatwalk] Signed Mineskin texture cached for " + p.displayName + ".");
                    }
                    try { Thread.sleep(6800L); } catch (InterruptedException ignored) {}
                }
            } finally {
                autoBakingRunning = false;
            }
            if (anySaved) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    saveSignedSkins();
                    for (ActiveWalker aw : activeWalkers) {
                        if (aw.npc.isSpawned() && !aw.performer.skinValue.isBlank()) {
                            SkinProcessor.hardenSpawnedCitizensSkin(aw.npc, "cw_" + aw.performer.id,
                                    aw.performer.skinValue, aw.performer.skinSignature, null);
                        }
                    }
                });
            }
        });
    }

    private void saveSignedSkins() {
        if (config == null) config = YamlConfiguration.loadConfiguration(configFile);
        for (CatwalkPerformer p : roster.values()) {
            String base = "performers." + p.id;
            config.set(base + ".display-name", p.displayName);
            config.set(base + ".color", p.colorCode);
            config.set(base + ".male", p.male);
            config.set(base + ".skin-value", p.skinValue);
            config.set(base + ".skin-signature", p.skinSignature);
        }
        try {
            config.save(configFile);
        } catch (IOException ignored) {}
    }

    // =========================================================================
    // 5Hz Supperclub Catwalk Ticker & Chill Single-Color Floor Shimmer
    // =========================================================================

    private void tickService() {
        tickCount++;
        long now = System.currentTimeMillis();

        // Update floating speech bubbles cleanly
        synchronized (activeBubbles) {
            Iterator<ActiveBubble> bit = activeBubbles.iterator();
            while (bit.hasNext()) {
                ActiveBubble b = bit.next();
                if (now >= b.expiresAtMs || b.bubble == null || !b.bubble.isAnyValid()
                        || b.follow == null || !b.follow.isValid()) {
                    if (b.bubble != null) b.bubble.removeAll();
                    bit.remove();
                    continue;
                }
                b.bubble.teleport(b.follow.getLocation().clone().add(0, 2.86, 0));
            }
        }

        if (!enabled || CitizensAPI.getPlugin() == null || !CitizensAPI.hasImplementation()) return;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        double midX = (minX + maxX + 1) * 0.5;
        if (!w.isChunkLoaded(((int) midX) >> 4, poleZ >> 4)) return;

        Location catwalkCenter = new Location(w, midX, floorY + 1.0, poleZ + 0.5);
        List<Player> viewers = new ArrayList<>();
        for (Player p : w.getPlayers()) {
            if (p.isOnline() && p.getLocation().distanceSquared(catwalkCenter) <= 44.0 * 44.0) {
                viewers.add(p);
            }
        }

        Set<UUID> curIds = new HashSet<>();
        for (Player p : viewers) curIds.add(p.getUniqueId());
        floorViewers.removeIf(uid -> {
            if (!curIds.contains(uid)) {
                Player left = Bukkit.getPlayer(uid);
                if (left != null && left.isOnline() && left.getWorld().equals(w)) {
                    restoreFloorForPlayer(left, w);
                }
                return true;
            }
            return false;
        });

        if (viewers.isEmpty()) {
            return;
        }

        // 1. Chill single-color Supperclub wave + soft trail beneath walking performers (5Hz cadence)
        if (tickCount % 4L == 0L) {
            renderChillCatwalkFloor(w, viewers);
        }

        // 2. Maintain at least 3 active performers on stage (day & night), replacing exiting cast proactively
        long tod = w.getTime() % 24000L;
        int desired = Math.max(3, (tod >= 13000L && tod <= 22800L) ? nightMaxPerformers : dayMaxPerformers);
        int onStageOrEntering = 0;
        for (ActiveWalker aw : activeWalkers) {
            if (aw.state != CatwalkState.EXIT_STAIRS
                    && aw.state != CatwalkState.WALKING_TO_DOOR
                    && aw.state != CatwalkState.DOOR_EXITING_INWARD) {
                onStageOrEntering++;
            }
        }
        if (onStageOrEntering < desired && activeWalkers.size() < 6 && now >= nextSpawnAtMs) {
            nextSpawnAtMs = now + (onStageOrEntering < 3 ? 1600L : 3500L);
            spawnNextCatwalkPerformer(w);
        }

        // 3. Occasional 3-4 dancer Back-to-Back Champagne & Fireworks Train celebration
        maybeStartChampagneTrain(w, now);
        if (trainActive) {
            advanceChampagneTrain(w, now);
        }

        // 4. Drive active performers cleanly through Door -> Stairs -> Runway Laps / Poles -> Stairs -> Door
        for (ActiveWalker aw : new ArrayList<>(activeWalkers)) {
            if (!aw.npc.isSpawned() || aw.npc.getEntity() == null) {
                cleanupWalker(aw);
                continue;
            }
            if (now - aw.nextSkinCheckMs >= 8000L && !aw.performer.skinValue.isBlank()) {
                aw.nextSkinCheckMs = now;
                if (aw.npc.getEntity() instanceof Player np && !np.getPlayerProfile().hasTextures()) {
                    SkinProcessor.hardenSpawnedCitizensSkin(aw.npc, "cw_" + aw.performer.id,
                            aw.performer.skinValue, aw.performer.skinSignature, viewers);
                }
            }
            advanceWalkerState(aw, w, now);
        }
    }

    private void renderChillCatwalkFloor(World w, List<Player> viewers) {
        Map<Location, BlockData> changes = new LinkedHashMap<>();
        // Soft single-color ripple wave rolling lazily down the catwalk once every ~5 seconds
        double waveX = minX + (((tickCount / 2.0) * 0.42) % ((maxX - minX + 1) + 12.0)) - 6.0;

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                Material orig = w.getBlockAt(x, floorY, z).getType();
                if (!orig.isSolid()) continue;

                boolean glow = false;
                // Gentle glow trail beneath walking catwalk performers (within 1.8 blocks)
                for (ActiveWalker aw : activeWalkers) {
                    if (!aw.npc.isSpawned() || aw.npc.getEntity() == null) continue;
                    Location l = aw.npc.getEntity().getLocation();
                    double dx = l.getX() - (x + 0.5);
                    double dz = l.getZ() - (z + 0.5);
                    if ((dx * dx + dz * dz) <= 3.1 && Math.abs(l.getY() - (floorY + 1.0)) <= 2.0) {
                        glow = true;
                        break;
                    }
                }
                if (glow) {
                    changes.put(new Location(w, x, floorY, z), chillTrailTile);
                    continue;
                }

                // Soft ring directly under each of the 3 runway poles
                boolean nearPole = false;
                for (int px : poleXs) {
                    if (x == px && z == poleZ) {
                        nearPole = true;
                        break;
                    }
                }
                if (nearPole) {
                    changes.put(new Location(w, x, floorY, z), poleRingTile);
                    continue;
                }

                // Subtle rolling single-color shimmer every ~5s along the center/edges
                double waveDist = Math.abs((x + 0.5) - waveX);
                if (waveDist <= 0.85 && z == poleZ) {
                    changes.put(new Location(w, x, floorY, z), chillTrailTile);
                } else {
                    changes.put(new Location(w, x, floorY, z), w.getBlockAt(x, floorY, z).getBlockData());
                }
            }
        }
        if (changes.isEmpty()) return;
        for (Player p : viewers) {
            p.sendMultiBlockChange(changes);
            floorViewers.add(p.getUniqueId());
        }
    }

    private void restoreAllFloorViewers() {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        for (UUID uid : new ArrayList<>(floorViewers)) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline() && p.getWorld().equals(w)) {
                restoreFloorForPlayer(p, w);
            }
        }
        floorViewers.clear();
    }

    private void restoreFloorForPlayer(Player p, World w) {
        if (!w.isChunkLoaded(minX >> 4, poleZ >> 4)) return;
        Map<Location, BlockData> real = new LinkedHashMap<>();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                real.put(new Location(w, x, floorY, z), w.getBlockAt(x, floorY, z).getBlockData());
            }
        }
        p.sendMultiBlockChange(real);
    }

    // =========================================================================
    // Performer Lifecycle: Secret Door -> 1-2 Runway Laps -> Return -> Next
    // =========================================================================

    private void spawnNextCatwalkPerformer(World w) {
        if (rotationQueue.isEmpty()) return;
        CatwalkPerformer chosen = null;
        for (int i = 0; i < rotationQueue.size(); i++) {
            String key = rotationQueue.get((rotationCursor + i) % rotationQueue.size());
            boolean inUse = activeWalkers.stream().anyMatch(a -> a.performer.id.equals(key));
            if (!inUse) {
                chosen = roster.get(key);
                rotationCursor = (rotationCursor + i + 1) % rotationQueue.size();
                break;
            }
        }
        if (chosen == null) return;

        List<CasinoButlerService.DancerDoorSpec> doors = butlerService.getClubDancerDoorSpecs();
        CasinoButlerService.DancerDoorSpec door = doors.isEmpty() ? null
                : doors.get(ThreadLocalRandom.current().nextInt(doors.size()));

        Location spawnAt = door != null ? door.spawnLoc().clone() : getStairsEntryLocation(w);
        String npcName = ColorUtil.colorize(chosen.colorCode + chosen.displayName);
        if (npcName.length() > 16) npcName = npcName.substring(0, 16);

        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, npcName);
        npc.data().setPersistent("temp_walker", true);
        npc.data().setPersistent("saving", false);
        npc.data().setPersistent(TAG_CATWALK_NPC, chosen.id);
        npc.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
        npc.setProtected(true);

        if (!chosen.skinValue.isBlank() && !chosen.skinSignature.isBlank()) {
            SkinTrait st = npc.getOrAddTrait(SkinTrait.class);
            st.setShouldUpdateSkins(false);
            st.setSkinPersistent("cw_" + chosen.id, chosen.skinSignature, chosen.skinValue);
        }

        LookClose lc = npc.getOrAddTrait(LookClose.class);
        lc.lookClose(true);
        lc.setRange(6.0);

        if (!npc.spawn(spawnAt)) {
            npc.destroy();
            return;
        }
        if (npc.getEntity() instanceof org.bukkit.entity.LivingEntity le) {
            try { le.setCollidable(false); } catch (Throwable ignored) {}
        }
        if (!chosen.skinValue.isBlank() && !chosen.skinSignature.isBlank()) {
            SkinProcessor.hardenSpawnedCitizensSkin(npc, "cw_" + chosen.id, chosen.skinValue, chosen.skinSignature, null);
        }

        String sessKey = "catwalk_" + UUID.randomUUID();
        int laps = ThreadLocalRandom.current().nextBoolean() ? 1 : 2;
        ActiveWalker walker = new ActiveWalker(chosen, npc, sessKey, door, laps);
        buildRunwayRoute(walker, w);
        activeWalkers.add(walker);

        if (door != null) {
            butlerService.acquireDancerDoorOpen(door.stationId(), sessKey);
            walker.state = CatwalkState.DOOR_ENTERING;
            walker.currentTarget = door.outsideDoor().clone();
            NpcNavHelper.navigateSegmented(npc, door.outsideDoor(), 0.94f);
        } else {
            walker.state = CatwalkState.APPROACH_STAIRS;
            walker.currentTarget = getStairsEntryLocation(w);
            NpcNavHelper.navigateSegmented(npc, walker.currentTarget, 0.92f);
        }
    }

    private Location getStairsEntryLocation(World w) {
        double zSpan = Math.max(0.2, (stairsMaxZ - stairsMinZ) * 0.65);
        double centerZ = (stairsMinZ + stairsMaxZ + 1) * 0.5;
        double rz = centerZ + (ThreadLocalRandom.current().nextDouble() - 0.5) * zSpan;
        return new Location(w, stairsX + 0.5, stairsY + 1.0, rz);
    }

    private void buildRunwayRoute(ActiveWalker aw, World w) {
        aw.runwayRoute.clear();
        double y = floorY + 1.0;
        // Enter from west stairs (X=90, Z=316..318), strut EAST along south side (Z=318.25) past poles 96,103,110,
        // loop around east end (X=114.2), and return WEST along north side (Z=316.65) back to the stairs!
        aw.runwayRoute.add(new Location(w, minX + 0.6, y, maxZ + 0.25));
        aw.runwayRoute.add(new Location(w, poleXs[0] + 0.5, y, maxZ + 0.25));
        aw.runwayRoute.add(new Location(w, poleXs[1] + 0.5, y, maxZ + 0.25));
        aw.runwayRoute.add(new Location(w, poleXs[2] + 0.5, y, maxZ + 0.25));
        aw.runwayRoute.add(new Location(w, maxX - 0.8, y, poleZ + 0.5));
        aw.runwayRoute.add(new Location(w, poleXs[2] + 0.5, y, minZ + 0.65));
        aw.runwayRoute.add(new Location(w, poleXs[1] + 0.5, y, minZ + 0.65));
        aw.runwayRoute.add(new Location(w, poleXs[0] + 0.5, y, minZ + 0.65));
        aw.runwayRoute.add(new Location(w, minX + 0.6, y, minZ + 0.65));
    }

    private void advanceWalkerState(ActiveWalker aw, World w, long now) {
        Location cur = aw.npc.getEntity().getLocation();
        long elapsed = now - aw.stateStartedMs;

        switch (aw.state) {
            case DOOR_ENTERING -> {
                if (aw.door == null || cur.distanceSquared(aw.door.outsideDoor()) <= 2.4 || elapsed > 4500L) {
                    if (aw.door != null) {
                        butlerService.releaseDancerDoorOpen(aw.door.stationId(), aw.sessionKey);
                    }
                    aw.state = CatwalkState.APPROACH_STAIRS;
                    aw.stateStartedMs = now;
                    aw.lastProgressAtMs = now;
                    aw.lastProgressLoc = cur.clone();
                    aw.currentTarget = getStairsEntryLocation(w);
                    NpcNavHelper.navigateSegmented(aw.npc, aw.currentTarget, 0.94f);
                } else {
                    if (!aw.npc.getNavigator().isNavigating()) {
                        NpcNavHelper.navigateSegmented(aw.npc, aw.door.outsideDoor(), 0.94f);
                    }
                    stepWalkerIfStalled(aw, aw.door.outsideDoor(), now, 750L, 0.45);
                }
            }
            case APPROACH_STAIRS -> {
                if (aw.currentTarget == null) {
                    aw.currentTarget = getStairsEntryLocation(w);
                }
                if (cur.distanceSquared(aw.currentTarget) <= 2.2 || elapsed > 10_000L) {
                    aw.state = CatwalkState.RUNWAY_WALK;
                    aw.stateStartedMs = now;
                    aw.waypointIdx = 0;
                    aw.currentTarget = aw.runwayRoute.get(0);
                    NpcNavHelper.navigateSegmented(aw.npc, aw.currentTarget, 0.88f);
                } else if (!aw.npc.getNavigator().isNavigating()) {
                    NpcNavHelper.navigateSegmented(aw.npc, aw.currentTarget, 0.94f);
                    if (elapsed > 2600L) NpcNavHelper.stepBriskToward(aw.npc, aw.currentTarget, 0.38);
                }
            }
            case RUNWAY_WALK -> {
                if (aw.currentTarget == null || aw.runwayRoute.isEmpty()) {
                    beginDoorExit(aw, now);
                    return;
                }
                if (cur.distanceSquared(aw.currentTarget) <= 2.0 || elapsed > 12_000L) {
                    aw.stateStartedMs = now;
                    // Stop at runway poles & perform smooth spiral climb UP & DOWN (max 2 in 180-deg duet symmetry!)
                    Integer matchedPoleX = findNearestPoleX(aw.currentTarget);
                    if (matchedPoleX != null && ThreadLocalRandom.current().nextInt(100) < 85) {
                        List<ActiveWalker> poleOccupants = new ArrayList<>();
                        for (ActiveWalker other : activeWalkers) {
                            if (other != aw && other.state == CatwalkState.POLE_DANCE && other.activePoleBlockX == matchedPoleX) {
                                poleOccupants.add(other);
                            }
                        }
                        boolean canJoinPole = poleOccupants.isEmpty()
                                || (poleOccupants.size() == 1 && (poleOccupants.get(0).poseEndsAtMs - now) >= 2400L);
                        if (canJoinPole) {
                            try { aw.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
                            try {
                                LookClose lc = aw.npc.getOrAddTrait(LookClose.class);
                                lc.lookClose(false);
                            } catch (Throwable ignored) {}
                            Entity ent = aw.npc.getEntity();
                            ent.setGravity(false);
                            ent.setVelocity(new Vector(0, 0, 0));
                            aw.activePoleBlockX = matchedPoleX;
                            aw.activePoleX = matchedPoleX + 0.5;
                            aw.activePoleZ = poleZ + 0.5;
                            if (poleOccupants.isEmpty()) {
                                aw.poleDuetSlot = 0;
                                aw.poleEntryAngle = Math.atan2(cur.getZ() - aw.activePoleZ, cur.getX() - aw.activePoleX);
                                aw.poleStartedAtMs = now;
                                aw.poseEndsAtMs = now + 6800L;
                            } else {
                                ActiveWalker host = poleOccupants.get(0);
                                aw.poleDuetSlot = (host.poleDuetSlot == 0) ? 1 : 0;
                                aw.poleEntryAngle = host.poleEntryAngle;
                                aw.poleStartedAtMs = host.poleStartedAtMs;
                                aw.poseEndsAtMs = host.poseEndsAtMs;
                            }
                            aw.state = CatwalkState.POLE_DANCE;
                            if (ent instanceof Player p) {
                                try { p.swingMainHand(); } catch (Throwable ignored) {}
                            }
                            return;
                        }
                    }
                    advanceRunwayWaypoint(aw, now);
                } else if (!aw.npc.getNavigator().isNavigating()) {
                    NpcNavHelper.navigateSegmented(aw.npc, aw.currentTarget, 0.84f);
                    if (elapsed > 3000L) NpcNavHelper.stepBriskToward(aw.npc, aw.currentTarget, 0.35);
                }
            }
            case POLE_DANCE -> {
                Entity ent = aw.npc.getEntity();
                double totalMs = Math.max(1000.0, (double) (aw.poseEndsAtMs - aw.poleStartedAtMs));
                double p = Math.max(0.0, Math.min(1.0, (now - aw.poleStartedAtMs) / totalMs));
                double baseY = floorY + 1.0;
                double peakOffset = 3.4; // Climbs from Y=132.0 cleanly up to Y=135.4 inside Y=132..137 pole height
                double y;
                double angle;
                float pitch;
                boolean shouldSneak;

                if (p < 0.42) {
                    // Smooth spiral climb UP the pole
                    double u = 0.5 - 0.5 * Math.cos(Math.PI * (p / 0.42));
                    y = baseY + u * peakOffset;
                    angle = aw.poleEntryAngle + u * (Math.PI * 2.2);
                    pitch = -8.0f;
                    shouldSneak = false;
                } else if (p < 0.56) {
                    // Hold & pose near the top of the pole
                    double h = (p - 0.42) / 0.14;
                    y = baseY + peakOffset;
                    angle = aw.poleEntryAngle + (Math.PI * 2.2) + h * 0.9;
                    pitch = 0.0f;
                    shouldSneak = true;
                } else {
                    // Smooth spiral glide DOWN back to runway level
                    double d = 0.5 - 0.5 * Math.cos(Math.PI * ((p - 0.56) / 0.44));
                    y = (baseY + peakOffset) - d * peakOffset;
                    angle = aw.poleEntryAngle + (Math.PI * 2.2) + 0.9 + d * (Math.PI * 2.2);
                    pitch = 8.0f;
                    shouldSneak = false;
                }

                // Keep duet pairs locked strictly 180 degrees opposite across the pole with wide orbit separation
                boolean hasPartner = false;
                for (ActiveWalker other : activeWalkers) {
                    if (other != aw && other.state == CatwalkState.POLE_DANCE && other.activePoleBlockX == aw.activePoleBlockX) {
                        hasPartner = true;
                        break;
                    }
                }
                if (aw.poleDuetSlot == 1) {
                    angle += Math.PI;
                }
                double radius = hasPartner ? 0.84 : 0.56;
                double nx = aw.activePoleX + Math.cos(angle) * radius;
                double nz = aw.activePoleZ + Math.sin(angle) * radius;
                if (now - aw.stateStartedMs < 450L) {
                    nx = cur.getX() + (nx - cur.getX()) * 0.45;
                    y = cur.getY() + (y - cur.getY()) * 0.45;
                    nz = cur.getZ() + (nz - cur.getZ()) * 0.45;
                }
                double dx = aw.activePoleX - nx;
                double dz = aw.activePoleZ - nz;
                float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));

                Location stepLoc = new Location(w, nx, y, nz, yaw, pitch);
                ent.teleport(stepLoc);
                ent.setRotation(yaw, pitch);
                ent.setVelocity(new Vector(0, 0, 0));
                if (ent instanceof Player pl) {
                    try { pl.setSneaking(shouldSneak); } catch (Throwable ignored) {}
                }

                if (tickCount % 6L == 0L) {
                    w.spawnParticle(Particle.HEART, stepLoc.clone().add(0, 1.85, 0), 1, 0.22, 0.12, 0.22, 0.01);
                }
                if (p >= 0.42 && p < 0.56 && tickCount % 5L == 0L && ent instanceof Player pl) {
                    try { pl.swingMainHand(); } catch (Throwable ignored) {}
                }

                if (now >= aw.poseEndsAtMs) {
                    ent.setGravity(true);
                    if (ent instanceof Player pl) {
                        try { pl.setSneaking(false); } catch (Throwable ignored) {}
                    }
                    double finalAng = aw.poleEntryAngle + (Math.PI * 4.4) + 0.9 + (aw.poleDuetSlot == 1 ? Math.PI : 0.0);
                    double disX = aw.activePoleX + Math.cos(finalAng) * radius;
                    double disZ = aw.activePoleZ + Math.sin(finalAng) * radius;
                    Location dismount = new Location(w, disX, baseY, disZ, yaw, 0.0f);
                    ent.teleport(dismount);
                    try {
                        LookClose lc = aw.npc.getOrAddTrait(LookClose.class);
                        lc.lookClose(true);
                    } catch (Throwable ignored) {}
                    aw.activePoleBlockX = -1;
                    aw.poleDuetSlot = 0;
                    aw.state = CatwalkState.RUNWAY_WALK;
                    aw.stateStartedMs = now;
                    advanceRunwayWaypoint(aw, now);
                }
            }
            case CHAMPAGNE_TRAIN -> {
                // Driven cleanly in lockstep by advanceChampagneTrain(w, now)
            }
            case EXIT_STAIRS -> {
                if (aw.currentTarget == null) {
                    aw.currentTarget = getStairsEntryLocation(w);
                }
                if (cur.distanceSquared(aw.currentTarget) <= 2.2 || elapsed > 6_500L) {
                    if (aw.door == null) {
                        cleanupWalker(aw);
                        nextSpawnAtMs = now + 1500L;
                        return;
                    }
                    aw.state = CatwalkState.WALKING_TO_DOOR;
                    aw.stateStartedMs = now;
                    aw.lastProgressAtMs = now;
                    aw.lastProgressLoc = cur.clone();
                    aw.currentTarget = aw.door.outsideDoor().clone();
                    NpcNavHelper.navigateSegmented(aw.npc, aw.door.outsideDoor(), 0.98f);
                } else {
                    if (!aw.npc.getNavigator().isNavigating()) {
                        NpcNavHelper.navigateSegmented(aw.npc, aw.currentTarget, 0.94f);
                    }
                    stepWalkerIfStalled(aw, aw.currentTarget, now, 900L, 0.44);
                }
            }
            case WALKING_TO_DOOR -> {
                if (aw.door == null) {
                    cleanupWalker(aw);
                    return;
                }
                double distOutSq = cur.distanceSquared(aw.door.outsideDoor());
                double distMidSq = cur.distanceSquared(aw.door.doorMidpoint());
                if (distOutSq <= 9.0 || distMidSq <= 9.0) {
                    butlerService.acquireDancerDoorOpen(aw.door.stationId(), aw.sessionKey);
                }
                if (distOutSq <= 2.6 || distMidSq <= 5.0 || elapsed > 7_000L) {
                    butlerService.acquireDancerDoorOpen(aw.door.stationId(), aw.sessionKey);
                    aw.state = CatwalkState.DOOR_EXITING_INWARD;
                    aw.stateStartedMs = now;
                    aw.lastProgressAtMs = now;
                    aw.lastProgressLoc = cur.clone();
                    NpcNavHelper.navigateSegmented(aw.npc, aw.door.spawnLoc(), 0.98f);
                } else {
                    if (!aw.npc.getNavigator().isNavigating()) {
                        NpcNavHelper.navigateSegmented(aw.npc, aw.door.outsideDoor(), 0.98f);
                    }
                    stepWalkerIfStalled(aw, aw.door.outsideDoor(), now, 850L, 0.45);
                }
            }
            case DOOR_EXITING_INWARD -> {
                if (aw.door == null) {
                    cleanupWalker(aw);
                    nextSpawnAtMs = now + 1500L;
                    return;
                }
                double inwardProg = -((cur.getX() - aw.door.doorMidpoint().getX()) * aw.door.outDir().getX()
                        + (cur.getZ() - aw.door.doorMidpoint().getZ()) * aw.door.outDir().getZ());
                if (inwardProg >= 0.85 || cur.distanceSquared(aw.door.spawnLoc()) <= 2.6 || elapsed > 4000L) {
                    butlerService.releaseDancerDoorOpen(aw.door.stationId(), aw.sessionKey);
                    cleanupWalker(aw);
                    nextSpawnAtMs = now + 1500L; // Prompt next fresh dancer out!
                } else {
                    if (!aw.npc.getNavigator().isNavigating()) {
                        NpcNavHelper.navigateSegmented(aw.npc, aw.door.spawnLoc(), 0.98f);
                    }
                    stepWalkerIfStalled(aw, aw.door.spawnLoc(), now, 650L, 0.50);
                }
            }
            default -> cleanupWalker(aw);
        }
    }

    private void advanceRunwayWaypoint(ActiveWalker aw, long now) {
        aw.waypointIdx++;
        if (aw.waypointIdx >= aw.runwayRoute.size()) {
            aw.currentLap++;
            if (aw.currentLap >= aw.targetLaps) {
                beginDoorExit(aw, now);
                return;
            }
            aw.waypointIdx = 0;
        }
        aw.currentTarget = aw.runwayRoute.get(aw.waypointIdx);
        aw.stateStartedMs = now;
        NpcNavHelper.navigateSegmented(aw.npc, aw.currentTarget, 0.85f);
    }

    private void beginDoorExit(ActiveWalker aw, long now) {
        World w = Bukkit.getWorld(worldName);
        if (w == null) {
            cleanupWalker(aw);
            nextSpawnAtMs = now + 1500L;
            return;
        }
        // Exit off the runway via the west stairs (90, 131, 316..318), then return to backstage door
        aw.state = CatwalkState.EXIT_STAIRS;
        aw.stateStartedMs = now;
        aw.lastProgressAtMs = now;
        aw.lastProgressLoc = aw.npc != null && aw.npc.getEntity() != null ? aw.npc.getEntity().getLocation().clone() : null;
        aw.currentTarget = getStairsEntryLocation(w);
        NpcNavHelper.navigateSegmented(aw.npc, aw.currentTarget, 0.94f);
    }

    private void stepWalkerIfStalled(ActiveWalker aw, @Nullable Location target, long now, long thresholdMs, double stepLen) {
        if (aw == null || target == null || aw.npc == null || !aw.npc.isSpawned() || aw.npc.getEntity() == null) return;
        if ((now - aw.lastProgressAtMs) < thresholdMs) return;
        Location cur = aw.npc.getEntity().getLocation();
        double movedSq = (aw.lastProgressLoc != null && cur.getWorld().equals(aw.lastProgressLoc.getWorld()))
                ? cur.distanceSquared(aw.lastProgressLoc) : 1.0;
        aw.lastProgressAtMs = now;
        aw.lastProgressLoc = cur.clone();
        if (movedSq < 0.06) {
            NpcNavHelper.stepBriskToward(aw.npc, target, stepLen);
        }
    }

    // =========================================================================
    // Champagne Firework Train Celebration (3-4 dancers back-to-back)
    // =========================================================================

    private void maybeStartChampagneTrain(World w, long now) {
        if (trainActive || now < nextTrainAllowedAtMs) return;

        List<ActiveWalker> candidates = new ArrayList<>();
        for (ActiveWalker aw : activeWalkers) {
            if (aw.state == CatwalkState.RUNWAY_WALK && aw.npc.isSpawned() && aw.npc.getEntity() != null) {
                double x = aw.npc.getEntity().getLocation().getX();
                if (x >= minX - 0.5 && x <= maxX + 0.5) {
                    candidates.add(aw);
                }
            }
        }
        if (candidates.size() < 3) return;

        int count = Math.min(4, candidates.size());
        Collections.shuffle(candidates);
        ItemStack bottle = buildChampagneBottle();

        for (int i = 0; i < count; i++) {
            ActiveWalker aw = candidates.get(i);
            aw.trainSlot = i;
            aw.state = CatwalkState.CHAMPAGNE_TRAIN;
            aw.stateStartedMs = now;
            try { aw.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
            try { aw.npc.getOrAddTrait(LookClose.class).lookClose(false); } catch (Throwable ignored) {}
            if (aw.npc.getEntity() instanceof LivingEntity le && le.getEquipment() != null) {
                le.getEquipment().setItemInMainHand(bottle.clone());
            }
        }
        trainActive = true;
        trainStartedAtMs = now;
        lastTrainFwBurstAtMs = 0L;

        ActiveWalker leader = candidates.get(0);
        if (leader.npc.getEntity() != null) {
            showBubble(leader.npc.getEntity(), "&#FDE68A🍾 Champagne train!! Pop the bottles!", 3200L);
            w.playSound(leader.npc.getEntity().getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.75f, 1.25f);
        }
    }

    private void advanceChampagneTrain(World w, long now) {
        List<ActiveWalker> squad = new ArrayList<>();
        for (ActiveWalker aw : activeWalkers) {
            if (aw.state == CatwalkState.CHAMPAGNE_TRAIN && aw.npc.isSpawned() && aw.npc.getEntity() != null) {
                squad.add(aw);
            }
        }
        if (squad.isEmpty()) {
            trainActive = false;
            nextTrainAllowedAtMs = now + 45_000L;
            return;
        }
        squad.sort(Comparator.comparingInt(a -> a.trainSlot));

        double p = Math.max(0.0, Math.min(1.0, (now - trainStartedAtMs) / (double) trainDurationMs));
        double floorTopY = floorY + 1.0;

        if (p < 0.58) {
            // Stage 1: Single-file champagne bottle train marching east & back west around the runway!
            double sLeader = p / 0.58;
            for (ActiveWalker aw : squad) {
                Entity ent = aw.npc.getEntity();
                double sMember = Math.max(0.0, sLeader - (aw.trainSlot * 0.085));
                Location target = evalTrainSpline(w, sMember, floorTopY);
                float sway = (float) (Math.sin((tickCount * 0.65) + aw.trainSlot) * 14.0);
                float yaw = target.getYaw() + sway;
                target.setYaw(yaw);
                ent.teleport(target);
                ent.setRotation(yaw, 0.0f);
                ent.setVelocity(new Vector(0, 0, 0));

                if (tickCount % 5L == aw.trainSlot % 5L && ent instanceof Player pl) {
                    try { pl.swingMainHand(); } catch (Throwable ignored) {}
                }
                if (tickCount % 4L == 0L) {
                    w.spawnParticle(Particle.END_ROD, target.clone().add(0, 1.55, 0), 1, 0.15, 0.15, 0.15, 0.02);
                }
            }
            if (tickCount % 16L == 0L && squad.get(0).npc.getEntity() != null) {
                Location l = squad.get(0).npc.getEntity().getLocation();
                w.playSound(l, Sound.ENTITY_CHICKEN_EGG, 0.9f, 1.55f);
                w.spawnParticle(Particle.FIREWORK, l.clone().add(0, 1.8, 0), 8, 0.4, 0.3, 0.4, 0.05);
            }
        } else {
            // Stage 2: Lock back-to-back in center runway pairs & pop champagne fireworks!
            double[][] backToBackSpots = {
                    {99.2, poleZ + 0.12, 180.0},
                    {99.2, poleZ + 0.88, 0.0},
                    {100.4, poleZ + 0.12, 180.0},
                    {100.4, poleZ + 0.88, 0.0}
            };
            double fPhase = (p - 0.58) / 0.42;
            for (int i = 0; i < squad.size(); i++) {
                ActiveWalker aw = squad.get(i);
                Entity ent = aw.npc.getEntity();
                double[] spot = backToBackSpots[i % backToBackSpots.length];
                double hop = Math.abs(Math.sin((tickCount * 0.55) + i * 1.1)) * 0.22;
                float sway = (float) (Math.sin((tickCount * 0.45) + i) * 16.0);
                float yaw = (float) spot[2] + sway;
                Location pose = new Location(w, spot[0], floorTopY + hop, spot[1], yaw, -18.0f);
                ent.teleport(pose);
                ent.setRotation(yaw, -18.0f);
                ent.setVelocity(new Vector(0, 0, 0));

                if (tickCount % 4L == i % 4L && ent instanceof Player pl) {
                    try { pl.swingMainHand(); } catch (Throwable ignored) {}
                }
                if (tickCount % 3L == 0L) {
                    w.spawnParticle(Particle.FIREWORK, pose.clone().add(0, 1.85, 0), 2, 0.25, 0.3, 0.25, 0.04);
                }
            }

            if (now - lastTrainFwBurstAtMs >= 700L && fPhase < 0.88) {
                lastTrainFwBurstAtMs = now;
                Location burstSpot = new Location(w, 99.8 + (ThreadLocalRandom.current().nextDouble() - 0.5) * 2.2,
                        floorTopY + 1.4, poleZ + 0.5);
                spawnSafeChampagneFirework(w, burstSpot);
                w.playSound(burstSpot, Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 0.85f, 1.25f);
                if (fPhase < 0.25 && squad.size() > 1 && squad.get(1).npc.getEntity() != null) {
                    showBubble(squad.get(1).npc.getEntity(), "&#FBCFE8🥂 Cheers to Marbella!!", 2600L);
                }
            }
        }

        if (now >= trainStartedAtMs + trainDurationMs) {
            for (ActiveWalker aw : squad) {
                aw.trainSlot = -1;
                if (aw.npc.getEntity() instanceof LivingEntity le && le.getEquipment() != null) {
                    le.getEquipment().setItemInMainHand(null);
                }
                try { aw.npc.getOrAddTrait(LookClose.class).lookClose(true); } catch (Throwable ignored) {}
                aw.state = CatwalkState.RUNWAY_WALK;
                aw.stateStartedMs = now;
                if (aw.runwayRoute.isEmpty()) buildRunwayRoute(aw, w);
                aw.waypointIdx = ThreadLocalRandom.current().nextInt(aw.runwayRoute.size());
                aw.currentTarget = aw.runwayRoute.get(aw.waypointIdx);
                NpcNavHelper.navigateSegmented(aw.npc, aw.currentTarget, 0.86f);
            }
            trainActive = false;
            nextTrainAllowedAtMs = now + 45_000L + ThreadLocalRandom.current().nextInt(25_000);
        }
    }

    private Location evalTrainSpline(World w, double s, double y) {
        double southZ = maxZ + 0.25;
        double northZ = minZ + 0.65;
        double westX = minX + 1.5;
        double eastX = maxX - 1.4;
        double x, z;
        float yaw;

        if (s < 0.44) {
            double u = s / 0.44;
            x = westX + u * (eastX - westX);
            z = southZ;
            yaw = -90.0f; // Facing East
        } else if (s < 0.56) {
            double u = (s - 0.44) / 0.12;
            double ang = (Math.PI * 0.5) - u * Math.PI;
            double midZ = (southZ + northZ) * 0.5;
            double radZ = (southZ - northZ) * 0.5;
            x = eastX + Math.cos(ang) * 0.9;
            z = midZ + Math.sin(ang) * radZ;
            yaw = (float) (-90.0f - u * 180.0f);
        } else {
            double u = (s - 0.56) / 0.44;
            x = eastX - u * (eastX - (westX + 1.8));
            z = northZ;
            yaw = 90.0f; // Facing West
        }
        return new Location(w, x, y, z, yaw, 0.0f);
    }

    private ItemStack buildChampagneBottle() {
        ItemStack bottle = new ItemStack(Material.POTION);
        if (bottle.getItemMeta() instanceof PotionMeta pm) {
            pm.setColor(Color.fromRGB(253, 224, 71));
            pm.displayName(ColorUtil.toComponent("&#FDE047&lMarbella Champagne"));
            pm.addEnchant(Enchantment.UNBREAKING, 1, true);
            pm.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            bottle.setItemMeta(pm);
        }
        return bottle;
    }

    private void spawnSafeChampagneFirework(World w, Location at) {
        if (!w.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return;
        Color[][] palettes = {
                {Color.fromRGB(253, 224, 71), Color.WHITE},
                {Color.fromRGB(236, 72, 153), Color.fromRGB(250, 204, 21)},
                {Color.fromRGB(168, 85, 247), Color.fromRGB(251, 207, 232)}
        };
        Color[] cols = palettes[ThreadLocalRandom.current().nextInt(palettes.length)];
        w.spawn(at, Firework.class, fw -> {
            fw.addScoreboardTag(CasinoDanceFloorService.TAG_SAFE_FIREWORK);
            FireworkMeta fm = fw.getFireworkMeta();
            fm.setPower(0);
            fm.addEffect(FireworkEffect.builder()
                    .with(ThreadLocalRandom.current().nextBoolean() ? FireworkEffect.Type.STAR : FireworkEffect.Type.BURST)
                    .withColor(cols)
                    .withFade(Color.WHITE)
                    .withFlicker()
                    .withTrail()
                    .build());
            fw.setFireworkMeta(fm);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (fw.isValid()) {
                    try { fw.detonate(); } catch (Throwable ignored) {}
                }
            }, 5L);
        });
    }

    private @Nullable Integer findNearestPoleX(Location loc) {
        if (loc == null) return null;
        for (int px : poleXs) {
            if (Math.abs(loc.getX() - (px + 0.5)) <= 1.2) return px;
        }
        return null;
    }

    private void cleanupWalker(ActiveWalker aw) {
        if (aw.door != null) {
            butlerService.releaseDancerDoorOpen(aw.door.stationId(), aw.sessionKey);
        }
        activeWalkers.remove(aw);
        try {
            if (aw.npc != null) {
                if (aw.npc.isSpawned() && aw.npc.getEntity() != null) {
                    aw.npc.getEntity().setGravity(true);
                    if (aw.npc.getEntity() instanceof Player pl) {
                        pl.setSneaking(false);
                    }
                    if (aw.npc.getEntity() instanceof LivingEntity le && le.getEquipment() != null) {
                        le.getEquipment().setItemInMainHand(null);
                    }
                }
                aw.npc.destroy();
            }
        } catch (Throwable ignored) {}
        if (trainActive && activeWalkers.stream().noneMatch(w -> w.state == CatwalkState.CHAMPAGNE_TRAIN)) {
            trainActive = false;
        }
    }

    private void despawnAllPerformers() {
        for (ActiveWalker aw : new ArrayList<>(activeWalkers)) {
            cleanupWalker(aw);
        }
    }

    private void clearBubbles() {
        synchronized (activeBubbles) {
            for (ActiveBubble b : activeBubbles) {
                if (b.bubble != null) b.bubble.removeAll();
            }
            activeBubbles.clear();
        }
    }

    private void purgeOrphanEntities() {
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getScoreboardTags().contains(TAG_CATWALK_BUBBLE)) {
                    try { e.remove(); } catch (Throwable ignored) {}
                }
            }
        }
        if (CitizensAPI.getPlugin() != null && CitizensAPI.hasImplementation()) {
            List<NPC> stale = new ArrayList<>();
            for (NPC npc : CitizensAPI.getNPCRegistry()) {
                if (npc.data().has(TAG_CATWALK_NPC)) stale.add(npc);
            }
            for (NPC npc : stale) {
                try { npc.destroy(); } catch (Throwable ignored) {}
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSafeFireworkDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager().getScoreboardTags().contains(CasinoDanceFloorService.TAG_SAFE_FIREWORK)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onNpcRightClick(NPCRightClickEvent event) {
        handlePerformerTouch(event.getClicker(), event.getNPC(), false);
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onNpcLeftClick(NPCLeftClickEvent event) {
        handlePerformerTouch(event.getClicker(), event.getNPC(), true);
    }

    private void handlePerformerTouch(Player player, NPC npc, boolean aggressive) {
        if (!npc.data().has(TAG_CATWALK_NPC)) return;
        ActiveWalker found = activeWalkers.stream().filter(a -> a.npc.getId() == npc.getId()).findFirst().orElse(null);
        if (found == null || found.npc.getEntity() == null) return;

        long now = System.currentTimeMillis();
        if (now < found.nextTouchMsgMs) return;
        found.nextTouchMsgMs = now + 2200L;

        if (found.state != CatwalkState.POLE_DANCE && found.state != CatwalkState.CHAMPAGNE_TRAIN) {
            NpcNavHelper.lookAt(npc, player.getEyeLocation());
        }
        if (aggressive) {
            String msg = TOUCH_WARN_LINES.get(ThreadLocalRandom.current().nextInt(TOUCH_WARN_LINES.size()));
            showBubble(npc.getEntity(), msg, 2600L);
            if (plugin.getRandomScriptsManager() != null && plugin.getRandomScriptsManager().getCasinoClubAiService() != null) {
                plugin.getRandomScriptsManager().getCasinoClubAiService().registerClubTrouble(player, npc.getEntity().getLocation(), 1, found.performer.displayName);
            }
        } else {
            String line = SUPPERCLUB_GREETINGS.get(ThreadLocalRandom.current().nextInt(SUPPERCLUB_GREETINGS.size()));
            showBubble(npc.getEntity(), line, 2600L);
        }
    }

    private void showBubble(Entity ent, String msg, long durationMs) {
        if (ent == null || !ent.isValid() || ent.getWorld() == null) return;
        Location at = ent.getLocation().clone().add(0, 2.86, 0);
        var layered = dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.spawnWorldBubble(
                at, dc.dcessentials.modules.npc.model.NpcFactionTheme.CLUB, msg, TAG_CATWALK_BUBBLE, null);
        if (layered == null) return;
        activeBubbles.add(new ActiveBubble(layered, ent, System.currentTimeMillis() + durationMs));
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!event.getWorld().getName().equalsIgnoreCase(worldName)) return;
        for (Entity e : event.getChunk().getEntities()) {
            if (e.getScoreboardTags().contains(TAG_CATWALK_BUBBLE)) {
                e.remove();
            }
        }
    }

    // =========================================================================
    // Command Interface (/catwalk & /casinobutler catwalk)
    // =========================================================================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("dcessentials.admin") && !sender.isOp()) {
            DCMessage.sendError(sender, "You don't have permission to manage the Supperclub Catwalk.");
            return true;
        }
        return handleSubcommand(sender, args, 0);
    }

    public boolean handleSubcommand(CommandSender sender, String[] args, int offset) {
        if (args.length <= offset) {
            sendHelp(sender);
            return true;
        }
        String sub = args[offset].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> {
                int doorCount = butlerService.getClubDancerDoorSpecs().size();
                DCMessage.sendInfo(sender, "Supperclub Catwalk (&f" + minX + "," + floorY + "," + minZ + " -> "
                        + maxX + "," + floorY + "," + maxZ + " &#BAE6FD| Poles: &#FFFFFF96, 103, 110&#BAE6FD):");
                DCMessage.sendHelp(sender, "Enabled: &#FFFFFF" + enabled + " &8| Active Performers: &#EC4899"
                        + activeWalkers.size() + " &8| Doors (clubdancers): &#34D399" + doorCount);
            }
            case "next", "rotate" -> {
                if (!activeWalkers.isEmpty()) {
                    beginDoorExit(activeWalkers.get(0), System.currentTimeMillis());
                }
                nextSpawnAtMs = 0L;
                DCMessage.sendGeneral(sender, "Rotating out current catwalk performer & cueing next cast member!");
            }
            case "train", "champagne" -> {
                World w = Bukkit.getWorld(worldName);
                if (w == null) {
                    DCMessage.sendError(sender, "Catwalk world is not loaded.");
                    return true;
                }
                nextTrainAllowedAtMs = 0L;
                maybeStartChampagneTrain(w, System.currentTimeMillis());
                if (trainActive) {
                    DCMessage.sendGeneral(sender, "Launched Champagne & Fireworks Catwalk Train!");
                } else {
                    DCMessage.sendWarning(sender, "Need at least 3 walkers currently on the runway to start the Champagne Train.");
                }
            }
            case "pause", "off" -> {
                enabled = false;
                restoreAllFloorViewers();
                despawnAllPerformers();
                DCMessage.sendWarning(sender, "Supperclub Catwalk paused.");
            }
            case "resume", "on" -> {
                enabled = true;
                nextSpawnAtMs = 0L;
                DCMessage.sendGeneral(sender, "Supperclub Catwalk resumed!");
            }
            case "reload" -> {
                despawnAllPerformers();
                loadConfig();
                bakeMissingSkinsFromPngAsync();
                DCMessage.sendGeneral(sender, "Reloaded &#FFFFFFEvents/casino_catwalk.yml&#0CBF93!");
            }
            default -> sendHelp(sender);
        }
        return true;
    }

    private void sendHelp(CommandSender sender) {
        DCMessage.sendHelp(sender, "Supperclub Catwalk Commands:");
        DCMessage.sendHelp(sender, "&#FFFFFF/catwalk status | train | next | pause | resume | reload");
        DCMessage.sendHelp(sender, "&#CBD5E1Backstage door setup: &#FFFFFF/casinobutler setspawn <id> clubdancers &#CBD5E1+ &#FFFFFF/casinobutler setdoor <id>");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("dcessentials.admin") && !sender.isOp()) return Collections.emptyList();
        return completeSubcommand(args, 0);
    }

    public List<String> completeSubcommand(String[] args, int offset) {
        if (args.length == offset + 1) {
            String p = args[offset].toLowerCase(Locale.ROOT);
            return List.of("status", "train", "next", "pause", "resume", "reload").stream().filter(s -> s.startsWith(p)).toList();
        }
        return Collections.emptyList();
    }
}
