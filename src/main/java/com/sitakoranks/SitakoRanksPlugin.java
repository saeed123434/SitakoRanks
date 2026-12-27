package com.sitakoranks;

import com.sitakoranks.animation.AnimationManager;
import com.sitakoranks.coin.CoinManager;
import com.sitakoranks.command.CoinsCommand;
import com.sitakoranks.command.PerkCommands;
import com.sitakoranks.command.PermCommand;
import com.sitakoranks.command.RankCommand;
import com.sitakoranks.command.ScoreboardCommand;
import com.sitakoranks.command.StaffListCommand;
import com.sitakoranks.command.StoreCommand;
import com.sitakoranks.database.DatabaseManager;
import com.sitakoranks.hook.EconomyHook;
import com.sitakoranks.hook.PlotHook;
import com.sitakoranks.hook.VaultServiceRegistrar;
import com.sitakoranks.listener.ChatListener;
import com.sitakoranks.listener.ChatTimestampGuard;
import com.sitakoranks.listener.DisplaySafetyListener;
import com.sitakoranks.listener.GuiListener;
import com.sitakoranks.listener.PlayerConnectionListener;
import com.sitakoranks.nametag.NametagManager;
import com.sitakoranks.permission.PermissionManager;
import com.sitakoranks.rank.RankManager;
import com.sitakoranks.scoreboard.ScoreboardAndTabManager;
import com.sitakoranks.store.StoreManager;
import com.sitakoranks.sync.ProxySyncBridge;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;
import java.util.logging.Level;

/**
 * Main entrypoint for SitakoRanks (Paper 1.20.1).
 */
public class SitakoRanksPlugin extends JavaPlugin {

    private DatabaseManager databaseManager;
    private RankManager rankManager;
    private PermissionManager permissionManager;
    private CoinManager coinManager;
    private StoreManager storeManager;
    private EconomyHook economyHook;
    private PlotHook plotHook;
    private VaultServiceRegistrar vaultServiceRegistrar;
    private AnimationManager animationManager;
    private NametagManager nametagManager;
    private ScoreboardAndTabManager scoreboardAndTabManager;
    private ProxySyncBridge proxySyncBridge;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ensureResource("ranks.yml");
        ensureResource("store.yml");
        ensureResource("players-seed.yml");

        // 1. SQLite Database
        databaseManager = new DatabaseManager(new File(getDataFolder(), "sitakoranks.db"), getLogger());
        try {
            databaseManager.init();
        } catch (SQLException e) {
            getLogger().log(Level.SEVERE, "Failed to initialize SQLite database! Disabling SitakoRanks.", e);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        // 2. Core managers
        rankManager = new RankManager(this, databaseManager);
        rankManager.loadRanks();
        rankManager.loadPlayerSeeds();

        permissionManager = new PermissionManager(this, databaseManager, rankManager);
        coinManager = new CoinManager(databaseManager);

        storeManager = new StoreManager(this);
        storeManager.load();

        economyHook = new EconomyHook(this);
        economyHook.setup();
        plotHook = new PlotHook(this);

        animationManager = new AnimationManager(this, rankManager);
        nametagManager = new NametagManager(this);
        scoreboardAndTabManager = new ScoreboardAndTabManager(this);
        proxySyncBridge = new ProxySyncBridge(this);
        proxySyncBridge.register();

        // Register SitakoRanks as Vault Permission & Chat provider (if Vault is installed)
        vaultServiceRegistrar = new VaultServiceRegistrar();
        vaultServiceRegistrar.register(this);

        // 3. Sweep any stale nametag entities left by previous crash/reload
        nametagManager.sweepOrphansInAllWorlds();

        // 4. Register listeners
        PluginManager pm = Bukkit.getPluginManager();
        pm.registerEvents(new PlayerConnectionListener(this), this);
        pm.registerEvents(new ChatListener(this), this);
        pm.registerEvents(new DisplaySafetyListener(this), this);
        pm.registerEvents(new GuiListener(this), this);
        pm.registerEvents(new ChatTimestampGuard(this), this);

        // 5. Register commands
        registerCommand("rank", new RankCommand(this));
        registerCommand("pperm", new PermCommand(this));
        registerCommand("stafflist", new StaffListCommand(this));
        registerCommand("store", new StoreCommand(this));
        registerCommand("coins", new CoinsCommand(this));
        registerCommand("sb", new ScoreboardCommand(this));

        PerkCommands perks = new PerkCommands(this);
        for (String perkCmd : new String[]{"workbench", "enderchest", "feed", "heal", "condense", "hat", "near"}) {
            registerCommand(perkCmd, perks);
        }

        // 6. Start background tasks
        animationManager.start();
        rankManager.startExpiryTask();
        // Refresh permissions 40 ticks after boot so plugins registering permissions late are covered by '*'
        Bukkit.getScheduler().runTaskLater(this, () -> permissionManager.refreshAllOnline(), 40L);

        // 7. Hydrate already-online players (supports /reload cleanly)
        for (Player player : Bukkit.getOnlinePlayers()) {
            rankManager.loadOnlinePlayer(player);
            coinManager.loadOnlinePlayer(player.getUniqueId());
            permissionManager.applyPermissions(player);
            scoreboardAndTabManager.setupPlayer(player);
            nametagManager.createOrRefresh(player);
        }

        getLogger().info("SitakoRanks v" + getDescription().getVersion() + " enabled successfully!");
    }

