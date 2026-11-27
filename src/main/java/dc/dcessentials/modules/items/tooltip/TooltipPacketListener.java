package dc.dcessentials.modules.items.tooltip;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketContainer;
import com.comphenix.protocol.events.PacketEvent;
import com.comphenix.protocol.reflect.StructureModifier;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import dc.dccosmetics.DCCosmetics;
import dc.dcessentials.core.util.ColorUtil;
import dc.dcessentials.core.util.DCMessage;
import dc.dcessentials.modules.items.model.DCEItem;
import dc.dcessentials.modules.items.model.ItemCategory;
import dc.dcessentials.modules.items.model.ItemRegistry;
import dc.dcessentials.modules.items.rarity.RarityConfigManager;
import dc.dcessentials.modules.items.scroll.ScrollRegistry;
import dc.dcessentials.modules.teleportation.KeystoneDetector;
import dc.dcessentials.modules.teleportation.KeystoneLoreTokens;
import dc.dcessentials.modules.teleportation.KeystoneProfile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class TooltipPacketListener {

    private final DCCosmetics plugin;
    private final ItemRegistry itemRegistry;
    private final ScrollRegistry scrollRegistry;
    private final TooltipModeService modeService;
    private PacketAdapter packetAdapter;
    private PacketAdapter chatAdapter;

    public TooltipPacketListener(
            DCCosmetics plugin,
            ItemRegistry itemRegistry,
            ScrollRegistry scrollRegistry,
            TooltipModeService modeService
    ) {
        this.plugin = plugin;
        this.itemRegistry = itemRegistry;
        this.scrollRegistry = scrollRegistry;
        this.modeService = modeService;
    }

    public boolean register() {
        try {
            ProtocolManager pm = ProtocolLibrary.getProtocolManager();
            if (pm == null) return false;

            List<PacketType> types = new ArrayList<>();
            types.add(PacketType.Play.Server.SET_SLOT);
            types.add(PacketType.Play.Server.WINDOW_ITEMS);
            try {
                Field f = PacketType.Play.Server.class.getField("SET_CURSOR_ITEM");
                Object val = f.get(null);
                if (val instanceof PacketType pt && pt.isSupported()) {
                    types.add(pt);
                }
            } catch (Throwable ignored) {}

            this.packetAdapter = new PacketAdapter(plugin, ListenerPriority.HIGH, types) {
                @Override
                public void onPacketSending(PacketEvent event) {
                    if (event.isCancelled()) return;
                    Player viewer = event.getPlayer();
                    if (viewer == null) return;

                    GameMode gm = viewer.getGameMode();
                    if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) {
                        return; // Creative safety: never rewrite item packets for creative clients
                    }

                    // Do not rewrite outgoing slot/window packets while player holds an item on cursor
                    // to prevent Paper 1.21 HashedStack client-server cursor desync (ghost items).
                    if (!viewer.getItemOnCursor().getType().isAir()) {
                        return;
                    }

                    PacketType type = event.getPacketType();
                    PacketContainer packet = event.getPacket();

                    if (type == PacketType.Play.Server.SET_SLOT) {
                        handleSetSlot(viewer, packet);
                    } else if (type == PacketType.Play.Server.WINDOW_ITEMS) {
                        handleWindowItems(viewer, packet);
                    } else {
                        handleCursorItem(viewer, packet);
                    }
                }
            };

            pm.addPacketListener(this.packetAdapter);
            registerChatSanitizer(pm);
            plugin.getLogger().info("[DCEssentials] Registered ProtocolLib TooltipPacketListener (" + types.size() + " packet types).");
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("[DCEssentials] TooltipPacketListener unavailable (falling back to /dce inspect): " + t.getMessage());
            return false;
        }
    }

    private void registerChatSanitizer(ProtocolManager pm) {
        try {
            if (!PacketType.Play.Server.SYSTEM_CHAT.isSupported()) return;
            this.chatAdapter = new PacketAdapter(plugin, ListenerPriority.HIGH, PacketType.Play.Server.SYSTEM_CHAT) {
                @Override
                public void onPacketSending(PacketEvent event) {
                    if (event.isCancelled()) return;
                    PacketContainer packet = event.getPacket();
                    try {
                        StructureModifier<WrappedChatComponent> chats = packet.getChatComponents();
                        if (chats != null && chats.size() > 0) {
                            WrappedChatComponent wcc = chats.readSafely(0);
                            if (wcc != null) {
                                Component comp = GsonComponentSerializer.gson().deserialize(wcc.getJson());
                                String plain = PlainTextComponentSerializer.plainText().serialize(comp);
                                Component cleaned = sanitizeGriefPrevChat(plain);
                                if (cleaned != null) {
                                    chats.write(0, WrappedChatComponent.fromJson(GsonComponentSerializer.gson().serialize(cleaned)));
                                    return;
                                }
                            }
                        }
                        StructureModifier<Object> mods = packet.getModifier();
                        for (int i = 0; i < mods.size(); i++) {
                            Object val = mods.readSafely(i);
                            if (val instanceof Component advComp) {
                                String plain = PlainTextComponentSerializer.plainText().serialize(advComp);
                                Component cleaned = sanitizeGriefPrevChat(plain);
                                if (cleaned != null) {
                                    mods.write(i, cleaned);
                                    return;
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            };
            pm.addPacketListener(this.chatAdapter);
        } catch (Throwable ignored) {}
    }

    private Component sanitizeGriefPrevChat(String plain) {
        if (plain == null || plain.isEmpty()) return null;
        if (!plain.contains("before opening a GUI again")
                && !plain.contains("&7&l<&#3C7873")
                && !plain.contains("&#3C7873D")) {
            return null;
        }
        if (plain.contains("before opening a GUI again")) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("wait\\s+(\\d+)\\s+second", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(plain);
            if (m.find()) {
                int secs = Integer.parseInt(m.group(1));
                if (secs > 0) {
                    return ColorUtil.toComponent(DCMessage.error("Wait &#FFFFFF" + secs + "s &#FCA5A5before opening another menu."));
                }
            }
            return ColorUtil.toComponent(DCMessage.error("Wait a moment before opening another menu."));
        }
        String stripped = plain.replaceAll("^&7&l<(?:&#[0-9A-Fa-f]{6}.)*?Dragoncote&7>\\s*", "");
        return ColorUtil.toComponent(DCMessage.general(stripped));
    }

    public void unregister() {
        if (this.packetAdapter != null) {
            try {
                ProtocolLibrary.getProtocolManager().removePacketListener(this.packetAdapter);
            } catch (Throwable ignored) {}
            this.packetAdapter = null;
        }
        if (this.chatAdapter != null) {
            try {
                ProtocolLibrary.getProtocolManager().removePacketListener(this.chatAdapter);
            } catch (Throwable ignored) {}
            this.chatAdapter = null;
        }
    }

    private void handleSetSlot(Player viewer, PacketContainer packet) {
        UUID uuid = viewer.getUniqueId();
        StructureModifier<Integer> ints = packet.getIntegers();
        int intCount = ints.size();
        int windowId = intCount > 0 ? ints.readSafely(0) : 0;
        int slot = intCount >= 3 ? ints.readSafely(2) : (intCount >= 2 ? ints.readSafely(1) : 0);

        if (windowId > 0 && !modeService.isCachedOpenTopDceGui(uuid)) {
            int topSize = modeService.getCachedOpenTopSize(uuid);
            if (topSize > 0 && slot >= 0 && slot < topSize) {
                return;
            }
        }

        StructureModifier<ItemStack> items = packet.getItemModifier();
        if (items.size() <= 0) return;
        ItemStack original = items.readSafely(0);
        ItemStack rewritten = rewriteForViewer(viewer, original);
        if (rewritten != null) {
            items.write(0, rewritten);
        }
    }

    private void handleWindowItems(Player viewer, PacketContainer packet) {
        UUID uuid = viewer.getUniqueId();
        StructureModifier<Integer> ints = packet.getIntegers();
        int windowId = ints.size() > 0 ? ints.readSafely(0) : 0;
        boolean skipTop = windowId > 0 && !modeService.isCachedOpenTopDceGui(uuid);
        int topSize = skipTop ? modeService.getCachedOpenTopSize(uuid) : 0;

        StructureModifier<List<ItemStack>> listMod = packet.getItemListModifier();
        if (listMod.size() > 0) {
            List<ItemStack> originalList = listMod.readSafely(0);
            if (originalList != null && !originalList.isEmpty()) {
                List<ItemStack> copy = null;
                for (int i = 0; i < originalList.size(); i++) {
                    if (skipTop && i < topSize) continue;
                    ItemStack orig = originalList.get(i);
                    ItemStack rewritten = rewriteForViewer(viewer, orig);
                    if (rewritten != null) {
                        if (copy == null) {
                            copy = new ArrayList<>(originalList);
                        }
                        copy.set(i, rewritten);
                    }
                }
                if (copy != null) {
                    listMod.write(0, copy);
                }
            }
        }

        // Also check carried item on WINDOW_ITEMS if present
        StructureModifier<ItemStack> itemMod = packet.getItemModifier();
        if (itemMod.size() > 0) {
            ItemStack carried = itemMod.readSafely(0);
            ItemStack rewrittenCarried = rewriteForViewer(viewer, carried);
            if (rewrittenCarried != null) {
                itemMod.write(0, rewrittenCarried);
            }
        }
    }

    private void handleCursorItem(Player viewer, PacketContainer packet) {
        StructureModifier<ItemStack> items = packet.getItemModifier();
        if (items.size() <= 0) return;
        ItemStack original = items.readSafely(0);
        ItemStack rewritten = rewriteForViewer(viewer, original);
        if (rewritten != null) {
            items.write(0, rewritten);
        }
    }

    public ItemStack rewriteForViewer(Player viewer, ItemStack original) {
        if (original == null || original.getType().isAir() || !original.hasItemMeta()) {
            return null;
        }
        if (dc.dcessentials.core.gui.GemShopGuiFrame.shouldSkipTooltipRewrite(original.getItemMeta())) {
            return null;
        }

        TooltipMode mode = modeService.getEffectiveMode(viewer.getUniqueId());
        boolean isKeystone = KeystoneDetector.isKeystone(original);
        boolean isDce = itemRegistry.isDCEItem(original);
        String itemId = isDce ? itemRegistry.getItemId(original) : null;
        DCEItem dceItem = itemId != null ? itemRegistry.getItem(itemId) : null;
        dc.dcessentials.modules.items.model.ItemRarity effectiveRarity = dceItem != null ? dceItem.getRarity() : null;
        if (dceItem != null && dceItem.getCategory() == ItemCategory.PET && original.hasItemMeta()) {
            String petRarityStr = original.getItemMeta().getPersistentDataContainer()
                    .get(ItemRegistry.PET_RARITY_KEY, org.bukkit.persistence.PersistentDataType.STRING);
            if (petRarityStr != null && !petRarityStr.isBlank()) {
                effectiveRarity = dc.dcessentials.modules.items.model.ItemRarity.fromString(petRarityStr);
            }
        }
        String expectedStyle = effectiveRarity != null
                ? RarityConfigManager.getFormat(effectiveRarity).getTooltipStyle()
                : null;
        boolean isScroll = dceItem != null && (dceItem.getCategory() == ItemCategory.SCROLL
                || dceItem.getCategory() == ItemCategory.COSMETIC_SCROLL);
        boolean isPet = dceItem != null && dceItem.getCategory() == ItemCategory.PET;
        boolean needStyleHeal = dceItem != null
                && expectedStyle != null
                && !TooltipRenderer.hasMatchingTooltipStyle(original.getItemMeta(), expectedStyle);
        boolean needEnchantHeal = dceItem != null
                && !isScroll
                && !isPet
                && !TooltipRenderer.hasMatchingEnchantSignature(original.getItemMeta());
        boolean needLayoutHeal = dceItem != null
                && !isScroll
                && !isPet
                && !TooltipRenderer.hasMatchingLayoutVersion(original.getItemMeta());
        boolean needExpanded = mode == TooltipMode.EXPANDED && isDce;
        // Fallback: if an item accidentally had EXPANDED lore baked onto its server ItemStack
        // (e.g. via Creative inventory packet writeback), re-compact it on the wire in COMPACT mode.
        boolean needCompactHeal = mode == TooltipMode.COMPACT && !isKeystone && isDce && hasBakedExpandedLore(original);

        // In COMPACT mode, Keystone lore tokens are already baked directly onto the server-side
        // ItemStack by KeystoneLoreTokens. Avoiding wire-only mutation in COMPACT mode ensures
        // 100% client-server HashedStack parity when moving Keystones in inventory.
        if (!needExpanded && !needCompactHeal && !needStyleHeal && !needEnchantHeal && !needLayoutHeal) {
            return null;
        }

        ItemStack clone = null;
        if (needExpanded || needCompactHeal || needStyleHeal || needEnchantHeal || needLayoutHeal) {
            if (dceItem != null) {
                if (isScroll || (isPet && needStyleHeal && !needExpanded && !needCompactHeal)) {
                    if (needStyleHeal) {
                        clone = original.clone();
                        ItemMeta cloneMeta = clone.getItemMeta();
                        if (cloneMeta != null) {
                            TooltipRenderer.applyTooltipStyle(cloneMeta, expectedStyle);
                            clone.setItemMeta(cloneMeta);
                        }
                    }
                } else {
                    clone = original.clone();
                    TooltipRenderer.renderItem(dceItem, clone, scrollRegistry,
                            needExpanded ? TooltipMode.EXPANDED : TooltipMode.COMPACT,
                            viewer);
                }
            }
        }

        if (isKeystone) {
            if (clone == null) {
                clone = original.clone();
            }
            var teleMgr = plugin.getTeleportationManager();
            KeystoneProfile kProfile = teleMgr != null ? teleMgr.getProfile(viewer.getUniqueId()) : null;
            KeystoneLoreTokens.bakeIntoItem(clone, viewer, kProfile,
                    needExpanded ? TooltipMode.EXPANDED : TooltipMode.COMPACT);
        }

        return clone;
    }

    static boolean hasBakedExpandedLore(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return false;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null || !meta.hasLore()) return false;
        List<Component> lore = meta.lore();
        if (lore == null || lore.isEmpty()) return false;
        for (Component line : lore) {
            String plain = PlainTextComponentSerializer.plainText().serialize(line).trim();
            if (plain.startsWith("└") || plain.startsWith("\u2514")) {
                return true;
            }
        }
        return false;
    }
}
