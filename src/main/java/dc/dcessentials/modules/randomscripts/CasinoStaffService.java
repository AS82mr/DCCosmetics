package dc.dcessentials.modules.randomscripts;

import com.github.Shimado.vegasapi.VegasAPI;
import com.github.Shimado.vegasapi.interfaces.ISession;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.core.util.PluginPaths;
import dc.dcessentials.modules.randomscripts.gui.CasinoButlerGUI;
import dc.dcessentials.modules.npc.skin.SkinProcessor;
import dc.dcessentials.modules.npc.venue.NpcNavHelper;
import dc.dcessentials.modules.rng.listener.VegasHookHandler;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.DespawnReason;
import net.citizensnpcs.api.event.NPCLeftClickEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.trait.Trait;
import net.citizensnpcs.trait.LookClose;
import net.citizensnpcs.trait.SkinTrait;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Casino Floor & Table Staff Service ({@code Events/casino_staff.yml}).
 * <p>
 * Provides the admin Casino Butler Wand ({@code /casinobutler wand [table|standing]}) to convert
 * stationary Citizens NPCs into official Casino Staff with native nameplates disabled, standardized
 * 2-line Citizens holograms ({@code &6&lCasino Staff} + {@code &eClick to Interact!}), and varied
 * signed formal skins. Clicking any tagged NPC opens the Standard Butler Menu directly on the Chips tab,
 * while smart anti-spam proximity ticks detect nearby entrances, seated players, and live Vegas games.
 */
public class CasinoStaffService implements Listener {

    public enum StaffCategory {
        TABLE("Table Staff", "&#0CBF93"),
        VIP_TABLE("VIP Table Staff", "&#FACC15"),
        STANDING("Standing Staff", "&#38BDF8");

        private final String label;
        private final String hex;

        StaffCategory(String label, String hex) {
            this.label = label;
            this.hex = hex;
        }

        public String label() { return label; }
        public String hex() { return hex; }

        public boolean isTableRole() {
            return this == TABLE || this == VIP_TABLE;
        }

        public StaffCategory toggle() {
            return switch (this) {
                case TABLE -> VIP_TABLE;
                case VIP_TABLE -> STANDING;
                case STANDING -> TABLE;
            };
        }

        public static StaffCategory fromString(@Nullable String raw) {
            if (raw == null) return TABLE;
            String n = raw.trim().toUpperCase(Locale.ROOT).replace("-", "_");
            if (n.contains("VIP")) return VIP_TABLE;
            if (n.startsWith("STAND") || n.startsWith("GREET") || n.startsWith("NORMAL") || n.startsWith("ENTRANCE")) {
                return STANDING;
            }
            return TABLE;
        }
    }

    private record StaffSkin(String id, String label, String value, String signature) {}

    private static final class StaffNpcRecord {
        final int npcId;
        StaffCategory category;
        String skinId;
        long nextNpcBubbleAtMs = 0L;

        StaffNpcRecord(int npcId, StaffCategory category, String skinId) {
            this.npcId = npcId;
            this.category = category;
            this.skinId = skinId;
        }
    }

    private static final class ActiveBubble {
        final TextDisplay display;
        final int npcId;
        final long expiresAtMs;

        ActiveBubble(TextDisplay display, int npcId, long expiresAtMs) {
            this.display = display;
            this.npcId = npcId;
            this.expiresAtMs = expiresAtMs;
        }
    }

    public static final String TAG_CASINO_STAFF = "dce_casino_staff";
    public static final String TAG_CASINO_STAFF_SKIN = "dce_casino_staff_skin";
    public static final String TAG_STAFF_BUBBLE = "dce_casino_staff_bubble";

    private static final String HOLO_LINE_TOP = "&6&lCasino Staff";
    private static final String HOLO_LINE_BOTTOM = "&eClick to Interact!";

