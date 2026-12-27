package com.sitakoranks.scoreboard;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.Rank;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages per-player animated sidebar scoreboards, weight-sorted tablist teams,
 * and animated tablist headers, footers, and player list names.
 */
public class ScoreboardAndTabManager {

    private static final String DEFAULT_TAB_FMT = "<dark_gray>[</dark_gray><rank><dark_gray>]</dark_gray> <white>{player}</white>";
    private static final String DEFAULT_GRAY_TAB_FMT = "<dark_gray>[</dark_gray><rank><dark_gray>]</dark_gray> <gray>{player}</gray>";
    private static final String COMPACT_TAB_FMT = "<rank> <white>{player}</white>";
    private static final String SLEEK_TAB_FMT = "<rank> <dark_gray>|</dark_gray> <gray>{player}</gray>";
    private static final Component SLEEK_SEP = Component.text(" | ", NamedTextColor.DARK_GRAY)
            .decoration(TextDecoration.BOLD, false);

    private final SitakoRanksPlugin plugin;
    private final Map<UUID, PlayerScoreboard> boards = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> sidebarToggleCache = new ConcurrentHashMap<>();
    private final Set<String> trackedFakeTeamEntries = ConcurrentHashMap.newKeySet();

    // Cached config templates & per-player static line Component caches (eliminates 95%+ of MiniMessage parsing!)
    private volatile List<String> cachedSbLines = List.of();
    private volatile List<String> cachedTabHeader = List.of();
    private volatile List<String> cachedTabFooter = List.of();
    private volatile String cachedTabNameFormat = DEFAULT_TAB_FMT;
    private volatile DateTimeFormatter cachedDateFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private final Map<UUID, Map<String, Component>> playerLineCache = new ConcurrentHashMap<>();
    private final Map<UUID, TimedPlayerSnap> playerSnapCache = new ConcurrentHashMap<>();
    private final Map<String, SplitRankLine> splitRankLineCache = new ConcurrentHashMap<>();
    private final Map<UUID, Component> lastSentTabName = new ConcurrentHashMap<>();
    private final Map<UUID, Component> lastSentTabHeader = new ConcurrentHashMap<>();
    private final Map<UUID, Component> lastSentTabFooter = new ConcurrentHashMap<>();
    private final Map<String, Component> lastSentFakeTabName = new ConcurrentHashMap<>();
    private volatile TimedGlobalSnap cachedGlobalSnap;

    // Cached reflection handles (zero Class.getMethod() in tick loop!)
    private Object cachedBankMgr;
    private Method cachedBankFmtMethod;
    private Method cachedBankTierMethod;
    private Object cachedFakeMgr;
    private Method cachedFakeCountMethod;
    private Method cachedFakeMapMethod;
    private Method cachedFakeTabMethod;

    private record GlobalSnap(String phase, String date, String tps, String online, String maxOnline) {}
    private record TimedGlobalSnap(GlobalSnap snap, long capturedAtMs) {}
    private record PlayerSnap(String playerName, String ping, String balance, String bank, String bankTier,
                              String coins, String kills, String deaths, String plot) {}
    private record TimedPlayerSnap(PlayerSnap snap, long capturedAtMs) {}
    private record SplitRankLine(Component prefix, Component suffix) {}

    public ScoreboardAndTabManager(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
        reloadTemplateCache();
    }

    public void reloadTemplateCache() {
        cachedSbLines = List.copyOf(plugin.getConfig().getStringList("scoreboard.lines"));
        cachedTabHeader = List.copyOf(plugin.getConfig().getStringList("tablist.header"));
        cachedTabFooter = List.copyOf(plugin.getConfig().getStringList("tablist.footer"));
        cachedTabNameFormat = plugin.getConfig().getString("tablist.player-name-format", DEFAULT_TAB_FMT);
        String dateFmt = plugin.getConfig().getString("scoreboard.date-format", "dd/MM/yyyy");
        try {
            cachedDateFormatter = DateTimeFormatter.ofPattern(dateFmt);
        } catch (IllegalArgumentException ex) {
            cachedDateFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        }
        playerLineCache.clear();
        playerSnapCache.clear();
        splitRankLineCache.clear();
        lastSentTabName.clear();
        lastSentTabHeader.clear();
        lastSentTabFooter.clear();
        lastSentFakeTabName.clear();
        cachedGlobalSnap = null;
        cachedBankMgr = null;
        cachedFakeMgr = null;
    }

