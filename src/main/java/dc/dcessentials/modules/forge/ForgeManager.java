package dc.dcessentials.modules.forge;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.database.DatabaseManager;
import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.gui.GuiHeadCatalog;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.clearance.DcXpService;
import dc.dcessentials.modules.forge.gui.ForgeGUI;
import dc.dcessentials.modules.forge.model.ForgeCategory;
import dc.dcessentials.modules.forge.model.ForgeFuelBooster;
import dc.dcessentials.modules.forge.model.ForgeIngredient;
import dc.dcessentials.modules.forge.model.ForgeRecipe;
import dc.dcessentials.modules.items.ItemModule;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.scroll.ScrollModel;
import dc.dcessentials.modules.items.scroll.ScrollType;
import dc.dcessentials.modules.items.tooltip.TooltipRenderer;
import dc.dcessentials.modules.items.util.SocketCapacityHelper;
import dc.dcessentials.modules.teleportation.KeystoneDetector;
import dc.dcessentials.modules.teleportation.KeystoneEnergyService;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import dc.dcessentials.modules.teleportation.TeleportationManager;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.text.DecimalFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Core coordinator for Phase 4: The Tech Forge (/forge).
 * Manages deterministic timed recipes, persistent SQLite/MySQL Forge slots,
 * Tesseract & vanilla fuel acceleration, Infusion Socket unlocking, Keystone tier
 * upgrades, and world station holograms near Kristoph.
 */
public class ForgeManager implements Listener {

    private static final DecimalFormat COIN_FORMAT = new DecimalFormat("#,##0");

    private final DCCosmetics plugin;
    private final Map<UUID, PlayerForgeProfile> profiles = new ConcurrentHashMap<>();
    private final Map<String, ForgeRecipe> recipes = new LinkedHashMap<>();
    private final ForgeStationRenderer stationRenderer;

    private String stationWorld = "spawn_main";
    private double stationX = -60.5;
    private double stationY = 49.0;
    private double stationZ = 54.5;
    private double bay4UnlockCost = 150000.0;
    private double bay5UnlockCost = 500000.0;
    private boolean anvilOpenForgeAtHub = true;

    private BukkitTask completionTask;

    public ForgeManager(DCCosmetics plugin) {
        this.plugin = plugin;
        this.stationRenderer = new ForgeStationRenderer(plugin, this);
    }

