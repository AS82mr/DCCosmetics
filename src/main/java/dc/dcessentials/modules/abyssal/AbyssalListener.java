package dc.dcessentials.modules.abyssal;

import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.abyssal.gui.AbyssalMenuGUI;
import dc.dcessentials.modules.abyssal.gui.AbyssalRefinerGUI;
import dc.dcessentials.modules.abyssal.gui.AbyssalStashGUI;
import dc.dcessentials.modules.abyssal.gui.AbyssalTransferGUI;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Locale;
import java.util.Set;

/**
 * Enforces Abyssal Dimension containment, pre-jump Slums Suit gate, armor soul-binding,
 * isolated inventory swaps, Mirror interactions, and 3-stage crystal harvesting.
 */
public class AbyssalListener implements Listener {

    private static final Set<InventoryType.SlotType> ARMOR_SLOT_TYPES = Set.of(InventoryType.SlotType.ARMOR);

    private final DCCosmetics plugin;
    private final AbyssalManager manager;

    public AbyssalListener(DCCosmetics plugin, AbyssalManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                manager.reconcilePlayerState(player);
            }
        }, 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        manager.getCrystalService().clearMiningSession(player.getUniqueId());
        manager.getJetpackService().cleanupPlayer(player.getUniqueId());
        manager.getHallucinationService().cleanupPlayer(player.getUniqueId());
        manager.getInventoryStore().flushActiveSnapshot(player);
        manager.getAtmosphereService().removeAbyssalEffects(player);
        manager.getInventoryStore().unload(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!event.getWorld().getName().equalsIgnoreCase(manager.getConfig().getAbyssalWorldName())) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (event.getChunk().isLoaded()) {
                manager.getCrystalService().ensureChunkCrystalModels(event.getChunk());
                manager.getAtmosphereService().ensureGodRaysInChunk(event.getChunk());
            }
        }, 2L);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!hasBlockOrHalfStepChange(event.getFrom(), event.getTo())) return;
        Player player = event.getPlayer();
        AbyssalConfig cfg = manager.getConfig();
        Location to = event.getTo();
        if (to == null) return;

        // 1. Track last safe standing spot in LowerCity outside hole1 / hole2
        if (cfg.isInLowerCity(to)) {
            if (!cfg.isInEntryHole(to)) {
                Location below = to.clone().subtract(0, 0.25, 0);
                if (!below.getBlock().isPassable()) {
                    manager.recordSafeSlumsLocation(player, to);
                }
            } else if (!manager.isBypassing(player) && cfg.isRequireFullAbyssalArmor()) {
                // Falling / entering hole1 or hole2 without full Abyssal Armor -> eject back to pre-jump spot!
                AbyssalArmorService.SuitStatus suit = manager.getArmorService().evaluateSuit(player);
                if (!suit.complete()) {
                    manager.ejectUnsuitableDiver(player, suit);
                }
            }
            return;
        }

        // 2. Enforce strict Abyssal flight stripping & entry/exit boundaries
        if (cfg.isInAbyssalDimension(to)) {
            if (!manager.isBypassing(player)) {
                if (!manager.getInventoryStore().isInAbyssalMode(player.getUniqueId())) {
                    AbyssalArmorService.SuitStatus suit = manager.getArmorService().evaluateSuit(player);
                    if (cfg.isRequireFullAbyssalArmor() && !suit.complete()) {
                        manager.ejectUnsuitableDiver(player, suit);
                        return;
                    }
                    manager.enterAbyssalState(player, event.getFrom());
                }
                manager.getMirrorService().handleMirrorStep(player, to, manager);
                if (cfg.isBlockFly() && player.getAllowFlight()
                        && player.getGameMode() != GameMode.CREATIVE
                        && player.getGameMode() != GameMode.SPECTATOR) {
                    player.setFlying(false);
                    player.setAllowFlight(false);
                }
            }
        } else if (manager.getInventoryStore().isInAbyssalMode(player.getUniqueId())
                && !manager.isInternalTransit(player)
                && !manager.isBypassing(player)) {
            manager.exitAbyssalState(player, true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (manager.isBypassing(player) || manager.isInternalTransit(player)) return;

        AbyssalConfig cfg = manager.getConfig();
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) return;

        boolean enteringAbyssal = cfg.isInAbyssalDimension(to);
        boolean currentlyInAbyssal = cfg.isInAbyssalDimension(from) || manager.getInventoryStore().isInAbyssalMode(player.getUniqueId());

        // Block external escape from Abyssal via commands, Ender Pearls, Chorus Fruit, Warps, etc.
        if (currentlyInAbyssal && !enteringAbyssal && cfg.isBlockTeleports()) {
            event.setCancelled(true);
            manager.getAudioEngine().playRejectionBarrier(player);
            DCMessage.sendError(player, "Spatial anchors cannot breach the Abyssal Dream! Locate an &#FFFFFFExit Mirror &#FCA5A5to return.");
            return;
        }

        // Gate entries into hole1/hole2 or islands/abyssal on full 4/4 Abyssal Suit
        if ((enteringAbyssal || (cfg.isInLowerCity(to) && cfg.isInEntryHole(to)))
                && !currentlyInAbyssal && cfg.isRequireFullAbyssalArmor()) {
            AbyssalArmorService.SuitStatus suit = manager.getArmorService().evaluateSuit(player);
            if (!suit.complete()) {
                event.setCancelled(true);
                manager.ejectUnsuitableDiver(player, suit);
                return;
            }
        }

        if (enteringAbyssal && !currentlyInAbyssal) {
            final Location snapshotFrom = from.clone();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && cfg.isInAbyssalDimension(player)) {
                    manager.enterAbyssalState(player, snapshotFrom);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        Player player = event.getPlayer();
        if (manager.isBypassing(player) || manager.isInternalTransit(player)) return;
        AbyssalConfig cfg = manager.getConfig();
        Location to = event.getTo();
        if (to == null) return;
        boolean enteringAbyssal = cfg.isInAbyssalDimension(to);
        boolean enteringHole = cfg.isInLowerCity(to) && cfg.isInEntryHole(to);
        if ((enteringAbyssal || enteringHole) && cfg.isRequireFullAbyssalArmor()) {
            AbyssalArmorService.SuitStatus suit = manager.getArmorService().evaluateSuit(player);
            if (!suit.complete()) {
                event.setCancelled(true);
                manager.ejectUnsuitableDiver(player, suit);
                return;
            }
        }
        if (enteringAbyssal) {
            final Location fromSnap = event.getFrom().clone();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && cfg.isInAbyssalDimension(player)) {
                    manager.enterAbyssalState(player, fromSnap);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                manager.reconcilePlayerState(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();
        if (!manager.getConfig().isBlockFly()) return;
        if (manager.isRestrictedInAbyssal(player) && event.isFlying()) {
            event.setCancelled(true);
            player.setFlying(false);
            player.setAllowFlight(false);
            DCMessage.sendError(player, "Conventional flight is crushed by Abyssal atmospheric pressure!");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!manager.isRestrictedInAbyssal(player)) return;
        if (manager.getConfig().isBlockedCommand(event.getMessage())) {
            event.setCancelled(true);
            DCMessage.sendError(player, "That command is sealed inside the Abyssal Dream!");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!manager.isRestrictedInAbyssal(player)) return;
        Inventory inv = event.getInventory();
        InventoryType type = inv.getType();

        if (manager.getConfig().isBlockVaults()) {
            if (type == InventoryType.ENDER_CHEST || type == InventoryType.SHULKER_BOX) {
                event.setCancelled(true);
                DCMessage.sendError(player, "External storage cannot synchronize inside the Abyssal Dream!");
                return;
            }
            String title = event.getView().getTitle().toLowerCase(Locale.ROOT);
            if (title.contains("vault") || title.contains("auction") || title.contains("trade")) {
                event.setCancelled(true);
                DCMessage.sendError(player, "Real-World vaults & markets are locked inside the Abyssal Dream!");
            }
        }
    }

    // Route native Abyssal GUIs BEFORE GuiGuardListener cancels top-slot clicks, and soul-bind Abyssal Armor slots
    @EventHandler(priority = EventPriority.LOW)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getInventory().getHolder() instanceof AbyssalMenuGUI gui) {
            event.setCancelled(true);
            gui.handleClick(event);
            return;
        }
        if (event.getInventory().getHolder() instanceof AbyssalStashGUI gui) {
            event.setCancelled(true);
            gui.handleClick(event);
            return;
        }
        if (event.getInventory().getHolder() instanceof AbyssalRefinerGUI gui) {
            event.setCancelled(true);
            gui.handleClick(event);
            return;
        }
        if (event.getInventory().getHolder() instanceof AbyssalTransferGUI gui) {
            event.setCancelled(true);
            gui.handleClick(event);
            return;
        }
        if (event.isCancelled()) return;
        if (!manager.getConfig().isSoulbindArmorInAbyssal() || !manager.isRestrictedInAbyssal(player)) return;

        if (ARMOR_SLOT_TYPES.contains(event.getSlotType())) {
            event.setCancelled(true);
            DCMessage.sendWarning(player, "Your Abyssal Dive Suit is pressure-sealed until you leave the dimension!");
            return;
        }
        if (event.getClick().isKeyboardClick() && event.getClickedInventory() instanceof PlayerInventory
                && event.getSlot() >= 36 && event.getSlot() <= 39) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!manager.getConfig().isSoulbindArmorInAbyssal() || !manager.isRestrictedInAbyssal(player)) return;
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot >= 5 && rawSlot <= 8) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        if (!manager.getConfig().isSoulbindArmorInAbyssal() || !manager.isRestrictedInAbyssal(player)) return;
        if (manager.getArmorService().isAbyssalArmorPiece(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            DCMessage.sendWarning(player, "Soul-bound Abyssal Dive gear cannot be discarded inside the dimension.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorDamage(PlayerItemDamageEvent event) {
        Player player = event.getPlayer();
        if (!manager.isRestrictedInAbyssal(player)) return;
        ItemStack item = event.getItem();
        if (manager.getArmorService().isAbyssalArmorPiece(item)
                && item.getType().getMaxDurability() > 0) {
            // Prevent bound Abyssal suits from breaking to zero mid-dive
            if (item.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable dmg
                    && dmg.getDamage() + event.getDamage() >= item.getType().getMaxDurability() - 2) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFallDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        if (!manager.getConfig().isInAbyssalDimension(player)) return;
        // Moon-like low gravity environment: bare minimum chip fall damage, never lethal
        double scaled = Math.min(2.0, Math.max(0.5, event.getDamage() * 0.20));
        if (player.getHealth() - scaled <= 1.5) {
            event.setCancelled(true);
        } else {
            event.setDamage(scaled);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        if (!manager.isRestrictedInAbyssal(player)) return;
        // Never allow Abyssal armor or isolated Abyssal shards to leak or vanish in Void deaths
        event.setKeepInventory(true);
        event.setKeepLevel(true);
        event.getDrops().clear();
        event.setDroppedExp(0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (manager.getInventoryStore().isInAbyssalMode(player.getUniqueId())) {
            Location abyssalSpawn = manager.getConfig().getSpawnLocation();
            if (abyssalSpawn != null) {
                event.setRespawnLocation(abyssalSpawn);
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) manager.reconcilePlayerState(player);
            }, 2L);
        }
    }

    /**
     * LOWEST priority handles Mirror interactions & 3-Stage Crystal BARRIER hits BEFORE WorldGuard denies/spams.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Action action = event.getAction();
        Block block = event.getClickedBlock();

        if (!manager.getConfig().isInAbyssalDimension(player)) {
            if (event.getHand() == EquipmentSlot.HAND) {
                var machine = manager.getMachineService();
                boolean hitTerminal = (action == Action.RIGHT_CLICK_BLOCK && block != null
                        && machine.isNearAnchor(machine.getRealTerminalAnchor(), block.getLocation().add(0.5, 0.5, 0.5)))
                        || (action == Action.RIGHT_CLICK_AIR
                        && machine.isPlayerAimingAtAnchor(player, machine.getRealTerminalAnchor()));
                if (hitTerminal) {
                    event.setCancelled(true);
                    GemShopGuiFrame.captureOpenParent(player);
                    GemShopGuiFrame.transition(player, new AbyssalStashGUI(player, manager).getInventory());
                }
            }
            return;
        }

        // Crystal Architect Wand (24m bulk Floor / Wall / Roof brush inside abyssal)
        if (event.getHand() == EquipmentSlot.HAND) {
            ItemStack held = player.getInventory().getItemInMainHand();
            if (manager.getCrystalService().isCrystalWand(held)) {
                event.setCancelled(true);
                if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
                    manager.getCrystalService().handleWandRightClick(player, held);
                } else if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
                    manager.getCrystalService().handleWandLeftClick(player, held);
                }
                return;
            }
        }

        // Place W6 ModelEngine Ores cleanly onto Floor / Wall / Roof OR guard kept Mushroom furniture
        if (event.getHand() == EquipmentSlot.HAND && action == Action.RIGHT_CLICK_BLOCK && block != null) {
            ItemStack held = player.getInventory().getItemInMainHand();
            AbyssalCrystalService.CrystalType w6Type = AbyssalCrystalService.getPlacerItemType(held);
            if (w6Type != null) {
                event.setCancelled(true);
                org.bukkit.block.BlockFace face = event.getBlockFace();
                Block placedTarget = block.getRelative(face);
                Location placedCenter = placedTarget.getLocation().add(0.5, 0.5, 0.5);
                if (manager.getCrystalService().hasCrystalAtBlock(placedTarget)
                        || manager.getCrystalService().hasNearbyCrystal(placedCenter, 0.68)
                        || placedTarget.getType() == Material.BARRIER
                        || block.getType() == Material.BARRIER) {
                    DCMessage.sendWarning(player, "A crystal already occupies that position!");
                    return;
                }
                var stand = manager.getCrystalService().placeW6CrystalNode(w6Type, placedTarget, face, player.getLocation().getYaw());
                if (stand != null) {
                    player.playSound(placedCenter, org.bukkit.Sound.BLOCK_AMETHYST_BLOCK_PLACE, 0.85f, 1.05f);
                    DCMessage.sendGeneral(player, "Mounted " + w6Type.hex + w6Type.label
                            + " Crystal Ore &#0CBF93(&#FFFFFF" + face.name() + "&#0CBF93).");
                } else {
                    DCMessage.sendWarning(player, "A crystal already occupies that block or chunk!");
                }
                return;
            }
            if (AbyssalCrystalService.isCrystalFurnitureItem(held)) {
                org.bukkit.block.BlockFace face = event.getBlockFace();
                Block placedTarget = block.getRelative(face);
                Location placedCenter = placedTarget.getLocation().add(0.5, 0.5, 0.5);
                if (manager.getCrystalService().hasCrystalAtBlock(placedTarget)
                        || manager.getCrystalService().hasNearbyCrystal(placedCenter, 0.68)
                        || placedTarget.getType() == Material.BARRIER
                        || block.getType() == Material.BARRIER) {
                    event.setCancelled(true);
                    DCMessage.sendWarning(player, "A crystal already occupies that position!");
                    return;
                }
            }
        }

        // Check bound Abyssal Refiner & Transfer anchors BEFORE container restrictions
        if (event.getHand() == EquipmentSlot.HAND && (action == Action.RIGHT_CLICK_BLOCK || action == Action.RIGHT_CLICK_AIR)) {
            var machine = manager.getMachineService();
            Location hitCenter = block != null ? block.getLocation().add(0.5, 0.5, 0.5) : null;
            boolean hitRefiner = (hitCenter != null && machine.isNearAnchor(machine.getRefinerAnchor(), hitCenter))
                    || (action == Action.RIGHT_CLICK_AIR && machine.isPlayerAimingAtAnchor(player, machine.getRefinerAnchor()));
            if (hitRefiner) {
                event.setCancelled(true);
                GemShopGuiFrame.captureOpenParent(player);
                GemShopGuiFrame.transition(player, new AbyssalRefinerGUI(player, manager).getInventory());
                return;
            }
            boolean hitTransfer = (hitCenter != null && machine.isNearAnchor(machine.getTransferAnchor(), hitCenter))
                    || (action == Action.RIGHT_CLICK_AIR && machine.isPlayerAimingAtAnchor(player, machine.getTransferAnchor()));
            if (hitTransfer) {
                event.setCancelled(true);
                GemShopGuiFrame.captureOpenParent(player);
                GemShopGuiFrame.transition(player, new AbyssalTransferGUI(player, manager).getInventory());
                return;
            }
        }

        // Block portable containers inside abyssal
        if (manager.isRestrictedInAbyssal(player) && action == Action.RIGHT_CLICK_BLOCK && block != null) {
            Material type = block.getType();
            if (type == Material.ENDER_CHEST || type.name().endsWith("SHULKER_BOX")) {
                event.setCancelled(true);
                DCMessage.sendError(player, "Real-World storage cannot be opened inside the Abyssal Dream!");
                return;
            }
        }

        // Prevent hot-swapping Abyssal Armor by right-clicking another armor item in hand
        if (manager.isRestrictedInAbyssal(player)
                && (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK)
                && event.getItem() != null
                && isArmorMaterial(event.getItem().getType())) {
            event.setCancelled(true);
            DCMessage.sendWarning(player, "You cannot unequip or swap armor while pressurized inside the Abyssal Dream.");
            return;
        }

        if (event.getHand() == EquipmentSlot.HAND && action == Action.RIGHT_CLICK_BLOCK && block != null) {
            Location hitCenter = block.getLocation().add(0.5, 0.5, 0.5);
            if (manager.getMirrorService().handleMirrorInteract(player, hitCenter, manager)) {
                event.setCancelled(true);
                return;
            }
        }

        // Double Right-Click toggles Hover-Lock; Sneak + Right-Click fires Mastery Y120 Sonic Boost
        if ((action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK)
                && (event.getHand() == EquipmentSlot.OFF_HAND
                    || (event.getHand() == EquipmentSlot.HAND
                        && !isRightClickUsableItem(player.getInventory().getItemInMainHand())
                        && (player.isSneaking() || action == Action.RIGHT_CLICK_AIR)))) {
            if (manager.getJetpackService().handleControllerRightClick(player)) {
                event.setCancelled(true);
                return;
            }
        }

        // Crystal BARRIER hitbox strike (Stage 1 -> Stage 2 -> Stage 3)
        if (event.getHand() == EquipmentSlot.HAND && action == Action.LEFT_CLICK_BLOCK && block != null) {
            if (manager.getCrystalService().handleCrystalHit(player, null, block)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (handleEntityAnchorOrMirror(event.getPlayer(), event.getRightClicked().getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (handleEntityAnchorOrMirror(event.getPlayer(), event.getRightClicked().getLocation())) {
            event.setCancelled(true);
        }
    }

    private boolean handleEntityAnchorOrMirror(Player player, Location hitLoc) {
        if (!manager.getConfig().isInAbyssalDimension(player)) {
            if (manager.getMachineService().isNearAnchor(manager.getMachineService().getRealTerminalAnchor(), hitLoc)) {
                GemShopGuiFrame.captureOpenParent(player);
                GemShopGuiFrame.transition(player, new AbyssalStashGUI(player, manager).getInventory());
                return true;
            }
            return false;
        }
        if (manager.getMachineService().isNearAnchor(manager.getMachineService().getRefinerAnchor(), hitLoc)) {
            GemShopGuiFrame.captureOpenParent(player);
            GemShopGuiFrame.transition(player, new AbyssalRefinerGUI(player, manager).getInventory());
            return true;
        }
        if (manager.getMachineService().isNearAnchor(manager.getMachineService().getTransferAnchor(), hitLoc)) {
            GemShopGuiFrame.captureOpenParent(player);
            GemShopGuiFrame.transition(player, new AbyssalTransferGUI(player, manager).getInventory());
            return true;
        }
        return manager.getMirrorService().handleMirrorInteract(player, hitLoc, manager);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onArmSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player player = event.getPlayer();
        if (!manager.getConfig().isInAbyssalDimension(player)) return;
        manager.getCrystalService().handleArmSwing(player);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onHallucinationSpawn(CreatureSpawnEvent event) {
        if (event.getEntity().getPersistentDataContainer().has(
                AbyssalHallucinationService.HALLUCINATION_KEY, org.bukkit.persistence.PersistentDataType.BYTE)
                || AbyssalJunkBotService.isJunkBot(event.getEntity())) {
            event.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) return;
        if (!manager.getConfig().isInAbyssalDimension(player)) return;

        if (manager.getCrystalService().handleCrystalHit(player, event.getEntity(), null)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemHeld(PlayerItemHeldEvent event) {
        manager.getCrystalService().clearMiningSession(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwapHand(PlayerSwapHandItemsEvent event) {
        manager.getCrystalService().clearMiningSession(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArmorChange(PlayerArmorChangeEvent event) {
        if (event.getSlotType() != PlayerArmorChangeEvent.SlotType.HEAD) return;
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            manager.getArmorService().syncHelmetOverlay(player, manager.getConfig().isInAbyssalDimension(player));
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (!manager.getConfig().isInAbyssalDimension(player)) return;
        if (manager.getCrystalService().isCrystalWand(player.getInventory().getItemInMainHand())) {
            event.setCancelled(true);
            return;
        }
        if (event.getBlock().getType() == Material.BARRIER) {
            if (player.getGameMode() == GameMode.CREATIVE && manager.isBypassing(player)) {
                manager.getCrystalService().handleCreativeBarrierBreak(event.getBlock());
                return;
            }
            if (!manager.isBypassing(player) && manager.getCrystalService().handleCrystalHit(player, null, event.getBlock())) {
                event.setCancelled(true);
            }
        }
    }

    private static boolean hasBlockOrHalfStepChange(Location from, Location to) {
        if (to == null) return false;
        if (from.getWorld() != to.getWorld()) return true;
        return from.getBlockX() != to.getBlockX()
                || from.getBlockY() != to.getBlockY()
                || from.getBlockZ() != to.getBlockZ();
    }

    private static boolean isRightClickUsableItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        Material type = stack.getType();
        if (type.isEdible()) return true;
        return switch (type) {
            case BOW, CROSSBOW, SHIELD, TRIDENT, SPYGLASS, FISHING_ROD,
                 POTION, SPLASH_POTION, LINGERING_POTION,
                 ENDER_PEARL, ENDER_EYE, SNOWBALL, EGG, FIREWORK_ROCKET,
                 BUCKET, WATER_BUCKET, LAVA_BUCKET, MILK_BUCKET,
                 FLINT_AND_STEEL, EXPERIENCE_BOTTLE -> true;
            default -> false;
        };
    }

    private static boolean isArmorMaterial(Material mat) {
        String n = mat.name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS")
                || n.endsWith("_BOOTS") || n.equals("ELYTRA") || n.equals("CARVED_PUMPKIN")
                || n.equals("TURTLE_HELMET");
    }
}
