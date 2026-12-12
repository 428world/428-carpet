package smp.carpet428.todo;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TodoListStoreTest {
    @Test
    void cadaJugadorTieneSuPropiaListaEnOrden() {
        UUID ana = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        TodoListStore.addNote(ana, "minar cuarzo");
        TodoListStore.addNote(ana, "hacer cohetes");
        TodoListStore.addNote(bob, "regar");
        assertEquals(List.of("minar cuarzo", "hacer cohetes"), TodoListStore.getNotes(ana));
        assertEquals(List.of("regar"), TodoListStore.getNotes(bob));
    }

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

    @Test
    void unJugadorSinNotasDevuelveListaVacia() {
        UUID p = UUID.randomUUID();
        assertTrue(TodoListStore.getNotes(p).isEmpty());
        assertFalse(TodoListStore.removeNote(p, 0));
        TodoListStore.addNote(p, "x");
        TodoListStore.removeNote(p, 0);
        assertTrue(TodoListStore.getNotes(p).isEmpty());
    }

    @Test
    void limpiarBorraSoloLasDeEseJugador() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        TodoListStore.addNote(a, "1");
        TodoListStore.addNote(b, "2");
        TodoListStore.clearNotes(a);
        assertTrue(TodoListStore.getNotes(a).isEmpty());
        assertEquals(List.of("2"), TodoListStore.getNotes(b));
    }

    @Test
    void laListaDevueltaNoSePuedeModificarDesdeFuera() {
        UUID p = UUID.randomUUID();
        TodoListStore.addNote(p, "x");
        assertThrows(UnsupportedOperationException.class, () -> TodoListStore.getNotes(p).add("y"));
    }
}