    public void start() {
        seedCatalystItems();
        loadOrCreateConfig();

        for (Player online : Bukkit.getOnlinePlayers()) {
            loadProfileAsync(online);
        }

        if (completionTask != null) {
            completionTask.cancel();
        }
        this.completionTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllBays, 20L, 20L);
        this.stationRenderer.start();
    }

    public void reload() {
        seedCatalystItems();
        loadOrCreateConfig();
        stationRenderer.resetAnchor();
        for (Player online : Bukkit.getOnlinePlayers()) {
            refreshOpenForgeGui(online);
        }
    }

    public void shutdown() {
        if (completionTask != null) {
            completionTask.cancel();
            completionTask = null;
        }
        stationRenderer.stop();

        DatabaseManager db = plugin.getDatabaseManager();
        for (PlayerForgeProfile profile : profiles.values()) {
            if (db != null) {
                db.saveForgeProfile(profile, true);
            }
        }
        profiles.clear();
    }

    public Location getConfiguredStationOrigin() {
        World w = Bukkit.getWorld(stationWorld);
        if (w == null) return null;
        return new Location(w, stationX, stationY, stationZ);
    }

    public ForgeStationRenderer getStationRenderer() {
        return stationRenderer;
    }

    public double getBayUnlockCost(int targetBayCount) {
        if (targetBayCount == 4) return bay4UnlockCost;
        if (targetBayCount == 5) return bay5UnlockCost;
        return 0.0;
    }

    public ForgeRecipe getRecipe(String id) {
        if (id == null) return null;
        return recipes.get(id.toLowerCase(Locale.ROOT));
    }

    public Collection<ForgeRecipe> getRecipes() {
        return Collections.unmodifiableCollection(recipes.values());
    }

    public List<ForgeRecipe> getRecipes(ForgeCategory category) {
        List<ForgeRecipe> out = new ArrayList<>();
        for (ForgeRecipe recipe : recipes.values()) {
            if (recipe.getCategory() == category) {
                out.add(recipe);
            }
        }
        return out;
    }

    public PlayerForgeProfile getProfile(Player player) {
        if (player == null) return null;
        PlayerForgeProfile profile = profiles.computeIfAbsent(player.getUniqueId(), PlayerForgeProfile::new);
        if (!profile.isLoaded()) {
            loadProfileAsync(player);
        }
        return profile;
    }

    public PlayerForgeProfile getProfileIfLoaded(UUID uuid) {
        if (uuid == null) return null;
        return profiles.get(uuid);
    }

    private void loadProfileAsync(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        PlayerForgeProfile profile = profiles.computeIfAbsent(uuid, PlayerForgeProfile::new);
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null) {
            profile.setLoaded(true);
            return;
        }
        db.loadForgeProfile(profile, () -> {
            int newlyReady = 0;
            int totalReady = 0;
            for (int i = 0; i < profile.getUnlockedBays(); i++) {
                ForgeSlotState bay = profile.getBay(i);
                if (bay == null) continue;
                if (bay.tickCompletion()) {
                    newlyReady++;
                }
                if (bay.getStatus() == ForgeSlotState.Status.READY) {
                    totalReady++;
                }
            }
            if (newlyReady > 0) {
                db.saveForgeProfile(profile, false);
            }
            if (totalReady > 0 && player.isOnline()) {
                int finalReady = totalReady;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!player.isOnline()) return;
                    sendForgeReadyNotification(player, finalReady);
                }, 40L);
            }
        });
    }

    private void tickAllBays() {
        long now = System.currentTimeMillis();
        DatabaseManager db = plugin.getDatabaseManager();

        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerForgeProfile profile = profiles.get(player.getUniqueId());
            if (profile == null || !profile.isLoaded()) continue;

            boolean anyCompleted = false;
            boolean anyActive = false;

            for (int i = 0; i < profile.getUnlockedBays(); i++) {
                ForgeSlotState bay = profile.getBay(i);
                if (bay == null) continue;

                if (bay.getStatus() == ForgeSlotState.Status.FORGING) {
                    if (now >= bay.getEndsAt()) {
                        bay.setStatus(ForgeSlotState.Status.READY);
                        anyCompleted = true;
                        ForgeRecipe recipe = getRecipe(bay.getRecipeId());
                        String label = recipe != null ? recipe.getName() : bay.getRecipeId();
                        sendBayCompleteAlert(player, bay.getBayIndex() + 1, label);
                    } else {
                        anyActive = true;
                    }
                }
            }

            if (anyCompleted && db != null) {
                db.saveForgeProfile(profile, false);
            }
            if (anyActive || anyCompleted) {
                refreshOpenForgeGui(player);
            }
        }
    }

    private void sendBayCompleteAlert(Player player, int bayNumber, String recipeName) {
        if (player == null || !player.isOnline()) return;
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.35f);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.4f);

        String base = DCMessage.general(
                "Forge Bay &f#" + bayNumber + " &#0CBF93completed crafting &f" + recipeName + "&#0CBF93! "
        );
        TextComponent msg = new TextComponent(TextComponent.fromLegacyText(ColorUtil.colorize(base)));
        TextComponent btn = new TextComponent(TextComponent.fromLegacyText(ColorUtil.colorize("&#FBBF24[Open /forge]")));
        btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/forge"));
        btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ColorUtil.colorize("&7Click to claim your finished Forge item!")).create()));
        msg.addExtra(btn);
        player.spigot().sendMessage(msg);
    }

    private void sendForgeReadyNotification(Player player, int readyCount) {
        if (player == null || !player.isOnline()) return;
        String base = DCMessage.info(
                "You have &f" + readyCount + " &#BAE6FDfinished Forge craft"
                        + (readyCount == 1 ? "" : "s") + " waiting at The Tech Forge! "
        );
        TextComponent msg = new TextComponent(TextComponent.fromLegacyText(ColorUtil.colorize(base)));
        TextComponent btn = new TextComponent(TextComponent.fromLegacyText(ColorUtil.colorize("&#10B981[Claim in /forge]")));
        btn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/forge"));
        btn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(ColorUtil.colorize("&7Click to open The Tech Forge")).create()));
        msg.addExtra(btn);
        player.spigot().sendMessage(msg);
    }

    public void openGui(Player player) {
        openGui(player, ForgeCategory.BAYS);
    }

    public void openGui(Player player, ForgeCategory category) {
        if (player == null || !player.isOnline()) return;
        GemShopGuiFrame.captureOpenParent(player);
        PlayerForgeProfile profile = getProfile(player);
        ForgeGUI gui = new ForgeGUI(plugin, this, player, profile, category != null ? category : ForgeCategory.BAYS);
        GemShopGuiFrame.transition(player, gui.getInventory());
        player.playSound(player.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.7f, 1.15f);
    }

    public void refreshOpenForgeGui(Player player) {
        if (player == null || !player.isOnline()) return;
        InventoryHolder holder = player.getOpenInventory().getTopInventory().getHolder();
        if (holder instanceof ForgeGUI gui && gui.isAutoRefreshTab()) {
            GemShopGuiFrame.refreshInPlace(player, gui, gui::render);
        }
    }

    // -------------------------------------------------------------------------
    // Listeners (Lifecycle, Station Anvil Interaction & ForgeGUI Dispatch)
    // -------------------------------------------------------------------------

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        loadProfileAsync(event.getPlayer());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        PlayerForgeProfile profile = profiles.remove(uuid);
        if (profile != null && plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveForgeProfile(profile, false);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onStationInteract(PlayerInteractEvent event) {
        if (!anvilOpenForgeAtHub) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (event.getHand() != EquipmentSlot.HAND) return;

        Block clicked = event.getClickedBlock();
        if (clicked == null || !stationRenderer.isTechForgeBlock(clicked)) return;

        Player player = event.getPlayer();
        if (player.isSneaking()) return;

        event.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                openGui(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onForgeInventoryClick(InventoryClickEvent event) {
        InventoryHolder topHolder = event.getView().getTopInventory().getHolder();
        if (!(topHolder instanceof ForgeGUI gui)) return;

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!player.getUniqueId().equals(gui.getViewer().getUniqueId())) return;

        gui.handleClick(event);
    }

    // -------------------------------------------------------------------------
    // Core Atomic Crafting & Infusion Operations
    // -------------------------------------------------------------------------

    public boolean startRecipe(Player player, String recipeId, int preferredBayIndex, int stagedInventorySlot) {
        ForgeRecipe recipe = getRecipe(recipeId);
        if (player == null || recipe == null) return false;

        PlayerForgeProfile profile = getProfile(player);
        ForgeSlotState bay = (preferredBayIndex >= 0 && preferredBayIndex < profile.getUnlockedBays())
                ? profile.getBay(preferredBayIndex)
                : profile.findFirstIdleBay();
        if (bay == null || bay.getStatus() != ForgeSlotState.Status.IDLE) {
            DCMessage.sendError(player, "All unlocked Forge bays are currently busy! Wait for one to finish or unlock more bays.");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
            return false;
        }

        // Validate staged target equipment if required
        int resolvedInputSlot = -1;
        ItemStack inputSnapshot = null;
        if (recipe.requiresTargetItem()) {
            resolvedInputSlot = resolveValidTargetSlot(player, recipe, stagedInventorySlot);
            if (resolvedInputSlot < 0) {
                ItemStack staged = stagedInventorySlot >= 0 ? player.getInventory().getItem(stagedInventorySlot) : null;
                String msg = recipe.validateTargetItem(staged);
                DCMessage.sendError(player, msg != null ? msg : "Stage an eligible item in Slot 0 first!");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
                return false;
            }
            ItemStack candidate = player.getInventory().getItem(resolvedInputSlot);
            String err = recipe.validateTargetItem(candidate);
            if (err != null) {
                DCMessage.sendError(player, err);
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
                return false;
            }
            inputSnapshot = candidate.clone();
            inputSnapshot.setAmount(1);
        }

        // Validate all ingredients
        for (ForgeIngredient ing : recipe.getIngredients()) {
            int owned = ing.countInInventory(player);
            if (owned < ing.amount()) {
                DCMessage.sendError(player, "Missing &f" + (ing.amount() - owned) + "x "
                        + ing.resolveDisplayName() + "&#FCA5A5 for &f" + recipe.getName() + "&#FCA5A5.");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
                return false;
            }
        }

        // Validate coin cost
        if (recipe.getCoinCost() > 0 && !hasCoinBalance(player, recipe.getCoinCost())) {
            DCMessage.sendError(player, "You need &f$" + formatCoins(recipe.getCoinCost())
                    + "&#FCA5A5 Coins to start &f" + recipe.getName() + "&#FCA5A5.");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
            return false;
        }

        // Atomic deduction phase (take input target first, then ingredients, then coins)
        if (recipe.requiresTargetItem()) {
            ItemStack invStack = player.getInventory().getItem(resolvedInputSlot);
            if (invStack == null || invStack.getType().isAir()) {
                return false;
            }
            if (invStack.getAmount() <= 1) {
                player.getInventory().setItem(resolvedInputSlot, null);
            } else {
                invStack.setAmount(invStack.getAmount() - 1);
            }
            profile.setStagedInventorySlot(-1);
        }

        List<ForgeIngredient> consumed = new ArrayList<>();
        for (ForgeIngredient ing : recipe.getIngredients()) {
            if (!ing.consumeFromInventory(player)) {
                // Defensive rollback if anything changed mid-tick
                for (ForgeIngredient done : consumed) {
                    done.refundToPlayer(player);
                }
                if (inputSnapshot != null) {
                    giveOrDrop(player, inputSnapshot);
                }
                DCMessage.sendError(player, "Inventory changed mid-transaction; Forge start safely cancelled.");
                return false;
            }
            consumed.add(ing);
        }

        if (recipe.getCoinCost() > 0 && !withdrawCoins(player, recipe.getCoinCost())) {
            for (ForgeIngredient done : consumed) {
                done.refundToPlayer(player);
            }
            if (inputSnapshot != null) {
                giveOrDrop(player, inputSnapshot);
            }
            DCMessage.sendError(player, "Could not withdraw &f$" + formatCoins(recipe.getCoinCost()) + "&#FCA5A5; Forge start safely refunded.");
            return false;
        }

        bay.start(recipe.getId(), recipe.getDurationMillis(), inputSnapshot);
        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveForgeProfile(profile, false);
        }

        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.9f, 1.25f);
        player.playSound(player.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 0.45f, 1.4f);
        DCMessage.sendGeneral(player, "Started crafting &f" + recipe.getName()
                + "&#0CBF93 in Forge Bay &f#" + (bay.getBayIndex() + 1)
                + "&#0CBF93 (&f" + ForgeSlotState.formatDuration(recipe.getDurationMillis()) + "&#0CBF93).");
        return true;
    }

    private int resolveValidTargetSlot(Player player, ForgeRecipe recipe, int stagedInventorySlot) {
        if (stagedInventorySlot >= 0 && stagedInventorySlot < 36) {
            ItemStack candidate = player.getInventory().getItem(stagedInventorySlot);
            if (recipe.validateTargetItem(candidate) == null) {
                return stagedInventorySlot;
            }
        }
        int held = player.getInventory().getHeldItemSlot();
        if (recipe.validateTargetItem(player.getInventory().getItem(held)) == null) {
            return held;
        }
        return -1;
    }

    public boolean applyFuel(Player player, int bayIndex, ForgeFuelBooster booster) {
        if (player == null || booster == null) return false;
        PlayerForgeProfile profile = getProfile(player);
        if (bayIndex < 0 || bayIndex >= profile.getUnlockedBays()) return false;

        ForgeSlotState bay = profile.getBay(bayIndex);
        if (bay == null || bay.getStatus() != ForgeSlotState.Status.FORGING) {
            DCMessage.sendError(player, "Select an actively forging bay to apply fuel acceleration!");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
            return false;
        }

        ForgeRecipe recipe = getRecipe(bay.getRecipeId());
        int capPct = recipe != null ? recipe.getFuelBoostCapPct() : 75;
        long maxBoostMs = Math.round(bay.getTotalDurationMs() * (capPct / 100.0));
        long boostRoom = Math.max(0L, maxBoostMs - bay.getFuelBoostMs());
        if (boostRoom <= 0L) {
            DCMessage.sendWarning(player, "Forge Bay &f#" + (bayIndex + 1)
                    + "&#FDE047 has already reached its &f" + capPct + "%&#FDE047 fuel acceleration limit.");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.8f);
            return false;
        }

        // Verify & consume booster cost
        if (booster == ForgeFuelBooster.KEYSTONE_PULSE) {
            TeleportationManager teleMgr = plugin.getTeleportationManager();
            if (teleMgr == null) return false;
            KeystoneProfile ksProf = teleMgr.getProfile(player);
            if (ksProf.getTier() == KeystoneTier.NONE) {
                DCMessage.sendError(player, "Your Keystone must be attuned before discharging charges into the Forge!");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
                return false;
            }
            int cost = booster.getKeystoneChargeCost();
            if (ksProf.usableEnergy() < cost || !ksProf.consumeEnergy(cost)) {
                DCMessage.sendError(player, "Need at least &f" + cost + " 🗲&#FCA5A5 stored Keystone energy to pulse this bay!");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
                return false;
            }
        } else {
            ForgeIngredient cost = booster.getItemCost();
            if (cost == null || !cost.consumeFromInventory(player)) {
                DCMessage.sendError(player, "Need &f1x " + booster.getDisplayName() + "&#FCA5A5 in your inventory!");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
                return false;
            }
        }

        long shaved = bay.applyFuelBoost(booster.getReductionMillis(), maxBoostMs);
        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveForgeProfile(profile, false);
        }

        player.playSound(player.getLocation(), Sound.ITEM_FIRECHARGE_USE, 0.9f, 1.25f);
        if (bay.getStatus() == ForgeSlotState.Status.READY) {
            DCMessage.sendGeneral(player, "Fuel surge from &f" + booster.getDisplayName()
                    + "&#0CBF93 finished Forge Bay &f#" + (bayIndex + 1) + "&#0CBF93 immediately!");
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.4f);
        } else {
            DCMessage.sendInfo(player, "Accelerated Forge Bay &f#" + (bayIndex + 1)
                    + "&#BAE6FD by &f" + ForgeSlotState.formatDuration(shaved)
                    + "&#BAE6FD using &f" + booster.getDisplayName() + "&#BAE6FD.");
        }
        return true;
    }

    public boolean claimBay(Player player, int bayIndex) {
        if (player == null) return false;
        PlayerForgeProfile profile = getProfile(player);
        if (bayIndex < 0 || bayIndex >= profile.getUnlockedBays()) return false;

        ForgeSlotState bay = profile.getBay(bayIndex);
        if (bay == null) return false;
        bay.tickCompletion();
        if (bay.getStatus() != ForgeSlotState.Status.READY) {
            DCMessage.sendWarning(player, "Forge Bay &f#" + (bayIndex + 1)
                    + "&#FDE047 still needs &f" + ForgeSlotState.formatDuration(bay.getRemainingMillis()) + "&#FDE047.");
            return false;
        }

        ForgeRecipe recipe = getRecipe(bay.getRecipeId());
        if (recipe == null) {
            ItemStack refund = bay.deserializeInputItem();
            if (refund != null) giveOrDrop(player, refund);
            bay.reset();
            if (plugin.getDatabaseManager() != null) plugin.getDatabaseManager().saveForgeProfile(profile, false);
            return false;
        }

        ItemStack output = buildClaimOutput(player, recipe, bay);
        if (output == null || output.getType().isAir()) {
            DCMessage.sendError(player, "Could not construct recipe result for &f" + recipe.getName() + "&#FCA5A5; contact staff.");
            return false;
        }

        bay.reset();
        profile.incrementTotalForged();
        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveForgeProfile(profile, false);
        }

        giveOrDrop(player, output);

        if (recipe.getClearanceXp() > 0 && plugin.getDcXpService() != null) {
            plugin.getDcXpService().grantRawDcXp(player, recipe.getClearanceXp(), "Tech Forge: " + recipe.getName());
        }

        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.3f);
        DCMessage.sendGeneral(player, "Claimed &f" + recipe.getName() + "&#0CBF93 from Forge Bay &f#" + (bayIndex + 1) + "&#0CBF93!");
        return true;
    }

    public boolean cancelBay(Player player, int bayIndex) {
        if (player == null) return false;
        PlayerForgeProfile profile = getProfile(player);
        if (bayIndex < 0 || bayIndex >= profile.getUnlockedBays()) return false;

        ForgeSlotState bay = profile.getBay(bayIndex);
        if (bay == null || bay.getStatus() == ForgeSlotState.Status.IDLE) return false;

        if (bay.getStatus() == ForgeSlotState.Status.READY) {
            return claimBay(player, bayIndex);
        }

        ForgeRecipe recipe = getRecipe(bay.getRecipeId());
        ItemStack inputRefund = bay.deserializeInputItem();
        bay.reset();
        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveForgeProfile(profile, false);
        }

        if (inputRefund != null) {
            giveOrDrop(player, inputRefund);
        }
        if (recipe != null) {
            for (ForgeIngredient ing : recipe.getIngredients()) {
                ing.refundToPlayer(player);
            }
            if (recipe.getCoinCost() > 0) {
                depositCoins(player, recipe.getCoinCost());
            }
        }

        player.playSound(player.getLocation(), Sound.BLOCK_LAVA_EXTINGUISH, 0.7f, 1.0f);
        DCMessage.sendInfo(player, "Cancelled Forge Bay &f#" + (bayIndex + 1)
                + "&#BAE6FD. All materials, target equipment, and Coins were refunded.");
        return true;
    }

    public boolean unlockNextBay(Player player) {
        if (player == null) return false;
        PlayerForgeProfile profile = getProfile(player);
        int current = profile.getUnlockedBays();
        if (current >= PlayerForgeProfile.MAX_BAYS) {
            DCMessage.sendInfo(player, "All &f" + PlayerForgeProfile.MAX_BAYS + "&#BAE6FD Forge bays are already unlocked!");
            return false;
        }
        int next = current + 1;
        double cost = getBayUnlockCost(next);
        if (cost > 0 && !hasCoinBalance(player, cost)) {
            DCMessage.sendError(player, "Unlocking Forge Bay &f#" + next + "&#FCA5A5 costs &f$" + formatCoins(cost) + "&#FCA5A5.");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1.0f, 0.8f);
            return false;
        }
        if (cost > 0 && !withdrawCoins(player, cost)) {
            DCMessage.sendError(player, "Transaction declined while unlocking Forge Bay &f#" + next + "&#FCA5A5.");
            return false;
        }

        profile.setUnlockedBays(next);
        if (plugin.getDatabaseManager() != null) {
            plugin.getDatabaseManager().saveForgeProfile(profile, false);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.35f);
        DCMessage.sendGeneral(player, "Unlocked Forge Bay &f#" + next + "&#0CBF93! You now have &f" + next + "/" + PlayerForgeProfile.MAX_BAYS + "&#0CBF93 bays.");
        return true;
    }

    // -------------------------------------------------------------------------
    // Output Assembly & Socket/Keystone Preservation
    // -------------------------------------------------------------------------

    private ItemStack buildClaimOutput(Player player, ForgeRecipe recipe, ForgeSlotState bay) {
        ItemModule mod = plugin.getItemModule();
        if (recipe.getResultType() == ForgeRecipe.ResultType.UPGRADE_KEYSTONE) {
            ItemStack upgraded = createRecipeResultItem(recipe.getResultId(), 1);
            if (upgraded == null) return bay.deserializeInputItem();

            ItemStack original = bay.deserializeInputItem();
            if (original != null) {
                List<String> scrolls = KeystoneDetector.socketedScrolls(original);
                int extraSockets = SocketCapacityHelper.getExtraSocketCount(original, ScrollType.KEYSTONE);

                if (!scrolls.isEmpty()) {
                    KeystoneDetector.writeSocketedScrolls(upgraded, scrolls);
                }
                if (extraSockets > 0 && mod != null && mod.getItemRegistry() != null) {
                    DCEItem targetDce = mod.getItemRegistry().getItem(mod.getItemRegistry().getItemId(upgraded));
                    for (int i = 0; i < extraSockets; i++) {
                        SocketCapacityHelper.addExtraSocket(targetDce, upgraded, ScrollType.KEYSTONE);
                    }
                }
                preserveCosmeticTag(original, upgraded);
            }

            if (mod != null && mod.getItemRegistry() != null && mod.getItemRegistry().isDCEItem(upgraded)) {
                DCEItem dce = mod.getItemRegistry().getItem(mod.getItemRegistry().getItemId(upgraded));
                if (dce != null) {
                    TooltipRenderer.renderItem(dce, upgraded, mod.getScrollRegistry());
                }
            }
            return upgraded;
        }

        if (recipe.getResultType() == ForgeRecipe.ResultType.UNLOCK_SOCKET) {
            ItemStack target = bay.deserializeInputItem();
            if (target == null || target.getType().isAir()) return null;

            ScrollType socketType = recipe.getUnlockSocketType();
            if (mod != null && mod.getItemRegistry() != null) {
                if (!mod.getItemRegistry().isDCEItem(target) && ItemRegistry.isEligibleEquipment(target.getType())) {
                    mod.getItemRegistry().initializeDefaultEquipment(target);
                }
                DCEItem dce = mod.getItemRegistry().isDCEItem(target)
                        ? mod.getItemRegistry().getItem(mod.getItemRegistry().getItemId(target))
                        : null;
                SocketCapacityHelper.addExtraSocket(dce, target, socketType);
                if (dce != null) {
                    TooltipRenderer.renderItem(dce, target, mod.getScrollRegistry());
                }
            }
            return target;
        }

        return createRecipeResultItem(recipe.getResultId(), recipe.getResultAmount());
    }

    private void preserveCosmeticTag(ItemStack from, ItemStack to) {
        if (from == null || to == null || !from.hasItemMeta() || to.getItemMeta() == null) return;
        ItemMeta fromMeta = from.getItemMeta();
        ItemMeta toMeta = to.getItemMeta();
        PersistentDataContainer fromPdc = fromMeta.getPersistentDataContainer();
        PersistentDataContainer toPdc = toMeta.getPersistentDataContainer();

        NamespacedKey idKey = new NamespacedKey(plugin, "cosmetic_id");
        NamespacedKey colorKey = new NamespacedKey(plugin, "cosmetic_color");
        if (fromPdc.has(idKey, PersistentDataType.STRING)) {
            toPdc.set(idKey, PersistentDataType.STRING, fromPdc.get(idKey, PersistentDataType.STRING));
            if (fromPdc.has(colorKey, PersistentDataType.STRING)) {
                toPdc.set(colorKey, PersistentDataType.STRING, fromPdc.get(colorKey, PersistentDataType.STRING));
            }
            to.setItemMeta(toMeta);
        }
    }

    // -------------------------------------------------------------------------
    // Anti-Dupe / Anti-Inflation Deterministic Salvage Sink
    // -------------------------------------------------------------------------

    public record SalvagePlan(
            boolean valid,
            String reason,
            String displayName,
            dc.dcessentials.modules.items.model.ItemRarity rarity,
            boolean requiresConfirm,
            Map<String, Integer> catalystYields
    ) {}

    public SalvagePlan previewSalvage(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return new SalvagePlan(false, "Stage a DCE gear item or Scroll first.", "", null, false, Map.of());
        }
        if (stack.getAmount() > 1) {
            return new SalvagePlan(false, "Salvage 1 item at a time (unstack to 1).", "", null, false, Map.of());
        }
        ItemModule mod = plugin.getItemModule();
        if (mod == null || mod.getItemRegistry() == null) {
            return new SalvagePlan(false, "Item engine unavailable.", "", null, false, Map.of());
        }

        dc.dcessentials.modules.items.model.ItemRarity rarity = null;
        String itemName = null;
        String idLower = "";

        if (mod.getItemRegistry().isDCEItem(stack)) {
            String dceId = mod.getItemRegistry().getItemId(stack);
            DCEItem def = dceId != null ? mod.getItemRegistry().getItem(dceId) : null;
            if (def == null) {
                return new SalvagePlan(false, "Unrecognized custom item definition.", "", null, false, Map.of());
            }
            var cat = def.getCategory();
            boolean salvageableCat = switch (cat) {
                case WEAPON, ARMOR, TOOL, ACCESSORY, KEYSTONE, COSMETIC -> true;
                default -> false;
            };
            if (!salvageableCat) {
                return new SalvagePlan(false, cat.getDisplayName() + " items cannot be salvaged.", "", null, false, Map.of());
            }
            rarity = def.getRarity();
            itemName = def.getDisplayName() != null ? def.getDisplayName() : dceId;
            idLower = dceId.toLowerCase(Locale.ROOT);
        } else if (mod.getScrollRegistry() != null && mod.getScrollRegistry().isScrollItem(stack)) {
            String scId = mod.getScrollRegistry().getScrollId(stack);
            ScrollModel sc = scId != null ? mod.getScrollRegistry().getScroll(scId) : null;
            if (sc == null) {
                return new SalvagePlan(false, "Unrecognized scroll definition.", "", null, false, Map.of());
            }
            rarity = dc.dcessentials.modules.items.model.ItemRarity.fromString(sc.getRarity());
            itemName = sc.getName();
            idLower = scId.toLowerCase(Locale.ROOT);
        } else {
            return new SalvagePlan(false, "Only DCE Gear, Keystones, or Scrolls can be salvaged.", "", null, false, Map.of());
        }

        Map<String, Integer> yields = new LinkedHashMap<>();
        boolean confirm = false;
        switch (rarity) {
            case COMMON, UNCOMMON -> yields.put("tesseract_cube", 1);
            case RARE -> {
                yields.put("chrono_ember", 1);
                yields.put("tesseract_cube", 1);
            }
            case EPIC -> {
                yields.put("void_tempered_alloy", 1);
                yields.put("infusion_catalyst", 1);
                if (idLower.contains("sovereign") || idLower.contains("slayer") || idLower.contains("chronolith")) {
                    yields.put("sovereign_seal_fragment", 1);
                }
            }
            case LEGENDARY -> {
                confirm = true;
                yields.put("void_tempered_alloy", 2);
                yields.put("infusion_catalyst", 1);
                yields.put("sovereign_seal_fragment", 1);
            }
            case MASTERY -> {
                confirm = true;
                yields.put("void_tempered_alloy", 3);
                yields.put("infusion_catalyst", 2);
                yields.put("sovereign_seal_fragment", 2);
            }
        }
        return new SalvagePlan(true, "", itemName != null ? itemName : idLower, rarity, confirm, yields);
    }

    public boolean salvageInventorySlot(Player player, int invSlot, boolean confirmed) {
        if (player == null || !player.isOnline()) return false;
        if (invSlot < 0 || invSlot >= 36) {
            DCMessage.sendError(player, "Stage an item from your main inventory/hotbar first.");
            return false;
        }
        ItemStack target = player.getInventory().getItem(invSlot);
        SalvagePlan plan = previewSalvage(target);
        if (!plan.valid()) {
            DCMessage.sendError(player, plan.reason());
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.9f, 0.8f);
            return false;
        }
        if (plan.requiresConfirm() && !confirmed) {
            DCMessage.sendWarning(player, "&f" + plan.rarity().getDisplayName() + " &#FDE047item protection! Shift-Click Salvage (or run &f/forge salvage confirm&#FDE047) to confirm dismantling.");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.9f, 0.9f);
            return false;
        }

        // Consume atomically before granting yields to close any inventory duplication race.
        player.getInventory().setItem(invSlot, null);
        PlayerForgeProfile profile = profiles.get(player.getUniqueId());
        if (profile != null && profile.getStagedInventorySlot() == invSlot) {
            profile.setStagedInventorySlot(-1);
        }

        List<String> yieldText = new ArrayList<>();
        for (Map.Entry<String, Integer> e : plan.catalystYields().entrySet()) {
            ItemStack cat = createRecipeResultItem(e.getKey(), e.getValue());
            if (cat == null) continue;
            Map<Integer, ItemStack> left = player.getInventory().addItem(cat);
            for (ItemStack extra : left.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), extra);
            }
            yieldText.add("&f" + e.getValue() + "x " + formatCatalystLabel(e.getKey()));
        }

        player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.9f, 1.15f);
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.3f);

        var dcXp = plugin.getDcXpService();
        if (dcXp != null) {
            dcXp.incrementFeatCounter(player, "forge_salvaged", 1, new int[]{1, 5, 15, 30, 50}, 15, "Forge Salvage");
        }

        DCMessage.sendGeneral(player, "Salvaged &f" + plan.displayName() + " &#0CBF93into " + String.join("&#0CBF93, ", yieldText) + "&#0CBF93.");
        return true;
    }

    public static String formatCatalystLabel(String id) {
        if (id == null) return "Catalyst";
        return switch (id.toLowerCase(Locale.ROOT)) {
            case "tesseract_cube" -> "Tesseract Cube";
            case "chrono_ember" -> "Chrono Ember";
            case "infusion_catalyst" -> "Infusion Catalyst";
            case "void_tempered_alloy" -> "Void Alloy";
            case "sovereign_seal_fragment" -> "Seal Fragment";
            default -> id;
        };
    }

    public ItemStack createRecipeResultItem(String id, int amount) {
        if (id == null || id.isBlank()) return null;
        int clamped = Math.max(1, amount);
        ItemModule mod = plugin.getItemModule();
        if (mod != null) {
            if (mod.getItemRegistry() != null) {
                ItemStack dce = mod.getItemRegistry().createItemStack(id, clamped);
                if (dce != null) return dce;
            }
            if (mod.getScrollRegistry() != null) {
                ItemStack scroll = mod.getScrollRegistry().createScrollItem(id, clamped);
                if (scroll != null) return scroll;
            }
        }
        return null;
    }

    public ItemStack buildGuiRecipeHead(ForgeRecipe recipe) {
        if (recipe == null) {
            return GemShopGuiFrame.createHead(GuiHeadCatalog.HUB_CUBE, "&7Forge Recipe", null, false);
        }
        String headTex = GuiHeadCatalog.resolveForgeRecipeHead(recipe.getId(), recipe.getResultId(), recipe.getIconHeadTexture());
        return GemShopGuiFrame.createHead(headTex, recipe.getName(), null, false);
    }

    public ItemStack buildRecipePreviewIcon(ForgeRecipe recipe, ForgeSlotState slot) {
        if (recipe == null) {
            return GemShopGuiFrame.createHead(GuiHeadCatalog.HUB_CUBE, "&7Recipe", null, false);
        }
        if (recipe.getResultType() == ForgeRecipe.ResultType.DCE_ITEM
                || recipe.getResultType() == ForgeRecipe.ResultType.UPGRADE_KEYSTONE) {
            ItemStack item = createRecipeResultItem(recipe.getResultId(), recipe.getResultAmount());
            if (item != null) return item;
        }
        if (recipe.getResultType() == ForgeRecipe.ResultType.UNLOCK_SOCKET && slot != null) {
            ItemStack input = slot.deserializeInputItem();
            if (input != null && !input.getType().isAir()) {
                return input;
            }
        }
        String headTex = GuiHeadCatalog.resolveForgeRecipeHead(recipe.getId(), recipe.getResultId(), recipe.getIconHeadTexture());
        return GemShopGuiFrame.createHead(headTex, recipe.getName(), null, false);
    }

    // -------------------------------------------------------------------------
    // Vault / Economy & Inventory Utilities
    // -------------------------------------------------------------------------

    public boolean hasCoinBalance(Player player, double amount) {
        if (amount <= 0) return true;
        return getCoinBalance(player) >= amount;
    }

    public double getCoinBalance(Player player) {
        if (player == null) return 0.0;
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Vault")) {
                Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
                var rsp = Bukkit.getServicesManager().getRegistration(econClass);
                if (rsp != null && rsp.getProvider() != null) {
                    Object res = econClass.getMethod("getBalance", OfflinePlayer.class).invoke(rsp.getProvider(), player);
                    if (res instanceof Number num) {
                        return num.doubleValue();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return 0.0;
    }

    public boolean withdrawCoins(Player player, double amount) {
        if (amount <= 0) return true;
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Vault")) {
                Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
                var rsp = Bukkit.getServicesManager().getRegistration(econClass);
                if (rsp != null && rsp.getProvider() != null) {
                    Object econ = rsp.getProvider();
                    Object resp = econClass.getMethod("withdrawPlayer", OfflinePlayer.class, double.class)
                            .invoke(econ, player, amount);
                    return isEconomySuccess(resp);
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public void depositCoins(Player player, double amount) {
        if (player == null || amount <= 0) return;
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Vault")) {
                Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
                var rsp = Bukkit.getServicesManager().getRegistration(econClass);
                if (rsp != null && rsp.getProvider() != null) {
                    econClass.getMethod("depositPlayer", OfflinePlayer.class, double.class)
                            .invoke(rsp.getProvider(), player, amount);
                    return;
                }
            }
        } catch (Throwable ignored) {}
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "cmi money give " + player.getName() + " " + Math.round(amount));
    }

    private boolean isEconomySuccess(Object economyResponse) {
        if (economyResponse == null) return false;
        try {
            Object success = economyResponse.getClass().getMethod("transactionSuccess").invoke(economyResponse);
            return success instanceof Boolean b && b;
        } catch (Throwable t) {
            return false;
        }
    }

    private void giveOrDrop(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.getType().isAir()) return;
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
        for (ItemStack extra : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), extra);
        }
    }

    public static String formatCoins(double amount) {
        return COIN_FORMAT.format(Math.max(0.0, amount));
    }

    public static String rarityColor(String rarityTag) {
        if (rarityTag == null) return "&7";
        return switch (rarityTag.toUpperCase(Locale.ROOT)) {
            case "UNCOMMON" -> "&#55FF55";
            case "RARE" -> "&#0098FF";
            case "EPIC" -> "&#8A00FF";
            case "LEGENDARY" -> "&#FFD700";
            case "MASTERY" -> "&#FF5555";
            default -> "&7";
        };
    }

    // -------------------------------------------------------------------------
    // Catalyst Seeding & forge.yml Config Loader
    // -------------------------------------------------------------------------

    private void seedCatalystItems() {
        File itemsDir = new File(plugin.getDataFolder(), "items/ingredient");
        if (!itemsDir.exists()) {
            itemsDir.mkdirs();
        }
        boolean added = false;
        added |= writeItemYamlIfAbsent(new File(itemsDir, "chrono_ember.yml"),
                "id: chrono_ember\n"
                + "version: 1\n"
                + "material: BLAZE_POWDER\n"
                + "name: 'Chrono Ember'\n"
                + "rarity: RARE\n"
                + "category: INGREDIENT\n"
                + "stars: 2\n"
                + "lore:\n"
                + "- '<#F59E0B>&lTemporal Forge Catalyst'\n"
                + "- '&7Compressed starfire refined inside The Tech Forge.'\n"
                + "- '&7Essential for Keystone upgrades and Relic crafting.'\n");

        added |= writeItemYamlIfAbsent(new File(itemsDir, "void_tempered_alloy.yml"),
                "id: void_tempered_alloy\n"
                + "version: 1\n"
                + "material: NETHERITE_INGOT\n"
                + "name: 'Void-Tempered Alloy'\n"
                + "rarity: EPIC\n"
                + "category: INGREDIENT\n"
                + "stars: 3\n"
                + "lore:\n"
                + "- '<#8A00FF>&lSovereign Ingot'\n"
                + "- '&7Obsidian-forged alloy stabilized with End resonance.'\n"
                + "- '&7Forges endgame Sovereign Relics and Singularity Cores.'\n");

        added |= writeItemYamlIfAbsent(new File(itemsDir, "infusion_catalyst.yml"),
                "id: infusion_catalyst\n"
                + "version: 1\n"
                + "material: AMETHYST_SHARD\n"
                + "name: 'Infusion Catalyst'\n"
                + "rarity: EPIC\n"
                + "category: INGREDIENT\n"
                + "stars: 4\n"
                + "lore:\n"
                + "- '<#38BDF8>&lSocket Carving Matrix'\n"
                + "- '&7Precision crystal prism able to etch permanent'\n"
                + "- '&7extra Infusion Sockets inside &f/forge&7.'\n");

        added |= writeItemYamlIfAbsent(new File(itemsDir, "sovereign_seal_fragment.yml"),
                "id: sovereign_seal_fragment\n"
                + "version: 1\n"
                + "material: PRISMARINE_CRYSTALS\n"
                + "name: 'Sovereign Seal Fragment'\n"
                + "rarity: EPIC\n"
                + "category: INGREDIENT\n"
                + "stars: 4\n"
                + "lore:\n"
                + "- '<#EC4899>&lImperial Throne Splinter'\n"
                + "- '&7Shattered temporal crest dropped by The Emperor,'\n"
                + "- '&7Citadel Sentinels, and Void convergence vaults.'\n"
                + "- '&7Required in &f/forge &7for Sovereign Relics.'\n");

        if (added && plugin.getItemModule() != null && plugin.getItemModule().getItemRegistry() != null) {
            plugin.getItemModule().getItemRegistry().loadItems();
        }
    }

    private boolean writeItemYamlIfAbsent(File file, String content) {
        if (file.exists()) return false;
        try {
            java.nio.file.Files.writeString(file.toPath(), content, java.nio.charset.StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("[Forge] Failed seeding " + file.getName() + ": " + e.getMessage());
            return false;
        }
    }

    private void loadOrCreateConfig() {
        File file = new File(plugin.getDataFolder(), "forge.yml");
        if (!file.exists()) {
            writeDefaultForgeConfig(file);
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        this.stationWorld = cfg.getString("settings.station-world", "spawn_main");
        this.stationX = cfg.getDouble("settings.station-x", -60.5);
        this.stationY = cfg.getDouble("settings.station-y", 49.0);
        this.stationZ = cfg.getDouble("settings.station-z", 54.5);
        this.bay4UnlockCost = cfg.getDouble("settings.bay4-unlock-cost", 150000.0);
        this.bay5UnlockCost = cfg.getDouble("settings.bay5-unlock-cost", 500000.0);
        this.anvilOpenForgeAtHub = cfg.getBoolean("settings.anvil-open-forge-at-hub", true);

        recipes.clear();
        ConfigurationSection sec = cfg.getConfigurationSection("recipes");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection r = sec.getConfigurationSection(key);
                if (r == null) continue;
                ForgeRecipe parsed = parseRecipe(key, r);
                if (parsed != null) {
                    recipes.put(key.toLowerCase(Locale.ROOT), parsed);
                }
            }
        }
        plugin.getLogger().info("[Forge] Loaded " + recipes.size() + " deterministic Forge recipes.");
    }

    private ForgeRecipe parseRecipe(String id, ConfigurationSection r) {
        String name = r.getString("name", id);
        ForgeCategory cat = ForgeCategory.GEAR;
        try {
            cat = ForgeCategory.valueOf(r.getString("category", "GEAR").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {}

        String rarity = r.getString("rarity", "RARE").toUpperCase(Locale.ROOT);
        Material icon = Material.matchMaterial(r.getString("icon", "ANVIL").toUpperCase(Locale.ROOT));
        if (icon == null) icon = Material.ANVIL;
        String headTexture = r.getString("head-texture", null);
        long durationSec = Math.max(5L, r.getLong("duration-seconds", 300L));

        ForgeRecipe.ResultType resultType = ForgeRecipe.ResultType.DCE_ITEM;
        try {
            resultType = ForgeRecipe.ResultType.valueOf(r.getString("result-type", "DCE_ITEM").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {}

        String resultId = r.getString("result-id", id);
        int resultAmount = Math.max(1, r.getInt("result-amount", 1));

        ScrollType unlockSocket = null;
        String rawSock = r.getString("unlock-socket", null);
        if (rawSock != null && !rawSock.isBlank()) {
            try {
                unlockSocket = ScrollType.valueOf(rawSock.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {}
        }

        ForgeRecipe.InputFilter inputFilter = ForgeRecipe.InputFilter.NONE;
        try {
            inputFilter = ForgeRecipe.InputFilter.valueOf(r.getString("input-filter", "NONE").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {}

        List<ForgeIngredient> ingredients = new ArrayList<>();
        for (String token : r.getStringList("ingredients")) {
            ForgeIngredient ing = ForgeIngredient.parseToken(token);
            if (ing != null) {
                ingredients.add(ing);
            }
        }

        double coinCost = Math.max(0.0, r.getDouble("coin-cost", 0.0));
        int clearanceXp = Math.max(0, r.getInt("clearance-xp", 25));
        int fuelCap = Math.max(0, Math.min(80, r.getInt("fuel-boost-cap-pct", 75)));
        List<String> desc = r.getStringList("description");

        return new ForgeRecipe(
                id.toLowerCase(Locale.ROOT),
                name,
                cat,
                rarity,
                icon,
                headTexture,
                durationSec,
                resultType,
                resultId,
                resultAmount,
                unlockSocket,
                inputFilter,
                ingredients,
                coinCost,
                clearanceXp,
                fuelCap,
                desc
        );
    }

    private void writeDefaultForgeConfig(File file) {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("settings.station-world", "spawn_main");
        cfg.set("settings.station-x", -60.5);
        cfg.set("settings.station-y", 49.0);
        cfg.set("settings.station-z", 54.5);
        cfg.set("settings.bay4-unlock-cost", 150000);
        cfg.set("settings.bay5-unlock-cost", 500000);
        cfg.set("settings.anvil-open-forge-at-hub", true);

        // Category: KEYSTONES
        saveRecipeEntry(cfg, "condense_tesseract_cube", "Energy Cube", "KEYSTONES", "UNCOMMON",
                "PLAYER_HEAD", GuiHeadCatalog.KEYSTONE_ENERGY_CUBE, 120, "DCE_ITEM", "tesseract_cube", 1, null, "NONE",
                List.of("vanilla:DIAMOND:4", "vanilla:ENDER_PEARL:8", "vanilla:AMETHYST_SHARD:16"),
                500, 15, 75, List.of("Condense crystals into +1 🗲 Keystone fuel."));

        saveRecipeEntry(cfg, "craft_chrono_ember", "Chrono Ember", "KEYSTONES", "RARE",
                "PLAYER_HEAD", null, 300, "DCE_ITEM", "chrono_ember", 2, null, "NONE",
                List.of("vanilla:BLAZE_POWDER:16", "vanilla:MAGMA_CREAM:8", "vanilla:GOLD_BLOCK:2"),
                1500, 25, 75, List.of("Forge two superheated embers for higher recipes."));

        saveRecipeEntry(cfg, "craft_void_alloy", "Void Alloy", "KEYSTONES", "EPIC",
                "PLAYER_HEAD", null, 900, "DCE_ITEM", "void_tempered_alloy", 1, null, "NONE",
                List.of("vanilla:NETHERITE_INGOT:1", "vanilla:CRYING_OBSIDIAN:8", "dce:chrono_ember:2"),
                7500, 60, 75, List.of("Tempered alloy for Sovereign gear & Keystones."));

        saveRecipeEntry(cfg, "craft_infusion_catalyst", "Catalyst", "KEYSTONES", "EPIC",
                "PLAYER_HEAD", null, 1200, "DCE_ITEM", "infusion_catalyst", 1, null, "NONE",
                List.of("vanilla:ECHO_SHARD:4", "dce:tesseract_cube:2", "dce:chrono_ember:2"),
                10000, 75, 75, List.of("Carving crystal for extra gear Infusion Sockets."));

        saveRecipeEntry(cfg, "upgrade_chronolith", "Chronolith", "KEYSTONES", "EPIC",
                "PLAYER_HEAD", null, 3600, "UPGRADE_KEYSTONE", "chronolith", 1, null, "KEYSTONE_RARE",
                List.of("dce:chrono_ember:4", "dce:tesseract_cube:4", "vanilla:DIAMOND_BLOCK:4", "vanilla:ENDER_EYE:8"),
                25000, 200, 75, List.of("Upgrades Rare Tesseract Keystone to Chronolith.", "Preserves all socketed scrolls & extra slots."));

        saveRecipeEntry(cfg, "upgrade_singularity", "Singularity", "KEYSTONES", "LEGENDARY",
                "PLAYER_HEAD", null, 14400, "UPGRADE_KEYSTONE", "singularity", 1, null, "KEYSTONE_EPIC",
                List.of("dce:void_tempered_alloy:3", "dce:tesseract_cube:10", "vanilla:NETHER_STAR:1", "vanilla:ECHO_SHARD:16"),
                125000, 500, 75, List.of("Upgrades Epic Chronolith to Singularity tier.", "Preserves all socketed scrolls & extra slots."));

        // Category: INFUSION
        saveRecipeEntry(cfg, "unlock_combat_socket", "Combat Socket", "INFUSION", "EPIC",
                "PLAYER_HEAD", null, 1800, "UNLOCK_SOCKET", "unlock_combat", 1, "COMBAT", "SOCKETABLE_COMBAT",
                List.of("dce:infusion_catalyst:1", "dce:chrono_ember:3", "vanilla:NETHERITE_SCRAP:4"),
                35000, 120, 75, List.of("Etches +1 Combat Scroll socket on gear (max 2)."));

        saveRecipeEntry(cfg, "unlock_boon_socket", "Boon Socket", "INFUSION", "EPIC",
                "PLAYER_HEAD", null, 1800, "UNLOCK_SOCKET", "unlock_boon", 1, "MASTERY", "SOCKETABLE_MASTERY",
                List.of("dce:infusion_catalyst:1", "vanilla:EXPERIENCE_BOTTLE:32", "vanilla:LAPIS_BLOCK:4"),
                35000, 120, 75, List.of("Etches +1 Skill Boon socket on gear (max 2)."));

        saveRecipeEntry(cfg, "unlock_keystone_socket", "Matrix Socket", "INFUSION", "LEGENDARY",
                "PLAYER_HEAD", null, 7200, "UNLOCK_SOCKET", "unlock_keystone", 1, "KEYSTONE", "SOCKETABLE_KEYSTONE",
                List.of("dce:infusion_catalyst:2", "dce:void_tempered_alloy:2", "dce:tesseract_cube:6"),
                100000, 300, 75, List.of("Expands your Keystone to 4 total scroll slots."));

        saveRecipeEntry(cfg, "unlock_cosmetic_socket", "Glamour Socket", "INFUSION", "RARE",
                "PLAYER_HEAD", null, 600, "UNLOCK_SOCKET", "unlock_cosmetic", 1, "COSMETIC", "SOCKETABLE_COSMETIC",
                List.of("dce:infusion_catalyst:1", "vanilla:GOLD_INGOT:16", "vanilla:AMETHYST_SHARD:16"),
                12000, 50, 75, List.of("Unlocks a Cosmetic Glamour socket on gear."));

        // Category: GEAR
        saveRecipeEntry(cfg, "forge_stasis_core", "Stasis Core", "GEAR", "EPIC",
                "PLAYER_HEAD", null, 2700, "DCE_ITEM", "stasis_core", 1, null, "NONE",
                List.of("dce:void_tempered_alloy:1", "dce:chrono_ember:4", "vanilla:HEART_OF_THE_SEA:1", "vanilla:TOTEM_OF_UNDYING:1"),
                40000, 150, 75, List.of("Combat scroll to counter Emperor stasis rifts."));

        saveRecipeEntry(cfg, "forge_chrono_slip", "Chrono-Slip", "GEAR", "EPIC",
                "PLAYER_HEAD", null, 2400, "DCE_ITEM", "chrono_slip", 1, null, "NONE",
                List.of("dce:chrono_ember:4", "dce:tesseract_cube:3", "vanilla:ENDER_PEARL:16", "vanilla:PHANTOM_MEMBRANE:8"),
                30000, 130, 75, List.of("Agile scroll for survival combat evasion."));

        saveRecipeEntry(cfg, "forge_chronon_pickaxe", "Chronon Pick", "GEAR", "LEGENDARY",
                "PLAYER_HEAD", null, 7200, "DCE_ITEM", "chronon_pickaxe", 1, null, "NONE",
                List.of("vanilla:NETHERITE_PICKAXE:1", "dce:void_tempered_alloy:2", "dce:chrono_ember:6", "vanilla:DIAMOND_BLOCK:4"),
                90000, 280, 75, List.of("Temporal mining relic tempered in Void alloy."));

        saveRecipeEntry(cfg, "forge_void_sovereign_blade", "Void Blade", "GEAR", "LEGENDARY",
                "PLAYER_HEAD", null, 10800, "DCE_ITEM", "void_sovereign_blade", 1, null, "NONE",
                List.of("vanilla:NETHERITE_SWORD:1", "dce:sovereign_seal_fragment:3", "dce:void_tempered_alloy:3", "dce:chrono_ember:6", "vanilla:NETHER_STAR:1"),
                150000, 400, 75, List.of("Star-infused Void alloy blade for endgame combat."));

        saveRecipeEntry(cfg, "forge_sovereign_amulet", "Sovereign Amulet", "GEAR", "LEGENDARY",
                "PLAYER_HEAD", null, 10800, "DCE_ITEM", "sovereign_amulet", 1, null, "NONE",
                List.of("dce:sovereign_seal_fragment:2", "dce:void_tempered_alloy:2", "dce:infusion_catalyst:2", "vanilla:TOTEM_OF_UNDYING:2"),
                120000, 350, 75, List.of("Permanent Sovereign Amulet forged from seal splinters."));

        saveRecipeEntry(cfg, "forge_sovereign_cloak", "Sovereign Cloak", "GEAR", "LEGENDARY",
                "PLAYER_HEAD", null, 10800, "DCE_ITEM", "sovereign_cloak", 1, null, "NONE",
                List.of("dce:sovereign_seal_fragment:2", "dce:void_tempered_alloy:2", "vanilla:PHANTOM_MEMBRANE:16", "vanilla:CRYING_OBSIDIAN:8"),
                120000, 350, 75, List.of("Sovereign shadow cloak woven with temporal insulation."));

        saveRecipeEntry(cfg, "forge_sovereign_gloves", "Sovereign Gloves", "GEAR", "LEGENDARY",
                "PLAYER_HEAD", null, 10800, "DCE_ITEM", "sovereign_gloves", 1, null, "NONE",
                List.of("dce:sovereign_seal_fragment:2", "dce:void_tempered_alloy:2", "vanilla:BLAZE_POWDER:32", "vanilla:NETHERITE_SCRAP:4"),
                120000, 350, 75, List.of("War gloves maximizing cadence strikes and finishers."));

        saveRecipeEntry(cfg, "forge_chrono_forged_mace", "Chrono Mace", "GEAR", "MASTERY",
                "PLAYER_HEAD", null, 28800, "DCE_ITEM", "chrono_forged_mace", 1, null, "NONE",
                List.of("vanilla:MACE:1", "dce:sovereign_seal_fragment:5", "dce:void_tempered_alloy:5", "dce:infusion_catalyst:4", "dce:tesseract_cube:12"),
                350000, 750, 75, List.of("Reforges an Overworld Mace into a Mastery weapon."));

        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("[Forge] Could not save default forge.yml: " + e.getMessage());
        }
    }

    private void saveRecipeEntry(
            YamlConfiguration cfg,
            String id,
            String name,
            String category,
            String rarity,
            String icon,
            String headTexture,
            long durationSec,
            String resultType,
            String resultId,
            int resultAmount,
            String unlockSocket,
            String inputFilter,
            List<String> ingredients,
            double coinCost,
            int clearanceXp,
            int fuelCap,
            List<String> description
    ) {
        String p = "recipes." + id + ".";
        cfg.set(p + "name", name);
        cfg.set(p + "category", category);
        cfg.set(p + "rarity", rarity);
        cfg.set(p + "icon", icon);
        if (headTexture != null) cfg.set(p + "head-texture", headTexture);
        cfg.set(p + "duration-seconds", durationSec);
        cfg.set(p + "result-type", resultType);
        cfg.set(p + "result-id", resultId);
        cfg.set(p + "result-amount", resultAmount);
        if (unlockSocket != null) cfg.set(p + "unlock-socket", unlockSocket);
        cfg.set(p + "input-filter", inputFilter);
        cfg.set(p + "ingredients", ingredients);
        cfg.set(p + "coin-cost", coinCost);
        cfg.set(p + "clearance-xp", clearanceXp);
        cfg.set(p + "fuel-boost-cap-pct", fuelCap);
        cfg.set(p + "description", description);
    }
}