    public boolean isScoreboardEnabledGlobally() {
        return plugin.getConfig().getBoolean("scoreboard.enabled", true);
    }

    public boolean isTablistEnabledGlobally() {
        return plugin.getConfig().getBoolean("tablist.enabled", true);
    }

    public void setupPlayer(Player player) {
        boolean pref = plugin.getDatabaseManager().isScoreboardEnabled(player.getUniqueId());
        sidebarToggleCache.put(player.getUniqueId(), pref);

        boolean showSidebar = isScoreboardEnabledGlobally() && pref;
        PlayerScoreboard psb = new PlayerScoreboard(
                player,
                plugin.getAnimationManager().getAnimatedScoreboardTitle(),
                showSidebar
        );
        boards.put(player.getUniqueId(), psb);

        syncAllTabTeams();
        updatePlayerSidebarLines(player, psb);
        updatePlayerTablist(player);
    }

    public void removePlayer(Player player) {
        boards.remove(player.getUniqueId());
        sidebarToggleCache.remove(player.getUniqueId());
        playerLineCache.remove(player.getUniqueId());
        playerSnapCache.remove(player.getUniqueId());
        lastSentTabName.remove(player.getUniqueId());
        lastSentTabHeader.remove(player.getUniqueId());
        lastSentTabFooter.remove(player.getUniqueId());
        if (plugin.getPlotHook() != null) {
            plugin.getPlotHook().invalidate(player.getUniqueId());
        }
        // Remove departed player from remaining online boards' tab teams and main scoreboard
        for (PlayerScoreboard psb : boards.values()) {
            Scoreboard sb = psb.getBukkitScoreboard();
            Team existing = sb.getEntryTeam(player.getName());
            if (existing != null) {
                existing.removeEntry(player.getName());
            }
        }
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        Team mainExisting = main.getEntryTeam(player.getName());
        if (mainExisting != null && mainExisting.getName().startsWith("sr_")) {
            mainExisting.removeEntry(player.getName());
        }
    }

    public boolean toggleSidebar(Player player) {
        boolean current = sidebarToggleCache.getOrDefault(player.getUniqueId(), true);
        boolean next = !current;
        sidebarToggleCache.put(player.getUniqueId(), next);
        plugin.getDatabaseManager().setScoreboardEnabledAsync(player.getUniqueId(), next);

        PlayerScoreboard psb = boards.get(player.getUniqueId());
        if (psb != null) {
            boolean show = isScoreboardEnabledGlobally() && next;
            psb.setSidebarVisible(show, plugin.getAnimationManager().getAnimatedScoreboardTitle());
            if (show) {
                updatePlayerSidebarLines(player, psb);
            }
        }
        return next;
    }