    private static final List<StaffSkin> FORMAL_SKINS = List.of(
            new StaffSkin(
                    "formal",
                    "Formal Gent",
                    "ewogICJ0aW1lc3RhbXAiIDogMTYzNTMzODIzMjc4NCwKICAicHJvZmlsZUlkIiA6ICIyYzEwNjRmY2Q5MTc0MjgyODRlM2JmN2ZhYTdlM2UxYSIsCiAgInByb2ZpbGVOYW1lIiA6ICJOYWVtZSIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS9hYjQxNWI0MDgzZTRjYTVhNDM1ZWNjNzliNTQ4YTJjOWY3OGYyMWMwM2VkOWM2NjVmNzE2ODRkMWZhZTZlZTVlIgogICAgfQogIH0KfQ==",
                    "wlwSaB9LTGW0VXYswtkUz3Zk/eBr79OWo8LQoBAmVyO016JbXcsYC4Hl7zV7OWByaK+uNdEmqv7Di7fwK3BmginZelJ0j2mnZl9mH00WtlPRWETJVquSG5jnkxgm2TvCmYR5X0WXlm4+qfZgwJ0aKSF0pKWokKBZepHiDdPFuPJhzWdVnmHpbNsUsHf78BTaxyfd8ELpSYMaudn0Odtl6qCRzX0DkeIE+m7QmVcpmqZFcGzjnDp0ZSEWzxS+zkQoxF6qBLLvl3DxROPeG0KBlb0su7Cc5/5myNqU03UXQKJNjh+x8Op+THgK8KgFSaAK5HEnhwoa/dtkNZaP1Bz8JcAwowhc5LKbuhH8ZEqvpgmWpIqw0meCXDsIk7uoB2IUOsdLGaUPPPnTgWTHIlE794wYgDL38fiAEG8azICPMtLSXlpfPX47NJH6y8TT2Vp+4UzD74ESOvSqTv23V2LTQsKnWFCnEa7t2HK6bx5JN9fnMfmyz1+n1eKKUqOxIVZonwTTtx1lY0cSAgkJ/FA06ORyq0r9E/NsRyS58Tn+wh9CQ82OOXbe+Iv97UNH8yooj5XEYjaWtel5gyZoUzdozz/Go/iyNW3zibhM4JSusumavrj4u1KiSwv1ol/oY70XXaBgf2i2Zqh5AiM7323i6EXgBeBqQd1Ox2Sy+FfMFmE="
            ),
            new StaffSkin(
                    "formal_girl",
                    "Formal Hostess",
                    "ewogICJ0aW1lc3RhbXAiIDogMTY0MTIzNjQ5MTIzNSwKICAicHJvZmlsZUlkIiA6ICIzZmM3ZmRmOTM5NjM0YzQxOTExOTliYTNmN2NjM2ZlZCIsCiAgInByb2ZpbGVOYW1lIiA6ICJZZWxlaGEiLAogICJzaWduYXR1cmVSZXF1aXJlZCIgOiB0cnVlLAogICJ0ZXh0dXJlcyIgOiB7CiAgICAiU0tJTiIgOiB7CiAgICAgICJ1cmwiIDogImh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZjA2NTM0NjlhZjQ5NGY2MTFkNDBlZjM0NWU1ZGIyZmE5NDgyMmFjMThlYzVmZDYwMGFhYTcxZDY4MmVhMDUyOCIsCiAgICAgICJtZXRhZGF0YSIgOiB7CiAgICAgICAgIm1vZGVsIiA6ICJzbGltIgogICAgICB9CiAgICB9CiAgfQp9",
                    "tRFRCFQUOco+mX1+C23gzfZ+vL8S9Lsux5wL9P3hKt6yxxbGMQeBwIkftkJQs2Yp75G2u1WqL0A1CszE7A4Ek2dNSNh8eZkygSAFh6TAT0Qza2AC53Eorg0vGR417X560TcUVgiZ1miev3rHDeKjvPBoEoBIYGf1fPT5jEGf/UfOUzIEuR9LQq7e+GGkiUG7RZKGb28gWf1b5NjYhayGc9hf7ffB2yQ4mHIVG+t5xkDOAT6tiiqraS3S+cCQ8uYq1oXu29fZDqEGuoqO2+4qnxPyRXGJ4GBaTgljBIRlMagE2WLezRFqbWVfTIBzuUz0jCQ4MhIpH3+az3pVB7CS66nX3CjPLn6Q5yFOS+2o9Z78TKHt39w599Hrr1mNZZ6omz1yActdZoe3sOrVSM8yiMAONqfgHXUaDYoIgCMD+AI2Kr4kx3SDtOhXaBgHMqA/at9u+O6xSBco7EcmaNyY1VjPUIDVer9OfW/Ix8Mc9evjZSIraNPZT/MvHsaihjmhk8yinEgqEl7DxjjSfxmWEANA0SGUpNWqobrLquIcK5tjSviIXfWN17cCc4F27ELvQyqaONmvPojYbg+rzygTj7Q1s6yXtD6NwAOHb/TGXbxKBgB0Auvx48yh9+Lteq83byfQJXhaE2lRF8G3VCQj2A7izt6E+Q+HgvnIpiquwq4="
            ),
            new StaffSkin(
                    "formal_suit",
                    "Formal Suit",
                    "ewogICJ0aW1lc3RhbXAiIDogMTYzNTI0NzEzNzYzNiwKICAicHJvZmlsZUlkIiA6ICIzM2ViZDMyYmIzMzk0YWQ5YWM2NzBjOTZjNTQ5YmE3ZSIsCiAgInByb2ZpbGVOYW1lIiA6ICJEYW5ub0JhbmFubm9YRCIsCiAgInNpZ25hdHVyZVJlcXVpcmVkIiA6IHRydWUsCiAgInRleHR1cmVzIiA6IHsKICAgICJTS0lOIiA6IHsKICAgICAgInVybCIgOiAiaHR0cDovL3RleHR1cmVzLm1pbmVjcmFmdC5uZXQvdGV4dHVyZS81ZWQ5NDBhNTQ0NDIwNjdhNjllNGY5ZmY3ODMzZTQ4Yzc2ZDIwNTdjZmI1NzA4Zjk0Nzg3ZDJjZmE5YzNhMzg2IgogICAgfQogIH0KfQ==",
                    "XM4HczvjSRhXR2zjmPInvXoA3+GtH1yGZRl+DsYVL+0tXSWfv04BYTorO6Llo9bCIRsLqI4W/khjGmMCgCdoS8fJ67QENvTFxLcBIxZ2Zpn9n6bRO2GR31g7wOY+g6RRYmRBO/AgS3kvOmIiDCRVvKvr08gTQcTvjQ0CAHJPk1zsRX/g5W6OKlNzipG/udtB3cRXrbQ8rCYozLOkrEKz7PNDNG9JQJWyZoQ1StKy0wxod+2g0k3M9gmgg4hEigmVMymm1NVJeqVTkfYYxnCqYYxSyntw8QaE3laaIPXWlLOb8TkGv8ET99CKXcxcZWYbfBlVXMfQj4LZGz4uIq/94u2mLIrooJmaeK1VZTuAWMbSzdnhpPRgTcLwBV75BsoB1r04Y0KpmKA+8IAy6zzQnw5nIoLJzuS1U6t7tLibAyWCLAT7Oq5Z2zXLtOXQciQH225B+3PvrAebXWJrwts1LR1NtsAk2aBCwP1wYvEfqvzGXJPHHlUdX/BfLxSjDIcyxtqpjYSX6GkH5kBIcndPxdEQhyj/H0fPx5OqhI5p7nJ/7iuuiaxvY2qznH5+rbfI9juhNIuB+1Ki7qONhRw6AA46Qn7+YY5N1XzqxN4/TylWgS4rhLXuOds3JBUMKEs0tDvCUkBaPR8557jq8nEm133znYhDhOCbvLBzQXbtpIE="
            )
    );

