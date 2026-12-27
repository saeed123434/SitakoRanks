package com.sitakoranks.model;

import org.bukkit.Material;

import java.util.Collections;
import java.util.List;

/**
 * Donor rank listing entry loaded from {@code store.yml}.
 */
public final class StoreRankEntry {

    private final String rankId;
    private final int slot;
    private final Material material;
    private final long price;
    private final String display;
    private final List<String> features;

    public StoreRankEntry(String rankId, int slot, Material material, long price, String display, List<String> features) {
        this.rankId = rankId;
        this.slot = slot;
        this.material = material;
        this.price = price;
        this.display = display;
        this.features = Collections.unmodifiableList(features);
    }

    public String getRankId() {
        return rankId;
    }

    public int getSlot() {
        return slot;
    }

    public Material getMaterial() {
        return material;
    }

    public long getPrice() {
        return price;
    }

    public String getDisplay() {
        return display;
    }

    public List<String> getFeatures() {
        return features;
    }
}
