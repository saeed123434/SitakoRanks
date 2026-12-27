package com.sitakoranks.gui;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Paginated GUI for inspecting and removing a player's custom /pperm overrides.
 */
public final class PermGUI {

    private static final int PER_PAGE = 36;

    private PermGUI() {
    }

    public static void open(SitakoRanksPlugin plugin, Player viewer, UUID targetUuid, String targetName, int page) {
        Map<String, Boolean> perms = plugin.getPermissionManager().getCustomPermissions(targetUuid);
        List<Map.Entry<String, Boolean>> entries = new ArrayList<>(perms.entrySet());
        int totalPages = Math.max(1, (int) Math.ceil(entries.size() / (double) PER_PAGE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        SitakoGuiHolder holder = new SitakoGuiHolder(SitakoGuiHolder.GuiType.PERM_LIST, targetUuid, targetName, null, safePage);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                TextUtil.mm("<dark_gray>✦ <gradient:#9863E7:#00CCFF><bold>PERMS:</bold></gradient> <white>" + targetName + "</white>")
        );
        holder.setInventory(inv);

        // Top and bottom bars
        ItemStack pane = StoreGUI.createPane(Material.BLACK_STAINED_GLASS_PANE);
        for (int i = 0; i < 9; i++) {
            inv.setItem(i, pane);
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, pane);
        }

        // Info header (slot 4)
        ItemStack info = new ItemStack(Material.BOOK);
        ItemMeta infoMeta = info.getItemMeta();
        infoMeta.displayName(TextUtil.gui("<aqua><bold>Custom Permissions: " + targetName + "</bold></aqua>"));
        infoMeta.lore(List.of(
                TextUtil.gui("<gray>Total custom nodes:</gray> <white>" + entries.size() + "</white>"),
                TextUtil.gui("<gray>Left-click a node to toggle (+ / -)</gray>"),
                TextUtil.gui("<gray>Right-click a node to remove it</gray>")
        ));
        info.setItemMeta(infoMeta);
        inv.setItem(4, info);

        int start = safePage * PER_PAGE;
        int end = Math.min(entries.size(), start + PER_PAGE);
        for (int idx = start; idx < end; idx++) {
            Map.Entry<String, Boolean> entry = entries.get(idx);
            int slot = 9 + (idx - start);
            boolean granted = Boolean.TRUE.equals(entry.getValue());

            ItemStack item = new ItemStack(granted ? Material.LIME_DYE : Material.RED_DYE);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(TextUtil.gui((granted ? "<green>+ " : "<red>- ") + entry.getKey() + (granted ? "</green>" : "</red>")));
            meta.lore(List.of(
                    TextUtil.gui("<gray>State:</gray> " + (granted ? "<green>GRANTED (true)</green>" : "<red>NEGATED (false)</red>")),
                    Component.empty(),
                    TextUtil.gui("<yellow>Left-Click:</yellow> <white>Toggle true/false</white>"),
                    TextUtil.gui("<red>Right-Click:</red> <white>Remove override</white>")
            ));
            item.setItemMeta(meta);
            inv.setItem(slot, item);
            holder.setSlotAction(slot, "perm:" + entry.getKey());
        }

        if (entries.isEmpty()) {
            ItemStack empty = new ItemStack(Material.PAPER);
            ItemMeta em = empty.getItemMeta();
            em.displayName(TextUtil.gui("<gray>No custom permissions set</gray>"));
            em.lore(List.of(TextUtil.gui("<yellow>Use /pperm add " + targetName + " <node></yellow>")));
            empty.setItemMeta(em);
            inv.setItem(22, empty);
        }

        if (safePage > 0) {
            ItemStack prev = new ItemStack(Material.ARROW);
            ItemMeta pm = prev.getItemMeta();
            pm.displayName(TextUtil.gui("<yellow>« Previous Page</yellow>"));
            prev.setItemMeta(pm);
            inv.setItem(45, prev);
            holder.setSlotAction(45, "page:" + (safePage - 1));
        }

        ItemStack addPerm = new ItemStack(Material.EMERALD);
        ItemMeta am = addPerm.getItemMeta();
        am.displayName(TextUtil.gui("<green><bold>+ Add Player Permission</bold></green>"));
        am.lore(List.of(
                TextUtil.gui("<gray>Click to get a clickable command in chat:</gray>"),
                TextUtil.gui("<yellow>/pperm add " + targetName + " <node|-node></yellow>")
        ));
        addPerm.setItemMeta(am);
        inv.setItem(48, addPerm);
        holder.setSlotAction(48, "add_suggest");

        ItemStack clearAll = new ItemStack(Material.TNT);
        ItemMeta cm = clearAll.getItemMeta();
        cm.displayName(TextUtil.gui("<red><bold>Clear All Custom Perms</bold></red>"));
        clearAll.setItemMeta(cm);
        inv.setItem(49, clearAll);
        holder.setSlotAction(49, "clear");

        if (safePage + 1 < totalPages) {
            ItemStack next = new ItemStack(Material.ARROW);
            ItemMeta nm = next.getItemMeta();
            nm.displayName(TextUtil.gui("<yellow>Next Page »</yellow>"));
            next.setItemMeta(nm);
            inv.setItem(53, next);
            holder.setSlotAction(53, "page:" + (safePage + 1));
        }

        viewer.openInventory(inv);
    }
}
