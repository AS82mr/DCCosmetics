package dc.dccosmetics.wardrobe.ui;

import dc.dccosmetics.DCCosmetics;
import dc.dccosmetics.model.CosmeticTemplate;
import dc.dccosmetics.model.PlayerProfile;
import dc.dccosmetics.wardrobe.WardrobeManager;
import dc.dccosmetics.wardrobe.WardrobeRoom;
import dc.dccosmetics.wardrobe.WardrobeSession;
import dc.dccosmetics.wardrobe.teleport.WardrobeTeleportEffect;
import dc.dccosmetics.wardrobe.teleport.WardrobeTeleportRegistry;
import dev.xqedii.ultimateUI.api.UiElementWrite;
import dev.xqedii.ultimateUI.api.UltimateUIAPI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public class WardrobeUltimateUIManager {

    private final WardrobeManager manager;

    public WardrobeUltimateUIManager(WardrobeManager manager) {
        this.manager = manager;
    }

    public static boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("UltimateUI") && UltimateUIAPI.isAvailable();
    }

    public void restartWorldUisForPlayer(Player player) {
        if (!isAvailable() || player == null || !player.isOnline()) return;
        try {
            UltimateUIAPI.get().restartWorldUis(player);
        } catch (Throwable ignored) {}
    }

    private void ensureWorldUiActive(Player player, WardrobeSession session, String angle, Runnable renderTask) {
        if (!isAvailable() || player == null || !player.isOnline() || session == null) return;
        UltimateUIAPI api = UltimateUIAPI.get();
        String normAngle = WardrobeRoom.normalizeAngleKey(angle);
        String[] containers = WardrobeRoom.getContainersForAngle(normAngle);

        boolean missingAny = false;
        List<String> loaded = api.getWorldUis();
        for (String cont : containers) {
            String uiId = WardrobeRoom.getModularWorldUiId(normAngle, cont);
            if (loaded == null || !loaded.contains(uiId)) {
                missingAny = true;
                break;
            }
        }
        boolean reloaded = missingAny && manager.ensureWorldUisRegistered();

        boolean switched = !normAngle.equalsIgnoreCase(session.getActiveWorldUiId()) || reloaded;
        if (switched) {
            session.setActiveWorldUiId(normAngle);
            manager.setActiveWorldUiPermission(player, normAngle, true);
        }

        renderTask.run();
        manager.getRoom().applyWorldUiPitchToViewer(player, normAngle);

        boolean allSpawned = areAllContainersSpawned(api, player, normAngle);
        if (switched || !allSpawned) {
            int[] delays = {2, 6, 12, 20, 35};
            for (int i = 0; i < delays.length; i++) {
                final boolean isFinal = (i == delays.length - 1);
                Bukkit.getScheduler().runTaskLater(DCCosmetics.getInstance(), () -> {
                    if (!player.isOnline()
                            || !manager.isInWardrobe(player)
                            || !normAngle.equalsIgnoreCase(session.getActiveWorldUiId())) {
                        return;
                    }
                    if (areAnyContainersSpawned(api, player, normAngle)) {
                        renderTask.run();
                        manager.getRoom().applyWorldUiPitchToViewer(player, normAngle);
                    } else if (isFinal) {
                        DCCosmetics.getInstance().getLogger().warning(
                                "[Wardrobe][UltimateUI] Modular WorldUIs for angle '" + normAngle + "' did not spawn for "
                                        + player.getName() + " (loaded=" + api.getWorldUis() + ", world=" + player.getWorld().getName() + ")");
                    }
                }, delays[i]);
            }
        }
    }

    private boolean areAllContainersSpawned(UltimateUIAPI api, Player player, String angle) {
        for (String cont : WardrobeRoom.getContainersForAngle(angle)) {
            if (!api.hasWorldUi(player, WardrobeRoom.getModularWorldUiId(angle, cont))) {
                return false;
            }
        }
        return true;
    }

    private boolean areAnyContainersSpawned(UltimateUIAPI api, Player player, String angle) {
        for (String cont : WardrobeRoom.getContainersForAngle(angle)) {
            if (api.hasWorldUi(player, WardrobeRoom.getModularWorldUiId(angle, cont))) {
                return true;
            }
        }
        return false;
    }

    // =========================================================================
    // 1. OVERVIEW MENU (wb_overview_top + wb_overview_hint)
    // =========================================================================

    public void openOverview(Player player, WardrobeSession session) {
        if (!isAvailable()) {
            player.sendMessage(ChatColor.RED + "UltimateUI is not available on this server!");
            return;
        }
        session.setCurrentLevel(WardrobeSession.MenuLevel.CATEGORIES);
        ensureWorldUiActive(player, session, "overview", () -> renderOverview(player, session));
    }

    public void renderOverview(Player player, WardrobeSession session) {
        if (!isAvailable()) return;
        UltimateUIAPI api = UltimateUIAPI.get();
        String topUiId = WardrobeRoom.getModularWorldUiId("overview", "top");
        String hintUiId = WardrobeRoom.getModularWorldUiId("overview", "hint");

        int sel = session.getSelectedIndex();
        List<String> cats = session.getCategoriesList();
        List<UiElementWrite> writes = new ArrayList<>();

        for (int i = 0; i < 5; i++) {
            boolean present = cats != null && i < cats.size();
            boolean isSel = present && (i == sel);

            api.setWorldUiVisible(player, topUiId, "btn_ov_cat_" + i, present);
            api.setWorldUiVisible(player, topUiId, "ov_cat_band_" + i, present);
            api.setWorldUiVisible(player, topUiId, "text_ov_cat_" + i, present);

            if (present) {
                String rawCat = cats.get(i);
                String catLabel = "waist".equalsIgnoreCase(rawCat) ? "LEGGINGS" : rawCat.toUpperCase();
                String prefix = isSel ? "&#84E2CD▶ &f" : "&7";
                writes.add(UiElementWrite.color("btn_ov_cat_" + i, isSel ? "162238" : "0a0e17"));
                writes.add(UiElementWrite.color("ov_cat_band_" + i, isSel ? "62c4ff" : "2d3748"));
                writes.add(UiElementWrite.text("text_ov_cat_" + i, prefix + catLabel));
            }
        }

        if (!writes.isEmpty()) {
            api.applyWorldUiWrites(player, topUiId, writes);
        }

        api.setWorldUiText(player, hintUiId, "cos_hint_text",
                "&e⟨ Scroll ⟩ &7Switch Category   &8|   &a⟨ Left-Click ⟩ &7Open   &8|   &c⟨ Shift ⟩ &7Exit");
    }

    // =========================================================================
    // 2. RARITIES MENU (wb_<angle>_list + wb_<angle>_det + wb_<angle>_hint)
    // =========================================================================

    public void openRarities(Player player, WardrobeSession session) {
        if (!isAvailable()) return;

        session.setCurrentLevel(WardrobeSession.MenuLevel.RARITIES);
        session.setPreviewingCosmeticId(null);
        session.setPreviewingTeleportId(null);

        String activeAngle = WardrobeRoom.normalizeAngleKey(session.getSelectedCategory());
        String slotKey = WardrobeRoom.normalizeSlotKey(activeAngle);
        LinkedHashSet<String> rarities = new LinkedHashSet<>();

        if ("teleport".equalsIgnoreCase(activeAngle)) {
            for (String r : WardrobeTeleportRegistry.getOrderedVisibleRarities()) {
                rarities.add(cap(r));
            }
        } else {
            List<CosmeticTemplate> allForCat = new ArrayList<>();
            for (CosmeticTemplate t : DCCosmetics.getInstance().getTemplateRegistry().getAllTemplates()) {
                if (t.getEquipmentSlot().equalsIgnoreCase(slotKey) && manager.isCosmeticVisible(t)) {
                    allForCat.add(t);
                }
            }
            for (String r : new String[]{"uncommon", "rare", "epic", "legendary", "mastery"}) {
                for (CosmeticTemplate t : allForCat) {
                    if (t.getRarity() != null && t.getRarity().equalsIgnoreCase(r)) {
                        rarities.add(cap(r));
                        break;
                    }
                }
            }
            for (CosmeticTemplate t : allForCat) {
                if (t.getRarity() != null) {
                    rarities.add(cap(t.getRarity()));
                }
            }
        }

        List<String> rarityList = new ArrayList<>(rarities);
        session.setCurrentRaritiesList(rarityList);
        session.setSelectedIndex(0);
        session.setScrollWindowOffset(0);

        ensureWorldUiActive(player, session, activeAngle, () -> renderRarities(player, session));
    }

    public void renderRarities(Player player, WardrobeSession session) {
        if (!isAvailable()) return;
        String activeAngle = WardrobeRoom.normalizeAngleKey(session.getSelectedCategory());
        ensureWorldUiActive(player, session, activeAngle, () -> writeRarities(player, session, activeAngle));
    }

    private void writeRarities(Player player, WardrobeSession session, String activeAngle) {
        UltimateUIAPI api = UltimateUIAPI.get();
        String listUiId = WardrobeRoom.getModularWorldUiId(activeAngle, "list");
        String detUiId = WardrobeRoom.getModularWorldUiId(activeAngle, "det");
        String hintUiId = WardrobeRoom.getModularWorldUiId(activeAngle, "hint");
        String activeCatLabel = activeAngle.toUpperCase();

        List<String> rarities = session.getCurrentRaritiesList();
        if (rarities == null) rarities = new ArrayList<>();

        int total = rarities.size();
        int sel = session.getSelectedIndex();
        if (sel >= total && total > 0) sel = total - 1;
        if (sel < 0) sel = 0;
        session.setSelectedIndex(sel);

        List<UiElementWrite> listWrites = new ArrayList<>();
        listWrites.add(UiElementWrite.text("text_cos_cat_title", "&#84E2CD&l" + activeCatLabel + " RARITIES"));
        listWrites.add(UiElementWrite.text("text_cos_count", "&7" + total + " Collections Available"));

        for (int i = 0; i < 6; i++) {
            if (i < total) {
                String r = rarities.get(i);
                boolean isSel = (i == sel);
                int count = countItemsInRarity(activeAngle, r);

                setCardVisibility(api, player, listUiId, i, true);

                String prefix = isSel ? "&#84E2CD▶ &f" : "&7";
                listWrites.add(UiElementWrite.text("card_title_" + i, prefix + r.toUpperCase()));
                listWrites.add(UiElementWrite.text("card_sub_" + i, rarityBadge(r) + " &7• " + count + " Styles"));
                listWrites.add(UiElementWrite.text("card_status_" + i, isSel ? "&a[ BROWSE ]" : "&8[ SELECT ]"));
                listWrites.add(UiElementWrite.color("card_face_" + i, isSel ? getOreColorHex(r) : "1f2632"));
                listWrites.add(UiElementWrite.color("card_border_" + i, isSel ? "62c4ff" : "1e1e1f"));
                listWrites.add(UiElementWrite.color("card_band_" + i, isSel ? "62c4ff" : "2d3748"));
                api.setWorldUiVisible(player, listUiId, "card_indicator_" + i, isSel);
            } else {
                setCardVisibility(api, player, listUiId, i, false);
            }
        }
        updateScrollbar(listWrites, sel, total);
        api.applyWorldUiWrites(player, listUiId, listWrites);

        List<UiElementWrite> detWrites = new ArrayList<>();
        api.setWorldUiVisible(player, detUiId, "text_det_status", true);
        if (sel < total && total > 0) {
            String selectedRarity = rarities.get(sel);
            int count = countItemsInRarity(activeAngle, selectedRarity);

            detWrites.add(UiElementWrite.text("text_det_header", "&#84E2CD&l✦ COLLECTION TIER ✦"));
            detWrites.add(UiElementWrite.text("text_det_title", rarityBadge(selectedRarity) + " &fGRADE"));
            detWrites.add(UiElementWrite.text("text_det_sub", "&7" + activeCatLabel + " ARCHIVE"));
            detWrites.add(UiElementWrite.text("text_det_desc", "&7Browse " + selectedRarity + " designs.\n&8Anchored around the preview mannequin."));
            detWrites.add(UiElementWrite.text("text_det_status", "&e✦ " + count + " Available Styles"));
            detWrites.add(UiElementWrite.text("text_det_action", "&f[ LEFT-CLICK ]"));
            detWrites.add(UiElementWrite.color("btn_det_action_face", "2b4c38"));
        } else {
            detWrites.add(UiElementWrite.text("text_det_header", "&#84E2CD&l✦ EMPTY TIER ✦"));
            detWrites.add(UiElementWrite.text("text_det_title", "&7No Collections"));
            detWrites.add(UiElementWrite.text("text_det_sub", "&7" + activeCatLabel + " ARCHIVE"));
            detWrites.add(UiElementWrite.text("text_det_desc", "&8No cosmetics registered in this slot yet."));
            detWrites.add(UiElementWrite.text("text_det_status", "&80 Items"));
            detWrites.add(UiElementWrite.text("text_det_action", "&8[ BACK ]"));
            detWrites.add(UiElementWrite.color("btn_det_action_face", "1f2632"));
        }
        api.applyWorldUiWrites(player, detUiId, detWrites);

        api.setWorldUiText(player, hintUiId, "cos_hint_text",
                "&e⟨ Scroll ⟩ &7Select Tier   &8|   &a⟨ Left-Click ⟩ &7Browse   &8|   &b⟨ Right-Click ⟩ &7Back   &8|   &c⟨ Shift ⟩ &7Exit");
    }

    // =========================================================================
    // 3. COSMETICS MENU & SCROLLING VIEWPORT
    // =========================================================================

    public void openCosmetics(Player player, WardrobeSession session) {
        openCosmetics(player, session, false);
    }

    public void openCosmetics(Player player, WardrobeSession session, boolean preserveSelection) {
        if (!isAvailable()) return;

        session.setCurrentLevel(WardrobeSession.MenuLevel.COSMETICS);

        String activeAngle = WardrobeRoom.normalizeAngleKey(session.getSelectedCategory());
        String slotKey = WardrobeRoom.normalizeSlotKey(activeAngle);
        String activeRarity = session.getSelectedRarity();

        if ("teleport".equalsIgnoreCase(activeAngle)) {
            session.setCurrentTeleportList(WardrobeTeleportRegistry.getByRarity(activeRarity));
        } else {
            List<CosmeticTemplate> templates = new ArrayList<>();
            for (CosmeticTemplate t : DCCosmetics.getInstance().getTemplateRegistry().getAllTemplates()) {
                if (t.getEquipmentSlot().equalsIgnoreCase(slotKey)
                        && t.getRarity() != null && t.getRarity().equalsIgnoreCase(activeRarity)
                        && manager.isCosmeticVisible(t)) {
                    templates.add(t);
                }
            }
            session.setCurrentCosmeticsList(templates);
        }

        if (!preserveSelection) {
            session.setSelectedIndex(0);
            session.setScrollWindowOffset(0);
        }

        ensureWorldUiActive(player, session, activeAngle, () -> renderCosmetics(player, session));
    }

    public void renderCosmetics(Player player, WardrobeSession session) {
        if (!isAvailable()) return;
        String activeAngle = WardrobeRoom.normalizeAngleKey(session.getSelectedCategory());
        ensureWorldUiActive(player, session, activeAngle, () -> {
            UltimateUIAPI api = UltimateUIAPI.get();
            if ("teleport".equalsIgnoreCase(activeAngle)) {
                renderTeleportList(player, session, api, activeAngle);
            } else {
                renderCosmeticsList(player, session, api, activeAngle);
            }
        });
    }

    private void renderCosmeticsList(Player player, WardrobeSession session, UltimateUIAPI api, String activeAngle) {
        String listUiId = WardrobeRoom.getModularWorldUiId(activeAngle, "list");
        String detUiId = WardrobeRoom.getModularWorldUiId(activeAngle, "det");
        String hintUiId = WardrobeRoom.getModularWorldUiId(activeAngle, "hint");
        String slotKey = WardrobeRoom.normalizeSlotKey(activeAngle);
        String activeRarity = session.getSelectedRarity();
        List<CosmeticTemplate> list = session.getCurrentCosmeticsList();
        if (list == null) list = new ArrayList<>();

        int total = list.size();
        int sel = session.getSelectedIndex();
        if (sel >= total && total > 0) sel = total - 1;
        if (sel < 0) sel = 0;
        session.setSelectedIndex(sel);

        int offset = session.getScrollWindowOffset();
        if (sel < offset) {
            offset = sel;
        } else if (sel >= offset + 6) {
            offset = sel - 5;
        }
        if (offset < 0) offset = 0;
        session.setScrollWindowOffset(offset);

        PlayerProfile profile = DCCosmetics.getInstance().getProfileManager().getProfile(player);
        String equippedId = profile != null ? profile.getEquippedCosmetic(slotKey) : null;
        String previewingId = session.getPreviewingCosmeticId();

        List<UiElementWrite> listWrites = new ArrayList<>();
        listWrites.add(UiElementWrite.text("text_cos_cat_title", "&#84E2CD&l" + activeAngle.toUpperCase() + " &8• " + rarityBadge(activeRarity)));
        listWrites.add(UiElementWrite.text("text_cos_count", "&7" + total + " Styles"));

        for (int i = 0; i < 6; i++) {
            int itemIndex = offset + i;
            if (itemIndex < total) {
                CosmeticTemplate t = list.get(itemIndex);
                boolean isSel = (itemIndex == sel);
                boolean hasPerm = player.hasPermission(t.getPermission()) || player.hasPermission("dccosmetics.all");
                boolean isEquipped = t.getId().equalsIgnoreCase(equippedId);
                boolean isPreviewing = t.getId().equalsIgnoreCase(previewingId);

                setCardVisibility(api, player, listUiId, i, true);

                String titlePrefix = isSel ? "&#84E2CD▶ &f" : "&7";
                listWrites.add(UiElementWrite.text("card_title_" + i, titlePrefix + t.getItemName()));
                listWrites.add(UiElementWrite.text("card_sub_" + i, rarityBadge(t.getRarity())));

                String status;
                if (isEquipped) {
                    status = "&a✔ EQUIPPED";
                } else if (isPreviewing) {
                    status = hasPerm ? "&e▶ EQUIP" : "&e▶ ACTIVE";
                } else {
                    status = hasPerm ? "&2✔ OWNED" : "&6✦ STORE";
                }
                listWrites.add(UiElementWrite.text("card_status_" + i, status));

                listWrites.add(UiElementWrite.color("card_face_" + i, isSel ? "2b3340" : "1f2632"));
                listWrites.add(UiElementWrite.color("card_border_" + i, isEquipped ? "3c8527" : (isSel ? "62c4ff" : "1e1e1f")));
                listWrites.add(UiElementWrite.color("card_band_" + i, isEquipped ? "3c8527" : (isSel ? "62c4ff" : "2d3748")));
                api.setWorldUiVisible(player, listUiId, "card_indicator_" + i, isSel);
            } else {
                setCardVisibility(api, player, listUiId, i, false);
            }
        }
        updateScrollbar(listWrites, sel, total);
        api.applyWorldUiWrites(player, listUiId, listWrites);

        List<UiElementWrite> detWrites = new ArrayList<>();
        api.setWorldUiVisible(player, detUiId, "text_det_status", true);
        if (sel < total && total > 0) {
            CosmeticTemplate selected = list.get(sel);
            boolean hasPerm = player.hasPermission(selected.getPermission()) || player.hasPermission("dccosmetics.all");
            boolean isEquipped = selected.getId().equalsIgnoreCase(equippedId);
            boolean isPreviewing = selected.getId().equalsIgnoreCase(previewingId);
            boolean isSculpted = "modelengine".equalsIgnoreCase(selected.getEngine());

            detWrites.add(UiElementWrite.text("text_det_header", "&#84E2CD&l✦ PREVIEW ✦"));
            detWrites.add(UiElementWrite.text("text_det_title", "&b" + selected.getItemName()));
            detWrites.add(UiElementWrite.text("text_det_sub", rarityBadge(selected.getRarity()) + " &7• " + activeAngle.toUpperCase()));
            detWrites.add(UiElementWrite.text("text_det_desc", isSculpted
                    ? "&73D sculpted wearable.\n&8Fitted to your movement."
                    : "&7Holographic wearable.\n&8Dynamic stance tracking."));

            if (isEquipped) {
                detWrites.add(UiElementWrite.text("text_det_status", "&a✔ EQUIPPED"));
                detWrites.add(UiElementWrite.text("text_det_action", isPreviewing ? "&e[ UNEQUIP ]" : "&a[ EQUIPPED ]"));
                detWrites.add(UiElementWrite.color("btn_det_action_face", isPreviewing ? "b45309" : "3c8527"));
            } else if (hasPerm) {
                detWrites.add(UiElementWrite.text("text_det_status", "&a✔ OWNED"));
                detWrites.add(UiElementWrite.text("text_det_action", isPreviewing ? "&a[ CLICK EQUIP ]" : "&b[ PREVIEW ]"));
                detWrites.add(UiElementWrite.color("btn_det_action_face", isPreviewing ? "3c8527" : "2563eb"));
            } else {
                detWrites.add(UiElementWrite.text("text_det_status", "&6✦ LOCKED"));
                detWrites.add(UiElementWrite.text("text_det_action", isPreviewing ? "&e[ PREVIEWING ]" : "&6[ PREVIEW ]"));
                detWrites.add(UiElementWrite.color("btn_det_action_face", "48494a"));
            }
        }
        api.applyWorldUiWrites(player, detUiId, detWrites);

        api.setWorldUiText(player, hintUiId, "cos_hint_text",
                "&e⟨ Scroll ⟩ &7Browse   &8|   &a⟨ Left-Click ⟩ &7Preview → Equip   &8|   &b⟨ Right-Click ⟩ &7Back   &8|   &c⟨ Shift ⟩ &7Exit");
    }

    private void renderTeleportList(Player player, WardrobeSession session, UltimateUIAPI api, String activeAngle) {
        String listUiId = WardrobeRoom.getModularWorldUiId(activeAngle, "list");
        String detUiId = WardrobeRoom.getModularWorldUiId(activeAngle, "det");
        String hintUiId = WardrobeRoom.getModularWorldUiId(activeAngle, "hint");

        String activeRarity = session.getSelectedRarity();
        List<WardrobeTeleportEffect> list = session.getCurrentTeleportList();
        if (list == null) list = new ArrayList<>();

        int total = list.size();
        int sel = session.getSelectedIndex();
        if (sel >= total && total > 0) sel = total - 1;
        if (sel < 0) sel = 0;
        session.setSelectedIndex(sel);

        int offset = session.getScrollWindowOffset();
        if (sel < offset) {
            offset = sel;
        } else if (sel >= offset + 6) {
            offset = sel - 5;
        }
        if (offset < 0) offset = 0;
        session.setScrollWindowOffset(offset);

        dc.dccosmetics.tpeffects.TpEffectManager tpMgr = DCCosmetics.getInstance().getTpEffectManager();
        String equippedId = tpMgr != null ? tpMgr.getSelectedEffectId(player) : null;
        String previewingId = session.getPreviewingTeleportId();

        List<UiElementWrite> listWrites = new ArrayList<>();
        listWrites.add(UiElementWrite.text("text_cos_cat_title", "&#d97706&lTELEPORT &8• " + rarityBadge(activeRarity)));
        listWrites.add(UiElementWrite.text("text_cos_count", "&7" + total + " Effects"));

        for (int i = 0; i < 6; i++) {
            int itemIndex = offset + i;
            if (itemIndex < total) {
                WardrobeTeleportEffect eff = list.get(itemIndex);
                boolean isSel = (itemIndex == sel);
                boolean hasPerm = eff.getEntry() != null
                        ? dc.dccosmetics.tpeffects.TpEffectRegistry.hasPermission(player, eff.getEntry())
                        : (player.hasPermission(eff.getPermission()) || player.hasPermission("dc.tpeffect.*"));
                boolean isEquipped = eff.getId().equalsIgnoreCase(equippedId);
                boolean isPreviewing = eff.getId().equalsIgnoreCase(previewingId);

                setCardVisibility(api, player, listUiId, i, true);

                String titlePrefix = isSel ? "&#d97706▶ &f" : "&7";
                listWrites.add(UiElementWrite.text("card_title_" + i, titlePrefix + eff.getDisplayName()));
                listWrites.add(UiElementWrite.text("card_sub_" + i, rarityBadge(eff.getRarity())));

                String status;
                if (isEquipped) {
                    status = "&a✔ EQUIPPED";
                } else if (isPreviewing) {
                    status = hasPerm ? "&e▶ EQUIP" : "&e▶ ACTIVE";
                } else {
                    status = hasPerm ? "&2✔ OWNED" : "&6✦ STORE";
                }
                listWrites.add(UiElementWrite.text("card_status_" + i, status));

                listWrites.add(UiElementWrite.color("card_face_" + i, isSel ? "2b3340" : "1f2632"));
                listWrites.add(UiElementWrite.color("card_border_" + i, isEquipped ? "3c8527" : (isSel ? "62c4ff" : "1e1e1f")));
                listWrites.add(UiElementWrite.color("card_band_" + i, isEquipped ? "3c8527" : (isSel ? "62c4ff" : "2d3748")));
                api.setWorldUiVisible(player, listUiId, "card_indicator_" + i, isSel);
            } else {
                setCardVisibility(api, player, listUiId, i, false);
            }
        }
        updateScrollbar(listWrites, sel, total);
        api.applyWorldUiWrites(player, listUiId, listWrites);

        List<UiElementWrite> detWrites = new ArrayList<>();
        api.setWorldUiVisible(player, detUiId, "text_det_status", true);
        if (sel < total && total > 0) {
            WardrobeTeleportEffect selected = list.get(sel);
            boolean hasPerm = selected.getEntry() != null
                    ? dc.dccosmetics.tpeffects.TpEffectRegistry.hasPermission(player, selected.getEntry())
                    : (player.hasPermission(selected.getPermission()) || player.hasPermission("dc.tpeffect.*"));
            boolean isCine = selected.isCinematic();
            boolean isEquipped = selected.getId().equalsIgnoreCase(equippedId);
            boolean isPreviewing = selected.getId().equalsIgnoreCase(previewingId);

            detWrites.add(UiElementWrite.text("text_det_header", isCine ? "&#f59e0b&l✦ 3D CINEMATIC ✦" : "&#d97706&l✦ WARP PREVIEW ✦"));
            detWrites.add(UiElementWrite.text("text_det_title", "&d" + selected.getDisplayName()));
            detWrites.add(UiElementWrite.text("text_det_sub", rarityBadge(selected.getRarity()) + (isCine ? " &7• 3D VOXEL" : " &7• WARP")));
            detWrites.add(UiElementWrite.text("text_det_desc", isCine
                    ? ("mastery".equalsIgnoreCase(selected.getRarity())
                    ? "&7Chrono voxel helix.\n&83D shockwave camera plunge."
                    : "&73D camera orbit.\n&8Ascending obsidian shards.")
                    : "&7Animated warp effect.\n&8Plays on teleport."));

            if (isEquipped) {
                detWrites.add(UiElementWrite.text("text_det_status", "&a✔ EQUIPPED"));
                detWrites.add(UiElementWrite.text("text_det_action", isPreviewing ? "&e[ UNEQUIP ]" : "&a[ EQUIPPED ]"));
                detWrites.add(UiElementWrite.color("btn_det_action_face", isPreviewing ? "b45309" : "3c8527"));
            } else if (hasPerm) {
                detWrites.add(UiElementWrite.text("text_det_status", "&a✔ OWNED"));
                detWrites.add(UiElementWrite.text("text_det_action", isPreviewing ? "&a[ CLICK EQUIP ]" : "&b[ PREVIEW ]"));
                detWrites.add(UiElementWrite.color("btn_det_action_face", isPreviewing ? "3c8527" : "2563eb"));
            } else {
                detWrites.add(UiElementWrite.text("text_det_status", "&6✦ LOCKED"));
                detWrites.add(UiElementWrite.text("text_det_action", isPreviewing ? "&e[ PREVIEWING ]" : "&6[ PREVIEW ]"));
                detWrites.add(UiElementWrite.color("btn_det_action_face", "48494a"));
            }
        }
        api.applyWorldUiWrites(player, detUiId, detWrites);

        api.setWorldUiText(player, hintUiId, "cos_hint_text",
                "&e⟨ Scroll ⟩ &7Highlight   &8|   &a⟨ Left-Click ⟩ &7Preview → Equip   &8|   &b⟨ Right-Click ⟩ &7Back   &8|   &c⟨ Shift ⟩ &7Exit");
    }

    public void closeStudio(Player player) {
        if (player == null) return;
        WardrobeSession session = manager.getSession(player);
        if (session != null) {
            session.setActiveWorldUiId(null);
        }
        if (!isAvailable()) return;
        try {
            UltimateUIAPI.get().closeGui(player);
        } catch (Throwable ignored) {}
    }

    // =========================================================================
    // 4. UTILITIES & SCROLLBAR CALCULATIONS
    // =========================================================================

    private void setCardVisibility(UltimateUIAPI api, Player player, String listUiId, int index, boolean visible) {
        api.setWorldUiVisible(player, listUiId, "card_border_" + index, visible);
        api.setWorldUiVisible(player, listUiId, "card_face_" + index, visible);
        api.setWorldUiVisible(player, listUiId, "card_band_" + index, visible);
        api.setWorldUiVisible(player, listUiId, "card_title_" + index, visible);
        api.setWorldUiVisible(player, listUiId, "card_sub_" + index, visible);
        api.setWorldUiVisible(player, listUiId, "card_status_" + index, visible);
        if (!visible) {
            api.setWorldUiVisible(player, listUiId, "card_indicator_" + index, false);
        }
    }

    private void updateScrollbar(List<UiElementWrite> writes, int sel, int total) {
        if (total <= 0) {
            writes.add(UiElementWrite.text("text_cos_scroll_ind", "&8[&b00 &8/ &700&8]"));
            writes.add(UiElementWrite.position("scroll_thumb", 340.0, 82.0));
            return;
        }

        String indexStr = String.format("%02d", sel + 1);
        String totalStr = String.format("%02d", total);
        writes.add(UiElementWrite.text("text_cos_scroll_ind", "&8[&#62c4ff" + indexStr + " &8/ &7" + totalStr + "&8]"));

        double trackY = 82.0;
        double trackHeight = 614.0;
        double thumbHeight = Math.max(40.0, (6.0 / (double) Math.max(6, total)) * trackHeight);

        double progress = total > 1 ? (double) sel / (double) (total - 1) : 0.0;
        double thumbY = trackY + (progress * (trackHeight - thumbHeight));

        writes.add(UiElementWrite.position("scroll_thumb", 340.0, thumbY));
    }

    private String getOreColorHex(String rarity) {
        if (rarity == null) return "2b3340";
        switch (rarity.toLowerCase()) {
            case "uncommon":  return "1e4a2b";
            case "rare":      return "1b3a5c";
            case "epic":      return "3d225a";
            case "legendary": return "5a3d1b";
            case "mastery":   return "5c1922";
            default:          return "2b3340";
        }
    }

    private int countItemsInRarity(String category, String rarity) {
        String angle = WardrobeRoom.normalizeAngleKey(category);
        if ("teleport".equalsIgnoreCase(angle)) {
            return WardrobeTeleportRegistry.getByRarity(rarity).size();
        }
        String slotKey = WardrobeRoom.normalizeSlotKey(angle);
        int c = 0;
        for (CosmeticTemplate t : DCCosmetics.getInstance().getTemplateRegistry().getAllTemplates()) {
            if (t.getEquipmentSlot().equalsIgnoreCase(slotKey)
                    && t.getRarity() != null && t.getRarity().equalsIgnoreCase(rarity)
                    && manager.isCosmeticVisible(t)) {
                c++;
            }
        }
        return c;
    }

    private String rarityBadge(String rarity) {
        if (rarity == null) return "&7COMMON";
        switch (rarity.toLowerCase()) {
            case "uncommon":  return "&aUNCOMMON";
            case "rare":      return "&9RARE";
            case "epic":      return "&5EPIC";
            case "legendary": return "&6LEGENDARY";
            case "mastery":   return "&cMASTERY";
            default:          return "&f" + rarity.toUpperCase();
        }
    }

    private String cap(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }
}
