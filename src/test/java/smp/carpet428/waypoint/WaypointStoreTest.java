package smp.carpet428.waypoint;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class WaypointStoreTest {
    @Test
    void nombresValidos() {
        assertTrue(WaypointStore.isValidName("base_1"));
        assertTrue(WaypointStore.isValidName("Granja-Hierro"));
        assertTrue(WaypointStore.isValidName("x".repeat(32)));
    }

    @Test
    void nombresInvalidos() {
        assertFalse(WaypointStore.isValidName(null));
        assertFalse(WaypointStore.isValidName(""));
        assertFalse(WaypointStore.isValidName("x".repeat(33)));
        assertFalse(WaypointStore.isValidName("con espacio"), "rompería los argumentos del comando");
        assertFalse(WaypointStore.isValidName("año"));
    }

    private static WaypointStore.Waypoint wp(String name) {
        WaypointStore.Waypoint w = new WaypointStore.Waypoint();
        w.name = name;
        return w;
    }

    @Test
    void seBuscanSinDistinguirMayusculas() {
        WaypointStore.put(wp("TestBaseNorte"));
        try {
            assertNotNull(WaypointStore.get("testbasenorte"));
            assertNotNull(WaypointStore.get("  TESTBASENORTE "));
            assertEquals("TestBaseNorte", WaypointStore.get("testbasenorte").name, "se conserva cómo lo escribió el jugador");
        } finally {
            WaypointStore.remove("TestBaseNorte");
        }
        assertNull(WaypointStore.get("TestBaseNorte"));
    }

    @Test
    void unNombreRepetidoSustituyeAlAnterior() {
        WaypointStore.Waypoint a = wp("TestRepetido");
        a.x = 1;
        WaypointStore.Waypoint b = wp("testrepetido");
        b.x = 2;
        WaypointStore.put(a);
        WaypointStore.put(b);
        try {
            assertEquals(2, WaypointStore.get("TestRepetido").x);
            assertEquals(1, WaypointStore.all().stream().filter(w -> w.name.equalsIgnoreCase("TestRepetido")).count());
        } finally {
            WaypointStore.remove("TestRepetido");
        }
    }

    @Test
    void noSeGuardanWaypointsConNombreInvalido() {
        WaypointStore.put(wp("con espacio"));
        WaypointStore.put(null);
        assertNull(WaypointStore.get("con espacio"));
        assertFalse(WaypointStore.remove("con espacio"));
        assertFalse(WaypointStore.remove(null));
        assertNull(WaypointStore.get(null));
    }

    @Test
    void laListaSaleOrdenadaAlfabeticamente() {
        WaypointStore.put(wp("TestZeta"));
        WaypointStore.put(wp("testAlfa"));
        WaypointStore.put(wp("TestMedio"));
        try {
            List<String> names = WaypointStore.all().stream().map(w -> w.name).filter(n -> n.toLowerCase().startsWith("test")).toList();
            assertEquals(List.of("testAlfa", "TestMedio", "TestZeta"), names);
        } finally {
            WaypointStore.remove("TestZeta");
            WaypointStore.remove("testAlfa");
            WaypointStore.remove("TestMedio");
        }
    }

    @Test
    void lasNuevasMarcasEstanEnElSuperficieDelMundoPorDefecto() {
        WaypointStore.Waypoint w = new WaypointStore.Waypoint();
        assertEquals("minecraft:overworld", w.dimension);
        assertEquals("", w.color, "sin color elegido se calcula según el nombre");
        assertEquals(8, WaypointStore.COLORS.size());
    }
}
