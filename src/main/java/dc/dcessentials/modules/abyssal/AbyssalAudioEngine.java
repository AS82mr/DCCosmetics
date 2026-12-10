package dc.dcessentials.modules.abyssal;

import dc.dccosmetics.DCCosmetics;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

/**
 * Spatial audio engine for the Abyssal Dimension.
 * Plays custom resource-pack keys under {@code scenes:abyssal_*} alongside subtle
 * layered reverberant vanilla chimes when fallback audio is enabled.
 */
public final class AbyssalAudioEngine {

    private final DCCosmetics plugin;
    private final AbyssalConfig config;

    public AbyssalAudioEngine(DCCosmetics plugin, AbyssalConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void playAmbientMemoryEcho(Player player, Location origin, int variant) {
        if (player == null || !player.isOnline()) return;
        if (config.isCustomSoundsEnabled()) {
            String key = switch (Math.floorMod(variant, 3)) {
                case 0 -> "scenes:abyssal_distant_laugh";
                case 1 -> "scenes:abyssal_dream_hum";
                default -> "scenes:abyssal_memory_chime";
            };
            player.playSound(origin, key, SoundCategory.AMBIENT, 0.38f, 0.96f);
        }
        if (config.isFallbackChimesEnabled()) {
            playLayeredChimeEcho(player, origin, variant);
        }
    }

    /**
     * Plays low-volume (0.15-0.25), down-pitched (0.55-0.65) cave and beacon ambient soundbeds
     * so long cave sessions feel deep, hollow, and hypnotic without fatigue.
     */
    public void playLowCaveBeaconAtmosphere(Player player, Location origin, int variant) {
        if (player == null || !player.isOnline() || origin == null) return;
        float vol = 0.16f + (Math.floorMod(variant, 4) * 0.025f); // 0.16 - 0.235
        float pitch = 0.56f + (Math.floorMod(variant * 7, 5) * 0.02f); // 0.56 - 0.64
        switch (Math.floorMod(variant, 3)) {
            case 0 -> player.playSound(origin, Sound.AMBIENT_CAVE, SoundCategory.AMBIENT, vol, pitch);
            case 1 -> player.playSound(origin, Sound.BLOCK_BEACON_AMBIENT, SoundCategory.AMBIENT, vol, pitch);
            default -> {
                player.playSound(origin, Sound.AMBIENT_SOUL_SAND_VALLEY_MOOD, SoundCategory.AMBIENT, vol, pitch);
                player.playSound(origin, Sound.BLOCK_BEACON_AMBIENT, SoundCategory.AMBIENT, vol * 0.8f, 0.58f);
            }
        }
    }

    public void playDrillTick(Player player, Location loc, int drillTier, double progress, int step) {
        if (player == null || !player.isOnline() || loc == null) return;
        if (drillTier >= 1) {
            float progPitch = (float) Math.min(1.85, 0.85 + progress * 0.65 + (drillTier - 1) * 0.12);
            player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_HIT, SoundCategory.BLOCKS, 0.34f, progPitch);
            if (step % 2 == 0) {
                // Crisp mechanical auger hum & turbine tick distinct from standard pickaxes
                player.playSound(loc, Sound.BLOCK_GRINDSTONE_USE, SoundCategory.BLOCKS, 0.22f, (float) (0.72 + progress * 0.45));
                player.playSound(loc, Sound.BLOCK_PISTON_EXTEND, SoundCategory.BLOCKS, 0.14f, (float) (1.35 + drillTier * 0.15));
            }
            if (step % 4 == 0 && drillTier >= 2) {
                player.playSound(loc, Sound.BLOCK_BEACON_AMBIENT, SoundCategory.BLOCKS, 0.18f, 1.45f);
            }
        } else {
            player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_HIT, SoundCategory.BLOCKS, 0.32f, (float) (0.85 + progress * 0.70));
            if (step % 2 == 0) {
                player.playSound(loc, Sound.BLOCK_STONE_HIT, SoundCategory.BLOCKS, 0.24f, 1.15f);
            }
        }
    }

    public void playJetpackIgnition(Player player, AbyssalJetpackService.JetpackTier tier) {
        if (player == null || !player.isOnline()) return;
        Location loc = player.getLocation();
        float tierShift = (tier.tierLevel - 1) * 0.12f;
        player.playSound(loc, Sound.ENTITY_BLAZE_SHOOT, SoundCategory.MASTER, 0.32f, 1.42f + tierShift);
        player.playSound(loc, Sound.ITEM_FIRECHARGE_USE, SoundCategory.MASTER, 0.26f, 0.78f + tierShift);
        player.playSound(loc, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.MASTER, 0.25f, 1.18f + tierShift);
    }

    public void playJetpackThrustLoop(Player player, AbyssalJetpackService.JetpackTier tier,
                                      AbyssalJetpackService.ThrusterState state) {
        if (player == null || !player.isOnline()) return;
        Location loc = player.getLocation();
        boolean boost = (state == AbyssalJetpackService.ThrusterState.BOOST);
        float tierShift = (tier.tierLevel - 1) * 0.08f;
        if (boost) {
            player.playSound(loc, Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, SoundCategory.MASTER, 0.42f, 0.85f + tierShift);
            player.playSound(loc, Sound.ENTITY_PHANTOM_FLAP, SoundCategory.MASTER, 0.20f, 1.55f + tierShift);
            player.playSound(loc, Sound.BLOCK_BEACON_AMBIENT, SoundCategory.MASTER, 0.16f, 1.35f);
        } else {
            player.playSound(loc, Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, SoundCategory.MASTER, 0.22f, 1.08f + tierShift);
            player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.MASTER, 0.16f, 1.16f);
        }
    }

    /**
     * Multi-tone sci-fi warning klaxon ("pbew bew bbew bew") triggered on ceiling breaches
     * (Epic &gt; Y85) and high-altitude thermal strain (Legendary Y100..Y135).
     */
    public void playJetpackAltitudeAlarm(Player player, int step, boolean severe) {
        if (player == null || !player.isOnline()) return;
        Location loc = player.getLocation();
        if (severe) {
            // Alternating high/low swept synth pulses every 2 ticks -> rapid "pbew bew bbew bew" siren
            float pitch = switch (Math.floorMod(step, 4)) {
                case 0 -> 1.78f;
                case 1 -> 1.18f;
                case 2 -> 1.56f;
                default -> 0.94f;
            };
            player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BIT, SoundCategory.MASTER, 0.65f, pitch);
            if (Math.floorMod(step, 2) == 0) {
                player.playSound(loc, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.MASTER, 0.42f, 1.85f);
            }
        } else {
            // Two-pulse thermal warning chime for Legendary high-altitude caution zone
            float pitch = (Math.floorMod(step, 2) == 0) ? 1.48f : 1.15f;
            player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BIT, SoundCategory.MASTER, 0.42f, pitch);
            player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BELL, SoundCategory.MASTER, 0.24f, 0.85f);
        }
    }

    public void playCrystalCrack(Player player, Location loc, int stage) {
        playCrystalCrack(player, loc, stage, false);
    }

    public void playCrystalCrack(Player player, Location loc, int stage, boolean withDrill) {
        if (player == null || !player.isOnline() || loc == null) return;
        float pitch = stage == 1 ? 1.15f : (stage == 2 ? 1.38f : 0.85f);
        if (config.isCustomSoundsEnabled()) {
            String key = stage >= 3 ? "scenes:abyssal_crystal_shatter" : "scenes:abyssal_crystal_crack";
            player.playSound(loc, key, SoundCategory.BLOCKS, 0.85f, pitch);
        }
        if (config.isFallbackChimesEnabled()) {
            if (stage >= 3) {
                player.playSound(loc, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, SoundCategory.BLOCKS, 1.0f, 0.85f);
                player.playSound(loc, Sound.BLOCK_GLASS_BREAK, SoundCategory.BLOCKS, 0.65f, 1.35f);
                player.playSound(loc, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.BLOCKS, withDrill ? 0.50f : 0.35f, withDrill ? 1.25f : 1.6f);
            } else {
                player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_HIT, SoundCategory.BLOCKS, 0.95f, pitch);
                player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, 0.55f, pitch + 0.15f);
                if (withDrill) {
                    player.playSound(loc, Sound.BLOCK_GRINDSTONE_USE, SoundCategory.BLOCKS, 0.28f, pitch);
                }
            }
        }
    }

    public void playMirrorVision(Player player, Location loc) {
        if (player == null || !player.isOnline() || loc == null) return;
        if (config.isCustomSoundsEnabled()) {
            player.playSound(loc, "scenes:abyssal_mirror_whisper", SoundCategory.MASTER, 0.9f, 1.0f);
        }
        if (config.isFallbackChimesEnabled()) {
            player.playSound(loc, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.MASTER, 0.5f, 1.45f);
            player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.MASTER, 0.8f, 1.2f);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    player.playSound(loc, Sound.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM, SoundCategory.MASTER, 0.45f, 0.72f);
                }
            }, 8L);
        }
    }

    public void playRejectionBarrier(Player player) {
        if (player == null || !player.isOnline()) return;
        Location loc = player.getLocation();
        player.playSound(loc, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, SoundCategory.MASTER, 0.9f, 0.62f);
        player.playSound(loc, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.MASTER, 0.6f, 0.7f);
    }

    public void playDimensionTransition(Player player, boolean entering) {
        if (player == null || !player.isOnline()) return;
        Location loc = player.getLocation();
        if (config.isCustomSoundsEnabled()) {
            player.playSound(loc, entering ? "scenes:abyssal_dream_hum" : "scenes:abyssal_memory_chime",
                    SoundCategory.MASTER, 0.8f, entering ? 0.92f : 1.08f);
        }
        if (config.isFallbackChimesEnabled()) {
            player.playSound(loc, Sound.BLOCK_END_PORTAL_FRAME_FILL, SoundCategory.MASTER, 0.55f, entering ? 0.7f : 1.2f);
            player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.MASTER, 0.75f, entering ? 0.8f : 1.35f);
        }
    }

    private void playLayeredChimeEcho(Player player, Location origin, int variant) {
        float basePitch = 0.78f + (Math.floorMod(variant, 4) * 0.14f);
        player.playSound(origin, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.AMBIENT, 0.35f, basePitch);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            player.playSound(origin, Sound.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM, SoundCategory.AMBIENT, 0.22f, basePitch + 0.18f);
        }, 7L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            player.playSound(origin, Sound.AMBIENT_SOUL_SAND_VALLEY_MOOD, SoundCategory.AMBIENT, 0.16f, 0.88f);
        }, 16L);
    }
}
