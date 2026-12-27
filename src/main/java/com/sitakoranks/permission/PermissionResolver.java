package com.sitakoranks.permission;

import com.sitakoranks.model.Rank;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java LuckPerms-grade permission resolution engine supporting:
 * <ul>
 *   <li>Cycle-safe parent-to-child rank inheritance</li>
 *   <li>Dynamic wildcard evaluation ({@code shopguiplus.shops.*}, {@code betterrtp.world.*}, {@code *}) at query time</li>
 *   <li>True per-layer specificity ({@code exact} &gt; {@code longer.wildcard.*} &gt; {@code shorter.*} &gt; {@code *})</li>
 *   <li>Higher-priority child rank &amp; per-player {@code /pperm} overrides cleanly beating parent rules</li>
 *   <li>Diagnostic {@link MatchResult} explaining which rank/rule matched any permission query</li>
 * </ul>
 */
public final class PermissionResolver {

    private PermissionResolver() {
    }

    /**
     * Resolves the ordered inheritance chain for {@code targetRank}, returning oldest ancestors first
     * and {@code targetRank} last (DFS post-order, cycle-safe).
     */
    public static List<Rank> buildInheritanceChain(Rank targetRank, Map<String, Rank> allRanks) {
        List<Rank> ordered = new ArrayList<>();
        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();
        dfs(targetRank, allRanks, visiting, visited, ordered);
        return ordered;
    }

    private static void dfs(
            Rank current,
            Map<String, Rank> allRanks,
            Set<String> visiting,
            Set<String> visited,
            List<Rank> out
    ) {
        if (current == null || visited.contains(current.getId()) || !visiting.add(current.getId())) {
            return;
        }
        for (String parentId : current.getInherits()) {
            Rank parent = allRanks.get(parentId.toLowerCase(Locale.ROOT));
            if (parent != null) {
                dfs(parent, allRanks, visiting, visited, out);
            }
        }
        visiting.remove(current.getId());
        visited.add(current.getId());
        out.add(current);
    }

    /**
     * Collects all concrete (non-wildcard) permission nodes referenced across all ranks and optional extra nodes.
     */
    public static Set<String> collectKnownNodes(Collection<Rank> ranks, Collection<String> extraKnownNodes) {
        Set<String> known = new HashSet<>();
        if (ranks != null) {
            for (Rank rank : ranks) {
                for (String raw : rank.getPermissions()) {
                    String node = normalizeRawNode(raw).node();
                    if (!node.isEmpty() && !isWildcard(node)) {
                        known.add(node);
                    }
                }
            }
        }
        if (extraKnownNodes != null) {
            for (String raw : extraKnownNodes) {
                String node = normalizeRawNode(raw).node();
                if (!node.isEmpty() && !isWildcard(node)) {
                    known.add(node);
                }
            }
        }
        return known;
    }

    /**
     * Builds a fast layered permission table for runtime {@code hasPermission} evaluation.
     * Layers are stored highest-priority first: custom overrides -&gt; target rank -&gt; parents -&gt; default.
     */
    public static ResolvedPermissionTable buildTable(
            Rank rank,
            Map<String, Rank> allRanks,
            Map<String, Boolean> customOverrides
    ) {
        return buildTable(rank, null, allRanks, customOverrides);
    }

