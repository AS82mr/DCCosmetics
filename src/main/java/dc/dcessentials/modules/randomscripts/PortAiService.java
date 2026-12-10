package dc.dcessentials.modules.randomscripts;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.ai.NpcLearningBrain;
import dc.dcessentials.modules.npc.ai.NpcLearningBrain.HazardType;
import dc.dcessentials.modules.npc.skin.SkinProcessor;
import dc.dcessentials.modules.npc.venue.NpcNavHelper;
import dc.dcessentials.modules.randomscripts.SlumsOperationsService.PortCargoStash;
import dc.dcessentials.modules.randomscripts.SlumsOperationsService.PortGuardPost;
import dc.dcessentials.modules.randomscripts.SlumsWorldService.PoiType;
import dc.dcessentials.modules.randomscripts.SlumsWorldService.ResolvedFurniture;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCLeftClickEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.trait.trait.Equipment;
import net.citizensnpcs.trait.LookClose;
import net.citizensnpcs.trait.SkinTrait;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.BubbleColumn;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Modular LowerCity Port &amp; Multi-Floor Blackmarket NPC AI Engine ({@code slums/port_ai.yml}):
 * <ul>
 *     <li><b>General Explorers:</b> Dockworkers &amp; Blackmarket browsers exploring piers, stalls &amp; multi-floor interiors.</li>
 *     <li><b>Core Water Elevator Transit:</b> Automatically discovers vertical {@code WATER} / {@code BUBBLE_COLUMN} elevator
 *     shafts &amp; floor doorways, smoothly riding NPCs up/down between floors without water trapping.</li>
 *     <li><b>Main Imperial Port &amp; Cargo Guards ({@code CRIMSON_MINION}):</b> Non-stacking perimeter patrols around
 *     {@link PortCargoStash}es &amp; docks with distributed radial flanking combat slots and multi-floor pursuit.</li>
 *     <li><b>Persistent {@link NpcLearningBrain}:</b> Records SafeNodes, hazards, failed edges &amp; POI weights in {@code slums/port_brain.yml}.</li>
 * </ul>
 */
public class PortAiService implements Listener, CommandExecutor, TabCompleter {

    public static final String TAG_PORT_ACTOR = "dce_slums_port_ai_actor";
    private static final String TAG_PORT_BUBBLE = "dce_port_ai_bubble";

    // Canonical CRIMSON_MINION skin (matches Imperial guards)
    private static final String CRIMSON_SKIN_VAL =
            "ewogICJ0aW1lc3RhbXAiIDogMTY3OTIzMjUzNTgwOSwKICAicHJvZmlsZUlkIiA6ICJkMWYxODM4YjRlMTU0NTk0OGQwMjUwNzNkMzhjNWNjNiIsCiAgInByb2ZpbGVOYW1lIiA6ICJadWthWnVrYW1pIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2RkNjU0NmQ0NjcwYThhYWEyYWE5MDhlNjljYmE3ZWZiMWFiNzRkYTBlNTEyZDE0YWI5NDdmMmQ1OWFlZmFhY2UiCiAgICB9CiAgfQp9";
    private static final String CRIMSON_SKIN_SIG =
            "Cp+QBCsHpB60wJONBWaK0D+mCurghb1uRvdgM5CK71sZ6g1mD7cuSXXnyGqSgM++w+wWkepcSXmZyuo2zE5OpPSgHITFSWuc2INZUEu0WjEPRu0P7pH4adFW/+L/eUrTiukVXppACwjaCOMt3f/vo154qHcJals5EyMQi3aPBGD9mE4Wp71WAf/AUE0DcPpEsCgJtJTGrhfHvSU56AMfUM454WuATlmvs3zLzSZZEM98trd1ItR8NP0/XDKHQInuNCS9Bt2UVNcXgPf+fY9jBnkhvFaBrMwINpnxuFtrJDZ+VFHb0W8T1SUjUQK2muEhAaTHIo0Z+xCN8InqIhlxZ9slhoY/nuv5EWFVmAFl97dGaW0am6frZUOlrb6nDgPUfMUOmcqAwaF5i/7Ymp3eRVV1NSna3pGPJ09uhADhu/312GHcuyMnPMv/+/Q0Ker+bJUQDsjHv3nlIMRFXghQSNFuUJnV12hvu3SgT+UmQhiD0DPUWNsSE429Aqqo9QrgEZ3D073xT0AFq3juxOgb4gDWAlJYlj9QS9TX28iitveFZfl5+qhP8RI+TCTUxXC3QGTUx6wwp4IIuQ9x5nXKK44Lshxc/1WJ0T3N0Inc7sRspyRZc/ZyXG2JCnEQVKwklX0xatlweNLELqa1N5oSjvpbwjxbjcrKHJLu+wbEHgU=";

    // Curated Mojang-signed Port & Blackmarket explorer skins (names disjoint from canon storyline DCNPCs)
    private static final String[][] EXPLORER_SKINS = {
            {"dockhand_1",
                    "ewogICJ0aW1lc3RhbXAiIDogMTY3MDM1NDEzNjY5MSwKICAicHJvZmlsZUlkIiA6ICJiYzRlZGZiNWYzNmM0OGE3YWM5ZjFhMzlkYzIzZjRmOCIsCiAgInByb2ZpbGVOYW1lIiA6ICI4YWNhNjgwYjIyNDYxMzQwIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2FjMmFiNTM5N2EyN2RmZmY5ODg5OWZhZTg0YzFmMmNjZTFlMGM1NGY3NzhjMmY2ZTEwZDNiZWNmMTRlMjc1NWQiCiAgICB9CiAgfQp9",
                    "tkhd6GQS/yr0c280ui/XhrV3K4dj4YzkYTvrEcnEOb9lxbuTSEzFxFNEWoPeVR438XXbt/0+/thOH14yiTAyWPIQ12ejTbtluFdPtoP6OMzU/ioxvaVP9Qa0TCAFBCmuVxJ17EC0sOdl6zkyYm0iPRLonUfipPxz/PDva+/1pyHC3raDZ6v/QDKDj7oa1HjztyQjOX8uWym3DvyXsSn6FKbOgnN+oKYF/Ad5i/x2d3xBE6Y4+sLMDltBuCktzz1SVHbgfbTaM1dxIkCSWlVlClGxwh8HrA8GG7W8BbBthjGpPs18BrTzslDLvpI/M8FEi0R7QY9rkiNnme7F1kfcB2yne1NykloE7o/nmcGkD4cLYihX3ZJHaMvV3LPGzobh4qIfcJrLJe54QZAtmTmzzIIJpb2eyeXbMYWRvCiG7Upd4qKxDh2EZgf5y2PIXrsUc/H7VZFwtU5vIA5OWa+UQ8bKjzxfgehrKE15ysqykl/7W5z9NxcWUSe6KOpIKxKrwOGo55o6xRMBuV/1uigmT7Gz0XUMxGNGUcOaaL0k4kjFWwE2XbE+DF/ruFSP2q0gOI48En5NzmBTZXZVNWpNh+5iR41HpjjcSwqd6NOi/ulButvrbpc6hKezWS5FmdkFfTzoF0+RbI0UK4TlKncD0bA3kfvQVDtsW/z/sX5paGY="},
            {"sailor_2",
                    "ewogICJ0aW1lc3RhbXAiIDogMTYzMDMxNjkxMjk5NywKICAicHJvZmlsZUlkIiA6ICJmMTA0NzMxZjljYTU0NmI0OTkzNjM4NTlkZWY5N2NjNiIsCiAgInByb2ZpbGVOYW1lIiA6ICJ6aWFkODciLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTljZGY3YmNkZjQ2OGYzY2YwYWQ2YmQxM2NlYWNlODE1MzI2Nzg3NjU1MmRmYTFlMGZlOGZmNThiOTk1MjI2MSIKICAgIH0KICB9Cn0=",
                    "T4tbMxrkEcJRT/HetjdDVSrwsEsr6l4qlGt0iFDm1SpfjGgQ4U/VNsEnlsjbrLzXnqYsjWEpb1zMZ6qwQMwXaNUMVY/mTJvNQ8t9F/1itBcb6bsYjrOCc7AYf3yL7X5sRzBJFlqTyh9zMbJG3NoAwh71IEjdeQUpP5ADzVKR3dGn3h/1xL4D1tm5j1qRk93kuc200p55wgR0z+O+A4x8phRPMFStkuRxruIpGeGApu5euP+6r29mLeKKfs6Mk/CM1ABy1ZEd/qE9r2im1yiLUdzY2vUc55yfnPlIrc04dShVMROdxgHbKk03EFeRhddcNMNtoMY+nR/0jZLVvvDNC7yMgmW5RqHA0kmCuLPdBfsQ0AGnii+i8bUgrV31ePboemgI6p1+VM8aCfiFepW9j6noNwHozTEKP1BXKxTsUbVzau5LKRR7fIdg9tzExUiz3AIq1vlRC16TGSvk3N2dYNI85nwgCnEefYznzVvtsxUiQW4tqIuZ5H/d1xU/zqulKfHiwn2cqMcRGMXAyK+2xB3tVk1vxftYGK1vPwkymzddMcyieZQLUPCP7buMGRHenqFmuRK7kijc0Nehs/xAYCSYM1QWlkyAphrsYEpZsb2H8HNeEQCofffyaC2WUA9httin4PSqXHJ+JL/Dy2K1wCiItwHhqoVu1H3+fY/WZSg="},
            {"trader_3",
                    "ewogICJ0aW1lc3RhbXAiIDogMTY0ODE5OTg4ODg5NCwKICAicHJvZmlsZUlkIiA6ICIxZDJkNWRkZjk2NDc0M2QwYjExYWExZjkxMDA2N2U2MiIsCiAgInByb2ZpbGVOYW1lIiA6ICJzYXRpcmlzbW8iLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTJhMDBkOTM2ODY1MzYxNzNhODA5MjhhODczNDAzNGQ2YmZhMjdlYjI3YjcwOWJkMzA0MDBhZjMwOTVjNWE3YyIKICAgIH0KICB9Cn0=",
                    "qFkGrWhUbhBrr5i9CRqbiRlhxdxRt1Cl+AY+bfQGQ+YD2DNTKh7w3HyokQWXGqGnWh92/S7upxTvX7oKC/pESr0g+DkbuVpd1r/Z0m9t8mvRBA+/COJNos99n3Jq1hBbOqYUcC25gCusGCbKU0rE5S8okjTVdiutxhYUTHFUIBLcrYHCK/HJZ0S4bzkQ4rT6oiyeM6yvhqxpNl1g6DhpcnB3D8M1yE+8e+CwwwSrWyJ7eh5Ac6+o/DXduL6HxCHsvqVZ9/+vr2Eg+cy2Hh/TWpjEqS7osqQqivQkb/LGdCZJo+vIzHGS6gznXKfozlOHmtyzrKrcTKuHfLg15BuvPPr101BzhDWF0eg4q2poalD2z8mg0slTZnf/qqpB5/tqCIp3EGbWT/VmOH7x1tZgoElJX0D4IaP/tPetQvazMtbmqiwLu89uvITkiQKRMXSCtxv6gDmapyW+MB6mE4zqEO9zO8LHBOlc8nxoa2DSd2IS8+I/uCiXKp0QHuokABWMVYcpo7e0ot6m+2WdVB0/WEIUsccRkiF2ErNu7nL1NzuC1I7+REA8Ua0vNqRXhiaRYCtWEqTzh/9MCt9iWwZ8cHuPZv9mgiyuG2lhXnaMJWOvBZ5m6CHZfkslkPSXg935gCPwrlZbX5VAn19uyMSHpN42KBJx9NM3XtmE2H5a55U="},
            {"courier_4",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc2Nzg5NjM3NDAxMCwKICAicHJvZmlsZUlkIiA6ICIzNTBjN2IzODhiMzk0MWRiODZmMjVlYWUwYzM5N2VkZCIsCiAgInByb2ZpbGVOYW1lIiA6ICJOMF9TTDMzUCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS85NGZkMzlmMmRlYTRkZjBkNWY2YzM5MzRhNGM4ZWI5NTNjY2VhZTgwMWM4Y2Q0MThjMTBjNjkwODcxYmU5ZTFhIgogICAgfQogIH0KfQ==",
                    "PJnAxrm7dkMXgDLfMC9ex7ZPsvdwdSBx1IF/2xtxRFtsCemj1Z50509EKdosEBhvx0Vt7UW6laY2elb8V7754t351DvSdABR7wJQcIv5Cr5xndHo82536ACpYpZoagTwtPdNKwDXIJzwmyVJGWBejtP04ucNhhSmETorE3qyJhgo7FIFrL5Dkfb24oRnJyNcAOzq86DCGlt9/HinFaRL+YKy1Hm9yU2PbMb97KSPwLLdhEQZA5tMwCdWAi3k4hJl5ZMEeb3VzHMIL0bVmiEgsW1znef8piYgo2TAVuO8d03b6c4EGs/AKQmfLhBzTOVQRBAGBTFbe6z0NEUKTtjrzOdRwp7TirdkoEY//xyhsFwmhLqIRa1/1yTOBA9/y+pH/PDNOva2/q+GhY+oVkPe5/r/gKMjqOQ8ybB7JE/koBEmvrS0pgTcj9apK9hNH9o1RLUe+5S9dAmKHTDCaSI0ld8AflwxHDD3RpXWh33O4jHMoDHqlmUn/yYn1w0adZS8o5RFfjXzb57EGk74QQOymNo9iTuVFRTDjfqxgYqJYmMgEfE349zsoBgwLbmkgpCP0qYrQZRKMR4G+wrQq69Gc8+8LNllqYv+iwJRZbFETWl6hhGiPKSlEVNGEVz4edjs4qr4KEqsEvDHeEIqOP6NVPp7Sqh8B5I8hktrbjy/TVQ="},
            {"broker_5",
                    "ewogICJ0aW1lc3RhbXAiIDogMTYyMDg0ODg3ODY0NSwKICAicHJvZmlsZUlkIiA6ICIyMWUzNjdkNzI1Y2Y0ZTNiYjI2OTJjNGEzMDBhNGRlYiIsCiAgInByb2ZpbGVOYW1lIiA6ICJHZXlzZXJNQyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS81MjU4YmYzZGNkMWM2NTZkZTk0OWUyMTc5MDQ5MzRhMGJlZmMyOTViOWJlZTNiYTc0MzIxY2ViYWQ2ZGFlYmJmIgogICAgfQogIH0KfQ==",
                    "kJd8OiadVCCufGBQSibX/BIgooyvwToCh52oZyKEf6rUIShaa57IN7AS8t9JfDDY6JgjUbbsbn+mSDt5TXvav5olVeZLGgDU13fBHeXpgTUI8xCEWPReuOUObkXYRZPtkiS4XLMIoJ7rj48GvpfN76mnIpvPAGwPautZs/R27gTq4cuUSIFNmDazZ2XdqSFsPmnxKtvHtwEz0UGmueahyqLUDoP5HqjZmOp6mvmijT2Diz9dbI12TUC7LKqbk4T0kUNJJ++geq3x6F6XvpdMthC4AJD6GuC1ek1IOctPZ+tzGjgjjC7J1ygpVkk2K8VOOUI34CXl2e2CdWMuCqkovzq7IVIrWQ4y+FrukNYoumt4OXGKt6z1WgHHMg/rllA8sk+/BTO0RMNljKvYdBTEmUFP3YDHB/RrQyImtSrv1apF4vDEEPy0+PHeaIgBw1/wQyQE6BR2peLcn9jwDiyBb4ufzuTy29t4rd459ReZCq9pZpO4Y278ebHuxmFlcqk7vmYOuB9ednlyhoLP68ZDM4xCGkCUcSzsu3uM9t6B0Y9imn82AIgpv2XwHRo3H/feZwqYd9v56BLDzfSijkT/rdCrBRPkLOgQ05PE3yAngKQATxXFxGos6bhs4goYkenfT5uAjbwIzWvEYDPVXGKeRMFj5TwQHM6acNpma2beges="}
    };

