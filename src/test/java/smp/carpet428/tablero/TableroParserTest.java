package smp.carpet428.tablero;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * El Tablero tal como lo devuelve GET /1/boards/{id} con listas, tarjetas, miembros y checklists.
 * board.json sigue la forma documentada de la API de Trello.
 */
class TableroParserTest {
    private static Tablero board() throws IOException {
        try (InputStream in = TableroParserTest.class.getResourceAsStream("/tablero/board.json")) {
            return TableroParser.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void listasEnElOrdenDeTrelloSinArchivadas() throws IOException {
        Tablero t = board();
        assertEquals("Proyecto", t.name());
        assertEquals(List.of("Lista de tareas", "En proceso", "Hecho"), t.listas().stream().map(Tablero.Lista::name).toList());
    }

    @Test
    void tarjetasDeCadaListaEnOrdenSinArchivadas() throws IOException {
        Tablero t = board();
        assertEquals(List.of("Unificar estilo"), t.listas().get(0).tarjetas().stream().map(Tablero.Tarjeta::name).toList());
        assertTrue(t.listas().get(1).tarjetas().isEmpty(), "una Lista vacía se enseña igual");
        assertEquals(List.of("Migrar a NEXT", "Componentes proyectos"), t.listas().get(2).tarjetas().stream().map(Tablero.Tarjeta::name).toList());
    }

    @Test
    void etiquetasYMiembrosDelTableroYPosiciones() throws IOException {
        Tablero t = board();
        assertEquals(List.of("lb1", "lb2", "lb3", "lb4"), t.etiquetas().stream().map(Tablero.Etiqueta::id).toList());
        assertEquals(List.of("M1", "M2"), t.miembros().stream().map(Tablero.Miembro::id).toList());
        assertEquals(16384, t.tarjeta("C2").pos());
        assertEquals("L3", t.listaDe("C3").id());
    }

    @Test
    void tarjetaConEtiquetasVencimientoYMiembros() throws IOException {
        Tablero.Tarjeta c = board().listas().get(2).tarjetas().get(0);
        assertEquals(List.of(new Tablero.Etiqueta("lb1", "Urgencia Alta", "red"), new Tablero.Etiqueta("lb2", "", "green")), c.etiquetas());
        assertEquals(java.time.Instant.parse("2026-12-20T17:00:00Z"), c.due());
        assertFalse(c.dueComplete());
        assertEquals(List.of(new Tablero.Miembro("M1", "R", "Ronambulo"), new Tablero.Miembro("M2", "AP", "Ana Pérez")), c.miembros(),
            "miembros de la tarjeta, en su orden");
        assertEquals("Pasar el **front** a Next.\n\n- rutas\n- datos", c.desc());
    }

    @Test
    void checklistsConSusElementosEnOrden() throws IOException {
        Tablero.Tarjeta c = board().listas().get(2).tarjetas().get(0);
        assertEquals(List.of(new Tablero.Checklist("K1", "Pasos", List.of(
            new Tablero.Item("I1", "Crear rutas", true, null, null),
            new Tablero.Item("I2", "Mover datos", false, java.time.Instant.parse("2026-12-18T12:00:00Z"), "Ana Pérez")))), c.checklists());
        assertEquals(1, c.checklists().get(0).hechos());
    }

    @Test
    void tarjetaSinColorNiMiembrosConocidosNiVencimiento() throws IOException {
        Tablero t = board();
        Tablero.Tarjeta hecha = t.listas().get(0).tarjetas().get(0);
        assertEquals(List.of(new Tablero.Etiqueta("lb3", "Diseño", null)), hecha.etiquetas());
        assertTrue(hecha.dueComplete());
        assertEquals(List.of(), hecha.miembros(), "un miembro que ya no está en el Tablero no se enseña");
        Tablero.Tarjeta sinFecha = t.listas().get(2).tarjetas().get(1);
        assertNull(sinFecha.due());
        assertEquals(List.of(), sinFecha.checklists());
    }

    @Test
    void enlaceDelTableroYDeCadaTarjeta() throws IOException {
        Tablero t = board();
        assertEquals("https://trello.com/b/Ab12Cd34/proyecto", t.url());
        Tablero.Tarjeta c = t.listas().get(2).tarjetas().get(0);
        assertEquals("https://trello.com/c/C2", c.url());
    }

    @Test
    void fechasDeInicioYUltimaActividadYPortada() throws IOException {
        Tablero t = board();
        Tablero.Tarjeta c = t.listas().get(2).tarjetas().get(0);
        assertEquals(java.time.Instant.parse("2026-12-10T00:00:00Z"), c.start());
        assertEquals(java.time.Instant.parse("2026-12-12T18:30:00Z"), c.actividad());
        assertEquals("sky", c.portada());
        Tablero.Tarjeta sin = t.listas().get(2).tarjetas().get(1);
        assertNull(sin.start());
        assertNull(sin.portada(), "sin color de portada no hay portada");
    }

    @Test
    void adjuntosEnOrden() throws IOException {
        Tablero.Tarjeta c = board().listas().get(2).tarjetas().get(0);
        assertEquals(List.of(
            new Tablero.Adjunto("Figma", "https://www.figma.com/file/abc", java.time.Instant.parse("2026-12-10T10:00:00Z")),
            new Tablero.Adjunto("diseño.png", "https://trello.com/1/cards/C2/attachments/A2/download/diseno.png", java.time.Instant.parse("2026-12-11T10:00:00Z"))),
            c.adjuntos());
    }

    @Test
    void camposPersonalizadosEnElOrdenDelTablero() throws IOException {
        Tablero.Tarjeta c = board().listas().get(2).tarjetas().get(0);
        assertEquals(List.of(
            new Tablero.Campo("Puntos", "5"),
            new Tablero.Campo("Prioridad", "Alta"),
            new Tablero.Campo("Revisado", "Sí")), c.campos(),
            "los campos sin valor y los de un campo borrado no se enseñan");
        assertEquals(List.of(), board().listas().get(0).tarjetas().get(0).campos());
    }

    @Test
    void comentariosDelMasNuevoAlMasViejo() throws IOException {
        Tablero t = board();
        Tablero.Tarjeta c = t.listas().get(2).tarjetas().get(0);
        assertEquals(List.of(
            new Tablero.Comentario("Ana Pérez", java.time.Instant.parse("2026-12-12T18:30:00Z"), "Ya está la **ruta** de inicio"),
            new Tablero.Comentario("Ronambulo", java.time.Instant.parse("2026-12-11T09:00:00Z"), "Empiezo yo")), c.comentarios());
        assertEquals(List.of(), t.listas().get(2).tarjetas().get(1).comentarios());
    }
}
