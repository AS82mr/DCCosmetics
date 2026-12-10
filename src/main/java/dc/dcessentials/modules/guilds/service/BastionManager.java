package dc.dcessentials.modules.guilds.service;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.AbstractDelegateExtent;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardWriter;
import com.sk89q.worldedit.function.operation.ForwardExtentCopy;
import com.sk89q.worldedit.function.operation.Operation;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.database.DatabaseManager;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.guilds.GriefPreventionHook;
import dc.dcessentials.modules.guilds.GuildsHook;
import dc.dcessentials.modules.guilds.model.BastionHardwareType;
import dc.dcessentials.modules.guilds.model.BastionNode;
import dc.dcessentials.modules.guilds.model.CoreLevelSpec;
import dc.dcessentials.modules.guilds.model.GuildBastion;
import dc.dcessentials.modules.guilds.model.GuildLevelSpec;
import dc.dcessentials.modules.guilds.model.RaidDeployable;
import dc.dcessentials.modules.items.tooltip.TooltipRenderer;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.EulerAngle;
import org.bukkit.util.Transformation;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central coordinator for Phase 5: Frontier Bastions, 4-hour Raid Windows,
 * CoC-style Guild Cores (Lv 1-5), Cable Power Networks, Mini Extractors,
 * 1-hour Frontier Lease expiry, FAWE container-safe snapshots, and Solo Admin Testing.
 */
public class BastionManager {

    public static final NamespacedKey BASTION_HARDWARE_KEY = new NamespacedKey("dcessentials", "bastion_hardware");
    public static final NamespacedKey AEGIS_SHIELD_DURA_KEY = new NamespacedKey("dcessentials", "bastion_shield_dura");
    public static final NamespacedKey CORE_ENTITY_TAG_KEY = new NamespacedKey("dcessentials", "bastion_core_entity");
    public static final String CORE_ENTITY_TAG = "dce_bastion_core";
    public static final String CORE_ITEMSADDER_ID = "elitecreatures:scifi_generator";

    private final DCCosmetics plugin;
    private final CableNetworkService cableService;
    private final CoreDefenseService defenseService;
    private final BastionHologramService hologramService;

    private final Map<String, GuildBastion> bastionsById = new ConcurrentHashMap<>();
    private final Map<Long, DatabaseManager.FrontierLeaseRecord> frontierLeases = new ConcurrentHashMap<>();
    private final Map<UUID, BossBar> activeSiegeBars = new ConcurrentHashMap<>();

    // Configured in plugins/DCEssentials/bastions.yml
    private String frontierWorld = "highlands";
    private String centerMode = "spawn";
    private double centerX = 0.0;
    private double centerZ = 0.0;
    private int frontierRadius = 1500;
    private long frontierLeaseSeconds = 3600L;
    private int minBastionArea = 625;
    private int coreMinY = 40;
    private int coreMaxY = 200;
    private int maxCoreOverhead = 15;
    private long raidIntervalSeconds = 14400L; // Every 4 hours
    private long raidDurationSeconds = 3600L; // 1 hour Raid Window
    private long rebuildShieldSeconds = 2700L; // 45m Rebuild Shield
    private long conquerCooldownSeconds = 21600L; // 6h conquer prize lock
    private long dominionBuffSeconds = 7200L; // 2h Dominion buff

    // Live Raid Window clock state
    private boolean siegeOpen = false;
    private boolean adminForcedSiege = false;
    private long cycleNextOpenAt = 0L;
    private long siegeClosesAt = 0L;

    private BukkitTask secondTickTask;
    private BukkitTask guideParticleTask;
    private BukkitTask minuteTickTask;
    private long secondCounter = 0L;

    private final Map<String, Long> recentlyRemovedPos = new ConcurrentHashMap<>();
    private final Map<String, Long> lastSyncByBastion = new ConcurrentHashMap<>();
    private final Map<String, String> lastStubByBastion = new ConcurrentHashMap<>();
    private final Map<String, Long> lastCoreRepairAt = new ConcurrentHashMap<>();
    private final Set<UUID> adminTestRaiders = ConcurrentHashMap.newKeySet();
    private final Map<UUID, RaidDeployable> raidDeployables = new ConcurrentHashMap<>();
    private final Map<UUID, Long> missingNodeFirstSeen = new ConcurrentHashMap<>();
    private final Map<String, Long> jammedTurrets = new ConcurrentHashMap<>();
    private final Map<String, Long> guildXpByGuildId = new ConcurrentHashMap<>();
    private volatile Method cfByEntityMethod;
    private volatile Method cfByBlockMethod;
    private volatile Method cfRemoveMethod;
    private volatile Method cfGetIdMethod;
    private volatile boolean cfReflectionResolved = false;

    public BastionManager(DCCosmetics plugin) {
        this.plugin = plugin;
        this.cableService = new CableNetworkService();
        this.defenseService = new CoreDefenseService(plugin);
        this.hologramService = new BastionHologramService(plugin);
    }

    public CableNetworkService getCableService() { return cableService; }
    public CoreDefenseService getDefenseService() { return defenseService; }
    public BastionHologramService getHologramService() { return hologramService; }
    public String getFrontierWorldName() { return frontierWorld; }
    public int getFrontierRadius() { return frontierRadius; }
    public int getMinBastionArea() { return minBastionArea; }
    public int getCoreMinY() { return coreMinY; }
    public int getCoreMaxY() { return coreMaxY; }
    public int getMaxCoreOverhead() { return maxCoreOverhead; }
    public boolean isSiegeOpen() { return siegeOpen; }

    public long getSecondsUntilNextTransition() {
        long now = System.currentTimeMillis();
        if (siegeOpen) {
            return Math.max(0L, (siegeClosesAt - now) / 1000L);
        }
        return Math.max(0L, (cycleNextOpenAt - now) / 1000L);
    }

