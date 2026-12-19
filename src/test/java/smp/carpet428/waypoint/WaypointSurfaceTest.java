package smp.carpet428.waypoint;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class WaypointSurfaceTest {
    @Test
    void enElNetherSeBajaDelTechoHastaElSuelo() {
        // Techo macizo de 100 a 127, hueco de 41 a 99 y suelo hasta 40.
        assertEquals(41, WaypointSurface.belowRoof(0, 127, y -> y > 40 && y < 100));
    }

    @Test
    void sinTechoSeUsaElSueloDirectamente() {
        assertEquals(41, WaypointSurface.belowRoof(0, 127, y -> y > 40));
    }

    @Test
    void sinHuecoOSinGenerarNoHayAltura() {
        assertNull(WaypointSurface.belowRoof(0, 127, y -> false));
        assertNull(WaypointSurface.belowRoof(0, 127, y -> true));
    }
}
