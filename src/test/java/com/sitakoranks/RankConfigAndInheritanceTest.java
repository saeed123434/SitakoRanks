package com.sitakoranks;

import com.sitakoranks.animation.AnimationManager;
import com.sitakoranks.model.Rank;
import com.sitakoranks.permission.PermissionResolver;
import com.sitakoranks.rank.RankManager;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RankConfigAndInheritanceTest {

    private static Map<String, Rank> ranks;
    private static Set<String> knownNodes;
    private static YamlConfiguration storeYaml;

    @BeforeAll
    static void loadConfigs() {
        File ranksFile = new File("src/main/resources/ranks.yml");
        assertTrue(ranksFile.exists(), "ranks.yml must exist in src/main/resources");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(ranksFile);
        ConfigurationSection sec = yaml.getConfigurationSection("ranks");
        assertNotNull(sec, "ranks section must exist");

        ranks = new LinkedHashMap<>();
        for (String key : sec.getKeys(false)) {
            ConfigurationSection rs = sec.getConfigurationSection(key);
            assertNotNull(rs);
            Rank r = new Rank(
                    key,
                    rs.getString("display", ""),
                    rs.getInt("weight", 1),
                    rs.getString("tab-order", "999"),
                    rs.getBoolean("default", false),
                    rs.getBoolean("is-staff", false),
                    rs.getStringList("aliases"),
                    rs.getStringList("inherits"),
                    rs.getStringList("permissions")
            );
            ranks.put(r.getId(), r);
        }
        knownNodes = PermissionResolver.collectKnownNodes(ranks.values(), null);

        File storeFile = new File("src/main/resources/store.yml");
        assertTrue(storeFile.exists(), "store.yml must exist in src/main/resources");
        storeYaml = YamlConfiguration.loadConfiguration(storeFile);
    }

    @Test
    void loadsExactly29RanksIncludingHDeveloperJrDeveloperDudeAndMoshAzmashgahi() {
        assertEquals(29, ranks.size(), "Expected 25 LuckPerms ranks + h-developer + jr-developer + dude + mosh-azmashgahi");
        for (String oldZenith : List.of("zenith", "titanium", "cobalt", "topaz", "starter")) {
            assertFalse(ranks.containsKey(oldZenith), "Old Zenith rank should not exist: " + oldZenith);
        }
        assertTrue(ranks.containsKey("owner"));
        assertTrue(ranks.containsKey("h-developer"));
        assertTrue(ranks.get("h-developer").getAliases().contains("h-dev"));
        assertTrue(ranks.get("h-developer").getWeight() < ranks.get("owner").getWeight());
        assertTrue(ranks.get("h-developer").getWeight() > ranks.get("developer").getWeight());
        assertTrue(ranks.containsKey("jr-developer"));
        assertTrue(ranks.get("jr-developer").getAliases().contains("jr_developer"));
        assertTrue(ranks.get("jr-developer").getWeight() < ranks.get("developer").getWeight());
        assertTrue(ranks.get("jr-developer").getWeight() > ranks.get("supervisor").getWeight());
        assertTrue(ranks.containsKey("sponsor"));
        assertTrue(ranks.containsKey("default"));
        assertTrue(ranks.containsKey("dude"));
        assertTrue(ranks.get("dude").getDisplay().contains("#8B5A2B"));
        assertTrue(ranks.containsKey("mosh-azmashgahi"));
        assertTrue(ranks.get("mosh-azmashgahi").getWeight() < ranks.get("default").getWeight());
        assertEquals("029", ranks.get("mosh-azmashgahi").getTabOrder());
        assertTrue(ranks.get("sponsor").getAliases().contains("sponser"));
        assertTrue(ranks.get("default").getAliases().contains("member"));
        assertTrue(ranks.get("default").getAliases().contains("starter"));
    }

    @Test
    void everyRankHasUniqueTabOrderAndValidCyclicAnimatedGradient() {
        Set<String> seenTabOrders = new HashSet<>();
        for (Rank rank : ranks.values()) {
            assertTrue(seenTabOrders.add(rank.getTabOrder()), "Duplicate tab-order: " + rank.getTabOrder());
            assertTrue(rank.getDisplay().contains("<gradient:"), "Rank missing gradient: " + rank.getId());
            assertTrue(rank.getDisplay().contains("%phase%"), "Rank missing %phase% animation: " + rank.getId());

            for (double phase : new double[]{-1.0, -0.25, 0.0, 0.5, 1.0}) {
                Component rendered = AnimationManager.renderTemplateAtPhase(rank.getDisplay(), phase);
                String plain = TextUtil.plain(rendered);
                assertFalse(plain.isBlank(), "Rendered rank text should not be blank for " + rank.getId());
                assertFalse(plain.contains("%phase%"), "Unresolved %phase% in " + rank.getId());
                assertFalse(plain.contains("<gradient"), "Broken MiniMessage tag in " + rank.getId());
            }
        }
    }

    @Test
    void inheritanceGraphHasNoCyclesAndAllParentsExist() {
        for (Rank rank : ranks.values()) {
            for (String parentId : rank.getInherits()) {
                assertTrue(ranks.containsKey(parentId.toLowerCase(Locale.ROOT)),
                        "Missing parent rank '" + parentId + "' referenced by " + rank.getId());
            }
            List<Rank> chain = PermissionResolver.buildInheritanceChain(rank, ranks);
            assertEquals(rank.getId(), chain.get(chain.size() - 1).getId());
            assertEquals("default", chain.get(0).getId(),
                    "Every rank chain should root at default: " + rank.getId());
        }
    }

    @Test
    void defaultCannotUseSlimefunCheatOrBackCommands() {
        Map<String, Boolean> eff = PermissionResolver.resolve(ranks.get("default"), ranks, null, knownNodes);

        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(eff, "slimefun.cheat.researches"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(eff, "slimefun.command.research"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(eff, "slimefun.research.free"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(eff, "slimefun.cheat.items"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(eff, "slimefun.cheat"));

        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(eff, "essentials.back"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(eff, "essentials.back.ondeath"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(eff, "essentials.back.others"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(eff, "sitakoranks.sb.toggle"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(eff, "sitakoranks.store.use"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(eff, "sitakostream.use"));
    }

    @Test
    void donorProgressionAndFixesWorkCorrectly() {
        Map<String, Boolean> gangEff = PermissionResolver.resolve(ranks.get("gang"), ranks, null, knownNodes);
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(gangEff, "sitakoranks.chat.color"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(gangEff, "sitakoranks.perks.hat"));
        assertNotEquals(Boolean.TRUE, PermissionResolver.evaluate(gangEff, "chatmanager.format.obfuscated"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(gangEff, "slimefun.cheat.researches"));

        Map<String, Boolean> heroEff = PermissionResolver.resolve(ranks.get("hero"), ranks, null, knownNodes);
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(heroEff, "sitakoranks.perks.workbench"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(heroEff, "sitakoranks.perks.enderchest"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(heroEff, "sitakoranks.perks.condense"));

        Map<String, Boolean> eliteEff = PermissionResolver.resolve(ranks.get("elite"), ranks, null, knownNodes);
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(eliteEff, "essentials.back"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(eliteEff, "sitakoranks.perks.feed"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(eliteEff, "sitakoranks.perks.near"));

        Map<String, Boolean> godEff = PermissionResolver.resolve(ranks.get("god"), ranks, null, knownNodes);
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(godEff, "essentials.back.ondeath"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(godEff, "sitakoessentials.sethome.multiple.god"));

        Map<String, Boolean> supremeEff = PermissionResolver.resolve(ranks.get("supreme"), ranks, null, knownNodes);
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(supremeEff, "essentials.sethome.multiple.supreme"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(supremeEff, "sitakoranks.perks.heal"));
        assertTrue(ranks.get("supreme").getWeight() > ranks.get("god").getWeight(), "Supreme must be higher than God");
    }

    @Test
    void staffAndOwnerOverridesWorkCleanly() {
        Map<String, Boolean> hadminEff = PermissionResolver.resolve(ranks.get("h-admin"), ranks, null, knownNodes);
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(hadminEff, "worldguard.region.bypass.world"));

        Map<String, Boolean> managerEff = PermissionResolver.resolve(ranks.get("manager"), ranks, null, knownNodes);
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(managerEff, "worldguard.region.bypass.world"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(managerEff, "sitakoranks.admin"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(managerEff, "sitakostream.streamcontrol"));

        Map<String, Boolean> ownerEff = PermissionResolver.resolve(ranks.get("owner"), ranks, null, knownNodes);
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(ownerEff, "essentials.fly"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(ownerEff, "slimefun.cheat.researches"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(ownerEff, "sitakoranks.bypass"));
    }

    @Test
    void storeRanksAllExistInRanksYml() {
        ConfigurationSection storeRanks = storeYaml.getConfigurationSection("ranks");
        assertNotNull(storeRanks);
        assertEquals(8, storeRanks.getKeys(false).size());
        assertTrue(storeRanks.contains("partner"), "Store must contain partner rank");
        assertTrue(storeRanks.contains("sponsor"), "Store must contain sponsor rank");
        assertFalse(ranks.get("partner").getDisplay().contains("#04FF00"), "Partner rank must not be green");
        for (String id : storeRanks.getKeys(false)) {
            assertTrue(ranks.containsKey(id.toLowerCase(Locale.ROOT)), "Store rank missing from ranks.yml: " + id);
        }
    }

    @Test
    void defaultCanUseShopAhMenusRtpQuestsAndOnlyStarterKitNeverGangArmor() {
        PermissionResolver.ResolvedPermissionTable defTable =
                PermissionResolver.buildTable(ranks.get("default"), ranks, null);

        // /shop (ShopGUIPlus dynamic shop categories beat -shopguiplus.*)
        assertEquals(Boolean.TRUE, defTable.evaluate("shopguiplus.shop"));
        assertEquals(Boolean.TRUE, defTable.evaluate("shopguiplus.sell"));
        assertEquals(Boolean.TRUE, defTable.evaluate("shopguiplus.buymore"));
        assertEquals(Boolean.TRUE, defTable.evaluate("shopguiplus.shops.blocks"));
        assertEquals(Boolean.TRUE, defTable.evaluate("shopguiplus.shops.ores"));
        assertEquals(Boolean.TRUE, defTable.evaluate("shopguiplus.shops.food"));
        assertEquals(Boolean.FALSE, defTable.evaluate("shopguiplus.reload"));
        assertEquals(Boolean.FALSE, defTable.evaluate("shopguiplus.others"));

        // /ah (AuctionMaster) & CommandWhitelist & DeluxeMenus
        assertNull(defTable.evaluate("auctionmaster.open"), "Unrestricted /ah open should fall back to Bukkit default");
        assertNull(defTable.evaluate("auctionmaster.use"), "Unrestricted /ah use should fall back to Bukkit default");
        assertEquals(Boolean.FALSE, defTable.evaluate("auctionmaster.admin"));
        assertEquals(Boolean.TRUE, defTable.evaluate("essentials.warps.auction_house"));
        assertEquals(Boolean.TRUE, defTable.evaluate("commandwhitelist.group.default"));
        assertEquals(Boolean.FALSE, defTable.evaluate("commandwhitelist.admin"));
        assertEquals(Boolean.FALSE, defTable.evaluate("commandwhitelist.bypass"));
        assertNull(defTable.evaluate("deluxemenus.menu.shop"));
        assertEquals(Boolean.FALSE, defTable.evaluate("deluxemenus.admin"));

        // Other dynamic positive wildcards on default
        assertEquals(Boolean.TRUE, defTable.evaluate("betterrtp.use"));
        assertEquals(Boolean.TRUE, defTable.evaluate("betterrtp.world.world"));
        assertEquals(Boolean.TRUE, defTable.evaluate("quests.category.mining"));
        assertEquals(Boolean.TRUE, defTable.evaluate("quests.quest.kill_zombies"));
        assertEquals(Boolean.TRUE, defTable.evaluate("gsit.sit.stairs"));
        assertEquals(Boolean.TRUE, defTable.evaluate("essentials.signs.use.buy"));
        assertEquals(Boolean.TRUE, defTable.evaluate("multiverse.access.world"));
        assertEquals(Boolean.TRUE, defTable.evaluate("jobs.use"));
        assertEquals(Boolean.TRUE, defTable.evaluate("tradesystem.trade"));

        // Starter kit allowed, Gang & donor kits strictly blocked on default
        assertEquals(Boolean.TRUE, defTable.evaluate("playerkits.kit.claim_kit"));
        assertEquals(Boolean.TRUE, defTable.evaluate("playerkits.list"));
        assertEquals(Boolean.FALSE, defTable.evaluate("playerkits.kit.gang"));
        assertEquals(Boolean.FALSE, defTable.evaluate("playerkits.kit.hero"));
        assertEquals(Boolean.FALSE, defTable.evaluate("playerkits.kit.elite"));
        assertEquals(Boolean.FALSE, defTable.evaluate("playerkits.kit.god"));
        assertEquals(Boolean.FALSE, defTable.evaluate("essentials.kit"));
        assertEquals(Boolean.FALSE, defTable.evaluate("essentials.kits.gang"));

        // Gang rank DOES unlock playerkits.kit.gang while still blocking Slimefun cheats
        PermissionResolver.ResolvedPermissionTable gangTable =
                PermissionResolver.buildTable(ranks.get("gang"), ranks, null);
        assertEquals(Boolean.TRUE, gangTable.evaluate("playerkits.kit.gang"));
        assertEquals(Boolean.TRUE, gangTable.evaluate("shopguiplus.shops.ores"));
        assertEquals(Boolean.FALSE, gangTable.evaluate("slimefun.cheat.researches"));
    }

    @Test
    void helperColorsAreGreenDarkGreenAndLimeNotPinkOrPurple() {
        String hHelper = ranks.get("h-helper").getDisplay();
        String helper = ranks.get("helper").getDisplay();
        String jrHelper = ranks.get("jr-helper").getDisplay();

        assertTrue(hHelper.contains("#0B7A1E") && hHelper.contains("#32D458"), "h-helper must be dark green with visible animation");
        assertTrue(helper.contains("#00CC44") && helper.contains("#33FF77"), "helper must be green");
        assertTrue(jrHelper.contains("#88FF00") && jrHelper.contains("#CCFF55"), "jr-helper must be lime");

        assertTrue(ranks.get("jr-moderator").getDisplay().contains("#2E86DE"), "jr-moderator must be medium steel blue");
        assertTrue(ranks.get("moderator").getDisplay().contains("#1557E8"), "moderator must be blue");
        assertTrue(ranks.get("h-moderator").getDisplay().contains("#0E238A") && ranks.get("h-moderator").getDisplay().contains("#3B66F5"), "h-moderator must be dark blue with visible animation");
        assertTrue(ranks.get("streamer").getDisplay().contains("#FFFFFF") && ranks.get("streamer").getDisplay().contains("#FF2A2A"), "streamer must be white and red");

        assertTrue(ranks.get("jr-admin").getDisplay().contains("#FF8585"), "jr-admin must be light red");
        assertTrue(ranks.get("admin").getDisplay().contains("#FF1E1E"), "admin must be red");
        assertTrue(ranks.get("h-admin").getDisplay().contains("#8B0000"), "h-admin must be dark red");

        assertTrue(ranks.get("jr-developer").getDisplay().contains("#99FFE6") && ranks.get("jr-developer").getDisplay().contains("JR-DEV"), "jr-developer must be light mint-teal JR-DEV");
        assertTrue(ranks.get("developer").getDisplay().contains("#00B8A9") && ranks.get("developer").getDisplay().contains("DEV"), "developer must be medium teal DEV");
        assertTrue(ranks.get("h-developer").getDisplay().contains("#006B66") && ranks.get("h-developer").getDisplay().contains("H-DEV"), "h-developer must be deep teal H-DEV");
        assertTrue(ranks.get("jr-moderator").getDisplay().contains("JR-MOD"), "jr-moderator display should be JR-MOD");
        assertTrue(ranks.get("moderator").getDisplay().contains("MOD"), "moderator display should be MOD");
        assertTrue(ranks.get("h-moderator").getDisplay().contains("H-MOD"), "h-moderator display should be H-MOD");

        for (String oldPink : List.of("#F39DFB", "#F93FE4", "#FD00D5", "#A50080", "#C30096")) {
            assertFalse(hHelper.contains(oldPink));
            assertFalse(helper.contains(oldPink));
            assertFalse(jrHelper.contains(oldPink));
        }
    }

    @Test
    void staffAndBuilderRanksHaveFullRestoredModerationAndBuildPermissions() {
        var jrHelper = PermissionResolver.buildTable(ranks.get("jr-helper"), ranks, null);
        assertEquals(Boolean.TRUE, jrHelper.evaluate("ab.warn.temp"));
        assertEquals(Boolean.TRUE, jrHelper.evaluate("ab.check"));
        assertEquals(Boolean.TRUE, jrHelper.evaluate("ab.history"));
        assertEquals(Boolean.TRUE, jrHelper.evaluate("chatmanager.staffchat"));

        var helper = PermissionResolver.buildTable(ranks.get("helper"), ranks, null);
        assertEquals(Boolean.TRUE, helper.evaluate("ab.kick.use"));
        assertEquals(Boolean.TRUE, helper.evaluate("ab.mute.temp"));
        assertEquals(Boolean.TRUE, helper.evaluate("essentials.kick"));
        assertEquals(Boolean.TRUE, helper.evaluate("essentials.mute"));

        var hHelper = PermissionResolver.buildTable(ranks.get("h-helper"), ranks, null);
        assertEquals(Boolean.TRUE, hHelper.evaluate("ab.mute.undo"));
        assertEquals(Boolean.TRUE, hHelper.evaluate("essentials.togglejail"));

        var jrMod = PermissionResolver.buildTable(ranks.get("jr-moderator"), ranks, null);
        assertEquals(Boolean.TRUE, jrMod.evaluate("ab.ban.temp"));
        assertEquals(Boolean.TRUE, jrMod.evaluate("vulcan.alerts"));
        assertEquals(Boolean.TRUE, jrMod.evaluate("essentials.vanish"));
        assertEquals(Boolean.TRUE, jrMod.evaluate("sv.use.level1"));

        var mod = PermissionResolver.buildTable(ranks.get("moderator"), ranks, null);
        assertEquals(Boolean.TRUE, mod.evaluate("ab.mute.perma"));
        assertEquals(Boolean.TRUE, mod.evaluate("vulcan.freeze"));
        assertEquals(Boolean.TRUE, mod.evaluate("coreprotect.lookup.block"));

        var hMod = PermissionResolver.buildTable(ranks.get("h-moderator"), ranks, null);
        assertEquals(Boolean.TRUE, hMod.evaluate("sitakomoderate.tempban"));
        assertEquals(Boolean.TRUE, hMod.evaluate("ab.ban.undo"));

        var jrAdmin = PermissionResolver.buildTable(ranks.get("jr-admin"), ranks, null);
        assertEquals(Boolean.TRUE, jrAdmin.evaluate("sitakomoderate.ban.permanent"));
        assertEquals(Boolean.TRUE, jrAdmin.evaluate("ab.ipban.temp"));

        var hAdmin = PermissionResolver.buildTable(ranks.get("h-admin"), ranks, null);
        assertEquals(Boolean.TRUE, hAdmin.evaluate("ab.all.undo"));
        assertEquals(Boolean.TRUE, hAdmin.evaluate("ab.ban.exempt"));

        var builder = PermissionResolver.buildTable(ranks.get("builder"), ranks, null);
        assertEquals(Boolean.TRUE, builder.evaluate("worldedit.wand"));
        assertEquals(Boolean.TRUE, builder.evaluate("worldedit.region.set"));
        assertEquals(Boolean.TRUE, builder.evaluate("fawe.confirm"));
        assertEquals(Boolean.TRUE, builder.evaluate("voxelsniper.sniper"));
        assertEquals(Boolean.FALSE, builder.evaluate("worldedit.calc"));
        assertEquals(Boolean.FALSE, builder.evaluate("worldguard.region.bypass.world"));
    }

    @Test
    void rankPermissionMutationAddsFlipsAndRemovesCleanly() {
        List<String> initial = List.of("essentials.spawn", "-slimefun.cheat");
        List<String> added = RankManager.mutateRankPermissionList(initial, "ab.kick.use", true);
        assertTrue(added.contains("ab.kick.use"));
        assertEquals(3, added.size());

        // Flipping ab.kick.use to negated replaces positive entry without duplicates
        List<String> flipped = RankManager.mutateRankPermissionList(added, "-ab.kick.use", true);
        assertFalse(flipped.contains("ab.kick.use"));
        assertTrue(flipped.contains("-ab.kick.use"));
        assertEquals(3, flipped.size());

        // Removing by base node removes the negated entry cleanly
        List<String> removed = RankManager.mutateRankPermissionList(flipped, "ab.kick.use", false);
        assertFalse(removed.contains("-ab.kick.use"));
        assertEquals(2, removed.size());
    }

    @Test
    void greenAndGoldConfigTemplatesRenderCleanly() {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml"));
        assertTrue(cfg.getBoolean("nametag.hide-vanilla-nametag", false));
        assertTrue(cfg.getBoolean("scoreboard.enforce-scoreboard", false));
        assertTrue(cfg.getDouble("nametag.y-offset", 0.0) >= 0.40);

        String sbTitle = cfg.getString("scoreboard.title", "");
        assertTrue(sbTitle.contains("#00FF5A") && sbTitle.contains("#FFD700"));
        assertFalse(TextUtil.plain(AnimationManager.renderTemplateAtPhase(sbTitle, 0.25)).contains("<gradient"));

        for (String line : cfg.getStringList("tablist.header")) {
            assertFalse(TextUtil.plain(AnimationManager.renderTemplateAtPhase(line, 0.25)).contains("<gradient"));
        }
        for (String line : cfg.getStringList("tablist.footer")) {
            assertFalse(TextUtil.plain(AnimationManager.renderTemplateAtPhase(line, 0.25)).contains("<gradient"));
        }
        for (String line : cfg.getStringList("scoreboard.lines")) {
            assertFalse(TextUtil.plain(AnimationManager.renderTemplateAtPhase(line, 0.25)).contains("<gradient"));
        }
    }
}
