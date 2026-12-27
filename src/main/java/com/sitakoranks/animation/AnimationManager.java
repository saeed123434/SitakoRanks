package com.sitakoranks.animation;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.Rank;
import com.sitakoranks.rank.RankManager;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Drives smooth cyclic {@code %phase%} gradient animations across all 25 ranks,
 * scoreboard title, tablist header/footer, and above-head nametags.
 */
public class AnimationManager {

    private final SitakoRanksPlugin plugin;
    private final RankManager rankManager;

    private final Map<String, Component[]> rankFrameRing = new ConcurrentHashMap<>();
    private final Map<String, Component> staticRankComponents = new ConcurrentHashMap<>();
    private final Map<String, Component[]> suffixFrameRing = new ConcurrentHashMap<>();
    private final Map<String, Component> staticSuffixComponents = new ConcurrentHashMap<>();
    private final Map<String, Component[]> customTemplateRings = new ConcurrentHashMap<>();

    private volatile double phase = -1.0;
    private volatile int frameIndex = 0;
    private volatile int frameCount = 100;
    private volatile double[] phaseTable = new double[100];
    private volatile String[] phaseStrings = new String[100];
    private volatile Component[] titleFrameRing = new Component[]{Component.empty()};
    private volatile String cachedScoreboardTitleTemplate = "";

    private double progressStep = 0.02;
    private int tickRate = 1;
    private BukkitTask task;
    private long tickCounter = 0L;

    public AnimationManager(SitakoRanksPlugin plugin, RankManager rankManager) {
        this.plugin = plugin;
        this.rankManager = rankManager;
    }

    private static final Pattern CYCLIC_GRADIENT_PATTERN = Pattern.compile(
            "<gradient:([^>]+):%phase%>([^<]*)</gradient>",
            Pattern.CASE_INSENSITIVE
    );

    /**
     * Pure helper for advancing phase cleanly in {@code [-1.0, 1.0]} (matching MiniMessage gradient phase range).
     */
    public static double advancePhase(double currentPhase, double step) {
        double next = currentPhase + step;
        if (next > 1.0) {
            next = -1.0 + (next - 1.0);
            if (next > 1.0) {
                next = -1.0;
            }
        }
        return next;
    }

    /**
     * Resolves any {@code <gradient:c0:c1:...:cn:%phase%>text</gradient>} tags using true mathematically periodic
     * modulo-N color cycling so frame {@code N-1 -> 0} has the exact same step velocity as every other frame
     * (fixes Adventure MiniMessage's built-in {@code GradientTag} jump where {@code phase * (N-1)} wraps modulo {@code N}).
     *
     * @param template   MiniMessage template containing {@code %phase%}
     * @param cycleUnit  normalized cycle position in {@code [0.0, 1.0)}
     * @return MiniMessage string with seamless per-character hex colors
     */
    public static String expandSeamlessGradients(String template, double cycleUnit) {
        if (template == null || template.isEmpty() || !template.contains("%phase%")) {
            return template == null ? "" : template;
        }
        double u = ((cycleUnit % 1.0) + 1.0) % 1.0;
        Matcher m = CYCLIC_GRADIENT_PATTERN.matcher(template);
        if (!m.find()) {
            double fallbackPhase = u * 2.0 - 1.0;
            return template.replace("%phase%", String.format(Locale.US, "%.3f", fallbackPhase));
        }

        StringBuilder sb = new StringBuilder(template.length() + 128);
        int lastEnd = 0;
        do {
            sb.append(template, lastEnd, m.start());
            String colorsRaw = m.group(1);
            String innerText = m.group(2);
            TextColor[] cycle = buildClosedColorCycle(colorsRaw);
            if (cycle == null || cycle.length < 2 || innerText.isEmpty()) {
                double fallbackPhase = u * 2.0 - 1.0;
                sb.append(m.group(0).replace("%phase%", String.format(Locale.US, "%.3f", fallbackPhase)));
            } else {
                appendCyclicColoredText(sb, innerText, cycle, u);
            }
            lastEnd = m.end();
        } while (m.find());
        sb.append(template, lastEnd, template.length());

        String out = sb.toString();
        if (out.contains("%phase%")) {
            double fallbackPhase = u * 2.0 - 1.0;
            out = out.replace("%phase%", String.format(Locale.US, "%.3f", fallbackPhase));
        }
        return out;
    }

