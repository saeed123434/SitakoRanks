package com.sitakoranks.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and formats compact duration strings like {@code 30d}, {@code 12h}, {@code 45m}, {@code 1d12h30m}, {@code perm}.
 */
public final class TimeUtil {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("(\\d+)\\s*([wdhms])", Pattern.CASE_INSENSITIVE);

    private TimeUtil() {
    }

    /**
     * Parses a duration string into milliseconds.
     *
     * @return {@code 0L} for permanent keywords ({@code perm}, {@code permanent}, {@code forever}),
     * positive milliseconds for valid durations, or {@code -1L} if invalid.
     */
    public static long parseDurationMillis(String input) {
        if (input == null || input.isBlank()) {
            return -1L;
        }
        String trimmed = input.trim().toLowerCase(Locale.ROOT);
        if (trimmed.equals("perm") || trimmed.equals("permanent") || trimmed.equals("forever") || trimmed.equals("0")) {
            return 0L;
        }

        Matcher matcher = TOKEN_PATTERN.matcher(trimmed);
        long totalMs = 0L;
        int matchedChars = 0;
        while (matcher.find()) {
            if (matcher.start() != matchedChars) {
                // Unexpected non-whitespace characters between tokens
                String gap = trimmed.substring(matchedChars, matcher.start()).trim();
                if (!gap.isEmpty()) {
                    return -1L;
                }
            }
            long value;
            try {
                value = Long.parseLong(matcher.group(1));
            } catch (NumberFormatException ex) {
                return -1L;
            }
            if (value <= 0L) {
                return -1L;
            }
            char unit = matcher.group(2).charAt(0);
            long multiplier = switch (unit) {
                case 'w' -> 7L * 24L * 60L * 60L * 1000L;
                case 'd' -> 24L * 60L * 60L * 1000L;
                case 'h' -> 60L * 60L * 1000L;
                case 'm' -> 60L * 1000L;
                case 's' -> 1000L;
                default -> -1L;
            };
            if (multiplier < 0L) {
                return -1L;
            }
            try {
                totalMs = Math.addExact(totalMs, Math.multiplyExact(value, multiplier));
            } catch (ArithmeticException ex) {
                return -1L;
            }
            matchedChars = matcher.end();
        }

        if (totalMs <= 0L || !trimmed.substring(matchedChars).trim().isEmpty()) {
            return -1L;
        }
        return totalMs;
    }

    /**
     * Formats remaining duration in milliseconds into a human-readable string.
     */
    public static String formatDuration(long millis) {
        if (millis <= 0L) {
            return "Permanent";
        }
        long totalSeconds = millis / 1000L;
        if (totalSeconds <= 0L) {
            return "<1s";
        }
        long days = totalSeconds / 86400L;
        long hours = (totalSeconds % 86400L) / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;

        StringBuilder sb = new StringBuilder();
        if (days > 0L) {
            sb.append(days).append("d ");
        }
        if (hours > 0L) {
            sb.append(hours).append("h ");
        }
        if (minutes > 0L) {
            sb.append(minutes).append("m ");
        }
        if (days == 0L && hours == 0L && (seconds > 0L || sb.length() == 0)) {
            sb.append(seconds).append("s");
        }
        return sb.toString().trim();
    }

    public static String formatRemaining(long expiresAt) {
        if (expiresAt <= 0L) {
            return "Permanent";
        }
        long remaining = expiresAt - System.currentTimeMillis();
        if (remaining <= 0L) {
            return "Expired";
        }
        return formatDuration(remaining);
    }
}
