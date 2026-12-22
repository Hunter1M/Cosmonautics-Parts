package dev.devce.rocketnautics.mixin.mekanism.client;

import dev.devce.rocketnautics.compat.mekanism.MountedMekanismUpdateMarker;
import dev.devce.rocketnautics.compat.mekanism.client.MekanismClientSubLevelHelper;
import mekanism.common.network.to_client.PacketUpdateTile;
import mekanism.common.tile.base.TileEntityUpdateable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Routes Mekanism tile update packets carrying mounted sub-level identity to the exact mounted
 * tile. Packets without the marker use Mekanism's normal world-position handling.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = PacketUpdateTile.class, remap = false)
public abstract class PacketUpdateTileMixin {
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void rocketnautics$handleMountedTileUpdate(IPayloadContext context, CallbackInfo callback) {
        PacketUpdateTile packet = (PacketUpdateTile) (Object) this;
        CompoundTag updateTag = packet.updateTag();
        if (!MountedMekanismUpdateMarker.isMarked(updateTag)) {
            return;
        }

        // Packets produced by the mounted sender mixin must never fall through to Mekanism's
        // projected-position lookup, which could apply them to an unrelated world tile.
        callback.cancel();

        Player player = context.player();
        if (!(player.level() instanceof ClientLevel level)) {
            return;
        }

        MountedMekanismUpdateMarker.MountedTarget target = MountedMekanismUpdateMarker.readAndStrip(updateTag);
        if (target == null) {
            return;
        }

        TileEntityUpdateable mountedTile = MekanismClientSubLevelHelper.resolveMountedUpdateTile(level, target);
        if (mountedTile == null) {
            return;
        }

        mountedTile.handleUpdateTag(updateTag, level.registryAccess());
    }
}
