package dc.dcessentials.modules.diagnostics;

import dc.dcessentials.modules.items.DropOwnershipService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataAdapterContext;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;

/**
 * Lightweight synthetic {@link Player} proxy for sandboxed live GUI crawling and race testing.
 * Captures opened menus, messages, sounds, and commands in-memory without writing live disk state
 * or broadcasting into the world.
 */
public final class SandboxFakePlayer {

    public static final class InteractionTrace {
        public final List<String> messages = new ArrayList<>();
        public final List<String> sounds = new ArrayList<>();
        public final List<String> commands = new ArrayList<>();
        public final List<Inventory> openedInventories = new ArrayList<>();
        public int closeCount = 0;
        public int updateCount = 0;

        public void reset() {
            messages.clear();
            sounds.clear();
            commands.clear();
            openedInventories.clear();
            closeCount = 0;
            updateCount = 0;
        }

        public boolean hasReaction() {
            return !messages.isEmpty()
                    || !sounds.isEmpty()
                    || !commands.isEmpty()
                    || !openedInventories.isEmpty()
                    || closeCount > 0
                    || updateCount > 0;
        }
    }

    private final UUID uuid;
    private final String name;
    private final InteractionTrace trace = new InteractionTrace();
    private final Map<NamespacedKey, Object> pdcStore = new HashMap<>();
    private final Inventory storageInv = Bukkit.createInventory(null, 36, Component.text("SandboxStorage"));
    private final Inventory enderChest = Bukkit.createInventory(null, 27, Component.text("SandboxEnder"));
    private final ItemStack[] armor = new ItemStack[4]; // boots, legs, chest, head
    private ItemStack offhand = new ItemStack(Material.AIR);
    private ItemStack cursor = new ItemStack(Material.AIR);
    private int heldSlot = 0;

    private boolean adminPermissions;
    private GameMode gameMode = GameMode.SURVIVAL;
    private Location location;
    private Inventory activeTopInventory;
    private String activeTopTitle = "";
    private InventoryView activeView;

    private final PersistentDataAdapterContext pdcContext;
    private final PersistentDataContainer pdcProxy;
    private final PlayerInventory playerInventoryProxy;
    private final EntityEquipment equipmentProxy;
    private final Player playerProxy;
    private final Player.Spigot spigotStub;

    public SandboxFakePlayer(UUID uuid, String name, boolean adminPermissions) {
        this.uuid = uuid;
        this.name = name;
        this.adminPermissions = adminPermissions;
        World world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
        this.location = world != null ? world.getSpawnLocation().clone() : null;

        this.pdcContext = (PersistentDataAdapterContext) Proxy.newProxyInstance(
                SandboxFakePlayer.class.getClassLoader(),
                new Class<?>[]{PersistentDataAdapterContext.class},
                (proxy, method, args) -> createMapPdc(new HashMap<>())
        );
        this.pdcProxy = createMapPdc(this.pdcStore);
        this.spigotStub = new Player.Spigot() {};
        this.playerProxy = createPlayerProxy();
        this.playerInventoryProxy = createPlayerInventoryProxy();
        this.equipmentProxy = createEquipmentProxy();
        resetOpenViewToDefault();
    }

    public Player getPlayer() {
        return playerProxy;
    }

    public UUID getUuid() {
        return uuid;
    }

    public InteractionTrace getTrace() {
        return trace;
    }

    public void setAdminPermissions(boolean adminPermissions) {
        this.adminPermissions = adminPermissions;
    }

    public void setGameModeDirect(GameMode mode) {
        this.gameMode = mode != null ? mode : GameMode.SURVIVAL;
    }

    public Location getLocationSafe() {
        if (location == null || location.getWorld() == null) {
            World world = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
            if (world != null) location = world.getSpawnLocation().clone();
        }
        return location != null ? location.clone() : null;
    }

