package dev.devce.rocketnautics.content.blocks.chunkloader;

import dev.devce.rocketnautics.RocketConfig;
import dev.devce.rocketnautics.RocketNautics;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unified chunk-loading manager for orbital infrastructure machines
 * (Orbital Cargo Railgun, Orbital Laser Drill, Microwave Power Transmitter & Receiver).
 *
 * <p>Transparently supports both:
 * <ul>
 *   <li><b>Active Sable vessels ({@link ServerSubLevel}):</b> uses Sable's persistent
 *       {@link ServerSubLevelContainer#addForceLoadTicket} API so orbital stations and ships
 *       keep ticking across restarts and motion without leaking fixed world chunk tickets.</li>
 *   <li><b>Stationary world blocks:</b> uses NeoForge's {@link TicketController} to force-load
 *       the block's chunk (with configurable radius 0 = 1x1 or 1 = 3x3).</li>
 * </ul>
 */
public final class OrbitalChunkLoaderManager {

    public static final TicketController TICKET_CONTROLLER = new TicketController(
            RocketNautics.path("orbital_chunk_loader")
    );

    public static final SubLevelLoadingTicketType<BlockPos> SABLE_ORBITAL_TICKET =
            SubLevelLoadingTicketType.create(
                    RocketNautics.path("orbital_machine"),
                    BlockPos.CODEC
            );

    public enum LoaderStatus {
        DISABLED,
        ACTIVE_WORLD,
        ACTIVE_SABLE,
        WAIT_FE,
        CAP_REACHED
    }

    private record ActiveEntry(@Nullable UUID subLevelId, int radius, List<ChunkPos> forcedChunks) {}

    private static final Map<ResourceKey<Level>, Map<BlockPos, ActiveEntry>> ACTIVE = new ConcurrentHashMap<>();

    private OrbitalChunkLoaderManager() {}

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(OrbitalChunkLoaderManager::onRegisterTicketControllers);
    }

    private static void onRegisterTicketControllers(RegisterTicketControllersEvent event) {
        event.register(TICKET_CONTROLLER);
    }

    /**
     * Updates chunk loading for a machine at {@code pos}.
     * Fast-paths disabled machines with zero Sable lookups or allocations.
     */
    public static LoaderStatus updateStatus(ServerLevel level, BlockPos pos, boolean wantEnabled) {
        if (level == null || pos == null) return LoaderStatus.DISABLED;
        ResourceKey<Level> dim = level.dimension();
        Map<BlockPos, ActiveEntry> dimMap = ACTIVE.get(dim);
        if (!wantEnabled || !RocketConfig.SERVER.allowOrbitalChunkLoading.get()) {
            if (dimMap != null && dimMap.containsKey(pos)) {
                release(level, pos);
            }
            return LoaderStatus.DISABLED;
        }

        BlockPos immutablePos = pos.immutable();
        dimMap = ACTIVE.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        ActiveEntry existing = dimMap.get(immutablePos);

        // Enforce per-dimension cap for newly enabled loaders (and retroactively if cap lowered)
        int maxPerDim = RocketConfig.SERVER.maxChunkLoadersPerDimension.get();
        if (existing == null && dimMap.size() >= maxPerDim) {
            return LoaderStatus.CAP_REACHED;
        }
        if (existing != null && dimMap.size() > maxPerDim) {
            release(level, immutablePos);
            return LoaderStatus.CAP_REACHED;
        }

        SubLevel containing = Sable.HELPER.getContaining(level, immutablePos);
        if (containing instanceof ServerSubLevel ssl) {
            UUID sslId = ssl.getUniqueId();
            if (existing != null && sslId.equals(existing.subLevelId())) {
                return LoaderStatus.ACTIVE_SABLE;
            }
            if (existing != null) {
                release(level, immutablePos);
            }
            ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
            if (container != null) {
                container.addForceLoadTicket(ssl, SABLE_ORBITAL_TICKET, immutablePos);
                dimMap.put(immutablePos, new ActiveEntry(sslId, 0, List.of()));
                return LoaderStatus.ACTIVE_SABLE;
            }
            return LoaderStatus.DISABLED;
        }

        // Stationary world block: force-load 1x1 or 3x3 chunk via NeoForge TicketController
        int radius = Math.clamp(RocketConfig.SERVER.orbitalChunkLoaderRadius.get(), 0, 1);
        if (existing != null && existing.subLevelId() == null && existing.radius() == radius) {
            return LoaderStatus.ACTIVE_WORLD;
        }

        ChunkPos center = new ChunkPos(immutablePos);
        List<ChunkPos> desired = new ArrayList<>((2 * radius + 1) * (2 * radius + 1));
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                desired.add(new ChunkPos(center.x + dx, center.z + dz));
            }
        }

        if (existing != null) {
            release(level, immutablePos);
        } else if (radius == 0) {
            // Release any stale outer 3x3 persisted tickets left over from before a restart if radius shrank 1 -> 0
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    TICKET_CONTROLLER.forceChunk(level, immutablePos, center.x + dx, center.z + dz, false, true);
                }
            }
        }

        for (ChunkPos cp : desired) {
            TICKET_CONTROLLER.forceChunk(level, immutablePos, cp.x, cp.z, true, true);
        }
        dimMap.put(immutablePos, new ActiveEntry(null, radius, List.copyOf(desired)));
        return LoaderStatus.ACTIVE_WORLD;
    }

    public static boolean update(ServerLevel level, BlockPos pos, boolean wantEnabled) {
        LoaderStatus st = updateStatus(level, pos, wantEnabled);
        return st == LoaderStatus.ACTIVE_WORLD || st == LoaderStatus.ACTIVE_SABLE;
    }

    /**
     * Releases any Sable SubLevel or world chunk ticket owned by {@code pos}.
     */
    public static void release(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        BlockPos immutablePos = pos.immutable();
        Map<BlockPos, ActiveEntry> dimMap = ACTIVE.get(level.dimension());
        ActiveEntry entry = dimMap != null ? dimMap.remove(immutablePos) : null;

        // Release Sable ticket if applicable (even if entry was lost across a reload)
        ServerSubLevelContainer container = ServerSubLevelContainer.getContainer(level);
        if (container != null) {
            SubLevel containing = Sable.HELPER.getContaining(level, immutablePos);
            if (containing instanceof ServerSubLevel ssl) {
                container.removeForceLoadTicket(ssl, SABLE_ORBITAL_TICKET, immutablePos);
            } else if (entry != null && entry.subLevelId() != null) {
                for (ServerSubLevel ssl : container.getAllSubLevels()) {
                    if (entry.subLevelId().equals(ssl.getUniqueId())) {
                        container.removeForceLoadTicket(ssl, SABLE_ORBITAL_TICKET, immutablePos);
                        break;
                    }
                }
            }
        }

        // Release world chunk tickets
        if (entry != null && !entry.forcedChunks().isEmpty()) {
            for (ChunkPos cp : entry.forcedChunks()) {
                TICKET_CONTROLLER.forceChunk(level, immutablePos, cp.x, cp.z, false, true);
            }
        } else if (entry == null) {
            // Defensive cleanup in case of stale persistent NeoForge ticket after a crash/restart
            ChunkPos center = new ChunkPos(immutablePos);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    TICKET_CONTROLLER.forceChunk(level, immutablePos, center.x + dx, center.z + dz, false, true);
                }
            }
        }
    }

    public static boolean isSableSubLevel(Level level, BlockPos pos) {
        return level != null && pos != null && Sable.HELPER.getContaining(level, pos) != null;
    }

    public static void clearDimension(ResourceKey<Level> dimension) {
        if (dimension != null) {
            ACTIVE.remove(dimension);
        }
    }

    public static void clear() {
        ACTIVE.clear();
    }
}
