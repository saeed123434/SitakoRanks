package com.sitakoranks.sync;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.PlayerRankData;
import com.sitakoranks.model.Rank;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Collection;
import java.util.UUID;

/**
 * Real-time Velocity/BungeeCord sync bridge over {@code sitako:sync}:
 * 1. Receives live NETWORK_STATS (Global, Lobby, Survival, Event online status & counts).
 * 2. Sends & receives RANK_UPDATE / RANK_SEED packets so /rank changes sync seamlessly across Lobby, Survival & Events.
 */
public final class ProxySyncBridge implements PluginMessageListener {

    public static final String CHANNEL = "sitako:sync";
    private static final String MSG_NETWORK_STATS = "NETWORK_STATS";
    private static final String MSG_RANK_UPDATE = "RANK_UPDATE";
    private static final String MSG_RANK_SEED = "RANK_SEED";

    private final SitakoRanksPlugin plugin;

    private volatile boolean receivedStats = false;
    private volatile int globalOnline = 0;
    private volatile boolean lobbyOnline = true;
    private volatile int lobbyCount = 0;
    private volatile boolean survivalOnline = false;
    private volatile int survivalCount = 0;
    private volatile boolean eventOnline = false;
    private volatile int eventCount = 0;

    public ProxySyncBridge(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        Bukkit.getMessenger().registerIncomingPluginChannel(plugin, CHANNEL, this);
        Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
    }

    public void unregister() {
        Bukkit.getMessenger().unregisterIncomingPluginChannel(plugin, CHANNEL, this);
        Bukkit.getMessenger().unregisterOutgoingPluginChannel(plugin, CHANNEL);
    }

    public int getGlobalOnline(int localFallback) {
        return receivedStats ? Math.max(localFallback, globalOnline) : localFallback;
    }

    public boolean isLobbyOnline() {
        return !receivedStats || lobbyOnline;
    }

    public int getLobbyCount(int localFallback) {
        return receivedStats ? lobbyCount : localFallback;
    }

    public boolean isSurvivalOnline() {
        return survivalOnline;
    }

    public int getSurvivalCount() {
        return survivalOnline ? survivalCount : 0;
    }

    public boolean isEventOnline() {
        return eventOnline;
    }

    public int getEventCount() {
        return eventOnline ? eventCount : 0;
    }

    public void broadcastRankUpdate(UUID uuid, String name) {
        sendRankPacket(MSG_RANK_UPDATE, uuid, name, null);
    }

    public void seedRankIfNonDefault(Player player) {
        if (player == null || !player.isOnline()) return;
        Rank primary = plugin.getRankManager().getPlayerRank(player.getUniqueId());
        Rank suffix = plugin.getRankManager().getPlayerSuffixRank(player.getUniqueId());
        if (primary.isDefaultRank() && suffix == null) return;
        sendRankPacket(MSG_RANK_SEED, player.getUniqueId(), player.getName(), player);
    }

    private void sendRankPacket(String type, UUID uuid, String name, Player preferredCarrier) {
        if (uuid == null) return;
        Player carrier = preferredCarrier != null && preferredCarrier.isOnline() ? preferredCarrier : pickOnlineCarrier();
        if (carrier == null) return;

        PlayerRankData primaryData = plugin.getRankManager().getPlayerRankData(uuid);
        PlayerRankData suffixData = plugin.getRankManager().getPlayerSuffixRankData(uuid);
        String primaryId = primaryData != null ? primaryData.getRankId() : "default";
        long primaryExp = primaryData != null ? primaryData.getExpiresAt() : 0L;
        String suffixId = suffixData != null ? suffixData.getRankId() : "";
        long suffixExp = suffixData != null ? suffixData.getExpiresAt() : 0L;

        ByteArrayOutputStream baos = new ByteArrayOutputStream(128);
        try (DataOutputStream out = new DataOutputStream(baos)) {
            out.writeUTF(type);
            out.writeUTF(uuid.toString());
            out.writeUTF(name != null ? name : "");
            out.writeUTF(primaryId != null && !primaryId.isBlank() ? primaryId : "default");
            out.writeLong(primaryExp);
            out.writeUTF(suffixId != null ? suffixId : "");
            out.writeLong(suffixExp);
            out.writeLong(System.currentTimeMillis());
            carrier.sendPluginMessage(plugin, CHANNEL, baos.toByteArray());
        } catch (IOException ignored) {
        }
    }

    private static Player pickOnlineCarrier() {
        Collection<? extends Player> players = Bukkit.getOnlinePlayers();
        return players.isEmpty() ? null : players.iterator().next();
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!CHANNEL.equals(channel) || message == null || message.length == 0) return;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            String type = in.readUTF();
            if (MSG_NETWORK_STATS.equals(type)) {
                this.globalOnline = Math.max(0, in.readInt());
                this.lobbyOnline = in.readBoolean();
                this.lobbyCount = Math.max(0, in.readInt());
                this.survivalOnline = in.readBoolean();
                this.survivalCount = Math.max(0, in.readInt());
                this.eventOnline = in.readBoolean();
                this.eventCount = Math.max(0, in.readInt());
                this.receivedStats = true;
            } else if (MSG_RANK_UPDATE.equals(type)) {
                UUID uuid = UUID.fromString(in.readUTF());
                String name = in.readUTF();
                String primaryId = in.readUTF();
                long primaryExp = in.readLong();
                String suffixId = in.readUTF();
                long suffixExp = in.readLong();
                in.readLong(); // updatedAt
                Bukkit.getScheduler().runTask(plugin, () ->
                        plugin.getRankManager().applySyncedRank(uuid, name, primaryId, primaryExp, suffixId, suffixExp));
            }
        } catch (Throwable ignored) {
        }
    }
}
