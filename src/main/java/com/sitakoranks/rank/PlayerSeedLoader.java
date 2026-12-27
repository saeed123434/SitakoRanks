package com.sitakoranks.rank;

import com.sitakoranks.database.DatabaseManager;
import com.sitakoranks.model.PlayerRankData;
import com.sitakoranks.model.PlayerSeedEntry;
import com.sitakoranks.model.Rank;
import com.sitakoranks.permission.PermissionResolver;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Loads {@code players-seed.yml} and performs idempotent one-time migration by UUID
 * plus case-insensitive username claim on live player join (handling offline/proxy UUID mismatches).
 */
public class PlayerSeedLoader {

    private final Map<String, PlayerSeedEntry> entriesByUsername = new LinkedHashMap<>();

    public void loadFromYaml(YamlConfiguration yaml) {
        entriesByUsername.clear();
        if (yaml == null) {
            return;
        }
        ConfigurationSection section = yaml.getConfigurationSection("players");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection ps = section.getConfigurationSection(key);
            if (ps == null) {
                continue;
            }
            String uuidStr = ps.getString("uuid", "").trim();
            UUID uuid = null;
            if (!uuidStr.isEmpty()) {
                try {
                    uuid = UUID.fromString(uuidStr);
                } catch (IllegalArgumentException ignored) {
                }
            }
            String username = ps.getString("username", key).trim();
            String rankId = ps.getString("rank", "default").trim();
            long expiresAt = ps.getLong("expires-at", 0L);
            List<String> perms = new ArrayList<>();
            for (String p : ps.getStringList("permissions")) {
                if (p != null && !p.isBlank()) {
                    perms.add(p.trim());
                }
            }
            if (username.isEmpty() || rankId.isEmpty()) {
                continue;
            }
            PlayerSeedEntry entry = new PlayerSeedEntry(key, uuid, username, rankId, expiresAt, perms);
            entriesByUsername.put(username.toLowerCase(Locale.ROOT), entry);
        }
    }

    public Map<String, PlayerSeedEntry> getEntriesByUsername() {
        return Collections.unmodifiableMap(entriesByUsername);
    }

    public PlayerSeedEntry findByUsername(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        return entriesByUsername.get(username.toLowerCase(Locale.ROOT));
    }

    /**
     * Seeds all unclaimed entries by their recorded UUID on server startup.
     *
     * @return number of newly seeded entries
     */
    public int applyInitialSeeds(DatabaseManager db, Map<String, Rank> ranks) {
        int seeded = 0;
        long now = System.currentTimeMillis();

        for (PlayerSeedEntry entry : entriesByUsername.values()) {
            if (entry.getUuid() == null) {
                continue;
            }
            if (db.getSeedClaim(entry.getSeedKey()) != null) {
                continue;
            }
            Rank targetRank = resolveRank(entry.getRankId(), ranks);
            if (targetRank == null) {
                continue;
            }
            boolean expired = entry.getExpiresAt() > 0L && now >= entry.getExpiresAt();
            if (!expired && db.loadPlayerRank(entry.getUuid()) == null) {
                db.savePlayerRank(entry.getUuid(), entry.getUsername(), targetRank.getId(), entry.getExpiresAt());
            }
            applySeedPermissions(db, entry.getUuid(), entry.getPermissions());
            db.saveSeedClaim(entry.getSeedKey(), entry.getUuid(), false);
            seeded++;
        }
        return seeded;
    }

    /**
     * Claims a legacy seed entry when a player joins live, seamlessly migrating their rank & permissions
     * if their live UUID differs from the LuckPerms offline UUID (e.g. username case difference).
     *
     * @return {@code true} if a seed was claimed or migrated during this join
     */
    public boolean claimOnLiveJoin(
            DatabaseManager db,
            Map<String, Rank> ranks,
            UUID liveUuid,
            String liveUsername
    ) {
        PlayerSeedEntry entry = findByUsername(liveUsername);
        if (entry == null) {
            return false;
        }
        DatabaseManager.SeedClaimRow claim = db.getSeedClaim(entry.getSeedKey());
        if (claim != null && claim.claimedLive()) {
            return false;
        }

        long now = System.currentTimeMillis();
        Rank seedRank = resolveRank(entry.getRankId(), ranks);

        if (claim != null && !claim.claimedUuid().equals(liveUuid)) {
            UUID oldUuid = claim.claimedUuid();
            // Migrate existing rank row from old UUID if live UUID doesn't already have one
            PlayerRankData liveExisting = db.loadPlayerRank(liveUuid);
            PlayerRankData oldRow = db.loadPlayerRank(oldUuid);
            if (liveExisting == null) {
                if (oldRow != null && !oldRow.isExpired(now)) {
                    db.savePlayerRank(liveUuid, liveUsername, oldRow.getRankId(), oldRow.getExpiresAt());
                } else if (seedRank != null && (entry.getExpiresAt() <= 0L || now < entry.getExpiresAt())) {
                    db.savePlayerRank(liveUuid, liveUsername, seedRank.getId(), entry.getExpiresAt());
                }
            }
            // Remove stale offline-UUID row so /stafflist doesn't show duplicates
            db.deletePlayerRank(oldUuid);

            // Migrate custom permissions
            Map<String, Boolean> oldPerms = db.loadPlayerPermissions(oldUuid);
            for (Map.Entry<String, Boolean> pe : oldPerms.entrySet()) {
                db.setPlayerPermission(liveUuid, pe.getKey(), Boolean.TRUE.equals(pe.getValue()));
            }
            applySeedPermissions(db, liveUuid, entry.getPermissions());
            db.clearPlayerPermissions(oldUuid);
        } else {
            // Same UUID or never seeded before
            if (db.loadPlayerRank(liveUuid) == null
                    && seedRank != null
                    && (entry.getExpiresAt() <= 0L || now < entry.getExpiresAt())) {
                db.savePlayerRank(liveUuid, liveUsername, seedRank.getId(), entry.getExpiresAt());
            }
            applySeedPermissions(db, liveUuid, entry.getPermissions());
        }

        db.saveSeedClaim(entry.getSeedKey(), liveUuid, true);
        return true;
    }

    private static void applySeedPermissions(DatabaseManager db, UUID uuid, List<String> perms) {
        for (String raw : perms) {
            PermissionResolver.ParsedRule rule = PermissionResolver.normalizeRawNode(raw);
            if (!rule.node().isEmpty()) {
                db.setPlayerPermission(uuid, rule.node(), rule.value());
            }
        }
    }

    private static Rank resolveRank(String idOrAlias, Map<String, Rank> ranks) {
        String low = idOrAlias.toLowerCase(Locale.ROOT);
        Rank direct = ranks.get(low);
        if (direct != null) {
            return direct;
        }
        for (Rank r : ranks.values()) {
            if (r.getAliases().contains(low)) {
                return r;
            }
        }
        return null;
    }
}
