package com.sitakoranks.permission;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.database.DatabaseManager;
import com.sitakoranks.model.Rank;
import com.sitakoranks.rank.RankManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Applies resolved rank + per-player permissions via {@link SitakoPermissible}
 * (true LuckPerms-grade dynamic wildcard &amp; negation evaluation), with automatic
 * Bukkit {@link PermissionAttachment} fallback if reflection is ever unavailable.
 */
public class PermissionManager {

    private final SitakoRanksPlugin plugin;
    private final DatabaseManager db;
    private final RankManager rankManager;

    private final Map<UUID, PermissionAttachment> fallbackAttachments = new ConcurrentHashMap<>();
    private final Map<UUID, PermissionResolver.ResolvedPermissionTable> activeTables = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Boolean>> customPermsCache = new ConcurrentHashMap<>();

    public PermissionManager(SitakoRanksPlugin plugin, DatabaseManager db, RankManager rankManager) {
        this.plugin = plugin;
        this.db = db;
        this.rankManager = rankManager;
    }

    public void invalidateCache(UUID uuid) {
        customPermsCache.remove(uuid);
    }

    public PermissionResolver.ResolvedPermissionTable buildTableFor(UUID uuid) {
        Map<String, Boolean> custom = customPermsCache.computeIfAbsent(uuid, db::loadPlayerPermissions);
        Rank primaryRank = rankManager.getPlayerRank(uuid);
        Rank suffixRank = rankManager.getPlayerSuffixRank(uuid);
        return PermissionResolver.buildTable(primaryRank, suffixRank, rankManager.getRanksMap(), custom);
    }

    public void applyPermissions(Player player) {
        UUID uuid = player.getUniqueId();
        PermissionResolver.ResolvedPermissionTable table = buildTableFor(uuid);
        activeTables.put(uuid, table);

        SitakoPermissible injected = SitakoPermissible.injectOrUpdate(player, table, plugin.getLogger());
        if (injected == null) {
            // Fallback path if reflection failed on an unusual server fork
            applyFallbackAttachment(player, table);
        } else {
            // Remove any leftover fallback attachment if previously created
            PermissionAttachment old = fallbackAttachments.remove(uuid);
            if (old != null) {
                try {
                    player.removeAttachment(old);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        player.recalculatePermissions();
        if (player.isOnline()) {
            player.updateCommands();
        }
    }

    private void applyFallbackAttachment(Player player, PermissionResolver.ResolvedPermissionTable table) {
        UUID uuid = player.getUniqueId();
        PermissionAttachment old = fallbackAttachments.remove(uuid);
        if (old != null) {
            try {
                player.removeAttachment(old);
            } catch (IllegalArgumentException ignored) {
            }
        }
        Set<String> known = collectServerKnownNodes();
        PermissionAttachment attachment = player.addAttachment(plugin);
        for (Map.Entry<String, Boolean> e : table.flattenEffectiveNodes().entrySet()) {
            if (!PermissionResolver.isWildcard(e.getKey()) || e.getKey().equals("*")) {
                attachment.setPermission(e.getKey(), Boolean.TRUE.equals(e.getValue()));
            }
        }
        for (String node : known) {
            Boolean val = table.evaluate(node);
            if (val != null) {
                attachment.setPermission(node, val);
            }
        }
        fallbackAttachments.put(uuid, attachment);
    }

    public void clearAttachment(Player player) {
        UUID uuid = player.getUniqueId();
        SitakoPermissible.uninject(player, plugin.getLogger());
        PermissionAttachment old = fallbackAttachments.remove(uuid);
        if (old != null) {
            try {
                player.removeAttachment(old);
            } catch (IllegalArgumentException ignored) {
            }
        }
        activeTables.remove(uuid);
        customPermsCache.remove(uuid);
    }

    public void cleanupAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            clearAttachment(player);
        }
        fallbackAttachments.clear();
        activeTables.clear();
        customPermsCache.clear();
    }

    public void refreshAllOnline() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            applyPermissions(player);
        }
    }

    public Boolean evaluatePermission(UUID uuid, String node) {
        PermissionResolver.ResolvedPermissionTable table = activeTables.get(uuid);
        if (table == null) {
            table = buildTableFor(uuid);
        }
        return table.evaluate(node);
    }

    public PermissionResolver.MatchResult explainPermission(UUID uuid, String node) {
        PermissionResolver.ResolvedPermissionTable table = activeTables.get(uuid);
        if (table == null) {
            table = buildTableFor(uuid);
        }
        return table.evaluateWithSource(node);
    }

    private Set<String> collectServerKnownNodes() {
        Set<String> known = new HashSet<>();
        for (Permission perm : Bukkit.getPluginManager().getPermissions()) {
            if (perm != null && perm.getName() != null) {
                known.add(perm.getName().toLowerCase(Locale.ROOT));
            }
        }
        known.addAll(PermissionResolver.collectKnownNodes(rankManager.getAllRanks(), null));
        return known;
    }

    // -------------------------------------------------------------------------
    // Per-Player Custom Permissions (/pperm)
    // -------------------------------------------------------------------------

    public Map<String, Boolean> getCustomPermissions(UUID uuid) {
        Map<String, Boolean> cached = customPermsCache.get(uuid);
        if (cached != null) {
            return Collections.unmodifiableMap(new LinkedHashMap<>(cached));
        }
        return db.loadPlayerPermissions(uuid);
    }

    public void addCustomPermission(UUID uuid, String rawNode) {
        PermissionResolver.ParsedRule rule = PermissionResolver.normalizeRawNode(rawNode);
        if (rule.node().isEmpty()) {
            return;
        }
        db.setPlayerPermissionAsync(uuid, rule.node(), rule.value());
        Map<String, Boolean> cached = customPermsCache.get(uuid);
        if (cached != null) {
            cached.put(rule.node(), rule.value());
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            applyPermissions(online);
        }
    }

    public boolean removeCustomPermission(UUID uuid, String rawNode) {
        PermissionResolver.ParsedRule rule = PermissionResolver.normalizeRawNode(rawNode);
        if (rule.node().isEmpty()) {
            return false;
        }
        Map<String, Boolean> current = getCustomPermissions(uuid);
        if (!current.containsKey(rule.node())) {
            return false;
        }
        db.removePlayerPermissionAsync(uuid, rule.node());
        Map<String, Boolean> cached = customPermsCache.get(uuid);
        if (cached != null) {
            cached.remove(rule.node());
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            applyPermissions(online);
        }
        return true;
    }

    public void clearCustomPermissions(UUID uuid) {
        db.clearPlayerPermissionsAsync(uuid);
        Map<String, Boolean> cached = customPermsCache.get(uuid);
        if (cached != null) {
            cached.clear();
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            applyPermissions(online);
        }
    }
}
