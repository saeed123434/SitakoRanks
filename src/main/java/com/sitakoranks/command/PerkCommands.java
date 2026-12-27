package com.sitakoranks.command;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.util.TextUtil;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Donor perk commands: {@code /workbench}, {@code /enderchest}, {@code /feed},
 * {@code /heal}, {@code /condense}, {@code /hat}, and {@code /near}.
 */
public class PerkCommands implements CommandExecutor {

    private static final Map<Material, CondenseRule> CONDENSE_RULES = new LinkedHashMap<>();

    static {
        CONDENSE_RULES.put(Material.COAL, new CondenseRule(Material.COAL_BLOCK, 9));
        CONDENSE_RULES.put(Material.IRON_INGOT, new CondenseRule(Material.IRON_BLOCK, 9));
        CONDENSE_RULES.put(Material.RAW_IRON, new CondenseRule(Material.RAW_IRON_BLOCK, 9));
        CONDENSE_RULES.put(Material.GOLD_INGOT, new CondenseRule(Material.GOLD_BLOCK, 9));
        CONDENSE_RULES.put(Material.RAW_GOLD, new CondenseRule(Material.RAW_GOLD_BLOCK, 9));
        CONDENSE_RULES.put(Material.COPPER_INGOT, new CondenseRule(Material.COPPER_BLOCK, 9));
        CONDENSE_RULES.put(Material.RAW_COPPER, new CondenseRule(Material.RAW_COPPER_BLOCK, 9));
        CONDENSE_RULES.put(Material.DIAMOND, new CondenseRule(Material.DIAMOND_BLOCK, 9));
        CONDENSE_RULES.put(Material.EMERALD, new CondenseRule(Material.EMERALD_BLOCK, 9));
        CONDENSE_RULES.put(Material.LAPIS_LAZULI, new CondenseRule(Material.LAPIS_BLOCK, 9));
        CONDENSE_RULES.put(Material.REDSTONE, new CondenseRule(Material.REDSTONE_BLOCK, 9));
        CONDENSE_RULES.put(Material.NETHERITE_INGOT, new CondenseRule(Material.NETHERITE_BLOCK, 9));
        CONDENSE_RULES.put(Material.AMETHYST_SHARD, new CondenseRule(Material.AMETHYST_BLOCK, 4));
        CONDENSE_RULES.put(Material.QUARTZ, new CondenseRule(Material.QUARTZ_BLOCK, 4));
        CONDENSE_RULES.put(Material.GLOWSTONE_DUST, new CondenseRule(Material.GLOWSTONE, 4));
        CONDENSE_RULES.put(Material.WHEAT, new CondenseRule(Material.HAY_BLOCK, 9));
        CONDENSE_RULES.put(Material.SLIME_BALL, new CondenseRule(Material.SLIME_BLOCK, 9));
        CONDENSE_RULES.put(Material.BONE_MEAL, new CondenseRule(Material.BONE_BLOCK, 9));
        CONDENSE_RULES.put(Material.IRON_NUGGET, new CondenseRule(Material.IRON_INGOT, 9));
        CONDENSE_RULES.put(Material.GOLD_NUGGET, new CondenseRule(Material.GOLD_INGOT, 9));
    }

    private final SitakoRanksPlugin plugin;

    public PerkCommands(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Only players can use this command.</red>"));
            return true;
        }

