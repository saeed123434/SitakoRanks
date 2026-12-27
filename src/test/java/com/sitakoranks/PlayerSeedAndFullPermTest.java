package com.sitakoranks;

import com.sitakoranks.database.DatabaseManager;
import com.sitakoranks.model.PlayerRankData;
import com.sitakoranks.model.PlayerSeedEntry;
import com.sitakoranks.model.Rank;
import com.sitakoranks.permission.PermissionResolver;
import com.sitakoranks.rank.PlayerSeedLoader;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class PlayerSeedAndFullPermTest {

    private static Map<String, Rank> ranks;
    private static Set<String> knownNodes;
    private static YamlConfiguration seedYaml;

    @BeforeAll
    static void loadFiles() {
        YamlConfiguration ranksYaml = YamlConfiguration.loadConfiguration(new File("src/main/resources/ranks.yml"));
        ConfigurationSection sec = ranksYaml.getConfigurationSection("ranks");
        assertNotNull(sec);

        ranks = new LinkedHashMap<>();
        for (String key : sec.getKeys(false)) {
            ConfigurationSection rs = sec.getConfigurationSection(key);
            assertNotNull(rs);
            Rank r = new Rank(
                    key,
                    rs.getString("display", ""),
                    rs.getInt("weight", 1),
                    rs.getString("tab-order", "999"),
                    rs.getBoolean("default", false),
                    rs.getBoolean("is-staff", false),
                    rs.getStringList("aliases"),
                    rs.getStringList("inherits"),
                    rs.getStringList("permissions")
            );
            ranks.put(r.getId(), r);
        }
        knownNodes = PermissionResolver.collectKnownNodes(ranks.values(), null);

        File seedFile = new File("src/main/resources/players-seed.yml");
        assertTrue(seedFile.exists(), "players-seed.yml must exist");
        seedYaml = YamlConfiguration.loadConfiguration(seedFile);
    }

    @Test
    void loadsAll10LegacyPlayersWithExactRanksAndSaeedFullPermission() {
        PlayerSeedLoader loader = new PlayerSeedLoader();
        loader.loadFromYaml(seedYaml);

        assertEquals(10, loader.getEntriesByUsername().size());
        assertEquals("owner", loader.findByUsername("saeed1234").getRankId());
        assertTrue(loader.findByUsername("saeed1234").getPermissions().contains("*"));
        assertEquals("owner", loader.findByUsername("sitako_ns").getRankId());
        assertEquals("developer", loader.findByUsername("reallilmmd").getRankId());
        assertEquals("jr-moderator", loader.findByUsername("A_Germann").getRankId());
        assertEquals("jr-helper", loader.findByUsername("amir13941394").getRankId());
        assertEquals("builder", loader.findByUsername("tahasadeghipor1").getRankId());
        assertEquals("media", loader.findByUsername("craftingtable").getRankId());
        assertEquals("sponsor", loader.findByUsername("meow_x7").getRankId());
        assertEquals("sponsor", loader.findByUsername("c_r_o_n_y").getRankId());
        PlayerSeedEntry saman = loader.findByUsername("_Saman_");
        assertEquals("elite", saman.getRankId());
        assertEquals(1799925871000L, saman.getExpiresAt());
    }

    @Test
    void seedImportMigratesChangedUuidOnLiveJoinAndIsIdempotent(@TempDir Path tempDir) throws Exception {
        File dbFile = tempDir.resolve("seed-test.db").toFile();
        DatabaseManager db = new DatabaseManager(dbFile, Logger.getLogger("SeedTest"));
        db.init();

        try {
            PlayerSeedLoader loader = new PlayerSeedLoader();
            loader.loadFromYaml(seedYaml);

            int seeded = loader.applyInitialSeeds(db, ranks);
            assertEquals(10, seeded);
            // Second run must be idempotent (0 newly seeded)
            assertEquals(0, loader.applyInitialSeeds(db, ranks));

            // Verify saeed1234 initial UUID seed has owner + '*'
            UUID saeedOldUuid = UUID.fromString("8610ab89-e08e-3ef1-8634-bd11a4061297");
            PlayerRankData saeedInitial = db.loadPlayerRank(saeedOldUuid);
            assertNotNull(saeedInitial);
            assertEquals("owner", saeedInitial.getRankId());
            Map<String, Boolean> saeedPerms = db.loadPlayerPermissions(saeedOldUuid);
            assertEquals(Boolean.TRUE, saeedPerms.get("*"));

            // Verify '*' resolves to TRUE for literally any permission node
            Map<String, Boolean> resolved = PermissionResolver.resolve(ranks.get("owner"), ranks, saeedPerms, knownNodes);
            assertEquals(Boolean.TRUE, PermissionResolver.evaluate(resolved, "*"));
            assertEquals(Boolean.TRUE, PermissionResolver.evaluate(resolved, "slimefun.cheat.researches"));
            assertEquals(Boolean.TRUE, PermissionResolver.evaluate(resolved, "worldguard.region.bypass.world"));
            assertEquals(Boolean.TRUE, PermissionResolver.evaluate(resolved, "sitakoranks.bypass"));
            assertEquals(Boolean.TRUE, PermissionResolver.evaluate(resolved, "any.random.plugin.command"));

            // Simulate A_Germann joining with a DIFFERENT live UUID (offline case-sensitivity mismatch)
            UUID germannOldUuid = UUID.fromString("b0fee5f2-e289-3dc2-8c08-f3cbb7ac8eb3");
            UUID germannLiveUuid = UUID.randomUUID();
            assertTrue(loader.claimOnLiveJoin(db, ranks, germannLiveUuid, "A_Germann"));

            // Old stale UUID row should be removed, live UUID should now have jr-moderator
            assertNull(db.loadPlayerRank(germannOldUuid));
            PlayerRankData liveRow = db.loadPlayerRank(germannLiveUuid);
            assertNotNull(liveRow);
            assertEquals("jr-moderator", liveRow.getRankId());

            // Admin later promotes A_Germann to moderator -> re-joining must NOT overwrite it back to jr-moderator!
            db.savePlayerRank(germannLiveUuid, "A_Germann", "moderator", 0L);
            assertFalse(loader.claimOnLiveJoin(db, ranks, germannLiveUuid, "A_Germann"));
            assertEquals("moderator", db.loadPlayerRank(germannLiveUuid).getRankId());
        } finally {
            db.close();
        }
    }
}
