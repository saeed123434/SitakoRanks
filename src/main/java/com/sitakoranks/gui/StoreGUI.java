package com.sitakoranks.gui;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.Rank;
import com.sitakoranks.model.StoreRankEntry;
import com.sitakoranks.store.StoreManager;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Sleek Crafto-inspired 45-slot /store GUI showcasing donor ranks, real rank permissions/perks,
 * ownership status, and direct contact instructions (Owner / H-Dev).
 */
public final class StoreGUI {

    private StoreGUI() {
    }

    public static void open(SitakoRanksPlugin plugin, Player player) {
        StoreManager store = plugin.getStoreManager();
        int size = store.getStoreConfig().getInt("gui.size", 45);
        if (size < 27 || size > 54 || size % 9 != 0) {
            size = 45;
        }
        String titleStr = store.getStoreConfig().getString(
                "gui.title",
                "<#00FF5A><bold>\u2726 <gradient:#00FF5A:#FFD700>TAKOMC STORE</gradient> \u2726</bold></#00FF5A>"
        );

        SitakoGuiHolder holder = new SitakoGuiHolder(SitakoGuiHolder.GuiType.STORE_MAIN, player.getUniqueId(), player.getName(), null, 0);
        Inventory inv = Bukkit.createInventory(holder, size, TextUtil.mm(titleStr));
        holder.setInventory(inv);

        // Clean Crafto-style dark glass border + emerald corner accents (open middle so rank cards pop!)
        int rows = size / 9;
        ItemStack darkGlass = createPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack accentGlass = createPane(Material.LIME_STAINED_GLASS_PANE);
        for (int i = 0; i < size; i++) {
            int row = i / 9;
            int col = i % 9;
            if ((row == 0 || row == rows - 1) && (col == 0 || col == 8)) {
                inv.setItem(i, accentGlass);
            } else if (row == 0 || row == rows - 1 || col == 0 || col == 8) {
                inv.setItem(i, darkGlass);
            }
        }

        Rank playerRank = plugin.getRankManager().getPlayerRank(player.getUniqueId());
        int totalStoreRanks = store.getEntries().size();
        int unlockedStoreRanks = 0;
        for (StoreRankEntry entry : store.getEntries()) {
            Rank tr = plugin.getRankManager().getRank(entry.getRankId());
            if (tr != null && playerRank.getWeight() >= tr.getWeight()) {
                unlockedStoreRanks++;
            }
        }

        // Top-center player profile head (slot 4)
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta headMeta = (SkullMeta) head.getItemMeta();
        headMeta.setOwningPlayer(player);
        headMeta.displayName(TextUtil.gui("<gradient:#00FF5A:#FFD700><bold>" + player.getName() + "</bold></gradient>"));
        List<Component> headLore = new ArrayList<>();
        headLore.add(TextUtil.gui("<dark_gray>\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500</dark_gray>"));
        headLore.add(TextUtil.gui("<#64748B>\u2022 </#64748B><#94A3B8>Current Rank:</#94A3B8> <rank>",
                TextUtil.rankTag(plugin.getAnimationManager().getStaticRank(playerRank))));
        headLore.add(TextUtil.gui("<#64748B>\u2022 </#64748B><#94A3B8>Store Progress:</#94A3B8> <#FDE047>" + unlockedStoreRanks + "</#FDE047><dark_gray>/</dark_gray><#4ADE80>" + totalStoreRanks + " Ranks</#4ADE80>"));
        headLore.add(TextUtil.gui("<#64748B>\u2022 </#64748B><#94A3B8>Server:</#94A3B8> <#4ADE80>TakoMC Survival</#4ADE80>"));
        headLore.add(TextUtil.gui("<dark_gray>\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500</dark_gray>"));
        headMeta.lore(headLore);
        head.setItemMeta(headMeta);
        inv.setItem(4, head);

        // Populate rank cards
        for (StoreRankEntry entry : store.getEntries()) {
            int slot = entry.getSlot();
            if (slot < 0 || slot >= size) {
                continue;
            }
            Rank targetRank = plugin.getRankManager().getRank(entry.getRankId());
            boolean ownedOrHigher = targetRank != null && playerRank.getWeight() >= targetRank.getWeight();

            ItemStack item = new ItemStack(entry.getMaterial());
            ItemMeta meta = item.getItemMeta();
            meta.displayName(TextUtil.gui(entry.getDisplay()));

            List<Component> lore = new ArrayList<>();
            lore.add(TextUtil.gui("<dark_gray>\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500</dark_gray>"));
            for (String feat : entry.getFeatures()) {
                lore.add(TextUtil.gui(feat));
            }
            lore.add(TextUtil.gui("<dark_gray>\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500</dark_gray>"));
            if (ownedOrHigher) {
                lore.add(TextUtil.gui("<#4ADE80><bold>\u2714 ALREADY OWNED OR HIGHER</bold></#4ADE80>"));
                meta.addEnchant(Enchantment.DURABILITY, 1, true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            } else {
                lore.add(TextUtil.gui("<#FBBF24><bold>\u00BB CLICK TO BUY</bold></#FBBF24>"));
                lore.add(TextUtil.gui("<#94A3B8>Contact an <#00FF5A>OWNER</#00FF5A> or <#22D3C5>H-DEV</#22D3C5></#94A3B8>"));
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            meta.lore(lore);
            item.setItemMeta(meta);

            inv.setItem(slot, item);
            holder.setSlotAction(slot, "buy:" + entry.getRankId());
        }

        // Bottom-center How to Buy / Contact info item (slot size - 5 = 40)
        int infoSlot = size - 5;
        ItemStack infoBtn = new ItemStack(Material.SUNFLOWER);
        ItemMeta infoMeta = infoBtn.getItemMeta();
        infoMeta.displayName(TextUtil.gui("<#FDE047><bold>\u2726 HOW TO BUY A RANK \u2726</bold></#FDE047>"));
        infoMeta.lore(List.of(
                TextUtil.gui("<dark_gray>\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500</dark_gray>"),
                TextUtil.gui("<#94A3B8>To purchase any rank, please</#94A3B8>"),
                TextUtil.gui("<#94A3B8>contact an <#00FF5A><bold>OWNER</bold></#00FF5A> or <#22D3C5><bold>H-DEV</bold></#22D3C5>!</#94A3B8>"),
                Component.empty(),
                TextUtil.gui("<#FBBF24>\u00BB Click for staff contact info</#FBBF24>")
        ));
        infoBtn.setItemMeta(infoMeta);
        inv.setItem(infoSlot, infoBtn);
        holder.setSlotAction(infoSlot, "contact");

        // Bottom-right Close button (slot size - 1 = 44)
        int closeSlot = size - 1;
        ItemStack closeBtn = new ItemStack(Material.BARRIER);
        ItemMeta closeMeta = closeBtn.getItemMeta();
        closeMeta.displayName(TextUtil.gui("<#F43F5E><bold>\u2716 Close Store</bold></#F43F5E>"));
        closeBtn.setItemMeta(closeMeta);
        inv.setItem(closeSlot, closeBtn);
        holder.setSlotAction(closeSlot, "close");

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.25f);
    }

    static ItemStack createPane(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        meta.displayName(Component.empty());
        pane.setItemMeta(meta);
        return pane;
    }
}
