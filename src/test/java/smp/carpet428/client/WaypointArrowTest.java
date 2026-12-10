package smp.carpet428.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WaypointArrowTest {
    // Yaw 0 mira al sur (+Z), 90 al oeste (-X), 180 al norte, -90 al este.

    @Test
    void straightAheadAndBehind() {
        assertEquals(0, WaypointArrow.index(0, 10, 0f));
        assertEquals(4, WaypointArrow.index(0, -10, 0f));
        assertEquals(0, WaypointArrow.index(-10, 0, 90f));
        assertEquals(0, WaypointArrow.index(0, -10, 180f));
    }

    @Test
    void sidesFollowTheScreen() {
        // Mirando al sur, el este (+X) queda a la izquierda y el oeste a la derecha.
        assertEquals(6, WaypointArrow.index(10, 0, 0f));
        assertEquals(2, WaypointArrow.index(-10, 0, 0f));
    }

    @Test
    void diagonals() {
        assertEquals(1, WaypointArrow.index(-10, 10, 0f));
        assertEquals(7, WaypointArrow.index(10, 10, 0f));
        assertEquals(3, WaypointArrow.index(-10, -10, 0f));
        assertEquals(5, WaypointArrow.index(10, -10, 0f));
    }

    @Test
    void yawWrapsAround() {
        assertEquals(WaypointArrow.index(3, 7, 30f), WaypointArrow.index(3, 7, 30f + 360f));
        assertEquals(WaypointArrow.index(3, 7, -170f), WaypointArrow.index(3, 7, 190f));
    }
}
