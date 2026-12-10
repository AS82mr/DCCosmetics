package dc.dcessentials.modules.guilds;

import dc.dcessentials.modules.guilds.model.GuildLevelSpec;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Reflection & PlaceholderAPI wrapper around the Guilds plugin so DCCosmetics compiles
 * without requiring Guilds.jar at compile time while interrogating live GuildsAPI cleanly.
 */
public final class GuildsHook {

    public record MemberEntry(UUID uuid, String name, String roleName, int roleLevel, boolean online) {}

    public record GuildSummary(
            String id,
            String name,
            String prefix,
            String masterName,
            int tier,
            int memberCount,
            int maxMembers,
            int onlineCount,
            double balance,
            String status,
            String motd,
            int warWins,
            int warLosses,
            List<MemberEntry> members
    ) {}

    private GuildsHook() {}

    public static boolean isAvailable() {
        Plugin p = Bukkit.getPluginManager().getPlugin("Guilds");
        return p != null && p.isEnabled();
    }

    public static boolean hasGuild(Player player) {
        return getGuildSummary(player) != null;
    }

    public static int getPlayerGuildTier(Player player) {
        GuildSummary summary = getGuildSummary(player);
        return summary != null ? summary.tier() : 0;
    }

    public static String getPlayerGuildId(Player player) {
        GuildSummary summary = getGuildSummary(player);
        return summary != null ? summary.id() : null;
    }

    public static int getPlayerRoleLevel(Player player) {
        if (player == null) return 99;
        GuildSummary s = getGuildSummary(player);
        if (s == null) return 99;
        for (MemberEntry m : s.members()) {
            if (m.uuid() != null && m.uuid().equals(player.getUniqueId())) {
                return m.roleLevel();
            }
            if (m.name() != null && m.name().equalsIgnoreCase(player.getName())) {
                return m.roleLevel();
            }
        }
        if (s.masterName() != null && s.masterName().equalsIgnoreCase(player.getName())) {
            return 0;
        }
        return 4;
    }

    private static Object getGuildsApi() throws Exception {
        Class<?> guildsClass = Class.forName("me.glaremasters.guilds.Guilds");
        return guildsClass.getMethod("getApi").invoke(null);
    }

