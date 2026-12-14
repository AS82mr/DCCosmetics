package dc.dcessentials.modules.randomscripts;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.util.HeadUtil;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.IngredientPurity;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.npc.skin.SkinProcessor;
import dc.dcessentials.modules.npc.venue.NpcNavHelper;
import dc.dcessentials.modules.randomscripts.SlumsTrustStore.TrustTier;
import dc.dcessentials.modules.randomscripts.SlumsUnderworldProfiles.BountyArchetype;
import dc.dcessentials.modules.randomscripts.SlumsUnderworldProfiles.BountyContractSpec;
import dc.dcessentials.modules.randomscripts.SlumsUnderworldProfiles.BountyKind;
import dc.dcessentials.modules.randomscripts.SlumsUnderworldProfiles.RolledSmugglerOffer;
import dc.dcessentials.modules.randomscripts.SlumsUnderworldProfiles.SmugglerArchetype;
import dc.dcessentials.modules.randomscripts.SlumsWorldService.*;
import com.ticxo.modelengine.api.model.ModeledEntity;
import com.ticxo.modelengine.api.nms.entity.wrapper.LookController;
import com.ticxo.modelengine.api.nms.entity.wrapper.MoveController;
import com.ticxo.modelengine.api.nms.entity.wrapper.MovementOverride;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.NPCLeftClickEvent;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.trait.trait.Equipment;
import net.citizensnpcs.trait.LookClose;
import net.citizensnpcs.trait.SkinTrait;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Allay;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Phase 3 LowerCity Slums Operations Engine ({@code slums/operations.yml}):
 * <ul>
 *     <li><b>Live Two-Way Rotating Black Market Portals:</b> Street doorway shimmer &harr; static backroom exit loop.</li>
 *     <li><b>Smuggler Network:</b> Contraband commissions (GemShop-framed GUI), Street Trust discounts/risk reduction, verified Dead-Drop crates vs Spaceport Impoundment.</li>
 *     <li><b>Planned Imperial Port Heist:</b> Permanent {@code CRIMSON_MINION} Dock Sentinels (independent of Street March) with vision cones, EMP/manual Dock Alarm sabotage, timed Cargo Lock-Breach, and Escape extraction.</li>
 * </ul>
 */
public class SlumsOperationsService implements Listener {

    private static final String TAG_PORT_GUARD = "dce_slums_port_sentinel";
    private static final String TAG_SMUGGLER_NPC = "dce_slums_smuggler_npc";
    private static final String TAG_BOUNTY_NPC = "dce_slums_bounty_npc";

    public enum SlumsRoleType {
        SMUGGLER("Smuggler", "&#FBBF24"),
        BOUNTY("Bounty Hunter", "&#EF4444");
        final String label;
        final String hex;
        SlumsRoleType(String label, String hex) { this.label = label; this.hex = hex; }
    }

    private static final String CRIMSON_SKIN_VAL =
            "ewogICJ0aW1lc3RhbXAiIDogMTY3OTIzMjUzNTgwOSwKICAicHJvZmlsZUlkIiA6ICJkMWYxODM4YjRlMTU0NTk0OGQwMjUwNzNkMzhjNWNjNiIsCiAgInByb2ZpbGVOYW1lIiA6ICJadWthWnVrYW1pIiwKICAic2lnbmF0dXJlUmVxdWlyZWQiIDogdHJ1ZSwKICAidGV4dHVyZXMiIDogewogICAgIlNLSU4iIDogewogICAgICAidXJsIiA6ICJodHRwOi8vdGV4dHVyZXMubWluZWNyYWZ0Lm5ldC90ZXh0dXJlL2RkNjU0NmQ0NjcwYThhYWEyYWE5MDhlNjljYmE3ZWZiMWFiNzRkYTBlNTEyZDE0YWI5NDdmMmQ1OWFlZmFhY2UiCiAgICB9CiAgfQp9";
    private static final String CRIMSON_SKIN_SIG =
            "Cp+QBCsHpB60wJONBWaK0D+mCurghb1uRvdgM5CK71sZ6g1mD7cuSXXnyGqSgM++w+wWkepcSXmZyuo2zE5OpPSgHITFSWuc2INZUEu0WjEPRu0P7pH4adFW/+L/eUrTiukVXppACwjaCOMt3f/vo154qHcJals5EyMQi3aPBGD9mE4Wp71WAf/AUE0DcPpEsCgJtJTGrhfHvSU56AMfUM454WuATlmvs3zLzSZZEM98trd1ItR8NP0/XDKHQInuNCS9Bt2UVNcXgPf+fY9jBnkhvFaBrMwINpnxuFtrJDZ+VFHb0W8T1SUjUQK2muEhAaTHIo0Z+xCN8InqIhlxZ9slhoY/nuv5EWFVmAFl97dGaW0am6frZUOlrb6nDgPUfMUOmcqAwaF5i/7Ymp3eRVV1NSna3pGPJ09uhADhu/312GHcuyMnPMv/+/Q0Ker+bJUQDsjHv3nlIMRFXghQSNFuUJnV12hvu3SgT+UmQhiD0DPUWNsSE429Aqqo9QrgEZ3D073xT0AFq3juxOgb4gDWAlJYlj9QS9TX28iitveFZfl5+qhP8RI+TCTUxXC3QGTUx6wwp4IIuQ9x5nXKK44Lshxc/1WJ0T3N0Inc7sRspyRZc/ZyXG2JCnEQVKwklX0xatlweNLELqa1N5oSjvpbwjxbjcrKHJLu+wbEHgU=";

    public record SmugglerOffer(String id, String itemId, int amount, double price, int baseRiskPct, String label) {}
    public record PortGuardPost(String id, String world, double x, double y, double z, float yaw, double patrolRadius) {}
    public record PortCargoStash(String id, String world, int x, int y, int z, String landmarkLabel) {}
    public record PortAlarmRelay(String id, String world, int x, int y, int z) {}

    public enum ContractState { TRANSIT, READY_DEADDROP, IMPOUNDED_PORT, ESCAPING_PORT }

    private static final class ActiveContract {
        final UUID playerId;
        final SmugglerOffer offer;
        final long transitDurationMs;
        ContractState state;
        long resolvesAtMs;
        @Nullable DeadDropEntry deadDrop;
        @Nullable PortCargoStash cargoStash;
        long lockStartAtMs = 0L;
        long lockDurationMs = 3500L;
        @Nullable Location lockOrigin;
        @Nullable BossBar hudBar;

        ActiveContract(UUID playerId, SmugglerOffer offer, long transitDurationMs, ContractState state, long resolvesAtMs) {
            this.playerId = playerId;
            this.offer = offer;
            this.transitDurationMs = Math.max(5000L, transitDurationMs);
            this.state = state;
            this.resolvesAtMs = resolvesAtMs;
        }
    }

    private static final class ActiveBounty {
        final UUID playerId;
        final BountyContractSpec spec;
        int progress = 0;
        @Nullable BossBar hudBar;

        ActiveBounty(UUID playerId, BountyContractSpec spec) {
            this.playerId = playerId;
            this.spec = spec;
        }
    }

    private static final class LiveDockSentinel {
        final PortGuardPost post;
        @Nullable NPC npc;
        double hp = 45.0;
        long respawnAtMs = 0L;
        long nextAttackAtMs = 0L;
        long alertUntilMs = 0L;
        @Nullable UUID chaseTarget;
        double paceAngle = 0.0;

        LiveDockSentinel(PortGuardPost post) {
            this.post = post;
            this.paceAngle = ThreadLocalRandom.current().nextDouble(0, Math.PI * 2);
        }
    }

    private final DCCosmetics plugin;
    private final SlumsWorldService worldService;
    private final SlumsTrustStore trustStore;
    private final File configFile;

    private final List<SmugglerOffer> offers = new ArrayList<>();
    private final Map<Integer, String> smugglerNpcProfiles = new ConcurrentHashMap<>();
    private final Map<Integer, String> bountyNpcProfiles = new ConcurrentHashMap<>();
    private final Set<Integer> syncedNpcIds = ConcurrentHashMap.newKeySet();
    private final Map<String, PortGuardPost> portGuards = new LinkedHashMap<>();
    private final Map<String, PortCargoStash> portCargos = new LinkedHashMap<>();
    private final Map<String, PortAlarmRelay> portAlarms = new LinkedHashMap<>();
    private @Nullable Location portEscapeCenter;
    private double portEscapeRadius = 38.0;
    private int deliveryDelaySeconds = 25;
    private long marketRotationOffset = 0L;
    private @Nullable SlumsEnvironmentService environmentService;

    private final NamespacedKey keyRoleWand;
    private final NamespacedKey keyShipDoorId;
    private final NamespacedKey keyExitRoomId;
    private final Map<UUID, SlumsRoleType> roleWandModes = new ConcurrentHashMap<>();
    private final Map<UUID, Long> roleWandCooldownMs = new ConcurrentHashMap<>();

    private record VerifiedDoorAccess(String doorId, long expiresAtMs) {}

    private static final class ActiveBikeRide {
        final UUID playerId;
        final List<UUID> hiddenEntityIds = new ArrayList<>();
        @Nullable Entity rideAnchor;
        @Nullable BukkitTask task;
        @Nullable CompletableFuture<Void> chunkFuture;
        @Nullable Location fallbackLoc;
        volatile boolean skipRequested = false;
        volatile boolean allowDismount = false;
        boolean finished = false;

        ActiveBikeRide(UUID playerId) {
            this.playerId = playerId;
        }
    }

    private final Map<UUID, PortalPoint> playerOriginDoor = new ConcurrentHashMap<>();
    private final Map<UUID, Long> portalCooldownMs = new ConcurrentHashMap<>();
    private final Map<String, Long> openPortalDoorsUntil = new ConcurrentHashMap<>();
    private final Map<String, List<UUID>> activeShipHoloIds = new ConcurrentHashMap<>();
    private final Map<String, List<UUID>> activeExitHoloIds = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveBikeRide> activeBikeRides = new ConcurrentHashMap<>();
    private @Nullable Listener bikeInteractListener;
    private final Map<UUID, Long> scannerCooldownMs = new ConcurrentHashMap<>();
    private final Set<UUID> slumsBypassAdmins = ConcurrentHashMap.newKeySet();
    private final Set<UUID> slumsOccupants = ConcurrentHashMap.newKeySet();
    private final Map<String, Boolean> bikeLastRedState = new ConcurrentHashMap<>();
    private final Map<UUID, Location> lastSafeSlumsLoc = new ConcurrentHashMap<>();
    private final Map<UUID, VerifiedDoorAccess> playerDoorAccess = new ConcurrentHashMap<>();
    private final Map<UUID, Long> boundaryRecallCooldownMs = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveContract> activeContracts = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveBounty> activeBounties = new ConcurrentHashMap<>();
    private final Map<String, LiveDockSentinel> liveSentinels = new ConcurrentHashMap<>();

    private long alarmJammedUntilMs = 0L;
    private BukkitTask tickTask;
    private long lastIdentitySyncMs = 0L;
    private long lastHoloSyncMs = 0L;

    public void setEnvironmentService(@Nullable SlumsEnvironmentService environmentService) {
        this.environmentService = environmentService;
    }

    public boolean isSlumsBypassActive(@Nullable Player p) {
        return p != null && slumsBypassAdmins.contains(p.getUniqueId()) && isSlumsAdmin(p);
    }

    public void toggleBypassAdmin(CommandSender sender, @Nullable String explicit) {
        if (!(sender instanceof Player p)) {
            DCMessage.sendError(sender, "Bypass toggle can only be used in-game.");
            return;
        }
        if (!isSlumsAdmin(p)) {
            DCMessage.sendError(p, "You don't have permission to toggle Slums portal/boundary bypass.");
            return;
        }
        boolean enable;
        if (explicit != null && !explicit.isBlank()) {
            String v = explicit.trim().toLowerCase(Locale.ROOT);
            if (v.equals("on") || v.equals("true") || v.equals("enable") || v.equals("1")) enable = true;
            else if (v.equals("off") || v.equals("false") || v.equals("disable") || v.equals("0")) enable = false;
            else enable = !slumsBypassAdmins.contains(p.getUniqueId());
        } else {
            enable = !slumsBypassAdmins.contains(p.getUniqueId());
        }
        if (enable) {
            slumsBypassAdmins.add(p.getUniqueId());
            DCMessage.sendGeneral(p, "Slums portal & boundary bypass &#34D399ENABLED&#0CBF93 — sealed shuttle bays & out-of-bounds checks will ignore you.");
        } else {
            slumsBypassAdmins.remove(p.getUniqueId());
            DCMessage.sendInfo(p, "Slums portal & boundary bypass &#FCA5A5DISABLED&#BAE6FD — normal scanner door locks & sealed-bay teleports active.");
        }
    }

    public SlumsOperationsService(DCCosmetics plugin, SlumsWorldService worldService, SlumsTrustStore trustStore) {
        this.plugin = plugin;
        this.worldService = worldService;
        this.trustStore = trustStore;
        this.configFile = new File(new File(plugin.getDataFolder(), "slums"), "operations.yml");
        this.keyRoleWand = new NamespacedKey(plugin, "slums_role_wand");
        this.keyShipDoorId = new NamespacedKey(plugin, "slums_ship_door_id");
        this.keyExitRoomId = new NamespacedKey(plugin, "slums_exit_room_id");
    }

    public void init() {
        loadConfig();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        if (Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) {
            try {
                this.bikeInteractListener = SlumsBikeModelBridge.createInteractListener(this);
                Bukkit.getPluginManager().registerEvents(this.bikeInteractListener, plugin);
            } catch (Throwable ignored) {}
        }
        startTicker();
        Bukkit.getScheduler().runTaskLater(plugin, () -> syncShipHolograms(), 25L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        for (UUID uid : new ArrayList<>(activeBikeRides.keySet())) {
            cancelBikeRide(uid, false);
        }
        activeBikeRides.clear();
        if (bikeInteractListener != null) {
            HandlerList.unregisterAll(bikeInteractListener);
            bikeInteractListener = null;
        }
        HandlerList.unregisterAll(this);
        for (String openId : new ArrayList<>(openPortalDoorsUntil.keySet())) {
            SlumsWorldService.closeDoorGate(worldService.getPortalSecretDoors().get(openId));
        }
        openPortalDoorsUntil.clear();
        despawnAllShipHolograms();
        despawnPortSentinels();
        for (ActiveContract c : activeContracts.values()) {
            Player p = Bukkit.getPlayer(c.playerId);
            if (p != null && c.hudBar != null) p.hideBossBar(c.hudBar);
        }
        for (ActiveBounty b : activeBounties.values()) {
            Player p = Bukkit.getPlayer(b.playerId);
            if (p != null && b.hudBar != null) p.hideBossBar(b.hudBar);
        }
        saveConfig();
    }

    // =========================================================================
    // Config Persistence (slums/operations.yml)
    // =========================================================================

    public void loadConfig() {
        offers.clear();
        smugglerNpcProfiles.clear();
        bountyNpcProfiles.clear();
        syncedNpcIds.clear();
        portGuards.clear();
        portCargos.clear();
        portAlarms.clear();

        if (!configFile.exists()) {
            seedDefaultOffers();
            saveConfig();
            rebuildSentinels();
            return;
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
        this.deliveryDelaySeconds = Math.max(5, Math.min(180, cfg.getInt("smuggler.delivery_delay_seconds", 25)));
        this.portEscapeRadius = Math.max(16.0, cfg.getDouble("port.escape_radius", 38.0));

        ConfigurationSection spSec = cfg.getConfigurationSection("smuggler.profiles");
        if (spSec != null) {
            for (String k : spSec.getKeys(false)) {
                try {
                    smugglerNpcProfiles.put(Integer.parseInt(k), spSec.getString(k, "kaelen"));
                } catch (NumberFormatException ignored) {}
            }
        }
        for (int id : cfg.getIntegerList("smuggler.npc_ids")) {
            smugglerNpcProfiles.putIfAbsent(id, pickLeastUsedSmugglerKey());
        }

        ConfigurationSection bpSec = cfg.getConfigurationSection("bounty.profiles");
        if (bpSec != null) {
            for (String k : bpSec.getKeys(false)) {
                try {
                    bountyNpcProfiles.put(Integer.parseInt(k), bpSec.getString(k, "vane"));
                } catch (NumberFormatException ignored) {}
            }
        }
        for (int id : cfg.getIntegerList("bounty.npc_ids")) {
            bountyNpcProfiles.putIfAbsent(id, pickLeastUsedBountyKey());
        }

        ConfigurationSection offSec = cfg.getConfigurationSection("smuggler.offers");
        if (offSec != null) {
            for (String k : offSec.getKeys(false)) {
                ConfigurationSection s = offSec.getConfigurationSection(k);
                if (s == null) continue;
                offers.add(new SmugglerOffer(k,
                        s.getString("item_id", "kouroush_vein_shard"),
                        Math.max(1, s.getInt("amount", 1)),
                        Math.max(50.0, s.getDouble("price", 2500.0)),
                        Math.max(0, Math.min(95, s.getInt("risk_pct", 30))),
                        s.getString("label", k)));
            }
        }
        if (offers.isEmpty()) seedDefaultOffers();

        ConfigurationSection gSec = cfg.getConfigurationSection("port.guards");
        if (gSec != null) {
            for (String k : gSec.getKeys(false)) {
                ConfigurationSection s = gSec.getConfigurationSection(k);
                if (s == null) continue;
                portGuards.put(k, new PortGuardPost(k, s.getString("world", worldService.getSlumsWorldName()),
                        s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        (float) s.getDouble("yaw", 0.0), Math.max(0.0, s.getDouble("patrol_radius", 3.5))));
            }
        }

        ConfigurationSection cSec = cfg.getConfigurationSection("port.cargos");
        if (cSec != null) {
            for (String k : cSec.getKeys(false)) {
                ConfigurationSection s = cSec.getConfigurationSection(k);
                if (s == null) continue;
                portCargos.put(k, new PortCargoStash(k, s.getString("world", worldService.getSlumsWorldName()),
                        s.getInt("x"), s.getInt("y"), s.getInt("z"), s.getString("label", "Cargo Bay #" + k)));
            }
        }

        ConfigurationSection aSec = cfg.getConfigurationSection("port.alarms");
        if (aSec != null) {
            for (String k : aSec.getKeys(false)) {
                ConfigurationSection s = aSec.getConfigurationSection(k);
                if (s == null) continue;
                portAlarms.put(k, new PortAlarmRelay(k, s.getString("world", worldService.getSlumsWorldName()),
                        s.getInt("x"), s.getInt("y"), s.getInt("z")));
            }
        }

        if (cfg.isConfigurationSection("port.escape")) {
            World ew = Bukkit.getWorld(cfg.getString("port.escape.world", worldService.getSlumsWorldName()));
            if (ew != null) {
                portEscapeCenter = new Location(ew,
                        cfg.getDouble("port.escape.x"), cfg.getDouble("port.escape.y"), cfg.getDouble("port.escape.z"));
            }
        }
        rebuildSentinels();
        Bukkit.getScheduler().runTaskLater(plugin, this::syncRegisteredNpcIdentities, 35L);
    }

    private String pickLeastUsedSmugglerKey() {
        List<SmugglerArchetype> pool = SlumsUnderworldProfiles.SMUGGLER_ARCHETYPES;
        SmugglerArchetype best = pool.get(0);
        int bestCnt = Integer.MAX_VALUE;
        for (SmugglerArchetype a : pool) {
            int cnt = 0;
            for (String v : smugglerNpcProfiles.values()) {
                if (a.key().equalsIgnoreCase(v)) cnt++;
            }
            if (cnt < bestCnt) { bestCnt = cnt; best = a; }
        }
        return best.key();
    }

    private String pickLeastUsedBountyKey() {
        List<BountyArchetype> pool = SlumsUnderworldProfiles.BOUNTY_ARCHETYPES;
        BountyArchetype best = pool.get(0);
        int bestCnt = Integer.MAX_VALUE;
        for (BountyArchetype a : pool) {
            int cnt = 0;
            for (String v : bountyNpcProfiles.values()) {
                if (a.key().equalsIgnoreCase(v)) cnt++;
            }
            if (cnt < bestCnt) { bestCnt = cnt; best = a; }
        }
        return best.key();
    }

    private void syncRegisteredNpcIdentities() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Citizens")) return;
        for (Map.Entry<Integer, String> e : smugglerNpcProfiles.entrySet()) {
            NPC npc = CitizensAPI.getNPCRegistry().getById(e.getKey());
            if (npc != null) {
                npc.data().setPersistent(TAG_SMUGGLER_NPC, true);
                if (npc.isSpawned() && syncedNpcIds.add(e.getKey())) {
                    applySmugglerIdentity(npc, SlumsUnderworldProfiles.getSmugglerArchetype(e.getValue()));
                }
            }
        }
        for (Map.Entry<Integer, String> e : bountyNpcProfiles.entrySet()) {
            NPC npc = CitizensAPI.getNPCRegistry().getById(e.getKey());
            if (npc != null) {
                npc.data().setPersistent(TAG_BOUNTY_NPC, true);
                if (npc.isSpawned() && syncedNpcIds.add(e.getKey())) {
                    applyBountyIdentity(npc, SlumsUnderworldProfiles.getBountyArchetype(e.getValue()));
                }
            }
        }
    }

    private void seedDefaultOffers() {
        offers.add(new SmugglerOffer("cheese_wedge", "swiss", 3, 1450.0, 14, "Aged Swiss Wedge Pack (x3)"));
        offers.add(new SmugglerOffer("emp_crate", "emp_charge", 1, 2500.0, 28, "Syndicate EMP Charge"));
        offers.add(new SmugglerOffer("vein_bundle", "kouroush_vein_shard", 3, 3200.0, 24, "Kouroush Shard Bundle (x3)"));
        offers.add(new SmugglerOffer("ore_shipment", "kouroush_ore_chunk", 4, 4400.0, 34, "Raw Kouroush Crate (x4)"));
        offers.add(new SmugglerOffer("trench_vial", "sump_trench_residue", 2, 5800.0, 42, "Deep Sump Residue (x2)"));
    }

    public void saveConfig() {
        File parent = configFile.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("smuggler.delivery_delay_seconds", deliveryDelaySeconds);
        cfg.set("smuggler.npc_ids", new ArrayList<>(smugglerNpcProfiles.keySet()));
        for (Map.Entry<Integer, String> e : smugglerNpcProfiles.entrySet()) {
            cfg.set("smuggler.profiles." + e.getKey(), e.getValue());
        }
        cfg.set("bounty.npc_ids", new ArrayList<>(bountyNpcProfiles.keySet()));
        for (Map.Entry<Integer, String> e : bountyNpcProfiles.entrySet()) {
            cfg.set("bounty.profiles." + e.getKey(), e.getValue());
        }
        for (SmugglerOffer o : offers) {
            String p = "smuggler.offers." + o.id();
            cfg.set(p + ".item_id", o.itemId());
            cfg.set(p + ".amount", o.amount());
            cfg.set(p + ".price", o.price());
            cfg.set(p + ".risk_pct", o.baseRiskPct());
            cfg.set(p + ".label", o.label());
        }

        cfg.set("port.escape_radius", portEscapeRadius);
        if (portEscapeCenter != null && portEscapeCenter.getWorld() != null) {
            cfg.set("port.escape.world", portEscapeCenter.getWorld().getName());
            cfg.set("port.escape.x", Math.round(portEscapeCenter.getX() * 10.0) / 10.0);
            cfg.set("port.escape.y", Math.round(portEscapeCenter.getY() * 10.0) / 10.0);
            cfg.set("port.escape.z", Math.round(portEscapeCenter.getZ() * 10.0) / 10.0);
        }
        for (PortGuardPost g : portGuards.values()) {
            String p = "port.guards." + g.id();
            cfg.set(p + ".world", g.world());
            cfg.set(p + ".x", g.x());
            cfg.set(p + ".y", g.y());
            cfg.set(p + ".z", g.z());
            cfg.set(p + ".yaw", g.yaw());
            cfg.set(p + ".patrol_radius", g.patrolRadius());
        }
        for (PortCargoStash c : portCargos.values()) {
            String p = "port.cargos." + c.id();
            cfg.set(p + ".world", c.world());
            cfg.set(p + ".x", c.x());
            cfg.set(p + ".y", c.y());
            cfg.set(p + ".z", c.z());
            cfg.set(p + ".label", c.landmarkLabel());
        }
        for (PortAlarmRelay a : portAlarms.values()) {
            String p = "port.alarms." + a.id();
            cfg.set(p + ".world", a.world());
            cfg.set(p + ".x", a.x());
            cfg.set(p + ".y", a.y());
            cfg.set(p + ".z", a.z());
        }
        try {
            cfg.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().warning("[SlumsOperationsService] Failed saving operations.yml: " + e.getMessage());
        }
    }

    // =========================================================================
    // Main Tick: Rotating Portals VFX, Smuggler Transit, Port Sentinels & Breach
    // =========================================================================

    private void startTicker() {
        if (tickTask != null) tickTask.cancel();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 4L);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        tickOpenPortalDoors(now);
        tickSealedPortalPerimeter(now);
        spawnPortalAmbientParticles();
        tickActiveContracts(now);
        tickPortSentinels(now);
        if (now - lastIdentitySyncMs >= 5000L) {
            lastIdentitySyncMs = now;
            syncRegisteredNpcIdentities();
        }
        if (now - lastHoloSyncMs >= 2000L) {
            lastHoloSyncMs = now;
            syncShipHolograms(false);
        }
    }

