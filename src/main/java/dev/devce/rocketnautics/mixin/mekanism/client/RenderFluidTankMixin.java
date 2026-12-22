package dev.devce.rocketnautics.mixin.mekanism.client;

import dev.devce.rocketnautics.compat.mekanism.client.MekanismClientSubLevelHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import mekanism.client.render.tileentity.RenderFluidTank;
import mekanism.common.tile.TileEntityFluidTank;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.profiling.ProfilerFiller;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Renders stored fluid contents of Mekanism Fluid Tanks mounted on Sable sub-levels.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = RenderFluidTank.class, remap = false)
public abstract class RenderFluidTankMixin {
    @WrapMethod(
            method = "render(Lmekanism/common/tile/TileEntityFluidTank;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V"
    )
    private void rocketnautics$wrapMountedFluidTankRender(TileEntityFluidTank tile, float partialTick, PoseStack poseStack,
            MultiBufferSource buffer, int light, int overlayLight, ProfilerFiller profiler, Operation<Void> original) {
        MekanismClientSubLevelHelper.pushMountedRender(tile);
        try {
            original.call(tile, partialTick, poseStack, buffer, light, overlayLight, profiler);
        } finally {
            MekanismClientSubLevelHelper.popMountedRender();
        }
    }

    @Redirect(
            method = "render(Lmekanism/common/tile/TileEntityFluidTank;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At(value = "FIELD", target = "Lmekanism/common/tile/TileEntityFluidTank;prevScale:F")
    )
    private float rocketnautics$useMountedFluidAmountScale(TileEntityFluidTank tile) {
        return MekanismClientSubLevelHelper.mountedFluidScale(tile);
    }

    @Redirect(
            method = "render(Lmekanism/common/tile/TileEntityFluidTank;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Sheets;translucentCullBlockSheet()Lnet/minecraft/client/renderer/RenderType;")
    )
    private RenderType rocketnautics$useMountedFluidTankRenderType() {
        return MekanismClientSubLevelHelper.mountedFluidTankBlockSheet();
    }
}
