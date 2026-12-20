package smp.carpet428.config;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** El secreto de la Identidad del servidor: si cambia, todos los jugadores empiezan con un Mapa nuevo. */
class Carpet428ConfigTest {
    @TempDir Path dir;
    private Path config;

    @BeforeEach
    void ruta() { config = dir.resolve("carpet428.json"); }

    @AfterEach
    void dejarLaConfigComoEstaba() throws IOException {
        // La config es global: que los demás tests no hereden lo de este.
        Files.deleteIfExists(config);
        Carpet428Config.loadFrom(config);
    }

    private String arrancar() {
        Carpet428Config.loadFrom(config);
        return Carpet428Config.getServerIdentitySecret();
    }

    @Test
    void elSecretoSeGeneraEnElPrimerArranqueYSeConserva() {
        String secreto = arrancar();
        assertFalse(secreto.isBlank());
        assertEquals(secreto, arrancar());
    }

    @Test
    void dosServidoresNuevosTienenSecretosDistintos() throws IOException {
        String primero = arrancar();
        Files.delete(config);
        assertNotEquals(primero, arrancar());
    }

    @Test
    void alActualizarElModSeAnadeElSecretoSinTocarLoDemas() throws IOException {
        Files.writeString(config, "{\"mapMaxRequests\": 5, \"trelloApiKey\": \"k\", \"trelloToken\": \"t\", \"tableroBoardId\": \"b\"}");
        String secreto = arrancar();
        assertFalse(secreto.isBlank());
        assertEquals(secreto, arrancar());
        assertEquals(5, Carpet428Config.getMapMaxRequests());
        assertEquals("t", Carpet428Config.getTrelloToken());
    }

    @Test
    void unSecretoVacioSeGeneraDeNuevo() throws IOException {
        Files.writeString(config, "{\"serverIdentitySecret\": \"  \"}");
        String secreto = arrancar();
        assertFalse(secreto.isBlank());
        assertEquals(secreto, arrancar());
    }

    @Test
    void cambiarOtraOpcionConservaElSecreto() {
        String secreto = arrancar();
        Carpet428Config.setMapMaxRequests(12);
        assertEquals(secreto, arrancar());
    }

    @Test
    void siLaConfigNoSePuedeLeerNoHaySecretoYElArchivoSeQuedaComoEstaba() throws IOException {
        arrancar();
        for (String roto : new String[] {"{\"serverIdentitySecret\": \"abc\", ", "", "[]"}) {
            Files.writeString(config, roto);
            assertEquals("", arrancar(), roto);
            // Ni siquiera al cambiar después otra opción: se perdería el secreto que el admin aún puede recuperar.
            Carpet428Config.setMapMaxRequests(12);
            assertEquals(roto, Files.readString(config));
        }
    }

    @Test
    void alArreglarLaConfigVuelveElMismoSecreto() throws IOException {
        String secreto = arrancar(), buena = Files.readString(config);
        Files.writeString(config, buena.substring(0, buena.length() / 2));
        arrancar();
        Files.writeString(config, buena);
        assertEquals(secreto, arrancar());
    }

    @Test
    void siElSecretoNoSePuedeGuardarNoSeUsa() throws IOException {
        // Cambiaría en cada arranque. Un archivo donde debería ir la carpeta impide escribir en cualquier sistema.
        Path archivo = Files.writeString(dir.resolve("archivo"), "");
        Carpet428Config.loadFrom(archivo.resolve("carpet428.json"));
        assertEquals("", Carpet428Config.getServerIdentitySecret());
    }
}
