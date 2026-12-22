package dev.devce.rocketnautics.mixin.mekanism;

import dev.devce.rocketnautics.compat.mekanism.MountedMekanismContext;
import dev.devce.rocketnautics.compat.mekanism.MountedMekanismContextResolver;
import dev.devce.rocketnautics.compat.mekanism.MountedMekanismUpdateMarker;
import mekanism.common.network.PacketUtils;
import mekanism.common.network.to_client.PacketUpdateTile;
import mekanism.common.tile.base.TileEntityUpdateable;
import mekanism.common.tile.transmitter.TileEntityTransmitter;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sends Mekanism tile update packets at the projected world position of mounted sub-level machines.
 *
 * <p>The packet carries exact sub-level sender identity in its update tag so the client routes it
 * to the originating mounted tile instead of guessing by projected block position.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = TileEntityUpdateable.class, remap = false)
public abstract class TileEntityUpdateableMixin {
    @Inject(method = "sendUpdatePacket(Lnet/minecraft/world/level/block/entity/BlockEntity;)V", at = @At("HEAD"), cancellable = true)
    private void rocketnautics$sendMountedUpdatePacket(BlockEntity tracking, CallbackInfo callback) {
        TileEntityUpdateable tile = (TileEntityUpdateable) (Object) this;
        MountedMekanismContext context = MountedMekanismContextResolver.resolve(tile).orElse(null);
        if (context == null) {
            return;
        }

        ServerLevel level = context.level();
        BlockPos projectedPos = context.globalBlockPos();
        if (PacketUtils.hasPlayersTracking(level, projectedPos)) {
            CompoundTag updateTag = tile instanceof TileEntityTransmitter
                    ? tile.getUpdateTag(level.registryAccess())
                    : tile.getReducedUpdateTag(level.registryAccess());
            MountedMekanismUpdateMarker.mark(updateTag, context.subLevelId(), context.localBlockPos(), tile.getType());
            PacketUtils.sendToAllTracking(
                    new PacketUpdateTile(projectedPos, updateTag),
                    level,
                    projectedPos
            );
        }
        callback.cancel();
    }
}
