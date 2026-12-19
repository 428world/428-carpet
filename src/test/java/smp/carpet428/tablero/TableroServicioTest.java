package smp.carpet428.tablero;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** El servidor lee el Tablero para quien no ha iniciado sesión (ADR 0004). */
class TableroServicioTest {
    private static String raw() throws IOException {
        try (InputStream in = TableroServicioTest.class.getResourceAsStream("/tablero/board.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void losComentariosDelServidorSeLeenConElNick() throws IOException {
        Tablero t = TableroParser.parse(raw().replace("Ya está la **ruta** de inicio", "[Steve] Ya está la **ruta** de inicio"));
        Tablero.Comentario c = t.tarjeta("C2").comentarios().get(0);
        assertEquals("Steve", c.autor());
        assertEquals("Ya está la **ruta** de inicio", c.texto());
    }

    @Test
    void elServicioUsaLaCopiaReciente() throws Exception {
        String raw = raw();
        int[] lecturas = {0};
        long[] ahora = {0};
        TableroServicio s = new TableroServicio(new TableroServicio.Trello() {
            @Override public String fetchRaw(String boardId) { lecturas[0]++; return raw; }
        }, Runnable::run, () -> ahora[0]);

        s.leer("B").get();
        s.leer("B").get();
        assertEquals(1, lecturas[0], "dos jugadores seguidos comparten la lectura");
        ahora[0] = TableroServicio.FRESCO_MS;
        s.leer("B").get();
        assertEquals(2, lecturas[0], "pasado el tiempo se relee");
    }

    @Test
    void elServicioNoInsisteTrasUnFallo() {
        int[] lecturas = {0};
        long[] ahora = {0};
        TableroServicio s = new TableroServicio(new TableroServicio.Trello() {
            @Override public String fetchRaw(String boardId) throws TrelloException { lecturas[0]++; throw new TrelloException(TrelloException.Kind.FALLO, "429"); }
        }, Runnable::run, () -> ahora[0]);
        assertThrows(java.util.concurrent.ExecutionException.class, () -> s.leer("B").get());
        assertThrows(java.util.concurrent.ExecutionException.class, () -> s.leer("B").get());
        assertEquals(1, lecturas[0], "el fallo se recuerda un rato");
        ahora[0] = TableroServicio.FALLO_MS;
        assertThrows(java.util.concurrent.ExecutionException.class, () -> s.leer("B").get());
        assertEquals(2, lecturas[0], "pasado el rato se vuelve a probar");
    }
}
