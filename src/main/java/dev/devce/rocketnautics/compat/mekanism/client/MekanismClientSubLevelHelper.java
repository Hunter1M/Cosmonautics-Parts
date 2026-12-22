package dev.devce.rocketnautics.compat.mekanism.client;

import dev.devce.rocketnautics.compat.mekanism.MountedMekanismUpdateMarker;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import java.util.ArrayDeque;
import mekanism.common.tile.TileEntityFluidTank;
import mekanism.common.tile.base.TileEntityUpdateable;
import mekanism.common.util.MekanismUtils;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Client-side coordinate helpers for rendering and updating Mekanism block entities mounted on Sable
 * sub-levels.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
public final class MekanismClientSubLevelHelper {
    private static final ThreadLocal<ArrayDeque<Boolean>> MOUNTED_RENDER_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    private MekanismClientSubLevelHelper() {
    }

    @Nullable
    public static ClientSubLevel resolve(BlockPos localPos) {
        ClientSubLevel subLevel = Sable.HELPER.getContainingClient(localPos);
        return subLevel == null || subLevel.isRemoved() ? null : subLevel;
    }

    @Nullable
    public static ClientSubLevel resolve(BlockEntity tile) {
        ClientSubLevel subLevel = Sable.HELPER.getContainingClient(tile);
        return subLevel == null || subLevel.isRemoved() ? null : subLevel;
    }

    public static void pushMountedRender(BlockEntity tile) {
        ArrayDeque<Boolean> stack = MOUNTED_RENDER_STACK.get();
        if (stack.size() > 32) {
            stack.clear();
        }
        stack.push(isMounted(tile));
    }

    public static void popMountedRender() {
        ArrayDeque<Boolean> stack = MOUNTED_RENDER_STACK.get();
        if (!stack.isEmpty()) {
            stack.pop();
        }
        if (stack.isEmpty()) {
            MOUNTED_RENDER_STACK.remove();
        }
    }

    public static boolean isMountedRenderActive() {
        for (boolean mounted : MOUNTED_RENDER_STACK.get()) {
            if (mounted) {
                return true;
            }
        }
        return false;
    }

    public static boolean isMounted(BlockPos localPos) {
        return isMountedRenderActive() || resolve(localPos) != null;
    }

    public static boolean isMounted(BlockEntity tile) {
        return resolve(tile) != null || resolve(tile.getBlockPos()) != null;
    }

    public static RenderType mountedTranslucentBlockSheet() {
        return Sheets.translucentCullBlockSheet();
    }

    public static RenderType mountedFluidTankBlockSheet() {
        return Sheets.translucentCullBlockSheet();
    }

    @Nullable
    public static Vec3 mountedRenderCullOrigin(BlockPos localPos) {
        ClientSubLevel subLevel = resolve(localPos);
        if (subLevel == null) {
            return Vec3.atLowerCornerOf(localPos);
        }

        return subLevel.renderPose().transformPosition(Vec3.atLowerCornerOf(localPos));
    }

    public static Vec3 projectCenter(BlockPos localPos) {
        ClientSubLevel subLevel = resolve(localPos);
        if (subLevel == null) {
            return Vec3.atCenterOf(localPos);
        }
        return subLevel.renderPose().transformPosition(Vec3.atCenterOf(localPos));
    }

    public static float mountedFluidScale(TileEntityFluidTank tile) {
        if (!isMounted(tile)) {
            return tile.prevScale;
        }
        return MekanismUtils.getScale(tile.prevScale, tile.fluidTank);
    }

    @Nullable
    public static TileEntityUpdateable resolveMountedUpdateTile(ClientLevel level,
            MountedMekanismUpdateMarker.MountedTarget target) {
        ClientSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return null;
        }

        SubLevel subLevel = container.getSubLevel(target.subLevelId());
        if (!(subLevel instanceof ClientSubLevel clientSubLevel) || clientSubLevel.isRemoved()) {
            return null;
        }

        BlockPos localPos = target.localPos();
        LevelPlot plot = clientSubLevel.getPlot();
        ChunkPos localChunk = new ChunkPos(localPos);
        if (!plot.contains(localChunk)) {
            return null;
        }

        LevelChunk chunk = plot.getChunk(plot.toLocal(localChunk));
        if (chunk == null) {
            return null;
        }

        BlockEntity blockEntity = chunk.getBlockEntity(localPos);
        if (!(blockEntity instanceof TileEntityUpdateable tile)
                || !MountedMekanismUpdateMarker.matches(tile, target)) {
            return null;
        }
        return tile;
    }
}
