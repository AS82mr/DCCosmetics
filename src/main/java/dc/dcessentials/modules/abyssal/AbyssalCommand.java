package dc.dcessentials.modules.abyssal;

import dc.dcessentials.core.gui.GemShopGuiFrame;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.abyssal.gui.AbyssalMenuGUI;
import dc.dcessentials.modules.abyssal.gui.AbyssalRefinerGUI;
import dc.dcessentials.modules.abyssal.gui.AbyssalStashGUI;
import dc.dcessentials.modules.abyssal.gui.AbyssalTransferGUI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * Dedicated {@code /abyssal} command hub for players and admins.
 */
public class AbyssalCommand implements CommandExecutor, TabCompleter {

    private final AbyssalManager manager;

    public AbyssalCommand(AbyssalManager manager) {
        this.manager = manager;
    }

    private static boolean hasAdminPerm(CommandSender sender) {
        return sender.hasPermission("dcessentials.admin")
                || sender.hasPermission("dccosmetics.admin")
                || sender.isOp();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player p)) {
                DCMessage.sendError(sender, "Console usage: &#FFFFFF/" + label + " <status|enter|exit|reload>");
                return true;
            }
            GemShopGuiFrame.captureOpenParent(p);
            GemShopGuiFrame.transition(p, new AbyssalMenuGUI(p, manager).getInventory());
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "stash" -> {
                if (!(sender instanceof Player p)) {
                    DCMessage.sendError(sender, "Only players can open the Transfer Stash.");
                    return true;
                }
                GemShopGuiFrame.captureOpenParent(p);
                GemShopGuiFrame.transition(p, new AbyssalStashGUI(p, manager).getInventory());
                return true;
            }
            case "status" -> {
                if (sender instanceof Player p) {
                    AbyssalArmorService.SuitStatus suit = manager.getArmorService().evaluateSuit(p);
                    boolean inDim = manager.getConfig().isInAbyssalDimension(p);
                    boolean iso = manager.getInventoryStore().isInAbyssalMode(p.getUniqueId());
                    DCMessage.sendInfo(p, "Abyssal State: InRegion=&#FFFFFF" + inDim + "&#BAE6FD, IsolatedInv=&#FFFFFF" + iso
                            + "&#BAE6FD, Suit=&#FFFFFF" + (suit.complete() ? suit.tierLabel() : "Missing " + String.join("/", suit.missingSlots())));
                } else {
                    DCMessage.sendInfo(sender, "Abyssal Mirrors=&#FFFFFF" + manager.getMirrorService().getMirrorCount()
                            + "&#BAE6FD, AnomalySpots=&#FFFFFF" + manager.getCrystalService().getAnomalySpots().size());
                }
                return true;
            }
            case "help" -> {
                sendHelp(sender, label);
                return true;
            }
        }

        if (!hasAdminPerm(sender)) {
            DCMessage.sendError(sender, "You do not have permission for Abyssal admin controls.");
            return true;
        }

        switch (sub) {
            case "bypass" -> {
                if (!(sender instanceof Player p)) return true;
                boolean nowBypass = manager.toggleBypass(p);
                if (nowBypass) {
                    DCMessage.sendWarning(p, "Abyssal bypass &#55FF55ENABLED&#FDE047 (suit gates, armor lock & flight lock skipped).");
                } else {
                    DCMessage.sendGeneral(p, "Abyssal bypass &#FCA5A5DISABLED&#0CBF93.");
                }
                return true;
            }
            case "setspawn" -> {
                if (!(sender instanceof Player p)) return true;
                manager.getConfig().setSpawnLocation(p.getLocation());
                manager.persistConfigLocations();
                DCMessage.sendGeneral(p, "Calibrated Abyssal Spawn anchor to your location.");
                return true;
            }
            case "setexit" -> {
                if (!(sender instanceof Player p)) return true;
                manager.getConfig().setExitLocation(p.getLocation());
                manager.persistConfigLocations();
                DCMessage.sendGeneral(p, "Calibrated LowerCity Exit anchor to your location.");
                return true;
            }
            case "enter" -> {
                Player target = args.length >= 2 ? Bukkit.getPlayer(args[1]) : (sender instanceof Player p ? p : null);
                if (target == null) {
                    DCMessage.sendError(sender, "Target player not found.");
                    return true;
                }
                manager.warpPlayerIntoAbyssal(target, true);
                if (!target.equals(sender)) {
                    DCMessage.sendGeneral(sender, "Warped &#FFFFFF" + target.getName() + " &#0CBF93into the Abyssal Dimension.");
                }
                return true;
            }
            case "exit" -> {
                Player target = args.length >= 2 ? Bukkit.getPlayer(args[1]) : (sender instanceof Player p ? p : null);
                if (target == null) {
                    DCMessage.sendError(sender, "Target player not found.");
                    return true;
                }
                manager.extractPlayerToLowerCity(target);
                if (!target.equals(sender)) {
                    DCMessage.sendGeneral(sender, "Extracted &#FFFFFF" + target.getName() + " &#0CBF93to LowerCity.");
                }
                return true;
            }
            case "mirror" -> handleMirrorAdmin(sender, args);
            case "crystal" -> handleCrystalAdmin(sender, args);
            case "bots" -> handleBotsAdmin(sender, args);
            case "treasures" -> handleTreasuresAdmin(sender, args);
            case "machine" -> handleMachineAdmin(sender, args);
            case "ray" -> handleRayAdmin(sender, args);
            case "hallucinate" -> {
                if (!(sender instanceof Player p)) return true;
                AbyssalHallucinationService.Kind kind = args.length >= 2
                        ? AbyssalHallucinationService.Kind.parse(args[1]) : null;
                String spawnedDesc = manager.getHallucinationService().triggerHallucinationDetailed(p, kind);
                if (spawnedDesc != null) {
                    DCMessage.sendGeneral(p, "Spawned &#FFFFFF" + spawnedDesc + " &#0CBF93ahead of you.");
                } else {
                    DCMessage.sendWarning(p, "Could not materialize an echo ahead of you.");
                }
                return true;
            }
            case "setupbiome" -> {
                manager.getAtmosphereService().installAndApplyAbyssalBiome(sender, true);
                return true;
            }
            case "overlay" -> {
                boolean next = args.length >= 2
                        ? args[1].equalsIgnoreCase("on") || args[1].equalsIgnoreCase("true")
                        : !manager.getConfig().isHelmetOverlayEnabled();
                manager.persistHelmetOverlayState(next);
                for (Player online : Bukkit.getOnlinePlayers()) {
                    manager.getArmorService().syncHelmetOverlay(online, manager.getConfig().isInAbyssalDimension(online));
                }
                DCMessage.sendGeneral(sender, "Abyssal Helmet Dream Vignette set to &#FFFFFF" + (next ? "ON" : "OFF") + "&#0CBF93.");
                return true;
            }
            case "reload" -> {
                manager.reload();
                DCMessage.sendGeneral(sender, "Reloaded Abyssal Dimension configs, mirrors, anomalies, and WorldGuard flags.");
                return true;
            }
            default -> sendHelp(sender, label);
        }
        return true;
    }

    private void handleMirrorAdmin(CommandSender sender, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            var mirrors = manager.getMirrorService().getMirrors();
            DCMessage.sendInfo(sender, "Registered Mirrors (&#FFFFFF" + mirrors.size() + "&#BAE6FD):");
            for (var m : mirrors.values()) {
                DCMessage.sendInfo(sender, " • &#FFFFFF" + m.id + " &#BAE6FD(" + (m.exitMirror ? "&#C084FCExit" : "&#38BDF8Memory")
                        + "&#BAE6FD) @ " + Math.round(m.x) + "," + Math.round(m.y) + "," + Math.round(m.z));
            }
            return;
        }

        String op = args[1].toLowerCase(Locale.ROOT);
        if ((op.equals("add") || op.equals("setexit")) && args.length >= 3) {
            if (!(sender instanceof Player p)) return;
            boolean exit = op.equals("setexit") || (args.length >= 4 && args[3].equalsIgnoreCase("exit"));
            String title = args.length >= 4 && !args[3].equalsIgnoreCase("exit")
                    ? String.join(" ", Arrays.copyOfRange(args, 3, args.length))
                    : null;
            var created = manager.getMirrorService().addMirror(args[2], p.getLocation(), exit, title);
            DCMessage.sendGeneral(p, "Registered Mirror &#FFFFFF" + created.id + " &#0CBF93("
                    + (created.exitMirror ? "Exit Mirror" : "Memory Mirror") + ") at your spot.");
            return;
        }
        if (op.equals("remove") && args.length >= 3) {
            if (manager.getMirrorService().removeMirror(args[2])) {
                DCMessage.sendWarning(sender, "Removed Mirror &#FFFFFF" + args[2] + "&#FDE047.");
            } else {
                DCMessage.sendError(sender, "Mirror &#FFFFFF" + args[2] + " &#FCA5A5not found.");
            }
            return;
        }
        if (op.equals("link") && args.length >= 4) {
            if (manager.getMirrorService().linkMirror(args[2], args[3])) {
                DCMessage.sendGeneral(sender, "Linked Wormhole &#FFFFFF" + args[2] + " &#0CBF93-> &#C084FC" + args[3] + "&#0CBF93.");
            } else {
                DCMessage.sendError(sender, "Both Wormhole IDs must exist and differ.");
            }
            return;
        }
        DCMessage.sendHelp(sender, "Usage: &#FFFFFF/abyssal mirror <list|add <id> [exit|title]|setexit <id>|link <from> <to>|remove <id>>");
    }

    private void handleCrystalAdmin(CommandSender sender, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            String filter = "all";
            int page = 1;
            for (int i = 2; i < args.length; i++) {
                String tok = args[i];
                try {
                    page = Math.max(1, Integer.parseInt(tok));
                } catch (NumberFormatException ignored) {
                    filter = tok.toLowerCase(Locale.ROOT);
                }
            }
            sendCrystalList(sender, filter, page);
            return;
        }
        String op = args[1].toLowerCase(Locale.ROOT);
        if (op.equals("tp") && args.length >= 3) {
            if (!(sender instanceof Player p)) return;
            Location loc = manager.getCrystalService().resolveCrystalTeleportLocation(args[2]);
            if (loc == null) {
                DCMessage.sendError(sender, "Crystal or Anomaly target &#FFFFFF" + args[2] + " &#FCA5A5not found (or chunk unloaded).");
                return;
            }
            loc.setYaw(p.getLocation().getYaw());
            loc.setPitch(p.getLocation().getPitch());
            p.teleport(loc);
            DCMessage.sendGeneral(p, "Teleported to crystal @ &#FFFFFF"
                    + Math.round(loc.getX()) + "," + Math.round(loc.getY()) + "," + Math.round(loc.getZ()) + "&#0CBF93.");
            return;
        }
        if (op.equals("delete") && args.length >= 3) {
            boolean ok = manager.getCrystalService().deleteCrystalByTarget(args[2]);
            if (ok) {
                DCMessage.sendWarning(sender, "Deleted crystal / anomaly target &#FFFFFF" + args[2] + "&#FDE047.");
                if (args.length >= 4) {
                    int page = 1;
                    try { page = Math.max(1, Integer.parseInt(args[3])); } catch (NumberFormatException ignored) {}
                    String filter = args.length >= 5 ? args[4].toLowerCase(Locale.ROOT) : "all";
                    sendCrystalList(sender, filter, page);
                }
            } else {
                DCMessage.sendError(sender, "Crystal or Anomaly target &#FFFFFF" + args[2] + " &#FCA5A5not found.");
            }
            return;
        }
        if (op.equals("wand")) {
            if (!(sender instanceof Player p)) return;
            AbyssalCrystalService.CrystalType gem = args.length >= 3
                    ? AbyssalCrystalService.CrystalType.parse(args[2]) : AbyssalCrystalService.CrystalType.CARMINE;
            if (gem == null || gem.legacyFurniture) gem = AbyssalCrystalService.CrystalType.CARMINE;
            var wand = manager.getCrystalService().createCrystalWand(gem, AbyssalCrystalService.WandMode.SINGLE);
            var overflow = p.getInventory().addItem(wand);
            overflow.values().forEach(rem -> p.getWorld().dropItemNaturally(p.getLocation(), rem));
            DCMessage.sendGeneral(p, "Granted " + gem.hex + "Crystal Architect Wand &#0CBF93(24m Floor/Wall/Roof brush | Left-Click cycles Gem, Shift+Left swaps Mode).");
            return;
        }
        if (op.equals("spawn") && args.length >= 3) {
            if (!(sender instanceof Player p)) return;
            AbyssalCrystalService.CrystalType ct = AbyssalCrystalService.CrystalType.parse(args[2]);
            if (ct == null || ct.legacyFurniture) {
                DCMessage.sendError(sender, "Specify a W6 crystal gem: &#FFFFFFcarmine|viridian|zircon|cerulite|umbrite");
                return;
            }
            String mount = args.length >= 4 ? args[3].toLowerCase(Locale.ROOT) : "auto";
            org.bukkit.util.RayTraceResult rt = p.getWorld().rayTraceBlocks(
                    p.getEyeLocation(), p.getEyeLocation().getDirection(), 24.0, org.bukkit.FluidCollisionMode.NEVER, true);
            org.bukkit.block.Block target = rt != null ? rt.getHitBlock() : null;
            org.bukkit.block.BlockFace aimedFace = rt != null ? rt.getHitBlockFace() : null;

            if (target != null && target.getType() == org.bukkit.Material.BARRIER) {
                DCMessage.sendWarning(p, "A crystal already occupies that block!");
                return;
            }

            org.bukkit.block.BlockFace face = switch (mount) {
                case "roof", "ceiling" -> org.bukkit.block.BlockFace.DOWN;
                case "wall" -> (aimedFace != null && aimedFace.getModY() == 0)
                        ? aimedFace : p.getFacing().getOppositeFace();
                case "floor" -> org.bukkit.block.BlockFace.UP;
                default -> aimedFace != null ? aimedFace : org.bukkit.block.BlockFace.UP;
            };

            org.bukkit.block.Block placeBlock;
            if (target != null && !target.getType().isAir()) {
                if ("roof".equals(mount) || "ceiling".equals(mount)) {
                    org.bukkit.block.Block under = target.getRelative(org.bukkit.block.BlockFace.DOWN);
                    placeBlock = (aimedFace == org.bukkit.block.BlockFace.DOWN || under.getType().isAir())
                            ? under
                            : (aimedFace != null ? target.getRelative(aimedFace) : under);
                } else {
                    placeBlock = target.getRelative(face);
                }
            } else {
                placeBlock = p.getLocation().getBlock();
            }

            if (manager.getCrystalService().hasCrystalAtBlock(placeBlock)
                    || placeBlock.getType() == org.bukkit.Material.BARRIER) {
                DCMessage.sendWarning(p, "A crystal already occupies &#FFFFFF"
                        + placeBlock.getX() + "," + placeBlock.getY() + "," + placeBlock.getZ() + "&#FDE047!");
                return;
            }
            String resolvedMount = face == org.bukkit.block.BlockFace.DOWN ? "roof"
                    : (face == org.bukkit.block.BlockFace.UP || face == org.bukkit.block.BlockFace.SELF ? "floor" : "wall");
            var stand = manager.getCrystalService().placeW6CrystalNode(ct, placeBlock, face, p.getLocation().getYaw());
            if (stand != null) {
                DCMessage.sendGeneral(p, "Spawned & saved " + ct.hex + ct.label + " Ore &#0CBF93(" + resolvedMount + ") @ &#FFFFFF"
                        + placeBlock.getX() + "," + placeBlock.getY() + "," + placeBlock.getZ());
            } else {
                DCMessage.sendError(sender, "Could not spawn crystal node (already occupied or blueprint missing).");
            }
            return;
        }
        if (op.equals("backup")) {
            var snap = manager.getCrystalService().createManualBackup("manual");
            int saved = manager.getCrystalService().getSavedNodeCount();
            int totalSnaps = manager.getCrystalService().getBackupCount();
            if (snap != null) {
                DCMessage.sendGeneral(sender, "Backed up &#FFFFFF" + saved + " &#0CBF93crystals to &#FFFFFF"
                        + snap.getName() + " &#0CBF93(&#FFFFFF" + totalSnaps + " &#0CBF93snapshots kept).");
            } else {
                DCMessage.sendError(sender, "Failed creating crystal backup snapshot.");
            }
            return;
        }
        if (op.equals("restore")) {
            var restored = manager.getCrystalService().restoreLatestBackup();
            if (restored != null) {
                DCMessage.sendGeneral(sender, "Restored &#FFFFFF" + manager.getCrystalService().getSavedNodeCount()
                        + " &#0CBF93crystals from &#FFFFFF" + restored.getName() + "&#0CBF93.");
            } else {
                DCMessage.sendError(sender, "No non-empty crystal backup snapshot found to restore.");
            }
            return;
        }
        if (op.equals("addanomaly") && args.length >= 3) {
            if (!(sender instanceof Player p)) return;
            Location loc = p.getLocation();
            var sp = manager.getCrystalService().addAnomalySpot(args[2], loc);
            DCMessage.sendGeneral(p, "Added Umbrite Anomaly point &#C084FC" + sp.id + " &#0CBF93@ Y=" + Math.round(sp.y) + ".");
            return;
        }
        if (op.equals("removeanomaly") && args.length >= 3) {
            if (manager.getCrystalService().removeAnomalySpot(args[2])) {
                DCMessage.sendWarning(sender, "Removed Anomaly point &#FFFFFF" + args[2] + "&#FDE047.");
            } else {
                DCMessage.sendError(sender, "Anomaly point &#FFFFFF" + args[2] + " &#FCA5A5not found.");
            }
            return;
        }
        if (op.equals("spawnwave")) {
            int spawned = manager.getCrystalService().spawnAnomalyWave(System.currentTimeMillis());
            DCMessage.sendGeneral(sender, "Spawned rare Umbrite wave: &#C084FC" + spawned + " &#0CBF93crystal(s) materialized ("
                    + manager.getCrystalService().getActiveAnomalyCount() + "/" + manager.getCrystalService().getAnomalySpots().size() + " spots).");
            return;
        }
        if (op.equals("give")) {
            handleCrystalGive(sender, args);
            return;
        }
        if (op.equals("regenall")) {
            int spawnedAnomalies = manager.getCrystalService().forceRegenAll();
            DCMessage.sendGeneral(sender, "Regenerated shattered Abyssal crystals & spawned &#C084FC"
                    + spawnedAnomalies + " &#0CBF93Umbrite Anomalies (active: &#FFFFFF"
                    + manager.getCrystalService().getActiveAnomalyCount() + "&#0CBF93/"
                    + manager.getCrystalService().getAnomalySpots().size() + " spots).");
            return;
        }
        if (op.equals("purgeall")) {
            int[] res = manager.getCrystalService().purgeAllCrystals();
            DCMessage.sendWarning(sender, "Purged Abyssal crystals: &#FFFFFF" + res[0]
                    + " &#FDE047ArmorStands, &#FFFFFF" + res[1] + " &#FDE047Displays, and &#FFFFFF"
                    + res[2] + " &#FDE047BARRIER blocks cleared (pre-purge backup saved).");
            return;
        }
        DCMessage.sendHelp(sender, "Usage: &#FFFFFF/abyssal crystal <give|list|spawn|wand|tp|delete|backup|restore|addanomaly|removeanomaly|spawnwave|regenall|purgeall>");
    }

    private void handleCrystalGive(CommandSender sender, String[] args) {
        if (args.length < 4) {
            DCMessage.sendHelp(sender, "Usage: &#FFFFFF/abyssal crystal give <player> <carmine|viridian|zircon|cerulite|umbrite|mushroom|sump|alloy|tesseract|core|all> [rarity|purity] [amount]");
            return;
        }
        Player target = Bukkit.getPlayer(args[2]);
        if (target == null) {
            DCMessage.sendError(sender, "Player &#FFFFFF" + args[2] + " &#FCA5A5is not online.");
            return;
        }
        String token = args[3].toLowerCase(Locale.ROOT);
        dc.dcessentials.modules.items.model.IngredientPurity.Grade grade =
                dc.dcessentials.modules.items.model.IngredientPurity.Grade.STANDARD;
        int amount = 1;

        if (args.length >= 5) {
            String fifth = args[4];
            var parsed = parsePurityOrRarity(fifth);
            if (parsed != null) {
                grade = parsed;
            } else {
                try { amount = Math.max(1, Math.min(640, Integer.parseInt(fifth))); } catch (NumberFormatException ignored) {}
            }
        }
        if (args.length >= 6) {
            try { amount = Math.max(1, Math.min(640, Integer.parseInt(args[5]))); } catch (NumberFormatException ignored) {}
        }

        List<String> itemIds = resolveCrystalGiveItemIds(token);
        if (itemIds.isEmpty()) {
            DCMessage.sendError(sender, "Unknown crystal/ingredient &#FFFFFF" + token
                    + "&#FCA5A5. Use carmine, viridian, zircon, cerulite, umbrite, mushroom, sump, alloy, tesseract, core, or all.");
            return;
        }
        var mod = dc.dccosmetics.DCCosmetics.getInstance().getItemModule();
        var reg = mod != null ? mod.getItemRegistry() : null;
        if (reg == null) {
            DCMessage.sendError(sender, "Item registry is not initialized yet.");
            return;
        }

        int delivered = 0;
        for (String itemId : itemIds) {
            int left = amount;
            while (left > 0) {
                int batch = Math.min(64, left);
                left -= batch;
                var stack = reg.createItemStack(itemId, batch, grade);
                if (stack == null) continue;
                var overflow = target.getInventory().addItem(stack);
                overflow.values().forEach(rem -> target.getWorld().dropItemNaturally(target.getLocation(), rem));
                delivered += batch;
            }
        }
        if (delivered <= 0) {
            DCMessage.sendError(sender, "No matching Abyssal items could be constructed.");
            return;
        }
        DCMessage.sendGeneral(sender, "Delivered &#FFFFFF" + amount + "x " + token + " &#0CBF93(" + grade.name().toLowerCase(Locale.ROOT)
                + ") to &#FFFFFF" + target.getName() + "&#0CBF93.");
        if (!target.equals(sender)) {
            DCMessage.sendGeneral(target, "Received &#FFFFFF" + amount + "x " + token + " &#0CBF93(" + grade.name().toLowerCase(Locale.ROOT) + ").");
        }
    }

    private static List<String> resolveCrystalGiveItemIds(String token) {
        return switch (token) {
            case "carmine", "carmina", "red" -> List.of("abyssal_carmine_shard");
            case "viridian", "green" -> List.of("abyssal_viridian_shard");
            case "zircon", "white", "cyan" -> List.of("abyssal_zircon_shard");
            case "cerulite", "blue", "sapphire" -> List.of("abyssal_cerulite_shard");
            case "umbrite", "purple", "amethyst" -> List.of("abyssal_umbrite_shard");
            case "mushroom", "fungal" -> List.of("abyssal_mushroom_shard");
            case "sump", "stone" -> List.of("abyssal_sump_stone");
            case "alloy", "prism" -> List.of("abyssal_alloy");
            case "tesseract", "core_tesseract" -> List.of("core_tesseract");
            case "core", "mnemic", "mnemic_core" -> List.of("mnemic_core");
            case "all" -> List.of(
                    "abyssal_carmine_shard", "abyssal_viridian_shard", "abyssal_zircon_shard",
                    "abyssal_cerulite_shard", "abyssal_umbrite_shard", "abyssal_mushroom_shard"
            );
            default -> List.of();
        };
    }

    private static dc.dcessentials.modules.items.model.IngredientPurity.Grade parsePurityOrRarity(String raw) {
        if (raw == null) return null;
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "common", "impure" -> dc.dcessentials.modules.items.model.IngredientPurity.Grade.IMPURE;
            case "uncommon", "standard" -> dc.dcessentials.modules.items.model.IngredientPurity.Grade.STANDARD;
            case "rare", "refined" -> dc.dcessentials.modules.items.model.IngredientPurity.Grade.REFINED;
            case "epic", "pure" -> dc.dcessentials.modules.items.model.IngredientPurity.Grade.PURE;
            case "legendary", "mastery", "pristine" -> dc.dcessentials.modules.items.model.IngredientPurity.Grade.PRISTINE;
            default -> null;
        };
    }

    private void handleBotsAdmin(CommandSender sender, String[] args) {
        var botService = manager.getJunkBotService();
        String op = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (op) {
            case "status" -> DCMessage.sendInfo(sender, "Abyssal Junk-Bots: Total=&#FFFFFF"
                    + botService.getActiveCount() + "&#BAE6FD, Awakened=&#FFFFFF" + botService.getAwakeCount());
            case "spawn" -> {
                if (!(sender instanceof Player p)) return;
                int count = 3;
                if (args.length >= 3) {
                    try { count = Math.max(1, Math.min(8, Integer.parseInt(args[2]))); } catch (NumberFormatException ignored) {}
                }
                int spawned = botService.spawnClusterNear(p.getLocation(), count);
                if (spawned > 0) {
                    DCMessage.sendGeneral(p, "Spawned &#FFFFFF" + spawned + " &#0CBF93dormant Junk-Bot(s) near you.");
                    if (!botService.isBlueprintLoaded()) {
                        DCMessage.sendWarning(p, "ModelEngine blueprint &#FFFFFFjunkbot &#FDE047is not compiled yet (metallic husk fallback active). Run &#FFFFFF/meg reload models &#FDE047then &#FFFFFF/iazip&#FDE047.");
                    }
                } else {
                    DCMessage.sendError(p, "Failed spawning Junk-Bots here (world/region spawn blocked).");
                }
            }
            case "respawn" -> {
                int added = botService.populateTownClustersIfNeeded(true);
                DCMessage.sendGeneral(sender, "Populated &#FFFFFF" + added + " &#0CBF93dormant Junk-Bots across Sunken Town (Y 34–35).");
            }
            case "clear" -> {
                int cleared = botService.clearAllBots();
                DCMessage.sendWarning(sender, "Removed &#FFFFFF" + cleared + " &#FDE047Junk-Bot entity(s).");
            }
            default -> DCMessage.sendHelp(sender, "Usage: &#FFFFFF/abyssal bots <status|spawn [count]|respawn|clear>");
        }
    }

    private void handleRayAdmin(CommandSender sender, String[] args) {
        var atmo = manager.getAtmosphereService();
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            var rays = atmo.getRayAnchors();
            DCMessage.sendInfo(sender, "Volumetric God Rays (&#FFFFFF" + rays.size() + "&#BAE6FD):");
            for (var r : rays.values()) {
                DCMessage.sendInfo(sender, " • &#FFFFFF" + r.id + " &#BAE6FD(" + r.blueprintId + ", scale=" + r.scale + ") @ "
                        + Math.round(r.x) + "," + Math.round(r.y) + "," + Math.round(r.z));
            }
            return;
        }
        String op = args[1].toLowerCase(Locale.ROOT);
        if (op.equals("clear")) {
            int n = atmo.clearGodRays();
            DCMessage.sendWarning(sender, "Cleared &#FFFFFF" + n + " &#FDE047Volumetric God Rays.");
            return;
        }
        if (op.equals("cone") || op.equals("cross")) {
            if (!(sender instanceof Player p)) return;
            if (!manager.getConfig().isVfxGodRaysEnabled()) {
                DCMessage.sendWarning(p, "Volumetric God Rays VFX are currently disabled (&#FFFFFFatmosphere.vfx-godrays-enabled: false&#FDE047).");
                return;
            }
            double scale = 1.25;
            if (args.length >= 3) {
                try { scale = Double.parseDouble(args[2]); } catch (NumberFormatException ignored) {}
            }
            var anchor = atmo.addGodRay(op, p.getLocation(), scale);
            DCMessage.sendGeneral(p, "Placed God Ray &#FFFFFF" + anchor.blueprintId + " &#0CBF93(scale=" + anchor.scale + ").");
            return;
        }
        DCMessage.sendHelp(sender, "Usage: &#FFFFFF/abyssal ray <cone [scale]|cross [scale]|list|clear>");
    }

    private void sendCrystalList(CommandSender sender, String filter, int requestedPage) {
        var service = manager.getCrystalService();
        List<AbyssalCrystalService.ListedCrystal> all = service.scanAllCrystalsInAbyssal("all");
        List<AbyssalCrystalService.ListedCrystal> filtered = filter.equals("all")
                ? all
                : service.scanAllCrystalsInAbyssal(filter);

        int pageSize = 8;
        int totalPages = Math.max(1, (int) Math.ceil(filtered.size() / (double) pageSize));
        int page = Math.min(Math.max(1, requestedPage), totalPages);
        int from = (page - 1) * pageSize;
        int to = Math.min(filtered.size(), from + pageSize);

        DCMessage.sendInfo(sender, "Abyssal Crystals (&#FFFFFF" + filtered.size()
                + "&#BAE6FD matching / &#FFFFFF" + all.size() + "&#BAE6FD loaded, filter=&#FFFFFF" + filter + "&#BAE6FD):");

        Component filterBar = dc.dcessentials.core.util.ColorUtil.toComponent("&#94A3B8Filters: ")
                .append(filterChip("All", "all", "&#FFFFFF", filter))
                .append(Component.text(" "))
                .append(filterChip("Carmine", "carmine", "&#F87171", filter))
                .append(Component.text(" "))
                .append(filterChip("Viridian", "viridian", "&#4ADE80", filter))
                .append(Component.text(" "))
                .append(filterChip("Shroom", "mushroom", "&#38BDF8", filter))
                .append(Component.text(" "))
                .append(filterChip("Zircon", "zircon", "&#E2E8F0", filter))
                .append(Component.text(" "))
                .append(filterChip("Cerulite", "cerulite", "&#3B82F6", filter))
                .append(Component.text(" "))
                .append(filterChip("Umbrite", "umbrite", "&#C084FC", filter))
                .append(Component.text(" "))
                .append(filterChip("Anom", "anomalies", "&#A855F7", filter))
                .append(Component.text(" "))
                .append(filterChip("Shattered", "shattered", "&#94A3B8", filter));
        sender.sendMessage(filterBar);

        if (filtered.isEmpty()) {
            DCMessage.sendInfo(sender, "No loaded Abyssal crystals match filter &#FFFFFF" + filter + "&#BAE6FD.");
        } else {
            for (int i = from; i < to; i++) {
                AbyssalCrystalService.ListedCrystal c = filtered.get(i);
                Location l = c.location();
                String prefix = DCMessage.info(" • " + c.type().hex + c.type().label
                        + " &8[" + c.mountTag() + "] " + c.statusTag()
                        + " &#FFFFFF" + Math.round(l.getX()) + "," + Math.round(l.getY()) + "," + Math.round(l.getZ()) + " ");
                String details = c.type().hex + c.type().label + " (" + c.mountTag() + ")\n"
                        + "&#BAE6FDID: &#FFFFFF" + c.targetId() + "\n"
                        + "&#BAE6FDPos: &#FFFFFF" + String.format(Locale.US, "%.1f, %.1f, %.1f", l.getX(), l.getY(), l.getZ());
                Component row = dc.dcessentials.core.util.ColorUtil.toComponent(prefix)
                        .append(dc.dcessentials.core.util.ColorUtil.toComponent("&#55FF55[TP]")
                                .clickEvent(ClickEvent.runCommand("/abyssal crystal tp " + c.targetId()))
                                .hoverEvent(HoverEvent.showText(dc.dcessentials.core.util.ColorUtil.toComponent("&#55FF55Click to teleport\n" + details))))
                        .append(Component.text(" "))
                        .append(dc.dcessentials.core.util.ColorUtil.toComponent("&#FCA5A5[Delete]")
                                .clickEvent(ClickEvent.runCommand("/abyssal crystal delete " + c.targetId() + " " + page + " " + filter))
                                .hoverEvent(HoverEvent.showText(dc.dcessentials.core.util.ColorUtil.toComponent("&#FCA5A5Click to permanently remove\n" + details))));
                sender.sendMessage(row);
            }
        }

        Component footer = Component.empty();
        if (page > 1) {
            footer = footer.append(dc.dcessentials.core.util.ColorUtil.toComponent("&#38BDF8[« Prev]")
                    .clickEvent(ClickEvent.runCommand("/abyssal crystal list " + filter + " " + (page - 1)))
                    .hoverEvent(HoverEvent.showText(dc.dcessentials.core.util.ColorUtil.toComponent("&#BAE6FDPrevious page"))))
                    .append(Component.text(" "));
        }
        footer = footer.append(dc.dcessentials.core.util.ColorUtil.toComponent("&#94A3B8Page &#FFFFFF" + page + "&#94A3B8/&#FFFFFF" + totalPages));
        if (page < totalPages) {
            footer = footer.append(Component.text(" "))
                    .append(dc.dcessentials.core.util.ColorUtil.toComponent("&#38BDF8[Next »]")
                            .clickEvent(ClickEvent.runCommand("/abyssal crystal list " + filter + " " + (page + 1)))
                            .hoverEvent(HoverEvent.showText(dc.dcessentials.core.util.ColorUtil.toComponent("&#BAE6FDNext page"))));
        }
        footer = footer.append(Component.text("  "))
                .append(dc.dcessentials.core.util.ColorUtil.toComponent("&#0CBF93[Regen All]")
                        .clickEvent(ClickEvent.runCommand("/abyssal crystal regenall"))
                        .hoverEvent(HoverEvent.showText(dc.dcessentials.core.util.ColorUtil.toComponent("&#0CBF93Regenerate all shattered crystals & anomalies"))))
                .append(Component.text(" "))
                .append(dc.dcessentials.core.util.ColorUtil.toComponent("&#EF4444[Purge All]")
                        .clickEvent(ClickEvent.suggestCommand("/abyssal crystal purgeall"))
                        .hoverEvent(HoverEvent.showText(dc.dcessentials.core.util.ColorUtil.toComponent("&#FCA5A5Click to pre-fill /abyssal crystal purgeall (destroys all crystal stands & barriers)"))));
        sender.sendMessage(footer);
    }

    private Component filterChip(String label, String key, String hex, String activeFilter) {
        boolean active = key.equalsIgnoreCase(activeFilter);
        String text = (active ? "&#FFFFFF[" + label + "]" : hex + "[" + label + "]");
        return dc.dcessentials.core.util.ColorUtil.toComponent(text)
                .clickEvent(ClickEvent.runCommand("/abyssal crystal list " + key + " 1"))
                .hoverEvent(HoverEvent.showText(dc.dcessentials.core.util.ColorUtil.toComponent("&#BAE6FDFilter crystals by: " + hex + label)));
    }

    private void handleMachineAdmin(CommandSender sender, String[] args) {
        AbyssalMachineService machine = manager.getMachineService();
        if (args.length < 2 || args[1].equalsIgnoreCase("info")) {
            DCMessage.sendInfo(sender, "Abyssal Machines — Refiner=&#FFFFFF" + formatAnchor(machine.getRefinerAnchor())
                    + "&#BAE6FD, Transfer=&#FFFFFF" + formatAnchor(machine.getTransferAnchor())
                    + "&#BAE6FD, RealTerminal=&#FFFFFF" + formatAnchor(machine.getRealTerminalAnchor())
                    + "&#BAE6FD, CascadeNodes=&#FFFFFF" + machine.getIndexedPillarBlockCount());
            return;
        }
        String op = args[1].toLowerCase(Locale.ROOT);
        switch (op) {
            case "scan" -> machine.scanMonumentPillars(sender);
            case "setrefiner", "settransfer", "setrealterminal" -> {
                if (!(sender instanceof Player p)) return;
                org.bukkit.entity.Entity targetEnt = p.getTargetEntity(5);
                org.bukkit.block.Block target = p.getTargetBlockExact(6);
                Location anchor = targetEnt != null
                        ? targetEnt.getLocation()
                        : (target != null && !target.getType().isAir()
                                ? target.getLocation().add(0.5, 0.5, 0.5)
                                : p.getLocation());
                switch (op) {
                    case "setrefiner" -> {
                        machine.setRefinerAnchor(anchor);
                        DCMessage.sendGeneral(p, "Bound Abyssal Crystal Refiner console to &#FFFFFF" + formatAnchor(anchor) + "&#0CBF93.");
                    }
                    case "settransfer" -> {
                        machine.setTransferAnchor(anchor);
                        DCMessage.sendGeneral(p, "Bound Abyssal Transfer Machine console to &#FFFFFF" + formatAnchor(anchor) + "&#0CBF93.");
                    }
                    default -> {
                        machine.setRealTerminalAnchor(anchor);
                        DCMessage.sendGeneral(p, "Bound LowerCity Real-World Claim Terminal to &#FFFFFF" + formatAnchor(anchor)
                                + " &#0CBF93(right-click to claim exported Stash items).");
                    }
                }
            }
            case "clearrefiner" -> {
                machine.clearRefinerAnchor();
                DCMessage.sendWarning(sender, "Cleared Abyssal Crystal Refiner console anchor.");
            }
            case "cleartransfer" -> {
                machine.clearTransferAnchor();
                DCMessage.sendWarning(sender, "Cleared Abyssal Transfer Machine console anchor.");
            }
            case "clearrealterminal" -> {
                machine.clearRealTerminalAnchor();
                DCMessage.sendWarning(sender, "Cleared LowerCity Real-World Claim Terminal anchor.");
            }
            case "clearall" -> {
                machine.clearAllAnchors();
                DCMessage.sendWarning(sender, "Cleared ALL Abyssal machine & terminal anchors.");
            }
            case "testanim" -> {
                machine.playMonumentCascade();
                DCMessage.sendGeneral(sender, "Triggered synchronized + Monument energy cascade.");
            }
            case "openrefiner" -> {
                if (!(sender instanceof Player p)) return;
                GemShopGuiFrame.captureOpenParent(p);
                GemShopGuiFrame.transition(p, new AbyssalRefinerGUI(p, manager).getInventory());
            }
            case "opentransfer" -> {
                if (!(sender instanceof Player p)) return;
                GemShopGuiFrame.captureOpenParent(p);
                GemShopGuiFrame.transition(p, new AbyssalTransferGUI(p, manager).getInventory());
            }
            default -> DCMessage.sendHelp(sender,
                    "Usage: &#FFFFFF/abyssal machine <info|scan|setrefiner|settransfer|setrealterminal|clearrefiner|cleartransfer|clearrealterminal|clearall|testanim|openrefiner|opentransfer>");
        }
    }

    private void handleTreasuresAdmin(CommandSender sender, String[] args) {
        String op = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "info";
        AbyssalTreasureService ts = manager.getTreasureService();
        switch (op) {
            case "info", "status" -> DCMessage.sendInfo(sender, "Abyssal Treasures: Active=&#FFFFFF"
                    + ts.getActiveCount() + "/" + Math.min(ts.getActiveTarget(), ts.getSavedSpotCount())
                    + "&#BAE6FD, SavedSpots=&#FFFFFF" + ts.getSavedSpotCount() + "&#BAE6FD.");
            case "wand" -> {
                if (!(sender instanceof Player p)) return;
                p.getInventory().addItem(ts.createTreasureWand());
                DCMessage.sendGeneral(p, "Granted &#FACC15Abyssal Treasure Spot Wand &#0CBF93(Right-Click ground blocks in abyssal to save ~50 curated spots; Left-Click removes nearest).");
            }
            case "add" -> {
                if (!(sender instanceof Player p)) return;
                var added = ts.addSpot(p.getLocation());
                DCMessage.sendGeneral(p, "Added Treasure Spot &#FFFFFF" + added.id() + " &#0CBF93(Total saved: &#FFFFFF" + ts.getSavedSpotCount() + "&#0CBF93).");
            }
            case "remove" -> {
                if (args.length >= 3) {
                    if (ts.removeSpot(args[2])) {
                        DCMessage.sendWarning(sender, "Removed Treasure Spot &#FFFFFF" + args[2] + "&#FDE047.");
                    } else {
                        DCMessage.sendError(sender, "Treasure Spot &#FFFFFF" + args[2] + " &#FCA5A5not found.");
                    }
                    return;
                }
                if (sender instanceof Player p) {
                    var rem = ts.removeNearestSpot(p.getLocation(), 4.5);
                    if (rem != null) {
                        DCMessage.sendWarning(p, "Removed nearest Treasure Spot &#FFFFFF" + rem.id() + "&#FDE047.");
                    } else {
                        DCMessage.sendInfo(p, "No Treasure Spot within 4.5m.");
                    }
                }
            }
            case "list" -> {
                var spots = ts.getSavedSpots();
                DCMessage.sendInfo(sender, "Saved Treasure Spots (&#FFFFFF" + spots.size() + "&#BAE6FD, Active target &#FFFFFF" + ts.getActiveTarget() + "&#BAE6FD):");
                int shown = 0;
                for (var sp : spots.values()) {
                    if (shown++ >= 25) {
                        DCMessage.sendInfo(sender, " ... and &#FFFFFF" + (spots.size() - 25) + " &#BAE6FDmore.");
                        break;
                    }
                    DCMessage.sendInfo(sender, " • &#FFFFFF" + sp.id() + " &#BAE6FD@ " + (int) sp.x() + "," + (int) sp.y() + "," + (int) sp.z());
                }
            }
            case "spawn", "replenish" -> {
                if (ts.getSavedSpotCount() == 0) {
                    DCMessage.sendWarning(sender, "No saved Treasure Spots yet — place spots with &#FFFFFF/abyssal treasures wand &#FDE047first.");
                    return;
                }
                int added = ts.replenishCachesToTarget();
                DCMessage.sendGeneral(sender, "Replenished &#FFFFFF" + added + " &#0CBF93curated caches (Active: &#FFFFFF" + ts.getActiveCount() + "/" + Math.min(ts.getActiveTarget(), ts.getSavedSpotCount()) + "&#0CBF93).");
            }
            case "clear" -> {
                int removed = ts.clearAllCaches();
                DCMessage.sendWarning(sender, "Cleared &#FFFFFF" + removed + " &#FDE047active Abyssal treasure caches (curated spots preserved).");
            }
            case "clearspots" -> {
                int removed = ts.clearAllSpots();
                DCMessage.sendWarning(sender, "Cleared all &#FFFFFF" + removed + " &#FDE047saved Treasure Spots.");
            }
            default -> DCMessage.sendHelp(sender, "Usage: &#FFFFFF/abyssal treasures <wand|list|add|remove [id]|spawn|clear|clearspots|info>");
        }
    }

    private static String formatAnchor(Location loc) {
        if (loc == null || loc.getWorld() == null) return "UNSET";
        return loc.getWorld().getName() + ":" + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }

    private void sendHelp(CommandSender sender, String label) {
        DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " &#CBD5E1- Open Abyssal Dimension overview");
        DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " stash &#CBD5E1- Open Transfer Stash");
        DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " status &#CBD5E1- Inspect Suit seal & isolation state");
        if (hasAdminPerm(sender)) {
            DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " <bypass|setspawn|setexit|enter|exit|setupbiome|overlay|reload>");
            DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " mirror <list|add|setexit|remove> ...");
            DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " crystal <list|spawn|wand|tp|delete|backup|restore|addanomaly|removeanomaly|spawnwave|regenall|purgeall>");
            DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " bots <status|spawn|respawn|clear>");
            DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " treasures <wand|list|add|remove [id]|spawn|clear|clearspots|info>");
            DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " machine <info|scan|set...|clear...|testanim|openrefiner|opentransfer>");
            DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " ray <cone|cross|list|clear>");
            DCMessage.sendHelp(sender, "&#FFFFFF/" + label + " hallucinate [child|watcher|lantern|stalker|doppelganger|peripheral]");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String p = args.length > 0 ? args[args.length - 1].toLowerCase(Locale.ROOT) : "";
        if (args.length == 1) {
            List<String> base = new ArrayList<>(List.of("stash", "status", "help"));
            if (hasAdminPerm(sender)) {
                base.addAll(List.of("bypass", "setspawn", "setexit", "enter", "exit", "mirror", "crystal", "bots", "treasures", "machine", "ray", "hallucinate", "setupbiome", "overlay", "reload"));
            }
            return base.stream().filter(s -> s.startsWith(p)).toList();
        }
        if (!hasAdminPerm(sender)) return List.of();
        String s0 = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return switch (s0) {
                case "mirror" -> List.of("list", "add", "setexit", "link", "remove").stream().filter(s -> s.startsWith(p)).toList();
                case "crystal" -> List.of("give", "list", "spawn", "wand", "tp", "delete", "backup", "restore", "addanomaly", "removeanomaly", "spawnwave", "regenall", "purgeall").stream().filter(s -> s.startsWith(p)).toList();
                case "bots" -> List.of("status", "spawn", "respawn", "clear").stream().filter(s -> s.startsWith(p)).toList();
                case "treasures" -> List.of("wand", "list", "add", "remove", "spawn", "clear", "clearspots", "info").stream().filter(s -> s.startsWith(p)).toList();
                case "machine" -> List.of("info", "scan", "setrefiner", "settransfer", "setrealterminal",
                        "clearrefiner", "cleartransfer", "clearrealterminal", "clearall",
                        "testanim", "openrefiner", "opentransfer").stream().filter(s -> s.startsWith(p)).toList();
                case "ray" -> List.of("cone", "cross", "list", "clear").stream().filter(s -> s.startsWith(p)).toList();
                case "hallucinate" -> List.of("child", "watcher", "lantern", "stalker", "doppelganger", "peripheral").stream().filter(s -> s.startsWith(p)).toList();
                case "overlay" -> List.of("on", "off", "toggle").stream().filter(s -> s.startsWith(p)).toList();
                case "enter", "exit" -> Bukkit.getOnlinePlayers().stream().map(Player::getName).filter(n -> n.toLowerCase(Locale.ROOT).startsWith(p)).toList();
                default -> List.of();
            };
        }
        if (args.length == 3 && s0.equals("mirror") && args[1].equalsIgnoreCase("remove")) {
            return manager.getMirrorService().getMirrors().keySet().stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 3 && s0.equals("crystal") && args[1].equalsIgnoreCase("list")) {
            return List.of("all", "carmine", "viridian", "mushroom", "zircon", "cerulite", "umbrite", "anomalies", "shattered")
                    .stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 3 && s0.equals("crystal") && (args[1].equalsIgnoreCase("spawn") || args[1].equalsIgnoreCase("wand"))) {
            return List.of("carmine", "viridian", "zircon", "cerulite", "umbrite").stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 4 && s0.equals("crystal") && args[1].equalsIgnoreCase("spawn")) {
            return List.of("auto", "floor", "wall", "roof").stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 3 && s0.equals("crystal") && args[1].equalsIgnoreCase("give")) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).filter(n -> n.toLowerCase(Locale.ROOT).startsWith(p)).toList();
        }
        if (args.length == 4 && s0.equals("crystal") && args[1].equalsIgnoreCase("give")) {
            return List.of("carmine", "viridian", "zircon", "cerulite", "umbrite", "mushroom", "sump", "alloy", "tesseract", "core", "all")
                    .stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 5 && s0.equals("crystal") && args[1].equalsIgnoreCase("give")) {
            return List.of("common", "uncommon", "rare", "epic", "legendary", "mastery", "impure", "standard", "refined", "pure", "pristine")
                    .stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 6 && s0.equals("crystal") && args[1].equalsIgnoreCase("give")) {
            return List.of("1", "8", "16", "32", "64").stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 3 && s0.equals("crystal")
                && (args[1].equalsIgnoreCase("removeanomaly") || args[1].equalsIgnoreCase("tp") || args[1].equalsIgnoreCase("delete"))) {
            return manager.getCrystalService().getAnomalySpots().keySet().stream().filter(s -> s.startsWith(p)).toList();
        }
        if (args.length == 3 && s0.equals("treasures") && args[1].equalsIgnoreCase("remove")) {
            return manager.getTreasureService().getSavedSpots().keySet().stream().filter(s -> s.startsWith(p)).toList();
        }
        return List.of();
    }
}
