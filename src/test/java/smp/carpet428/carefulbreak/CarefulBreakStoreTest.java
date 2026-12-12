package smp.carpet428.carefulbreak;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import smp.carpet428.TestDirs;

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
    void elModoElegidoSobreviveAUnReinicio() {
        Path file = TestDirs.fresh("careful").resolve("carpet428_careful_break.json");
        CarefulBreakStore.loadFrom(file);
        UUID p = UUID.randomUUID(), q = UUID.randomUUID();
        CarefulBreakStore.setMode(p, "always");
        CarefulBreakStore.setMode(q, "sneak");
        CarefulBreakStore.setMode(q, "off");

        CarefulBreakStore.loadFrom(file);
        assertEquals("always", CarefulBreakStore.getMode(p));
        assertEquals("off", CarefulBreakStore.getMode(q));
    }

    @Test
    void alCargarSeCorrigenLosModosEscritosAMano() {
        Path file = TestDirs.write(TestDirs.fresh("careful-mano").resolve("carpet428_careful_break.json"),
            "{\"11111111-1111-1111-1111-111111111111\": \"ALLWAYS\", \"22222222-2222-2222-2222-222222222222\": \"siempre\"}");
        CarefulBreakStore.loadFrom(file);
        assertEquals("always", CarefulBreakStore.getMode(UUID.fromString("11111111-1111-1111-1111-111111111111")));
        assertEquals("off", CarefulBreakStore.getMode(UUID.fromString("22222222-2222-2222-2222-222222222222")));
    }
}
