package com.sitakoranks.listener;

import com.sitakoranks.SitakoRanksPlugin;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Resets Paper 1.20.1's {@code PlayerConnection.lastChatTimeStamp} ({@code AtomicReference<Instant>})
 * to {@link Instant#EPOCH} so players whose PC clock or timezone is behind the server clock
 * are never silently dropped with "sent out-of-order chat" errors on offline/proxy servers.
 */
public final class ChatTimestampGuard implements Listener {

    private final SitakoRanksPlugin plugin;

    private volatile boolean resolved;
    private volatile boolean supported;
    private Method craftPlayerGetHandle;
    private Field connectionField;
    private Field lastChatTimestampField;

    public ChatTimestampGuard(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::resetAllOnline, 10L, 10L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> resetTimestamp(player));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        resetTimestamp(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChat(AsyncChatEvent event) {
        resetTimestamp(event.getPlayer());
    }

    private void resetAllOnline() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            resetTimestamp(player);
        }
    }

    @SuppressWarnings("unchecked")
    public void resetTimestamp(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        try {
            if (!resolved) {
                resolveHandles(player);
            }
            if (!supported) {
                return;
            }
            Object nmsPlayer = craftPlayerGetHandle.invoke(player);
            if (nmsPlayer == null) return;
            Object conn = connectionField.get(nmsPlayer);
            if (conn == null) return;
            Object ref = lastChatTimestampField.get(conn);
            if (ref instanceof AtomicReference<?> ar) {
                ((AtomicReference<Instant>) ar).set(Instant.EPOCH);
            }
        } catch (Throwable ignored) {
        }
    }

    private synchronized void resolveHandles(Player sample) {
        if (resolved) return;
        resolved = true;
        try {
            Method getHandle = sample.getClass().getMethod("getHandle");
            Object nmsPlayer = getHandle.invoke(sample);
            if (nmsPlayer == null) return;

            Field connField = null;
            Object connObj = null;
            for (Field f : nmsPlayer.getClass().getFields()) {
                String n = f.getType().getSimpleName();
                if (n.contains("PlayerConnection") || n.contains("ServerGamePacketListenerImpl")) {
                    f.setAccessible(true);
                    Object val = f.get(nmsPlayer);
                    if (val != null) {
                        connField = f;
                        connObj = val;
                        break;
                    }
                }
            }
            if (connField == null || connObj == null) return;

            Field tsField = null;
            for (Class<?> c = connObj.getClass(); c != null && tsField == null; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (f.getType().equals(AtomicReference.class)) {
                        f.setAccessible(true);
                        Object v = f.get(connObj);
                        if (v instanceof AtomicReference<?> ar && ar.get() instanceof Instant) {
                            tsField = f;
                            break;
                        }
                    }
                }
            }
            if (tsField == null) return;

            this.craftPlayerGetHandle = getHandle;
            this.connectionField = connField;
            this.lastChatTimestampField = tsField;
            this.supported = true;
            plugin.getLogger().info("ChatTimestampGuard hooked (" + connObj.getClass().getSimpleName() + "." + tsField.getName() + ") - timezone-safe chat active!");
        } catch (Throwable t) {
            this.supported = false;
        }
    }
}
