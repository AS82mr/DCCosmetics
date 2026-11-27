package dc.dcessentials.modules.npc.gui;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.npc.NpcDialogueEngine;
import dc.dcessentials.modules.npc.NpcRegistry;
import dc.dcessentials.modules.npc.NpcZoneManager;
import dc.dcessentials.modules.npc.model.NpcCharacter;
import dc.dcessentials.modules.npc.model.NpcStage;
import dc.dcessentials.modules.npc.util.DragoncoteColor;
import net.citizensnpcs.api.npc.NPC;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/**
 * High-end Interactive Mission Rewards Collection GUI.
 * Shows money, custom item, and XP rewards with visual flair, audio fanfares,
 * and handles stage transition behaviors (POOF despawn, WALK pathfinding).
 */
public class MissionRewardGUI implements Listener {

    private final NpcRegistry registry;
    private final NpcDialogueEngine dialogueEngine;
    private final NpcZoneManager zoneManager;

    private static class PendingClaim {
        final String charId;
        final int stageNum;
        PendingClaim(String charId, int stageNum) {
            this.charId = charId;
            this.stageNum = stageNum;
        }
    }

    private final Map<UUID, PendingClaim> activeClaims = new HashMap<>();
    private final Map<UUID, Inventory> activeInventories = new HashMap<>();

    public MissionRewardGUI(NpcRegistry registry, NpcDialogueEngine dialogueEngine, NpcZoneManager zoneManager) {
        this.registry = registry;
        this.dialogueEngine = dialogueEngine;
        this.zoneManager = zoneManager;
    }