    private static Object resolveGuildObject(Object api, UUID playerUuid, Player onlinePlayer) {
        if (api == null || playerUuid == null) return null;
        try {
            Method byPlayerId = api.getClass().getMethod("getGuildByPlayerId", UUID.class);
            Object g = byPlayerId.invoke(api, playerUuid);
            if (g != null) return g;
        } catch (Throwable ignored) {}
        try {
            Method byOffline = api.getClass().getMethod("getGuild", org.bukkit.OfflinePlayer.class);
            Object target = onlinePlayer != null ? onlinePlayer : Bukkit.getOfflinePlayer(playerUuid);
            Object g = byOffline.invoke(api, target);
            if (g != null) return g;
        } catch (Throwable ignored) {}
        if (onlinePlayer != null) {
            try {
                Method byPlayer = api.getClass().getMethod("getGuild", Player.class);
                Object g = byPlayer.invoke(api, onlinePlayer);
                if (g != null) return g;
            } catch (Throwable ignored) {}
        }
        try {
            Object gm = api.getClass().getMethod("getGuildMember", UUID.class).invoke(api, playerUuid);
            if (gm != null) {
                Object g = invoke(gm, "getGuild");
                if (g != null) return g;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static GuildSummary getGuildSummaryByOfflineUuid(UUID playerUuid) {
        if (playerUuid == null || !isAvailable()) return null;
        try {
            Object api = getGuildsApi();
            if (api != null) {
                Object guild = resolveGuildObject(api, playerUuid, Bukkit.getPlayer(playerUuid));
                if (guild != null) {
                    return extractFromApiObject(guild);
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static boolean isPlayerInBastionGuild(Player player, String targetGuildId) {
        if (player == null || targetGuildId == null || targetGuildId.isBlank()) return false;
        GuildSummary s = getGuildSummary(player);
        return s != null && s.id() != null && s.id().equalsIgnoreCase(targetGuildId);
    }

    public static List<Player> getOnlineMembers(String guildId) {
        if (guildId == null || guildId.isBlank()) return Collections.emptyList();
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isPlayerInBastionGuild(p, guildId)) {
                out.add(p);
            }
        }
        return out;
    }

    public static GuildSummary getGuildSummary(Player player) {
        if (player == null || !isAvailable()) return null;

        try {
            Object api = getGuildsApi();
            if (api != null) {
                Object guild = resolveGuildObject(api, player.getUniqueId(), player);
                if (guild != null) {
                    return extractFromApiObject(guild);
                }
            }
        } catch (Throwable ignored) {}

        // PlaceholderAPI fallback if API lookup returned null or class shape differs
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                String gName = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_name%");
                if (gName == null || gName.isBlank() || gName.contains("%guilds_")
                        || gName.equals("✖") || gName.equalsIgnoreCase("none")
                        || gName.equalsIgnoreCase("no guild")) {
                    return null;
                }
                String prefix = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_prefix%");
                String master = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_master%");
                int tier = parseIntSafe(me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_tier%"), 1);
                int count = parseIntSafe(me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_member_count%"), 1);
                int maxMembers = parseIntSafe(me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_max_members%"), 10);
                int online = parseIntSafe(me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_members_online%"), 1);
                double bal = parseDoubleSafe(me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_balance%"), 0.0);
                String status = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_status%");
                String motd = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_motd%");
                int wins = parseIntSafe(me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_challenge_wins%"), 0);
                int losses = parseIntSafe(me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, "%guilds_challenge_loses%"), 0);

                return new GuildSummary(gName, gName, cleanPapi(prefix, ""), cleanPapi(master, "Unknown"),
                        tier, count, maxMembers, online, bal, cleanPapi(status, "Private"),
                        cleanPapi(motd, "None"), wins, losses, Collections.emptyList());
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static GuildSummary extractFromApiObject(Object guild) throws Exception {
        String id = safeString(invoke(guild, "getId"), safeString(invoke(guild, "getName"), "guild"));
        String name = safeString(invoke(guild, "getName"), "Unknown Guild");
        String prefix = safeString(invoke(guild, "getPrefix"), "");
        double balance = safeDouble(invoke(guild, "getBalance"), 0.0);
        String motd = safeString(invoke(guild, "getMotd"), "No MOTD set");
        boolean isPrivate = Boolean.TRUE.equals(invoke(guild, "isPrivate"));
        String status = isPrivate ? "Private" : "Public";

        Object tierObj = invoke(guild, "getTier");
        int tier = 1;
        int maxMembers = 10;
        if (tierObj != null) {
            tier = safeInt(invoke(tierObj, "getLevel"), 1);
            maxMembers = safeInt(invoke(tierObj, "getMaxMembers"), 10);
        }

        Object masterObj = invoke(guild, "getGuildMaster");
        String masterName = "Unknown";
        if (masterObj != null) {
            Object offline = invoke(masterObj, "getAsOfflinePlayer");
            if (offline != null) {
                masterName = safeString(invoke(offline, "getName"), "Unknown");
            }
        }

        int warWins = 0;
        int warLosses = 0;
        Object scoreObj = invoke(guild, "getGuildScore");
        if (scoreObj != null) {
            warWins = safeInt(invoke(scoreObj, "getWins"), 0);
            warLosses = safeInt(invoke(scoreObj, "getLoses"), 0);
        }

        List<MemberEntry> members = new ArrayList<>();
        int onlineCount = 0;
        Object rawMembers = invoke(guild, "getMembers");
        if (rawMembers instanceof Iterable<?> it) {
            for (Object m : it) {
                if (m == null) continue;
                UUID mUuid = null;
                String mName = "Member";
                boolean isOnline = false;
                Object uuidObj = invoke(m, "getUuid");
                if (uuidObj instanceof UUID u) mUuid = u;
                Object offline = invoke(m, "getAsOfflinePlayer");
                if (offline != null) {
                    if (mUuid == null && invoke(offline, "getUniqueId") instanceof UUID u2) mUuid = u2;
                    mName = safeString(invoke(offline, "getName"), "Member");
                    isOnline = Boolean.TRUE.equals(invoke(offline, "isOnline"));
                }
                if (!isOnline && Boolean.TRUE.equals(invoke(m, "isOnline"))) {
                    isOnline = true;
                }
                if (isOnline) onlineCount++;

                String roleName = "Member";
                int roleLevel = 4;
                Object roleObj = invoke(m, "getRole");
                if (roleObj != null) {
                    roleName = safeString(invoke(roleObj, "getName"), "Member");
                    roleLevel = safeInt(invoke(roleObj, "getLevel"), 4);
                }
                members.add(new MemberEntry(mUuid, mName, roleName, roleLevel, isOnline));
            }
        }
        members.sort((a, b) -> {
            if (a.online() != b.online()) return a.online() ? -1 : 1;
            int cmp = Integer.compare(a.roleLevel(), b.roleLevel());
            return cmp != 0 ? cmp : a.name().compareToIgnoreCase(b.name());
        });

        return new GuildSummary(id, name, prefix, masterName, tier, members.size(), maxMembers,
                onlineCount, balance, status, motd, warWins, warLosses, Collections.unmodifiableList(members));
    }

    public static boolean withdrawGuildBank(Player actor, String guildName, double amount) {
        if (actor == null || amount <= 0.0 || !isAvailable()) return amount <= 0.0;
        try {
            Object api = getGuildsApi();
            Object handler = invoke(api, "getGuildHandler");
            Object guild = resolveGuildObject(api, actor.getUniqueId(), actor);
            if (guild != null) {
                double cur = safeDouble(invoke(guild, "getBalance"), 0.0);
                if (cur + 0.001 < amount) return false;
                double next = Math.max(0.0, cur - amount);
                try {
                    Method setBal = guild.getClass().getMethod("setBalance", double.class);
                    setBal.setAccessible(true);
                    setBal.invoke(guild, next);
                    saveGuildData(api, handler, guild);
                    return true;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        if (guildName != null && !guildName.contains(" ")) {
            long rounded = Math.round(amount);
            return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "guild admin bank withdraw " + guildName + " " + rounded);
        }
        return false;
    }

    public static boolean depositGuildBank(Player actor, String guildName, double amount) {
        if (amount <= 0.0 || !isAvailable()) return amount <= 0.0;
        try {
            Object api = getGuildsApi();
            Object handler = invoke(api, "getGuildHandler");
            Object guild = actor != null ? resolveGuildObject(api, actor.getUniqueId(), actor) : null;
            if (guild == null && handler != null && guildName != null && !guildName.isBlank()) {
                for (Object g : getAllGuildObjects(handler)) {
                    String gId = safeString(invoke(g, "getId"), "");
                    String gName = safeString(invoke(g, "getName"), "");
                    if (gId.equalsIgnoreCase(guildName) || gName.equalsIgnoreCase(guildName)) {
                        guild = g;
                        break;
                    }
                }
            }
            if (guild != null) {
                double cur = safeDouble(invoke(guild, "getBalance"), 0.0);
                double next = cur + amount;
                try {
                    Method setBal = guild.getClass().getMethod("setBalance", double.class);
                    setBal.setAccessible(true);
                    setBal.invoke(guild, next);
                    saveGuildData(api, handler, guild);
                    return true;
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        if (guildName != null && !guildName.contains(" ")) {
            long rounded = Math.round(amount);
            return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "guild admin bank deposit " + guildName + " " + rounded);
        }
        return false;
    }

    public static boolean setGuildTier(Player actor, String guildName, int nextLevel) {
        if (actor == null || nextLevel < 1 || !isAvailable()) return false;
        if (setGuildTierByTarget(null, actor, nextLevel)) return true;
        if (guildName != null && !guildName.contains(" ")) {
            boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "guild admin upgrade " + guildName);
            return ok && getPlayerGuildTier(actor) >= nextLevel;
        }
        return false;
    }

    /**
     * Synchronizes Guilds' in-memory GuildTier definitions AND every loaded Guild's tier reference
     * directly against GuildLevelSpec (Lv 1-15, $500K-$250M Bank Caps, retired Buffs) so stale
     * pre-update tier snapshots in RAM never cap bank deposits or ignore tier 4-15.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static int syncLiveGuildTiers() {
        if (!isAvailable()) return 0;
        try {
            Object api = getGuildsApi();
            if (api == null) return 0;
            Object handler = invoke(api, "getGuildHandler");
            if (handler == null) return 0;

            Collection<Object> allGuilds = getAllGuildObjects(handler);
            Object templateTier = findAnyTierObject(handler, allGuilds);
            if (templateTier == null) return 0;

            Object rawTiersContainer = findTiersContainer(handler, templateTier.getClass());
            Map<Integer, Object> resolvedTiers = new LinkedHashMap<>();

            for (int lvl = 1; lvl <= GuildLevelSpec.MAX_LEVEL; lvl++) {
                GuildLevelSpec spec = GuildLevelSpec.of(lvl);
                Object tierObj = getTierFromHandler(handler, lvl);
                if (tierObj == null && rawTiersContainer instanceof Map map) {
                    tierObj = map.get(lvl);
                    if (tierObj == null) tierObj = map.get(String.valueOf(lvl));
                } else if (tierObj == null && rawTiersContainer instanceof Collection col) {
                    for (Object candidate : col) {
                        if (candidate != null && safeInt(invoke(candidate, "getLevel"), -1) == lvl) {
                            tierObj = candidate;
                            break;
                        }
                    }
                }
                if (tierObj == null) {
                    tierObj = createTierFromTemplate(templateTier, spec);
                    if (tierObj != null) {
                        if (rawTiersContainer instanceof Map map) {
                            map.put(lvl, tierObj);
                        } else if (rawTiersContainer instanceof List list) {
                            list.add(tierObj);
                        }
                    }
                }
                if (tierObj != null) {
                    patchTierFromSpec(tierObj, spec);
                    resolvedTiers.put(lvl, tierObj);
                }
            }

            int updatedGuilds = 0;
            for (Object guild : allGuilds) {
                if (guild == null) continue;
                Object curTier = invoke(guild, "getTier");
                int curLvl = Math.max(1, Math.min(GuildLevelSpec.MAX_LEVEL,
                        curTier != null ? safeInt(invoke(curTier, "getLevel"), 1) : 1));
                GuildLevelSpec spec = GuildLevelSpec.of(curLvl);
                if (curTier != null) {
                    patchTierFromSpec(curTier, spec);
                }
                Object canonicalTier = resolvedTiers.get(curLvl);
                if (canonicalTier != null) {
                    setGuildTierObject(guild, canonicalTier);
                }
                updatedGuilds++;
            }
            return updatedGuilds;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static String[] findGuildIdentity(String query) {
        if (query == null || query.isBlank() || !isAvailable()) return null;
        try {
            Object api = getGuildsApi();
            Object handler = api != null ? invoke(api, "getGuildHandler") : null;
            if (handler == null) return null;
            String q = query.trim().toLowerCase(Locale.ROOT);
            for (Object g : getAllGuildObjects(handler)) {
                if (g == null) continue;
                String id = safeString(invoke(g, "getId"), "");
                String name = safeString(invoke(g, "getName"), "");
                if (id.equalsIgnoreCase(q) || name.equalsIgnoreCase(q) || name.toLowerCase(Locale.ROOT).contains(q)) {
                    return new String[]{id, name};
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static Map<String, Integer> getAllGuildTiersById() {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (!isAvailable()) return out;
        try {
            Object api = getGuildsApi();
            Object handler = api != null ? invoke(api, "getGuildHandler") : null;
            if (handler == null) return out;
            for (Object guild : getAllGuildObjects(handler)) {
                if (guild == null) continue;
                String id = safeString(invoke(guild, "getId"), null);
                if (id == null || id.isBlank()) continue;
                Object curTier = invoke(guild, "getTier");
                int lvl = Math.max(1, Math.min(GuildLevelSpec.MAX_LEVEL,
                        curTier != null ? safeInt(invoke(curTier, "getLevel"), 1) : 1));
                out.put(id, lvl);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static boolean setGuildTierByTarget(String guildIdOrName, Player actor, int targetLevel) {
        if (targetLevel < 1 || targetLevel > GuildLevelSpec.MAX_LEVEL || !isAvailable()) return false;
        try {
            syncLiveGuildTiers();
            Object api = getGuildsApi();
            if (api == null) return false;
            Object handler = invoke(api, "getGuildHandler");
            if (handler == null) return false;

            Object guild = null;
            if (guildIdOrName != null && !guildIdOrName.isBlank()) {
                String q = guildIdOrName.trim();
                for (Object g : getAllGuildObjects(handler)) {
                    String gId = safeString(invoke(g, "getId"), "");
                    String gName = safeString(invoke(g, "getName"), "");
                    if (gId.equalsIgnoreCase(q) || gName.equalsIgnoreCase(q)) {
                        guild = g;
                        break;
                    }
                }
            }
            if (guild == null && actor != null) {
                guild = resolveGuildObject(api, actor.getUniqueId(), actor);
            }
            if (guild == null) return false;

            Object tierObj = getTierFromHandler(handler, targetLevel);
            if (tierObj == null) {
                Object template = findAnyTierObject(handler, getAllGuildObjects(handler));
                if (template != null) {
                    tierObj = createTierFromTemplate(template, GuildLevelSpec.of(targetLevel));
                }
            }
            if (tierObj == null) return false;
            patchTierFromSpec(tierObj, GuildLevelSpec.of(targetLevel));
            boolean assigned = setGuildTierObject(guild, tierObj);
            if (assigned) {
                saveGuildData(api, handler, guild);
            }
            return assigned;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("rawtypes")
    private static Collection<Object> getAllGuildObjects(Object handler) {
        List<Object> out = new ArrayList<>();
        if (handler == null) return out;
        Object raw = invoke(handler, "getGuilds");
        if (raw instanceof Map map) {
            out.addAll(map.values());
            return out;
        }
        if (raw instanceof Collection col) {
            out.addAll(col);
            return out;
        }
        return out;
    }

    private static Object getTierFromHandler(Object handler, int level) {
        if (handler == null) return null;
        try {
            Method getTier = handler.getClass().getMethod("getTier", int.class);
            getTier.setAccessible(true);
            return getTier.invoke(handler, level);
        } catch (Throwable ignored) {}
        return null;
    }

    @SuppressWarnings("rawtypes")
    private static Object findAnyTierObject(Object handler, Collection<Object> guilds) {
        for (int i = 1; i <= GuildLevelSpec.MAX_LEVEL; i++) {
            Object t = getTierFromHandler(handler, i);
            if (t != null) return t;
        }
        Object raw = invoke(handler, "getTiers");
        if (raw instanceof Map map) {
            for (Object v : map.values()) if (v != null) return v;
        } else if (raw instanceof Collection col) {
            for (Object v : col) if (v != null) return v;
        }
        for (Object g : guilds) {
            Object t = invoke(g, "getTier");
            if (t != null) return t;
        }
        return null;
    }

    @SuppressWarnings("rawtypes")
    private static Object findTiersContainer(Object handler, Class<?> tierClass) {
        if (handler == null) return null;
        for (Class<?> c = handler.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(handler);
                    if (val instanceof Map map && containsInstanceOf(map.values(), tierClass)) {
                        return map;
                    }
                    if (val instanceof List list && containsInstanceOf(list, tierClass)) {
                        return list;
                    }
                } catch (Throwable ignored) {}
            }
        }
        Object raw = invoke(handler, "getTiers");
        if (raw instanceof Map || raw instanceof List) return raw;
        return null;
    }

    private static boolean containsInstanceOf(Collection<?> items, Class<?> target) {
        for (Object item : items) {
            if (item != null && target.isInstance(item)) return true;
        }
        return false;
    }

    private static Object createTierFromTemplate(Object template, GuildLevelSpec spec) {
        if (template == null) return null;
        Class<?> cls = template.getClass();
        Object instance = null;
        try {
            Constructor<?> noArg = cls.getDeclaredConstructor();
            noArg.setAccessible(true);
            instance = noArg.newInstance();
        } catch (Throwable ignored) {}

        if (instance == null) {
            try {
                Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
                Field f = unsafeClass.getDeclaredField("theUnsafe");
                f.setAccessible(true);
                Object unsafe = f.get(null);
                Method alloc = unsafeClass.getMethod("allocateInstance", Class.class);
                instance = alloc.invoke(unsafe, cls);
            } catch (Throwable ignored) {}
        }

        if (instance == null) return null;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                try {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    Object val = f.get(template);
                    if (val instanceof List<?> listVal) {
                        f.set(instance, new ArrayList<>(listVal));
                    } else {
                        f.set(instance, val);
                    }
                } catch (Throwable ignored) {}
            }
        }
        patchTierFromSpec(instance, spec);
        return instance;
    }

    private static void patchTierFromSpec(Object tierObj, GuildLevelSpec spec) {
        if (tierObj == null || spec == null) return;
        double mobXp = 1.0 + Math.max(0, spec.getLevel() - 1) * 0.1;
        setFieldOrSetter(tierObj, "setLevel", "level", spec.getLevel());
        setFieldOrSetter(tierObj, "setName", "name", spec.getTitle());
        setFieldOrSetter(tierObj, "setCost", "cost", spec.getBankCost());
        setFieldOrSetter(tierObj, "setMaxMembers", "maxMembers", spec.getMaxMembers());
        setFieldOrSetter(tierObj, "setVaultAmount", "vaultAmount", spec.getVaults());
        setFieldOrSetter(tierObj, "setMobXpMultiplier", "mobXpMultiplier", mobXp);
        setFieldOrSetter(tierObj, "setDamageMultiplier", "damageMultiplier", 1.0);
        setFieldOrSetter(tierObj, "setMaxBankBalance", "maxBankBalance", spec.getMaxBankBalance());
        setFieldOrSetter(tierObj, "setMembersToRankup", "membersToRankup", 0);
        setFieldOrSetter(tierObj, "setUseBuffs", "useBuffs", false);
    }

    private static void setFieldOrSetter(Object target, String setterName, String fieldName, Object value) {
        Class<?> cls = target.getClass();
        for (Method m : cls.getMethods()) {
            if (m.getName().equals(setterName) && m.getParameterCount() == 1) {
                try {
                    m.setAccessible(true);
                    m.invoke(target, value);
                    return;
                } catch (Throwable ignored) {}
            }
        }
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (Throwable ignored) {}
        }
    }

    private static boolean setGuildTierObject(Object guild, Object tierObj) {
        if (guild == null || tierObj == null) return false;
        try {
            Method setTier = guild.getClass().getMethod("setTier", tierObj.getClass());
            setTier.setAccessible(true);
            setTier.invoke(guild, tierObj);
            return true;
        } catch (Throwable ignored) {}
        for (Class<?> c = guild.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField("tier");
                f.setAccessible(true);
                f.set(guild, tierObj);
                return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    private static void saveGuildData(Object api, Object handler, Object guild) {
        try {
            if (handler != null) {
                for (String mName : List.of("saveData", "save")) {
                    try {
                        Method m = handler.getClass().getMethod(mName);
                        m.setAccessible(true);
                        m.invoke(handler);
                        return;
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
        try {
            Object guildsPlugin = Bukkit.getPluginManager().getPlugin("Guilds");
            if (guildsPlugin != null) {
                Method save = guildsPlugin.getClass().getMethod("saveData");
                save.setAccessible(true);
                save.invoke(guildsPlugin);
            }
        } catch (Throwable ignored) {}
    }

    private static Object invoke(Object target, String methodName) {
        if (target == null) return null;
        try {
            Method m = target.getClass().getMethod(methodName);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String safeString(Object o, String def) {
        if (o == null) return def;
        String s = o.toString();
        return s.isBlank() ? def : s;
    }

    private static int safeInt(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        try {
            return o != null ? Integer.parseInt(o.toString().trim()) : def;
        } catch (Exception e) {
            return def;
        }
    }

    private static double safeDouble(Object o, double def) {
        if (o instanceof Number n) return n.doubleValue();
        try {
            return o != null ? Double.parseDouble(o.toString().trim().replace(",", "")) : def;
        } catch (Exception e) {
            return def;
        }
    }

    private static String cleanPapi(String raw, String fallback) {
        if (raw == null || raw.isBlank() || raw.contains("%guilds_")) return fallback;
        return raw;
    }

    private static int parseIntSafe(String s, int def) {
        try {
            return Integer.parseInt(s.trim().replaceAll("[^0-9-]", ""));
        } catch (Exception e) {
            return def;
        }
    }

    private static double parseDoubleSafe(String s, double def) {
        try {
            String clean = s.trim().replace(",", "").replaceAll("[^0-9.-]", "");
            return clean.isEmpty() ? def : Double.parseDouble(clean.toLowerCase(Locale.ROOT));
        } catch (Exception e) {
            return def;
        }
    }
}
