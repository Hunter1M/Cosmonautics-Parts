package dev.devce.rocketnautics.mixin.mekanism.client;

import dev.devce.rocketnautics.compat.mekanism.client.MekanismClientSubLevelHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import mekanism.api.MekanismAPI;
import mekanism.client.render.transmitter.RenderPressurizedTube;
import mekanism.common.content.network.ChemicalNetwork;
import mekanism.common.content.network.transmitter.PressurizedTube;
import mekanism.common.tile.transmitter.TileEntityPressurizedTube;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.phys.Vec3;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Renders Mekanism Pressurized Tube chemical contents in the mounted sub-level coordinate space.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = RenderPressurizedTube.class, remap = false)
public abstract class RenderPressurizedTubeMixin {
    @WrapMethod(
            method = "render(Lmekanism/common/tile/transmitter/TileEntityPressurizedTube;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V"
    )
    private void rocketnautics$wrapMountedPressurizedTubeRender(TileEntityPressurizedTube tile, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int light, int overlayLight, ProfilerFiller profiler,
            Operation<Void> original) {
        MekanismClientSubLevelHelper.pushMountedRender(tile);
        try {
            original.call(tile, partialTick, poseStack, buffer, light, overlayLight, profiler);
        } finally {
            MekanismClientSubLevelHelper.popMountedRender();
        }
    }

    @Inject(
            method = "shouldRenderTransmitter(Lmekanism/common/tile/transmitter/TileEntityPressurizedTube;Lnet/minecraft/world/phys/Vec3;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void rocketnautics$shouldRenderMountedVisualChemical(TileEntityPressurizedTube tile, Vec3 camera,
            CallbackInfoReturnable<Boolean> callback) {
        if (!MekanismClientSubLevelHelper.isMounted(tile)) {
            return;
        }
        PressurizedTube transmitter = tile.getTransmitter();
        if (transmitter.hasTransmitterNetwork()
                && transmitter.getTransmitterNetwork() instanceof ChemicalNetwork network
                && !network.lastChemical.is(MekanismAPI.EMPTY_CHEMICAL_KEY)) {
            callback.setReturnValue(true);
        }
    }

    @Redirect(
            method = "render(Lmekanism/common/tile/transmitter/TileEntityPressurizedTube;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Sheets;translucentCullBlockSheet()Lnet/minecraft/client/renderer/RenderType;")
    )
    private RenderType rocketnautics$useMountedPressurizedTubeRenderType() {
        return MekanismClientSubLevelHelper.mountedTranslucentBlockSheet();
    }

    @Redirect(
            method = "render(Lmekanism/common/tile/transmitter/TileEntityPressurizedTube;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F")
    )
    private float rocketnautics$useMountedPressurizedTubeScale(float minimumScale, float currentScale) {
        if (MekanismClientSubLevelHelper.isMountedRenderActive() && currentScale <= minimumScale) {
            return 1.0F;
        }
        return Math.max(minimumScale, currentScale);
    }
}
