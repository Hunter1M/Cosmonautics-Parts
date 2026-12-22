package dev.devce.rocketnautics.mixin.mekanism.client;

import mekanism.common.block.BlockBounding;
import net.minecraft.client.renderer.chunk.RenderChunkRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Guards Mekanism bounding-block proxy shape lookups when rendering sub-level blocks outside the plot view.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = BlockBounding.class, remap = false)
public abstract class BlockBoundingMixin {
    @Redirect(
            method = "proxyShape",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/BlockGetter;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"
            )
    )
    private BlockState rocketnautics$getRenderableMainBlockState(BlockGetter level, BlockPos mainPos) {
        try {
            return level.getBlockState(mainPos);
        } catch (IndexOutOfBoundsException exception) {
            if (level instanceof RenderChunkRegion) {
                return Blocks.AIR.defaultBlockState();
            }
            throw exception;
        }
    }
}
