package com.sitakoranks.hook;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.util.TextUtil;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * Optional Vault Economy hook. Gracefully falls back to {@code $0} if Vault or an economy plugin is absent.
 */
public class EconomyHook {

    private final SitakoRanksPlugin plugin;
    private Economy economy;

    public EconomyHook(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    public void setup() {
        economy = null;
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            plugin.getLogger().info("Vault not detected; balance placeholders will display $0.");
            return;
        }
        try {
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp != null) {
                economy = rsp.getProvider();
                plugin.getLogger().info("Hooked into Vault economy: " + economy.getName());
            } else {
                plugin.getLogger().info("Vault found, but no Economy provider is registered yet.");
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not hook Vault economy: " + t.getMessage());
            economy = null;
        }
    }

    private void ensureHooked() {
        if (economy != null) return;
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) return;
        try {
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp != null && rsp.getProvider() != null) {
                economy = rsp.getProvider();
                plugin.getLogger().info("Late-hooked into Vault economy: " + economy.getName());
            }
        } catch (Throwable ignored) {
        }
    }

    public boolean isAvailable() {
        ensureHooked();
        return economy != null;
    }

    public double getBalance(OfflinePlayer player) {
        ensureHooked();
        if (economy == null || player == null) {
            return 0.0;
        }
        try {
            return economy.getBalance(player);
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    public String getFormattedBalance(OfflinePlayer player) {
        double bal = getBalance(player);
        boolean compact = plugin.getConfig().getBoolean("economy.compact-high-amounts", true);
        double threshold = plugin.getConfig().getDouble("economy.compact-threshold", 10000.0);
        boolean strip = plugin.getConfig().getBoolean("economy.strip-trailing-zeros", true);
        return TextUtil.formatCurrency(bal, compact, threshold, strip);
    }
}
