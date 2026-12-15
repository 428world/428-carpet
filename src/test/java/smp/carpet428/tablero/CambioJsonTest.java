package smp.carpet428.tablero;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Los cambios que manda el cliente: el servidor solo acepta los que son de su Tablero (ADR 0003). */
class CambioJsonTest {
    private static String raw() throws IOException {
        try (InputStream in = CambioJsonTest.class.getResourceAsStream("/tablero/board.json")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Tablero board() throws IOException {
        return TableroParser.parse(raw());
    }

    @Test
    void idaYVueltaDeLosCambios() throws IOException {
        Tablero t = board();
        Tablero.Miembro ana = t.miembros().stream().filter(m -> m.id().equals("M2")).findFirst().orElseThrow();
        for (Cambio c : new Cambio[] {
            new Cambio.MarcarItem("C2", "I2", true),
            new Cambio.Completar("C2", true),
            new Cambio.Vencer("C2", Instant.parse("2026-12-20T10:00:00Z")),
            new Cambio.Vencer("C2", null),
            new Cambio.Renombrar("C2", "Otro nombre"),
            new Cambio.Describir("C2", ""),
            new Cambio.Archivar("C2"),
            new Cambio.Asignar("C2", ana, true),
            new Cambio.Mover("C2", "L1", 1234.5),
            new Cambio.Crear("L1", "Nueva"),
        }) {
            Cambio back = CambioJson.fromJson(CambioJson.toJson(c), t, "Steve");
            assertEquals(c.method(), back.method(), c.toString());
            assertEquals(c.path(), back.path(), c.toString());
            assertEquals(c.params(), back.params(), c.toString());
        }
    }

    @Test
    void elComentarioLlevaElNickDelante() throws IOException {
        Cambio c = CambioJson.fromJson(CambioJson.toJson(new Cambio.Comentar("C2", "hola", "Otro")), board(), "Steve");
        assertEquals("[Steve] hola", c.params().get("text"), "el nick lo pone el servidor, no el cliente");
    }

    @Test
    void rechazaLoQueNoEsDeEsteTablero() throws IOException {
        Tablero t = board();
        assertThrows(IllegalArgumentException.class, () -> CambioJson.fromJson(CambioJson.toJson(new Cambio.Archivar("CX")), t, "Steve"));
        assertThrows(IllegalArgumentException.class, () -> CambioJson.fromJson(CambioJson.toJson(new Cambio.MarcarItem("C1", "I2", true)), t, "Steve"),
            "el elemento es de otra tarjeta");
        assertThrows(IllegalArgumentException.class, () -> CambioJson.fromJson(CambioJson.toJson(new Cambio.Mover("C2", "LX", 1)), t, "Steve"));
        assertThrows(IllegalArgumentException.class, () -> CambioJson.fromJson(
            CambioJson.toJson(new Cambio.Asignar("C2", new Tablero.Miembro("MX", "X", "X"), true)), t, "Steve"));
        assertThrows(IllegalArgumentException.class, () -> CambioJson.fromJson(CambioJson.toJson(new Cambio.Renombrar("C2", "  ")), t, "Steve"));
        assertThrows(IllegalArgumentException.class, () -> CambioJson.fromJson(CambioJson.toJson(new Cambio.Mover("C2", "L1", -1)), t, "Steve"));
        assertThrows(IllegalArgumentException.class, () -> CambioJson.fromJson(
            CambioJson.toJson(new Cambio.Describir("C2", "x".repeat(CambioJson.MAX_TEXTO + 1))), t, "Steve"));
        assertThrows(IllegalArgumentException.class, () -> CambioJson.fromJson("{\"t\":\"Borrar\",\"tarjeta\":\"C2\"}", t, "Steve"));
        assertThrows(IllegalArgumentException.class, () -> CambioJson.fromJson("no es json", t, "Steve"));
    }

    @Test
    void losComentariosDelServidorSeLeenConElNick() throws IOException {
        Tablero t = TableroParser.parse(raw().replace("Ya está la **ruta** de inicio", "[Steve] Ya está la **ruta** de inicio"));
        Tablero.Comentario c = t.tarjeta("C2").comentarios().get(0);
        assertEquals("Steve", c.autor());
        assertEquals("Ya está la **ruta** de inicio", c.texto());
    }

    @Test
    void elServicioUsaLaCopiaRecienteYLaTiraAlCambiar() throws Exception {
        String raw = raw();
        int[] lecturas = {0};
        java.util.List<Cambio> aplicados = new java.util.ArrayList<>();
        long[] ahora = {0};
        TableroServicio s = new TableroServicio(new TableroServicio.Trello() {
            @Override public String fetchRaw(String boardId) { lecturas[0]++; return raw; }
            @Override public void apply(Cambio cambio) { aplicados.add(cambio); }
            @Override public String idBoard(String tipo, String id) { return id.equals("C3") ? "OTRO" : "5f0a1b2c3d4e5f6a7b8c9d0e"; }
        }, Runnable::run, () -> ahora[0]);

        s.leer("B").get();
        s.leer("B").get();
        assertEquals(1, lecturas[0], "dos jugadores seguidos comparten la lectura");
        ahora[0] = TableroServicio.FRESCO_MS;
        s.leer("B").get();
        assertEquals(2, lecturas[0], "pasado el tiempo se relee");

        s.cambiar("B", CambioJson.toJson(new Cambio.Archivar("C2")), "Steve").get();
        assertEquals(1, aplicados.size());
        s.leer("B").get();
        assertEquals(3, lecturas[0], "tras un cambio se relee para verlo");

        var fallo = s.cambiar("B", CambioJson.toJson(new Cambio.Archivar("CX")), "Steve");
        assertThrows(java.util.concurrent.ExecutionException.class, fallo::get);
        assertEquals(1, aplicados.size(), "lo que no es del Tablero no llega a Trello");

        var movida = s.cambiar("B", CambioJson.toJson(new Cambio.Archivar("C3")), "Steve");
        assertThrows(java.util.concurrent.ExecutionException.class, movida::get);
        assertEquals(1, aplicados.size(), "una tarjeta que se fue a otro tablero no se toca");
    }

    @Test
    void elServicioNoInsisteTrasUnFallo() {
        int[] lecturas = {0};
        long[] ahora = {0};
        TableroServicio s = new TableroServicio(new TableroServicio.Trello() {
            @Override public String fetchRaw(String boardId) throws TrelloException { lecturas[0]++; throw new TrelloException(TrelloException.Kind.FALLO, "429"); }
            @Override public void apply(Cambio cambio) { }
            @Override public String idBoard(String tipo, String id) { return ""; }
        }, Runnable::run, () -> ahora[0]);
        assertThrows(java.util.concurrent.ExecutionException.class, () -> s.leer("B").get());
        assertThrows(java.util.concurrent.ExecutionException.class, () -> s.leer("B").get());
        assertEquals(1, lecturas[0], "el fallo se recuerda un rato");
        ahora[0] = TableroServicio.FALLO_MS;
        assertThrows(java.util.concurrent.ExecutionException.class, () -> s.leer("B").get());
        assertEquals(2, lecturas[0], "pasado el rato se vuelve a probar");
    }
}