    public void resetInventoryAndView() {
        storageInv.clear();
        Arrays.fill(armor, null);
        offhand = new ItemStack(Material.AIR);
        cursor = new ItemStack(Material.AIR);
        heldSlot = 0;
        resetOpenViewToDefault();
        trace.reset();
    }

    public InventoryView attachTopInventory(Inventory topInv, String title) {
        this.activeTopInventory = topInv != null ? topInv : Bukkit.createInventory(null, 9, Component.text("Crafting"));
        this.activeTopTitle = title != null ? title : "";
        this.activeView = createInventoryViewProxy(this.activeTopInventory, this.activeTopTitle);
        return this.activeView;
    }

    public InventoryView getActiveView() {
        if (activeView == null) {
            resetOpenViewToDefault();
        }
        return activeView;
    }

    public Inventory getActiveTopInventory() {
        return activeTopInventory;
    }

    public void resetOpenViewToDefault() {
        this.activeTopInventory = Bukkit.createInventory(null, 9, Component.text("Crafting"));
        this.activeTopTitle = "";
        this.activeView = createInventoryViewProxy(this.activeTopInventory, "");
    }

    public void cleanupWorldDropArtifacts() {
        Location loc = getLocationSafe();
        if (loc == null || loc.getWorld() == null) return;
        for (Entity ent : loc.getWorld().getNearbyEntities(loc, 8.0, 8.0, 8.0)) {
            if (ent instanceof Item item) {
                var pdc = item.getPersistentDataContainer();
                String owner = pdc.get(DropOwnershipService.OWNER_UUID_KEY, org.bukkit.persistence.PersistentDataType.STRING);
                if (uuid.toString().equals(owner)) {
                    item.remove();
                }
            }
        }
    }

    private PersistentDataContainer createMapPdc(Map<NamespacedKey, Object> map) {
        return (PersistentDataContainer) Proxy.newProxyInstance(
                SandboxFakePlayer.class.getClassLoader(),
                new Class<?>[]{PersistentDataContainer.class},
                (proxy, method, args) -> {
                    String m = method.getName();
                    switch (m) {
                        case "set" -> {
                            map.put((NamespacedKey) args[0], args[2]);
                            return null;
                        }
                        case "remove" -> {
                            map.remove((NamespacedKey) args[0]);
                            return null;
                        }
                        case "has" -> {
                            NamespacedKey key = (NamespacedKey) args[0];
                            if (!map.containsKey(key)) return false;
                            if (args.length == 2 && args[1] instanceof PersistentDataType<?, ?> type) {
                                return type.getComplexType().isInstance(map.get(key));
                            }
                            return true;
                        }
                        case "get" -> {
                            Object val = map.get((NamespacedKey) args[0]);
                            if (val != null && args.length >= 2 && args[1] instanceof PersistentDataType<?, ?> type) {
                                if (type.getComplexType().isInstance(val)) return val;
                            }
                            return null;
                        }
                        case "getOrDefault" -> {
                            Object val = map.get((NamespacedKey) args[0]);
                            if (val != null && args.length >= 2 && args[1] instanceof PersistentDataType<?, ?> type) {
                                if (type.getComplexType().isInstance(val)) return val;
                            }
                            return args[2];
                        }
                        case "getKeys" -> {
                            return Collections.unmodifiableSet(new HashSet<>(map.keySet()));
                        }
                        case "isEmpty" -> {
                            return map.isEmpty();
                        }
                        case "getAdapterContext" -> {
                            return pdcContext;
                        }
                        case "serializeToBytes" -> {
                            return new byte[0];
                        }
                        default -> {
                            if (method.isDefault()) {
                                try {
                                    return InvocationHandler.invokeDefault(proxy, method, args);
                                } catch (Throwable ignored) {}
                            }
                            return defaultReturn(method.getReturnType());
                        }
                    }
                }
        );
    }

