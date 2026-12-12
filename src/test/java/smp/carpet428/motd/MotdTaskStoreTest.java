package smp.carpet428.motd;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MotdTaskStoreTest {
    @BeforeEach
    void vaciar() {
        MotdTaskStore.replaceAll(List.of());
    }

    @Test
    void lasTareasSeGuardanSinEspaciosAlrededor() {
        assertTrue(MotdTaskStore.add("  Terminar la granja de hierro  "));
        assertEquals(List.of("Terminar la granja de hierro"), MotdTaskStore.all());
    }

    @Test
    void seRechazanTareasVaciasLargasOConCaracterNulo() {
        assertFalse(MotdTaskStore.add(null));
        assertFalse(MotdTaskStore.add("   "));
        assertFalse(MotdTaskStore.add("x".repeat(181)));
        assertFalse(MotdTaskStore.add("mal\u0000"));
        assertTrue(MotdTaskStore.add("x".repeat(180)), "180 caracteres es el máximo permitido");
        assertEquals(1, MotdTaskStore.all().size());
    }

    @Test
    void noCabenMasDe64Tareas() {
        for (int i = 0; i < 64; i++) assertTrue(MotdTaskStore.add("tarea " + i));
        assertFalse(MotdTaskStore.add("una más"));
        assertEquals(64, MotdTaskStore.all().size());
    }

    @Test
    void quitarPorIndice() {
        MotdTaskStore.add("a");
        MotdTaskStore.add("b");
        assertFalse(MotdTaskStore.remove(2));
        assertFalse(MotdTaskStore.remove(-1));
        assertTrue(MotdTaskStore.remove(0));
        assertEquals(List.of("b"), MotdTaskStore.all());
    }

    @Test
    void reemplazarFiltraLasInvalidasYCortaEn64() {
        List<String> next = new ArrayList<>(Arrays.asList(" uno ", "", null, "dos"));
        for (int i = 0; i < 100; i++) next.add("t" + i);
        MotdTaskStore.replaceAll(next);
        List<String> all = MotdTaskStore.all();
        assertEquals(64, all.size());
        assertEquals("uno", all.get(0));
        assertEquals("dos", all.get(1));
        MotdTaskStore.replaceAll(null);
        assertTrue(MotdTaskStore.all().isEmpty());
    }
}
