package dev.devce.rocketnautics.compat.computercraft;

import dan200.computercraft.api.peripheral.PeripheralCapability;
import earth.terrarium.adastra.common.registry.ModBlockEntityTypes;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * Optional ComputerCraft capability registrations for Ad Astra blocks.
 * Only loaded when both {@code computercraft} and {@code ad_astra} are present.
 */
final class AdAstraComputerCraftCompat {
    static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                PeripheralCapability.get(),
                ModBlockEntityTypes.Detector.get(),
                (be, side) -> new AdAstraDetectorPeripheral(be)
        );
        event.registerBlockEntity(
                PeripheralCapability.get(),
                ModBlockEntityTypes.OXYGEN_DISTRIBUTOR.get(),
                (be, side) -> new AdAstraOxygenDistributorPeripheral(be)
        );
        event.registerBlockEntity(
                PeripheralCapability.get(),
                ModBlockEntityTypes.GRAVITY_NORMALIZER.get(),
                (be, side) -> new AdAstraGravityNormalizerPeripheral(be)
        );
    }

    private AdAstraComputerCraftCompat() {}
}
