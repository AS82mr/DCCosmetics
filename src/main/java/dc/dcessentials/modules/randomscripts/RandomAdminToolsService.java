package dc.dcessentials.modules.randomscripts;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.events.PacketListener;
import com.comphenix.protocol.wrappers.EnumWrappers;
import com.ssomar.myfurniture.listeners.mechanics.BreakFurnitureListener;
import com.ssomar.score.api.myfurniture.events.FurnitureBreakEvent;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Utility Admin Tools inside RandomScripts:
 * <ul>
 *   <li><b>Coordinate Recorder Wand</b> ({@code /coordwand}): Left-click multiple blocks to accumulate &amp;
 *       print copy-pasteable coordinates to Server Console + batch dump on Right-Click.</li>
 *   <li><b>MyFurniture Shulker Editor Wand</b> ({@code /shulkerwand}): Renders crisp client-only glowing
 *       boxes at deduped MyFurniture shulker positions, prevents furniture break hits, intercepts packet
 *       shulker clicks, edits furniture YAML + live server instances, opens an interactive chat editor,
 *       and supports full Undo.</li>
 * </ul>
 */
public class RandomAdminToolsService implements Listener, CommandExecutor, TabCompleter {

    public record RecordedCoord(String world, int x, int y, int z) {}

    private final DCCosmetics plugin;
    private final NamespacedKey keyCoordWand;
    private final NamespacedKey keyShulkerWand;

    private final Map<UUID, List<RecordedCoord>> recordedByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Long> clickDebounceMs = new ConcurrentHashMap<>();
    private final Set<UUID> highlightedShulkerIds = ConcurrentHashMap.newKeySet();
    private final Set<UUID> playersShowingGlowBoxes = ConcurrentHashMap.newKeySet();
    private final Set<UUID> placeModePlayers = ConcurrentHashMap.newKeySet();
    private final MyFurnitureShulkerBridge mfBridge;

    private BukkitTask shulkerGlowTask;
    private PacketListener useEntityPacketListener;
    private Listener myFurnitureBreakGuard;

    public RandomAdminToolsService(DCCosmetics plugin) {
        this.plugin = plugin;
        this.keyCoordWand = new NamespacedKey(plugin, "dce_coord_recorder_wand");
        this.keyShulkerWand = new NamespacedKey(plugin, "dce_shulker_cleaner_wand");
        this.mfBridge = new MyFurnitureShulkerBridge(plugin);
    }

