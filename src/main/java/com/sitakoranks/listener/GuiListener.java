package com.sitakoranks.listener;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.gui.PermGUI;
import com.sitakoranks.gui.RankPermGUI;
import com.sitakoranks.gui.SitakoGuiHolder;
import com.sitakoranks.gui.StaffListGUI;
import com.sitakoranks.gui.StoreConfirmGUI;
import com.sitakoranks.gui.StoreGUI;
import com.sitakoranks.model.Rank;
import com.sitakoranks.model.StoreRankEntry;
import com.sitakoranks.permission.PermissionResolver;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.UUID;

/**
 * Handles clicks & drags cleanly across all SitakoRanks GUIs.
 */
public class GuiListener implements Listener {

    private final SitakoRanksPlugin plugin;

    public GuiListener(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SitakoGuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEmcTechViewCommand(PlayerCommandPreprocessEvent event) {
        String msg = event.getMessage().trim();
        String lower = msg.toLowerCase(java.util.Locale.ROOT);
        if (!lower.startsWith("/emctech ") && !lower.startsWith("/emc ")) {
            return;
        }
        String[] parts = msg.split("\\s+");
        if (parts.length < 2 || !parts[1].equalsIgnoreCase("viewemc")) {
            return;
        }
        Player sender = event.getPlayer();
        event.setCancelled(true);

        Player target = sender;
        if (parts.length >= 3) {
            target = Bukkit.getPlayerExact(parts[2]);
            if (target == null) {
                target = Bukkit.getPlayer(parts[2]);
            }
            if (target == null) {
                sender.sendMessage(TextUtil.mm("<red>Player <yellow>" + parts[2] + "</yellow> is not online.</red>"));
                return;
            }
        }

        try {
            Class<?> storage = Class.forName("io.github.sefiraat.emctech.emc.EmcStorage");
            Object emcObj = storage.getMethod("getEmc", Player.class).invoke(null, target);
            double emc = emcObj instanceof Number n ? n.doubleValue() : 0.0;
            String formatted = java.text.NumberFormat.getNumberInstance(java.util.Locale.US).format(emc);
            if (target.getUniqueId().equals(sender.getUniqueId())) {
                sender.sendMessage(TextUtil.mm("<gold>Current EMC: <white>" + formatted + "</white></gold>"));
            } else {
                sender.sendMessage(TextUtil.mm("<gold>" + target.getName() + "'s current EMC: <white>" + formatted + "</white></gold>"));
            }
        } catch (Throwable t) {
            sender.sendMessage(TextUtil.mm("<red>EMCTech is not available right now.</red>"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onKitPreviewBackClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getView().getTopInventory().getHolder() != null
                || event.getView().getTopInventory().getSize() != 54) {
            return;
        }
        if (event.getRawSlot() != 45) {
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() != Material.ARROW) {
            return;
        }
        String plainTitle = TextUtil.plain(event.getView().title());
        if (plainTitle.contains("ᴋɪᴛ ᴘʀᴇᴠɪᴇᴡ") || plainTitle.toLowerCase(java.util.Locale.ROOT).contains("kit preview")) {
            event.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.2f);
                    player.performCommand("kits");
                }
            });
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        InventoryHolder rawHolder = event.getView().getTopInventory().getHolder();
        if (!(rawHolder instanceof SitakoGuiHolder holder)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() == null
                || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
            return;
        }

        String action = holder.getSlotAction(event.getRawSlot());
        if (action == null) {
            return;
        }

        switch (holder.getType()) {
            case STORE_MAIN -> handleStoreMain(player, action);
            case STORE_CONFIRM -> handleStoreConfirm(player, holder, action);
            case PERM_LIST -> handlePermList(player, holder, action, event.isRightClick());
            case STAFF_LIST -> handleStaffList(player, action);
            case RANK_SELECTOR -> handleRankSelector(player, action);
            case RANK_PERM_LIST -> handleRankPermList(player, holder, action, event.isRightClick());
        }
    }

