package com.sitakoranks.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Adventure MiniMessage & formatting helpers compatible with Paper 1.20.1.
 */
public final class TextUtil {

    public static final MiniMessage MM = MiniMessage.miniMessage();
    public static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    public static final LegacyComponentSerializer LEGACY_AMP = LegacyComponentSerializer.legacyAmpersand();

    private static final DecimalFormatSymbols US_SYMBOLS = DecimalFormatSymbols.getInstance(Locale.US);

    private TextUtil() {
    }

    public static Component mm(String template, TagResolver... resolvers) {
        if (template == null || template.isEmpty()) {
            return Component.empty();
        }
        return MM.deserialize(template, resolvers);
    }

    /**
     * Parses MiniMessage for GUI item display names/lore without default Minecraft italics.
     */
    public static Component gui(String template, TagResolver... resolvers) {
        return mm(template, resolvers).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static TagResolver rankTag(Component rankComponent) {
        return Placeholder.component("rank", rankComponent == null ? Component.empty() : rankComponent);
    }

    public static TagResolver suffixTag(Component suffixComponent) {
        return Placeholder.component("suffix", suffixComponent == null ? Component.empty() : suffixComponent);
    }

    /**
     * Renders a clean animated suffix badge {@code " [SUFFIX]"} when a secondary rank is set,
     * or {@link Component#empty()} when none is set.
     */
    public static Component formatSuffixBracket(Component animatedSuffixRank) {
        return formatSuffixBracket(animatedSuffixRank, false);
    }

    /**
     * Renders a secondary suffix badge, omitting surrounding {@code []} brackets when {@code customBadge} is true.
     */
    public static Component formatSuffixBracket(Component animatedSuffixRank, boolean customBadge) {
        if (animatedSuffixRank == null || animatedSuffixRank.equals(Component.empty())) {
            return Component.empty();
        }
        if (customBadge) {
            return Component.empty()
                    .append(Component.text(" ", NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false))
                    .append(animatedSuffixRank);
        }
        return Component.empty()
                .append(Component.text(" [", NamedTextColor.DARK_GRAY).decoration(TextDecoration.BOLD, false))
                .append(animatedSuffixRank)
                .append(Component.text("]", NamedTextColor.DARK_GRAY).decoration(TextDecoration.BOLD, false));
    }

    /**
     * Strips surrounding {@code [} and {@code ]} wrappers around {@code <rank>} in MiniMessage templates
     * so custom bitmap font badges render cleanly without text brackets.
     */
    public static String stripRankBrackets(String template) {
        if (template == null || template.isEmpty()) {
            return template;
        }
        return template
                .replace("<dark_gray>[</dark_gray><rank><dark_gray>]</dark_gray>", "<rank>")
                .replace("<gray>[</gray><rank><gray>]</gray>", "<rank>")
                .replace("[<rank>]", "<rank>");
    }

    public static String stripPhase(String displayTemplate) {
        if (displayTemplate == null) {
            return "";
        }
        return displayTemplate.replace(":%phase%", "").replace("%phase%", "0.0");
    }

    public static String plain(Component component) {
        if (component == null) {
            return "";
        }
        return PLAIN.serialize(component);
    }

    public static String formatCurrency(double amount, boolean compactHigh, double threshold, boolean stripTrailingZeros) {
        if (Double.isNaN(amount) || Double.isInfinite(amount)) {
            return "$0";
        }
        String sign = amount < 0 ? "-" : "";
        double abs = Math.abs(amount);

        if (compactHigh && abs >= threshold) {
            if (abs >= 1_000_000_000_000.0) {
                return sign + "$" + formatNumber(abs / 1_000_000_000_000.0, stripTrailingZeros) + "T";
            }
            if (abs >= 1_000_000_000.0) {
                return sign + "$" + formatNumber(abs / 1_000_000_000.0, stripTrailingZeros) + "B";
            }
            if (abs >= 1_000_000.0) {
                return sign + "$" + formatNumber(abs / 1_000_000.0, stripTrailingZeros) + "M";
            }
            if (abs >= 1_000.0) {
                return sign + "$" + formatNumber(abs / 1_000.0, stripTrailingZeros) + "K";
            }
        }
        return sign + "$" + formatNumber(abs, stripTrailingZeros);
    }

    private static String formatNumber(double value, boolean stripTrailingZeros) {
        DecimalFormat df = new DecimalFormat(stripTrailingZeros ? "#,##0.##" : "#,##0.00", US_SYMBOLS);
        return df.format(value);
    }
}
