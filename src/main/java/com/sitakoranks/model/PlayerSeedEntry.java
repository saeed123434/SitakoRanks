package com.sitakoranks.model;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Legacy player seed definition loaded from {@code players-seed.yml}.
 */
public final class PlayerSeedEntry {

    private final String seedKey;
    private final UUID uuid;
    private final String username;
    private final String rankId;
    private final long expiresAt;
    private final List<String> permissions;

    public PlayerSeedEntry(
            String seedKey,
            UUID uuid,
            String username,
            String rankId,
            long expiresAt,
            List<String> permissions
    ) {
        this.seedKey = seedKey.toLowerCase(Locale.ROOT);
        this.uuid = uuid;
        this.username = username;
        this.rankId = rankId.toLowerCase(Locale.ROOT);
        this.expiresAt = expiresAt;
        this.permissions = Collections.unmodifiableList(permissions);
    }

    public String getSeedKey() {
        return seedKey;
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getUsername() {
        return username;
    }

    public String getRankId() {
        return rankId;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public List<String> getPermissions() {
        return permissions;
    }
}
