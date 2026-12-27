package com.sitakoranks.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Custom {@link InventoryHolder} identifying SitakoRanks GUIs and carrying per-slot click metadata.
 */
public class SitakoGuiHolder implements InventoryHolder {

    public enum GuiType {
        STORE_MAIN,
        STORE_CONFIRM,
        PERM_LIST,
        STAFF_LIST,
        RANK_SELECTOR,
        RANK_PERM_LIST
    }

    private final GuiType type;
    private final UUID targetUuid;
    private final String targetName;
    private final String payload;
    private final int page;
    private final Map<Integer, String> slotActions = new HashMap<>();
    private Inventory inventory;

    public SitakoGuiHolder(GuiType type, UUID targetUuid, String targetName, String payload, int page) {
        this.type = type;
        this.targetUuid = targetUuid;
        this.targetName = targetName;
        this.payload = payload;
        this.page = page;
    }

    public GuiType getType() {
        return type;
    }

    public UUID getTargetUuid() {
        return targetUuid;
    }

    public String getTargetName() {
        return targetName;
    }

    public String getPayload() {
        return payload;
    }

    public int getPage() {
        return page;
    }

    public void setSlotAction(int slot, String action) {
        slotActions.put(slot, action);
    }

    public String getSlotAction(int slot) {
        return slotActions.get(slot);
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
