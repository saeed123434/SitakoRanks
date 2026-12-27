package com.sitakoranks.listener;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.Rank;
import com.sitakoranks.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.List;

/**
 * Animated rank chat formatter with hover tooltip & click-to-pay action.
 */
public class ChatListener implements Listener {

    private final SitakoRanksPlugin plugin;

    public ChatListener(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        if (!plugin.getConfig().getBoolean("chat.enabled", true)) {
            return;
        }

        Player player = event.getPlayer();
        Rank rank = plugin.getRankManager().getPlayerRank(player.getUniqueId());
        Rank suffixRank = plugin.getRankManager().getPlayerSuffixRank(player.getUniqueId());
        Component rankComp = plugin.getAnimationManager().getAnimatedRank(rank);
        Component suffixComp = suffixRank != null
                ? TextUtil.formatSuffixBracket(
                        plugin.getAnimationManager().getAnimatedSuffixRank(suffixRank),
                        suffixRank.isCustomSuffixBadge())
                : Component.empty();
        String balance = plugin.getEconomyHook().getFormattedBalance(player);

        // Build hover tooltip
        String chatFmt = plugin.getConfig().getString(
                "chat.player-format",
                "<dark_gray>[</dark_gray><rank><dark_gray>]</dark_gray> <!bold><gray>{player}</gray></!bold><suffix>"
        );
        if (rank != null && rank.isCustomBadge()) {
            chatFmt = TextUtil.stripRankBrackets(chatFmt);
        }
        Component prefixAndName = TextUtil.mm(
                chatFmt.replace("{player}", escapeMiniMessage(player.getName())),
                TextUtil.rankTag(rankComp),
                TextUtil.suffixTag(suffixComp)
        );

        if (plugin.getConfig().getBoolean("chat.hover-tooltip.enabled", true)) {
            List<String> hoverLines = plugin.getConfig().getStringList("chat.hover-tooltip.lines");
            if (!hoverLines.isEmpty()) {
                Component hoverComp = Component.empty();
                for (int i = 0; i < hoverLines.size(); i++) {
                    String line = plugin.getAnimationManager().injectPhase(hoverLines.get(i))
                            .replace("{player}", player.getName())
                            .replace("{balance}", balance);
                    Component parsed = line.isEmpty()
                            ? Component.empty()
                            : TextUtil.mm(line, TextUtil.rankTag(rankComp), TextUtil.suffixTag(suffixComp));
                    if (i > 0) {
                        hoverComp = hoverComp.append(Component.newline());
                    }
                    hoverComp = hoverComp.append(parsed);
                }
                if (suffixRank != null) {
                    hoverComp = hoverComp.append(Component.newline()).append(
                            TextUtil.mm("<gray>Suffix Rank:</gray> <suffix>",
                                    TextUtil.suffixTag(plugin.getAnimationManager().getAnimatedRank(suffixRank))));
                }
                prefixAndName = prefixAndName
                        .hoverEvent(HoverEvent.showText(hoverComp))
                        .clickEvent(ClickEvent.suggestCommand("/pay " + player.getName() + " "));
            }
        }

        String plainMsg = TextUtil.plain(event.message());
        Component formattedMessage;
        if (player.hasPermission("sitakoranks.chat.color")) {
            formattedMessage = TextUtil.LEGACY_AMP.deserialize(plainMsg);
        } else {
            String colorTag = rank.isDefaultRank()
                    ? plugin.getConfig().getString("chat.default-message-color", "<gray>")
                    : plugin.getConfig().getString("chat.high-rank-message-color", "<white>");
            formattedMessage = TextUtil.mm(colorTag).append(Component.text(plainMsg));
        }

        Component finalPrefixAndName = prefixAndName;
        Component finalMessage = formattedMessage;
        Component separator = TextUtil.mm(" <dark_gray>»</dark_gray> ");

        event.renderer((source, sourceDisplayName, message, viewer) ->
                finalPrefixAndName.append(separator).append(finalMessage)
        );
    }

    private static String escapeMiniMessage(String input) {
        return input.replace("<", "\\<");
    }
}