    private static TextColor[] buildClosedColorCycle(String colorsRaw) {
        String[] parts = colorsRaw.split(":");
        List<TextColor> parsed = new ArrayList<>(parts.length);
        for (String raw : parts) {
            String token = raw.trim();
            if (token.isEmpty()) continue;
            TextColor c = token.startsWith("#")
                    ? TextColor.fromHexString(token)
                    : NamedTextColor.NAMES.value(token.toLowerCase(Locale.ROOT));
            if (c == null) {
                return null;
            }
            parsed.add(c);
        }
        if (parsed.size() < 2) {
            return null;
        }
        // If already closed loop (first == last, e.g. A:B:C:B:A), drop duplicate endpoint so modulo M = K-1 is exact!
        if (parsed.get(0).equals(parsed.get(parsed.size() - 1)) && parsed.size() >= 3) {
            return parsed.subList(0, parsed.size() - 1).toArray(new TextColor[0]);
        }
        // Open palette (e.g. A:B:C) -> mirror seamlessly to A:B:C:B so wraparound never jumps!
        List<TextColor> mirrored = new ArrayList<>(parsed.size() * 2 - 2);
        mirrored.addAll(parsed);
        for (int i = parsed.size() - 2; i >= 1; i--) {
            mirrored.add(parsed.get(i));
        }
        return mirrored.toArray(new TextColor[0]);
    }

    private static void appendCyclicColoredText(StringBuilder sb, String text, TextColor[] cycle, double u) {
        int len = text.length();
        int m = cycle.length;
        double denom = Math.max(1, len - 1);
        for (int i = 0; i < len; i++) {
            char ch = text.charAt(i);
            // Smooth left-to-right periodic wave across the closed M-stop color loop
            double pos = (((double) i / denom) - u) * m;
            pos = ((pos % m) + m) % m;
            int idx0 = ((int) Math.floor(pos)) % m;
            int idx1 = (idx0 + 1) % m;
            float frac = (float) (pos - Math.floor(pos));
            TextColor c = TextColor.lerp(frac, cycle[idx0], cycle[idx1]);
            sb.append('<').append(c.asHexString()).append('>');
            if (ch == '<') {
                sb.append("\\<");
            } else {
                sb.append(ch);
            }
        }
    }

    /**
     * Renders any MiniMessage template containing {@code %phase%} at the given phase value ({@code [-1.0, 1.0]}).
     */
    public static Component renderTemplateAtPhase(String template, double phaseValue) {
        if (template == null || template.isEmpty()) {
            return Component.empty();
        }
        double cycleUnit = (phaseValue + 1.0) * 0.5;
        return TextUtil.mm(expandSeamlessGradients(template, cycleUnit));
    }

    public void reloadConfig() {
        tickRate = Math.max(1, plugin.getConfig().getInt("animation.tick-rate", 1));
        progressStep = plugin.getConfig().getDouble("animation.progress-step", 0.02);
        if (progressStep <= 0.0 || progressStep > 0.5) {
            progressStep = 0.02;
        }
        // Build exact cyclic phase table once: 1 full silky periodic wave = round(1.0 / progressStep) frames
        // (e.g. 50 frames for step=0.02 -> 5.0s per seamless wave at 10 FPS with ZERO loop jump!)
        int count = Math.max(10, Math.min(200, (int) Math.round(1.0 / progressStep)));
        double[] pTable = new double[count];
        String[] sTable = new String[count];
        for (int i = 0; i < count; i++) {
            double u = (double) i / (double) count;
            double p = u * 2.0 - 1.0;
            pTable[i] = p;
            sTable[i] = String.format(Locale.US, "%.3f", p);
        }
        this.frameCount = count;
        this.phaseTable = pTable;
        this.phaseStrings = sTable;
        this.frameIndex = 0;
        this.phase = pTable[0];

        cachedScoreboardTitleTemplate = plugin.getConfig().getString(
                "scoreboard.title",
                "<bold><gradient:#00FF5A:#55FF55:#FFD700:#55FF55:#00FF5A:%phase%>✦ SITAKO SURVIVAL ✦</gradient></bold>"
        );
        rankFrameRing.clear();
        suffixFrameRing.clear();
        customTemplateRings.clear();
        titleFrameRing = precomputeRing(cachedScoreboardTitleTemplate);
        rebuildStaticCache();
    }

