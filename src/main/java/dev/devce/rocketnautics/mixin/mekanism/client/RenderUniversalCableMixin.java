package dev.devce.rocketnautics.mixin.mekanism.client;

import dev.devce.rocketnautics.compat.mekanism.client.MekanismClientSubLevelHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import mekanism.client.render.transmitter.RenderUniversalCable;
import mekanism.common.tile.transmitter.TileEntityUniversalCable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.profiling.ProfilerFiller;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Renders Mekanism Universal Cable energy contents in the mounted sub-level coordinate space.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = RenderUniversalCable.class, remap = false)
public abstract class RenderUniversalCableMixin {
    @WrapMethod(
            method = "render(Lmekanism/common/tile/transmitter/TileEntityUniversalCable;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V"
    )
    private void rocketnautics$wrapMountedUniversalCableRender(TileEntityUniversalCable tile, float partialTick, PoseStack poseStack,
            MultiBufferSource buffer, int light, int overlayLight, ProfilerFiller profiler, Operation<Void> original) {
        MekanismClientSubLevelHelper.pushMountedRender(tile);
        try {
            original.call(tile, partialTick, poseStack, buffer, light, overlayLight, profiler);
        } finally {
            MekanismClientSubLevelHelper.popMountedRender();
        }
    }

    @Redirect(
            method = "render(Lmekanism/common/tile/transmitter/TileEntityUniversalCable;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Sheets;translucentCullBlockSheet()Lnet/minecraft/client/renderer/RenderType;")
    )
    private RenderType rocketnautics$useMountedUniversalCableRenderType() {
        return MekanismClientSubLevelHelper.mountedTranslucentBlockSheet();
    }
}