    /**
     * Builds a fast layered permission table supporting BOTH a primary rank AND an optional secondary/suffix rank
     * (e.g. a player who is {@code helper} + {@code builder}, or {@code moderator} + {@code sponsor} at the same time!).
     * Layers are stored highest-priority first: custom overrides -&gt; primary &amp; suffix ranks (sorted by weight) -&gt; inherited ancestors -&gt; default.
     */
    public static ResolvedPermissionTable buildTable(
            Rank primaryRank,
            Rank suffixRank,
            Map<String, Rank> allRanks,
            Map<String, Boolean> customOverrides
    ) {
        List<PermissionLayer> layersHighToLow = new ArrayList<>();

        // 1. Highest priority: per-player custom overrides (/pperm)
        if (customOverrides != null && !customOverrides.isEmpty()) {
            Map<String, Boolean> customMap = new LinkedHashMap<>();
            for (Map.Entry<String, Boolean> entry : customOverrides.entrySet()) {
                ParsedRule parsed = normalizeRawNode(entry.getKey());
                if (!parsed.node().isEmpty()) {
                    boolean val = entry.getValue() != null && entry.getValue();
                    boolean finalVal = parsed.value() ? val : !val;
                    customMap.put(parsed.node(), finalVal);
                }
            }
            if (!customMap.isEmpty()) {
                layersHighToLow.add(new PermissionLayer("custom", customMap));
            }
        }

        // 2. Merge primary rank chain + optional suffix rank chain (deduplicated, higher-weight layers first)
        List<Rank> primaryChain = buildInheritanceChain(primaryRank, allRanks);
        List<Rank> suffixChain = suffixRank != null ? buildInheritanceChain(suffixRank, allRanks) : List.of();

        // Collect all unique ranks from both chains, preserving primary precedence for equal weights
        Map<String, Rank> mergedUnique = new LinkedHashMap<>();
        for (int i = primaryChain.size() - 1; i >= 0; i--) {
            Rank r = primaryChain.get(i);
            mergedUnique.putIfAbsent(r.getId(), r);
        }
        for (int i = suffixChain.size() - 1; i >= 0; i--) {
            Rank r = suffixChain.get(i);
            mergedUnique.putIfAbsent(r.getId(), r);
        }

        List<Rank> orderedHighToLow = new ArrayList<>(mergedUnique.values());
        orderedHighToLow.sort((a, b) -> Integer.compare(b.getWeight(), a.getWeight()));

        for (Rank r : orderedHighToLow) {
            Map<String, Boolean> ruleMap = new LinkedHashMap<>();
            for (String raw : r.getPermissions()) {
                ParsedRule parsed = normalizeRawNode(raw);
                if (!parsed.node().isEmpty()) {
                    ruleMap.put(parsed.node(), parsed.value());
                }
            }
            layersHighToLow.add(new PermissionLayer("rank:" + r.getId(), ruleMap));
        }

        return new ResolvedPermissionTable(layersHighToLow);
    }

