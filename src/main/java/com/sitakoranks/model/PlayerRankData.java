package com.sitakoranks.model;

import java.util.UUID;

/**
 * Stored rank assignment for a player (permanent or temporary).
 */
public final class PlayerRankData {

    private final UUID uuid;
    private final String rankId;
    private final long expiresAt; // 0 or negative = permanent

    public PlayerRankData(UUID uuid, String rankId, long expiresAt) {
        this.uuid = uuid;
        this.rankId = rankId;
        this.expiresAt = expiresAt;
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getRankId() {
        return rankId;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public boolean isPermanent() {
        return expiresAt <= 0L;
    }

    public boolean isExpired(long nowMillis) {
        return expiresAt > 0L && nowMillis >= expiresAt;
    }

    public boolean isExpired() {
        return isExpired(System.currentTimeMillis());
    }
}
