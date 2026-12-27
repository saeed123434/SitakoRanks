package com.sitakoranks;

import com.sitakoranks.database.DatabaseManager;
import com.sitakoranks.model.PlayerRankData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseManagerTest {

    @Test
    void sqliteRoundTripForRanksPermsCoinsAndSettings(@TempDir Path tempDir) throws Exception {
        File dbFile = tempDir.resolve("sitakoranks-test.db").toFile();
        DatabaseManager db = new DatabaseManager(dbFile, Logger.getLogger("TestDB"));
        db.init();

        try {
            UUID player = UUID.randomUUID();

            // Clean DB starts empty
            assertNull(db.loadPlayerRank(player));
            assertEquals(0L, db.loadCoins(player));
            assertTrue(db.isScoreboardEnabled(player));
            assertTrue(db.loadPlayerPermissions(player).isEmpty());

            // Save permanent rank
            db.savePlayerRank(player, "SitakoPlayer", "legend", 0L);
            PlayerRankData loaded = db.loadPlayerRank(player);
            assertNotNull(loaded);
            assertEquals("legend", loaded.getRankId());
            assertTrue(loaded.isPermanent());

            // Update to temp rank
            long futureExpiry = System.currentTimeMillis() + 3600_000L;
            db.savePlayerRank(player, "SitakoPlayer", "god", futureExpiry);
            PlayerRankData updated = db.loadPlayerRank(player);
            assertNotNull(updated);
            assertEquals("god", updated.getRankId());
            assertEquals(futureExpiry, updated.getExpiresAt());
            assertFalse(updated.isExpired());

            // Custom permissions (+ and -)
            db.setPlayerPermission(player, "essentials.fly", true);
            db.setPlayerPermission(player, "slimefun.cheat.researches", false);
            Map<String, Boolean> perms = db.loadPlayerPermissions(player);
            assertEquals(2, perms.size());
            assertEquals(Boolean.TRUE, perms.get("essentials.fly"));
            assertEquals(Boolean.FALSE, perms.get("slimefun.cheat.researches"));

            db.removePlayerPermission(player, "essentials.fly");
            assertEquals(1, db.loadPlayerPermissions(player).size());

            db.clearPlayerPermissions(player);
            assertTrue(db.loadPlayerPermissions(player).isEmpty());

            // Coins
            db.saveCoins(player, 250L);
            assertEquals(250L, db.loadCoins(player));

            // Scoreboard toggle
            db.setScoreboardEnabled(player, false);
            assertFalse(db.isScoreboardEnabled(player));

            // Delete rank
            db.deletePlayerRank(player);
            assertNull(db.loadPlayerRank(player));
        } finally {
            db.close();
        }
    }
}
