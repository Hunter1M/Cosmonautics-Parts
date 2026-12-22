package dev.devce.rocketnautics.mixin.mekanism.client;

import dev.devce.rocketnautics.compat.mekanism.client.MekanismClientSubLevelHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import mekanism.client.render.transmitter.RenderLogisticalTransporter;
import mekanism.common.tile.transmitter.TileEntityLogisticalTransporterBase;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.profiling.ProfilerFiller;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Renders Mekanism Logistical Transporter payloads and overlays in the mounted sub-level coordinate space.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = RenderLogisticalTransporter.class, remap = false)
public abstract class RenderLogisticalTransporterMixin {
    @WrapMethod(
            method = "render(Lmekanism/common/tile/transmitter/TileEntityLogisticalTransporterBase;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V"
    )
    private void rocketnautics$wrapMountedLogisticalTransporterRender(TileEntityLogisticalTransporterBase tile,
            float partialTick, PoseStack poseStack, MultiBufferSource buffer, int light, int overlayLight,
            ProfilerFiller profiler, Operation<Void> original) {
        MekanismClientSubLevelHelper.pushMountedRender(tile);
        try {
            original.call(tile, partialTick, poseStack, buffer, light, overlayLight, profiler);
        } finally {
            MekanismClientSubLevelHelper.popMountedRender();
        }
    }

    @Redirect(
            method = "render(Lmekanism/common/tile/transmitter/TileEntityLogisticalTransporterBase;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Sheets;translucentCullBlockSheet()Lnet/minecraft/client/renderer/RenderType;")
    )
    private RenderType rocketnautics$useMountedLogisticalTransporterRenderType() {
        return MekanismClientSubLevelHelper.mountedTranslucentBlockSheet();
    }
}
