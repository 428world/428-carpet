package smp.carpet428.todo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import smp.carpet428.TestDirs;

class TodoListStoreTest {
    @Test
    void quitarPorIndiceSoloAceptaIndicesQueExisten() {
        UUID p = UUID.randomUUID();
        TodoListStore.addNote(p, "a");
        TodoListStore.addNote(p, "b");
        TodoListStore.addNote(p, "c");
        assertFalse(TodoListStore.removeNote(p, -1));
        assertFalse(TodoListStore.removeNote(p, 3));
        assertTrue(TodoListStore.removeNote(p, 1));
        assertEquals(List.of("a", "c"), TodoListStore.getNotes(p));
        assertTrue(TodoListStore.removeNote(p, 0), "la primera nota también se puede borrar");
        assertEquals(List.of("c"), TodoListStore.getNotes(p));
    }

    @Test
    void noSePuedenAnadirMasNotasQueElTope() {
        UUID p = UUID.randomUUID();
        for (int i = 0; i < TodoListStore.MAX_NOTES; i++) assertTrue(TodoListStore.addNote(p, "n" + i));
        assertFalse(TodoListStore.addNote(p, "sobra"), "pasado el tope la nota se rechaza");
        assertEquals(TodoListStore.MAX_NOTES, TodoListStore.getNotes(p).size());
        assertTrue(TodoListStore.removeNote(p, 0));
        assertTrue(TodoListStore.addNote(p, "cabe"), "al borrar una vuelve a haber sitio");
    }

    @AfterEach
    void sinDatosDeOtrosTests() {
        TodoListStore.loadFrom(TestDirs.fresh("todo-vacio").resolve("todo-list.json"));
    }

    @Test
    void lasNotasSobrevivenAUnReinicio() {
        Path file = TestDirs.fresh("todo").resolve("data").resolve("carpet428").resolve("todo-list.json");
        TodoListStore.loadFrom(file);
        assertTrue(Files.exists(file), "en el primer arranque se crea el archivo");
        UUID p = UUID.randomUUID(), q = UUID.randomUUID();
        TodoListStore.addNote(p, "a");
        TodoListStore.addNote(p, "b");
        TodoListStore.addNote(p, "c");
        TodoListStore.removeNote(p, 1);
        TodoListStore.addNote(q, "x");
        TodoListStore.clearNotes(q);

        TodoListStore.loadFrom(file);
        assertEquals(List.of("a", "c"), TodoListStore.getNotes(p));
        assertEquals(List.of(), TodoListStore.getNotes(q), "una lista vaciada no vuelve tras reiniciar");
    }

    @Test
    void unArchivoRotoNoImpideArrancarElServidor() {
        Path file = TestDirs.write(TestDirs.fresh("todo-roto").resolve("todo-list.json"), "{ \"players\": [ esto no es json");
        assertDoesNotThrow(() -> TodoListStore.loadFrom(file));
        assertEquals(List.of(), TodoListStore.getNotes(UUID.randomUUID()));
    }

    @Test
    void alCargarSeIgnoranNotasNulas() {
        UUID p = UUID.randomUUID();
        Path file = TestDirs.write(TestDirs.fresh("todo-nulos").resolve("todo-list.json"),
            "{\"players\":{\"" + p + "\":[\"a\",null,\"b\"],\"\":[\"x\"],\"otro\":null}}");
        TodoListStore.loadFrom(file);
        assertEquals(List.of("a", "b"), TodoListStore.getNotes(p));
    }
}
