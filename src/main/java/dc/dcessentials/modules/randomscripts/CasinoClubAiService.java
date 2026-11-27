package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.core.util.PluginPaths;
import dc.dcessentials.modules.npc.NpcRegistry;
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

    private static final Map<String, String[]> DEFAULT_PATRON_SKINS = Map.of(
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
    );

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
        final String displayName;
        final String colorCode;
        final Personality personality;
        String skinName;
        String skinValue;
        String skinSignature;
        boolean lookupAttempted;

        ClientProfile(String id, String displayName, String colorCode, Personality personality,
                      String skinName, String skinValue, String skinSignature) {
            this.id = id;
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
    }

    private static final class ActiveBouncer {
        final NPC npc;
        final UUID targetPlayerId;
        final long spawnedAtMs;
        ActiveBouncer(NPC npc, UUID targetPlayerId, long spawnedAtMs) {
            this.npc = npc;
            this.targetPlayerId = targetPlayerId;
            this.spawnedAtMs = spawnedAtMs;
        }
    }

    private static final class VenueSeat {
        final String id;
        final boolean barChair; // true = nightclub_chair_brown, false = nightclub_sofa_long slot
        final Location sitLoc;
        final Location approachLoc;
        final @Nullable String partnerSeatId;
        @Nullable String claimedByActorId;

        VenueSeat(String id, boolean barChair, Location sitLoc, Location approachLoc, @Nullable String partnerSeatId) {
            this.id = id;
            this.barChair = barChair;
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
        final TextDisplay display;
        final Entity followEntity;
        final long expiresAtMs;

        ActiveBubble(TextDisplay display, Entity followEntity, long expiresAtMs) {
            this.display = display;
            this.followEntity = followEntity;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final class VenueActor {
        final String actorId; // client id OR "dcnpc:<charId>"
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

        VenueActor(String actorId, ClientProfile cp) {
            this.actorId = actorId;
            this.isStoryline = false;
            this.clientProfile = cp;
            this.storylineCharId = null;
            this.storylineZone = VenueZoneType.CLUB_DANCEFLOOR;
            this.weirdo = cp.personality == Personality.DAY_WEIRDO;
        }

        VenueActor(String actorId, String charId, VenueZoneType zone, NPC existingNpc) {
            this.actorId = actorId;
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
            "&#FBCFE8Just a chilled &#FFFFFF{drink} &#FBCFE8for the night."
    );

    private static final List<String> SOFA_CHAT_LINES = List.of(
            "&#E2E8F0Best lounge in LowerCity, honestly.",
            "&#FBCFE8Wait til the bass drops after midnight...",
            "&#BAE6FDThis &#FFFFFF{drink} &#BAE6FDhits so smooth.",
            "&#FDE047You come here every weekend?",
            "&#E2E8F0Those stage lasers are unreal tonight.",
            "&#FBCFE8Careful, one more round and I'm on the floor."
    );

    private static final List<String> BAR_CHAT_LINES = List.of(
            "&#FDE047Cheers! To surviving another week.",
            "&#BAE6FDHave you tried the Velvet Shot yet?",
            "&#FBCFE8Keep an eye on the stage, crowd's hyping up.",
            "&#E2E8F0Bartender here pours crazy fast."
    );

    private static final List<String> DANCE_DROP_REACTIONS = List.of(
            "&#FACC15WOOO!! THAT DROP!!",
            "&#EC4899LET'S GOOO!",
            "&#38BDF8TURN IT UP!!",
            "&#FACC15EVERYBODY JUMP!"
    );

    private static final List<String> WEIRDO_DAY_LINES = List.of(
            "&#38BDF8Wait... why is the sun out? Whatever, I'm still dancing.",
            "&#EC4899No crowd? More dance floor for me!",
            "&#FACC15Daytime rave hits different...",
            "&#BAE6FD*vibing violently at 11 AM*"
    );

    private static final List<String> MINGLE_OPENERS = List.of(
            "&#BAE6FDHey! You enjoying the club tonight?",
            "&#FBCFE8Yo, did you catch that smoke blast earlier?",
            "&#FDE047Need a refill or heading back to the floor?",
            "&#E2E8F0The DJ set tonight is straight fire."
    );

    private static final List<String> MINGLE_REPLIES = List.of(
            "&#FBCFE8100%! Best vibe in the city right now.",
            "&#BAE6FDGrabbing one more drink then hitting the stage!",
            "&#34D399Right? Never leaving this spot.",
            "&#FDE047Meet you near the speakers on the next drop!"
    );

    private final DCCosmetics plugin;
    private final CasinoDanceFloorService danceFloorService;
    private final @Nullable CasinoButlerService butlerService;
    private final File configFile;
    private FileConfiguration config;

    private boolean enabled = true;
    private String worldName = "lowercity";
    private int nightMaxCrowd = 9;
    private int dayCrowd = 3;
    private CrowdOverride crowdOverride = CrowdOverride.AUTO;

    // Bar strip (113, 130, 280) to (113, 130, 286)
    private int barX = 113;
    private int barY = 130;
    private int barMinZ = 280;
    private int barMaxZ = 286;
    private Location entryPoint;
    private Location kickPoint;

    private final Map<String, ClientProfile> clientRoster = new LinkedHashMap<>();
    private final Map<String, VenueActor> activeActors = new ConcurrentHashMap<>();
    private final Map<String, VenueSeat> seats = new LinkedHashMap<>();
    private final Map<UUID, TroubleState> playerTrouble = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveBouncer> activeBouncers = new ConcurrentHashMap<>();
    private final List<ActiveBubble> activeBubbles = Collections.synchronizedList(new ArrayList<>());

    private BukkitTask fastTask;  // 10Hz motion + dance animation + bubbles
    private BukkitTask brainTask; // 2Hz state utility transitions + crowd scaling
    private long tickStep = 0L;
    private long lastHandledBassDropMs = 0L;
    private boolean initialScanDone = false;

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
    }

    public void init() {
        loadConfig();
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
        plugin.getLogger().info("[CasinoClubAI] Modular Nightclub Patron AI initialized ("
                + clientRoster.size() + " client profiles).");
    }

    public void shutdown() {
        if (fastTask != null) { fastTask.cancel(); fastTask = null; }
        if (brainTask != null) { brainTask.cancel(); brainTask = null; }
        despawnAllAmbientClients();
        clearAllBubbles();
        clearAllSeatsEntities();
        purgeResidualEntities();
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
        barX = config.getInt("bar-floor.x", 113);
        barY = config.getInt("bar-floor.y", 130);
        barMinZ = Math.min(config.getInt("bar-floor.min-z", 280), config.getInt("bar-floor.max-z", 286));
        barMaxZ = Math.max(config.getInt("bar-floor.min-z", 280), config.getInt("bar-floor.max-z", 286));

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
                clientRoster.put(id, new ClientProfile(id, disp, col, p, skName, skVal, skSig));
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
            String base = "clients." + cp.id;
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

        Location floorCenter = danceFloorService.getFloorCenterLocation();
        if (floorCenter == null) {
            floorCenter = new Location(w, 119.0, 130.0, 287.5);
        }

        // Scan nearby entities for MyFurniture nightclub_sofa_long & nightclub_chair_brown
        Set<String> seenCoords = new HashSet<>();
        int barChairs = 0;
        int sofaSlots = 0;

        for (Entity ent : w.getNearbyEntities(floorCenter, 42.0, 12.0, 42.0)) {
            if (ent.getScoreboardTags().contains(TAG_CLUB_AI_NPC)
                    || ent.getScoreboardTags().contains(TAG_CLUB_SEAT)
                    || ent.getScoreboardTags().contains(CasinoDanceFloorService.TAG_CLUB_PROP)) {
                continue;
            }
            String furnitureId = resolveFurnitureModelId(ent);
            if (furnitureId == null) continue;
            String norm = furnitureId.toLowerCase(Locale.ROOT);

            Location loc = ent.getLocation();
            String coordKey = (int) Math.round(loc.getX() * 2) + ":" + (int) Math.round(loc.getY() * 2) + ":" + (int) Math.round(loc.getZ() * 2);
            if (!seenCoords.add(norm + "@" + coordKey)) continue;

            if (norm.contains("nightclub_chair_brown")) {
                float yaw = normalizeChairYaw(loc.getYaw(), loc);
                Location sitLoc = new Location(w, loc.getX(), loc.getY() + 0.08, loc.getZ(), yaw, 0.0f);
                Location app = resolveBarOrFrontApproach(w, loc, yaw);
                String sid = "bar_" + seats.size();
                VenueSeat vs = new VenueSeat(sid, true, sitLoc, app, null);
                vs.claimedByActorId = prevClaims.get(sid);
                seats.put(sid, vs);
                barChairs++;
            } else if (norm.contains("nightclub_sofa_long")) {
                float yaw = loc.getYaw();
                double rad = Math.toRadians(yaw);
                Vector fwd = new Vector(-Math.sin(rad), 0, Math.cos(rad)).normalize();
                Vector right = new Vector(fwd.getZ(), 0, -fwd.getX()).normalize();

                String idL = "sofa_" + seats.size();
                String idR = "sofa_" + (seats.size() + 1);
                Location sitL = loc.clone().add(right.clone().multiply(-0.46));
                sitL.setY(loc.getY() + 0.06);
                sitL.setYaw(yaw);
                Location appL = findClearApproachAround(w, sitL, fwd);

                Location sitR = loc.clone().add(right.clone().multiply(0.54));
                sitR.setY(loc.getY() + 0.06);
                sitR.setYaw(yaw);
                Location appR = findClearApproachAround(w, sitR, fwd);

                VenueSeat sL = new VenueSeat(idL, false, sitL, appL, idR);
                VenueSeat sR = new VenueSeat(idR, false, sitR, appR, idL);
                sL.claimedByActorId = prevClaims.get(idL);
                sR.claimedByActorId = prevClaims.get(idR);
                seats.put(idL, sL);
                seats.put(idR, sR);
                sofaSlots += 2;
            }
        }

        // Update entry point from Butler Service club door if configured
        if (entryPoint == null) {
            entryPoint = new Location(w, 125.5, 130.0, 276.5);
        }

        if (verbose) {
            plugin.getLogger().info("[CasinoClubAI] Discovered " + barChairs + " bar chairs & " + sofaSlots + " sofa seat slots.");
        }
        return barChairs + sofaSlots;
    }

    private Location resolveBarOrFrontApproach(World w, Location chairLoc, float yaw) {
        // Check if chair is adjacent to bar floor strip (113, 130, 280..286)
        if (Math.abs(chairLoc.getX() - (barX + 0.5)) <= 2.5
                && chairLoc.getZ() >= (barMinZ - 1.5) && chairLoc.getZ() <= (barMaxZ + 1.5)) {
            double clampedZ = Math.max(barMinZ + 0.4, Math.min(barMaxZ + 0.6, chairLoc.getZ()));
            double y = NpcNavHelper.findWalkableY(w, barX, barY, (int) Math.floor(clampedZ), 2);
            return new Location(w, barX + 0.5, y, clampedZ, yaw, 0.0f);
        }
        double rad = Math.toRadians(yaw);
        Vector fwd = new Vector(-Math.sin(rad), 0, Math.cos(rad)).normalize();
        return findClearApproachAround(w, chairLoc, fwd);
    }

    private Location findClearApproachAround(World w, Location origin, Vector preferredDir) {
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

    private int computeDesiredClientCount(@Nullable World w) {
        if (!enabled) return 0;
        if (isNightPeak(w)) return nightMaxCrowd;
        if (isDaylight(w)) return dayCrowd;
        return Math.max(dayCrowd, (nightMaxCrowd + dayCrowd) / 2); // Dusk/Dawn ramp
    }

    private void tickAiBrain() {
        if (!enabled || CitizensAPI.getPlugin() == null || !CitizensAPI.hasImplementation()) return;
        World w = Bukkit.getWorld(worldName);
        if (w == null) return;
        Location ref = danceFloorService.getFloorCenterLocation();
        if (ref == null) return;

        // Only simulate when club chunk is loaded and at least one player is within 64 blocks
        if (!w.isChunkLoaded(ref.getBlockX() >> 4, ref.getBlockZ() >> 4)) return;
        boolean playerNearby = false;
        for (Player p : w.getPlayers()) {
            if (p.isOnline() && p.getLocation().distanceSquared(ref) <= 64.0 * 64.0) {
                playerNearby = true;
                break;
            }
        }
        if (!playerNearby) return;

        if (seats.isEmpty() || !initialScanDone) {
            scanVenueSeats(false);
            initialScanDone = true;
        }

        long now = System.currentTimeMillis();
        boolean day = isDaylight(w);
        boolean night = isNightPeak(w);

        // 1. Sync Modular Storyline DCNPCs bound via /dcnpc venue
        syncStorylineVenueActors(w);

        // 2. Scale ambient regular client crowd cleanly to world time
        int desired = computeDesiredClientCount(w);
        List<VenueActor> ambient = new ArrayList<>();
        for (VenueActor a : activeActors.values()) {
            if (!a.isStoryline) ambient.add(a);
        }

        if (ambient.size() < desired) {
            spawnNextAvailableClient(w, day, ref);
        } else if (ambient.size() > desired) {
            // Pick one non-weirdo patron to head out cleanly
            for (VenueActor a : ambient) {
                if (!a.weirdo && a.state != AiState.LEAVING_CLUB) {
                    transitionToLeaving(a);
                    break;
                }
            }
        }

        // 3. Reconcile bass drops -> crowd cheer reaction
        long latestDrop = danceFloorService.getLastBassDropAtMs();
        if (latestDrop > lastHandledBassDropMs && (now - latestDrop) <= 3000L) {
            lastHandledBassDropMs = latestDrop;
            triggerBassDropCrowdReaction(now);
        }

        // 4. Advance AI state machine for every actor
        for (VenueActor actor : new ArrayList<>(activeActors.values())) {
            if (actor.npc == null || !actor.npc.isSpawned() || actor.npc.getEntity() == null) {
                if (!actor.isStoryline) cleanupActor(actor);
                continue;
            }
            if (actor.isStoryline && now < actor.dialogueFreezeUntilMs) {
                continue;
            }

            // Daylight rule: keep the 1 daytime weirdo dancing, send excess non-weirdos away or keep max 2 chill bar/sofa regulars
            if (!actor.isStoryline && day && actor.weirdo
                    && actor.state != AiState.DANCING_FLOOR && actor.state != AiState.WALKING_TO_DANCE) {
                transitionToDance(actor, false, now);
                continue;
            }

            evaluateActorState(actor, w, day, night, now);
        }
    }

    private void syncStorylineVenueActors(World w) {
        NpcRegistry reg = plugin.getNpcRegistry();
        if (reg == null) return;
        for (NpcCharacter c : reg.getAllCharacters()) {
            VenueZoneType zone = VenueZoneType.parse(c.getVenueZone());
            if (zone == null) continue;
            String key = "dcnpc:" + c.getId();
            if (activeActors.containsKey(key)) continue;

            NPC found = plugin.getNpcZoneManager() != null
                    ? plugin.getNpcZoneManager().findCitizensNpc(c.getId(), w.getName())
                    : null;
            if (found != null && found.isSpawned()) {
                VenueActor actor = new VenueActor(key, c.getId(), zone, found);
                actor.state = AiState.DANCING_FLOOR;
                actor.stateEndsAtMs = System.currentTimeMillis() + 5000L;
                activeActors.put(key, actor);
            }
        }
    }

    private void spawnNextAvailableClient(World w, boolean day, Location floorCenter) {
        // Ensure Ziggy (day weirdo) spawns first in daylight if not active!
        ClientProfile chosen = null;
        if (day) {
            for (ClientProfile cp : clientRoster.values()) {
                if (cp.personality == Personality.DAY_WEIRDO && !activeActors.containsKey(cp.id)) {
                    chosen = cp;
                    break;
                }
            }
        }
        if (chosen == null) {
            List<ClientProfile> pool = new ArrayList<>();
            for (ClientProfile cp : clientRoster.values()) {
                if (!activeActors.containsKey(cp.id)) pool.add(cp);
            }
            if (pool.isEmpty()) return;
            chosen = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        }

        Location spawnLoc = entryPoint != null && entryPoint.getWorld() != null ? entryPoint.clone() : floorCenter.clone();
        double wy = NpcNavHelper.findWalkableY(w, spawnLoc.getBlockX(), spawnLoc.getBlockY(), spawnLoc.getBlockZ(), 3);
        spawnLoc.setY(wy);

        String coloredTag = ColorUtil.colorize(chosen.colorCode + chosen.displayName);
        if (coloredTag.length() > 16) coloredTag = coloredTag.substring(0, 16);
        NPC npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, coloredTag);
        npc.data().setPersistent("temp_walker", true);
        npc.data().setPersistent("saving", false);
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

        if (chosen.skinValue != null && !chosen.skinValue.isBlank()
                && chosen.skinSignature != null && !chosen.skinSignature.isBlank()) {
            SkinProcessor.hardenSpawnedCitizensSkin(npc, "club_" + chosen.id, chosen.skinValue, chosen.skinSignature, null);
        }

        VenueActor actor = new VenueActor(chosen.id, chosen);
        actor.npc = npc;
        activeActors.put(chosen.id, actor);

        if (chosen.personality == Personality.DAY_WEIRDO && day) {
            transitionToDance(actor, false, System.currentTimeMillis());
        } else {
            chooseNextActivity(actor, w, day, isNightPeak(w), System.currentTimeMillis());
        }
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
                if (actor.moveTarget != null && cur.distanceSquared(actor.moveTarget) <= 2.6 || now >= actor.stateEndsAtMs) {
                    try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
                    actor.state = AiState.ORDERING_DRINK;
                    actor.stateEndsAtMs = now + 4200L;
                    Location lookBar = new Location(w, barX - 2.0, barY + 1.2, cur.getZ());
                    NpcNavHelper.lookAt(actor.npc, lookBar);
                    swingNpcArm(actor.npc);
                    ClubDrink order = DRINKS.get(ThreadLocalRandom.current().nextInt(DRINKS.size()));
                    actor.heldDrink = order;
                    actor.sipsRemaining = 4 + ThreadLocalRandom.current().nextInt(3);
                    String line = BAR_ORDER_LINES.get(ThreadLocalRandom.current().nextInt(BAR_ORDER_LINES.size()))
                            .replace("{drink}", order.name);
                    showBubble(actor.npc.getEntity(), line, 2800L);
                }
            }
            case ORDERING_DRINK -> {
                if (now >= actor.stateEndsAtMs) {
                    equipDrinkInHand(actor);
                    w.playSound(cur, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.45f, 1.45f);
                    // After getting drink, head to an open bar chair, sofa, or mingle/dance!
                    VenueSeat freeSeat = findOpenSeat(true, false);
                    if (freeSeat == null) freeSeat = findOpenSeat(false, true);
                    if (freeSeat != null && ThreadLocalRandom.current().nextInt(100) < (day ? 85 : 65)) {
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
                Location app = actor.targetSeat.approachLoc;
                if (cur.distanceSquared(app) <= 2.6 || now >= actor.stateEndsAtMs) {
                    mountSeat(actor, actor.targetSeat, now);
                }
            }
            case SITTING_BAR, SITTING_SOFA -> {
                if (now >= actor.stateEndsAtMs || actor.activeSeatStand == null || !actor.activeSeatStand.isValid()) {
                    unseatActorCleanly(actor);
                    chooseNextActivity(actor, w, day, night, now);
                    return;
                }
                // Periodically sip drink & chat with seat partner!
                if (now >= actor.nextBubbleAtMs) {
                    actor.nextBubbleAtMs = now + 5500L + ThreadLocalRandom.current().nextInt(5500);
                    if (actor.heldDrink != null && actor.sipsRemaining > 0 && ThreadLocalRandom.current().nextInt(100) < 50) {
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
                            List<String> pool = (actor.state == AiState.SITTING_BAR) ? BAR_CHAT_LINES : SOFA_CHAT_LINES;
                            String line = pool.get(ThreadLocalRandom.current().nextInt(pool.size()))
                                    .replace("{drink}", actor.heldDrink != null ? actor.heldDrink.name : "Velvet Martini");
                            showBubble(actor.npc.getEntity(), line, 2700L);
                            neighbor.nextBubbleAtMs = now + 2600L; // Reply naturally!
                        }
                    }
                }
            }
            case WALKING_TO_DANCE -> {
                if (actor.moveTarget != null && cur.distanceSquared(actor.moveTarget) <= 2.4 || now >= actor.stateEndsAtMs) {
                    try { actor.npc.getNavigator().cancelNavigation(); } catch (Throwable ignored) {}
                    actor.state = pickStageCrowdSpot(actor.moveTarget) ? AiState.DANCING_STAGE_CROWD : AiState.DANCING_FLOOR;
                    actor.stateEndsAtMs = now + (actor.weirdo && day ? 60_000L : 22_000L + ThreadLocalRandom.current().nextInt(22_000));
                }
            }
            case DANCING_FLOOR, DANCING_STAGE_CROWD -> {
                if (now >= actor.stateEndsAtMs) {
                    if (actor.weirdo && day) {
                        actor.stateEndsAtMs = now + 45_000L;
                    } else {
                        chooseNextActivity(actor, w, day, night, now);
                    }
                    return;
                }
                if (actor.weirdo && day && now >= actor.nextBubbleAtMs) {
                    actor.nextBubbleAtMs = now + 11_000L + ThreadLocalRandom.current().nextInt(9000);
                    showBubble(actor.npc.getEntity(),
                            WEIRDO_DAY_LINES.get(ThreadLocalRandom.current().nextInt(WEIRDO_DAY_LINES.size())), 3000L);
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
                    showBubble(actor.npc.getEntity(),
                            MINGLE_OPENERS.get(ThreadLocalRandom.current().nextInt(MINGLE_OPENERS.size())), 2800L);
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
                    showBubble(actor.npc.getEntity(),
                            MINGLE_REPLIES.get(ThreadLocalRandom.current().nextInt(MINGLE_REPLIES.size())), 2600L);
                }
            }
        }
    }

    private void chooseNextActivity(VenueActor actor, World w, boolean day, boolean night, long now) {
        unseatActorCleanly(actor);

        if (!actor.isStoryline && day && actor.weirdo) {
            transitionToDance(actor, false, now);
            return;
        }

        // Time-based weights:
        // Day -> Bar & Sofas dominate (~85% bar/sofa/drink, tiny chance to chat)
        // Night -> Dance Floor + Behind DJ Stage (~55%), Bar Drink/Stool (~25%), Sofa (~15%), Mingle (~10%)
        int roll = ThreadLocalRandom.current().nextInt(100);
        if (day) {
            if (actor.heldDrink == null || roll < 35) {
                transitionToBarOrder(actor, w, now);
                return;
            }
            VenueSeat barOrSofa = findOpenSeat(roll < 75, true);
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
                VenueSeat barChair = findOpenSeat(true, false);
                if (barChair != null) {
                    transitionToSeat(actor, barChair, now);
                    return;
                }
            }
            if (roll < 88) {
                VenueSeat sofaSeat = findOpenSeat(false, true);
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
            VenueSeat anySeat = findOpenSeat(ThreadLocalRandom.current().nextBoolean(), true);
            if (anySeat != null) transitionToSeat(actor, anySeat, now);
            else transitionToDance(actor, false, now);
        } else {
            transitionToDance(actor, true, now);
        }
    }

    private void transitionToBarOrder(VenueActor actor, World w, long now) {
        double z = barMinZ + ThreadLocalRandom.current().nextDouble(Math.max(1.0, (barMaxZ - barMinZ) + 0.5));
        double y = NpcNavHelper.findWalkableY(w, barX, barY, (int) Math.floor(z), 2);
        Location dest = new Location(w, barX + 0.5, y, z);
        actor.state = AiState.WALKING_TO_BAR;
        actor.moveTarget = dest;
        actor.stateEndsAtMs = now + 18_000L;
        startMove(actor, dest, 1.05f);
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

        actor.state = seat.barChair ? AiState.SITTING_BAR : AiState.SITTING_SOFA;
        actor.stateEndsAtMs = now + 22_000L + ThreadLocalRandom.current().nextInt(18_000);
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
            if (other == actor || other.npc == null || !other.npc.isSpawned()) continue;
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
        Location dest = entryPoint != null ? entryPoint.clone() : danceFloorService.getFloorCenterLocation();
        actor.state = AiState.LEAVING_CLUB;
        actor.moveTarget = dest;
        actor.stateEndsAtMs = System.currentTimeMillis() + 14_000L;
        if (dest != null) startMove(actor, dest, 1.15f);
    }

    private void startMove(VenueActor actor, Location dest, float speed) {
        actor.lastProgressCheckMs = System.currentTimeMillis();
        actor.lastProgressLoc = actor.npc != null && actor.npc.isSpawned() && actor.npc.getEntity() != null
                ? actor.npc.getEntity().getLocation().clone() : null;
        if (actor.npc != null && actor.npc.isSpawned()) {
            NpcNavHelper.navigateSegmented(actor.npc, dest, speed);
        }
    }

    private @Nullable VenueSeat findOpenSeat(boolean preferBar, boolean allowFallback) {
        List<VenueSeat> primary = new ArrayList<>();
        List<VenueSeat> pairedSofa = new ArrayList<>();
        List<VenueSeat> secondary = new ArrayList<>();

        for (VenueSeat s : seats.values()) {
            if (s.claimedByActorId != null) continue;
            if (s.barChair == preferBar) {
                // Prioritize sitting next to someone already on a sofa for natural conversations!
                if (!s.barChair && s.partnerSeatId != null && seats.get(s.partnerSeatId) != null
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
            return pairedSofa.get(ThreadLocalRandom.current().nextInt(pairedSofa.size()));
        }
        if (!primary.isEmpty()) return primary.get(ThreadLocalRandom.current().nextInt(primary.size()));
        if (!secondary.isEmpty()) return secondary.get(ThreadLocalRandom.current().nextInt(secondary.size()));
        return null;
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
                    showBubble(ent, DANCE_DROP_REACTIONS.get(ThreadLocalRandom.current().nextInt(DANCE_DROP_REACTIONS.size())), 2200L);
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
                if (now >= b.expiresAtMs || b.display == null || !b.display.isValid()
                        || b.followEntity == null || !b.followEntity.isValid()) {
                    if (b.display != null && b.display.isValid()) {
                        try { b.display.remove(); } catch (Throwable ignored) {}
                    }
                    it.remove();
                    continue;
                }
                Location head = b.followEntity.getLocation().clone().add(0, 2.28, 0);
                b.display.teleport(head);
            }
        }

        if (enabled) {
            tickBouncersAndProximity(now);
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

            // Walking states: brisk terrain-aware stall guard
            if (actor.state == AiState.WALKING_TO_BAR || actor.state == AiState.WALKING_TO_SEAT
                    || actor.state == AiState.WALKING_TO_DANCE || actor.state == AiState.WALKING_TO_MINGLE
                    || actor.state == AiState.LEAVING_CLUB) {
                if (actor.moveTarget != null && cur.getWorld().equals(actor.moveTarget.getWorld())) {
                    double distSq = cur.distanceSquared(actor.moveTarget);
                    if (distSq > 2.2) {
                        if (!actor.npc.getNavigator().isNavigating()) {
                            NpcNavHelper.navigateSegmented(actor.npc, actor.moveTarget, 1.08f);
                        }
                        if (now - actor.lastProgressCheckMs >= 900L) {
                            if (actor.lastProgressLoc != null && cur.distanceSquared(actor.lastProgressLoc) < 0.08) {
                                NpcNavHelper.stepBriskToward(actor.npc, actor.moveTarget, 0.42);
                            }
                            actor.lastProgressCheckMs = now;
                            actor.lastProgressLoc = cur.clone();
                        }
                    }
                }
                continue;
            }

            // Dancing expression synced to beat!
            if (actor.state == AiState.DANCING_FLOOR || actor.state == AiState.DANCING_STAGE_CROWD) {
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

    private void showBubble(Entity entity, String rawMsg, long durationMs) {
        if (entity == null || !entity.isValid() || entity.getWorld() == null) return;
        Location at = entity.getLocation().clone().add(0, 2.28, 0);
        TextDisplay td = entity.getWorld().spawn(at, TextDisplay.class, d -> {
            d.text(ColorUtil.toComponent(rawMsg));
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setSeeThrough(false);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(140, 15, 10, 25));
            d.setViewRange(0.45f);
            d.setPersistent(false);
            d.addScoreboardTag(TAG_CLUB_BUBBLE);
        });
        activeBubbles.add(new ActiveBubble(td, entity, System.currentTimeMillis() + durationMs));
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
                if (b.display != null && b.display.isValid()) {
                    try { b.display.remove(); } catch (Throwable ignored) {}
                }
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
                if (npc.data().has(TAG_CLUB_AI_NPC) || npc.data().has(TAG_BOUNCER_NPC)) stale.add(npc);
            }
            for (NPC npc : stale) {
                try { npc.destroy(); } catch (Throwable ignored) {}
            }
        }
        for (ActiveBouncer b : activeBouncers.values()) {
            try { b.npc.destroy(); } catch (Throwable ignored) {}
        }
        activeBouncers.clear();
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
        registerClubTrouble(player, npc.getEntity().getLocation(), 1, actor.displayLabel());
    }

    public void registerClubTrouble(Player player, Location incidentLoc, int pointsToAdd, String victimName) {
        if (player == null || !player.isOnline()) return;
        long now = System.currentTimeMillis();
        TroubleState ts = playerTrouble.computeIfAbsent(player.getUniqueId(), k -> new TroubleState());
        if (now - ts.lastIncidentMs > 45_000L) {
            ts.points = 0;
        }
        ts.lastIncidentMs = now;
        ts.points += pointsToAdd;

        if (ts.points == 1) {
            String msg = GTA_TOUCH_WARNINGS_1.get(ThreadLocalRandom.current().nextInt(GTA_TOUCH_WARNINGS_1.size()));
            player.playSound(incidentLoc, Sound.ENTITY_VILLAGER_NO, 0.7f, 1.15f);
            spawnWitnessBubbleNear(incidentLoc, msg);
        } else if (ts.points == 2) {
            String msg = GTA_TOUCH_WARNINGS_2.get(ThreadLocalRandom.current().nextInt(GTA_TOUCH_WARNINGS_2.size()));
            player.playSound(incidentLoc, Sound.ENTITY_VILLAGER_NO, 0.9f, 0.9f);
            spawnWitnessBubbleNear(incidentLoc, msg);
            DCMessage.sendWarning(player, "&#FFFFFF" + victimName + " &#FDE047is glaring at you: stop bothering guests or Security steps in!");
        } else {
            spawnBouncerToEject(player, ts, incidentLoc);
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

    private void spawnBouncerToEject(Player target, TroubleState ts, Location incidentLoc) {
        if (activeBouncers.containsKey(target.getUniqueId())) return;
        World w = incidentLoc.getWorld();
        if (w == null) return;

        Location spawnLoc = entryPoint != null && entryPoint.getWorld() != null && entryPoint.getWorld().equals(w)
                ? entryPoint.clone()
                : incidentLoc.clone().add(4, 0, -4);
        spawnLoc.setY(NpcNavHelper.findWalkableY(w, spawnLoc.getBlockX(), spawnLoc.getBlockY(), spawnLoc.getBlockZ(), 3));

        String bName = ColorUtil.colorize("&4&lBouncer");
        NPC bouncer = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, bName);
        bouncer.data().setPersistent("temp_walker", true);
        bouncer.data().setPersistent("saving", false);
        bouncer.data().setPersistent(TAG_BOUNCER_NPC, target.getUniqueId().toString());
        bouncer.setProtected(true);
        try {
            SkinTrait st = bouncer.getOrAddTrait(SkinTrait.class);
            st.setShouldUpdateSkins(false);
            st.setSkinPersistent("bouncer_marcus", BOUNCER_SKIN_SIG, BOUNCER_SKIN_VALUE);
        } catch (Throwable ignored) {}

        bouncer.spawn(spawnLoc);
        SkinProcessor.hardenSpawnedCitizensSkin(bouncer, "bouncer_marcus", BOUNCER_SKIN_VALUE, BOUNCER_SKIN_SIG, null);
        NpcNavHelper.navigateSegmented(bouncer, target.getLocation(), 1.45f);
        if (bouncer.getEntity() != null) {
            showBubble(bouncer.getEntity(), "&#EF4444&lHey! You're DONE for tonight. Come with me!", 3000L);
        }
        DCMessage.sendWarning(target, "&#EF4444&lBouncer Marcus: &#FCA5A5Security's coming for you! Stay calm...");
        activeBouncers.put(target.getUniqueId(), new ActiveBouncer(bouncer, target.getUniqueId(), System.currentTimeMillis()));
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
                    Location floor = danceFloorService.getFloorCenterLocation();
                    if (floor != null && floor.getWorld().equals(w) && p.getLocation().distanceSquared(floor) <= 100.0) {
                        Location outside = kickPoint != null ? kickPoint : entryPoint;
                        if (outside != null) {
                            p.teleport(outside);
                            p.sendActionBar(ColorUtil.toComponent("&#EF4444✦ Bouncer: Cool off outside for a few seconds! ✦"));
                        }
                    }
                    continue;
                }
                if (p.isSneaking() && p.getLocation().distanceSquared(nLoc) <= 0.85 * 0.85) {
                    TroubleState st = playerTrouble.computeIfAbsent(p.getUniqueId(), k -> new TroubleState());
                    if (now - st.lastBumpCheckMs >= 3200L) {
                        st.lastBumpCheckMs = now;
                        registerClubTrouble(p, nLoc, 1, a.displayLabel());
                    }
                }
            }
        }

        // 2. Drive active chasing Bouncers
        for (UUID pid : new ArrayList<>(activeBouncers.keySet())) {
            ActiveBouncer b = activeBouncers.get(pid);
            if (b == null) continue;
            Player target = Bukkit.getPlayer(pid);
            if (target == null || !target.isOnline() || !b.npc.isSpawned() || b.npc.getEntity() == null) {
                try { b.npc.destroy(); } catch (Throwable ignored) {}
                activeBouncers.remove(pid);
                continue;
            }
            Location bLoc = b.npc.getEntity().getLocation();
            Location tLoc = target.getLocation();
            long elapsed = now - b.spawnedAtMs;

            if (!bLoc.getWorld().equals(tLoc.getWorld()) || bLoc.distanceSquared(tLoc) <= 6.2 || elapsed >= 5500L) {
                // Grab & Toss Player Outside!
                Location kickDest = kickPoint != null && kickPoint.getWorld() != null ? kickPoint.clone()
                        : (entryPoint != null ? entryPoint.clone() : bLoc.clone());
                target.getWorld().playSound(tLoc, Sound.ENTITY_IRON_GOLEM_ATTACK, 0.9f, 0.9f);
                target.getWorld().spawnParticle(Particle.CLOUD, tLoc.clone().add(0, 1.0, 0), 16, 0.4, 0.5, 0.4, 0.08);
                target.teleport(kickDest);
                target.setVelocity(new Vector(0, 0.28, -0.35));
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 3 * 20, 1, true, false, true));

                TroubleState ts = playerTrouble.computeIfAbsent(pid, k -> new TroubleState());
                ts.points = 0;
                ts.bouncedUntilMs = now + 20_000L;

                DCMessage.sendError(target, "Bouncer tossed you out of the club! Cool off for &#FFFFFF20s &#FCA5A5before coming back in.");
                try { b.npc.destroy(); } catch (Throwable ignored) {}
                activeBouncers.remove(pid);
            } else {
                NpcNavHelper.navigateSegmented(b.npc, tLoc, 1.48f);
                NpcNavHelper.stepBriskToward(b.npc, tLoc, 0.48);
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
                int barCount = (int) seats.values().stream().filter(s -> s.barChair).count();
                int sofaCount = seats.size() - barCount;
                DCMessage.sendInfo(sender, "Club Patron AI Status (&f" + worldName + " @ tick " + wTime + "&#BAE6FD):");
                DCMessage.sendHelp(sender, "Active NPCs: &#FFFFFF" + activeActors.size()
                        + " &8| Target Crowd: &#FACC15" + computeDesiredClientCount(w)
                        + " &8| Mode: &#EC4899" + crowdOverride.name());
                DCMessage.sendHelp(sender, "Discovered Seats: &#34D399" + barCount + " bar chairs &8| &#38BDF8" + sofaCount + " sofa slots");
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
            case "pause" -> {
                enabled = false;
                despawnAllAmbientClients();
                DCMessage.sendWarning(sender, "Club Patron AI paused.");
            }
            case "resume" -> {
                enabled = true;
                scanVenueSeats(false);
                DCMessage.sendGeneral(sender, "Club Patron AI resumed!");
            }
            case "reload" -> {
                despawnAllAmbientClients();
                loadConfig();
                scanVenueSeats(true);
                resolveMissingMojangSkinsAsync();
                DCMessage.sendGeneral(sender, "Reloaded &#FFFFFFEvents/casino_club_ai.yml&#0CBF93!");
            }
            default -> sendHelp(sender);
        }
        return true;
    }

    private void sendHelp(CommandSender sender) {
        DCMessage.sendHelp(sender, "Club Patron AI Commands:");
        DCMessage.sendHelp(sender, "&#FFFFFF/clubai status | scan | respawn | reload");
        DCMessage.sendHelp(sender, "&#FFFFFF/clubai crowd <auto|day|night> &#CBD5E1- Force daytime or peak-night crowd");
        DCMessage.sendHelp(sender, "&#FFFFFF/clubai setskin <patronId> <username> &#CBD5E1- Set patron skin");
        DCMessage.sendHelp(sender, "&#FFFFFF/clubai setentry | setkick | pause | resume");
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("dcessentials.admin") && !sender.isOp()) return Collections.emptyList();
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            return List.of("status", "scan", "crowd", "respawn", "setskin", "setentry", "setkick", "pause", "resume", "reload")
                    .stream().filter(s -> s.startsWith(p)).toList();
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
