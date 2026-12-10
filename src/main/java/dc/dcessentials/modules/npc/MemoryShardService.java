package dc.dcessentials.modules.npc;

import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.Duration;
import java.util.*;

/**
 * Sound-First Corvus Childhood Memory Shards (Phase 2):
 * Short 3-second layered sensory flashes + collectible archive souvenirs
 * connecting the opening fall of Corvus's town directly to Survival & /lore.
 */
public class MemoryShardService implements Listener {

    public enum AudioTheme {
        CHILDHOOD_WARMTH,
        SIREN_FIRE,
        CELLAR_ESCAPE
    }

    public record MemoryShard(
            String id,
            String title,
            Material icon,
            String whisperLine,
            String souvenirDesc,
            AudioTheme audioTheme
    ) {}

    public static final NamespacedKey MEMORY_SHARD_KEY = new NamespacedKey("dcessentials", "memory_shard");

    private final List<MemoryShard> orderedShards = new ArrayList<>();
    private final Map<String, MemoryShard> byId = new LinkedHashMap<>();
    private final NpcDialogueEngine dialogueEngine;

    public MemoryShardService(NpcDialogueEngine dialogueEngine) {
        this.dialogueEngine = dialogueEngine;
        registerDefaults();
    }

    private void registerDefaults() {
        register(new MemoryShard(
                "mem_wooden_sword",
                "Corvus's Wooden Sword",
                Material.WOODEN_SWORD,
                "Wood blades clacking in a sunlit courtyard — kid laughter echoing off cobblestones.",
                "Notched birch practice blade carved too small for adult hands.",
                AudioTheme.CHILDHOOD_WARMTH
        ));
        register(new MemoryShard(
                "mem_hearth_bell",
                "Three-Chime Town Bell",
                Material.BELL,
                "Three iron bell tolls across the square... then the sky split crimson above the bakery.",
                "A cracked bronze clapper pulled from the town square rubble.",
                AudioTheme.SIREN_FIRE
        ));
        register(new MemoryShard(
                "mem_mothers_locket",
                "Mother's Silver Locket",
                Material.HEART_OF_THE_SEA,
                "\"Don't look back at the spire, Corvus—run until the river cold hits your boots.\"",
                "Tarnished silver pendant smelling faintly of rain and hearth smoke.",
                AudioTheme.CELLAR_ESCAPE
        ));
        register(new MemoryShard(
                "mem_ash_lantern",
                "Ash-Glass Street Lantern",
                Material.SOUL_LANTERN,
                "Black soot buried the flower stalls while Imperial shadows swept door to door.",
                "Warm soot-stained glass trapping a single pale ember.",
                AudioTheme.SIREN_FIRE
        ));
        register(new MemoryShard(
                "mem_cellar_key",
                "Father's Cellar Key",
                Material.TRIPWIRE_HOOK,
                "Steel bolt slid shut from the outside. Footsteps marched past — then thunder swallowed the street.",
                "Heavy iron key bent at the teeth from forcing an old storm hatch.",
                AudioTheme.CELLAR_ESCAPE
        ));
        register(new MemoryShard(
                "mem_broken_compass",
                "Cracked Pocket Brass",
                Material.RECOVERY_COMPASS,
                "Its needle doesn't point north anymore — it spins toward the monochrome fracture.",
                "Scorched brass casing found beneath old Sector Null flagstones.",
                AudioTheme.CHILDHOOD_WARMTH
        ));
        register(new MemoryShard(
                "mem_sky_fracture",
                "Sovereign Mask Splinter",
                Material.AMETHYST_SHARD,
                "A cold laugh above the smoke: someone wearing Corvus's own cadence stood in the embers.",
                "Dark violet crystal humming at the Emperor's frequency.",
                AudioTheme.SIREN_FIRE
        ));
        register(new MemoryShard(
                "mem_torn_banner",
                "Resistance Cloth Scrap",
                Material.CYAN_BANNER,
                "Survivors tied blue cloth over soot-stained coats. That night, the Resistance was born.",
                "Frayed turquoise scarf knotted around a broken fence post.",
                AudioTheme.CHILDHOOD_WARMTH
        ));
    }

    private void register(MemoryShard shard) {
        orderedShards.add(shard);
        byId.put(shard.id().toLowerCase(Locale.ROOT), shard);
    }

    public List<MemoryShard> getAllShards() {
        return Collections.unmodifiableList(orderedShards);
    }

