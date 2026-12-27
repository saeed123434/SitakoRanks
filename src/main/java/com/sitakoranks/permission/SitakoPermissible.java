package com.sitakoranks.permission;

import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissibleBase;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Custom {@link PermissibleBase} injected into CraftPlayer (the standard mechanism used by LuckPerms on Paper 1.20.1).
 * Evaluates dynamic wildcards ({@code shopguiplus.shops.*}, {@code betterrtp.world.*}, {@code *}) and
 * parent/child negations accurately at runtime without Bukkit's {@code PermissionAttachment} clobbering child nodes.
 */
public class SitakoPermissible extends PermissibleBase {

    private static volatile Field cachedPermField;
    private static volatile boolean permFieldSearched = false;

    private final Player player;
    private final PermissibleBase previous;
    private volatile PermissionResolver.ResolvedPermissionTable table;

    public SitakoPermissible(
            Player player,
            PermissibleBase previous,
            PermissionResolver.ResolvedPermissionTable initialTable
    ) {
        super(player);
        this.player = player;
        this.previous = previous;
        this.table = initialTable;
    }

    public void setTable(PermissionResolver.ResolvedPermissionTable table) {
        this.table = table;
    }

    public PermissionResolver.ResolvedPermissionTable getTable() {
        return table;
    }

    public PermissibleBase getPrevious() {
        return previous;
    }

    @Override
    public boolean isPermissionSet(String name) {
        if (name == null) {
            return false;
        }
        PermissionResolver.ResolvedPermissionTable current = this.table;
        if (current != null && current.evaluate(name) != null) {
            return true;
        }
        return super.isPermissionSet(name);
    }

    @Override
    public boolean isPermissionSet(Permission perm) {
        if (perm == null) {
            return false;
        }
        return isPermissionSet(perm.getName());
    }

    @Override
    public boolean hasPermission(String inName) {
        if (inName == null) {
            throw new IllegalArgumentException("Permission name cannot be null");
        }
        // Respect explicit runtime PermissionAttachments added by other plugins (e.g., SitakoBuildCreative
        // granting temporary WorldEdit & commandwhitelist.bypass ONLY while in Build Creative!)
        if (super.isPermissionSet(inName)) {
            return super.hasPermission(inName);
        }
        PermissionResolver.ResolvedPermissionTable current = this.table;
        if (current != null) {
            Boolean result = current.evaluate(inName);
            if (result != null) {
                return result;
            }
        }
        return super.hasPermission(inName);
    }

    @Override
    public boolean hasPermission(Permission perm) {
        if (perm == null) {
            throw new IllegalArgumentException("Permission cannot be null");
        }
        if (super.isPermissionSet(perm)) {
            return super.hasPermission(perm);
        }
        PermissionResolver.ResolvedPermissionTable current = this.table;
        if (current != null) {
            Boolean result = current.evaluate(perm.getName());
            if (result != null) {
                return result;
            }
        }
        return super.hasPermission(perm);
    }

    @Override
    public Set<PermissionAttachmentInfo> getEffectivePermissions() {
        Map<String, PermissionAttachmentInfo> merged = new LinkedHashMap<>();
        PermissionResolver.ResolvedPermissionTable current = this.table;
        if (current != null) {
            for (Map.Entry<String, Boolean> entry : current.flattenEffectiveNodes().entrySet()) {
                String node = entry.getKey();
                boolean val = Boolean.TRUE.equals(entry.getValue());
                merged.put(node, new PermissionAttachmentInfo(player, node, null, val));
            }
        }
        for (PermissionAttachmentInfo info : super.getEffectivePermissions()) {
            merged.put(info.getPermission().toLowerCase(Locale.ROOT), info);
        }
        return new LinkedHashSet<>(merged.values());
    }

    // -------------------------------------------------------------------------
    // CraftHumanEntity.perm Reflection Injector / Uninjector
    // -------------------------------------------------------------------------

    public static SitakoPermissible injectOrUpdate(
            Player player,
            PermissionResolver.ResolvedPermissionTable table,
            Logger logger
    ) {
        Field permField = resolvePermField(player.getClass(), logger);
        if (permField == null) {
            return null;
        }
        try {
            Object existing = permField.get(player);
            if (existing instanceof SitakoPermissible sp) {
                sp.setTable(table);
                return sp;
            }
            PermissibleBase prev = existing instanceof PermissibleBase pb ? pb : null;
            SitakoPermissible injected = new SitakoPermissible(player, prev, table);
            permField.set(player, injected);
            return injected;
        } catch (Throwable t) {
            if (logger != null) {
                logger.log(Level.WARNING, "Failed to inject SitakoPermissible for " + player.getName()
                        + " (falling back to Bukkit PermissionAttachment)", t);
            }
            return null;
        }
    }

    public static void uninject(Player player, Logger logger) {
        Field permField = resolvePermField(player.getClass(), logger);
        if (permField == null) {
            return;
        }
        try {
            Object existing = permField.get(player);
            if (existing instanceof SitakoPermissible sp) {
                PermissibleBase restore = sp.getPrevious() != null ? sp.getPrevious() : new PermissibleBase(player);
                permField.set(player, restore);
            }
        } catch (Throwable t) {
            if (logger != null) {
                logger.log(Level.FINE, "Failed to uninject SitakoPermissible for " + player.getName(), t);
            }
        }
    }

    private static Field resolvePermField(Class<?> playerClass, Logger logger) {
        if (permFieldSearched) {
            return cachedPermField;
        }
        synchronized (SitakoPermissible.class) {
            if (permFieldSearched) {
                return cachedPermField;
            }
            Class<?> curr = playerClass;
            while (curr != null && curr != Object.class) {
                try {
                    Field f = curr.getDeclaredField("perm");
                    if (PermissibleBase.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        cachedPermField = f;
                        break;
                    }
                } catch (NoSuchFieldException ignored) {
                } catch (Throwable t) {
                    if (logger != null) {
                        logger.log(Level.WARNING, "Could not access CraftHumanEntity.perm field", t);
                    }
                    break;
                }
                curr = curr.getSuperclass();
            }
            permFieldSearched = true;
            return cachedPermField;
        }
    }
}
