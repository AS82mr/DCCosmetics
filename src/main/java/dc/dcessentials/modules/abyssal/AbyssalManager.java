package dc.dcessentials.modules.abyssal;

import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flag;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.database.DatabaseManager;
import dc.dcessentials.core.util.DCMessage;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central coordinator for the Abyssal Dimension ({@code islands / abyssal}):
 * handles suit entry checks, crash-safe inventory isolation, containment,
 * Moon Gravity + fast-descent, fever-dream visuals/audio, Mirrors, and 3-stage crystals.
 */
public class AbyssalManager {

    private final DCCosmetics plugin;
    private final AbyssalConfig config;
    private final AbyssalArmorService armorService;
    private final AbyssalInventoryStore inventoryStore;
    private final AbyssalAudioEngine audioEngine;
    private final AbyssalAtmosphereService atmosphereService;
    private final AbyssalMirrorService mirrorService;
    private final AbyssalCrystalService crystalService;
    private final AbyssalJetpackService jetpackService;
    private final AbyssalMachineService machineService;
    private final AbyssalHallucinationService hallucinationService;
    private final AbyssalJunkBotService junkBotService;
    private final AbyssalTreasureService treasureService;
    private final AbyssalListener listener;

    private final Set<UUID> adminBypass = ConcurrentHashMap.newKeySet();
    private final Set<UUID> internalTransit = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Location> lastSafeSlumsSpot = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastRepulsionMs = new ConcurrentHashMap<>();

    public AbyssalManager(DCCosmetics plugin) {
        this.plugin = plugin;
        this.config = new AbyssalConfig(plugin);
        this.armorService = new AbyssalArmorService(plugin, config);
        this.inventoryStore = new AbyssalInventoryStore(plugin, config);
        this.audioEngine = new AbyssalAudioEngine(plugin, config);
        this.atmosphereService = new AbyssalAtmosphereService(plugin, config, audioEngine);
        this.mirrorService = new AbyssalMirrorService(plugin, config, inventoryStore, audioEngine);
        this.crystalService = new AbyssalCrystalService(plugin, config, armorService, audioEngine);
        this.crystalService.setMirrorService(this.mirrorService);
        this.jetpackService = new AbyssalJetpackService(plugin, config, audioEngine);
        this.machineService = new AbyssalMachineService(plugin, config, inventoryStore, audioEngine);
        this.hallucinationService = new AbyssalHallucinationService(plugin, config, atmosphereService.getHazeRenderer());
        this.junkBotService = new AbyssalJunkBotService(plugin, config);
        this.treasureService = new AbyssalTreasureService(plugin, config, crystalService, audioEngine);
        this.listener = new AbyssalListener(plugin, this);
    }

    public void init() {
        config.load();
        loadPersistentRuntimeState();
        atmosphereService.start();
        mirrorService.start();
        crystalService.start();
        jetpackService.start();
        machineService.start();
        hallucinationService.start();
        junkBotService.start();
        treasureService.start();
        Bukkit.getPluginManager().registerEvents(listener, plugin);
        syncWorldGuardAdaptFlags();

        for (Player player : Bukkit.getOnlinePlayers()) {
            reconcilePlayerState(player);
        }
        plugin.getLogger().info("[Abyssal] Initialized Abyssal Dimension (world="
                + config.getAbyssalWorldName() + ", region=" + config.getAbyssalRegionId()
                + ", mirrors=" + mirrorService.getMirrorCount()
                + ", anomalySpots=" + crystalService.getAnomalySpots().size()
                + ", bypassCount=" + adminBypass.size() + ").");
    }

    public void reload() {
        config.load();
        loadPersistentRuntimeState();
        mirrorService.load();
        crystalService.load();
        crystalService.attachLoadedCrystalModels();
        machineService.load();
        treasureService.load();
        syncWorldGuardAdaptFlags();
        for (Player player : Bukkit.getOnlinePlayers()) {
            reconcilePlayerState(player);
        }
    }