    /**
     * Resolves a flat permission map (used by Bukkit fallback attachment &amp; unit tests).
     * For dynamic runtime evaluation with full wildcard precedence, prefer {@link #buildTable}.
     */
    public static Map<String, Boolean> resolve(
            Rank rank,
            Map<String, Rank> allRanks,
            Map<String, Boolean> customOverrides,
            Set<String> knownNodes
    ) {
        ResolvedPermissionTable table = buildTable(rank, allRanks, customOverrides);
        Map<String, Boolean> flat = new LinkedHashMap<>(table.flattenEffectiveNodes());
        if (knownNodes != null) {
            for (String raw : knownNodes) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                String node = raw.trim().toLowerCase(Locale.ROOT);
                Boolean eval = table.evaluate(node);
                if (eval != null) {
                    flat.put(node, eval);
                }
            }
        }
        return flat;
    }

    /**
     * Evaluates a flat resolved permission map for a queried node (exact -&gt; parent wildcards -&gt; {@code *}).
     */
    public static Boolean evaluate(Map<String, Boolean> effective, String queryNode) {
        if (effective == null || queryNode == null || queryNode.isBlank()) {
            return null;
        }
        String node = queryNode.trim().toLowerCase(Locale.ROOT);
        if (effective.containsKey(node)) {
            return effective.get(node);
        }
        int dot = node.lastIndexOf('.');
        while (dot > 0) {
            String wc = node.substring(0, dot) + ".*";
            if (effective.containsKey(wc)) {
                return effective.get(wc);
            }
            dot = node.lastIndexOf('.', dot - 1);
        }
        if (effective.containsKey("*")) {
            return effective.get("*");
        }
        return null;
    }

    public static boolean isWildcard(String node) {
        return node.equals("*") || node.endsWith(".*");
    }

    public static ParsedRule normalizeRawNode(String raw) {
        if (raw == null) {
            return new ParsedRule("", true);
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return new ParsedRule("", true);
        }
        if (trimmed.startsWith("-")) {
            return new ParsedRule(trimmed.substring(1).trim(), false);
        }
        if (trimmed.startsWith("+")) {
            return new ParsedRule(trimmed.substring(1).trim(), true);
        }
        return new ParsedRule(trimmed, true);
    }

    public record ParsedRule(String node, boolean value) {
    }

    public record MatchResult(boolean value, String source, String matchedRule) {
    }

    public record PermissionLayer(String sourceName, Map<String, Boolean> rules) {
        public PermissionLayer {
            rules = Collections.unmodifiableMap(rules);
        }

        public MatchResult match(String normalizedNode) {
            // 1. Exact node match
            Boolean exact = rules.get(normalizedNode);
            if (exact != null) {
                return new MatchResult(exact, sourceName, normalizedNode);
            }
            // 2. Longest-to-shortest parent wildcard (a.b.c.* -> a.b.* -> a.*)
            int dot = normalizedNode.lastIndexOf('.');
            while (dot > 0) {
                String wc = normalizedNode.substring(0, dot) + ".*";
                Boolean wcVal = rules.get(wc);
                if (wcVal != null) {
                    return new MatchResult(wcVal, sourceName, wc);
                }
                dot = normalizedNode.lastIndexOf('.', dot - 1);
            }
            // 3. Global wildcard (*)
            Boolean star = rules.get("*");
            if (star != null) {
                return new MatchResult(star, sourceName, "*");
            }
            return null;
        }
    }

    /**
     * Immutable, thread-safe layered permission table evaluated at runtime by {@link SitakoPermissible}.
     */
    public static final class ResolvedPermissionTable {

        private final List<PermissionLayer> layersHighToLow;
        private final Map<String, Boolean> flattenedEffective;

        public ResolvedPermissionTable(List<PermissionLayer> layersHighToLow) {
            this.layersHighToLow = Collections.unmodifiableList(new ArrayList<>(layersHighToLow));
            this.flattenedEffective = Collections.unmodifiableMap(computeFlattened(this.layersHighToLow));
        }

        public MatchResult evaluateWithSource(String queryNode) {
            if (queryNode == null || queryNode.isBlank()) {
                return null;
            }
            String normalized = queryNode.trim().toLowerCase(Locale.ROOT);
            for (PermissionLayer layer : layersHighToLow) {
                MatchResult match = layer.match(normalized);
                if (match != null) {
                    return match;
                }
            }
            return null;
        }

        public Boolean evaluate(String queryNode) {
            MatchResult res = evaluateWithSource(queryNode);
            return res != null ? res.value() : null;
        }

        public Map<String, Boolean> flattenEffectiveNodes() {
            return flattenedEffective;
        }

        public boolean hasGlobalStar() {
            return Boolean.TRUE.equals(evaluate("*"));
        }

        private static Map<String, Boolean> computeFlattened(List<PermissionLayer> highToLow) {
            // Collect every explicitly referenced node across all layers and evaluate each with exact precedence
            Set<String> allReferenced = new HashSet<>();
            for (int i = highToLow.size() - 1; i >= 0; i--) {
                allReferenced.addAll(highToLow.get(i).rules().keySet());
            }
            Map<String, Boolean> out = new LinkedHashMap<>();
            for (String node : allReferenced) {
                for (PermissionLayer layer : highToLow) {
                    MatchResult m = layer.match(node);
                    if (m != null) {
                        out.put(node, m.value());
                        break;
                    }
                }
            }
            return out;
        }
    }
}
