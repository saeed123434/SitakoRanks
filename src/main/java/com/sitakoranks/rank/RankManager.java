package com.sitakoranks.rank;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.database.DatabaseManager;
import com.sitakoranks.model.PlayerRankData;
import com.sitakoranks.model.Rank;
import com.sitakoranks.model.StaffMemberInfo;
import com.sitakoranks.permission.PermissionResolver;
import com.sitakoranks.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.logging.Level;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads rank definitions from {@code ranks.yml}, manages online/offline rank assignments,
 * resolves aliases, and expires temporary ranks cleanly.
 */
public class RankManager {

    private final SitakoRanksPlugin plugin;
    private final DatabaseManager db;

    private final Map<String, Rank> ranks = new LinkedHashMap<>();
    private final Map<String, String> aliasMap = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerRankData> activePlayerRanks = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerRankData> activeSuffixRanks = new ConcurrentHashMap<>();
    private final PlayerSeedLoader seedLoader = new PlayerSeedLoader();

    private static final java.util.regex.Pattern GRADIENT_OPEN_PATTERN =
            java.util.regex.Pattern.compile("(<gradient:[^>]+>)");

    private static final Map<String, String> DEFAULT_SUFFIX_TAGS = Map.ofEntries(
            Map.entry("owner", "O"),
            Map.entry("h-developer", "Dev++"),
            Map.entry("developer", "Dev+"),
            Map.entry("jr-developer", "Dev"),
            Map.entry("supervisor", "SV"),
            Map.entry("manager", "Mgr"),
            Map.entry("h-admin", "A++"),
            Map.entry("admin", "A+"),
            Map.entry("jr-admin", "A"),
            Map.entry("h-moderator", "M++"),
            Map.entry("moderator", "Mod+"),
            Map.entry("jr-moderator", "Mod"),
            Map.entry("h-helper", "H++"),
            Map.entry("helper", "H+"),
            Map.entry("jr-helper", "H"),
            Map.entry("builder", "B"),
            Map.entry("media", "MD"),
            Map.entry("streamer", "ST"),
            Map.entry("sponsor", "SP"),
            Map.entry("partner", "P"),
            Map.entry("god", "G"),
            Map.entry("supreme", "S"),
            Map.entry("legend", "L"),
            Map.entry("elite", "E"),
            Map.entry("hero", "HR"),
            Map.entry("gang", "GN"),
            Map.entry("dude", "DUDE"),
            Map.entry("default", "M"),
            Map.entry("mosh-azmashgahi", "MA")
    );

    public static String resolveDefaultSuffixTag(String rankId) {
        if (rankId == null || rankId.isBlank()) return "R";
        String low = rankId.trim().toLowerCase(Locale.ROOT);
        String mapped = DEFAULT_SUFFIX_TAGS.get(low);
        if (mapped != null) return mapped;
        return low.substring(0, 1).toUpperCase(Locale.ROOT);
    }

    /**
     * Builds a compact animated MiniMessage suffix badge (e.g. "B", "G", "M++", "Mod+", "Mod")
     * using the rank's exact gradient colors from {@code display}.
     */
    public static String buildCompactSuffixDisplay(
            String rankId,
            String primaryDisplay,
            String customSuffixDisplay,
            String customSuffixTag
    ) {
        if (customSuffixDisplay != null && !customSuffixDisplay.isBlank()) {
            return customSuffixDisplay.trim();
        }
        String tag = (customSuffixTag != null && !customSuffixTag.isBlank())
                ? customSuffixTag.trim()
                : resolveDefaultSuffixTag(rankId);
        if (primaryDisplay != null) {
            var m = GRADIENT_OPEN_PATTERN.matcher(primaryDisplay);
            if (m.find()) {
                return "<bold>" + m.group(1) + tag + "</gradient></bold>";
            }
        }
        return "<bold><gray>" + tag + "</gray></bold>";
    }

    private Rank defaultRank;
    private BukkitTask expiryTask;

