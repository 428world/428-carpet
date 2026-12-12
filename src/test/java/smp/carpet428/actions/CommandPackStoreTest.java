package smp.carpet428.actions;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import smp.carpet428.TestDirs;

/**
 * El editor de paquetes de comandos manda el catálogo entero desde el cliente: el servidor solo debe aceptarlo
 * si es válido y, si no lo es, quedarse con el que tenía.
 */
class CommandPackStoreTest {
    @BeforeEach
    void vaciar() {
        assertTrue(CommandPackStore.replace("[]"));
    }

    private static String pack(String name, String commands) {
        return "{\"name\":\"" + name + "\",\"commands\":[" + commands + "]}";
    }

    private static String cmd(String value) { return "{\"type\":\"COMMAND\",\"value\":\"" + value + "\"}"; }
    private static String wait(String value) { return "{\"type\":\"WAIT\",\"value\":\"" + value + "\"}"; }

    @Test
    void aceptaUnPaqueteValidoYLimpiaEspacios() {
        assertTrue(CommandPackStore.replace("[" + pack("  Granja  ", cmd(" /say hola ") + "," + wait("05")) + "]"));
        CommandPack p = CommandPackStore.all().get(0);
        assertEquals("Granja", p.name);
        assertEquals("/say hola", p.commands.get(0).value);
        assertEquals("5", p.commands.get(1).value, "las esperas se guardan como número normalizado");
        assertDoesNotThrow(() -> UUID.fromString(p.id));
    }

    @Test
    void seBuscaPorNombreSinImportarMayusculasNiEspacios() {
        CommandPackStore.replace("[" + pack("Granja Hierro", cmd("/say a")) + "]");
        assertNotNull(CommandPackStore.getByExactName("  granja hierro "));
        assertNull(CommandPackStore.getByExactName("granja"));
        assertNull(CommandPackStore.getByExactName(null));
    }

    @Test
    void unCatalogoInvalidoNoSustituyeAlQueHabia() {
        CommandPackStore.replace("[" + pack("Bueno", cmd("/say a")) + "]");
        assertFalse(CommandPackStore.replace("[" + pack("Malo", cmd("   ")) + "]"), "comando vacío");
        assertEquals(1, CommandPackStore.all().size());
        assertEquals("Bueno", CommandPackStore.all().get(0).name);
    }

    @Test
    void rechazaNombresDuplicadosAunqueCambienMayusculas() {
        assertFalse(CommandPackStore.replace("[" + pack("Granja", cmd("/a")) + "," + pack("GRANJA", cmd("/b")) + "]"));
    }

    @Test
    void rechazaNombreVacio() {
        assertFalse(CommandPackStore.replace("[" + pack("   ", cmd("/a")) + "]"));
    }

    @Test
    void lasEsperasVanDeCeroAUnaHora() {
        assertTrue(CommandPackStore.replace("[" + pack("A", wait("0") + "," + wait("3600")) + "]"));
        assertFalse(CommandPackStore.replace("[" + pack("A", wait("3601")) + "]"));
        assertFalse(CommandPackStore.replace("[" + pack("A", wait("-1")) + "]"));
        assertFalse(CommandPackStore.replace("[" + pack("A", wait("diez")) + "]"));
    }

    @Test
    void limitaElTamanoDelCatalogo() {
        StringBuilder many = new StringBuilder("[");
        for (int i = 0; i < 65; i++) many.append(i > 0 ? "," : "").append(pack("P" + i, cmd("/a")));
        assertFalse(CommandPackStore.replace(many.append("]").toString()), "más de 64 paquetes");

        StringBuilder steps = new StringBuilder();
        for (int i = 0; i < 129; i++) steps.append(i > 0 ? "," : "").append(cmd("/a"));
        assertFalse(CommandPackStore.replace("[" + pack("Largo", steps.toString()) + "]"), "más de 128 pasos");

        assertFalse(CommandPackStore.replace("[" + pack("X".repeat(81), cmd("/a")) + "]"), "nombre de más de 80");
    }

    @Test
    void rechazaJsonRoto() {
        assertFalse(CommandPackStore.replace("null"));
        assertFalse(CommandPackStore.replace("{no es json"));
        assertFalse(CommandPackStore.replace("[null]"));
    }