    private void tickOpenPortalDoors(long now) {
        for (Map.Entry<String, Long> e : new ArrayList<>(openPortalDoorsUntil.entrySet())) {
            if (now >= e.getValue()) {
                openPortalDoorsUntil.remove(e.getKey());
                SlumsWorldService.closeDoorGate(worldService.getPortalSecretDoors().get(e.getKey()));
            }
        }
    }

    private void spawnPortalAmbientParticles() {
        PortalLink active = worldService.getActivePortalLink();
        if (active != null) {
            PortalPoint shipPt = worldService.getPortalShips().getOrDefault(active.door().id(), active.door());
            World dw = Bukkit.getWorld(shipPt.world());
            if (dw != null) {
                Location dl = new Location(dw, shipPt.x(), shipPt.y() + 1.0, shipPt.z());
                for (Player p : dw.getPlayers()) {
                    if (p.getLocation().distanceSquared(dl) <= 18.0 * 18.0) {
                        dw.spawnParticle(Particle.SOUL_FIRE_FLAME, dl, 2, 0.35, 0.5, 0.35, 0.01);
                        dw.spawnParticle(Particle.ELECTRIC_SPARK, dl, 2, 0.35, 0.6, 0.35, 0.01);
                        break;
                    }
                }
            }
        }
        for (PortalPoint exit : getEffectivePortalExits().values()) {
            World ew = Bukkit.getWorld(exit.world());
            if (ew == null) continue;
            Location el = new Location(ew, exit.x(), exit.y() + 1.0, exit.z());
            for (Player p : ew.getPlayers()) {
                if (p.getLocation().distanceSquared(el) <= 14.0 * 14.0) {
                    ew.spawnParticle(Particle.PORTAL, el, 3, 0.25, 0.5, 0.25, 0.02);
                    break;
                }
            }
        }
    }

    // =========================================================================
    // 1. Live Two-Way Black Market Portals + scifi_bedroom_decoration_scan
    // =========================================================================

    private Map<String, PortalPoint> getEffectivePortalExits() {
        Map<String, PortalPoint> merged = new LinkedHashMap<>();
        for (Map.Entry<String, PortalPoint> e : worldService.getPortalRooms().entrySet()) {
            merged.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
        }
        for (Map.Entry<String, PortalPoint> e : worldService.getPortalExits().entrySet()) {
            merged.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
        }
        return merged;
    }

    public void syncShipHolograms() {
        syncShipHolograms(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoadSyncBikes(ChunkLoadEvent event) {
        String wName = event.getWorld().getName();
        int cx = event.getChunk().getX();
        int cz = event.getChunk().getZ();
        boolean match = false;
        for (PortalPoint pt : worldService.getPortalShips().values()) {
            if (wName.equalsIgnoreCase(pt.world()) && (((int) Math.floor(pt.x())) >> 4) == cx && (((int) Math.floor(pt.z())) >> 4) == cz) {
                match = true;
                break;
            }
        }
        if (!match) {
            for (PortalPoint pt : getEffectivePortalExits().values()) {
                if (wName.equalsIgnoreCase(pt.world()) && (((int) Math.floor(pt.x())) >> 4) == cx && (((int) Math.floor(pt.z())) >> 4) == cz) {
                    match = true;
                    break;
                }
            }
        }
        if (match) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> syncShipHolograms(false), 2L);
        }
    }

    private void syncShipHolograms(boolean forceRebuild) {
        if (forceRebuild) {
            despawnAllShipHolograms();
        }
        PortalLink active = worldService.getActivePortalLink();
        String activeDoorId = active != null ? active.door().id().toLowerCase(Locale.ROOT) : "";
        syncParkedBikeSet(
                worldService.getPortalShips(),
                activeShipHoloIds,
                keyShipDoorId,
                "&#38BDF8✦ Active Sci-Fi Bike\n&#34D399Right-Click to Ride to Black Market",
                "&#EF4444✖ Dormant Bay Bike\n&#FCA5A5Not Linked Tonight",
                activeDoorId,
                forceRebuild
        );
        syncParkedBikeSet(
                getEffectivePortalExits(),
                activeExitHoloIds,
                keyExitRoomId,
                "&#38BDF8✦ Parked Sci-Fi Bike\n&#34D399Right-Click: Drive Back &8| &#94A3B8Shift: Quick Warp",
                null,
                null,
                forceRebuild
        );
    }

    private void syncParkedBikeSet(Map<String, PortalPoint> points, Map<String, List<UUID>> registry,
                                   NamespacedKey idKey, String activeHoloText, @Nullable String inactiveHoloText,
                                   @Nullable String activeDoorFilter, boolean forceRebuild) {
        for (String existingKey : new ArrayList<>(registry.keySet())) {
            if (!points.containsKey(existingKey)) {
                bikeLastRedState.remove(existingKey);
                List<UUID> removed = registry.remove(existingKey);
                if (removed != null) {
                    for (UUID uid : removed) {
                        Entity e = Bukkit.getEntity(uid);
                        if (e != null) SlumsBikeModelBridge.destroyBikeModel(e);
                    }
                }
            }
        }
        for (Map.Entry<String, PortalPoint> e : points.entrySet()) {
            String key = e.getKey().toLowerCase(Locale.ROOT);
            PortalPoint pt = e.getValue();
            World w = Bukkit.getWorld(pt.world());
            if (w == null) continue;
            int cx = ((int) Math.floor(pt.x())) >> 4;
            int cz = ((int) Math.floor(pt.z())) >> 4;
            if (!w.isChunkLoaded(cx, cz)) continue;

            boolean isInactiveRed = activeDoorFilter != null && !activeDoorFilter.isBlank() && !activeDoorFilter.equalsIgnoreCase(key);
            String desiredHolo = (isInactiveRed && inactiveHoloText != null) ? inactiveHoloText : activeHoloText;

            Location base = new Location(w, pt.x(), pt.y(), pt.z(), pt.yaw(), 0f);
            // flight_scifibike.bbmodel visible body spans Z=-28..+76 px (midpoint +24 px = 1.50 blocks tailward)
            Location bikeCenter = base.clone().subtract(horizontalUnitDir(pt.yaw()).multiply(1.50));
            Location holoLoc = bikeCenter.clone().add(0.0, 2.85, 0.0);

            List<UUID> cur = registry.get(key);
            if (!forceRebuild && cur != null && cur.size() >= 3) {
                Entity bike = Bukkit.getEntity(cur.get(0));
                Entity hit = Bukkit.getEntity(cur.get(1));
                Entity txt = Bukkit.getEntity(cur.get(2));
                if (bike != null && bike.isValid() && hit != null && hit.isValid() && txt != null && txt.isValid()
                        && bike.getWorld().equals(w)
                        && bike.getLocation().distanceSquared(base) <= 0.25
                        && hit.getLocation().distanceSquared(bikeCenter) <= 0.25
                        && txt.getLocation().distanceSquared(holoLoc) <= 0.25) {
                    Boolean prevRed = bikeLastRedState.get(key);
                    if (prevRed == null || prevRed != isInactiveRed) {
                        bikeLastRedState.put(key, isInactiveRed);
                        SlumsBikeModelBridge.setBikeTint(bike, isInactiveRed);
                        if (txt instanceof org.bukkit.entity.TextDisplay td) {
                            td.text(ColorUtil.toComponent(desiredHolo));
                        }
                    }
                    continue;
                }
            }

            for (Entity nearby : w.getNearbyEntities(base, 6.5, 5.5, 6.5)) {
                if (nearby.getPersistentDataContainer().has(idKey, PersistentDataType.STRING)) {
                    String tag = nearby.getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
                    if (key.equalsIgnoreCase(tag)) SlumsBikeModelBridge.destroyBikeModel(nearby);
                }
            }

            List<UUID> spawnedIds = new ArrayList<>(3);
            ArmorStand bikeStand = w.spawn(base, ArmorStand.class, as -> {
                as.setVisible(false);
                as.setInvisible(true);
                as.setGravity(false);
                as.setInvulnerable(true);
                as.setSilent(true);
                as.setBasePlate(false);
                as.setPersistent(false);
                as.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, key);
            });
            SlumsBikeModelBridge.attachBikeModel(bikeStand, false, isInactiveRed);
            bikeLastRedState.put(key, isInactiveRed);
            spawnedIds.add(bikeStand.getUniqueId());

            org.bukkit.entity.Interaction hitbox = w.spawn(bikeCenter, org.bukkit.entity.Interaction.class, ent -> {
                ent.setInteractionWidth(3.0f);
                ent.setInteractionHeight(2.2f);
                ent.setResponsive(true);
                ent.setPersistent(false);
                ent.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, key);
            });
            spawnedIds.add(hitbox.getUniqueId());

