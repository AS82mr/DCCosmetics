package dc.dcessentials.modules.forge;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.modules.forge.model.ForgeRecipe;
import dc.dcessentials.modules.items.util.FontImageUtil;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;

/**
 * Physical 3D Forge Station hologram renderer (`ForgeStationRenderer`):
 * Discovers the anvil station inside The Tech Forge (`spawn_main`) near Kristoph
 * and renders a spinning 3D ItemDisplay + floating progress hologram + ember particles
 * whenever players have active or completed Forge crafts.
 */
public class ForgeStationRenderer {

    public static final String DISPLAY_TAG = "dce_forge_display";

    private final DCCosmetics plugin;
    private final ForgeManager forgeManager;

    private Location stationAnchor = null;
    private boolean anchorSearched = false;
    private ItemDisplay previewDisplay = null;
    private TextDisplay labelDisplay = null;
    private BukkitTask renderTask = null;
    private float spinYaw = 0.0f;

    public ForgeStationRenderer(DCCosmetics plugin, ForgeManager forgeManager) {
        this.plugin = plugin;
        this.forgeManager = forgeManager;
    }

    public void start() {
        stop();
        cleanupStrayDisplays();
        this.renderTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 10L);
    }

    public void stop() {
        if (renderTask != null) {
            renderTask.cancel();
            renderTask = null;
        }
        removeDisplays();
        cleanupStrayDisplays();
        anchorSearched = false;
        stationAnchor = null;
    }

    public void resetAnchor() {
        removeDisplays();
        anchorSearched = false;
        stationAnchor = null;
    }

    public boolean isTechForgeBlock(Block block) {
        if (block == null) return false;
        String name = block.getType().name();
        if (!name.contains("ANVIL") && block.getType() != Material.BLAST_FURNACE
                && block.getType() != Material.SMITHING_TABLE) {
            return false;
        }
        Location center = getSearchOrigin(block.getWorld());
        if (center == null || !center.getWorld().equals(block.getWorld())) return false;
        return block.getLocation().add(0.5, 0.5, 0.5).distanceSquared(center) <= (24.0 * 24.0);
    }

    private Location getSearchOrigin(World preferredWorld) {
        Location configured = forgeManager.getConfiguredStationOrigin();
        if (configured != null && configured.getWorld() != null) {
            return configured;
        }
        World spawn = Bukkit.getWorld("spawn_main");
        if (spawn == null) spawn = preferredWorld;
        if (spawn == null && !Bukkit.getWorlds().isEmpty()) {
            spawn = Bukkit.getWorlds().get(0);
        }
        if (spawn == null) return null;
        return new Location(spawn, -60.5, 49.0, 54.5);
    }

    private void resolveStationAnchor() {
        if (anchorSearched && stationAnchor != null) return;
        Location origin = getSearchOrigin(null);
        if (origin == null || origin.getWorld() == null) return;
        World w = origin.getWorld();
        if (!w.isChunkLoaded(origin.getBlockX() >> 4, origin.getBlockZ() >> 4)) {
            return;
        }
        anchorSearched = true;

        Block bestAnvil = null;
        double bestDistSq = Double.MAX_VALUE;
        int ox = origin.getBlockX();
        int oy = origin.getBlockY();
        int oz = origin.getBlockZ();

        for (int dx = -14; dx <= 14; dx++) {
            for (int dy = -4; dy <= 5; dy++) {
                for (int dz = -14; dz <= 14; dz++) {
                    Block b = w.getBlockAt(ox + dx, oy + dy, oz + dz);
                    Material mat = b.getType();
                    if (mat == Material.ANVIL || mat == Material.CHIPPED_ANVIL
                            || mat == Material.DAMAGED_ANVIL || mat == Material.SMITHING_TABLE
                            || mat == Material.BLAST_FURNACE) {
                        double dSq = (dx * dx) + (dy * dy) + (dz * dz);
                        // Prefer real anvils over furnaces/smithing tables
                        double weight = (mat.name().contains("ANVIL")) ? dSq : (dSq + 16.0);
                        if (weight < bestDistSq) {
                            bestDistSq = weight;
                            bestAnvil = b;
                        }
                    }
                }
            }
        }

        if (bestAnvil != null) {
            this.stationAnchor = bestAnvil.getLocation().add(0.5, 1.38, 0.5);
        } else {
            this.stationAnchor = new Location(w, ox + 1.5, oy + 1.4, oz + 1.5);
        }
    }

    private void tick() {
        resolveStationAnchor();
        if (stationAnchor == null || stationAnchor.getWorld() == null) return;

        World w = stationAnchor.getWorld();
        if (!w.isChunkLoaded(stationAnchor.getBlockX() >> 4, stationAnchor.getBlockZ() >> 4)) {
            removeDisplays();
            return;
        }

        // Only spawn displays when at least one player is nearby (<= 32 blocks)
        Player nearestViewer = null;
        double nearestDistSq = 32.0 * 32.0;
        for (Player p : w.getPlayers()) {
            double dSq = p.getLocation().distanceSquared(stationAnchor);
            if (dSq <= nearestDistSq) {
                nearestDistSq = dSq;
                nearestViewer = p;
            }
        }
        if (nearestViewer == null) {
            removeDisplays();
            return;
        }

        // Pick active bay from the nearest Forge viewer first, else any active online crafter
        ForgeSlotState featuredSlot = null;
        Player featuredOwner = null;
        PlayerForgeProfile viewerProf = forgeManager.getProfile(nearestViewer);
        if (viewerProf != null) {
            featuredSlot = findMostUrgentBay(viewerProf);
            if (featuredSlot != null) featuredOwner = nearestViewer;
        }
        if (featuredSlot == null) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                PlayerForgeProfile prof = forgeManager.getProfileIfLoaded(online.getUniqueId());
                if (prof == null) continue;
                ForgeSlotState candidate = findMostUrgentBay(prof);
                if (candidate != null) {
                    featuredSlot = candidate;
                    featuredOwner = online;
                    break;
                }
            }
        }

        ensureDisplaysSpawned();
        spinYaw = (spinYaw + 14.0f) % 360.0f;

        if (featuredSlot != null && featuredOwner != null) {
            ForgeRecipe recipe = forgeManager.getRecipe(featuredSlot.getRecipeId());
            ItemStack preview = forgeManager.buildRecipePreviewIcon(recipe, featuredSlot);
            boolean ready = featuredSlot.getStatus() == ForgeSlotState.Status.READY;

            if (previewDisplay != null && previewDisplay.isValid()) {
                previewDisplay.setItemStack(preview);
                Location rotLoc = stationAnchor.clone();
                rotLoc.setYaw(spinYaw);
                previewDisplay.teleport(rotLoc);
            }
            if (labelDisplay != null && labelDisplay.isValid()) {
                String recipeLabel = recipe != null ? recipe.getName() : featuredSlot.getRecipeId();
                String bar = FontImageUtil.buildSegmentedBar("prog_bar", featuredSlot.getProgress(), 8);
                String statusLine = ready
                        ? "&#10B981&l✦ READY TO CLAIM! &8(" + featuredOwner.getName() + ")"
                        : (bar + " &#FDE047" + ForgeSlotState.formatDuration(featuredSlot.getRemainingMillis()));
                labelDisplay.text(ColorUtil.toComponent(
                        "&#FBBF24&l⚒ Tech Forge Station\n"
                        + "&f" + recipeLabel + "\n"
                        + statusLine
                ));
            }

            if (ready) {
                w.spawnParticle(Particle.END_ROD, stationAnchor.clone().add(0, 0.1, 0), 3, 0.25, 0.25, 0.25, 0.01);
            } else {
                w.spawnParticle(Particle.FLAME, stationAnchor.clone().add(0, -0.32, 0), 4, 0.22, 0.12, 0.22, 0.01);
                w.spawnParticle(Particle.ENCHANT, stationAnchor.clone().add(0, 0.15, 0), 5, 0.35, 0.25, 0.35, 0.02);
            }
        } else {
            if (previewDisplay != null && previewDisplay.isValid()) {
                previewDisplay.setItemStack(new ItemStack(Material.ANVIL));
                Location rotLoc = stationAnchor.clone();
                rotLoc.setYaw(spinYaw);
                previewDisplay.teleport(rotLoc);
            }
            if (labelDisplay != null && labelDisplay.isValid()) {
                labelDisplay.text(ColorUtil.toComponent(
                        "&#38BDF8&l⚒ Dragoncote Tech Forge\n"
                        + "&7Forge Keystones, Catalysts & Extra Sockets\n"
                        + "&#FBBF24Right-Click Anvil or run &f/forge"
                ));
            }
        }
    }

    private ForgeSlotState findMostUrgentBay(PlayerForgeProfile prof) {
        if (prof == null) return null;
        for (int i = 0; i < prof.getUnlockedBays(); i++) {
            ForgeSlotState st = prof.getBay(i);
            if (st != null && st.getStatus() == ForgeSlotState.Status.READY) return st;
        }
        for (int i = 0; i < prof.getUnlockedBays(); i++) {
            ForgeSlotState st = prof.getBay(i);
            if (st != null && st.getStatus() == ForgeSlotState.Status.FORGING) return st;
        }
        return null;
    }

    private void ensureDisplaysSpawned() {
        World w = stationAnchor.getWorld();
        if (w == null) return;

        if (previewDisplay == null || !previewDisplay.isValid()) {
            previewDisplay = w.spawn(stationAnchor, ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(Material.ANVIL));
                d.setBillboard(Display.Billboard.FIXED);
                d.setTeleportDuration(4);
                d.setGlowing(true);
                d.setGlowColorOverride(Color.fromRGB(56, 189, 248));
                d.addScoreboardTag(DISPLAY_TAG);
                Transformation t = d.getTransformation();
                t.getScale().set(0.68f, 0.68f, 0.68f);
                d.setTransformation(t);
            });
        }
        if (labelDisplay == null || !labelDisplay.isValid()) {
            labelDisplay = w.spawn(stationAnchor.clone().add(0, 0.72, 0), TextDisplay.class, d -> {
                d.setBillboard(Display.Billboard.CENTER);
                d.setSeeThrough(true);
                d.setShadowed(true);
                d.setViewRange(32.0f);
                d.setBackgroundColor(Color.fromARGB(130, 12, 16, 26));
                d.addScoreboardTag(DISPLAY_TAG);
                Transformation t = d.getTransformation();
                t.getScale().set(0.82f, 0.82f, 0.82f);
                d.setTransformation(t);
            });
        }
    }

    private void removeDisplays() {
        if (previewDisplay != null && previewDisplay.isValid()) {
            previewDisplay.remove();
        }
        previewDisplay = null;
        if (labelDisplay != null && labelDisplay.isValid()) {
            labelDisplay.remove();
        }
        labelDisplay = null;
    }

    public int cleanupStrayDisplays() {
        int count = 0;
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getScoreboardTags().contains(DISPLAY_TAG)) {
                    e.remove();
                    count++;
                }
            }
        }
        return count;
    }
}
