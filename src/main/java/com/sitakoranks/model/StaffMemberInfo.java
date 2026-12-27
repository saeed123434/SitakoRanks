package com.sitakoranks.model;

import java.util.UUID;

/**
 * Snapshot of a staff member (online or offline) for /stafflist.
 */
public final class StaffMemberInfo {

    private final UUID uuid;
    private final String name;
    private final Rank rank;
    private final long expiresAt;
    private final boolean online;

    public StaffMemberInfo(UUID uuid, String name, Rank rank, long expiresAt, boolean online) {
        this.uuid = uuid;
        this.name = name;
        this.rank = rank;
        this.expiresAt = expiresAt;
        this.online = online;
    }

    public UUID getUuid() {
        return uuid;
    }

    public String getName() {
        return name;
    }

    public Rank getRank() {
        return rank;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public boolean isOnline() {
        return online;
    }
}
