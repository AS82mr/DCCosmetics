package dc.dcessentials.modules.abyssal;

import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.animation.handler.AnimationHandler;
import com.ticxo.modelengine.api.entity.CullType;
import com.ticxo.modelengine.api.entity.Dummy;
import com.ticxo.modelengine.api.generator.blueprint.ModelBlueprint;
import com.ticxo.modelengine.api.model.ActiveModel;
import com.ticxo.modelengine.api.model.ModeledEntity;
import dc.dccosmetics.DCCosmetics;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Clean ModelEngine R4.1.1 integration bridge for Abyssal Dimension:
 * handles attaching W6 crystal ore blueprints ({@code floor}/{@code wall}/{@code roof})
 * to persistent Bukkit anchor entities, driving {@code hit} / {@code spawn} bone animations,
 * and spawning Volumetric God Ray light shafts ({@code abyssal_godray_cone} / {@code _cross}).
 */
public final class AbyssalModelBridge {

    public static final class RayHandle {
        final Dummy<?> dummy;
        final ModeledEntity modeled;
        final String blueprintId;
        final Location location;
        volatile boolean destroyed = false;

        RayHandle(Dummy<?> dummy, ModeledEntity modeled, String blueprintId, Location location) {
            this.dummy = dummy;
            this.modeled = modeled;
            this.blueprintId = blueprintId;
            this.location = location.clone();
        }

        public void destroy() {
            if (destroyed) return;
            destroyed = true;
            ACTIVE_RAYS.remove(this);
            try { modeled.destroy(); } catch (Throwable ignored) {}
            try { dummy.setRemoved(true); } catch (Throwable ignored) {}
        }
    }

    private static final Set<RayHandle> ACTIVE_RAYS = Collections.synchronizedSet(new HashSet<>());

    private AbyssalModelBridge() {}