            org.bukkit.entity.TextDisplay label = w.spawn(holoLoc, org.bukkit.entity.TextDisplay.class, td -> {
                td.text(ColorUtil.toComponent(desiredHolo));
                td.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                td.setShadowed(true);
                td.setSeeThrough(false);
                td.setViewRange(2.5f);
                td.setBackgroundColor(Color.fromARGB(135, 10, 14, 22));
                td.setPersistent(false);
                td.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, key);
            });
            spawnedIds.add(label.getUniqueId());
            registry.put(key, spawnedIds);
        }
    }

    private void despawnAllShipHolograms() {
        for (List<UUID> ids : activeShipHoloIds.values()) {
            for (UUID uid : ids) {
                Entity ent = Bukkit.getEntity(uid);
                if (ent != null) SlumsBikeModelBridge.destroyBikeModel(ent);
            }
        }
        activeShipHoloIds.clear();
        for (List<UUID> ids : activeExitHoloIds.values()) {
            for (UUID uid : ids) {
                Entity ent = Bukkit.getEntity(uid);
                if (ent != null) SlumsBikeModelBridge.destroyBikeModel(ent);
            }
        }
        activeExitHoloIds.clear();
        for (World w : Bukkit.getWorlds()) {
            for (Entity ent : w.getEntitiesByClasses(ArmorStand.class, org.bukkit.entity.Interaction.class, org.bukkit.entity.TextDisplay.class)) {
                if (ent.getPersistentDataContainer().has(keyShipDoorId, PersistentDataType.STRING)
                        || ent.getPersistentDataContainer().has(keyExitRoomId, PersistentDataType.STRING)) {
                    SlumsBikeModelBridge.destroyBikeModel(ent);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onScannerBlockInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.RIGHT_CLICK_AIR) return;
        Player p = event.getPlayer();
        if (worldService.wasScannerJustBound(p.getUniqueId())) return;
        ResolvedFurniture rf = worldService.resolveExactScanner(p, event.getClickedBlock(), null);
        if (rf != null && handleScannerTrigger(p, rf.location())) {
            event.setCancelled(true);
            return;
        }
        if (tryHandleBikeAlongEyeRay(p)) {
            event.setCancelled(true);
            return;
        }
        if (event.getClickedBlock() != null) {
            if (p.getGameMode() == GameMode.CREATIVE && p.isSneaking()
                    && !p.getInventory().getItemInMainHand().getType().isAir()) {
                return;
            }
            if (tryBoardViaExactShipBlock(p, event.getClickedBlock().getLocation().add(0.5, 0.5, 0.5))) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onScannerEntityInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        if (worldService.wasScannerJustBound(p.getUniqueId())) return;
        Entity clicked = event.getRightClicked();
        ResolvedFurniture rf = worldService.resolveExactScanner(p, null, clicked);
        if (rf != null && handleScannerTrigger(p, rf.location())) {
            event.setCancelled(true);
            return;
        }
        if (handleDirectShipEntityClick(p, clicked, p.isSneaking())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBikeInteractAtEntity(PlayerInteractAtEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        if (worldService.wasScannerJustBound(p.getUniqueId())) return;
        if (handleDirectShipEntityClick(p, event.getRightClicked(), p.isSneaking())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onShipInteractLeftClick(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player p)) return;
        if (handleDirectShipEntityClick(p, event.getEntity(), p.isSneaking())) {
            event.setCancelled(true);
        }
    }

    private boolean isBikePlacerHeld(Player p) {
        ItemStack held = p.getInventory().getItemInMainHand();
        return held.getType() == Material.RECOVERY_COMPASS && held.hasItemMeta()
                && held.getItemMeta().getPersistentDataContainer().has(new NamespacedKey(plugin, "dce_slums_bike_placer"), PersistentDataType.STRING);
    }

    private boolean tryHandleBikeAlongEyeRay(Player p) {
        if (p == null || isBikePlacerHeld(p)) return false;
        if (activeBikeRides.containsKey(p.getUniqueId())) return true;
        Location eye = p.getEyeLocation();
        World w = eye.getWorld();
        if (w == null) return false;
        Vector dir = eye.getDirection().normalize();

        for (double dist = 0.8; dist <= 5.2; dist += 0.45) {
            double rx = eye.getX() + dir.getX() * dist;
            double ry = eye.getY() + dir.getY() * dist;
            double rz = eye.getZ() + dir.getZ() * dist;

            for (PortalPoint exit : getEffectivePortalExits().values()) {
                if (!w.getName().equalsIgnoreCase(exit.world())) continue;
                if (ry < exit.y() - 0.3 || ry > exit.y() + 2.6) continue;
                Vector fwd = horizontalUnitDir(exit.yaw());
                double cx = exit.x() - fwd.getX() * 1.50;
                double cz = exit.z() - fwd.getZ() * 1.50;
                if (Math.pow(rx - cx, 2) + Math.pow(rz - cz, 2) <= 2.1 * 2.1
                        || Math.pow(rx - exit.x(), 2) + Math.pow(rz - exit.z(), 2) <= 1.6 * 1.6) {
                    return handleExitBikeClick(p, exit.id(), p.isSneaking(), eye);
                }
            }

            for (PortalPoint ship : worldService.getPortalShips().values()) {
                if (!w.getName().equalsIgnoreCase(ship.world())) continue;
                if (ry < ship.y() - 0.3 || ry > ship.y() + 2.6) continue;
                Vector fwd = horizontalUnitDir(ship.yaw());
                double cx = ship.x() - fwd.getX() * 1.50;
                double cz = ship.z() - fwd.getZ() * 1.50;
                if (Math.pow(rx - cx, 2) + Math.pow(rz - cz, 2) <= 2.1 * 2.1
                        || Math.pow(rx - ship.x(), 2) + Math.pow(rz - ship.z(), 2) <= 1.6 * 1.6) {
                    return boardShipForDoor(p, ship.id(), eye);
                }
            }
        }
        return false;
    }

    public boolean handleDirectShipEntityClick(Player p, Entity clicked) {
        return handleDirectShipEntityClick(p, clicked, p.isSneaking());
    }

    public boolean handleDirectShipEntityClick(Player p, Entity clicked, boolean secondarySneak) {
        if (activeBikeRides.containsKey(p.getUniqueId())) return true;
        boolean sneak = secondarySneak || p.isSneaking();
        String tagExitRoomId = clicked.getPersistentDataContainer().get(keyExitRoomId, PersistentDataType.STRING);
        if (tagExitRoomId != null && !tagExitRoomId.isBlank()) {
            return handleExitBikeClick(p, tagExitRoomId, sneak, clicked.getLocation());
        }
        String tagDoorId = clicked.getPersistentDataContainer().get(keyShipDoorId, PersistentDataType.STRING);
        if (tagDoorId != null && !tagDoorId.isBlank()) {
            return boardShipForDoor(p, tagDoorId, clicked.getLocation());
        }
        return false;
    }

    private boolean tryBoardViaExactShipBlock(Player p, Location clickedLoc) {
        if (clickedLoc.getWorld() == null) return false;
        if (activeBikeRides.containsKey(p.getUniqueId())) return true;
        ItemStack held = p.getInventory().getItemInMainHand();
        if (held.getType() == Material.RECOVERY_COMPASS && held.hasItemMeta()
                && held.getItemMeta().getPersistentDataContainer().has(new NamespacedKey(plugin, "dce_slums_bike_placer"), PersistentDataType.STRING)) {
            return false;
        }
        World w = clickedLoc.getWorld();

        // 1. Check return exit Sci-Fi Bike / pad inside Black Market Spaceship (nose or centered body)
        for (PortalPoint exit : getEffectivePortalExits().values()) {
            if (!w.getName().equalsIgnoreCase(exit.world())) continue;
            double dy = Math.abs(clickedLoc.getY() - exit.y());
            if (dy > 2.2) continue;
            Vector fwd = horizontalUnitDir(exit.yaw());
            double cx = exit.x() - fwd.getX() * 1.50;
            double cz = exit.z() - fwd.getZ() * 1.50;
            double hSqBase = Math.pow(clickedLoc.getX() - exit.x(), 2) + Math.pow(clickedLoc.getZ() - exit.z(), 2);
            double hSqCenter = Math.pow(clickedLoc.getX() - cx, 2) + Math.pow(clickedLoc.getZ() - cz, 2);
            if (hSqBase <= 1.8 * 1.8 || hSqCenter <= 1.8 * 1.8) {
                return handleExitBikeClick(p, exit.id(), p.isSneaking(), clickedLoc);
            }
        }

        // 2. Check registered boarding bike spots ONLY (never trigger on door blocks or general area)
        PortalPoint nearestShip = findNearestShip(clickedLoc, 1.85);
        if (nearestShip == null) return false;
        return boardShipForDoor(p, nearestShip.id(), clickedLoc);
    }

    private @Nullable PortalPoint findNearestShip(Location loc, double maxHorizDist) {
        if (loc.getWorld() == null) return null;
        World w = loc.getWorld();
        PortalPoint best = null;
        double bestSq = maxHorizDist * maxHorizDist;
        for (PortalPoint ship : worldService.getPortalShips().values()) {
            if (!w.getName().equalsIgnoreCase(ship.world())) continue;
            double dy = Math.abs(loc.getY() - ship.y());
            if (dy > 2.2) continue;
            Vector fwd = horizontalUnitDir(ship.yaw());
            double cx = ship.x() - fwd.getX() * 1.50;
            double cz = ship.z() - fwd.getZ() * 1.50;
            double hSqBase = Math.pow(loc.getX() - ship.x(), 2) + Math.pow(loc.getZ() - ship.z(), 2);
            double hSqCenter = Math.pow(loc.getX() - cx, 2) + Math.pow(loc.getZ() - cz, 2);
            double dSq = Math.min(hSqBase, hSqCenter);
            if (dSq <= bestSq) {
                bestSq = dSq;
                best = ship;
            }
        }
        return best;
    }

    private boolean isDoorAuthorizedForPlayer(Player p, String doorId, long now) {
        if (isSlumsBypassActive(p)) return true;
        if (doorId == null || doorId.isBlank()) return false;
        String key = doorId.toLowerCase(Locale.ROOT);
        if (now <= openPortalDoorsUntil.getOrDefault(key, 0L)) return true;
        VerifiedDoorAccess access = playerDoorAccess.get(p.getUniqueId());
        return access != null && now <= access.expiresAtMs() && access.doorId().equalsIgnoreCase(key);
    }

    private void grantVerifiedDoorAccess(Player p, String doorId, long durationMs, long now) {
        if (p == null || doorId == null || doorId.isBlank()) return;
        String key = doorId.toLowerCase(Locale.ROOT);
        long nextExpiry = now + durationMs;
        VerifiedDoorAccess cur = playerDoorAccess.get(p.getUniqueId());
        if (cur != null && cur.doorId().equalsIgnoreCase(key) && cur.expiresAtMs() > nextExpiry) {
            nextExpiry = cur.expiresAtMs();
        }
        playerDoorAccess.put(p.getUniqueId(), new VerifiedDoorAccess(key, nextExpiry));
    }

    private boolean boardShipForDoor(Player p, String doorId, Location fxLoc) {
        if (activeBikeRides.containsKey(p.getUniqueId())) return true;
        long now = System.currentTimeMillis();
        if (now < portalCooldownMs.getOrDefault(p.getUniqueId(), 0L)) return true;
        portalCooldownMs.put(p.getUniqueId(), now + 2200L);

        if (!isDoorAuthorizedForPlayer(p, doorId, now)) {
            p.playSound(fxLoc, Sound.BLOCK_IRON_DOOR_CLOSE, 0.8f, 0.55f);
            p.sendActionBar(ColorUtil.toComponent("&#EF4444✖ BIKE LOCKED — Open door " + doorId + " with its scanner first ✖"));
            DCMessage.sendError(p, "This boarding bay is sealed! Open door &#FFFFFF" + doorId + " &#FCA5A5with its frequency scanner first.");
            if (!worldService.isInsideSlums(p.getLocation())) {
                recallToSlums(p, "You cannot board a bike from a sealed bay — returned to " + worldService.getSlumsRegionId() + ".");
            }
            return true;
        }

        PortalLink active = worldService.getActivePortalLink();
        if (active == null) {
            DCMessage.sendError(p, "Black Market room destination isn't set yet (use &#FFFFFF/lc slums portal addroom <roomId>&#FCA5A5).");
            return true;
        }
        if (!active.door().id().equalsIgnoreCase(doorId)) {
            p.playSound(fxLoc, Sound.BLOCK_IRON_DOOR_CLOSE, 0.65f, 0.6f);
            p.sendActionBar(ColorUtil.toComponent("&#94A3B8Thrusters offline. Wrong Black Market doorway tonight..."));
            return true;
        }
        World rw = Bukkit.getWorld(active.room().world());
        if (rw == null) return true;

        String doorKey = doorId.toLowerCase(Locale.ROOT);
        PortalPoint originDoor = worldService.getPortalDoors().getOrDefault(doorKey, active.door());
        playerOriginDoor.put(p.getUniqueId(), originDoor);
        playerDoorAccess.remove(p.getUniqueId());

        PortalPoint bayShip = worldService.getPortalShips().getOrDefault(doorKey, originDoor);
        World departWorld = Bukkit.getWorld(bayShip.world());
        Location departLoc = departWorld != null
                ? new Location(departWorld, bayShip.x(), bayShip.y(), bayShip.z(), bayShip.yaw(), 0f)
                : fxLoc.clone();

        PortalPoint parkExitPt = resolveExitPointForRoom(active.room(), rw);
        Location parkLoc = parkExitPt != null
                ? new Location(rw, parkExitPt.x(), parkExitPt.y(), parkExitPt.z(), parkExitPt.yaw(), 0f)
                : new Location(rw, active.room().x(), active.room().y(), active.room().z(), active.room().yaw(), 0f);
        Location roomDropLoc = new Location(rw, active.room().x(), active.room().y(), active.room().z(),
                active.room().yaw(), active.room().pitch());

        List<UUID> departHide = activeShipHoloIds.get(doorKey);
        String destKey = parkExitPt != null ? parkExitPt.id().toLowerCase(Locale.ROOT) : active.room().id().toLowerCase(Locale.ROOT);
        if (!startBikeRide(p, departLoc, parkLoc, roomDropLoc, departHide, false, destKey, null)) {
            directTeleportNoTpEffect(p, roomDropLoc);
            p.playSound(roomDropLoc, Sound.BLOCK_BEACON_POWER_SELECT, 0.85f, 1.35f);
            DCMessage.sendGeneral(p, "Rode the Sci-Fi Bike to the &#FFFFFFBlack Market Vessel&#0CBF93.");
        }
        return true;
    }

    private boolean handleExitBikeClick(Player p, String roomId, boolean instantWarp, Location fxLoc) {
        if (activeBikeRides.containsKey(p.getUniqueId())) return true;
        long now = System.currentTimeMillis();
        if (now < portalCooldownMs.getOrDefault(p.getUniqueId(), 0L)) return true;
        portalCooldownMs.put(p.getUniqueId(), now + 2200L);

        if (instantWarp) {
            exitToSlumsOrigin(p, now);
            return true;
        }

        PortalPoint origin = resolveReturnOriginDoor(p, false);
        if (origin == null || Bukkit.getWorld(origin.world()) == null) {
            DCMessage.sendError(p, "No Slums bay return destination is configured yet.");
            return true;
        }
        playerOriginDoor.remove(p.getUniqueId());
        String doorKey = origin.id().toLowerCase(Locale.ROOT);
        PortalPoint bayShip = worldService.getPortalShips().getOrDefault(doorKey, origin);
        World bayWorld = Bukkit.getWorld(bayShip.world());
        if (bayWorld == null) bayWorld = Bukkit.getWorld(origin.world());
        if (bayWorld == null) return true;

        String exitKey = roomId.toLowerCase(Locale.ROOT);
        PortalPoint exitPt = getEffectivePortalExits().get(exitKey);
        World exitWorld = exitPt != null ? Bukkit.getWorld(exitPt.world()) : fxLoc.getWorld();
        Location departLoc = (exitPt != null && exitWorld != null)
                ? new Location(exitWorld, exitPt.x(), exitPt.y(), exitPt.z(), exitPt.yaw(), 0f)
                : fxLoc.clone();

        Location parkLoc = new Location(bayWorld, bayShip.x(), bayShip.y(), bayShip.z(), bayShip.yaw(), 0f);
        Location doorHint = new Location(Bukkit.getWorld(origin.world()), origin.x(), origin.y(), origin.z(), origin.yaw(), 0f);
        List<UUID> departHide = activeExitHoloIds.get(exitKey);
        if (!startBikeRide(p, departLoc, parkLoc, doorHint, departHide, true, doorKey, doorKey)) {
            playerOriginDoor.put(p.getUniqueId(), origin);
            exitToSlumsOrigin(p, now);
        }
        return true;
    }

    private @Nullable PortalPoint resolveExitPointForRoom(PortalPoint room, World rw) {
        String key = room.id().toLowerCase(Locale.ROOT);
        PortalPoint exact = worldService.getPortalExits().get(key);
        if (exact != null && rw.getName().equalsIgnoreCase(exact.world())) return exact;
        for (PortalPoint candidate : worldService.getPortalExits().values()) {
            if (rw.getName().equalsIgnoreCase(candidate.world())) return candidate;
        }
        return null;
    }

    private @Nullable PortalPoint resolveReturnOriginDoor(Player p, boolean remove) {
        PortalPoint origin = remove ? playerOriginDoor.remove(p.getUniqueId()) : playerOriginDoor.get(p.getUniqueId());
        if (origin == null) {
            PortalLink cur = worldService.getActivePortalLink();
            if (cur != null) origin = cur.door();
        }
        if (origin == null) {
            for (PortalPoint d : worldService.getPortalDoors().values()) { origin = d; break; }
        }
        if (origin == null) {
            for (PortalPoint s : worldService.getPortalShips().values()) { origin = s; break; }
        }
        return origin;
    }

    private enum BikeFlightPhase {
        DEPARTING, FADING_OUT, SWITCHING, ARRIVING_SETTLE, ARRIVING_GLIDE, PARKED
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBikeSkipCommand(PlayerCommandPreprocessEvent event) {
        String msg = event.getMessage().trim().toLowerCase(Locale.ROOT);
        if (msg.equals("/dcskipbikeflight") || msg.equals("/lc slums portal skip") || msg.equals("/lowercity slums portal skip")) {
            Player p = event.getPlayer();
            if (activeBikeRides.containsKey(p.getUniqueId())) {
                event.setCancelled(true);
                requestSkipBikeRide(p);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onBikeDismount(org.bukkit.event.entity.EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        ActiveBikeRide ride = activeBikeRides.get(p.getUniqueId());
        if (ride != null && !ride.finished && !ride.allowDismount) {
            event.setCancelled(true);
            requestSkipBikeRide(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBikeRiderDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        ActiveBikeRide ride = activeBikeRides.get(p.getUniqueId());
        if (ride == null || ride.finished) return;
        switch (event.getCause()) {
            case SUFFOCATION, FLY_INTO_WALL, FALL, CONTACT, CRAMMING, DROWNING, LAVA, FIRE, FIRE_TICK, HOT_FLOOR ->
                    event.setCancelled(true);
            default -> {
                // Keep PvP / combat damage unblocked and never set persistent player invulnerability
            }
        }
    }

    private void requestSkipBikeRide(@Nullable Player p) {
        if (p == null) return;
        ActiveBikeRide ride = activeBikeRides.get(p.getUniqueId());
        if (ride == null || ride.finished || ride.skipRequested) return;
        ride.skipRequested = true;
        p.sendActionBar(ColorUtil.toComponent("&#FDE047⏭ Skipping flight — docking shortly..."));
    }

    private boolean startBikeRide(
            Player p,
            Location departRaw,
            Location parkRaw,
            Location dropOffHint,
            @Nullable List<UUID> departHideIds,
            boolean returningToSlums,
            String destHideKey,
            @Nullable String returnDoorKey
    ) {
        if (p == null || !p.isOnline() || departRaw.getWorld() == null || parkRaw.getWorld() == null) return false;
        UUID uid = p.getUniqueId();
        cancelBikeRide(uid, false);

        Location departLoc = departRaw.clone();
        departLoc.setPitch(0f);
        Location parkLoc = snapToSafeFloorTop(parkRaw.clone());
        parkLoc.setYaw(parkRaw.getYaw());
        parkLoc.setPitch(0f);

        ActiveBikeRide ride = new ActiveBikeRide(uid);
        ride.fallbackLoc = snapToSafeFloorTop(departLoc.clone());
        ride.chunkFuture = preloadChunksAsync(parkLoc, 2);
        activeBikeRides.put(uid, ride);

        hideBikeEntitiesForRider(p, ride, departHideIds);
        hideBikeEntitiesForRider(p, ride, returningToSlums ? activeShipHoloIds.get(destHideKey) : activeExitHoloIds.get(destHideKey));

        boolean sameWorld = departLoc.getWorld().equals(parkLoc.getWorld());
        if (sameWorld) {
            preloadAheadChunksAsync(departLoc, parkLoc);
        }
        List<Location> departWaypoints = planDeparturePath(departLoc, parkLoc);
        Location spawnLoc = departLoc.clone().add(0.0, 0.35, 0.0);
        Allay flightMob = spawnFlightMob(spawnLoc);
        if (flightMob == null || !SlumsBikeModelBridge.attachBikeModel(flightMob, true)) {
            if (flightMob != null) SlumsBikeModelBridge.destroyBikeModel(flightMob);
            activeBikeRides.remove(uid);
            restoreHiddenEntitiesForRider(p, ride);
            return false;
        }
        ride.rideAnchor = flightMob;
        SlumsBikeModelBridge.setBikeOrientation(flightMob, departLoc.getYaw(), 0f);

        FlightSteeringController departSteering = new FlightSteeringController(
                flightMob, departWaypoints, false, departLoc.getYaw(), sameWorld ? 1.18 : 1.05);
        SlumsBikeModelBridge.installMovementOverride(flightMob, departSteering);
        SlumsBikeModelBridge.mountRider(flightMob, p, () -> requestSkipBikeRide(p));

        p.playSound(departLoc, "littleroom_flightpath:summon_flight", 0.9f, 1.0f);
        p.playSound(departLoc, Sound.BLOCK_BEACON_POWER_SELECT, 0.5f, 1.45f);
        departLoc.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, departLoc.clone().add(0, 0.45, 0), 14, 0.35, 0.2, 0.35, 0.03);
        p.sendActionBar(ColorUtil.toComponent(returningToSlums
                ? "&#38BDF8✦ Return Flight to Slums &8| &#FDE047Shift to Skip"
                : "&#38BDF8✦ Flying to Black Market &8| &#FDE047Shift to Skip"));
        String distHint = sameWorld ? (" (" + (int) Math.round(departLoc.distance(parkLoc)) + "m)") : "";
        Component skipMsg = ColorUtil.toComponent("&7&l<&#38BDF8✦ Sci-Fi Bike&7&l> &#BAE6FD"
                + (returningToSlums ? "Flying back to the Slums bay" : "Flying to the Black Market") + distHint + " — ")
                .append(ColorUtil.toComponent("&#FDE047[Skip Flight]")
                        .clickEvent(ClickEvent.runCommand("/dcskipbikeflight"))
                        .hoverEvent(HoverEvent.showText(ColorUtil.toComponent("&#BAE6FDClick or press &#FFFFFFShift &#BAE6FDto dock immediately"))))
                .append(ColorUtil.toComponent(" &#94A3B8(or press &#FFFFFFShift&#94A3B8)"));
        p.sendMessage(skipMsg);

        final Location[] finalDropHolder = new Location[1];
        final FlightSteeringController[] arrivalSteeringHolder = new FlightSteeringController[1];

        ride.task = new BukkitRunnable() {
            BikeFlightPhase phase = BikeFlightPhase.DEPARTING;
            int totalTick = 0;
            int phaseTick = 0;
            int lastCruiseReplanTick = -20;

            @Override
            public void run() {
                if (ride.finished) { cancel(); return; }
                Player rider = Bukkit.getPlayer(uid);
                if (rider == null || !rider.isOnline() || rider.isDead()) {
                    cancelBikeRide(uid, true);
                    cancel();
                    return;
                }

                rider.setFallDistance(0f);
                totalTick++;
                phaseTick++;

                // Re-hide persistent static bikes if chunk sync respawns them mid-flight
                if (phase != BikeFlightPhase.PARKED) {
                    hideBikeEntitiesForRider(rider, ride, departHideIds);
                    hideBikeEntitiesForRider(rider, ride, returningToSlums ? activeShipHoloIds.get(destHideKey) : activeExitHoloIds.get(destHideKey));
                }

                switch (phase) {
                    case DEPARTING -> {
                        if (!(ride.rideAnchor instanceof Allay) || !ride.rideAnchor.isValid()) {
                            phase = BikeFlightPhase.FADING_OUT;
                            phaseTick = 0;
                            return;
                        }
                        if (totalTick == 2) {
                            SlumsBikeModelBridge.installMovementOverride(ride.rideAnchor, departSteering);
                        }
                        if (totalTick >= 3 && rider.getVehicle() == null) {
                            ride.allowDismount = false;
                            SlumsBikeModelBridge.mountRider(ride.rideAnchor, rider, () -> requestSkipBikeRide(rider));
                        }
                        Location curLoc = ride.rideAnchor.getLocation();
                        if (totalTick % 2 == 0) {
                            Vector back = horizontalUnitDir(departSteering.currentYaw).multiply(-1.25);
                            Location exhaust = curLoc.clone().add(back.getX(), 0.45, back.getZ());
                            curLoc.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, exhaust, 3, 0.1, 0.1, 0.1, 0.02);
                            curLoc.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, exhaust, 2, 0.08, 0.08, 0.08, 0.01);
                        }
                        if (ride.skipRequested) {
                            phase = BikeFlightPhase.FADING_OUT;
                            phaseTick = 0;
                            return;
                        }
                        if (sameWorld) {
                            double distToPark = curLoc.distance(parkLoc);
                            if (phaseTick % 5 == 0) {
                                rider.sendActionBar(ColorUtil.toComponent("&#38BDF8✦ Distance left: &#FFFFFF"
                                        + (int) Math.round(distToPark) + "m &8| &#FDE047Shift or [Skip]"));
                            }
                            if (totalTick % 8 == 0) {
                                preloadAheadChunksAsync(curLoc, parkLoc);
                            }

                            // Open secret door ahead of arrival if flying directly into Slums bay
                            if (returningToSlums && returnDoorKey != null && distToPark <= 45.0) {
                                long now = System.currentTimeMillis();
                                DoorGate gate = worldService.getPortalSecretDoors().get(returnDoorKey);
                                if (gate != null) {
                                    SlumsWorldService.openDoorGate(gate);
                                    openPortalDoorsUntil.put(returnDoorKey, now + 15_000L);
                                }
                                grantVerifiedDoorAccess(rider, returnDoorKey, 30_000L, now);
                            }

                            boolean needReplan = (totalTick - lastCruiseReplanTick >= 10)
                                    || departSteering.isNearEndOfCurrentPath(22.0)
                                    || departSteering.isRouteComplete();
                            if (needReplan) {
                                lastCruiseReplanTick = totalTick;
                                if (distToPark <= 46.0 && parkLoc.getChunk().isLoaded()) {
                                    int stepSize = distToPark <= 18.0 ? 1 : 2;
                                    int maxExp = distToPark <= 18.0 ? 3500 : 4000;
                                    List<Location> directToPark = planDirectOpenPath(curLoc, parkLoc, stepSize, maxExp);
                                    if (!directToPark.isEmpty()
                                            && directToPark.get(directToPark.size() - 1).distanceSquared(parkLoc) <= 2.8 * 2.8) {
                                        directToPark.set(directToPark.size() - 1, parkLoc.clone().add(0.0, 0.25, 0.0));
                                        Location finalDrop = snapToSafeFloorTop(computeFinalDropSpot(parkLoc, dropOffHint, returningToSlums));
                                        finalDropHolder[0] = finalDrop;
                                        ride.fallbackLoc = finalDrop.clone();
                                        departSteering.enterArrivalMode(directToPark, 0.72);
                                        arrivalSteeringHolder[0] = departSteering;
                                        phase = BikeFlightPhase.ARRIVING_GLIDE;
                                        phaseTick = 0;
                                        return;
                                    }
                                    if (distToPark <= 16.0 || (distToPark <= 22.0 && departSteering.isRouteComplete())) {
                                        // Enclosed interior room without open doorway/skylight -> smooth short hull-entry transition
                                        phase = BikeFlightPhase.FADING_OUT;
                                        phaseTick = 0;
                                        return;
                                    }
                                }
                                double cruiseY = computeCruiseAltitude(departLoc, parkLoc, curLoc, distToPark);
                                List<Location> seg = planCruiseSegment(curLoc, parkLoc, cruiseY);
                                if (!seg.isEmpty()) {
                                    departSteering.replaceCruiseRoute(curLoc, seg);
                                }
                            }
                            if (phaseTick >= 1800) {
                                phase = BikeFlightPhase.FADING_OUT;
                                phaseTick = 0;
                            }
                        } else {
                            if (phaseTick % 5 == 0) {
                                int flown = (int) Math.round(curLoc.distance(departLoc));
                                rider.sendActionBar(ColorUtil.toComponent("&#38BDF8✦ Cruising &#FFFFFF" + flown + "m &8| &#FDE047Shift or [Skip]"));
                            }
                            if (departSteering.isRouteComplete() || phaseTick >= 140) {
                                phase = BikeFlightPhase.FADING_OUT;
                                phaseTick = 0;
                            }
                        }
                    }

                    case FADING_OUT -> {
                        if (phaseTick == 1) {
                            departSteering.setBraking(true);
                            rider.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 72, 0, false, false, false));
                            rider.playSound(rider.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 0.45f, 0.65f);
                        }
                        boolean chunksReady = ride.chunkFuture == null || ride.chunkFuture.isDone();
                        if ((phaseTick >= 11 && chunksReady) || phaseTick >= 55) {
                            departSteering.setPaused(true);
                            phase = BikeFlightPhase.SWITCHING;
                            phaseTick = 0;
                        }
                    }

                    case SWITCHING -> {
                        parkLoc.getChunk().load(true);
                        if (returningToSlums && returnDoorKey != null) {
                            long now = System.currentTimeMillis();
                            DoorGate gate = worldService.getPortalSecretDoors().get(returnDoorKey);
                            if (gate != null) {
                                SlumsWorldService.openDoorGate(gate);
                                openPortalDoorsUntil.put(returnDoorKey, now + 15_000L);
                            }
                            grantVerifiedDoorAccess(rider, returnDoorKey, 30_000L, now);
                        }

                        Location finalDrop = snapToSafeFloorTop(computeFinalDropSpot(parkLoc, dropOffHint, returningToSlums));
                        finalDropHolder[0] = finalDrop;
                        ride.fallbackLoc = finalDrop.clone();

                        if (ride.skipRequested) {
                            dismountAndLandSafely(rider, ride, ride.rideAnchor, finalDrop);
                            ride.rideAnchor = null;
                            rider.removePotionEffect(PotionEffectType.BLINDNESS);
                            finishRideSuccess(rider, ride, finalDrop, returningToSlums);
                            cancel();
                            return;
                        }

                        ride.allowDismount = true;
                        SlumsBikeModelBridge.dismountAll(ride.rideAnchor, rider);
                        if (ride.rideAnchor != null) SlumsBikeModelBridge.destroyBikeModel(ride.rideAnchor);
                        ride.rideAnchor = null;

                        List<Location> arrivalWaypoints = planArrivalPath(parkLoc);
                        Location arrivalStart = arrivalWaypoints.get(0);
                        ride.allowDismount = false;
                        rider.setFallDistance(0f);
                        rider.setVelocity(new Vector(0.0, 0.0, 0.0));
                        directTeleportNoTpEffect(rider, arrivalStart);

                        Allay arrivalMob = spawnFlightMob(arrivalStart);
                        if (arrivalMob == null || !SlumsBikeModelBridge.attachBikeModel(arrivalMob, true)) {
                            if (arrivalMob != null) SlumsBikeModelBridge.destroyBikeModel(arrivalMob);
                            dismountAndLandSafely(rider, ride, null, finalDrop);
                            rider.removePotionEffect(PotionEffectType.BLINDNESS);
                            finishRideSuccess(rider, ride, finalDrop, returningToSlums);
                            cancel();
                            return;
                        }
                        ride.rideAnchor = arrivalMob;
                        float startYaw = arrivalWaypoints.size() >= 2
                                ? yawLookingAt(arrivalStart.getX(), arrivalStart.getZ(),
                                        arrivalWaypoints.get(1).getX(), arrivalWaypoints.get(1).getZ())
                                : parkLoc.getYaw();
                        SlumsBikeModelBridge.setBikeOrientation(arrivalMob, startYaw, 0f);
                        FlightSteeringController arrSteering = new FlightSteeringController(
                                arrivalMob, arrivalWaypoints, true, startYaw, 0.56);
                        arrSteering.setPaused(true);
                        arrivalSteeringHolder[0] = arrSteering;
                        SlumsBikeModelBridge.installMovementOverride(arrivalMob, arrSteering);
                        SlumsBikeModelBridge.mountRider(arrivalMob, rider, () -> requestSkipBikeRide(rider));
                        hideBikeEntitiesForRider(rider, ride, returningToSlums ? activeShipHoloIds.get(destHideKey) : activeExitHoloIds.get(destHideKey));

                        phase = BikeFlightPhase.ARRIVING_SETTLE;
                        phaseTick = 0;
                    }

                    case ARRIVING_SETTLE -> {
                        if (ride.rideAnchor == null || !ride.rideAnchor.isValid()) {
                            phase = BikeFlightPhase.PARKED;
                            phaseTick = 4;
                            return;
                        }
                        if (phaseTick == 2) {
                            SlumsBikeModelBridge.installMovementOverride(ride.rideAnchor, arrivalSteeringHolder[0]);
                        }
                        if (rider.getVehicle() == null) {
                            ride.allowDismount = false;
                            SlumsBikeModelBridge.mountRider(ride.rideAnchor, rider, () -> requestSkipBikeRide(rider));
                        }
                        if (ride.skipRequested) {
                            rider.removePotionEffect(PotionEffectType.BLINDNESS);
                            phase = BikeFlightPhase.PARKED;
                            phaseTick = 4;
                            return;
                        }
                        if (phaseTick >= 8) {
                            rider.removePotionEffect(PotionEffectType.BLINDNESS);
                            rider.playSound(ride.rideAnchor.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.5f, 1.35f);
                            if (arrivalSteeringHolder[0] != null) arrivalSteeringHolder[0].setPaused(false);
                            phase = BikeFlightPhase.ARRIVING_GLIDE;
                            phaseTick = 0;
                        }
                    }

                    case ARRIVING_GLIDE -> {
                        if (ride.rideAnchor == null || !ride.rideAnchor.isValid()) {
                            phase = BikeFlightPhase.PARKED;
                            phaseTick = 4;
                            return;
                        }
                        FlightSteeringController arrSteering = arrivalSteeringHolder[0];
                        if (rider.getVehicle() == null) {
                            ride.allowDismount = false;
                            SlumsBikeModelBridge.mountRider(ride.rideAnchor, rider, () -> requestSkipBikeRide(rider));
                        }
                        if (phaseTick % 3 == 0 && arrSteering != null) {
                            Location loc = ride.rideAnchor.getLocation();
                            Vector back = horizontalUnitDir(arrSteering.currentYaw).multiply(-1.15);
                            Location exhaust = loc.clone().add(back.getX(), 0.4, back.getZ());
                            loc.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, exhaust, 3, 0.1, 0.1, 0.1, 0.01);
                        }
                        boolean arrived = arrSteering == null || arrSteering.isRouteComplete()
                                || ride.rideAnchor.getLocation().distanceSquared(parkLoc) <= 1.05 * 1.05;
                        if (ride.skipRequested || arrived || phaseTick >= 150) {
                            if (arrSteering != null) arrSteering.setPaused(true);
                            SlumsBikeModelBridge.setBikeOrientation(ride.rideAnchor, parkLoc.getYaw(), 0f);
                            SlumsBikeModelBridge.playAnimation(ride.rideAnchor, "idle", 1.0, true);
                            rider.playSound(parkLoc, Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 0.65f, 1.15f);
                            parkLoc.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, parkLoc.clone().add(0, 0.35, 0), 12, 0.3, 0.15, 0.3, 0.02);
                            phase = BikeFlightPhase.PARKED;
                            phaseTick = 0;
                        }
                    }

                    case PARKED -> {
                        if (phaseTick >= 4 || ride.skipRequested) {
                            Location finalDrop = snapToSafeFloorTop(finalDropHolder[0] != null
                                    ? finalDropHolder[0]
                                    : computeFinalDropSpot(parkLoc, dropOffHint, returningToSlums));
                            dismountAndLandSafely(rider, ride, ride.rideAnchor, finalDrop);
                            ride.rideAnchor = null;
                            rider.removePotionEffect(PotionEffectType.BLINDNESS);
                            finishRideSuccess(rider, ride, finalDrop, returningToSlums);
                            cancel();
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
        return true;
    }

    private void dismountAndLandSafely(Player rider, ActiveBikeRide ride, @Nullable Entity anchor, Location safeDropRaw) {
        Location safeDrop = snapToSafeFloorTop(safeDropRaw);
        safeDrop.setPitch(Math.max(-22f, Math.min(22f, safeDrop.getPitch())));
        ride.allowDismount = true;
        rider.setFallDistance(0f);
        rider.setVelocity(new Vector(0.0, 0.0, 0.0));
        SlumsBikeModelBridge.dismountAll(anchor, rider);
        if (anchor != null) SlumsBikeModelBridge.destroyBikeModel(anchor);
        rider.setFallDistance(0f);
        rider.setVelocity(new Vector(0.0, 0.0, 0.0));
        directTeleportNoTpEffect(rider, safeDrop);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (rider.isOnline()) {
                rider.setFallDistance(0f);
                rider.setVelocity(new Vector(0.0, 0.0, 0.0));
                if (rider.getLocation().getWorld() != null && safeDrop.getWorld() != null
                        && rider.getLocation().getWorld().equals(safeDrop.getWorld())
                        && rider.getLocation().distanceSquared(safeDrop) > 0.25) {
                    directTeleportNoTpEffect(rider, safeDrop);
                }
            }
        }, 1L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (rider.isOnline()) {
                rider.setFallDistance(0f);
                rider.setVelocity(new Vector(0.0, 0.0, 0.0));
            }
        }, 2L);
    }

    private void finishRideSuccess(Player rider, ActiveBikeRide ride, Location finalDrop, boolean returningToSlums) {
        ride.finished = true;
        ride.allowDismount = true;
        restoreHiddenEntitiesForRider(rider, ride);
        activeBikeRides.remove(ride.playerId);
        syncShipHolograms(false);

        rider.playSound(finalDrop, Sound.BLOCK_BEACON_POWER_SELECT, 0.7f, 1.25f);
        if (returningToSlums) {
            rider.sendActionBar(ColorUtil.toComponent("&#34D399◈ Docked in Slums Bay — Sci-Fi Bike parked ◈"));
            DCMessage.sendInfo(rider, "Parked the Sci-Fi Bike in &#FFFFFF" + worldService.getSlumsRegionId() + "&#BAE6FD bay. Secret door opened!");
        } else {
            rider.sendActionBar(ColorUtil.toComponent("&#34D399◈ Arrived at Black Market — Sci-Fi Bike parked for return ◈"));
            DCMessage.sendGeneral(rider, "Docked aboard the &#FFFFFFBlack Market Vessel&#0CBF93! Right-Click the parked Sci-Fi Bike to drive back (Shift+Click for quick warp).");
        }
    }

    private @Nullable Allay spawnFlightMob(Location loc) {
        if (loc.getWorld() == null) return null;
        return loc.getWorld().spawn(loc, Allay.class, m -> {
            m.setInvisible(true);
            m.setSilent(true);
            m.setInvulnerable(true);
            m.setCollidable(false);
            m.setGravity(false);
            m.setRemoveWhenFarAway(false);
            m.setPersistent(false);
            m.setAI(true);
            Bukkit.getMobGoals().removeAllGoals(m);
        });
    }

    private static final class FlightSteeringController implements MovementOverride {
        private final Entity anchor;
        private List<Location> waypoints;
        private boolean isArrival;
        private double maxSpeed;
        private final Vector smoothedVel = new Vector(0.0, 0.0, 0.0);

        float currentYaw;
        float currentPitch = 0f;
        private int wpIdx = 0;
        private double speed = 0.16;
        private volatile boolean braking = false;
        private volatile boolean paused = false;
        private volatile boolean routeComplete = false;
        private String lastAnim = "walk";
        private int animCooldown = 0;
        private Vector lastPos;
        private int stallTicks = 0;

        FlightSteeringController(Entity anchor, List<Location> waypoints, boolean isArrival, float startYaw, double maxSpeed) {
            this.anchor = anchor;
            this.waypoints = new ArrayList<>(waypoints);
            this.isArrival = isArrival;
            this.currentYaw = startYaw;
            this.maxSpeed = maxSpeed;
            this.lastPos = anchor.getLocation().toVector();
        }

        void setBraking(boolean braking) { this.braking = braking; }
        void setPaused(boolean paused) { this.paused = paused; }
        boolean isRouteComplete() { return routeComplete; }

        boolean isNearEndOfCurrentPath(double distBlocks) {
            if (waypoints.isEmpty()) return true;
            Location end = waypoints.get(waypoints.size() - 1);
            Location cur = anchor.getLocation();
            if (cur.getWorld() == null || end.getWorld() == null || !cur.getWorld().equals(end.getWorld())) return true;
            return cur.distanceSquared(end) <= distBlocks * distBlocks;
        }

        void replaceCruiseRoute(Location currentLoc, List<Location> newWaypoints) {
            if (newWaypoints == null || newWaypoints.isEmpty()) return;
            List<Location> copy = new ArrayList<>(newWaypoints);
            int idx = 0;
            while (idx < copy.size() - 1 && copy.get(idx).distanceSquared(currentLoc) <= 2.8 * 2.8) {
                idx++;
            }
            this.waypoints = copy;
            this.wpIdx = idx;
            this.routeComplete = false;
        }

        void enterArrivalMode(List<Location> arrivalWaypoints, double arrivalMaxSpeed) {
            if (arrivalWaypoints == null || arrivalWaypoints.isEmpty()) return;
            Location cur = anchor.getLocation();
            List<Location> copy = new ArrayList<>(arrivalWaypoints);
            int idx = 0;
            while (idx < copy.size() - 1 && copy.get(idx).distanceSquared(cur) <= 2.4 * 2.4) {
                idx++;
            }
            this.waypoints = copy;
            this.wpIdx = idx;
            this.isArrival = true;
            this.maxSpeed = arrivalMaxSpeed;
            this.routeComplete = false;
        }

        @Override
        public void updateMovement(MoveController move, ModeledEntity modeled) {
            if (paused || waypoints.isEmpty()) {
                move.setVelocity(0.0, 0.0, 0.0);
                return;
            }

            Location loc = anchor.getLocation();
            Vector pos = loc.toVector();

            double stepMovedSq = pos.distanceSquared(lastPos);
            lastPos = pos.clone();
            if (!braking && stepMovedSq < 0.0012 && speed > 0.25) {
                stallTicks++;
                if (stallTicks >= 6) {
                    stallTicks = 0;
                    if (wpIdx < waypoints.size() - 1) {
                        wpIdx++;
                    } else {
                        routeComplete = true;
                        move.setVelocity(0.0, 0.0, 0.0);
                        return;
                    }
                }
            } else {
                stallTicks = 0;
            }

            Location targetWp = waypoints.get(wpIdx);
            Vector toWp = targetWp.toVector().subtract(pos);
            double advanceDist = (wpIdx < waypoints.size() - 1) ? 2.4 : (isArrival ? 0.85 : 2.2);
            while (wpIdx < waypoints.size() - 1 && toWp.lengthSquared() <= advanceDist * advanceDist) {
                wpIdx++;
                targetWp = waypoints.get(wpIdx);
                toWp = targetWp.toVector().subtract(pos);
            }

            double dist = toWp.length();
            if (wpIdx == waypoints.size() - 1 && dist <= (isArrival ? 0.85 : 2.2)) {
                routeComplete = true;
                move.setVelocity(0.0, 0.0, 0.0);
                return;
            }

            if (braking) {
                speed *= 0.72;
            } else if (isArrival && wpIdx == waypoints.size() - 1) {
                speed = Math.min(maxSpeed, Math.max(0.16, dist * 0.22));
            } else {
                speed = Math.min(maxSpeed, speed + 0.06);
            }

            Vector dir = dist > 1e-4 ? toWp.multiply(1.0 / dist) : horizontalUnitDir(currentYaw);
            Vector targetVel = dir.multiply(speed);
            smoothedVel.multiply(0.70).add(targetVel.multiply(0.30));
            move.setVelocity(smoothedVel.getX(), smoothedVel.getY(), smoothedVel.getZ());

            double horizSq = smoothedVel.getX() * smoothedVel.getX() + smoothedVel.getZ() * smoothedVel.getZ();
            float dYaw = 0f;
            if (horizSq > 0.0025) {
                float goalYaw = yawLookingAt(0.0, 0.0, smoothedVel.getX(), smoothedVel.getZ());
                dYaw = wrapDegrees(goalYaw - currentYaw);
                float clampedStep = Math.max(-10.5f, Math.min(10.5f, dYaw * 0.30f));
                currentYaw = wrapDegrees(currentYaw + clampedStep);
                double horizLen = Math.sqrt(horizSq);
                float goalPitch = (float) Math.max(-18.0, Math.min(14.0, -Math.toDegrees(Math.atan2(smoothedVel.getY(), horizLen)) * 0.65));
                currentPitch += (goalPitch - currentPitch) * 0.25f;
            }

            if (animCooldown > 0) animCooldown--;
            if (animCooldown == 0) {
                String desiredAnim;
                if (isArrival && wpIdx == waypoints.size() - 1 && dist < 3.6) {
                    desiredAnim = "lean_left";
                } else if (dYaw > 4.5f) {
                    desiredAnim = "lean_right";
                } else if (dYaw < -4.5f) {
                    desiredAnim = "lean_left";
                } else {
                    desiredAnim = "walk";
                }
                if (!desiredAnim.equals(lastAnim)) {
                    lastAnim = desiredAnim;
                    animCooldown = 5;
                    SlumsBikeModelBridge.playAnimation(anchor, desiredAnim, 1.1, false);
                }
            }
        }

        @Override
        public void updateDirection(LookController look, ModeledEntity modeled) {
            look.setBodyYaw(currentYaw);
            look.setHeadYaw(currentYaw);
            look.setPitch(currentPitch);
            modeled.setYBodyRotImmediately(currentYaw);
            modeled.setYHeadRotImmediately(currentYaw);
            modeled.setXHeadRot(currentPitch);
        }

        private static float wrapDegrees(float deg) {
            float d = deg % 360f;
            if (d >= 180f) d -= 360f;
            if (d < -180f) d += 360f;
            return d;
        }
    }

    private static CompletableFuture<Void> preloadChunksAsync(Location center, int radius) {
        World w = center.getWorld();
        if (w == null) return CompletableFuture.completedFuture(null);
        int cx = ((int) Math.floor(center.getX())) >> 4;
        int cz = ((int) Math.floor(center.getZ())) >> 4;
        List<CompletableFuture<?>> futures = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                futures.add(w.getChunkAtAsync(cx + dx, cz + dz, true));
            }
        }
        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
    }

    private static void preloadAheadChunksAsync(Location curLoc, Location parkLoc) {
        World w = curLoc.getWorld();
        if (w == null || parkLoc.getWorld() == null || !w.equals(parkLoc.getWorld())) return;
        Vector diff = new Vector(parkLoc.getX() - curLoc.getX(), 0.0, parkLoc.getZ() - curLoc.getZ());
        double len = diff.length();
        if (len < 16.0) return;
        Vector dir = diff.multiply(1.0 / len);
        for (double dist : new double[]{44.0, 84.0}) {
            if (dist > len + 16.0) break;
            Location ahead = new Location(w, curLoc.getX() + dir.getX() * dist, curLoc.getY(), curLoc.getZ() + dir.getZ() * dist);
            int cx = ((int) Math.floor(ahead.getX())) >> 4;
            int cz = ((int) Math.floor(ahead.getZ())) >> 4;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (!w.isChunkLoaded(cx + dx, cz + dz)) {
                        w.getChunkAtAsync(cx + dx, cz + dz, true);
                    }
                }
            }
        }
    }

    private static double computeCruiseAltitude(Location departLoc, Location parkLoc, Location curLoc, double distToPark) {
        double highSky = Math.max(departLoc.getY() + 18.0, parkLoc.getY() + 14.0);
        if (distToPark > 75.0) {
            return Math.max(curLoc.getY(), highSky);
        }
        double t = Math.max(0.0, Math.min(1.0, (distToPark - 24.0) / 51.0));
        return (parkLoc.getY() + 6.0) + (highSky - (parkLoc.getY() + 6.0)) * t;
    }

    private static List<Location> planCruiseSegment(Location curLoc, Location parkLoc, double desiredY) {
        World w = curLoc.getWorld();
        if (w == null) return List.of(curLoc.clone());
        Vector horiz = new Vector(parkLoc.getX() - curLoc.getX(), 0.0, parkLoc.getZ() - curLoc.getZ());
        double dist = horiz.length();
        if (dist < 4.0) return List.of(parkLoc.clone().add(0.0, 0.25, 0.0));
        double lookDist = Math.min(54.0, Math.max(18.0, dist - 12.0));
        Vector dir = horiz.multiply(1.0 / dist);
        Location rawTarget = new Location(w,
                curLoc.getX() + dir.getX() * lookDist,
                desiredY,
                curLoc.getZ() + dir.getZ() * lookDist);

        // If target chunk isn't loaded yet, clamp lookahead into loaded air
        while (lookDist > 14.0 && !w.isChunkLoaded(((int) Math.floor(rawTarget.getX())) >> 4, ((int) Math.floor(rawTarget.getZ())) >> 4)) {
            lookDist -= 10.0;
            rawTarget.setX(curLoc.getX() + dir.getX() * lookDist);
            rawTarget.setZ(curLoc.getZ() + dir.getZ() * lookDist);
        }
        // Lift target Y cleanly if target cell happens to sit inside a tall tower
        int tx = (int) Math.floor(rawTarget.getX());
        int tz = (int) Math.floor(rawTarget.getZ());
        int ty = (int) Math.floor(rawTarget.getY());
        for (int lift = 0; lift <= 28; lift += 2) {
            if (isCellNavigable(w, tx, ty + lift, tz)) {
                rawTarget.setY(ty + lift + 0.2);
                break;
            }
        }
        if (hasClearFlightCorridor(w, curLoc, rawTarget)) {
            return List.of(curLoc.clone(), rawTarget);
        }
        int minY = (int) Math.floor(Math.min(curLoc.getY(), desiredY) - 6.0);
        int maxY = (int) Math.floor(Math.max(curLoc.getY(), desiredY) + 42.0);
        List<Location> routed = planDirectOpenPath(curLoc, rawTarget, 4, 950, minY, maxY);
        if (routed.size() >= 2) return routed;
        return List.of(curLoc.clone(), rawTarget);
    }

    private static List<Location> planDirectOpenPath(Location startLoc, Location goalLoc, int step, int maxExpansions) {
        int minY = (int) Math.floor(Math.min(startLoc.getY(), goalLoc.getY()) - 6.0);
        int maxY = (int) Math.floor(Math.max(startLoc.getY(), goalLoc.getY()) + 32.0);
        return planDirectOpenPath(startLoc, goalLoc, step, maxExpansions, minY, maxY);
    }

    private static List<Location> planDirectOpenPath(
            Location startLoc, Location goalLoc, int step, int maxExpansions, int minY, int maxY) {
        World w = startLoc.getWorld();
        if (w == null || goalLoc.getWorld() == null || !w.equals(goalLoc.getWorld())) return List.of();
        if (hasClearFlightCorridor(w, startLoc, goalLoc)) {
            return new ArrayList<>(List.of(startLoc.clone(), goalLoc.clone()));
        }

        int sx = (int) Math.floor(startLoc.getX());
        int sy = (int) Math.floor(startLoc.getY() + 0.3);
        int sz = (int) Math.floor(startLoc.getZ());
        int gx = (int) Math.floor(goalLoc.getX());
        int gy = (int) Math.floor(goalLoc.getY() + 0.3);
        int gz = (int) Math.floor(goalLoc.getZ());

        long startKey = packCell(sx, sy, sz);
        PriorityQueue<PathNode> open = new PriorityQueue<>();
        Map<Long, Double> gCost = new HashMap<>(512);
        Map<Long, Long> parent = new HashMap<>(512);
        Map<Long, int[]> coords = new HashMap<>(512);

        gCost.put(startKey, 0.0);
        coords.put(startKey, new int[]{sx, sy, sz});
        double initH = Math.sqrt((gx - sx) * (gx - sx) + (gy - sy) * (gy - sy) + (gz - sz) * (gz - sz));
        open.add(new PathNode(sx, sy, sz, startKey, initH * 1.25));

        long bestKey = startKey;
        double bestDistSq = Double.MAX_VALUE;
        long reachedGoalKey = -1L;

        int expansions = 0;
        double boundSq = Math.pow(initH + 32.0, 2);
        while (!open.isEmpty() && expansions < maxExpansions) {
            PathNode cur = open.poll();
            Double recordedG = gCost.get(cur.key);
            if (recordedG == null) continue;
            expansions++;

            double remSq = (gx - cur.x) * (gx - cur.x) + (gy - cur.y) * (gy - cur.y) + (gz - cur.z) * (gz - cur.z);
            if (remSq < bestDistSq) {
                bestDistSq = remSq;
                bestKey = cur.key;
            }
            if (remSq <= (step + 1.5) * (step + 1.5)) {
                reachedGoalKey = cur.key;
                break;
            }

            for (int dx = -step; dx <= step; dx += step) {
                for (int dz = -step; dz <= step; dz += step) {
                    for (int dy = -step; dy <= step; dy += step) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        int nx = cur.x + dx;
                        int ny = cur.y + dy;
                        int nz = cur.z + dz;
                        if (ny < minY || ny > maxY) continue;
                        double dStartSq = (nx - sx) * (nx - sx) + (ny - sy) * (ny - sy) + (nz - sz) * (nz - sz);
                        if (dStartSq > boundSq) continue;
                        if (!isFlightStepClear(w, cur.x, cur.y, cur.z, nx, ny, nz)) continue;

                        double stepLen = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        double wallPen = cellClearancePenalty(w, nx, ny, nz);
                        double tentativeG = recordedG + stepLen + wallPen;
                        long nKey = packCell(nx, ny, nz);
                        Double prevG = gCost.get(nKey);
                        if (prevG == null || tentativeG < prevG) {
                            gCost.put(nKey, tentativeG);
                            parent.put(nKey, cur.key);
                            coords.putIfAbsent(nKey, new int[]{nx, ny, nz});
                            double h = Math.sqrt((gx - nx) * (gx - nx) + (gy - ny) * (gy - ny) + (gz - nz) * (gz - nz));
                            open.add(new PathNode(nx, ny, nz, nKey, tentativeG + h * 1.25));
                        }
                    }
                }
            }
        }

        long endKey = reachedGoalKey != -1L ? reachedGoalKey : bestKey;
        List<Location> raw = reconstructPath(w, endKey, startKey, parent, coords);
        if (raw.isEmpty()) return List.of();
        raw.set(0, startLoc.clone());
        if (reachedGoalKey != -1L && hasClearFlightCorridor(w, raw.get(raw.size() - 1), goalLoc)) {
            raw.add(goalLoc.clone());
        }
        return smoothPathLos(w, raw);
    }

    private record PathNode(int x, int y, int z, long key, double f) implements Comparable<PathNode> {
        @Override
        public int compareTo(@NotNull PathNode o) {
            return Double.compare(this.f, o.f);
        }
    }

    private static List<Location> planDeparturePath(Location departLoc, @Nullable Location towardTarget) {
        World w = departLoc.getWorld();
        if (w == null) return List.of(departLoc.clone());

        int sx = (int) Math.floor(departLoc.getX());
        int sy = (int) Math.floor(departLoc.getY() + 0.5);
        int sz = (int) Math.floor(departLoc.getZ());
        if (isCellNavigable(w, sx, sy + 1, sz)) {
            sy = sy + 1;
        }

        Vector fwd = horizontalUnitDir(departLoc.getYaw());
        Vector prefDir = fwd.clone();
        if (towardTarget != null && towardTarget.getWorld() != null && towardTarget.getWorld().equals(w)) {
            Vector toDest = new Vector(towardTarget.getX() - departLoc.getX(), 0.0, towardTarget.getZ() - departLoc.getZ());
            if (toDest.lengthSquared() > 25.0 * 25.0) {
                prefDir = fwd.clone().multiply(0.35).add(toDest.normalize().multiply(0.65)).normalize();
            }
        }

        // Stage 1 (fine 2-block A*): cleanly exit tight bay/doorway/walls into open sky (16..28 blocks)
        List<Location> stage1 = runBoundedAStar(
                w, sx, sy, sz, sx, sy, sz,
                new Vector(prefDir.getX(), 0.45, prefDir.getZ()).normalize(),
                2, 22.0, 28.0, sy - 3, sy + 32, 1200, true
        );
        if (stage1.isEmpty()) {
            return List.of(
                    departLoc.clone().add(0.0, 0.35, 0.0),
                    computeSafeTakeoff(departLoc, 6.0, 2.0)
            );
        }

        Location exitLoc = stage1.get(stage1.size() - 1);
        int ex = (int) Math.floor(exitLoc.getX());
        int ey = (int) Math.floor(exitLoc.getY());
        int ez = (int) Math.floor(exitLoc.getZ());

        // Stage 2 (macro 6-block A*): cruise ~195-210 blocks over LowerCity buildings/skyline
        List<Location> combined = new ArrayList<>(stage1);
        if (hasOpenSkyAbove(w, ex, ey, ez) || exitLoc.distance(departLoc) >= 8.0) {
            List<Location> stage2 = runBoundedAStar(
                    w, ex, ey, ez, sx, sy, sz,
                    new Vector(prefDir.getX(), 0.14, prefDir.getZ()).normalize(),
                    6, 195.0, 215.0, sy - 4, sy + 68, 1800, false
            );
            if (stage2.size() > 1) {
                for (int i = 1; i < stage2.size(); i++) {
                    combined.add(stage2.get(i));
                }
            }
        }

        combined.set(0, departLoc.clone().add(0.0, 0.3, 0.0));
        return smoothPathLos(w, combined);
    }

    private static List<Location> runBoundedAStar(
            World w, int startX, int startY, int startZ,
            int originX, int originY, int originZ,
            Vector goalBias, int step, double targetDistFromOrigin, double maxRadiusFromOrigin,
            int minY, int maxY, int maxExpansions, boolean stopOnSkyExit
    ) {
        long startKey = packCell(startX, startY, startZ);
        PriorityQueue<PathNode> open = new PriorityQueue<>();
        Map<Long, Double> gCost = new HashMap<>(1024);
        Map<Long, Long> parent = new HashMap<>(1024);
        Map<Long, int[]> coords = new HashMap<>(1024);

        gCost.put(startKey, 0.0);
        coords.put(startKey, new int[]{startX, startY, startZ});
        open.add(new PathNode(startX, startY, startZ, startKey, targetDistFromOrigin));

        long bestGoalKey = startKey;
        double bestGoalScore = -1e9;
        long chosenFinishKey = -1L;

        int expansions = 0;
        while (!open.isEmpty() && expansions < maxExpansions) {
            PathNode cur = open.poll();
            Double recordedG = gCost.get(cur.key);
            if (recordedG == null) continue;
            expansions++;

            double dxFromOrigin = cur.x - originX;
            double dyFromOrigin = cur.y - originY;
            double dzFromOrigin = cur.z - originZ;
            double distFromOrigin = Math.sqrt(dxFromOrigin * dxFromOrigin + dyFromOrigin * dyFromOrigin + dzFromOrigin * dzFromOrigin);
            boolean skyClear = hasOpenSkyAbove(w, cur.x, cur.y, cur.z);
            double progressScore = distFromOrigin
                    + (dxFromOrigin * goalBias.getX() + dzFromOrigin * goalBias.getZ()) * 0.45
                    + Math.min(24.0, Math.max(0.0, dyFromOrigin)) * 0.28
                    + (skyClear ? 10.0 : 0.0);

            if (progressScore > bestGoalScore) {
                bestGoalScore = progressScore;
                bestGoalKey = cur.key;
            }
            if (stopOnSkyExit) {
                if ((distFromOrigin >= 16.0 && skyClear) || distFromOrigin >= targetDistFromOrigin) {
                    chosenFinishKey = cur.key;
                    break;
                }
            } else if (distFromOrigin >= targetDistFromOrigin - 8.0 && (skyClear || distFromOrigin >= targetDistFromOrigin)) {
                chosenFinishKey = cur.key;
                break;
            }

            for (int dx = -step; dx <= step; dx += step) {
                for (int dz = -step; dz <= step; dz += step) {
                    for (int dy = -step; dy <= step; dy += step) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        int nx = cur.x + dx;
                        int ny = cur.y + dy;
                        int nz = cur.z + dz;
                        if (ny < minY || ny > maxY) continue;

                        double nDistSq = (nx - originX) * (nx - originX)
                                + (ny - originY) * (ny - originY)
                                + (nz - originZ) * (nz - originZ);
                        if (nDistSq > maxRadiusFromOrigin * maxRadiusFromOrigin) continue;

                        if (!isFlightStepClear(w, cur.x, cur.y, cur.z, nx, ny, nz)) continue;

                        double moveLen = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        double wallPen = cellClearancePenalty(w, nx, ny, nz);
                        double dotBias = (dx * goalBias.getX() + dy * goalBias.getY() + dz * goalBias.getZ()) / Math.max(1.0, moveLen);
                        double alignmentCost = Math.max(0.0, 1.0 - dotBias) * (step * 0.55);
                        double tentativeG = recordedG + moveLen + wallPen + alignmentCost;

                        long nKey = packCell(nx, ny, nz);
                        Double prevG = gCost.get(nKey);
                        if (prevG == null || tentativeG < prevG) {
                            gCost.put(nKey, tentativeG);
                            parent.put(nKey, cur.key);
                            coords.putIfAbsent(nKey, new int[]{nx, ny, nz});
                            double dOriginN = Math.sqrt(nDistSq);
                            double remH = Math.max(0.0, targetDistFromOrigin - dOriginN);
                            double skyBonus = hasOpenSkyAbove(w, nx, ny, nz) ? 0.0 : 3.5;
                            open.add(new PathNode(nx, ny, nz, nKey, tentativeG + remH * 1.25 + skyBonus));
                        }
                    }
                }
            }
        }

        long endKey = chosenFinishKey != -1L ? chosenFinishKey : bestGoalKey;
        return reconstructPath(w, endKey, startKey, parent, coords);
    }

    private static List<Location> planArrivalPath(Location parkLoc) {
        World w = parkLoc.getWorld();
        if (w == null) return List.of(parkLoc.clone());

        int gx = (int) Math.floor(parkLoc.getX());
        int gy = (int) Math.floor(parkLoc.getY() + 0.4);
        int gz = (int) Math.floor(parkLoc.getZ());

        Vector backDir = horizontalUnitDir(parkLoc.getYaw()).multiply(-1.0);
        Vector prefApproach = new Vector(backDir.getX(), 0.38, backDir.getZ()).normalize();

        final int maxExpansions = 1200;
        long startKey = packCell(gx, gy, gz);
        PriorityQueue<PathNode> open = new PriorityQueue<>();
        Map<Long, Double> gCost = new HashMap<>(512);
        Map<Long, Long> parent = new HashMap<>(512);
        Map<Long, int[]> coords = new HashMap<>(512);

        gCost.put(startKey, 0.0);
        coords.put(startKey, new int[]{gx, gy, gz});
        open.add(new PathNode(gx, gy, gz, startKey, 16.0));

        long bestKey = startKey;
        double bestScore = -1e9;
        int expansions = 0;

        while (!open.isEmpty() && expansions < maxExpansions) {
            PathNode cur = open.poll();
            Double recordedG = gCost.get(cur.key);
            if (recordedG == null) continue;
            expansions++;

            double dx = cur.x - gx;
            double dy = cur.y - gy;
            double dz = cur.z - gz;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double dot = dx * prefApproach.getX() + dy * prefApproach.getY() + dz * prefApproach.getZ();
            double score = Math.min(18.0, dist) + dot * 0.55 - cellClearancePenalty(w, cur.x, cur.y, cur.z);
            if (score > bestScore && dist >= 2.5) {
                bestScore = score;
                bestKey = cur.key;
            }
            if (dist >= 15.0 && dot >= 8.0) {
                bestKey = cur.key;
                break;
            }

            for (int ox = -2; ox <= 2; ox += 2) {
                for (int oz = -2; oz <= 2; oz += 2) {
                    for (int oy = 0; oy <= 2; oy += 2) {
                        if (ox == 0 && oy == 0 && oz == 0) continue;
                        int nx = cur.x + ox;
                        int ny = cur.y + oy;
                        int nz = cur.z + oz;
                        if (ny < gy || ny > gy + 12) continue;
                        double dSq = (nx - gx) * (nx - gx) + (ny - gy) * (ny - gy) + (nz - gz) * (nz - gz);
                        if (dSq > 20 * 20) continue;
                        if (!isFlightStepClear(w, cur.x, cur.y, cur.z, nx, ny, nz)) continue;

                        double stepLen = Math.sqrt(ox * ox + oy * oy + oz * oz);
                        double wallPen = cellClearancePenalty(w, nx, ny, nz);
                        double tentativeG = recordedG + stepLen + wallPen;
                        long nKey = packCell(nx, ny, nz);
                        Double prevG = gCost.get(nKey);
                        if (prevG == null || tentativeG < prevG) {
                            gCost.put(nKey, tentativeG);
                            parent.put(nKey, cur.key);
                            coords.putIfAbsent(nKey, new int[]{nx, ny, nz});
                            double remH = Math.max(0.0, 16.0 - Math.sqrt(dSq));
                            open.add(new PathNode(nx, ny, nz, nKey, tentativeG + remH));
                        }
                    }
                }
            }
        }

        List<Location> fromPark = reconstructPath(w, bestKey, startKey, parent, coords);
        if (fromPark.size() <= 1) {
            Location clearApproach = computeClearApproach(parkLoc, 8.0, 2.0);
            if (clearApproach.distanceSquared(parkLoc) < 1.0) {
                return List.of(parkLoc.clone().add(0.0, 0.25, 0.0));
            }
            return List.of(clearApproach, parkLoc.clone().add(0.0, 0.2, 0.0));
        }
        Collections.reverse(fromPark);
        fromPark.set(fromPark.size() - 1, parkLoc.clone().add(0.0, 0.2, 0.0));
        return smoothPathLos(w, fromPark);
    }

    private static List<Location> reconstructPath(
            World w, long endKey, long startKey, Map<Long, Long> parent, Map<Long, int[]> coords) {
        List<Location> out = new ArrayList<>();
        long cur = endKey;
        int safety = 0;
        while (safety++ < 512) {
            int[] c = coords.get(cur);
            if (c == null) break;
            out.add(new Location(w, c[0] + 0.5, c[1] + 0.2, c[2] + 0.5));
            if (cur == startKey) break;
            Long p = parent.get(cur);
            if (p == null) break;
            cur = p;
        }
        Collections.reverse(out);
        return out;
    }

    private static List<Location> smoothPathLos(World w, List<Location> raw) {
        if (raw.size() <= 2) return raw;
        List<Location> out = new ArrayList<>();
        out.add(raw.get(0));
        int anchorIdx = 0;
        while (anchorIdx < raw.size() - 1) {
            int farthest = anchorIdx + 1;
            for (int probe = raw.size() - 1; probe > anchorIdx + 1; probe--) {
                if (hasClearFlightCorridor(w, raw.get(anchorIdx), raw.get(probe))) {
                    farthest = probe;
                    break;
                }
            }
            out.add(raw.get(farthest));
            anchorIdx = farthest;
        }
        return out;
    }

    private static boolean hasClearFlightCorridor(World w, Location a, Location b) {
        double dist = a.distance(b);
        if (dist <= 1.0) return true;
        int steps = Math.max(2, (int) Math.ceil(dist / 0.65));
        for (int i = 1; i < steps; i++) {
            double t = i / (double) steps;
            double x = a.getX() + (b.getX() - a.getX()) * t;
            double y = a.getY() + (b.getY() - a.getY()) * t;
            double z = a.getZ() + (b.getZ() - a.getZ()) * t;
            if (!isPassableStandVolume(w, x, y, z)) return false;
        }
        return true;
    }

    private static boolean isFlightStepClear(World w, int x1, int y1, int z1, int x2, int y2, int z2) {
        int maxDelta = Math.max(Math.abs(x2 - x1), Math.max(Math.abs(y2 - y1), Math.abs(z2 - z1)));
        int samples = Math.max(2, maxDelta / 2);
        for (int i = 1; i <= samples; i++) {
            int ix = x1 + (int) Math.round((x2 - x1) * (i / (double) samples));
            int iy = y1 + (int) Math.round((y2 - y1) * (i / (double) samples));
            int iz = z1 + (int) Math.round((z2 - z1) * (i / (double) samples));
            if (!isCellNavigable(w, ix, iy, iz)) return false;
        }
        return true;
    }

    private static boolean isCellNavigable(World w, int bx, int by, int bz) {
        if (!w.isChunkLoaded(bx >> 4, bz >> 4)) return false;
        return w.getBlockAt(bx, by, bz).isPassable()
                && w.getBlockAt(bx, by + 1, bz).isPassable()
                && w.getBlockAt(bx, by + 2, bz).isPassable();
    }

    private static double cellClearancePenalty(World w, int bx, int by, int bz) {
        if (!w.isChunkLoaded((bx + 1) >> 4, (bz + 1) >> 4) || !w.isChunkLoaded((bx - 1) >> 4, (bz - 1) >> 4)) {
            return 0.0;
        }
        int solidNeighbors = 0;
        if (!w.getBlockAt(bx + 1, by + 1, bz).isPassable()) solidNeighbors++;
        if (!w.getBlockAt(bx - 1, by + 1, bz).isPassable()) solidNeighbors++;
        if (!w.getBlockAt(bx, by + 1, bz + 1).isPassable()) solidNeighbors++;
        if (!w.getBlockAt(bx, by + 1, bz - 1).isPassable()) solidNeighbors++;
        if (!w.getBlockAt(bx, by + 3, bz).isPassable()) solidNeighbors += 2;
        return solidNeighbors * 1.4;
    }

    private static boolean hasOpenSkyAbove(World w, int bx, int by, int bz) {
        if (!w.isChunkLoaded(bx >> 4, bz >> 4)) return false;
        for (int dy = 3; dy <= 10; dy++) {
            if (!w.getBlockAt(bx, by + dy, bz).isPassable()) return false;
        }
        return true;
    }

    private static long packCell(int x, int y, int z) {
        long lx = ((long) (x + 1_000_000)) & 0x1FFFFFL;
        long ly = ((long) (y + 2048)) & 0xFFFFFL;
        long lz = ((long) (z + 1_000_000)) & 0x1FFFFFL;
        return (lx << 41) | (ly << 21) | lz;
    }

    private void cancelBikeRide(UUID uid, boolean restoreSafe) {
        ActiveBikeRide ride = activeBikeRides.remove(uid);
        if (ride == null) return;
        ride.finished = true;
        ride.allowDismount = true;
        if (ride.task != null) {
            try { ride.task.cancel(); } catch (Throwable ignored) {}
            ride.task = null;
        }
        Player rider = Bukkit.getPlayer(uid);
        SlumsBikeModelBridge.dismountAll(ride.rideAnchor, rider);
        if (ride.rideAnchor != null) {
            SlumsBikeModelBridge.destroyBikeModel(ride.rideAnchor);
            ride.rideAnchor = null;
        }
        if (rider != null && rider.isOnline()) {
            rider.removePotionEffect(PotionEffectType.BLINDNESS);
            rider.removePotionEffect(PotionEffectType.DARKNESS);
            restoreHiddenEntitiesForRider(rider, ride);
            if (restoreSafe && plugin.isEnabled() && ride.fallbackLoc != null && ride.fallbackLoc.getWorld() != null) {
                directTeleportNoTpEffect(rider, ride.fallbackLoc);
            }
        }
    }

    private void hideBikeEntitiesForRider(Player p, ActiveBikeRide ride, @Nullable List<UUID> ids) {
        if (ids == null || ids.isEmpty()) return;
        for (UUID eid : ids) {
            Entity ent = Bukkit.getEntity(eid);
            if (ent != null && ent.isValid()) {
                try {
                    p.hideEntity(plugin, ent);
                    if (!ride.hiddenEntityIds.contains(eid)) ride.hiddenEntityIds.add(eid);
                } catch (Throwable ignored) {}
            }
        }
    }

    private void restoreHiddenEntitiesForRider(Player p, ActiveBikeRide ride) {
        for (UUID eid : ride.hiddenEntityIds) {
            Entity ent = Bukkit.getEntity(eid);
            if (ent != null && ent.isValid()) {
                try { p.showEntity(plugin, ent); } catch (Throwable ignored) {}
            }
        }
        ride.hiddenEntityIds.clear();
    }

    private static Vector horizontalUnitDir(float yawDeg) {
        double rad = Math.toRadians(yawDeg);
        double vx = -Math.sin(rad);
        double vz = Math.cos(rad);
        double len = Math.sqrt(vx * vx + vz * vz);
        return len > 1e-6 ? new Vector(vx / len, 0.0, vz / len) : new Vector(0.0, 0.0, 1.0);
    }

    private static boolean isPassableStandVolume(World w, double x, double y, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        if (!w.isChunkLoaded(bx >> 4, bz >> 4)) return false;
        int by0 = (int) Math.floor(y + 0.15);
        int by1 = (int) Math.floor(y + 1.05);
        int by2 = (int) Math.floor(y + 1.75);
        return w.getBlockAt(bx, by0, bz).isPassable()
                && w.getBlockAt(bx, by1, bz).isPassable()
                && w.getBlockAt(bx, by2, bz).isPassable();
    }

    private static Location computeSafeTakeoff(Location origin, double maxFwd, double maxLift) {
        World w = origin.getWorld();
        if (w == null) return origin.clone();
        Vector fwd = horizontalUnitDir(origin.getYaw());
        double safeLift = 0.0;
        for (double h = 0.35; h <= maxLift; h += 0.35) {
            if (isPassableStandVolume(w, origin.getX(), origin.getY() + h, origin.getZ())) {
                safeLift = h;
            } else {
                break;
            }
        }
        double safeFwd = 0.0;
        for (double d = 0.5; d <= maxFwd; d += 0.5) {
            double tx = origin.getX() + fwd.getX() * d;
            double tz = origin.getZ() + fwd.getZ() * d;
            if (isPassableStandVolume(w, tx, origin.getY() + safeLift, tz)) {
                safeFwd = d;
            } else {
                break;
            }
        }
        return new Location(w, origin.getX() + fwd.getX() * safeFwd, origin.getY() + safeLift,
                origin.getZ() + fwd.getZ() * safeFwd, origin.getYaw(), origin.getPitch());
    }

    private static Location computeClearApproach(Location parkLoc, double desiredBackDist, double desiredLift) {
        World w = parkLoc.getWorld();
        if (w == null) return parkLoc.clone();
        Vector back = horizontalUnitDir(parkLoc.getYaw()).multiply(-1.0);
        double safeLift = 0.0;
        for (double h = 0.35; h <= desiredLift; h += 0.35) {
            if (isPassableStandVolume(w, parkLoc.getX(), parkLoc.getY() + h, parkLoc.getZ())) {
                safeLift = h;
            } else {
                break;
            }
        }
        double bestDist = 0.0;
        for (double d = 0.5; d <= desiredBackDist; d += 0.5) {
            double tx = parkLoc.getX() + back.getX() * d;
            double tz = parkLoc.getZ() + back.getZ() * d;
            if (isPassableStandVolume(w, tx, parkLoc.getY() + safeLift, tz)) {
                bestDist = d;
            } else {
                break;
            }
        }
        if (bestDist < 1.2) {
            Vector alt = horizontalUnitDir(parkLoc.getYaw() + 90f);
            for (double d = 0.5; d <= 3.5; d += 0.5) {
                double tx = parkLoc.getX() + alt.getX() * d;
                double tz = parkLoc.getZ() + alt.getZ() * d;
                if (isPassableStandVolume(w, tx, parkLoc.getY() + safeLift, tz)) {
                    return new Location(w, tx, parkLoc.getY() + safeLift, tz, parkLoc.getYaw(), 4f);
                }
            }
        }
        return new Location(w, parkLoc.getX() + back.getX() * bestDist, parkLoc.getY() + safeLift,
                parkLoc.getZ() + back.getZ() * bestDist, parkLoc.getYaw(), 4f);
    }

    private static Location computeFinalDropSpot(Location parkLoc, Location hint, boolean returningToSlums) {
        World w = parkLoc.getWorld();
        if (w == null) return hint.clone();
        if (!returningToSlums && hint.getWorld() != null && hint.getWorld().equals(w)) {
            double hSq = Math.pow(hint.getX() - parkLoc.getX(), 2) + Math.pow(hint.getZ() - parkLoc.getZ(), 2);
            if (hSq >= 0.4 * 0.4) {
                return snapToSafeFloorTop(hint.clone());
            }
        }
        Location parkCenter = parkLoc.clone().subtract(horizontalUnitDir(parkLoc.getYaw()).multiply(1.50));
        Vector towardHint = null;
        if (hint.getWorld() != null && hint.getWorld().equals(w)) {
            Vector diff = new Vector(hint.getX() - parkCenter.getX(), 0.0, hint.getZ() - parkCenter.getZ());
            if (diff.lengthSquared() > 0.04) {
                towardHint = diff.normalize();
            }
        }
        List<Vector> dirs = new ArrayList<>();
        if (towardHint != null) dirs.add(towardHint);
        Vector right = horizontalUnitDir(parkLoc.getYaw() + 90f);
        Vector left = horizontalUnitDir(parkLoc.getYaw() - 90f);
        Vector behind = horizontalUnitDir(parkLoc.getYaw() + 180f);
        Vector ahead = horizontalUnitDir(parkLoc.getYaw());
        dirs.add(right);
        dirs.add(left);
        dirs.add(ahead);
        dirs.add(behind);
        for (Vector dir : dirs) {
            for (double dist : new double[]{2.15, 1.75, 1.4}) {
                double tx = parkCenter.getX() + dir.getX() * dist;
                double tz = parkCenter.getZ() + dir.getZ() * dist;
                Location candidate = snapToSafeFloorTop(new Location(w, tx, parkLoc.getY(), tz));
                if (hasStandHeadroomAt(w, (int) Math.floor(tx), (int) Math.floor(tz), candidate.getY())) {
                    candidate.setYaw(yawLookingAt(tx, tz, parkCenter.getX(), parkCenter.getZ()));
                    candidate.setPitch(4f);
                    return candidate;
                }
            }
        }
        return snapToSafeFloorTop(parkLoc.clone());
    }

    private static Location snapToSafeFloorTop(Location raw) {
        Location out = raw.clone();
        World w = out.getWorld();
        if (w == null) return out;
        int bx = (int) Math.floor(out.getX());
        int bz = (int) Math.floor(out.getZ());
        int baseY = (int) Math.floor(out.getY());

        double bestTopY = Double.NaN;
        double bestDiff = Double.MAX_VALUE;
        for (int by = baseY + 3; by >= baseY - 4; by--) {
            Block floorBlk = w.getBlockAt(bx, by, bz);
            var boxes = floorBlk.getCollisionShape().getBoundingBoxes();
            if (boxes.isEmpty()) continue;
            double maxBoxY = 0.0;
            for (var box : boxes) {
                if (box.getMaxY() > maxBoxY) maxBoxY = box.getMaxY();
            }
            double topY = by + maxBoxY;
            if (hasStandHeadroomAt(w, bx, bz, topY)) {
                double diff = Math.abs(topY - out.getY());
                if (diff < bestDiff) {
                    bestDiff = diff;
                    bestTopY = topY;
                }
            }
        }
        if (!Double.isNaN(bestTopY)) {
            out.setY(bestTopY + 0.05);
        } else {
            out.setY(Math.ceil(out.getY()) + 0.05);
        }
        return out;
    }

    private static boolean hasStandHeadroomAt(World w, int bx, int bz, double feetY) {
        double headBottom = feetY + 0.12;
        double headTop = feetY + 1.82;
        int minY = (int) Math.floor(headBottom);
        int maxY = (int) Math.floor(headTop);
        for (int by = minY; by <= maxY; by++) {
            Block blk = w.getBlockAt(bx, by, bz);
            for (var box : blk.getCollisionShape().getBoundingBoxes()) {
                double bMin = by + box.getMinY();
                double bMax = by + box.getMaxY();
                if (bMax > headBottom && bMin < headTop) return false;
            }
        }
        return true;
    }

    private static float yawLookingAt(double fromX, double fromZ, double toX, double toZ) {
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private void exitToSlumsOrigin(Player p, long now) {
        PortalPoint origin = resolveReturnOriginDoor(p, true);
        if (origin != null && Bukkit.getWorld(origin.world()) != null) {
            String doorKey = origin.id().toLowerCase(Locale.ROOT);
            DoorGate gate = worldService.getPortalSecretDoors().get(doorKey);
            if (gate != null) {
                SlumsWorldService.openDoorGate(gate);
                openPortalDoorsUntil.put(doorKey, now + 4500L);
            }
            grantVerifiedDoorAccess(p, doorKey, 18_000L, now);
            Location back = new Location(Bukkit.getWorld(origin.world()), origin.x(), origin.y(), origin.z(),
                    origin.yaw(), 0f);
            back.add(back.getDirection().setY(0).normalize().multiply(2.0));
            Location safeBack = snapToSafeFloorTop(back);
            p.setFallDistance(0f);
            p.setVelocity(new Vector(0.0, 0.0, 0.0));
            directTeleportNoTpEffect(p, safeBack);
            p.playSound(safeBack, Sound.BLOCK_IRON_DOOR_CLOSE, 0.8f, 0.9f);
            DCMessage.sendInfo(p, "Quick-warped back into &#FFFFFF" + worldService.getSlumsRegionId() + "&#BAE6FD.");
        }
    }

    private boolean handleScannerTrigger(Player p, Location loc) {
        PortalScanner matched = null;
        double bestDistSq = 1.8 * 1.8; // exact scanner coordinate only (zero adjacent wall spillover)
        for (PortalScanner ps : worldService.getPortalScanners().values()) {
            if (!loc.getWorld().getName().equalsIgnoreCase(ps.world())) continue;
            double d = Math.pow(loc.getX() - ps.x(), 2) + Math.pow(loc.getY() - ps.y(), 2) + Math.pow(loc.getZ() - ps.z(), 2);
            if (d < bestDistSq) {
                bestDistSq = d;
                matched = ps;
            }
        }
        if (matched == null) return false;

        long now = System.currentTimeMillis();
        if (now < scannerCooldownMs.getOrDefault(p.getUniqueId(), 0L)) return true;
        scannerCooldownMs.put(p.getUniqueId(), now + 900L);

        PortalLink active = worldService.getActivePortalLink();
        if (active == null) {
            p.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BASS, 0.85f, 0.7f);
            DCMessage.sendWarning(p, "No Black Market room/door route configured yet (set a room with &#FFFFFF/lc slums portal addroom <id>&#FDE047).");
            return true;
        }
        String doorKey = matched.doorId().toLowerCase(Locale.ROOT);
        boolean isCorrect = active.door().id().equalsIgnoreCase(doorKey);
        if (isCorrect) {
            DoorGate gate = worldService.getPortalSecretDoors().get(doorKey);
            if (gate != null && !gate.blocks().isEmpty()) {
                SlumsWorldService.openDoorGate(gate);
                openPortalDoorsUntil.put(doorKey, now + 10_000L);
                grantVerifiedDoorAccess(p, doorKey, 45_000L, now);
                p.playSound(loc, Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.55f);
                loc.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, loc.clone().add(0, 0.5, 0), 14, 0.25, 0.35, 0.25, 0.02);
                loc.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, loc.clone().add(0, 0.5, 0), 10, 0.25, 0.35, 0.25, 0.04);
                p.sendActionBar(ColorUtil.toComponent("&#34D399◈ SCANNER OK — Door open for 10s ◈"));
                DCMessage.sendGeneral(p, "Frequency verified! Door &#FFFFFF" + doorKey
                        + " &#0CBF93opened for &#FFFFFF10s&#0CBF93 — head inside and click the shuttle.");
            } else {
                p.playSound(loc, Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.2f);
                DCMessage.sendWarning(p, "Scanner &#FFFFFF" + doorKey
                        + " &#FDE047verified, but no 2-block door is bound! Look at the doorway and run &#FFFFFF/lc slums portal adddoor "
                        + doorKey + "&#FDE047.");
            }
        } else {
            p.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BASS, 0.85f, 0.6f);
            loc.getWorld().spawnParticle(Particle.SMOKE, loc.clone().add(0, 0.5, 0), 8, 0.2, 0.2, 0.2, 0.02);
            p.sendActionBar(ColorUtil.toComponent("&#EF4444✖ ACCESS DENIED — Wrong Black Market signal ✖"));
            DCMessage.sendError(p, "Scanner mismatch. Ask trusted locals which doorway is tuned tonight.");
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortalStep(PlayerMoveEvent event) {
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }
        Player p = event.getPlayer();
        if (activeBikeRides.containsKey(p.getUniqueId())) return;
        long now = System.currentTimeMillis();
        Location to = event.getTo();
        World w = to.getWorld();
        if (w == null) return;

        // 0. Sealed secret-bay & out-of-Slums perimeter containment
        if (w.getName().equalsIgnoreCase(worldService.getSlumsWorldName())) {
            if (worldService.isInsideSlums(to)) {
                slumsOccupants.add(p.getUniqueId());
                if (!isInsideAnySecretDoorGate(to)) {
                    lastSafeSlumsLoc.put(p.getUniqueId(), to.clone());
                }
            } else if (!isSlumsBypassActive(p)
                    && !worldService.isInsideAnyAbyssalHole(to)
                    && !isNearSpaceshipDeck(to)) {
                String nearbyDoorId = findNearestSealedBayDoorId(to, 26.0);
                if (nearbyDoorId != null) {
                    String doorKey = nearbyDoorId.toLowerCase(Locale.ROOT);
                    if (now <= openPortalDoorsUntil.getOrDefault(doorKey, 0L)) {
                        grantVerifiedDoorAccess(p, doorKey, 45_000L, now);
                    } else if (!isDoorAuthorizedForPlayer(p, doorKey, now)) {
                        if (recallToSlums(p, "This concealed shuttle bay is sealed! Open its frequency scanner first.")) {
                            event.setCancelled(true);
                        }
                        return;
                    }
                } else if (slumsOccupants.contains(p.getUniqueId()) || worldService.isInsideSlums(event.getFrom())) {
                    if (recallToSlums(p, "You cannot leave the Slums perimeter outside authorized exits.")) {
                        event.setCancelled(true);
                    }
                    return;
                }
            } else if (worldService.isInsideAnyAbyssalHole(to) || isNearSpaceshipDeck(to)) {
                slumsOccupants.remove(p.getUniqueId());
            }
        } else {
            slumsOccupants.remove(p.getUniqueId());
        }

        if (now < portalCooldownMs.getOrDefault(p.getUniqueId(), 0L)) return;

        // Stepping into an unsealed doorway reminds player to right-click the parked Sci-Fi Bike (never auto-warps)
        for (PortalPoint door : worldService.getPortalDoors().values()) {
            if (!w.getName().equalsIgnoreCase(door.world())) continue;
            double horizSq = Math.pow(to.getX() - door.x(), 2) + Math.pow(to.getZ() - door.z(), 2);
            if (horizSq > 2.25 || Math.abs(to.getY() - door.y()) > 1.8) continue;
            String doorKey = door.id().toLowerCase(Locale.ROOT);
            if (now <= openPortalDoorsUntil.getOrDefault(doorKey, 0L)) {
                grantVerifiedDoorAccess(p, doorKey, 45_000L, now);
                portalCooldownMs.put(p.getUniqueId(), now + 2500L);
                p.sendActionBar(ColorUtil.toComponent("&#34D399Right-Click the parked Sci-Fi Bike to ride to the Black Market!"));
            }
            return;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortalTeleportGuard(PlayerTeleportEvent event) {
        Player p = event.getPlayer();
        if (p.hasMetadata("no_tpeffect") || isSlumsBypassActive(p) || activeBikeRides.containsKey(p.getUniqueId())) return;
        Location to = event.getTo();
        if (to == null || to.getWorld() == null) return;
        if (!to.getWorld().getName().equalsIgnoreCase(worldService.getSlumsWorldName())) {
            slumsOccupants.remove(p.getUniqueId());
            return;
        }
        if (worldService.isInsideSlums(to) || worldService.isInsideAnyAbyssalHole(to) || isNearSpaceshipDeck(to)) {
            if (worldService.isInsideSlums(to)) slumsOccupants.add(p.getUniqueId());
            else slumsOccupants.remove(p.getUniqueId());
            return;
        }
        String nearbyDoorId = findNearestSealedBayDoorId(to, 26.0);
        if (nearbyDoorId != null && !isDoorAuthorizedForPlayer(p, nearbyDoorId, System.currentTimeMillis())) {
            event.setCancelled(true);
            p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 0.7f, 0.6f);
            DCMessage.sendError(p, "Cannot warp into a sealed Syndicate shuttle bay without opening its scanner first.");
        } else {
            slumsOccupants.remove(p.getUniqueId());
        }
    }

    private void tickSealedPortalPerimeter(long now) {
        World slumsWorld = Bukkit.getWorld(worldService.getSlumsWorldName());
        if (slumsWorld == null) return;
        for (Player p : slumsWorld.getPlayers()) {
            if (!p.isOnline() || p.isDead() || isSlumsBypassActive(p) || activeBikeRides.containsKey(p.getUniqueId())) continue;
            Location loc = p.getLocation();
            if (worldService.isInsideSlums(loc)) {
                slumsOccupants.add(p.getUniqueId());
                continue;
            }
            if (worldService.isInsideAnyAbyssalHole(loc) || isNearSpaceshipDeck(loc)) {
                slumsOccupants.remove(p.getUniqueId());
                continue;
            }
            String nearbyDoorId = findNearestSealedBayDoorId(loc, 26.0);
            if (nearbyDoorId != null) {
                String doorKey = nearbyDoorId.toLowerCase(Locale.ROOT);
                if (now <= openPortalDoorsUntil.getOrDefault(doorKey, 0L)) {
                    grantVerifiedDoorAccess(p, doorKey, 45_000L, now);
                    continue;
                }
                if (!isDoorAuthorizedForPlayer(p, doorKey, now)) {
                    recallToSlums(p, "Sealed shuttle bay access expired — returned to " + worldService.getSlumsRegionId() + ".");
                }
            } else if (slumsOccupants.contains(p.getUniqueId())) {
                recallToSlums(p, "You slipped outside the Slums perimeter — returned to " + worldService.getSlumsRegionId() + ".");
            }
        }
    }

    private boolean isInsideAnySecretDoorGate(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        String wName = loc.getWorld().getName();
        int bx = loc.getBlockX(), by = loc.getBlockY(), bz = loc.getBlockZ();
        for (DoorGate gate : worldService.getPortalSecretDoors().values()) {
            if (!wName.equalsIgnoreCase(gate.world())) continue;
            for (BlockCoord db : gate.blocks()) {
                if (db.x() == bx && Math.abs(db.y() - by) <= 1 && db.z() == bz) return true;
            }
        }
        return false;
    }

    private boolean isNearSpaceshipDeck(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        String wName = loc.getWorld().getName();
        double limitSq = 65.0 * 65.0;
        for (PortalPoint room : worldService.getPortalRooms().values()) {
            if (!wName.equalsIgnoreCase(room.world())) continue;
            double hSq = Math.pow(loc.getX() - room.x(), 2) + Math.pow(loc.getZ() - room.z(), 2);
            if (hSq <= limitSq && Math.abs(loc.getY() - room.y()) <= 28.0) return true;
        }
        for (PortalPoint exit : worldService.getPortalExits().values()) {
            if (!wName.equalsIgnoreCase(exit.world())) continue;
            double hSq = Math.pow(loc.getX() - exit.x(), 2) + Math.pow(loc.getZ() - exit.z(), 2);
            if (hSq <= limitSq && Math.abs(loc.getY() - exit.y()) <= 28.0) return true;
        }
        return false;
    }

    private @Nullable String findNearestSealedBayDoorId(Location loc, double maxRadius) {
        if (loc == null || loc.getWorld() == null) return null;
        String wName = loc.getWorld().getName();
        double maxHorizSq = maxRadius * maxRadius;
        double bestDistSq = Double.MAX_VALUE;
        String bestDoorId = null;

        for (PortalPoint ship : worldService.getPortalShips().values()) {
            if (!wName.equalsIgnoreCase(ship.world())) continue;
            if (Math.abs(loc.getY() - ship.y()) > 10.0) continue;
            double dSq = Math.pow(loc.getX() - ship.x(), 2) + Math.pow(loc.getZ() - ship.z(), 2);
            if (dSq <= maxHorizSq && dSq < bestDistSq) {
                bestDistSq = dSq;
                bestDoorId = ship.id();
            }
        }
        for (PortalPoint door : worldService.getPortalDoors().values()) {
            if (!wName.equalsIgnoreCase(door.world())) continue;
            if (Math.abs(loc.getY() - door.y()) > 10.0) continue;
            double dSq = Math.pow(loc.getX() - door.x(), 2) + Math.pow(loc.getZ() - door.z(), 2);
            if (dSq <= maxHorizSq && dSq < bestDistSq) {
                bestDistSq = dSq;
                bestDoorId = door.id();
            }
        }
        for (DoorGate gate : worldService.getPortalSecretDoors().values()) {
            if (!wName.equalsIgnoreCase(gate.world()) || gate.blocks().isEmpty()) continue;
            BlockCoord db = gate.blocks().get(0);
            if (Math.abs(loc.getY() - db.y()) > 10.0) continue;
            double dSq = Math.pow(loc.getX() - (db.x() + 0.5), 2) + Math.pow(loc.getZ() - (db.z() + 0.5), 2);
            if (dSq <= maxHorizSq && dSq < bestDistSq) {
                bestDistSq = dSq;
                bestDoorId = gate.id();
            }
        }
        return bestDoorId;
    }

    private boolean recallToSlums(Player p, String reason) {
        long now = System.currentTimeMillis();
        if (now < boundaryRecallCooldownMs.getOrDefault(p.getUniqueId(), 0L)) return false;
        boundaryRecallCooldownMs.put(p.getUniqueId(), now + 750L);

        Location safe = lastSafeSlumsLoc.get(p.getUniqueId());
        if (safe == null || safe.getWorld() == null
                || !safe.getWorld().equals(p.getWorld())
                || !worldService.isInsideSlums(safe)
                || isInsideAnySecretDoorGate(safe)) {
            safe = worldService.getSlumsSafeFallbackLoc();
        }
        if (safe == null || safe.getWorld() == null) return false;
        Location dest = safe.clone();
        dest.setYaw(p.getLocation().getYaw());
        dest.setPitch(p.getLocation().getPitch());
        p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 0.8f, 0.65f);
        p.sendActionBar(ColorUtil.toComponent("&#EF4444✖ SEALED AREA — Scan the doorway to enter ✖"));
        DCMessage.sendError(p, reason);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) directTeleportNoTpEffect(p, dest);
        });
        return true;
    }

    // =========================================================================
    // 2. Smuggler Network Contraband GUI & Dead-Drop / Impound Resolution
    // =========================================================================

    @EventHandler(priority = EventPriority.LOW)
    public void onSmugglerNpcClick(NPCRightClickEvent event) {
        Player p = event.getClicker();
        NPC npc = event.getNPC();

        ItemStack held = p.getInventory().getItemInMainHand();
        if (isRoleWand(held) && isSlumsAdmin(p)) {
            event.setCancelled(true);
            SlumsRoleType mode = roleWandModes.getOrDefault(p.getUniqueId(), SlumsRoleType.SMUGGLER);
            assignRoleToNpc(p, npc, mode);
            return;
        }

        if (smugglerNpcProfiles.containsKey(npc.getId()) || npc.data().has(TAG_SMUGGLER_NPC)) {
            event.setCancelled(true);
            openSmugglerGui(p, npc.getId());
            return;
        }
        if (bountyNpcProfiles.containsKey(npc.getId()) || npc.data().has(TAG_BOUNTY_NPC)) {
            event.setCancelled(true);
            openBountyGui(p, npc.getId());
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onRoleWandLeftClickNpc(NPCLeftClickEvent event) {
        Player p = event.getClicker();
        if (!p.isSneaking() || !isRoleWand(p.getInventory().getItemInMainHand()) || !isSlumsAdmin(p)) return;
        event.setCancelled(true);
        cycleRoleWandMode(p);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRoleWandInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        if (!isRoleWand(p.getInventory().getItemInMainHand()) || !isSlumsAdmin(p)) return;

        Action act = event.getAction();
        if (act == Action.LEFT_CLICK_AIR || act == Action.LEFT_CLICK_BLOCK) {
            if (p.isSneaking()) {
                event.setCancelled(true);
                cycleRoleWandMode(p);
            }
            return;
        }

        if (act == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            event.setCancelled(true);
            long now = System.currentTimeMillis();
            if (now < roleWandCooldownMs.getOrDefault(p.getUniqueId(), 0L)) return;
            roleWandCooldownMs.put(p.getUniqueId(), now + 350L);

            Block clicked = event.getClickedBlock();
            Location spawnLoc = clicked.getLocation().add(0.5, 1.0, 0.5);
            Vector facePlayer = p.getLocation().toVector().subtract(spawnLoc.toVector()).setY(0);
            if (facePlayer.lengthSquared() > 0.01) {
                spawnLoc.setDirection(facePlayer);
            }

            SlumsRoleType mode = roleWandModes.getOrDefault(p.getUniqueId(), SlumsRoleType.SMUGGLER);
            NPC spawned = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, ColorUtil.colorize(mode.hex + "&l" + mode.label));
            spawned.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
            spawned.setProtected(true);
            spawned.spawn(spawnLoc);
            assignRoleToNpc(p, spawned, mode);
        }
    }

    private void cycleRoleWandMode(Player p) {
        SlumsRoleType cur = roleWandModes.getOrDefault(p.getUniqueId(), SlumsRoleType.SMUGGLER);
        SlumsRoleType next = (cur == SlumsRoleType.SMUGGLER) ? SlumsRoleType.BOUNTY : SlumsRoleType.SMUGGLER;
        roleWandModes.put(p.getUniqueId(), next);
        ItemStack hand = p.getInventory().getItemInMainHand();
        updateRoleWandMeta(hand, next);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, next == SlumsRoleType.SMUGGLER ? 1.25f : 0.9f);
        p.sendActionBar(ColorUtil.toComponent("&#94A3B8Role Wand Mode: " + next.hex + "&l" + next.label));
        DCMessage.sendInfo(p, "Switched Slums Role Wand mode to " + next.hex + "&l" + next.label + "&#BAE6FD.");
    }

    private void assignRoleToNpc(Player p, NPC npc, SlumsRoleType role) {
        int id = npc.getId();
        smugglerNpcProfiles.remove(id);
        bountyNpcProfiles.remove(id);
        syncedNpcIds.remove(id);
        npc.data().remove(TAG_SMUGGLER_NPC);
        npc.data().remove(TAG_BOUNTY_NPC);

        String assignedTitle;
        if (role == SlumsRoleType.SMUGGLER) {
            String key = pickLeastUsedSmugglerKey();
            SmugglerArchetype arch = SlumsUnderworldProfiles.getSmugglerArchetype(key);
            smugglerNpcProfiles.put(id, arch.key());
            npc.data().setPersistent(TAG_SMUGGLER_NPC, true);
            applySmugglerIdentity(npc, arch);
            syncedNpcIds.add(id);
            assignedTitle = arch.accentHex() + "&l" + arch.displayName() + " &8[" + arch.specialty() + "]";
        } else {
            String key = pickLeastUsedBountyKey();
            BountyArchetype arch = SlumsUnderworldProfiles.getBountyArchetype(key);
            bountyNpcProfiles.put(id, arch.key());
            npc.data().setPersistent(TAG_BOUNTY_NPC, true);
            applyBountyIdentity(npc, arch);
            syncedNpcIds.add(id);
            assignedTitle = arch.accentHex() + "&l" + arch.displayName() + " &8[" + arch.specialty() + "]";
        }

        saveConfig();
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.85f, 1.25f);
        DCMessage.sendGeneral(p, "Assigned " + assignedTitle + " &#0CBF93to NPC &#FFFFFF#" + id + " &#0CBF93with unique skin & gear!");
    }

    private void applySmugglerIdentity(NPC npc, SmugglerArchetype arch) {
        applyNpcVisualIdentity(npc, arch.accentHex() + "&l" + arch.displayName(),
                arch.skinKey(), arch.skinVal(), arch.skinSig(), arch.coatRgb(), arch.handMat());
    }

    private void applyBountyIdentity(NPC npc, BountyArchetype arch) {
        applyNpcVisualIdentity(npc, arch.accentHex() + "&l" + arch.displayName(),
                arch.skinKey(), arch.skinVal(), arch.skinSig(), arch.coatRgb(), arch.handMat());
    }

    private void applyNpcVisualIdentity(NPC npc, String coloredName, String skinKey, String skinVal,
                                        String skinSig, Color coatRgb, Material handMat) {
        npc.setName(ColorUtil.colorize(coloredName));
        npc.setProtected(true);
        try {
            SkinTrait st = npc.getOrAddTrait(SkinTrait.class);
            st.setShouldUpdateSkins(false);
            st.setSkinPersistent(skinKey, skinSig, skinVal);
        } catch (Throwable ignored) {}
        try {
            LookClose lc = npc.getOrAddTrait(LookClose.class);
            lc.lookClose(true);
        } catch (Throwable ignored) {}

        ItemStack chest = new ItemStack(Material.LEATHER_CHESTPLATE);
        if (chest.getItemMeta() instanceof LeatherArmorMeta lm) {
            lm.setColor(coatRgb);
            chest.setItemMeta(lm);
        }
        ItemStack handItem = new ItemStack(handMat);
        try {
            Equipment eq = npc.getOrAddTrait(Equipment.class);
            eq.set(Equipment.EquipmentSlot.CHESTPLATE, chest);
            eq.set(Equipment.EquipmentSlot.HAND, handItem);
        } catch (Throwable ignored) {}
        if (npc.isSpawned() && npc.getEntity() instanceof LivingEntity le && le.getEquipment() != null) {
            le.getEquipment().setChestplate(chest);
            le.getEquipment().setItemInMainHand(handItem);
        }
        if (npc.isSpawned()) {
            SkinProcessor.hardenSpawnedCitizensSkin(npc, skinKey, skinVal, skinSig, null);
        }
    }

    public void giveRoleWand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) {
            DCMessage.sendError(sender, "Run in-game.");
            return;
        }
        SlumsRoleType mode = SlumsRoleType.SMUGGLER;
        if (args.length >= 2) {
            String tok = args[1].toLowerCase(Locale.ROOT);
            if (tok.startsWith("bount") || tok.startsWith("port") || tok.startsWith("hunter")) {
                mode = SlumsRoleType.BOUNTY;
            }
        }
        giveRoleWandDirect(p, mode);
    }

    public void giveRoleWandDirect(Player p, SlumsRoleType initialMode) {
        roleWandModes.put(p.getUniqueId(), initialMode);
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        updateRoleWandMeta(wand, initialMode);
        p.getInventory().addItem(wand);
        DCMessage.sendGeneral(p, "Delivered Slums Role Wand (" + initialMode.hex + "&l" + initialMode.label
                + "&#0CBF93). Sneak+Left-Click to switch role; Right-Click NPC or block to assign/spawn.");
    }

    private void updateRoleWandMeta(ItemStack wand, SlumsRoleType mode) {
        ItemMeta meta = wand.getItemMeta();
        if (meta == null) return;
        meta.displayName(ColorUtil.toItemComponent(mode.hex + "&lSlums Role Wand &8[" + mode.label + "]"));
        meta.lore(List.of(
                ColorUtil.toItemComponent("&7Current Mode: " + mode.hex + mode.label),
                ColorUtil.toItemComponent("&7Sneak + Left-Click: &fSwitch Smuggler / Bounty Hunter"),
                ColorUtil.toItemComponent("&7Right-Click NPC: &fAssign role, skin & gear"),
                ColorUtil.toItemComponent("&7Right-Click Block: &fSpawn & assign new NPC")
        ));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(keyRoleWand, PersistentDataType.BYTE, (byte) 1);
        wand.setItemMeta(meta);
    }

    private boolean isRoleWand(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return false;
        ItemMeta meta = stack.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(keyRoleWand, PersistentDataType.BYTE);
    }

    private static boolean isSlumsAdmin(Player p) {
        return p.hasPermission("dragoncote.admin") || p.hasPermission("dcessentials.admin");
    }

    public static final class BountyMenuHolder implements InventoryHolder {
        private Inventory inv;
        private int npcId;
        private BountyArchetype arch;
        private List<BountyContractSpec> contracts = List.of();
        @Override public @NotNull Inventory getInventory() { return inv; }
    }

    public void openBountyGui(Player p) {
        int fallbackId = bountyNpcProfiles.isEmpty() ? -1 : bountyNpcProfiles.keySet().iterator().next();
        openBountyGui(p, fallbackId);
    }

    public void openBountyGui(Player p, int npcId) {
        String key = npcId >= 0 ? bountyNpcProfiles.get(npcId) : null;
        BountyArchetype arch;
        if (key != null) {
            arch = SlumsUnderworldProfiles.getBountyArchetype(key);
        } else {
            List<BountyArchetype> pool = SlumsUnderworldProfiles.BOUNTY_ARCHETYPES;
            arch = npcId >= 0 ? pool.get(Math.floorMod(npcId, pool.size())) : pool.get(0);
        }

        long cycle = SlumsUnderworldProfiles.currentCycleEpoch(marketRotationOffset);
        List<BountyContractSpec> contracts = SlumsUnderworldProfiles.rollContractsForHunter(Math.max(0, npcId), arch, cycle);
        long rotSec = SlumsUnderworldProfiles.secondsUntilNextRotation();

        BountyMenuHolder holder = new BountyMenuHolder();
        holder.npcId = npcId;
        holder.arch = arch;
        holder.contracts = contracts;

        String title = GemShopGuiFrame.resolveTitle(p, arch.displayName(), "Contracts", arch.accentHex());
        Inventory inv = Bukkit.createInventory(holder, GemShopGuiFrame.SIZE, ColorUtil.toComponent(title));
        holder.inv = inv;

        GemShopGuiFrame.applyChrome(inv, 0, -1);

        ActiveBounty activeBounty = activeBounties.get(p.getUniqueId());
        ActiveContract activeContract = activeContracts.get(p.getUniqueId());

        inv.setItem(GemShopGuiFrame.HUB_SLOT, makeHeadItem(GuiHeadCatalog.CAT_BOSSES,
                arch.accentHex() + "&l" + arch.displayName(),
                List.of("&7Specialty: &f" + arch.specialty(),
                        "&7" + arch.blurb(),
                        "&7Board refresh: &#FDE047" + (rotSec / 60) + "m " + (rotSec % 60) + "s")));

        inv.setItem(GemShopGuiFrame.TELEMETRY_SLOT, makeHeadItem(GuiHeadCatalog.INFO_ORB,
                "&#38BDF8&lPort Recon",
                List.of("&7Dock Sentinels: &f" + portGuards.size(),
                        "&7Cargo Stashes: &f" + portCargos.size(),
                        "&7Alarm Relays: &f" + portAlarms.size(),
                        "&7Escape Radius: &f" + (int) portEscapeRadius + "m",
                        activeBounty != null
                                ? "&7Bounty: &#FDE047" + activeBounty.spec.title() + " (" + activeBounty.progress + "/" + activeBounty.spec.targetCount() + ")"
                                : "&7Bounty: &#34D399Ready")));

        inv.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[0], makeHeadItem(GuiHeadCatalog.KEYSTONE_MISSION,
                arch.accentHex() + "&lContracts",
                List.of("&7Rotating underworld bounties",
                        "&7unique to " + arch.displayName() + ".")));

        inv.setItem(GemShopGuiFrame.BACK_SLOT, makeBackButton("&#EF4444&lClose", List.of("&7Leave the briefing.")));

        int slotIdx = 0;
        for (int i = 0; i < contracts.size() && slotIdx < GemShopGuiFrame.CANVAS_SLOTS.length; i++, slotIdx++) {
            BountyContractSpec spec = contracts.get(i);
            String headIcon = switch (spec.kind()) {
                case BREACH_PORT_CARGO -> GuiHeadCatalog.SHOP_CRATE;
                case HUNT_SENTINELS -> GuiHeadCatalog.STAT_OFFENSE;
                case JAM_ALARMS -> GuiHeadCatalog.STAT_CONDUIT;
                case SUMP_QUOTA -> GuiHeadCatalog.CAT_MINING;
            };
            boolean isSameActive = activeBounty != null && activeBounty.spec.id().equals(spec.id());
            int curProgress = isSameActive
                    ? (spec.kind() == BountyKind.SUMP_QUOTA
                    ? Math.min(spec.targetCount(), countOwnedDceItem(p, spec.targetItemId()))
                    : activeBounty.progress)
                    : 0;

            List<String> lore = new ArrayList<>();
            lore.add("&8• &7Type: &f" + spec.kind().label);
            lore.add("&8• &7Brief: &f" + spec.summary());
            lore.add("&8• &7Payout: &#FBBF24$" + (long) spec.rewardCash() + " &8• &#34D399+" + spec.rewardTrust() + " Trust");
            if (!spec.rewardItemId().isEmpty() && spec.rewardItemAmt() > 0) {
                lore.add("&8• &7Bonus Gear: &#C084FC" + spec.rewardItemAmt() + "x " + formatItemLabel(spec.rewardItemId()));
            }
            if (isSameActive) {
                lore.add("&7Progress: &#FDE047" + curProgress + "/" + spec.targetCount());
                lore.add(curProgress >= spec.targetCount()
                        ? "&#34D399Click to Turn In & Claim Reward!"
                        : "&#FDE047Active — complete objective then click to claim.");
            } else if (activeBounty != null) {
                lore.add("&#94A3B8Finish or abort your current bounty first.");
            } else {
                lore.add("&#34D399Click to Accept Contract!");
            }

            inv.setItem(GemShopGuiFrame.CANVAS_SLOTS[slotIdx], makeHeadItem(headIcon,
                    arch.accentHex() + "&l" + spec.title(), lore));
        }

        if (activeBounty != null && slotIdx < GemShopGuiFrame.CANVAS_SLOTS.length) {
            inv.setItem(GemShopGuiFrame.CANVAS_SLOTS[slotIdx++], makeHeadItem(GuiHeadCatalog.CANCEL_RED,
                    "&#FCA5A5&lAbort Bounty",
                    List.of("&7Currently: &f" + activeBounty.spec.title(),
                            "&7Progress: &#FDE047" + activeBounty.progress + "/" + activeBounty.spec.targetCount(),
                            "&#EF4444Click to abandon active bounty.")));
        }
        if (activeContract != null && slotIdx < GemShopGuiFrame.CANVAS_SLOTS.length) {
            inv.setItem(GemShopGuiFrame.CANVAS_SLOTS[slotIdx], makeHeadItem(GuiHeadCatalog.CANCEL_RED,
                    "&#FCA5A5&lAbort Contraband",
                    List.of("&7Currently: &f" + activeContract.state.name(),
                            "&#EF4444Click to cancel current smuggling contract.")));
        }

        p.openInventory(inv);
    }

    @EventHandler
    public void onBountyOrSmugglerDrag(InventoryDragEvent event) {
        var holder = event.getView().getTopInventory().getHolder();
        if (!(holder instanceof BountyMenuHolder) && !(holder instanceof SmugglerMenuHolder)) return;
        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onBountyGuiClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof BountyMenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p)) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= GemShopGuiFrame.SIZE) return;

        if (slot == GemShopGuiFrame.BACK_SLOT) {
            p.closeInventory();
            return;
        }
        int contractsCount = holder.contracts.size();
        for (int i = 0; i < contractsCount && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            if (GemShopGuiFrame.CANVAS_SLOTS[i] == slot) {
                p.closeInventory();
                handleBountyClickAction(p, holder.arch, holder.contracts.get(i));
                return;
            }
        }
        int nextIdx = contractsCount;
        if (activeBounties.containsKey(p.getUniqueId()) && nextIdx < GemShopGuiFrame.CANVAS_SLOTS.length) {
            if (GemShopGuiFrame.CANVAS_SLOTS[nextIdx] == slot) {
                p.closeInventory();
                cancelActiveBounty(p);
                DCMessage.sendInfo(p, "Abandoned active Bounty Hunter contract.");
                return;
            }
            nextIdx++;
        }
        if (activeContracts.containsKey(p.getUniqueId()) && nextIdx < GemShopGuiFrame.CANVAS_SLOTS.length
                && GemShopGuiFrame.CANVAS_SLOTS[nextIdx] == slot) {
            p.closeInventory();
            cancelContract(p);
            DCMessage.sendInfo(p, "Aborted active Spaceport/Smuggler contract.");
        }
    }

    private void handleBountyClickAction(Player p, BountyArchetype arch, BountyContractSpec spec) {
        ActiveBounty cur = activeBounties.get(p.getUniqueId());
        if (cur != null && cur.spec.id().equals(spec.id())) {
            if (spec.kind() == BountyKind.SUMP_QUOTA) {
                int owned = countOwnedDceItem(p, spec.targetItemId());
                if (owned < spec.targetCount()) {
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
                    DCMessage.sendWarning(p, "Need &#FFFFFF" + spec.targetCount() + "x " + formatItemLabel(spec.targetItemId())
                            + " &#FDE047in inventory (currently &#FFFFFF" + owned + "/" + spec.targetCount() + "&#FDE047).");
                    return;
                }
                consumeDceItems(p, spec.targetItemId(), spec.targetCount());
                completeBountyContract(p, cur);
                return;
            }
            if (cur.progress >= spec.targetCount()) {
                completeBountyContract(p, cur);
                return;
            }
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
            DCMessage.sendInfo(p, "Bounty in progress: &#FFFFFF" + cur.progress + "/" + spec.targetCount() + " &#BAE6FD(" + spec.summary() + ").");
            return;
        }

        if (cur != null) {
            DCMessage.sendWarning(p, "Finish or abort your active bounty (&#FFFFFF" + cur.spec.title() + "&#FDE047) first!");
            return;
        }

        ActiveBounty b = new ActiveBounty(p.getUniqueId(), spec);
        if (spec.kind() == BountyKind.SUMP_QUOTA) {
            b.progress = Math.min(spec.targetCount(), countOwnedDceItem(p, spec.targetItemId()));
        }
        float frac = Math.max(0.05f, Math.min(1.0f, b.progress / (float) Math.max(1, spec.targetCount())));
        BossBar.Color col = b.progress >= spec.targetCount() ? BossBar.Color.GREEN : BossBar.Color.RED;
        b.hudBar = BossBar.bossBar(
                ColorUtil.toComponent(arch.accentHex() + "&l" + spec.title() + " &#8F9BA8| &f" + b.progress + "/" + spec.targetCount()),
                frac, col, BossBar.Overlay.PROGRESS);
        p.showBossBar(b.hudBar);
        activeBounties.put(p.getUniqueId(), b);

        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.9f, 1.15f);
        DCMessage.sendGeneral(p, "Accepted &#FFFFFF" + arch.displayName() + "&#0CBF93's contract: &#FFFFFF"
                + spec.title() + " &#0CBF93(" + spec.summary() + ").");

        if (spec.kind() == BountyKind.BREACH_PORT_CARGO && !activeContracts.containsKey(p.getUniqueId()) && !portCargos.isEmpty()) {
            List<PortCargoStash> stashes = new ArrayList<>(portCargos.values());
            PortCargoStash pick = stashes.get(ThreadLocalRandom.current().nextInt(stashes.size()));
            SmugglerOffer raidLoot = new SmugglerOffer("bounty_" + spec.id(), "void_tempered_alloy", 1, 0.0, 100, "Syndicate Target Manifest");
            ActiveContract raid = new ActiveContract(p.getUniqueId(), raidLoot, 25_000L, ContractState.IMPOUNDED_PORT, System.currentTimeMillis());
            raid.cargoStash = pick;
            raid.hudBar = BossBar.bossBar(
                    ColorUtil.toComponent("&#EF4444&lSpaceport Raid &#8F9BA8| &f" + pick.landmarkLabel()),
                    1.0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
            p.showBossBar(raid.hudBar);
            activeContracts.put(p.getUniqueId(), raid);
            DCMessage.sendInfo(p, "Target vault marked at Spaceport: \"&#FFFFFF" + pick.landmarkLabel() + "&#BAE6FD\".");
        }
    }

    public void cancelActiveBounty(Player p) {
        ActiveBounty prev = activeBounties.remove(p.getUniqueId());
        if (prev != null && prev.hudBar != null) p.hideBossBar(prev.hudBar);
    }

    private void advanceActiveBounty(@Nullable Player p, BountyKind kind, int delta) {
        if (p == null || !p.isOnline()) return;
        ActiveBounty b = activeBounties.get(p.getUniqueId());
        if (b == null || b.spec.kind() != kind) return;
        int prev = b.progress;
        b.progress = Math.min(b.spec.targetCount(), b.progress + Math.max(1, delta));
        if (b.hudBar != null) {
            float frac = Math.max(0.05f, Math.min(1.0f, b.progress / (float) Math.max(1, b.spec.targetCount())));
            b.hudBar.progress(frac);
            if (b.progress >= b.spec.targetCount()) {
                b.hudBar.color(BossBar.Color.GREEN);
                b.hudBar.name(ColorUtil.toComponent("&#34D399&lBounty Ready &#8F9BA8| &fReturn to Hunter (" + b.spec.title() + ")"));
            } else {
                b.hudBar.name(ColorUtil.toComponent("&#FBBF24&l" + b.spec.title() + " &#8F9BA8| &f" + b.progress + "/" + b.spec.targetCount()));
            }
        }
        if (prev < b.spec.targetCount() && b.progress >= b.spec.targetCount()) {
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.35f);
            DCMessage.sendGeneral(p, "Bounty objective met (&#FFFFFF" + b.spec.title() + "&#0CBF93)! Return to your Bounty Hunter to claim rewards.");
        }
    }

    private void completeBountyContract(Player p, ActiveBounty b) {
        activeBounties.remove(p.getUniqueId());
        if (b.hudBar != null) p.hideBossBar(b.hudBar);

        depositVault(p, b.spec.rewardCash());
        trustStore.addScore(p.getUniqueId(), p.getName(), b.spec.rewardTrust());

        ItemRegistry reg = plugin.getItemModule() != null ? plugin.getItemModule().getItemRegistry() : null;
        if (reg != null && !b.spec.rewardItemId().isEmpty() && b.spec.rewardItemAmt() > 0) {
            DCEItem def = reg.getItem(b.spec.rewardItemId());
            if (def != null) {
                ItemStack bonus = def.isPurityEnabled()
                        ? reg.createItemStack(b.spec.rewardItemId(), b.spec.rewardItemAmt(), IngredientPurity.rollDropGrade(0.45))
                        : reg.createItemStack(b.spec.rewardItemId(), b.spec.rewardItemAmt());
                if (bonus != null) {
                    p.getInventory().addItem(bonus).values().forEach(rem -> p.getWorld().dropItemNaturally(p.getLocation(), rem));
                }
            }
        }

        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.2f);
        DCMessage.sendGeneral(p, "Bounty Paid! Received &#FBBF24$" + (long) b.spec.rewardCash()
                + " &#0CBF93and &#FFFFFF+" + b.spec.rewardTrust() + " Street Trust&#0CBF93.");
    }

    private int countOwnedDceItem(Player p, String itemId) {
        ItemRegistry reg = plugin.getItemModule() != null ? plugin.getItemModule().getItemRegistry() : null;
        if (reg == null || itemId == null || itemId.isEmpty()) return 0;
        int total = 0;
        for (ItemStack s : p.getInventory().getContents()) {
            if (s != null && !s.getType().isAir() && reg.isDCEItem(s) && itemId.equalsIgnoreCase(reg.getItemId(s))) {
                total += s.getAmount();
            }
        }
        return total;
    }

    private void consumeDceItems(Player p, String itemId, int amount) {
        ItemRegistry reg = plugin.getItemModule() != null ? plugin.getItemModule().getItemRegistry() : null;
        if (reg == null || amount <= 0) return;
        int rem = amount;
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length && rem > 0; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType().isAir() || !reg.isDCEItem(s) || !itemId.equalsIgnoreCase(reg.getItemId(s))) continue;
            int take = Math.min(rem, s.getAmount());
            if (take >= s.getAmount()) p.getInventory().setItem(i, null);
            else s.setAmount(s.getAmount() - take);
            rem -= take;
        }
    }

    private static String formatItemLabel(String rawId) {
        String[] parts = rawId.split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    public static final class SmugglerMenuHolder implements InventoryHolder {
        private Inventory inv;
        private int npcId;
        private SmugglerArchetype arch;
        private List<RolledSmugglerOffer> rolledOffers = List.of();
        @Override public @NotNull Inventory getInventory() { return inv; }
    }

    public void openSmugglerGui(Player p) {
        int fallbackId = smugglerNpcProfiles.isEmpty() ? -1 : smugglerNpcProfiles.keySet().iterator().next();
        openSmugglerGui(p, fallbackId);
    }

    public void openSmugglerGui(Player p, int npcId) {
        String key = npcId >= 0 ? smugglerNpcProfiles.get(npcId) : null;
        SmugglerArchetype arch;
        if (key != null) {
            arch = SlumsUnderworldProfiles.getSmugglerArchetype(key);
        } else {
            List<SmugglerArchetype> pool = SlumsUnderworldProfiles.SMUGGLER_ARCHETYPES;
            arch = npcId >= 0 ? pool.get(Math.floorMod(npcId, pool.size())) : pool.get(0);
        }

        long cycle = SlumsUnderworldProfiles.currentCycleEpoch(marketRotationOffset);
        List<RolledSmugglerOffer> rolled = SlumsUnderworldProfiles.rollOffersForNpc(Math.max(0, npcId), arch, cycle);
        long rotSec = SlumsUnderworldProfiles.secondsUntilNextRotation();

        SmugglerMenuHolder holder = new SmugglerMenuHolder();
        holder.npcId = npcId;
        holder.arch = arch;
        holder.rolledOffers = rolled;

        String title = GemShopGuiFrame.resolveTitle(p, arch.displayName(), "Market", arch.accentHex());
        Inventory inv = Bukkit.createInventory(holder, GemShopGuiFrame.SIZE, ColorUtil.toComponent(title));
        holder.inv = inv;

        GemShopGuiFrame.applyChrome(inv, 0, -1);

        int trustScore = trustStore.getScore(p.getUniqueId());
        TrustTier tier = TrustTier.fromScore(trustScore);
        ActiveContract active = activeContracts.get(p.getUniqueId());

        inv.setItem(GemShopGuiFrame.HUB_SLOT, makeHeadItem(GuiHeadCatalog.CAT_LOWERCITY,
                arch.accentHex() + "&l" + arch.displayName(),
                List.of("&7Specialty: &f" + arch.specialty(),
                        "&7" + arch.blurb(),
                        "&7Stock refreshes in: &#FDE047" + (rotSec / 60) + "m " + (rotSec % 60) + "s")));

        inv.setItem(GemShopGuiFrame.TELEMETRY_SLOT, makeHeadItem(GuiHeadCatalog.COINS_TREASURY,
                tier.hexColor() + "&lStreet Standing",
                List.of("&7Trust: &f" + trustScore + " &8[" + tier.hexColor() + tier.displayName() + "&8]",
                        "&7Fee Discount: &a-" + trustDiscountPct(tier) + "%",
                        "&7Risk Mitigation: &a-" + trustRiskMitigationPct(tier) + "%",
                        "&7Base Runner Speed: &#BAE6FD~" + arch.deliveryDelaySeconds() + "s")));

        inv.setItem(GemShopGuiFrame.SIDEBAR_SLOTS[0], makeHeadItem(GuiHeadCatalog.SHOP_CRATE,
                arch.accentHex() + "&lContraband List",
                List.of("&7Stock varies per Smuggler & cycle.",
                        active != null ? "&cActive contract: " + active.state.name() : "&aStatus: Ready for order")));

        inv.setItem(GemShopGuiFrame.BACK_SLOT, makeBackButton("&#EF4444&lClose", List.of("&7Step back into the shadows.")));

        ItemRegistry reg = plugin.getItemModule() != null ? plugin.getItemModule().getItemRegistry() : null;
        for (int i = 0; i < rolled.size() && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            RolledSmugglerOffer entry = rolled.get(i);
            SmugglerOffer off = entry.offer();
            ItemStack preview = reg != null ? reg.createItemStack(off.itemId(), off.amount()) : null;
            if (preview == null || preview.getType().isAir()) {
                preview = new ItemStack(Material.CHEST, Math.max(1, Math.min(64, off.amount())));
            }
            ItemMeta meta = preview.getItemMeta();
            if (meta != null) {
                meta.getPersistentDataContainer().set(GemShopGuiFrame.NO_TOOLTIP_REWRITE_KEY, PersistentDataType.BYTE, (byte) 1);
                meta.displayName(ColorUtil.toItemComponent("&#FDE047&l" + off.label()));
                double finalPrice = computeDiscountedPrice(off.price(), tier);
                int finalRisk = Math.max(5, off.baseRiskPct() - trustRiskMitigationPct(tier));
                List<net.kyori.adventure.text.Component> lore = meta.hasLore() && meta.lore() != null
                        ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(ColorUtil.toItemComponent("&8─────────────────"));
                lore.add(ColorUtil.toItemComponent("&8• &7Deal: " + entry.marketBadge()));
                lore.add(ColorUtil.toItemComponent("&8• &7Fee: &#FBBF24$" + (long) finalPrice));
                lore.add(ColorUtil.toItemComponent("&8• &7Courier ETA: &#BAE6FD" + entry.transitSeconds() + "s"));
                lore.add(ColorUtil.toItemComponent("&8• &7Impound Risk: &#FCA5A5" + finalRisk + "%"));
                lore.add(ColorUtil.toItemComponent("&#34D399Click to commission dropoff!"));
                meta.lore(lore);
                preview.setItemMeta(meta);
            }
            inv.setItem(GemShopGuiFrame.CANVAS_SLOTS[i], preview);
        }

        p.openInventory(inv);
    }

    @EventHandler
    public void onSmugglerGuiClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof SmugglerMenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p)) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= GemShopGuiFrame.SIZE) return;

        if (slot == GemShopGuiFrame.BACK_SLOT) {
            p.closeInventory();
            return;
        }
        for (int i = 0; i < holder.rolledOffers.size() && i < GemShopGuiFrame.CANVAS_SLOTS.length; i++) {
            if (GemShopGuiFrame.CANVAS_SLOTS[i] == slot) {
                p.closeInventory();
                RolledSmugglerOffer entry = holder.rolledOffers.get(i);
                commissionSmugglerOrder(p, entry.offer(), entry.transitSeconds(), holder.arch);
                return;
            }
        }
    }

    private void commissionSmugglerOrder(Player p, SmugglerOffer offer, int transitSeconds, SmugglerArchetype arch) {
        if (activeContracts.containsKey(p.getUniqueId())) {
            ActiveContract cur = activeContracts.get(p.getUniqueId());
            DCMessage.sendWarning(p, "You already have an active contraband contract (&#FFFFFF" + cur.state.name() + "&#FDE047). Finish it first!");
            return;
        }
        TrustTier tier = trustStore.getTier(p.getUniqueId());
        double price = computeDiscountedPrice(offer.price(), tier);
        if (!withdrawVault(p, price)) {
            DCMessage.sendError(p, "You need &#FFFFFF$" + (long) price + " &#FCA5A5to commission &#FFFFFF" + offer.label() + "&#FCA5A5.");
            return;
        }

        int sec = Math.max(5, transitSeconds);
        long durMs = sec * 1000L;
        ActiveContract c = new ActiveContract(p.getUniqueId(), offer, durMs, ContractState.TRANSIT,
                System.currentTimeMillis() + durMs);
        c.hudBar = BossBar.bossBar(
                ColorUtil.toComponent(arch.accentHex() + "&l" + arch.displayName() + " Runner &8| &f" + offer.label() + " &8• &7(" + sec + "s)"),
                1.0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        p.showBossBar(c.hudBar);
        activeContracts.put(p.getUniqueId(), c);

        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.85f, 1.0f);
        DCMessage.sendGeneral(p, "Paid &#FFFFFF$" + (long) price + " &#0CBF93to &#FFFFFF" + arch.displayName()
                + "&#0CBF93. Courier routing &#FFFFFF" + offer.label() + " &#0CBF93(~&#FFFFFF" + sec + "s&#0CBF93)...");
    }

    private void tickActiveContracts(long now) {
        for (ActiveContract c : new ArrayList<>(activeContracts.values())) {
            Player p = Bukkit.getPlayer(c.playerId);

            if (c.state == ContractState.TRANSIT) {
                if (now < c.resolvesAtMs) {
                    if (p != null && c.hudBar != null) {
                        long rem = Math.max(0L, (c.resolvesAtMs - now) / 1000L);
                        long totalSec = Math.max(1L, c.transitDurationMs / 1000L);
                        c.hudBar.name(ColorUtil.toComponent("&#FBBF24&lSmuggler Transit &#8F9BA8| &f" + c.offer.label() + " &8• &e" + rem + "s"));
                        c.hudBar.progress(Math.max(0.05f, Math.min(1.0f, (float) rem / totalSec)));
                    }
                    continue;
                }
                resolveTransitOutcome(c, p);
                continue;
            }

            if (c.state == ContractState.READY_DEADDROP && c.deadDrop != null && p != null && p.isOnline()) {
                World w = Bukkit.getWorld(worldService.getSlumsWorldName());
                if (w != null && p.getWorld().equals(w)) {
                    Location dLoc = new Location(w, c.deadDrop.x() + 0.5, c.deadDrop.y() + 1.0, c.deadDrop.z() + 0.5);
                    if (p.getLocation().distanceSquared(dLoc) <= 20.0 * 20.0) {
                        w.spawnParticle(Particle.HAPPY_VILLAGER, dLoc, 2, 0.25, 0.2, 0.25, 0.01);
                    }
                }
            }

            if (c.state == ContractState.IMPOUNDED_PORT && c.cargoStash != null && p != null && p.isOnline()) {
                tickCargoLockBreach(c, p, now);
            }

            if (c.state == ContractState.ESCAPING_PORT && p != null && p.isOnline()) {
                if (isOutsidePortPerimeter(p.getLocation())) {
                    completePortEscape(c, p);
                }
            }
        }
    }

    private void resolveTransitOutcome(ActiveContract c, @Nullable Player p) {
        TrustTier tier = trustStore.getTier(c.playerId);
        int effRisk = Math.max(5, c.offer.baseRiskPct() - trustRiskMitigationPct(tier));
        boolean tryImpound = !portCargos.isEmpty() && ThreadLocalRandom.current().nextInt(100) < effRisk;

        List<DeadDropEntry> verified = worldService.getVerifiedDeadDrops();
        if (!tryImpound && !verified.isEmpty()) {
            c.deadDrop = verified.get(ThreadLocalRandom.current().nextInt(verified.size()));
            c.state = ContractState.READY_DEADDROP;
            if (p != null && c.hudBar != null) {
                c.hudBar.color(BossBar.Color.GREEN);
                c.hudBar.progress(1.0f);
                c.hudBar.name(ColorUtil.toComponent("&#34D399&lDead-Drop Ready &#8F9BA8| &f" + c.deadDrop.landmarkLabel()));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 1.35f);
                DCMessage.sendGeneral(p, "Smuggler Dropoff Ready! Collect &#FFFFFF" + c.offer.label()
                        + " &#0CBF93at: \"&#FFFFFF" + c.deadDrop.landmarkLabel() + "&#0CBF93\".");
            }
            return;
        }

        if (!portCargos.isEmpty()) {
            List<PortCargoStash> stashes = new ArrayList<>(portCargos.values());
            c.cargoStash = stashes.get(ThreadLocalRandom.current().nextInt(stashes.size()));
            c.state = ContractState.IMPOUNDED_PORT;
            if (p != null && c.hudBar != null) {
                c.hudBar.color(BossBar.Color.RED);
                c.hudBar.progress(1.0f);
                c.hudBar.name(ColorUtil.toComponent("&#EF4444&lImpounded at Spaceport &#8F9BA8| &f" + c.cargoStash.landmarkLabel()));
                p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.7f, 0.8f);
                DCMessage.sendWarning(p, "Shipment Intercepted! Imperial Dock Sentinels seized your &#FFFFFF"
                        + c.offer.label() + " &#FDE047at \"&#FFFFFF" + c.cargoStash.landmarkLabel()
                        + "&#FDE047\". Breach the Spaceport Dock to take it back!");
            }
            return;
        }

        // Safe fallback if admin hasn't labeled dead-drops or cargos yet: direct courier handover
        if (p != null && c.hudBar != null) p.hideBossBar(c.hudBar);
        activeContracts.remove(c.playerId);
        if (p != null && p.isOnline()) {
            deliverOfferItems(p, c.offer, false);
            DCMessage.sendGeneral(p, "Smuggler runner handed off &#FFFFFF" + c.offer.label() + " &#0CBF93directly.");
        }
    }

    // =========================================================================
    // 3. Dead-Drop Collection, Port Alarm Sabotage & Cargo Breach Heist
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onWorldInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block clicked = event.getClickedBlock();
        if (clicked == null) return;

        Player p = event.getPlayer();
        long now = System.currentTimeMillis();

        // Check Dead-Drop Collection (or give clear feedback if clicked without an active order)
        ActiveContract contract = activeContracts.get(p.getUniqueId());
        if (contract != null && contract.state == ContractState.READY_DEADDROP && contract.deadDrop != null) {
            DeadDropEntry dd = contract.deadDrop;
            if (clicked.getWorld().getName().equalsIgnoreCase(worldService.getSlumsWorldName())
                    && Math.abs(clicked.getX() - dd.x()) <= 2
                    && Math.abs(clicked.getY() - dd.y()) <= 2
                    && Math.abs(clicked.getZ() - dd.z()) <= 2) {
                event.setCancelled(true);
                if (contract.hudBar != null) p.hideBossBar(contract.hudBar);
                activeContracts.remove(p.getUniqueId());
                deliverOfferItems(p, contract.offer, false);
                trustStore.addScore(p.getUniqueId(), p.getName(), 3);
                p.playSound(clicked.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.9f, 1.15f);
                DCMessage.sendGeneral(p, "Recovered &#FFFFFF" + contract.offer.label() + " &#0CBF93from Syndicate dead-drop (+3 Street Trust).");
                return;
            }
        }
        if (clicked.getWorld().getName().equalsIgnoreCase(worldService.getSlumsWorldName())) {
            for (DeadDropEntry dd : worldService.getDeadDrops()) {
                if (Math.abs(clicked.getX() - dd.x()) <= 1
                        && Math.abs(clicked.getY() - dd.y()) <= 1
                        && Math.abs(clicked.getZ() - dd.z()) <= 1) {
                    event.setCancelled(true);
                    if (now < scannerCooldownMs.getOrDefault(p.getUniqueId(), 0L)) return;
                    scannerCooldownMs.put(p.getUniqueId(), now + 900L);
                    if (!dd.isVerified() && isSlumsAdmin(p)) {
                        DCMessage.sendInfo(p, "Dead-Drop Crate &#FFFFFF" + dd.id() + " &#8F9BA8(" + dd.sourceId()
                                + ") &#BAE6FD— label with &#FFFFFF/lc slums deaddrop label " + dd.id() + " <landmark>");
                    } else if (dd.isVerified()) {
                        p.sendActionBar(ColorUtil.toComponent("&#94A3B8Syndicate Drop Crate (" + dd.landmarkLabel() + ") — Commission contraband from a Smuggler first."));
                    } else {
                        p.sendActionBar(ColorUtil.toComponent("&#94A3B8Sealed Syndicate crate. Nothing stashed for you."));
                    }
                    return;
                }
            }
        }

        // Check Dock Alarm Relay Sabotage (manual sneak OR direct emp_charge click)
        for (PortAlarmRelay alarm : portAlarms.values()) {
            if (!clicked.getWorld().getName().equalsIgnoreCase(alarm.world())) continue;
            if (Math.abs(clicked.getX() - alarm.x()) <= 2
                    && Math.abs(clicked.getY() - alarm.y()) <= 2
                    && Math.abs(clicked.getZ() - alarm.z()) <= 2) {
                event.setCancelled(true);
                triggerAlarmSabotage(p, alarm, now);
                return;
            }
        }

        // Check Spaceport Cargo Stash Lock-Breach Start
        if (contract != null && contract.state == ContractState.IMPOUNDED_PORT && contract.cargoStash != null) {
            PortCargoStash cs = contract.cargoStash;
            if (clicked.getWorld().getName().equalsIgnoreCase(cs.world())
                    && Math.abs(clicked.getX() - cs.x()) <= 2
                    && Math.abs(clicked.getY() - cs.y()) <= 2
                    && Math.abs(clicked.getZ() - cs.z()) <= 2) {
                event.setCancelled(true);
                if (contract.lockStartAtMs == 0L) {
                    boolean fast = now < alarmJammedUntilMs
                            || trustStore.getTier(p.getUniqueId()) == TrustTier.SYNDICATE_BLOOD;
                    contract.lockDurationMs = fast ? 2200L : 3500L;
                    contract.lockStartAtMs = now;
                    contract.lockOrigin = p.getLocation().clone();
                    p.playSound(p.getLocation(), Sound.BLOCK_TRIPWIRE_CLICK_ON, 0.9f, 1.2f);
                    DCMessage.sendInfo(p, "Picking Imperial Cargo Lock — hold position for &#FFFFFF"
                            + String.format(Locale.US, "%.1fs", contract.lockDurationMs / 1000.0) + "&#BAE6FD!");
                }
            }
        }
    }

    private void triggerAlarmSabotage(Player p, PortAlarmRelay alarm, long now) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        ItemRegistry reg = plugin.getItemModule() != null ? plugin.getItemModule().getItemRegistry() : null;
        boolean hasEmp = reg != null && reg.isDCEItem(hand) && "emp_charge".equalsIgnoreCase(reg.getItemId(hand));

        if (hasEmp && p.getGameMode() != GameMode.CREATIVE) {
            if (hand.getAmount() > 1) hand.setAmount(hand.getAmount() - 1);
            else p.getInventory().setItemInMainHand(null);
        } else if (!p.isSneaking()) {
            DCMessage.sendHelp(p, "Sneak + Right-Click (or use an &#FFFFFFemp_charge&#CBD5E1) to scramble Dock Guard comms.");
            return;
        }

        alarmJammedUntilMs = now + 25_000L;
        for (LiveDockSentinel s : liveSentinels.values()) {
            s.alertUntilMs = 0L;
            s.chaseTarget = null;
        }
        Location aLoc = new Location(p.getWorld(), alarm.x() + 0.5, alarm.y() + 1.0, alarm.z() + 0.5);
        p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, aLoc, 22, 0.5, 0.5, 0.5, 0.06);
        p.getWorld().playSound(aLoc, Sound.BLOCK_BEACON_DEACTIVATE, 1.0f, 1.4f);
        DCMessage.sendGeneral(p, "Dock Alarm Relay scrambled! Spaceport Sentinel sensors dropped for &#FFFFFF25s&#0CBF93.");
        advanceActiveBounty(p, BountyKind.JAM_ALARMS, 1);
    }

    private void tickCargoLockBreach(ActiveContract c, Player p, long now) {
        if (c.lockStartAtMs == 0L || c.lockOrigin == null) return;
        if (!p.getWorld().equals(c.lockOrigin.getWorld()) || p.getLocation().distanceSquared(c.lockOrigin) > 3.2 * 3.2) {
            c.lockStartAtMs = 0L;
            c.lockOrigin = null;
            if (c.hudBar != null) {
                c.hudBar.progress(1.0f);
                c.hudBar.name(ColorUtil.toComponent("&#EF4444&lImpounded at Spaceport &#8F9BA8| &f" + c.cargoStash.landmarkLabel()));
            }
            DCMessage.sendError(p, "Lock-breach interrupted! Stay beside the Cargo Stash.");
            return;
        }

        long elapsed = now - c.lockStartAtMs;
        if (elapsed < c.lockDurationMs) {
            float pct = Math.min(1.0f, elapsed / (float) c.lockDurationMs);
            p.sendActionBar(ColorUtil.toComponent("&#FBBF24⚡ Cracking Imperial Cargo Lock: &f" + (int) (pct * 100) + "%"));
            if (c.hudBar != null) c.hudBar.progress(pct);
            return;
        }

        // Breach complete!
        c.lockStartAtMs = 0L;
        c.lockOrigin = null;
        deliverOfferItems(p, c.offer, true);
        trustStore.addScore(p.getUniqueId(), p.getName(), 8);
        c.state = ContractState.ESCAPING_PORT;
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.25f);
        if (c.hudBar != null) {
            c.hudBar.color(BossBar.Color.PURPLE);
            c.hudBar.progress(1.0f);
            c.hudBar.name(ColorUtil.toComponent("&#C084FC&lCargo Seized! &#8F9BA8| &fEscape the Spaceport Perimeter"));
        }
        DCMessage.sendGeneral(p, "Cargo Breached! Claimed &#FFFFFF" + c.offer.label()
                + " &#0CBF93+ Imperial Dock Salvage (&#FFFFFF+8 Street Trust&#0CBF93). Get clear of the Spaceport!");
    }

    private void completePortEscape(ActiveContract c, Player p) {
        if (c.hudBar != null) p.hideBossBar(c.hudBar);
        activeContracts.remove(c.playerId);
        trustStore.addScore(p.getUniqueId(), p.getName(), 4);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.3f);
        DCMessage.sendGeneral(p, "Clean Getaway! You slipped the Spaceport blockade (&#FFFFFF+4 Street Trust&#0CBF93).");
        advanceActiveBounty(p, BountyKind.BREACH_PORT_CARGO, 1);
    }

    private boolean isOutsidePortPerimeter(Location loc) {
        Location center = portEscapeCenter;
        if (center == null && !portCargos.isEmpty()) {
            PortCargoStash first = portCargos.values().iterator().next();
            World w = Bukkit.getWorld(first.world());
            if (w != null) center = new Location(w, first.x(), first.y(), first.z());
        }
        if (center == null || center.getWorld() == null) return true;
        if (!center.getWorld().equals(loc.getWorld())) return true;
        return loc.distanceSquared(center) >= (portEscapeRadius * portEscapeRadius);
    }

    private void deliverOfferItems(Player p, SmugglerOffer offer, boolean includeHeistBonus) {
        ItemModule mod = plugin.getItemModule();
        ItemRegistry reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) return;

        DCEItem def = reg.getItem(offer.itemId());
        if (def != null) {
            ItemStack item = def.isPurityEnabled()
                    ? reg.createItemStack(offer.itemId(), offer.amount(), IngredientPurity.rollDropGrade(0.35))
                    : reg.createItemStack(offer.itemId(), offer.amount());
            if (item != null) p.getInventory().addItem(item).values().forEach(rem -> p.getWorld().dropItemNaturally(p.getLocation(), rem));
        }
        if (includeHeistBonus) {
            String bonusId = ThreadLocalRandom.current().nextBoolean() ? "kouroush_vein_shard" : "abyssal_sump_stone";
            ItemStack salvage = reg.createItemStack(bonusId, 2, IngredientPurity.rollDropGrade(0.55));
            if (salvage != null) p.getInventory().addItem(salvage).values().forEach(rem -> p.getWorld().dropItemNaturally(p.getLocation(), rem));
        }
    }

    // =========================================================================
    // 4. Dedicated CRIMSON_MINION Port Sentinels (Independent of Street March)
    // =========================================================================

    private void rebuildSentinels() {
        despawnPortSentinels();
        for (PortGuardPost post : portGuards.values()) {
            liveSentinels.put(post.id(), new LiveDockSentinel(post));
        }
    }

    private void despawnPortSentinels() {
        for (LiveDockSentinel s : liveSentinels.values()) {
            if (s.npc != null) {
                try { s.npc.destroy(); } catch (Throwable ignored) {}
                s.npc = null;
            }
        }
        liveSentinels.clear();
    }

    private void tickPortSentinels(long now) {
        if (liveSentinels.isEmpty()) return;
        boolean jammed = now < alarmJammedUntilMs;

        for (LiveDockSentinel s : liveSentinels.values()) {
            World w = Bukkit.getWorld(s.post.world());
            if (w == null) continue;
            Location postLoc = new Location(w, s.post.x(), s.post.y(), s.post.z(), s.post.yaw(), 0f);

            boolean playerNear = false;
            for (Player p : w.getPlayers()) {
                if (p.getLocation().distanceSquared(postLoc) <= 72.0 * 72.0) { playerNear = true; break; }
            }
            if (!playerNear) {
                if (s.npc != null) {
                    try { s.npc.destroy(); } catch (Throwable ignored) {}
                    s.npc = null;
                }
                continue;
            }

            if (s.npc == null || !s.npc.isSpawned()) {
                if (now < s.respawnAtMs) continue;
                spawnDockSentinel(s, postLoc);
                continue;
            }

            Entity ent = s.npc.getEntity();
            if (ent == null) continue;

            // Detect intruders via facing vision cone unless jammed/admin
            Player spotted = findSpottedIntruder(ent, jammed);
            if (spotted != null) {
                if (s.chaseTarget == null) {
                    w.playSound(ent.getLocation(), Sound.ENTITY_EVOKER_PREPARE_ATTACK, 0.8f, 1.25f);
                    DCMessage.sendWarning(spotted, "Dock Sentinel spotted you! Clear line of sight or neutralize the guard!");
                }
                s.chaseTarget = spotted.getUniqueId();
                s.alertUntilMs = now + 9000L;
            }

            if (s.chaseTarget != null && now < s.alertUntilMs) {
                Player target = Bukkit.getPlayer(s.chaseTarget);
                if (target != null && target.isOnline() && target.getWorld().equals(w)
                        && target.getLocation().distanceSquared(postLoc) <= 28.0 * 28.0) {
                    NpcNavHelper.navigateSegmented(s.npc, target.getLocation(), 1.35f);
                    NpcNavHelper.lookAt(s.npc, target.getLocation().add(0, 1.4, 0));
                    double dSq = ent.getLocation().distanceSquared(target.getLocation());
                    if (dSq <= 3.1 * 3.1 && now >= s.nextAttackAtMs) {
                        s.nextAttackAtMs = now + 1400L;
                        target.damage(3.5, ent);
                        w.playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.7f, 0.9f);
                    }
                    continue;
                }
                s.chaseTarget = null;
            }

            // Gentle guard pacing around assigned dock post
            if (s.post.patrolRadius() > 0.6) {
                s.paceAngle += 0.06;
                Location pace = postLoc.clone().add(Math.cos(s.paceAngle) * s.post.patrolRadius(), 0,
                        Math.sin(s.paceAngle) * s.post.patrolRadius());
                pace.setY(NpcNavHelper.findWalkableY(w, pace.getBlockX(), pace.getBlockY(), pace.getBlockZ(), 2));
                NpcNavHelper.navigateSegmented(s.npc, pace, 0.75f);
            } else {
                if (ent.getLocation().distanceSquared(postLoc) > 2.2) {
                    NpcNavHelper.navigateSegmented(s.npc, postLoc, 0.9f);
                } else {
                    ent.setRotation(s.post.yaw(), 0f);
                }
            }
        }
    }

    private @Nullable Player findSpottedIntruder(Entity guard, boolean jammed) {
        double range = jammed ? 4.5 : 13.5;
        Vector facing = guard.getLocation().getDirection().setY(0).normalize();
        for (Player p : guard.getWorld().getPlayers()) {
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) continue;
            if (p.hasPermission("dragoncote.admin") || p.hasPermission("dcessentials.admin")) continue;
            ActiveContract ac = activeContracts.get(p.getUniqueId());
            if (ac == null || (ac.state != ContractState.IMPOUNDED_PORT && ac.state != ContractState.ESCAPING_PORT)) continue;

            double effRange = p.isSneaking() ? range * 0.58 : range;
            Location pLoc = p.getLocation();
            if (guard.getLocation().distanceSquared(pLoc) > effRange * effRange) continue;

            Vector toPlayer = pLoc.toVector().subtract(guard.getLocation().toVector()).setY(0);
            if (toPlayer.lengthSquared() < 0.1) return p;
            toPlayer.normalize();
            if (facing.dot(toPlayer) >= 0.45 && (guard instanceof LivingEntity le && le.hasLineOfSight(p))) {
                return p;
            }
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSentinelDamaged(EntityDamageByEntityEvent event) {
        if (!CitizensAPI.getNPCRegistry().isNPC(event.getEntity())) return;
        NPC npc = CitizensAPI.getNPCRegistry().getNPC(event.getEntity());
        if (!npc.data().has(TAG_PORT_GUARD)) return;

        String postId = npc.data().get(TAG_PORT_GUARD);
        LiveDockSentinel s = liveSentinels.get(postId);
        if (s == null) return;

        event.setDamage(0.0);
        s.hp -= Math.max(4.0, event.getFinalDamage() + 6.0);
        if (event.getDamager() instanceof Player attacker) {
            s.chaseTarget = attacker.getUniqueId();
            s.alertUntilMs = System.currentTimeMillis() + 12_000L;
        }
        event.getEntity().getWorld().spawnParticle(Particle.CRIT, event.getEntity().getLocation().add(0, 1.2, 0), 8, 0.25, 0.3, 0.25, 0.05);

        if (s.hp <= 0.0) {
            event.getEntity().getWorld().playSound(event.getEntity().getLocation(), Sound.ENTITY_IRON_GOLEM_HURT, 0.9f, 0.75f);
            if (event.getDamager() instanceof Player killer) {
                DCMessage.sendGeneral(killer, "Dock Sentinel neutralized! Bay window clear for &#FFFFFF45s&#0CBF93.");
                advanceActiveBounty(killer, BountyKind.HUNT_SENTINELS, 1);
            }
            try { npc.destroy(); } catch (Throwable ignored) {}
            s.npc = null;
            s.hp = 45.0;
            s.chaseTarget = null;
            s.respawnAtMs = System.currentTimeMillis() + 45_000L;
        }
    }

    private void spawnDockSentinel(LiveDockSentinel s, Location postLoc) {
        NPC guard = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, ColorUtil.colorize("&4&lDock Guard"));
        guard.data().setPersistent("temp_walker", true);
        guard.data().setPersistent("saving", false);
        guard.data().setPersistent(NPC.Metadata.COLLIDABLE, false);
        guard.data().setPersistent(TAG_PORT_GUARD, s.post.id());
        guard.setProtected(false);
        try {
            SkinTrait st = guard.getOrAddTrait(SkinTrait.class);
            st.setShouldUpdateSkins(false);
            st.setSkinPersistent("crimson_dock_sentinel", CRIMSON_SKIN_SIG, CRIMSON_SKIN_VAL);
        } catch (Throwable ignored) {}
        LookClose lc = guard.getOrAddTrait(LookClose.class);
        lc.lookClose(false);
        guard.spawn(postLoc);
        if (guard.getEntity() instanceof LivingEntity le) {
            try { le.setCollidable(false); } catch (Throwable ignored) {}
        }
        SkinProcessor.hardenSpawnedCitizensSkin(guard, "crimson_dock_sentinel", CRIMSON_SKIN_VAL, CRIMSON_SKIN_SIG, null);
        s.hp = 45.0;
        s.npc = guard;
    }

    // =========================================================================
    // Admin Commands (/lc slums port ... & /lc slums smuggler ...)
    // =========================================================================

    public void handlePortCommand(CommandSender sender, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "list";
        if (sub.equals("list")) {
            DCMessage.sendInfo(sender, "Spaceport Heist Setup: Guards=&#FFFFFF" + portGuards.size()
                    + "&#BAE6FD, CargoStashes=&#FFFFFF" + portCargos.size()
                    + "&#BAE6FD, Alarms=&#FFFFFF" + portAlarms.size()
                    + "&#BAE6FD, Escape=" + (portEscapeCenter != null ? "SET (" + (int) portEscapeRadius + "m)" : "AUTO") + ".");
            return;
        }
        if (!(sender instanceof Player p)) {
            DCMessage.sendError(sender, "Run this command in-game.");
            return;
        }
        Location l = p.getLocation();
        switch (sub) {
            case "addguard" -> {
                String id = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "dockguard_" + (portGuards.size() + 1);
                double rad = 3.0;
                if (args.length >= 4) { try { rad = Double.parseDouble(args[3]); } catch (NumberFormatException ignored) {} }
                portGuards.put(id, new PortGuardPost(id, l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), l.getYaw(), rad));
                saveConfig();
                rebuildSentinels();
                DCMessage.sendGeneral(p, "Added CRIMSON_MINION Dock Guard &#FFFFFF" + id + " &#0CBF93(patrol " + rad + "m).");
            }
            case "addcargo" -> {
                if (args.length < 4) {
                    DCMessage.sendHelp(p, "Usage: &#FFFFFF/lc slums port addcargo <id> <landmark description>");
                    return;
                }
                String id = args[2].toLowerCase(Locale.ROOT);
                String label = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                Block tgt = p.getTargetBlockExact(6);
                Location at = tgt != null ? tgt.getLocation() : l;
                portCargos.put(id, new PortCargoStash(id, at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(), label));
                saveConfig();
                DCMessage.sendGeneral(p, "Saved Imperial Cargo Stash &#FFFFFF" + id + " &#0CBF93(\"&#FFFFFF" + label + "&#0CBF93\").");
            }
            case "addalarm" -> {
                String id = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : "alarm_" + (portAlarms.size() + 1);
                Block tgt = p.getTargetBlockExact(6);
                Location at = tgt != null ? tgt.getLocation() : l;
                portAlarms.put(id, new PortAlarmRelay(id, at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ()));
                saveConfig();
                DCMessage.sendGeneral(p, "Saved Dock Alarm Relay &#FFFFFF" + id + "&#0CBF93.");
            }
            case "setescape" -> {
                portEscapeCenter = l.clone();
                if (args.length >= 3) { try { portEscapeRadius = Double.parseDouble(args[2]); } catch (NumberFormatException ignored) {} }
                saveConfig();
                DCMessage.sendGeneral(p, "Set Spaceport extraction perimeter radius to &#FFFFFF" + (int) portEscapeRadius + "m&#0CBF93.");
            }
            case "del" -> {
                if (args.length < 3) return;
                String id = args[2].toLowerCase(Locale.ROOT);
                boolean r = portGuards.remove(id) != null || portCargos.remove(id) != null || portAlarms.remove(id) != null;
                saveConfig();
                rebuildSentinels();
                DCMessage.sendInfo(p, r ? "Removed port point &#FFFFFF" + id + "&#BAE6FD." : "Port ID not found.");
            }
            case "test" -> forceTestHeist(p);
            case "cancel" -> cancelContract(p);
            case "preview" -> previewPortSetup(p);
            case "wand" -> giveRoleWandDirect(p, SlumsRoleType.BOUNTY);
            default -> DCMessage.sendHelp(p, "Usage: &#FFFFFF/lc slums port <list|addguard|addcargo|addalarm|setescape|wand|test|cancel|preview|del>");
        }
    }

    public String getContractStateLabel(UUID playerId) {
        ActiveContract ac = activeContracts.get(playerId);
        return ac != null ? ac.state.name() : "NONE";
    }

    public int getGuardCount() { return portGuards.size(); }
    public int getCargoCount() { return portCargos.size(); }
    public int getAlarmCount() { return portAlarms.size(); }
    public int getSmugglerNpcCount() { return smugglerNpcProfiles.size(); }
    public int getBountyNpcCount() { return bountyNpcProfiles.size(); }
    public boolean hasEscapeCenter() { return portEscapeCenter != null; }
    public Map<String, PortGuardPost> getPortGuards() { return Collections.unmodifiableMap(portGuards); }
    public Map<String, PortCargoStash> getPortCargos() { return Collections.unmodifiableMap(portCargos); }
    public Map<String, PortAlarmRelay> getPortAlarms() { return Collections.unmodifiableMap(portAlarms); }
    public @Nullable Location getPortEscapeCenter() { return portEscapeCenter != null ? portEscapeCenter.clone() : null; }
    public double getPortEscapeRadius() { return portEscapeRadius; }
    public boolean isAlarmsJammed() { return System.currentTimeMillis() < alarmJammedUntilMs; }
    public boolean isPlayerInActivePortHeist(@Nullable UUID playerId) {
        if (playerId == null) return false;
        ActiveContract ac = activeContracts.get(playerId);
        return ac != null && (ac.state == ContractState.IMPOUNDED_PORT || ac.state == ContractState.ESCAPING_PORT);
    }
    public void recordSentinelKilled(@Nullable Player killer) {
        if (killer != null) advanceActiveBounty(killer, BountyKind.HUNT_SENTINELS, 1);
    }

    public Set<String> getAllPortIds() {
        Set<String> all = new LinkedHashSet<>(portGuards.keySet());
        all.addAll(portCargos.keySet());
        all.addAll(portAlarms.keySet());
        return all;
    }

    public void forceTestHeist(Player p) {
        if (portCargos.isEmpty()) {
            DCMessage.sendError(p, "Add at least one Cargo Stash first via &#FFFFFF/lc slums port addcargo <id> <landmark>&#FCA5A5.");
            return;
        }
        cancelContract(p);
        SmugglerOffer sample = offers.isEmpty()
                ? new SmugglerOffer("test_crate", "kouroush_vein_shard", 2, 0.0, 100, "Impounded Kouroush Haul")
                : offers.get(0);
        PortCargoStash stash = portCargos.values().iterator().next();
        ActiveContract c = new ActiveContract(p.getUniqueId(), sample, 25_000L, ContractState.IMPOUNDED_PORT, System.currentTimeMillis());
        c.cargoStash = stash;
        c.hudBar = BossBar.bossBar(
                ColorUtil.toComponent("&#EF4444&lImpounded at Spaceport &8| &f" + stash.landmarkLabel()),
                1.0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        p.showBossBar(c.hudBar);
        activeContracts.put(p.getUniqueId(), c);
        DCMessage.sendWarning(p, "Simulated Spaceport Impoundment at \"&#FFFFFF" + stash.landmarkLabel() + "&#FDE047\".");
    }

    public void cancelContract(Player p) {
        ActiveContract prev = activeContracts.remove(p.getUniqueId());
        if (prev != null && prev.hudBar != null) p.hideBossBar(prev.hudBar);
    }

    private void previewPortSetup(Player viewer) {
        World w = viewer.getWorld();
        for (PortGuardPost g : portGuards.values()) {
            if (!w.getName().equalsIgnoreCase(g.world())) continue;
            w.spawnParticle(Particle.FLAME, g.x(), g.y() + 1.0, g.z(), 12, 0.2, 0.4, 0.2, 0.01);
        }
        for (PortCargoStash c : portCargos.values()) {
            if (!w.getName().equalsIgnoreCase(c.world())) continue;
            w.spawnParticle(Particle.HAPPY_VILLAGER, c.x() + 0.5, c.y() + 1.2, c.z() + 0.5, 16, 0.3, 0.3, 0.3, 0.02);
        }
        for (PortAlarmRelay a : portAlarms.values()) {
            if (!w.getName().equalsIgnoreCase(a.world())) continue;
            w.spawnParticle(Particle.ELECTRIC_SPARK, a.x() + 0.5, a.y() + 1.2, a.z() + 0.5, 16, 0.25, 0.35, 0.25, 0.03);
        }
        DCMessage.sendInfo(viewer, "Previewing Port Guards (flame), Cargo Stashes (green) & Alarm Relays (spark).");
    }

    public void handleSmugglerCommand(CommandSender sender, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "menu";
        if (sub.equals("rotate")) {
            marketRotationOffset++;
            DCMessage.sendGeneral(sender, "Rotated all Smuggler & Bounty market stock to cycle &#FFFFFF#"
                    + SlumsUnderworldProfiles.currentCycleEpoch(marketRotationOffset) + "&#0CBF93.");
            return;
        }
        if (sub.equals("list")) {
            long remSec = SlumsUnderworldProfiles.secondsUntilNextRotation();
            DCMessage.sendInfo(sender, "Registered Smugglers: &#FFFFFF" + smugglerNpcProfiles.size()
                    + " &#BAE6FD(next stock rotation in &#FFFFFF" + (remSec / 60) + "m " + (remSec % 60) + "s&#BAE6FD):");
            for (Map.Entry<Integer, String> e : smugglerNpcProfiles.entrySet()) {
                SmugglerArchetype a = SlumsUnderworldProfiles.getSmugglerArchetype(e.getValue());
                DCMessage.sendInfo(sender, " &8• &#FFFFFF#" + e.getKey() + " &8-> " + a.accentHex() + a.displayName()
                        + " &8[" + a.specialty() + ", " + a.deliveryDelaySeconds() + "s ETA]");
            }
            return;
        }
        if (!(sender instanceof Player p)) {
            DCMessage.sendError(sender, "Run in-game.");
            return;
        }
        switch (sub) {
            case "menu", "open" -> openSmugglerGui(p);
            case "wand" -> giveRoleWandDirect(p, SlumsRoleType.SMUGGLER);
            case "bindnpc" -> {
                NPC nearest = findNearestCitizensNpc(p, 25.0);
                if (nearest == null) {
                    DCMessage.sendError(p, "Stand within 5m of a Citizens NPC first.");
                    return;
                }
                String key = args.length >= 3
                        ? SlumsUnderworldProfiles.getSmugglerArchetype(args[2]).key()
                        : pickLeastUsedSmugglerKey();
                SmugglerArchetype arch = SlumsUnderworldProfiles.getSmugglerArchetype(key);
                bountyNpcProfiles.remove(nearest.getId());
                nearest.data().remove(TAG_BOUNTY_NPC);
                smugglerNpcProfiles.put(nearest.getId(), arch.key());
                syncedNpcIds.add(nearest.getId());
                nearest.data().setPersistent(TAG_SMUGGLER_NPC, true);
                applySmugglerIdentity(nearest, arch);
                saveConfig();
                DCMessage.sendGeneral(p, "Bound NPC &#FFFFFF#" + nearest.getId() + " &#0CBF93as "
                        + arch.accentHex() + "&l" + arch.displayName() + " &8[" + arch.specialty() + "]");
            }
            default -> DCMessage.sendHelp(p, "Usage: &#FFFFFF/lc slums smuggler <menu|wand|bindnpc [profile]|rotate|list>");
        }
    }

    public void handleBountyCommand(CommandSender sender, String[] args) {
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "menu";
        if (sub.equals("list")) {
            long remSec = SlumsUnderworldProfiles.secondsUntilNextRotation();
            DCMessage.sendInfo(sender, "Registered Bounty Hunters: &#FFFFFF" + bountyNpcProfiles.size()
                    + " &#BAE6FD(next contract rotation in &#FFFFFF" + (remSec / 60) + "m " + (remSec % 60) + "s&#BAE6FD):");
            for (Map.Entry<Integer, String> e : bountyNpcProfiles.entrySet()) {
                BountyArchetype a = SlumsUnderworldProfiles.getBountyArchetype(e.getValue());
                DCMessage.sendInfo(sender, " &8• &#FFFFFF#" + e.getKey() + " &8-> " + a.accentHex() + a.displayName()
                        + " &8[" + a.specialty() + "]");
            }
            return;
        }
        if (!(sender instanceof Player p)) {
            DCMessage.sendError(sender, "Run in-game.");
            return;
        }
        switch (sub) {
            case "menu", "open" -> openBountyGui(p);
            case "wand" -> giveRoleWandDirect(p, SlumsRoleType.BOUNTY);
            case "cancel" -> {
                cancelActiveBounty(p);
                DCMessage.sendInfo(p, "Cleared active Bounty Hunter contract.");
            }
            case "bindnpc" -> {
                NPC nearest = findNearestCitizensNpc(p, 25.0);
                if (nearest == null) {
                    DCMessage.sendError(p, "Stand within 5m of a Citizens NPC first.");
                    return;
                }
                String key = args.length >= 3
                        ? SlumsUnderworldProfiles.getBountyArchetype(args[2]).key()
                        : pickLeastUsedBountyKey();
                BountyArchetype arch = SlumsUnderworldProfiles.getBountyArchetype(key);
                smugglerNpcProfiles.remove(nearest.getId());
                nearest.data().remove(TAG_SMUGGLER_NPC);
                bountyNpcProfiles.put(nearest.getId(), arch.key());
                syncedNpcIds.add(nearest.getId());
                nearest.data().setPersistent(TAG_BOUNTY_NPC, true);
                applyBountyIdentity(nearest, arch);
                saveConfig();
                DCMessage.sendGeneral(p, "Bound NPC &#FFFFFF#" + nearest.getId() + " &#0CBF93as "
                        + arch.accentHex() + "&l" + arch.displayName() + " &8[" + arch.specialty() + "]");
            }
            default -> DCMessage.sendHelp(p, "Usage: &#FFFFFF/lc slums bounty <menu|wand|bindnpc [hunter]|list|cancel>");
        }
    }

    private @Nullable NPC findNearestCitizensNpc(Player p, double maxDistSq) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Citizens")) return null;
        NPC nearest = null;
        double best = maxDistSq;
        for (NPC npc : CitizensAPI.getNPCRegistry()) {
            if (!npc.isSpawned() || npc.getEntity() == null || !npc.getEntity().getWorld().equals(p.getWorld())) continue;
            double d = npc.getEntity().getLocation().distanceSquared(p.getLocation());
            if (d < best) { best = d; nearest = npc; }
        }
        return nearest;
    }

    // =========================================================================
    // Helpers & Cleanup
    // =========================================================================

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        cancelBikeRide(uid, true);
        lastSafeSlumsLoc.remove(uid);
        playerDoorAccess.remove(uid);
        slumsOccupants.remove(uid);
        boundaryRecallCooldownMs.remove(uid);
        ActiveContract c = activeContracts.get(uid);
        if (c != null && c.hudBar != null) event.getPlayer().hideBossBar(c.hudBar);
        ActiveBounty b = activeBounties.get(uid);
        if (b != null && b.hudBar != null) event.getPlayer().hideBossBar(b.hudBar);
    }

    private void directTeleportNoTpEffect(Player p, Location dest) {
        if (p == null || !p.isOnline() || dest == null || dest.getWorld() == null) return;
        p.setMetadata("no_tpeffect", new FixedMetadataValue(plugin, true));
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

    private static int trustDiscountPct(TrustTier tier) {
        return switch (tier) {
            case KNOWN_FACE -> 10;
            case STREET_EAR -> 20;
            case SYNDICATE_BLOOD -> 30;
            default -> 0;
        };
    }

    private static int trustRiskMitigationPct(TrustTier tier) {
        return switch (tier) {
            case KNOWN_FACE -> 6;
            case STREET_EAR -> 12;
            case SYNDICATE_BLOOD -> 20;
            default -> 0;
        };
    }

    private static double computeDiscountedPrice(double base, TrustTier tier) {
        return Math.max(50.0, Math.round(base * (1.0 - trustDiscountPct(tier) / 100.0)));
    }

    private static ItemStack makeBackButton(String display, List<String> loreLines) {
        ItemStack skull = HeadUtil.createBackButton(display, loreLines);
        ItemMeta meta = skull.getItemMeta();
        if (meta != null) {
            GemShopGuiFrame.markNoTooltipRewrite(meta);
            skull.setItemMeta(meta);
        }
        return skull;
    }

    private static ItemStack makeHeadItem(String base64, String display, List<String> loreLines) {
        ItemStack skull = HeadUtil.getCustomHead(base64);
        ItemMeta meta = skull.getItemMeta();
        if (meta != null) {
            GemShopGuiFrame.markNoTooltipRewrite(meta);
            meta.displayName(ColorUtil.toItemComponent(display));
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            for (String s : loreLines) lore.add(ColorUtil.toItemComponent(s));
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            skull.setItemMeta(meta);
        }
        return skull;
    }

    private boolean depositVault(Player player, double amount) {
        if (amount <= 0) return true;
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            var rsp = Bukkit.getServicesManager().getRegistration(econClass);
            if (rsp == null) return false;
            Object econ = rsp.getProvider();
            Method deposit = econClass.getMethod("depositPlayer", OfflinePlayer.class, double.class);
            Object resp = deposit.invoke(econ, player, amount);
            return resp != null && (boolean) resp.getClass().getMethod("transactionSuccess").invoke(resp);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean withdrawVault(Player player, double amount) {
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            var rsp = Bukkit.getServicesManager().getRegistration(econClass);
            if (rsp == null) return false;
            Object econ = rsp.getProvider();
            Method has = econClass.getMethod("has", OfflinePlayer.class, double.class);
            if (!(boolean) has.invoke(econ, player, amount)) return false;
            Method withdraw = econClass.getMethod("withdrawPlayer", OfflinePlayer.class, double.class);
            Object resp = withdraw.invoke(econ, player, amount);
            return resp != null && (boolean) resp.getClass().getMethod("transactionSuccess").invoke(resp);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