    private static final String[] EXPLORER_NAMES = {"Hollis", "Maren", "Sable", "Cobb", "Yara", "Toren", "Vesper", "Kestrel"};
    private static final String[] EXPLORER_COLORS = {"&#38BDF8&l", "&#34D399&l", "&#FBBF24&l", "&#A855F7&l", "&#578294&l", "&#789471&l"};

    private static final List<String> LINES_EXPLORE_DOCK = List.of(
            "&#BAE6FDManifest says three freighters cleared customs before dawn.",
            "&#CBD5E1Keep your eyes off the sealed cargo—guards shoot first on pier two.",
            "&#38BDF8Water lift inside the Blackmarket reaches every tier in seconds.",
            "&#94A3B8Tide smells like rust and ozone down by the loading cranes."
    );
    private static final List<String> LINES_EXPLORE_BLACKMARKET = List.of(
            "&#C084FCUpper balconies carry the quietest backroom hardware in LowerCity.",
            "&#FDE047Step clean into the water core—don't hesitate on the threshold.",
            "&#BAE6FDStalls on floor two swap stock twice a tide.",
            "&#34D399Half the dock crews trade upstairs once the Crimson shift rotates."
    );
    private static final List<String> LINES_EXPLORER_CHAT = List.of(
            "&#BAE6FDDid you check the upper floor booths? Stock shifted since last sweep.",
            "&#CBD5E1Water lift is running smooth today—beats hauling crates up ladders.",
            "&#FDE047Stay clear of the guarded cargo bays unless you want sirens ringing.",
            "&#94A3B8Heard the Blackmarket upper floor has fresh components in."
    );
    private static final List<String> LINES_GUARD_PATROL = List.of(
            "&#FCA5A5Sector perimeter clear. Keep distance from Imperial cargo crates.",
            "&#EF4444Credentials ready on the pier, citizen.",
            "&#FCA5A5Manifest lock verified on Cargo Bay—move along.",
            "&#EF4444Contraband sweeps remain active across all Blackmarket floors."
    );
    private static final List<String> LINES_GUARD_COMBAT = List.of(
            "&#EF4444&lCargo breach! Lock down the piers!",
            "&#EF4444&lDrop the contraband—surround the target!",
            "&#FCA5A5All units converge! Protect the Imperial freight!"
    );

    public enum ActorRole { EXPLORER, GUARD }
    public enum AiState { IDLE, ROAMING, AT_POI, STARING, CHATTING, APPROACHING_ELEVATOR, RIDING_ELEVATOR, GUARD_WATCH, GUARD_PATROL, INTERCEPTING }

    public record FloorTier(int index, double repY, int nodeCount) {}
    public record PortPoi(String id, PoiType type, String sourceId, double x, double y, double z, float yaw, int floorIndex) {}
    public record ElevatorStop(int floorY, int floorIndex, double entryX, double entryY, double entryZ,
                               double exitX, double exitY, double exitZ) {}
    public record WaterElevatorShaft(String id, int minY, int maxY, double centerX, double centerZ,
                                     boolean upPreferred, boolean downPreferred, List<ElevatorStop> stops) {}
    public record CustomGuardPost(String id, double x, double y, double z, float yaw, double patrolRadius) {}

    private static final class PortActor {
        final String id;
        final ActorRole role;
        final int slotSeed;
        @Nullable NPC npc;
        AiState state = AiState.IDLE;
        long stateEndsAtMs = 0L;
        long nextBubbleAtMs = 0L;
        long nextSocialAtMs = 0L;
        long nextActionAtMs = 0L;
        double hp = 45.0;
        long respawnAtMs = 0L;

        @Nullable String chatPartnerId;
        @Nullable Location moveTarget;
        @Nullable Location finalDestination;
        @Nullable Location activeNavTarget;
        @Nullable Location lastBriskLoc;
        long lastBriskCheckMs = 0L;
        final Deque<Location> pathQueue = new ArrayDeque<>();
        @Nullable String lastNodeId;
        @Nullable Location lastSafeLoc;
        @Nullable Location progressCheckLoc;
        long progressCheckAtMs = 0L;
        int stallStrikes = 0;

        // Multi-floor Water Elevator transit context
        @Nullable WaterElevatorShaft activeShaft;
        @Nullable ElevatorStop entryStop;
        @Nullable ElevatorStop exitStop;
        @Nullable Location postElevatorDest;
        @Nullable UUID postElevatorPursuitTarget;
        AiState postElevatorState = AiState.ROAMING;
        int elevatorTicks = 0;

        // Cargo Guard & Combat context
        @Nullable String assignedCargoId;
        int guardSlotIdx = 0;
        @Nullable UUID combatTargetId;
        long combatUntilMs = 0L;
        @Nullable PortPoi claimedPoi;
        @Nullable TextDisplay nameplateDisplay;
        String coloredNameplate = "";
        final Map<String, Integer> circularLineIdx = new HashMap<>();

        PortActor(String id, ActorRole role, int slotSeed, @Nullable NPC npc) {
            this.id = id;
            this.role = role;
            this.slotSeed = slotSeed;
            this.npc = npc;
        }
    }

    private record ActiveBubble(dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.WorldLayeredBubble bubble, Entity anchor, long expiresAtMs) {}

    private final DCCosmetics plugin;
    private final SlumsWorldService worldService;
    private final SlumsOperationsService operationsService;
    private final NpcLearningBrain learningBrain;
    private final File configFile;

    private boolean enabled = true;
    private boolean paused = false;
    private String worldName = SlumsWorldService.DEFAULT_SLUMS_WORLD;
    private final List<String> portRegions = new ArrayList<>(List.of("port", "blackmarket"));
    private @Nullable Location fallbackCenter;
    private int scanRadius = 54;
    private int explorersTarget = 6;
    private int guardsTarget = 5;
    private double explorerSpeed = 0.94;
    private double guardPatrolSpeed = 1.02;
    private double guardChaseSpeed = 1.38;

    private final List<FloorTier> floors = new ArrayList<>();
    private final List<Location> walkableNodes = new ArrayList<>();
    private final List<PortPoi> pois = new ArrayList<>();
    private final List<WaterElevatorShaft> waterElevators = new ArrayList<>();
    private final Map<String, CustomGuardPost> customGuardPosts = new LinkedHashMap<>();

    private final Map<String, PortActor> actors = new ConcurrentHashMap<>();
    private final Set<String> claimedPois = ConcurrentHashMap.newKeySet();
    private final List<ActiveBubble> bubbles = Collections.synchronizedList(new ArrayList<>());

    private BukkitTask mainTickTask;
    private BukkitTask fastMotionTask;
    private boolean hazardsPurgedOnce = false;
    private long lastSpawnSyncMs = 0L;
    private long lastSaveMs = 0L;
    private long lastPurgeMs = 0L;

    public PortAiService(DCCosmetics plugin, SlumsWorldService worldService, SlumsOperationsService operationsService) {
        this.plugin = plugin;
        this.worldService = worldService;
        this.operationsService = operationsService;
        File slumsDir = new File(plugin.getDataFolder(), "slums");
        this.configFile = new File(slumsDir, "port_ai.yml");
        this.learningBrain = new NpcLearningBrain(plugin, new File(slumsDir, "port_brain.yml"));
    }

    public NpcLearningBrain getLearningBrain() { return learningBrain; }

    public void init() {
        loadConfig();
        learningBrain.load();
        purgeResidualPortWalkers();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        startTicker();
    }

    public void shutdown() {
        if (mainTickTask != null) { mainTickTask.cancel(); mainTickTask = null; }
        if (fastMotionTask != null) { fastMotionTask.cancel(); fastMotionTask = null; }
        HandlerList.unregisterAll(this);
        despawnAll();
        learningBrain.save();
        saveConfig();
    }

