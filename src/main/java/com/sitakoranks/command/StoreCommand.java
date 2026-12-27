package com.sitakoranks.command;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.gui.StoreGUI;
import com.sitakoranks.util.TextUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * {@code /store} command opening the rank store GUI.
 */
public class StoreCommand implements CommandExecutor {

    private final SitakoRanksPlugin plugin;

    public StoreCommand(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Only players can open /store.</red>"));
            return true;
        }
        if (!player.hasPermission("sitakoranks.store.use")) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.no-permission", "<red>No permission.</red>")));
            return true;
        }
        StoreGUI.open(plugin, player);
        return true;
    }
}
