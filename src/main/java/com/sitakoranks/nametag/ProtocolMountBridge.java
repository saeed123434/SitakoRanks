package com.sitakoranks.nametag;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.joml.Vector3f;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Zero-compile-dependency reflection bridge to ProtocolLib (5.x) for 100% pure virtual
 * packet-based {@code TextDisplay} nametags on Paper 1.20.1+.
 * <p>
 * Because the {@code TextDisplay} exists ONLY as client-side packets sent to OTHER viewers
 * (never spawned as a server entity, never sent to the player themselves, and never teleported
 * after mounting), nametags stay 100% locked above players' heads at full client FPS with:
 * <ul>
 *     <li>Zero server-side entity overhead or orphan leaks</li>
 *     <li>Zero teleport/re-anchor jitter or flashing into player view</li>
 *     <li>Zero interference with {@code /spawn}, {@code /rtp}, {@code /tpa}, or {@code /home}</li>
 * </ul>
 */
public final class ProtocolMountBridge {

    private static final GsonComponentSerializer GSON = GsonComponentSerializer.gson();

    private final Logger logger;
    private boolean available = false;
    private boolean virtualMode = false;
    private int indexShift = 0; // 0 for 1.20.1, +1 for 1.20.2+

    private Object protocolManager;
    private Object spawnEntityPacketType;
    private Object entityMetadataPacketType;
    private Object entityDestroyPacketType;
    private Object mountPacketType;

    private Method createPacketMethod;
    private Method getIntegersMethod;
    private Method getUUIDsMethod;
    private Method getDoublesMethod;
    private Method getEntityTypeModifierMethod;
    private Method getIntArraysMethod;
    private Method getIntListsMethod;
    private Method getDataValueCollectionModifierMethod;
    private Method writeModifierMethod;
    private Method sendServerPacketMethod;

    // Metadata helpers
    private Constructor<?> wrappedDataValueCtor;
    private Method wrappedChatFromJsonMethod;
    private Method wrappedChatGetHandleMethod;
    private Object byteSerializer;
    private Object intSerializer;
    private Object floatSerializer;
    private Object vector3fSerializer;
    private Object chatComponentSerializer;

    public ProtocolMountBridge(Logger logger) {
        this.logger = logger;
    }

    public boolean init() {
        available = false;
        virtualMode = false;
        if (Bukkit.getPluginManager().getPlugin("ProtocolLib") == null) {
            return false;
        }
        try {
            Class<?> protocolLibraryClass = Class.forName("com.comphenix.protocol.ProtocolLibrary");
            Class<?> packetTypeClass = Class.forName("com.comphenix.protocol.PacketType");
            Class<?> serverPacketTypeClass = Class.forName("com.comphenix.protocol.PacketType$Play$Server");
            Class<?> packetContainerClass = Class.forName("com.comphenix.protocol.events.PacketContainer");
            Class<?> structureModifierClass = Class.forName("com.comphenix.protocol.reflect.StructureModifier");

            protocolManager = protocolLibraryClass.getMethod("getProtocolManager").invoke(null);
            if (protocolManager == null) {
                return false;
            }
            mountPacketType = serverPacketTypeClass.getField("MOUNT").get(null);
            createPacketMethod = protocolManager.getClass().getMethod("createPacket", packetTypeClass);
            getIntegersMethod = packetContainerClass.getMethod("getIntegers");
            getIntArraysMethod = packetContainerClass.getMethod("getIntegerArrays");
            writeModifierMethod = structureModifierClass.getMethod("write", int.class, Object.class);
            sendServerPacketMethod = protocolManager.getClass().getMethod("sendServerPacket", Player.class, packetContainerClass);
            available = true;

            // Detect 1.20.1 (shift=0) vs 1.20.2+ (shift=1) Display metadata indices
            indexShift = detectDisplayIndexShift();

            // Initialize full pure-virtual packet TextDisplay pipeline
            try {
                spawnEntityPacketType = serverPacketTypeClass.getField("SPAWN_ENTITY").get(null);
                entityMetadataPacketType = serverPacketTypeClass.getField("ENTITY_METADATA").get(null);
                entityDestroyPacketType = serverPacketTypeClass.getField("ENTITY_DESTROY").get(null);

                getUUIDsMethod = packetContainerClass.getMethod("getUUIDs");
                getDoublesMethod = packetContainerClass.getMethod("getDoubles");
                getEntityTypeModifierMethod = packetContainerClass.getMethod("getEntityTypeModifier");
                getIntListsMethod = packetContainerClass.getMethod("getIntLists");
                getDataValueCollectionModifierMethod = packetContainerClass.getMethod("getDataValueCollectionModifier");

                Class<?> wrappedDataValueClass = Class.forName("com.comphenix.protocol.wrappers.WrappedDataValue");
                Class<?> serializerClass = Class.forName("com.comphenix.protocol.wrappers.WrappedDataWatcher$Serializer");
                Class<?> registryClass = Class.forName("com.comphenix.protocol.wrappers.WrappedDataWatcher$Registry");
                Class<?> wrappedChatClass = Class.forName("com.comphenix.protocol.wrappers.WrappedChatComponent");

                wrappedDataValueCtor = wrappedDataValueClass.getConstructor(int.class, serializerClass, Object.class);
                wrappedChatFromJsonMethod = wrappedChatClass.getMethod("fromJson", String.class);
                wrappedChatGetHandleMethod = wrappedChatClass.getMethod("getHandle");

                Method regGet = registryClass.getMethod("get", Class.class);
                byteSerializer = regGet.invoke(null, Byte.class);
                intSerializer = regGet.invoke(null, Integer.class);
                floatSerializer = regGet.invoke(null, Float.class);
                try {
                    vector3fSerializer = regGet.invoke(null, Vector3f.class);
                } catch (Throwable ignored) {
                    vector3fSerializer = null;
                }
                Method regGetChat = registryClass.getMethod("getChatComponentSerializer", boolean.class);
                chatComponentSerializer = regGetChat.invoke(null, false);

                if (byteSerializer != null && intSerializer != null && floatSerializer != null
                        && chatComponentSerializer != null) {
                    virtualMode = true;
                    if (logger != null) {
                        logger.info("ProtocolLib detected — using pure virtual packet TextDisplay nametags (zero server entity, zero teleport jitter, shift=" + indexShift + ").");
                    }
                }
            } catch (Throwable vt) {
                virtualMode = false;
                if (logger != null) {
                    logger.log(Level.WARNING, "ProtocolLib virtual TextDisplay mode unavailable, falling back", vt);
                }
            }
            return true;
        } catch (Throwable t) {
            available = false;
            virtualMode = false;
            if (logger != null) {
                logger.log(Level.WARNING, "ProtocolLib bridge unavailable, falling back to Bukkit nametags", t);
            }
            return false;
        }
    }

