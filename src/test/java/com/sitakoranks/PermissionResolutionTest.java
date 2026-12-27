package com.sitakoranks;

import com.sitakoranks.model.Rank;
import com.sitakoranks.permission.PermissionResolver;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PermissionResolutionTest {

    @Test
    void exactNodeBeatsWildcardWithinSameRank() {
        Rank base = new Rank("default", "MEMBER", 1, "002", true, false, List.of(), List.of(),
                List.of("-jobs.*", "jobs.use", "-slimefun.cheat.researches"));
        Map<String, Rank> map = Map.of("default", base);
        Set<String> known = Set.of("jobs.use", "jobs.admin", "slimefun.cheat.researches");

        Map<String, Boolean> resolved = PermissionResolver.resolve(base, map, null, known);
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(resolved, "jobs.use"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(resolved, "jobs.admin"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(resolved, "slimefun.cheat.researches"));
    }

    @Test
    void childWildcardOverridesParentNegationsAndGrandchildNegationOverridesBack() {
        Rank base = new Rank("default", "MEMBER", 1, "003", true, false, List.of(), List.of(),
                List.of("-essentials.fly", "-essentials.god", "-worldguard.region.bypass.*"));
        Rank mod = new Rank("mod", "MOD", 50, "002", false, true, List.of(), List.of("default"),
                List.of("essentials.*", "worldguard.*"));
        Rank restrictedMod = new Rank("rmod", "RMOD", 60, "001", false, true, List.of(), List.of("mod"),
                List.of("-essentials.god", "-worldguard.region.bypass.*"));

        Map<String, Rank> map = new LinkedHashMap<>();
        map.put("default", base);
        map.put("mod", mod);
        map.put("rmod", restrictedMod);

        Set<String> known = Set.of("essentials.fly", "essentials.god", "worldguard.region.bypass.world");

        Map<String, Boolean> modResolved = PermissionResolver.resolve(mod, map, null, known);
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(modResolved, "essentials.fly"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(modResolved, "essentials.god"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(modResolved, "worldguard.region.bypass.world"));

        Map<String, Boolean> rmodResolved = PermissionResolver.resolve(restrictedMod, map, null, known);
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(rmodResolved, "essentials.fly"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(rmodResolved, "essentials.god"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(rmodResolved, "worldguard.region.bypass.world"));
    }

    @Test
    void customPlayerOverridesTakeHighestPrecedence() {
        Rank base = new Rank("default", "MEMBER", 1, "001", true, false, List.of(), List.of(),
                List.of("essentials.spawn", "-essentials.fly"));
        Map<String, Rank> map = Map.of("default", base);

        Map<String, Boolean> custom = new LinkedHashMap<>();
        custom.put("essentials.fly", true);
        custom.put("essentials.spawn", false);

        Map<String, Boolean> resolved = PermissionResolver.resolve(base, map, custom, Set.of());
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(resolved, "essentials.fly"));
        assertEquals(Boolean.FALSE, PermissionResolver.evaluate(resolved, "essentials.spawn"));
    }

    @Test
    void cyclicInheritanceDoesNotStackOverflow() {
        Rank a = new Rank("a", "A", 10, "001", false, false, List.of(), List.of("b"), List.of("perm.a"));
        Rank b = new Rank("b", "B", 5, "002", true, false, List.of(), List.of("a"), List.of("perm.b"));
        Map<String, Rank> map = Map.of("a", a, "b", b);

        Map<String, Boolean> resolved = PermissionResolver.resolve(a, map, null, Set.of());
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(resolved, "perm.a"));
        assertEquals(Boolean.TRUE, PermissionResolver.evaluate(resolved, "perm.b"));
    }

    @Test
    void layeredTableDynamicWildcardAndDiagnosticSourceWork() {
        Rank base = new Rank("default", "MEMBER", 1, "002", true, false, List.of(), List.of(),
                List.of("-shopguiplus.*", "shopguiplus.shops.*", "-shopguiplus.reload", "-playerkits.kit.gang"));
        Rank vip = new Rank("gang", "GANG", 25, "001", false, false, List.of(), List.of("default"),
                List.of("playerkits.kit.gang"));
        Map<String, Rank> map = Map.of("default", base, "gang", vip);

        PermissionResolver.ResolvedPermissionTable defTable = PermissionResolver.buildTable(base, map, null);
        PermissionResolver.MatchResult shopCat = defTable.evaluateWithSource("shopguiplus.shops.any_custom_category");
        assertNotNull(shopCat);
        assertTrue(shopCat.value());
        assertEquals("rank:default", shopCat.source());
        assertEquals("shopguiplus.shops.*", shopCat.matchedRule());

        PermissionResolver.MatchResult shopAdmin = defTable.evaluateWithSource("shopguiplus.some_unknown_admin_perm");
        assertNotNull(shopAdmin);
        assertFalse(shopAdmin.value());
        assertEquals("shopguiplus.*", shopAdmin.matchedRule());

        PermissionResolver.ResolvedPermissionTable vipTable = PermissionResolver.buildTable(vip, map, null);
        PermissionResolver.MatchResult gangKit = vipTable.evaluateWithSource("playerkits.kit.gang");
        assertNotNull(gangKit);
        assertTrue(gangKit.value());
        assertEquals("rank:gang", gangKit.source());
    }
}
