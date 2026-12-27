package com.sitakoranks.command;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.gui.RankPermGUI;
import com.sitakoranks.model.PlayerRankData;
import com.sitakoranks.model.Rank;
import com.sitakoranks.permission.PermissionResolver;
import com.sitakoranks.util.TextUtil;
import com.sitakoranks.util.TimeUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code /rank <set|reset|info|list|reload>} command with tab-completion, alias support, and hierarchy guards.
 */
public class RankCommand implements CommandExecutor, TabCompleter {

    private final SitakoRanksPlugin plugin;

    public RankCommand(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("sitakoranks.admin")) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.no-permission", "<red>You do not have permission to execute this command.</red>")));
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "set" -> handleSet(sender, args);
            case "suffix" -> handleSuffix(sender, args);
            case "reset" -> handleReset(sender, args);
            case "info" -> handleInfo(sender, args);
            case "list" -> handleList(sender);
            case "perm" -> handleRankPerm(sender, args);
            case "perms" -> handleRankPermsGuiShortcut(sender, args);
            case "checkperm" -> handleCheckPerm(sender, args);
            case "reload" -> handleReload(sender);
            default -> sendHelp(sender);
        }
        return true;
    }

    private void handleSet(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Usage: /rank set <player> <rank> [duration]</yellow>"));
            return;
        }

        OfflinePlayer target = resolvePlayer(args[1]);
        if (target == null) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.player-not-found", "<red>Player <yellow>{player}</yellow> was not found.</red>")
                    .replace("{player}", args[1])));
            return;
        }

        Rank newRank = plugin.getRankManager().getRank(args[2]);
        if (newRank == null) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.rank-not-found", "<red>Rank <yellow>{rank}</yellow> does not exist.</red>")
                    .replace("{rank}", args[2])));
            return;
        }

        // Hierarchy guard for non-console players without sitakoranks.bypass
        if (sender instanceof Player admin && !admin.hasPermission("sitakoranks.bypass")) {
            if (admin.getUniqueId().equals(target.getUniqueId())) {
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>You cannot modify your own rank without sitakoranks.bypass.</red>"));
                return;
            }
            Rank adminRank = plugin.getRankManager().getPlayerRank(admin.getUniqueId());
            Rank targetCurr = plugin.getRankManager().getPlayerRank(target.getUniqueId());
            if (targetCurr.getWeight() >= adminRank.getWeight() || newRank.getWeight() >= adminRank.getWeight()) {
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>You cannot assign or modify a rank equal to or higher than your own.</red>"));
                return;
            }
        }

        long durationMs = 0L;
        if (args.length >= 4) {
            durationMs = TimeUtil.parseDurationMillis(args[3]);
            if (durationMs < 0L) {
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                        "messages.invalid-duration", "<red>Invalid duration format. Examples: 30d, 12h, 45m.</red>")));
                return;
            }
        }

        String targetName = target.getName() != null ? target.getName() : args[1];
        plugin.getRankManager().setRank(target.getUniqueId(), targetName, newRank, durationMs);

        Component rankComp = plugin.getAnimationManager().getStaticRank(newRank);
        String durationText = durationMs > 0L ? "for " + TimeUtil.formatDuration(durationMs) : "permanently";

        String successMsg = plugin.getConfig().getString(
                "messages.rank-set-success",
                "<green>Successfully set rank of <white>{player}</white> to <rank> <green>{duration}!</green>"
        ).replace("{player}", targetName).replace("{duration}", durationText);
        sender.sendMessage(TextUtil.mm(plugin.getPrefix() + successMsg, TextUtil.rankTag(rankComp)));

        if (target.isOnline() && target.getPlayer() != null) {
            String notifyMsg = plugin.getConfig().getString(
                    "messages.rank-set-notify",
                    "<gold>✦ <green>Your rank has been updated to <rank> <green>{duration}!</green>"
            ).replace("{duration}", durationText);
            target.getPlayer().sendMessage(TextUtil.mm(plugin.getPrefix() + notifyMsg, TextUtil.rankTag(rankComp)));
        }

        String bcTpl = plugin.getConfig().getString("messages.rank-broadcast", "");
        if (bcTpl != null && !bcTpl.isBlank()) {
            Bukkit.broadcast(TextUtil.mm(bcTpl.replace("{player}", targetName), TextUtil.rankTag(rankComp)));
        }
    }

    private void handleSuffix(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Usage: /rank suffix <set|clear> <player> [rank] [duration]</yellow>"));
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        OfflinePlayer target = resolvePlayer(args[2]);
        if (target == null) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Player <yellow>" + args[2] + "</yellow> was not found.</red>"));
            return;
        }
        String targetName = target.getName() != null ? target.getName() : args[2];

        if (action.equals("clear") || action.equals("remove") || action.equals("reset")) {
            plugin.getRankManager().clearSuffixRank(target.getUniqueId());
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>Cleared suffix rank for <white>" + targetName + "</white>.</green>"));
            if (target.isOnline() && target.getPlayer() != null) {
                target.getPlayer().sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Your secondary suffix rank has been removed.</yellow>"));
            }
            return;
        }

        if (!action.equals("set") || args.length < 4) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Usage: /rank suffix set <player> <rank> [duration]</yellow>"));
            return;
        }

        Rank suffixRank = plugin.getRankManager().getRank(args[3]);
        if (suffixRank == null) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Rank <yellow>" + args[3] + "</yellow> does not exist.</red>"));
            return;
        }

        if (sender instanceof Player admin && !admin.hasPermission("sitakoranks.bypass")) {
            Rank adminRank = plugin.getRankManager().getPlayerRank(admin.getUniqueId());
            if (suffixRank.getWeight() >= adminRank.getWeight()) {
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>You cannot assign a suffix rank equal to or higher than your own rank.</red>"));
                return;
            }
        }

        long durationMs = 0L;
        if (args.length >= 5 && !args[4].equalsIgnoreCase("perm")) {
            durationMs = TimeUtil.parseDurationMillis(args[4]);
            if (durationMs < 0L) {
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Invalid duration format. Examples: 30d, 12h, 45m.</red>"));
                return;
            }
        }

        plugin.getRankManager().setSuffixRank(target.getUniqueId(), suffixRank, durationMs);
        Component suffixComp = plugin.getAnimationManager().getStaticRank(suffixRank);
        String durationText = durationMs > 0L ? "for " + TimeUtil.formatDuration(durationMs) : "permanently";

        sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                + "<green>Assigned suffix rank <rank> <green>to <white>" + targetName + "</white> " + durationText + "!</green>",
                TextUtil.rankTag(suffixComp)));
        if (target.isOnline() && target.getPlayer() != null) {
            target.getPlayer().sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<gold>✦ <green>You now also have the suffix rank <rank> <green>" + durationText + "!</green>",
                    TextUtil.rankTag(suffixComp)));
        }
    }

    private void handleReset(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Usage: /rank reset <player></yellow>"));
            return;
        }
        OfflinePlayer target = resolvePlayer(args[1]);
        if (target == null) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.player-not-found", "<red>Player <yellow>{player}</yellow> was not found.</red>")
                    .replace("{player}", args[1])));
            return;
        }
        String targetName = target.getName() != null ? target.getName() : args[1];
        plugin.getRankManager().resetRank(target.getUniqueId(), targetName);

        sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                "messages.rank-reset-success", "<green>Successfully reset <white>{player}</white> to Default rank.</green>")
                .replace("{player}", targetName)));

        if (target.isOnline() && target.getPlayer() != null) {
            target.getPlayer().sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.rank-reset-notify", "<yellow>Your rank has been reset to Member.</yellow>")));
        }
    }

    private void handleInfo(CommandSender sender, String[] args) {
        OfflinePlayer target;
        if (args.length >= 2) {
            target = resolvePlayer(args[1]);
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Usage: /rank info <player></yellow>"));
            return;
        }

        if (target == null) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Player not found.</red>"));
            return;
        }

        String name = target.getName() != null ? target.getName() : target.getUniqueId().toString();
        PlayerRankData data = plugin.getRankManager().getPlayerRankData(target.getUniqueId());
        Rank rank = plugin.getRankManager().getPlayerRank(target.getUniqueId());
        long coins = plugin.getCoinManager().getCoins(target.getUniqueId());
        int customPerms = plugin.getPermissionManager().getCustomPermissions(target.getUniqueId()).size();

        sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
        sender.sendMessage(TextUtil.mm("<gradient:#9863E7:#00CCFF><bold>Player Rank Info:</bold></gradient> <white>" + name + "</white>"));
        sender.sendMessage(TextUtil.mm("<gray>Rank:</gray> <rank> <dark_gray>(" + rank.getId() + ", weight " + rank.getWeight() + ")</dark_gray>",
                TextUtil.rankTag(plugin.getAnimationManager().getStaticRank(rank))));
        sender.sendMessage(TextUtil.mm("<gray>Duration:</gray> <yellow>" + TimeUtil.formatRemaining(data.getExpiresAt()) + "</yellow>"));
        Rank suffixRank = plugin.getRankManager().getPlayerSuffixRank(target.getUniqueId());
        PlayerRankData suffixData = plugin.getRankManager().getPlayerSuffixRankData(target.getUniqueId());
        if (suffixRank != null) {
            sender.sendMessage(TextUtil.mm("<gray>Suffix Rank:</gray> <rank> <dark_gray>(" + suffixRank.getId()
                    + ", " + TimeUtil.formatRemaining(suffixData != null ? suffixData.getExpiresAt() : 0L) + ")</dark_gray>",
                    TextUtil.rankTag(plugin.getAnimationManager().getStaticRank(suffixRank))));
        } else {
            sender.sendMessage(TextUtil.mm("<gray>Suffix Rank:</gray> <dark_gray>None</dark_gray>"));
        }
        sender.sendMessage(TextUtil.mm("<gray>Store Coins:</gray> <gold>" + coins + "</gold>"));
        sender.sendMessage(TextUtil.mm("<gray>Custom Perms:</gray> <aqua>" + customPerms + "</aqua>"));
        sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
    }

    private void handleList(CommandSender sender) {
        sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
        sender.sendMessage(TextUtil.mm("<gradient:#9863E7:#00CCFF><bold>SitakoRanks (" + plugin.getRankManager().getAllRanks().size() + " ranks)</bold></gradient>"));
        for (Rank rank : plugin.getRankManager().getRanksSortedByWeightDesc()) {
            String staffTag = rank.isStaff() ? " <gold>[STAFF]</gold>" : "";
            sender.sendMessage(TextUtil.mm(
                    "<dark_gray>• </dark_gray><white>" + rank.getId() + "</white> <dark_gray>(</dark_gray><gray>w:" + rank.getWeight()
                            + "</gray><dark_gray>)</dark_gray> <dark_gray>»</dark_gray> <rank>" + staffTag,
                    TextUtil.rankTag(plugin.getAnimationManager().getStaticRank(rank))
            ));
        }
        sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
    }

    private void handleRankPermsGuiShortcut(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Use /rank perm <rank> list [search] from console.</yellow>"));
            return;
        }
        if (args.length >= 2) {
            Rank rank = plugin.getRankManager().getRank(args[1]);
            if (rank != null) {
                RankPermGUI.openRankPermissions(plugin, player, rank, 0);
                return;
            }
        }
        RankPermGUI.openRankSelector(plugin, player, 0);
    }

    private void handleRankPerm(CommandSender sender, String[] args) {
        if (args.length < 2) {
            if (sender instanceof Player player) {
                RankPermGUI.openRankSelector(plugin, player, 0);
                return;
            }
            sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<yellow>Usage: /rank perm <rank> <add|remove|list|effective|gui> [node|search]</yellow>"));
            return;
        }
        Rank rank = plugin.getRankManager().getRank(args[1]);
        if (rank == null) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.rank-not-found", "<red>Rank <yellow>{rank}</yellow> does not exist.</red>")
                    .replace("{rank}", args[1])));
            return;
        }

        String action = args.length >= 3 ? args[2].toLowerCase(Locale.ROOT) : (sender instanceof Player ? "gui" : "list");
        switch (action) {
            case "gui" -> {
                if (sender instanceof Player player) {
                    RankPermGUI.openRankPermissions(plugin, player, rank, 0);
                } else {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Only players can open the GUI.</red>"));
                }
            }
            case "add" -> {
                if (args.length < 4) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                            + "<yellow>Usage: /rank perm " + rank.getId() + " add <node|-node></yellow>"));
                    return;
                }
                String node = args[3].trim();
                if (plugin.getRankManager().addRankPermission(rank.getId(), node)) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                            + "<green>Saved <white>" + node + "</white> on rank <yellow>" + rank.getId()
                            + "</yellow> and refreshed online players!</green>"));
                } else {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Invalid permission node.</red>"));
                }
            }
            case "remove", "del", "delete" -> {
                if (args.length < 4) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                            + "<yellow>Usage: /rank perm " + rank.getId() + " remove <node></yellow>"));
                    return;
                }
                String node = args[3].trim();
                if (plugin.getRankManager().removeRankPermission(rank.getId(), node)) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                            + "<green>Removed <white>" + node + "</white> from rank <yellow>" + rank.getId()
                            + "</yellow> and refreshed online players!</green>"));
                } else {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                            + "<red>Permission <white>" + node + "</white> was not directly on rank <yellow>" + rank.getId() + "</yellow>.</red>"));
                }
            }
            case "list" -> {
                String filter = args.length >= 4 ? args[3].toLowerCase(Locale.ROOT) : "";
                List<String> matched = new ArrayList<>();
                for (String p : rank.getPermissions()) {
                    if (filter.isEmpty() || p.toLowerCase(Locale.ROOT).contains(filter)) {
                        matched.add(p);
                    }
                }
                sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
                sender.sendMessage(TextUtil.mm("<gradient:#00FF5A:#FFD700><bold>" + rank.getId().toUpperCase()
                        + " Own Perms</bold></gradient> <gray>(" + matched.size() + ")</gray>")
                        .append(TextUtil.mm(" <green>[+ Add]</green>")
                                .clickEvent(ClickEvent.suggestCommand("/rank perm " + rank.getId() + " add "))
                                .hoverEvent(HoverEvent.showText(TextUtil.mm("<yellow>Click to add a permission</yellow>"))))
                        .append(TextUtil.mm(" <aqua>[GUI]</aqua>")
                                .clickEvent(ClickEvent.runCommand("/rank perm " + rank.getId() + " gui"))
                                .hoverEvent(HoverEvent.showText(TextUtil.mm("<yellow>Open interactive GUI</yellow>")))));
                int limit = Math.min(matched.size(), 30);
                for (int i = 0; i < limit; i++) {
                    String raw = matched.get(i);
                    PermissionResolver.ParsedRule pr = PermissionResolver.normalizeRawNode(raw);
                    String color = pr.value() ? "<green>+ " : "<red>- ";
                    Component row = TextUtil.mm(color + pr.node() + (pr.value() ? "</green>" : "</red>"))
                            .append(TextUtil.mm(" <dark_gray>[</dark_gray><red>✖</red><dark_gray>]</dark_gray>")
                                    .clickEvent(ClickEvent.runCommand("/rank perm " + rank.getId() + " remove " + pr.node()))
                                    .hoverEvent(HoverEvent.showText(TextUtil.mm("<red>Click to remove " + pr.node() + "</red>"))));
                    sender.sendMessage(row);
                }
                if (matched.size() > limit) {
                    sender.sendMessage(TextUtil.mm("<gray>... +" + (matched.size() - limit)
                            + " more. Use <yellow>/rank perm " + rank.getId() + " gui</yellow> or filter with a keyword.</gray>"));
                }
                sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
            }
            case "effective" -> {
                String filter = args.length >= 4 ? args[3].toLowerCase(Locale.ROOT) : "";
                PermissionResolver.ResolvedPermissionTable table =
                        PermissionResolver.buildTable(rank, plugin.getRankManager().getRanksMap(), null);
                List<Map.Entry<String, Boolean>> matched = new ArrayList<>();
                for (Map.Entry<String, Boolean> e : table.flattenEffectiveNodes().entrySet()) {
                    if (filter.isEmpty() || e.getKey().contains(filter)) {
                        matched.add(e);
                    }
                }
                sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
                sender.sendMessage(TextUtil.mm("<gradient:#00FF5A:#FFD700><bold>" + rank.getId().toUpperCase()
                        + " Effective Perms (Own + Inherited)</bold></gradient> <gray>(" + matched.size() + ")</gray>"));
                int limit = Math.min(matched.size(), 30);
                for (int i = 0; i < limit; i++) {
                    Map.Entry<String, Boolean> e = matched.get(i);
                    boolean val = Boolean.TRUE.equals(e.getValue());
                    sender.sendMessage(TextUtil.mm((val ? "<green>+ " : "<red>- ") + e.getKey() + (val ? "</green>" : "</red>")));
                }
                if (matched.size() > limit) {
                    sender.sendMessage(TextUtil.mm("<gray>... +" + (matched.size() - limit)
                            + " more. Add a keyword like <yellow>/rank perm " + rank.getId() + " effective ab.</yellow></gray>"));
                }
                sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
            }
            default -> sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<yellow>Usage: /rank perm <rank> <add|remove|list|effective|gui> [node|search]</yellow>"));
        }
    }

    private void handleCheckPerm(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Usage: /rank checkperm <player> <permission></yellow>"));
            return;
        }
        OfflinePlayer target = resolvePlayer(args[1]);
        if (target == null) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Player not found.</red>"));
            return;
        }
        String name = target.getName() != null ? target.getName() : args[1];
        String node = args[2].trim();
        Rank rank = plugin.getRankManager().getPlayerRank(target.getUniqueId());
        PermissionResolver.MatchResult match = plugin.getPermissionManager().explainPermission(target.getUniqueId(), node);

        String bukkitLive = "";
        if (target.isOnline() && target.getPlayer() != null) {
            boolean liveHas = target.getPlayer().hasPermission(node);
            bukkitLive = " <dark_gray>|</dark_gray> <gray>Live hasPermission:</gray> "
                    + (liveHas ? "<green>TRUE</green>" : "<red>FALSE</red>");
        }

        if (match != null) {
            String valStr = match.value() ? "<green><bold>TRUE</bold></green>" : "<red><bold>FALSE</bold></red>";
            sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<white>" + name + "</white> <dark_gray>(" + rank.getId() + ")</dark_gray> <aqua>" + node
                    + "</aqua> <dark_gray>=</dark_gray> " + valStr
                    + " <gray>via</gray> <yellow>" + match.source() + "</yellow> <dark_gray>[" + match.matchedRule() + "]</dark_gray>"
                    + bukkitLive));
        } else {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<white>" + name + "</white> <dark_gray>(" + rank.getId() + ")</dark_gray> <aqua>" + node
                    + "</aqua> <dark_gray>=</dark_gray> <yellow>UNSET (uses Bukkit default)</yellow>" + bukkitLive));
        }
    }

    private void handleReload(CommandSender sender) {
        plugin.reloadAll();
        sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                "messages.reload-success", "<green>SitakoRanks reloaded successfully!</green>")));
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
        sender.sendMessage(TextUtil.mm("<gradient:#9863E7:#00CCFF><bold>SitakoRanks Commands</bold></gradient>"));
        sender.sendMessage(TextUtil.mm("<yellow>/rank set <player> <rank> [duration]</yellow> <gray>- Assign primary rank (e.g. 30d)</gray>"));
        sender.sendMessage(TextUtil.mm("<yellow>/rank suffix set <player> <rank> [duration]</yellow> <gray>- Assign secondary/suffix rank (e.g. builder/sponsor)</gray>"));
        sender.sendMessage(TextUtil.mm("<yellow>/rank suffix clear <player></yellow> <gray>- Remove secondary/suffix rank</gray>"));
        sender.sendMessage(TextUtil.mm("<yellow>/rank reset <player></yellow> <gray>- Reset player to Default</gray>"));
        sender.sendMessage(TextUtil.mm("<yellow>/rank info [player]</yellow> <gray>- Inspect player rank & coins</gray>"));
        sender.sendMessage(TextUtil.mm("<yellow>/rank perms [rank]</yellow> <gray>- Open interactive Rank Permissions GUI</gray>"));
        sender.sendMessage(TextUtil.mm("<yellow>/rank perm <rank> <add|remove|list|effective|gui></yellow> <gray>- Edit rank perms live</gray>"));
        sender.sendMessage(TextUtil.mm("<yellow>/rank checkperm <player> <node></yellow> <gray>- Check exact permission & rule source</gray>"));
        sender.sendMessage(TextUtil.mm("<yellow>/rank list</yellow> <gray>- Show all 25 ranks & weights</gray>"));
        sender.sendMessage(TextUtil.mm("<yellow>/rank reload</yellow> <gray>- Reload config.yml, ranks.yml & store.yml</gray>"));
        sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
    }

    public static OfflinePlayer resolvePlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null) {
            return cached;
        }
        // Allow setting ranks for offline players by name (Paper 1.20.1 standard)
        OfflinePlayer op = Bukkit.getOfflinePlayer(name);
        return op.getUniqueId() != null ? op : null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("sitakoranks.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            return filterPrefix(List.of("set", "suffix", "reset", "info", "perms", "perm", "checkperm", "list", "reload"), args[0]);
        }
        if (args[0].equalsIgnoreCase("suffix")) {
            if (args.length == 2) {
                return filterPrefix(List.of("set", "clear"), args[1]);
            }
            if (args.length == 3) {
                List<String> names = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
                return filterPrefix(names, args[2]);
            }
            if (args.length == 4 && args[1].equalsIgnoreCase("set")) {
                List<String> rankIds = new ArrayList<>();
                for (Rank r : plugin.getRankManager().getRanksSortedByWeightDesc()) rankIds.add(r.getId());
                return filterPrefix(rankIds, args[3]);
            }
            if (args.length == 5 && args[1].equalsIgnoreCase("set")) {
                return filterPrefix(List.of("perm", "1h", "12h", "1d", "7d", "30d"), args[4]);
            }
            return List.of();
        }
        if (args.length == 2 && List.of("set", "reset", "info", "checkperm").contains(args[0].toLowerCase(Locale.ROOT))) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }
            return filterPrefix(names, args[1]);
        }
        if (args.length == 2 && List.of("perm", "perms").contains(args[0].toLowerCase(Locale.ROOT))) {
            List<String> rankIds = new ArrayList<>();
            for (Rank r : plugin.getRankManager().getRanksSortedByWeightDesc()) {
                rankIds.add(r.getId());
            }
            return filterPrefix(rankIds, args[1]);
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("perm")) {
            return filterPrefix(List.of("gui", "add", "remove", "list", "effective"), args[2]);
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("perm") && args[2].equalsIgnoreCase("remove")) {
            Rank rank = plugin.getRankManager().getRank(args[1]);
            if (rank != null) {
                return filterPrefix(rank.getPermissions(), args[3]);
            }
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("set")) {
            List<String> rankIds = new ArrayList<>();
            for (Rank r : plugin.getRankManager().getRanksSortedByWeightDesc()) {
                rankIds.add(r.getId());
            }
            return filterPrefix(rankIds, args[2]);
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("set")) {
            return filterPrefix(List.of("perm", "1h", "12h", "1d", "7d", "30d"), args[3]);
        }
        return List.of();
    }

    static List<String> filterPrefix(List<String> options, String prefix) {
        String low = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String o : options) {
            if (o.toLowerCase(Locale.ROOT).startsWith(low)) {
                out.add(o);
            }
        }
        return out;
    }
}
