package com.sitakoranks.model;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Immutable definition of a server rank loaded from {@code ranks.yml}.
 */
public final class Rank {

    private final String id;
    private final String display;
    private final String suffixDisplay;
    private final int weight;
    private final String tabOrder;
    private final boolean defaultRank;
    private final boolean staff;
    private final List<String> aliases;
    private final List<String> inherits;
    private final List<String> permissions;

    public Rank(
            String id,
            String display,
            int weight,
            String tabOrder,
            boolean defaultRank,
            boolean staff,
            List<String> aliases,
            List<String> inherits,
            List<String> permissions
    ) {
        this(id, display, display, weight, tabOrder, defaultRank, staff, aliases, inherits, permissions);
    }

    public Rank(
            String id,
            String display,
            String suffixDisplay,
            int weight,
            String tabOrder,
            boolean defaultRank,
            boolean staff,
            List<String> aliases,
            List<String> inherits,
            List<String> permissions
    ) {
        this.id = id.toLowerCase(Locale.ROOT);
        this.display = display;
        this.suffixDisplay = (suffixDisplay != null && !suffixDisplay.isBlank()) ? suffixDisplay : display;
        this.weight = weight;
        this.tabOrder = tabOrder;
        this.defaultRank = defaultRank;
        this.staff = staff;
        this.aliases = Collections.unmodifiableList(aliases);
        this.inherits = Collections.unmodifiableList(inherits);
        this.permissions = Collections.unmodifiableList(permissions);
    }

    public String getId() {
        return id;
    }

    public String getDisplay() {
        return display;
    }

    public String getSuffixDisplay() {
        return suffixDisplay;
    }

    /**
     * Returns true when this rank's primary display renders a custom resource-pack bitmap font glyph
     * (e.g. {@code <font:takomc:ranks>...}), which should render cleanly without surrounding {@code []} brackets.
     */
    public boolean isCustomBadge() {
        return display != null && display.contains("<font:");
    }

    /**
     * Returns true when this rank's suffix display renders a custom resource-pack bitmap font glyph.
     */
    public boolean isCustomSuffixBadge() {
        return suffixDisplay != null && suffixDisplay.contains("<font:");
    }

    public int getWeight() {
        return weight;
    }

    public String getTabOrder() {
        return tabOrder;
    }

    public boolean isDefaultRank() {
        return defaultRank;
    }

    public boolean isStaff() {
        return staff;
    }

    public List<String> getAliases() {
        return aliases;
    }

    public List<String> getInherits() {
        return inherits;
    }

    public List<String> getPermissions() {
        return permissions;
    }
}
