package com.sitakoranks.command;

import com.sitakoranks.SitakoRanksPlugin;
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

/**
 * {@code /coins <set|give|take|check|reset> <player> [amount]} command.
 */
public class CoinsCommand implements CommandExecutor, TabCompleter {

    private final SitakoRanksPlugin plugin;

    public CoinsCommand(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("sitakoranks.coins.admin")) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.no-permission", "<red>No permission.</red>")));
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<yellow>Usage: /coins <set|give|take|check|reset> <player> [amount]</yellow>"));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        OfflinePlayer target = RankCommand.resolvePlayer(args[1]);
        if (target == null) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Player not found.</red>"));
            return true;
        }
        String name = target.getName() != null ? target.getName() : args[1];
        String unit = plugin.getStoreManager().getCurrencyUnitLabel();

        switch (sub) {
            case "check" -> {
                long bal = plugin.getCoinManager().getCoins(target.getUniqueId());
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<gray><white>" + name + "</white> has <gold><bold>"
                        + bal + " " + unit + "</bold></gold>.</gray>"));
            }
            case "reset" -> {
                plugin.getCoinManager().resetCoins(target.getUniqueId());
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Reset <white>" + name + "</white>'s balance to <gold>0 " + unit + "</gold>.</yellow>"));
            }
            case "set", "give", "take" -> {
                if (args.length < 3) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Usage: /coins " + sub + " <player> <amount></yellow>"));
                    return true;
                }
                long amount;
                try {
                    amount = Long.parseLong(args[2]);
                } catch (NumberFormatException ex) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Amount must be a valid whole number.</red>"));
                    return true;
                }
                if (amount < 0L) {
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Amount must be non-negative.</red>"));
                    return true;
                }

                if (sub.equals("set")) {
                    plugin.getCoinManager().setCoins(target.getUniqueId(), amount);
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>Set <white>" + name + "</white>'s balance to <gold>" + amount + " " + unit + "</gold>.</green>"));
                } else if (sub.equals("give")) {
                    long next = plugin.getCoinManager().addCoins(target.getUniqueId(), amount);
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>Gave <gold>" + amount + " " + unit
                            + "</gold> to <white>" + name + "</white> (Now: <gold>" + next + "</gold>).</green>"));
                } else {
                    long curr = plugin.getCoinManager().getCoins(target.getUniqueId());
                    long next = Math.max(0L, curr - amount);
                    plugin.getCoinManager().setCoins(target.getUniqueId(), next);
                    sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Took <gold>" + amount + " " + unit
                            + "</gold> from <white>" + name + "</white> (Now: <gold>" + next + "</gold>).</yellow>"));
                }
            }
            default -> sender.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<yellow>Usage: /coins <set|give|take|check|reset> <player> [amount]</yellow>"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("sitakoranks.coins.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            return RankCommand.filterPrefix(List.of("set", "give", "take", "check", "reset"), args[0]);
        }
        if (args.length == 2) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }
            return RankCommand.filterPrefix(names, args[1]);
        }
        if (args.length == 3 && List.of("set", "give", "take").contains(args[0].toLowerCase(Locale.ROOT))) {
            return RankCommand.filterPrefix(List.of("10", "25", "50", "100", "250"), args[2]);
        }
        return List.of();
    }
}