    @Test
    void idsInvalidosODuplicadosSeRegeneran() {
        String id = UUID.randomUUID().toString();
        String json = "[{\"id\":\"" + id + "\",\"name\":\"A\",\"commands\":[" + cmd("/a") + "]},"
            + "{\"id\":\"" + id + "\",\"name\":\"B\",\"commands\":[" + cmd("/b") + "]},"
            + "{\"id\":\"no-uuid\",\"name\":\"C\",\"commands\":[" + cmd("/c") + "]}]";
        assertTrue(CommandPackStore.replace(json));
        var all = CommandPackStore.all();
        assertEquals(id, all.get(0).id);
        assertNotEquals(id, all.get(1).id);
        assertDoesNotThrow(() -> UUID.fromString(all.get(2).id));
    }

    @Test
    void migraElFormatoAntiguoDeAcciones() {
        String json = "[{\"name\":\"Viejo\",\"actions\":[{\"steps\":[" + cmd("/uno") + "]},{\"steps\":[" + cmd("/dos") + "]}]}]";
        assertTrue(CommandPackStore.replace(json));
        CommandPack p = CommandPackStore.all().get(0);
        assertEquals(2, p.commands.size());
        assertEquals("/dos", p.commands.get(1).value);
        assertTrue(p.actions.isEmpty(), "el anidamiento antiguo no se vuelve a guardar");
    }

    @Test
    void laUltimaEjecucionLaDecideElServidor() {
        CommandPackStore.replace("[" + pack("A", cmd("/a")) + "]");
        CommandPack p = CommandPackStore.all().get(0);
        CommandPackStore.markRun(p, "Steve");
        long run = p.lastRun;
        assertTrue(run > 0);

        String forged = "[{\"id\":\"" + p.id + "\",\"name\":\"A\",\"lastRun\":1,\"lastBy\":\"Hacker\",\"commands\":[" + cmd("/a") + "]},"
            + "{\"name\":\"Nuevo\",\"lastRun\":99,\"lastBy\":\"Hacker\",\"commands\":[" + cmd("/b") + "]}]";
        assertTrue(CommandPackStore.replace(forged));
        assertEquals(run, CommandPackStore.get(p.id).lastRun);
        assertEquals("Steve", CommandPackStore.get(p.id).lastBy);
        CommandPack nuevo = CommandPackStore.getByExactName("Nuevo");
        assertEquals(0, nuevo.lastRun);
        assertEquals("", nuevo.lastBy);
    }

    @Test
    void losPaquetesSobrevivenAUnReinicio() {
        Path file = TestDirs.fresh("packs").resolve("carpet428_command_packs.json");
        CommandPackStore.loadFrom(file);
        assertTrue(CommandPackStore.replace("[" + pack("Granja", cmd("/say a") + "," + wait("3")) + "]"));
        String id = CommandPackStore.all().get(0).id;

        CommandPackStore.loadFrom(file);
        assertEquals(1, CommandPackStore.all().size());
        CommandPack back = CommandPackStore.all().get(0);
        assertEquals("Granja", back.name);
        assertEquals(id, back.id, "el id no cambia al reiniciar");
        assertEquals("/say a", back.commands.get(0).value);
        assertEquals("3", back.commands.get(1).value);
    }

    @Test
    void unArchivoRotoNoImpideArrancarElServidor() {
        Path file = TestDirs.write(TestDirs.fresh("packs-roto").resolve("carpet428_command_packs.json"), "[{\"name\": ");
        assertDoesNotThrow(() -> CommandPackStore.loadFrom(file));
        assertTrue(CommandPackStore.all().isEmpty());
    }

    @Test
    void unArchivoAntiguoConNombresRepetidosNoPierdeLosPaquetes() {
        Path file = TestDirs.write(TestDirs.fresh("packs-repetidos").resolve("carpet428_command_packs.json"),
            "[" + pack("Granja", cmd("/say a")) + "," + pack("granja", cmd("/say b")) + "]");
        CommandPackStore.loadFrom(file);
        assertEquals(2, CommandPackStore.all().size());
        assertEquals("/say a", CommandPackStore.getByExactName("Granja").commands.get(0).value);
        assertEquals("/say b", CommandPackStore.getByExactName("granja (2)").commands.get(0).value);
    }
}
