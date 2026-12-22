package dev.devce.rocketnautics.content.blocks.forcefield;

import dev.devce.rocketnautics.registry.RocketBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * World-level persistent cleanup queue for orphaned Forcefield blocks that were in unloaded chunks
 * when their owning ForcefieldProjector was broken, rotated, or deactivated.
 */
public class ForcefieldCleanupSavedData extends SavedData {

    private static final String DATA_NAME = "rocketnautics_forcefield_cleanup";
    private final Set<BlockPos> pendingPositions = new LinkedHashSet<>();

    public static ForcefieldCleanupSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new Factory<>(ForcefieldCleanupSavedData::new, ForcefieldCleanupSavedData::load, null),
                DATA_NAME
        );
    }

    public static void queueCleanup(ServerLevel level, BlockPos pos) {
        ForcefieldCleanupSavedData data = get(level);
        if (data.pendingPositions.add(pos.immutable())) {
            data.setDirty();
        }
    }

    public static void unqueueCleanup(ServerLevel level, BlockPos pos) {
        ForcefieldCleanupSavedData data = get(level);
        if (data.pendingPositions.remove(pos)) {
            data.setDirty();
        }
    }

    public static void flushLoaded(ServerLevel level) {
        ForcefieldCleanupSavedData data = get(level);
        if (data.pendingPositions.isEmpty()) return;
        boolean modified = false;
        Iterator<BlockPos> it = data.pendingPositions.iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            if (!level.isLoaded(pos)) continue;
            if (level.getBlockState(pos).is(RocketBlocks.FORCEFIELD.get())
                    && !ForcefieldBlock.isSustained(level, pos)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            it.remove();
            modified = true;
        }
        if (modified) {
            data.setDirty();
        }
    }

    public static ForcefieldCleanupSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        ForcefieldCleanupSavedData data = new ForcefieldCleanupSavedData();
        if (tag.contains("Pending")) {
            for (long packed : tag.getLongArray("Pending")) {
                data.pendingPositions.add(BlockPos.of(packed));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (!pendingPositions.isEmpty()) {
            long[] packed = new long[pendingPositions.size()];
            int i = 0;
            for (BlockPos pos : pendingPositions) {
                packed[i++] = pos.asLong();
            }
            tag.putLongArray("Pending", packed);
        }
        return tag;
    }
}
