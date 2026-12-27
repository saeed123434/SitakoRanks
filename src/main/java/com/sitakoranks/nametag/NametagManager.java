package com.sitakoranks.nametag;

import com.sitakoranks.SitakoRanksPlugin;
import com.sitakoranks.model.Rank;
import com.sitakoranks.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Paper 1.20.1 above-head animated {@link TextDisplay} nametag manager.
 * <p>
 * When ProtocolLib is present (standard on survival servers), renders each player's nametag as a
 * 100% pure virtual client-side {@code TextDisplay} mounted via {@code MOUNT} packet:
 * <ul>
 *     <li>Zero real server-side {@code TextDisplay} entities (no {@code td.teleport()} glitches ever!)</li>
 *     <li>Never spawned for the owner player (physically impossible to jump into first-person view)</li>
 *     <li>Never blocks {@code /spawn}, {@code /rtp}, {@code /tpa}, {@code /warp}, or {@code /home}</li>
 * </ul>
 * Falls back cleanly to a non-passenger Bukkit {@code TextDisplay} if ProtocolLib is absent.
 */
public class NametagManager {

    private static final double SPAWN_RANGE_SQ = 48.0 * 48.0;
    private static final double DESPAWN_RANGE_SQ = 56.0 * 56.0;
    private static final AtomicInteger VIRTUAL_ENTITY_IDS = new AtomicInteger(1_900_000_000);

    private final SitakoRanksPlugin plugin;
    private final NamespacedKey nametagKey;
    private final ProtocolMountBridge mountBridge;

    // Virtual packet mode state (ProtocolLib)
    private final Map<UUID, VirtualNametag> virtualTags = new ConcurrentHashMap<>();

    // Fallback Bukkit entity state (only used when ProtocolLib is not installed)
    private final Map<UUID, TextDisplay> fallbackDisplays = new ConcurrentHashMap<>();

    public NametagManager(SitakoRanksPlugin plugin) {
        this.plugin = plugin;
        this.nametagKey = new NamespacedKey(plugin, "sitakoranks_nametag");
        this.mountBridge = new ProtocolMountBridge(plugin.getLogger());
        this.mountBridge.init();
    }

    public NamespacedKey getNametagKey() {
        return nametagKey;
    }

    public boolean isPluginNametag(Entity entity) {
        return entity instanceof TextDisplay
                && entity.getPersistentDataContainer().has(nametagKey, PersistentDataType.BYTE);
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("nametag.enabled", true);
    }

