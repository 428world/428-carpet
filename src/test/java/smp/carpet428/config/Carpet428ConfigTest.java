package smp.carpet428.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.stream.Stream;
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

    // ---------- Guardar sin perder lo que había ----------

    private List<String> archivos() throws IOException {
        try (Stream<Path> s = Files.list(dir)) { return s.map(f -> f.getFileName().toString()).filter(n -> !n.endsWith(".csv")).sorted().toList(); }
    }

    /** Una carpeta con algo dentro en el sitio de la config: se puede escribir a su lado, pero no ponerse en su lugar. */
    private Path impedirGuardar() throws IOException {
        Files.delete(config);
        return Files.createFile(Files.createDirectory(config).resolve("estorbo"));
    }

    @Test
    void alGuardarElArchivoSeCambiaEnteroSinReescribirElAnterior() throws IOException {
        arrancar();
        String antes = Files.readString(config);
        // El enlace sigue siendo el archivo anterior: si se truncara al guardar, un corte lo dejaría a medias.
        Path anterior = Files.createLink(dir.resolve("anterior"), config);
        Carpet428Config.setMapMaxRequests(12);
        assertEquals(antes, Files.readString(anterior));
        assertNotEquals(antes, Files.readString(config));
        assertEquals(List.of("anterior", "carpet428.json"), archivos());
    }

    @Test
    void siNoSePuedeGuardarNoQuedaUnaCopiaConElSecreto() throws IOException {
        arrancar();
        Path estorbo = impedirGuardar();
        Carpet428Config.setMapMaxRequests(12);
        assertEquals(List.of("carpet428.json"), archivos());
        Files.delete(estorbo);
    }

    @Test
    void siLaConfigEsUnEnlaceSeGuardaEnSuDestino() throws IOException {
        Path destino = Files.createDirectory(dir.resolve("compartida")).resolve("real.json");
        try { Files.createSymbolicLink(config, Path.of("compartida", "real.json")); }
        catch (IOException | UnsupportedOperationException e) { assumeTrue(false, "Aquí no se pueden crear enlaces"); }
        String secreto = arrancar(); // El destino aún no existe.
        assertFalse(secreto.isBlank());
        Carpet428Config.setMapMaxRequests(12);
        assertTrue(Files.isSymbolicLink(config));
        assertTrue(Files.readString(destino).contains(secreto));
        assertTrue(Files.readString(destino).contains("\"mapMaxRequests\": 12"));
    }

    @Test
    void guardarConservaLosPermisosDelArchivo() throws IOException {
        assumeTrue(Files.getFileStore(dir).supportsFileAttributeView("posix"));
        arrancar();
        for (String permisos : new String[] {"rw-------", "rw-r-----", "rw-r--r--"}) {
            Files.setPosixFilePermissions(config, PosixFilePermissions.fromString(permisos));
            Carpet428Config.setMapMaxRequests(12);
            assertEquals(permisos, PosixFilePermissions.toString(Files.getPosixFilePermissions(config)));
        }
    }

    // ---------- Áreas ----------

    private static final AllowedGenerationArea CASA = new AllowedGenerationArea("Casa", "minecraft:overworld", 0, 0, 1, 1);

    @Test
    void siLaConfigNoSePuedeLeerLasAreasNoCambianNiSeVacianSusSelecciones() throws IOException {
        arrancar();
        assertTrue(Carpet428Config.addAllowedGenerationArea(CASA));
        Path seleccion = dir.resolve("ExplorerManagerOverworldSelection.csv");
        String antes = Files.readString(seleccion);
        assertFalse(antes.isBlank());
        Files.writeString(config, "{");
        arrancar();
        Carpet428Config.setMapMaxRequests(12);
        assertEquals(antes, Files.readString(seleccion));
        assertFalse(Carpet428Config.addAllowedGenerationArea(CASA));
        assertEquals(List.of(), Carpet428Config.getAllowedGenerationAreas());
        assertEquals(antes, Files.readString(seleccion));
    }

    @Test
    void unCambioDeAreasQueNoSePuedeGuardarNoSeHace() throws IOException {
        arrancar();
        assertTrue(Carpet428Config.addAllowedGenerationArea(CASA));
        Path estorbo = impedirGuardar();
        AllowedGenerationArea otra = new AllowedGenerationArea("Granja", "minecraft:overworld", 5, 5, 6, 6);
        assertFalse(Carpet428Config.addAllowedGenerationArea(otra));
        assertFalse(Carpet428Config.replaceAllowedGenerationArea("Casa", otra));
        assertNull(Carpet428Config.removeAllowedGenerationAreaByName("Casa"));
        assertEquals(List.of(CASA), Carpet428Config.getAllowedGenerationAreas());
        Files.delete(estorbo);
    }

    @Test
    void unAreaMalEscritaCuentaComoConfigQueNoSePuedeLeer() throws IOException {
        for (String area : new String[] {
            "{\"minChunkX\": 0, \"minChunkZ\": 0, \"maxChunkX\": 1, \"maxChunkZ\": 1}",
            "{\"name\": null, \"minChunkX\": 0, \"minChunkZ\": 0, \"maxChunkX\": 1, \"maxChunkZ\": 1}",
            "{\"name\": \"Casa\"}",
            "{\"name\": \"Casa\", \"minChunkX\": 0}",
            "{\"name\": \"Casa\", \"centerX\": \"aquí\", \"centerZ\": 0}",
            "\"Casa\""}) {
            String roto = "{\"allowedGenerationAreas\": [" + area + "], \"serverIdentitySecret\": \"abc\"}";
            Files.writeString(config, roto);
            assertEquals("", arrancar(), area);
            Carpet428Config.setMapMaxRequests(12);
            assertEquals(roto, Files.readString(config));
        }
    }
}
