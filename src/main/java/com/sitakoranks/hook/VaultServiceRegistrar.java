package com.sitakoranks.hook;

import com.sitakoranks.SitakoRanksPlugin;
import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.plugin.ServicePriority;

/**
 * Safely registers and unregisters Vault {@link Permission} and {@link Chat} services
 * only when Vault is installed on the server.
 */
public final class VaultServiceRegistrar {

    private SitakoVaultPermission permissionProvider;
    private SitakoVaultChat chatProvider;

    public void register(SitakoRanksPlugin plugin) {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            return;
        }
        try {
            permissionProvider = new SitakoVaultPermission(plugin);
            chatProvider = new SitakoVaultChat(plugin, permissionProvider);
            Bukkit.getServicesManager().register(Permission.class, permissionProvider, plugin, ServicePriority.Highest);
            Bukkit.getServicesManager().register(Chat.class, chatProvider, plugin, ServicePriority.Highest);
            plugin.getLogger().info("Registered SitakoRanks as Vault Permission & Chat provider.");
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not register Vault Permission/Chat provider: " + t.getMessage());
        }
    }

    public void unregister(SitakoRanksPlugin plugin) {
        try {
            if (permissionProvider != null) {
                Bukkit.getServicesManager().unregister(Permission.class, permissionProvider);
                permissionProvider = null;
            }
            if (chatProvider != null) {
                Bukkit.getServicesManager().unregister(Chat.class, chatProvider);
                chatProvider = null;
            }
        } catch (Throwable ignored) {
        }
    }
}
