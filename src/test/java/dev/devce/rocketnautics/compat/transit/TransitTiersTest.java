package dev.devce.rocketnautics.compat.transit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TransitTiersTest {
    @Test
    void allowsEverythingWhenGatingIsDisabled() {
        assertTrue(TransitTierRules.canTravel(false, false, 0, 1, false));
        assertTrue(TransitTierRules.canTravel(false, false, 0, 4, false));
    }

    @Test
    void enforcesShipModuleTierWhenEnabled() {
        assertFalse(TransitTierRules.canTravel(true, true, 0, 1, false));
        assertTrue(TransitTierRules.canTravel(true, true, 1, 1, false));
        assertFalse(TransitTierRules.canTravel(true, true, 1, 2, false));
        assertTrue(TransitTierRules.canTravel(true, true, 2, 2, false));
        assertTrue(TransitTierRules.canTravel(true, true, 3, 2, false));
        assertFalse(TransitTierRules.canTravel(true, true, 3, 4, false));
        assertTrue(TransitTierRules.canTravel(true, true, 4, 4, false));
    }

    @Test
    void respectsAllowEarthReturnOption() {
        assertTrue(TransitTierRules.canTravel(true, true, 0, 1, true));
        assertFalse(TransitTierRules.canTravel(true, false, 0, 1, true));
        assertTrue(TransitTierRules.canTravel(true, false, 1, 1, true));
    }

    @Test
    void allowsZeroRequiredTierRegardlessOfModule() {
        assertTrue(TransitTierRules.canTravel(true, false, 0, 0, false));
    }
}
