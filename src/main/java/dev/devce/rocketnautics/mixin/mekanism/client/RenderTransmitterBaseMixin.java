package dev.devce.rocketnautics.mixin.mekanism.client;

import dev.devce.rocketnautics.compat.mekanism.client.MekanismClientSubLevelHelper;
import mekanism.client.render.transmitter.RenderTransmitterBase;
import mekanism.common.tile.transmitter.TileEntityTransmitter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps mounted Mekanism transmitters from being frustum-culled using their plot-grid coordinates.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = RenderTransmitterBase.class, remap = false)
public abstract class RenderTransmitterBaseMixin {
    @Shadow
    protected abstract boolean shouldRenderTransmitter(TileEntityTransmitter tile, Vec3 camera);

    @Inject(
            method = "shouldRender(Lmekanism/common/tile/transmitter/TileEntityTransmitter;Lnet/minecraft/world/phys/Vec3;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void rocketnautics$shouldRenderMountedTransmitter(TileEntityTransmitter tile, Vec3 camera,
            CallbackInfoReturnable<Boolean> callback) {
        if (MekanismClientSubLevelHelper.isMounted(tile) && shouldRenderTransmitter(tile, camera)) {
            callback.setReturnValue(true);
        }
    }
}
