package dc.dcessentials.modules.guilds.listener;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.guilds.GuildHubGUI;
import dc.dcessentials.modules.guilds.GuildsHook;
import dc.dcessentials.modules.guilds.model.BastionHardwareType;
import dc.dcessentials.modules.guilds.model.BastionNode;
import dc.dcessentials.modules.guilds.model.GuildBastion;
import dc.dcessentials.modules.guilds.model.RaidDeployable;
import dc.dcessentials.modules.guilds.service.BastionManager;
import dc.dcessentials.modules.guilds.service.CoreDefenseService;
import dc.dcessentials.modules.items.model.ItemStat;
import dc.dcessentials.modules.items.stats.PlayerStatSnapshot;
import dc.dcessentials.modules.items.stats.StatCombatEngine;
import dc.dcessentials.modules.pets.model.PetPerkEffectType;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles Frontier Bastion building limits, Cable/Turret/Extractor placement,
 * GriefPrevention Raid overrides, normal Pickaxe + Vanilla TNT breaching, and Core protection.
 */
public class BastionSiegeListener implements Listener {

    private static final String BREACH_CHARGE_TAG = "dce_breach_charge";

    private final DCCosmetics plugin;
    private final BastionManager manager;
    private final Map<UUID, Long> swingCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> coreInteractCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, long[]> siegeSurgeMap = new ConcurrentHashMap<>();
    private final Map<UUID, long[]> siegeResonanceMap = new ConcurrentHashMap<>();

    public BastionSiegeListener(DCCosmetics plugin, BastionManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public void registerDynamicHooks() {
        PluginManager pm = Bukkit.getPluginManager();

        // GriefPrevention ClaimPermissionCheckEvent & PreventPvPEvent overrides during open Siege
        registerOptionalEvent(pm, "me.ryanhamshire.GriefPrevention.events.PreventPvPEvent", EventPriority.HIGHEST, event -> {
            if (!manager.isSiegeOpen()) return;
            try {
                Object claimObj = invokeNoArg(event, "getClaim");
                if (claimObj == null) return;
                long claimId = ((Number) invokeNoArg(claimObj, "getID")).longValue();
                GuildBastion b = manager.getBastionByClaimId(claimId);
                if (b == null || b.isRebuilding()) return;

                Object attObj = invokeNoArg(event, "getAttacker");
                Object defObj = invokeNoArg(event, "getDefender");
                if (attObj instanceof Player att && defObj instanceof Player def) {
                    if (manager.isHostileToBastion(att, b) || manager.isHostileToBastion(def, b)) {
                        if (event instanceof Cancellable c) c.setCancelled(true);
                    }
                } else if (event instanceof Cancellable c) {
                    c.setCancelled(true);
                }
            } catch (Throwable ignored) {}
        });

        registerOptionalEvent(pm, "me.ryanhamshire.GriefPrevention.events.ClaimPermissionCheckEvent", EventPriority.HIGHEST, event -> {
            if (!manager.isSiegeOpen()) return;
            try {
                Object claimObj = invokeNoArg(event, "getClaim");
                if (claimObj == null) return;
                long claimId = ((Number) invokeNoArg(claimObj, "getID")).longValue();
                GuildBastion b = manager.getBastionByClaimId(claimId);
                if (b == null || b.isRebuilding()) return;

                Object playerObj = invokeNoArg(event, "getCheckedPlayer");
                if (playerObj instanceof Player p && manager.canRaidBastion(p, b)) {
                    Method setReason = event.getClass().getMethod("setDenialReason", java.util.function.Supplier.class);
                    setReason.invoke(event, new Object[]{null});
                }
            } catch (Throwable ignored) {}
        });

        // ItemsAdder Furniture placement / removal listeners
        if (!registerOptionalEvent(pm, "dev.lone.itemsadder.api.Events.FurniturePlaceSuccessEvent", EventPriority.MONITOR, this::onIaFurniturePlace)) {
            plugin.getLogger().warning("[Bastions] Could not bind FurniturePlaceSuccessEvent — hardware sync relies on chunk scan.");
        }
        registerOptionalEvent(pm, "dev.lone.itemsadder.api.Events.FurnitureBreakEvent", EventPriority.HIGHEST, this::onIaFurnitureBreak);
    }

    @SuppressWarnings("unchecked")
    private boolean registerOptionalEvent(PluginManager pm, String className, EventPriority prio, java.util.function.Consumer<Event> handler) {
        try {
            Class<?> raw = Class.forName(className);
            if (!Event.class.isAssignableFrom(raw)) return false;
            Class<? extends Event> evtClass = (Class<? extends Event>) raw;
            pm.registerEvent(evtClass, this, prio, (listener, event) -> {
                if (evtClass.isInstance(event)) {
                    handler.accept(event);
                }
            }, plugin, false);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("[Bastions] Failed hooking optional event " + className + ": " + t.getMessage());
            return false;
        }
    }

    // -------------------------------------------------------------------------
    // Block & Hardware Placement + Anti-Box Checks
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlockPlaced();
        GuildBastion bastion = manager.getBastionAt(block.getLocation());

        BastionHardwareType hw = manager.readHardwareType(event.getItemInHand());
        if (hw == BastionHardwareType.SIEGE_CHARGE) {
            if (bastion == null || !manager.canRaidBastion(player, bastion)) {
                event.setCancelled(true);
                DCMessage.sendError(player, "Breach Charges can only be armed inside an active hostile Siege Bastion!");
                return;
            }
            event.setCancelled(true);
            ItemStack hand = event.getItemInHand();
            hand.setAmount(Math.max(0, hand.getAmount() - 1));
            Location spawnLoc = block.getLocation().add(0.5, 0.25, 0.5);
            if (spawnLoc.getWorld() != null) {
                TNTPrimed tnt = (TNTPrimed) spawnLoc.getWorld().spawnEntity(spawnLoc, EntityType.TNT);
                tnt.setFuseTicks(35);
                tnt.addScoreboardTag(BREACH_CHARGE_TAG);
                tnt.setSource(player);
                spawnLoc.getWorld().playSound(spawnLoc, Sound.ENTITY_TNT_PRIMED, 1.0f, 1.25f);
            }
            return;
        }

        if (hw != null) {
            if (hw.getRole() == BastionHardwareType.Role.RAID_DEPLOYABLE) {
                if (!manager.placeRaidDeployable(player, bastion, block.getLocation(), hw, event.getItemInHand())) {
                    event.setCancelled(true);
                }
                return;
            }
            if (!handlePlaceHardware(player, bastion, block.getLocation(), hw)) {
                event.setCancelled(true);
            }
            return;
        }

        if (bastion == null) return;

        // Anti-Container Wall Check inside Frontier Bastions
        if (block.getState() instanceof Container) {
            Location core = bastion.getCoreLocation();
            if (core != null && core.getWorld().equals(block.getWorld())
                    && core.distanceSquared(block.getLocation()) <= 25.0) {
                event.setCancelled(true);
                DCMessage.sendError(player, "Containers cannot be placed within 5 blocks of a Guild Core!");
                return;
            }
            int cap = bastion.getCoreSpec().getContainerCap();
            if (manager.countContainersInsideBastion(bastion) >= cap) {
                event.setCancelled(true);
                DCMessage.sendWarning(player, "Bastion Container Limit reached (" + cap + ")! Use /g vault, /pv, or home claims >1,500m.");
                return;
            }
        }

        // Anti-Subterranean Core Burial Check (max 15 solid overhead blocks)
        if (Math.abs(block.getX() - bastion.getCoreX()) <= 2
                && Math.abs(block.getZ() - bastion.getCoreZ()) <= 2
                && block.getY() > bastion.getCoreY()
                && block.getType().isSolid()) {
            Block coreBlk = block.getWorld().getBlockAt(bastion.getCoreX(), bastion.getCoreY(), bastion.getCoreZ());
            int overhead = manager.countMaxSolidOverhead(coreBlk, manager.getMaxCoreOverhead() + 2);
            if (overhead > manager.getMaxCoreOverhead()) {
                event.setCancelled(true);
                DCMessage.sendError(player, "Core ceiling limit (" + manager.getMaxCoreOverhead() + " solid blocks) exceeded!");
            }
        }
    }

