package dev.devce.rocketnautics.compat.transit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CabinStatusRulesTest {
    @Test
    void returnsOfflineWithoutDistributors() {
        assertEquals(CabinStatusRules.Status.OFFLINE, CabinStatusRules.evaluate(0, 0, 0, false, false));
        assertEquals(CabinStatusRules.Status.OFFLINE, CabinStatusRules.evaluate(0, 50, 3000, true, true));
    }

    @Test
    void returnsSealedWhenPressurizedBelowLimit() {
        assertEquals(CabinStatusRules.Status.SEALED, CabinStatusRules.evaluate(1, 120, 3000, false, true));
        assertEquals(CabinStatusRules.Status.SEALED, CabinStatusRules.evaluate(2, 5999, 6000, true, true));
    }

    @Test
    void detectsHullBreachAtFloodLimitOrSuddenDropWhilePowered() {
        assertEquals(CabinStatusRules.Status.BREACH, CabinStatusRules.evaluate(1, 3000, 3000, true, true));
        assertEquals(CabinStatusRules.Status.BREACH, CabinStatusRules.evaluate(1, 3500, 3000, false, true));
        assertEquals(CabinStatusRules.Status.BREACH, CabinStatusRules.evaluate(1, 0, 3000, true, true));
    }

    @Test
    void returnsNoOxygenWhenUnpoweredOrNotYetPressurized() {
        assertEquals(CabinStatusRules.Status.NO_OXYGEN, CabinStatusRules.evaluate(1, 0, 3000, false, true));
        assertEquals(CabinStatusRules.Status.NO_OXYGEN, CabinStatusRules.evaluate(1, 0, 3000, true, false));
    }
}
