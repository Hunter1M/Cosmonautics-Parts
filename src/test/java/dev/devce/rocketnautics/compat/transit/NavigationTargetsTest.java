package dev.devce.rocketnautics.compat.transit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class NavigationTargetsTest {
    @Test
    void definesExpectedCelestialBodiesWithUniqueIds() {
        assertEquals(6, NavigationTargets.BODIES.size());
        long distinctIds = NavigationTargets.BODIES.stream().map(NavigationTargets.Body::id).distinct().count();
        assertEquals(NavigationTargets.BODIES.size(), distinctIds);

        NavigationTargets.Body earth = NavigationTargets.BODIES.get(0);
        NavigationTargets.Body moon = NavigationTargets.BODIES.get(1);
        NavigationTargets.Body mars = NavigationTargets.BODIES.get(2);

        assertEquals("earth", earth.id());
        assertTrue(earth.hasOrbitChoice());
        assertEquals("moon", moon.id());
        assertTrue(moon.hasOrbitChoice());
        assertEquals("mars", mars.id());
        assertTrue(mars.hasOrbitChoice());
    }
}
