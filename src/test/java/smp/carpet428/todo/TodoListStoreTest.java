package smp.carpet428.todo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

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
    }
}
