package dev.devce.rocketnautics.mixin.mekanism.client;

import dev.devce.rocketnautics.compat.mekanism.client.MekanismClientSubLevelHelper;
import mekanism.client.render.tileentity.RenderEnergyCube;
import mekanism.common.tile.TileEntityEnergyCube;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Projects the Mekanism Energy Cube core render position into the mounted sub-level's world space.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = RenderEnergyCube.class, remap = false)
public abstract class RenderEnergyCubeMixin {
    @Redirect(
            method = "render(Lmekanism/common/tile/TileEntityEnergyCube;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/BlockPos;getCenter()Lnet/minecraft/world/phys/Vec3;")
    )
    private Vec3 rocketnautics$projectMountedEnergyCubeCenter(BlockPos localPos, TileEntityEnergyCube tile) {
        return MekanismClientSubLevelHelper.projectCenter(localPos);
    }
}