    public void open(Player player, String charId, int stageNum) {
        NpcCharacter c = registry.getCharacter(charId);
        if (c == null) return;
        NpcStage stage = c.getStage(stageNum);
        if (stage == null) return;

        // EXPLOIT FIX: Verify the player actually completed the stage objectives (and physical action if any) before allowing claim
        if (!dialogueEngine.isStageCompleted(player, c.getId(), stageNum) || !dialogueEngine.isStageActionDone(player, stage)) {
            DCMessage.sendError(player, "You have not completed Chapter #" + stageNum + " for " + c.getShortName() + " yet.");
            return;
        }

        if (dialogueEngine.isRewardClaimed(player, charId, stageNum)) {
            player.sendMessage(DragoncoteColor.PREFIX_INFO + "You have already collected all rewards for Chapter #" + stageNum + "!");
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 27, "§8✦ Mission Rewards: §f" + c.getShortName());

        // Background filler
        ItemStack darkPane = createItem(Material.GRAY_STAINED_GLASS_PANE, "§7");
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, darkPane);
        }

        // Slot 11: Currency / Cash Reward
        ItemStack moneyItem = createItem(Material.GOLD_INGOT, "§6§l✦ Cash Bounty",
                "§7Granted: §a+$" + String.format("%,d", (long) stage.getCashReward()),
                "§7Transferred directly to your balance.",
                "§f",
                "§a✔ Part of the all-in-one reward bundle",
                "§7Click to collect all 3 rewards at once.");
        inv.setItem(11, moneyItem);

        // Slot 13: Custom Item Reward
        ItemStack rewardItem;
        if (stage.getCustomRewardItem() != null) {
            rewardItem = stage.getCustomRewardItem().clone();
        } else {
            Material icon = stage.getIcon() != null ? stage.getIcon() : Material.NETHER_STAR;
            rewardItem = createItem(icon, "§e§l✦ " + stage.getRewardItemName(),
                    "§7" + (stage.getRewardItemDesc() != null ? stage.getRewardItemDesc() : "Mission equipment artifact."),
                    "§f",
                    "§d✦ Storyline Quest Artifact",
                    "§a✔ Part of the all-in-one reward bundle",
                    "§7Click to collect all 3 rewards at once.");
        }
        inv.setItem(13, rewardItem);

        // Slot 15: Progression & XP
        ItemStack xpItem = createItem(Material.EXPERIENCE_BOTTLE, "§b§l✦ Timeline Skill & Global XP",
                "§7Granted: §b+50 Timeline XP",
                "§7Advances chapter progression to §fStage " + (stageNum + 1) + "§7.",
                "§f",
                "§b✔ Timeline Shielding Attuned",
                "§a✔ Part of the all-in-one reward bundle",
                "§7Click to collect all 3 rewards at once.");
        inv.setItem(15, xpItem);

        // Slot 22: Big Collect Button
        ItemStack claimBtn = createItem(Material.LIME_CONCRETE, "§a§l✦ COLLECT ALL 3 REWARDS ✦",
                "§7Simultaneously claims your cash bounty,",
                "§7quest artifact, and timeline experience.",
                "§f",
                "§e▶ Click to Claim All & Advance Chapter");
        inv.setItem(22, claimBtn);

        activeInventories.put(player.getUniqueId(), inv);
        player.openInventory(inv);
        activeClaims.put(player.getUniqueId(), new PendingClaim(charId, stageNum));
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.3f);
    }

    private ItemStack createItem(Material mat, String name, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(DragoncoteColor.colorize(name));
            if (loreLines.length > 0) {
                List<String> list = new ArrayList<>();
                for (String l : loreLines) {
                    list.add(DragoncoteColor.colorize(l));
                }
                meta.setLore(list);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        String title = event.getView().getTitle();
        if (!title.startsWith("§8✦ Mission Rewards:")) return;

        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 27) return;

        // Any click on slot 11, 13, 15, or 22 triggers collection
        if (slot == 11 || slot == 13 || slot == 15 || slot == 22) {
            PendingClaim claim = activeClaims.remove(player.getUniqueId());
            if (claim == null) {
                player.closeInventory();
                return;
            }

            NpcCharacter c = registry.getCharacter(claim.charId);
            if (c == null) {
                player.closeInventory();
                return;
            }

            NpcStage stage = c.getStage(claim.stageNum);
            if (stage == null) {
                player.closeInventory();
                return;
            }

            if (!dialogueEngine.isStageCompleted(player, c.getId(), claim.stageNum)) {
                player.closeInventory();
                DCMessage.sendError(player, "You must complete this chapter before claiming its bounty.");
                return;
            }

            if (dialogueEngine.isRewardClaimed(player, c.getId(), claim.stageNum)) {
                player.closeInventory();
                DCMessage.sendInfo(player, "You have already collected all rewards for Chapter #" + claim.stageNum + ".");
                return;
            }

            player.closeInventory();

            // 1. Give Cash cleanly (single Vault economy provider -> CMI fallback)
            if (stage.getCashReward() > 0) {
                dialogueEngine.giveMoney(player, (long) stage.getCashReward());
            }

            // 2. Give Item (with full-inventory overflow drop protection) or Execute Command
            if (stage.getCustomRewardItem() != null && !stage.getCustomRewardItem().getType().isAir()) {
                Map<Integer, ItemStack> leftovers = player.getInventory().addItem(stage.getCustomRewardItem().clone());
                for (ItemStack drop : leftovers.values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), drop);
                }
            } else if (stage.getExecutionCommand() != null && !stage.getExecutionCommand().equalsIgnoreCase("none")) {
                String cmd = stage.getExecutionCommand().replace("%%player%%", player.getName()).replace("%player%", player.getName());
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
            }

            // 3. Give XP cleanly via AdaptHook + Clearance watermark
            dc.dcessentials.core.util.AdaptHook.giveXp(player, "all", 50.0);

            // 4. Record claimed state & advance timeline chapter
            dialogueEngine.markCashClaimed(player, c.getId(), claim.stageNum);
            dialogueEngine.markItemClaimed(player, c.getId(), claim.stageNum);
            dialogueEngine.markStageCompleted(player, c.getId(), claim.stageNum);
            int currentTimelineIdx = dialogueEngine.getPlayerTimelineIndex(player);
            dialogueEngine.setPlayerTimelineIndex(player, currentTimelineIdx + 1);
            var dcXp = DCCosmetics.getInstance().getDcXpService();
            if (dcXp != null) {
                dcXp.syncPlayerWatermarks(player, true);
            }
            dialogueEngine.saveQuestData();

            // 5. Celebration Audio & Safe Particles
            Location pLoc = player.getLocation();
            player.playSound(pLoc, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
            player.playSound(pLoc, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
            player.spawnParticle(org.bukkit.Particle.FIREWORK, pLoc.clone().add(0, 1.0, 0), 25, 0.5, 0.8, 0.5, 0.05);
            player.spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER, pLoc.clone().add(0, 1.2, 0), 15, 0.4, 0.5, 0.4, 0.02);

            player.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));
            DCMessage.sendQuest(player, "Mission Rewards Claimed &8(" + c.getShortName() + " - Ch." + claim.stageNum + ")");
            player.sendMessage(ColorUtil.colorize("  &#0CBF93✔ &f+$" + String.format("%,d", (long) stage.getCashReward()) + " &7Imperial Bounty (Deposited)"));
            player.sendMessage(ColorUtil.colorize("  &#0CBF93✔ &f+1 " + stage.getRewardItemName() + " &7(Transferred to Inventory)"));
            player.sendMessage(ColorUtil.colorize("  &#0CBF93✔ &f+50 Timeline XP &7(Advanced to Chapter #" + (currentTimelineIdx + 1) + ")"));
            player.sendMessage(ColorUtil.colorize("&8&m----------------------------------------"));

            // 6. Handle Completion Behavior (POOF / WALK / STAY)
            handleCompletionBehavior(player, c, stage);

            // 7. Dispatch next objective dialogue & navigation buttons
            dialogueEngine.dispatchNextMissionDirective(player, c, stage);
        }
    }

    private void handleCompletionBehavior(Player player, NpcCharacter c, NpcStage stage) {
        String beh = stage.getCompletionBehavior();
        if (beh == null || beh.isEmpty() || beh.equalsIgnoreCase("STAY")) {
            beh = c.getCompletionBehavior();
        }
        if (beh == null) beh = "STAY";

        NPC npc = zoneManager.findCitizensNpc(c.getId(), player.getWorld().getName());

        if ("POOF".equalsIgnoreCase(beh) || "POOF_DESPAWN".equalsIgnoreCase(beh)) {
            if (npc != null && npc.isSpawned() && npc.getEntity() != null) {
                Location nLoc = npc.getEntity().getLocation();
                nLoc.getWorld().spawnParticle(org.bukkit.Particle.POOF, nLoc.clone().add(0, 1.0, 0), 40, 0.5, 0.8, 0.5, 0.08);
                nLoc.getWorld().spawnParticle(org.bukkit.Particle.PORTAL, nLoc.clone().add(0, 1.0, 0), 50, 0.6, 1.0, 0.6, 0.5);
                nLoc.getWorld().playSound(nLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.8f);
                nLoc.getWorld().playSound(nLoc, Sound.BLOCK_FIRE_EXTINGUISH, 0.8f, 1.4f);
            }
            dialogueEngine.updatePlayerNpcVisibility(player);
        } else if ("WALK".equalsIgnoreCase(beh) || "WALK_PATROL_PATH".equalsIgnoreCase(beh) || stage.isWalkOnComplete()) {
            NpcStage nextStage = c.getStage(stage.getStageNumber() + 1);
            Location walkDest = null;
            if (nextStage != null && nextStage.getStageLocation() != null) {
                Location sLoc = nextStage.getStageLocation();
                walkDest = new Location(player.getWorld(), sLoc.getX(), sLoc.getY(), sLoc.getZ(), sLoc.getYaw(), sLoc.getPitch());
            }
            if (walkDest == null) {
                walkDest = player.getLocation().add(player.getLocation().getDirection().setY(0).normalize().multiply(12));
                walkDest.setY(player.getLocation().getY());
            }

            Location startLoc = (npc != null && npc.isSpawned() && npc.getEntity() != null) ?
                    npc.getEntity().getLocation().clone() : player.getLocation().clone();

            // 1. Update visibility across ALL dimensions immediately (hides Stage 1, reveals Stage 2 at destination)
            // Auto-spawn Stage (N+1) if missing so the NPC never vanishes permanently after walking
            String nextTag = c.getId() + ":" + (stage.getStageNumber() + 1);
            NPC stage2InWorld = zoneManager.findCitizensNpc(nextTag, player.getWorld().getName());
            if (stage2InWorld == null) {
                DCCosmetics.getInstance().getNpcCanonManager().syncStageInstances(c);
                stage2InWorld = zoneManager.findCitizensNpc(nextTag, player.getWorld().getName());
            }
            dialogueEngine.updatePlayerNpcVisibility(player);
            if (stage2InWorld != null) {
                DCCosmetics.getInstance().getNpcCanonManager().hideNpcFromPlayer(player, stage2InWorld);
            }

            final Location finalWalkDest = walkDest;
            try {
                NPC walker = net.citizensnpcs.api.CitizensAPI.getNPCRegistry().createNPC(
                        org.bukkit.entity.EntityType.PLAYER, c.getShortName());
                walker.data().setPersistent("temp_walker", true);
                walker.data().setPersistent("saving", false);
                walker.data().setPersistent(NPC.Metadata.NAMEPLATE_VISIBLE, false);

                // Orient walker toward destination before spawning
                if (finalWalkDest.getWorld() != null && startLoc.getWorld() != null
                        && finalWalkDest.getWorld().equals(startLoc.getWorld())
                        && finalWalkDest.distanceSquared(startLoc) > 0.05) {
                    startLoc.setDirection(finalWalkDest.toVector().subtract(startLoc.toVector()));
                }

                // Copy signed skin textures from base NPC BEFORE spawning so it never blinks as Steve/Knight
                DCCosmetics.getInstance().getSkinProcessor().copySkinToWalker(npc, walker, player.getWorld().getName(), c.getId());
                walker.getOrAddTrait(net.citizensnpcs.trait.SkinTrait.class).setShouldUpdateSkins(false);

                // Isolate visibility to this player only
                try {
                    net.citizensnpcs.api.trait.trait.PlayerFilter filter =
                            walker.getOrAddTrait(net.citizensnpcs.api.trait.trait.PlayerFilter.class);
                    filter.setAllowlist();
                    filter.addPlayer(player.getUniqueId());
                } catch (Throwable ignored) {}

                walker.spawn(startLoc);
                DCCosmetics.getInstance().getSkinProcessor().verifyAndRefreshSpawnedSkin(
                        walker, player.getWorld().getName(), c.getId(), java.util.Collections.singletonList(player));
                DCCosmetics.getInstance().getNpcCanonManager().configureNpcOverhead(walker, c, player.getWorld().getName());
                DCCosmetics.getInstance().getNpcCanonManager().applyEngineMode(walker, c);
                if (c.getBehaviorProfile().isModelEngine() && DCCosmetics.getInstance().getNpcBehaviorController() != null) {
                    String walkAnim = DCCosmetics.getInstance().getNpcBehaviorController().resolveWalkAnimation(c.getBehaviorProfile());
                    if (walkAnim != null) {
                        DCCosmetics.getInstance().getNpcBehaviorController().applyModelAnimation(walker, c.getBehaviorProfile(), walkAnim, true);
                    }
                }

                if (walker.getEntity() != null) {
                    for (Player other : player.getWorld().getPlayers()) {
                        if (!other.getUniqueId().equals(player.getUniqueId())) {
                            try { other.hideEntity(DCCosmetics.getInstance(), walker.getEntity()); } catch (Throwable ignored) {}
                        }
                    }
                }

                final double totalDist = (finalWalkDest.getWorld() != null && startLoc.getWorld() != null
                        && finalWalkDest.getWorld().equals(startLoc.getWorld()))
                        ? finalWalkDest.distance(startLoc) : 20.0;
                final int maxTicks = Math.max(200, Math.min(720, (int) Math.ceil(totalDist * 7.5) + 100));

                dc.dcessentials.modules.npc.venue.NpcNavHelper.navigateSegmented(walker, finalWalkDest, 1.28f);
                DCMessage.sendInfo(player, "&#FFFFFF" + c.getShortName() + " &7is moving forward to the next objective.");

                Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> {
                    if (walker.isSpawned() && player.isOnline()) {
                        DCCosmetics.getInstance().getSkinProcessor().verifyAndRefreshSpawnedSkin(
                                walker, player.getWorld().getName(), c.getId(), java.util.Collections.singletonList(player));
                    }
                }, 2L);

                new org.bukkit.scheduler.BukkitRunnable() {
                    int ticks = 0;
                    Location lastPos = startLoc.clone();
                    int stallCycles = 0;

                    @Override
                    public void run() {
                        ticks += 2;
                        if (!walker.isSpawned() || walker.getEntity() == null) {
                            cleanupWalker();
                            return;
                        }

                        Location cur = walker.getEntity().getLocation();
                        double distSqToDest = cur.getWorld().equals(finalWalkDest.getWorld())
                                ? cur.distanceSquared(finalWalkDest) : 0.0;

                        // Re-verify skin lock every ~1.5s so crossing chunks on long walks never drops skin
                        if (ticks % 30 == 0 && player.isOnline()) {
                            DCCosmetics.getInstance().getSkinProcessor().verifyAndRefreshSpawnedSkin(
                                    walker, player.getWorld().getName(), c.getId(), java.util.Collections.singletonList(player));
                        }

                        // Advance Citizens sub-target cleanly every 20 ticks or when approaching segment end
                        if (!walker.getNavigator().isNavigating() && distSqToDest > 4.0) {
                            dc.dcessentials.modules.npc.venue.NpcNavHelper.navigateSegmented(walker, finalWalkDest, 1.28f);
                        } else if (ticks % 16 == 0 && distSqToDest > 25.0) {
                            dc.dcessentials.modules.npc.venue.NpcNavHelper.navigateSegmented(walker, finalWalkDest, 1.28f);
                        }

                        // Monitor actual forward progress every 10 ticks (0.5s); brisk stair-aware step if A* stalls
                        if (ticks % 10 == 0) {
                            if (lastPos.getWorld() != null && cur.getWorld().equals(lastPos.getWorld())
                                    && lastPos.distanceSquared(cur) < 0.09 && distSqToDest > 4.0) {
                                stallCycles++;
                            } else {
                                stallCycles = 0;
                            }
                            lastPos = cur.clone();
                        }

                        if ((stallCycles >= 1 || !walker.getNavigator().isNavigating()) && distSqToDest > 4.0) {
                            dc.dcessentials.modules.npc.venue.NpcNavHelper.stepBriskToward(walker, finalWalkDest, 0.44);
                        }

                        boolean playerOutOfView = totalDist > 38.0 && cur.distanceSquared(startLoc) >= 1024.0
                                && (!player.isOnline() || !player.getWorld().equals(cur.getWorld())
                                || player.getLocation().distanceSquared(cur) >= 900.0);

                        boolean finished = ticks >= 24 && (distSqToDest <= 4.5 || playerOutOfView || ticks >= maxTicks);
                        if (finished) {
                            cleanupWalker();
                        }
                    }

                    private void cleanupWalker() {
                        cancel();
                        try {
                            if (walker.isSpawned() && walker.getEntity() != null) {
                                Location wLoc = walker.getEntity().getLocation();
                                player.spawnParticle(org.bukkit.Particle.PORTAL, wLoc.clone().add(0, 1.0, 0), 40, 0.4, 0.8, 0.4, 0.2);
                                player.playSound(wLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.2f);
                            }
                            walker.destroy();
                        } catch (Throwable ignored) {}
                        if (player.isOnline()) {
                            dialogueEngine.updatePlayerNpcVisibility(player);
                        }
                    }
                }.runTaskTimer(DCCosmetics.getInstance(), 2L, 2L);
            } catch (Throwable t) {
                if (player.isOnline()) {
                    dialogueEngine.updatePlayerNpcVisibility(player);
                }
            }
        }
    }

    @EventHandler
    public void onInventoryClose(org.bukkit.event.inventory.InventoryCloseEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (event.getInventory().equals(activeInventories.get(uuid))) {
            activeClaims.remove(uuid);
            activeInventories.remove(uuid);
        }
    }

    @EventHandler
    public void onPlayerQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        activeClaims.remove(uuid);
        activeInventories.remove(uuid);
    }
}
