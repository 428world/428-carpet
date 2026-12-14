package smp.carpet428.tablero;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Los cambios que el jugador hace en el Tablero: la petición a Trello y cómo se ve al momento. */
class CambioTest {
    private static Tablero board() throws IOException {
        try (InputStream in = CambioTest.class.getResourceAsStream("/tablero/board.json")) {
            return TableroParser.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static Tablero.Tarjeta card(Tablero t, String id) {
        return t.listas().stream().flatMap(l -> l.tarjetas().stream()).filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    private static List<String> ids(Tablero t, String lista) {
        return t.listas().stream().filter(l -> l.id().equals(lista)).findFirst().orElseThrow().tarjetas().stream().map(Tablero.Tarjeta::id).toList();
    }

    @Test
    void marcarUnElementoDeChecklist() throws IOException {
        Cambio c = new Cambio.MarcarItem("C2", "I2", true);
        assertEquals("PUT", c.method());
        assertEquals("/cards/C2/checkItem/I2", c.path());
        assertEquals(Map.of("state", "complete"), c.params());
        Tablero.Checklist k = card(c.aplicarA(board()), "C2").checklists().get(0);
        assertEquals(2, k.hechos(), "se ve marcado sin esperar a Trello");
        assertEquals(Map.of("state", "incomplete"), new Cambio.MarcarItem("C2", "I1", false).params());
    }

    @Test
    void moverDentroDeLaListaQuedaEntreSusVecinas() throws IOException {
        Tablero t = board();
        assertEquals(List.of("C2", "C3"), ids(t, "L3"));
        Cambio.Mover c = Cambio.Mover.a(t, "C3", "L3", 0);
        assertEquals("/cards/C3", c.path());
        assertEquals(Map.of("idList", "L3", "pos", "8192"), c.params(), "a mitad entre el principio y la primera");
        assertEquals(List.of("C3", "C2"), ids(c.aplicarA(t), "L3"));
    }

    @Test
    void moverAOtraListaAlFinal() throws IOException {
        Tablero t = board();
        Cambio.Mover c = Cambio.Mover.a(t, "C2", "L1", 99);
        assertEquals(Map.of("idList", "L1", "pos", "131072"), c.params());
        Tablero after = c.aplicarA(t);
        assertEquals("L1", after.listaDe("C2").id());
        assertEquals("C2", after.listas().stream().filter(l -> l.id().equals("L1")).findFirst().orElseThrow().tarjetas().getLast().id());
        assertEquals(t.listas().stream().mapToInt(l -> l.tarjetas().size()).sum(),
            after.listas().stream().mapToInt(l -> l.tarjetas().size()).sum(), "no se duplica ni se pierde");
    }

    @Test
    void moverEntreDosTarjetasDeOtraLista() throws IOException {
        Tablero t = board();
        Cambio.Mover c = Cambio.Mover.a(t, "C1", "L3", 1);
        assertEquals(24576, c.pos());
        assertEquals(List.of("C2", "C1", "C3"), ids(c.aplicarA(t), "L3"));
    }

    @Test
    void moverAUnaListaQueNoEstaNoCambiaNada() throws IOException {
        Tablero t = board();
        assertEquals(t, new Cambio.Mover("C2", "NOEXISTE", 1).aplicarA(t));
    }

    @Test
    void etiquetasDelTableroSePonenYSeQuitan() throws IOException {
        Tablero t = board();
        Tablero.Etiqueta bloqueada = t.etiquetas().stream().filter(l -> l.id().equals("lb4")).findFirst().orElseThrow();
        Cambio poner = new Cambio.Etiquetar("C2", bloqueada, true);
        assertEquals("POST", poner.method());
        assertEquals("/cards/C2/idLabels", poner.path());
        assertEquals(Map.of("value", "lb4"), poner.params());
        assertTrue(card(poner.aplicarA(t), "C2").etiquetas().contains(bloqueada));
        Cambio quitar = new Cambio.Etiquetar("C2", new Tablero.Etiqueta("lb1", "Urgencia Alta", "red"), false);
        assertEquals("DELETE", quitar.method());
        assertEquals("/cards/C2/idLabels/lb1", quitar.path());
        assertEquals(List.of("lb2"), card(quitar.aplicarA(t), "C2").etiquetas().stream().map(Tablero.Etiqueta::id).toList());
    }

    @Test
    void vencimientoSePoneYSeQuita() throws IOException {
        Tablero t = board();
        Instant d = Instant.parse("2027-01-05T18:00:00Z");
        Cambio poner = new Cambio.Vencer("C2", d);
        assertEquals(Map.of("due", "2027-01-05T18:00:00Z"), poner.params());
        assertEquals(d, card(poner.aplicarA(t), "C2").due());
        Cambio quitar = new Cambio.Vencer("C1", null);
        assertTrue(quitar.params().containsKey("due"));
        assertNull(quitar.params().get("due"), "Trello quita la fecha con due: null");
        Tablero.Tarjeta sin = card(quitar.aplicarA(t), "C1");
        assertNull(sin.due());
        assertFalse(sin.dueComplete());
    }

    @Test
    void archivarLaQuitaDelTablero() throws IOException {
        Tablero t = board();
        Cambio c = new Cambio.Archivar("C2");
        assertEquals(Map.of("closed", "true"), c.params());
        assertNull(c.aplicarA(t).tarjeta("C2"));
    }

    @Test
    void nuevoElementoYDescripcion() throws IOException {
        Tablero t = board();
        Cambio item = new Cambio.NuevoItem("C2", "K1", "Probar");
        assertEquals("/checklists/K1/checkItems", item.path());
        assertEquals("Probar", card(item.aplicarA(t), "C2").checklists().get(0).items().getLast().name());
        assertEquals("nueva", card(new Cambio.Describir("C2", "nueva").aplicarA(t), "C2").desc());
    }

    @Test
    void nuevaChecklistVaAlFinalYVacia() throws IOException {
        Tablero t = board();
        Cambio k = new Cambio.NuevaChecklist("C2", "Pasos");
        assertEquals("POST", k.method());
        assertEquals("/cards/C2/checklists", k.path());
        assertEquals("Pasos", k.params().get("name"));
        Tablero.Checklist ultima = card(k.aplicarA(t), "C2").checklists().getLast();
        assertEquals("Pasos", ultima.name());
        assertTrue(ultima.items().isEmpty());
        assertEquals(card(t, "C2").checklists().size() + 1, card(k.aplicarA(t), "C2").checklists().size());
    }

    @Test
    void completarRenombrarYComentar() throws IOException {
        Tablero t = board();
        assertTrue(card(new Cambio.Completar("C2", true).aplicarA(t), "C2").dueComplete());
        assertEquals(Map.of("dueComplete", "true"), new Cambio.Completar("C2", true).params());
        assertEquals("Nuevo", card(new Cambio.Renombrar("C2", "Nuevo").aplicarA(t), "C2").name());
        Cambio com = new Cambio.Comentar("C2", "hola", "Ronambulo");
        assertEquals("POST", com.method());
        assertEquals("/cards/C2/actions/comments", com.path());
        assertEquals(Map.of("text", "hola"), com.params());
        assertEquals("hola", card(com.aplicarA(t), "C2").comentarios().get(0).texto(), "el comentario nuevo va el primero");
    }

    @Test
    void unirseYSalirDeLaTarjeta() throws IOException {
        Tablero t = board();
        Tablero.Miembro yo = new Tablero.Miembro("M9", "Y", "Yo");
        Cambio unirse = new Cambio.Asignar("C2", yo, true);
        assertEquals("/cards/C2/idMembers", unirse.path());
        assertEquals(Map.of("value", "M9"), unirse.params());
        assertTrue(card(unirse.aplicarA(t), "C2").miembros().contains(yo));
        Cambio salir = new Cambio.Asignar("C2", new Tablero.Miembro("M1", "R", "Ronambulo"), false);
        assertEquals("DELETE", salir.method());
        assertEquals("/cards/C2/idMembers/M1", salir.path());
        assertEquals(List.of("M2"), card(salir.aplicarA(t), "C2").miembros().stream().map(Tablero.Miembro::id).toList());
    }

    @Test
    void crearVaAlFinalYSeVeAlReleer() throws IOException {
        Tablero t = board();
        Cambio c = new Cambio.Crear("L1", "Nueva");
        assertEquals("/cards", c.path());
        assertEquals(Map.of("idList", "L1", "name", "Nueva", "pos", "bottom"), c.params());
        assertSame(t, c.aplicarA(t));
    }

    @Test
    void unIdRaroNoLlegaALaRuta() {
        assertThrows(IllegalArgumentException.class, () -> new Cambio.Renombrar("../members/me", "x").path());
        assertThrows(IllegalArgumentException.class, () -> new Cambio.Mover("C2", "L1?x=1", 1).params());
    }
}
