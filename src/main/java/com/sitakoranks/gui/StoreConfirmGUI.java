package com.sitakoranks.gui;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.StoreRankEntry;
import com.sitakoranks.store.StoreManager;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/**
 * Confirmation modal before deducting Coins for a rank upgrade in /store.
 */
public final class StoreConfirmGUI {

    private StoreConfirmGUI() {
    }

    public static void open(SitakoRanksPlugin plugin, Player player, StoreRankEntry entry) {
        StoreManager store = plugin.getStoreManager();
        String title = store.getStoreConfig().getString(
                "gui.confirm-title",
                "<dark_gray>✦ <gradient:#32FF6A:#88FFAA><bold>CONFIRM PURCHASE</bold></gradient>"
        );

        SitakoGuiHolder holder = new SitakoGuiHolder(
                SitakoGuiHolder.GuiType.STORE_CONFIRM,
                player.getUniqueId(),
                player.getName(),
                entry.getRankId(),
                0
        );
        Inventory inv = Bukkit.createInventory(holder, 27, TextUtil.mm(title));
        holder.setInventory(inv);

        ItemStack bg = StoreGUI.createPane(Material.BLACK_STAINED_GLASS_PANE);
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, bg);
        }

        // Confirm button (slot 11)
        ItemStack confirm = new ItemStack(Material.LIME_CONCRETE);
        ItemMeta cm = confirm.getItemMeta();
        cm.displayName(TextUtil.gui("<green><bold>✔ CONFIRM PURCHASE</bold></green>"));
        cm.lore(List.of(
                TextUtil.gui("<gray>Rank:</gray> " + entry.getDisplay()),
                TextUtil.gui("<gray>Cost:</gray> <gold><bold>" + entry.getPrice() + " " + store.getCurrencyUnitLabel() + "</bold></gold>"),
                Component.empty(),
                TextUtil.gui("<green>Click to complete purchase</green>")
        ));
        cm.addEnchant(Enchantment.DURABILITY, 1, true);
        cm.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        confirm.setItemMeta(cm);
        inv.setItem(11, confirm);
        holder.setSlotAction(11, "confirm");

        // Preview item (slot 13)
        ItemStack preview = new ItemStack(entry.getMaterial());
        ItemMeta pm = preview.getItemMeta();
        pm.displayName(TextUtil.gui(entry.getDisplay()));
        pm.lore(List.of(
                TextUtil.gui("<gray>Price:</gray> <gold>" + entry.getPrice() + " " + store.getCurrencyUnitLabel() + "</gold>"),
                TextUtil.gui("<gray>Your Balance:</gray> <yellow>" + plugin.getCoinManager().getCoins(player.getUniqueId()) + " " + store.getCurrencyUnitLabel() + "</yellow>")
        ));
        preview.setItemMeta(pm);
        inv.setItem(13, preview);

        // Cancel button (slot 15)
        ItemStack cancel = new ItemStack(Material.RED_CONCRETE);
        ItemMeta xm = cancel.getItemMeta();
        xm.displayName(TextUtil.gui("<red><bold>✖ CANCEL</bold></red>"));
        xm.lore(List.of(TextUtil.gui("<gray>Return to rank store</gray>")));
        cancel.setItemMeta(xm);
        inv.setItem(15, cancel);
        holder.setSlotAction(15, "cancel");

        player.openInventory(inv);
    }
}
