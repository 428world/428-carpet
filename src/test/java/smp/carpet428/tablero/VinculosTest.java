package smp.carpet428.tablero;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** El Vínculo se pone solo al leer el Tablero con la Sesión de Trello (ADR 0004). */
class VinculosTest {
    private static final UUID STEVE = new UUID(1, 2);

    @TempDir Path dir;

    @Test
    void seGuardaYSoloCambiaSiHayAlgoNuevo() {
        Path file = dir.resolve("sub/vinculos.json");
        Vinculos v = new Vinculos(file);
        assertTrue(v.vincular(STEVE, "Steve", "abc123"));
        assertFalse(v.vincular(STEVE, "Steve", "abc123"), "el cliente lo repite cada 10 s: no se vuelve a escribir");
        assertTrue(v.vincular(STEVE, "Steve2", "abc123"), "un nick nuevo se actualiza");
        assertTrue(v.vincular(STEVE, "Steve2", "def456"), "con otra cuenta de Trello, manda la última");
        assertEquals(new Vinculos.Vinculo("Steve2", "def456"), new Vinculos(file).de(STEVE));
    }

    @Test
    void unIdVacioONoValidoNoTocaElVinculo() {
        Vinculos v = new Vinculos(dir.resolve("vinculos.json"));
        v.vincular(STEVE, "Steve", "abc123");
        for (String malo : new String[] {"", "a/b", "a b", "a".repeat(65)}) assertFalse(v.vincular(STEVE, "Steve", malo));
        assertEquals("abc123", v.de(STEVE).trello());
    }

    @Test
    void siNoSePuedeGuardarQuedaComoEstaba() throws Exception {
        Path carpeta = dir.resolve("carpeta");
        Files.writeString(carpeta, "un fichero donde iría la carpeta");
        Vinculos v = new Vinculos(carpeta.resolve("vinculos.json"));
        assertFalse(v.vincular(STEVE, "Steve", "abc123"));
        assertNull(v.de(STEVE));
    }
}
