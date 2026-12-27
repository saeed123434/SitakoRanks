package com.sitakoranks.coin;

import com.sitakoranks.database.DatabaseManager;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Online & offline coin balance manager backed by SQLite for /store and /coins.
 */
public class CoinManager {

    private final DatabaseManager db;
    private final Map<UUID, Long> cache = new ConcurrentHashMap<>();

    public CoinManager(DatabaseManager db) {
        this.db = db;
    }

    public void loadOnlinePlayer(UUID uuid) {
        cache.put(uuid, db.loadCoins(uuid));
    }

    public void unloadOnlinePlayer(UUID uuid) {
        cache.remove(uuid);
    }

    public long getCoins(UUID uuid) {
        Long cached = cache.get(uuid);
        if (cached != null) {
            return cached;
        }
        return db.loadCoins(uuid);
    }

    public void setCoins(UUID uuid, long amount) {
        long clamped = Math.max(0L, amount);
        if (cache.containsKey(uuid)) {
            cache.put(uuid, clamped);
        }
        db.saveCoinsAsync(uuid, clamped);
    }

    public long addCoins(UUID uuid, long delta) {
        long next = Math.max(0L, getCoins(uuid) + delta);
        setCoins(uuid, next);
        return next;
    }

    public boolean takeCoins(UUID uuid, long amount) {
        if (amount <= 0L) {
            return true;
        }
        long current = getCoins(uuid);
        if (current < amount) {
            return false;
        }
        setCoins(uuid, current - amount);
        return true;
    }

    public void resetCoins(UUID uuid) {
        setCoins(uuid, 0L);
    }
}