    public void init() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        if (MyFurnitureShulkerBridge.isAvailable()) {
            myFurnitureBreakGuard = new Listener() {
                @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
                public void onFurnitureBreak(FurnitureBreakEvent event) {
                    if (event.getPlayer() != null && isHoldingShulkerWand(event.getPlayer())) {
                        event.setCancelled(true);
                    }
                }
            };
            Bukkit.getPluginManager().registerEvents(myFurnitureBreakGuard, plugin);
        }
        registerPacketUseEntityHook();
        if (shulkerGlowTask != null) shulkerGlowTask.cancel();
        shulkerGlowTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickShulkerHighlights, 5L, 5L);
    }

    public void shutdown() {
        if (shulkerGlowTask != null) {
            shulkerGlowTask.cancel();
            shulkerGlowTask = null;
        }
        if (useEntityPacketListener != null && Bukkit.getPluginManager().isPluginEnabled("ProtocolLib")) {
            try {
                ProtocolLibrary.getProtocolManager().removePacketListener(useEntityPacketListener);
            } catch (Throwable ignored) {}
            useEntityPacketListener = null;
        }
        if (myFurnitureBreakGuard != null) {
            HandlerList.unregisterAll(myFurnitureBreakGuard);
            myFurnitureBreakGuard = null;
        }
        mfBridge.clearAllBoxes();
        playersShowingGlowBoxes.clear();
        placeModePlayers.clear();
        clearAllShulkerGlows();
        HandlerList.unregisterAll(this);
        recordedByPlayer.clear();
        clickDebounceMs.clear();
    }

    private void registerPacketUseEntityHook() {
        if (!Bukkit.getPluginManager().isPluginEnabled("ProtocolLib")) return;
        useEntityPacketListener = new PacketAdapter(plugin, ListenerPriority.LOWEST, PacketType.Play.Client.USE_ENTITY) {
            @Override
            public void onPacketReceiving(PacketEvent event) {
                Player p = event.getPlayer();
                if (p == null || !isHoldingShulkerWand(p)) return;
                if (!p.hasPermission("dcessentials.admin") && !p.isOp()) return;

                int entityId = event.getPacket().getIntegers().read(0);
                EnumWrappers.EntityUseAction action = null;
                try {
                    var wrap = event.getPacket().getEnumEntityUseActions().read(0);
                    action = wrap != null ? wrap.getAction() : null;
                } catch (Throwable ignored) {}

                final boolean isRight = action != EnumWrappers.EntityUseAction.ATTACK;
                event.setCancelled(true);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!p.isOnline() || !isHoldingShulkerWand(p)) return;
                    addMfBreakCooldown(p);
                    if (!tryConsumeClickDebounce(p)) return;
                    Entity real = findRealEntityById(p.getWorld(), entityId);
                    if (real instanceof Shulker s && s.isInvisible() && !placeModePlayers.contains(p.getUniqueId())) {
                        if (isRight) {
                            handleShulkerWandClick(p, true);
                        } else {
                            removeSingleShulker(p, s);
                        }
                        return;
                    }
                    handleShulkerWandClick(p, isRight);
                });
            }
        };
        ProtocolLibrary.getProtocolManager().addPacketListener(useEntityPacketListener);
    }

    private static @Nullable Entity findRealEntityById(World world, int entityId) {
        if (world == null) return null;
        for (Entity e : world.getEntities()) {
            if (e.getEntityId() == entityId) return e;
        }
        return null;
    }

    private void addMfBreakCooldown(Player p) {
        if (!MyFurnitureShulkerBridge.isAvailable()) return;
        try {
            BreakFurnitureListener.addCooldown(p, 500L);
        } catch (Throwable ignored) {}
    }

    private boolean tryConsumeClickDebounce(Player p) {
        long now = System.currentTimeMillis();
        if (now < clickDebounceMs.getOrDefault(p.getUniqueId(), 0L)) return false;
        clickDebounceMs.put(p.getUniqueId(), now + 160L);
        return true;
    }

    // =========================================================================
    // Commands (/coordwand, /shulkerwand)
    // =========================================================================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("dcessentials.admin") && !sender.isOp()) {
            DCMessage.sendError(sender, "You don't have permission to use admin utility tools.");
            return true;
        }
        if (!(sender instanceof Player p)) {
            DCMessage.sendError(sender, "Run this command in-game.");
            return true;
        }
        String cmdLower = command.getName().toLowerCase(Locale.ROOT);
        if (cmdLower.contains("shulker") || (args.length > 0 && args[0].equalsIgnoreCase("shulker"))) {
            return handleShulkerCommand(p, args);
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("clear")) {
            recordedByPlayer.remove(p.getUniqueId());
            DCMessage.sendWarning(p, "Cleared your recorded coordinate batch.");
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("dump")) {
            dumpCoordsToConsole(p);
            return true;
        }
        giveCoordWand(p);
        return true;
    }

    private boolean handleShulkerCommand(Player p, String[] args) {
        if (args.length == 0) {
            giveShulkerWand(p);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "undo" -> performUndo(p, args.length > 1 ? args[1] : null);
            case "inspect" -> performInspect(p, args.length > 1 ? args[1] : null);
            case "mode" -> togglePlaceMode(p, args.length > 1 ? args[1] : null);
            case "dist" -> adjustPlaceSetting(p, "dist", args);
            case "yoff" -> adjustPlaceSetting(p, "yoff", args);
            case "raydist" -> adjustPlaceSetting(p, "raydist", args);
            case "anchor" -> adjustPlaceSetting(p, "anchor", args);
            case "fill" -> {
                MyFurnitureShulkerBridge.EditResult res = mfBridge.fillSurfaceGaps(p, args.length > 1 ? args[1] : null);
                reportEditResult(p, res, true);
            }
            case "delzone" -> {
                if (args.length < 3) {
                    DCMessage.sendHelp(p, "Usage: &#FFFFFF/shulkerwand delzone <furnitureId> <zoneId>");
                    return true;
                }
                MyFurnitureShulkerBridge.EditResult res = mfBridge.removeZoneById(p, args[1], args[2]);
                reportEditResult(p, res, true);
            }
            case "clearzones" -> {
                if (args.length < 2) {
                    DCMessage.sendHelp(p, "Usage: &#FFFFFF/shulkerwand clearzones <furnitureId>");
                    return true;
                }
                MyFurnitureShulkerBridge.EditResult res = mfBridge.clearAllZones(p, args[1]);
                reportEditResult(p, res, true);
            }
            case "addzone" -> {
                if (args.length < 2) {
                    DCMessage.sendHelp(p, "Usage: &#FFFFFF/shulkerwand addzone <furnitureId>");
                    return true;
                }
                MyFurnitureShulkerBridge.EditResult res = mfBridge.addDefaultZone(p, args[1]);
                reportEditResult(p, res, true);
            }
            case "setzone" -> {
                if (args.length < 9) {
                    DCMessage.sendHelp(p, "Usage: &#FFFFFF/shulkerwand setzone <furnitureId> <zoneId> <minX> <minY> <minZ> <maxX> <maxY> <maxZ>");
                    return true;
                }
                try {
                    double[] from = {Double.parseDouble(args[3]), Double.parseDouble(args[4]), Double.parseDouble(args[5])};
                    double[] to = {Double.parseDouble(args[6]), Double.parseDouble(args[7]), Double.parseDouble(args[8])};
                    MyFurnitureShulkerBridge.EditResult res = mfBridge.setZoneBounds(p, args[1], args[2], from, to);
                    reportEditResult(p, res, true);
                } catch (NumberFormatException e) {
                    DCMessage.sendError(p, "Coordinates must be numbers (e.g. 0 0 0 16 16 16).");
                }
            }
            default -> giveShulkerWand(p);
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("dcessentials.admin") && !sender.isOp()) return Collections.emptyList();
        String p = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 1 && command.getName().toLowerCase(Locale.ROOT).contains("shulker")) {
            return List.of("mode", "dist", "yoff", "raydist", "anchor", "fill", "undo", "inspect", "delzone", "setzone", "addzone", "clearzones")
                    .stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 1 && command.getName().toLowerCase(Locale.ROOT).contains("coord")) {
            return List.of("dump", "clear").stream().filter(s -> s.startsWith(p)).toList();
        }
        return Collections.emptyList();
    }

    public void giveCoordWand(Player p) {
        ItemStack wand = new ItemStack(Material.STICK);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toComponent("&#38BDF8&lCoordinate Recorder Wand"));
            meta.lore(List.of(
                    ColorUtil.toComponent(" "),
                    ColorUtil.toComponent("&7┃ Left-Click Block: &#FFFFFFRecord & log to Console"),
                    ColorUtil.toComponent("&f┃ &7Right-Click: &#FFFFFFPrint full batch to Console"),
                    ColorUtil.toComponent("&f┃ &7Shift+Right-Click: &#FCA5A5Clear recorded list")
            ));
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            meta.getPersistentDataContainer().set(keyCoordWand, PersistentDataType.BYTE, (byte) 1);
            wand.setItemMeta(meta);
        }
        p.getInventory().addItem(wand);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
        DCMessage.sendGeneral(p, "Given &#38BDF8&lCoordinate Recorder Wand &#0CBF93! Left-click blocks to record coords into Console.");
    }

    public void giveShulkerWand(Player p) {
        ItemStack wand = new ItemStack(Material.BREEZE_ROD);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toComponent("&#EC4899&lMyFurniture Shulker Editor Wand"));
            meta.lore(List.of(
                    ColorUtil.toComponent(" "),
                    ColorUtil.toComponent("&7┃ Hold: &#FACC15Renders glowing boxes on each MF Shulker"),
                    ColorUtil.toComponent("&f┃ &7Press [F]: &#4ADE80Toggle REMOVE / PLACE Shulker Mode"),
                    ColorUtil.toComponent("&f┃ &7Left-Click: &#FCA5A5Remove 1 Shulker &8| &#4ADE80Place 1 Shulker"),
                    ColorUtil.toComponent("&f┃ &7Shift+Left: &#38BDF8Trim side &8| &#4ADE80Fill Hollow Gaps"),
                    ColorUtil.toComponent("&f┃ &7Right-Click: &#0CBF93Open Chat Editor"),
                    ColorUtil.toComponent("&f┃ &7Shift+Right: &#FDE047Undo last edit across server")
            ));
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            meta.getPersistentDataContainer().set(keyShulkerWand, PersistentDataType.BYTE, (byte) 1);
            wand.setItemMeta(meta);
        }
        p.getInventory().addItem(wand);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);
        DCMessage.sendGeneral(p, "Given &#EC4899&lMyFurniture Shulker Editor Wand &#0CBF93! Hold to see glowing shulker boxes, Right-Click for Chat Editor.");
    }

    private boolean isCoordWand(@Nullable ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(keyCoordWand, PersistentDataType.BYTE);
    }

    private boolean isShulkerWand(@Nullable ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(keyShulkerWand, PersistentDataType.BYTE);
    }

    private boolean isHoldingShulkerWand(Player p) {
        return isShulkerWand(p.getInventory().getItemInMainHand()) || isShulkerWand(p.getInventory().getItemInOffHand());
    }

    // =========================================================================
    // Listeners (LOWEST priority so MyFurniture Break/Sit never eats clicks)
    // =========================================================================

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onPlayerArmSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player p = event.getPlayer();
        if (!isHoldingShulkerWand(p)) return;
        if (!p.hasPermission("dcessentials.admin") && !p.isOp()) return;

        addMfBreakCooldown(p);
        event.setCancelled(true);
        if (!tryConsumeClickDebounce(p)) return;
        handleShulkerWandClick(p, false);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onCoordOrShulkerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!p.hasPermission("dcessentials.admin") && !p.isOp()) return;

        if (isCoordWand(hand)) {
            event.setCancelled(true);
            if (!tryConsumeClickDebounce(p)) return;

            Action act = event.getAction();
            if (act == Action.LEFT_CLICK_BLOCK) {
                Block b = event.getClickedBlock();
                if (b == null) return;
                RecordedCoord rc = new RecordedCoord(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
                List<RecordedCoord> list = recordedByPlayer.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
                list.add(rc);
                int idx = list.size();

                p.playSound(b.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.35f);
                DCMessage.sendGeneral(p, "Recorded &#FFFFFF#" + idx + "&#0CBF93: &#38BDF8"
                        + rc.x() + ", " + rc.y() + ", " + rc.z() + " &#CBD5E1(" + rc.world() + ") &8[logged to console]");
                plugin.getLogger().info("[CoordWand][" + p.getName() + "] #" + idx + ": "
                        + rc.x() + ", " + rc.y() + ", " + rc.z()
                        + " | center=(" + (rc.x() + 0.5) + ", " + rc.y() + ", " + (rc.z() + 0.5) + ") | world=" + rc.world());
            } else if (act == Action.RIGHT_CLICK_AIR || act == Action.RIGHT_CLICK_BLOCK) {
                if (p.isSneaking()) {
                    recordedByPlayer.remove(p.getUniqueId());
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                    DCMessage.sendWarning(p, "Cleared recorded coordinate batch.");
                } else {
                    dumpCoordsToConsole(p);
                }
            }
            return;
        }

        if (isHoldingShulkerWand(p)) {
            addMfBreakCooldown(p);
            event.setCancelled(true);
            event.setUseItemInHand(Event.Result.DENY);
            event.setUseInteractedBlock(Event.Result.DENY);
            if (!tryConsumeClickDebounce(p)) return;
            Action act = event.getAction();
            boolean isRight = (act == Action.RIGHT_CLICK_AIR || act == Action.RIGHT_CLICK_BLOCK);
            handleShulkerWandClick(p, isRight);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onShulkerEntityAtClick(PlayerInteractAtEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        if (!isHoldingShulkerWand(p)) return;
        if (!p.hasPermission("dcessentials.admin") && !p.isOp()) return;

        addMfBreakCooldown(p);
        event.setCancelled(true);
        if (!tryConsumeClickDebounce(p)) return;
        handleShulkerWandClick(p, true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onShulkerEntityRightClick(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player p = event.getPlayer();
        if (!isHoldingShulkerWand(p)) return;
        if (!p.hasPermission("dcessentials.admin") && !p.isOp()) return;

        addMfBreakCooldown(p);
        event.setCancelled(true);
        if (!tryConsumeClickDebounce(p)) return;
        if (event.getRightClicked() instanceof Shulker s && s.isInvisible()) {
            removeSingleShulker(p, s);
        } else {
            handleShulkerWandClick(p, true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onShulkerEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player p)) return;
        if (!isHoldingShulkerWand(p)) return;
        if (!p.hasPermission("dcessentials.admin") && !p.isOp()) return;

        addMfBreakCooldown(p);
        event.setCancelled(true);
        if (!tryConsumeClickDebounce(p)) return;
        if (event.getEntity() instanceof Shulker s && s.isInvisible()) {
            removeSingleShulker(p, s);
        } else {
            handleShulkerWandClick(p, false);
        }
    }

    private void dumpCoordsToConsole(Player p) {
        List<RecordedCoord> list = recordedByPlayer.getOrDefault(p.getUniqueId(), Collections.emptyList());
        if (list.isEmpty()) {
            DCMessage.sendWarning(p, "No coordinates recorded yet — Left-Click blocks with the Coord Wand first.");
            return;
        }
        StringBuilder flat = new StringBuilder();
        plugin.getLogger().info("================ [CoordWand Batch: " + p.getName() + " (" + list.size() + " points)] ================");
        for (int i = 0; i < list.size(); i++) {
            RecordedCoord c = list.get(i);
            if (i > 0) flat.append(" ; ");
            flat.append("(").append(c.x()).append(", ").append(c.y()).append(", ").append(c.z()).append(")");
            plugin.getLogger().info("  - \"" + c.x() + ", " + c.y() + ", " + c.z() + "\"  # world=" + c.world());
        }
        plugin.getLogger().info("Inline: " + flat);
        plugin.getLogger().info("=========================================================================");
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.5f);
        DCMessage.sendGeneral(p, "Printed &#FFFFFF" + list.size() + " &#0CBF93recorded coordinates cleanly to Server Console!");
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onSwapHandToggleMode(PlayerSwapHandItemsEvent event) {
        Player p = event.getPlayer();
        if (!isHoldingShulkerWand(p)) return;
        if (!p.hasPermission("dcessentials.admin") && !p.isOp()) return;
        event.setCancelled(true);
        togglePlaceMode(p, null);
    }

    private void togglePlaceMode(Player p, @Nullable String reopenId) {
        UUID uid = p.getUniqueId();
        boolean nowPlace;
        if (placeModePlayers.contains(uid)) {
            placeModePlayers.remove(uid);
            nowPlace = false;
        } else {
            placeModePlayers.add(uid);
            nowPlace = true;
        }
        mfBridge.clearBoxes(p);
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.85f, nowPlace ? 1.55f : 0.9f);
        if (nowPlace) {
            DCMessage.sendGeneral(p, "Wand Mode: &#4ADE80&l+ PLACE SHULKER &#CBD5E1(Left: Place 1 at green box | Shift+Left: Fill Layer | Press F: Remove)");
        } else {
            DCMessage.sendGeneral(p, "Wand Mode: &#FCA5A5&l- REMOVE SHULKER &#CBD5E1(Left: Delete 1 | Shift+Left: Trim edge | Press F: Place)");
        }
        if (reopenId != null && !reopenId.isBlank()) {
            performInspect(p, reopenId);
        }
    }

    private void adjustPlaceSetting(Player p, String key, String[] args) {
        if (!MyFurnitureShulkerBridge.isAvailable()) return;
        MyFurnitureShulkerBridge.PlaceSettings cfg = mfBridge.getPlaceSettings(p.getUniqueId());
        String valStr = args.length > 1 ? args[1] : "";
        String reopenId = args.length > 2 ? args[2] : null;
        try {
            switch (key) {
                case "dist" -> {
                    boolean delta = valStr.startsWith("+") || valStr.startsWith("-");
                    float parsed = Float.parseFloat(valStr);
                    float next = delta ? cfg.stepDist + parsed : parsed;
                    cfg.stepDist = Math.max(0.05f, Math.min(3.0f, Math.round(next * 1000.0f) / 1000.0f));
                }
                case "yoff" -> {
                    if (valStr.equalsIgnoreCase("0") || valStr.equalsIgnoreCase("reset")) {
                        cfg.yOffset = 0f;
                    } else if (args.length > 2 && valStr.equalsIgnoreCase("add")) {
                        float next = cfg.yOffset + Float.parseFloat(args[2]);
                        reopenId = args.length > 3 ? args[3] : null;
                        cfg.yOffset = Math.max(-2.0f, Math.min(2.0f, Math.round(next * 100.0f) / 100.0f));
                    } else if (valStr.startsWith("d")) {
                        float next = cfg.yOffset + Float.parseFloat(valStr.substring(1));
                        cfg.yOffset = Math.max(-2.0f, Math.min(2.0f, Math.round(next * 100.0f) / 100.0f));
                    } else {
                        float parsed = Float.parseFloat(valStr);
                        cfg.yOffset = Math.max(-2.0f, Math.min(2.0f, Math.round(parsed * 100.0f) / 100.0f));
                    }
                }
                case "raydist" -> {
                    boolean delta = valStr.equalsIgnoreCase("add") && args.length > 2;
                    if (delta) {
                        cfg.rayDepth = Math.max(0.8f, Math.min(6.5f, Math.round((cfg.rayDepth + Float.parseFloat(args[2])) * 100.0f) / 100.0f));
                        reopenId = args.length > 3 ? args[3] : null;
                    } else {
                        cfg.rayDepth = Math.max(0.8f, Math.min(6.5f, Math.round(Float.parseFloat(valStr) * 100.0f) / 100.0f));
                    }
                }
                case "anchor" -> {
                    cfg.anchor = valStr.equalsIgnoreCase("ray")
                            ? MyFurnitureShulkerBridge.PlaceAnchor.FREE_RAY
                            : MyFurnitureShulkerBridge.PlaceAnchor.FACE_SNAP;
                }
            }
        } catch (NumberFormatException e) {
            DCMessage.sendError(p, "Invalid number: " + valStr);
            return;
        }
        mfBridge.clearBoxes(p);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.45f);
        if (reopenId != null && !reopenId.isBlank()) {
            performInspect(p, reopenId);
        }
    }

    // =========================================================================
    // Shulker Wand Actions + Interactive Chat Editor
    // =========================================================================

    private void handleShulkerWandClick(Player p, boolean isRight) {
        if (isRight) {
            if (p.isSneaking()) {
                performUndo(p, null);
            } else {
                performInspect(p, null);
            }
            return;
        }

        if (MyFurnitureShulkerBridge.isAvailable()) {
            boolean placeMode = placeModePlayers.contains(p.getUniqueId());
            MyFurnitureShulkerBridge.EditResult res;
            if (placeMode) {
                res = p.isSneaking()
                        ? mfBridge.fillSurfaceGaps(p, null)
                        : mfBridge.addSingleShulkerAtAim(p);
                if (res.success()) {
                    p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_PLACE, 0.85f, 1.35f);
                    DCMessage.sendGeneral(p, res.message() + " &#CBD5E1Updated &#FFFFFF"
                            + res.updatedPlacedCount() + " &#CBD5E1placed instance(s) &8(zones: "
                            + res.remainingZones() + " | Shift+Right to undo).");
                } else {
                    p.sendActionBar(ColorUtil.toComponent("&#FCA5A5✦ " + res.message() + " ✦"));
                }
                return;
            }

            res = p.isSneaking()
                    ? mfBridge.trimNearestEdge(p)
                    : mfBridge.removeSingleAimedShulker(p);
            if (res.success()) {
                reportEditResult(p, res, false);
                return;
            }
            if (!removeBukkitInvisibleShulker(p)) {
                p.sendActionBar(ColorUtil.toComponent("&#FCA5A5✦ " + res.message() + " ✦"));
            }
        } else if (!removeBukkitInvisibleShulker(p)) {
            p.sendActionBar(ColorUtil.toComponent("&#FCA5A5✦ No invisible Shulker targeted within 8m ✦"));
        }
    }

    private void reportEditResult(Player p, MyFurnitureShulkerBridge.EditResult res, boolean reopenChatEditor) {
        if (!res.success()) {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            DCMessage.sendWarning(p, res.message());
            return;
        }
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_BREAK, 0.85f, 1.35f);
        DCMessage.sendGeneral(p, res.message() + " &#CBD5E1Updated &#FFFFFF"
                + res.updatedPlacedCount() + " &#CBD5E1placed instance(s) &8(zones left: "
                + res.remainingZones() + " | Shift+Right to undo).");
        if (reopenChatEditor && res.furnitureId() != null) {
            performInspect(p, res.furnitureId());
        }
    }

    private void performUndo(Player p, @Nullable String reopenId) {
        if (!MyFurnitureShulkerBridge.isAvailable()) {
            DCMessage.sendError(p, "MyFurniture / SCore is not loaded.");
            return;
        }
        MyFurnitureShulkerBridge.EditResult res = mfBridge.undoLastEdit(p);
        if (res.success()) {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.9f, 1.4f);
            DCMessage.sendGeneral(p, res.message() + " &#CBD5E1Refreshed &#FFFFFF"
                    + res.updatedPlacedCount() + " &#CBD5E1placed instance(s) &8(zones: " + res.remainingZones() + ").");
            String target = reopenId != null ? reopenId : res.furnitureId();
            if (target != null) {
                performInspect(p, target);
            }
        } else {
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            DCMessage.sendWarning(p, res.message());
        }
    }

    private void performInspect(Player p, @Nullable String explicitId) {
        if (!MyFurnitureShulkerBridge.isAvailable()) {
            DCMessage.sendWarning(p, "MyFurniture / SCore is not loaded.");
            return;
        }
        MyFurnitureShulkerBridge.InspectData data = mfBridge.inspectAimed(p, explicitId);
        if (data == null) {
            p.sendActionBar(ColorUtil.toComponent("&#FCA5A5✦ Look at any MyFurniture piece to open Chat Editor ✦"));
            return;
        }
        sendInteractiveChatEditor(p, data);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.35f);
    }

    private void sendInteractiveChatEditor(Player p, MyFurnitureShulkerBridge.InspectData data) {
        String id = data.furnitureId();
        p.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
        DCMessage.sendGeneral(p, "Shulker Editor: &#FFFFFF" + id + " &#CBD5E1(" + data.placedCount() + " placed on server)");
        p.sendMessage(ColorUtil.colorize("  &7Config: &#38BDF8" + data.configPath()));

        if (data.zones().isEmpty()) {
            p.sendMessage(ColorUtil.colorize("  &#FACC15• No boundingBoxZones configured (0 shulkers)."));
        } else {
            int microCount = 0;
            List<MyFurnitureShulkerBridge.ZoneSnapshot> boxZones = new ArrayList<>();
            for (MyFurnitureShulkerBridge.ZoneSnapshot z : data.zones().values()) {
                double dx = Math.abs(z.to()[0] - z.from()[0]);
                double dy = Math.abs(z.to()[1] - z.from()[1]);
                double dz = Math.abs(z.to()[2] - z.from()[2]);
                if (data.zones().size() > 6 && dx <= 3.1 && dy <= 3.1 && dz <= 3.1) {
                    microCount++;
                } else {
                    boxZones.add(z);
                }
            }
            for (MyFurnitureShulkerBridge.ZoneSnapshot z : boxZones) {
                boolean isAimed = z.zoneId().equals(data.aimedZoneId());
                String prefix = isAimed ? "  &#FACC15▶ Zone '" + z.zoneId() + "' " : "  &7• Zone '" + z.zoneId() + "' ";
                String coords = "&#FFFFFF[" + fmt(z.from()) + "] &#CBD5E1-> &#FFFFFF[" + fmt(z.to()) + "] ";

                Component editBtn = ColorUtil.toComponent("&#38BDF8[Edit]")
                        .hoverEvent(HoverEvent.showText(ColorUtil.toComponent("&7Pre-fill &#FFFFFF/shulkerwand setzone &7coords in chat")))
                        .clickEvent(ClickEvent.suggestCommand("/shulkerwand setzone " + id + " " + z.zoneId() + " "
                                + z.from()[0] + " " + z.from()[1] + " " + z.from()[2] + " "
                                + z.to()[0] + " " + z.to()[1] + " " + z.to()[2]));

                Component delBtn = ColorUtil.toComponent("&#EF4444[Remove]")
                        .hoverEvent(HoverEvent.showText(ColorUtil.toComponent("&#FCA5A5Delete zone '" + z.zoneId() + "' from YAML & update all server instances")))
                        .clickEvent(ClickEvent.runCommand("/shulkerwand delzone " + id + " " + z.zoneId()));

                Component row = ColorUtil.toComponent(prefix + coords)
                        .append(editBtn)
                        .append(Component.text(" "))
                        .append(delBtn);
                p.sendMessage(row);
            }
            if (microCount > 0) {
                p.sendMessage(ColorUtil.colorize("  &7• &#FFFFFF" + microCount
                        + " &#CBD5E1individual shulker point(s) &8(Left-Click any in-world to remove)"));
            }
        }

        boolean inPlace = placeModePlayers.contains(p.getUniqueId());
        Component modeBtn = ColorUtil.toComponent(inPlace ? "  &#4ADE80[Mode: +Place]" : "  &#FCA5A5[Mode: -Remove]")
                .hoverEvent(HoverEvent.showText(ColorUtil.toComponent("&7Toggle between Remove Shulker and Place Single Shulker mode (also Press [F])")))
                .clickEvent(ClickEvent.runCommand("/shulkerwand mode " + id));

        Component fillBtn = ColorUtil.toComponent("&#38BDF8[Fill Gaps]")
                .hoverEvent(HoverEvent.showText(ColorUtil.toComponent("&7Auto-fill hollow interior gaps at seat/surface height on &#FFFFFF" + id)))
                .clickEvent(ClickEvent.runCommand("/shulkerwand fill " + id));

        Component addBtn = ColorUtil.toComponent("&#0CBF93[+1x1x1 Box]")
                .hoverEvent(HoverEvent.showText(ColorUtil.toComponent("&7Adds a 0..16 shulker zone to &#FFFFFF" + id)))
                .clickEvent(ClickEvent.runCommand("/shulkerwand addzone " + id));

        Component clearBtn = ColorUtil.toComponent("&#EF4444[Clear All]")
                .hoverEvent(HoverEvent.showText(ColorUtil.toComponent("&#FCA5A5Remove every shulker zone from &#FFFFFF" + id)))
                .clickEvent(ClickEvent.runCommand("/shulkerwand clearzones " + id));

        Component undoBtn = ColorUtil.toComponent("&#FDE047[Undo (" + data.undoCount() + ")]")
                .hoverEvent(HoverEvent.showText(ColorUtil.toComponent("&7Restore previous shulker zones & refresh server")))
                .clickEvent(ClickEvent.runCommand("/shulkerwand undo " + id));

        p.sendMessage(modeBtn
                .append(Component.text(" "))
                .append(fillBtn)
                .append(Component.text(" "))
                .append(addBtn)
                .append(Component.text(" "))
                .append(clearBtn)
                .append(Component.text(" "))
                .append(undoBtn));

        if (inPlace) {
            MyFurnitureShulkerBridge.PlaceSettings cfg = mfBridge.getPlaceSettings(p.getUniqueId());
            boolean isRay = cfg.anchor == MyFurnitureShulkerBridge.PlaceAnchor.FREE_RAY;

            Component anchorRow = ColorUtil.toComponent("  &7Anchor: ")
                    .append(chipBtn("Face Snap", !isRay, "/shulkerwand anchor face " + id,
                            "&7Snap outward from aimed shulker face / seat plane"))
                    .append(Component.text(" "))
                    .append(chipBtn("Free Ray", isRay, "/shulkerwand anchor ray " + id,
                            "&7Place freely at exact crosshair ray depth (great for tiny objects!)"));
            p.sendMessage(anchorRow);

            Component distRow = ColorUtil.toComponent("  &7Step Dist (&#FFFFFF" + cfg.stepDist + "m&7): ")
                    .append(chipBtn("0.05", Math.abs(cfg.stepDist - 0.05f) < 0.005f, "/shulkerwand dist 0.05 " + id,
                            "&7Micro step offset (0.05m minimum; Face Snap clears MF's 0.35m dedupe if overlapping)"))
                    .append(Component.text(" "))
                    .append(chipBtn("0.10", Math.abs(cfg.stepDist - 0.10f) < 0.005f, "/shulkerwand dist 0.10 " + id,
                            "&7Ultra-fine step offset (0.10m)"))
                    .append(Component.text(" "))
                    .append(chipBtn("0.20", Math.abs(cfg.stepDist - 0.20f) < 0.005f, "/shulkerwand dist 0.20 " + id,
                            "&7Small step offset (auto-clamps to MF's 0.355m minimum if colliding)"))
                    .append(Component.text(" "))
                    .append(chipBtn("0.28", Math.abs(cfg.stepDist - 0.28f) < 0.005f, "/shulkerwand dist 0.28 " + id,
                            "&7Compact corner step (MF hard min between shulkers is 0.35m)"))
                    .append(Component.text(" "))
                    .append(chipBtn("0.355 Tight", Math.abs(cfg.stepDist - 0.355f) < 0.005f, "/shulkerwand dist 0.355 " + id,
                            "&7Exact tightest spacing MyFurniture's engine spawns (<0.35m gets skipped by MF)"))
                    .append(Component.text(" "))
                    .append(chipBtn("0.42", Math.abs(cfg.stepDist - 0.42f) < 0.005f, "/shulkerwand dist 0.42 " + id, "&7Default spacing"))
                    .append(Component.text(" "))
                    .append(chipBtn("0.60", Math.abs(cfg.stepDist - 0.60f) < 0.005f, "/shulkerwand dist 0.60 " + id, "&7Medium spacing"))
                    .append(Component.text(" "))
                    .append(chipBtn("0.85", Math.abs(cfg.stepDist - 0.85f) < 0.005f, "/shulkerwand dist 0.85 " + id, "&7Wide spacing"))
                    .append(Component.text(" "))
                    .append(chipBtn("-0.05", false, "/shulkerwand dist -0.05 " + id, "&7Decrease step distance by 0.05m"))
                    .append(Component.text(" "))
                    .append(chipBtn("+0.05", false, "/shulkerwand dist +0.05 " + id, "&7Increase step distance by 0.05m"));
            p.sendMessage(distRow);

            Component yRow = ColorUtil.toComponent("  &7Y Offset (&#FFFFFF" + cfg.yOffset + "m&7): ")
                    .append(chipBtn("-0.50", Math.abs(cfg.yOffset + 0.50f) < 0.005f, "/shulkerwand yoff -0.50 " + id, "&7Lower by half block"))
                    .append(Component.text(" "))
                    .append(chipBtn("-0.25", Math.abs(cfg.yOffset + 0.25f) < 0.005f, "/shulkerwand yoff -0.25 " + id, "&7Lower by quarter block"))
                    .append(Component.text(" "))
                    .append(chipBtn("-0.10", Math.abs(cfg.yOffset + 0.10f) < 0.005f, "/shulkerwand yoff -0.10 " + id, "&7Slightly lower"))
                    .append(Component.text(" "))
                    .append(chipBtn("-0.05", Math.abs(cfg.yOffset + 0.05f) < 0.005f, "/shulkerwand yoff -0.05 " + id, "&7Set Y offset to -0.05m"))
                    .append(Component.text(" "))
                    .append(chipBtn("0", Math.abs(cfg.yOffset) < 0.005f, "/shulkerwand yoff 0 " + id, "&7Reset Y offset"))
                    .append(Component.text(" "))
                    .append(chipBtn("+0.05", Math.abs(cfg.yOffset - 0.05f) < 0.005f, "/shulkerwand yoff 0.05 " + id, "&7Set Y offset to +0.05m"))
                    .append(Component.text(" "))
                    .append(chipBtn("+0.10", Math.abs(cfg.yOffset - 0.10f) < 0.005f, "/shulkerwand yoff 0.10 " + id, "&7Slightly higher"))
                    .append(Component.text(" "))
                    .append(chipBtn("+0.25", Math.abs(cfg.yOffset - 0.25f) < 0.005f, "/shulkerwand yoff 0.25 " + id, "&7Raise by quarter block"))
                    .append(Component.text(" "))
                    .append(chipBtn("+0.50", Math.abs(cfg.yOffset - 0.50f) < 0.005f, "/shulkerwand yoff 0.50 " + id, "&7Raise by half block"))
                    .append(Component.text(" "))
                    .append(chipBtn("-0.05 step", false, "/shulkerwand yoff add -0.05 " + id, "&7Nudge Y offset down by 0.05m"))
                    .append(Component.text(" "))
                    .append(chipBtn("+0.05 step", false, "/shulkerwand yoff add 0.05 " + id, "&7Nudge Y offset up by 0.05m"));
            p.sendMessage(yRow);

            if (isRay) {
                Component rayRow = ColorUtil.toComponent("  &7Ray Depth (&#FFFFFF" + cfg.rayDepth + "m&7): ")
                        .append(chipBtn("1.25m", Math.abs(cfg.rayDepth - 1.25f) < 0.01f, "/shulkerwand raydist 1.25 " + id, "&7Very close cursor depth"))
                        .append(Component.text(" "))
                        .append(chipBtn("2.25m", Math.abs(cfg.rayDepth - 2.25f) < 0.01f, "/shulkerwand raydist 2.25 " + id, "&7Default cursor depth"))
                        .append(Component.text(" "))
                        .append(chipBtn("3.25m", Math.abs(cfg.rayDepth - 3.25f) < 0.01f, "/shulkerwand raydist 3.25 " + id, "&7Medium cursor depth"))
                        .append(Component.text(" "))
                        .append(chipBtn("4.50m", Math.abs(cfg.rayDepth - 4.50f) < 0.01f, "/shulkerwand raydist 4.50 " + id, "&7Far cursor depth"))
                        .append(Component.text(" "))
                        .append(chipBtn("-0.25", false, "/shulkerwand raydist add -0.25 " + id, "&7Pull ray depth 0.25m closer"))
                        .append(Component.text(" "))
                        .append(chipBtn("+0.25", false, "/shulkerwand raydist add 0.25 " + id, "&7Push ray depth 0.25m further"));
                p.sendMessage(rayRow);
            }
        }
        p.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
    }

    private static Component chipBtn(String label, boolean active, String command, String hover) {
        String prefix = active ? "&#4ADE80&l[" + label + "]" : "&#CBD5E1[" + label + "]";
        return ColorUtil.toComponent(prefix)
                .hoverEvent(HoverEvent.showText(ColorUtil.toComponent(hover)))
                .clickEvent(ClickEvent.runCommand(command));
    }

    private static String fmt(double[] v) {
        return trimNum(v[0]) + ", " + trimNum(v[1]) + ", " + trimNum(v[2]);
    }

    private static String trimNum(double d) {
        if (Math.abs(d - Math.rint(d)) < 0.001) return String.valueOf((long) Math.rint(d));
        return String.valueOf(d);
    }

    private boolean removeBukkitInvisibleShulker(Player p) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        World w = eye.getWorld();
        if (w == null) return false;

        Shulker closest = null;
        double bestDistSq = 5.5 * 5.5;
        for (Entity ent : w.getNearbyEntities(eye, 5.5, 5.5, 5.5)) {
            if (!(ent instanceof Shulker s) || !s.isValid()) continue;
            if (!s.isInvisible()) continue;
            BoundingBox box = s.getBoundingBox().clone().expand(0.28);
            RayTraceResult hit = box.rayTrace(eye.toVector(), dir, 5.5);
            if (hit != null) {
                double dSq = hit.getHitPosition().distanceSquared(eye.toVector());
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    closest = s;
                }
            }
        }
        if (closest != null) {
            removeSingleShulker(p, closest);
            return true;
        }
        return false;
    }

    private void removeSingleShulker(Player p, Shulker s) {
        if (!s.isInvisible()) {
            DCMessage.sendWarning(p, "That Shulker is visible — skipped so normal mobs aren't deleted.");
            return;
        }
        Location loc = s.getLocation().clone();
        highlightedShulkerIds.remove(s.getUniqueId());
        s.remove();

        int remaining = 0;
        if (loc.getWorld() != null) {
            for (Entity ent : loc.getWorld().getNearbyEntities(loc, 5.0, 5.0, 5.0)) {
                if (ent instanceof Shulker rem && rem.isValid() && rem.isInvisible()) {
                    remaining++;
                }
            }
            loc.getWorld().playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_BREAK, 0.85f, 1.35f);
            loc.getWorld().spawnParticle(Particle.END_ROD, loc.clone().add(0, 0.5, 0), 14, 0.25, 0.25, 0.25, 0.03);
        }
        DCMessage.sendGeneral(p, "Removed invisible Shulker at &#FFFFFF("
                + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ()
                + ") &#0CBF93— &#FACC15" + remaining + " &#0CBF93invisible Shulker(s) left within 5m.");
    }

    private void tickShulkerHighlights() {
        Set<UUID> keepGlowing = new HashSet<>();
        Set<UUID> activeWandPlayers = new HashSet<>();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.isOnline() || !isHoldingShulkerWand(p)) continue;
            if (!p.hasPermission("dcessentials.admin") && !p.isOp()) continue;

            activeWandPlayers.add(p.getUniqueId());
            Location center = p.getLocation();
            World w = center.getWorld();
            if (w == null) continue;

            int bukkitCount = 0;
            for (Entity ent : w.getNearbyEntities(center, 5.0, 5.0, 5.0)) {
                if (ent instanceof Shulker s && s.isValid() && s.isInvisible()) {
                    keepGlowing.add(s.getUniqueId());
                    highlightedShulkerIds.add(s.getUniqueId());
                    if (!s.isGlowing()) {
                        s.setGlowing(true);
                    }
                    bukkitCount++;
                }
            }

            if (MyFurnitureShulkerBridge.isAvailable()) {
                playersShowingGlowBoxes.add(p.getUniqueId());
                boolean placeMode = placeModePlayers.contains(p.getUniqueId());
                MyFurnitureShulkerBridge.ScanSummary mf = mfBridge.scanAndRender(p, placeMode);
                int totalShulkers = mf.shulkerCount() + bukkitCount;
                if (placeMode) {
                    if (mf.placePreview() != null) {
                        double[] lc = mf.placePreview().localCoords();
                        if (mf.placePreview().valid()) {
                            p.sendActionBar(ColorUtil.toComponent(
                                    "&#4ADE80✦ [+PLACE] &#FFFFFF" + mf.placePreview().placed().getFurnitureID()
                                            + " &#CBD5E1@ [" + lc[0] + ", " + lc[1] + ", " + lc[2] + "] &8| [F] Mode ✦"));
                        } else {
                            p.sendActionBar(ColorUtil.toComponent(
                                    "&#FB923C✖ [BLOCKED <0.35m MF Min] &#FDE047Already a shulker <0.35m here — change Dist/Y/Anchor (Right-Click) ✖"));
                        }
                    } else {
                        p.sendActionBar(ColorUtil.toComponent(
                                "&#4ADE80✦ [+PLACE MODE] &#FBCFE8Look at furniture/gap to place (&#FFFFFF" + totalShulkers
                                        + " &#FBCFE8nearby) &8| [F] Mode ✦"));
                    }
                } else if (mf.aimed() != null) {
                    String fId = mf.aimed().placed().getFurnitureID();
                    String zId = mf.aimed().box().getId();
                    p.sendActionBar(ColorUtil.toComponent(
                            "&#FACC15✦ [-REMOVE] &#FFFFFF" + fId + " &#38BDF8[Zone '" + zId + "' • " + mf.aimed().zoneShulkerCount()
                                    + "] &#CBD5E1| Nearby: &#FFFFFF" + totalShulkers + " &8| [F] Mode ✦"));
                } else {
                    p.sendActionBar(ColorUtil.toComponent(
                            "&#EC4899✦ [-REMOVE MODE] &#FFFFFF" + totalShulkers + " &#FBCFE8shulker(s) across &#FFFFFF"
                                    + mf.furnitureCount() + " &#FBCFE8furniture &8| [F] Mode ✦"));
                }
            } else {
                p.sendActionBar(ColorUtil.toComponent(
                        "&#EC4899✦ Shulker Cleaner: &#FFFFFF" + bukkitCount + " &#FBCFE8invisible Shulker(s) glowing within 5m ✦"));
            }
        }

        // Destroy client-only glowing BlockDisplay cubes immediately when admin puts wand away
        Iterator<UUID> boxIt = playersShowingGlowBoxes.iterator();
        while (boxIt.hasNext()) {
            UUID uid = boxIt.next();
            if (activeWandPlayers.contains(uid)) continue;
            Player p = Bukkit.getPlayer(uid);
            if (p != null) {
                mfBridge.clearBoxes(p);
            }
            boxIt.remove();
        }

        Iterator<UUID> it = highlightedShulkerIds.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            if (keepGlowing.contains(id)) continue;
            Entity ent = Bukkit.getEntity(id);
            if (ent instanceof Shulker s && s.isValid()) {
                try { s.setGlowing(false); } catch (Throwable ignored) {}
            }
            it.remove();
        }
    }

    private void clearAllShulkerGlows() {
        for (UUID id : highlightedShulkerIds) {
            Entity ent = Bukkit.getEntity(id);
            if (ent instanceof Shulker s && s.isValid()) {
                try { s.setGlowing(false); } catch (Throwable ignored) {}
            }
        }
        highlightedShulkerIds.clear();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        recordedByPlayer.remove(uid);
        clickDebounceMs.remove(uid);
        playersShowingGlowBoxes.remove(uid);
        placeModePlayers.remove(uid);
        mfBridge.clearBoxes(event.getPlayer());
    }
}
