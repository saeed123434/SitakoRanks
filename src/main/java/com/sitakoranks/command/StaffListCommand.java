package com.sitakoranks.command;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.gui.StaffListGUI;
import com.sitakoranks.model.StaffMemberInfo;
import com.sitakoranks.util.TextUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * {@code /stafflist [gui]} command displaying online and offline staff roster.
 */
public class StaffListCommand implements CommandExecutor, TabCompleter {

    private final SitakoRanksPlugin plugin;

    public StaffListCommand(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("sitakoranks.admin")) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.no-permission", "<red>No permission.</red>")));
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("gui")) {
            if (sender instanceof Player player) {
                StaffListGUI.open(plugin, player, 0);
            } else {
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Only players can open the Staff GUI.</red>"));
            }
            return true;
        }

        List<StaffMemberInfo> staff = plugin.getRankManager().getAllStaffMembers();
        sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
        sender.sendMessage(TextUtil.mm("<gradient:#9863E7:#00CCFF><bold>Sitako Staff Roster</bold></gradient> <gray>(" + staff.size() + ")</gray>"));
        if (staff.isEmpty()) {
            sender.sendMessage(TextUtil.mm("<gray>No staff members assigned yet.</gray>"));
        } else {
            for (StaffMemberInfo m : staff) {
                String dot = m.isOnline() ? "<green>●</green>" : "<red>●</red>";
                sender.sendMessage(TextUtil.mm(
                        dot + " <white>" + m.getName() + "</white> <dark_gray>-</dark_gray> <rank>",
                        TextUtil.rankTag(plugin.getAnimationManager().getStaticRank(m.getRank()))
                ));
            }
        }
        sender.sendMessage(TextUtil.mm("<gray>Tip: Use <yellow>/stafflist gui</yellow> to open the interactive roster.</gray>"));
        sender.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission("sitakoranks.admin")) {
            return RankCommand.filterPrefix(List.of("gui"), args[0]);
        }
        return List.of();
    }
}
