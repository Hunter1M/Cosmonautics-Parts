package dev.devce.rocketnautics.compat.transit.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StarMapMathTest {
    private static final double EPSILON = 1.0e-9;

    @Test
    void wrapsAnglesIntoHalfOpenRange() {
        assertEquals(0.0, StarMapMath.wrap(0.0), EPSILON);
        assertEquals(0.0, StarMapMath.wrap(360.0), EPSILON);
        assertEquals(-180.0, StarMapMath.wrap(180.0), EPSILON);
        assertEquals(10.0, StarMapMath.wrap(370.0), EPSILON);
        assertEquals(-10.0, StarMapMath.wrap(-370.0), EPSILON);
    }

    @Test
    void clampsPitch() {
        assertEquals(-85.0, StarMapMath.pitch(-100.0), EPSILON);
        assertEquals(85.0, StarMapMath.pitch(100.0), EPSILON);
        assertEquals(12.5, StarMapMath.pitch(12.5), EPSILON);
    }

    @Test
    void centersTargetWhenLookingDirectlyAtIt() {
        double[] direction = StarMapMath.direction(40.0, -15.0);
        StarMapMath.Point point = StarMapMath.project(direction, 40.0, -15.0, 400, 300, 78.0);

        assertEquals(200.0, point.x(), 1.0e-7);
        assertEquals(150.0, point.y(), 1.0e-7);
        assertEquals(1.0, point.depth(), 1.0e-9);
        assertTrue(StarMapMath.aimed(point, 10.0, 400, 300));
    }

    @Test
    void rejectsTargetsBehindCamera() {
        double[] direction = StarMapMath.direction(0.0, 0.0);

        assertNull(StarMapMath.project(direction, 180.0, 0.0, 400, 300, 78.0));
    }

    @Test
    void cameraMatchesStaticProjection() {
        StarMapMath.Camera camera = new StarMapMath.Camera(123.0, 27.0, 640, 360, 70.0);
        double[] direction = StarMapMath.direction(143.0, 37.0);
        StarMapMath.Point expected = StarMapMath.project(direction, 123.0, 27.0, 640, 360, 70.0);
        StarMapMath.Point actual = camera.project(direction);

        assertEquals(expected.x(), actual.x(), 1.0e-9);
        assertEquals(expected.y(), actual.y(), 1.0e-9);
        assertEquals(expected.depth(), actual.depth(), 1.0e-9);
    }

    @Test
    void aimRadiusIsInclusiveAndRequiresAPoint() {
        StarMapMath.Point point = new StarMapMath.Point(210.0, 150.0, 1.0);

        assertFalse(StarMapMath.aimed(null, 10.0, 400, 300));
        assertTrue(StarMapMath.aimed(point, 10.0, 400, 300));
        assertFalse(StarMapMath.aimed(point, 9.99, 400, 300));
    }
}
