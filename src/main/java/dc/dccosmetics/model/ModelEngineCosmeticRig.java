package dc.dccosmetics.model;

import com.ticxo.modelengine.api.ModelEngineAPI;
import com.ticxo.modelengine.api.animation.handler.AnimationHandler;
import com.ticxo.modelengine.api.entity.Dummy;
import com.ticxo.modelengine.api.generator.blueprint.ModelBlueprint;
import com.ticxo.modelengine.api.model.ActiveModel;
import com.ticxo.modelengine.api.model.ModeledEntity;
import com.ticxo.modelengine.api.model.PivotOverride;
import com.ticxo.modelengine.api.model.bone.ManualAnimator;
import com.ticxo.modelengine.api.model.bone.ModelBone;
import dc.dccosmetics.DCCosmetics;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Renders a DCE cosmetic as a real ModelEngine blueprint ({@code engine: modelengine})
 * attached to a synced ModelEngine {@link Dummy} following its owner (player, sculpt dummy,
 * or private Wardrobe mannequin) with slot anchors, offset/scale/rotation, head tracking,
 * viewer scoping, and hex tinting.
 */
public final class ModelEngineCosmeticRig {

    private final LivingEntity owner;
    private final CosmeticTemplate template;
    private final List<Player> scopedViewers;
    private final boolean isDummyOwner;
    private final boolean usePivotOverride;
    private final Set<UUID> forcedViewerIds = new HashSet<>();

    private Dummy<?> dummy;
    private ModeledEntity modeledEntity;
    private ActiveModel activeModel;
    private PivotOverride pivotOverride;
    private float baseScaleX = 1.0f, baseScaleY = 1.0f, baseScaleZ = 1.0f;
    private BukkitTask followTask;
    private float currentBodyYaw;
    private Location lastLoc;

    private ModelEngineCosmeticRig(LivingEntity owner, CosmeticTemplate template, List<Player> viewers, boolean isDummyOwner) {
        this.owner = owner;
        this.template = template;
        this.scopedViewers = viewers;
        this.isDummyOwner = isDummyOwner;
        this.usePivotOverride = (owner instanceof Player && !isDummyOwner);
        String slotInit = template.getEquipmentSlot() == null ? "" : template.getEquipmentSlot().trim().toLowerCase();
        this.currentBodyYaw = ActiveCosmetic.resolveBodyYaw(owner,
                "head".equals(slotInit), isDummyOwner, 0f, owner.getLocation().getYaw(),
                0.0, 0.0, 0.0, "boots".equals(slotInit));
        this.lastLoc = owner.getLocation().clone();
    }

