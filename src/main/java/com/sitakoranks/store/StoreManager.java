package com.sitakoranks.store;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.Rank;
import com.sitakoranks.model.StoreRankEntry;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Loads {@code store.yml} donor rank entries and executes coin-based rank purchases.
 */
public class StoreManager {

    private final SitakoRanksPlugin plugin;
    private YamlConfiguration storeConfig;
    private final Map<String, StoreRankEntry> entries = new LinkedHashMap<>();

    public StoreManager(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        File file = new File(plugin.getDataFolder(), "store.yml");
        if (!file.exists()) {
            plugin.saveResource("store.yml", false);
        }
        storeConfig = YamlConfiguration.loadConfiguration(file);
        entries.clear();

        ConfigurationSection ranksSec = storeConfig.getConfigurationSection("ranks");
        if (ranksSec == null) {
            return;
        }
        for (String key : ranksSec.getKeys(false)) {
            ConfigurationSection sec = ranksSec.getConfigurationSection(key);
            if (sec == null) {
                continue;
            }
            String id = key.toLowerCase(Locale.ROOT);
            int slot = sec.getInt("slot", 22);
            String matName = sec.getString("material", "DIAMOND");
            Material mat = Material.matchMaterial(matName);
            if (mat == null) {
                mat = Material.DIAMOND;
            }
            long price = Math.max(0L, sec.getLong("price", 10L));
            String display = sec.getString("display", "<gold>" + id.toUpperCase(Locale.ROOT) + "</gold>");
            List<String> features = sec.getStringList("features");
            entries.put(id, new StoreRankEntry(id, slot, mat, price, display, features));
        }
        plugin.getLogger().info("Loaded " + entries.size() + " store rank entries from store.yml");
    }

    public YamlConfiguration getStoreConfig() {
        return storeConfig;
    }

    public Collection<StoreRankEntry> getEntries() {
        return Collections.unmodifiableCollection(entries.values());
    }

    public StoreRankEntry getEntry(String rankId) {
        if (rankId == null) {
            return null;
        }
        return entries.get(rankId.toLowerCase(Locale.ROOT));
    }

    public String getCurrencyName() {
        return storeConfig != null ? storeConfig.getString("currency.name", "Coins") : "Coins";
    }

    public String getCurrencyUnitLabel() {
        return storeConfig != null ? storeConfig.getString("currency.unit-label", "Coins") : "Coins";
    }

    public String getCurrencySymbol() {
        return storeConfig != null ? storeConfig.getString("currency.symbol", "🪙") : "🪙";
    }

    public boolean purchaseRank(Player player, StoreRankEntry entry) {
        Rank targetRank = plugin.getRankManager().getRank(entry.getRankId());
        if (targetRank == null) {
            player.sendMessage(TextUtil.mm(getStorePrefix() + "<red>This rank is currently unavailable.</red>"));
            return false;
        }

        Rank currentRank = plugin.getRankManager().getPlayerRank(player.getUniqueId());
        Component rankComp = plugin.getAnimationManager().getStaticRank(targetRank);
        if (currentRank.getWeight() >= targetRank.getWeight()) {
            String msg = storeConfig.getString(
                    "messages.already-owned",
                    "<yellow>⚠ You already own </yellow><rank><yellow> or a higher rank!</yellow>"
            );
            player.sendMessage(TextUtil.mm(getStorePrefix() + msg, TextUtil.rankTag(rankComp)));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }

        long balance = plugin.getCoinManager().getCoins(player.getUniqueId());
        if (balance < entry.getPrice() || !plugin.getCoinManager().takeCoins(player.getUniqueId(), entry.getPrice())) {
            String msg = storeConfig.getString(
                    "messages.insufficient-coins",
                    "<red>✖ Not enough coins! Required: <gold>%price% Coins</gold>, You have: <yellow>%coins% Coins</yellow>.</red>"
            ).replace("%price%", String.valueOf(entry.getPrice()))
                    .replace("%coins%", String.valueOf(balance));
            player.sendMessage(TextUtil.mm(getStorePrefix() + msg));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }

        plugin.getRankManager().setRank(player.getUniqueId(), player.getName(), targetRank, 0L);

        String successMsg = storeConfig.getString(
                "messages.purchase-success",
                "<green>✔ Congratulations! You have unlocked </green><rank><green> permanently!</green>"
        );
        player.sendMessage(TextUtil.mm(getStorePrefix() + successMsg, TextUtil.rankTag(rankComp)));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);

        String broadcast = storeConfig.getString("messages.broadcast", "");
        if (broadcast != null && !broadcast.isBlank()) {
            Component bcComp = TextUtil.mm(
                    broadcast.replace("%player%", player.getName()),
                    TextUtil.rankTag(rankComp)
            );
            Bukkit.broadcast(bcComp);
        }
        return true;
    }

    public String getStorePrefix() {
        return storeConfig != null ? storeConfig.getString("messages.prefix", "") : "";
    }
}
