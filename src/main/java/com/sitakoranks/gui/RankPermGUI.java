package com.sitakoranks.gui;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.Rank;
import com.sitakoranks.permission.PermissionResolver;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Interactive in-game GUI for browsing all 25 ranks and viewing/flipping/adding/removing rank permissions live.
 */
public final class RankPermGUI {

    private static final int PER_PAGE = 36;

    private RankPermGUI() {
    }

    public static void openRankSelector(SitakoRanksPlugin plugin, Player viewer, int page) {
        List<Rank> allRanks = plugin.getRankManager().getRanksSortedByWeightDesc();
        int totalPages = Math.max(1, (int) Math.ceil(allRanks.size() / (double) PER_PAGE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        SitakoGuiHolder holder = new SitakoGuiHolder(SitakoGuiHolder.GuiType.RANK_SELECTOR, null, null, null, safePage);
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                TextUtil.mm("<dark_gray>✦ <gradient:#00FF5A:#FFD700><bold>RANK PERMISSIONS</bold></gradient> <dark_gray>(" + allRanks.size() + ")</dark_gray>")
        );
        holder.setInventory(inv);

        ItemStack pane = StoreGUI.createPane(Material.BLACK_STAINED_GLASS_PANE);
        for (int i = 0; i < 9; i++) {
            inv.setItem(i, pane);
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, pane);
        }

        ItemStack header = new ItemStack(Material.BOOK);
        ItemMeta hm = header.getItemMeta();
        hm.displayName(TextUtil.gui("<gradient:#00FF5A:#FFD700><bold>Select a Rank to Manage</bold></gradient>"));
        hm.lore(List.of(
                TextUtil.gui("<gray>Click any rank below to view,</gray>"),
                TextUtil.gui("<gray>add, remove, or flip its permissions live.</gray>")
        ));
        header.setItemMeta(hm);
        inv.setItem(4, header);

        int start = safePage * PER_PAGE;
        int end = Math.min(allRanks.size(), start + PER_PAGE);
        for (int idx = start; idx < end; idx++) {
            Rank rank = allRanks.get(idx);
            int slot = 9 + (idx - start);

            ItemStack item = new ItemStack(iconForRank(rank));
            ItemMeta meta = item.getItemMeta();
            meta.displayName(TextUtil.gui("<rank> <dark_gray>(" + rank.getId() + ")</dark_gray>",
                    TextUtil.rankTag(plugin.getAnimationManager().getStaticRank(rank))));

            long posCount = rank.getPermissions().stream().filter(p -> !p.startsWith("-")).count();
            long negCount = rank.getPermissions().size() - posCount;
            String parents = rank.getInherits().isEmpty() ? "None" : String.join(", ", rank.getInherits());

            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.gui("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
            lore.add(TextUtil.gui("<gray>Weight:</gray> <yellow>" + rank.getWeight() + "</yellow>"
                    + (rank.isStaff() ? " <gold>[STAFF]</gold>" : "")));
            lore.add(TextUtil.gui("<gray>Inherits:</gray> <aqua>" + parents + "</aqua>"));
            lore.add(TextUtil.gui("<gray>Own Perms:</gray> <green>+" + posCount + "</green> <dark_gray>/</dark_gray> <red>-" + negCount + "</red>"));
            lore.add(Component.empty());
            lore.add(TextUtil.gui("<yellow>» Click to view & edit permissions</yellow>"));
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);

            inv.setItem(slot, item);
            holder.setSlotAction(slot, "open:" + rank.getId());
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

    public static void openRankPermissions(SitakoRanksPlugin plugin, Player viewer, Rank rank, int page) {
        List<String> perms = rank.getPermissions();
        int totalPages = Math.max(1, (int) Math.ceil(perms.size() / (double) PER_PAGE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        SitakoGuiHolder holder = new SitakoGuiHolder(
                SitakoGuiHolder.GuiType.RANK_PERM_LIST,
                null,
                rank.getId(),
                rank.getId(),
                safePage
        );
        Inventory inv = Bukkit.createInventory(
                holder,
                54,
                TextUtil.mm("<dark_gray>✦ <gradient:#00FF5A:#FFD700><bold>" + rank.getId().toUpperCase()
                        + "</bold></gradient> <gray>Perms (" + (safePage + 1) + "/" + totalPages + ")</gray>")
        );
        holder.setInventory(inv);

        ItemStack pane = StoreGUI.createPane(Material.BLACK_STAINED_GLASS_PANE);
        for (int i = 0; i < 9; i++) {
            inv.setItem(i, pane);
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, pane);
        }

        // Header info (slot 4)
        String parents = rank.getInherits().isEmpty() ? "None" : String.join(", ", rank.getInherits());
        ItemStack info = new ItemStack(iconForRank(rank));
        ItemMeta im = info.getItemMeta();
        im.displayName(TextUtil.gui("<rank>", TextUtil.rankTag(plugin.getAnimationManager().getStaticRank(rank))));
        im.lore(List.of(
                TextUtil.gui("<gray>Rank ID:</gray> <white>" + rank.getId() + "</white> <dark_gray>(w:" + rank.getWeight() + ")</dark_gray>"),
                TextUtil.gui("<gray>Inherits:</gray> <aqua>" + parents + "</aqua>"),
                TextUtil.gui("<gray>Own Permissions:</gray> <white>" + perms.size() + "</white>"),
                Component.empty(),
                TextUtil.gui("<yellow>Left-Click dye:</yellow> <white>Flip + / -</white>"),
                TextUtil.gui("<red>Right-Click dye:</red> <white>Remove permission</white>")
        ));
        im.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        info.setItemMeta(im);
        inv.setItem(4, info);

        int start = safePage * PER_PAGE;
        int end = Math.min(perms.size(), start + PER_PAGE);
        for (int idx = start; idx < end; idx++) {
            String raw = perms.get(idx);
            PermissionResolver.ParsedRule parsed = PermissionResolver.normalizeRawNode(raw);
            int slot = 9 + (idx - start);

            ItemStack dye = new ItemStack(parsed.value() ? Material.LIME_DYE : Material.RED_DYE);
            ItemMeta dm = dye.getItemMeta();
            dm.displayName(TextUtil.gui(
                    (parsed.value() ? "<green>+ " : "<red>- ") + parsed.node() + (parsed.value() ? "</green>" : "</red>")
            ));
            dm.lore(List.of(
                    TextUtil.gui("<gray>State:</gray> " + (parsed.value() ? "<green>GRANTED (true)</green>" : "<red>NEGATED (false)</red>")),
                    Component.empty(),
                    TextUtil.gui("<yellow>Left-Click:</yellow> <white>Flip to " + (parsed.value() ? "NEGATED (-)" : "GRANTED (+)") + "</white>"),
                    TextUtil.gui("<red>Right-Click:</red> <white>Remove from " + rank.getId() + "</white>")
            ));
            dye.setItemMeta(dm);
            inv.setItem(slot, dye);
            holder.setSlotAction(slot, "perm:" + raw);
        }

        if (perms.isEmpty()) {
            ItemStack empty = new ItemStack(Material.PAPER);
            ItemMeta em = empty.getItemMeta();
            em.displayName(TextUtil.gui("<gray>No direct permissions on " + rank.getId() + "</gray>"));
            em.lore(List.of(
                    TextUtil.gui("<gray>Inherits from:</gray> <aqua>" + parents + "</aqua>"),
                    TextUtil.gui("<green>Click the Emerald below to add one!</green>")
            ));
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

        // Add permission button (slot 48)
        ItemStack addBtn = new ItemStack(Material.EMERALD);
        ItemMeta am = addBtn.getItemMeta();
        am.displayName(TextUtil.gui("<green><bold>+ Add Permission</bold></green>"));
        am.lore(List.of(
                TextUtil.gui("<gray>Click to get a clickable command in chat:</gray>"),
                TextUtil.gui("<yellow>/rank perm " + rank.getId() + " add <node|-node></yellow>")
        ));
        addBtn.setItemMeta(am);
        inv.setItem(48, addBtn);
        holder.setSlotAction(48, "add_suggest");

        // Back to rank selector (slot 49)
        ItemStack backBtn = new ItemStack(Material.BOOK);
        ItemMeta bm = backBtn.getItemMeta();
        bm.displayName(TextUtil.gui("<gold><bold>« All Ranks</bold></gold>"));
        backBtn.setItemMeta(bm);
        inv.setItem(49, backBtn);
        holder.setSlotAction(49, "back");

        // Search / Effective button (slot 50)
        ItemStack searchBtn = new ItemStack(Material.COMPASS);
        ItemMeta sm = searchBtn.getItemMeta();
        sm.displayName(TextUtil.gui("<aqua><bold>Search Effective Perms</bold></aqua>"));
        sm.lore(List.of(
                TextUtil.gui("<gray>Shows own + inherited permissions.</gray>"),
                TextUtil.gui("<yellow>/rank perm " + rank.getId() + " effective <keyword></yellow>")
        ));
        searchBtn.setItemMeta(sm);
        inv.setItem(50, searchBtn);
        holder.setSlotAction(50, "search_suggest");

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

    private static Material iconForRank(Rank rank) {
        if (rank.getId().equals("owner")) return Material.NETHER_STAR;
        if (rank.getId().equals("developer")) return Material.COMMAND_BLOCK;
        if (rank.getId().equals("manager") || rank.getId().equals("supervisor")) return Material.EMERALD_BLOCK;
        if (rank.getId().contains("admin")) return Material.REDSTONE_BLOCK;
        if (rank.getId().contains("moderator")) return Material.LAPIS_BLOCK;
        if (rank.getId().contains("helper")) return Material.LIME_CONCRETE;
        if (rank.getId().equals("builder")) return Material.BRICKS;
        if (rank.getId().equals("media") || rank.getId().equals("streamer")) return Material.JUKEBOX;
        if (rank.getId().equals("sponsor") || rank.getId().equals("partner")) return Material.DIAMOND_BLOCK;
        if (rank.getId().equals("god") || rank.getId().equals("supreme")) return Material.GOLD_BLOCK;
        if (rank.getId().equals("legend") || rank.getId().equals("elite")) return Material.AMETHYST_BLOCK;
        if (rank.getId().equals("hero") || rank.getId().equals("gang")) return Material.IRON_BLOCK;
        return Material.PAPER;
    }
}
