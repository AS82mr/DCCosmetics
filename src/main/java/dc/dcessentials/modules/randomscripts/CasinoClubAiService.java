package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.core.util.PluginPaths;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.ai.NpcLearningBrain;
import dc.dcessentials.modules.npc.ai.NpcLearningBrain.HazardType;
import dc.dcessentials.modules.npc.listener.CitizensNpcListener;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.skin.SkinProcessor;
import dc.dcessentials.modules.npc.venue.NpcNavHelper;
import dc.dcessentials.modules.npc.venue.VenueZoneType;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCLeftClickEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.trait.LookClose;
import net.citizensnpcs.trait.SkinTrait;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.ChunkLoadEvent;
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
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Modular Time-Based Nightclub &amp; Venue Patron AI Engine ({@code Events/casino_club_ai.yml}).
 * <p>
 * Drives regular club clients + modularly attached DCNPC storyline characters across:
 * <ul>
 *   <li>Nighttime crowds behind &amp; around placed DJ decks and on the LED dance floor</li>
 *   <li>Ordering colorful drinks along the Bar strip {@code (113, 130, 280..286)}</li>
 *   <li>Sitting &amp; chatting on {@code nightclub_chair_brown} bar stools and 2-seat {@code nightclub_sofa_long} couches</li>
 *   <li>Daylight cool-down (2 bar/lounge regulars + 1 solo weirdo dancing on the floor)</li>
 * </ul>
 */
public class CasinoClubAiService implements Listener, CommandExecutor, TabCompleter {

    // Clean non-YouTuber casual/city signed skin presets for default club patrons & security
    private static final Set<String> LEGACY_YOUTUBER_SKINS = Set.of(
            "dream", "grian", "ldshadowlady", "mumbo", "shubbleyt",
            "bdoubleo100", "pearlescentmoon", "etho", "geminitay"
    );

    private static final String BOUNCER_SKIN_VALUE =
            "ewogICJ0aW1lc3RhbXAiIDogMTczMDI4NDcyNDQ3MCwKICAicHJvZmlsZUlkIiA6ICIxNTY3ODg4YTAwYWY0ODc2YjYyNTI3YTNiOGY3YTdlYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJUb3NoaW9YdHJlbWUiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNGM5ZDk0ODE4YjkyOGExYzgyZTI4YzJkYTg4YjFiNTE4MmE4ZTIzOGQ0YTZiNjVhZmZjODEzNGIyZDNjODg0NiIKICAgIH0KICB9Cn0=";
    private static final String BOUNCER_SKIN_SIG =
            "dgZdfxag/wpf4af8eblx346bMSFUHhXolHrrqCzPbp158hQQbHbpqEhbX1JbzVQTBibMruzEsxxE09xRsWPNLwCQYVqh7iUj2t9oG9mzj6Np90+SqV68t0CPm5t9voU+Eec9EFUCgTFHyJPHKGNvi5N+Cxr40lEr8LWSnkaHCR8lEsmWHzcFnbTfggBVeXnQBFvH4ek8lLfcvZASnhVyK+GvS2QWP1iTNh71wB4aqQTxGtc7xKLjH/SLUSCiuIG9d63+agNWpOQ/lDMNl+5YrRtEOdbgnKt7Ug6dnMtnAFtrA+WuJsvhKDeVlWkBdnzwLnhGRYub2NIRlTLLgKR7cDYPLmUjyen4S16fmNZc8dFv2YyNdnrq5LCMZ5I+GD7szabKuXc4+ysqTvsmnmpuW58A1S7wzL/3lIcz5C9iho8nRvwAPtiaibd+aVdJMprzThhRcRm4DpIm3JPSB3SRmr/3aAK1EtzSRJduxChNFLd9g1mRa+fjHOp8WWPrDryLx2q7VFqmKjHwR6DA0Y887VGQQgCe3COuVie1lzvlHffwPyhhRvLSf4wWy9jNFkdj7bLNabJ2E03u/ivfv+M60Dyksyvp6bbGUfXWWo3V38h9Y9T9Klry45VYKBDsVt++qkXABWf+Pm56hsZfCXDmI5HKuSE3OgXTmioB/b/OHJo=";

    private static final Map<String, String[]> DEFAULT_PATRON_SKINS = createDefaultPatronSkins();

    private static Map<String, String[]> createDefaultPatronSkins() {
        Map<String, String[]> m = new LinkedHashMap<>(Map.of(
            "ziggy", new String[]{
                    "xZydueLx",
                    "ewogICJ0aW1lc3RhbXAiIDogMTY2Njc4NDIzNzE4NSwKICAicHJvZmlsZUlkIiA6ICIzOTdlMmY5OTAyNmI0NjI1OTcyNTM1OTNjODgyZjRmMyIsCiAgInByb2ZpbGVOYW1lIiA6ICJ4WnlkdWVMeCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9kNWM0ZWU1Y2UyMGFlZDllMzNlODY2YzY2Y2FhMzcxNzg2MDYyMzRiMzcyMTA4NGJmMDFkMTMzMjBmYjJlYjNmIiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=",
                    "J5raW3RDcKw7WhS0GjaQCyPY5ce+0nxfUpZHU4mbVfDOFRS25cy/6DYCOXkCBE+aOZ0aBl7i9tHzdXhtuDZRmve+JSHWpZM6Eo+SEG0O/5ichkpMmtfMCDKbaCQdt35FYLubp2Ht/GieUH2y0F7MFvjXZeSmxAt98s+FvNccSdFfds24l0C+/Vs0NL1lCvVFIcjEtXYGwaXhxZc/Lcl7CPtGx1c3HHpP1MpwNWNALXa6fWMznSx1+YzHQFfw5C1iR9/2r/l+iaboWbhz/q9S6XHUaqOdygfg7E2JIA22J0t4lHGYb4OD6XG3CbfFNBOtGkZ0oVEZTS2FZ4ZO+EZP4OYMJsob+VgqoyOD3sXdkfN8copSSz7yN4TNcc9cPq0cU1pdWOoJkdh/nUqGHNn8rzOoCcUpsw14Nzg25REV9zTQLGOyflernRcXhlWVEcg2RHUpptXbkwMw0omgbFj7ZlTD+C9WZ9NIaq6yLVeJA3txRqb/YAgjYa1+X3g/X1DHHeHpg925Rt5y9GtF9XrOfahwkO/eG8dGSHiAGYKYY0rspu4P9uSIac/9OXbb8ssEsiW0/xe/cTZsPQ5orD16u468o9nDupa0dGPzxUrKJ+8EqnqGFCbP0H+38N9/5iEsV49cyxk6L6PFPy4Mio/ejkU5WvWlbfYYiQ6W/tMPvyw="
            },
            "julian", new String[]{
                    "Vaatwastablet",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc2NDc3NTA0MDUyMiwKICAicHJvZmlsZUlkIiA6ICI0ZmNlNWJhYjJmMjI0MTdjYTk1YWVlYzA4OTRhMTY3OSIsCiAgInByb2ZpbGVOYW1lIiA6ICJWYWF0d2FzdGFibGV0IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2IxYmYyMDYxZWRmMjRlYzlhZGJmMmQ2ZWYzYzhjNWM2YjdhNTNiZWYyOWVlNWJhNDZiNjI0NTk1YTU1ZWYyOWUiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==",
                    "I8JdQ0ElKFj/qc6NaX3PNd9PQi8EpL2+XPrpNE7pdu9A4SX7K9uO4Vb3Tj3+b6IVtbtnL5rdJVTJ0Z0suC16z9eGuN1Xu1hmdbTKtzTphAIjnIHMRhpHUvtGMdAusZXKCIP+RVCxPshtj+Q1+DmMRpqhicLxS3E5yo8Z4WFfa+7Lwvrc3lSiDYAE6HXiu7H3V7ptBpDi9WddNgNObu02beuacN+hvjF3T5ouHhiol89+jAg004hFs5BHQcmqffBsH4VRhIMuAQrXAws3dhrGiE+YKUZLxVuo1/feu5//FXLPO0U3JEkt1cLJ02c8mpdIqkDYfQ0x3LIRoI77/ZMXhnlWRr6xPDFQmvqVjs1mV47Nk96Xg1lyk3ecmcIVuHb7Lsx5sSmxiLDRz0r0n5k5cOOuSK/0b2x/COZaVk0VWjTgy1D+CY6ASOuyRyZizbiW6Zny2ptJlZWF6YCLWXkqVhOZMliBgEYKe5e/0O9gFSIJCEcx3VCpzLX0MPYrDC7p7BdYqIlAxEm+Fgs9uPmcCGj8zgLyvDDVYZxG6wDCGLXagt0oC7XyDZsLSW+l/g7bxmVegm5d1mi/bysX8Kcq8AQwaabmcmEhH4XBG5JZD5dXU3wXzohrZCfOT/MOOv4PQx+EqEsG1mhrory49syDuizUuIjlHSJqkArULloq9VA="
            },
            "mina", new String[]{
                    "Not4Sale_GoAway",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc3Mjg1MTE4NDA3MCwKICAicHJvZmlsZUlkIiA6ICJjMWNjMTM5ZDFmMDk0MzdiOTM1OWMwODU4ZjNlMWVhNiIsCiAgInByb2ZpbGVOYW1lIiA6ICJOb3Q0U2FsZV9Hb0F3YXkiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNTg1ZDY4OGUzNzg5NDBhZmYzOTgxNjFlMzE2M2QzYzZkY2VhMjcyNjk4NjA3YTcwMzM0YTE2MTM4NzFhOTU1OSIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9",
                    "IQBoY2JnWWYxmML07N0lqDRtxxK1HonF2nPh3IZUjQ0UpS3LNUU8FPc7UD8h0m2OpQ1s5doLbX09h8IXmbLvcQ/lRDXYc5mTiic80uL8zLtaRWYpHNs3dQ24lFU0GgFAtdZXxq7NIkkGMs4sXdcRFiEMvaRwyDCmDTR8kr2obvKmr/0TGbbSaDb/iuLokUApAAQ2x7ziEcemEEfSsa42YZERC+VneZsLULomPnXDNokdp/yJe/e/EjFxDNybLBekEAp0ZzFWD6h6MeZ+iJWgpzw4Cutnenw661+HXR6ff2sU76/kcOQrUOW+VsRmN9Q70GErOYRI84x4GkZCjtWjMrcApRiHtkrZko+ho+JwySz8ztE/Zw8kQMqZIzUn2HnWteLd5tTvM3TtCr8063M7zg1goVF3s9y02xdvlzbYus0NDoGW3JUTX3iPVciA3GGVQcynOALUs8ICL02v8oQCZ+qQ73PrTO5TB/v6+aqfaJYreAp4XNl1l6ri9FZqEHRFEASN5+/HT/R5rZr+eBE0FUigec9RNQjchksVU82LBG4Qw2xzSUUX6riOeQ5HwRSexnzX5eApCgO99yhNTSaw1ghDL9zM0rxJ1q9niJjC5AZ8WKaHPW8FyBpqQyOmUCtO8hTkuO5USEd39cVRcQDbVPSz25CdzTihyWEfn55VN44="
            },
            "devon", new String[]{
                    "DashNetwork",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc0MzU4Mzk2MjU3OCwKICAicHJvZmlsZUlkIiA6ICIwNmY4YmNhNzc0NWY0OGIzYWVkMmMxMGY0MGMzN2VjYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJEYXNoTmV0d29yayIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS80NGFhZDhjMDc4YmI3YTJhMGM3NTM3MGVmNjk3MGIxZjIyNzU1ZmFjNzdlYzJjZGI0M2FiODliNDg4OTQzNjgiCiAgICB9CiAgfQp9",
                    "s6TDXudbYtmfPzXSjTAUEODtfDiQ8m8Zj0pJHIXCP6bxsNYvaX8fZ6CZrqSvpRp9rGgZVnAQjMdAixpaxFsf2TnY9PrsIH2SQjyd0E6uNfBkmUcVVr87QBfMkdOxVBrFx6Lv4dw3llenXwDIm4ANavjf80y0zj/sq4ZJth5rUx3yDaj4+Uo5Ror8voIYgYAmJfTLkYh+RWthPX/7Q0XsSIw+R/hylWVCNbssJFqFqJa1dJNbsiJE1XPOdCmG41JTFtIdPIUksP/wLPSijhh15tlNc3x/KNDBO30ryiaHnIv75DMdDd6cbgSNS3jrL3BEWd1R0/Hp5LjKvY1at54erow3QzAIoh6/DlYkiWdQu4JwG2XUZbYiRvORhE9dHf8WSKE000uG7aB5QkyYoGrncv2YfwG/H8GLMwoe/l94mgPdBY4nSRy0PFXzS9AEYUtusVW2XSuzS7WB/mdohRtAU5toE3nwDXDsQL6XnHj+WhUfbJoFhCq+zxpqH/iEYTTLEW++cAm7vFRqwuYKdJVemliya+EkqQOJV4YfkCpeGhb+dJWUexNKj2/cZ18emaCKoEMV9MYSEY3HqxLyQ0OQJYBM0i7O14gyjVJWUPSh2vLpf4TlgVzHKEbVAiMKRb16nroFG8k32WKGAKGvHj6l/2uV3IHj1QCwb572T4qIUTg="
            },
            "tessa", new String[]{
                    "Ichiinn",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5MzEwOTk4OTY3OCwKICAicHJvZmlsZUlkIiA6ICJhZDEwM2FhODMzNWM0ZDA4YjNlZWI2ZDI2NjNkMzA0MSIsCiAgInByb2ZpbGVOYW1lIiA6ICJJY2hpaW5uIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzljNDc4OGY0Yzk1ZGQ1NTYyOTAyZmZmZGMzZTFiYzExODk3ZjRkZDQyNWM5Y2Y4Njk0YWE1MDAwZTcxYjE4MDMiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==",
                    "X0KzJ+O1w2IAxyQ0pG4AwAJ87jA8m7cCs8+2sQIb6B6PUCJBCWj97QEUm7NuIhNlY1aSjYb6nf72E+ZXxjN/g+ZFFJJOAFUawktyyPa3SZhl4YShZqgxJfL6ExoYxeEnlniIO1Citam82jH9BzaYZ+oBfB9RZhIitvS7dQFH1CM/+bOqnNXe6Psn0724SXoehjxt/vB1uKg2Y8eZ77eZATNKogxjvv9N2xmWUirT2mgBaPfDjbeM28V9W3Sdu+djSZ+ojvUT5OT6KUP17njNe6MvZe0qtPrUPZXLq1KEkLB6VEKEkdo8aLZJf4WZjvGahtVN/Do2bXEJp4WeJ41KU2m7SlIlyGKsDocx96pwWdD+rDbiPHVzzpTQezfxXIpmJR7HsZ7neesgZtHh0nJhcqVd1WuaUtdbtuq05o+LLEH4bgMQ183wqICeZBw959sE5X+pdVa62tzGllRhcDVfBGcfReMndf7Gu8aW7Xqk8OJBQRc+og/cjmUQW56906QarKS/VV4vzm2CQkf51sIeJFuCz9RV3HCzvVVgXjV7833cyW8cguq37f2RW03ygbC/l0KsmUaN3hogPpeD8gLoh61wB514skMpdkVklVwVYFKLxWOZ4z9zTjWZ+SPAS0un/BCnW2cP3kWfTgiAFkoZLzzVe1kXZ0ZAiHKK47YeQEc="
            },
            "kieran", new String[]{
                    "SirMayorCurry",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5MzExMDAxODIyOSwKICAicHJvZmlsZUlkIiA6ICIwMzFmMzIyYjM1YzE0ZWExYmNmMmY5ZmVjNWZjYmEzYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJTaXJNYXlvckN1cnJ5IiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2Q5ZTFhNmFkOTlhNmFmN2Y1OTY4ZDM5MDcxNTczZWExZDkxZGMxYTM4MzMwODc5YTMxYjhlNzRkNDJkYTkyZWQiCiAgICB9CiAgfQp9",
                    "HkQQ8Dc7gaIkjlRkvjQJtdqU7hn7v0tostUMBYEadu6KtKiMMpsPdCBw0HfDeCV7yJAYwNAE41uy5W2AH6reHqWwV4l3H6dGsCNzO+g7K98CpyIxKnic6kMRWKgML/FQPH1ZKLNhl4SWWqtvJGHOUKA8uY/dlTjfnSLdF+1+p6tuNdjnDGohhn6g97sAjDsDxPqKbxwlseGC4aOrfASHlzPkgNVe1nsjn88hZFn4X+vMoGXUWQan+sp3oISdVOt4J59cS/SIPcKsRR08WF4Sy/0MOAJBp3imT4Yz7MLONL0QpsRYr0uF1VtDTWDFnQX5JPMseyaCeAPygcvr7SPy3fNuExaQC5dB17o0gC4IE1wPIxy6PjmG930y237IQzh1VX1umWheUy6fzmAwnS9+a2Slo1Bk1iyBG1eO7xpsbbQSfbs1Vl5XBOinjVEynut95lbS5NFzB/ix9c5k733/0HlqTvEpBQy9q196UIbimWZVhjQK1nCv3lllBmoV7S+7dsaEkq++b3QTFLBgaHHvLpR1btlvn6kgEvxKYmB62sBjmB3+aUWU8kIg9qmbSKBXz3etLw6MJIUtu4Q5DauCTE4ShgjY1bKaZ95fd/hsxhPL4cYh+XYazhPI3mru+9YG+h5UEyWJtLszuh97HAiqxzXO+JtP/HD6xi/QhPUqtb4="
            },
            "zoe", new String[]{
                    "Penny_TT_Lover",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5MzExMDAwNTM0NSwKICAicHJvZmlsZUlkIiA6ICIzY2ZhYzBlMjQxNzg0ZTcwOWNkYzQ2YWU5YTg1ZjFlMyIsCiAgInByb2ZpbGVOYW1lIiA6ICJQZW5ueV9UVF9Mb3ZlciIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS8xNjJkMGNlOWNiM2M4M2RhZGE2MmE1MTgxYjMzOWRlZDg0ZTRkYjc5ZDFjOTJmNTUxZjNmNGVkZTkxYTM5YjkwIiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=",
                    "qJwHaORR65dCXP2wKKNKyb6dfI17CRECGn6GHbo7zqgEEEFC3y/43NmWZmly6tkG/ovg8HnT4RjKaCOuLHeu00ZRvDJXiE/5ZCggy4R4aoqBhqlvtgmUMVboyT6hM6BIVsyrHKb2kISJOwR3TlEUgctnHUaXUYC4ywGMFyL6TGovRgFIWgTX894w6j3LWSNlT6tHlCB6ZlqptNIOdVKiRQBlqn1FjZX8XmM7rZ8mNDs5chwJGoyVZmeaChK7p2vRNRmVVhnzLjKo2F4Oi2siRhZ/L58l47r/Dokesw7QfcKwzAR6sGmFzupfmOlUyOAs17yf9QgPPrK8GmXQjM9QCsChNZejBEosQFlxYEsaeSa6jKXMw2khxml4UZq00kjcPdo2FavWNIt43cwnccHR69ABI5JpPa6vDsLhI6PcH48AV3aCOVUIWFXE6h6gnPQHT2iJ+0zHLspyeN9057dDXawyAaZw4goIJalQkgKhC8Jm5mB+QkD37TZOIvPDbMtSWPwVpXcwgKKsc6JFRGv6PoOWU9R8oSnToEq+XVPmn7ofB2ZOVlu3CeRkukX8tXvBMSgAfco14VfbSVuc/GJH7d88HaQDVpVPe/YZjXcIJ2FRbL6S/5GKIFpxM8Kuh6t/9vqmqaUy5uJO2JOR4ucJUonIIfJnXsqa4O/PiQAaHYE="
            },
            "mateo", new String[]{
                    "Stoic_Sigma",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5MDM5NzE5MjMwOSwKICAicHJvZmlsZUlkIiA6ICI4ZTYwMzY1MWQyZTQ0MmVhYjk1OGM4YThjYmFiYThmNiIsCiAgInByb2ZpbGVOYW1lIiA6ICJTdG9pY19TaWdtYSIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9iZTJhOTg5M2I0ZWRmMWI2YWZiMDg1NWRjMDQzNzJkZTI0NjIxNzQzYWEzMWRlNzYyMGYwNGRhZjBlNTEyNGMzIiwKICAgICAgIm1ldGFkYXRhIiA6IHsKICAgICAgICAibW9kZWwiIDogInNsaW0iCiAgICAgIH0KICAgIH0KICB9Cn0=",
                    "w6to+ol6/VCdOxvl/psGhACbbNHWvCNfnFEWJ+BCSXD0b0nxw6PCAaF8gwSY4jc5weradPcMZYGJpBefxUZX2eWFwJFjbHFUipsJ/VCqt8lzZCf/uE5KWqJdE2wNQXb3NGPfTP2u5GmaNWa9UAO+WFjGZF9Rd/iRXWiWV8RNNa7c/DLSUEnEegnh8QAmR57BR0bKAdrdEOzzzYHw0P0TySwSaieXXBBZUloHaXlOi6MR3IUt9yzRv25POq/TuyjLtmfmUwhhSjHX5jH+kuvPs4i33UzRGSgbb86dIeYSLVTgZWrARS+heTfF3odo8EhzPlSxZmvc+XLekwQnnUfjUEr0aAo9Rt/nxrdL1cvaW54XKPG+UUt3VtDUKGQl68fHh1em63map8xXPB5DBK2whnKSq/L6SPJbnxuHbAUC+G8jDu3b2Iz4bKETtKAJNWT1bBNfC9mQpG6oAedm6cvHYjARfvQk0J1q1ty+7WnzP8LmmbY0CWc82JGQauQ4V54lmbNFnfMSB1Mx5EQCrCtG3AZkTt+/Qt41uGG1ms06OxJt3tGX3TePgwFSkYOwkoPa4BT6er9IYbmBzcYSrFz1Nj96lid5ydlkdvtCxTa5xi/zyxWdZ9Jg+p/bY3cSHAeGeNAaQRp2R6LyMoTyUDcWkiSQxODUPIC28AHU5fFYeBU="
            },
            "chloe", new String[]{
                    "AdrianJoeK",
                    "ewogICJ0aW1lc3RhbXAiIDogMTc5MzEyMDM5NTA1MSwKICAicHJvZmlsZUlkIiA6ICIxMGY1MmQ4OTk5YTg0YWQyYWJhNDAwNDViOWE5NGQ0YiIsCiAgInByb2ZpbGVOYW1lIiA6ICJBZHJpYW5Kb2VLIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzVlMmJkMDBjMzkyNzRjOWYzMDNhNDI1MzIxODMwMTI2MmRlYjFmMWE1NDgwMDc4M2FmMzJiY2VhZjc1ODA0YWMiCiAgICB9CiAgfQp9",
                    "ZFFM6aHUVTdl8zyJ5FxYAosy70Upb8ZNTn7bzofh7Jjw+62j2TiCudV3+kzUpwXguyn4+iq85HA5BA9zYgHfmPdmpefKBKNHFZypMBY0304wIgtNzzAuZRqpIRCH3R03mnuAG+MYjNie44HkfsVrAtSm546plbYwSEV5oPCKQIK6q/7MPhWMrz8nGUNjWBAsn5f+g0Jk+x7rTyiUTNHsXwSoiBpoB/+mtO5xSzX4gcOgG5WXBQig5ho0wKPydnpfs9fxG7SHwxaSB3ia92KBOXhBw6DBOLOuCsoBBasszPKq8N3CmKajrrhJIc/gpk0sUFZjZfHyrCECqPFGM6PjgPBwFncRjzXYdw7rcefpQM8oDv2zSkhE/xRhaLnKLqbzzSrwzH4ASdIdjxXnizdOIWaaAP+9drNKyLGZxL5oG0yaA2pVQOAb4ntqItxdXVN0n9hMCXp2xuc7kC1qwnXu4SHbW3kZwFD7HjP1dj72zoJq66vII0haAFUB0+N0iL1abgvqyujLZXJuaAHwFIWq6QZ9rYAlg6TdlI2VDY3ykfkZBhQRTNsSX3Yr7FY40ARTl/++hGY0yYs783eCcHaPs0NfoQ2aTzd73pjz8pE2aH1VWwwxvnAxvgm5bLFlE3A87HHhWo9Kh6TxOqltej4RpmtKKB7PClnT9QfrQdcUDg0="
            }
        ));
        m.put("rykun", new String[]{
                "RykunOcara",
                "ewogICJ0aW1lc3RhbXAiIDogMTc1Mjg5NTI4NzI3NSwKICAicHJvZmlsZUlkIiA6ICI3ZGExYjViODdhMTg0NzgyOTQ2ZjZiYTdhMmNiMDhlMiIsCiAgInByb2ZpbGVOYW1lIiA6ICJSeWt1bk9jYXJhIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlLzY2OGU1MTQ2MWRkMWZhMzRkMTZhNjQzODIxMzhiZjhiOWE2MjBhYjM1NzUxNTMyYjFmZDFlYWU4ZWNkZDdjZTIiLAogICAgICAibWV0YWRhdGEiIDogewogICAgICAgICJtb2RlbCIgOiAic2xpbSIKICAgICAgfQogICAgfQogIH0KfQ==",
                "Gf7ovfr/5CvQFr8KDPRhFEclePMm4Qn57nO6LULFG7hWI0U8nmDzVAiZtvmVyt9iZqf3Hjv1tWvPYocylL2HLIY9FkuYW2lpxg9AmwMd/DPbkPCZuLEXhN7LDuGHtGaCUncEkIW+875yBzyoNBpWYNhCHrzAzUxhvMiUofzXkU3wCyhJ8QPiIsw1+nmfgFF47BM8CsoeNnzk4oPjJeoU/kGIIelhMWM8vHPpLBpRrwA9tY8wKaltNMpduWnOSumghAISRFlAyGhw4GFk0ZDs94EJK0NunFi5UWYTTcoPYeyFlQIIVGK1VrOa7qSBhhQWncwHDLQplgY1umwCUQDotmn8A/HXq9tdxagHR7MhxQZiFJyghwjDcDxHvIuvcSRGuCxoqHl4RkcOfxfx36uqyzZxQDZOjdm+id156yhVsTiFJDr+/JxARJ9/ZJ9U1nYzrTSGAn/0wfHTSQC3r6cz6IgvVxu1WOrKhPdznWv1h1vsIHTCWPj3jUOlSJICBeDbX+nQ+KppmZdt1CEhoziLeDUNWumqOj1GuRZguswV0T9ZPgBj+6mchn5vQ2MsB+IxKHymISuD31h4/pwrZG7YdmXcllN9BK1ow3nW3F/I8ELH+fuOvpa4j9oG9slFZymYIyCezApvhxaeI1sZVQyKDc2PiWthgkHQyByHpH/sOus="
        });
        return Collections.unmodifiableMap(m);
    }

