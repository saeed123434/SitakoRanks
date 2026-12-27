package com.sitakoranks.scoreboard;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.List;

/**
 * Per-player Paper 1.20.1-compatible sidebar scoreboard using unique team-backed lines
 * (zero flicker and zero Paper 1.20.3+ {@code NumberFormat} calls).
 */
public class PlayerScoreboard {

    private static final int MAX_LINES = 15;
    private static final String[] LINE_ENTRIES = {
            ChatColor.BLACK.toString() + ChatColor.RESET,
            ChatColor.DARK_BLUE.toString() + ChatColor.RESET,
            ChatColor.DARK_GREEN.toString() + ChatColor.RESET,
            ChatColor.DARK_AQUA.toString() + ChatColor.RESET,
            ChatColor.DARK_RED.toString() + ChatColor.RESET,
            ChatColor.DARK_PURPLE.toString() + ChatColor.RESET,
            ChatColor.GOLD.toString() + ChatColor.RESET,
            ChatColor.GRAY.toString() + ChatColor.RESET,
            ChatColor.DARK_GRAY.toString() + ChatColor.RESET,
            ChatColor.BLUE.toString() + ChatColor.RESET,
            ChatColor.GREEN.toString() + ChatColor.RESET,
            ChatColor.AQUA.toString() + ChatColor.RESET,
            ChatColor.RED.toString() + ChatColor.RESET,
            ChatColor.LIGHT_PURPLE.toString() + ChatColor.RESET,
            ChatColor.YELLOW.toString() + ChatColor.RESET
    };

    private final Scoreboard scoreboard;
    private Objective sidebarObjective;
    private int currentLineCount = 0;
    private Component lastTitle;
    private final Component[] lastLines = new Component[MAX_LINES];
    private final int[] lastScores = new int[MAX_LINES];

    public PlayerScoreboard(Player player, Component initialTitle, boolean showSidebar) {
        this.scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
        java.util.Arrays.fill(lastScores, Integer.MIN_VALUE);
        if (showSidebar) {
            ensureSidebarObjective(initialTitle);
        }
        player.setScoreboard(scoreboard);
    }

    public Scoreboard getBukkitScoreboard() {
        return scoreboard;
    }

    public void setSidebarVisible(boolean visible, Component title) {
        if (visible) {
            ensureSidebarObjective(title);
        } else {
            if (sidebarObjective != null) {
                sidebarObjective.unregister();
                sidebarObjective = null;
                currentLineCount = 0;
                lastTitle = null;
                java.util.Arrays.fill(lastLines, null);
                java.util.Arrays.fill(lastScores, Integer.MIN_VALUE);
            }
        }
    }

    private void ensureSidebarObjective(Component title) {
        if (sidebarObjective == null) {
            Component safeTitle = title == null ? Component.empty() : title;
            sidebarObjective = scoreboard.registerNewObjective(
                    "sitako_sb",
                    Criteria.DUMMY,
                    safeTitle
            );
            sidebarObjective.setDisplaySlot(DisplaySlot.SIDEBAR);
            lastTitle = safeTitle;
            java.util.Arrays.fill(lastLines, null);
            java.util.Arrays.fill(lastScores, Integer.MIN_VALUE);
        }
    }

    public void updateTitle(Component title) {
        if (sidebarObjective != null && title != null && !title.equals(lastTitle)) {
            sidebarObjective.displayName(title);
            lastTitle = title;
        }
    }

    public void updateLines(List<Component> lines) {
        if (sidebarObjective == null) {
            return;
        }
        int count = Math.min(lines.size(), MAX_LINES);

        // Remove leftover lines if line count shrank
        if (count < currentLineCount) {
            for (int i = count; i < currentLineCount; i++) {
                scoreboard.resetScores(LINE_ENTRIES[i]);
                lastLines[i] = null;
                lastScores[i] = Integer.MIN_VALUE;
            }
        }
        currentLineCount = count;

        for (int i = 0; i < count; i++) {
            Component next = lines.get(i);
            int targetScore = count - i;
            String teamName = "sr_line_" + i;
            Team team = scoreboard.getTeam(teamName);
            boolean created = false;
            if (team == null) {
                team = scoreboard.registerNewTeam(teamName);
                team.addEntry(LINE_ENTRIES[i]);
                created = true;
            }
            // Smart diff: ONLY send Team prefix packet when this exact line actually changed!
            if (created || !java.util.Objects.equals(next, lastLines[i])) {
                team.prefix(next);
                lastLines[i] = next;
            }
            // Smart diff: ONLY send Score packet when the line index/score changed!
            if (created || lastScores[i] != targetScore) {
                sidebarObjective.getScore(LINE_ENTRIES[i]).setScore(targetScore);
                lastScores[i] = targetScore;
            }
        }
    }
}
