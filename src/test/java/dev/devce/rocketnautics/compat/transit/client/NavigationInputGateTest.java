package dev.devce.rocketnautics.compat.transit.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class NavigationInputGateTest {
    @Test
    void ignoresInputDuringOpeningGracePeriod() {
        NavigationInputGate gate = new NavigationInputGate(1000L);

        gate.sample(false, false, 1249L);
        assertFalse(gate.mousePress());
        assertFalse(gate.enterPress());
    }

    @Test
    void acceptsOnePressPerReleaseAfterInputIsClear() {
        NavigationInputGate gate = new NavigationInputGate(1000L);

        gate.sample(true, true, 1250L);
        assertFalse(gate.mousePress());
        gate.sample(false, false, 1300L);
        assertTrue(gate.mousePress());
        assertFalse(gate.mousePress());
        assertTrue(gate.enterPress());
        assertFalse(gate.enterPress());

        gate.mouseRelease();
        gate.enterRelease();
        assertTrue(gate.mousePress());
        assertTrue(gate.enterPress());
    }

    @Test
    void acceptsOnlyOnePressUntilEachInputIsReleased() {
        NavigationInputGate gate = new NavigationInputGate(1000L);
        gate.sample(false, false, 1250L);

        assertTrue(gate.mousePress());
        assertFalse(gate.mousePress());
        assertTrue(gate.enterPress());
        assertFalse(gate.enterPress());

        gate.mouseRelease();
        assertTrue(gate.mousePress());
        assertFalse(gate.mousePress());
        gate.enterRelease();
        assertTrue(gate.enterPress());
        assertFalse(gate.enterPress());
    }
}
