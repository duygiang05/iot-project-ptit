package vn.edu.ptit.smartcane.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class GeofenceMathTest {
    @Test void samePointIsZeroMeters() {
        assertEquals(0, GeofenceMath.distanceMeters(10.8, 106.7, 10.8, 106.7), 0.001);
    }
    @Test void farPointIsOutsideAndBoundaryUncertain() {
        assertTrue(GeofenceMath.distanceMeters(10.8, 106.7, 10.81, 106.7) > 1000);
        assertEquals("OUTSIDE", GeofenceMath.classify(130, 100, 5.0, 10));
        assertEquals("UNKNOWN", GeofenceMath.classify(107, 100, 5.0, 10));
        assertEquals("INSIDE", GeofenceMath.classify(50, 100, null, 10));
    }
}
