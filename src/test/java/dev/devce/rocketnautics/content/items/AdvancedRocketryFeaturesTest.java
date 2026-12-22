package dev.devce.rocketnautics.content.items;

import org.junit.jupiter.api.Test;

import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class AdvancedRocketryFeaturesTest {

    @Test
    void cabinLeakCheckerDetectsSealedBoxAndBreachedWall() {
        // 3x3x3 hollow interior from (-1,-1,-1) to (1,1,1), walls at |coord| == 2
        Predicate<CabinLeakChecker.Coord> sealedBox = c ->
                Math.abs(c.x()) >= 2 || Math.abs(c.y()) >= 2 || Math.abs(c.z()) >= 2;

        CabinLeakChecker.Result sealed = CabinLeakChecker.check(new CabinLeakChecker.Coord(0, 0, 0), sealedBox, 256, 12);
        assertTrue(sealed.sealed());
        assertEquals(27, sealed.enclosedBlocks());
        assertTrue(sealed.leakPoints().isEmpty());

        // Punch a 1-block hole at (2, 0, 0)
        Predicate<CabinLeakChecker.Coord> breachedBox = c ->
                !(c.x() >= 2 && c.y() == 0 && c.z() == 0) && sealedBox.test(c);

        CabinLeakChecker.Result breached = CabinLeakChecker.check(new CabinLeakChecker.Coord(0, 0, 0), breachedBox, 256, 8);
        assertFalse(breached.sealed());
        assertFalse(breached.leakPoints().isEmpty());
        assertTrue(breached.hitRadiusLimit());
    }

    @Test
    void cabinLeakCheckerDistinguishesRadiusLimitFromVolumeLimit() {
        // Long 1x1 sealed corridor along X from -1 to +15: radius 6 hits radius limit, volume 5 hits tooLarge
        Predicate<CabinLeakChecker.Coord> corridor = c ->
                c.y() != 0 || c.z() != 0 || c.x() < -1 || c.x() > 15;

        CabinLeakChecker.Result radiusHit = CabinLeakChecker.check(new CabinLeakChecker.Coord(0, 0, 0), corridor, 256, 6);
        assertFalse(radiusHit.sealed());
        assertTrue(radiusHit.hitRadiusLimit());
        assertFalse(radiusHit.tooLarge());

        CabinLeakChecker.Result volumeHit = CabinLeakChecker.check(new CabinLeakChecker.Coord(0, 0, 0), corridor, 4, 24);
        assertFalse(volumeHit.sealed());
        assertTrue(volumeHit.tooLarge());
    }

    @Test
    void cabinLeakCheckerHandlesStartingInsideSolidBlock() {
        CabinLeakChecker.Result res = CabinLeakChecker.check(new CabinLeakChecker.Coord(0, 0, 0), c -> true, 128, 10);
        assertTrue(res.sealed());
        assertEquals(0, res.enclosedBlocks());
    }

    @Test
    void orbitalLaserOreTablesResolvePlanetsAndRollValidDrops() {
        assertEquals("earth", dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.resolvePlanetId("ad_astra:earth_orbit"));
        assertEquals("earth", dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.resolvePlanetId("minecraft:overworld"));
        assertEquals("moon", dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.resolvePlanetId("ad_astra:moon_orbit"));
        assertEquals("mars", dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.resolvePlanetId("ad_astra:mars_orbit"));
        assertEquals("venus", dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.resolvePlanetId("ad_astra:venus_orbit"));
        assertEquals("mercury", dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.resolvePlanetId("ad_astra:mercury_orbit"));
        assertEquals("glacio", dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.resolvePlanetId("ad_astra:glacio_orbit"));
        assertEquals("aether", dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.resolvePlanetId("aether:the_aether"));

        var moon = dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.getTable("moon");
        assertTrue(moon.ores().stream().anyMatch(d -> d.candidateIds().contains("ad_astra:moon_desh_ore")));
        assertTrue(moon.ores().stream().anyMatch(d -> d.candidateIds().contains("mekanismaaa:moon_osmium_ore")));
        var mars = dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.getTable("mars");
        assertTrue(mars.ores().stream().anyMatch(d -> d.candidateIds().contains("ad_astra:mars_ostrum_ore")));
        assertTrue(mars.ores().stream().anyMatch(d -> d.candidateIds().contains("create_new_age:thorium_ore")));
        var venus = dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.getTable("venus");
        assertTrue(venus.ores().stream().anyMatch(d -> d.candidateIds().contains("ad_astra:venus_calorite_ore")));
        assertTrue(venus.ores().stream().anyMatch(d -> d.candidateIds().contains("createpropulsion:platinum_ore")));
        var mercury = dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.getTable("mercury");
        assertTrue(mercury.ores().stream().anyMatch(d -> d.candidateIds().contains("electrodynamics:oremonazite")));
        var glacio = dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.getTable("glacio");
        assertTrue(glacio.ores().stream().anyMatch(d -> d.candidateIds().contains("electrodynamics:oresylvite")));

        java.util.Random rng = new java.util.Random(42L);
        for (var entry : dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.getAllTables().values()) {
            var drop = dev.devce.rocketnautics.content.blocks.laser_drill.OrbitalLaserOreTables.rollWeighted(entry.ores(), rng);
            assertNotNull(drop);
            assertFalse(drop.candidateIds().isEmpty());
            assertTrue(drop.weight() > 0 && drop.count() >= 1);
        }
    }

    @Test
    void cabinLeakCheckerDoesNotFalseBreachSealedCorridorAtMaxRadius() {
        // 1x1 sealed corridor extending from x = -5 to x = +5 with maxRadius = 5 (wall at x = +/-6)
        CabinLeakChecker.Result res = CabinLeakChecker.check(
                new CabinLeakChecker.Coord(0, 0, 0),
                c -> Math.abs(c.y()) >= 1 || Math.abs(c.z()) >= 1 || Math.abs(c.x()) > 5,
                256,
                5
        );
        assertTrue(res.sealed(), "Sealed corridor ending at maxRadius should not false-flag a breach");
        assertFalse(res.hitRadiusLimit());
    }
}