    public void start() {
        loadOrCreateConfig();
        loadFromDatabase();
        hologramService.purgeOrphanedHolograms();

        long now = System.currentTimeMillis();
        this.siegeOpen = false;
        this.adminForcedSiege = false;
        this.cycleNextOpenAt = now + (raidIntervalSeconds * 1000L);

        if (secondTickTask != null) secondTickTask.cancel();
        if (guideParticleTask != null) guideParticleTask.cancel();
        if (minuteTickTask != null) minuteTickTask.cancel();

        this.secondTickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickPerSecond, 20L, 20L);
        this.guideParticleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickHeldCableGuides, 15L, 10L);
        this.minuteTickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickPerMinute, 100L, 1200L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            syncLiveGuildTiersAndProgression();
            syncAllLoadedBastions(true);
        }, 40L);
    }

    public void reload() {
        loadOrCreateConfig();
        loadGuildProgression();
        syncLiveGuildTiersAndProgression();
        syncAllLoadedBastions(true);
        for (GuildBastion b : bastionsById.values()) {
            recalculateGrid(b);
        }
        hologramService.refreshAll(bastionsById.values(), siegeOpen);
    }

    public void shutdown() {
        if (secondTickTask != null) {
            secondTickTask.cancel();
            secondTickTask = null;
        }
        if (guideParticleTask != null) {
            guideParticleTask.cancel();
            guideParticleTask = null;
        }
        if (minuteTickTask != null) {
            minuteTickTask.cancel();
            minuteTickTask = null;
        }
        clearAllSiegeBars();
        adminTestRaiders.clear();
        cleanupAllRaidDeployables(true);
        defenseService.cleanupSentinels();
        hologramService.cleanupAll();
        saveGuildProgression(true);

        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null) {
            for (GuildBastion b : bastionsById.values()) {
                db.saveBastion(b, true);
            }
        }
    }

    private void loadFromDatabase() {
        loadGuildProgression();
        bastionsById.clear();
        frontierLeases.clear();
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null) return;

        for (GuildBastion b : db.loadAllBastionsSync()) {
            recalculateGrid(b);
            bastionsById.put(b.getId(), b);
        }
        frontierLeases.putAll(db.loadFrontierLeasesSync());
        plugin.getLogger().info("[Bastions] Loaded " + bastionsById.size() + " Bastions and "
                + frontierLeases.size() + " Frontier claim leases.");
    }

    // -------------------------------------------------------------------------
    // Lookup Helpers
    // -------------------------------------------------------------------------

    public Collection<GuildBastion> getAllBastions() {
        return Collections.unmodifiableCollection(bastionsById.values());
    }

    public GuildBastion getBastionById(String id) {
        return id != null ? bastionsById.get(id) : null;
    }

    public GuildBastion getBastionAt(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        for (GuildBastion b : bastionsById.values()) {
            if (b.contains(loc)) return b;
        }
        return null;
    }

    public GuildBastion getBastionByClaimId(long claimId) {
        if (claimId < 0) return null;
        for (GuildBastion b : bastionsById.values()) {
            if (!b.isTestBastion() && b.getClaimId() == claimId) return b;
        }
        return null;
    }

    public GuildBastion getBastionForGuild(String guildId) {
        if (guildId == null || guildId.isBlank()) return null;
        for (GuildBastion b : bastionsById.values()) {
            if (!b.isTestBastion() && guildId.equalsIgnoreCase(b.getGuildId())) return b;
        }
        return null;
    }

    public GuildBastion getBastionForPlayer(Player player) {
        String gid = GuildsHook.getPlayerGuildId(player);
        return getBastionForGuild(gid);
    }

    public boolean isInFrontierZone(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equalsIgnoreCase(frontierWorld)) return false;
        double[] c = resolveFrontierCenter(loc.getWorld());
        double dx = loc.getX() - c[0];
        double dz = loc.getZ() - c[1];
        return (dx * dx) + (dz * dz) <= (double) frontierRadius * frontierRadius;
    }

    public double[] resolveFrontierCenter(World w) {
        if ("fixed".equalsIgnoreCase(centerMode) || w == null) {
            return new double[]{centerX, centerZ};
        }
        Location sp = w.getSpawnLocation();
        return new double[]{sp.getX(), sp.getZ()};
    }

    public boolean isClaimWithinFrontier(GriefPreventionHook.ClaimInfo claim) {
        if (claim == null || !claim.worldName().equalsIgnoreCase(frontierWorld)) return false;
        World w = Bukkit.getWorld(claim.worldName());
        if (w == null) return false;
        double[] c = resolveFrontierCenter(w);
        double clampedX = Math.max(claim.minX(), Math.min(claim.maxX(), c[0]));
        double clampedZ = Math.max(claim.minZ(), Math.min(claim.maxZ(), c[1]));
        double dx = clampedX - c[0];
        double dz = clampedZ - c[1];
        return (dx * dx) + (dz * dz) <= (double) frontierRadius * frontierRadius;
    }

    // -------------------------------------------------------------------------
    // Raid Window Schedule & Lifecycle
    // -------------------------------------------------------------------------

    private void tickPerSecond() {
        long now = System.currentTimeMillis();
        secondCounter++;

        if (!siegeOpen && now >= cycleNextOpenAt) {
            startRaidWindow(raidDurationSeconds, false);
        } else if (siegeOpen && now >= siegeClosesAt) {
            stopRaidWindow(false);
        }

        if (secondCounter % 5L == 0L) {
            for (GuildBastion b : bastionsById.values()) {
                ensureCorePresent(b);
                syncLoadedHardwareNodes(b, false);
            }
        }
        if (secondCounter % 2L == 0L) {
            for (GuildBastion b : bastionsById.values()) {
                cableService.pulseVisuals(b, null);
            }
        }

        tickRaidDeployablesLifecycle(now);
        defenseService.tickAll(bastionsById.values(), siegeOpen, this);
        hologramService.refreshAll(bastionsById.values(), raidDeployables.values(), siegeOpen);
        updateSiegeBossBars();
    }

    private void tickPerMinute() {
        tickExtractorsAndCaps();
        tickFrontierClaimLeases();
    }

    public void startRaidWindow(long durationSec, boolean manualAdmin) {
        long safeDur = Math.max(60L, durationSec);
        this.siegeOpen = true;
        this.adminForcedSiege = manualAdmin;
        this.siegeClosesAt = System.currentTimeMillis() + (safeDur * 1000L);

        for (GuildBastion b : bastionsById.values()) {
            b.getBlockDamageMap().clear();
            saveSnapshotAsyncSafe(b);
        }

        String label = formatDuration(safeDur);
        for (Player p : Bukkit.getOnlinePlayers()) {
            DCMessage.sendEvent(p, "&#EF4444⚔ GUILD SIEGE OPEN! &#FDE047Frontier Bastions in &#FFFFFF"
                    + frontierWorld + "&#FDE047 are now raidable for &#FFFFFF" + label + "&#FDE047! (&f/guild&7)");
            p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 0.8f, 1.0f);
        }
    }

    public void stopRaidWindow(boolean manualAdmin) {
        if (!siegeOpen) return;
        this.siegeOpen = false;
        this.adminForcedSiege = false;
        this.cycleNextOpenAt = System.currentTimeMillis() + (raidIntervalSeconds * 1000L);
        clearAllSiegeBars();
        adminTestRaiders.clear();
        jammedTurrets.clear();
        cleanupAllRaidDeployables(true);
        defenseService.cleanupSentinels();

        for (GuildBastion b : bastionsById.values()) {
            boolean damaged = !b.getBlockDamageMap().isEmpty()
                    || b.getCoreHp() < b.getMaxCoreHp()
                    || hasPreRaidNodeLosses(b);
            b.getBlockDamageMap().clear();
            b.getRaidDamageByPlayer().clear();
            if (!b.isRebuilding() && damaged) {
                b.setCoreHp(b.getMaxCoreHp());
                restoreSnapshotAndRepair(b);
            }
            saveBastion(b, false);
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            DCMessage.sendEvent(p, "&#34D399🛡 GUILD SIEGE ENDED! &#BAE6FDAll Frontier Bastions are reinforced. Next Raid Window in &#FFFFFF"
                    + formatDuration(raidIntervalSeconds) + "&#BAE6FD.");
        }
    }

    private void tickExtractorsAndCaps() {
        long now = System.currentTimeMillis();
        DatabaseManager db = plugin.getDatabaseManager();

        for (GuildBastion b : bastionsById.values()) {
            if (b.isRebuilding()) continue;
            boolean dirty = false;
            double mult = b.hasDominionBuff() ? 1.25 : 1.0;

            for (BastionNode node : b.getNodes()) {
                if (!node.isPowered() || !node.getType().isExtractor()) continue;
                // Generate per minute up to buffer cap
                double maxCoins = 50000.0 + (b.getCoreLevel() * 25000.0);
                int maxMicro = 20 + (b.getCoreLevel() * 10);
                int maxEmbers = 4 + b.getCoreLevel();

                if (node.getStoredCoins() < maxCoins) {
                    node.setStoredCoins(Math.min(maxCoins, node.getStoredCoins() + (350.0 * b.getCoreLevel() * mult)));
                    dirty = true;
                }
                if (node.getStoredMicro() < maxMicro) {
                    node.setStoredMicro(Math.min(maxMicro, node.getStoredMicro() + (b.getCoreLevel() >= 3 ? 2 : 1)));
                    dirty = true;
                }
                if (b.getCoreLevel() >= 3 && node.getStoredEmbers() < maxEmbers && Math.random() < (0.10 * mult)) {
                    node.setStoredEmbers(node.getStoredEmbers() + 1);
                    dirty = true;
                }
            }
            if (dirty && db != null) {
                db.saveBastion(b, false);
            }
        }
    }

    private void tickFrontierClaimLeases() {
        World w = Bukkit.getWorld(frontierWorld);
        if (w == null || !GriefPreventionHook.isAvailable()) return;

        DatabaseManager db = plugin.getDatabaseManager();
        long now = System.currentTimeMillis();
        Set<Long> seenFrontierIds = new HashSet<>();

        for (GriefPreventionHook.ClaimInfo claim : GriefPreventionHook.getAllClaimsInWorld(w)) {
            if (claim.isAdminClaim()) continue;
            if (!isClaimWithinFrontier(claim)) continue;
            if (getBastionByClaimId(claim.id()) != null) {
                if (frontierLeases.remove(claim.id()) != null && db != null) {
                    db.deleteFrontierLease(claim.id());
                }
                continue;
            }

            seenFrontierIds.add(claim.id());
            var existing = frontierLeases.get(claim.id());
            if (existing == null) {
                var rec = new DatabaseManager.FrontierLeaseRecord(claim.id(), claim.ownerId(), frontierWorld, now, 0L);
                frontierLeases.put(claim.id(), rec);
                if (db != null) db.saveFrontierLease(rec);
                warnClaimOwner(claim, frontierLeaseSeconds);
                continue;
            }

            long ageSec = (now - existing.firstSeenAt()) / 1000L;
            long remSec = frontierLeaseSeconds - ageSec;

            if (remSec <= 0L) {
                // Skip expiring if owner has bypass admin permission online
                Player onlineOwner = claim.ownerId() != null ? Bukkit.getPlayer(claim.ownerId()) : null;
                if (onlineOwner != null && onlineOwner.hasPermission("dcessentials.admin")) {
                    continue;
                }
                boolean deleted = GriefPreventionHook.deleteClaim(claim.id());
                if (deleted) {
                    frontierLeases.remove(claim.id());
                    if (db != null) db.deleteFrontierLease(claim.id());
                    if (onlineOwner != null) {
                        DCMessage.sendWarning(onlineOwner, "Your unpromoted Frontier claim (#" + claim.id()
                                + ") inside " + frontierRadius + "m expired after 1 hour. Claim a Guild Bastion via /guild!");
                    }
                }
            } else if ((remSec <= 900L && now - existing.lastWarnAt() > 600_000L)
                    || (remSec <= 300L && now - existing.lastWarnAt() > 180_000L)) {
                var updated = new DatabaseManager.FrontierLeaseRecord(
                        claim.id(), claim.ownerId(), frontierWorld, existing.firstSeenAt(), now);
                frontierLeases.put(claim.id(), updated);
                if (db != null) db.saveFrontierLease(updated);
                warnClaimOwner(claim, remSec);
            }
        }

        // Prune leases whose claims were already abandoned
        Iterator<Long> it = frontierLeases.keySet().iterator();
        while (it.hasNext()) {
            long id = it.next();
            if (!seenFrontierIds.contains(id)) {
                it.remove();
                if (db != null) db.deleteFrontierLease(id);
            }
        }
    }

    private void warnClaimOwner(GriefPreventionHook.ClaimInfo claim, long remainingSec) {
        if (claim.ownerId() == null) return;
        Player owner = Bukkit.getPlayer(claim.ownerId());
        if (owner != null && owner.isOnline()) {
            DCMessage.sendWarning(owner, "Frontier Claim (#" + claim.id() + ") is inside " + frontierRadius
                    + "m! Promote it to a Guild Bastion via /guild or /claim within " + formatDuration(remainingSec) + ".");
        }
    }

    // -------------------------------------------------------------------------
    // Bastion Promotion, Upgrade & Core Validation
    // -------------------------------------------------------------------------

    public boolean promoteStandingClaimToBastion(Player player) {
        if (player == null) return false;
        GuildsHook.GuildSummary guild = GuildsHook.getGuildSummary(player);
        if (guild == null) {
            DCMessage.sendError(player, "Join or create a Guild first via /guild!");
            return false;
        }
        int roleLevel = GuildsHook.getPlayerRoleLevel(player);
        if (roleLevel > 1 && !player.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(player, "Only Guild Leaders or Officers can establish a Bastion.");
            return false;
        }
        if (getBastionForGuild(guild.id()) != null) {
            DCMessage.sendError(player, "Your Guild already controls a Frontier Bastion!");
            return false;
        }

        Location loc = player.getLocation();
        if (loc.getWorld() == null || !loc.getWorld().getName().equalsIgnoreCase(frontierWorld)) {
            DCMessage.sendError(player, "Guild Bastions can only be established in &#FFFFFF" + frontierWorld + "&#FCA5A5.");
            return false;
        }
        if (!isInFrontierZone(loc)) {
            DCMessage.sendError(player, "Move within &#FFFFFF" + frontierRadius + "m&#FCA5A5 of world spawn to anchor a Frontier Bastion.");
            return false;
        }

        GriefPreventionHook.ClaimInfo claim = GriefPreventionHook.getClaimAt(loc);
        if (claim == null || claim.isAdminClaim()) {
            DCMessage.sendError(player, "Stand inside your own GriefPrevention land claim to promote it!");
            return false;
        }
        if (!GriefPreventionHook.hasManageOrOwnerAccess(claim, player.getUniqueId())
                && !player.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(player, "You must own or manage this land claim to promote it.");
            return false;
        }
        if (getBastionByClaimId(claim.id()) != null) {
            DCMessage.sendError(player, "This claim is already registered as a Guild Bastion.");
            return false;
        }
        if (claim.area() < minBastionArea) {
            DCMessage.sendError(player, "Claim too small (" + claim.width() + "x" + claim.length()
                    + "). Minimum Bastion size is &#FFFFFF" + minBastionArea + " blocks (25x25)&#FCA5A5.");
            return false;
        }

        if (!loc.getBlock().getRelative(org.bukkit.block.BlockFace.DOWN).getType().isSolid()) {
            DCMessage.sendError(player, "Stand on solid ground inside your claim to anchor the Guild Core!");
            return false;
        }

        String placementErr = validateCorePlacement(loc.getBlock());
        if (placementErr != null) {
            DCMessage.sendError(player, placementErr);
            return false;
        }

        String id = "b_" + guild.id().replaceAll("[^A-Za-z0-9_]", "");
        if (bastionsById.containsKey(id)) {
            id = id + "_" + (System.currentTimeMillis() % 10000);
        }

        Block coreBlock = loc.getBlock();
        GuildBastion bastion = new GuildBastion(
                id,
                guild.id(),
                guild.name(),
                claim.id(),
                loc.getWorld().getName(),
                claim.minX(),
                claim.maxX(),
                claim.minZ(),
                claim.maxZ(),
                coreBlock.getX(),
                coreBlock.getY(),
                coreBlock.getZ(),
                1,
                CoreLevelSpec.LV1.getMaxHp(),
                0L,
                0L,
                0L,
                false,
                System.currentTimeMillis()
        );

        spawnFurnitureOrBlock(coreBlock.getLocation(), CORE_ITEMSADDER_ID, Material.RESPAWN_ANCHOR);
        bastionsById.put(bastion.getId(), bastion);
        frontierLeases.remove(claim.id());
        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().deleteFrontierLease(claim.id());
            plugin.getDatabaseManager().saveBastion(bastion, false);
        }

        saveSnapshotAsyncSafe(bastion);
        hologramService.refreshBastion(bastion, siegeOpen);
        player.playSound(loc, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.25f);
        DCMessage.sendGeneral(player, "Guild Bastion Anchored! Core Lv.1 placed for &#FFFFFF" + guild.name()
                + "&#0CBF93. Wire Extractors & Turrets via /guild!");
        return true;
    }

    public String validateCorePlacement(Block coreBlock) {
        if (coreBlock == null) return "Invalid Core location.";
        int y = coreBlock.getY();
        if (y < coreMinY || y > coreMaxY) {
            return "Guild Core must be placed between Y=" + coreMinY + " and Y=" + coreMaxY + " (anti-bedrock box rule).";
        }
        int overhead = countMaxSolidOverhead(coreBlock, maxCoreOverhead + 5);
        if (overhead > maxCoreOverhead) {
            return "Core ceiling too thick (" + overhead + " blocks). Max overhead cover is " + maxCoreOverhead + " blocks!";
        }
        return null;
    }

    public int countMaxSolidOverhead(Block coreBlock, int capCheck) {
        if (coreBlock == null || coreBlock.getWorld() == null) return 0;
        World w = coreBlock.getWorld();
        int maxY = Math.min(w.getMaxHeight() - 1, coreBlock.getY() + 180);
        int solid = 0;
        for (int y = coreBlock.getY() + 2; y <= maxY; y++) {
            Material m = w.getBlockAt(coreBlock.getX(), y, coreBlock.getZ()).getType();
            if (m.isSolid() && m != Material.BARRIER) {
                solid++;
                if (solid >= capCheck) return solid;
            }
        }
        return solid;
    }

    public boolean upgradeCore(Player player) {
        GuildBastion b = getBastionForPlayer(player);
        if (b == null) {
            DCMessage.sendError(player, "Your Guild does not have a Frontier Bastion yet.");
            return false;
        }
        if (GuildsHook.getPlayerRoleLevel(player) > 1 && !player.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(player, "Only Guild Leaders/Officers can upgrade the Core.");
            return false;
        }
        if (siegeOpen) {
            DCMessage.sendError(player, "Cannot upgrade the Core during an active Siege Window!");
            return false;
        }
        if (b.getCoreLevel() >= 5) {
            DCMessage.sendWarning(player, "Your Guild Core is already at Maximum Level (Lv.5)!");
            return false;
        }
        CoreLevelSpec next = b.getCoreSpec().next();
        int guildLevel = Math.max(1, GuildsHook.getPlayerGuildTier(player));
        if (guildLevel < next.getRequiredGuildLevel()) {
            DCMessage.sendError(player, "Requires Guild &#FFFFFFLv." + next.getRequiredGuildLevel()
                    + "&#FCA5A5 to upgrade Core to Lv." + next.getLevel() + " (Current: Guild Lv." + guildLevel + "). Level up via /guild!");
            return false;
        }
        var forge = plugin.getForgeManager();
        if (forge != null) {
            if (!forge.hasCoinBalance(player, next.getUpgradeCost())) {
                DCMessage.sendError(player, "Need &#FFFFFF$" + formatMoney(next.getUpgradeCost()) + "&#FCA5A5 to upgrade Core to Lv." + next.getLevel() + ".");
                return false;
            }
            if (!forge.withdrawCoins(player, next.getUpgradeCost())) {
                DCMessage.sendError(player, "Economy transaction failed.");
                return false;
            }
        }
        b.setCoreLevel(next.getLevel());
        ensureCorePresent(b);
        recalculateGrid(b);
        saveBastion(b, false);
        hologramService.refreshBastion(b, siegeOpen);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.2f);
        DCMessage.sendGeneral(player, "Upgraded Core to &#FFFFFFLv." + next.getLevel() + " (" + next.getShortName()
                + ")&#0CBF93! Capacity: &#FFFFFF" + next.getMaxExtractors() + " Extractors & " + next.getMaxTurrets() + " Turrets.");
        return true;
    }

    public boolean isCoreArea(GuildBastion bastion, Location loc) {
        if (bastion == null || loc == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().getName().equalsIgnoreCase(bastion.getWorldName())) return false;
        return bastion.isCoreBlock(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    public boolean isCoreFurnitureEntity(GuildBastion bastion, Entity entity) {
        if (bastion == null || entity == null || entity instanceof Player || entity instanceof TextDisplay) {
            return false;
        }
        if (entity.getScoreboardTags().contains(CORE_ENTITY_TAG)) {
            Location coreLoc = bastion.getCoreLocation();
            return coreLoc != null && coreLoc.getWorld().equals(entity.getWorld())
                    && coreLoc.distanceSquared(entity.getLocation()) <= 4.0;
        }
        String iaId = resolveCustomFurnitureId(entity);
        if (!CORE_ITEMSADDER_ID.equalsIgnoreCase(iaId)) return false;
        Location coreLoc = bastion.getCoreCenterLocation();
        return coreLoc != null && coreLoc.getWorld().equals(entity.getWorld())
                && coreLoc.distanceSquared(entity.getLocation()) <= 1.6;
    }

    public Entity findCoreFurnitureEntity(GuildBastion bastion) {
        if (bastion == null) return null;
        World w = Bukkit.getWorld(bastion.getWorldName());
        if (w == null || !w.isChunkLoaded(bastion.getCoreX() >> 4, bastion.getCoreZ() >> 4)) return null;
        Location coreLoc = bastion.getCoreLocation();
        if (coreLoc == null) return null;

        Location center = coreLoc.clone().add(0, 0.5, 0);
        for (Entity ent : w.getNearbyEntities(center, 1.05, 1.6, 1.05)) {
            if (!ent.isValid() || ent.isDead()) continue;
            if (isCoreFurnitureEntity(bastion, ent)) {
                return ent;
            }
        }
        return null;
    }

    /**
     * Resolves the 1-block horizontal port offset occupied by the scifi_generator's built-in
     * front cable stub (model extends -Z under head rotation [0,180,0], opposite entity yaw).
     */
    public int[] getCoreStubOffset(GuildBastion bastion) {
        if (bastion == null) return new int[]{0, 0};
        Entity coreEnt = findCoreFurnitureEntity(bastion);
        if (coreEnt == null) return new int[]{0, 0};

        double yawDeg = coreEnt.getLocation().getYaw();
        if (coreEnt instanceof ArmorStand as) {
            yawDeg += Math.toDegrees(as.getHeadPose().getY());
        } else if (coreEnt instanceof Display disp) {
            org.joml.Quaternionf q = new org.joml.Quaternionf(disp.getTransformation().getLeftRotation());
            if (Math.abs(q.x) < 0.05f && Math.abs(q.z) < 0.05f) {
                yawDeg -= Math.toDegrees(2.0 * Math.atan2(q.y, q.w));
            }
        }
        int dirIdx = Math.floorMod(Math.round(yawDeg / 90.0), 4);
        return switch (dirIdx) {
            case 0 -> new int[]{0, -1};
            case 1 -> new int[]{1, 0};
            case 2 -> new int[]{0, 1};
            default -> new int[]{-1, 0};
        };
    }

    public CableNetworkService.NetworkStats recalculateGrid(GuildBastion bastion) {
        return cableService.recalculate(bastion, getCoreStubOffset(bastion));
    }

    public void renderGuidedParticlesWithStub(GuildBastion bastion, Player viewer) {
        cableService.renderGuidedParticles(bastion, viewer, getCoreStubOffset(bastion));
    }

    public int renderPlacementFeedbackWithStub(GuildBastion bastion, Player viewer, BastionNode placed) {
        return cableService.renderPlacementFeedback(bastion, viewer, placed, getCoreStubOffset(bastion));
    }

    public void pulseVisualsWithStub(GuildBastion bastion, Player viewer) {
        cableService.pulseVisuals(bastion, viewer, getCoreStubOffset(bastion));
    }

    public boolean hasCoreFurnitureAt(GuildBastion bastion) {
        if (bastion == null) return true;
        World w = Bukkit.getWorld(bastion.getWorldName());
        if (w == null || !w.isChunkLoaded(bastion.getCoreX() >> 4, bastion.getCoreZ() >> 4)) return true;
        Location coreLoc = bastion.getCoreLocation();
        if (coreLoc == null) return true;

        if (Bukkit.getPluginManager().getPlugin("ItemsAdder") == null) {
            return coreLoc.getBlock().getType() == Material.RESPAWN_ANCHOR;
        }

        resolveCustomFurnitureReflection();
        if (cfByBlockMethod != null) {
            try {
                if (cfByBlockMethod.invoke(null, coreLoc.getBlock()) != null) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        Entity coreEnt = findCoreFurnitureEntity(bastion);
        if (coreEnt != null) {
            applyCoreEntityProtection(coreEnt);
            return true;
        }
        return false;
    }

    private void applyCoreEntityProtection(Entity ent) {
        if (ent == null || !ent.isValid()) return;
        ent.setInvulnerable(true);
        if (!ent.getScoreboardTags().contains(CORE_ENTITY_TAG)) {
            ent.addScoreboardTag(CORE_ENTITY_TAG);
        }
        if (ent.getPersistentDataContainer().get(CORE_ENTITY_TAG_KEY, PersistentDataType.INTEGER) == null) {
            ent.getPersistentDataContainer().set(CORE_ENTITY_TAG_KEY, PersistentDataType.INTEGER, 1);
        }
    }

    public boolean ensureCorePresent(GuildBastion bastion) {
        if (bastion == null || !Bukkit.isPrimaryThread()) return false;
        World w = Bukkit.getWorld(bastion.getWorldName());
        if (w == null || !w.isChunkLoaded(bastion.getCoreX() >> 4, bastion.getCoreZ() >> 4)) return false;
        if (hasCoreFurnitureAt(bastion)) return false;

        long now = System.currentTimeMillis();
        Long last = lastCoreRepairAt.get(bastion.getId());
        if (last != null && now - last < 5000L) return false;
        lastCoreRepairAt.put(bastion.getId(), now);

        Location coreLoc = bastion.getCoreLocation();
        if (coreLoc == null) return false;
        spawnFurnitureOrBlock(coreLoc, CORE_ITEMSADDER_ID, Material.RESPAWN_ANCHOR);
        plugin.getLogger().info("[Bastions] Auto-restored missing Core visual for " + bastion.getGuildName()
                + " at " + bastion.getCoreX() + ", " + bastion.getCoreY() + ", " + bastion.getCoreZ());
        return true;
    }

    public boolean repairBastionCore(Player player) {
        if (player == null) return false;
        GuildBastion b = getBastionAt(player.getLocation());
        if (b == null) b = getBastionForPlayer(player);
        if (b == null) {
            DCMessage.sendError(player, "Stand inside your Bastion or join a Guild with a Bastion first.");
            return false;
        }
        if (!b.isTestBastion() && !GuildsHook.isPlayerInBastionGuild(player, b.getGuildId())
                && !player.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(player, "Only Guild members can resync this Core.");
            return false;
        }
        lastCoreRepairAt.remove(b.getId());
        boolean restored = ensureCorePresent(b);
        syncLoadedHardwareNodes(b, true);
        var net = recalculateGrid(b);
        saveBastion(b, false);
        hologramService.refreshBastion(b, siegeOpen);
        renderGuidedParticlesWithStub(b, player);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.35f);
        DCMessage.sendGeneral(player, (restored ? "Restored Core model & resynced Grid: &#FFFFFF" : "Resynced Core Grid: &#FFFFFF")
                + net.poweredExtractors() + "/" + net.maxExtractors() + " Extractors &8| &#FFFFFF"
                + net.poweredTurrets() + "/" + net.maxTurrets() + " Turrets Online.");
        return true;
    }

    public boolean relocateCore(Player player) {
        if (player == null) return false;
        GuildBastion b = getBastionForPlayer(player);
        if (b == null) {
            DCMessage.sendError(player, "Your Guild does not control a Frontier Bastion.");
            return false;
        }
        if (GuildsHook.getPlayerRoleLevel(player) > 1 && !player.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(player, "Only Guild Leaders/Officers can relocate the Core.");
            return false;
        }
        if (siegeOpen || b.isRebuilding()) {
            DCMessage.sendError(player, "Cannot relocate the Core during an active Siege or Rebuild Shield!");
            return false;
        }
        Location target = player.getLocation();
        if (!b.contains(target)) {
            DCMessage.sendError(player, "Stand inside your Guild Bastion bounds to relocate the Core.");
            return false;
        }
        if (!target.getBlock().getRelative(org.bukkit.block.BlockFace.DOWN).getType().isSolid()) {
            DCMessage.sendError(player, "Stand on solid ground to anchor the Guild Core!");
            return false;
        }
        String err = validateCorePlacement(target.getBlock());
        if (err != null) {
            DCMessage.sendError(player, err);
            return false;
        }
        Block dest = target.getBlock();
        if (b.getNodeAt(dest.getX(), dest.getY(), dest.getZ()) != null) {
            DCMessage.sendError(player, "Clear existing hardware on that spot before moving the Core there.");
            return false;
        }

        Location oldLoc = b.getCoreLocation();
        if (oldLoc != null) {
            removeFurnitureAndBlock(oldLoc);
        }
        b.setCoreCoords(dest.getX(), dest.getY(), dest.getZ());
        lastCoreRepairAt.put(b.getId(), System.currentTimeMillis());
        spawnFurnitureOrBlock(dest.getLocation(), CORE_ITEMSADDER_ID, Material.RESPAWN_ANCHOR);
        recalculateGrid(b);
        saveSnapshotAsyncSafe(b);
        saveBastion(b, false);
        hologramService.refreshBastion(b, siegeOpen);
        renderGuidedParticlesWithStub(b, player);
        player.playSound(dest.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.3f);
        DCMessage.sendGeneral(player, "Relocated Guild Core to &#FFFFFF" + dest.getX() + ", " + dest.getY() + ", " + dest.getZ() + "&#0CBF93!");
        return true;
    }

    public boolean purchaseHardware(Player player, BastionHardwareType type) {
        if (player == null || type == null) return false;
        GuildsHook.GuildSummary summary = GuildsHook.getGuildSummary(player);
        int guildLvl = summary != null ? summary.tier() : 0;
        if (guildLvl < type.getMinGuildLevel()) {
            DCMessage.sendError(player, "Requires Guild &#FFFFFFLv." + type.getMinGuildLevel()
                    + "&#FCA5A5 to unlock " + type.getShortName() + " in the Armory! (Current: Guild Lv." + guildLvl + ")");
            return false;
        }
        GuildBastion b = getBastionForPlayer(player);
        if (!type.isOffensiveSiegeGear() && (b == null || b.getCoreLevel() < type.getMinCoreLevel())) {
            int curCore = b != null ? b.getCoreLevel() : 0;
            DCMessage.sendError(player, (b == null ? "Anchor a Frontier Bastion Core" : "Requires Core &#FFFFFFLv." + type.getMinCoreLevel())
                    + "&#FCA5A5 to unlock " + type.getShortName() + (b == null ? " first!" : " (Current: Core Lv." + curCore + ")."));
            return false;
        }
        var forge = plugin.getForgeManager();
        if (forge != null && type.getCoinCost() > 0) {
            if (!forge.hasCoinBalance(player, type.getCoinCost())) {
                DCMessage.sendError(player, "Insufficient coins! Need &#FFFFFF$" + formatMoney(type.getCoinCost()) + "&#FCA5A5.");
                return false;
            }
            if (!forge.withdrawCoins(player, type.getCoinCost())) {
                DCMessage.sendError(player, "Purchase declined.");
                return false;
            }
        }

        ItemStack stack = buildHardwareItem(type, type.getBundleAmount());
        giveOrDropStack(player, stack);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.35f);
        DCMessage.sendGeneral(player, "Purchased &#FFFFFF" + type.getBundleAmount() + "x " + type.getShortName()
                + "&#0CBF93 for &#FFFFFF$" + formatMoney(type.getCoinCost()) + "&#0CBF93!");
        return true;
    }

    public ItemStack buildHardwareItem(BastionHardwareType type, int amount) {
        int safeAmt = Math.max(1, amount);
        var itemMod = plugin.getItemModule();
        if (itemMod != null && itemMod.getItemRegistry() != null) {
            ItemStack dceStack = itemMod.getItemRegistry().createItemStack(type.getDceItemId(), safeAmt);
            if (dceStack != null) {
                return dceStack;
            }
        }
        ItemStack stack = resolveItemsAdderStack(type.getItemsAdderId(), safeAmt);
        if (stack == null || stack.getType().isAir()) {
            stack = new ItemStack(type.getFallbackMaterial(), safeAmt);
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent(type.getHexColor() + "&l" + type.getShortName()));
            meta.lore(ColorUtil.toItemLore(type.getLoreLines()));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            if (type.isTurret() || type.isOffensiveSiegeGear()) {
                meta.setEnchantmentGlintOverride(true);
            }
            meta.getPersistentDataContainer().set(BASTION_HARDWARE_KEY, PersistentDataType.STRING, type.getId());
            if (type == BastionHardwareType.AEGIS_SHIELD) {
                meta.setMaxStackSize(1);
                meta.getPersistentDataContainer().set(AEGIS_SHIELD_DURA_KEY, PersistentDataType.INTEGER,
                        BastionHardwareType.AEGIS_SHIELD_MAX_DURABILITY);
            }
            GemShopGuiFrame.markNoTooltipRewrite(meta);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public BastionHardwareType readHardwareType(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        if (stack.hasItemMeta()) {
            ItemMeta meta = stack.getItemMeta();
            String id = meta.getPersistentDataContainer().get(BASTION_HARDWARE_KEY, PersistentDataType.STRING);
            BastionHardwareType direct = BastionHardwareType.parse(id);
            if (direct != null) return direct;
        }
        var itemMod = plugin.getItemModule();
        if (itemMod != null && itemMod.getItemRegistry() != null && itemMod.getItemRegistry().isDCEItem(stack)) {
            BastionHardwareType byDce = BastionHardwareType.fromDceItemId(itemMod.getItemRegistry().getItemId(stack));
            if (byDce != null) return byDce;
        }
        String iaId = resolveItemsAdderStackId(stack);
        return BastionHardwareType.fromItemsAdderId(iaId);
    }

    public static void giveOrDropStack(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.getType().isAir()) return;
        Map<Integer, ItemStack> left = player.getInventory().addItem(stack);
        for (ItemStack extra : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), extra);
        }
    }

    private void tickHeldCableGuides() {
        if (bastionsById.isEmpty()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            BastionHardwareType held = readHardwareType(p.getInventory().getItemInMainHand());
            if (held == null) held = readHardwareType(p.getInventory().getItemInOffHand());
            if (held == null || (!held.isCable() && !held.isExtractor() && !held.isTurret())) continue;

            GuildBastion b = getBastionAt(p.getLocation());
            if (b == null) continue;
            if (!b.isTestBastion() && !GuildsHook.isPlayerInBastionGuild(p, b.getGuildId())
                    && !p.hasPermission("dcessentials.admin")) {
                continue;
            }
            renderGuidedParticlesWithStub(b, p);
        }
    }

    public void markRecentlyRemoved(World world, int x, int y, int z) {
        if (world == null) return;
        recentlyRemovedPos.put(world.getName() + ":" + x + ":" + y + ":" + z, System.currentTimeMillis() + 3500L);
    }

    private boolean isRecentlyRemoved(String worldName, int x, int y, int z) {
        String key = worldName + ":" + x + ":" + y + ":" + z;
        Long until = recentlyRemovedPos.get(key);
        if (until == null) return false;
        if (System.currentTimeMillis() > until) {
            recentlyRemovedPos.remove(key);
            return false;
        }
        return true;
    }

    public void syncAllLoadedBastions(boolean force) {
        for (GuildBastion b : bastionsById.values()) {
            syncLoadedHardwareNodes(b, force);
        }
    }

    public boolean syncLoadedHardwareNodes(GuildBastion bastion, boolean force) {
        return syncLoadedHardwareNodes(bastion, force, false);
    }

    /**
     * Scans loaded hardware furniture entities inside a Bastion so any placed cables/machines
     * stay registered in memory & DB and clears lingering barrier blocks under cables.
     * Missing-entity pruning is performed ONLY when {@code pruneMissing} is explicitly true
     * (via {@code /siege cleanup}) so flat floor models cannot be mistakenly wiped on background ticks.
     */
    public boolean syncLoadedHardwareNodes(GuildBastion bastion, boolean force, boolean pruneMissing) {
        if (bastion == null || !Bukkit.isPrimaryThread()) return false;
        long now = System.currentTimeMillis();
        if (!force) {
            Long last = lastSyncByBastion.get(bastion.getId());
            if (last != null && now - last < 2500L) return false;
        }
        lastSyncByBastion.put(bastion.getId(), now);

        World w = Bukkit.getWorld(bastion.getWorldName());
        if (w == null || !w.isChunkLoaded(bastion.getCoreX() >> 4, bastion.getCoreZ() >> 4)) return false;

        ensureCorePresent(bastion);
        boolean changed = false;

        int[] stubOffset = getCoreStubOffset(bastion);
        String stubKey = stubOffset[0] + "," + stubOffset[1];
        String prevStubKey = lastStubByBastion.put(bastion.getId(), stubKey);
        boolean stubChanged = (prevStubKey == null || !prevStubKey.equals(stubKey));

        // 1. Prune 0-HP nodes (and ghost nodes when pruneMissing is explicitly requested)
        List<BastionNode> toRemove = new ArrayList<>();
        for (BastionNode existing : bastion.getNodes()) {
            int cx = existing.getX() >> 4, cz = existing.getZ() >> 4;
            if (!areNeighborhoodChunksLoaded(w, cx, cz)) continue;

            if (existing.getType().isCable()) {
                Block blk = w.getBlockAt(existing.getX(), existing.getY(), existing.getZ());
                if (blk.getType() == Material.BARRIER) {
                    blk.setType(Material.AIR, false);
                }
            }

            if (Math.round(existing.getHp()) <= 0) {
                toRemove.add(existing);
                continue;
            }

            if (!pruneMissing) {
                continue;
            }

            Location nLoc = existing.toLocation();
            if (!hasNodeFurnitureAt(nLoc, existing.getType())) {
                if (force) {
                    toRemove.add(existing);
                } else {
                    Long firstMiss = missingNodeFirstSeen.putIfAbsent(existing.getNodeId(), now);
                    if (firstMiss != null && now - firstMiss >= 3000L) {
                        toRemove.add(existing);
                    }
                }
            } else {
                missingNodeFirstSeen.remove(existing.getNodeId());
            }
        }
        for (BastionNode dead : toRemove) {
            bastion.removeNodeAt(dead.getX(), dead.getY(), dead.getZ());
            missingNodeFirstSeen.remove(dead.getNodeId());
            hologramService.removeNodeHologram(dead);
            changed = true;
        }

        // 2. Adopt any physical placed furniture missing from memory/DB
        resolveCustomFurnitureReflection();
        if (cfByEntityMethod != null && cfGetIdMethod != null) {
            double midX = (bastion.getMinX() + bastion.getMaxX()) * 0.5 + 0.5;
            double midZ = (bastion.getMinZ() + bastion.getMaxZ()) * 0.5 + 0.5;
            double halfX = Math.max(4.0, (bastion.getMaxX() - bastion.getMinX()) * 0.5 + 1.5);
            double halfZ = Math.max(4.0, (bastion.getMaxZ() - bastion.getMinZ()) * 0.5 + 1.5);
            Location center = new Location(w, midX, bastion.getCoreY() + 2.0, midZ);

            for (Entity ent : w.getNearbyEntities(center, halfX, 16.0, halfZ)) {
                if (!ent.isValid() || ent.isDead()) continue;
                if (ent instanceof Player || ent instanceof TextDisplay) continue;
                if (ent.getScoreboardTags().contains("dce_removed_hw")
                        || ent.getScoreboardTags().contains(CoreDefenseService.SENTINEL_TAG)) {
                    continue;
                }
                try {
                    Object cf = cfByEntityMethod.invoke(null, ent);
                    if (cf == null) continue;
                    Object rawId = cfGetIdMethod.invoke(cf);
                    if (rawId == null) continue;
                    String iaId = String.valueOf(rawId);
                    if (CORE_ITEMSADDER_ID.equalsIgnoreCase(iaId)) continue;

                    BastionHardwareType hw = BastionHardwareType.fromItemsAdderId(iaId);
                    if (hw == null || hw.isOffensiveSiegeGear()) continue;

                    Location eLoc = ent.getLocation();
                    if (!bastion.contains(eLoc)) continue;
                    int nx = eLoc.getBlockX(), ny = eLoc.getBlockY(), nz = eLoc.getBlockZ();
                    if (isRecentlyRemoved(w.getName(), nx, ny, nz)) continue;
                    if (getDeployableAt(w.getName(), nx, ny, nz) != null) continue;

                    if (hw.isCable()) {
                        Block blk = w.getBlockAt(nx, ny, nz);
                        if (blk.getType() == Material.BARRIER) {
                            blk.setType(Material.AIR, false);
                        }
                    }

                    BastionNode existingAtCol = bastion.getNodeAt(nx, ny, nz);
                    if (existingAtCol == null) existingAtCol = bastion.getNodeAt(nx, ny + 1, nz);
                    if (existingAtCol == null) existingAtCol = bastion.getNodeAt(nx, ny + 2, nz);
                    if (existingAtCol != null) {
                        if (Math.abs(existingAtCol.getYaw()) < 0.01f && Math.abs(eLoc.getYaw()) > 0.01f) {
                            existingAtCol.setYaw(snapCardinalYawStatic(eLoc.getYaw()));
                        }
                    } else {
                        int placeY = (ent instanceof ArmorStand && hw.isCable() && w.getBlockAt(nx, ny + 1, nz).getType().isAir())
                                ? ny + 1 : ny;
                        BastionNode node = new BastionNode(
                                UUID.randomUUID(), bastion.getId(), hw, w.getName(),
                                nx, placeY, nz, hw.getNodeHp(), hw.getNodeHp(), false, 0.0, 0, 0,
                                snapCardinalYawStatic(eLoc.getYaw())
                        );
                        bastion.putNode(node);
                        changed = true;
                    }
                } catch (Throwable ignored) {}
            }
        }

        if (changed) {
            recalculateGrid(bastion);
            saveBastion(bastion, false);
            hologramService.refreshBastion(bastion, siegeOpen);
        } else if (stubChanged) {
            recalculateGrid(bastion);
            hologramService.refreshBastion(bastion, siegeOpen);
        }
        return changed;
    }

    private boolean areNeighborhoodChunksLoaded(World w, int chunkX, int chunkZ) {
        return w.isChunkLoaded(chunkX, chunkZ)
                && w.isChunkLoaded(chunkX + 1, chunkZ)
                && w.isChunkLoaded(chunkX - 1, chunkZ)
                && w.isChunkLoaded(chunkX, chunkZ + 1)
                && w.isChunkLoaded(chunkX, chunkZ - 1);
    }

    public record CleanupReport(int ghostNodes, int orphanHolograms, int orphanBarriers, int strayEntities) {}

    public CleanupReport cleanupBastionGhosts(Player actor, int radius) {
        int ghostNodes = 0;
        for (GuildBastion b : bastionsById.values()) {
            int before = b.getNodes().size();
            syncLoadedHardwareNodes(b, true, true);
            int after = b.getNodes().size();
            if (before > after) {
                ghostNodes += (before - after);
            }
            recalculateGrid(b);
            saveBastion(b, false);
        }

        // Remove expired or physically missing raid deployables
        Iterator<RaidDeployable> depIt = raidDeployables.values().iterator();
        while (depIt.hasNext()) {
            RaidDeployable dep = depIt.next();
            Location dLoc = dep.toLocation();
            if (dLoc != null && dLoc.getChunk().isLoaded() && !hasNodeFurnitureAt(dLoc, dep.getType())) {
                depIt.remove();
                hologramService.removeDeployableHologram(dep);
                ghostNodes++;
            }
        }

        int orphanBarriers = 0;
        int strayEntities = 0;
        resolveCustomFurnitureReflection();

        List<Location> anchors = new ArrayList<>();
        if (actor != null) {
            anchors.add(actor.getLocation());
        } else {
            for (GuildBastion b : bastionsById.values()) {
                Location cl = b.getCoreLocation();
                if (cl != null && cl.getChunk().isLoaded()) anchors.add(cl);
            }
        }

        int safeRadius = Math.max(8, Math.min(128, radius));
        for (Location center : anchors) {
            World w = center.getWorld();
            if (w == null) continue;

            for (Entity ent : w.getNearbyEntities(center, safeRadius, 24.0, safeRadius)) {
                if (ent instanceof Player) continue;
                if (ent.getScoreboardTags().contains("dce_removed_hw")
                        || (!siegeOpen && ent.getScoreboardTags().contains(CoreDefenseService.SENTINEL_TAG))) {
                    ent.remove();
                    strayEntities++;
                    continue;
                }
                if (ent instanceof ArmorStand || ent instanceof ItemFrame) {
                    String iaId = resolveCustomFurnitureId(ent);
                    BastionHardwareType hw = BastionHardwareType.fromItemsAdderId(iaId);
                    if (hw != null && hw.isCable() && ent.getLocation().getBlock().getType() == Material.BARRIER) {
                        ent.getLocation().getBlock().setType(Material.AIR, false);
                        orphanBarriers++;
                    }
                }
            }

            int cx = center.getBlockX(), cy = center.getBlockY(), cz = center.getBlockZ();
            int yMin = Math.max(w.getMinHeight(), cy - 12);
            int yMax = Math.min(w.getMaxHeight() - 1, cy + 16);
            int r = Math.min(safeRadius, 64);
            for (int x = cx - r; x <= cx + r; x++) {
                for (int z = cz - r; z <= cz + r; z++) {
                    if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
                    for (int y = yMin; y <= yMax; y++) {
                        Block b = w.getBlockAt(x, y, z);
                        if (b.getType() != Material.BARRIER) continue;
                        if (hasAnyFurnitureNear(b.getLocation())) continue;
                        b.setType(Material.AIR, false);
                        orphanBarriers++;
                    }
                }
            }
        }

        hologramService.refreshAll(bastionsById.values(), raidDeployables.values(), siegeOpen);
        int orphanHolograms = hologramService.purgeOrphanedHolograms();
        return new CleanupReport(ghostNodes, orphanHolograms, orphanBarriers, strayEntities);
    }

    private boolean hasAnyFurnitureNear(Location blockLoc) {
        if (blockLoc == null || blockLoc.getWorld() == null) return false;
        if (cfByBlockMethod != null) {
            try {
                if (cfByBlockMethod.invoke(null, blockLoc.getBlock()) != null) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        Location center = blockLoc.getBlock().getLocation().add(0.5, 0.5, 0.5);
        for (Entity ent : blockLoc.getWorld().getNearbyEntities(center, 0.9, 1.35, 0.9)) {
            if (ent instanceof Player || ent instanceof TextDisplay) continue;
            if (ent.getScoreboardTags().contains("dce_removed_hw")) continue;
            if (resolveCustomFurnitureId(ent) != null) return true;
        }
        return false;
    }

    public int collectExtractors(Player player) {
        GuildBastion b = getBastionForPlayer(player);
        if (b == null) {
            DCMessage.sendError(player, "Your Guild does not control a Frontier Bastion.");
            return 0;
        }
        if (siegeOpen) {
            DCMessage.sendError(player, "Extractors lock during active Siege Windows — defend your yield!");
            return 0;
        }
        double totalCoins = 0.0;
        int totalMicro = 0;
        int totalEmbers = 0;
        for (BastionNode n : b.getNodes()) {
            if (!n.getType().isExtractor()) continue;
            totalCoins += n.getStoredCoins();
            totalMicro += n.getStoredMicro();
            totalEmbers += n.getStoredEmbers();
            n.setStoredCoins(0.0);
            n.setStoredMicro(0);
            n.setStoredEmbers(0);
        }

        if (totalCoins < 1.0 && totalMicro == 0 && totalEmbers == 0) {
            DCMessage.sendInfo(player, "Mini Extractors have no buffered yield yet.");
            return 0;
        }

        grantExtractorLoot(player, totalCoins, totalMicro, totalEmbers);
        grantGuildXp(player, 25L);

        saveBastion(b, false);
        hologramService.refreshBastion(b, siegeOpen);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
        DCMessage.sendGeneral(player, "Collected &#FACC15$" + formatMoney(totalCoins)
                + "&#0CBF93, &#38BDF8" + totalMicro + " 🗲&#0CBF93 & &#F59E0B" + totalEmbers + " Embers&#0CBF93!");
        return 1;
    }

    // -------------------------------------------------------------------------
    // Combat, Node Damage, Core Conquest & Spoils Settlement
    // -------------------------------------------------------------------------

    public boolean isAdminTestRaider(Player actor) {
        return actor != null
                && actor.hasPermission("dcessentials.admin")
                && adminTestRaiders.contains(actor.getUniqueId());
    }

    public boolean isAdminTestRaider(UUID uuid) {
        return uuid != null && adminTestRaiders.contains(uuid);
    }

    public void setAdminTestRaider(Player admin, boolean active) {
        if (admin == null) return;
        if (active) adminTestRaiders.add(admin.getUniqueId());
        else adminTestRaiders.remove(admin.getUniqueId());
    }

    public boolean toggleAdminTestRaider(Player admin) {
        if (admin == null) return false;
        UUID id = admin.getUniqueId();
        if (adminTestRaiders.contains(id)) {
            adminTestRaiders.remove(id);
            return false;
        }
        adminTestRaiders.add(id);
        return true;
    }

    public boolean isHostileToBastion(Player actor, GuildBastion bastion) {
        if (bastion == null || actor == null) return false;
        return bastion.isTestBastion()
                || isAdminTestRaider(actor)
                || !GuildsHook.isPlayerInBastionGuild(actor, bastion.getGuildId());
    }

    public boolean canRaidBastion(Player actor, GuildBastion bastion) {
        if (bastion == null || actor == null) return false;
        boolean adminBypass = isAdminTestRaider(actor);
        if (!siegeOpen || bastion.getCoreHp() <= 0) return false;
        if (bastion.isRebuilding() && !adminBypass) return false;
        return isHostileToBastion(actor, bastion);
    }

    public void damageCore(GuildBastion bastion, Player attacker, double damage) {
        damageCore(bastion, attacker, damage, null);
    }

    public void damageCore(GuildBastion bastion, Player attacker, double damage, String tagSuffix) {
        if (bastion == null || damage <= 0) return;
        boolean adminBypass = attacker != null && isAdminTestRaider(attacker);
        if (!siegeOpen || bastion.getCoreHp() <= 0) return;
        if (bastion.isRebuilding() && !adminBypass) return;
        if (attacker != null && !isHostileToBastion(attacker, bastion)) {
            return;
        }

        double nextHp = Math.max(0.0, bastion.getCoreHp() - damage);
        bastion.setCoreHp(nextHp);
        if (attacker != null) {
            bastion.recordRaidDamage(attacker.getUniqueId(), damage);
            String extra = (tagSuffix != null && !tagSuffix.isBlank()) ? (" " + tagSuffix) : "";
            attacker.sendActionBar(ColorUtil.toComponent("&#EF4444⚔ Core HP: &#FFFFFF"
                    + Math.round(nextHp) + " &7/ " + Math.round(bastion.getMaxCoreHp())
                    + " &8(-" + Math.round(damage) + extra + "&8)"));
        }

        Location cLoc = bastion.getCoreCenterLocation();
        if (cLoc != null && cLoc.getWorld() != null) {
            cLoc.getWorld().spawnParticle(Particle.CRIT, cLoc, 10, 0.35, 0.35, 0.35, 0.15);
            cLoc.getWorld().playSound(cLoc, Sound.BLOCK_ANVIL_LAND, 0.65f, 1.45f);
        }

        if (nextHp <= 0.0) {
            settleConquest(bastion, attacker);
        } else {
            hologramService.refreshBastion(bastion, siegeOpen);
        }
    }

    public boolean damageNode(GuildBastion bastion, BastionNode node, Player attacker, double damage) {
        return damageNode(bastion, node, attacker, damage, null);
    }

    public boolean damageNode(GuildBastion bastion, BastionNode node, Player attacker, double damage, String tagSuffix) {
        if (bastion == null || node == null || damage <= 0) return false;
        double nextHp = node.getHp() - damage;
        node.setHp(nextHp);
        Location nLoc = node.toCenterLocation();
        if (Math.round(nextHp) > 0) {
            if (attacker != null) {
                String extra = (tagSuffix != null && !tagSuffix.isBlank()) ? (" " + tagSuffix) : "";
                attacker.sendActionBar(ColorUtil.toComponent("&#FBBF24⚡ " + node.getType().getShortName()
                        + " HP: &#FFFFFF" + Math.round(nextHp) + "&7/" + Math.round(node.getMaxHp())
                        + " &8(-" + Math.round(damage) + extra + "&8)"));
            }
            if (nLoc != null && nLoc.getWorld() != null) {
                nLoc.getWorld().playSound(nLoc, Sound.BLOCK_COPPER_HIT, 0.8f, 1.1f);
            }
            return false;
        }

        // Destroyed!
        if (nLoc != null && nLoc.getWorld() != null) {
            markRecentlyRemoved(nLoc.getWorld(), node.getX(), node.getY(), node.getZ());
        }
        bastion.removeNodeAt(node.getX(), node.getY(), node.getZ());
        hologramService.removeNodeHologram(node);
        if (nLoc != null) {
            removeFurnitureAndBlock(nLoc);
            if (nLoc.getWorld() != null) {
                nLoc.getWorld().playSound(nLoc, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 1.3f);
                nLoc.getWorld().spawnParticle(Particle.CLOUD, nLoc, 12, 0.3, 0.3, 0.3, 0.05);
            }
        }

        // If Extractor destroyed during siege, spill 50% of its buffer
        if (node.getType().isExtractor() && attacker != null) {
            double coinsLoot = node.getStoredCoins() * 0.5;
            int microLoot = Math.max(0, node.getStoredMicro() / 2);
            int emberLoot = Math.max(0, node.getStoredEmbers() / 2);
            node.setStoredCoins(node.getStoredCoins() - coinsLoot);
            node.setStoredMicro(node.getStoredMicro() - microLoot);
            node.setStoredEmbers(node.getStoredEmbers() - emberLoot);
            grantExtractorLoot(attacker, coinsLoot, microLoot, emberLoot);
        }

        var net = recalculateGrid(bastion);
        saveBastion(bastion, false);
        hologramService.refreshBastion(bastion, siegeOpen);

        if (node.getType().isCable() && attacker != null) {
            DCMessage.sendGeneral(attacker, "Severed power cable! Hostile Grid: &#FFFFFF"
                    + net.poweredTurrets() + "/" + net.maxTurrets() + " Turrets Online.");
        }
        return true;
    }

    private void settleConquest(GuildBastion bastion, Player finisher) {
        long now = System.currentTimeMillis();
        defenseService.resetBastionCombat(bastion.getId());
        cleanupRaidDeployablesForBastion(bastion.getId(), true);

        // 1. Loot 50% of all remaining Extractor buffers across the Bastion
        double lootCoins = 0.0;
        int lootMicro = 0;
        int lootEmbers = 0;
        for (BastionNode n : bastion.getNodes()) {
            if (!n.getType().isExtractor()) continue;
            double dc = n.getStoredCoins() * 0.5;
            int dm = n.getStoredMicro() / 2;
            int de = n.getStoredEmbers() / 2;
            n.setStoredCoins(n.getStoredCoins() - dc);
            n.setStoredMicro(n.getStoredMicro() - dm);
            n.setStoredEmbers(n.getStoredEmbers() - de);
            lootCoins += dc;
            lootMicro += dm;
            lootEmbers += de;
        }

        // 2. Determine participating Raiders
        List<Player> raiders = new ArrayList<>();
        for (UUID u : bastion.getRaidDamageByPlayer().keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) raiders.add(p);
        }
        if (finisher != null && !raiders.contains(finisher)) {
            raiders.add(finisher);
        }

        boolean cooldownReady = now >= bastion.getConquerCooldownUntil();
        CoreLevelSpec spec = bastion.getCoreSpec();
        double spoilsCoins = cooldownReady ? spec.getWarSpoilsCoins() : 0.0;
        int spoilsXp = cooldownReady ? spec.getWarSpoilsXp() : 0;

        if (bastion.isTestBastion()) {
            spoilsCoins = Math.max(15000.0, spoilsCoins * 0.5);
            spoilsXp = Math.max(25, spoilsXp / 2);
        }

        int splitCount = Math.max(1, raiders.size());
        double coinEach = (spoilsCoins + lootCoins) / splitCount;
        int microEach = lootMicro / splitCount;
        int emberEach = Math.max(0, lootEmbers / splitCount);

        String winnerLabel = finisher != null ? finisher.getName() : "Raiders";
        String winGuildId = finisher != null ? GuildsHook.getPlayerGuildId(finisher) : null;
        if (winGuildId != null) {
            var gs = GuildsHook.getGuildSummary(finisher);
            if (gs != null) winnerLabel = gs.name();
        }

        for (Player r : raiders) {
            grantExtractorLoot(r, coinEach, microEach, emberEach);
            if (spoilsXp > 0 && plugin.getDcXpService() != null) {
                plugin.getDcXpService().grantRawDcXp(r, spoilsXp, "Bastion Conquest: " + bastion.getGuildName());
            }
        }

        if (winGuildId != null) {
            addGuildXp(winGuildId, 250L);
            GuildBastion winBastion = getBastionForGuild(winGuildId);
            if (winBastion != null) {
                winBastion.setDominionUntil(now + (dominionBuffSeconds * 1000L));
                saveBastion(winBastion, false);
            }
        }

        Location cLoc = bastion.getCoreCenterLocation();
        if (cLoc != null && cLoc.getWorld() != null) {
            cLoc.getWorld().playSound(cLoc, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.9f);
            cLoc.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, cLoc, 2);
        }

        String extractorPart = (lootCoins > 0 || lootMicro > 0 || lootEmbers > 0)
                ? " &#94A3B8(&f$" + formatMoney(lootCoins) + " &#38BDF8" + lootMicro + " 🗲 &#F59E0B" + lootEmbers + " Embers &#94A3B8from Extractors)"
                : "";
        for (Player p : Bukkit.getOnlinePlayers()) {
            DCMessage.sendBroadcast(p, "&#FFFFFF" + winnerLabel + "&#F3E8FF conquered &#FBBF24"
                    + bastion.getGuildName() + "&#F3E8FF's Lv." + bastion.getCoreLevel()
                    + " Core! Spoils: &#FACC15$" + formatMoney(spoilsCoins + lootCoins) + extractorPart);
        }

        if (bastion.isTestBastion()) {
            // Re-arm test Bastion behind a quick 30s rebuild timer and restore snapshot so admin sees FAWE rebuild in action
            bastion.setRebuildUntil(now + 30_000L);
            bastion.setCoreHp(bastion.getMaxCoreHp());
            restoreSnapshotAndRepair(bastion);
        } else {
            bastion.setRebuildUntil(now + (rebuildShieldSeconds * 1000L));
            bastion.setConquerCooldownUntil(now + (conquerCooldownSeconds * 1000L));
            bastion.setCoreHp(bastion.getMaxCoreHp());
            restoreSnapshotAndRepair(bastion);
        }
        bastion.getRaidDamageByPlayer().clear();
        bastion.getBlockDamageMap().clear();
        saveBastion(bastion, false);
        hologramService.refreshBastion(bastion, siegeOpen);

        if (finisher != null && isAdminTestRaider(finisher)) {
            DCMessage.sendInfo(finisher, "Base auto-restored & Rebuild Shield armed ("
                    + formatDuration(bastion.isTestBastion() ? 30L : rebuildShieldSeconds)
                    + "). Self-Raid Test Mode bypasses the shield, or run &#FFFFFF/siege clearrebuild&#BAE6FD.");
        }
    }

    private void grantExtractorLoot(Player receiver, double coins, int micro, int embers) {
        if (receiver == null) return;
        if (coins > 0 && plugin.getForgeManager() != null) {
            plugin.getForgeManager().depositCoins(receiver, coins);
        }
        if (micro > 0 && plugin.getTeleportationManager() != null) {
            var tm = plugin.getTeleportationManager();
            var kp = tm.getProfile(receiver);
            if (kp != null) {
                int sum = kp.getMicro() + micro;
                int carry = sum / 1000;
                kp.setMicro(sum % 1000);
                if (carry > 0) {
                    kp.addCharges(carry, tm.getEnergyService().getEffectiveMaxEnergy(receiver, kp));
                }
                tm.getPersistence().saveNow(kp);
            }
        }
        if (embers > 0 && plugin.getItemModule() != null && plugin.getItemModule().getItemRegistry() != null) {
            ItemStack item = plugin.getItemModule().getItemRegistry().createItemStack("chrono_ember", embers);
            if (item != null) {
                receiver.getInventory().addItem(item).values().forEach(d -> receiver.getWorld().dropItemNaturally(receiver.getLocation(), d));
            }
        }
    }

    // -------------------------------------------------------------------------
    // Admin Solo Test Bastion Spawner (/siege testspawn [1-5])
    // -------------------------------------------------------------------------

    public GuildBastion spawnTestBastion(Player admin, int level) {
        if (admin == null) return null;
        int clampedLevel = Math.max(1, Math.min(5, level));

        Location origin = admin.getLocation().clone();
        World w = origin.getWorld();
        if (w == null) return null;

        org.bukkit.util.Vector dir = origin.getDirection().setY(0);
        if (dir.lengthSquared() < 0.01) dir = new org.bukkit.util.Vector(0, 0, 1);
        dir.normalize().multiply(18.0);
        Location center = origin.clone().add(dir);
        int cx = center.getBlockX();
        int cy = Math.max(coreMinY + 1, Math.min(coreMaxY - 10, origin.getBlockY()));
        int cz = center.getBlockZ();

        int half = 12; // 25x25 footprint
        String id = "test_" + admin.getName().toLowerCase(Locale.ROOT) + "_" + (System.currentTimeMillis() % 10000);
        String guildId = "__test_" + id;

        GuildBastion test = new GuildBastion(
                id, guildId, "Test Bastion Lv." + clampedLevel, -1L, w.getName(),
                cx - half, cx + half, cz - half, cz + half,
                cx, cy + 1, cz, clampedLevel, CoreLevelSpec.of(clampedLevel).getMaxHp(),
                0L, 0L, 0L, true, System.currentTimeMillis()
        );

        // Build clean compact test fortress (flat floor, perimeter walls + gate, open sky courtyard)
        for (int x = cx - 9; x <= cx + 9; x++) {
            for (int z = cz - 9; z <= cz + 9; z++) {
                w.getBlockAt(x, cy, z).setType(Material.POLISHED_DEEPSLATE, false);
                for (int clearY = cy + 1; clearY <= cy + 6; clearY++) {
                    w.getBlockAt(x, clearY, z).setType(Material.AIR, false);
                }
                boolean edge = (x == cx - 9 || x == cx + 9 || z == cz - 9 || z == cz + 9);
                if (edge) {
                    boolean frontDoor = (z == cz - 9 && Math.abs(x - cx) <= 1) || (z == cz + 9 && Math.abs(x - cx) <= 1);
                    for (int wy = cy + 1; wy <= cy + 4; wy++) {
                        if (frontDoor && wy <= cy + 3) continue;
                        w.getBlockAt(x, wy, z).setType((wy == cy + 1) ? Material.OBSIDIAN : Material.DEEPSLATE_BRICKS, false);
                    }
                }
            }
        }

        // Core at center + cable network + 2 Mini Extractors + 2 Turrets
        spawnFurnitureOrBlock(new Location(w, cx, cy + 1, cz), CORE_ITEMSADDER_ID, Material.RESPAWN_ANCHOR);

        for (int dx = 1; dx <= 4; dx++) {
            placeTestNode(test, BastionHardwareType.CABLE_STRAIGHT, w, cx + dx, cy + 1, cz);
            placeTestNode(test, BastionHardwareType.CABLE_STRAIGHT, w, cx - dx, cy + 1, cz);
        }
        placeTestNode(test, BastionHardwareType.CABLE_CORNER, w, cx, cy + 1, cz + 1);
        placeTestNode(test, BastionHardwareType.CABLE_CORNER, w, cx, cy + 1, cz + 2);
        placeTestNode(test, BastionHardwareType.CABLE_NODE, w, cx, cy + 1, cz + 3);

        BastionNode ex1 = placeTestNode(test, BastionHardwareType.MINI_EXTRACTOR, w, cx + 5, cy + 1, cz);
        ex1.setStoredCoins(12500.0);
        ex1.setStoredMicro(6);
        ex1.setStoredEmbers(2);
        BastionNode ex2 = placeTestNode(test, BastionHardwareType.MINI_EXTRACTOR, w, cx - 5, cy + 1, cz);
        ex2.setStoredCoins(12500.0);
        ex2.setStoredMicro(6);

        placeTestNode(test, BastionHardwareType.TURRET_LASER, w, cx + 4, cy + 1, cz + 1);
        placeTestNode(test, clampedLevel >= 2 ? BastionHardwareType.TURRET_CRYO : BastionHardwareType.TURRET_LASER,
                w, cx - 4, cy + 1, cz + 1);
        if (clampedLevel >= 3) {
            placeTestNode(test, BastionHardwareType.TURRET_MORTAR, w, cx, cy + 1, cz + 4);
        }
        placeTestNode(test, BastionHardwareType.BASTION_GATE, w, cx, cy + 1, cz - 9);

        bastionsById.put(test.getId(), test);
        recalculateGrid(test);
        saveSnapshotAsyncSafe(test);
        saveBastion(test, false);
        hologramService.refreshBastion(test, siegeOpen);

        if (plugin.getWaypointManager() != null) {
            plugin.getWaypointManager().setWaypoint(admin, test.getCoreLocation(), true);
        }
        return test;
    }

    private BastionNode placeTestNode(GuildBastion bastion, BastionHardwareType type, World w, int x, int y, int z) {
        spawnFurnitureOrBlock(new Location(w, x, y, z), type.getItemsAdderId(), type.getFallbackMaterial());
        BastionNode node = new BastionNode(
                UUID.randomUUID(), bastion.getId(), type, w.getName(),
                x, y, z, type.getNodeHp(), type.getNodeHp(), true, 0.0, 0, 0
        );
        bastion.putNode(node);
        return node;
    }

    public int clearTestBastions() {
        List<String> ids = new ArrayList<>();
        for (GuildBastion b : bastionsById.values()) {
            if (b.isTestBastion()) ids.add(b.getId());
        }
        for (String id : ids) {
            GuildBastion b = bastionsById.remove(id);
            if (b == null) continue;
            defenseService.resetBastionCombat(id);
            cleanupRaidDeployablesForBastion(id, false);
            hologramService.removeBastionHolograms(b);
            Location cLoc = b.getCoreLocation();
            if (cLoc != null) removeFurnitureAndBlock(cLoc);
            for (BastionNode n : b.getNodes()) {
                Location nLoc = n.toLocation();
                if (nLoc != null) removeFurnitureAndBlock(nLoc);
            }
            World w = Bukkit.getWorld(b.getWorldName());
            if (w != null) {
                for (int x = b.getMinX(); x <= b.getMaxX(); x++) {
                    for (int z = b.getMinZ(); z <= b.getMaxZ(); z++) {
                        for (int y = b.getCoreY() - 1; y <= b.getCoreY() + 6; y++) {
                            if (y >= w.getMinHeight() && y < w.getMaxHeight()) {
                                Block blk = w.getBlockAt(x, y, z);
                                if (blk.getType() != Material.AIR) {
                                    blk.setType(Material.AIR, false);
                                }
                            }
                        }
                    }
                }
            }
            deleteSnapshotFile(id);
            if (plugin.getDatabaseManager() != null) {
                plugin.getDatabaseManager().deleteBastion(id, false);
            }
        }
        return ids.size();
    }

    // -------------------------------------------------------------------------
    // FAWE Container-Safe Snapshots & Restore
    // -------------------------------------------------------------------------

    private void loadGuildProgression() {
        guildXpByGuildId.clear();
        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null) {
            guildXpByGuildId.putAll(db.loadAllGuildProgressionSync());
        }

        boolean importedLegacy = false;
        File[] legacyCandidates = {
                new File(plugin.getDataFolder(), "guild_progression.yml"),
                new File(new File(plugin.getDataFolder(), dc.dcessentials.core.util.PluginPaths.DIR_GUILDS), "guild_progression.yml")
        };
        for (File legacyFile : legacyCandidates) {
            if (!legacyFile.exists()) continue;
            YamlConfiguration yml = YamlConfiguration.loadConfiguration(legacyFile);
            var sec = yml.getConfigurationSection("guilds");
            if (sec != null) {
                for (String key : sec.getKeys(false)) {
                    long ymlXp = Math.max(0L, sec.getLong(key + ".xp", 0L));
                    guildXpByGuildId.merge(key, ymlXp, Math::max);
                    importedLegacy = true;
                }
            }
            dc.dcessentials.core.util.PluginPaths.archiveOrDeleteLegacyFile(legacyFile, "guild progression YAML");
        }
        if (importedLegacy && db != null) {
            db.saveGuildProgressionBatch(guildXpByGuildId, true);
        }
    }

    private void saveGuildProgression() {
        saveGuildProgression(false);
    }

    private void saveGuildProgression(boolean sync) {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null) {
            db.saveGuildProgressionBatch(guildXpByGuildId, sync);
        }
    }

    public long getGuildXp(String guildId) {
        if (guildId == null || guildId.isBlank()) return 0L;
        return guildXpByGuildId.getOrDefault(guildId, 0L);
    }

    public void addGuildXp(String guildId, long amount) {
        if (guildId == null || guildId.isBlank() || amount <= 0L) return;
        guildXpByGuildId.merge(guildId, amount, Long::sum);
        saveGuildProgression();
    }

    public void grantGuildXp(Player player, long amount) {
        if (player == null || amount <= 0L) return;
        String guildId = GuildsHook.getPlayerGuildId(player);
        if (guildId != null && !guildId.isBlank()) {
            addGuildXp(guildId, amount);
        }
    }

    public boolean contributeGuildXp(Player player, boolean tesseractCube) {
        if (player == null) return false;
        GuildsHook.GuildSummary summary = GuildsHook.getGuildSummary(player);
        if (summary == null) {
            DCMessage.sendError(player, "Join or create a Guild first via /guild!");
            return false;
        }
        if (tesseractCube) {
            ItemStack[] contents = player.getInventory().getContents();
            for (int i = 0; i < contents.length; i++) {
                ItemStack it = contents[i];
                if (it == null || it.getType().isAir()) continue;
                var itemMod = plugin.getItemModule();
                String id = (itemMod != null && itemMod.getItemRegistry() != null) ? itemMod.getItemRegistry().getItemId(it) : null;
                if ("tesseract_energy_cube".equalsIgnoreCase(id)) {
                    if (it.getAmount() > 1) it.setAmount(it.getAmount() - 1);
                    else player.getInventory().setItem(i, null);
                    addGuildXp(summary.id(), 150L);
                    player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.3f);
                    DCMessage.sendGeneral(player, "Contributed &#38BDF81x Tesseract Cube&#0CBF93 for &#FFFFFF+150 Guild XP&#0CBF93!");
                    return true;
                }
            }
            DCMessage.sendError(player, "Hold or carry at least 1x Tesseract Energy Cube to donate (+150 Guild XP).");
            return false;
        }
        var forge = plugin.getForgeManager();
        double cost = 25000.0;
        if (forge != null && !forge.hasCoinBalance(player, cost)) {
            DCMessage.sendError(player, "Need &#FFFFFF$" + formatMoney(cost) + "&#FCA5A5 to fund +250 Guild XP.");
            return false;
        }
        if (forge != null && !forge.withdrawCoins(player, cost)) {
            DCMessage.sendError(player, "Transaction failed.");
            return false;
        }
        addGuildXp(summary.id(), 250L);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f);
        DCMessage.sendGeneral(player, "Donated &#FACC15$" + formatMoney(cost) + "&#0CBF93 to gain &#FFFFFF+250 Guild XP&#0CBF93!");
        return true;
    }

    public void syncLiveGuildTiersAndProgression() {
        int synced = GuildsHook.syncLiveGuildTiers();
        boolean changed = false;
        for (Map.Entry<String, Integer> entry : GuildsHook.getAllGuildTiersById().entrySet()) {
            String gid = entry.getKey();
            int tier = entry.getValue();
            if (gid != null && !gid.isBlank() && tier > 1 && !guildXpByGuildId.containsKey(gid)) {
                guildXpByGuildId.put(gid, GuildLevelSpec.of(tier).getRequiredGuildXp());
                changed = true;
            }
        }
        if (changed) {
            saveGuildProgression();
        }
        if (synced > 0) {
            plugin.getLogger().info("[Bastions] Synchronized 15-level Syndicate tiers & Bank Caps across " + synced + " live Guild(s).");
        }
    }

    public boolean upgradeGuildLevel(Player player) {
        if (player == null) return false;
        GuildsHook.syncLiveGuildTiers();
        GuildsHook.GuildSummary summary = GuildsHook.getGuildSummary(player);
        if (summary == null) {
            DCMessage.sendError(player, "Join or create a Guild first via /guild!");
            return false;
        }
        if (GuildsHook.getPlayerRoleLevel(player) > 1 && !player.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(player, "Only Guild Leaders/Officers can level up the Guild.");
            return false;
        }
        if (summary.tier() >= GuildLevelSpec.MAX_LEVEL) {
            DCMessage.sendWarning(player, "Your Guild is already at Maximum Level (Lv." + GuildLevelSpec.MAX_LEVEL + " Sovereign)!");
            return false;
        }

        GuildLevelSpec next = GuildLevelSpec.of(summary.tier() + 1);
        long curXp = getGuildXp(summary.id());
        if (curXp < next.getRequiredGuildXp()) {
            long need = next.getRequiredGuildXp() - curXp;
            DCMessage.sendError(player, "Need &#FFFFFF" + need + " more Guild XP &#FCA5A5for Lv." + next.getLevel()
                    + " (" + curXp + "/" + next.getRequiredGuildXp() + "). Harvest Extractors or Tribute XP!");
            return false;
        }

        GuildBastion bastion = getBastionForGuild(summary.id());
        int curCore = bastion != null ? bastion.getCoreLevel() : 0;
        if (next.getRequiredCoreLevel() > 1 && curCore < next.getRequiredCoreLevel()) {
            DCMessage.sendError(player, "Requires Bastion Core &#FFFFFFLv." + next.getRequiredCoreLevel()
                    + "&#FCA5A5 before leveling Guild to Lv." + next.getLevel() + " (Current Core: Lv." + curCore + ").");
            return false;
        }

        double cost = next.getBankCost();
        double bankAvail = Math.max(0.0, summary.balance());
        double bankTake = Math.min(bankAvail, cost);
        double walletTake = Math.max(0.0, cost - bankTake);
        var forge = plugin.getForgeManager();

        if (walletTake > 0.001) {
            if (forge == null || !forge.hasCoinBalance(player, walletTake)) {
                double walletBal = forge != null ? forge.getCoinBalance(player) : 0.0;
                double combinedShort = Math.max(0.0, cost - (bankAvail + walletBal));
                DCMessage.sendError(player, "Need &#FFFFFF$" + formatMoney(cost) + " &#FCA5A5(Bank: &#FFFFFF$"
                        + formatMoney(bankAvail) + " &#FCA5A5| Wallet needs &#FFFFFF$" + formatMoney(combinedShort) + " &#FCA5A5more).");
                return false;
            }
            if (!forge.withdrawCoins(player, walletTake)) {
                DCMessage.sendError(player, "Wallet economy transaction failed.");
                return false;
            }
        }

        if (bankTake > 0.001 && !GuildsHook.withdrawGuildBank(player, summary.name(), bankTake)) {
            if (walletTake > 0.001 && forge != null) {
                forge.depositCoins(player, walletTake);
            }
            DCMessage.sendError(player, "Failed deducting $" + formatMoney(bankTake) + " from Guild Bank.");
            return false;
        }

        if (!GuildsHook.setGuildTier(player, summary.name(), next.getLevel())) {
            if (bankTake > 0.001) {
                GuildsHook.depositGuildBank(player, summary.name(), bankTake);
            }
            if (walletTake > 0.001 && forge != null) {
                forge.depositCoins(player, walletTake);
            }
            DCMessage.sendError(player, "Could not advance Guild Tier — check Guilds plugin status (all funds refunded).");
            return false;
        }

        if (plugin.getDcXpService() != null) {
            plugin.getDcXpService().syncPlayerWatermarks(player, false);
        }
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.25f);
        String fundingNote = walletTake > 0.001
                ? " &8(Paid $" + formatMoney(bankTake) + " Bank + $" + formatMoney(walletTake) + " Wallet)"
                : "";
        DCMessage.sendGeneral(player, "Guild leveled up to &#FACC15Lv." + next.getLevel() + " (" + next.getTitle()
                + ")&#0CBF93! Bank Cap: &#FFFFFF$" + formatMoney(next.getMaxBankBalance())
                + "&#0CBF93 | Vaults: &#FFFFFF" + next.getVaults() + "&#0CBF93 | Unlocked: &#38BDF8" + next.getUnlockSummary() + fundingNote);
        return true;
    }

    public boolean adminResetGuildProgress(String guildId, String guildName) {
        if ((guildId == null || guildId.isBlank()) && (guildName == null || guildName.isBlank())) return false;
        String target = (guildId != null && !guildId.isBlank()) ? guildId : guildName;
        boolean tierReset = GuildsHook.setGuildTierByTarget(target, null, 1);
        if (guildId != null && !guildId.isBlank()) {
            guildXpByGuildId.put(guildId, 0L);
            saveGuildProgression();
        }
        GuildBastion b = (guildId != null && !guildId.isBlank()) ? getBastionForGuild(guildId) : null;
        if (b != null) {
            b.setCoreLevel(1);
            b.setRebuildUntil(0L);
            b.setConquerCooldownUntil(0L);
            b.setDominionUntil(0L);
            ensureCorePresent(b);
            recalculateGrid(b);
            saveBastion(b, true);
            hologramService.refreshBastion(b, siegeOpen);
        }
        return tierReset || b != null;
    }

    public boolean adminSetGuildLevel(String guildId, String guildName, int level) {
        int clamped = Math.max(1, Math.min(GuildLevelSpec.MAX_LEVEL, level));
        String target = (guildId != null && !guildId.isBlank()) ? guildId : guildName;
        boolean ok = GuildsHook.setGuildTierByTarget(target, null, clamped);
        if (guildId != null && !guildId.isBlank()) {
            guildXpByGuildId.put(guildId, GuildLevelSpec.of(clamped).getRequiredGuildXp());
            saveGuildProgression();
        }
        return ok;
    }

    private File getSnapshotsDir() {
        return dc.dcessentials.core.util.PluginPaths.resolveSubDirectory(
                plugin.getDataFolder(),
                dc.dcessentials.core.util.PluginPaths.DIR_GUILDS,
                "snapshots",
                "bastion_snapshots");
    }

    private File getSnapshotFile(String bastionId) {
        return new File(getSnapshotsDir(), bastionId + ".schem");
    }

    private File getNodesSnapshotFile(String bastionId) {
        return new File(getSnapshotsDir(), bastionId + ".nodes.yml");
    }

    private void deleteSnapshotFile(String bastionId) {
        File f = getSnapshotFile(bastionId);
        if (f.exists()) f.delete();
        File nf = getNodesSnapshotFile(bastionId);
        if (nf.exists()) nf.delete();
    }

    private record SavedPose(float yaw, boolean hasHead, double headY, boolean hasDisp, double dispY, String frameRot) {}

    private SavedPose captureEntityPose(Entity ent, float fallbackYaw) {
        if (ent == null || !ent.isValid()) {
            return new SavedPose(snapCardinalYawStatic(fallbackYaw), false, 0.0, false, 0.0, null);
        }
        float yaw = ent.getLocation().getYaw();
        boolean hasHead = false;
        double headY = 0.0;
        boolean hasDisp = false;
        double dispY = 0.0;
        String frameRot = null;
        if (ent instanceof ArmorStand as) {
            hasHead = true;
            headY = as.getHeadPose().getY();
        } else if (ent instanceof Display disp) {
            org.joml.Quaternionf q = new org.joml.Quaternionf(disp.getTransformation().getLeftRotation());
            hasDisp = true;
            dispY = 2.0 * Math.atan2(q.y, q.w);
        } else if (ent instanceof ItemFrame frame) {
            frameRot = frame.getRotation().name();
        }
        return new SavedPose(yaw, hasHead, headY, hasDisp, dispY, frameRot);
    }

    private void applyEntityOrientation(Entity ent, SavedPose pose) {
        if (ent == null || !ent.isValid() || pose == null) return;
        float snappedYaw = snapCardinalYawStatic(pose.yaw());
        Location targetLoc = ent.getLocation().clone();
        if (Math.abs(targetLoc.getYaw() - snappedYaw) > 0.01f || Math.abs(targetLoc.getPitch()) > 0.01f) {
            targetLoc.setYaw(snappedYaw);
            targetLoc.setPitch(0.0f);
            ent.teleport(targetLoc);
            ent.setRotation(snappedYaw, 0.0f);
        }
        if (ent instanceof ArmorStand as && pose.hasHead()) {
            EulerAngle cur = as.getHeadPose();
            as.setHeadPose(cur.setY(pose.headY()));
        } else if (ent instanceof Display disp && pose.hasDisp()) {
            Transformation tx = disp.getTransformation();
            org.joml.Quaternionf cleanRot = new org.joml.Quaternionf().rotateY((float) pose.dispY());
            disp.setTransformation(new Transformation(
                    tx.getTranslation(),
                    cleanRot,
                    tx.getScale(),
                    tx.getRightRotation()
            ));
        } else if (ent instanceof ItemFrame frame && pose.frameRot() != null) {
            try {
                frame.setRotation(org.bukkit.Rotation.valueOf(pose.frameRot()));
            } catch (IllegalArgumentException ignored) {}
        }
    }

    private void savePreRaidNodesSnapshot(GuildBastion bastion) {
        if (bastion == null) return;
        File nf = getNodesSnapshotFile(bastion.getId());
        YamlConfiguration yml = new YamlConfiguration();

        Entity coreEnt = findCoreFurnitureEntity(bastion);
        SavedPose corePose = captureEntityPose(coreEnt, 0.0f);
        yml.set("core.yaw", (double) corePose.yaw());
        yml.set("core.has_head", corePose.hasHead());
        yml.set("core.head_y", corePose.headY());
        yml.set("core.has_disp", corePose.hasDisp());
        yml.set("core.disp_y", corePose.dispY());
        if (corePose.frameRot() != null) yml.set("core.frame_rot", corePose.frameRot());

        List<Map<String, Object>> list = new ArrayList<>();
        for (BastionNode n : bastion.getNodes()) {
            Entity ent = findNodeFurnitureEntity(n.toLocation(), n.getType());
            SavedPose pose = captureEntityPose(ent, n.getYaw());
            n.setYaw(snapCardinalYawStatic(pose.yaw()));

            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", n.getType().getId());
            m.put("world", n.getWorldName());
            m.put("x", n.getX());
            m.put("y", n.getY());
            m.put("z", n.getZ());
            m.put("max_hp", n.getMaxHp());
            m.put("yaw", (double) pose.yaw());
            m.put("has_head", pose.hasHead());
            m.put("head_y", pose.headY());
            m.put("has_disp", pose.hasDisp());
            m.put("disp_y", pose.dispY());
            if (pose.frameRot() != null) m.put("frame_rot", pose.frameRot());
            list.add(m);
        }
        yml.set("nodes", list);
        try {
            yml.save(nf);
        } catch (Throwable t) {
            plugin.getLogger().warning("[Bastions] Failed saving nodes snapshot for " + bastion.getId() + ": " + t.getMessage());
        }
    }

    private boolean hasPreRaidNodeLosses(GuildBastion bastion) {
        if (bastion == null) return false;
        File nf = getNodesSnapshotFile(bastion.getId());
        if (!nf.exists()) return false;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(nf);
        List<Map<?, ?>> list = yml.getMapList("nodes");
        for (Map<?, ?> m : list) {
            int x = m.get("x") instanceof Number nx ? nx.intValue() : Integer.MIN_VALUE;
            int y = m.get("y") instanceof Number ny ? ny.intValue() : Integer.MIN_VALUE;
            int z = m.get("z") instanceof Number nz ? nz.intValue() : Integer.MIN_VALUE;
            if (x != Integer.MIN_VALUE && bastion.getNodeAt(x, y, z) == null) {
                return true;
            }
        }
        return false;
    }

    private Map<String, SavedPose> restorePreRaidNodesSnapshot(GuildBastion bastion) {
        Map<String, SavedPose> poseMap = new HashMap<>();
        if (bastion == null) return poseMap;
        for (BastionNode surviving : bastion.getNodes()) {
            surviving.setHp(surviving.getMaxHp());
        }
        File nf = getNodesSnapshotFile(bastion.getId());
        if (!nf.exists()) return poseMap;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(nf);
        if (yml.contains("core.yaw")) {
            float cyaw = (float) yml.getDouble("core.yaw", 0.0);
            boolean ch = yml.getBoolean("core.has_head", false);
            double chy = yml.getDouble("core.head_y", 0.0);
            boolean cd = yml.getBoolean("core.has_disp", false);
            double cdy = yml.getDouble("core.disp_y", 0.0);
            String cfr = yml.getString("core.frame_rot");
            poseMap.put("__core__", new SavedPose(cyaw, ch, chy, cd, cdy, cfr));
        }

        List<Map<?, ?>> list = yml.getMapList("nodes");
        for (Map<?, ?> m : list) {
            String typeId = String.valueOf(m.get("type"));
            BastionHardwareType hw = BastionHardwareType.parse(typeId);
            if (hw == null || hw.isOffensiveSiegeGear()) continue;
            String worldName = m.get("world") != null ? String.valueOf(m.get("world")) : bastion.getWorldName();
            int x = m.get("x") instanceof Number nx ? nx.intValue() : 0;
            int y = m.get("y") instanceof Number ny ? ny.intValue() : bastion.getCoreY();
            int z = m.get("z") instanceof Number nz ? nz.intValue() : 0;
            double maxHp = m.get("max_hp") instanceof Number nh ? nh.doubleValue() : hw.getNodeHp();
            float yaw = m.get("yaw") instanceof Number yw ? yw.floatValue() : 0.0f;
            boolean hasHead = m.get("has_head") instanceof Boolean bh && bh;
            double headY = m.get("head_y") instanceof Number hy ? hy.doubleValue() : 0.0;
            boolean hasDisp = m.get("has_disp") instanceof Boolean bd && bd;
            double dispY = m.get("disp_y") instanceof Number dy ? dy.doubleValue() : 0.0;
            String frameRot = m.get("frame_rot") != null ? String.valueOf(m.get("frame_rot")) : null;
            poseMap.put(BastionNode.posKey(x, y, z), new SavedPose(yaw, hasHead, headY, hasDisp, dispY, frameRot));

            if (bastion.isCoreBlock(x, y, z)) continue;

            BastionNode existing = bastion.getNodeAt(x, y, z);
            if (existing == null) {
                BastionNode restored = new BastionNode(
                        UUID.randomUUID(), bastion.getId(), hw, worldName,
                        x, y, z, maxHp, maxHp, false, 0.0, 0, 0, snapCardinalYawStatic(yaw)
                );
                bastion.putNode(restored);
            } else {
                existing.setYaw(snapCardinalYawStatic(yaw));
            }
        }
        return poseMap;
    }

    public boolean saveBastionSnapshotNow(CommandSender actor, GuildBastion bastion) {
        if (bastion == null) return false;
        saveSnapshotAsyncSafe(bastion);
        File f = getSnapshotFile(bastion.getId());
        return f.exists();
    }

    public boolean restoreBastionSnapshotNow(CommandSender actor, GuildBastion bastion) {
        if (bastion == null) return false;
        bastion.setCoreHp(bastion.getMaxCoreHp());
        bastion.getBlockDamageMap().clear();
        restoreSnapshotAndRepair(bastion);
        hologramService.refreshBastion(bastion, siegeOpen);
        return true;
    }

    public boolean clearRebuildShield(GuildBastion bastion) {
        if (bastion == null) return false;
        bastion.setRebuildUntil(0L);
        bastion.setConquerCooldownUntil(0L);
        bastion.setCoreHp(bastion.getMaxCoreHp());
        bastion.getBlockDamageMap().clear();
        saveBastion(bastion, false);
        hologramService.refreshBastion(bastion, siegeOpen);
        return true;
    }

    public void saveSnapshotAsyncSafe(GuildBastion bastion) {
        if (bastion == null) return;
        savePreRaidNodesSnapshot(bastion);
        if (Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit") == null) return;
        World w = Bukkit.getWorld(bastion.getWorldName());
        if (w == null) return;

        int yMin = Math.max(w.getMinHeight() + 1, bastion.getCoreY() - 10);
        int yMax = Math.min(w.getMaxHeight() - 1, bastion.getCoreY() + 28);
        File file = getSnapshotFile(bastion.getId());

        try {
            var weWorld = BukkitAdapter.adapt(w);
            BlockVector3 min = BlockVector3.at(bastion.getMinX(), yMin, bastion.getMinZ());
            BlockVector3 max = BlockVector3.at(bastion.getMaxX(), yMax, bastion.getMaxZ());
            CuboidRegion region = new CuboidRegion(weWorld, min, max);
            BlockArrayClipboard clipboard = new BlockArrayClipboard(region);
            clipboard.setOrigin(min);

            try (EditSession session = WorldEdit.getInstance().newEditSessionBuilder().world(weWorld).fastMode(true).build()) {
                ForwardExtentCopy copy = new ForwardExtentCopy(session, region, clipboard, min);
                copy.setCopyingEntities(false);
                copy.setSourceMask(com.sk89q.worldedit.function.mask.Masks.negate(
                        new com.sk89q.worldedit.function.mask.BlockTypeMask(
                                session,
                                com.sk89q.worldedit.world.block.BlockTypes.CHEST,
                                com.sk89q.worldedit.world.block.BlockTypes.TRAPPED_CHEST,
                                com.sk89q.worldedit.world.block.BlockTypes.BARREL,
                                com.sk89q.worldedit.world.block.BlockTypes.HOPPER,
                                com.sk89q.worldedit.world.block.BlockTypes.FURNACE,
                                com.sk89q.worldedit.world.block.BlockTypes.BLAST_FURNACE,
                                com.sk89q.worldedit.world.block.BlockTypes.SMOKER,
                                com.sk89q.worldedit.world.block.BlockTypes.DISPENSER,
                                com.sk89q.worldedit.world.block.BlockTypes.DROPPER,
                                com.sk89q.worldedit.world.block.BlockTypes.BEDROCK
                        )
                ));
                Operations.complete(copy);
            }

            try (ClipboardWriter writer = BuiltInClipboardFormat.FAST_V3.getWriter(new FileOutputStream(file))) {
                writer.write(clipboard);
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[Bastions] Snapshot skipped for " + bastion.getId() + ": " + t.getMessage());
        }
    }

    public void restoreSnapshotAndRepair(GuildBastion bastion) {
        if (bastion == null) return;
        File file = getSnapshotFile(bastion.getId());
        World w = Bukkit.getWorld(bastion.getWorldName());
        if (w == null) return;

        int yMin = Math.max(w.getMinHeight() + 1, bastion.getCoreY() - 10);
        BlockVector3 pasteOrigin = BlockVector3.at(bastion.getMinX(), yMin, bastion.getMinZ());

        if (file.exists() && Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit") != null) {
            try {
                Clipboard clipboard;
                try (ClipboardReader reader = BuiltInClipboardFormat.FAST_V3.getReader(new FileInputStream(file))) {
                    clipboard = reader.read();
                }
                var weWorld = BukkitAdapter.adapt(w);
                try (EditSession editSession = WorldEdit.getInstance().newEditSessionBuilder().world(weWorld).fastMode(true).build()) {
                    Extent containerSafeExtent = new AbstractDelegateExtent(editSession) {
                        @Override
                        public <T extends BlockStateHolder<T>> boolean setBlock(BlockVector3 pos, T block) throws WorldEditException {
                            String newId = block.getBlockType().id();
                            Material liveMat = w.getBlockAt(pos.x(), pos.y(), pos.z()).getType();
                            String oldId = liveMat.name().toLowerCase(Locale.ROOT);
                            if (isUnsafeBlockType(newId) || isUnsafeBlockType(oldId)) {
                                return true;
                            }
                            return super.setBlock(pos, block);
                        }
                    };
                    Operation op = new ClipboardHolder(clipboard)
                            .createPaste(containerSafeExtent)
                            .to(pasteOrigin)
                            .ignoreAirBlocks(false)
                            .build();
                    Operations.complete(op);
                }
            } catch (Throwable t) {
                plugin.getLogger().warning("[Bastions] FAWE restore error for " + bastion.getId() + ": " + t.getMessage());
            }
        } else {
            plugin.getLogger().info("[Bastions] No schematic snapshot for " + bastion.getId() + "; restoring Core & pre-raid hardware nodes.");
        }

        Map<String, SavedPose> poseMap = restorePreRaidNodesSnapshot(bastion);

        // Respawn Core & all pre-raid hardware nodes cleanly with preserved pre-raid facing
        SavedPose corePose = poseMap.get("__core__");
        Location coreLoc = bastion.getCoreLocation();
        if (coreLoc != null) {
            Entity coreEnt = findCoreFurnitureEntity(bastion);
            if (coreEnt == null) {
                lastCoreRepairAt.put(bastion.getId(), System.currentTimeMillis());
                coreEnt = spawnFurnitureEntity(coreLoc, CORE_ITEMSADDER_ID, Material.RESPAWN_ANCHOR,
                        corePose != null ? corePose.yaw() : 0.0f, true);
            }
            if (coreEnt != null && corePose != null) {
                applyEntityOrientation(coreEnt, corePose);
            }
        }

        List<BastionNode> orientSyncList = new ArrayList<>();
        for (BastionNode n : bastion.getNodes()) {
            Location nLoc = n.toLocation();
            if (nLoc == null || !nLoc.getChunk().isLoaded()) continue;
            SavedPose pose = poseMap.getOrDefault(n.getPosKey(),
                    new SavedPose(n.getYaw(), false, 0.0, false, 0.0, null));
            Entity ent = findNodeFurnitureEntity(nLoc, n.getType());
            if (ent == null && !hasNodeFurnitureAt(nLoc, n.getType())) {
                ent = spawnFurnitureEntity(nLoc, n.getType().getItemsAdderId(), n.getType().getFallbackMaterial(), pose.yaw(), true);
            }
            if (ent != null) {
                applyEntityOrientation(ent, pose);
                orientSyncList.add(n);
            }
            if (n.getType().isCable() && nLoc.getBlock().getType() == Material.BARRIER) {
                nLoc.getBlock().setType(Material.AIR, false);
            }
        }
        if (!orientSyncList.isEmpty() && plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                for (BastionNode n : orientSyncList) {
                    Location nLoc = n.toLocation();
                    if (nLoc == null || !nLoc.getChunk().isLoaded()) continue;
                    Entity ent = findNodeFurnitureEntity(nLoc, n.getType());
                    SavedPose pose = poseMap.getOrDefault(n.getPosKey(),
                            new SavedPose(n.getYaw(), false, 0.0, false, 0.0, null));
                    if (ent != null) {
                        applyEntityOrientation(ent, pose);
                    }
                    if (n.getType().isCable() && nLoc.getBlock().getType() == Material.BARRIER) {
                        nLoc.getBlock().setType(Material.AIR, false);
                    }
                }
            }, 2L);
        }
        recalculateGrid(bastion);
        saveBastion(bastion, false);
    }

    public Entity findNodeFurnitureEntity(Location loc, BastionHardwareType type) {
        if (loc == null || loc.getWorld() == null || type == null) return null;
        String expectedId = type.getItemsAdderId();
        if (expectedId == null || expectedId.isBlank() || Bukkit.getPluginManager().getPlugin("ItemsAdder") == null) {
            return null;
        }
        resolveCustomFurnitureReflection();
        Location center = loc.getBlock().getLocation().add(0.5, 0.0, 0.5);
        double bxCenter = loc.getBlockX() + 0.5;
        double bzCenter = loc.getBlockZ() + 0.5;
        for (Entity ent : loc.getWorld().getNearbyEntities(center, 0.68, 2.2, 0.68)) {
            if (!ent.isValid() || ent.isDead()) continue;
            if (ent instanceof Player || ent instanceof TextDisplay) continue;
            if (ent.getScoreboardTags().contains("dce_removed_hw")) continue;
            Location el = ent.getLocation();
            if (Math.abs(el.getX() - bxCenter) > 0.65 || Math.abs(el.getZ() - bzCenter) > 0.65) continue;
            if (expectedId.equalsIgnoreCase(resolveCustomFurnitureId(ent))) {
                return ent;
            }
        }
        return null;
    }

    public boolean hasNodeFurnitureAt(Location loc, BastionHardwareType type) {
        if (loc == null || loc.getWorld() == null || type == null) return true;
        if (Bukkit.getPluginManager().getPlugin("ItemsAdder") == null) {
            return loc.getBlock().getType() == type.getFallbackMaterial();
        }
        String expectedId = type.getItemsAdderId();
        if (expectedId == null || expectedId.isBlank()) {
            return loc.getBlock().getType() == type.getFallbackMaterial();
        }
        resolveCustomFurnitureReflection();
        if (cfByBlockMethod != null) {
            try {
                if (cfByBlockMethod.invoke(null, loc.getBlock()) != null) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return findNodeFurnitureEntity(loc, type) != null;
    }

    private boolean isUnsafeBlockType(String id) {
        if (id == null) return true;
        String lower = id.toLowerCase(Locale.ROOT);
        return lower.contains("chest") || lower.contains("barrel") || lower.contains("shulker")
                || lower.contains("hopper") || lower.contains("furnace") || lower.contains("smoker")
                || lower.contains("dispenser") || lower.contains("dropper") || lower.contains("bedrock");
    }

    // -------------------------------------------------------------------------
    // ItemsAdder Reflection Helpers
    // -------------------------------------------------------------------------

    private ItemStack resolveItemsAdderStack(String iaId, int amount) {
        return resolveItemsAdderStackStatic(iaId, amount);
    }

    public static ItemStack resolveItemsAdderStackStatic(String iaId, int amount) {
        if (iaId == null || iaId.isBlank() || Bukkit.getPluginManager().getPlugin("ItemsAdder") == null) return null;
        try {
            Class<?> cls = Class.forName("dev.lone.itemsadder.api.CustomStack");
            Object instance = cls.getMethod("getInstance", String.class).invoke(null, iaId);
            if (instance != null) {
                ItemStack stack = (ItemStack) cls.getMethod("getItemStack").invoke(instance);
                if (stack != null) {
                    ItemStack copy = stack.clone();
                    copy.setAmount(amount);
                    return copy;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private String resolveItemsAdderStackId(ItemStack stack) {
        if (stack == null || Bukkit.getPluginManager().getPlugin("ItemsAdder") == null) return null;
        try {
            Class<?> cls = Class.forName("dev.lone.itemsadder.api.CustomStack");
            Object instance = cls.getMethod("byItemStack", ItemStack.class).invoke(null, stack);
            if (instance != null) {
                Object id = cls.getMethod("getNamespacedID").invoke(instance);
                return id != null ? String.valueOf(id) : null;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void resolveCustomFurnitureReflection() {
        if (cfReflectionResolved) return;
        cfReflectionResolved = true;
        if (Bukkit.getPluginManager().getPlugin("ItemsAdder") == null) return;
        try {
            Class<?> cfClass = Class.forName("dev.lone.itemsadder.api.CustomFurniture");
            cfByEntityMethod = cfClass.getMethod("byAlreadySpawned", org.bukkit.entity.Entity.class);
            cfByBlockMethod = cfClass.getMethod("byAlreadySpawned", Block.class);
            cfRemoveMethod = cfClass.getMethod("remove", boolean.class);
            cfGetIdMethod = cfClass.getMethod("getNamespacedID");
        } catch (Throwable t) {
            plugin.getLogger().warning("[Bastions] Failed resolving furniture hooks: " + t.getMessage());
        }
    }

    public String resolveCustomFurnitureId(org.bukkit.entity.Entity entity) {
        if (entity == null) return null;
        resolveCustomFurnitureReflection();
        if (cfByEntityMethod == null || cfGetIdMethod == null) return null;
        try {
            Object cf = cfByEntityMethod.invoke(null, entity);
            if (cf != null) {
                Object id = cfGetIdMethod.invoke(cf);
                return id != null ? String.valueOf(id) : null;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public void spawnFurnitureOrBlock(Location loc, String iaId, Material fallbackMat) {
        spawnFurnitureOrBlock(loc, iaId, fallbackMat, 0.0f);
    }

    public void spawnFurnitureOrBlock(Location loc, String iaId, Material fallbackMat, float yaw) {
        spawnFurnitureEntity(loc, iaId, fallbackMat, yaw, false);
    }

    public Entity spawnFurnitureEntity(Location loc, String iaId, Material fallbackMat, float yaw, boolean forceYaw) {
        if (loc == null || loc.getWorld() == null) return null;
        Block block = loc.getBlock();
        float cardinalYaw = snapCardinalYawStatic(yaw);
        boolean isCore = CORE_ITEMSADDER_ID.equalsIgnoreCase(iaId);
        if (iaId != null && !iaId.isBlank() && Bukkit.getPluginManager().getPlugin("ItemsAdder") != null) {
            try {
                Class<?> cfClass = Class.forName("dev.lone.itemsadder.api.CustomFurniture");
                // Remove previous furniture at block if present
                try {
                    Object existing = cfClass.getMethod("byAlreadySpawned", Block.class).invoke(null, block);
                    if (existing != null) {
                        cfClass.getMethod("remove", boolean.class).invoke(existing, false);
                    }
                } catch (Throwable ignored) {}
                block.setType(Material.AIR, false);
                Method spawn = cfClass.getMethod("spawn", String.class, Block.class);
                Object spawned = spawn.invoke(null, iaId, block);
                if (spawned != null) {
                    Entity furEnt = null;
                    try {
                        Object rawEnt = spawned.getClass().getMethod("getEntity").invoke(spawned);
                        if (rawEnt instanceof Entity e) furEnt = e;
                    } catch (Throwable ignored) {}
                    if (furEnt == null) {
                        try {
                            Object rawAs = spawned.getClass().getMethod("getArmorstand").invoke(spawned);
                            if (rawAs instanceof Entity e) furEnt = e;
                        } catch (Throwable ignored) {}
                    }
                    if (furEnt != null) {
                        snapEntityOrthogonalStatic(furEnt, cardinalYaw, forceYaw);
                        if (isCore) applyCoreEntityProtection(furEnt);
                    }
                    return furEnt;
                }
            } catch (Throwable ignored) {}
        }
        if (fallbackMat != null) {
            block.setType(fallbackMat, false);
        }
        return null;
    }

    public static float snapCardinalYawStatic(float yaw) {
        float normalized = Math.round(yaw / 90.0f) * 90.0f;
        normalized = ((normalized % 360.0f) + 360.0f) % 360.0f;
        return normalized >= 180.0f ? normalized - 360.0f : normalized;
    }

    public static void snapEntityOrthogonalStatic(Entity ent, float fallbackYaw) {
        snapEntityOrthogonalStatic(ent, fallbackYaw, false);
    }

    public static void snapEntityOrthogonalStatic(Entity ent, float fallbackYaw, boolean forceYaw) {
        if (ent == null || !ent.isValid()) return;
        float curYaw = ent.getLocation().getYaw();
        float snappedYaw = snapCardinalYawStatic(forceYaw ? fallbackYaw : (Math.abs(curYaw) > 0.01f ? curYaw : fallbackYaw));

        Location targetLoc = ent.getLocation().clone();
        if (Math.abs(targetLoc.getYaw() - snappedYaw) > 0.01f || Math.abs(targetLoc.getPitch()) > 0.01f) {
            targetLoc.setYaw(snappedYaw);
            targetLoc.setPitch(0.0f);
            ent.teleport(targetLoc);
            ent.setRotation(snappedYaw, 0.0f);
        }

        if (ent instanceof ArmorStand as) {
            EulerAngle head = as.getHeadPose();
            double y = head.getY();
            if (Math.abs(y) > 0.001) {
                double step = Math.PI / 2.0;
                double snappedRad = Math.round(y / step) * step;
                if (Math.abs(y - snappedRad) > 0.02) {
                    as.setHeadPose(head.setY(snappedRad));
                }
            }
        } else if (ent instanceof ItemFrame frame) {
            org.bukkit.Rotation rot = frame.getRotation();
            org.bukkit.Rotation ortho = switch (rot) {
                case CLOCKWISE_45 -> org.bukkit.Rotation.CLOCKWISE;
                case CLOCKWISE_135 -> org.bukkit.Rotation.FLIPPED;
                case FLIPPED_45 -> org.bukkit.Rotation.COUNTER_CLOCKWISE;
                case COUNTER_CLOCKWISE_45 -> org.bukkit.Rotation.NONE;
                default -> rot;
            };
            if (ortho != rot) {
                frame.setRotation(ortho);
            }
        } else if (ent instanceof Display disp) {
            Transformation tx = disp.getTransformation();
            org.joml.Quaternionf q = new org.joml.Quaternionf(tx.getLeftRotation());
            if (Math.abs(q.x) < 0.02f && Math.abs(q.z) < 0.02f && Math.abs(q.y) > 0.01f) {
                double angle = 2.0 * Math.atan2(q.y, q.w);
                double step = Math.PI / 2.0;
                double snappedRad = Math.round(angle / step) * step;
                if (Math.abs(angle - snappedRad) > 0.03) {
                    org.joml.Quaternionf cleanRot = new org.joml.Quaternionf().rotateY((float) snappedRad);
                    disp.setTransformation(new Transformation(
                            tx.getTranslation(),
                            cleanRot,
                            tx.getScale(),
                            tx.getRightRotation()
                    ));
                }
            }
        }
    }

    public void removeFurnitureAndBlock(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        Block block = loc.getBlock();
        markRecentlyRemoved(loc.getWorld(), block.getX(), block.getY(), block.getZ());
        resolveCustomFurnitureReflection();
        if (cfByBlockMethod != null && cfRemoveMethod != null) {
            try {
                Object existing = cfByBlockMethod.invoke(null, block);
                if (existing != null) {
                    cfRemoveMethod.invoke(existing, false);
                }
            } catch (Throwable ignored) {}
        }
        // Remove non-solid (solid: false) furniture entities strictly within this block column (never clip neighbor cables)
        if (cfByEntityMethod != null) {
            double bxCenter = block.getX() + 0.5;
            double bzCenter = block.getZ() + 0.5;
            Location center = new Location(loc.getWorld(), bxCenter, block.getY() + 0.0, bzCenter);
            for (org.bukkit.entity.Entity ent : loc.getWorld().getNearbyEntities(center, 0.65, 2.1, 0.65)) {
                if (ent instanceof Player || ent instanceof org.bukkit.entity.TextDisplay) continue;
                Location el = ent.getLocation();
                if (Math.abs(el.getX() - bxCenter) > 0.52 || Math.abs(el.getZ() - bzCenter) > 0.52) continue;
                try {
                    Object cf = cfByEntityMethod.invoke(null, ent);
                    if (cf != null) {
                        ent.addScoreboardTag("dce_removed_hw");
                        if (cfRemoveMethod != null) cfRemoveMethod.invoke(cf, false);
                        if (ent.isValid()) ent.remove();
                    }
                } catch (Throwable ignored) {}
            }
        }
        if (block.getType() == Material.BARRIER || isFallbackHardwareMaterial(block.getType())) {
            block.setType(Material.AIR, false);
        }
    }

    private static boolean isFallbackHardwareMaterial(Material m) {
        if (m == null) return false;
        if (m == Material.RESPAWN_ANCHOR) return true;
        for (BastionHardwareType type : BastionHardwareType.values()) {
            if (type.getFallbackMaterial() == m) return true;
        }
        return false;
    }

    public int countContainersInsideBastion(GuildBastion bastion) {
        if (bastion == null) return 0;
        World w = Bukkit.getWorld(bastion.getWorldName());
        if (w == null) return 0;
        int minY = Math.max(w.getMinHeight(), bastion.getCoreY() - 20);
        int maxY = Math.min(w.getMaxHeight() - 1, bastion.getCoreY() + 30);
        int count = 0;
        for (int x = bastion.getMinX(); x <= bastion.getMaxX(); x++) {
            for (int z = bastion.getMinZ(); z <= bastion.getMaxZ(); z++) {
                if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int y = minY; y <= maxY; y++) {
                    BlockState state = w.getBlockAt(x, y, z).getState();
                    if (state instanceof Container) count++;
                }
            }
        }
        return count;
    }

    // -------------------------------------------------------------------------
    // Live Siege BossBars & Persistence
    // -------------------------------------------------------------------------

    private void updateSiegeBossBars() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            GuildBastion b = getBastionAt(p.getLocation());
            if (!siegeOpen || b == null) {
                BossBar prev = activeSiegeBars.remove(p.getUniqueId());
                if (prev != null) p.hideBossBar(prev);
                continue;
            }

            BossBar bar = activeSiegeBars.computeIfAbsent(p.getUniqueId(), u ->
                    BossBar.bossBar(ColorUtil.toComponent(""), 1.0f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10));
            float prog = b.getMaxCoreHp() > 0 ? (float) Math.max(0.0, Math.min(1.0, b.getCoreHp() / b.getMaxCoreHp())) : 0f;
            String roleTag = isHostileToBastion(p, b) ? "&#EF4444[SIEGE] " : "&#34D399[DEFEND] ";
            String rebuildTag = b.isRebuilding() ? " &8| &#38BDF8REBUILD SHIELD" : "";
            bar.name(ColorUtil.toComponent(roleTag + "&#FBBF24" + b.getGuildName()
                    + " &7Lv." + b.getCoreLevel() + " &8| &f" + Math.round(b.getCoreHp()) + "/" + Math.round(b.getMaxCoreHp())
                    + " &8| &#FDE047" + formatDuration(getSecondsUntilNextTransition()) + rebuildTag));
            bar.progress(prog);
            p.showBossBar(bar);
        }
    }

    private void clearAllSiegeBars() {
        for (var entry : activeSiegeBars.entrySet()) {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p != null) p.hideBossBar(entry.getValue());
        }
        activeSiegeBars.clear();
    }

    public void saveBastion(GuildBastion bastion, boolean sync) {
        if (bastion != null && plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveBastion(bastion, sync);
        }
    }

    // -------------------------------------------------------------------------
    // Config Loader & Formatters
    // -------------------------------------------------------------------------

    private void loadOrCreateConfig() {
        File file = dc.dcessentials.core.util.PluginPaths.resolveConfigFile(
                plugin.getDataFolder(),
                dc.dcessentials.core.util.PluginPaths.DIR_GUILDS,
                "bastions.yml");
        if (!file.exists()) {
            YamlConfiguration def = new YamlConfiguration();
            def.set("frontier-world", frontierWorld);
            def.set("center-mode", centerMode);
            def.set("center-x", centerX);
            def.set("center-z", centerZ);
            def.set("frontier-radius", frontierRadius);
            def.set("frontier-lease-seconds", frontierLeaseSeconds);
            def.set("min-bastion-area", minBastionArea);
            def.set("core-min-y", coreMinY);
            def.set("core-max-y", coreMaxY);
            def.set("max-core-overhead-blocks", maxCoreOverhead);
            def.set("raid-interval-seconds", raidIntervalSeconds);
            def.set("raid-duration-seconds", raidDurationSeconds);
            def.set("rebuild-shield-seconds", rebuildShieldSeconds);
            def.set("conquer-cooldown-seconds", conquerCooldownSeconds);
            def.set("dominion-buff-seconds", dominionBuffSeconds);
            try {
                def.save(file);
            } catch (Exception ignored) {}
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        this.frontierWorld = cfg.getString("frontier-world", "highlands");
        this.centerMode = cfg.getString("center-mode", "spawn");
        this.centerX = cfg.getDouble("center-x", 0.0);
        this.centerZ = cfg.getDouble("center-z", 0.0);
        this.frontierRadius = Math.max(200, cfg.getInt("frontier-radius", 1500));
        this.frontierLeaseSeconds = Math.max(120L, cfg.getLong("frontier-lease-seconds", 3600L));
        this.minBastionArea = Math.max(100, cfg.getInt("min-bastion-area", 625));
        this.coreMinY = cfg.getInt("core-min-y", 40);
        this.coreMaxY = cfg.getInt("core-max-y", 200);
        this.maxCoreOverhead = Math.max(3, cfg.getInt("max-core-overhead-blocks", 15));
        this.raidIntervalSeconds = Math.max(120L, cfg.getLong("raid-interval-seconds", 14400L));
        this.raidDurationSeconds = Math.max(60L, cfg.getLong("raid-duration-seconds", 3600L));
        this.rebuildShieldSeconds = Math.max(60L, cfg.getLong("rebuild-shield-seconds", 2700L));
        this.conquerCooldownSeconds = Math.max(300L, cfg.getLong("conquer-cooldown-seconds", 21600L));
        this.dominionBuffSeconds = Math.max(300L, cfg.getLong("dominion-buff-seconds", 7200L));
    }

    public static String formatDuration(long totalSeconds) {
        long s = Math.max(0L, totalSeconds);
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long remS = s % 60L;
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + remS + "s";
        return remS + "s";
    }

    public static String formatMoney(double amount) {
        return String.format(Locale.US, "%,.0f", Math.max(0.0, amount));
    }

    // -------------------------------------------------------------------------
    // Offensive Raid Deployables (Siege Turret, Reusable Aegis Shield, EMP)
    // -------------------------------------------------------------------------

    public Collection<RaidDeployable> getRaidDeployables() {
        return raidDeployables.values();
    }

    public RaidDeployable getDeployableAt(String worldName, int x, int y, int z) {
        if (worldName == null) return null;
        for (RaidDeployable d : raidDeployables.values()) {
            if (d.isAtBlock(worldName, x, y, z)) return d;
        }
        return null;
    }

    public RaidDeployable findDeployableNear(Location loc, double radius) {
        if (loc == null || loc.getWorld() == null) return null;
        double rSq = radius * radius;
        RaidDeployable best = null;
        double bestSq = rSq;
        for (RaidDeployable d : raidDeployables.values()) {
            Location c = d.toCenterLocation();
            if (c == null || !c.getWorld().equals(loc.getWorld())) continue;
            double dSq = c.distanceSquared(loc);
            if (dSq <= bestSq) {
                bestSq = dSq;
                best = d;
            }
        }
        return best;
    }

    public boolean placeRaidDeployable(Player owner, GuildBastion bastion, Location loc, BastionHardwareType hw, ItemStack handItem) {
        if (owner == null || bastion == null || loc == null || loc.getWorld() == null || hw == null) return false;
        if (!canRaidBastion(owner, bastion)) {
            DCMessage.sendError(owner, hw.getShortName() + " can only be deployed inside an active hostile Siege Bastion!");
            return false;
        }
        if (bastion.isCoreBlock(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ())) {
            DCMessage.sendError(owner, "Cannot deploy " + hw.getShortName() + " directly inside the Guild Core!");
            return false;
        }

        double maxHp = hw.getNodeHp();
        double startHp = maxHp;
        long durationMs = switch (hw) {
            case EMP_BEACON -> 15_000L;
            case AEGIS_SHIELD -> 300_000L;
            default -> 180_000L;
        };

        if (hw == BastionHardwareType.AEGIS_SHIELD) {
            int dura = readShieldDurability(handItem);
            if (dura <= 0) {
                DCMessage.sendError(owner, "Aegis Shield is depleted (0/" + BastionHardwareType.AEGIS_SHIELD_MAX_DURABILITY
                        + ")! Shift+Right-Click while holding it to recharge using active Tesseract from your Keystone.");
                return false;
            }
            startHp = dura;
            maxHp = BastionHardwareType.AEGIS_SHIELD_MAX_DURABILITY;
        }

        // Prevent stacking two deployables in exact same block
        RaidDeployable existing = getDeployableAt(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        if (existing != null) {
            DCMessage.sendError(owner, "A raid device is already deployed on this block!");
            return false;
        }

        RaidDeployable dep = new RaidDeployable(
                UUID.randomUUID(), bastion.getId(), owner.getUniqueId(), owner.getName(),
                hw, loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(),
                startHp, maxHp, System.currentTimeMillis() + durationMs
        );
        raidDeployables.put(dep.getId(), dep);
        hologramService.refreshDeployable(dep);

        if (hw == BastionHardwareType.AEGIS_SHIELD) {
            loc.getWorld().playSound(loc, Sound.BLOCK_BEACON_ACTIVATE, 0.9f, 1.5f);
            owner.sendActionBar(ColorUtil.toComponent("&#38BDF8🛡 Aegis Shield Deployed! &7Integrity: &f"
                    + Math.round(startHp) + "/" + Math.round(maxHp) + " ✦"));
        } else if (hw == BastionHardwareType.EMP_BEACON) {
            loc.getWorld().playSound(loc, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.0f, 1.4f);
            owner.sendActionBar(ColorUtil.toComponent("&#A855F7⚡ EMP Beacon Armed! &7Jamming nearby enemy turrets for 15s."));
        } else {
            loc.getWorld().playSound(loc, Sound.BLOCK_ANVIL_PLACE, 0.85f, 1.3f);
            owner.sendActionBar(ColorUtil.toComponent("&#F97316⚔ Siege Turret Deployed! &7Targeting enemy Core & defenses."));
        }
        return true;
    }

    public boolean damageRaidDeployable(RaidDeployable dep, Player attacker, double damage) {
        if (dep == null || damage <= 0) return false;
        double nextHp = dep.getHp() - damage;
        dep.setHp(nextHp);
        Location c = dep.toCenterLocation();
        if (Math.round(nextHp) > 0) {
            if (attacker != null) {
                attacker.sendActionBar(ColorUtil.toComponent("&#FBBF24⚡ " + dep.getType().getShortName()
                        + ": &#FFFFFF" + Math.round(nextHp) + "&7/" + Math.round(dep.getMaxHp())));
            }
            if (c != null && c.getWorld() != null) {
                c.getWorld().playSound(c, Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.8f, 1.2f);
            }
            hologramService.refreshDeployable(dep);
            return false;
        }

        // Destroyed or depleted
        if (dep.getType() == BastionHardwareType.AEGIS_SHIELD) {
            collapseOrReturnAegisShield(dep, true);
        } else {
            raidDeployables.remove(dep.getId());
            hologramService.removeDeployableHologram(dep);
            if (dep.toLocation() != null) {
                removeFurnitureAndBlock(dep.toLocation());
            }
            if (c != null && c.getWorld() != null) {
                c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.35f);
                c.getWorld().spawnParticle(Particle.CLOUD, c, 10, 0.25, 0.25, 0.25, 0.04);
            }
        }
        return true;
    }

    public boolean pickupAegisShield(Player actor, RaidDeployable dep) {
        if (dep == null || dep.getType() != BastionHardwareType.AEGIS_SHIELD) return false;
        if (actor != null && !actor.getUniqueId().equals(dep.getOwnerUuid())
                && !actor.hasPermission("dcessentials.admin")) {
            GuildBastion b = getBastionById(dep.getBastionId());
            if (b != null && canRaidBastion(actor, b)) {
                DCMessage.sendError(actor, "Only " + dep.getOwnerName() + " can reclaim their Aegis Shield!");
                return false;
            }
        }
        raidDeployables.remove(dep.getId());
        hologramService.removeDeployableHologram(dep);
        Location loc = dep.toLocation();
        if (loc != null) removeFurnitureAndBlock(loc);

        int remaining = Math.max(0, (int) Math.round(dep.getHp()));
        ItemStack shield = buildAegisShieldWithDurability(remaining);
        if (actor != null) {
            giveOrDropStack(actor, shield);
            actor.playSound(actor.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.85f, 1.3f);
            DCMessage.sendGeneral(actor, "Picked up Aegis Shield (&f" + remaining + "/"
                    + BastionHardwareType.AEGIS_SHIELD_MAX_DURABILITY + " Integrity&#0CBF93).");
        } else if (loc != null && loc.getWorld() != null) {
            loc.getWorld().dropItemNaturally(loc, shield);
        }
        return true;
    }

    private void collapseOrReturnAegisShield(RaidDeployable dep, boolean depleted) {
        raidDeployables.remove(dep.getId());
        hologramService.removeDeployableHologram(dep);
        Location loc = dep.toLocation();
        if (loc != null) removeFurnitureAndBlock(loc);

        int remaining = depleted ? 0 : Math.max(0, (int) Math.round(dep.getHp()));
        ItemStack shield = buildAegisShieldWithDurability(remaining);
        Player owner = dep.getOwnerUuid() != null ? Bukkit.getPlayer(dep.getOwnerUuid()) : null;
        if (owner != null && owner.isOnline()) {
            giveOrDropStack(owner, shield);
            if (depleted) {
                owner.playSound(owner.getLocation(), Sound.ITEM_SHIELD_BREAK, 1.0f, 0.9f);
                DCMessage.sendWarning(owner, "Your Aegis Shield collapsed at 0/" + BastionHardwareType.AEGIS_SHIELD_MAX_DURABILITY
                        + "! Hold it and Shift+Right-Click to recharge via Keystone Tesseract.");
            }
        } else if (loc != null && loc.getWorld() != null) {
            loc.getWorld().dropItemNaturally(loc, shield);
        }
    }

    public int readShieldDurability(ItemStack stack) {
        int max = BastionHardwareType.AEGIS_SHIELD_MAX_DURABILITY;
        if (stack == null || !stack.hasItemMeta()) return max;
        Integer dura = stack.getItemMeta().getPersistentDataContainer().get(AEGIS_SHIELD_DURA_KEY, PersistentDataType.INTEGER);
        return dura != null ? Math.max(0, Math.min(max, dura)) : max;
    }

    public ItemStack buildAegisShieldWithDurability(int dura) {
        ItemStack stack = buildHardwareItem(BastionHardwareType.AEGIS_SHIELD, 1);
        int clamped = Math.max(0, Math.min(BastionHardwareType.AEGIS_SHIELD_MAX_DURABILITY, dura));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(AEGIS_SHIELD_DURA_KEY, PersistentDataType.INTEGER, clamped);
            stack.setItemMeta(meta);
        }
        var itemMod = plugin.getItemModule();
        if (itemMod != null && itemMod.getItemRegistry() != null) {
            var dce = itemMod.getItemRegistry().getItem(BastionHardwareType.AEGIS_SHIELD.getDceItemId());
            if (dce != null) {
                TooltipRenderer.renderItem(dce, stack, itemMod.getScrollRegistry());
            }
        }
        return stack;
    }

    /**
     * Recharges an Aegis Shield using active Tesseract energy from the player's equipped Keystone.
     * Conversion rate: 1 Tesseract Charge (1,000 mC) restores 125 Integrity (8 mC per point).
     */
    public boolean rechargeAegisShieldFromKeystone(Player player, ItemStack shieldStack) {
        if (player == null || shieldStack == null || !shieldStack.hasItemMeta()) return false;
        int max = BastionHardwareType.AEGIS_SHIELD_MAX_DURABILITY;
        int current = readShieldDurability(shieldStack);
        if (current >= max) {
            DCMessage.sendInfo(player, "Your Aegis Shield is already at full Integrity (&f" + max + "/" + max + "&#BAE6FD).");
            return true;
        }

        var tm = plugin.getTeleportationManager();
        if (tm == null) {
            DCMessage.sendError(player, "Keystone service unavailable.");
            return false;
        }
        var kp = tm.getProfile(player);
        if (kp == null || kp.getTier() == dc.dcessentials.modules.teleportation.KeystoneTier.NONE) {
            DCMessage.sendError(player, "Equip an attuned Keystone loaded with active Tesseract Energy (/keystone) to recharge this shield!");
            return false;
        }
        long availableMicro = kp.getTotalMicro();
        if (availableMicro < 8L) {
            DCMessage.sendError(player, "No active Tesseract Energy in your equipped Keystone! Deposit Tesseract Cubes via /keystone.");
            return false;
        }

        int missing = max - current;
        long neededMicro = missing * 8L;
        long spendMicro = Math.min(availableMicro, neededMicro);
        int gained = (int) (spendMicro / 8L);
        if (gained <= 0) {
            DCMessage.sendError(player, "Need at least 8 ↯ from active Tesseract to recharge your shield.");
            return false;
        }
        long actualSpend = gained * 8L;

        synchronized (kp) {
            long totalNow = Math.max(0L, kp.getTotalMicro() - actualSpend);
            kp.setEnergy((int) (totalNow / 1000L));
            kp.setMicro((int) (totalNow % 1000L));
        }
        tm.getPersistence().saveNow(kp);
        dc.dcessentials.modules.teleportation.KeystoneLoreTokens.scheduleInventoryRefresh(player);

        int newDura = Math.min(max, current + gained);
        ItemMeta meta = shieldStack.getItemMeta();
        if (meta != null) {
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(AEGIS_SHIELD_DURA_KEY, PersistentDataType.INTEGER, newDura);
            shieldStack.setItemMeta(meta);
        }
        var itemMod = plugin.getItemModule();
        if (itemMod != null && itemMod.getItemRegistry() != null) {
            var dce = itemMod.getItemRegistry().getItem(BastionHardwareType.AEGIS_SHIELD.getDceItemId());
            if (dce != null) {
                TooltipRenderer.renderItem(dce, shieldStack, itemMod.getScrollRegistry());
            }
        }

        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.9f, 1.55f);
        player.getWorld().spawnParticle(Particle.END_ROD, player.getLocation().add(0, 1.1, 0), 16, 0.35, 0.4, 0.35, 0.04);
        String costStr = String.format(Locale.US, "%.2f Tesseract", actualSpend / 1000.0);
        DCMessage.sendGeneral(player, "Recharged Aegis Shield to &#FFFFFF" + newDura + "/" + max
                + " Integrity &#0CBF93(&#38BDF8-" + costStr + "&#0CBF93 from Keystone)!");
        return true;
    }

    /**
     * Checks if a raider is protected inside an active Aegis Shield dome (5.5m radius).
     * Absorbs Core / Turret hits into shield integrity, returning remaining unblocked damage (0 when full block).
     */
    public double tryAbsorbWithAegisShield(GuildBastion bastion, Player raider, double rawDamage, int heatAttempt) {
        if (bastion == null || raider == null) return rawDamage;
        RaidDeployable shield = findNearestActiveShield(bastion.getId(), raider.getLocation(), 5.5);
        if (shield == null) return rawDamage;

        double duraCost = Math.max(8.0, rawDamage * 3.0 + (heatAttempt * 2.0));
        double nextHp = shield.getHp() - duraCost;
        shield.setHp(nextHp);

        Location sc = shield.toCenterLocation();
        if (sc != null && sc.getWorld() != null) {
            sc.getWorld().spawnParticle(Particle.ENCHANTED_HIT, sc.clone().add(0, 0.4, 0), 8, 0.5, 0.4, 0.5, 0.08);
            sc.getWorld().playSound(sc, Sound.ITEM_SHIELD_BLOCK, 0.7f, 1.65f);
        }
        raider.sendActionBar(ColorUtil.toComponent("&#38BDF8🛡 Aegis Dome Absorbed Hit! &8(&f"
                + Math.max(0, Math.round(nextHp)) + "/" + Math.round(shield.getMaxHp()) + "&8)"));

        if (nextHp <= 0.0) {
            collapseOrReturnAegisShield(shield, true);
        } else {
            hologramService.refreshDeployable(shield);
        }
        return 0.0;
    }

    private RaidDeployable findNearestActiveShield(String bastionId, Location target, double radius) {
        if (target == null || target.getWorld() == null) return null;
        double rSq = radius * radius;
        for (RaidDeployable d : raidDeployables.values()) {
            if (d.getType() != BastionHardwareType.AEGIS_SHIELD) continue;
            if (!d.getBastionId().equals(bastionId) || d.getHp() <= 0) continue;
            Location c = d.toCenterLocation();
            if (c != null && c.getWorld().equals(target.getWorld()) && c.distanceSquared(target) <= rSq) {
                return d;
            }
        }
        return null;
    }

    public void jamTurret(BastionNode turret, long durationMs) {
        if (turret == null) return;
        jammedTurrets.put(turret.getNodeId().toString(), System.currentTimeMillis() + durationMs);
    }

    public boolean isTurretJammed(BastionNode turret) {
        if (turret == null) return false;
        String key = turret.getNodeId().toString();
        Long until = jammedTurrets.get(key);
        if (until == null) return false;
        if (System.currentTimeMillis() >= until) {
            jammedTurrets.remove(key);
            return false;
        }
        return true;
    }

    private void tickRaidDeployablesLifecycle(long now) {
        if (raidDeployables.isEmpty()) return;
        for (RaidDeployable dep : new ArrayList<>(raidDeployables.values())) {
            if (dep.isExpired(now)) {
                if (dep.getType() == BastionHardwareType.AEGIS_SHIELD) {
                    collapseOrReturnAegisShield(dep, false);
                } else {
                    raidDeployables.remove(dep.getId());
                    hologramService.removeDeployableHologram(dep);
                    Location loc = dep.toLocation();
                    if (loc != null) removeFurnitureAndBlock(loc);
                }
                continue;
            }
            if (dep.getType() == BastionHardwareType.AEGIS_SHIELD) {
                Location sc = dep.toCenterLocation();
                if (sc != null && sc.getWorld() != null && sc.getChunk().isLoaded() && (secondCounter % 2L == 0L)) {
                    for (int a = 0; a < 8; a++) {
                        double ang = (Math.PI * 2.0 * a) / 8.0;
                        sc.getWorld().spawnParticle(Particle.DUST,
                                sc.getX() + Math.cos(ang) * 5.2, sc.getY() + 0.15, sc.getZ() + Math.sin(ang) * 5.2,
                                1, 0, 0, 0, 0, new Particle.DustOptions(org.bukkit.Color.fromRGB(56, 189, 248), 0.75f));
                    }
                }
            }
        }
    }

    public void cleanupRaidDeployablesForBastion(String bastionId, boolean returnShields) {
        for (RaidDeployable dep : new ArrayList<>(raidDeployables.values())) {
            if (!dep.getBastionId().equals(bastionId)) continue;
            if (returnShields && dep.getType() == BastionHardwareType.AEGIS_SHIELD) {
                collapseOrReturnAegisShield(dep, false);
            } else {
                raidDeployables.remove(dep.getId());
                hologramService.removeDeployableHologram(dep);
                Location loc = dep.toLocation();
                if (loc != null) removeFurnitureAndBlock(loc);
            }
        }
    }

    public void cleanupAllRaidDeployables(boolean returnShields) {
        for (RaidDeployable dep : new ArrayList<>(raidDeployables.values())) {
            if (returnShields && dep.getType() == BastionHardwareType.AEGIS_SHIELD) {
                collapseOrReturnAegisShield(dep, false);
            } else {
                raidDeployables.remove(dep.getId());
                hologramService.removeDeployableHologram(dep);
                Location loc = dep.toLocation();
                if (loc != null) removeFurnitureAndBlock(loc);
            }
        }
    }
}
