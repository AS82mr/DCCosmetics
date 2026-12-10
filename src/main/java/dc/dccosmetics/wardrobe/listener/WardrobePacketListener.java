package dc.dccosmetics.wardrobe.listener;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.model.CosmeticTemplate;
import dc.dccosmetics.wardrobe.WardrobeManager;
import dc.dccosmetics.wardrobe.WardrobeSession;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class WardrobePacketListener {

    private final WardrobeManager manager;
    private final Map<UUID, Long> lastPitchSyncMs = new ConcurrentHashMap<>();
    private static final Map<Integer, double[]> cachedDisplaySpawnPos = new ConcurrentHashMap<>();

    public static double[] getCachedDisplayPos(int entityId) {
        return cachedDisplaySpawnPos.get(entityId);
    }

    public WardrobePacketListener(WardrobeManager manager) {
        this.manager = manager;
    }

    public void register() {
        ProtocolLibrary.getProtocolManager().addPacketListener(
            new PacketAdapter(DCCosmetics.getInstance(), PacketType.Play.Client.USE_ENTITY) {
                @Override
                public void onPacketReceiving(PacketEvent event) {
                    Player player = event.getPlayer();
                    if (!manager.isInWardrobe(player)) return;

                    event.setCancelled(true);

                    boolean isAttack = false;
                    try {
                        var actions = event.getPacket().getEntityUseActions();
                        if (actions != null && actions.size() > 0) {
                            var act = actions.readSafely(0);
                            if (act == com.comphenix.protocol.wrappers.EnumWrappers.EntityUseAction.ATTACK) {
                                isAttack = true;
                            }
                        }
                    } catch (Throwable ignored) {}

                    if (isAttack) {
                        Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> manager.handleConfirmNavigation(player));
                    } else {
                        Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
                            WardrobeSession session = manager.getSession(player);
                            if (session != null && !session.isInCinematic() && (session.getHud() != null || manager.getWardrobeVersion() == 2)) {
                                manager.handleBackNavigation(player);
                            }
                        });
                    }
                }
            }
        );

        ProtocolLibrary.getProtocolManager().addPacketListener(
            new PacketAdapter(DCCosmetics.getInstance(), PacketType.Play.Client.USE_ITEM) {
                @Override
                public void onPacketReceiving(PacketEvent event) {
                    Player player = event.getPlayer();
                    if (!manager.isInWardrobe(player)) return;

                    event.setCancelled(true);
                    Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
                        WardrobeSession session = manager.getSession(player);
                        if (session != null && !session.isInCinematic() && (session.getHud() != null || manager.getWardrobeVersion() == 2)) {
                            manager.handleBackNavigation(player);
                        }
                    });
                }
            }
        );

        ProtocolLibrary.getProtocolManager().addPacketListener(
            new PacketAdapter(DCCosmetics.getInstance(), PacketType.Play.Client.USE_ITEM_ON) {
                @Override
                public void onPacketReceiving(PacketEvent event) {
                    Player player = event.getPlayer();
                    if (!manager.isInWardrobe(player)) return;

                    event.setCancelled(true);
                    Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> {
                        WardrobeSession session = manager.getSession(player);
                        if (session != null && !session.isInCinematic() && (session.getHud() != null || manager.getWardrobeVersion() == 2)) {
                            manager.handleBackNavigation(player);
                        }
                    });
                }
            }
        );

        ProtocolLibrary.getProtocolManager().addPacketListener(
            new PacketAdapter(DCCosmetics.getInstance(), PacketType.Play.Client.ARM_ANIMATION) {
                @Override
                public void onPacketReceiving(PacketEvent event) {
                    Player player = event.getPlayer();
                    if (!manager.isInWardrobe(player)) return;

                    WardrobeSession session = manager.getSession(player);
                    if (session == null || (session.getHud() == null && manager.getWardrobeVersion() != 2)) return;
                    if (session.isInCinematic()) return;

                    event.setCancelled(true);

                    DCCosmetics.getInstance().getServer().getScheduler().runTask(
                        DCCosmetics.getInstance(),
                        () -> manager.handleConfirmNavigation(player)
                    );
                }
            }
        );

        ProtocolLibrary.getProtocolManager().addPacketListener(
            new PacketAdapter(DCCosmetics.getInstance(), PacketType.Play.Client.BLOCK_DIG) {
                @Override
                public void onPacketReceiving(PacketEvent event) {
                    Player player = event.getPlayer();
                    if (!manager.isInWardrobe(player)) return;
                    try {
                        var digType = event.getPacket().getPlayerDigTypes().readSafely(0);
                        if (digType != com.comphenix.protocol.wrappers.EnumWrappers.PlayerDigType.START_DESTROY_BLOCK) {
                            return;
                        }
                    } catch (Throwable ignored) {
                        return;
                    }
                    event.setCancelled(true);
                    Bukkit.getScheduler().runTask(DCCosmetics.getInstance(), () -> manager.handleConfirmNavigation(player));
                }
            }
        );

        ProtocolLibrary.getProtocolManager().addPacketListener(
            new PacketAdapter(
                DCCosmetics.getInstance(),
                PacketType.Play.Server.SPAWN_ENTITY,
                PacketType.Play.Server.ENTITY_METADATA,
                PacketType.Play.Server.ENTITY_EQUIPMENT,
                PacketType.Play.Server.ENTITY_TELEPORT,
                PacketType.Play.Server.REL_ENTITY_MOVE,
                PacketType.Play.Server.REL_ENTITY_MOVE_LOOK,
                PacketType.Play.Server.ENTITY_LOOK,
                PacketType.Play.Server.ENTITY_HEAD_ROTATION,
                PacketType.Play.Server.ENTITY_VELOCITY,
                PacketType.Play.Server.ANIMATION
            ) {
                @Override
                public void onPacketSending(PacketEvent event) {
                    if (event.isPlayerTemporary()) return;
                    Player viewer = event.getPlayer();
                    if (viewer == null) return;
                    int entityId = event.getPacket().getIntegers().readSafely(0);
                    if (manager.isPrivateEntityHiddenFrom(entityId, viewer.getUniqueId())) {
                        event.setCancelled(true);
                        return;
                    }
                    if (event.getPacketType() == PacketType.Play.Server.SPAWN_ENTITY) {
                        try {
                            var entityType = event.getPacket().getEntityTypeModifier().readSafely(0);
                            if (entityType == org.bukkit.entity.EntityType.TEXT_DISPLAY) {
                                String angle = manager.getStudioWorldUiPreview(viewer);
                                if (angle == null && manager.isInWardrobe(viewer)) {
                                    WardrobeSession s = manager.getSession(viewer);
                                    if (s != null) {
                                        angle = s.getCurrentLevel() == WardrobeSession.MenuLevel.CATEGORIES
                                                ? "overview" : s.getSelectedCategory();
                                    }
                                }
                                if (angle != null) {
                                    Double sx = event.getPacket().getDoubles().readSafely(0);
                                    Double sy = event.getPacket().getDoubles().readSafely(1);
                                    Double sz = event.getPacket().getDoubles().readSafely(2);
                                    if (sx != null && sy != null && sz != null) {
                                        if (cachedDisplaySpawnPos.size() > 4096) {
                                            cachedDisplaySpawnPos.clear();
                                        }
                                        cachedDisplaySpawnPos.put(entityId, new double[]{sx, sy, sz});
                                    }
                                    long now = System.currentTimeMillis();
                                    Long prev = lastPitchSyncMs.get(viewer.getUniqueId());
                                    if (prev == null || (now - prev) >= 120L) {
                                        lastPitchSyncMs.put(viewer.getUniqueId(), now);
                                        final String targetAngle = angle;
                                        Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(),
                                                () -> manager.getRoom().applyWorldUiPitchToViewer(viewer, targetAngle), 1L);
                                    }
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            }
        );
    }

    public static void processConfirm(Player player, WardrobeSession session) {
        if (session == null || session.getManager() == null) return;
        WardrobePacketListener instance = new WardrobePacketListener(session.getManager());
        instance.handleConfirm(player, session);
    }

    private void handleConfirm(Player player, WardrobeSession session) {
        if (manager.getWardrobeVersion() == 2) {
            handleConfirmV2(player, session);
            return;
        }

        switch (session.getCurrentLevel()) {
            case CATEGORIES: {
                if (session.getCategoriesList().isEmpty()) return;
                String selectedCategory = session.getCategoriesList().get(session.getSelectedIndex());
                session.setSelectedCategory(selectedCategory);

                List<CosmeticTemplate> allForCategory = new ArrayList<>();
                for (CosmeticTemplate t : DCCosmetics.getInstance().getTemplateRegistry().getAllTemplates()) {
                    if (t.getEquipmentSlot().equalsIgnoreCase(selectedCategory) && manager.isCosmeticVisible(t)) {
                        allForCategory.add(t);
                    }
                }

                LinkedHashSet<String> rarityOrder = new LinkedHashSet<>();
                for (String r : new String[]{"uncommon", "rare", "epic", "legendary", "mastery"}) {
                    for (CosmeticTemplate t : allForCategory) {
                        if (t.getRarity() != null && t.getRarity().equalsIgnoreCase(r)) {
                            rarityOrder.add(cap(r));
                            break;
                        }
                    }
                }
                for (CosmeticTemplate t : allForCategory) {
                    if (t.getRarity() != null) rarityOrder.add(cap(t.getRarity()));
                }

                session.setCurrentRaritiesList(new ArrayList<>(rarityOrder));
                session.setCurrentLevel(WardrobeSession.MenuLevel.RARITIES);
                session.setSelectedIndex(0);
                session.setScrollWindowOffset(0);

                zoomCamera(player, session, selectedCategory);
                player.playSound(player, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.6f, 2.0f);
                break;
            }

            case RARITIES: {
                if (session.getCurrentRaritiesList().isEmpty()) return;
                String selectedRarity = session.getCurrentRaritiesList().get(session.getSelectedIndex());
                session.setSelectedRarity(selectedRarity);

                List<CosmeticTemplate> filtered = new ArrayList<>();
                for (CosmeticTemplate t : DCCosmetics.getInstance().getTemplateRegistry().getAllTemplates()) {
                    if (t.getEquipmentSlot().equalsIgnoreCase(session.getSelectedCategory())
                            && t.getRarity() != null && t.getRarity().equalsIgnoreCase(selectedRarity)
                            && manager.isCosmeticVisible(t)) {
                        filtered.add(t);
                    }
                }
                session.setCurrentCosmeticsList(filtered);
                session.setCurrentLevel(WardrobeSession.MenuLevel.COSMETICS);
                session.setSelectedIndex(0);
                session.setScrollWindowOffset(0);
                session.getHud().renderAll();

                player.playSound(player, Sound.BLOCK_BEACON_ACTIVATE, 0.5f, 1.8f);
                break;
            }

            case COSMETICS: {
                if (session.getCurrentCosmeticsList().isEmpty()) return;
                CosmeticTemplate selectedCosmetic = session.getCurrentCosmeticsList().get(session.getSelectedIndex());

                if (selectedCosmetic.getId().equals(session.getPreviewingCosmeticId())) {
                    session.setPreviewingCosmeticId(null);
                    if (session.getMannequin() != null) {
                        session.getMannequin().clearPreview();
                    }
                    player.playSound(player, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 0.7f);
                } else {
                    session.setPreviewingCosmeticId(selectedCosmetic.getId());
                    if (session.getMannequin() != null) {
                        try {
                            session.getMannequin().previewCosmetic(selectedCosmetic);
                        } catch (Exception e) {
                            DCCosmetics.getInstance().getLogger().warning(
                                "[Wardrobe] Preview failed for " + selectedCosmetic.getId() + ": " + e.getMessage());
                        }
                    }
                    player.playSound(player, Sound.ENTITY_ITEM_PICKUP, 1.0f, 2.0f);
                }

                session.getHud().renderAll();
                break;
            }

            case ACTION:
                break;
        }
    }

    private void handleConfirmV2(Player player, WardrobeSession session) {
        if (session.getCurrentLevel() == WardrobeSession.MenuLevel.CATEGORIES) {
            if (session.getCategoriesList().isEmpty()) return;
            int sel = session.getSelectedIndex();
            if (sel >= session.getCategoriesList().size()) sel = 0;
            String selectedCategory = session.getCategoriesList().get(sel);
            String cat = dc.dccosmetics.wardrobe.WardrobeRoom.normalizeAngleKey(selectedCategory);

            session.setSelectedCategory(cat);
            zoomCamera(player, session, cat);

            manager.getUltimateUIManager().openRarities(player, session);
            player.playSound(player, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.6f, 2.0f);

        } else if (session.getCurrentLevel() == WardrobeSession.MenuLevel.RARITIES) {
            if (session.getCurrentRaritiesList() == null || session.getCurrentRaritiesList().isEmpty()) return;
            int sel = session.getSelectedIndex();
            if (sel >= session.getCurrentRaritiesList().size()) sel = 0;
            String selectedRarity = session.getCurrentRaritiesList().get(sel);

            session.setSelectedRarity(selectedRarity);

            String activeCat = dc.dccosmetics.wardrobe.WardrobeRoom.normalizeAngleKey(session.getSelectedCategory());
            zoomCamera(player, session, activeCat);

            manager.getUltimateUIManager().openCosmetics(player, session);

            if ("teleport".equalsIgnoreCase(activeCat)) {
                // Only highlight first card cleanly; do not auto-play until the player left-clicks
                session.setPreviewingTeleportId(null);
                session.setPreviewingCosmeticId(null);
            } else {
                if (session.getMannequin() != null && session.getCurrentCosmeticsList() != null && !session.getCurrentCosmeticsList().isEmpty()) {
                    CosmeticTemplate first = session.getCurrentCosmeticsList().get(0);
                    session.setPreviewingCosmeticId(first.getId());
                    session.getMannequin().previewCosmetic(first);
                } else {
                    session.setPreviewingCosmeticId(null);
                }
            }

            player.playSound(player, Sound.BLOCK_BEACON_ACTIVATE, 0.5f, 1.8f);

        } else if (session.getCurrentLevel() == WardrobeSession.MenuLevel.COSMETICS) {
            String activeCat = dc.dccosmetics.wardrobe.WardrobeRoom.normalizeAngleKey(session.getSelectedCategory());

            if ("teleport".equalsIgnoreCase(activeCat)) {
                handleTeleportClickV2(player, session);
            } else {
                handleCosmeticClickV2(player, session, activeCat);
            }

            if (!session.isInCinematic() && !session.isInTpPreview()) {
                manager.getUltimateUIManager().renderCosmetics(player, session);
            }
        }
    }

    private void handleCosmeticClickV2(Player player, WardrobeSession session, String activeCat) {
        int sel = session.getSelectedIndex();
        if (session.getCurrentCosmeticsList() == null || sel >= session.getCurrentCosmeticsList().size()) return;
        CosmeticTemplate t = session.getCurrentCosmeticsList().get(sel);
        if (t == null) return;

        boolean alreadyPreviewing = t.getId().equalsIgnoreCase(session.getPreviewingCosmeticId());
        if (!alreadyPreviewing) {
            session.setPreviewingCosmeticId(t.getId());
            if (session.getMannequin() != null) {
                session.getMannequin().previewCosmetic(t);
            }
            player.playSound(player, Sound.ENTITY_ITEM_PICKUP, 0.8f, 1.8f);
            return;
        }

        boolean owned = player.hasPermission(t.getPermission()) || player.hasPermission("dccosmetics.all");
        if (!owned) {
            player.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.1f);
            dc.dcessentials.core.util.DCMessage.sendError(player,
                    "You do not own " + t.getItemName() + " &c(unlock required to equip).");
            return;
        }

        String slotKey = dc.dccosmetics.wardrobe.WardrobeRoom.normalizeSlotKey(activeCat);
        var profileMgr = DCCosmetics.getInstance().getProfileManager();
        var profile = profileMgr.getProfile(player);
        if (profile == null) return;

        String currentEquipped = profile.getEquippedCosmetic(slotKey);
        if (t.getId().equalsIgnoreCase(currentEquipped)) {
            profileMgr.unequipCosmetic(player, slotKey);
            profileMgr.saveProfile(player);
            player.playSound(player, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 0.75f);
            dc.dcessentials.core.util.DCMessage.sendWardrobe(player,
                    "Unequipped cosmetic: " + t.getItemName());
            session.setPreviewingCosmeticId(null);
        } else {
            var existing = profile.getActiveCosmetic(slotKey);
            if (existing != null) {
                existing.despawn();
                profile.removeActiveCosmetic(slotKey);
            }
            String hex = DCCosmetics.getInstance().getSafeColor(t, null);
            profile.setEquipped(slotKey, t.getId(), hex);
            profileMgr.saveProfile(player);
            if (session.getMannequin() != null) {
                session.getMannequin().previewCosmetic(t);
            }
            player.playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.8f);
            dc.dcessentials.core.util.DCMessage.sendWardrobe(player,
                    "Equipped cosmetic: " + t.getItemName());
        }
    }

    private void handleTeleportClickV2(Player player, WardrobeSession session) {
        int sel = session.getSelectedIndex();
        if (session.getCurrentTeleportList() == null || sel >= session.getCurrentTeleportList().size()) return;
        dc.dccosmetics.wardrobe.teleport.WardrobeTeleportEffect eff = session.getCurrentTeleportList().get(sel);

        dc.dccosmetics.tpeffects.TpEffectManager tpMgr = DCCosmetics.getInstance().getTpEffectManager();
        if (tpMgr == null || eff == null) return;

        dc.dccosmetics.tpeffects.model.TpEffectEntry entry = eff.getEntry() != null
                ? eff.getEntry()
                : tpMgr.getRegistry().getById(eff.getId());
        if (entry == null) return;

        boolean twoStep = tpMgr.getConfig().isWardrobeClickToPreviewThenEquip();
        boolean isAlreadyPreviewing = eff.getId().equalsIgnoreCase(session.getPreviewingTeleportId());

        if (!twoStep || !isAlreadyPreviewing) {
            // 1st Left-Click: Play preview animation and mark as staged for equip on next click
            session.setPreviewingTeleportId(eff.getId());
            tpMgr.previewInWardrobe(session, entry);
            player.playSound(player, Sound.ENTITY_ITEM_PICKUP, 0.85f, 1.75f);
            return;
        }

        // 2nd Left-Click on already-previewed item: strictly verify ownership before equipping
        boolean owned = dc.dccosmetics.tpeffects.TpEffectRegistry.hasPermission(player, entry);
        if (!owned) {
            player.playSound(player, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.1f);
            dc.dcessentials.core.util.DCMessage.sendError(player,
                    "You do not own " + entry.getRawDisplayName() + " &c(unlock required to equip).");
            return;
        }

        String currentEquipped = tpMgr.getSelectedEffectId(player);
        if (entry.getId().equalsIgnoreCase(currentEquipped)) {
            tpMgr.clearSelectedEffect(player);
            player.playSound(player, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 0.75f);
            dc.dcessentials.core.util.DCMessage.sendWardrobe(player,
                    "Unequipped teleport effect: " + entry.getRawDisplayName());
        } else {
            tpMgr.setSelectedEffect(player, entry);
            player.playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.8f);
            dc.dcessentials.core.util.DCMessage.sendWardrobe(player,
                    "Equipped teleport effect: " + entry.getRawDisplayName());
        }
        session.setPreviewingTeleportId(null);
    }

    private void zoomCamera(Player player, WardrobeSession session, String category) {
        try {
            org.bukkit.Location camLoc = manager.getRoom().getCamera(category);
            if (camLoc != null) {
                session.getCameraController().moveCamera(player, camLoc, session);
            }
        } catch (Exception e) {
            DCCosmetics.getInstance().getLogger().warning("[Wardrobe] Camera zoom failed: " + e.getMessage());
        }
    }

    private String cap(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }
}