    public RankManager(SitakoRanksPlugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public void loadRanks() {
        File file = new File(plugin.getDataFolder(), "ranks.yml");
        if (!file.exists()) {
            plugin.saveResource("ranks.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        loadFromYaml(yaml);
    }

    public void loadFromYaml(YamlConfiguration yaml) {
        ranks.clear();
        aliasMap.clear();
        defaultRank = null;

        ConfigurationSection section = yaml.getConfigurationSection("ranks");
        if (section == null) {
            plugin.getLogger().severe("ranks.yml is missing the top-level 'ranks:' section!");
            return;
        }

        int fallbackOrder = 1;
        for (String key : section.getKeys(false)) {
            ConfigurationSection rs = section.getConfigurationSection(key);
            if (rs == null) {
                continue;
            }
            String id = key.toLowerCase(Locale.ROOT);
            String display = rs.getString("display", "<gray>" + id.toUpperCase(Locale.ROOT) + "</gray>");
            String suffixDisplay = buildCompactSuffixDisplay(
                    id,
                    display,
                    rs.getString("suffix-display", null),
                    rs.getString("suffix-tag", null)
            );
            int weight = rs.getInt("weight", 1);
            String tabOrder = rs.getString("tab-order", String.format("%03d", fallbackOrder));
            boolean isDefault = rs.getBoolean("default", false);
            boolean isStaff = rs.getBoolean("is-staff", false);
            List<String> aliases = new ArrayList<>();
            for (String a : rs.getStringList("aliases")) {
                if (a != null && !a.isBlank()) {
                    String low = a.trim().toLowerCase(Locale.ROOT);
                    aliases.add(low);
                    aliasMap.put(low, id);
                }
            }
            List<String> inherits = new ArrayList<>();
            for (String inh : rs.getStringList("inherits")) {
                if (inh != null && !inh.isBlank()) {
                    inherits.add(inh.trim().toLowerCase(Locale.ROOT));
                }
            }
            List<String> perms = new ArrayList<>();
            for (String p : rs.getStringList("permissions")) {
                if (p != null && !p.isBlank()) {
                    perms.add(p.trim());
                }
            }

            Rank rank = new Rank(id, display, suffixDisplay, weight, tabOrder, isDefault, isStaff, aliases, inherits, perms);
            ranks.put(id, rank);
            if (isDefault && defaultRank == null) {
                defaultRank = rank;
            }
            fallbackOrder++;
        }

        if (defaultRank == null) {
            defaultRank = ranks.get("default");
        }
        if (defaultRank == null && !ranks.isEmpty()) {
            defaultRank = ranks.values().stream()
                    .min(Comparator.comparingInt(Rank::getWeight))
                    .orElse(null);
        }
        if (defaultRank == null) {
            defaultRank = new Rank("default", "<gray>MEMBER</gray>", 1, "999", true, false,
                    List.of("member"), List.of(), List.of());
            ranks.put("default", defaultRank);
        }

        plugin.getLogger().info("Loaded " + ranks.size() + " ranks from ranks.yml (default: " + defaultRank.getId() + ")");
    }

    public void loadPlayerSeeds() {
        File seedFile = new File(plugin.getDataFolder(), "players-seed.yml");
        if (!seedFile.exists()) {
            plugin.saveResource("players-seed.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(seedFile);
        seedLoader.loadFromYaml(yaml);
        int newlySeeded = seedLoader.applyInitialSeeds(db, ranks);
        plugin.getLogger().info("Loaded " + seedLoader.getEntriesByUsername().size()
                + " legacy player seed entries (" + newlySeeded + " newly imported).");
    }

    public PlayerSeedLoader getSeedLoader() {
        return seedLoader;
    }

    /**
     * Pure helper to add/replace or remove a permission node (with optional leading {@code -}) in a rank's permission list.
     * Positives are sorted first, followed by negated nodes.
     */
    public static List<String> mutateRankPermissionList(List<String> existing, String rawNode, boolean add) {
        PermissionResolver.ParsedRule parsed = PermissionResolver.normalizeRawNode(rawNode);
        if (parsed.node().isEmpty()) {
            return new ArrayList<>(existing);
        }
        String targetBase = parsed.node();
        List<String> pos = new ArrayList<>();
        List<String> neg = new ArrayList<>();

        for (String item : existing) {
            PermissionResolver.ParsedRule r = PermissionResolver.normalizeRawNode(item);
            if (r.node().isEmpty() || r.node().equals(targetBase)) {
                continue;
            }
            if (r.value()) {
                pos.add(r.node());
            } else {
                neg.add("-" + r.node());
            }
        }
        if (add) {
            if (parsed.value()) {
                pos.add(targetBase);
            } else {
                neg.add("-" + targetBase);
            }
        }
        pos.sort(String.CASE_INSENSITIVE_ORDER);
        neg.sort(String.CASE_INSENSITIVE_ORDER);
        List<String> merged = new ArrayList<>(pos.size() + neg.size());
        merged.addAll(pos);
        merged.addAll(neg);
        return merged;
    }

    public boolean addRankPermission(String rankIdOrAlias, String rawNode) {
        Rank rank = getRank(rankIdOrAlias);
        PermissionResolver.ParsedRule parsed = PermissionResolver.normalizeRawNode(rawNode);
        if (rank == null || parsed.node().isEmpty()) {
            return false;
        }
        List<String> updated = mutateRankPermissionList(rank.getPermissions(), rawNode, true);
        replaceRankPermissions(rank, updated);
        return true;
    }

    public boolean removeRankPermission(String rankIdOrAlias, String rawNode) {
        Rank rank = getRank(rankIdOrAlias);
        PermissionResolver.ParsedRule parsed = PermissionResolver.normalizeRawNode(rawNode);
        if (rank == null || parsed.node().isEmpty()) {
            return false;
        }
        List<String> updated = mutateRankPermissionList(rank.getPermissions(), rawNode, false);
        if (updated.size() == rank.getPermissions().size()) {
            return false;
        }
        replaceRankPermissions(rank, updated);
        return true;
    }

    public boolean applyBulkRankPermissionEdits(String rankIdOrAlias, List<String> addNodes, List<String> removeNodes) {
        Rank rank = getRank(rankIdOrAlias);
        if (rank == null) {
            return false;
        }
        List<String> working = new ArrayList<>(rank.getPermissions());
        if (removeNodes != null) {
            for (String rem : removeNodes) {
                working = mutateRankPermissionList(working, rem, false);
            }
        }
        if (addNodes != null) {
            for (String add : addNodes) {
                working = mutateRankPermissionList(working, add, true);
            }
        }
        replaceRankPermissions(rank, working);
        return true;
    }

    private void replaceRankPermissions(Rank oldRank, List<String> newPermissions) {
        Rank updated = new Rank(
                oldRank.getId(),
                oldRank.getDisplay(),
                oldRank.getWeight(),
                oldRank.getTabOrder(),
                oldRank.isDefaultRank(),
                oldRank.isStaff(),
                oldRank.getAliases(),
                oldRank.getInherits(),
                newPermissions
        );
        ranks.put(updated.getId(), updated);
        if (defaultRank != null && defaultRank.getId().equals(updated.getId())) {
            defaultRank = updated;
        }
        saveRankPermissionsToDisk(updated.getId(), newPermissions);
        if (plugin.getPermissionManager() != null) {
            plugin.getPermissionManager().refreshAllOnline();
        }
    }

    private void saveRankPermissionsToDisk(String rankId, List<String> newPermissions) {
        File file = new File(plugin.getDataFolder(), "ranks.yml");
        if (!file.exists()) {
            plugin.saveResource("ranks.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        yaml.set("ranks." + rankId + ".permissions", newPermissions);
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to save ranks.yml after updating rank " + rankId, e);
        }
    }

    public void startExpiryTask() {
        stopExpiryTask();
        // Check temp ranks every 20 seconds (400 ticks)
        expiryTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkExpiredOnlineRanks, 400L, 400L);
    }

    public void stopExpiryTask() {
        if (expiryTask != null) {
            expiryTask.cancel();
            expiryTask = null;
        }
    }

    private void checkExpiredOnlineRanks() {
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerRankData data = activePlayerRanks.get(player.getUniqueId());
            if (data != null && data.isExpired(now)) {
                resetRank(player.getUniqueId(), player.getName());
                String prefix = plugin.getConfig().getString("messages.prefix", "");
                String msg = plugin.getConfig().getString(
                        "messages.rank-expired-notify",
                        "<red>Your temporary rank has expired. You are now Member.</red>"
                );
                player.sendMessage(TextUtil.mm(prefix + msg));
            }
            PlayerRankData suffixData = activeSuffixRanks.get(player.getUniqueId());
            if (suffixData != null && suffixData.isExpired(now)) {
                clearSuffixRank(player.getUniqueId());
                String prefix = plugin.getConfig().getString("messages.prefix", "");
                player.sendMessage(TextUtil.mm(prefix + "<yellow>Your temporary suffix rank has expired.</yellow>"));
            }
        }
    }

    public void loadOnlinePlayer(Player player) {
        boolean migrated = seedLoader.claimOnLiveJoin(db, ranks, player.getUniqueId(), player.getName());
        if (migrated && plugin.getPermissionManager() != null) {
            plugin.getPermissionManager().invalidateCache(player.getUniqueId());
        }
        PlayerRankData data = db.loadPlayerRank(player.getUniqueId());
        if (data == null || data.isExpired()) {
            if (data != null && data.isExpired()) {
                db.deletePlayerRankAsync(player.getUniqueId());
            }
            activePlayerRanks.put(player.getUniqueId(), new PlayerRankData(player.getUniqueId(), defaultRank.getId(), 0L));
        } else {
            Rank resolved = getRank(data.getRankId());
            if (resolved == null) {
                activePlayerRanks.put(player.getUniqueId(), new PlayerRankData(player.getUniqueId(), defaultRank.getId(), 0L));
            } else {
                activePlayerRanks.put(player.getUniqueId(), new PlayerRankData(player.getUniqueId(), resolved.getId(), data.getExpiresAt()));
                db.updateLastNameAsync(player.getUniqueId(), player.getName());
            }
        }
        // Also load optional secondary/suffix rank
        PlayerRankData suffixData = db.loadPlayerSuffixRank(player.getUniqueId());
        if (suffixData == null || suffixData.isExpired()) {
            if (suffixData != null && suffixData.isExpired()) {
                db.deletePlayerSuffixRankAsync(player.getUniqueId());
            }
            activeSuffixRanks.remove(player.getUniqueId());
        } else {
            Rank resolvedSuffix = getRank(suffixData.getRankId());
            if (resolvedSuffix != null) {
                activeSuffixRanks.put(player.getUniqueId(),
                        new PlayerRankData(player.getUniqueId(), resolvedSuffix.getId(), suffixData.getExpiresAt()));
            } else {
                activeSuffixRanks.remove(player.getUniqueId());
            }
        }
    }

    public void unloadOnlinePlayer(UUID uuid) {
        activePlayerRanks.remove(uuid);
        activeSuffixRanks.remove(uuid);
    }

    public Rank getRank(String idOrAlias) {
        if (idOrAlias == null || idOrAlias.isBlank()) {
            return null;
        }
        String low = idOrAlias.trim().toLowerCase(Locale.ROOT);
        Rank direct = ranks.get(low);
        if (direct != null) {
            return direct;
        }
        String aliased = aliasMap.get(low);
        return aliased != null ? ranks.get(aliased) : null;
    }

    public Rank getDefaultRank() {
        return defaultRank;
    }

    public Map<String, Rank> getRanksMap() {
        return Collections.unmodifiableMap(ranks);
    }

    public Collection<Rank> getAllRanks() {
        return Collections.unmodifiableCollection(ranks.values());
    }

    public List<Rank> getRanksSortedByWeightDesc() {
        List<Rank> sorted = new ArrayList<>(ranks.values());
        sorted.sort(Comparator.comparingInt(Rank::getWeight).reversed().thenComparing(Rank::getId));
        return sorted;
    }

    public PlayerRankData getPlayerRankData(UUID uuid) {
        PlayerRankData cached = activePlayerRanks.get(uuid);
        if (cached != null) {
            if (cached.isExpired()) {
                resetRank(uuid, null);
                return new PlayerRankData(uuid, defaultRank.getId(), 0L);
            }
            return cached;
        }
        PlayerRankData fromDb = db.loadPlayerRank(uuid);
        if (fromDb == null || fromDb.isExpired()) {
            return new PlayerRankData(uuid, defaultRank.getId(), 0L);
        }
        return fromDb;
    }

    public Rank getPlayerRank(UUID uuid) {
        PlayerRankData data = getPlayerRankData(uuid);
        Rank r = getRank(data.getRankId());
        return r != null ? r : defaultRank;
    }

    public PlayerRankData getPlayerSuffixRankData(UUID uuid) {
        PlayerRankData cached = activeSuffixRanks.get(uuid);
        if (cached != null) {
            if (cached.isExpired()) {
                clearSuffixRank(uuid);
                return null;
            }
            return cached;
        }
        // Online player already loaded by loadOnlinePlayer(): absence in activeSuffixRanks means no suffix rank!
        // Avoids hitting SQLite on the main thread 20-30x/sec per online player!
        if (activePlayerRanks.containsKey(uuid)) {
            return null;
        }
        PlayerRankData fromDb = db.loadPlayerSuffixRank(uuid);
        if (fromDb == null || fromDb.isExpired()) {
            return null;
        }
        return fromDb;
    }

    public Rank getPlayerSuffixRank(UUID uuid) {
        PlayerRankData data = getPlayerSuffixRankData(uuid);
        if (data == null) return null;
        return getRank(data.getRankId());
    }

    public void setSuffixRank(UUID uuid, Rank suffixRank, long durationMillis) {
        if (suffixRank == null) {
            clearSuffixRank(uuid);
            return;
        }
        long expiresAt = durationMillis > 0L ? System.currentTimeMillis() + durationMillis : 0L;
        PlayerRankData newData = new PlayerRankData(uuid, suffixRank.getId(), expiresAt);
        if (Bukkit.getPlayer(uuid) != null) {
            activeSuffixRanks.put(uuid, newData);
        }
        db.savePlayerSuffixRankAsync(uuid, suffixRank.getId(), expiresAt);

        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            plugin.refreshPlayerVisualsAndPermissions(online);
        }
        if (plugin.getProxySyncBridge() != null) {
            plugin.getProxySyncBridge().broadcastRankUpdate(uuid, online != null ? online.getName() : "");
        }
    }

    public void clearSuffixRank(UUID uuid) {
        activeSuffixRanks.remove(uuid);
        db.deletePlayerSuffixRankAsync(uuid);

        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            plugin.refreshPlayerVisualsAndPermissions(online);
        }
        if (plugin.getProxySyncBridge() != null) {
            plugin.getProxySyncBridge().broadcastRankUpdate(uuid, online != null ? online.getName() : "");
        }
    }

    public void setRank(UUID uuid, String lastName, Rank rank, long durationMillis) {
        long expiresAt = durationMillis > 0L ? System.currentTimeMillis() + durationMillis : 0L;
        PlayerRankData newData = new PlayerRankData(uuid, rank.getId(), expiresAt);
        if (Bukkit.getPlayer(uuid) != null) {
            activePlayerRanks.put(uuid, newData);
        }
        if (rank.isDefaultRank() && expiresAt <= 0L) {
            db.deletePlayerRankAsync(uuid);
        } else {
            db.savePlayerRankAsync(uuid, lastName, rank.getId(), expiresAt);
        }

        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            plugin.refreshPlayerVisualsAndPermissions(online);
        }
        if (plugin.getProxySyncBridge() != null) {
            plugin.getProxySyncBridge().broadcastRankUpdate(uuid, lastName != null ? lastName : (online != null ? online.getName() : ""));
        }
    }

    public void resetRank(UUID uuid, String lastName) {
        if (Bukkit.getPlayer(uuid) != null) {
            activePlayerRanks.put(uuid, new PlayerRankData(uuid, defaultRank.getId(), 0L));
        }
        db.deletePlayerRankAsync(uuid);

        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            plugin.refreshPlayerVisualsAndPermissions(online);
        }
        if (plugin.getProxySyncBridge() != null) {
            plugin.getProxySyncBridge().broadcastRankUpdate(uuid, lastName != null ? lastName : (online != null ? online.getName() : ""));
        }
    }

