package smp.carpet428.carefulbreak;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class CarefulBreakStoreTest {
    @Test
    void losModosSeEscribenComoQuiera() {
        assertEquals("off", CarefulBreakStore.normalize(" OFF "));
        assertEquals("sneak", CarefulBreakStore.normalize("Sneak"));
        assertEquals("always", CarefulBreakStore.normalize("always"));
        assertEquals("always", CarefulBreakStore.normalize("allways"), "se acepta la errata habitual");
        assertNull(CarefulBreakStore.normalize("siempre"));
        assertNull(CarefulBreakStore.normalize(null));
    }

    @Test
    void porDefectoEstaApagado() {
        assertEquals("off", CarefulBreakStore.getMode(UUID.randomUUID()));
    }

    @Test
    void elegirUnModoYVolverAApagarlo() {
        UUID p = UUID.randomUUID();
        CarefulBreakStore.setMode(p, "SNEAK");
        assertEquals("sneak", CarefulBreakStore.getMode(p));
        CarefulBreakStore.setMode(p, "inventado");
        assertEquals("sneak", CarefulBreakStore.getMode(p), "un modo desconocido no cambia nada");
        CarefulBreakStore.setMode(p, "off");
        assertEquals("off", CarefulBreakStore.getMode(p));
    }

    @Test
    void sinJugadorNoSeRecoge() {
        assertFalse(CarefulBreakStore.shouldCollect(null));
    }
}
