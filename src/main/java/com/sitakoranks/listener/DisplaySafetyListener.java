package com.sitakoranks.listener;

import com.sitakoranks.SitakoRanksPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.ChunkLoadEvent;

/**
 * Ensures above-head {@code TextDisplay} nametags follow teleports cleanly and never leak as orphaned entities.
 */
public class DisplaySafetyListener implements Listener {

    private final SitakoRanksPlugin plugin;

    public DisplaySafetyListener(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (event.getTo() == null || event.getFrom() == null || event.getTo().getWorld() == null) {
            return;
        }
        boolean crossWorld = !event.getTo().getWorld().equals(event.getFrom().getWorld());
        boolean longTeleport = crossWorld || event.getFrom().distanceSquared(event.getTo()) > 16.0 * 16.0;
        if (!longTeleport) {
            return;
        }
        Player player = event.getPlayer();
        plugin.getNametagManager().syncAfterTeleport(player, event.getTo());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                plugin.getNametagManager().createOrRefresh(player);
            }
        }, 3L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        plugin.getNametagManager().removeNametag(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        plugin.getNametagManager().sweepOrphansInEntities(event.getChunk().getEntities());
    }
}