    /**
     * Applies an authoritative rank update received from SitakoProxySpoof (no bounce-back broadcast!).
     */
    public void applySyncedRank(UUID uuid, String name, String primaryRankId, long primaryExpiresAt,
                                String suffixRankId, long suffixExpiresAt) {
        if (uuid == null) return;
        long now = System.currentTimeMillis();

        Rank resolved = getRank(primaryRankId);
        if (resolved == null || (primaryExpiresAt > 0L && now >= primaryExpiresAt)) {
            resolved = defaultRank;
            primaryExpiresAt = 0L;
        }
        PlayerRankData newPrimary = new PlayerRankData(uuid, resolved.getId(), primaryExpiresAt);
        if (Bukkit.getPlayer(uuid) != null) {
            activePlayerRanks.put(uuid, newPrimary);
        }
        if (resolved.isDefaultRank() && primaryExpiresAt <= 0L) {
            db.deletePlayerRankAsync(uuid);
        } else {
            db.savePlayerRankAsync(uuid, name != null ? name : "", resolved.getId(), primaryExpiresAt);
        }

        Rank resolvedSuffix = (suffixRankId != null && !suffixRankId.isBlank()) ? getRank(suffixRankId) : null;
        if (resolvedSuffix == null || (suffixExpiresAt > 0L && now >= suffixExpiresAt)) {
            activeSuffixRanks.remove(uuid);
            db.deletePlayerSuffixRankAsync(uuid);
        } else {
            PlayerRankData newSuffix = new PlayerRankData(uuid, resolvedSuffix.getId(), suffixExpiresAt);
            if (Bukkit.getPlayer(uuid) != null) {
                activeSuffixRanks.put(uuid, newSuffix);
            }
            db.savePlayerSuffixRankAsync(uuid, resolvedSuffix.getId(), suffixExpiresAt);
        }

        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            plugin.refreshPlayerVisualsAndPermissions(online);
        }
    }

    /**
     * Collects all online & offline players currently holding any rank marked {@code is-staff: true}.
     */
    public List<StaffMemberInfo> getAllStaffMembers() {
        Map<UUID, StaffMemberInfo> map = new LinkedHashMap<>();
        long now = System.currentTimeMillis();

        for (DatabaseManager.StoredRankRow row : db.loadAllPlayerRanks().values()) {
            if (row.expiresAt() > 0L && now >= row.expiresAt()) {
                continue;
            }
            Rank rank = getRank(row.rankId());
            if (rank != null && rank.isStaff()) {
                Player online = Bukkit.getPlayer(row.uuid());
                String name = online != null ? online.getName() : row.lastName();
                if (name == null || name.isBlank()) {
                    OfflinePlayer op = Bukkit.getOfflinePlayer(row.uuid());
                    name = op.getName() != null ? op.getName() : row.uuid().toString().substring(0, 8);
                }
                map.put(row.uuid(), new StaffMemberInfo(row.uuid(), name, rank, row.expiresAt(), online != null));
            }
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            Rank rank = getPlayerRank(online.getUniqueId());
            if (rank.isStaff()) {
                PlayerRankData data = getPlayerRankData(online.getUniqueId());
                map.put(online.getUniqueId(), new StaffMemberInfo(online.getUniqueId(), online.getName(), rank, data.getExpiresAt(), true));
            }
        }

        List<StaffMemberInfo> result = new ArrayList<>(map.values());
        result.sort(Comparator
                .comparing((StaffMemberInfo s) -> !s.isOnline())
                .thenComparing(Comparator.comparingInt((StaffMemberInfo s) -> s.getRank().getWeight()).reversed())
                .thenComparing(StaffMemberInfo::getName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }
}
