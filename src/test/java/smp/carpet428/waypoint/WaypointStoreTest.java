package smp.carpet428.waypoint;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import smp.carpet428.TestDirs;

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
            assertTrue(WaypointStore.remove("testbasenorte"), "borrar uno que existe confirma el borrado");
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
    void moverUnWaypointConservaSuColorYSuIcono() {
        WaypointStore.Waypoint a = wp("TestMover");
        a.color = "verde";
        a.icon = "minecraft:stone";
        WaypointStore.put(a);
        WaypointStore.Waypoint b = wp("testmover");
        b.x = 9;
        WaypointStore.putKeepingLook(b);
        WaypointStore.Waypoint now = WaypointStore.get("TestMover");
        assertEquals(9, now.x);
        assertEquals("verde", now.color);
        assertEquals("minecraft:stone", now.icon);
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

    @AfterEach
    void sinDatosDeOtrosTests() {
        WaypointStore.loadFrom(TestDirs.fresh("waypoints-vacio").resolve("waypoints.json"));
    }

    @Test
    void losWaypointsSobrevivenAUnReinicio() {
        Path file = TestDirs.fresh("waypoints").resolve("data").resolve("carpet428").resolve("waypoints.json");
        WaypointStore.loadFrom(file);
        WaypointStore.Waypoint wp = new WaypointStore.Waypoint();
        wp.name = "Base_Norte";
        wp.dimension = "minecraft:the_nether";
        wp.x = 12.5; wp.y = 70; wp.z = -340.25;
        wp.yaw = 90f; wp.pitch = -15f;
        wp.createdBy = "Steve";
        wp.color = "verde";
        wp.icon = "minecraft:netherrack";
        WaypointStore.put(wp);
        WaypointStore.Waypoint borrado = new WaypointStore.Waypoint();
        borrado.name = "Temporal";
        WaypointStore.put(borrado);
        WaypointStore.remove("Temporal");

        WaypointStore.loadFrom(file);
        WaypointStore.Waypoint back = WaypointStore.get("base_norte");
        assertNotNull(back, "se sigue encontrando sin distinguir mayúsculas");
        assertEquals("Base_Norte", back.name);
        assertEquals("minecraft:the_nether", back.dimension);
        assertEquals(-340.25, back.z);
        assertEquals(90f, back.yaw);
        assertEquals("verde", back.color);
        assertEquals("minecraft:netherrack", back.icon);
        assertNull(WaypointStore.get("Temporal"), "lo borrado no vuelve");
    }

    @Test
    void alCargarSeDescartanLosNombresInvalidos() {
        Path file = TestDirs.write(TestDirs.fresh("waypoints-sucio").resolve("waypoints.json"), """
            {"waypoints": {
              "a": {"name": "Granja", "x": 1},
              "b": {"name": "mal nombre"},
              "SinNombre": {"x": 3},
              "nulo": null
            }}""");
        WaypointStore.loadFrom(file);
        assertNotNull(WaypointStore.get("granja"));
        assertNull(WaypointStore.get("mal nombre"));
        assertEquals("SinNombre", WaypointStore.get("sinnombre").name, "sin nombre se usa la clave");
        assertEquals(2, WaypointStore.all().size());
    }

    @Test
    void unArchivoRotoNoImpideArrancarElServidor() {
        Path file = TestDirs.write(TestDirs.fresh("waypoints-roto").resolve("waypoints.json"), "{ roto");
        assertDoesNotThrow(() -> WaypointStore.loadFrom(file));
        assertTrue(WaypointStore.all().isEmpty());
    }
}