    private static int detectDisplayIndexShift() {
        try {
            String ver = Bukkit.getMinecraftVersion(); // e.g., "1.20.1"
            if (ver != null) {
                String[] parts = ver.split("\\.");
                int minor = parts.length > 1 ? Integer.parseInt(parts[1].replaceAll("[^0-9]", "")) : 20;
                int patch = parts.length > 2 ? Integer.parseInt(parts[2].replaceAll("[^0-9]", "")) : 1;
                if (minor > 20 || (minor == 20 && patch >= 2)) {
                    return 1;
                }
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    public boolean isAvailable() {
        return available;
    }

    public boolean isVirtualModeAvailable() {
        return virtualMode;
    }

    /**
     * Atomically spawns a client-side TextDisplay, sets its initial metadata (offset, billboard,
     * transparent background, shadow, text), and mounts it onto {@code vehicleEntityId}
     * in one tick with zero unmounted flash.
     */
    public boolean spawnAndMountVirtualDisplay(Player viewer, int virtualEntityId, UUID virtualUuid,
                                               Location spawnLoc, int vehicleEntityId, int[] passengerIds,
                                               float yOffset, Component text) {
        if (!virtualMode || viewer == null || !viewer.isOnline() || spawnLoc == null) {
            return false;
        }
        try {
            // 1. SPAWN_ENTITY
            Object spawnPacket = createPacketMethod.invoke(protocolManager, spawnEntityPacketType);
            writeModifierMethod.invoke(getIntegersMethod.invoke(spawnPacket), 0, virtualEntityId);
            writeModifierMethod.invoke(getUUIDsMethod.invoke(spawnPacket), 0, virtualUuid);
            writeModifierMethod.invoke(getEntityTypeModifierMethod.invoke(spawnPacket), 0, EntityType.TEXT_DISPLAY);
            Object doubles = getDoublesMethod.invoke(spawnPacket);
            writeModifierMethod.invoke(doubles, 0, spawnLoc.getX());
            writeModifierMethod.invoke(doubles, 1, spawnLoc.getY() + 2.0);
            writeModifierMethod.invoke(doubles, 2, spawnLoc.getZ());
            sendServerPacketMethod.invoke(protocolManager, viewer, spawnPacket);

            // 2. ENTITY_METADATA (initial setup)
            List<Object> values = new ArrayList<>(6);
            if (vector3fSerializer != null) {
                values.add(wrappedDataValueCtor.newInstance(10 + indexShift, vector3fSerializer, new Vector3f(0f, yOffset, 0f)));
            }
            // Billboard: 3 = CENTER
            values.add(wrappedDataValueCtor.newInstance(14 + indexShift, byteSerializer, (byte) 3));
            // View range: 0.75f
            values.add(wrappedDataValueCtor.newInstance(16 + indexShift, floatSerializer, 0.75f));
            // Text component
            Object nmsText = toNmsChatHandle(text);
            if (nmsText != null) {
                values.add(wrappedDataValueCtor.newInstance(22 + indexShift, chatComponentSerializer, nmsText));
            }
            // Background color: 0 = fully transparent ARGB
            values.add(wrappedDataValueCtor.newInstance(24 + indexShift, intSerializer, 0));
            // Text flags: 0x01 = shadow=true, seeThrough=false, defaultBg=false, alignment=CENTER(0)
            values.add(wrappedDataValueCtor.newInstance(26 + indexShift, byteSerializer, (byte) 0x01));

            Object metaPacket = createPacketMethod.invoke(protocolManager, entityMetadataPacketType);
            writeModifierMethod.invoke(getIntegersMethod.invoke(metaPacket), 0, virtualEntityId);
            writeModifierMethod.invoke(getDataValueCollectionModifierMethod.invoke(metaPacket), 0, values);
            sendServerPacketMethod.invoke(protocolManager, viewer, metaPacket);

            // 3. MOUNT onto target player immediately
            sendMountPacket(viewer, vehicleEntityId, passengerIds);
            return true;
        } catch (Throwable t) {
            if (logger != null) {
                logger.log(Level.FINE, "Failed spawning virtual TextDisplay for " + viewer.getName(), t);
            }
            return false;
        }
    }

    /**
     * Updates ONLY the text component metadata of an already-mounted virtual TextDisplay.
     * Sends zero position/teleport packets.
     */
    public void sendVirtualTextUpdate(Player viewer, int virtualEntityId, String serializedJson) {
        if (!virtualMode || viewer == null || !viewer.isOnline() || serializedJson == null) {
            return;
        }
        try {
            Object wrappedChat = wrappedChatFromJsonMethod.invoke(null, serializedJson);
            Object nmsText = wrappedChatGetHandleMethod.invoke(wrappedChat);
            if (nmsText == null) {
                return;
            }
            List<Object> values = Collections.singletonList(
                    wrappedDataValueCtor.newInstance(22 + indexShift, chatComponentSerializer, nmsText)
            );
            Object metaPacket = createPacketMethod.invoke(protocolManager, entityMetadataPacketType);
            writeModifierMethod.invoke(getIntegersMethod.invoke(metaPacket), 0, virtualEntityId);
            writeModifierMethod.invoke(getDataValueCollectionModifierMethod.invoke(metaPacket), 0, values);
            sendServerPacketMethod.invoke(protocolManager, viewer, metaPacket);
        } catch (Throwable t) {
            if (logger != null) {
                logger.log(Level.FINE, "Failed updating virtual TextDisplay text for " + viewer.getName(), t);
            }
        }
    }

    public void sendDestroyPacket(Player viewer, int virtualEntityId) {
        if (!virtualMode || viewer == null || !viewer.isOnline()) {
            return;
        }
        try {
            Object destroyPacket = createPacketMethod.invoke(protocolManager, entityDestroyPacketType);
            writeModifierMethod.invoke(getIntListsMethod.invoke(destroyPacket), 0, Collections.singletonList(virtualEntityId));
            sendServerPacketMethod.invoke(protocolManager, viewer, destroyPacket);
        } catch (Throwable t) {
            if (logger != null) {
                logger.log(Level.FINE, "Failed sending ENTITY_DESTROY to " + viewer.getName(), t);
            }
        }
    }

    public void sendMountPacket(Player viewer, int vehicleEntityId, int[] passengerEntityIds) {
        if (!available || viewer == null || !viewer.isOnline()) {
            return;
        }
        try {
            Object packet = createPacketMethod.invoke(protocolManager, mountPacketType);
            Object ints = getIntegersMethod.invoke(packet);
            writeModifierMethod.invoke(ints, 0, vehicleEntityId);
            Object intArrays = getIntArraysMethod.invoke(packet);
            writeModifierMethod.invoke(intArrays, 0, passengerEntityIds);
            sendServerPacketMethod.invoke(protocolManager, viewer, packet);
        } catch (Throwable t) {
            if (logger != null) {
                logger.log(Level.FINE, "Failed sending MOUNT packet to " + viewer.getName(), t);
            }
        }
    }

    public String serializeComponentJson(Component component) {
        return GSON.serialize(component == null ? Component.empty() : component);
    }

    private Object toNmsChatHandle(Component component) throws Exception {
        String json = serializeComponentJson(component);
        Object wrappedChat = wrappedChatFromJsonMethod.invoke(null, json);
        return wrappedChatGetHandleMethod.invoke(wrappedChat);
    }
}
