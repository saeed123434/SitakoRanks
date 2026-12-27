package com.sitakoranks.command;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.util.TextUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * {@code /sb [toggle]} command allowing players to toggle their sidebar scoreboard.
 */
public class ScoreboardCommand implements CommandExecutor, TabCompleter {

    private final SitakoRanksPlugin plugin;

    public ScoreboardCommand(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Only players can toggle the scoreboard.</red>"));
            return true;
        }
        if (!player.hasPermission("sitakoranks.sb.toggle")) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.no-permission", "<red>No permission.</red>")));
            return true;
        }

        boolean enabled = plugin.getScoreboardAndTabManager().toggleSidebar(player);
        String msgKey = enabled ? "messages.sb-toggled-on" : "messages.sb-toggled-off";
        String fallback = enabled ? "<green>Scoreboard has been enabled.</green>" : "<yellow>Scoreboard has been disabled.</yellow>";
        player.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(msgKey, fallback)));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return RankCommand.filterPrefix(List.of("toggle"), args[0]);
        }
        return List.of();
    }
}
