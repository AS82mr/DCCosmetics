package dc.dcessentials.modules.items.listener;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemRarity;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.rarity.RarityConfigManager;
import dc.dcessentials.modules.items.scroll.ScrollModel;
import dc.dcessentials.modules.items.scroll.ScrollRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Attaches a rarity-colored lemon_vfxdrop light beam + ground halo ItemDisplay
 * onto any dropped DCEItem, Scroll, or Companion item entity while it rests on the ground.
 */
public class RarityDropVfxListener implements Listener {

    private static final String VFX_NAMESPACE = "lemon_vfxdrop";
    private static final Pattern HEX_PATTERN = Pattern.compile("#([0-9a-fA-F]{6})");

    private final ItemRegistry itemRegistry;
    private final ScrollRegistry scrollRegistry;
    private final Map<UUID, UUID> activeBeams = new ConcurrentHashMap<>();
    private BukkitTask followTask;

    public RarityDropVfxListener(ItemRegistry itemRegistry, ScrollRegistry scrollRegistry) {
        this.itemRegistry = itemRegistry;
        this.scrollRegistry = scrollRegistry;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        Item itemEntity = event.getEntity();
        ItemRarity rarity = resolveRarity(itemEntity.getItemStack());
        if (rarity == null) return;

        // Run next tick so initial velocity/location settle cleanly
        Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
            if (!itemEntity.isValid() || itemEntity.isDead()) return;
            spawnBeamForItem(itemEntity, rarity);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemPickup(EntityPickupItemEvent event) {
        removeBeam(event.getItem().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemDespawn(ItemDespawnEvent event) {
        removeBeam(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemMerge(ItemMergeEvent event) {
        removeBeam(event.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        for (Entity entity : event.getChunk().getEntities()) {
            if (entity instanceof Item) {
                removeBeam(entity.getUniqueId());
            }
        }
    }

    public void shutdown() {
        if (followTask != null) {
            followTask.cancel();
            followTask = null;
        }
        for (UUID dispId : activeBeams.values()) {
            Entity e = Bukkit.getEntity(dispId);
            if (e != null) e.remove();
        }
        activeBeams.clear();
    }

    private ItemRarity resolveRarity(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return null;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return null;

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String dceId = pdc.get(ItemRegistry.ITEM_ID_KEY, PersistentDataType.STRING);
        if (dceId != null) {
            DCEItem item = itemRegistry.getItem(dceId);
            if (item != null) return dc.dcessentials.modules.items.model.IngredientPurity.resolveEffectiveRarity(item, stack);
        }

        String pdcRarity = pdc.get(ItemRegistry.RARITY_KEY, PersistentDataType.STRING);
        if (pdcRarity != null) return ItemRarity.fromString(pdcRarity);

        String petRarity = pdc.get(ItemRegistry.PET_RARITY_KEY, PersistentDataType.STRING);
        if (petRarity != null) return ItemRarity.fromString(petRarity);

        if (scrollRegistry != null) {
            String scrollId = scrollRegistry.getScrollId(stack);
            if (scrollId != null) {
                ScrollModel scroll = scrollRegistry.getScroll(scrollId);
                if (scroll != null) return ItemRarity.fromString(scroll.getRarity());
            }
        }
        return null;
    }

    private void spawnBeamForItem(Item itemEntity, ItemRarity rarity) {
        removeBeam(itemEntity.getUniqueId());
        Location loc = itemEntity.getLocation();

        ItemStack vfxStack = buildVfxItemStack(rarity);
        float scaleXZ = switch (rarity) {
            case MASTERY -> 1.85f;
            case LEGENDARY -> 1.65f;
            case EPIC -> 1.50f;
            case RARE -> 1.38f;
            case UNCOMMON -> 1.25f;
            case COMMON -> 1.15f;
        };
        float scaleY = switch (rarity) {
            case MASTERY -> 1.85f;
            case LEGENDARY -> 1.65f;
            case EPIC -> 1.45f;
            case RARE -> 1.30f;
            case UNCOMMON -> 1.15f;
            case COMMON -> 1.00f;
        };

        // Model elements start at y = -8 (-1.0 block from center). With ItemDisplayTransform.NONE,
        // translating by +1.01 * scaleY places the ground halo flush on top of the floor block.
        float yLift = 1.01f * scaleY;

        ItemDisplay display = loc.getWorld().spawn(loc, ItemDisplay.class, d -> {
            d.setItemStack(vfxStack);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setBillboard(Display.Billboard.VERTICAL);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(0.85f);
            d.setShadowRadius(0f);
            d.setShadowStrength(0f);
            d.setPersistent(false);
            d.setTeleportDuration(2);
            d.setTransformation(new Transformation(
                    new Vector3f(0f, yLift, 0f),
                    new AxisAngle4f((float) (Math.PI / 2.0), 0f, 1f, 0f),
                    new Vector3f(scaleXZ, scaleY, scaleXZ),
                    new AxisAngle4f(0f, 0f, 1f, 0f)
            ));
        });

        activeBeams.put(itemEntity.getUniqueId(), display.getUniqueId());
        ensureFollowTaskRunning();
    }

    private ItemStack buildVfxItemStack(ItemRarity rarity) {
        ItemStack stack = new ItemStack(Material.POTION);
        if (stack.getItemMeta() instanceof PotionMeta meta) {
            meta.setColor(resolveRarityColor(rarity));
            meta.setItemModel(new NamespacedKey(VFX_NAMESPACE, selectModelVariant(rarity)));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static String selectModelVariant(ItemRarity rarity) {
        return switch (rarity) {
            case COMMON, UNCOMMON, RARE -> "lemon_loot_effect";
            case EPIC -> "lemon_loot_effect_var5";
            case LEGENDARY -> "lemon_loot_effect_var2";
            case MASTERY -> "lemon_loot_effect_var4";
        };
    }

    private static Color resolveRarityColor(ItemRarity rarity) {
        RarityConfigManager.RarityFormat fmt = RarityConfigManager.getFormat(rarity);
        String colorSpec = fmt != null && fmt.getNameColor() != null ? fmt.getNameColor() : rarity.getColorHex();
        Color parsed = parseHexColor(colorSpec);
        if (parsed != null) return parsed;
        return switch (rarity) {
            case COMMON -> Color.fromRGB(160, 160, 160);
            case UNCOMMON -> Color.fromRGB(85, 255, 85);
            case RARE -> Color.fromRGB(85, 255, 255);
            case EPIC -> Color.fromRGB(170, 0, 170);
            case LEGENDARY -> Color.fromRGB(255, 170, 0);
            case MASTERY -> Color.fromRGB(255, 85, 85);
        };
    }

    private static Color parseHexColor(String spec) {
        if (spec == null) return null;
        Matcher m = HEX_PATTERN.matcher(spec);
        if (!m.find()) return null;
        try {
            int rgb = Integer.parseInt(m.group(1), 16);
            return Color.fromRGB(rgb);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private void removeBeam(UUID itemUuid) {
        UUID displayUuid = activeBeams.remove(itemUuid);
        if (displayUuid != null) {
            Entity disp = Bukkit.getEntity(displayUuid);
            if (disp != null) disp.remove();
        }
    }

    private void ensureFollowTaskRunning() {
        if (followTask != null) return;
        followTask = Bukkit.getScheduler().runTaskTimer(DCCosmetics.getInstance(), () -> {
            if (activeBeams.isEmpty()) {
                followTask.cancel();
                followTask = null;
                return;
            }
            Iterator<Map.Entry<UUID, UUID>> it = activeBeams.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, UUID> entry = it.next();
                Entity itemEnt = Bukkit.getEntity(entry.getKey());
                Entity dispEnt = Bukkit.getEntity(entry.getValue());
                if (!(itemEnt instanceof Item item) || !item.isValid() || item.isDead()) {
                    if (dispEnt != null) dispEnt.remove();
                    it.remove();
                    continue;
                }
                if (dispEnt == null || !dispEnt.isValid()) {
                    it.remove();
                    continue;
                }
                dispEnt.teleport(item.getLocation());
            }
        }, 2L, 2L);
    }
}