    public static boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("ModelEngine");
    }

    public static boolean isCrystalModelAttached(@Nullable Entity anchor) {
        if (anchor == null || !anchor.isValid() || !isAvailable()) return false;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(anchor);
            return modeled != null && !modeled.getModels().isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean attachCrystalModel(@Nullable Entity anchor, @Nullable String blueprintId, boolean playSpawnAnim) {
        if (anchor == null || !anchor.isValid() || blueprintId == null || blueprintId.isBlank() || !isAvailable()) {
            return false;
        }
        try {
            ModelBlueprint bp = ModelEngineAPI.getBlueprint(blueprintId.trim());
            if (bp == null) return false;

            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(anchor);
            if (modeled == null) {
                modeled = ModelEngineAPI.createModeledEntity(anchor);
            }
            if (modeled == null) return false;

            if (anchor instanceof org.bukkit.entity.ArmorStand as && as.isSmall()) {
                as.setSmall(false);
            }
            Optional<ActiveModel> existing = modeled.getModel(blueprintId.trim());
            if (existing.isPresent()) {
                ActiveModel exist = existing.get();
                exist.setScale(1.0);
                configureCrystalDisplay(modeled, exist);
                if (!playSpawnAnim) {
                    AnimationHandler ah = exist.getAnimationHandler();
                    if (ah != null) {
                        try { ah.stopAnimation("spawn"); } catch (Throwable ignored) {}
                        ah.playAnimation("idle", 0.0, 0.0, 1.0, true);
                    }
                }
                return true;
            }

            ActiveModel active = ModelEngineAPI.createActiveModel(bp);
            if (active == null) return false;
            active.setScale(1.0);
            active.setCanHurt(false);
            active.setShadowVisible(false);
            active.setHitboxVisible(false);
            active.setBlockLight(15);
            active.setSkyLight(15);
            configureCrystalDisplay(modeled, active);

            modeled.addModel(active, false);
            configureCrystalDisplay(modeled, active);
            AnimationHandler ah = active.getAnimationHandler();
            if (playSpawnAnim) {
                if (ah != null) {
                    ah.playAnimation("spawn", 0.0, 0.05, 1.0, false);
                }
                Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> {
                    if (!anchor.isValid()) return;
                    try {
                        active.setScale(1.0);
                        AnimationHandler lateAh = active.getAnimationHandler();
                        if (lateAh != null) {
                            try { lateAh.stopAnimation("spawn"); } catch (Throwable ignored) {}
                            lateAh.playAnimation("idle", 0.0, 0.05, 1.0, false);
                        }
                    } catch (Throwable ignored) {}
                }, 12L);
            } else if (ah != null) {
                try { ah.stopAnimation("spawn"); } catch (Throwable ignored) {}
                ah.playAnimation("idle", 0.0, 0.0, 1.0, true);
            }
            return true;
        } catch (Throwable t) {
            DCCosmetics.getInstance().getLogger().warning("[AbyssalModel] Failed attaching model " + blueprintId + ": " + t.getMessage());
            return false;
        }
    }

    public static void playCrystalAnimation(@Nullable Entity anchor, @Nullable String blueprintId, String animName, boolean force) {
        if (anchor == null || !anchor.isValid() || !isAvailable()) return;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(anchor);
            if (modeled == null) return;
            Optional<ActiveModel> opt = blueprintId != null
                    ? modeled.getModel(blueprintId)
                    : modeled.getModels().values().stream().findFirst();
            opt.ifPresent(am -> {
                AnimationHandler ah = am.getAnimationHandler();
                if (ah != null) {
                    ah.playAnimation(animName, 0.0, 0.04, 1.0, force);
                }
            });
        } catch (Throwable ignored) {}
    }

    public static void detachCrystalModel(@Nullable Entity anchor) {
        if (anchor == null || !isAvailable()) return;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(anchor);
            if (modeled != null) {
                modeled.destroy();
            }
            ModelEngineAPI.removeModeledEntity(anchor);
        } catch (Throwable ignored) {}
    }

    public static boolean hasBlueprint(String blueprintId) {
        if (blueprintId == null || blueprintId.isBlank() || !isAvailable()) return false;
        try {
            return ModelEngineAPI.getBlueprint(blueprintId.trim()) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean attachMobModel(@Nullable Entity mob, String blueprintId, String initialAnimation) {
        if (mob == null || !mob.isValid() || blueprintId == null || blueprintId.isBlank() || !isAvailable()) {
            return false;
        }
        try {
            ModelBlueprint bp = ModelEngineAPI.getBlueprint(blueprintId.trim());
            if (bp == null) return false;

            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(mob);
            if (modeled == null) {
                modeled = ModelEngineAPI.createModeledEntity(mob);
            }
            if (modeled == null) return false;

            Optional<ActiveModel> existing = modeled.getModel(blueprintId.trim());
            ActiveModel active = existing.orElse(null);
            if (active == null) {
                active = ModelEngineAPI.createActiveModel(bp);
                if (active == null) return false;
                active.setCanHurt(true);
                active.setShadowVisible(true);
                active.setHitboxVisible(true);
                configureLongRangeDisplay(modeled, active, 64);
                modeled.addModel(active, true);
            }
            modeled.setBaseEntityVisible(false);
            if (initialAnimation != null && !initialAnimation.isBlank()) {
                AnimationHandler ah = active.getAnimationHandler();
                if (ah != null) {
                    ah.playAnimation(initialAnimation, 0.15, 0.15, 1.0, true);
                }
            }
            return true;
        } catch (Throwable t) {
            DCCosmetics.getInstance().getLogger().warning("[AbyssalModel] Failed attaching mob model " + blueprintId + ": " + t.getMessage());
            return false;
        }
    }

    public static void playMobAnimation(@Nullable Entity mob, String blueprintId, String animName,
                                        double speed, boolean force) {
        if (mob == null || !mob.isValid() || !isAvailable()) return;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(mob);
            if (modeled == null) return;
            modeled.getModel(blueprintId).ifPresent(am -> {
                AnimationHandler ah = am.getAnimationHandler();
                if (ah != null) {
                    ah.playAnimation(animName, 0.1, 0.12, speed, force);
                }
            });
        } catch (Throwable ignored) {}
    }

    public static void stopMobAnimation(@Nullable Entity mob, String blueprintId, String animName) {
        if (mob == null || !mob.isValid() || !isAvailable()) return;
        try {
            ModeledEntity modeled = ModelEngineAPI.getModeledEntity(mob);
            if (modeled == null) return;
            modeled.getModel(blueprintId).ifPresent(am -> {
                AnimationHandler ah = am.getAnimationHandler();
                if (ah != null) {
                    ah.stopAnimation(animName);
                }
            });
        } catch (Throwable ignored) {}
    }

    public static @Nullable RayHandle spawnGodRay(String blueprintId, Location loc, double scale) {
        if (blueprintId == null || blueprintId.isBlank() || loc == null || loc.getWorld() == null || !isAvailable()) {
            return null;
        }
        try {
            ModelBlueprint bp = ModelEngineAPI.getBlueprint(blueprintId.trim());
            if (bp == null) return null;

            Dummy<?> dummy = new Dummy<>();
            dummy.setLocation(loc);
            dummy.setYBodyRot(loc.getYaw());
            dummy.setYHeadRot(loc.getYaw());
            dummy.setDetectingPlayers(true);

            ModeledEntity modeled = ModelEngineAPI.createModeledEntity(dummy);
            if (modeled == null) {
                dummy.setRemoved(true);
                return null;
            }
            ActiveModel active = ModelEngineAPI.createActiveModel(bp);
            if (active == null) {
                modeled.destroy();
                dummy.setRemoved(true);
                return null;
            }
            active.setCanHurt(false);
            active.setShadowVisible(false);
            active.setHitboxVisible(false);
            active.setBlockLight(15);
            active.setSkyLight(15);
            configureLongRangeDisplay(modeled, active, 96);
            if (Math.abs(scale - 1.0) > 0.02) {
                active.setScale(scale);
            }
            modeled.addModel(active, false);

            AnimationHandler ah = active.getAnimationHandler();
            if (ah != null) {
                ah.playAnimation("idle", 0.0, 0.25, 1.0, false);
            }

            RayHandle handle = new RayHandle(dummy, modeled, blueprintId.trim(), loc);
            ACTIVE_RAYS.add(handle);
            return handle;
        } catch (Throwable t) {
            return null;
        }
    }

    private static final int CRYSTAL_RENDER_RADIUS_BLOCKS = 46;
    private static final float CRYSTAL_VIEW_RANGE_MULT = 1.6f;

    /**
     * Optimizes dense cave crystals (700+ nodes) so near crystals (&lt;=46m, full 3D including vertical roof/walls)
     * render with crisp ModelEngine detail while distant crystals (&gt;46m) hand off cleanly to lightweight
     * 1-entity LOD prisms managed by {@code AbyssalCrystalService}.
     */
    private static void configureCrystalDisplay(ModeledEntity modeled, ActiveModel active) {
        try {
            active.setViewRange(CRYSTAL_VIEW_RANGE_MULT);
        } catch (Throwable ignored) {}
        try {
            var base = modeled.getBase();
            if (base != null) {
                base.setRenderRadius(CRYSTAL_RENDER_RADIUS_BLOCKS);
                var data = base.getData();
                if (data != null) {
                    data.setCullInterval(5);
                    data.setCullHitbox(pos -> BoundingBox.of(pos, 1.5, 1.5, 1.5));

                    data.setBackCull(true);
                    data.setBackCullType(CullType.CULLED);
                    data.setBackCullIgnoreRadius(12.0);
                    data.setBackCullAngle(-0.48);

                    // Disable vertical/blocked culling inside 46m so tall Y80 walls & Y120 roof crystals never clip prematurely
                    data.setVerticalCull(false);
                    data.setBlockedCull(false);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void configureLongRangeDisplay(ModeledEntity modeled, ActiveModel active, int rangeBlocks) {
        try {
            active.setViewRange(Math.max(1.0f, (float) rangeBlocks / 48.0f));
        } catch (Throwable ignored) {}
        try {
            var base = modeled.getBase();
            if (base != null) {
                base.setRenderRadius(rangeBlocks);
                var data = base.getData();
                if (data != null) {
                    data.setBlockedCull(false);
                    data.setVerticalCull(false);
                    data.setBackCull(false);
                }
            }
        } catch (Throwable ignored) {}
    }

    public static void cleanupAllRays() {
        Set<RayHandle> copy;
        synchronized (ACTIVE_RAYS) {
            copy = new HashSet<>(ACTIVE_RAYS);
            ACTIVE_RAYS.clear();
        }
        for (RayHandle handle : copy) {
            handle.destroy();
        }
    }
}
