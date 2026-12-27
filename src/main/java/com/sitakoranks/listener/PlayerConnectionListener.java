package com.sitakoranks.listener;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.Rank;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.metadata.MetadataValue;

/**
 * Injects SitakoPermissible early at {@link PlayerLoginEvent} (before first-join kit listeners),
 * loads rank/coins/visuals on join, and cleans up on quit.
 */
public class PlayerConnectionListener implements Listener {

    private final SitakoRanksPlugin plugin;

    public PlayerConnectionListener(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onLogin(PlayerLoginEvent event) {
        Player player = event.getPlayer();
        plugin.getRankManager().loadOnlinePlayer(player);
        plugin.getCoinManager().loadOnlinePlayer(player.getUniqueId());
        plugin.getPermissionManager().applyPermissions(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoginMonitor(PlayerLoginEvent event) {
        if (event.getResult() != PlayerLoginEvent.Result.ALLOWED) {
            Player player = event.getPlayer();
            plugin.getPermissionManager().clearAttachment(player);
            plugin.getRankManager().unloadOnlinePlayer(player.getUniqueId());
            plugin.getCoinManager().unloadOnlinePlayer(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // Ensure rank & SitakoPermissible are always active even if another plugin skipped login flow
        plugin.getRankManager().loadOnlinePlayer(player);
        plugin.getCoinManager().loadOnlinePlayer(player.getUniqueId());
        plugin.getPermissionManager().applyPermissions(player);

        // Defer visual attachment by 1 tick so player world/client is fully initialized
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            plugin.getScoreboardAndTabManager().setupPlayer(player);
            plugin.getNametagManager().createOrRefresh(player);
        });

        // Seed Proxy Rank Sync Hub if this server already holds a non-default rank for the player
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && plugin.getProxySyncBridge() != null) {
                plugin.getProxySyncBridge().seedRankIfNonDefault(player);
            }
        }, 20L);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoinMessage(PlayerJoinEvent event) {
        if (!plugin.getConfig().getBoolean("join-quit.enabled", true)) {
            return;
        }
        Player player = event.getPlayer();
        if (isVanished(player)) {
            event.joinMessage(null);
            return;
        }
        Rank rank = plugin.getRankManager().getPlayerRank(player.getUniqueId());
        Component rankComp = plugin.getAnimationManager().getAnimatedRank(rank);
        String safeName = player.getName().replace("<", "\\<");
        if (!player.hasPlayedBefore()) {
            int uniqueCount = Math.max(1, Bukkit.getOfflinePlayers().length);
            String tpl = plugin.getConfig().getString(
                    "join-quit.first-join-message",
                    "<#00FF5A>\u2726</#00FF5A> <white>Welcome</white> <dark_gray>[</dark_gray><rank><dark_gray>]</dark_gray> <!bold><gray>{player}</gray></!bold> <gray>to</gray> <bold><gradient:#00FF5A:#FFD700>TakoMC Survival</gradient></bold><white>!</white> <dark_gray>(#{unique})</dark_gray>"
            );
            if (rank != null && rank.isCustomBadge()) {
                tpl = TextUtil.stripRankBrackets(tpl);
            }
            event.joinMessage(TextUtil.mm(
                    tpl.replace("{player}", safeName).replace("{unique}", String.valueOf(uniqueCount)),
                    TextUtil.rankTag(rankComp)
            ));
        } else {
            String tpl = plugin.getConfig().getString(
                    "join-quit.join-message",
                    "<dark_gray>[<#4ADE80>+</#4ADE80>]</dark_gray> <dark_gray>[</dark_gray><rank><dark_gray>]</dark_gray> <!bold><gray>{player}</gray></!bold>"
            );
            if (rank != null && rank.isCustomBadge()) {
                tpl = TextUtil.stripRankBrackets(tpl);
            }
            event.joinMessage(TextUtil.mm(
                    tpl.replace("{player}", safeName),
                    TextUtil.rankTag(rankComp)
            ));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuitMessage(PlayerQuitEvent event) {
        if (!plugin.getConfig().getBoolean("join-quit.enabled", true)) {
            return;
        }
        Player player = event.getPlayer();
        if (isVanished(player)) {
            event.quitMessage(null);
            return;
        }
        Rank rank = plugin.getRankManager().getPlayerRank(player.getUniqueId());
        Component rankComp = plugin.getAnimationManager().getAnimatedRank(rank);
        String safeName = player.getName().replace("<", "\\<");
        String tpl = plugin.getConfig().getString(
                "join-quit.quit-message",
                "<dark_gray>[<#F43F5E>-</#F43F5E>]</dark_gray> <dark_gray>[</dark_gray><rank><dark_gray>]</dark_gray> <!bold><gray>{player}</gray></!bold>"
        );
        if (rank != null && rank.isCustomBadge()) {
            tpl = TextUtil.stripRankBrackets(tpl);
        }
        event.quitMessage(TextUtil.mm(
                tpl.replace("{player}", safeName),
                TextUtil.rankTag(rankComp)
        ));
    }

    private static boolean isVanished(Player player) {
        for (MetadataValue meta : player.getMetadata("vanished")) {
            if (meta.asBoolean()) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        plugin.getNametagManager().removeNametag(player);
        plugin.getScoreboardAndTabManager().removePlayer(player);
        plugin.getPermissionManager().clearAttachment(player);
        plugin.getRankManager().unloadOnlinePlayer(player.getUniqueId());
        plugin.getCoinManager().unloadOnlinePlayer(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        plugin.getNametagManager().removeNametag(player);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                plugin.getNametagManager().createOrRefresh(player);
            }
        }, 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        plugin.getNametagManager().removeNametag(player);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                plugin.getNametagManager().createOrRefresh(player);
            }
        }, 2L);
    }
}
