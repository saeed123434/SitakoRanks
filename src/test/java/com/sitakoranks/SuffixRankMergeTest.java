package com.sitakoranks;

import com.sitakoranks.database.DatabaseManager;
import com.sitakoranks.model.PlayerRankData;
import com.sitakoranks.model.Rank;
import com.sitakoranks.permission.PermissionResolver;
import com.sitakoranks.rank.RankManager;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SuffixRankMergeTest {

    @Test
    void primaryPlusSuffixRankMergesBothPermissionSetsCleanly() {
        Rank def = new Rank("default", "<gray>MEMBER</gray>", 1, "999", true, false,
                List.of(), List.of(), List.of("essentials.spawn", "-worldedit.*"));
        Rank helper = new Rank("helper", "<green>HELPER</green>", 67, "067", false, true,
                List.of(), List.of("default"), List.of("sitakomoderate.mute", "sitakomoderate.vanish"));
        Rank builder = new Rank("builder", "<aqua>BUILDER</aqua>", 58, "058", false, false,
                List.of(), List.of("default"), List.of("worldedit.*", "essentials.fly"));
        Rank sponsor = new Rank("sponsor", "<gold>SPONSOR</gold>", 50, "050", false, false,
                List.of(), List.of("default"), List.of("essentials.craft", "playerkits.kit.sponsor"));

        Map<String, Rank> all = new LinkedHashMap<>();
        all.put(def.getId(), def);
        all.put(helper.getId(), helper);
        all.put(builder.getId(), builder);
        all.put(sponsor.getId(), sponsor);

        // Staff (helper) + Builder at the same time
        var staffBuilder = PermissionResolver.buildTable(helper, builder, all, null);
        assertEquals(Boolean.TRUE, staffBuilder.evaluate("sitakomoderate.mute"));
        assertEquals(Boolean.TRUE, staffBuilder.evaluate("sitakomoderate.vanish"));
        assertEquals(Boolean.TRUE, staffBuilder.evaluate("worldedit.wand"));
        assertEquals(Boolean.TRUE, staffBuilder.evaluate("essentials.fly"));
        assertEquals(Boolean.TRUE, staffBuilder.evaluate("essentials.spawn"));

        // Staff (helper) + Sponsor at the same time
        var staffSponsor = PermissionResolver.buildTable(helper, sponsor, all, null);
        assertEquals(Boolean.TRUE, staffSponsor.evaluate("sitakomoderate.mute"));
        assertEquals(Boolean.TRUE, staffSponsor.evaluate("essentials.craft"));
        assertEquals(Boolean.TRUE, staffSponsor.evaluate("playerkits.kit.sponsor"));
    }

    @Test
    void databasePersistsAndDeletesSuffixRankIndependently(@TempDir Path tmp) throws Exception {
        DatabaseManager db = new DatabaseManager(new File(tmp.toFile(), "ranks.db"), null);
        db.init();
        try {
            UUID u = UUID.randomUUID();
            db.savePlayerRank(u, "AliStaff", "helper", 0L);
            db.savePlayerSuffixRank(u, "builder", 0L);

            PlayerRankData primary = db.loadPlayerRank(u);
            PlayerRankData suffix = db.loadPlayerSuffixRank(u);
            assertNotNull(primary);
            assertNotNull(suffix);
            assertEquals("helper", primary.getRankId());
            assertEquals("builder", suffix.getRankId());

            db.deletePlayerSuffixRank(u);
            assertNull(db.loadPlayerSuffixRank(u));
            assertEquals("helper", db.loadPlayerRank(u).getRankId());
        } finally {
            db.close();
        }
    }

    @Test
    void compactSuffixBadgesMatchExpectedShortTagsAndPreserveAnimatedGradients() throws Exception {
        try (var stream = getClass().getClassLoader().getResourceAsStream("ranks.yml")) {
            assertNotNull(stream, "ranks.yml resource must exist");
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8)
            );
            ConfigurationSection ranksSection = yaml.getConfigurationSection("ranks");
            assertNotNull(ranksSection);

            Map<String, String> expectedTags = Map.ofEntries(
                    Map.entry("owner", "O"),
                    Map.entry("h-developer", "Dev++"),
                    Map.entry("developer", "Dev+"),
                    Map.entry("jr-developer", "Dev"),
                    Map.entry("supervisor", "SV"),
                    Map.entry("manager", "Mgr"),
                    Map.entry("h-admin", "A++"),
                    Map.entry("admin", "A+"),
                    Map.entry("jr-admin", "A"),
                    Map.entry("h-moderator", "M++"),
                    Map.entry("moderator", "Mod+"),
                    Map.entry("jr-moderator", "Mod"),
                    Map.entry("h-helper", "H++"),
                    Map.entry("helper", "H+"),
                    Map.entry("jr-helper", "H"),
                    Map.entry("builder", "B"),
                    Map.entry("media", "MD"),
                    Map.entry("streamer", "ST"),
                    Map.entry("sponsor", "SP"),
                    Map.entry("partner", "P"),
                    Map.entry("god", "G"),
                    Map.entry("supreme", "S"),
                    Map.entry("legend", "L"),
                    Map.entry("elite", "E"),
                    Map.entry("hero", "HR"),
                    Map.entry("gang", "GN"),
                    Map.entry("dude", "DUDE"),
                    Map.entry("default", "M"),
                    Map.entry("mosh-azmashgahi", "MA")
            );

            assertEquals(29, ranksSection.getKeys(false).size(), "Expected all 29 ranks in 1.20.1 ranks.yml");

            for (var entry : expectedTags.entrySet()) {
                String id = entry.getKey();
                String expectedPlain = entry.getValue();
                ConfigurationSection rs = ranksSection.getConfigurationSection(id);
                assertNotNull(rs, "Missing rank section: " + id);

                String display = rs.getString("display");
                String suffixTag = rs.getString("suffix-tag");
                assertEquals(expectedPlain, suffixTag, "ranks.yml suffix-tag mismatch for " + id);

                String compact = RankManager.buildCompactSuffixDisplay(id, display, null, suffixTag);
                assertTrue(compact.contains("<gradient:"), "Compact suffix should preserve gradient for " + id);
                assertTrue(compact.contains("%phase%"), "Compact suffix should preserve animation phase for " + id);

                Component rendered = TextUtil.mm(compact.replace("%phase%", "0.25"));
                String plain = TextUtil.plain(rendered);
                assertEquals(expectedPlain, plain, "Rendered compact suffix mismatch for " + id);

                Component bracketed = TextUtil.formatSuffixBracket(rendered);
                assertEquals(" [" + expectedPlain + "]", TextUtil.plain(bracketed));

                // Fallback without suffix-tag in YAML must produce the exact same compact badge
                String fallbackCompact = RankManager.buildCompactSuffixDisplay(id, display, null, null);
                assertEquals(compact, fallbackCompact, "Fallback compact suffix mismatch for " + id);
            }
        }
    }

    @Test
    void compactSuffixSupportsCustomTagAndFullDisplayOverride() {
        String primary = "<bold><gradient:#00E5FF:#0091EA:%phase%>✦ BUILDER ✦</gradient></bold>";

        String customTag = RankManager.buildCompactSuffixDisplay("builder", primary, null, "BLD");
        assertEquals("<bold><gradient:#00E5FF:#0091EA:%phase%>BLD</gradient></bold>", customTag);

        String customFull = RankManager.buildCompactSuffixDisplay("builder", primary, "<gold>★B★</gold>", "BLD");
        assertEquals("<gold>★B★</gold>", customFull);
    }
}