    public MemoryShard getShard(String id) {
        if (id == null) return null;
        return byId.get(id.trim().toLowerCase(Locale.ROOT));
    }

    public int getUnlockedCount(Player player) {
        if (player == null) return 0;
        int c = 0;
        for (MemoryShard s : orderedShards) {
            if (dialogueEngine.isMemoryUnlocked(player, s.id())) c++;
        }
        return c;
    }

    public ItemStack createShardItem(String shardId) {
        MemoryShard shard = getShard(shardId);
        if (shard == null) return null;

        ItemStack item = new ItemStack(shard.icon());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(ColorUtil.toItemComponent("&#C084FC&lEcho Memory: &#FFFFFF" + shard.title()));
            List<String> lore = List.of(
                    ColorUtil.colorize("&7" + shard.souvenirDesc()),
                    " ",
                    ColorUtil.colorize("&7┃ &fSensory Flash: &73s audio echo"),
                    ColorUtil.colorize("&f┃ &7Grants: &#C084FC+30 Storyline Clearance XP"),
                    " ",
                    ColorUtil.colorize("§8§m=§r &8ʀɪɢʜᴛ ᴄʟɪᴄᴋ ᴛᴏ ʀᴇᴄᴏᴠᴇʀ ᴍᴇᴍᴏʀʏ")
            );
            meta.lore(ColorUtil.toItemLore(lore));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(MEMORY_SHARD_KEY, PersistentDataType.STRING, shard.id());
            item.setItemMeta(meta);
        }
        return item;
    }

    public boolean unlockAndPlay(Player player, String shardId) {
        MemoryShard shard = getShard(shardId);
        if (player == null || shard == null) return false;

        boolean newlyUnlocked = dialogueEngine.unlockMemory(player, shard.id());
        var progStore = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getStoryProgressStore() : null;
        if (progStore != null) {
            progStore.unlockMemory(player.getUniqueId(), shard.id());
        }
        if (newlyUnlocked) {
            var dcXp = DCCosmetics.getInstance().getDcXpService();
            if (dcXp != null) {
                dcXp.updateHighWatermark(player, "story_mem_" + shard.id(), 1, 30, "Corvus Memory: " + shard.title());
            }
            int total = getUnlockedCount(player);
            DCMessage.sendQuest(player, "Memory Recovered: &#FFFFFF" + shard.title()
                    + " &#F3E8FF(" + total + "/" + orderedShards.size() + " in &#FFFFFF/lore&#F3E8FF)");
        }

        playSensoryFlash(player, shard);
        return newlyUnlocked;
    }

    /**
     * Unlocks the next undiscovered Childhood Memory Shard when exploring an Abyssal Memory Mirror
     * in Sunken Town ({@code world: islands}), falling back to replaying the mirror's linked memory.
     */
    public MemoryShard unlockNextMirrorMemory(Player player, String mirrorId) {
        if (player == null || orderedShards.isEmpty()) return null;
        MemoryShard target = null;
        for (MemoryShard s : orderedShards) {
            if (!dialogueEngine.isMemoryUnlocked(player, s.id())) {
                target = s;
                break;
            }
        }
        if (target == null) {
            int hash = mirrorId != null ? Math.abs(mirrorId.hashCode()) : 0;
            target = orderedShards.get(hash % orderedShards.size());
        }
        unlockAndPlay(player, target.id());
        var router = DCCosmetics.getInstance() != null ? DCCosmetics.getInstance().getStoryDialogueRouter() : null;
        if (router != null) {
            router.recordObjectiveProgress(player, dc.dcessentials.modules.npc.model.StageActionType.ABYSSAL_MEMORY_MIRROR,
                    mirrorId != null ? mirrorId : target.id(), 1);
        }
        return target;
    }

    public void playSensoryFlash(Player player, MemoryShard shard) {
        if (player == null || !player.isOnline() || shard == null) return;
        DCCosmetics plugin = DCCosmetics.getInstance();

        player.showTitle(Title.title(
                Component.text("✦ " + shard.title() + " ✦").color(net.kyori.adventure.text.format.TextColor.color(0xC084FC)).decoration(TextDecoration.BOLD, false),
                Component.text("\"" + shard.whisperLine() + "\"").color(net.kyori.adventure.text.format.TextColor.color(0xE2E8F0)),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2600), Duration.ofMillis(500))
        ));
        player.sendMessage(ColorUtil.colorize("  &#C084FC┃ &o\"" + shard.whisperLine() + "\""));

        // 3-step layered Minecraft audio + ambient particles (~2s window)
        triggerSoundCue(player, shard.audioTheme(), 0);
        if (plugin != null && plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) triggerSoundCue(player, shard.audioTheme(), 1);
            }, 15L);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) triggerSoundCue(player, shard.audioTheme(), 2);
            }, 35L);
        }
    }

    private void triggerSoundCue(Player p, AudioTheme theme, int step) {
        Location loc = p.getLocation();
        switch (theme) {
            case CHILDHOOD_WARMTH -> {
                if (step == 0) {
                    p.playSound(loc, Sound.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM, 0.9f, 1.35f);
                    p.playSound(loc, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.45f, 1.5f);
                    p.spawnParticle(Particle.HAPPY_VILLAGER, loc.clone().add(0, 1.2, 0), 10, 0.6, 0.5, 0.6, 0.02);
                } else if (step == 1) {
                    p.playSound(loc, Sound.ENTITY_VILLAGER_YES, 0.7f, 1.65f);
                    p.playSound(loc, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.75f, 1.4f);
                } else {
                    p.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.1f);
                    p.spawnParticle(Particle.ASH, loc.clone().add(0, 1.3, 0), 18, 0.8, 0.6, 0.8, 0.02);
                }
            }
            case SIREN_FIRE -> {
                if (step == 0) {
                    p.playSound(loc, Sound.BLOCK_BELL_USE, 1.0f, 0.75f);
                    p.spawnParticle(Particle.ASH, loc.clone().add(0, 1.4, 0), 22, 0.9, 0.6, 0.9, 0.03);
                } else if (step == 1) {
                    p.playSound(loc, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.6f, 1.1f);
                    p.playSound(loc, Sound.BLOCK_FIRE_AMBIENT, 1.0f, 0.9f);
                    p.spawnParticle(Particle.FLAME, loc.clone().add(0, 1.0, 0), 12, 0.5, 0.5, 0.5, 0.03);
                } else {
                    p.playSound(loc, Sound.ENTITY_WARDEN_HEARTBEAT, 0.85f, 0.9f);
                    p.spawnParticle(Particle.SMOKE, loc.clone().add(0, 1.2, 0), 16, 0.6, 0.5, 0.6, 0.02);
                }
            }
            case CELLAR_ESCAPE -> {
                if (step == 0) {
                    p.playSound(loc, Sound.BLOCK_IRON_DOOR_CLOSE, 0.9f, 0.7f);
                    p.spawnParticle(Particle.ASH, loc.clone().add(0, 1.2, 0), 16, 0.6, 0.5, 0.6, 0.02);
                } else if (step == 1) {
                    p.playSound(loc, Sound.ENTITY_WARDEN_HEARTBEAT, 1.0f, 1.0f);
                    p.playSound(loc, Sound.WEATHER_RAIN, 0.7f, 0.9f);
                } else {
                    p.playSound(loc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 0.65f);
                    p.spawnParticle(Particle.SOUL, loc.clone().add(0, 1.0, 0), 10, 0.5, 0.5, 0.5, 0.03);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onShardRightClick(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        if (event.getHand() == null) return;

        Player player = event.getPlayer();
        ItemStack item = event.getHand() == EquipmentSlot.OFF_HAND
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
        if (item.getType().isAir() || !item.hasItemMeta()) return;

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        String shardId = meta.getPersistentDataContainer().get(MEMORY_SHARD_KEY, PersistentDataType.STRING);
        if (shardId == null || shardId.isBlank()) return;

        event.setCancelled(true);
        MemoryShard shard = getShard(shardId);
        if (shard == null) return;

        if (dialogueEngine.isMemoryUnlocked(player, shard.id())) {
            playSensoryFlash(player, shard);
            DCMessage.sendInfo(player, "Replayed memory from &#FFFFFF/lore&#BAE6FD.");
            return;
        }

        if (item.getAmount() > 1) {
            item.setAmount(item.getAmount() - 1);
        } else if (event.getHand() == EquipmentSlot.OFF_HAND) {
            player.getInventory().setItemInOffHand(null);
        } else {
            player.getInventory().setItemInMainHand(null);
        }

        unlockAndPlay(player, shard.id());
    }
}