    private Component[] precomputeRing(String template) {
        int n = frameCount;
        Component[] ring = new Component[n];
        if (template == null || template.isEmpty()) {
            java.util.Arrays.fill(ring, Component.empty());
            return ring;
        }
        if (!template.contains("%phase%")) {
            Component single = TextUtil.mm(template);
            java.util.Arrays.fill(ring, single);
            return ring;
        }
        for (int i = 0; i < n; i++) {
            double u = (double) i / (double) n;
            ring[i] = TextUtil.mm(expandSeamlessGradients(template, u));
        }
        return ring;
    }

    /**
     * Returns a precomputed animated Component for any static template containing {@code %phase%}
     * (e.g. TAB header title, Play.TakoMc.net footer) in O(1) with ZERO runtime MiniMessage parsing!
     */
    public Component getPrecomputedAnimatedTemplate(String template) {
        if (template == null || template.isEmpty()) {
            return Component.empty();
        }
        Component[] ring = customTemplateRings.get(template);
        if (ring == null) {
            if (customTemplateRings.size() > 64) {
                customTemplateRings.clear();
            }
            ring = precomputeRing(template);
            customTemplateRings.put(template, ring);
        }
        return ring[frameIndex % ring.length];
    }

    private void rebuildStaticCache() {
        staticRankComponents.clear();
        staticSuffixComponents.clear();
        for (Rank rank : rankManager.getAllRanks()) {
            staticRankComponents.put(rank.getId(), TextUtil.mm(TextUtil.stripPhase(rank.getDisplay())));
            staticSuffixComponents.put(rank.getId(), TextUtil.mm(TextUtil.stripPhase(rank.getSuffixDisplay())));
        }
    }

    public void start() {
        stop();
        reloadConfig();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, tickRate);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private void tick() {
        int next = (frameIndex + 1) % frameCount;
        frameIndex = next;
        phase = phaseTable[next];
        tickCounter++;

        // Update visual modules cleanly from the single O(1) animation heartbeat (ZERO MiniMessage parsing!)
        if (plugin.getNametagManager() != null) {
            plugin.getNametagManager().tickAll(tickCounter);
        }
        if (plugin.getScoreboardAndTabManager() != null) {
            plugin.getScoreboardAndTabManager().tickAll(tickCounter);
        }
    }

    public double getPhase() {
        return phase;
    }

    public String getPhaseString() {
        return phaseStrings[frameIndex % phaseStrings.length];
    }

    public Component getAnimatedRank(Rank rank) {
        if (rank == null) {
            return Component.empty();
        }
        Component[] ring = rankFrameRing.get(rank.getId());
        if (ring == null) {
            ring = precomputeRing(rank.getDisplay());
            rankFrameRing.put(rank.getId(), ring);
        }
        return ring[frameIndex % ring.length];
    }

    public Component getStaticRank(Rank rank) {
        if (rank == null) {
            return Component.empty();
        }
        Component cached = staticRankComponents.get(rank.getId());
        if (cached != null) {
            return cached;
        }
        Component rendered = TextUtil.mm(TextUtil.stripPhase(rank.getDisplay()));
        staticRankComponents.put(rank.getId(), rendered);
        return rendered;
    }

    public Component getAnimatedSuffixRank(Rank rank) {
        if (rank == null) {
            return Component.empty();
        }
        Component[] ring = suffixFrameRing.get(rank.getId());
        if (ring == null) {
            ring = precomputeRing(rank.getSuffixDisplay());
            suffixFrameRing.put(rank.getId(), ring);
        }
        return ring[frameIndex % ring.length];
    }

    public Component getStaticSuffixRank(Rank rank) {
        if (rank == null) {
            return Component.empty();
        }
        Component cached = staticSuffixComponents.get(rank.getId());
        if (cached != null) {
            return cached;
        }
        Component rendered = TextUtil.mm(TextUtil.stripPhase(rank.getSuffixDisplay()));
        staticSuffixComponents.put(rank.getId(), rendered);
        return rendered;
    }

    public Component getAnimatedScoreboardTitle() {
        Component[] ring = titleFrameRing;
        return ring.length > 0 ? ring[frameIndex % ring.length] : Component.empty();
    }

    public String injectPhase(String template) {
        if (template == null) {
            return "";
        }
        if (!template.contains("%phase%")) {
            return template;
        }
        double u = (double) (frameIndex % frameCount) / (double) frameCount;
        return expandSeamlessGradients(template, u);
    }
}
