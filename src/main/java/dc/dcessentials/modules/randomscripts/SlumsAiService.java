package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.ai.NpcLearningBrain;
import dc.dcessentials.modules.npc.ai.NpcLearningBrain.HazardType;
import dc.dcessentials.modules.npc.listener.CitizensNpcListener;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.skin.SkinProcessor;
import dc.dcessentials.modules.npc.venue.NpcNavHelper;
import dc.dcessentials.modules.npc.venue.VenueZoneType;
import dc.dcessentials.modules.randomscripts.SlumsTrustStore.TrustRecord;
import dc.dcessentials.modules.randomscripts.SlumsTrustStore.TrustTier;
import dc.dcessentials.modules.randomscripts.SlumsWorldService.*;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCLeftClickEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.trait.LookClose;
import net.citizensnpcs.trait.SkinTrait;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Modular LowerCity Slums NPC AI Engine ({@code slums/ai.yml}).
 * <ul>
 *     <li>Spawns tattered Beggars, Scavenger Commoners &amp; attaches modular {@link VenueZoneType#SLUMS} DCNPCs inside {@code slums_main}.</li>
 *     <li>Drives campfire warming, bench sitting, ATM/payphone/vending tinkering &amp; Y131↔Y138 treehouse ladder climbing.</li>
 *     <li>Runs periodic 8-guard (2×4) {@code CRIMSON_MINION} dominance marches triggering Bunker Panic across all slums NPCs.</li>
 *     <li>Implements Beggar Rumor &amp; Street Trust Economy backed strictly by verified Dead-Drops &amp; live Black Market Doors.</li>
 * </ul>
 */
public class SlumsAiService implements Listener, CommandExecutor, TabCompleter {

    private static final String TAG_SLUMS_ACTOR = "dce_slums_ai_actor";
    private static final String TAG_SLUMS_GUARD = "dce_slums_patrol_guard";
    private static final String TAG_SLUMS_SEAT = "dce_slums_seat";
    private static final String TAG_SLUMS_BUBBLE = "dce_slums_bubble";

    // Canonical CRIMSON_MINION guard skin from LibsDisguises/configs/disguises.yml ("guard")
    private static final String CRIMSON_SKIN_VAL =
            "ewogICJ0aW1lc3RhbXAiIDogMTY3OTIzMjUzNTgwOSwKICAicHJvZmlsZUlkIiA6ICJkMWYxODM4YjRlMTU0NTk0OGQwMjUwNzNkMzhjNWNjNiIsCiAgInByb2ZpbGVOYW1lIiA6ICJadWthWnVrYW1pIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2RkNjU0NmQ0NjcwYThhYWEyYWE5MDhlNjljYmE3ZWZiMWFiNzRkYTBlNTEyZDE0YWI5NDdmMmQ1OWFlZmFhY2UiCiAgICB9CiAgfQp9";
    private static final String CRIMSON_SKIN_SIG =
            "Cp+QBCsHpB60wJONBWaK0D+mCurghb1uRvdgM5CK71sZ6g1mD7cuSXXnyGqSgM++w+wWkepcSXmZyuo2zE5OpPSgHITFSWuc2INZUEu0WjEPRu0P7pH4adFW/+L/eUrTiukVXppACwjaCOMt3f/vo154qHcJals5EyMQi3aPBGD9mE4Wp71WAf/AUE0DcPpEsCgJtJTGrhfHvSU56AMfUM454WuATlmvs3zLzSZZEM98trd1ItR8NP0/XDKHQInuNCS9Bt2UVNcXgPf+fY9jBnkhvFaBrMwINpnxuFtrJDZ+VFHb0W8T1SUjUQK2muEhAaTHIo0Z+xCN8InqIhlxZ9slhoY/nuv5EWFVmAFl97dGaW0am6frZUOlrb6nDgPUfMUOmcqAwaF5i/7Ymp3eRVV1NSna3pGPJ09uhADhu/312GHcuyMnPMv/+/Q0Ker+bJUQDsjHv3nlIMRFXghQSNFuUJnV12hvu3SgT+UmQhiD0DPUWNsSE429Aqqo9QrgEZ3D073xT0AFq3juxOgb4gDWAlJYlj9QS9TX28iitveFZfl5+qhP8RI+TCTUxXC3QGTUx6wwp4IIuQ9x5nXKK44Lshxc/1WJ0T3N0Inc7sRspyRZc/ZyXG2JCnEQVKwklX0xatlweNLELqa1N5oSjvpbwjxbjcrKHJLu+wbEHgU=";

    // Dedicated 12-skin pool signed strictly from C:\Users\aryan\Desktop\Plugin Null\NPCs\Skins\Slums
    private static final String[][] STREET_SKINS = {
            {"begger_man",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5NjA1MzUwMTkyMiwKICAicHJvZmlsZUlkIiA6ICI1MTAwZGZmZDI0NDI0M2I0OGQxMmVkZTVkMjgxMzk2ZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJFbGVjdHJvbmljU2V4IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzVhZGU0MzY4NDVmOTA3ODUzMTg4NTY1Njk4NWRlMDkwNTU5OTcwOTM0MDAxNWRhM2YxMGU0MDdhZjU2Yzg5MjAiCiAgICB9CiAgfQp9",
                    "o0u6ZQY02rotco/bVOINcTxtnJwkKlIJoHvm34EQTf9zCcYgsBuSv6SGADNTWk+QwtAS24Qy7lYi5HSvimhkvt5J4q8SQgNFca1vjqm8NLoxSehHyC82A/UThp4W3igiQvfRyzB4d5vdXfxINrlA9q46Ko/7+kR80N3r0Opg/jqy15PhCIfpUjGH1o7oODUS14ZiFLOgy0n7l21NfoNKbFWi2qUb2KwImaFok3h4zB1FSkemFYDz2fJuQA/ZKAwf8T4Gsui/HJjekBR6cnj3pem0obxQZJrPrVCTTY3bq4pU5TP8sM7R+aUOpXWFyCZ9NssDlMcQAInuaLbAqt93663xMV3qRuFgKv6MRdf9hiiBGDwhfw8JH2azsVyd5IkJztTzSDUOUkQK9VMBt8eSD4d+K82mP0TbM/4e7nIWi1cW43bhdAYHiDR8u8I+1gmaNRq1atZct0xx5l6JgZ4S83mgHSt6kZDj4yIfrJKiS+03lH1xMpZx1liDY3XeDCwVps5g3T1rm1ZqV0yl2Ma144g9NYiTjO047VxR4FfJBB/gtX5SWunPuan/aFOPorg7IJmoi5JtbNDjEVYh3TmAwWsMh2pMUELjUrd+U640z8AiunHRN5UDAC5OFaZ1cy2tGzSLSmZ60c7WrSxVsBatja2aH3iW9P3TxW0Y581VKV4="},
            {"begger-kid",
                    "ewogICJ0aW1lc3RhbXAiIDogMTYyMDMwMzAzOTU0OCwKICAicHJvZmlsZUlkIiA6ICI1ZWE0ODg2NTg2OWI0Y2ZhOWRjNTg5YmFlZWQwNzM5MCIsCiAgInByb2ZpbGVOYW1lIiA6ICJfUllOMF8iLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOTYzZTk4NTJhZmE4YWUwODA4YjVmOWJiZDQwYzI5NjBhZjI2NWFhNmRlYTAyMjZkY2I4OWNlZWE2MDViNjkwYiIKICAgIH0KICB9Cn0=",
                    "pYS3UaLevA/xSUfqMqPBUYT94lszYSNmc99HEwzB8TMzUY1G/lkLzssCVjJX3ZvnkONfYR8OlWCqx1eMrxSez2c5w+9XXHsERkqAmt10AA+6QNZ/VgdbAlAALlvq0Ynga8GYU0Oc0gloGi8ANe26mpikwDQBv2gosdDCwnJ8l27TAgqFdVcW1JWqLBMxfcp1A9f7nsaoosHhowpUzeKpCg5S5SCJgu4jbm8PxzBwTsLv0bsChhm1IT9TzRWLeR/yzD2wPzt2VwLLiwbKy9LOlP20ZJNdNA6Dm/3HgSNshbTipD8/AP6E5i0zD8dBJrknNttn9fX9XmIPOvFhPV7+xSGEmqDOBc10V3C0k/BUDXJMGh+mxcS14S6cOoWeXLOD5Uj9C5oyYPNS3r92A9LqW16KwnlFeOohBzGQaBryF7S0RG3hl5Fh8JrVCW4CmAdvlme4ivq1gv8lK13ILboUnQp31uM96OjLjr24Of7wddSeVQohDZPeE0hqp1KiUZAf/0qveiWp59zDpxieWPONE1q85xKL9YqOiabigBM1a43yYzZcaLczCgtYuBz5muKZr41WErXDu/aUrH1OUWYbVR4N1LLs7A3tPpHANpQoNi9KUR0JsOMTq2Gj/W699e1X0Jg/5LCj9YrVQ4i7KAyVtWAfu7DHyryqIuBmsQgWwRo="},
            {"medieval-poor",
                    "ewogICJ0aW1lc3RhbXAiIDogMTYyMDg0ODg3ODY0NSwKICAicHJvZmlsZUlkIiA6ICIyMWUzNjdkNzI1Y2Y0ZTNiYjI2OTJjNGEzMDBhNGRlYiIsCiAgInByb2ZpbGVOYW1lIiA6ICJHZXlzZXJNQyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS81MjU4YmYzZGNkMWM2NTZkZTk0OWUyMTc5MDQ5MzRhMGJlZmMyOTViOWJlZTNiYTc0MzIxY2ViYWQ2ZGFlYmJmIgogICAgfQogIH0KfQ==",
                    "kJd8OiadVCCufGBQSibX/BIgooyvwToCh52oZyKEf6rUIShaa57IN7AS8t9JfDDY6JgjUbbsbn+mSDt5TXvav5olVeZLGgDU13fBHeXpgTUI8xCEWPReuOUObkXYRZPtkiS4XLMIoJ7rj48GvpfN76mnIpvPAGwPautZs/R27gTq4cuUSIFNmDazZ2XdqSFsPmnxKtvHtwEz0UGmueahyqLUDoP5HqjZmOp6mvmijT2Diz9dbI12TUC7LKqbk4T0kUNJJ++geq3x6F6XvpdMthC4AJD6GuC1ek1IOctPZ+tzGjgjjC7J1ygpVkk2K8VOOUI34CXl2e2CdWMuCqkovzq7IVIrWQ4y+FrukNYoumt4OXGKt6z1WgHHMg/rllA8sk+/BTO0RMNljKvYdBTEmUFP3YDHB/RrQyImtSrv1apF4vDEEPy0+PHeaIgBw1/wQyQE6BR2peLcn9jwDiyBb4ufzuTy29t4rd459ReZCq9pZpO4Y278ebHuxmFlcqk7vmYOuB9ednlyhoLP68ZDM4xCGkCUcSzsu3uM9t6B0Y9imn82AIgpv2XwHRo3H/feZwqYd9v56BLDzfSijkT/rdCrBRPkLOgQ05PE3yAngKQATxXFxGos6bhs4goYkenfT5uAjbwIzWvEYDPVXGKeRMFj5TwQHM6acNpma2beges="},
            {"poor_1",
                    "ewogICJ0aW1lc3RhbXAiIDogMTYzMDMxNjkxMjk5NywKICAicHJvZmlsZUlkIiA6ICJmMTA0NzMxZjljYTU0NmI0OTkzNjM4NTlkZWY5N2NjNiIsCiAgInByb2ZpbGVOYW1lIiA6ICJ6aWFkODciLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTljZGY3YmNkZjQ2OGYzY2YwYWQ2YmQxM2NlYWNlODE1MzI2Nzg3NjU1MmRmYTFlMGZlOGZmNThiOTk1MjI2MSIKICAgIH0KICB9Cn0=",
                    "T4tbMxrkEcJRT/HetjdDVSrwsEsr6l4qlGt0iFDm1SpfjGgQ4U/VNsEnlsjbrLzXnqYsjWEpb1zMZ6qwQMwXaNUMVY/mTJvNQ8t9F/1itBcb6bsYjrOCc7AYf3yL7X5sRzBJFlqTyh9zMbJG3NoAwh71IEjdeQUpP5ADzVKR3dGn3h/1xL4D1tm5j1qRk93kuc200p55wgR0z+O+A4x8phRPMFStkuRxruIpGeGApu5euP+6r29mLeKKfs6Mk/CM1ABy1ZEd/qE9r2im1yiLUdzY2vUc55yfnPlIrc04dShVMROdxgHbKk03EFeRhddcNMNtoMY+nR/0jZLVvvDNC7yMgmW5RqHA0kmCuLPdBfsQ0AGnii+i8bUgrV31ePboemgI6p1+VM8aCfiFepW9j6noNwHozTEKP1BXKxTsUbVzau5LKRR7fIdg9tzExUiz3AIq1vlRC16TGSvk3N2dYNI85nwgCnEefYznzVvtsxUiQW4tqIuZ5H/d1xU/zqulKfHiwn2cqMcRGMXAyK+2xB3tVk1vxftYGK1vPwkymzddMcyieZQLUPCP7buMGRHenqFmuRK7kijc0Nehs/xAYCSYM1QWlkyAphrsYEpZsb2H8HNeEQCofffyaC2WUA9httin4PSqXHJ+JL/Dy2K1wCiItwHhqoVu1H3+fY/WZSg="},
            {"poor-girl_1",
                    "ewogICJ0aW1lc3RhbXAiIDogMTY0ODE5OTg4ODg5NCwKICAicHJvZmlsZUlkIiA6ICIxZDJkNWRkZjk2NDc0M2QwYjExYWExZjkxMDA2N2U2MiIsCiAgInByb2ZpbGVOYW1lIiA6ICJzYXRpcmlzbW8iLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTJhMDBkOTM2ODY1MzYxNzNhODA5MjhhODczNDAzNGQ2YmZhMjdlYjI3YjcwOWJkMzA0MDBhZjMwOTVjNWE3YyIKICAgIH0KICB9Cn0=",
                    "qFkGrWhUbhBrr5i9CRqbiRlhxdxRt1Cl+AY+bfQGQ+YD2DNTKh7w3HyokQWXGqGnWh92/S7upxTvX7oKC/pESr0g+DkbuVpd1r/Z0m9t8mvRBA+/COJNos99n3Jq1hBbOqYUcC25gCusGCbKU0rE5S8okjTVdiutxhYUTHFUIBLcrYHCK/HJZ0S4bzkQ4rT6oiyeM6yvhqxpNl1g6DhpcnB3D8M1yE+8e+CwwwSrWyJ7eh5Ac6+o/DXduL6HxCHsvqVZ9/+vr2Eg+cy2Hh/TWpjEqS7osqQqivQkb/LGdCZJo+vIzHGS6gznXKfozlOHmtyzrKrcTKuHfLg15BuvPPr101BzhDWF0eg4q2poalD2z8mg0slTZnf/qqpB5/tqCIp3EGbWT/VmOH7x1tZgoElJX0D4IaP/tPetQvazMtbmqiwLu89uvITkiQKRMXSCtxv6gDmapyW+MB6mE4zqEO9zO8LHBOlc8nxoa2DSd2IS8+I/uCiXKp0QHuokABWMVYcpo7e0ot6m+2WdVB0/WEIUsccRkiF2ErNu7nL1NzuC1I7+REA8Ua0vNqRXhiaRYCtWEqTzh/9MCt9iWwZ8cHuPZv9mgiyuG2lhXnaMJWOvBZ5m6CHZfkslkPSXg935gCPwrlZbX5VAn19uyMSHpN42KBJx9NM3XtmE2H5a55U="},
            {"poor-girl_2",
                    "ewogICJ0aW1lc3RhbXAiIDogMTY3MDM1NDEzNjY5MSwKICAicHJvZmlsZUlkIiA6ICJiYzRlZGZiNWYzNmM0OGE3YWM5ZjFhMzlkYzIzZjRmOCIsCiAgInByb2ZpbGVOYW1lIiA6ICI4YWNhNjgwYjIyNDYxMzQwIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2FjMmFiNTM5N2EyN2RmZmY5ODg5OWZhZTg0YzFmMmNjZTFlMGM1NGY3NzhjMmY2ZTEwZDNiZWNmMTRlMjc1NWQiCiAgICB9CiAgfQp9",
                    "tkhd6GQS/yr0c280ui/XhrV3K4dj4YzkYTvrEcnEOb9lxbuTSEzFxFNEWoPeVR438XXbt/0+/thOH14yiTAyWPIQ12ejTbtluFdPtoP6OMzU/ioxvaVP9Qa0TCAFBCmuVxJ17EC0sOdl6zkyYm0iPRLonUfipPxz/PDva+/1pyHC3raDZ6v/QDKDj7oa1HjztyQjOX8uWym3DvyXsSn6FKbOgnN+oKYF/Ad5i/x2d3xBE6Y4+sLMDltBuCktzz1SVHbgfbTaM1dxIkCSWlVlClGxwh8HrA8GG7W8BbBthjGpPs18BrTzslDLvpI/M8FEi0R7QY9rkiNnme7F1kfcB2yne1NykloE7o/nmcGkD4cLYihX3ZJHaMvV3LPGzobh4qIfcJrLJe54QZAtmTmzzIIJpb2eyeXbMYWRvCiG7Upd4qKxDh2EZgf5y2PIXrsUc/H7VZFwtU5vIA5OWa+UQ8bKjzxfgehrKE15ysqykl/7W5z9NxcWUSe6KOpIKxKrwOGo55o6xRMBuV/1uigmT7Gz0XUMxGNGUcOaaL0k4kjFWwE2XbE+DF/ruFSP2q0gOI48En5NzmBTZXZVNWpNh+5iR41HpjjcSwqd6NOi/ulButvrbpc6hKezWS5FmdkFfTzoF0+RbI0UK4TlKncD0bA3kfvQVDtsW/z/sX5paGY="},
            {"poor-girl",
                    "ewogICJ0aW1lc3RhbXAiIDogMTY0MDIwMTc0NTg4MywKICAicHJvZmlsZUlkIiA6ICI5MThhMDI5NTU5ZGQ0Y2U2YjE2ZjdhNWQ1M2VmYjQxMiIsCiAgInByb2ZpbGVOYW1lIiA6ICJCZWV2ZWxvcGVyIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2Y1ZWU5MWI5NGE5MjJhNzE2ZDM4MzA2MTYzNjNkOTVkZWZkOWFkZWJhZThlODRmM2M5NDk0MTQxYjViMzE5MGQiCiAgICB9CiAgfQp9",
                    "kBQDe93uhMp9MAILcbF01jbZPQCUUTUs1ZHXSdDBeA2EnsdzKK+QA68y/HXt+3ECKoOMlYww6Fogyl4z75oOazkQxrpjqcQk6Cm0FgrXOw+lN7mKUXjoyqEcTcKE1h0okK6Qu2TMA0V1vMJAbVUlM0h1NSG8//B+NAktoSjUAPXrlQRv2KOeHMitXMIMEQOcyqWrpI9HDCBHJaAZ0SS5fqKc/hGk2TdkaoWngY+j7OhU9zOLJcKUEpcgRggmXLvrQfDWKVoWaXsD/foviVSKW3rW9uFi7hkYcu6rE5+L5nPXL6AnNXn0+VelCN8N0qnf86BVRhUgGp3tp2aEihCuv4nbdPPJoi+Ft/il/ZRUdyZG21cs9hTJLvfU+Zdx9DFRvmBFsX8QQ60z3DrkwW4p4A99rPvqdnAEUGZ82wL86L50KIpM1nOfjNXcyaKMj/exNwpo33tCJeXft4Oatw6pU4WRs7Ms5BMyfDFUADWYR42ZPx88XJ5OGLMushb24r3IRZLjETeAWC2zoJIr99q/o3MsajEijMDIIk+Bag1Jfhs0J7TybD3dTwTu1htjOMwxOymKrOEME1MnyjIeAYziKQn719SWpQYvWCvCo5tKFtk7VWQ33yHZD2R3zWkLOYnebbzjiMrHrGmJ+hgBINWZEG/tN3nKbmzxviPC40FE070="},
            {"poor-kid",
                    "ewogICJ0aW1lc3RhbXAiIDogMTY4ODQ1MTUzNTgxNywKICAicHJvZmlsZUlkIiA6ICI3NTE0NDQ4MTkxZTY0NTQ2OGM5NzM5YTZlMzk1N2JlYiIsCiAgInByb2ZpbGVOYW1lIiA6ICJUaGFua3NNb2phbmciLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvM2YyMTQ1YTIzZGZhZDA3NjQ1NDQyZTFhODhlMmE0Mzg5NjVmZTQ1OWRhNGQ3MzllMTE0YjBhZjkwMTRmYjg2YyIKICAgIH0KICB9Cn0=",
                    "SVZCC6UbW0Im7TbiySxFOoz0QzglcgqT6imdI3BUl28jOaelU75aZ2VSdT/jdZKyAgeoeYbf8+9EhU9bNjmXSmcJWFE+fsUv8LhS+HDDqmYu37oF72QJ8jvsRN2leJKA4e1ovgJxcF4nM61QDWRRA/UUkNe9PgCPsGnlQa0Gu7t70fbv3LHYTGr2VeciwESC5FjKN/v0O+LdKqsKULP3lmGcBNfm3HqylGn7SdBr/Hj9e2iZY97zY2TL00crxbcrW9Ldi+otCqrEwaUpD+qyOQa807qhQ/sEMgLEL43Nyn7nzIfkaKp+75bofM1m+awKAPardtKWjUHPTxuHR22RpIj4/QTKgY0orVDDt20YSutmNBirurnVfGpkfMCoq2FaUEkmG98w5FDOuqw6YyPuz5zBARtr6bNgCx2LtGXtufQuHXo8Vf7tL4r05msm3NFyF0UcweipxitEGKKXn6DK4Wb09DIF9EnHqWNhN2fUFvOc2FcB6P+xw6ASjzm7MEjwP55Hz7Cr3V6OBAXjv1dZblmp+PPJbjqrg1L117MdXej6Kw98yjpYpp6GpeR0hYNn51uVBx2GYzLQzbuBcboH5Jpthw24zHzMjgL92nrYgoUVbKrOzROwSmytbmrqm5qI5W9ygbaM6DrFHIjwAzHgYxBL76Lq/M9H96/8pG8hu/I="},
            {"poor-rose",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5NjA1MzUzODA0NSwKICAicHJvZmlsZUlkIiA6ICJkODYwY2JiYWM0Njg0ODhjOWI4MTY3MGVjZjQ5OGRmMSIsCiAgInByb2ZpbGVOYW1lIiA6ICJDb2FzdGxpbmVDcmVhIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzc1N2VjMGMzNDgwNTQzNTIzNDNlZmU5ZmI0ZWY3YmI4ZTdiM2RlYTlkNWY1YzIwMzcxYjE0YWY5YzNiMGQ0NTMiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==",
                    "hEyTwfESjk8ryi5arrcBaDYZTx0BOqswBbMrw7eCzS7my4T/PZaVueiaEvxGwVOicyeKxxIqXWsV4m7AbsQX2RQj/sLRcIucB2x79XTPY77mqkpEP6VMqMdHlFv4oiycGqfs/jSPmrxpqyAdXYpK9eOMooN8HfCdk8Sz3tIBbYEc8RK7csXnXpvhl/ePB6wD/Db6HfebXO+HuGES1yQkkevp6AUXH6HQT00I4moZW2gfyLSVMI34cW4b/x8bhQ1ef/djdxpKi2GXRxO6GQdn9GJPQiDXmM+jR2+vIQgnnOGcfQZGVS3+SHP8dBfyqPWrZ+TEtY5YUBD65QjxC+GYST0rVtXx3fDeK79CiZXu6ecU4oW3fvVOgzAKze4xsf7iXg9wKXd+UXS5noim8839WIcMzXCFBFkSV5jHjrfkhN3EM5FnkQzIoWvYO2gkmkhA9lh/YV2hIQ63acVOjgTWoki3w+flsI3q9ZeZDATQUzuDgImmfzKQ/Cv81GjAqhnwwdE+U16dBUa/JLftcUvBIprqNrTx8ztVXCAMAYIpSIuWKny+jjoQztoszATQ4eZLAFurMThx/V6FBUimijJ8TRcBFZ6SJzpHUBOZoeKHW2hxtRkTbS+yg0KZbEaoeIFE4VSOMvU7dUXmqP8x4+MA/RQEiTeMpWJmVh7OS7L1+hM="},
            {"poor-town-girl",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc2Nzg5NjM3NDAxMCwKICAicHJvZmlsZUlkIiA6ICIzNTBjN2IzODhiMzk0MWRiODZmMjVlYWUwYzM5N2VkZCIsCiAgInByb2ZpbGVOYW1lIiA6ICJOMF9TTDMzUCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS85NGZkMzlmMmRlYTRkZjBkNWY2YzM5MzRhNGM4ZWI5NTNjY2VhZTgwMWM4Y2Q0MThjMTBjNjkwODcxYmU5ZTFhIgogICAgfQogIH0KfQ==",
                    "PJnAxrm7dkMXgDLfMC9ex7ZPsvdwdSBx1IF/2xtxRFtsCemj1Z50509EKdosEBhvx0Vt7UW6laY2elb8V7754t351DvSdABR7wJQcIv5Cr5xndHo82536ACpYpZoagTwtPdNKwDXIJzwmyVJGWBejtP04ucNhhSmETorE3qyJhgo7FIFrL5Dkfb24oRnJyNcAOzq86DCGlt9/HinFaRL+YKy1Hm9yU2PbMb97KSPwLLdhEQZA5tMwCdWAi3k4hJl5ZMEeb3VzHMIL0bVmiEgsW1znef8piYgo2TAVuO8d03b6c4EGs/AKQmfLhBzTOVQRBAGBTFbe6z0NEUKTtjrzOdRwp7TirdkoEY//xyhsFwmhLqIRa1/1yTOBA9/y+pH/PDNOva2/q+GhY+oVkPe5/r/gKMjqOQ8ybB7JE/koBEmvrS0pgTcj9apK9hNH9o1RLUe+5S9dAmKHTDCaSI0ld8AflwxHDD3RpXWh33O4jHMoDHqlmUn/yYn1w0adZS8o5RFfjXzb57EGk74QQOymNo9iTuVFRTDjfqxgYqJYmMgEfE349zsoBgwLbmkgpCP0qYrQZRKMR4G+wrQq69Gc8+8LNllqYv+iwJRZbFETWl6hhGiPKSlEVNGEVz4edjs4qr4KEqsEvDHeEIqOP6NVPp7Sqh8B5I8hktrbjy/TVQ="},
            {"poor",
                    "ewogICJ0aW1lc3RhbXAiIDogMTYyMTc3MjExODE1NywKICAicHJvZmlsZUlkIiA6ICI5ZDIyZGRhOTVmZGI0MjFmOGZhNjAzNTI1YThkZmE4ZCIsCiAgInByb2ZpbGVOYW1lIiA6ICJTYWZlRHJpZnQ0OCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9mNWE1ODdkZjk5N2ZjMmYzNmNjOWY5MTU5NzgzMzNhMGExZDRkOTlmMDdlMmIxY2U0YTk3ZWMwNDFhOWNiMjZiIgogICAgfQogIH0KfQ==",
                    "nNUrm7LVLxithvtbw6fcHvsr7eAYebiXK71sK9XzAHudP9B7OBrFNa/UMGvmSIS4r7A7agk5cMBhpRZJmCnPSWH7ntYzZSPjdRXXlm2u/oPcBC8Mqer3g8MMR4vtZljBfS+vBD7CasDXq9TaPOHe16N1Zy8iffaDNfzLfRRlnZ9QAgu6QnV6wwB1wEwkgYi85q4LIvW5sB8lslXkz8y90+5dQ5y9g9kJphVezz/kAaKoIU+f0mwCdy7XAfGe2Smgnupb+a9upbfmt+C/bIYGy8RPPAo1XkmVxvIhWzwKJ33Lo1qXWv8V+vrJoHjXob6oDqZiwg4Q+TkKBqz7x/tUlzaza6jw3dI+mRSP+7qLU7Xznyd4TYCv5Fa27w1+BKAtx5tkre9kay8bXoCbuSluvknbAeg/yxTEJB0XFB55lVftMVOhM2B4Y2MvTr8B9UkebBW4D3Jiw6qAQkUe/zrB+GZqO9P2X2vUqct+7qi0LAk3xCxnMpMagENaxJ8pZvmT2yWsNdUuqCul+FOQo9zcIOsnPPglMaBehdw3XlHvkcHNdj9zOiGqYgTZAvlPwBLPkL+Bp7i0plSHMCqP8luZyOI3Q1oW6PiT9CGLgybFj1ciIxPE+aJAv6lUZvVPyxsZzLztH97+5QJ4RupsxuCmiVR69t7e0tBqyrBdPs6gVbM="},
            {"rickill-poor",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5NjA1MzU1MTU5NCwKICAicHJvZmlsZUlkIiA6ICJiMWQ4MTJlYzI4YTU0NDNhOTUxODhmNDkyZjVjYzIyMSIsCiAgInByb2ZpbGVOYW1lIiA6ICJzcGlmZnRvcGlhMyIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS81MGQ2Nzk0NzFiZWE3ZjQwY2UwZWE3MmIzNTBkZjRhMDdjMTg0ZjBmY2JmMTRkZDI5YTBkZDhlMTgwMTI2NWI4IgogICAgfQogIH0KfQ==",
                    "DFmN4LpY3aHY3pgkuZDRFo6yaMdAzKOG6wTQ2M9UKsTGIuQnJw0u0wDJBEAtOUl6kqwX25G2h1fvAfgnzViEYmhfT7zjnNfnjadqOAkciVhKrmQiKhM1qEyLqaF4QqIERdyvfLW4zI9oCAXFnlP0laHjuhw+FDBd0zxZpLVZqIvdAWgM76ebES1icHTh0b1P/FolvmQ8B/lzd8ILYgXjGcwrgMzABKFlk+W5p+vy8u4S2o2zBe746F59iUlt5GmYE3a1IOuOUEYU4KZSCq93SAUW1Qako/Q8B0OEOpi0ztII+oXadUuHkcMci07FiP9NH37v4OFmcqp8B0/Lev02f8YkLnrD93V3YtiZbWM6oJ/djPzIyI/nMRIbelTYoJlvpz5H82zHO3a7GGuLbEs+JKB4ArnEc8GAo2IKWJdyN459JuHBsYfvlQtmFPmeBu6tV3DNF1oG6TqoCmdIuiMs+BLJDl0alwDveWdaxnG4pdpsSviHwASfbpSfxO8Pk70Xc7wO6/M73N4MWrhFIzL+8aArHM5HWAA2xsCeQY05cw6MxfDkUAsTKeNfevFGJtFvmhOP9JZD4zp7/oI+9jy83dQnj04D7B/+04vCE+LoAnv3aHsSOpk3uxNlXNyHHHkxnka8nsgZsSvqcqbrNrMQzYRSpKUCHEyMH+qGotrRTRw="}
    };

    private static final String[] BEGGAR_TAG_COLORS = {
            "&#71537A&l", "&#535A7A&l", "&#53727A&l", "&#537A59&l", "&#727A53&l", "&#685B6E&l"
    };
    private static final String[] BEGGAR_NAMES = {"Fenn", "Ragsy", "Mirek", "Soot", "Crumb", "Bram"};
    private static final String[] COMMONER_TAG_COLORS = {
            "&#53727A&l", "&#727A53&l", "&#535A7A&l", "&#71537A&l", "&#537A59&l", "&#6E6556&l", "&#57666E&l"
    };
    // Keep street Commoner names disjoint from all canon storyline DCNPCs (e.g. Kael, Garrick)
    private static final String[] COMMONER_NAMES = {"Nessa", "Dorn", "Bess", "Tamsin", "Pym", "Tarin", "Lorn"};

    private static final List<String> LINES_CAMPFIRE = List.of(
            "&#94A3B8Scrap fires keep the Sump damp out of your bones...",
            "&#94A3B8Half the wires down here still hiss at night.",
            "&#FDE047Stay low if you hear boots above the grate.",
            "&#94A3B8Ash smells better than Senator cologne upstairs."
    );
    private static final List<String> LINES_POI_TECH = List.of(
            "&#94A3B8Zero credits left. Machine ate my last chip again.",
            "&#BAE6FDPayphone's dead unless someone patches the grid...",
            "&#94A3B8Someone peeled off half the Syndicate ink from this wall.",
            "&#CBD5E1Only rust and dead screens left down here."
    );
    private static final List<String> LINES_POI_TRASH = List.of(
            "&#94A3B8Half a rusted coil and soggy wrappers... nothing to pawn.",
            "&#CBD5E1Alley mice stripped these bins clean before sunrise.",
            "&#94A3B8If you hear metal clinking inside a dumpster, leave it be."
    );
    private static final List<String> LINES_POI_BARREL = List.of(
            "&#FDE047Biohazard seal's blistering... don't kick that drum.",
            "&#94A3B8Sump runoff eats straight through cheap boots.",
            "&#CBD5E1Yellow drums leak worse every time the pumps rattle."
    );
    private static final List<String> LINES_POI_TOXIC = List.of(
            "&#A3E635Don't dip a toe in that slime—it'll melt straight to bone.",
            "&#FDE047Sulfur bubbles again... something deep below just shifted.",
            "&#94A3B8Even the hungriest mice won't drink out of that pool."
    );
    private static final List<String> LINES_POI_PIPE = List.of(
            "&#CBD5E1Waxed copper grates rattle whenever the Black Market shifts.",
            "&#94A3B8Listen to those ducts hiss—steam's building under the deck.",
            "&#BAE6FDWhole donut runs on patched copper mains and stolen power."
    );
    private static final List<String> LINES_POI_PIZZA = List.of(
            "&#FDE047Cold pizza crusts... watch the mice swarm this corner soon.",
            "&#CBD5E1Somebody from Upper Plaza actually threw out a whole pie?"
    );
    private static final List<String> LINES_AFTER_PATROL = List.of(
            "&#FDE047Crimson boots finally cleared the exit door... breathe easy.",
            "&#FCA5A5Did you see them drag one of ours out behind the gate?",
            "&#BAE6FDCoast is clear for now—get back to the alleys.",
            "&#CBD5E1Every sweep gets tighter. Keep your head down."
    );
    private static final List<String> LINES_PANIC = List.of(
            "&#EF4444&lBoots on the lane! Get inside!",
            "&#FCA5A5Imperial sweep! Bunker down, quick!",
            "&#FDE047Shut the lantern—Crimson patrol's coming through!"
    );
    private static final List<String> LINES_MARCH_GUARD = List.of(
            "&#EF4444Clear the alleyways. Imperial inspection in progress.",
            "&#FCA5A5Citizens: remain indoors until the column passes.",
            "&#EF4444Keep your heads down, Undercity."
    );
    private static final List<String> LINES_COMMONER_CHAT = List.of(
            "Keep your voice down near the grates—only one hidden door links to Room 1 at a time.",
            "Treehouse ladders up to Y138 are the only clean breath left in this district.",
            "Seen alley mice snatching Aged Swiss Wedges and dropping Black Market door leads.",
            "The dormant bays turn red as soon as the signal shifts—don't waste time on dead doors.",
            "Earn Street Trust with beggars and smugglers—Syndicate Blood gets steep discounts and free intel."
    );

    private static final List<String> LINES_SOCIAL_GOSSIP = List.of(
            "&#BAE6FDHeard Crimson patrols doubled near the lower arch...",
            "&#FDE047Alley mice practically run the secret vents around those pizza boxes.",
            "&#CBD5E1Mushroom bridge up at Y138 is clear if boots show up.",
            "&#94A3B8Smuggler shifted the backroom frequency again—watch which bike turns red.",
            "&#BAE6FDHigher Street Trust cuts Smuggler prices down to something fair.",
            "&#CBD5E1Sulfur vents by the biohazard drums were smoking all morning."
    );

    public enum ActorRole { BEGGAR, COMMONER, DCNPC }
    public enum AiState { IDLE, WANDERING, AT_POI, SITTING, STARING, CLIMBING_LADDER, CHATTING, FLEEING_BUNKER, HIDING_BUNKER }
    public enum MarchPhase { IDLE, WARNING, DOOR_EMERGE, LINEUP_HOLD, MARCHING, RAID_APPROACH, RAID_PUNISH, RAID_REGROUP, EXITING_DOOR }

    private static final class SlumsActor {
        final String id;
        final ActorRole role;
        final boolean isStoryline;
        @Nullable NPC npc;
        AiState state = AiState.IDLE;
        long stateEndsAtMs = 0L;
        long nextBubbleAtMs = 0L;
        long nextSocialAtMs = 0L;
        @Nullable String chatPartnerId;
        @Nullable Location moveTarget;
        @Nullable Location finalDestination;
        @Nullable Location activeNavTarget;
        @Nullable Location lastBriskLoc;
        long lastBriskCheckMs = 0L;
        @Nullable Location pendingFleeGoal;
        final Deque<Location> pathQueue = new ArrayDeque<>();
        @Nullable String lastNodeId;
        @Nullable Location lastSafeLoc;
        @Nullable Location progressCheckLoc;
        long progressCheckAtMs = 0L;
        @Nullable ScannedPoi claimedPoi;
        @Nullable BunkerSpot claimedBunker;
        @Nullable Entity seatEntity;
        @Nullable TextDisplay nameplateDisplay;
        String coloredNameplate = "";
        @Nullable LadderLink activeLadder;
        boolean climbingUp = true;
        int ladderStepTicks = 0;
        int fleeStallStrikes = 0;
        long nextFleeRerouteAtMs = 0L;
        int bunkerSlotIndex = 0;
        final Map<String, Integer> circularLineIdx = new HashMap<>();

        SlumsActor(String id, ActorRole role, boolean isStoryline, @Nullable NPC npc) {
            this.id = id;
            this.role = role;
            this.isStoryline = isStoryline;
            this.npc = npc;
        }
    }

    private record ActiveBubble(dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.WorldLayeredBubble bubble, Entity anchor, long expiresAtMs) {}

    private final DCCosmetics plugin;
    private final SlumsWorldService worldService;
    private final SlumsTrustStore trustStore;
    private final NpcLearningBrain learningBrain;
    private final File aiConfigFile;

    private boolean enabled = true;
    private boolean paused = false;
    private int beggarsTarget = 4;
    private int commonersTarget = 5;
    private int miceTarget = 6;
    private final SlumsMiceController miceController;
    private int marchIntervalSec = 240;
    private int marchWarningSec = 6;
    private double tipCost = 250.0;
    private double patrolSpeed = 1.04;
    private double fleeSpeed = 1.48;
    private double ambientSpeed = 0.78;
    private long lastPurgeMs = 0L;

    private final Map<String, SlumsActor> actors = new ConcurrentHashMap<>();
    private final Set<String> claimedPois = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> bunkerOccupants = new ConcurrentHashMap<>();
    private final List<ActiveBubble> bubbles = Collections.synchronizedList(new ArrayList<>());

    // Independent 8-guard (2x4) Imperial Street March state
    private MarchPhase marchPhase = MarchPhase.IDLE;
    private long marchPhaseEndsAtMs = 0L;
    private long nextAutoMarchAtMs = 0L;
    private final List<NPC> marchGuards = new ArrayList<>();
    private int marchSegIdx = 0;
    private double marchSegProgress = 0.0;
    private long lastMarchGuardChatMs = 0L;
    private int marchBootTick = 0;
    private int emergePairIdx = 0;
    private long nextPairReleaseMs = 0L;
    private long emergeStartMs = 0L;
    private double marchTotalDistTraveled = 0.0;
    private @Nullable Vector smoothedMarchForward;
    private final Map<UUID, Float> guardSmoothedYaw = new ConcurrentHashMap<>();
    private boolean hazardsPurgedOnce = false;

    // Dynamic Mid-March Bunker Raid state
    private boolean raidPlannedThisMarch = false;
    private boolean raidCompletedThisMarch = false;
    private boolean forceRaidNextMarch = false;
    private double raidTriggerDist = -1.0;
    private @Nullable BunkerSpot raidTargetBunker;
    private @Nullable Location raidStagingAnchor;
    private @Nullable Vector raidStagingForward;
    private @Nullable Vector raidStagingSide;
    private @Nullable String raidSnitchActorId;
    private @Nullable String capturedPrisonerActorId;
    private long lastMarchEndedAtMs = 0L;
    private long lastLeadNavMs = 0L;
    private long lastWingNavMs = 0L;
    private @Nullable Location lastLeadNavDest;
    private @Nullable Location lastWingNavDest;
    private @Nullable Vector exitDoorForward;
    private long raidSubPhaseEndsAtMs = 0L;
    private long raidSubPhaseStartMs = 0L;
    private int raidPunishBeat = 0;
    private long lastRaiderStallCheckMs = 0L;
    private @Nullable Location lastRaiderPos;
    private final Deque<Location> raidPathQueue = new ArrayDeque<>();
    private final Deque<Location> raidReturnQueue = new ArrayDeque<>();

    private BukkitTask mainTickTask;
    private BukkitTask fastMotionTask;
    private long lastSpawnSyncMs = 0L;
    private long lastSaveMs = 0L;

    public SlumsAiService(DCCosmetics plugin, SlumsWorldService worldService) {
        this.plugin = plugin;
        this.worldService = worldService;
        this.trustStore = new SlumsTrustStore(plugin);
        File slumsDir = new File(plugin.getDataFolder(), "slums");
        this.learningBrain = new NpcLearningBrain(plugin, new File(slumsDir, "brain_memory.yml"));
        this.miceController = new SlumsMiceController(plugin, worldService, trustStore, learningBrain);
        this.aiConfigFile = new File(slumsDir, "ai.yml");
    }

    public NpcLearningBrain getLearningBrain() {
        return learningBrain;
    }

    public SlumsTrustStore getTrustStore() {
        return trustStore;
    }

    public boolean isMarchThreatActive() {
        return marchPhase != MarchPhase.IDLE;
    }

    public long getNextMarchSeconds() {
        return Math.max(0L, (nextAutoMarchAtMs - System.currentTimeMillis()) / 1000L);
    }

    public void init() {
        loadConfig();
        trustStore.load();
        learningBrain.load();
        purgeResidualSlumsWalkers();
        miceController.init();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        nextAutoMarchAtMs = System.currentTimeMillis() + (marchIntervalSec * 1000L);
        startTicker();
    }

    private void purgeResidualSlumsWalkers() {
        if (CitizensAPI.getPlugin() == null || !CitizensAPI.hasImplementation()) return;
        List<NPC> stale = new ArrayList<>();
        for (NPC npc : CitizensAPI.getNPCRegistry()) {
            if (npc.data().has(TAG_SLUMS_ACTOR) || npc.data().has(TAG_SLUMS_GUARD)) {
                stale.add(npc);
            }
        }
        for (NPC npc : stale) {
            try { npc.destroy(); } catch (Throwable ignored) {}
        }
    }

    public void shutdown() {
        if (mainTickTask != null) {
            mainTickTask.cancel();
            mainTickTask = null;
        }
        if (fastMotionTask != null) {
            fastMotionTask.cancel();
            fastMotionTask = null;
        }
        HandlerList.unregisterAll(this);
        miceController.shutdown();
        despawnAll();
        trustStore.save();
        learningBrain.save();
    }

    public void loadConfig() {
        if (!aiConfigFile.exists()) {
            saveDefaultConfig();
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(aiConfigFile);
        this.enabled = cfg.getBoolean("enabled", true);
        this.paused = cfg.getBoolean("paused", false);
        this.beggarsTarget = Math.max(0, Math.min(12, cfg.getInt("beggars_target", 4)));
        this.commonersTarget = Math.max(0, Math.min(14, cfg.getInt("commoners_target", 5)));
        this.miceTarget = Math.max(0, Math.min(16, cfg.getInt("mice_target", 6)));
        this.marchIntervalSec = Math.max(45, cfg.getInt("march_interval_seconds", 240));
        this.marchWarningSec = Math.max(3, Math.min(15, cfg.getInt("march_warning_seconds", 6)));
        this.tipCost = Math.max(10.0, cfg.getDouble("beggar_tip_cost", 250.0));
        this.patrolSpeed = Math.max(0.6, Math.min(1.6, cfg.getDouble("patrol_guard_speed", 1.04)));
        this.fleeSpeed = Math.max(1.0, Math.min(1.8, cfg.getDouble("flee_speed", 1.48)));
        this.ambientSpeed = Math.max(0.6, Math.min(1.3, cfg.getDouble("ambient_speed", 0.92)));
    }

    private void saveDefaultConfig() {
        File parent = aiConfigFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("enabled", enabled);
        cfg.set("paused", paused);
        cfg.set("beggars_target", beggarsTarget);
        cfg.set("commoners_target", commonersTarget);
        cfg.set("mice_target", miceTarget);
        cfg.set("march_interval_seconds", marchIntervalSec);
        cfg.set("march_warning_seconds", marchWarningSec);
        cfg.set("beggar_tip_cost", tipCost);
        cfg.set("patrol_guard_speed", patrolSpeed);
        cfg.set("flee_speed", fleeSpeed);
        cfg.set("ambient_speed", ambientSpeed);
        try {
            cfg.save(aiConfigFile);
        } catch (IOException ignored) {}
    }

    // =========================================================================
    // Main Tick Loop
    // =========================================================================

    private void startTicker() {
        if (mainTickTask != null) mainTickTask.cancel();
        if (fastMotionTask != null) fastMotionTask.cancel();
        mainTickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 40L, 4L);
        fastMotionTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickFastMotion20Hz, 40L, 1L);
    }

    private void tickFastMotion20Hz() {
        if (!enabled || paused) return;
        World w = Bukkit.getWorld(worldService.getSlumsWorldName());
        if (w == null) return;
        long now = System.currentTimeMillis();

        // 1. 20Hz butter-smooth vertical ladder climbing (gravity suspended!)
        for (SlumsActor actor : actors.values()) {
            if (actor.state == AiState.CLIMBING_LADDER && actor.ladderStepTicks >= 1) {
                stepLadderSmooth20Hz(w, actor, now);
            }
        }

        // 2. 20Hz military platoon drill (emerge -> lineup -> lockstep 2x4 march + bunker raid)
        if (marchPhase == MarchPhase.DOOR_EMERGE || marchPhase == MarchPhase.LINEUP_HOLD
                || marchPhase == MarchPhase.MARCHING
                || marchPhase == MarchPhase.RAID_APPROACH
                || marchPhase == MarchPhase.RAID_PUNISH
                || marchPhase == MarchPhase.RAID_REGROUP
                || marchPhase == MarchPhase.EXITING_DOOR) {
            tickMarch20Hz(w, now);
        }
    }

    private void tick() {
        if (!enabled || paused) return;
        long now = System.currentTimeMillis();
        tickBubbles(now);

        World w = Bukkit.getWorld(worldService.getSlumsWorldName());
        if (w == null) return;

        if (!hazardsPurgedOnce) {
            hazardsPurgedOnce = true;
            learningBrain.purgeFalseHazards(w);
            seedMushroomPlatforms(w);
            purgeOrphanedSlumsDisplays(w);
        }
        if (now - lastPurgeMs >= 8000L) {
            lastPurgeMs = now;
            purgeOrphanedSlumsDisplays(w);
        }

        boolean playersNearby = isAnyPlayerInSlumsArea(w, 84.0);
        if (!playersNearby) {
            if (marchPhase != MarchPhase.IDLE) stopMarch("No players nearby");
            return;
        }

        if (now - lastSpawnSyncMs >= 4000L) {
            lastSpawnSyncMs = now;
            syncAmbientPopulation(w);
            syncStorylineSlumsNpcs(w);
        }

        tickMarchSchedule(w, now);

        boolean threat = (marchPhase != MarchPhase.IDLE);
        for (SlumsActor actor : actors.values()) {
            tickActor(w, actor, now, threat);
        }
        miceController.tick(w, now, threat);

        if (now - lastSaveMs >= 30_000L) {
            lastSaveMs = now;
            trustStore.saveIfDirty();
            learningBrain.saveIfDirty();
        }
    }

    private boolean isAnyPlayerInSlumsArea(World w, double fallbackRadius) {
        if (w.getPlayers().isEmpty()) return false;
        Location center = resolveSlumsCenter(w);
        double radSq = fallbackRadius * fallbackRadius;
        for (Player p : w.getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            if (worldService.isInsideSlums(p.getLocation())) return true;
            if (center != null && p.getLocation().distanceSquared(center) <= radSq) return true;
        }
        return false;
    }

    private @Nullable Location resolveSlumsCenter(World w) {
        List<ScannedPoi> pois = worldService.getPois();
        if (!pois.isEmpty()) {
            ScannedPoi p = pois.get(0);
            return new Location(w, p.x(), p.y(), p.z());
        }
        List<MarchPoint> route = worldService.getMarchRoute();
        if (!route.isEmpty()) {
            MarchPoint mp = route.get(0);
            return new Location(w, mp.x(), mp.y(), mp.z());
        }
        List<BunkerSpot> bunks = worldService.getBunkers();
        if (!bunks.isEmpty()) {
            BunkerSpot b = bunks.get(0);
            return new Location(w, b.x(), b.y(), b.z());
        }
        return null;
    }

    // =========================================================================
    // Population & Modular DCNPC Attachment
    // =========================================================================

    private int effectiveBeggarTarget() {
        int bunkers = worldService.getBunkers().size();
        int dynTotal = Math.max(beggarsTarget + commonersTarget, Math.min(36, bunkers * 2));
        return Math.max(beggarsTarget, (int) Math.floor(dynTotal * 0.45));
    }

    private int effectiveCommonerTarget() {
        int bunkers = worldService.getBunkers().size();
        int dynTotal = Math.max(beggarsTarget + commonersTarget, Math.min(36, bunkers * 2));
        return Math.max(commonersTarget, dynTotal - effectiveBeggarTarget());
    }

    private void syncAmbientPopulation(World w) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Citizens")) return;
        Location fallback = resolveSlumsCenter(w);
        if (fallback == null) return;

        int curBeggars = 0;
        int curCommoners = 0;
        for (SlumsActor a : actors.values()) {
            if (a.isStoryline) continue;
            if (a.role == ActorRole.BEGGAR) curBeggars++;
            else if (a.role == ActorRole.COMMONER) curCommoners++;
        }

        int effB = effectiveBeggarTarget();
        int effC = effectiveCommonerTarget();
        List<BunkerSpot> bunkers = worldService.getBunkers();
        Location spawnAnchor = fallback;
        int totalSpawned = curBeggars + curCommoners;
        if (!bunkers.isEmpty()) {
            BunkerSpot bs = bunkers.get(totalSpawned % bunkers.size());
            spawnAnchor = new Location(w, bs.x(), bs.y(), bs.z());
        }

        if (curBeggars < effB) {
            spawnStreetNpc(w, ActorRole.BEGGAR, curBeggars, spawnAnchor);
        } else if (curCommoners < effC) {
            spawnStreetNpc(w, ActorRole.COMMONER, curCommoners, spawnAnchor);
        }
        miceController.syncPopulation(w, miceTarget, fallback);
    }

    private void spawnStreetNpc(World w, ActorRole role, int idxHint, Location fallback) {
        String id = (role == ActorRole.BEGGAR ? "beggar_" : "commoner_") + idxHint + "_" + ThreadLocalRandom.current().nextInt(100, 999);
        String baseName = role == ActorRole.BEGGAR
                ? BEGGAR_NAMES[idxHint % BEGGAR_NAMES.length]
                : COMMONER_NAMES[idxHint % COMMONER_NAMES.length];
        String col = role == ActorRole.BEGGAR
                ? BEGGAR_TAG_COLORS[idxHint % BEGGAR_TAG_COLORS.length]
                : COMMONER_TAG_COLORS[idxHint % COMMONER_TAG_COLORS.length];

        Location spawn = pickWalkableSpawn(w, fallback);
        if (spawn == null) return;

        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, baseName);
        npc.data().setPersistent("temp_walker", true);
        npc.data().setPersistent("saving", false);
        npc.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
        npc.data().setPersistent(NPC.Metadata.NAMEPLATE_VISIBLE, false);
        npc.data().setPersistent(TAG_SLUMS_ACTOR, id);
        npc.setProtected(true);

        String[] skin = STREET_SKINS[(idxHint + ThreadLocalRandom.current().nextInt(STREET_SKINS.length)) % STREET_SKINS.length];
        try {
            SkinTrait st = npc.getOrAddTrait(SkinTrait.class);
            st.setShouldUpdateSkins(false);
            st.setSkinPersistent("slums_" + skin[0], skin[2], skin[1]);
        } catch (Throwable ignored) {}

        LookClose lc = npc.getOrAddTrait(LookClose.class);
        lc.lookClose(false);
        npc.spawn(spawn);

        if (npc.getEntity() instanceof LivingEntity le) {
            try { le.setCollidable(false); } catch (Throwable ignored) {}
            if (role == ActorRole.BEGGAR) {
                equipTatteredGear(le);
            }
        }
        SkinProcessor.hardenSpawnedCitizensSkin(npc, "slums_" + skin[0], skin[1], skin[2], null);

        SlumsActor actor = new SlumsActor(id, role, false, npc);
        actor.coloredNameplate = col + baseName;
        if (npc.getEntity() != null) {
            mountNameplate(actor, npc.getEntity(), actor.coloredNameplate);
        }
        actor.lastSafeLoc = spawn.clone();
        actor.state = AiState.IDLE;
        actor.stateEndsAtMs = System.currentTimeMillis() + 1500L;
        actors.put(id, actor);
    }

    private void syncStorylineSlumsNpcs(World w) {
        NpcRegistry reg = plugin.getNpcRegistry();
        if (reg == null || plugin.getNpcZoneManager() == null) return;

        // Release any tracked storyline DCNPC if it was reassigned away from SLUMS or moved out of slums_main
        Iterator<Map.Entry<String, SlumsActor>> it = actors.entrySet().iterator();
        while (it.hasNext()) {
            SlumsActor a = it.next().getValue();
            if (!a.isStoryline) continue;
            String charId = a.id.startsWith("dcnpc:") ? a.id.substring(6) : a.id;
            NpcCharacter ch = reg.getCharacter(charId);
            boolean validZone = ch != null && VenueZoneType.parse(ch.getVenueZone()) == VenueZoneType.SLUMS;
            boolean validEntity = a.npc != null && a.npc.isSpawned() && a.npc.getEntity() != null
                    && !CitizensNpcListener.isNonStorylineManagedNpc(a.npc)
                    && worldService.isInsideSlums(a.npc.getEntity().getLocation());
            if (!validZone || !validEntity) {
                if (a.npc != null && a.npc.isSpawned() && a.npc.getEntity() != null) {
                    setNpcSneaking(a.npc.getEntity(), false);
                }
                releaseBunker(a);
                it.remove();
            }
        }

        for (NpcCharacter c : reg.getAllCharacters()) {
            VenueZoneType zone = VenueZoneType.parse(c.getVenueZone());
            if (zone != VenueZoneType.SLUMS) continue;
            String key = "dcnpc:" + c.getId();
            if (actors.containsKey(key)) continue;

            NPC found = plugin.getNpcZoneManager().findCitizensNpc(c.getId(), w.getName());
            if (found != null && found.isSpawned() && found.getEntity() != null
                    && found.data().has("dcnpc_id")
                    && !CitizensNpcListener.isNonStorylineManagedNpc(found)
                    && worldService.isInsideSlums(found.getEntity().getLocation())) {
                SlumsActor actor = new SlumsActor(key, ActorRole.DCNPC, true, found);
                actor.state = AiState.IDLE;
                actor.stateEndsAtMs = System.currentTimeMillis() + 2500L;
                actors.put(key, actor);
            }
        }
    }

    private static void equipTatteredGear(LivingEntity le) {
        EntityEquipment eq = le.getEquipment();
        if (eq == null) return;
        ItemStack chest = new ItemStack(Material.LEATHER_CHESTPLATE);
        if (chest.getItemMeta() instanceof LeatherArmorMeta meta) {
            meta.setColor(Color.fromRGB(82, 72, 62));
            chest.setItemMeta(meta);
        }
        ItemStack boots = new ItemStack(Material.LEATHER_BOOTS);
        if (boots.getItemMeta() instanceof LeatherArmorMeta meta) {
            meta.setColor(Color.fromRGB(58, 52, 46));
            boots.setItemMeta(meta);
        }
        eq.setChestplate(chest);
        eq.setBoots(boots);
    }

    private @Nullable Location pickWalkableSpawn(World w, Location anchor) {
        // Stay distributed near the assigned Bunker neighborhood first, then widen if obstructed
        Location nearBunker = learningBrain.pickRandomVerifiedSafeLocation(w, anchor, 1.5, 9.0);
        if (nearBunker != null && worldService.isInsideSlums(nearBunker)) {
            return nearBunker;
        }
        double wyAnchor = NpcNavHelper.findWalkableY(w, anchor.getBlockX(), anchor.getBlockY(), anchor.getBlockZ(), 2);
        Location direct = new Location(w, anchor.getX(), wyAnchor, anchor.getZ());
        if (worldService.isInsideSlums(direct) && NpcLearningBrain.isCleanOpenSpot(direct)) {
            return direct;
        }
        List<ScannedPoi> pois = worldService.getPois();
        for (int tries = 0; tries < 10 && !pois.isEmpty(); tries++) {
            ScannedPoi pick = pois.get(ThreadLocalRandom.current().nextInt(pois.size()));
            double y = NpcNavHelper.findWalkableY(w, (int) Math.floor(pick.x()), (int) Math.floor(pick.y()), (int) Math.floor(pick.z()), 2);
            Location loc = new Location(w, pick.x(), y, pick.z());
            if (worldService.isInsideSlums(loc)
                    && NpcLearningBrain.isCleanOpenSpot(loc)
                    && learningBrain.getLocalHazardScore(loc, 2.0) < 3.0) {
                return loc;
            }
        }
        return anchor.clone();
    }

    // =========================================================================
    // 8-Guard (2x4) CRIMSON_MINION Imperial Patrol March
    // =========================================================================

    public void triggerMarchNow() {
        triggerMarchNow(false);
    }

    public void triggerMarchNow(boolean forceRaid) {
        long now = System.currentTimeMillis();
        if (worldService.getMarchRoute().size() < 2) return;
        if (marchPhase != MarchPhase.IDLE) return;
        resetRaidState();
        this.forceRaidNextMarch = forceRaid;
        marchPhase = MarchPhase.WARNING;
        marchPhaseEndsAtMs = now + (marchWarningSec * 1000L);

        World w = Bukkit.getWorld(worldService.getSlumsWorldName());
        if (w != null) {
            MarchPoint mp = worldService.getMarchRoute().get(0);
            Location sirenLoc = new Location(w, mp.x(), mp.y(), mp.z());
            w.playSound(sirenLoc, Sound.BLOCK_NOTE_BLOCK_BASS, 1.4f, 0.55f);
            for (Player p : w.getPlayers()) {
                if (worldService.isInsideSlums(p.getLocation())) {
                    DCMessage.sendWarning(p, "Heavy synchronized boots echo down the slums tunnel — an &#FFFFFFImperial Squad&#FDE047 is sweeping in!");
                }
            }
        }
    }

    public void stopMarch(@Nullable String reason) {
        for (NPC g : marchGuards) {
            try {
                if (g.isSpawned() && g.getEntity() != null) {
                    for (Entity pass : new ArrayList<>(g.getEntity().getPassengers())) {
                        if (pass.getScoreboardTags().contains(TAG_SLUMS_BUBBLE)) {
                            pass.remove();
                        }
                    }
                }
                g.destroy();
            } catch (Throwable ignored) {}
        }
        marchGuards.clear();
        if (capturedPrisonerActorId != null) {
            SlumsActor pris = actors.remove(capturedPrisonerActorId);
            if (pris != null) {
                if (pris.npc != null && pris.npc.isSpawned() && pris.npc.getEntity() != null) {
                    setNpcGravity(pris.npc.getEntity(), true);
                    setNpcPose(pris.npc.getEntity(), Pose.STANDING, false);
                }
                unseatCleanly(pris);
                releasePoi(pris);
                releaseBunker(pris);
                if (pris.nameplateDisplay != null && pris.nameplateDisplay.isValid()) {
                    try { pris.nameplateDisplay.remove(); } catch (Throwable ignored) {}
                }
                if (pris.npc != null && !pris.isStoryline) {
                    try { pris.npc.destroy(); } catch (Throwable ignored) {}
                }
            }
        }
        SlumsWorldService.closeDoorGate(worldService.getMarchBarracksDoor());
        SlumsWorldService.closeDoorGate(worldService.getMarchExitDoor());
        marchPhase = MarchPhase.IDLE;
        lastMarchEndedAtMs = System.currentTimeMillis();
        marchSegIdx = 0;
        marchSegProgress = 0.0;
        marchTotalDistTraveled = 0.0;
        smoothedMarchForward = null;
        guardSmoothedYaw.clear();
        emergePairIdx = 0;
        marchBootTick = 0;
        resetRaidState();
        nextAutoMarchAtMs = System.currentTimeMillis() + (marchIntervalSec * 1000L);
        releaseAllFromBunkers();
    }

    private void resetRaidState() {
        raidPlannedThisMarch = false;
        raidCompletedThisMarch = false;
        forceRaidNextMarch = false;
        raidTriggerDist = -1.0;
        raidTargetBunker = null;
        raidStagingAnchor = null;
        raidStagingForward = null;
        raidStagingSide = null;
        raidSnitchActorId = null;
        capturedPrisonerActorId = null;
        lastLeadNavMs = 0L;
        lastWingNavMs = 0L;
        lastLeadNavDest = null;
        lastWingNavDest = null;
        exitDoorForward = null;
        raidSubPhaseEndsAtMs = 0L;
        raidSubPhaseStartMs = 0L;
        raidPunishBeat = 0;
        lastRaiderStallCheckMs = 0L;
        lastRaiderPos = null;
        raidPathQueue.clear();
        raidReturnQueue.clear();
    }

    private void tickMarchSchedule(World w, long now) {
        List<MarchPoint> route = worldService.getMarchRoute();
        if (route.size() < 2) {
            if (marchPhase != MarchPhase.IDLE) stopMarch("Route removed");
            return;
        }
        if (marchPhase == MarchPhase.IDLE && now >= nextAutoMarchAtMs) {
            triggerMarchNow();
            return;
        }
        if (marchPhase == MarchPhase.WARNING && now >= marchPhaseEndsAtMs) {
            beginDoorEmerge(w, route, now);
            return;
        }
        if ((marchPhase == MarchPhase.MARCHING || marchPhase == MarchPhase.RAID_APPROACH
                || marchPhase == MarchPhase.RAID_PUNISH || marchPhase == MarchPhase.RAID_REGROUP)
                && now >= marchPhaseEndsAtMs) {
            stopMarch("Safety cap");
        }
    }

    private void beginDoorEmerge(World w, List<MarchPoint> route, long now) {
        for (NPC g : marchGuards) {
            try { g.destroy(); } catch (Throwable ignored) {}
        }
        marchGuards.clear();
        marchSegIdx = 0;
        marchSegProgress = 0.0;
        marchTotalDistTraveled = 0.0;
        smoothedMarchForward = null;
        guardSmoothedYaw.clear();
        emergePairIdx = 0;
        marchBootTick = 0;
        emergeStartMs = now;

        DoorGate entryDoor = worldService.getMarchBarracksDoor();
        if (entryDoor != null) {
            SlumsWorldService.openDoorGate(entryDoor);
        }
        marchPhase = MarchPhase.DOOR_EMERGE;
        nextPairReleaseMs = now;
        marchPhaseEndsAtMs = now + 9500L;
    }

    private void tickMarch20Hz(World w, long now) {
        List<MarchPoint> route = worldService.getMarchRoute();
        if (route.size() < 2) {
            stopMarch("Missing route");
            return;
        }

        MarchPoint p0 = route.get(0);
        MarchPoint p1 = route.get(1);
        Vector initFwd = new Vector(p1.x() - p0.x(), 0, p1.z() - p0.z());
        if (initFwd.lengthSquared() < 0.01) initFwd = new Vector(0, 0, 1);
        initFwd.normalize();
        Vector initSide = new Vector(initFwd.getZ(), 0, -initFwd.getX()).normalize();
        Location lineupAnchor = resolveLineupAnchor(w, route, initFwd);

        if (marchPhase == MarchPhase.DOOR_EMERGE) {
            if (emergePairIdx < 4 && now >= nextPairReleaseMs) {
                spawnEmergePair(w, route, initFwd, initSide, emergePairIdx);
                emergePairIdx++;
                nextPairReleaseMs = now + 650L;
            }
            // Walk guards clear through the open barracks door into single horizontal line (--------)
            alignFormationToAnchor(w, lineupAnchor, initFwd, initSide, 1.15f, true, 0.0);

            DoorGate entryDoor = worldService.getMarchBarracksDoor();
            boolean timedOut = now >= emergeStartMs + 8800L;
            boolean minSettled = emergePairIdx >= 4 && now >= nextPairReleaseMs + 850L;
            if (minSettled && (timedOut || allGuardsClearedDoor(w, entryDoor, lineupAnchor, initFwd))) {
                if (timedOut) {
                    // Rescue any laggard still inside the door threshold before slamming the gate shut
                    snapLaggardsPastDoor(w, entryDoor, lineupAnchor, initFwd, initSide);
                }
                SlumsWorldService.closeDoorGate(entryDoor);
                if (entryDoor != null) {
                    w.playSound(new Location(w, entryDoor.centerX(), entryDoor.centerY(), entryDoor.centerZ()),
                            Sound.BLOCK_IRON_DOOR_CLOSE, 0.75f, 0.75f);
                }
                marchPhase = MarchPhase.LINEUP_HOLD;
                marchPhaseEndsAtMs = now + 1800L;
                if (!marchGuards.isEmpty() && marchGuards.get(0).getEntity() != null) {
                    showBubble(marchGuards.get(0).getEntity(), "&#EF4444&lRank formed! Forward — MARCH!", 2200L);
                }
            }
            return;
        }

        if (marchPhase == MarchPhase.LINEUP_HOLD) {
            alignFormationToAnchor(w, lineupAnchor, initFwd, initSide, 0.9f, true, 0.0);
            if (now >= marchPhaseEndsAtMs) {
                marchPhase = MarchPhase.MARCHING;
                marchPhaseEndsAtMs = now + 150_000L;
                smoothedMarchForward = initFwd.clone();
                marchTotalDistTraveled = 0.0;
                planMarchBunkerRaid(w, route);
                w.playSound(lineupAnchor, Sound.ENTITY_IRON_GOLEM_ATTACK, 0.7f, 0.65f);
            }
            return;
        }

        if (marchPhase == MarchPhase.RAID_APPROACH) {
            tickRaidApproach(w, now);
            return;
        }

        if (marchPhase == MarchPhase.RAID_PUNISH) {
            tickRaidPunish(w, now);
            return;
        }

        if (marchPhase == MarchPhase.RAID_REGROUP) {
            tickRaidRegroup(w, now);
            return;
        }

        if (marchPhase == MarchPhase.EXITING_DOOR) {
            DoorGate exitDoor = worldService.getMarchExitDoor();
            if (exitDoor == null || now >= marchPhaseEndsAtMs) {
                stopMarch("Completed march");
                return;
            }
            Vector fwd = exitDoorForward != null ? exitDoorForward : initFwd;
            if (smoothedMarchForward == null) smoothedMarchForward = fwd.clone();
            smoothedMarchForward = rotateVectorHorizToward(smoothedMarchForward, fwd, 0.095);
            Vector effFwd = smoothedMarchForward.clone();
            Vector exitSide = new Vector(effFwd.getZ(), 0, -effFwd.getX()).normalize();

            double exitGroundY = resolveMarchGroundY(w, exitDoor.centerX(), exitDoor.centerY(), exitDoor.centerZ());
            // Target 7 blocks past exit threshold so even rear row (-4.65m) steps smoothly inside the 2x3 doorway
            Location exitAnchor = new Location(w, exitDoor.centerX(), exitGroundY, exitDoor.centerZ())
                    .add(effFwd.clone().multiply(7.0));
            exitAnchor.setY(resolveMarchGroundY(w, exitAnchor.getX(), exitGroundY, exitAnchor.getZ()));
            alignFormationToAnchor(w, exitAnchor, effFwd, exitSide, (float) (patrolSpeed * 1.15), false, 99.0);
            escortCapturedPrisoner(w, exitAnchor, effFwd, (float) (patrolSpeed * 1.15), now);

            boolean allPast = true;
            for (NPC g : marchGuards) {
                if (g == null || !g.isSpawned() || g.getEntity() == null) continue;
                Location cur = g.getEntity().getLocation();
                double dot = (cur.getX() - exitDoor.centerX()) * effFwd.getX() + (cur.getZ() - exitDoor.centerZ()) * effFwd.getZ();
                if (dot < 1.55) {
                    allPast = false;
                    break;
                }
            }
            if (allPast) {
                stopMarch("Completed march");
            }
            return;
        }

        // Smooth C¹ corner-filleted 20Hz military step along polyline
        if (marchGuards.isEmpty() || route.size() < 2) {
            finishOrEnterExitDoor(w, now);
            return;
        }

        double stepBlocks = 0.105 * patrolSpeed; // crisp synchronized ~2.1 blocks/sec @ 20Hz
        marchTotalDistTraveled += stepBlocks;
        MarchCurveSample sample = sampleSmoothMarchCurve(w, route, marchTotalDistTraveled);
        if (sample == null) {
            finishOrEnterExitDoor(w, now);
            return;
        }

        if (smoothedMarchForward == null) {
            smoothedMarchForward = sample.tangent().clone();
        } else {
            smoothedMarchForward = rotateVectorHorizToward(smoothedMarchForward, sample.tangent(), 0.09);
        }
        Vector forward = smoothedMarchForward.clone();
        Vector side = new Vector(forward.getZ(), 0, -forward.getX()).normalize();
        Location anchor = sample.anchor();

        // Advance out in single horizontal line (--------), then peel pair-by-pair mid-walk into 2x4 (-- / -- / -- / --)
        alignFormationToAnchor(w, anchor, forward, side, (float) (patrolSpeed * 1.05), false, marchTotalDistTraveled);
        escortCapturedPrisoner(w, anchor, forward, (float) (patrolSpeed * 1.10), now);

        if (raidPlannedThisMarch && !raidCompletedThisMarch && raidTargetBunker != null
                && marchTotalDistTraveled >= raidTriggerDist) {
            if (isValidFlatSquadPocket(w, anchor, forward, side, marchTotalDistTraveled)) {
                beginBunkerRaid(w, anchor, forward, side, now);
                return;
            } else {
                // Keep advancing briefly until all 8 guards stand on solid flat blocks (never mid-air)
                raidTriggerDist = marchTotalDistTraveled + 0.65;
            }
        }

        if ((++marchBootTick % 11) == 0 && !marchGuards.isEmpty() && marchGuards.get(0).getEntity() != null) {
            w.playSound(marchGuards.get(0).getEntity().getLocation(), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.35f, 0.65f);
        }
        if (now - lastMarchGuardChatMs >= 7500L && !marchGuards.isEmpty() && marchGuards.get(0).getEntity() != null) {
            lastMarchGuardChatMs = now;
            showBubble(marchGuards.get(0).getEntity(), LINES_MARCH_GUARD.get(ThreadLocalRandom.current().nextInt(LINES_MARCH_GUARD.size())), 2600L);
        }
    }

    private Location resolveLineupAnchor(World w, List<MarchPoint> route, Vector initFwd) {
        MarchPoint p0 = route.get(0);
        Location anchor = new Location(w, p0.x(), p0.y(), p0.z());
        DoorGate entryDoor = worldService.getMarchBarracksDoor();
        if (entryDoor != null) {
            double dx = anchor.getX() - entryDoor.centerX();
            double dz = anchor.getZ() - entryDoor.centerZ();
            double dotFwd = dx * initFwd.getX() + dz * initFwd.getZ();
            if (dotFwd < 2.2) {
                anchor = new Location(w, entryDoor.centerX(), entryDoor.centerY(), entryDoor.centerZ())
                        .add(initFwd.clone().multiply(2.4));
                anchor.setY(NpcNavHelper.findWalkableY(w, anchor.getBlockX(), (int) Math.round(p0.y()), anchor.getBlockZ(), 3));
            }
        }
        return anchor;
    }

    private boolean allGuardsClearedDoor(World w, @Nullable DoorGate door, Location lineupAnchor, Vector initFwd) {
        if (marchGuards.size() < 8) return false;
        if (door == null) {
            for (NPC g : marchGuards) {
                if (g == null || !g.isSpawned() || g.getEntity() == null) return false;
                if (g.getEntity().getLocation().distanceSquared(lineupAnchor) > 3.2 * 3.2) return false;
            }
            return true;
        }
        Location doorCenter = new Location(w, door.centerX(), door.centerY(), door.centerZ());
        for (NPC g : marchGuards) {
            if (g == null || !g.isSpawned() || g.getEntity() == null) return false;
            Location loc = g.getEntity().getLocation();
            double dotFwd = (loc.getX() - doorCenter.getX()) * initFwd.getX()
                    + (loc.getZ() - doorCenter.getZ()) * initFwd.getZ();
            // Clear only once strictly past the gate plane and at least 1.6m away from door frame blocks
            boolean pastPlane = dotFwd >= 1.45 && loc.distanceSquared(doorCenter) >= 1.65 * 1.65;
            if (!pastPlane) return false;
        }
        return true;
    }

    private void snapLaggardsPastDoor(World w, @Nullable DoorGate door, Location lineupAnchor, Vector initFwd, Vector initSide) {
        Location doorCenter = door != null ? new Location(w, door.centerX(), door.centerY(), door.centerZ()) : null;
        for (int i = 0; i < marchGuards.size(); i++) {
            NPC g = marchGuards.get(i);
            if (g == null || !g.isSpawned() || g.getEntity() == null) continue;
            Location cur = g.getEntity().getLocation();
            boolean behindDoor = doorCenter != null && ((cur.getX() - doorCenter.getX()) * initFwd.getX()
                    + (cur.getZ() - doorCenter.getZ()) * initFwd.getZ() < 1.35 || cur.distanceSquared(doorCenter) < 1.5 * 1.5);
            if (behindDoor || cur.distanceSquared(lineupAnchor) > 4.5 * 4.5) {
                Location slot = computeGuardFormationSlot(w, i, lineupAnchor, initFwd, initSide, 0.0);
                try { g.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
                g.teleport(slot, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN);
            }
        }
    }

    private Location computeGuardFormationSlot(World w, int idx, Location anchor, Vector forward, Vector side, double distTraveled) {
        int row = idx / 2;
        int col = idx % 2;
        double sign = (col == 0 ? -1.0 : 1.0);
        // Horizontal 8-wide single line (--------): center pair ±0.74, next ±1.52, next ±2.30, outer ±3.08
        double lineLat = sign * (0.74 + row * 0.78);
        double colLat = sign * 0.78;
        double colBack = -1.55 * row;

        // Peel smoothly from horizontal -------- into 2x4 (-- / -- / -- / --) after clearing initial 2.2+ blocks
        double peelT;
        if (row == 0 || distTraveled <= 0.0) {
            peelT = 0.0;
        } else {
            double peelStart = 2.0 + row * 1.45;
            double raw = Math.max(0.0, Math.min(1.0, (distTraveled - peelStart) / 2.3));
            peelT = raw * raw * (3.0 - 2.0 * raw);
        }
        double latOffset = lineLat + (colLat - lineLat) * peelT;
        double backOffset = colBack * peelT;

        Location slot = anchor.clone()
                .add(forward.clone().multiply(backOffset))
                .add(side.clone().multiply(latOffset));
        double anchorFloorY = resolveMarchGroundY(w, anchor.getX(), anchor.getY(), anchor.getZ());
        double slotY = resolveMarchGroundY(w, slot.getX(), anchorFloorY, slot.getZ());
        slot.setY(slotY);

        // Obstacle-safe lateral compression & slight step dodge so wing guards never ride fences/banners or float mid-air
        if (hasGuardBodyObstruction(w, slot.getX(), slotY, slot.getZ()) || Math.abs(slotY - anchorFloorY) > 1.05) {
            double[] latFactors = {0.75, 0.50, 0.25, 0.0};
            double[] backTweaks = {0.0, 0.38, -0.38};
            outerSearch:
            for (double bt : backTweaks) {
                for (double lf : latFactors) {
                    Location cand = anchor.clone()
                            .add(forward.clone().multiply(backOffset + bt))
                            .add(side.clone().multiply(latOffset * lf));
                    double cy = resolveMarchGroundY(w, cand.getX(), anchorFloorY, cand.getZ());
                    if (Math.abs(cy - anchorFloorY) <= 1.05 && !hasGuardBodyObstruction(w, cand.getX(), cy, cand.getZ())) {
                        cand.setY(cy);
                        slot = cand;
                        break outerSearch;
                    }
                }
            }
        }
        slot.setDirection(forward);
        return slot;
    }

    private void finishOrEnterExitDoor(World w, long now) {
        DoorGate exitDoor = worldService.getMarchExitDoor();
        if (exitDoor != null) {
            SlumsWorldService.openDoorGate(exitDoor);
            List<MarchPoint> route = worldService.getMarchRoute();
            Vector dir = null;
            if (route.size() >= 2) {
                MarchPoint last = route.get(route.size() - 1);
                dir = new Vector(exitDoor.centerX() - last.x(), 0, exitDoor.centerZ() - last.z());
            }
            if (dir == null || dir.lengthSquared() < 0.04) {
                double rad = Math.toRadians(exitDoor.exitYaw());
                dir = new Vector(-Math.sin(rad), 0, Math.cos(rad));
            }
            if (dir.lengthSquared() < 0.01) dir = new Vector(0, 0, 1);
            this.exitDoorForward = dir.normalize();
            marchPhase = MarchPhase.EXITING_DOOR;
            marchPhaseEndsAtMs = now + 8500L;
        } else {
            stopMarch("Completed march");
        }
    }

    private void alignFormationToAnchor(World w, Location anchor, Vector forward, Vector side, float navSpeed, boolean snapHold, double distTraveled) {
        alignFormationSubsetToAnchor(w, 0, marchGuards.size(), anchor, forward, side, navSpeed, snapHold, distTraveled);
    }

    private void alignFormationSubsetToAnchor(World w, int startIdx, int endIdx, Location anchor, Vector forward, Vector side,
                                              float navSpeed, boolean snapHold, double distTraveled) {
        int hi = Math.min(endIdx, marchGuards.size());
        for (int i = Math.max(0, startIdx); i < hi; i++) {
            NPC g = marchGuards.get(i);
            if (g == null || !g.isSpawned() || g.getEntity() == null) continue;
            // Prevent Citizens pathfinding from fighting kinematic formation control or jumping onto obstacles
            if (g.getNavigator().isNavigating()) {
                g.getNavigator().cancelNavigation();
            }

            Location slot = computeGuardFormationSlot(w, i, anchor, forward, side, distTraveled);
            Entity ent = g.getEntity();
            Location cur = ent.getLocation();

            float targetYaw = slot.getYaw();
            float prevYaw = guardSmoothedYaw.getOrDefault(ent.getUniqueId(), cur.getYaw());
            float smoothYaw = stepAngleDeg(prevYaw, targetYaw, snapHold ? 15f : 11.5f);
            guardSmoothedYaw.put(ent.getUniqueId(), smoothYaw);

            double dx = slot.getX() - cur.getX();
            double dz = slot.getZ() - cur.getZ();
            double distSq = dx * dx + dz * dz;
            double dy = slot.getY() - cur.getY();

            if (distSq > 3.2 * 3.2) {
                NpcNavHelper.stepBriskToward(g, slot, 0.34);
                ent.setRotation(smoothYaw, 0f);
                continue;
            }

            if (snapHold && distSq < 0.035 && Math.abs(dy) < 0.15) {
                ent.setVelocity(new Vector(0, Math.min(0, Math.max(-0.15, dy * 0.4)), 0));
                ent.setRotation(smoothYaw, 0f);
                continue;
            }

            // Smooth horizontal glide toward exact formation slot
            double gain = snapHold ? 0.36 : 0.44;
            double maxHoriz = Math.max(0.18, Math.min(0.28, 0.22 * Math.max(0.85, navSpeed)));
            double vx = Math.max(-maxHoriz, Math.min(maxHoriz, dx * gain));
            double vz = Math.max(-maxHoriz, Math.min(maxHoriz, dz * gain));

            // Strict floor-hugging Y steering (eliminates floating mid-air & crate-hopping)
            double vy;
            if (dy < -0.75 && isAirColumnBelow(w, cur)) {
                Location snapDown = cur.clone();
                snapDown.setY(slot.getY());
                snapDown.setYaw(smoothYaw);
                snapDown.setPitch(0f);
                g.teleport(snapDown, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN);
                vy = 0.0;
            } else if (dy < -0.10) {
                vy = Math.max(-0.34, Math.min(-0.08, dy * 0.55));
            } else if (dy > 0.56 && dy <= 1.15 && Math.abs(ent.getVelocity().getY()) < 0.08) {
                // Controlled single-block step-up without overshooting
                vy = 0.36;
            } else if (dy > 0.05) {
                vy = Math.min(0.24, dy * 0.65);
            } else {
                vy = dy * 0.35;
            }

            ent.setVelocity(new Vector(vx, vy, vz));
            ent.setRotation(smoothYaw, 0f);
        }
    }

    private record MarchCurveSample(Location anchor, Vector tangent) {}

    private @Nullable MarchCurveSample sampleSmoothMarchCurve(World w, List<MarchPoint> route, double distAlong) {
        int n = route.size();
        if (n < 2) return null;

        double[] cum = new double[n];
        for (int i = 1; i < n; i++) {
            MarchPoint p0 = route.get(i - 1);
            MarchPoint p1 = route.get(i);
            cum[i] = cum[i - 1] + Math.max(0.5, Math.sqrt(
                    Math.pow(p1.x() - p0.x(), 2) + Math.pow(p1.y() - p0.y(), 2) + Math.pow(p1.z() - p0.z(), 2)));
        }
        double total = cum[n - 1];
        if (distAlong >= total) return null;
        double d = Math.max(0.0, distAlong);

        int seg = 0;
        while (seg < n - 2 && d > cum[seg + 1]) {
            seg++;
        }
        double d0 = cum[seg];
        double d1 = cum[seg + 1];
        double segLen = Math.max(0.5, d1 - d0);
        double sFromStart = d - d0;
        double sToEnd = d1 - d;

        MarchPoint aPt = route.get(seg);
        MarchPoint bPt = route.get(seg + 1);

        double rIn = (seg > 0) ? Math.min(2.6, Math.min(cum[seg] - cum[seg - 1], segLen) * 0.42) : 0.0;
        double rOut = (seg + 1 < n - 1) ? Math.min(2.6, Math.min(segLen, cum[seg + 2] - cum[seg + 1]) * 0.42) : 0.0;

        if (rIn > 0.25 && sFromStart < rIn) {
            return evalCornerBezier(w, route.get(seg - 1), aPt, bPt, rIn, 0.5 + 0.5 * (sFromStart / rIn));
        }
        if (rOut > 0.25 && sToEnd < rOut) {
            return evalCornerBezier(w, aPt, bPt, route.get(seg + 2), rOut, 0.5 * (1.0 - (sToEnd / rOut)));
        }

        double t = Math.max(0.0, Math.min(1.0, sFromStart / segLen));
        double ax = aPt.x() + (bPt.x() - aPt.x()) * t;
        double ay = aPt.y() + (bPt.y() - aPt.y()) * t;
        double az = aPt.z() + (bPt.z() - aPt.z()) * t;
        Vector tan = new Vector(bPt.x() - aPt.x(), 0, bPt.z() - aPt.z());
        if (tan.lengthSquared() < 1e-4) tan = new Vector(0, 0, 1);
        return new MarchCurveSample(new Location(w, ax, ay, az), tan.normalize());
    }

    private static MarchCurveSample evalCornerBezier(World w, MarchPoint pPrev, MarchPoint pCorner, MarchPoint pNext,
                                                     double radius, double u) {
        Vector inDir = new Vector(pCorner.x() - pPrev.x(), pCorner.y() - pPrev.y(), pCorner.z() - pPrev.z());
        Vector outDir = new Vector(pNext.x() - pCorner.x(), pNext.y() - pCorner.y(), pNext.z() - pCorner.z());
        if (inDir.lengthSquared() < 1e-4) inDir = new Vector(0, 0, 1);
        else inDir.normalize();
        if (outDir.lengthSquared() < 1e-4) outDir = inDir.clone();
        else outDir.normalize();

        Vector cVec = new Vector(pCorner.x(), pCorner.y(), pCorner.z());
        Vector aVec = cVec.clone().subtract(inDir.clone().multiply(radius));
        Vector bVec = cVec.clone().add(outDir.clone().multiply(radius));

        double om = 1.0 - u;
        double px = om * om * aVec.getX() + 2.0 * om * u * cVec.getX() + u * u * bVec.getX();
        double py = om * om * aVec.getY() + 2.0 * om * u * cVec.getY() + u * u * bVec.getY();
        double pz = om * om * aVec.getZ() + 2.0 * om * u * cVec.getZ() + u * u * bVec.getZ();

        double tx = 2.0 * om * (cVec.getX() - aVec.getX()) + 2.0 * u * (bVec.getX() - cVec.getX());
        double tz = 2.0 * om * (cVec.getZ() - aVec.getZ()) + 2.0 * u * (bVec.getZ() - cVec.getZ());
        Vector tan = new Vector(tx, 0, tz);
        if (tan.lengthSquared() < 1e-4) tan = new Vector(outDir.getX(), 0, outDir.getZ());
        if (tan.lengthSquared() < 1e-4) tan = new Vector(0, 0, 1);
        return new MarchCurveSample(new Location(w, px, py, pz), tan.normalize());
    }

    private static Vector rotateVectorHorizToward(Vector cur, Vector target, double maxRad) {
        Vector a = new Vector(cur.getX(), 0, cur.getZ());
        Vector b = new Vector(target.getX(), 0, target.getZ());
        if (b.lengthSquared() < 1e-4) return a.lengthSquared() > 1e-4 ? a.normalize() : new Vector(0, 0, 1);
        b.normalize();
        if (a.lengthSquared() < 1e-4) return b;
        a.normalize();
        double curAng = Math.atan2(a.getZ(), a.getX());
        double tgtAng = Math.atan2(b.getZ(), b.getX());
        double diff = tgtAng - curAng;
        while (diff > Math.PI) diff -= 2.0 * Math.PI;
        while (diff < -Math.PI) diff += 2.0 * Math.PI;
        double step = Math.max(-maxRad, Math.min(maxRad, diff));
        double next = curAng + step;
        return new Vector(Math.cos(next), 0, Math.sin(next)).normalize();
    }

    private static float stepAngleDeg(float current, float target, float maxDeg) {
        float diff = ((target - current + 540f) % 360f) - 180f;
        float clamped = Math.max(-maxDeg, Math.min(maxDeg, diff));
        return current + clamped;
    }

    private static double resolveMarchGroundY(World w, double x, double refY, double z) {
        if (w == null) return refY;
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int centerBy = (int) Math.round(refY);
        double bestY = Double.NaN;
        double bestDiff = Double.MAX_VALUE;

        for (int by = centerBy + 1; by >= centerBy - 2; by--) {
            Block floor = w.getBlockAt(bx, by - 1, bz);
            if (!isValidMarchFloorBlock(floor)) continue;
            Block feet = w.getBlockAt(bx, by, bz);
            Block head = w.getBlockAt(bx, by + 1, bz);
            if (isBlockingMarchBodyBlock(feet) || isBlockingMarchBodyBlock(head)) continue;

            double topY = by;
            Collection<BoundingBox> boxes = floor.getCollisionShape().getBoundingBoxes();
            if (!boxes.isEmpty()) {
                double maxLocal = 0.0;
                for (BoundingBox bb : boxes) {
                    if (bb.getMaxY() > maxLocal) maxLocal = bb.getMaxY();
                }
                topY = (by - 1) + maxLocal;
            }
            if (topY < refY - 1.35 || topY > refY + 0.95) continue;
            double diff = Math.abs(topY - refY);
            if (diff < bestDiff) {
                bestDiff = diff;
                bestY = topY;
            }
        }
        return Double.isNaN(bestY) ? refY : bestY;
    }

    private static boolean isValidMarchFloorBlock(Block block) {
        if (block == null || block.isPassable()) return false;
        Material m = block.getType();
        if (!m.isSolid() || m == Material.BARRIER || m == Material.STRUCTURE_VOID) return false;
        String name = m.name();
        if (name.contains("FENCE") || name.contains("WALL") || name.contains("BANNER")
                || name.contains("LEAVES") || name.contains("TRAPDOOR") || name.contains("DOOR")
                || name.contains("GLASS_PANE") || name.contains("IRON_BARS") || name.contains("LADDER")
                || name.contains("CARPET") || name.contains("LANTERN") || name.contains("TORCH")
                || name.contains("CANDLE") || name.contains("CAULDRON") || name.contains("CHEST")
                || name.contains("BARREL") || name.contains("CAMPFIRE")) {
            return false;
        }
        return !block.getCollisionShape().getBoundingBoxes().isEmpty();
    }

    private static boolean isBlockingMarchBodyBlock(Block block) {
        if (block == null || block.isEmpty() || block.isPassable()) return false;
        Material m = block.getType();
        if (!m.isSolid()) return false;
        String name = m.name();
        if (name.contains("BANNER") || name.contains("SIGN") || name.contains("CARPET")
                || name.contains("TORCH") || name.contains("CANDLE") || name.contains("FLOWER")) {
            return false;
        }
        return !block.getCollisionShape().getBoundingBoxes().isEmpty();
    }

    private static boolean hasGuardBodyObstruction(World w, double x, double groundY, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int baseY = (int) Math.floor(groundY + 0.25);
        return isBlockingMarchBodyBlock(w.getBlockAt(bx, baseY, bz))
                || isBlockingMarchBodyBlock(w.getBlockAt(bx, baseY + 1, bz));
    }

    private static boolean isAirColumnBelow(World w, Location cur) {
        int bx = cur.getBlockX();
        int bz = cur.getBlockZ();
        int yFeet = (int) Math.floor(cur.getY() - 0.15);
        return !isValidMarchFloorBlock(w.getBlockAt(bx, yFeet, bz));
    }

    // =========================================================================
    // Dynamic Mid-March Imperial Bunker Raid & Snitch Punishment
    // =========================================================================

    private void planMarchBunkerRaid(World w, List<MarchPoint> route) {
        raidPlannedThisMarch = false;
        raidCompletedThisMarch = false;
        raidTargetBunker = null;
        raidTriggerDist = -1.0;

        List<BunkerSpot> bunkers = worldService.getBunkers();
        if (bunkers.isEmpty() || route.size() < 2) return;
        if (!forceRaidNextMarch && ThreadLocalRandom.current().nextInt(100) >= 75) return;

        double[] cumDist = new double[route.size()];
        for (int i = 1; i < route.size(); i++) {
            MarchPoint a = route.get(i - 1);
            MarchPoint b = route.get(i);
            cumDist[i] = cumDist[i - 1] + Math.sqrt(
                    Math.pow(b.x() - a.x(), 2) + Math.pow(b.y() - a.y(), 2) + Math.pow(b.z() - a.z(), 2));
        }
        double totalLen = cumDist[route.size() - 1];
        if (totalLen < 12.0) return;

        double minTrigger = Math.max(6.0, totalLen * 0.18);
        double maxTrigger = totalLen * 0.82;

        BunkerSpot bestBunker = null;
        double bestDistAlong = -1.0;
        double bestScore = Double.MAX_VALUE;

        for (BunkerSpot b : bunkers) {
            if (b.y() >= 135.0) continue; // street-accessible bunkers only for ground platoon

            // Locate nearest point along march polyline within mid-march band
            double closestDistSq = Double.MAX_VALUE;
            double closestAlong = -1.0;
            Location closestAnchor = null;
            Vector closestFwd = null;

            for (int seg = 0; seg < route.size() - 1; seg++) {
                MarchPoint p0 = route.get(seg);
                MarchPoint p1 = route.get(seg + 1);
                double sx = p1.x() - p0.x(), sz = p1.z() - p0.z();
                double lenSq = sx * sx + sz * sz;
                if (lenSq < 0.01) continue;
                double t = Math.max(0.0, Math.min(1.0, ((b.x() - p0.x()) * sx + (b.z() - p0.z()) * sz) / lenSq));
                double ax = p0.x() + sx * t;
                double ay = p0.y() + (p1.y() - p0.y()) * t;
                double az = p0.z() + sz * t;
                double segLen = cumDist[seg + 1] - cumDist[seg];
                double along = cumDist[seg] + segLen * t;
                if (along < minTrigger || along > maxTrigger) continue;

                double dSq = Math.pow(b.x() - ax, 2) + Math.pow(b.z() - az, 2);
                if (dSq < closestDistSq) {
                    closestDistSq = dSq;
                    closestAlong = along;
                    closestAnchor = new Location(w, ax, ay, az);
                    closestFwd = new Vector(sx, 0, sz).normalize();
                }
            }

            if (closestAnchor == null || closestDistSq > 26.0 * 26.0) continue;
            Vector side = new Vector(closestFwd.getZ(), 0, -closestFwd.getX()).normalize();
            if (!isValidFlatSquadPocket(w, closestAnchor, closestFwd, side, closestAlong)) continue;

            boolean hasOccupiedCommoner = hasCommonerClaimingBunker(b.id());
            double score = Math.sqrt(closestDistSq) - (hasOccupiedCommoner ? 40.0 : 0.0)
                    + ThreadLocalRandom.current().nextDouble(0.0, 9.0);
            if (score < bestScore) {
                bestScore = score;
                bestBunker = b;
                bestDistAlong = closestAlong;
            }
        }

        if (bestBunker != null && bestDistAlong > 0.0) {
            raidTargetBunker = bestBunker;
            raidTriggerDist = bestDistAlong;
            raidPlannedThisMarch = true;
        }
    }

    private boolean hasCommonerClaimingBunker(String bunkerId) {
        for (SlumsActor a : actors.values()) {
            if (a.role == ActorRole.COMMONER && a.claimedBunker != null && a.claimedBunker.id().equalsIgnoreCase(bunkerId)) {
                return true;
            }
        }
        return false;
    }

    private boolean isValidFlatSquadPocket(World w, Location anchor, Vector forward, Vector side, double distTraveled) {
        int count = Math.min(8, Math.max(2, marchGuards.size()));
        double baseY = NpcNavHelper.findWalkableY(w, anchor.getBlockX(), anchor.getBlockY(), anchor.getBlockZ(), 2);
        for (int i = 0; i < count; i++) {
            Location slot = computeGuardFormationSlot(w, i, anchor, forward, side, distTraveled);
            if (Math.abs(slot.getY() - baseY) > 1.0) return false;
            int bx = slot.getBlockX();
            int by = (int) Math.floor(slot.getY());
            int bz = slot.getBlockZ();
            Material below = w.getBlockAt(bx, by - 1, bz).getType();
            if (!below.isSolid() || below.name().contains("FENCE") || below.name().contains("WALL")
                    || below == Material.BARRIER || below == Material.STRUCTURE_VOID) {
                return false;
            }
            if (!NpcLearningBrain.isCleanOpenSpot(slot) || NpcLearningBrain.isTrappedInGeometry(slot)) {
                return false;
            }
        }
        return true;
    }

    private void beginBunkerRaid(World w, Location anchor, Vector forward, Vector side, long now) {
        if (raidTargetBunker == null || marchGuards.size() < 2) return;
        raidStagingAnchor = anchor.clone();
        raidStagingForward = forward.clone();
        raidStagingSide = side.clone();
        raidPathQueue.clear();
        raidReturnQueue.clear();

        Location bunkerLoc = new Location(w, raidTargetBunker.x(), raidTargetBunker.y(), raidTargetBunker.z(),
                raidTargetBunker.yaw(), 0f);
        Location leadLoc = marchGuards.get(0).isSpawned() && marchGuards.get(0).getEntity() != null
                ? marchGuards.get(0).getEntity().getLocation()
                : anchor.clone();

        List<Location> planned = learningBrain.computeSafestPath(leadLoc, bunkerLoc);
        if (!planned.isEmpty()) {
            raidPathQueue.addAll(planned);
        } else {
            raidPathQueue.add(bunkerLoc);
        }

        // Select or bring a Commoner snitch into the bunker for confrontation
        SlumsActor snitch = pickOrAssignRaidSnitch(w, raidTargetBunker, bunkerLoc, now);
        raidSnitchActorId = snitch != null ? snitch.id : null;

        marchPhase = MarchPhase.RAID_APPROACH;
        raidSubPhaseStartMs = now;
        raidSubPhaseEndsAtMs = now + 12_000L;
        lastRaiderStallCheckMs = now;
        lastRaiderPos = leadLoc.clone();

        if (marchGuards.get(0).getEntity() != null) {
            showBubble(marchGuards.get(0).getEntity(), "&#EF4444&lSquad, HALT! Search that bunker!", 3400L);
        }
        w.playSound(anchor, Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.55f);
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(anchor) <= 45.0 * 45.0) {
                DCMessage.sendWarning(p, "The &#FFFFFFImperial Squad &#FDE047halted near a shelter to inspect a suspected snitch!");
            }
        }
    }

    private @Nullable SlumsActor pickOrAssignRaidSnitch(World w, BunkerSpot bunker, Location bunkerLoc, long now) {
        SlumsActor best = null;
        double bestDistSq = Double.MAX_VALUE;

        // 1. Prefer any Commoner already occupying or fleeing to this bunker
        for (SlumsActor a : actors.values()) {
            if (a.isStoryline || a.npc == null || !a.npc.isSpawned() || a.npc.getEntity() == null) continue;
            if (a.claimedBunker != null && a.claimedBunker.id().equalsIgnoreCase(bunker.id())) {
                if (a.role == ActorRole.COMMONER) return a;
                best = a;
            }
        }
        if (best != null) return best;

        // 2. Otherwise pick nearest ground-tier Commoner (fallback Beggar) & route them into the target bunker
        for (SlumsActor a : actors.values()) {
            if (a.isStoryline || a.npc == null || !a.npc.isSpawned() || a.npc.getEntity() == null) continue;
            Location cur = a.npc.getEntity().getLocation();
            if (cur.getY() >= 135.5) continue;
            double dSq = cur.distanceSquared(bunkerLoc);
            if (a.role == ActorRole.COMMONER) dSq *= 0.4;
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = a;
            }
        }
        if (best != null && best.npc != null && best.npc.getEntity() != null) {
            setNpcGravity(best.npc.getEntity(), true);
            unseatCleanly(best);
            releasePoi(best);
            releaseBunker(best);
            best.activeLadder = null;
            best.ladderStepTicks = 0;
            best.fleeStallStrikes = 0;
            int slotIdx = bunkerOccupants.merge(bunker.id(), 1, Integer::sum) - 1;
            best.claimedBunker = bunker;
            best.bunkerSlotIndex = slotIdx;
            Location slotGoal = computeBunkerSlotLocation(w, bunker, slotIdx);
            best.pendingFleeGoal = slotGoal;
            assignPlannedRoute(best, best.npc.getEntity().getLocation(), slotGoal);
            best.state = AiState.FLEEING_BUNKER;
            best.stateEndsAtMs = now + 10_000L;
            best.nextFleeRerouteAtMs = now + 7_500L;
        }
        return best;
    }

    private void driveRaidGuardNav(NPC guard, Location goal, float speed, long now, boolean isLead) {
        if (guard == null || !guard.isSpawned() || guard.getEntity() == null || goal == null) return;
        long lastAt = isLead ? lastLeadNavMs : lastWingNavMs;
        Location prevDest = isLead ? lastLeadNavDest : lastWingNavDest;
        boolean goalMoved = prevDest == null || !prevDest.getWorld().equals(goal.getWorld())
                || prevDest.distanceSquared(goal) > 1.25 * 1.25;
        if (!guard.getNavigator().isNavigating() || goalMoved || (now - lastAt >= 420L)) {
            if (isLead) {
                lastLeadNavMs = now;
                lastLeadNavDest = goal.clone();
            } else {
                lastWingNavMs = now;
                lastWingNavDest = goal.clone();
            }
            NpcNavHelper.navigateSegmented(guard, goal, speed);
        }
    }

    private void escortCapturedPrisoner(World w, Location anchor, Vector forward, float speed, long now) {
        if (capturedPrisonerActorId == null) return;
        SlumsActor pris = actors.get(capturedPrisonerActorId);
        if (pris == null || pris.npc == null || !pris.npc.isSpawned() || pris.npc.getEntity() == null) return;
        Entity ent = pris.npc.getEntity();
        if (pris.npc.getNavigator().isNavigating()) {
            pris.npc.getNavigator().cancelNavigation();
        }
        setNpcSneaking(ent, false);
        setNpcGravity(ent, false);
        setNpcPose(ent, Pose.SWIMMING, true);
        ent.setFallDistance(0f);

        // Compute horizontal carry center directly over the shoulders of the central 2x2 guards (rows 1 & 2 -> indices 2..5)
        double sumX = 0.0, sumY = 0.0, sumZ = 0.0;
        int carriers = 0;
        if (marchPhase == MarchPhase.RAID_REGROUP && marchGuards.size() >= 2) {
            for (int idx = 0; idx < 2; idx++) {
                NPC g = marchGuards.get(idx);
                if (g != null && g.isSpawned() && g.getEntity() != null) {
                    Location gl = g.getEntity().getLocation();
                    sumX += gl.getX();
                    sumY += gl.getY();
                    sumZ += gl.getZ();
                    carriers++;
                }
            }
        } else if (marchGuards.size() >= 6) {
            for (int idx = 2; idx <= 5; idx++) {
                NPC g = marchGuards.get(idx);
                if (g != null && g.isSpawned() && g.getEntity() != null) {
                    Location gl = g.getEntity().getLocation();
                    sumX += gl.getX();
                    sumY += gl.getY();
                    sumZ += gl.getZ();
                    carriers++;
                }
            }
        }

        double carryX, baseFloorY, carryZ;
        if (carriers > 0) {
            carryX = sumX / carriers;
            baseFloorY = sumY / carriers;
            carryZ = sumZ / carriers;
        } else {
            Location center = anchor.clone().add(forward.clone().multiply(-2.325));
            carryX = center.getX();
            baseFloorY = resolveMarchGroundY(w, carryX, anchor.getY(), center.getZ());
            carryZ = center.getZ();
        }

        double bob = 0.032 * Math.sin(marchBootTick * 0.45);
        double idealCarryY = baseFloorY + 1.52 + bob;
        double safeCarryY = clampToCeilingClearance(w, carryX, baseFloorY, carryZ, idealCarryY);

        Location carryLoc = new Location(w, carryX, safeCarryY, carryZ);
        carryLoc.setDirection(forward);

        double distSq = ent.getLocation().distanceSquared(carryLoc);
        if (distSq > 2.2 * 2.2) {
            pris.npc.teleport(carryLoc, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN);
            ent.setVelocity(new Vector(0, 0, 0));
        } else {
            Vector vel = carryLoc.toVector().subtract(ent.getLocation().toVector()).multiply(0.58);
            double len = vel.length();
            if (len > 0.48) vel.multiply(0.48 / len);
            ent.setVelocity(vel);
        }
        ent.setRotation(carryLoc.getYaw(), 0f);
    }

    private static double clampToCeilingClearance(World w, double x, double floorY, double z, double desiredY) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int startCheck = (int) Math.floor(floorY) + 2;
        int endCheck = (int) Math.floor(floorY) + 4;
        for (int by = startCheck; by <= endCheck; by++) {
            Block b = w.getBlockAt(bx, by, bz);
            if (isBlockingMarchBodyBlock(b)) {
                return Math.min(desiredY, by - 0.62);
            }
        }
        return desiredY;
    }

    private static void setNpcPose(Entity ent, Pose pose, boolean fixed) {
        if (ent instanceof Player p) {
            try {
                if (p.getPose() != pose) p.setPose(pose, fixed);
            } catch (Throwable ignored) {}
        } else if (ent instanceof LivingEntity le) {
            try {
                if (pose == Pose.SWIMMING) le.setSwimming(true);
                else if (pose == Pose.STANDING) le.setSwimming(false);
                le.setPose(pose, fixed);
            } catch (Throwable ignored) {}
        }
    }

    private void tickRaidApproach(World w, long now) {
        if (raidTargetBunker == null || raidStagingAnchor == null || raidStagingForward == null || raidStagingSide == null
                || marchGuards.size() < 2) {
            raidCompletedThisMarch = true;
            marchPhase = MarchPhase.MARCHING;
            return;
        }
        // Rear 6 guards hold clean perimeter on flat street pocket
        alignFormationSubsetToAnchor(w, 2, marchGuards.size(), raidStagingAnchor, raidStagingForward, raidStagingSide,
                0.9f, true, marchTotalDistTraveled);

        Location bunkerLoc = new Location(w, raidTargetBunker.x(), raidTargetBunker.y(), raidTargetBunker.z());
        Location hop = raidPathQueue.peekFirst();
        if (hop == null) hop = bunkerLoc;

        NPC lead = marchGuards.get(0);
        NPC wing = marchGuards.get(1);
        Entity leadEnt = lead.isSpawned() ? lead.getEntity() : null;
        Entity wingEnt = wing.isSpawned() ? wing.getEntity() : null;

        if (leadEnt != null) {
            if (leadEnt.getLocation().distanceSquared(hop) <= 2.2 * 2.2) {
                learningBrain.recordSafeTraversal(leadEnt.getLocation());
                if (!raidPathQueue.isEmpty()) raidPathQueue.pollFirst();
                hop = raidPathQueue.peekFirst();
                if (hop == null) hop = bunkerLoc;
            }
            boolean finalHop = raidPathQueue.isEmpty() || hop.distanceSquared(bunkerLoc) <= 9.0;
            Location leadGoal = finalHop
                    ? computeAttackFlankSlot(w, bunkerLoc, leadEnt.getLocation(), 0, 2, 1.45)
                    : offsetAlongside(bunkerLoc, hop, -0.85);
            Location wingGoal = finalHop
                    ? computeAttackFlankSlot(w, bunkerLoc, wingEnt != null ? wingEnt.getLocation() : leadEnt.getLocation(), 1, 2, 1.45)
                    : offsetAlongside(bunkerLoc, hop, 0.85);
            driveRaidGuardNav(lead, leadGoal, (float) (patrolSpeed * 1.15), now, true);
            driveRaidGuardNav(wing, wingGoal, (float) (patrolSpeed * 1.15), now, false);

            if (now - lastRaiderStallCheckMs >= 1100L) {
                if (lastRaiderPos != null && leadEnt.getWorld().equals(lastRaiderPos.getWorld())
                        && leadEnt.getLocation().distanceSquared(lastRaiderPos) < 0.09
                        && leadEnt.getLocation().distanceSquared(leadGoal) > 2.2 * 2.2) {
                    NpcNavHelper.stepBriskToward(lead, leadGoal, 0.45);
                    if (wingEnt != null) NpcNavHelper.stepBriskToward(wing, wingGoal, 0.45);
                }
                lastRaiderStallCheckMs = now;
                lastRaiderPos = leadEnt.getLocation().clone();
            }

            if (leadEnt.getLocation().distanceSquared(bunkerLoc) <= 2.9 * 2.9 || now >= raidSubPhaseEndsAtMs) {
                enterRaidPunish(w, bunkerLoc, now);
                return;
            }
        } else if (now >= raidSubPhaseEndsAtMs) {
            enterRaidPunish(w, bunkerLoc, now);
        }
    }

    private void enterRaidPunish(World w, Location bunkerLoc, long now) {
        marchPhase = MarchPhase.RAID_PUNISH;
        raidPunishBeat = 0;
        raidSubPhaseStartMs = now;
        raidSubPhaseEndsAtMs = now + 4800L;

        for (int i = 0; i < 2 && i < marchGuards.size(); i++) {
            NPC r = marchGuards.get(i);
            if (r.isSpawned()) r.getNavigator().cancelNavigation();
            if (r.getEntity() != null) r.getEntity().setVelocity(new Vector(0, 0, 0));
        }
        SlumsActor snitch = raidSnitchActorId != null ? actors.get(raidSnitchActorId) : null;
        if (snitch != null && snitch.npc != null && snitch.npc.isSpawned() && snitch.npc.getEntity() != null) {
            Entity sEnt = snitch.npc.getEntity();
            if (sEnt.getLocation().distanceSquared(bunkerLoc) > 4.2 * 4.2) {
                safeTeleportNpc(snitch, bunkerLoc);
            }
            snitch.npc.getNavigator().cancelNavigation();
            snitch.activeNavTarget = null;
            setNpcSneaking(sEnt, true);
            snitch.state = AiState.HIDING_BUNKER;
        }
    }

    private void tickRaidPunish(World w, long now) {
        if (raidTargetBunker == null || raidStagingAnchor == null || raidStagingForward == null || raidStagingSide == null) {
            raidCompletedThisMarch = true;
            marchPhase = MarchPhase.MARCHING;
            return;
        }
        alignFormationSubsetToAnchor(w, 2, marchGuards.size(), raidStagingAnchor, raidStagingForward, raidStagingSide,
                0.9f, true, marchTotalDistTraveled);

        NPC lead = marchGuards.get(0);
        NPC wing = marchGuards.size() > 1 ? marchGuards.get(1) : null;
        Entity leadEnt = lead.isSpawned() ? lead.getEntity() : null;
        Entity wingEnt = (wing != null && wing.isSpawned()) ? wing.getEntity() : null;
        SlumsActor snitch = raidSnitchActorId != null ? actors.get(raidSnitchActorId) : null;
        Entity snitchEnt = (snitch != null && snitch.npc != null && snitch.npc.isSpawned()) ? snitch.npc.getEntity() : null;
        Location bunkerLoc = new Location(w, raidTargetBunker.x(), raidTargetBunker.y(), raidTargetBunker.z());

        Location lookPoint = snitchEnt != null ? snitchEnt.getLocation().add(0, 1.1, 0) : bunkerLoc.clone().add(0, 1.1, 0);
        Location centerFocus = snitchEnt != null ? snitchEnt.getLocation() : bunkerLoc;
        boolean doLookTick = (marchBootTick++ % 5) == 0;

        if (leadEnt != null) {
            Location leadSlot = computeAttackFlankSlot(w, centerFocus, leadEnt.getLocation(), 0, 2, 1.55);
            double dSq = leadEnt.getLocation().distanceSquared(leadSlot);
            if (dSq > 1.25 * 1.25) {
                driveRaidGuardNav(lead, leadSlot, (float) patrolSpeed, now, true);
            } else {
                if (lead.getNavigator().isNavigating()) lead.getNavigator().cancelNavigation();
                if (doLookTick) NpcNavHelper.lookAt(lead, lookPoint);
            }
        }
        if (wingEnt != null) {
            Location wingSlot = computeAttackFlankSlot(w, centerFocus, wingEnt.getLocation(), 1, 2, 1.55);
            double dSq = wingEnt.getLocation().distanceSquared(wingSlot);
            if (dSq > 1.25 * 1.25) {
                driveRaidGuardNav(wing, wingSlot, (float) patrolSpeed, now, false);
            } else {
                if (wing.getNavigator().isNavigating()) wing.getNavigator().cancelNavigation();
                if (doLookTick) NpcNavHelper.lookAt(wing, lookPoint);
            }
        }
        if (snitch != null && snitchEnt != null && leadEnt != null) {
            setNpcSneaking(snitchEnt, raidPunishBeat < 3);
            if (doLookTick) NpcNavHelper.lookAt(snitch.npc, leadEnt.getLocation().add(0, 1.4, 0));
        }

        long elapsed = now - raidSubPhaseStartMs;
        if (raidPunishBeat == 0) {
            raidPunishBeat = 1;
            if (leadEnt != null) showBubble(leadEnt, "&#EF4444&lFound the rat! Hands up — NOW!", 2600L);
        } else if (raidPunishBeat == 1 && elapsed >= 1500L) {
            raidPunishBeat = 2;
            if (snitchEnt != null) showBubble(snitchEnt, "&#FDE047Wait—I swear I kept my mouth shut!", 2600L);
        } else if (raidPunishBeat == 2 && elapsed >= 2900L) {
            raidPunishBeat = 3;
            NPC striker = wingEnt != null ? wing : lead;
            Entity strikeEnt = wingEnt != null ? wingEnt : leadEnt;
            swingNpcArm(striker);
            Location fxAt = snitchEnt != null ? snitchEnt.getLocation().add(0, 1.1, 0) : bunkerLoc.clone().add(0, 1.1, 0);
            w.spawnParticle(Particle.CRIT, fxAt, 12, 0.25, 0.3, 0.25, 0.08);
            w.spawnParticle(Particle.SMOKE, fxAt, 8, 0.2, 0.25, 0.2, 0.02);
            w.playSound(fxAt, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.9f, 0.78f);
            if (snitch != null && !snitch.isStoryline && snitchEnt != null) {
                setNpcSneaking(snitchEnt, false);
                capturedPrisonerActorId = snitch.id;
                if (strikeEnt != null) {
                    Vector push = snitchEnt.getLocation().toVector().subtract(strikeEnt.getLocation().toVector()).setY(0);
                    if (push.lengthSquared() > 0.01) snitchEnt.setVelocity(push.normalize().multiply(0.20).setY(0.10));
                }
                showBubble(snitchEnt, "&#FCA5A5No—let me go! Someone help!", 2800L);
                for (Player p : w.getPlayers()) {
                    if (p.getLocation().distanceSquared(bunkerLoc) <= 45.0 * 45.0) {
                        DCMessage.sendWarning(p, "The &#FFFFFFImperial Squad &#FDE047detained &#FFFFFF"
                                + snitch.coloredNameplate.replaceAll("&#[0-9A-Fa-f]{6}", "") + " &#FDE047and is marching them to the exit gate!");
                    }
                }
            }
            if (leadEnt != null) showBubble(leadEnt, "&#EF4444Cuff 'em. Escort prisoner to the gate!", 2800L);
        }

        if (now >= raidSubPhaseEndsAtMs) {
            beginRaidRegroup(w, now);
        }
    }

    private void beginRaidRegroup(World w, long now) {
        marchPhase = MarchPhase.RAID_REGROUP;
        raidSubPhaseStartMs = now;
        raidSubPhaseEndsAtMs = now + 9500L;
        raidReturnQueue.clear();
        raidSnitchActorId = null;

        if (raidStagingAnchor != null && marchGuards.get(0).isSpawned() && marchGuards.get(0).getEntity() != null) {
            Location from = marchGuards.get(0).getEntity().getLocation();
            Location slot0 = computeGuardFormationSlot(w, 0, raidStagingAnchor, raidStagingForward, raidStagingSide, marchTotalDistTraveled);
            List<Location> back = learningBrain.computeSafestPath(from, slot0);
            if (!back.isEmpty()) raidReturnQueue.addAll(back);
            else raidReturnQueue.add(slot0);
        }
    }

    private void tickRaidRegroup(World w, long now) {
        if (raidStagingAnchor == null || raidStagingForward == null || raidStagingSide == null || marchGuards.size() < 2) {
            raidCompletedThisMarch = true;
            marchPhase = MarchPhase.MARCHING;
            return;
        }
        alignFormationSubsetToAnchor(w, 2, marchGuards.size(), raidStagingAnchor, raidStagingForward, raidStagingSide,
                0.9f, true, marchTotalDistTraveled);

        Location slot0 = computeGuardFormationSlot(w, 0, raidStagingAnchor, raidStagingForward, raidStagingSide, marchTotalDistTraveled);
        Location slot1 = computeGuardFormationSlot(w, 1, raidStagingAnchor, raidStagingForward, raidStagingSide, marchTotalDistTraveled);

        NPC lead = marchGuards.get(0);
        NPC wing = marchGuards.get(1);
        Entity leadEnt = lead.isSpawned() ? lead.getEntity() : null;
        Entity wingEnt = wing.isSpawned() ? wing.getEntity() : null;

        Location hop = raidReturnQueue.peekFirst();
        if (hop == null) hop = slot0;

        boolean leadHome = leadEnt == null || leadEnt.getLocation().distanceSquared(slot0) <= 2.3 * 2.3;
        boolean wingHome = wingEnt == null || wingEnt.getLocation().distanceSquared(slot1) <= 2.4 * 2.4;

        if (!leadHome && leadEnt != null) {
            if (leadEnt.getLocation().distanceSquared(hop) <= 2.1 * 2.1 && !raidReturnQueue.isEmpty()) {
                raidReturnQueue.pollFirst();
                hop = raidReturnQueue.peekFirst() != null ? raidReturnQueue.peekFirst() : slot0;
            }
            driveRaidGuardNav(lead, hop, (float) (patrolSpeed * 1.18), now, true);
        }
        if (!wingHome && wingEnt != null) {
            Location wHop = raidReturnQueue.isEmpty() ? slot1 : offsetAlongside(slot1, hop, 0.85);
            driveRaidGuardNav(wing, wHop, (float) (patrolSpeed * 1.18), now, false);
        }
        escortCapturedPrisoner(w, raidStagingAnchor, raidStagingForward, (float) (patrolSpeed * 1.18), now);

        if (now - lastRaiderStallCheckMs >= 1100L && leadEnt != null) {
            if (lastRaiderPos != null && leadEnt.getWorld().equals(lastRaiderPos.getWorld())
                    && leadEnt.getLocation().distanceSquared(lastRaiderPos) < 0.09 && !leadHome) {
                NpcNavHelper.stepBriskToward(lead, hop, 0.48);
                if (wingEnt != null && !wingHome) NpcNavHelper.stepBriskToward(wing, slot1, 0.48);
            }
            lastRaiderStallCheckMs = now;
            lastRaiderPos = leadEnt.getLocation().clone();
        }

        if ((leadHome && wingHome) || now >= raidSubPhaseEndsAtMs) {
            if (now >= raidSubPhaseEndsAtMs && (!leadHome || !wingHome)) {
                if (lead.isSpawned()) { lead.getNavigator().cancelNavigation(); lead.teleport(slot0, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN); }
                if (wing.isSpawned()) { wing.getNavigator().cancelNavigation(); wing.teleport(slot1, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN); }
            }
            raidCompletedThisMarch = true;
            marchPhase = MarchPhase.MARCHING;
            marchPhaseEndsAtMs = now + 90_000L;
            if (leadEnt != null) {
                showBubble(leadEnt, "&#EF4444&lFormation locked! Resume march!", 2600L);
            }
        }
    }

    private static Location offsetAlongside(Location ref, Location point, double latOffset) {
        Vector dir = ref.toVector().subtract(point.toVector()).setY(0);
        if (dir.lengthSquared() < 0.01) dir = new Vector(0, 0, 1);
        dir.normalize();
        Vector perp = new Vector(dir.getZ(), 0, -dir.getX());
        return point.clone().add(perp.multiply(latOffset));
    }

    private void spawnEmergePair(World w, List<MarchPoint> route, Vector forward, Vector side, int pairIdx) {
        PortalPoint barracksSpawn = worldService.getMarchBarracksSpawn();
        DoorGate door = worldService.getMarchBarracksDoor();
        Location baseSpawn = barracksSpawn != null
                ? new Location(w, barracksSpawn.x(), barracksSpawn.y(), barracksSpawn.z())
                : (door != null
                        ? new Location(w, door.centerX(), door.centerY(), door.centerZ()).add(forward.clone().multiply(-1.2))
                        : new Location(w, route.get(0).x(), route.get(0).y(), route.get(0).z()).add(forward.clone().multiply(-2.5)));

        for (int col = 0; col < 2; col++) {
            double lat = (col == 0 ? -0.78 : 0.78);
            Location sLoc = baseSpawn.clone().add(side.clone().multiply(lat));
            sLoc.setY(NpcNavHelper.findWalkableY(w, sLoc.getBlockX(), sLoc.getBlockY(), sLoc.getBlockZ(), 3));
            sLoc.setDirection(forward);

            NPC guard = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, ColorUtil.colorize("&4&lImperial"));
            guard.data().setPersistent("temp_walker", true);
            guard.data().setPersistent("saving", false);
            guard.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
            guard.data().setPersistent(TAG_SLUMS_GUARD, "crimson_patrol");
            guard.setProtected(true);
            try {
                SkinTrait st = guard.getOrAddTrait(SkinTrait.class);
                st.setShouldUpdateSkins(false);
                st.setSkinPersistent("crimson_minion_guard", CRIMSON_SKIN_SIG, CRIMSON_SKIN_VAL);
            } catch (Throwable ignored) {}
            LookClose lc = guard.getOrAddTrait(LookClose.class);
            lc.lookClose(false);

            guard.spawn(sLoc);
            if (guard.getEntity() instanceof LivingEntity le) {
                try { le.setCollidable(false); } catch (Throwable ignored) {}
            }
            SkinProcessor.hardenSpawnedCitizensSkin(guard, "crimson_minion_guard", CRIMSON_SKIN_VAL, CRIMSON_SKIN_SIG, null);
            marchGuards.add(guard);
        }
    }

    // =========================================================================
    // Slums Actor State Machine (Ambient POI, Treehouse Ladders & Bunker Panic)
    // =========================================================================

    private void tickActor(World w, SlumsActor actor, long now, boolean threatActive) {
        if (actor.npc == null || !actor.npc.isSpawned() || actor.npc.getEntity() == null) return;
        Entity ent = actor.npc.getEntity();

        if (!actor.isStoryline) {
            ensureNameplateMounted(actor, ent);
        }

        if (!actor.isStoryline && actor.state != AiState.CLIMBING_LADDER && actor.state != AiState.SITTING) {
            enforceSlumsConfinementAndLearning(w, actor, ent, now);
        }

        if (threatActive) {
            handleThreatReaction(w, actor, ent, now);
            return;
        }

        // Emerging cleanly after threat ends
        if (actor.state == AiState.FLEEING_BUNKER || actor.state == AiState.HIDING_BUNKER) {
            setNpcSneaking(ent, false);
            releaseBunker(actor);
            actor.state = AiState.IDLE;
            actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(1000L, 3500L);
            if (!actor.isStoryline && (now - lastMarchEndedAtMs) <= 28_000L && ThreadLocalRandom.current().nextInt(100) < 55) {
                actor.nextBubbleAtMs = now + 9000L;
                showBubble(ent, pickUniqueLine(actor, "after_patrol", LINES_AFTER_PATROL), 6000L);
            }
            return;
        }

        // Storyline DCNPCs return to normal DCNPC freedom when not fleeing
        if (actor.isStoryline) {
            if (now >= actor.nextBubbleAtMs && ThreadLocalRandom.current().nextInt(100) < 12) {
                actor.nextBubbleAtMs = now + ThreadLocalRandom.current().nextLong(12_000L, 20_000L);
            }
            return;
        }

        switch (actor.state) {
            case IDLE -> {
                if (maybeStartSocialChat(actor, ent, now)) return;
                if (now >= actor.stateEndsAtMs) chooseNextActivity(w, actor, now);
            }
            case STARING -> {
                if (maybeStartSocialChat(actor, ent, now)) return;
                if (actor.moveTarget != null && ent.getWorld().equals(actor.moveTarget.getWorld())) {
                    NpcNavHelper.lookAt(actor.npc, actor.moveTarget);
                }
                if (now >= actor.stateEndsAtMs) {
                    actor.moveTarget = null;
                    actor.state = AiState.IDLE;
                    actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(1500L, 3500L);
                } else {
                    applyAntiStackingSeparation(actor, ent);
                }
            }
            case CHATTING -> {
                SlumsActor partner = actor.chatPartnerId != null ? actors.get(actor.chatPartnerId) : null;
                if (partner != null && partner.npc != null && partner.npc.isSpawned() && partner.npc.getEntity() != null) {
                    NpcNavHelper.lookAt(actor.npc, partner.npc.getEntity().getLocation().add(0, 1.4, 0));
                }
                applyAntiStackingSeparation(actor, ent);
                if (now >= actor.stateEndsAtMs) {
                    actor.chatPartnerId = null;
                    actor.state = AiState.IDLE;
                    actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(1500L, 3500L);
                }
            }
            case WANDERING -> {
                if (actor.moveTarget == null || !ent.getWorld().equals(actor.moveTarget.getWorld())) {
                    actor.activeNavTarget = null;
                    actor.state = AiState.IDLE;
                    actor.stateEndsAtMs = now + 1500L;
                    return;
                }
                if (ent.getLocation().distanceSquared(actor.moveTarget) <= 2.25) {
                    recordNodeAndEdgeSuccess(actor, ent.getLocation());
                    if (!actor.pathQueue.isEmpty()) {
                        actor.moveTarget = actor.pathQueue.pollFirst();
                        actor.activeNavTarget = null;
                        actor.stateEndsAtMs = now + 14_000L;
                    } else if (actor.finalDestination != null) {
                        actor.moveTarget = actor.finalDestination;
                        actor.finalDestination = null;
                        actor.activeNavTarget = null;
                        actor.stateEndsAtMs = now + 14_000L;
                    } else {
                        actor.npc.getNavigator().cancelNavigation();
                        actor.moveTarget = null;
                        actor.activeNavTarget = null;
                        actor.state = AiState.IDLE;
                        actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(2500L, 5500L);
                    }
                } else if (now >= actor.stateEndsAtMs) {
                    learningBrain.recordHazard(ent.getLocation(), HazardType.STUCK_GEOMETRY, 1.8);
                    recordEdgeFailure(actor);
                    actor.npc.getNavigator().cancelNavigation();
                    actor.pathQueue.clear();
                    actor.moveTarget = null;
                    actor.finalDestination = null;
                    actor.activeNavTarget = null;
                    actor.state = AiState.IDLE;
                    actor.stateEndsAtMs = now + 1500L;
                } else {
                    driveNavigation(actor, ent, actor.moveTarget, (float) ambientSpeed, now);
                    applyAntiStackingSeparation(actor, ent);
                }
            }
            case AT_POI -> tickAtPoi(w, actor, ent, now);
            case SITTING -> {
                if (now >= actor.stateEndsAtMs) {
                    unseatCleanly(actor);
                    releasePoi(actor);
                    actor.state = AiState.IDLE;
                    actor.stateEndsAtMs = now + 2200L;
                } else {
                    if (actor.seatEntity != null && actor.seatEntity.isValid() && !actor.seatEntity.getPassengers().contains(ent)) {
                        actor.seatEntity.addPassenger(ent);
                    }
                    if (now >= actor.nextBubbleAtMs && ThreadLocalRandom.current().nextInt(100) < 28) {
                        actor.nextBubbleAtMs = now + 14_000L;
                        List<String> pool = (actor.claimedPoi != null && actor.claimedPoi.type() == PoiType.CUSHION)
                                ? LINES_CAMPFIRE : LINES_SOCIAL_GOSSIP;
                        showBubble(ent, pickUniqueLine(actor, "sit", pool), 6200L);
                    }
                }
            }
            case CLIMBING_LADDER -> tickClimbingLadder(w, actor, ent, now);
            default -> actor.state = AiState.IDLE;
        }
    }

    private void driveNavigation(SlumsActor actor, Entity ent, Location target, float speed, long now) {
        if (actor.npc == null || target == null || target.getWorld() == null) return;
        boolean needSet = !actor.npc.getNavigator().isNavigating()
                || actor.activeNavTarget == null
                || !target.getWorld().equals(actor.activeNavTarget.getWorld())
                || actor.activeNavTarget.distanceSquared(target) > 0.25;
        if (needSet) {
            actor.activeNavTarget = target.clone();
            NpcNavHelper.navigateSegmented(actor.npc, target, speed);
        }
        Location cur = ent.getLocation();
        if (now - actor.lastBriskCheckMs >= 950L) {
            if (actor.lastBriskLoc != null
                    && cur.getWorld().equals(actor.lastBriskLoc.getWorld())
                    && cur.distanceSquared(target) > 2.2 * 2.2
                    && cur.distanceSquared(actor.lastBriskLoc) < 0.09) {
                safeStepBriskToward(actor, target, speed >= 1.2f ? 0.44 : 0.34);
                actor.activeNavTarget = null;
            }
            actor.lastBriskCheckMs = now;
            actor.lastBriskLoc = cur.clone();
        }
    }

    private void recordNodeAndEdgeSuccess(SlumsActor actor, Location loc) {
        String newNodeId = learningBrain.recordSafeTraversal(loc);
        if (newNodeId != null) {
            if (actor.lastNodeId != null && !actor.lastNodeId.equals(newNodeId)) {
                learningBrain.recordEdgeTransition(actor.lastNodeId, newNodeId, true);
            }
            actor.lastNodeId = newNodeId;
        }
    }

    private void recordEdgeFailure(SlumsActor actor) {
        if (actor.lastNodeId != null && actor.moveTarget != null) {
            String tgtId = learningBrain.nearestSafeNodeId(actor.moveTarget, 6.0);
            if (tgtId != null) {
                learningBrain.recordEdgeTransition(actor.lastNodeId, tgtId, false);
            }
        }
    }

    private void applyAntiStackingSeparation(SlumsActor actor, Entity ent) {
        Location cur = ent.getLocation();
        double pushX = 0.0;
        double pushZ = 0.0;
        double minSep = 0.90;
        double minSepSq = minSep * minSep;
        for (SlumsActor other : actors.values()) {
            if (other == actor || other.npc == null || !other.npc.isSpawned() || other.npc.getEntity() == null) continue;
            if (other.state == AiState.SITTING || other.state == AiState.CLIMBING_LADDER) continue;
            Entity oEnt = other.npc.getEntity();
            if (!oEnt.getWorld().equals(cur.getWorld())) continue;
            double dx = cur.getX() - oEnt.getX();
            double dz = cur.getZ() - oEnt.getZ();
            double dy = Math.abs(cur.getY() - oEnt.getY());
            double dSq = dx * dx + dz * dz;
            if (dy < 1.6 && dSq < minSepSq) {
                if (dSq < 0.0004) {
                    double angle = (actor.id.hashCode() & 0xFF) * (Math.PI * 2.0 / 256.0);
                    pushX += Math.cos(angle) * 0.14;
                    pushZ += Math.sin(angle) * 0.14;
                } else {
                    double d = Math.sqrt(dSq);
                    double str = (minSep - d) * 0.20;
                    pushX += (dx / d) * str;
                    pushZ += (dz / d) * str;
                }
            }
        }
        for (NPC guard : marchGuards) {
            if (guard == null || !guard.isSpawned() || guard.getEntity() == null) continue;
            Entity gEnt = guard.getEntity();
            if (!gEnt.getWorld().equals(cur.getWorld())) continue;
            double dx = cur.getX() - gEnt.getX();
            double dz = cur.getZ() - gEnt.getZ();
            double dy = Math.abs(cur.getY() - gEnt.getY());
            double dSq = dx * dx + dz * dz;
            if (dy < 1.6 && dSq > 0.0004 && dSq < minSepSq) {
                double d = Math.sqrt(dSq);
                double str = (minSep - d) * 0.20;
                pushX += (dx / d) * str;
                pushZ += (dz / d) * str;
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

    private static void applyGuardAntiStackingSeparation(Entity ent, List<NPC> squad, double minSep) {
        Location cur = ent.getLocation();
        double pushX = 0.0;
        double pushZ = 0.0;
        double minSepSq = minSep * minSep;
        for (NPC other : squad) {
            if (other == null || !other.isSpawned() || other.getEntity() == null) continue;
            Entity oEnt = other.getEntity();
            if (oEnt.equals(ent) || !oEnt.getWorld().equals(cur.getWorld())) continue;
            double dx = cur.getX() - oEnt.getX();
            double dz = cur.getZ() - oEnt.getZ();
            double dy = Math.abs(cur.getY() - oEnt.getY());
            double dSq = dx * dx + dz * dz;
            if (dy < 1.6 && dSq < minSepSq) {
                if (dSq < 0.0004) {
                    double angle = (ent.getEntityId() & 0xF) * (Math.PI * 2.0 / 16.0);
                    pushX += Math.cos(angle) * 0.16;
                    pushZ += Math.sin(angle) * 0.16;
                } else {
                    double d = Math.sqrt(dSq);
                    double str = (minSep - d) * 0.22;
                    pushX += (dx / d) * str;
                    pushZ += (dz / d) * str;
                }
            }
        }
        if (Math.abs(pushX) > 0.004 || Math.abs(pushZ) > 0.004) {
            Vector vel = ent.getVelocity();
            ent.setVelocity(new Vector(
                    Math.max(-0.22, Math.min(0.22, vel.getX() + pushX)),
                    vel.getY(),
                    Math.max(-0.22, Math.min(0.22, vel.getZ() + pushZ))));
        }
    }

    /** Computes distinct non-overlapping radial flanking slots around a target/bunker for multi-guard combat/raids. */
    private Location computeAttackFlankSlot(World w, Location center, @Nullable Location attackerCur,
                                            int slotIdx, int totalAttackers, double radius) {
        double baseAngle = 0.0;
        if (attackerCur != null && attackerCur.getWorld().equals(center.getWorld())) {
            baseAngle = Math.atan2(attackerCur.getZ() - center.getZ(), attackerCur.getX() - center.getX());
        }
        int n = Math.max(1, totalAttackers);
        double spread = Math.min(Math.PI * 1.4, n * 0.82);
        double offsetAngle = n == 1 ? 0.0 : (-spread * 0.5 + (spread * slotIdx / (n - 1.0)));
        double angle = baseAngle + offsetAngle;
        double sx = center.getX() + Math.cos(angle) * radius;
        double sz = center.getZ() + Math.sin(angle) * radius;
        int bx = (int) Math.floor(sx);
        int bz = (int) Math.floor(sz);
        double sy = NpcNavHelper.findWalkableY(w, bx, (int) Math.round(center.getY()), bz, 2);
        Location cand = new Location(w, sx, sy, sz);
        if (worldService.isInsideSlums(cand) && NpcLearningBrain.isCleanOpenSpot(cand) && !NpcLearningBrain.isTrappedInGeometry(cand)) {
            return cand;
        }
        return center.clone();
    }

    private boolean maybeStartSocialChat(SlumsActor actor, Entity ent, long now) {
        if ((actor.state != AiState.IDLE && actor.state != AiState.STARING) || now < actor.nextSocialAtMs || marchPhase != MarchPhase.IDLE) return false;
        if (ThreadLocalRandom.current().nextInt(100) >= 22) return false;
        Location cur = ent.getLocation();
        for (SlumsActor other : actors.values()) {
            if (other == actor || other.isStoryline || other.npc == null || !other.npc.isSpawned() || other.npc.getEntity() == null) continue;
            if (other.state != AiState.IDLE && other.state != AiState.STARING) continue;
            if (now < other.nextSocialAtMs) continue;
            Entity oEnt = other.npc.getEntity();
            if (!oEnt.getWorld().equals(cur.getWorld())) continue;
            if (oEnt.getLocation().distanceSquared(cur) <= 3.8 * 3.8) {
                actor.npc.getNavigator().cancelNavigation();
                other.npc.getNavigator().cancelNavigation();
                actor.pathQueue.clear();
                other.pathQueue.clear();
                actor.moveTarget = null;
                other.moveTarget = null;
                actor.activeNavTarget = null;
                other.activeNavTarget = null;
                actor.chatPartnerId = other.id;
                other.chatPartnerId = actor.id;
                actor.state = AiState.CHATTING;
                other.state = AiState.CHATTING;
                long dur = ThreadLocalRandom.current().nextLong(6500L, 8500L);
                actor.stateEndsAtMs = now + dur;
                other.stateEndsAtMs = now + dur;
                actor.nextSocialAtMs = now + 24_000L;
                other.nextSocialAtMs = now + 24_000L;
                NpcNavHelper.lookAt(actor.npc, oEnt.getLocation().add(0, 1.4, 0));
                NpcNavHelper.lookAt(other.npc, cur.clone().add(0, 1.4, 0));
                showBubble(ent, pickUniqueLine(actor, "social", LINES_SOCIAL_GOSSIP), 6200L);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (other.npc != null && other.npc.isSpawned() && other.npc.getEntity() != null && other.state == AiState.CHATTING) {
                        showBubble(other.npc.getEntity(), pickUniqueLine(other, "social", LINES_SOCIAL_GOSSIP), 6200L);
                    }
                }, 46L);
                return true;
            }
        }
        return false;
    }

    private void enforceSlumsConfinementAndLearning(World w, SlumsActor actor, Entity ent, long now) {
        Location cur = ent.getLocation();

        // 1. Only hard-recall on actual void-pit fall (Y < 126) or exiting slums_main polygon
        if (!worldService.isInsideSlums(cur) || cur.getY() < 126.0) {
            HazardType hType = cur.getY() < 126.0 ? HazardType.VOID_OR_DROP : HazardType.BOUNDARY_BREACH;
            learningBrain.recordHazard(cur, hType, 4.0);
            recordEdgeFailure(actor);
            recallToSafeBreadcrumb(w, actor, now);
            return;
        }

        // 2. Gentle nudge out if embedded in an occluding wall (no harsh teleport back to Point A)
        if (NpcLearningBrain.isTrappedInGeometry(cur)) {
            learningBrain.recordHazard(cur, HazardType.TREE_OR_CLIP, 2.5);
            stepOutOfWall(w, actor, ent, cur);
            return;
        }

        if (actor.state == AiState.HIDING_BUNKER || actor.state == AiState.CHATTING || actor.state == AiState.STARING) {
            actor.progressCheckLoc = null;
            actor.progressCheckAtMs = 0L;
            return;
        }

        // 3. Movement stall monitor (learns failed edges & steers around naturally without teleporting)
        boolean navigating = (actor.state == AiState.WANDERING
                || (actor.state == AiState.AT_POI && actor.ladderStepTicks == 0)
                || actor.state == AiState.FLEEING_BUNKER)
                && actor.moveTarget != null
                && actor.moveTarget.getWorld() != null
                && actor.moveTarget.getWorld().equals(cur.getWorld())
                && cur.distanceSquared(actor.moveTarget) > 2.8 * 2.8;
        if (navigating) {
            long stallWindowMs = actor.state == AiState.FLEEING_BUNKER ? 2400L : 4800L;
            if (actor.progressCheckLoc == null || actor.progressCheckAtMs == 0L) {
                actor.progressCheckLoc = cur.clone();
                actor.progressCheckAtMs = now;
            } else if (now - actor.progressCheckAtMs >= stallWindowMs) {
                double movedSq = actor.progressCheckLoc.distanceSquared(cur);
                if (movedSq < 0.25 * 0.25) {
                    learningBrain.recordHazard(cur, HazardType.STUCK_GEOMETRY, 2.0);
                    recordEdgeFailure(actor);
                    if (actor.claimedPoi != null) {
                        learningBrain.recordPoiOutcome(actor.claimedPoi.id(), false);
                    }
                    if (actor.state != AiState.FLEEING_BUNKER) {
                        releasePoi(actor);
                        actor.npc.getNavigator().cancelNavigation();
                        actor.pathQueue.clear();
                        actor.moveTarget = null;
                        actor.finalDestination = null;
                        actor.activeNavTarget = null;
                        actor.state = AiState.IDLE;
                        actor.stateEndsAtMs = now + 1200L;
                    } else {
                        actor.fleeStallStrikes++;
                        safeStepBriskToward(actor, actor.moveTarget, 0.56);
                        if (ent.isOnGround() && actor.moveTarget.getY() > cur.getY() + 0.4) {
                            Vector v = ent.getVelocity();
                            ent.setVelocity(new Vector(v.getX(), Math.max(v.getY(), 0.36), v.getZ()));
                        }
                        if (actor.fleeStallStrikes >= 2) {
                            switchToAlternateBunkerOrRefuge(w, actor, ent, cur, now);
                        } else if (actor.pendingFleeGoal != null) {
                            assignPlannedRoute(actor, cur, actor.pendingFleeGoal);
                        } else {
                            actor.activeNavTarget = null;
                        }
                    }
                    actor.progressCheckLoc = cur.clone();
                    actor.progressCheckAtMs = now;
                    return;
                }
                if (actor.state == AiState.FLEEING_BUNKER) {
                    actor.fleeStallStrikes = 0;
                }
                if (NpcLearningBrain.isCleanOpenSpot(cur)) {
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

    private void stepOutOfWall(World w, SlumsActor actor, Entity ent, Location cur) {
        int[][] offsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        for (int[] off : offsets) {
            Location cand = new Location(w, cur.getBlockX() + off[0] + 0.5, cur.getY(), cur.getBlockZ() + off[1] + 0.5);
            cand.setY(NpcNavHelper.findWalkableY(w, cand.getBlockX(), cur.getBlockY(), cand.getBlockZ(), 2));
            if (worldService.isInsideSlums(cand) && NpcLearningBrain.isCleanOpenSpot(cand) && !NpcLearningBrain.isTrappedInGeometry(cand)) {
                ent.setVelocity(cand.toVector().subtract(cur.toVector()).setY(0.08).normalize().multiply(0.28));
                return;
            }
        }
    }

    private void recallToSafeBreadcrumb(World w, SlumsActor actor, long now) {
        Location safe = actor.lastSafeLoc;
        if (safe == null || !worldService.isInsideSlums(safe) || NpcLearningBrain.isTrappedInGeometry(safe)) {
            Location center = resolveSlumsCenter(w);
            safe = center != null ? pickWalkableSpawn(w, center) : safe;
        }
        releasePoi(actor);
        actor.moveTarget = null;
        actor.finalDestination = null;
        actor.progressCheckLoc = null;
        actor.progressCheckAtMs = 0L;
        if (actor.npc != null && safe != null) {
            try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
            safeTeleportNpc(actor, safe);
            actor.lastSafeLoc = safe.clone();
        }
        if (actor.state != AiState.FLEEING_BUNKER) {
            actor.state = AiState.IDLE;
            actor.stateEndsAtMs = now + 900L;
        }
    }

    private void seedMushroomPlatforms(World w) {
        if (w == null) return;
        List<Location> bridgeChain1 = List.of(
                new Location(w, -37.5, 137.0, 283.5),
                new Location(w, -36.5, 137.0, 280.5),
                new Location(w, -33.5, 138.0, 276.5),
                new Location(w, -31.5, 139.0, 273.5),
                new Location(w, -27.5, 140.0, 271.5),
                new Location(w, -23.5, 140.0, 269.5),
                new Location(w, -21.5, 139.0, 270.5),
                new Location(w, -19.5, 138.0, 270.5),
                new Location(w, -16.5, 137.0, 271.5),
                new Location(w, -15.5, 137.0, 268.5),
                new Location(w, -14.5, 137.0, 266.5)
        );
        List<Location> bridgeChain2 = List.of(
                new Location(w, -14.5, 137.0, 238.5),
                new Location(w, -14.5, 137.0, 234.5),
                new Location(w, -16.5, 137.0, 236.5),
                new Location(w, -17.5, 137.0, 238.5),
                new Location(w, -19.5, 138.0, 237.5),
                new Location(w, -21.5, 139.0, 239.5),
                new Location(w, -24.5, 139.0, 240.5),
                new Location(w, -27.5, 139.0, 241.5),
                new Location(w, -29.5, 139.0, 240.5),
                new Location(w, -31.5, 138.0, 242.5),
                new Location(w, -33.5, 137.0, 242.5),
                new Location(w, -35.5, 137.0, 242.5),
                new Location(w, -35.5, 137.0, 239.5),
                new Location(w, -37.5, 137.0, 237.5)
        );
        learningBrain.seedVerifiedWaypoints(bridgeChain1);
        learningBrain.seedVerifiedWaypoints(bridgeChain2);
    }

    private void assignPlannedRoute(SlumsActor actor, Location from, Location goal) {
        actor.pathQueue.clear();
        actor.finalDestination = null;
        actor.activeNavTarget = null;
        List<Location> route = learningBrain.computeSafestPath(from, goal);
        if (route.isEmpty()) {
            actor.moveTarget = goal;
            return;
        }
        actor.moveTarget = route.get(0);
        for (int i = 1; i < route.size(); i++) {
            actor.pathQueue.addLast(route.get(i));
        }
    }

    private void handleThreatReaction(World w, SlumsActor actor, Entity ent, long now) {
        if (actor.id.equals(capturedPrisonerActorId)) {
            return;
        }
        if (actor.id.equals(raidSnitchActorId) && marchPhase == MarchPhase.RAID_PUNISH) {
            if (actor.npc != null) actor.npc.getNavigator().cancelNavigation();
            setNpcSneaking(ent, true);
            return;
        }
        // Finish climbing a ladder into the upper mushroom refuge cleanly during patrol alert
        if (actor.state == AiState.CLIMBING_LADDER) {
            tickClimbingLadder(w, actor, ent, now);
            return;
        }

        if (actor.state != AiState.FLEEING_BUNKER && actor.state != AiState.HIDING_BUNKER) {
            setNpcGravity(ent, true);
            unseatCleanly(actor);
            releasePoi(actor);
            releaseBunker(actor);
            actor.activeLadder = null;
            actor.ladderStepTicks = 0;
            actor.chatPartnerId = null;
            actor.pendingFleeGoal = null;
            actor.activeNavTarget = null;
            actor.fleeStallStrikes = 0;

            Location cur = ent.getLocation();
            boolean onUpperDeck = cur.getY() >= 135.5;
            BunkerSpot chosen = claimBestBunker(cur, onUpperDeck);
            actor.claimedBunker = chosen;

            Location fleeGoal;
            boolean wantDeckRefuge = false;
            if (chosen != null) {
                int occIdx = Math.max(0, bunkerOccupants.getOrDefault(chosen.id(), 1) - 1);
                actor.bunkerSlotIndex = occIdx;
                fleeGoal = computeBunkerSlotLocation(w, chosen, occIdx);
                wantDeckRefuge = (chosen.y() >= 136.0 && !onUpperDeck);
            } else {
                Location deckRefuge = pickBestUpperDeckRefuge(w, cur);
                fleeGoal = deckRefuge != null ? deckRefuge : cur.clone();
                wantDeckRefuge = (deckRefuge != null && !onUpperDeck);
            }
            actor.pendingFleeGoal = fleeGoal.clone();

            if (wantDeckRefuge && !worldService.getLadders().isEmpty()) {
                LadderLink nearestLadder = pickNearestLadder(cur);
                if (nearestLadder != null) {
                    actor.pendingFleeGoal = fleeGoal.clone();
                    actor.activeLadder = nearestLadder;
                    actor.climbingUp = true;
                    actor.ladderStepTicks = 0;
                    actor.moveTarget = computeLadderApproachSpot(w, nearestLadder, false);
                    actor.state = AiState.CLIMBING_LADDER;
                    actor.stateEndsAtMs = now + 24_000L;
                    if (now >= actor.nextBubbleAtMs) {
                        actor.nextBubbleAtMs = now + 9000L;
                        showBubble(ent, pickUniqueLine(actor, "panic", LINES_PANIC), 2600L);
                    }
                    return;
                }
            }

            assignPlannedRoute(actor, cur, fleeGoal);
            actor.state = AiState.FLEEING_BUNKER;
            actor.stateEndsAtMs = now + 10_000L;
            actor.nextFleeRerouteAtMs = now + 7_500L;
            if (now >= actor.nextBubbleAtMs) {
                actor.nextBubbleAtMs = now + 9000L;
                showBubble(ent, pickUniqueLine(actor, "panic", LINES_PANIC), 2600L);
            }
            return;
        }

        if (actor.state == AiState.FLEEING_BUNKER) {
            Location goal = actor.pendingFleeGoal != null ? actor.pendingFleeGoal : actor.moveTarget;
            if (goal == null || !ent.getWorld().equals(goal.getWorld())) {
                switchToAlternateBunkerOrRefuge(w, actor, ent, ent.getLocation(), now);
                return;
            }
            Location target = actor.moveTarget != null ? actor.moveTarget : goal;
            double stepDistSq = ent.getLocation().getWorld().equals(target.getWorld())
                    ? ent.getLocation().distanceSquared(target)
                    : 0.0;
            double goalDistSq = ent.getLocation().distanceSquared(goal);
            if (stepDistSq <= 2.1 * 2.1) {
                recordNodeAndEdgeSuccess(actor, ent.getLocation());
                if (!actor.pathQueue.isEmpty()) {
                    actor.moveTarget = actor.pathQueue.pollFirst();
                    actor.activeNavTarget = null;
                    actor.fleeStallStrikes = 0;
                    return;
                }
                if (goalDistSq <= 2.35 * 2.35) {
                    actor.npc.getNavigator().cancelNavigation();
                    actor.activeNavTarget = null;
                    actor.fleeStallStrikes = 0;
                    ent.setVelocity(new Vector(0, 0, 0));
                    setNpcSneaking(ent, true);
                    actor.state = AiState.HIDING_BUNKER;
                    return;
                }
                actor.moveTarget = goal.clone();
                actor.activeNavTarget = null;
            }
            if (now >= actor.nextFleeRerouteAtMs) {
                actor.nextFleeRerouteAtMs = now + 6_500L;
                assignPlannedRoute(actor, ent.getLocation(), goal);
            }
            setNpcSneaking(ent, false);
            driveNavigation(actor, ent, actor.moveTarget, (float) fleeSpeed, now);
            applyAntiStackingSeparation(actor, ent);
        } else {
            actor.npc.getNavigator().cancelNavigation();
            setNpcSneaking(ent, true);
            applyAntiStackingSeparation(actor, ent);
        }
    }

    private void switchToAlternateBunkerOrRefuge(World w, SlumsActor actor, Entity ent, Location cur, long now) {
        BunkerSpot prev = actor.claimedBunker;
        boolean onUpper = cur.getY() >= 135.5;
        BunkerSpot alt = claimBestBunkerExcluding(cur, onUpper, prev);
        Location nextGoal;
        if (alt != null) {
            releaseBunker(actor);
            actor.claimedBunker = alt;
            int occIdx = bunkerOccupants.merge(alt.id(), 1, Integer::sum) - 1;
            actor.bunkerSlotIndex = occIdx;
            nextGoal = computeBunkerSlotLocation(w, alt, occIdx);
        } else if (!onUpper && !worldService.getLadders().isEmpty()) {
            LadderLink ladder = pickNearestLadder(cur);
            Location deckRefuge = pickBestUpperDeckRefuge(w, cur);
            if (ladder != null && deckRefuge != null) {
                actor.pendingFleeGoal = deckRefuge;
                actor.activeLadder = ladder;
                actor.climbingUp = true;
                actor.ladderStepTicks = 0;
                actor.moveTarget = computeLadderApproachSpot(w, ladder, false);
                actor.state = AiState.CLIMBING_LADDER;
                actor.stateEndsAtMs = now + 24_000L;
                return;
            }
            nextGoal = actor.pendingFleeGoal != null ? actor.pendingFleeGoal : cur.clone();
        } else {
            Location fallback = pickBestUpperDeckRefuge(w, cur);
            nextGoal = fallback != null ? fallback : (actor.pendingFleeGoal != null ? actor.pendingFleeGoal : cur.clone());
        }
        actor.fleeStallStrikes = 0;
        actor.pendingFleeGoal = nextGoal.clone();
        actor.nextFleeRerouteAtMs = now + 6_500L;
        assignPlannedRoute(actor, cur, nextGoal);
        safeStepBriskToward(actor, actor.moveTarget != null ? actor.moveTarget : nextGoal, 0.55);
    }

    /** Distributes occupants sharing a BunkerSpot onto clean, non-overlapping walkable slots around it. */
    private Location computeBunkerSlotLocation(World w, BunkerSpot b, int slotIdx) {
        Location center = new Location(w, b.x(), b.y(), b.z());
        if (slotIdx <= 0) return center;
        double[][] offsets = {
                {0.95, 0.0}, {-0.95, 0.0}, {0.0, 0.95}, {0.0, -0.95},
                {0.82, 0.82}, {-0.82, -0.82}, {0.82, -0.82}, {-0.82, 0.82}
        };
        for (int attempt = 0; attempt < offsets.length; attempt++) {
            double[] off = offsets[(slotIdx - 1 + attempt) % offsets.length];
            double ox = b.x() + off[0];
            double oz = b.z() + off[1];
            double oy = NpcNavHelper.findWalkableY(w, (int) Math.floor(ox), (int) Math.round(b.y()), (int) Math.floor(oz), 2);
            if (Math.abs(oy - b.y()) > 1.5) continue;
            Location cand = new Location(w, ox, oy, oz);
            if (worldService.isInsideSlums(cand) && NpcLearningBrain.isCleanOpenSpot(cand) && !NpcLearningBrain.isTrappedInGeometry(cand)) {
                return cand;
            }
        }
        return center;
    }

    private @Nullable LadderLink pickNearestLadder(Location cur) {
        LadderLink best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (LadderLink l : worldService.getLadders()) {
            double dSq = Math.pow(l.x() + 0.5 - cur.getX(), 2) + Math.pow(l.z() + 0.5 - cur.getZ(), 2);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = l;
            }
        }
        return best;
    }

    private @Nullable Location pickBestUpperDeckRefuge(World w, Location near) {
        List<MarchPoint> decks = worldService.getUpperDecks();
        if (decks.isEmpty()) return null;
        MarchPoint best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (MarchPoint d : decks) {
            if (d.y() < 137.0) continue;
            double dSq = Math.pow(d.x() - near.getX(), 2) + Math.pow(d.z() - near.getZ(), 2);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                best = d;
            }
        }
        if (best == null) {
            best = decks.get(ThreadLocalRandom.current().nextInt(decks.size()));
        }
        Location l = new Location(w, best.x(), best.y(), best.z());
        return NpcLearningBrain.isCleanOpenSpot(l) ? l : null;
    }

    private void chooseNextActivity(World w, SlumsActor actor, long now) {
        int roll = ThreadLocalRandom.current().nextInt(100);
        List<LadderLink> ladders = worldService.getLadders();
        List<ScannedPoi> pois = worldService.getPois();
        List<MarchPoint> upperDecks = worldService.getUpperDecks();
        Location base = actor.npc.getEntity().getLocation();

        if (!ladders.isEmpty() && roll < 12) {
            LadderLink link = ladders.get(ThreadLocalRandom.current().nextInt(ladders.size()));
            double curY = base.getY();
            boolean closerToTop = Math.abs(curY - link.topY()) < Math.abs(curY - link.baseY());
            actor.activeLadder = link;
            actor.climbingUp = !closerToTop;
            actor.ladderStepTicks = 0;
            actor.moveTarget = computeLadderApproachSpot(w, link, !actor.climbingUp);
            actor.state = AiState.CLIMBING_LADDER;
            actor.stateEndsAtMs = now + 18_000L;
            return;
        }

        // Actively explore high mushroom platforms & connecting bridges (Y134-Y143)
        if (!upperDecks.isEmpty() && roll < 26) {
            List<MarchPoint> tierMatches = new ArrayList<>();
            for (MarchPoint d : upperDecks) {
                double dy = Math.abs(d.y() - base.getY());
                double horiz = Math.hypot(d.x() - base.getX(), d.z() - base.getZ());
                if (dy <= 5.5 && horiz >= 3.5 && horiz <= 24.0) {
                    Location dl = new Location(w, d.x(), d.y(), d.z());
                    if (learningBrain.getLocalHazardScore(dl, 2.0) < 2.0 && learningBrain.isPathClearOfHazards(base, dl)) {
                        tierMatches.add(d);
                    }
                }
            }
            if (!tierMatches.isEmpty()) {
                MarchPoint pick = tierMatches.get(ThreadLocalRandom.current().nextInt(tierMatches.size()));
                Location deckLoc = new Location(w, pick.x(), pick.y(), pick.z());
                assignPlannedRoute(actor, base, deckLoc);
                actor.state = AiState.WANDERING;
                actor.stateEndsAtMs = now + 14_000L;
                return;
            }
        }

        // Natural Slums life: relax on cushions/benches (14-26s) or inspect campfires/signs (9-16s)
        if (!pois.isEmpty() && roll < 72) {
            List<ScannedPoi> free = new ArrayList<>();
            List<ScannedPoi> seats = new ArrayList<>();
            for (ScannedPoi p : pois) {
                if (p.type() != PoiType.DEADDROP_BOX && !claimedPois.contains(p.id())) {
                    Location pLoc = new Location(w, p.x(), p.y(), p.z());
                    if (learningBrain.getLocalHazardScore(pLoc, 2.2) >= 2.5) continue;
                    free.add(p);
                    if (p.type() == PoiType.CUSHION || p.type() == PoiType.BENCH) seats.add(p);
                }
            }
            List<ScannedPoi> pool = (!seats.isEmpty() && ThreadLocalRandom.current().nextInt(100) < 74) ? seats : free;
            ScannedPoi pick = pickWeightedPoi(w, pool);
            if (pick != null) {
                claimedPois.add(pick.id());
                actor.claimedPoi = pick;
                double wy = NpcNavHelper.findWalkableY(w, (int) Math.floor(pick.x()), (int) Math.floor(pick.y()), (int) Math.floor(pick.z()), 2);
                Location poiLoc = new Location(w, pick.x(), wy, pick.z());
                assignPlannedRoute(actor, base, poiLoc);
                actor.state = AiState.AT_POI;
                actor.stateEndsAtMs = now + 18_000L;
                return;
            }
        }

        // Stand & stare / people-watch calmly instead of constantly jogging
        if (roll < 90) {
            actor.npc.getNavigator().cancelNavigation();
            actor.activeNavTarget = null;
            Location lookFocus = pickNearbyStareFocus(w, base, pois);
            actor.moveTarget = lookFocus;
            actor.state = AiState.STARING;
            actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(6000L, 11_000L);
            if (now >= actor.nextBubbleAtMs && ThreadLocalRandom.current().nextInt(100) < 72) {
                actor.nextBubbleAtMs = now + 11_000L;
                List<String> pool = ThreadLocalRandom.current().nextBoolean() ? LINES_CAMPFIRE : LINES_SOCIAL_GOSSIP;
                showBubble(actor.npc.getEntity(), pickUniqueLine(actor, "stare", pool), 6400L);
            }
            return;
        }

        Location learnedDest = learningBrain.pickRandomVerifiedSafeLocation(w, base, 4.0, 14.0);
        if (learnedDest != null && worldService.isInsideSlums(learnedDest)
                && ThreadLocalRandom.current().nextInt(100) < 60) {
            assignPlannedRoute(actor, base, learnedDest);
            actor.state = AiState.WANDERING;
            actor.stateEndsAtMs = now + 14_000L;
            return;
        }
        double ox = base.getX() + ThreadLocalRandom.current().nextDouble(-9.0, 9.0);
        double oz = base.getZ() + ThreadLocalRandom.current().nextDouble(-9.0, 9.0);
        double oy = NpcNavHelper.findWalkableY(w, (int) Math.floor(ox), (int) Math.round(base.getY()), (int) Math.floor(oz), 3);
        Location dest = new Location(w, ox, oy, oz);
        if (worldService.isInsideSlums(dest) && NpcLearningBrain.isCleanOpenSpot(dest)
                && learningBrain.getLocalHazardScore(dest, 2.2) < 2.2) {
            assignPlannedRoute(actor, base, dest);
            actor.state = AiState.WANDERING;
            actor.stateEndsAtMs = now + 12_000L;
        } else {
            actor.stateEndsAtMs = now + 2200L;
        }
    }

    private Location pickNearbyStareFocus(World w, Location base, List<ScannedPoi> pois) {
        ScannedPoi bestPoi = null;
        double bestDistSq = 144.0;
        for (ScannedPoi p : pois) {
            double dSq = Math.pow(p.x() - base.getX(), 2) + Math.pow(p.z() - base.getZ(), 2);
            if (dSq > 1.5 && dSq < bestDistSq) {
                bestDistSq = dSq;
                bestPoi = p;
            }
        }
        if (bestPoi != null && ThreadLocalRandom.current().nextInt(100) < 70) {
            return new Location(w, bestPoi.x(), bestPoi.y() + 1.1, bestPoi.z());
        }
        double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
        return new Location(w, base.getX() + Math.cos(angle) * 5.0, base.getY() + 1.5, base.getZ() + Math.sin(angle) * 5.0);
    }

    private @Nullable ScannedPoi pickWeightedPoi(World w, List<ScannedPoi> pool) {
        if (pool.isEmpty()) return null;
        double total = 0.0;
        double[] weights = new double[pool.size()];
        for (int i = 0; i < pool.size(); i++) {
            ScannedPoi p = pool.get(i);
            double wt = learningBrain.getPoiWeight(p.id(), new Location(w, p.x(), p.y(), p.z()));
            weights[i] = wt;
            total += wt;
        }
        if (total <= 0.0) return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        double r = ThreadLocalRandom.current().nextDouble(total);
        for (int i = 0; i < pool.size(); i++) {
            if ((r -= weights[i]) <= 0.0) return pool.get(i);
        }
        return pool.get(pool.size() - 1);
    }

    private void tickAtPoi(World w, SlumsActor actor, Entity ent, long now) {
        if (actor.claimedPoi == null || actor.moveTarget == null) {
            releasePoi(actor);
            actor.state = AiState.IDLE;
            return;
        }

        ScannedPoi poi = actor.claimedPoi;
        if (actor.ladderStepTicks == 0) { // phase 0 = approaching POI (multi-hop safest path)
            if (ent.getLocation().distanceSquared(actor.moveTarget) <= 2.4 * 2.4) {
                recordNodeAndEdgeSuccess(actor, ent.getLocation());
                if (!actor.pathQueue.isEmpty()) {
                    actor.moveTarget = actor.pathQueue.pollFirst();
                    actor.activeNavTarget = null;
                    actor.stateEndsAtMs = now + 14_000L;
                    return;
                }
                if (actor.finalDestination != null) {
                    actor.moveTarget = actor.finalDestination;
                    actor.finalDestination = null;
                    actor.activeNavTarget = null;
                    actor.stateEndsAtMs = now + 14_000L;
                    return;
                }
                actor.npc.getNavigator().cancelNavigation();
                actor.activeNavTarget = null;
                learningBrain.recordPoiOutcome(poi.id(), true);
                if (poi.type() == PoiType.BENCH || poi.type() == PoiType.CUSHION) {
                    seatOnPoi(w, actor, poi);
                    actor.state = AiState.SITTING;
                    actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(14_000L, 26_000L);
                    return;
                }
                actor.ladderStepTicks = 1; // dwelling/staring calmly at POI
                actor.stateEndsAtMs = now + ThreadLocalRandom.current().nextLong(9000L, 16_000L);
                NpcNavHelper.lookAt(actor.npc, new Location(w, poi.x(), poi.y() + 1.0, poi.z()));
                swingNpcArm(actor.npc);
                if (now >= actor.nextBubbleAtMs && ThreadLocalRandom.current().nextInt(100) < 82) {
                    actor.nextBubbleAtMs = now + 11_000L;
                    List<String> pool = switch (poi.type()) {
                        case CAMPFIRE -> LINES_CAMPFIRE;
                        case TRASH -> LINES_POI_TRASH;
                        case BARREL -> LINES_POI_BARREL;
                        case TOXIC_WATER -> LINES_POI_TOXIC;
                        case COPPER_PIPE -> LINES_POI_PIPE;
                        case PIZZA -> LINES_POI_PIZZA;
                        default -> (lastMarchEndedAtMs > 0 && now - lastMarchEndedAtMs <= 28_000L)
                                ? LINES_AFTER_PATROL : LINES_POI_TECH;
                    };
                    showBubble(ent, pickUniqueLine(actor, "poi_" + poi.type().name(), pool), 6400L);
                }
            } else if (now >= actor.stateEndsAtMs) {
                learningBrain.recordPoiOutcome(poi.id(), false);
                learningBrain.recordHazard(ent.getLocation(), HazardType.STUCK_GEOMETRY, 1.5);
                recordEdgeFailure(actor);
                actor.npc.getNavigator().cancelNavigation();
                actor.pathQueue.clear();
                actor.finalDestination = null;
                actor.activeNavTarget = null;
                releasePoi(actor);
                actor.state = AiState.IDLE;
            } else {
                driveNavigation(actor, ent, actor.moveTarget, (float) ambientSpeed, now);
                applyAntiStackingSeparation(actor, ent);
            }
        } else if (now >= actor.stateEndsAtMs) {
            releasePoi(actor);
            actor.ladderStepTicks = 0;
            actor.state = AiState.IDLE;
            actor.stateEndsAtMs = now + 1500L;
        }
    }

    private void tickClimbingLadder(World w, SlumsActor actor, Entity ent, long now) {
        LadderLink link = actor.activeLadder;
        if (link == null || actor.moveTarget == null) {
            setNpcGravity(ent, true);
            actor.activeLadder = null;
            actor.ladderStepTicks = 0;
            actor.activeNavTarget = null;
            actor.state = AiState.IDLE;
            return;
        }

        if (actor.ladderStepTicks == 0) {
            if (ent.getLocation().distanceSquared(actor.moveTarget) <= 1.8 * 1.8) {
                actor.npc.getNavigator().cancelNavigation();
                actor.activeNavTarget = null;
                setNpcGravity(ent, false);
                ent.setVelocity(new Vector(0, 0, 0));
                double startY = actor.climbingUp ? link.baseY() : (link.topY() + 0.6);
                float climbYaw = ladderIntoYaw(link.facing());
                Location latch = new Location(w, link.x() + 0.5, startY, link.z() + 0.5, climbYaw, 0f);
                safeTeleportNpc(actor, latch);
                actor.ladderStepTicks = 1;
            } else if (now >= actor.stateEndsAtMs) {
                actor.activeLadder = null;
                actor.activeNavTarget = null;
                if (actor.pendingFleeGoal != null && marchPhase != MarchPhase.IDLE) {
                    Location cur = ent.getLocation();
                    BunkerSpot groundAlt = claimBestBunkerExcluding(cur, false, actor.claimedBunker);
                    if (groundAlt != null) {
                        releaseBunker(actor);
                        actor.claimedBunker = groundAlt;
                        int occ = bunkerOccupants.merge(groundAlt.id(), 1, Integer::sum) - 1;
                        actor.bunkerSlotIndex = occ;
                        actor.pendingFleeGoal = computeBunkerSlotLocation(w, groundAlt, occ);
                    }
                    actor.fleeStallStrikes = 0;
                    actor.nextFleeRerouteAtMs = now + 7_000L;
                    assignPlannedRoute(actor, cur, actor.pendingFleeGoal);
                    actor.state = AiState.FLEEING_BUNKER;
                    actor.stateEndsAtMs = now + 10_000L;
                    return;
                }
                actor.pendingFleeGoal = null;
                actor.state = AiState.IDLE;
            } else {
                float spd = actor.pendingFleeGoal != null ? (float) fleeSpeed : (float) ambientSpeed;
                driveNavigation(actor, ent, actor.moveTarget, spd, now);
            }
        }
        // Climbing ticks >= 1 run smoothly at 20Hz inside stepLadderSmooth20Hz
    }

    private void stepLadderSmooth20Hz(World w, SlumsActor actor, long now) {
        if (actor.npc == null || !actor.npc.isSpawned() || actor.npc.getEntity() == null || actor.activeLadder == null) {
            actor.activeLadder = null;
            actor.ladderStepTicks = 0;
            actor.state = AiState.IDLE;
            return;
        }
        Entity ent = actor.npc.getEntity();
        LadderLink link = actor.activeLadder;
        double curY = ent.getLocation().getY();
        double targetY = actor.climbingUp ? (link.topY() + 1.0) : link.baseY();
        double diff = targetY - curY;

        if (Math.abs(diff) <= 0.22) {
            Location deckExit = computeLadderApproachSpot(w, link, actor.climbingUp);
            setNpcGravity(ent, true);
            ent.setVelocity(new Vector(0, 0, 0));
            safeTeleportNpc(actor, deckExit);
            actor.activeLadder = null;
            actor.ladderStepTicks = 0;
            actor.activeNavTarget = null;
            if (actor.pendingFleeGoal != null && marchPhase != MarchPhase.IDLE) {
                Location goal = actor.pendingFleeGoal;
                actor.fleeStallStrikes = 0;
                actor.nextFleeRerouteAtMs = now + 7_000L;
                assignPlannedRoute(actor, deckExit, goal);
                actor.state = AiState.FLEEING_BUNKER;
                actor.stateEndsAtMs = now + 10_000L;
                return;
            }
            actor.pendingFleeGoal = null;
            actor.state = AiState.IDLE;
            actor.stateEndsAtMs = now + 1500L;
            return;
        }

        double nextY = curY + Math.signum(diff) * 0.14;
        float climbYaw = ladderIntoYaw(link.facing());
        Location step = new Location(w, link.x() + 0.5, nextY, link.z() + 0.5, climbYaw, 0f);
        ent.setVelocity(new Vector(0, 0, 0));
        safeTeleportNpc(actor, step);
        if ((actor.ladderStepTicks++ % 5) == 0) swingNpcArm(actor.npc);
    }

    private static Location computeLadderApproachSpot(World w, LadderLink l, boolean topDeck) {
        int targetY = topDeck ? (l.topY() + 1) : l.baseY();
        int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}}; // 0=NORTH, 1=SOUTH, 2=WEST, 3=EAST
        // Ladder facing always points out into open air, opposite the wall it is mounted on.
        // At both bottom and top in the Slums treehouses, valid standing platforms sit in the facing (away-from-wall) direction.
        int facingIdx = switch (l.facing().toUpperCase(Locale.ROOT)) {
            case "NORTH" -> 0;
            case "SOUTH" -> 1;
            case "WEST" -> 2;
            default -> 3; // EAST
        };
        int wallIdx = facingIdx ^ 1; // opposite facing = wall block
        int[] order = topDeck
                ? new int[]{facingIdx, (facingIdx + 2) % 4, (facingIdx + 3) % 4}
                : new int[]{facingIdx, (facingIdx + 2) % 4, (facingIdx + 3) % 4, wallIdx};
        int maxDist = topDeck ? 2 : 1;

        for (int dist = 1; dist <= maxDist; dist++) {
            for (int dirIdx : order) {
                int[] d = dirs[dirIdx];
                int cx = l.x() + d[0] * dist;
                int cz = l.z() + d[1] * dist;
                double wy = NpcNavHelper.findWalkableY(w, cx, targetY, cz, topDeck ? 2 : 1);
                if (Math.abs(wy - targetY) > (topDeck ? 1.6 : 1.2)) continue;
                Location cand = new Location(w, cx + 0.5, wy, cz + 0.5, ladderAwayYaw(l.facing()), 0f);
                if (w.getBlockAt(cx, (int) Math.floor(wy) - 1, cz).getType().isSolid()
                        && NpcLearningBrain.isCleanOpenSpot(cand)
                        && !NpcLearningBrain.isTrappedInGeometry(cand)) {
                    return cand;
                }
            }
        }
        return new Location(w, l.x() + 0.5, targetY, l.z() + 0.5, ladderAwayYaw(l.facing()), 0f);
    }

    private static float ladderAwayYaw(String facing) {
        return switch (facing.toUpperCase(Locale.ROOT)) {
            case "NORTH" -> 180f; // looking NORTH away from SOUTH wall
            case "SOUTH" -> 0f;   // looking SOUTH away from NORTH wall
            case "WEST" -> 90f;   // looking WEST away from EAST wall
            default -> 270f;      // looking EAST away from WEST wall
        };
    }

    private static float ladderIntoYaw(String facing) {
        return switch (facing.toUpperCase(Locale.ROOT)) {
            case "NORTH" -> 0f;   // facing SOUTH into wall
            case "SOUTH" -> 180f; // facing NORTH into wall
            case "WEST" -> 270f;  // facing EAST into wall
            default -> 90f;       // facing WEST into wall
        };
    }

    private static void setNpcGravity(Entity ent, boolean gravity) {
        if (ent instanceof LivingEntity le) {
            try { le.setGravity(gravity); } catch (Throwable ignored) {}
        }
    }

    private void seatOnPoi(World w, SlumsActor actor, ScannedPoi poi) {
        unseatCleanly(actor);
        double sitOffsetY = (poi.type() == PoiType.CUSHION) ? 0.15 : 0.25;
        Location seatLoc = new Location(w, poi.x(), poi.y() + sitOffsetY, poi.z(), poi.yaw(), 0f);
        ArmorStand stand = w.spawn(seatLoc, ArmorStand.class, as -> {
            as.setVisible(false);
            as.setMarker(true);
            as.setGravity(false);
            as.setSmall(true);
            as.setBasePlate(false);
            as.setSilent(true);
            as.setPersistent(false);
            as.addScoreboardTag(TAG_SLUMS_SEAT);
        });
        actor.seatEntity = stand;
        if (actor.npc != null && actor.npc.getEntity() != null) {
            Entity npcEnt = actor.npc.getEntity();
            safeTeleportNpc(actor, seatLoc);
            stand.addPassenger(npcEnt);
            ensureNameplateMounted(actor, npcEnt);
            npcEnt.setRotation(poi.yaw(), 0.0f);
        }
    }

    private void unseatCleanly(SlumsActor actor) {
        if (actor.seatEntity != null) {
            try {
                actor.seatEntity.eject();
                if (actor.seatEntity.isValid()) actor.seatEntity.remove();
            } catch (Throwable ignored) {}
            actor.seatEntity = null;
        }
    }

    private void releasePoi(SlumsActor actor) {
        if (actor.claimedPoi != null) {
            claimedPois.remove(actor.claimedPoi.id());
            actor.claimedPoi = null;
        }
    }

    private @Nullable BunkerSpot claimBestBunker(Location from, boolean preferUpper) {
        return claimBestBunker(from, preferUpper, null);
    }

    private @Nullable BunkerSpot claimBestBunker(Location from, boolean preferUpper, @Nullable BunkerSpot excluded) {
        List<BunkerSpot> list = worldService.getBunkers();
        if (list.isEmpty()) return null;
        BunkerSpot best = null;
        double bestScore = Double.MAX_VALUE;
        for (BunkerSpot b : list) {
            if (excluded != null && b.id().equalsIgnoreCase(excluded.id())) continue;
            int cur = bunkerOccupants.getOrDefault(b.id(), 0);
            if (cur >= b.capacity()) continue;
            double d = Math.pow(b.x() - from.getX(), 2) + Math.pow(b.y() - from.getY(), 2) + Math.pow(b.z() - from.getZ(), 2);
            boolean isUpper = b.y() >= 135.5;
            double penalty = (preferUpper == isUpper) ? 0.0 : 400.0;
            if (d + penalty < bestScore) {
                bestScore = d + penalty;
                best = b;
            }
        }
        // If all bunkers reached nominal capacity, overflow-share nearest alternate bunker rather than crouching in road
        if (best == null) {
            for (BunkerSpot b : list) {
                if (excluded != null && b.id().equalsIgnoreCase(excluded.id()) && list.size() > 1) continue;
                int cur = bunkerOccupants.getOrDefault(b.id(), 0);
                double d = Math.pow(b.x() - from.getX(), 2) + Math.pow(b.y() - from.getY(), 2) + Math.pow(b.z() - from.getZ(), 2) + (cur * 6.0);
                if (d < bestScore) {
                    bestScore = d;
                    best = b;
                }
            }
        }
        if (best != null) {
            bunkerOccupants.merge(best.id(), 1, Integer::sum);
        }
        return best;
    }

    private @Nullable BunkerSpot claimBestBunkerExcluding(Location from, boolean preferUpper, @Nullable BunkerSpot excluded) {
        List<BunkerSpot> list = worldService.getBunkers();
        BunkerSpot best = null;
        double bestScore = Double.MAX_VALUE;
        for (BunkerSpot b : list) {
            if (excluded != null && b.id().equalsIgnoreCase(excluded.id())) continue;
            int cur = bunkerOccupants.getOrDefault(b.id(), 0);
            if (cur >= b.capacity()) continue;
            double d = Math.pow(b.x() - from.getX(), 2) + Math.pow(b.y() - from.getY(), 2) + Math.pow(b.z() - from.getZ(), 2);
            boolean isUpper = b.y() >= 135.5;
            double penalty = (preferUpper == isUpper) ? 0.0 : 350.0;
            if (d + penalty < bestScore) {
                bestScore = d + penalty;
                best = b;
            }
        }
        if (best == null && excluded != null && list.size() > 1) {
            for (BunkerSpot b : list) {
                if (b.id().equalsIgnoreCase(excluded.id())) continue;
                int cur = bunkerOccupants.getOrDefault(b.id(), 0);
                double d = Math.pow(b.x() - from.getX(), 2) + Math.pow(b.y() - from.getY(), 2) + Math.pow(b.z() - from.getZ(), 2) + (cur * 6.0);
                if (d < bestScore) {
                    bestScore = d;
                    best = b;
                }
            }
        }
        return best;
    }

    private void releaseBunker(SlumsActor actor) {
        if (actor.claimedBunker != null) {
            bunkerOccupants.computeIfPresent(actor.claimedBunker.id(), (k, v) -> v <= 1 ? null : v - 1);
            actor.claimedBunker = null;
        }
    }

    private void releaseAllFromBunkers() {
        bunkerOccupants.clear();
        for (SlumsActor a : actors.values()) {
            a.claimedBunker = null;
            a.pendingFleeGoal = null;
            a.activeNavTarget = null;
            if (a.npc != null && a.npc.isSpawned() && a.npc.getEntity() != null) {
                setNpcSneaking(a.npc.getEntity(), false);
            }
            if (a.state == AiState.FLEEING_BUNKER || a.state == AiState.HIDING_BUNKER) {
                a.state = AiState.IDLE;
            }
        }
    }

    // =========================================================================
    // Beggar Rumor & Street Trust Economy (Strictly Verified Rumors Only)
    // =========================================================================

    @EventHandler(priority = EventPriority.NORMAL)
    public void onSlumsNpcRightClick(NPCRightClickEvent event) {
        NPC npc = event.getNPC();
        if (!npc.data().has(TAG_SLUMS_ACTOR)) return;
        String id = npc.data().get(TAG_SLUMS_ACTOR);
        SlumsActor actor = actors.get(id);
        if (actor == null) return;

        Player p = event.getClicker();
        long now = System.currentTimeMillis();

        if (marchPhase != MarchPhase.IDLE) {
            showBubble(npc.getEntity(), "&#EF4444Not now—keep your head low!", 2200L);
            return;
        }

        if (actor.role == ActorRole.COMMONER) {
            NpcNavHelper.lookAt(npc, p.getLocation().add(0, 1.4, 0));
            if (now >= actor.nextBubbleAtMs) {
                actor.nextBubbleAtMs = now + 3500L;
                String msg = pickUniqueLine(actor, "commoner", LINES_COMMONER_CHAT);
                showBubble(npc.getEntity(), "&#CBD5E1" + msg, 6200L);
                DCMessage.sendInfo(p, "Slums Local: \"&#FFFFFF" + msg + "&#BAE6FD\"");
            }
            return;
        }

        // Beggar interaction: Food Share OR Sneak+Tip OR Rumor
        NpcNavHelper.lookAt(npc, p.getLocation().add(0, 1.4, 0));
        TrustRecord rec = trustStore.getOrCreate(p.getUniqueId(), p.getName());
        ItemStack hand = p.getInventory().getItemInMainHand();

        if (hand.getType().isEdible()) {
            if (now - rec.lastTipAtMs < 4000L) return;
            rec.lastTipAtMs = now;
            if (hand.getAmount() > 1) hand.setAmount(hand.getAmount() - 1);
            else p.getInventory().setItemInMainHand(null);

            rec.foodShared++;
            TrustTier before = TrustTier.fromScore(rec.score);
            TrustTier after = trustStore.addScore(p.getUniqueId(), p.getName(), 10);
            p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EAT, 0.85f, 1.0f);
            swingNpcArm(npc);
            DCMessage.sendGeneral(p, "You shared food with the beggar (&#FFFFFF+10 Street Trust&#0CBF93, total &#FFFFFF"
                    + rec.score + "&#0CBF93 [" + after.hexColor() + after.displayName() + "&#0CBF93]).");
            if (after != before) {
                DCMessage.sendInfo(p, "Street Trust standing rose to " + after.hexColor() + after.displayName() + "&#BAE6FD.");
            }
            deliverVerifiedRumor(p, npc.getEntity(), actor, after);
            return;
        }

        double effTipCost = computeEffectiveTipCost(TrustTier.fromScore(rec.score));
        if (p.isSneaking()) {
            if (now - rec.lastTipAtMs < 4000L) return;
            rec.lastTipAtMs = now;
            if (effTipCost > 0.0 && !withdrawVault(p, effTipCost)) {
                DCMessage.sendError(p, "You need &#FFFFFF$" + (int) effTipCost + " &#FCA5A5to toss a street tip.");
                return;
            }
            if (effTipCost > 0.0) rec.coinsTipped++;
            TrustTier before = TrustTier.fromScore(rec.score);
            TrustTier after = effTipCost > 0.0
                    ? trustStore.addScore(p.getUniqueId(), p.getName(), 6)
                    : before;
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f);
            swingNpcArm(npc);
            if (effTipCost > 0.0) {
                DCMessage.sendGeneral(p, "Tossed &#FFFFFF$" + (int) effTipCost + " &#0CBF93(&#FFFFFF+6 Street Trust&#0CBF93, total &#FFFFFF"
                        + rec.score + "&#0CBF93 [" + after.hexColor() + after.displayName() + "&#0CBF93]).");
            } else {
                DCMessage.sendGeneral(p, "Syndicate Blood perk — free street intel ([" + after.hexColor() + after.displayName() + "&#0CBF93]).");
            }
            if (after != before) {
                DCMessage.sendInfo(p, "Street Trust standing rose to " + after.hexColor() + after.displayName()
                        + " &#BAE6FD(Smuggler discounts & lower bribes unlocked!).");
            }
            deliverVerifiedRumor(p, npc.getEntity(), actor, after);
            return;
        }

        if (now - rec.lastRumorAtMs < 2500L) return;
        rec.lastRumorAtMs = now;
        TrustTier tier = TrustTier.fromScore(rec.score);
        deliverVerifiedRumor(p, npc.getEntity(), actor, tier);
        DCMessage.sendHelp(p, "Tip: Sneak + Right-Click for &#FFFFFF"
                + (effTipCost <= 0.0 ? "FREE intel" : "$" + (int) effTipCost)
                + " &#CBD5E1or share food for +10 Trust (standing: "
                + tier.hexColor() + tier.displayName() + " &#FFFFFF" + rec.score
                + "&#CBD5E1 — unlocks up to 30% Smuggler discount & -20% risk!).");
    }

    private double computeEffectiveTipCost(TrustTier tier) {
        return switch (tier) {
            case KNOWN_FACE -> Math.round(tipCost * 0.75);
            case STREET_EAR -> Math.round(tipCost * 0.50);
            case SYNDICATE_BLOOD -> 0.0;
            default -> tipCost;
        };
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onSlumsNpcLeftClick(NPCLeftClickEvent event) {
        NPC npc = event.getNPC();
        if (!npc.data().has(TAG_SLUMS_ACTOR)) return;
        String id = npc.data().get(TAG_SLUMS_ACTOR);
        SlumsActor actor = actors.get(id);
        if (actor == null || actor.isStoryline) return;

        Player p = event.getClicker();
        TrustRecord rec = trustStore.getOrCreate(p.getUniqueId(), p.getName());
        long now = System.currentTimeMillis();
        if (now - rec.lastAssaultAtMs < 3000L) return;
        rec.lastAssaultAtMs = now;

        trustStore.addScore(p.getUniqueId(), p.getName(), -4);
        showBubble(npc.getEntity(), "&#FCA5A5Hey! Keep your hands to yourself!", 2200L);
        DCMessage.sendWarning(p, "Hurting Undercity folk costs Street Trust (&#FFFFFF-4 Trust&#FDE047, remaining &#FFFFFF" + rec.score + "&#FDE047).");
    }

    private void deliverVerifiedRumor(Player p, Entity npcEntity, SlumsActor actor, TrustTier tier) {
        List<String> rumors = new ArrayList<>();

        long secUntilMarch = Math.max(0L, (nextAutoMarchAtMs - System.currentTimeMillis()) / 1000L);
        rumors.add("Crimson patrol sweeps down this lane in about " + secUntilMarch + " seconds—watch the alley doors.");

        List<DeadDropEntry> verifiedDrops = worldService.getVerifiedDeadDrops();
        PortalLink activePortal = worldService.getActivePortalLink();

        if (tier.ordinal() >= TrustTier.KNOWN_FACE.ordinal()) {
            if (!verifiedDrops.isEmpty()) {
                DeadDropEntry dd = verifiedDrops.get(ThreadLocalRandom.current().nextInt(verifiedDrops.size()));
                if (tier.ordinal() >= TrustTier.STREET_EAR.ordinal()) {
                    rumors.add("Word says the next Syndicate dead-drop stash is " + dd.landmarkLabel() + ".");
                } else {
                    rumors.add("Heard smugglers hid a real drop around elevation Y" + dd.y() + "—prove a bit more trust for the exact landmark.");
                }
            } else {
                rumors.add("No Syndicate dead-drops are tagged down here right now—don't trust tall tales.");
            }
        }

        if (tier.ordinal() >= TrustTier.SYNDICATE_BLOOD.ordinal()) {
            if (activePortal != null) {
                rumors.add("Shifting Black Market frequency is open right now " + activePortal.landmarkHint()
                        + " (rotates in ~" + activePortal.remainingSeconds() + "s).");
            } else {
                rumors.add("The Black Market smugglers haven't linked any shifting backroom portals tonight.");
            }
        } else if (tier.ordinal() >= TrustTier.STREET_EAR.ordinal()) {
            if (activePortal != null) {
                rumors.add("A Black Market backroom frequency is active somewhere in slums_main... reach Syndicate Blood trust (80+) for the exact doorway.");
            }
        }

        String line = pickUniqueLine(actor, "rumor_" + tier.name(), rumors);
        showBubble(npcEntity, "&#FDE047" + line, 6500L);
        DCMessage.sendInfo(p, "Street Whisper [" + tier.hexColor() + tier.displayName() + "&#BAE6FD]: \"&#FFFFFF" + line + "&#BAE6FD\"");
    }

    // =========================================================================
    // Utilities & Commands (/lowercity npcai slums <...>)
    // =========================================================================

    private static String pickUniqueLine(SlumsActor actor, String key, List<String> pool) {
        if (pool.isEmpty()) return "...";
        if (pool.size() == 1) return pool.get(0);
        int last = actor.circularLineIdx.getOrDefault(key, -1);
        int next = ThreadLocalRandom.current().nextInt(pool.size());
        if (next == last) next = (next + 1) % pool.size();
        actor.circularLineIdx.put(key, next);
        return pool.get(next);
    }

    private static void setNpcSneaking(Entity ent, boolean sneak) {
        if (ent instanceof Player p) {
            try {
                p.setSneaking(sneak);
                p.setPose(sneak ? Pose.SNEAKING : Pose.STANDING, true);
            } catch (Throwable ignored) {}
        }
    }

    private static void swingNpcArm(NPC npc) {
        if (npc == null || !npc.isSpawned() || npc.getEntity() == null) return;
        if (npc.getEntity() instanceof Player p) {
            try { p.swingMainHand(); } catch (Throwable ignored) {}
        } else if (npc.getEntity() instanceof LivingEntity le) {
            try { le.swingMainHand(); } catch (Throwable ignored) {}
        }
    }

    private void mountNameplate(SlumsActor actor, Entity entity, String rawColoredName) {
        if (entity == null || !entity.isValid() || entity.getWorld() == null || rawColoredName.isEmpty()) return;
        if (actor.nameplateDisplay != null && actor.nameplateDisplay.isValid()) {
            try { actor.nameplateDisplay.remove(); } catch (Throwable ignored) {}
        }
        TextDisplay td = entity.getWorld().spawn(entity.getLocation().add(0, 2.0, 0), TextDisplay.class, d -> {
            d.text(ColorUtil.toComponent(rawColoredName));
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setSeeThrough(false);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(110, 14, 16, 22));
            d.setViewRange(0.45f);
            d.setPersistent(false);
            d.setTransformation(new Transformation(
                    new Vector3f(0f, 0.24f, 0f),
                    new AxisAngle4f(),
                    new Vector3f(1f, 1f, 1f),
                    new AxisAngle4f()));
            d.addScoreboardTag(TAG_SLUMS_BUBBLE);
        });
        actor.nameplateDisplay = td;
        try { entity.addPassenger(td); } catch (Throwable ignored) {}
    }

    private void ensureNameplateMounted(SlumsActor actor, Entity entity) {
        if (actor.coloredNameplate.isEmpty() || entity == null || !entity.isValid()) return;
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

    private void safeTeleportNpc(SlumsActor actor, Location dest) {
        if (actor.npc == null || dest == null || dest.getWorld() == null) return;
        Entity ent = actor.npc.getEntity();
        List<Entity> prevPassengers = new ArrayList<>();
        if (ent != null) {
            for (Entity p : new ArrayList<>(ent.getPassengers())) {
                prevPassengers.add(p);
                try { ent.removePassenger(p); } catch (Throwable ignored) {}
            }
        }
        actor.npc.teleport(dest, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN);
        Entity afterEnt = actor.npc.getEntity();
        if (afterEnt != null && afterEnt.isValid()) {
            for (Entity p : prevPassengers) {
                if (p.isValid()) {
                    try {
                        p.teleport(dest.clone().add(0, 2.0, 0));
                        afterEnt.addPassenger(p);
                    } catch (Throwable ignored) {}
                }
            }
        }
    }

    private boolean safeStepBriskToward(SlumsActor actor, Location target, double stepLen) {
        if (actor.npc == null || actor.npc.getEntity() == null) return false;
        Entity ent = actor.npc.getEntity();
        List<Entity> prevPassengers = new ArrayList<>();
        for (Entity p : new ArrayList<>(ent.getPassengers())) {
            prevPassengers.add(p);
            try { ent.removePassenger(p); } catch (Throwable ignored) {}
        }
        boolean stepped = NpcNavHelper.stepBriskToward(actor.npc, target, stepLen);
        Entity afterEnt = actor.npc.getEntity();
        if (afterEnt != null && afterEnt.isValid()) {
            for (Entity p : prevPassengers) {
                if (p.isValid()) {
                    try {
                        p.teleport(afterEnt.getLocation().add(0, 2.0, 0));
                        afterEnt.addPassenger(p);
                    } catch (Throwable ignored) {}
                }
            }
        }
        return stepped;
    }

    private void purgeOrphanedSlumsDisplays(@Nullable World w) {
        if (w == null) return;
        Set<UUID> validIds = new HashSet<>();
        for (SlumsActor a : actors.values()) {
            if (a.nameplateDisplay != null && a.nameplateDisplay.isValid()) {
                validIds.add(a.nameplateDisplay.getUniqueId());
            }
        }
        synchronized (bubbles) {
            for (ActiveBubble b : bubbles) {
                b.bubble().collectValidIds(validIds);
            }
        }
        for (TextDisplay td : w.getEntitiesByClass(TextDisplay.class)) {
            if (td.getScoreboardTags().contains(TAG_SLUMS_BUBBLE) && !validIds.contains(td.getUniqueId())) {
                td.remove();
            }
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

        // Replace any existing mounted bubble on this NPC so bubbles never stack
        synchronized (bubbles) {
            Iterator<ActiveBubble> it = bubbles.iterator();
            while (it.hasNext()) {
                ActiveBubble existing = it.next();
                if (existing.anchor().equals(entity)) {
                    existing.bubble().unmountAndRemove(existing.anchor());
                    it.remove();
                }
            }
        }

        dc.dcessentials.modules.npc.model.NpcFactionTheme theme = dc.dcessentials.modules.npc.model.NpcFactionTheme.SLUMS;
        for (NPC g : marchGuards) {
            if (g.isSpawned() && entity.equals(g.getEntity())) {
                theme = dc.dcessentials.modules.npc.model.NpcFactionTheme.EMPIRE;
                break;
            }
        }
        var layered = dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.spawnWorldBubble(
                at, theme, rawMsg, TAG_SLUMS_BUBBLE, new Vector3f(0f, 1.04f, 0f));
        if (layered == null) return;
        layered.ensureMountedOn(entity);
        bubbles.add(new ActiveBubble(layered, entity, System.currentTimeMillis() + Math.max(4800L, durationMs)));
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

    private boolean withdrawVault(Player player, double amount) {
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            var rsp = Bukkit.getServicesManager().getRegistration(econClass);
            if (rsp == null) return false;
            Object econ = rsp.getProvider();
            Method has = econClass.getMethod("has", OfflinePlayer.class, double.class);
            boolean enough = (boolean) has.invoke(econ, player, amount);
            if (!enough) return false;
            Method withdraw = econClass.getMethod("withdrawPlayer", OfflinePlayer.class, double.class);
            Object resp = withdraw.invoke(econ, player, amount);
            if (resp == null) return false;
            return (boolean) resp.getClass().getMethod("transactionSuccess").invoke(resp);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void despawnAll() {
        stopMarch("Service shutdown");
        miceController.despawnAll();
        synchronized (bubbles) {
            for (ActiveBubble b : bubbles) {
                b.bubble().removeAll();
            }
            bubbles.clear();
        }
        for (SlumsActor a : actors.values()) {
            if (a.nameplateDisplay != null) {
                try { if (a.nameplateDisplay.isValid()) a.nameplateDisplay.remove(); } catch (Throwable ignored) {}
                a.nameplateDisplay = null;
            }
            if (a.npc != null && a.npc.isSpawned() && a.npc.getEntity() != null) {
                setNpcGravity(a.npc.getEntity(), true);
            }
            unseatCleanly(a);
            releasePoi(a);
            if (!a.isStoryline && a.npc != null) {
                try { a.npc.destroy(); } catch (Throwable ignored) {}
            }
        }
        actors.clear();
        claimedPois.clear();
        bunkerOccupants.clear();
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!event.getWorld().getName().equalsIgnoreCase(worldService.getSlumsWorldName())) return;
        for (Entity e : event.getChunk().getEntities()) {
            if (e.getScoreboardTags().contains(TAG_SLUMS_SEAT) || e.getScoreboardTags().contains(TAG_SLUMS_BUBBLE)) {
                e.remove();
            }
        }
    }

    // =========================================================================
    // Command Interface (/lowercity npcai slums <...>)
    // =========================================================================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("dragoncote.admin") && !sender.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(sender, "You lack permission to manage Slums NPC AI.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("status") || args[0].equalsIgnoreCase("info")) {
            long b = actors.values().stream().filter(a -> a.role == ActorRole.BEGGAR).count();
            long c = actors.values().stream().filter(a -> a.role == ActorRole.COMMONER).count();
            long d = actors.values().stream().filter(a -> a.isStoryline).count();
            DCMessage.sendInfo(sender, "Slums AI (" + (paused ? "&#FCA5A5PAUSED" : "&#55FF55ACTIVE")
                    + "&#BAE6FD): Beggars=&#FFFFFF" + b + "/" + effectiveBeggarTarget()
                    + "&#BAE6FD, Commoners=&#FFFFFF" + c + "/" + effectiveCommonerTarget()
                    + "&#BAE6FD, Mice=&#FFFFFF" + miceController.getActiveCount() + "/" + miceTarget
                    + "&#BAE6FD, DCNPC=&#FFFFFF" + d
                    + "&#BAE6FD, March=&#FFFFFF" + marchPhase.name()
                    + "&#BAE6FD, Guards=&#FFFFFF" + marchGuards.size()
                    + "&#BAE6FD, Trusted Players=&#FFFFFF" + trustStore.getTrackedPlayerCount() + "&#BAE6FD.");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "march" -> {
                if (worldService.getMarchWaypointCount() < 2) {
                    DCMessage.sendError(sender, "Place at least 2 March waypoints with &#FFFFFF/lc slums marchwand &#FCA5A5first.");
                    return true;
                }
                boolean forceRaid = args.length >= 2 && args[1].equalsIgnoreCase("raid");
                triggerMarchNow(forceRaid);
                DCMessage.sendGeneral(sender, "Triggered Slums &#FFFFFF2x4 CRIMSON_MINION &#0CBF93patrol march"
                        + (forceRaid ? " &#0CBF93(Bunker Raid forced)." : "."));
            }
            case "stopmarch" -> {
                stopMarch("Admin stop");
                DCMessage.sendWarning(sender, "Halted active Slums patrol march and released NPCs from bunkers.");
            }
            case "respawn" -> {
                despawnAll();
                World w = Bukkit.getWorld(worldService.getSlumsWorldName());
                if (w != null) {
                    syncAmbientPopulation(w);
                    syncStorylineSlumsNpcs(w);
                }
                DCMessage.sendGeneral(sender, "Respawned Slums AI actors cleanly.");
            }
            case "pause" -> {
                paused = true;
                DCMessage.sendWarning(sender, "Paused Slums AI engine.");
            }
            case "resume" -> {
                paused = false;
                DCMessage.sendGeneral(sender, "Resumed Slums AI engine.");
            }
            case "trust" -> handleTrustCommand(sender, args);
            case "brain" -> handleBrainCommand(sender, args);
            case "reload" -> {
                loadConfig();
                trustStore.load();
                learningBrain.load();
                DCMessage.sendGeneral(sender, "Reloaded Slums AI, Street Trust & Learning Brain configs.");
            }
            default -> {
                DCMessage.sendHelp(sender, "Usage: &#FFFFFF/" + label + " <status|march|stopmarch|respawn|pause|resume|trust|brain|reload>");
            }
        }
        return true;
    }

    private void handleBrainCommand(CommandSender sender, String[] args) {
        String op = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "stats";
        if (op.equals("reset")) {
            learningBrain.reset();
            DCMessage.sendWarning(sender, "Cleared Slums Learning Brain spatial memory.");
            return;
        }
        if (op.equals("show") && sender instanceof Player p) {
            learningBrain.visualizeNear(p);
            DCMessage.sendInfo(p, "Visualizing learned Safe Nodes (&#55FF55green&#BAE6FD) & Hazard Cells (&#EF4444flame&#BAE6FD) nearby.");
            return;
        }
        DCMessage.sendInfo(sender, "DCE Spatial Learning Brain: SafeNodes=&#FFFFFF" + learningBrain.getSafeNodeCount()
                + "&#BAE6FD, LearnedHazards=&#FFFFFF" + learningBrain.getHazardCount()
                + "&#BAE6FD, SafeTrips=&#FFFFFF" + learningBrain.getTotalSuccessfulTrips()
                + "&#BAE6FD, StuckRecoveries=&#FFFFFF" + learningBrain.getTotalStuckRecoveries()
                + "&#BAE6FD, BoundaryRecalls=&#FFFFFF" + learningBrain.getTotalBoundaryRecalls() + "&#BAE6FD.");
    }

    private void handleTrustCommand(CommandSender sender, String[] args) {
        if (args.length < 3) {
            DCMessage.sendHelp(sender, "Usage: &#FFFFFF/lc npcai slums trust <player> <get|set|add> [amount]");
            return;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        String op = args[2].toLowerCase(Locale.ROOT);
        if (op.equals("get")) {
            int score = trustStore.getScore(target.getUniqueId());
            TrustTier tier = TrustTier.fromScore(score);
            DCMessage.sendInfo(sender, "&#FFFFFF" + args[1] + " &#BAE6FDStreet Trust: &#FFFFFF" + score + " &#BAE6FD[" + tier.hexColor() + tier.displayName() + "&#BAE6FD]");
            return;
        }
        if (args.length < 4) {
            DCMessage.sendError(sender, "Specify an integer amount.");
            return;
        }
        int amt;
        try {
            amt = Integer.parseInt(args[3]);
        } catch (NumberFormatException e) {
            DCMessage.sendError(sender, "Invalid integer amount.");
            return;
        }
        if (op.equals("set")) {
            trustStore.setScore(target.getUniqueId(), target.getName(), amt);
        } else if (op.equals("add")) {
            trustStore.addScore(target.getUniqueId(), target.getName(), amt);
            trustStore.save();
        }
        int score = trustStore.getScore(target.getUniqueId());
        TrustTier tier = TrustTier.fromScore(score);
        DCMessage.sendGeneral(sender, "Updated &#FFFFFF" + args[1] + " &#0CBF93Street Trust -> &#FFFFFF" + score + " &#0CBF93[" + tier.hexColor() + tier.displayName() + "&#0CBF93]");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            return List.of("status", "march", "stopmarch", "respawn", "pause", "resume", "trust", "brain", "reload")
                    .stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("march")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return List.of("raid").stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("brain")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return List.of("stats", "show", "reset").stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("trust")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(p)).toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("trust")) {
            String p = args[2].toLowerCase(Locale.ROOT);
            return List.of("get", "set", "add").stream().filter(s -> s.startsWith(p)).toList();
        }
        return Collections.emptyList();
    }
}
