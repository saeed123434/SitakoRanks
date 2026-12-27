package com.sitakoranks;

import com.sitakoranks.model.Rank;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CustomBadgeBracketTest {

    @Test
    void detectsCustomBitmapFontRanksAndStripsBrackets() {
        Rank pixelRank = new Rank(
                "pixeltest",
                "<!bold><!italic><white><font:takomc:ranks>\uE001</font></white>",
                "<!bold><!italic><white><font:takomc:ranks>\uE002</font></white>",
                85, "030", false, false, List.of(), List.of(), List.of()
        );
        Rank textRank = new Rank(
                "owner",
                "<bold><green>OWNER</green></bold>",
                "O",
                100, "001", false, true, List.of(), List.of(), List.of()
        );

        assertTrue(pixelRank.isCustomBadge());
        assertTrue(pixelRank.isCustomSuffixBadge());
        assertFalse(textRank.isCustomBadge());
        assertFalse(textRank.isCustomSuffixBadge());

        assertEquals(
                "<rank> <!bold><gray>{player}</gray></!bold><suffix>",
                TextUtil.stripRankBrackets("<dark_gray>[</dark_gray><rank><dark_gray>]</dark_gray> <!bold><gray>{player}</gray></!bold><suffix>")
        );

        Component bracketed = TextUtil.formatSuffixBracket(Component.text("S"), false);
        Component unbracketed = TextUtil.formatSuffixBracket(Component.text("S"), true);
        assertEquals(" [S]", TextUtil.plain(bracketed));
        assertEquals(" S", TextUtil.plain(unbracketed));
    }
}
