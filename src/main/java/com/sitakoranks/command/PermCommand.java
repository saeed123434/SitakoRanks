package com.sitakoranks.command;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.gui.PermGUI;
import com.sitakoranks.util.TextUtil;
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
 * {@code /pperm <add|remove|clear|info|gui> <player> [permission]} command supporting
 * both positive ({@code node}) and negated ({@code -node}) per-player overrides.
 */
public class PermCommand implements CommandExecutor, TabCompleter {

    private final SitakoRanksPlugin plugin;

    public PermCommand(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("sitakoranks.admin")) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.no-permission", "<red>No permission.</red>")));
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<yellow>Usage: /pperm <add|remove|clear|info|gui> <player> [permission]</yellow>"));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        OfflinePlayer target = RankCommand.resolvePlayer(args[1]);
        if (target == null) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Player not found.</red>"));
            return true;
        }
        String targetName = target.getName() != null ? target.getName() : args[1];

        switch (sub) {
            case "add" -> {
                if (args.length < 3) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Usage: /pperm add <player> <node|-node></yellow>"));
                    return true;
                }
                String node = args[2].trim();
                plugin.getPermissionManager().addCustomPermission(target.getUniqueId(), node);
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>Applied custom permission <white>" + node
                        + "</white> to <yellow>" + targetName + "</yellow>.</green>"));
            }
            case "remove" -> {
                if (args.length < 3) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Usage: /pperm remove <player> <node></yellow>"));
                    return true;
                }
                boolean removed = plugin.getPermissionManager().removeCustomPermission(target.getUniqueId(), args[2]);
                if (removed) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>Removed custom permission <white>" + args[2]
                            + "</white> from <yellow>" + targetName + "</yellow>.</green>"));
                } else {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Permission <white>" + args[2]
                            + "</white> was not set on <yellow>" + targetName + "</yellow>.</red>"));
                }
            }
            case "clear" -> {
                plugin.getPermissionManager().clearCustomPermissions(target.getUniqueId());
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Cleared all custom permissions for <white>"
                        + targetName + "</white>.</yellow>"));
            }
            case "info" -> {
                Map<String, Boolean> perms = plugin.getPermissionManager().getCustomPermissions(target.getUniqueId());
                sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
                sender.sendMessage(TextUtil.mm("<gradient:#9863E7:#00CCFF><bold>Custom Perms:</bold></gradient> <white>"
                        + targetName + "</white> <gray>(" + perms.size() + ")</gray>"));
                if (perms.isEmpty()) {
                    sender.sendMessage(TextUtil.mm("<gray>None set.</gray>"));
                } else {
                    for (Map.Entry<String, Boolean> e : perms.entrySet()) {
                        String color = Boolean.TRUE.equals(e.getValue()) ? "<green>+ " : "<red>- ";
                        sender.sendMessage(TextUtil.mm(color + e.getKey() + (Boolean.TRUE.equals(e.getValue()) ? "</green>" : "</red>")));
                    }
                }
                sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
            }
            case "gui" -> {
                if (!(sender instanceof Player viewer)) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Only players can open the GUI.</red>"));
                    return true;
                }
                PermGUI.open(plugin, viewer, target.getUniqueId(), targetName, 0);
            }
            default -> sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<yellow>Usage: /pperm <add|remove|clear|info|gui> <player> [permission]</yellow>"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("sitakoranks.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            return RankCommand.filterPrefix(List.of("add", "remove", "clear", "info", "gui"), args[0]);
        }
        if (args.length == 2) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }
            return RankCommand.filterPrefix(names, args[1]);
        }
        return List.of();
    }
}