    private void startTicker() {
        if (mainTickTask != null) mainTickTask.cancel();
        if (fastMotionTask != null) fastMotionTask.cancel();
        mainTickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 45L, 4L);
        fastMotionTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickFastMotion20Hz, 45L, 1L);
    }

    private void purgeResidualPortWalkers() {
        if (CitizensAPI.getPlugin() == null || !CitizensAPI.hasImplementation()) return;
        List<NPC> stale = new ArrayList<>();
        for (NPC npc : CitizensAPI.getNPCRegistry()) {
            if (npc.data().has(TAG_PORT_ACTOR)) stale.add(npc);
        }
        for (NPC npc : stale) {
            try { npc.destroy(); } catch (Throwable ignored) {}
        }
    }

    // =========================================================================
    // Config Persistence (slums/port_ai.yml)
    // =========================================================================

    public void loadConfig() {
        floors.clear();
        walkableNodes.clear();
        pois.clear();
        waterElevators.clear();
        customGuardPosts.clear();
        fallbackCenter = null;

        if (!configFile.exists()) {
            saveConfig();
            return;
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
        this.enabled = cfg.getBoolean("enabled", true);
        this.paused = cfg.getBoolean("paused", false);
        this.worldName = cfg.getString("world", worldService.getSlumsWorldName());
        this.scanRadius = Math.max(20, Math.min(110, cfg.getInt("scan_radius", 54)));
        this.explorersTarget = Math.max(0, Math.min(18, cfg.getInt("explorers_target", 6)));
        this.guardsTarget = Math.max(0, Math.min(18, cfg.getInt("guards_target", 5)));
        this.explorerSpeed = Math.max(0.6, Math.min(1.4, cfg.getDouble("explorer_speed", 0.94)));
        this.guardPatrolSpeed = Math.max(0.6, Math.min(1.5, cfg.getDouble("guard_patrol_speed", 1.02)));
        this.guardChaseSpeed = Math.max(1.0, Math.min(1.75, cfg.getDouble("guard_chase_speed", 1.38)));

        List<String> loadedRegs = cfg.getStringList("regions");
        if (!loadedRegs.isEmpty()) {
            portRegions.clear();
            for (String r : loadedRegs) {
                if (r != null && !r.isBlank()) portRegions.add(r.trim());
            }
        }

        World w = Bukkit.getWorld(worldName);
        if (cfg.isConfigurationSection("center") && w != null) {
            fallbackCenter = new Location(w,
                    cfg.getDouble("center.x"), cfg.getDouble("center.y"), cfg.getDouble("center.z"));
        }

        ConfigurationSection flSec = cfg.getConfigurationSection("floors");
        if (flSec != null) {
            for (String k : flSec.getKeys(false)) {
                ConfigurationSection s = flSec.getConfigurationSection(k);
                if (s != null) {
                    floors.add(new FloorTier(s.getInt("index"), s.getDouble("rep_y"), s.getInt("nodes")));
                }
            }
        }

        if (w != null) {
            ConfigurationSection nodeSec = cfg.getConfigurationSection("walkable_nodes");
            if (nodeSec != null) {
                for (String k : nodeSec.getKeys(false)) {
                    ConfigurationSection s = nodeSec.getConfigurationSection(k);
                    if (s != null) {
                        walkableNodes.add(new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z")));
                    }
                }
            }
        }

        ConfigurationSection poiSec = cfg.getConfigurationSection("pois");
        if (poiSec != null) {
            for (String k : poiSec.getKeys(false)) {
                ConfigurationSection s = poiSec.getConfigurationSection(k);
                if (s == null) continue;
                PoiType t = PoiType.SIGN;
                try { t = PoiType.valueOf(s.getString("type", "SIGN")); } catch (Throwable ignored) {}
                pois.add(new PortPoi(k, t, s.getString("source", "prop"),
                        s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        (float) s.getDouble("yaw", 0.0), s.getInt("floor", 0)));
            }
        }

        ConfigurationSection elSec = cfg.getConfigurationSection("water_elevators");
        if (elSec != null) {
            for (String k : elSec.getKeys(false)) {
                ConfigurationSection s = elSec.getConfigurationSection(k);
                if (s == null) continue;
                List<ElevatorStop> stops = new ArrayList<>();
                ConfigurationSection stSec = s.getConfigurationSection("stops");
                if (stSec != null) {
                    for (String sk : stSec.getKeys(false)) {
                        ConfigurationSection st = stSec.getConfigurationSection(sk);
                        if (st == null) continue;
                        stops.add(new ElevatorStop(
                                st.getInt("floor_y"), st.getInt("floor_idx"),
                                st.getDouble("entry_x"), st.getDouble("entry_y"), st.getDouble("entry_z"),
                                st.getDouble("exit_x"), st.getDouble("exit_y"), st.getDouble("exit_z")));
                    }
                }
                waterElevators.add(new WaterElevatorShaft(k,
                        s.getInt("min_y"), s.getInt("max_y"),
                        s.getDouble("center_x"), s.getDouble("center_z"),
                        s.getBoolean("up", true), s.getBoolean("down", true), stops));
            }
        }

        ConfigurationSection gpSec = cfg.getConfigurationSection("guard_posts");
        if (gpSec != null) {
            for (String k : gpSec.getKeys(false)) {
                ConfigurationSection s = gpSec.getConfigurationSection(k);
                if (s == null) continue;
                customGuardPosts.put(k, new CustomGuardPost(k, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        (float) s.getDouble("yaw", 0.0), s.getDouble("radius", 3.5)));
            }
        }
    }

    public void saveConfig() {
        File parent = configFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("enabled", enabled);
        cfg.set("paused", paused);
        cfg.set("world", worldName);
        cfg.set("regions", portRegions);
        cfg.set("scan_radius", scanRadius);
        cfg.set("explorers_target", explorersTarget);
        cfg.set("guards_target", guardsTarget);
        cfg.set("explorer_speed", explorerSpeed);
        cfg.set("guard_patrol_speed", guardPatrolSpeed);
        cfg.set("guard_chase_speed", guardChaseSpeed);
        if (fallbackCenter != null) {
            cfg.set("center.x", Math.round(fallbackCenter.getX() * 10.0) / 10.0);
            cfg.set("center.y", Math.round(fallbackCenter.getY() * 10.0) / 10.0);
            cfg.set("center.z", Math.round(fallbackCenter.getZ() * 10.0) / 10.0);
        }
        for (FloorTier ft : floors) {
            String p = "floors.floor_" + ft.index();
            cfg.set(p + ".index", ft.index());
            cfg.set(p + ".rep_y", Math.round(ft.repY() * 10.0) / 10.0);
            cfg.set(p + ".nodes", ft.nodeCount());
        }
        for (int i = 0; i < walkableNodes.size(); i++) {
            Location l = walkableNodes.get(i);
            String p = "walkable_nodes.n_" + i;
            cfg.set(p + ".x", Math.round(l.getX() * 100.0) / 100.0);
            cfg.set(p + ".y", Math.round(l.getY() * 100.0) / 100.0);
            cfg.set(p + ".z", Math.round(l.getZ() * 100.0) / 100.0);
        }
        for (PortPoi poi : pois) {
            String p = "pois." + poi.id();
            cfg.set(p + ".type", poi.type().name());
            cfg.set(p + ".source", poi.sourceId());
            cfg.set(p + ".x", Math.round(poi.x() * 100.0) / 100.0);
            cfg.set(p + ".y", Math.round(poi.y() * 100.0) / 100.0);
            cfg.set(p + ".z", Math.round(poi.z() * 100.0) / 100.0);
            cfg.set(p + ".yaw", Math.round(poi.yaw() * 10.0) / 10.0);
            cfg.set(p + ".floor", poi.floorIndex());
        }
        for (WaterElevatorShaft shaft : waterElevators) {
            String p = "water_elevators." + shaft.id();
            cfg.set(p + ".min_y", shaft.minY());
            cfg.set(p + ".max_y", shaft.maxY());
            cfg.set(p + ".center_x", Math.round(shaft.centerX() * 100.0) / 100.0);
            cfg.set(p + ".center_z", Math.round(shaft.centerZ() * 100.0) / 100.0);
            cfg.set(p + ".up", shaft.upPreferred());
            cfg.set(p + ".down", shaft.downPreferred());
            for (int i = 0; i < shaft.stops().size(); i++) {
                ElevatorStop st = shaft.stops().get(i);
                String sp = p + ".stops.s_" + i;
                cfg.set(sp + ".floor_y", st.floorY());
                cfg.set(sp + ".floor_idx", st.floorIndex());
                cfg.set(sp + ".entry_x", Math.round(st.entryX() * 100.0) / 100.0);
                cfg.set(sp + ".entry_y", Math.round(st.entryY() * 100.0) / 100.0);
                cfg.set(sp + ".entry_z", Math.round(st.entryZ() * 100.0) / 100.0);
                cfg.set(sp + ".exit_x", Math.round(st.exitX() * 100.0) / 100.0);
                cfg.set(sp + ".exit_y", Math.round(st.exitY() * 100.0) / 100.0);
                cfg.set(sp + ".exit_z", Math.round(st.exitZ() * 100.0) / 100.0);
            }
        }
        for (CustomGuardPost gp : customGuardPosts.values()) {
            String p = "guard_posts." + gp.id();
            cfg.set(p + ".x", Math.round(gp.x() * 100.0) / 100.0);
            cfg.set(p + ".y", Math.round(gp.y() * 100.0) / 100.0);
            cfg.set(p + ".z", Math.round(gp.z() * 100.0) / 100.0);
            cfg.set(p + ".yaw", Math.round(gp.yaw() * 10.0) / 10.0);
            cfg.set(p + ".radius", gp.patrolRadius());
        }
        try {
            cfg.save(configFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("[PortAiService] Failed saving slums/port_ai.yml: " + ex.getMessage());
        }
    }

    // =========================================================================
    // Multi-Floor Port + Blackmarket + Core Water Elevator Scanner
    // =========================================================================

    public void scanPortAndBlackmarket(CommandSender sender, @Nullable String overrideWorld, List<String> overrideRegions) {
        String targetWorld = overrideWorld != null ? overrideWorld : worldName;
        World world = Bukkit.getWorld(targetWorld);
        if (world == null) {
            DCMessage.sendError(sender, "World &#FFFFFF" + targetWorld + " &#FCA5A5is not loaded.");
            return;
        }
        this.worldName = world.getName();

        if (!overrideRegions.isEmpty()) {
            portRegions.clear();
            portRegions.addAll(overrideRegions);
        } else if (sender instanceof Player p && p.getWorld().equals(world)) {
            for (String rId : worldService.getWorldGuardRegionsAt(p.getLocation())) {
                if (!rId.equalsIgnoreCase(worldService.getSlumsRegionId())
                        && portRegions.stream().noneMatch(e -> e.equalsIgnoreCase(rId))) {
                    portRegions.add(rId);
                }
            }
            if (fallbackCenter == null) fallbackCenter = p.getLocation().clone();
        }

        List<ProtectedRegion> activeRegs = new ArrayList<>();
        for (String rId : portRegions) {
            ProtectedRegion r = worldService.getWorldGuardRegion(world.getName(), rId);
            if (r != null) activeRegs.add(r);
        }

        if (activeRegs.isEmpty() && fallbackCenter == null && !(sender instanceof Player)) {
            DCMessage.sendError(sender, "No WorldGuard regions matched &#FFFFFF" + String.join(", ", portRegions)
                    + "&#FCA5A5. Run from in-game inside the Port/Blackmarket or pass region names.");
            return;
        }
        if (activeRegs.isEmpty() && sender instanceof Player p) {
            fallbackCenter = p.getLocation().clone();
        }

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        if (!activeRegs.isEmpty()) {
            for (ProtectedRegion r : activeRegs) {
                BlockVector3 rMin = r.getMinimumPoint();
                BlockVector3 rMax = r.getMaximumPoint();
                minX = Math.min(minX, rMin.x()); minY = Math.min(minY, rMin.y()); minZ = Math.min(minZ, rMin.z());
                maxX = Math.max(maxX, rMax.x()); maxY = Math.max(maxY, rMax.y()); maxZ = Math.max(maxZ, rMax.z());
            }
        } else {
            minX = fallbackCenter.getBlockX() - scanRadius;
            maxX = fallbackCenter.getBlockX() + scanRadius;
            minZ = fallbackCenter.getBlockZ() - scanRadius;
            maxZ = fallbackCenter.getBlockZ() + scanRadius;
            minY = Math.max(world.getMinHeight() + 1, fallbackCenter.getBlockY() - 18);
            maxY = Math.min(world.getMaxHeight() - 3, fallbackCenter.getBlockY() + 34);
        }
        minY = Math.max(world.getMinHeight() + 1, minY);
        maxY = Math.min(world.getMaxHeight() - 3, maxY);

        floors.clear();
        walkableNodes.clear();
        pois.clear();
        waterElevators.clear();

        Map<Long, int[]> waterColumnSpan = new HashMap<>(); // colKey -> [minY, maxY, bubbleUpFlags, bubbleDownFlags]
        List<Location> rawWalkables = new ArrayList<>();
        Set<String> dedupe = new HashSet<>();
        int poiIdx = 1;

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (!isInsideScanBounds(activeRegs, x, z)) continue;
                int runStart = Integer.MIN_VALUE;
                int runUp = 0;
                int runDown = 0;

                for (int y = minY; y <= maxY; y++) {
                    Block b = world.getBlockAt(x, y, z);
                    Material mat = b.getType();
                    if (mat == Material.WATER || mat == Material.BUBBLE_COLUMN) {
                        if (runStart == Integer.MIN_VALUE) runStart = y;
                        if (mat == Material.BUBBLE_COLUMN && b.getBlockData() instanceof BubbleColumn bc) {
                            if (bc.isDrag()) runDown++;
                            else runUp++;
                        }
                    } else {
                        if (runStart != Integer.MIN_VALUE && (y - runStart) >= 4) {
                            Material base = world.getBlockAt(x, runStart - 1, z).getType();
                            if (base == Material.SOUL_SAND) runUp += 3;
                            if (base == Material.MAGMA_BLOCK) runDown += 3;
                            waterColumnSpan.put(packXZ(x, z), new int[]{runStart, y - 1, runUp, runDown});
                        }
                        runStart = Integer.MIN_VALUE;
                        runUp = 0;
                        runDown = 0;

                        // Sample clean interior & pier walkable spots on coarse 2-block grid to seed floors & Brain
                        if (((x + z) & 1) == 0 && (x & 1) == 0 && isOpenWalkableBlock(world, x, y, z)) {
                            Location wl = new Location(world, x + 0.5, computeSurfaceY(world, x, y + 1, z), z + 0.5);
                            rawWalkables.add(wl);
                        }

                        if (mat == Material.CAMPFIRE || mat == Material.SOUL_CAMPFIRE) {
                            String key = "CAMP:" + x + "," + y + "," + z;
                            if (dedupe.add(key)) {
                                pois.add(new PortPoi("poi_" + poiIdx++, PoiType.CAMPFIRE, mat.name(),
                                        x + 0.5, y, z + 0.5, 0f, 0));
                            }
                        } else if ((mat == Material.PLAYER_HEAD || mat == Material.PLAYER_WALL_HEAD || mat == Material.BARREL)
                                && !b.getRelative(BlockFace.UP).getType().isSolid()
                                && ((x + z) % 3 == 0)) {
                            String key = "CRATE:" + x + "," + y + "," + z;
                            if (dedupe.add(key)) {
                                pois.add(new PortPoi("poi_" + poiIdx++, PoiType.CUSHION, "block:" + mat.name().toLowerCase(Locale.ROOT),
                                        x + 0.5, y, z + 0.5, 0f, 0));
                            }
                        }
                    }
                }
                if (runStart != Integer.MIN_VALUE && (maxY + 1 - runStart) >= 4) {
                    Material base = world.getBlockAt(x, runStart - 1, z).getType();
                    if (base == Material.SOUL_SAND) runUp += 3;
                    if (base == Material.MAGMA_BLOCK) runDown += 3;
                    waterColumnSpan.put(packXZ(x, z), new int[]{runStart, maxY, runUp, runDown});
                }
            }
        }

        // MyFurniture scan across scanned bounds (stalls, crates, benches, neon signs, terminals)
        for (int gx = minX; gx <= maxX; gx += 18) {
            for (int gz = minZ; gz <= maxZ; gz += 18) {
                int midY = (minY + maxY) / 2;
                for (ResolvedFurniture rf : worldService.scanMyFurnitureNear(new Location(world, gx, midY, gz), 24.0)) {
                    Location fl = rf.location();
                    if (!world.equals(fl.getWorld())) continue;
                    if (!isInsideScanBounds(activeRegs, fl.getBlockX(), fl.getBlockZ())) continue;
                    PoiType pType = worldService.classifyWorldProp(rf.id());
                    if (pType == null) pType = PoiType.SIGN;
                    String key = pType.name() + ":" + fl.getBlockX() + "," + fl.getBlockY() + "," + fl.getBlockZ();
                    if (dedupe.add(key)) {
                        pois.add(new PortPoi("poi_" + poiIdx++, pType, rf.id(), fl.getX(), fl.getY(), fl.getZ(), fl.getYaw(), 0));
                    }
                }
            }
        }

        // Cluster Y levels into distinct Multi-Floor Tiers
        floors.addAll(clusterFloorTiers(rawWalkables));
        for (Location wl : rawWalkables) {
            if (walkableNodes.size() < 420) walkableNodes.add(wl);
        }
        // Remap scanned POI floor indices
        List<PortPoi> remappedPois = new ArrayList<>(pois.size());
        for (PortPoi p : pois) {
            remappedPois.add(new PortPoi(p.id(), p.type(), p.sourceId(), p.x(), p.y(), p.z(), p.yaw(), resolveFloorIndex(p.y())));
        }
        pois.clear();
        pois.addAll(remappedPois);

        // Cluster vertical Water Columns into core WaterElevatorShafts & scan open doorway landings at every floor!
        waterElevators.addAll(buildWaterElevatorShafts(world, activeRegs, waterColumnSpan));

        // Seed verified multi-floor nodes & elevator landing pads directly into Port LearningBrain
        List<Location> seeds = new ArrayList<>();
        for (int i = 0; i < walkableNodes.size(); i += Math.max(1, walkableNodes.size() / 90)) {
            seeds.add(walkableNodes.get(i));
        }
        for (WaterElevatorShaft shaft : waterElevators) {
            for (ElevatorStop st : shaft.stops()) {
                seeds.add(new Location(world, st.entryX(), st.entryY(), st.entryZ()));
                seeds.add(new Location(world, st.exitX(), st.exitY(), st.exitZ()));
            }
        }
        for (PortCargoStash cs : operationsService.getPortCargos().values()) {
            if (world.getName().equalsIgnoreCase(cs.world())) {
                double wy = NpcNavHelper.findWalkableY(world, cs.x(), cs.y(), cs.z(), 3);
                seeds.add(new Location(world, cs.x() + 0.5, wy, cs.z() + 0.5));
            }
        }
        learningBrain.seedVerifiedWaypoints(seeds);
        seedConnectedStairAndPierEdges(seeds);
        learningBrain.save();
        saveConfig();

        DCMessage.sendGeneral(sender, "Scanned Port & Blackmarket (&#FFFFFF" + world.getName() + "&#0CBF93): Floors=&#FFFFFF"
                + floors.size() + "&#0CBF93, WaterElevators=&#FFFFFF" + waterElevators.size()
                + "&#0CBF93, WalkNodes=&#FFFFFF" + walkableNodes.size() + "&#0CBF93, POIs=&#FFFFFF" + pois.size() + "&#0CBF93.");
    }

    private void seedConnectedStairAndPierEdges(List<Location> seeds) {
        if (seeds.size() < 2) return;
        for (int i = 0; i < seeds.size(); i++) {
            Location a = seeds.get(i);
            String idA = learningBrain.nearestSafeNodeId(a, 2.2);
            if (idA == null) continue;
            for (int j = i + 1; j < seeds.size(); j++) {
                Location b = seeds.get(j);
                double dy = Math.abs(a.getY() - b.getY());
                if (dy > 2.3) continue;
                double dHoriz = Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
                if (dHoriz >= 1.8 && dHoriz <= 6.0) {
                    String idB = learningBrain.nearestSafeNodeId(b, 2.2);
                    if (idB != null && !idA.equals(idB)) {
                        learningBrain.recordEdgeTransition(idA, idB, true);
                    }
                }
            }
        }
    }

    private List<FloorTier> clusterFloorTiers(List<Location> spots) {
        if (spots.isEmpty()) return List.of();
        TreeMap<Integer, Integer> yHist = new TreeMap<>();
        for (Location l : spots) {
            int ry = (int) Math.round(l.getY());
            yHist.merge(ry, 1, Integer::sum);
        }
        List<FloorTier> result = new ArrayList<>();
        int clusterStartY = Integer.MIN_VALUE;
        double weightedSum = 0.0;
        int clusterCount = 0;
        int idx = 0;
        for (Map.Entry<Integer, Integer> e : yHist.entrySet()) {
            int y = e.getKey(), cnt = e.getValue();
            if (clusterStartY == Integer.MIN_VALUE || (y - clusterStartY) <= 2) {
                if (clusterStartY == Integer.MIN_VALUE) clusterStartY = y;
                weightedSum += y * cnt;
                clusterCount += cnt;
            } else {
                if (clusterCount >= 4) {
                    result.add(new FloorTier(idx++, weightedSum / clusterCount, clusterCount));
                }
                clusterStartY = y;
                weightedSum = y * cnt;
                clusterCount = cnt;
            }
        }
        if (clusterCount >= 4) {
            result.add(new FloorTier(idx, weightedSum / clusterCount, clusterCount));
        }
        return result;
    }

    private int resolveFloorIndex(double y) {
        int best = 0;
        double bestDy = Double.MAX_VALUE;
        for (FloorTier ft : floors) {
            double dy = Math.abs(ft.repY() - y);
            if (dy < bestDy) { bestDy = dy; best = ft.index(); }
        }
        return best;
    }

    private List<WaterElevatorShaft> buildWaterElevatorShafts(World w, List<ProtectedRegion> activeRegs,
                                                              Map<Long, int[]> waterColumnSpan) {
        List<WaterElevatorShaft> shafts = new ArrayList<>();
        if (waterColumnSpan.isEmpty()) return shafts;

        Set<Long> visited = new HashSet<>();
        int shaftIdx = 1;
        int[][] adjOffsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};

        for (Long startKey : waterColumnSpan.keySet()) {
            if (!visited.add(startKey)) continue;
            List<long[]> component = new ArrayList<>();
            ArrayDeque<Long> q = new ArrayDeque<>();
            q.add(startKey);
            while (!q.isEmpty()) {
                long k = q.poll();
                int x = (int) (k >> 32), z = (int) k;
                int[] span = waterColumnSpan.get(k);
                component.add(new long[]{x, z, span[0], span[1], span[2], span[3]});
                for (int[] off : adjOffsets) {
                    long nk = packXZ(x + off[0], z + off[1]);
                    if (waterColumnSpan.containsKey(nk) && visited.add(nk)) {
                        q.add(nk);
                    }
                }
            }

            // Compute shaft center & vertical span; reject large ambient ponds (diameter > 4x4)
            if (component.size() > 16) continue;
            int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
            double sumX = 0, sumZ = 0;
            int upWeight = 0, downWeight = 0;
            Set<Long> shaftCols = new HashSet<>();
            for (long[] c : component) {
                shaftCols.add(packXZ((int) c[0], (int) c[1]));
                sumX += c[0] + 0.5;
                sumZ += c[1] + 0.5;
                minY = Math.min(minY, (int) c[2]);
                maxY = Math.max(maxY, (int) c[3]);
                upWeight += (int) c[4];
                downWeight += (int) c[5];
            }
            if ((maxY - minY) < 4) continue;

            double centerX = sumX / component.size();
            double centerZ = sumZ / component.size();

            // Discover clean walkable doorway landings at every Y connected to this water elevator shaft!
            List<ElevatorStop> discoveredStops = new ArrayList<>();
            Map<Integer, ElevatorStop> stopsByFloorIdx = new LinkedHashMap<>();

            for (int y = minY; y <= maxY + 1; y++) {
                ElevatorStop cand = findBestShaftDoorwayAtY(w, activeRegs, shaftCols, centerX, centerZ, y);
                if (cand == null) continue;
                int fIdx = resolveFloorIndex(cand.entryY());
                // Deduplicate stops on the exact same floor tier
                if (!stopsByFloorIdx.containsKey(fIdx)) {
                    stopsByFloorIdx.put(fIdx, cand);
                }
            }
            discoveredStops.addAll(stopsByFloorIdx.values());
            discoveredStops.sort(Comparator.comparingInt(ElevatorStop::floorY));

            if (discoveredStops.size() >= 2) {
                boolean upPref = upWeight >= downWeight || downWeight == 0;
                boolean downPref = downWeight > 0 || upWeight == 0;
                shafts.add(new WaterElevatorShaft("elev_" + shaftIdx++, minY, maxY,
                        centerX, centerZ, upPref, downPref, discoveredStops));
            }
        }
        return shafts;
    }

    private @Nullable ElevatorStop findBestShaftDoorwayAtY(World w, List<ProtectedRegion> activeRegs,
                                                           Set<Long> shaftCols, double centerX, double centerZ, int y) {
        int cx = (int) Math.floor(centerX);
        int cz = (int) Math.floor(centerZ);
        int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};
        for (int radius = 1; radius <= 3; radius++) {
            for (long colKey : shaftCols) {
                int sx = (int) (colKey >> 32), sz = (int) colKey;
                for (int[] d : dirs) {
                    int ox = sx + d[0] * radius;
                    int oz = sz + d[1] * radius;
                    if (shaftCols.contains(packXZ(ox, oz))) continue;
                    if (!isInsideScanBounds(activeRegs, ox, oz)) continue;
                    // Check solid landing + 2 blocks headroom
                    Block floor = w.getBlockAt(ox, y - 1, oz);
                    Block feet = w.getBlockAt(ox, y, oz);
                    Block head = w.getBlockAt(ox, y + 1, oz);
                    Material fm = floor.getType();
                    if (!fm.isSolid() || fm == Material.WATER || fm == Material.LAVA
                            || fm == Material.SOUL_SAND || fm == Material.MAGMA_BLOCK) continue;
                    if (feet.getType().isSolid() || head.getType().isSolid()) continue;
                    if (feet.getType() == Material.WATER || feet.getType() == Material.BUBBLE_COLUMN) continue;

                    // Verify doorway between shaft edge and landing pad isn't blocked by a solid wall
                    if (radius > 1) {
                        int mx = sx + d[0], mz = sz + d[1];
                        Block midFeet = w.getBlockAt(mx, y, mz);
                        Block midHead = w.getBlockAt(mx, y + 1, mz);
                        if (midFeet.getType().isOccluding() || midHead.getType().isOccluding()) continue;
                    }

                    double exitX = ox + 0.5;
                    double exitZ = oz + 0.5;
                    double standY = computeSurfaceY(w, ox, y, oz);
                    return new ElevatorStop(y, resolveFloorIndex(standY),
                            exitX, standY, exitZ,
                            exitX + d[0] * 0.45, standY, exitZ + d[1] * 0.45);
                }
            }
        }
        return null;
    }

    private boolean isInsideScanBounds(List<ProtectedRegion> activeRegs, int x, int z) {
        if (!activeRegs.isEmpty()) {
            for (ProtectedRegion r : activeRegs) {
                int midY = (r.getMinimumPoint().y() + r.getMaximumPoint().y()) / 2;
                if (r.contains(BlockVector3.at(x, midY, z))) return true;
            }
            return false;
        }
        if (fallbackCenter == null) return false;
        double dx = (x + 0.5) - fallbackCenter.getX();
        double dz = (z + 0.5) - fallbackCenter.getZ();
        return (dx * dx + dz * dz) <= (scanRadius * scanRadius);
    }

    public boolean isInsidePortBounds(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equalsIgnoreCase(worldName)) return false;
        for (String rId : portRegions) {
            ProtectedRegion r = worldService.getWorldGuardRegion(worldName, rId);
            if (r != null && r.contains(BlockVector3.at(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()))) {
                return true;
            }
        }
        if (fallbackCenter != null && loc.getWorld().equals(fallbackCenter.getWorld())) {
            double rMax = scanRadius + 14.0;
            return loc.distanceSquared(fallbackCenter) <= rMax * rMax;
        }
        return !walkableNodes.isEmpty() && loc.distanceSquared(walkableNodes.get(0)) <= 70.0 * 70.0;
    }

    // =========================================================================
    // Main Tick & 20Hz Multi-Floor Water Elevator Motion Engine
    // =========================================================================

    private void tickFastMotion20Hz() {
        if (!enabled || paused) return;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        long now = System.currentTimeMillis();

        for (PortActor actor : actors.values()) {
            if (actor.state == AiState.RIDING_ELEVATOR) {
                stepWaterElevator20Hz(w, actor, now);
            }
        }
    }

    private void tick() {
        if (!enabled || paused) return;
        long now = System.currentTimeMillis();
        tickBubbles(now);

        World w = Bukkit.getWorld(worldName);
        if (w == null) return;

        if (!hazardsPurgedOnce) {
            hazardsPurgedOnce = true;
            learningBrain.purgeFalseHazards(w);
            purgeOrphanedPortDisplays(w);
        }
        if (now - lastPurgeMs >= 8000L) {
            lastPurgeMs = now;
            purgeOrphanedPortDisplays(w);
        }

        if (!isAnyPlayerNearPort(w, 86.0)) return;

        if (now - lastSpawnSyncMs >= 3500L) {
            lastSpawnSyncMs = now;
            syncPopulation(w, now);
        }

        for (PortActor actor : actors.values()) {
            tickActor(w, actor, now);
        }

        if (now - lastSaveMs >= 30_000L) {
            lastSaveMs = now;
            learningBrain.saveIfDirty();
        }
    }

    private boolean isAnyPlayerNearPort(World w, double radius) {
        if (w.getPlayers().isEmpty()) return false;
        double radSq = radius * radius;
        Location ref = resolvePortCenter(w);
        for (Player p : w.getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            if (isInsidePortBounds(p.getLocation())) return true;
            if (ref != null && p.getLocation().distanceSquared(ref) <= radSq) return true;
        }
        return false;
    }

    private @Nullable Location resolvePortCenter(World w) {
        if (fallbackCenter != null && w.equals(fallbackCenter.getWorld())) return fallbackCenter;
        if (!walkableNodes.isEmpty()) return walkableNodes.get(0);
        for (PortCargoStash cs : operationsService.getPortCargos().values()) {
            if (w.getName().equalsIgnoreCase(cs.world())) return new Location(w, cs.x() + 0.5, cs.y(), cs.z() + 0.5);
        }
        return null;
    }

    // =========================================================================
    // Population Management (Explorers + Main Cargo Guards)
    // =========================================================================

    private void syncPopulation(World w, long now) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Citizens")) return;

        int curExp = 0;
        int curGuards = 0;
        for (PortActor a : actors.values()) {
            if (a.role == ActorRole.EXPLORER) curExp++;
            else if (a.role == ActorRole.GUARD) curGuards++;
        }

        if (curExp < explorersTarget && (!walkableNodes.isEmpty() || resolvePortCenter(w) != null)) {
            spawnExplorer(w, curExp);
        }

        if (curGuards < guardsTarget) {
            spawnCargoGuard(w, curGuards, now);
        }
    }

    private void spawnExplorer(World w, int idxHint) {
        Location spawn = pickCleanPortSpawn(w, idxHint);
        if (spawn == null) return;

        String id = "port_exp_" + idxHint + "_" + ThreadLocalRandom.current().nextInt(100, 999);
        String name = EXPLORER_NAMES[idxHint % EXPLORER_NAMES.length];
        String col = EXPLORER_COLORS[idxHint % EXPLORER_COLORS.length];

        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, name);
        npc.data().setPersistent("temp_walker", true);
        npc.data().setPersistent("saving", false);
        npc.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
        npc.data().setPersistent(NPC.Metadata.NAMEPLATE_VISIBLE, false);
        npc.data().setPersistent(TAG_PORT_ACTOR, "explorer");
        npc.setProtected(true);

        String[] skin = EXPLORER_SKINS[(idxHint + ThreadLocalRandom.current().nextInt(EXPLORER_SKINS.length)) % EXPLORER_SKINS.length];
        try {
            SkinTrait st = npc.getOrAddTrait(SkinTrait.class);
            st.setShouldUpdateSkins(false);
            st.setSkinPersistent("port_" + skin[0], skin[2], skin[1]);
        } catch (Throwable ignored) {}
        try { npc.getOrAddTrait(LookClose.class).lookClose(false); } catch (Throwable ignored) {}

        npc.spawn(spawn);
        if (npc.getEntity() instanceof LivingEntity le) {
            try { le.setCollidable(false); } catch (Throwable ignored) {}
        }
        SkinProcessor.hardenSpawnedCitizensSkin(npc, "port_" + skin[0], skin[1], skin[2], null);

        PortActor actor = new PortActor(id, ActorRole.EXPLORER, idxHint, npc);
        actor.coloredNameplate = col + name;
        if (npc.getEntity() != null) mountNameplate(actor, npc.getEntity(), actor.coloredNameplate);
        actor.lastSafeLoc = spawn.clone();
        actor.state = AiState.IDLE;
        actor.stateEndsAtMs = System.currentTimeMillis() + 1400L;
        actors.put(id, actor);
    }

    private void spawnCargoGuard(World w, int idxHint, long now) {
        List<PortCargoStash> cargos = new ArrayList<>(operationsService.getPortCargos().values());
        List<PortGuardPost> opsPosts = new ArrayList<>(operationsService.getPortGuards().values());
        List<CustomGuardPost> customPosts = new ArrayList<>(customGuardPosts.values());

        Location spawn = null;
        String cargoId = null;
        if (!cargos.isEmpty()) {
            PortCargoStash cs = cargos.get(idxHint % cargos.size());
            cargoId = cs.id();
            Location base = new Location(w, cs.x() + 0.5, NpcNavHelper.findWalkableY(w, cs.x(), cs.y(), cs.z(), 2), cs.z() + 0.5);
            spawn = computePerimeterSlot(w, base, idxHint, Math.max(1, guardsTarget), 2.8);
        } else if (!customPosts.isEmpty()) {
            CustomGuardPost cp = customPosts.get(idxHint % customPosts.size());
            spawn = computePerimeterSlot(w, new Location(w, cp.x(), cp.y(), cp.z(), cp.yaw(), 0f), idxHint, 2, 1.4);
        } else if (!opsPosts.isEmpty()) {
            PortGuardPost gp = opsPosts.get(idxHint % opsPosts.size());
            spawn = computePerimeterSlot(w, new Location(w, gp.x(), gp.y(), gp.z(), gp.yaw(), 0f), idxHint, 2, 1.4);
        } else {
            spawn = pickCleanPortSpawn(w, idxHint);
        }
        if (spawn == null) return;

        String id = "port_guard_" + idxHint;
        if (actors.containsKey(id)) return;

        NPC guard = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, "Port Guard");
        guard.data().setPersistent("temp_walker", true);
        guard.data().setPersistent("saving", false);
        guard.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
        guard.data().setPersistent(NPC.Metadata.NAMEPLATE_VISIBLE, false);
        guard.data().setPersistent(TAG_PORT_ACTOR, "guard");
        guard.setProtected(false);

        try {
            SkinTrait st = guard.getOrAddTrait(SkinTrait.class);
            st.setShouldUpdateSkins(false);
            st.setSkinPersistent("crimson_port_guard", CRIMSON_SKIN_SIG, CRIMSON_SKIN_VAL);
        } catch (Throwable ignored) {}
        try { guard.getOrAddTrait(LookClose.class).lookClose(false); } catch (Throwable ignored) {}

        ItemStack baton = new ItemStack(Material.IRON_SWORD);
        try {
            Equipment eq = guard.getOrAddTrait(Equipment.class);
            eq.set(Equipment.EquipmentSlot.HAND, baton);
        } catch (Throwable ignored) {}

        guard.spawn(spawn);
        if (guard.getEntity() instanceof LivingEntity le) {
            try { le.setCollidable(false); } catch (Throwable ignored) {}
            if (le.getEquipment() != null) le.getEquipment().setItemInMainHand(baton);
        }
        SkinProcessor.hardenSpawnedCitizensSkin(guard, "crimson_port_guard", CRIMSON_SKIN_VAL, CRIMSON_SKIN_SIG, null);

        PortActor actor = new PortActor(id, ActorRole.GUARD, idxHint, guard);
        actor.assignedCargoId = cargoId;
        actor.guardSlotIdx = idxHint;
        actor.coloredNameplate = "&#EF4444&lPort Guard";
        if (guard.getEntity() != null) mountNameplate(actor, guard.getEntity(), actor.coloredNameplate);
        actor.lastSafeLoc = spawn.clone();
        actor.hp = 45.0;
        actor.state = AiState.GUARD_WATCH;
        actor.stateEndsAtMs = now + 8000L;
        actors.put(id, actor);
    }

    private @Nullable Location pickCleanPortSpawn(World w, int idxHint) {
        if (!walkableNodes.isEmpty()) {
            for (int tries = 0; tries < 10; tries++) {
                Location n = walkableNodes.get((idxHint * 13 + ThreadLocalRandom.current().nextInt(walkableNodes.size())) % walkableNodes.size());
                if (w.equals(n.getWorld()) && NpcLearningBrain.isCleanOpenSpot(n) && !NpcLearningBrain.isTrappedInGeometry(n)) {
                    return n.clone();
                }
            }
        }
        Location c = resolvePortCenter(w);
        if (c == null) return null;
        double wy = NpcNavHelper.findWalkableY(w, c.getBlockX(), c.getBlockY(), c.getBlockZ(), 3);
        return new Location(w, c.getX(), wy, c.getZ());
    }

    // =========================================================================
    // Per-Actor State Machine (Explorers + Cargo Guards + Elevator Transit)
    // =========================================================================

    private void tickActor(World w, PortActor actor, long now) {
        if (actor.npc == null || !actor.npc.isSpawned() || actor.npc.getEntity() == null) {
            if (actor.role == ActorRole.GUARD && now >= actor.respawnAtMs) {
                respawnFallenGuard(w, actor, now);
            }
            return;
        }
        Entity ent = actor.npc.getEntity();
        ensureNameplateMounted(actor, ent);

        if (actor.state == AiState.RIDING_ELEVATOR) {
            // Driven smoothly at 20Hz by stepWaterElevator20Hz; check safety timeout only
            if (now >= actor.stateEndsAtMs && actor.exitStop != null) {
                Location exit = new Location(w, actor.exitStop.exitX(), actor.exitStop.exitY(), actor.exitStop.exitZ());
                completeElevatorTransit(w, actor, ent, exit, now);
            }
            return;
        }

        enforcePortConfinementAndLearning(w, actor, ent, now);

        if (actor.role == ActorRole.GUARD) {
            tickCargoGuard(w, actor, ent, now);
        } else {
            tickPortExplorer(w, actor, ent, now);
        }
    }

    private void respawnFallenGuard(World w, PortActor actor, long now) {
        Location spawn = resolveGuardHomeSlot(w, actor);
        if (spawn == null) spawn = pickCleanPortSpawn(w, actor.slotSeed);
        if (spawn == null) return;
        actor.hp = 45.0;
        actor.combatTargetId = null;
        actor.npc.spawn(spawn);
        if (actor.npc.getEntity() instanceof LivingEntity le) {
            try { le.setCollidable(false); } catch (Throwable ignored) {}
            if (le.getEquipment() != null) le.getEquipment().setItemInMainHand(new ItemStack(Material.IRON_SWORD));
            mountNameplate(actor, le, actor.coloredNameplate);
        }
        SkinProcessor.hardenSpawnedCitizensSkin(actor.npc, "crimson_port_guard", CRIMSON_SKIN_VAL, CRIMSON_SKIN_SIG, null);
        actor.state = AiState.GUARD_WATCH;
        actor.stateEndsAtMs = now + 7000L;
    }

    private void tickPortExplorer(World w, PortActor actor, Entity ent, long now) {
        switch (actor.state) {
            case IDLE -> {
                if (maybeStartExplorerChat(actor, ent, now)) return;
                if (now >= actor.stateEndsAtMs) chooseNextExplorerActivity(w, actor, ent.getLocation(), now);
            }
            case STARING -> {
                if (maybeStartExplorerChat(actor, ent, now)) return;
                if (actor.moveTarget != null && ent.getWorld().equals(actor.moveTarget.getWorld())) {
                    NpcNavHelper.lookAt(actor.npc, actor.moveTarget);
                }
                applyAntiStackingSeparation(actor, ent, 0.90);
                if (now >= actor.stateEndsAtMs) {
                    actor.moveTarget = null;
                    actor.state = AiState.IDLE;
                    actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(1400L, 3200L);
                }
            }
            case CHATTING -> {
                PortActor partner = actor.chatPartnerId != null ? actors.get(actor.chatPartnerId) : null;
                if (partner != null && partner.npc != null && partner.npc.isSpawned() && partner.npc.getEntity() != null) {
                    NpcNavHelper.lookAt(actor.npc, partner.npc.getEntity().getLocation().add(0, 1.4, 0));
                }
                applyAntiStackingSeparation(actor, ent, 0.95);
                if (now >= actor.stateEndsAtMs) {
                    actor.chatPartnerId = null;
                    actor.state = AiState.IDLE;
                    actor.stateEndsAtMs = now + 1500L;
                }
            }
            case ROAMING, AT_POI -> {
                tickPlannedWalk(w, actor, ent, (float) explorerSpeed, now, () -> {
                    if (actor.state == AiState.AT_POI && actor.claimedPoi != null) {
                        learningBrain.recordPoiOutcome(actor.claimedPoi.id(), true);
                        NpcNavHelper.lookAt(actor.npc, new Location(w, actor.claimedPoi.x(), actor.claimedPoi.y() + 1.0, actor.claimedPoi.z()));
                        swingNpcArm(actor.npc);
                        if (now >= actor.nextBubbleAtMs && ThreadLocalRandom.current().nextInt(100) < 75) {
                            actor.nextBubbleAtMs = now + 10_000L;
                            List<String> pool = actor.claimedPoi.floorIndex() > 0 ? LINES_EXPLORE_BLACKMARKET : LINES_EXPLORE_DOCK;
                            showBubble(ent, pickUniqueLine(actor, "poi", pool), 5800L);
                        }
                        releasePoi(actor);
                        actor.state = AiState.STARING;
                        actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(5500L, 10_000L);
                    } else {
                        actor.state = AiState.STARING;
                        actor.moveTarget = pickNearbyLookPoint(w, ent.getLocation());
                        actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(4500L, 8500L);
                    }
                });
            }
            case APPROACHING_ELEVATOR -> tickApproachElevator(w, actor, ent, (float) explorerSpeed, now);
            default -> actor.state = AiState.IDLE;
        }
    }

    private void chooseNextExplorerActivity(World w, PortActor actor, Location cur, long now) {
        releasePoi(actor);
        int curFloor = resolveFloorIndex(cur.getY());
        int roll = ThreadLocalRandom.current().nextInt(100);

        // Explore cross-floor destinations via core Water Elevator whenever multiple floors exist!
        if (floors.size() >= 2 && !waterElevators.isEmpty() && roll < 38) {
            List<FloorTier> otherFloors = new ArrayList<>();
            for (FloorTier ft : floors) {
                if (ft.index() != curFloor) otherFloors.add(ft);
            }
            if (!otherFloors.isEmpty()) {
                FloorTier targetFloor = otherFloors.get(ThreadLocalRandom.current().nextInt(otherFloors.size()));
                Location dest = pickNodeOnFloor(w, targetFloor.index());
                if (dest != null && tryBeginMultiFloorRoute(w, actor, cur, dest, null, AiState.ROAMING, now)) {
                    if (now >= actor.nextBubbleAtMs && ThreadLocalRandom.current().nextInt(100) < 40) {
                        actor.nextBubbleAtMs = now + 12_000L;
                        showBubble(actor.npc.getEntity(), "&#38BDF8Heading to Blackmarket Tier #" + (targetFloor.index() + 1) + "...", 4800L);
                    }
                    return;
                }
            }
        }

        // Visit a weighted POI (either same floor or cross-floor via Water Elevator)
        if (!pois.isEmpty() && roll < 68) {
            PortPoi chosen = pickWeightedPoi(w, pois);
            if (chosen != null && claimedPois.add(chosen.id())) {
                Location approach = computePoiApproach(w, chosen);
                if (approach != null) {
                    actor.claimedPoi = chosen;
                    if (tryBeginMultiFloorRoute(w, actor, cur, approach, null, AiState.AT_POI, now)) {
                        return;
                    }
                    releasePoi(actor);
                } else {
                    claimedPois.remove(chosen.id());
                }
            }
        }

        // Roam learned safe nodes or scanned walkable nodes on current tier
        Location learned = learningBrain.pickRandomVerifiedSafeLocation(w, cur, 4.0, 14.0);
        if (learned != null && isInsidePortBounds(learned)) {
            assignDirectPlannedRoute(actor, cur, learned, AiState.ROAMING, now, 14_000L);
            return;
        }
        Location localDest = pickNodeOnFloor(w, curFloor);
        if (localDest != null) {
            assignDirectPlannedRoute(actor, cur, localDest, AiState.ROAMING, now, 14_000L);
            return;
        }
        actor.state = AiState.STARING;
        actor.moveTarget = pickNearbyLookPoint(w, cur);
        actor.stateEndsAtMs = now + 6000L;
    }

    // =========================================================================
    // Main Port & Cargo Guard State Machine (Non-Stacking Patrols + Multi-Floor Pursuit)
    // =========================================================================

    private void tickCargoGuard(World w, PortActor actor, Entity ent, long now) {
        boolean jammed = operationsService.isAlarmsJammed();
        Location cur = ent.getLocation();

        // Check active threats: Port heist thief, hostile mob, or combat provocateur
        LivingEntity threat = detectThreatForGuard(w, actor, ent, jammed, now);
        if (threat != null) {
            if (actor.combatTargetId == null || !actor.combatTargetId.equals(threat.getUniqueId())) {
                actor.combatTargetId = threat.getUniqueId();
                actor.combatUntilMs = now + 12_000L;
                if (now >= actor.nextBubbleAtMs) {
                    actor.nextBubbleAtMs = now + 7500L;
                    showBubble(ent, pickUniqueLine(actor, "combat", LINES_GUARD_COMBAT), 3800L);
                }
            }
            actor.combatUntilMs = Math.max(actor.combatUntilMs, now + 4000L);
        }

        if (actor.combatTargetId != null && now < actor.combatUntilMs) {
            Entity rawTgt = Bukkit.getEntity(actor.combatTargetId);
            if (rawTgt instanceof LivingEntity target && target.isValid() && !target.isDead()
                    && target.getWorld().equals(w)) {
                Location home = resolveGuardHomeSlot(w, actor);
                Location tLoc = target.getLocation();
                if (home == null || home.distanceSquared(tLoc) <= 46.0 * 46.0) {
                    // If target is on another floor tier, route through the Water Elevator!
                    if (Math.abs(tLoc.getY() - cur.getY()) > 4.0 && !waterElevators.isEmpty()
                            && actor.state != AiState.APPROACHING_ELEVATOR) {
                        if (tryBeginMultiFloorRoute(w, actor, cur, tLoc, target.getUniqueId(), AiState.INTERCEPTING, now)) {
                            return;
                        }
                    }
                    if (actor.state == AiState.APPROACHING_ELEVATOR) {
                        tickApproachElevator(w, actor, ent, (float) guardChaseSpeed, now);
                        return;
                    }

                    actor.state = AiState.INTERCEPTING;
                    // Distinct radial flanking slot so multiple attacking guards NEVER stack in the same position!
                    List<PortActor> attackers = getGuardsAttackingTarget(target.getUniqueId());
                    int slotIdx = Math.max(0, attackers.indexOf(actor));
                    Location flankSlot = computeFlankSlot(w, tLoc, cur, slotIdx, Math.max(1, attackers.size()), 1.65);

                    NpcNavHelper.navigateSegmented(actor.npc, flankSlot, (float) guardChaseSpeed);
                    NpcNavHelper.lookAt(actor.npc, tLoc.clone().add(0, 1.45, 0));
                    applyAntiStackingSeparation(actor, ent, 1.05);

                    double distSq = cur.distanceSquared(tLoc);
                    if (distSq <= 3.0 * 3.0 && now >= actor.nextActionAtMs) {
                        actor.nextActionAtMs = now + 1350L;
                        swingNpcArm(actor.npc);
                        target.damage(4.0, ent);
                        w.playSound(tLoc, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.75f, 0.9f);
                    }
                    return;
                }
            }
            actor.combatTargetId = null;
        }

        if (actor.state == AiState.APPROACHING_ELEVATOR) {
            tickApproachElevator(w, actor, ent, (float) guardPatrolSpeed, now);
            return;
        }

        if (actor.state == AiState.GUARD_PATROL) {
            tickPlannedWalk(w, actor, ent, (float) guardPatrolSpeed, now, () -> {
                actor.state = AiState.GUARD_WATCH;
                actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(7000L, 14_000L);
            });
            return;
        }

        // GUARD_WATCH: stand in staggered non-stacking perimeter slot around assigned cargo or patrol next stash/tier
        Location watchSlot = resolveGuardHomeSlot(w, actor);
        if (watchSlot != null && cur.distanceSquared(watchSlot) > 2.2 * 2.2) {
            assignDirectPlannedRoute(actor, cur, watchSlot, AiState.GUARD_PATROL, now, 12_000L);
            return;
        }
        applyAntiStackingSeparation(actor, ent, 1.05);
        if (now >= actor.stateEndsAtMs) {
            int roll = ThreadLocalRandom.current().nextInt(100);
            if (roll < 55) {
                // Rotate to patrol next Cargo Stash or Blackmarket overlook!
                Location nextPatrol = pickGuardPatrolPoint(w, actor, cur);
                if (nextPatrol != null) {
                    if (Math.abs(nextPatrol.getY() - cur.getY()) > 3.5
                            && tryBeginMultiFloorRoute(w, actor, cur, nextPatrol, null, AiState.GUARD_PATROL, now)) {
                        return;
                    }
                    assignDirectPlannedRoute(actor, cur, nextPatrol, AiState.GUARD_PATROL, now, 14_000L);
                    return;
                }
            }
            actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(6000L, 11_000L);
            float scanYaw = cur.getYaw() + (float) ((ThreadLocalRandom.current().nextDouble() - 0.5) * 90.0);
            ent.setRotation(scanYaw, 0f);
            if (now >= actor.nextBubbleAtMs && ThreadLocalRandom.current().nextInt(100) < 42) {
                actor.nextBubbleAtMs = now + 13_000L;
                showBubble(ent, pickUniqueLine(actor, "guard_patrol", LINES_GUARD_PATROL), 5400L);
            }
        }
    }

    private @Nullable LivingEntity detectThreatForGuard(World w, PortActor guard, Entity guardEnt, boolean jammed, long now) {
        Location gLoc = guardEnt.getLocation();
        double playerRange = jammed ? 5.5 : 16.0;
        double playerRangeSq = playerRange * playerRange;

        for (Player p : w.getPlayers()) {
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) continue;
            if (p.hasPermission("dragoncote.admin") || p.hasPermission("dcessentials.admin")) continue;
            if (!operationsService.isPlayerInActivePortHeist(p.getUniqueId())) continue;
            double effSq = p.isSneaking() ? playerRangeSq * 0.45 : playerRangeSq;
            if (gLoc.distanceSquared(p.getLocation()) <= effSq && guardEnt instanceof LivingEntity le && le.hasLineOfSight(p)) {
                return p;
            }
        }
        // Defend Port against hostile vanilla/custom monsters near docks/cargo
        for (Entity near : w.getNearbyEntities(gLoc, 10.0, 4.0, 10.0)) {
            if (near instanceof Monster m && m.isValid() && !m.isDead() && !CitizensAPI.getNPCRegistry().isNPC(m)) {
                return m;
            }
        }
        return null;
    }

    private List<PortActor> getGuardsAttackingTarget(UUID targetId) {
        List<PortActor> list = new ArrayList<>();
        for (PortActor a : actors.values()) {
            if (a.role == ActorRole.GUARD && targetId.equals(a.combatTargetId)) list.add(a);
        }
        list.sort(Comparator.comparing(a -> a.id));
        return list;
    }

    private @Nullable Location resolveGuardHomeSlot(World w, PortActor actor) {
        List<PortCargoStash> cargos = new ArrayList<>(operationsService.getPortCargos().values());
        if (!cargos.isEmpty()) {
            PortCargoStash chosen = null;
            if (actor.assignedCargoId != null) chosen = operationsService.getPortCargos().get(actor.assignedCargoId);
            if (chosen == null) chosen = cargos.get(actor.slotSeed % cargos.size());
            Location base = new Location(w, chosen.x() + 0.5,
                    NpcNavHelper.findWalkableY(w, chosen.x(), chosen.y(), chosen.z(), 3), chosen.z() + 0.5);
            return computePerimeterSlot(w, base, actor.guardSlotIdx, Math.max(1, guardsTarget), 2.8);
        }
        List<CustomGuardPost> custom = new ArrayList<>(customGuardPosts.values());
        if (!custom.isEmpty()) {
            CustomGuardPost cp = custom.get(actor.slotSeed % custom.size());
            return computePerimeterSlot(w, new Location(w, cp.x(), cp.y(), cp.z(), cp.yaw(), 0f),
                    actor.guardSlotIdx, Math.max(1, guardsTarget), Math.min(2.2, cp.patrolRadius()));
        }
        List<PortGuardPost> opsPosts = new ArrayList<>(operationsService.getPortGuards().values());
        if (!opsPosts.isEmpty()) {
            PortGuardPost gp = opsPosts.get(actor.slotSeed % opsPosts.size());
            return computePerimeterSlot(w, new Location(w, gp.x(), gp.y(), gp.z(), gp.yaw(), 0f),
                    actor.guardSlotIdx, Math.max(1, guardsTarget), 1.6);
        }
        return null;
    }

    private @Nullable Location pickGuardPatrolPoint(World w, PortActor actor, Location cur) {
        List<Location> candidates = new ArrayList<>();
        for (PortCargoStash cs : operationsService.getPortCargos().values()) {
            if (!w.getName().equalsIgnoreCase(cs.world())) continue;
            double wy = NpcNavHelper.findWalkableY(w, cs.x(), cs.y(), cs.z(), 3);
            candidates.add(computePerimeterSlot(w, new Location(w, cs.x() + 0.5, wy, cs.z() + 0.5),
                    actor.guardSlotIdx, Math.max(1, guardsTarget), 3.0));
        }
        for (CustomGuardPost gp : customGuardPosts.values()) {
            candidates.add(computePerimeterSlot(w, new Location(w, gp.x(), gp.y(), gp.z()),
                    actor.guardSlotIdx, Math.max(1, guardsTarget), 2.2));
        }
        if (!walkableNodes.isEmpty()) {
            for (int i = 0; i < 4; i++) {
                Location n = walkableNodes.get(ThreadLocalRandom.current().nextInt(walkableNodes.size()));
                if (w.equals(n.getWorld()) && NpcLearningBrain.isCleanOpenSpot(n)) candidates.add(n.clone());
            }
        }
        if (candidates.isEmpty()) return null;
        return candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortGuardDamaged(EntityDamageByEntityEvent event) {
        if (!CitizensAPI.getNPCRegistry().isNPC(event.getEntity())) return;
        NPC npc = CitizensAPI.getNPCRegistry().getNPC(event.getEntity());
        if (!npc.data().has(TAG_PORT_ACTOR) || !"guard".equals(npc.data().get(TAG_PORT_ACTOR))) return;

        PortActor guard = null;
        for (PortActor a : actors.values()) {
            if (a.npc != null && a.npc.getId() == npc.getId()) { guard = a; break; }
        }
        if (guard == null) return;

        event.setDamage(0.0);
        guard.hp -= Math.max(4.0, event.getFinalDamage() + 6.0);
        if (event.getDamager() instanceof LivingEntity attacker && !(attacker instanceof Player p
                && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR))) {
            guard.combatTargetId = attacker.getUniqueId();
            guard.combatUntilMs = System.currentTimeMillis() + 14_000L;
            // Nearby Port Guards rally around the same attacker on non-stacking flank slots!
            Location hitLoc = event.getEntity().getLocation();
            for (PortActor peer : actors.values()) {
                if (peer.role == ActorRole.GUARD && peer != guard && peer.npc != null && peer.npc.isSpawned()
                        && peer.npc.getEntity() != null && peer.npc.getEntity().getWorld().equals(hitLoc.getWorld())
                        && peer.npc.getEntity().getLocation().distanceSquared(hitLoc) <= 22.0 * 22.0
                        && peer.combatTargetId == null) {
                    peer.combatTargetId = attacker.getUniqueId();
                    peer.combatUntilMs = System.currentTimeMillis() + 12_000L;
                }
            }
        }
        event.getEntity().getWorld().spawnParticle(Particle.CRIT, event.getEntity().getLocation().add(0, 1.2, 0), 8, 0.25, 0.3, 0.25, 0.05);

        if (guard.hp <= 0.0) {
            event.getEntity().getWorld().playSound(event.getEntity().getLocation(), Sound.ENTITY_IRON_GOLEM_HURT, 0.9f, 0.78f);
            if (event.getDamager() instanceof Player killer) {
                DCMessage.sendGeneral(killer, "Port Guard neutralized! Bay perimeter clear for &#FFFFFF45s&#0CBF93.");
                operationsService.recordSentinelKilled(killer);
            }
            if (guard.nameplateDisplay != null && guard.nameplateDisplay.isValid()) guard.nameplateDisplay.remove();
            guard.nameplateDisplay = null;
            try { npc.despawn(); } catch (Throwable ignored) {}
            guard.combatTargetId = null;
            guard.hp = 45.0;
            guard.respawnAtMs = System.currentTimeMillis() + 45_000L;
        }
    }

    // =========================================================================
    // Multi-Floor Routing & Smooth 20Hz Water Elevator Transit
    // =========================================================================

    private boolean tryBeginMultiFloorRoute(World w, PortActor actor, Location from, Location finalDest,
                                            @Nullable UUID pursuitTarget, AiState onArrivalState, long now) {
        if (Math.abs(from.getY() - finalDest.getY()) <= 3.2) {
            assignDirectPlannedRoute(actor, from, finalDest, onArrivalState, now, 16_000L);
            return true;
        }
        if (waterElevators.isEmpty()) return false;

        boolean goingUp = finalDest.getY() > from.getY();
        WaterElevatorShaft bestShaft = null;
        ElevatorStop bestEntry = null;
        ElevatorStop bestExit = null;
        double bestCost = Double.MAX_VALUE;

        for (WaterElevatorShaft shaft : waterElevators) {
            ElevatorStop entry = findClosestStop(shaft, from.getY(), 3.8);
            ElevatorStop exit = findClosestStop(shaft, finalDest.getY(), 3.8);
            if (entry == null || exit == null || entry.floorY() == exit.floorY()) continue;

            double walkToShaft = Math.hypot(entry.entryX() - from.getX(), entry.entryZ() - from.getZ());
            double walkFromExit = Math.hypot(finalDest.getX() - exit.exitX(), finalDest.getZ() - exit.exitZ());
            double dirBonus = (goingUp && shaft.upPreferred()) || (!goingUp && shaft.downPreferred()) ? 0.0 : 8.0;
            double cost = walkToShaft + walkFromExit + dirBonus;
            if (cost < bestCost) {
                bestCost = cost;
                bestShaft = shaft;
                bestEntry = entry;
                bestExit = exit;
            }
        }
        if (bestShaft == null || bestEntry == null || bestExit == null) return false;

        Location entryLoc = new Location(w, bestEntry.entryX(), bestEntry.entryY(), bestEntry.entryZ());
        actor.activeShaft = bestShaft;
        actor.entryStop = bestEntry;
        actor.exitStop = bestExit;
        actor.postElevatorDest = finalDest.clone();
        actor.postElevatorPursuitTarget = pursuitTarget;
        actor.postElevatorState = onArrivalState;
        actor.elevatorTicks = 0;

        assignDirectPlannedRoute(actor, from, entryLoc, AiState.APPROACHING_ELEVATOR, now, 22_000L);
        return true;
    }

    private @Nullable ElevatorStop findClosestStop(WaterElevatorShaft shaft, double targetY, double maxDy) {
        ElevatorStop best = null;
        double bestDy = maxDy;
        for (ElevatorStop st : shaft.stops()) {
            double dy = Math.abs(st.entryY() - targetY);
            if (dy <= bestDy) { bestDy = dy; best = st; }
        }
        return best;
    }

    private void tickApproachElevator(World w, PortActor actor, Entity ent, float speed, long now) {
        if (actor.entryStop == null || actor.exitStop == null || actor.activeShaft == null) {
            actor.state = AiState.IDLE;
            return;
        }
        Location entryLoc = new Location(w, actor.entryStop.entryX(), actor.entryStop.entryY(), actor.entryStop.entryZ());
        double dSq = ent.getLocation().getWorld().equals(entryLoc.getWorld())
                ? ent.getLocation().distanceSquared(entryLoc) : 999.0;
        if (dSq <= 2.3 * 2.3) {
            actor.npc.getNavigator().cancelNavigation();
            actor.pathQueue.clear();
            actor.activeNavTarget = null;
            setNpcGravity(ent, false);
            ent.setVelocity(new Vector(0, 0, 0));
            Location board = new Location(w, actor.activeShaft.centerX(),
                    Math.max(actor.activeShaft.minY(), actor.entryStop.floorY() + 0.1), actor.activeShaft.centerZ());
            safeTeleportNpc(actor, board);
            actor.elevatorTicks = 0;
            actor.state = AiState.RIDING_ELEVATOR;
            actor.stateEndsAtMs = now + 16_000L;
            return;
        }
        tickPlannedWalk(w, actor, ent, speed, now, () -> {
            // Timed out before reaching shaft: abort cleanly without floating
            actor.activeShaft = null;
            actor.entryStop = null;
            actor.exitStop = null;
            actor.postElevatorDest = null;
            actor.state = AiState.IDLE;
        });
    }

    private void stepWaterElevator20Hz(World w, PortActor actor, long now) {
        if (actor.npc == null || !actor.npc.isSpawned() || actor.npc.getEntity() == null
                || actor.activeShaft == null || actor.exitStop == null) {
            actor.activeShaft = null;
            actor.state = AiState.IDLE;
            return;
        }
        Entity ent = actor.npc.getEntity();
        if (ent instanceof LivingEntity le) {
            try { le.setRemainingAir(le.getMaximumAir()); } catch (Throwable ignored) {}
        }

        double curY = ent.getLocation().getY();
        double targetY = actor.exitStop.floorY();
        double diff = targetY - curY;

        if (Math.abs(diff) <= 0.25) {
            Location exit = new Location(w, actor.exitStop.exitX(), actor.exitStop.exitY(), actor.exitStop.exitZ());
            completeElevatorTransit(w, actor, ent, exit, now);
            return;
        }

        double step = 0.16; // Smooth 3.2 b/s elevator glide across Soul Sand / Magma / Water cores
        double nextY = Math.abs(diff) <= step ? targetY : curY + Math.signum(diff) * step;
        Location shaftStep = new Location(w, actor.activeShaft.centerX(), nextY, actor.activeShaft.centerZ(),
                ent.getLocation().getYaw(), diff > 0 ? -18f : 18f);
        ent.setVelocity(new Vector(0, 0, 0));
        safeTeleportNpc(actor, shaftStep);
        if ((actor.elevatorTicks++ % 6) == 0) {
            swingNpcArm(actor.npc);
            w.spawnParticle(Particle.BUBBLE_POP, shaftStep.clone().add(0, 0.8, 0), 2, 0.18, 0.2, 0.18, 0.01);
        }
    }

    private void completeElevatorTransit(World w, PortActor actor, Entity ent, Location exitLanding, long now) {
        setNpcGravity(ent, true);
        ent.setVelocity(new Vector(0, 0, 0));
        safeTeleportNpc(actor, exitLanding);
        learningBrain.recordSafeTraversal(exitLanding);
        actor.lastSafeLoc = exitLanding.clone();

        Location resumeDest = actor.postElevatorDest;
        AiState resumeState = actor.postElevatorState;
        actor.activeShaft = null;
        actor.entryStop = null;
        actor.exitStop = null;
        actor.postElevatorDest = null;

        if (actor.postElevatorPursuitTarget != null) {
            actor.combatTargetId = actor.postElevatorPursuitTarget;
            actor.postElevatorPursuitTarget = null;
            actor.state = AiState.INTERCEPTING;
            return;
        }
        if (resumeDest != null && w.equals(resumeDest.getWorld())) {
            assignDirectPlannedRoute(actor, exitLanding, resumeDest, resumeState, now, 16_000L);
        } else {
            actor.state = AiState.IDLE;
            actor.stateEndsAtMs = now + 1200L;
        }
    }

    // =========================================================================
    // Navigation, LearningBrain Confinement & Anti-Stacking Separation
    // =========================================================================

    private void assignDirectPlannedRoute(PortActor actor, Location from, Location goal, AiState state, long now, long timeoutMs) {
        actor.pathQueue.clear();
        actor.finalDestination = goal.clone();
        actor.activeNavTarget = null;
        actor.stallStrikes = 0;
        actor.state = state;
        actor.stateEndsAtMs = now + timeoutMs;

        List<Location> route = learningBrain.computeSafestPath(from, goal);
        if (route.isEmpty()) {
            actor.moveTarget = goal.clone();
            return;
        }
        actor.moveTarget = route.get(0);
        for (int i = 1; i < route.size(); i++) {
            actor.pathQueue.addLast(route.get(i));
        }
    }

    private void tickPlannedWalk(World w, PortActor actor, Entity ent, float speed, long now, Runnable onArrival) {
        if (actor.moveTarget == null || !ent.getWorld().equals(actor.moveTarget.getWorld())) {
            actor.activeNavTarget = null;
            actor.state = AiState.IDLE;
            actor.stateEndsAtMs = now + 1200L;
            return;
        }
        Location cur = ent.getLocation();
        if (cur.distanceSquared(actor.moveTarget) <= 2.25) {
            recordNodeAndEdgeSuccess(actor, cur);
            if (!actor.pathQueue.isEmpty()) {
                actor.moveTarget = actor.pathQueue.pollFirst();
                actor.activeNavTarget = null;
                actor.stateEndsAtMs = now + 14_000L;
                return;
            }
            actor.npc.getNavigator().cancelNavigation();
            actor.activeNavTarget = null;
            onArrival.run();
            return;
        }
        if (now >= actor.stateEndsAtMs) {
            learningBrain.recordHazard(cur, HazardType.STUCK_GEOMETRY, 1.5);
            recordEdgeFailure(actor);
            if (actor.claimedPoi != null) learningBrain.recordPoiOutcome(actor.claimedPoi.id(), false);
            releasePoi(actor);
            actor.npc.getNavigator().cancelNavigation();
            actor.pathQueue.clear();
            actor.moveTarget = null;
            actor.finalDestination = null;
            actor.activeNavTarget = null;
            actor.state = AiState.IDLE;
            actor.stateEndsAtMs = now + 1400L;
            return;
        }

        boolean needNav = !actor.npc.getNavigator().isNavigating()
                || actor.activeNavTarget == null
                || !actor.activeNavTarget.getWorld().equals(actor.moveTarget.getWorld())
                || actor.activeNavTarget.distanceSquared(actor.moveTarget) > 0.25;
        if (needNav) {
            actor.activeNavTarget = actor.moveTarget.clone();
            NpcNavHelper.navigateSegmented(actor.npc, actor.moveTarget, speed);
        }
        if (now - actor.lastBriskCheckMs >= 1000L) {
            if (actor.lastBriskLoc != null && cur.getWorld().equals(actor.lastBriskLoc.getWorld())
                    && cur.distanceSquared(actor.moveTarget) > 2.2 * 2.2
                    && cur.distanceSquared(actor.lastBriskLoc) < 0.09) {
                safeStepBriskToward(actor, actor.moveTarget, speed >= 1.2f ? 0.46 : 0.36);
                actor.activeNavTarget = null;
            }
            actor.lastBriskCheckMs = now;
            actor.lastBriskLoc = cur.clone();
        }
        applyAntiStackingSeparation(actor, ent, actor.role == ActorRole.GUARD ? 1.02 : 0.90);
    }

    private void enforcePortConfinementAndLearning(World w, PortActor actor, Entity ent, long now) {
        Location cur = ent.getLocation();
        Material feetMat = cur.getBlock().getType();
        boolean inAmbientDeepWater = (feetMat == Material.WATER || feetMat == Material.BUBBLE_COLUMN) && !isNearWaterElevator(cur);

        if (!isInsidePortBounds(cur) || cur.getY() < (w.getMinHeight() + 4) || inAmbientDeepWater) {
            learningBrain.recordHazard(cur, inAmbientDeepWater ? HazardType.VOID_OR_DROP : HazardType.BOUNDARY_BREACH, 3.0);
            recordEdgeFailure(actor);
            recallToSafeBreadcrumb(w, actor, now);
            return;
        }
        if (NpcLearningBrain.isTrappedInGeometry(cur)) {
            learningBrain.recordHazard(cur, HazardType.TREE_OR_CLIP, 2.2);
            stepOutOfWall(w, ent, cur);
            return;
        }

        boolean walking = actor.state == AiState.ROAMING || actor.state == AiState.AT_POI
                || actor.state == AiState.GUARD_PATROL || actor.state == AiState.APPROACHING_ELEVATOR;
        if (walking && actor.moveTarget != null && cur.distanceSquared(actor.moveTarget) > 2.6 * 2.6) {
            if (actor.progressCheckLoc == null || actor.progressCheckAtMs == 0L) {
                actor.progressCheckLoc = cur.clone();
                actor.progressCheckAtMs = now;
            } else if (now - actor.progressCheckAtMs >= 3600L) {
                if (actor.progressCheckLoc.distanceSquared(cur) < 0.25 * 0.25) {
                    learningBrain.recordHazard(cur, HazardType.STUCK_GEOMETRY, 1.8);
                    recordEdgeFailure(actor);
                    if (actor.claimedPoi != null) learningBrain.recordPoiOutcome(actor.claimedPoi.id(), false);
                    releasePoi(actor);
                    actor.npc.getNavigator().cancelNavigation();
                    actor.pathQueue.clear();
                    actor.moveTarget = null;
                    actor.activeNavTarget = null;
                    actor.state = AiState.IDLE;
                    actor.stateEndsAtMs = now + 1200L;
                } else if (NpcLearningBrain.isCleanOpenSpot(cur)) {
                    actor.lastSafeLoc = cur.clone();
                    recordNodeAndEdgeSuccess(actor, cur);
                }
                actor.progressCheckLoc = cur.clone();
                actor.progressCheckAtMs = now;
            }
        } else {
            actor.progressCheckLoc = null;
            actor.progressCheckAtMs = 0L;
            if (NpcLearningBrain.isCleanOpenSpot(cur) && learningBrain.getLocalHazardScore(cur, 1.5) < 2.0) {
                actor.lastSafeLoc = cur.clone();
            }
        }
    }

    private boolean isNearWaterElevator(Location loc) {
        for (WaterElevatorShaft shaft : waterElevators) {
            double dSq = Math.pow(shaft.centerX() - loc.getX(), 2) + Math.pow(shaft.centerZ() - loc.getZ(), 2);
            if (dSq <= 4.5 && loc.getY() >= shaft.minY() - 1 && loc.getY() <= shaft.maxY() + 2) return true;
        }
        return false;
    }

    private void stepOutOfWall(World w, Entity ent, Location cur) {
        int[][] offsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        for (int[] off : offsets) {
            Location cand = new Location(w, cur.getBlockX() + off[0] + 0.5, cur.getY(), cur.getBlockZ() + off[1] + 0.5);
            cand.setY(NpcNavHelper.findWalkableY(w, cand.getBlockX(), cur.getBlockY(), cand.getBlockZ(), 2));
            if (isInsidePortBounds(cand) && NpcLearningBrain.isCleanOpenSpot(cand) && !NpcLearningBrain.isTrappedInGeometry(cand)) {
                ent.setVelocity(cand.toVector().subtract(cur.toVector()).setY(0.08).normalize().multiply(0.30));
                return;
            }
        }
    }

    private void recallToSafeBreadcrumb(World w, PortActor actor, long now) {
        Location safe = actor.lastSafeLoc;
        if (safe == null || !isInsidePortBounds(safe) || NpcLearningBrain.isTrappedInGeometry(safe)) {
            safe = pickCleanPortSpawn(w, actor.slotSeed);
        }
        releasePoi(actor);
        actor.activeShaft = null;
        actor.moveTarget = null;
        actor.finalDestination = null;
        actor.activeNavTarget = null;
        if (actor.npc != null && safe != null) {
            try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
            setNpcGravity(actor.npc.getEntity(), true);
            safeTeleportNpc(actor, safe);
            actor.lastSafeLoc = safe.clone();
        }
        actor.state = AiState.IDLE;
        actor.stateEndsAtMs = now + 900L;
    }

    private void applyAntiStackingSeparation(PortActor self, Entity ent, double minSep) {
        Location cur = ent.getLocation();
        double pushX = 0.0, pushZ = 0.0;
        double minSepSq = minSep * minSep;
        for (PortActor other : actors.values()) {
            if (other == self || other.npc == null || !other.npc.isSpawned() || other.npc.getEntity() == null) continue;
            if (other.state == AiState.RIDING_ELEVATOR) continue;
            Entity oEnt = other.npc.getEntity();
            if (!oEnt.getWorld().equals(cur.getWorld())) continue;
            double dx = cur.getX() - oEnt.getX();
            double dz = cur.getZ() - oEnt.getZ();
            double dy = Math.abs(cur.getY() - oEnt.getY());
            double dSq = dx * dx + dz * dz;
            if (dy < 1.6 && dSq < minSepSq) {
                if (dSq < 0.0004) {
                    double angle = (self.id.hashCode() & 0xFF) * (Math.PI * 2.0 / 256.0);
                    pushX += Math.cos(angle) * 0.14;
                    pushZ += Math.sin(angle) * 0.14;
                } else {
                    double d = Math.sqrt(dSq);
                    double str = (minSep - d) * 0.21;
                    pushX += (dx / d) * str;
                    pushZ += (dz / d) * str;
                }
            }
        }
        if (Math.abs(pushX) > 0.004 || Math.abs(pushZ) > 0.004) {
            Vector vel = ent.getVelocity();
            ent.setVelocity(new Vector(
                    Math.max(-0.24, Math.min(0.24, vel.getX() + pushX)),
                    vel.getY(),
                    Math.max(-0.24, Math.min(0.24, vel.getZ() + pushZ))));
        }
    }

    private Location computeFlankSlot(World w, Location center, @Nullable Location attackerCur,
                                    int slotIdx, int totalAttackers, double radius) {
        double baseAngle = 0.0;
        if (attackerCur != null && attackerCur.getWorld().equals(center.getWorld())) {
            baseAngle = Math.atan2(attackerCur.getZ() - center.getZ(), attackerCur.getX() - center.getX());
        }
        int n = Math.max(1, totalAttackers);
        double spread = Math.min(Math.PI * 1.4, n * 0.85);
        double offset = n == 1 ? 0.0 : (-spread * 0.5 + (spread * slotIdx / (n - 1.0)));
        double angle = baseAngle + offset;
        double sx = center.getX() + Math.cos(angle) * radius;
        double sz = center.getZ() + Math.sin(angle) * radius;
        double sy = NpcNavHelper.findWalkableY(w, (int) Math.floor(sx), (int) Math.round(center.getY()), (int) Math.floor(sz), 2);
        Location cand = new Location(w, sx, sy, sz);
        if (NpcLearningBrain.isCleanOpenSpot(cand) && !NpcLearningBrain.isTrappedInGeometry(cand)) return cand;
        return center.clone();
    }

    private Location computePerimeterSlot(World w, Location center, int slotIdx, int total, double radius) {
        int n = Math.max(1, total);
        double baseAngle = (slotIdx * (Math.PI * 2.0)) / n;
        for (int attempt = 0; attempt < 6; attempt++) {
            double ang = baseAngle + attempt * 0.52;
            double sx = center.getX() + Math.cos(ang) * radius;
            double sz = center.getZ() + Math.sin(ang) * radius;
            int bx = (int) Math.floor(sx), bz = (int) Math.floor(sz);
            double sy = NpcNavHelper.findWalkableY(w, bx, (int) Math.round(center.getY()), bz, 2);
            Location cand = new Location(w, sx, sy, sz);
            if (NpcLearningBrain.isCleanOpenSpot(cand) && !NpcLearningBrain.isTrappedInGeometry(cand)) return cand;
        }
        return center.clone();
    }

    // =========================================================================
    // Helper Utilities (Social Chat, POIs, Bubbles, Citizens Helpers)
    // =========================================================================

    private boolean maybeStartExplorerChat(PortActor actor, Entity ent, long now) {
        if ((actor.state != AiState.IDLE && actor.state != AiState.STARING) || now < actor.nextSocialAtMs) return false;
        if (ThreadLocalRandom.current().nextInt(100) >= 20) return false;
        Location cur = ent.getLocation();
        for (PortActor other : actors.values()) {
            if (other == actor || other.role != ActorRole.EXPLORER || other.npc == null || !other.npc.isSpawned()
                    || other.npc.getEntity() == null) continue;
            if (other.state != AiState.IDLE && other.state != AiState.STARING) continue;
            if (now < other.nextSocialAtMs) continue;
            Entity oEnt = other.npc.getEntity();
            if (!oEnt.getWorld().equals(cur.getWorld()) || oEnt.getLocation().distanceSquared(cur) > 3.8 * 3.8) continue;

            actor.npc.getNavigator().cancelNavigation();
            other.npc.getNavigator().cancelNavigation();
            actor.chatPartnerId = other.id;
            other.chatPartnerId = actor.id;
            actor.state = AiState.CHATTING;
            other.state = AiState.CHATTING;
            long dur = ThreadLocalRandom.current().nextLong(6000L, 8500L);
            actor.stateEndsAtMs = now + dur;
            other.stateEndsAtMs = now + dur;
            actor.nextSocialAtMs = now + 22_000L;
            other.nextSocialAtMs = now + 22_000L;
            NpcNavHelper.lookAt(actor.npc, oEnt.getLocation().add(0, 1.4, 0));
            NpcNavHelper.lookAt(other.npc, cur.clone().add(0, 1.4, 0));
            showBubble(ent, pickUniqueLine(actor, "chat", LINES_EXPLORER_CHAT), 5600L);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (other.npc != null && other.npc.isSpawned() && other.npc.getEntity() != null && other.state == AiState.CHATTING) {
                    showBubble(other.npc.getEntity(), pickUniqueLine(other, "chat", LINES_EXPLORER_CHAT), 5600L);
                }
            }, 44L);
            return true;
        }
        return false;
    }

    private @Nullable Location pickNodeOnFloor(World w, int floorIdx) {
        List<Location> matches = new ArrayList<>();
        for (Location l : walkableNodes) {
            if (w.equals(l.getWorld()) && resolveFloorIndex(l.getY()) == floorIdx && learningBrain.getLocalHazardScore(l, 2.0) < 2.2) {
                matches.add(l);
            }
        }
        if (matches.isEmpty()) return null;
        return matches.get(ThreadLocalRandom.current().nextInt(matches.size())).clone();
    }

    private @Nullable PortPoi pickWeightedPoi(World w, List<PortPoi> pool) {
        if (pool.isEmpty()) return null;
        double total = 0.0;
        double[] weights = new double[pool.size()];
        for (int i = 0; i < pool.size(); i++) {
            PortPoi p = pool.get(i);
            double wt = claimedPois.contains(p.id()) ? 0.0
                    : learningBrain.getPoiWeight(p.id(), new Location(w, p.x(), p.y(), p.z()));
            weights[i] = wt;
            total += wt;
        }
        if (total <= 0.0) return null;
        double r = ThreadLocalRandom.current().nextDouble(total);
        for (int i = 0; i < pool.size(); i++) {
            if ((r -= weights[i]) <= 0.0) return pool.get(i);
        }
        return pool.get(pool.size() - 1);
    }

    private @Nullable Location computePoiApproach(World w, PortPoi p) {
        int[][] offs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : offs) {
            int bx = (int) Math.floor(p.x()) + d[0];
            int bz = (int) Math.floor(p.z()) + d[1];
            double wy = NpcNavHelper.findWalkableY(w, bx, (int) Math.round(p.y()), bz, 2);
            Location cand = new Location(w, bx + 0.5, wy, bz + 0.5);
            if (NpcLearningBrain.isCleanOpenSpot(cand) && !NpcLearningBrain.isTrappedInGeometry(cand)) return cand;
        }
        return null;
    }

    private void releasePoi(PortActor actor) {
        if (actor.claimedPoi != null) {
            claimedPois.remove(actor.claimedPoi.id());
            actor.claimedPoi = null;
        }
    }

    private Location pickNearbyLookPoint(World w, Location cur) {
        double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        return new Location(w, cur.getX() + Math.cos(a) * 5.0, cur.getY() + 1.4, cur.getZ() + Math.sin(a) * 5.0);
    }

    private void recordNodeAndEdgeSuccess(PortActor actor, Location loc) {
        String newNodeId = learningBrain.recordSafeTraversal(loc);
        if (newNodeId != null) {
            if (actor.lastNodeId != null && !actor.lastNodeId.equals(newNodeId)) {
                learningBrain.recordEdgeTransition(actor.lastNodeId, newNodeId, true);
            }
            actor.lastNodeId = newNodeId;
        }
        if (NpcLearningBrain.isCleanOpenSpot(loc)) actor.lastSafeLoc = loc.clone();
    }

    private void recordEdgeFailure(PortActor actor) {
        if (actor.lastNodeId != null && actor.moveTarget != null) {
            String tgtId = learningBrain.nearestSafeNodeId(actor.moveTarget, 6.0);
            if (tgtId != null) learningBrain.recordEdgeTransition(actor.lastNodeId, tgtId, false);
        }
    }

    private static boolean isOpenWalkableBlock(World w, int x, int y, int z) {
        Block floor = w.getBlockAt(x, y, z);
        if (!floor.getType().isSolid() || floor.getType() == Material.BARRIER || floor.getType() == Material.SOUL_SAND) return false;
        Block feet = w.getBlockAt(x, y + 1, z);
        Block head = w.getBlockAt(x, y + 2, z);
        return !feet.getType().isSolid() && !head.getType().isSolid()
                && feet.getType() != Material.WATER && feet.getType() != Material.BUBBLE_COLUMN && feet.getType() != Material.LAVA;
    }

    private static double computeSurfaceY(World w, int x, int floorY, int z) {
        Material m = w.getBlockAt(x, floorY - 1, z).getType();
        if (m.name().endsWith("_SLAB") || m.name().contains("STAIRS")) return floorY - 0.35;
        return floorY;
    }

    private static long packXZ(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xFFFFFFFFL);
    }

    private String pickUniqueLine(PortActor actor, String bucket, List<String> pool) {
        if (pool.isEmpty()) return "";
        int idx = actor.circularLineIdx.getOrDefault(bucket, ThreadLocalRandom.current().nextInt(pool.size()));
        String line = pool.get(idx % pool.size());
        actor.circularLineIdx.put(bucket, (idx + 1) % pool.size());
        return line;
    }

    private void swingNpcArm(NPC npc) {
        if (npc == null || !npc.isSpawned() || npc.getEntity() == null) return;
        if (npc.getEntity() instanceof Player p) {
            try { p.swingMainHand(); } catch (Throwable ignored) {}
        }
    }

    private void safeTeleportNpc(PortActor actor, Location dest) {
        if (actor.npc == null || dest == null || dest.getWorld() == null) return;
        Entity ent = actor.npc.getEntity();
        List<Entity> prev = new ArrayList<>();
        if (ent != null) {
            for (Entity p : new ArrayList<>(ent.getPassengers())) {
                prev.add(p);
                try { ent.removePassenger(p); } catch (Throwable ignored) {}
            }
        }
        actor.npc.teleport(dest, PlayerTeleportEvent.TeleportCause.PLUGIN);
        Entity after = actor.npc.getEntity();
        if (after != null && after.isValid()) {
            for (Entity p : prev) {
                if (p.isValid()) {
                    try { p.teleport(dest.clone().add(0, 2.0, 0)); after.addPassenger(p); } catch (Throwable ignored) {}
                }
            }
        }
    }

    private boolean safeStepBriskToward(PortActor actor, Location target, double stepLen) {
        if (actor.npc == null || actor.npc.getEntity() == null) return false;
        Entity ent = actor.npc.getEntity();
        List<Entity> prev = new ArrayList<>();
        for (Entity p : new ArrayList<>(ent.getPassengers())) {
            prev.add(p);
            try { ent.removePassenger(p); } catch (Throwable ignored) {}
        }
        boolean stepped = NpcNavHelper.stepBriskToward(actor.npc, target, stepLen);
        Entity after = actor.npc.getEntity();
        if (after != null && after.isValid()) {
            for (Entity p : prev) {
                if (p.isValid()) {
                    try { p.teleport(after.getLocation().add(0, 2.0, 0)); after.addPassenger(p); } catch (Throwable ignored) {}
                }
            }
        }
        return stepped;
    }

    private static void setNpcGravity(@Nullable Entity ent, boolean gravity) {
        if (ent == null) return;
        try { ent.setGravity(gravity); } catch (Throwable ignored) {}
    }

    private void mountNameplate(PortActor actor, Entity entity, String rawColoredName) {
        if (rawColoredName == null || rawColoredName.isBlank()) return;
        if (actor.nameplateDisplay != null && actor.nameplateDisplay.isValid()) actor.nameplateDisplay.remove();
        Location at = entity.getLocation().clone().add(0, 2.0, 0);
        TextDisplay td = entity.getWorld().spawn(at, TextDisplay.class, d -> {
            d.text(ColorUtil.toComponent(rawColoredName));
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setSeeThrough(false);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(135, 16, 18, 26));
            d.setViewRange(0.45f);
            d.setPersistent(false);
            d.setTransformation(new Transformation(
                    new Vector3f(0f, 0.25f, 0f), new AxisAngle4f(), new Vector3f(0.95f, 0.95f, 0.95f), new AxisAngle4f()));
            d.addScoreboardTag(TAG_PORT_BUBBLE);
        });
        try { entity.addPassenger(td); } catch (Throwable ignored) {}
        actor.nameplateDisplay = td;
    }

    private void ensureNameplateMounted(PortActor actor, Entity entity) {
        if (actor.coloredNameplate == null || actor.coloredNameplate.isBlank()) return;
        if (actor.nameplateDisplay == null || !actor.nameplateDisplay.isValid()) {
            mountNameplate(actor, entity, actor.coloredNameplate);
            return;
        }
        if (!entity.getPassengers().contains(actor.nameplateDisplay)) {
            try {
                actor.nameplateDisplay.teleport(entity.getLocation().add(0, 2.0, 0));
                entity.addPassenger(actor.nameplateDisplay);
            } catch (Throwable ignored) {}
        }
    }

    private void showBubble(@Nullable Entity entity, String rawMsg, long durationMs) {
        if (entity == null || !entity.isValid() || entity.getWorld() == null) return;
        Location at = entity.getLocation().clone().add(0, 2.0, 0);
        boolean nearPlayer = false;
        for (Player p : entity.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(at) <= 42.0 * 42.0) { nearPlayer = true; break; }
        }
        if (!nearPlayer) return;

        synchronized (bubbles) {
            Iterator<ActiveBubble> it = bubbles.iterator();
            while (it.hasNext()) {
                ActiveBubble ex = it.next();
                if (ex.anchor().equals(entity)) {
                    ex.bubble().unmountAndRemove(ex.anchor());
                    it.remove();
                }
            }
        }
        dc.dcessentials.modules.npc.model.NpcFactionTheme theme = dc.dcessentials.modules.npc.model.NpcFactionTheme.BLACKMARKET;
        for (PortActor a : actors.values()) {
            if (a.npc != null && a.npc.isSpawned() && entity.equals(a.npc.getEntity())) {
                theme = (a.role == ActorRole.GUARD)
                        ? dc.dcessentials.modules.npc.model.NpcFactionTheme.EMPIRE
                        : dc.dcessentials.modules.npc.model.NpcFactionTheme.BLACKMARKET;
                break;
            }
        }
        var layered = dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.spawnWorldBubble(
                at, theme, rawMsg, TAG_PORT_BUBBLE, new Vector3f(0f, 1.04f, 0f));
        if (layered == null) return;
        layered.ensureMountedOn(entity);
        bubbles.add(new ActiveBubble(layered, entity, System.currentTimeMillis() + Math.max(4600L, durationMs)));
    }

    private void tickBubbles(long now) {
        synchronized (bubbles) {
            Iterator<ActiveBubble> it = bubbles.iterator();
            while (it.hasNext()) {
                ActiveBubble b = it.next();
                if (!b.bubble().isAnyValid() || !b.anchor().isValid() || now >= b.expiresAtMs()) {
                    b.bubble().unmountAndRemove(b.anchor());
                    it.remove();
                    continue;
                }
                b.bubble().ensureMountedOn(b.anchor());
            }
        }
    }

    private void purgeOrphanedPortDisplays(@Nullable World w) {
        if (w == null) return;
        Set<UUID> validIds = new HashSet<>();
        for (PortActor a : actors.values()) {
            if (a.nameplateDisplay != null && a.nameplateDisplay.isValid()) validIds.add(a.nameplateDisplay.getUniqueId());
        }
        synchronized (bubbles) {
            for (ActiveBubble b : bubbles) {
                b.bubble().collectValidIds(validIds);
            }
        }
        for (TextDisplay td : w.getEntitiesByClass(TextDisplay.class)) {
            if (td.getScoreboardTags().contains(TAG_PORT_BUBBLE) && !validIds.contains(td.getUniqueId())) td.remove();
        }
    }

    private void despawnAll() {
        synchronized (bubbles) {
            for (ActiveBubble b : bubbles) {
                b.bubble().removeAll();
            }
            bubbles.clear();
        }
        for (PortActor a : actors.values()) {
            if (a.nameplateDisplay != null) {
                try { if (a.nameplateDisplay.isValid()) a.nameplateDisplay.remove(); } catch (Throwable ignored) {}
                a.nameplateDisplay = null;
            }
            if (a.npc != null && a.npc.isSpawned() && a.npc.getEntity() != null) {
                setNpcGravity(a.npc.getEntity(), true);
            }
            releasePoi(a);
            if (a.npc != null) {
                try { a.npc.destroy(); } catch (Throwable ignored) {}
            }
        }
        actors.clear();
        claimedPois.clear();
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!event.getWorld().getName().equalsIgnoreCase(worldName)) return;
        for (Entity e : event.getChunk().getEntities()) {
            if (e.getScoreboardTags().contains(TAG_PORT_BUBBLE)) e.remove();
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPortNpcClick(NPCRightClickEvent event) {
        NPC npc = event.getNPC();
        if (!npc.data().has(TAG_PORT_ACTOR)) return;
        event.setCancelled(true);
        Player p = event.getClicker();
        for (PortActor a : actors.values()) {
            if (a.npc != null && a.npc.getId() == npc.getId()) {
                List<String> pool = a.role == ActorRole.GUARD ? LINES_GUARD_PATROL : LINES_EXPLORER_CHAT;
                String line = pickUniqueLine(a, "click", pool);
                showBubble(npc.getEntity(), line, 5600L);
                NpcNavHelper.lookAt(npc, p.getEyeLocation());
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPortNpcLeftClick(NPCLeftClickEvent event) {
        if (!event.getNPC().data().has(TAG_PORT_ACTOR)) return;
        if ("guard".equals(event.getNPC().data().get(TAG_PORT_ACTOR))) return; // Guards handle EntityDamageByEntityEvent
        event.setCancelled(true);
    }

    // =========================================================================
    // Command Interface (/lowercity npcai port <...>)
    // =========================================================================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(sender, "You lack permission to manage Port & Blackmarket NPC AI.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("status") || args[0].equalsIgnoreCase("info")) {
            long exp = actors.values().stream().filter(a -> a.role == ActorRole.EXPLORER).count();
            long grd = actors.values().stream().filter(a -> a.role == ActorRole.GUARD).count();
            DCMessage.sendInfo(sender, "Port & Blackmarket AI (" + (paused ? "&#FCA5A5PAUSED" : "&#55FF55ACTIVE")
                    + "&#BAE6FD): Explorers=&#FFFFFF" + exp + "/" + explorersTarget
                    + "&#BAE6FD, Guards=&#FFFFFF" + grd + "/" + guardsTarget
                    + "&#BAE6FD, CargoStashes=&#FFFFFF" + operationsService.getCargoCount()
                    + "&#BAE6FD, Floors=&#FFFFFF" + floors.size()
                    + "&#BAE6FD, WaterElevators=&#FFFFFF" + waterElevators.size()
                    + "&#BAE6FD, Regions=&#FFFFFF" + String.join(",", portRegions) + "&#BAE6FD.");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "scan" -> {
                String ovWorld = args.length >= 2 ? args[1] : null;
                List<String> ovRegs = args.length >= 3 ? Arrays.asList(Arrays.copyOfRange(args, 2, args.length)) : Collections.emptyList();
                scanPortAndBlackmarket(sender, ovWorld, ovRegs);
            }
            case "addregion" -> {
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/" + label + " addregion <worldguardRegionId>");
                    return true;
                }
                if (portRegions.stream().noneMatch(r -> r.equalsIgnoreCase(args[1]))) portRegions.add(args[1]);
                saveConfig();
                DCMessage.sendGeneral(sender, "Added Port scan region &#FFFFFF" + args[1] + "&#0CBF93 (Regions: " + String.join(", ", portRegions) + "). Run &#FFFFFF/" + label + " scan&#0CBF93.");
            }
            case "delregion" -> {
                if (args.length < 2) return true;
                portRegions.removeIf(r -> r.equalsIgnoreCase(args[1]));
                saveConfig();
                DCMessage.sendInfo(sender, "Removed region &#FFFFFF" + args[1] + "&#BAE6FD.");
            }
            case "setcenter" -> {
                if (!(sender instanceof Player p)) { DCMessage.sendError(sender, "Players only."); return true; }
                fallbackCenter = p.getLocation().clone();
                worldName = p.getWorld().getName();
                if (args.length >= 2) {
                    try { scanRadius = Math.max(20, Math.min(110, Integer.parseInt(args[1]))); } catch (NumberFormatException ignored) {}
                }
                saveConfig();
                DCMessage.sendGeneral(sender, "Set Port fallback center (radius=&#FFFFFF" + scanRadius + "m&#0CBF93). Run &#FFFFFF/" + label + " scan&#0CBF93.");
            }
            case "addpost" -> {
                if (!(sender instanceof Player p)) { DCMessage.sendError(sender, "Players only."); return true; }
                String id = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "post_" + (customGuardPosts.size() + 1);
                double rad = 3.5;
                if (args.length >= 3) { try { rad = Double.parseDouble(args[2]); } catch (NumberFormatException ignored) {} }
                Location l = p.getLocation();
                customGuardPosts.put(id, new CustomGuardPost(id, l.getX(), l.getY(), l.getZ(), l.getYaw(), rad));
                saveConfig();
                DCMessage.sendGeneral(p, "Saved Port Guard Post &#FFFFFF" + id + " &#0CBF93(radius " + rad + "m).");
            }
            case "delpost" -> {
                if (args.length < 2) return true;
                customGuardPosts.remove(args[1].toLowerCase(Locale.ROOT));
                saveConfig();
                DCMessage.sendInfo(sender, "Removed custom Port Guard Post &#FFFFFF" + args[1] + "&#BAE6FD.");
            }
            case "setexplorers" -> {
                if (args.length < 2) return true;
                try {
                    explorersTarget = Math.max(0, Math.min(18, Integer.parseInt(args[1])));
                    saveConfig();
                    DCMessage.sendGeneral(sender, "Set Port Explorers target to &#FFFFFF" + explorersTarget + "&#0CBF93.");
                } catch (NumberFormatException ignored) {}
            }
            case "setguards" -> {
                if (args.length < 2) return true;
                try {
                    guardsTarget = Math.max(0, Math.min(18, Integer.parseInt(args[1])));
                    saveConfig();
                    DCMessage.sendGeneral(sender, "Set Port Cargo Guards target to &#FFFFFF" + guardsTarget + "&#0CBF93.");
                } catch (NumberFormatException ignored) {}
            }
            case "preview" -> {
                if (!(sender instanceof Player p)) { DCMessage.sendError(sender, "Players only."); return true; }
                World w = p.getWorld();
                for (WaterElevatorShaft s : waterElevators) {
                    for (ElevatorStop st : s.stops()) {
                        Location e = new Location(w, st.entryX(), st.entryY() + 0.6, st.entryZ());
                        if (e.distanceSquared(p.getLocation()) <= 64.0 * 64.0) {
                            w.spawnParticle(Particle.SOUL_FIRE_FLAME, e, 16, 0.25, 0.35, 0.25, 0.02);
                        }
                    }
                    for (int y = s.minY(); y <= s.maxY(); y += 2) {
                        Location c = new Location(w, s.centerX(), y + 0.5, s.centerZ());
                        if (c.distanceSquared(p.getLocation()) <= 64.0 * 64.0) {
                            w.spawnParticle(Particle.END_ROD, c, 3, 0.1, 0.2, 0.1, 0.01);
                        }
                    }
                }
                for (CustomGuardPost gp : customGuardPosts.values()) {
                    Location g = new Location(w, gp.x(), gp.y() + 1.0, gp.z());
                    if (g.distanceSquared(p.getLocation()) <= 64.0 * 64.0) w.spawnParticle(Particle.FLAME, g, 12, 0.2, 0.3, 0.2, 0.01);
                }
                DCMessage.sendInfo(p, "Previewing Port Water Elevators (&#38BDF8cyan/rod&#BAE6FD, Shafts=&#FFFFFF" + waterElevators.size()
                        + "&#BAE6FD, Floors=&#FFFFFF" + floors.size() + "&#BAE6FD) & Guard Posts.");
            }
            case "respawn" -> {
                despawnAll();
                World w = Bukkit.getWorld(worldName);
                if (w != null) syncPopulation(w, System.currentTimeMillis());
                DCMessage.sendGeneral(sender, "Respawned Port Explorers & Imperial Cargo Guards cleanly.");
            }
            case "pause" -> {
                paused = true;
                DCMessage.sendWarning(sender, "Paused Port & Blackmarket NPCAI.");
            }
            case "resume" -> {
                paused = false;
                DCMessage.sendGeneral(sender, "Resumed Port & Blackmarket NPCAI.");
            }
            case "brain" -> handleBrainCommand(sender, args);
            case "reload" -> {
                loadConfig();
                learningBrain.load();
                DCMessage.sendGeneral(sender, "Reloaded Port AI & Spatial Learning Brain configs.");
            }
            default -> sendHelp(sender, label);
        }
        return true;
    }

    private void handleBrainCommand(CommandSender sender, String[] args) {
        String op = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "stats";
        if (op.equals("reset")) {
            learningBrain.reset();
            DCMessage.sendWarning(sender, "Cleared Port Learning Brain spatial memory.");
            return;
        }
        if (op.equals("show") && sender instanceof Player p) {
            learningBrain.visualizeNear(p);
            DCMessage.sendInfo(p, "Visualizing Port Safe Nodes (&#55FF55green&#BAE6FD) & Hazard Cells (&#EF4444flame&#BAE6FD) nearby.");
            return;
        }
        DCMessage.sendInfo(sender, "Port Spatial Learning Brain: SafeNodes=&#FFFFFF" + learningBrain.getSafeNodeCount()
                + "&#BAE6FD, LearnedHazards=&#FFFFFF" + learningBrain.getHazardCount()
                + "&#BAE6FD, SafeTrips=&#FFFFFF" + learningBrain.getTotalSuccessfulTrips()
                + "&#BAE6FD, StuckRecoveries=&#FFFFFF" + learningBrain.getTotalStuckRecoveries()
                + "&#BAE6FD, BoundaryRecalls=&#FFFFFF" + learningBrain.getTotalBoundaryRecalls() + "&#BAE6FD.");
    }

    private void sendHelp(CommandSender sender, String label) {
        DCMessage.sendHelp(sender, "Port & Multi-Floor Blackmarket AI Commands:");
        DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " status | scan [world] [regions...] | preview | respawn");
        DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " addregion <rg> | delregion <rg> | setcenter [radius]");
        DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " addpost [id] [rad] | delpost <id> | setexplorers <n> | setguards <n>");
        DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " brain <stats|show|reset> | pause | resume | reload");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("dragoncote.admin") && !sender.isOp()) return Collections.emptyList();
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            return List.of("status", "scan", "addregion", "delregion", "setcenter", "addpost", "delpost",
                    "setexplorers", "setguards", "preview", "respawn", "pause", "resume", "brain", "reload")
                    .stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("brain")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return List.of("stats", "show", "reset").stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("delregion")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return portRegions.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(p)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("delpost")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return customGuardPosts.keySet().stream().filter(s -> s.startsWith(p)).toList();
        }
        return Collections.emptyList();
    }
}