    public void sweepOrphansInAllWorlds() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            for (Entity passenger : player.getPassengers()) {
                if (isPluginNametag(passenger)) {
                    player.removePassenger(passenger);
                    passenger.remove();
                }
            }
        }
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntitiesByClass(TextDisplay.class)) {
                if (isPluginNametag(entity) && !fallbackDisplays.containsValue(entity)) {
                    entity.remove();
                }
            }
        }
    }

    public void sweepOrphansInEntities(Entity[] entities) {
        for (Entity entity : entities) {
            if (isPluginNametag(entity) && !fallbackDisplays.containsValue(entity)) {
                entity.remove();
            }
        }
    }

    public void createOrRefresh(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!isEnabled() || shouldHide(player)) {
            removeNametag(player);
            return;
        }

        // Always strip any legacy real passenger TextDisplays from older versions
        for (Entity passenger : player.getPassengers()) {
            if (isPluginNametag(passenger)) {
                player.removePassenger(passenger);
                passenger.remove();
            }
        }

        if (mountBridge.isVirtualModeAvailable()) {
            VirtualNametag vtag = virtualTags.computeIfAbsent(player.getUniqueId(),
                    k -> new VirtualNametag(VIRTUAL_ENTITY_IDS.incrementAndGet(), UUID.randomUUID()));
            Component text = buildNametagComponent(player);
            String json = mountBridge.serializeComponentJson(text);
            vtag.lastJson = json;
            syncVirtualViewers(player, vtag, text, true);
            return;
        }

        // Fallback (no ProtocolLib): Bukkit non-passenger TextDisplay
        createOrRefreshFallback(player);
    }

    /**
     * Called on significant teleports (&gt; 16 blocks) or world changes so viewers cleanly
     * drop the old client-side mount and re-spawn+mount once the player arrives.
     */
    public void syncAfterTeleport(Player player, Location destination) {
        if (player == null) {
            return;
        }
        if (mountBridge.isVirtualModeAvailable()) {
            // Destroy this player's virtual tag for all current viewers
            VirtualNametag own = virtualTags.get(player.getUniqueId());
            if (own != null) {
                destroyVirtualForAllViewers(player, own);
            }
            // Also destroy all OTHER players' virtual tags for this viewer (they left the area)
            destroyAllTagsForViewer(player);
            return;
        }

        // Fallback mode
        if (destination == null || destination.getWorld() == null) {
            return;
        }
        TextDisplay display = fallbackDisplays.get(player.getUniqueId());
        if (display == null || !display.isValid() || display.isDead()) {
            return;
        }
        if (!display.getWorld().equals(destination.getWorld())) {
            removeNametag(player);
            return;
        }
        double yOffset = plugin.getConfig().getDouble("nametag.y-offset", 0.40);
        display.teleport(new Location(
                destination.getWorld(),
                destination.getX(),
                destination.getY() + player.getHeight() + yOffset,
                destination.getZ(),
                0f,
                0f
        ));
    }

    public void removeNametag(Player player) {
        if (player == null) {
            return;
        }
        VirtualNametag vtag = virtualTags.remove(player.getUniqueId());
        if (vtag != null && mountBridge.isVirtualModeAvailable()) {
            destroyVirtualForAllViewers(player, vtag);
        }
        // Also clean this player from other tags' viewer sets on quit/remove
        if (!player.isOnline()) {
            UUID quitId = player.getUniqueId();
            for (VirtualNametag other : virtualTags.values()) {
                other.viewers.remove(quitId);
            }
        }

        TextDisplay display = fallbackDisplays.remove(player.getUniqueId());
        if (display != null && display.isValid()) {
            display.remove();
        }
        for (Entity passenger : player.getPassengers()) {
            if (isPluginNametag(passenger)) {
                player.removePassenger(passenger);
                passenger.remove();
            }
        }
    }

    public void removeAll() {
        if (mountBridge.isVirtualModeAvailable()) {
            for (Map.Entry<UUID, VirtualNametag> e : virtualTags.entrySet()) {
                Player owner = Bukkit.getPlayer(e.getKey());
                destroyVirtualForAllViewers(owner, e.getValue());
            }
        }
        virtualTags.clear();

        for (TextDisplay td : fallbackDisplays.values()) {
            if (td != null && td.isValid()) {
                td.remove();
            }
        }
        fallbackDisplays.clear();
        sweepOrphansInAllWorlds();
    }

    public void tickAll(long tickCounter) {
        if (!isEnabled()) {
            if (!virtualTags.isEmpty() || !fallbackDisplays.isEmpty()) {
                removeAll();
            }
            return;
        }

        if (mountBridge.isVirtualModeAvailable()) {
            tickAllVirtual(tickCounter);
        } else {
            tickAllFallback();
        }
    }

    private static final String DEFAULT_LINE1 = "<dark_gray>[</dark_gray><rank><dark_gray>]</dark_gray> <white>{player}</white>";
    private final Map<UUID, CachedLine2> line2Cache = new ConcurrentHashMap<>();

    private record CachedLine2(String rawText, Component component) {}

    private void tickAllVirtual(long tickCounter) {
        // AnimationManager runs at full 20 FPS (tick-rate: 1); sync nametag text at 10 FPS & proximity every 10 ticks
        boolean checkVisibility = (tickCounter % 10L == 0L);
        boolean pushTextUpdate = (tickCounter % 2L == 0L);
        if (!checkVisibility && !pushTextUpdate) {
            return;
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.isDead() || shouldHide(player)) {
                if (virtualTags.containsKey(player.getUniqueId())) {
                    removeNametag(player);
                }
                continue;
            }

            VirtualNametag vtag = virtualTags.get(player.getUniqueId());
            if (vtag == null) {
                vtag = new VirtualNametag(VIRTUAL_ENTITY_IDS.incrementAndGet(), UUID.randomUUID());
                virtualTags.put(player.getUniqueId(), vtag);
                syncVirtualViewers(player, vtag, null, false);
                continue;
            }

            if (checkVisibility) {
                syncVirtualViewers(player, vtag, null, false);
            }

            if (pushTextUpdate && !vtag.viewers.isEmpty()) {
                Component text = buildNametagComponent(player);
                String json = mountBridge.serializeComponentJson(text);
                if (!json.equals(vtag.lastJson)) {
                    vtag.lastJson = json;
                    for (UUID viewerId : vtag.viewers) {
                        Player viewer = Bukkit.getPlayer(viewerId);
                        if (viewer != null && viewer.isOnline()) {
                            mountBridge.sendVirtualTextUpdate(viewer, vtag.entityId, json);
                        }
                    }
                }
            }
        }
    }

    private void syncVirtualViewers(Player target, VirtualNametag vtag, Component text, boolean forceTextToExisting) {
        Location tLoc = target.getLocation();
        World tWorld = tLoc.getWorld();
        if (tWorld == null) {
            return;
        }
        float yOffset = (float) plugin.getConfig().getDouble("nametag.y-offset", 0.40);
        int[] passengerIds = null;

        // 1. Prune viewers who left range, changed world, logged off, or can no longer see target
        Iterator<UUID> it = vtag.viewers.iterator();
        while (it.hasNext()) {
            UUID viewerId = it.next();
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer == null || !viewer.isOnline() || viewer.equals(target)) {
                it.remove();
                continue;
            }
            if (!viewer.getWorld().equals(tWorld) || !viewer.canSee(target)
                    || viewer.getLocation().distanceSquared(tLoc) > DESPAWN_RANGE_SQ) {
                mountBridge.sendDestroyPacket(viewer, vtag.entityId);
                it.remove();
            }
        }

        // 2. Spawn + mount for eligible viewers entering range (NEVER for target themselves!)
        for (Player viewer : tWorld.getPlayers()) {
            if (viewer.equals(target) || !viewer.isOnline() || !viewer.canSee(target)) {
                continue;
            }
            if (vtag.viewers.contains(viewer.getUniqueId())) {
                if (forceTextToExisting && vtag.lastJson != null) {
                    mountBridge.sendVirtualTextUpdate(viewer, vtag.entityId, vtag.lastJson);
                }
                continue;
            }
            if (viewer.getLocation().distanceSquared(tLoc) <= SPAWN_RANGE_SQ) {
                if (text == null) {
                    text = buildNametagComponent(target);
                    vtag.lastJson = mountBridge.serializeComponentJson(text);
                }
                if (passengerIds == null) {
                    passengerIds = buildPassengerIds(target, vtag.entityId);
                }
                if (mountBridge.spawnAndMountVirtualDisplay(
                        viewer, vtag.entityId, vtag.uuid, tLoc,
                        target.getEntityId(), passengerIds, yOffset, text)) {
                    vtag.viewers.add(viewer.getUniqueId());
                }
            }
        }
    }

    private void destroyVirtualForAllViewers(Player owner, VirtualNametag vtag) {
        if (vtag == null || vtag.viewers.isEmpty()) {
            return;
        }
        int[] realOnly = owner != null ? buildPassengerIds(owner, -1) : null;
        for (UUID viewerId : new ArrayList<>(vtag.viewers)) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && viewer.isOnline()) {
                if (owner != null && realOnly != null && viewer.getWorld().equals(owner.getWorld())) {
                    mountBridge.sendMountPacket(viewer, owner.getEntityId(), realOnly);
                }
                mountBridge.sendDestroyPacket(viewer, vtag.entityId);
            }
        }
        vtag.viewers.clear();
    }

    private void destroyAllTagsForViewer(Player viewer) {
        UUID viewerId = viewer.getUniqueId();
        for (VirtualNametag vtag : virtualTags.values()) {
            if (vtag.viewers.remove(viewerId)) {
                mountBridge.sendDestroyPacket(viewer, vtag.entityId);
            }
        }
    }

    // ---- Fallback (only when ProtocolLib is not installed) ----

    private Location computeFallbackLocation(Player player) {
        double yOffset = plugin.getConfig().getDouble("nametag.y-offset", 0.40);
        Location base = player.getLocation();
        return new Location(base.getWorld(), base.getX(), base.getY() + player.getHeight() + yOffset, base.getZ(), 0f, 0f);
    }

    private void createOrRefreshFallback(Player player) {
        Location spawnLoc = computeFallbackLocation(player);
        TextDisplay existing = fallbackDisplays.get(player.getUniqueId());
        if (existing != null && existing.isValid() && !existing.isDead()
                && existing.getWorld().equals(spawnLoc.getWorld())) {
            syncFallbackPosition(existing, spawnLoc);
            existing.text(buildNametagComponent(player));
            return;
        }
        removeNametag(player);
        TextDisplay display = spawnLoc.getWorld().spawn(spawnLoc, TextDisplay.class, td -> {
            td.setPersistent(false);
            td.setBillboard(Display.Billboard.CENTER);
            td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            td.setShadowed(true);
            td.setSeeThrough(false);
            td.setDefaultBackground(false);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.setViewRange(0.75f);
            td.getPersistentDataContainer().set(nametagKey, PersistentDataType.BYTE, (byte) 1);
            td.text(buildNametagComponent(player));
        });
        player.hideEntity(plugin, display);
        fallbackDisplays.put(player.getUniqueId(), display);
    }

    private void tickAllFallback() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.isDead() || shouldHide(player)) {
                if (fallbackDisplays.containsKey(player.getUniqueId())) {
                    removeNametag(player);
                }
                continue;
            }
            TextDisplay td = fallbackDisplays.get(player.getUniqueId());
            if (td == null || !td.isValid() || td.isDead() || !td.getWorld().equals(player.getWorld())) {
                createOrRefreshFallback(player);
            } else {
                syncFallbackPosition(td, computeFallbackLocation(player));
                td.text(buildNametagComponent(player));
            }
        }
    }

    private void syncFallbackPosition(TextDisplay display, Location target) {
        Location cur = display.getLocation();
        if (!cur.getWorld().equals(target.getWorld()) || cur.distanceSquared(target) > 0.0001) {
            display.teleport(target);
        }
    }

    private static int[] buildPassengerIds(Player player, int extraEntityId) {
        List<Entity> real = player.getPassengers();
        List<Integer> ids = new ArrayList<>(real.size() + 1);
        for (Entity e : real) {
            ids.add(e.getEntityId());
        }
        if (extraEntityId >= 0) {
            ids.add(extraEntityId);
        }
        int[] arr = new int[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            arr[i] = ids.get(i);
        }
        return arr;
    }

    private Component buildNametagComponent(Player player) {
        Rank rank = plugin.getRankManager().getPlayerRank(player.getUniqueId());
        Rank suffixRank = plugin.getRankManager().getPlayerSuffixRank(player.getUniqueId());
        Component rankComp = plugin.getAnimationManager().getAnimatedRank(rank);
        boolean customBadge = rank != null && rank.isCustomBadge();
        Component suffixComp = suffixRank != null
                ? TextUtil.formatSuffixBracket(
                        plugin.getAnimationManager().getAnimatedSuffixRank(suffixRank),
                        suffixRank.isCustomSuffixBadge())
                : Component.empty();

        String line1Tpl = plugin.getConfig().getString("nametag.line1", DEFAULT_LINE1);
        String line2Tpl = plugin.getConfig().getString("nametag.line2", "");

        Component c1;
        if (DEFAULT_LINE1.equals(line1Tpl)) {
            if (customBadge) {
                c1 = Component.empty()
                        .append(rankComp)
                        .append(Component.text(" " + player.getName(), NamedTextColor.WHITE));
            } else {
                c1 = Component.text("[", NamedTextColor.DARK_GRAY)
                        .append(rankComp)
                        .append(Component.text("] ", NamedTextColor.DARK_GRAY))
                        .append(Component.text(player.getName(), NamedTextColor.WHITE));
            }
            if (suffixRank != null) {
                c1 = c1.append(suffixComp);
            }
        } else {
            String effectiveL1 = customBadge ? TextUtil.stripRankBrackets(line1Tpl) : line1Tpl;
            String balance = effectiveL1.contains("{balance}") ? plugin.getEconomyHook().getFormattedBalance(player) : "";
            String l1 = plugin.getAnimationManager().injectPhase(effectiveL1)
                    .replace("{player}", player.getName())
                    .replace("{balance}", balance);
            c1 = TextUtil.mm(l1, TextUtil.rankTag(rankComp), TextUtil.suffixTag(suffixComp));
            if (!l1.contains("<suffix>") && suffixRank != null) {
                c1 = c1.append(suffixComp);
            }
        }

        if (line2Tpl == null || line2Tpl.isBlank()) {
            return c1;
        }

        String balance = line2Tpl.contains("{balance}") ? plugin.getEconomyHook().getFormattedBalance(player) : "";
        String l2 = plugin.getAnimationManager().injectPhase(line2Tpl)
                .replace("{player}", player.getName())
                .replace("{balance}", balance);
        Component c2;
        if (!l2.contains("<rank>") && !l2.contains("<suffix>")) {
            CachedLine2 prev = line2Cache.get(player.getUniqueId());
            if (prev != null && prev.rawText.equals(l2)) {
                c2 = prev.component;
            } else {
                c2 = TextUtil.mm(l2);
                line2Cache.put(player.getUniqueId(), new CachedLine2(l2, c2));
            }
        } else {
            c2 = TextUtil.mm(l2, TextUtil.rankTag(rankComp), TextUtil.suffixTag(suffixComp));
        }
        return c1.append(Component.newline()).append(c2);
    }

    private boolean shouldHide(Player player) {
        if (plugin.getConfig().getBoolean("nametag.hide-on-sneak", true) && player.isSneaking()) {
            return true;
        }
        if (plugin.getConfig().getBoolean("nametag.hide-on-invisibility", true)
                && player.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
            return true;
        }
        if (plugin.getConfig().getBoolean("nametag.hide-on-spectator", true)
                && player.getGameMode() == GameMode.SPECTATOR) {
            return true;
        }
        if (plugin.getConfig().getBoolean("nametag.hide-on-vanish", true) && isVanished(player)) {
            return true;
        }
        return false;
    }

    private boolean isVanished(Player player) {
        for (MetadataValue meta : player.getMetadata("vanished")) {
            if (meta.asBoolean()) {
                return true;
            }
        }
        return false;
    }

    private static final class VirtualNametag {
        final int entityId;
        final UUID uuid;
        final Set<UUID> viewers = ConcurrentHashMap.newKeySet();
        volatile String lastJson;

        VirtualNametag(int entityId, UUID uuid) {
            this.entityId = entityId;
            this.uuid = uuid;
        }
    }
}
