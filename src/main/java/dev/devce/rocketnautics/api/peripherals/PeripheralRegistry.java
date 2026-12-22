package dev.devce.rocketnautics.api.peripherals;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.Level;

/**
 * Thread-safe global registry for position-independent block/entity peripherals.
 * Peripherals register on load and unregister on unload/destruction.
 */
public class PeripheralRegistry {
    private static final Map<Level, Map<UUID, IPeripheral>> REGISTRY = new ConcurrentHashMap<>();
    private static final Map<Level, Map<Integer, IPeripheral>> ID_INDEX = new ConcurrentHashMap<>();
    private static final Map<Level, Map<UUID, Integer>> UUID_TO_ID = new ConcurrentHashMap<>();

    /**
     * Registers a peripheral in the given level.
     *
     * @param level      The level containing the peripheral.
     * @param peripheral The peripheral instance.
     */
    public static void register(Level level, IPeripheral peripheral) {
        if (level == null || peripheral == null) return;
        UUID uuid = peripheral.getUniqueId();
        int pid = peripheral.getPeripheralId();
        final IPeripheral[] prevHolder = new IPeripheral[1];
        REGISTRY.compute(level, (lvl, map) -> {
            if (map == null) map = new ConcurrentHashMap<>();
            prevHolder[0] = map.put(uuid, peripheral);
            return map;
        });

        Integer prevId = UUID_TO_ID.computeIfAbsent(level, k -> new ConcurrentHashMap<>())
                .put(uuid, pid > 0 ? pid : 0);
        if (prevId != null && prevId > 0 && prevId != pid) {
            final IPeripheral prevInst = prevHolder[0];
            ID_INDEX.computeIfPresent(level, (lvl, map) -> {
                map.remove(prevId, peripheral);
                if (prevInst != null) map.remove(prevId, prevInst);
                return map.isEmpty() ? null : map;
            });
        }
        if (pid > 0) {
            ID_INDEX.compute(level, (lvl, map) -> {
                if (map == null) map = new ConcurrentHashMap<>();
                map.put(pid, peripheral);
                return map;
            });
        }
    }

    /**
     * Unregisters a peripheral from the given level.
     *
     * @param level      The level containing the peripheral.
     * @param peripheral The peripheral instance.
     */
    public static void unregister(Level level, IPeripheral peripheral) {
        if (level == null || peripheral == null) return;
        UUID uuid = peripheral.getUniqueId();
        final boolean[] removed = {false};
        REGISTRY.computeIfPresent(level, (lvl, map) -> {
            removed[0] = map.remove(uuid, peripheral);
            return map.isEmpty() ? null : map;
        });
        Integer trackedId = null;
        if (removed[0]) {
            Map<UUID, Integer> idTrack = UUID_TO_ID.get(level);
            if (idTrack != null) {
                trackedId = idTrack.remove(uuid);
                if (idTrack.isEmpty()) {
                    UUID_TO_ID.remove(level, idTrack);
                }
            }
        }
        int pid = peripheral.getPeripheralId();
        final Integer prevId = trackedId;
        ID_INDEX.computeIfPresent(level, (lvl, map) -> {
            if (pid > 0) map.remove(pid, peripheral);
            if (prevId != null && prevId > 0 && prevId != pid) map.remove(prevId, peripheral);
            return map.isEmpty() ? null : map;
        });
    }

    /**
     * Retrieves all active peripherals registered in the given level.
     *
     * @param level The level to query.
     * @return An unmodifiable collection of active peripherals.
     */
    public static Collection<IPeripheral> getPeripherals(Level level) {
        Map<UUID, IPeripheral> map = REGISTRY.get(level);
        return map != null ? Collections.unmodifiableCollection(map.values()) : Collections.emptyList();
    }

    /**
     * Finds a registered peripheral by its unique ID in the given level.
     *
     * @param level The level containing the peripheral.
     * @param id    The unique UUID of the peripheral.
     * @return The peripheral instance, or null if not registered.
     */
    public static IPeripheral getPeripheral(Level level, UUID id) {
        Map<UUID, IPeripheral> map = REGISTRY.get(level);
        return map != null ? map.get(id) : null;
    }

    /**
     * Finds a registered peripheral by its integer peripheral ID in the given level (O(1) via ID index).
     *
     * @param level The level containing the peripheral.
     * @param id    The integer ID of the peripheral.
     * @return The peripheral instance, or null if not registered.
     */
    public static IPeripheral getPeripheralById(Level level, int id) {
        if (level == null || id <= 0) return null;
        Map<Integer, IPeripheral> idMap = ID_INDEX.get(level);
        if (idMap != null) {
            IPeripheral indexed = idMap.get(id);
            if (indexed != null && indexed.getPeripheralId() == id) {
                return indexed;
            }
        }
        Map<UUID, IPeripheral> map = REGISTRY.get(level);
        if (map != null) {
            for (IPeripheral p : map.values()) {
                if (p.getPeripheralId() == id) {
                    ID_INDEX.computeIfAbsent(level, k -> new ConcurrentHashMap<>()).put(id, p);
                    return p;
                }
            }
        }
        return null;
    }

    public static void clearLevel(Level level) {
        if (level != null) {
            REGISTRY.remove(level);
            ID_INDEX.remove(level);
            UUID_TO_ID.remove(level);
        }
    }

    public static void clear() {
        REGISTRY.clear();
        ID_INDEX.clear();
        UUID_TO_ID.clear();
    }
}
