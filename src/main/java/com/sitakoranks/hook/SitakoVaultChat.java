package com.sitakoranks.hook;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.Rank;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Vault {@link Chat} provider exposing SitakoRanks rank prefixes to third-party plugins.
 * Uses a compact single-color hex prefix (&lt; 64 chars) so plugins like ajLeaderboards
 * (whose H2 {@code prefixcache} column is VARCHAR(255)) never suffer SQL truncation errors.
 */
public class SitakoVaultChat extends Chat {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Pattern HEX_PATTERN = Pattern.compile("#([0-9A-Fa-f]{6})");

    private final SitakoRanksPlugin sitako;

    public SitakoVaultChat(SitakoRanksPlugin plugin, Permission perms) {
        super(perms);
        this.sitako = plugin;
    }

    @Override
    public String getName() {
        return "SitakoRanks";
    }

    @Override
    public boolean isEnabled() {
        return sitako.isEnabled();
    }

    private String renderRankPrefix(Rank rank) {
        if (rank == null) {
            return "";
        }
        String rawDisplay = rank.getDisplay() == null ? "" : rank.getDisplay();
        Component comp = sitako.getAnimationManager() != null
                ? sitako.getAnimationManager().getStaticRank(rank)
                : TextUtil.mm(TextUtil.stripPhase(rawDisplay));
        String plain = PLAIN.serialize(comp).trim();
        if (plain.isEmpty()) {
            return "";
        }
        String colorPrefix = extractPrimaryLegacyHex(rawDisplay);
        String compact = colorPrefix + "§l" + plain + "§r ";
        return compact.length() > 120 ? compact.substring(0, 120) : compact;
    }

    private String renderCompactSuffix(Rank rank) {
        if (rank == null) {
            return "";
        }
        String rawDisplay = rank.getSuffixDisplay() == null ? "" : rank.getSuffixDisplay();
        Component comp = sitako.getAnimationManager() != null
                ? sitako.getAnimationManager().getStaticSuffixRank(rank)
                : TextUtil.mm(TextUtil.stripPhase(rawDisplay));
        String plain = PLAIN.serialize(comp).trim();
        if (plain.isEmpty()) {
            return "";
        }
        String colorPrefix = extractPrimaryLegacyHex(rawDisplay);
        return " §8[" + colorPrefix + "§l" + plain + "§r§8]";
    }

    private static String extractPrimaryLegacyHex(String miniMessage) {
        Matcher m = HEX_PATTERN.matcher(miniMessage);
        if (m.find()) {
            String hex = m.group(1).toLowerCase();
            StringBuilder sb = new StringBuilder("§x");
            for (int i = 0; i < 6; i++) {
                sb.append('§').append(hex.charAt(i));
            }
            return sb.toString();
        }
        return "§a";
    }

    @Override
    public String getPlayerPrefix(String world, OfflinePlayer player) {
        if (player == null) {
            return "";
        }
        return renderRankPrefix(sitako.getRankManager().getPlayerRank(player.getUniqueId()));
    }

    @Override
    public String getPlayerPrefix(String world, String player) {
        return getPlayerPrefix(world, resolveOffline(player));
    }

    @Override
    public void setPlayerPrefix(String world, String player, String prefix) {
    }

    @Override
    public String getPlayerSuffix(String world, OfflinePlayer player) {
        if (player == null) {
            return "";
        }
        Rank suffix = sitako.getRankManager().getPlayerSuffixRank(player.getUniqueId());
        return suffix != null ? renderCompactSuffix(suffix) : "";
    }

    @Override
    public String getPlayerSuffix(String world, String player) {
        return getPlayerSuffix(world, resolveOffline(player));
    }

    @Override
    public void setPlayerSuffix(String world, String player, String suffix) {
    }

    @Override
    public String getGroupPrefix(String world, String group) {
        return renderRankPrefix(sitako.getRankManager().getRank(group));
    }

    @Override
    public void setGroupPrefix(String world, String group, String prefix) {
    }

    @Override
    public String getGroupSuffix(String world, String group) {
        return "";
    }

    @Override
    public void setGroupSuffix(String world, String group, String suffix) {
    }

    @Override
    public int getPlayerInfoInteger(String world, String player, String node, int defaultValue) {
        return defaultValue;
    }

    @Override
    public void setPlayerInfoInteger(String world, String player, String node, int value) {
    }

    @Override
    public int getGroupInfoInteger(String world, String group, String node, int defaultValue) {
        return defaultValue;
    }

    @Override
    public void setGroupInfoInteger(String world, String group, String node, int value) {
    }

    @Override
    public double getPlayerInfoDouble(String world, String player, String node, double defaultValue) {
        return defaultValue;
    }

    @Override
    public void setPlayerInfoDouble(String world, String player, String node, double value) {
    }

    @Override
    public double getGroupInfoDouble(String world, String group, String node, double defaultValue) {
        return defaultValue;
    }

    @Override
    public void setGroupInfoDouble(String world, String group, String node, double value) {
    }

    @Override
    public boolean getPlayerInfoBoolean(String world, String player, String node, boolean defaultValue) {
        return defaultValue;
    }

    @Override
    public void setPlayerInfoBoolean(String world, String player, String node, boolean value) {
    }

    @Override
    public boolean getGroupInfoBoolean(String world, String group, String node, boolean defaultValue) {
        return defaultValue;
    }

    @Override
    public void setGroupInfoBoolean(String world, String group, String node, boolean value) {
    }

    @Override
    public String getPlayerInfoString(String world, String player, String node, String defaultValue) {
        return defaultValue;
    }

    @Override
    public void setPlayerInfoString(String world, String player, String node, String value) {
    }

    @Override
    public String getGroupInfoString(String world, String group, String node, String defaultValue) {
        return defaultValue;
    }

    @Override
    public void setGroupInfoString(String world, String group, String node, String value) {
    }

    private static OfflinePlayer resolveOffline(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        return cached != null ? cached : Bukkit.getOfflinePlayer(name);
    }
}
