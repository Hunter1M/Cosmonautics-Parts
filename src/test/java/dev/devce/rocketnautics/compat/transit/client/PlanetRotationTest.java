package dev.devce.rocketnautics.compat.transit.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.devce.rocketnautics.compat.transit.NavigationTargets;
import org.junit.jupiter.api.Test;

class PlanetRotationTest {
    @Test
    void advancesFocusedBodyAndClampsLargeDeltas() {
        PlanetRotation rotation = new PlanetRotation();

        rotation.advance(0, 1000L);
        assertEquals(0.0F, rotation.phase(0), 1.0e-6F);

        rotation.advance(0, 1600L);
        assertEquals(600.0F / PlanetRotation.REVOLUTION_MILLIS, rotation.phase(0), 1.0e-6F);
        assertEquals(0.0F, rotation.phase(1), 1.0e-6F);

        // Large elapsed jump is clamped to 1000 ms
        rotation.advance(0, 50000L);
        assertEquals(1600.0F / PlanetRotation.REVOLUTION_MILLIS, rotation.phase(0), 1.0e-6F);
    }

    @Test
    void handlesAllConfiguredBodiesAndOutOfRangeIndices() {
        PlanetRotation rotation = new PlanetRotation();
        int count = NavigationTargets.BODIES.size();

        assertEquals(0.0F, rotation.phase(-1));
        assertEquals(0.0F, rotation.phase(count));

        rotation.advance(count - 1, 1000L);
        rotation.advance(count - 1, 2000L);
        assertTrue(rotation.phase(count - 1) > 0.0F);
    }
}
