package com.sitakoranks.database;

import com.sitakoranks.model.PlayerRankData;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * SQLite persistence manager (WAL mode, single-threaded async writes, clean empty schema on first run).
 */
public class DatabaseManager {

    private final File dbFile;
    private final Logger logger;
    private final ExecutorService writerExecutor;
    private final Object lock = new Object();
    private Connection connection;

    public DatabaseManager(File dbFile, Logger logger) {
        this.dbFile = dbFile;
        this.logger = logger != null ? logger : Logger.getLogger("SitakoRanks");
        this.writerExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "SitakoRanks-DB");
            t.setDaemon(true);
            return t;
        });
    }

    public void init() throws SQLException {
        File parent = dbFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new SQLException("SQLite JDBC driver not found on classpath", e);
        }

        synchronized (lock) {
            connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL;");
                st.execute("PRAGMA synchronous=NORMAL;");
                st.execute("PRAGMA busy_timeout=5000;");

                st.execute("""
                        CREATE TABLE IF NOT EXISTS player_ranks (
                            uuid TEXT PRIMARY KEY,
                            last_name TEXT,
                            rank_id TEXT NOT NULL,
                            expires_at INTEGER NOT NULL DEFAULT 0,
                            updated_at INTEGER NOT NULL
                        );
                        """);

                st.execute("""
                        CREATE TABLE IF NOT EXISTS player_permissions (
                            uuid TEXT NOT NULL,
                            permission TEXT NOT NULL,
                            value INTEGER NOT NULL DEFAULT 1,
                            PRIMARY KEY (uuid, permission)
                        );
                        """);

                st.execute("""
                        CREATE TABLE IF NOT EXISTS player_coins (
                            uuid TEXT PRIMARY KEY,
                            coins INTEGER NOT NULL DEFAULT 0
                        );
                        """);

                st.execute("""
                        CREATE TABLE IF NOT EXISTS player_settings (
                            uuid TEXT PRIMARY KEY,
                            scoreboard_enabled INTEGER NOT NULL DEFAULT 1
                        );
                        """);

                st.execute("""
                        CREATE TABLE IF NOT EXISTS seed_claims (
                            seed_key TEXT PRIMARY KEY,
                            claimed_uuid TEXT NOT NULL,
                            claimed_live INTEGER NOT NULL DEFAULT 0,
                            claimed_at INTEGER NOT NULL
                        );
                        """);

                st.execute("""
                        CREATE TABLE IF NOT EXISTS player_suffix_ranks (
                            uuid TEXT PRIMARY KEY,
                            rank_id TEXT NOT NULL,
                            expires_at INTEGER NOT NULL DEFAULT 0,
                            updated_at INTEGER NOT NULL
                        );
                        """);
            }
        }
    }

    public void close() {
        writerExecutor.shutdown();
        try {
            if (!writerExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                writerExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            writerExecutor.shutdownNow();
        }
        synchronized (lock) {
            if (connection != null) {
                try {
                    connection.close();
                } catch (SQLException e) {
                    logger.log(Level.WARNING, "Failed to close SQLite connection cleanly", e);
                } finally {
                    connection = null;
                }
            }
        }
    }

    private void runAsync(Runnable task) {
        if (!writerExecutor.isShutdown()) {
            writerExecutor.execute(task);
        }
    }

    // -------------------------------------------------------------------------
    // Player Ranks
    // -------------------------------------------------------------------------

    public PlayerRankData loadPlayerRank(UUID uuid) {
        synchronized (lock) {
            if (connection == null) {
                return null;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT rank_id, expires_at FROM player_ranks WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new PlayerRankData(uuid, rs.getString("rank_id"), rs.getLong("expires_at"));
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to load rank for " + uuid, e);
            }
            return null;
        }
    }

    public PlayerRankData loadPlayerSuffixRank(UUID uuid) {
        synchronized (lock) {
            if (connection == null) {
                return null;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT rank_id, expires_at FROM player_suffix_ranks WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new PlayerRankData(uuid, rs.getString("rank_id"), rs.getLong("expires_at"));
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to load suffix rank for " + uuid, e);
            }
            return null;
        }
    }

    public void savePlayerSuffixRank(UUID uuid, String rankId, long expiresAt) {
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO player_suffix_ranks (uuid, rank_id, expires_at, updated_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(uuid) DO UPDATE SET
                        rank_id = excluded.rank_id,
                        expires_at = excluded.expires_at,
                        updated_at = excluded.updated_at
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, rankId);
                ps.setLong(3, expiresAt);
                ps.setLong(4, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to save suffix rank for " + uuid, e);
            }
        }
    }

    public void savePlayerSuffixRankAsync(UUID uuid, String rankId, long expiresAt) {
        runAsync(() -> savePlayerSuffixRank(uuid, rankId, expiresAt));
    }

    public void deletePlayerSuffixRank(UUID uuid) {
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM player_suffix_ranks WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to delete suffix rank for " + uuid, e);
            }
        }
    }

    public void deletePlayerSuffixRankAsync(UUID uuid) {
        runAsync(() -> deletePlayerSuffixRank(uuid));
    }

    public Map<UUID, StoredRankRow> loadAllPlayerRanks() {
        Map<UUID, StoredRankRow> result = new LinkedHashMap<>();
        synchronized (lock) {
            if (connection == null) {
                return result;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT uuid, last_name, rank_id, expires_at FROM player_ranks");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID uuid = UUID.fromString(rs.getString("uuid"));
                        result.put(uuid, new StoredRankRow(
                                uuid,
                                rs.getString("last_name"),
                                rs.getString("rank_id"),
                                rs.getLong("expires_at")
                        ));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to load all player ranks", e);
            }
        }
        return result;
    }

    public void savePlayerRank(UUID uuid, String lastName, String rankId, long expiresAt) {
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO player_ranks (uuid, last_name, rank_id, expires_at, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT(uuid) DO UPDATE SET
                        last_name = COALESCE(excluded.last_name, player_ranks.last_name),
                        rank_id = excluded.rank_id,
                        expires_at = excluded.expires_at,
                        updated_at = excluded.updated_at
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, lastName);
                ps.setString(3, rankId);
                ps.setLong(4, expiresAt);
                ps.setLong(5, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to save rank for " + uuid, e);
            }
        }
    }

    public void savePlayerRankAsync(UUID uuid, String lastName, String rankId, long expiresAt) {
        runAsync(() -> savePlayerRank(uuid, lastName, rankId, expiresAt));
    }

    public void updateLastNameAsync(UUID uuid, String lastName) {
        runAsync(() -> {
            synchronized (lock) {
                if (connection == null) {
                    return;
                }
                try (PreparedStatement ps = connection.prepareStatement(
                        "UPDATE player_ranks SET last_name = ?, updated_at = ? WHERE uuid = ?")) {
                    ps.setString(1, lastName);
                    ps.setLong(2, System.currentTimeMillis());
                    ps.setString(3, uuid.toString());
                    ps.executeUpdate();
                } catch (SQLException e) {
                    logger.log(Level.WARNING, "Failed to update last_name for " + uuid, e);
                }
            }
        });
    }

    public void deletePlayerRank(UUID uuid) {
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM player_ranks WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to delete rank for " + uuid, e);
            }
        }
    }

    public void deletePlayerRankAsync(UUID uuid) {
        runAsync(() -> deletePlayerRank(uuid));
    }

    // -------------------------------------------------------------------------
    // Per-Player Custom Permissions (/pperm)
    // -------------------------------------------------------------------------

    public Map<String, Boolean> loadPlayerPermissions(UUID uuid) {
        Map<String, Boolean> perms = new LinkedHashMap<>();
        synchronized (lock) {
            if (connection == null) {
                return perms;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT permission, value FROM player_permissions WHERE uuid = ? ORDER BY permission ASC")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        perms.put(rs.getString("permission"), rs.getInt("value") != 0);
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to load custom permissions for " + uuid, e);
            }
        }
        return perms;
    }

    public void setPlayerPermission(UUID uuid, String permission, boolean value) {
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO player_permissions (uuid, permission, value)
                    VALUES (?, ?, ?)
                    ON CONFLICT(uuid, permission) DO UPDATE SET value = excluded.value
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, permission);
                ps.setInt(3, value ? 1 : 0);
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to set custom permission for " + uuid, e);
            }
        }
    }

    public void setPlayerPermissionAsync(UUID uuid, String permission, boolean value) {
        runAsync(() -> setPlayerPermission(uuid, permission, value));
    }

    public void removePlayerPermission(UUID uuid, String permission) {
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM player_permissions WHERE uuid = ? AND permission = ?")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, permission);
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to remove custom permission for " + uuid, e);
            }
        }
    }

    public void removePlayerPermissionAsync(UUID uuid, String permission) {
        runAsync(() -> removePlayerPermission(uuid, permission));
    }

    public void clearPlayerPermissions(UUID uuid) {
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM player_permissions WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to clear custom permissions for " + uuid, e);
            }
        }
    }

    public void clearPlayerPermissionsAsync(UUID uuid) {
        runAsync(() -> clearPlayerPermissions(uuid));
    }

    public List<UUID> listPlayersWithCustomPermissions() {
        List<UUID> uuids = new ArrayList<>();
        synchronized (lock) {
            if (connection == null) {
                return uuids;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT DISTINCT uuid FROM player_permissions");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        uuids.add(UUID.fromString(rs.getString("uuid")));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to list players with custom permissions", e);
            }
        }
        return uuids;
    }

    // -------------------------------------------------------------------------
    // Coins
    // -------------------------------------------------------------------------

    public long loadCoins(UUID uuid) {
        synchronized (lock) {
            if (connection == null) {
                return 0L;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT coins FROM player_coins WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return Math.max(0L, rs.getLong("coins"));
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to load coins for " + uuid, e);
            }
            return 0L;
        }
    }

    public void saveCoins(UUID uuid, long coins) {
        long clamped = Math.max(0L, coins);
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO player_coins (uuid, coins) VALUES (?, ?)
                    ON CONFLICT(uuid) DO UPDATE SET coins = excluded.coins
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setLong(2, clamped);
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to save coins for " + uuid, e);
            }
        }
    }

    public void saveCoinsAsync(UUID uuid, long coins) {
        runAsync(() -> saveCoins(uuid, coins));
    }

    // -------------------------------------------------------------------------
    // Player Settings (Scoreboard Toggle)
    // -------------------------------------------------------------------------

    public boolean isScoreboardEnabled(UUID uuid) {
        synchronized (lock) {
            if (connection == null) {
                return true;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT scoreboard_enabled FROM player_settings WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt("scoreboard_enabled") != 0;
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to load scoreboard setting for " + uuid, e);
            }
            return true;
        }
    }

    public void setScoreboardEnabled(UUID uuid, boolean enabled) {
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO player_settings (uuid, scoreboard_enabled) VALUES (?, ?)
                    ON CONFLICT(uuid) DO UPDATE SET scoreboard_enabled = excluded.scoreboard_enabled
                    """)) {
                ps.setString(1, uuid.toString());
                ps.setInt(2, enabled ? 1 : 0);
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to save scoreboard setting for " + uuid, e);
            }
        }
    }

    public void setScoreboardEnabledAsync(UUID uuid, boolean enabled) {
        runAsync(() -> setScoreboardEnabled(uuid, enabled));
    }

    // -------------------------------------------------------------------------
    // Legacy Seed Claims (Idempotent One-Time Import + Live UUID Migration)
    // -------------------------------------------------------------------------

    public SeedClaimRow getSeedClaim(String seedKey) {
        synchronized (lock) {
            if (connection == null) {
                return null;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT seed_key, claimed_uuid, claimed_live, claimed_at FROM seed_claims WHERE seed_key = ?")) {
                ps.setString(1, seedKey.toLowerCase(java.util.Locale.ROOT));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new SeedClaimRow(
                                rs.getString("seed_key"),
                                UUID.fromString(rs.getString("claimed_uuid")),
                                rs.getInt("claimed_live") != 0,
                                rs.getLong("claimed_at")
                        );
                    }
                }
            } catch (SQLException | IllegalArgumentException e) {
                logger.log(Level.WARNING, "Failed to read seed claim for " + seedKey, e);
            }
            return null;
        }
    }

    public void saveSeedClaim(String seedKey, UUID claimedUuid, boolean claimedLive) {
        synchronized (lock) {
            if (connection == null) {
                return;
            }
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO seed_claims (seed_key, claimed_uuid, claimed_live, claimed_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(seed_key) DO UPDATE SET
                        claimed_uuid = excluded.claimed_uuid,
                        claimed_live = excluded.claimed_live,
                        claimed_at = excluded.claimed_at
                    """)) {
                ps.setString(1, seedKey.toLowerCase(java.util.Locale.ROOT));
                ps.setString(2, claimedUuid.toString());
                ps.setInt(3, claimedLive ? 1 : 0);
                ps.setLong(4, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.WARNING, "Failed to save seed claim for " + seedKey, e);
            }
        }
    }

    public record StoredRankRow(UUID uuid, String lastName, String rankId, long expiresAt) {
    }

    public record SeedClaimRow(String seedKey, UUID claimedUuid, boolean claimedLive, long claimedAt) {
    }
}
