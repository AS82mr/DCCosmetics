package dc.dcessentials.modules.guilds;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Zero-compile-dependency reflection bridge for GriefPrevention.
 * Safely queries claims, bounds, area, and deletes expired unpromoted Frontier claims.
 */
public final class GriefPreventionHook {

    public record ClaimInfo(
            long id,
            UUID ownerId,
            String ownerName,
            String worldName,
            int minX,
            int minZ,
            int maxX,
            int maxZ,
            boolean isAdminClaim,
            Object rawClaim
    ) {
        public int width() { return (maxX - minX) + 1; }
        public int length() { return (maxZ - minZ) + 1; }
        public long area() { return (long) width() * (long) length(); }
    }

    private GriefPreventionHook() {}

    public static boolean isAvailable() {
        Plugin gp = Bukkit.getPluginManager().getPlugin("GriefPrevention");
        return gp != null && gp.isEnabled();
    }

    private static Object getDataStore() {
        if (!isAvailable()) return null;
        try {
            Plugin gp = Bukkit.getPluginManager().getPlugin("GriefPrevention");
            Field f = gp.getClass().getField("dataStore");
            return f.get(gp);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static ClaimInfo getClaimAt(Location loc) {
        if (loc == null || loc.getWorld() == null) return null;
        Object ds = getDataStore();
        if (ds == null) return null;
        try {
            Class<?> claimClass = Class.forName("me.ryanhamshire.GriefPrevention.Claim");
            Method m = ds.getClass().getMethod("getClaimAt", Location.class, boolean.class, claimClass);
            Object claim = m.invoke(ds, loc, true, null);
            return claim != null ? toClaimInfo(claim) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static ClaimInfo getClaimById(long claimId) {
        if (claimId < 0) return null;
        Object ds = getDataStore();
        if (ds == null) return null;
        try {
            Method m = ds.getClass().getMethod("getClaim", long.class);
            Object claim = m.invoke(ds, claimId);
            return claim != null ? toClaimInfo(claim) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static List<ClaimInfo> getAllClaimsInWorld(World world) {
        if (world == null) return Collections.emptyList();
        Object ds = getDataStore();
        if (ds == null) return Collections.emptyList();
        List<ClaimInfo> out = new ArrayList<>();
        try {
            Method m = ds.getClass().getMethod("getClaims");
            Object raw = m.invoke(ds);
            if (raw instanceof Collection<?> col) {
                for (Object claim : col) {
                    ClaimInfo info = toClaimInfo(claim);
                    if (info != null && info.worldName().equalsIgnoreCase(world.getName())) {
                        out.add(info);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public static boolean deleteClaim(long claimId) {
        Object ds = getDataStore();
        if (ds == null) return false;
        try {
            Method getClaim = ds.getClass().getMethod("getClaim", long.class);
            Object claim = getClaim.invoke(ds, claimId);
            if (claim == null) return false;
            Class<?> claimClass = Class.forName("me.ryanhamshire.GriefPrevention.Claim");
            try {
                Method del = ds.getClass().getMethod("deleteClaim", claimClass, boolean.class);
                del.invoke(ds, claim, true);
                return true;
            } catch (NoSuchMethodException e) {
                Method del = ds.getClass().getMethod("deleteClaim", claimClass);
                del.invoke(ds, claim);
                return true;
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean hasManageOrOwnerAccess(ClaimInfo claim, UUID playerId) {
        if (claim == null || playerId == null) return false;
        if (claim.ownerId() != null && claim.ownerId().equals(playerId)) return true;
        try {
            Object raw = claim.rawClaim();
            if (raw == null) return false;
            Field managersField = raw.getClass().getField("managers");
            Object mgrs = managersField.get(raw);
            if (mgrs instanceof Collection<?> col) {
                String uid = playerId.toString();
                for (Object entry : col) {
                    if (uid.equalsIgnoreCase(String.valueOf(entry))) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean isClaimedAnywhere(Location loc) {
        return getClaimAt(loc) != null;
    }

    private static ClaimInfo toClaimInfo(Object claim) {
        if (claim == null) return null;
        try {
            Object idObj = claim.getClass().getMethod("getID").invoke(claim);
            long id = idObj instanceof Number n ? n.longValue() : -1L;

            Field ownerField = claim.getClass().getField("ownerID");
            UUID ownerId = (UUID) ownerField.get(claim);

            Location lesser = (Location) claim.getClass().getMethod("getLesserBoundaryCorner").invoke(claim);
            Location greater = (Location) claim.getClass().getMethod("getGreaterBoundaryCorner").invoke(claim);
            if (lesser == null || greater == null || lesser.getWorld() == null) return null;

            String ownerName = "Server";
            if (ownerId != null) {
                var off = Bukkit.getOfflinePlayer(ownerId);
                if (off.getName() != null) ownerName = off.getName();
            } else {
                try {
                    Object n = claim.getClass().getMethod("getOwnerName").invoke(claim);
                    if (n != null) ownerName = n.toString();
                } catch (Throwable ignored) {}
            }

            boolean isAdmin = false;
            try {
                Object adm = claim.getClass().getMethod("isAdminClaim").invoke(claim);
                if (adm instanceof Boolean b) isAdmin = b;
            } catch (Throwable ignored) {}

            int minX = Math.min(lesser.getBlockX(), greater.getBlockX());
            int maxX = Math.max(lesser.getBlockX(), greater.getBlockX());
            int minZ = Math.min(lesser.getBlockZ(), greater.getBlockZ());
            int maxZ = Math.max(lesser.getBlockZ(), greater.getBlockZ());

            return new ClaimInfo(id, ownerId, ownerName, lesser.getWorld().getName(),
                    minX, minZ, maxX, maxZ, isAdmin, claim);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