    private InventoryView createInventoryViewProxy(Inventory top, String title) {
        return (InventoryView) Proxy.newProxyInstance(
                SandboxFakePlayer.class.getClassLoader(),
                new Class<?>[]{InventoryView.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getTopInventory" -> { return top; }
                        case "getBottomInventory" -> { return playerInventoryProxy; }
                        case "getPlayer" -> { return playerProxy; }
                        case "getType" -> { return top.getType(); }
                        case "getCursor" -> { return cursor; }
                        case "setCursor" -> {
                            cursor = args[0] != null ? (ItemStack) args[0] : new ItemStack(Material.AIR);
                            return null;
                        }
                        case "getTitle", "getOriginalTitle" -> { return title; }
                        case "title" -> { return Component.text(title); }
                        case "setTitle" -> {
                            activeTopTitle = args[0] != null ? String.valueOf(args[0]) : "";
                            return null;
                        }
                        case "getInventory" -> {
                            int raw = (int) args[0];
                            if (raw < 0) return null;
                            return raw < top.getSize() ? top : playerInventoryProxy;
                        }
                        case "convertSlot" -> {
                            int raw = (int) args[0];
                            if (raw < top.getSize()) return raw;
                            int idx = raw - top.getSize();
                            if (idx < 27) return idx + 9;
                            if (idx < 36) return idx - 27;
                            return idx;
                        }
                        case "getSlotType" -> {
                            int raw = (int) args[0];
                            return raw < 0 ? org.bukkit.event.inventory.InventoryType.SlotType.OUTSIDE
                                    : org.bukkit.event.inventory.InventoryType.SlotType.CONTAINER;
                        }
                        case "getItem" -> {
                            int raw = (int) args[0];
                            if (raw < 0) return null;
                            if (raw < top.getSize()) return top.getItem(raw);
                            int idx = raw - top.getSize();
                            int converted = idx < 27 ? idx + 9 : (idx < 36 ? idx - 27 : idx);
                            return converted < playerInventoryProxy.getSize() ? playerInventoryProxy.getItem(converted) : null;
                        }
                        case "setItem" -> {
                            int raw = (int) args[0];
                            ItemStack stack = (ItemStack) args[1];
                            if (raw < 0) return null;
                            if (raw < top.getSize()) {
                                top.setItem(raw, stack);
                            } else {
                                int idx = raw - top.getSize();
                                int converted = idx < 27 ? idx + 9 : (idx < 36 ? idx - 27 : idx);
                                if (converted >= 0 && converted < playerInventoryProxy.getSize()) {
                                    playerInventoryProxy.setItem(converted, stack);
                                }
                            }
                            return null;
                        }
                        case "countSlots" -> { return top.getSize() + 36; }
                        case "close" -> {
                            trace.closeCount++;
                            resetOpenViewToDefault();
                            return null;
                        }
                        case "open" -> { return null; }
                        case "setProperty" -> { return false; }
                        default -> {
                            if (method.isDefault()) {
                                try {
                                    return InvocationHandler.invokeDefault(proxy, method, args);
                                } catch (Throwable ignored) {}
                            }
                            return defaultReturn(method.getReturnType());
                        }
                    }
                }
        );
    }

    private PlayerInventory createPlayerInventoryProxy() {
        return (PlayerInventory) Proxy.newProxyInstance(
                SandboxFakePlayer.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class},
                (proxy, method, args) -> {
                    String m = method.getName();
                    switch (m) {
                        case "getSize" -> { return 41; }
                        case "getHolder" -> { return playerProxy; }
                        case "getItem" -> {
                            if (args.length == 1 && args[0] instanceof Integer slot) {
                                if (slot >= 0 && slot < 36) return storageInv.getItem(slot);
                                if (slot >= 36 && slot < 40) return armor[slot - 36];
                                if (slot == 40) return offhand;
                                return null;
                            }
                            if (args.length == 1 && args[0] instanceof EquipmentSlot eq) {
                                return switch (eq) {
                                    case HAND -> storageInv.getItem(heldSlot);
                                    case OFF_HAND -> offhand;
                                    case FEET -> armor[0];
                                    case LEGS -> armor[1];
                                    case CHEST -> armor[2];
                                    case HEAD -> armor[3];
                                    default -> null;
                                };
                            }
                            return null;
                        }
                        case "setItem" -> {
                            if (args.length == 2 && args[0] instanceof Integer slot) {
                                ItemStack item = (ItemStack) args[1];
                                if (slot >= 0 && slot < 36) storageInv.setItem(slot, item);
                                else if (slot >= 36 && slot < 40) armor[slot - 36] = item;
                                else if (slot == 40) offhand = item != null ? item : new ItemStack(Material.AIR);
                                return null;
                            }
                            if (args.length == 2 && args[0] instanceof EquipmentSlot eq) {
                                ItemStack item = (ItemStack) args[1];
                                switch (eq) {
                                    case HAND -> storageInv.setItem(heldSlot, item);
                                    case OFF_HAND -> offhand = item != null ? item : new ItemStack(Material.AIR);
                                    case FEET -> armor[0] = item;
                                    case LEGS -> armor[1] = item;
                                    case CHEST -> armor[2] = item;
                                    case HEAD -> armor[3] = item;
                                    default -> {}
                                }
                                return null;
                            }
                            return null;
                        }
                        case "getItemInMainHand", "getItemInHand" -> {
                            ItemStack cur = storageInv.getItem(heldSlot);
                            return cur != null ? cur : new ItemStack(Material.AIR);
                        }
                        case "setItemInMainHand", "setItemInHand" -> {
                            storageInv.setItem(heldSlot, (ItemStack) args[0]);
                            return null;
                        }
                        case "getItemInOffHand" -> { return offhand != null ? offhand : new ItemStack(Material.AIR); }
                        case "setItemInOffHand" -> {
                            offhand = args[0] != null ? (ItemStack) args[0] : new ItemStack(Material.AIR);
                            return null;
                        }
                        case "getHeldItemSlot" -> { return heldSlot; }
                        case "setHeldItemSlot" -> {
                            heldSlot = Math.max(0, Math.min(8, (int) args[0]));
                            return null;
                        }
                        case "getBoots" -> { return armor[0]; }
                        case "setBoots" -> { armor[0] = (ItemStack) args[0]; return null; }
                        case "getLeggings" -> { return armor[1]; }
                        case "setLeggings" -> { armor[1] = (ItemStack) args[0]; return null; }
                        case "getChestplate" -> { return armor[2]; }
                        case "setChestplate" -> { armor[2] = (ItemStack) args[0]; return null; }
                        case "getHelmet" -> { return armor[3]; }
                        case "setHelmet" -> { armor[3] = (ItemStack) args[0]; return null; }
                        case "getArmorContents" -> { return armor.clone(); }
                        case "setArmorContents" -> {
                            ItemStack[] arr = (ItemStack[]) args[0];
                            for (int i = 0; i < 4; i++) armor[i] = (arr != null && i < arr.length) ? arr[i] : null;
                            return null;
                        }
                        case "getExtraContents" -> { return new ItemStack[]{offhand}; }
                        case "setExtraContents" -> {
                            ItemStack[] arr = (ItemStack[]) args[0];
                            offhand = (arr != null && arr.length > 0 && arr[0] != null) ? arr[0] : new ItemStack(Material.AIR);
                            return null;
                        }
                        case "getStorageContents" -> { return storageInv.getContents(); }
                        case "setStorageContents" -> {
                            storageInv.setContents((ItemStack[]) args[0]);
                            return null;
                        }
                        case "getContents" -> {
                            ItemStack[] full = new ItemStack[41];
                            ItemStack[] st = storageInv.getContents();
                            System.arraycopy(st, 0, full, 0, Math.min(36, st.length));
                            System.arraycopy(armor, 0, full, 36, 4);
                            full[40] = offhand;
                            return full;
                        }
                        case "setContents" -> {
                            ItemStack[] arr = (ItemStack[]) args[0];
                            storageInv.clear();
                            Arrays.fill(armor, null);
                            offhand = new ItemStack(Material.AIR);
                            if (arr != null) {
                                ItemStack[] st = new ItemStack[36];
                                System.arraycopy(arr, 0, st, 0, Math.min(36, arr.length));
                                storageInv.setContents(st);
                                for (int i = 0; i < 4 && (36 + i) < arr.length; i++) armor[i] = arr[36 + i];
                                if (arr.length > 40 && arr[40] != null) offhand = arr[40];
                            }
                            return null;
                        }
                        case "clear" -> {
                            if (args != null && args.length == 1 && args[0] instanceof Integer slot) {
                                proxy.getClass().getMethod("setItem", int.class, ItemStack.class).invoke(proxy, slot, null);
                            } else {
                                storageInv.clear();
                                Arrays.fill(armor, null);
                                offhand = new ItemStack(Material.AIR);
                            }
                            return null;
                        }
                        default -> {
                            try {
                                Method backingMethod = Inventory.class.getMethod(m, method.getParameterTypes());
                                return backingMethod.invoke(storageInv, args);
                            } catch (NoSuchMethodException ignored) {}
                            if (method.isDefault()) {
                                try {
                                    return InvocationHandler.invokeDefault(proxy, method, args);
                                } catch (Throwable ignored) {}
                            }
                            return defaultReturn(method.getReturnType());
                        }
                    }
                }
        );
    }

    private EntityEquipment createEquipmentProxy() {
        return (EntityEquipment) Proxy.newProxyInstance(
                SandboxFakePlayer.class.getClassLoader(),
                new Class<?>[]{EntityEquipment.class},
                (proxy, method, args) -> {
                    String m = method.getName();
                    switch (m) {
                        case "getHolder" -> { return playerProxy; }
                        case "getItem" -> { return playerInventoryProxy.getItem((EquipmentSlot) args[0]); }
                        case "setItem" -> {
                            playerInventoryProxy.setItem((EquipmentSlot) args[0], (ItemStack) args[1]);
                            return null;
                        }
                        case "getHelmet" -> { return playerInventoryProxy.getHelmet(); }
                        case "setHelmet" -> { playerInventoryProxy.setHelmet((ItemStack) args[0]); return null; }
                        case "getChestplate" -> { return playerInventoryProxy.getChestplate(); }
                        case "setChestplate" -> { playerInventoryProxy.setChestplate((ItemStack) args[0]); return null; }
                        case "getLeggings" -> { return playerInventoryProxy.getLeggings(); }
                        case "setLeggings" -> { playerInventoryProxy.setLeggings((ItemStack) args[0]); return null; }
                        case "getBoots" -> { return playerInventoryProxy.getBoots(); }
                        case "setBoots" -> { playerInventoryProxy.setBoots((ItemStack) args[0]); return null; }
                        case "getArmorContents" -> { return playerInventoryProxy.getArmorContents(); }
                        case "setArmorContents" -> { playerInventoryProxy.setArmorContents((ItemStack[]) args[0]); return null; }
                        case "getItemInMainHand", "getItemInHand" -> { return playerInventoryProxy.getItemInMainHand(); }
                        case "setItemInMainHand", "setItemInHand" -> { playerInventoryProxy.setItemInMainHand((ItemStack) args[0]); return null; }
                        case "getItemInOffHand" -> { return playerInventoryProxy.getItemInOffHand(); }
                        case "setItemInOffHand" -> { playerInventoryProxy.setItemInOffHand((ItemStack) args[0]); return null; }
                        case "clear" -> { playerInventoryProxy.clear(); return null; }
                        default -> {
                            return defaultReturn(method.getReturnType());
                        }
                    }
                }
        );
    }

    private AttributeInstance createAttributeProxy(Attribute attr) {
        double base = (attr == Attribute.MAX_HEALTH) ? 20.0 : 0.0;
        return (AttributeInstance) Proxy.newProxyInstance(
                SandboxFakePlayer.class.getClassLoader(),
                new Class<?>[]{AttributeInstance.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getAttribute" -> attr;
                    case "getBaseValue", "getValue", "getDefaultValue" -> base;
                    case "getModifiers" -> Collections.emptyList();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private Player createPlayerProxy() {
        return (Player) Proxy.newProxyInstance(
                SandboxFakePlayer.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    String m = method.getName();
                    switch (m) {
                        case "getUniqueId" -> { return uuid; }
                        case "getName", "getDisplayName", "getPlayerListName" -> { return name; }
                        case "displayName", "playerListName", "name" -> { return Component.text(name); }
                        case "isOnline", "isValid", "hasPlayedBefore" -> { return true; }
                        case "isDead", "isSleeping", "isSneaking", "isSprinting", "isFlying", "isGliding", "isInsideVehicle" -> { return false; }
                        case "isOp" -> { return adminPermissions; }
                        case "hasPermission", "isPermissionSet" -> {
                            if (adminPermissions) return true;
                            if (args == null || args.length == 0 || args[0] == null) return false;
                            String perm = args[0] instanceof org.bukkit.permissions.Permission p
                                    ? p.getName()
                                    : String.valueOf(args[0]);
                            String low = perm.toLowerCase(Locale.ROOT);
                            return !low.contains("admin") && !low.contains("op") && !low.contains("bypass");
                        }
                        case "getLocation" -> {
                            Location loc = getLocationSafe();
                            if (args != null && args.length == 1 && args[0] instanceof Location out && loc != null) {
                                out.setWorld(loc.getWorld());
                                out.setX(loc.getX());
                                out.setY(loc.getY());
                                out.setZ(loc.getZ());
                                return out;
                            }
                            return loc;
                        }
                        case "getEyeLocation" -> {
                            Location loc = getLocationSafe();
                            return loc != null ? loc.clone().add(0, 1.62, 0) : null;
                        }
                        case "getWorld" -> {
                            Location loc = getLocationSafe();
                            return loc != null ? loc.getWorld() : (Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0));
                        }
                        case "getGameMode" -> { return gameMode; }
                        case "setGameMode" -> {
                            if (args != null && args.length == 1 && args[0] instanceof GameMode gm) gameMode = gm;
                            return null;
                        }
                        case "getInventory" -> { return playerInventoryProxy; }
                        case "getEquipment" -> { return equipmentProxy; }
                        case "getEnderChest" -> { return enderChest; }
                        case "getOpenInventory" -> { return getActiveView(); }
                        case "openInventory" -> {
                            if (args != null && args.length == 1) {
                                if (args[0] instanceof Inventory inv) {
                                    trace.openedInventories.add(inv);
                                    return attachTopInventory(inv, inv.getType().name());
                                }
                                if (args[0] instanceof InventoryView iv) {
                                    trace.openedInventories.add(iv.getTopInventory());
                                    activeView = iv;
                                    activeTopInventory = iv.getTopInventory();
                                    return iv;
                                }
                            }
                            return null;
                        }
                        case "closeInventory" -> {
                            InventoryCloseEvent.Reason reason = (args != null && args.length == 1 && args[0] instanceof InventoryCloseEvent.Reason r)
                                    ? r
                                    : InventoryCloseEvent.Reason.PLUGIN;
                            if (reason != InventoryCloseEvent.Reason.OPEN_NEW) {
                                trace.closeCount++;
                                resetOpenViewToDefault();
                            }
                            return null;
                        }
                        case "updateInventory" -> {
                            trace.updateCount++;
                            return null;
                        }
                        case "getItemOnCursor" -> { return cursor; }
                        case "setItemOnCursor" -> {
                            cursor = (args != null && args.length == 1 && args[0] instanceof ItemStack s) ? s : new ItemStack(Material.AIR);
                            return null;
                        }
                        case "sendMessage", "sendRawMessage", "sendActionBar", "sendRichMessage", "sendPlainMessage" -> {
                            captureTextArgs(args);
                            return null;
                        }
                        case "playSound" -> {
                            if (args != null && args.length >= 2) {
                                trace.sounds.add(String.valueOf(args[1]));
                            }
                            return null;
                        }
                        case "performCommand", "chat" -> {
                            if (args != null && args.length >= 1) {
                                trace.commands.add(String.valueOf(args[0]));
                            }
                            return true;
                        }
                        case "teleport", "teleportAsync" -> {
                            return "teleportAsync".equals(m) ? java.util.concurrent.CompletableFuture.completedFuture(true) : true;
                        }
                        case "getPersistentDataContainer" -> { return pdcProxy; }
                        case "getAttribute" -> {
                            Attribute attr = (args != null && args.length == 1 && args[0] instanceof Attribute a) ? a : Attribute.MAX_HEALTH;
                            return createAttributeProxy(attr);
                        }
                        case "getHealth", "getMaxHealth" -> { return 20.0; }
                        case "getLevel" -> { return 100; }
                        case "getExp" -> { return 0.5f; }
                        case "getTotalExperience" -> { return 5000; }
                        case "getFoodLevel" -> { return 20; }
                        case "getWalkSpeed", "getFlySpeed" -> { return 0.2f; }
                        case "getServer" -> { return Bukkit.getServer(); }
                        case "spigot" -> { return spigotStub; }
                        case "equals" -> { return args != null && args.length == 1 && proxy == args[0]; }
                        case "hashCode" -> { return uuid.hashCode(); }
                        case "toString" -> { return "SandboxFakePlayer{" + name + "," + uuid + "}"; }
                        default -> {
                            if (method.isDefault()) {
                                try {
                                    return InvocationHandler.invokeDefault(proxy, method, args);
                                } catch (Throwable ignored) {}
                            }
                            return defaultReturn(method.getReturnType());
                        }
                    }
                }
        );
    }

    private void captureTextArgs(Object[] args) {
        if (args == null) return;
        for (Object arg : args) {
            if (arg instanceof String s && !s.isBlank()) {
                trace.messages.add(ChatColor.stripColor(s));
            } else if (arg instanceof Component c) {
                String plain = PlainTextComponentSerializer.plainText().serialize(c);
                if (!plain.isBlank()) trace.messages.add(plain);
            } else if (arg instanceof String[] arr) {
                for (String s : arr) {
                    if (s != null && !s.isBlank()) trace.messages.add(ChatColor.stripColor(s));
                }
            }
        }
    }

    private static Object defaultReturn(Class<?> rt) {
        if (rt == void.class || rt == Void.class) return null;
        if (rt == boolean.class || rt == Boolean.class) return false;
        if (rt == byte.class || rt == Byte.class) return (byte) 0;
        if (rt == short.class || rt == Short.class) return (short) 0;
        if (rt == int.class || rt == Integer.class) return 0;
        if (rt == long.class || rt == Long.class) return 0L;
        if (rt == float.class || rt == Float.class) return 0.0f;
        if (rt == double.class || rt == Double.class) return 0.0d;
        if (rt == char.class || rt == Character.class) return '\0';
        if (rt == String.class) return "";
        if (rt == Component.class) return Component.empty();
        if (rt == List.class || rt == Collection.class) return Collections.emptyList();
        if (rt == Set.class) return Collections.emptySet();
        if (rt == Map.class) return Collections.emptyMap();
        if (rt == Optional.class) return Optional.empty();
        return null;
    }
}
