package smp.carpet428.waypoint;

import static org.junit.jupiter.api.Assertions.*;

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
}