    public enum VenueArea {
        CLUB,
        CASINO;

        public static VenueArea fromZone(@Nullable VenueZoneType zone) {
            if (zone == VenueZoneType.CASINO_MAIN || zone == VenueZoneType.VIP_LOUNGE) {
                return CASINO;
            }
            return CLUB;
        }
    }

    public enum SeatKind {
        CLUB_BAR(VenueArea.CLUB, true),
        CLUB_SOFA(VenueArea.CLUB, false),
        CASINO_BAR(VenueArea.CASINO, true),
        CASINO_ARCADE(VenueArea.CASINO, false),
        CASINO_SOFA(VenueArea.CASINO, false);

        public final VenueArea area;
        public final boolean barChair;

        SeatKind(VenueArea area, boolean barChair) {
            this.area = area;
            this.barChair = barChair;
        }
    }

    public enum Personality {
        PARTY_ANIMAL,
        BAR_FLY,
        SOCIAL_LOUNGER,
        DAY_WEIRDO
    }

    public enum AiState {
        WALKING_TO_BAR,
        ORDERING_DRINK,
        WALKING_TO_SEAT,
        SITTING_BAR,
        SITTING_SOFA,
        SITTING_ARCADE,
        WALKING_TO_DANCE,
        DANCING_FLOOR,
        DANCING_STAGE_CROWD,
        WALKING_TO_MINGLE,
        MINGLING_TALK,
        LEAVING_CLUB
    }

    public enum CrowdOverride {
        AUTO,
        DAY,
        NIGHT
    }

    private static final class ClientProfile {
        final String id;
        final VenueArea venue;
        final String displayName;
        final String colorCode;
        final Personality personality;
        String skinName;
        String skinValue;
        String skinSignature;
        boolean lookupAttempted;

        ClientProfile(String id, VenueArea venue, String displayName, String colorCode, Personality personality,
                      String skinName, String skinValue, String skinSignature) {
            this.id = id;
            this.venue = venue;
            this.displayName = displayName;
            this.colorCode = colorCode != null && !colorCode.isBlank() ? colorCode : "&b&l";
            this.personality = personality;
            this.skinName = skinName;
            this.skinValue = skinValue;
            this.skinSignature = skinSignature;
        }
    }

    private static final class TroubleState {
        int points = 0;
        long lastIncidentMs = 0L;
        long bouncedUntilMs = 0L;
        long lastBumpCheckMs = 0L;
        VenueArea lastZone = VenueArea.CLUB;
    }

    private static final class ActiveSecuritySquad {
        final VenueArea venue;
        final List<NPC> npcs;
        final UUID targetPlayerId;
        final long spawnedAtMs;

        ActiveSecuritySquad(VenueArea venue, List<NPC> npcs, UUID targetPlayerId, long spawnedAtMs) {
            this.venue = venue;
            this.npcs = npcs;
            this.targetPlayerId = targetPlayerId;
            this.spawnedAtMs = spawnedAtMs;
        }
    }

    private static final class VenueSeat {
        final String id;
        final SeatKind kind;
        final boolean barChair;
        final Location sitLoc;
        final Location approachLoc;
        final @Nullable String partnerSeatId;
        @Nullable String claimedByActorId;

        VenueSeat(String id, SeatKind kind, Location sitLoc, Location approachLoc, @Nullable String partnerSeatId) {
            this.id = id;
            this.kind = kind;
            this.barChair = kind.barChair;
            this.sitLoc = sitLoc;
            this.approachLoc = approachLoc;
            this.partnerSeatId = partnerSeatId;
        }
    }

    private static final class ClubDrink {
        final String name;
        final Color color;
        final Material mat;

        ClubDrink(String name, Color color, Material mat) {
            this.name = name;
            this.color = color;
            this.mat = mat;
        }

        ItemStack buildItem() {
            ItemStack st = new ItemStack(mat);
            if (st.getItemMeta() instanceof PotionMeta pm) {
                pm.setColor(color);
                pm.setDisplayName(ColorUtil.colorize("&d" + name));
                st.setItemMeta(pm);
            }
            return st;
        }
    }

    private static final class ActiveBubble {
        final dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.WorldLayeredBubble bubble;
        final Entity followEntity;
        final long expiresAtMs;

        ActiveBubble(dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.WorldLayeredBubble bubble, Entity followEntity, long expiresAtMs) {
            this.bubble = bubble;
            this.followEntity = followEntity;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final class VenueActor {
        final String actorId; // client id OR "dcnpc:<charId>"
        final VenueArea venue;
        final boolean isStoryline;
        final @Nullable ClientProfile clientProfile;
        final @Nullable String storylineCharId;
        final @Nullable VenueZoneType storylineZone;
        NPC npc;
        AiState state = AiState.WALKING_TO_DANCE;
        long stateEndsAtMs = 0L;
        long nextStepAtMs = 0L;
        long nextAnimAtMs = 0L;
        long nextBubbleAtMs = 0L;
        long lastProgressCheckMs = 0L;
        long dialogueFreezeUntilMs = 0L;
        long lastSkinCheckMs = 0L;
        Location lastProgressLoc;
        Location moveTarget;
        @Nullable VenueSeat targetSeat;
        @Nullable ArmorStand activeSeatStand;
        @Nullable String minglePartnerActorId;
        @Nullable ClubDrink heldDrink;
        int sipsRemaining = 0;
        double dancePhaseOffset = ThreadLocalRandom.current().nextDouble(Math.PI * 2.0);
        boolean weirdo = false;
        final Deque<String> recentLines = new ArrayDeque<>();
        final Deque<Location> pathQueue = new ArrayDeque<>();
        @Nullable Location activeNavTarget;
        @Nullable Location finalDestination;
        @Nullable String lastNodeId;
        @Nullable Location lastSafeLoc;
        int stallStrikes = 0;
        float moveSpeed = 1.08f;

        VenueActor(String actorId, ClientProfile cp) {
            this.actorId = actorId;
            this.venue = cp.venue;
            this.isStoryline = false;
            this.clientProfile = cp;
            this.storylineCharId = null;
            this.storylineZone = cp.venue == VenueArea.CASINO ? VenueZoneType.CASINO_MAIN : VenueZoneType.CLUB_DANCEFLOOR;
            this.weirdo = cp.personality == Personality.DAY_WEIRDO;
        }

        VenueActor(String actorId, String charId, VenueZoneType zone, NPC existingNpc) {
            this.actorId = actorId;
            this.venue = VenueArea.fromZone(zone);
            this.isStoryline = true;
            this.clientProfile = null;
            this.storylineCharId = charId;
            this.storylineZone = zone;
            this.npc = existingNpc;
        }

        String displayLabel() {
            if (isStoryline && npc != null) return npc.getName();
            return clientProfile != null ? clientProfile.displayName : actorId;
        }
    }

    public static final String TAG_CLUB_AI_NPC = "dce_club_ai_patron";
    public static final String TAG_BOUNCER_NPC = "dce_club_ai_bouncer";
    public static final String TAG_CLUB_DJ_NPC = "dce_club_ai_dj";
    public static final String TAG_CLUB_SEAT = "dce_club_ai_seat";
    public static final String TAG_CLUB_BUBBLE = "dce_club_ai_bubble";

    private static final List<String> GTA_TOUCH_WARNINGS_1 = List.of(
            "&#FDE047Yo what are you doing?! Watch the drink!",
            "&#FCA5A5Whoa, personal space bro! Back up.",
            "&#FDE047Excuse you?! Do I look like a slot machine?",
            "&#FBCFE8Keep your hands to yourself, creep."
    );

    private static final List<String> GTA_TOUCH_WARNINGS_2 = List.of(
            "&#EF4444Touch me one more time and Security's throwing you out!",
            "&#EF4444Bro's tweaking! BOUNCER!! Over here!",
            "&#FCA5A5Final warning pal—step away or Marcus puts you on the curb!"
    );

    private static final List<String> CHEER_DRINK_TOASTS = List.of(
            "&#FACC15Ayy cheers! Now THAT'S a real order!",
            "&#FBCFE8Drinks up! Somebody's celebrating tonight!",
            "&#34D399Respect! Next round's on them!"
    );

    private static final List<ClubDrink> DRINKS = List.of(
            new ClubDrink("Neon Mojito", Color.fromRGB(52, 211, 153), Material.POTION),
            new ClubDrink("Velvet Martini", Color.fromRGB(236, 72, 153), Material.POTION),
            new ClubDrink("Amber Reserve", Color.fromRGB(245, 158, 11), Material.HONEY_BOTTLE),
            new ClubDrink("Cyber Berry Sour", Color.fromRGB(56, 189, 248), Material.POTION),
            new ClubDrink("Midnight Sovereign", Color.fromRGB(168, 85, 247), Material.POTION)
    );

    private static final List<String> BAR_ORDER_LINES = List.of(
            "&#FBCFE8Barkeep, hit me with a &#FFFFFF{drink}&#FBCFE8!",
            "&#BAE6FDCan I get one &#FFFFFF{drink} &#BAE6FDover here?",
            "&#FDE047Pour me a &#FFFFFF{drink}&#FDE047, make it a double!",
            "&#FBCFE8Just a chilled &#FFFFFF{drink} &#FBCFE8for the night.",
            "&#34D399Long day in the city — slide me a &#FFFFFF{drink}&#34D399.",
            "&#FACC15Top shelf please: one &#FFFFFF{drink}&#FACC15, extra ice.",
            "&#E2E8F0Think you can mix a &#FFFFFF{drink} &#E2E8F0with a twist?",
            "&#BAE6FDStart a fresh tab — one &#FFFFFF{drink} &#BAE6FDwhen you're ready!",
            "&#FBCFE8What's the house specialty? Actually, make it a &#FFFFFF{drink}&#FBCFE8.",
            "&#FDE047Need fuel before another round — one &#FFFFFF{drink}&#FDE047!",
            "&#34D399Just off work, definitely earned a &#FFFFFF{drink} &#34D399tonight.",
            "&#BAE6FDCold glass, bright garnish — hit me with a &#FFFFFF{drink}&#BAE6FD.",
            "&#FACC15Keep 'em coming! Put me down for a &#FFFFFF{drink}&#FACC15.",
            "&#E2E8F0Something smooth to sip at the tables — a &#FFFFFF{drink}&#E2E8F0.",
            "&#FBCFE8Hands down best bar in LowerCity. One &#FFFFFF{drink}&#FBCFE8, please!",
            "&#FDE047Hey barkeep, surprise the house look — &#FFFFFF{drink} &#FDE047shaken hard!"
    );

    private static final List<String> SOFA_CHAT_LINES = List.of(
            "&#E2E8F0Best lounge in LowerCity, honestly.",
            "&#FBCFE8Wait til the bass drops after midnight...",
            "&#BAE6FDThis &#FFFFFF{drink} &#BAE6FDhits so smooth.",
            "&#FDE047You come here every weekend?",
            "&#E2E8F0Those stage lasers are unreal tonight.",
            "&#FBCFE8Careful, one more round and I'm on the floor.",
            "&#34D399Saw someone walk out up six digits earlier — crazy energy.",
            "&#BAE6FDMy feet are wrecked from the last track, this couch is heaven.",
            "&#FDE047Heard the VIP concierge was letting high rollers upstairs all night.",
            "&#E2E8F0Love the purple glass lighting in here — beats upstairs alleys.",
            "&#FBCFE8If the DJ drops that synth track again I'm jumping back in.",
            "&#BAE6FDFirst round went down too fast... grabbing another &#FFFFFF{drink} &#BAE6FDsoon.",
            "&#34D399Honestly just here to people-watch and chill tonight.",
            "&#FACC15Did you catch the catwalk train over by the supperclub wing?",
            "&#E2E8F0Security's keeping a tight watch tonight — keep your elbows in!",
            "&#FBCFE8Nothing beats a &#FFFFFF{drink} &#FBCFE8with this soundtrack echoing.",
            "&#BAE6FDI swear the disco ball spun twice as fast during that last rush.",
            "&#FDE047Alright, five more minutes resting then back toward the booth!"
    );

    private static final List<String> BAR_CHAT_LINES = List.of(
            "&#FDE047Cheers! To surviving another week.",
            "&#BAE6FDHave you tried the Velvet Shot yet?",
            "&#FBCFE8Keep an eye on the stage, crowd's hyping up.",
            "&#E2E8F0Bartender here pours crazy fast.",
            "&#34D399Between the shakes and the pour, nobody mixes a &#FFFFFF{drink} &#34D399faster.",
            "&#FACC15Saved me a seat right at the counter — legends.",
            "&#BAE6FDIf you're heading toward the tables next, grab a double first.",
            "&#FBCFE8I always lose track of time at this bar...",
            "&#E2E8F0Do they ever sleep in LowerCity? Always packed in here!",
            "&#FDE047Best stool in the whole room right here — great view of the floor.",
            "&#34D399Heard rumors some big Syndicate boss cleared out Roulette last night.",
            "&#BAE6FDWatch the ice melt slowly, no rush tonight.",
            "&#FBCFE8To empty glasses and full vaults!",
            "&#E2E8F0Never seen the bar staff miss a single shaker toss.",
            "&#FACC15One more sip of this &#FFFFFF{drink} &#FACC15and luck's flipping my way."
    );

    private static final List<String> DANCE_DROP_REACTIONS = List.of(
            "&#FACC15WOOO!! THAT DROP!!",
            "&#EC4899LET'S GOOO!",
            "&#38BDF8TURN IT UP!!",
            "&#FACC15EVERYBODY JUMP!",
            "&#C084FCFLOOR IS SHAKING RIGHT NOW!!",
            "&#34D399YESSS!! THIS TRACK IS INSANE!!",
            "&#FBCFE8HANDS UP HANDS UP!!",
            "&#38BDF8DJ JUST BROKE THE ROOF OFF!!",
            "&#FACC15PURE ELECTRIC ENERGY!!",
            "&#EC4899ZERO BRAKES TONIGHT!!",
            "&#C084FCDROP IT ONE MORE TIME!!",
            "&#BAE6FDTHE WHOLE ROOM WENT CRAZY!"
    );

    private static final List<String> WEIRDO_DAY_LINES = List.of(
            "&#38BDF8Wait... why is the sun out? Whatever, I'm still dancing.",
            "&#EC4899No crowd? More dance floor for me!",
            "&#FACC15Daytime rave hits different...",
            "&#BAE6FD*vibing violently at 11 AM*",
            "&#34D399Who needs a DJ when the bass still lives in my head?!",
            "&#FBCFE8Brunch? Nah, three-hour solo freestyle.",
            "&#C084FCNobody else on the tiles means zero elbow collisions!"
    );

    private static final List<String> MINGLE_OPENERS = List.of(
            "&#BAE6FDHey! You enjoying the club tonight?",
            "&#FBCFE8Yo, did you catch that smoke blast earlier?",
            "&#FDE047Need a refill or heading back to the floor?",
            "&#E2E8F0The DJ set tonight is straight fire.",
            "&#34D399Wait — weren't you over at Blackjack twenty minutes ago?",
            "&#FACC15How's your streak looking tonight? Up or breaking even?",
            "&#FBCFE8Have you seen how packed the main lounge got all of a sudden?",
            "&#BAE6FDKnow if the Velvet bar still has the spiced espresso special?",
            "&#E2E8F0Best crowd we've had in LowerCity all month, easily.",
            "&#FDE047Quick vibe check — 1 to 10, how loud is this speaker stack?",
            "&#34D399Love the fit tonight! Looking ready for the high-limit tables.",
            "&#FBCFE8Saw the security guards sprinting past earlier — somebody pushed it!",
            "&#BAE6FDWait til the midnight transitions kick in, the lights go wild.",
            "&#E2E8F0You rocking with the arcades or sticking to the tables later?",
            "&#FACC15Yo, cheers! First time down here or regular?"
    );

    private static final List<String> MINGLE_REPLIES = List.of(
            "&#FBCFE8100%! Best vibe in the city right now.",
            "&#BAE6FDGrabbing one more drink then hitting the stage!",
            "&#34D399Right? Never leaving this spot.",
            "&#FDE047Meet you near the speakers on the next drop!",
            "&#FACC15Started slow, now I'm somehow up two full stacks!",
            "&#E2E8F0Loud enough to rattle my inventory, just how I like it.",
            "&#FBCFE8Gotta catch my breath first, that last beat went hard.",
            "&#34D399Try the Cyberpunk Arcade corner later — those cabinets don't miss!",
            "&#BAE6FDFor real, everyone's super chill tonight when nobody acts up.",
            "&#FDE047Careful near the bar — everybody keeps racing for the corner stools!",
            "&#E2E8F0See you around the lounge, good luck if you hit the felt!",
            "&#FACC15Say less, next round's on whoever hits the next big win!",
            "&#FBCFE8Staying 'til closing time tonight, no chance I'm logging early.",
            "&#34D399Already three drinks deep and my rhythm somehow got better!",
            "&#BAE6FDGood vibes all around — catch you on the floor in a bit!"
    );

    private static final List<String> CASINO_FLOOR_BROWSE_LINES = List.of(
            "&#FACC15Watch this spin — feeling a jackpot coming!",
            "&#34D399Roulette's hot tonight, everyone's stacking chips!",
            "&#BAE6FDI'm up three stacks already — quitting is for later!",
            "&#FDE68ANot sure whether to try Blackjack or hit the Arcades.",
            "&#E2E8F0Keep an eye on that high-limit table...",
            "&#FBCFE8Red hit four times straight... surely black is overdue right?",
            "&#34D399Heard somebody pulled a rare drop off high-stakes chips tonight!",
            "&#FACC15Two Aces? Now THAT is how you start a hand!",
            "&#BAE6FDAlways tip the table staff when the shoe flips lucky.",
            "&#E2E8F0Just scouting which table has the best energy tonight.",
            "&#FDE047One huge spin away from booking the whole VIP upstairs!",
            "&#FBCFE8Notice how calm the lounge gets right before a big payout?",
            "&#34D399Counting my chips twice before making the next push.",
            "&#BAE6FDSlots over by the pillar been humming all evening.",
            "&#FACC15Double down or stand? Man, this table makes me sweat!",
            "&#E2E8F0That chandelier above the main floor hits every single reflection.",
            "&#FDE68ADon't sleep on the arcade corner — prizes over there are wild too.",
            "&#34D399Cash out half while ahead, let the rest ride!",
            "&#FBCFE8Seeing regulars fill every table tonight — proper Vegas energy.",
            "&#BAE6FDFresh chip stack from reception, let's see what happens!"
    );

    private static final List<String> ARCADE_PLAY_LINES = List.of(
            "&#38BDF8No way!! Missed that high score by 120 points!",
            "&#FACC15Come on, hit the bonus multiplier!",
            "&#EC4899This arcade cabinet is SO addictive!",
            "&#34D399Boom! Top of the leaderboard right there!",
            "&#FDE047One more token and I'm beating stage five...",
            "&#BAE6FDWAIT wait wait — pixel-perfect dodge right at the boss!",
            "&#FACC15Frame-trapped me on the final wave!! Rematch!",
            "&#C084FC3x combo locked in!! Nobody blink!",
            "&#34D399Unlocked the secret cyber stage — let's go!!",
            "&#FBCFE8My thumb hurts and I refuse to give up this seat.",
            "&#38BDF8That CRT flicker on these Sci-Fi cabinets looks crazy cool.",
            "&#FDE047Somebody set the #1 record at 99,400?! Who even did that?!",
            "&#EC4899Last life, zero shields — clutch mode activated!",
            "&#34D399YESSS!! New personal best!!",
            "&#BAE6FDThought tables were intense? Try speedrunning level 7 here!",
            "&#FACC15Bonus round flashing gold — slam that button!!",
            "&#E2E8F0Best corner of the entire casino, hands down.",
            "&#FBCFE8Swear this joystick responds faster when you sip a drink first."
    );

    private static final List<String> CASINO_SOFA_LINES = List.of(
            "&#E2E8F0Best red lounge couches in the entire casino.",
            "&#FACC15Taking a breather after winning big at Blackjack.",
            "&#BAE6FDThis &#FFFFFF{drink} &#BAE6FDtastes even sweeter when you're ahead.",
            "&#FBCFE8Look at the arcade corner lighting up over there!",
            "&#34D399Sometimes the smartest bet is sitting back for five minutes.",
            "&#FDE047Counting winnings in peace — nobody rush me.",
            "&#E2E8F0These velvet sofas are dangerously comfortable after an hour of slots.",
            "&#BAE6FDWatching the main floor from over here is like cinema.",
            "&#FBCFE8Catching my breath before heading back to the Blackjack table.",
            "&#FACC15Should I hit the bar for one more round or call it a night?",
            "&#34D399Whoever designed this corner knew exactly what tired winners need.",
            "&#E2E8F0Even without betting, the arcade lights across the hall set the mood.",
            "&#FDE68ANot moving an inch until this glass is empty."
    );

    private static final List<String> DJ_BOOTH_SHOUTOUTS = List.of(
            "&#EC4899LOWERCITY!! HANDS IN THE AIR — THIS NEXT DROP'S FOR YOU!!",
            "&#FACC15SHOUTOUT TO EVERY WINNER JUST WALKING OVER FROM THE CASINO!!",
            "&#38BDF8BASS CHECK IN 3... 2... LET THE LED FLOOR SHAKE!!",
            "&#FBCFE8DON'T STOP MOVING — WE SPINNING ALL NIGHT LONG!!",
            "&#C084FCDRINKS UP AT THE BAR, LIGHTS UP ON STAGE!!",
            "&#34D399BIG ENERGY ON THE FLOOR TONIGHT — KEEP JUMPING!!",
            "&#FACC15IF YOU'RE UP CHIPS TONIGHT, MAKE SOME NOISE RIGHT NOW!!",
            "&#EC4899SWITCHING TEMPO — BRACE FOR THE OVERDRIVE DROP!!",
            "&#38BDF8FRONT ROW TO THE BACK SOFAS — LET'S SEE THAT BOUNCE!!",
            "&#C084FCVIP BALCONY! LOWERCITY! ONE SOUND, ONE NIGHT!!",
            "&#FBCFE8RESIDENT DJ IN THE BUILDING — ZERO DEAD AIR ON MY SHIFT!!",
            "&#34D399TELL THE BARTENDER TO POUR FASTER, THIS BEAT AIN'T SLOWING DOWN!!"
    );

    private static final String[][] GUARD_SKINS = {
            {
                    "Naeme",
                    "ewogICJ0aW1lc3RhbXAiIDogMTYzNTMzODIzMjc4NCwKICAicHJvZmlsZUlkIiA6ICIyYzEwNjRmY2Q5MTc0MjgyODRlM2JmN2ZhYTdlM2UxYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJOYWVtZSIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9hYjQxNWI0MDgzZTRjYTVhNDM1ZWNjNzliNTQ4YTJjOWY3OGYyMWMwM2VkOWM2NjVmNzE2ODRkMWZhZTZlZTVlIgogICAgfQogIH0KfQ==",
                    "wlwSaB9LTGW0VXYswtkUz3Zk/eBr79OWo8LQoBAmVyO016JbXcsYC4Hl7zV7OWByaK+uNdEmqv7Di7fwK3BmginZelJ0j2mnZl9mH00WtlPRWETJVquSG5jnkxgm2TvCmYR5X0WXlm4+qfZgwJ0aKSF0pKWokKBZepHiDdPFuPJhzWdVnmHpbNsUsHf78BTaxyfd8ELpSYMaudn0Odtl6qCRzX0DkeIE+m7QmVcpmqZFcGzjnDp0ZSEWzxS+zkQoxF6qBLLvl3DxROPeG0KBlb0su7Cc5/5myNqU03UXQKJNjh+x8Op+THgK8KgFSaAK5HEnhwoa/dtkNZaP1Bz8JcAwowhc5LKbuhH8ZEqvpgmWpIqw0meCXDsIk7uoB2IUOsdLGaUPPPnTgWTHIlE794wYgDL38fiAEG8azICPMtLSXlpfPX47NJH6y8TT2Vp+4UzD74ESOvSqTv23V2LTQsKnWFCnEa7t2HK6bx5JN9fnMfmyz1+n1eKKUqOxIVZonwTTtx1lY0cSAgkJ/FA06ORyq0r9E/NsRyS58Tn+wh9CQ82OOXbe+Iv97UNH8yooj5XEYjaWtel5gyZoUzdozz/Go/iyNW3zibhM4JSusumavrj4u1KiSwv1ol/oY70XXaBgf2i2Zqh5AiM7323i6EXgBeBqQd1Ox2Sy+FfMFmE="
            },
            {
                    "DannoBannanoXD",
                    "ewogICJ0aW1lc3RhbXAiIDogMTYzNTI0NzEzNzYzNiwKICAicHJvZmlsZUlkIiA6ICIzM2ViZDMyYmIzMzk0YWQ5YWM2NzBjOTZjNTQ5YmE3ZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJEYW5ub0JhbmFubm9YRCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS81ZWQ5NDBhNTQ0NDIwNjdhNjllNGY5ZmY3ODMzZTQ4Yzc2ZDIwNTdjZmI1NzA4Zjk0Nzg3ZDJjZmE5YzNhMzg2IgogICAgfQogIH0KfQ==",
                    "XM4HczvjSRhXR2zjmPInvXoA3+GtH1yGZRl+DsYVL+0tXSWfv04BYTorO6Llo9bCIRsLqI4W/khjGmMCgCdoS8fJ67QENvTFxLcBIxZ2Zpn9n6bRO2GR31g7wOY+g6RRYmRBO/AgS3kvOmIiDCRVvKvr08gTQcTvjQ0CAHJPk1zsRX/g5W6OKlNzipG/udtB3cRXrbQ8rCYozLOkrEKz7PNDNG9JQJWyZoQ1StKy0wxod+2g0k3M9gmgg4hEigmVMymm1NVJeqVTkfYYxnCqYYxSyntw8QaE3laaIPXWlLOb8TkGv8ET99CKXcxcZWYbfBlVXMfQj4LZGz4uIq/94u2mLIrooJmaeK1VZTuAWMbSzdnhpPRgTcLwBV75BsoB1r04Y0KpmKA+8IAy6zzQnw5nIoLJzuS1U6t7tLibAyWCLAT7Oq5Z2zXLtOXQciQH225B+3PvrAebXWJrwts1LR1NtsAk2aBCwP1wYvEfqvzGXJPHHlUdX/BfLxSjDIcyxtqpjYSX6GkH5kBIcndPxdEQhyj/H0fPx5OqhI5p7nJ/7iuuiaxvY2qznH5+rbfI9juhNIuB+1Ki7qONhRw6AA46Qn7+YY5N1XzqxN4/TylWgS4rhLXuOds3JBUMKEs0tDvCUkBaPR8557jq8nEm133znYhDhOCbvLBzQXbtpIE="
            }
    };

    private static final String[][] DEFAULT_CASINO_PATRON_SKINS = {
            // [id, display, color, personality, skinKeyFromDefaultPatronOrGuard]
            {"marco", "Marco", "&6&l", "BAR_FLY", "kieran"},
            {"nadia", "Nadia", "&d&l", "SOCIAL_LOUNGER", "mina"},
            {"victor", "Victor", "&c&l", "PARTY_ANIMAL", "rykun"},
            {"celeste", "Celeste", "&b&l", "SOCIAL_LOUNGER", "tessa"},
            {"roman", "Roman", "&e&l", "PARTY_ANIMAL", "mateo"},
            {"iris", "Iris", "&5&l", "BAR_FLY", "zoe"},
            {"hugo", "Hugo", "&a&l", "SOCIAL_LOUNGER", "julian"},
            {"vera", "Vera", "&3&l", "PARTY_ANIMAL", "chloe"}
    };

    private final DCCosmetics plugin;
    private final CasinoDanceFloorService danceFloorService;
    private final @Nullable CasinoButlerService butlerService;
    private final File configFile;
    private final NpcLearningBrain learningBrain;
    private FileConfiguration config;

    private boolean enabled = true;
    private String worldName = "lowercity";
    private int nightMaxCrowd = 9;
    private int dayCrowd = 3;
    private int casinoNightCrowd = 8;
    private int casinoDayCrowd = 3;
    private CrowdOverride crowdOverride = CrowdOverride.AUTO;

    // Nightclub Bar strip (113, 130, 280) to (113, 130, 286)
    private int barX = 113;
    private int barY = 130;
    private int barMinZ = 280;
    private int barMaxZ = 286;
    private Location entryPoint;
    private Location kickPoint;

    // Casino Floor (83,130,192 -> 111,130,176), Casino Bar (88..96, 195..203), Arcades (105..118, 215..234), Sofas (118, 210)
    private int casinoMinX = 83;
    private int casinoMaxX = 111;
    private int casinoY = 130;
    private int casinoMinZ = 176;
    private int casinoMaxZ = 192;
    private int casinoBarMinX = 88;
    private int casinoBarMaxX = 96;
    private int casinoBarMinZ = 195;
    private int casinoBarMaxZ = 203;
    private int arcadeMinX = 105;
    private int arcadeMaxX = 118;
    private int arcadeMinZ = 215;
    private int arcadeMaxZ = 234;
    private double casinoSofaAnchorX = 118.0;
    private double casinoSofaAnchorZ = 210.0;
    private Location casinoEntryPoint;
    private Location casinoKickPoint;
    private Location djPoint;
    private @Nullable NPC activeClubDjNpc = null;
    private long nextDjBubbleAtMs = 0L;
    private long nextDjAnimAtMs = 0L;
    private long lastDjSkinCheckMs = 0L;
    private final Deque<String> djRecentLines = new ArrayDeque<>();
    private final Map<UUID, Long> lastDjChatSentByPlayer = new ConcurrentHashMap<>();
    private final Set<Long> indoorCasinoTiles = new HashSet<>();

    private final Map<String, ClientProfile> clientRoster = new LinkedHashMap<>();
    private final Map<String, VenueActor> activeActors = new ConcurrentHashMap<>();
    private final Map<String, VenueSeat> seats = new LinkedHashMap<>();
    private final Map<UUID, TroubleState> playerTrouble = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveSecuritySquad> activeSecurity = new ConcurrentHashMap<>();
    private final List<ActiveBubble> activeBubbles = Collections.synchronizedList(new ArrayList<>());

    private BukkitTask fastTask;  // 10Hz motion + dance animation + bubbles
    private BukkitTask brainTask; // 2Hz state utility transitions + crowd scaling
    private long tickStep = 0L;
    private long lastHandledBassDropMs = 0L;
    private boolean initialScanDone = false;
    private boolean hazardsPurgedOnce = false;
    private long lastBrainSaveMs = 0L;

    private boolean mfChecked = false;
    private Method mfGetPlacedByEntity;
    private Method mfPlacedGetId;
    private Method mfPlacedGetLoc;

    public CasinoClubAiService(DCCosmetics plugin, CasinoDanceFloorService danceFloorService,
                               @Nullable CasinoButlerService butlerService) {
        this.plugin = plugin;
        this.danceFloorService = danceFloorService;
        this.butlerService = butlerService;
        this.configFile = PluginPaths.resolveConfigFile(plugin.getDataFolder(), PluginPaths.DIR_EVENTS, "casino_club_ai.yml");
        this.learningBrain = new NpcLearningBrain(plugin,
                PluginPaths.resolveConfigFile(plugin.getDataFolder(), PluginPaths.DIR_EVENTS, "casino_brain.yml"));
    }

    public NpcLearningBrain getLearningBrain() {
        return learningBrain;
    }

    public void init() {
        loadConfig();
        learningBrain.load();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        purgeResidualEntities();

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            scanVenueSeats(false);
            resolveMissingMojangSkinsAsync();
            initialScanDone = true;
        }, 45L);

