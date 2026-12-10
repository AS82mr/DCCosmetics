package dc.dccosmetics.model;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.api.DisplayWrapper;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ActiveCosmetic {
    private final LivingEntity owner;
    private final CosmeticTemplate template;
    private final String colorHex;

    private final Map<String, DisplayWrapper> activeNodes = new HashMap<>();
    private final List<Player> viewers = new java.util.concurrent.CopyOnWriteArrayList<>();
    private BukkitTask trackingTask;
    private ModelEngineCosmeticRig meRig;

    private float currentYaw = 0;
    private long tickCounter = 0;
    private Location lastWalkLoc = null;
    private float proceduralWalkPhase = 0f;
    private float wingFlapPhase = 0f;
    private float currentBodyYaw = 0f;
    private int stationaryTicks = 0;
    public static String ISOLATED_NODE = null;
    public static boolean DEBUG_BOOTS = false;
    public static boolean DEBUG_CORNERS = false;

    public ActiveCosmetic(LivingEntity owner, CosmeticTemplate template, String colorHex) {
        this(owner, template, colorHex, null);
    }

    public ActiveCosmetic(LivingEntity owner, CosmeticTemplate template, String colorHex, List<Player> viewers) {
        this.owner = owner;
        this.template = template;
        this.colorHex = colorHex;
        if (viewers != null) {
            this.viewers.addAll(viewers);
        }
    }

    public String getColorHex() { return colorHex; }

    public void spawn() {
        if (template == null) return;
        if (viewers.isEmpty()) {
            viewers.addAll(owner.getWorld().getPlayers());
        }

        currentBodyYaw = resolveBodyYaw(owner,
                "head".equalsIgnoreCase(template.getEquipmentSlot().trim()),
                false,
                0f,
                owner.getLocation().getYaw(),
                0.0, 0.0, 0.0,
                "boots".equalsIgnoreCase(template.getEquipmentSlot().trim()));

        boolean isBoots = "boots".equalsIgnoreCase(template.getEquipmentSlot().trim());
        boolean isChest = "chest".equalsIgnoreCase(template.getEquipmentSlot().trim());
        boolean isWaist = "waist".equalsIgnoreCase(template.getEquipmentSlot().trim());
        boolean isHead = "head".equalsIgnoreCase(template.getEquipmentSlot().trim());
        boolean isSword = "sword".equalsIgnoreCase(template.getEquipmentSlot().trim());
        boolean isVanillaHead = isHead && !DCCosmetics.getInstance().getTemplateRegistry().isCustomHeadTracking(template.getId());
        boolean isBlockbench = template.isBlockbench();



        boolean isDummy = DCCosmetics.getInstance().getSculptManager().getActiveDummies().containsValue(owner);

        // engine: modelengine -> real model rig (falls back to holograms if ModelEngine / blueprint is missing)
        if (template.isModelEngine()) {
            if (isSword && !isDummy) return;
            meRig = ModelEngineCosmeticRig.tryStart(owner, template, colorHex, viewers);
            if (meRig != null) return;
        }

        if (isSword && !isDummy) {
            // SWORDS ARE NOW COMBAT RUNE EFFECTS! They do not spawn persistently around the player!
            return;
        }

        for (Map.Entry<String, CosmeticNode> entry : template.getNodes().entrySet()) {
            CosmeticNode nodeData = entry.getValue();

            String finalColor = this.colorHex;
            if (nodeData.getColor() != null && !nodeData.getColor().trim().isEmpty()) {
                finalColor = nodeData.getColor();
            }

            Vector3f frontRot = new Vector3f(nodeData.getRotation());
            spawnNode(nodeData, frontRot, finalColor, entry.getKey() + "_front", isVanillaHead, isBlockbench);

            if (nodeData.isTwoSided()) {
                Vector3f backRot = new Vector3f(-nodeData.getRotation().x(), nodeData.getRotation().y() + 180, -nodeData.getRotation().z());
                spawnNode(nodeData, backRot, finalColor, entry.getKey() + "_back", isVanillaHead, isBlockbench);
            }
        }

        startTracking(isBoots, isChest, isWaist, isHead, isVanillaHead);
    }

    private void spawnNode(CosmeticNode nodeData, Vector3f rot, String color, String id, boolean isVanillaHead, boolean isBlockbench) {
        var packetAdapter = DCCosmetics.getInstance().getPacketAdapter();
        DisplayWrapper nodeDisplay = packetAdapter.createBlockDisplay(viewers, owner.getLocation());

        if (nodeDisplay instanceof dc.dccosmetics.nms.ProtocolDisplayWrapper pNode) {
            pNode.setBlockbenchMode(isBlockbench);
            pNode.setOpacity(nodeData.getOpacity());
        }

        nodeDisplay.setScale(nodeData.getScale());

        Vector3f finalTranslation = new Vector3f(nodeData.getTranslation());
        finalTranslation.add(template.getGlobalOffset()); // Fully respect user's YAML offsets!
        nodeDisplay.setTranslation(finalTranslation);

        nodeDisplay.setRotation(rot);
        nodeDisplay.setColor(color);
        nodeDisplay.update();

        if (nodeDisplay instanceof dc.dccosmetics.nms.ProtocolDisplayWrapper pNode) {
            // DELAY THE MOUNT! Solves the vanishing packet race condition instantly!
            Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> {
                if (!owner.isValid()) return;
                pNode.mountToEntity(owner.getEntityId()); // NO MORE ANCHOR! All cosmetics ride the player to prevent chunk culling completely!
            }, 2L);
        }

        activeNodes.put(id, nodeDisplay);
    }

    private void startTracking(boolean isBoots, boolean isChest, boolean isWaist, boolean isHead, boolean isVanillaHead) {
        boolean hasNodeAnim = template.getNodes().values().stream().anyMatch(CosmeticNode::isAnimated);
        boolean isDummy = DCCosmetics.getInstance().getSculptManager().getActiveDummies().containsValue(owner);
        boolean isBlockbench = template.isBlockbench();

        // Synchronous loop because we are cleanly teleporting a Bukkit Anchor (0% CPU impact)
        trackingTask = Bukkit.getScheduler().runTaskTimer(DCCosmetics.getInstance(), () -> {
            if (!owner.isValid()) {
                despawn();
                return;
            }

            tickCounter++;
            Location pLoc = owner.getLocation();

            float pYaw = pLoc.getYaw() % 360;
            if (pYaw < 0) pYaw += 360;

            // --- VIEWER TRACKER (Fixes the Join/Teleport Visibility Bug!) ---
            List<Player> worldPlayers = owner.getWorld().getPlayers();
            for (Player viewer : worldPlayers) {
                if (!viewers.contains(viewer)) {
                    viewers.add(viewer);
                    for (DisplayWrapper node : activeNodes.values()) {
                        if (node instanceof dc.dccosmetics.nms.ProtocolDisplayWrapper pNode) {
                            pNode.addViewerAndShow(viewer, owner.getEntityId());
                        }
                    }
                }
            }
            // Remove players who left or changed worlds
            viewers.removeIf(v -> !v.isOnline() || !v.getWorld().equals(owner.getWorld()));

            // --- FLIGHT DISABLER ---
            boolean isHidden = (owner instanceof Player p) && (p.isFlying() || p.isGliding() || (!p.isOnGround() && p.getVelocity().lengthSquared() > 0.8));

            // --- 1. PROCEDURAL HORIZONTAL WALK ENGINE (Ignores vertical Y jumps) ---
            float legSwing = 0f;
            double dx = (lastWalkLoc != null && pLoc.getWorld().equals(lastWalkLoc.getWorld())) ? (pLoc.getX() - lastWalkLoc.getX()) : 0.0;
            double dz = (lastWalkLoc != null && pLoc.getWorld().equals(lastWalkLoc.getWorld())) ? (pLoc.getZ() - lastWalkLoc.getZ()) : 0.0;
            double horizDist = Math.hypot(dx, dz);

            if (isBoots) {
                if (horizDist > 0.015 && owner.isOnGround()) {
                    double pYawRad = Math.toRadians(pYaw);
                    double dotForward = dx * (-Math.sin(pYawRad)) + dz * Math.cos(pYawRad);
                    float moveSign = dotForward < -0.01 ? -1.0f : 1.0f;
                    proceduralWalkPhase += moveSign * (float) (horizDist * 5.2f);
                } else {
                    float nearestZero = (float) (Math.round(proceduralWalkPhase / Math.PI) * Math.PI);
                    if (Math.abs(nearestZero - proceduralWalkPhase) > 0.01f) {
                        proceduralWalkPhase += (nearestZero - proceduralWalkPhase) * 0.65f;
                    } else {
                        proceduralWalkPhase = nearestZero;
                    }
                }
                legSwing = (float) Math.sin(proceduralWalkPhase);
            }

            // --- 2. RESPONSIVE BODY YAW TRACKING (Authentic Chest/Torso Alignment) ---
            currentBodyYaw = resolveBodyYaw(owner, isHead, isDummy, currentBodyYaw, pYaw, dx, dz, horizDist, isBoots);
            if (!isHead && !isDummy) {
                stationaryTicks = horizDist > 0.015 ? 0 : stationaryTicks + 1;
            }

            // --- 3. PROCEDURAL WING ENGINE ---
            if (isChest) {
                float yVel = (float) owner.getVelocity().getY();
                boolean isFalling = !owner.isOnGround() && yVel < -0.1;
                boolean isJumping = !owner.isOnGround() && yVel > 0.1;
                float targetWingFlap;

                if (isJumping) targetWingFlap = 1.0f;
                else if (isFalling) targetWingFlap = 0.6f + (float) (Math.sin(tickCounter * 0.4) * 0.4f);
                else if (owner instanceof Player p && p.isSprinting()) targetWingFlap = 0.3f + (float) (Math.sin(tickCounter * 0.8) * 0.3f);
                else targetWingFlap = (float) (Math.sin(tickCounter * 0.1) * 0.1f);

                wingFlapPhase += (targetWingFlap - wingFlapPhase) * 0.2f;
            }

            lastWalkLoc = pLoc.clone();

            // --- 4. CALCULATE LOCAL MOUNT TRANSLATION ---
            float targetY = 0f;
            if (isHead) targetY = 1.6f;
            else if (isChest) targetY = 1.1f;
            else if (isWaist) targetY = 0.7f;
            else if (isBoots) targetY = 0.0f; // PERFECTLY ON THE FLOOR

            float mountOffset = (owner instanceof Player) ? 1.8f : 1.975f; // Push down from head to feet natively!
            float sneakCompensation = (owner instanceof Player p && p.isSneaking()) ? 0.3f : 0f; // Keep on floor when shifting
            float verticalTranslation = targetY - mountOffset + sneakCompensation;
            float pitchOffset = isHead ? pLoc.getPitch() : 0f;

            if (DEBUG_BOOTS && tickCounter % 20 == 0) {
                DCCosmetics.getInstance().getLogger().info("[DEBUG-COSMETICS] " + template.getId() + " (" + template.getEquipmentSlot() + ") is running.");
                DCCosmetics.getInstance().getLogger().info("  -> Applied Vertical Drop: " + verticalTranslation + " (Sneak: " + sneakCompensation + ")");
            }

            // Calculate global animation offsets if it's blockbench
            Vector3f globalAnimTrans = new Vector3f();
            float globalAnimYaw = 0f;

            if (isBlockbench && template.isAnimated()) {
                String type = template.getAnimationType();
                float speed = template.getAnimationSpeed();
                if ("float".equalsIgnoreCase(type)) {
                    globalAnimTrans.add(0, (float) Math.sin(tickCounter * speed * 0.1f) * 0.2f, 0);
                } else if ("glitch".equalsIgnoreCase(type)) {
                    if (Math.random() < 0.1) {
                        globalAnimTrans.add((float)(Math.random() * 0.2 - 0.1), (float)(Math.random() * 0.2 - 0.1), (float)(Math.random() * 0.2 - 0.1));
                    }
                } else if ("spin".equalsIgnoreCase(type)) {
                    globalAnimYaw = (tickCounter * speed) % 360;
                }
            } else if (template.isAnimated()) {
                // Legacy support for non-blockbench global spin
                globalAnimYaw = (tickCounter * template.getAnimationSpeed()) % 360;
            }

            // IDENTIFY THE EDITOR FOR HEARTBEAT ANIMATION
            UUID editorId = null;
            if (isDummy) {
                for (Map.Entry<UUID, LivingEntity> e : DCCosmetics.getInstance().getSculptManager().getActiveDummies().entrySet()) {
                    if (e.getValue().equals(owner)) {
                        editorId = e.getKey();
                        break;
                    }
                }
            }
            String activeComp = editorId != null ? DCCosmetics.getInstance().getDialogEditorManager().getActiveComponent(editorId) : null;

            for (Map.Entry<String, DisplayWrapper> entry : activeNodes.entrySet()) {
                String id = entry.getKey();
                DisplayWrapper node = entry.getValue();

                String originalId = id.replace("_front", "").replace("_back", "");
                CosmeticNode originalNode = template.getNodes().get(originalId);

                if (ISOLATED_NODE != null && !ISOLATED_NODE.equalsIgnoreCase("clear")) {
                    if (!originalId.equalsIgnoreCase(ISOLATED_NODE) && !id.equalsIgnoreCase(ISOLATED_NODE)) {
                        node.setScale(new Vector3f(0.001f, 0.001f, 0.001f));
                        continue; // Hide this node so we can isolate the broken one!
                    }
                }

                if (originalNode != null) {
                    Vector3f newTrans = new Vector3f(originalNode.getTranslation());
                    
                    boolean isBack = id.endsWith("_back");

                    org.joml.Quaternionf localQ;
                    if (originalNode.getOrientation() != null) {
                        // THE ULTIMATE FIX: Bypass Euler extraction entirely! Prevents faces from stretching!
                        localQ = new org.joml.Quaternionf(originalNode.getOrientation());
                    } else {
                        localQ = new org.joml.Quaternionf().rotationXYZ(
                                (float) Math.toRadians(originalNode.getRotation().x()),
                                (float) Math.toRadians(originalNode.getRotation().y()),
                                (float) Math.toRadians(originalNode.getRotation().z())
                        );
                    }

                    // THE FIX: True Mathematical Mirroring!
                    // Manually flipping Euler angles causes precision overhangs (the "little extra" glitch).
                    // Rotating the local Quaternion by exactly PI natively flips the plane flawlessly!
                    if (isBack) {
                        localQ.rotateLocalY((float) Math.PI);
                    }

                    if (isBlockbench) {
                        // Apply global unified Blockbench animation translations FIRST, before orbiting!
                        newTrans.add(globalAnimTrans);
                    } else {
                        // --- 5. LOCAL PROCEDURAL ANIMATIONS (Apply before global orbit) ---
                        if (isBoots && originalId.toLowerCase().contains("left")) {
                            newTrans.add(0, Math.max(0, legSwing * 0.09f), legSwing * 0.16f);
                            localQ.rotateLocalX(legSwing * 0.30f);
                        } else if (isBoots && originalId.toLowerCase().contains("right")) {
                            newTrans.add(0, Math.max(0, -legSwing * 0.09f), -legSwing * 0.16f);
                            localQ.rotateLocalX(-legSwing * 0.30f);
                        }

                        if (isChest && originalId.toLowerCase().contains("wing_left")) {
                            localQ.rotateLocalY((float) Math.toRadians(-wingFlapPhase * 40f));
                            localQ.rotateLocalZ((float) Math.toRadians(wingFlapPhase * 20f));
                        } else if (isChest && originalId.toLowerCase().contains("wing_right")) {
                            localQ.rotateLocalY((float) Math.toRadians(wingFlapPhase * 40f));
                            localQ.rotateLocalZ((float) Math.toRadians(-wingFlapPhase * 20f));
                        }

                        if (originalNode.isAnimated()) {
                            String type = originalNode.getAnimationType();
                            float speed = originalNode.getAnimationSpeed();
                            if ("spin".equalsIgnoreCase(type)) {
                                localQ.rotateLocalY((float) Math.toRadians(-(tickCounter * speed) % 360));
                            } else if ("float".equalsIgnoreCase(type)) {
                                newTrans.add(0, (float) Math.sin(tickCounter * speed * 0.1f) * 0.2f, 0);
                            } else if ("glitch".equalsIgnoreCase(type)) {
                                if (Math.random() < 0.1) {
                                    newTrans.add((float)(Math.random() * 0.2 - 0.1), (float)(Math.random() * 0.2 - 0.1), (float)(Math.random() * 0.2 - 0.1));
                                }
                            }
                        }
                    }

                    // Apply Global Scale
                    newTrans.mul(template.getGlobalScale());

                    // UNIFIED RIGID BODY GLOBAL ROTATION (Gimbal Lock Free)
                    if (template.getGlobalRotation().lengthSquared() > 0) {
                        org.joml.Quaternionf gRot = new org.joml.Quaternionf().rotationXYZ(
                                (float) Math.toRadians(template.getGlobalRotation().x()),
                                (float) Math.toRadians(template.getGlobalRotation().y()),
                                (float) Math.toRadians(template.getGlobalRotation().z())
                        );
                        newTrans.rotate(gRot);
                        gRot.mul(localQ, localQ); // Pre-multiply global into local!
                    }

                    // Apply Global Offsets & Vertical Drops
                    newTrans.add(template.getGlobalOffset());
                    newTrans.add(0, verticalTranslation, 0);

                    // Orbit around Player Yaw
                    float targetYaw = isHead ? pLoc.getYaw() : currentBodyYaw;
                    float globalOrbitYaw = targetYaw + globalAnimYaw;
                    newTrans.rotateY((float) Math.toRadians(-globalOrbitYaw));
                    
                    org.joml.Quaternionf orbitQ = new org.joml.Quaternionf().rotationY((float) Math.toRadians(-globalOrbitYaw));
                    orbitQ.mul(localQ, localQ);

                    if (isHead && !isVanillaHead) {
                        org.joml.Quaternionf pitchQ = new org.joml.Quaternionf().rotationX((float) Math.toRadians(pitchOffset));
                        pitchQ.mul(localQ, localQ);
                    }

                    node.setTranslation(newTrans);
                    if (node instanceof dc.dccosmetics.nms.ProtocolDisplayWrapper pNode) {
                        pNode.setRawQuaternion(localQ);
                        
                        // THE HEARTBEAT FIX: Pulsing opacity for the actively edited component!
                        if (activeComp != null && (originalId.equals(activeComp) || originalId.startsWith(activeComp + "_"))) {
                            // Oscillates the opacity dynamically between 0.3 and 1.0!
                            double pulse = 0.3 + (Math.abs(Math.sin(tickCounter * 0.1)) * 0.7); 
                            pNode.setOpacity(pulse * originalNode.getOpacity());
                        } else {
                            pNode.setOpacity(originalNode.getOpacity());
                        }
                    }

                    if (isHidden && !isDummy) {
                        node.setScale(new Vector3f(0.001f, 0.001f, 0.001f));
                    } else {
                        node.setScale(new Vector3f(originalNode.getScale()).mul(template.getGlobalScale()));
                    }

                    node.update();

                    // THE ULTIMATE DEBUGGER: Plots the 4 Mathematical Corners of the plane!
                    // If the flames form a perfectly sealed box, the importer math is flawless!
                    // If the paper doesn't reach the flames, you need to adjust the BB_MAGIC_X/Y ratio!
                    if (DEBUG_CORNERS && isBlockbench && tickCounter % 5 == 0) {
                        float hw = originalNode.getScale().x * template.getGlobalScale().x / 2.0f;
                        float hh = originalNode.getScale().y * template.getGlobalScale().y / 2.0f;
                        Vector3f[] corners = {
                                new Vector3f(hw, hh, 0), new Vector3f(-hw, hh, 0),
                                new Vector3f(hw, -hh, 0), new Vector3f(-hw, -hh, 0)
                        };
                        for (Vector3f c : corners) {
                            c.rotate(localQ).add(newTrans);
                            Location cornerLoc = pLoc.clone().add(c.x, c.y, c.z);
                            owner.getWorld().spawnParticle(org.bukkit.Particle.FLAME, cornerLoc, 1, 0, 0, 0, 0);
                        }
                    }
                }
            }
        }, 0L, 1L);
    }

    public void despawn() {
        if (meRig != null) { meRig.stop(); meRig = null; }
        if (trackingTask != null) trackingTask.cancel();
        for (DisplayWrapper node : activeNodes.values()) {
            if (node instanceof dc.dccosmetics.nms.ProtocolDisplayWrapper pNode) {
                pNode.unmountFromEntity(owner.getEntityId());
            }
            node.destroy();
        }
        activeNodes.clear();
    }

    public CosmeticTemplate getTemplate() { return template; }

    /**
     * Resolves authentic chest/torso yaw:
     * - Head cosmetics & non-player mannequins follow entity yaw directly.
     * - Real players use Paper's server-tracked {@link LivingEntity#getBodyYaw()} ({@code yBodyRot})
     *   so chest/back/waist/boots cosmetics stay strictly parallel to the player's torso within the
     *   vanilla ±50° head-look deadzone and rotate 1:1 whenever the chest actually turns.
     */
    public static float resolveBodyYaw(LivingEntity owner, boolean isHead, boolean isDummy,
                                       float currentBodyYaw, float pYaw,
                                       double dx, double dz, double horizDist, boolean isBoots) {
        if (isHead || isDummy || !(owner instanceof Player p) || p.hasMetadata("NPC")) {
            return normalizeYaw360(pYaw);
        }
        try {
            float serverBodyYaw = p.getBodyYaw();
            if (!Float.isNaN(serverBodyYaw) && !Float.isInfinite(serverBodyYaw)) {
                return normalizeYaw360(serverBodyYaw);
            }
        } catch (Throwable ignored) {}
        return updateBodyYaw(currentBodyYaw, pYaw, dx, dz, horizDist, isBoots);
    }

    public static float normalizeYaw360(float yaw) {
        float a = yaw % 360f;
        if (a < 0f) a += 360f;
        return a;
    }

    /**
     * Vanilla-faithful fallback body/leg yaw simulation matching Minecraft's {@code LivingEntity.tickHeadTurn}
     * (±50° idle chest deadzone, ±75° max neck twist, and directional strafe alignment while moving).
     */
    public static float updateBodyYaw(float currentBodyYaw, float pYaw, double dx, double dz, double horizDist, boolean isBoots) {
        if (horizDist > 0.05) {
            float moveYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            double pYawRad = Math.toRadians(pYaw);
            double dotForward = dx * (-Math.sin(pYawRad)) + dz * Math.cos(pYawRad);
            if (dotForward < -0.01) {
                moveYaw += 180f;
            }
            float moveRel = wrapAngle180(moveYaw - pYaw);
            float maxStrafe = isBoots ? 45f : 38f;
            if (Math.abs(moveRel) > maxStrafe) {
                moveRel = moveRel > 0 ? maxStrafe : -maxStrafe;
            }
            float targetYaw = pYaw + moveRel;
            float diff = wrapAngle180(targetYaw - currentBodyYaw);
            currentBodyYaw += diff * 0.3f;
        }

        float neckDiff = wrapAngle180(pYaw - currentBodyYaw);
        if (neckDiff < -75f) {
            currentBodyYaw = pYaw + 75f;
        } else if (neckDiff >= 75f) {
            currentBodyYaw = pYaw - 75f;
        }
        neckDiff = wrapAngle180(pYaw - currentBodyYaw);
        if (neckDiff * neckDiff > 2500f) {
            currentBodyYaw += neckDiff * 0.2f;
        }

        return normalizeYaw360(currentBodyYaw);
    }

    private static float wrapAngle180(float angle) {
        float a = angle % 360f;
        if (a < -180f) a += 360f;
        if (a > 180f) a -= 360f;
        return a;
    }
}