    private void onIaFurniturePlace(Event event) {
        try {
            Object pObj = invokeNoArg(event, "getPlayer");
            if (!(pObj instanceof Player player)) return;

            Entity furEnt = resolveIaFurnitureEntity(event);
            String iaId = null;
            try {
                Object rawId = invokeNoArg(event, "getNamespacedID");
                if (rawId != null) iaId = String.valueOf(rawId);
            } catch (Throwable ignored) {}
            if (iaId == null || iaId.isBlank() || "null".equals(iaId)) {
                iaId = manager.resolveCustomFurnitureId(furEnt);
            }

            BastionHardwareType hw = BastionHardwareType.fromItemsAdderId(iaId);
            if (hw == null) hw = manager.readHardwareType(player.getInventory().getItemInMainHand());
            if (hw == null) hw = manager.readHardwareType(player.getInventory().getItemInOffHand());

            Location loc = resolveIaEventLocation(event, player);
            if (loc == null) return;

            boolean isScifi = iaId != null && iaId.toLowerCase(java.util.Locale.ROOT).startsWith("elitecreatures:scifi_");
            if (hw == null) {
                if (isScifi) {
                    snapFurnitureOrthogonal(event, player, loc);
                }
                return;
            }

            GuildBastion bastion = manager.getBastionAt(loc);
            if (hw.getRole() == BastionHardwareType.Role.RAID_DEPLOYABLE) {
                ItemStack hand = manager.readHardwareType(player.getInventory().getItemInMainHand()) == hw
                        ? player.getInventory().getItemInMainHand()
                        : player.getInventory().getItemInOffHand();
                if (!manager.placeRaidDeployable(player, bastion, loc, hw, hand)) {
                    manager.removeFurnitureAndBlock(loc);
                    if (player.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                        BastionManager.giveOrDropStack(player, hw == BastionHardwareType.AEGIS_SHIELD
                                ? manager.buildAegisShieldWithDurability(manager.readShieldDurability(hand))
                                : manager.buildHardwareItem(hw, 1));
                    }
                    return;
                }
                snapFurnitureOrthogonal(event, player, loc);
                return;
            }

            if (!handlePlaceHardware(player, bastion, loc, hw)) {
                manager.removeFurnitureAndBlock(loc);
                if (player.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                    BastionManager.giveOrDropStack(player, manager.buildHardwareItem(hw, 1));
                }
                return;
            }
            snapFurnitureOrthogonal(event, player, loc);
            if (hw.isCable()) {
                clearCableBarrierLater(loc);
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[Bastions] Error processing furniture placement: " + t.getMessage());
        }
    }

    private void clearCableBarrierLater(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        Block b = loc.getBlock();
        if (b.getType() == Material.BARRIER) {
            b.setType(Material.AIR, false);
        }
        if (plugin != null && plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (b.getChunk().isLoaded() && b.getType() == Material.BARRIER) {
                    b.setType(Material.AIR, false);
                }
            }, 2L);
        }
    }

    private boolean handlePlaceHardware(Player player, GuildBastion bastion, Location loc, BastionHardwareType hw) {
        if (bastion == null) {
            if (!player.hasPermission("dcessentials.admin")) {
                DCMessage.sendError(player, hw.getShortName() + " must be placed inside your Guild Bastion!");
                return false;
            }
            return true;
        }
        if (!bastion.isTestBastion() && !GuildsHook.isPlayerInBastionGuild(player, bastion.getGuildId())
                && !player.hasPermission("dcessentials.admin")) {
            DCMessage.sendError(player, "Only defending Guild members can deploy " + hw.getShortName() + " here!");
            return false;
        }
        if (hw.getRole() == BastionHardwareType.Role.EXTRACTOR
                && bastion.countNodes(BastionHardwareType.Role.EXTRACTOR) >= bastion.getCoreSpec().getMaxExtractors()) {
            DCMessage.sendWarning(player, "Core Lv." + bastion.getCoreLevel() + " Extractor limit ("
                    + bastion.getCoreSpec().getMaxExtractors() + ") reached! Extra pods stay unpowered until upgraded.");
        }
        if (hw.getRole() == BastionHardwareType.Role.TURRET
                && bastion.countNodes(BastionHardwareType.Role.TURRET) >= bastion.getCoreSpec().getMaxTurrets()) {
            DCMessage.sendWarning(player, "Core Lv." + bastion.getCoreLevel() + " Turret limit ("
                    + bastion.getCoreSpec().getMaxTurrets() + ") reached!");
        }

        if (bastion.isCoreBlock(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ())) {
            DCMessage.sendError(player, "Cannot place " + hw.getShortName() + " directly inside the Guild Core! Place orthogonally adjacent instead.");
            return false;
        }

        // Ensure all physical furniture nodes in loaded chunks are registered before resolving power graph
        manager.syncLoadedHardwareNodes(bastion, true);

        BastionNode existing = bastion.getNodeAt(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        BastionNode placedNode;
        float cardinalYaw = BastionManager.snapCardinalYawStatic(player.getLocation().getYaw());
        if (existing != null) {
            if (existing.getType() == hw) {
                placedNode = existing;
                placedNode.setYaw(cardinalYaw);
            } else {
                bastion.removeNodeAt(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
                manager.getHologramService().removeNodeHologram(existing);
                placedNode = new BastionNode(
                        UUID.randomUUID(), bastion.getId(), hw, loc.getWorld().getName(),
                        loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(),
                        hw.getNodeHp(), hw.getNodeHp(), false, 0.0, 0, 0, cardinalYaw
                );
                bastion.putNode(placedNode);
            }
        } else {
            placedNode = new BastionNode(
                    UUID.randomUUID(), bastion.getId(), hw, loc.getWorld().getName(),
                    loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(),
                    hw.getNodeHp(), hw.getNodeHp(), false, 0.0, 0, 0, cardinalYaw
            );
            bastion.putNode(placedNode);
        }

        var net = manager.recalculateGrid(bastion);
        manager.saveBastion(bastion, false);
        manager.getHologramService().refreshBastion(bastion, manager.isSiegeOpen());

        if (hw.isCable() || hw.isExtractor() || hw.isTurret()) {
            int neighbors = manager.renderPlacementFeedbackWithStub(bastion, player, placedNode);
            if (placedNode.isNeedsRepeater()) {
                player.sendActionBar(ColorUtil.toComponent("&#EF4444✖ Signal Weak (>10 cables)! &7Place a Flex Repeater to continue."));
                player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.7f);
            } else if (placedNode.isPowered()) {
                if (hw.isRepeater()) {
                    player.sendActionBar(ColorUtil.toComponent("&#34D399⚡ Flex Repeater Boosted! &7Range reset (+10 cables)."));
                } else {
                    player.sendActionBar(ColorUtil.toComponent("&#34D399⚡ Connected to Core! &8| &f"
                            + net.poweredExtractors() + "/" + net.maxExtractors() + " Extractors &8| &f"
                            + net.poweredTurrets() + "/" + net.maxTurrets() + " Turrets"));
                }
                player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.65f, 1.45f);
            } else if (neighbors > 0) {
                if (net.repeaterBlockedCables() > 0) {
                    player.sendActionBar(ColorUtil.toComponent("&#EF4444✖ Signal Blocked (>10 cables)! &7Insert a Flex Repeater along line."));
                    player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.75f);
                } else {
                    player.sendActionBar(ColorUtil.toComponent("&#FBBF24⚡ Linked (&f" + neighbors
                            + "&#FBBF24) — &#FDE047Wire orthogonally to Guild Core!"));
                    player.playSound(loc, Sound.BLOCK_COPPER_PLACE, 0.75f, 1.15f);
                }
            } else {
                player.sendActionBar(ColorUtil.toComponent("&#EF4444✖ Not Connected! &7Touch a Core/cable face directly (no diagonals)."));
                player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.75f);
            }
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // Normal Pickaxes, Vanilla TNT, Breach Charges & Node Destruction
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        GuildBastion bastion = manager.getBastionAt(block.getLocation());
        if (bastion == null) return;

        int bx = block.getX(), by = block.getY(), bz = block.getZ();

        // Direct hit on the exact Core block only (never lock surrounding blocks!)
        if (bastion.isCoreBlock(bx, by, bz)) {
            event.setCancelled(true);
            if (manager.canRaidBastion(player, bastion)) {
                handleSwingOnCore(player, bastion);
            } else {
                DCMessage.sendInfo(player, "Guild Core Lv." + bastion.getCoreLevel()
                        + " cannot be mined — manage via /guild or /siege movecore.");
            }
            return;
        }

        // Deployed Siege Tool (Siege Turret, Reusable Aegis Shield, EMP Beacon)
        RaidDeployable dep = manager.getDeployableAt(block.getWorld().getName(), bx, by, bz);
        if (dep != null) {
            event.setCancelled(true);
            if (dep.getType() == BastionHardwareType.AEGIS_SHIELD
                    && (player.getUniqueId().equals(dep.getOwnerUuid()) || player.hasPermission("dcessentials.admin"))) {
                manager.pickupAegisShield(player, dep);
            } else if (!manager.isHostileToBastion(player, bastion) || player.hasPermission("dcessentials.admin")) {
                handleSwingOnDeployable(player, dep);
            } else {
                DCMessage.sendError(player, "Only the shield owner (" + dep.getOwnerName() + ") or defending Guild can destroy this deployable!");
            }
            return;
        }

        // Direct hit on placed Bastion Hardware node
        BastionNode node = bastion.getNodeAt(bx, by, bz);
        if (node != null) {
            event.setCancelled(true);
            if (manager.canRaidBastion(player, bastion)) {
                handleSwingOnNode(player, bastion, node);
            } else if (GuildsHook.isPlayerInBastionGuild(player, bastion.getGuildId()) || player.hasPermission("dcessentials.admin")) {
                manager.markRecentlyRemoved(block.getWorld(), bx, by, bz);
                bastion.removeNodeAt(bx, by, bz);
                manager.getHologramService().removeNodeHologram(node);
                manager.removeFurnitureAndBlock(block.getLocation());
                manager.recalculateGrid(bastion);
                manager.saveBastion(bastion, false);
                manager.getHologramService().refreshBastion(bastion, manager.isSiegeOpen());
                manager.renderGuidedParticlesWithStub(bastion, player);
                if (player.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                    ItemStack refund = manager.buildHardwareItem(node.getType(), 1);
                    player.getWorld().dropItemNaturally(block.getLocation(), refund);
                }
            } else {
                DCMessage.sendError(player, "Only defending Guild members can remove Bastion hardware outside Sieges!");
            }
            return;
        }

        // Regular blocks during open Siege (override GP protection so normal pickaxes break walls!)
        if (manager.canRaidBastion(player, bastion)) {
            Material type = block.getType();
            if (type == Material.BEDROCK || by < bastion.getCoreY() - 8) {
                event.setCancelled(true);
                return;
            }
            int hitsRequired = getWallHitsRequired(type);
            if (hitsRequired > 1) {
                String key = BastionNode.posKey(bx, by, bz);
                int cur = bastion.getBlockDamageMap().merge(key, 1, Integer::sum);
                if (cur < hitsRequired) {
                    event.setCancelled(true);
                    player.playSound(block.getLocation(), Sound.BLOCK_STONE_HIT, 0.8f, 0.85f);
                    player.sendActionBar(ColorUtil.toComponent("&#FBBF24⛏ Wall Breach: &f" + cur + "/" + hitsRequired));
                    return;
                }
                bastion.getBlockDamageMap().remove(key);
            }
            event.setCancelled(false);
        }
    }

    private void onIaFurnitureBreak(Event event) {
        try {
            Object pObj = invokeNoArg(event, "getPlayer");
            if (!(pObj instanceof Player player)) return;
            Location loc = resolveIaEventLocation(event, player);
            if (loc == null) return;

            GuildBastion bastion = manager.getBastionAt(loc);
            if (bastion == null) return;

            Entity furEnt = resolveIaFurnitureEntity(event);
            String iaId = null;
            try {
                Object rawId = invokeNoArg(event, "getNamespacedID");
                if (rawId != null) iaId = String.valueOf(rawId);
            } catch (Throwable ignored) {}
            if (iaId == null || iaId.isBlank() || "null".equals(iaId)) {
                iaId = manager.resolveCustomFurnitureId(furEnt);
            }

            int bx = loc.getBlockX(), by = loc.getBlockY(), bz = loc.getBlockZ();
            boolean isCoreTarget = (furEnt != null && manager.isCoreFurnitureEntity(bastion, furEnt))
                    || (BastionManager.CORE_ITEMSADDER_ID.equalsIgnoreCase(iaId) && bastion.isCoreBlock(bx, by, bz));
            if (isCoreTarget) {
                if (event instanceof Cancellable c) c.setCancelled(true);
                if (manager.canRaidBastion(player, bastion)) {
                    handleSwingOnCore(player, bastion);
                } else {
                    DCMessage.sendInfo(player, "Guild Core Lv." + bastion.getCoreLevel()
                            + " is undestructable outside Sieges — use /siege movecore to relocate.");
                }
                return;
            }

            RaidDeployable dep = manager.getDeployableAt(loc.getWorld().getName(), bx, by, bz);
            if (dep == null) dep = manager.findDeployableNear(loc, 0.9);
            if (dep != null) {
                if (event instanceof Cancellable c) c.setCancelled(true);
                if (dep.getType() == BastionHardwareType.AEGIS_SHIELD
                        && (player.getUniqueId().equals(dep.getOwnerUuid()) || player.hasPermission("dcessentials.admin"))) {
                    manager.pickupAegisShield(player, dep);
                } else if (!manager.isHostileToBastion(player, bastion) || player.hasPermission("dcessentials.admin")) {
                    handleSwingOnDeployable(player, dep);
                } else {
                    DCMessage.sendError(player, "Only the owner or Bastion defenders can dismantle this deployable!");
                }
                return;
            }

            BastionNode node = bastion.getNodeAt(bx, by, bz);
            if (node == null) node = findNearbyNode(bastion, loc, 0.95);
            if (node != null) {
                if (event instanceof Cancellable c) c.setCancelled(true);
                if (manager.canRaidBastion(player, bastion)) {
                    handleSwingOnNode(player, bastion, node);
                } else if (GuildsHook.isPlayerInBastionGuild(player, bastion.getGuildId()) || player.hasPermission("dcessentials.admin")) {
                    manager.markRecentlyRemoved(loc.getWorld(), node.getX(), node.getY(), node.getZ());
                    bastion.removeNodeAt(node.getX(), node.getY(), node.getZ());
                    manager.getHologramService().removeNodeHologram(node);
                    manager.removeFurnitureAndBlock(node.toLocation());
                    manager.recalculateGrid(bastion);
                    manager.saveBastion(bastion, false);
                    manager.getHologramService().refreshBastion(bastion, manager.isSiegeOpen());
                    manager.renderGuidedParticlesWithStub(bastion, player);
                    if (player.getGameMode() != org.bukkit.GameMode.CREATIVE) {
                        loc.getWorld().dropItemNaturally(loc, manager.buildHardwareItem(node.getType(), 1));
                    }
                } else {
                    DCMessage.sendError(player, "Only defending Guild members can remove Bastion hardware outside Sieges!");
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("[Bastions] Error processing furniture break: " + t.getMessage());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onEntityExplode(EntityExplodeEvent event) {
        Location center = event.getLocation();
        GuildBastion bastion = manager.getBastionAt(center);
        Player sourcePlayer = (event.getEntity() instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) ? p : null;
        boolean adminBypass = sourcePlayer != null && manager.isAdminTestRaider(sourcePlayer);
        if (bastion != null && manager.isSiegeOpen() && (!bastion.isRebuilding() || adminBypass)) {
            boolean breach = event.getEntity().getScoreboardTags().contains(BREACH_CHARGE_TAG);
            applyBastionExplosion(bastion, center, breach ? 4.5 : 3.4, breach ? 450.0 : 180.0, breach ? 4 : 2, sourcePlayer);
            event.blockList().clear(); // Our custom blast loop already handled Bastion walls safely!
            return;
        }
        pruneProtectedBastionBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBlockExplode(BlockExplodeEvent event) {
        Location center = event.getBlock().getLocation();
        GuildBastion bastion = manager.getBastionAt(center);
        if (bastion != null && manager.isSiegeOpen() && !bastion.isRebuilding()) {
            applyBastionExplosion(bastion, center, 3.4, 175.0, 2, null);
            event.blockList().clear();
            return;
        }
        pruneProtectedBastionBlocks(event.blockList());
    }

    private void pruneProtectedBastionBlocks(List<Block> blocks) {
        if (blocks == null || blocks.isEmpty()) return;
        blocks.removeIf(b -> {
            GuildBastion at = manager.getBastionAt(b.getLocation());
            if (at == null) return false;
            if (!manager.isSiegeOpen() || at.isRebuilding()) return true;
            return at.isCoreBlock(b.getX(), b.getY(), b.getZ()) || b.getY() < at.getCoreY() - 5;
        });
    }

    private void applyBastionExplosion(
            GuildBastion bastion,
            Location center,
            double radius,
            double coreNodeDamage,
            int wallHitPower,
            Player sourcePlayer
    ) {
        World w = center.getWorld();
        if (w == null) return;

        Location coreLoc = bastion.getCoreCenterLocation();
        if (coreLoc != null && coreLoc.getWorld().equals(w) && coreLoc.distanceSquared(center) <= (radius + 1.5) * (radius + 1.5)) {
            manager.damageCore(bastion, sourcePlayer, coreNodeDamage);
        }

        int rCeil = (int) Math.ceil(radius);
        int cx = center.getBlockX(), cy = center.getBlockY(), cz = center.getBlockZ();
        double rSq = radius * radius;

        for (int dx = -rCeil; dx <= rCeil; dx++) {
            for (int dy = -rCeil; dy <= rCeil; dy++) {
                for (int dz = -rCeil; dz <= rCeil; dz++) {
                    if ((dx * dx) + (dy * dy) + (dz * dz) > rSq) continue;
                    int x = cx + dx, y = cy + dy, z = cz + dz;
                    if (y < bastion.getCoreY() - 5 || y < w.getMinHeight() + 1) continue;

                    Block b = w.getBlockAt(x, y, z);
                    if (!bastion.contains(b.getLocation())) continue;
                    if (bastion.isCoreBlock(x, y, z)) continue;

                    BastionNode node = bastion.getNodeAt(x, y, z);
                    if (node != null) {
                        manager.damageNode(bastion, node, sourcePlayer, coreNodeDamage);
                        continue;
                    }

                    Material m = b.getType();
                    if (m.isAir() || m == Material.BEDROCK || m == Material.WATER || m == Material.LAVA) continue;

                    int needed = getWallHitsRequired(m);
                    if (needed <= wallHitPower) {
                        b.setType(Material.AIR, true);
                    } else {
                        String key = BastionNode.posKey(x, y, z);
                        int next = bastion.getBlockDamageMap().merge(key, wallHitPower, Integer::sum);
                        if (next >= needed) {
                            bastion.getBlockDamageMap().remove(key);
                            b.setType(Material.AIR, true);
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Direct Interaction, Entity Hits & Sentinel Drop Suppression
    // -------------------------------------------------------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        BastionHardwareType heldHw = manager.readHardwareType(hand);

        // 1. Aegis Shield Active Keystone Tesseract Recharge (Right-Click air or Shift+Right-Click anywhere)
        if (heldHw == BastionHardwareType.AEGIS_SHIELD
                && (event.getAction() == Action.RIGHT_CLICK_AIR
                || (event.getAction() == Action.RIGHT_CLICK_BLOCK && player.isSneaking()))) {
            event.setCancelled(true);
            manager.rechargeAegisShieldFromKeystone(player, hand);
            return;
        }

        Block block = event.getClickedBlock();
        if (block == null) return;

        GuildBastion bastion = manager.getBastionAt(block.getLocation());

        // Prevent deploying Siege Gear cleanly before IA consumes item if outside active hostile Bastion
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && heldHw != null
                && heldHw.getRole() == BastionHardwareType.Role.RAID_DEPLOYABLE) {
            if (bastion == null || !manager.canRaidBastion(player, bastion)) {
                event.setCancelled(true);
                DCMessage.sendError(player, heldHw.getShortName()
                        + " can only be deployed inside an active hostile Siege Bastion"
                        + (heldHw == BastionHardwareType.AEGIS_SHIELD ? " (Shift+Right-Click in hand to recharge via Keystone)." : "!"));
                return;
            }
        }

        if (bastion == null) return;

        int bx = block.getX(), by = block.getY(), bz = block.getZ();

        if (event.getAction() == Action.LEFT_CLICK_BLOCK) {
            RaidDeployable dep = manager.getDeployableAt(block.getWorld().getName(), bx, by, bz);
            if (dep != null) {
                event.setCancelled(true);
                if (dep.getType() == BastionHardwareType.AEGIS_SHIELD
                        && (player.getUniqueId().equals(dep.getOwnerUuid()) || player.hasPermission("dcessentials.admin"))) {
                    manager.pickupAegisShield(player, dep);
                } else if (!manager.isHostileToBastion(player, bastion) || player.hasPermission("dcessentials.admin")) {
                    handleSwingOnDeployable(player, dep);
                }
                return;
            }

            if (manager.canRaidBastion(player, bastion)) {
                if (bastion.isCoreBlock(bx, by, bz)) {
                    event.setCancelled(true);
                    handleSwingOnCore(player, bastion);
                    return;
                }
                BastionNode node = bastion.getNodeAt(bx, by, bz);
                if (node != null) {
                    event.setCancelled(true);
                    handleSwingOnNode(player, bastion, node);
                }
            }
            return;
        }

        if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            RaidDeployable dep = manager.getDeployableAt(block.getWorld().getName(), bx, by, bz);
            if (dep != null && dep.getType() == BastionHardwareType.AEGIS_SHIELD && player.isSneaking()) {
                event.setCancelled(true);
                if (player.getUniqueId().equals(dep.getOwnerUuid()) || player.hasPermission("dcessentials.admin")) {
                    manager.pickupAegisShield(player, dep);
                } else {
                    DCMessage.sendError(player, "Only " + dep.getOwnerName() + " can reclaim this Aegis Shield!");
                }
                return;
            }

            boolean authorized = !manager.isHostileToBastion(player, bastion) || player.hasPermission("dcessentials.admin");
            if (!authorized) return;

            if (bastion.isCoreBlock(bx, by, bz)) {
                event.setCancelled(true);
                handleCoreRightClick(player, bastion);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Entity clicked = event.getRightClicked();
        GuildBastion bastion = manager.getBastionAt(clicked.getLocation());
        if (bastion == null) return;

        Player player = event.getPlayer();
        RaidDeployable dep = manager.findDeployableNear(clicked.getLocation(), 0.95);
        if (dep != null && dep.getType() == BastionHardwareType.AEGIS_SHIELD && player.isSneaking()) {
            event.setCancelled(true);
            if (player.getUniqueId().equals(dep.getOwnerUuid()) || player.hasPermission("dcessentials.admin")) {
                manager.pickupAegisShield(player, dep);
            } else {
                DCMessage.sendError(player, "Only " + dep.getOwnerName() + " can reclaim this Aegis Shield!");
            }
            return;
        }

        if (!manager.isCoreFurnitureEntity(bastion, clicked)) return;

        event.setCancelled(true);
        boolean authorized = !manager.isHostileToBastion(player, bastion) || player.hasPermission("dcessentials.admin");
        if (authorized) {
            handleCoreRightClick(player, bastion);
        }
    }

    private void handleCoreRightClick(Player player, GuildBastion bastion) {
        long now = System.currentTimeMillis();
        Long last = coreInteractCooldowns.get(player.getUniqueId());
        if (last != null && now - last < 350L) return;
        coreInteractCooldowns.put(player.getUniqueId(), now);

        manager.syncLoadedHardwareNodes(bastion, true);
        var net = manager.recalculateGrid(bastion);
        manager.renderGuidedParticlesWithStub(bastion, player);
        DCMessage.sendInfo(player, "Core Lv." + bastion.getCoreLevel() + " Grid: &#FFFFFF"
                + net.poweredExtractors() + "/" + net.maxExtractors() + " Extractors &8| &#FFFFFF"
                + net.poweredTurrets() + "/" + net.maxTurrets() + " Turrets Online");
        GuildHubGUI.open(player, 1);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Entity victim = event.getEntity();
        if (victim instanceof Player) return;
        GuildBastion bastion = manager.getBastionAt(victim.getLocation());
        if (bastion == null) return;

        Player attacker = (event.getDamager() instanceof Player p) ? p
                : ((event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player ps) ? ps : null);

        // Strictly protect ONLY the exact Guild Core furniture entity itself
        if (manager.isCoreFurnitureEntity(bastion, victim)) {
            event.setCancelled(true);
            if (attacker != null) {
                if (manager.canRaidBastion(attacker, bastion)) {
                    handleSwingOnCore(attacker, bastion);
                } else {
                    DCMessage.sendInfo(attacker, "Guild Core Lv." + bastion.getCoreLevel()
                            + " is protected — manage via /guild or /siege movecore.");
                }
            }
            return;
        }

        // Deployed Raid Deployables (Siege Turret, Aegis Shield, EMP Beacon)
        RaidDeployable dep = manager.findDeployableNear(victim.getLocation(), 0.95);
        if (dep != null) {
            event.setCancelled(true);
            if (attacker == null) return;
            if (dep.getType() == BastionHardwareType.AEGIS_SHIELD
                    && (attacker.getUniqueId().equals(dep.getOwnerUuid()) || attacker.hasPermission("dcessentials.admin"))) {
                manager.pickupAegisShield(attacker, dep);
            } else if (!manager.isHostileToBastion(attacker, bastion) || attacker.hasPermission("dcessentials.admin")) {
                handleSwingOnDeployable(attacker, dep);
            } else {
                DCMessage.sendInfo(attacker, "Allied " + dep.getType().getShortName() + " (" + dep.getOwnerName() + ")");
            }
            return;
        }

        BastionNode near = findNearbyNode(bastion, victim.getLocation(), 0.95);
        if (near != null) {
            if (attacker != null && manager.canRaidBastion(attacker, bastion)) {
                event.setCancelled(true);
                handleSwingOnNode(attacker, bastion, near);
                return;
            }
            boolean authorized = attacker != null
                    && (GuildsHook.isPlayerInBastionGuild(attacker, bastion.getGuildId()) || attacker.hasPermission("dcessentials.admin"));
            if (!authorized) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity().getShooter() instanceof Player shooter)) return;
        Location hitLoc = event.getHitEntity() != null
                ? event.getHitEntity().getLocation()
                : (event.getHitBlock() != null ? event.getHitBlock().getLocation() : event.getEntity().getLocation());
        if (hitLoc == null) return;

        GuildBastion bastion = manager.getBastionAt(hitLoc);
        if (bastion == null) return;

        boolean isCoreHit = (event.getHitEntity() != null && manager.isCoreFurnitureEntity(bastion, event.getHitEntity()))
                || (event.getHitBlock() != null && bastion.isCoreBlock(event.getHitBlock().getX(), event.getHitBlock().getY(), event.getHitBlock().getZ()));
        if (isCoreHit && manager.canRaidBastion(shooter, bastion)) {
            SiegeHit hit = computeSiegeAttackResult(shooter, true,
                    bastion.getMaxCoreHp() > 0 ? bastion.getCoreHp() / bastion.getMaxCoreHp() : 1.0, true);
            manager.damageCore(bastion, shooter, hit.damage(), hit.tagSuffix());
            event.getEntity().remove();
            return;
        }

        BastionNode node = event.getHitBlock() != null
                ? bastion.getNodeAt(event.getHitBlock().getX(), event.getHitBlock().getY(), event.getHitBlock().getZ())
                : findNearbyNode(bastion, hitLoc, 0.95);
        if (node != null && manager.canRaidBastion(shooter, bastion)) {
            double hpRatio = node.getMaxHp() > 0 ? node.getHp() / node.getMaxHp() : 1.0;
            SiegeHit hit = computeSiegeAttackResult(shooter, false, hpRatio, true);
            manager.damageNode(bastion, node, shooter, hit.damage() * 1.35, hit.tagSuffix());
            event.getEntity().remove();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent event) {
        Location loc = event.getEntity().getLocation();
        GuildBastion bastion = manager.getBastionAt(loc);
        if (bastion == null) return;

        if (manager.isCoreFurnitureEntity(bastion, event.getEntity())) {
            event.setCancelled(true);
            return;
        }
        BastionNode near = findNearbyNode(bastion, loc, 0.95);
        if (near == null) return;

        if (event instanceof HangingBreakByEntityEvent byEnt && byEnt.getRemover() instanceof Player remover) {
            if (manager.canRaidBastion(remover, bastion)
                    || GuildsHook.isPlayerInBastionGuild(remover, bastion.getGuildId())
                    || remover.hasPermission("dcessentials.admin")) {
                return;
            }
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (pistonTouchesProtectedBastion(event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (pistonTouchesProtectedBastion(event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }

    private boolean pistonTouchesProtectedBastion(List<Block> blocks, org.bukkit.block.BlockFace dir) {
        for (Block b : blocks) {
            for (Block target : new Block[]{b, b.getRelative(dir)}) {
                GuildBastion bastion = manager.getBastionAt(target.getLocation());
                if (bastion == null) continue;
                if (bastion.isCoreBlock(target.getX(), target.getY(), target.getZ())
                        || bastion.getNodeAt(target.getX(), target.getY(), target.getZ()) != null) {
                    return true;
                }
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLiquidFlow(BlockFromToEvent event) {
        Block to = event.getToBlock();
        GuildBastion bastion = manager.getBastionAt(to.getLocation());
        if (bastion == null) return;
        if (bastion.isCoreBlock(to.getX(), to.getY(), to.getZ())
                || bastion.getNodeAt(to.getX(), to.getY(), to.getZ()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onSentinelDeath(EntityDeathEvent event) {
        if (event.getEntity().getScoreboardTags().contains(CoreDefenseService.SENTINEL_TAG)) {
            event.getDrops().clear();
            event.setDroppedExp(0);
        }
    }

    // -------------------------------------------------------------------------
    // Combat Scaling (Enchants, Weapon Attributes, & All DCE Stats)
    // -------------------------------------------------------------------------

    private record SiegeHit(double damage, String tagSuffix) {}

    private void handleSwingOnCore(Player player, GuildBastion bastion) {
        if (!checkSwingRateLimit(player)) return;
        double hpRatio = bastion.getMaxCoreHp() > 0 ? bastion.getCoreHp() / bastion.getMaxCoreHp() : 1.0;
        SiegeHit hit = computeSiegeAttackResult(player, true, hpRatio, false);
        manager.damageCore(bastion, player, hit.damage(), hit.tagSuffix());
        applySiegeCleaveSplash(player, bastion, bastion.getCoreCenterLocation(), hit.damage(), null);
    }

    private void handleSwingOnNode(Player player, GuildBastion bastion, BastionNode node) {
        if (!checkSwingRateLimit(player)) return;
        double hpRatio = node.getMaxHp() > 0 ? node.getHp() / node.getMaxHp() : 1.0;
        SiegeHit hit = computeSiegeAttackResult(player, false, hpRatio, false);
        double nodeDmg = hit.damage() * 1.5;
        manager.damageNode(bastion, node, player, nodeDmg, hit.tagSuffix());
        applySiegeCleaveSplash(player, bastion, node.toCenterLocation(), nodeDmg, node.getPosKey());
    }

    private void handleSwingOnDeployable(Player player, RaidDeployable dep) {
        if (!checkSwingRateLimit(player)) return;
        double hpRatio = dep.getMaxHp() > 0 ? dep.getHp() / dep.getMaxHp() : 1.0;
        SiegeHit hit = computeSiegeAttackResult(player, false, hpRatio, false);
        manager.damageRaidDeployable(dep, player, hit.damage() * 1.4);
    }

    private void applySiegeCleaveSplash(Player attacker, GuildBastion bastion, Location origin, double mainDmg, String excludePosKey) {
        if (attacker == null || bastion == null || origin == null || origin.getWorld() == null) return;
        var itemMod = plugin.getItemModule();
        if (itemMod == null || itemMod.getStatAggregator() == null) return;
        PlayerStatSnapshot snap = itemMod.getStatAggregator().getSnapshot(attacker);
        double cleave = snap != null ? Math.min(100.0, snap.get(ItemStat.CLEAVE)) : 0.0;
        if (cleave <= 0.0) return;

        double splashDmg = mainDmg * Math.min(0.65, cleave / 150.0);
        if (splashDmg < 1.0) return;
        for (BastionNode other : List.copyOf(bastion.getNodes())) {
            if (other.getType().isCable()) continue;
            if (excludePosKey != null && excludePosKey.equals(other.getPosKey())) continue;
            Location nLoc = other.toCenterLocation();
            if (nLoc != null && nLoc.getWorld().equals(origin.getWorld()) && nLoc.distanceSquared(origin) <= 6.25) {
                manager.damageNode(bastion, other, attacker, splashDmg, "&#F97316⚔ Cleave");
            }
        }
    }

    private boolean checkSwingRateLimit(Player player) {
        long now = System.currentTimeMillis();
        Long last = swingCooldowns.get(player.getUniqueId());
        if (last != null && now - last < 360L) return false;
        swingCooldowns.put(player.getUniqueId(), now);
        return true;
    }

    private SiegeHit computeSiegeAttackResult(Player player, boolean isCoreTarget, double targetHpRatio, boolean ranged) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        String mat = hand.getType().name();
        double tierBase = 14.0;
        if (mat.contains("NETHERITE_")) tierBase = 30.0;
        else if (mat.contains("DIAMOND_")) tierBase = 24.0;
        else if (mat.contains("MACE")) tierBase = 34.0;
        else if (mat.contains("IRON_")) tierBase = 18.0;

        AttributeInstance attr = player.getAttribute(Attribute.ATTACK_DAMAGE);
        double attrDmg = attr != null ? attr.getValue() * 3.0 : tierBase;
        double dmg = ranged ? Math.max(22.0, tierBase) : Math.max(tierBase, attrDmg);

        // Vanilla Enchants (Sharpness, Efficiency, Breach, Smite, Power)
        int sharp = getEnchantLvl(hand, "sharpness");
        if (sharp > 0) {
            dmg *= (1.0 + sharp * 0.18); // Sharp V = +90%, Sharp VI = +108%
        }
        int eff = getEnchantLvl(hand, "efficiency");
        if (eff > 0 && (mat.contains("_PICKAXE") || mat.contains("_AXE"))) {
            dmg *= (1.0 + eff * 0.10);
        }
        int breach = getEnchantLvl(hand, "breach");
        if (breach > 0) {
            dmg *= (1.0 + breach * 0.22);
        }
        int smite = getEnchantLvl(hand, "smite");
        if (smite > 0) {
            dmg *= (1.0 + smite * 0.08);
        }
        if (ranged) {
            int power = getEnchantLvl(hand, "power");
            if (power > 0) dmg *= (1.0 + power * 0.18);
        }

        // Potion effects (Strength & Haste)
        PotionEffect strEff = player.getPotionEffect(PotionEffectType.STRENGTH);
        if (strEff != null) {
            dmg *= (1.0 + (strEff.getAmplifier() + 1) * 0.20);
        }
        PotionEffect hasteEff = player.getPotionEffect(PotionEffectType.HASTE);
        if (hasteEff != null) {
            dmg *= (1.0 + (hasteEff.getAmplifier() + 1) * 0.10);
        }

        // Full DCE Stats + Active Pets scaling
        StringBuilder tags = new StringBuilder();
        var itemMod = plugin.getItemModule();
        if (itemMod != null && itemMod.getStatAggregator() != null) {
            PlayerStatSnapshot snap = itemMod.getStatAggregator().getSnapshot(player);
            if (snap != null && snap.hasAnyStats()) {
                long now = System.currentTimeMillis();

                double resCadence = snap.get(ItemStat.RESONANCE);
                if (resCadence > 0.0) {
                    long[] rArr = siegeResonanceMap.computeIfAbsent(player.getUniqueId(), k -> new long[]{0L, 0L});
                    int needed = Math.max(2, (int) Math.round(resCadence));
                    rArr[1] = (now - rArr[0] <= 1800L) ? Math.min(needed, rArr[1] + 1) : 1;
                    rArr[0] = now;
                    if (rArr[1] >= needed) {
                        rArr[1] = 0;
                        dmg *= 1.35;
                        tags.append("&#84E2CD🎶");
                        player.getWorld().spawnParticle(Particle.SONIC_BOOM, player.getLocation().add(0, 1.2, 0), 1);
                    }
                }

                double surgeCap = snap.get(ItemStat.SURGE);
                if (surgeCap > 0.0) {
                    double bonus = StatCombatEngine.computeSurgeBonus(siegeSurgeMap, player.getUniqueId(), surgeCap, now);
                    if (bonus > 0.0) {
                        dmg *= (1.0 + bonus / 100.0);
                        tags.append("&#FCD34D⚡");
                    }
                }

                double catalyst = snap.get(ItemStat.CATALYST);
                if (catalyst > 0.0) {
                    var catData = StatCombatEngine.calculateCatalyst(player, catalyst);
                    if (catData.multiplier > 1.0 || catData.flatWeaknessOffset > 0.0) {
                        dmg = (dmg + catData.flatWeaknessOffset * 2.0) * catData.multiplier;
                        tags.append("&#A855F7🔮");
                    }
                }

                double execute = Math.min(50.0, snap.get(ItemStat.EXECUTE));
                if (execute > 0.0) {
                    if (targetHpRatio <= 0.35) {
                        dmg *= (1.0 + execute / 100.0);
                        tags.append("&#EF4444💀");
                    }
                    double maxHp = player.getAttribute(Attribute.MAX_HEALTH) != null
                            ? player.getAttribute(Attribute.MAX_HEALTH).getValue() : 20.0;
                    if (player.getHealth() / Math.max(1.0, maxHp) <= 0.30) {
                        dmg *= 1.35;
                    }
                }

                double cleave = Math.min(100.0, snap.get(ItemStat.CLEAVE));
                if (cleave > 0.0) {
                    dmg *= (1.0 + cleave / 200.0);
                }

                double stasis = Math.min(75.0, snap.get(ItemStat.STASIS));
                if (stasis > 0.0) {
                    dmg *= (1.0 + stasis / 250.0);
                }
            }
        }

        var petMgr = plugin.getPetManager();
        if (petMgr != null && isCoreTarget) {
            double bossPct = petMgr.getActivePerkValue(player, PetPerkEffectType.BOSS_SLAYER_DAMAGE);
            if (bossPct > 0.0) {
                dmg *= (1.0 + Math.min(60.0, bossPct) / 200.0);
            }
        }

        return new SiegeHit(Math.max(1.0, dmg), tags.toString());
    }

    private int getEnchantLvl(ItemStack stack, String minecraftKey) {
        if (stack == null || !stack.hasItemMeta()) return 0;
        Enchantment ench = org.bukkit.Registry.ENCHANTMENT.get(org.bukkit.NamespacedKey.minecraft(minecraftKey));
        if (ench == null) return 0;
        return stack.getItemMeta().getEnchantLevel(ench);
    }

    private int getWallHitsRequired(Material m) {
        return switch (m) {
            case OBSIDIAN, CRYING_OBSIDIAN, REINFORCED_DEEPSLATE, NETHERITE_BLOCK, ANCIENT_DEBRIS -> 4;
            case IRON_BLOCK, IRON_DOOR, COPPER_BLOCK, CUT_COPPER, WAXED_COPPER_BLOCK, BARRIER -> 2;
            default -> 1;
        };
    }

    private BastionNode findNearbyNode(GuildBastion bastion, Location loc, double radius) {
        if (bastion == null || loc == null || loc.getWorld() == null) return null;
        int bx = loc.getBlockX(), by = loc.getBlockY(), bz = loc.getBlockZ();
        for (BastionNode exactCol : bastion.getNodes()) {
            if (!exactCol.getWorldName().equalsIgnoreCase(loc.getWorld().getName())) continue;
            if (exactCol.getX() == bx && exactCol.getZ() == bz && Math.abs(exactCol.getY() - by) <= 2) {
                return exactCol;
            }
        }
        double rSq = radius * radius;
        BastionNode best = null;
        double bestDist = rSq;
        for (BastionNode n : bastion.getNodes()) {
            if (!n.getWorldName().equalsIgnoreCase(loc.getWorld().getName())) continue;
            double dx = (n.getX() + 0.5) - loc.getX();
            double dz = (n.getZ() + 0.5) - loc.getZ();
            double dy = (n.getY() + 0.5) - loc.getY();
            if (dy < -1.2 || dy > 2.3) continue;
            double xzSq = (dx * dx) + (dz * dz);
            if (xzSq <= bestDist) {
                bestDist = xzSq;
                best = n;
            }
        }
        return best;
    }

    private void snapFurnitureOrthogonal(Event event, Player player, Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        float fallbackYaw = BastionManager.snapCardinalYawStatic(player != null ? player.getLocation().getYaw() : 0.0f);
        Entity direct = resolveIaFurnitureEntity(event);

        Runnable snapTask = () -> {
            if (direct != null && direct.isValid()) {
                BastionManager.snapEntityOrthogonalStatic(direct, fallbackYaw);
                return;
            }
            Location center = loc.clone().add(0.5, 0.5, 0.5);
            for (Entity nearby : loc.getWorld().getNearbyEntities(center, 0.85, 1.2, 0.85)) {
                if (nearby instanceof org.bukkit.entity.Display d
                        && !d.getScoreboardTags().contains(dc.dcessentials.modules.guilds.service.BastionHologramService.BASTION_HOLO_TAG)) {
                    BastionManager.snapEntityOrthogonalStatic(d, fallbackYaw);
                } else if (nearby instanceof org.bukkit.entity.ArmorStand
                        || nearby instanceof org.bukkit.entity.ItemFrame) {
                    BastionManager.snapEntityOrthogonalStatic(nearby, fallbackYaw);
                }
            }
        };

        snapTask.run();
        if (plugin != null && plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, snapTask);
        }
    }

    private Entity resolveIaFurnitureEntity(Event event) {
        try {
            Object ent = invokeNoArg(event, "getBukkitEntity");
            if (ent instanceof Entity e) return e;
        } catch (Throwable ignored) {}
        try {
            Object fur = invokeNoArg(event, "getFurniture");
            if (fur != null) {
                Object ent = invokeNoArg(fur, "getEntity");
                if (ent instanceof Entity e) return e;
                Object as = invokeNoArg(fur, "getArmorstand");
                if (as instanceof Entity e2) return e2;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private Location resolveIaEventLocation(Event event, Player fallback) {
        try {
            Object b = invokeNoArg(event, "getBlock");
            if (b instanceof Block blk) return blk.getLocation();
        } catch (Throwable ignored) {}
        try {
            Object ent = invokeNoArg(event, "getBukkitEntity");
            if (ent instanceof Entity e) return e.getLocation();
        } catch (Throwable ignored) {}
        try {
            Object fur = invokeNoArg(event, "getFurniture");
            if (fur != null) {
                Object ent = invokeNoArg(fur, "getEntity");
                if (ent instanceof Entity e) return e.getLocation();
                Object as = invokeNoArg(fur, "getArmorstand");
                if (as instanceof Entity e2) return e2.getLocation();
            }
        } catch (Throwable ignored) {}
        return fallback != null ? fallback.getLocation() : null;
    }

    private Object invokeNoArg(Object target, String name) throws Exception {
        if (target == null) return null;
        Method m = target.getClass().getMethod(name);
        m.setAccessible(true);
        return m.invoke(target);
    }
}
