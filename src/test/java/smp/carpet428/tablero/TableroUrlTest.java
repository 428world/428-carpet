package smp.carpet428.tablero;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** "Cambiar tablero": el OP pega la URL del Tablero y el servidor guarda solo su id. */
class TableroUrlTest {
    @Test
    void urlCompletaDeTrello() {
        assertEquals("Ab12Cd34", TableroUrl.boardId("https://trello.com/b/Ab12Cd34/proyecto"));
    }

    @Test
    void urlSinNombreNiProtocolo() {
        assertEquals("Ab12Cd34", TableroUrl.boardId("trello.com/b/Ab12Cd34"));
        assertEquals("Ab12Cd34", TableroUrl.boardId("  https://www.trello.com/b/Ab12Cd34/proyecto?filter=x  "));
    }

    @Test
    void idSuelto() {
        assertEquals("Ab12Cd34", TableroUrl.boardId("Ab12Cd34"));
        assertEquals("5e2d84cbea0164215e0353f4", TableroUrl.boardId("5e2d84cbea0164215e0353f4"));
    }

    @Test
    void loDemasNoEsUnTablero() {
        assertNull(TableroUrl.boardId(null));
        assertNull(TableroUrl.boardId(""));
        assertNull(TableroUrl.boardId("https://trello.com/c/AbCd1234/12-una-tarjeta"));
        assertNull(TableroUrl.boardId("https://example.com/b/Ab12Cd34"));
        assertNull(TableroUrl.boardId("no es un id"));
        assertNull(TableroUrl.boardId("abc"));
    }
}