        String cmd = command.getName().toLowerCase(Locale.ROOT);
        String perm = "sitakoranks.perks." + cmd;
        if (!player.hasPermission(perm)) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + plugin.getConfig().getString(
                    "messages.no-permission", "<red>No permission.</red>")));
            return true;
        }

        switch (cmd) {
            case "workbench" -> player.openWorkbench(null, true);
            case "enderchest" -> player.openInventory(player.getEnderChest());
            case "feed" -> {
                player.setFoodLevel(20);
                player.setSaturation(20.0f);
                player.setExhaustion(0.0f);
                player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>Your appetite has been satisfied!</green>"));
            }
            case "heal" -> {
                AttributeInstance maxHp = player.getAttribute(Attribute.GENERIC_MAX_HEALTH);
                double targetHp = maxHp != null ? maxHp.getValue() : 20.0;
                player.setHealth(targetHp);
                player.setFoodLevel(20);
                player.setSaturation(20.0f);
                player.setFireTicks(0);
                player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>You have been fully healed!</green>"));
            }
            case "hat" -> handleHat(player);
            case "condense" -> handleCondense(player);
            case "near" -> handleNear(player);
        }
        return true;
    }

    private void handleHat(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack hand = inv.getItemInMainHand();
        if (hand.getType() == Material.AIR) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>Hold an item in your hand to wear it as a hat!</red>"));
            return;
        }
        ItemStack oldHelmet = inv.getHelmet();
        ItemStack hat = hand.clone();
        hat.setAmount(1);
        if (hand.getAmount() > 1) {
            hand.setAmount(hand.getAmount() - 1);
            if (oldHelmet != null && oldHelmet.getType() != Material.AIR) {
                Map<Integer, ItemStack> overflow = inv.addItem(oldHelmet);
                overflow.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
            }
        } else {
            inv.setItemInMainHand(oldHelmet);
        }
        inv.setHelmet(hat);
        player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>Enjoy your new hat!</green>"));
    }

    private void handleCondense(Player player) {
        PlayerInventory inv = player.getInventory();
        int totalBlocksCreated = 0;

        for (Map.Entry<Material, CondenseRule> entry : CONDENSE_RULES.entrySet()) {
            Material source = entry.getKey();
            CondenseRule rule = entry.getValue();

            int available = 0;
            for (ItemStack item : inv.getStorageContents()) {
                if (item != null && item.getType() == source && !item.hasItemMeta()) {
                    available += item.getAmount();
                }
            }
            int blocks = available / rule.cost();
            if (blocks <= 0) {
                continue;
            }
            int toConsume = blocks * rule.cost();
            ItemStack[] contents = inv.getStorageContents();
            for (int i = 0; i < contents.length && toConsume > 0; i++) {
                ItemStack stack = contents[i];
                if (stack != null && stack.getType() == source && !stack.hasItemMeta()) {
                    int take = Math.min(stack.getAmount(), toConsume);
                    stack.setAmount(stack.getAmount() - take);
                    if (stack.getAmount() <= 0) {
                        contents[i] = null;
                    }
                    toConsume -= take;
                }
            }
            inv.setStorageContents(contents);

            Map<Integer, ItemStack> overflow = inv.addItem(new ItemStack(rule.result(), blocks));
            overflow.values().forEach(item -> player.getWorld().dropItemNaturally(player.getLocation(), item));
            totalBlocksCreated += blocks;
        }

        if (totalBlocksCreated > 0) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>Condensed items into <gold><bold>"
                    + totalBlocksCreated + "</bold></gold> blocks!</green>"));
        } else {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>No condensable items found in your inventory.</yellow>"));
        }
    }

    private void handleNear(Player player) {
        double radius = 200.0;
        List<NearbyEntry> nearby = new ArrayList<>();
        for (Player other : player.getWorld().getPlayers()) {
            if (other.equals(player) || !player.canSee(other)) {
                continue;
            }
            double dist = other.getLocation().distance(player.getLocation());
            if (dist <= radius) {
                nearby.add(new NearbyEntry(other.getName(), (int) Math.round(dist)));
            }
        }
        nearby.sort(Comparator.comparingInt(NearbyEntry::distance));

        if (nearby.isEmpty()) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<gray>No players nearby within 200 blocks.</gray>"));
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < nearby.size(); i++) {
            if (i > 0) {
                sb.append("<dark_gray>, </dark_gray>");
            }
            NearbyEntry e = nearby.get(i);
            sb.append("<white>").append(e.name()).append("</white> <gray>(").append(e.distance()).append("m)</gray>");
        }
        player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<aqua>Nearby players:</aqua> " + sb));
    }

    private record CondenseRule(Material result, int cost) {
    }

    private record NearbyEntry(String name, int distance) {
    }
}
