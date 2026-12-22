package dev.devce.rocketnautics.mixin.mekanism;

import java.util.UUID;
import mekanism.api.SerializationConstants;
import mekanism.common.content.network.transmitter.Transmitter;
import mekanism.common.lib.transmitter.DynamicNetwork;
import mekanism.common.lib.transmitter.TransmitterNetworkRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Stops a client transmitter from joining an existing client network of another type.
 *
 * <p>Mekanism's {@code Transmitter.handleUpdateTag} looks up client networks by UUID and casts
 * them to the transmitter's network type without checking the actual class. If a stale or
 * misrouted update tag references a network UUID of a different transmitter family, the
 * transmitter is inserted into the wrong network and later crashes when that network casts its
 * transmitters to its expected type. Exact mounted-packet routing prevents this, and this guard
 * keeps a mismatched tag from corrupting a client network if one still occurs.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = Transmitter.class, remap = false)
public abstract class TransmitterClientNetworkGuardMixin {
    @Shadow
    public abstract boolean hasTransmitterNetwork();

    @Shadow
    public abstract DynamicNetwork<?, ?, ?> getTransmitterNetwork();

    @Shadow
    public abstract DynamicNetwork<?, ?, ?> createEmptyNetworkWithID(UUID networkID);

    @Inject(method = "handleUpdateTag", at = @At("HEAD"))
    private void rocketnautics$guardClientNetworkLookup(
            CompoundTag tag,
            HolderLookup.Provider provider,
            CallbackInfoReturnable<Boolean> callback
    ) {
        if (!tag.hasUUID(SerializationConstants.NETWORK)) {
            return;
        }
        UUID networkId = tag.getUUID(SerializationConstants.NETWORK);
        DynamicNetwork<?, ?, ?> clientNetwork = TransmitterNetworkRegistry.getClientNetwork(networkId);
        if (clientNetwork == null) {
            return;
        }
        if (hasTransmitterNetwork() && getTransmitterNetwork().getUUID().equals(networkId)) {
            return;
        }
        if (!rocketnautics$isCompatibleClientNetwork(clientNetwork)) {
            // Fall through to Mekanism's normal "no network" branch instead of joining a network
            // of another transmitter family. Buffered transmitter bridge methods cast the found
            // network before updateClientNetwork can run, so strip the UUID before that lookup.
            tag.remove(SerializationConstants.NETWORK);
        }
    }

    @Inject(method = "updateClientNetwork", at = @At("HEAD"), cancellable = true)
    private void rocketnautics$guardClientNetworkType(DynamicNetwork<?, ?, ?> network, CallbackInfo callback) {
        if (network != null && !rocketnautics$isCompatibleClientNetwork(network)) {
            callback.cancel();
        }
    }

    private boolean rocketnautics$isCompatibleClientNetwork(DynamicNetwork<?, ?, ?> network) {
        DynamicNetwork<?, ?, ?> expected = createEmptyNetworkWithID(network.getUUID());
        return expected == null || expected.getClass().isInstance(network);
    }
}