    @Override
    public void onDisable() {
        if (animationManager != null) {
            animationManager.stop();
        }
        if (rankManager != null) {
            rankManager.stopExpiryTask();
        }
        if (nametagManager != null) {
            nametagManager.removeAll();
        }
        if (scoreboardAndTabManager != null) {
            scoreboardAndTabManager.cleanupAll();
        }
        if (proxySyncBridge != null) {
            proxySyncBridge.unregister();
        }
        if (vaultServiceRegistrar != null) {
            vaultServiceRegistrar.unregister(this);
        }
        if (permissionManager != null) {
            permissionManager.cleanupAll();
        }
        if (databaseManager != null) {
            databaseManager.close();
        }
        getLogger().info("SitakoRanks disabled cleanly.");
    }

    public void reloadAll() {
        reloadConfig();
        rankManager.loadRanks();
        rankManager.loadPlayerSeeds();
        storeManager.load();
        economyHook.setup();
        if (plotHook != null) {
            plotHook.clearCache();
        }
        animationManager.reloadConfig();
        permissionManager.refreshAllOnline();
        scoreboardAndTabManager.refreshAllAfterReload();
        for (Player player : Bukkit.getOnlinePlayers()) {
            nametagManager.createOrRefresh(player);
        }
    }

    public void refreshPlayerVisualsAndPermissions(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        permissionManager.applyPermissions(player);
        scoreboardAndTabManager.updatePlayerVisuals(player);
        nametagManager.createOrRefresh(player);
    }

    private void ensureResource(String name) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) {
            saveResource(name, false);
        }
    }

    private void registerCommand(String name, CommandExecutor executor) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) {
            getLogger().warning("Command '" + name + "' is missing from plugin.yml!");
            return;
        }
        cmd.setExecutor(executor);
        if (executor instanceof TabCompleter tc) {
            cmd.setTabCompleter(tc);
        }
    }

    public String getPrefix() {
        return getConfig().getString("messages.prefix",
                "<dark_gray>[<gradient:#9863E7:#00CCFF>SitakoRanks</gradient>]</dark_gray> ");
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public RankManager getRankManager() {
        return rankManager;
    }

    public PermissionManager getPermissionManager() {
        return permissionManager;
    }

    public CoinManager getCoinManager() {
        return coinManager;
    }

    public StoreManager getStoreManager() {
        return storeManager;
    }

    public EconomyHook getEconomyHook() {
        return economyHook;
    }

    public PlotHook getPlotHook() {
        return plotHook;
    }

    public AnimationManager getAnimationManager() {
        return animationManager;
    }

    public NametagManager getNametagManager() {
        return nametagManager;
    }

    public ScoreboardAndTabManager getScoreboardAndTabManager() {
        return scoreboardAndTabManager;
    }

    public ProxySyncBridge getProxySyncBridge() {
        return proxySyncBridge;
    }
}
