package com.sitakoranks.gui;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.StaffMemberInfo;
import com.sitakoranks.util.TextUtil;
import com.sitakoranks.util.TimeUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;

/**
 * Interactive GUI displaying all online and offline staff members.
 */
public final class StaffListGUI {

    private static final int PER_PAGE = 36;

    private StaffListGUI() {
    }

    public static void open(SitakoRanksPlugin plugin, Player viewer, int page) {
        List<StaffMemberInfo> staff = plugin.getRankManager().getAllStaffMembers();
        int totalPages = Math.max(1, (int) Math.ceil(staff.size() / (double) PER_PAGE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        SitakoGuiHolder holder = new SitakoGuiHolder(SitakoGuiHolder.GuiType.STAFF_LIST, null, null, null, safePage);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                TextUtil.mm("<dark_gray>✦ <gradient:#9863E7:#00CCFF><bold>STAFF ROSTER</bold></gradient> <dark_gray>(" + staff.size() + ")</dark_gray>")
        );
        holder.setInventory(inv);

        ItemStack pane = StoreGUI.createPane(Material.BLACK_STAINED_GLASS_PANE);
        for (int i = 0; i < 9; i++) {
            inv.setItem(i, pane);
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, pane);
        }

        long onlineCount = staff.stream().filter(StaffMemberInfo::isOnline).count();
        ItemStack header = new ItemStack(Material.NETHER_STAR);
        ItemMeta hm = header.getItemMeta();
        hm.displayName(TextUtil.gui("<gradient:#9863E7:#00CCFF><bold>Sitako Staff Team</bold></gradient>"));
        hm.lore(List.of(
                TextUtil.gui("<gray>Online Staff:</gray> <green>" + onlineCount + "</green>"),
                TextUtil.gui("<gray>Total Staff:</gray> <white>" + staff.size() + "</white>"),
                Component.empty(),
                TextUtil.gui("<yellow>Left-Click:</yellow> <white>Manage custom perms</white>")
        ));
        header.setItemMeta(hm);
        inv.setItem(4, header);

        int start = safePage * PER_PAGE;
        int end = Math.min(staff.size(), start + PER_PAGE);
        for (int idx = start; idx < end; idx++) {
            StaffMemberInfo member = staff.get(idx);
            int slot = 9 + (idx - start);

            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta sm = (SkullMeta) head.getItemMeta();
            OfflinePlayer op = Bukkit.getOfflinePlayer(member.getUuid());
            sm.setOwningPlayer(op);
            sm.displayName(TextUtil.gui(
                    (member.isOnline() ? "<green>● </green>" : "<red>● </red>") + "<white><bold>" + member.getName() + "</bold></white>"
            ));
            sm.lore(List.of(
                    TextUtil.gui("<gray>Rank:</gray> <rank>",
                            TextUtil.rankTag(plugin.getAnimationManager().getStaticRank(member.getRank()))),
                    TextUtil.gui("<gray>Status:</gray> " + (member.isOnline() ? "<green>Online</green>" : "<red>Offline</red>")),
                    TextUtil.gui("<gray>Duration:</gray> <yellow>" + TimeUtil.formatRemaining(member.getExpiresAt()) + "</yellow>"),
                    Component.empty(),
                    TextUtil.gui("<aqua>Click to open /pperm GUI</aqua>")
            ));
            head.setItemMeta(sm);
            inv.setItem(slot, head);
            holder.setSlotAction(slot, "perms:" + member.getUuid() + ":" + member.getName());
        }

        if (staff.isEmpty()) {
            ItemStack empty = new ItemStack(Material.BARRIER);
            ItemMeta em = empty.getItemMeta();
            em.displayName(TextUtil.gui("<gray>No staff members assigned yet</gray>"));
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

        ItemStack close = new ItemStack(Material.BARRIER);
        ItemMeta cm = close.getItemMeta();
        cm.displayName(TextUtil.gui("<red><bold>✖ Close</bold></red>"));
        close.setItemMeta(cm);
        inv.setItem(49, close);
        holder.setSlotAction(49, "close");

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
