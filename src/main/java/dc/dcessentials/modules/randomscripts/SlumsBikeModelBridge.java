package dc.dcessentials.modules.randomscripts;

import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.entity.data.IEntityData;
import com.ticxo.modelengine.api.events.BaseEntityInteractEvent;
import com.ticxo.modelengine.api.model.ActiveModel;
import com.ticxo.modelengine.api.model.ModeledEntity;
import com.ticxo.modelengine.api.model.bone.type.Mount;
import com.ticxo.modelengine.api.mount.controller.MountControllerSupplier;
import com.ticxo.modelengine.api.mount.controller.impl.AbstractMountController;
import com.ticxo.modelengine.api.nms.entity.wrapper.LookController;
import com.ticxo.modelengine.api.nms.entity.wrapper.MoveController;
import com.ticxo.modelengine.api.nms.entity.wrapper.MovementOverride;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.Nullable;

/**
 * Isolated ModelEngine integration for the Slums Black Market {@code flight_scifibike} shuttle.
 */
public final class SlumsBikeModelBridge {

    public static final String BIKE_BLUEPRINT_ID = "flight_scifibike";

    private SlumsBikeModelBridge() {}

    public static boolean isAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) return false;
        try {
            return ModelEngineAPI.getBlueprint(BIKE_BLUEPRINT_ID) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean attachBikeModel(@Nullable Entity anchor, boolean forActiveFlight) {
        return attachBikeModel(anchor, forActiveFlight, false);
    }

    public static boolean attachBikeModel(@Nullable Entity anchor, boolean forActiveFlight, boolean inactiveRed) {
        if (anchor == null || !anchor.isValid() || !isAvailable()) return false;
        try {
            ModeledEntity modeled = ModelEngineAPI.getOrCreateModeledEntity(anchor);
            if (modeled == null) return false;
            modeled.setBaseEntityVisible(false);
            configureLongRangeVisibility(modeled);
            modeled.queuePostInitTask(() -> configureLongRangeVisibility(modeled));

            ActiveModel existing = modeled.getModel(BIKE_BLUEPRINT_ID).orElse(null);
            ActiveModel model = existing != null ? existing : ModelEngineAPI.createActiveModel(BIKE_BLUEPRINT_ID);
            if (model == null) return false;

            if (existing == null) {
                modeled.addModel(model, true);
            }
            model.setCanHurt(false);
            model.setLockPitch(false);
            model.setLockYaw(false);
            model.setDefaultTint(inactiveRed
                    ? org.bukkit.Color.fromRGB(255, 65, 65)
                    : org.bukkit.Color.WHITE);

            var anim = model.getAnimationHandler();
            if (anim != null) {
                if (forActiveFlight) {
                    anim.playAnimation("spawn", 0.0, 0.1, 1.2, false);
                    anim.playAnimation("walk", 0.15, 0.15, 1.15, true);
                } else {
                    anim.playAnimation("idle", 0.1, 0.1, 1.0, true);
                }
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void setBikeTint(@Nullable Entity anchor, boolean inactiveRed) {
        if (anchor == null || !anchor.isValid() || !isAvailable()) return;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(anchor);
            if (modeled == null) return;
            ActiveModel model = modeled.getModel(BIKE_BLUEPRINT_ID).orElse(null);
            if (model == null) return;
            model.setDefaultTint(inactiveRed
                    ? org.bukkit.Color.fromRGB(255, 65, 65)
                    : org.bukkit.Color.WHITE);
        } catch (Throwable ignored) {}
    }

    private static void configureLongRangeVisibility(ModeledEntity modeled) {
        try {
            modeled.getBase().setRenderRadius(48);
            IEntityData data = modeled.getBase().getData();
            if (data != null) {
                data.setBlockedCull(Boolean.FALSE);
                data.setBlockedCullIgnoreRadius(48.0);
                data.setVerticalCull(Boolean.FALSE);
                data.setBackCull(Boolean.FALSE);
            }
        } catch (Throwable ignored) {}
    }

    public static void installMovementOverride(@Nullable Entity anchor, @Nullable MovementOverride override) {
        if (anchor == null || !isAvailable()) return;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(anchor);
            if (modeled == null) return;
            MoveController move = modeled.getBase().getMoveController();
            if (move != null) move.setMovementOverride(override);
            LookController look = modeled.getBase().getLookController();
            if (look != null) look.setMovementOverride(override);
        } catch (Throwable ignored) {}
    }

    public static void setBikeOrientation(@Nullable Entity anchor, float yaw, float pitch) {
        if (anchor == null || !isAvailable()) return;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(anchor);
            if (modeled == null) return;
            modeled.setYBodyRotImmediately(yaw);
            modeled.setYHeadRotImmediately(yaw);
            modeled.setXHeadRot(pitch);
        } catch (Throwable ignored) {}
    }

    public static void playAnimation(@Nullable Entity anchor, String animationName, double speed, boolean forceOverride) {
        if (anchor == null || !anchor.isValid() || !isAvailable()) return;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(anchor);
            if (modeled == null) return;
            ActiveModel model = modeled.getModel(BIKE_BLUEPRINT_ID).orElse(null);
            if (model == null || model.getAnimationHandler() == null) return;
            model.getAnimationHandler().playAnimation(animationName, 0.12, 0.16, speed, forceOverride);
        } catch (Throwable ignored) {}
    }

    public static boolean mountRider(@Nullable Entity anchor, @Nullable Player rider) {
        return mountRider(anchor, rider, null);
    }

    public static boolean mountRider(@Nullable Entity anchor, @Nullable Player rider, @Nullable Runnable onSneakSkip) {
        if (anchor == null || !anchor.isValid() || rider == null || !rider.isOnline()) return false;
        if (isAvailable()) {
            try {
                ModeledEntity modeled = ModelEngineAPI.getModeledEntity(anchor);
                if (modeled != null) {
                    MountControllerSupplier supplier = (ent, mnt) -> new CinematicPassengerMountController(ent, mnt, onSneakSkip);
                    var mountOpt = modeled.getMountData().getMainMountManager();
                    if (mountOpt != null) {
                        mountOpt.setCanRide(true);
                        mountOpt.setCanDrive(false);
                        if (mountOpt.mountPassenger("p_passenger", rider, supplier)
                                || mountOpt.mountAvailable(rider, supplier)) {
                            return true;
                        }
                    }
                    ActiveModel model = modeled.getModel(BIKE_BLUEPRINT_ID).orElse(null);
                    if (model != null && model.getMountManager().isPresent()) {
                        var mm = model.getMountManager().get();
                        mm.setCanRide(true);
                        mm.setCanDrive(false);
                        if (mm.mountPassenger("p_passenger", rider, supplier)
                                || mm.mountAvailable(rider, supplier)) {
                            return true;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        try {
            return anchor.addPassenger(rider);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void dismountAll(@Nullable Entity anchor, @Nullable Player rider) {
        if (anchor != null && isAvailable()) {
            try {
                ModeledEntity modeled = ModelEngineAPI.getModeledEntity(anchor);
                if (modeled != null) {
                    var mainMm = modeled.getMountData().getMainMountManager();
                    if (mainMm != null) {
                        mainMm.dismountAll();
                    }
                    ActiveModel model = modeled.getModel(BIKE_BLUEPRINT_ID).orElse(null);
                    if (model != null && model.getMountManager().isPresent()) {
                        model.getMountManager().get().dismountAll();
                    }
                }
            } catch (Throwable ignored) {}
        }
        try {
            if (anchor != null) anchor.eject();
        } catch (Throwable ignored) {}
        try {
            if (rider != null && rider.isOnline() && rider.getVehicle() != null) {
                rider.leaveVehicle();
            }
        } catch (Throwable ignored) {}
    }

    public static void destroyBikeModel(@Nullable Entity anchor) {
        if (anchor == null) return;
        if (isAvailable()) {
            try {
                ModeledEntity removed = ModelEngineAPI.removeModeledEntity(anchor);
                if (removed != null) {
                    removed.destroy();
                }
            } catch (Throwable ignored) {}
        }
        try {
            if (anchor.isValid()) anchor.remove();
        } catch (Throwable ignored) {}
    }

    public static Listener createInteractListener(SlumsOperationsService ops) {
        return new Listener() {
            @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
            public void onModelInteract(BaseEntityInteractEvent event) {
                if (event.getSlot() != null && event.getSlot() != EquipmentSlot.HAND) return;
                Object orig = event.getBaseEntity() != null ? event.getBaseEntity().getOriginal() : null;
                if (!(orig instanceof Entity bukkitEnt)) return;
                ops.handleDirectShipEntityClick(event.getPlayer(), bukkitEnt, event.isSecondary());
            }
        };
    }

    private static final class CinematicPassengerMountController extends AbstractMountController {
        private final @Nullable Runnable onSneakSkip;
        private boolean skipTriggered = false;

        CinematicPassengerMountController(Entity entity, Mount mount, @Nullable Runnable onSneakSkip) {
            super(entity, mount);
            this.onSneakSkip = onSneakSkip;
            setCanDamageMount(false);
            setCanInteractMount(false);
        }

        @Override
        public void updateDriverMovement(MoveController move, ActiveModel model) {
            // Flight path controller owns movement
        }

        @Override
        public void updatePassengerMovement(MoveController move, ActiveModel model) {
            if (!skipTriggered && getInput() != null && getInput().isSneak()) {
                skipTriggered = true;
                if (onSneakSkip != null) onSneakSkip.run();
            }
        }

        @Override
        public void updateDirection(LookController look, ActiveModel model) {
            // Flight path controller owns vehicle facing so player can look around freely without jitter
        }
    }
}
