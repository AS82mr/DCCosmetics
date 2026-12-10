package dc.dcessentials.modules.npc.listener;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.npc.NpcDialogueEngine;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcStage;
import dc.dcessentials.modules.npc.model.StageActionType;
import dc.dcessentials.modules.teleportation.KeystoneDetector;
import dc.dcessentials.modules.teleportation.KeystoneTier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks map-anchored physical survival actions for active NpcStages
 * (interact blocks, drop items, break blocks, craft items, slay enemies,
 * cool in water/snow, attune/charge Keystone, reach spot).
 */
public class NpcObjectiveListener implements Listener {

    private final NpcRegistry registry;
    private final NpcDialogueEngine dialogueEngine;
    private final Map<UUID, Long> interactDebounce = new ConcurrentHashMap<>();
    private BukkitTask ambientCheckTask;

    public NpcObjectiveListener(NpcRegistry registry, NpcDialogueEngine dialogueEngine) {
        this.registry = registry;
        this.dialogueEngine = dialogueEngine;
    }

    public void start() {
        stop();
        this.ambientCheckTask = Bukkit.getScheduler().runTaskTimer(DCCosmetics.getInstance(), () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                checkPeriodicObjectives(player);
            }
        }, 15L, 15L);
    }

    public void stop() {
        if (ambientCheckTask != null) {
            ambientCheckTask.cancel();
            ambientCheckTask = null;
        }
    }

    private NpcStage getPendingActivatedStage(Player player) {
        if (player == null) return null;
        NpcStage active = dialogueEngine.getActiveStageForPlayer(player);
        if (active == null || !active.hasPhysicalAction()) return null;
        if (!dialogueEngine.isStageActivated(player, active.getCharacterId(), active.getStageNumber())) return null;
        if (dialogueEngine.isStageActionDone(player, active)) return null;
        return active;
    }

    private void checkPeriodicObjectives(Player player) {
        var router = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getStoryDialogueRouter() : null;
        if (router != null) {
            router.evaluatePassiveObjectives(player);
            String blockType = player.getLocation().getBlock().getType().name();
            if (blockType.contains("WATER") || blockType.contains("POWDER_SNOW")) {
                router.recordObjectiveProgress(player, StageActionType.SUBMERGE_CRYO, "water_or_snow", 1);
            }
            var teleMgr = DCCosmetics.getInstance().getTeleportationManager();
            if (teleMgr != null && teleMgr.getProfile(player).getTier() != KeystoneTier.NONE) {
                router.recordObjectiveProgress(player, StageActionType.EQUIP_KEYSTONE, "any", 1);
            }
        }

        NpcStage stage = getPendingActivatedStage(player);
        if (stage == null) return;
        NpcCharacter c = registry.getCharacter(stage.getCharacterId());
        if (c == null) return;

        StageActionType type = stage.getActionType();
        if (type == StageActionType.SUBMERGE_CRYO) {
            String blockType = player.getLocation().getBlock().getType().name();
            if (blockType.contains("WATER") || blockType.contains("POWDER_SNOW")) {
                dialogueEngine.advanceStageActionProgress(player, c, stage, 1);
            }
        } else if (type == StageActionType.EQUIP_KEYSTONE) {
            var teleMgr = DCCosmetics.getInstance().getTeleportationManager();
            if (teleMgr != null && teleMgr.getProfile(player).getTier() != KeystoneTier.NONE) {
                dialogueEngine.advanceStageActionProgress(player, c, stage, 1);
            }
        } else if (type == StageActionType.REACH_SPOT) {
            Location anchor = dialogueEngine.resolveActionAnchorLocation(player, c, stage);
            if (isWithinRadius(player.getLocation(), anchor, Math.max(4.0, stage.getActionRadius()))) {
                dialogueEngine.advanceStageActionProgress(player, c, stage, 1);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBlockInteract(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.PHYSICAL) return;
        Block block = event.getClickedBlock();
        if (block == null) return;

        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        Long last = interactDebounce.get(player.getUniqueId());
        if (last != null && (now - last) < 250L) return;

        var router = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getStoryDialogueRouter() : null;
        if (router != null) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (KeystoneDetector.isEnergyCube(hand)) {
                interactDebounce.put(player.getUniqueId(), now);
                router.recordObjectiveProgress(player, StageActionType.CHARGE_KEYSTONE, "tesseract_cube", 1);
            }
            router.recordObjectiveProgress(player, StageActionType.INTERACT_BLOCK, block.getType().name(), 1);
        }

        // Also handle CHARGE_KEYSTONE via Energy Cube right-click
        NpcStage stage = getPendingActivatedStage(player);
        if (stage == null) return;
        NpcCharacter c = registry.getCharacter(stage.getCharacterId());
        if (c == null) return;

        if (stage.getActionType() == StageActionType.CHARGE_KEYSTONE) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (KeystoneDetector.isEnergyCube(hand)) {
                interactDebounce.put(player.getUniqueId(), now);
                dialogueEngine.advanceStageActionProgress(player, c, stage, 1);
            }
            return;
        }

        if (stage.getActionType() != StageActionType.INTERACT_BLOCK) return;
        if (!matchesAnyToken(block.getType().name(), stage.getActionTarget())) return;

        Location anchor = dialogueEngine.resolveActionAnchorLocation(player, c, stage);
        if (!isWithinRadius(block.getLocation(), anchor, stage.getActionRadius())) return;

        interactDebounce.put(player.getUniqueId(), now);
        dialogueEngine.advanceStageActionProgress(player, c, stage, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAirCubeUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR) return;
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (KeystoneDetector.isEnergyCube(hand)) {
            var router = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getStoryDialogueRouter() : null;
            if (router != null) {
                router.recordObjectiveProgress(player, StageActionType.CHARGE_KEYSTONE, "tesseract_cube", 1);
            }
        }
        NpcStage stage = getPendingActivatedStage(player);
        if (stage == null || stage.getActionType() != StageActionType.CHARGE_KEYSTONE) return;
        NpcCharacter c = registry.getCharacter(stage.getCharacterId());
        if (c == null) return;
        if (KeystoneDetector.isEnergyCube(hand)) {
            dialogueEngine.advanceStageActionProgress(player, c, stage, 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        ItemStack stack = event.getItemDrop().getItemStack();
        var router = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getStoryDialogueRouter() : null;
        if (router != null) {
            router.recordObjectiveProgress(player, StageActionType.DROP_ITEM, stack.getType().name(), stack.getAmount());
        }
        NpcStage stage = getPendingActivatedStage(player);
        if (stage == null || stage.getActionType() != StageActionType.DROP_ITEM) return;
        NpcCharacter c = registry.getCharacter(stage.getCharacterId());
        if (c == null) return;

        if (!matchesItemToken(stack, stage.getActionTarget())) return;

        Location anchor = dialogueEngine.resolveActionAnchorLocation(player, c, stage);
        if (!isWithinRadius(player.getLocation(), anchor, stage.getActionRadius())) return;

        dialogueEngine.advanceStageActionProgress(player, c, stage, stack.getAmount());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreakBlock(BlockBreakEvent event) {
        Player player = event.getPlayer();
        var router = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getStoryDialogueRouter() : null;
        if (router != null) {
            router.recordObjectiveProgress(player, StageActionType.BREAK_BLOCK, event.getBlock().getType().name(), 1);
        }
        NpcStage stage = getPendingActivatedStage(player);
        if (stage == null || stage.getActionType() != StageActionType.BREAK_BLOCK) return;
        NpcCharacter c = registry.getCharacter(stage.getCharacterId());
        if (c == null) return;

        if (!matchesAnyToken(event.getBlock().getType().name(), stage.getActionTarget())) return;
        if (stage.getActionRadius() > 0) {
            Location anchor = dialogueEngine.resolveActionAnchorLocation(player, c, stage);
            if (!isWithinRadius(event.getBlock().getLocation(), anchor, stage.getActionRadius())) return;
        }
        dialogueEngine.advanceStageActionProgress(player, c, stage, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraftItem(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack result = event.getRecipe() != null ? event.getRecipe().getResult() : event.getCurrentItem();
        var router = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getStoryDialogueRouter() : null;
        if (router != null && result != null && result.getType() != Material.AIR) {
            router.recordObjectiveProgress(player, StageActionType.CRAFT_ITEM, result.getType().name(), Math.max(1, result.getAmount()));
        }
        NpcStage stage = getPendingActivatedStage(player);
        if (stage == null || stage.getActionType() != StageActionType.CRAFT_ITEM) return;
        NpcCharacter c = registry.getCharacter(stage.getCharacterId());
        if (c == null) return;

        if (result == null || result.getType() == Material.AIR) return;
        if (!matchesItemToken(result, stage.getActionTarget())) return;

        dialogueEngine.advanceStageActionProgress(player, c, stage, Math.max(1, result.getAmount()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobSlay(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        Entity dead = event.getEntity();
        var router = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getStoryDialogueRouter() : null;
        if (router != null && !(dead instanceof Player)) {
            String hint = dead.getScoreboardTags().contains("emperor_boss") ? "emperor_boss" : dead.getType().name();
            router.recordObjectiveProgress(killer, StageActionType.SLAY_MOB, hint, 1);
        }
        NpcStage stage = getPendingActivatedStage(killer);
        if (stage == null || stage.getActionType() != StageActionType.SLAY_MOB) return;
        NpcCharacter c = registry.getCharacter(stage.getCharacterId());
        if (c == null) return;

        if (!matchesMobToken(dead, stage.getActionTarget())) return;

        if (stage.getActionRadius() > 0) {
            Location anchor = dialogueEngine.resolveActionAnchorLocation(killer, c, stage);
            if (!isWithinRadius(dead.getLocation(), anchor, stage.getActionRadius())) return;
        }
        dialogueEngine.advanceStageActionProgress(killer, c, stage, 1);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        interactDebounce.remove(event.getPlayer().getUniqueId());
    }

    private static boolean matchesItemToken(ItemStack stack, String targetCsv) {
        if (stack == null || stack.getType().isAir()) return false;
        if (targetCsv == null || targetCsv.isBlank() || targetCsv.equalsIgnoreCase("none") || targetCsv.equalsIgnoreCase("any")) {
            return true;
        }
        if (matchesAnyToken(stack.getType().name(), targetCsv)) return true;
        var itemMod = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getItemModule() : null;
        if (itemMod != null && itemMod.getItemRegistry() != null && itemMod.getItemRegistry().isDCEItem(stack)) {
            String id = itemMod.getItemRegistry().getItemId(stack);
            if (id != null && matchesAnyToken(id, targetCsv)) return true;
        }
        return false;
    }

    private static boolean matchesMobToken(Entity dead, String targetCsv) {
        if (targetCsv == null || targetCsv.isBlank() || targetCsv.equalsIgnoreCase("none") || targetCsv.equalsIgnoreCase("any")) {
            return !(dead instanceof Player);
        }
        if (matchesAnyToken(dead.getType().name(), targetCsv)) return true;
        String customName = dead.getCustomName();
        if (customName != null && matchesAnyToken(customName, targetCsv)) return true;
        for (String tag : dead.getScoreboardTags()) {
            if (matchesAnyToken(tag, targetCsv)) return true;
        }
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) {
                var activeMob = io.lumine.mythic.bukkit.MythicBukkit.inst().getMobManager().getActiveMob(dead.getUniqueId());
                if (activeMob.isPresent()) {
                    String internal = activeMob.get().getType().getInternalName();
                    if (internal != null && matchesAnyToken(internal, targetCsv)) return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean matchesAnyToken(String candidate, String csv) {
        if (csv == null || csv.isBlank() || csv.equalsIgnoreCase("none")) return true;
        String candLower = candidate != null ? candidate.toLowerCase(Locale.ROOT) : "";
        for (String raw : csv.split(",")) {
            String tok = raw.trim().toLowerCase(Locale.ROOT);
            if (tok.isEmpty()) continue;
            if (tok.equals("any") || tok.equals("any_boss")) return true;
            if (candLower.equals(tok) || candLower.contains(tok)) return true;
        }
        return false;
    }

    private static boolean isWithinRadius(Location a, Location b, double radius) {
        if (radius <= 0.0 || b == null || b.getWorld() == null) return true;
        if (a == null || a.getWorld() == null) return false;
        if (!sameEffectiveWorld(a.getWorld().getName(), b.getWorld().getName())) return false;
        if (a.getWorld().equals(b.getWorld())) {
            return a.distanceSquared(b) <= (radius * radius);
        }
        // Sanctuary worlds (spawn_main, spawn_bw, spawn_snow) share identical 1:1 XYZ coordinates
        double dx = a.getX() - b.getX();
        double dy = a.getY() - b.getY();
        double dz = a.getZ() - b.getZ();
        return (dx * dx + dy * dy + dz * dz) <= (radius * radius);
    }

    private static boolean sameEffectiveWorld(String w1, String w2) {
        if (w1.equalsIgnoreCase(w2)) return true;
        boolean s1 = isSpawnCycleWorld(w1);
        boolean s2 = isSpawnCycleWorld(w2);
        return s1 && s2;
    }

    private static boolean isSpawnCycleWorld(String w) {
        String l = w.toLowerCase(Locale.ROOT);
        return l.contains("spawn_main") || l.contains("spawn_bw") || l.contains("spawn_snow")
                || l.equals("main") || l.equals("bw") || l.equals("snow");
    }
}