    private void handleStoreMain(Player player, String action) {
        if (action.equals("close")) {
            player.closeInventory();
            return;
        }
        if (action.equals("contact")) {
            player.closeInventory();
            sendContactPurchaseMessage(player, null);
            return;
        }
        if (action.startsWith("buy:")) {
            String rankId = action.substring(4);
            StoreRankEntry entry = plugin.getStoreManager().getEntry(rankId);
            if (entry == null) {
                return;
            }
            Rank target = plugin.getRankManager().getRank(rankId);
            Rank current = plugin.getRankManager().getPlayerRank(player.getUniqueId());
            if (target != null && current.getWeight() >= target.getWeight()) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                player.sendMessage(TextUtil.mm("<dark_gray>[<gradient:#00FF5A:#FFD700>Store</gradient>]</dark_gray> <#4ADE80>You already own </#4ADE80><rank><#4ADE80> or a higher rank!</#4ADE80>",
                        TextUtil.rankTag(plugin.getAnimationManager().getStaticRank(target))));
                return;
            }
            player.closeInventory();
            sendContactPurchaseMessage(player, target);
        }
    }

    private void sendContactPurchaseMessage(Player player, Rank target) {
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.35f);
        player.sendMessage(TextUtil.mm("<dark_gray>\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500</dark_gray>"));
        if (target != null) {
            player.sendMessage(TextUtil.mm(
                    "<#00FF5A>\u2726</#00FF5A> <bold><gradient:#00FF5A:#FFD700>TAKOMC STORE</gradient></bold> <dark_gray>\u00BB</dark_gray> <white>Want to buy </white><dark_gray>[</dark_gray><rank><dark_gray>]</dark_gray><white>?</white>",
                    TextUtil.rankTag(plugin.getAnimationManager().getStaticRank(target))
            ));
        } else {
            player.sendMessage(TextUtil.mm(
                    "<#00FF5A>\u2726</#00FF5A> <bold><gradient:#00FF5A:#FFD700>TAKOMC STORE</gradient></bold> <dark_gray>\u00BB</dark_gray> <white>Rank Purchases</white>"
            ));
        }
        player.sendMessage(TextUtil.mm(
                "  <#FBBF24>\u00BB</#FBBF24> <gray>Please contact an </gray><#00FF5A><bold>OWNER</bold></#00FF5A><gray> or </gray><#22D3C5><bold>H-DEV</bold></#22D3C5><gray> to buy this rank!</gray>"
        ));
        java.util.List<Player> contacts = new java.util.ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            Rank r = plugin.getRankManager().getPlayerRank(online.getUniqueId());
            if (r == null) continue;
            String id = r.getId();
            if (!id.equals("owner") && !id.equals("h-developer")) continue;
            boolean vanished = false;
            for (var mv : online.getMetadata("vanished")) {
                if (mv.asBoolean()) { vanished = true; break; }
            }
            if (!vanished) contacts.add(online);
        }
        if (!contacts.isEmpty()) {
            net.kyori.adventure.text.Component line = TextUtil.mm("  <#4ADE80>\u2022</#4ADE80> <gray>Online now (click to message): </gray>");
            for (int i = 0; i < contacts.size(); i++) {
                Player staff = contacts.get(i);
                if (i > 0) line = line.append(TextUtil.mm("<dark_gray>, </dark_gray>"));
                line = line.append(TextUtil.mm("<#38BDF8><underlined>" + staff.getName() + "</underlined></#38BDF8>")
                        .clickEvent(ClickEvent.suggestCommand("/msg " + staff.getName() + " Hi! I want to buy a rank "))
                        .hoverEvent(HoverEvent.showText(TextUtil.mm("<#4ADE80>Click to message " + staff.getName() + "</#4ADE80>"))));
            }
            player.sendMessage(line);
        }
        player.sendMessage(TextUtil.mm("<dark_gray>\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500</dark_gray>"));
    }

    private void handleStoreConfirm(Player player, SitakoGuiHolder holder, String action) {
        if (action.equals("cancel")) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 0.9f);
            StoreGUI.open(plugin, player);
            return;
        }
        if (action.equals("confirm")) {
            StoreRankEntry entry = plugin.getStoreManager().getEntry(holder.getPayload());
            player.closeInventory();
            if (entry != null) {
                plugin.getStoreManager().purchaseRank(player, entry);
            }
        }
    }

    private void handlePermList(Player player, SitakoGuiHolder holder, String action, boolean rightClick) {
        UUID targetUuid = holder.getTargetUuid();
        String targetName = holder.getTargetName();

        if (action.startsWith("page:")) {
            int nextPage = Integer.parseInt(action.substring(5));
            PermGUI.open(plugin, player, targetUuid, targetName, nextPage);
            return;
        }
        if (action.equals("add_suggest")) {
            player.closeInventory();
            String cmd = "/pperm add " + targetName + " ";
            player.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<green><bold>[Click here to add a permission for " + targetName + "]</bold></green> <gray>(" + cmd + "<node>)</gray>")
                    .clickEvent(ClickEvent.suggestCommand(cmd))
                    .hoverEvent(HoverEvent.showText(TextUtil.mm("<yellow>Click to fill: " + cmd + "</yellow>"))));
            return;
        }
        if (action.equals("clear")) {
            plugin.getPermissionManager().clearCustomPermissions(targetUuid);
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.2f);
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Cleared all custom permissions for <white>" + targetName + "</white>.</yellow>"));
            PermGUI.open(plugin, player, targetUuid, targetName, 0);
            return;
        }
        if (action.startsWith("perm:")) {
            String node = action.substring(5);
            if (rightClick) {
                plugin.getPermissionManager().removeCustomPermission(targetUuid, node);
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1.2f);
            } else {
                Map<String, Boolean> current = plugin.getPermissionManager().getCustomPermissions(targetUuid);
                boolean currVal = Boolean.TRUE.equals(current.get(node));
                plugin.getPermissionManager().addCustomPermission(targetUuid, currVal ? ("-" + node) : node);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
            }
            PermGUI.open(plugin, player, targetUuid, targetName, holder.getPage());
        }
    }

    private void handleStaffList(Player player, String action) {
        if (action.equals("close")) {
            player.closeInventory();
            return;
        }
        if (action.startsWith("page:")) {
            int nextPage = Integer.parseInt(action.substring(5));
            StaffListGUI.open(plugin, player, nextPage);
            return;
        }
        if (action.startsWith("perms:")) {
            String[] parts = action.split(":", 3);
            if (parts.length == 3) {
                UUID targetUuid = UUID.fromString(parts[1]);
                String targetName = parts[2];
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
                PermGUI.open(plugin, player, targetUuid, targetName, 0);
            }
        }
    }

    private void handleRankSelector(Player player, String action) {
        if (action.equals("close")) {
            player.closeInventory();
            return;
        }
        if (action.startsWith("page:")) {
            int nextPage = Integer.parseInt(action.substring(5));
            RankPermGUI.openRankSelector(plugin, player, nextPage);
            return;
        }
        if (action.startsWith("open:")) {
            Rank rank = plugin.getRankManager().getRank(action.substring(5));
            if (rank != null) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
                RankPermGUI.openRankPermissions(plugin, player, rank, 0);
            }
        }
    }

    private void handleRankPermList(Player player, SitakoGuiHolder holder, String action, boolean rightClick) {
        String rankId = holder.getPayload();
        Rank rank = plugin.getRankManager().getRank(rankId);
        if (rank == null) {
            player.closeInventory();
            return;
        }
        if (action.equals("back")) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
            RankPermGUI.openRankSelector(plugin, player, 0);
            return;
        }
        if (action.startsWith("page:")) {
            int nextPage = Integer.parseInt(action.substring(5));
            RankPermGUI.openRankPermissions(plugin, player, rank, nextPage);
            return;
        }
        if (action.equals("add_suggest")) {
            player.closeInventory();
            String cmd = "/rank perm " + rank.getId() + " add ";
            player.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<green><bold>[Click here to add a permission to " + rank.getId() + "]</bold></green> <gray>(prefix with '-' to negate)</gray>")
                    .clickEvent(ClickEvent.suggestCommand(cmd))
                    .hoverEvent(HoverEvent.showText(TextUtil.mm("<yellow>Click to fill: " + cmd + "</yellow>"))));
            return;
        }
        if (action.equals("search_suggest")) {
            player.closeInventory();
            String cmd = "/rank perm " + rank.getId() + " effective ";
            player.sendMessage(TextUtil.mm(plugin.getPrefix()
                    + "<aqua><bold>[Click here to search effective permissions for " + rank.getId() + "]</bold></aqua>")
                    .clickEvent(ClickEvent.suggestCommand(cmd))
                    .hoverEvent(HoverEvent.showText(TextUtil.mm("<yellow>Example: " + cmd + "shop</yellow>"))));
            return;
        }
        if (action.startsWith("perm:")) {
            String raw = action.substring(5);
            PermissionResolver.ParsedRule parsed = PermissionResolver.normalizeRawNode(raw);
            if (rightClick) {
                plugin.getRankManager().removeRankPermission(rank.getId(), parsed.node());
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1.2f);
            } else {
                String flipped = parsed.value() ? ("-" + parsed.node()) : parsed.node();
                plugin.getRankManager().addRankPermission(rank.getId(), flipped);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1.0f, 1.2f);
            }
            Rank refreshed = plugin.getRankManager().getRank(rank.getId());
            if (refreshed != null) {
                RankPermGUI.openRankPermissions(plugin, player, refreshed, holder.getPage());
            }
        }
    }
}
