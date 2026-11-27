package dc.dcessentials.modules.teleportation.listener;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.tpeffects.TpEffectManager;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.teleportation.KeystoneLoreTokens;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import dc.dcessentials.modules.teleportation.TeleportationManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.time.Duration;

/**
 * Keystone "Second Chance" Chrono-Rewind (Phase 1):
 * Prevents fatal survival hits by burning Tesseract charges (default 50 🗲) and spiking
 * Timeline Heat to 90/100 🔥 when attuned, charged, and not already Overheated (< 80 🔥).
 */
public class KeystoneSecondChanceListener implements Listener {

    private final TeleportationManager manager;

    public KeystoneSecondChanceListener(TeleportationManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLethalDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (player.hasMetadata("NPC")) return;

        GameMode gm = player.getGameMode();
        if (gm != GameMode.SURVIVAL && gm != GameMode.ADVENTURE) return;

        DamageCause cause = event.getCause();
        if (cause == DamageCause.KILL || cause == DamageCause.SUICIDE || cause == DamageCause.WORLD_BORDER) {
            return;
        }

        KeystoneProfile profile = manager.getProfile(player);
        if (profile == null || !profile.isLoaded()) return;

        // Protect same-tick / immediate follow-up bursts during Chrono-Rewind invulnerability frame
        if (profile.isInSecondChanceGrace()) {
            event.setCancelled(true);
            return;
        }

        double projectedHealth = player.getHealth() - event.getFinalDamage();
        if (projectedHealth > 0.0) return;

        // Defer to vanilla Totem of Undying if held
        if (holdsVanillaTotem(player)) {
            return;
        }

        if (!manager.getEnergyService().isSecondChanceReady(player, profile)) {
            return;
        }

        int cost = Math.max(1, manager.getSecondChanceCostCharges());
        if (!profile.consumeEnergy(cost)) {
            return;
        }

        int spikeHeat = Math.max(80, Math.min(99, manager.getSecondChanceHeatSpike()));
        int effClearBelow = manager.getEffectiveOverloadClearBelow(player);
        profile.setHeat(spikeHeat, effClearBelow);
        profile.resetMotorStrain();
        profile.armSecondChanceGrace(manager.getSecondChanceGraceMs());
        manager.getPersistence().saveNow(profile);

        event.setCancelled(true);

        AttributeInstance maxHpAttr = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
        double restoreHp = Math.max(1.0, Math.min(maxHp, manager.getSecondChanceRestoreHealth()));
        boolean highFall = (cause == DamageCause.FALL || player.getFallDistance() > 3.0f);
        player.setHealth(restoreHp);
        player.setFallDistance(0f);
        player.setFireTicks(0);

        player.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 30, 3, true, false, true));
        if (cause == DamageCause.LAVA || cause == DamageCause.FIRE || cause == DamageCause.FIRE_TICK) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 60, 0, true, false, true));
        }

        if (cause == DamageCause.VOID) {
            rescueFromVoid(player, profile);
        } else if (highFall) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 40, 0, true, false, true));
        }

        Location loc = player.getLocation();
        if (loc.getWorld() != null) {
            loc.getWorld().playSound(loc, Sound.ITEM_TOTEM_USE, 0.85f, 1.35f);
            loc.getWorld().playSound(loc, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.9f, 1.1f);
            loc.getWorld().playSound(loc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.4f);
            loc.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, loc.clone().add(0, 1.0, 0), 32, 0.45, 0.6, 0.45, 0.25);
            loc.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, loc.clone().add(0, 1.0, 0), 22, 0.4, 0.5, 0.4, 0.05);
            loc.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, loc.clone().add(0, 1.0, 0), 24, 0.5, 0.6, 0.5, 0.08);
        }

        player.showTitle(Title.title(
                Component.text("§b⚡ §f§lSECOND CHANCE §b⚡"),
                Component.text("§e-" + cost + " 🗲 §8| §cHeat " + profile.getHeat() + "/100 🔥 — Cool down now!"),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1800), Duration.ofMillis(400))
        ));
        DCMessage.sendWarning(player, "Keystone Chrono-Rewind saved your life (&#38BDF8-" + cost + " 🗲&#FDE047)! Timeline Heat spiked to &#EF4444"
                + profile.getHeat() + "/100 🔥&#FDE047 — find water or cover immediately!");
        KeystoneLoreTokens.scheduleInventoryRefresh(player);
    }

    private void rescueFromVoid(Player player, KeystoneProfile profile) {
        Location target = profile.getLastSafeGroundLocation();
        if (target == null || target.getWorld() == null) {
            target = profile.getBackLocation();
        }
        if (target == null || target.getWorld() == null) {
            target = player.getWorld().getSpawnLocation();
        }
        DCCosmetics plugin = DCCosmetics.getInstance();
        if (plugin != null && plugin.getTpEffectManager() != null) {
            plugin.getTpEffectManager().suppressTemporarily(player, 1000L);
        }
        player.setVelocity(new Vector(0, 0, 0));
        TpEffectManager.teleportWithoutEffect(player, target);
    }

    private static boolean holdsVanillaTotem(Player player) {
        ItemStack main = player.getInventory().getItemInMainHand();
        if (main.getType() == Material.TOTEM_OF_UNDYING) return true;
        ItemStack off = player.getInventory().getItemInOffHand();
        return off.getType() == Material.TOTEM_OF_UNDYING;
    }
}
