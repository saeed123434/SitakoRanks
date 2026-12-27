package com.sitakoranks;

import com.sitakoranks.animation.AnimationManager;
import com.sitakoranks.util.TextUtil;
import com.sitakoranks.util.TimeUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AnimationAndTimeUtilTest {

    private static List<Integer> extractCharColors(Component c) {
        List<Integer> out = new ArrayList<>();
        collectColors(c, c.color(), out);
        return out;
    }

    private static void collectColors(Component c, TextColor inherited, List<Integer> out) {
        TextColor eff = c.color() != null ? c.color() : inherited;
        if (c instanceof TextComponent tc && !tc.content().isEmpty()) {
            int rgb = eff != null ? eff.value() : 0xFFFFFF;
            for (int i = 0; i < tc.content().length(); i++) {
                out.add(rgb);
            }
        }
        for (Component child : c.children()) {
            collectColors(child, eff, out);
        }
    }

    private static int maxRgbDiff(List<Integer> a, List<Integer> b) {
        int m = 0;
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            int ca = a.get(i), cb = b.get(i);
            int dr = Math.abs(((ca >> 16) & 0xFF) - ((cb >> 16) & 0xFF));
            int dg = Math.abs(((ca >> 8) & 0xFF) - ((cb >> 8) & 0xFF));
            int db = Math.abs((ca & 0xFF) - (cb & 0xFF));
            m = Math.max(m, Math.max(dr, Math.max(dg, db)));
        }
        return m;
    }

    @Test
    void phaseWrapsSmoothlyWithinMiniMessageBounds() {
        double phase = -1.0;
        for (int i = 0; i < 500; i++) {
            phase = AnimationManager.advancePhase(phase, 0.02);
            assertTrue(phase >= -1.0 && phase <= 1.0, "Phase out of bounds: " + phase);
        }

        // Verify ZERO RGB loop-boundary jump across a full periodic cycle (including wraparound N-1 -> 0!)
        String[] templates = {
                "<bold><gradient:#00FF5A:#00B838:#006400:#00B838:#00FF5A:%phase%>✦ OWNER ✦</gradient></bold>",
                "<bold><gradient:#9DA7FC:#B54AFE:#C800FF:#B54AFE:#9DA7FC:%phase%>✦ SUPERVISOR ✦</gradient></bold>",
                "<gold>⚡</gold> <bold><gradient:#FFD700:#FFEE66:#00FF5A:#FFEE66:#FFD700:%phase%>PLAY.TAKOMC.NET</gradient></bold> <gold>⚡</gold>",
                "<bold><gradient:#FF0000:#00FF00:#0000FF:%phase%>OPEN-PALETTE</gradient></bold>"
        };
        int n = 50;
        for (String tpl : templates) {
            List<List<Integer>> frames = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                double p = ((double) i / n) * 2.0 - 1.0;
                frames.add(extractCharColors(AnimationManager.renderTemplateAtPhase(tpl, p)));
            }
            int worstDiff = 0;
            for (int i = 0; i < n; i++) {
                int diff = maxRgbDiff(frames.get(i), frames.get((i + 1) % n));
                worstDiff = Math.max(worstDiff, diff);
            }
            assertTrue(worstDiff <= 25, "Detected animation loop jump (worstDiff=" + worstDiff + ") for: " + tpl);
        }
    }

    @Test
    void durationParserHandlesValidAndInvalidInputs() {
        assertEquals(0L, TimeUtil.parseDurationMillis("perm"));
        assertEquals(0L, TimeUtil.parseDurationMillis("permanent"));
        assertEquals(30L * 86400_000L, TimeUtil.parseDurationMillis("30d"));
        assertEquals(12L * 3600_000L, TimeUtil.parseDurationMillis("12h"));
        assertEquals(45L * 60_000L, TimeUtil.parseDurationMillis("45m"));
        assertEquals(86400_000L + 2L * 3600_000L + 30L * 60_000L, TimeUtil.parseDurationMillis("1d2h30m"));

        assertEquals(-1L, TimeUtil.parseDurationMillis(""));
        assertEquals(-1L, TimeUtil.parseDurationMillis("abc"));
        assertEquals(-1L, TimeUtil.parseDurationMillis("-5d"));
        assertEquals(-1L, TimeUtil.parseDurationMillis("10x"));
    }

    @Test
    void durationFormatterOutputsReadableStrings() {
        assertEquals("Permanent", TimeUtil.formatDuration(0L));
        assertEquals("2d 3h", TimeUtil.formatDuration((2L * 86400L + 3L * 3600L) * 1000L));
        assertEquals("15m 30s", TimeUtil.formatDuration((15L * 60L + 30L) * 1000L));
    }

    @Test
    void currencyFormatterCompactsHighAmountsCleanly() {
        assertEquals("$0", TextUtil.formatCurrency(0.0, true, 10000.0, true));
        assertEquals("$9,500", TextUtil.formatCurrency(9500.0, true, 10000.0, true));
        assertEquals("$15.5K", TextUtil.formatCurrency(15500.0, true, 10000.0, true));
        assertEquals("$2.25M", TextUtil.formatCurrency(2_250_000.0, true, 10000.0, true));
        assertEquals("$1.5B", TextUtil.formatCurrency(1_500_000_000.0, true, 10000.0, true));
    }
}
