package com.sitakoranks.hook;

import com.sitakoranks.SitakoRanksPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-compile-dependency hook that detects what plot, GriefPrevention claim,
 * or WorldGuard region a player is currently standing in for the sidebar scoreboard.
 * Results are cached briefly per-player (500ms) so frequent scoreboard animations cost zero CPU.
 */
public class PlotHook {

    private static final long CACHE_TTL_MS = 2000L;
    private static final long OWNER_NAME_TTL_MS = 600_000L;

    private final SitakoRanksPlugin plugin;
    private final Map<UUID, CachedPlot> cache = new ConcurrentHashMap<>();
    private final Map<UUID, CachedPlot> ownerNameCache = new ConcurrentHashMap<>();

    // Reflection handles (initialized lazily/safely)
    private boolean gpChecked = false;
    private Object gpDataStore = null;
    private Method gpGetClaimAt = null;
    private Method gpIsAdminClaim = null;
    private Method gpGetOwnerName = null;
    private Field gpOwnerIdField = null;

    private boolean wgChecked = false;
    private Object wgRegionContainer = null;
    private Method wgCreateQuery = null;
    private Method wgAdaptLocation = null;

    private boolean psChecked = false;
    private Method psLocationAt = null;
    private Method psGetPlot = null;

    public PlotHook(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    public String getFormattedPlot(Player player) {
        if (player == null || !player.isOnline()) {
            return "<gray>Wilderness</gray>";
        }
        long now = System.currentTimeMillis();
        CachedPlot existing = cache.get(player.getUniqueId());
        if (existing != null && (now - existing.timestampMs) < CACHE_TTL_MS) {
            return existing.value;
        }
        String resolved = resolvePlotMiniMessage(player);
        cache.put(player.getUniqueId(), new CachedPlot(resolved, now));
        return resolved;
    }

    public void invalidate(UUID uuid) {
        if (uuid != null) {
            cache.remove(uuid);
        }
    }

    public void clearCache() {
        cache.clear();
    }

    private String resolvePlotMiniMessage(Player player) {
        Location loc = player.getLocation();
        if (loc == null || loc.getWorld() == null) {
            return "<gray>Wilderness</gray>";
        }

        // 1. PlotSquared (if present)
        String psResult = queryPlotSquared(player, loc);
        if (psResult != null) {
            return psResult;
        }

        // 2. GriefPrevention Claim (primary survival plot/claim system)
        String gpResult = queryGriefPrevention(player, loc);
        if (gpResult != null) {
            return gpResult;
        }

        // 3. WorldGuard Named Region
        String wgResult = queryWorldGuardRegion(loc);
        if (wgResult != null) {
            return formatRegionName(wgResult);
        }

        // 4. World-name friendly fallback
        World world = loc.getWorld();
        String wName = world.getName().toLowerCase(Locale.ROOT);
        if (wName.equals("spawn") || wName.contains("lobby") || wName.contains("hub")) {
            return "<gold>Spawn</gold>";
        }
        if (wName.contains("mine")) {
            return "<aqua>Mines</aqua>";
        }
        if (world.getEnvironment() == World.Environment.NETHER) {
            return "<red>Nether</red>";
        }
        if (world.getEnvironment() == World.Environment.THE_END) {
            return "<light_purple>The End</light_purple>";
        }
        return "<gray>Wilderness</gray>";
    }

    private String queryGriefPrevention(Player player, Location loc) {
        initGriefPrevention();
        if (gpDataStore == null || gpGetClaimAt == null) {
            return null;
        }
        try {
            Object claim = gpGetClaimAt.invoke(gpDataStore, loc, true, null);
            if (claim == null) {
                return null;
            }
            boolean isAdmin = gpIsAdminClaim != null && Boolean.TRUE.equals(gpIsAdminClaim.invoke(claim));
            if (isAdmin) {
                String wgRegion = queryWorldGuardRegion(loc);
                if (wgRegion != null) {
                    return formatRegionName(wgRegion);
                }
                return "<gold>Admin Claim</gold>";
            }
            UUID ownerId = null;
            if (gpOwnerIdField != null) {
                Object rawId = gpOwnerIdField.get(claim);
                if (rawId instanceof UUID u) {
                    ownerId = u;
                }
            }
            if (ownerId != null && ownerId.equals(player.getUniqueId())) {
                return "<green>Your Plot</green>";
            }
            String ownerName = resolveCachedOwnerName(ownerId, claim);
            if (ownerName == null || ownerName.isBlank() || "null".equalsIgnoreCase(ownerName) || "someone".equalsIgnoreCase(ownerName)) {
                return "<yellow>Claimed</yellow>";
            }
            if (ownerName.length() > 14) {
                ownerName = ownerName.substring(0, 14);
            }
            return "<yellow>" + sanitize(ownerName) + "</yellow>";
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String resolveCachedOwnerName(UUID ownerId, Object claim) throws Exception {
        if (ownerId != null) {
            long now = System.currentTimeMillis();
            CachedPlot cached = ownerNameCache.get(ownerId);
            if (cached != null && (now - cached.timestampMs) < OWNER_NAME_TTL_MS) {
                return cached.value;
            }
            String lookedUp = gpGetOwnerName != null ? String.valueOf(gpGetOwnerName.invoke(claim)) : null;
            ownerNameCache.put(ownerId, new CachedPlot(lookedUp != null ? lookedUp : "", now));
            return lookedUp;
        }
        return gpGetOwnerName != null ? String.valueOf(gpGetOwnerName.invoke(claim)) : null;
    }

    private void initGriefPrevention() {
        if (gpChecked) {
            return;
        }
        gpChecked = true;
        Plugin gp = Bukkit.getPluginManager().getPlugin("GriefPrevention");
        if (gp == null || !gp.isEnabled()) {
            return;
        }
        try {
            Class<?> gpClass = Class.forName("me.ryanhamshire.GriefPrevention.GriefPrevention");
            Object instance = gpClass.getField("instance").get(null);
            if (instance == null) {
                return;
            }
            Object dataStore = gpClass.getField("dataStore").get(instance);
            if (dataStore == null) {
                return;
            }
            Class<?> claimClass = Class.forName("me.ryanhamshire.GriefPrevention.Claim");
            gpGetClaimAt = dataStore.getClass().getMethod("getClaimAt", Location.class, boolean.class, claimClass);
            gpIsAdminClaim = claimClass.getMethod("isAdminClaim");
            gpGetOwnerName = claimClass.getMethod("getOwnerName");
            try {
                gpOwnerIdField = claimClass.getField("ownerID");
            } catch (NoSuchFieldException ignored) {
                gpOwnerIdField = null;
            }
            gpDataStore = dataStore;
        } catch (Throwable ignored) {
            gpDataStore = null;
        }
    }

    private String queryWorldGuardRegion(Location loc) {
        initWorldGuard();
        if (wgRegionContainer == null || wgCreateQuery == null || wgAdaptLocation == null) {
            return null;
        }
        try {
            Object weLoc = wgAdaptLocation.invoke(null, loc);
            Object query = wgCreateQuery.invoke(wgRegionContainer);
            Method getApplicable = query.getClass().getMethod("getApplicableRegions", weLoc.getClass());
            Object applicable = getApplicable.invoke(query, weLoc);
            if (applicable == null) {
                return null;
            }
            Method getRegions = applicable.getClass().getMethod("getRegions");
            Object rawRegions = getRegions.invoke(applicable);
            if (!(rawRegions instanceof Collection<?> regions) || regions.isEmpty()) {
                return null;
            }
            String bestId = null;
            int bestPriority = Integer.MIN_VALUE;
            for (Object region : regions) {
                String id = String.valueOf(region.getClass().getMethod("getId").invoke(region));
                if (id == null || id.equalsIgnoreCase("__global__")) {
                    continue;
                }
                int priority = 0;
                try {
                    Object pr = region.getClass().getMethod("getPriority").invoke(region);
                    if (pr instanceof Integer pInt) {
                        priority = pInt;
                    }
                } catch (Throwable ignored) {
                }
                if (bestId == null || priority > bestPriority) {
                    bestId = id;
                    bestPriority = priority;
                }
            }
            return bestId;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void initWorldGuard() {
        if (wgChecked) {
            return;
        }
        wgChecked = true;
        Plugin wg = Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null || !wg.isEnabled()) {
            return;
        }
        try {
            Class<?> wgClass = Class.forName("com.sk89q.worldguard.WorldGuard");
            Object wgInstance = wgClass.getMethod("getInstance").invoke(null);
            Object platform = wgInstance.getClass().getMethod("getPlatform").invoke(wgInstance);
            Object container = platform.getClass().getMethod("getRegionContainer").invoke(platform);
            Class<?> bukkitAdapter = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
            wgAdaptLocation = bukkitAdapter.getMethod("adapt", Location.class);
            wgCreateQuery = container.getClass().getMethod("createQuery");
            wgRegionContainer = container;
        } catch (Throwable ignored) {
            wgRegionContainer = null;
        }
    }

    private String queryPlotSquared(Player player, Location loc) {
        initPlotSquared();
        if (psLocationAt == null || psGetPlot == null) {
            return null;
        }
        try {
            Object psLoc = psLocationAt.invoke(null, loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
            if (psLoc == null) {
                return null;
            }
            Object plot = psGetPlot.invoke(psLoc);
            if (plot == null) {
                return null;
            }
            Object ownerObj = plot.getClass().getMethod("getOwnerAbs").invoke(plot);
            if (ownerObj instanceof UUID ownerUuid) {
                if (ownerUuid.equals(player.getUniqueId())) {
                    return "<green>Your Plot</green>";
                }
                String name = Bukkit.getOfflinePlayer(ownerUuid).getName();
                if (name != null && !name.isBlank()) {
                    return "<yellow>" + sanitize(name) + "</yellow>";
                }
            }
            Object idObj = plot.getClass().getMethod("getId").invoke(plot);
            return idObj != null ? "<aqua>Plot " + sanitize(idObj.toString()) + "</aqua>" : "<yellow>Plot</yellow>";
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void initPlotSquared() {
        if (psChecked) {
            return;
        }
        psChecked = true;
        Plugin ps = Bukkit.getPluginManager().getPlugin("PlotSquared");
        if (ps == null || !ps.isEnabled()) {
            return;
        }
        try {
            Class<?> psLocClass = Class.forName("com.plotsquared.core.location.Location");
            psLocationAt = psLocClass.getMethod("at", String.class, int.class, int.class, int.class);
            psGetPlot = psLocClass.getMethod("getPlot");
        } catch (Throwable ignored) {
            psLocationAt = null;
        }
    }

    private static String formatRegionName(String rawId) {
        String lower = rawId.toLowerCase(Locale.ROOT);
        String pretty = capitalizeWords(rawId.replace('_', ' ').replace('-', ' '));
        if (pretty.length() > 16) {
            pretty = pretty.substring(0, 16);
        }
        if (lower.contains("pvp") || lower.contains("arena") || lower.contains("warzone")) {
            return "<red>" + sanitize(pretty) + "</red>";
        }
        if (lower.contains("spawn") || lower.contains("safe") || lower.contains("lobby")) {
            return "<gold>" + sanitize(pretty) + "</gold>";
        }
        if (lower.contains("mine") || lower.contains("shop") || lower.contains("crate")) {
            return "<aqua>" + sanitize(pretty) + "</aqua>";
        }
        return "<green>" + sanitize(pretty) + "</green>";
    }

    private static String capitalizeWords(String input) {
        String[] parts = input.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0)));
            if (p.length() > 1) {
                sb.append(p.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.toString();
    }

    private static String sanitize(String s) {
        return s.replace("<", "").replace(">", "");
    }

    private static final class CachedPlot {
        final String value;
        final long timestampMs;

        CachedPlot(String value, long timestampMs) {
            this.value = value;
            this.timestampMs = timestampMs;
        }
    }
}