    private static final List<String> STANDING_GREETINGS = List.of(
            "&#FDE68AWelcome to Dragoncote Casino — may fortune favor you tonight!",
            "&#BAE6FDStep right in! Need fresh chips before hitting the tables?",
            "&#34D399The tables are heating up! Click me anytime to stock up on chips.",
            "&#FACC15Evening! Roulette, Blackjack, Slots — take your pick tonight.",
            "&#E2E8F0Good evening! Let me know if you need casino chips or a drink.",
            "&#FDE68AFeeling lucky? I've got fresh stacks of chips right here.",
            "&#BAE6FDWelcome in! Take a stroll and see which table calls your name.",
            "&#34D399Always a pleasure seeing you on the floor — enjoy the games!",
            "&#FACC15Looking to cash in or grab chips? Right-click me anytime.",
            "&#FBCFE8Tonight feels like a big win night — have fun out there!",
            "&#BAE6FDNeed a quick chip top-up before you sit down? Just tap me.",
            "&#FDE68AThe main floor's buzzing tonight — best of luck at the felt!"
    );

    private static final List<String> STANDING_VIP_GREETINGS = List.of(
            "&#FACC15Good evening, %title%! Ready for a big run tonight?",
            "&#FDE68AWelcome back to the floor, %title% — fresh chips whenever you need.",
            "&#34D399Delighted to see you tonight, %title%! May the tables treat you well."
    );

    private static final List<String> TABLE_SEATED_LINES = List.of(
            "&#34D399Make yourself comfortable — wishing you a lucky streak at this table!",
            "&#BAE6FDJust getting settled in? Tap me if you need more chips before dealing.",
            "&#FDE68AGot a great seat there — trust your gut on the next play!",
            "&#FACC15Here's to a hot table tonight — best of luck!",
            "&#E2E8F0Take your time sizing the bet — I'm right here if you need chips.",
            "&#34D399Good aura at this table tonight. Hope it pays out big!",
            "&#BAE6FDNeed a fresh stack or a drink while you play? Just click me.",
            "&#FDE68AChoose your stakes wisely — may the next round go your way!",
            "&#FACC15Lookin' sharp at the felt! Wishing you a clean sweep.",
            "&#FBCFE8Quiet focus wins big here — good luck on your first hand!"
    );

    private static final List<String> TABLE_ACTIVE_GAME_LINES = List.of(
            "&#FDE047Eyes on %game% — wishing you a huge hit this round!",
            "&#34D399Big moment in %game%! Trust your nerve and play it smart.",
            "&#BAE6FDGood luck on %game%! Tap me between rounds if you run low on chips.",
            "&#FACC15Clean play on %game% — may the odds break your way!",
            "&#FDE68AHolding steady in %game%? That next turn could be the one!",
            "&#FBCFE8Rooting for a clutch finish on %game% right here!",
            "&#34D399Nice pace on %game% — keep your cool and stack those chips!",
            "&#BAE6FDIn the zone on %game%! Let me know between hands if you need chips.",
            "&#FACC15That %game% table's been hot tonight — ride the wave!",
            "&#FDE047Don't blink now — wishing you the best outcome on %game%!"
    );

    private final DCCosmetics plugin;
    private final CasinoButlerService butlerService;
    private final @Nullable CasinoVipService vipService;
    private final File configFile;
    private FileConfiguration config;

    private final NamespacedKey keyWand;
    private final NamespacedKey keyWandMode;

    private final Map<Integer, StaffNpcRecord> staffByNpcId = new ConcurrentHashMap<>();
    private final Map<Integer, ActiveBubble> activeBubblesByNpc = new ConcurrentHashMap<>();

    // Multi-layered anti-spam trackers per player
    private final Map<UUID, Long> playerGlobalCooldownUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Long> playerClickDebounceUntil = new ConcurrentHashMap<>();
    private final Map<String, Long> playerNpcCooldownUntil = new ConcurrentHashMap<>(); // uuid:npcId
    private final Map<UUID, Integer> lastStandingNpcGreeted = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> lastGreetedInVegasGame = new ConcurrentHashMap<>();
    private final Map<UUID, Deque<String>> recentLinesByPlayer = new ConcurrentHashMap<>();

