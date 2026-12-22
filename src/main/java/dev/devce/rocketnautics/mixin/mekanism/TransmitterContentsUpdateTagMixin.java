package dev.devce.rocketnautics.mixin.mekanism;

import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.common.content.network.ChemicalNetwork;
import mekanism.common.content.network.FluidNetwork;
import mekanism.common.content.network.transmitter.Transmitter;
import mekanism.common.lib.transmitter.DynamicNetwork;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies contents update tags to existing client transmitter networks so mounted pipe/tube contents render.
 *
 * <p>Adapted from Create Aeronautics: Mekanism Compatibility
 * (https://github.com/2b2m-org/CreateAeronauticsMekanismCompat, MIT License, Copyright (c) 2026 2b2m).
 */
@Mixin(value = Transmitter.class, remap = false)
public abstract class TransmitterContentsUpdateTagMixin {
    @Shadow
    public abstract boolean hasTransmitterNetwork();

    @Shadow
    public abstract DynamicNetwork<?, ?, ?> getTransmitterNetwork();

    @Shadow
    protected abstract void handleContentsUpdateTag(
            DynamicNetwork<?, ?, ?> network,
            CompoundTag tag,
            HolderLookup.Provider provider
    );

    @Inject(method = "handleUpdateTag", at = @At("RETURN"))
    private void rocketnautics$applyContentsToExistingClientNetwork(
            CompoundTag tag,
            HolderLookup.Provider provider,
            CallbackInfoReturnable<Boolean> callback
    ) {
        if (hasTransmitterNetwork() && rocketnautics$hasContentUpdate(tag)) {
            DynamicNetwork<?, ?, ?> network = getTransmitterNetwork();
            handleContentsUpdateTag(network, tag, provider);
            rocketnautics$primeClientVisualStorage(network, tag, provider);
        }
    }

    private static void rocketnautics$primeClientVisualStorage(
            DynamicNetwork<?, ?, ?> network,
            CompoundTag tag,
            HolderLookup.Provider provider
    ) {
        if (network instanceof FluidNetwork fluidNetwork && fluidNetwork.fluidTank.isEmpty() && tag.contains("fluid", Tag.TAG_COMPOUND)) {
            FluidStack fluid = FluidStack.parseOptional(provider, tag.getCompound("fluid"));
            if (!fluid.isEmpty()) {
                fluidNetwork.fluidTank.setStack(fluid);
            }
        } else if (network instanceof ChemicalNetwork chemicalNetwork && chemicalNetwork.chemicalTank.isEmpty()
                && tag.contains("chemical", Tag.TAG_STRING)) {
            ChemicalStack chemical = new ChemicalStack(
                    Chemical.parseOptionalHolder(provider, tag.getString("chemical")),
                    1
            );
            if (!chemical.isEmpty() && !chemical.getChemicalHolder().is(MekanismAPI.EMPTY_CHEMICAL_KEY)) {
                chemicalNetwork.chemicalTank.setStack(chemical);
            }
        }
    }

    private static boolean rocketnautics$hasContentUpdate(CompoundTag tag) {
        return tag.contains("fluid", Tag.TAG_COMPOUND)
                || tag.contains("chemical", Tag.TAG_STRING)
                || tag.contains("energy", Tag.TAG_LONG)
                || tag.contains("scale", Tag.TAG_FLOAT);
    }
}
