package dev.devce.rocketnautics.compat.transit;

import earth.terrarium.adastra.api.planets.Planet;
import earth.terrarium.adastra.api.planets.PlanetApi;
import earth.terrarium.adastra.api.systems.GravityApi;
import earth.terrarium.adastra.api.systems.OxygenApi;
import earth.terrarium.adastra.api.systems.TemperatureApi;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * Isolated wrapper around Ad Astra environmental APIs.
 * Only ever loaded when {@code ad_astra} is present.
 */
final class AdAstraEnvBridge {
    private static final double EARTH_SOLAR_POWER = 16.0;

    static boolean isSpace(Level level) {
        return PlanetApi.API.isSpace(level);
    }

    static boolean isVacuum(Level level) {
        if (PlanetApi.API.isSpace(level)) {
            return true;
        }
        String dimId = level.dimension().location().toString();
        return dimId.equals("ad_astra:moon") || dimId.equals("ad_astra:mercury");
    }

    static boolean hasAtmosphere(Level level) {
        Planet planet = PlanetApi.API.getPlanet(level);
        if (planet != null) {
            return !planet.isSpace() && !isVacuum(level);
        }
        return level.dimension() == Level.OVERWORLD;
    }

    static boolean hasBreathableOxygen(Level level) {
        return OxygenApi.API.hasOxygen(level);
    }

    static boolean hasBreathableOxygenAt(Level level, BlockPos pos) {
        return pos != null ? OxygenApi.API.hasOxygen(level, pos) : OxygenApi.API.hasOxygen(level);
    }

    static double getSolarMultiplier(Level level) {
        long power = PlanetApi.API.getSolarPower(level);
        if (power > 0L) {
            return Math.clamp(power / EARTH_SOLAR_POWER, 0.1, 6.0);
        }
        return isSpace(level) ? 2.0 : 1.0;
    }

    static double getGravityAcceleration(Level level, BlockPos pos) {
        // GravityApi returns a ratio relative to Earth gravity (1.0f == 9.807 m/s^2)
        float ratio = pos != null ? GravityApi.API.getGravity(level, pos) : GravityApi.API.getGravity(level);
        return ratio * 9.807;
    }

    static float getTemperatureCelsius(Level level, BlockPos pos) {
        return pos != null ? TemperatureApi.API.getTemperature(level, pos) : TemperatureApi.API.getTemperature(level);
    }

    private AdAstraEnvBridge() {}
}
