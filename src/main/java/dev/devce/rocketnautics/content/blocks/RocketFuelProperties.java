package dev.devce.rocketnautics.content.blocks;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Fuel properties shared by the direct and modular rocket engines. */
public record RocketFuelProperties(float ispMultiplier, float consumptionMultiplier) {
    private static final RocketFuelProperties DEFAULT = new RocketFuelProperties(1.0f, 1.0f);
    private static final RocketFuelProperties CRYO_FUEL = new RocketFuelProperties(1.6f, 0.4f);
    private static final RocketFuelProperties KEROSENE = new RocketFuelProperties(1.4f, 0.5f);
    private static final RocketFuelProperties AD_ASTRA_FUEL = new RocketFuelProperties(1.3f, 0.6f);
    private static final RocketFuelProperties DIESEL = new RocketFuelProperties(1.2f, 0.7f);
    private static final RocketFuelProperties GASOLINE = new RocketFuelProperties(1.1f, 0.8f);
    private static final Map<Fluid, RocketFuelProperties> CACHE = new ConcurrentHashMap<>();

    public static RocketFuelProperties forFuel(FluidStack fuel) {
        if (fuel == null || fuel.isEmpty()) {
            return DEFAULT;
        }
        return CACHE.computeIfAbsent(fuel.getFluid(), RocketFuelProperties::resolve);
    }

    private static RocketFuelProperties resolve(Fluid fluid) {
        String fluidId = BuiltInRegistries.FLUID.getKey(fluid).toString().toLowerCase(Locale.ROOT);
        if (fluidId.contains("cryo_fuel")) {
            return CRYO_FUEL;
        }
        if (fluidId.contains("kerosene")) {
            return KEROSENE;
        }
        if (fluidId.equals("ad_astra:fuel")) {
            return AD_ASTRA_FUEL;
        }
        if (fluidId.contains("diesel") || fluidId.contains("fuel_oil") || fluidId.contains("lpg")) {
            return DIESEL;
        }
        if (fluidId.contains("gasoline") || fluidId.contains("petrol")) {
            return GASOLINE;
        }
        return DEFAULT;
    }
}