    public void refreshAllAfterReload() {
        reloadTemplateCache();
        GlobalSnap g = captureGlobalSnap();
        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerScoreboard psb = boards.get(player.getUniqueId());
            if (psb == null) {
                setupPlayer(player);
            } else {
                boolean pref = sidebarToggleCache.getOrDefault(player.getUniqueId(), true);
                psb.setSidebarVisible(isScoreboardEnabledGlobally() && pref,
                        plugin.getAnimationManager().getAnimatedScoreboardTitle());
                PlayerSnap pSnap = capturePlayerSnap(player);
                updatePlayerSidebarLines(player, psb, g, pSnap);
                updateTabHeaderFooter(player, g, pSnap);
                updateTabPlayerName(player, g, pSnap);
            }
        }
        syncAllTabTeams();
    }

    public boolean shouldHideVanillaNametag() {
        return plugin.getNametagManager() != null
                && plugin.getNametagManager().isEnabled()
                && plugin.getConfig().getBoolean("nametag.hide-vanilla-nametag", true);
    }

    public void syncAllTabTeams() {
        boolean hideVanilla = shouldHideVanillaNametag();
        if (!isTablistEnabledGlobally() && !hideVanilla) {
            return;
        }

        // 1. Enforce on main scoreboard as well so plugins/clients reading main teams hide vanilla tags too
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        syncTeamsOnScoreboard(main, hideVanilla);

        // 2. Enforce on every online viewer's SitakoRanks scoreboard AND their currently active scoreboard
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            PlayerScoreboard psb = boards.get(viewer.getUniqueId());
            if (psb != null) {
                syncTeamsOnScoreboard(psb.getBukkitScoreboard(), hideVanilla);
            }
            Scoreboard active = viewer.getScoreboard();
            if (active != null && active != main && (psb == null || active != psb.getBukkitScoreboard())) {
                syncTeamsOnScoreboard(active, hideVanilla);
            }
        }
    }

    private void syncTeamsOnScoreboard(Scoreboard sb, boolean hideVanilla) {
        Team.OptionStatus targetStatus = hideVanilla ? Team.OptionStatus.NEVER : Team.OptionStatus.ALWAYS;
        for (Player target : Bukkit.getOnlinePlayers()) {
            Rank rank = plugin.getRankManager().getPlayerRank(target.getUniqueId());
            assignEntryToRankTeam(sb, target.getName(), rank, targetStatus);
        }

        // Also assign active SitakoModerate FakePlayers to exact weight-sorted teams!
        Map<String, String> activeFakes = fetchActiveFakeRankMap();
        Set<String> activeNames = activeFakes.keySet();
        for (String oldFake : new HashSet<>(trackedFakeTeamEntries)) {
            if (!activeNames.contains(oldFake) && Bukkit.getPlayerExact(oldFake) == null) {
                Team existing = sb.getEntryTeam(oldFake);
                if (existing != null && existing.getName().startsWith("sr_")) {
                    existing.removeEntry(oldFake);
                }
            }
        }
        for (Map.Entry<String, String> entry : activeFakes.entrySet()) {
            String fakeName = entry.getKey();
            Rank rank = plugin.getRankManager().getRank(entry.getValue());
            if (rank == null) rank = plugin.getRankManager().getDefaultRank();
            assignEntryToRankTeam(sb, fakeName, rank, targetStatus);
            trackedFakeTeamEntries.add(fakeName);
        }
        trackedFakeTeamEntries.retainAll(activeNames);
    }

    private static void assignEntryToRankTeam(Scoreboard sb, String entryName, Rank rank, Team.OptionStatus targetStatus) {
        if (rank == null) {
            return;
        }
        String teamName = buildSortTeamName(rank);
        Team current = sb.getEntryTeam(entryName);
        if (current != null && !current.getName().equals(teamName)) {
            current.removeEntry(entryName);
        }
        Team team = sb.getTeam(teamName);
        if (team == null) {
            team = sb.registerNewTeam(teamName);
        }
        if (team.getOption(Team.Option.NAME_TAG_VISIBILITY) != targetStatus) {
            team.setOption(Team.Option.NAME_TAG_VISIBILITY, targetStatus);
        }
        if (!team.hasEntry(entryName)) {
            team.addEntry(entryName);
        }
    }

    public void tickAll(long tickCounter) {
        boolean animateTabNames = plugin.getConfig().getBoolean("animation.animate-tab-player-names", true);
        boolean sbGlobal = isScoreboardEnabledGlobally();
        boolean tabGlobal = isTablistEnabledGlobally();
        Component title = plugin.getAnimationManager().getAnimatedScoreboardTitle();

        // Periodically re-assert scoreboard ownership & team-based vanilla nametag hiding every 20 ticks (1s)
        boolean enforceBoard = plugin.getConfig().getBoolean("scoreboard.enforce-scoreboard", true);
        int configuredTickRate = Math.max(1, plugin.getConfig().getInt("animation.tick-rate", 2));
        long syncInterval = Math.max(1L, 20L / configuredTickRate);
        if (tickCounter % syncInterval == 0L) {
            if (enforceBoard) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    PlayerScoreboard psb = boards.get(player.getUniqueId());
                    if (psb != null && player.getScoreboard() != psb.getBukkitScoreboard()) {
                        player.setScoreboard(psb.getBukkitScoreboard());
                    }
                }
            }
            syncAllTabTeams();
        }

        if (Bukkit.getOnlinePlayers().isEmpty()) {
            return;
        }

        // Keep smooth 10 FPS max network cadence (every 2 ticks = 100ms) even if tick-rate is 1
        boolean updateFullBody = (configuredTickRate >= 2) || (tickCounter % 2L == 0L);
        GlobalSnap g = getCachedGlobalSnap();

        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerScoreboard psb = boards.get(player.getUniqueId());
            if (psb == null) {
                continue;
            }
            PlayerSnap pSnap = getCachedPlayerSnap(player);

            if (sbGlobal && sidebarToggleCache.getOrDefault(player.getUniqueId(), true)) {
                psb.updateTitle(title);
                if (updateFullBody) {
                    updatePlayerSidebarLines(player, psb, g, pSnap);
                }
            }

            if (tabGlobal) {
                if (updateFullBody) {
                    updateTabHeaderFooter(player, g, pSnap);
                }
                // Smart diff inside updateTabPlayerName: static ranks send 0 packets/sec, animated ranks stay smooth 10 FPS!
                if ((animateTabNames && updateFullBody) || tickCounter % syncInterval == 0L) {
                    updateTabPlayerName(player, g, pSnap);
                }
            }
        }

        // Stream smooth 10 FPS animated FakePlayer updates — ONLY for fake players whose Component actually changed!
        if (tabGlobal && ((animateTabNames && updateFullBody) || tickCounter % syncInterval == 0L)) {
            pushAnimatedFakeTabNames();
        }
    }

    public void updatePlayerVisuals(Player player) {
        GlobalSnap g = captureGlobalSnap();
        PlayerSnap pSnap = capturePlayerSnap(player);
        PlayerScoreboard psb = boards.get(player.getUniqueId());
        if (psb != null && isScoreboardEnabledGlobally()
                && sidebarToggleCache.getOrDefault(player.getUniqueId(), true)) {
            psb.updateTitle(plugin.getAnimationManager().getAnimatedScoreboardTitle());
            updatePlayerSidebarLines(player, psb, g, pSnap);
        }
        if (isTablistEnabledGlobally()) {
            updateTabHeaderFooter(player, g, pSnap);
            updateTabPlayerName(player, g, pSnap);
        }
        syncAllTabTeams();
    }

    private void updatePlayerTablist(Player player) {
        GlobalSnap g = captureGlobalSnap();
        PlayerSnap pSnap = capturePlayerSnap(player);
        updateTabHeaderFooter(player, g, pSnap);
        updateTabPlayerName(player, g, pSnap);
    }

    private void updatePlayerSidebarLines(Player player, PlayerScoreboard psb) {
        updatePlayerSidebarLines(player, psb, captureGlobalSnap(), capturePlayerSnap(player));
    }

    private void updateTabPlayerName(Player player, GlobalSnap g, PlayerSnap pSnap) {
        Rank rank = plugin.getRankManager().getPlayerRank(player.getUniqueId());
        Rank suffixRank = plugin.getRankManager().getPlayerSuffixRank(player.getUniqueId());
        Component rankComp = plugin.getAnimationManager().getAnimatedRank(rank);
        boolean customBadge = rank != null && rank.isCustomBadge();
        Component suffixComp = suffixRank != null
                ? TextUtil.formatSuffixBracket(
                        plugin.getAnimationManager().getAnimatedSuffixRank(suffixRank),
                        suffixRank.isCustomSuffixBadge())
                : Component.empty();
        String fmt = cachedTabNameFormat;
        Component rendered;
        if (SLEEK_TAB_FMT.equals(fmt)) {
            rendered = Component.empty()
                    .append(rankComp)
                    .append(SLEEK_SEP)
                    .append(Component.text(pSnap.playerName, NamedTextColor.GRAY)
                            .decoration(TextDecoration.BOLD, false));
            if (suffixRank != null) {
                rendered = rendered.append(suffixComp);
            }
        } else if (COMPACT_TAB_FMT.equals(fmt) || (customBadge && (DEFAULT_TAB_FMT.equals(fmt) || DEFAULT_GRAY_TAB_FMT.equals(fmt)))) {
            rendered = Component.empty()
                    .append(rankComp)
                    .append(Component.text(" ", NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false))
                    .append(Component.text(pSnap.playerName, NamedTextColor.GRAY)
                            .decoration(TextDecoration.BOLD, false));
            if (suffixRank != null) {
                rendered = rendered.append(suffixComp);
            }
        } else if (DEFAULT_TAB_FMT.equals(fmt) || DEFAULT_GRAY_TAB_FMT.equals(fmt)) {
            rendered = Component.empty()
                    .append(Component.text("[", NamedTextColor.DARK_GRAY).decoration(TextDecoration.BOLD, false))
                    .append(rankComp)
                    .append(Component.text("] ", NamedTextColor.DARK_GRAY).decoration(TextDecoration.BOLD, false))
                    .append(Component.text(pSnap.playerName, NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false));
            if (suffixRank != null) {
                rendered = rendered.append(suffixComp);
            }
        } else {
            String effectiveFmt = customBadge ? TextUtil.stripRankBrackets(fmt) : fmt;
            String resolved = applyPlaceholders(effectiveFmt, g, pSnap);
            rendered = TextUtil.mm(resolved, TextUtil.rankTag(rankComp), TextUtil.suffixTag(suffixComp));
            if (!resolved.contains("<suffix>") && suffixRank != null) {
                rendered = rendered.append(suffixComp);
            }
        }
        // Smart diff: skip broadcasting O(N^2) PlayerInfo packet if Tab name did NOT change!
        UUID uid = player.getUniqueId();
        if (!rendered.equals(lastSentTabName.get(uid))) {
            lastSentTabName.put(uid, rendered);
            player.playerListName(rendered);
        }
    }

    private void updateTabHeaderFooter(Player player, GlobalSnap g, PlayerSnap pSnap) {
        Rank rank = plugin.getRankManager().getPlayerRank(player.getUniqueId());
        Component rankComp = plugin.getAnimationManager().getAnimatedRank(rank);
        Component header = joinLines(player, cachedTabHeader, rankComp, g, pSnap);
        Component footer = joinLines(player, cachedTabFooter, rankComp, g, pSnap);
        UUID uid = player.getUniqueId();
        if (!header.equals(lastSentTabHeader.get(uid)) || !footer.equals(lastSentTabFooter.get(uid))) {
            lastSentTabHeader.put(uid, header);
            lastSentTabFooter.put(uid, footer);
            player.sendPlayerListHeaderAndFooter(header, footer);
        }
    }

    private void updatePlayerSidebarLines(Player player, PlayerScoreboard psb, GlobalSnap g, PlayerSnap pSnap) {
        List<String> rawLines = cachedSbLines;
        Rank rank = plugin.getRankManager().getPlayerRank(player.getUniqueId());
        Rank suffixRank = plugin.getRankManager().getPlayerSuffixRank(player.getUniqueId());
        Component rankComp = plugin.getAnimationManager().getAnimatedRank(rank);
        Component suffixComp = suffixRank != null
                ? plugin.getAnimationManager().getAnimatedSuffixRank(suffixRank)
                : Component.empty();

        List<Component> rendered = new ArrayList<>(rawLines.size());
        for (String line : rawLines) {
            rendered.add(renderCachedLine(player, line, rankComp, suffixComp, g, pSnap));
        }
        psb.updateLines(rendered);
    }

    private Component joinLines(Player player, List<String> lines, Component rankComp, GlobalSnap g, PlayerSnap pSnap) {
        if (lines == null || lines.isEmpty()) {
            return Component.empty();
        }
        Component combined = Component.empty();
        for (int i = 0; i < lines.size(); i++) {
            Component c = renderCachedLine(player, lines.get(i), rankComp, Component.empty(), g, pSnap);
            if (i > 0) {
                combined = combined.append(Component.newline());
            }
            combined = combined.append(c);
        }
        return combined;
    }

    private Component renderCachedLine(Player player, String template, Component rankComp, Component suffixComp,
                                       GlobalSnap g, PlayerSnap pSnap) {
        if (template == null || template.isEmpty()) {
            return Component.empty();
        }
        boolean hasRankTag = template.contains("<rank>");
        boolean hasSuffixTag = template.contains("<suffix>");
        boolean hasPhase = template.contains("%phase%");

        // Fast path 1: Global %phase% line with NO player placeholders (e.g. "✦ SITAKO SURVIVAL ✦", "⚡ Play.TakoMc.net ⚡")
        // -> O(1) precomputed ring buffer lookup (ZERO MiniMessage parsing!)
        if (hasPhase && !hasRankTag && !hasSuffixTag && template.indexOf('{') < 0) {
            return plugin.getAnimationManager().getPrecomputedAnimatedTemplate(template);
        }

        // Fast path 2: Simple <rank> line with NO %phase% and NO {placeholders} (e.g. "<green>┃</green> <gray>Rank:</gray> <rank>")
        // -> Pre-split prefix/suffix Component + rankComp.append() (ZERO MiniMessage parsing!)
        if (hasRankTag && !hasSuffixTag && !hasPhase && template.indexOf('{') < 0) {
            SplitRankLine split = splitRankLineCache.computeIfAbsent(template, t -> {
                int idx = t.indexOf("<rank>");
                Component pref = idx > 0 ? TextUtil.mm(t.substring(0, idx)) : Component.empty();
                Component suf = (idx + 6) < t.length() ? TextUtil.mm(t.substring(idx + 6)) : Component.empty();
                return new SplitRankLine(pref, suf);
            });
            Component out = split.prefix.append(rankComp);
            return split.suffix.equals(Component.empty()) ? out : out.append(split.suffix);
        }

        String resolved = applyPlaceholders(template, g, pSnap);
        if (hasRankTag || hasSuffixTag) {
            return TextUtil.mm(resolved, TextUtil.rankTag(rankComp), TextUtil.suffixTag(suffixComp));
        }
        if (hasPhase) {
            return TextUtil.mm(resolved);
        }
        // Static / player-data lines (Balance, Bank, Plot, Online, Ping, TPS) cached per player — 0 MiniMessage parses when unchanged!
        Map<String, Component> pCache = playerLineCache.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>());
        Component cached = pCache.get(resolved);
        if (cached != null) {
            return cached;
        }
        if (pCache.size() > 64) {
            pCache.clear();
        }
        Component built = TextUtil.mm(resolved);
        pCache.put(resolved, built);
        return built;
    }

    private GlobalSnap getCachedGlobalSnap() {
        long now = System.currentTimeMillis();
        TimedGlobalSnap cur = cachedGlobalSnap;
        if (cur != null && (now - cur.capturedAtMs) < 500L) {
            GlobalSnap s = cur.snap;
            return new GlobalSnap(plugin.getAnimationManager().getPhaseString(), s.date, s.tps, s.online, s.maxOnline);
        }
        GlobalSnap fresh = captureGlobalSnap();
        cachedGlobalSnap = new TimedGlobalSnap(fresh, now);
        return fresh;
    }

    private PlayerSnap getCachedPlayerSnap(Player player) {
        long now = System.currentTimeMillis();
        TimedPlayerSnap cur = playerSnapCache.get(player.getUniqueId());
        if (cur != null && (now - cur.capturedAtMs) < 500L) {
            return cur.snap;
        }
        PlayerSnap fresh = capturePlayerSnap(player);
        playerSnapCache.put(player.getUniqueId(), new TimedPlayerSnap(fresh, now));
        return fresh;
    }

    private GlobalSnap captureGlobalSnap() {
        String date = LocalDate.now().format(cachedDateFormatter);
        double tpsVal = 20.0;
        try {
            double[] tpsArr = Bukkit.getTPS();
            if (tpsArr != null && tpsArr.length > 0) {
                tpsVal = Math.min(20.0, tpsArr[0]);
            }
        } catch (Throwable ignored) {
        }
        String tpsStr = String.format(Locale.US, "%.1f", tpsVal);
        String online = String.valueOf(Bukkit.getOnlinePlayers().size() + fetchActiveFakeCount());
        String maxOnline = String.valueOf(Bukkit.getMaxPlayers());
        return new GlobalSnap(plugin.getAnimationManager().getPhaseString(), date, tpsStr, online, maxOnline);
    }

    private PlayerSnap capturePlayerSnap(Player player) {
        String balance = plugin.getEconomyHook().getFormattedBalance(player);
        String bankBal = fetchBankBalanceFormatted(player.getUniqueId());
        String bankTier = fetchBankTierName(player.getUniqueId());
        String coins = String.valueOf(plugin.getCoinManager().getCoins(player.getUniqueId()));
        int kills = 0;
        int deaths = 0;
        try {
            kills = player.getStatistic(Statistic.PLAYER_KILLS);
            deaths = player.getStatistic(Statistic.DEATHS);
        } catch (Throwable ignored) {
        }
        String plot = plugin.getPlotHook() != null
                ? plugin.getPlotHook().getFormattedPlot(player)
                : "<gray>Wilderness</gray>";
        return new PlayerSnap(
                player.getName(),
                String.valueOf(Math.max(0, player.getPing())),
                balance,
                bankBal,
                bankTier,
                coins,
                String.valueOf(kills),
                String.valueOf(deaths),
                plot
        );
    }

    private static String applyPlaceholders(String template, GlobalSnap g, PlayerSnap p) {
        String s = template;
        if (s.indexOf('%') >= 0) {
            s = s.replace("%phase%", g.phase);
        }
        if (s.indexOf('{') < 0) {
            return s;
        }
        return s.replace("{player}", p.playerName)
                .replace("{date}", g.date)
                .replace("{online}", g.online)
                .replace("{max_online}", g.maxOnline)
                .replace("{ping}", p.ping)
                .replace("{tps}", g.tps)
                .replace("{balance}", p.balance)
                .replace("{bank}", p.bank)
                .replace("{bank_tier}", p.bankTier)
                .replace("{coins}", p.coins)
                .replace("{kills}", p.kills)
                .replace("{deaths}", p.deaths)
                .replace("{plot}", p.plot)
                .replace("{claim}", p.plot)
                .replace("{zone}", p.plot);
    }

    // -------------------------------------------------------------------------
    // SitakoExtras Smart Bank Reflection Bridge (Cached Method Handles)
    // -------------------------------------------------------------------------

    private Object getSitakoBankManager() {
        if (cachedBankMgr != null) return cachedBankMgr;
        Plugin extras = Bukkit.getPluginManager().getPlugin("SitakoExtras");
        if (extras == null || !extras.isEnabled()) return null;
        try {
            Object mgr = extras.getClass().getMethod("getBankManager").invoke(extras);
            if (mgr != null) {
                cachedBankFmtMethod = mgr.getClass().getMethod("getFormattedBankBalance", UUID.class);
                cachedBankTierMethod = mgr.getClass().getMethod("getBankTierName", UUID.class);
                cachedBankMgr = mgr;
            }
            return mgr;
        } catch (Exception ignored) {
            return null;
        }
    }

    private String fetchBankBalanceFormatted(UUID uuid) {
        Object bm = getSitakoBankManager();
        if (bm == null || cachedBankFmtMethod == null) return "$0";
        try {
            Object res = cachedBankFmtMethod.invoke(bm, uuid);
            return res instanceof String s && !s.isBlank() ? s : "$0";
        } catch (Exception ignored) {
            cachedBankMgr = null;
            return "$0";
        }
    }

    private String fetchBankTierName(UUID uuid) {
        Object bm = getSitakoBankManager();
        if (bm == null || cachedBankTierMethod == null) return "Starter Vault";
        try {
            Object res = cachedBankTierMethod.invoke(bm, uuid);
            return res instanceof String s && !s.isBlank() ? s : "Starter Vault";
        } catch (Exception ignored) {
            cachedBankMgr = null;
            return "Starter Vault";
        }
    }

    // -------------------------------------------------------------------------
    // SitakoModerate FakePlayers Reflection Bridge (Cached Method Handles)
    // -------------------------------------------------------------------------

    private Object getFakePlayerManager() {
        if (cachedFakeMgr != null) return cachedFakeMgr;
        Plugin mod = Bukkit.getPluginManager().getPlugin("SitakoModerate");
        if (mod == null || !mod.isEnabled()) return null;
        try {
            Object mgr = mod.getClass().getMethod("getFakePlayerManager").invoke(mod);
            if (mgr != null) {
                cachedFakeCountMethod = mgr.getClass().getMethod("getActiveCount");
                cachedFakeMapMethod = mgr.getClass().getMethod("getActiveFakeRankMap");
                cachedFakeTabMethod = mgr.getClass().getMethod("updateAnimatedTabNames", Map.class);
                cachedFakeMgr = mgr;
            }
            return mgr;
        } catch (Exception ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> fetchActiveFakeRankMap() {
        Object fpm = getFakePlayerManager();
        if (fpm == null || cachedFakeMapMethod == null) return Collections.emptyMap();
        try {
            Object res = cachedFakeMapMethod.invoke(fpm);
            return (res instanceof Map<?, ?> m) ? (Map<String, String>) m : Collections.emptyMap();
        } catch (Exception ignored) {
            cachedFakeMgr = null;
            return Collections.emptyMap();
        }
    }

    private int fetchActiveFakeCount() {
        Object fpm = getFakePlayerManager();
        if (fpm == null || cachedFakeCountMethod == null) return 0;
        try {
            Object res = cachedFakeCountMethod.invoke(fpm);
            return res instanceof Number n ? n.intValue() : 0;
        } catch (Exception ignored) {
            cachedFakeMgr = null;
            return 0;
        }
    }

    private void pushAnimatedFakeTabNames() {
        Object fpm = getFakePlayerManager();
        if (fpm == null || cachedFakeTabMethod == null) return;
        Map<String, String> fakes = fetchActiveFakeRankMap();
        if (fakes.isEmpty()) return;

        String fmt = cachedTabNameFormat;
        boolean fastSleek = SLEEK_TAB_FMT.equals(fmt);
        boolean fastCompact = COMPACT_TAB_FMT.equals(fmt);
        boolean fastDefault = DEFAULT_TAB_FMT.equals(fmt) || DEFAULT_GRAY_TAB_FMT.equals(fmt);
        Map<String, Component> animated = new HashMap<>(fakes.size());
        lastSentFakeTabName.keySet().retainAll(fakes.keySet());
        for (Map.Entry<String, String> e : fakes.entrySet()) {
            String fakeName = e.getKey();
            Rank rank = plugin.getRankManager().getRank(e.getValue());
            if (rank == null) rank = plugin.getRankManager().getDefaultRank();
            Component rankComp = plugin.getAnimationManager().getAnimatedRank(rank);
            Component next;
            if (fastSleek) {
                next = Component.empty()
                        .append(rankComp)
                        .append(SLEEK_SEP)
                        .append(Component.text(fakeName, NamedTextColor.GRAY)
                                .decoration(TextDecoration.BOLD, false));
            } else if (fastCompact) {
                next = Component.empty()
                        .append(rankComp)
                        .append(Component.text(" ", NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false))
                        .append(Component.text(fakeName, NamedTextColor.GRAY)
                                .decoration(TextDecoration.BOLD, false));
            } else if (fastDefault) {
                next = Component.empty()
                        .append(Component.text("[", NamedTextColor.DARK_GRAY).decoration(TextDecoration.BOLD, false))
                        .append(rankComp)
                        .append(Component.text("] ", NamedTextColor.DARK_GRAY).decoration(TextDecoration.BOLD, false))
                        .append(Component.text(fakeName, NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false));
            } else {
                String resolved = plugin.getAnimationManager().injectPhase(fmt).replace("{player}", fakeName);
                next = TextUtil.mm(resolved, TextUtil.rankTag(rankComp), TextUtil.suffixTag(Component.empty()));
            }
            // Only send packet for fake players whose rendered Component actually changed!
            if (!next.equals(lastSentFakeTabName.get(fakeName))) {
                lastSentFakeTabName.put(fakeName, next);
                animated.put(fakeName, next);
            }
        }
        if (animated.isEmpty()) return;
        try {
            cachedFakeTabMethod.invoke(fpm, animated);
        } catch (Exception ignored) {
            cachedFakeMgr = null;
        }
    }

    public static String buildSortTeamName(Rank rank) {
        String order = rank.getTabOrder() == null ? "999" : rank.getTabOrder();
        String cleanId = rank.getId().replaceAll("[^a-zA-Z0-9_]", "");
        String raw = "sr_" + order + "_" + cleanId;
        return raw.length() > 16 ? raw.substring(0, 16) : raw;
    }

    public void cleanupAll() {
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.setScoreboard(main);
            Team existing = main.getEntryTeam(player.getName());
            if (existing != null && existing.getName().startsWith("sr_")) {
                existing.removeEntry(player.getName());
            }
        }
        boards.clear();
        sidebarToggleCache.clear();
    }
}