    /** @return true when ModelEngine has a loaded blueprint with at least one bone for this template. */
    public static boolean isBlueprintReady(CosmeticTemplate template) {
        if (template == null || !template.isModelEngine()) return false;
        if (!Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) return false;
        String modelId = template.getModelId();
        if (modelId == null || modelId.isBlank()) return false;
        try {
            ModelBlueprint bp = ModelEngineAPI.getBlueprint(modelId.trim());
            return bp != null && bp.getBones() != null && !bp.getBones().isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** @return a running rig, or null when ModelEngine/blueprint is unavailable (caller falls back to holograms). */
    public static ModelEngineCosmeticRig tryStart(LivingEntity owner, CosmeticTemplate template, String colorHex, List<Player> viewers) {
        if (owner == null || template == null || !template.isModelEngine()) return null;
        if (!Bukkit.getPluginManager().isPluginEnabled("ModelEngine")) return null;
        try {
            String modelId = template.getModelId();
            if (modelId == null || modelId.isBlank()) return null;
            ModelBlueprint bp = ModelEngineAPI.getBlueprint(modelId.trim());
            if (bp == null || bp.getBones() == null || bp.getBones().isEmpty()) {
                DCCosmetics.getInstance().getLogger().warning("[ModelEngine] Blueprint '" + modelId
                        + "' is " + (bp == null ? "missing" : "empty (0 bones)") + " for cosmetic '" + template.getId()
                        + "'; falling back to holograms. Run /meg reload and /iazip after valid blueprint export.");
                return null;
            }

            boolean isDummy = DCCosmetics.getInstance().getSculptManager() != null
                    && DCCosmetics.getInstance().getSculptManager().getActiveDummies().containsValue(owner);

            ModelEngineCosmeticRig rig = new ModelEngineCosmeticRig(owner, template, viewers, isDummy);
            Location startLoc = rig.computeLocation(rig.currentBodyYaw);

            Dummy<?> dummy = new Dummy<>();
            dummy.setRenderRadius(48);
            if (dummy.getData() != null) {
                dummy.getData().setBlockedCull(false);
                dummy.getData().setVerticalCull(false);
                dummy.getData().setBackCull(false);
            }
            dummy.syncLocation(startLoc);

            boolean privateView = viewers != null && !viewers.isEmpty() && !isDummy && !(owner instanceof Player);
            if (privateView) {
                dummy.setDetectingPlayers(false);
                for (Player v : viewers) {
                    if (v != null && v.isOnline()) {
                        dummy.setForceViewing(v, true);
                        rig.forcedViewerIds.add(v.getUniqueId());
                    }
                }
            } else {
                dummy.setDetectingPlayers(true);
            }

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

            Vector3f gs = template.getGlobalScale() != null ? template.getGlobalScale() : new Vector3f(1f, 1f, 1f);
            float mScale = (float) template.getModelScale();
            rig.baseScaleX = Math.max(0.01f, gs.x() * mScale);
            rig.baseScaleY = Math.max(0.01f, gs.y() * mScale);
            rig.baseScaleZ = Math.max(0.01f, gs.z() * mScale);
            active.setScale(new Vector3f(rig.baseScaleX, rig.baseScaleY, rig.baseScaleZ));

            Color tint = parseHexColor(colorHex);
            if (tint != null) {
                active.setDefaultTint(tint);
            }

            modeled.addModel(active, false);
            if (active.getBones() == null || active.getBones().isEmpty()) {
                DCCosmetics.getInstance().getLogger().warning("[ModelEngine] ActiveModel '" + modelId
                        + "' generated 0 bones for cosmetic '" + template.getId() + "'; falling back to holograms.");
                modeled.destroy();
                dummy.setRemoved(true);
                return null;
            }
            if (rig.usePivotOverride) {
                try {
                    PivotOverride po = ModelEngineAPI.getPivotOverrideRegistry().getOrCreate(owner);
                    active.setPivotOverride(po);
                    rig.pivotOverride = po;
                } catch (Throwable ignored) {}
            }
            if (dummy.getBodyRotationController() != null) {
                dummy.getBodyRotationController().setRotationDelay(0);
                dummy.getBodyRotationController().setRotationDuration(0);
            }
            modeled.setYBodyRotImmediately(startLoc.getYaw());
            modeled.setYHeadRotImmediately(startLoc.getYaw());
            modeled.setXHeadRotImmediately(startLoc.getPitch());
            rig.attachRootRotationAnimator(active);

            AnimationHandler ah = active.getAnimationHandler();
            if (ah != null && template.getModelAnimation() != null && !template.getModelAnimation().isBlank()) {
                try {
                    ah.playAnimation(template.getModelAnimation(), 0.0, 0.2, 1.0, true);
                } catch (Throwable ignored) {}
            }

            rig.dummy = dummy;
            rig.modeledEntity = modeled;
            rig.activeModel = active;
            rig.followTask = Bukkit.getScheduler().runTaskTimer(DCCosmetics.getInstance(), rig::tick, 1L, 1L);
            return rig;
        } catch (Throwable t) {
            return null;
        }
    }

    private Location computeLocation(float bodyYaw) {
        Location ownerLoc = owner.getLocation();
        String slot = template.getEquipmentSlot() == null ? "" : template.getEquipmentSlot().trim().toLowerCase();
        boolean isHead = "head".equals(slot);
        double y = switch (slot) {
            case "head" -> 1.6;
            case "chest" -> 1.1;
            case "waist" -> 0.7;
            default -> 0.0;
        };
        if (owner instanceof Player p && p.isSneaking()) {
            y -= switch (slot) {
                case "head" -> 0.28;
                case "chest" -> 0.20;
                case "waist" -> 0.12;
                default -> 0.0;
            };
        }

        Vector3f off = template.getGlobalOffset() != null ? template.getGlobalOffset() : new Vector3f();

        float effectiveYaw = ("head".equals(slot) || isDummyOwner || !(owner instanceof Player) || owner.hasMetadata("NPC"))
                ? ownerLoc.getYaw() : bodyYaw;
        float yawRad = (float) Math.toRadians(effectiveYaw);
        double cos = Math.cos(yawRad);
        double sin = Math.sin(yawRad);
        double wx = off.x() * cos - off.z() * sin;
        double wz = off.x() * sin + off.z() * cos;

        Location out = ownerLoc.clone().add(wx, y + off.y(), wz);
        float pitchOut = isHead ? ownerLoc.getPitch() : 0f;
        out.setYaw(effectiveYaw);
        out.setPitch(pitchOut);
        return out;
    }

    private void attachRootRotationAnimator(ActiveModel active) {
        Vector3f gRot = template.getGlobalRotation() != null ? template.getGlobalRotation() : new Vector3f();
        String slot = template.getEquipmentSlot() == null ? "" : template.getEquipmentSlot().trim().toLowerCase();
        boolean isHead = "head".equals(slot);
        boolean headNeedsRootPitch = isHead && !active.getBones().containsKey("head");
        if (!usePivotOverride && gRot.lengthSquared() <= 1e-6f && !headNeedsRootPitch) {
            return;
        }
        Vector3f off = template.getGlobalOffset() != null ? template.getGlobalOffset() : new Vector3f();
        ManualAnimator animator = new ManualAnimator() {
            @Override
            public boolean applyBoneDefaultLocal() {
                return true;
            }

            @Override
            public void animate(ModelBone bone) {
                if (active.getAnimationHandler() != null) {
                    active.getAnimationHandler().updateBone(bone);
                }
                float pitchExtra = headNeedsRootPitch ? owner.getLocation().getPitch() : 0f;
                Quaternionf rotQ = new Quaternionf().rotationXYZ(
                        (float) Math.toRadians(gRot.x() + pitchExtra),
                        (float) Math.toRadians(gRot.y()),
                        (float) Math.toRadians(gRot.z())
                );
                bone.getLocalTransform().mutatePosition(pos -> {
                    pos.rotate(rotQ);
                    if (usePivotOverride) {
                        double slotY = switch (slot) {
                            case "head" -> 1.6;
                            case "chest" -> 1.1;
                            case "waist" -> 0.7;
                            default -> 0.0;
                        };
                        if (owner instanceof Player p && p.isSneaking()) {
                            slotY -= switch (slot) {
                                case "head" -> 0.28;
                                case "chest" -> 0.20;
                                case "waist" -> 0.12;
                                default -> 0.0;
                            };
                        }
                        pos.add(off.x() / baseScaleX,
                                (float) ((slotY + off.y()) / baseScaleY),
                                off.z() / baseScaleZ);
                    }
                });
                bone.getLocalTransform().mutateLeftQuaternion(q -> {
                    Quaternionf combined = new Quaternionf(rotQ).mul(q);
                    q.set(combined);
                });
            }
        };
        for (ModelBone bone : active.getBones().values()) {
            if (bone != null && bone.getParent() == null) {
                bone.setManualAnimator(animator);
            }
        }
    }

    private void tick() {
        if (dummy == null || modeledEntity == null) return;
        if (!owner.isValid()) {
            stop();
            return;
        }

        Location oLoc = owner.getLocation();
        float pYaw = oLoc.getYaw() % 360f;
        if (pYaw < 0) pYaw += 360f;

        String slot = template.getEquipmentSlot() == null ? "" : template.getEquipmentSlot().trim().toLowerCase();
        double dx = (lastLoc != null && oLoc.getWorld().equals(lastLoc.getWorld())) ? (oLoc.getX() - lastLoc.getX()) : 0.0;
        double dz = (lastLoc != null && oLoc.getWorld().equals(lastLoc.getWorld())) ? (oLoc.getZ() - lastLoc.getZ()) : 0.0;
        double horizDist = Math.hypot(dx, dz);
        currentBodyYaw = ActiveCosmetic.resolveBodyYaw(owner, "head".equals(slot), isDummyOwner, currentBodyYaw, pYaw, dx, dz, horizDist, "boots".equals(slot));
        lastLoc = oLoc.clone();

        boolean hidden = owner instanceof Player p && (p.isFlying() || p.isGliding());
        if (usePivotOverride) {
            Location syncLoc = oLoc.clone();
            float effectiveYaw = "head".equals(slot) ? oLoc.getYaw() : currentBodyYaw;
            syncLoc.setYaw(effectiveYaw);
            syncLoc.setPitch("head".equals(slot) ? oLoc.getPitch() : 0f);
            dummy.syncLocation(syncLoc);
            modeledEntity.setYBodyRotImmediately(effectiveYaw);
            modeledEntity.setYHeadRotImmediately(effectiveYaw);
            modeledEntity.setXHeadRotImmediately(syncLoc.getPitch());
            if (activeModel != null) {
                if (hidden) {
                    activeModel.setScale(new Vector3f(0.0001f, 0.0001f, 0.0001f));
                } else {
                    activeModel.setScale(new Vector3f(baseScaleX, baseScaleY, baseScaleZ));
                }
            }
        } else {
            Location loc = computeLocation(currentBodyYaw);
            if (hidden) loc.add(0, -300, 0);

            dummy.syncLocation(loc);
            modeledEntity.setYBodyRotImmediately(loc.getYaw());
            modeledEntity.setYHeadRotImmediately(loc.getYaw());
            modeledEntity.setXHeadRotImmediately(loc.getPitch());
        }

        if (scopedViewers != null && !forcedViewerIds.isEmpty()) {
            for (Player v : scopedViewers) {
                if (v != null && v.isOnline() && forcedViewerIds.add(v.getUniqueId())) {
                    dummy.setForceViewing(v, true);
                }
            }
        }
    }

    private static Color parseHexColor(String hex) {
        if (hex == null || hex.isBlank()) return null;
        String clean = hex.trim().replace("#", "");
        if (clean.length() != 6 || "ffffff".equalsIgnoreCase(clean)) return null;
        try {
            int rgb = Integer.parseInt(clean, 16);
            return Color.fromRGB(rgb);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public void stop() {
        if (followTask != null) {
            followTask.cancel();
            followTask = null;
        }
        if (modeledEntity != null) {
            try { modeledEntity.destroy(); } catch (Throwable ignored) {}
            modeledEntity = null;
        }
        if (pivotOverride != null) {
            try {
                if (pivotOverride.getPassengers().isEmpty()) {
                    ModelEngineAPI.getPivotOverrideRegistry().remove(owner.getUniqueId());
                }
            } catch (Throwable ignored) {}
            pivotOverride = null;
        }
        if (dummy != null) {
            try { dummy.setRemoved(true); } catch (Throwable ignored) {}
            dummy = null;
        }
        activeModel = null;
        forcedViewerIds.clear();
    }
}