    private String lastPickedSkinId = "";
    private BukkitTask proximityTask;
    private BukkitTask bubbleTickTask;

    public CasinoStaffService(DCCosmetics plugin, CasinoButlerService butlerService, @Nullable CasinoVipService vipService) {
        this.plugin = plugin;
        this.butlerService = butlerService;
        this.vipService = vipService;
        this.configFile = PluginPaths.resolveConfigFile(plugin.getDataFolder(), PluginPaths.DIR_EVENTS, "casino_staff.yml");
        this.keyWand = new NamespacedKey(plugin, "casino_staff_wand");
        this.keyWandMode = new NamespacedKey(plugin, "casino_staff_wand_mode");
    }

    public void init() {
        purgeOrphanBubbles();
        loadConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskLater(plugin, this::reapplyRegisteredStaffNpcs, 60L);

        if (proximityTask != null) proximityTask.cancel();
        proximityTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSmartProximity, 20L, 20L);

        if (bubbleTickTask != null) bubbleTickTask.cancel();
        bubbleTickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickBubbles, 4L, 4L);

        plugin.getLogger().info("[CasinoStaff] Initialized with " + staffByNpcId.size() + " registered Casino Staff NPC(s).");
    }

    public void shutdown() {
        if (proximityTask != null) { proximityTask.cancel(); proximityTask = null; }
        if (bubbleTickTask != null) { bubbleTickTask.cancel(); bubbleTickTask = null; }
        clearAllBubbles();
        purgeOrphanBubbles();
        HandlerList.unregisterAll(this);
        playerGlobalCooldownUntil.clear();
        playerClickDebounceUntil.clear();
        playerNpcCooldownUntil.clear();
        lastStandingNpcGreeted.clear();
        lastGreetedInVegasGame.clear();
        recentLinesByPlayer.clear();
    }

    public void loadConfig() {
        if (!configFile.exists()) {
            saveConfig();
        }
        config = YamlConfiguration.loadConfiguration(configFile);
        staffByNpcId.clear();
        ConfigurationSection sec = config.getConfigurationSection("staff-npcs");
        if (sec != null) {
            for (String rawId : sec.getKeys(false)) {
                try {
                    int npcId = Integer.parseInt(rawId);
                    ConfigurationSection s = sec.getConfigurationSection(rawId);
                    if (s == null) continue;
                    StaffCategory cat = StaffCategory.fromString(s.getString("category", "TABLE"));
                    String skinId = s.getString("skin", "formal");
                    staffByNpcId.put(npcId, new StaffNpcRecord(npcId, cat, skinId));
                } catch (NumberFormatException ignored) {}
            }
        }
    }

    private void saveConfig() {
        configFile.getParentFile().mkdirs();
        YamlConfiguration yml = new YamlConfiguration();
        for (StaffNpcRecord rec : staffByNpcId.values()) {
            String base = "staff-npcs." + rec.npcId;
            yml.set(base + ".category", rec.category.name());
            yml.set(base + ".skin", rec.skinId);
        }
        try {
            yml.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[CasinoStaff] Failed saving Events/casino_staff.yml: " + e.getMessage());
        }
    }

    public void reapplyRegisteredStaffNpcs() {
        if (CitizensAPI.getPlugin() == null || !CitizensAPI.hasImplementation()) return;
        for (StaffNpcRecord rec : staffByNpcId.values()) {
            NPC npc = CitizensAPI.getNPCRegistry().getById(rec.npcId);
            if (npc == null) continue;
            StaffSkin skin = resolveSkinById(rec.skinId);
            applyStaffAppearance(npc, rec.category, skin, false);
        }
    }

    // =========================================================================
    // Casino Butler Wand Creation & Mode Handling
    // =========================================================================

    public void giveWand(Player player, StaffCategory initialMode) {
        ItemStack wand = buildWandItem(initialMode);
        Map<Integer, ItemStack> left = player.getInventory().addItem(wand);
        if (!left.isEmpty()) {
            player.getWorld().dropItemNaturally(player.getLocation(), wand);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.25f);
        DCMessage.sendGeneral(player, "Given &#FACC15&lCasino Butler Wand &#0CBF93(Mode: "
                + initialMode.hex() + initialMode.label() + "&#0CBF93).");
        DCMessage.sendHelp(player, "&#FFFFFFClick NPC: &#CBD5E1Apply Staff | &#FFFFFFRight-Click Air: &#CBD5E1Cycle Table / VIP Table / Standing | &#FFFFFFShift+Left-Click NPC: &#CBD5E1Unbind");
    }

    private ItemStack buildWandItem(StaffCategory mode) {
        ItemStack stack = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toComponent("&#FACC15&lCasino Butler Wand &8(" + mode.hex() + mode.label() + "&8)"));
            meta.lore(List.of(
                    ColorUtil.toComponent(" "),
                    ColorUtil.toComponent("&7┃ Mode: " + mode.hex() + mode.label()),
                    ColorUtil.toComponent("&f┃ &7Left/Right-Click NPC to convert into Casino Staff"),
                    ColorUtil.toComponent("&f┃ &7Right-Click Air to cycle &#0CBF93Table &7/ &#FACC15VIP Table &7/ &#38BDF8Standing"),
                    ColorUtil.toComponent("&f┃ &7Shift+Left-Click NPC to remove staff tag")
            ));
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            meta.getPersistentDataContainer().set(keyWand, PersistentDataType.BYTE, (byte) 1);
            meta.getPersistentDataContainer().set(keyWandMode, PersistentDataType.STRING, mode.name());
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private boolean isWand(@Nullable ItemStack item) {
        if (item == null || item.getType() != Material.BLAZE_ROD || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(keyWand, PersistentDataType.BYTE);
    }

    private StaffCategory getWandMode(ItemStack item) {
        if (!isWand(item)) return StaffCategory.TABLE;
        String raw = item.getItemMeta().getPersistentDataContainer().get(keyWandMode, PersistentDataType.STRING);
        return StaffCategory.fromString(raw);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWandInteractAir(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action act = event.getAction();
        if (act != Action.RIGHT_CLICK_AIR && act != Action.RIGHT_CLICK_BLOCK) return;
        Player p = event.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!isWand(hand)) return;
        if (!p.hasPermission("dcessentials.admin") && !p.isOp()) return;

        // If right-clicking air (or non-NPC block), toggle category cleanly
        event.setCancelled(true);
        StaffCategory next = getWandMode(hand).toggle();
        p.getInventory().setItemInMainHand(buildWandItem(next));
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, next == StaffCategory.TABLE ? 1.25f : 0.95f);
        p.sendActionBar(ColorUtil.toComponent("&#FACC15✦ Casino Wand Mode: " + next.hex() + next.label() + " &#FACC15✦"));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpcRightClick(NPCRightClickEvent event) {
        handleNpcClick(event.getClicker(), event.getNPC(), false, event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpcLeftClick(NPCLeftClickEvent event) {
        handleNpcClick(event.getClicker(), event.getNPC(), true, event);
    }

    private void handleNpcClick(Player player, NPC npc, boolean leftClick, org.bukkit.event.Cancellable event) {
        if (player == null || npc == null) return;
        ItemStack hand = player.getInventory().getItemInMainHand();

        // 1. Admin clicking an NPC with the Casino Butler Wand
        if (isWand(hand) && (player.hasPermission("dcessentials.admin") || player.isOp())) {
            event.setCancelled(true);
            if (isTransientServiceNpc(npc)) {
                DCMessage.sendError(player, "That NPC is an autonomous temp performer/patron — only use the wand on permanent Citizens NPCs.");
                return;
            }
            if (leftClick && player.isSneaking()) {
                unbindStaffNpc(player, npc);
                return;
            }
            StaffCategory mode = getWandMode(hand);
            convertNpcWithWand(player, npc, mode);
            return;
        }

        // 2. Player interacting with a registered Casino Staff NPC -> open Butler Menu on CHIPS tab
        StaffNpcRecord rec = resolveStaffRecord(npc);
        if (rec == null) return;
        event.setCancelled(true);

        long now = System.currentTimeMillis();
        long until = playerClickDebounceUntil.getOrDefault(player.getUniqueId(), 0L);
        if (now < until) return;
        playerClickDebounceUntil.put(player.getUniqueId(), now + 350L);

        if (rec.category == StaffCategory.VIP_TABLE && vipService != null && !vipService.isAuthorized(player)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 0.95f);
            DCMessage.sendWarning(player, "High-stakes VIP Table Chips are reserved exclusively for &#FACC15VIP Casino Pass &#FDE047guests.");
            return;
        }

        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
        NpcNavHelper.lookAt(npc, player.getEyeLocation());

        final CasinoButlerService.Section targetSec = (rec.category == StaffCategory.VIP_TABLE)
                ? CasinoButlerService.Section.VIP
                : CasinoButlerService.Section.STANDARD;
        int chipsIdx = CasinoButlerService.getCategoriesForSection(targetSec)
                .indexOf(CasinoButlerService.CategoryType.CHIPS);
        final int tabIndex = Math.max(0, chipsIdx);

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                CasinoButlerGUI.openPreview(butlerService, player, targetSec, tabIndex);
            }
        });
    }

    private boolean isTransientServiceNpc(NPC npc) {
        return npc.data().has("temp_walker")
                || npc.data().has(CasinoCatwalkService.TAG_CATWALK_NPC)
                || npc.data().has(CasinoClubAiService.TAG_CLUB_AI_NPC)
                || npc.data().has(CasinoClubAiService.TAG_BOUNCER_NPC)
                || npc.data().has("dce_club_dancer")
                || npc.data().has("dce_butler_npc");
    }

    private void convertNpcWithWand(Player admin, NPC npc, StaffCategory mode) {
        StaffSkin chosenSkin = pickRandomFormalSkin();
        StaffNpcRecord rec = new StaffNpcRecord(npc.getId(), mode, chosenSkin.id());
        staffByNpcId.put(npc.getId(), rec);
        saveConfig();

        applyStaffAppearance(npc, mode, chosenSkin, true);

        admin.playSound(admin.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 1.35f);
        DCMessage.sendGeneral(admin, "Converted NPC &#FFFFFF#" + npc.getId() + " &#0CBF93into "
                + mode.hex() + mode.label() + " &#0CBF93(Skin: &#FFFFFF" + chosenSkin.label() + "&#0CBF93, Nameplate OFF, 2-line Hologram set).");
    }

    private void unbindStaffNpc(Player admin, NPC npc) {
        boolean existed = staffByNpcId.remove(npc.getId()) != null || npc.data().has(TAG_CASINO_STAFF);
        npc.data().remove(TAG_CASINO_STAFF);
        npc.data().remove(TAG_CASINO_STAFF_SKIN);
        saveConfig();
        removeBubbleForNpc(npc.getId());
        if (existed) {
            admin.playSound(admin.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.9f);
            DCMessage.sendWarning(admin, "Unbound Casino Staff role from NPC &#FFFFFF#" + npc.getId() + "&#FDE047.");
        } else {
            DCMessage.sendInfo(admin, "NPC &#FFFFFF#" + npc.getId() + " &#BAE6FDwas not bound as Casino Staff.");
        }
    }

    private void applyStaffAppearance(NPC npc, StaffCategory mode, StaffSkin skin, boolean refreshSpawn) {
        npc.data().setPersistent(TAG_CASINO_STAFF, mode.name());
        npc.data().setPersistent(TAG_CASINO_STAFF_SKIN, skin.id());

        // Turn off native player nameplate so only our 2-line Citizens hologram renders
        npc.data().setPersistent(NPC.Metadata.NAMEPLATE_VISIBLE, false);
        npc.data().setPersistent("nameplate-visible", false);
        if (npc.getEntity() != null) {
            try { npc.getEntity().setCustomNameVisible(false); } catch (Throwable ignored) {}
        }

        // Clear all existing Citizens holograms & add the exact 2 lines (index 0 = bottom, index 1 = top)
        setCitizensHologramLines(npc, List.of(HOLO_LINE_BOTTOM, HOLO_LINE_TOP));

        // Apply selected formal skin persistently
        try {
            SkinTrait st = npc.getOrAddTrait(SkinTrait.class);
            st.setShouldUpdateSkins(false);
            st.setSkinPersistent("cstaff_" + skin.id(), skin.signature(), skin.value());
        } catch (Throwable ignored) {}

        try {
            LookClose lc = npc.getOrAddTrait(LookClose.class);
            lc.lookClose(true);
            lc.setRange(5.5);
        } catch (Throwable ignored) {}

        if (refreshSpawn && npc.isSpawned() && npc.getEntity() != null) {
            Location exact = npc.getEntity().getLocation().clone();
            try {
                npc.despawn(DespawnReason.PENDING_RESPAWN);
                npc.spawn(exact);
            } catch (Throwable ignored) {}
            SkinProcessor.hardenSpawnedCitizensSkin(npc, "cstaff_" + skin.id(), skin.value(), skin.signature(), null);
            setCitizensHologramLines(npc, List.of(HOLO_LINE_BOTTOM, HOLO_LINE_TOP));
        } else if (npc.isSpawned()) {
            SkinProcessor.hardenSpawnedCitizensSkin(npc, "cstaff_" + skin.id(), skin.value(), skin.signature(), null);
        }
    }

    @SuppressWarnings("unchecked")
    private void setCitizensHologramLines(NPC npc, List<String> linesBottomUp) {
        try {
            Class<?> holoClass = null;
            try {
                holoClass = Class.forName("net.citizensnpcs.trait.HologramTrait");
            } catch (ClassNotFoundException ignored) {}
            if (holoClass == null) {
                holoClass = CitizensAPI.getTraitFactory().getTraitClass("hologramtrait");
            }
            if (holoClass == null || !Trait.class.isAssignableFrom(holoClass)) return;

            Trait trait = npc.getOrAddTrait((Class<? extends Trait>) holoClass);
            try {
                Method clear = holoClass.getMethod("clear");
                clear.invoke(trait);
            } catch (NoSuchMethodException e) {
                try {
                    Method getLines = holoClass.getMethod("getLines");
                    Object list = getLines.invoke(trait);
                    if (list instanceof Collection<?> col) col.clear();
                } catch (Throwable ignored) {}
            }

            Method addLine = holoClass.getMethod("addLine", String.class);
            for (String line : linesBottomUp) {
                addLine.invoke(trait, line);
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[CasinoStaff] Could not set HologramTrait lines on NPC #" + npc.getId() + ": " + t.getMessage());
        }
    }

    private StaffSkin pickRandomFormalSkin() {
        List<StaffSkin> pool = new ArrayList<>(FORMAL_SKINS);
        if (pool.size() > 1 && !lastPickedSkinId.isBlank()) {
            pool.removeIf(s -> s.id().equals(lastPickedSkinId));
        }
        StaffSkin chosen = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        lastPickedSkinId = chosen.id();
        return chosen;
    }

    private StaffSkin resolveSkinById(@Nullable String id) {
        if (id != null) {
            for (StaffSkin s : FORMAL_SKINS) {
                if (s.id().equalsIgnoreCase(id)) return s;
            }
        }
        return FORMAL_SKINS.get(0);
    }

    private @Nullable StaffNpcRecord resolveStaffRecord(NPC npc) {
        if (npc == null) return null;
        StaffNpcRecord rec = staffByNpcId.get(npc.getId());
        if (rec != null) return rec;
        if (npc.data().has(TAG_CASINO_STAFF)) {
            StaffCategory cat = StaffCategory.fromString(String.valueOf(npc.data().get(TAG_CASINO_STAFF)));
            String sk = npc.data().has(TAG_CASINO_STAFF_SKIN) ? String.valueOf(npc.data().get(TAG_CASINO_STAFF_SKIN)) : "formal";
            rec = new StaffNpcRecord(npc.getId(), cat, sk);
            staffByNpcId.put(npc.getId(), rec);
            return rec;
        }
        return null;
    }

    // =========================================================================
    // Smart Vegas/Seat-Aware Proximity Speech (Strict Zero-Spam)
    // =========================================================================

    private void tickSmartProximity() {
        if (staffByNpcId.isEmpty() || CitizensAPI.getPlugin() == null || !CitizensAPI.hasImplementation()) return;
        long now = System.currentTimeMillis();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.getGameMode() == GameMode.SPECTATOR) continue;
            UUID uid = player.getUniqueId();

            // Global per-player cooldown prevents clustered NPCs from ever spamming together
            if (now < playerGlobalCooldownUntil.getOrDefault(uid, 0L)) continue;

            Location pLoc = player.getLocation();
            World pw = pLoc.getWorld();
            if (pw == null) continue;

            boolean seated = player.isInsideVehicle();
            String activeVegasGame = resolveActiveVegasGame(player);
            boolean inVegas = activeVegasGame != null;

            // Find the single closest eligible staff NPC matching the player's current context
            StaffNpcRecord bestRec = null;
            NPC bestNpc = null;
            double bestDistSq = Double.MAX_VALUE;

            for (StaffNpcRecord rec : staffByNpcId.values()) {
                if (now < rec.nextNpcBubbleAtMs || activeBubblesByNpc.containsKey(rec.npcId)) continue;

                NPC npc = CitizensAPI.getNPCRegistry().getById(rec.npcId);
                if (npc == null || !npc.isSpawned() || npc.getEntity() == null) continue;
                Location nLoc = npc.getEntity().getLocation();
                if (!pw.equals(nLoc.getWorld())) continue;

                double distSq = pLoc.distanceSquared(nLoc);

                if (rec.category.isTableRole()) {
                    // Table & VIP Table Staff only engage guests seated at a table or actively playing Vegas
                    if (!seated && !inVegas) continue;
                    double maxRangeSq = inVegas ? (5.4 * 5.4) : (4.8 * 4.8);
                    if (distSq > maxRangeSq) continue;

                    String pairKey = uid + ":" + rec.npcId;
                    boolean gameStateJustStarted = inVegas && !lastGreetedInVegasGame.getOrDefault(uid, false);
                    if (!gameStateJustStarted && now < playerNpcCooldownUntil.getOrDefault(pairKey, 0L)) continue;
                } else {
                    // Standing Staff greet arriving/walking guests, never interrupting seated table players
                    if (seated || inVegas) continue;
                    if (distSq > (4.1 * 4.1)) continue;

                    Integer lastStanding = lastStandingNpcGreeted.get(uid);
                    String pairKey = uid + ":" + rec.npcId;
                    if (lastStanding != null && lastStanding == rec.npcId && now < playerNpcCooldownUntil.getOrDefault(pairKey, 0L)) {
                        continue;
                    }
                    if (now < playerNpcCooldownUntil.getOrDefault(pairKey, 0L)) continue;
                }

                if (distSq < bestDistSq) {
                    bestDistSq = distSq;
                    bestRec = rec;
                    bestNpc = npc;
                }
            }

            if (bestRec == null || bestNpc == null || bestNpc.getEntity() == null) continue;

            // Choose context-appropriate non-repetitive message
            String msg;
            if (bestRec.category.isTableRole()) {
                if (bestRec.category == StaffCategory.VIP_TABLE && vipService != null && vipService.isAuthorized(player)) {
                    String title = butlerService.resolveHonorificWord(player);
                    List<String> vipPool = new ArrayList<>(inVegas ? TABLE_ACTIVE_GAME_LINES : TABLE_SEATED_LINES);
                    vipPool.add(inVegas
                            ? "&#FACC15High-roller energy on %game%, " + title + " — wishing you a massive payout!"
                            : "&#FACC15Right at your VIP table, " + title + " — click me for high-limit chips!");
                    msg = pickUniqueLine(uid, vipPool).replace("%game%", activeVegasGame != null ? activeVegasGame : "the table");
                } else if (inVegas) {
                    msg = pickUniqueLine(uid, TABLE_ACTIVE_GAME_LINES).replace("%game%", activeVegasGame);
                } else {
                    msg = pickUniqueLine(uid, TABLE_SEATED_LINES);
                }
                playerGlobalCooldownUntil.put(uid, now + 22_000L);
                playerNpcCooldownUntil.put(uid + ":" + bestRec.npcId, now + 38_000L);
                lastGreetedInVegasGame.put(uid, inVegas);
            } else {
                boolean isVip = vipService != null && vipService.isAuthorized(player);
                List<String> pool = new ArrayList<>(STANDING_GREETINGS);
                if (isVip) {
                    String title = butlerService.resolveHonorificWord(player);
                    for (String v : STANDING_VIP_GREETINGS) {
                        pool.add(v.replace("%title%", title));
                    }
                }
                msg = pickUniqueLine(uid, pool);
                playerGlobalCooldownUntil.put(uid, now + 18_000L);
                playerNpcCooldownUntil.put(uid + ":" + bestRec.npcId, now + 45_000L);
                lastStandingNpcGreeted.put(uid, bestRec.npcId);
                lastGreetedInVegasGame.put(uid, false);
            }

            bestRec.nextNpcBubbleAtMs = now + 12_000L;
            NpcNavHelper.lookAt(bestNpc, player.getEyeLocation());
            spawnBubbleAboveNpc(bestRec.npcId, bestNpc.getEntity(), msg, 3200L);
        }
    }

    private @Nullable String resolveActiveVegasGame(Player player) {
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Vegas")) {
                var invSess = VegasAPI.getInvSession();
                if (invSess != null) {
                    ISession<?> sess = invSess.getSession(player);
                    if (sess != null && (sess.getOpenedGame() != null || sess.getCasinoTable() != null || sess.getTableGame() != null)) {
                        String rawName = sess.getTableGame();
                        if ((rawName == null || rawName.isBlank()) && sess.getOpenedGame() != null) {
                            rawName = sess.getOpenedGame().getModeName();
                        }
                        return formatVegasGameName(rawName);
                    }
                }
            }
        } catch (Throwable ignored) {}

        if (VegasHookHandler.wasRecentlyHookTriggered(player.getUniqueId(), 25_000L)) {
            return "your game";
        }
        return null;
    }

    private String formatVegasGameName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return "the table";
        String clean = raw.replace('_', ' ').replace('-', ' ').trim();
        if (clean.isEmpty()) return "the table";
        String[] parts = clean.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String w = parts[i];
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0)))
              .append(w.length() > 1 ? w.substring(1).toLowerCase(Locale.ROOT) : "");
        }
        return sb.toString();
    }

    private String pickUniqueLine(UUID uid, List<String> pool) {
        Deque<String> history = recentLinesByPlayer.computeIfAbsent(uid, k -> new ArrayDeque<>());
        List<String> fresh = new ArrayList<>();
        for (String line : pool) {
            if (!history.contains(line)) fresh.add(line);
        }
        List<String> source = fresh.isEmpty() ? pool : fresh;
        String picked = source.get(ThreadLocalRandom.current().nextInt(source.size()));
        history.addLast(picked);
        while (history.size() > 6) {
            history.removeFirst();
        }
        return picked;
    }

    private void spawnBubbleAboveNpc(int npcId, Entity ent, String msg, long durationMs) {
        if (ent == null || !ent.isValid() || ent.getWorld() == null) return;
        removeBubbleForNpc(npcId);
        Location at = ent.getLocation().clone().add(0, 2.75, 0);
        TextDisplay td = ent.getWorld().spawn(at, TextDisplay.class, d -> {
            d.text(ColorUtil.toComponent(msg));
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setSeeThrough(false);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(135, 18, 12, 8));
            d.setViewRange(0.45f);
            d.setPersistent(false);
            d.addScoreboardTag(TAG_STAFF_BUBBLE);
        });
        activeBubblesByNpc.put(npcId, new ActiveBubble(td, npcId, System.currentTimeMillis() + durationMs));
    }

    private void tickBubbles() {
        if (activeBubblesByNpc.isEmpty()) return;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<Integer, ActiveBubble>> it = activeBubblesByNpc.entrySet().iterator();
        while (it.hasNext()) {
            ActiveBubble b = it.next().getValue();
            NPC npc = (CitizensAPI.getPlugin() != null && CitizensAPI.hasImplementation())
                    ? CitizensAPI.getNPCRegistry().getById(b.npcId) : null;
            if (now >= b.expiresAtMs || b.display == null || !b.display.isValid()
                    || npc == null || !npc.isSpawned() || npc.getEntity() == null) {
                if (b.display != null && b.display.isValid()) {
                    try { b.display.remove(); } catch (Throwable ignored) {}
                }
                it.remove();
                continue;
            }
            b.display.teleport(npc.getEntity().getLocation().clone().add(0, 2.75, 0));
        }
    }

    private void removeBubbleForNpc(int npcId) {
        ActiveBubble old = activeBubblesByNpc.remove(npcId);
        if (old != null && old.display != null && old.display.isValid()) {
            try { old.display.remove(); } catch (Throwable ignored) {}
        }
    }

    private void clearAllBubbles() {
        for (ActiveBubble b : activeBubblesByNpc.values()) {
            if (b.display != null && b.display.isValid()) {
                try { b.display.remove(); } catch (Throwable ignored) {}
            }
        }
        activeBubblesByNpc.clear();
    }

    private void purgeOrphanBubbles() {
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getScoreboardTags().contains(TAG_STAFF_BUBBLE)) {
                    try { e.remove(); } catch (Throwable ignored) {}
                }
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        playerGlobalCooldownUntil.remove(uid);
        playerClickDebounceUntil.remove(uid);
        lastStandingNpcGreeted.remove(uid);
        lastGreetedInVegasGame.remove(uid);
        recentLinesByPlayer.remove(uid);
        String prefix = uid + ":";
        playerNpcCooldownUntil.keySet().removeIf(k -> k.startsWith(prefix));
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        for (Entity e : event.getChunk().getEntities()) {
            if (e.getScoreboardTags().contains(TAG_STAFF_BUBBLE)) {
                e.remove();
            }
        }
    }

    public int getRegisteredCount() {
        return staffByNpcId.size();
    }
}
