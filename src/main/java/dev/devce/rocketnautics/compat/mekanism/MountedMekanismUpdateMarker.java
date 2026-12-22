package dev.devce.rocketnautics.compat.mekanism;

import java.util.UUID;
import mekanism.common.tile.base.TileEntityUpdateable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.Nullable;

/**
 * Exact sender metadata attached to Mekanism tile update packets sent by mounted sub-level tiles.
 *
 * <p>Mekanism identifies update-packet targets by block position. Projected world positions are
 * ambiguous for rotated or moving sub-levels: adjacent mounted blocks can round to the same world
 * position, and the client pose used when receiving may differ from the server pose used when
 * sending. Delivering one transmitter's network update to a different transmitter type lets
 * Mekanism add that transmitter to the wrong network type, which later crashes when the network
 * casts its transmitters to the expected type. This marker carries the sub-level UUID, the raw
 * sub-level block position, and the block entity type so the client can resolve the exact tile.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
public final class MountedMekanismUpdateMarker {
    public static final String MARKER_KEY = "rocketnautics:mounted_update";
    private static final String SUB_LEVEL_KEY = "sub_level";
    private static final String LOCAL_POS_KEY = "local_pos";
    private static final String TYPE_KEY = "type";

    private MountedMekanismUpdateMarker() {
    }

    public static void mark(CompoundTag updateTag, UUID subLevelId, BlockPos localPos, BlockEntityType<?> type) {
        CompoundTag marker = new CompoundTag();
        marker.putUUID(SUB_LEVEL_KEY, subLevelId);
        marker.putLong(LOCAL_POS_KEY, localPos.asLong());
        ResourceLocation typeId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type);
        marker.putString(TYPE_KEY, typeId == null ? "" : typeId.toString());
        updateTag.put(MARKER_KEY, marker);
    }

    public static boolean isMarked(CompoundTag updateTag) {
        return updateTag.contains(MARKER_KEY);
    }

    @Nullable
    public static MountedTarget readAndStrip(CompoundTag updateTag) {
        Tag rawMarker = updateTag.get(MARKER_KEY);
        updateTag.remove(MARKER_KEY);
        if (!(rawMarker instanceof CompoundTag marker)
                || !marker.hasUUID(SUB_LEVEL_KEY)
                || !marker.contains(LOCAL_POS_KEY, Tag.TAG_LONG)
                || !marker.contains(TYPE_KEY, Tag.TAG_STRING)) {
            return null;
        }
        return new MountedTarget(
                marker.getUUID(SUB_LEVEL_KEY),
                BlockPos.of(marker.getLong(LOCAL_POS_KEY)),
                marker.getString(TYPE_KEY)
        );
    }

    public static boolean matches(TileEntityUpdateable tile, MountedTarget target) {
        if (tile.isRemoved() || !tile.getBlockPos().equals(target.localPos())) {
            return false;
        }
        ResourceLocation typeId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(tile.getType());
        return typeId != null && typeId.toString().equals(target.blockEntityType());
    }

    public record MountedTarget(UUID subLevelId, BlockPos localPos, String blockEntityType) {
    }
}