    private void loadPersistentRuntimeState() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null) return;

        String vfxDisabledMig = db.getAbyssalStateSync("vfx_disabled_v1");
        if (vfxDisabledMig == null) {
            config.setHelmetOverlayEnabled(false);
            config.save();
            db.setAbyssalStateSync("helmet_overlay_enabled", "false");
            db.setAbyssalStateSync("vfx_disabled_v1", "true");
        } else {
            String overlayVal = db.getAbyssalStateSync("helmet_overlay_enabled");
            if (overlayVal != null && !overlayVal.isBlank()) {
                boolean enabled = Boolean.parseBoolean(overlayVal.trim());
                if (config.isHelmetOverlayEnabled() != enabled) {
                    config.setHelmetOverlayEnabled(enabled);
                    config.save();
                }
            }
        }

        String bypassRaw = db.getAbyssalStateSync("admin_bypass_uuids");
        adminBypass.clear();
        if (bypassRaw != null && !bypassRaw.isBlank()) {
            for (String token : bypassRaw.split("[,\\s]+")) {
                if (token.isBlank()) continue;
                try {
                    adminBypass.add(UUID.fromString(token.trim()));
                } catch (IllegalArgumentException ignored) {}
            }
        }

        String spawnRaw = db.getAbyssalStateSync("config.spawn_location");
        if (spawnRaw != null) {
            Location dbSpawn = decodeStateLocation(spawnRaw);
            if (dbSpawn != null) config.setSpawnLocation(dbSpawn);
        }
        String exitRaw = db.getAbyssalStateSync("config.exit_location");
        if (exitRaw != null) {
            Location dbExit = decodeStateLocation(exitRaw);
            if (dbExit != null) config.setExitLocation(dbExit);
        }
    }

    public void persistHelmetOverlayState(boolean enabled) {
        config.setHelmetOverlayEnabled(enabled);
        config.save();
        DatabaseManager db = plugin.getDatabaseManager();
        if (db != null) {
            db.setAbyssalStateSync("helmet_overlay_enabled", Boolean.toString(enabled));
        }
    }

    public void persistConfigLocations() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null) return;
        Location spawn = config.getSpawnLocation();
        if (spawn != null && spawn.getWorld() != null) {
            db.setAbyssalStateSync("config.spawn_location", encodeStateLocation(spawn));
        }
        Location exit = config.getExitLocation();
        if (exit != null && exit.getWorld() != null) {
            db.setAbyssalStateSync("config.exit_location", encodeStateLocation(exit));
        }
    }

    private void persistBypassState() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null) return;
        if (adminBypass.isEmpty()) {
            db.setAbyssalStateSync("admin_bypass_uuids", "");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (UUID uid : adminBypass) {
            if (!sb.isEmpty()) sb.append(',');
            sb.append(uid);
        }
        db.setAbyssalStateSync("admin_bypass_uuids", sb.toString());
    }

    private static @Nullable String encodeStateLocation(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        return loc.getWorld().getName() + ";" + loc.getX() + ";" + loc.getY() + ";" + loc.getZ()
                + ";" + loc.getYaw() + ";" + loc.getPitch();
    }

    private static @Nullable Location decodeStateLocation(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        String[] p = raw.split(";");
        if (p.length < 4) return null;
        World w = AbyssalConfig.findWorld(p[0]);
        if (w == null) return null;
        try {
            float yaw = p.length >= 5 ? Float.parseFloat(p[4]) : 0.0f;
            float pitch = p.length >= 6 ? Float.parseFloat(p[5]) : 0.0f;
            return new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), yaw, pitch);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public void shutdown() {
        org.bukkit.event.HandlerList.unregisterAll(listener);
        treasureService.stop();
        junkBotService.stop();
        hallucinationService.stop();
        machineService.stop();
        jetpackService.stop();
        crystalService.stop();
        mirrorService.stop();
        atmosphereService.stop();
        inventoryStore.saveAll();
        internalTransit.clear();
    }

    public AbyssalConfig getConfig() { return config; }
    public AbyssalArmorService getArmorService() { return armorService; }
    public AbyssalInventoryStore getInventoryStore() { return inventoryStore; }
    public AbyssalAudioEngine getAudioEngine() { return audioEngine; }
    public AbyssalAtmosphereService getAtmosphereService() { return atmosphereService; }
    public AbyssalMirrorService getMirrorService() { return mirrorService; }
    public AbyssalCrystalService getCrystalService() { return crystalService; }
    public AbyssalJetpackService getJetpackService() { return jetpackService; }
    public AbyssalMachineService getMachineService() { return machineService; }
    public AbyssalHallucinationService getHallucinationService() { return hallucinationService; }
    public AbyssalJunkBotService getJunkBotService() { return junkBotService; }
    public AbyssalTreasureService getTreasureService() { return treasureService; }

    public boolean isBypassing(@Nullable Player player) {
        if (player == null) return false;
        GameMode gm = player.getGameMode();
        if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) return true;
        return adminBypass.contains(player.getUniqueId());
    }

    public boolean toggleBypass(Player player) {
        UUID uid = player.getUniqueId();
        boolean next;
        if (adminBypass.contains(uid)) {
            adminBypass.remove(uid);
            next = false;
        } else {
            adminBypass.add(uid);
            next = true;
        }
        persistBypassState();
        reconcilePlayerState(player);
        return next;
    }

    public boolean isInternalTransit(Player player) {
        return player != null && internalTransit.contains(player.getUniqueId());
    }

    /**
     * True when the player is currently inside {@code islands / abyssal} and subject to strict Abyssal containment.
     */
    public boolean isRestrictedInAbyssal(@Nullable Player player) {
        if (player == null || !player.isOnline()) return false;
        if (isBypassing(player)) return false;
        return config.isInAbyssalDimension(player) || inventoryStore.isInAbyssalMode(player.getUniqueId());
    }

    public void recordSafeSlumsLocation(Player player, Location loc) {
        if (player == null || loc == null || loc.getWorld() == null) return;
        lastSafeSlumsSpot.put(player.getUniqueId(), loc.clone());
    }

    private boolean isSafeRealWorldReturn(@Nullable Location loc) {
        return loc != null && loc.getWorld() != null
                && !config.isInAbyssalDimension(loc)
                && !config.isInEntryHole(loc);
    }

    public @Nullable Location resolveReturnLocation(Player player) {
        Location safe = lastSafeSlumsSpot.get(player.getUniqueId());
        if (isSafeRealWorldReturn(safe)) {
            return safe.clone();
        }
        Location stored = inventoryStore.getReturnLocation(player.getUniqueId());
        if (isSafeRealWorldReturn(stored)) {
            return stored.clone();
        }
        Location cfgExit = config.getExitLocation();
        if (isSafeRealWorldReturn(cfgExit)) {
            return cfgExit.clone();
        }
        World lc = AbyssalConfig.findWorld(config.getLowerCityWorldName());
        if (lc != null) return lc.getSpawnLocation();
        return Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    /**
     * Teleports a player wearing invalid gear back to their pre-jump Slums position.
     */
    public void ejectUnsuitableDiver(Player player, AbyssalArmorService.SuitStatus status) {
        if (player == null || !player.isOnline()) return;
        long now = System.currentTimeMillis();
        Long last = lastRepulsionMs.get(player.getUniqueId());
        if (last != null && (now - last) < 750L) return;
        lastRepulsionMs.put(player.getUniqueId(), now);

        Location back = resolveReturnLocation(player);
        if (back == null || back.getWorld() == null) return;

        audioEngine.playRejectionBarrier(player);
        String missingStr = status.missingSlots().isEmpty()
                ? "Full Abyssal Armor Set"
                : String.join(", ", status.missingSlots());
        DCMessage.sendError(player, "Abyssal pressure rejects unsealed gear! Equip all 4 Abyssal Armor pieces (missing: &#FFFFFF"
                + missingStr + "&#FCA5A5).");

        performSafeInternalTeleport(player, back, false);
    }

    /**
     * Enters the player into isolated Abyssal state (inventory isolation, gravity, FX, overlay).
     */
    public void enterAbyssalState(Player player, @Nullable Location originLocation) {
        if (player == null || !player.isOnline() || isBypassing(player)) return;

        Location returnLoc = (originLocation != null && !config.isInAbyssalDimension(originLocation) && !config.isInEntryHole(originLocation))
                ? originLocation.clone()
                : resolveReturnLocation(player);

        boolean swapped = inventoryStore.transitionToAbyssal(player, returnLoc);
        armorService.syncHelmetOverlay(player, true);
        atmosphereService.applyAbyssalEffects(player);

        if (config.isBlockFly() && player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }

        if (swapped) {
            audioEngine.playDimensionTransition(player, true);
            DCMessage.sendQuest(player, "You awaken inside &#C084FCCorvus's Sunken Town&#F3E8FF. Reality isolates your belongings while memory fragments linger.");
        }
    }

    /**
     * Restores Real-World inventory and clears all Abyssal physics/overlay/flight locks.
     */
    public void exitAbyssalState(Player player, boolean notify) {
        if (player == null || !player.isOnline()) return;
        boolean restored = inventoryStore.transitionToRealWorld(player);
        armorService.syncHelmetOverlay(player, false);
        atmosphereService.removeAbyssalEffects(player);
        if (restored && notify) {
            audioEngine.playDimensionTransition(player, false);
            DCMessage.sendGeneral(player, "Returned from the Abyssal Dream. Your Real-World inventory has been restored.");
        }
    }

    /**
     * Admin or Mirror extraction back to LowerCity using an authorized internal transit token.
     */
    public void extractPlayerToLowerCity(Player player) {
        if (player == null || !player.isOnline()) return;
        Location dest = resolveReturnLocation(player);
        if (dest == null || dest.getWorld() == null) {
            World primary = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
            if (primary == null) {
                DCMessage.sendError(player, "No valid LowerCity exit world is loaded.");
                return;
            }
            dest = primary.getSpawnLocation();
        }
        exitAbyssalState(player, true);
        performSafeInternalTeleport(player, dest, false);
    }

    public void warpPlayerIntoAbyssal(Player player) {
        warpPlayerIntoAbyssal(player, false);
    }

    public void warpPlayerIntoAbyssal(Player player, boolean adminCommand) {
        if (player == null || !player.isOnline()) return;
        Location spawn = config.getSpawnLocation();
        if (spawn == null || spawn.getWorld() == null) {
            DCMessage.sendError(player, "Abyssal world &#FFFFFF" + config.getAbyssalWorldName() + " &#FCA5A5is not loaded.");
            return;
        }
        if (!isBypassing(player) && config.isRequireFullAbyssalArmor()) {
            AbyssalArmorService.SuitStatus suit = armorService.evaluateSuit(player);
            if (!suit.complete()) {
                if (adminCommand) {
                    adminBypass.add(player.getUniqueId());
                    persistBypassState();
                    DCMessage.sendWarning(player, "Suit incomplete (missing: &#FFFFFF" + String.join(", ", suit.missingSlots())
                            + "&#FDE047) — enabled Abyssal bypass for admin warp.");
                } else {
                    ejectUnsuitableDiver(player, suit);
                    return;
                }
            }
        }
        Location preLoc = player.getLocation().clone();
        performSafeInternalTeleport(player, spawn, true);
        if (!isBypassing(player)) {
            if (config.isInAbyssalDimension(player)) {
                enterAbyssalState(player, preLoc);
            } else {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline() && config.isInAbyssalDimension(player)) {
                        enterAbyssalState(player, preLoc);
                    }
                }, 1L);
            }
        } else {
            armorService.syncHelmetOverlay(player, true);
        }
    }

    public void performSafeInternalTeleport(Player player, Location target, boolean preserveInventoryState) {
        if (player == null || !player.isOnline() || target == null || target.getWorld() == null) return;
        UUID uid = player.getUniqueId();
        internalTransit.add(uid);
        Runnable doTeleport = () -> {
            try {
                if (!player.isOnline()) return;
                target.getWorld().getChunkAt(target);
                if (player.isInsideVehicle()) player.leaveVehicle();
                if (!player.getPassengers().isEmpty()) player.eject();
                player.setFallDistance(0.0f);
                player.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
                boolean ok = player.teleport(target, PlayerTeleportEvent.TeleportCause.PLUGIN);
                if (!ok) {
                    plugin.getLogger().warning("[Abyssal] Teleport blocked or failed for " + player.getName()
                            + " -> " + target.getWorld().getName() + " (" + target.getBlockX() + "," + target.getBlockY() + "," + target.getBlockZ() + ")");
                    DCMessage.sendWarning(player, "Teleport was interrupted — try stepping off any mount or portal frame.");
                }
            } finally {
                Bukkit.getScheduler().runTaskLater(plugin, () -> internalTransit.remove(uid), 5L);
            }
        };
        if (Bukkit.isPrimaryThread()) {
            doTeleport.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, doTeleport);
        }
    }

    public void reconcilePlayerState(Player player) {
        if (player == null || !player.isOnline()) return;
        boolean physicallyInAbyssal = config.isInAbyssalDimension(player);
        boolean modeInAbyssal = inventoryStore.isInAbyssalMode(player.getUniqueId());

        if (physicallyInAbyssal) {
            if (isBypassing(player)) {
                armorService.syncHelmetOverlay(player, true);
                return;
            }
            if (!modeInAbyssal) {
                AbyssalArmorService.SuitStatus suit = armorService.evaluateSuit(player);
                if (config.isRequireFullAbyssalArmor() && !suit.complete()) {
                    ejectUnsuitableDiver(player, suit);
                    return;
                }
                enterAbyssalState(player, null);
            } else {
                // Rejoined or reloaded inside abyssal: keep abyssal mode intact without touching real-world snapshot
                armorService.syncHelmetOverlay(player, true);
                atmosphereService.applyAbyssalEffects(player);
                if (config.isBlockFly() && player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
                    player.setFlying(false);
                    player.setAllowFlight(false);
                }
            }
        } else if (modeInAbyssal) {
            // Left abyssal outside normal exit path (e.g., server transfer/respawn) -> cleanly restore Real-World inventory
            exitAbyssalState(player, true);
        } else {
            atmosphereService.removeAbyssalEffects(player);
            armorService.syncHelmetOverlay(player, false);
        }
    }

    /**
     * Ensures WorldGuard region {@code abyssal} & {@code abyssal_machine} in {@code islands}
     * carry Adapt's {@code use-adaptations: DENY} and {@code adapt-xp: DENY} flags when Adapt is installed.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void syncWorldGuardAdaptFlags() {
        if (!config.isBlockAdapt()) return;
        try {
            var registry = WorldGuard.getInstance().getFlagRegistry();
            Flag<?> useFlag = registry.get("use-adaptations");
            Flag<?> xpFlag = registry.get("adapt-xp");
            if (!(useFlag instanceof StateFlag useAdaptFlag)) return;

            for (String regionId : List.of(config.getAbyssalRegionId(), config.getMachineRegionId())) {
                ProtectedRegion region = config.resolveRegion(config.getAbyssalWorldName(), regionId);
                if (region == null) continue;
                if (region.getFlag(useAdaptFlag) != StateFlag.State.DENY) {
                    region.setFlag(useAdaptFlag, StateFlag.State.DENY);
                }
                if (xpFlag instanceof StateFlag adaptXpFlag && region.getFlag(adaptXpFlag) != StateFlag.State.DENY) {
                    region.setFlag(adaptXpFlag, StateFlag.State.DENY);
                }
            }
        } catch (Throwable ignored) {}
    }
}
