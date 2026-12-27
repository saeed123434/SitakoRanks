package com.sitakoranks;

import com.sitakoranks.model.Rank;
import com.sitakoranks.permission.PermissionResolver;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FullPermissionMatrixAuditTest {

    private static Map<String, Rank> ranks;

    @BeforeAll
    static void loadRanks() {
        var stream = FullPermissionMatrixAuditTest.class.getResourceAsStream("/ranks.yml");
        assertNotNull(stream, "ranks.yml resource must exist");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        ConfigurationSection sec = yaml.getConfigurationSection("ranks");
        assertNotNull(sec);
        ranks = new LinkedHashMap<>();
        for (String id : sec.getKeys(false)) {
            ConfigurationSection r = sec.getConfigurationSection(id);
            ranks.put(id.toLowerCase(Locale.ROOT), new Rank(
                    id.toLowerCase(Locale.ROOT),
                    r.getString("display", id),
                    r.getInt("weight", 0),
                    r.getString("tab-order", "999"),
                    r.getBoolean("default", false),
                    r.getBoolean("is-staff", false),
                    r.getStringList("aliases"),
                    r.getStringList("inherits"),
                    r.getStringList("permissions")
            ));
        }
    }

    private boolean has(String rankId, String perm) {
        Rank r = ranks.get(rankId);
        assertNotNull(r, "Missing rank: " + rankId);
        Boolean res = PermissionResolver.buildTable(r, ranks, Collections.emptyMap()).evaluate(perm);
        return Boolean.TRUE.equals(res);
    }

    @Test
    void memberForbiddenAndRequiredPermissionsAreExact() {
        for (String denied : List.of(
                "essentials.disposal", "essentials.trash",
                "essentials.heal", "sitakoranks.perks.heal",
                "essentials.repair", "essentials.repair.all",
                "orewards.command", "orewards.daily.claim",
                "lumberjack.use", "discordsrv.link",
                "slimefun.cheat.researches", "slimefun.command.research",
                "minecraft.command.fill", "worldedit.region.set",
                "essentials.warp.list", "essentials.fly",
                "playerkits.kit.gang", "sitakomoderate.mute",
                "sitakomoderate.tempban", "sitakomoderate.ban.permanent",
                "sitakomoderate.cmdlog", "luckperms.user.info"
        )) {
            assertFalse(has("default", denied), "default MUST NOT have " + denied);
            assertFalse(has("mosh-azmashgahi", denied), "mosh-azmashgahi MUST NOT have " + denied);
        }

        for (String allowed : List.of(
                "essentials.hat", "sitakoranks.perks.hat",
                "sitako.ignore.use",
                "minecraft.command.help", "essentials.help",
                "tradesystem.trade", "tradesystem.trade.initiate", "tradesystem.trade.accept",
                "essentials.warp", "essentials.warps.shops",
                "shopguiplus.shop", "betterrtp.use",
                "voicechat.listen", "voicechat.speak", "voicechat.groups", "voicechat.use"
        )) {
            assertTrue(has("default", allowed), "default MUST have " + allowed);
        }
        assertFalse(has("default", "voicechat.admin"), "default MUST NOT have voicechat.admin");
    }

    @Test
    void donorProgressionIncludesKitsCraftRepairHealAndSponsorFly() {
        assertTrue(has("gang", "playerkits.kit.gang"));
        assertTrue(has("gang", "commandwhitelist.group.gang"));
        assertFalse(has("gang", "essentials.fly"));

        assertTrue(has("hero", "playerkits.kit.hero"));
        assertTrue(has("hero", "essentials.workbench"));
        assertTrue(has("hero", "sitakoranks.perks.workbench"));
        assertFalse(has("hero", "essentials.fly"));

        assertTrue(has("elite", "playerkits.kit.elite"));
        assertTrue(has("elite", "essentials.disposal"));
        assertTrue(has("elite", "essentials.feed"));
        assertTrue(has("elite", "essentials.fly"));
        assertTrue(has("legend", "essentials.fly"));
        assertTrue(has("jr-helper", "essentials.fly"));
        assertTrue(has("helper", "essentials.fly"));

        assertTrue(has("god", "playerkits.kit.god"));
        assertTrue(has("god", "essentials.repair"));

        assertTrue(has("supreme", "playerkits.kit.supreme"));
        assertTrue(has("supreme", "essentials.heal"));

        assertTrue(has("partner", "playerkits.kit.s-partner"));

        assertTrue(has("sponsor", "playerkits.kit.sponsor"));
        assertTrue(has("sponsor", "essentials.fly"));
        assertTrue(has("sponsor", "essentials.workbench"));
        assertTrue(has("sponsor", "commandwhitelist.group.sponsor"));
    }

    @Test
    void staffHierarchyHelperModAdminDevOwnerIsExact() {
        // Jr-Helper & Helper & H-Helper: MUST have /tempmute
        for (String h : List.of("jr-helper", "helper", "h-helper")) {
            assertTrue(has(h, "sitakomoderate.tempmute"), h + " MUST have sitakomoderate.tempmute");
            assertTrue(has(h, "ab.mute.temp"), h + " MUST have ab.mute.temp");
        }
        assertFalse(has("jr-helper", "sitakomoderate.mute"), "jr-helper should have tempmute, not permanent mute");

        // Helper: tp, vanish, mute, tempmute, kick — NO tempban, NO perm ban, NO checkban, NO cmdlog
        assertTrue(has("helper", "essentials.tp"));
        assertTrue(has("helper", "sitakomoderate.vanish"));
        assertTrue(has("helper", "sitakomoderate.mute"));
        assertTrue(has("helper", "sitakomoderate.kick"));
        assertFalse(has("helper", "sitakomoderate.tempban"));
        assertFalse(has("helper", "sitakomoderate.ban.permanent"));
        assertFalse(has("helper", "sitakomoderate.checkban"));
        assertFalse(has("helper", "sitakomoderate.cmdlog"));

        // Jr-Moderator, Moderator, H-Moderator: spectator + survival gamemode, vanish, tempban — NO creative, NO perm ban
        for (String m : List.of("jr-moderator", "moderator", "h-moderator")) {
            assertTrue(has(m, "sitakoessentials.gamemode.spectator"), m + " MUST have spectator gamemode");
            assertTrue(has(m, "sitakoessentials.gamemode.survival"), m + " MUST have survival gamemode");
            assertTrue(has(m, "essentials.gamemode.spectator"), m + " MUST have essentials spectator gamemode");
            assertTrue(has(m, "essentials.gamemode.survival"), m + " MUST have essentials survival gamemode");
            assertFalse(has(m, "sitakoessentials.gamemode.creative"), m + " MUST NOT have creative gamemode");
            assertTrue(has(m, "sitakomoderate.vanish"), m + " MUST have /vanish");
            assertTrue(has(m, "sitakomoderate.vanish.see"), m + " MUST see vanished staff");
        }

        // Moderator: tempban, unban, mute, vanish, tp — NO perm ban, NO checkban, NO cmdlog
        assertTrue(has("moderator", "sitakomoderate.tempban"));
        assertTrue(has("moderator", "sitakomoderate.unban"));
        assertTrue(has("moderator", "sitakomoderate.mute"));
        assertFalse(has("moderator", "sitakomoderate.ban.permanent"));
        assertFalse(has("moderator", "sitakomoderate.checkban"));
        assertFalse(has("moderator", "sitakomoderate.cmdlog"));

        // Admin: perm ban, checkban, cmdlog, ipban
        assertTrue(has("admin", "sitakomoderate.ban.permanent"));
        assertTrue(has("admin", "sitakomoderate.checkban"));
        assertTrue(has("admin", "sitakomoderate.cmdlog"));
        assertTrue(has("admin", "sitakomoderate.ipban"));

        // Developer & Owner: everything
        for (String top : List.of("developer", "owner")) {
            assertTrue(has(top, "sitakomoderate.ban.permanent"), top + " must have perm ban");
            assertTrue(has(top, "sitakomoderate.checkban"), top + " must have checkban");
            assertTrue(has(top, "sitakomoderate.cmdlog"), top + " must have cmdlog");
            assertTrue(has(top, "sitakogenpawners.admin"), top + " must have genpawners admin");
            assertTrue(has(top, "sitakostream.streamcontrol"), top + " must have streamcontrol");
        }
    }

    @Test
    void sitakoEssentialsPermissionMatrixIsExactForEveryRank() {
        // Default & mosh-azmashgahi: allowed basic survival + 1 personal vault, strictly denied fly/donor/admin
        for (String allowed : List.of(
                "sitakoessentials.tpa", "sitakoessentials.tpaccept", "sitakoessentials.tpdeny",
                "sitakoessentials.tpacancel", "sitakoessentials.tptoggle", "sitakoessentials.tpauto",
                "sitakoessentials.home", "sitakoessentials.sethome", "sitakoessentials.delhome",
                "sitakoessentials.renamehome", "sitakoessentials.sethome.multiple.default",
                "sitakoessentials.back", "sitakoessentials.back.ondeath",
                "sitakoessentials.balance", "sitakoessentials.baltop", "sitakoessentials.pay",
                "sitakoessentials.msg", "sitakoessentials.reply", "sitakoessentials.afk",
                "sitakoessentials.mail", "sitakoessentials.ping", "sitakoessentials.warp",
                "sitakoessentials.vault", "sitakoessentials.vaults.1", "sitakoessentials.hat"
        )) {
            assertTrue(has("default", allowed), "default MUST have " + allowed);
        }
        for (String denied : List.of(
                "sitakoessentials.fly", "sitakoessentials.fly.trail", "sitakoessentials.tpahere",
                "sitakoessentials.repair", "sitakoessentials.heal", "sitakoessentials.feed",
                "sitakoessentials.enderchest", "sitakoessentials.condense", "sitakoessentials.near",
                "sitakoessentials.nightvision", "sitakoessentials.smelt", "sitakoessentials.rest",
                "sitakoessentials.skull", "sitakoessentials.invsee", "sitakoessentials.vault.others",
                "sitakoessentials.trash", "sitakoessentials.anvil",
                "sitakoessentials.eco", "sitakoessentials.gamemode", "sitakoessentials.tp",
                "sitakoessentials.tphere", "sitakoessentials.god", "sitakoessentials.admin"
        )) {
            assertFalse(has("default", denied), "default MUST NOT have " + denied);
            assertFalse(has("mosh-azmashgahi", denied), "mosh-azmashgahi MUST NOT have " + denied);
        }

        // Gang & Hero: NO fly/fix/heal yet, unlocked their perks & vaults
        assertTrue(has("gang", "sitakoessentials.anvil"));
        assertTrue(has("gang", "sitakoessentials.nick"));
        assertTrue(has("gang", "sitakoessentials.rest"));
        assertTrue(has("gang", "sitakoessentials.vaults.2"));
        assertFalse(has("gang", "sitakoessentials.fly"));
        assertFalse(has("gang", "sitakoessentials.repair"));
        assertFalse(has("gang", "sitakoessentials.heal"));

        assertTrue(has("hero", "sitakoessentials.workbench"));
        assertTrue(has("hero", "sitakoessentials.feed"));
        assertTrue(has("hero", "sitakoessentials.enderchest"));
        assertTrue(has("hero", "sitakoessentials.condense"));
        assertTrue(has("hero", "sitakoessentials.vaults.3"));
        assertFalse(has("hero", "sitakoessentials.fly"));
        assertFalse(has("hero", "sitakoessentials.repair"));
        assertFalse(has("hero", "sitakoessentials.heal"));

        // Elite AND ALL ranks higher than Elite MUST have /fly + /fix + /heal + /near + 5+ vaults!
        for (String r : List.of("elite", "legend", "supreme", "god", "partner", "sponsor",
                "jr-helper", "helper", "h-helper", "jr-moderator", "moderator", "h-moderator",
                "jr-admin", "admin", "h-admin", "manager", "supervisor", "developer", "owner")) {
            assertTrue(has(r, "sitakoessentials.fly"), r + " MUST have sitakoessentials.fly");
            assertTrue(has(r, "sitakoessentials.fly.safelogin"), r + " MUST have sitakoessentials.fly.safelogin");
            assertTrue(has(r, "sitakoessentials.fly.trail"), r + " MUST have sitakoessentials.fly.trail");
            assertTrue(has(r, "sitakoessentials.repair"), r + " MUST have /fix (sitakoessentials.repair)");
            assertTrue(has(r, "sitakoessentials.heal"), r + " MUST have /heal (sitakoessentials.heal)");
            assertTrue(has(r, "sitakoessentials.near"), r + " MUST have /near (sitakoessentials.near)");
            assertTrue(has(r, "sitakoessentials.vaults.5"), r + " MUST have 5+ vaults");
        }

        // Donor tier unlocks
        assertTrue(has("elite", "sitakoessentials.trash"));
        assertTrue(has("legend", "sitakoessentials.back.gui"));
        assertTrue(has("legend", "sitakoessentials.stonecutter"));
        assertTrue(has("legend", "sitakoessentials.repair.all"));
        assertTrue(has("legend", "sitakoessentials.nightvision"));
        assertTrue(has("legend", "sitakoessentials.vaults.7"));
        assertTrue(has("god", "sitakoessentials.smithingtable"));
        assertTrue(has("god", "sitakoessentials.smelt"));
        assertTrue(has("god", "sitakoessentials.vaults.10"));
        assertTrue(has("supreme", "sitakoessentials.tpahere"));
        assertTrue(has("supreme", "sitakoessentials.smelt.all"));
        assertTrue(has("supreme", "sitakoessentials.skull"));
        assertTrue(has("supreme", "sitakoessentials.repair.nocooldown"));
        assertTrue(has("supreme", "sitakoessentials.heal.nocooldown"));
        assertTrue(has("supreme", "sitakoessentials.vaults.14"));
        assertTrue(has("partner", "sitakoessentials.repair.enchanted"));
        assertTrue(has("partner", "sitakoessentials.vaults.18"));
        assertTrue(has("sponsor", "sitakoessentials.teleport.warmup.bypass"));
        assertTrue(has("sponsor", "sitakoessentials.vaults.22"));
        assertTrue(has("sponsor", "sitakoessentials.speed"));

        // Staff ladder unlocks
        assertTrue(has("helper", "sitakoessentials.tp"));
        assertTrue(has("helper", "sitakoessentials.invsee"));
        assertTrue(has("helper", "sitakoessentials.enderchest.others"));
        assertTrue(has("moderator", "sitakoessentials.vault.others"));
        assertTrue(has("h-moderator", "sitakoessentials.enderchest.modify"));
        assertTrue(has("h-helper", "sitakoessentials.tphere"));
        assertTrue(has("h-helper", "sitakoessentials.socialspy"));
        assertTrue(has("admin", "sitakoessentials.setwarp"));
        assertTrue(has("h-admin", "sitakoessentials.gamemode"));
        assertTrue(has("h-admin", "sitakoessentials.invsee.modify"));
        assertTrue(has("h-admin", "sitakoessentials.vault.others.modify"));
        assertTrue(has("h-admin", "sitakoessentials.vaults.unlimited"));
        assertTrue(has("manager", "sitakoessentials.eco"));
        assertTrue(has("supervisor", "sitakoessentials.god"));
        assertTrue(has("developer", "sitakoessentials.admin"));
        assertTrue(has("owner", "sitakoessentials.admin"));
    }

    @Test
    void sitakoShopPermissionLadderIsExactForEveryRank() {
        // Default & mosh-azmashgahi: /shop, /sellhand, /buyhistory & /sellhistory ONLY
        for (String r : List.of("default", "mosh-azmashgahi")) {
            assertTrue(has(r, "sitakoshop.use"), r + " must have sitakoshop.use");
            assertTrue(has(r, "sitakoshop.sellhand"), r + " must have sitakoshop.sellhand");
            assertTrue(has(r, "sitakoshop.history"), r + " must have sitakoshop.history");
            assertFalse(has(r, "sitakoshop.sellinventory"), r + " MUST NOT have sellinventory");
            assertFalse(has(r, "sitakoshop.sellmenu"), r + " MUST NOT have sellmenu");
            assertFalse(has(r, "sitakoshop.autosell"), r + " MUST NOT have autosell");
            assertFalse(has(r, "sitakoshop.autosell.inventory"), r + " MUST NOT have autosell.inventory");
            assertFalse(has(r, "sitakoshop.logs"), r + " MUST NOT have shoplogs");
            assertFalse(has(r, "sitakoshop.admin"), r + " MUST NOT have admin");
        }

        // Gang: still no /sell inventory
        assertFalse(has("gang", "sitakoshop.sellinventory"));

        // Higher than Gang (Hero+): /sell inventory unlocked, still no /sellmenu or /autosell
        assertTrue(has("hero", "sitakoshop.sellinventory"));
        assertFalse(has("hero", "sitakoshop.sellmenu"));
        assertTrue(has("elite", "sitakoshop.sellinventory"));
        assertFalse(has("elite", "sitakoshop.sellmenu"));
        assertFalse(has("elite", "sitakoshop.autosell"));

        // Higher than Elite (Legend+): /sellmenu & /autosell unlocked, still no /autosell inventory
        for (String r : List.of("legend", "supreme", "god")) {
            assertTrue(has(r, "sitakoshop.sellinventory"), r + " must have sellinventory");
            assertTrue(has(r, "sitakoshop.sellmenu"), r + " must have sellmenu");
            assertTrue(has(r, "sitakoshop.autosell"), r + " must have autosell");
            assertFalse(has(r, "sitakoshop.autosell.inventory"), r + " MUST NOT have autosell.inventory yet");
        }

        // Higher than God (Partner & Sponsor): /autosell inventory unlocked!
        for (String r : List.of("partner", "sponsor")) {
            assertTrue(has(r, "sitakoshop.autosell.inventory"), r + " must have autosell.inventory");
            assertFalse(has(r, "sitakoshop.logs"), r + " MUST NOT have staff shoplogs");
            assertFalse(has(r, "sitakoshop.admin"), r + " MUST NOT have admin");
        }

        // Staff: Helper+ gets /shoplogs; Manager/Dev/Owner get /shop edit admin
        assertTrue(has("helper", "sitakoshop.logs"));
        assertTrue(has("moderator", "sitakoshop.logs"));
        assertTrue(has("admin", "sitakoshop.logs"));
        assertTrue(has("manager", "sitakoshop.admin"));
        assertTrue(has("developer", "sitakoshop.admin"));
        assertTrue(has("owner", "sitakoshop.admin"));

        // SitakoAuction: Members can use/sell/bid (limit 5), donors scale up, H-Admin+ gets admin & unlimited
        assertTrue(has("default", "sitakoauction.use"));
        assertTrue(has("default", "sitakoauction.sell"));
        assertTrue(has("default", "sitakoauction.bid"));
        assertTrue(has("default", "sitakoauction.limit.5"));
        assertFalse(has("default", "sitakoauction.admin"));
        assertTrue(has("supreme", "sitakoauction.limit.28"));
        assertTrue(has("jr-helper", "sitakoauction.limit.50"));
        assertTrue(has("h-admin", "sitakoauction.admin"));
        assertTrue(has("h-admin", "sitakoauction.limit.unlimited"));
    }
}