        if (fastTask != null) fastTask.cancel();
        if (brainTask != null) brainTask.cancel();
        fastTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickFastMotion, 4L, 2L);   // 10Hz
        brainTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAiBrain, 60L, 15L); // ~1.33Hz brain
        plugin.getLogger().info("[CasinoClubAI] Modular Nightclub & Casino Patron AI initialized ("
                + clientRoster.size() + " client profiles, LearningBrain nodes=" + learningBrain.getSafeNodeCount() + ").");
    }

    public void shutdown() {
        if (fastTask != null) { fastTask.cancel(); fastTask = null; }
        if (brainTask != null) { brainTask.cancel(); brainTask = null; }
        despawnAllAmbientClients();
        despawnClubDj();
        clearAllBubbles();
        clearAllSeatsEntities();
        purgeResidualEntities();
        learningBrain.save();
        HandlerList.unregisterAll(this);
        activeActors.clear();
    }

    public void loadConfig() {
        if (!configFile.exists()) {
            writeDefaultConfig();
        }
        config = YamlConfiguration.loadConfiguration(configFile);
        enabled = config.getBoolean("settings.enabled", true);
        worldName = config.getString("settings.world", "lowercity");
        nightMaxCrowd = Math.max(3, Math.min(16, config.getInt("settings.night-crowd", 9)));
        dayCrowd = Math.max(1, Math.min(6, config.getInt("settings.day-crowd", 3)));
        casinoNightCrowd = Math.max(3, Math.min(16, config.getInt("settings.casino-night-crowd", 8)));
        casinoDayCrowd = Math.max(1, Math.min(6, config.getInt("settings.casino-day-crowd", 3)));
        barX = config.getInt("bar-floor.x", 113);
        barY = config.getInt("bar-floor.y", 130);
        barMinZ = Math.min(config.getInt("bar-floor.min-z", 280), config.getInt("bar-floor.max-z", 286));
        barMaxZ = Math.max(config.getInt("bar-floor.min-z", 280), config.getInt("bar-floor.max-z", 286));

        casinoMinX = Math.min(config.getInt("casino-floor.min-x", 83), config.getInt("casino-floor.max-x", 111));
        casinoMaxX = Math.max(config.getInt("casino-floor.min-x", 83), config.getInt("casino-floor.max-x", 111));
        casinoY = config.getInt("casino-floor.y", 130);
        casinoMinZ = Math.min(config.getInt("casino-floor.min-z", 176), config.getInt("casino-floor.max-z", 192));
        casinoMaxZ = Math.max(config.getInt("casino-floor.min-z", 176), config.getInt("casino-floor.max-z", 192));
        casinoBarMinX = Math.min(config.getInt("casino-bar.min-x", 88), config.getInt("casino-bar.max-x", 96));
        casinoBarMaxX = Math.max(config.getInt("casino-bar.min-x", 88), config.getInt("casino-bar.max-x", 96));
        casinoBarMinZ = Math.min(config.getInt("casino-bar.min-z", 195), config.getInt("casino-bar.max-z", 203));
        casinoBarMaxZ = Math.max(config.getInt("casino-bar.min-z", 195), config.getInt("casino-bar.max-z", 203));
        arcadeMinX = Math.min(config.getInt("casino-arcade.min-x", 105), config.getInt("casino-arcade.max-x", 118));
        arcadeMaxX = Math.max(config.getInt("casino-arcade.min-x", 105), config.getInt("casino-arcade.max-x", 118));
        arcadeMinZ = Math.min(config.getInt("casino-arcade.min-z", 215), config.getInt("casino-arcade.max-z", 234));
        arcadeMaxZ = Math.max(config.getInt("casino-arcade.min-z", 215), config.getInt("casino-arcade.max-z", 234));
        casinoSofaAnchorX = config.getDouble("casino-sofa-anchor.x", 118.0);
        casinoSofaAnchorZ = config.getDouble("casino-sofa-anchor.z", 210.0);

        World w = Bukkit.getWorld(worldName);
        if (w != null) {
            entryPoint = new Location(
                    w,
                    config.getDouble("entry.x", 125.5),
                    config.getDouble("entry.y", 130.0),
                    config.getDouble("entry.z", 276.5)
            );
            kickPoint = new Location(
                    w,
                    config.getDouble("kick-outside.x", 129.5),
                    config.getDouble("kick-outside.y", 130.0),
                    config.getDouble("kick-outside.z", 271.5),
                    (float) config.getDouble("kick-outside.yaw", 180.0),
                    0.0f
            );
            casinoEntryPoint = new Location(
                    w,
                    config.getDouble("casino-entry.x", 97.5),
                    config.getDouble("casino-entry.y", 130.0),
                    config.getDouble("casino-entry.z", 177.5)
            );
            casinoKickPoint = new Location(
                    w,
                    config.getDouble("casino-kick-outside.x", 97.5),
                    config.getDouble("casino-kick-outside.y", 130.0),
                    config.getDouble("casino-kick-outside.z", 168.5),
                    (float) config.getDouble("casino-kick-outside.yaw", 180.0),
                    0.0f
            );
            djPoint = new Location(
                    w,
                    config.getDouble("dj.x", 119.5),
                    config.getDouble("dj.y", 131.0),
                    config.getDouble("dj.z", 297.5),
                    (float) config.getDouble("dj.yaw", 180.0),
                    0.0f
            );
        }

        clientRoster.clear();
        boolean needsSave = false;
        ConfigurationSection cs = config.getConfigurationSection("clients");
        if (cs != null) {
            for (String key : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(key);
                if (s == null) continue;
                String id = key.toLowerCase(Locale.ROOT);
                String disp = s.getString("display-name", key);
                String col = s.getString("color", "&b&l");
                Personality p;
                try {
                    p = Personality.valueOf(s.getString("personality", "PARTY_ANIMAL").toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    p = Personality.PARTY_ANIMAL;
                }
                String skName = s.getString("skin-name", key);
                String skVal = s.getString("skin-value", "");
                String skSig = s.getString("skin-signature", "");
                String[] baked = DEFAULT_PATRON_SKINS.get(id);
                if (baked != null && (skVal.isBlank() || skSig.isBlank()
                        || LEGACY_YOUTUBER_SKINS.contains(skName.toLowerCase(Locale.ROOT)))) {
                    skName = baked[0];
                    skVal = baked[1];
                    skSig = baked[2];
                    needsSave = true;
                }
                clientRoster.put(id, new ClientProfile(id, VenueArea.CLUB, disp, col, p, skName, skVal, skSig));
            }
        }

        ConfigurationSection casSec = config.getConfigurationSection("casino-clients");
        if (casSec == null) {
            for (String[] row : DEFAULT_CASINO_PATRON_SKINS) {
                String id = row[0];
                String[] baked = DEFAULT_PATRON_SKINS.getOrDefault(row[4], new String[]{row[4], "", ""});
                Personality p = Personality.valueOf(row[3]);
                clientRoster.put(id, new ClientProfile(id, VenueArea.CASINO, row[1], row[2], p, baked[0], baked[1], baked[2]));
            }
            needsSave = true;
        } else {
            for (String key : casSec.getKeys(false)) {
                ConfigurationSection s = casSec.getConfigurationSection(key);
                if (s == null) continue;
                String id = key.toLowerCase(Locale.ROOT);
                String disp = s.getString("display-name", key);
                String col = s.getString("color", "&6&l");
                Personality p;
                try {
                    p = Personality.valueOf(s.getString("personality", "SOCIAL_LOUNGER").toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    p = Personality.SOCIAL_LOUNGER;
                }
                String skName = s.getString("skin-name", key);
                String skVal = s.getString("skin-value", "");
                String skSig = s.getString("skin-signature", "");
                if (skVal.isBlank() || skSig.isBlank()
                        || ("victor".equals(id) && "DashNetwork".equalsIgnoreCase(skName))) {
                    for (String[] row : DEFAULT_CASINO_PATRON_SKINS) {
                        if (row[0].equals(id)) {
                            String[] baked = DEFAULT_PATRON_SKINS.get(row[4]);
                            if (baked != null) {
                                skName = baked[0]; skVal = baked[1]; skSig = baked[2];
                                needsSave = true;
                            }
                            break;
                        }
                    }
                }
                clientRoster.put(id, new ClientProfile(id, VenueArea.CASINO, disp, col, p, skName, skVal, skSig));
            }
        }
        if (needsSave) {
            saveClientSkinsToConfig();
        }
    }

    private void writeDefaultConfig() {
        configFile.getParentFile().mkdirs();
        YamlConfiguration def = new YamlConfiguration();
        def.set("settings.enabled", true);
        def.set("settings.world", "lowercity");
        def.set("settings.night-crowd", 9);
        def.set("settings.day-crowd", 3);
        def.set("bar-floor.x", 113);
        def.set("bar-floor.y", 130);
        def.set("bar-floor.min-z", 280);
        def.set("bar-floor.max-z", 286);
        def.set("entry.x", 125.5);
        def.set("entry.y", 130.0);
        def.set("entry.z", 276.5);
        def.set("kick-outside.x", 129.5);
        def.set("kick-outside.y", 130.0);
        def.set("kick-outside.z", 271.5);
        def.set("kick-outside.yaw", 180.0);

        // 9 distinct regular club clients with unique bold colors & signed city/casual skins (zero YouTubers)
        Object[][] defaults = {
                {"ziggy", "Ziggy", "&e&l", "DAY_WEIRDO"},
                {"julian", "Julian", "&b&l", "PARTY_ANIMAL"},
                {"mina", "Mina", "&d&l", "BAR_FLY"},
                {"devon", "Devon", "&a&l", "PARTY_ANIMAL"},
                {"tessa", "Tessa", "&5&l", "SOCIAL_LOUNGER"},
                {"kieran", "Kieran", "&6&l", "BAR_FLY"},
                {"zoe", "Zoe", "&c&l", "PARTY_ANIMAL"},
                {"mateo", "Mateo", "&3&l", "SOCIAL_LOUNGER"},
                {"chloe", "Chloe", "&9&l", "PARTY_ANIMAL"}
        };
        for (Object[] row : defaults) {
            String key = (String) row[0];
            String base = "clients." + key;
            String[] baked = DEFAULT_PATRON_SKINS.getOrDefault(key, new String[]{key, "", ""});
            def.set(base + ".display-name", row[1]);
            def.set(base + ".color", row[2]);
            def.set(base + ".personality", row[3]);
            def.set(base + ".skin-name", baked[0]);
            def.set(base + ".skin-value", baked[1]);
            def.set(base + ".skin-signature", baked[2]);
        }
        try {
            def.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoClubAI] Failed writing Events/casino_club_ai.yml: " + e.getMessage());
        }
    }

    private void resolveMissingMojangSkinsAsync() {
        List<ClientProfile> toFetch = new ArrayList<>();
        for (ClientProfile cp : clientRoster.values()) {
            if ((cp.skinValue == null || cp.skinValue.isBlank()) && !cp.lookupAttempted
                    && cp.skinName != null && !cp.skinName.isBlank()) {
                cp.lookupAttempted = true;
                toFetch.add(cp);
            }
        }
        if (toFetch.isEmpty()) return;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean dirty = false;
            for (ClientProfile cp : toFetch) {
                try {
                    com.destroystokyo.paper.profile.PlayerProfile prof = Bukkit.createProfile(null, cp.skinName);
                    if (prof.complete(true)) {
                        for (com.destroystokyo.paper.profile.ProfileProperty prop : prof.getProperties()) {
                            if ("textures".equals(prop.getName()) && prop.getValue() != null && prop.getSignature() != null) {
                                cp.skinValue = prop.getValue();
                                cp.skinSignature = prop.getSignature();
                                dirty = true;
                                break;
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }
            if (dirty) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    saveClientSkinsToConfig();
                    for (VenueActor a : activeActors.values()) {
                        if (!a.isStoryline && a.clientProfile != null && a.npc != null && a.npc.isSpawned()) {
                            SkinProcessor.hardenSpawnedCitizensSkin(
                                    a.npc, a.clientProfile.id, a.clientProfile.skinValue, a.clientProfile.skinSignature, null);
                        }
                    }
                });
            }
        });
    }

    private void saveClientSkinsToConfig() {
        if (config == null) config = YamlConfiguration.loadConfiguration(configFile);
        for (ClientProfile cp : clientRoster.values()) {
            String section = cp.venue == VenueArea.CASINO ? "casino-clients." : "clients.";
            String base = section + cp.id;
            config.set(base + ".display-name", cp.displayName);
            config.set(base + ".color", cp.colorCode);
            config.set(base + ".personality", cp.personality.name());
            config.set(base + ".skin-name", cp.skinName);
            config.set(base + ".skin-value", cp.skinValue != null ? cp.skinValue : "");
            config.set(base + ".skin-signature", cp.skinSignature != null ? cp.skinSignature : "");
        }
        try {
            config.save(configFile);
        } catch (IOException ignored) {}
    }

    /**
     * Pauses a storyline DCNPC's autonomous club behavior for 18 seconds when a player clicks them.
     */
    public void notifyStorylineInteraction(String charId, @Nullable Location playerLoc) {
        if (charId == null) return;
        VenueActor actor = activeActors.get("dcnpc:" + charId.toLowerCase(Locale.ROOT));
        if (actor == null) return;
        actor.dialogueFreezeUntilMs = System.currentTimeMillis() + 18_000L;
        unseatActorCleanly(actor);
        if (actor.npc != null && actor.npc.isSpawned()) {
            try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
            if (playerLoc != null) {
                NpcNavHelper.lookAt(actor.npc, playerLoc);
            }
        }
    }

    // =========================================================================
    // Venue Furniture Auto-Discovery (nightclub_sofa_long & nightclub_chair_brown)
    // =========================================================================

    public int scanVenueSeats(boolean verbose) {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return 0;

        // Preserve any current seat claims across re-scans
        Map<String, String> prevClaims = new HashMap<>();
        for (VenueSeat s : seats.values()) {
            if (s.claimedByActorId != null) prevClaims.put(s.id, s.claimedByActorId);
        }
        seats.clear();

        // Build indoor walkable flood-fill for Casino + Arcades so outdoor spots (like X=109, Z=231 behind wall) are excluded!
        computeCasinoIndoorTiles(w);

        Set<String> seenCoords = new HashSet<>();
        int barChairs = 0;
        int clubSofas = 0;
        int casinoBarChairs = 0;
        int arcadeChairs = 0;
        int casinoSofas = 0;

        // 1. Scan Nightclub Zone (floorCenter +- 42, ground level Y <= 134.5)
        Location floorCenter = danceFloorService.getFloorCenterLocation();
        if (floorCenter == null) {
            floorCenter = new Location(w, 119.0, 130.0, 287.5);
        }
        if (w.isChunkLoaded(floorCenter.getBlockX() >> 4, floorCenter.getBlockZ() >> 4)) {
            for (Entity ent : w.getNearbyEntities(floorCenter, 42.0, 6.0, 42.0)) {
                if (isIgnoredServiceEntity(ent)) continue;
                Location loc = ent.getLocation();
                if (loc.getY() > 134.5 || loc.getZ() < 252.0) continue;
                String furnitureId = resolveFurnitureModelId(ent);
                if (furnitureId == null) continue;
                String norm = furnitureId.toLowerCase(Locale.ROOT);
                String coordKey = coordDedupeKey(norm, loc);
                if (!seenCoords.add(coordKey)) continue;

                if (norm.contains("nightclub_chair_brown")) {
                    float yaw = normalizeChairYaw(loc.getYaw(), loc);
                    // Tall bar stool: raise +0.68 on Small ArmorStand so NPC sits properly on top of the 1-block tall stool!
                    Location sitLoc = new Location(w, loc.getX(), loc.getY() + 0.68, loc.getZ(), yaw, 0.0f);
                    Location app = resolveBarOrFrontApproach(w, loc, yaw);
                    String sid = "club_bar_" + seats.size();
                    VenueSeat vs = new VenueSeat(sid, SeatKind.CLUB_BAR, sitLoc, app, null);
                    vs.claimedByActorId = prevClaims.get(sid);
                    seats.put(sid, vs);
                    barChairs++;
                } else if (norm.contains("nightclub_sofa_long")) {
                    clubSofas += registerDoubleSofaSeats(w, loc, SeatKind.CLUB_SOFA, "club_sofa", prevClaims, 0.46, 0.54, false);
                }
            }
        }

        // 2. Scan Casino Zone: Bar (88..96, 195..203), Arcades (105..118, 215..234), Sofas (118, 210), Main Floor
        Location casinoScanCenter = new Location(w, 102.0, casinoY, 206.0);
        if (w.isChunkLoaded(casinoScanCenter.getBlockX() >> 4, casinoScanCenter.getBlockZ() >> 4)) {
            for (Entity ent : w.getNearbyEntities(casinoScanCenter, 34.0, 5.5, 36.0)) {
                if (isIgnoredServiceEntity(ent)) continue;
                Location loc = ent.getLocation();
                if (loc.getY() > 134.5 || loc.getZ() >= 245.0) continue;

                String furnitureId = resolveFurnitureModelId(ent);
                if (furnitureId == null) continue;
                String norm = furnitureId.toLowerCase(Locale.ROOT);
                String coordKey = coordDedupeKey(norm, loc);
                if (!seenCoords.add(coordKey)) continue;

                boolean inCasinoBar = loc.getX() >= (casinoBarMinX - 2.0) && loc.getX() <= (casinoBarMaxX + 2.0)
                        && loc.getZ() >= (casinoBarMinZ - 2.0) && loc.getZ() <= (casinoBarMaxZ + 2.0);
                boolean inArcade = loc.getX() >= (arcadeMinX - 1.5) && loc.getX() <= (arcadeMaxX + 1.5)
                        && loc.getZ() >= (arcadeMinZ - 1.5) && loc.getZ() <= (arcadeMaxZ + 1.5);
                boolean nearSofas = Math.abs(loc.getX() - casinoSofaAnchorX) <= 10.0
                        && Math.abs(loc.getZ() - casinoSofaAnchorZ) <= 10.0;

                if (inCasinoBar && (norm.contains("chair") || norm.contains("stool"))) {
                    float yaw = loc.getYaw();
                    Location barCenter = new Location(w, (casinoBarMinX + casinoBarMaxX) * 0.5, casinoY, (casinoBarMinZ + casinoBarMaxZ) * 0.5);
                    Location app = findCustomerSideBarApproach(w, loc, barCenter, true);
                    if (!isInsideCasinoIndoor(app)) continue;
                    // Bar stool +0.68 height fix!
                    Location sitLoc = new Location(w, loc.getX(), loc.getY() + 0.68, loc.getZ(), yaw, 0.0f);
                    String sid = "casino_bar_" + seats.size();
                    VenueSeat vs = new VenueSeat(sid, SeatKind.CASINO_BAR, sitLoc, app, null);
                    vs.claimedByActorId = prevClaims.get(sid);
                    seats.put(sid, vs);
                    casinoBarChairs++;
                } else if (inArcade && norm.contains("scifi_chair_3")) {
                    // Reject any chair outside the building wall (e.g. X=109, Z=231 outside wall)!
                    if (!hasCeilingOverhead(w, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ())) continue;
                    float yaw = loc.getYaw();
                    Location app = findClearApproachAround(w, loc, yawToFwd(yaw), true);
                    if (!isInsideCasinoIndoor(app)) continue;
                    Location sitLoc = new Location(w, loc.getX(), loc.getY() + 0.06, loc.getZ(), yaw, 0.0f);
                    String sid = "arcade_" + seats.size();
                    VenueSeat vs = new VenueSeat(sid, SeatKind.CASINO_ARCADE, sitLoc, app, null);
                    vs.claimedByActorId = prevClaims.get(sid);
                    seats.put(sid, vs);
                    arcadeChairs++;
                } else if ((nearSofas || inCasinoArea(loc)) && norm.contains("casino_decoration_v1_sofa_red_single")) {
                    float yaw = loc.getYaw();
                    Location sitLoc = new Location(w, loc.getX(), loc.getY() + 0.06, loc.getZ(), yaw, 0.0f);
                    Location app = findClearApproachAround(w, sitLoc, yawToFwd(yaw), true);
                    if (!isInsideCasinoIndoor(app)) continue;
                    String sid = "csofa_single_" + seats.size();
                    VenueSeat vs = new VenueSeat(sid, SeatKind.CASINO_SOFA, sitLoc, app, null);
                    vs.claimedByActorId = prevClaims.get(sid);
                    seats.put(sid, vs);
                    casinoSofas++;
                } else if ((nearSofas || inCasinoArea(loc)) && norm.contains("casino_decoration_v1_sofa_red") && !norm.contains("no_rest")) {
                    casinoSofas += registerDoubleSofaSeats(w, loc, SeatKind.CASINO_SOFA, "csofa", prevClaims, 0.50, 0.50, true);
                }
            }
        }

        if (entryPoint == null) entryPoint = new Location(w, 125.5, 130.0, 276.5);
        if (casinoEntryPoint == null) casinoEntryPoint = new Location(w, 97.5, 130.0, 177.5);
        if (casinoKickPoint == null) casinoKickPoint = new Location(w, 97.5, 130.0, 168.5, 180.0f, 0.0f);

        seedVenueBrainWaypoints(w);

        if (verbose) {
            plugin.getLogger().info("[CasinoClubAI] Scanned seats -> Club(bar=" + barChairs + ", sofa=" + clubSofas
                    + ") Casino(bar=" + casinoBarChairs + ", arcade=" + arcadeChairs + ", sofa=" + casinoSofas + ")");
        }
        return barChairs + clubSofas + casinoBarChairs + arcadeChairs + casinoSofas;
    }

    private void seedVenueBrainWaypoints(World w) {
        List<Location> seeds = new ArrayList<>();
        if (entryPoint != null && w.equals(entryPoint.getWorld())) seeds.add(entryPoint);
        if (casinoEntryPoint != null && w.equals(casinoEntryPoint.getWorld())) seeds.add(casinoEntryPoint);

        Location clubFloor = danceFloorService.getFloorCenterLocation();
        if (clubFloor != null && w.equals(clubFloor.getWorld())) {
            int fx = clubFloor.getBlockX(), fy = clubFloor.getBlockY(), fz = clubFloor.getBlockZ();
            for (int dx = -4; dx <= 4; dx += 3) {
                for (int dz = -4; dz <= 4; dz += 3) {
                    Location p = new Location(w, fx + dx + 0.5, fy, fz + dz + 0.5);
                    if (NpcLearningBrain.isCleanOpenSpot(p)) seeds.add(p);
                }
            }
        }
        for (VenueSeat s : seats.values()) {
            if (s.approachLoc != null && w.equals(s.approachLoc.getWorld())
                    && NpcLearningBrain.isCleanOpenSpot(s.approachLoc)) {
                seeds.add(s.approachLoc);
            }
        }
        if (!indoorCasinoTiles.isEmpty()) {
            int count = 0;
            for (long key : indoorCasinoTiles) {
                int bx = (int) (key >> 32);
                int bz = (int) key;
                if (((bx + bz) & 3) != 0) continue;
                double wy = NpcNavHelper.findWalkableY(w, bx, casinoY, bz, 2);
                Location p = new Location(w, bx + 0.5, wy, bz + 0.5);
                if (NpcLearningBrain.isCleanOpenSpot(p)) {
                    seeds.add(p);
                    if (++count >= 60) break;
                }
            }
        }
        learningBrain.seedVerifiedWaypoints(seeds);
    }

    private int registerDoubleSofaSeats(World w, Location loc, SeatKind kind, String prefix,
                                        Map<String, String> prevClaims, double offLeft, double offRight, boolean requireIndoorCasino) {
        float yaw = loc.getYaw();
        Vector fwd = yawToFwd(yaw);
        Vector right = new Vector(fwd.getZ(), 0, -fwd.getX()).normalize();

        String idL = prefix + "_" + seats.size();
        String idR = prefix + "_" + (seats.size() + 1);
        Location sitL = loc.clone().add(right.clone().multiply(-offLeft));
        sitL.setY(loc.getY() + 0.06);
        sitL.setYaw(yaw);
        Location appL = findClearApproachAround(w, sitL, fwd, requireIndoorCasino);

        Location sitR = loc.clone().add(right.clone().multiply(offRight));
        sitR.setY(loc.getY() + 0.06);
        sitR.setYaw(yaw);
        Location appR = findClearApproachAround(w, sitR, fwd, requireIndoorCasino);

        int added = 0;
        boolean okL = !requireIndoorCasino || isInsideCasinoIndoor(appL);
        boolean okR = !requireIndoorCasino || isInsideCasinoIndoor(appR);
        if (okL) {
            VenueSeat sL = new VenueSeat(idL, kind, sitL, appL, okR ? idR : null);
            sL.claimedByActorId = prevClaims.get(idL);
            seats.put(idL, sL);
            added++;
        }
        if (okR) {
            VenueSeat sR = new VenueSeat(idR, kind, sitR, appR, okL ? idL : null);
            sR.claimedByActorId = prevClaims.get(idR);
            seats.put(idR, sR);
            added++;
        }
        return added;
    }

    private static boolean isIgnoredServiceEntity(Entity ent) {
        return ent.getScoreboardTags().contains(TAG_CLUB_AI_NPC)
                || ent.getScoreboardTags().contains(TAG_CLUB_SEAT)
                || ent.getScoreboardTags().contains(CasinoDanceFloorService.TAG_CLUB_PROP);
    }

    private static String coordDedupeKey(String norm, Location loc) {
        return norm + "@" + (int) Math.round(loc.getX() * 2) + ":" + (int) Math.round(loc.getY() * 2) + ":" + (int) Math.round(loc.getZ() * 2);
    }

    private static Vector yawToFwd(float yaw) {
        double rad = Math.toRadians(yaw);
        return new Vector(-Math.sin(rad), 0, Math.cos(rad)).normalize();
    }

    private boolean inCasinoArea(Location loc) {
        double x = loc.getX();
        double z = loc.getZ();
        return x >= (casinoMinX - 4.0) && x <= Math.max(arcadeMaxX, casinoSofaAnchorX) + 4.0
                && z >= (casinoMinZ - 4.0) && z <= (arcadeMaxZ + 2.0);
    }

    private void computeCasinoIndoorTiles(World w) {
        indoorCasinoTiles.clear();
        int minX = Math.min(casinoMinX, Math.min(casinoBarMinX, arcadeMinX)) - 6;
        int maxX = Math.max(casinoMaxX, Math.max(arcadeMaxX, (int) Math.ceil(casinoSofaAnchorX))) + 6;
        int minZ = Math.min(casinoMinZ, casinoBarMinZ) - 4;
        int maxZ = Math.max(arcadeMaxZ, casinoBarMaxZ) + 4;
        int seedX = (casinoMinX + casinoMaxX) / 2;
        int seedZ = (casinoMinZ + casinoMaxZ) / 2;
        if (!w.isChunkLoaded(seedX >> 4, seedZ >> 4)) return;

        int seedY = (int) Math.floor(NpcNavHelper.findWalkableY(w, seedX, casinoY, seedZ, 2));
        ArrayDeque<long[]> queue = new ArrayDeque<>();
        long seedKey = packXZ(seedX, seedZ);
        indoorCasinoTiles.add(seedKey);
        queue.add(new long[]{seedX, seedY, seedZ});

        int[][] card = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty() && indoorCasinoTiles.size() < 4500) {
            long[] cur = queue.poll();
            int cx = (int) cur[0], cy = (int) cur[1], cz = (int) cur[2];
            for (int[] d : card) {
                int nx = cx + d[0], nz = cz + d[1];
                if (nx < minX || nx > maxX || nz < minZ || nz > maxZ) continue;
                long nk = packXZ(nx, nz);
                if (indoorCasinoTiles.contains(nk)) continue;
                if (!w.isChunkLoaded(nx >> 4, nz >> 4)) continue;

                double wy = NpcNavHelper.findWalkableY(w, nx, cy, nz, 1);
                int ny = (int) Math.floor(wy + 0.05);
                if (Math.abs(ny - cy) > 1 || ny < casinoY - 2 || ny > casinoY + 3) continue;
                if (!hasCeilingOverhead(w, nx, ny, nz)) continue;
                indoorCasinoTiles.add(nk);
                queue.add(new long[]{nx, ny, nz});
            }
        }
    }

    private boolean isInsideCasinoIndoor(@Nullable Location loc) {
        if (loc == null) return false;
        if (indoorCasinoTiles.isEmpty()) return true;
        int bx = loc.getBlockX(), bz = loc.getBlockZ();
        if (indoorCasinoTiles.contains(packXZ(bx, bz))) return true;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (indoorCasinoTiles.contains(packXZ(bx + dx, bz + dz))) return true;
            }
        }
        return false;
    }

    private static boolean hasCeilingOverhead(World w, int x, int baseY, int z) {
        for (int dy = 2; dy <= 24; dy++) {
            if (w.getBlockAt(x, baseY + dy, z).getType().isSolid()) return true;
        }
        return false;
    }

    private static long packXZ(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xffffffffL);
    }

    private Location resolveBarOrFrontApproach(World w, Location chairLoc, float yaw) {
        // Check if chair is adjacent to bar floor strip (113, 130, 280..286)
        if (Math.abs(chairLoc.getX() - (barX + 0.5)) <= 2.5
                && chairLoc.getZ() >= (barMinZ - 1.5) && chairLoc.getZ() <= (barMaxZ + 1.5)) {
            double clampedZ = Math.max(barMinZ + 0.4, Math.min(barMaxZ + 0.6, chairLoc.getZ()));
            double y = NpcNavHelper.findWalkableY(w, barX, barY, (int) Math.floor(clampedZ), 2);
            return new Location(w, barX + 0.5, y, clampedZ, yaw, 0.0f);
        }
        return findClearApproachAround(w, chairLoc, yawToFwd(yaw), false);
    }

    private Location findCustomerSideBarApproach(World w, Location chairLoc, Location barCenter, boolean requireIndoorCasino) {
        Location best = null;
        double bestDistSq = -1.0;
        double[] radii = {0.95, 1.25};
        int refY = (int) Math.round(chairLoc.getY());
        for (double rad : radii) {
            for (int deg = 0; deg < 360; deg += 45) {
                double r = Math.toRadians(deg);
                Location probe = chairLoc.clone().add(Math.cos(r) * rad, 0, Math.sin(r) * rad);
                int bx = probe.getBlockX();
                int bz = probe.getBlockZ();
                double wy = NpcNavHelper.findWalkableY(w, bx, refY, bz, 2);
                if (requireIndoorCasino && !indoorCasinoTiles.isEmpty() && !indoorCasinoTiles.contains(packXZ(bx, bz))) {
                    continue;
                }
                if (!w.getBlockAt(bx, (int) Math.floor(wy), bz).getType().isSolid()
                        && w.getBlockAt(bx, (int) Math.floor(wy) - 1, bz).getType().isSolid()) {
                    Location cand = new Location(w, bx + 0.5, wy, bz + 0.5, chairLoc.getYaw(), 0.0f);
                    double dSq = horizontalDistSq(cand, barCenter);
                    if (dSq > bestDistSq) {
                        bestDistSq = dSq;
                        best = cand;
                    }
                }
            }
            if (best != null) return best;
        }
        return findClearApproachAround(w, chairLoc, yawToFwd(chairLoc.getYaw()), requireIndoorCasino);
    }

    private Location findClearApproachAround(World w, Location origin, Vector preferredDir, boolean requireIndoorCasino) {
        Vector[] dirs = {
                preferredDir.clone(),
                preferredDir.clone().multiply(-1),
                new Vector(1, 0, 0), new Vector(-1, 0, 0),
                new Vector(0, 0, 1), new Vector(0, 0, -1)
        };
        for (Vector d : dirs) {
            Location probe = origin.clone().add(d.clone().multiply(0.95));
            int bx = probe.getBlockX();
            int bz = probe.getBlockZ();
            int refY = (int) Math.round(origin.getY());
            double wy = NpcNavHelper.findWalkableY(w, bx, refY, bz, 2);
            if (requireIndoorCasino && !indoorCasinoTiles.isEmpty() && !indoorCasinoTiles.contains(packXZ(bx, bz))) {
                continue;
            }
            if (!w.getBlockAt(bx, (int) Math.floor(wy), bz).getType().isSolid()
                    && w.getBlockAt(bx, (int) Math.floor(wy) - 1, bz).getType().isSolid()) {
                return new Location(w, bx + 0.5, wy, bz + 0.5, origin.getYaw(), 0.0f);
            }
        }
        return origin.clone();
    }

    private float normalizeChairYaw(float rawYaw, Location chairLoc) {
        if (Math.abs(rawYaw) > 0.5f) return rawYaw;
        // If bar stool at X ~ 112..114, face toward bar floor (east) or counter (west)
        if (chairLoc.getX() >= barX) {
            return 90.0f;
        }
        return rawYaw;
    }

    private @Nullable String resolveFurnitureModelId(Entity ent) {
        // 1. Check MyFurniture API via reflection
        try {
            if (!mfChecked) {
                mfChecked = true;
                Class<?> apiCls = Class.forName("com.ssomar.myfurniture.api.MyFurnitureAPI");
                mfGetPlacedByEntity = apiCls.getMethod("getPlacedFurnitureByEntity", Entity.class);
                Class<?> placedCls = Class.forName("com.ssomar.myfurniture.furniture.placed.PlacedFurniture");
                mfPlacedGetId = placedCls.getMethod("getId");
                mfPlacedGetLoc = placedCls.getMethod("getLocation");
            }
            if (mfGetPlacedByEntity != null && mfPlacedGetId != null) {
                Object placed = mfGetPlacedByEntity.invoke(null, ent);
                if (placed != null) {
                    Object id = mfPlacedGetId.invoke(placed);
                    if (id != null) return String.valueOf(id);
                }
            }
        } catch (Throwable ignored) {}

        // 2. Fallback: ItemDisplay itemModel key
        if (ent instanceof ItemDisplay disp && disp.getItemStack() != null && disp.getItemStack().hasItemMeta()) {
            var meta = disp.getItemStack().getItemMeta();
            if (meta != null && meta.hasItemModel() && meta.getItemModel() != null) {
                return meta.getItemModel().getKey();
            }
        }
        return null;
    }

    // =========================================================================
    // Time-of-Day & AI Brain Loop (~1.33Hz)
    // =========================================================================

    private boolean isNightPeak(@Nullable World w) {
        if (crowdOverride == CrowdOverride.NIGHT) return true;
        if (crowdOverride == CrowdOverride.DAY) return false;
        if (w == null) return true;
        long t = w.getTime() % 24000L;
        return t >= 13000L && t <= 22800L;
    }

    private boolean isDaylight(@Nullable World w) {
        if (crowdOverride == CrowdOverride.DAY) return true;
        if (crowdOverride == CrowdOverride.NIGHT) return false;
        if (w == null) return false;
        long t = w.getTime() % 24000L;
        return t < 11500L;
    }

    private int computeDesiredClientCount(@Nullable World w, VenueArea area) {
        if (!enabled) return 0;
        int nMax = (area == VenueArea.CASINO) ? casinoNightCrowd : nightMaxCrowd;
        int dMin = (area == VenueArea.CASINO) ? casinoDayCrowd : dayCrowd;
        if (isNightPeak(w)) return nMax;
        if (isDaylight(w)) return dMin;
        return Math.max(dMin, (nMax + dMin) / 2); // Dusk/Dawn ramp
    }

    private boolean isAnyPlayerNear(World w, Location center, double radius) {
        if (!w.isChunkLoaded(center.getBlockX() >> 4, center.getBlockZ() >> 4)) return false;
        double rSq = radius * radius;
        for (Player p : w.getPlayers()) {
            if (p.isOnline() && p.getLocation().distanceSquared(center) <= rSq) return true;
        }
        return false;
    }

    private void tickAiBrain() {
        if (!enabled || CitizensAPI.getPlugin() == null || !CitizensAPI.hasImplementation()) return;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        Location clubRef = danceFloorService.getFloorCenterLocation();
        if (clubRef == null) clubRef = new Location(w, 119.0, 130.0, 287.5);
        Location casinoRef = new Location(w, 100.0, casinoY, 202.0);

        boolean clubLoaded = w.isChunkLoaded(clubRef.getBlockX() >> 4, clubRef.getBlockZ() >> 4);
        boolean casinoLoaded = w.isChunkLoaded(casinoRef.getBlockX() >> 4, casinoRef.getBlockZ() >> 4);
        if (!clubLoaded && !casinoLoaded) return;

        if (seats.isEmpty() || !initialScanDone) {
            scanVenueSeats(false);
            initialScanDone = true;
        }

        long now = System.currentTimeMillis();
        boolean day = isDaylight(w);
        boolean night = isNightPeak(w);

        if (!hazardsPurgedOnce) {
            hazardsPurgedOnce = true;
            learningBrain.purgeFalseHazards(w);
        }
        if (now - lastBrainSaveMs >= 30_000L) {
            lastBrainSaveMs = now;
            learningBrain.saveIfDirty();
        }

        // 1. Sync Modular Storyline DCNPCs bound via /dcnpc venue & dedicated Nightclub DJ at (119, 131, 297)
        syncStorylineVenueActors(w);
        reconcileClubDj(w, clubLoaded, day, now);

        // 2. Scale ambient regular client crowd cleanly for both Nightclub & Casino across loaded chunks
        for (VenueArea area : VenueArea.values()) {
            boolean areaActive = (area == VenueArea.CLUB ? clubLoaded : casinoLoaded);
            Location areaCenter = (area == VenueArea.CLUB ? clubRef : casinoRef);
            int desired = areaActive ? computeDesiredClientCount(w, area) : 0;
            List<VenueActor> ambient = new ArrayList<>();
            for (VenueActor a : activeActors.values()) {
                if (!a.isStoryline && a.venue == area) ambient.add(a);
            }
            int currentCount = ambient.size();
            int guard = 0;
            while (currentCount < desired && guard++ < 16) {
                if (!spawnNextAvailableClient(w, area, day, areaCenter, true)) break;
                currentCount++;
            }
            if (ambient.size() > desired) {
                for (VenueActor a : ambient) {
                    if (!(a.venue == VenueArea.CLUB && a.weirdo) && a.state != AiState.LEAVING_CLUB) {
                        transitionToLeaving(a);
                        break;
                    }
                }
            }
        }

        // Keep Casino Arcades active with at least 2 NPCs playing whenever open seats exist
        if (casinoLoaded && countActiveArcadePatrons() < 2) {
            VenueSeat arcadeSeat = findOpenSeatForArea(VenueArea.CASINO, SeatKind.CASINO_ARCADE, false);
            if (arcadeSeat != null) {
                for (VenueActor a : activeActors.values()) {
                    if (!a.isStoryline && a.venue == VenueArea.CASINO && a.state == AiState.DANCING_FLOOR) {
                        transitionToSeat(a, arcadeSeat, now);
                        break;
                    }
                }
            }
        }

        // 3. Reconcile bass drops -> Nightclub crowd cheer reaction
        long latestDrop = danceFloorService.getLastBassDropAtMs();
        if (latestDrop > lastHandledBassDropMs && (now - latestDrop) <= 3000L) {
            lastHandledBassDropMs = latestDrop;
            triggerBassDropCrowdReaction(now);
        }

        // 4. Advance AI state machine for every actor across both venues
        for (VenueActor actor : new ArrayList<>(activeActors.values())) {
            if (actor.npc == null || !actor.npc.isSpawned() || actor.npc.getEntity() == null) {
                if (!actor.isStoryline) cleanupActor(actor);
                continue;
            }
            if (actor.isStoryline && now < actor.dialogueFreezeUntilMs) {
                continue;
            }
            if (actor.venue == VenueArea.CLUB && !actor.isStoryline && day && actor.weirdo
                    && actor.state != AiState.DANCING_FLOOR && actor.state != AiState.WALKING_TO_DANCE) {
                transitionToDance(actor, false, now);
                continue;
            }
            evaluateActorState(actor, w, day, night, now);
        }
    }

    private void reconcileClubDj(World w, boolean clubLoaded, boolean day, long now) {
        if (djPoint == null || djPoint.getWorld() == null) {
            djPoint = new Location(w, 119.5, 131.0, 297.5, 180.0f, 0.0f);
        }
        boolean hasManualWandDj = butlerService != null && butlerService.getStaffService() != null
                && butlerService.getStaffService().hasWandDjNear(djPoint, 4.5);
        boolean wantDj = enabled && clubLoaded && !day && !hasManualWandDj;
        if (!wantDj) {
            despawnClubDj();
            return;
        }
        if (activeClubDjNpc != null && activeClubDjNpc.isSpawned() && activeClubDjNpc.getEntity() != null) {
            Location cur = activeClubDjNpc.getEntity().getLocation();
            if (!cur.getWorld().equals(djPoint.getWorld()) || cur.distanceSquared(djPoint) > 2.25) {
                activeClubDjNpc.teleport(djPoint, PlayerTeleportEvent.TeleportCause.PLUGIN);
            }
            return;
        }
        despawnClubDj();
        String djTag = ColorUtil.colorize("&d&lDJ Vex");
        if (djTag.length() > 16) djTag = djTag.substring(0, 16);
        NPC djNpc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, djTag);
        djNpc.data().setPersistent("temp_walker", true);
        djNpc.data().setPersistent("saving", false);
        djNpc.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
        djNpc.data().setPersistent(TAG_CLUB_DJ_NPC, "dj_vex");
        djNpc.setProtected(true);

        SkinTrait st = djNpc.getOrAddTrait(SkinTrait.class);
        st.setShouldUpdateSkins(false);
        st.setSkinPersistent("club_dj_vex", BOUNCER_SKIN_SIG, BOUNCER_SKIN_VALUE);
        LookClose lc = djNpc.getOrAddTrait(LookClose.class);
        lc.lookClose(false);

        Location spawn = djPoint.clone();
        double wy = NpcNavHelper.findWalkableY(w, spawn.getBlockX(), spawn.getBlockY(), spawn.getBlockZ(), 2);
        spawn.setY(wy);
        djNpc.spawn(spawn);
        if (djNpc.getEntity() instanceof org.bukkit.entity.LivingEntity le) {
            try { le.setCollidable(false); } catch (Throwable ignored) {}
        }
        SkinProcessor.hardenSpawnedCitizensSkin(djNpc, "club_dj_vex", BOUNCER_SKIN_VALUE, BOUNCER_SKIN_SIG, null);
        activeClubDjNpc = djNpc;
        nextDjBubbleAtMs = now + 3500L;
        nextDjAnimAtMs = now;
        lastDjSkinCheckMs = now;
    }

    private void despawnClubDj() {
        if (activeClubDjNpc != null) {
            try { activeClubDjNpc.destroy(); } catch (Throwable ignored) {}
            activeClubDjNpc = null;
        }
    }

    private static boolean isClubOrCasinoZone(@Nullable VenueZoneType zone) {
        return zone == VenueZoneType.CLUB_DANCEFLOOR
                || zone == VenueZoneType.CLUB_BAR
                || zone == VenueZoneType.CLUB_LOUNGE
                || zone == VenueZoneType.STRIPCLUB
                || zone == VenueZoneType.CASINO_MAIN
                || zone == VenueZoneType.VIP_LOUNGE;
    }

    private void syncStorylineVenueActors(World w) {
        NpcRegistry reg = plugin.getNpcRegistry();
        if (reg == null) return;

        // Release any tracked storyline actor whose zone was moved out of Club/Casino (e.g. SLUMS)
        Iterator<Map.Entry<String, VenueActor>> it = activeActors.entrySet().iterator();
        while (it.hasNext()) {
            VenueActor a = it.next().getValue();
            if (!a.isStoryline) continue;
            String charId = a.storylineCharId;
            NpcCharacter ch = charId != null ? reg.getCharacter(charId) : null;
            VenueZoneType curZone = ch != null ? VenueZoneType.parse(ch.getVenueZone()) : null;
            if (!isClubOrCasinoZone(curZone)) {
                unseatActorCleanly(a);
                it.remove();
            }
        }

        for (NpcCharacter c : reg.getAllCharacters()) {
            VenueZoneType zone = VenueZoneType.parse(c.getVenueZone());
            if (!isClubOrCasinoZone(zone)) continue;
            String key = "dcnpc:" + c.getId();
            if (activeActors.containsKey(key)) continue;

            NPC found = plugin.getNpcZoneManager() != null
                    ? plugin.getNpcZoneManager().findCitizensNpc(c.getId(), w.getName())
                    : null;
            if (found != null && found.isSpawned()
                    && found.data().has("dcnpc_id")
                    && !CitizensNpcListener.isNonStorylineManagedNpc(found)) {
                VenueActor actor = new VenueActor(key, c.getId(), zone, found);
                actor.state = AiState.DANCING_FLOOR;
                actor.stateEndsAtMs = System.currentTimeMillis() + 5000L;
                activeActors.put(key, actor);
            }
        }
    }

    private boolean spawnNextAvailableClient(World w, VenueArea area, boolean day, Location fallbackCenter, boolean naturalScatter) {
        ClientProfile chosen = null;
        if (area == VenueArea.CLUB && day) {
            for (ClientProfile cp : clientRoster.values()) {
                if (cp.venue == VenueArea.CLUB && cp.personality == Personality.DAY_WEIRDO && !activeActors.containsKey(cp.id)) {
                    chosen = cp;
                    break;
                }
            }
        }
        if (chosen == null) {
            List<ClientProfile> pool = new ArrayList<>();
            for (ClientProfile cp : clientRoster.values()) {
                if (cp.venue == area && !activeActors.containsKey(cp.id)) pool.add(cp);
            }
            if (pool.isEmpty()) return false;
            chosen = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        }

        // Pick natural starting seat/floor spot so rooms look naturally populated instead of popping in at doorways!
        VenueSeat scatterSeat = null;
        Location spawnLoc = null;
        boolean startDancingImmediately = false;

        if (naturalScatter) {
            if (area == VenueArea.CASINO) {
                if (countActiveArcadePatrons() < 2) {
                    scatterSeat = findOpenSeatForArea(VenueArea.CASINO, SeatKind.CASINO_ARCADE, false);
                }
                if (scatterSeat == null && ThreadLocalRandom.current().nextInt(100) < 52) {
                    int sRoll = ThreadLocalRandom.current().nextInt(100);
                    SeatKind pref = sRoll < 38 ? SeatKind.CASINO_ARCADE : (sRoll < 70 ? SeatKind.CASINO_BAR : SeatKind.CASINO_SOFA);
                    scatterSeat = findOpenSeatForArea(VenueArea.CASINO, pref, true);
                }
                if (scatterSeat != null && scatterSeat.approachLoc != null) {
                    spawnLoc = scatterSeat.approachLoc.clone();
                } else {
                    for (int attempt = 0; attempt < 10; attempt++) {
                        int rx = ThreadLocalRandom.current().nextInt(casinoMinX, casinoMaxX + 1);
                        int rz = ThreadLocalRandom.current().nextInt(casinoMinZ, casinoMaxZ + 1);
                        double ry = NpcNavHelper.findWalkableY(w, rx, casinoY + 1, rz, 2);
                        Location cand = new Location(w, rx + 0.5, ry, rz + 0.5);
                        if (isInsideCasinoIndoor(cand) && hasCeilingOverhead(w, rx, (int) Math.floor(ry), rz)) {
                            spawnLoc = cand;
                            startDancingImmediately = true;
                            break;
                        }
                    }
                }
            } else {
                if (day && chosen.personality == Personality.DAY_WEIRDO) {
                    int dx = ThreadLocalRandom.current().nextInt(danceFloorService.getMinX(), danceFloorService.getMaxX() + 1);
                    int dz = ThreadLocalRandom.current().nextInt(danceFloorService.getMinZ(), danceFloorService.getMaxZ() + 1);
                    double dy = NpcNavHelper.findWalkableY(w, dx, danceFloorService.getFloorY() + 1, dz, 2);
                    spawnLoc = new Location(w, dx + 0.5, dy, dz + 0.5);
                    startDancingImmediately = true;
                } else if (ThreadLocalRandom.current().nextInt(100) < (day ? 75 : 44)) {
                    scatterSeat = findOpenSeatForArea(VenueArea.CLUB, ThreadLocalRandom.current().nextBoolean() ? SeatKind.CLUB_BAR : SeatKind.CLUB_SOFA, true);
                    if (scatterSeat != null && scatterSeat.approachLoc != null) {
                        spawnLoc = scatterSeat.approachLoc.clone();
                    }
                } else if (!day) {
                    int dx = ThreadLocalRandom.current().nextInt(danceFloorService.getMinX(), danceFloorService.getMaxX() + 1);
                    int dz = ThreadLocalRandom.current().nextInt(danceFloorService.getMinZ(), danceFloorService.getMaxZ() + 1);
                    double dy = NpcNavHelper.findWalkableY(w, dx, danceFloorService.getFloorY() + 1, dz, 2);
                    spawnLoc = new Location(w, dx + 0.5, dy, dz + 0.5);
                    startDancingImmediately = true;
                }
            }
        }

        if (spawnLoc == null) {
            Location baseSpawn = (area == VenueArea.CASINO)
                    ? (casinoEntryPoint != null && casinoEntryPoint.getWorld() != null ? casinoEntryPoint.clone() : fallbackCenter.clone())
                    : (entryPoint != null && entryPoint.getWorld() != null ? entryPoint.clone() : fallbackCenter.clone());
            spawnLoc = baseSpawn.clone();
            double wy = NpcNavHelper.findWalkableY(w, spawnLoc.getBlockX(), spawnLoc.getBlockY(), spawnLoc.getBlockZ(), 3);
            spawnLoc.setY(wy);
        }

        String coloredTag = ColorUtil.colorize(chosen.colorCode + chosen.displayName);
        if (coloredTag.length() > 16) coloredTag = coloredTag.substring(0, 16);
        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, coloredTag);
        npc.data().setPersistent("temp_walker", true);
        npc.data().setPersistent("saving", false);
        npc.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
        npc.data().setPersistent(TAG_CLUB_AI_NPC, chosen.id);
        npc.setProtected(true);

        if (chosen.skinValue != null && !chosen.skinValue.isBlank()
                && chosen.skinSignature != null && !chosen.skinSignature.isBlank()) {
            SkinTrait st = npc.getOrAddTrait(SkinTrait.class);
            st.setShouldUpdateSkins(false);
            st.setSkinPersistent("club_" + chosen.id, chosen.skinSignature, chosen.skinValue);
        } else if (chosen.skinName != null && !chosen.skinName.isBlank()) {
            SkinTrait st = npc.getOrAddTrait(SkinTrait.class);
            st.setSkinName(chosen.skinName, true);
        }

        LookClose lc = npc.getOrAddTrait(LookClose.class);
        lc.lookClose(false);
        npc.spawn(spawnLoc);
        if (npc.getEntity() instanceof org.bukkit.entity.LivingEntity le) {
            try { le.setCollidable(false); } catch (Throwable ignored) {}
        }

        if (chosen.skinValue != null && !chosen.skinValue.isBlank()
                && chosen.skinSignature != null && !chosen.skinSignature.isBlank()) {
            SkinProcessor.hardenSpawnedCitizensSkin(npc, "club_" + chosen.id, chosen.skinValue, chosen.skinSignature, null);
        }

        VenueActor actor = new VenueActor(chosen.id, chosen);
        actor.npc = npc;
        activeActors.put(chosen.id, actor);

        long now = System.currentTimeMillis();
        if (ThreadLocalRandom.current().nextInt(100) < 55) {
            actor.heldDrink = DRINKS.get(ThreadLocalRandom.current().nextInt(DRINKS.size()));
            actor.sipsRemaining = 2 + ThreadLocalRandom.current().nextInt(3);
            equipDrinkInHand(actor);
        }

        if (scatterSeat != null) {
            scatterSeat.claimedByActorId = actor.actorId;
            actor.targetSeat = scatterSeat;
            mountSeat(actor, scatterSeat, now);
            actor.stateEndsAtMs = now + 10_000L + ThreadLocalRandom.current().nextInt(26_000);
        } else if (startDancingImmediately) {
            actor.state = AiState.DANCING_FLOOR;
            actor.stateEndsAtMs = now + 12_000L + ThreadLocalRandom.current().nextInt(22_000);
            actor.nextBubbleAtMs = now + 4500L + ThreadLocalRandom.current().nextInt(7000);
        } else if (area == VenueArea.CLUB && chosen.personality == Personality.DAY_WEIRDO && day) {
            transitionToDance(actor, false, now);
        } else {
            chooseNextActivity(actor, w, day, isNightPeak(w), now);
        }
        return true;
    }

    private String pickFreshActorLine(VenueActor actor, List<String> pool) {
        return pickFreshFromDeque(actor.recentLines, pool);
    }

    private static String pickFreshFromDeque(Deque<String> recent, List<String> pool) {
        if (pool.isEmpty()) return "";
        if (pool.size() == 1) return pool.get(0);
        List<String> fresh = new ArrayList<>(pool.size());
        for (String s : pool) {
            if (!recent.contains(s)) fresh.add(s);
        }
        String picked = !fresh.isEmpty()
                ? fresh.get(ThreadLocalRandom.current().nextInt(fresh.size()))
                : pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        recent.addLast(picked);
        int maxHist = Math.min(10, Math.max(4, pool.size() / 2));
        while (recent.size() > maxHist) recent.pollFirst();
        return picked;
    }

    private void evaluateActorState(VenueActor actor, World w, boolean day, boolean night, long now) {
        Location cur = actor.npc.getEntity().getLocation();
        switch (actor.state) {
            case LEAVING_CLUB -> {
                if (actor.moveTarget != null && cur.distanceSquared(actor.moveTarget) <= 3.5 || now >= actor.stateEndsAtMs) {
                    cleanupActor(actor);
                }
            }
            case WALKING_TO_BAR -> {
                boolean nearBar = actor.moveTarget != null && cur.getWorld().equals(actor.moveTarget.getWorld())
                        && cur.distanceSquared(actor.moveTarget) <= 3.2 && actor.pathQueue.isEmpty();
                boolean closeTimeout = now >= actor.stateEndsAtMs && actor.moveTarget != null
                        && cur.getWorld().equals(actor.moveTarget.getWorld()) && cur.distanceSquared(actor.moveTarget) <= 3.8 * 3.8;
                if (nearBar || closeTimeout) {
                    try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
                    actor.pathQueue.clear();
                    actor.activeNavTarget = null;
                    actor.finalDestination = null;
                    recordNodeAndEdgeSuccess(actor, cur);
                    actor.state = AiState.ORDERING_DRINK;
                    actor.stateEndsAtMs = now + 4600L;

                    NPC barmanNpc = (butlerService != null && butlerService.getStaffService() != null)
                            ? butlerService.getStaffService().findNearestBarmanNpc(cur, 11.0)
                            : null;
                    Location lookBar = barmanNpc != null && barmanNpc.isSpawned() && barmanNpc.getEntity() != null
                            ? barmanNpc.getEntity().getLocation().clone().add(0, 1.45, 0)
                            : new Location(w, actor.venue == VenueArea.CASINO ? (casinoBarMinX + casinoBarMaxX) * 0.5 : (barX - 2.0), barY + 1.2, cur.getZ());
                    NpcNavHelper.lookAt(actor.npc, lookBar);
                    swingNpcArm(actor.npc);

                    boolean orderingNew = actor.heldDrink == null || ThreadLocalRandom.current().nextInt(100) < 75;
                    if (orderingNew) {
                        ClubDrink order = DRINKS.get(ThreadLocalRandom.current().nextInt(DRINKS.size()));
                        actor.heldDrink = order;
                        actor.sipsRemaining = 4 + ThreadLocalRandom.current().nextInt(3);
                        String line = pickFreshActorLine(actor, BAR_ORDER_LINES).replace("{drink}", order.name);
                        showBubble(actor.npc.getEntity(), line, 2800L);
                    } else {
                        String chatLine = pickFreshActorLine(actor, BAR_CHAT_LINES)
                                .replace("{drink}", actor.heldDrink != null ? actor.heldDrink.name : "Velvet Martini");
                        showBubble(actor.npc.getEntity(), chatLine, 2600L);
                    }
                    if (barmanNpc != null && butlerService != null && butlerService.getStaffService() != null) {
                        String dName = actor.heldDrink != null ? actor.heldDrink.name : "Velvet Martini";
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (actor.npc != null && actor.npc.isSpawned() && actor.npc.getEntity() != null) {
                                butlerService.getStaffService().reactBarmanToAiPatron(barmanNpc, actor.npc.getEntity(), dName, orderingNew);
                            }
                        }, 18L);
                    }
                } else if (now >= actor.stateEndsAtMs || actor.stallStrikes >= 4) {
                    learningBrain.recordHazard(cur, HazardType.STUCK_GEOMETRY, 1.5);
                    recordEdgeFailure(actor);
                    chooseNextActivity(actor, w, day, night, now);
                }
            }
            case ORDERING_DRINK -> {
                if (now >= actor.stateEndsAtMs) {
                    equipDrinkInHand(actor);
                    w.playSound(cur, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.45f, 1.45f);
                    SeatKind pref1 = actor.venue == VenueArea.CASINO ? SeatKind.CASINO_BAR : SeatKind.CLUB_BAR;
                    SeatKind pref2 = actor.venue == VenueArea.CASINO ? SeatKind.CASINO_ARCADE : SeatKind.CLUB_SOFA;
                    VenueSeat freeSeat = findOpenSeatForArea(actor.venue, pref1, false);
                    if (freeSeat == null) freeSeat = findOpenSeatForArea(actor.venue, pref2, true);
                    if (freeSeat != null && ThreadLocalRandom.current().nextInt(100) < (day ? 85 : 68)) {
                        transitionToSeat(actor, freeSeat, now);
                    } else {
                        transitionToDance(actor, night && !actor.weirdo, now);
                    }
                }
            }
            case WALKING_TO_SEAT -> {
                if (actor.targetSeat == null) {
                    chooseNextActivity(actor, w, day, night, now);
                    return;
                }
                if (isSeatOccupiedByPlayer(actor.targetSeat)) {
                    actor.targetSeat.claimedByActorId = null;
                    actor.targetSeat = null;
                    chooseNextActivity(actor, w, day, night, now);
                    return;
                }
                Location app = actor.targetSeat.approachLoc;
                if (cur.getWorld().equals(app.getWorld()) && cur.distanceSquared(app) <= 2.9 && actor.pathQueue.isEmpty()) {
                    recordNodeAndEdgeSuccess(actor, cur);
                    learningBrain.recordPoiOutcome(actor.targetSeat.id, true);
                    mountSeat(actor, actor.targetSeat, now);
                } else if (now >= actor.stateEndsAtMs || actor.stallStrikes >= 4) {
                    learningBrain.recordPoiOutcome(actor.targetSeat.id, false);
                    learningBrain.recordHazard(cur, HazardType.STUCK_GEOMETRY, 1.6);
                    recordEdgeFailure(actor);
                    actor.targetSeat.claimedByActorId = null;
                    actor.targetSeat = null;
                    chooseNextActivity(actor, w, day, night, now);
                }
            }
            case SITTING_BAR, SITTING_SOFA, SITTING_ARCADE -> {
                if (now >= actor.stateEndsAtMs || actor.activeSeatStand == null || !actor.activeSeatStand.isValid()) {
                    unseatActorCleanly(actor);
                    chooseNextActivity(actor, w, day, night, now);
                    return;
                }
                if (now >= actor.nextBubbleAtMs) {
                    actor.nextBubbleAtMs = now + 6000L + ThreadLocalRandom.current().nextInt(6000);
                    if (actor.state == AiState.SITTING_ARCADE) {
                        swingNpcArm(actor.npc);
                        w.playSound(cur, Sound.UI_BUTTON_CLICK, 0.22f, 1.35f);
                        if (ThreadLocalRandom.current().nextInt(100) < 60) {
                            showBubble(actor.npc.getEntity(), pickFreshActorLine(actor, ARCADE_PLAY_LINES), 2600L);
                        }
                    } else if (actor.heldDrink != null && actor.sipsRemaining > 0 && ThreadLocalRandom.current().nextInt(100) < 50) {
                        swingNpcArm(actor.npc);
                        w.playSound(cur, Sound.ENTITY_GENERIC_DRINK, 0.35f, 1.15f);
                        actor.sipsRemaining--;
                        if (actor.sipsRemaining <= 0) {
                            actor.heldDrink = null;
                            clearMainHand(actor);
                        }
                    } else {
                        VenueActor neighbor = findSeatedChatNeighbor(actor, cur);
                        if (neighbor != null && neighbor.npc != null && neighbor.npc.isSpawned()) {
                            NpcNavHelper.lookAt(actor.npc, neighbor.npc.getEntity().getLocation().clone().add(0, 1.4, 0));
                            List<String> pool = (actor.state == AiState.SITTING_BAR)
                                    ? BAR_CHAT_LINES
                                    : (actor.venue == VenueArea.CASINO ? CASINO_SOFA_LINES : SOFA_CHAT_LINES);
                            String line = pickFreshActorLine(actor, pool)
                                    .replace("{drink}", actor.heldDrink != null ? actor.heldDrink.name : "Velvet Martini");
                            showBubble(actor.npc.getEntity(), line, 2700L);
                            neighbor.nextBubbleAtMs = now + 2600L; // Reply naturally!
                        }
                    }
                }
            }
            case WALKING_TO_DANCE -> {
                if (actor.moveTarget != null && cur.getWorld().equals(actor.moveTarget.getWorld())
                        && cur.distanceSquared(actor.moveTarget) <= 2.4 && actor.pathQueue.isEmpty()) {
                    try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
                    actor.activeNavTarget = null;
                    actor.finalDestination = null;
                    recordNodeAndEdgeSuccess(actor, cur);
                    actor.state = pickStageCrowdSpot(actor.moveTarget) ? AiState.DANCING_STAGE_CROWD : AiState.DANCING_FLOOR;
                    actor.stateEndsAtMs = now + (actor.weirdo && day ? 60_000L : 20_000L + ThreadLocalRandom.current().nextInt(20_000));
                    if (actor.venue == VenueArea.CASINO) {
                        actor.nextBubbleAtMs = now + 3500L + ThreadLocalRandom.current().nextInt(5000);
                    }
                } else if (now >= actor.stateEndsAtMs) {
                    try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
                    actor.pathQueue.clear();
                    actor.activeNavTarget = null;
                    actor.finalDestination = null;
                    learningBrain.recordHazard(cur, HazardType.STUCK_GEOMETRY, 1.3);
                    recordEdgeFailure(actor);
                    actor.state = AiState.DANCING_FLOOR;
                    actor.stateEndsAtMs = now + 12_000L;
                }
            }
            case DANCING_FLOOR, DANCING_STAGE_CROWD -> {
                if (now >= actor.stateEndsAtMs) {
                    if (actor.venue == VenueArea.CLUB && actor.weirdo && day) {
                        actor.stateEndsAtMs = now + 45_000L;
                    } else {
                        chooseNextActivity(actor, w, day, night, now);
                    }
                    return;
                }
                if (actor.venue == VenueArea.CASINO && now >= actor.nextBubbleAtMs) {
                    actor.nextBubbleAtMs = now + 9500L + ThreadLocalRandom.current().nextInt(8500);
                    if (ThreadLocalRandom.current().nextInt(100) < 55) {
                        showBubble(actor.npc.getEntity(), pickFreshActorLine(actor, CASINO_FLOOR_BROWSE_LINES), 2700L);
                    }
                } else if (actor.venue == VenueArea.CLUB && actor.weirdo && day && now >= actor.nextBubbleAtMs) {
                    actor.nextBubbleAtMs = now + 11_000L + ThreadLocalRandom.current().nextInt(9000);
                    showBubble(actor.npc.getEntity(), pickFreshActorLine(actor, WEIRDO_DAY_LINES), 3000L);
                }
            }
            case WALKING_TO_MINGLE -> {
                VenueActor partner = actor.minglePartnerActorId != null ? activeActors.get(actor.minglePartnerActorId) : null;
                if (partner == null || partner.npc == null || !partner.npc.isSpawned() || now >= actor.stateEndsAtMs) {
                    chooseNextActivity(actor, w, day, night, now);
                    return;
                }
                Location pLoc = partner.npc.getEntity().getLocation();
                if (cur.distanceSquared(pLoc) <= 4.0) {
                    try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
                    try { partner.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
                    actor.state = AiState.MINGLING_TALK;
                    partner.state = AiState.MINGLING_TALK;
                    long end = now + 10_000L;
                    actor.stateEndsAtMs = end;
                    partner.stateEndsAtMs = end;
                    NpcNavHelper.lookAt(actor.npc, pLoc.clone().add(0, 1.5, 0));
                    NpcNavHelper.lookAt(partner.npc, cur.clone().add(0, 1.5, 0));
                    showBubble(actor.npc.getEntity(), pickFreshActorLine(actor, MINGLE_OPENERS), 2800L);
                    partner.nextBubbleAtMs = now + 2900L;
                }
            }
            case MINGLING_TALK -> {
                if (now >= actor.stateEndsAtMs) {
                    actor.minglePartnerActorId = null;
                    chooseNextActivity(actor, w, day, night, now);
                    return;
                }
                VenueActor partner = actor.minglePartnerActorId != null ? activeActors.get(actor.minglePartnerActorId) : null;
                if (partner != null && partner.npc != null && partner.npc.isSpawned()) {
                    NpcNavHelper.lookAt(actor.npc, partner.npc.getEntity().getLocation().clone().add(0, 1.5, 0));
                }
                if (now >= actor.nextBubbleAtMs) {
                    actor.nextBubbleAtMs = now + 6000L;
                    swingNpcArm(actor.npc);
                    showBubble(actor.npc.getEntity(), pickFreshActorLine(actor, MINGLE_REPLIES), 2600L);
                }
            }
        }
    }

    private void chooseNextActivity(VenueActor actor, World w, boolean day, boolean night, long now) {
        unseatActorCleanly(actor);

        if (actor.venue == VenueArea.CASINO) {
            chooseCasinoActivity(actor, w, day, night, now);
            return;
        }

        if (!actor.isStoryline && day && actor.weirdo) {
            transitionToDance(actor, false, now);
            return;
        }

        // Time-based weights (Nightclub):
        // Day -> Bar & Sofas dominate (~85% bar/sofa/drink, tiny chance to chat)
        // Night -> Dance Floor + Behind DJ Stage (~52%), Bar Drink/Stool (~20%), Sofa (~16%), Mingle (~12%)
        int roll = ThreadLocalRandom.current().nextInt(100);
        if (day) {
            if (actor.heldDrink == null || roll < 35) {
                transitionToBarOrder(actor, w, now);
                return;
            }
            VenueSeat barOrSofa = findOpenSeatForArea(VenueArea.CLUB, roll < 75 ? SeatKind.CLUB_BAR : SeatKind.CLUB_SOFA, true);
            if (barOrSofa != null) {
                transitionToSeat(actor, barOrSofa, now);
                return;
            }
            transitionToBarOrder(actor, w, now);
            return;
        }

        if (night) {
            if (roll < 52) {
                transitionToDance(actor, roll < 32, now);
                return;
            }
            if (roll < 72 || actor.heldDrink == null) {
                if (actor.heldDrink == null) {
                    transitionToBarOrder(actor, w, now);
                    return;
                }
                VenueSeat barChair = findOpenSeatForArea(VenueArea.CLUB, SeatKind.CLUB_BAR, false);
                if (barChair != null) {
                    transitionToSeat(actor, barChair, now);
                    return;
                }
            }
            if (roll < 88) {
                VenueSeat sofaSeat = findOpenSeatForArea(VenueArea.CLUB, SeatKind.CLUB_SOFA, true);
                if (sofaSeat != null) {
                    transitionToSeat(actor, sofaSeat, now);
                    return;
                }
            }
            if (tryStartMingle(actor, now)) return;
            transitionToDance(actor, true, now);
            return;
        }

        // Dusk / transition hours
        if (actor.heldDrink == null && roll < 50) {
            transitionToBarOrder(actor, w, now);
        } else if (roll < 72) {
            SeatKind k = ThreadLocalRandom.current().nextBoolean() ? SeatKind.CLUB_BAR : SeatKind.CLUB_SOFA;
            VenueSeat anySeat = findOpenSeatForArea(VenueArea.CLUB, k, true);
            if (anySeat != null) transitionToSeat(actor, anySeat, now);
            else transitionToDance(actor, false, now);
        } else {
            transitionToDance(actor, true, now);
        }
    }

    private int countActiveArcadePatrons() {
        int c = 0;
        for (VenueActor a : activeActors.values()) {
            if (a.venue != VenueArea.CASINO || a.npc == null || !a.npc.isSpawned()) continue;
            if (a.state == AiState.SITTING_ARCADE
                    || (a.state == AiState.WALKING_TO_SEAT && a.targetSeat != null && a.targetSeat.kind == SeatKind.CASINO_ARCADE)) {
                c++;
            }
        }
        return c;
    }

    private void chooseCasinoActivity(VenueActor actor, World w, boolean day, boolean night, long now) {
        // Keep the Arcades lively with at least 2 NPCs actively playing whenever open cabinets exist!
        if (countActiveArcadePatrons() < 2) {
            VenueSeat arcadeSeat = findOpenSeatForArea(VenueArea.CASINO, SeatKind.CASINO_ARCADE, false);
            if (arcadeSeat != null) {
                transitionToSeat(actor, arcadeSeat, now);
                return;
            }
        }

        int roll = ThreadLocalRandom.current().nextInt(100);
        if (actor.heldDrink == null && roll < (day ? 40 : 26)) {
            transitionToBarOrder(actor, w, now);
            return;
        }
        if (roll < (day ? 68 : 54)) {
            // Sit at Bar stools (88..96, 195..203), Arcades scifi_chair_3 (105..118, 215..234), or Red Sofas (118, 210)
            int seatPick = ThreadLocalRandom.current().nextInt(100);
            SeatKind pref = seatPick < 38 ? SeatKind.CASINO_ARCADE : (seatPick < 70 ? SeatKind.CASINO_BAR : SeatKind.CASINO_SOFA);
            VenueSeat seat = findOpenSeatForArea(VenueArea.CASINO, pref, true);
            if (seat != null) {
                transitionToSeat(actor, seat, now);
                return;
            }
        }
        if (roll < 84) {
            transitionToDance(actor, false, now); // Roams main casino floor (83..111, 176..192)
            return;
        }
        if (tryStartMingle(actor, now)) return;
        transitionToBarOrder(actor, w, now);
    }

    private void transitionToBarOrder(VenueActor actor, World w, long now) {
        Location barSearchCenter = actor.venue == VenueArea.CASINO
                ? new Location(w, (casinoBarMinX + casinoBarMaxX) * 0.5, casinoY, (casinoBarMinZ + casinoBarMaxZ) * 0.5)
                : new Location(w, barX + 0.5, barY, (barMinZ + barMaxZ) * 0.5);

        NPC barmanNpc = (butlerService != null && butlerService.getStaffService() != null)
                ? butlerService.getStaffService().findNearestBarmanNpc(barSearchCenter, 14.0)
                : null;
        Location bLoc = (barmanNpc != null && barmanNpc.isSpawned() && barmanNpc.getEntity() != null)
                ? barmanNpc.getEntity().getLocation() : null;

        Location dest = findCustomerSideBarSpot(w, actor.venue, bLoc);
        if (dest == null) {
            if (actor.venue == VenueArea.CASINO) {
                double wy = NpcNavHelper.findWalkableY(w, casinoBarMaxX + 2, casinoY, (casinoBarMinZ + casinoBarMaxZ) / 2, 2);
                dest = new Location(w, casinoBarMaxX + 2.5, wy, (casinoBarMinZ + casinoBarMaxZ) * 0.5);
            } else {
                double z = barMinZ + ThreadLocalRandom.current().nextDouble(Math.max(1.0, (barMaxZ - barMinZ) + 0.5));
                double y = NpcNavHelper.findWalkableY(w, barX, barY, (int) Math.floor(z), 2);
                dest = new Location(w, barX + 0.5, y, z);
            }
        }
        actor.state = AiState.WALKING_TO_BAR;
        actor.moveTarget = dest;
        actor.stateEndsAtMs = now + 18_000L;
        startMove(actor, dest, 1.05f);
    }

    private @Nullable Location findCustomerSideBarSpot(World w, VenueArea venue, @Nullable Location barmanLoc) {
        SeatKind barKind = (venue == VenueArea.CASINO) ? SeatKind.CASINO_BAR : SeatKind.CLUB_BAR;
        List<Location> uncrowded = new ArrayList<>();
        List<Location> fallback = new ArrayList<>();

        for (VenueSeat seat : seats.values()) {
            if (seat.kind != barKind || seat.approachLoc == null || seat.approachLoc.getWorld() == null) continue;
            Location spot = seat.approachLoc.clone();
            if (barmanLoc != null && horizontalDistSq(spot, barmanLoc) < 2.2 * 2.2) continue;
            if (venue == VenueArea.CASINO && !isInsideCasinoIndoor(spot)) continue;
            if (!isPointCrowdedAtBar(spot)) {
                uncrowded.add(spot);
            } else {
                fallback.add(spot);
            }
        }
        if (venue == VenueArea.CLUB && uncrowded.isEmpty()) {
            for (int z = barMinZ; z <= barMaxZ; z++) {
                double y = NpcNavHelper.findWalkableY(w, barX, barY, z, 2);
                Location p = new Location(w, barX + 0.5, y, z + 0.5);
                if (barmanLoc != null && horizontalDistSq(p, barmanLoc) < 2.2 * 2.2) continue;
                if (!isPointCrowdedAtBar(p)) uncrowded.add(p);
                else fallback.add(p);
            }
        }
        if (!uncrowded.isEmpty()) return uncrowded.get(ThreadLocalRandom.current().nextInt(uncrowded.size()));
        if (!fallback.isEmpty()) return fallback.get(ThreadLocalRandom.current().nextInt(fallback.size()));
        return null;
    }

    private boolean isPointCrowdedAtBar(Location loc) {
        for (VenueActor other : activeActors.values()) {
            if (other.state != AiState.WALKING_TO_BAR && other.state != AiState.ORDERING_DRINK) continue;
            if (other.moveTarget != null && other.moveTarget.getWorld() != null && other.moveTarget.getWorld().equals(loc.getWorld())) {
                if (horizontalDistSq(other.moveTarget, loc) < 1.3 * 1.3) return true;
            }
        }
        return false;
    }

    private static double horizontalDistSq(Location a, Location b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    private void transitionToSeat(VenueActor actor, VenueSeat seat, long now) {
        unseatActorCleanly(actor);
        seat.claimedByActorId = actor.actorId;
        actor.targetSeat = seat;
        actor.state = AiState.WALKING_TO_SEAT;
        actor.moveTarget = seat.approachLoc.clone();
        actor.stateEndsAtMs = now + 20_000L;
        startMove(actor, seat.approachLoc, 1.05f);
    }

    private void mountSeat(VenueActor actor, VenueSeat seat, long now) {
        try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
        if (isSeatOccupiedByPlayer(seat)) {
            if (seat.claimedByActorId != null && seat.claimedByActorId.equals(actor.actorId)) {
                seat.claimedByActorId = null;
            }
            actor.targetSeat = null;
            if (ThreadLocalRandom.current().nextInt(100) < 35 && actor.npc.isSpawned() && actor.npc.getEntity() != null) {
                showBubble(actor.npc.getEntity(), "&#FBCFE8Oh, looks like you took this spot — I'll grab another!", 2300L);
            }
            actor.state = AiState.DANCING_FLOOR;
            actor.stateEndsAtMs = now + 1200L;
            return;
        }
        Location sLoc = seat.sitLoc.clone();
        World w = sLoc.getWorld();
        if (w == null) return;

        removeSeatStand(actor);
        ArmorStand stand = w.spawn(sLoc, ArmorStand.class, as -> {
            as.setVisible(false);
            as.setMarker(true);
            as.setGravity(false);
            as.setSmall(true);
            as.setBasePlate(false);
            as.setPersistent(false);
            as.addScoreboardTag(TAG_CLUB_SEAT);
        });
        actor.activeSeatStand = stand;
        Entity npcEnt = actor.npc.getEntity();
        npcEnt.teleport(sLoc, PlayerTeleportEvent.TeleportCause.PLUGIN);
        stand.addPassenger(npcEnt);
        npcEnt.setRotation(sLoc.getYaw(), 0.0f);

        actor.state = switch (seat.kind) {
            case CLUB_BAR, CASINO_BAR -> AiState.SITTING_BAR;
            case CASINO_ARCADE -> AiState.SITTING_ARCADE;
            case CLUB_SOFA, CASINO_SOFA -> AiState.SITTING_SOFA;
        };
        actor.stateEndsAtMs = now + (seat.kind == SeatKind.CASINO_ARCADE ? 28_000L : 22_000L)
                + ThreadLocalRandom.current().nextInt(seat.kind == SeatKind.CASINO_ARCADE ? 20_000 : 18_000);
        actor.nextBubbleAtMs = now + 3500L + ThreadLocalRandom.current().nextInt(4500);
    }

    private void unseatActorCleanly(VenueActor actor) {
        if (actor.targetSeat != null) {
            if (actor.actorId.equals(actor.targetSeat.claimedByActorId)) {
                actor.targetSeat.claimedByActorId = null;
            }
        }
        Location exitLoc = actor.targetSeat != null ? actor.targetSeat.approachLoc : null;
        actor.targetSeat = null;

        if (actor.activeSeatStand != null) {
            try { actor.activeSeatStand.eject(); } catch (Throwable ignored) {}
            removeSeatStand(actor);
            if (exitLoc != null && actor.npc != null && actor.npc.isSpawned()) {
                actor.npc.teleport(exitLoc, PlayerTeleportEvent.TeleportCause.PLUGIN);
            }
        }
    }

    private void removeSeatStand(VenueActor actor) {
        if (actor.activeSeatStand != null) {
            try { actor.activeSeatStand.eject(); } catch (Throwable ignored) {}
            if (actor.activeSeatStand.isValid()) {
                try { actor.activeSeatStand.remove(); } catch (Throwable ignored) {}
            }
            actor.activeSeatStand = null;
        }
    }

    private void transitionToDance(VenueActor actor, boolean preferDjCrowd, long now) {
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        Location spot = null;

        if (actor.venue == VenueArea.CASINO) {
            for (int attempt = 0; attempt < 10; attempt++) {
                int rx = ThreadLocalRandom.current().nextInt(casinoMinX, casinoMaxX + 1);
                int rz = ThreadLocalRandom.current().nextInt(casinoMinZ, casinoMaxZ + 1);
                double ry = NpcNavHelper.findWalkableY(w, rx, casinoY + 1, rz, 2);
                Location cand = new Location(w, rx + 0.5, ry, rz + 0.5);
                if (isInsideCasinoIndoor(cand) && hasCeilingOverhead(w, rx, (int) Math.floor(ry), rz)) {
                    spot = cand;
                    break;
                }
            }
            if (spot == null) {
                double ry = NpcNavHelper.findWalkableY(w, (casinoMinX + casinoMaxX) / 2, casinoY + 1, (casinoMinZ + casinoMaxZ) / 2, 2);
                spot = new Location(w, (casinoMinX + casinoMaxX) * 0.5 + 0.5, ry, (casinoMinZ + casinoMaxZ) * 0.5 + 0.5);
            }
        } else {
            List<Location> decks = danceFloorService.getMusicDeckLocations();
            if (preferDjCrowd && !decks.isEmpty()) {
                Location deck = decks.get(ThreadLocalRandom.current().nextInt(decks.size()));
                // Stand around/behind the DJ booth facing the dance floor!
                double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2.0);
                double r = 1.4 + ThreadLocalRandom.current().nextDouble(1.8);
                double px = deck.getX() + Math.cos(angle) * r;
                double pz = deck.getZ() + Math.sin(angle) * r;
                double py = NpcNavHelper.findWalkableY(w, (int) Math.floor(px), deck.getBlockY(), (int) Math.floor(pz), 2);
                spot = new Location(w, px, py, pz);
            }

            if (spot == null) {
                int x = ThreadLocalRandom.current().nextInt(danceFloorService.getMinX(), danceFloorService.getMaxX() + 1);
                int z = ThreadLocalRandom.current().nextInt(danceFloorService.getMinZ(), danceFloorService.getMaxZ() + 1);
                double py = NpcNavHelper.findWalkableY(w, x, danceFloorService.getFloorY() + 1, z, 2);
                spot = new Location(w, x + 0.5, py, z + 0.5);
            }
        }

        actor.state = AiState.WALKING_TO_DANCE;
        actor.moveTarget = spot;
        actor.stateEndsAtMs = now + 20_000L;
        startMove(actor, spot, 1.12f);
    }

    private boolean pickStageCrowdSpot(@Nullable Location spot) {
        if (spot == null) return false;
        for (Location deck : danceFloorService.getMusicDeckLocations()) {
            if (deck.getWorld().equals(spot.getWorld()) && deck.distanceSquared(spot) <= 14.0) return true;
        }
        return false;
    }

    private boolean tryStartMingle(VenueActor actor, long now) {
        for (VenueActor other : activeActors.values()) {
            if (other == actor || other.venue != actor.venue || other.npc == null || !other.npc.isSpawned()) continue;
            if (other.state == AiState.DANCING_FLOOR || other.state == AiState.DANCING_STAGE_CROWD) {
                if (other.weirdo && isDaylight(Bukkit.getWorld(worldName))) continue;
                actor.minglePartnerActorId = other.actorId;
                other.minglePartnerActorId = actor.actorId;
                actor.state = AiState.WALKING_TO_MINGLE;
                Location target = other.npc.getEntity().getLocation().clone();
                actor.moveTarget = target;
                actor.stateEndsAtMs = now + 14_000L;
                startMove(actor, target, 1.05f);
                return true;
            }
        }
        return false;
    }

    private void transitionToLeaving(VenueActor actor) {
        unseatActorCleanly(actor);
        Location dest = actor.venue == VenueArea.CASINO
                ? (casinoEntryPoint != null ? casinoEntryPoint.clone() : actor.npc.getEntity().getLocation())
                : (entryPoint != null ? entryPoint.clone() : danceFloorService.getFloorCenterLocation());
        actor.state = AiState.LEAVING_CLUB;
        actor.moveTarget = dest;
        actor.stateEndsAtMs = System.currentTimeMillis() + 14_000L;
        if (dest != null) startMove(actor, dest, 1.15f);
    }

    private void startMove(VenueActor actor, Location dest, float speed) {
        actor.lastProgressCheckMs = System.currentTimeMillis();
        actor.moveSpeed = speed;
        actor.stallStrikes = 0;
        actor.pathQueue.clear();
        actor.activeNavTarget = null;
        actor.finalDestination = dest != null ? dest.clone() : null;
        Location cur = actor.npc != null && actor.npc.isSpawned() && actor.npc.getEntity() != null
                ? actor.npc.getEntity().getLocation().clone() : null;
        actor.lastProgressLoc = cur;
        if (cur != null && dest != null && cur.getWorld() != null && cur.getWorld().equals(dest.getWorld())) {
            List<Location> route = learningBrain.computeSafestPath(cur, dest);
            if (!route.isEmpty()) {
                actor.moveTarget = route.get(0);
                for (int i = 1; i < route.size(); i++) {
                    actor.pathQueue.addLast(route.get(i));
                }
            } else {
                actor.moveTarget = dest.clone();
            }
        } else {
            actor.moveTarget = dest != null ? dest.clone() : null;
        }
        if (actor.npc != null && actor.npc.isSpawned() && actor.moveTarget != null) {
            actor.activeNavTarget = actor.moveTarget.clone();
            NpcNavHelper.navigateSegmented(actor.npc, actor.moveTarget, speed);
        }
    }

    private void recordNodeAndEdgeSuccess(VenueActor actor, Location loc) {
        String newNodeId = learningBrain.recordSafeTraversal(loc);
        if (newNodeId != null) {
            if (actor.lastNodeId != null && !actor.lastNodeId.equals(newNodeId)) {
                learningBrain.recordEdgeTransition(actor.lastNodeId, newNodeId, true);
            }
            actor.lastNodeId = newNodeId;
        }
        if (NpcLearningBrain.isCleanOpenSpot(loc)) {
            actor.lastSafeLoc = loc.clone();
        }
    }

    private void recordEdgeFailure(VenueActor actor) {
        if (actor.lastNodeId != null && actor.moveTarget != null) {
            String tgtId = learningBrain.nearestSafeNodeId(actor.moveTarget, 6.0);
            if (tgtId != null) {
                learningBrain.recordEdgeTransition(actor.lastNodeId, tgtId, false);
            }
        }
    }

    private void stepOutOfGeometryOrRecall(VenueActor actor, Entity ent, Location cur) {
        World w = cur.getWorld();
        if (w == null) return;
        int[][] offsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        for (int[] off : offsets) {
            Location cand = new Location(w, cur.getBlockX() + off[0] + 0.5, cur.getY(), cur.getBlockZ() + off[1] + 0.5);
            cand.setY(NpcNavHelper.findWalkableY(w, cand.getBlockX(), cur.getBlockY(), cand.getBlockZ(), 2));
            if ((actor.venue != VenueArea.CASINO || isInsideCasinoIndoor(cand))
                    && NpcLearningBrain.isCleanOpenSpot(cand) && !NpcLearningBrain.isTrappedInGeometry(cand)) {
                ent.setVelocity(cand.toVector().subtract(cur.toVector()).setY(0.08).normalize().multiply(0.30));
                return;
            }
        }
        if (actor.lastSafeLoc != null && w.equals(actor.lastSafeLoc.getWorld())
                && NpcLearningBrain.isCleanOpenSpot(actor.lastSafeLoc) && !NpcLearningBrain.isTrappedInGeometry(actor.lastSafeLoc)) {
            try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
            actor.npc.teleport(actor.lastSafeLoc, PlayerTeleportEvent.TeleportCause.PLUGIN);
            actor.activeNavTarget = null;
        }
    }

    private void applyPatronAntiStackingSeparation(VenueActor actor, Entity ent) {
        Location cur = ent.getLocation();
        double pushX = 0.0;
        double pushZ = 0.0;
        double minSep = 0.86;
        double minSepSq = minSep * minSep;
        for (VenueActor other : activeActors.values()) {
            if (other == actor || other.npc == null || !other.npc.isSpawned() || other.npc.getEntity() == null) continue;
            if (other.state == AiState.SITTING_BAR || other.state == AiState.SITTING_SOFA || other.state == AiState.SITTING_ARCADE) continue;
            Entity oEnt = other.npc.getEntity();
            if (!oEnt.getWorld().equals(cur.getWorld())) continue;
            double dx = cur.getX() - oEnt.getX();
            double dz = cur.getZ() - oEnt.getZ();
            double dy = Math.abs(cur.getY() - oEnt.getY());
            double dSq = dx * dx + dz * dz;
            if (dy < 1.6 && dSq < minSepSq) {
                if (dSq < 0.0004) {
                    double angle = (actor.actorId.hashCode() & 0xFF) * (Math.PI * 2.0 / 256.0);
                    pushX += Math.cos(angle) * 0.12;
                    pushZ += Math.sin(angle) * 0.12;
                } else {
                    double d = Math.sqrt(dSq);
                    double str = (minSep - d) * 0.18;
                    pushX += (dx / d) * str;
                    pushZ += (dz / d) * str;
                }
            }
        }
        if (Math.abs(pushX) > 0.004 || Math.abs(pushZ) > 0.004) {
            Vector vel = ent.getVelocity();
            ent.setVelocity(new Vector(
                    Math.max(-0.20, Math.min(0.20, vel.getX() + pushX)),
                    vel.getY(),
                    Math.max(-0.20, Math.min(0.20, vel.getZ() + pushZ))));
        }
    }

    private boolean isSeatOccupiedByPlayer(@Nullable VenueSeat seat) {
        if (seat == null || seat.sitLoc == null || seat.sitLoc.getWorld() == null) return false;
        World w = seat.sitLoc.getWorld();
        for (Player p : w.getPlayers()) {
            if (!p.isOnline() || p.hasMetadata("NPC") || p.getGameMode() == GameMode.SPECTATOR) continue;
            Location pl = p.getLocation();
            double dx = pl.getX() - seat.sitLoc.getX();
            double dz = pl.getZ() - seat.sitLoc.getZ();
            if ((dx * dx + dz * dz) <= 0.92 * 0.92 && Math.abs(pl.getY() - seat.sitLoc.getY()) <= 1.6) {
                return true;
            }
        }
        return false;
    }

    private @Nullable VenueSeat findOpenSeatForArea(VenueArea area, SeatKind preferred, boolean allowFallback) {
        List<VenueSeat> primary = new ArrayList<>();
        List<VenueSeat> pairedSofa = new ArrayList<>();
        List<VenueSeat> secondary = new ArrayList<>();

        for (VenueSeat s : seats.values()) {
            if (s.kind.area != area) continue;
            if (s.claimedByActorId != null) continue;
            if (isSeatOccupiedByPlayer(s)) continue;
            if (s.kind == preferred) {
                if ((s.kind == SeatKind.CLUB_SOFA || s.kind == SeatKind.CASINO_SOFA)
                        && s.partnerSeatId != null && seats.get(s.partnerSeatId) != null
                        && seats.get(s.partnerSeatId).claimedByActorId != null) {
                    pairedSofa.add(s);
                } else {
                    primary.add(s);
                }
            } else if (allowFallback) {
                secondary.add(s);
            }
        }
        if (!pairedSofa.isEmpty() && ThreadLocalRandom.current().nextInt(100) < 70) {
            return pickWeightedSeat(pairedSofa);
        }
        if (!primary.isEmpty()) return pickWeightedSeat(primary);
        if (!secondary.isEmpty()) return pickWeightedSeat(secondary);
        return null;
    }

    private VenueSeat pickWeightedSeat(List<VenueSeat> pool) {
        if (pool.size() == 1) return pool.get(0);
        double total = 0.0;
        double[] weights = new double[pool.size()];
        for (int i = 0; i < pool.size(); i++) {
            VenueSeat s = pool.get(i);
            double w = s.approachLoc != null ? learningBrain.getPoiWeight(s.id, s.approachLoc) : 1.0;
            weights[i] = w;
            total += w;
        }
        if (total <= 0.0) return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        double r = ThreadLocalRandom.current().nextDouble(total);
        for (int i = 0; i < pool.size(); i++) {
            if ((r -= weights[i]) <= 0.0) return pool.get(i);
        }
        return pool.get(pool.size() - 1);
    }

    private @Nullable VenueActor findSeatedChatNeighbor(VenueActor self, Location selfLoc) {
        if (self.targetSeat != null && self.targetSeat.partnerSeatId != null) {
            VenueSeat partnerSeat = seats.get(self.targetSeat.partnerSeatId);
            if (partnerSeat != null && partnerSeat.claimedByActorId != null) {
                VenueActor partner = activeActors.get(partnerSeat.claimedByActorId);
                if (partner != null) return partner;
            }
        }
        VenueActor closest = null;
        double bestSq = 9.0; // within 3 blocks at bar/lounge
        for (VenueActor other : activeActors.values()) {
            if (other == self || other.npc == null || !other.npc.isSpawned()) continue;
            if (other.state != AiState.SITTING_BAR && other.state != AiState.SITTING_SOFA) continue;
            double dSq = other.npc.getEntity().getLocation().distanceSquared(selfLoc);
            if (dSq < bestSq) {
                bestSq = dSq;
                closest = other;
            }
        }
        return closest;
    }

    private void triggerBassDropCrowdReaction(long now) {
        for (VenueActor a : activeActors.values()) {
            if (a.npc == null || !a.npc.isSpawned() || a.npc.getEntity() == null) continue;
            if (a.state == AiState.DANCING_FLOOR || a.state == AiState.DANCING_STAGE_CROWD) {
                Entity ent = a.npc.getEntity();
                if (ent.isOnGround()) {
                    Vector v = ent.getVelocity();
                    ent.setVelocity(new Vector(v.getX(), Math.max(v.getY(), 0.36), v.getZ()));
                }
                swingNpcArm(a.npc);
                if (now >= a.nextBubbleAtMs && ThreadLocalRandom.current().nextInt(100) < 40) {
                    a.nextBubbleAtMs = now + 9000L;
                    showBubble(ent, pickFreshActorLine(a, DANCE_DROP_REACTIONS), 2200L);
                }
            }
        }
    }

    // =========================================================================
    // 10Hz Smooth Motion, Dancing & Bubble Ticker
    // =========================================================================

    private void tickFastMotion() {
        tickStep++;
        long now = System.currentTimeMillis();

        // Update & prune floating 3D speech bubbles cleanly
        synchronized (activeBubbles) {
            Iterator<ActiveBubble> it = activeBubbles.iterator();
            while (it.hasNext()) {
                ActiveBubble b = it.next();
                if (now >= b.expiresAtMs || b.bubble == null || !b.bubble.isAnyValid()
                        || b.followEntity == null || !b.followEntity.isValid()) {
                    if (b.bubble != null) b.bubble.removeAll();
                    it.remove();
                    continue;
                }
                Location head = b.followEntity.getLocation().clone().add(0, 2.86, 0);
                b.bubble.teleport(head);
            }
        }

        if (enabled) {
            tickBouncersAndProximity(now);
            tickClubDjMotion(now);
        }

        if (!enabled || activeActors.isEmpty()) return;

        List<Location> musicDecks = danceFloorService.getMusicDeckLocations();
        Location floorCenter = danceFloorService.getFloorCenterLocation();
        boolean overdrive = danceFloorService.isOverdriveActive();

        for (VenueActor actor : activeActors.values()) {
            if (actor.npc == null || !actor.npc.isSpawned() || actor.npc.getEntity() == null) continue;
            if (actor.isStoryline && now < actor.dialogueFreezeUntilMs) continue;

            Entity ent = actor.npc.getEntity();
            Location cur = ent.getLocation();

            // Periodic skin lock check every 8s on ambient clubbers so skins never drop
            if (!actor.isStoryline && actor.clientProfile != null
                    && actor.clientProfile.skinValue != null && !actor.clientProfile.skinValue.isBlank()
                    && now - actor.lastSkinCheckMs >= 8000L) {
                actor.lastSkinCheckMs = now;
                if (ent instanceof Player np) {
                    boolean hasTex = false;
                    try { hasTex = np.getPlayerProfile().hasTextures(); } catch (Throwable ignored) {}
                    if (!hasTex) {
                        SkinProcessor.hardenSpawnedCitizensSkin(
                                actor.npc, "club_" + actor.clientProfile.id,
                                actor.clientProfile.skinValue, actor.clientProfile.skinSignature, null);
                    }
                }
            }

            // Walking states: NpcLearningBrain multi-hop routing + geometry trap recovery + anti-stacking
            if (actor.state == AiState.WALKING_TO_BAR || actor.state == AiState.WALKING_TO_SEAT
                    || actor.state == AiState.WALKING_TO_DANCE || actor.state == AiState.WALKING_TO_MINGLE
                    || actor.state == AiState.LEAVING_CLUB) {
                if (NpcLearningBrain.isTrappedInGeometry(cur)) {
                    learningBrain.recordHazard(cur, HazardType.TREE_OR_CLIP, 2.2);
                    stepOutOfGeometryOrRecall(actor, ent, cur);
                    continue;
                }
                if (actor.moveTarget != null && cur.getWorld().equals(actor.moveTarget.getWorld())) {
                    double distSq = cur.distanceSquared(actor.moveTarget);
                    if (distSq <= 2.15 * 2.15 && !actor.pathQueue.isEmpty()) {
                        recordNodeAndEdgeSuccess(actor, cur);
                        actor.moveTarget = actor.pathQueue.pollFirst();
                        actor.activeNavTarget = null;
                        actor.stallStrikes = 0;
                    } else if (distSq > 2.2) {
                        boolean needNav = !actor.npc.getNavigator().isNavigating()
                                || actor.activeNavTarget == null
                                || !actor.activeNavTarget.getWorld().equals(actor.moveTarget.getWorld())
                                || actor.activeNavTarget.distanceSquared(actor.moveTarget) > 0.35;
                        if (needNav) {
                            actor.activeNavTarget = actor.moveTarget.clone();
                            NpcNavHelper.navigateSegmented(actor.npc, actor.moveTarget, actor.moveSpeed);
                        }
                        if (now - actor.lastProgressCheckMs >= 1300L) {
                            if (actor.lastProgressLoc != null && cur.getWorld().equals(actor.lastProgressLoc.getWorld())
                                    && cur.distanceSquared(actor.lastProgressLoc) < 0.14 * 0.14) {
                                actor.stallStrikes++;
                                learningBrain.recordHazard(cur, HazardType.STUCK_GEOMETRY, 1.5);
                                recordEdgeFailure(actor);
                                NpcNavHelper.stepBriskToward(actor.npc, actor.moveTarget, 0.45);
                                if (actor.stallStrikes >= 2 && actor.finalDestination != null
                                        && cur.getWorld().equals(actor.finalDestination.getWorld())) {
                                    List<Location> reroute = learningBrain.computeSafestPath(cur, actor.finalDestination);
                                    actor.pathQueue.clear();
                                    if (!reroute.isEmpty()) {
                                        actor.moveTarget = reroute.get(0);
                                        for (int i = 1; i < reroute.size(); i++) actor.pathQueue.addLast(reroute.get(i));
                                    }
                                    actor.activeNavTarget = null;
                                }
                            } else {
                                actor.stallStrikes = 0;
                                if (NpcLearningBrain.isCleanOpenSpot(cur)) {
                                    recordNodeAndEdgeSuccess(actor, cur);
                                }
                            }
                            actor.lastProgressCheckMs = now;
                            actor.lastProgressLoc = cur.clone();
                        }
                        applyPatronAntiStackingSeparation(actor, ent);
                    }
                }
                continue;
            }

            if (actor.state == AiState.MINGLING_TALK || actor.state == AiState.ORDERING_DRINK) {
                applyPatronAntiStackingSeparation(actor, ent);
            }

            // Dancing / Casino roaming motion
            if (actor.state == AiState.DANCING_FLOOR || actor.state == AiState.DANCING_STAGE_CROWD) {
                if (actor.venue == VenueArea.CASINO) {
                    if (now >= actor.nextAnimAtMs) {
                        actor.nextAnimAtMs = now + 1800L + ThreadLocalRandom.current().nextInt(2200);
                        float lookYaw = cur.getYaw() + (float) ((ThreadLocalRandom.current().nextDouble() - 0.5) * 65.0);
                        ent.setRotation(lookYaw, (float) ((ThreadLocalRandom.current().nextDouble() - 0.5) * 8.0));
                        if (ThreadLocalRandom.current().nextInt(100) < 35) swingNpcArm(actor.npc);
                    }
                    continue;
                }
                Location focus = !musicDecks.isEmpty() ? musicDecks.get(0) : floorCenter;
                float baseYaw = cur.getYaw();
                if (focus != null && focus.getWorld().equals(cur.getWorld())) {
                    Vector diff = focus.toVector().subtract(cur.toVector());
                    if (diff.lengthSquared() > 0.25) {
                        Location f = cur.clone().setDirection(diff);
                        baseYaw = f.getYaw();
                    }
                }
                double speed = overdrive ? 0.55 : 0.34;
                float sway = (float) (Math.sin((tickStep * speed) + actor.dancePhaseOffset) * 28.0);
                float pitchBob = (float) (Math.sin((tickStep * speed * 1.4) + actor.dancePhaseOffset) * 9.0);
                ent.setRotation(baseYaw + sway, pitchBob);

                if (now >= actor.nextAnimAtMs) {
                    actor.nextAnimAtMs = now + (overdrive ? 450L : 850L) + ThreadLocalRandom.current().nextInt(600);
                    swingNpcArm(actor.npc);
                    if (ent.isOnGround() && (overdrive || actor.weirdo) && ThreadLocalRandom.current().nextInt(100) < 35) {
                        Vector v = ent.getVelocity();
                        ent.setVelocity(new Vector(v.getX(), 0.27, v.getZ()));
                    }
                }
            }
        }
    }

    private void swingNpcArm(NPC npc) {
        if (npc == null || !npc.isSpawned()) return;
        if (npc.getEntity() instanceof Player p) {
            try { p.swingMainHand(); } catch (Throwable ignored) {}
        } else if (npc.getEntity() instanceof LivingEntity le) {
            try { le.swingMainHand(); } catch (Throwable ignored) {}
        }
    }

    private void equipDrinkInHand(VenueActor actor) {
        if (actor.heldDrink == null || actor.npc == null || !actor.npc.isSpawned()) return;
        if (actor.npc.getEntity() instanceof LivingEntity le && le.getEquipment() != null) {
            le.getEquipment().setItemInMainHand(actor.heldDrink.buildItem());
        }
    }

    private void clearMainHand(VenueActor actor) {
        if (actor.npc == null || !actor.npc.isSpawned()) return;
        if (actor.npc.getEntity() instanceof LivingEntity le && le.getEquipment() != null) {
            le.getEquipment().setItemInMainHand(null);
        }
    }

    private void tickClubDjMotion(long now) {
        if (activeClubDjNpc == null || !activeClubDjNpc.isSpawned() || activeClubDjNpc.getEntity() == null) return;
        Entity ent = activeClubDjNpc.getEntity();
        Location cur = ent.getLocation();
        World w = cur.getWorld();
        if (w == null) return;

        if (now - lastDjSkinCheckMs >= 8000L) {
            lastDjSkinCheckMs = now;
            if (ent instanceof Player np) {
                boolean hasTex = false;
                try { hasTex = np.getPlayerProfile().hasTextures(); } catch (Throwable ignored) {}
                if (!hasTex) {
                    SkinProcessor.hardenSpawnedCitizensSkin(activeClubDjNpc, "club_dj_vex", BOUNCER_SKIN_VALUE, BOUNCER_SKIN_SIG, null);
                }
            }
        }

        boolean overdrive = danceFloorService.isOverdriveActive();
        float baseYaw = djPoint != null ? djPoint.getYaw() : 180.0f;
        double spd = overdrive ? 0.62 : 0.38;
        float sway = (float) (Math.sin(tickStep * spd) * 20.0);
        float pitch = (float) (Math.sin(tickStep * spd * 1.35) * 11.0);
        ent.setRotation(baseYaw + sway, pitch);

        if (now >= nextDjAnimAtMs) {
            nextDjAnimAtMs = now + (overdrive ? 400L : 700L) + ThreadLocalRandom.current().nextInt(350);
            swingNpcArm(activeClubDjNpc);
            if (ent.isOnGround() && ThreadLocalRandom.current().nextInt(100) < (overdrive ? 65 : 42)) {
                Vector v = ent.getVelocity();
                ent.setVelocity(new Vector(v.getX(), overdrive ? 0.34 : 0.27, v.getZ()));
            }
            if ((tickStep % 5L) == 0L) {
                w.spawnParticle(Particle.NOTE, cur.clone().add(0, 2.35, 0), 2, 0.45, 0.25, 0.45, 0.02);
            }
        }

        if (now >= nextDjBubbleAtMs) {
            nextDjBubbleAtMs = now + 8500L + ThreadLocalRandom.current().nextInt(5500);
            if (!isAnyPlayerNear(w, cur, 32.0)) return;
            String hype = pickFreshFromDeque(djRecentLines, DJ_BOOTH_SHOUTOUTS);
            showBubble(ent, hype, 3000L);
            for (Player p : w.getPlayers()) {
                if (!p.isOnline() || p.hasMetadata("NPC") || p.getGameMode() == GameMode.SPECTATOR) continue;
                if (p.getLocation().distanceSquared(cur) > 18.0 * 18.0) continue;
                long lastChat = lastDjChatSentByPlayer.getOrDefault(p.getUniqueId(), 0L);
                if (now - lastChat >= 16_000L) {
                    lastDjChatSentByPlayer.put(p.getUniqueId(), now);
                    p.sendMessage(ColorUtil.toComponent("&7&l<&#C084FCD&#B271F9J &#A45EF6V&#964BF3e&#8838F0x&7&l> " + hype));
                }
            }
        }
    }

    private void showBubble(Entity entity, String rawMsg, long durationMs) {
        if (entity == null || !entity.isValid() || entity.getWorld() == null) return;
        Location at = entity.getLocation().clone().add(0, 2.86, 0);
        if (!isAnyPlayerNear(entity.getWorld(), at, 42.0)) return;
        dc.dcessentials.modules.npc.model.NpcFactionTheme theme = dc.dcessentials.modules.npc.model.NpcFactionTheme.CLUB;
        for (VenueActor a : activeActors.values()) {
            if (a.npc != null && a.npc.isSpawned() && entity.equals(a.npc.getEntity())) {
                theme = (a.venue == VenueArea.CASINO)
                        ? dc.dcessentials.modules.npc.model.NpcFactionTheme.CASINO
                        : dc.dcessentials.modules.npc.model.NpcFactionTheme.CLUB;
                break;
            }
        }
        var layered = dc.dcessentials.modules.npc.backend.SpeechBubbleRenderer.spawnWorldBubble(
                at, theme, rawMsg, TAG_CLUB_BUBBLE, null);
        if (layered == null) return;
        activeBubbles.add(new ActiveBubble(layered, entity, System.currentTimeMillis() + durationMs));
    }

    private void cleanupActor(VenueActor actor) {
        unseatActorCleanly(actor);
        activeActors.remove(actor.actorId);
        if (!actor.isStoryline && actor.npc != null) {
            try { actor.npc.destroy(); } catch (Throwable ignored) {}
        }
        actor.npc = null;
    }

    private void despawnAllAmbientClients() {
        for (VenueActor a : new ArrayList<>(activeActors.values())) {
            unseatActorCleanly(a);
            if (!a.isStoryline && a.npc != null) {
                try { a.npc.destroy(); } catch (Throwable ignored) {}
            }
        }
        activeActors.clear();
    }

    private void clearAllBubbles() {
        synchronized (activeBubbles) {
            for (ActiveBubble b : activeBubbles) {
                if (b.bubble != null) b.bubble.removeAll();
            }
            activeBubbles.clear();
        }
    }

    private void clearAllSeatsEntities() {
        for (VenueSeat s : seats.values()) {
            s.claimedByActorId = null;
        }
    }

    private void purgeResidualEntities() {
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getScoreboardTags().contains(TAG_CLUB_SEAT) || e.getScoreboardTags().contains(TAG_CLUB_BUBBLE)) {
                    try { e.remove(); } catch (Throwable ignored) {}
                }
            }
        }
        if (CitizensAPI.getPlugin() != null && CitizensAPI.hasImplementation()) {
            List<NPC> stale = new ArrayList<>();
            for (NPC npc : CitizensAPI.getNPCRegistry()) {
                if (npc.data().has(TAG_CLUB_AI_NPC) || npc.data().has(TAG_BOUNCER_NPC) || npc.data().has(TAG_CLUB_DJ_NPC)) {
                    stale.add(npc);
                }
            }
            for (NPC npc : stale) {
                try { npc.destroy(); } catch (Throwable ignored) {}
            }
        }
        for (ActiveSecuritySquad sq : activeSecurity.values()) {
            for (NPC n : sq.npcs) {
                try { n.destroy(); } catch (Throwable ignored) {}
            }
        }
        activeSecurity.clear();
    }

    // =========================================================================
    // GTA 6 Roleplay Interactions, Bouncer Kickout & Party Toasts
    // =========================================================================

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPatronTouch(NPCRightClickEvent event) {
        if (!event.getNPC().data().has(TAG_CLUB_AI_NPC)) return;
        handlePatronInteraction(event.getClicker(), event.getNPC(), false);
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onPatronPunch(NPCLeftClickEvent event) {
        if (!event.getNPC().data().has(TAG_CLUB_AI_NPC)) return;
        handlePatronInteraction(event.getClicker(), event.getNPC(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerConsumeDrink(PlayerItemConsumeEvent event) {
        Player p = event.getPlayer();
        Material m = event.getItem().getType();
        if (m == Material.POTION || m == Material.HONEY_BOTTLE || m == Material.MILK_BUCKET) {
            notifyPlayerOrderedDrink(p, true);
        }
    }

    public void notifyPlayerOrderedDrink(Player player, boolean drink) {
        if (player == null || !player.isOnline() || !drink) return;
        Location pLoc = player.getLocation();
        int reacted = 0;
        for (VenueActor actor : activeActors.values()) {
            if (reacted >= 2) break;
            if (actor.npc == null || !actor.npc.isSpawned() || actor.npc.getEntity() == null) continue;
            Location nLoc = actor.npc.getEntity().getLocation();
            if (!nLoc.getWorld().equals(pLoc.getWorld()) || nLoc.distanceSquared(pLoc) > 196.0) continue;
            if (System.currentTimeMillis() < actor.nextBubbleAtMs) continue;

            actor.nextBubbleAtMs = System.currentTimeMillis() + 8500L;
            NpcNavHelper.lookAt(actor.npc, pLoc.clone().add(0, 1.5, 0));
            swingNpcArm(actor.npc);
            showBubble(actor.npc.getEntity(),
                    CHEER_DRINK_TOASTS.get(ThreadLocalRandom.current().nextInt(CHEER_DRINK_TOASTS.size())), 2600L);
            reacted++;
        }
    }

    private void handlePatronInteraction(Player player, NPC npc, boolean aggressive) {
        VenueActor actor = null;
        for (VenueActor a : activeActors.values()) {
            if (a.npc != null && a.npc.getId() == npc.getId()) {
                actor = a;
                break;
            }
        }
        if (actor == null || npc.getEntity() == null) return;

        NpcNavHelper.lookAt(npc, player.getEyeLocation());
        swingNpcArm(npc);

        if (!aggressive && ThreadLocalRandom.current().nextInt(100) < 40) {
            String chill = "&#E2E8F0Hey, vibe's good tonight" + (actor.heldDrink != null ? " — grab yourself a " + actor.heldDrink.name + "!" : "!");
            showBubble(npc.getEntity(), chill, 2500L);
            return;
        }
        registerClubTrouble(player, npc.getEntity().getLocation(), 1, actor.displayLabel(), actor.venue);
    }

    public void registerClubTrouble(Player player, Location incidentLoc, int pointsToAdd, String victimName) {
        VenueArea area = incidentLoc != null && incidentLoc.getZ() < 245.0 ? VenueArea.CASINO : VenueArea.CLUB;
        registerClubTrouble(player, incidentLoc, pointsToAdd, victimName, area);
    }

    public void registerClubTrouble(Player player, Location incidentLoc, int pointsToAdd, String victimName, VenueArea venue) {
        if (player == null || !player.isOnline()) return;
        long now = System.currentTimeMillis();
        TroubleState ts = playerTrouble.computeIfAbsent(player.getUniqueId(), k -> new TroubleState());
        if (now - ts.lastIncidentMs > 45_000L) {
            ts.points = 0;
        }
        ts.lastIncidentMs = now;
        ts.lastZone = venue;
        ts.points += pointsToAdd;

        if (ts.points == 1) {
            String msg = GTA_TOUCH_WARNINGS_1.get(ThreadLocalRandom.current().nextInt(GTA_TOUCH_WARNINGS_1.size()));
            player.playSound(incidentLoc, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.15f);
            spawnWitnessBubbleNear(incidentLoc, msg);
        } else if (ts.points == 2) {
            String warnSec = venue == VenueArea.CASINO ? "Casino Security is coming for you!" : "Security's throwing you out!";
            String msg = "&#EF4444Final warning pal — step away or " + warnSec;
            player.playSound(incidentLoc, Sound.ENTITY_VILLAGER_NO, 0.9f, 0.9f);
            spawnWitnessBubbleNear(incidentLoc, msg);
            DCMessage.sendWarning(player, "&#FFFFFF" + victimName + " &#FDE047is glaring at you: stop bothering guests or Security steps in!");
        } else {
            spawnSecurityToEject(player, ts, incidentLoc, venue);
        }
    }

    private void spawnWitnessBubbleNear(Location loc, String msg) {
        for (VenueActor a : activeActors.values()) {
            if (a.npc == null || !a.npc.isSpawned() || a.npc.getEntity() == null) continue;
            if (a.npc.getEntity().getLocation().distanceSquared(loc) <= 4.0) {
                showBubble(a.npc.getEntity(), msg, 2800L);
                return;
            }
        }
    }

    private void directTeleportNoTpEffect(Player p, Location dest) {
        if (p == null || !p.isOnline() || dest == null || dest.getWorld() == null) return;
        p.setMetadata("no_tpeffect", new org.bukkit.metadata.FixedMetadataValue(plugin, true));
        try {
            p.teleport(dest, PlayerTeleportEvent.TeleportCause.PLUGIN);
        } finally {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) {
                    try { p.removeMetadata("no_tpeffect", plugin); } catch (Throwable ignored) {}
                }
            }, 2L);
        }
    }

    private Location findIndoorGuardSpawnNear(World w, Location targetLoc, double minDist, double maxDist) {
        List<Location> candidates = new ArrayList<>();
        int baseY = targetLoc.getBlockY();
        if (!indoorCasinoTiles.isEmpty()) {
            for (long key : indoorCasinoTiles) {
                int bx = (int) (key >> 32);
                int bz = (int) key;
                if (!w.isChunkLoaded(bx >> 4, bz >> 4)) continue;
                double dx = (bx + 0.5) - targetLoc.getX();
                double dz = (bz + 0.5) - targetLoc.getZ();
                double dist = Math.hypot(dx, dz);
                if (dist < minDist || dist > maxDist) continue;
                double wy = NpcNavHelper.findWalkableY(w, bx, baseY, bz, 2);
                if (Math.abs(wy - baseY) > 2.5) continue;
                if (!w.getBlockAt(bx, (int) Math.floor(wy), bz).getType().isSolid()
                        && !w.getBlockAt(bx, (int) Math.floor(wy) + 1, bz).getType().isSolid()) {
                    candidates.add(new Location(w, bx + 0.5, wy, bz + 0.5));
                }
            }
        }
        if (candidates.isEmpty()) {
            for (int deg = 0; deg < 360; deg += 20) {
                double rad = Math.toRadians(deg);
                for (double r = 10.5; r <= 14.5; r += 2.0) {
                    Location probe = targetLoc.clone().add(Math.cos(rad) * r, 0, Math.sin(rad) * r);
                    int bx = probe.getBlockX(), bz = probe.getBlockZ();
                    if (!w.isChunkLoaded(bx >> 4, bz >> 4)) continue;
                    if (!isInsideCasinoIndoor(probe) || !hasCeilingOverhead(w, bx, baseY, bz)) continue;
                    double wy = NpcNavHelper.findWalkableY(w, bx, baseY, bz, 2);
                    if (!w.getBlockAt(bx, (int) Math.floor(wy), bz).getType().isSolid()) {
                        candidates.add(new Location(w, bx + 0.5, wy, bz + 0.5));
                    }
                }
            }
        }
        if (!candidates.isEmpty()) {
            return candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        }
        if (casinoEntryPoint != null && casinoEntryPoint.getWorld() != null && casinoEntryPoint.getWorld().equals(w)) {
            return casinoEntryPoint.clone();
        }
        return targetLoc.clone().add(8, 0, -8);
    }

    private void spawnSecurityToEject(Player target, TroubleState ts, Location incidentLoc, VenueArea venue) {
        if (activeSecurity.containsKey(target.getUniqueId())) return;
        World w = incidentLoc.getWorld();
        if (w == null) return;

        Location anchorSpawn = venue == VenueArea.CASINO
                ? findIndoorGuardSpawnNear(w, target.getLocation(), 10.0, 14.5)
                : (entryPoint != null && entryPoint.getWorld() != null && entryPoint.getWorld().equals(w)
                        ? entryPoint.clone() : incidentLoc.clone().add(4, 0, -4));

        List<NPC> squadNpcs = new ArrayList<>();
        if (venue == VenueArea.CASINO) {
            // Two Casino Security Guards walking in parallel side-by-side!
            Vector toTarget = target.getLocation().toVector().subtract(anchorSpawn.toVector()).setY(0);
            if (toTarget.lengthSquared() < 0.04) toTarget = new Vector(0, 0, 1);
            toTarget.normalize();
            Vector side = new Vector(toTarget.getZ(), 0, -toTarget.getX()).normalize();

            for (int idx = 0; idx < 2; idx++) {
                double lat = (idx == 0 ? -0.85 : 0.85);
                Location gSpawn = anchorSpawn.clone().add(side.clone().multiply(lat));
                gSpawn.setY(NpcNavHelper.findWalkableY(w, gSpawn.getBlockX(), gSpawn.getBlockY(), gSpawn.getBlockZ(), 3));
                NPC guard = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, ColorUtil.colorize("&8&lSecurity"));
                guard.data().setPersistent("temp_walker", true);
                guard.data().setPersistent("saving", false);
                guard.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
                guard.data().setPersistent(TAG_BOUNCER_NPC, target.getUniqueId().toString());
                guard.setProtected(true);
                String[] sk = GUARD_SKINS[idx % GUARD_SKINS.length];
                try {
                    SkinTrait st = guard.getOrAddTrait(SkinTrait.class);
                    st.setShouldUpdateSkins(false);
                    st.setSkinPersistent("guard_" + sk[0], sk[2], sk[1]);
                } catch (Throwable ignored) {}
                guard.spawn(gSpawn);
                if (guard.getEntity() instanceof org.bukkit.entity.LivingEntity le) {
                    try { le.setCollidable(false); } catch (Throwable ignored) {}
                }
                SkinProcessor.hardenSpawnedCitizensSkin(guard, "guard_" + sk[0], sk[1], sk[2], null);
                NpcNavHelper.navigateSegmented(guard, target.getLocation().clone().add(side.clone().multiply(lat)), 1.38f);
                squadNpcs.add(guard);
            }
            if (!squadNpcs.isEmpty() && squadNpcs.get(0).getEntity() != null) {
                showBubble(squadNpcs.get(0).getEntity(), "&#EF4444&lCasino Security! Hands off, you're leaving NOW.", 3000L);
            }
            DCMessage.sendWarning(target, "&#EF4444&lCasino Security: &#FCA5A5Two Casino Guards are escorting you off the floor!");
        } else {
            anchorSpawn.setY(NpcNavHelper.findWalkableY(w, anchorSpawn.getBlockX(), anchorSpawn.getBlockY(), anchorSpawn.getBlockZ(), 3));
            NPC bouncer = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, ColorUtil.colorize("&4&lBouncer"));
            bouncer.data().setPersistent("temp_walker", true);
            bouncer.data().setPersistent("saving", false);
            bouncer.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
            bouncer.data().setPersistent(TAG_BOUNCER_NPC, target.getUniqueId().toString());
            bouncer.setProtected(true);
            try {
                SkinTrait st = bouncer.getOrAddTrait(SkinTrait.class);
                st.setShouldUpdateSkins(false);
                st.setSkinPersistent("bouncer_marcus", BOUNCER_SKIN_SIG, BOUNCER_SKIN_VALUE);
            } catch (Throwable ignored) {}
            bouncer.spawn(anchorSpawn);
            if (bouncer.getEntity() instanceof org.bukkit.entity.LivingEntity le) {
                try { le.setCollidable(false); } catch (Throwable ignored) {}
            }
            SkinProcessor.hardenSpawnedCitizensSkin(bouncer, "bouncer_marcus", BOUNCER_SKIN_VALUE, BOUNCER_SKIN_SIG, null);
            NpcNavHelper.navigateSegmented(bouncer, target.getLocation(), 1.45f);
            if (bouncer.getEntity() != null) {
                showBubble(bouncer.getEntity(), "&#EF4444&lHey! You're DONE for tonight. Come with me!", 3000L);
            }
            DCMessage.sendWarning(target, "&#EF4444&lBouncer Marcus: &#FCA5A5Security's coming for you! Stay calm...");
            squadNpcs.add(bouncer);
        }
        activeSecurity.put(target.getUniqueId(), new ActiveSecuritySquad(venue, squadNpcs, target.getUniqueId(), System.currentTimeMillis()));
    }

    private void tickBouncersAndProximity(long now) {
        // 1. Check aggressive sneaking/crouch-spamming right on top of NPCs (weirdo RP check)
        for (VenueActor a : activeActors.values()) {
            if (a.npc == null || !a.npc.isSpawned() || a.npc.getEntity() == null) continue;
            Location nLoc = a.npc.getEntity().getLocation();
            World w = nLoc.getWorld();
            if (w == null) continue;
            for (Player p : w.getPlayers()) {
                if (p.getGameMode() == GameMode.SPECTATOR || p.hasPermission("dcessentials.admin")) continue;
                TroubleState ts = playerTrouble.get(p.getUniqueId());
                if (ts != null && now < ts.bouncedUntilMs) {
                    if (ts.lastZone == VenueArea.CASINO) {
                        Location casCenter = new Location(w, 100.0, casinoY, 200.0);
                        if (p.getLocation().distanceSquared(casCenter) <= 14.0 * 14.0) {
                            Location outside = casinoKickPoint != null ? casinoKickPoint : casinoEntryPoint;
                            if (outside != null) {
                                directTeleportNoTpEffect(p, outside);
                                p.sendActionBar(ColorUtil.toComponent("&#EF4444✦ Casino Security: Stay outside for a moment! ✦"));
                            }
                        }
                    } else {
                        Location floor = danceFloorService.getFloorCenterLocation();
                        if (floor != null && floor.getWorld().equals(w) && p.getLocation().distanceSquared(floor) <= 100.0) {
                            Location outside = kickPoint != null ? kickPoint : entryPoint;
                            if (outside != null) {
                                directTeleportNoTpEffect(p, outside);
                                p.sendActionBar(ColorUtil.toComponent("&#EF4444✦ Bouncer: Cool off outside for a few seconds! ✦"));
                            }
                        }
                    }
                    continue;
                }
                if (p.isSneaking() && p.getLocation().distanceSquared(nLoc) <= 0.85 * 0.85) {
                    TroubleState st = playerTrouble.computeIfAbsent(p.getUniqueId(), k -> new TroubleState());
                    if (now - st.lastBumpCheckMs >= 3200L) {
                        st.lastBumpCheckMs = now;
                        registerClubTrouble(p, nLoc, 1, a.displayLabel(), a.venue);
                    }
                }
            }
        }

        // 2. Drive active Security Squads (1 Bouncer at Club, 2 Parallel Guards at Casino)
        for (UUID pid : new ArrayList<>(activeSecurity.keySet())) {
            ActiveSecuritySquad sq = activeSecurity.get(pid);
            if (sq == null) continue;
            Player target = Bukkit.getPlayer(pid);
            if (target == null || !target.isOnline() || sq.npcs.isEmpty()) {
                for (NPC n : sq.npcs) try { n.destroy(); } catch (Throwable ignored) {}
                activeSecurity.remove(pid);
                continue;
            }
            Location tLoc = target.getLocation();
            long elapsed = now - sq.spawnedAtMs;

            boolean caught = elapsed >= 12_000L;
            if (!caught) {
                for (NPC n : sq.npcs) {
                    if (n == null || !n.isSpawned() || n.getEntity() == null) continue;
                    Location nLoc = n.getEntity().getLocation();
                    if (!nLoc.getWorld().equals(tLoc.getWorld()) || nLoc.distanceSquared(tLoc) <= 6.2) {
                        caught = true;
                        break;
                    }
                }
            }

            if (caught) {
                Location kickDest = sq.venue == VenueArea.CASINO
                        ? (casinoKickPoint != null && casinoKickPoint.getWorld() != null ? casinoKickPoint.clone()
                                : (casinoEntryPoint != null ? casinoEntryPoint.clone() : tLoc.clone()))
                        : (kickPoint != null && kickPoint.getWorld() != null ? kickPoint.clone()
                                : (entryPoint != null ? entryPoint.clone() : tLoc.clone()));

                target.getWorld().playSound(tLoc, Sound.ENTITY_IRON_GOLEM_ATTACK, 0.9f, 0.9f);
                target.getWorld().spawnParticle(Particle.CLOUD, tLoc.clone().add(0, 1.0, 0), 16, 0.4, 0.5, 0.4, 0.08);
                // Direct teleport with TpEffects suppressed!
                directTeleportNoTpEffect(target, kickDest);
                target.setVelocity(new Vector(0, 0.25, -0.30));
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 3 * 20, 1, true, false, true));

                TroubleState ts = playerTrouble.computeIfAbsent(pid, k -> new TroubleState());
                ts.points = 0;
                ts.lastZone = sq.venue;
                ts.bouncedUntilMs = now + 20_000L;

                DCMessage.sendError(target, sq.venue == VenueArea.CASINO
                        ? "Casino Security escorted you off the floor! Cool off for &#FFFFFF20s &#FCA5A5before coming back in."
                        : "Bouncer tossed you out of the club! Cool off for &#FFFFFF20s &#FCA5A5before coming back in.");
                for (NPC n : sq.npcs) try { n.destroy(); } catch (Throwable ignored) {}
                activeSecurity.remove(pid);
            } else if (sq.npcs.size() >= 2) {
                // Keep the 2 Casino Guards walking cleanly in parallel formation!
                Location leadLoc = sq.npcs.get(0).isSpawned() && sq.npcs.get(0).getEntity() != null
                        ? sq.npcs.get(0).getEntity().getLocation() : tLoc;
                Vector toTarget = tLoc.toVector().subtract(leadLoc.toVector()).setY(0);
                if (toTarget.lengthSquared() < 0.04) toTarget = new Vector(0, 0, 1);
                toTarget.normalize();
                Vector side = new Vector(toTarget.getZ(), 0, -toTarget.getX()).normalize();

                for (int i = 0; i < sq.npcs.size(); i++) {
                    NPC guard = sq.npcs.get(i);
                    if (guard == null || !guard.isSpawned()) continue;
                    double lat = (i == 0 ? -0.85 : 0.85);
                    Location goal = tLoc.clone().add(side.clone().multiply(lat));
                    NpcNavHelper.navigateSegmented(guard, goal, 1.40f);
                    NpcNavHelper.stepBriskToward(guard, goal, 0.44);
                }
            } else {
                NPC bouncer = sq.npcs.get(0);
                if (bouncer != null && bouncer.isSpawned()) {
                    NpcNavHelper.navigateSegmented(bouncer, tLoc, 1.48f);
                    NpcNavHelper.stepBriskToward(bouncer, tLoc, 0.48);
                }
            }
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!event.getWorld().getName().equalsIgnoreCase(worldName)) return;
        for (Entity e : event.getChunk().getEntities()) {
            if (e.getScoreboardTags().contains(TAG_CLUB_SEAT) || e.getScoreboardTags().contains(TAG_CLUB_BUBBLE)) {
                e.remove();
            }
        }
        Location floor = danceFloorService.getFloorCenterLocation();
        if (floor != null && Math.abs(event.getChunk().getX() - (floor.getBlockX() >> 4)) <= 3
                && Math.abs(event.getChunk().getZ() - (floor.getBlockZ() >> 4)) <= 3) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> scanVenueSeats(false), 15L);
        }
    }

    // =========================================================================
    // Admin Command (/clubai)
    // =========================================================================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("dcessentials.admin") && !sender.isOp()) {
            DCMessage.sendError(sender, "You don't have permission to control the Club Patron AI.");
            return true;
        }
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> {
                World w = Bukkit.getWorld(worldName);
                long wTime = w != null ? (w.getTime() % 24000L) : 0L;
                int clubBar = (int) seats.values().stream().filter(s -> s.kind == SeatKind.CLUB_BAR).count();
                int clubSofa = (int) seats.values().stream().filter(s -> s.kind == SeatKind.CLUB_SOFA).count();
                int casBar = (int) seats.values().stream().filter(s -> s.kind == SeatKind.CASINO_BAR).count();
                int casArcade = (int) seats.values().stream().filter(s -> s.kind == SeatKind.CASINO_ARCADE).count();
                int casSofa = (int) seats.values().stream().filter(s -> s.kind == SeatKind.CASINO_SOFA).count();
                long clubActive = activeActors.values().stream().filter(a -> a.venue == VenueArea.CLUB).count();
                long casActive = activeActors.values().stream().filter(a -> a.venue == VenueArea.CASINO).count();
                DCMessage.sendInfo(sender, "Club & Casino Patron AI Status (&f" + worldName + " @ tick " + wTime + "&#BAE6FD):");
                DCMessage.sendHelp(sender, "Club Active: &#FFFFFF" + clubActive + " &#888888/ " + computeDesiredClientCount(w, VenueArea.CLUB)
                        + " &8| Casino Active: &#FACC15" + casActive + " &#888888/ " + computeDesiredClientCount(w, VenueArea.CASINO)
                        + " &8| Mode: &#EC4899" + crowdOverride.name());
                DCMessage.sendHelp(sender, "Club Seats: &#34D399" + clubBar + " bar &8| &#38BDF8" + clubSofa
                        + " sofa &8|| Casino Seats: &#34D399" + casBar + " bar &8| &#FACC15" + casArcade
                        + " arcade &8| &#EC4899" + casSofa + " sofa");
            }
            case "scan" -> {
                int count = scanVenueSeats(true);
                DCMessage.sendGeneral(sender, "Scanned nightclub furniture: found &#FFFFFF" + count + " &#0CBF93interactive chair/sofa seat slots!");
            }
            case "crowd" -> {
                if (args.length < 2) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/clubai crowd <auto|day|night>");
                    return true;
                }
                switch (args[1].toLowerCase(Locale.ROOT)) {
                    case "day" -> crowdOverride = CrowdOverride.DAY;
                    case "night" -> crowdOverride = CrowdOverride.NIGHT;
                    default -> crowdOverride = CrowdOverride.AUTO;
                }
                DCMessage.sendGeneral(sender, "Club crowd simulation set to &#EC4899" + crowdOverride.name() + "&#0CBF93.");
            }
            case "respawn" -> {
                despawnAllAmbientClients();
                scanVenueSeats(false);
                DCMessage.sendGeneral(sender, "Reset & respawning Club AI crowd smoothly!");
            }
            case "setskin" -> {
                if (args.length < 3) {
                    DCMessage.sendHelp(sender, "Usage: &#FFFFFF/clubai setskin <patronId> <minecraftUsername>");
                    return true;
                }
                ClientProfile cp = clientRoster.get(args[1].toLowerCase(Locale.ROOT));
                if (cp == null) {
                    DCMessage.sendError(sender, "Unknown patron ID: &#FFFFFF" + args[1]);
                    return true;
                }
                cp.skinName = args[2];
                cp.skinValue = "";
                cp.skinSignature = "";
                cp.lookupAttempted = false;
                saveClientSkinsToConfig();
                resolveMissingMojangSkinsAsync();
                DCMessage.sendGeneral(sender, "Updated skin for &#FFFFFF" + cp.displayName + " &#0CBF93to player &#EC4899" + cp.skinName + "&#0CBF93!");
            }
            case "setentry" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Players only.");
                    return true;
                }
                entryPoint = p.getLocation().clone();
                if (config == null) config = YamlConfiguration.loadConfiguration(configFile);
                config.set("entry.x", entryPoint.getX());
                config.set("entry.y", entryPoint.getY());
                config.set("entry.z", entryPoint.getZ());
                try { config.save(configFile); } catch (IOException ignored) {}
                DCMessage.sendGeneral(sender, "Set Club AI entrance/exit point to your current position!");
            }
            case "setkick" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Players only.");
                    return true;
                }
                kickPoint = p.getLocation().clone();
                if (config == null) config = YamlConfiguration.loadConfiguration(configFile);
                config.set("kick-outside.x", kickPoint.getX());
                config.set("kick-outside.y", kickPoint.getY());
                config.set("kick-outside.z", kickPoint.getZ());
                config.set("kick-outside.yaw", kickPoint.getYaw());
                try { config.save(configFile); } catch (IOException ignored) {}
                DCMessage.sendGeneral(sender, "Set Bouncer kick-outside destination to your current position!");
            }
            case "setcasinoentry" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Players only.");
                    return true;
                }
                casinoEntryPoint = p.getLocation().clone();
                if (config == null) config = YamlConfiguration.loadConfiguration(configFile);
                config.set("casino-entry.x", casinoEntryPoint.getX());
                config.set("casino-entry.y", casinoEntryPoint.getY());
                config.set("casino-entry.z", casinoEntryPoint.getZ());
                try { config.save(configFile); } catch (IOException ignored) {}
                DCMessage.sendGeneral(sender, "Set Casino AI entrance/exit point to your current position!");
            }
            case "setcasinokick" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Players only.");
                    return true;
                }
                casinoKickPoint = p.getLocation().clone();
                if (config == null) config = YamlConfiguration.loadConfiguration(configFile);
                config.set("casino-kick-outside.x", casinoKickPoint.getX());
                config.set("casino-kick-outside.y", casinoKickPoint.getY());
                config.set("casino-kick-outside.z", casinoKickPoint.getZ());
                config.set("casino-kick-outside.yaw", casinoKickPoint.getYaw());
                try { config.save(configFile); } catch (IOException ignored) {}
                DCMessage.sendGeneral(sender, "Set Casino Guards kick-outside destination to your current position!");
            }
            case "setdj" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Players only.");
                    return true;
                }
                djPoint = p.getLocation().clone();
                if (config == null) config = YamlConfiguration.loadConfiguration(configFile);
                config.set("dj.x", djPoint.getX());
                config.set("dj.y", djPoint.getY());
                config.set("dj.z", djPoint.getZ());
                config.set("dj.yaw", djPoint.getYaw());
                try { config.save(configFile); } catch (IOException ignored) {}
                if (activeClubDjNpc != null && activeClubDjNpc.isSpawned()) {
                    activeClubDjNpc.teleport(djPoint, PlayerTeleportEvent.TeleportCause.PLUGIN);
                }
                DCMessage.sendGeneral(sender, "Set Nightclub DJ booth station to your current position!");
            }
            case "pause" -> {
                enabled = false;
                despawnAllAmbientClients();
                despawnClubDj();
                DCMessage.sendWarning(sender, "Club Patron AI paused.");
            }
            case "resume" -> {
                enabled = true;
                scanVenueSeats(false);
                DCMessage.sendGeneral(sender, "Club Patron AI resumed!");
            }
            case "reload" -> {
                despawnAllAmbientClients();
                despawnClubDj();
                loadConfig();
                learningBrain.load();
                scanVenueSeats(true);
                resolveMissingMojangSkinsAsync();
                DCMessage.sendGeneral(sender, "Reloaded &#FFFFFFEvents/casino_club_ai.yml &#0CBF93&amp; Learning Brain!");
            }
            case "brain" -> handleBrainCommand(sender, args);
            default -> sendHelp(sender);
        }
        return true;
    }

    private void handleBrainCommand(CommandSender sender, String[] args) {
        String op = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "stats";
        if (op.equals("reset")) {
            learningBrain.reset();
            DCMessage.sendWarning(sender, "Cleared Club & Casino Learning Brain spatial memory.");
            return;
        }
        if (op.equals("show") && sender instanceof Player p) {
            learningBrain.visualizeNear(p);
            DCMessage.sendInfo(p, "Visualizing learned Safe Nodes (&#55FF55green&#BAE6FD) & Hazard Cells (&#EF4444flame&#BAE6FD) nearby.");
            return;
        }
        DCMessage.sendInfo(sender, "Casino & Club Learning Brain: SafeNodes=&#FFFFFF" + learningBrain.getSafeNodeCount()
                + "&#BAE6FD, LearnedHazards=&#FFFFFF" + learningBrain.getHazardCount()
                + "&#BAE6FD, SafeTrips=&#FFFFFF" + learningBrain.getTotalSuccessfulTrips()
                + "&#BAE6FD, StuckRecoveries=&#FFFFFF" + learningBrain.getTotalStuckRecoveries()
                + "&#BAE6FD, BoundaryRecalls=&#FFFFFF" + learningBrain.getTotalBoundaryRecalls() + "&#BAE6FD.");
    }

    private void sendHelp(CommandSender sender) {
        DCMessage.sendHelp(sender, "Club & Casino Patron AI Commands:");
        DCMessage.sendHelp(sender, "&#FFFFFF/lc npcai club status | scan | respawn | brain <stats|show|reset> | reload");
        DCMessage.sendHelp(sender, "&#FFFFFF/lc npcai club crowd <auto|day|night> &#CBD5E1- Force daytime or peak-night crowd");
        DCMessage.sendHelp(sender, "&#FFFFFF/lc npcai club setskin <patronId> <username> &#CBD5E1- Set patron skin");
        DCMessage.sendHelp(sender, "&#FFFFFF/lc npcai club setentry | setkick | setcasinoentry | setcasinokick | setdj | pause | resume");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("dcessentials.admin") && !sender.isOp()) return Collections.emptyList();
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            return List.of("status", "scan", "crowd", "respawn", "setskin", "setentry", "setkick", "setcasinoentry", "setcasinokick", "setdj", "brain", "pause", "resume", "reload")
                    .stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("brain")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return List.of("stats", "show", "reset").stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("crowd")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return List.of("auto", "day", "night").stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("setskin")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            return clientRoster.keySet().stream().filter(s -> s.startsWith(p)).toList();
        }
        return Collections.emptyList();
    }
}
