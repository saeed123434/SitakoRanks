package com.sitakoranks.hook;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.Rank;
import com.sitakoranks.permission.PermissionResolver;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Vault {@link Permission} provider backed by SitakoRanks so ShopGUIPlus, AuctionMaster,
 * PlayerKits, DeluxeMenus, EssentialsX, Jobs, and CommandWhitelist receive accurate ranks &amp; permissions.
 */
public class SitakoVaultPermission extends Permission {

    private final SitakoRanksPlugin sitako;

    public SitakoVaultPermission(SitakoRanksPlugin plugin) {
        this.sitako = plugin;
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "SitakoRanks";
    }

    @Override
    public boolean isEnabled() {
        return sitako.isEnabled();
    }

    @Override
    public boolean hasSuperPermsCompat() {
        return true;
    }

    @Override
    public boolean hasGroupSupport() {
        return true;
    }

    @Override
    public boolean playerHas(String world, OfflinePlayer player, String permission) {
        if (player == null || permission == null) {
            return false;
        }
        Player online = player.getPlayer();
        if (online != null) {
            return online.hasPermission(permission);
        }
        Boolean eval = sitako.getPermissionManager().evaluatePermission(player.getUniqueId(), permission);
        return Boolean.TRUE.equals(eval);
    }

    @Override
    public boolean playerHas(String world, String player, String permission) {
        return playerHas(world, resolveOffline(player), permission);
    }

    @Override
    public boolean playerAdd(String world, OfflinePlayer player, String permission) {
        if (player == null || permission == null) {
            return false;
        }
        sitako.getPermissionManager().addCustomPermission(player.getUniqueId(), permission);
        return true;
    }

    @Override
    public boolean playerAdd(String world, String player, String permission) {
        return playerAdd(world, resolveOffline(player), permission);
    }

    @Override
    public boolean playerRemove(String world, OfflinePlayer player, String permission) {
        if (player == null || permission == null) {
            return false;
        }
        return sitako.getPermissionManager().removeCustomPermission(player.getUniqueId(), permission);
    }

    @Override
    public boolean playerRemove(String world, String player, String permission) {
        return playerRemove(world, resolveOffline(player), permission);
    }

    @Override
    public boolean groupHas(String world, String group, String permission) {
        Rank rank = sitako.getRankManager().getRank(group);
        if (rank == null || permission == null) {
            return false;
        }
        PermissionResolver.ResolvedPermissionTable table =
                PermissionResolver.buildTable(rank, sitako.getRankManager().getRanksMap(), null);
        return Boolean.TRUE.equals(table.evaluate(permission));
    }

    @Override
    public boolean groupAdd(String world, String group, String permission) {
        return false;
    }

    @Override
    public boolean groupRemove(String world, String group, String permission) {
        return false;
    }

    @Override
    public boolean playerInGroup(String world, OfflinePlayer player, String group) {
        if (player == null || group == null) {
            return false;
        }
        Rank target = sitako.getRankManager().getRank(group);
        if (target == null) {
            return false;
        }
        Rank current = sitako.getRankManager().getPlayerRank(player.getUniqueId());
        String targetId = target.getId().toLowerCase(Locale.ROOT);
        for (Rank r : PermissionResolver.buildInheritanceChain(current, sitako.getRankManager().getRanksMap())) {
            if (r.getId().equalsIgnoreCase(targetId)) {
                return true;
            }
        }
        Rank suffix = sitako.getRankManager().getPlayerSuffixRank(player.getUniqueId());
        if (suffix != null) {
            for (Rank r : PermissionResolver.buildInheritanceChain(suffix, sitako.getRankManager().getRanksMap())) {
                if (r.getId().equalsIgnoreCase(targetId)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean playerInGroup(String world, String player, String group) {
        return playerInGroup(world, resolveOffline(player), group);
    }

    @Override
    public boolean playerAddGroup(String world, OfflinePlayer player, String group) {
        if (player == null || group == null) {
            return false;
        }
        Rank rank = sitako.getRankManager().getRank(group);
        if (rank == null) {
            return false;
        }
        sitako.getRankManager().setRank(player.getUniqueId(), player.getName(), rank, 0L);
        return true;
    }

    @Override
    public boolean playerAddGroup(String world, String player, String group) {
        return playerAddGroup(world, resolveOffline(player), group);
    }

    @Override
    public boolean playerRemoveGroup(String world, OfflinePlayer player, String group) {
        if (player == null || group == null) {
            return false;
        }
        Rank current = sitako.getRankManager().getPlayerRank(player.getUniqueId());
        Rank target = sitako.getRankManager().getRank(group);
        if (target != null && current.getId().equalsIgnoreCase(target.getId())) {
            sitako.getRankManager().resetRank(player.getUniqueId(), player.getName());
            return true;
        }
        return false;
    }

    @Override
    public boolean playerRemoveGroup(String world, String player, String group) {
        return playerRemoveGroup(world, resolveOffline(player), group);
    }

    @Override
    public String[] getPlayerGroups(String world, OfflinePlayer player) {
        if (player == null) {
            return new String[0];
        }
        Rank current = sitako.getRankManager().getPlayerRank(player.getUniqueId());
        List<Rank> chain = PermissionResolver.buildInheritanceChain(current, sitako.getRankManager().getRanksMap());
        List<String> ids = new ArrayList<>(chain.size() + 4);
        for (int i = chain.size() - 1; i >= 0; i--) {
            ids.add(chain.get(i).getId());
        }
        Rank suffix = sitako.getRankManager().getPlayerSuffixRank(player.getUniqueId());
        if (suffix != null) {
            List<Rank> sChain = PermissionResolver.buildInheritanceChain(suffix, sitako.getRankManager().getRanksMap());
            for (int i = sChain.size() - 1; i >= 0; i--) {
                String sid = sChain.get(i).getId();
                if (!ids.contains(sid)) {
                    ids.add(sid);
                }
            }
        }
        return ids.toArray(new String[0]);
    }

    @Override
    public String[] getPlayerGroups(String world, String player) {
        return getPlayerGroups(world, resolveOffline(player));
    }

    @Override
    public String getPrimaryGroup(String world, OfflinePlayer player) {
        if (player == null) {
            return sitako.getRankManager().getDefaultRank().getId();
        }
        return sitako.getRankManager().getPlayerRank(player.getUniqueId()).getId();
    }

    @Override
    public String getPrimaryGroup(String world, String player) {
        return getPrimaryGroup(world, resolveOffline(player));
    }

    @Override
    public String[] getGroups() {
        List<Rank> sorted = sitako.getRankManager().getRanksSortedByWeightDesc();
        String[] out = new String[sorted.size()];
        for (int i = 0; i < sorted.size(); i++) {
            out[i] = sorted.get(i).getId();
        }
        return out;
    }

    private static OfflinePlayer resolveOffline(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        return cached != null ? cached : Bukkit.getOfflinePlayer(name);
    }
}
